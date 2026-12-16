/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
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
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import org.vibeos.rams.design.RamsScreen

/**
 * Full-screen ringing activity (`showWhenLocked="true"`, `turnScreenOn="true"`, `directBootAware="true"`)
 * launched by [AlarmRingingService] over the lock screen, during Direct Boot, and over active
 * unlocked apps.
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
                    // Intentionally ignored: user must tap Snooze or Stop.
                }
            },
        )

        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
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

            var nowMillis by androidx.compose.runtime.remember {
                mutableLongStateOf(
                    alert.firedAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis(),
                )
            }
            LaunchedEffect(Unit) {
                while (true) {
                    nowMillis = System.currentTimeMillis()
                    delay(10_000L)
                }
            }

            RamsScreen(status = null) {
                ClockRingingContent(
                    alert = alert,
                    nowMillis = nowMillis,
                    onSnooze = if (!alert.isTimer) {
                        {
                            sendServiceAction(AlarmRingingService.ACTION_SNOOZE)
                            if (!AlarmRingingService.hasPendingAlerts()) {
                                finish()
                            }
                        }
                    } else {
                        null
                    },
                    onStop = {
                        sendServiceAction(AlarmRingingService.ACTION_STOP)
                        if (!AlarmRingingService.hasPendingAlerts()) {
                            finish()
                        }
                    },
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

    override fun onDestroy() {
        window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onDestroy()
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
            }
    }
}
