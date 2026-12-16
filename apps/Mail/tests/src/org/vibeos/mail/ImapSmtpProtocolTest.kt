/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.charset.StandardCharsets

class ImapSmtpProtocolTest {

    private class FakeConnection(
        override val input: InputStream,
        override val output: OutputStream,
        initialTls: Boolean,
    ) : MailConnection {
        override var isTlsActive: Boolean = initialTls
            private set
        var upgradedCount: Int = 0
            private set

        override fun upgradeToTls(host: String, port: Int) {
            isTlsActive = true
            upgradedCount++
        }

        override fun close() {
            try { input.close() } catch (_: IOException) {}
            try { output.close() } catch (_: IOException) {}
        }
    }

    private fun testAccount(
        imapTls: TlsMode = TlsMode.ImplicitTls,
        smtpTls: TlsMode = TlsMode.ImplicitTls,
    ) = MailAccount(
        emailAddress = "office@studio.example",
        displayName = "Office",
        username = "office@studio.example",
        password = "secret-app-password",
        imapHost = "imap.studio.example",
        imapPort = if (imapTls == TlsMode.ImplicitTls) 993 else 143,
        imapTls = imapTls,
        smtpHost = "smtp.studio.example",
        smtpPort = if (smtpTls == TlsMode.ImplicitTls) 465 else 587,
        smtpTls = smtpTls,
    )

    private fun runScriptedSession(
        initialTls: Boolean,
        serverLogic: (InputStream, OutputStream) -> Unit,
    ): Pair<MailConnector, Thread> {
        val clientToServerIn = PipedInputStream(65536)
        val clientToServerOut = PipedOutputStream(clientToServerIn)
        val serverToClientIn = PipedInputStream(65536)
        val serverToClientOut = PipedOutputStream(serverToClientIn)

        val thread = Thread {
            try {
                serverLogic(clientToServerIn, serverToClientOut)
            } catch (_: IOException) {
                // client closed
            } finally {
                try { serverToClientOut.close() } catch (_: IOException) {}
                try { clientToServerIn.close() } catch (_: IOException) {}
            }
        }
        thread.isDaemon = true
        thread.start()

        val connector = MailConnector { _, _, _, _ ->
            FakeConnection(serverToClientIn, clientToServerOut, initialTls)
        }
        return connector to thread
    }

    @Test
    fun imapStartTlsUpgradesBeforeLoginAndDiscoversSpecialUseFolders() {
        val commands = ArrayList<String>()
        val (connector, thread) = runScriptedSession(initialTls = false) { serverIn, serverOut ->
            fun send(s: String) {
                serverOut.write(s.toByteArray(StandardCharsets.US_ASCII))
                serverOut.flush()
            }
            send("* OK [CAPABILITY IMAP4rev1 STARTTLS] Ready\r\n")
            while (true) {
                val line = try { ImapClient.readCrlfLine(serverIn) } catch (_: IOException) { break }
                commands.add(line)
                val tag = line.substringBefore(' ')
                val cmd = line.substringAfter(' ')
                when {
                    cmd.startsWith("STARTTLS") -> send("$tag OK Begin TLS\r\n")
                    cmd.startsWith("CAPABILITY") -> {
                        send("* CAPABILITY IMAP4rev1 SPECIAL-USE MOVE UIDPLUS\r\n")
                        send("$tag OK CAPABILITY completed\r\n")
                    }
                    cmd.startsWith("LOGIN ") -> send("$tag OK [CAPABILITY IMAP4rev1 MOVE UIDPLUS] Logged in\r\n")
                    cmd.startsWith("LIST ") -> {
                        send("* LIST (\\HasNoChildren) \"/\" \"INBOX\"\r\n")
                        send("* LIST (\\HasNoChildren \\Drafts) \"/\" \"Drafts\"\r\n")
                        send("* LIST (\\HasNoChildren \\Sent) \"/\" \"Sent Items\"\r\n")
                        send("* LIST (\\HasNoChildren \\Trash) \"/\" \"Deleted Messages\"\r\n")
                        send("$tag OK LIST completed\r\n")
                    }
                    cmd.startsWith("LOGOUT") -> {
                        send("* BYE\r\n$tag OK LOGOUT\r\n")
                        break
                    }
                    else -> send("$tag OK\r\n")
                }
            }
        }

        val client = ImapClient(connector = connector)
        val folders = client.verifyAndDiscoverFolders(testAccount(imapTls = TlsMode.StartTls))
        thread.join(2000)

        assertEquals("INBOX", folders.inbox)
        assertEquals("Drafts", folders.drafts)
        assertEquals("Sent Items", folders.sent)
        assertEquals("Deleted Messages", folders.trash)
        val startTlsIdx = commands.indexOfFirst { it.contains("STARTTLS") }
        val loginIdx = commands.indexOfFirst { it.contains("LOGIN ") }
        assertTrue("STARTTLS must precede LOGIN", startTlsIdx in 0 until loginIdx)
    }

