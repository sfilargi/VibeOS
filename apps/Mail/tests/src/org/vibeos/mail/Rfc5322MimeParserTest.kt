/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64

class Rfc5322MimeParserTest {

    @Test
    fun parsesMultipartMixedWithAlternativeAndPdfAttachment() {
        val pdfBytes = "%PDF-1.4\nSample ticket payload\n%%EOF".toByteArray(StandardCharsets.US_ASCII)
        val pdfB64 = Base64.getEncoder().encodeToString(pdfBytes)
        val raw = (
            "From: \"Anna Weber\" <anna@studio.example>\r\n" +
                "To: \"Office\" <office@studio.example>, \"Jonas Berg\" <jonas@studio.example>\r\n" +
                "Subject: Agenda for Monday\r\n" +
                "Date: Sun, 13 Dec 2026 19:48:00 +0000\r\n" +
                "Message-ID: <agenda-1@studio.example>\r\n" +
                "MIME-Version: 1.0\r\n" +
                "Content-Type: multipart/mixed; boundary=\"MIXED\"\r\n" +
                "\r\n" +
                "--MIXED\r\n" +
                "Content-Type: multipart/alternative; boundary=\"ALT\"\r\n" +
                "\r\n" +
                "--ALT\r\n" +
                "Content-Type: text/plain; charset=UTF-8\r\n" +
                "Content-Transfer-Encoding: quoted-printable\r\n" +
                "\r\n" +
                "Hello both,=0D=0A=0D=0AWe start at 09:30 at the studio.\r\n" +
                "--ALT\r\n" +
                "Content-Type: text/html; charset=UTF-8\r\n" +
                "\r\n" +
                "<html><body><p>Hello both,</p><img src=\"https://tracker.example/open.gif\"></body></html>\r\n" +
                "--ALT--\r\n" +
                "--MIXED\r\n" +
                "Content-Type: application/pdf; name=\"../../Icon sheet v4.pdf\"\r\n" +
                "Content-Disposition: attachment; filename=\"../../Icon sheet v4.pdf\"\r\n" +
                "Content-Transfer-Encoding: base64\r\n" +
                "\r\n" +
                "$pdfB64\r\n" +
                "--MIXED--\r\n"
            ).toByteArray(StandardCharsets.UTF_8)

        val parsed = Rfc5322MimeParser.parse(raw, mailbox = Mailbox.Inbox, remoteUid = 42L, isNew = true)
        val msg = parsed.message

        assertEquals("Anna Weber", msg.from.name)
        assertEquals("anna@studio.example", msg.from.address)
        assertEquals(2, msg.to.size)
        assertTrue(msg.hasReplyAll("office@studio.example"))
        assertEquals("Agenda for Monday", msg.subject)
        assertEquals("<agenda-1@studio.example>", msg.messageIdHeader)
        assertFalse(msg.isAutomated)
        // Plain-text-first body
        assertEquals("Hello both,\n\nWe start at 09:30 at the studio.", msg.bodyText)
        // Remote tracking pixel in HTML alternative is detected and blocked by default
        assertTrue(msg.hasRemoteImages)
        assertEquals(listOf("https://tracker.example/open.gif"), msg.remoteImageUrls)
        assertFalse(msg.picturesLoaded)
        // Attachment path traversal stripped
        assertEquals(1, parsed.parsedAttachments.size)
        assertEquals("Icon sheet v4.pdf", parsed.parsedAttachments[0].meta.fileName)
        assertArrayEquals(pdfBytes, parsed.parsedAttachments[0].bytes)
    }

    @Test
    fun detectsAutomatedStrictlyFromHeaders() {
        val autoSubmitted = mapOf("auto-submitted" to listOf("auto-generated"))
        assertTrue(Rfc5322MimeParser.detectAutomated(autoSubmitted))

        val autoSubmittedNo = mapOf("auto-submitted" to listOf("no"))
        assertFalse(Rfc5322MimeParser.detectAutomated(autoSubmittedNo))

        val listUnsub = mapOf("list-unsubscribe" to listOf("<mailto:unsub@rail.example>"))
        assertTrue(Rfc5322MimeParser.detectAutomated(listUnsub))

        val listId = mapOf("list-id" to listOf("<notices.library.example>"))
        assertTrue(Rfc5322MimeParser.detectAutomated(listId))

        val bulk = mapOf("precedence" to listOf("bulk"))
        assertTrue(Rfc5322MimeParser.detectAutomated(bulk))

        // Human sender even with robotic-sounding display name is NOT guessed as automated.
        val human = mapOf(
            "from" to listOf("Rail tickets <noreply@rail.example>"),
            "subject" to listOf("Your order confirmation"),
        )
        assertFalse(Rfc5322MimeParser.detectAutomated(human))
    }

