/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and decrypts account passwords for [AccountStore].
 *
 * Production always uses [AndroidKeyStorePasswordCipher]; host Robolectric tests may inject
 * an in-memory test double. Never falls back to storing reversible plaintext.
 */
interface PasswordCipher {
    @Throws(IOException::class)
    fun encrypt(plain: String): Pair<String, String>

    @Throws(IOException::class)
    fun decrypt(encoded: String, ivEncoded: String): String

    /** Decrypts ciphertext wrapped under the legacy r36 KeyStore alias during OTA migration. */
    @Throws(IOException::class)
    fun decryptLegacy(encoded: String, ivEncoded: String): String = decrypt(encoded, ivEncoded)

    /** Deletes the legacy r36 KeyStore alias once re-encryption has committed. */
    fun deleteLegacyKey() = Unit
}

/**
 * Hardware/TEE-backed Android Keystore AES-256-GCM password cipher.
 * Throws [IOException] on any Keystore or cryptographic failure so callers refuse to persist
 * unencrypted credentials.
 */
object AndroidKeyStorePasswordCipher : PasswordCipher {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "vibe_mail_account_key"
    // Legacy r36 KeyStore alias read once during OTA re-encryption to KEY_ALIAS, then deleted.
    private const val LEGACY_KEY_ALIAS = "rams_mail_account_key"

    @Throws(IOException::class)
    override fun encrypt(plain: String): Pair<String, String> = try {
        val key = getOrCreateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        val encStr = Base64.encodeToString(ct, Base64.NO_WRAP)
        val ivStr = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        encStr to ivStr
    } catch (e: Exception) {
        throw IOException("Could not store the password securely on this phone.", e)
    }

    @Throws(IOException::class)
    override fun decrypt(encoded: String, ivEncoded: String): String =
        decryptWithKey(getOrCreateKey(), encoded, ivEncoded)

    @Throws(IOException::class)
    override fun decryptLegacy(encoded: String, ivEncoded: String): String {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val legacyKey = ks.getKey(LEGACY_KEY_ALIAS, null) as? SecretKey
            ?: throw IOException("Legacy mail account key not found.")
        return decryptWithKey(legacyKey, encoded, ivEncoded)
    }

    override fun deleteLegacyKey() {
        try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(LEGACY_KEY_ALIAS)) {
                ks.deleteEntry(LEGACY_KEY_ALIAS)
            }
        } catch (_: Exception) {
            // Best-effort cleanup of retired legacy key alias.
        }
    }

    @Throws(IOException::class)
    private fun decryptWithKey(key: SecretKey, encoded: String, ivEncoded: String): String = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = Base64.decode(ivEncoded, Base64.NO_WRAP)
        val ct = Base64.decode(encoded, Base64.NO_WRAP)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        String(cipher.doFinal(ct), StandardCharsets.UTF_8)
    } catch (e: Exception) {
        throw IOException("Could not unlock the saved password on this phone.", e)
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }
}

/**
 * Persists the user's [MailAccount] in app-private storage, wrapping the account password
 * with an Android Keystore AES-256-GCM key on device. Refuses to save if encryption fails
 * and never stores a reversible plaintext password. Never logs credentials.
 */
