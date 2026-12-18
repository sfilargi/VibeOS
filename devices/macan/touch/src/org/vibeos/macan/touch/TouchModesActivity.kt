/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.touch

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
 * "Touch assist" (stock `SmartTouchFragment` + `UnderwaterCameraFragment` + `EdgePreventMistouch`),
 * rendered on the VibeOS v5 Compose design system (`RamsDesignSystem`).
 *
 * Hard-coded disabled on macan via [TouchModes.ENABLE_SMART_TOUCH], [TouchModes.ENABLE_RAINSTORM],
 * [TouchModes.ENABLE_UNDERWATER_MASTER] and `android:enabled="false"` in the manifest, matching
 * stock OnePlus.
 */
class TouchModesActivity : ComponentActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var uiState by mutableStateOf(TouchModesUiState())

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

        val modes = TouchModes.get()
        if (modes == null) {
            finish()
            return
        }

        setContent {
            VibeTheme {
                TouchModesScreen(
                    state = uiState,
                    onBack = { finish() },
                    onToggleMembrane = { membrane ->
                        val currentModes = TouchModes.get() ?: return@TouchModesScreen
                        val bag = TouchNative.smartTouchBagEnabled(currentModes.getSmartTouchBits())
                        currentModes.setSmartTouch(bag, membrane)
                        refresh()
                    },
                    onToggleBag = { bag ->
                        val currentModes = TouchModes.get() ?: return@TouchModesScreen
                        val membrane =
                            TouchNative.smartTouchMembraneEnabled(currentModes.getSmartTouchBits())
                        currentModes.setSmartTouch(bag, membrane)
                        refresh()
                    },
                    onToggleRainstorm = { on ->
                        val currentModes = TouchModes.get() ?: return@TouchModesScreen
                        currentModes.setRainstorm(on)
                        refresh()
                    },
                    onToggleUnderwaterMaster = { on ->
                        val currentModes = TouchModes.get() ?: return@TouchModesScreen
                        currentModes.setUnderwaterMaster(on)
                        refresh()
                    },
                    onSelectEdgeMistouchLevel = { level ->
                        val normalized = clampEdgeMistouchLevel(level)
                        Settings.System.putIntForUser(
                            contentResolver,
                            TouchKeys.SYSTEM_EDGE_MISTOUCH,
                            normalized,
                            UserHandle.USER_SYSTEM,
                        )
                        refresh()
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val cr = contentResolver
        cr.registerContentObserver(
            Settings.Global.getUriFor(TouchKeys.GLOBAL_SMART_TOUCH_VALUE),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.Global.getUriFor(TouchKeys.GLOBAL_RAINSTORM_SWITCH),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.System.getUriFor(TouchKeys.SYSTEM_UNDERWATER_MASTER),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.System.getUriFor(TouchKeys.SYSTEM_EDGE_MISTOUCH),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        refresh()
    }

    override fun onPause() {
        contentResolver.unregisterContentObserver(observer)
        super.onPause()
    }

    private fun refresh() {
        val modes = TouchModes.get() ?: return
        val smartSupported = modes.isSmartTouchSupported()
        var membrane = false
        var bag = false
        if (smartSupported) {
            val bits = modes.getSmartTouchBits()
            bag = TouchNative.smartTouchBagEnabled(bits)
            membrane = TouchNative.smartTouchMembraneEnabled(bits)
        }
        val rainSupported = modes.isRainstormSupported()
        val rainOn = rainSupported && modes.isRainstormOn()
        val underwaterSupported = modes.isUnderwaterMasterSupported()
        val underwaterOn = underwaterSupported && modes.isUnderwaterMasterOn()
        val edgeSupported = modes.isEdgeMultiGearSupported()
        val edgeLevel = if (edgeSupported) {
            clampEdgeMistouchLevel(
                Settings.System.getIntForUser(
                    contentResolver,
                    TouchKeys.SYSTEM_EDGE_MISTOUCH,
                    DEFAULT_EDGE_MISTOUCH_LEVEL,
                    UserHandle.USER_SYSTEM,
                ),
            )
        } else {
            DEFAULT_EDGE_MISTOUCH_LEVEL
        }

        uiState = TouchModesUiState(
            smartTouchSupported = smartSupported,
            membraneEnabled = membrane,
            bagEnabled = bag,
            rainstormSupported = rainSupported,
            rainstormEnabled = rainOn,
            underwaterMasterSupported = underwaterSupported,
            underwaterMasterEnabled = underwaterOn,
            edgeMultiGearSupported = edgeSupported,
            edgeMistouchLevel = edgeLevel,
        )
    }

    companion object {
        internal const val DEFAULT_EDGE_MISTOUCH_LEVEL = 2

        fun clampEdgeMistouchLevel(level: Int): Int =
            if (level in 0..3) level else DEFAULT_EDGE_MISTOUCH_LEVEL
    }
}
