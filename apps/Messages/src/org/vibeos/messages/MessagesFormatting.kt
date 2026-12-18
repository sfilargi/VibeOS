/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Pure-JVM formatting, sender classification, OTP extraction, URI parsing, and day-grouping
 * rules for RamsMessages. Shared by the UI, Telephony repository, Ledger notifier, and host tests.
 */
object MessagesFormatting {

    const val WAITING_FOR_CONNECTION = "Waiting for connection"
    const val AUTOMATED_UNANSWERABLE = "Automated messages cannot be answered."

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val shortDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
    private val longDayFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)
    private val v5ShortWeekdayFormatter = DateTimeFormatter.ofPattern("EEE", Locale.US)
    private val v5LongWeekdayFormatter = DateTimeFormatter.ofPattern("EEEE", Locale.US)
    private val v5MonthDayFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val LINK_REGEX = Regex("""(?i)(https?://\S+|www\.\S+)""")

    /**
     * Six-digit sign-in / verification code detector.
     * Matches `482 913`, `482913`, or `482-913` while avoiding 7+ digit phone/reference numbers.
     */
    private val OTP_REGEX = Regex("""(?<!\d)(\d{3})[\s-]?(\d{3})(?!\d)""")

    /**
     * Classifies whether an SMS originating address is automated (machine-sent):
     *  - Alphanumeric sender IDs (contain any letter, e.g. "Bank", "Parcel service", "NHS")
     *  - Numeric shortcodes (3 to 6 digits with no leading '+', e.g. "60777", "82228")
     *
     * Standard phone numbers (with leading '+' or >= 7 digits) return [SenderKind.Person].
     */
    fun classifySender(address: String): SenderKind {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return SenderKind.Machine
        if (trimmed.any { it.isLetter() }) return SenderKind.Machine
        val hasPlus = trimmed.startsWith("+")
        val digitsOnly = trimmed.filter { it.isDigit() }
        if (!hasPlus && digitsOnly.length in 1..6) {
            return SenderKind.Machine
        }
        return SenderKind.Person
    }

    /**
     * Stable normalized sender key used by Ledger's per-sender "Ledger entries" switch
     * (`org.vibeos.messages|<normalized>`).
     */
    fun ledgerSenderKey(displayNameOrAddress: String): String {
        val normalized = displayNameOrAddress.trim().lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
        return "org.vibeos.messages|$normalized"
    }

    /**
     * Extracts the first 6-digit OTP code from [text] (returned as 6 raw digits, e.g. `"482913"`),
     * or `null` if none is present.
     */
    fun extractOtpCode(text: String): String? {
        val match = OTP_REGEX.find(text) ?: return null
        return match.groupValues[1] + match.groupValues[2]
    }

    /** Formats a 6-digit code in two 3-digit groups for readability (`"482913"` -> `"482 913"`). */
    fun formatOtpForDisplay(rawSixDigits: String): String {
        val digits = rawSixDigits.filter { it.isDigit() }
        return if (digits.length == 6) {
            "${digits.substring(0, 3)} ${digits.substring(3, 6)}"
        } else {
            digits
        }
    }

    /** Normalizes a phone number for matching against contacts or threads. */
    fun normalizeAddress(address: String): String {
        val trimmed = address.trim()
        if (trimmed.any { it.isLetter() }) {
            return trimmed.lowercase(Locale.ROOT)
        }
        val sb = StringBuilder(trimmed.length)
        for (i in trimmed.indices) {
            val ch = trimmed[i]
            if (ch.isDigit() || (ch == '+' && sb.isEmpty())) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** Returns true if [input] looks like a diallable phone number (at least 3 digits, no letters). */
    fun isDialableNumber(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isLetter() }) return false
        val digits = trimmed.count { it.isDigit() }
        return digits >= 3 && trimmed.all { it.isDigit() || it in "+- ()" }
    }

    fun formatClockTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(timeFormatter)

    fun formatThreadStamp(
        timestampMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val itemDate = Instant.ofEpochMilli(timestampMillis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(itemDate, today)
        return if (days in 0L..1L) {
            Instant.ofEpochMilli(timestampMillis).atZone(zone).format(timeFormatter)
        } else {
            itemDate.format(shortDateFormatter)
        }
    }

    fun sectionLabelForDate(itemDate: LocalDate, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(itemDate, today)
        return when {
            days <= 0L -> "Today"
            days == 1L -> "Yesterday"
            days in 2L..6L -> "This week"
            else -> "Earlier"
        }
    }

    fun conversationDayLabel(
        timestampMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val itemDate = Instant.ofEpochMilli(timestampMillis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(itemDate, today)
        return when {
            days <= 0L -> "Today"
            days == 1L -> "Yesterday"
            else -> itemDate.format(longDayFormatter)
        }
    }

    /**
     * Groups conversations newest-first into Today / Yesterday / This week / Earlier sections,
     * preserving the exact section order from MessagesMockup.
     */
    fun groupThreadsByDay(
        threads: List<MessageThread>,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        useDeletedTime: Boolean = false,
    ): List<ThreadSection> {
        if (threads.isEmpty()) return emptyList()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val sorted = threads.sortedByDescending {
            if (useDeletedTime) (it.deletedAtMillis ?: it.lastTimestampMillis) else it.lastTimestampMillis
        }
        val grouped = LinkedHashMap<String, MutableList<MessageThread>>()
        for (thread in sorted) {
            val ts = if (useDeletedTime) (thread.deletedAtMillis ?: thread.lastTimestampMillis) else thread.lastTimestampMillis
            val date = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
            val label = sectionLabelForDate(date, today)
            grouped.getOrPut(label) { mutableListOf() }.add(thread)
        }
        return grouped.map { (title, list) -> ThreadSection(title, list) }
    }

    /** Formats the preview line for a conversation row (prefixed with `"You: "` for sent messages). */
    fun formatThreadPreview(message: ChatMessage?): String {
        if (message == null) return ""
        val content = when {
            message.text.isNotBlank() -> message.text.trim().replace(Regex("\\s+"), " ")
            message.attachments.size == 1 -> attachmentFallbackLabel(message.attachments.first())
            message.attachments.size > 1 -> "${message.attachments.size} attachments"
            else -> ""
        }
        return if (message.isMine && content.isNotEmpty()) "You: $content" else content
    }

    fun attachmentFallbackLabel(attachment: MessageAttachment): String = when {
        attachment.isImage -> "Photo"
        attachment.isVideo -> "Video"
        attachment.isAudio -> "Audio"
        attachment.displayName.isNotBlank() -> attachment.displayName
        else -> "Attachment"
    }

    /** Formats the footer count for the active Messages list (`"2 new"`, `"All read"`, or `null` when empty). */
    fun formatUnreadFooterCount(threads: List<MessageThread>): String? {
        if (threads.isEmpty()) return null
        val unreadCount = threads.count { it.unread }
        return if (unreadCount > 0) "$unreadCount new" else "All read"
    }

    /** Formats the honest status line beneath a message (`"08:53 · Read 08:55"`, `"09:14 · Waiting for connection"`). */
    fun formatMessageTimestampLine(
        message: ChatMessage,
        showDeliveryStatus: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val baseTime = formatClockTime(message.timestampMillis, zone)
        if (!message.isMine) return baseTime
        val statusWord = formatDeliveryStatusWord(message, showDeliveryStatus, zone)
        return if (statusWord != null) "$baseTime · $statusWord" else baseTime
    }

    fun formatDeliveryStatusWord(
        message: ChatMessage,
        isLastSent: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String? {
        val state = message.deliveryState ?: return null
        return when (state) {
            DeliveryState.WaitingForConnection -> WAITING_FOR_CONNECTION
            DeliveryState.Failed -> "Not sent"
            DeliveryState.Sending -> if (isLastSent) "Sending" else null
            DeliveryState.Sent -> if (isLastSent) "Sent" else null
            DeliveryState.Delivered -> if (isLastSent) "Delivered" else null
            DeliveryState.Read -> if (isLastSent) {
                val readTime = message.statusTimeMillis?.let { formatClockTime(it, zone) }
                if (readTime != null) "Read $readTime" else "Read"
            } else {
                null
            }
        }
    }

    fun deletedSummary(count: Int): String {
        val noun = if (count == 1) "conversation" else "conversations"
        return "$count $noun, kept until you erase them"
    }

    fun eraseRowSubtitle(count: Int): String =
        if (count == 1) "1 conversation, for good" else "All $count, for good"

    fun eraseButtonLabel(count: Int): String =
        if (count == 1) "Erase 1 conversation" else "Erase $count conversations"

    fun eraseLossStatement(count: Int): String =
        if (count == 1) {
            "The conversation in Deleted is erased from this phone. It cannot be undone."
        } else {
            "The $count conversations in Deleted are erased from this phone. It cannot be undone."
        }

    fun formatByteSize(bytes: Long): String {
        if (bytes < 0L) return ""
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${(bytes + 512L) / 1024L} KB"
            else -> String.format(Locale.UK, "%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))
        }
    }

    /**
     * Parses `sms:`, `smsto:`, `mms:`, `mmsto:` URIs into recipient addresses and optional body.
     */
    fun parseSmsUri(rawUri: String?, extraBody: String? = null): ParsedSmsIntent {
        if (rawUri.isNullOrBlank()) {
            return ParsedSmsIntent(emptyList(), extraBody?.takeIf { it.isNotEmpty() })
        }
        val colonIdx = rawUri.indexOf(':')
        val schemeSpecific = if (colonIdx >= 0) rawUri.substring(colonIdx + 1) else rawUri
        val queryIdx = schemeSpecific.indexOf('?')
        val recipientPart = if (queryIdx >= 0) schemeSpecific.substring(0, queryIdx) else schemeSpecific
        val queryPart = if (queryIdx >= 0) schemeSpecific.substring(queryIdx + 1) else null

        val recipients = recipientPart
            .removePrefix("//")
            .split(';', ',')
            .map { decodeUriComponent(it).trim() }
            .filter { it.isNotEmpty() }

        var body = extraBody?.takeIf { it.isNotEmpty() }
        if (body == null && !queryPart.isNullOrEmpty()) {
            for (pair in queryPart.split('&')) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val key = decodeUriComponent(pair.substring(0, eq)).lowercase(Locale.ROOT)
                if (key == "body" || key == "sms_body") {
                    body = decodeUriComponent(pair.substring(eq + 1))
                    break
                }
            }
        }
        return ParsedSmsIntent(recipients, body)
    }

    /** Aggregated outcome of a multi-part SMS send across its individual part callbacks. */
    enum class MultipartSendOutcome {
        InProgress,
        AllSent,
        Failed,
    }

    /**
     * Evaluates the overall status of a multipart SMS from per-part send results (`partIndex -> ok`).
     * Any failed part permanently fails the message even if other parts succeed later; the message
     * is marked [MultipartSendOutcome.AllSent] only once all [partCount] distinct parts succeed.
     */
    fun evaluateMultipartSendOutcome(
        partCount: Int,
        partResults: Map<Int, Boolean>,
    ): MultipartSendOutcome {
        if (partResults.values.any { !it }) return MultipartSendOutcome.Failed
        val required = partCount.coerceAtLeast(1)
        return if (partResults.size >= required) {
            MultipartSendOutcome.AllSent
        } else {
            MultipartSendOutcome.InProgress
        }
    }

    /** Returns the avatar badge initial for a contact/thread name (`#` for raw phone numbers). */
    fun initialForName(displayName: String): String {
        val trimmed = displayName.trim()
        if (trimmed.isEmpty()) return "#"
        val first = trimmed.first()
        return if (first == '+' || first.isDigit()) "#" else first.uppercaseChar().toString()
    }

    /** Formats a 12-hour clock label matching the v5 Messages mockups (`9:02 AM`, `2:08 PM`). */
    fun formatV5ClockTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val zdt = Instant.ofEpochMilli(millis).atZone(zone)
        val hour12 = (zdt.hour % 12).let { if (it == 0) 12 else it }
        val minute = zdt.minute.toString().padStart(2, '0')
        val amPm = if (zdt.hour < 12) "AM" else "PM"
        return "$hour12:$minute $amPm"
    }

    /** Formats a thread timestamp matching `MsgList` / `MsgArchived` (`2:08 PM`, `Yesterday`, `Tue`, `Dec 14`). */
    fun formatV5ThreadStamp(
        timestampMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val itemZdt = Instant.ofEpochMilli(timestampMillis).atZone(zone)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(itemZdt.toLocalDate(), today)
        return when {
            days <= 0L -> formatV5ClockTime(timestampMillis, zone)
            days == 1L -> "Yesterday"
            days in 2L..6L -> itemZdt.format(v5ShortWeekdayFormatter)
            else -> itemZdt.format(v5MonthDayFormatter)
        }
    }

    /** Formats a transcript day divider matching `MsgConversation` (`Today`, `Yesterday`, `Monday`, `Dec 14`). */
    fun formatV5DayHeading(
        timestampMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val itemZdt = Instant.ofEpochMilli(timestampMillis).atZone(zone)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(itemZdt.toLocalDate(), today)
        return when {
            days <= 0L -> "Today"
            days == 1L -> "Yesterday"
            days in 2L..6L -> itemZdt.format(v5LongWeekdayFormatter)
            else -> itemZdt.format(v5MonthDayFormatter)
        }
    }

    /** Formats a v5 bubble caption combining 12-hour time with honest delivery status on sent messages. */
    fun formatV5MessageCaption(
        message: ChatMessage,
        showDeliveryStatus: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val baseTime = formatV5ClockTime(message.timestampMillis, zone)
        if (!message.isMine) return baseTime
        val state = message.deliveryState ?: return baseTime
        val statusWord = when (state) {
            DeliveryState.WaitingForConnection -> WAITING_FOR_CONNECTION
            DeliveryState.Failed -> "Not sent"
            DeliveryState.Sending -> if (showDeliveryStatus) "Sending" else null
            DeliveryState.Sent -> if (showDeliveryStatus) "Sent" else null
            DeliveryState.Delivered -> if (showDeliveryStatus) "Delivered" else null
            DeliveryState.Read -> if (showDeliveryStatus) {
                val readTime = message.statusTimeMillis?.let { formatV5ClockTime(it, zone) }
                if (readTime != null) "Read $readTime" else "Read"
            } else {
                null
            }
        }
        return if (statusWord != null) "$baseTime · $statusWord" else baseTime
    }

    fun conversationCountLabel(count: Int): String =
        if (count == 1) "1 conversation" else "$count conversations"

    fun containsLink(text: String): Boolean = LINK_REGEX.containsMatchIn(text)

    private fun decodeUriComponent(value: String): String = try {
        URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
    } catch (_: Exception) {
        value
    }
}
