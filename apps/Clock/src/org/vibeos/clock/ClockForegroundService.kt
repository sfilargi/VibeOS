/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import java.time.ZoneId

/**
 * Direct Boot aware foreground service that keeps the process alive while a Timer or Stopwatch
 * is actively running. Its ongoing foreground notification is suppressed from Ledger by
 * `VibeLedgerLib`.
 */
class ClockForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val storage = ClockStorage.getInstance(this)
        val timer = storage.loadTimer()
        val stopwatch = storage.loadStopwatch()

        if (timer !is TimerState.Running && stopwatch !is StopwatchState.Running) {
            // Fulfill startForegroundService() contract before stopping so rapid Start->Stop
            // never throws ForegroundServiceDidNotStartInTimeException.
            val minimalNotif = Notification.Builder(this, CHANNEL_ONGOING)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Clock")
                .setOngoing(true)
                .build()
            startForeground(
                NOTIF_ID_ONGOING,
                minimalNotif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val route = if (timer is TimerState.Running) {
            ClockActivity.ROUTE_TIMER
        } else {
            ClockActivity.ROUTE_STOPWATCH
        }
        val openIntent = Intent(this, ClockActivity::class.java).apply {
            setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(ClockActivity.EXTRA_INITIAL_ROUTE, route)
        }
        val openPi = PendingIntent.getActivity(
            this,
            REQ_OPEN,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = when {
            timer is TimerState.Running && stopwatch is StopwatchState.Running -> "Timer and stopwatch running"
            timer is TimerState.Running -> "Timer running"
            else -> "Stopwatch running"
        }
        val text = when {
            timer is TimerState.Running ->
                "Rings at ${AlarmSchedule.formatWallTime(timer.ringsAtWallMillis, ZoneId.systemDefault())}"
            stopwatch is StopwatchState.Running ->
                "Started at ${AlarmSchedule.formatWallTime(stopwatch.startedAtWallMillis, ZoneId.systemDefault())}"
            else -> ""
        }

        val notif = Notification.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openPi)
            .build()

        startForeground(
            NOTIF_ID_ONGOING,
            notif,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        return START_STICKY
    }

    private fun ensureChannel() {
        ensureChannel(this)
    }

    companion object {
        const val CHANNEL_ONGOING = "vibe_clock_ongoing"
        // Legacy r36 channel ID migrated once (preserving user choices) and deleted.
        const val LEGACY_CHANNEL_ONGOING = "rams_clock_ongoing"
        private const val NOTIF_ID_ONGOING = 2002
        private const val REQ_OPEN = 2020

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            org.vibeos.design.StorageMigrations.migrateNotificationChannel(
                nm = nm,
                oldId = LEGACY_CHANNEL_ONGOING,
                newId = CHANNEL_ONGOING,
                name = "Timer and stopwatch",
                defaultImportance = NotificationManager.IMPORTANCE_LOW,
            ) {
                setSound(null, null)
                enableVibration(false)
            }
        }

        fun sync(context: Context, storage: ClockStorage) {
            val active = storage.loadTimer() is TimerState.Running ||
                storage.loadStopwatch() is StopwatchState.Running
            val intent = Intent(context, ClockForegroundService::class.java)
            if (active) {
                context.startForegroundService(intent)
            } else {
                context.stopService(intent)
            }
        }
    }
}
