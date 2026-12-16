/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class PeopleFormattingTest {
    private val zone = ZoneId.of("Europe/London")
    private val now = ZonedDateTime.of(2026, 12, 13, 20, 15, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun groupsAlphabeticallyByNameAsWrittenWithDiacriticFolding() {
        val people = listOf(
            Person(id = 1, name = "Wei Chen"),
            Person(id = 2, name = "Anna Weber"),
            Person(id = 3, name = "Álex Mora"),
            Person(id = 4, name = "111 NHS"),
            Person(id = 5, name = "Ahmed Khan"),
        )
        val groups = PeopleFormatting.groupAlphabetically(people)
        assertEquals(listOf("A", "W", "#"), groups.map { it.letter })
        assertEquals(
            listOf("Ahmed Khan", "Álex Mora", "Anna Weber"),
            groups[0].people.map { it.name },
        )
        assertEquals(listOf("111 NHS"), groups[2].people.map { it.name })
    }

    @Test
    fun searchOrdersNamePrefixBeforeOtherMatches() {
        val people = listOf(
            Person(id = 1, name = "Studio", note = "Call Anna"),
            Person(id = 2, name = "Anna Weber", phones = listOf(LabeledValue(value = "+44 7700 900 412", kind = "Mobile"))),
            Person(id = 3, name = "Hanna Berg"),
        )
        val results = PeopleFormatting.filterPeople(people, "anna")
        assertEquals(listOf("Anna Weber", "Studio", "Hanna Berg"), results.map { it.name })
    }

    @Test
    fun formatsDeletedAndEraseWordingExactly() {
        val today2014 = ZonedDateTime.of(2026, 12, 13, 20, 14, 0, 0, zone).toInstant().toEpochMilli()
        val dec9 = ZonedDateTime.of(2026, 12, 9, 11, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("Deleted today at 20:14", PeopleFormatting.formatDeletedAt(today2014, now, zone))
        assertEquals("Deleted 9 Dec", PeopleFormatting.formatDeletedAt(dec9, now, zone))
        assertEquals(
            "Deleted today at 20:14. Kept here until erased.",
            PeopleFormatting.formatDeletedBanner(today2014, now, zone),
        )
        assertEquals("3 people, kept until you erase them", PeopleFormatting.formatDeletedRowSubtitle(3))
        assertEquals("All 3, for good", PeopleFormatting.formatEraseRowSubtitle(3))
        assertEquals("Erase 3 people", PeopleFormatting.formatEraseButton(3))

        val deleted = listOf(
            Person(id = 1, name = "Anna Weber"),
            Person(id = 2, name = "Plumber"),
            Person(id = 3, name = "Hotel Adler"),
        )
        assertEquals(
            "Anna Weber, Plumber and Hotel Adler are erased: their numbers, addresses and notes. " +
                "It cannot be undone. Calls and messages stay in Phone and Messages.",
            PeopleFormatting.formatEraseMessage(deleted),
        )
    }

    @Test
    fun formatsInPhoneAndInMessagesActivitySubtitles() {
        val callToday2002 = ZonedDateTime.of(2026, 12, 13, 20, 2, 0, 0, zone).toInstant().toEpochMilli()
        val msgToday0912 = ZonedDateTime.of(2026, 12, 13, 9, 12, 0, 0, zone).toInstant().toEpochMilli()
        val msgYesterday1840 = ZonedDateTime.of(2026, 12, 12, 18, 40, 0, 0, zone).toInstant().toEpochMilli()

        val summary = PersonActivitySummary(
            lastCallMillis = callToday2002,
            lastCallMissed = true,
            lastMessageMillis = msgToday0912,
        )
        assertEquals(
            "Calls, the last today at 20:02, missed",
            PeopleFormatting.formatInPhoneSubtitle(summary, now, zone),
        )
        assertEquals(
            "The conversation, the last today at 09:12",
            PeopleFormatting.formatInMessagesSubtitle(summary, now, zone),
        )
        assertEquals(
            "The conversation, the last yesterday at 18:40",
            PeopleFormatting.formatInMessagesSubtitle(
                PersonActivitySummary(lastMessageMillis = msgYesterday1840),
                now,
                zone,
            ),
        )
    }

    @Test
    fun chosenPhoneAndDraftTrailingBlankWorkCorrectly() {
        val jonas = Person(
            id = 1,
            name = "Jonas Berg",
            phones = listOf(
                LabeledValue(id = 10, value = "+44 7700 900 518", kind = "Mobile", isPrimary = false),
                LabeledValue(id = 11, value = "+44 20 7946 0874", kind = "Work", isPrimary = true),
            ),
        )
        assertEquals(1, jonas.chosenPhoneIndex)
        assertEquals("+44 20 7946 0874", jonas.preferredPhone?.value)

        val expanded = PeopleFormatting.ensureTrailingBlank(
            listOf(LabeledValue(value = "+44 7700 900 412", kind = "Mobile")),
        )
        assertEquals(2, expanded.size)
        assertEquals("", expanded.last().value)

        val normalized = PeopleFormatting.normalizeForSave(
            listOf(
                LabeledValue(value = "  +44 7700 900 412 ", kind = ""),
                LabeledValue(value = "   ", kind = "Work"),
            ),
            defaultKind = "Mobile",
        )
        assertEquals(1, normalized.size)
        assertEquals("+44 7700 900 412", normalized[0].value)
        assertEquals("Mobile", normalized[0].kind)

        assertFalse(PersonDraft.empty().canSave)
        assertTrue(PersonDraft.empty(prefillName = "Anna Weber").canSave)
    }
}
