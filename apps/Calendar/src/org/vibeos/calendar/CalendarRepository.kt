/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.CalendarContract
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Read/write abstraction over Android's system CalendarProvider + local soft-deleted store.
 */
interface CalendarStore {
    fun queryMonthSummary(yearMonth: YearMonth, zone: ZoneId): MonthSummary
    fun queryDayEvents(date: LocalDate, zone: ZoneId): List<CalendarEvent>
    fun queryNextEvent(nowMillis: Long, zone: ZoneId): CalendarEvent?
    fun queryEventById(eventId: Long): CalendarEvent?
    fun saveEvent(draft: EventDraft, zone: ZoneId): Long?
    fun softDeleteEvent(event: CalendarEvent, nowMillis: Long): Boolean
    fun listDeletedEvents(): List<CalendarEvent>
    fun putBackDeletedEvent(deletedId: Long, zone: ZoneId): Long?
    fun eraseAllDeletedEvents(): Int
    fun close()
}

data class MonthSummary(
    val eventDays: Set<Int>,
    val eventCount: Int,
)

/**
 * Production repository backed by `CalendarContract` (`CalendarProvider`) and [CalendarDeletedStore].
 */
class CalendarProviderRepository(
    private val context: Context,
    private val deletedStore: CalendarDeletedStore = CalendarDeletedStore(context),
) : CalendarStore {

    private val resolver = context.contentResolver

    override fun queryMonthSummary(yearMonth: YearMonth, zone: ZoneId): MonthSummary {
        // Pad by 1 day on each side so UTC all-day events are never clipped by local timezone offset.
        val rangeStart = yearMonth.atDay(1).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rangeEnd = yearMonth.atEndOfMonth().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val instances = queryInstancesInRange(rangeStart, rangeEnd)
        val days = mutableSetOf<Int>()
        var count = 0
        for (ev in instances) {
            val evDays = CalendarMath.eventDaysInMonth(ev, yearMonth, zone)
            if (evDays.isNotEmpty()) {
                days.addAll(evDays)
                count++
            }
        }
        return MonthSummary(eventDays = days, eventCount = count)
    }

    override fun queryDayEvents(date: LocalDate, zone: ZoneId): List<CalendarEvent> {
        val rangeStart = date.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rangeEnd = date.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        return queryInstancesInRange(rangeStart, rangeEnd)
            .filter { CalendarMath.eventOccursOnDate(it, date, zone) }
            .sortedWith(compareByDescending<CalendarEvent> { it.allDay }.thenBy { it.startMillis })
    }

    override fun queryNextEvent(nowMillis: Long, zone: ZoneId): CalendarEvent? {
        val horizonEnd = nowMillis + NEXT_EVENT_WINDOW_MS
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
            ContentUris.appendId(this, nowMillis)
            ContentUris.appendId(this, horizonEnd)
        }.build()
        return runCatching {
            resolver.query(
                uri,
                INSTANCE_PROJECTION,
                "${CalendarContract.Instances.ALL_DAY} = 0 AND ${CalendarContract.Instances.BEGIN} >= ? AND $VISIBLE_INSTANCE_SELECTION",
                arrayOf(nowMillis.toString()),
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                readInstanceRow(cursor)
            }
        }.getOrNull()
    }

    override fun queryEventById(eventId: Long): CalendarEvent? {
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        val base = runCatching {
            resolver.query(uri, EVENT_PROJECTION, null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                val start = c.getLong(5)
                val rawEnd = if (c.isNull(6)) 0L else c.getLong(6)
                val allDay = c.getInt(7) != 0
                val duration = if (c.isNull(9)) null else c.getString(9)
                val end = if (rawEnd > start) {
                    rawEnd
                } else {
                    start + CalendarMath.parseRfc5545DurationMillis(duration, allDay)
                }
                CalendarEvent(
                    id = c.getLong(0),
                    calendarId = c.getLong(1),
                    title = c.getString(2).orEmpty(),
                    location = c.getString(3).orEmpty(),
                    description = c.getString(4).orEmpty(),
                    startMillis = start,
                    endMillis = end,
                    allDay = allDay,
                    rrule = if (c.isNull(8)) null else c.getString(8),
                    timeZone = c.getString(10).orEmpty().ifEmpty { ZoneId.systemDefault().id },
                )
            }
        }.getOrNull() ?: return null

        val attendees = queryAttendees(eventId)
        val alertMinutes = queryFirstReminderMinutes(eventId)
        return base.copy(attendees = attendees, alertMinutes = alertMinutes)
    }

    override fun saveEvent(draft: EventDraft, zone: ZoneId): Long? {
        if (!draft.canSave) return null
        val editingId = draft.editingEventId
        val insertCalendarId = if (editingId == null) {
            ensureWritableCalendarId() ?: return null
        } else {
            null
        }
        val (startMillis, endMillis) = CalendarMath.draftBounds(draft, zone)
        val eventTz = if (draft.allDay) ZoneOffset.UTC.id else zone.id
        val rrule = draft.effectiveRrule()
        val alertMinutes = draft.effectiveAlertMinutes()

        val values = ContentValues().apply {
            if (insertCalendarId != null) {
                put(CalendarContract.Events.CALENDAR_ID, insertCalendarId)
            }
            put(CalendarContract.Events.TITLE, draft.title.trim())
            put(CalendarContract.Events.EVENT_LOCATION, draft.place.trim())
            put(CalendarContract.Events.DESCRIPTION, draft.description.trim())
            put(CalendarContract.Events.ALL_DAY, if (draft.allDay) 1 else 0)
            put(CalendarContract.Events.DTSTART, startMillis)
            put(CalendarContract.Events.EVENT_TIMEZONE, eventTz)
            if (rrule != null) {
                put(CalendarContract.Events.RRULE, rrule)
                put(
                    CalendarContract.Events.DURATION,
                    CalendarMath.rfc5545Duration(startMillis, endMillis, draft.allDay),
                )
                putNull(CalendarContract.Events.DTEND)
            } else {
                putNull(CalendarContract.Events.RRULE)
                putNull(CalendarContract.Events.DURATION)
                put(CalendarContract.Events.DTEND, endMillis)
            }
            put(CalendarContract.Events.HAS_ALARM, if (alertMinutes != null) 1 else 0)
        }

        val eventId = runCatching {
            if (editingId != null) {
                val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, editingId)
                val updated = resolver.update(uri, values, null, null)
                if (updated > 0) editingId else null
            } else {
                val inserted = resolver.insert(CalendarContract.Events.CONTENT_URI, values)
                inserted?.let { ContentUris.parseId(it) }
            }
        }.getOrNull() ?: return null

        replaceReminder(eventId, alertMinutes)
        return eventId
    }

    override fun softDeleteEvent(event: CalendarEvent, nowMillis: Long): Boolean {
        val full = queryEventById(event.id) ?: event
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id)
        val deletedRows = runCatching {
            resolver.delete(uri, null, null)
        }.getOrDefault(0)
        if (deletedRows <= 0) return false
        deletedStore.insertDeleted(full, nowMillis)
        return true
    }

    override fun listDeletedEvents(): List<CalendarEvent> = deletedStore.listDeleted()

    override fun putBackDeletedEvent(deletedId: Long, zone: ZoneId): Long? {
        val deleted = deletedStore.getDeleted(deletedId) ?: return null
        val calendarId = if (isCalendarWritable(deleted.calendarId)) {
            deleted.calendarId
        } else {
            ensureWritableCalendarId() ?: deleted.calendarId
        }
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, deleted.title)
            put(CalendarContract.Events.EVENT_LOCATION, deleted.location)
            put(CalendarContract.Events.DESCRIPTION, deleted.description)
            put(CalendarContract.Events.ALL_DAY, if (deleted.allDay) 1 else 0)
            put(CalendarContract.Events.DTSTART, deleted.startMillis)
            put(CalendarContract.Events.EVENT_TIMEZONE, deleted.timeZone)
            if (deleted.rrule != null) {
                put(CalendarContract.Events.RRULE, deleted.rrule)
                put(
                    CalendarContract.Events.DURATION,
                    CalendarMath.rfc5545Duration(deleted.startMillis, deleted.endMillis, deleted.allDay),
                )
                putNull(CalendarContract.Events.DTEND)
            } else {
                put(CalendarContract.Events.DTEND, deleted.endMillis)
            }
            put(CalendarContract.Events.HAS_ALARM, if (deleted.alertMinutes != null) 1 else 0)
        }
        val restoredId = runCatching {
            resolver.insert(CalendarContract.Events.CONTENT_URI, values)?.let { ContentUris.parseId(it) }
        }.getOrNull() ?: return null

        replaceReminder(restoredId, deleted.alertMinutes)
        restoreAttendees(restoredId, deleted.attendees)
        deletedStore.removeDeleted(deletedId)
        return restoredId
    }

    override fun eraseAllDeletedEvents(): Int = deletedStore.eraseAll()

    override fun close() {
        deletedStore.close()
    }

    private fun queryInstancesInRange(startMillis: Long, endMillis: Long): List<CalendarEvent> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
            ContentUris.appendId(this, startMillis)
            ContentUris.appendId(this, endMillis)
        }.build()
        return runCatching {
            resolver.query(
                uri,
                INSTANCE_PROJECTION,
                VISIBLE_INSTANCE_SELECTION,
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                val list = mutableListOf<CalendarEvent>()
                while (cursor.moveToNext()) {
                    list.add(readInstanceRow(cursor))
                }
                list
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun readInstanceRow(cursor: android.database.Cursor): CalendarEvent = CalendarEvent(
        id = cursor.getLong(0),
        calendarId = cursor.getLong(1),
        title = cursor.getString(2).orEmpty(),
        location = cursor.getString(3).orEmpty(),
        description = cursor.getString(4).orEmpty(),
        startMillis = cursor.getLong(5),
        endMillis = cursor.getLong(6),
        allDay = cursor.getInt(7) != 0,
        rrule = if (cursor.isNull(8)) null else cursor.getString(8),
        timeZone = cursor.getString(9).orEmpty().ifEmpty { ZoneId.systemDefault().id },
    )

    private fun queryAttendees(eventId: Long): List<String> = runCatching {
        resolver.query(
            CalendarContract.Attendees.CONTENT_URI,
            arrayOf(
                CalendarContract.Attendees.ATTENDEE_NAME,
                CalendarContract.Attendees.ATTENDEE_EMAIL,
            ),
            "${CalendarContract.Attendees.EVENT_ID} = ?",
            arrayOf(eventId.toString()),
            null,
        )?.use { c ->
            val names = mutableListOf<String>()
            while (c.moveToNext()) {
                val name = c.getString(0).orEmpty().trim()
                val email = c.getString(1).orEmpty().trim()
                val display = name.ifEmpty { email }
                if (display.isNotEmpty()) names.add(display)
            }
            names
        } ?: emptyList()
    }.getOrDefault(emptyList())

    private fun queryFirstReminderMinutes(eventId: Long): Int? = runCatching {
        resolver.query(
            CalendarContract.Reminders.CONTENT_URI,
            arrayOf(CalendarContract.Reminders.MINUTES),
            "${CalendarContract.Reminders.EVENT_ID} = ?",
            arrayOf(eventId.toString()),
            "${CalendarContract.Reminders.MINUTES} ASC",
        )?.use { c ->
            if (c.moveToFirst()) c.getInt(0) else null
        }
    }.getOrNull()

    private fun replaceReminder(eventId: Long, minutes: Int?) {
        runCatching {
            resolver.delete(
                CalendarContract.Reminders.CONTENT_URI,
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(eventId.toString()),
            )
            if (minutes != null) {
                val rv = ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, minutes)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                }
                resolver.insert(CalendarContract.Reminders.CONTENT_URI, rv)
            }
        }
    }

    private fun restoreAttendees(eventId: Long, attendees: List<String>) {
        if (attendees.isEmpty()) return
        runCatching {
            for (entry in attendees) {
                val trimmed = entry.trim()
                if (trimmed.isEmpty()) continue
                val av = ContentValues().apply {
                    put(CalendarContract.Attendees.EVENT_ID, eventId)
                    if (trimmed.contains("@")) {
                        put(CalendarContract.Attendees.ATTENDEE_EMAIL, trimmed)
                    } else {
                        put(CalendarContract.Attendees.ATTENDEE_NAME, trimmed)
                    }
                    put(
                        CalendarContract.Attendees.ATTENDEE_RELATIONSHIP,
                        CalendarContract.Attendees.RELATIONSHIP_ATTENDEE,
                    )
                    put(
                        CalendarContract.Attendees.ATTENDEE_TYPE,
                        CalendarContract.Attendees.TYPE_REQUIRED,
                    )
                }
                resolver.insert(CalendarContract.Attendees.CONTENT_URI, av)
            }
        }
    }

    private fun isCalendarWritable(calendarId: Long): Boolean {
        if (calendarId <= 0L) return false
        return runCatching {
            resolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID),
                "${CalendarContract.Calendars._ID} = ? AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND ${CalendarContract.Calendars.VISIBLE} = 1 AND ${CalendarContract.Calendars.DELETED} = 0",
                arrayOf(
                    calendarId.toString(),
                    CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString(),
                ),
                null,
            )?.use { it.moveToFirst() } ?: false
        }.getOrDefault(false)
    }

    /**
     * Returns the first writable visible calendar id, creating an offline local calendar if none exists.
     */
    internal fun ensureWritableCalendarId(): Long? {
        val existing = runCatching {
            resolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID),
                "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND ${CalendarContract.Calendars.VISIBLE} = 1 AND ${CalendarContract.Calendars.DELETED} = 0",
                arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
                "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars._ID} ASC",
            )?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else null
            }
        }.getOrNull()
        if (existing != null) return existing

        val syncUri: Uri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME)
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            .build()
        val values = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME)
            put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(CalendarContract.Calendars.NAME, LOCAL_CALENDAR_NAME)
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, LOCAL_CALENDAR_NAME)
            put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF262626.toInt())
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, LOCAL_ACCOUNT_NAME)
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            put(CalendarContract.Calendars.IS_PRIMARY, 1)
            put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, ZoneId.systemDefault().id)
        }
        return runCatching {
            resolver.insert(syncUri, values)?.let { ContentUris.parseId(it) }
        }.getOrNull()
    }

    companion object {
        private const val LOCAL_ACCOUNT_NAME = "local"
        private const val LOCAL_CALENDAR_NAME = "Calendar"
        private const val NEXT_EVENT_WINDOW_MS = 30L * 24L * 60L * 60L * 1000L

        private val VISIBLE_INSTANCE_SELECTION =
            "${CalendarContract.Instances.VISIBLE} = 1 " +
                "AND (${CalendarContract.Instances.STATUS} IS NULL OR ${CalendarContract.Instances.STATUS} != ${CalendarContract.Events.STATUS_CANCELED}) " +
                "AND (${CalendarContract.Instances.SELF_ATTENDEE_STATUS} IS NULL OR ${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED})"

        private val INSTANCE_PROJECTION = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DESCRIPTION,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.RRULE,
            CalendarContract.Instances.EVENT_TIMEZONE,
        )

        private val EVENT_PROJECTION = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.CALENDAR_ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.RRULE,
            CalendarContract.Events.DURATION,
            CalendarContract.Events.EVENT_TIMEZONE,
        )
    }
}
