/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Base64
import java.util.Locale
import java.util.UUID

/**
 * Clean-room RFC 5322 + MIME (RFC 2045–2049, RFC 2047, RFC 2231, RFC 3834) parser
 * and RFC 5322 message builder. Zero Android framework dependencies.
 */
object Rfc5322MimeParser {

    data class ParsedMessage(
        val message: MailMessage,
        val parsedAttachments: List<ParsedAttachment>,
    )

    private val ENCODED_WORD_REGEX = Regex("""=\?([^?\s]+)\?([bBqQ])\?([^?\s]*)\?=""")
    private val ADJACENT_ENCODED_SPACE = Regex("""(\?=)[ \t]+(=\?)""")

    private val AUTOMATED_PRECEDENCE_VALUES = setOf("bulk", "list", "junk", "auto_reply")

    private val FALLBACK_DATE_FORMATTERS = listOf(
        DateTimeFormatter.RFC_1123_DATE_TIME,
        DateTimeFormatter.ofPattern("d MMM yyyy HH:mm:ss Z", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm Z", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("d MMM yyyy HH:mm Z", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("EEE, d MMM yy HH:mm:ss Z", Locale.ENGLISH),
    )

    /**
     * Parses raw RFC 5322 / MIME bytes into a [ParsedMessage] ready for SQLite and disk storage.
     */
    fun parse(
        rawBytes: ByteArray,
        mailbox: Mailbox = Mailbox.Inbox,
        remoteUid: Long? = null,
        isNew: Boolean = true,
        isStarred: Boolean = false,
        fallbackSentAtMillis: Long = System.currentTimeMillis(),
    ): ParsedMessage {
        val (headers, bodyBytes) = splitHeadersAndBody(rawBytes)
        val fromList = parseAddressList(headerFirst(headers, "From").orEmpty())
        val from = fromList.firstOrNull() ?: MailAddress(name = null, address = "")
        val to = parseAddressList(headerAll(headers, "To").joinToString(", "))
        val cc = parseAddressList(headerAll(headers, "Cc").joinToString(", "))
        val subject = decodeEncodedWords(headerFirst(headers, "Subject").orEmpty()).trim()
        val messageId = headerFirst(headers, "Message-ID")?.trim()
        val inReplyTo = headerFirst(headers, "In-Reply-To")?.trim()
        val references = headerFirst(headers, "References")?.trim()
        val dateRaw = headerFirst(headers, "Date")
        val sentAtMillis = parseDateMillis(dateRaw) ?: fallbackSentAtMillis
        val isAutomated = detectAutomated(headers)

        val collector = MimeCollector()
        parseMimeEntity(headers, bodyBytes, partPrefix = "1", collector = collector)

        val rawHtml = collector.htmlParts.joinToString("\n").takeIf { it.isNotBlank() }
        val sanitizedHtml = rawHtml?.let { HtmlMailSanitizer.sanitize(it) }
        val plainCombined = collector.plainParts.joinToString("\n\n").trim()

        // Plain-text-first: prefer text/plain when present; fall back to sanitized HTML text.
        // Still inspect HTML for remote image URLs so the Pictures toggle protects the user.
        val bodyText = when {
            plainCombined.isNotEmpty() -> plainCombined
            sanitizedHtml != null -> sanitizedHtml.plainText
            else -> ""
        }
        val remoteUrls = sanitizedHtml?.remoteImageUrls.orEmpty()

        val message = MailMessage(
            remoteUid = remoteUid,
            messageIdHeader = messageId,
            inReplyTo = inReplyTo,
            references = references,
            mailbox = mailbox,
            from = from,
            to = to,
            cc = cc,
            subject = subject,
            sentAtMillis = sentAtMillis,
            isNew = isNew,
            isStarred = isStarred,
            isAutomated = isAutomated,
            bodyText = bodyText,
            rawHtml = rawHtml,
            hasRemoteImages = remoteUrls.isNotEmpty(),
            remoteImageUrls = remoteUrls,
            picturesLoaded = false,
            attachments = collector.attachments.map { it.meta },
        )
        return ParsedMessage(message = message, parsedAttachments = collector.attachments)
    }

    /**
     * Strictly header-driven automated mail detection (no heuristic guessing on sender name or body):
     *  - RFC 3834 `Auto-Submitted` present and not `"no"`
     *  - RFC 2369 `List-Unsubscribe` present and non-blank
     *  - RFC 2919 `List-Id` present and non-blank
     *  - `Precedence` in `{bulk, list, junk, auto_reply}`
     *  - `X-Auto-Response-Suppress` present and non-blank
     */
    fun detectAutomated(headers: Map<String, List<String>>): Boolean {
        val autoSubmitted = headerFirst(headers, "Auto-Submitted")
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
        if (!autoSubmitted.isNullOrEmpty() && autoSubmitted != "no") {
            return true
        }
        if (!headerFirst(headers, "List-Unsubscribe").isNullOrBlank()) {
            return true
        }
        if (!headerFirst(headers, "List-Id").isNullOrBlank()) {
            return true
        }
        val precedence = headerFirst(headers, "Precedence")
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
        if (precedence != null && precedence in AUTOMATED_PRECEDENCE_VALUES) {
            return true
        }
        if (!headerFirst(headers, "X-Auto-Response-Suppress").isNullOrBlank()) {
            return true
        }
        return false
    }

    /**
     * Splits raw MIME bytes into unfolded lowercase-keyed headers and raw body bytes.
     */
    fun splitHeadersAndBody(raw: ByteArray): Pair<Map<String, List<String>>, ByteArray> {
        var sepStart = -1
        var sepLen = 0
        var i = 0
        while (i < raw.size) {
            if (i + 3 < raw.size &&
                raw[i] == '\r'.code.toByte() &&
                raw[i + 1] == '\n'.code.toByte() &&
                raw[i + 2] == '\r'.code.toByte() &&
                raw[i + 3] == '\n'.code.toByte()
            ) {
                sepStart = i
                sepLen = 4
                break
            }
            if (i + 1 < raw.size &&
                raw[i] == '\n'.code.toByte() &&
                raw[i + 1] == '\n'.code.toByte()
            ) {
                sepStart = i
                sepLen = 2
                break
            }
            i++
        }

        val headerText = if (sepStart >= 0) {
            String(raw, 0, sepStart, StandardCharsets.ISO_8859_1)
        } else {
            String(raw, StandardCharsets.ISO_8859_1)
        }
        val bodyBytes = if (sepStart >= 0) {
            raw.copyOfRange(sepStart + sepLen, raw.size)
        } else {
            ByteArray(0)
        }
        return parseHeaders(headerText) to bodyBytes
    }

    fun parseHeaders(headerBlock: String): Map<String, List<String>> {
        val result = LinkedHashMap<String, MutableList<String>>()
        val unfolded = ArrayList<String>()
        for (rawLine in headerBlock.replace("\r\n", "\n").split('\n')) {
            if (rawLine.isEmpty()) continue
            if ((rawLine[0] == ' ' || rawLine[0] == '\t') && unfolded.isNotEmpty()) {
                val prev = unfolded.removeAt(unfolded.lastIndex)
                unfolded.add("$prev ${rawLine.trim()}")
            } else {
                unfolded.add(rawLine)
            }
        }
        for (line in unfolded) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            val value = line.substring(colon + 1).trim()
            result.getOrPut(key) { ArrayList() }.add(value)
        }
        return result
    }

