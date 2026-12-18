/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Captures all 8 VibeOS v5 Clock mockup screens through production `RamsClockLib` composables at
 * OnePlus 15R (`macan`) resolution (`1272 x 2800 px` @ `480 dpi` / DPR 3) for offline `pixelmatch`
 * verification against `design/mockups/Clock*.dc.html`, plus verifies the native non-mockup v5
 * screens and running timer ring state.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class ClockScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val laZone: ZoneId = ZoneId.of("America/Los_Angeles")

    // Frozen capture timestamp: Thu Dec 17 2026 06:30:00 America/Los_Angeles.
    private val frozenZdt: ZonedDateTime = ZonedDateTime.of(2026, 12, 17, 6, 30, 0, 0, laZone)
    private val frozenEpochSeconds: Long = frozenZdt.toEpochSecond()
    private val frozenEpochMillis: Long = frozenZdt.toInstant().toEpochMilli()

    private val weekdays: Set<DayOfWeek> = setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    )

    private val mockupAlarms: List<AlarmRowModel> = listOf(
        AlarmRowModel(
            id = 1L,
            label = "Wake up",
            time = "6:30",
            period = "AM",
            enabled = true,
            daysOfWeek = weekdays,
            repeatSummary = "Weekdays",
            soundLabel = "Morning",
            vibrate = true,
        ),
        AlarmRowModel(
            id = 2L,
            label = "Weekend",
            time = "7:45",
            period = "AM",
            enabled = false,
            daysOfWeek = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
            repeatSummary = "Sat, Sun",
            soundLabel = "Bell",
            vibrate = true,
        ),
        AlarmRowModel(
            id = 3L,
            label = "Leave for Mom’s",
            time = "5:15",
            period = "PM",
            enabled = true,
            daysOfWeek = emptySet(),
            repeatSummary = "Sun, Dec 20",
            soundLabel = "Bell",
            vibrate = true,
        ),
        AlarmRowModel(
            id = 4L,
            label = "Medication",
            time = "9:00",
            period = "PM",
            enabled = false,
            daysOfWeek = WEEK_DAYS_ORDERED.toSet(),
            repeatSummary = "Every day",
            soundLabel = "Bell",
            vibrate = true,
        ),
    )

    private val mockupAddCityRows: List<AddCityRowModel> = listOf(
        AddCityRowModel("Amsterdam", "Netherlands · GMT+1", false),
        AddCityRowModel("Athens", "Greece · GMT+2", true),
        AddCityRowModel("Auckland", "New Zealand · GMT+13", false),
        AddCityRowModel("Berlin", "Germany · GMT+1", false),
        AddCityRowModel("Buenos Aires", "Argentina · GMT−3", false),
        AddCityRowModel("Cairo", "Egypt · GMT+2", false),
        AddCityRowModel("Chicago", "United States · GMT−6", false),
        AddCityRowModel("Dubai", "United Arab Emirates · GMT+4", false),
        AddCityRowModel("Hong Kong", "China · GMT+8", false),
        AddCityRowModel("Lisbon", "Portugal · GMT", false),
        AddCityRowModel("London", "United Kingdom · GMT", true),
        AddCityRowModel("Mexico City", "Mexico · GMT−6", false),
        AddCityRowModel("Mumbai", "India · GMT+5:30", false),
        AddCityRowModel("New York", "United States · GMT−5", true),
        AddCityRowModel("Paris", "France · GMT+1", false),
        AddCityRowModel("Seoul", "South Korea · GMT+9", false),
        AddCityRowModel("Sydney", "Australia · GMT+11", false),
        AddCityRowModel("Thessaloniki", "Greece · GMT+2", false),
        AddCityRowModel("Tokyo", "Japan · GMT+9", true),
        AddCityRowModel("Toronto", "Canada · GMT−5", false),
    )

    private val v5Screens: List<Pair<String, @Composable () -> Unit>> = listOf(
        "ClockAlarm" to {
            ClockAlarmV5Screen(
                alarms = mockupAlarms,
                expandedAlarmId = 1L,
            )
        },
        "ClockRinging" to {
            val (time, period) = AlarmSchedule.formatTime12h(frozenEpochMillis, laZone)
            ClockRingingV5Screen(
                heading = "Alarm · Wake up",
                time = time,
                period = period,
                dateText = "Thursday, December 17",
                canSnooze = true,
            )
        },
        "ClockBedtime" to {
            ClockBedtimeV5Screen(
                config = BedtimeConfig(
                    bedtimeHour = 22,
                    bedtimeMinute = 30,
                    wakeHour = 6,
                    wakeMinute = 30,
                    daysOfWeek = weekdays,
                    bedtimeMode = true,
                    sunriseAlarm = false,
                    windDownReminder = true,
                    sleepSound = "Rain on leaves",
                ),
                recentSleepSubtitle = "Average 7 h 20 min this week",
            )
        },
        "ClockWorld" to {
            val (homeTime, homePeriod) = AlarmSchedule.formatTime12h(frozenEpochMillis, laZone)
            val homeDate = AlarmSchedule.formatUsFullDate(frozenEpochMillis, laZone)
            val cities = computeWorldCityTimes(
                selectedCityNames = listOf("New York", "London", "Athens", "Tokyo"),
                nowMillis = frozenEpochMillis,
                homeZone = laZone,
            )
            ClockWorldV5Screen(
                homeTime = homeTime,
                homePeriod = homePeriod,
                homeDateAndCity = "$homeDate · Los Angeles",
                cities = cities,
            )
        },
        "ClockAddCity" to {
            ClockAddCityV5Screen(
                rows = mockupAddCityRows,
                query = rememberTextFieldState(),
            )
        },
        "ClockTimer" to {
            ClockTimerV5Screen(
                entryDigits = "500",
                timerState = TimerState.Idle,
                nowElapsedRealtime = 0L,
            )
        },
        "ClockStopwatch" to {
            ClockStopwatchV5Screen(
                elapsedMillis = 84_360L,
                running = false,
                laps = listOf(84_360L, 57_120L, 28_940L),
            )
        },
        "ClockSettings" to {
            ClockSettingsV5Screen(
                settings = ClockSettingsState(
                    style = "Digital",
                    autoHomeClock = true,
                    homeTimeZoneId = "America/Los_Angeles",
                    silenceAfterMinutes = 10,
                    defaultSnoozeMinutes = 10,
                    gradualVolumeSeconds = 0,
                    volumeButtonAction = VolumeButtonAction.CONTROL_VOLUME,
                    startWeekOn = DayOfWeek.SUNDAY,
                    upcomingAlarmNotification = true,
                    timerSound = AlarmSound.BELL,
                    timerVibrate = true,
                ),
                homeTimeZoneLabel = "Los Angeles",
                alarmVolumePercent = 75,
                timerSoundLabel = "Timer expired",
            )
        },
    )

    @Test
    fun captureAllClockV5MockupScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val selected = if (filter == null) v5Screens else v5Screens.filter { it.first in filter }
        for ((name, content) in selected) {
            val bmp = screenshotRule.captureV5Screen(
                name = name,
                epochSeconds = frozenEpochSeconds,
                timezoneId = laZone.id,
                content = content,
            )
            assertEquals("Expected macan width for $name", 1272, bmp.width)
            assertEquals("Expected macan height for $name", 2800, bmp.height)
            bmp.recycle()
        }
    }

    @Test
    fun nativeNonMockupV5ScreensRenderAtMacanResolution() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return
        val nativeScreens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "ClockTimerRunning" to {
                VibeTheme {
                    ClockTimerV5Screen(
                        entryDigits = "",
                        timerState = TimerState.Running(
                            durationMillis = 300_000L,
                            endElapsedRealtime = 195_000L,
                            ringsAtWallMillis = frozenEpochMillis + 195_000L,
                        ),
                        nowElapsedRealtime = 0L,
                    )
                }
            },
            "ClockAlarmEdit" to {
                VibeTheme {
                    ClockAlarmEditV5Screen(
                        isNew = false,
                        buffer = AlarmDigitBuffer.fromTime(6, 30),
                        selectedDays = weekdays,
                        labelState = rememberTextFieldState("Wake up"),
                        sound = AlarmSound.BELL,
                        snoozeMinutes = 10,
                        vibrate = true,
                        onDelete = {},
                    )
                }
            },
            "ClockTimePicker" to {
                VibeTheme {
                    ClockTimePickerV5Screen(
                        title = "Bedtime",
                        buffer = AlarmDigitBuffer.fromTime(22, 30),
                    )
                }
            },
            "ClockOptionPicker" to {
                VibeTheme {
                    ClockOptionPickerV5Screen(
                        title = "Silence after",
                        options = SILENCE_AFTER_OPTIONS.map {
                            (if (it == 0) "Never" else "$it minutes") to null
                        },
                        selectedIndex = 1,
                    )
                }
            },
        )
        for ((name, content) in nativeScreens) {
            val bmp = screenshotRule.captureScreen(name = name, content = content)
            assertEquals("Expected macan width for $name", 1272, bmp.width)
            assertEquals("Expected macan height for $name", 2800, bmp.height)
            bmp.recycle()
        }
    }
}
