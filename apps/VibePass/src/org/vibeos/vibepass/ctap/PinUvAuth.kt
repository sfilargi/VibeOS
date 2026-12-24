// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ctap

import org.vibeos.vibepass.cbor.bytes
import org.vibeos.vibepass.cbor.int
import org.vibeos.vibepass.cbor.map
import org.vibeos.vibepass.util.sha256
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * PIN/UV auth protocols 1 and 2 (CTAP 2.3 §6.5.6 `#pinProto1`, §6.5.7 `#pinProto2`).
 * Reference: python-fido2 fido2/ctap2/pin.py L105–204 (ref/src/python-fido2).
 */
sealed class PinUvAuthProtocol(val version: Int) {

    /** ECDH P-256 key pair of the platform; [keyPairProvider] is replaceable for test vectors. */
    var keyPairProvider: () -> KeyPair = {
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    }

    /** Platform COSE key `{1:2, 3:-25, -1:1, -2:x, -3:y}` and the shared secret for the authenticator's key. */
    fun encapsulate(peerCose: Map<*, *>): Pair<Map<Int, Any>, ByteArray> {
        val kp = keyPairProvider()
        val pub = kp.public as ECPublicKey
        val px = peerCose.bytes(-2) ?: throw CtapException(CtapStatus.INVALID_PARAMETER)
        val py = peerCose.bytes(-3) ?: throw CtapException(CtapStatus.INVALID_PARAMETER)
        val peer = KeyFactory.getInstance("EC").generatePublic(
            ECPublicKeySpec(ECPoint(BigInteger(1, px), BigInteger(1, py)), pub.params)
        )
        val z = KeyAgreement.getInstance("ECDH").run { init(kp.private); doPhase(peer, true); generateSecret() }
        val platform = mapOf(
            1 to 2, 3 to -25, -1 to 1,
            -2 to fixed32(pub.w.affineX), -3 to fixed32(pub.w.affineY),
        )
        return platform to kdf(fixed32(BigInteger(1, z)))
    }

    abstract fun kdf(z: ByteArray): ByteArray
    abstract fun encrypt(shared: ByteArray, plaintext: ByteArray): ByteArray
    abstract fun decrypt(shared: ByteArray, ciphertext: ByteArray): ByteArray
    abstract fun authenticate(key: ByteArray, message: ByteArray): ByteArray

    object V1 : PinUvAuthProtocol(1) {
        override fun kdf(z: ByteArray) = sha256(z)
        override fun encrypt(shared: ByteArray, plaintext: ByteArray) = aesCbc(Cipher.ENCRYPT_MODE, shared, ByteArray(16), plaintext)
        override fun decrypt(shared: ByteArray, ciphertext: ByteArray) = aesCbc(Cipher.DECRYPT_MODE, shared, ByteArray(16), ciphertext)
        override fun authenticate(key: ByteArray, message: ByteArray) = hmac(key, message).copyOf(16)
    }

    object V2 : PinUvAuthProtocol(2) {
        private val random = SecureRandom()

        override fun kdf(z: ByteArray): ByteArray {
            val salt = ByteArray(32)
            return hkdf(salt, z, "CTAP2 HMAC key".toByteArray()) + hkdf(salt, z, "CTAP2 AES key".toByteArray())
        }

        override fun encrypt(shared: ByteArray, plaintext: ByteArray): ByteArray {
            val iv = ByteArray(16).also { random.nextBytes(it) }
            return iv + aesCbc(Cipher.ENCRYPT_MODE, shared.copyOfRange(32, 64), iv, plaintext)
        }

        override fun decrypt(shared: ByteArray, ciphertext: ByteArray): ByteArray {
            if (ciphertext.size < 16) throw CtapException(CtapStatus.INVALID_LENGTH)
            return aesCbc(Cipher.DECRYPT_MODE, shared.copyOfRange(32, 64), ciphertext.copyOf(16), ciphertext.copyOfRange(16, ciphertext.size))
        }

        /** HMAC-SHA-256 with the first 32 bytes of the key (HMAC key half of the shared secret, or the token). */
        override fun authenticate(key: ByteArray, message: ByteArray) = hmac(key.copyOf(32), message)
    }

    companion object {
        fun of(version: Int): PinUvAuthProtocol = if (version == 2) V2 else V1

        fun fixed32(v: BigInteger): ByteArray {
            val b = v.toByteArray()
            return when {
                b.size == 32 -> b
                b.size > 32 -> b.copyOfRange(b.size - 32, b.size)
                else -> ByteArray(32 - b.size) + b
            }
        }

        fun hmac(key: ByteArray, msg: ByteArray): ByteArray =
            Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(msg) }

