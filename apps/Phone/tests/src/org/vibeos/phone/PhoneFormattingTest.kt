/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class PhoneFormattingTest {
    private val zone = ZoneId.of("Europe/London")
    private val now = ZonedDateTime.of(2026, 12, 13, 20, 10, 0, 0, zone).toInstant().toEpochMilli()

    private fun ms(day: Int, hour: Int, min: Int): Long =
        ZonedDateTime.of(2026, 12, day, hour, min, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun groupByDayAndRowTimeMatchStorybook() {
        val calls = listOf(
            CallEntry(1, "+447700900412", "+44 7700 900 412", contactName = "Anna Weber", kind = CallKind.MISSED, timestampMillis = ms(13, 20, 2), isRead = false),
            CallEntry(2, "+447700900518", "+44 7700 900 518", contactName = "Mum", kind = CallKind.INCOMING, timestampMillis = ms(12, 18, 22), durationSeconds = 26 * 60),
            CallEntry(3, "+447700900600", "+44 7700 900 600", contactName = "Marta Ruiz", kind = CallKind.MISSED, timestampMillis = ms(10, 14, 0), isRead = true),
            CallEntry(4, "+447700900700", "+44 7700 900 700", contactName = "Dentist", kind = CallKind.OUTGOING, timestampMillis = ms(9, 11, 0), durationSeconds = 3 * 60),
            CallEntry(5, "+447700900800", "+44 7700 900 800", contactName = "Studio", kind = CallKind.OUTGOING, timestampMillis = ms(2, 9, 5), durationSeconds = 0),
        )

        val sections = PhoneFormatting.groupByDay(calls, now, zone)
        assertEquals(listOf("Today", "Yesterday", "This week", "Earlier"), sections.map { it.title })
        assertEquals("20:02", PhoneFormatting.formatRowTime(calls[0].timestampMillis, now, zone))
        assertEquals("18:22", PhoneFormatting.formatRowTime(calls[1].timestampMillis, now, zone))
        assertEquals("10 Dec", PhoneFormatting.formatRowTime(calls[2].timestampMillis, now, zone))
        assertEquals("9 Dec", PhoneFormatting.formatRowTime(calls[3].timestampMillis, now, zone))
        assertEquals("2 Dec", PhoneFormatting.formatRowTime(calls[4].timestampMillis, now, zone))
    }

    @Test
    fun callSummariesFollowBritishEnglishAndNotInPeopleRules() {
        val missedKnown = CallEntry(1, "+447700900412", contactName = "Anna Weber", kind = CallKind.MISSED, timestampMillis = now, isRead = false)
        val outgoingMin = CallEntry(2, "+447700900518", contactName = "Jonas Berg", kind = CallKind.OUTGOING, timestampMillis = now, durationSeconds = 12 * 60)
        val incomingUnknown = CallEntry(3, "+442079460321", "+44 20 7946 0321", kind = CallKind.INCOMING, timestampMillis = now, durationSeconds = 60)
        val outgoingNoAnswer = CallEntry(4, "+442079460999", contactName = "Studio", kind = CallKind.OUTGOING, timestampMillis = now, durationSeconds = 0)
        val shortCall = CallEntry(5, "+447700900412", contactName = "Anna Weber", kind = CallKind.INCOMING, timestampMillis = now, durationSeconds = 42)
        val longCall = CallEntry(6, "+447700900412", contactName = "Anna Weber", kind = CallKind.INCOMING, timestampMillis = now, durationSeconds = 3660)

        assertEquals("Missed", PhoneFormatting.formatCallSummary(missedKnown, includeNotInPeople = true))
        assertEquals("Outgoing  \u00B7  12 min", PhoneFormatting.formatCallSummary(outgoingMin, includeNotInPeople = true))
        assertEquals("Incoming  \u00B7  1 min  \u00B7  Not in People", PhoneFormatting.formatCallSummary(incomingUnknown, includeNotInPeople = true))
        assertEquals("Incoming  \u00B7  1 min", PhoneFormatting.formatCallSummary(incomingUnknown, includeNotInPeople = false))
        assertEquals("Outgoing  \u00B7  Not answered", PhoneFormatting.formatCallSummary(outgoingNoAnswer, includeNotInPeople = true))
        assertEquals("Incoming  \u00B7  42 s", PhoneFormatting.formatCallSummary(shortCall, includeNotInPeople = false))
        assertEquals("Incoming  \u00B7  1 h 1 min", PhoneFormatting.formatCallSummary(longCall, includeNotInPeople = false))
    }

    @Test
    fun dialLookupAndNumberExtractionHandleMatchedUnmatchedAndEncodedUris() {
        assertEquals("", PhoneFormatting.formatDialLookupLine(DialLookupState.Empty))
        assertEquals(
            "Anna Weber  \u00B7  Mobile",
            PhoneFormatting.formatDialLookupLine(DialLookupState.Matched(PhoneLookupMatch("Anna Weber", "Mobile"))),
        )
        assertEquals(
            "Studio",
            PhoneFormatting.formatDialLookupLine(DialLookupState.Matched(PhoneLookupMatch("Studio", null))),
        )
        assertEquals("Not in People", PhoneFormatting.formatDialLookupLine(DialLookupState.NotInPeople))

        assertEquals("+447700900412", PhoneFormatting.extractDialableNumber("%2B44%207700-900%20412"))
        assertEquals("*#06#", PhoneFormatting.extractDialableNumber("*%2306%23"))
        assertEquals("", PhoneFormatting.extractDialableNumber("   "))
    }

    @Test
    fun recentFooterCountAndInPeopleSubtitle() {
        assertNull(PhoneFormatting.formatRecentFooterCount(emptyList()))
        val calls = listOf(
            CallEntry(1, "07700900412", kind = CallKind.MISSED, timestampMillis = now, isRead = false),
            CallEntry(2, "07700900518", kind = CallKind.OUTGOING, timestampMillis = now, isRead = true),
        )
        assertEquals("1 new", PhoneFormatting.formatRecentFooterCount(calls))
        assertEquals("2 calls", PhoneFormatting.formatRecentFooterCount(calls.map { it.copy(isRead = true) }))
        assertEquals("1 call", PhoneFormatting.formatRecentFooterCount(listOf(calls[1])))

        assertEquals(
            "Numbers, addresses and a note",
            PhoneFormatting.formatInPeopleSubtitle(phoneCount = 1, emailCount = 0, addressCount = 1, hasNote = true),
        )
        assertEquals(
            "Number",
            PhoneFormatting.formatInPeopleSubtitle(phoneCount = 1, emailCount = 0, addressCount = 0, hasNote = false),
        )
        assertEquals(
            "Numbers and email",
            PhoneFormatting.formatInPeopleSubtitle(phoneCount = 2, emailCount = 1, addressCount = 0, hasNote = false),
        )
    }

    @Test
    fun callerProfileGroupsHistoryAndHandlesWithheldPresentation() {
        val c1 = CallEntry(
            id = 1,
            number = "+44 7700 900 412",
            formattedNumber = "+44 7700 900 412",
            contactName = "Anna Weber",
            contactLabel = "Mobile",
            contactLookupUri = "content://contacts/lookup/anna",
            kind = CallKind.MISSED,
            timestampMillis = ms(13, 20, 2),
            isRead = false,
        )
        val c2 = c1.copy(id = 2, kind = CallKind.INCOMING, timestampMillis = ms(13, 9, 10), durationSeconds = 120, isRead = true)
        val other = CallEntry(3, "", "", presentation = NumberPresentation.RESTRICTED, kind = CallKind.INCOMING, timestampMillis = ms(13, 8, 0))

        val anna = PhoneFormatting.buildCallerProfile(c1, listOf(c1, c2, other), "Numbers, addresses and a note")
        assertEquals("Anna Weber", anna.displayTitle)
        assertFalse(anna.isTitleTabular)
        assertTrue(anna.isKnownContact)
        assertTrue(anna.isDialable)
        assertEquals(2, anna.calls.size)

        val withheld = PhoneFormatting.buildCallerProfile(other, listOf(c1, c2, other))
        assertEquals("Withheld number", withheld.displayTitle)
        assertFalse(withheld.isKnownContact)
        assertFalse(withheld.isDialable)
    }

    @Test
    fun countryIsoPrefersNetworkThenSimThenLocaleAndNeverHardcodesGb() {
        assertEquals("DE", PhoneFormatting.resolveCountryIso("de", "us", "FR"))
        assertEquals("US", PhoneFormatting.resolveCountryIso("", "us", "FR"))
        assertEquals("FR", PhoneFormatting.resolveCountryIso(null, "  ", "fr"))
        assertEquals(null, PhoneFormatting.resolveCountryIso(null, "", ""))
        assertEquals(null, PhoneFormatting.resolveCountryIso("123", "?", "INVALID"))
    }
}
