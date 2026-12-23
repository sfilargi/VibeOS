// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.webauthn

import org.json.JSONObject
import org.vibeos.vibepass.cbor.Cbor
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.util.sha256
import org.vibeos.vibepass.vault.Passkey
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Provider
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Why a passkey request was refused (mapped to WebAuthn DOMExceptions by the request screen). */
sealed class PasskeyError(message: String) : Exception(message) {
    /** excludeCredentials named a passkey VibePass holds for this site: InvalidStateError (WebAuthn L3 §6.3.2 step 3). */
    class Excluded : PasskeyError("a passkey for this account is already in VibePass")
    /** None of the site's pubKeyCredParams is one VibePass makes: NotSupportedError (§6.3.2 step 2). */
    class NoAlgorithm : PasskeyError("this site accepts no algorithm VibePass supports")
}

/** Result of a registration: the passkey to store and the RegistrationResponseJSON for the caller. */
class Registration(val passkey: Passkey, val json: String)

/**
 * The VibePass passkey authenticator: a software authenticator whose credentials live in the vault, as KeePassDX
 * builds them (credentialprovider/passkey/data/AuthenticatorData.kt, AuthenticatorAttestationResponse.kt,
 * util/PasskeyHelper.kt). Attestation "none", signature counter 0, BE/BS set (a synced passkey; Bitwarden does the
 * same). Algorithms: ES256 and ML-DSA-44/65/87 (RFC 9964, COSE AKP keys, pure ML-DSA with an empty context), the first
 * one in the site's pubKeyCredParams order (WebAuthn L3 §6.3.2 step 2; KeePassDX `Signature.generateKeyPair`).
 *
 * [provider] is null on the phone (the platform's Conscrypt) and Conscrypt's host provider in the tests.
 */
class Authenticator(private val provider: Provider? = null, private val random: SecureRandom = SecureRandom()) {

    fun create(
        o: CreateOptions,
        rpId: String,
        clientData: ClientData,
        existing: List<Passkey>,
        uv: Boolean,
        now: Long,
    ): Registration {
        val held = existing.filter { it.rpId == rpId }
        if (o.excludeCredentials.any { d -> held.any { it.credentialId.contentEquals(d.id) } }) throw PasskeyError.Excluded()
        val alg = o.algorithms.firstOrNull { it in SUPPORTED } ?: throw PasskeyError.NoAlgorithm()

        val kpg = if (alg == Cose.ES256) instance(KeyPairGenerator::getInstance, KeyPairGenerator::getInstance, "EC")
            .apply { initialize(ECGenParameterSpec("secp256r1"), random) }
        else instance(KeyPairGenerator::getInstance, KeyPairGenerator::getInstance, jcaName(alg))
        val kp = kpg.generateKeyPair()
        val coseKey = if (alg == Cose.ES256) Cose.es256FromUncompressed(uncompressed(kp.public as ECPublicKey))
        else Cose.akp(alg, Cose.rawMlDsaPublicKey(alg, kp.public.encoded))

        val credentialId = ByteArray(16).also(random::nextBytes)
        val prfSecret = ByteArray(32).also(random::nextBytes)
        val passkey = Passkey(
            credentialId = credentialId, alg = alg, privateKey = kp.private.encoded, rpId = rpId, rpName = o.rpName,
            userHandle = o.userId, userName = o.userName, userDisplayName = o.userDisplayName, created = now,
            prfSecret = prfSecret,
        )
        val attested = ByteBuffer.allocate(18 + credentialId.size).put(AAGUID).putShort(credentialId.size.toShort())
            .put(credentialId).array() + Cbor.encode(coseKey)
        val authData = authData(rpId, uv, passkey, attested)
        val attestationObject = Cbor.encode(mapOf("fmt" to "none", "attStmt" to emptyMap<String, Any>(), "authData" to authData))

        val ext = JSONObject()
        if (o.credProps) ext.put("credProps", JSONObject().put("rk", true))
        prfInputs(o.json)?.let { prf ->
            // WebAuthn L3 §10.1.4: evalByCredential is not allowed at registration; eval may give results right away.
            if (prf.has("evalByCredential")) throw IllegalArgumentException("prf.evalByCredential in a registration")
            val out = JSONObject().put("enabled", true)
            prf.optJSONObject("eval")?.let { out.put("results", prfResults(prfSecret, it)) }
            ext.put("prf", out)
        }
        val json = ResponseJson.registration(
            credentialId, attestationObject, AuthData(authData), clientData.json, TRANSPORTS, ext, ATTACHMENT,
        )
        return Registration(passkey, json)
    }

