/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.vibeos.design.StorageMigrations

/**
 * Private SQLite store for VibeMessages (`vibe_messages_deleted.db`):
 *  1. Soft-deleted conversation archives (moved OUT of `TelephonyProvider` until Put back or Erase,
 *     with crash-safe state transitions and private attachment blob references).
 *  2. Honest per-message delivery state overrides ("Waiting for connection", "Sending",
 *     "Sent", "Delivered", "Read", "Not sent") persisted across restarts.
 *  3. Per-part multipart SMS sent callbacks (`sms_part_status`) so partial failures never flip to Sent.
 *  4. Queued offline outgoing MMS references (`pending_mms`) and failed MMS download retries
 *     (`pending_mms_downloads`). Outgoing SMS bodies stay strictly in `Telephony.Sms.Outbox`.
 */
class MessagesDeletedStore(
    context: Context,
    dbName: String = DB_NAME,
) : SQLiteOpenHelper(prepareContext(context, dbName), dbName, null, DB_VERSION) {

    data class ArchivedSmsRecord(
        val rowId: Long = 0L,
        val origSmsId: Long,
        val address: String,
        val person: Long? = null,
        val dateMillis: Long,
        val dateSentMillis: Long = 0L,
        val protocol: Int? = null,
        val read: Int = 1,
        val status: Int = -1,
        val type: Int,
        val replyPathPresent: Int? = null,
        val subject: String? = null,
        val body: String,
        val serviceCenter: String? = null,
        val locked: Int = 0,
        val subscriptionId: Int = -1,
        val errorCode: Int = 0,
        val seen: Int = 1,
        val deliveryState: DeliveryState? = null,
        val statusTimeMillis: Long? = null,
        val restoredProviderId: Long? = null,
    )

    data class ArchivedMmsAddrRecord(
        val address: String,
        val type: Int,
        val charset: Int = 106,
    )

    data class ArchivedMmsPartRecord(
        val seq: Int = 0,
        val contentType: String,
        val name: String? = null,
        val charset: Int? = null,
        val contentDisposition: String? = null,
        val fileName: String? = null,
        val contentId: String? = null,
        val contentLocation: String? = null,
        val text: String? = null,
        val blobFileName: String? = null,
        val sizeBytes: Long = -1L,
    )

    data class ArchivedMmsRecord(
        val rowId: Long = 0L,
        val origMmsId: Long,
        val dateSeconds: Long,
        val dateSentSeconds: Long = 0L,
        val messageBox: Int,
        val read: Int = 1,
        val messageId: String? = null,
        val subject: String? = null,
        val subjectCharset: Int? = null,
        val contentType: String? = null,
        val contentLocation: String? = null,
        val expiry: Long? = null,
        val messageClass: String? = null,
        val messageType: Int? = null,
        val mmsVersion: Int? = null,
        val messageSize: Long? = null,
        val priority: Int? = null,
        val readReport: Int? = null,
        val reportAllowed: Int? = null,
        val responseStatus: Int? = null,
        val status: Int? = null,
        val transactionId: String? = null,
        val deliveryReport: Int? = null,
        val locked: Int = 0,
        val subscriptionId: Int = -1,
        val seen: Int = 1,
        val textOnly: Int = 0,
        val deliveryState: DeliveryState? = null,
        val statusTimeMillis: Long? = null,
        val restoredProviderId: Long? = null,
        val addresses: List<ArchivedMmsAddrRecord> = emptyList(),
        val parts: List<ArchivedMmsPartRecord> = emptyList(),
    )

    data class ArchivedThreadRecord(
        val deletedId: Long = 0L,
        val originalThreadId: Long,
        val address: String,
        val displayName: String,
        val isAutomated: Boolean,
        val snippet: String,
        val deletedAtMillis: Long,
        val lastMessageMillis: Long,
        val state: String = STATE_DELETED,
        val smsMessages: List<ArchivedSmsRecord> = emptyList(),
        val mmsMessages: List<ArchivedMmsRecord> = emptyList(),
    )

    data class DeliveryStatusRecord(
        val messageKey: String,
        val state: DeliveryState,
        val statusTimeMillis: Long?,
    )

    data class PendingMmsRecord(
        val mmsId: Long,
        val pduFileName: String,
        val subscriptionId: Int = -1,
        val createdAtMillis: Long,
    )

    data class PendingMmsDownloadRecord(
        val id: Long = 0L,
        val contentLocation: String,
        val senderAddress: String?,
        val transactionId: String?,
        val subscriptionId: Int = -1,
        val attempts: Int = 0,
        val createdAtMillis: Long,
    )

    override fun onCreate(db: SQLiteDatabase) {
        createV2Tables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.beginTransaction()
            try {
                db.execSQL("ALTER TABLE $TABLE_DELETED RENAME TO ${TABLE_DELETED}_v1")
                db.execSQL("DROP TABLE IF EXISTS $TABLE_LEGACY_PENDING_SMS")
                createV2Tables(db)
                db.execSQL(
                    """
                    INSERT INTO $TABLE_DELETED (
                        original_thread_id, address, display_name, is_automated,
                        snippet, deleted_at_millis, last_message_millis, state
                    )
                    SELECT
                        thread_id, address, display_name, is_automated,
                        snippet, deleted_at_millis, last_message_millis, '$STATE_LEGACY_MIGRATE'
                    FROM ${TABLE_DELETED}_v1
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE ${TABLE_DELETED}_v1")
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    private fun createV2Tables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_DELETED (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                original_thread_id INTEGER NOT NULL,
                address TEXT NOT NULL,
                display_name TEXT NOT NULL,
                is_automated INTEGER NOT NULL DEFAULT 0,
                snippet TEXT NOT NULL DEFAULT '',
                deleted_at_millis INTEGER NOT NULL,
                last_message_millis INTEGER NOT NULL,
                state TEXT NOT NULL DEFAULT '$STATE_DELETED'
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_DELETED_SMS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                deleted_thread_id INTEGER NOT NULL,
                orig_sms_id INTEGER NOT NULL,
                address TEXT NOT NULL,
                person INTEGER,
                date INTEGER NOT NULL,
                date_sent INTEGER NOT NULL DEFAULT 0,
                protocol INTEGER,
                read INTEGER NOT NULL DEFAULT 1,
                status INTEGER NOT NULL DEFAULT -1,
                type INTEGER NOT NULL,
                reply_path_present INTEGER,
                subject TEXT,
                body TEXT NOT NULL DEFAULT '',
                service_center TEXT,
                locked INTEGER NOT NULL DEFAULT 0,
                sub_id INTEGER NOT NULL DEFAULT -1,
                error_code INTEGER NOT NULL DEFAULT 0,
                seen INTEGER NOT NULL DEFAULT 1,
                delivery_state TEXT,
                status_time_millis INTEGER,
                restored_provider_id INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_deleted_sms_thread ON $TABLE_DELETED_SMS(deleted_thread_id)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_DELETED_MMS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                deleted_thread_id INTEGER NOT NULL,
                orig_mms_id INTEGER NOT NULL,
                date INTEGER NOT NULL,
                date_sent INTEGER NOT NULL DEFAULT 0,
                msg_box INTEGER NOT NULL,
                read INTEGER NOT NULL DEFAULT 1,
                m_id TEXT,
                sub TEXT,
                sub_cs INTEGER,
                ct_t TEXT,
                ct_l TEXT,
                exp INTEGER,
                m_cls TEXT,
                m_type INTEGER,
                v INTEGER,
                m_size INTEGER,
                pri INTEGER,
                rr INTEGER,
                rpt_a INTEGER,
                resp_st INTEGER,
                st INTEGER,
                tr_id TEXT,
                d_rpt INTEGER,
                locked INTEGER NOT NULL DEFAULT 0,
                sub_id INTEGER NOT NULL DEFAULT -1,
                seen INTEGER NOT NULL DEFAULT 1,
                text_only INTEGER NOT NULL DEFAULT 0,
                delivery_state TEXT,
                status_time_millis INTEGER,
                restored_provider_id INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_deleted_mms_thread ON $TABLE_DELETED_MMS(deleted_thread_id)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_DELETED_MMS_ADDR (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                deleted_mms_id INTEGER NOT NULL,
                address TEXT NOT NULL,
                type INTEGER NOT NULL,
                charset INTEGER NOT NULL DEFAULT 106
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_deleted_mms_addr_msg ON $TABLE_DELETED_MMS_ADDR(deleted_mms_id)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_DELETED_MMS_PART (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                deleted_mms_id INTEGER NOT NULL,
                seq INTEGER NOT NULL DEFAULT 0,
                ct TEXT NOT NULL,
                name TEXT,
                chset INTEGER,
                cd TEXT,
                fn TEXT,
                cid TEXT,
                cl TEXT,
                text TEXT,
                blob_file TEXT,
                size_bytes INTEGER NOT NULL DEFAULT -1
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_deleted_mms_part_msg ON $TABLE_DELETED_MMS_PART(deleted_mms_id)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_STATUS (
                message_key TEXT PRIMARY KEY,
                state TEXT NOT NULL,
                status_time_millis INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_SMS_PART_STATUS (
                sms_id INTEGER NOT NULL,
                part_index INTEGER NOT NULL,
                part_count INTEGER NOT NULL,
                succeeded INTEGER NOT NULL,
                PRIMARY KEY (sms_id, part_index)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PENDING_MMS (
                mms_id INTEGER PRIMARY KEY,
                pdu_file TEXT NOT NULL,
                sub_id INTEGER NOT NULL DEFAULT -1,
                created_at_millis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PENDING_MMS_DOWNLOADS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                content_location TEXT NOT NULL UNIQUE,
                sender_address TEXT,
                transaction_id TEXT,
                sub_id INTEGER NOT NULL DEFAULT -1,
                attempts INTEGER NOT NULL DEFAULT 0,
                created_at_millis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    // ---- Soft-deleted private archive operations (crash-safe) ----

    /**
     * Atomically writes a complete private copy of a thread's SMS & MMS messages with
     * [state] = [STATE_PENDING_PROVIDER_DELETE] (or updates a [STATE_LEGACY_MIGRATE] row in place).
     * Returns the assigned `deletedId`.
     */
    fun saveArchivedThread(record: ArchivedThreadRecord, existingDeletedId: Long? = null): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val threadValues = ContentValues().apply {
                put("original_thread_id", record.originalThreadId)
                put("address", record.address)
                put("display_name", record.displayName)
                put("is_automated", if (record.isAutomated) 1 else 0)
                put("snippet", record.snippet)
                put("deleted_at_millis", record.deletedAtMillis)
                put("last_message_millis", record.lastMessageMillis)
                put("state", record.state)
            }
            val deletedId = if (existingDeletedId != null && existingDeletedId > 0L) {
                db.update(TABLE_DELETED, threadValues, "id = ?", arrayOf(existingDeletedId.toString()))
                deleteArchivedChildrenLocked(db, existingDeletedId)
                existingDeletedId
            } else {
                db.insertOrThrow(TABLE_DELETED, null, threadValues)
            }

            for (sms in record.smsMessages) {
                val cv = ContentValues().apply {
                    put("deleted_thread_id", deletedId)
                    put("orig_sms_id", sms.origSmsId)
                    put("address", sms.address)
                    putNullableLong("person", sms.person)
                    put("date", sms.dateMillis)
                    put("date_sent", sms.dateSentMillis)
                    putNullableInt("protocol", sms.protocol)
                    put("read", sms.read)
                    put("status", sms.status)
                    put("type", sms.type)
                    putNullableInt("reply_path_present", sms.replyPathPresent)
                    putNullableString("subject", sms.subject)
                    put("body", sms.body)
                    putNullableString("service_center", sms.serviceCenter)
                    put("locked", sms.locked)
                    put("sub_id", sms.subscriptionId)
                    put("error_code", sms.errorCode)
                    put("seen", sms.seen)
                    putNullableString("delivery_state", sms.deliveryState?.name)
                    putNullableLong("status_time_millis", sms.statusTimeMillis)
                    putNullableLong("restored_provider_id", sms.restoredProviderId)
                }
                db.insertOrThrow(TABLE_DELETED_SMS, null, cv)
            }

            for (mms in record.mmsMessages) {
                val cv = ContentValues().apply {
                    put("deleted_thread_id", deletedId)
                    put("orig_mms_id", mms.origMmsId)
                    put("date", mms.dateSeconds)
                    put("date_sent", mms.dateSentSeconds)
                    put("msg_box", mms.messageBox)
                    put("read", mms.read)
                    putNullableString("m_id", mms.messageId)
                    putNullableString("sub", mms.subject)
                    putNullableInt("sub_cs", mms.subjectCharset)
                    putNullableString("ct_t", mms.contentType)
                    putNullableString("ct_l", mms.contentLocation)
                    putNullableLong("exp", mms.expiry)
                    putNullableString("m_cls", mms.messageClass)
                    putNullableInt("m_type", mms.messageType)
                    putNullableInt("v", mms.mmsVersion)
                    putNullableLong("m_size", mms.messageSize)
                    putNullableInt("pri", mms.priority)
                    putNullableInt("rr", mms.readReport)
                    putNullableInt("rpt_a", mms.reportAllowed)
                    putNullableInt("resp_st", mms.responseStatus)
                    putNullableInt("st", mms.status)
                    putNullableString("tr_id", mms.transactionId)
                    putNullableInt("d_rpt", mms.deliveryReport)
                    put("locked", mms.locked)
                    put("sub_id", mms.subscriptionId)
                    put("seen", mms.seen)
                    put("text_only", mms.textOnly)
                    putNullableString("delivery_state", mms.deliveryState?.name)
                    putNullableLong("status_time_millis", mms.statusTimeMillis)
                    putNullableLong("restored_provider_id", mms.restoredProviderId)
                }
                val deletedMmsId = db.insertOrThrow(TABLE_DELETED_MMS, null, cv)

                for (addr in mms.addresses) {
                    val acv = ContentValues().apply {
                        put("deleted_mms_id", deletedMmsId)
                        put("address", addr.address)
                        put("type", addr.type)
                        put("charset", addr.charset)
                    }
                    db.insertOrThrow(TABLE_DELETED_MMS_ADDR, null, acv)
                }

                for (part in mms.parts) {
                    val pcv = ContentValues().apply {
                        put("deleted_mms_id", deletedMmsId)
                        put("seq", part.seq)
                        put("ct", part.contentType)
                        putNullableString("name", part.name)
                        putNullableInt("chset", part.charset)
                        putNullableString("cd", part.contentDisposition)
                        putNullableString("fn", part.fileName)
                        putNullableString("cid", part.contentId)
                        putNullableString("cl", part.contentLocation)
                        putNullableString("text", part.text)
                        putNullableString("blob_file", part.blobFileName)
                        put("size_bytes", part.sizeBytes)
                    }
                    db.insertOrThrow(TABLE_DELETED_MMS_PART, null, pcv)
                }
            }

            db.setTransactionSuccessful()
            return deletedId
        } finally {
            db.endTransaction()
        }
    }

    fun updateArchivedThreadState(deletedId: Long, state: String) {
        val values = ContentValues().apply { put("state", state) }
        writableDatabase.update(TABLE_DELETED, values, "id = ?", arrayOf(deletedId.toString()))
    }

    fun markArchivedSmsRestored(smsRowId: Long, providerId: Long) {
        val values = ContentValues().apply { put("restored_provider_id", providerId) }
        writableDatabase.update(TABLE_DELETED_SMS, values, "id = ?", arrayOf(smsRowId.toString()))
    }

    fun markArchivedMmsRestored(mmsRowId: Long, providerId: Long) {
        val values = ContentValues().apply { put("restored_provider_id", providerId) }
        writableDatabase.update(TABLE_DELETED_MMS, values, "id = ?", arrayOf(mmsRowId.toString()))
    }

    fun getArchivedThreads(includeNonDeleted: Boolean = false): List<ArchivedThreadRecord> {
        val db = readableDatabase
        val selection = if (includeNonDeleted) null else "state = ?"
        val selectionArgs = if (includeNonDeleted) null else arrayOf(STATE_DELETED)
        val result = mutableListOf<ArchivedThreadRecord>()
        db.query(
            TABLE_DELETED,
            arrayOf(
                "id",
                "original_thread_id",
                "address",
                "display_name",
                "is_automated",
                "snippet",
                "deleted_at_millis",
                "last_message_millis",
                "state",
            ),
            selection,
            selectionArgs,
            null,
            null,
            "deleted_at_millis DESC, id DESC",
        ).use { c ->
            while (c.moveToNext()) {
                val deletedId = c.getLong(0)
                result += ArchivedThreadRecord(
                    deletedId = deletedId,
                    originalThreadId = c.getLong(1),
                    address = c.getString(2),
                    displayName = c.getString(3),
                    isAutomated = c.getInt(4) != 0,
                    snippet = c.getString(5),
                    deletedAtMillis = c.getLong(6),
                    lastMessageMillis = c.getLong(7),
                    state = c.getString(8),
                    smsMessages = loadArchivedSmsLocked(db, deletedId),
                    mmsMessages = loadArchivedMmsLocked(db, deletedId),
                )
            }
        }
        return result
    }

    fun getArchivedThread(deletedId: Long): ArchivedThreadRecord? {
        val db = readableDatabase
        db.query(
            TABLE_DELETED,
            arrayOf(
                "id",
                "original_thread_id",
                "address",
                "display_name",
                "is_automated",
                "snippet",
                "deleted_at_millis",
                "last_message_millis",
                "state",
            ),
            "id = ?",
            arrayOf(deletedId.toString()),
            null,
            null,
            null,
        ).use { c ->
            if (!c.moveToFirst()) return null
            return ArchivedThreadRecord(
                deletedId = c.getLong(0),
                originalThreadId = c.getLong(1),
                address = c.getString(2),
                displayName = c.getString(3),
                isAutomated = c.getInt(4) != 0,
                snippet = c.getString(5),
                deletedAtMillis = c.getLong(6),
                lastMessageMillis = c.getLong(7),
                state = c.getString(8),
                smsMessages = loadArchivedSmsLocked(db, deletedId),
                mmsMessages = loadArchivedMmsLocked(db, deletedId),
            )
        }
    }

    fun getThreadsNeedingRecovery(): List<ArchivedThreadRecord> {
        val db = readableDatabase
        val result = mutableListOf<ArchivedThreadRecord>()
        db.query(
            TABLE_DELETED,
            arrayOf(
                "id",
                "original_thread_id",
                "address",
                "display_name",
                "is_automated",
                "snippet",
                "deleted_at_millis",
                "last_message_millis",
                "state",
            ),
            "state != ?",
            arrayOf(STATE_DELETED),
            null,
            null,
            "id ASC",
        ).use { c ->
            while (c.moveToNext()) {
                val deletedId = c.getLong(0)
                result += ArchivedThreadRecord(
                    deletedId = deletedId,
                    originalThreadId = c.getLong(1),
                    address = c.getString(2),
                    displayName = c.getString(3),
                    isAutomated = c.getInt(4) != 0,
                    snippet = c.getString(5),
                    deletedAtMillis = c.getLong(6),
                    lastMessageMillis = c.getLong(7),
                    state = c.getString(8),
                    smsMessages = loadArchivedSmsLocked(db, deletedId),
                    mmsMessages = loadArchivedMmsLocked(db, deletedId),
                )
            }
        }
        return result
    }

    /** Removes a single archived thread and returns all associated attachment blob file names. */
    fun removeArchivedThread(deletedId: Long): List<String> {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val blobs = collectBlobFilesForThreadLocked(db, deletedId)
            deleteArchivedChildrenLocked(db, deletedId)
            db.delete(TABLE_DELETED, "id = ?", arrayOf(deletedId.toString()))
            db.setTransactionSuccessful()
            return blobs
        } finally {
            db.endTransaction()
        }
    }

    /** Clears all archived deleted threads and returns `(erasedCount, blobFileNames)`. */
    fun clearAllArchivedThreads(): Pair<Int, List<String>> {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val blobs = getAllReferencedBlobFilesLocked(db).toList()
            val count = db.delete(TABLE_DELETED, null, null)
            db.delete(TABLE_DELETED_SMS, null, null)
            db.delete(TABLE_DELETED_MMS_PART, null, null)
            db.delete(TABLE_DELETED_MMS_ADDR, null, null)
            db.delete(TABLE_DELETED_MMS, null, null)
            db.setTransactionSuccessful()
            return count to blobs
        } finally {
            db.endTransaction()
        }
    }

    fun getAllReferencedBlobFiles(): Set<String> = getAllReferencedBlobFilesLocked(readableDatabase)

    private fun getAllReferencedBlobFilesLocked(db: SQLiteDatabase): Set<String> {
        val set = HashSet<String>()
        db.query(
            TABLE_DELETED_MMS_PART,
            arrayOf("blob_file"),
            "blob_file IS NOT NULL",
            null,
            null,
            null,
            null,
        ).use { c ->
            while (c.moveToNext()) {
                c.getString(0)?.takeIf { it.isNotBlank() }?.let { set.add(it) }
            }
        }
        return set
    }

    private fun collectBlobFilesForThreadLocked(db: SQLiteDatabase, deletedThreadId: Long): List<String> {
        val blobs = mutableListOf<String>()
        db.rawQuery(
            """
            SELECT p.blob_file FROM $TABLE_DELETED_MMS_PART p
            INNER JOIN $TABLE_DELETED_MMS m ON p.deleted_mms_id = m.id
            WHERE m.deleted_thread_id = ? AND p.blob_file IS NOT NULL
            """.trimIndent(),
            arrayOf(deletedThreadId.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                c.getString(0)?.takeIf { it.isNotBlank() }?.let { blobs += it }
            }
        }
        return blobs
    }

    private fun deleteArchivedChildrenLocked(db: SQLiteDatabase, deletedThreadId: Long) {
        val arg = arrayOf(deletedThreadId.toString())
        db.execSQL(
            "DELETE FROM $TABLE_DELETED_MMS_PART WHERE deleted_mms_id IN (SELECT id FROM $TABLE_DELETED_MMS WHERE deleted_thread_id = ?)",
            arg,
        )
        db.execSQL(
            "DELETE FROM $TABLE_DELETED_MMS_ADDR WHERE deleted_mms_id IN (SELECT id FROM $TABLE_DELETED_MMS WHERE deleted_thread_id = ?)",
            arg,
        )
        db.delete(TABLE_DELETED_MMS, "deleted_thread_id = ?", arg)
        db.delete(TABLE_DELETED_SMS, "deleted_thread_id = ?", arg)
    }

    private fun loadArchivedSmsLocked(db: SQLiteDatabase, deletedThreadId: Long): List<ArchivedSmsRecord> {
        val out = mutableListOf<ArchivedSmsRecord>()
        db.query(
            TABLE_DELETED_SMS,
            arrayOf(
                "id", "orig_sms_id", "address", "person", "date", "date_sent", "protocol",
                "read", "status", "type", "reply_path_present", "subject", "body",
                "service_center", "locked", "sub_id", "error_code", "seen",
                "delivery_state", "status_time_millis", "restored_provider_id",
            ),
            "deleted_thread_id = ?",
            arrayOf(deletedThreadId.toString()),
            null,
            null,
            "date ASC, id ASC",
        ).use { c ->
            while (c.moveToNext()) {
                out += ArchivedSmsRecord(
                    rowId = c.getLong(0),
                    origSmsId = c.getLong(1),
                    address = c.getString(2),
                    person = if (c.isNull(3)) null else c.getLong(3),
                    dateMillis = c.getLong(4),
                    dateSentMillis = c.getLong(5),
                    protocol = if (c.isNull(6)) null else c.getInt(6),
                    read = c.getInt(7),
                    status = c.getInt(8),
                    type = c.getInt(9),
                    replyPathPresent = if (c.isNull(10)) null else c.getInt(10),
                    subject = if (c.isNull(11)) null else c.getString(11),
                    body = c.getString(12),
                    serviceCenter = if (c.isNull(13)) null else c.getString(13),
                    locked = c.getInt(14),
                    subscriptionId = c.getInt(15),
                    errorCode = c.getInt(16),
                    seen = c.getInt(17),
                    deliveryState = if (c.isNull(18)) null else runCatching { DeliveryState.valueOf(c.getString(18)) }.getOrNull(),
                    statusTimeMillis = if (c.isNull(19)) null else c.getLong(19),
                    restoredProviderId = if (c.isNull(20)) null else c.getLong(20),
                )
            }
        }
        return out
    }

    private fun loadArchivedMmsLocked(db: SQLiteDatabase, deletedThreadId: Long): List<ArchivedMmsRecord> {
        val out = mutableListOf<ArchivedMmsRecord>()
        db.query(
            TABLE_DELETED_MMS,
            arrayOf(
                "id", "orig_mms_id", "date", "date_sent", "msg_box", "read", "m_id", "sub",
                "sub_cs", "ct_t", "ct_l", "exp", "m_cls", "m_type", "v", "m_size", "pri",
                "rr", "rpt_a", "resp_st", "st", "tr_id", "d_rpt", "locked", "sub_id",
                "seen", "text_only", "delivery_state", "status_time_millis", "restored_provider_id",
            ),
            "deleted_thread_id = ?",
            arrayOf(deletedThreadId.toString()),
            null,
            null,
            "date ASC, id ASC",
        ).use { c ->
            while (c.moveToNext()) {
                val mmsRowId = c.getLong(0)
                out += ArchivedMmsRecord(
                    rowId = mmsRowId,
                    origMmsId = c.getLong(1),
                    dateSeconds = c.getLong(2),
                    dateSentSeconds = c.getLong(3),
                    messageBox = c.getInt(4),
                    read = c.getInt(5),
                    messageId = if (c.isNull(6)) null else c.getString(6),
                    subject = if (c.isNull(7)) null else c.getString(7),
                    subjectCharset = if (c.isNull(8)) null else c.getInt(8),
                    contentType = if (c.isNull(9)) null else c.getString(9),
                    contentLocation = if (c.isNull(10)) null else c.getString(10),
                    expiry = if (c.isNull(11)) null else c.getLong(11),
                    messageClass = if (c.isNull(12)) null else c.getString(12),
                    messageType = if (c.isNull(13)) null else c.getInt(13),
                    mmsVersion = if (c.isNull(14)) null else c.getInt(14),
                    messageSize = if (c.isNull(15)) null else c.getLong(15),
                    priority = if (c.isNull(16)) null else c.getInt(16),
                    readReport = if (c.isNull(17)) null else c.getInt(17),
                    reportAllowed = if (c.isNull(18)) null else c.getInt(18),
                    responseStatus = if (c.isNull(19)) null else c.getInt(19),
                    status = if (c.isNull(20)) null else c.getInt(20),
                    transactionId = if (c.isNull(21)) null else c.getString(21),
                    deliveryReport = if (c.isNull(22)) null else c.getInt(22),
                    locked = c.getInt(23),
                    subscriptionId = c.getInt(24),
                    seen = c.getInt(25),
                    textOnly = c.getInt(26),
                    deliveryState = if (c.isNull(27)) null else runCatching { DeliveryState.valueOf(c.getString(27)) }.getOrNull(),
                    statusTimeMillis = if (c.isNull(28)) null else c.getLong(28),
                    restoredProviderId = if (c.isNull(29)) null else c.getLong(29),
                    addresses = loadArchivedMmsAddrsLocked(db, mmsRowId),
                    parts = loadArchivedMmsPartsLocked(db, mmsRowId),
                )
            }
        }
        return out
    }

    private fun loadArchivedMmsAddrsLocked(db: SQLiteDatabase, deletedMmsId: Long): List<ArchivedMmsAddrRecord> {
        val out = mutableListOf<ArchivedMmsAddrRecord>()
        db.query(
            TABLE_DELETED_MMS_ADDR,
            arrayOf("address", "type", "charset"),
            "deleted_mms_id = ?",
            arrayOf(deletedMmsId.toString()),
            null,
            null,
            "id ASC",
        ).use { c ->
            while (c.moveToNext()) {
                out += ArchivedMmsAddrRecord(
                    address = c.getString(0),
                    type = c.getInt(1),
                    charset = c.getInt(2),
                )
            }
        }
        return out
    }

    private fun loadArchivedMmsPartsLocked(db: SQLiteDatabase, deletedMmsId: Long): List<ArchivedMmsPartRecord> {
        val out = mutableListOf<ArchivedMmsPartRecord>()
        db.query(
            TABLE_DELETED_MMS_PART,
            arrayOf("seq", "ct", "name", "chset", "cd", "fn", "cid", "cl", "text", "blob_file", "size_bytes"),
            "deleted_mms_id = ?",
            arrayOf(deletedMmsId.toString()),
            null,
            null,
            "seq ASC, id ASC",
        ).use { c ->
            while (c.moveToNext()) {
                out += ArchivedMmsPartRecord(
                    seq = c.getInt(0),
                    contentType = c.getString(1),
                    name = if (c.isNull(2)) null else c.getString(2),
                    charset = if (c.isNull(3)) null else c.getInt(3),
                    contentDisposition = if (c.isNull(4)) null else c.getString(4),
                    fileName = if (c.isNull(5)) null else c.getString(5),
                    contentId = if (c.isNull(6)) null else c.getString(6),
                    contentLocation = if (c.isNull(7)) null else c.getString(7),
                    text = if (c.isNull(8)) null else c.getString(8),
                    blobFileName = if (c.isNull(9)) null else c.getString(9),
                    sizeBytes = c.getLong(10),
                )
            }
        }
        return out
    }

    // ---- Delivery status overrides ----

    fun putDeliveryStatus(messageKey: String, state: DeliveryState, statusTimeMillis: Long? = null) {
        val values = ContentValues().apply {
            put("message_key", messageKey)
            put("state", state.name)
            putNullableLong("status_time_millis", statusTimeMillis)
        }
        writableDatabase.insertWithOnConflict(
            TABLE_STATUS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun getDeliveryStatus(messageKey: String): DeliveryStatusRecord? {
        readableDatabase.query(
            TABLE_STATUS,
            arrayOf("message_key", "state", "status_time_millis"),
            "message_key = ?",
            arrayOf(messageKey),
            null,
            null,
            null,
        ).use { c ->
            if (!c.moveToFirst()) return null
            val state = runCatching { DeliveryState.valueOf(c.getString(1)) }.getOrNull() ?: return null
            val time = if (c.isNull(2)) null else c.getLong(2)
            return DeliveryStatusRecord(c.getString(0), state, time)
        }
    }

    fun removeDeliveryStatus(messageKey: String) {
        writableDatabase.delete(TABLE_STATUS, "message_key = ?", arrayOf(messageKey))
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

    // ---- Multipart SMS per-part sent tracking (B-15) ----

    /**
     * Records the send callback for [partIndex] of a [partCount]-part SMS and returns
     * the aggregated [MessagesFormatting.MultipartSendOutcome] across all recorded parts.
     */
    fun recordSmsPartSentResult(
        smsId: Long,
        partIndex: Int,
        partCount: Int,
        success: Boolean,
    ): MessagesFormatting.MultipartSendOutcome {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues().apply {
                put("sms_id", smsId)
                put("part_index", partIndex)
                put("part_count", partCount)
                put("succeeded", if (success) 1 else 0)
            }
            db.insertWithOnConflict(
                TABLE_SMS_PART_STATUS,
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE,
            )
            val results = LinkedHashMap<Int, Boolean>()
            db.query(
                TABLE_SMS_PART_STATUS,
                arrayOf("part_index", "succeeded"),
                "sms_id = ?",
                arrayOf(smsId.toString()),
                null,
                null,
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    results[c.getInt(0)] = c.getInt(1) != 0
                }
            }
            val outcome = MessagesFormatting.evaluateMultipartSendOutcome(partCount, results)
            if (results.size >= partCount.coerceAtLeast(1)) {
                db.delete(TABLE_SMS_PART_STATUS, "sms_id = ?", arrayOf(smsId.toString()))
            }
            db.setTransactionSuccessful()
            return outcome
        } finally {
            db.endTransaction()
        }
    }

    fun clearSmsPartStatus(smsId: Long) {
        writableDatabase.delete(TABLE_SMS_PART_STATUS, "sms_id = ?", arrayOf(smsId.toString()))
    }

    // ---- Pending offline outgoing MMS queue (B-10) ----

    fun enqueuePendingMms(record: PendingMmsRecord) {
        val values = ContentValues().apply {
            put("mms_id", record.mmsId)
            put("pdu_file", record.pduFileName)
            put("sub_id", record.subscriptionId)
            put("created_at_millis", record.createdAtMillis)
        }
        writableDatabase.insertWithOnConflict(
            TABLE_PENDING_MMS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun getPendingMms(): List<PendingMmsRecord> {
        val out = mutableListOf<PendingMmsRecord>()
        readableDatabase.query(
            TABLE_PENDING_MMS,
            arrayOf("mms_id", "pdu_file", "sub_id", "created_at_millis"),
            null,
            null,
            null,
            null,
            "created_at_millis ASC",
        ).use { c ->
            while (c.moveToNext()) {
                out += PendingMmsRecord(
                    mmsId = c.getLong(0),
                    pduFileName = c.getString(1),
                    subscriptionId = c.getInt(2),
                    createdAtMillis = c.getLong(3),
                )
            }
        }
        return out
    }

    fun removePendingMms(mmsId: Long): String? {
        val db = writableDatabase
        var fileName: String? = null
        db.query(
            TABLE_PENDING_MMS,
            arrayOf("pdu_file"),
            "mms_id = ?",
            arrayOf(mmsId.toString()),
            null,
            null,
            null,
        ).use { c ->
            if (c.moveToFirst()) fileName = c.getString(0)
        }
        db.delete(TABLE_PENDING_MMS, "mms_id = ?", arrayOf(mmsId.toString()))
        return fileName
    }

    // ---- Pending failed MMS download retries (B-4) ----

    fun upsertPendingMmsDownload(record: PendingMmsDownloadRecord): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            var existingId: Long? = null
            db.query(
                TABLE_PENDING_MMS_DOWNLOADS,
                arrayOf("id"),
                "content_location = ?",
                arrayOf(record.contentLocation),
                null,
                null,
                null,
            ).use { c ->
                if (c.moveToFirst()) existingId = c.getLong(0)
            }
            val values = ContentValues().apply {
                put("content_location", record.contentLocation)
                putNullableString("sender_address", record.senderAddress)
                putNullableString("transaction_id", record.transactionId)
                put("sub_id", record.subscriptionId)
                put("attempts", record.attempts)
                put("created_at_millis", record.createdAtMillis)
            }
            val id = if (existingId != null) {
                db.update(TABLE_PENDING_MMS_DOWNLOADS, values, "id = ?", arrayOf(existingId.toString()))
                existingId!!
            } else {
                db.insertOrThrow(TABLE_PENDING_MMS_DOWNLOADS, null, values)
            }
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun getPendingMmsDownloads(): List<PendingMmsDownloadRecord> {
        val out = mutableListOf<PendingMmsDownloadRecord>()
        readableDatabase.query(
            TABLE_PENDING_MMS_DOWNLOADS,
            arrayOf("id", "content_location", "sender_address", "transaction_id", "sub_id", "attempts", "created_at_millis"),
            null,
            null,
            null,
            null,
            "created_at_millis ASC",
        ).use { c ->
            while (c.moveToNext()) {
                out += PendingMmsDownloadRecord(
                    id = c.getLong(0),
                    contentLocation = c.getString(1),
                    senderAddress = if (c.isNull(2)) null else c.getString(2),
                    transactionId = if (c.isNull(3)) null else c.getString(3),
                    subscriptionId = c.getInt(4),
                    attempts = c.getInt(5),
                    createdAtMillis = c.getLong(6),
                )
            }
        }
        return out
    }

    fun getPendingMmsDownloadById(id: Long): PendingMmsDownloadRecord? {
        readableDatabase.query(
            TABLE_PENDING_MMS_DOWNLOADS,
            arrayOf("id", "content_location", "sender_address", "transaction_id", "sub_id", "attempts", "created_at_millis"),
            "id = ?",
            arrayOf(id.toString()),
            null,
            null,
            null,
        ).use { c ->
            if (!c.moveToFirst()) return null
            return PendingMmsDownloadRecord(
                id = c.getLong(0),
                contentLocation = c.getString(1),
                senderAddress = if (c.isNull(2)) null else c.getString(2),
                transactionId = if (c.isNull(3)) null else c.getString(3),
                subscriptionId = c.getInt(4),
                attempts = c.getInt(5),
                createdAtMillis = c.getLong(6),
            )
        }
    }

    fun removePendingMmsDownload(id: Long) {
        writableDatabase.delete(TABLE_PENDING_MMS_DOWNLOADS, "id = ?", arrayOf(id.toString()))
    }

    fun removePendingMmsDownloadByLocation(contentLocation: String) {
        writableDatabase.delete(TABLE_PENDING_MMS_DOWNLOADS, "content_location = ?", arrayOf(contentLocation))
    }

    private fun ContentValues.putNullableString(key: String, value: String?) {
        if (value != null) put(key, value) else putNull(key)
    }

    private fun ContentValues.putNullableInt(key: String, value: Int?) {
        if (value != null) put(key, value) else putNull(key)
    }

    private fun ContentValues.putNullableLong(key: String, value: Long?) {
        if (value != null) put(key, value) else putNull(key)
    }

    companion object {
        const val DB_NAME = "vibe_messages_deleted.db"
        // Legacy r36 DB name migrated once to DB_NAME before SQLiteOpenHelper opens it.
        const val LEGACY_DB_NAME = "rams_messages_deleted.db"
        const val DB_VERSION = 2

        private fun prepareContext(context: Context, dbName: String): Context {
            val appCtx = context.applicationContext
            if (dbName == DB_NAME) {
                StorageMigrations.migrateSqliteDatabase(appCtx, LEGACY_DB_NAME, DB_NAME)
            }
            return appCtx
        }

        private const val TABLE_DELETED = "deleted_threads"
        private const val TABLE_DELETED_SMS = "deleted_sms"
        private const val TABLE_DELETED_MMS = "deleted_mms"
        private const val TABLE_DELETED_MMS_ADDR = "deleted_mms_addr"
        private const val TABLE_DELETED_MMS_PART = "deleted_mms_part"
        private const val TABLE_STATUS = "delivery_status"
        private const val TABLE_SMS_PART_STATUS = "sms_part_status"
        private const val TABLE_PENDING_MMS = "pending_mms"
        private const val TABLE_PENDING_MMS_DOWNLOADS = "pending_mms_downloads"
        private const val TABLE_LEGACY_PENDING_SMS = "pending_sms"

        const val STATE_PENDING_PROVIDER_DELETE = "PENDING_PROVIDER_DELETE"
        const val STATE_DELETED = "DELETED"
        const val STATE_RESTORING = "RESTORING"
        const val STATE_LEGACY_MIGRATE = "LEGACY_MIGRATE"

        fun smsKey(smsId: Long): String = "sms:$smsId"
        fun mmsKey(mmsId: Long): String = "mms:$mmsId"
    }
}
