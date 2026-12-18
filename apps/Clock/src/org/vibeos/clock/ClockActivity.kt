/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Main VibeOS v5 Clock activity (`org.vibeos.clock/.ClockActivity`).
 * Direct Boot aware: operates strictly on Device-Protected storage via [ClockStorage].
 */
class ClockActivity : ComponentActivity() {

    lateinit var storage: ClockStorage
        private set

    private var route by mutableStateOf<ClockRoute>(ClockRoute.Alarms)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        storage = ClockStorage.getInstance(this)
        applyRouteIntent(intent)

        setContent {
            val alarms by storage.alarms.collectAsState()
            val timerState by storage.timer.collectAsState()
            val stopwatchState by storage.stopwatch.collectAsState()
            val worldCities by storage.worldCities.collectAsState()
            val bedtime by storage.bedtime.collectAsState()
            val settings by storage.settings.collectAsState()

            var alarmVolumePercent by remember { mutableIntStateOf(readAlarmVolumePercent()) }
            var nowWall by remember { mutableLongStateOf(System.currentTimeMillis()) }
            var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

            LaunchedEffect(route) {
                if (route == ClockRoute.Settings) {
                    alarmVolumePercent = readAlarmVolumePercent()
                }
            }

            val tickPeriodMs = when {
                route == ClockRoute.Stopwatch && stopwatchState is StopwatchState.Running -> 50L
                timerState is TimerState.Running || stopwatchState is StopwatchState.Running -> 250L
                route == ClockRoute.World -> 1_000L
                else -> 15_000L
            }
            LaunchedEffect(tickPeriodMs) {
                while (true) {
                    nowWall = System.currentTimeMillis()
                    nowElapsed = SystemClock.elapsedRealtime()
                    delay(tickPeriodMs)
                }
            }

            ClockApp(
                alarms = alarms,
                timerState = timerState,
                stopwatchState = stopwatchState,
                worldCityNames = worldCities,
                bedtimeConfig = bedtime,
                settings = settings,
                alarmVolumePercent = alarmVolumePercent,
                route = route,
                nowWallMillis = nowWall,
                nowElapsedRealtime = nowElapsed,
                onRouteChange = { next ->
                    nowWall = System.currentTimeMillis()
                    nowElapsed = SystemClock.elapsedRealtime()
                    route = next
                },
                onToggleAlarm = { id, enabled ->
                    storage.setAlarmEnabled(id, enabled)
                    AlarmScheduler.syncNextAlarm(this, storage)
                },
                onSaveAlarm = { alarm ->
                    storage.upsertAlarm(alarm)
                    AlarmScheduler.syncNextAlarm(this, storage)
                },
                onDeleteAlarm = { id ->
                    storage.deleteAlarm(id)
                    AlarmScheduler.syncNextAlarm(this, storage)
                },
                onStartTimer = { durationMillis ->
                    storage.recordBootCountIfUnset(this)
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
                },
                onPauseResumeTimer = {
                    val elapsed = SystemClock.elapsedRealtime()
                    val wall = System.currentTimeMillis()
                    when (val cur = storage.loadTimer()) {
                        is TimerState.Running -> {
                            val remaining = cur.remainingMillis(elapsed)
                            storage.saveTimer(
                                TimerState.Paused(
                                    durationMillis = cur.durationMillis,
                                    remainingMillis = remaining,
                                ),
                            )
                            AlarmScheduler.cancelTimerExpiration(this)
                            ClockForegroundService.sync(this, storage)
                        }
                        is TimerState.Paused -> {
                            if (cur.remainingMillis > 0L) {
                                storage.recordBootCountIfUnset(this)
                                val resumed = TimerState.Running(
                                    durationMillis = cur.durationMillis,
                                    endElapsedRealtime = elapsed + cur.remainingMillis,
                                    ringsAtWallMillis = wall + cur.remainingMillis,
                                )
                                storage.saveTimer(resumed)
                                AlarmScheduler.scheduleTimerExpiration(this, resumed.endElapsedRealtime)
                                ClockForegroundService.sync(this, storage)
                            }
                        }
                        TimerState.Idle -> Unit
                    }
                },
                onAddTimerMinute = {
                    val elapsed = SystemClock.elapsedRealtime()
                    val wall = System.currentTimeMillis()
                    val extra = 60_000L
                    when (val cur = storage.loadTimer()) {
                        is TimerState.Running -> {
                            val newRemaining = cur.remainingMillis(elapsed) + extra
                            val updated = TimerState.Running(
                                durationMillis = cur.durationMillis + extra,
                                endElapsedRealtime = elapsed + newRemaining,
                                ringsAtWallMillis = wall + newRemaining,
                            )
                            storage.saveTimer(updated)
                            AlarmScheduler.scheduleTimerExpiration(this, updated.endElapsedRealtime)
                            ClockForegroundService.sync(this, storage)
                        }
                        is TimerState.Paused -> {
                            storage.saveTimer(
                                TimerState.Paused(
                                    durationMillis = cur.durationMillis + extra,
                                    remainingMillis = cur.remainingMillis + extra,
                                ),
                            )
                        }
                        TimerState.Idle -> Unit
                    }
                },
                onCancelTimer = {
                    storage.saveTimer(TimerState.Idle)
                    AlarmScheduler.cancelTimerExpiration(this)
                    ClockForegroundService.sync(this, storage)
                },
                onToggleStopwatch = {
                    val elapsed = SystemClock.elapsedRealtime()
                    val wall = System.currentTimeMillis()
                    when (val cur = storage.loadStopwatch()) {
                        is StopwatchState.Running -> {
                            storage.saveStopwatch(
                                StopwatchState.Stopped(
                                    elapsedMillis = cur.elapsedMillis(elapsed),
                                    stoppedAtWallMillis = wall,
                                    laps = cur.laps,
                                ),
                            )
                        }
                        is StopwatchState.Stopped -> {
                            storage.recordBootCountIfUnset(this)
                            storage.saveStopwatch(
                                StopwatchState.Running(
                                    accumulatedMillis = cur.elapsedMillis,
                                    startedElapsedRealtime = elapsed,
                                    startedAtWallMillis = wall,
                                    laps = cur.laps,
                                ),
                            )
                        }
                        StopwatchState.Idle -> {
                            storage.recordBootCountIfUnset(this)
                            storage.saveStopwatch(
                                StopwatchState.Running(
                                    accumulatedMillis = 0L,
                                    startedElapsedRealtime = elapsed,
                                    startedAtWallMillis = wall,
                                    laps = emptyList(),
                                ),
                            )
                        }
                    }
                    ClockForegroundService.sync(this, storage)
                },
                onLapOrResetStopwatch = {
                    val elapsed = SystemClock.elapsedRealtime()
                    when (val cur = storage.loadStopwatch()) {
                        is StopwatchState.Running -> {
                            val lapTime = cur.elapsedMillis(elapsed)
                            storage.saveStopwatch(cur.copy(laps = listOf(lapTime) + cur.laps))
                        }
                        is StopwatchState.Stopped, StopwatchState.Idle -> {
                            storage.saveStopwatch(StopwatchState.Idle)
                            ClockForegroundService.sync(this, storage)
                        }
                    }
                },
                onToggleWorldCity = { cityName ->
                    val current = storage.loadWorldCities()
                    val updated = if (cityName in current) current - cityName else current + cityName
                    storage.saveWorldCities(updated)
                },
                onUpdateBedtime = { config ->
                    storage.saveBedtime(config)
                },
                onUpdateSettings = { updated ->
                    storage.saveSettings(updated)
                },
                onAlarmVolumeChange = { percent ->
                    val clamped = percent.coerceIn(0, 100)
                    alarmVolumePercent = clamped
                    writeAlarmVolumePercent(clamped)
                },
                onOpenSystemDateTimeSettings = {
                    try {
                        startActivity(Intent(Settings.ACTION_DATE_SETTINGS))
                    } catch (e: ActivityNotFoundException) {
                        Log.e(TAG, "Unable to open system date and time settings", e)
                    }
                },
                onCloseApp = { finish() },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        storage.refresh()
        val timer = storage.loadTimer()
        if (timer is TimerState.Running && timer.remainingMillis(SystemClock.elapsedRealtime()) == 0L) {
            storage.saveTimer(TimerState.Idle)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyRouteIntent(intent)
    }

    private fun applyRouteIntent(intent: Intent?) {
        when (intent?.getStringExtra(EXTRA_INITIAL_ROUTE)) {
            ROUTE_TIMER -> route = ClockRoute.Timer
            ROUTE_STOPWATCH -> route = ClockRoute.Stopwatch
            ROUTE_WORLD -> route = ClockRoute.World
            ROUTE_BEDTIME -> route = ClockRoute.Bedtime
            ROUTE_SETTINGS -> route = ClockRoute.Settings
            ROUTE_ALARMS -> route = ClockRoute.Alarms
        }
    }

    private fun readAlarmVolumePercent(): Int {
        val am = getSystemService(AudioManager::class.java) ?: return 75
        val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        if (max <= 0) return 0
        val cur = am.getStreamVolume(AudioManager.STREAM_ALARM)
        return ((cur * 100f) / max).roundToInt().coerceIn(0, 100)
    }

    private fun writeAlarmVolumePercent(percent: Int) {
        val am = getSystemService(AudioManager::class.java)
        if (am == null) {
            Log.e(TAG, "AudioManager unavailable; cannot set alarm volume")
            return
        }
        val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        if (max <= 0) return
        val level = ((percent / 100f) * max).roundToInt().coerceIn(0, max)
        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, level, 0)
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to update STREAM_ALARM volume", e)
        }
    }

    companion object {
        private const val TAG = "RamsClockActivity"
        const val EXTRA_INITIAL_ROUTE = "org.vibeos.clock.INITIAL_ROUTE"
        const val ROUTE_ALARMS = "alarms"
        const val ROUTE_WORLD = "world"
        const val ROUTE_TIMER = "timer"
        const val ROUTE_STOPWATCH = "stopwatch"
        const val ROUTE_BEDTIME = "bedtime"
        const val ROUTE_SETTINGS = "settings"
    }
}
