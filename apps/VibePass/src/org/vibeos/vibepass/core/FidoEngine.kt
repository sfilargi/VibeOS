// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.core

import org.json.JSONObject
import org.vibeos.vibepass.cbor.Cbor
import org.vibeos.vibepass.ctap.AssertionResult
import org.vibeos.vibepass.ctap.AuthenticatorInfo
import org.vibeos.vibepass.ctap.ClientPin
import org.vibeos.vibepass.ctap.CtapClient
import org.vibeos.vibepass.ctap.CtapException
import org.vibeos.vibepass.ctap.CtapStatus
import org.vibeos.vibepass.ctap.PinUvAuthProtocol
import org.vibeos.vibepass.ctap.U2fClient
import org.vibeos.vibepass.nfc.ApduException
import org.vibeos.vibepass.nfc.ApduResponse
import org.vibeos.vibepass.nfc.NfcFramer
import org.vibeos.vibepass.webauthn.AuthData
import org.vibeos.vibepass.webauthn.ClientData
import org.vibeos.vibepass.webauthn.Cose
import org.vibeos.vibepass.webauthn.CreateOptions
import org.vibeos.vibepass.webauthn.CredentialDescriptor
import org.vibeos.vibepass.webauthn.GetOptions
import org.vibeos.vibepass.webauthn.ResidentKey
import org.vibeos.vibepass.webauthn.ResponseJson
import org.vibeos.vibepass.webauthn.UserVerification
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.util.sha256
import java.io.IOException

/** A connected key: SELECT reply plus CTAP2 message and raw APDU channels. */
class KeyConnection(
    val selectReply: ByteArray,
    val ctap: (ByteArray) -> ByteArray,
    val apdu: (cla: Int, ins: Int, p1: Int, p2: Int, data: ByteArray) -> ApduResponse,
) {
    constructor(framer: NfcFramer, selectReply: ByteArray) : this(selectReply, framer::ctap, framer::exchange)
}

/** Interaction the engine needs from the UI. Suspends while the user answers; null = user cancelled. */
interface Prompts {
    /** Ask for the key's PIN. [retries] remaining attempts if known, [wrong] after a wrong PIN, [tooShort] after a PIN below [minLength]. */
    suspend fun pin(retries: Int?, wrong: Boolean, tooShort: Boolean, minLength: Int): String?
    /** Pick one of several accounts (getNextAssertion results); returns the index. */
    suspend fun chooseAccount(accounts: List<AssertionResult>): Int?
}

/** Request outcomes other than success. [IOException]s (tag lost) are not wrapped: the caller waits for a new tap. */
sealed class FidoError(message: String) : Exception(message) {
    class Cancelled : FidoError("cancelled")
    class NotAllowed(message: String) : FidoError(message)
    class Excluded : FidoError("this security key is already registered")
    class NoCredentials : FidoError("no matching passkey on this security key")
    class NotSupported(message: String) : FidoError(message)
    class PinBlocked : FidoError("the PIN is blocked; reset the security key")
    /** Three wrong PINs in a row: the key needs a power cycle (CTAP 2.3 §6.5.5.7, PIN_AUTH_BLOCKED). */
    class PinAuthBlocked : FidoError("remove the key and tap again to retry the PIN")
    class KeyError(val status: Int) : FidoError("security key error 0x%02X".format(status))
}

/**
 * Runs one WebAuthn create / get against an NFC key (CTAP2, or CTAP1/U2F fallback). One engine per request; it may run
 * several times (one per tap) and keeps the entered PIN in memory between taps until it is proven wrong.
 */
class FidoEngine(private val prompts: Prompts) {

    private var pin: String? = null
    private var pinVerified = false

    /** A PIN was entered for this request but the key has not accepted it yet (e.g. the key was lifted meanwhile). */
    val pinPending: Boolean get() = pin != null && !pinVerified
    private var retriesBeforeAttempt: Int? = null

    private enum class Uv { NONE, PIN, BUILTIN }

    // ---------------------------------------------------------------- create

    suspend fun create(conn: KeyConnection, o: CreateOptions, rpId: String, cd: ClientData): String = guarded {
        val info = ctap2Info(conn)
        if (info != null) createCtap2(conn, info, o, rpId, cd) else createU2f(conn, o, rpId, cd)
    }