    fun headerFirst(headers: Map<String, List<String>>, name: String): String? =
        headers[name.lowercase(Locale.ROOT)]?.firstOrNull()

    fun headerAll(headers: Map<String, List<String>>, name: String): List<String> =
        headers[name.lowercase(Locale.ROOT)].orEmpty()

    /**
     * Decodes RFC 2047 `=?charset?B/Q?...?=` encoded-words.
     */
    fun decodeEncodedWords(input: String): String {
        if (!input.contains("=?")) return input
        // RFC 2047 §6.2: linear whitespace between adjacent encoded-words is ignored.
        var normalized = input
        while (ADJACENT_ENCODED_SPACE.containsMatchIn(normalized)) {
            normalized = ADJACENT_ENCODED_SPACE.replace(normalized, "$1$2")
        }
        return ENCODED_WORD_REGEX.replace(normalized) { match ->
            val charsetName = match.groupValues[1]
            val encoding = match.groupValues[2].uppercase(Locale.ROOT)
            val payload = match.groupValues[3]
            val charset = resolveCharset(charsetName)
            try {
                val bytes = when (encoding) {
                    "B" -> Base64.getMimeDecoder().decode(payload)
                    "Q" -> decodeQuotedPrintable(
                        payload.replace('_', ' ').toByteArray(StandardCharsets.ISO_8859_1),
                    )
                    else -> return@replace match.value
                }
                String(bytes, charset)
            } catch (_: Exception) {
                match.value
            }
        }
    }

