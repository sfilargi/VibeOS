/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Pure-JVM formatting, grouping, number normalization, and British-English wording helpers for
 * VibePhone. Zero Android dependencies so host unit tests exercise the exact production logic.
 */
object PhoneFormatting {
    private const val SEP = "  \u00B7  "

    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val dayMonthFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
    private val dayMonthYearFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yy", Locale.UK)

    /** Decodes percent-encoded URI segments and extracts dialable phone characters. */
    fun extractDialableNumber(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val decoded = decodePercentSafe(raw.trim())
        val out = StringBuilder(decoded.length)
        for (ch in decoded) {
            when {
                ch in '0'..'9' -> out.append(ch)
                ch == '+' && out.isEmpty() -> out.append(ch)
                ch == '*' || ch == '#' || ch == ',' || ch == ';' -> out.append(ch)
            }
        }
        return out.toString()
    }

    /** Canonical comparison key for grouping calls from the same raw number. */
    fun canonicalNumberKey(raw: String): String {
        val dialable = extractDialableNumber(raw)
        if (dialable.isNotEmpty()) return dialable
        return raw.trim()
    }

    /** Formats a duration in seconds into VibeOS plain words ("1 min", "12 min", "1 h 5 min"). */
    fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return ""
        if (seconds < 60L) return "$seconds s"
        val totalMinutes = seconds / 60L
        if (totalMinutes < 60L) return "$totalMinutes min"
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (minutes == 0L) "$hours h" else "$hours h $minutes min"
    }

    /**
     * Plain-English description of what happened on a call.
     * Matches mockup/apps/Phone.kt:
     * - "Missed"
     * - "Outgoing  ·  12 min"
     * - "Incoming  ·  1 min  ·  Not in People"
     * - "Outgoing  ·  Not answered"
     */
    fun formatCallSummary(entry: CallEntry, includeNotInPeople: Boolean): String {
        val base = when (entry.kind) {
            CallKind.MISSED -> "Missed"
            CallKind.DECLINED -> "Declined"
            CallKind.INCOMING -> {
                val dur = formatDuration(entry.durationSeconds)
                if (dur.isEmpty()) "Incoming" else "Incoming$SEP$dur"
            }
            CallKind.OUTGOING -> {
                val dur = formatDuration(entry.durationSeconds)
                if (dur.isEmpty()) "Outgoing${SEP}Not answered" else "Outgoing$SEP$dur"
            }
            CallKind.VOICEMAIL -> {
                val dur = formatDuration(entry.durationSeconds)
                if (dur.isEmpty()) "Voicemail" else "Voicemail$SEP$dur"
            }
            CallKind.ANSWERED_EXTERNALLY -> "Answered elsewhere"
        }
        val showNotInPeople = includeNotInPeople &&
            !entry.isKnownContact &&
            entry.presentation == NumberPresentation.ALLOWED &&
            entry.number.isNotBlank()
        return if (showNotInPeople) "$base${SEP}Not in People" else base
    }

    /** Groups calls newest-first into Today, Yesterday, This week, and Earlier sections. */
    fun groupByDay(
        calls: List<CallEntry>,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<DayCallSection> {
        if (calls.isEmpty()) return emptyList()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val buckets = linkedMapOf(
            "Today" to mutableListOf<CallEntry>(),
            "Yesterday" to mutableListOf(),
            "This week" to mutableListOf(),
            "Earlier" to mutableListOf(),
        )
        for (call in calls.sortedByDescending { it.timestampMillis }) {
            val callDate = Instant.ofEpochMilli(call.timestampMillis).atZone(zone).toLocalDate()
            val daysAgo = ChronoUnit.DAYS.between(callDate, today)
            val key = when {
                daysAgo <= 0L -> "Today"
                daysAgo == 1L -> "Yesterday"
                daysAgo in 2L..6L -> "This week"
                else -> "Earlier"
            }
            buckets.getValue(key).add(call)
        }
        return buckets.entries
            .filter { it.value.isNotEmpty() }
            .map { DayCallSection(it.key, it.value.toList()) }
    }

    /** Formats the margin-column timestamp ("20:02" for Today/Yesterday, "10 Dec" for older). */
    fun formatRowTime(
        timestampMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val zdt = Instant.ofEpochMilli(timestampMillis).atZone(zone)
        val daysAgo = ChronoUnit.DAYS.between(zdt.toLocalDate(), today)
        return when {
            daysAgo <= 1L -> timeFormatter.format(zdt)
            zdt.year != today.year && daysAgo > 180L -> dayMonthYearFormatter.format(zdt)
            else -> dayMonthFormatter.format(zdt)
        }
    }

    /** Footer-left count for Recent calls ("1 new", "3 new", or total call count when all seen). */
    fun formatRecentFooterCount(calls: List<CallEntry>): String? {
        if (calls.isEmpty()) return null
        val unseen = calls.count { it.isUnseenMissed }
        if (unseen > 0) return "$unseen new"
        return if (calls.size == 1) "1 call" else "${calls.size} calls"
    }

    /** Subtitle under the dialed figures on DialScreen. */
    fun formatDialLookupLine(state: DialLookupState): String = when (state) {
        DialLookupState.Empty -> ""
        is DialLookupState.Matched -> {
            val label = state.match.label?.trim().orEmpty()
            if (label.isNotEmpty()) "${state.match.name}$SEP$label" else state.match.name
        }
        DialLookupState.NotInPeople -> "Not in People"
    }

    /** Honest factual subtitle for CallerScreen's "In People" PageRow. */
    fun formatInPeopleSubtitle(
        phoneCount: Int,
        emailCount: Int,
        addressCount: Int,
        hasNote: Boolean,
    ): String {
        val parts = mutableListOf<String>()
        if (phoneCount > 0) {
            val onlyOnePhone = phoneCount == 1 && emailCount == 0 && addressCount == 0 && !hasNote
            parts.add(if (onlyOnePhone) "number" else "numbers")
        }
        if (emailCount > 0) parts.add("email")
        if (addressCount > 0) parts.add("addresses")
        if (hasNote) parts.add("a note")
        if (parts.isEmpty()) return "Open in People"
        val joined = when (parts.size) {
            1 -> parts[0]
            2 -> "${parts[0]} and ${parts[1]}"
            else -> parts.dropLast(1).joinToString(", ") + " and " + parts.last()
        }
        return joined.replaceFirstChar { it.uppercaseChar() }
    }

    /** Builds a CallerProfile for one selected call entry and all matching calls from history. */
    fun buildCallerProfile(
        selected: CallEntry,
        allCalls: List<CallEntry>,
        inPeopleSubtitle: String = "Open in People",
    ): CallerProfile {
        val key = selected.callerKey
        val callerCalls = allCalls
            .filter { it.callerKey == key }
            .sortedByDescending { it.timestampMillis }
            .ifEmpty { listOf(selected) }
        val primary = callerCalls.firstOrNull { it.isKnownContact } ?: selected
        return CallerProfile(
            callerKey = key,
            number = primary.number,
            formattedNumber = primary.formattedNumber.ifBlank { primary.number },
            presentation = primary.presentation,
            contactName = primary.contactName,
            contactLabel = primary.contactLabel,
            contactLookupUri = primary.contactLookupUri,
            inPeopleSubtitle = inPeopleSubtitle,
            calls = callerCalls,
        )
    }

    fun formatDeletedRowSubtitle(totalDeletedCalls: Int): String =
        if (totalDeletedCalls == 1) "1 deleted call" else "$totalDeletedCalls deleted calls"

    fun formatDeletedAt(
        deletedAtMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val zdt = Instant.ofEpochMilli(deletedAtMillis).atZone(zone)
        val daysAgo = ChronoUnit.DAYS.between(zdt.toLocalDate(), today)
        return when {
            daysAgo <= 0L -> "Deleted today at ${timeFormatter.format(zdt)}"
            daysAgo == 1L -> "Deleted yesterday at ${timeFormatter.format(zdt)}"
            else -> "Deleted ${dayMonthFormatter.format(zdt)}"
        }
    }

    fun formatBatchSubtitle(batch: DeletedCallBatch, nowMillis: Long, zone: ZoneId): String {
        val countWord = if (batch.calls.size == 1) "1 call" else "${batch.calls.size} calls"
        return "$countWord$SEP${formatDeletedAt(batch.deletedAtMillis, nowMillis, zone)}"
    }

    fun formatEraseRowSubtitle(totalDeletedCalls: Int): String =
        if (totalDeletedCalls == 1) "1 call, for good" else "All $totalDeletedCalls, for good"

    fun formatEraseMessage(totalDeletedCalls: Int): String =
        if (totalDeletedCalls == 1) {
            "The 1 call in Deleted is erased from this phone. It cannot be undone."
        } else {
            "The $totalDeletedCalls calls in Deleted are erased from this phone. It cannot be undone."
        }

    fun formatEraseButton(totalDeletedCalls: Int): String =
        if (totalDeletedCalls == 1) "Erase 1 call" else "Erase $totalDeletedCalls calls"

    private fun decodePercentSafe(input: String): String {
        if ('%' !in input) return input
        val bytes = ArrayList<Byte>(input.length)
        var i = 0
        while (i < input.length) {
            if (input[i] == '%' && i + 2 < input.length) {
                val hex = input.substring(i + 1, i + 3)
                val value = hex.toIntOrNull(16)
                if (value != null) {
                    bytes.add(value.toByte())
                    i += 3
                    continue
                }
            }
            for (b in input[i].toString().toByteArray(Charsets.UTF_8)) {
                bytes.add(b)
            }
            i++
        }
        return ByteArray(bytes.size) { bytes[it] }.toString(Charsets.UTF_8)
    }

    /**
     * Resolves an ISO 3166-1 alpha-2 country code from Telephony network -> SIM -> system locale,
     * returning `null` if none is valid (never hardcoding a region such as `"GB"`).
     */
    fun resolveCountryIso(
        networkCountryIso: String?,
        simCountryIso: String?,
        localeCountry: String?,
    ): String? {
        for (candidate in arrayOf(networkCountryIso, simCountryIso, localeCountry)) {
            val cleaned = candidate?.trim()?.uppercase(Locale.ROOT)
            if (cleaned != null && cleaned.length == 2 && cleaned.all { it in 'A'..'Z' }) {
                return cleaned
            }
        }
        return null
    }
}
