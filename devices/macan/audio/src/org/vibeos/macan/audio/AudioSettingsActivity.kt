/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.audio

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemProperties
import android.os.UserHandle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme

/**
 * Settings > Sound & vibration > "Audio features" page exposing the stock OxygenOS
 * audio-policy toggles ported on OnePlus 15R (macan), writing the exact stock Settings keys.
 */
class AudioSettingsActivity : ComponentActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var uiState by mutableStateOf(AudioSettingsUiState())

    private val settingsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshState()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshState()

        setContent {
            VibeTheme {
                AudioSettingsScreen(
                    state = uiState,
                    onBack = { finish() },
                    onSelectDefaultVolumeType = { value ->
                        writeDefaultVolumeType(contentResolver, value)
                        refreshState()
                    },
                    onToggleMultiSoundsPlay = { enabled ->
                        writeMultiSoundsPlay(contentResolver, enabled)
                        refreshState()
                    },
                    onToggleVoiceIsolation = { enabled ->
                        writeVoiceIsolation(contentResolver, enabled)
                        refreshState()
                    },
                    onToggleRingBtOnly = { enabled ->
                        writeRingBtOnly(contentResolver, enabled)
                        refreshState()
                    },
                    onToggleMuteOnCall = { enabled ->
                        writeMuteOnCall(contentResolver, enabled)
                        refreshState()
                    },
                    onToggleThermalSafetyMode = { enabled ->
                        writeThermalSafetyMode(contentResolver, enabled)
                        refreshState()
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        registerSettingsObservers()
        refreshState()
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(settingsObserver)
        super.onStop()
    }

    private fun refreshState() {
        uiState = readUiState(contentResolver, shouldShowVoiceIsolation())
    }

    private fun registerSettingsObservers() {
        val uris = listOf(
            Settings.Secure.getUriFor(Keys.SECURE_DEFAULT_VOLUME_TYPE),
            Settings.System.getUriFor(Keys.SYS_MULTI_SOUNDS_PLAY),
            Settings.System.getUriFor(Keys.SYS_VOICE_CALL_NC_ENABLED),
            Settings.Global.getUriFor(Keys.GLOBAL_RING_NOT_DUPLICATE_OUTPUT),
            Settings.System.getUriFor(Keys.SYS_MUTE_ON_CALL),
            Settings.Secure.getUriFor(Keys.SECURE_THERMAL_SAFETY_MODE),
        )
        for (uri in uris) {
            contentResolver.registerContentObserver(uri, false, settingsObserver)
        }
    }

    companion object {
        private const val PROP_EXTERNAL_CALL_VOICE_CONTROLLER =
            "ro.vibeos.audio.call_voice_controller"

        fun shouldShowVoiceIsolation(): Boolean =
            !SystemProperties.getBoolean(PROP_EXTERNAL_CALL_VOICE_CONTROLLER, false)

        fun readUiState(
            cr: ContentResolver,
            showVoiceIsolation: Boolean = shouldShowVoiceIsolation(),
        ): AudioSettingsUiState = AudioSettingsUiState(
            defaultVolumeIsRing = Settings.Secure.getIntForUser(
                cr,
                Keys.SECURE_DEFAULT_VOLUME_TYPE,
                0,
                UserHandle.USER_CURRENT,
            ) != 0,
            multiSoundsPlay = Settings.System.getIntForUser(
                cr,
                Keys.SYS_MULTI_SOUNDS_PLAY,
                0,
                UserHandle.USER_CURRENT,
            ) != 0,
            showVoiceIsolation = showVoiceIsolation,
            voiceIsolationEnabled = Settings.System.getIntForUser(
                cr,
                Keys.SYS_VOICE_CALL_NC_ENABLED,
                0,
                UserHandle.USER_CURRENT,
            ) != 0,
            ringBtOnly = Settings.Global.getInt(
                cr,
                Keys.GLOBAL_RING_NOT_DUPLICATE_OUTPUT,
                0,
            ) != 0,
            muteOnCall = Settings.System.getIntForUser(
                cr,
                Keys.SYS_MUTE_ON_CALL,
                1,
                UserHandle.USER_CURRENT,
            ) != 0,
            thermalSafetyMode = Settings.Secure.getIntForUser(
                cr,
                Keys.SECURE_THERMAL_SAFETY_MODE,
                0,
                UserHandle.USER_CURRENT,
            ) != 0,
        )

        fun writeDefaultVolumeType(cr: ContentResolver, value: Int) {
            val normalized = if (value != 0) 1 else 0
            Settings.Secure.putIntForUser(
                cr,
                Keys.SECURE_DEFAULT_VOLUME_TYPE,
                normalized,
                UserHandle.USER_CURRENT,
            )
        }

        fun writeMultiSoundsPlay(cr: ContentResolver, enabled: Boolean) {
            Settings.System.putIntForUser(
                cr,
                Keys.SYS_MULTI_SOUNDS_PLAY,
                if (enabled) 1 else 0,
                UserHandle.USER_CURRENT,
            )
        }

        fun writeVoiceIsolation(cr: ContentResolver, enabled: Boolean) {
            Settings.System.putIntForUser(
                cr,
                Keys.SYS_VOICE_CALL_NC_ENABLED,
                if (enabled) 1 else 0,
                UserHandle.USER_CURRENT,
            )
        }

        fun writeRingBtOnly(cr: ContentResolver, enabled: Boolean) {
            Settings.Global.putInt(
                cr,
                Keys.GLOBAL_RING_NOT_DUPLICATE_OUTPUT,
                if (enabled) 1 else 0,
            )
        }

        fun writeMuteOnCall(cr: ContentResolver, enabled: Boolean) {
            Settings.System.putIntForUser(
                cr,
                Keys.SYS_MUTE_ON_CALL,
                if (enabled) 1 else 0,
                UserHandle.USER_CURRENT,
            )
        }

        fun writeThermalSafetyMode(cr: ContentResolver, enabled: Boolean) {
            Settings.Secure.putIntForUser(
                cr,
                Keys.SECURE_THERMAL_SAFETY_MODE,
                if (enabled) 1 else 0,
                UserHandle.USER_CURRENT,
            )
        }
    }
}
