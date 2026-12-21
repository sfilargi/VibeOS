/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.pluskey

import android.content.ContentResolver
import android.database.ContentObserver
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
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
 * Settings > Plus Key: chooses what pressing and holding the Plus key does.
 *
 * Writes `Settings.System` key `vibeos_action_key_action` (default: `nothing`; migrated once from
 * legacy `oplus_action_button_switch_state` on OTA) and `vibeos_action_button_camera_mode`
 * (`photo`, `selfie`, or `video`), keeping all system contracts and intents (`IA_SETTINGS`,
 * `org.vibeos.macan.pluskey.ACTION_SETTINGS`) unchanged.
 */
class PlusKeySettingsActivity : ComponentActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var uiState by mutableStateOf(PlusKeySettingsUiState())

    private val settingsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshFromSystem(clearError = false)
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

        ActionKeyController.migrateLegacyStateSetting(contentResolver)
        refreshFromSystem(clearError = true)

        setContent {
            VibeTheme {
                PlusKeySettingsScreen(
                    state = uiState,
                    onBack = { finish() },
                    onSelectAction = ::selectAction,
                    onSelectCameraMode = ::selectCameraMode,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(ActionKeyController.STATE_SETTING),
            false,
            settingsObserver,
        )
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(Actions.CAMERA_MODE_SETTING),
            false,
            settingsObserver,
        )
        refreshFromSystem(clearError = false)
    }

    override fun onResume() {
        super.onResume()
        refreshFromSystem(clearError = false)
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(settingsObserver)
        super.onStop()
    }

    private fun refreshFromSystem(clearError: Boolean) {
        val action = PlusKeyLogic.normalizeAction(
            Settings.System.getString(contentResolver, ActionKeyController.STATE_SETTING),
        )
        val cameraMode = normalizeCameraMode(
            Settings.System.getString(contentResolver, Actions.CAMERA_MODE_SETTING),
        )
        uiState = uiState.copy(
            action = action,
            cameraMode = cameraMode,
            errorMessage = if (clearError) null else uiState.errorMessage,
        )
    }

    private fun selectAction(action: String) {
        val normalized = PlusKeyLogic.normalizeAction(action)
        val ok = writeSystemSetting(contentResolver, ActionKeyController.STATE_SETTING, normalized)
        if (!ok) {
            uiState = uiState.copy(errorMessage = getString(R.string.error_save_setting))
            refreshFromSystem(clearError = false)
            return
        }
        uiState = uiState.copy(action = normalized, errorMessage = null)
    }

    private fun selectCameraMode(mode: String) {
        val normalized = normalizeCameraMode(mode)
        val ok = writeSystemSetting(contentResolver, Actions.CAMERA_MODE_SETTING, normalized)
        if (!ok) {
            uiState = uiState.copy(errorMessage = getString(R.string.error_save_setting))
            refreshFromSystem(clearError = false)
            return
        }
        uiState = uiState.copy(cameraMode = normalized, errorMessage = null)
    }

    companion object {
        fun normalizeCameraMode(stored: String?): String = when (stored) {
            Actions.MODE_SELFIE, Actions.MODE_VIDEO -> stored
            else -> Actions.MODE_PHOTO
        }

        private fun writeSystemSetting(
            resolver: ContentResolver,
            key: String,
            value: String,
        ): Boolean = try {
            val wrote = Settings.System.putString(resolver, key, value)
            if (!wrote) {
                Log.e(ActionKeyController.TAG, "Settings.System.putString($key, $value) returned false")
            }
            wrote
        } catch (err: RuntimeException) {
            Log.e(ActionKeyController.TAG, "Settings.System.putString($key, $value) failed", err)
            false
        }
    }
}
