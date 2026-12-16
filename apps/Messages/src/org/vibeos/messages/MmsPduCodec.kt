/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Pure-JVM OMA MMS Encapsulation (WAP-209 / OMA-TS-MMS_ENC) PDU codec.
 *
 * Handles:
 *  - Decoding incoming `M-Notification.ind` (0x82) from `WAP_PUSH_DELIVER` to extract
 *    the carrier `X-Mms-Content-Location` URL, transaction ID, and sender (`From`).
 *  - Decoding downloaded `M-Retrieve.conf` (0x84) into sender, subject, timestamp,
 *    and multipart MIME parts (plain text + image/video/audio/file attachments).
 *  - Encoding outgoing `M-Send.req` (0x80) PDUs for `SmsManager.sendMultimediaMessage()`
 *    with UTF-8 text and binary attachments (multipart/mixed).
 */
object MmsPduCodec {

    // Message type values (short-integer encoded with 0x80 high bit)
    const val TYPE_SEND_REQ = 0x80
    const val TYPE_SEND_CONF = 0x81
    const val TYPE_NOTIFICATION_IND = 0x82
    const val TYPE_NOTIFYRESP_IND = 0x83
    const val TYPE_RETRIEVE_CONF = 0x84

    // Header field tokens (short-integer = field | 0x80)
    private const val HDR_BCC = 0x81
    private const val HDR_CC = 0x82
    private const val HDR_CONTENT_LOCATION = 0x83
    private const val HDR_CONTENT_TYPE = 0x84
    private const val HDR_DATE = 0x85
    private const val HDR_DELIVERY_REPORT = 0x86
    private const val HDR_EXPIRY = 0x88
    private const val HDR_FROM = 0x89
    private const val HDR_MESSAGE_CLASS = 0x8A
    private const val HDR_MESSAGE_ID = 0x8B
    private const val HDR_MESSAGE_TYPE = 0x8C
    private const val HDR_MMS_VERSION = 0x8D
    private const val HDR_MESSAGE_SIZE = 0x8E
    private const val HDR_PRIORITY = 0x8F
    private const val HDR_READ_REPORT = 0x90
    private const val HDR_RESPONSE_STATUS = 0x92
    private const val HDR_STATUS = 0x95
    private const val HDR_SUBJECT = 0x96
    private const val HDR_TO = 0x97
    private const val HDR_TRANSACTION_ID = 0x98

    // Well-known WAP content types (short-integer value & 0x7F)
    private const val CT_MULTIPART_MIXED = 0x23
    private const val CT_MULTIPART_ALTERNATIVE = 0x26
    private const val CT_MULTIPART_RELATED = 0x33
    private const val CT_TEXT_PLAIN = 0x03
    private const val CT_IMAGE_GIF = 0x1D
    private const val CT_IMAGE_JPEG = 0x1E
    private const val CT_IMAGE_TIFF = 0x1F
    private const val CT_IMAGE_PNG = 0x20

    // Part header tokens (WAP-230 / AOSP PduPart)
    private const val PART_HDR_CONTENT_LOCATION = 0x8E
    private const val PART_HDR_DEP_CONTENT_DISPOSITION = 0xAE
    private const val PART_HDR_CONTENT_ID = 0xC0
    private const val PART_HDR_CONTENT_DISPOSITION = 0xC5

    private const val MAX_PART_COUNT = 128
    private const val MAX_MULTIPART_DEPTH = 4

    private class MalformedPduException : Exception()

    private data class PartHeaderInfo(
        val contentType: String,
        val fileName: String?,
        val transferEncoding: String?,
    )

    private val WELL_KNOWN_CONTENT_TYPES = mapOf(
        0x00 to "*/*",
        0x01 to "text/*",
        0x02 to "text/html",
        0x03 to "text/plain",
        0x06 to "text/x-vCalendar",
        0x07 to "text/x-vcard",
        0x0C to "multipart/mixed",
        0x0F to "multipart/alternative",
        0x1C to "image/*",
        0x1D to "image/gif",
        0x1E to "image/jpeg",
        0x1F to "image/tiff",
        0x20 to "image/png",
        0x21 to "image/vnd.wap.wbmp",
        0x22 to "application/vnd.wap.multipart.*",
        0x23 to "application/vnd.wap.multipart.mixed",
        0x26 to "application/vnd.wap.multipart.alternative",
        0x33 to "application/vnd.wap.multipart.related",
        0x4F to "audio/*",
        0x50 to "video/*",
    )

