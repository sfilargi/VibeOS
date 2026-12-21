/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.vibeos.design.StorageMigrations

/**
 * Local SQLite store for soft-deleted call histories (`vibe_phone_deleted.db`).
 *
 * Follows VibeOS Delete & Erase rules (13-delete-and-erase.md):
 * - 1-step Delete moves a caller's calls here and removes them from CallLog.Calls.
 * - Entries stay here indefinitely (never auto-emptied).
 * - Put back restores every call back into CallLog.Calls.
 * - 2-step Erase clears this store permanently.
 */
class PhoneDeletedStore(context: Context) :
    SQLiteOpenHelper(prepareContext(context), DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_BATCHES (
                batch_id INTEGER PRIMARY KEY AUTOINCREMENT,
                caller_name TEXT NOT NULL,
                formatted_number TEXT NOT NULL,
                is_number INTEGER NOT NULL,
                deleted_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_CALLS (
                row_id INTEGER PRIMARY KEY AUTOINCREMENT,
                batch_id INTEGER NOT NULL,
                orig_id INTEGER NOT NULL,
                number TEXT NOT NULL,
                formatted_number TEXT NOT NULL,
                presentation TEXT NOT NULL,
                contact_name TEXT,
                contact_label TEXT,
                contact_lookup_uri TEXT,
                kind TEXT NOT NULL,
                timestamp_ms INTEGER NOT NULL,
                duration_s INTEGER NOT NULL,
                is_read INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_deleted_calls_batch ON $TABLE_CALLS(batch_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun saveDeletedBatch(caller: CallerProfile, deletedAtMillis: Long): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val batchValues = ContentValues().apply {
                put("caller_name", caller.displayTitle)
                put("formatted_number", caller.formattedNumber)
                put("is_number", if (caller.isTitleTabular) 1 else 0)
                put("deleted_at", deletedAtMillis)
            }
            val batchId = db.insertOrThrow(TABLE_BATCHES, null, batchValues)
            for (call in caller.calls) {
                val callValues = ContentValues().apply {
                    put("batch_id", batchId)
                    put("orig_id", call.id)
                    put("number", call.number)
                    put("formatted_number", call.formattedNumber)
                    put("presentation", call.presentation.name)
                    put("contact_name", call.contactName)
                    put("contact_label", call.contactLabel)
                    put("contact_lookup_uri", call.contactLookupUri)
                    put("kind", call.kind.name)
                    put("timestamp_ms", call.timestampMillis)
                    put("duration_s", call.durationSeconds)
                    put("is_read", if (call.isRead) 1 else 0)
                }
                db.insertOrThrow(TABLE_CALLS, null, callValues)
            }
            db.setTransactionSuccessful()
            return batchId
        } finally {
            db.endTransaction()
        }
    }

    fun loadBatches(): List<DeletedCallBatch> {
        val db = readableDatabase
        val batches = mutableListOf<DeletedCallBatch>()
        db.query(
            TABLE_BATCHES,
            arrayOf("batch_id", "caller_name", "formatted_number", "is_number", "deleted_at"),
            null,
            null,
            null,
            null,
            "deleted_at DESC, batch_id DESC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val batchId = cursor.getLong(0)
                val calls = loadCallsForBatch(db, batchId)
                if (calls.isNotEmpty()) {
                    batches.add(
                        DeletedCallBatch(
                            batchId = batchId,
                            callerName = cursor.getString(1),
                            formattedNumber = cursor.getString(2),
                            isNumber = cursor.getInt(3) != 0,
                            deletedAtMillis = cursor.getLong(4),
                            calls = calls,
                        ),
                    )
                }
            }
        }
        return batches
    }

    fun getBatch(batchId: Long): DeletedCallBatch? = loadBatchLocked(readableDatabase, batchId)

    fun removeBatch(batchId: Long): DeletedCallBatch? {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val batch = loadBatchLocked(db, batchId) ?: return null
            db.delete(TABLE_CALLS, "batch_id = ?", arrayOf(batchId.toString()))
            db.delete(TABLE_BATCHES, "batch_id = ?", arrayOf(batchId.toString()))
            db.setTransactionSuccessful()
            return batch
        } finally {
            db.endTransaction()
        }
    }

    private fun loadBatchLocked(db: SQLiteDatabase, batchId: Long): DeletedCallBatch? {
        db.query(
            TABLE_BATCHES,
            arrayOf("batch_id", "caller_name", "formatted_number", "is_number", "deleted_at"),
            "batch_id = ?",
            arrayOf(batchId.toString()),
            null,
            null,
            null,
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val calls = loadCallsForBatch(db, batchId)
            if (calls.isEmpty()) return null
            return DeletedCallBatch(
                batchId = cursor.getLong(0),
                callerName = cursor.getString(1),
                formattedNumber = cursor.getString(2),
                isNumber = cursor.getInt(3) != 0,
                deletedAtMillis = cursor.getLong(4),
                calls = calls,
            )
        }
    }

    fun eraseAll() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_CALLS, null, null)
            db.delete(TABLE_BATCHES, null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun loadCallsForBatch(db: SQLiteDatabase, batchId: Long): List<CallEntry> {
        val result = mutableListOf<CallEntry>()
        db.query(
            TABLE_CALLS,
            arrayOf(
                "orig_id",
                "number",
                "formatted_number",
                "presentation",
                "contact_name",
                "contact_label",
                "contact_lookup_uri",
                "kind",
                "timestamp_ms",
                "duration_s",
                "is_read",
            ),
            "batch_id = ?",
            arrayOf(batchId.toString()),
            null,
            null,
            "timestamp_ms DESC",
        ).use { c ->
            while (c.moveToNext()) {
                val pres = runCatching { NumberPresentation.valueOf(c.getString(3)) }
                    .getOrDefault(NumberPresentation.ALLOWED)
                val kind = runCatching { CallKind.valueOf(c.getString(7)) }
                    .getOrDefault(CallKind.INCOMING)
                result.add(
                    CallEntry(
                        id = c.getLong(0),
                        number = c.getString(1),
                        formattedNumber = c.getString(2),
                        presentation = pres,
                        contactName = c.getString(4),
                        contactLabel = c.getString(5),
                        contactLookupUri = c.getString(6),
                        kind = kind,
                        timestampMillis = c.getLong(8),
                        durationSeconds = c.getLong(9),
                        isRead = c.getInt(10) != 0,
                    ),
                )
            }
        }
        return result
    }

    companion object {
        const val DB_NAME = "vibe_phone_deleted.db"
        // Legacy r36 DB name migrated once to DB_NAME before SQLiteOpenHelper opens it.
        const val LEGACY_DB_NAME = "rams_phone_deleted.db"
        private const val DB_VERSION = 1
        private const val TABLE_BATCHES = "deleted_batches"
        private const val TABLE_CALLS = "deleted_calls"

        private fun prepareContext(context: Context): Context {
            val appCtx = context.applicationContext
            StorageMigrations.migrateSqliteDatabase(appCtx, LEGACY_DB_NAME, DB_NAME)
            return appCtx
        }
    }
}
