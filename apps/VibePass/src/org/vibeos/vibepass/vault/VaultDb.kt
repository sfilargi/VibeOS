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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw IllegalStateException("no upgrade path from $oldVersion to $newVersion")
    }

    fun meta(k: String): ByteArray? = readableDatabase.query("meta", arrayOf("v"), "k = ?", arrayOf(k), null, null, null).use {
        if (it.moveToFirst()) it.getBlob(0) else null
    }

    fun putMeta(values: Map<String, ByteArray>) = transaction {
        for ((k, v) in values) {
            writableDatabase.insertWithOnConflict("meta", null, ContentValues().apply { put("k", k); put("v", v) }, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    override fun records(): List<Record> = readableDatabase.query("records", arrayOf("item", "field", "hlc", "sealed"), null, null, null, null, null).use {
        buildList { while (it.moveToNext()) add(Record(it.getString(0), it.getString(1), it.getString(2), it.getBlob(3))) }
    }

    override fun put(record: Record) {
        writableDatabase.insertWithOnConflict("records", null, values(record), SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun history(item: String): List<Record> =
        readableDatabase.query("history", arrayOf("item", "field", "hlc", "sealed"), "item = ?", arrayOf(item), null, null, "hlc").use {
            buildList { while (it.moveToNext()) add(Record(it.getString(0), it.getString(1), it.getString(2), it.getBlob(3))) }
        }

    override fun addHistory(record: Record) {
        writableDatabase.insertWithOnConflict("history", null, values(record), SQLiteDatabase.CONFLICT_IGNORE)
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
        private const val VERSION = 1
        const val META_WRAPPED = "wrapped_key"
        const val META_IV = "wrapped_iv"
        const val META_DEVICE = "device"
    }
}
