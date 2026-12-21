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
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.vibeos.clock.lib.R

/**
 * Direct Boot aware foreground service that plays `STREAM_ALARM` audio from APK-bundled raw
 * resources + vibration, requests transient `USAGE_ALARM` audio focus, auto-silences after 10 min
 * (matching AOSP DeskClock), posts a `CATEGORY_ALARM` full-screen notification (suppressed from
 * Ledger by `VibeLedgerLib`), and launches [ClockRingingActivity] over the lock screen and active
 * unlocked apps.
 */
class AlarmRingingService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var vibratorManager: VibratorManager? = null
    private var currentAlert: RingingAlert? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoSilenceRunnable = Runnable {
        clearPendingAlerts()
        stopRinging()
        stopSelf()
    }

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
                    vibrate = intent.getBooleanExtra(ClockRingingActivity.EXTRA_VIBRATE, true),
                )
                val queued = parseQueuedAlerts(intent.getStringExtra(EXTRA_QUEUED_ALERTS_JSON))
                synchronized(pendingLock) {
                    pendingAlerts.addAll(queued)
                }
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
                    val storage = ClockStorage.getInstance(this)
                    val alarm = storage.findAlarm(alarmId)
                    if (alarm != null) {
                        val snoozeUntil = System.currentTimeMillis() + snoozeMin * 60_000L
                        storage.upsertAlarm(
                            alarm.copy(enabled = true, snoozedUntilMillis = snoozeUntil),
                        )
                        AlarmScheduler.syncNextAlarm(this, storage)
                    }
                }
                advanceOrStop()
            }

            ACTION_STOP -> {
                advanceOrStop()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        clearPendingAlerts()
        stopRinging()
        super.onDestroy()
    }

    private fun advanceOrStop() {
        val next = pollNextPendingAlert(System.currentTimeMillis())
        if (next != null) {
            beginRinging(next)
        } else {
            stopRinging()
            stopSelf()
        }
    }

    private fun beginRinging(alert: RingingAlert) {
        stopPlaybackAndTimers()
        currentAlert = alert
        _activeAlert.value = alert
        AlarmWakeLock.acquire(this, AlarmWakeLock.RINGING_TIMEOUT_MILLIS)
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
            .setContentIntent(fullScreenPi)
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

        startAudioAndVibration(alert.sound, alert.vibrate)

        val silenceMin = ClockStorage.getInstance(this).loadSettings().silenceAfterMinutes
        if (silenceMin > 0) {
            val autoSilenceMs = silenceMin * 60_000L
            val elapsed = (System.currentTimeMillis() - alert.firedAtMillis).coerceAtLeast(0L)
            val remainingAutoSilence = (autoSilenceMs - elapsed).coerceIn(1_000L, autoSilenceMs)
            mainHandler.postDelayed(autoSilenceRunnable, remainingAutoSilence)
        }

        try {
            startActivity(fullScreenIntent)
        } catch (e: Exception) {
            Log.w(TAG, "Direct startActivity(ClockRingingActivity) failed; fullScreenIntent remains active", e)
        }
    }

    private fun startAudioAndVibration(sound: AlarmSound, vibrate: Boolean) {
        val rawResId = rawResIdFor(sound)
        if (rawResId != null) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            try {
                val am = getSystemService(AudioManager::class.java)
                if (am == null) {
                    Log.e(TAG, "AudioManager unavailable; cannot request alarm audio focus")
                } else {
                    audioManager = am
                    val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(attrs)
                        .setWillPauseWhenDucked(false)
                        .build()
                    val focusRes = am.requestAudioFocus(focusRequest)
                    if (focusRes != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                        Log.w(TAG, "AudioManager.requestAudioFocus returned $focusRes")
                    }
                    audioFocusRequest = focusRequest
                }
            } catch (e: Exception) {
                Log.e(TAG, "AudioManager.requestAudioFocus failed", e)
                audioFocusRequest = null
            }

            if (!startRawResourcePlayer(rawResId, attrs)) {
                Log.e(TAG, "Alarm audio playback failed for sound=$sound (rawResId=$rawResId)")
            }
        }

        if (!vibrate) return
        try {
            val vm = getSystemService(VibratorManager::class.java)
            if (vm == null) {
                Log.e(TAG, "VibratorManager unavailable; cannot vibrate for alarm")
            } else {
                vibratorManager = vm
                val vib = vm.defaultVibrator
                if (vib.hasVibrator()) {
                    val effect = VibrationEffect.createWaveform(longArrayOf(0L, 400L, 600L), 0)
                    val vibAttrs = VibrationAttributes.Builder()
                        .setUsage(VibrationAttributes.USAGE_ALARM)
                        .build()
                    vib.vibrate(effect, vibAttrs)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start alarm vibration", e)
        }
    }

    private fun startRawResourcePlayer(rawResId: Int, attrs: AudioAttributes): Boolean {
        return try {
            resources.openRawResourceFd(rawResId).use { afd ->
                val mp = MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setOnErrorListener { player, what, extra ->
                        Log.e(TAG, "MediaPlayer error what=$what extra=$extra for rawResId=$rawResId")
                        try {
                            player.release()
                        } catch (re: Exception) {
                            Log.w(TAG, "MediaPlayer.release failed in onError", re)
                        }
                        if (mediaPlayer === player) {
                            mediaPlayer = null
                        }
                        true
                    }
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    isLooping = true
                    prepare()
                    start()
                }
                mediaPlayer = mp
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start alarm MediaPlayer for rawResId=$rawResId", e)
            try {
                mediaPlayer?.release()
            } catch (re: Exception) {
                Log.w(TAG, "MediaPlayer.release failed after start error", re)
            }
            mediaPlayer = null
            false
        }
    }

    private fun stopPlaybackAndTimers() {
        mainHandler.removeCallbacks(autoSilenceRunnable)
        try {
            mediaPlayer?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "MediaPlayer.stop failed", e)
        }
        try {
            mediaPlayer?.release()
        } catch (e: Exception) {
            Log.w(TAG, "MediaPlayer.release failed", e)
        }
        mediaPlayer = null

        try {
            audioFocusRequest?.let { req -> audioManager?.abandonAudioFocusRequest(req) }
        } catch (e: Exception) {
            Log.w(TAG, "AudioManager.abandonAudioFocusRequest failed", e)
        }
        audioFocusRequest = null
        audioManager = null

        try {
            vibratorManager?.defaultVibrator?.cancel()
        } catch (e: Exception) {
            Log.w(TAG, "Vibrator.cancel failed", e)
        }
        vibratorManager = null
    }

    private fun stopRinging() {
        stopPlaybackAndTimers()
        currentAlert = null
        _activeAlert.value = null
        AlarmWakeLock.release()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun ensureChannel() {
        ensureChannel(this)
    }

    companion object {
        private const val TAG = "VibeClockRinging"
        const val ACTION_START = "org.vibeos.clock.RING_START"
        const val ACTION_SNOOZE = "org.vibeos.clock.RING_SNOOZE"
        const val ACTION_STOP = "org.vibeos.clock.RING_STOP"

        /** Default auto-silence duration matching AOSP DeskClock (10 minutes). */
        const val AUTO_SILENCE_MILLIS: Long = 10 * 60_000L

        const val EXTRA_QUEUED_ALERTS_JSON = "queued_alerts_json"

        const val CHANNEL_RINGING = "vibe_clock_ringing"
        // Legacy r36 channel ID migrated once (preserving user choices) and deleted.
        const val LEGACY_CHANNEL_RINGING = "rams_clock_ringing"

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            org.vibeos.design.StorageMigrations.migrateNotificationChannel(
                nm = nm,
                oldId = LEGACY_CHANNEL_RINGING,
                newId = CHANNEL_RINGING,
                name = "Alarms",
                defaultImportance = NotificationManager.IMPORTANCE_HIGH,
            ) {
                setSound(null, null)
                enableVibration(false)
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        }
        private const val NOTIF_ID_RINGING = 2001
        private const val REQ_FULLSCREEN = 2010
        private const val REQ_STOP = 2011
        private const val REQ_SNOOZE = 2012

        private val _activeAlert = MutableStateFlow<RingingAlert?>(null)
        val activeAlert: StateFlow<RingingAlert?> = _activeAlert.asStateFlow()

        private val pendingLock = Any()
        private val pendingAlerts = ArrayDeque<RingingAlert>()

        fun hasPendingAlerts(): Boolean = synchronized(pendingLock) {
            pendingAlerts.isNotEmpty()
        }

        internal fun clearPendingAlerts() = synchronized(pendingLock) {
            pendingAlerts.clear()
        }

        fun resetStateForTests() {
            clearPendingAlerts()
            _activeAlert.value = null
            AlarmWakeLock.release()
        }

        private fun pollNextPendingAlert(nowMillis: Long): RingingAlert? = synchronized(pendingLock) {
            while (pendingAlerts.isNotEmpty()) {
                val candidate = pendingAlerts.removeFirst()
                val elapsed = (nowMillis - candidate.firedAtMillis).coerceAtLeast(0L)
                if (elapsed < AUTO_SILENCE_MILLIS) {
                    return@synchronized candidate
                }
            }
            null
        }

        /** Maps each [AlarmSound] to its Direct-Boot-safe APK raw resource, or `null` for silent. */
        fun rawResIdFor(sound: AlarmSound): Int? = when (sound) {
            AlarmSound.BELL -> R.raw.alarm_bell
            AlarmSound.CHIME -> R.raw.alarm_chime
            AlarmSound.TONE -> R.raw.alarm_tone
            AlarmSound.SILENT -> null
        }

        fun startRinging(context: Context, alert: RingingAlert) {
            startRinging(context, listOf(alert))
        }

        fun startRinging(context: Context, alerts: List<RingingAlert>) {
            val primary = alerts.firstOrNull() ?: return
            val intent = Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_START
                putExtra(ClockRingingActivity.EXTRA_IS_TIMER, primary.isTimer)
                putExtra(ClockRingingActivity.EXTRA_ALARM_ID, primary.alarmId)
                putExtra(ClockRingingActivity.EXTRA_LABEL, primary.label)
                putExtra(ClockRingingActivity.EXTRA_SNOOZE_MINUTES, primary.snoozeMinutes)
                putExtra(ClockRingingActivity.EXTRA_SOUND, primary.sound.name)
                putExtra(ClockRingingActivity.EXTRA_FIRED_AT, primary.firedAtMillis)
                putExtra(ClockRingingActivity.EXTRA_VIBRATE, primary.vibrate)
                if (alerts.size > 1) {
                    putExtra(EXTRA_QUEUED_ALERTS_JSON, serializeAlerts(alerts.drop(1)))
                }
            }
            context.startForegroundService(intent)
        }

        internal fun serializeAlerts(alerts: List<RingingAlert>): String {
            val arr = JSONArray()
            for (alert in alerts) {
                arr.put(
                    JSONObject().apply {
                        put("isTimer", alert.isTimer)
                        put("alarmId", alert.alarmId)
                        put("label", alert.label)
                        put("snoozeMinutes", alert.snoozeMinutes)
                        put("sound", alert.sound.name)
                        put("firedAtMillis", alert.firedAtMillis)
                        put("vibrate", alert.vibrate)
                    },
                )
            }
            return arr.toString()
        }

        internal fun parseQueuedAlerts(raw: String?): List<RingingAlert> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                val out = ArrayList<RingingAlert>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    out.add(
                        RingingAlert(
                            isTimer = obj.optBoolean("isTimer", false),
                            alarmId = obj.optLong("alarmId", -1L),
                            label = obj.optString("label", ""),
                            snoozeMinutes = obj.optInt("snoozeMinutes", 10).coerceIn(1, 60),
                            sound = AlarmSound.fromName(obj.optString("sound", AlarmSound.BELL.name)),
                            firedAtMillis = obj.optLong("firedAtMillis", System.currentTimeMillis()),
                            vibrate = obj.optBoolean("vibrate", true),
                        ),
                    )
                }
                out
            } catch (e: Exception) {
                Log.w(TAG, "Failed to parse queued alerts JSON", e)
                emptyList()
            }
        }
    }
}
