/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives scheduled alarm and timer expiration broadcasts from [AlarmManager] and delegates
 * ringing to [AlarmRingingService] (Direct Boot safe).
 */
class AlarmTriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val deContext = context.createDeviceProtectedStorageContext()
        val storage = ClockStorage(deContext)
        val nowMillis = System.currentTimeMillis()

        when (action) {
            AlarmScheduler.ACTION_ALARM_TRIGGER -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                val alarm = storage.findAlarm(alarmId)
                if (alarm != null && alarm.enabled) {
                    val alert = RingingAlert(
                        isTimer = false,
                        alarmId = alarm.id,
                        label = alarm.label,
                        snoozeMinutes = alarm.snoozeMinutes,
                        sound = alarm.sound,
                        firedAtMillis = nowMillis,
                    )
                    AlarmRingingService.startRinging(deContext, alert)
                }
                // Schedule the following alarm if any (after clearing snooze on the fired one).
                if (alarm != null) {
                    val updated = if (alarm.daysOfWeek.isEmpty()) {
                        alarm.copy(enabled = false, snoozedUntilMillis = null)
                    } else {
                        alarm.copy(snoozedUntilMillis = null)
                    }
                    storage.upsertAlarm(updated)
                }
                AlarmScheduler.syncNextAlarm(deContext, storage, nowMillis = nowMillis + 1_000L)
            }

            AlarmScheduler.ACTION_TIMER_EXPIRED -> {
                storage.saveTimer(TimerState.Idle)
                ClockForegroundService.sync(deContext, storage)
                val alert = RingingAlert(
                    isTimer = true,
                    alarmId = -1L,
                    label = "Timer finished",
                    snoozeMinutes = 0,
                    sound = AlarmSound.BELL,
                    firedAtMillis = nowMillis,
                )
                AlarmRingingService.startRinging(deContext, alert)
            }
        }
    }
}
