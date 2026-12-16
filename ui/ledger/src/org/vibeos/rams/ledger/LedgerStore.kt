/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Credential-Encrypted (CE) SQLite implementation of [LedgerBackingStore].
 * Must only be constructed after `UserManager.isUserUnlocked == true`.
 */
class SqliteLedgerBackingStore(
    context: Context,
    dbName: String = DATABASE_NAME,
) : SQLiteOpenHelper(context, dbName, null, DATABASE_VERSION), LedgerBackingStore {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_ENTRIES (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_NOTIFICATION_KEY TEXT NOT NULL UNIQUE,
                $COL_BUCKET TEXT NOT NULL,
                $COL_FROM_NAME TEXT NOT NULL,
                $COL_KEPT_IN TEXT,
                $COL_TARGET_APP TEXT,
                $COL_TARGET_SUBTITLE TEXT,
                $COL_TEXT TEXT NOT NULL,
                $COL_POSTED_AT INTEGER NOT NULL,
                $COL_IS_NEW INTEGER NOT NULL DEFAULT 1,
                $COL_IS_AUTOMATED INTEGER NOT NULL DEFAULT 0,
                $COL_PACKAGE_NAME TEXT NOT NULL,
                $COL_UID INTEGER NOT NULL DEFAULT -1,
                $COL_SENDER_KEY TEXT,
                $COL_CONTROL_SCOPE TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX idx_entries_bucket_time ON $TABLE_ENTRIES ($COL_BUCKET, $COL_POSTED_AT DESC, $COL_ID DESC)",
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_MUTED_SENDERS (
                $COL_SENDER_KEY TEXT PRIMARY KEY,
                $COL_MUTED_AT INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema v1 initial release.
    }

    override fun upsertEntry(entry: LedgerEntry): Long {
        val db = writableDatabase
        val existing = queryByNotificationKey(db, entry.notificationKey)
        if (existing != null) {
            val contentChanged = existing.text != entry.text ||
                existing.from != entry.from ||
                existing.postedAtMillis != entry.postedAtMillis
            val values = toContentValues(
                entry.copy(
                    isNew = if (contentChanged) true else existing.isNew,
                ),
            )
            db.update(
                TABLE_ENTRIES,
                values,
                "$COL_ID = ?",
                arrayOf(existing.id.toString()),
            )
            return existing.id
        }
        return db.insertWithOnConflict(
            TABLE_ENTRIES,
            null,
            toContentValues(entry),
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    override fun listEntries(): List<LedgerEntry> {
        val db = readableDatabase
        val result = ArrayList<LedgerEntry>()
        db.query(
            TABLE_ENTRIES,
            ALL_COLUMNS,
            null,
            null,
            null,
            null,
            "$COL_POSTED_AT DESC, $COL_ID DESC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(readRow(cursor))
            }
        }
        return result
    }

    override fun markRead(entryId: Long): Boolean {
        val values = ContentValues().apply { put(COL_IS_NEW, 0) }
        val updated = writableDatabase.update(
            TABLE_ENTRIES,
            values,
            "$COL_ID = ? AND $COL_IS_NEW != 0",
            arrayOf(entryId.toString()),
        )
        return updated > 0
    }

    override fun markReadByKey(notificationKey: String): Boolean {
        val values = ContentValues().apply { put(COL_IS_NEW, 0) }
        val updated = writableDatabase.update(
            TABLE_ENTRIES,
            values,
            "$COL_NOTIFICATION_KEY = ? AND $COL_IS_NEW != 0",
            arrayOf(notificationKey),
        )
        return updated > 0
    }

    override fun removeEntry(entryId: Long): String? {
        val db = writableDatabase
        var key: String? = null
        db.query(
            TABLE_ENTRIES,
            arrayOf(COL_NOTIFICATION_KEY),
            "$COL_ID = ?",
            arrayOf(entryId.toString()),
            null,
            null,
            null,
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                key = cursor.getString(0)
            }
        }
        if (key == null) return null
        db.delete(TABLE_ENTRIES, "$COL_ID = ?", arrayOf(entryId.toString()))
        return key
    }

    override fun removeAllEntries(): List<String> {
        val db = writableDatabase
        val keys = ArrayList<String>()
        db.query(
            TABLE_ENTRIES,
            arrayOf(COL_NOTIFICATION_KEY),
            null,
            null,
            null,
            null,
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                keys.add(cursor.getString(0))
            }
        }
        if (keys.isNotEmpty()) {
            db.delete(TABLE_ENTRIES, null, null)
        }
        return keys
    }

    override fun removeEntriesForUser(userId: Int): List<String> {
        if (userId < 0) return emptyList()
        val minUid = userId.toLong() * LedgerStateEngine.PER_USER_RANGE
        val maxUid = (userId.toLong() + 1L) * LedgerStateEngine.PER_USER_RANGE
        val db = writableDatabase
        val keys = ArrayList<String>()
        val selection = "$COL_UID >= ? AND $COL_UID < ?"
        val args = arrayOf(minUid.toString(), maxUid.toString())
        db.query(
            TABLE_ENTRIES,
            arrayOf(COL_NOTIFICATION_KEY),
            selection,
            args,
            null,
            null,
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                keys.add(cursor.getString(0))
            }
        }
        if (keys.isNotEmpty()) {
            db.delete(TABLE_ENTRIES, selection, args)
        }
        return keys
    }

    override fun isSenderMuted(senderKey: String): Boolean {
        readableDatabase.query(
            TABLE_MUTED_SENDERS,
            arrayOf(COL_SENDER_KEY),
            "$COL_SENDER_KEY = ?",
            arrayOf(senderKey),
            null,
            null,
            null,
        ).use { cursor ->
            return cursor.moveToFirst()
        }
    }

    override fun setSenderMuted(senderKey: String, muted: Boolean) {
        val db = writableDatabase
        if (muted) {
            val values = ContentValues().apply {
                put(COL_SENDER_KEY, senderKey)
                put(COL_MUTED_AT, System.currentTimeMillis())
            }
            db.insertWithOnConflict(
                TABLE_MUTED_SENDERS,
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE,
            )
        } else {
            db.delete(TABLE_MUTED_SENDERS, "$COL_SENDER_KEY = ?", arrayOf(senderKey))
        }
    }

    private fun queryByNotificationKey(db: SQLiteDatabase, key: String): LedgerEntry? {
        db.query(
            TABLE_ENTRIES,
            ALL_COLUMNS,
            "$COL_NOTIFICATION_KEY = ?",
            arrayOf(key),
            null,
            null,
            null,
        ).use { cursor ->
            return if (cursor.moveToFirst()) readRow(cursor) else null
        }
    }

    private fun toContentValues(entry: LedgerEntry): ContentValues = ContentValues().apply {
        put(COL_NOTIFICATION_KEY, entry.notificationKey)
        put(COL_BUCKET, entry.bucket.storageCode)
        put(COL_FROM_NAME, entry.from)
        put(COL_KEPT_IN, entry.keptIn)
        put(COL_TARGET_APP, entry.targetAppName)
        put(COL_TARGET_SUBTITLE, entry.targetSubtitle)
        put(COL_TEXT, entry.text)
        put(COL_POSTED_AT, entry.postedAtMillis)
        put(COL_IS_NEW, if (entry.isNew) 1 else 0)
        put(COL_IS_AUTOMATED, if (entry.isAutomated) 1 else 0)
        put(COL_PACKAGE_NAME, entry.packageName)
        put(COL_UID, entry.uid)
        put(COL_SENDER_KEY, entry.senderKey)
        put(COL_CONTROL_SCOPE, entry.machineControlScope.name)
    }

    private fun readRow(cursor: Cursor): LedgerEntry {
        val scopeName = cursor.getString(14)
        val scope = runCatching { MachineControlScope.valueOf(scopeName) }
            .getOrDefault(MachineControlScope.PER_PACKAGE)
        return LedgerEntry(
            id = cursor.getLong(0),
            notificationKey = cursor.getString(1),
            bucket = LedgerBucket.fromStorageCode(cursor.getString(2)),
            from = cursor.getString(3),
            keptIn = if (cursor.isNull(4)) null else cursor.getString(4),
            targetAppName = if (cursor.isNull(5)) null else cursor.getString(5),
            targetSubtitle = if (cursor.isNull(6)) null else cursor.getString(6),
            text = cursor.getString(7),
            postedAtMillis = cursor.getLong(8),
            isNew = cursor.getInt(9) != 0,
            isAutomated = cursor.getInt(10) != 0,
            packageName = cursor.getString(11),
            uid = cursor.getInt(12),
            senderKey = if (cursor.isNull(13)) null else cursor.getString(13),
            machineControlScope = scope,
        )
    }

    companion object {
        const val DATABASE_NAME = "rams_ledger.db"
        const val DATABASE_VERSION = 1

        private const val TABLE_ENTRIES = "entries"
        private const val TABLE_MUTED_SENDERS = "muted_senders"

        private const val COL_ID = "id"
        private const val COL_NOTIFICATION_KEY = "notification_key"
        private const val COL_BUCKET = "bucket"
        private const val COL_FROM_NAME = "from_name"
        private const val COL_KEPT_IN = "kept_in"
        private const val COL_TARGET_APP = "target_app"
        private const val COL_TARGET_SUBTITLE = "target_subtitle"
        private const val COL_TEXT = "text"
        private const val COL_POSTED_AT = "posted_at"
        private const val COL_IS_NEW = "is_new"
        private const val COL_IS_AUTOMATED = "is_automated"
        private const val COL_PACKAGE_NAME = "package_name"
        private const val COL_UID = "uid"
        private const val COL_SENDER_KEY = "sender_key"
        private const val COL_CONTROL_SCOPE = "control_scope"
        private const val COL_MUTED_AT = "muted_at"

        private val ALL_COLUMNS = arrayOf(
            COL_ID,
            COL_NOTIFICATION_KEY,
            COL_BUCKET,
            COL_FROM_NAME,
            COL_KEPT_IN,
            COL_TARGET_APP,
            COL_TARGET_SUBTITLE,
            COL_TEXT,
            COL_POSTED_AT,
            COL_IS_NEW,
            COL_IS_AUTOMATED,
            COL_PACKAGE_NAME,
            COL_UID,
            COL_SENDER_KEY,
            COL_CONTROL_SCOPE,
        )
    }
}
