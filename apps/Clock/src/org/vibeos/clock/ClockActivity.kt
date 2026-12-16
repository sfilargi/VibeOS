/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * Main RamsOS Clock activity (`org.vibeos.clock/.ClockActivity`).
 * Direct Boot aware: operates strictly on Device-Protected storage via [ClockStorage].
 */
class ClockActivity : ComponentActivity() {

    lateinit var storage: ClockStorage
        private set

    private var route by mutableStateOf<ClockRoute>(ClockRoute.Alarms)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        storage = ClockStorage.getInstance(this)
        applyRouteIntent(intent)

        setContent {
            val alarms by storage.alarms.collectAsState()
            val timerState by storage.timer.collectAsState()
            val stopwatchState by storage.stopwatch.collectAsState()

            var nowWall by androidx.compose.runtime.remember {
                mutableLongStateOf(System.currentTimeMillis())
            }
            var nowElapsed by androidx.compose.runtime.remember {
                mutableLongStateOf(SystemClock.elapsedRealtime())
            }

            val tickFast = timerState is TimerState.Running || stopwatchState is StopwatchState.Running
            LaunchedEffect(tickFast) {
                while (true) {
                    nowWall = System.currentTimeMillis()
                    nowElapsed = SystemClock.elapsedRealtime()
                    delay(if (tickFast) 250L else 15_000L)
                }
            }

            ClockApp(
                alarms = alarms,
                timerState = timerState,
                stopwatchState = stopwatchState,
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
                onStopTimer = {
                    storage.saveTimer(TimerState.Idle)
                    AlarmScheduler.cancelTimerExpiration(this)
                    ClockForegroundService.sync(this, storage)
                },
                onStartStopwatch = {
                    storage.recordBootCountIfUnset(this)
                    val elapsed = SystemClock.elapsedRealtime()
                    val wall = System.currentTimeMillis()
                    val acc = when (val cur = storage.loadStopwatch()) {
                        is StopwatchState.Stopped -> cur.elapsedMillis
                        is StopwatchState.Running -> cur.elapsedMillis(elapsed)
                        StopwatchState.Idle -> 0L
                    }
                    storage.saveStopwatch(
                        StopwatchState.Running(
                            accumulatedMillis = acc,
                            startedElapsedRealtime = elapsed,
                            startedAtWallMillis = wall,
                        ),
                    )
                    ClockForegroundService.sync(this, storage)
                },
                onStopStopwatch = {
                    val elapsed = SystemClock.elapsedRealtime()
                    val wall = System.currentTimeMillis()
                    val cur = storage.loadStopwatch()
                    val total = if (cur is StopwatchState.Running) cur.elapsedMillis(elapsed) else 0L
                    storage.saveStopwatch(
                        StopwatchState.Stopped(
                            elapsedMillis = total,
                            stoppedAtWallMillis = wall,
                        ),
                    )
                    ClockForegroundService.sync(this, storage)
                },
                onResetStopwatch = {
                    storage.saveStopwatch(StopwatchState.Idle)
                    ClockForegroundService.sync(this, storage)
                },
                onCloseApp = { finish() },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        storage.refresh()
        // If a timer expired while the UI was closed, clear stale running state cleanly.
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
            ROUTE_ALARMS -> route = ClockRoute.Alarms
        }
    }

    companion object {
        const val EXTRA_INITIAL_ROUTE = "org.vibeos.clock.INITIAL_ROUTE"
        const val ROUTE_ALARMS = "alarms"
        const val ROUTE_TIMER = "timer"
        const val ROUTE_STOPWATCH = "stopwatch"
    }
}
