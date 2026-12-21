/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NotesRepositoryTest {

    private var clockMillis = 1_765_660_800_000L
    private lateinit var repo: NotesRepository
    private val dbName = "test_vibe_notes.db"

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase(dbName)
        repo = NotesRepository(context, databaseName = dbName, clock = { clockMillis })
    }

    @After
    fun tearDown() {
        repo.close()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase(dbName)
    }

    @Test
    fun createUpdateAndOrderNewestEditedFirst() {
        val first = repo.createNote("First note")
        clockMillis += 60_000L
        val second = repo.createNote("Second note")

        assertEquals(listOf(second.id, first.id), repo.activeNotes.value.map { it.id })

        clockMillis += 60_000L
        val updated = repo.updateNote(first.id, "First note edited")
        assertNotNull(updated)
        assertEquals(listOf(first.id, second.id), repo.activeNotes.value.map { it.id })
        assertEquals("First note edited", repo.findById(first.id)?.text)
    }

    @Test
    fun emptyNewNoteIsDiscardedOnBackWithoutEnteringDeleted() {
        val blank = repo.createNote("")
        assertEquals(1, repo.activeNotes.value.size)

        assertTrue(repo.discardIfEmpty(blank.id))
        assertTrue(repo.activeNotes.value.isEmpty())
        assertTrue(repo.deletedNotes.value.isEmpty())
        assertNull(repo.findById(blank.id))
    }

    @Test
    fun whitespaceOnlyNoteIsDiscardedOnBack() {
        val blank = repo.createNote("   \n\t  ")
        assertTrue(repo.discardIfEmpty(blank.id))
        assertTrue(repo.activeNotes.value.isEmpty())
        assertTrue(repo.deletedNotes.value.isEmpty())
    }

    @Test
    fun nonEmptyNoteIsNotDiscardedOnBack() {
        val note = repo.createNote("Keep this")
        assertFalse(repo.discardIfEmpty(note.id))
        assertEquals(1, repo.activeNotes.value.size)
    }

    @Test
    fun softDeletePutBackAndTwoStepEraseLifecycle() {
        val a = repo.createNote("Alpha")
        clockMillis += 1_000L
        val b = repo.createNote("Beta")
        clockMillis += 1_000L
        val c = repo.createNote("Gamma")

        // 1-step Delete moves Alpha and Beta to Deleted, newest-deleted first.
        clockMillis += 5_000L
        assertTrue(repo.softDelete(a.id))
        clockMillis += 5_000L
        assertTrue(repo.softDelete(b.id))

        assertEquals(listOf(c.id), repo.activeNotes.value.map { it.id })
        assertEquals(listOf(b.id, a.id), repo.deletedNotes.value.map { it.id })

        // Put back restores Alpha as it was.
        assertTrue(repo.putBack(a.id))
        assertEquals(listOf(c.id, a.id), repo.activeNotes.value.map { it.id })
        assertEquals(listOf(b.id), repo.deletedNotes.value.map { it.id })
        assertEquals("Alpha", repo.findById(a.id)?.text)
        assertNull(repo.findById(a.id)?.deletedAtMillis)

        // Erase permanently removes only Deleted notes, leaving active notes untouched.
        assertEquals(1, repo.eraseAllDeleted())
        assertTrue(repo.deletedNotes.value.isEmpty())
        assertNull(repo.findById(b.id))
        assertEquals(listOf(c.id, a.id), repo.activeNotes.value.map { it.id })
    }

    @Test
    fun notesPersistAcrossDatabaseReopen() {
        val active = repo.createNote("Persisted active")
        clockMillis += 1_000L
        val deleted = repo.createNote("Persisted deleted")
        clockMillis += 1_000L
        repo.softDelete(deleted.id)
        repo.close()

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        repo = NotesRepository(context, databaseName = dbName, clock = { clockMillis })
        assertEquals(listOf(active.id), repo.activeNotes.value.map { it.id })
        assertEquals("Persisted active", repo.activeNotes.value.single().text)
        assertEquals(listOf(deleted.id), repo.deletedNotes.value.map { it.id })
        assertEquals("Persisted deleted", repo.deletedNotes.value.single().text)
    }

    @Test
    fun legacyNotesDb_migratesOnceAndIsIdempotent() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        ctx.deleteDatabase(NotesDatabaseHelper.DB_NAME)
        val legacyFile = ctx.getDatabasePath(NotesDatabaseHelper.LEGACY_DB_NAME)
        legacyFile.parentFile?.mkdirs()
        NotesDatabaseHelper(ctx, NotesDatabaseHelper.LEGACY_DB_NAME).use { helper ->
            helper.writableDatabase.execSQL(
                "INSERT INTO ${NotesDatabaseHelper.TABLE_NOTES} (${NotesDatabaseHelper.COL_TEXT}, ${NotesDatabaseHelper.COL_EDITED_AT}) VALUES ('Legacy note', 1000)",
            )
        }
        assertTrue(legacyFile.exists())
        val migratedRepo = NotesRepository(ctx, databaseName = NotesDatabaseHelper.DB_NAME)
        try {
            assertEquals(listOf("Legacy note"), migratedRepo.activeNotes.value.map { it.text })
            assertFalse(legacyFile.exists())
            assertTrue(ctx.getDatabasePath(NotesDatabaseHelper.DB_NAME).exists())
        } finally {
            migratedRepo.close()
        }
    }
}
