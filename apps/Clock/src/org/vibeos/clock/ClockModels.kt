/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import java.time.DayOfWeek

/** Alarm tone choices offered on the alarm details page. */
enum class AlarmSound(val displayName: String) {
    BELL("Bell"),
    CHIME("Chime"),
    TONE("Tone"),
    SILENT("Silent");

    companion object {
        fun fromName(name: String?): AlarmSound =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) || it.displayName.equals(name, ignoreCase = true) }
                ?: BELL
    }
}

/** Allowed snooze durations (in minutes) on the alarm details page. */
val SNOOZE_OPTIONS: List<Int> = listOf(5, 10, 15, 20)

/** Ordered Monday-first days of the week matching the 7 LightButtons on clock-alarm. */
val WEEK_DAYS_ORDERED: List<DayOfWeek> = listOf(
    DayOfWeek.MONDAY,
    DayOfWeek.TUESDAY,
    DayOfWeek.WEDNESDAY,
    DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY,
    DayOfWeek.SATURDAY,
    DayOfWeek.SUNDAY,
)

/** Two-letter day labels matching ClockAlarmMockup ("Mo".."Su"). */
fun DayOfWeek.shortTwoLetter(): String = when (this) {
    DayOfWeek.MONDAY -> "Mo"
    DayOfWeek.TUESDAY -> "Tu"
    DayOfWeek.WEDNESDAY -> "We"
    DayOfWeek.THURSDAY -> "Th"
    DayOfWeek.FRIDAY -> "Fr"
    DayOfWeek.SATURDAY -> "Sa"
    DayOfWeek.SUNDAY -> "Su"
}

/** Full English day name for 1–2 day alarm subtitles ("Saturday, Sunday"). */
fun DayOfWeek.fullEnglishName(): String = when (this) {
    DayOfWeek.MONDAY -> "Monday"
    DayOfWeek.TUESDAY -> "Tuesday"
    DayOfWeek.WEDNESDAY -> "Wednesday"
    DayOfWeek.THURSDAY -> "Thursday"
    DayOfWeek.FRIDAY -> "Friday"
    DayOfWeek.SATURDAY -> "Saturday"
    DayOfWeek.SUNDAY -> "Sunday"
}

/** Three-letter English day name for 3+ day alarm subtitles ("Mon, Wed, Fri"). */
fun DayOfWeek.shortThreeLetter(): String = when (this) {
    DayOfWeek.MONDAY -> "Mon"
    DayOfWeek.TUESDAY -> "Tue"
    DayOfWeek.WEDNESDAY -> "Wed"
    DayOfWeek.THURSDAY -> "Thu"
    DayOfWeek.FRIDAY -> "Fri"
    DayOfWeek.SATURDAY -> "Sat"
    DayOfWeek.SUNDAY -> "Sun"
}

/**
 * A single alarm stored in Device-Protected storage so it can fire during Direct Boot.
 */
data class Alarm(
    val id: Long,
    val hour: Int,
    val minute: Int,
    val daysOfWeek: Set<DayOfWeek> = emptySet(),
    val label: String = "",
    val sound: AlarmSound = AlarmSound.BELL,
    val snoozeMinutes: Int = 10,
    val enabled: Boolean = true,
    val snoozedUntilMillis: Long? = null,
    val onceEpochDay: Long? = null,
    val vibrate: Boolean = true,
) {
    fun formattedTime(): String = "%02d:%02d".format(hour, minute)
}

/**
 * Right-to-left 4-digit time entry buffer (`HH:MM`) for the alarm editor.
 * Groups not yet reached stay in quiet ink (`typedGroups`).
 *
 * When pre-filled from an existing alarm ([fromTime]), [pristine] is `true` so the first digit
 * tapped replaces the existing time immediately instead of requiring four `Erase` taps.
 */
