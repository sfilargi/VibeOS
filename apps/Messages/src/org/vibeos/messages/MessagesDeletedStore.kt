/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Local SQLite metadata store for RamsMessages:
 *  1. Soft-deleted conversation threads (kept until the user taps "Put back" or runs 2-step Erase).
 *  2. Honest per-message delivery state overrides ("Waiting for connection", "Sending",
 *     "Sent", "Delivered", "Read", "Not sent") persisted across restarts.
 *  3. Queued offline SMS messages waiting for flight mode / cellular connection to recover.
 */
class MessagesDeletedStore(
    context: Context,
    dbName: String = DB_NAME,
) : SQLiteOpenHelper(context, dbName, null, DB_VERSION) {

    data class DeletedThreadRecord(
        val threadId: Long,
        val address: String,
        val displayName: String,
        val isAutomated: Boolean,
        val snippet: String,
        val deletedAtMillis: Long,
        val lastMessageMillis: Long,
    )

    data class DeliveryStatusRecord(
        val messageKey: String,
        val state: DeliveryState,
        val statusTimeMillis: Long?,
    )

    data class PendingSmsRecord(
        val smsId: Long,
        val threadId: Long,
        val address: String,
        val body: String,
        val createdAtMillis: Long,
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_DELETED (
                thread_id INTEGER PRIMARY KEY,
                address TEXT NOT NULL,
                display_name TEXT NOT NULL,
                is_automated INTEGER NOT NULL DEFAULT 0,
                snippet TEXT NOT NULL DEFAULT '',
                deleted_at_millis INTEGER NOT NULL,
                last_message_millis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_STATUS (
                message_key TEXT PRIMARY KEY,
                state TEXT NOT NULL,
                status_time_millis INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_PENDING (
                sms_id INTEGER PRIMARY KEY,
                thread_id INTEGER NOT NULL,
                address TEXT NOT NULL,
                body TEXT NOT NULL,
                created_at_millis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 initial schema
    }

    fun markThreadDeleted(record: DeletedThreadRecord) {
        val values = ContentValues().apply {
            put("thread_id", record.threadId)
            put("address", record.address)
            put("display_name", record.displayName)
            put("is_automated", if (record.isAutomated) 1 else 0)
            put("snippet", record.snippet)
            put("deleted_at_millis", record.deletedAtMillis)
            put("last_message_millis", record.lastMessageMillis)
        }
        writableDatabase.insertWithOnConflict(
            TABLE_DELETED,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun restoreThread(threadId: Long): Boolean {
        return writableDatabase.delete(TABLE_DELETED, "thread_id = ?", arrayOf(threadId.toString())) > 0
    }

    fun getDeletedThreadIds(): Set<Long> {
        val ids = LinkedHashSet<Long>()
        readableDatabase.query(
            TABLE_DELETED,
            arrayOf("thread_id"),
            null,
            null,
            null,
            null,
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                ids.add(cursor.getLong(0))
            }
        }
        return ids
    }

    fun getDeletedThreads(): List<DeletedThreadRecord> {
        val list = mutableListOf<DeletedThreadRecord>()
        readableDatabase.query(
            TABLE_DELETED,
            arrayOf(
                "thread_id",
                "address",
                "display_name",
                "is_automated",
                "snippet",
                "deleted_at_millis",
                "last_message_millis",
            ),
            null,
            null,
            null,
            null,
            "deleted_at_millis DESC",
        ).use { c ->
            while (c.moveToNext()) {
                list += DeletedThreadRecord(
                    threadId = c.getLong(0),
                    address = c.getString(1),
                    displayName = c.getString(2),
                    isAutomated = c.getInt(3) != 0,
                    snippet = c.getString(4),
                    deletedAtMillis = c.getLong(5),
                    lastMessageMillis = c.getLong(6),
                )
            }
        }
        return list
    }

    fun clearAllDeleted(): List<Long> {
        val ids = getDeletedThreadIds().toList()
        writableDatabase.delete(TABLE_DELETED, null, null)
        return ids
    }

    fun putDeliveryStatus(messageKey: String, state: DeliveryState, statusTimeMillis: Long? = null) {
        val values = ContentValues().apply {
            put("message_key", messageKey)
            put("state", state.name)
            if (statusTimeMillis != null) {
                put("status_time_millis", statusTimeMillis)
            } else {
                putNull("status_time_millis")
            }
        }
        writableDatabase.insertWithOnConflict(
            TABLE_STATUS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun getAllDeliveryStatuses(): Map<String, DeliveryStatusRecord> {
        val map = HashMap<String, DeliveryStatusRecord>()
        readableDatabase.query(
            TABLE_STATUS,
            arrayOf("message_key", "state", "status_time_millis"),
            null,
            null,
            null,
            null,
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val key = c.getString(0)
                val state = runCatching { DeliveryState.valueOf(c.getString(1)) }.getOrNull() ?: continue
                val time = if (c.isNull(2)) null else c.getLong(2)
                map[key] = DeliveryStatusRecord(key, state, time)
            }
        }
        return map
    }

    fun enqueuePendingSms(record: PendingSmsRecord) {
        val values = ContentValues().apply {
            put("sms_id", record.smsId)
            put("thread_id", record.threadId)
            put("address", record.address)
            put("body", record.body)
            put("created_at_millis", record.createdAtMillis)
        }
        writableDatabase.insertWithOnConflict(
            TABLE_PENDING,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun getPendingSms(): List<PendingSmsRecord> {
        val out = mutableListOf<PendingSmsRecord>()
        readableDatabase.query(
            TABLE_PENDING,
            arrayOf("sms_id", "thread_id", "address", "body", "created_at_millis"),
            null,
            null,
            null,
            null,
            "created_at_millis ASC",
        ).use { c ->
            while (c.moveToNext()) {
                out += PendingSmsRecord(
                    smsId = c.getLong(0),
                    threadId = c.getLong(1),
                    address = c.getString(2),
                    body = c.getString(3),
                    createdAtMillis = c.getLong(4),
                )
            }
        }
        return out
    }

    fun removePendingSms(smsId: Long) {
        writableDatabase.delete(TABLE_PENDING, "sms_id = ?", arrayOf(smsId.toString()))
    }

    companion object {
        const val DB_NAME = "rams_messages_deleted.db"
        private const val DB_VERSION = 1
        private const val TABLE_DELETED = "deleted_threads"
        private const val TABLE_STATUS = "delivery_status"
        private const val TABLE_PENDING = "pending_sms"

        fun smsKey(smsId: Long): String = "sms:$smsId"
        fun mmsKey(mmsId: Long): String = "mms:$mmsId"
    }
}
