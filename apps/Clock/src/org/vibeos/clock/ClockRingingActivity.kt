/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.delay
import java.time.ZoneId

/**
 * Full-screen ringing activity (`showWhenLocked="true"`, `turnScreenOn="true"`, `directBootAware="true"`)
 * launched by [AlarmRingingService] over the lock screen, during Direct Boot, and over active
 * unlocked apps. Renders the VibeOS v5 `ClockRinging` screen.
 */
class ClockRingingActivity : ComponentActivity() {

    private var alert by mutableStateOf(
        RingingAlert(isTimer = false, alarmId = -1L, label = "", snoozeMinutes = 10),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val liveAlert = AlarmRingingService.activeAlert.value
        if (liveAlert == null) {
            finish()
            return
        }

        // Prevent predictive-back / Back button from abandoning a ringing alarm.
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // Intentionally ignored: user must swipe Snooze or Stop.
                }
            },
        )

        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        alert = liveAlert

        setContent {
            LaunchedEffect(Unit) {
                AlarmRingingService.activeAlert.collect { active ->
                    if (active == null) {
                        finish()
                    } else {
                        alert = active
                    }
                }
            }

            var nowMillis by remember {
                mutableLongStateOf(
                    alert.firedAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis(),
                )
            }
            LaunchedEffect(Unit) {
                while (true) {
                    nowMillis = System.currentTimeMillis()
                    delay(1_000L)
                }
            }

            val zone = ZoneId.systemDefault()
            val (timeStr, periodStr) = AlarmSchedule.formatTime12h(nowMillis, zone)
            val dateText = AlarmSchedule.formatUsFullDate(nowMillis, zone)
            val trimmedLabel = alert.label.trim()
            val heading = when {
                alert.isTimer && trimmedLabel.isNotEmpty() -> "Timer · $trimmedLabel"
                alert.isTimer -> "Timer"
                trimmedLabel.isNotEmpty() -> "Alarm · $trimmedLabel"
                else -> "Alarm"
            }

            VibeTheme {
                ClockRingingV5Screen(
                    heading = heading,
                    time = timeStr,
                    period = periodStr,
                    dateText = dateText,
                    canSnooze = !alert.isTimer,
                    onSnooze = { triggerSnooze() },
                    onStop = { triggerStop() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val liveAlert = AlarmRingingService.activeAlert.value
        if (liveAlert == null) {
            finish()
        } else {
            alert = liveAlert
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val action = ClockStorage.getInstance(this).loadSettings().volumeButtonAction
            when (action) {
                VolumeButtonAction.SNOOZE -> {
                    if (!alert.isTimer) triggerSnooze() else triggerStop()
                    return true
                }
                VolumeButtonAction.DISMISS -> {
                    triggerStop()
                    return true
                }
                VolumeButtonAction.CONTROL_VOLUME -> Unit
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onDestroy()
    }

    private fun triggerSnooze() {
        sendServiceAction(AlarmRingingService.ACTION_SNOOZE)
        if (!AlarmRingingService.hasPendingAlerts()) {
            finish()
        }
    }

    private fun triggerStop() {
        sendServiceAction(AlarmRingingService.ACTION_STOP)
        if (!AlarmRingingService.hasPendingAlerts()) {
            finish()
        }
    }

    private fun sendServiceAction(action: String) {
        val svc = Intent(this, AlarmRingingService::class.java).apply {
            this.action = action
            putExtra(EXTRA_ALARM_ID, alert.alarmId)
            putExtra(EXTRA_SNOOZE_MINUTES, alert.snoozeMinutes)
        }
        startService(svc)
    }

    companion object {
        const val EXTRA_IS_TIMER = "is_timer"
        const val EXTRA_ALARM_ID = "alarm_id"
        const val EXTRA_LABEL = "label"
        const val EXTRA_SNOOZE_MINUTES = "snooze_minutes"
        const val EXTRA_SOUND = "sound"
        const val EXTRA_FIRED_AT = "fired_at"
        const val EXTRA_VIBRATE = "vibrate"

        fun createIntent(context: android.content.Context, alert: RingingAlert): Intent =
            Intent(context, ClockRingingActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_IS_TIMER, alert.isTimer)
                putExtra(EXTRA_ALARM_ID, alert.alarmId)
                putExtra(EXTRA_LABEL, alert.label)
                putExtra(EXTRA_SNOOZE_MINUTES, alert.snoozeMinutes)
                putExtra(EXTRA_SOUND, alert.sound.name)
                putExtra(EXTRA_FIRED_AT, alert.firedAtMillis)
                putExtra(EXTRA_VIBRATE, alert.vibrate)
            }
    }
}