    @Test
    fun imapRefusesPlaintextWhenStartTlsMissing() {
        val (connector, thread) = runScriptedSession(initialTls = false) { serverIn, serverOut ->
            serverOut.write("* OK [CAPABILITY IMAP4rev1] No TLS here\r\n".toByteArray(StandardCharsets.US_ASCII))
            serverOut.flush()
            try { ImapClient.readCrlfLine(serverIn) } catch (_: IOException) {}
        }

        val client = ImapClient(connector = connector)
        try {
            client.verifyAndDiscoverFolders(testAccount(imapTls = TlsMode.StartTls))
            fail("Expected ImapException refusing plaintext login")
        } catch (e: ImapClient.ImapException) {
            assertTrue(e.message!!.contains("TLS"))
        } finally {
            thread.join(2000)
        }
    }

    @Test
    fun imapFetchesBodyPeekLiteralWithoutSettingSeen() {
        val sampleMime = (
            "From: Anna Weber <anna@studio.example>\r\n" +
                "To: office@studio.example\r\n" +
                "Subject: Agenda for Monday\r\n" +
                "Date: Sun, 13 Dec 2026 19:48:00 +0000\r\n" +
                "\r\n" +
                "We start at 09:30.\r\n"
            ).toByteArray(StandardCharsets.UTF_8)

        val seenCommands = ArrayList<String>()
        val (connector, thread) = runScriptedSession(initialTls = true) { serverIn, serverOut ->
            fun send(s: String) {
                serverOut.write(s.toByteArray(StandardCharsets.US_ASCII))
                serverOut.flush()
            }
            send("* OK [CAPABILITY IMAP4rev1 MOVE UIDPLUS] Ready\r\n")
            while (true) {
                val line = try { ImapClient.readCrlfLine(serverIn) } catch (_: IOException) { break }
                seenCommands.add(line)
                val tag = line.substringBefore(' ')
                val cmd = line.substringAfter(' ')
                when {
                    cmd.startsWith("LOGIN ") -> send("$tag OK Logged in\r\n")
                    cmd.startsWith("SELECT ") -> send("* 1 EXISTS\r\n$tag OK [READ-WRITE] Selected\r\n")
                    cmd.startsWith("UID SEARCH ALL") -> send("* SEARCH 101\r\n$tag OK SEARCH\r\n")
                    cmd.startsWith("UID FETCH ") -> {
                        send("* 1 FETCH (UID 101 FLAGS () BODY[] {${sampleMime.size}}\r\n")
                        serverOut.write(sampleMime)
                        send(")\r\n")
                        send("$tag OK FETCH completed\r\n")
                    }
                    cmd.startsWith("LOGOUT") -> {
                        send("* BYE\r\n$tag OK LOGOUT\r\n")
                        break
                    }
                    else -> send("$tag OK\r\n")
                }
            }
        }

        val client = ImapClient(connector = connector)
        val fetched = client.fetchRecentMessages(testAccount(), "INBOX")
        thread.join(2000)

        assertTrue(seenCommands.any { it.contains("BODY.PEEK[]") })
        assertEquals(1, fetched.size)
        assertEquals(101L, fetched[0].uid)
        assertFalse(fetched[0].isSeen)
        val parsed = Rfc5322MimeParser.parse(fetched[0].rawBytes, isNew = !fetched[0].isSeen)
        assertEquals("Agenda for Monday", parsed.message.subject)
        assertEquals("We start at 09:30.", parsed.message.bodyText)
    }