    /**
     * Maps malformed key responses (bad CBOR, bad authData, crypto failures on key-supplied values) to
     * [FidoError.KeyError] instead of crashing (review round 1, M3 / F3). [IOException]s other than APDU status errors
     * (tag lost, framing) pass through so that the caller can ask for a new tap.
     */
    private suspend fun guarded(block: suspend () -> String): String = try {
        block()
    } catch (e: FidoError) {
        throw e
    } catch (e: ApduException) {
        throw FidoError.KeyError(e.sw)
    } catch (e: CtapException) {
        throw mapCtap(e)
    } catch (e: IOException) {
        throw e
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        throw FidoError.KeyError(CtapStatus.OTHER)
    }

    private suspend fun createCtap2(conn: KeyConnection, info: AuthenticatorInfo, o: CreateOptions, rpId: String, cd: ClientData): String {
        val ctap = CtapClient(conn.ctap)
        if (o.algorithms.isEmpty()) throw FidoError.NotSupported("no supported algorithm requested")
        val rk = when (o.residentKey) {
            ResidentKey.REQUIRED -> if (info.rk) true else throw FidoError.NotSupported("this security key cannot store passkeys")
            ResidentKey.PREFERRED -> info.rk
            ResidentKey.DISCOURAGED -> false
        }
        val uv = uvMode(o.userVerification, info)

        val exclude = usable(o.excludeCredentials, info)
        // Pre-flight of the exclude list needs getAssertion, so the token also gets `ga` (CTAP 2.3 §6.1.1).
        val permissions = ClientPin.PERMISSION_MC or (if (exclude.isNotEmpty()) ClientPin.PERMISSION_GA else 0)

        val extensions = mutableMapOf<String, Any?>()
        o.credProtectPolicy?.let { policy ->
            val level = when (policy) {
                "userVerificationOptional" -> 1
                "userVerificationOptionalWithCredentialIDList" -> 2
                "userVerificationRequired" -> 3
                else -> null
            }
            if (level != null) {
                if ("credProtect" in info.extensions) extensions["credProtect"] = level
                else if (o.enforceCredProtect && level > 1) throw FidoError.NotAllowed("this security key does not support credential protection")
            }
        }
        // PRF at registration = hmac-secret: true (python-fido2 ctap2/extensions.py HmacSecretExtension.make_credential).
        val hmacSecret = o.prf && HMAC_SECRET in info.extensions
        if (hmacSecret) extensions[HMAC_SECRET] = true

        val result = runWithUv(ctap, info, uv, permissions, rpId) { token, protocol, mode ->
            // Exclude list checked by pre-flight (up = false, with the token so credProtect-3 credentials are seen);
            // the real call then carries no excludeList (python-fido2 client/__init__.py L575–612).
            if (exclude.isNotEmpty() && preflight(ctap, info, rpId, exclude, token, protocol) != null) throw FidoError.Excluded()
            val options = mutableMapOf<String, Boolean>()
            if (rk) options["rk"] = true
            if (mode == Uv.BUILTIN) options["uv"] = true
            ctap.makeCredential(
                clientDataHash = cd.hash,
                rp = mapOf("id" to rpId, "name" to o.rpName.ifEmpty { rpId }),
                user = mapOf("id" to o.userId, "name" to o.userName.ifEmpty { null }, "displayName" to o.userDisplayName.ifEmpty { null }),
                pubKeyCredParams = o.algorithms.map { mapOf("alg" to it, "type" to "public-key") },
                excludeList = null,
                extensions = extensions,
                options = options,
                pinUvAuthParam = token?.let { protocol.authenticate(it, cd.hash) },
                pinUvAuthProtocol = token?.let { protocol.version },
            )
        }

        val authData = AuthData(result.authData)
        checkRpIdHash(authData.rpIdHash, rpId)
        val credentialId = authData.credentialId ?: throw FidoError.KeyError(CtapStatus.INVALID_PARAMETER)
        val attObj = attestationObject(o.attestation, result.fmt, result.attStmt, result.authData)
        val ext = JSONObject()
        if (o.credProps) ext.put("credProps", JSONObject().put("rk", rk))
        if (o.prf) ext.put("prf", JSONObject().put("enabled", hmacSecret && authData.extensions?.get(HMAC_SECRET) == true))
        return ResponseJson.registration(credentialId, attObj, authData, cd.json, transports(info), ext)
    }

