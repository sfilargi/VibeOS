/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure-JVM formatting, alphabetical grouping, search, and draft normalisation helpers for People.
 * All wording follows British English and RamsOS DESIGN-RULES.md (no favourites, no ranking).
 */
object PeopleFormatting {
    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val DAY_MONTH_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    /** Strip diacritics for alphabetical grouping and accent-insensitive search. */
    fun foldForSort(text: String): String {
        val normalized = Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(normalized, "").lowercase(Locale.UK)
    }

    /** First-letter section key for [name] as written; non-letters group under "#". */
    fun sectionLetter(name: String): String {
        val folded = foldForSort(name)
        val first = folded.firstOrNull() ?: return "#"
        return if (first.isLetter()) first.uppercaseChar().toString() else "#"
    }

    /**
     * Group [people] strictly alphabetically by display name as written, first letter first.
     * Letter sections are ordered A..Z followed by "#".
     */
    fun groupAlphabetically(people: List<Person>): List<LetterGroup> {
        if (people.isEmpty()) return emptyList()
        val sorted = people.sortedWith(
            compareBy<Person> { sectionLetter(it.name) == "#" }
                .thenBy { foldForSort(it.name) }
                .thenBy { it.name }
                .thenBy { it.id },
        )
        val grouped = LinkedHashMap<String, MutableList<Person>>()
        for (person in sorted) {
            val key = sectionLetter(person.name)
            grouped.getOrPut(key) { mutableListOf() }.add(person)
        }
        return grouped.entries.map { (letter, list) -> LetterGroup(letter, list) }
    }

    /**
     * Filter [people] by [query], ordering name-prefix matches first, then other matches,
     * preserving alphabetical order within each tier.
     */
    fun filterPeople(people: List<Person>, query: String): List<Person> {
        val q = foldForSort(query)
        if (q.isEmpty()) return people
        val prefixMatches = mutableListOf<Person>()
        val otherMatches = mutableListOf<Person>()
        for (person in people) {
            val foldedName = foldForSort(person.name)
            if (foldedName.startsWith(q)) {
                prefixMatches.add(person)
            } else if (
                foldedName.contains(q) ||
                person.phones.any { it.value.replace(" ", "").contains(q, ignoreCase = true) || foldForSort(it.kind).contains(q) } ||
                person.emails.any { foldForSort(it.value).contains(q) } ||
                person.addresses.any { foldForSort(it.value).contains(q) } ||
                foldForSort(person.note).contains(q)
            ) {
                otherMatches.add(person)
            }
        }
        return prefixMatches + otherMatches
    }

    /** Footer count label: "1 person" or "84 people". */
    fun formatPeopleCount(count: Int): String = when (count) {
        1 -> "1 person"
        else -> "$count people"
    }

    /** Subtitle for the Deleted PageRow at the end of the main list. */
    fun formatDeletedRowSubtitle(count: Int): String =
        "${formatPeopleCount(count)}, kept until you erase them"

    /** Subtitle for the Erase PageRow at the end of Deleted. */
    fun formatEraseRowSubtitle(count: Int): String = when (count) {
        1 -> "1 person, for good"
        else -> "All $count, for good"
    }

    /** Red step-2 Erase button label. */
    fun formatEraseButton(count: Int): String = "Erase ${formatPeopleCount(count)}"

    /**
     * Plain-English confirmation sentence naming every person who will be permanently erased.
     * Matches PeopleEraseMockup verbatim for 3 people.
     */
    fun formatEraseMessage(deletedPeople: List<Person>): String {
        if (deletedPeople.isEmpty()) {
            return "No people to erase."
        }
        val names = deletedPeople.map { it.name }
        val subject = when (names.size) {
            1 -> "${names[0]} is"
            2 -> "${names[0]} and ${names[1]} are"
            else -> "${names.dropLast(1).joinToString(", ")} and ${names.last()} are"
        }
        return "$subject erased: their numbers, addresses and notes. " +
            "It cannot be undone. Calls and messages stay in Phone and Messages."
    }

