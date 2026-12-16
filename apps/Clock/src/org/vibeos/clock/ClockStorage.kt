/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek

/**
 * Device-Protected (Direct Boot safe) storage for RamsClock alarms, timer, and stopwatch.
 *
 * Always operates on [Context.createDeviceProtectedStorageContext] so alarms can be read,
 * rescheduled, snoozed, and dismissed before Credential-Encrypted (CE) storage is unlocked (BFU).
 * Prefer [getInstance] so in-process components share live [StateFlow] updates.
 */
class ClockStorage private constructor(
    context: Context,
    observePrefs: Boolean,
) {

    constructor(context: Context) : this(context, observePrefs = false)

    private val deContext: Context = context.createDeviceProtectedStorageContext()
    internal val prefs: SharedPreferences =
        deContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _alarms = MutableStateFlow(loadAlarms())
    val alarms: StateFlow<List<Alarm>> = _alarms.asStateFlow()

    private val _timer = MutableStateFlow(loadTimer())
    val timer: StateFlow<TimerState> = _timer.asStateFlow()

    private val _stopwatch = MutableStateFlow(loadStopwatch())
    val stopwatch: StateFlow<StopwatchState> = _stopwatch.asStateFlow()

    private val prefListener: SharedPreferences.OnSharedPreferenceChangeListener? =
        if (observePrefs) {
            SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }.also {
                prefs.registerOnSharedPreferenceChangeListener(it)
            }
        } else {
            null
        }

    fun refresh() {
        _alarms.value = loadAlarms()
        _timer.value = loadTimer()
        _stopwatch.value = loadStopwatch()
    }

    fun loadAlarms(): List<Alarm> {
        val raw = prefs.getString(KEY_ALARMS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<Alarm>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val daysArr = obj.optJSONArray("days")
                val days = LinkedHashSet<DayOfWeek>()
                if (daysArr != null) {
                    for (j in 0 until daysArr.length()) {
                        val dayVal = daysArr.optInt(j, -1)
                        if (dayVal in 1..7) {
                            days.add(DayOfWeek.of(dayVal))
                        }
                    }
                }
                val snoozed = if (obj.has("snoozedUntil") && !obj.isNull("snoozedUntil")) {
                    obj.getLong("snoozedUntil")
                } else {
                    null
                }
                val onceEpochDay = if (obj.has("onceEpochDay") && !obj.isNull("onceEpochDay")) {
                    obj.getLong("onceEpochDay")
                } else {
                    null
                }
                out.add(
                    Alarm(
                        id = obj.getLong("id"),
                        hour = obj.getInt("hour").coerceIn(0, 23),
                        minute = obj.getInt("minute").coerceIn(0, 59),
                        daysOfWeek = days,
                        label = obj.optString("label", ""),
                        sound = AlarmSound.fromName(obj.optString("sound", AlarmSound.BELL.name)),
                        snoozeMinutes = obj.optInt("snoozeMinutes", 10).coerceIn(1, 60),
                        enabled = obj.optBoolean("enabled", true),
                        snoozedUntilMillis = snoozed,
                        onceEpochDay = onceEpochDay,
                    ),
                )
            }
            AlarmSchedule.sortAlarms(out)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAlarms(alarms: List<Alarm>) {
        val sorted = AlarmSchedule.sortAlarms(alarms)
        val arr = JSONArray()
        for (alarm in sorted) {
            val obj = JSONObject().apply {
                put("id", alarm.id)
                put("hour", alarm.hour)
                put("minute", alarm.minute)
                put("days", JSONArray(alarm.daysOfWeek.map { it.value }))
                put("label", alarm.label)
                put("sound", alarm.sound.name)
                put("snoozeMinutes", alarm.snoozeMinutes)
                put("enabled", alarm.enabled)
                if (alarm.snoozedUntilMillis != null) {
                    put("snoozedUntil", alarm.snoozedUntilMillis)
                }
                if (alarm.onceEpochDay != null) {
                    put("onceEpochDay", alarm.onceEpochDay)
                }
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_ALARMS, arr.toString()).commit()
        _alarms.value = sorted
    }

    fun nextAlarmId(): Long {
        val next = prefs.getLong(KEY_NEXT_ID, 1L)
        prefs.edit().putLong(KEY_NEXT_ID, next + 1L).commit()
        return next
    }

    fun upsertAlarm(alarm: Alarm): Alarm {
        val current = loadAlarms().toMutableList()
        val finalAlarm = if (alarm.id <= 0L) alarm.copy(id = nextAlarmId()) else alarm
        val idx = current.indexOfFirst { it.id == finalAlarm.id }
        if (idx >= 0) {
            current[idx] = finalAlarm
        } else {
            current.add(finalAlarm)
        }
        saveAlarms(current)
        return finalAlarm
    }

    fun setAlarmEnabled(id: Long, enabled: Boolean): Alarm? {
        val current = loadAlarms().toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val updated = current[idx].copy(
            enabled = enabled,
            snoozedUntilMillis = if (enabled) current[idx].snoozedUntilMillis else null,
        )
        current[idx] = updated
        saveAlarms(current)
        return updated
    }

    fun deleteAlarm(id: Long) {
        val current = loadAlarms().filterNot { it.id == id }
        saveAlarms(current)
    }

    fun findAlarm(id: Long): Alarm? = loadAlarms().firstOrNull { it.id == id }

    fun loadTimer(): TimerState {
        val mode = prefs.getString(KEY_TIMER_MODE, null) ?: return TimerState.Idle
        if (mode != "running") return TimerState.Idle
        val duration = prefs.getLong(KEY_TIMER_DURATION, 0L)
        val endElapsed = prefs.getLong(KEY_TIMER_END_ELAPSED, 0L)
        val ringsAtWall = prefs.getLong(KEY_TIMER_RINGS_WALL, 0L)
        if (duration <= 0L || ringsAtWall <= 0L) return TimerState.Idle
        return TimerState.Running(
            durationMillis = duration,
            endElapsedRealtime = endElapsed,
            ringsAtWallMillis = ringsAtWall,
        )
    }

    fun saveTimer(state: TimerState) {
        val editor = prefs.edit()
        when (state) {
            TimerState.Idle -> {
                editor
                    .remove(KEY_TIMER_MODE)
                    .remove(KEY_TIMER_DURATION)
                    .remove(KEY_TIMER_END_ELAPSED)
                    .remove(KEY_TIMER_RINGS_WALL)
            }
            is TimerState.Running -> {
                editor
                    .putString(KEY_TIMER_MODE, "running")
                    .putLong(KEY_TIMER_DURATION, state.durationMillis)
                    .putLong(KEY_TIMER_END_ELAPSED, state.endElapsedRealtime)
                    .putLong(KEY_TIMER_RINGS_WALL, state.ringsAtWallMillis)
            }
        }
        editor.commit()
        _timer.value = state
    }

    fun loadStopwatch(): StopwatchState {
        val mode = prefs.getString(KEY_SW_MODE, null) ?: return StopwatchState.Idle
        return when (mode) {
            "running" -> StopwatchState.Running(
                accumulatedMillis = prefs.getLong(KEY_SW_ACCUM, 0L),
                startedElapsedRealtime = prefs.getLong(KEY_SW_START_ELAPSED, 0L),
                startedAtWallMillis = prefs.getLong(KEY_SW_WALL, 0L),
            )
            "stopped" -> StopwatchState.Stopped(
                elapsedMillis = prefs.getLong(KEY_SW_ACCUM, 0L),
                stoppedAtWallMillis = prefs.getLong(KEY_SW_WALL, 0L),
            )
            else -> StopwatchState.Idle
        }
    }

    fun saveStopwatch(state: StopwatchState) {
        val editor = prefs.edit()
        when (state) {
            StopwatchState.Idle -> {
                editor
                    .remove(KEY_SW_MODE)
                    .remove(KEY_SW_ACCUM)
                    .remove(KEY_SW_START_ELAPSED)
                    .remove(KEY_SW_WALL)
            }
            is StopwatchState.Running -> {
                editor
                    .putString(KEY_SW_MODE, "running")
                    .putLong(KEY_SW_ACCUM, state.accumulatedMillis)
                    .putLong(KEY_SW_START_ELAPSED, state.startedElapsedRealtime)
                    .putLong(KEY_SW_WALL, state.startedAtWallMillis)
            }
            is StopwatchState.Stopped -> {
                editor
                    .putString(KEY_SW_MODE, "stopped")
                    .putLong(KEY_SW_ACCUM, state.elapsedMillis)
                    .remove(KEY_SW_START_ELAPSED)
                    .putLong(KEY_SW_WALL, state.stoppedAtWallMillis)
            }
        }
        editor.commit()
        _stopwatch.value = state
    }

    fun loadBootCount(): Int = prefs.getInt(KEY_BOOT_COUNT, -1)

    fun saveBootCount(bootCount: Int) {
        prefs.edit().putInt(KEY_BOOT_COUNT, bootCount).commit()
    }

    fun recordBootCountIfUnset(context: Context) {
        if (loadBootCount() >= 0) return
        val current = readSystemBootCount(context)
        if (current >= 0) {
            saveBootCount(current)
        }
    }

    companion object {
        const val PREFS_NAME = "rams_clock_de"
        private const val KEY_ALARMS = "alarms_json"
        private const val KEY_NEXT_ID = "next_alarm_id"
        private const val KEY_TIMER_MODE = "timer_mode"
        private const val KEY_TIMER_DURATION = "timer_duration"
        private const val KEY_TIMER_END_ELAPSED = "timer_end_elapsed"
        private const val KEY_TIMER_RINGS_WALL = "timer_rings_wall"
        private const val KEY_SW_MODE = "sw_mode"
        private const val KEY_SW_ACCUM = "sw_accum"
        private const val KEY_SW_START_ELAPSED = "sw_start_elapsed"
        private const val KEY_SW_WALL = "sw_wall"
        private const val KEY_BOOT_COUNT = "boot_count"

        @Volatile
        private var instance: ClockStorage? = null

        fun getInstance(context: Context): ClockStorage {
            val deContext = context.createDeviceProtectedStorageContext()
            val targetPrefs = deContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = instance
            if (existing != null && existing.prefs === targetPrefs) {
                return existing
            }
            return synchronized(this) {
                val current = instance
                if (current != null && current.prefs === targetPrefs) {
                    current
                } else {
                    ClockStorage(deContext, observePrefs = true).also { instance = it }
                }
            }
        }

        fun readSystemBootCount(context: Context): Int =
            runCatching {
                Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
            }.getOrDefault(-1)
    }
}
