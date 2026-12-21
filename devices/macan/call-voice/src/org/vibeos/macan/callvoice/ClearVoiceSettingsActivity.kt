/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.callvoice

import android.database.ContentObserver
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme

/**
 * Settings > Sound & vibration > "Clear Voice" and Settings > Privacy > "Clear Voice"
 * (matching stock PhoneManager `VoiceCallNCDetailActivity`), rendered on VibeOS v5 Compose
 * (`VibeDesignSystem`, zero Material / zero SettingsLib).
 *
 * Writes stock `Settings.System.op_voice_call_nc_enabled` (0/1, default 0) and records
 * `Settings.System.has_show_voice_call_nc_detail = 1` so subsequent Quick Settings tile
 * clicks toggle directly.
 */
class ClearVoiceSettingsActivity : ComponentActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var uiState by mutableStateOf(ClearVoiceUiState())

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshState()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        // Mark detail page seen (stock VoiceCallNCDetailActivity.java:78).
        Settings.System.putIntForUser(
            contentResolver,
            Keys.SYS_HAS_SHOW_VOICE_CALL_NC_DETAIL,
            1,
            UserHandle.USER_CURRENT,
        )
        refreshState()

        setContent {
            VibeTheme {
                ClearVoiceScreen(
                    state = uiState,
                    onBack = { finish() },
                    onToggleEnabled = { on ->
                        Settings.System.putIntForUser(
                            contentResolver,
                            Keys.SYS_VOICE_CALL_NC_ENABLED,
                            if (on) 1 else 0,
                            UserHandle.USER_CURRENT,
                        )
                        refreshState()
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val cr = contentResolver
        cr.registerContentObserver(
            Settings.System.getUriFor(Keys.SYS_VOICE_CALL_NC_ENABLED),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.Global.getUriFor(Keys.GLOBAL_VOICE_CALL_NC_STATE),
            false,
            observer,
        )
        refreshState()
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(observer)
        super.onStop()
    }

    private fun refreshState() {
        val cr = contentResolver
        val enabled = Settings.System.getIntForUser(
            cr,
            Keys.SYS_VOICE_CALL_NC_ENABLED,
            0,
            UserHandle.USER_CURRENT,
        ) == 1
        val working = Settings.Global.getInt(
            cr,
            Keys.GLOBAL_VOICE_CALL_NC_STATE,
            0,
        ) == 1
        uiState = ClearVoiceUiState(enabled = enabled, working = working)
    }
}
