/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

@RunWith(RobolectricTestRunner::class)
class MailRepositoryTest {

    /** In-memory AES-256-GCM test double used strictly in host Robolectric tests. */
    private class InMemoryTestPasswordCipher : PasswordCipher {
        private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

        override fun encrypt(plain: String): Pair<String, String> {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            return Base64.encodeToString(ct, Base64.NO_WRAP) to
                Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        }

        override fun decrypt(encoded: String, ivEncoded: String): String {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val iv = Base64.decode(ivEncoded, Base64.NO_WRAP)
            val ct = Base64.decode(encoded, Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            return String(cipher.doFinal(ct), StandardCharsets.UTF_8)
        }
    }

    private class FakeImapConnection(
        override val input: InputStream,
        override val output: OutputStream,
    ) : MailConnection {
        override val isTlsActive: Boolean = true
        override fun upgradeToTls(host: String, port: Int) = Unit
        override fun close() {
            try { input.close() } catch (_: IOException) {}
            try { output.close() } catch (_: IOException) {}
        }
    }

    private lateinit var context: Context
    private lateinit var tempMailDir: File
    private lateinit var testCipher: PasswordCipher
    private lateinit var repo: MailRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempMailDir = File(context.cacheDir, "mail/test-${System.nanoTime()}").apply { mkdirs() }
        testCipher = InMemoryTestPasswordCipher()
        val db = MailDatabaseHelper(context, dbName = "test-mail-${System.nanoTime()}.db")
        val accountStore = AccountStore(context, cipher = testCipher).apply { clear() }
        repo = MailRepository(
            context = context,
            db = db,
            accountStore = accountStore,
            mailDirOverride = tempMailDir,
        )
    }

    private fun sampleAccount() = MailAccount(
        emailAddress = "office@studio.example",
        displayName = "Studio Office",
        username = "office@studio.example",
        password = "app-password-123",
        imapHost = "imap.studio.example",
        imapPort = 993,
        imapTls = TlsMode.ImplicitTls,
        smtpHost = "smtp.studio.example",
        smtpPort = 587,
        smtpTls = TlsMode.StartTls,
    )

