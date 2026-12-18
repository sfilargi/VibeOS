/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import android.content.Context
import android.content.SharedPreferences

/**
 * Persists user-configured Calendar preferences (`CalSettings`) in private SharedPreferences.
 */
class CalendarPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): CalendarSettings {
        val rawQuick = prefs.getString(KEY_QUICK_RESPONSES, null)
        val quick = if (rawQuick.isNullOrBlank()) {
            CalendarSettings.DefaultQuickResponses
        } else {
            rawQuick.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
                .ifEmpty { CalendarSettings.DefaultQuickResponses }
        }
        val alertMinutes = if (prefs.contains(KEY_DEFAULT_ALERT_MIN)) {
            val v = prefs.getInt(KEY_DEFAULT_ALERT_MIN, 30)
            if (v < 0) null else v
        } else {
            30
        }
        return CalendarSettings(
            startOfWeek = WeekStart.fromName(prefs.getString(KEY_START_OF_WEEK, WeekStart.Sunday.name)),
            useDeviceTimeZone = prefs.getBoolean(KEY_USE_DEVICE_TZ, true),
            customTimeZoneId = prefs.getString(KEY_CUSTOM_TZ, "").orEmpty(),
            defaultDurationMinutes = prefs.getInt(KEY_DEFAULT_DURATION, 60).coerceIn(15, 240),
            showDeclinedEvents = prefs.getBoolean(KEY_SHOW_DECLINED, false),
            showWeekNumber = prefs.getBoolean(KEY_SHOW_WEEK_NUMBER, false),
            dimPastEvents = prefs.getBoolean(KEY_DIM_PAST, true),
            defaultAlert = AlertOption.fromMinutes(alertMinutes),
            quickResponses = quick,
        )
    }

    fun save(settings: CalendarSettings) {
        prefs.edit()
            .putString(KEY_START_OF_WEEK, settings.startOfWeek.name)
            .putBoolean(KEY_USE_DEVICE_TZ, settings.useDeviceTimeZone)
            .putString(KEY_CUSTOM_TZ, settings.customTimeZoneId)
            .putInt(KEY_DEFAULT_DURATION, settings.defaultDurationMinutes)
            .putBoolean(KEY_SHOW_DECLINED, settings.showDeclinedEvents)
            .putBoolean(KEY_SHOW_WEEK_NUMBER, settings.showWeekNumber)
            .putBoolean(KEY_DIM_PAST, settings.dimPastEvents)
            .putInt(KEY_DEFAULT_ALERT_MIN, settings.defaultAlert.minutes ?: -1)
            .putString(KEY_QUICK_RESPONSES, settings.quickResponses.joinToString("\n"))
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "vibeos_calendar_prefs"
        private const val KEY_START_OF_WEEK = "start_of_week"
        private const val KEY_USE_DEVICE_TZ = "use_device_tz"
        private const val KEY_CUSTOM_TZ = "custom_tz"
        private const val KEY_DEFAULT_DURATION = "default_duration_min"
        private const val KEY_SHOW_DECLINED = "show_declined"
        private const val KEY_SHOW_WEEK_NUMBER = "show_week_number"
        private const val KEY_DIM_PAST = "dim_past"
        private const val KEY_DEFAULT_ALERT_MIN = "default_alert_min"
        private const val KEY_QUICK_RESPONSES = "quick_responses"
    }
}