    private fun createU2f(conn: KeyConnection, o: CreateOptions, rpId: String, cd: ClientData): String {
        if (Cose.ES256 !in o.algorithms) throw FidoError.NotSupported("this security key only supports ES256 (U2F)")
        if (o.residentKey == ResidentKey.REQUIRED) throw FidoError.NotSupported("this security key cannot store passkeys (U2F only)")
        if (o.userVerification == UserVerification.REQUIRED) throw FidoError.NotSupported("this security key has no PIN support (U2F only)")
        val u2f = U2fClient(conn.apdu)
        val app = sha256(rpId.toByteArray())
        for (c in o.excludeCredentials) {
            if (c.id.size <= 255 && u2f.isRegistered(app, c.id)) {
                // CTAP 2.3 §10.2: still send a dummy registration (dummy appid, invalid challenge) for user presence.
                try { u2f.register(ByteArray(32), sha256("dummy".toByteArray())) } catch (_: IOException) {}
                throw FidoError.Excluded()
            }
        }
        val reg = u2fCall { u2f.register(cd.hash, app) }
        val authDataRaw = U2fClient.registrationAuthData(app, reg)
        val attObj = if (o.attestation == "none") noneAttestation(authDataRaw) else U2fClient.attestationObject(authDataRaw, reg)
        val ext = JSONObject()
        if (o.credProps) ext.put("credProps", JSONObject().put("rk", false))
        return ResponseJson.registration(reg.keyHandle, attObj, AuthData(authDataRaw), cd.json, listOf("nfc"), ext)
    }

    // ---------------------------------------------------------------- get

    suspend fun get(conn: KeyConnection, o: GetOptions, rpId: String, cd: ClientData): String = guarded { getInner(conn, o, rpId, cd) }

    private suspend fun getInner(conn: KeyConnection, o: GetOptions, rpId: String, cd: ClientData): String {
        val info = ctap2Info(conn)
        if (info == null) return getU2f(conn, o, rpId, cd)
        val ctap = CtapClient(conn.ctap)
        val usableAllow = usable(o.allowCredentials, info)
        if (o.allowCredentials.isNotEmpty() && usableAllow.isEmpty()) {
            return u2fAppIdFallback(conn, o, rpId, cd) ?: throw FidoError.NoCredentials()
        }
        var allow = usableAllow
        // PRF over hmac-secret: shared secret of this tap's key agreement, to decrypt the outputs.
        var prfShared: Pair<PinUvAuthProtocol, ByteArray>? = null

        val first: AssertionResult = try {
            runWithUv(ctap, info, uvMode(o.userVerification, info), ClientPin.PERMISSION_GA, rpId) { token, protocol, mode ->
                // More than one allowed credential: find the one on the key with an up = false pre-flight (with the
                // token, chunked by maxCredentialCountInList / maxMsgSize), then ask for that one only.
                if (usableAllow.size > 1) {
                    allow = listOf(preflight(ctap, info, rpId, usableAllow, token, protocol) ?: throw FidoError.NoCredentials())
                }
                val extensions = prfInput(ctap, info, protocol, o, allow)?.let { (input, shared) ->
                    prfShared = protocol to shared
                    mapOf(HMAC_SECRET to input)
                }
                ctap.getAssertion(
                    rpId = rpId,
                    clientDataHash = cd.hash,
                    allowList = allow.map { it.toCtap() },
                    extensions = extensions,
                    options = if (mode == Uv.BUILTIN) mapOf("uv" to true) else null,
                    pinUvAuthParam = token?.let { protocol.authenticate(it, cd.hash) },
                    pinUvAuthProtocol = token?.let { protocol.version },
                )
            }
        } catch (e: FidoError.NoCredentials) {
            // U2F credentials registered under an AppID (WebAuthn L3 §10.1.1 appid extension).
            return u2fAppIdFallback(conn, o, rpId, cd) ?: throw e
        }

        val all = mutableListOf(first)
        val n = first.numberOfCredentials ?: 1
        for (i in 1 until n) all += ctapCall { ctap.getNextAssertion() }
        val chosen = if (all.size == 1) all[0] else {
            val idx = prompts.chooseAccount(all) ?: throw FidoError.Cancelled()
            all[idx]
        }
        val authData = AuthData(chosen.authData)
        checkRpIdHash(authData.rpIdHash, rpId)
        val credentialId = chosen.credentialId ?: allow.singleOrNull()?.id ?: throw FidoError.KeyError(CtapStatus.MISSING_PARAMETER)
        val ext = JSONObject()
        if (o.appId != null) ext.put("appid", false)
        prfShared?.let { (protocol, shared) ->
            val enc = authData.extensions?.get(HMAC_SECRET) as? ByteArray ?: return@let
            val out = protocol.decrypt(shared, enc)
            if (out.size != 32 && out.size != 64) throw FidoError.KeyError(CtapStatus.INVALID_LENGTH)
            val results = JSONObject().put("first", B64.enc(out.copyOf(32)))
            if (out.size == 64) results.put("second", B64.enc(out.copyOfRange(32, 64)))
            ext.put("prf", JSONObject().put("results", results))
        }
        return ResponseJson.assertion(credentialId, chosen.authData, chosen.signature, chosen.userHandle, cd.json, ext)
    }

