/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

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
    private const val CT_MULTIPART_RELATED = 0x33
    private const val CT_TEXT_PLAIN = 0x03
    private const val CT_IMAGE_GIF = 0x1D
    private const val CT_IMAGE_JPEG = 0x1E
    private const val CT_IMAGE_TIFF = 0x1F
    private const val CT_IMAGE_PNG = 0x20

    private val WELL_KNOWN_CONTENT_TYPES = mapOf(
        0x00 to "*/*",
        0x01 to "text/*",
        0x02 to "text/html",
        0x03 to "text/plain",
        0x07 to "text/x-vcard",
        0x1C to "image/*",
        0x1D to "image/gif",
        0x1E to "image/jpeg",
        0x1F to "image/tiff",
        0x20 to "image/png",
        0x23 to "application/vnd.wap.multipart.mixed",
        0x33 to "application/vnd.wap.multipart.related",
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
    fun parseNotificationInd(pdu: ByteArray): NotificationInd? {
        val reader = PduReader(pdu)
        var messageType = -1
        var transactionId = ""
        var contentLocation = ""
        var from: String? = null
        var messageSize = 0L

        while (reader.hasRemaining()) {
            val header = reader.readUnsignedByte()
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
        }
        if (messageType != TYPE_NOTIFICATION_IND || contentLocation.isBlank()) {
            return null
        }
        return NotificationInd(
            transactionId = transactionId,
            contentLocation = contentLocation.trim(),
            from = from?.let(::stripPlmnType),
            messageSize = messageSize,
        )
    }

    /** Decodes a downloaded `M-Retrieve.conf` MMS PDU including its multipart MIME parts. */
    fun parseRetrieveConf(pdu: ByteArray, fallbackNowMillis: Long = System.currentTimeMillis()): RetrievedMms? {
        val reader = PduReader(pdu)
        var messageType = -1
        var from: String? = null
        val recipients = mutableListOf<String>()
        var subject: String? = null
        var dateMillis = fallbackNowMillis
        var contentType: String? = null

        while (reader.hasRemaining()) {
            val header = reader.readUnsignedByte()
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
        }
        if (messageType != TYPE_RETRIEVE_CONF) return null

        val parts = if (contentType != null && contentType.contains("multipart", ignoreCase = true)) {
            parseMultipartBody(reader)
        } else if (contentType != null && reader.hasRemaining()) {
            listOf(MmsPartData(contentType, null, reader.readRemaining()))
        } else {
            emptyList()
        }

        return RetrievedMms(
            from = from?.let(::stripPlmnType),
            recipients = recipients,
            subject = subject,
            dateMillis = dateMillis,
            parts = parts,
        )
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

    private fun parseFromHeader(reader: PduReader): String? {
        val len = reader.readValueLength()
        val endPos = (reader.position + len).coerceAtMost(reader.size)
        if (len <= 0 || !reader.hasRemaining()) return null
        val token = reader.readUnsignedByte()
        val result = if (token == 0x80 && reader.position < endPos) {
            // Address-present-token followed by Encoded-string-value
            reader.readEncodedString()
        } else {
            null
        }
        reader.position = endPos
        return result
    }

    private fun parseMultipartBody(reader: PduReader): List<MmsPartData> {
        if (!reader.hasRemaining()) return emptyList()
        val partCount = reader.readUintVar()
        if (partCount <= 0 || partCount > 128) return emptyList()
        val result = ArrayList<MmsPartData>(partCount)
        for (i in 0 until partCount) {
            if (!reader.hasRemaining()) break
            val headersLen = reader.readUintVar()
            val dataLen = reader.readUintVar()
            if (headersLen < 0 || dataLen < 0 || reader.position + headersLen + dataLen > reader.size) {
                break
            }
            val headerEnd = reader.position + headersLen
            val (ct, fileName) = parsePartHeaders(reader, headerEnd)
            reader.position = headerEnd
            val payload = reader.readBytes(dataLen)
            // Skip SMIL layout descriptions; keep human text and binary attachments.
            if (!ct.equals("application/smil", ignoreCase = true)) {
                result += MmsPartData(ct, fileName, payload)
            }
        }
        return result
    }

    private fun parsePartHeaders(reader: PduReader, endPos: Int): Pair<String, String?> {
        var fileName: String? = null
        val first = reader.peekUnsignedByte()
        val contentType: String = when {
            first in 0x00..0x1F -> {
                val len = reader.readValueLength()
                val ctEnd = (reader.position + len).coerceAtMost(endPos)
                val ct = readContentTypeMedia(reader)
                // Scan parameters inside Content-Type (name=0x85 or 0x97)
                while (reader.position < ctEnd) {
                    val param = reader.readUnsignedByte()
                    when (param) {
                        0x85, 0x97 -> fileName = reader.readTextString()
                        0x81 -> {
                            // Charset parameter (short-integer or uintvar)
                            val b = reader.peekUnsignedByte()
                            if (b >= 0x80) reader.readUnsignedByte() else reader.readUintVar()
                        }
                        else -> {
                            if (param < 0x80) {
                                reader.position = ctEnd
                            } else {
                                reader.skipShortOrTextValue()
                            }
                        }
                    }
                }
                reader.position = ctEnd
                ct
            }
            else -> readContentTypeMedia(reader)
        }
        // Scan remaining part headers (Content-Location 0x8E)
        while (reader.position < endPos) {
            val h = reader.readUnsignedByte()
            if (h == 0x8E) {
                val loc = reader.readTextString()
                if (fileName.isNullOrBlank() && loc.isNotBlank()) fileName = loc
            } else {
                reader.position = endPos
            }
        }
        return contentType to fileName
    }

    private fun readContentTypeMedia(reader: PduReader): String {
        val b = reader.peekUnsignedByte()
        return if (b >= 0x80) {
            reader.readUnsignedByte()
            WELL_KNOWN_CONTENT_TYPES[b and 0x7F] ?: "application/octet-stream"
        } else {
            reader.readTextString().ifBlank { "application/octet-stream" }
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

        fun peekUnsignedByte(): Int = if (position < data.size) data[position].toInt() and 0xFF else -1

        fun readUnsignedByte(): Int {
            if (position >= data.size) return -1
            return data[position++].toInt() and 0xFF
        }

        fun readBytes(count: Int): ByteArray {
            val actual = count.coerceAtMost(data.size - position).coerceAtLeast(0)
            val slice = data.copyOfRange(position, position + actual)
            position += actual
            return slice
        }

        fun readRemaining(): ByteArray = readBytes(data.size - position)

        fun readUintVar(): Int {
            var value = 0
            var count = 0
            while (position < data.size && count < 5) {
                val b = readUnsignedByte()
                value = (value shl 7) or (b and 0x7F)
                count++
                if ((b and 0x80) == 0) break
            }
            return value
        }

        fun readValueLength(): Int {
            val first = readUnsignedByte()
            return when {
                first < 0 -> 0
                first < 31 -> first
                first == 31 -> readUintVar()
                else -> 0
            }
        }

        fun skipValueLength() {
            val len = readValueLength()
            position = (position + len).coerceAtMost(data.size)
        }

        fun readLongInteger(): Long {
            val len = readUnsignedByte()
            if (len <= 0 || len > 8) return 0L
            var value = 0L
            for (i in 0 until len) {
                if (!hasRemaining()) break
                value = (value shl 8) or readUnsignedByte().toLong()
            }
            return value
        }

        fun readTextString(): String {
            if (!hasRemaining()) return ""
            if (peekUnsignedByte() == 0x7F) readUnsignedByte() // Quote escape
            val start = position
            while (position < data.size && data[position].toInt() != 0) {
                position++
            }
            val text = String(data, start, position - start, StandardCharsets.UTF_8)
            if (position < data.size && data[position].toInt() == 0) position++
            return text
        }

        fun readEncodedString(): String {
            if (!hasRemaining()) return ""
            val first = peekUnsignedByte()
            return if (first in 0x00..0x1F) {
                val len = readValueLength()
                val endPos = (position + len).coerceAtMost(data.size)
                if (position < endPos) {
                    val charsetByte = peekUnsignedByte()
                    if (charsetByte >= 0x80) readUnsignedByte() else readUintVar()
                }
                val text = readTextString()
                position = endPos
                text
            } else {
                readTextString()
            }
        }

        fun readContentType(): String {
            if (!hasRemaining()) return "application/octet-stream"
            val first = peekUnsignedByte()
            return if (first in 0x00..0x1F) {
                val len = readValueLength()
                val endPos = (position + len).coerceAtMost(data.size)
                val ct = readContentTypeMedia(this)
                position = endPos
                ct
            } else {
                readContentTypeMedia(this)
            }
        }

        fun skipShortOrTextValue() {
            if (!hasRemaining()) return
            val b = peekUnsignedByte()
            if (b >= 0x80) {
                readUnsignedByte()
            } else if (b in 0x00..0x1F) {
                skipValueLength()
            } else {
                readTextString()
            }
        }

        fun skipUnknownHeaderValue() {
            skipShortOrTextValue()
        }
    }
}
