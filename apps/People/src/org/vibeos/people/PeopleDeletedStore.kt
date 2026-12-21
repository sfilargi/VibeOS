/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import org.vibeos.design.StorageMigrations

/**
 * Local SQLite store holding soft-deleted people until the user taps "Put back" or completes
 * 2-step "Erase". Items are never auto-emptied.
 */
class PeopleDeletedStore(
    context: Context,
    dbName: String = DB_NAME,
) : SQLiteOpenHelper(prepareContext(context, dbName), dbName, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_DELETED (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                original_contact_id INTEGER NOT NULL,
                original_raw_contact_id INTEGER,
                name TEXT NOT NULL,
                company TEXT NOT NULL DEFAULT '',
                birthday TEXT NOT NULL DEFAULT '',
                starred INTEGER NOT NULL DEFAULT 0,
                phones_json TEXT NOT NULL,
                emails_json TEXT NOT NULL,
                addresses_json TEXT NOT NULL,
                note TEXT NOT NULL,
                deleted_at_millis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE $TABLE_DELETED ADD COLUMN company TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLE_DELETED ADD COLUMN birthday TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLE_DELETED ADD COLUMN starred INTEGER NOT NULL DEFAULT 0")
        }
    }

    /** Persist a soft-deleted [Person] snapshot and return the assigned row ID. */
    fun insert(person: Person, deletedAtMillis: Long): Long {
        val cv = ContentValues().apply {
            put("original_contact_id", person.id)
            if (person.rawContactId != null) {
                put("original_raw_contact_id", person.rawContactId)
            } else {
                putNull("original_raw_contact_id")
            }
            put("name", person.name)
            put("company", person.company)
            put("birthday", person.birthday)
            put("starred", if (person.starred) 1 else 0)
            put("phones_json", encodeLabeledList(person.phones))
            put("emails_json", encodeLabeledList(person.emails))
            put("addresses_json", encodeLabeledList(person.addresses))
            put("note", person.note)
            put("deleted_at_millis", deletedAtMillis)
        }
        return writableDatabase.insertOrThrow(TABLE_DELETED, null, cv)
    }

    /** Load all soft-deleted people, newest deleted first. */
    fun loadAll(): List<Person> {
        val result = mutableListOf<Person>()
        readableDatabase.query(
            TABLE_DELETED,
            null,
            null,
            null,
            null,
            null,
            "deleted_at_millis DESC, id DESC",
        ).use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow("id")
            val rawCol = cursor.getColumnIndexOrThrow("original_raw_contact_id")
            val nameCol = cursor.getColumnIndexOrThrow("name")
            val companyCol = cursor.getColumnIndex("company")
            val birthdayCol = cursor.getColumnIndex("birthday")
            val starredCol = cursor.getColumnIndex("starred")
            val phonesCol = cursor.getColumnIndexOrThrow("phones_json")
            val emailsCol = cursor.getColumnIndexOrThrow("emails_json")
            val addrCol = cursor.getColumnIndexOrThrow("addresses_json")
            val noteCol = cursor.getColumnIndexOrThrow("note")
            val deletedCol = cursor.getColumnIndexOrThrow("deleted_at_millis")
            while (cursor.moveToNext()) {
                result.add(
                    Person(
                        id = cursor.getLong(idCol),
                        rawContactId = if (cursor.isNull(rawCol)) null else cursor.getLong(rawCol),
                        name = cursor.getString(nameCol),
                        company = if (companyCol >= 0) cursor.getString(companyCol).orEmpty() else "",
                        birthday = if (birthdayCol >= 0) cursor.getString(birthdayCol).orEmpty() else "",
                        starred = starredCol >= 0 && cursor.getInt(starredCol) != 0,
                        phones = decodeLabeledList(cursor.getString(phonesCol)),
                        emails = decodeLabeledList(cursor.getString(emailsCol)),
                        addresses = decodeLabeledList(cursor.getString(addrCol)),
                        note = cursor.getString(noteCol),
                        deletedAtMillis = cursor.getLong(deletedCol),
                    ),
                )
            }
        }
        return result
    }

    /** Remove one entry (used when putting a person back into ContactsProvider). */
    fun remove(deletedRowId: Long): Boolean =
        writableDatabase.delete(TABLE_DELETED, "id = ?", arrayOf(deletedRowId.toString())) > 0

    /** Permanently erase all soft-deleted entries. */
    fun clearAll(): Int = writableDatabase.delete(TABLE_DELETED, null, null)

    companion object {
        const val DB_NAME = "vibe_people_deleted.db"
        // Legacy r36 DB name migrated once to DB_NAME before SQLiteOpenHelper opens it.
        const val LEGACY_DB_NAME = "rams_people_deleted.db"
        private const val DB_VERSION = 2
        private const val TABLE_DELETED = "deleted_people"

        private fun prepareContext(context: Context, dbName: String): Context {
            val appCtx = context.applicationContext
            if (dbName == DB_NAME) {
                StorageMigrations.migrateSqliteDatabase(appCtx, LEGACY_DB_NAME, DB_NAME)
            }
            return appCtx
        }

        internal fun encodeLabeledList(items: List<LabeledValue>): String {
            val array = JSONArray()
            for (item in items) {
                array.put(
                    JSONObject().apply {
                        put("value", item.value)
                        put("kind", item.kind)
                        put("isPrimary", item.isPrimary)
                    },
                )
            }
            return array.toString()
        }

        internal fun decodeLabeledList(json: String): List<LabeledValue> {
            if (json.isBlank()) return emptyList()
            val array = JSONArray(json)
            val result = ArrayList<LabeledValue>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                result.add(
                    LabeledValue(
                        id = 0L,
                        value = obj.optString("value", ""),
                        kind = obj.optString("kind", ""),
                        isPrimary = obj.optBoolean("isPrimary", false),
                    ),
                )
            }
            return result
        }
    }
}
