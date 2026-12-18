/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.screenshotalarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import org.vibeos.macan.screenshotalarm.core.PowerOffAlarmPolicy
import org.vibeos.macan.screenshotalarm.res.R
import java.util.Date

/**
 * Settings > System > "Power-off alarm".
 * Controls whether scheduled alarms arm the hardware PMIC RTC wake alarm (2 minutes early)
 * via `vendor.qti.hardware.alarm.IAlarm/default` and displays the next armed wake time.
 */
class PowerOffAlarmSettingsActivity : ComponentActivity() {

    private var uiState by mutableStateOf(PowerOffAlarmUiState())
    private var alarmReceiver: BroadcastReceiver? = null
    private var settingObserver: ContentObserver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Process.myUserHandle().isSystem()) {
            finish()
            return
        }
        refresh()
        setContent {
            VibeTheme {
                PowerOffAlarmSettingsScreen(
                    state = uiState,
                    onBack = { finish() },
                    onToggleEnabled = { enabled ->
                        Settings.System.putIntForUser(
                            contentResolver,
                            PowerOffAlarmPolicy.SETTING_POWER_OFF_ALARM_ENABLED,
                            if (enabled) 1 else 0,
                            UserHandle.USER_SYSTEM,
                        )
                        PowerOffAlarmController.get(this).syncAsync("settings_toggle", false)
                        refresh()
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refresh()
            }
        }
        alarmReceiver = receiver
        registerReceiver(
            receiver,
            IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED),
            Context.RECEIVER_EXPORTED,
        )
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refresh()
            }
        }
        settingObserver = observer
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(PowerOffAlarmPolicy.SETTING_POWER_OFF_ALARM_ENABLED),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        refresh()
    }

    override fun onStop() {
        super.onStop()
        alarmReceiver?.let {
            unregisterReceiver(it)
            alarmReceiver = null
        }
        settingObserver?.let {
            contentResolver.unregisterContentObserver(it)
            settingObserver = null
        }
    }

    private fun refresh() {
        val enabled = Settings.System.getIntForUser(
            contentResolver,
            PowerOffAlarmPolicy.SETTING_POWER_OFF_ALARM_ENABLED,
            PowerOffAlarmPolicy.DEFAULT_POWER_OFF_ALARM_ENABLED,
            UserHandle.USER_SYSTEM,
        ) != 0

        val status = if (!enabled) {
            getString(R.string.power_off_alarm_status_disabled)
        } else {
            val am = getSystemService(AlarmManager::class.java)
            val next = am?.nextAlarmClock
            if (next == null || next.triggerTime <= 0L) {
                getString(R.string.power_off_alarm_status_none)
            } else {
                val wakeWallMs = PowerOffAlarmPolicy.computeAdjustedWakeWallMs(
                    next.triggerTime,
                    System.currentTimeMillis(),
                    PowerOffAlarmPolicy.ALARM_CLOCK_LEAD_TIME_MS,
                )
                val wakeDate = Date(wakeWallMs)
                val formatted = DateFormat.getMediumDateFormat(this).format(wakeDate) +
                    " " + DateFormat.getTimeFormat(this).format(wakeDate)
                getString(R.string.power_off_alarm_status_armed, formatted)
            }
        }

        uiState = PowerOffAlarmUiState(enabled = enabled, statusText = status)
    }
}
