/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Base64
import java.util.Random

class MessagesLogicTest {

    private val zone = ZoneId.of("UTC")
    private fun millis(y: Int, m: Int, d: Int, hh: Int, mm: Int): Long =
        ZonedDateTime.of(y, m, d, hh, mm, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun classifiesAlphanumericAndShortcodesAsAutomated() {
        assertEquals(SenderKind.Machine, MessagesFormatting.classifySender("Bank"))
        assertEquals(SenderKind.Machine, MessagesFormatting.classifySender("Parcel service"))
        assertEquals(SenderKind.Machine, MessagesFormatting.classifySender("NHS-Info"))
        assertEquals(SenderKind.Machine, MessagesFormatting.classifySender("60777"))
        assertEquals(SenderKind.Machine, MessagesFormatting.classifySender("82228"))
        assertEquals(SenderKind.Machine, MessagesFormatting.classifySender("999"))

        assertEquals(SenderKind.Person, MessagesFormatting.classifySender("+44 7700 900142"))
        assertEquals(SenderKind.Person, MessagesFormatting.classifySender("07700900142"))
        assertEquals(SenderKind.Person, MessagesFormatting.classifySender("+1 (555) 234-5678"))
    }

    @Test
    fun extractsSixDigitOtpCodesWithoutMatchingLongNumbers() {
        assertEquals(
            "482913",
            MessagesFormatting.extractOtpCode(
                "Your sign-in code is 482 913. It expires in 10 minutes. Do not share it.",
            ),
        )
        assertEquals("910422", MessagesFormatting.extractOtpCode("Security code: 910422"))
        assertEquals("123456", MessagesFormatting.extractOtpCode("Use 123-456 to verify."))
        assertEquals("482 913", MessagesFormatting.formatOtpForDisplay("482913"))

        // Must NOT match 7+ digit phone or reference numbers.
        assertNull(MessagesFormatting.extractOtpCode("Call 07700900142 for help."))
        assertNull(MessagesFormatting.extractOtpCode("Order reference 1234567 dispatched."))
        assertNull(MessagesFormatting.extractOtpCode("No digits here."))
    }

    @Test
    fun groupsThreadsByDayAndFormatsPreviewsAndCounts() {
        val now = millis(2026, 12, 13, 20, 10)
        val tToday = MessageThread(
            threadId = 1,
            address = "+447700900142",
            displayName = "Anna Weber",
            senderKind = SenderKind.Person,
            messages = listOf(ChatMessage(1, 1, "+447700900142", "Running late.", millis(2026, 12, 13, 9, 12), false, false)),
            unread = true,
        )
        val tYesterday = MessageThread(
            threadId = 2,
            address = "+447700900318",
            displayName = "Jonas Berg",
            senderKind = SenderKind.Person,
            messages = listOf(ChatMessage(2, 2, "+447700900318", "Thanks.", millis(2026, 12, 12, 18, 40), false, true)),
            unread = false,
        )
        val tWeek = MessageThread(
            threadId = 3,
            address = "+447700900604",
            displayName = "Marta Ruiz",
            senderKind = SenderKind.Person,
            messages = listOf(ChatMessage(3, 3, "+447700900604", "Agreed.", millis(2026, 12, 9, 16, 47), true, true)),
            unread = false,
        )

        val sections = MessagesFormatting.groupThreadsByDay(listOf(tWeek, tToday, tYesterday), now, zone)
        assertEquals(listOf("Today", "Yesterday", "This week"), sections.map { it.title })
        assertEquals("09:12", MessagesFormatting.formatThreadStamp(tToday.lastTimestampMillis, now, zone))
        assertEquals("18:40", MessagesFormatting.formatThreadStamp(tYesterday.lastTimestampMillis, now, zone))
        assertEquals("9 Dec", MessagesFormatting.formatThreadStamp(tWeek.lastTimestampMillis, now, zone))
        assertEquals("You: Agreed.", MessagesFormatting.formatThreadPreview(tWeek.lastMessage))
        assertEquals("1 new", MessagesFormatting.formatUnreadFooterCount(listOf(tToday, tYesterday)))
        assertEquals("All read", MessagesFormatting.formatUnreadFooterCount(listOf(tYesterday)))
        assertNull(MessagesFormatting.formatUnreadFooterCount(emptyList()))
    }

    @Test
    fun formatsHonestDeliveryStatusWords() {
        val sentAt = millis(2026, 12, 13, 8, 53)
        val readAt = millis(2026, 12, 13, 8, 55)
        val readMsg = ChatMessage(1, 1, "+44", "Hi", sentAt, isMine = true, deliveryState = DeliveryState.Read, statusTimeMillis = readAt)
        val waitingMsg = ChatMessage(2, 1, "+44", "Hi", sentAt, isMine = true, deliveryState = DeliveryState.WaitingForConnection)
        val deliveredMsg = ChatMessage(3, 1, "+44", "Hi", sentAt, isMine = true, deliveryState = DeliveryState.Delivered)

        assertEquals("08:53 · Read 08:55", MessagesFormatting.formatMessageTimestampLine(readMsg, true, zone))
        assertEquals("08:53", MessagesFormatting.formatMessageTimestampLine(readMsg, false, zone))
        assertEquals("08:53 · Waiting for connection", MessagesFormatting.formatMessageTimestampLine(waitingMsg, false, zone))
        assertEquals("08:53 · Delivered", MessagesFormatting.formatMessageTimestampLine(deliveredMsg, true, zone))
    }

    @Test
    fun parsesSmsAndSmstoUrisAndDialableNumbers() {
        val parsed = MessagesFormatting.parseSmsUri("smsto:+447700900142?body=See%20you%20at%20nine")
        assertEquals(listOf("+447700900142"), parsed.recipients)
        assertEquals("See you at nine", parsed.body)

        val multi = MessagesFormatting.parseSmsUri("sms:07700900142;07700900318", "Hello")
        assertEquals(listOf("07700900142", "07700900318"), multi.recipients)
        assertEquals("Hello", multi.body)

        assertTrue(MessagesFormatting.isDialableNumber("+44 7700 900142"))
        assertFalse(MessagesFormatting.isDialableNumber("Anna Weber"))
        assertFalse(MessagesFormatting.isDialableNumber("12"))
        assertEquals("org.vibeos.messages|parcel service", MessagesFormatting.notificationSenderKey("  Parcel   Service "))
    }

    @Test
    fun encodesSendReqAndDecodesNotificationIndAndRetrieveConf() {
        // 1. Encode M-Send.req and verify header markers + payload inclusion
        val imageBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)
        val sendPdu = MmsPduCodec.encodeSendReq(
            transactionId = "tx-100",
            recipients = listOf("+447700900142"),
            text = "Here is the photo.",
            attachments = listOf(MmsPduCodec.OutgoingPart("image/jpeg", "photo.jpg", imageBytes)),
            nowMillis = millis(2026, 12, 13, 10, 0),
        )
        assertEquals(0x8C, sendPdu[0].toInt() and 0xFF) // X-Mms-Message-Type
        assertEquals(MmsPduCodec.TYPE_SEND_REQ, sendPdu[1].toInt() and 0xFF)
        assertTrue(String(sendPdu, StandardCharsets.ISO_8859_1).contains("+447700900142/TYPE=PLMN"))
        assertTrue(String(sendPdu, StandardCharsets.UTF_8).contains("Here is the photo."))

        // 2. Build & decode M-Notification.ind
        val notif = ByteArrayOutputStream().apply {
            write(0x8C); write(MmsPduCodec.TYPE_NOTIFICATION_IND)
            write(0x98); write("notif-42\u0000".toByteArray(StandardCharsets.US_ASCII))
            write(0x8D); write(0x92)
            // From: address-present-token (0x80) + "+447700900142/TYPE=PLMN\0"
            val fromBytes = "+447700900142/TYPE=PLMN\u0000".toByteArray(StandardCharsets.US_ASCII)
            write(0x89); write(fromBytes.size + 1); write(0x80); write(fromBytes)
            write(0x8E); write(2); write(0x10); write(0x00) // size = 4096
            write(0x83); write("http://mmsc.example/msg/42\u0000".toByteArray(StandardCharsets.US_ASCII))
        }.toByteArray()

        val parsedNotif = MmsPduCodec.parseNotificationInd(notif)
        assertNotNull(parsedNotif)
        assertEquals("notif-42", parsedNotif!!.transactionId)
        assertEquals("http://mmsc.example/msg/42", parsedNotif.contentLocation)
        assertEquals("+447700900142", parsedNotif.from)
        assertEquals(4096L, parsedNotif.messageSize)

        // 3. Build & decode M-Retrieve.conf with text + JPEG parts
        val textData = "Sunday photos".toByteArray(StandardCharsets.UTF_8)
        val retrieve = ByteArrayOutputStream().apply {
            write(0x8C); write(MmsPduCodec.TYPE_RETRIEVE_CONF)
            write(0x98); write("ret-7\u0000".toByteArray(StandardCharsets.US_ASCII))
            write(0x8D); write(0x92)
            val epochSecs = millis(2026, 12, 13, 9, 15) / 1000L
            write(0x85); write(4)
            write(((epochSecs shr 24) and 0xFF).toInt())
            write(((epochSecs shr 16) and 0xFF).toInt())
            write(((epochSecs shr 8) and 0xFF).toInt())
            write((epochSecs and 0xFF).toInt())
            val fromBytes = "+447700900771/TYPE=PLMN\u0000".toByteArray(StandardCharsets.US_ASCII)
            write(0x89); write(fromBytes.size + 1); write(0x80); write(fromBytes)
            write(0x84); write(0x80 or 0x23) // multipart/mixed
            write(2) // 2 parts
            // Part 1: text/plain
            write(1); write(textData.size); write(0x80 or 0x03); write(textData)
            // Part 2: image/jpeg with Content-Location
            val imgHdr = ByteArrayOutputStream().apply {
                write(0x80 or 0x1E) // image/jpeg
                write(0x8E); write("sunday.jpg\u0000".toByteArray(StandardCharsets.US_ASCII))
            }.toByteArray()
            write(imgHdr.size); write(imageBytes.size); write(imgHdr); write(imageBytes)
        }.toByteArray()

        val parsedRet = MmsPduCodec.parseRetrieveConf(retrieve)
        assertNotNull(parsedRet)
        assertEquals("+447700900771", parsedRet!!.from)
        assertEquals(millis(2026, 12, 13, 9, 15), parsedRet.dateMillis)
        assertEquals(2, parsedRet.parts.size)
        assertEquals("Sunday photos", parsedRet.parts[0].textOrNull())
        assertEquals("image/jpeg", parsedRet.parts[1].contentType)
        assertEquals("sunday.jpg", parsedRet.parts[1].fileName)
        assertArrayEquals(imageBytes, parsedRet.parts[1].data)
    }