    data class NotificationInd(
        val transactionId: String,
        val contentLocation: String,
        val from: String?,
        val messageSize: Long,
    )

    data class MmsPartData(
        val contentType: String,
        val fileName: String?,
        val data: ByteArray,
    ) {
        fun textOrNull(): String? =
            if (contentType.startsWith("text/plain", ignoreCase = true)) {
                String(data, StandardCharsets.UTF_8)
            } else {
                null
            }
    }

    data class RetrievedMms(
        val from: String?,
        val recipients: List<String>,
        val subject: String?,
        val dateMillis: Long,
        val parts: List<MmsPartData>,
    )

    data class OutgoingPart(
        val contentType: String,
        val fileName: String,
        val data: ByteArray,
    )

    /** Decodes an `M-Notification.ind` WAP Push payload, or returns `null` if invalid/other type. */
    fun parseNotificationInd(pdu: ByteArray): NotificationInd? = try {
        val reader = PduReader(pdu)
        var messageType = -1
        var transactionId = ""
        var contentLocation = ""
        var from: String? = null
        var messageSize = 0L

        while (reader.hasRemaining()) {
            val prevPos = reader.position
            val header = reader.readUnsignedByte()
            if (header in 0x20..0x7F) {
                // Custom ASCII text header: Token-text name + value (AOSP PduParser parity)
                reader.unreadByte()
                reader.readTextString()
                if (reader.hasRemaining()) {
                    reader.skipShortOrTextValue()
                }
                if (reader.position <= prevPos) throw MalformedPduException()
                continue
            }
            if (header < 0x80) break
            when (header) {
                HDR_MESSAGE_TYPE -> messageType = reader.readUnsignedByte()
                HDR_TRANSACTION_ID -> transactionId = reader.readTextString()
                HDR_CONTENT_LOCATION -> contentLocation = reader.readTextString()
                HDR_FROM -> from = parseFromHeader(reader)
                HDR_MESSAGE_SIZE -> messageSize = reader.readLongInteger()
                HDR_MMS_VERSION, HDR_MESSAGE_CLASS, HDR_PRIORITY, HDR_DELIVERY_REPORT,
                HDR_READ_REPORT, HDR_STATUS, HDR_RESPONSE_STATUS -> reader.skipShortOrTextValue()
                HDR_DATE -> reader.readLongInteger()
                HDR_EXPIRY -> reader.skipValueLength()
                HDR_SUBJECT, HDR_TO, HDR_CC, HDR_BCC -> reader.readEncodedString()
                HDR_MESSAGE_ID -> reader.readTextString()
                HDR_CONTENT_TYPE -> {
                    reader.readContentType()
                    break
                }
                else -> reader.skipUnknownHeaderValue()
            }
            if (reader.position <= prevPos) throw MalformedPduException()
        }
        if (messageType != TYPE_NOTIFICATION_IND || contentLocation.isBlank()) {
            null
        } else {
            NotificationInd(
                transactionId = transactionId,
                contentLocation = contentLocation.trim(),
                from = from?.let(::stripPlmnType),
                messageSize = messageSize,
            )
        }
    } catch (_: MalformedPduException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    /** Decodes a downloaded `M-Retrieve.conf` MMS PDU including its multipart MIME parts. */
    fun parseRetrieveConf(pdu: ByteArray, fallbackNowMillis: Long = System.currentTimeMillis()): RetrievedMms? = try {
        val reader = PduReader(pdu)
        var messageType = -1
        var from: String? = null
        val recipients = mutableListOf<String>()
        var subject: String? = null
        var dateMillis = fallbackNowMillis
        var contentType: String? = null

        while (reader.hasRemaining()) {
            val prevPos = reader.position
            val header = reader.readUnsignedByte()
            if (header in 0x20..0x7F) {
                // Custom ASCII text header: Token-text name + value (AOSP PduParser parity)
                reader.unreadByte()
                reader.readTextString()
                if (reader.hasRemaining()) {
                    reader.skipShortOrTextValue()
                }
                if (reader.position <= prevPos) throw MalformedPduException()
                continue
            }
            if (header < 0x80) break
            when (header) {
                HDR_MESSAGE_TYPE -> messageType = reader.readUnsignedByte()
                HDR_TRANSACTION_ID, HDR_MESSAGE_ID, HDR_CONTENT_LOCATION -> reader.readTextString()
                HDR_MMS_VERSION, HDR_MESSAGE_CLASS, HDR_PRIORITY, HDR_DELIVERY_REPORT,
                HDR_READ_REPORT, HDR_STATUS, HDR_RESPONSE_STATUS -> reader.skipShortOrTextValue()
                HDR_DATE -> {
                    val secs = reader.readLongInteger()
                    if (secs > 0L) dateMillis = secs * 1000L
                }
                HDR_FROM -> from = parseFromHeader(reader)
                HDR_TO, HDR_CC -> {
                    val addr = stripPlmnType(reader.readEncodedString())
                    if (addr.isNotEmpty()) recipients.add(addr)
                }
                HDR_SUBJECT -> subject = reader.readEncodedString().takeIf { it.isNotBlank() }
                HDR_EXPIRY -> reader.skipValueLength()
                HDR_CONTENT_TYPE -> {
                    contentType = reader.readContentType()
                    break
                }
                else -> reader.skipUnknownHeaderValue()
            }
            if (reader.position <= prevPos) throw MalformedPduException()
        }
        if (messageType != TYPE_RETRIEVE_CONF) {
            null
        } else {
            val parts = when {
                contentType != null && isMultipartAlternative(contentType) ->
                    parseMultipartBody(reader, depth = 0).take(1)
                contentType != null && contentType.contains("multipart", ignoreCase = true) ->
                    parseMultipartBody(reader, depth = 0)
                contentType != null && reader.hasRemaining() ->
                    listOf(MmsPartData(contentType, null, reader.readRemaining()))
                else -> emptyList()
            }

            RetrievedMms(
                from = from?.let(::stripPlmnType),
                recipients = recipients,
                subject = subject,
                dateMillis = dateMillis,
                parts = parts,
            )
        }
    } catch (_: MalformedPduException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    /** Encodes an outgoing `M-Send.req` PDU ready for `SmsManager.sendMultimediaMessage()`. */
    fun encodeSendReq(
        transactionId: String,
        recipients: List<String>,
        text: String?,
        attachments: List<OutgoingPart>,
        nowMillis: Long = System.currentTimeMillis(),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        // X-Mms-Message-Type: m-send-req (0x80)
        out.write(HDR_MESSAGE_TYPE)
        out.write(TYPE_SEND_REQ)

        // X-Mms-Transaction-ID
        out.write(HDR_TRANSACTION_ID)
        writeTextString(out, transactionId)

        // X-Mms-MMS-Version: 1.2 (0x92 = 0x80 | 0x12)
        out.write(HDR_MMS_VERSION)
        out.write(0x92)

        // Date (seconds since epoch)
        out.write(HDR_DATE)
        writeLongInteger(out, (nowMillis / 1000L).coerceAtLeast(1L))

        // From: Insert-address-token (length 1, value 0x81)
        out.write(HDR_FROM)
        out.write(0x01)
        out.write(0x81)

        // To headers
        for (recipient in recipients) {
            val clean = recipient.trim()
            if (clean.isEmpty()) continue
            out.write(HDR_TO)
            val encoded = if (clean.contains("@")) clean else "$clean/TYPE=PLMN"
            writeTextString(out, encoded)
        }

        // Content-Type: application/vnd.wap.multipart.mixed (must be the final header before body)
        out.write(HDR_CONTENT_TYPE)
        out.write(0x80 or CT_MULTIPART_MIXED)

        // Build multipart entries
        val allParts = mutableListOf<OutgoingPart>()
        if (!text.isNullOrBlank()) {
            allParts += OutgoingPart(
                contentType = "text/plain",
                fileName = "message.txt",
                data = text.toByteArray(StandardCharsets.UTF_8),
            )
        }
        allParts.addAll(attachments)

        writeUintVar(out, allParts.size)
        for (part in allParts) {
            val partHeaders = ByteArrayOutputStream()
            writePartContentType(partHeaders, part.contentType, part.fileName)
            val headerBytes = partHeaders.toByteArray()
            writeUintVar(out, headerBytes.size)
            writeUintVar(out, part.data.size)
            out.write(headerBytes)
            out.write(part.data)
        }
        return out.toByteArray()
    }

    /** Strips MMS `/TYPE=PLMN` or `/TYPE=IPv4` suffixes from a parsed address string. */
    fun stripPlmnType(address: String): String {
        val idx = address.indexOf("/TYPE=", ignoreCase = true)
        return (if (idx >= 0) address.substring(0, idx) else address).trim()
    }

    private fun isMultipartAlternative(contentType: String): Boolean =
        contentType.equals("application/vnd.wap.multipart.alternative", ignoreCase = true) ||
            contentType.equals("multipart/alternative", ignoreCase = true)

    private fun parseFromHeader(reader: PduReader): String? {
        val len = reader.readValueLength()
        val endPos = reader.requireEndPos(len)
        if (len == 0) return null
        val token = reader.readUnsignedByte()
        val result = if (token == 0x80 && reader.position < endPos) {
            // Address-present-token followed by Encoded-string-value
            reader.readEncodedString(endPos)
        } else {
            null
        }
        reader.position = endPos
        return result
    }

    private fun parseMultipartBody(reader: PduReader, depth: Int): List<MmsPartData> {
        if (depth > MAX_MULTIPART_DEPTH) throw MalformedPduException()
        if (!reader.hasRemaining()) return emptyList()
        val partCount = reader.readUintVar()
        if (partCount < 0 || partCount > MAX_PART_COUNT) throw MalformedPduException()
        if (partCount == 0) return emptyList()
        val result = ArrayList<MmsPartData>(partCount)
        for (i in 0 until partCount) {
            if (!reader.hasRemaining()) throw MalformedPduException()
            val headersLen = reader.readUintVar()
            val dataLen = reader.readUintVar()
            if (headersLen < 0 || dataLen < 0) throw MalformedPduException()
            val totalEnd = reader.position.toLong() + headersLen.toLong() + dataLen.toLong()
            if (totalEnd < reader.position.toLong() || totalEnd > reader.size.toLong()) {
                throw MalformedPduException()
            }
            val headerEnd = (reader.position.toLong() + headersLen.toLong()).toInt()
            val headerInfo = parsePartHeaders(reader, headerEnd)
            reader.position = headerEnd
            val rawPayload = reader.readBytes(dataLen)
            if (isMultipartAlternative(headerInfo.contentType)) {
                val nested = parseMultipartBody(PduReader(rawPayload), depth + 1)
                nested.firstOrNull()?.let { result += it }
            } else if (!headerInfo.contentType.equals("application/smil", ignoreCase = true)) {
                val payload = decodeTransferEncoding(rawPayload, headerInfo.transferEncoding)
                result += MmsPartData(headerInfo.contentType, headerInfo.fileName, payload)
            }
        }
        return result
    }

    private fun parsePartHeaders(reader: PduReader, endPos: Int): PartHeaderInfo {
        if (reader.position >= endPos) {
            return PartHeaderInfo("application/octet-stream", null, null)
        }
        var fileName: String? = null
        var transferEncoding: String? = null
        val first = reader.peekUnsignedByte(endPos)
        val contentType: String = when {
            first in 0x00..0x1F -> {
                val len = reader.readValueLength(endPos)
                val ctEnd = reader.requireEndPos(len, endPos)
                val ct = readContentTypeMedia(reader, ctEnd)
                // Scan parameters inside Content-Type (name=0x85/0x97, filename=0x86/0x98, charset=0x81)
                while (reader.position < ctEnd) {
                    val prevPos = reader.position
                    val param = reader.readUnsignedByte(ctEnd)
                    when (param) {
                        0x85, 0x97, 0x86, 0x98 -> fileName = reader.readTextString(ctEnd)
                        0x81 -> {
                            // Charset parameter (short-integer or uintvar)
                            val b = reader.peekUnsignedByte(ctEnd)
                            if (b >= 0x80) {
                                reader.readUnsignedByte(ctEnd)
                            } else {
                                val cs = reader.readUintVar(ctEnd)
                                if (cs < 0) throw MalformedPduException()
                            }
                        }
                        else -> {
                            if (param < 0x80) {
                                reader.position = ctEnd
                            } else {
                                reader.skipShortOrTextValue(ctEnd)
                            }
                        }
                    }
                    if (reader.position <= prevPos) reader.position = ctEnd
                }
                reader.position = ctEnd
                ct
            }
            else -> readContentTypeMedia(reader, endPos)
        }
        // Scan remaining part headers (Content-Location 0x8E, Content-ID 0xC0,
        // Content-Disposition 0xAE/0xC5, and text headers such as Content-Transfer-Encoding).
        while (reader.position < endPos) {
            val prevPos = reader.position
            val h = reader.readUnsignedByte(endPos)
            when {
                h == PART_HDR_CONTENT_LOCATION -> {
                    val loc = reader.readTextString(endPos)
                    if (fileName.isNullOrBlank() && loc.isNotBlank()) fileName = loc
                }
                h == PART_HDR_CONTENT_ID -> {
                    reader.readQuotedString(endPos)
                }
                h == PART_HDR_DEP_CONTENT_DISPOSITION || h == PART_HDR_CONTENT_DISPOSITION -> {
                    val dispLen = reader.readValueLength(endPos)
                    val dispEnd = reader.requireEndPos(dispLen, endPos)
                    if (reader.position < dispEnd) {
                        val dispVal = reader.peekUnsignedByte(dispEnd)
                        if (dispVal in 0x80..0x82) {
                            reader.readUnsignedByte(dispEnd)
                        } else {
                            reader.readTextString(dispEnd)
                        }
                        while (reader.position < dispEnd) {
                            val paramPrev = reader.position
                            val p = reader.readUnsignedByte(dispEnd)
                            if (p == 0x86 || p == 0x98) {
                                val fn = reader.readTextString(dispEnd)
                                if (fileName.isNullOrBlank() && fn.isNotBlank()) fileName = fn
                            } else if (p >= 0x80) {
                                reader.skipShortOrTextValue(dispEnd)
                            } else {
                                reader.position = dispEnd
                            }
                            if (reader.position <= paramPrev) reader.position = dispEnd
                        }
                    }
                    reader.position = dispEnd
                }
                h in 0x20..0x7F -> {
                    reader.unreadByte()
                    val hdrName = reader.readTextString(endPos)
                    val hdrValue = if (reader.position < endPos) reader.readTextString(endPos) else ""
                    if (hdrName.equals("Content-Transfer-Encoding", ignoreCase = true) && hdrValue.isNotBlank()) {
                        transferEncoding = hdrValue.trim()
                    }
                }
                h >= 0x80 -> {
                    reader.skipShortOrTextValue(endPos)
                }
                else -> {
                    reader.position = endPos
                }
            }
            if (reader.position <= prevPos) reader.position = endPos
        }
        return PartHeaderInfo(contentType, fileName, transferEncoding)
    }

    private fun decodeTransferEncoding(data: ByteArray, encoding: String?): ByteArray {
        val enc = encoding?.trim()?.lowercase() ?: return data
        return when (enc) {
            "base64" -> decodeBase64(data)
            "quoted-printable" -> decodeQuotedPrintable(data)
            else -> data
        }
    }

    private fun decodeBase64(data: ByteArray): ByteArray {
        // Strip non-base64 whitespace/line breaks safely via MIME decoder.
        return try {
            Base64.getMimeDecoder().decode(data)
        } catch (_: IllegalArgumentException) {
            throw MalformedPduException()
        }
    }

    private fun decodeQuotedPrintable(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size)
        var i = 0
        while (i < data.size) {
            val b = data[i].toInt() and 0xFF
            if (b == '='.code) {
                if (i + 1 < data.size && data[i + 1].toInt() == '\r'.code &&
                    i + 2 < data.size && data[i + 2].toInt() == '\n'.code
                ) {
                    i += 3
                    continue
                }
                if (i + 1 < data.size && data[i + 1].toInt() == '\n'.code) {
                    i += 2
                    continue
                }
                if (i + 2 < data.size) {
                    val hi = hexDigit(data[i + 1].toInt() and 0xFF)
                    val lo = hexDigit(data[i + 2].toInt() and 0xFF)
                    if (hi >= 0 && lo >= 0) {
                        out.write((hi shl 4) or lo)
                        i += 3
                        continue
                    }
                }
                out.write(b)
                i++
            } else {
                out.write(b)
                i++
            }
        }
        return out.toByteArray()
    }

    private fun hexDigit(c: Int): Int = when (c) {
        in '0'.code..'9'.code -> c - '0'.code
        in 'A'.code..'F'.code -> c - 'A'.code + 10
        in 'a'.code..'f'.code -> c - 'a'.code + 10
        else -> -1
    }

    private fun readContentTypeMedia(reader: PduReader, limit: Int = reader.size): String {
        val b = reader.peekUnsignedByte(limit)
        if (b < 0) return "application/octet-stream"
        return if (b >= 0x80) {
            reader.readUnsignedByte(limit)
            WELL_KNOWN_CONTENT_TYPES[b and 0x7F] ?: "application/octet-stream"
        } else {
            reader.readTextString(limit).ifBlank { "application/octet-stream" }
        }
    }

    private fun writePartContentType(out: ByteArrayOutputStream, mimeType: String, fileName: String) {
        val body = ByteArrayOutputStream()
        when (mimeType.lowercase()) {
            "text/plain" -> {
                body.write(0x80 or CT_TEXT_PLAIN)
                // Charset parameter (0x81) = UTF-8 (MIBenum 106 -> short-int 0xEA)
                body.write(0x81)
                body.write(0xEA)
            }
            "image/jpeg", "image/jpg" -> body.write(0x80 or CT_IMAGE_JPEG)
            "image/png" -> body.write(0x80 or CT_IMAGE_PNG)
            "image/gif" -> body.write(0x80 or CT_IMAGE_GIF)
            "image/tiff" -> body.write(0x80 or CT_IMAGE_TIFF)
            else -> writeTextString(body, mimeType)
        }
        if (fileName.isNotBlank()) {
            // Parameter 'name' (0x85)
            body.write(0x85)
            writeTextString(body, fileName)
        }
        val bytes = body.toByteArray()
        writeValueLength(out, bytes.size)
        out.write(bytes)
        // Part Content-Location header (0x8E)
        if (fileName.isNotBlank()) {
            out.write(0x8E)
            writeTextString(out, fileName)
        }
    }

    private fun writeTextString(out: ByteArrayOutputStream, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        if (bytes.isNotEmpty() && (bytes[0].toInt() and 0xFF) >= 0x80) {
            out.write(0x7F) // Quote prefix if first byte has high bit set
        }
        out.write(bytes)
        out.write(0x00)
    }

    private fun writeLongInteger(out: ByteArrayOutputStream, value: Long) {
        var v = value
        val buf = ByteArray(8)
        var count = 0
        do {
            buf[count++] = (v and 0xFFL).toByte()
            v = v ushr 8
        } while (v != 0L && count < 8)
        out.write(count)
        for (i in count - 1 downTo 0) {
            out.write(buf[i].toInt() and 0xFF)
        }
    }

    private fun writeValueLength(out: ByteArrayOutputStream, length: Int) {
        if (length < 31) {
            out.write(length)
        } else {
            out.write(31)
            writeUintVar(out, length)
        }
    }

    private fun writeUintVar(out: ByteArrayOutputStream, value: Int) {
        var v = value
        val buf = IntArray(5)
        var n = 0
        buf[n++] = v and 0x7F
        v = v ushr 7
        while (v != 0) {
            buf[n++] = (v and 0x7F) or 0x80
            v = v ushr 7
        }
        for (i in n - 1 downTo 0) {
            out.write(buf[i])
        }
    }

    private class PduReader(private val data: ByteArray) {
        var position: Int = 0
        val size: Int get() = data.size

        fun hasRemaining(): Boolean = position < data.size

        fun unreadByte() {
            if (position > 0) position--
        }

        fun peekUnsignedByte(limit: Int = data.size): Int =
            if (position < limit) data[position].toInt() and 0xFF else -1

        fun readUnsignedByte(limit: Int = data.size): Int {
            if (position >= limit) return -1
            return data[position++].toInt() and 0xFF
        }

        fun requireEndPos(len: Int, limit: Int = data.size): Int {
            if (len < 0) throw MalformedPduException()
            val end = position.toLong() + len.toLong()
            if (end < position.toLong() || end > limit.toLong()) throw MalformedPduException()
            return end.toInt()
        }

        fun readBytes(count: Int): ByteArray {
            if (count < 0 || position.toLong() + count.toLong() > data.size.toLong()) {
                throw MalformedPduException()
            }
            val slice = data.copyOfRange(position, position + count)
            position += count
            return slice
        }

        fun readRemaining(): ByteArray = readBytes(data.size - position)

        fun readUintVar(limit: Int = data.size): Int {
            var value = 0L
            var count = 0
            while (count < 5) {
                if (position >= limit) return -1
                val b = readUnsignedByte(limit)
                value = (value shl 7) or (b and 0x7F).toLong()
                count++
                if ((b and 0x80) == 0) {
                    return if (value > Int.MAX_VALUE.toLong()) -1 else value.toInt()
                }
            }
            // More than 5 octets (continuation bit still set on 5th byte).
            return -1
        }

        fun readValueLength(limit: Int = data.size): Int {
            val first = readUnsignedByte(limit)
            return when {
                first < 0 -> -1
                first < 31 -> first
                first == 31 -> readUintVar(limit)
                else -> -1
            }
        }

        fun skipValueLength(limit: Int = data.size) {
            val len = readValueLength(limit)
            position = requireEndPos(len, limit)
        }

        fun readLongInteger(limit: Int = data.size): Long {
            val len = readUnsignedByte(limit)
            if (len <= 0 || len > 8 || position.toLong() + len.toLong() > limit.toLong()) {
                throw MalformedPduException()
            }
            var value = 0L
            for (i in 0 until len) {
                value = (value shl 8) or readUnsignedByte(limit).toLong()
            }
            return value
        }

        fun readTextString(limit: Int = data.size): String {
            if (position >= limit) return ""
            if (peekUnsignedByte(limit) == 0x7F) position++ // Quote escape
            val start = position
            while (position < limit && data[position].toInt() != 0) {
                position++
            }
            val text = String(data, start, position - start, StandardCharsets.UTF_8)
            if (position < limit && data[position].toInt() == 0) position++
            return text
        }

        fun readQuotedString(limit: Int = data.size): String {
            if (position >= limit) return ""
            if (peekUnsignedByte(limit) == 0x22) position++ // '"'
            return readTextString(limit)
        }

        fun readEncodedString(limit: Int = data.size): String {
            if (position >= limit) return ""
            val first = peekUnsignedByte(limit)
            return if (first in 0x00..0x1F) {
                val len = readValueLength(limit)
                val endPos = requireEndPos(len, limit)
                if (position < endPos) {
                    val charsetByte = peekUnsignedByte(endPos)
                    if (charsetByte >= 0x80) {
                        readUnsignedByte(endPos)
                    } else {
                        val cs = readUintVar(endPos)
                        if (cs < 0) throw MalformedPduException()
                    }
                }
                val text = readTextString(endPos)
                position = endPos
                text
            } else {
                readTextString(limit)
            }
        }

        fun readContentType(limit: Int = data.size): String {
            if (position >= limit) return "application/octet-stream"
            val first = peekUnsignedByte(limit)
            return if (first in 0x00..0x1F) {
                val len = readValueLength(limit)
                val endPos = requireEndPos(len, limit)
                val ct = readContentTypeMedia(this, endPos)
                position = endPos
                ct
            } else {
                readContentTypeMedia(this, limit)
            }
        }

        fun skipShortOrTextValue(limit: Int = data.size) {
            if (position >= limit) return
            val b = peekUnsignedByte(limit)
            if (b >= 0x80) {
                readUnsignedByte(limit)
            } else if (b in 0x00..0x1F) {
                skipValueLength(limit)
            } else {
                readTextString(limit)
            }
        }

        fun skipUnknownHeaderValue(limit: Int = data.size) {
            skipShortOrTextValue(limit)
        }
    }
}