    private fun getU2f(conn: KeyConnection, o: GetOptions, rpId: String, cd: ClientData): String {
        if (o.userVerification == UserVerification.REQUIRED) throw FidoError.NotSupported("this security key has no PIN support (U2F only)")
        if (o.allowCredentials.isEmpty()) throw FidoError.NoCredentials()
        return u2fSign(conn, o, cd, listOf(sha256(rpId.toByteArray()) to false) + appIdCandidate(o))
            ?: throw FidoError.NoCredentials()
    }

    private fun u2fAppIdFallback(conn: KeyConnection, o: GetOptions, rpId: String, cd: ClientData): String? {
        if (o.appId == null || o.allowCredentials.isEmpty() || o.userVerification == UserVerification.REQUIRED) return null
        if (!String(conn.selectReply, Charsets.US_ASCII).startsWith("U2F_V2")) return null
        return u2fSign(conn, o, cd, appIdCandidate(o))
    }

    private fun appIdCandidate(o: GetOptions) = listOfNotNull(o.appId?.let { sha256(it.toByteArray()) to true })

    private fun u2fSign(conn: KeyConnection, o: GetOptions, cd: ClientData, apps: List<Pair<ByteArray, Boolean>>): String? {
        val u2f = U2fClient(conn.apdu)
        for (c in o.allowCredentials) {
            if (c.id.size > 255) continue
            for ((app, isAppId) in apps) {
                val sign = try {
                    u2fCall { u2f.authenticate(cd.hash, app, c.id) }
                } catch (e: FidoError.KeyError) {
                    if (e.status == NfcFramer.SW_WRONG_DATA) continue else throw e
                }
                val ext = JSONObject()
                if (o.appId != null) ext.put("appid", isAppId)
                return ResponseJson.assertion(c.id, U2fClient.assertionAuthData(app, sign), sign.signature, null, cd.json, ext)
            }
        }
        return null
    }

    /**
     * hmac-secret input for the PRF extension (WebAuthn L3 §10.1.4; CTAP 2.1 §12.5), as python-fido2
     * `HmacSecretExtension.get_assertion` / `_hmac_prepare_salts`: salt = SHA-256("WebAuthn PRF" 0x00 input),
     * `evalByCredential` for the one credential asked for, else `eval`; salts encrypted with a fresh key agreement.
     * Returns null when no PRF was asked for or the key has no hmac-secret.
     */
    private fun prfInput(
        ctap: CtapClient, info: AuthenticatorInfo, protocol: PinUvAuthProtocol, o: GetOptions, allow: List<CredentialDescriptor>,
    ): Pair<Map<Int, Any>, ByteArray>? {
        val prf = o.prf ?: return null
        if (HMAC_SECRET !in info.extensions) return null
        val byCred = prf.optJSONObject("evalByCredential")
        if (byCred != null && byCred.length() > 0) {
            if (allow.isEmpty()) throw FidoError.NotSupported("prf.evalByCredential needs allowCredentials")
            val ids = allow.map { B64.enc(it.id) }.toSet()
            if (!byCred.keys().asSequence().all { it in ids }) throw FidoError.NotSupported("prf.evalByCredential names an unknown credential")
        }
        val values = allow.singleOrNull()?.let { byCred?.optJSONObject(B64.enc(it.id)) } ?: prf.optJSONObject("eval") ?: return null
        val salt1 = prfSalt(B64.dec(values.getString("first")))
        val salt2 = values.optString("second").takeIf { it.isNotEmpty() }?.let { prfSalt(B64.dec(it)) } ?: ByteArray(0)
        val (platformKey, shared) = ClientPin(ctap, info).keyAgreement()
        val saltEnc = protocol.encrypt(shared, salt1 + salt2)
        val input = mutableMapOf<Int, Any>(1 to platformKey, 2 to saltEnc, 3 to protocol.authenticate(shared, saltEnc))
        if (protocol.version != 1) input[4] = protocol.version
        return input to shared
    }

