/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure-JVM alarm recurrence calculation and British-English formatting matching
 * `mockup/apps/Clock.kt`.
 */
object AlarmSchedule {

    private val WEEKDAYS: Set<DayOfWeek> = setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    )

    private val ALL_DAYS: Set<DayOfWeek> = WEEK_DAYS_ORDERED.toSet()

    private val FMT_DAY_TIME = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.UK)
    private val FMT_ONCE_DATE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
    private val FMT_HH_MM = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val FMT_RINGING_DATE = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)

    /**
     * Computes the next wall-clock trigger timestamp (epoch millis) for [alarm] strictly after
     * [nowMillis] in [zone], or `null` when [alarm] is disabled.
     */
    fun nextTriggerMillis(alarm: Alarm, nowMillis: Long, zone: ZoneId): Long? {
        if (!alarm.enabled) return null

        val snoozed = alarm.snoozedUntilMillis
        if (snoozed != null && snoozed > nowMillis) {
            return snoozed
        }

        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val alarmTime = LocalTime.of(alarm.hour, alarm.minute)

        if (alarm.daysOfWeek.isEmpty()) {
            val explicitDay = alarm.onceEpochDay?.let { LocalDate.ofEpochDay(it) }
            if (explicitDay != null) {
                val explicitCandidate = ZonedDateTime.of(explicitDay, alarmTime, zone)
                if (explicitCandidate.isAfter(nowZdt)) {
                    return explicitCandidate.toInstant().toEpochMilli()
                }
            }
            val todayCandidate = ZonedDateTime.of(nowZdt.toLocalDate(), alarmTime, zone)
            val target = if (todayCandidate.isAfter(nowZdt)) {
                todayCandidate
            } else {
                ZonedDateTime.of(nowZdt.toLocalDate().plusDays(1), alarmTime, zone)
            }
            return target.toInstant().toEpochMilli()
        }

        for (dayOffset in 0L..7L) {
            val date = nowZdt.toLocalDate().plusDays(dayOffset)
            if (date.dayOfWeek in alarm.daysOfWeek) {
                val candidate = ZonedDateTime.of(date, alarmTime, zone)
                if (candidate.isAfter(nowZdt)) {
                    return candidate.toInstant().toEpochMilli()
                }
            }
        }
        return null
    }

    /** Returns the earliest enabled alarm and its trigger timestamp, or `null` if none are armed. */
    fun nextUpcomingAlarm(
        alarms: List<Alarm>,
        nowMillis: Long,
        zone: ZoneId,
    ): Pair<Alarm, Long>? {
        var best: Pair<Alarm, Long>? = null
        for (alarm in alarms) {
            val trigger = nextTriggerMillis(alarm, nowMillis, zone) ?: continue
            if (best == null || trigger < best.second) {
                best = alarm to trigger
            }
        }
        return best
    }

    /**
     * Returns all enabled alarms due at the trigger moment so simultaneous same-minute alarms are
     * never skipped when [AlarmScheduler] schedules a single `REQ_NEXT_ALARM` slot.
     *
     * Includes [primaryAlarmId] (if enabled) plus any enabled alarm whose snooze time or next
     * scheduled occurrence (evaluated just before `minOf(triggerMillis, nowMillis)`) is
     * `<= maxOf(triggerMillis, nowMillis)`. Audible alarms are ordered before [AlarmSound.SILENT]
     * alarms so a silent alarm never delays an audible one scheduled for the same minute.
     */
    fun findDueAlarms(
        alarms: List<Alarm>,
        primaryAlarmId: Long,
        triggerMillis: Long?,
        nowMillis: Long,
        zone: ZoneId,
    ): List<Alarm> {
        val cutoffMillis = if (triggerMillis != null) maxOf(nowMillis, triggerMillis) else nowMillis
        val windowStart = (if (triggerMillis != null) minOf(nowMillis, triggerMillis) else nowMillis) - 1L
        val due = ArrayList<Alarm>()
        for (alarm in alarms) {
            if (!alarm.enabled) continue
            val isPrimary = primaryAlarmId > 0L && alarm.id == primaryAlarmId
            val snoozedDue = alarm.snoozedUntilMillis != null && alarm.snoozedUntilMillis <= cutoffMillis
            val scheduledTrigger = nextTriggerMillis(alarm, windowStart, zone)
            val scheduledDue = scheduledTrigger != null && scheduledTrigger <= cutoffMillis
            if (isPrimary || snoozedDue || scheduledDue) {
                due.add(alarm)
            }
        }
        return due.sortedWith(
            compareBy<Alarm>(
                { it.sound == AlarmSound.SILENT },
                { it.id != primaryAlarmId },
                { it.id },
            ),
        )
    }

    /**
     * Formats the "Next" summary line: e.g. `"Mon 06:45, in 10 h 35 min"`.
     */
    fun formatNextSummary(triggerMillis: Long, nowMillis: Long, zone: ZoneId): String {
        val triggerZdt = Instant.ofEpochMilli(triggerMillis).atZone(zone)
        val whenPart = FMT_DAY_TIME.format(triggerZdt)
        val diffMillis = (triggerMillis - nowMillis).coerceAtLeast(0L)
        val totalMinutes = ((diffMillis + 59_999L) / 60_000L).coerceAtLeast(1L)
        val days = totalMinutes / (24L * 60L)
        val hours = (totalMinutes % (24L * 60L)) / 60L
        val minutes = totalMinutes % 60L

        val durationPart = when {
            days > 0L && hours > 0L -> "in $days d $hours h"
            days > 0L -> "in $days d"
            hours > 0L && minutes > 0L -> "in $hours h $minutes min"
            hours > 0L -> "in $hours h"
            else -> "in $minutes min"
        }
        return "$whenPart, $durationPart"
    }

    /**
     * Formats an alarm row's subtitle matching `ClockAlarmsMockup`:
     *  - `"Weekdays  ·  Wake up"`
     *  - `"Saturday, Sunday"`
     *  - `"Once, Thu 17 Dec  ·  Dentist"`
     *  - `"Every day  ·  Tablets"`
     */
    fun formatAlarmSubtitle(alarm: Alarm, nowMillis: Long, zone: ZoneId): String {
        val schedule = when {
            alarm.daysOfWeek.isEmpty() -> {
                val date = resolveOnceDate(alarm, nowMillis, zone)
                "Once, ${FMT_ONCE_DATE.format(date)}"
            }
            alarm.daysOfWeek == ALL_DAYS -> "Every day"
            alarm.daysOfWeek == WEEKDAYS -> "Weekdays"
            else -> {
                val ordered = WEEK_DAYS_ORDERED.filter { it in alarm.daysOfWeek }
                if (ordered.size <= 2) {
                    ordered.joinToString(", ") { it.fullEnglishName() }
                } else {
                    ordered.joinToString(", ") { it.shortThreeLetter() }
                }
            }
        }
        val trimmedLabel = alarm.label.trim()
        return if (trimmedLabel.isNotEmpty()) "$schedule  ·  $trimmedLabel" else schedule
    }

    private fun resolveOnceDate(alarm: Alarm, nowMillis: Long, zone: ZoneId): LocalDate {
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val alarmTime = LocalTime.of(alarm.hour, alarm.minute)
        val explicit = alarm.onceEpochDay?.let { LocalDate.ofEpochDay(it) }
        if (explicit != null) {
            val candidate = ZonedDateTime.of(explicit, alarmTime, zone)
            if (candidate.isAfter(nowZdt)) return explicit
        }
        val today = nowZdt.toLocalDate()
        val todayCandidate = ZonedDateTime.of(today, alarmTime, zone)
        return if (todayCandidate.isAfter(nowZdt)) today else today.plusDays(1)
    }

    /** Formats the inner details `PageRow` title & state on `clock-alarm`. */
    fun formatDetailsRow(alarm: Alarm): Pair<String, String> {
        val title = alarm.label.trim().ifEmpty { "Alarm" }
        val state = "${alarm.sound.displayName}  ·  snooze ${alarm.snoozeMinutes} minutes"
        return title to state
    }

    /** Formats the footer alarm count: `"1 alarm"` or `"4 alarms"`. */
    fun formatAlarmCount(count: Int): String = if (count == 1) "1 alarm" else "$count alarms"

    /** Formats a wall-clock `HH:mm` timestamp for `"Rings at 20:20"` / `"Started at 20:06"`. */
    fun formatWallTime(millis: Long, zone: ZoneId): String =
        FMT_HH_MM.format(Instant.ofEpochMilli(millis).atZone(zone))

    /** Formats the full-screen ringing date: `"Monday 14 December"`. */
    fun formatRingingDate(millis: Long, zone: ZoneId): String =
        FMT_RINGING_DATE.format(Instant.ofEpochMilli(millis).atZone(zone))

    /** Formats the ringing alarm line beside the lit orange lamp: `"Wake up  ·  snooze 10 minutes"`. */
    fun formatRingingSubtitle(alert: RingingAlert): String {
        if (alert.isTimer) {
            return alert.label.trim().ifEmpty { "Timer finished" }
        }
        val trimmed = alert.label.trim()
        return if (trimmed.isNotEmpty()) {
            "$trimmed  ·  snooze ${alert.snoozeMinutes} minutes"
        } else {
            "Alarm  ·  snooze ${alert.snoozeMinutes} minutes"
        }
    }

    /** Splits a duration in milliseconds into `["HH", "MM", "SS"]` for [LargeFigure]. */
    fun formatDurationGroups(durationMillis: Long): List<String> {
        val totalSeconds = (durationMillis.coerceAtLeast(0L)) / 1000L
        val hours = (totalSeconds / 3600L).coerceAtMost(99L)
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return listOf(
            "%02d".format(hours),
            "%02d".format(minutes),
            "%02d".format(seconds),
        )
    }

    /**
     * Sorts alarms deterministically by time of day (hour, minute) then id.
     */
    fun sortAlarms(alarms: List<Alarm>): List<Alarm> =
        alarms.sortedWith(compareBy<Alarm>({ it.hour }, { it.minute }, { it.id }))
}
