/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import androidx.compose.runtime.Composable
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Robolectric Native Graphics (1272 x 2800 px @ 480 dpi) VibeOS v5 screenshot tests capturing all
 * 7 Calendar mockups (`CalMonth`, `CalWeek`, `CalDay`, `CalSchedule`, `CalEvent`, `CalNewEvent`,
 * `CalSettings`) through production `RamsCalendarLib` composables for offline pixelmatch scoring,
 * plus render checks for all native non-mockup v5 screens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class CalendarScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zoneId = "America/Los_Angeles"
    private val zone: ZoneId = ZoneId.of(zoneId)
    // Thursday, December 17, 2026 at 14:30 PST (matches Cal* mockups' date & active work hours)
    private val today: LocalDate = LocalDate.of(2026, 12, 17)
    private val december2026: YearMonth = YearMonth.of(2026, 12)
    private val captureZdt: ZonedDateTime = ZonedDateTime.of(2026, 12, 17, 14, 30, 0, 0, zone)
    private val captureEpochSec: Long = captureZdt.toEpochSecond()
    private val captureNowMillis: Long = captureZdt.toInstant().toEpochMilli()
    private val captureHour: Float = 14.5f

    private fun timed(
        id: Long,
        day: Int,
        startH: Int,
        startM: Int,
        endH: Int,
        endM: Int,
        title: String,
        location: String = "",
        rrule: String? = null,
        alertMinutes: Int? = null,
        calendarName: String = "Work",
        description: String = "",
        conferenceUrl: String? = null,
        attendees: List<EventAttendee> = emptyList(),
        selfRsvp: RsvpChoice? = null,
    ): CalendarEvent {
        val start = ZonedDateTime.of(2026, 12, day, startH, startM, 0, 0, zone)
        val end = if (endH == 24) {
            ZonedDateTime.of(2026, 12, day, 0, 0, 0, 0, zone).plusDays(1)
        } else {
            ZonedDateTime.of(2026, 12, day, endH, endM, 0, 0, zone)
        }
        return CalendarEvent(
            id = id,
            title = title,
            location = location,
            description = description,
            attendees = attendees.map { it.displayName },
            attendeeDetails = attendees,
            startMillis = start.toInstant().toEpochMilli(),
            endMillis = end.toInstant().toEpochMilli(),
            allDay = false,
            rrule = rrule,
            alertMinutes = alertMinutes,
            timeZone = zoneId,
            calendarName = calendarName,
            selfRsvp = selfRsvp,
            conferenceUrl = conferenceUrl,
        )
    }

    private fun allDay(id: Long, day: Int, title: String, location: String = ""): CalendarEvent {
        val (s, e) = CalendarMath.allDayUtcBounds(LocalDate.of(2026, 12, day))
        return CalendarEvent(
            id = id,
            title = title,
            location = location,
            startMillis = s,
            endMillis = e,
            allDay = true,
            timeZone = "UTC",
        )
    }

    private val designReviewEvent: CalendarEvent = timed(
        id = 7L,
        day = 17,
        startH = 15,
        startM = 30,
        endH = 16,
        endM = 30,
        title = "Design review",
        location = "Studio, 2nd floor",
        rrule = "FREQ=WEEKLY",
        alertMinutes = 10,
        calendarName = "Work",
        description = "Walk through the lock screen, home and Phone flows. Bring feedback on the action sliders.",
        conferenceUrl = "meet.example.com/design-review",
        attendees = listOf(
            EventAttendee("You", status = AttendeeStatus.Organizer, isSelf = true),
            EventAttendee("Priya", status = AttendeeStatus.Accepted),
            EventAttendee("Jonas", status = AttendeeStatus.Accepted),
            EventAttendee("Ben", status = AttendeeStatus.Invited),
        ),
        selfRsvp = RsvpChoice.Yes,
    )

    private val decemberEvents: List<CalendarEvent> = listOf(
        timed(1L, 10, 19, 0, 21, 0, "Book club", "Rosa\u2019s place"),
        allDay(2L, 14, "Nina\u2019s birthday"),
        timed(3L, 15, 10, 0, 11, 0, "1:1 with Ben", "Video call"),
        timed(4L, 16, 13, 0, 14, 30, "Workshop", "Studio"),
        timed(5L, 17, 9, 30, 9, 45, "Standup", "Video call"),
        timed(6L, 17, 12, 30, 13, 30, "Lunch with Priya", "Corner caf\u00E9"),
        designReviewEvent,
        timed(8L, 18, 10, 0, 11, 0, "Dentist", "12 Main Street"),
        timed(9L, 19, 9, 0, 12, 0, "Hike with Maya", "Ridge trail"),
        timed(10L, 20, 18, 0, 21, 0, "Dinner at Mom\u2019s", "12 Elm Street"),
        timed(11L, 21, 14, 0, 15, 0, "Team retro", "Studio"),
        allDay(12L, 24, "Christmas Eve"),
        allDay(13L, 25, "Christmas Day", "Holiday"),
        timed(14L, 31, 21, 0, 24, 0, "New Year\u2019s Eve party", "Jonas\u2019s place"),
    )

    private val eventsByDayOfMonth: Map<Int, List<CalendarEvent>> = decemberEvents.groupBy { ev ->
        if (ev.allDay) {
            CalendarMath.allDayStartDate(ev.startMillis).dayOfMonth
        } else {
            java.time.Instant.ofEpochMilli(ev.startMillis).atZone(zone).dayOfMonth
        }
    }

    private val weekDates: List<LocalDate> = CalendarMath.weekDatesContaining(today, WeekStart.Sunday)

    private val weekEventsByDate: Map<LocalDate, List<CalendarEvent>> = weekDates.associateWith { d ->
        eventsByDayOfMonth[d.dayOfMonth].orEmpty()
    }

    private val scheduleEventsByDate: Map<LocalDate, List<CalendarEvent>> =
        eventsByDayOfMonth
            .filterKeys { it >= today.dayOfMonth }
            .toSortedMap()
            .mapKeys { (d, _) -> LocalDate.of(2026, 12, d) }

    private val mockupCalendars: List<CalendarAccount> = listOf(
        CalendarAccount(1L, "Personal", visible = true),
        CalendarAccount(2L, "Work", visible = true),
        CalendarAccount(3L, "Birthdays", visible = true),
        CalendarAccount(4L, "Holidays in United States", visible = true),
        CalendarAccount(5L, "Holidays in Greece", visible = false),
    )

    private val v5Screens: List<Pair<String, @Composable () -> Unit>> = listOf(
        "CalMonth" to {
            CalMonthScreenContent(
                yearMonth = december2026,
                today = today,
                selectedDate = today,
                eventsByDay = eventsByDayOfMonth,
                zone = zone,
                nowMillis = captureNowMillis,
                weekStart = WeekStart.Sunday,
                showWeekNumber = false,
                dimPastEvents = false,
            )
        },
        "CalWeek" to {
            CalWeekScreenContent(
                weekDates = weekDates,
                today = today,
                eventsByDate = weekEventsByDate,
                zone = zone,
                nowMillis = captureNowMillis,
                currentHour = captureHour,
                dimPastEvents = false,
            )
        },
        "CalDay" to {
            CalDayScreenContent(
                date = today,
                today = today,
                events = eventsByDayOfMonth[today.dayOfMonth].orEmpty(),
                zone = zone,
                nowMillis = captureNowMillis,
                currentHour = captureHour,
                dimPastEvents = false,
                weatherSummary = "54\u00B0 Partly cloudy",
            )
        },
        "CalSchedule" to {
            CalScheduleScreenContent(
                anchorDate = today,
                today = today,
                eventsByDate = scheduleEventsByDate,
                zone = zone,
                nowMillis = captureNowMillis,
                dimPastEvents = false,
                footerNote = "January 1 \u00B7 New Year\u2019s Day",
            )
        },
        "CalEvent" to {
            CalEventScreenContent(
                event = designReviewEvent,
                zone = zone,
            )
        },
        "CalNewEvent" to {
            CalNewEventScreenContent(
                draft = EventDraft(
                    day = today,
                    startHour = 17,
                    startMinute = 0,
                    endHour = 18,
                    endMinute = 0,
                    repeat = RepeatRule.Once,
                    alert = AlertOption.ThirtyMin,
                    calendarName = "Work",
                    timeZoneId = zoneId,
                    availability = EventAvailability.Busy,
                ),
                calendarDisplayName = "Work",
                zone = zone,
            )
        },
        "CalSettings" to {
            CalSettingsScreenContent(
                settings = CalendarSettings(
                    startOfWeek = WeekStart.Sunday,
                    useDeviceTimeZone = true,
                    defaultDurationMinutes = 60,
                    showDeclinedEvents = false,
                    showWeekNumber = false,
                    dimPastEvents = true,
                    defaultAlert = AlertOption.ThirtyMin,
                ),
                deviceZoneName = "Pacific Standard Time",
                calendars = mockupCalendars,
                deletedCount = 0,
            )
        },
    )

    @Test
    fun captureV5CalendarScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val selected = if (filter != null) {
            v5Screens.filter { it.first in filter }
        } else {
            v5Screens
        }
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        var captured = 0
        for ((name, content) in selected) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(
                name = name,
                outputDir = outDir,
                epochSeconds = captureEpochSec,
                timezoneId = zoneId,
                content = content,
            )
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
            captured++
        }
        assertEquals(selected.size, captured)
    }

    @Test
    fun nativeNonMockupV5ScreensRenderAtMacanResolution() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return
        val deleted = listOf(designReviewEvent.copy(id = 99L, deletedAtMillis = captureNowMillis))
        val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "cal-pick-day" to {
                CalPickDayScreenContent(
                    title = "Start date",
                    yearMonth = december2026,
                    today = today,
                    chosenDate = LocalDate.of(2026, 12, 18),
                    eventDays = eventsByDayOfMonth.keys,
                )
            },
            "cal-pick-time" to {
                CalPickTimeScreenContent(
                    isEnd = false,
                    day = today,
                    buffer = TimeInputBuffer.fromTime(10, 0),
                )
            },
            "cal-edit-text" to {
                CalEditTextScreenContent(
                    title = "Location",
                    placeholder = "Add location",
                    initialValue = "Studio, 2nd floor",
                )
            },
            "cal-pick-option" to {
                CalPickOptionScreenContent(
                    title = "Repeat",
                    options = RepeatRule.entries.map { it.formLabel to (it == RepeatRule.Weekly) },
                )
            },
            "cal-quick-responses" to {
                CalQuickResponsesScreenContent(
                    responses = CalendarSettings.DefaultQuickResponses,
                )
            },
            "cal-deleted" to {
                CalDeletedListScreenContent(deletedEvents = deleted, zone = zone)
            },
            "cal-deleted-detail" to {
                CalDeletedDetailScreenContent(event = deleted.first(), zone = zone)
            },
            "cal-erase" to {
                CalEraseConfirmScreenContent(deletedCount = 3)
            },
        )
        for ((name, content) in screens) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(
                name = name,
                epochSeconds = captureEpochSec,
                timezoneId = zoneId,
                content = content,
            )
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }
}
