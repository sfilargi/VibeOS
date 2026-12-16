/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Direct Boot aware receiver that reschedules armed alarms from Device-Protected storage on
 * `LOCKED_BOOT_COMPLETED`, `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `LOCALE_CHANGED`,
 * and `MY_PACKAGE_REPLACED`.
 *
 * Tracks `Settings.Global.BOOT_COUNT` in DE storage so pre-boot timer/stopwatch state is cleared
 * only when the device actually reboots (preserving BFU-started timers across `BOOT_COMPLETED`
 * and preventing spoofed explicit boot intents from wiping running state).
 */
class AlarmBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val storage = ClockStorage.getInstance(context)
        if (action == Intent.ACTION_LOCKED_BOOT_COMPLETED || action == Intent.ACTION_BOOT_COMPLETED) {
            val currentBootCount = ClockStorage.readSystemBootCount(context)
            val lastBootCount = storage.loadBootCount()
            if (currentBootCount >= 0 && currentBootCount != lastBootCount) {
                if (storage.loadTimer() is TimerState.Running) {
                    storage.saveTimer(TimerState.Idle)
                }
                AlarmScheduler.cancelTimerExpiration(context)
                if (storage.loadStopwatch() is StopwatchState.Running) {
                    storage.saveStopwatch(StopwatchState.Idle)
                }
                ClockForegroundService.sync(context, storage)
                storage.saveBootCount(currentBootCount)
            }
        }
        AlarmScheduler.syncNextAlarm(context, storage)
    }

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}
