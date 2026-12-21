/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import org.vibeos.design.StorageMigrations

/**
 * Local SQLite cache and draft/trash store for [VibeMail].
 *
 * Preserves `origin_mailbox` on soft-deleted messages so `Put back` returns a message
 * to the exact mailbox it came from, and remembers per-message `pictures_loaded` opt-in.
 */
class MailDatabaseHelper(
    context: Context,
    dbName: String = DB_NAME,
) : SQLiteOpenHelper(prepareContext(context, dbName), dbName, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                remote_uid INTEGER,
                message_id_header TEXT,
                in_reply_to TEXT,
                references_header TEXT,
                mailbox TEXT NOT NULL,
                origin_mailbox TEXT,
                from_name TEXT,
                from_address TEXT NOT NULL,
                to_json TEXT NOT NULL,
                cc_json TEXT NOT NULL,
                subject TEXT NOT NULL,
                sent_at_millis INTEGER NOT NULL,
                is_new INTEGER NOT NULL DEFAULT 0,
                is_starred INTEGER NOT NULL DEFAULT 0,
                is_automated INTEGER NOT NULL DEFAULT 0,
                body_text TEXT NOT NULL,
                raw_html TEXT,
                has_remote_images INTEGER NOT NULL DEFAULT 0,
                remote_image_urls_json TEXT NOT NULL,
                pictures_loaded INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX idx_messages_mailbox_time ON messages(mailbox, sent_at_millis DESC)",
        )
        db.execSQL(
            "CREATE INDEX idx_messages_uid ON messages(mailbox, remote_uid)",
        )
        db.execSQL(
            """
            CREATE TABLE attachments (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                message_id INTEGER NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
                part_id TEXT NOT NULL,
                file_name TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                size_bytes INTEGER NOT NULL,
                local_path TEXT,
                content_id TEXT,
                is_inline INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_attachments_msg ON attachments(message_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // Release 19 left source-mailbox remote_uid on soft-deleted rows; clear unconfirmed
            // Deleted UIDs so Put back / Erase never target a wrong server message in Trash.
            // Next Trash sync reconciles confirmed Trash UIDs via message_id_header.
            db.execSQL(
                "UPDATE messages SET remote_uid = NULL WHERE mailbox = ?",
                arrayOf(Mailbox.Deleted.name),
            )
        }
        if (oldVersion < 3 && !hasColumn(db, "messages", "is_starred")) {
            db.execSQL(
                "ALTER TABLE messages ADD COLUMN is_starred INTEGER NOT NULL DEFAULT 0",
            )
        }
    }

    private fun hasColumn(db: SQLiteDatabase, table: String, column: String): Boolean {
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            if (nameIdx < 0) return false
            while (c.moveToNext()) {
                if (column.equals(c.getString(nameIdx), ignoreCase = true)) return true
            }
        }
        return false
    }

    fun listMessages(mailbox: Mailbox): List<MailMessage> {
        val db = readableDatabase
        val baseMessages = ArrayList<MailMessage>()
        db.query(
            "messages",
            null,
            "mailbox = ?",
            arrayOf(mailbox.name),
            null,
            null,
            "sent_at_millis DESC, id DESC",
        ).use { c ->
            while (c.moveToNext()) {
                baseMessages.add(readMessageRow(c))
            }
        }
        if (baseMessages.isEmpty()) return baseMessages
        val attachmentsByMsg = listAttachmentsForMessages(db, baseMessages.map { it.id })
        return baseMessages.map { base ->
            base.copy(attachments = attachmentsByMsg[base.id].orEmpty())
        }
    }

    fun listStarredMessages(): List<MailMessage> {
        val db = readableDatabase
        val baseMessages = ArrayList<MailMessage>()
        db.query(
            "messages",
            null,
            "is_starred = 1 AND mailbox != ?",
            arrayOf(Mailbox.Deleted.name),
            null,
            null,
            "sent_at_millis DESC, id DESC",
        ).use { c ->
            while (c.moveToNext()) {
                baseMessages.add(readMessageRow(c))
            }
        }
        if (baseMessages.isEmpty()) return baseMessages
        val attachmentsByMsg = listAttachmentsForMessages(db, baseMessages.map { it.id })
        return baseMessages.map { base ->
            base.copy(attachments = attachmentsByMsg[base.id].orEmpty())
        }
    }

    fun searchMessages(query: String): List<MailMessage> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val pattern = "%$trimmed%"
        val db = readableDatabase
        val baseMessages = ArrayList<MailMessage>()
        db.query(
            "messages",
            null,
            "mailbox != ? AND (subject LIKE ? OR from_name LIKE ? OR from_address LIKE ? OR to_json LIKE ? OR body_text LIKE ?)",
            arrayOf(Mailbox.Deleted.name, pattern, pattern, pattern, pattern, pattern),
            null,
            null,
            "sent_at_millis DESC, id DESC",
            "100",
        ).use { c ->
            while (c.moveToNext()) {
                baseMessages.add(readMessageRow(c))
            }
        }
        if (baseMessages.isEmpty()) return baseMessages
        val attachmentsByMsg = listAttachmentsForMessages(db, baseMessages.map { it.id })
        return baseMessages.map { base ->
            base.copy(attachments = attachmentsByMsg[base.id].orEmpty())
        }
    }

    fun getMessage(id: Long): MailMessage? {
        val db = readableDatabase
        return db.query(
            "messages",
            null,
            "id = ?",
            arrayOf(id.toString()),
            null,
            null,
            null,
        ).use { c ->
            if (!c.moveToFirst()) null
            else {
                val base = readMessageRow(c)
                base.copy(attachments = listAttachments(db, base.id))
            }
        }
    }

    /**
     * Inserts or updates a synced remote message keyed by `(mailbox, remote_uid)` (or `message_id_header`).
     * Preserves local `pictures_loaded` opt-in and returns `(messageId, wasInserted)`.
     */
    fun upsertSyncedMessage(message: MailMessage): Pair<Long, Boolean> {
        val db = writableDatabase
        val existing = findExistingMessage(db, message)
        if (existing != null) {
            val values = messageToValues(
                message.copy(
                    id = existing.id,
                    originMailbox = existing.originMailbox ?: message.originMailbox,
                    isStarred = existing.isStarred || message.isStarred,
                    picturesLoaded = existing.picturesLoaded || message.picturesLoaded,
                ),
            )
            db.update("messages", values, "id = ?", arrayOf(existing.id.toString()))
            if (message.attachments.isNotEmpty() && existing.attachments.isEmpty()) {
                replaceAttachments(db, existing.id, message.attachments)
            }
            return existing.id to false
        }

        val id = db.insertOrThrow("messages", null, messageToValues(message))
        replaceAttachments(db, id, message.attachments)
        return id to true
    }

    fun insertMessage(message: MailMessage): Long {
        val db = writableDatabase
        val id = db.insertOrThrow("messages", null, messageToValues(message))
        replaceAttachments(db, id, message.attachments)
        return id
    }

    fun updateMessage(message: MailMessage) {
        val db = writableDatabase
        db.update("messages", messageToValues(message), "id = ?", arrayOf(message.id.toString()))
        replaceAttachments(db, message.id, message.attachments)
    }

    fun markRead(messageId: Long) {
        val cv = ContentValues().apply { put("is_new", 0) }
        writableDatabase.update("messages", cv, "id = ?", arrayOf(messageId.toString()))
    }

    fun markUnread(messageId: Long) {
        val cv = ContentValues().apply { put("is_new", 1) }
        writableDatabase.update("messages", cv, "id = ?", arrayOf(messageId.toString()))
    }

    fun setStarred(messageId: Long, starred: Boolean) {
        val cv = ContentValues().apply { put("is_starred", if (starred) 1 else 0) }
        writableDatabase.update("messages", cv, "id = ?", arrayOf(messageId.toString()))
    }

    fun archiveMessage(messageId: Long, newRemoteUid: Long? = null): MailMessage? {
        val current = getMessage(messageId) ?: return null
        if (current.mailbox == Mailbox.Archive) return current
        val cv = ContentValues().apply {
            put("origin_mailbox", current.mailbox.name)
            put("mailbox", Mailbox.Archive.name)
            if (newRemoteUid != null) put("remote_uid", newRemoteUid) else putNull("remote_uid")
        }
        writableDatabase.update("messages", cv, "id = ?", arrayOf(messageId.toString()))
        return getMessage(messageId)
    }

    fun setPicturesLoaded(messageId: Long, loaded: Boolean) {
        val cv = ContentValues().apply { put("pictures_loaded", if (loaded) 1 else 0) }
        writableDatabase.update("messages", cv, "id = ?", arrayOf(messageId.toString()))
    }

    fun updateAttachmentLocalPath(attachmentId: Long, localPath: String) {
        val cv = ContentValues().apply { put("local_path", localPath) }
        writableDatabase.update("attachments", cv, "id = ?", arrayOf(attachmentId.toString()))
    }

    /**
     * 1-step soft Delete: records [originMailbox], moves message to [Mailbox.Deleted], and
     * replaces `remote_uid` with [newRemoteUid] (`null` until Trash UID is confirmed via
     * `[COPYUID]` or Trash sync, so source-mailbox UIDs are never reused against Trash).
     */
    fun softDelete(messageId: Long, newRemoteUid: Long? = null): MailMessage? {
        val current = getMessage(messageId) ?: return null
        if (current.mailbox == Mailbox.Deleted) return current
        val cv = ContentValues().apply {
            put("origin_mailbox", current.mailbox.name)
            put("mailbox", Mailbox.Deleted.name)
            put("is_new", 0)
            if (newRemoteUid != null) put("remote_uid", newRemoteUid) else putNull("remote_uid")
        }
        writableDatabase.update("messages", cv, "id = ?", arrayOf(messageId.toString()))
        return getMessage(messageId)
    }

    /**
     * 1-step Put back: returns a deleted message to its recorded [originMailbox] (default Inbox)
     * and replaces `remote_uid` with [newRemoteUid] (`null` until confirmed in destination mailbox).
     */
    fun putBack(messageId: Long, newRemoteUid: Long? = null): MailMessage? {
        val current = getMessage(messageId) ?: return null
        val target = current.originMailbox ?: Mailbox.Inbox
        val cv = ContentValues().apply {
            put("mailbox", target.name)
            putNull("origin_mailbox")
            if (newRemoteUid != null) put("remote_uid", newRemoteUid) else putNull("remote_uid")
        }
        writableDatabase.update("messages", cv, "id = ?", arrayOf(messageId.toString()))
        return getMessage(messageId)
    }

    /** Updates the confirmed server `remote_uid` for [messageId] (or clears it when `null`). */
    fun updateRemoteUid(messageId: Long, remoteUid: Long?) {
        val cv = ContentValues().apply {
            if (remoteUid != null) put("remote_uid", remoteUid) else putNull("remote_uid")
        }
        writableDatabase.update("messages", cv, "id = ?", arrayOf(messageId.toString()))
    }

    /** Permanently removes one message from local SQLite (and cascades its attachment rows). */
    fun eraseMessage(messageId: Long) {
        writableDatabase.delete("messages", "id = ?", arrayOf(messageId.toString()))
    }

    /** Permanently removes all messages in [Mailbox.Deleted] from local SQLite. */
    fun eraseAllDeleted(): List<MailMessage> {
        val deleted = listMessages(Mailbox.Deleted)
        writableDatabase.delete("messages", "mailbox = ?", arrayOf(Mailbox.Deleted.name))
        return deleted
    }

    /** Clears all local cached messages (used when removing an account). */
    fun clearAll() {
        writableDatabase.delete("attachments", null, null)
        writableDatabase.delete("messages", null, null)
    }

    private fun findExistingMessage(db: SQLiteDatabase, message: MailMessage): MailMessage? {
        if (message.remoteUid != null) {
            db.query(
                "messages",
                null,
                "mailbox = ? AND remote_uid = ?",
                arrayOf(message.mailbox.name, message.remoteUid.toString()),
                null,
                null,
                null,
            ).use { c ->
                if (c.moveToFirst()) {
                    val base = readMessageRow(c)
                    return base.copy(attachments = listAttachments(db, base.id))
                }
            }
        }
        if (!message.messageIdHeader.isNullOrBlank()) {
            db.query(
                "messages",
                null,
                "mailbox = ? AND message_id_header = ?",
                arrayOf(message.mailbox.name, message.messageIdHeader),
                null,
                null,
                null,
            ).use { c ->
                if (c.moveToFirst()) {
                    val base = readMessageRow(c)
                    return base.copy(attachments = listAttachments(db, base.id))
                }
            }
        }
        return null
    }

    private fun replaceAttachments(db: SQLiteDatabase, messageId: Long, attachments: List<MailAttachment>) {
        db.delete("attachments", "message_id = ?", arrayOf(messageId.toString()))
        for (att in attachments) {
            val cv = ContentValues().apply {
                put("message_id", messageId)
                put("part_id", att.partId)
                put("file_name", att.fileName)
                put("mime_type", att.mimeType)
                put("size_bytes", att.sizeBytes)
                put("local_path", att.localPath)
                put("content_id", att.contentId)
                put("is_inline", if (att.isInline) 1 else 0)
            }
            db.insertOrThrow("attachments", null, cv)
        }
    }

    private fun listAttachmentsForMessages(
        db: SQLiteDatabase,
        messageIds: List<Long>,
    ): Map<Long, List<MailAttachment>> {
        val grouped = HashMap<Long, ArrayList<MailAttachment>>(messageIds.size)
        for (chunk in messageIds.chunked(500)) {
            val placeholders = chunk.joinToString(",") { "?" }
            val args = chunk.map { it.toString() }.toTypedArray()
            db.query(
                "attachments",
                null,
                "message_id IN ($placeholders)",
                args,
                null,
                null,
                "id ASC",
            ).use { c ->
                val idIdx = c.getColumnIndexOrThrow("id")
                val msgIdIdx = c.getColumnIndexOrThrow("message_id")
                val partIdx = c.getColumnIndexOrThrow("part_id")
                val nameIdx = c.getColumnIndexOrThrow("file_name")
                val mimeIdx = c.getColumnIndexOrThrow("mime_type")
                val sizeIdx = c.getColumnIndexOrThrow("size_bytes")
                val pathIdx = c.getColumnIndexOrThrow("local_path")
                val cidIdx = c.getColumnIndexOrThrow("content_id")
                val inlineIdx = c.getColumnIndexOrThrow("is_inline")
                while (c.moveToNext()) {
                    val msgId = c.getLong(msgIdIdx)
                    grouped.getOrPut(msgId) { ArrayList() }.add(
                        MailAttachment(
                            id = c.getLong(idIdx),
                            messageId = msgId,
                            partId = c.getString(partIdx),
                            fileName = c.getString(nameIdx),
                            mimeType = c.getString(mimeIdx),
                            sizeBytes = c.getLong(sizeIdx),
                            localPath = c.getString(pathIdx),
                            contentId = c.getString(cidIdx),
                            isInline = c.getInt(inlineIdx) != 0,
                        ),
                    )
                }
            }
        }
        return grouped
    }

    private fun listAttachments(db: SQLiteDatabase, messageId: Long): List<MailAttachment> {
        val out = ArrayList<MailAttachment>()
        db.query(
            "attachments",
            null,
            "message_id = ?",
            arrayOf(messageId.toString()),
            null,
            null,
            "id ASC",
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    MailAttachment(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        messageId = messageId,
                        partId = c.getString(c.getColumnIndexOrThrow("part_id")),
                        fileName = c.getString(c.getColumnIndexOrThrow("file_name")),
                        mimeType = c.getString(c.getColumnIndexOrThrow("mime_type")),
                        sizeBytes = c.getLong(c.getColumnIndexOrThrow("size_bytes")),
                        localPath = c.getString(c.getColumnIndexOrThrow("local_path")),
                        contentId = c.getString(c.getColumnIndexOrThrow("content_id")),
                        isInline = c.getInt(c.getColumnIndexOrThrow("is_inline")) != 0,
                    ),
                )
            }
        }
        return out
    }

    private fun messageToValues(m: MailMessage): ContentValues = ContentValues().apply {
        if (m.remoteUid != null) put("remote_uid", m.remoteUid) else putNull("remote_uid")
        put("message_id_header", m.messageIdHeader)
        put("in_reply_to", m.inReplyTo)
        put("references_header", m.references)
        put("mailbox", m.mailbox.name)
        put("origin_mailbox", m.originMailbox?.name)
        put("from_name", m.from.name)
        put("from_address", m.from.address)
        put("to_json", encodeAddressList(m.to))
        put("cc_json", encodeAddressList(m.cc))
        put("subject", m.subject)
        put("sent_at_millis", m.sentAtMillis)
        put("is_new", if (m.isNew) 1 else 0)
        put("is_starred", if (m.isStarred) 1 else 0)
        put("is_automated", if (m.isAutomated) 1 else 0)
        put("body_text", m.bodyText)
        put("raw_html", m.rawHtml)
        put("has_remote_images", if (m.hasRemoteImages) 1 else 0)
        put("remote_image_urls_json", encodeStringList(m.remoteImageUrls))
        put("pictures_loaded", if (m.picturesLoaded) 1 else 0)
    }

    private fun readMessageRow(c: Cursor): MailMessage {
        val uidIdx = c.getColumnIndexOrThrow("remote_uid")
        val remoteUid = if (c.isNull(uidIdx)) null else c.getLong(uidIdx)
        val originStr = c.getString(c.getColumnIndexOrThrow("origin_mailbox"))
        return MailMessage(
            id = c.getLong(c.getColumnIndexOrThrow("id")),
            remoteUid = remoteUid,
            messageIdHeader = c.getString(c.getColumnIndexOrThrow("message_id_header")),
            inReplyTo = c.getString(c.getColumnIndexOrThrow("in_reply_to")),
            references = c.getString(c.getColumnIndexOrThrow("references_header")),
            mailbox = Mailbox.fromStorage(c.getString(c.getColumnIndexOrThrow("mailbox"))),
            originMailbox = originStr?.let { Mailbox.fromStorage(it) },
            from = MailAddress(
                name = c.getString(c.getColumnIndexOrThrow("from_name")),
                address = c.getString(c.getColumnIndexOrThrow("from_address")),
            ),
            to = decodeAddressList(c.getString(c.getColumnIndexOrThrow("to_json"))),
            cc = decodeAddressList(c.getString(c.getColumnIndexOrThrow("cc_json"))),
            subject = c.getString(c.getColumnIndexOrThrow("subject")),
            sentAtMillis = c.getLong(c.getColumnIndexOrThrow("sent_at_millis")),
            isNew = c.getInt(c.getColumnIndexOrThrow("is_new")) != 0,
            isStarred = c.getColumnIndex("is_starred").let { idx -> idx >= 0 && c.getInt(idx) != 0 },
            isAutomated = c.getInt(c.getColumnIndexOrThrow("is_automated")) != 0,
            bodyText = c.getString(c.getColumnIndexOrThrow("body_text")),
            rawHtml = c.getString(c.getColumnIndexOrThrow("raw_html")),
            hasRemoteImages = c.getInt(c.getColumnIndexOrThrow("has_remote_images")) != 0,
            remoteImageUrls = decodeStringList(c.getString(c.getColumnIndexOrThrow("remote_image_urls_json"))),
            picturesLoaded = c.getInt(c.getColumnIndexOrThrow("pictures_loaded")) != 0,
        )
    }

    private fun encodeAddressList(list: List<MailAddress>): String {
        val arr = JSONArray()
        for (a in list) {
            arr.put(
                JSONObject().apply {
                    put("n", a.name ?: JSONObject.NULL)
                    put("a", a.address)
                },
            )
        }
        return arr.toString()
    }

    private fun decodeAddressList(raw: String?): List<MailAddress> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<MailAddress>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val name = if (obj.isNull("n")) null else obj.optString("n").takeIf { it.isNotEmpty() }
                val addr = obj.optString("a")
                out.add(MailAddress(name = name, address = addr))
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeStringList(list: List<String>): String {
        val arr = JSONArray()
        for (s in list) arr.put(s)
        return arr.toString()
    }

    private fun decodeStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                out.add(arr.getString(i))
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        const val DB_NAME = "vibe_mail.db"
        // Legacy r36 DB name migrated once to DB_NAME before SQLiteOpenHelper opens it.
        const val LEGACY_DB_NAME = "rams_mail.db"
        const val DB_VERSION = 3

        private fun prepareContext(context: Context, dbName: String): Context {
            if (dbName == DB_NAME) {
                StorageMigrations.migrateSqliteDatabase(context, LEGACY_DB_NAME, DB_NAME)
            }
            return context
        }
    }
}
