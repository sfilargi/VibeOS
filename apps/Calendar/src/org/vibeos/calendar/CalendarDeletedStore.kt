/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.vibeos.design.StorageMigrations

/**
 * Local SQLite store holding soft-deleted calendar events so 1-step Delete removes an event from
 * CalendarProvider immediately while allowing 1-step Put back or 2-step permanent Erase.
 * Never auto-emptied (DESIGN-RULES.md Rule 13).
 */
class CalendarDeletedStore(context: Context) :
    SQLiteOpenHelper(prepareContext(context), DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_DELETED (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_CALENDAR_ID INTEGER NOT NULL,
                $COL_TITLE TEXT NOT NULL,
                $COL_LOCATION TEXT NOT NULL,
                $COL_DESCRIPTION TEXT NOT NULL,
                $COL_ATTENDEES TEXT NOT NULL,
                $COL_START_MILLIS INTEGER NOT NULL,
                $COL_END_MILLIS INTEGER NOT NULL,
                $COL_ALL_DAY INTEGER NOT NULL,
                $COL_RRULE TEXT,
                $COL_ALERT_MINUTES INTEGER,
                $COL_TIME_ZONE TEXT NOT NULL,
                $COL_DELETED_AT INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun insertDeleted(event: CalendarEvent, deletedAtMillis: Long): Long {
        val values = ContentValues().apply {
            put(COL_CALENDAR_ID, event.calendarId)
            put(COL_TITLE, event.title)
            put(COL_LOCATION, event.location)
            put(COL_DESCRIPTION, event.description)
            put(COL_ATTENDEES, event.attendees.joinToString("\n"))
            put(COL_START_MILLIS, event.startMillis)
            put(COL_END_MILLIS, event.endMillis)
            put(COL_ALL_DAY, if (event.allDay) 1 else 0)
            if (event.rrule != null) put(COL_RRULE, event.rrule) else putNull(COL_RRULE)
            if (event.alertMinutes != null) put(COL_ALERT_MINUTES, event.alertMinutes) else putNull(COL_ALERT_MINUTES)
            put(COL_TIME_ZONE, event.timeZone)
            put(COL_DELETED_AT, deletedAtMillis)
        }
        return writableDatabase.insertOrThrow(TABLE_DELETED, null, values)
    }

    fun listDeleted(): List<CalendarEvent> {
        val out = mutableListOf<CalendarEvent>()
        readableDatabase.query(
            TABLE_DELETED,
            null,
            null,
            null,
            null,
            null,
            "$COL_DELETED_AT DESC, $COL_ID DESC",
        ).use { c ->
            val idxId = c.getColumnIndexOrThrow(COL_ID)
            val idxCal = c.getColumnIndexOrThrow(COL_CALENDAR_ID)
            val idxTitle = c.getColumnIndexOrThrow(COL_TITLE)
            val idxLoc = c.getColumnIndexOrThrow(COL_LOCATION)
            val idxDesc = c.getColumnIndexOrThrow(COL_DESCRIPTION)
            val idxAtt = c.getColumnIndexOrThrow(COL_ATTENDEES)
            val idxStart = c.getColumnIndexOrThrow(COL_START_MILLIS)
            val idxEnd = c.getColumnIndexOrThrow(COL_END_MILLIS)
            val idxAllDay = c.getColumnIndexOrThrow(COL_ALL_DAY)
            val idxRrule = c.getColumnIndexOrThrow(COL_RRULE)
            val idxAlert = c.getColumnIndexOrThrow(COL_ALERT_MINUTES)
            val idxTz = c.getColumnIndexOrThrow(COL_TIME_ZONE)
            val idxDel = c.getColumnIndexOrThrow(COL_DELETED_AT)
            while (c.moveToNext()) {
                val rawAttendees = c.getString(idxAtt).orEmpty()
                val attendees = if (rawAttendees.isBlank()) {
                    emptyList()
                } else {
                    rawAttendees.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
                }
                out.add(
                    CalendarEvent(
                        id = c.getLong(idxId),
                        calendarId = c.getLong(idxCal),
                        title = c.getString(idxTitle),
                        location = c.getString(idxLoc),
                        description = c.getString(idxDesc),
                        attendees = attendees,
                        startMillis = c.getLong(idxStart),
                        endMillis = c.getLong(idxEnd),
                        allDay = c.getInt(idxAllDay) != 0,
                        rrule = if (c.isNull(idxRrule)) null else c.getString(idxRrule),
                        alertMinutes = if (c.isNull(idxAlert)) null else c.getInt(idxAlert),
                        timeZone = c.getString(idxTz),
                        deletedAtMillis = c.getLong(idxDel),
                    ),
                )
            }
        }
        return out
    }

    fun getDeleted(deletedId: Long): CalendarEvent? = listDeleted().firstOrNull { it.id == deletedId }

    fun removeDeleted(deletedId: Long): Boolean =
        writableDatabase.delete(TABLE_DELETED, "$COL_ID = ?", arrayOf(deletedId.toString())) > 0

    fun eraseAll(): Int = writableDatabase.delete(TABLE_DELETED, null, null)

    companion object {
        const val DB_NAME = "vibe_calendar_deleted.db"
        // Legacy r36 DB name migrated once to DB_NAME before SQLiteOpenHelper opens it.
        const val LEGACY_DB_NAME = "rams_calendar_deleted.db"
        private const val DB_VERSION = 1

        private fun prepareContext(context: Context): Context {
            StorageMigrations.migrateSqliteDatabase(context, LEGACY_DB_NAME, DB_NAME)
            return context
        }
        private const val TABLE_DELETED = "deleted_events"
        private const val COL_ID = "_id"
        private const val COL_CALENDAR_ID = "calendar_id"
        private const val COL_TITLE = "title"
        private const val COL_LOCATION = "location"
        private const val COL_DESCRIPTION = "description"
        private const val COL_ATTENDEES = "attendees"
        private const val COL_START_MILLIS = "start_millis"
        private const val COL_END_MILLIS = "end_millis"
        private const val COL_ALL_DAY = "all_day"
        private const val COL_RRULE = "rrule"
        private const val COL_ALERT_MINUTES = "alert_minutes"
        private const val COL_TIME_ZONE = "time_zone"
        private const val COL_DELETED_AT = "deleted_at"
    }
}
