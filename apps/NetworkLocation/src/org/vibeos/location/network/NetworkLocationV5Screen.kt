/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.location.network

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Pure UI state for [NetworkLocationScreen]. */
data class NetworkLocationUiState(
    val enabled: Boolean = false,
)

/**
 * Settings > Location > Location services > "Wi-Fi & mobile network location"
 * rendered on the VibeOS v5 Compose design system (`RamsDesignSystem`, zero Material).
 *
 * Follows `SetLocation` (`SettingsV5SystemScreens.kt:163-213`, `SettingsV5Parts.kt:247-274`)
 * and `ClearVoiceScreen` (`ClearVoiceV5Screen.kt:55-147`): `ListScreen`, `ScreenHeader`,
 * multi-line `VibeSwitch` row with `IconBadge(VibeIcons.MapPin)`, and `S187` 13 sp / 1.45 em
 * muted privacy footnote.
 */
@Composable
fun NetworkLocationScreen(
    state: NetworkLocationUiState,
    onBack: () -> Unit = {},
    onToggleEnabled: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = stringResource(R.string.network_location_header_title),
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        NetworkLocationSwitchRow(
            title = stringResource(R.string.network_location_switch_title),
            subtitle = stringResource(R.string.network_location_switch_summary),
            checked = state.enabled,
            onCheckedChange = onToggleEnabled,
            leading = { IconBadge(VibeIcons.MapPin) },
        )

        VibeText(
            text = stringResource(R.string.network_location_privacy_footer),
            style = vibeTextStyle(13.sp, lineHeight = 1.45.em),
            alpha = VibeAlpha.Muted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        )
    }
}

/**
 * Multi-line-capable VibeOS v5 switch row mirroring `SwitchRow` (`Rows.kt:128-145`) with
 * `heightIn(min = 76.dp)` so the BeaconDB disclosure copy wraps cleanly without ellipsizing.
 */
@Composable
private fun NetworkLocationSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    leading: (@Composable () -> Unit)? = null,
) {
    val d = VibeTheme.dimens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .bottomDivider()
            .vibeClickable(onClick = { onCheckedChange(!checked) }, role = Role.Switch)
            .padding(top = 14.dp, bottom = 14.dp + d.divider),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            VibeText(title, VibeTheme.type.body)
            VibeText(subtitle, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
        }
        VibeSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = title,
        )
    }
}
