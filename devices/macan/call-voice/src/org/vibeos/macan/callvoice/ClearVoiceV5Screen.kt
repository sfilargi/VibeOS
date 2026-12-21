/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.callvoice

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
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Pure UI state for [ClearVoiceScreen]. */
data class ClearVoiceUiState(
    val enabled: Boolean = false,
    val working: Boolean = false,
) {
    /** Whether Clear Voice is both enabled and actively filtering a live call. */
    val isActivelyWorking: Boolean
        get() = enabled && working
}

/**
 * Settings > Sound & vibration > "Clear Voice" and Settings > Privacy > "Clear Voice"
 * rendered on the VibeOS v5 Compose design system (`VibeDesignSystem`, zero Material).
 *
 * Follows `SetLocation` / `SetSound` (`ListScreen` + `ScreenHeader` + switch row +
 * `ListRow`/`RowValue` status + `S187` 13 sp / 1.45 em muted footnote).
 */
@Composable
fun ClearVoiceScreen(
    state: ClearVoiceUiState,
    onBack: () -> Unit = {},
    onToggleEnabled: (Boolean) -> Unit = {},
) {
    val statusText = when {
        state.isActivelyWorking -> stringResource(R.string.clear_voice_working)
        state.enabled -> stringResource(R.string.clear_voice_on)
        else -> stringResource(R.string.clear_voice_off)
    }

    ListScreen(
        header = {
            ScreenHeader(
                title = stringResource(R.string.clear_voice_title),
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        ClearVoiceSwitchRow(
            title = stringResource(R.string.clear_voice_title),
            subtitle = stringResource(R.string.clear_voice_summary),
            checked = state.enabled,
            onCheckedChange = onToggleEnabled,
            leading = { IconBadge(VibeIcons.Mic) },
        )

        ListRow(
            title = stringResource(R.string.clear_voice_status_title),
            onClick = null,
            trailing = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.isActivelyWorking) {
                        AccentDot()
                    }
                    RowValue(statusText)
                }
            },
        )

        VibeText(
            text = stringResource(R.string.clear_voice_description),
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
 * `heightIn(min = 76.dp)` so the stock summary copy wraps cleanly without ellipsizing.
 */
@Composable
private fun ClearVoiceSwitchRow(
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