    /**
     * Parses a comma-separated RFC 5322 address list, respecting quoted display names.
     */
    fun parseAddressList(headerValue: String): List<MailAddress> {
        if (headerValue.isBlank()) return emptyList()
        val entries = splitRespectingQuotes(headerValue, ',')
        val result = ArrayList<MailAddress>(entries.size)
        for (rawEntry in entries) {
            val trimmed = rawEntry.trim()
            if (trimmed.isEmpty()) continue
            val parsed = parseSingleAddress(trimmed)
            if (parsed != null) {
                result.add(parsed)
            }
        }
        return result
    }

    private fun parseSingleAddress(raw: String): MailAddress? {
        val lt = raw.lastIndexOf('<')
        val gt = raw.lastIndexOf('>')
        if (lt >= 0 && gt > lt) {
            val addr = raw.substring(lt + 1, gt).trim()
            val nameRaw = raw.substring(0, lt).trim()
                .removePrefix("\"")
                .removeSuffix("\"")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .trim()
            val name = decodeEncodedWords(nameRaw).takeIf { it.isNotEmpty() }
            if (addr.isEmpty() && name == null) return null
            return MailAddress(name = name, address = addr)
        }
        // Handle "user@example.com (Display Name)" or bare "user@example.com" / display name.
        val parenStart = raw.indexOf('(')
        val parenEnd = raw.lastIndexOf(')')
        if (parenStart > 0 && parenEnd > parenStart) {
            val addr = raw.substring(0, parenStart).trim()
            val name = decodeEncodedWords(raw.substring(parenStart + 1, parenEnd).trim())
                .takeIf { it.isNotEmpty() }
            return MailAddress(name = name, address = addr)
        }
        val decoded = decodeEncodedWords(raw.removePrefix("\"").removeSuffix("\"").trim())
        if (decoded.isEmpty()) return null
        return if (decoded.contains('@')) {
            MailAddress(name = null, address = decoded)
        } else {
            MailAddress(name = decoded, address = "")
        }
    }

    /**
     * Parses an RFC 5322 `Date` header into epoch milliseconds.
     */
    fun parseDateMillis(dateHeader: String?): Long? {
        if (dateHeader.isNullOrBlank()) return null
        // Remove trailing comments like "(UTC)" or "(GMT+00:00)".
        var cleaned = dateHeader.replace(Regex("""\([^)]*\)"""), "").trim()
        cleaned = cleaned.replace(Regex("""\s+"""), " ")
        // Map legacy RFC 2822 named zones to numeric offsets.
        val zoneReplacements = mapOf(
            " UT" to " +0000",
            " GMT" to " +0000",
            " UTC" to " +0000",
            " EST" to " -0500",
            " EDT" to " -0400",
            " CST" to " -0600",
            " CDT" to " -0500",
            " MST" to " -0700",
            " MDT" to " -0600",
            " PST" to " -0800",
            " PDT" to " -0700",
            " CET" to " +0100",
            " CEST" to " +0200",
            " BST" to " +0100",
            " EET" to " +0200",
            " EEST" to " +0300",
        )
        for ((suffix, offset) in zoneReplacements) {
            if (cleaned.endsWith(suffix, ignoreCase = true)) {
                cleaned = cleaned.substring(0, cleaned.length - suffix.length) + offset
                break
            }
        }
        for (fmt in FALLBACK_DATE_FORMATTERS) {
            try {
                return ZonedDateTime.parse(cleaned, fmt).toInstant().toEpochMilli()
            } catch (_: DateTimeParseException) {
                // try next
            }
        }
        return null
    }

