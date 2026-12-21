/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.vibeos.design.StorageMigrations

/**
 * Lightweight local SQLite store recording the exact timestamp (`deleted_at_millis`) when a
 * MediaStore item was moved to Deleted, so VibePhotos can group deleted items by deletion day
 * and display "Deleted today at 20:14. Kept here for 30 days." accurately.
 */
class PhotosDeletedMetaStore(context: Context) : SQLiteOpenHelper(
    prepareContext(context),
    DB_NAME,
    null,
    DB_VERSION,
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_DELETED (
                $COL_MEDIA_ID INTEGER PRIMARY KEY,
                $COL_DELETED_AT INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun recordDeleted(mediaIds: Collection<Long>, deletedAtMillis: Long) {
        if (mediaIds.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (id in mediaIds) {
                val cv = ContentValues().apply {
                    put(COL_MEDIA_ID, id)
                    put(COL_DELETED_AT, deletedAtMillis)
                }
                db.insertWithOnConflict(TABLE_DELETED, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun remove(mediaIds: Collection<Long>) {
        if (mediaIds.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (id in mediaIds) {
                db.delete(TABLE_DELETED, "$COL_MEDIA_ID = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun clearAll() {
        writableDatabase.delete(TABLE_DELETED, null, null)
    }

    fun loadAll(): Map<Long, Long> {
        val result = HashMap<Long, Long>()
        readableDatabase.query(
            TABLE_DELETED,
            arrayOf(COL_MEDIA_ID, COL_DELETED_AT),
            null,
            null,
            null,
            null,
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result[cursor.getLong(0)] = cursor.getLong(1)
            }
        }
        return result
    }

    companion object {
        const val DB_NAME = "vibe_photos_deleted_meta.db"
        // Legacy r36 DB name migrated once to DB_NAME before SQLiteOpenHelper opens it.
        const val LEGACY_DB_NAME = "rams_photos_deleted_meta.db"
        private const val DB_VERSION = 1
        private const val TABLE_DELETED = "deleted_meta"
        private const val COL_MEDIA_ID = "media_id"
        private const val COL_DELETED_AT = "deleted_at_millis"

        private fun prepareContext(context: Context): Context {
            val appCtx = context.applicationContext
            StorageMigrations.migrateSqliteDatabase(appCtx, LEGACY_DB_NAME, DB_NAME)
            return appCtx
        }
    }
}
