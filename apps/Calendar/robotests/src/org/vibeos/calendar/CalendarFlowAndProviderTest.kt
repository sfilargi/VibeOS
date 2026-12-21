/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import android.app.Notification
import android.app.NotificationManager
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Tests real CalendarProviderRepository CRUD/RRULE/Reminder/soft-Delete/Put-back/Erase logic,
 * CalendarReminderReceiver notification posting, and end-to-end VibeOS v5 Compose UI navigation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class CalendarFlowAndProviderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val zone = ZoneId.of("UTC")
    private val nowMillis = ZonedDateTime.of(2026, 12, 13, 20, 10, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun providerRepositoryRoundTripSaveDeletePutBackErase() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val fakeProvider = FakeCalendarContentProvider()
        val info = ProviderInfo().apply { authority = CalendarContract.AUTHORITY }
        Robolectric.buildContentProvider(FakeCalendarContentProvider::class.java)
            .create(info)
        Shadows.shadowOf(context.contentResolver).let {
            org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(
                CalendarContract.AUTHORITY,
                fakeProvider,
            )
        }

        val repo = CalendarProviderRepository(context)
        try {
            val draft = EventDraft(
                title = "Design review",
                place = "Studio",
                day = LocalDate.of(2026, 12, 14),
                allDay = false,
                startHour = 9,
                startMinute = 30,
                endHour = 11,
                endMinute = 0,
                repeat = RepeatRule.Weekly,
                alert = AlertOption.FifteenMin,
            )

            val savedId = repo.saveEvent(draft, zone)
            assertNotNull("saveEvent should insert into CalendarProvider", savedId)
            assertEquals(1, fakeProvider.calendars.size)
            assertEquals("FREQ=WEEKLY", fakeProvider.events[savedId]?.getAsString(CalendarContract.Events.RRULE))
            assertEquals("PT1H30M", fakeProvider.events[savedId]?.getAsString(CalendarContract.Events.DURATION))
            assertNull(
                "Recurring events must leave DTEND null per CalendarProvider/RFC 5545",
                fakeProvider.events[savedId]?.get(CalendarContract.Events.DTEND),
            )
            assertEquals(15, fakeProvider.reminders[savedId])

            val next = repo.queryNextEvent(nowMillis, zone)
            assertNotNull("Next event should be visible to Calendar/Launcher/Lockscreen", next)
            assertEquals("Design review", next!!.title)

            val loaded = repo.queryEventById(savedId!!)
            assertNotNull(loaded)
            assertEquals(15, loaded!!.alertMinutes)
            assertEquals("FREQ=WEEKLY", loaded.rrule)

            // Calendar visibility toggle and local calendar creation
            val calId = repo.createLocalCalendar("Work", zone)
            assertNotNull(calId)
            assertTrue(repo.setCalendarVisible(calId!!, false))
            assertEquals(0, fakeProvider.calendars[calId]?.getAsInteger(CalendarContract.Calendars.VISIBLE))

            // 1-step soft Delete removes from CalendarProvider and preserves in CalendarDeletedStore
            assertTrue(repo.softDeleteEvent(loaded, nowMillis))
            assertTrue(fakeProvider.events.isEmpty())
            assertEquals(1, repo.listDeletedEvents().size)

            // Read-only / missing event delete returning 0 must NOT insert a duplicate ghost in Deleted
            assertEquals(false, repo.softDeleteEvent(loaded, nowMillis))
            assertEquals(1, repo.listDeletedEvents().size)

            // 1-step Put back restores to CalendarProvider and clears Deleted
            val deletedId = repo.listDeletedEvents().first().id
            val restoredId = repo.putBackDeletedEvent(deletedId, zone)
            assertNotNull(restoredId)
            assertEquals(1, fakeProvider.events.size)
            assertTrue(repo.listDeletedEvents().isEmpty())

            // Editing a synced event on a secondary calendar preserves CALENDAR_ID and custom RRULE
            val syncedId = 99L
            fakeProvider.events[syncedId] = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, 7L)
                put(CalendarContract.Events.TITLE, "Synced standup")
                put(CalendarContract.Events.DTSTART, loaded.startMillis)
                put(CalendarContract.Events.DURATION, "PT30M")
                put(CalendarContract.Events.RRULE, "FREQ=DAILY;INTERVAL=2")
                put(CalendarContract.Events.ALL_DAY, 0)
                put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
            }
            val syncedLoaded = repo.queryEventById(syncedId)!!
            val editedDraft = CalendarMath.draftFromEvent(syncedLoaded, zone).copy(title = "Renamed standup")
            assertEquals(syncedId, repo.saveEvent(editedDraft, zone))
            assertEquals(7L, fakeProvider.events[syncedId]?.getAsLong(CalendarContract.Events.CALENDAR_ID))
            assertEquals("FREQ=DAILY;INTERVAL=2", fakeProvider.events[syncedId]?.getAsString(CalendarContract.Events.RRULE))
            fakeProvider.events.remove(syncedId)

            // Delete again and permanently Erase
            val restored = repo.queryEventById(restoredId!!)!!
            assertTrue(repo.softDeleteEvent(restored, nowMillis))
            assertEquals(1, repo.eraseAllDeletedEvents())
            assertTrue(repo.listDeletedEvents().isEmpty())
        } finally {
            repo.close()
        }
    }

    @Test
    fun reminderReceiverPostsLedgerNotificationForFiringAlert() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val fakeProvider = FakeCalendarContentProvider()
        val alarmTime = ZonedDateTime.of(2026, 12, 14, 9, 15, 0, 0, zone).toInstant().toEpochMilli()
        val beginTime = ZonedDateTime.of(2026, 12, 14, 9, 30, 0, 0, zone).toInstant().toEpochMilli()
        fakeProvider.alerts.add(
            FakeCalendarContentProvider.AlertRow(
                id = 7L,
                eventId = 42L,
                title = "Design review",
                location = "Studio",
                beginMillis = beginTime,
                allDay = false,
                alarmTime = alarmTime,
                state = CalendarContract.CalendarAlerts.STATE_SCHEDULED,
            ),
        )
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(
            CalendarContract.AUTHORITY,
            fakeProvider,
        )

        val intent = Intent(CalendarContract.ACTION_EVENT_REMINDER).apply {
            data = Uri.parse("content://com.android.calendar/$alarmTime")
        }
        CalendarReminderReceiver().onReceive(context, intent)

        val nm = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(nm)
        assertEquals(1, shadowNm.allNotifications.size)
        val notif = shadowNm.allNotifications.first()
        assertEquals(Notification.CATEGORY_REMINDER, notif.category)
        assertEquals("Design review", notif.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(notif.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("Studio"))
        assertEquals(CalendarContract.CalendarAlerts.STATE_FIRED, fakeProvider.alerts.first().state)
    }

    @Test
    fun interactiveV5UiFlowCreateViewDeletePutBackAndSwitchTabs() {
        val store = InMemoryCalendarStore()
        var route by mutableStateOf<CalendarRoute>(
            CalendarRoute.Month(YearMonth.of(2026, 12), LocalDate.of(2026, 12, 13)),
        )
        var settings by mutableStateOf(CalendarSettings())
        var revision by mutableIntStateOf(0)

        composeRule.setContent {
            CalendarApp(
                store = store,
                route = route,
                nowMillis = nowMillis,
                zone = zone,
                settings = settings,
                revision = revision,
                ioDispatcher = Dispatchers.Unconfined,
                onRouteChange = { route = it },
                onSettingsChange = { settings = it },
                onDataChanged = { revision++ },
                onCloseApp = {},
            )
        }

        // Start on December Month view -> tap floating New event button
        composeRule.onNodeWithText("December").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("New event").performClick()

        // Fill title, pick start time via keypad, and Save
        composeRule.onNodeWithContentDescription("Title").performTextInput("Haircut")
        composeRule.onNodeWithText("Starts").performClick()
        composeRule.onNodeWithContentDescription("1").performClick()
        composeRule.onNodeWithContentDescription("0").performClick()
        composeRule.onNodeWithContentDescription("3").performClick()
        composeRule.onNodeWithContentDescription("0").performClick()
        composeRule.onNodeWithText("Done").performClick()
        composeRule.onNodeWithText("Save").performClick()

        // Lands on Schedule view showing created event -> open CalEvent detail -> Delete
        composeRule.onNodeWithText("Haircut").assertIsDisplayed()
        composeRule.onNodeWithText("Haircut").performClick()
        composeRule.onNodeWithContentDescription("Delete event").performClick()

        // Schedule is now empty -> open Calendar settings -> Deleted -> Haircut -> Put back
        composeRule.onNodeWithText("Nothing planned").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Calendar settings").performClick()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        composeRule.onNodeWithText("Deleted").performScrollTo().performClick()
        composeRule.onNodeWithText("Haircut").performClick()
        composeRule.onNodeWithText("Put back").performClick()

        // Restored! Back on Schedule showing Haircut again, and tabs switch cleanly.
        composeRule.onNodeWithText("Haircut").assertIsDisplayed()
        composeRule.onNodeWithText("Week").performClick()
        composeRule.onNodeWithText("Day").performClick()
        composeRule.onNodeWithText("Month").performClick()
        composeRule.onNodeWithText("Haircut").assertIsDisplayed()
    }

    @Test
    fun legacyCalendarDeletedDb_migratesOnceAndIsIdempotent() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        ctx.deleteDatabase(CalendarDeletedStore.DB_NAME)
        val legacyFile = ctx.getDatabasePath(CalendarDeletedStore.LEGACY_DB_NAME)
        legacyFile.parentFile?.mkdirs()
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(legacyFile, null).use { db ->
            db.execSQL("CREATE TABLE legacy_probe (x INTEGER)")
        }
        assertTrue(legacyFile.exists())
        CalendarDeletedStore(ctx).use { it.readableDatabase }
        assertFalse(legacyFile.exists())
        assertTrue(ctx.getDatabasePath(CalendarDeletedStore.DB_NAME).exists())
    }
}

