/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.vibeos.notes.NotesDatabaseHelper.Companion.COL_DELETED_AT
import org.vibeos.notes.NotesDatabaseHelper.Companion.COL_EDITED_AT
import org.vibeos.notes.NotesDatabaseHelper.Companion.COL_ID
import org.vibeos.notes.NotesDatabaseHelper.Companion.COL_TEXT
import org.vibeos.notes.NotesDatabaseHelper.Companion.TABLE_NOTES

/**
 * SQLite-backed repository for VibeNotes.
 *
 * Guarantees:
 *  - Active notes are ordered newest-edited first.
 *  - Soft-deleted notes are ordered newest-deleted first and never auto-purged.
 *  - Empty new notes are discarded cleanly on Back without entering Deleted.
 */
class NotesRepository(
    context: Context,
    databaseName: String? = NotesDatabaseHelper.DB_NAME,
    private val clock: () -> Long = { System.currentTimeMillis() },
    preload: Boolean = true,
) {
    private val helper = NotesDatabaseHelper(context.applicationContext, databaseName)

    private val _activeNotes = MutableStateFlow<List<Note>>(emptyList())
    val activeNotes: StateFlow<List<Note>> = _activeNotes.asStateFlow()

    private val _deletedNotes = MutableStateFlow<List<Note>>(emptyList())
    val deletedNotes: StateFlow<List<Note>> = _deletedNotes.asStateFlow()

    init {
        if (preload) {
            refresh()
        }
    }

    fun refresh() {
        val db = helper.readableDatabase
        _activeNotes.value = queryNotes(
            db = db,
            selection = "$COL_DELETED_AT IS NULL",
            orderBy = "$COL_EDITED_AT DESC, $COL_ID DESC",
        )
        _deletedNotes.value = queryNotes(
            db = db,
            selection = "$COL_DELETED_AT IS NOT NULL",
            orderBy = "$COL_DELETED_AT DESC, $COL_ID DESC",
        )
    }

    fun findById(id: Long): Note? {
        val db = helper.readableDatabase
        return queryNotes(
            db = db,
            selection = "$COL_ID = ?",
            selectionArgs = arrayOf(id.toString()),
            orderBy = null,
        ).firstOrNull()
    }

    /** Creates a new note and returns it. Text is bounded to [Note.MAX_TEXT_CHARS]. */
    fun createNote(initialText: String = ""): Note {
        val clamped = Note.clampText(initialText)
        val now = clock()
        val values = ContentValues().apply {
            put(COL_TEXT, clamped)
            put(COL_EDITED_AT, now)
            putNull(COL_DELETED_AT)
        }
        val id = helper.writableDatabase.insertOrThrow(TABLE_NOTES, null, values)
        val created = Note(id = id, text = clamped, editedAtMillis = now, deletedAtMillis = null)
        _activeNotes.value = (listOf(created) + _activeNotes.value.filterNot { it.id == id })
            .sortedWith(compareByDescending<Note> { it.editedAtMillis }.thenByDescending { it.id })
        return created
    }

    /** Updates an active note's text and refreshes its edited timestamp without full-table rescans. */
    fun updateNote(id: Long, text: String): Note? {
        val clamped = Note.clampText(text)
        val now = clock()
        val values = ContentValues().apply {
            put(COL_TEXT, clamped)
            put(COL_EDITED_AT, now)
        }
        val rows = helper.writableDatabase.update(
            TABLE_NOTES,
            values,
            "$COL_ID = ? AND $COL_DELETED_AT IS NULL",
            arrayOf(id.toString()),
        )
        if (rows == 0) return null
        val updated = Note(id = id, text = clamped, editedAtMillis = now, deletedAtMillis = null)
        _activeNotes.value = (listOf(updated) + _activeNotes.value.filterNot { it.id == id })
            .sortedWith(compareByDescending<Note> { it.editedAtMillis }.thenByDescending { it.id })
        return updated
    }

    /**
     * Discards a blank active note on Back so opening "New note" and backing out
     * leaves nothing in Notes or Deleted. Returns true if the note was discarded.
     */
    fun discardIfEmpty(id: Long): Boolean {
        val note = findById(id) ?: return false
        if (note.isDeleted || !note.isBlank) return false
        val removed = helper.writableDatabase.delete(
            TABLE_NOTES,
            "$COL_ID = ? AND $COL_DELETED_AT IS NULL",
            arrayOf(id.toString()),
        )
        if (removed > 0) refresh()
        return removed > 0
    }

    /** 1-step reversible soft Delete: moves the note into Deleted. */
    fun softDelete(id: Long): Boolean {
        val note = findById(id) ?: return false
        if (note.isBlank) {
            return discardIfEmpty(id)
        }
        val now = clock()
        val values = ContentValues().apply {
            put(COL_DELETED_AT, now)
        }
        val rows = helper.writableDatabase.update(
            TABLE_NOTES,
            values,
            "$COL_ID = ? AND $COL_DELETED_AT IS NULL",
            arrayOf(id.toString()),
        )
        if (rows > 0) refresh()
        return rows > 0
    }

    /** Restores a soft-deleted note back to Notes as it was. */
    fun putBack(id: Long): Boolean {
        val values = ContentValues().apply {
            putNull(COL_DELETED_AT)
        }
        val rows = helper.writableDatabase.update(
            TABLE_NOTES,
            values,
            "$COL_ID = ? AND $COL_DELETED_AT IS NOT NULL",
            arrayOf(id.toString()),
        )
        if (rows > 0) refresh()
        return rows > 0
    }

    /** 2-step permanent Erase: permanently removes all notes currently in Deleted. */
    fun eraseAllDeleted(): Int {
        val removed = helper.writableDatabase.delete(
            TABLE_NOTES,
            "$COL_DELETED_AT IS NOT NULL",
            null,
        )
        if (removed > 0) refresh()
        return removed
    }

    fun close() {
        helper.close()
    }

    private fun queryNotes(
        db: android.database.sqlite.SQLiteDatabase,
        selection: String?,
        selectionArgs: Array<String>? = null,
        orderBy: String?,
    ): List<Note> {
        val result = mutableListOf<Note>()
        db.query(
            TABLE_NOTES,
            arrayOf(COL_ID, "substr($COL_TEXT, 1, ${Note.MAX_TEXT_CHARS})", COL_EDITED_AT, COL_DELETED_AT),
            selection,
            selectionArgs,
            null,
            null,
            orderBy,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toNote())
            }
        }
        return result
    }

    private fun Cursor.toNote(): Note = Note(
        id = getLong(0),
        text = getString(1),
        editedAtMillis = getLong(2),
        deletedAtMillis = if (isNull(3)) null else getLong(3),
    )

    companion object {
        const val DEFAULT_DB_NAME = NotesDatabaseHelper.DB_NAME
    }
}
