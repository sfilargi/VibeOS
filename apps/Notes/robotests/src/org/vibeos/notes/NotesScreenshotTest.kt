/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class NotesScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("UTC")
    // Sunday 13 December 2026, 21:04 UTC (matches NotesMockup & NoteMockup)
    private val nowMillis = millis(2026, 12, 13, 21, 4)

    private fun millis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun sampleNotes(): List<Note> = listOf(
        Note(
            id = 1L,
            text = "Design review\nBring the printed icon sheet.\nAsk: does the Ledger need a second page?",
            editedAtMillis = millis(2026, 12, 13, 20, 39),
        ),
        Note(
            id = 2L,
            text = "Studio\nBrick Lane 91, London E1 6QL\nOpens at 09:00. Buzzer 4, second floor",
            editedAtMillis = millis(2026, 12, 13, 15, 4),
        ),
        Note(
            id = 3L,
            text = "Shopping\nCoffee beans\nRye bread\nLight bulbs, E27, 2700 K\nAA batteries",
            editedAtMillis = millis(2026, 12, 12, 18, 4),
        ),
        Note(
            id = 4L,
            text = "Train\nKing's Cross 07:42 to Cambridge 08:31\nReturn 18:15, platform 9",
            editedAtMillis = millis(2026, 12, 9, 10, 0),
        ),
        Note(
            id = 5L,
            text = "Reading\nLess but Better\nThe Shape of Design\nDesign as Art",
            editedAtMillis = millis(2026, 12, 2, 12, 0),
        ),
    )

    @Test
    fun notesListMatchesStorybookGolden() {
        val notes = sampleNotes()
        screenshotRule.assertMatchesReferenceComposable(
            name = "notes-list",
            expectedContent = StorybookScreens.getValue("notes"),
            actualContent = {
                MockScreen(status = "21:04") {
                    NotesListContent(
                        activeNotes = notes,
                        deletedCount = 0,
                        nowMillis = nowMillis,
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun noteReadScreenMatchesStorybookGolden() {
        val note = sampleNotes().first()
        screenshotRule.assertMatchesReferenceComposable(
            name = "notes-note",
            expectedContent = StorybookScreens.getValue("note"),
            actualContent = {
                MockScreen(status = "21:04") {
                    NoteEditorContent(
                        note = note,
                        nowMillis = nowMillis,
                        zone = zone,
                        writingOverride = false,
                    )
                }
            },
        )
    }

    @Test
    fun writingEmptyDeletedAndEraseStatesRenderAtMacanResolution() {
        val note = sampleNotes().first()
        val deletedNotes = listOf(
            note.copy(id = 10L, deletedAtMillis = millis(2026, 12, 13, 20, 14)),
            sampleNotes()[1].copy(id = 11L, deletedAtMillis = millis(2026, 12, 9, 14, 0)),
            sampleNotes()[2].copy(id = 12L, deletedAtMillis = millis(2026, 12, 2, 9, 30)),
        )

        val writingBmp = screenshotRule.captureScreen("notes-writing") {
            MockScreen(status = "21:04") {
                NoteEditorContent(
                    note = note,
                    nowMillis = nowMillis,
                    zone = zone,
                    writingOverride = true,
                )
            }
        }
        assertEquals(1272, writingBmp.width)
        assertEquals(2800, writingBmp.height)

        val emptyBmp = screenshotRule.captureScreen("notes-empty") {
            MockScreen(status = "21:04") {
                NotesListContent(
                    activeNotes = emptyList(),
                    deletedCount = 0,
                    nowMillis = nowMillis,
                    zone = zone,
                )
            }
        }
        assertEquals(1272, emptyBmp.width)
        assertEquals(2800, emptyBmp.height)

        val deletedListBmp = screenshotRule.captureScreen("notes-deleted") {
            MockScreen(status = "21:04") {
                NotesDeletedContent(
                    deletedNotes = deletedNotes,
                    nowMillis = nowMillis,
                    zone = zone,
                )
            }
        }
        assertEquals(1272, deletedListBmp.width)
        assertEquals(2800, deletedListBmp.height)

        val deletedDetailBmp = screenshotRule.captureScreen("notes-deleted-note") {
            MockScreen(status = "21:04") {
                DeletedNoteDetailContent(
                    note = deletedNotes.first(),
                    nowMillis = nowMillis,
                    zone = zone,
                )
            }
        }
        assertEquals(1272, deletedDetailBmp.width)
        assertEquals(2800, deletedDetailBmp.height)

        val eraseBmp = screenshotRule.captureScreen("notes-erase") {
            MockScreen(status = "21:04") {
                NotesEraseContent(deletedCount = deletedNotes.size)
            }
        }
        assertEquals(1272, eraseBmp.width)
        assertEquals(2800, eraseBmp.height)
    }
}
