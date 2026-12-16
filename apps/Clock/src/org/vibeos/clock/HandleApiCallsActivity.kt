/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.AlarmClock
import java.time.DayOfWeek
import java.util.Calendar

/**
 * Handles standard Android [AlarmClock] intents:
 * `SET_ALARM`, `SET_TIMER`, `SHOW_ALARMS`, `SHOW_TIMERS`, `DISMISS_ALARM`, `SNOOZE_ALARM`,
 * and `DISMISS_TIMER`. Direct Boot aware.
 */
class HandleApiCallsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = ClockStorage.getInstance(this)
        handleIntent(intent, storage)
        finish()
    }

    private fun handleIntent(intent: Intent?, storage: ClockStorage) {
        when (intent?.action) {
            AlarmClock.ACTION_SET_ALARM -> handleSetAlarm(intent, storage)
            AlarmClock.ACTION_SET_TIMER -> handleSetTimer(intent, storage)
            AlarmClock.ACTION_SHOW_ALARMS -> openClock(ClockActivity.ROUTE_ALARMS)
            AlarmClock.ACTION_SHOW_TIMERS -> openClock(ClockActivity.ROUTE_TIMER)
            AlarmClock.ACTION_DISMISS_ALARM -> handleDismissAlarm(storage)
            AlarmClock.ACTION_SNOOZE_ALARM -> handleSnoozeAlarm()
            AlarmClock.ACTION_DISMISS_TIMER -> handleDismissTimer(storage)
        }
    }

    private fun handleSetAlarm(intent: Intent, storage: ClockStorage) {
        val hour = intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1)
        val minute = intent.getIntExtra(AlarmClock.EXTRA_MINUTES, 0)
        val message = intent.getStringExtra(AlarmClock.EXTRA_MESSAGE).orEmpty()
        val skipUi = intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)
        val daysList = intent.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS)

        if (hour in 0..23 && minute in 0..59) {
            val days = LinkedHashSet<DayOfWeek>()
            daysList?.forEach { calDay ->
                calendarDayToDayOfWeek(calDay)?.let { days.add(it) }
            }
            val alarm = Alarm(
                id = 0L,
                hour = hour,
                minute = minute,
                daysOfWeek = days,
                label = message.trim(),
                enabled = true,
            )
            storage.upsertAlarm(alarm)
            AlarmScheduler.syncNextAlarm(this, storage)
        }

        if (!skipUi) {
            openClock(ClockActivity.ROUTE_ALARMS)
        }
    }

    private fun handleSetTimer(intent: Intent, storage: ClockStorage) {
        val lengthSeconds = intent.getIntExtra(AlarmClock.EXTRA_LENGTH, -1)
        val skipUi = intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)
        if (lengthSeconds > 0) {
            storage.recordBootCountIfUnset(this)
            val durationMillis = lengthSeconds * 1000L
            val elapsed = SystemClock.elapsedRealtime()
            val wall = System.currentTimeMillis()
            val running = TimerState.Running(
                durationMillis = durationMillis,
                endElapsedRealtime = elapsed + durationMillis,
                ringsAtWallMillis = wall + durationMillis,
            )
            storage.saveTimer(running)
            AlarmScheduler.scheduleTimerExpiration(this, running.endElapsedRealtime)
            ClockForegroundService.sync(this, storage)
        }
        if (!skipUi) {
            openClock(ClockActivity.ROUTE_TIMER)
        }
    }

    private fun handleDismissAlarm(storage: ClockStorage) {
        val active = AlarmRingingService.activeAlert.value
        if (active != null && !active.isTimer) {
            startService(
                Intent(this, AlarmRingingService::class.java).apply {
                    action = AlarmRingingService.ACTION_STOP
                },
            )
            return
        }
        // Also disarm the next upcoming snoozed alarm if no alarm is actively ringing.
        val next = AlarmSchedule.nextUpcomingAlarm(
            storage.loadAlarms(),
            System.currentTimeMillis(),
            java.time.ZoneId.systemDefault(),
        )
        if (next != null && next.first.snoozedUntilMillis != null) {
            val updated = if (next.first.daysOfWeek.isEmpty()) {
                next.first.copy(enabled = false, snoozedUntilMillis = null)
            } else {
                next.first.copy(snoozedUntilMillis = null)
            }
            storage.upsertAlarm(updated)
            AlarmScheduler.syncNextAlarm(this, storage)
        }
    }

    private fun handleSnoozeAlarm() {
        val active = AlarmRingingService.activeAlert.value
        if (active != null && !active.isTimer) {
            startService(
                Intent(this, AlarmRingingService::class.java).apply {
                    action = AlarmRingingService.ACTION_SNOOZE
                },
            )
        }
    }

    private fun handleDismissTimer(storage: ClockStorage) {
        storage.saveTimer(TimerState.Idle)
        AlarmScheduler.cancelTimerExpiration(this)
        ClockForegroundService.sync(this, storage)
        if (AlarmRingingService.activeAlert.value?.isTimer == true) {
            startService(
                Intent(this, AlarmRingingService::class.java).apply {
                    action = AlarmRingingService.ACTION_STOP
                },
            )
        }
    }

    private fun openClock(route: String) {
        startActivity(
            Intent(this, ClockActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(ClockActivity.EXTRA_INITIAL_ROUTE, route)
            },
        )
    }

    companion object {
        fun calendarDayToDayOfWeek(calendarDay: Int): DayOfWeek? = when (calendarDay) {
            Calendar.MONDAY -> DayOfWeek.MONDAY
            Calendar.TUESDAY -> DayOfWeek.TUESDAY
            Calendar.WEDNESDAY -> DayOfWeek.WEDNESDAY
            Calendar.THURSDAY -> DayOfWeek.THURSDAY
            Calendar.FRIDAY -> DayOfWeek.FRIDAY
            Calendar.SATURDAY -> DayOfWeek.SATURDAY
            Calendar.SUNDAY -> DayOfWeek.SUNDAY
            else -> null
        }
    }
}
