/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

class CalendarMathTest {

    private val utc = ZoneId.of("UTC")

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int, zone: ZoneId = utc): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun december2026StartsTuesdayWithFiveWeeks() {
        val grid = CalendarMath.buildMonthGrid(YearMonth.of(2026, 12))
        assertEquals(5, grid.weeks.size)
        // Monday is null, Tuesday is 1
        assertEquals(listOf(null, 1, 2, 3, 4, 5, 6), grid.weeks[0])
        assertEquals(listOf(28, 29, 30, 31, null, null, null), grid.weeks[4])
    }

    @Test
    fun sixWeekMonthAndLeapYearFebruary() {
        // March 2026 starts on Sunday -> needs 6 weeks
        val march2026 = CalendarMath.buildMonthGrid(YearMonth.of(2026, 3))
        assertEquals(6, march2026.weeks.size)
        assertEquals(listOf(null, null, null, null, null, null, 1), march2026.weeks[0])
        assertEquals(listOf(30, 31, null, null, null, null, null), march2026.weeks[5])

        // February 2028 is a leap year (29 days, starts Tuesday -> 5 weeks)
        val feb2028 = CalendarMath.buildMonthGrid(YearMonth.of(2028, 2))
        assertEquals(5, feb2028.weeks.size)
        assertEquals(29, feb2028.weeks.flatten().filterNotNull().last())
    }

    @Test
    fun rruleRoundTripAndCustomDescriptions() {
        assertNull(RepeatRule.Once.rrule)
        assertEquals("FREQ=WEEKLY", RepeatRule.Weekly.rrule)
        assertEquals("FREQ=MONTHLY", RepeatRule.Monthly.rrule)
        assertEquals("FREQ=YEARLY", RepeatRule.Yearly.rrule)

        assertEquals(RepeatRule.Once, RepeatRule.fromRrule(null))
        assertEquals(RepeatRule.Weekly, RepeatRule.fromRrule("FREQ=WEEKLY;WKST=MO"))
        assertEquals(RepeatRule.Monthly, RepeatRule.fromRrule("freq=monthly"))
        assertEquals(RepeatRule.Yearly, RepeatRule.fromRrule("FREQ=YEARLY"))

        assertEquals("Once", RepeatRule.describeRrule(null))
        assertEquals("Daily", RepeatRule.describeRrule("FREQ=DAILY"))
        assertEquals("Weekly", RepeatRule.describeRrule("FREQ=WEEKLY"))
        assertEquals("Monthly", RepeatRule.describeRrule("FREQ=MONTHLY"))
        assertEquals("Yearly", RepeatRule.describeRrule("FREQ=YEARLY"))
    }

    @Test
    fun alertOptionMappingAndDescriptions() {
        assertEquals(AlertOption.None, AlertOption.fromMinutes(null))
        assertEquals(AlertOption.FifteenMin, AlertOption.fromMinutes(15))
        assertEquals(AlertOption.OneHour, AlertOption.fromMinutes(60))
        assertEquals(AlertOption.OneDay, AlertOption.fromMinutes(1440))

        assertEquals("None", AlertOption.describeAlert(null))
        assertEquals("At the time", AlertOption.describeAlert(0))
        assertEquals("15 minutes before", AlertOption.describeAlert(15))
        assertEquals("1 hour before", AlertOption.describeAlert(60))
        assertEquals("1 day before", AlertOption.describeAlert(1440))
        assertEquals("2 hours before", AlertOption.describeAlert(120))
    }

    @Test
    fun rfc5545DurationCalculation() {
        assertEquals("P1D", CalendarMath.rfc5545Duration(0L, 86_400_000L, allDay = true))
        assertEquals("PT45M", CalendarMath.rfc5545Duration(0L, 45L * 60_000L, allDay = false))
        assertEquals("PT1H", CalendarMath.rfc5545Duration(0L, 60L * 60_000L, allDay = false))
        assertEquals("PT1H30M", CalendarMath.rfc5545Duration(0L, 90L * 60_000L, allDay = false))
    }

    @Test
    fun timeInputBufferRightToLeftEntryAndValidation() {
        var buf = TimeInputBuffer.fromTime(10, 0)
        assertEquals(listOf("10", "00"), buf.groups)
        assertEquals(2, buf.typedGroups)
        assertTrue(buf.isValid)
        assertEquals(10, buf.hour)
        assertEquals(0, buf.minute)

        // First digit while pristine starts fresh right-to-left entry
        buf = buf.appendDigit("9")
        assertEquals(listOf("00", "09"), buf.groups)
        assertEquals(1, buf.typedGroups)
        assertTrue(buf.isValid)

        buf = buf.appendDigit("3").appendDigit("0")
        assertEquals(listOf("09", "30"), buf.groups)
        assertEquals(2, buf.typedGroups)
        assertEquals(9, buf.hour)
        assertEquals(30, buf.minute)
        assertTrue(buf.isValid)

        // Erase steps back one digit at a time
        buf = buf.erase()
        assertEquals(listOf("00", "93"), buf.groups)
        assertFalse(buf.isValid) // 93 minutes invalid

        buf = buf.erase().erase()
        assertEquals(listOf("00", "00"), buf.groups)
        assertEquals(0, buf.typedGroups)
        assertFalse(buf.canErase)
        assertFalse(buf.isValid)

        // 24:00 is invalid, 23:59 is valid
        val invalidHour = TimeInputBuffer("2400", pristine = false)
        assertFalse(invalidHour.isValid)
        val maxValid = TimeInputBuffer("2359", pristine = false)
        assertTrue(maxValid.isValid)
    }

    @Test
    fun britishEnglishFormattingMatchesStorybook() {
        assertEquals("December 2026", CalendarMath.formatMonthTitle(YearMonth.of(2026, 12)))
        assertEquals("Nov 2026", CalendarMath.formatMonthButton(YearMonth.of(2026, 11)))
        assertEquals("Jan 2027", CalendarMath.formatMonthButton(YearMonth.of(2027, 1)))
        assertEquals("Sun 13 Dec", CalendarMath.formatDayHeader(LocalDate.of(2026, 12, 13)))
        assertEquals("Sat 12", CalendarMath.formatDayButton(LocalDate.of(2026, 12, 12)))
        assertEquals("Mon 14", CalendarMath.formatDayButton(LocalDate.of(2026, 12, 14)))
        assertEquals("1 event", CalendarMath.formatEventCount(1))
        assertEquals("10 events", CalendarMath.formatEventCount(10))
        assertEquals("", CalendarMath.formatEventCount(0))

        val review = CalendarEvent(
            id = 1L,
            title = "Design review",
            location = "Studio, Brick Lane 91, London E1 6QL",
            startMillis = millis(2026, 12, 14, 9, 30),
            endMillis = millis(2026, 12, 14, 11, 0),
        )
        assertEquals("Mon 09:30  Design review", CalendarMath.formatNextEvent(review, utc))
        assertEquals("Mon 14 Dec, 09:30 to 11:00", CalendarMath.formatEventWhen(review, utc))

        val now = millis(2026, 12, 13, 20, 10)
        val swim = CalendarEvent(
            id = 2L,
            title = "Swim",
            location = "London Fields Lido",
            startMillis = millis(2026, 12, 13, 11, 0),
            endMillis = millis(2026, 12, 13, 12, 0),
        )
        val dinner = CalendarEvent(
            id = 3L,
            title = "Dinner at Mum's",
            location = "Mare Street 12",
            startMillis = millis(2026, 12, 13, 19, 0),
            endMillis = millis(2026, 12, 13, 21, 0),
        )
        val (bdayStart, bdayEnd) = CalendarMath.allDayUtcBounds(LocalDate.of(2026, 12, 13))
        val birthday = CalendarEvent(
            id = 4L,
            title = "Mum's birthday",
            startMillis = bdayStart,
            endMillis = bdayEnd,
            allDay = true,
        )
        assertNull(CalendarMath.formatDayEventLine(birthday, now, utc))
        assertEquals("Until 12:00  ·  London Fields Lido", CalendarMath.formatDayEventLine(swim, now, utc))
        assertEquals("Now, until 21:00  ·  Mare Street 12", CalendarMath.formatDayEventLine(dinner, now, utc))
    }

    @Test
    fun allDayEventsRespectUtcStorageAcrossNonUtcZones() {
        val laZone = ZoneId.of("America/Los_Angeles")
        val date = LocalDate.of(2026, 12, 13)
        val (start, end) = CalendarMath.allDayUtcBounds(date)
        val ev = CalendarEvent(
            id = 5L,
            title = "Mum's birthday",
            startMillis = start,
            endMillis = end,
            allDay = true,
            timeZone = "UTC",
        )
        assertTrue(CalendarMath.eventOccursOnDate(ev, date, laZone))
        assertFalse(CalendarMath.eventOccursOnDate(ev, date.minusDays(1), laZone))
        assertFalse(CalendarMath.eventOccursOnDate(ev, date.plusDays(1), laZone))
        assertEquals(setOf(13), CalendarMath.eventDaysInMonth(ev, YearMonth.of(2026, 12), laZone))
    }

    @Test
    fun parseRfc5545DurationHandlesWeeksDaysSecondsAndMultiDayAllDay() {
        assertEquals(3_600_000L, CalendarMath.parseRfc5545DurationMillis("P3600S", allDay = false))
        assertEquals(7L * 86_400_000L, CalendarMath.parseRfc5545DurationMillis("P1W", allDay = true))
        assertEquals(3L * 86_400_000L, CalendarMath.parseRfc5545DurationMillis("P3D", allDay = true))
        assertEquals(95_400_000L, CalendarMath.parseRfc5545DurationMillis("P1DT2H30M", allDay = false))
        assertEquals(5_400_000L, CalendarMath.parseRfc5545DurationMillis("PT1H30M", allDay = false))
        assertEquals(86_400_000L, CalendarMath.parseRfc5545DurationMillis(null, allDay = true))
        assertEquals(3_600_000L, CalendarMath.parseRfc5545DurationMillis("garbage", allDay = false))
    }

    @Test
    fun editingEventPreservesCustomRruleUntilRepeatModified() {
        val ev = CalendarEvent(
            id = 9L,
            calendarId = 4L,
            title = "Standup",
            startMillis = millis(2026, 12, 14, 9, 0),
            endMillis = millis(2026, 12, 14, 9, 30),
            rrule = "FREQ=DAILY;INTERVAL=2;BYDAY=MO,WE,FR",
            alertMinutes = 30,
        )
        val draft = CalendarMath.draftFromEvent(ev, utc)
        assertEquals(9L, draft.editingEventId)
        assertEquals("FREQ=DAILY;INTERVAL=2;BYDAY=MO,WE,FR", draft.effectiveRrule())
        assertEquals(30, draft.effectiveAlertMinutes())

        // Changing title/place leaves custom RRULE and alert untouched.
        val titleChanged = draft.copy(title = "Morning standup")
        assertEquals("FREQ=DAILY;INTERVAL=2;BYDAY=MO,WE,FR", titleChanged.effectiveRrule())
        assertEquals(30, titleChanged.effectiveAlertMinutes())

        // Explicitly changing Repeats updates the RRULE.
        val repeatChanged = titleChanged.copy(repeat = RepeatRule.Weekly, repeatModified = true)
        assertEquals("FREQ=WEEKLY", repeatChanged.effectiveRrule())
    }

    @Test
    fun actionInsertAllDayUsesUtcMidnightWithoutNegativeTimezoneShift() {
        val laZone = ZoneId.of("America/Los_Angeles")
        val targetDate = LocalDate.of(2026, 12, 20)
        val (utcStart, utcEnd) = CalendarMath.allDayUtcBounds(targetDate)
        val draft = CalendarMath.draftFromIntentExtras(
            title = "Holiday",
            place = null,
            description = null,
            allDay = true,
            beginMillis = utcStart,
            endMillis = utcEnd,
            zone = laZone,
        )
        assertEquals(targetDate, draft.day)
        assertTrue(draft.allDay)
    }

    @Test
    fun v5MonthCellsAndWeekDatesMatchMockupDecember2026() {
        val cells = CalendarMath.buildV5MonthCells(YearMonth.of(2026, 12), WeekStart.Sunday)
        assertEquals(35, cells.size)
        assertEquals(LocalDate.of(2026, 11, 29), cells.first().date)
        assertFalse(cells.first().inMonth)
        assertEquals(LocalDate.of(2026, 12, 1), cells[2].date)
        assertTrue(cells[2].inMonth)
        assertEquals(LocalDate.of(2027, 1, 2), cells.last().date)
        assertFalse(cells.last().inMonth)

        val week = CalendarMath.weekDatesContaining(LocalDate.of(2026, 12, 17), WeekStart.Sunday)
        assertEquals(7, week.size)
        assertEquals(LocalDate.of(2026, 12, 13), week.first())
        assertEquals(LocalDate.of(2026, 12, 19), week.last())

        val mondayWeek = CalendarMath.weekDatesContaining(LocalDate.of(2026, 12, 17), WeekStart.Monday)
        assertEquals(LocalDate.of(2026, 12, 14), mondayWeek.first())
        assertEquals(LocalDate.of(2026, 12, 20), mondayWeek.last())
    }

    @Test
    fun v5TimeAndEventFormattingMatchesMockups() {
        assertEquals("5:00 PM", CalendarMath.formatV5ClockTime(17, 0, compact = false))
        assertEquals("10 AM", CalendarMath.formatV5ClockTime(10, 0, compact = true))
        assertEquals("9:30 AM", CalendarMath.formatV5ClockTime(9, 30, compact = true))
        assertEquals("Thursday, December 17", CalendarMath.formatV5FullDate(LocalDate.of(2026, 12, 17)))
        assertEquals("Thursday, Dec 17", CalendarMath.formatV5ShortDate(LocalDate.of(2026, 12, 17)))

        val review = CalendarEvent(
            id = 1L,
            title = "Design review",
            location = "Studio, 2nd floor",
            startMillis = millis(2026, 12, 17, 15, 30),
            endMillis = millis(2026, 12, 17, 16, 30),
            rrule = "FREQ=WEEKLY",
        )
        assertEquals(
            "3:30 PM \u2013 4:30 PM \u00B7 Studio, 2nd floor",
            CalendarMath.formatV5EventDetail(review, utc),
        )
        assertEquals(
            "3:30 \u2013 4:30 PM \u00B7 Weekly on Thursday",
            CalendarMath.formatV5EventTimeAndRepeat(review, utc),
        )
        val guests = listOf(
            EventAttendee("You", status = AttendeeStatus.Organizer),
            EventAttendee("Priya", status = AttendeeStatus.Accepted),
            EventAttendee("Jonas", status = AttendeeStatus.Accepted),
            EventAttendee("Ben", status = AttendeeStatus.Invited),
        )
        assertEquals("4 guests \u00B7 3 yes, 1 awaiting", CalendarMath.formatV5GuestSummary(guests))
    }
}