    @Test
    fun mmsCodecHandlesCustomTextHeadersContentIdTransferEncodingAndAlternative() {
        // 1. M-Notification.ind with custom carrier ASCII text header before Content-Location
        val notifWithCustom = ByteArrayOutputStream().apply {
            write(0x8C); write(MmsPduCodec.TYPE_NOTIFICATION_IND)
            write(0x98); write("notif-custom\u0000".toByteArray(StandardCharsets.US_ASCII))
            write("X-Carrier-Trace\u0000abc-123\u0000".toByteArray(StandardCharsets.US_ASCII))
            write(0x8D); write(0x92)
            write(0x83); write("http://mmsc.carrier.example/m/99\u0000".toByteArray(StandardCharsets.US_ASCII))
        }.toByteArray()
        val parsedNotif = MmsPduCodec.parseNotificationInd(notifWithCustom)
        assertNotNull(parsedNotif)
        assertEquals("http://mmsc.carrier.example/m/99", parsedNotif!!.contentLocation)

        // 2. M-Retrieve.conf with custom text header, Content-ID before Content-Location,
        //    base64 part, quoted-printable part, and nested multipart/alternative.
        val rawPng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A)
        val b64Png = Base64.getEncoder().encode(rawPng)
        val qpText = "Caf=C3=A9 =\r\nmeeting".toByteArray(StandardCharsets.US_ASCII)