private class InMemoryCalendarStore : CalendarStore {
    private var nextId = 1L
    private val active = mutableListOf<CalendarEvent>()
    private val deleted = mutableListOf<CalendarEvent>()
    private val calendars = mutableListOf(
        CalendarAccount(1L, "Personal", visible = true, writable = true, isPrimary = true),
        CalendarAccount(2L, "Work", visible = true, writable = true, isPrimary = false),
    )

    override fun queryMonthSummary(yearMonth: YearMonth, zone: ZoneId): MonthSummary {
        val byDay = queryMonthEvents(yearMonth, zone)
        return MonthSummary(byDay.keys, byDay.values.flatten().distinctBy { it.id }.size)
    }

    override fun queryMonthEvents(
        yearMonth: YearMonth,
        zone: ZoneId,
        showDeclined: Boolean,
    ): Map<Int, List<CalendarEvent>> {
        val byDay = mutableMapOf<Int, MutableList<CalendarEvent>>()
        for (ev in active) {
            for (d in CalendarMath.eventDaysInMonth(ev, yearMonth, zone)) {
                byDay.getOrPut(d) { mutableListOf() }.add(ev)
            }
        }
        return byDay
    }

    override fun queryDayEvents(
        date: LocalDate,
        zone: ZoneId,
        showDeclined: Boolean,
    ): List<CalendarEvent> =
        active.filter { CalendarMath.eventOccursOnDate(it, date, zone) }
            .sortedWith(compareByDescending<CalendarEvent> { it.allDay }.thenBy { it.startMillis })

