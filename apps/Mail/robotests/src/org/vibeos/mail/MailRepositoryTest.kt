/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
class MailRepositoryTest {

    private lateinit var context: Context
    private lateinit var tempMailDir: File
    private lateinit var repo: MailRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempMailDir = File(context.cacheDir, "test-mail-${System.nanoTime()}").apply { mkdirs() }
        val db = MailDatabaseHelper(context, dbName = "test-mail-${System.nanoTime()}.db")
        val accountStore = AccountStore(context).apply { clear() }
        repo = MailRepository(
            context = context,
            db = db,
            accountStore = accountStore,
            mailDirOverride = tempMailDir,
        )
    }

    @Test
    fun accountStoreRoundTripAndRemove() {
        val account = MailAccount(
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

        // Save attachment bytes into /Mail directory and verify RamsFiles handoff intent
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
        assertEquals(MailRepository.FILES_PACKAGE, filesIntent.component?.packageName)
        assertEquals(MailRepository.FILES_ACTIVITY, filesIntent.component?.className)
        assertEquals("Mail", filesIntent.getStringExtra(MailRepository.EXTRA_FILES_BACK_LABEL))
        assertTrue(
            filesIntent.getStringExtra(MailRepository.EXTRA_FILES_ORIGIN_INFO)!!
                .startsWith("A mail from Rail tickets,"),
        )
    }
}
