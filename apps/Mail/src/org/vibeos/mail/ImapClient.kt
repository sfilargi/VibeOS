/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Clean-room RFC 3501 (IMAP4rev1) + RFC 6154 (SPECIAL-USE) + RFC 6851 (MOVE)
 * client over mandatory TLS (`ImplicitTls` or `StartTls`).
 *
 * Never transmits `LOGIN` credentials over an unencrypted connection, uses
 * `BODY.PEEK[]` so syncing does not silently mark mail `\Seen`, supports
 * `{NNN}` octet literals, and issues real `\Deleted` + `EXPUNGE` on 2-step Erase.
 */
class ImapClient(
    private val connector: MailConnector = TlsSocketConnector,
    private val timeoutMillis: Int = 20_000,
) {

    class ImapException(message: String, cause: Throwable? = null) : IOException(message, cause)

    data class FetchedRemoteMessage(
        val uid: Long,
        val flags: Set<String>,
        val rawBytes: ByteArray,
    ) {
        val isSeen: Boolean get() = flags.any { it.equals("\\Seen", ignoreCase = true) }
        val isFlagged: Boolean get() = flags.any { it.equals("\\Flagged", ignoreCase = true) }
    }

    data class DiscoveredFolders(
        val inbox: String = "INBOX",
        val drafts: String = "Drafts",
        val sent: String = "Sent",
        val trash: String = "Trash",
        val archive: String = "Archive",
    )

    internal data class UntaggedResponse(
        val line: String,
        val literals: List<ByteArray> = emptyList(),
    )

    internal data class CommandResult(
        val status: String,
        val message: String,
        val untagged: List<UntaggedResponse>,
    ) {
        val isOk: Boolean get() = status.equals("OK", ignoreCase = true)
    }

    /**
     * Connects, authenticates, discovers SPECIAL-USE mailbox names, and logs out.
     * Used during account setup to verify credentials and folder layout.
     */
    @Throws(IOException::class)
    fun verifyAndDiscoverFolders(account: MailAccount): DiscoveredFolders =
        withSession(account) { session ->
            session.discoverFolders(account)
        }

    /**
     * Fetches up to [limit] newest messages from [folder] using `BODY.PEEK[]`
     * (never modifying `\Seen` flags).
     */
    @Throws(IOException::class)
    fun fetchRecentMessages(
        account: MailAccount,
        folder: String,
        limit: Int = 50,
    ): List<FetchedRemoteMessage> = withSession(account) { session ->
        val selectRes = session.command("SELECT ${quoteImapString(folder)}")
        if (!selectRes.isOk) {
            // Optional folder (e.g. Drafts/Trash not yet created on server) returns empty list.
            return@withSession emptyList()
        }
        val uids = session.searchAllUids()
        if (uids.isEmpty()) return@withSession emptyList()
        val targetUids = uids.takeLast(limit.coerceAtLeast(1))
        val uidSet = compressUidSet(targetUids)
        val fetchRes = session.command("UID FETCH $uidSet (UID FLAGS BODY.PEEK[])")
        if (!fetchRes.isOk) {
            throw ImapException("Could not load mail from $folder: ${fetchRes.message}")
        }
        parseFetchedMessages(fetchRes.untagged).sortedByDescending { it.uid }
    }

    /** Marks [uid] in [folder] as `\Seen` on the server. */
    @Throws(IOException::class)
    fun markSeen(account: MailAccount, folder: String, uid: Long) = withSession(account) { session ->
        val selectRes = session.command("SELECT ${quoteImapString(folder)}")
        if (!selectRes.isOk) return@withSession
        session.command("UID STORE $uid +FLAGS.SILENT (\\Seen)")
    }

    /** Clears `\Seen` on [uid] in [folder] on the server. */
    @Throws(IOException::class)
    fun markUnread(account: MailAccount, folder: String, uid: Long) = withSession(account) { session ->
        val selectRes = session.command("SELECT ${quoteImapString(folder)}")
        if (!selectRes.isOk) return@withSession
        session.command("UID STORE $uid -FLAGS.SILENT (\\Seen)")
    }

    /** Sets or clears `\Flagged` (starred) on [uid] in [folder] on the server. */
    @Throws(IOException::class)
    fun setFlagged(account: MailAccount, folder: String, uid: Long, flagged: Boolean) = withSession(account) { session ->
        val selectRes = session.command("SELECT ${quoteImapString(folder)}")
        if (!selectRes.isOk) return@withSession
        val op = if (flagged) "+FLAGS.SILENT" else "-FLAGS.SILENT"
        session.command("UID STORE $uid $op (\\Flagged)")
    }

    /**
     * Moves [uid] from [fromFolder] to [toFolder] using RFC 6851 `UID MOVE` when advertised,
     * falling back to `UID COPY` + `UID STORE +FLAGS.SILENT (\Deleted)` + `EXPUNGE`.
     *
     * Returns the confirmed destination UID in [toFolder] (from RFC 4315 `[COPYUID ...]` or
     * a unique fallback `UID SEARCH HEADER Message-ID`), or `null` if the destination UID
     * could not be confirmed.
     */
    @Throws(IOException::class)
    fun moveMessage(
        account: MailAccount,
        fromFolder: String,
        toFolder: String,
        uid: Long,
        messageIdHeader: String? = null,
    ): Long? = withSession(account) { session ->
        if (fromFolder.equals(toFolder, ignoreCase = true)) return@withSession uid
        val selectRes = session.command("SELECT ${quoteImapString(fromFolder)}")
        if (!selectRes.isOk) {
            throw ImapException("Could not open $fromFolder: ${selectRes.message}")
        }
        val moveOrCopyRes = if ("MOVE" in session.capabilities) {
            val moveRes = session.command("UID MOVE $uid ${quoteImapString(toFolder)}")
            if (!moveRes.isOk) {
                throw ImapException("Could not move mail to $toFolder: ${moveRes.message}")
            }
            moveRes
        } else {
            val copyRes = session.command("UID COPY $uid ${quoteImapString(toFolder)}")
            if (!copyRes.isOk) {
                throw ImapException("Could not copy mail to $toFolder: ${copyRes.message}")
            }
            session.command("UID STORE $uid +FLAGS.SILENT (\\Deleted)")
            session.expungeUids(listOf(uid))
            copyRes
        }
        parseCopyUidDestination(moveOrCopyRes, uid)
            ?: messageIdHeader?.let { session.findUniqueUidByMessageId(toFolder, it) }
    }

    /**
     * Permanently erases [uids] from [trashFolder] using `\Deleted` + `EXPUNGE` (or `UID EXPUNGE`).
     */
    @Throws(IOException::class)
    fun eraseMessages(
        account: MailAccount,
        trashFolder: String,
        uids: List<Long>,
    ) = withSession(account) { session ->
        if (uids.isEmpty()) return@withSession
        val selectRes = session.command("SELECT ${quoteImapString(trashFolder)}")
        if (!selectRes.isOk) return@withSession
        val uidSet = compressUidSet(uids)
        val storeRes = session.command("UID STORE $uidSet +FLAGS.SILENT (\\Deleted)")
        if (!storeRes.isOk) {
            throw ImapException("Could not erase mail on server: ${storeRes.message}")
        }
        session.expungeUids(uids)
    }

    /**
     * Appends a raw RFC 5322 message into [folder] (e.g. `Drafts` or `Sent`).
     */
    @Throws(IOException::class)
    fun appendMessage(
        account: MailAccount,
        folder: String,
        flags: List<String>,
        rawMessage: ByteArray,
    ) = withSession(account) { session ->
        val flagList = flags.joinToString(" ")
        val tag = session.nextTag()
        val header = "$tag APPEND ${quoteImapString(folder)} ($flagList) {${rawMessage.size}}\r\n"
        session.writeRaw(header.toByteArray(StandardCharsets.US_ASCII))
        session.awaitContinuation(tag)
        session.writeRaw(rawMessage)
        session.writeRaw("\r\n".toByteArray(StandardCharsets.US_ASCII))
        val res = session.readTaggedResponse(tag)
        if (!res.isOk) {
            throw ImapException("Could not save mail to $folder: ${res.message}")
        }
    }

    private fun <T> withSession(account: MailAccount, block: (ImapSession) -> T): T {
        val conn = connector.connect(account.imapHost.trim(), account.imapPort, account.imapTls, timeoutMillis)
        conn.use { activeConn ->
            val session = ImapSession(activeConn)
            session.authenticate(account)
            try {
                return block(session)
            } finally {
                try {
                    session.command("LOGOUT")
                } catch (_: IOException) {
                    // ignore logout error during cleanup
                }
            }
        }
    }

    private class ImapSession(private val conn: MailConnection) {
        private var tagCounter = 0
        val capabilities = LinkedHashSet<String>()

        fun nextTag(): String = "A${(++tagCounter).toString().padStart(3, '0')}"

        fun authenticate(account: MailAccount) {
            val greeting = readRawLine()
            if (!greeting.startsWith("* OK", ignoreCase = true) &&
                !greeting.startsWith("* PREAUTH", ignoreCase = true)
            ) {
                throw ImapException("Unexpected mail server greeting: $greeting")
            }
            parseCapabilityTokens(greeting)

            if (capabilities.isEmpty()) {
                refreshCapabilities()
            }

            if (!conn.isTlsActive) {
                if ("STARTTLS" !in capabilities) {
                    throw ImapException("The mail server does not offer TLS encryption.")
                }
                val startTlsRes = command("STARTTLS")
                if (!startTlsRes.isOk) {
                    throw ImapException("Could not start TLS encryption: ${startTlsRes.message}")
                }
                conn.upgradeToTls(account.imapHost.trim(), account.imapPort)
                capabilities.clear()
                refreshCapabilities()
            }

            if (!conn.isTlsActive) {
                throw ImapException("Refusing to sign in without TLS encryption.")
            }

            val loginRes = command(
                "LOGIN ${quoteImapString(account.effectiveUsername)} ${quoteImapString(account.password)}",
            )
            if (!loginRes.isOk) {
                throw ImapException("Username or password was refused.")
            }
            // Capabilities may expand after authentication (RFC 3501 §7.2.1).
            parseCapabilityTokens(loginRes.message)
            for (u in loginRes.untagged) parseCapabilityTokens(u.line)
            if ("MOVE" !in capabilities && "UIDPLUS" !in capabilities) {
                refreshCapabilities()
            }
        }

        fun refreshCapabilities() {
            val res = command("CAPABILITY")
            for (u in res.untagged) parseCapabilityTokens(u.line)
            parseCapabilityTokens(res.message)
        }

        private fun parseCapabilityTokens(line: String) {
            val upper = line.uppercase(Locale.ROOT)
            val idx = upper.indexOf("CAPABILITY ")
            if (idx < 0) return
            val rest = upper.substring(idx + "CAPABILITY ".length).substringBefore(']')
            for (tok in rest.split(' ')) {
                val t = tok.trim()
                if (t.isNotEmpty()) capabilities.add(t)
            }
        }

        fun discoverFolders(account: MailAccount): DiscoveredFolders {
            var inbox = account.inboxFolder.ifBlank { "INBOX" }
            var drafts = account.draftsFolder.ifBlank { "Drafts" }
            var sent = account.sentFolder.ifBlank { "Sent" }
            var trash = account.trashFolder.ifBlank { "Trash" }
            var archive = account.archiveFolder.ifBlank { "Archive" }

            val listRes = command("LIST \"\" \"*\"")
            if (!listRes.isOk) {
                return DiscoveredFolders(inbox, drafts, sent, trash, archive)
            }
            for (u in listRes.untagged) {
                val parsed = parseListLine(u.line) ?: continue
                val (attrs, name) = parsed
                val attrsLower = attrs.map { it.lowercase(Locale.ROOT) }.toSet()
                when {
                    name.equals("INBOX", ignoreCase = true) -> inbox = name
                    "\\drafts" in attrsLower -> drafts = name
                    "\\sent" in attrsLower -> sent = name
                    "\\trash" in attrsLower -> trash = name
                    "\\archive" in attrsLower -> archive = name
                }
            }
            return DiscoveredFolders(inbox = inbox, drafts = drafts, sent = sent, trash = trash, archive = archive)
        }

        fun searchAllUids(): List<Long> {
            val res = command("UID SEARCH ALL")
            if (!res.isOk) return emptyList()
            return parseSearchUids(res.untagged)
        }

        fun findUniqueUidByMessageId(folder: String, messageIdHeader: String): Long? {
            val cleanId = messageIdHeader.trim().replace("\r", "").replace("\n", "")
            if (cleanId.isEmpty()) return null
            val selectRes = command("SELECT ${quoteImapString(folder)}")
            if (!selectRes.isOk) return null
            val searchRes = command("UID SEARCH HEADER Message-ID ${quoteImapString(cleanId)}")
            if (!searchRes.isOk) return null
            val matched = parseSearchUids(searchRes.untagged)
            return if (matched.size == 1) matched[0] else null
        }

        fun awaitContinuation(tag: String) {
            val prefix = "$tag "
            var untaggedCount = 0
            while (true) {
                val line = readRawLine()
                when {
                    line.startsWith("+") -> return
                    line.startsWith(prefix) -> {
                        throw ImapException("Server refused message append: $line")
                    }
                    line.startsWith("* ") -> {
                        consumeTrailingLiterals(line)
                        untaggedCount++
                        if (untaggedCount > MAX_APPEND_UNTAGGED_LINES) {
                            throw ImapException("Server sent too many untagged responses before append continuation.")
                        }
                    }
                    else -> throw ImapException("Server refused message append: $line")
                }
            }
        }

        fun expungeUids(uids: List<Long>) {
            if ("UIDPLUS" in capabilities && uids.isNotEmpty()) {
                command("UID EXPUNGE ${compressUidSet(uids)}")
            } else {
                command("EXPUNGE")
            }
        }

        fun command(cmd: String): CommandResult {
            val tag = nextTag()
            writeRaw("$tag $cmd\r\n".toByteArray(StandardCharsets.UTF_8))
            return readTaggedResponse(tag)
        }

        fun writeRaw(bytes: ByteArray) {
            conn.output.write(bytes)
            conn.output.flush()
        }

        fun readTaggedResponse(tag: String): CommandResult {
            val untagged = ArrayList<UntaggedResponse>()
            val prefix = "$tag "
            while (true) {
                val firstLine = readRawLine()
                if (firstLine.startsWith(prefix)) {
                    val rest = firstLine.substring(prefix.length)
                    val space = rest.indexOf(' ')
                    val status = if (space > 0) rest.substring(0, space) else rest
                    val msg = if (space > 0) rest.substring(space + 1) else ""
                    return CommandResult(status = status, message = msg, untagged = untagged)
                }
                val combined = StringBuilder(firstLine)
                val literals = consumeTrailingLiterals(firstLine, combined)
                untagged.add(UntaggedResponse(line = combined.toString(), literals = literals))
            }
        }

        private fun consumeTrailingLiterals(
            firstLine: String,
            combined: StringBuilder? = null,
        ): List<ByteArray> {
            val literals = ArrayList<ByteArray>()
            var currentLine = firstLine
            var isFirstLine = true
            var totalLiteralBytes = 0L
            while (true) {
                val litLen = parseTrailingLiteralSize(currentLine, checkStatusLine = isFirstLine) ?: break
                totalLiteralBytes += litLen.toLong()
                if (totalLiteralBytes > MAX_LITERAL_BYTES.toLong()) {
                    throw ImapException("Mail response literals exceed maximum supported size.")
                }
                val litBytes = readExactBytes(conn.input, litLen)
                literals.add(litBytes)
                currentLine = readRawLine()
                isFirstLine = false
                combined?.append(' ')?.append(currentLine)
            }
            return literals
        }

        fun readRawLine(): String = readCrlfLine(conn.input)
    }

    companion object {
        internal const val MAX_LINE_BYTES = 64 * 1024
        internal const val MAX_LITERAL_BYTES = 25 * 1024 * 1024
        private const val MAX_APPEND_UNTAGGED_LINES = 256
        private const val MAX_COPYUID_EXPAND = 1024

        private val LITERAL_SIZE_REGEX = Regex("""\{(\d+)\+?\}\s*$""")
        private val STATUS_UNTAGGED_REGEX = Regex("""^\*\s+(?:OK|NO|BAD|BYE|PREAUTH)(?:\s|$)""", RegexOption.IGNORE_CASE)
        private val COPYUID_REGEX = Regex("""\[COPYUID\s+\d+\s+([0-9,:]+)\s+([0-9,:]+)\]""", RegexOption.IGNORE_CASE)
        private val LIST_LINE_REGEX = Regex("""^\*\s+LIST\s+\(([^)]*)\)\s+(?:"[^"]*"|NIL)\s+(.+)$""", RegexOption.IGNORE_CASE)
        private val UID_REGEX = Regex("""\bUID\s+(\d+)\b""", RegexOption.IGNORE_CASE)
        private val FLAGS_REGEX = Regex("""\bFLAGS\s+\(([^)]*)\)""", RegexOption.IGNORE_CASE)

        /**
         * Escapes a string as an IMAP quoted string (RFC 3501 §9).
         */
        fun quoteImapString(value: String): String {
            val escaped = value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "")
                .replace("\n", "")
            return "\"$escaped\""
        }

        /**
         * Parses an IMAP `* LIST (\HasNoChildren \Trash) "/" "Deleted Messages"` line.
         */
        fun parseListLine(line: String): Pair<List<String>, String>? {
            val match = LIST_LINE_REGEX.matchEntire(line.trim()) ?: return null
            val attrs = match.groupValues[1].trim()
                .split(Regex("""\s+"""))
                .filter { it.isNotEmpty() }
            var name = match.groupValues[2].trim()
            if (name.startsWith("\"") && name.endsWith("\"") && name.length >= 2) {
                name = name.substring(1, name.length - 1)
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\")
            }
            return attrs to name
        }

        internal fun parseFetchedMessages(untagged: List<UntaggedResponse>): List<FetchedRemoteMessage> {
            val out = ArrayList<FetchedRemoteMessage>()
            for (u in untagged) {
                if (!u.line.startsWith("* ")) continue
                if (!u.line.contains("FETCH", ignoreCase = true)) continue
                val uid = UID_REGEX.find(u.line)?.groupValues?.get(1)?.toLongOrNull() ?: continue
                val flagsRaw = FLAGS_REGEX.find(u.line)?.groupValues?.get(1).orEmpty()
                val flags = flagsRaw.trim()
                    .split(Regex("""\s+"""))
                    .filter { it.isNotEmpty() }
                    .toSet()
                val body = u.literals.firstOrNull() ?: continue
                out.add(FetchedRemoteMessage(uid = uid, flags = flags, rawBytes = body))
            }
            return out
        }

        /** Compresses sorted UIDs into RFC 3501 sequence-set ranges, e.g. `1:3,7,9:10`. */
        fun compressUidSet(uids: List<Long>): String {
            val sorted = uids.distinct().sorted()
            if (sorted.isEmpty()) return ""
            val parts = ArrayList<String>()
            var rangeStart = sorted[0]
            var prev = sorted[0]
            for (i in 1 until sorted.size) {
                val cur = sorted[i]
                if (cur == prev + 1L) {
                    prev = cur
                } else {
                    parts.add(if (rangeStart == prev) "$rangeStart" else "$rangeStart:$prev")
                    rangeStart = cur
                    prev = cur
                }
            }
            parts.add(if (rangeStart == prev) "$rangeStart" else "$rangeStart:$prev")
            return parts.joinToString(",")
        }

        internal fun parseSearchUids(untagged: List<UntaggedResponse>): List<Long> {
            val out = ArrayList<Long>()
            for (u in untagged) {
                if (u.line.startsWith("* SEARCH", ignoreCase = true)) {
                    val tokens = u.line.substring("* SEARCH".length).trim().split(Regex("""\s+"""))
                    for (t in tokens) {
                        t.toLongOrNull()?.let { out.add(it) }
                    }
                }
            }
            return out.sorted()
        }

        /**
         * Extracts the destination UID corresponding to [sourceUid] from an RFC 4315
         * `[COPYUID <uidvalidity> <src-uid-set> <dst-uid-set>]` response code in either
         * the tagged OK message (typical for `UID COPY`) or an untagged `* OK` line
         * (required by RFC 6851 §4.3 for `UID MOVE`).
         */
        internal fun parseCopyUidDestination(result: CommandResult, sourceUid: Long): Long? {
            val candidates = sequence {
                yield(result.message)
                for (u in result.untagged) yield(u.line)
            }
            for (line in candidates) {
                val match = COPYUID_REGEX.find(line) ?: continue
                val srcUids = expandUidSet(match.groupValues[1], MAX_COPYUID_EXPAND) ?: continue
                val dstUids = expandUidSet(match.groupValues[2], MAX_COPYUID_EXPAND) ?: continue
                if (srcUids.size == dstUids.size) {
                    val idx = srcUids.indexOf(sourceUid)
                    if (idx >= 0) return dstUids[idx]
                } else if (dstUids.size == 1 && sourceUid in srcUids) {
                    return dstUids[0]
                }
            }
            return null
        }

        internal fun expandUidSet(spec: String, limit: Int = MAX_COPYUID_EXPAND): List<Long>? {
            val out = ArrayList<Long>()
            for (part in spec.split(',')) {
                val trimmed = part.trim()
                if (trimmed.isEmpty()) continue
                val colon = trimmed.indexOf(':')
                if (colon >= 0) {
                    val start = trimmed.substring(0, colon).toLongOrNull() ?: return null
                    val end = trimmed.substring(colon + 1).toLongOrNull() ?: return null
                    val lo = minOf(start, end)
                    val hi = maxOf(start, end)
                    val span = hi - lo + 1L
                    if (span <= 0L || out.size + span > limit.toLong()) return null
                    var v = lo
                    while (v <= hi) {
                        out.add(v)
                        v++
                    }
                } else {
                    val uid = trimmed.toLongOrNull() ?: return null
                    if (out.size >= limit) return null
                    out.add(uid)
                }
            }
            return out
        }

        @Throws(ImapException::class)
        internal fun parseTrailingLiteralSize(
            line: String,
            checkStatusLine: Boolean = true,
        ): Int? {
            if (checkStatusLine && STATUS_UNTAGGED_REGEX.containsMatchIn(line)) return null
            val match = LITERAL_SIZE_REGEX.find(line) ?: return null
            val size = match.groupValues[1].toLongOrNull()
                ?: throw ImapException("Invalid mail literal size.")
            if (size < 0L || size > MAX_LITERAL_BYTES.toLong()) {
                throw ImapException("Mail message exceeds maximum supported size ($size bytes).")
            }
            return size.toInt()
        }

        @Throws(IOException::class)
        internal fun readCrlfLine(
            input: InputStream,
            maxBytes: Int = MAX_LINE_BYTES,
        ): String {
            val buf = ByteArrayOutputStream(128)
            var prev = -1
            while (true) {
                val b = input.read()
                if (b < 0) {
                    if (buf.size() == 0) throw EOFException("Connection closed by mail server.")
                    break
                }
                if (b == '\n'.code) {
                    val bytes = buf.toByteArray()
                    val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                    return String(bytes, 0, len, StandardCharsets.ISO_8859_1)
                }
                if (buf.size() >= maxBytes) {
                    throw ImapException("Mail server response line exceeded limit ($maxBytes bytes).")
                }
                buf.write(b)
                prev = b
            }
            return String(buf.toByteArray(), StandardCharsets.ISO_8859_1)
        }

        @Throws(IOException::class)
        internal fun readExactBytes(
            input: InputStream,
            count: Int,
            maxBytes: Int = MAX_LITERAL_BYTES,
        ): ByteArray {
            if (count < 0 || count > maxBytes) {
                throw ImapException("Mail literal size $count exceeds limit ($maxBytes bytes).")
            }
            val out = ByteArray(count)
            var read = 0
            while (read < count) {
                val n = input.read(out, read, count - read)
                if (n < 0) throw EOFException("Unexpected end of stream reading mail literal.")
                read += n
            }
            return out
        }
    }
}
