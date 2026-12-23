// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.webauthn

import org.vibeos.vibepass.cbor.Cbor
import org.vibeos.vibepass.cbor.bytes
import org.vibeos.vibepass.cbor.int
import java.math.BigInteger
import java.security.KeyFactory
import java.security.spec.RSAPublicKeySpec

/** COSE keys (RFC 9052 / 9053) and their SubjectPublicKeyInfo DER, as Chromium derives it (value_conversions.cc L686–707). */
object Cose {
    const val ES256 = -7L
    const val EDDSA = -8L
    const val RS256 = -257L

    /** SPKI prefix for an uncompressed P-256 point: SEQ{ SEQ{ id-ecPublicKey, prime256v1 }, BIT STRING 00 04||x||y }. */
    private val P256_SPKI_PREFIX = org.vibeos.vibepass.util.hex("3059301306072a8648ce3d020106082a8648ce3d030107034200")
    /** SPKI prefix for Ed25519: SEQ{ SEQ{ id-Ed25519 }, BIT STRING 00 || key }. */
    private val ED25519_SPKI_PREFIX = org.vibeos.vibepass.util.hex("302a300506032b6570032100")

    fun es256FromUncompressed(point: ByteArray): Map<Int, Any> {
        require(point.size == 65 && point[0].toInt() == 0x04) { "not an uncompressed P-256 point" }
        return mapOf(1 to 2, 3 to ES256, -1 to 1, -2 to point.copyOfRange(1, 33), -3 to point.copyOfRange(33, 65))
    }

    /**
     * SPKI prefixes of ML-DSA public keys: SEQ{ SEQ{ id-ml-dsa-44/65/87 (2.16.840.1.101.3.4.3.17/18/19) }, BIT STRING 00 ||
     * key } (RFC 9881), 22 bytes each; as Conscrypt encodes them.
     */
    private val ML_DSA_SPKI_PREFIX = mapOf(
        -48L to org.vibeos.vibepass.util.hex("30820532300b06096086480165030403110382052100"),
        -49L to org.vibeos.vibepass.util.hex("308207b2300b0609608648016503040312038207a100"),
        -50L to org.vibeos.vibepass.util.hex("30820a32300b060960864801650304031303820a2100"),
    )
    /** ML-DSA public key sizes (FIPS 204 Table 2; RFC 9964 Table 1). */
    private val ML_DSA_PUB_SIZE = mapOf(-48L to 1312, -49L to 1952, -50L to 2592)

    /** COSE AKP key (RFC 9964 §3): kty 7, alg, pub (-1) = the raw ML-DSA public key. */
    fun akp(alg: Long, pub: ByteArray): Map<Int, Any> {
        require(ML_DSA_PUB_SIZE[alg] == pub.size) { "not an ML-DSA public key for $alg" }
        return mapOf(1 to 7, 3 to alg, -1 to pub)
    }

    /** The raw ML-DSA public key inside a Conscrypt SPKI encoding. */
    fun rawMlDsaPublicKey(alg: Long, spki: ByteArray): ByteArray {
        val prefix = ML_DSA_SPKI_PREFIX[alg] ?: throw IllegalArgumentException("not ML-DSA: $alg")
        require(spki.size == prefix.size + ML_DSA_PUB_SIZE.getValue(alg) && spki.copyOf(prefix.size).contentEquals(prefix)) {
            "unexpected ML-DSA SubjectPublicKeyInfo"
        }
        return spki.copyOfRange(prefix.size, spki.size)
    }

    fun algorithm(key: Map<*, *>): Long? = key.int(3)

    /** SPKI DER of the COSE key, or null for algorithms not handled (the field is optional for those in Chromium). */
    fun spki(key: Map<*, *>): ByteArray? = when (algorithm(key)) {
        ES256 -> {
            val x = key.bytes(-2); val y = key.bytes(-3)
            if (key.int(1) == 2L && key.int(-1) == 1L && x?.size == 32 && y?.size == 32) P256_SPKI_PREFIX + byteArrayOf(4) + x + y else null
        }
        EDDSA -> {
            val x = key.bytes(-2)
            if (key.int(1) == 1L && key.int(-1) == 6L && x?.size == 32) ED25519_SPKI_PREFIX + x else null
        }
        RS256 -> {
            val n = key.bytes(-1); val e = key.bytes(-2)
            if (key.int(1) == 3L && n != null && e != null) {
                KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(BigInteger(1, n), BigInteger(1, e))).encoded
            } else null
        }
        in ML_DSA_SPKI_PREFIX.keys -> {
            val pub = key.bytes(-1)
            val alg = algorithm(key)!!
            if (key.int(1) == 7L && pub != null && pub.size == ML_DSA_PUB_SIZE[alg]) ML_DSA_SPKI_PREFIX.getValue(alg) + pub else null
        }
        else -> null
    }
}

/** Parsed authenticator data (WebAuthn L3 §6.1). */
class AuthData(val raw: ByteArray) {
    val rpIdHash: ByteArray
    val flags: Int
    val signCount: Long
    val aaguid: ByteArray?
    val credentialId: ByteArray?
    val coseKey: Map<*, *>?
    val extensions: Map<*, *>?

    init {
        if (raw.size < 37) throw IllegalArgumentException("authData too short")
        rpIdHash = raw.copyOf(32)
        flags = raw[32].toInt() and 0xFF
        signCount = ((raw[33].toLong() and 0xFF) shl 24) or ((raw[34].toLong() and 0xFF) shl 16) or
            ((raw[35].toLong() and 0xFF) shl 8) or (raw[36].toLong() and 0xFF)
        var off = 37
        if (flags and FLAG_AT != 0) {
            if (raw.size < off + 18) throw IllegalArgumentException("attested credential data truncated")
            aaguid = raw.copyOfRange(off, off + 16)
            val len = ((raw[off + 16].toInt() and 0xFF) shl 8) or (raw[off + 17].toInt() and 0xFF)
            off += 18
            if (raw.size < off + len) throw IllegalArgumentException("credential id truncated")
            credentialId = raw.copyOfRange(off, off + len)
            off += len
            val (key, next) = Cbor.decodePrefix(raw, off)
            coseKey = key as? Map<*, *> ?: throw IllegalArgumentException("credential public key is not a map")
            off = next
        } else {
            aaguid = null; credentialId = null; coseKey = null
        }
        if (flags and FLAG_ED != 0) {
            val (ext, next) = Cbor.decodePrefix(raw, off)
            extensions = ext as? Map<*, *>
            off = next
        } else {
            extensions = null
        }
        if (off != raw.size) throw IllegalArgumentException("trailing bytes in authData")
    }

    companion object {
        const val FLAG_UP = 0x01
        const val FLAG_UV = 0x04
        const val FLAG_AT = 0x40
        const val FLAG_ED = 0x80
    }
}
