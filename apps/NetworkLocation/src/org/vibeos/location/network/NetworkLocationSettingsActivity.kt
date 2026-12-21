/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.location.network

import android.database.ContentObserver
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
 * Settings page opened from Settings > Location > Location services > "Wi-Fi & mobile network
 * location". Controls [SettingsKeys.KEY_ENABLED] (off by default) and documents BeaconDB
 * lookup privacy, rendered on VibeOS v5 Compose (`VibeDesignSystem`, zero Material / SettingsLib).
 */
class NetworkLocationSettingsActivity : ComponentActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var uiState by mutableStateOf(NetworkLocationUiState())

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

        refreshState()

        setContent {
            VibeTheme {
                NetworkLocationScreen(
                    state = uiState,
                    onBack = { finish() },
                    onToggleEnabled = { on ->
                        SettingsKeys.setEnabled(this, on)
                        refreshState()
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        contentResolver.registerContentObserver(SettingsKeys.enabledUri(), false, observer)
        refreshState()
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(observer)
        super.onStop()
    }

    private fun refreshState() {
        uiState = NetworkLocationUiState(enabled = SettingsKeys.isEnabled(this))
    }
}
