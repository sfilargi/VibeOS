/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.charging

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme

private val LIMIT_LEVELS = listOf(80, 85, 90, 95, 100)

data class ChargeSettingsUiState(
    val title: String = "Charging & OTG",
    val limitTitle: String = "Charging limit",
    val limitSummary: String = "",
    val limitOn: Boolean = true,
    val limitLevelTitle: String = "Limit level",
    val limitLevel: Int = 80,
    val otgTitle: String = "OTG connection",
    val otgSummary: String = "",
    val otgOn: Boolean = false,
    val otgEnabled: Boolean = true,
)

@Composable
fun ChargeSettingsScreen(
    state: ChargeSettingsUiState,
    onBack: () -> Unit = {},
    onToggleLimit: (Boolean) -> Unit = {},
    onSelectLimitLevel: (Int) -> Unit = {},
    onToggleOtg: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = state.title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        ChargingSwitchRow(
            title = state.limitTitle,
            subtitle = state.limitSummary,
            checked = state.limitOn,
            enabled = true,
            onCheckedChange = onToggleLimit,
        )
        if (state.limitOn) {
            SectionLabel(state.limitLevelTitle, top = 16.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .bottomDivider()
                    .padding(top = 8.dp, bottom = 16.dp + VibeTheme.dimens.divider),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LIMIT_LEVELS.forEach { lvl ->
                    PillButton(
                        text = "$lvl%",
                        onClick = { onSelectLimitLevel(lvl) },
                        filled = state.limitLevel == lvl,
                    )
                }
            }
        }
        ChargingSwitchRow(
            title = state.otgTitle,
            subtitle = state.otgSummary,
            checked = state.otgOn,
            enabled = state.otgEnabled,
            onCheckedChange = onToggleOtg,
        )
    }
}

@Composable
private fun ChargingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val contentAlpha = if (enabled) 1f else VibeAlpha.Placeholder
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 76.dp)
            .bottomDivider()
            .vibeClickable(
                onClick = if (enabled) {
                    { onCheckedChange(!checked) }
                } else {
                    null
                },
                role = Role.Switch,
            )
            .padding(top = 14.dp, bottom = 14.dp + VibeTheme.dimens.divider),
        horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            VibeText(title, VibeTheme.type.body, alpha = contentAlpha)
            if (subtitle.isNotEmpty()) {
                VibeText(
                    subtitle,
                    VibeTheme.type.supporting,
                    alpha = if (enabled) VibeAlpha.Muted else VibeAlpha.Placeholder,
                )
            }
        }
        VibeSwitch(
            checked = checked,
            onCheckedChange = { if (enabled) onCheckedChange(it) },
            contentDescription = title,
        )
    }
}
