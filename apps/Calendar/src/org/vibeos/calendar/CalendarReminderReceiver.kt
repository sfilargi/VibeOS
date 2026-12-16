/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import java.time.ZoneId
import java.util.concurrent.Executors

/**
 * Handles `CalendarContract.ACTION_EVENT_REMINDER` broadcasts from system `CalendarProvider`
 * and posts clean, plain-language reminder notifications routed into `Ledger` (`From machines`).
 */
class CalendarReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != CalendarContract.ACTION_EVENT_REMINDER) return
        val alarmTime = intent.data?.lastPathSegment?.toLongOrNull() ?: return
        val appContext = context.applicationContext ?: context
        val pending = goAsync()
        if (pending == null) {
            processReminder(appContext, alarmTime)
        } else {
            reminderExecutor.execute {
                try {
                    processReminder(appContext, alarmTime)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    private fun processReminder(context: Context, alarmTime: Long) {
        val alerts = queryFiringAlerts(context, alarmTime)
        if (alerts.isEmpty()) return

        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(nm)
        val zone = ZoneId.systemDefault()

        for (alert in alerts) {
            val text = formatReminderText(alert, zone)
            val openIntent = Intent(context, CalendarActivity::class.java).apply {
                putExtra(CalendarActivity.EXTRA_EVENT_ID, alert.eventId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val notifId = alert.alertId.toInt()
            val pending = PendingIntent.getActivity(
                context,
                notifId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_calendar_reminder)
                .setContentTitle(alert.title.ifBlank { "Event" })
                .setContentText(text)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            nm.notify(notifId, notification)
            markAlertFired(context, alert.alertId)
        }
    }

    internal data class FiringAlert(
        val alertId: Long,
        val eventId: Long,
        val title: String,
        val location: String,
        val beginMillis: Long,
        val allDay: Boolean,
    )

    internal fun formatReminderText(alert: FiringAlert, zone: ZoneId): String {
        val timePart = if (alert.allDay) {
            "All day"
        } else {
            "Starts at ${CalendarMath.formatTime(alert.beginMillis, zone)}"
        }
        val loc = alert.location.trim()
        return if (loc.isNotEmpty()) "$timePart  ·  $loc" else timePart
    }

    private fun queryFiringAlerts(context: Context, alarmTime: Long): List<FiringAlert> {
        val projection = arrayOf(
            CalendarContract.CalendarAlerts._ID,
            CalendarContract.CalendarAlerts.EVENT_ID,
            CalendarContract.CalendarAlerts.TITLE,
            CalendarContract.CalendarAlerts.EVENT_LOCATION,
            CalendarContract.CalendarAlerts.BEGIN,
            CalendarContract.CalendarAlerts.ALL_DAY,
        )
        return runCatching {
            context.contentResolver.query(
                CalendarContract.CalendarAlerts.CONTENT_URI,
                projection,
                "${CalendarContract.CalendarAlerts.ALARM_TIME} <= ? AND ${CalendarContract.CalendarAlerts.STATE} = ?",
                arrayOf(
                    alarmTime.toString(),
                    CalendarContract.CalendarAlerts.STATE_SCHEDULED.toString(),
                ),
                "${CalendarContract.CalendarAlerts.BEGIN} ASC",
            )?.use { c ->
                val list = mutableListOf<FiringAlert>()
                while (c.moveToNext()) {
                    list.add(
                        FiringAlert(
                            alertId = c.getLong(0),
                            eventId = c.getLong(1),
                            title = c.getString(2).orEmpty(),
                            location = c.getString(3).orEmpty(),
                            beginMillis = c.getLong(4),
                            allDay = c.getInt(5) != 0,
                        ),
                    )
                }
                list
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun markAlertFired(context: Context, alertId: Long) {
        runCatching {
            val values = ContentValues().apply {
                put(CalendarContract.CalendarAlerts.STATE, CalendarContract.CalendarAlerts.STATE_FIRED)
            }
            context.contentResolver.update(
                CalendarContract.CalendarAlerts.CONTENT_URI,
                values,
                "${CalendarContract.CalendarAlerts._ID} = ?",
                arrayOf(alertId.toString()),
            )
        }
    }

    private fun ensureChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Calendar reminders",
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        nm.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "calendar_reminders"
        private val reminderExecutor = Executors.newSingleThreadExecutor()
    }
}
