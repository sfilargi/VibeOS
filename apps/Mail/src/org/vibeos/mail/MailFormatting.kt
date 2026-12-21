/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Pure-JVM British-English formatting and grouping helpers matching `mockup/apps/Mail.kt`.
 */
object MailFormatting {

    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
    private val V5_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val V5_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    /** Day section heading for list grouping: Today, Yesterday, This week, Earlier. */
    fun daySectionLabel(
        sentAtMillis: Long,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val date = Instant.ofEpochMilli(sentAtMillis).atZone(zoneId).toLocalDate()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val days = ChronoUnit.DAYS.between(date, today)
        return when {
            days <= 0L -> "Today"
            days == 1L -> "Yesterday"
            days in 2L..6L -> "This week"
            else -> "Earlier"
        }
    }

    /** Groups newest-first [messages] into ordered `(sectionTitle, messages)` buckets. */
    fun groupByDay(
        messages: List<MailMessage>,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<Pair<String, List<MailMessage>>> {
        val buckets = LinkedHashMap<String, MutableList<MailMessage>>()
        for (msg in messages) {
            val section = daySectionLabel(msg.sentAtMillis, nowMillis, zoneId)
            buckets.getOrPut(section) { ArrayList() }.add(msg)
        }
        return buckets.entries.map { it.key to it.value }
    }

    /** Margin timestamp on list rows: "HH:mm" for today and yesterday, "d MMM" for earlier days. */
    fun formatRowTime(
        sentAtMillis: Long,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val posted = Instant.ofEpochMilli(sentAtMillis).atZone(zoneId)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val days = ChronoUnit.DAYS.between(posted.toLocalDate(), today)
        return if (days <= 1L) {
            posted.format(TIME_FMT)
        } else {
            posted.format(DATE_FMT)
        }
    }

    /** Full timestamp on an opened mail: "Today at HH:mm", "Yesterday at HH:mm", or "d MMM at HH:mm". */
    fun formatOpenedWhen(
        sentAtMillis: Long,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val posted = Instant.ofEpochMilli(sentAtMillis).atZone(zoneId)
        val postedDate: LocalDate = posted.toLocalDate()
        val today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val time = posted.format(TIME_FMT)
        return when {
            postedDate.isEqual(today) -> "Today at $time"
            postedDate.isEqual(today.minusDays(1)) -> "Yesterday at $time"
            else -> "${posted.format(DATE_FMT)} at $time"
        }
    }

    /**
     * State line directly below [Name] on an opened mail page.
     * Matches `MailMessageMockup`, `MailMessageAutomatedMockup`, and `MailDeletedMessageMockup`.
     */
    fun formatMessageState(
        message: MailMessage,
        selfEmail: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val whenText = formatOpenedWhen(message.sentAtMillis, nowMillis, zoneId)
        val sender = message.from.displayLabel

        if (message.mailbox == Mailbox.Deleted) {
            return "From $sender  ·  In Deleted  ·  $whenText"
        }
        if (message.mailbox == Mailbox.Sent) {
            val recipients = message.to.joinToString(", ") { it.displayLabel }.ifBlank { "you" }
            return "To $recipients  ·  $whenText"
        }
        if (message.isAutomated) {
            return "From $sender  ·  Automated  ·  $whenText"
        }
        val others = message.otherRecipients(selfEmail)
        if (others.isNotEmpty()) {
            val otherNames = formatJoinedNames(others.map { it.displayLabel })
            return "From $sender, to you and $otherNames  ·  $whenText"
        }
        return "From $sender  ·  $whenText"
    }

    private fun formatJoinedNames(names: List<String>): String = when (names.size) {
        0 -> ""
        1 -> names[0]
        2 -> "${names[0]} and ${names[1]}"
        else -> names.dropLast(1).joinToString(", ") + " and ${names.last()}"
    }

    /** Attachment detail subtitle, e.g. "PDF  ·  2.4 MB  ·  Opens in Files". */
    fun formatAttachmentSubtitle(attachment: MailAttachment): String {
        val kind = inferFileKind(attachment.fileName, attachment.mimeType)
        val size = formatByteSize(attachment.sizeBytes)
        return "$kind  ·  $size  ·  Opens in Files"
    }

    /** Short uppercase file type label matching VibeOS Files & Mail mockups. */
    fun inferFileKind(fileName: String, mimeType: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            ext == "pdf" || mimeType.equals("application/pdf", ignoreCase = true) -> "PDF"
            ext in setOf("jpg", "jpeg") || mimeType == "image/jpeg" -> "JPEG"
            ext == "png" || mimeType == "image/png" -> "PNG"
            ext == "webp" || mimeType == "image/webp" -> "WebP"
            ext == "txt" || mimeType == "text/plain" -> "Text"
            ext == "csv" || mimeType == "text/csv" -> "CSV"
            ext == "zip" || mimeType == "application/zip" -> "ZIP"
            ext.isNotEmpty() -> ext.uppercase(Locale.ROOT)
            else -> "File"
        }
    }

