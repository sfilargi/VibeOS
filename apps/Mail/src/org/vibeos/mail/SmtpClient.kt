/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale

/**
 * Clean-room RFC 5321 + RFC 4954 SMTP-over-TLS client (`ImplicitTls` on 465 or
 * `StartTls` on 587). Refuses to authenticate or transmit mail over plaintext.
 */
class SmtpClient(
    private val connector: MailConnector = TlsSocketConnector,
    private val timeoutMillis: Int = 20_000,
) {

    class SmtpException(message: String, cause: Throwable? = null) : IOException(message, cause)

    internal data class SmtpReply(
        val code: Int,
        val lines: List<String>,
    ) {
        val text: String get() = lines.joinToString("\n")
        fun isPositive(): Boolean = code in 200..299
    }

    /**
     * Sends [rawRfc5322Message] from [account] to [recipients] over TLS.
     */
    @Throws(IOException::class)
    fun sendMessage(
        account: MailAccount,
        recipients: List<MailAddress>,
        rawRfc5322Message: ByteArray,
    ) {
        val validRecipients = recipients.map { it.address.trim() }.filter { it.contains('@') }.distinct()
        if (validRecipients.isEmpty()) {
            throw SmtpException("Enter a valid recipient address.")
        }

        val conn = connector.connect(account.smtpHost.trim(), account.smtpPort, account.smtpTls, timeoutMillis)
        conn.use { activeConn ->
            val session = SmtpSession(activeConn)
            val ehloLines = session.connectAndAuthenticate(account)
            val fromEmail = sanitizeEnvelopeAddress(account.emailAddress)

            val mailFromReply = session.command("MAIL FROM:<$fromEmail>")
            if (!mailFromReply.isPositive()) {
                throw SmtpException("The server refused the sender address: ${mailFromReply.text}")
            }

            for (rcpt in validRecipients) {
                val safeRcpt = sanitizeEnvelopeAddress(rcpt)
                val rcptReply = session.command("RCPT TO:<$safeRcpt>")
                if (!rcptReply.isPositive()) {
                    throw SmtpException("The server refused the recipient $safeRcpt.")
                }
            }

            val dataReply = session.command("DATA")
            if (dataReply.code != 354) {
                throw SmtpException("The server refused the message body: ${dataReply.text}")
            }

            val stuffed = Rfc5322MessageBuilder.dotStuffForSmtp(rawRfc5322Message)
            session.writeRaw(stuffed)
            session.writeRaw(".\r\n".toByteArray(StandardCharsets.US_ASCII))

            val commitReply = session.readReply()
            if (!commitReply.isPositive()) {
                throw SmtpException("Could not send the mail: ${commitReply.text}")
            }

            try {
                session.command("QUIT")
            } catch (_: IOException) {
                // ignore QUIT transport error after accepted DATA
            }
            // Keep lint quiet on ehloLines
            ehloLines.size
        }
    }

    /**
     * Verifies SMTP TLS connectivity and authentication without sending any mail.
     */
    @Throws(IOException::class)
    fun verifyConnection(account: MailAccount) {
        val conn = connector.connect(account.smtpHost.trim(), account.smtpPort, account.smtpTls, timeoutMillis)
        conn.use { activeConn ->
            val session = SmtpSession(activeConn)
            session.connectAndAuthenticate(account)
            try {
                session.command("QUIT")
            } catch (_: IOException) {
                // ignore
            }
        }
    }

    private class SmtpSession(private val conn: MailConnection) {

        fun connectAndAuthenticate(account: MailAccount): List<String> {
            val greeting = readReply()
            if (greeting.code != 220) {
                throw SmtpException("Unexpected sending server greeting: ${greeting.text}")
            }

            val ehloHost = account.emailAddress.substringAfter('@', "vibeos.local")
                .trim()
                .ifEmpty { "vibeos.local" }
            var ehlo = command("EHLO $ehloHost")
            if (!ehlo.isPositive()) {
                throw SmtpException("Sending server refused EHLO: ${ehlo.text}")
            }

            if (!conn.isTlsActive) {
                val hasStartTls = ehlo.lines.any { it.uppercase(Locale.ROOT).contains("STARTTLS") }
                if (!hasStartTls) {
                    throw SmtpException("The sending server does not offer TLS encryption.")
                }
                val startTlsReply = command("STARTTLS")
                if (startTlsReply.code != 220) {
                    throw SmtpException("Could not start TLS on sending server: ${startTlsReply.text}")
                }
                conn.upgradeToTls(account.smtpHost.trim(), account.smtpPort)
                ehlo = command("EHLO $ehloHost")
                if (!ehlo.isPositive()) {
                    throw SmtpException("Sending server refused EHLO after TLS: ${ehlo.text}")
                }
            }

            if (!conn.isTlsActive) {
                throw SmtpException("Refusing to send credentials without TLS encryption.")
            }

            authenticate(account, ehlo.lines)
            return ehlo.lines
        }

        private fun authenticate(account: MailAccount, ehloLines: List<String>) {
            val authLine = ehloLines.firstOrNull {
                val upper = it.uppercase(Locale.ROOT)
                upper.startsWith("AUTH ") || upper.startsWith("AUTH=")
            }?.uppercase(Locale.ROOT).orEmpty()

            val user = account.effectiveUsername
            val pass = account.password

            if (authLine.contains("PLAIN") || !authLine.contains("LOGIN")) {
                val token = Base64.getEncoder().encodeToString(
                    "\u0000$user\u0000$pass".toByteArray(StandardCharsets.UTF_8),
                )
                val reply = command("AUTH PLAIN $token")
                if (reply.code == 235) return
                if (!authLine.contains("LOGIN")) {
                    throw SmtpException("Username or password was refused by the sending server.")
                }
            }

            // Fallback to AUTH LOGIN.
            val loginStart = command("AUTH LOGIN")
            if (loginStart.code != 334) {
                throw SmtpException("Sending server refused authentication.")
            }
            val userB64 = Base64.getEncoder().encodeToString(user.toByteArray(StandardCharsets.UTF_8))
            val userReply = command(userB64)
            if (userReply.code != 334) {
                throw SmtpException("Username or password was refused by the sending server.")
            }
            val passB64 = Base64.getEncoder().encodeToString(pass.toByteArray(StandardCharsets.UTF_8))
            val passReply = command(passB64)
            if (passReply.code != 235) {
                throw SmtpException("Username or password was refused by the sending server.")
            }
        }

        fun command(cmd: String): SmtpReply {
            writeRaw("$cmd\r\n".toByteArray(StandardCharsets.UTF_8))
            return readReply()
        }

        fun writeRaw(bytes: ByteArray) {
            conn.output.write(bytes)
            conn.output.flush()
        }

        fun readReply(): SmtpReply {
            val lines = ArrayList<String>()
            var code = 0
            while (true) {
                val line = ImapClient.readCrlfLine(conn.input)
                if (line.length < 3) {
                    throw SmtpException("Invalid reply from sending server: $line")
                }
                val parsedCode = line.substring(0, 3).toIntOrNull()
                    ?: throw SmtpException("Invalid status code from sending server: $line")
                code = parsedCode
                val sep = if (line.length > 3) line[3] else ' '
                val text = if (line.length > 4) line.substring(4) else ""
                lines.add(text)
                if (sep != '-') {
                    return SmtpReply(code = code, lines = lines)
                }
            }
        }
    }

    companion object {
        private fun sanitizeEnvelopeAddress(raw: String): String =
            raw.trim().replace("\r", "").replace("\n", "").replace("<", "").replace(">", "")
    }
}