data class AlarmDigitBuffer(
    val digits: String = "",
    val pristine: Boolean = false,
) {

    val padded: String
        get() = digits.padStart(MAX_DIGITS, '0')

    val groups: List<String>
        get() = listOf(padded.substring(0, 2), padded.substring(2, 4))

    val typedGroups: Int
        get() = when {
            digits.isEmpty() -> 0
            digits.length <= 2 -> 1
            else -> 2
        }

    val hour: Int
        get() = padded.substring(0, 2).toInt()

    val minute: Int
        get() = padded.substring(2, 4).toInt()

    val isValid: Boolean
        get() = digits.isNotEmpty() && hour in 0..23 && minute in 0..59

    fun append(digit: String): AlarmDigitBuffer {
        if (digit.length != 1 || !digit[0].isDigit()) return this
        if (pristine) return AlarmDigitBuffer(digits = digit, pristine = false)
        if (digits.length >= MAX_DIGITS) return this
        return AlarmDigitBuffer(digits = digits + digit, pristine = false)
    }

    fun erase(): AlarmDigitBuffer =
        if (digits.isEmpty()) this else AlarmDigitBuffer(digits = digits.dropLast(1), pristine = false)

    companion object {
        const val MAX_DIGITS = 4

        fun fromTime(hour: Int, minute: Int): AlarmDigitBuffer =
            AlarmDigitBuffer(
                digits = "%02d%02d".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59)),
                pristine = true,
            )
    }
}

/**
 * Right-to-left 6-digit duration entry buffer (`HH:MM:SS`) for the timer.
 * Typing `1`, `0`, `0`, `0` yields `["00", "10", "00"]` with `typedGroups = 2` (hours quiet).
 */
data class TimerDigitBuffer(val digits: String = "") {

    val padded: String
        get() = digits.padStart(MAX_DIGITS, '0')

    val groups: List<String>
        get() = listOf(
            padded.substring(0, 2),
            padded.substring(2, 4),
            padded.substring(4, 6),
        )

    val typedGroups: Int
        get() = when {
            digits.isEmpty() -> 0
            digits.length <= 2 -> 1
            digits.length <= 4 -> 2
            else -> 3
        }

    val hours: Int
        get() = padded.substring(0, 2).toInt()

    val minutes: Int
        get() = padded.substring(2, 4).toInt()

    val seconds: Int
        get() = padded.substring(4, 6).toInt()

    val totalSeconds: Long
        get() = hours * 3600L + minutes * 60L + seconds

    val totalMillis: Long
        get() = totalSeconds * 1000L

    val isValid: Boolean
        get() = totalSeconds > 0L

    fun append(digit: String): TimerDigitBuffer {
        if (digit.length != 1 || !digit[0].isDigit()) return this
        if (digits.isEmpty() && digit == "0") return this
        if (digits.length >= MAX_DIGITS) return this
        return TimerDigitBuffer(digits + digit)
    }

    fun erase(): TimerDigitBuffer =
        if (digits.isEmpty()) this else TimerDigitBuffer(digits.dropLast(1))

    companion object {
        const val MAX_DIGITS = 6
    }
}

/** Persisted countdown timer state. */
sealed interface TimerState {
    data object Idle : TimerState
    data class Running(
        val durationMillis: Long,
        val endElapsedRealtime: Long,
        val ringsAtWallMillis: Long,
    ) : TimerState {
        fun remainingMillis(nowElapsedRealtime: Long): Long =
            (endElapsedRealtime - nowElapsedRealtime).coerceAtLeast(0L)
    }
    data class Paused(
        val durationMillis: Long,
        val remainingMillis: Long,
    ) : TimerState
}

/** Persisted stopwatch state. */
sealed interface StopwatchState {
    data object Idle : StopwatchState
    data class Running(
        val accumulatedMillis: Long,
        val startedElapsedRealtime: Long,
        val startedAtWallMillis: Long,
        val laps: List<Long> = emptyList(),
    ) : StopwatchState {
        fun elapsedMillis(nowElapsedRealtime: Long): Long =
            accumulatedMillis + (nowElapsedRealtime - startedElapsedRealtime).coerceAtLeast(0L)
    }
    data class Stopped(
        val elapsedMillis: Long,
        val stoppedAtWallMillis: Long,
        val laps: List<Long> = emptyList(),
    ) : StopwatchState
}

/** Payload for the full-screen ringing surface (either an alarm or an expired timer). */
data class RingingAlert(
    val isTimer: Boolean,
    val alarmId: Long = -1L,
    val label: String = "",
    val snoozeMinutes: Int = 10,
    val sound: AlarmSound = AlarmSound.BELL,
    val firedAtMillis: Long = 0L,
    val vibrate: Boolean = true,
)

/** A city entry for the world clock and Add City search list. */
data class WorldCity(
    val name: String,
    val country: String,
    val zoneId: String,
)