    override fun queryRangeEvents(
        startDate: LocalDate,
        endDateInclusive: LocalDate,
        zone: ZoneId,
        showDeclined: Boolean,
    ): List<CalendarEvent> {
        val rangeStart = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val rangeEnd = endDateInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return active.filter { it.startMillis < rangeEnd && it.endMillis > rangeStart }
            .sortedBy { it.startMillis }
    }

    override fun queryNextEvent(nowMillis: Long, zone: ZoneId): CalendarEvent? =
        active.filter { !it.allDay && it.startMillis >= nowMillis }.minByOrNull { it.startMillis }

    override fun queryEventById(eventId: Long): CalendarEvent? = active.firstOrNull { it.id == eventId }

    override fun queryCalendars(): List<CalendarAccount> = calendars.toList()

    override fun setCalendarVisible(calendarId: Long, visible: Boolean): Boolean {
        val idx = calendars.indexOfFirst { it.id == calendarId }
        if (idx < 0) return false
        calendars[idx] = calendars[idx].copy(visible = visible)
        return true
    }

    override fun createLocalCalendar(displayName: String, zone: ZoneId): Long? {
        val id = (calendars.maxOfOrNull { it.id } ?: 0L) + 1L
        calendars.add(CalendarAccount(id, displayName.trim(), visible = true, writable = true))
        return id
    }

    override fun saveEvent(draft: EventDraft, zone: ZoneId): Long? {
        if (!draft.canSave) return null
        val (start, end) = CalendarMath.draftBounds(draft, zone)
        val id = draft.editingEventId ?: nextId++
        active.removeAll { it.id == id }
        active.add(
            CalendarEvent(
                id = id,
                title = draft.title.trim(),
                location = draft.place.trim(),
                description = draft.description.trim(),
                startMillis = start,
                endMillis = end,
                allDay = draft.allDay,
                rrule = draft.effectiveRrule(),
                alertMinutes = draft.effectiveAlertMinutes(),
                timeZone = zone.id,
                calendarName = draft.calendarName.ifBlank { "Personal" },
                availability = draft.availability,
                attendees = draft.attendees,
            ),
        )
        return id
    }

