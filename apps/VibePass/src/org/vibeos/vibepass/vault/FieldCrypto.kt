// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.vault

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM for one field record: nonce (12 bytes) ‖ ciphertext ‖ tag (16 bytes), random nonce per write
 * (NIST SP 800-38D §8.2.2). The associated data binds the ciphertext to its item, field and timestamp, so a
 * record cannot be moved to another item or field, or replayed under another timestamp, without failing to open.
 * Same construction as Bitwarden's per-field EncStrings and Aegis' per-entry encryption, with GCM's own tag in
 * place of Bitwarden's separate HMAC.
 */
object FieldCrypto {
    private const val VERSION = "vibepass/v1"
    private const val NONCE = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    class Tampered : GeneralSecurityException("record does not open")

    fun seal(key: SecretKey, item: String, field: String, hlc: String, plaintext: String): ByteArray {
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
        c.updateAAD(aad(item, field, hlc))
        return nonce + c.doFinal(plaintext.toByteArray(Charsets.UTF_8))
    }

    fun open(key: SecretKey, item: String, field: String, hlc: String, sealed: ByteArray): String {
        if (sealed.size < NONCE + TAG_BITS / 8) throw Tampered()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, NONCE))
        c.updateAAD(aad(item, field, hlc))
        return try {
            c.doFinal(sealed, NONCE, sealed.size - NONCE).toString(Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            throw Tampered()
        }
    }

    private fun aad(item: String, field: String, hlc: String): ByteArray =
        listOf(VERSION, item, field, hlc).joinToString("\u0000").toByteArray(Charsets.UTF_8)
}