/** Built-in world clock city catalog matching the VibeOS v5 ClockAddCity list. */
val WORLD_CITY_CATALOG: List<WorldCity> = listOf(
    WorldCity("Amsterdam", "Netherlands", "Europe/Amsterdam"),
    WorldCity("Athens", "Greece", "Europe/Athens"),
    WorldCity("Auckland", "New Zealand", "Pacific/Auckland"),
    WorldCity("Berlin", "Germany", "Europe/Berlin"),
    WorldCity("Buenos Aires", "Argentina", "America/Argentina/Buenos_Aires"),
    WorldCity("Cairo", "Egypt", "Africa/Cairo"),
    WorldCity("Chicago", "United States", "America/Chicago"),
    WorldCity("Dubai", "United Arab Emirates", "Asia/Dubai"),
    WorldCity("Hong Kong", "China", "Asia/Hong_Kong"),
    WorldCity("Lisbon", "Portugal", "Europe/Lisbon"),
    WorldCity("London", "United Kingdom", "Europe/London"),
    WorldCity("Los Angeles", "United States", "America/Los_Angeles"),
    WorldCity("Mexico City", "Mexico", "America/Mexico_City"),
    WorldCity("Mumbai", "India", "Asia/Kolkata"),
    WorldCity("New York", "United States", "America/New_York"),
    WorldCity("Paris", "France", "Europe/Paris"),
    WorldCity("Seoul", "South Korea", "Asia/Seoul"),
    WorldCity("Sydney", "Australia", "Australia/Sydney"),
    WorldCity("Thessaloniki", "Greece", "Europe/Athens"),
    WorldCity("Tokyo", "Japan", "Asia/Tokyo"),
    WorldCity("Toronto", "Canada", "America/Toronto"),
)

/** Persisted Bedtime schedule configuration. */
data class BedtimeConfig(
    val bedtimeHour: Int = 22,
    val bedtimeMinute: Int = 30,
    val wakeHour: Int = 6,
    val wakeMinute: Int = 30,
    val daysOfWeek: Set<DayOfWeek> = setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    ),
    val bedtimeMode: Boolean = false,
    val sunriseAlarm: Boolean = false,
    val windDownReminder: Boolean = false,
    val sleepSound: String = "None",
)

/** Action taken when hardware volume buttons are pressed while an alarm is ringing. */
enum class VolumeButtonAction(val displayName: String) {
    CONTROL_VOLUME("Control volume"),
    SNOOZE("Snooze"),
    DISMISS("Dismiss");

    companion object {
        fun fromName(name: String?): VolumeButtonAction =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) || it.displayName.equals(name, ignoreCase = true) }
                ?: CONTROL_VOLUME
    }
}

/** Allowed auto-silence durations (minutes; 0 means Never). */
val SILENCE_AFTER_OPTIONS: List<Int> = listOf(5, 10, 15, 20, 25, 0)

/** Allowed week-start days in Clock Settings. */
val START_WEEK_OPTIONS: List<DayOfWeek> = listOf(
    DayOfWeek.SUNDAY,
    DayOfWeek.MONDAY,
    DayOfWeek.SATURDAY,
)

/** Persisted Clock Settings stored in Device-Protected storage. */
data class ClockSettingsState(
    val style: String = "Digital",
    val autoHomeClock: Boolean = true,
    val homeTimeZoneId: String = "",
    val silenceAfterMinutes: Int = 10,
    val defaultSnoozeMinutes: Int = 10,
    val gradualVolumeSeconds: Int = 0,
    val volumeButtonAction: VolumeButtonAction = VolumeButtonAction.CONTROL_VOLUME,
    val startWeekOn: DayOfWeek = DayOfWeek.SUNDAY,
    val upcomingAlarmNotification: Boolean = true,
    val timerSound: AlarmSound = AlarmSound.BELL,
    val timerVibrate: Boolean = true,
) {
    fun silenceAfterLabel(): String =
        if (silenceAfterMinutes <= 0) "Never" else "$silenceAfterMinutes minutes"

    fun snoozeLengthLabel(): String = "$defaultSnoozeMinutes minutes"

    fun gradualVolumeLabel(): String =
        if (gradualVolumeSeconds <= 0) "Off" else "$gradualVolumeSeconds seconds"
}
