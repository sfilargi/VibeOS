/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.nrdualsim

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Per-SIM VoNR row state for [NrDualSimSettingsScreen]. */
data class NrDualSimSlotUiState(
    val slotId: Int,
    val displayName: String,
    val visible: Boolean,
    val vonrEnabled: Boolean,
)

/** Pure UI state for [NrDualSimSettingsScreen] ("5G & dual-SIM"). */
data class NrDualSimUiState(
    val selectedNrMode: Int = 4,
    val smart5gVisible: Boolean = true,
    val smart5gEnabled: Boolean = true,
    val slots: List<NrDualSimSlotUiState> = emptyList(),
    val dualSimActive: Boolean = false,
    val smartDdsEnabled: Boolean = false,
    val tempDdsEnabled: Boolean = false,
    val dualDataCapable: Boolean = false,
    val dualPsActive: Boolean = false,
    val msimSubModeString: String = DEFAULT_MSIM_STATUS,
) {
    companion object {
        const val DEFAULT_MSIM_STATUS: String = "MsimSubMode:INVALID;DsdaTxMode:INVALID"
    }
}

/**
 * Settings > Network & internet > "5G & dual-SIM" in VibeOS v5 (`RamsDesignSystem`, zero Material).
 *
 * Follows `SetNetwork` / `SetWifi` (`SettingsV5ConnectivityScreens.kt:38-225`),
 * `SettingsHardwareScreen` chip groups (`SettingsScreens.kt:962-976`),
 * `SettingsFootnote` (`SettingsV5Parts.kt:247-274`), and `AudioSettingsScreen`
 * (`AudioV5Screens.kt:55-181`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NrDualSimSettingsScreen(
    state: NrDualSimUiState,
    onBack: () -> Unit = {},
    onSelectNrMode: (Int) -> Unit = {},
    onToggleSmart5g: (Boolean) -> Unit = {},
    onToggleVoNr: (Int, Boolean) -> Unit = { _, _ -> },
    onToggleSmartDds: (Boolean) -> Unit = {},
    onToggleTempDds: (Boolean) -> Unit = {},
) {
    val d = VibeTheme.dimens
    val modeEntries = stringArrayResource(R.array.nr_mode_entries)
    val modeValues = stringArrayResource(R.array.nr_mode_values).mapNotNull { it.toIntOrNull() }
    val selectedIndex = modeValues.indexOf(state.selectedNrMode).coerceAtLeast(0)
    val selectedModeLabel = modeEntries.getOrElse(selectedIndex) { "" }

    ListScreen(
        header = {
            ScreenHeader(
                title = stringResource(R.string.settings_entry_title),
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SectionLabel(
            text = stringResource(R.string.category_5g_title),
            top = 8.dp,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(top = 14.dp, bottom = 16.dp + d.divider),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(d.gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeText(
                    text = stringResource(R.string.nr_mode_title),
                    style = VibeTheme.type.body,
                    modifier = Modifier.weight(1f),
                )
                if (selectedModeLabel.isNotEmpty()) {
                    RowValue(selectedModeLabel)
                }
            }
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { selectableGroup() },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                modeEntries.forEachIndexed { index, label ->
                    val modeValue = modeValues.getOrNull(index) ?: return@forEachIndexed
                    Chip(
                        text = label,
                        selected = state.selectedNrMode == modeValue,
                        onClick = { onSelectNrMode(modeValue) },
                    )
                }
            }
        }

        if (state.smart5gVisible) {
            NrDualSimSwitchRow(
                title = stringResource(R.string.smart_5g_title),
                subtitle = stringResource(R.string.smart_5g_summary),
                checked = state.smart5gEnabled,
                enabled = true,
                onCheckedChange = onToggleSmart5g,
            )
        }

        state.slots.forEach { slot ->
            if (slot.visible) {
                NrDualSimSwitchRow(
                    title = stringResource(R.string.vonr_title_format, slot.displayName),
                    subtitle = stringResource(R.string.vonr_summary),
                    checked = slot.vonrEnabled,
                    enabled = true,
                    onCheckedChange = { enabled -> onToggleVoNr(slot.slotId, enabled) },
                )
            }
        }

        SectionLabel(
            text = stringResource(R.string.category_dualsim_title),
            top = 24.dp,
        )

        NrDualSimSwitchRow(
            title = stringResource(R.string.smart_dds_title),
            subtitle = stringResource(R.string.smart_dds_summary),
            checked = state.smartDdsEnabled,
            enabled = state.dualSimActive,
            onCheckedChange = onToggleSmartDds,
        )

        NrDualSimSwitchRow(
            title = stringResource(R.string.temp_dds_title),
            subtitle = stringResource(R.string.temp_dds_summary),
            checked = state.tempDdsEnabled,
            enabled = state.dualSimActive,
            onCheckedChange = onToggleTempDds,
        )

        val dualPsText = when {
            !state.dualDataCapable -> stringResource(R.string.status_unavailable)
            state.dualPsActive -> stringResource(R.string.status_on)
            else -> stringResource(R.string.status_ready)
        }
        val msimText = state.msimSubModeString.ifBlank { NrDualSimUiState.DEFAULT_MSIM_STATUS }
        VibeText(
            text = stringResource(R.string.status_footer_format, dualPsText, msimText),
            style = vibeTextStyle(13.sp, FontWeight.Light, 1.45.em),
            alpha = VibeAlpha.Muted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        )
    }
}

/**
 * Multi-line-capable VibeOS v5 switch row mirroring `ListRow` / `SwitchRow` (`Rows.kt:66-145`)
 * and `AudioSwitchRow` (`AudioV5Screens.kt:150-181`) with `heightIn(min = 76.dp)` and disabled
 * state dimming (`VibeAlpha.Line`) for single-SIM Dual-SIM controls.
 */
@Composable
private fun NrDualSimSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val d = VibeTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .bottomDivider()
            .then(
                if (enabled) {
                    Modifier.vibeClickable(onClick = { onCheckedChange(!checked) }, role = Role.Switch)
                } else {
                    Modifier.semantics(mergeDescendants = true) { disabled() }
                },
            )
            .padding(top = 14.dp, bottom = 14.dp + d.divider)
            .alpha(if (enabled) 1f else VibeAlpha.Line),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            VibeText(title, VibeTheme.type.body)
            VibeText(subtitle, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
        }
        VibeSwitch(
            checked = checked,
            onCheckedChange = { next ->
                if (enabled) {
                    onCheckedChange(next)
                }
            },
            contentDescription = title,
        )
    }
}