        // Build nested multipart.alternative body containing 2 alternatives (text/plain first, text/html second)
        val altText = "Plain choice".toByteArray(StandardCharsets.UTF_8)
        val altHtml = "<p>HTML choice</p>".toByteArray(StandardCharsets.UTF_8)
        val nestedAltBody = ByteArrayOutputStream().apply {
            write(2) // 2 alternative parts
            write(1); write(altText.size); write(0x80 or 0x03); write(altText)
            write(1); write(altHtml.size); write(0x80 or 0x02); write(altHtml)
        }.toByteArray()

        val retrieve = ByteArrayOutputStream().apply {
            write(0x8C); write(MmsPduCodec.TYPE_RETRIEVE_CONF)
            write(0x98); write("ret-carrier\u0000".toByteArray(StandardCharsets.US_ASCII))
            write("X-Carrier-Proxy\u0000gw4\u0000".toByteArray(StandardCharsets.US_ASCII))
            write(0x8D); write(0x92)
            write(0x84); write(0x80 or 0x23) // multipart/mixed
            write(3) // 3 parts

            // Part 1: image/png with Content-ID (0xC0) BEFORE Content-Location (0x8E) + Content-Transfer-Encoding: base64
            val p1Hdr = ByteArrayOutputStream().apply {
                write(0x80 or 0x20) // image/png
                write(0xC0); write("\"<cid-1>\u0000".toByteArray(StandardCharsets.US_ASCII))
                write(0x8E); write("logo.png\u0000".toByteArray(StandardCharsets.US_ASCII))
                write("Content-Transfer-Encoding\u0000base64\u0000".toByteArray(StandardCharsets.US_ASCII))
            }.toByteArray()
            write(p1Hdr.size); write(b64Png.size); write(p1Hdr); write(b64Png)

            // Part 2: text/plain with quoted-printable encoding
            val p2Hdr = ByteArrayOutputStream().apply {
                write(0x80 or 0x03) // text/plain
                write("Content-Transfer-Encoding\u0000quoted-printable\u0000".toByteArray(StandardCharsets.US_ASCII))
            }.toByteArray()
            write(p2Hdr.size); write(qpText.size); write(p2Hdr); write(qpText)

            // Part 3: nested application/vnd.wap.multipart.alternative (0x26)
            write(1); write(nestedAltBody.size); write(0x80 or 0x26); write(nestedAltBody)
        }.toByteArray()

