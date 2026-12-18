/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.haptics

import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import java.util.concurrent.Executors

/**
 * Stock OxygenOS "Vibration intensity" page injected into Settings > Sound & vibration,
 * rendered in the VibeOS v5 design system (`RamsDesignSystem`, zero Material).
 *
 * Exposes stock Settings keys, ranges, defaults, and live linear-motor previews:
 * - `haptic_feedback_enabled` (System, 0/1)
 * - `touch_stepless_vibration_intensity` (System, 1200..2400, step 100, default 2000)
 * - `touch_style_vibration_intensity` (System, 0=Crisp / 1=Gentle, default 0) — shown only
 *   when `oplus.hardware.vibrator_style_switch` is declared, matching stock
 *   `HapticsStyleController` (hidden on macan)
 * - `ring_stepless_vibration_intensity` (System, 700..2400, step 100, default 2400)
 * - `ringtone_vibrate_type` (Secure, 64/4/5/6/7/8/67, default 64)
 * - `notification_stepless_vibration_intensity` (System, 700..2400, step 100, default 1800)
 */
class HapticsSettingsActivity : ComponentActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val client = LinearmotorClient()

    private var supportsTouchStyle: Boolean = false
    private var resumed: Boolean = false
    private var uiState: HapticsUiState by mutableStateOf(HapticsUiState())

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            if (resumed) {
                refresh()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportsTouchStyle = packageManager.hasSystemFeature(
            HapticsPolicy.FEATURE_VIBRATOR_STYLE_SWITCH,
        )
        refresh()

        setContent {
            BackHandler(enabled = uiState.activeSheet != null) {
                uiState = uiState.copy(activeSheet = null)
            }
            VibeTheme {
                HapticsSettingsScreen(
                    state = uiState,
                    onBack = { finish() },
                    onToggleSystemHaptics = ::onToggleSystemHaptics,
                    onTouchStrengthChange = ::onTouchStrengthChange,
                    onOpenTouchStyleSheet = {
                        if (supportsTouchStyle && uiState.hapticFeedbackEnabled) {
                            uiState = uiState.copy(activeSheet = HapticsSheet.TouchStyle)
                        }
                    },
                    onSelectTouchStyle = ::onSelectTouchStyle,
                    onRingStrengthChange = ::onRingStrengthChange,
                    onOpenRingPatternSheet = {
                        uiState = uiState.copy(activeSheet = HapticsSheet.RingtonePattern)
                    },
                    onSelectRingPattern = ::onSelectRingPattern,
                    onNotificationStrengthChange = ::onNotificationStrengthChange,
                    onDismissSheet = { uiState = uiState.copy(activeSheet = null) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        contentResolver.registerContentObserver(
            Keys.systemUri(HapticsPolicy.SETTING_HAPTIC_FEEDBACK_ENABLED),
            false,
            observer,
            Keys.USER,
        )
        contentResolver.registerContentObserver(
            Keys.systemUri(HapticsPolicy.SETTING_TOUCH_STRENGTH),
            false,
            observer,
            Keys.USER,
        )
        if (supportsTouchStyle) {
            contentResolver.registerContentObserver(
                Keys.systemUri(HapticsPolicy.SETTING_TOUCH_STYLE),
                false,
                observer,
                Keys.USER,
            )
        }
        contentResolver.registerContentObserver(
            Keys.systemUri(HapticsPolicy.SETTING_RING_STRENGTH),
            false,
            observer,
            Keys.USER,
        )
        contentResolver.registerContentObserver(
            Keys.systemUri(HapticsPolicy.SETTING_NOTIFICATION_STRENGTH),
            false,
            observer,
            Keys.USER,
        )
        contentResolver.registerContentObserver(
            Keys.secureUri(HapticsPolicy.SETTING_RINGTONE_VIBRATE_TYPE),
            false,
            observer,
            Keys.USER,
        )
        refresh()
    }

    override fun onPause() {
        resumed = false
        contentResolver.unregisterContentObserver(observer)
        IO.execute(client::cancelPreview)
        super.onPause()
    }

    private fun refresh() {
        val hapticEnabled = Keys.getSystemInt(
            this,
            HapticsPolicy.SETTING_HAPTIC_FEEDBACK_ENABLED,
            1,
        ) != 0
        val touch = HapticsPolicy.clampTouchStrength(
            Keys.getSystemInt(
                this,
                HapticsPolicy.SETTING_TOUCH_STRENGTH,
                HapticsPolicy.DEFAULT_TOUCH,
            ),
        )
        val style = if (supportsTouchStyle) {
            HapticsPolicy.normalizeTouchStyle(
                Keys.getSystemInt(
                    this,
                    HapticsPolicy.SETTING_TOUCH_STYLE,
                    HapticsPolicy.TOUCH_STYLE_CRISP,
                ),
            )
        } else {
            HapticsPolicy.TOUCH_STYLE_CRISP
        }
        val ring = HapticsPolicy.clampRingStrength(
            Keys.getSystemInt(
                this,
                HapticsPolicy.SETTING_RING_STRENGTH,
                HapticsPolicy.DEFAULT_RING,
            ),
        )
        val rawPattern = Keys.getSecureInt(
            this,
            HapticsPolicy.SETTING_RINGTONE_VIBRATE_TYPE,
            HapticsPolicy.RINGTONE_SYNC,
        )
        val pattern = if (HapticsPolicy.isValidRingtonePattern(rawPattern)) {
            rawPattern
        } else {
            HapticsPolicy.RINGTONE_SYNC
        }
        val notif = HapticsPolicy.clampNotificationStrength(
            Keys.getSystemInt(
                this,
                HapticsPolicy.SETTING_NOTIFICATION_STRENGTH,
                HapticsPolicy.DEFAULT_NOTIFICATION,
            ),
        )
        val nextSheet = if (!hapticEnabled && uiState.activeSheet == HapticsSheet.TouchStyle) {
            null
        } else {
            uiState.activeSheet
        }

        uiState = HapticsUiState(
            hapticFeedbackEnabled = hapticEnabled,
            touchStrength = touch,
            supportsTouchStyle = supportsTouchStyle,
            touchStyle = style,
            ringStrength = ring,
            ringtonePattern = pattern,
            notificationStrength = notif,
            activeSheet = nextSheet,
        )
    }

    private fun onToggleSystemHaptics(enabled: Boolean) {
        Keys.putSystemInt(
            this,
            HapticsPolicy.SETTING_HAPTIC_FEEDBACK_ENABLED,
            if (enabled) 1 else 0,
        )
        uiState = uiState.copy(
            hapticFeedbackEnabled = enabled,
            activeSheet = if (!enabled && uiState.activeSheet == HapticsSheet.TouchStyle) {
                null
            } else {
                uiState.activeSheet
            },
        )
        if (enabled) {
            val strength = HapticsPolicy.clampTouchStrength(
                Keys.getSystemInt(
                    this,
                    HapticsPolicy.SETTING_TOUCH_STRENGTH,
                    HapticsPolicy.DEFAULT_TOUCH,
                ),
            )
            IO.execute {
                client.vibrateEffect(
                    HapticsPolicy.PREVIEW_EFFECT_TOUCH,
                    strength,
                    VibrationAttributes.USAGE_TOUCH,
                    false,
                )
            }
        }
    }

    private fun onTouchStrengthChange(value: Int) {
        if (!uiState.hapticFeedbackEnabled) return
        val strength = HapticsPolicy.clampTouchStrength(value)
        Keys.putSystemInt(this, HapticsPolicy.SETTING_TOUCH_STRENGTH, strength)
        uiState = uiState.copy(touchStrength = strength)
        IO.execute {
            client.vibrateEffect(
                HapticsPolicy.PREVIEW_EFFECT_TOUCH,
                strength,
                VibrationAttributes.USAGE_TOUCH,
                false,
            )
        }
    }

    private fun onSelectTouchStyle(value: Int) {
        val style = HapticsPolicy.normalizeTouchStyle(value)
        Keys.putSystemInt(this, HapticsPolicy.SETTING_TOUCH_STYLE, style)
        uiState = uiState.copy(touchStyle = style, activeSheet = null)
        val strength = HapticsPolicy.clampTouchStrength(
            Keys.getSystemInt(
                this,
                HapticsPolicy.SETTING_TOUCH_STRENGTH,
                HapticsPolicy.DEFAULT_TOUCH,
            ),
        )
        IO.execute {
            client.setTouchStyle(style)
            client.vibrateEffect(
                HapticsPolicy.PREVIEW_EFFECT_TOUCH,
                strength,
                VibrationAttributes.USAGE_TOUCH,
                false,
            )
        }
    }

    private fun onRingStrengthChange(value: Int) {
        val strength = HapticsPolicy.clampRingStrength(value)
        Keys.putSystemInt(this, HapticsPolicy.SETTING_RING_STRENGTH, strength)
        uiState = uiState.copy(ringStrength = strength)
        val pattern = Keys.getSecureInt(
            this,
            HapticsPolicy.SETTING_RINGTONE_VIBRATE_TYPE,
            HapticsPolicy.RINGTONE_SYNC,
        )
        val previewEffect = HapticsPolicy.previewEffectForRingtonePattern(pattern, -1)
        if (previewEffect >= 0) {
            IO.execute {
                // Match stock StepLessVibrationPanelFragment: if ringtone preview is
                // already vibrating, adjust live motor vmax without restarting the waveform.
                if (client.getVibratorStatus() == 1) {
                    client.setVibratorStrength(strength)
                } else {
                    client.vibrateEffect(
                        previewEffect,
                        strength,
                        VibrationAttributes.USAGE_RINGTONE,
                        false,
                    )
                }
            }
        }
    }

    private fun onSelectRingPattern(value: Int) {
        val selected = if (HapticsPolicy.isValidRingtonePattern(value)) {
            value
        } else {
            HapticsPolicy.RINGTONE_SYNC
        }
        Keys.putSecureInt(this, HapticsPolicy.SETTING_RINGTONE_VIBRATE_TYPE, selected)
        uiState = uiState.copy(ringtonePattern = selected, activeSheet = null)
        val strength = HapticsPolicy.clampRingStrength(
            Keys.getSystemInt(
                this,
                HapticsPolicy.SETTING_RING_STRENGTH,
                HapticsPolicy.DEFAULT_RING,
            ),
        )
        val previewEffect = HapticsPolicy.previewEffectForRingtonePattern(selected, -1)
        IO.execute {
            if (previewEffect < 0) {
                client.cancelPreview()
            } else {
                client.vibrateEffect(
                    previewEffect,
                    strength,
                    VibrationAttributes.USAGE_RINGTONE,
                    false,
                )
            }
        }
    }

    private fun onNotificationStrengthChange(value: Int) {
        val strength = HapticsPolicy.clampNotificationStrength(value)
        Keys.putSystemInt(this, HapticsPolicy.SETTING_NOTIFICATION_STRENGTH, strength)
        uiState = uiState.copy(notificationStrength = strength)
        // Stock StepLessVibrationPanelFragment previews notification strength with effect 1.
        IO.execute {
            client.vibrateEffect(
                HapticsPolicy.PREVIEW_EFFECT_NOTIFICATION,
                strength,
                VibrationAttributes.USAGE_NOTIFICATION,
                false,
            )
        }
    }

    companion object {
        private val IO = Executors.newSingleThreadExecutor()
    }
}