    /**
     * Decodes MIME `quoted-printable` bytes per RFC 2045 §6.7.
     */
    fun decodeQuotedPrintable(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size)
        var i = 0
        while (i < input.size) {
            val b = input[i].toInt() and 0xFF
            if (b == '='.code) {
                if (i + 2 < input.size &&
                    input[i + 1] == '\r'.code.toByte() &&
                    input[i + 2] == '\n'.code.toByte()
                ) {
                    i += 3
                    continue
                }
                if (i + 1 < input.size && input[i + 1] == '\n'.code.toByte()) {
                    i += 2
                    continue
                }
                if (i + 2 < input.size) {
                    val hi = hexDigit(input[i + 1].toInt() and 0xFF)
                    val lo = hexDigit(input[i + 2].toInt() and 0xFF)
                    if (hi >= 0 && lo >= 0) {
                        out.write((hi shl 4) or lo)
                        i += 3
                        continue
                    }
                }
            }
            out.write(b)
            i++
        }
        return out.toByteArray()
    }

    /**
     * Sanitizes an attachment filename against path traversal and control characters.
     */
    fun sanitizeFileName(rawName: String?): String {
        val decoded = decodeEncodedWords(rawName.orEmpty()).trim()
        val leaf = decoded
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace('\u0000', '_')
            .replace(Regex("""[\r\n\t]"""), " ")
            .trim()
        if (leaf.isEmpty() || leaf == "." || leaf == "..") {
            return "attachment.bin"
        }
        return leaf
    }

    /**
     * Parses an RFC 6068 `mailto:` URI into a [MailtoRequest].
     */
    fun parseMailtoUri(uriString: String): MailtoRequest {
        if (!uriString.startsWith("mailto:", ignoreCase = true)) {
            return MailtoRequest()
        }
        val body = uriString.substring(7)
        val qIdx = body.indexOf('?')
        val toPart = if (qIdx >= 0) body.substring(0, qIdx) else body
        val queryPart = if (qIdx >= 0) body.substring(qIdx + 1) else ""

        val toList = ArrayList<String>()
        val decodedTo = urlDecodeSafe(toPart).trim()
        if (decodedTo.isNotEmpty()) toList.add(decodedTo)

        var cc = ""
        var subject = ""
        var textBody = ""
        if (queryPart.isNotEmpty()) {
            for (pair in queryPart.split('&')) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val key = urlDecodeSafe(pair.substring(0, eq)).lowercase(Locale.ROOT)
                val value = urlDecodeSafe(pair.substring(eq + 1))
                when (key) {
                    "to" -> if (value.isNotBlank()) toList.add(value.trim())
                    "cc" -> cc = value.trim()
                    "subject" -> subject = value
                    "body" -> textBody = value
                }
            }
        }
        return MailtoRequest(
            to = toList.joinToString(", "),
            cc = cc,
            subject = subject,
            body = textBody,
        )
    }

    private class MimeCollector {
        val plainParts = ArrayList<String>()
        val htmlParts = ArrayList<String>()
        val attachments = ArrayList<ParsedAttachment>()
    }

    private fun parseMimeEntity(
        headers: Map<String, List<String>>,
        bodyBytes: ByteArray,
        partPrefix: String,
        collector: MimeCollector,
    ) {
        val contentTypeHeader = headerFirst(headers, "Content-Type") ?: "text/plain; charset=utf-8"
        val (mimeType, ctParams) = parseHeaderParams(contentTypeHeader)
        val dispositionHeader = headerFirst(headers, "Content-Disposition")
        val (disposition, cdParams) = if (dispositionHeader != null) {
            parseHeaderParams(dispositionHeader)
        } else {
            "" to emptyMap()
        }

        if (mimeType.startsWith("multipart/")) {
            val boundary = ctParams["boundary"]
            if (!boundary.isNullOrEmpty()) {
                val parts = splitMultipart(bodyBytes, boundary)
                parts.forEachIndexed { idx, partBytes ->
                    val (partHeaders, partBody) = splitHeadersAndBody(partBytes)
                    parseMimeEntity(partHeaders, partBody, "$partPrefix.${idx + 1}", collector)
                }
                return
            }
        }

        val transferEncoding = headerFirst(headers, "Content-Transfer-Encoding")
            ?.trim()
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        val decodedBytes = decodeTransferEncoding(bodyBytes, transferEncoding)

        val rawFileName = cdParams["filename*"]?.let { decodeRfc2231(it) }
            ?: cdParams["filename"]
            ?: ctParams["name*"]?.let { decodeRfc2231(it) }
            ?: ctParams["name"]

        val isAttachment = disposition == "attachment" ||
            (rawFileName != null && !mimeType.startsWith("text/plain") && !mimeType.startsWith("text/html")) ||
            (!mimeType.startsWith("text/") && !mimeType.startsWith("multipart/"))

        if (isAttachment) {
            val cleanName = sanitizeFileName(rawFileName ?: defaultFileNameForMime(mimeType, partPrefix))
            val contentId = headerFirst(headers, "Content-ID")?.trim()?.removePrefix("<")?.removeSuffix(">")
            val isInline = disposition == "inline" && contentId != null
            if (!isInline || disposition == "attachment" || rawFileName != null) {
                val meta = MailAttachment(
                    partId = partPrefix,
                    fileName = cleanName,
                    mimeType = mimeType,
                    sizeBytes = decodedBytes.size.toLong(),
                    contentId = contentId,
                    isInline = isInline,
                )
                collector.attachments.add(ParsedAttachment(meta = meta, bytes = decodedBytes))
            }
            return
        }

        val charset = resolveCharset(ctParams["charset"])
        val text = String(decodedBytes, charset).replace("\r\n", "\n").replace('\r', '\n')
        when (mimeType) {
            "text/html" -> collector.htmlParts.add(text)
            "text/plain" -> collector.plainParts.add(text)
            else -> if (mimeType.startsWith("text/")) {
                collector.plainParts.add(text)
            }
        }
    }

    private fun decodeTransferEncoding(body: ByteArray, encoding: String): ByteArray = when (encoding) {
        "base64" -> try {
            val cleaned = ByteArrayOutputStream(body.size)
            for (b in body) {
                val c = b.toInt() and 0xFF
                if (c != '\r'.code && c != '\n'.code && c != ' '.code && c != '\t'.code) {
                    cleaned.write(c)
                }
            }
            Base64.getDecoder().decode(cleaned.toByteArray())
        } catch (_: Exception) {
            try {
                Base64.getMimeDecoder().decode(body)
            } catch (_: Exception) {
                body
            }
        }
        "quoted-printable" -> decodeQuotedPrintable(body)
        else -> body
    }

    private fun splitMultipart(bodyBytes: ByteArray, boundary: String): List<ByteArray> {
        val raw = String(bodyBytes, StandardCharsets.ISO_8859_1)
        val marker = "--$boundary"
        val result = ArrayList<ByteArray>()
        var searchFrom = 0
        var partStart = -1

        while (true) {
            val idx = raw.indexOf(marker, searchFrom)
            if (idx < 0) break
            // Verify boundary begins at start of line.
            val atLineStart = idx == 0 || raw[idx - 1] == '\n' || raw[idx - 1] == '\r'
            if (!atLineStart) {
                searchFrom = idx + marker.length
                continue
            }
            val afterMarker = idx + marker.length
            val isClosing = raw.startsWith("--", afterMarker)

            if (partStart >= 0) {
                var partEnd = idx
                if (partEnd >= 2 && raw[partEnd - 2] == '\r' && raw[partEnd - 1] == '\n') {
                    partEnd -= 2
                } else if (partEnd >= 1 && raw[partEnd - 1] == '\n') {
                    partEnd -= 1
                }
                if (partEnd > partStart) {
                    result.add(bodyBytes.copyOfRange(partStart, partEnd))
                }
            }

            if (isClosing) break

            // Advance past boundary line's CRLF / LF.
            var nextLine = afterMarker
            while (nextLine < raw.length && raw[nextLine] != '\n') {
                nextLine++
            }
            if (nextLine < raw.length && raw[nextLine] == '\n') {
                nextLine++
            }
            partStart = nextLine
            searchFrom = nextLine
        }
        return result
    }

    private fun parseHeaderParams(headerValue: String): Pair<String, Map<String, String>> {
        val segments = splitRespectingQuotes(headerValue, ';')
        val main = segments.firstOrNull()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val params = LinkedHashMap<String, String>()
        for (i in 1 until segments.size) {
            val seg = segments[i].trim()
            val eq = seg.indexOf('=')
            if (eq <= 0) continue
            val k = seg.substring(0, eq).trim().lowercase(Locale.ROOT)
            val v = seg.substring(eq + 1).trim()
                .removePrefix("\"")
                .removeSuffix("\"")
                .replace("\\\"", "\"")
            params[k] = v
        }
        return main to params
    }

    private fun decodeRfc2231(raw: String): String {
        val firstQuote = raw.indexOf('\'')
        val secondQuote = if (firstQuote >= 0) raw.indexOf('\'', firstQuote + 1) else -1
        if (firstQuote > 0 && secondQuote > firstQuote) {
            val charsetName = raw.substring(0, firstQuote)
            val encoded = raw.substring(secondQuote + 1)
            return try {
                URLDecoder.decode(encoded, resolveCharset(charsetName).name())
            } catch (_: Exception) {
                encoded
            }
        }
        return raw
    }

    private fun defaultFileNameForMime(mimeType: String, partPrefix: String): String {
        val ext = when (mimeType) {
            "application/pdf" -> "pdf"
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "text/csv" -> "csv"
            else -> "bin"
        }
        return "attachment-$partPrefix.$ext"
    }

    private fun resolveCharset(name: String?): Charset {
        val clean = name?.trim()?.removePrefix("\"")?.removeSuffix("\"")
            ?.takeIf { it.isNotEmpty() } ?: return StandardCharsets.UTF_8
        return try {
            Charset.forName(clean)
        } catch (_: Exception) {
            StandardCharsets.UTF_8
        }
    }

    private fun splitRespectingQuotes(input: String, delimiter: Char): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var escape = false
        for (ch in input) {
            when {
                escape -> {
                    cur.append(ch)
                    escape = false
                }
                ch == '\\' && inQuotes -> {
                    cur.append(ch)
                    escape = true
                }
                ch == '"' -> {
                    inQuotes = !inQuotes
                    cur.append(ch)
                }
                ch == delimiter && !inQuotes -> {
                    out.add(cur.toString())
                    cur.setLength(0)
                }
                else -> cur.append(ch)
            }
        }
        out.add(cur.toString())
        return out
    }

    private fun hexDigit(c: Int): Int = when (c) {
        in '0'.code..'9'.code -> c - '0'.code
        in 'a'.code..'f'.code -> c - 'a'.code + 10
        in 'A'.code..'F'.code -> c - 'A'.code + 10
        else -> -1
    }

    private fun urlDecodeSafe(s: String): String = try {
        URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        s
    }
}