class AccountStore(
    context: Context,
    private val cipher: PasswordCipher = AndroidKeyStorePasswordCipher,
) {

    private val appContext = context.applicationContext ?: context
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        migrateLegacyAccountIfNeeded()
    }

    /**
     * One-time, idempotent migration from legacy r36 SharedPreferences (`rams_mail_account`) and
     * KeyStore alias (`rams_mail_account_key`) to `vibe_mail_account` / `vibe_mail_account_key`.
     * Decrypts with the legacy key, re-encrypts with the new key, commits synchronously, and only
     * then deletes the legacy preferences and legacy KeyStore entry.
     */
    private fun migrateLegacyAccountIfNeeded() {
        val oldPrefs = appContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
        if (oldPrefs.all.isEmpty()) {
            return
        }
        val alreadyMigrated = !prefs.getString(KEY_EMAIL, null).isNullOrBlank()
        if (alreadyMigrated) {
            oldPrefs.edit().clear().commit()
            appContext.deleteSharedPreferences(LEGACY_PREFS_NAME)
            cipher.deleteLegacyKey()
            return
        }
        val oldEmail = oldPrefs.getString(KEY_EMAIL, null)?.trim().orEmpty()
        val oldEnc = oldPrefs.getString(KEY_PASSWORD_ENC, null)
        val oldIv = oldPrefs.getString(KEY_PASSWORD_IV, null)
        if (oldEmail.isEmpty() || oldEnc.isNullOrEmpty() || oldIv.isNullOrEmpty()) {
            oldPrefs.edit().clear().commit()
            appContext.deleteSharedPreferences(LEGACY_PREFS_NAME)
            cipher.deleteLegacyKey()
            return
        }
        val (newEnc, newIv) = try {
            val plain = cipher.decryptLegacy(oldEnc, oldIv)
            cipher.encrypt(plain)
        } catch (_: IOException) {
            // Preserve legacy prefs and key if decryption/re-encryption fails.
            return
        }
        val committed = prefs.edit().apply {
            putString(KEY_EMAIL, oldEmail)
            putString(KEY_DISPLAY_NAME, oldPrefs.getString(KEY_DISPLAY_NAME, "").orEmpty())
            putString(KEY_USERNAME, oldPrefs.getString(KEY_USERNAME, "").orEmpty())
            putString(KEY_PASSWORD_ENC, newEnc)
            putString(KEY_PASSWORD_IV, newIv)
            putString(KEY_IMAP_HOST, oldPrefs.getString(KEY_IMAP_HOST, "").orEmpty())
            putInt(KEY_IMAP_PORT, oldPrefs.getInt(KEY_IMAP_PORT, 993))
            putString(KEY_IMAP_TLS, TlsMode.fromStorage(oldPrefs.getString(KEY_IMAP_TLS, null)).name)
            putString(KEY_SMTP_HOST, oldPrefs.getString(KEY_SMTP_HOST, "").orEmpty())
            putInt(KEY_SMTP_PORT, oldPrefs.getInt(KEY_SMTP_PORT, 465))
            putString(KEY_SMTP_TLS, TlsMode.fromStorage(oldPrefs.getString(KEY_SMTP_TLS, null)).name)
            putString(KEY_INBOX_FOLDER, oldPrefs.getString(KEY_INBOX_FOLDER, "INBOX") ?: "INBOX")
            putString(KEY_DRAFTS_FOLDER, oldPrefs.getString(KEY_DRAFTS_FOLDER, "Drafts") ?: "Drafts")
            putString(KEY_SENT_FOLDER, oldPrefs.getString(KEY_SENT_FOLDER, "Sent") ?: "Sent")
            putString(KEY_TRASH_FOLDER, oldPrefs.getString(KEY_TRASH_FOLDER, "Trash") ?: "Trash")
            putString(KEY_ARCHIVE_FOLDER, oldPrefs.getString(KEY_ARCHIVE_FOLDER, "Archive") ?: "Archive")
        }.commit()
        if (committed) {
            oldPrefs.edit().clear().commit()
            appContext.deleteSharedPreferences(LEGACY_PREFS_NAME)
            cipher.deleteLegacyKey()
        }
    }

    fun load(): MailAccount? {
        if (prefs.contains(LEGACY_KEY_PASSWORD_FALLBACK)) {
            prefs.edit().remove(LEGACY_KEY_PASSWORD_FALLBACK).apply()
        }
        val email = prefs.getString(KEY_EMAIL, null)?.trim().orEmpty()
        val imapHost = prefs.getString(KEY_IMAP_HOST, null)?.trim().orEmpty()
        val smtpHost = prefs.getString(KEY_SMTP_HOST, null)?.trim().orEmpty()
        if (email.isEmpty() || imapHost.isEmpty() || smtpHost.isEmpty()) return null

        val enc = prefs.getString(KEY_PASSWORD_ENC, null)
        val iv = prefs.getString(KEY_PASSWORD_IV, null)
        if (enc.isNullOrEmpty() || iv.isNullOrEmpty()) return null

        val password = try {
            cipher.decrypt(enc, iv)
        } catch (_: IOException) {
            return null
        }

        return MailAccount(
            emailAddress = email,
            displayName = prefs.getString(KEY_DISPLAY_NAME, "").orEmpty(),
            username = prefs.getString(KEY_USERNAME, "").orEmpty(),
            password = password,
            imapHost = imapHost,
            imapPort = prefs.getInt(KEY_IMAP_PORT, 993),
            imapTls = TlsMode.fromStorage(prefs.getString(KEY_IMAP_TLS, null)),
            smtpHost = smtpHost,
            smtpPort = prefs.getInt(KEY_SMTP_PORT, 465),
            smtpTls = TlsMode.fromStorage(prefs.getString(KEY_SMTP_TLS, null)),
            inboxFolder = prefs.getString(KEY_INBOX_FOLDER, "INBOX") ?: "INBOX",
            draftsFolder = prefs.getString(KEY_DRAFTS_FOLDER, "Drafts") ?: "Drafts",
            sentFolder = prefs.getString(KEY_SENT_FOLDER, "Sent") ?: "Sent",
            trashFolder = prefs.getString(KEY_TRASH_FOLDER, "Trash") ?: "Trash",
            archiveFolder = prefs.getString(KEY_ARCHIVE_FOLDER, "Archive") ?: "Archive",
        )
    }

    @Throws(IOException::class)
    fun save(account: MailAccount) {
        if (prefs.contains(LEGACY_KEY_PASSWORD_FALLBACK)) {
            prefs.edit().remove(LEGACY_KEY_PASSWORD_FALLBACK).apply()
        }
        val (encStr, ivStr) = cipher.encrypt(account.password)
        prefs.edit().apply {
            putString(KEY_EMAIL, account.emailAddress.trim())
            putString(KEY_DISPLAY_NAME, account.displayName.trim())
            putString(KEY_USERNAME, account.username.trim())
            putString(KEY_PASSWORD_ENC, encStr)
            putString(KEY_PASSWORD_IV, ivStr)
            remove(LEGACY_KEY_PASSWORD_FALLBACK)
            putString(KEY_IMAP_HOST, account.imapHost.trim())
            putInt(KEY_IMAP_PORT, account.imapPort)
            putString(KEY_IMAP_TLS, account.imapTls.name)
            putString(KEY_SMTP_HOST, account.smtpHost.trim())
            putInt(KEY_SMTP_PORT, account.smtpPort)
            putString(KEY_SMTP_TLS, account.smtpTls.name)
            putString(KEY_INBOX_FOLDER, account.inboxFolder)
            putString(KEY_DRAFTS_FOLDER, account.draftsFolder)
            putString(KEY_SENT_FOLDER, account.sentFolder)
            putString(KEY_TRASH_FOLDER, account.trashFolder)
            putString(KEY_ARCHIVE_FOLDER, account.archiveFolder)
        }.apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val PREFS_NAME = "vibe_mail_account"
        // Legacy r36 SharedPreferences name migrated once (with KeyStore re-encryption) to PREFS_NAME.
        const val LEGACY_PREFS_NAME = "rams_mail_account"
        const val LEGACY_KEY_PASSWORD_FALLBACK = "password_fb"

        private const val KEY_EMAIL = "email"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD_ENC = "password_enc"
        private const val KEY_PASSWORD_IV = "password_iv"
        private const val KEY_IMAP_HOST = "imap_host"
        private const val KEY_IMAP_PORT = "imap_port"
        private const val KEY_IMAP_TLS = "imap_tls"
        private const val KEY_SMTP_HOST = "smtp_host"
        private const val KEY_SMTP_PORT = "smtp_port"
        private const val KEY_SMTP_TLS = "smtp_tls"
        private const val KEY_INBOX_FOLDER = "inbox_folder"
        private const val KEY_DRAFTS_FOLDER = "drafts_folder"
        private const val KEY_SENT_FOLDER = "sent_folder"
        private const val KEY_TRASH_FOLDER = "trash_folder"
        private const val KEY_ARCHIVE_FOLDER = "archive_folder"
    }
}