    @Test
    fun decodesRfc2047EncodedWordsAndGreekUtf8() {
        val b64 = Base64.getEncoder().encodeToString("Καλημέρα Άννα".toByteArray(StandardCharsets.UTF_8))
        val encoded = "=?UTF-8?B?$b64?="
        assertEquals("Καλημέρα Άννα", Rfc5322MimeParser.decodeEncodedWords(encoded))

        val qp = "=?UTF-8?Q?Caf=C3=A9?= =?UTF-8?Q?_menu?="
        assertEquals("Café menu", Rfc5322MimeParser.decodeEncodedWords(qp))
    }

    @Test
    fun buildsAndReparsesMessageWithAttachmentsAndDotStuffing() {
        val attBytes = "Line 1\n.leading dot\nLine 3".toByteArray(StandardCharsets.UTF_8)
        val built = Rfc5322MessageBuilder.build(
            from = MailAddress("Studio Office", "office@studio.example"),
            to = listOf(MailAddress("Anna Weber", "anna@studio.example")),
            cc = listOf(MailAddress("Jonas Berg", "jonas@studio.example")),
            subject = "Re: Agenda — Monday",
            bodyText = "Thank you.\n.See you at 09:30.",
            inReplyTo = "<agenda-1@studio.example>",
            attachments = listOf(
                Rfc5322MessageBuilder.OutgoingAttachment("notes.txt", "text/plain", attBytes),
            ),
            sentAtMillis = 1797192960000L,
        )

        val reparsed = Rfc5322MimeParser.parse(built, mailbox = Mailbox.Sent, isNew = false)
        assertEquals("Re: Agenda — Monday", reparsed.message.subject)
        assertEquals("Thank you.\n.See you at 09:30.", reparsed.message.bodyText)
        assertEquals("<agenda-1@studio.example>", reparsed.message.inReplyTo)
        assertEquals(1, reparsed.parsedAttachments.size)
        assertEquals("notes.txt", reparsed.parsedAttachments[0].meta.fileName)
        assertArrayEquals(attBytes, reparsed.parsedAttachments[0].bytes)

        val stuffed = String(
            Rfc5322MessageBuilder.dotStuffForSmtp("Hello\r\n.dot\r\n..two\r\n".toByteArray(StandardCharsets.US_ASCII)),
            StandardCharsets.US_ASCII,
        )
        assertEquals("Hello\r\n..dot\r\n...two\r\n", stuffed)
    }

    @Test
    fun parsesMailtoUri() {
        val req = Rfc5322MimeParser.parseMailtoUri(
            "mailto:anna@studio.example?cc=jonas@studio.example&subject=Agenda%20Monday&body=Hello%20Anna",
        )
        assertEquals("anna@studio.example", req.to)
        assertEquals("jonas@studio.example", req.cc)
        assertEquals("Agenda Monday", req.subject)
        assertEquals("Hello Anna", req.body)
    }

    @Test
    fun stripsCrLfFromAddressesAndHeaderFields() {
        val built = Rfc5322MessageBuilder.build(
            from = MailAddress("Office\r\nX-Injected: yes", "office@studio.example\r\nBcc: evil@attacker.example"),
            to = listOf(MailAddress("Anna", "anna@studio.example\r\nBcc: spy@attacker.example")),
            cc = listOf(MailAddress("Jonas", "jonas@studio.example\nX-CC-Inject: 1")),
            subject = "Hello\r\nBcc: subj@attacker.example",
            bodyText = "Safe body",
            inReplyTo = "<id@studio.example>\r\nX-Reply-Inject: 1",
            references = "<ref@studio.example>\nX-Ref-Inject: 1",
            attachments = listOf(
                Rfc5322MessageBuilder.OutgoingAttachment(
                    fileName = "doc.pdf",
                    mimeType = "application/pdf\r\nX-Mime-Inject: 1",
                    bytes = "%PDF".toByteArray(StandardCharsets.US_ASCII),
                ),
            ),
            sentAtMillis = 1797192960000L,
        )

        val text = String(built, StandardCharsets.UTF_8)
        val headerSection = text.substringBefore("\r\n\r\n")
        val headerNames = headerSection.split("\r\n").map { it.substringBefore(':').lowercase() }
        assertFalse("Must not inject Bcc header", "bcc" in headerNames)
        assertFalse("Must not inject custom header", "x-injected" in headerNames)
        assertFalse("Must not inject reply header", "x-reply-inject" in headerNames)
        assertFalse("Must not inject ref header", "x-ref-inject" in headerNames)
        assertFalse("Must not inject mime header", text.contains("\r\nX-Mime-Inject:"))
    }
}
