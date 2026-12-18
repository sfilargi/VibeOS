/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.ZoneId

/**
 * Receives scheduled alarm and timer expiration broadcasts from [AlarmManager], acquires a
 * handoff [AlarmWakeLock] across the receiver-to-service transition, processes all due
 * simultaneous alarms, and delegates ringing to [AlarmRingingService] (Direct Boot safe).
 */
class AlarmTriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val deContext = context.createDeviceProtectedStorageContext()
        val storage = ClockStorage.getInstance(deContext)
        val nowMillis = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()

        when (action) {
            AlarmScheduler.ACTION_ALARM_TRIGGER -> {
                val primaryAlarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                val triggerMillis = if (intent.hasExtra(AlarmScheduler.EXTRA_TRIGGER_MILLIS)) {
                    intent.getLongExtra(AlarmScheduler.EXTRA_TRIGGER_MILLIS, nowMillis)
                } else {
                    null
                }
                val cutoffMillis = if (triggerMillis != null) {
                    maxOf(nowMillis, triggerMillis)
                } else {
                    nowMillis
                }

                val allAlarms = storage.loadAlarms()
                val dueAlarms = AlarmSchedule.findDueAlarms(
                    alarms = allAlarms,
                    primaryAlarmId = primaryAlarmId,
                    triggerMillis = triggerMillis,
                    nowMillis = nowMillis,
                    zone = zone,
                )

                if (dueAlarms.isNotEmpty()) {
                    val dueById = dueAlarms.associateBy { it.id }
                    val updatedAll = allAlarms.map { alarm ->
                        if (alarm.id in dueById) {
                            if (alarm.daysOfWeek.isEmpty()) {
                                alarm.copy(enabled = false, snoozedUntilMillis = null)
                            } else {
                                alarm.copy(snoozedUntilMillis = null)
                            }
                        } else {
                            alarm
                        }
                    }
                    storage.saveAlarms(updatedAll)

                    val alerts = dueAlarms.map { alarm ->
                        RingingAlert(
                            isTimer = false,
                            alarmId = alarm.id,
                            label = alarm.label,
                            snoozeMinutes = alarm.snoozeMinutes,
                            sound = alarm.sound,
                            firedAtMillis = nowMillis,
                            vibrate = alarm.vibrate,
                        )
                    }
                    AlarmWakeLock.acquire(deContext, AlarmWakeLock.HANDOFF_TIMEOUT_MILLIS)
                    AlarmRingingService.startRinging(deContext, alerts)
                }

                AlarmScheduler.syncNextAlarm(
                    context = context,
                    storage = storage,
                    nowMillis = cutoffMillis,
                    zone = zone,
                )
            }

            AlarmScheduler.ACTION_TIMER_EXPIRED -> {
                storage.saveTimer(TimerState.Idle)
                ClockForegroundService.sync(deContext, storage)
                val settings = storage.loadSettings()
                val alert = RingingAlert(
                    isTimer = true,
                    alarmId = -1L,
                    label = "Timer finished",
                    snoozeMinutes = 0,
                    sound = settings.timerSound,
                    firedAtMillis = nowMillis,
                    vibrate = settings.timerVibrate,
                )
                AlarmWakeLock.acquire(deContext, AlarmWakeLock.HANDOFF_TIMEOUT_MILLIS)
                AlarmRingingService.startRinging(deContext, alert)
            }
        }
    }
}