    /** Human-readable tabular byte size matching VibeOS mockups ("86 KB", "2.4 MB"). */
    fun formatByteSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1000L -> "$safe B"
            safe < 1_000_000L -> {
                val kb = safe / 1000.0
                if (kb >= 10.0) {
                    String.format(Locale.UK, "%.0f KB", kb)
                } else {
                    String.format(Locale.UK, "%.1f KB", kb)
                }
            }
            safe < 1_000_000_000L -> {
                val mb = safe / 1_000_000.0
                if (mb >= 100.0) {
                    String.format(Locale.UK, "%.0f MB", mb)
                } else {
                    String.format(Locale.UK, "%.1f MB", mb)
                }
            }
            else -> String.format(Locale.UK, "%.1f GB", safe / 1_000_000_000.0)
        }
    }

    /** Footer-left count string, or `null` when nothing is shown (empty state). */
    fun formatFooterCount(mailbox: Mailbox, messages: List<MailMessage>): String? {
        if (messages.isEmpty()) return null
        return when (mailbox) {
            Mailbox.Inbox -> {
                val unread = messages.count { it.isNew }
                if (unread > 0) "$unread new" else formatMailCount(messages.size)
            }
            Mailbox.Drafts -> if (messages.size == 1) "1 draft" else "${messages.size} drafts"
            Mailbox.Sent, Mailbox.Deleted, Mailbox.Archive -> formatMailCount(messages.size)
        }
    }

    fun formatMailCount(count: Int): String = if (count == 1) "1 mail" else "$count mails"

    fun formatEmptyMessage(mailbox: Mailbox): String = when (mailbox) {
        Mailbox.Inbox -> "No mail."
        Mailbox.Drafts -> "No drafts."
        Mailbox.Sent -> "No sent mail."
        Mailbox.Deleted -> "No deleted mail."
        Mailbox.Archive -> "No archived mail."
    }

    fun formatEmptyTabMessage(tab: MailFolderTab): String = when (tab) {
        MailFolderTab.Inbox -> "No mail."
        MailFolderTab.Starred -> "No starred mail."
        MailFolderTab.Sent -> "No sent mail."
        MailFolderTab.Drafts -> "No drafts."
    }

    /**
     * VibeOS v5 list timestamp matching `MailInbox.dc.html`:
     * `"1:58 PM"` today, `"Yesterday"` yesterday, `"Dec 15"` earlier.
     */
    fun formatV5ListTime(
        sentAtMillis: Long,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val posted = Instant.ofEpochMilli(sentAtMillis).atZone(zoneId)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val days = ChronoUnit.DAYS.between(posted.toLocalDate(), today)
        return when {
            days <= 0L -> posted.format(V5_TIME_FMT)
            days == 1L -> "Yesterday"
            else -> posted.format(V5_DATE_FMT)
        }
    }

    /**
     * VibeOS v5 message-header subtitle matching `MailRead.dc.html`:
     * `"to you, Priya, Jonas, Ben · 11:04 AM"`.
     */
    fun formatV5RecipientsMeta(
        message: MailMessage,
        selfEmail: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val whenText = formatV5ListTime(message.sentAtMillis, nowMillis, zoneId)
        val selfLower = selfEmail.trim().lowercase(Locale.ROOT)
        val recipients = ArrayList<String>()
        val seen = LinkedHashSet<String>()
        for (addr in message.to + message.cc) {
            val addrLower = addr.address.trim().lowercase(Locale.ROOT)
            val label = if (selfLower.isNotEmpty() && addrLower == selfLower) {
                "you"
            } else {
                addr.displayLabel
            }
            if (label.isNotBlank() && seen.add(label.lowercase(Locale.ROOT))) {
                recipients.add(label)
            }
        }
        val toPart = if (recipients.isNotEmpty()) {
            "to ${recipients.joinToString(", ")}"
        } else if (message.mailbox == Mailbox.Sent) {
            "to you"
        } else {
            "to you"
        }
        return when {
            message.mailbox == Mailbox.Deleted -> "$toPart · In Deleted · $whenText"
            message.mailbox == Mailbox.Archive -> "$toPart · Archived · $whenText"
            message.isAutomated -> "$toPart · Automated · $whenText"
            else -> "$toPart · $whenText"
        }
    }

    /** VibeOS v5 attachment row label matching `MailRead.dc.html`: `"review-notes.pdf · 240 KB"`. */
    fun formatV5AttachmentLabel(attachment: MailAttachment): String =
        "${attachment.fileName} · ${formatByteSize(attachment.sizeBytes)}"

    /** Single-line preview snippet extracted from a message's plain-text body. */
    fun formatBodyPreview(message: MailMessage): String {
        val collapsed = message.bodyText
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (collapsed.isNotEmpty()) return collapsed
        return if (message.isAutomated) "Automated message" else ""
    }

    fun formatEraseRowSubtitle(count: Int): String =
        if (count == 1) "1 mail, for good" else "All $count, for good"

    fun formatEraseBody(count: Int, single: Boolean): String = when {
        single -> "This mail is erased from this phone and from the mail server. It cannot be undone."
        count == 1 -> "The 1 mail in Deleted is erased from this phone and from the mail server. It cannot be undone."
        else -> "The $count mails in Deleted are erased from this phone and from the mail server. It cannot be undone."
    }

    fun formatEraseBackNote(single: Boolean): String =
        if (single) "Back keeps it in Deleted." else "Back keeps them in Deleted."

    fun formatEraseButtonLabel(count: Int, single: Boolean): String = when {
        single -> "Erase mail"
        count == 1 -> "Erase 1 mail"
        else -> "Erase $count mails"
    }

    fun formatReplySubject(subject: String): String {
        val trimmed = subject.trim()
        if (trimmed.isEmpty()) return "Re:"
        return if (trimmed.startsWith("Re:", ignoreCase = true)) trimmed else "Re: $trimmed"
    }

    fun formatForwardSubject(subject: String): String {
        val trimmed = subject.trim()
        if (trimmed.isEmpty()) return "Fwd:"
        return if (trimmed.startsWith("Fwd:", ignoreCase = true)) trimmed else "Fwd: $trimmed"
    }

    /** Origin info passed to `VibeFiles` (`EXTRA_ORIGIN_INFO`) when opening an attachment. */
    fun formatAttachmentOriginInfo(
        message: MailMessage,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val whenLower = formatOpenedWhen(message.sentAtMillis, nowMillis, zoneId)
            .replaceFirstChar { it.lowercase(Locale.UK) }
        return "A mail from ${message.from.displayLabel}, $whenLower"
    }
}
