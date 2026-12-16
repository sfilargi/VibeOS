/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class ClockScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val utc = ZoneId.of("UTC")

    private fun millis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, utc).toInstant().toEpochMilli()

    private fun sampleAlarms(): List<Alarm> = listOf(
        Alarm(
            id = 1L,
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
            sound = AlarmSound.BELL,
            snoozeMinutes = 10,
            enabled = true,
        ),
        Alarm(
            id = 2L,
            hour = 8,
            minute = 30,
            daysOfWeek = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
            label = "",
            enabled = false,
        ),
        Alarm(
            id = 3L,
            hour = 13,
            minute = 40,
            daysOfWeek = emptySet(),
            label = "Dentist",
            enabled = true,
            onceEpochDay = LocalDate.of(2026, 12, 17).toEpochDay(),
        ),
        Alarm(
            id = 4L,
            hour = 18,
            minute = 0,
            daysOfWeek = WEEK_DAYS_ORDERED.toSet(),
            label = "Tablets",
            enabled = false,
        ),
    )

    @Test
    fun clockAlarmsMatchesStorybookGolden() {
        val now = millis(2026, 12, 13, 20, 10)
        screenshotRule.assertMatchesReferenceComposable(
            name = "clock-alarms",
            expectedContent = StorybookScreens.getValue("clock-alarms"),
            actualContent = {
                MockScreen(status = "20:10") {
                    ClockAlarmsContent(
                        alarms = sampleAlarms(),
                        nowMillis = now,
                        zone = utc,
                    )
                }
            },
        )
    }

    @Test
    fun clockAlarmsEmptyMatchesStorybookGolden() {
        val now = millis(2026, 12, 13, 20, 10)
        screenshotRule.assertMatchesReferenceComposable(
            name = "clock-alarms-empty",
            expectedContent = StorybookScreens.getValue("clock-alarms-empty"),
            actualContent = {
                MockScreen(status = "20:10") {
                    ClockAlarmsContent(
                        alarms = emptyList(),
                        nowMillis = now,
                        zone = utc,
                    )
                }
            },
        )
    }

    @Test
    fun clockAlarmEditorMatchesStorybookGolden() {
        val alarm = sampleAlarms().first()
        screenshotRule.assertMatchesReferenceComposable(
            name = "clock-alarm",
            expectedContent = StorybookScreens.getValue("clock-alarm"),
            actualContent = {
                MockScreen(status = "20:10") {
                    ClockAlarmEditorContent(
                        buffer = AlarmDigitBuffer.fromTime(6, 45),
                        selectedDays = alarm.daysOfWeek,
                        alarmForDetails = alarm,
                        canDelete = true,
                    )
                }
            },
        )
    }

    @Test
    fun clockTimerMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "clock-timer",
            expectedContent = StorybookScreens.getValue("clock-timer"),
            actualContent = {
                MockScreen(status = "20:10") {
                    ClockTimerSetContent(
                        buffer = TimerDigitBuffer("1000"),
                    )
                }
            },
        )
    }

    @Test
    fun clockTimerRunningMatchesStorybookGolden() {
        val ringsAt = millis(2026, 12, 13, 20, 20)
        screenshotRule.assertMatchesReferenceComposable(
            name = "clock-timer-running",
            expectedContent = StorybookScreens.getValue("clock-timer-running"),
            actualContent = {
                MockScreen(status = "20:12") {
                    ClockTimerRunningContent(
                        remainingMillis = (7 * 60 + 42) * 1000L,
                        ringsAtWallMillis = ringsAt,
                        zone = utc,
                    )
                }
            },
        )
    }

    @Test
    fun clockStopwatchRunningMatchesStorybookGolden() {
        val startedAt = millis(2026, 12, 13, 20, 6)
        screenshotRule.assertMatchesReferenceComposable(
            name = "clock-stopwatch",
            expectedContent = StorybookScreens.getValue("clock-stopwatch"),
            actualContent = {
                MockScreen(status = "20:10") {
                    ClockStopwatchContent(
                        state = StopwatchState.Running(
                            accumulatedMillis = 0L,
                            startedElapsedRealtime = 1000L,
                            startedAtWallMillis = startedAt,
                        ),
                        nowElapsedRealtime = 1000L + (4 * 60 + 12) * 1000L,
                        zone = utc,
                    )
                }
            },
        )
    }

    @Test
    fun clockStopwatchStoppedMatchesStorybookGolden() {
        val stoppedAt = millis(2026, 12, 13, 20, 10)
        screenshotRule.assertMatchesReferenceComposable(
            name = "clock-stopwatch-stopped",
            expectedContent = StorybookScreens.getValue("clock-stopwatch-stopped"),
            actualContent = {
                MockScreen(status = "20:11") {
                    ClockStopwatchContent(
                        state = StopwatchState.Stopped(
                            elapsedMillis = (4 * 60 + 12) * 1000L,
                            stoppedAtWallMillis = stoppedAt,
                        ),
                        nowElapsedRealtime = 0L,
                        zone = utc,
                    )
                }
            },
        )
    }

    @Test
    fun clockRingingMatchesStorybookGolden() {
        val ringingAt = millis(2026, 12, 14, 6, 45)
        val alert = RingingAlert(
            isTimer = false,
            alarmId = 1L,
            label = "Wake up",
            snoozeMinutes = 10,
            sound = AlarmSound.BELL,
            firedAtMillis = ringingAt,
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "clock-ringing",
            expectedContent = StorybookScreens.getValue("clock-ringing"),
            actualContent = {
                MockScreen {
                    ClockRingingContent(
                        alert = alert,
                        nowMillis = ringingAt,
                        zone = utc,
                        onSnooze = {},
                        onStop = {},
                    )
                }
            },
        )
    }

    @Test
    fun clockAlarmDetailsRendersAtMacanResolution() {
        val bmp = screenshotRule.captureScreen("clock-alarm-details") {
            MockScreen(status = "20:10") {
                ClockAlarmDetailsContent(
                    label = "Wake up",
                    sound = AlarmSound.BELL,
                    snoozeMinutes = 10,
                )
            }
        }
        assertEquals(1272, bmp.width)
        assertEquals(2800, bmp.height)
    }
}
