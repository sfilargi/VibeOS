/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.charging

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
 * Settings > Hardware > "Charging & OTG": thin VibeOS v5 controls for macan's
 * ICharger HAL charging limit (80..100%) and USB OTG power switch.
 */
class ChargeSettingsActivity : ComponentActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var uiState by mutableStateOf(ChargeSettingsUiState())

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refresh()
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

        refresh()
        setContent {
            VibeTheme {
                ChargeSettingsScreen(
                    state = uiState,
                    onBack = { finish() },
                    onToggleLimit = { on ->
                        Keys.put(this, Keys.LIMIT_SWITCH, if (on) 1 else 0)
                        refresh()
                    },
                    onSelectLimitLevel = { level ->
                        Keys.put(this, Keys.LIMIT_LEVEL, level)
                        refresh()
                    },
                    onToggleOtg = { on ->
                        if (!Otg.deviceAttached()) {
                            Otg.setChecked(this, on)
                        }
                        refresh()
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        contentResolver.registerContentObserver(Keys.uri(Keys.LIMIT_SWITCH), false, observer)
        contentResolver.registerContentObserver(Keys.uri(Keys.LIMIT_LEVEL), false, observer)
        contentResolver.registerContentObserver(Keys.globalUri(Keys.GLOBAL_OTG), false, observer)
        refresh()
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(observer)
        super.onStop()
    }

    private fun refresh() {
        val attached = Otg.deviceAttached()
        val limitLevel = ChargeLimit.pickerLevel(Keys.limitLevel(this))
        uiState = ChargeSettingsUiState(
            title = getString(R.string.charge_settings),
            limitTitle = getString(R.string.charge_limit_title),
            limitSummary = getString(R.string.charge_limit_summary),
            limitOn = Keys.limitOn(this),
            limitLevelTitle = getString(R.string.charge_limit_level_title),
            limitLevel = limitLevel,
            otgTitle = getString(R.string.otg_title),
            otgSummary = getString(
                if (attached) R.string.otg_attached_summary else R.string.otg_summary,
            ),
            otgOn = Otg.isChecked(this),
            otgEnabled = !attached,
        )
    }
}
