/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.esimswitch

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme

/** Callbacks invoked by [EsimSwitchScreen] and handled by [EsimSwitchActivity]. */
internal interface EsimSwitchUiCallbacks {
    fun onBack()
    fun onToggleEsim(enableEsim: Boolean)
    fun onManageProfiles()
    fun onConfirmEnable()
    fun onDismissDialog()
}

/**
 * Compose state holder bridging Java [EsimSwitchActivity] with the pure Compose
 * [EsimSwitchScreen] in `VibeOSMacanEsimSwitchUiLib`.
 */
internal class EsimSwitchUiStateHolder(initial: EsimSwitchUiState) {
    var state: EsimSwitchUiState by mutableStateOf(initial)
        private set

    fun updateSnapshot(
        switchSupported: Boolean,
        esimActive: Boolean,
        airplaneMode: Boolean,
        busy: Boolean,
        euiccReady: Boolean,
        switchSummary: String,
        slot2ModeValue: String,
    ) {
        state = state.copy(
            switchSupported = switchSupported,
            esimActive = esimActive,
            airplaneMode = airplaneMode,
            busy = busy,
            euiccReady = euiccReady,
            switchSummary = switchSummary,
            slot2ModeValue = slot2ModeValue,
        )
    }

    fun markSwitching(switchSummary: String) {
        state = state.copy(
            busy = true,
            switchSummary = switchSummary,
        )
    }

    fun showConfirmDialog(
        title: String,
        message: String,
        confirmLabel: String,
        cancelLabel: String,
    ) {
        state = state.copy(
            confirmDialog = EsimConfirmDialogState(
                title = title,
                message = message,
                confirmLabel = confirmLabel,
                cancelLabel = cancelLabel,
            ),
        )
    }

    fun dismissConfirmDialog() {
        if (state.confirmDialog != null) {
            state = state.copy(confirmDialog = null)
        }
    }
}

/** Mounts [EsimSwitchScreen] inside [VibeTheme] on [activity]. */
internal object EsimSwitchComposeHost {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        holder: EsimSwitchUiStateHolder,
        callbacks: EsimSwitchUiCallbacks,
    ) {
        activity.setContent {
            BackHandler(enabled = holder.state.confirmDialog != null) {
                callbacks.onDismissDialog()
            }
            VibeTheme {
                EsimSwitchScreen(
                    state = holder.state,
                    onBack = callbacks::onBack,
                    onToggleEsim = callbacks::onToggleEsim,
                    onManageProfiles = callbacks::onManageProfiles,
                    onConfirmEnable = callbacks::onConfirmEnable,
                    onDismissDialog = callbacks::onDismissDialog,
                )
            }
        }
    }
}
