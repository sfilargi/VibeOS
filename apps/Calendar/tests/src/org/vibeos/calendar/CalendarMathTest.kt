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
}
