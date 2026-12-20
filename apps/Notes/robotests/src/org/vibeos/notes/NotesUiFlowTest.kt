/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

import android.content.Context
import android.content.Intent
import android.text.SpannableString
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.theme.VibeTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime
import androidx.compose.ui.test.assertIsNotFocused

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class NotesUiFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val zone = ZoneId.of("UTC")
    private var nowMillis = ZonedDateTime.of(2026, 12, 13, 21, 4, 0, 0, zone).toInstant().toEpochMilli()
    private val dbName = "test_rams_notes_ui.db"
    private lateinit var repo: NotesRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(dbName)
        context.deleteDatabase(NotesRepository.DEFAULT_DB_NAME)
        repo = NotesRepository(context, databaseName = dbName, clock = { nowMillis })
    }

    @After
    fun tearDown() {
        repo.close()
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(dbName)
        context.deleteDatabase(NotesRepository.DEFAULT_DB_NAME)
    }

    @Test
    fun fullNoteCreateSearchChecklistShareDeletePutBackAndTwoStepEraseFlow() {
        var route by mutableStateOf<NotesRoute>(NotesRoute.List)
        val sharedPayloads = mutableListOf<String>()
        composeRule.setContent {
            val active by repo.activeNotes.collectAsState()
            val deleted by repo.deletedNotes.collectAsState()
            VibeTheme {
                NotesApp(
                    activeNotes = active,
                    deletedNotes = deleted,
                    route = route,
                    nowMillis = nowMillis,
                    zone = zone,
                    onRouteChange = { route = it },
                    onCreateNote = { text, onCreated ->
                        val created = repo.createNote(text)
                        onCreated(created.id)
                    },
                    onUpdateNote = { id, text -> repo.updateNote(id, text) },
                    onSoftDelete = { id -> repo.softDelete(id) },
                    onPutBack = { id -> repo.putBack(id) },
                    onEraseAllDeleted = { repo.eraseAllDeleted() },
                    onShareNote = { sharedPayloads.add(it) },
                    onCloseApp = {},
                )
            }
        }

        // Empty state shown initially.
        composeRule.onNodeWithText("No notes.").assertIsDisplayed()

        // Open New note, immediately go Back -> blank note is discarded.
        composeRule.onNodeWithText("New note").performClick()
        composeRule.onNodeWithContentDescription("Note text").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("No notes.").assertIsDisplayed()
        assertTrue(repo.activeNotes.value.isEmpty())
        assertTrue(repo.deletedNotes.value.isEmpty())

        // Create a real note in its one text field (no title field, no "Edited" line: owner
        // 2026-12-19), add a checklist item from More options, share, then go Back.
        composeRule.onNodeWithText("New note").performClick()
        composeRule.onNodeWithContentDescription("Note title").assertDoesNotExist()
        composeRule.onNodeWithText("Edited", substring = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Note text").performTextInput("Studio keys")
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithContentDescription("Add checklist").performClick()
        composeRule.onNodeWithContentDescription("Note text").performTextInput("Buzzer 4")
        composeRule.onNodeWithContentDescription("Share").performClick()
        assertEquals(listOf("Studio keys\n☐ Buzzer 4"), sharedPayloads)

        // The tick is Done: it saves the note and stops editing (no checklist item added).
        composeRule.onNodeWithContentDescription("Done").performClick()
        composeRule.onNodeWithContentDescription("Note text").assertIsNotFocused()
        assertEquals("Studio keys\n☐ Buzzer 4", repo.activeNotes.value.single().text)
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Studio keys").assertIsDisplayed()
        composeRule.onNodeWithText("Today").assertIsDisplayed()

        // Search filters notes live and opens matching note.
        composeRule.onNodeWithContentDescription("Search notes").performClick()
        composeRule.onNodeWithContentDescription("Search notes").performTextInput("Buzzer")
        composeRule.onNodeWithText("1 result").assertIsDisplayed()
        composeRule.onNodeWithText("Studio keys").performClick()

        // Open More options -> 1-step Delete -> moves to Deleted.
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.onNodeWithText("No notes.").assertIsDisplayed()
        composeRule.onAllNodesWithText("Deleted")[1].assertIsDisplayed()
        assertEquals(1, repo.deletedNotes.value.size)

        // Open Deleted -> open note -> Put back -> returns to active list.
        composeRule.onNodeWithText("1 note, kept until you erase it").performClick()
        composeRule.onNodeWithText("Studio keys").performClick()
        composeRule.onNodeWithText("Put back").performClick()
        composeRule.onNodeWithText("Studio keys").assertIsDisplayed()
        assertTrue(repo.deletedNotes.value.isEmpty())

        // Delete again -> 2-step Erase -> permanently removed.
        composeRule.onNodeWithText("Studio keys").performClick()
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.onNodeWithText("1 note, kept until you erase it").performClick()
        composeRule.onNodeWithText("Erase deleted notes").performClick()
        composeRule.onNodeWithText("Erase 1 note").performClick()
        composeRule.onNodeWithText("No notes.").assertIsDisplayed()
        assertTrue(repo.activeNotes.value.isEmpty())
        assertTrue(repo.deletedNotes.value.isEmpty())
    }

    @Test
    fun clearingExistingNoteAndPressingBackSoftDeletesInsteadOfHardDeleting() {
        val existing = repo.createNote("Keep my draft")
        var route by mutableStateOf<NotesRoute>(NotesRoute.Editor(existing.id))
        composeRule.setContent {
            val active by repo.activeNotes.collectAsState()
            val deleted by repo.deletedNotes.collectAsState()
            VibeTheme {
                NotesApp(
                    activeNotes = active,
                    deletedNotes = deleted,
                    route = route,
                    nowMillis = nowMillis,
                    zone = zone,
                    onRouteChange = { route = it },
                    onCreateNote = { text, onCreated -> onCreated(repo.createNote(text).id) },
                    onUpdateNote = { id, text -> repo.updateNote(id, text) },
                    onSoftDelete = { id -> repo.softDelete(id) },
                    onPutBack = { id -> repo.putBack(id) },
                    onEraseAllDeleted = { repo.eraseAllDeleted() },
                    onCloseApp = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Note text").performTextClearance()
        composeRule.onNodeWithContentDescription("Back").performClick()

        assertTrue(repo.activeNotes.value.isEmpty())
        assertEquals(1, repo.deletedNotes.value.size)
        assertEquals("Keep my draft", repo.deletedNotes.value.single().text)
    }

    @Test
    fun actionSendPlainTextAndCharSequenceCreatesAndPersistsNote() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, SpannableString("City archive"))
            putExtra(Intent.EXTRA_TEXT, SpannableString("https://cityarchive.example/map"))
        }
        val controller = Robolectric.buildActivity(NotesActivity::class.java, intent).setup()
        try {
            val activity = controller.get()
            activity.awaitPendingIoForTest()
            val saved = activity.repository.activeNotes.value
            assertEquals(1, saved.size)
            assertEquals("City archive\nhttps://cityarchive.example/map", saved.single().text)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
