/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.vibeos.design.StorageMigrations

/**
 * Local-only SQLite database storing active and soft-deleted notes.
 * Deleted notes remain in the table with a non-null `deleted_at` timestamp until
 * the user explicitly completes the 2-step Erase flow (never auto-emptied).
 */
class NotesDatabaseHelper(
    context: Context,
    databaseName: String? = DB_NAME,
) : SQLiteOpenHelper(prepareContext(context, databaseName), databaseName, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_NOTES (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_TEXT TEXT NOT NULL,
                $COL_EDITED_AT INTEGER NOT NULL,
                $COL_DELETED_AT INTEGER NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX idx_notes_active_edited ON $TABLE_NOTES ($COL_DELETED_AT, $COL_EDITED_AT DESC)",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema v1; future migrations will alter in place without dropping user notes.
    }

    companion object {
        const val DB_NAME = "vibe_notes.db"
        // Legacy r36 DB name migrated once to DB_NAME before SQLiteOpenHelper opens it.
        const val LEGACY_DB_NAME = "rams_notes.db"
        const val DB_VERSION = 1

        private fun prepareContext(context: Context, databaseName: String?): Context {
            if (databaseName == DB_NAME) {
                StorageMigrations.migrateSqliteDatabase(context, LEGACY_DB_NAME, DB_NAME)
            }
            return context
        }

        const val TABLE_NOTES = "notes"
        const val COL_ID = "_id"
        const val COL_TEXT = "text"
        const val COL_EDITED_AT = "edited_at"
        const val COL_DELETED_AT = "deleted_at"
    }
}