        /** HKDF-SHA-256 (RFC 5869) with L = 32. */
        fun hkdf(salt: ByteArray, ikm: ByteArray, info: ByteArray): ByteArray {
            val prk = hmac(salt, ikm)
            return hmac(prk, info + byteArrayOf(1))
        }

        fun aesCbc(mode: Int, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray =
            Cipher.getInstance("AES/CBC/NoPadding").run { init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv)); doFinal(data) }
    }
}

/**
 * authenticatorClientPin operations (CTAP 2.3 §6.5). One instance per tap: the key forgets tokens on power loss.
 */
class ClientPin(private val ctap: CtapClient, private val info: AuthenticatorInfo) {

    val protocol: PinUvAuthProtocol = PinUvAuthProtocol.of(info.pinProtocol)

    /** Remaining PIN retries (subcommand 0x01, response key 0x03). */
    fun getRetries(): Int =
        ctap.clientPin(mapOf(0x01 to protocol.version, 0x02 to SUB_GET_RETRIES)).int(0x03)?.toInt() ?: -1

    /** Platform COSE key and shared secret from getKeyAgreement: for PIN tokens and the hmac-secret extension. */
    fun keyAgreement(): Pair<Map<Int, Any>, ByteArray> {
        val r = ctap.clientPin(mapOf(0x01 to protocol.version, 0x02 to SUB_GET_KEY_AGREEMENT))
        val peer = r.map(0x01) ?: throw CtapException(CtapStatus.MISSING_PARAMETER)
        return protocol.encapsulate(peer)
    }

    /**
     * pinUvAuthToken for [permissions] and [rpId]: subcommand 0x09 when the key supports permissions
     * (getInfo option `pinUvAuthToken`), otherwise 0x05 without permissions / rpId (CTAP 2.3 §6.5.5.7;
     * python-fido2 ctap2/pin.py L307–314). One PIN attempt per call; errors propagate (no silent retry).
     */
    fun getPinToken(pin: String, permissions: Int, rpId: String?): ByteArray {
        val (platformKey, shared) = keyAgreement()
        val pinHashEnc = protocol.encrypt(shared, pinHash(pin))
        val params = if (info.pinUvAuthToken) {
            mapOf(
                0x01 to protocol.version, 0x02 to SUB_GET_TOKEN_WITH_PERMISSIONS, 0x03 to platformKey,
                0x06 to pinHashEnc, 0x09 to permissions, 0x0A to rpId,
            )
        } else {
            mapOf(0x01 to protocol.version, 0x02 to SUB_GET_PIN_TOKEN, 0x03 to platformKey, 0x06 to pinHashEnc)
        }
        val r = ctap.clientPin(params)
        val enc = r.bytes(0x02) ?: throw CtapException(CtapStatus.MISSING_PARAMETER)
        return protocol.decrypt(shared, enc)
    }

    /** pinUvAuthParam = authenticate(token, clientDataHash). */
    fun authParam(token: ByteArray, clientDataHash: ByteArray): ByteArray = protocol.authenticate(token, clientDataHash)

    companion object {
        const val SUB_GET_RETRIES = 0x01
        const val SUB_GET_KEY_AGREEMENT = 0x02
        const val SUB_GET_PIN_TOKEN = 0x05
        const val SUB_GET_TOKEN_WITH_PERMISSIONS = 0x09
        const val PERMISSION_MC = 0x01
        const val PERMISSION_GA = 0x02

        /** LEFT(SHA-256(PIN), 16) of the PIN in Unicode Normalization Form C, UTF-8 (CTAP 2.3 §6.5.1). */
        fun pinHash(pin: String): ByteArray =
            sha256(Normalizer.normalize(pin, Normalizer.Form.NFC).toByteArray(Charsets.UTF_8)).copyOf(16)

        /** Minimum PIN length check before spending a retry: 4 code points, at most 63 bytes UTF-8 (CTAP 2.3 §6.5.1). */
        fun pinAcceptable(pin: String, minLength: Int = 4): Boolean {
            val nfc = Normalizer.normalize(pin, Normalizer.Form.NFC)
            return nfc.codePointCount(0, nfc.length) >= minLength && nfc.toByteArray(Charsets.UTF_8).size <= 63
        }
    }
}