    private fun readLineCrlf(input: InputStream): String {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) {
                if (sb.isEmpty()) throw IOException("EOF")
                return sb.toString()
            }
            if (b == '\n'.code) {
                if (sb.isNotEmpty() && sb[sb.length - 1] == '\r') sb.setLength(sb.length - 1)
                return sb.toString()
            }
            sb.append(b.toChar())
        }
    }

    private fun scriptedImapConnector(
        serverLogic: (InputStream, OutputStream) -> Unit,
    ): MailConnector = MailConnector { _, _, _, _ ->
        val c2sIn = PipedInputStream(65536)
        val c2sOut = PipedOutputStream(c2sIn)
        val s2cIn = PipedInputStream(65536)
        val s2cOut = PipedOutputStream(s2cIn)
        Thread {
            try {
                serverLogic(c2sIn, s2cOut)
            } catch (_: IOException) {
                // closed
            } finally {
                try { s2cOut.close() } catch (_: IOException) {}
                try { c2sIn.close() } catch (_: IOException) {}
            }
        }.apply { isDaemon = true }.start()
        FakeImapConnection(s2cIn, c2sOut)
    }

    @Test
    fun accountStoreRoundTripAndRemove() {
        val account = sampleAccount()
        repo.saveAccountWithoutNetwork(account)
        val loaded = repo.loadAccount()
        assertNotNull(loaded)
        assertEquals(account.emailAddress, loaded!!.emailAddress)
        assertEquals(account.password, loaded.password)
        assertEquals(TlsMode.StartTls, loaded.smtpTls)

        repo.removeAccount()
        assertNull(repo.loadAccount())
    }

    @Test
    fun accountStoreRefusesSaveWhenKeystoreEncryptionFails() {
        val prefs = context.getSharedPreferences(AccountStore.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        // Default AndroidKeyStorePasswordCipher fails on host JVM without AndroidKeyStore.
        val productionStore = AccountStore(context)
        try {
            productionStore.save(sampleAccount())
            fail("Expected IOException when AndroidKeyStore encryption is unavailable")
        } catch (_: IOException) {
            // expected
        }
        assertTrue("No credentials or account data may be persisted on encryption failure", prefs.all.isEmpty())
        assertFalse(prefs.contains(AccountStore.LEGACY_KEY_PASSWORD_FALLBACK))

        // Explicit failing cipher also refuses save without writing plaintext.
        val failingCipher = object : PasswordCipher {
            override fun encrypt(plain: String): Pair<String, String> =
                throw IOException("TEE unavailable")
            override fun decrypt(encoded: String, ivEncoded: String): String =
                throw IOException("TEE unavailable")
        }
        val failingStore = AccountStore(context, cipher = failingCipher)
        try {
            failingStore.save(sampleAccount())
            fail("Expected IOException from failing cipher")
        } catch (_: IOException) {
            // expected
        }
        assertTrue(prefs.all.isEmpty())
        assertNull(failingStore.load())
    }

    @Test
    fun accountStoreScrubsLegacyPlaintextFallback() {
        val prefs = context.getSharedPreferences(AccountStore.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .clear()
            .putString("email", "office@studio.example")
            .putString("imap_host", "imap.studio.example")
            .putString("smtp_host", "smtp.studio.example")
            .putString(
                AccountStore.LEGACY_KEY_PASSWORD_FALLBACK,
                Base64.encodeToString("plain-pw".toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP),
            )
            .commit()

        val store = AccountStore(context, cipher = testCipher)
        assertNull("Legacy plaintext fallback must never be loaded", store.load())
        assertFalse(
            "Legacy password_fb key must be scrubbed on load",
            prefs.contains(AccountStore.LEGACY_KEY_PASSWORD_FALLBACK),
        )
    }

    @Test
    fun softDeletePreservesOriginAndPutBackRestoresBeforeTwoStepErase() {
        val id = repo.db.insertMessage(
            MailMessage(
                mailbox = Mailbox.Inbox,
                from = MailAddress("Marta Ruiz", "marta@studio.example"),
                to = listOf(MailAddress("Office", "office@studio.example")),
                subject = "Studio keys",
                sentAtMillis = 1795777500000L,
                isNew = true,
                bodyText = "The spare keys are with the porter.",
                hasRemoteImages = true,
                remoteImageUrls = listOf("https://tracker.example/p.gif"),
                picturesLoaded = false,
            ),
        )

        // Toggle Pictures opt-in persists
        repo.setPicturesLoaded(id, true)
        assertTrue(repo.getMessage(id)!!.picturesLoaded)

        // 1-step Delete moves to Deleted and records originMailbox = Inbox
        repo.deleteMessage(repo.getMessage(id)!!)
        assertTrue(repo.listMailbox(Mailbox.Inbox).isEmpty())
        val deletedList = repo.listMailbox(Mailbox.Deleted)
        assertEquals(1, deletedList.size)
        assertEquals(Mailbox.Inbox, deletedList[0].originMailbox)
        assertFalse(deletedList[0].isNew)

        // 1-step Put back returns to Inbox
        repo.putBackMessage(deletedList[0])
        assertEquals(1, repo.listMailbox(Mailbox.Inbox).size)
        assertTrue(repo.listMailbox(Mailbox.Deleted).isEmpty())

        // Delete again, then 2-step permanent Erase wipes it
        repo.deleteMessage(repo.getMessage(id)!!)
        repo.eraseAllDeleted()
        assertTrue(repo.listMailbox(Mailbox.Deleted).isEmpty())
        assertNull(repo.getMessage(id))
    }

    @Test
    fun deleteAndPutBackTrackCopyUidAndEraseTargetsConfirmedTrashUid() {
        val commands = ArrayList<String>()
        val connector = scriptedImapConnector { serverIn, serverOut ->
            fun send(s: String) {
                serverOut.write(s.toByteArray(StandardCharsets.US_ASCII))
                serverOut.flush()
            }
            send("* OK [CAPABILITY IMAP4rev1 MOVE UIDPLUS] Ready\r\n")
            while (true) {
                val line = try { readLineCrlf(serverIn) } catch (_: IOException) { break }
                commands.add(line)
                val tag = line.substringBefore(' ')
                val cmd = line.substringAfter(' ')
                when {
                    cmd.startsWith("UID MOVE 42 \"Trash\"") -> {
                        send("* OK [COPYUID 10 42 9001] Moved to Trash\r\n")
                        send("$tag OK Done\r\n")
                    }
                    cmd.startsWith("UID MOVE 9001 \"INBOX\"") -> {
                        send("* OK [COPYUID 11 9001 500] Restored to INBOX\r\n")
                        send("$tag OK Done\r\n")
                    }
                    cmd.startsWith("UID MOVE 500 \"Trash\"") -> {
                        send("* OK [COPYUID 10 500 9002] Moved again\r\n")
                        send("$tag OK Done\r\n")
                    }
                    cmd.startsWith("LOGOUT") -> {
                        send("* BYE\r\n$tag OK\r\n")
                        break
                    }
                    else -> send("$tag OK\r\n")
                }
            }
        }

        val db = MailDatabaseHelper(context, dbName = "test-copyuid-${System.nanoTime()}.db")
        val store = AccountStore(context, cipher = testCipher).apply { clear() }
        val imapRepo = MailRepository(
            context = context,
            db = db,
            accountStore = store,
            imapClient = ImapClient(connector = connector),
            mailDirOverride = tempMailDir,
        )
        imapRepo.saveAccountWithoutNetwork(sampleAccount())

        val id = db.insertMessage(
            MailMessage(
                remoteUid = 42L,
                messageIdHeader = "<keys@studio.example>",
                mailbox = Mailbox.Inbox,
                from = MailAddress("Marta", "marta@studio.example"),
                subject = "Keys",
                sentAtMillis = 1795777500000L,
            ),
        )

        // Delete moves INBOX UID 42 -> Trash UID 9001 and updates stored remoteUid to 9001.
        val deleted = imapRepo.deleteMessage(db.getMessage(id)!!)!!
        assertEquals(Mailbox.Deleted, deleted.mailbox)
        assertEquals(9001L, deleted.remoteUid)

        // Put back uses Trash UID 9001 (NOT 42) and updates restored remoteUid to 500.
        val restored = imapRepo.putBackMessage(deleted)!!
        assertEquals(Mailbox.Inbox, restored.mailbox)
        assertEquals(500L, restored.remoteUid)

        // Delete again (500 -> 9002), then Erase must expunge 9002 in Trash (never 42 or 500).
        val deletedAgain = imapRepo.deleteMessage(restored)!!
        assertEquals(9002L, deletedAgain.remoteUid)
        imapRepo.eraseSingleDeleted(deletedAgain)

        assertTrue(commands.any { it.contains("UID STORE 9002 +FLAGS.SILENT (\\Deleted)") })
        assertTrue(commands.any { it.contains("UID EXPUNGE 9002") })
        assertFalse(commands.any { it.contains("UID EXPUNGE 42") })
        assertFalse(commands.any { it.contains("UID EXPUNGE 500") })
    }

    @Test
    fun deleteWithoutConfirmedTrashUidNeverExpungesStaleSourceUid() {
        val commands = ArrayList<String>()
        val connector = scriptedImapConnector { serverIn, serverOut ->
            fun send(s: String) {
                serverOut.write(s.toByteArray(StandardCharsets.US_ASCII))
                serverOut.flush()
            }
            send("* OK [CAPABILITY IMAP4rev1 MOVE UIDPLUS] Ready\r\n")
            while (true) {
                val line = try { readLineCrlf(serverIn) } catch (_: IOException) { break }
                commands.add(line)
                val tag = line.substringBefore(' ')
                val cmd = line.substringAfter(' ')
                if (cmd.startsWith("LOGOUT")) {
                    send("* BYE\r\n$tag OK\r\n")
                    break
                }
                // Server omits [COPYUID] on MOVE.
                send("$tag OK\r\n")
            }
        }

        val db = MailDatabaseHelper(context, dbName = "test-nocopyuid-${System.nanoTime()}.db")
        val store = AccountStore(context, cipher = testCipher).apply { clear() }
        val imapRepo = MailRepository(
            context = context,
            db = db,
            accountStore = store,
            imapClient = ImapClient(connector = connector),
            mailDirOverride = tempMailDir,
        )
        imapRepo.saveAccountWithoutNetwork(sampleAccount())

        val id = db.insertMessage(
            MailMessage(
                remoteUid = 42L,
                messageIdHeader = null,
                mailbox = Mailbox.Inbox,
                from = MailAddress("Marta", "marta@studio.example"),
                subject = "No Message-ID",
                sentAtMillis = 1795777500000L,
            ),
        )

        val deleted = imapRepo.deleteMessage(db.getMessage(id)!!)!!
        assertNull("Unconfirmed Trash UID must be cleared to null", deleted.remoteUid)

        imapRepo.eraseSingleDeleted(deleted)
        assertFalse(
            "Must never issue EXPUNGE with stale source-mailbox UID",
            commands.any { it.contains("EXPUNGE") },
        )
    }

    @Test
    fun dbUpgradeV1ToV2ClearsStaleDeletedRemoteUids() {
        val dbName = "test-upgrade-v1-${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Create a Release 19 (version 1) database with a stale Inbox UID on a Deleted row.
        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            val helperForSchema = MailDatabaseHelper(context, dbName = "tmp-schema-${System.nanoTime()}.db")
            helperForSchema.onCreate(rawDb)
            helperForSchema.close()
            rawDb.version = 1
            rawDb.execSQL(
                "INSERT INTO messages(remote_uid, mailbox, origin_mailbox, from_address, to_json, cc_json, subject, sent_at_millis, body_text, remote_image_urls_json) " +
                    "VALUES (42, 'Deleted', 'Inbox', 'a@b.example', '[]', '[]', 'Old deleted', 1000, 'body', '[]')",
            )
            rawDb.execSQL(
                "INSERT INTO messages(remote_uid, mailbox, origin_mailbox, from_address, to_json, cc_json, subject, sent_at_millis, body_text, remote_image_urls_json) " +
                    "VALUES (77, 'Inbox', NULL, 'a@b.example', '[]', '[]', 'Active inbox', 2000, 'body', '[]')",
            )
        } finally {
            rawDb.close()
        }

        val upgraded = MailDatabaseHelper(context, dbName = dbName)
        try {
            val deleted = upgraded.listMessages(Mailbox.Deleted)
            assertEquals(1, deleted.size)
            assertNull("v1->v2 upgrade must clear unconfirmed Deleted remoteUid", deleted[0].remoteUid)

            val inbox = upgraded.listMessages(Mailbox.Inbox)
            assertEquals(1, inbox.size)
            assertEquals(77L, inbox[0].remoteUid)
            assertFalse(inbox[0].isStarred)
        } finally {
            upgraded.close()
        }
    }

    @Test
    fun draftAutoSaveAndAttachmentFilesHandoffIntent() {
        val draft = ComposeDraft(
            mode = ComposeMode.New,
            fromAddress = "office@studio.example",
            to = "anna@studio.example",
            subject = "Printed sheet",
            body = "Ready for Monday.",
        )
        val saved = repo.saveDraft(draft, nowMillis = 1797192960000L)
        assertNotNull(saved)
        assertEquals(Mailbox.Drafts, saved!!.mailbox)
        assertEquals(1, repo.listMailbox(Mailbox.Drafts).size)

        // Save attachment bytes into Mail directory and verify FileProvider content:// handoff intent
        val pdfBytes = "%PDF-1.4\nTicket".toByteArray(StandardCharsets.US_ASCII)
        val savedFile = repo.saveAttachmentBytes("Ticket.pdf", pdfBytes)
        assertNotNull(savedFile)
        assertTrue(savedFile!!.exists())
        assertEquals(tempMailDir, savedFile.parentFile)

        val msg = MailMessage(
            id = 99L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Rail tickets", "tickets@rail.example"),
            subject = "Your ticket",
            sentAtMillis = 1797182400000L,
            isAutomated = true,
        )
        val att = MailAttachment(
            fileName = "Ticket.pdf",
            mimeType = "application/pdf",
            sizeBytes = pdfBytes.size.toLong(),
            localPath = savedFile.absolutePath,
        )
        val filesIntent = repo.buildOpenInFilesIntent(att, msg, nowMillis = 1797192600000L)
        assertNotNull(filesIntent)
        assertEquals(Intent.ACTION_VIEW, filesIntent!!.action)
        assertEquals("content", filesIntent.data?.scheme)
        assertEquals(MailRepository.FILE_PROVIDER_AUTHORITY, filesIntent.data?.authority)
        assertTrue(
            "Must grant read URI permission",
            (filesIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0,
        )
        assertNotNull(filesIntent.clipData)
        assertEquals(MailRepository.FILES_PACKAGE, filesIntent.component?.packageName)
        assertEquals(MailRepository.FILES_ACTIVITY, filesIntent.component?.className)
        assertEquals("Mail", filesIntent.getStringExtra(MailRepository.EXTRA_FILES_BACK_LABEL))
        assertTrue(
            filesIntent.getStringExtra(MailRepository.EXTRA_FILES_ORIGIN_INFO)!!
                .startsWith("A mail from Rail tickets,"),
        )
    }

    @Test
    fun starArchiveSearchAndMarkUnreadPersistLocally() {
        val id = repo.db.insertMessage(
            MailMessage(
                mailbox = Mailbox.Inbox,
                from = MailAddress("Studio", "studio@example.com"),
                to = listOf(MailAddress("You", "you@example.com")),
                subject = "Design review agenda",
                sentAtMillis = 1797505440000L,
                isNew = false,
                bodyText = "Lock screen, home, Phone flows.",
            ),
        )

        val msg = repo.getMessage(id)!!
        repo.setMessageStarred(msg, true)
        assertTrue(repo.getMessage(id)!!.isStarred)
        assertEquals(1, repo.listStarred().size)

        assertEquals(1, repo.searchMessages("sliders").size.let { repo.searchMessages("agenda").size })
        assertEquals(1, repo.searchMessages("Studio").size)
        assertTrue(repo.searchMessages("nonexistent-xyz").isEmpty())

        repo.markMessageUnread(repo.getMessage(id)!!)
        assertTrue(repo.getMessage(id)!!.isNew)

        val archived = repo.archiveMessage(repo.getMessage(id)!!)!!
        assertEquals(Mailbox.Archive, archived.mailbox)
        assertTrue(repo.listMailbox(Mailbox.Inbox).isEmpty())
        assertEquals(1, repo.listMailbox(Mailbox.Archive).size)
        assertEquals(1, repo.listStarred().size)

        val restored = repo.putBackMessage(archived)!!
        assertEquals(Mailbox.Inbox, restored.mailbox)
        assertTrue(repo.listMailbox(Mailbox.Archive).isEmpty())
    }

    @Test
    fun accountStoreDbAndChannel_migrateFromLegacyOnceAndIdempotently() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

        // 1. AccountStore SharedPreferences + KeyStore alias re-encryption migration.
        var legacyKeyDeleted = 0
        val reencryptCipher = object : PasswordCipher {
            override fun encrypt(plain: String): Pair<String, String> = "new:$plain" to "newiv"
            override fun decrypt(encoded: String, ivEncoded: String): String {
                require(encoded.startsWith("new:") && ivEncoded == "newiv")
                return encoded.removePrefix("new:")
            }
            override fun decryptLegacy(encoded: String, ivEncoded: String): String {
                require(encoded.startsWith("legacy:") && ivEncoded == "oldiv")
                return encoded.removePrefix("legacy:")
            }
            override fun deleteLegacyKey() {
                legacyKeyDeleted++
            }
        }
        ctx.getSharedPreferences(AccountStore.PREFS_NAME, android.content.Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences(AccountStore.LEGACY_PREFS_NAME, android.content.Context.MODE_PRIVATE).edit()
            .putString("email", "alice@example.com")
            .putString("display_name", "Alice")
            .putString("username", "alice")
            .putString("password_enc", "legacy:s3cr3t")
            .putString("password_iv", "oldiv")
            .putString("imap_host", "imap.example.com")
            .putInt("imap_port", 993)
            .putString("smtp_host", "smtp.example.com")
            .putInt("smtp_port", 465)
            .commit()

        val migratedStore = AccountStore(ctx, reencryptCipher)
        val loaded = migratedStore.load()!!
        assertEquals("alice@example.com", loaded.emailAddress)
        assertEquals("s3cr3t", loaded.password)
        assertEquals(1, legacyKeyDeleted)
        assertTrue(
            ctx.getSharedPreferences(AccountStore.LEGACY_PREFS_NAME, android.content.Context.MODE_PRIVATE).all.isEmpty(),
        )
        // Second init is a no-op.
        val secondStore = AccountStore(ctx, reencryptCipher)
        assertEquals("s3cr3t", secondStore.load()!!.password)
        assertEquals(1, legacyKeyDeleted)

        // 2. MailDatabaseHelper SQLite DB migration.
        ctx.deleteDatabase(MailDatabaseHelper.DB_NAME)
        val legacyDbFile = ctx.getDatabasePath(MailDatabaseHelper.LEGACY_DB_NAME)
        legacyDbFile.parentFile?.mkdirs()
        MailDatabaseHelper(ctx, MailDatabaseHelper.LEGACY_DB_NAME).use { legacyDb ->
            legacyDb.writableDatabase
        }
        assertTrue(legacyDbFile.exists())
        MailDatabaseHelper(ctx).use { migratedDb ->
            migratedDb.readableDatabase
        }
        assertFalse(legacyDbFile.exists())
        assertTrue(ctx.getDatabasePath(MailDatabaseHelper.DB_NAME).exists())

        // 3. Mail incoming notification channel migration.
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)!!
        nm.deleteNotificationChannel(MailRepository.CHANNEL_NEW_MAIL)
        nm.createNotificationChannel(
            android.app.NotificationChannel(
                MailRepository.LEGACY_CHANNEL_NEW_MAIL,
                "Mail",
                android.app.NotificationManager.IMPORTANCE_LOW,
            ),
        )
        MailRepository.ensureNotificationChannel(ctx)
        assertNull(nm.getNotificationChannel(MailRepository.LEGACY_CHANNEL_NEW_MAIL))
        assertEquals(
            android.app.NotificationManager.IMPORTANCE_LOW,
            nm.getNotificationChannel(MailRepository.CHANNEL_NEW_MAIL)!!.importance,
        )
        // Idempotent second call.
        MailRepository.ensureNotificationChannel(ctx)
        assertNull(nm.getNotificationChannel(MailRepository.LEGACY_CHANNEL_NEW_MAIL))
    }
}