    private fun prfSalt(input: ByteArray): ByteArray = sha256("WebAuthn PRF".toByteArray() + byteArrayOf(0) + input)

    // ---------------------------------------------------------------- PIN / UV

    private fun uvMode(uv: UserVerification, info: AuthenticatorInfo): Uv = when (uv) {
        UserVerification.REQUIRED -> when {
            info.clientPin == true -> Uv.PIN
            info.builtInUv == true -> Uv.BUILTIN
            info.clientPin == false -> throw FidoError.NotAllowed("set a PIN on this security key first (the site requires user verification)")
            else -> throw FidoError.NotSupported("this security key cannot verify the user")
        }
        UserVerification.PREFERRED -> when {
            info.clientPin == true -> Uv.PIN
            info.builtInUv == true -> Uv.BUILTIN
            else -> Uv.NONE
        }
        UserVerification.DISCOURAGED -> Uv.NONE
    }

    /**
     * Runs [op] with a pinUvAuthToken when [initial] = PIN. Switches to PIN when the key answers PUAT_REQUIRED
     * (CTAP 2.0 PIN_REQUIRED, e.g. rk on a key with a PIN, or alwaysUv). Retries once with a fresh token on
     * PIN_AUTH_INVALID. CTAP errors are mapped to [FidoError].
     */
    private suspend fun <T> runWithUv(
        ctap: CtapClient, info: AuthenticatorInfo, initial: Uv, permissions: Int, rpId: String,
        op: (token: ByteArray?, protocol: PinUvAuthProtocol, mode: Uv) -> T,
    ): T {
        var mode = initial
        var freshTokenRetry = true
        val clientPin = ClientPin(ctap, info)
        while (true) {
            val token = if (mode == Uv.PIN) obtainToken(clientPin, info, permissions, rpId) else null
            try {
                return op(token, clientPin.protocol, mode)
            } catch (e: CtapException) {
                when {
                    e.status == CtapStatus.PUAT_REQUIRED && mode != Uv.PIN && info.clientPin == true -> mode = Uv.PIN
                    e.status == CtapStatus.PUAT_REQUIRED && info.clientPin == false ->
                        throw FidoError.NotAllowed("this security key requires a PIN; set one first")
                    e.status == CtapStatus.PIN_AUTH_INVALID && mode == Uv.PIN && freshTokenRetry -> freshTokenRetry = false
                    else -> throw mapCtap(e)
                }
            }
        }
    }