    @Test
    fun imapEraseIssuesDeletedFlagAndUidExpunge() {
        val commands = ArrayList<String>()
        val (connector, thread) = runScriptedSession(initialTls = true) { serverIn, serverOut ->
            fun send(s: String) {
                serverOut.write(s.toByteArray(StandardCharsets.US_ASCII))
                serverOut.flush()
            }
            send("* OK [CAPABILITY IMAP4rev1 MOVE UIDPLUS] Ready\r\n")
            while (true) {
                val line = try { ImapClient.readCrlfLine(serverIn) } catch (_: IOException) { break }
                commands.add(line)
                val tag = line.substringBefore(' ')
                val cmd = line.substringAfter(' ')
                if (cmd.startsWith("LOGOUT")) {
                    send("* BYE\r\n$tag OK\r\n")
                    break
                }
                send("$tag OK\r\n")
            }
        }

        val client = ImapClient(connector = connector)
        client.eraseMessages(testAccount(), "Trash", listOf(10L, 11L, 12L, 15L))
        thread.join(2000)

        assertTrue(commands.any { it.contains("UID STORE 10:12,15 +FLAGS.SILENT (\\Deleted)") })
        assertTrue(commands.any { it.contains("UID EXPUNGE 10:12,15") })
    }

    @Test
    fun smtpStartTlsSendsAuthPlainAndDotStuffedData() {
        val transcript = ArrayList<String>()
        val receivedData = ByteArrayOutputStream()
        val (connector, thread) = runScriptedSession(initialTls = false) { serverIn, serverOut ->
            fun send(s: String) {
                serverOut.write(s.toByteArray(StandardCharsets.US_ASCII))
                serverOut.flush()
            }
            send("220 smtp.studio.example ESMTP\r\n")
            var inData = false
            while (true) {
                val line = try { ImapClient.readCrlfLine(serverIn) } catch (_: IOException) { break }
                if (inData) {
                    if (line == ".") {
                        inData = false
                        send("250 2.0.0 Queued\r\n")
                    } else {
                        receivedData.write((line + "\r\n").toByteArray(StandardCharsets.US_ASCII))
                    }
                    continue
                }
                transcript.add(line)
                when {
                    line.startsWith("EHLO ") -> {
                        send("250-smtp.studio.example\r\n")
                        send("250-STARTTLS\r\n")
                        send("250 AUTH PLAIN LOGIN\r\n")
                    }
                    line == "STARTTLS" -> send("220 Ready for TLS\r\n")
                    line.startsWith("AUTH PLAIN ") -> send("235 Authentication succeeded\r\n")
                    line.startsWith("MAIL FROM:") -> send("250 OK\r\n")
                    line.startsWith("RCPT TO:") -> send("250 OK\r\n")
                    line == "DATA" -> {
                        inData = true
                        send("354 Send data\r\n")
                    }
                    line == "QUIT" -> {
                        send("221 Bye\r\n")
                        break
                    }
                    else -> send("500 Unknown\r\n")
                }
            }
        }

        val smtp = SmtpClient(connector = connector)
        val rawMsg = "Subject: Test\r\n\r\nHello\r\n.dotline\r\n".toByteArray(StandardCharsets.US_ASCII)
        smtp.sendMessage(
            account = testAccount(smtpTls = TlsMode.StartTls),
            recipients = listOf(MailAddress("Anna Weber", "anna@studio.example")),
            rawRfc5322Message = rawMsg,
        )
        thread.join(2000)

        val startTlsIdx = transcript.indexOf("STARTTLS")
        val authIdx = transcript.indexOfFirst { it.startsWith("AUTH PLAIN ") }
        assertTrue("STARTTLS must precede AUTH", startTlsIdx in 0 until authIdx)
        assertTrue(transcript.contains("MAIL FROM:<office@studio.example>"))
        assertTrue(transcript.contains("RCPT TO:<anna@studio.example>"))
        val dataStr = receivedData.toString(StandardCharsets.US_ASCII)
        assertTrue("Leading dot must be stuffed", dataStr.contains("\r\n..dotline\r\n"))
    }
}
