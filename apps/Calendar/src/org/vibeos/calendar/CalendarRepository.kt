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
import android.util.Log
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Read/write abstraction over Android's system CalendarProvider + local soft-deleted store.
 */
interface CalendarStore {
    fun queryMonthSummary(yearMonth: YearMonth, zone: ZoneId): MonthSummary
    fun queryMonthEvents(
        yearMonth: YearMonth,
        zone: ZoneId,
        showDeclined: Boolean = false,
    ): Map<Int, List<CalendarEvent>> = emptyMap()

    fun queryDayEvents(
        date: LocalDate,
        zone: ZoneId,
        showDeclined: Boolean = false,
    ): List<CalendarEvent>

    fun queryRangeEvents(
        startDate: LocalDate,
        endDateInclusive: LocalDate,
        zone: ZoneId,
        showDeclined: Boolean = false,
    ): List<CalendarEvent> = emptyList()

    fun queryNextEvent(nowMillis: Long, zone: ZoneId): CalendarEvent?
    fun queryEventById(eventId: Long): CalendarEvent?
    fun queryCalendars(): List<CalendarAccount> = emptyList()
    fun setCalendarVisible(calendarId: Long, visible: Boolean): Boolean = false
    fun createLocalCalendar(displayName: String, zone: ZoneId): Long? = null
    fun updateSelfRsvp(eventId: Long, choice: RsvpChoice): Boolean = false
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
        val byDay = queryMonthEvents(yearMonth, zone, showDeclined = false)
        val distinctIds = mutableSetOf<Pair<Long, Long>>()
        byDay.values.forEach { list ->
            list.forEach { distinctIds.add(it.id to it.startMillis) }
        }
        return MonthSummary(eventDays = byDay.keys, eventCount = distinctIds.size)
    }

    override fun queryMonthEvents(
        yearMonth: YearMonth,
        zone: ZoneId,
        showDeclined: Boolean,
    ): Map<Int, List<CalendarEvent>> {
        // Pad by 1 day on each side so UTC all-day events are never clipped by local timezone offset.
        val rangeStart = yearMonth.atDay(1).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rangeEnd = yearMonth.atEndOfMonth().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val instances = queryInstancesInRange(rangeStart, rangeEnd, showDeclined)
        val byDay = mutableMapOf<Int, MutableList<CalendarEvent>>()
        for (ev in instances) {
            val evDays = CalendarMath.eventDaysInMonth(ev, yearMonth, zone)
            for (d in evDays) {
                byDay.getOrPut(d) { mutableListOf() }.add(ev)
            }
        }
        return byDay.mapValues { (_, list) ->
            list.sortedWith(compareByDescending<CalendarEvent> { it.allDay }.thenBy { it.startMillis })
        }
    }

    override fun queryDayEvents(
        date: LocalDate,
        zone: ZoneId,
        showDeclined: Boolean,
    ): List<CalendarEvent> {
        val rangeStart = date.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rangeEnd = date.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        return queryInstancesInRange(rangeStart, rangeEnd, showDeclined)
            .filter { CalendarMath.eventOccursOnDate(it, date, zone) }
            .sortedWith(compareByDescending<CalendarEvent> { it.allDay }.thenBy { it.startMillis })
    }

    override fun queryRangeEvents(
        startDate: LocalDate,
        endDateInclusive: LocalDate,
        zone: ZoneId,
        showDeclined: Boolean,
    ): List<CalendarEvent> {
        val rangeStart = startDate.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rangeEnd = endDateInclusive.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        return queryInstancesInRange(rangeStart, rangeEnd, showDeclined)
            .sortedWith(compareBy<CalendarEvent> { it.startMillis }.thenByDescending { it.allDay })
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
        }.onFailure { Log.w(TAG, "queryNextEvent failed", it) }.getOrNull()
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
                val availability = if (c.columnCount > 11 && !c.isNull(11)) {
                    EventAvailability.fromProviderValue(c.getInt(11))
                } else {
                    EventAvailability.Busy
                }
                val selfStatus = if (c.columnCount > 12 && !c.isNull(12)) {
                    rsvpFromProviderStatus(c.getInt(12))
                } else {
                    null
                }
                val loc = c.getString(3).orEmpty()
                val desc = c.getString(4).orEmpty()
                CalendarEvent(
                    id = c.getLong(0),
                    calendarId = c.getLong(1),
                    title = c.getString(2).orEmpty(),
                    location = loc,
                    description = desc,
                    startMillis = start,
                    endMillis = end,
                    allDay = allDay,
                    rrule = if (c.isNull(8)) null else c.getString(8),
                    timeZone = c.getString(10).orEmpty().ifEmpty { ZoneId.systemDefault().id },
                    availability = availability,
                    selfRsvp = selfStatus,
                    conferenceUrl = CalendarMath.extractConferenceUrl(loc, desc),
                )
            }
        }.onFailure { Log.w(TAG, "queryEventById($eventId) failed", it) }.getOrNull() ?: return null

        val attendeeDetails = queryAttendeeDetails(eventId)
        val alertMinutes = queryFirstReminderMinutes(eventId)
        val calName = queryCalendarDisplayName(base.calendarId).ifEmpty { LOCAL_CALENDAR_NAME }
        return base.copy(
            attendees = attendeeDetails.map { it.displayName },
            attendeeDetails = attendeeDetails,
            alertMinutes = alertMinutes,
            calendarName = calName,
        )
    }

    override fun queryCalendars(): List<CalendarAccount> = runCatching {
        resolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            CALENDAR_PROJECTION,
            "${CalendarContract.Calendars.DELETED} = 0",
            null,
            "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars._ID} ASC",
        )?.use { c ->
            val list = mutableListOf<CalendarAccount>()
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val displayName = if (c.columnCount > 1) {
                    c.getString(1).orEmpty().ifBlank { LOCAL_CALENDAR_NAME }
                } else {
                    LOCAL_CALENDAR_NAME
                }
                val accountName = if (c.columnCount > 2) c.getString(2).orEmpty() else ""
                val visible = if (c.columnCount > 3) c.getInt(3) != 0 else true
                val access = if (c.columnCount > 4) {
                    c.getInt(4)
                } else {
                    CalendarContract.Calendars.CAL_ACCESS_OWNER
                }
                val primary = if (c.columnCount > 5) c.getInt(5) != 0 else false
                list.add(
                    CalendarAccount(
                        id = id,
                        displayName = displayName,
                        accountName = accountName,
                        visible = visible,
                        writable = access >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR,
                        isPrimary = primary,
                    ),
                )
            }
            list
        } ?: emptyList()
    }.onFailure { Log.w(TAG, "queryCalendars failed", it) }.getOrDefault(emptyList())

    override fun setCalendarVisible(calendarId: Long, visible: Boolean): Boolean = runCatching {
        val uri = ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendarId)
        val values = ContentValues().apply {
            put(CalendarContract.Calendars.VISIBLE, if (visible) 1 else 0)
        }
        resolver.update(uri, values, null, null) > 0
    }.onFailure { Log.w(TAG, "setCalendarVisible($calendarId) failed", it) }.getOrDefault(false)

    override fun createLocalCalendar(displayName: String, zone: ZoneId): Long? {
        val trimmed = displayName.trim()
        if (trimmed.isEmpty()) return null
        val syncUri: Uri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME)
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            .build()
        val values = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME)
            put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(CalendarContract.Calendars.NAME, trimmed)
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, trimmed)
            put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFFF4ECDB.toInt())
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, LOCAL_ACCOUNT_NAME)
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            put(CalendarContract.Calendars.IS_PRIMARY, 0)
            put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, zone.id)
        }
        return runCatching {
            resolver.insert(syncUri, values)?.let { ContentUris.parseId(it) }
        }.onFailure { Log.w(TAG, "createLocalCalendar failed", it) }.getOrNull()
    }

    override fun updateSelfRsvp(eventId: Long, choice: RsvpChoice): Boolean {
        val status = when (choice) {
            RsvpChoice.Yes -> CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED
            RsvpChoice.No -> CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED
            RsvpChoice.Maybe -> CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE
        }
        return runCatching {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            val values = ContentValues().apply {
                put(CalendarContract.Events.SELF_ATTENDEE_STATUS, status)
            }
            resolver.update(uri, values, null, null) > 0
        }.onFailure { Log.w(TAG, "updateSelfRsvp($eventId) failed", it) }.getOrDefault(false)
    }

    override fun saveEvent(draft: EventDraft, zone: ZoneId): Long? {
        if (!draft.canSave) return null
        val editingId = draft.editingEventId
        val insertCalendarId = if (editingId == null) {
            draft.calendarId?.takeIf { isCalendarWritable(it) }
                ?: ensureWritableCalendarId()
                ?: return null
        } else {
            null
        }
        val (startMillis, endMillis) = CalendarMath.draftBounds(draft, zone)
        val eventTz = when {
            draft.allDay -> ZoneOffset.UTC.id
            draft.timeZoneId.isNotBlank() -> draft.timeZoneId
            else -> zone.id
        }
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
            put(CalendarContract.Events.AVAILABILITY, draft.availability.providerValue)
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
        }.onFailure { Log.w(TAG, "saveEvent failed", it) }.getOrNull() ?: return null

        replaceReminder(eventId, alertMinutes)
        if (editingId == null && draft.attendees.isNotEmpty()) {
            restoreAttendees(eventId, draft.attendees)
        }
        return eventId
    }

    override fun softDeleteEvent(event: CalendarEvent, nowMillis: Long): Boolean {
        val full = queryEventById(event.id) ?: event
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id)
        val deletedRows = runCatching {
            resolver.delete(uri, null, null)
        }.onFailure { Log.w(TAG, "softDeleteEvent(${event.id}) failed", it) }.getOrDefault(0)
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
        }.onFailure { Log.w(TAG, "putBackDeletedEvent($deletedId) failed", it) }.getOrNull() ?: return null

        replaceReminder(restoredId, deleted.alertMinutes)
        restoreAttendees(restoredId, deleted.attendees)
        deletedStore.removeDeleted(deletedId)
        return restoredId
    }

    override fun eraseAllDeletedEvents(): Int = deletedStore.eraseAll()

    override fun close() {
        deletedStore.close()
    }

    private fun queryInstancesInRange(
        startMillis: Long,
        endMillis: Long,
        showDeclined: Boolean,
    ): List<CalendarEvent> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
            ContentUris.appendId(this, startMillis)
            ContentUris.appendId(this, endMillis)
        }.build()
        val selection = if (showDeclined) {
            VISIBLE_INSTANCE_INCLUDING_DECLINED
        } else {
            VISIBLE_INSTANCE_SELECTION
        }
        return runCatching {
            resolver.query(
                uri,
                INSTANCE_PROJECTION,
                selection,
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                val list = mutableListOf<CalendarEvent>()
                while (cursor.moveToNext()) {
                    list.add(readInstanceRow(cursor))
                }
                list
            } ?: emptyList()
        }.onFailure { Log.w(TAG, "queryInstancesInRange failed", it) }.getOrDefault(emptyList())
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

    private fun queryCalendarDisplayName(calendarId: Long): String = runCatching {
        resolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME),
            "${CalendarContract.Calendars._ID} = ?",
            arrayOf(calendarId.toString()),
            null,
        )?.use { c ->
            if (c.moveToFirst() && c.columnCount > 0) c.getString(0).orEmpty() else ""
        } ?: ""
    }.getOrDefault("")

    private fun queryAttendeeDetails(eventId: Long): List<EventAttendee> = runCatching {
        resolver.query(
            CalendarContract.Attendees.CONTENT_URI,
            arrayOf(
                CalendarContract.Attendees.ATTENDEE_NAME,
                CalendarContract.Attendees.ATTENDEE_EMAIL,
                CalendarContract.Attendees.ATTENDEE_STATUS,
                CalendarContract.Attendees.ATTENDEE_RELATIONSHIP,
            ),
            "${CalendarContract.Attendees.EVENT_ID} = ?",
            arrayOf(eventId.toString()),
            null,
        )?.use { c ->
            val list = mutableListOf<EventAttendee>()
            while (c.moveToNext()) {
                val name = c.getString(0).orEmpty().trim()
                val email = c.getString(1).orEmpty().trim()
                val display = name.ifEmpty { email }
                if (display.isEmpty()) continue
                val rel = if (c.columnCount > 3 && !c.isNull(3)) {
                    c.getInt(3)
                } else {
                    CalendarContract.Attendees.RELATIONSHIP_ATTENDEE
                }
                val rawStatus = if (c.columnCount > 2 && !c.isNull(2)) {
                    c.getInt(2)
                } else {
                    CalendarContract.Attendees.ATTENDEE_STATUS_INVITED
                }
                val status = if (rel == CalendarContract.Attendees.RELATIONSHIP_ORGANIZER) {
                    AttendeeStatus.Organizer
                } else {
                    when (rawStatus) {
                        CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED -> AttendeeStatus.Accepted
                        CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED -> AttendeeStatus.Declined
                        CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE -> AttendeeStatus.Tentative
                        else -> AttendeeStatus.Invited
                    }
                }
                list.add(EventAttendee(name = name, email = email, status = status))
            }
            list
        } ?: emptyList()
    }.onFailure { Log.w(TAG, "queryAttendeeDetails($eventId) failed", it) }.getOrDefault(emptyList())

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
        }.onFailure { Log.w(TAG, "replaceReminder($eventId) failed", it) }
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
        }.onFailure { Log.w(TAG, "restoreAttendees($eventId) failed", it) }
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
            put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFFF4ECDB.toInt())
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, LOCAL_ACCOUNT_NAME)
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            put(CalendarContract.Calendars.IS_PRIMARY, 1)
            put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, ZoneId.systemDefault().id)
        }
        return runCatching {
            resolver.insert(syncUri, values)?.let { ContentUris.parseId(it) }
        }.onFailure { Log.w(TAG, "ensureWritableCalendarId insert failed", it) }.getOrNull()
    }

    private fun rsvpFromProviderStatus(status: Int): RsvpChoice? = when (status) {
        CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED -> RsvpChoice.Yes
        CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED -> RsvpChoice.No
        CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE -> RsvpChoice.Maybe
        else -> null
    }

    companion object {
        private const val TAG = "CalendarRepository"
        private const val LOCAL_ACCOUNT_NAME = "local"
        private const val LOCAL_CALENDAR_NAME = "Calendar"
        private const val NEXT_EVENT_WINDOW_MS = 30L * 24L * 60L * 60L * 1000L

        private val VISIBLE_INSTANCE_INCLUDING_DECLINED =
            "${CalendarContract.Instances.VISIBLE} = 1 " +
                "AND (${CalendarContract.Instances.STATUS} IS NULL OR ${CalendarContract.Instances.STATUS} != ${CalendarContract.Events.STATUS_CANCELED})"

        private val VISIBLE_INSTANCE_SELECTION =
            "$VISIBLE_INSTANCE_INCLUDING_DECLINED " +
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
            CalendarContract.Events.AVAILABILITY,
            CalendarContract.Events.SELF_ATTENDEE_STATUS,
        )

        private val CALENDAR_PROJECTION = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.VISIBLE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.IS_PRIMARY,
        )
    }
}
