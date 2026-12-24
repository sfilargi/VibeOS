// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass

import org.vibeos.vibepass.cbor.Cbor
import org.vibeos.vibepass.nfc.ApduIo
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Simulated NFC FIDO2 key for tests: ISO 7816 framing (short / extended / chaining / 61xx / 9100 keep-alive) and a
 * CTAP 2.1 subset (getInfo, clientPin protocols 1 and 2, makeCredential, getAssertion, getNextAssertion), or U2F only.
 * Written from the CTAP 2.3 spec independently of the app's client code (own APDU parsing, own PIN crypto). It uses
 * the app's [Cbor] codec; CBOR itself is checked separately against spec / python-fido2 bytes (UnitTests.kt).
 */
class FakeKey(
    var pin: String? = null,
    val protocols: List<Int> = listOf(2, 1),
    val extendedApdus: Boolean = true,
    val rejectP1x80: Boolean = false,
    val keepAlivePolls: Int = 0,
    val u2fOnly: Boolean = false,
    val permissionsToken: Boolean = true,
    val maxCredInList: Int? = 8,
    val credProtect: Boolean = true,
    val makeCredUvNotRqd: Boolean = true,
    val minPinLength: Int = 4,
    val forcePinChange: Boolean = false,
    /** Answer getInfo with bytes that are not CBOR. */
    val malformedGetInfo: Boolean = false,
    /** Lists and implements the hmac-secret extension (CTAP 2.1 §12.5). */
    val hmacSecret: Boolean = true,
) : ApduIo {
    /** Throw (tag lost) right after the next PIN check was processed by the key. */
    var loseTagAfterPinCheck = false
    /** Key lifted off the phone: every APDU fails the way Android reports an out-of-date tag. */
    var removed = false
    /** Extensions map of the last makeCredential. */
    var lastExtensions: Map<*, *>? = null
    private val rnd = SecureRandom()
    val aaguid = ByteArray(16) { 0x11 }
    var retries = 8
    private var wrongInRow = 0
    private var agreement: KeyPair = newKeyPair()
    private var token: ByteArray? = null
    private var tokenPermissions = 0
    private var tokenRpId: String? = null
    var tokenProtocol = 0
        private set

    class Cred(val id: ByteArray, val rpId: String, val userId: ByteArray, val userName: String?, val keys: KeyPair, val rk: Boolean, val credProtect: Int = 1, var counter: Int = 0,
               /** hmac-secret CredRandomWithUV / WithoutUV (CTAP 2.1 §12.5), when made with the extension. */
               val credRandom: Pair<ByteArray, ByteArray>? = null)

    /** Key removed and put back: volatile PIN state is reset (CTAP 2.3 §6.5.5.7.2, PIN_AUTH_BLOCKED). */
    fun powerCycle() { wrongInRow = 0; token = null; agreement = newKeyPair() }
    val creds = mutableListOf<Cred>()
    private var pending: ArrayDeque<Map<Int, Any?>> = ArrayDeque()

    // Framing state
    private val chain = ByteArrayOutputStream()
    private var outBuf: ByteArray = ByteArray(0)
    private var pendingCtap: ByteArray? = null
    private var pollsLeft = 0
    val log = mutableListOf<ByteArray>()

    // ------------------------------------------------------------------ APDU layer

    override fun transceive(apdu: ByteArray): ByteArray {
        if (removed) throw SecurityException("Permission Denial: Tag ( ID: 04 ) is out of date") // AOSP Tag.java
        log += apdu
        val cla = apdu[0].toInt() and 0xFF
        val ins = apdu[1].toInt() and 0xFF
        val p1 = apdu[2].toInt() and 0xFF
        val (data, extended) = parseBody(apdu) ?: return sw(0x6700)
        if (extended && !extendedApdus) return sw(0x6700)
        if (cla and 0x10 != 0) { chain.write(data); return sw(0x9000) }
        val full = if (chain.size() > 0) { chain.write(data); chain.toByteArray().also { chain.reset() } } else data

        return when {
            ins == 0xA4 -> respond(if (u2fOnly) "U2F_V2".toByteArray() else "FIDO_2_0".toByteArray(), extended)
            ins == 0xC0 -> { val n = minOf(256, outBuf.size); val part = outBuf.copyOf(n); outBuf = outBuf.copyOfRange(n, outBuf.size)
                if (outBuf.isEmpty()) part + sw(0x9000) else part + sw(0x6100 or (if (outBuf.size >= 256) 0 else outBuf.size)) }
            cla == 0x80 && ins == 0x10 && !u2fOnly -> {
                if (p1 == 0x80 && rejectP1x80) return sw(0x6A86)
                val pinCheck = loseTagAfterPinCheck && full.size > 1 && full[0].toInt() == 0x06 &&
                    ((Cbor.decode(full.copyOfRange(1, full.size)) as Map<*, *>)[2L] as Long) in listOf(5L, 9L)
                val resp = ctap(full)
                if (pinCheck && (resp[0].toInt() == 0 || resp[0].toInt() == 0x31)) {
                    loseTagAfterPinCheck = false
                    throw java.io.IOException("tag lost (simulated)")
                }
                if (p1 == 0x80 && keepAlivePolls > 0) { pendingCtap = resp; pollsLeft = keepAlivePolls; byteArrayOf(1) + sw(0x9100) }
                else respond(resp, extended)
            }
            cla == 0x80 && ins == 0x11 -> {
                val r = pendingCtap ?: return sw(0x6985)
                if (p1 == 0x11) { pendingCtap = null; return respond(byteArrayOf(0x2D), extended) }
                if (--pollsLeft > 0) byteArrayOf(1) + sw(0x9100) else { pendingCtap = null; respond(r, extended) }
            }
            cla == 0x80 && ins == 0x12 -> sw(0x9000)
            cla == 0x00 && ins == 0x01 && u2fOnly -> u2fRegister(full)
            cla == 0x00 && ins == 0x02 && u2fOnly -> u2fAuthenticate(full, p1)
            else -> sw(0x6D00)
        }
    }

    private fun respond(data: ByteArray, extended: Boolean): ByteArray {
        if (extended || data.size <= 256) return data + sw(0x9000)
        val first = data.copyOf(256)
        outBuf = data.copyOfRange(256, data.size)
        return first + sw(0x6100 or (if (outBuf.size >= 256) 0 else outBuf.size))
    }

    /** Returns (data, extended) or null on a malformed APDU. */
    private fun parseBody(a: ByteArray): Pair<ByteArray, Boolean>? {
        if (a.size == 4) return ByteArray(0) to false
        if (a.size == 5) return ByteArray(0) to false // Le only
        val b4 = a[4].toInt() and 0xFF
        if (b4 == 0 && a.size >= 7) {
            val lc = ((a[5].toInt() and 0xFF) shl 8) or (a[6].toInt() and 0xFF)
            if (a.size != 7 + lc && a.size != 9 + lc) return null
            return a.copyOfRange(7, 7 + lc) to true
        }
        if (a.size != 5 + b4 && a.size != 6 + b4) return null
        return a.copyOfRange(5, 5 + b4) to false
    }

    private fun sw(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())

    // ------------------------------------------------------------------ CTAP2

    private fun ctap(msg: ByteArray): ByteArray {
        val cmd = msg[0].toInt()
        val params = if (msg.size > 1) Cbor.decode(msg.copyOfRange(1, msg.size)) as Map<*, *> else emptyMap<Any, Any>()
        return try {
            val r = when (cmd) {
                0x04 -> if (malformedGetInfo) return byteArrayOf(0, 0x5F, 0x41) else getInfo()
                0x06 -> clientPin(params)
                0x01 -> makeCredential(params)
                0x02 -> getAssertion(params)
                0x08 -> pending.removeFirstOrNull() ?: throw Err(0x30)
                else -> throw Err(0x01)
            }
            byteArrayOf(0) + Cbor.encode(r)
        } catch (e: Err) {
            byteArrayOf(e.code.toByte())
        }
    }

    class Err(val code: Int) : Exception()

    private fun getInfo(): Map<Int, Any?> {
        val options = mutableMapOf<String, Any>("rk" to true, "up" to true, "plat" to false, "clientPin" to (pin != null))
        if (permissionsToken) options["pinUvAuthToken"] = true
        options["makeCredUvNotRqd"] = makeCredUvNotRqd
        val m = mutableMapOf<Int, Any?>(
            1 to listOf("U2F_V2", "FIDO_2_0", "FIDO_2_1"),
            2 to (listOf("credProtect").filter { credProtect } + listOf("hmac-secret").filter { hmacSecret }),
            3 to aaguid,
            4 to options,
            5 to 1200,
            6 to protocols,
        )
        maxCredInList?.let { m[7] = it }
        if (forcePinChange) m[0x0C] = true
        m[0x0D] = minPinLength
        m[8] = 64
        m[9] = listOf("nfc", "usb")
        return m
    }

    private fun clientPin(p: Map<*, *>): Map<Int, Any?> {
        val proto = (p[1L] as Long).toInt()
        if (proto !in protocols) throw Err(0x02)
        when ((p[2L] as Long).toInt()) {
            0x01 -> return mapOf(3 to retries)
            0x02 -> {
                val pub = agreement.public as ECPublicKey
                return mapOf(1 to mapOf(1 to 2, 3 to -25, -1 to 1, -2 to fixed(pub.w.affineX), -3 to fixed(pub.w.affineY)))
            }
            0x05, 0x09 -> {
                val sub = (p[2L] as Long).toInt()
                if (sub == 0x09 && !permissionsToken) throw Err(0x01)
                if (sub == 0x05 && (p.containsKey(9L) || p.containsKey(10L))) throw Err(0x02)
                val currentPin = pin ?: throw Err(0x35)
                if (retries == 0) throw Err(0x32)
                if (wrongInRow >= 3) throw Err(0x34)
                val shared = shared(proto, p[3L] as Map<*, *>)
                val hashEnc = p[6L] as ByteArray
                val hash = dec(proto, shared, hashEnc)
                retries--
                val expect = MessageDigest.getInstance("SHA-256").digest(currentPin.toByteArray()).copyOf(16)
                if (!hash.contentEquals(expect)) {
                    wrongInRow++
                    agreement = newKeyPair()
                    if (retries == 0) throw Err(0x32)
                    throw Err(if (wrongInRow >= 3) 0x34 else 0x31)
                }
                retries = 8; wrongInRow = 0
                if (forcePinChange && sub == 0x09) throw Err(0x37)
                token = ByteArray(32).also { rnd.nextBytes(it) }
                tokenProtocol = proto
                if (sub == 0x09) { tokenPermissions = (p[9L] as Long).toInt(); tokenRpId = p[10L] as String? }
                else { tokenPermissions = 0x03; tokenRpId = null }
                return mapOf(2 to enc(proto, shared, token!!))
            }
            else -> throw Err(0x02)
        }
    }

    private fun checkPinAuth(p: Map<*, *>, paramKey: Long, protoKey: Long, cdh: ByteArray, perm: Int, rpId: String): Boolean {
        val param = p[paramKey] as ByteArray? ?: return false
        val proto = (p[protoKey] as Long?)?.toInt() ?: throw Err(0x14)
        val t = token ?: throw Err(0x33)
        if (proto != tokenProtocol) throw Err(0x33)
        val mac = hmac(t, cdh).let { if (proto == 1) it.copyOf(16) else it }
        if (!mac.contentEquals(param)) throw Err(0x33)
        if (tokenPermissions and perm == 0) throw Err(0x40)
        if (tokenRpId != null && tokenRpId != rpId) throw Err(0x40)
        return true
    }

    private fun makeCredential(p: Map<*, *>): Map<Int, Any?> {
        val cdh = p[1L] as ByteArray
        val rp = p[2L] as Map<*, *>
        val user = p[3L] as Map<*, *>
        val rpId = rp["id"] as String
        val algs = (p[4L] as List<*>).map { ((it as Map<*, *>)["alg"] as Long) }
        if (-7L !in algs) throw Err(0x26)
        val opts = p[7L] as Map<*, *>? ?: emptyMap<Any, Any>()
        if (opts["uv"] == true) throw Err(0x2C)
        val rk = opts["rk"] == true
        val uv = checkPinAuth(p, 8L, 9L, cdh, 0x01, rpId)
        // CTAP 2.3 §6.1.2: with a PIN set and no UV, only non-discoverable and only if makeCredUvNotRqd.
        if (pin != null && !uv && (rk || !makeCredUvNotRqd)) throw Err(0x36)
        lastExtensions = p[6L] as Map<*, *>?
        val cp = ((lastExtensions?.get("credProtect") as Long?) ?: 1L).toInt()
        (p[5L] as List<*>?)?.forEach { d ->
            val id = (d as Map<*, *>)["id"] as ByteArray
            if (creds.any { it.rpId == rpId && it.id.contentEquals(id) }) throw Err(0x19)
        }
        val keys = newKeyPair()
        val id = ByteArray(48).also { rnd.nextBytes(it) }
        val userId = user["id"] as ByteArray
        if (rk) creds.removeAll { it.rk && it.rpId == rpId && it.userId.contentEquals(userId) }
        val hmacSecret = lastExtensions?.get("hmac-secret") == true
        val credRandom = if (hmacSecret) ByteArray(32).also { rnd.nextBytes(it) } to ByteArray(32).also { rnd.nextBytes(it) } else null
        creds += Cred(id, rpId, userId, user["name"] as String?, keys, rk, if (credProtect) cp else 1, credRandom = credRandom)
        val pub = keys.public as ECPublicKey
        val cose = Cbor.encode(mapOf(1 to 2, 3 to -7, -1 to 1, -2 to fixed(pub.w.affineX), -3 to fixed(pub.w.affineY)))
        val flags = 0x41 or (if (uv) 0x04 else 0) or (if (hmacSecret) 0x80 else 0)
        val authData = sha(rpId.toByteArray()) + byteArrayOf(flags.toByte(), 0, 0, 0, 0) + aaguid +
            byteArrayOf((id.size shr 8).toByte(), id.size.toByte()) + id + cose +
            (if (hmacSecret) Cbor.encode(mapOf("hmac-secret" to true)) else ByteArray(0))
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(keys.private); update(authData); update(cdh); sign() }
        return mapOf(1 to "packed", 2 to authData, 3 to mapOf("alg" to -7, "sig" to sig))
    }

    private fun getAssertion(p: Map<*, *>): Map<Int, Any?> {
        val rpId = p[1L] as String
        val cdh = p[2L] as ByteArray
        val allow = (p[3L] as List<*>?)?.map { (it as Map<*, *>)["id"] as ByteArray }
        if (allow != null && maxCredInList != null && allow.size > maxCredInList) throw Err(0x39)
        val opts = p[5L] as Map<*, *>? ?: emptyMap<Any, Any>()
        val up = opts["up"] != false
        val uv = checkPinAuth(p, 6L, 7L, cdh, 0x02, rpId)
        // credProtect (CTAP 2.3 §12.1): level 3 needs UV; level 2 needs UV or an allowList.
        val matches = (if (allow != null) creds.filter { c -> c.rpId == rpId && allow.any { it.contentEquals(c.id) } }
                       else creds.filter { it.rpId == rpId && it.rk })
            .filter { c -> uv || c.credProtect == 1 || (c.credProtect == 2 && allow != null) }
        if (matches.isEmpty()) throw Err(0x2E)
        val hmacIn = (p[4L] as Map<*, *>?)?.get("hmac-secret") as Map<*, *>?
        val results = matches.map { c ->
            c.counter++
            val ext = if (hmacIn != null && c.credRandom != null) Cbor.encode(mapOf("hmac-secret" to hmacSecret(hmacIn, c, uv))) else null
            val flags = (if (up) 0x01 else 0) or (if (uv) 0x04 else 0) or (if (ext != null) 0x80 else 0)
            val authData = sha(rpId.toByteArray()) + byteArrayOf(flags.toByte(), 0, 0, 0, c.counter.toByte()) + (ext ?: ByteArray(0))
            val sig = Signature.getInstance("SHA256withECDSA").run { initSign(c.keys.private); update(authData); update(cdh); sign() }
            val m = mutableMapOf<Int, Any?>(1 to mapOf("id" to c.id, "type" to "public-key"), 2 to authData, 3 to sig)
            if (c.rk) m[4] = mapOf("id" to c.userId, "name" to c.userName).filterValues { it != null }
            m
        }
        if (allow == null && results.size > 1) results[0][5] = results.size
        pending = ArrayDeque(results.drop(1))
        return results[0]
    }

    /** hmac-secret output (CTAP 2.1 §12.5): HMAC-SHA-256(CredRandom, salt1) [‖ salt2], encrypted to the platform. */
    private fun hmacSecret(input: Map<*, *>, c: Cred, uv: Boolean): ByteArray {
        val proto = ((input[4L] as Long?) ?: 1L).toInt()
        val shared = shared(proto, input[1L] as Map<*, *>)
        val saltEnc = input[2L] as ByteArray
        val auth = hmac(if (proto == 1) shared else shared.copyOf(32), saltEnc).let { if (proto == 1) it.copyOf(16) else it }
        if (!auth.contentEquals(input[3L] as ByteArray)) throw Err(0x33)
        val salts = dec(proto, shared, saltEnc)
        if (salts.size != 32 && salts.size != 64) throw Err(0x03)
        val random = if (uv) c.credRandom!!.first else c.credRandom!!.second
        var out = hmac(random, salts.copyOf(32))
        if (salts.size == 64) out += hmac(random, salts.copyOfRange(32, 64))
        return enc(proto, shared, out)
    }

    // ------------------------------------------------------------------ U2F

    private val u2fKeys = mutableMapOf<String, KeyPair>()
    private val attKey = newKeyPair()

    private fun u2fRegister(d: ByteArray): ByteArray {
        val chal = d.copyOf(32); val app = d.copyOfRange(32, 64)
        val kp = newKeyPair()
        val kh = ByteArray(64).also { rnd.nextBytes(it) }
        u2fKeys[java.util.Base64.getEncoder().encodeToString(app + kh)] = kp
        val pub = kp.public as ECPublicKey
        val point = byteArrayOf(4) + fixed(pub.w.affineX) + fixed(pub.w.affineY)
        // Minimal DER "certificate" stand-in: SEQUENCE of 3 bytes (the client only measures its DER length).
        val cert = byteArrayOf(0x30, 0x03, 0x02, 0x01, 0x01)
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(attKey.private); update(byteArrayOf(0) + app + chal + kh + point); sign() }
        return byteArrayOf(5) + point + byteArrayOf(kh.size.toByte()) + kh + cert + sig + sw(0x9000)
    }

    private fun u2fAuthenticate(d: ByteArray, p1: Int): ByteArray {
        val chal = d.copyOf(32); val app = d.copyOfRange(32, 64)
        val kh = d.copyOfRange(65, 65 + (d[64].toInt() and 0xFF))
        val kp = u2fKeys[java.util.Base64.getEncoder().encodeToString(app + kh)] ?: return sw(0x6A80)
        if (p1 == 0x07) return sw(0x6985)
        val counter = byteArrayOf(0, 0, 0, 7)
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(kp.private); update(app + byteArrayOf(1) + counter + chal); sign() }
        return byteArrayOf(1) + counter + sig + sw(0x9000)
    }

    fun u2fPublicKey(app: ByteArray, kh: ByteArray) = u2fKeys[java.util.Base64.getEncoder().encodeToString(app + kh)]?.public

    // ------------------------------------------------------------------ crypto (independent of app code)

    private fun newKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private fun fixed(v: BigInteger): ByteArray { val b = v.toByteArray(); return if (b.size == 32) b else if (b.size > 32) b.copyOfRange(b.size - 32, b.size) else ByteArray(32 - b.size) + b }
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)
    private fun hmac(k: ByteArray, m: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(k, "HmacSHA256")); doFinal(m) }

    private fun shared(proto: Int, platform: Map<*, *>): ByteArray {
        val params = (agreement.public as ECPublicKey).params
        val peer = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(BigInteger(1, platform[-2L] as ByteArray), BigInteger(1, platform[-3L] as ByteArray)), params))
        val z = KeyAgreement.getInstance("ECDH").run { init(agreement.private); doPhase(peer, true); generateSecret() }
        if (proto == 1) return sha(z)
        fun hkdf(info: String): ByteArray { val prk = hmac(ByteArray(32), z); return hmac(prk, info.toByteArray() + byteArrayOf(1)) }
        return hkdf("CTAP2 HMAC key") + hkdf("CTAP2 AES key")
    }

    private fun enc(proto: Int, shared: ByteArray, pt: ByteArray): ByteArray = if (proto == 1) {
        Cipher.getInstance("AES/CBC/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(shared, "AES"), IvParameterSpec(ByteArray(16))); doFinal(pt) }
    } else {
        val iv = ByteArray(16).also { rnd.nextBytes(it) }
        iv + Cipher.getInstance("AES/CBC/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(shared.copyOfRange(32, 64), "AES"), IvParameterSpec(iv)); doFinal(pt) }
    }

    private fun dec(proto: Int, shared: ByteArray, ct: ByteArray): ByteArray = if (proto == 1) {
        Cipher.getInstance("AES/CBC/NoPadding").run { init(Cipher.DECRYPT_MODE, SecretKeySpec(shared, "AES"), IvParameterSpec(ByteArray(16))); doFinal(ct) }
    } else {
        Cipher.getInstance("AES/CBC/NoPadding").run { init(Cipher.DECRYPT_MODE, SecretKeySpec(shared.copyOfRange(32, 64), "AES"), IvParameterSpec(ct.copyOf(16))); doFinal(ct.copyOfRange(16, ct.size)) }
    }
}
