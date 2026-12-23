// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The key that wraps the vault key: AES-256-GCM in StrongBox, usable only right after the owner's fingerprint or
 * screen-lock PIN for that one operation (per-use authentication through BiometricPrompt's CryptoObject), only while
 * the phone is unlocked, and kept when a fingerprint is added (the PIN can always unlock it). No fallback: a phone
 * without StrongBox gets an error, never a weaker key (owner's passkey decision of 2026-12-22 applies here too).
 *
 * The same scheme as Bitwarden's "unlock with biometrics" (the user key encrypted by a Keystore cipher) and
 * KeePassDX's advanced unlock, with the cipher bound to authentication per use instead of a time window.
 * Android references: KeyGenParameterSpec.Builder#setUserAuthenticationParameters(0, …) and
 * BiometricPrompt.CryptoObject (developer.android.com/privacy-and-security/keystore, "Require user authentication").
 */
object VaultKeys {
    const val ALIAS = "vibepass_vault_wrap_v1"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun keyStore() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    /** Replaces any earlier wrapping key (setup only). */
    fun createWrapKey(): SecretKey {
        keyStore().deleteEntry(ALIAS)
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setIsStrongBoxBacked(true)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
            .setInvalidatedByBiometricEnrollment(false)
            .setUnlockedDeviceRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }

    fun hasWrapKey(): Boolean = keyStore().containsAlias(ALIAS)

    private fun wrapKey(): SecretKey = keyStore().getKey(ALIAS, null) as SecretKey

    /** Cipher for setup; the Keystore picks the nonce (read it from [Cipher.getIV] after authentication). */
    fun encryptCipher(): Cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, wrapKey()) }

    /** Cipher for unlock. Throws KeyPermanentlyInvalidatedException if the screen lock was removed. */
    fun decryptCipher(iv: ByteArray): Cipher =
        Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, iv)) }
}