    /** Format a deletion timestamp: "Deleted today at 20:14", "Deleted yesterday at 18:40", or "Deleted 9 Dec". */
    fun formatDeletedAt(
        deletedAtMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val dt = Instant.ofEpochMilli(deletedAtMillis).atZone(zone)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val date = dt.toLocalDate()
        return when {
            date.isEqual(today) -> "Deleted today at ${TIME_FORMAT.format(dt)}"
            date.isEqual(today.minusDays(1)) -> "Deleted yesterday at ${TIME_FORMAT.format(dt)}"
            else -> "Deleted ${DAY_MONTH_FORMAT.format(dt)}"
        }
    }

    /** Deleted-person page state line: "Deleted today at 20:14. Kept here until erased." */
    fun formatDeletedBanner(
        deletedAtMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = "${formatDeletedAt(deletedAtMillis, nowMillis, zone)}. Kept here until erased."

    /** Relative date/time used in "In Phone" and "In Messages" subtitles. */
    fun formatRelativeDateTime(
        timestampMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val dt = Instant.ofEpochMilli(timestampMillis).atZone(zone)
        val today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val date = dt.toLocalDate()
        return when {
            date.isEqual(today) -> "today at ${TIME_FORMAT.format(dt)}"
            date.isEqual(today.minusDays(1)) -> "yesterday at ${TIME_FORMAT.format(dt)}"
            else -> DAY_MONTH_FORMAT.format(dt)
        }
    }

    /** Subtitle for "In Phone" PageRow on a person's page. */
    fun formatInPhoneSubtitle(
        summary: PersonActivitySummary,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val last = summary.lastCallMillis ?: return "Calls"
        val whenText = formatRelativeDateTime(last, nowMillis, zone)
        return if (summary.lastCallMissed) {
            "Calls, the last $whenText, missed"
        } else {
            "Calls, the last $whenText"
        }
    }

    /** Subtitle for "In Messages" PageRow on a person's page. */
    fun formatInMessagesSubtitle(
        summary: PersonActivitySummary,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val last = summary.lastMessageMillis ?: return "The conversation"
        return "The conversation, the last ${formatRelativeDateTime(last, nowMillis, zone)}"
    }

    /**
     * Ensure an editable list of [LabeledValue] pairs always ends with one blank row to add more,
     * while avoiding duplicate trailing blank rows.
     */
    fun ensureTrailingBlank(items: List<LabeledValue>): List<LabeledValue> {
        val result = items.toMutableList()
        while (result.size > 1 && result.last().value.isEmpty() && result.last().kind.isEmpty() &&
            result[result.lastIndex - 1].value.isEmpty() && result[result.lastIndex - 1].kind.isEmpty()
        ) {
            result.removeAt(result.lastIndex)
        }
        if (result.isEmpty() || result.last().value.isNotBlank() || result.last().kind.isNotBlank()) {
            result.add(LabeledValue(value = "", kind = ""))
        }
        return result
    }

    /** Strip blank rows and fill default kinds before saving a [PersonDraft]. */
    fun normalizeForSave(items: List<LabeledValue>, defaultKind: String): List<LabeledValue> =
        items
            .filter { it.value.trim().isNotEmpty() }
            .map {
                it.copy(
                    value = it.value.trim(),
                    kind = it.kind.trim().ifEmpty { defaultKind },
                )
            }

    /**
     * Display labels for the multi-number Choice buttons.
     * When two numbers share the same kind (e.g. two "Mobile" numbers), disambiguate cleanly.
     */
    fun phoneChoiceLabels(phones: List<LabeledValue>): List<String> {
        val counts = phones.groupingBy { it.kind.ifBlank { "Number" } }.eachCount()
        val seen = mutableMapOf<String, Int>()
        return phones.map { phone ->
            val base = phone.kind.ifBlank { "Number" }
            if ((counts[base] ?: 0) <= 1) {
                base
            } else {
                val n = (seen[base] ?: 0) + 1
                seen[base] = n
                "$base $n"
            }
        }
    }
}
