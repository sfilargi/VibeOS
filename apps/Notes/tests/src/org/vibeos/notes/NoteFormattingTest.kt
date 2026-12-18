/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class NoteFormattingTest {

    private val zone = ZoneId.of("UTC")
    // Sunday 13 December 2026, 21:04 UTC (matching NotesMockup & NoteMockup)
    private val nowMillis = millis(2026, 12, 13, 21, 4)

    private fun millis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun noteOpeningCollapsesLinesWithMiddleDotsAndCountsWords() {
        val note = Note(
            id = 1L,
            text = "Design review\n\n  Bring the printed icon sheet.  \nAsk: does the Ledger need a second page?",
            editedAtMillis = millis(2026, 12, 13, 20, 39),
        )
        assertEquals(
            "Design review · Bring the printed icon sheet. · Ask: does the Ledger need a second page?",
            note.opening,
        )
        assertEquals(15, note.words)
    }

    @Test
    fun blankNoteHasZeroWordsAndEmptyOpening() {
        val note = Note(id = 1L, text = "   \n\t  ", editedAtMillis = nowMillis)
        assertEquals(0, note.words)
        assertEquals("", note.opening)
        assertEquals(true, note.isBlank)
    }

    @Test
    fun sectionGroupingMatchesMockupBucketsAndOrdering() {
        val nTodayLate = Note(1, "Design review", millis(2026, 12, 13, 20, 39))
        val nTodayEarly = Note(2, "Studio", millis(2026, 12, 13, 15, 4))
        val nYesterday = Note(3, "Shopping", millis(2026, 12, 12, 18, 4))
        val nThisWeek = Note(4, "Train", millis(2026, 12, 9, 10, 0))
        val nEarlier = Note(5, "Reading", millis(2026, 12, 2, 12, 0))
        val nBlank = Note(6, "   ", millis(2026, 12, 13, 21, 0))
        val nDeleted = Note(7, "Gone", millis(2026, 12, 13, 20, 0), deletedAtMillis = nowMillis)

        val sections = NoteFormatting.groupBySection(
            notes = listOf(nEarlier, nTodayEarly, nBlank, nDeleted, nThisWeek, nTodayLate, nYesterday),
            nowMillis = nowMillis,
            zone = zone,
        )

        assertEquals(listOf("Today", "Yesterday", "This week", "Earlier"), sections.map { it.title })
        assertEquals(listOf(1L, 2L), sections[0].notes.map { it.id })
        assertEquals(listOf(3L), sections[1].notes.map { it.id })
        assertEquals(listOf(4L), sections[2].notes.map { it.id })
        assertEquals(listOf(5L), sections[3].notes.map { it.id })
    }

    @Test
    fun rowStampsUseClockForTodayAndYesterdayAndShortDateEarlier() {
        assertEquals("20:39", NoteFormatting.rowStamp(millis(2026, 12, 13, 20, 39), nowMillis, zone))
        assertEquals("18:04", NoteFormatting.rowStamp(millis(2026, 12, 12, 18, 4), nowMillis, zone))
        assertEquals("9 Dec", NoteFormatting.rowStamp(millis(2026, 12, 9, 10, 0), nowMillis, zone))
        assertEquals("2 Dec", NoteFormatting.rowStamp(millis(2026, 12, 2, 12, 0), nowMillis, zone))
    }

    @Test
    fun editedStatusMatchesNoteMockupAndPluralisation() {
        assertEquals(
            "Edited today at 20:39  ·  16 words",
            NoteFormatting.editedStatus(millis(2026, 12, 13, 20, 39), 16, nowMillis, zone),
        )
        assertEquals(
            "Edited yesterday at 18:04  ·  1 word",
            NoteFormatting.editedStatus(millis(2026, 12, 12, 18, 4), 1, nowMillis, zone),
        )
        assertEquals(
            "Edited 9 December at 10:00  ·  4 words",
            NoteFormatting.editedStatus(millis(2026, 12, 9, 10, 0), 4, nowMillis, zone),
        )
        assertEquals(
            "New note",
            NoteFormatting.editedStatus(nowMillis, 0, nowMillis, zone, isNewBlank = true),
        )
    }

    @Test
    fun deletedAndEraseCopyFollowsDesignRules() {
        assertNull(NoteFormatting.footerCount(0))
        assertEquals("1 note", NoteFormatting.footerCount(1))
        assertEquals("5 notes", NoteFormatting.footerCount(5))

        assertEquals(
            "Deleted today at 20:14",
            NoteFormatting.deletedStamp(millis(2026, 12, 13, 20, 14), nowMillis, zone),
        )
        assertEquals(
            "Deleted today at 20:14. Kept here until erased.",
            NoteFormatting.deletedDetailStatus(millis(2026, 12, 13, 20, 14), nowMillis, zone),
        )
        assertEquals(
            "Deleted 9 Dec",
            NoteFormatting.deletedStamp(millis(2026, 12, 9, 14, 0), nowMillis, zone),
        )

        assertEquals("1 note, kept until you erase it", NoteFormatting.deletedPageRowState(1))
        assertEquals("3 notes, kept until you erase them", NoteFormatting.deletedPageRowState(3))
        assertEquals("1 note, for good", NoteFormatting.erasePageRowState(1))
        assertEquals("All 3, for good", NoteFormatting.erasePageRowState(3))
        assertEquals("Erase 1 note", NoteFormatting.eraseButtonLabel(1))
        assertEquals("Erase 3 notes", NoteFormatting.eraseButtonLabel(3))
        assertEquals("Back keeps it in Deleted.", NoteFormatting.eraseBackNote(1))
        assertEquals("Back keeps them in Deleted.", NoteFormatting.eraseBackNote(3))
    }

    @Test
    fun sharedTextParserCombinesSubjectAndBodyCleanly() {
        assertNull(SharedTextParser.combine(null, null))
        assertNull(SharedTextParser.combine("  ", "\n"))
        assertEquals("https://example.org", SharedTextParser.combine(null, "  https://example.org  "))
        assertEquals("Archive", SharedTextParser.combine("Archive", null))
        assertEquals(
            "City archive\nhttps://cityarchive.example/map",
            SharedTextParser.combine("City archive", "https://cityarchive.example/map"),
        )
        assertEquals(
            "City archive\nDetails",
            SharedTextParser.combine("City archive", "City archive\nDetails"),
        )
        // CharSequence (e.g. SpannableString / StringBuilder) is accepted without dropping text.
        assertEquals(
            "Title\nBody from web",
            SharedTextParser.combine(StringBuilder("Title"), StringBuilder("Body from web")),
        )
        // Oversized shares are clamped to Note.MAX_TEXT_CHARS to avoid CursorWindow crashes.
        val huge = "a".repeat(Note.MAX_TEXT_CHARS + 10_000)
        assertEquals(Note.MAX_TEXT_CHARS, SharedTextParser.combine(null, huge)?.length)
        assertEquals(Note.MAX_TEXT_CHARS, Note.clampText(huge).length)
    }

    @Test
    fun v5TitleBodySplitCardSnippetChecklistAndDates() {
        val note = Note(
            id = 1L,
            text = "Sunday at Mom’s\nBring the blue dish.\nTrain at 4:12, back by 9.",
            editedAtMillis = nowMillis,
        )
        assertEquals("Sunday at Mom’s", note.title)
        assertEquals("Bring the blue dish.\nTrain at 4:12, back by 9.", note.body)
        assertEquals("Sunday at Mom’s", note.cardTitle)
        assertEquals("Bring the blue dish. Train at 4:12, back by 9.", note.cardSnippet)
        assertEquals(note.text, Note.combineTitleAndBody(note.title, note.body))

        val bodyOnly = Note(id = 2L, text = "\nFirst body line\nSecond body line", editedAtMillis = nowMillis)
        assertEquals("", bodyOnly.title)
        assertEquals("First body line", bodyOnly.cardTitle)
        assertEquals("Second body line", bodyOnly.cardSnippet)

        assertEquals("☐ ", Note.appendChecklistItem(""))
        assertEquals("Bread\n☐ ", Note.appendChecklistItem("Bread"))
        assertEquals("Bread\n☐ ", Note.appendChecklistItem("Bread\n"))

        assertEquals("Today", NoteFormatting.cardDate(millis(2026, 12, 13, 20, 39), nowMillis, zone))
        assertEquals("Yesterday", NoteFormatting.cardDate(millis(2026, 12, 12, 18, 4), nowMillis, zone))
        assertEquals("Dec 10", NoteFormatting.cardDate(millis(2026, 12, 10, 10, 0), nowMillis, zone))

        assertEquals("New note", NoteFormatting.editorTimestamp(nowMillis, nowMillis, zone, isNewBlank = true))
        assertEquals("Edited just now", NoteFormatting.editorTimestamp(nowMillis, nowMillis, zone))
        assertEquals("Edited today at 20:39", NoteFormatting.editorTimestamp(millis(2026, 12, 13, 20, 39), nowMillis, zone))
        assertEquals("Edited yesterday at 18:04", NoteFormatting.editorTimestamp(millis(2026, 12, 12, 18, 4), nowMillis, zone))
        assertEquals("Edited Dec 10 at 10:00", NoteFormatting.editorTimestamp(millis(2026, 12, 10, 10, 0), nowMillis, zone))
    }
}
