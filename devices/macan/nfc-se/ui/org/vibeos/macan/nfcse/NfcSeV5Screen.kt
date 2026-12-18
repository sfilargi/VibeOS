/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.nfcse

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.Divider
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme

/** One selectable secure element option (`HCE`, `Embedded SE`, `SIM1`, `SIM2`). */
data class NfcSeOption(
    val token: String,
    val label: String,
)

/** Immutable UI state for `NfcSeSettingsActivity` ("Secure element & card routing"). */
data class NfcSeUiState(
    val title: String = "Secure element & card routing",
    val multiSeSectionTitle: String = "Default payment secure element",
    val multiSeSectionSummary: String = "Select which secure element handles default contactless payment and card emulation routing.",
    val nfcOffSummary: String = "Turn on NFC in Connection preferences to change secure element routing.",
    val nfcEnabled: Boolean = false,
    val seOptions: List<NfcSeOption> = emptyList(),
    val activeSe: String = "HCE",
    val hceRegionTitle: String = "HCE access-card region control",
    val hceRegionSummary: String = "Controls whether privileged HCE Type-A access card emulation configuration (ATQA/SAK/UID) is permitted for this region.",
    val hceRegionSwitchLabel: String = "Allow HCE access-card Type-A configuration",
    val hceRegionEnabled: Boolean = true,
    val hceResetButton: String = "Reset HCE Type-A configuration",
    val antennaHintTitle: String = "NFC antenna area",
    val antennaHintBody: String = "Hold the upper back of the phone near the NFC reader (centered horizontally, about one-third down from the top edge; 34 mm x 48 mm on 68 mm x 146 mm).",
    val smartSwitchTitle: String = "Smart card switching",
    val smartSwitchSummary: String = "Not enabled on global firmware. Stock smart card switching depends on China-region HeyTap Wallet and DeepThinker profiling, which are excluded on VibeOS.",
    val diagnosticsTitle: String = "Hardware & OMAPI status",
    val chipName: String = "unknown",
    val antennaAreaValue: String = "top (34 mm, 48 mm on 68 x 146 mm)",
    val hceModeValue: String = "0",
    val omapiReadersValue: String = "connecting...",
)

private fun seIconFor(token: String): ImageVector = when (token) {
    "Embedded SE" -> VibeIcons.Shield
    "SIM1", "SIM2" -> VibeIcons.SimCard
    else -> VibeIcons.Nfc
}

/**
 * Settings › Connected devices › Connection preferences › Secure element & card routing
 * (VibeOS v5 design, following `SetConnectedScreen`, `SetAboutScreen`, and `SettingsHardwareScreen`).
 */
@Composable
fun NfcSeSettingsScreen(
    state: NfcSeUiState,
    onBack: () -> Unit = {},
    onSelectSe: (String) -> Unit = {},
    onToggleHceRegion: (Boolean) -> Unit = {},
    onResetHce: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = state.title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        scrollState = scrollState,
    ) {
        // Section 1: Multi-SE payment location
        SectionLabel(text = state.multiSeSectionTitle, top = 8.dp)
        if (!state.nfcEnabled) {
            NfcNoticeCard(text = state.nfcOffSummary)
            Spacer(Modifier.height(12.dp))
        } else {
            VibeText(
                text = state.multiSeSectionSummary,
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            )
        }
        state.seOptions.forEach { option ->
            NfcRadioRow(
                title = option.label,
                selected = option.token == state.activeSe,
                enabled = state.nfcEnabled,
                leading = { IconBadge(seIconFor(option.token)) },
                onClick = { onSelectSe(option.token) },
            )
        }

        // Section 2: HCE access-card region control
        SectionLabel(text = state.hceRegionTitle)
        NfcSwitchRow(
            title = state.hceRegionSwitchLabel,
            subtitle = state.hceRegionSummary,
            checked = state.hceRegionEnabled,
            onCheckedChange = onToggleHceRegion,
        )
        Spacer(Modifier.height(16.dp))
        PillButton(
            text = state.hceResetButton,
            icon = VibeIcons.RotateCcw,
            onClick = onResetHce,
            filled = false,
            modifier = Modifier.fillMaxWidth(),
        )

        // Section 3: NFC antenna position hint
        SectionLabel(text = state.antennaHintTitle)
        NfcAntennaHintCard(bodyText = state.antennaHintBody)

        // Section 4: Smart card switching note
        Spacer(Modifier.height(20.dp))
        Divider()
        NfcInfoRow(
            title = state.smartSwitchTitle,
            subtitle = state.smartSwitchSummary,
            leading = { IconBadge(VibeIcons.Info) },
        )

        // Section 5: Live hardware & OMAPI reader status
        SectionLabel(text = state.diagnosticsTitle)
        NfcDiagnosticRow(title = "NFC controller", value = state.chipName)
        NfcDiagnosticRow(
            title = "Antenna area",
            value = state.antennaAreaValue,
            multilineValue = true,
        )
        NfcDiagnosticRow(title = "HCE access card mode", value = state.hceModeValue)
        NfcDiagnosticRow(
            title = "OMAPI readers",
            value = state.omapiReadersValue,
            multilineValue = true,
        )
    }
}
