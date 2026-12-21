/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import java.time.ZoneId

/**
 * Schedules the next upcoming alarm with [AlarmManager.setAlarmClock] (populating the system's
 * next-alarm clock state and waking Doze reliably) and schedules timer expiration with
 * [AlarmManager.setExactAndAllowWhileIdle].
 */
object AlarmScheduler {

    const val ACTION_ALARM_TRIGGER = "org.vibeos.clock.ACTION_ALARM_TRIGGER"
    const val ACTION_TIMER_EXPIRED = "org.vibeos.clock.ACTION_TIMER_EXPIRED"
    const val EXTRA_ALARM_ID = "alarm_id"
    const val EXTRA_TRIGGER_MILLIS = "trigger_millis"

    private const val TAG = "VibeClockScheduler"
    private const val REQ_NEXT_ALARM = 1001
    private const val REQ_SHOW_ALARMS = 1002
    private const val REQ_TIMER = 1003

    /**
     * Recomputes the earliest armed alarm from [storage] and registers it via
     * [AlarmManager.setAlarmClock], or cancels any pending alarm if none are armed.
     *
     * Returns the scheduled `(Alarm, triggerMillis)` pair, or `null`.
     */
    fun syncNextAlarm(
        context: Context,
        storage: ClockStorage,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Pair<Alarm, Long>? {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        if (alarmManager == null) {
            Log.e(TAG, "AlarmManager unavailable; cannot sync next alarm")
            return null
        }
        val deContext = context.createDeviceProtectedStorageContext()
        val alarms = storage.loadAlarms()
        val next = AlarmSchedule.nextUpcomingAlarm(alarms, nowMillis, zone)

        if (next == null) {
            cancelPendingAlarm(deContext, alarmManager)
            return null
        }

        val (alarm, triggerMillis) = next
        val triggerIntent = Intent(deContext, AlarmTriggerReceiver::class.java).apply {
            action = ACTION_ALARM_TRIGGER
            putExtra(EXTRA_ALARM_ID, alarm.id)
            putExtra(EXTRA_TRIGGER_MILLIS, triggerMillis)
        }
        val triggerPi = PendingIntent.getBroadcast(
            deContext,
            REQ_NEXT_ALARM,
            triggerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val showIntent = Intent(deContext, ClockActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val showPi = PendingIntent.getActivity(
            deContext,
            REQ_SHOW_ALARMS,
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val info = AlarmManager.AlarmClockInfo(triggerMillis, showPi)
        return try {
            alarmManager.setAlarmClock(info, triggerPi)
            next
        } catch (e: Throwable) {
            Log.e(TAG, "AlarmManager.setAlarmClock failed for alarmId=${alarm.id} trigger=$triggerMillis", e)
            null
        }
    }

    private fun cancelPendingAlarm(context: Context, alarmManager: AlarmManager) {
        val intent = Intent(context, AlarmTriggerReceiver::class.java).apply {
            action = ACTION_ALARM_TRIGGER
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_NEXT_ALARM,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    fun scheduleTimerExpiration(context: Context, endElapsedRealtime: Long): Boolean {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        if (alarmManager == null) {
            Log.e(TAG, "AlarmManager unavailable; cannot schedule timer expiration")
            return false
        }
        val deContext = context.createDeviceProtectedStorageContext()
        val pi = timerPendingIntent(deContext, PendingIntent.FLAG_UPDATE_CURRENT)
        return try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                endElapsedRealtime,
                pi,
            )
            true
        } catch (e: Throwable) {
            Log.e(
                TAG,
                "AlarmManager.setExactAndAllowWhileIdle failed for timer endElapsedRealtime=$endElapsedRealtime",
                e,
            )
            false
        }
    }

    fun cancelTimerExpiration(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val deContext = context.createDeviceProtectedStorageContext()
        val intent = Intent(deContext, AlarmTriggerReceiver::class.java).apply {
            action = ACTION_TIMER_EXPIRED
        }
        val pi = PendingIntent.getBroadcast(
            deContext,
            REQ_TIMER,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    private fun timerPendingIntent(context: Context, flags: Int): PendingIntent {
        val intent = Intent(context, AlarmTriggerReceiver::class.java).apply {
            action = ACTION_TIMER_EXPIRED
        }
        return PendingIntent.getBroadcast(
            context,
            REQ_TIMER,
            intent,
            flags or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
