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
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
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
 * CalendarReminderReceiver notification posting, and end-to-end Compose UI navigation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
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
        // Register our stateful instance directly via ShadowContentResolver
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
    fun interactiveUiFlowCreateEditDeletePutBackAndErase() {
        val store = InMemoryCalendarStore()
        var route by mutableStateOf<CalendarRoute>(CalendarRoute.Month(YearMonth.of(2026, 12)))
        var revision by mutableIntStateOf(0)

        composeRule.setContent {
            CalendarApp(
                store = store,
                route = route,
                nowMillis = nowMillis,
                zone = zone,
                revision = revision,
                onRouteChange = { route = it },
                onDataChanged = { revision++ },
                onCloseApp = {},
            )
        }

        // Start on December 2026 -> tap New event
        composeRule.onNodeWithText("December 2026").assertIsDisplayed()
        composeRule.onNodeWithText("New event").performClick()

        // Fill title, pick start time via Keypad, and Save
        composeRule.onNodeWithContentDescription("Title").performTextInput("Haircut")
        composeRule.onNodeWithText("Starts").performClick()
        composeRule.onNodeWithText("1").performClick()
        composeRule.onNodeWithText("0").performClick()
        composeRule.onNodeWithText("3").performClick()
        composeRule.onNodeWithText("0").performClick()
        composeRule.onNodeWithText("Done").performClick()
        composeRule.onNodeWithText("Save").performClick()

        // Lands on Day view showing the created event -> open detail -> Delete
        composeRule.onNodeWithText("Haircut").assertIsDisplayed()
        composeRule.onNodeWithText("Haircut").performClick()
        composeRule.onNodeWithText("Delete").performClick()

        // Day is now empty; go back to Month -> Deleted -> Put back
        composeRule.onNodeWithText("No events.").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back to Calendar").performClick()
        composeRule.onNodeWithText("Deleted").performClick()
        composeRule.onNodeWithText("Haircut").performClick()
        composeRule.onNodeWithText("Put back").performClick()

        // Restored! Month now shows 1 event again.
        composeRule.onNodeWithText("1 event").assertIsDisplayed()
    }
}

private class InMemoryCalendarStore : CalendarStore {
    private var nextId = 1L
    private val active = mutableListOf<CalendarEvent>()
    private val deleted = mutableListOf<CalendarEvent>()

    override fun queryMonthSummary(yearMonth: YearMonth, zone: ZoneId): MonthSummary {
        val days = mutableSetOf<Int>()
        var count = 0
        for (ev in active) {
            val d = CalendarMath.eventDaysInMonth(ev, yearMonth, zone)
            if (d.isNotEmpty()) {
                days.addAll(d)
                count++
            }
        }
        return MonthSummary(days, count)
    }

    override fun queryDayEvents(date: LocalDate, zone: ZoneId): List<CalendarEvent> =
        active.filter { CalendarMath.eventOccursOnDate(it, date, zone) }
            .sortedWith(compareByDescending<CalendarEvent> { it.allDay }.thenBy { it.startMillis })

    override fun queryNextEvent(nowMillis: Long, zone: ZoneId): CalendarEvent? =
        active.filter { !it.allDay && it.startMillis >= nowMillis }.minByOrNull { it.startMillis }

    override fun queryEventById(eventId: Long): CalendarEvent? = active.firstOrNull { it.id == eventId }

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
                rrule = draft.repeat.rrule,
                alertMinutes = draft.alert.minutes,
                timeZone = zone.id,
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
                val c = MatrixCursor(arrayOf(CalendarContract.Calendars._ID))
                calendars.keys.forEach { c.addRow(arrayOf(it)) }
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
