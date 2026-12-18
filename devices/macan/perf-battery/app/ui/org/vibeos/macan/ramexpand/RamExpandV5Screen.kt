/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.ramexpand

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.theme.VibeTheme

/** State for the 3-button reboot prompt overlay when pending RAM expansion changes exist. */
data class RamExpandRebootDialogState(
    val message: String,
    val restartLabel: String,
    val notNowLabel: String,
    val discardLabel: String,
)

/** Immutable UI state for `RamExpandSettingsActivity` ("Settings > About phone > RAM"). */
data class RamExpandUiState(
    val title: String = "RAM",
    val supported: Boolean = true,
    val dataDirectoryEnough: Boolean = true,
    val checked: Boolean = true,
    val switchTitle: String = "RAM expansion",
    val switchSummary: String = "When the storage space is sufficient, you can use some of it to expand your RAM. The available storage space will be reduced accordingly.",
    val sizeTitle: String = "Expand by",
    val optionLabels: List<String> = listOf("4 GB", "8 GB", "12 GB"),
    val selectedLevel: Int = 2,
    val footerText: String? = null,
    val rebootDialog: RamExpandRebootDialogState? = null,
)

/**
 * Settings › About phone › RAM (VibeOS v5 design, following `SetBatteryScreen`, `SetStorageScreen`,
 * and `EsimSwitchScreen`).
 */
@Composable
fun RamExpandScreen(
    state: RamExpandUiState,
    onBack: () -> Unit = {},
    onToggleExpand: (Boolean) -> Unit = {},
    onLevelChange: (Int) -> Unit = {},
    onRestartNow: () -> Unit = {},
    onNotNow: () -> Unit = {},
    onDiscardChanges: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    val switchEnabled = state.supported && state.dataDirectoryEnough
    val sizeEnabled = switchEnabled && state.checked

    ListScreen(
        header = {
            ScreenHeader(
                title = state.title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
        scrollState = scrollState,
        overlay = {
            val dialog = state.rebootDialog
            if (dialog != null) {
                RamExpandRebootDialogOverlay(
                    message = dialog.message,
                    restartLabel = dialog.restartLabel,
                    notNowLabel = dialog.notNowLabel,
                    discardLabel = dialog.discardLabel,
                    onRestartNow = onRestartNow,
                    onNotNow = onNotNow,
                    onDiscard = onDiscardChanges,
                )
            }
        },
    ) {
        if (state.supported) {
            RamExpandSwitchRow(
                title = state.switchTitle,
                subtitle = state.switchSummary,
                checked = state.checked,
                enabled = switchEnabled,
                onCheckedChange = onToggleExpand,
            )
            if (state.optionLabels.size >= 2) {
                RamExpandSizeSection(
                    title = state.sizeTitle,
                    optionLabels = state.optionLabels,
                    selectedLevel = state.selectedLevel,
                    enabled = sizeEnabled,
                    onLevelChange = onLevelChange,
                )
            }
            val footer = state.footerText
            if (footer != null) {
                RamExpandFootnote(text = footer)
            }
        }
    }
}
