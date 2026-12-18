/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.screenshotalarm

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import org.vibeos.macan.screenshotalarm.core.ScreenshotSettingsDefaults

/**
 * Settings > System > Gestures > "Screenshot & screen recording"
 * (and stock `oplus.intent.action.SCREENSHOT_SETTINGS`).
 *
 * Exposes stock OnePlus 15R (CPH2771) screenshot gestures, sound, hide system bars,
 * screenshot detection notice, preview floating window, and screen recorder privacy
 * protection switch using stock's exact Settings keys, tables, and defaults.
 */
class ScreenshotSettingsActivity : ComponentActivity() {

    private var uiState by mutableStateOf(ScreenshotSettingsUiState())
    private var observer: ContentObserver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refresh()
        setContent {
            VibeTheme {
                ScreenshotSettingsScreen(
                    state = uiState,
                    onBack = { finish() },
                    onToggleThreeFingerSwipeDown = { enabled ->
                        putSystemBool(ScreenshotSettingsDefaults.SYS_THREE_FINGER_SWIPE_DOWN, enabled)
                        uiState = uiState.copy(threeFingerSwipeDown = enabled)
                    },
                    onTogglePhysicalKeysScreenshot = { enabled ->
                        putSystemBool(ScreenshotSettingsDefaults.SYS_PHYSICAL_KEYS_SCREENSHOT, enabled)
                        uiState = uiState.copy(physicalKeysScreenshot = enabled)
                    },
                    onToggleHideSystemBar = { enabled ->
                        putSystemBool(ScreenshotSettingsDefaults.SYS_HIDE_SYSTEM_BAR, enabled)
                        uiState = uiState.copy(hideSystemBar = enabled)
                    },
                    onToggleScreenshotSound = { enabled ->
                        Settings.Secure.putIntForUser(
                            contentResolver,
                            ScreenshotSettingsDefaults.SECURE_DISABLE_SCREEN_CAPTURE_SOUND,
                            ScreenshotSettingsDefaults.toDisableSoundSetting(enabled),
                            UserHandle.USER_CURRENT,
                        )
                        uiState = uiState.copy(screenshotSound = enabled)
                    },
                    onToggleNotifyAppListeners = { enabled ->
                        Settings.Secure.putIntForUser(
                            contentResolver,
                            ScreenshotSettingsDefaults.SECURE_NOTIFY_APP_LISTENERS,
                            if (enabled) 1 else 0,
                            UserHandle.USER_CURRENT,
                        )
                        uiState = uiState.copy(notifyAppListeners = enabled)
                    },
                    onToggleShowPreviewWindow = { enabled ->
                        putSystemBool(ScreenshotSettingsDefaults.SYS_SHOW_PREVIEW_WINDOW, enabled)
                        uiState = uiState.copy(showPreviewWindow = enabled)
                    },
                    onToggleRecordPrivacyProtection = { enabled ->
                        putSystemBool(ScreenshotSettingsDefaults.SYS_RECORD_PRIVACY_PROTECTION, enabled)
                        uiState = uiState.copy(recordPrivacyProtection = enabled)
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val cr: ContentResolver = contentResolver
        val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refresh()
            }
        }
        observer = contentObserver
        cr.registerContentObserver(
            Settings.System.getUriFor(ScreenshotSettingsDefaults.SYS_THREE_FINGER_SWIPE_DOWN),
            false,
            contentObserver,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.System.getUriFor(ScreenshotSettingsDefaults.SYS_PHYSICAL_KEYS_SCREENSHOT),
            false,
            contentObserver,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.System.getUriFor(ScreenshotSettingsDefaults.SYS_HIDE_SYSTEM_BAR),
            false,
            contentObserver,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.System.getUriFor(ScreenshotSettingsDefaults.SYS_SHOW_PREVIEW_WINDOW),
            false,
            contentObserver,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.System.getUriFor(ScreenshotSettingsDefaults.SYS_RECORD_PRIVACY_PROTECTION),
            false,
            contentObserver,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.Secure.getUriFor(ScreenshotSettingsDefaults.SECURE_DISABLE_SCREEN_CAPTURE_SOUND),
            false,
            contentObserver,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.Secure.getUriFor(ScreenshotSettingsDefaults.SECURE_NOTIFY_APP_LISTENERS),
            false,
            contentObserver,
            UserHandle.USER_ALL,
        )
        refresh()
    }

    override fun onStop() {
        super.onStop()
        observer?.let {
            contentResolver.unregisterContentObserver(it)
            observer = null
        }
    }

    private fun putSystemBool(key: String, enabled: Boolean) {
        Settings.System.putIntForUser(
            contentResolver,
            key,
            if (enabled) 1 else 0,
            UserHandle.USER_CURRENT,
        )
    }

    private fun refresh() {
        val cr = contentResolver
        val disableSound = Settings.Secure.getIntForUser(
            cr,
            ScreenshotSettingsDefaults.SECURE_DISABLE_SCREEN_CAPTURE_SOUND,
            ScreenshotSettingsDefaults.DEFAULT_DISABLE_SCREEN_CAPTURE_SOUND,
            UserHandle.USER_CURRENT,
        )
        uiState = ScreenshotSettingsUiState(
            threeFingerSwipeDown = Settings.System.getIntForUser(
                cr,
                ScreenshotSettingsDefaults.SYS_THREE_FINGER_SWIPE_DOWN,
                ScreenshotSettingsDefaults.DEFAULT_THREE_FINGER_SWIPE_DOWN,
                UserHandle.USER_CURRENT,
            ) != 0,
            physicalKeysScreenshot = Settings.System.getIntForUser(
                cr,
                ScreenshotSettingsDefaults.SYS_PHYSICAL_KEYS_SCREENSHOT,
                ScreenshotSettingsDefaults.DEFAULT_PHYSICAL_KEYS_SCREENSHOT,
                UserHandle.USER_CURRENT,
            ) != 0,
            hideSystemBar = Settings.System.getIntForUser(
                cr,
                ScreenshotSettingsDefaults.SYS_HIDE_SYSTEM_BAR,
                ScreenshotSettingsDefaults.DEFAULT_HIDE_SYSTEM_BAR,
                UserHandle.USER_CURRENT,
            ) != 0,
            screenshotSound = ScreenshotSettingsDefaults.isScreenshotSoundEnabled(disableSound),
            notifyAppListeners = Settings.Secure.getIntForUser(
                cr,
                ScreenshotSettingsDefaults.SECURE_NOTIFY_APP_LISTENERS,
                ScreenshotSettingsDefaults.DEFAULT_NOTIFY_APP_LISTENERS,
                UserHandle.USER_CURRENT,
            ) != 0,
            showPreviewWindow = Settings.System.getIntForUser(
                cr,
                ScreenshotSettingsDefaults.SYS_SHOW_PREVIEW_WINDOW,
                ScreenshotSettingsDefaults.DEFAULT_SHOW_PREVIEW_WINDOW,
                UserHandle.USER_CURRENT,
            ) != 0,
            recordPrivacyProtection = Settings.System.getIntForUser(
                cr,
                ScreenshotSettingsDefaults.SYS_RECORD_PRIVACY_PROTECTION,
                ScreenshotSettingsDefaults.DEFAULT_RECORD_PRIVACY_PROTECTION,
                UserHandle.USER_CURRENT,
            ) != 0,
        )
    }
}
