/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.screenshotalarm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import org.vibeos.macan.screenshotalarm.res.R

/** Immutable UI state for [PowerOffAlarmSettingsScreen]. */
data class PowerOffAlarmUiState(
    val enabled: Boolean = true,
    val statusText: String = "",
)

/**
 * Settings > Hardware > "Power-off alarm".
 *
 * Mirrors VibeOS v5 Settings sub-screens (`SetLocation` / `SetDateTime` in
 * `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsV5SystemScreens.kt`).
 */
@Composable
fun PowerOffAlarmSettingsScreen(
    state: PowerOffAlarmUiState,
    onBack: () -> Unit = {},
    onToggleEnabled: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = stringResource(R.string.power_off_alarm_title),
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        WrappingSwitchRow(
            title = stringResource(R.string.power_off_alarm_toggle_title),
            subtitle = stringResource(R.string.power_off_alarm_toggle_summary),
            checked = state.enabled,
            onCheckedChange = onToggleEnabled,
        )
        WrappingInfoRow(
            title = stringResource(R.string.power_off_alarm_status_title),
            subtitle = state.statusText,
        )
        ScreenFootnote(stringResource(R.string.power_off_alarm_footer))
    }
}

/**
 * Switch row following `ListRow` / `SwitchRow` rhythm (72 dp without subtitle, 76 dp minimum
 * with subtitle, 12 dp gap, 1 dp bottom hairline) while allowing multi-line titles and
 * explanatory summaries to wrap without truncation.
 */
@Composable
private fun WrappingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
) {
    val minHeight = if (subtitle != null) 76.dp else 72.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeight)
            .bottomDivider()
            .vibeClickable(onClick = { onCheckedChange(!checked) }, role = Role.Switch)
            .padding(top = 14.dp, bottom = 14.dp + VibeTheme.dimens.divider),
        horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            VibeText(title, VibeTheme.type.body)
            if (subtitle != null) {
                VibeText(subtitle, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
            }
        }
        VibeSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = title,
        )
    }
}

/**
 * Non-interactive status row following `ListRow` rhythm while allowing multi-line status values.
 */
@Composable
private fun WrappingInfoRow(
    title: String,
    subtitle: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 76.dp)
            .bottomDivider()
            .padding(top = 14.dp, bottom = 14.dp + VibeTheme.dimens.divider),
        horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            VibeText(title, VibeTheme.type.body)
            VibeText(subtitle, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
        }
    }
}

/**
 * Explanatory footnote under a settings list (`S187`: 13 sp / 1.45 line-height at Muted,
 * 16 dp top padding), matching `SettingsFootnote` in `SettingsV5Parts.kt:254-274`.
 */
@Composable
private fun ScreenFootnote(text: String) {
    VibeText(
        text = text,
        style = vibeTextStyle(13.sp, lineHeight = 1.45.em),
        alpha = VibeAlpha.Muted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    )
}
