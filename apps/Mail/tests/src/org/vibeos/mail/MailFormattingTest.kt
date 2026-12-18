/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class MailFormattingTest {

    private val zone = ZoneId.of("UTC")

    private fun millis(month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private val now = millis(12, 13, 20, 10)

    @Test
    fun formatsDaySectionsAndRowTimes() {
        assertEquals("Today", MailFormatting.daySectionLabel(millis(12, 13, 19, 48), now, zone))
        assertEquals("19:48", MailFormatting.formatRowTime(millis(12, 13, 19, 48), now, zone))

        assertEquals("Yesterday", MailFormatting.daySectionLabel(millis(12, 12, 16, 32), now, zone))
        assertEquals("16:32", MailFormatting.formatRowTime(millis(12, 12, 16, 32), now, zone))

        assertEquals("This week", MailFormatting.daySectionLabel(millis(12, 10, 13, 0), now, zone))
        assertEquals("10 Dec", MailFormatting.formatRowTime(millis(12, 10, 13, 0), now, zone))

        assertEquals("Earlier", MailFormatting.daySectionLabel(millis(11, 28, 11, 5), now, zone))
        assertEquals("28 Nov", MailFormatting.formatRowTime(millis(11, 28, 11, 5), now, zone))
    }

    @Test
    fun formatsOpenedMessageStatesMatchingStorybooks() {
        val multi = MailMessage(
            mailbox = Mailbox.Inbox,
            from = MailAddress("Anna Weber", "anna@studio.example"),
            to = listOf(
                MailAddress("Office", "office@studio.example"),
                MailAddress("Jonas Berg", "jonas@studio.example"),
            ),
            subject = "Agenda for Monday",
            sentAtMillis = millis(12, 13, 19, 48),
        )
        assertEquals(
            "From Anna Weber, to you and Jonas Berg  ·  Today at 19:48",
            MailFormatting.formatMessageState(multi, "office@studio.example", now, zone),
        )

        val automated = MailMessage(
            mailbox = Mailbox.Inbox,
            from = MailAddress("Rail tickets", "tickets@rail.example"),
            to = listOf(MailAddress("Office", "office@studio.example")),
            subject = "Your ticket: King's Cross to Cambridge",
            sentAtMillis = millis(12, 13, 17, 20),
            isAutomated = true,
        )
        assertEquals(
            "From Rail tickets  ·  Automated  ·  Today at 17:20",
            MailFormatting.formatMessageState(automated, "office@studio.example", now, zone),
        )

        val deleted = MailMessage(
            mailbox = Mailbox.Deleted,
            originMailbox = Mailbox.Inbox,
            from = MailAddress("Marta Ruiz", "marta@studio.example"),
            subject = "Studio keys",
            sentAtMillis = millis(11, 28, 11, 5),
        )
        assertEquals(
            "From Marta Ruiz  ·  In Deleted  ·  28 Nov at 11:05",
            MailFormatting.formatMessageState(deleted, "office@studio.example", now, zone),
        )
    }

    @Test
    fun formatsAttachmentsFooterCountsAndEraseCopy() {
        val pdf1 = MailAttachment(fileName = "Icon sheet v4.pdf", mimeType = "application/pdf", sizeBytes = 2_400_000)
        assertEquals("PDF  ·  2.4 MB  ·  Opens in Files", MailFormatting.formatAttachmentSubtitle(pdf1))

        val pdf2 = MailAttachment(fileName = "Ticket.pdf", mimeType = "application/pdf", sizeBytes = 86_000)
        assertEquals("PDF  ·  86 KB  ·  Opens in Files", MailFormatting.formatAttachmentSubtitle(pdf2))

        assertNull(MailFormatting.formatFooterCount(Mailbox.Inbox, emptyList()))
        assertEquals(
            "All 5, for good",
            MailFormatting.formatEraseRowSubtitle(5),
        )
        assertEquals(
            "The 5 mails in Deleted are erased from this phone and from the mail server. It cannot be undone.",
            MailFormatting.formatEraseBody(5, single = false),
        )
        assertEquals("Back keeps them in Deleted.", MailFormatting.formatEraseBackNote(single = false))
        assertEquals("Erase 5 mails", MailFormatting.formatEraseButtonLabel(5, single = false))
        assertEquals("Re: Agenda", MailFormatting.formatReplySubject("Agenda"))
        assertEquals("Re: Agenda", MailFormatting.formatReplySubject("Re: Agenda"))
        assertEquals("Fwd: Agenda", MailFormatting.formatForwardSubject("Agenda"))
    }

    @Test
    fun formatsV5ListTimesRecipientsAttachmentsAndPreviews() {
        val nowDec17 = millis(12, 17, 14, 10)
        assertEquals("1:58 PM", MailFormatting.formatV5ListTime(millis(12, 17, 13, 58), nowDec17, zone))
        assertEquals("11:04 AM", MailFormatting.formatV5ListTime(millis(12, 17, 11, 4), nowDec17, zone))
        assertEquals("Yesterday", MailFormatting.formatV5ListTime(millis(12, 16, 16, 0), nowDec17, zone))
        assertEquals("Dec 15", MailFormatting.formatV5ListTime(millis(12, 15, 9, 0), nowDec17, zone))

        val msg = MailMessage(
            mailbox = Mailbox.Inbox,
            from = MailAddress("Studio", "studio@example.com"),
            to = listOf(
                MailAddress("You", "you@example.com"),
                MailAddress("Priya", "priya@example.com"),
                MailAddress("Jonas", "jonas@example.com"),
                MailAddress("Ben", "ben@example.com"),
            ),
            subject = "Design review agenda",
            bodyText = "Hi all,\n\nFor today's review at 3:30.",
            sentAtMillis = millis(12, 17, 11, 4),
        )
        assertEquals(
            "to you, Priya, Jonas, Ben · 11:04 AM",
            MailFormatting.formatV5RecipientsMeta(msg, "you@example.com", nowDec17, zone),
        )
        assertEquals(
            "Hi all, For today's review at 3:30.",
            MailFormatting.formatBodyPreview(msg),
        )
        val att = MailAttachment(fileName = "review-notes.pdf", mimeType = "application/pdf", sizeBytes = 240_000L)
        assertEquals("review-notes.pdf · 240 KB", MailFormatting.formatV5AttachmentLabel(att))
    }
}