    override fun softDeleteEvent(event: CalendarEvent, nowMillis: Long): Boolean {
        val removed = active.removeAll { it.id == event.id }
        if (removed) deleted.add(0, event.copy(deletedAtMillis = nowMillis))
        return removed
    }

    override fun listDeletedEvents(): List<CalendarEvent> = deleted.toList()

    override fun putBackDeletedEvent(deletedId: Long, zone: ZoneId): Long? {
        val ev = deleted.firstOrNull { it.id == deletedId } ?: return null
        deleted.removeAll { it.id == deletedId }
        val newId = nextId++
        active.add(ev.copy(id = newId, deletedAtMillis = null))
        return newId
    }

    override fun eraseAllDeletedEvents(): Int {
        val n = deleted.size
        deleted.clear()
        return n
    }

    override fun close() = Unit
}

private class FakeCalendarContentProvider : ContentProvider() {
    data class AlertRow(
        val id: Long,
        val eventId: Long,
        val title: String,
        val location: String,
        val beginMillis: Long,
        val allDay: Boolean,
        val alarmTime: Long,
        var state: Int,
    )

    val calendars = mutableMapOf<Long, ContentValues>()
    val events = mutableMapOf<Long, ContentValues>()
    val reminders = mutableMapOf<Long, Int>()
    val alerts = mutableListOf<AlertRow>()
    private var nextId = 1L

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val path = uri.path.orEmpty()
        return when {
            path.startsWith("/calendars") -> {
                val cols = projection ?: arrayOf(
                    CalendarContract.Calendars._ID,
                    CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Calendars.ACCOUNT_NAME,
                    CalendarContract.Calendars.VISIBLE,
                    CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
                    CalendarContract.Calendars.IS_PRIMARY,
                )
                val c = MatrixCursor(cols)
                calendars.forEach { (id, v) ->
                    val row = cols.map<String, Any?> { col ->
                        when (col) {
                            CalendarContract.Calendars._ID -> id
                            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME ->
                                v.getAsString(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME) ?: "Calendar"
                            CalendarContract.Calendars.ACCOUNT_NAME ->
                                v.getAsString(CalendarContract.Calendars.ACCOUNT_NAME) ?: "local"
                            CalendarContract.Calendars.VISIBLE ->
                                v.getAsInteger(CalendarContract.Calendars.VISIBLE) ?: 1
                            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL ->
                                v.getAsInteger(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
                                    ?: CalendarContract.Calendars.CAL_ACCESS_OWNER
                            CalendarContract.Calendars.IS_PRIMARY ->
                                v.getAsInteger(CalendarContract.Calendars.IS_PRIMARY) ?: 0
                            else -> null
                        }
                    }.toTypedArray()
                    c.addRow(row)
                }
                c
            }
            path.startsWith("/instances/when") -> {
                val c = MatrixCursor(
                    arrayOf(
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
                    ),
                )
                for ((id, ev) in events) {
                    val start = ev.getAsLong(CalendarContract.Events.DTSTART) ?: 0L
                    val end = ev.getAsLong(CalendarContract.Events.DTEND) ?: (start + 3_600_000L)
                    c.addRow(
                        arrayOf(
                            id,
                            ev.getAsLong(CalendarContract.Events.CALENDAR_ID) ?: 1L,
                            ev.getAsString(CalendarContract.Events.TITLE) ?: "",
                            ev.getAsString(CalendarContract.Events.EVENT_LOCATION) ?: "",
                            ev.getAsString(CalendarContract.Events.DESCRIPTION) ?: "",
                            start,
                            end,
                            ev.getAsInteger(CalendarContract.Events.ALL_DAY) ?: 0,
                            ev.getAsString(CalendarContract.Events.RRULE),
                            ev.getAsString(CalendarContract.Events.EVENT_TIMEZONE) ?: "UTC",
                        ),
                    )
                }
                c
            }
            path.startsWith("/events") -> {
                val id = runCatching { ContentUris.parseId(uri) }.getOrDefault(-1L)
                val c = MatrixCursor(
                    arrayOf(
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
                    ),
                )
                val ev = events[id]
                if (ev != null) {
                    c.addRow(
                        arrayOf(
                            id,
                            ev.getAsLong(CalendarContract.Events.CALENDAR_ID) ?: 1L,
                            ev.getAsString(CalendarContract.Events.TITLE) ?: "",
                            ev.getAsString(CalendarContract.Events.EVENT_LOCATION) ?: "",
                            ev.getAsString(CalendarContract.Events.DESCRIPTION) ?: "",
                            ev.getAsLong(CalendarContract.Events.DTSTART) ?: 0L,
                            ev.getAsLong(CalendarContract.Events.DTEND),
                            ev.getAsInteger(CalendarContract.Events.ALL_DAY) ?: 0,
                            ev.getAsString(CalendarContract.Events.RRULE),
                            ev.getAsString(CalendarContract.Events.DURATION),
                            ev.getAsString(CalendarContract.Events.EVENT_TIMEZONE) ?: "UTC",
                            ev.getAsInteger(CalendarContract.Events.AVAILABILITY) ?: 0,
                            ev.getAsInteger(CalendarContract.Events.SELF_ATTENDEE_STATUS),
                        ),
                    )
                }
                c
            }
            path.startsWith("/reminders") -> {
                val eventId = selectionArgs?.firstOrNull()?.toLongOrNull()
                val c = MatrixCursor(arrayOf(CalendarContract.Reminders.MINUTES))
                val min = eventId?.let { reminders[it] }
                if (min != null) c.addRow(arrayOf(min))
                c
            }
            path.startsWith("/attendees") -> {
                MatrixCursor(
                    arrayOf(
                        CalendarContract.Attendees.ATTENDEE_NAME,
                        CalendarContract.Attendees.ATTENDEE_EMAIL,
                        CalendarContract.Attendees.ATTENDEE_STATUS,
                        CalendarContract.Attendees.ATTENDEE_RELATIONSHIP,
                    ),
                )
            }
            path.startsWith("/calendar_alerts") -> {
                val alarmTime = selectionArgs?.firstOrNull()?.toLongOrNull()
                val c = MatrixCursor(
                    arrayOf(
                        CalendarContract.CalendarAlerts._ID,
                        CalendarContract.CalendarAlerts.EVENT_ID,
                        CalendarContract.CalendarAlerts.TITLE,
                        CalendarContract.CalendarAlerts.EVENT_LOCATION,
                        CalendarContract.CalendarAlerts.BEGIN,
                        CalendarContract.CalendarAlerts.ALL_DAY,
                    ),
                )
                alerts.filter {
                    alarmTime != null && it.alarmTime <= alarmTime &&
                        it.state == CalendarContract.CalendarAlerts.STATE_SCHEDULED
                }.forEach { a ->
                    c.addRow(
                        arrayOf(a.id, a.eventId, a.title, a.location, a.beginMillis, if (a.allDay) 1 else 0),
                    )
                }
                c
            }
            else -> MatrixCursor(emptyArray())
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        val v = values ?: return null
        val id = nextId++
        val path = uri.path.orEmpty()
        when {
            path.startsWith("/calendars") -> calendars[id] = ContentValues(v)
            path.startsWith("/events") -> events[id] = ContentValues(v)
            path.startsWith("/reminders") -> {
                val evId = v.getAsLong(CalendarContract.Reminders.EVENT_ID) ?: return null
                val mins = v.getAsInteger(CalendarContract.Reminders.MINUTES) ?: return null
                reminders[evId] = mins
            }
        }
        return ContentUris.withAppendedId(uri, id)
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int {
        val v = values ?: return 0
        val path = uri.path.orEmpty()
        return when {
            path.startsWith("/calendars") -> {
                val id = ContentUris.parseId(uri)
                val existing = calendars[id] ?: return 0
                existing.putAll(v)
                1
            }
            path.startsWith("/events") -> {
                val id = ContentUris.parseId(uri)
                val existing = events[id] ?: return 0
                existing.putAll(v)
                1
            }
            path.startsWith("/calendar_alerts") -> {
                val id = selectionArgs?.firstOrNull()?.toLongOrNull()
                val state = v.getAsInteger(CalendarContract.CalendarAlerts.STATE) ?: return 0
                alerts.filter { it.id == id }.forEach { it.state = state }
                1
            }
            else -> 0
        }
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        val path = uri.path.orEmpty()
        return when {
            path.startsWith("/events") -> {
                val id = ContentUris.parseId(uri)
                if (events.remove(id) != null) 1 else 0
            }
            path.startsWith("/reminders") -> {
                val evId = selectionArgs?.firstOrNull()?.toLongOrNull() ?: return 0
                if (reminders.remove(evId) != null) 1 else 0
            }
            else -> 0
        }
    }

    override fun getType(uri: Uri): String? = null
}