/**
 * Builds valid CRLF-terminated RFC 5322 / MIME messages for SMTP `DATA` and IMAP `APPEND`.
 */
object Rfc5322MessageBuilder {

    data class OutgoingAttachment(
        val fileName: String,
        val mimeType: String,
        val bytes: ByteArray,
    )

    fun build(
        from: MailAddress,
        to: List<MailAddress>,
        cc: List<MailAddress> = emptyList(),
        subject: String,
        bodyText: String,
        inReplyTo: String? = null,
        references: String? = null,
        attachments: List<OutgoingAttachment> = emptyList(),
        sentAtMillis: Long = System.currentTimeMillis(),
        messageId: String? = null,
    ): ByteArray {
        val domain = stripHeaderCrLf(from.address.substringAfter('@', "vibeos.local"))
            .trim()
            .ifBlank { "vibeos.local" }
        val msgId = stripHeaderCrLf(messageId ?: "<${UUID.randomUUID()}@$domain>").trim()
        val rfcDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(
            Instant.ofEpochMilli(sentAtMillis).atZone(ZoneOffset.UTC),
        )

        val sb = StringBuilder()
        sb.append("From: ").append(encodeAddressHeader(from)).append("\r\n")
        if (to.isNotEmpty()) {
            sb.append("To: ").append(to.joinToString(", ") { encodeAddressHeader(it) }).append("\r\n")
        }
        if (cc.isNotEmpty()) {
            sb.append("Cc: ").append(cc.joinToString(", ") { encodeAddressHeader(it) }).append("\r\n")
        }
        sb.append("Subject: ").append(encodeHeaderValueIfNeeded(stripHeaderCrLf(subject))).append("\r\n")
        sb.append("Date: ").append(rfcDate).append("\r\n")
        sb.append("Message-ID: ").append(msgId).append("\r\n")
        if (!inReplyTo.isNullOrBlank()) {
            sb.append("In-Reply-To: ").append(stripHeaderCrLf(inReplyTo).trim()).append("\r\n")
        }
        if (!references.isNullOrBlank()) {
            sb.append("References: ").append(stripHeaderCrLf(references).trim()).append("\r\n")
        }
        sb.append("MIME-Version: 1.0\r\n")

        val normalizedBody = bodyText.replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\r\n")
        val encodedTextBody = Base64.getMimeEncoder(76, "\r\n".toByteArray(StandardCharsets.US_ASCII))
            .encodeToString(normalizedBody.toByteArray(StandardCharsets.UTF_8))

        if (attachments.isEmpty()) {
            sb.append("Content-Type: text/plain; charset=UTF-8\r\n")
            sb.append("Content-Transfer-Encoding: base64\r\n")
            sb.append("\r\n")
            sb.append(encodedTextBody).append("\r\n")
        } else {
            val boundary = "----=_VibeMail_${UUID.randomUUID().toString().replace("-", "")}"
            sb.append("Content-Type: multipart/mixed; boundary=\"").append(boundary).append("\"\r\n")
            sb.append("\r\n")

            sb.append("--").append(boundary).append("\r\n")
            sb.append("Content-Type: text/plain; charset=UTF-8\r\n")
            sb.append("Content-Transfer-Encoding: base64\r\n")
            sb.append("\r\n")
            sb.append(encodedTextBody).append("\r\n")

            val b64 = Base64.getMimeEncoder(76, "\r\n".toByteArray(StandardCharsets.US_ASCII))
            for (att in attachments) {
                val safeName = Rfc5322MimeParser.sanitizeFileName(att.fileName)
                val encodedName = encodeHeaderValueIfNeeded(safeName).replace("\"", "")
                sb.append("--").append(boundary).append("\r\n")
                val safeMime = stripHeaderCrLf(att.mimeType).trim().ifBlank { "application/octet-stream" }
                sb.append("Content-Type: ").append(safeMime)
                    .append("; name=\"").append(encodedName).append("\"\r\n")
                sb.append("Content-Disposition: attachment; filename=\"").append(encodedName).append("\"\r\n")
                sb.append("Content-Transfer-Encoding: base64\r\n")
                sb.append("\r\n")
                sb.append(b64.encodeToString(att.bytes)).append("\r\n")
            }

            sb.append("--").append(boundary).append("--\r\n")
        }

        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    /**
     * Applies RFC 5321 §4.5.2 dot-stuffing for SMTP `DATA` transmission.
     */
    fun dotStuffForSmtp(rawRfc5322: ByteArray): ByteArray {
        val text = String(rawRfc5322, StandardCharsets.ISO_8859_1)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val out = StringBuilder(text.length + 32)
        val lines = text.split('\n')
        for (i in lines.indices) {
            val line = lines[i]
            if (i == lines.lastIndex && line.isEmpty()) break
            if (line.startsWith(".")) {
                out.append('.')
            }
            out.append(line).append("\r\n")
        }
        return out.toString().toByteArray(StandardCharsets.ISO_8859_1)
    }

    private fun stripHeaderCrLf(value: String): String =
        value.replace("\r", "").replace("\n", "")

    private fun encodeAddressHeader(addr: MailAddress): String {
        val cleanAddr = stripHeaderCrLf(addr.address).trim().replace("<", "").replace(">", "")
        val cleanName = addr.name?.let { stripHeaderCrLf(it).trim() }?.takeIf { it.isNotEmpty() }
            ?: return cleanAddr
        val encodedName = if (isPureAscii(cleanName)) {
            "\"${cleanName.replace("\\", "\\\\").replace("\"", "\\\"")}\""
        } else {
            encodeHeaderValueIfNeeded(cleanName)
        }
        return "$encodedName <$cleanAddr>"
    }

    private fun encodeHeaderValueIfNeeded(value: String): String {
        if (isPureAscii(value)) return value
        val b64 = Base64.getEncoder().encodeToString(value.toByteArray(StandardCharsets.UTF_8))
        return "=?UTF-8?B?$b64?="
    }

    private fun isPureAscii(s: String): Boolean = s.all { it.code in 0x20..0x7E }
}
