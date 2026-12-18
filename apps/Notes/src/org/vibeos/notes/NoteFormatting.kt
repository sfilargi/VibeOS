/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

data class NoteSection(
    val title: String,
    val notes: List<Note>,
)

/**
 * Pure-JVM date/time grouping and British-English copy formatting for RamsNotes.
 * Deterministic when supplied an explicit [nowMillis] and [zone].
 */
object NoteFormatting {
    private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val shortDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
    private val cardDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val longDateFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale.UK)

    private val sectionOrder = listOf("Today", "Yesterday", "This week", "Earlier")

    private fun localDate(millis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    private fun clockTime(millis: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(clockFormatter)

    fun daysAgo(millis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        ChronoUnit.DAYS.between(localDate(millis, zone), localDate(nowMillis, zone))

    fun sectionTitle(millis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        when (daysAgo(millis, nowMillis, zone)) {
            in Long.MIN_VALUE..0L -> "Today"
            1L -> "Yesterday"
            in 2L..6L -> "This week"
            else -> "Earlier"
        }

    /** Groups active notes into chronological day sections, newest edited first within each section. */
    fun groupBySection(
        notes: List<Note>,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<NoteSection> {
        val sorted = notes.filter { !it.isDeleted && !it.isBlank }.sortedByDescending { it.editedAtMillis }
        val grouped = sorted.groupBy { sectionTitle(it.editedAtMillis, nowMillis, zone) }
        return sectionOrder.mapNotNull { title ->
            grouped[title]?.let { NoteSection(title, it) }
        }
    }

    /** Margin column stamp: HH:mm for today and yesterday, "d MMM" for older notes. */
    fun rowStamp(millis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        if (daysAgo(millis, nowMillis, zone) <= 1L) {
            clockTime(millis, zone)
        } else {
            localDate(millis, zone).format(shortDateFormatter)
        }

    /** v5 NotesList card date label: "Today", "Yesterday", or "Dec 12". */
    fun cardDate(millis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        when (daysAgo(millis, nowMillis, zone)) {
            in Long.MIN_VALUE..0L -> "Today"
            1L -> "Yesterday"
            else -> localDate(millis, zone).format(cardDateFormatter)
        }

    /** v5 NoteEdit meta timestamp: "New note", "Edited just now", "Edited today at HH:mm", etc. */
    fun editorTimestamp(
        editedAtMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        isNewBlank: Boolean = false,
    ): String {
        if (isNewBlank) return "New note"
        val elapsedMs = nowMillis - editedAtMillis
        if (elapsedMs in 0L until 60_000L) return "Edited just now"
        return when (daysAgo(editedAtMillis, nowMillis, zone)) {
            in Long.MIN_VALUE..0L -> "Edited today at ${clockTime(editedAtMillis, zone)}"
            1L -> "Edited yesterday at ${clockTime(editedAtMillis, zone)}"
            else -> "Edited ${localDate(editedAtMillis, zone).format(cardDateFormatter)} at ${clockTime(editedAtMillis, zone)}"
        }
    }

    fun wordCount(words: Int): String = if (words == 1) "1 word" else "$words words"

    /** Status line above the note body (e.g. "Edited today at 20:39  ·  16 words"). */
    fun editedStatus(
        editedAtMillis: Long,
        words: Int,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        isNewBlank: Boolean = false,
    ): String {
        if (isNewBlank) return "New note"
        val whenPart = when (daysAgo(editedAtMillis, nowMillis, zone)) {
            in Long.MIN_VALUE..0L -> "Edited today at ${clockTime(editedAtMillis, zone)}"
            1L -> "Edited yesterday at ${clockTime(editedAtMillis, zone)}"
            else -> "Edited ${localDate(editedAtMillis, zone).format(longDateFormatter)} at ${clockTime(editedAtMillis, zone)}"
        }
        return "$whenPart  ·  ${wordCount(words)}"
    }

    /** Sub-line on the Deleted list ("Deleted today at 20:14", "Deleted 9 Dec"). */
    fun deletedStamp(deletedAtMillis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        when (daysAgo(deletedAtMillis, nowMillis, zone)) {
            in Long.MIN_VALUE..0L -> "Deleted today at ${clockTime(deletedAtMillis, zone)}"
            1L -> "Deleted yesterday at ${clockTime(deletedAtMillis, zone)}"
            else -> "Deleted ${localDate(deletedAtMillis, zone).format(shortDateFormatter)}"
        }

    /** Status line on a deleted note's read-only page. */
    fun deletedDetailStatus(deletedAtMillis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "${deletedStamp(deletedAtMillis, nowMillis, zone)}. Kept here until erased."

    /** Footer count on the Notes list; null when empty (DESIGN-RULES: footer left stays empty). */
    fun footerCount(activeCount: Int): String? = when {
        activeCount <= 0 -> null
        activeCount == 1 -> "1 note"
        else -> "$activeCount notes"
    }

    fun deletedPageRowState(deletedCount: Int): String =
        if (deletedCount == 1) "1 note, kept until you erase it"
        else "$deletedCount notes, kept until you erase them"

    fun erasePageRowState(deletedCount: Int): String =
        if (deletedCount == 1) "1 note, for good" else "All $deletedCount, for good"

    fun eraseDescription(deletedCount: Int): String =
        if (deletedCount == 1) {
            "The 1 note in Deleted is erased from this phone. It cannot be undone."
        } else {
            "The $deletedCount notes in Deleted are erased from this phone. It cannot be undone."
        }

    fun eraseBackNote(deletedCount: Int): String =
        if (deletedCount == 1) "Back keeps it in Deleted." else "Back keeps them in Deleted."

    fun eraseButtonLabel(deletedCount: Int): String =
        if (deletedCount == 1) "Erase 1 note" else "Erase $deletedCount notes"
}
