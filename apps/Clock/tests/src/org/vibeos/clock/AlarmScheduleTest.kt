/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmScheduleTest {

    private val utc = ZoneId.of("UTC")

    private fun millis(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        zone: ZoneId = utc,
    ): Long = ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun alarmDigitBufferFillsRightToLeftAndValidates() {
        var buf = AlarmDigitBuffer()
        assertEquals(listOf("00", "00"), buf.groups)
        assertEquals(0, buf.typedGroups)
        assertFalse(buf.isValid)

        buf = buf.append("6")
        assertEquals(listOf("00", "06"), buf.groups)
        assertEquals(1, buf.typedGroups)
        assertTrue(buf.isValid)

        buf = buf.append("4").append("5")
        assertEquals(listOf("06", "45"), buf.groups)
        assertEquals(2, buf.typedGroups)
        assertEquals(6, buf.hour)
        assertEquals(45, buf.minute)
        assertTrue(buf.isValid)

        // Erasing pops from the right.
        buf = buf.erase()
        assertEquals(listOf("00", "64"), buf.groups)
        assertEquals(1, buf.typedGroups)
        assertFalse(buf.isValid) // 64 minutes is invalid.

        // 4-digit full entry including leading zero.
        val full = AlarmDigitBuffer().append("0").append("6").append("4").append("5")
        assertEquals(listOf("06", "45"), full.groups)
        assertEquals(2, full.typedGroups)
        assertTrue(full.isValid)
        // Extra digits beyond 4 are ignored.
        assertEquals(full, full.append("9"))

        // Invalid hour (25:00).
        val badHour = AlarmDigitBuffer("2500")
        assertFalse(badHour.isValid)
    }

    @Test
    fun timerDigitBufferMatchesMockupRightToLeftEntry() {
        var buf = TimerDigitBuffer()
        assertEquals(listOf("00", "00", "00"), buf.groups)
        assertEquals(0, buf.typedGroups)
        assertFalse(buf.isValid)

        // Leading zero ignored when empty.
        assertEquals(buf, buf.append("0"))

        // Typing 1, 0, 0, 0 produces 00:10:00 with typedGroups = 2 (hours quiet).
        buf = buf.append("1").append("0").append("0").append("0")
        assertEquals(listOf("00", "10", "00"), buf.groups)
        assertEquals(2, buf.typedGroups)
        assertEquals(600L, buf.totalSeconds)
        assertTrue(buf.isValid)

        // Typing 1 more digit reaches hours group.
        val withHours = buf.append("5")
        assertEquals(listOf("01", "00", "05"), withHours.groups)
        assertEquals(3, withHours.typedGroups)
        assertEquals(3605L, withHours.totalSeconds)

        // Erase steps back cleanly.
        assertEquals(buf, withHours.erase())
    }

    @Test
    fun nextTriggerMillisHandlesOneShotAndRepeatingAndSnooze() {
        // Sunday 13 Dec 2026, 20:10 UTC
        val now = millis(2026, 12, 13, 20, 10)

        val disabled = Alarm(id = 1, hour = 6, minute = 45, enabled = false)
        assertNull(AlarmSchedule.nextTriggerMillis(disabled, now, utc))

        // Weekdays 06:45 -> Monday 14 Dec 06:45 (10 h 35 min away)
        val weekday = Alarm(
            id = 2,
            hour = 6,
            minute = 45,
            daysOfWeek = setOf(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY,
            ),
            label = "Wake up",
            enabled = true,
        )
        val expectedMon = millis(2026, 12, 14, 6, 45)
        assertEquals(expectedMon, AlarmSchedule.nextTriggerMillis(weekday, now, utc))
        assertEquals(
            "Mon 06:45, in 10 h 35 min",
            AlarmSchedule.formatNextSummary(expectedMon, now, utc),
        )

        // One-shot earlier today rolls to tomorrow.
        val onceEarlier = Alarm(id = 3, hour = 19, minute = 0, enabled = true)
        assertEquals(
            millis(2026, 12, 14, 19, 0),
            AlarmSchedule.nextTriggerMillis(onceEarlier, now, utc),
        )

        // One-shot later today stays today.
        val onceLater = Alarm(id = 4, hour = 21, minute = 30, enabled = true)
        assertEquals(
            millis(2026, 12, 13, 21, 30),
            AlarmSchedule.nextTriggerMillis(onceLater, now, utc),
        )

        // Explicit future date one-shot (Thu 17 Dec 13:40).
        val onceThu = Alarm(
            id = 5,
            hour = 13,
            minute = 40,
            label = "Dentist",
            enabled = true,
            onceEpochDay = LocalDate.of(2026, 12, 17).toEpochDay(),
        )
        assertEquals(
            millis(2026, 12, 17, 13, 40),
            AlarmSchedule.nextTriggerMillis(onceThu, now, utc),
        )

        // Snooze overrides scheduled time while in the future.
        val snoozedUntil = now + 10 * 60_000L
        val snoozed = weekday.copy(snoozedUntilMillis = snoozedUntil)
        assertEquals(snoozedUntil, AlarmSchedule.nextTriggerMillis(snoozed, now, utc))
    }

    @Test
    fun nextTriggerMillisHandlesDstSpringForward() {
        val london = ZoneId.of("Europe/London")
        // Saturday 28 March 2026 23:00 GMT (clocks spring forward at 01:00 -> 02:00 on 29 March)
        val now = millis(2026, 3, 28, 23, 0, london)
        val sundayMorning = Alarm(
            id = 10,
            hour = 6,
            minute = 30,
            daysOfWeek = setOf(DayOfWeek.SUNDAY),
            enabled = true,
        )
        val trigger = AlarmSchedule.nextTriggerMillis(sundayMorning, now, london)!!
        val expected = millis(2026, 3, 29, 6, 30, london)
        assertEquals(expected, trigger)
        // Only 6 h 30 min elapsed wall-clock due to spring-forward.
        assertEquals("Sun 06:30, in 6 h 30 min", AlarmSchedule.formatNextSummary(trigger, now, london))
    }

    @Test
    fun britishEnglishCopyMatchesClockMockups() {
        val now = millis(2026, 12, 13, 20, 10)
        val weekdays = Alarm(
            id = 1,
            hour = 6,
            minute = 45,
            daysOfWeek = setOf(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY,
            ),
            label = "Wake up",
            enabled = true,
        )
        val weekend = Alarm(
            id = 2,
            hour = 8,
            minute = 30,
            daysOfWeek = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
            enabled = false,
        )
        val once = Alarm(
            id = 3,
            hour = 13,
            minute = 40,
            label = "Dentist",
            enabled = true,
            onceEpochDay = LocalDate.of(2026, 12, 17).toEpochDay(),
        )
        val daily = Alarm(
            id = 4,
            hour = 18,
            minute = 0,
            daysOfWeek = WEEK_DAYS_ORDERED.toSet(),
            label = "Tablets",
            enabled = false,
        )

        assertEquals("Weekdays  ·  Wake up", AlarmSchedule.formatAlarmSubtitle(weekdays, now, utc))
        assertEquals("Saturday, Sunday", AlarmSchedule.formatAlarmSubtitle(weekend, now, utc))
        assertEquals("Once, Thu 17 Dec  ·  Dentist", AlarmSchedule.formatAlarmSubtitle(once, now, utc))
        assertEquals("Every day  ·  Tablets", AlarmSchedule.formatAlarmSubtitle(daily, now, utc))
        assertEquals("Wake up" to "Bell  ·  snooze 10 minutes", AlarmSchedule.formatDetailsRow(weekdays))
        assertEquals("1 alarm", AlarmSchedule.formatAlarmCount(1))
        assertEquals("4 alarms", AlarmSchedule.formatAlarmCount(4))

        val ringingTime = millis(2026, 12, 14, 6, 45)
        assertEquals("Monday 14 December", AlarmSchedule.formatRingingDate(ringingTime, utc))
        assertEquals("06:45", AlarmSchedule.formatWallTime(ringingTime, utc))
        assertEquals(
            "Wake up  ·  snooze 10 minutes",
            AlarmSchedule.formatRingingSubtitle(
                RingingAlert(isTimer = false, alarmId = 1, label = "Wake up", snoozeMinutes = 10),
            ),
        )
        assertEquals(listOf("00", "07", "42"), AlarmSchedule.formatDurationGroups((7 * 60 + 42) * 1000L))
    }
}