    /**
     * PIN → pinUvAuthToken. The entered PIN is kept for this request across taps; until the key has accepted it, a new
     * tap first re-reads the retry counter and re-asks if an attempt was spent (the tag may have been lost after the
     * key checked a wrong PIN; review round 1, T1). Never sends a PIN the user has not confirmed after a failure.
     */
    private suspend fun obtainToken(clientPin: ClientPin, info: AuthenticatorInfo, permissions: Int, rpId: String): ByteArray {
        if (info.forcePinChange) throw FidoError.NotAllowed(PIN_CHANGE_REQUIRED)
        var retries: Int? = null
        var wrong = false
        var tooShort = false
        if (pin != null && !pinVerified) {
            val now = ctapCall { clientPin.getRetries() }
            val before = retriesBeforeAttempt
            if (before == null || now < 0 || now < before) { pin = null; wrong = before != null && now in 0 until before }
            retries = now.takeIf { it >= 0 }
        }
        while (true) {
            val candidate = pin ?: run {
                if (retries == null) retries = ctapCall { clientPin.getRetries() }.takeIf { it >= 0 }
                if (retries == 0) throw FidoError.PinBlocked()
                prompts.pin(retries, wrong, tooShort, info.minPinLength) ?: throw FidoError.Cancelled()
            }
            if (!ClientPin.pinAcceptable(candidate, info.minPinLength)) {
                pin = null; tooShort = true; wrong = false
                continue
            }
            if (retries == null) retries = ctapCall { clientPin.getRetries() }.takeIf { it >= 0 }
            pin = candidate
            pinVerified = false
            retriesBeforeAttempt = retries
            try {
                val token = clientPin.getPinToken(candidate, permissions, rpId)
                pinVerified = true
                return token
            } catch (e: CtapException) {
                when (e.status) {
                    CtapStatus.PIN_INVALID -> {
                        pin = null; wrong = true; tooShort = false
                        retries = ctapCall { clientPin.getRetries() }.takeIf { it >= 0 }
                    }
                    CtapStatus.PIN_AUTH_BLOCKED -> { pin = null; throw FidoError.PinAuthBlocked() }
                    CtapStatus.PIN_BLOCKED -> { pin = null; throw FidoError.PinBlocked() }
                    CtapStatus.PIN_NOT_SET -> throw FidoError.NotAllowed("no PIN is set on this security key")
                    // 0x09 answers PIN_POLICY_VIOLATION when forcePINChange is set (CTAP 2.3 §6.5.5.7.2).
                    CtapStatus.PIN_POLICY_VIOLATION -> { pin = null; throw FidoError.NotAllowed(PIN_CHANGE_REQUIRED) }
                    else -> throw mapCtap(e)
                }
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    /** getInfo on a CTAP2 key; null for a U2F-only key (SELECT "U2F_V2" and getInfo rejected). microG CtapNfcConnection.kt L90–109. */
    private fun ctap2Info(conn: KeyConnection): AuthenticatorInfo? {
        val reply = String(conn.selectReply, Charsets.US_ASCII)
        return try {
            CtapClient(conn.ctap).getInfo()
        } catch (e: ApduException) {
            if (reply.startsWith("U2F_V2")) null else throw FidoError.KeyError(e.sw)
        } catch (e: CtapException) {
            if (reply.startsWith("U2F_V2")) null else throw mapCtap(e)
        }
    }

    /** Drops descriptors the key cannot hold (maxCredentialIdLength, CTAP 2.3 §6.4 0x08). */
    private fun usable(list: List<CredentialDescriptor>, info: AuthenticatorInfo): List<CredentialDescriptor> {
        val maxLen = info.maxCredentialIdLength ?: Int.MAX_VALUE
        return list.filter { it.id.size <= maxLen }
    }

    /**
     * Pre-flight (CTAP 2.3 §6.1.1 / §6.2.1; python-fido2 client/__init__.py L575–612): getAssertion with up = false over
     * chunks of [list] — at most maxCredentialCountInList (1 when the key does not say) and within maxMsgSize; a chunk
     * that is still too large (REQUEST_TOO_LARGE) is shrunk. Returns the descriptor the key holds, null when none.
     * Other CTAP errors propagate unmapped (PUAT_REQUIRED must reach [runWithUv]).
     */
    private fun preflight(
        ctap: CtapClient, info: AuthenticatorInfo, rpId: String, list: List<CredentialDescriptor>,
        token: ByteArray?, protocol: PinUvAuthProtocol,
    ): CredentialDescriptor? {
        val dummyHash = ByteArray(32)
        val pinAuth = token?.let { protocol.authenticate(it, dummyHash) }
        var max = info.maxCredentialCountInList ?: 1
        var rest = list
        while (rest.isNotEmpty()) {
            var n = minOf(max, rest.size)
            while (n > 1 && requestSize(rpId, rest.take(n), pinAuth) > info.maxMsgSize) n--
            val chunk = rest.take(n)
            try {
                val r = ctap.getAssertion(rpId, dummyHash, chunk.map { it.toCtap() }, null, mapOf("up" to false), pinAuth, token?.let { protocol.version })
                if (chunk.size == 1) return chunk[0]
                val id = r.credentialId ?: return chunk[0]
                return chunk.firstOrNull { it.id.contentEquals(id) } ?: CredentialDescriptor(id, emptyList())
            } catch (e: CtapException) {
                when {
                    e.status == CtapStatus.REQUEST_TOO_LARGE && n > 1 -> max = n - 1
                    e.status == CtapStatus.NO_CREDENTIALS -> rest = rest.drop(n)
                    else -> throw e
                }
            }
        }
        return null
    }

    /** Encoded size of a pre-flight getAssertion (command byte + CBOR), for the maxMsgSize limit (CTAP 2.3 §8). */
    private fun requestSize(rpId: String, chunk: List<CredentialDescriptor>, pinAuth: ByteArray?): Int = 1 + Cbor.encode(
        mapOf(1 to rpId, 2 to ByteArray(32), 3 to chunk.map { it.toCtap() }, 5 to mapOf("up" to false), 6 to pinAuth, 7 to pinAuth?.let { 2 })
            .filterValues { it != null }
    ).size

    private fun checkRpIdHash(hash: ByteArray, rpId: String) {
        if (!hash.contentEquals(sha256(rpId.toByteArray()))) throw FidoError.KeyError(CtapStatus.INVALID_PARAMETER)
    }

    private fun transports(info: AuthenticatorInfo): List<String> {
        val known = setOf("usb", "nfc", "ble", "smart-card", "hybrid", "internal")
        return (listOf("nfc") + info.transports.filter { it in known }).distinct()
    }

    private fun noneAttestation(authData: ByteArray): ByteArray =
        Cbor.encode(mapOf("fmt" to "none", "attStmt" to emptyMap<String, Any>(), "authData" to authData))

    /**
     * attestationObject from the CTAP response; "none" requested → statement removed, AAGUID kept (as Chromium
     * `EraseAttestationStatement(kInclude)`, device/fido/attestation_object.cc L93–97).
     */
    private fun attestationObject(conveyance: String, fmt: String, attStmt: Map<*, *>, authData: ByteArray): ByteArray =
        if (conveyance == "none") noneAttestation(authData)
        else Cbor.encode(mapOf("fmt" to fmt, "attStmt" to attStmt, "authData" to authData))

    private fun <T> ctapCall(f: () -> T): T = try { f() } catch (e: CtapException) { throw mapCtap(e) }

    private fun <T> u2fCall(f: () -> T): T = try { f() } catch (e: ApduException) { throw FidoError.KeyError(e.sw) }

    private companion object {
        const val HMAC_SECRET = "hmac-secret"
        const val PIN_CHANGE_REQUIRED = "the security key requires a PIN change first (use the key maker's tool)"
    }

    private fun mapCtap(e: CtapException): FidoError = when (e.status) {
        CtapStatus.CREDENTIAL_EXCLUDED -> FidoError.Excluded()
        CtapStatus.NO_CREDENTIALS -> FidoError.NoCredentials()
        CtapStatus.KEEPALIVE_CANCEL -> FidoError.Cancelled()
        CtapStatus.OPERATION_DENIED, CtapStatus.NOT_ALLOWED, CtapStatus.ACTION_TIMEOUT,
        CtapStatus.USER_ACTION_TIMEOUT, CtapStatus.UP_REQUIRED -> FidoError.NotAllowed("the security key refused the operation")
        CtapStatus.UNSUPPORTED_ALGORITHM -> FidoError.NotSupported("the security key does not support the requested algorithm")
        CtapStatus.UNSUPPORTED_OPTION, CtapStatus.INVALID_OPTION -> FidoError.NotSupported("the security key does not support this request")
        CtapStatus.PIN_BLOCKED -> FidoError.PinBlocked()
        CtapStatus.PIN_AUTH_BLOCKED -> FidoError.PinAuthBlocked()
        CtapStatus.UV_BLOCKED -> FidoError.NotAllowed("user verification is blocked on this security key")
        CtapStatus.REQUEST_TOO_LARGE -> FidoError.NotSupported("request too large for this security key")
        else -> FidoError.KeyError(e.status)
    }
}
