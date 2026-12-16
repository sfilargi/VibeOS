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
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager

/**
 * Direct Boot aware foreground service that plays `STREAM_ALARM` audio + vibration, posts a
 * `CATEGORY_ALARM` full-screen notification (suppressed from Ledger by `RamsLedgerLib`), and
 * launches [ClockRingingActivity] over the lock screen.
 */
class AlarmRingingService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var mediaPlayer: MediaPlayer? = null
    private var vibratorManager: VibratorManager? = null
    private var currentAlert: RingingAlert? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val alert = RingingAlert(
                    isTimer = intent.getBooleanExtra(ClockRingingActivity.EXTRA_IS_TIMER, false),
                    alarmId = intent.getLongExtra(ClockRingingActivity.EXTRA_ALARM_ID, -1L),
                    label = intent.getStringExtra(ClockRingingActivity.EXTRA_LABEL).orEmpty(),
                    snoozeMinutes = intent.getIntExtra(ClockRingingActivity.EXTRA_SNOOZE_MINUTES, 10),
                    sound = AlarmSound.fromName(intent.getStringExtra(ClockRingingActivity.EXTRA_SOUND)),
                    firedAtMillis = intent.getLongExtra(
                        ClockRingingActivity.EXTRA_FIRED_AT,
                        System.currentTimeMillis(),
                    ),
                )
                beginRinging(alert)
            }

            ACTION_SNOOZE -> {
                val alert = currentAlert
                val alarmId = intent.getLongExtra(
                    ClockRingingActivity.EXTRA_ALARM_ID,
                    alert?.alarmId ?: -1L,
                )
                val snoozeMin = intent.getIntExtra(
                    ClockRingingActivity.EXTRA_SNOOZE_MINUTES,
                    alert?.snoozeMinutes ?: 10,
                ).coerceIn(1, 60)
                if (alarmId > 0L) {
                    val storage = ClockStorage(this)
                    val alarm = storage.findAlarm(alarmId)
                    if (alarm != null) {
                        val snoozeUntil = System.currentTimeMillis() + snoozeMin * 60_000L
                        storage.upsertAlarm(
                            alarm.copy(enabled = true, snoozedUntilMillis = snoozeUntil),
                        )
                        AlarmScheduler.syncNextAlarm(this, storage)
                    }
                }
                stopRinging()
                stopSelf()
            }

            ACTION_STOP -> {
                stopRinging()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopRinging()
        super.onDestroy()
    }

    private fun beginRinging(alert: RingingAlert) {
        stopRinging()
        currentAlert = alert
        acquireWakeLock()
        ensureChannel()

        val fullScreenIntent = ClockRingingActivity.createIntent(this, alert)
        val fullScreenPi = PendingIntent.getActivity(
            this,
            REQ_FULLSCREEN,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPi = PendingIntent.getService(
            this,
            REQ_STOP,
            Intent(this, AlarmRingingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = Notification.Builder(this, CHANNEL_RINGING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(if (alert.isTimer) "Timer" else "Alarm")
            .setContentText(AlarmSchedule.formatRingingSubtitle(alert))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPi, true)
            .addAction(Notification.Action.Builder(null, "Stop", stopPi).build())

        if (!alert.isTimer) {
            val snoozePi = PendingIntent.getService(
                this,
                REQ_SNOOZE,
                Intent(this, AlarmRingingService::class.java).apply {
                    action = ACTION_SNOOZE
                    putExtra(ClockRingingActivity.EXTRA_ALARM_ID, alert.alarmId)
                    putExtra(ClockRingingActivity.EXTRA_SNOOZE_MINUTES, alert.snoozeMinutes)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(Notification.Action.Builder(null, "Snooze", snoozePi).build())
        }

        startForeground(
            NOTIF_ID_RINGING,
            builder.build(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )

        startAudioAndVibration(alert.sound)
        try {
            startActivity(fullScreenIntent)
        } catch (_: Exception) {
            // Full-screen intent on the notification handles locked / background launches.
        }
    }

    private fun startAudioAndVibration(sound: AlarmSound) {
        if (sound != AlarmSound.SILENT) {
            try {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                if (uri != null) {
                    val attrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    mediaPlayer = MediaPlayer().apply {
                        setAudioAttributes(attrs)
                        setDataSource(this@AlarmRingingService, uri)
                        isLooping = true
                        prepare()
                        start()
                    }
                }
            } catch (_: Exception) {
                mediaPlayer?.release()
                mediaPlayer = null
            }
        }

        try {
            val vm = getSystemService(VibratorManager::class.java)
            vibratorManager = vm
            val vib = vm?.defaultVibrator
            if (vib != null && vib.hasVibrator()) {
                val effect = VibrationEffect.createWaveform(longArrayOf(0L, 400L, 600L), 0)
                val vibAttrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vib.vibrate(effect, vibAttrs)
            }
        } catch (_: Exception) {
            // Ignore vibration failures in headless/test environments.
        }
    }

    private fun stopRinging() {
        currentAlert = null
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null

        try {
            vibratorManager?.defaultVibrator?.cancel()
        } catch (_: Exception) {
        }
        vibratorManager = null

        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wakeLock = null

        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(PowerManager::class.java) ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RamsClock:AlarmRinging").apply {
                setReferenceCounted(false)
                acquire(10 * 60_000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_RINGING,
            "Alarms",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            setSound(null, null)
            enableVibration(false)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_START = "org.vibeos.clock.RING_START"
        const val ACTION_SNOOZE = "org.vibeos.clock.RING_SNOOZE"
        const val ACTION_STOP = "org.vibeos.clock.RING_STOP"

        private const val CHANNEL_RINGING = "rams_clock_ringing"
        private const val NOTIF_ID_RINGING = 2001
        private const val REQ_FULLSCREEN = 2010
        private const val REQ_STOP = 2011
        private const val REQ_SNOOZE = 2012

        fun startRinging(context: Context, alert: RingingAlert) {
            val intent = Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_START
                putExtra(ClockRingingActivity.EXTRA_IS_TIMER, alert.isTimer)
                putExtra(ClockRingingActivity.EXTRA_ALARM_ID, alert.alarmId)
                putExtra(ClockRingingActivity.EXTRA_LABEL, alert.label)
                putExtra(ClockRingingActivity.EXTRA_SNOOZE_MINUTES, alert.snoozeMinutes)
                putExtra(ClockRingingActivity.EXTRA_SOUND, alert.sound.name)
                putExtra(ClockRingingActivity.EXTRA_FIRED_AT, alert.firedAtMillis)
            }
            context.startForegroundService(intent)
        }
    }
}
