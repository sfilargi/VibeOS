/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

import com.vibeos.ui.components.rememberKeyboardState
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class NotesScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("UTC")
    // Dec 14, 2026 so Today / Yesterday / Dec 12 / Dec 10 match NotesList.dc.html.
    private val nowMillis = millis(2026, 12, 14, 14, 10)

    private fun millis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun mockupNotes(): List<Note> = listOf(
        Note(
            id = 1L,
            text = "Sunday at Mom’s\nBring the blue dish. Train at 4:12, back by 9.",
            editedAtMillis = millis(2026, 12, 14, 13, 30),
        ),
        Note(
            id = 2L,
            text = "Design review\nSliders: action vs value. Emergency slider size.",
            editedAtMillis = millis(2026, 12, 14, 10, 0),
        ),
        Note(
            id = 3L,
            text = "Groceries\nLemons, olive oil, feta, bread",
            editedAtMillis = millis(2026, 12, 13, 18, 0),
        ),
        Note(
            id = 4L,
            text = "Gift ideas\nNina — book. Rosa — plant.",
            editedAtMillis = millis(2026, 12, 12, 12, 0),
        ),
        Note(
            id = 5L,
            text = "Ridge trail\n9 AM start, water, snacks",
            editedAtMillis = millis(2026, 12, 10, 9, 0),
        ),
    )

    @Test
    fun captureV5MockupScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()

        if (filter == null || "NotesList" in filter) {
            val notes = mockupNotes()
            val bmp = screenshotRule.captureV5Screen(name = "NotesList", outputDir = outDir) {
                VibeTheme {
                    NotesListContent(
                        activeNotes = notes,
                        deletedCount = 0,
                        nowMillis = nowMillis,
                        zone = zone,
                    )
                }
            }
            assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }

        if (filter == null || "NoteEdit" in filter) {
            val bodyText = "Bring the blue dish.\nTrain at 4:12, back by 9.\nΕυχαριστώ μαμά!"
            val note = Note(
                id = 1L,
                text = "Sunday at Mom’s\n$bodyText",
                editedAtMillis = nowMillis,
            )
            val bmp = screenshotRule.captureV5Screen(name = "NoteEdit", outputDir = outDir) {
                VibeTheme {
                    val kb = rememberKeyboardState(text = bodyText)
                    NoteEditorContent(
                        note = note,
                        nowMillis = nowMillis,
                        zone = zone,
                        embeddedKeyboard = kb,
                    )
                }
            }
            assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }

    @Test
    fun captureNativeV5ScreensAtReferenceResolution() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val notes = mockupNotes()
        val deletedNotes = listOf(
            notes[0].copy(id = 10L, deletedAtMillis = millis(2026, 12, 14, 13, 14)),
            notes[1].copy(id = 11L, deletedAtMillis = millis(2026, 12, 13, 14, 0)),
            notes[2].copy(id = 12L, deletedAtMillis = millis(2026, 12, 10, 9, 30)),
        )

        val captures = listOf<Pair<String, @androidx.compose.runtime.Composable () -> Unit>>(
            "notes-empty" to {
                VibeTheme {
                    NotesListContent(
                        activeNotes = emptyList(),
                        deletedCount = 0,
                        nowMillis = nowMillis,
                        zone = zone,
                    )
                }
            },
            "notes-search" to {
                VibeTheme {
                    NotesSearchContent(
                        activeNotes = notes,
                        nowMillis = nowMillis,
                        zone = zone,
                    )
                }
            },
            "notes-editor-live" to {
                VibeTheme {
                    NoteEditorContent(
                        note = notes.first(),
                        nowMillis = nowMillis,
                        zone = zone,
                    )
                }
            },
            "notes-deleted" to {
                VibeTheme {
                    NotesDeletedContent(
                        deletedNotes = deletedNotes,
                        nowMillis = nowMillis,
                        zone = zone,
                    )
                }
            },
            "notes-deleted-note" to {
                VibeTheme {
                    DeletedNoteDetailContent(
                        note = deletedNotes.first(),
                        nowMillis = nowMillis,
                        zone = zone,
                    )
                }
            },
            "notes-erase" to {
                VibeTheme {
                    NotesEraseContent(deletedCount = deletedNotes.size)
                }
            },
        )

        for ((name, content) in captures) {
            val bmp = screenshotRule.captureScreen(name, content)
            assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }
}
