// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.vault

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * The vault on disk: one SQLite file in the app's private storage (no backup: allowBackup=false and
 * data_extraction_rules exclude everything). Field values are stored only as [FieldCrypto] output; item ids are
 * random UUIDs; the meta table holds the wrapped vault key and this device's id.
 */
class VaultDb(context: Context, name: String? = NAME) : SQLiteOpenHelper(context, name, null, VERSION), RecordStore {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE meta (k TEXT PRIMARY KEY, v BLOB NOT NULL)")
        db.execSQL("CREATE TABLE records (item TEXT NOT NULL, field TEXT NOT NULL, hlc TEXT NOT NULL, sealed BLOB NOT NULL, PRIMARY KEY (item, field))")
        db.execSQL("CREATE TABLE history (item TEXT NOT NULL, field TEXT NOT NULL, hlc TEXT NOT NULL, sealed BLOB NOT NULL, PRIMARY KEY (item, field, hlc))")
        createOutbox(db)
    }

    /** Version 2 (sync): the outbox of changes not uploaded yet. */
    private fun createOutbox(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE outbox (history INTEGER NOT NULL, item TEXT NOT NULL, field TEXT NOT NULL, hlc TEXT NOT NULL, PRIMARY KEY (history, item, field, hlc))")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion == 1 && newVersion == 2) createOutbox(db)
        else throw IllegalStateException("no upgrade path from $oldVersion to $newVersion")
    }

    fun meta(k: String): ByteArray? = readableDatabase.query("meta", arrayOf("v"), "k = ?", arrayOf(k), null, null, null).use {
        if (it.moveToFirst()) it.getBlob(0) else null
    }

    fun putMeta(values: Map<String, ByteArray>) = transaction {
        for ((k, v) in values) {
            writableDatabase.insertWithOnConflict("meta", null, ContentValues().apply { put("k", k); put("v", v) }, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun deleteMeta(k: String) { writableDatabase.delete("meta", "k = ?", arrayOf(k)) }

    /** Sync turned off: nothing waits for upload any more. */
    fun clearOutbox() { writableDatabase.delete("outbox", null, null) }

    override fun records(): List<Record> = query("records", null, null)

    override fun record(item: String, field: String): Record? =
        query("records", "item = ? AND field = ?", arrayOf(item, field)).singleOrNull()

    override fun put(record: Record, outgoing: Boolean) {
        writableDatabase.insertWithOnConflict("records", null, values(record), SQLiteDatabase.CONFLICT_REPLACE)
        if (outgoing && queueing) queue(false, record)
    }

    override fun history(item: String): List<Record> = query("history", "item = ?", arrayOf(item), "hlc")

    override fun allHistory(): List<Record> = query("history", null, null)

    override fun historyEntry(item: String, field: String, hlc: String): Record? =
        query("history", "item = ? AND field = ? AND hlc = ?", arrayOf(item, field, hlc)).singleOrNull()

    override fun addHistory(record: Record, outgoing: Boolean) {
        val row = writableDatabase.insertWithOnConflict("history", null, values(record), SQLiteDatabase.CONFLICT_IGNORE)
        if (row != -1L && outgoing && queueing) queue(true, record)
    }

    override fun replaceAll(records: List<Record>, history: List<Record>) = transaction {
        val db = writableDatabase
        db.delete("records", null, null)
        db.delete("history", null, null)
        for (r in records) db.insertOrThrow("records", null, values(r))
        for (r in history) db.insertOrThrow("history", null, values(r))
    }

    /** Sync is set up: writes are queued for upload. Kept in meta so it survives restarts. */
    override var queueing: Boolean
        get() = queueingCache ?: (meta(META_QUEUEING)?.contentEquals(byteArrayOf(1)) == true).also { queueingCache = it }
        set(v) { putMeta(mapOf(META_QUEUEING to byteArrayOf(if (v) 1 else 0))); queueingCache = v }
    @Volatile private var queueingCache: Boolean? = null

    override fun outbox(limit: Int): List<Outgoing> =
        readableDatabase.query("outbox", arrayOf("history", "item", "field", "hlc"), null, null, null, null, "rowid", limit.toString()).use {
            buildList { while (it.moveToNext()) add(Outgoing(it.getInt(0) == 1, it.getString(1), it.getString(2), it.getString(3))) }
        }

    override fun sent(done: List<Outgoing>) = transaction {
        for (o in done) {
            writableDatabase.delete("outbox", "history = ? AND item = ? AND field = ? AND hlc = ?",
                arrayOf(if (o.history) "1" else "0", o.item, o.field, o.hlc))
        }
    }

    override fun queueAll() = transaction {
        val db = writableDatabase
        db.execSQL("INSERT OR IGNORE INTO outbox (history, item, field, hlc) SELECT 0, item, field, hlc FROM records")
        db.execSQL("INSERT OR IGNORE INTO outbox (history, item, field, hlc) SELECT 1, item, field, hlc FROM history")
    }

    private fun queue(history: Boolean, r: Record) {
        writableDatabase.insertWithOnConflict("outbox", null, ContentValues().apply {
            put("history", if (history) 1 else 0); put("item", r.item); put("field", r.field); put("hlc", r.hlc)
        }, SQLiteDatabase.CONFLICT_IGNORE)
    }

    private fun query(table: String, where: String?, args: Array<String>?, order: String? = null): List<Record> =
        readableDatabase.query(table, arrayOf("item", "field", "hlc", "sealed"), where, args, null, null, order).use {
            buildList { while (it.moveToNext()) add(Record(it.getString(0), it.getString(1), it.getString(2), it.getBlob(3))) }
        }

    override fun <T> transaction(block: () -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val r = block()
            db.setTransactionSuccessful()
            return r
        } finally {
            db.endTransaction()
        }
    }

    private fun values(r: Record) = ContentValues().apply {
        put("item", r.item); put("field", r.field); put("hlc", r.hlc); put("sealed", r.sealed)
    }

    companion object {
        const val NAME = "vault.db"
        private const val VERSION = 2
        const val META_WRAPPED = "wrapped_key"
        const val META_IV = "wrapped_iv"
        const val META_DEVICE = "device"
        const val META_QUEUEING = "sync_queueing"
    }
}