        val parsed = MmsPduCodec.parseRetrieveConf(retrieve)
        assertNotNull(parsed)
        assertEquals(3, parsed!!.parts.size)
        assertEquals("image/png", parsed.parts[0].contentType)
        assertEquals("logo.png", parsed.parts[0].fileName)
        assertArrayEquals(rawPng, parsed.parts[0].data)
        assertEquals("Café meeting", parsed.parts[1].textOrNull())
        assertEquals("Plain choice", parsed.parts[2].textOrNull())
    }

    @Test
    fun mmsCodecRejectsHostileOverflowNegativeUintvarAndLoopsCleanly() {
        // 1. Negative 5-byte uintvar (0x8F 0xFF 0xFF 0xFF 0x7D -> -3 in signed 32-bit) in From length-quote
        val negativeFromLoop = byteArrayOf(
            0x8C.toByte(), MmsPduCodec.TYPE_NOTIFICATION_IND.toByte(),
            0x89.toByte(), 0x1F, // From + Value-length quote
            0x8F.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7D,
            0x83.toByte(), 'h'.code.toByte(), 0x00,
        )
        assertNull(MmsPduCodec.parseNotificationInd(negativeFromLoop))

        // 2. Negative 5-byte uintvar in Expiry skipValueLength
        val negativeExpiryLoop = byteArrayOf(
            0x8C.toByte(), MmsPduCodec.TYPE_RETRIEVE_CONF.toByte(),
            0x88.toByte(), 0x1F,
            0x8F.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7D,
        )
        assertNull(MmsPduCodec.parseRetrieveConf(negativeExpiryLoop))

        // 3. Signed 32-bit int overflow in parseMultipartBody: headersLen = 0x7FFFFFF5, dataLen = 0
        val overflowMultipart = ByteArrayOutputStream().apply {
            write(0x8C); write(MmsPduCodec.TYPE_RETRIEVE_CONF)
            write(0x84); write(0x80 or 0x23) // multipart/mixed
            write(1) // 1 part
            // uintvar for 0x7FFFFFF5 = 0x87 0xFF 0xFF 0xFF 0x75
            write(0x87); write(0xFF); write(0xFF); write(0xFF); write(0x75)
            write(0) // dataLen = 0
            write(0x83)
        }.toByteArray()
        assertNull(MmsPduCodec.parseRetrieveConf(overflowMultipart))

        // 4. Truncated uintvar at EOF & 5-byte runaway continuation uintvar
        val truncatedUintvar = byteArrayOf(
            0x8C.toByte(), MmsPduCodec.TYPE_RETRIEVE_CONF.toByte(),
            0x84.toByte(), (0x80 or 0x23).toByte(),
            0x81.toByte(),
        )
        assertNull(MmsPduCodec.parseRetrieveConf(truncatedUintvar))

        val runawayUintvar = byteArrayOf(
            0x8C.toByte(), MmsPduCodec.TYPE_RETRIEVE_CONF.toByte(),
            0x96.toByte(), 0x1F, // Subject + length quote
            0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(),
        )
        assertNull(MmsPduCodec.parseRetrieveConf(runawayUintvar))

        // 5. Invalid Long-integer length (0 and 9)
        val badDateLen = byteArrayOf(
            0x8C.toByte(), MmsPduCodec.TYPE_RETRIEVE_CONF.toByte(),
            0x85.toByte(), 0x09,
        )
        assertNull(MmsPduCodec.parseRetrieveConf(badDateLen))

        // 6. Exhaustive truncation fuzz of a valid M-Retrieve.conf
        val validRet = MmsPduCodec.encodeSendReq(
            transactionId = "tx",
            recipients = listOf("+447700900142"),
            text = "Hello",
            attachments = listOf(MmsPduCodec.OutgoingPart("image/jpeg", "a.jpg", byteArrayOf(1, 2, 3, 4))),
            nowMillis = millis(2026, 12, 13, 10, 0),
        ).apply { this[1] = MmsPduCodec.TYPE_RETRIEVE_CONF.toByte() }
        for (len in 0..validRet.size) {
            val slice = validRet.copyOf(len)
            MmsPduCodec.parseRetrieveConf(slice)
            MmsPduCodec.parseNotificationInd(slice)
        }

        // 7. Deterministic seeded random + structured mutation fuzzing (must never throw or hang)
        val rng = Random(20261216L)
        val hostileTokens = byteArrayOf(0x00, 0x1F, 0x7F, 0x80.toByte(), 0x84.toByte(), 0x88.toByte(), 0x89.toByte(), 0x8F.toByte(), 0xFF.toByte())
        for (i in 0 until 500) {
            val size = rng.nextInt(128)
            val buf = ByteArray(size)
            rng.nextBytes(buf)
            if (size >= 2 && i % 2 == 0) {
                buf[0] = 0x8C.toByte()
                buf[1] = if (i % 4 == 0) MmsPduCodec.TYPE_NOTIFICATION_IND.toByte() else MmsPduCodec.TYPE_RETRIEVE_CONF.toByte()
                for (j in 2 until size) {
                    if (rng.nextInt(3) == 0) {
                        buf[j] = hostileTokens[rng.nextInt(hostileTokens.size)]
                    }
                }
            }
            MmsPduCodec.parseNotificationInd(buf)
            MmsPduCodec.parseRetrieveConf(buf)
        }
    }

    @Test
    fun evaluatesMultipartSmsOutcomeWithoutClearingPartialFailure() {
        // 2-part success progression
        assertEquals(
            MessagesFormatting.MultipartSendOutcome.InProgress,
            MessagesFormatting.evaluateMultipartSendOutcome(2, mapOf(0 to true)),
        )
        assertEquals(
            MessagesFormatting.MultipartSendOutcome.AllSent,
            MessagesFormatting.evaluateMultipartSendOutcome(2, mapOf(0 to true, 1 to true)),
        )

        // Part 0 fails, then Part 1 succeeds -> MUST stay Failed
        assertEquals(
            MessagesFormatting.MultipartSendOutcome.Failed,
            MessagesFormatting.evaluateMultipartSendOutcome(2, mapOf(0 to false)),
        )
        assertEquals(
            MessagesFormatting.MultipartSendOutcome.Failed,
            MessagesFormatting.evaluateMultipartSendOutcome(2, mapOf(0 to false, 1 to true)),
        )

        // 3-part: part 0 ok, part 1 fail, part 2 ok -> Failed
        assertEquals(
            MessagesFormatting.MultipartSendOutcome.Failed,
            MessagesFormatting.evaluateMultipartSendOutcome(3, mapOf(0 to true, 1 to false, 2 to true)),
        )
    }

    @Test
    fun formatsV5TimestampsInitialsAndLinkDetection() {
        val now = millis(2026, 12, 13, 20, 10) // Sunday
        assertEquals("9:02 AM", MessagesFormatting.formatV5ThreadStamp(millis(2026, 12, 13, 9, 2), now, zone))
        assertEquals("2:08 PM", MessagesFormatting.formatV5ThreadStamp(millis(2026, 12, 13, 14, 8), now, zone))
        assertEquals("Yesterday", MessagesFormatting.formatV5ThreadStamp(millis(2026, 12, 12, 18, 40), now, zone))
        assertEquals("Wed", MessagesFormatting.formatV5ThreadStamp(millis(2026, 12, 9, 16, 47), now, zone))
        assertEquals("Dec 3", MessagesFormatting.formatV5ThreadStamp(millis(2026, 12, 3, 10, 0), now, zone))

        assertEquals("Today", MessagesFormatting.formatV5DayHeading(millis(2026, 12, 13, 8, 55), now, zone))
        assertEquals("Yesterday", MessagesFormatting.formatV5DayHeading(millis(2026, 12, 12, 21, 15), now, zone))
        assertEquals("Monday", MessagesFormatting.formatV5DayHeading(millis(2026, 12, 7, 8, 30), now, zone))

        assertEquals("M", MessagesFormatting.initialForName("Mom"))
        assertEquals("#", MessagesFormatting.initialForName("+1 555 0109"))
        assertEquals("1 conversation", MessagesFormatting.conversationCountLabel(1))
        assertEquals("3 conversations", MessagesFormatting.conversationCountLabel(3))
        assertTrue(MessagesFormatting.containsLink("See https://example.com/map"))
        assertFalse(MessagesFormatting.containsLink("Bring the blue dish"))
    }
}
