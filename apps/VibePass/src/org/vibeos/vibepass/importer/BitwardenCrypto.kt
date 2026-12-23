// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.importer

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.KeyParameter
import org.json.JSONObject
import org.vibeos.vibepass.util.sha256
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Opening a Bitwarden password-protected export, as Bitwarden does (sdk-internal bitwarden-exporters
 * encrypted_json.rs + bitwarden-crypto keys/pin_key.rs, kdf.rs, utils.rs; clients importer
 * bitwarden-password-protected-importer.ts, password-protected-kdf-config.ts; KeePassXC BitwardenReader.cpp):
 *
 * - key material = PBKDF2-HMAC-SHA256(password, salt, iterations) or Argon2id v1.3(password, SHA-256(salt), t, m MiB,
 *   p), 32 bytes. The salt is the export's base64 salt *string* as bytes, not the decoded bytes.
 * - enc key = HKDF-Expand(material, "enc", 32), mac key = HKDF-Expand(material, "mac", 32) (RFC 5869 §2.3, one block).
 * - `encKeyValidation_DO_NOT_EDIT` and `data` are EncString type 2: "2.<iv>|<ciphertext>|<mac>", AES-256-CBC with
 *   PKCS#7 padding, HMAC-SHA256(mac key, iv ‖ ciphertext). The MAC is checked before decrypting.
 *
 * The file is untrusted, so the KDF parameters are checked against Bitwarden's import bounds before anything is
 * derived (Argon2's memory size would otherwise be the file's choice).
 */
object BitwardenCrypto {

    sealed interface Kdf {
        data class Pbkdf2(val iterations: Int) : Kdf
        data class Argon2id(val iterations: Int, val memoryMiB: Int, val parallelism: Int) : Kdf
    }

    /** Wrong password: the key validation string does not authenticate. */
    class WrongPassword : GeneralSecurityException("wrong password")

    /** Bounds from clients password-protected-kdf-config.ts (import floors) and legacy-crypto kdf-config.ts (maxima). */
    const val PBKDF2_MIN = 5_000
    const val PBKDF2_MAX = 2_000_000
    val ARGON2_ITERATIONS = 2..10
    val ARGON2_MEMORY_MIB = 16..1024
    val ARGON2_PARALLELISM = 1..16

    /** The KDF of a password-protected export, or null when its parameters are outside Bitwarden's bounds. */
    fun kdf(o: JSONObject): Kdf? {
        fun int(k: String): Int? = if (o.isNull(k) || !o.has(k)) null else (o.get(k) as? Number)?.toInt()
        return when (int("kdfType")) {
            0 -> int("kdfIterations")?.takeIf { it in PBKDF2_MIN..PBKDF2_MAX }?.let { Kdf.Pbkdf2(it) }
            1 -> {
                val t = int("kdfIterations")
                val m = int("kdfMemory")
                val p = int("kdfParallelism")
                if (t != null && m != null && p != null && t in ARGON2_ITERATIONS && m in ARGON2_MEMORY_MIB && p in ARGON2_PARALLELISM) {
                    Kdf.Argon2id(t, m, p)
                } else {
                    null
                }
            }
            else -> null
        }
    }

    /** Bytes of Java heap the KDF needs (Argon2 holds its whole memory as 1 KiB blocks). */
    fun memoryNeeded(kdf: Kdf): Long = when (kdf) {
        is Kdf.Pbkdf2 -> 0
        is Kdf.Argon2id -> kdf.memoryMiB.toLong() shl 20
    }

    class Keys(val enc: ByteArray, val mac: ByteArray)

    /** pin_key.rs PinKey::derive + utils.rs stretch_key. */
    fun deriveKeys(password: String, salt: String, kdf: Kdf): Keys {
        val pw = password.toByteArray(Charsets.UTF_8)
        val s = salt.toByteArray(Charsets.UTF_8)
        val material = when (kdf) {
            is Kdf.Pbkdf2 -> PKCS5S2ParametersGenerator(SHA256Digest()).run {
                init(pw, s, kdf.iterations)
                (generateDerivedMacParameters(256) as KeyParameter).key
            }
            is Kdf.Argon2id -> ByteArray(32).also { out ->
                Argon2BytesGenerator().apply {
                    init(
                        Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                            .withIterations(kdf.iterations)
                            .withMemoryAsKB(kdf.memoryMiB * 1024)
                            .withParallelism(kdf.parallelism)
                            .withSalt(sha256(s))
                            .build(),
                    )
                }.generateBytes(pw, out)
            }
        }
        return try {
            Keys(hkdfExpand32(material, "enc".toByteArray()), hkdfExpand32(material, "mac".toByteArray()))
        } finally {
            material.fill(0)
            pw.fill(0)
        }
    }

    /** RFC 5869 §2.3 HKDF-Expand for L = 32 = HashLen: T(1) = HMAC-Hash(PRK, info ‖ 0x01). */
    fun hkdfExpand32(prk: ByteArray, info: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(prk, "HmacSHA256"))
            update(info)
            update(1)
            doFinal()
        }

    /** Decrypts an EncString type 2. Throws [GeneralSecurityException] when it does not authenticate. */
    fun decrypt(encString: String, keys: Keys): ByteArray {
        val dot = encString.indexOf('.')
        if (dot < 0 || encString.substring(0, dot) != "2") throw GeneralSecurityException("unsupported EncString type")
        val parts = encString.substring(dot + 1).split('|')
        if (parts.size != 3) throw GeneralSecurityException("bad EncString")
        val (iv, ct, mac) = try {
            parts.map { Base64.getDecoder().decode(it) }
        } catch (e: IllegalArgumentException) {
            throw GeneralSecurityException("bad EncString", e)
        }
        if (iv.size != 16 || mac.size != 32) throw GeneralSecurityException("bad EncString")
        val expected = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(keys.mac, "HmacSHA256"))
            update(iv)
            doFinal(ct)
        }
        if (!MessageDigest.isEqual(expected, mac)) throw GeneralSecurityException("EncString MAC mismatch")
        return Cipher.getInstance("AES/CBC/PKCS5Padding").run {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(keys.enc, "AES"), IvParameterSpec(iv))
            doFinal(ct)
        }
    }

    /**
     * Opens a password-protected export: checks the password with `encKeyValidation_DO_NOT_EDIT` first, as Bitwarden
     * does, then decrypts `data` (the plain JSON export). Throws [WrongPassword].
     */
    fun open(o: JSONObject, kdf: Kdf, password: String): String {
        if (password.isBlank()) throw WrongPassword()
        val keys = deriveKeys(password, o.getString("salt"), kdf)
        try {
            decrypt(o.getString("encKeyValidation_DO_NOT_EDIT"), keys)
        } catch (e: GeneralSecurityException) {
            throw WrongPassword()
        }
        return String(decrypt(o.getString("data"), keys), Charsets.UTF_8)
    }
}
