/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.esimswitch

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme

/** State for the "Enable eSIM?" confirmation dialog overlay. */
data class EsimConfirmDialogState(
    val title: String,
    val message: String,
    val confirmLabel: String,
    val cancelLabel: String,
)

/** Immutable UI state for `EsimSwitchActivity` ("SIM & eSIM settings"). */
data class EsimSwitchUiState(
    val title: String = "SIM & eSIM settings",
    val switchSupported: Boolean = true,
    val esimActive: Boolean = true,
    val airplaneMode: Boolean = false,
    val busy: Boolean = false,
    val euiccReady: Boolean = true,
    val switchTitle: String = "eSIM",
    val switchSummary: String = "Download an eSIM profile and enable it to use eSIM.",
    val slot2ModeTitle: String = "Slot 2 mode",
    val slot2ModeValue: String = "eSIM (built-in eUICC)",
    val manageProfilesTitle: String = "Manage eSIM profiles",
    val manageProfilesSummary: String = "Download, switch, or delete eSIM profiles",
    val footerText: String = "Physical SIM 2 and eSIM share slot 2 on this device. Turning eSIM off disables any active eSIM profile and routes slot 2 to the physical SIM 2 tray.",
    val confirmDialog: EsimConfirmDialogState? = null,
)

/**
 * Settings › Network & internet › SIM & eSIM settings (VibeOS v5 design, following
 * `SetNetworkScreen`, `SetWifiScreen`, and `NfcSeSettingsScreen`).
 */
@Composable
fun EsimSwitchScreen(
    state: EsimSwitchUiState,
    onBack: () -> Unit = {},
    onToggleEsim: (Boolean) -> Unit = {},
    onManageProfiles: () -> Unit = {},
    onConfirmEnable: () -> Unit = {},
    onDismissDialog: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    val switchEnabled = state.switchSupported && !state.airplaneMode && !state.busy
    val manageEnabled = state.esimActive && !state.airplaneMode && !state.busy && state.euiccReady

    ListScreen(
        header = {
            ScreenHeader(
                title = state.title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        scrollState = scrollState,
        overlay = {
            val dialog = state.confirmDialog
            if (dialog != null) {
                EsimConfirmDialogOverlay(
                    title = dialog.title,
                    message = dialog.message,
                    confirmLabel = dialog.confirmLabel,
                    cancelLabel = dialog.cancelLabel,
                    onConfirm = onConfirmEnable,
                    onDismiss = onDismissDialog,
                )
            }
        },
    ) {
        if (state.switchSupported) {
            EsimSwitchRow(
                title = state.switchTitle,
                subtitle = state.switchSummary,
                checked = state.esimActive,
                enabled = switchEnabled,
                onCheckedChange = onToggleEsim,
            )
        }
        EsimInfoRow(
            title = state.slot2ModeTitle,
            subtitle = state.slot2ModeValue,
            leading = { IconBadge(VibeIcons.SimCard) },
            trailing = if (state.esimActive) {
                { AccentDot() }
            } else {
                null
            },
        )
        if (state.esimActive) {
            EsimActionRow(
                title = state.manageProfilesTitle,
                subtitle = state.manageProfilesSummary,
                enabled = manageEnabled,
                leading = { IconBadge(VibeIcons.SimCard) },
                onClick = onManageProfiles,
            )
        }
        EsimFootnote(text = state.footerText)
    }
}