    /** AuthenticationResponseJSON for [passkey] (WebAuthn L3 §6.3.3). */
    fun get(o: GetOptions, rpId: String, clientData: ClientData, passkey: Passkey, uv: Boolean): String {
        require(passkey.rpId == rpId) { "passkey is for ${passkey.rpId}, not $rpId" }
        val authData = authData(rpId, uv, passkey, null)
        val signature = sign(passkey, authData + clientData.hash)
        val ext = JSONObject()
        prfInputs(o.json)?.let { prf ->
            val byCred = prf.optJSONObject("evalByCredential")?.optJSONObject(B64.enc(passkey.credentialId))
            val eval = byCred ?: prf.optJSONObject("eval")
            val secret = passkey.prfSecret
            if (eval != null && secret != null) ext.put("prf", JSONObject().put("results", prfResults(secret, eval)))
        }
        return ResponseJson.assertion(passkey.credentialId, authData, signature, passkey.userHandle, clientData.json, ext, ATTACHMENT)
    }

    /** authenticatorData (WebAuthn L3 §6.1): rpIdHash, flags, 4-byte counter, attested credential data when given. */
    private fun authData(rpId: String, uv: Boolean, p: Passkey, attested: ByteArray?): ByteArray {
        var flags = AuthData.FLAG_UP
        if (uv) flags = flags or AuthData.FLAG_UV
        if (p.backupEligible) flags = flags or FLAG_BE
        if (p.backupState) flags = flags or FLAG_BS
        if (attested != null) flags = flags or AuthData.FLAG_AT
        val head = ByteBuffer.allocate(37).put(sha256(rpId.toByteArray(Charsets.UTF_8))).put(flags.toByte())
            .putInt(p.counter.toInt()).array()
        return if (attested == null) head else head + attested
    }

    private fun sign(p: Passkey, message: ByteArray): ByteArray {
        val (keyAlg, sigAlg) = if (p.alg == Cose.ES256) "EC" to "SHA256withECDSA" else jcaName(p.alg) to jcaName(p.alg)
        val kf = instance(KeyFactory::getInstance, KeyFactory::getInstance, keyAlg)
        val key: PrivateKey = kf.generatePrivate(PKCS8EncodedKeySpec(p.privateKey))
        val s = instance(Signature::getInstance, Signature::getInstance, sigAlg)
        s.initSign(key)
        s.update(message)
        return s.sign()
    }

    private fun <T> instance(plain: (String) -> T, withProvider: (String, Provider) -> T, name: String): T =
        if (provider == null) plain(name) else withProvider(name, provider)

    private fun prfInputs(request: JSONObject): JSONObject? = request.optJSONObject("extensions")?.optJSONObject("prf")

    /** PRF values: first, and second when given (WebAuthn L3 §10.1.4; values as base64url in the JSON forms). */
    private fun prfResults(secret: ByteArray, eval: JSONObject): JSONObject {
        val out = JSONObject().put("first", B64.enc(prf(secret, B64.dec(eval.getString("first")))))
        eval.optString("second", "").takeIf { it.isNotEmpty() }?.let { out.put("second", B64.enc(prf(secret, B64.dec(it)))) }
        return out
    }

    companion object {
        const val FLAG_BE = 0x08
        const val FLAG_BS = 0x10
        const val ML_DSA_44 = -48L
        const val ML_DSA_65 = -49L
        const val ML_DSA_87 = -50L

        /** Every algorithm VibePass creates passkeys with. */
        val SUPPORTED = setOf(Cose.ES256, ML_DSA_44, ML_DSA_65, ML_DSA_87)

        /** VibePass's AAGUID (random, made 2026-12-23). Its own: reusing another manager's would claim to be that one. */
        val AAGUID: ByteArray = UUID.fromString("217611df-7da0-431a-8720-2ae147108273").let {
            ByteBuffer.allocate(16).putLong(it.mostSignificantBits).putLong(it.leastSignificantBits).array()
        }

        /** The passkey is on this phone (platform), sent over no transport but the phone itself. */
        const val ATTACHMENT = "platform"
        val TRANSPORTS = listOf("internal")

        fun jcaName(alg: Long): String = when (alg) {
            ML_DSA_44 -> "ML-DSA-44"
            ML_DSA_65 -> "ML-DSA-65"
            ML_DSA_87 -> "ML-DSA-87"
            Cose.ES256 -> "ES256"
            else -> throw IllegalArgumentException("algorithm $alg")
        }

        /**
         * WebAuthn PRF over CTAP hmac-secret, as KeePassDX `PasskeyHelper.computePrfValue`:
         * HMAC-SHA-256(secret, SHA-256("WebAuthn PRF" || 0x00 || input)) (WebAuthn L3 §10.1.4).
         */
        fun prf(secret: ByteArray, input: ByteArray): ByteArray {
            val salt = sha256("WebAuthn PRF".toByteArray(Charsets.UTF_8), byteArrayOf(0), input)
            return Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret, "HmacSHA256")) }.doFinal(salt)
        }

        private fun uncompressed(k: ECPublicKey): ByteArray = byteArrayOf(4) + fixed32(k.w.affineX) + fixed32(k.w.affineY)

        private fun fixed32(v: BigInteger): ByteArray {
            val b = v.toByteArray()
            return when {
                b.size == 32 -> b
                b.size > 32 -> b.copyOfRange(b.size - 32, b.size)
                else -> ByteArray(32 - b.size) + b
            }
        }
    }
}
