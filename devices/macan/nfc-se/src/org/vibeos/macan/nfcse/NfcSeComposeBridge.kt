/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.nfcse

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme

/** Callbacks invoked by [NfcSeSettingsScreen] and handled by [NfcSeSettingsActivity]. */
internal interface NfcSeUiCallbacks {
    fun onBack()
    fun onSelectSe(seToken: String)
    fun onToggleHceRegion(enabled: Boolean)
    fun onResetHce()
}

/**
 * Compose state holder bridging Java [NfcSeSettingsActivity] with the pure Compose
 * [NfcSeSettingsScreen] in `VibeOSMacanNfcSeUiLib`.
 */
internal class NfcSeUiStateHolder(initial: NfcSeUiState) {
    var state: NfcSeUiState by mutableStateOf(initial)
        private set

    fun updateMultiSe(nfcEnabled: Boolean, options: List<NfcSeOption>, activeSe: String) {
        state = state.copy(
            nfcEnabled = nfcEnabled,
            seOptions = options,
            activeSe = activeSe,
        )
    }

    fun updateActiveSe(activeSe: String) {
        state = state.copy(activeSe = activeSe)
    }

    fun updateHceRegionEnabled(enabled: Boolean) {
        state = state.copy(hceRegionEnabled = enabled)
    }

    fun updateDiagnostics(
        chipName: String,
        antennaAreaValue: String,
        hceModeValue: String,
        omapiReadersValue: String,
    ) {
        state = state.copy(
            chipName = chipName,
            antennaAreaValue = antennaAreaValue,
            hceModeValue = hceModeValue,
            omapiReadersValue = omapiReadersValue,
        )
    }
}

/** Mounts [NfcSeSettingsScreen] inside [VibeTheme] on [activity]. */
internal object NfcSeComposeHost {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        holder: NfcSeUiStateHolder,
        callbacks: NfcSeUiCallbacks,
    ) {
        activity.setContent {
            VibeTheme {
                NfcSeSettingsScreen(
                    state = holder.state,
                    onBack = callbacks::onBack,
                    onSelectSe = callbacks::onSelectSe,
                    onToggleHceRegion = callbacks::onToggleHceRegion,
                    onResetHce = callbacks::onResetHce,
                )
            }
        }
    }
}
