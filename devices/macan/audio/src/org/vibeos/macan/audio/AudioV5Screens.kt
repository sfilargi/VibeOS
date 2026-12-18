/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.audio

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.Chip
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

/** Pure UI state for [AudioSettingsScreen] ("Audio features"). */
data class AudioSettingsUiState(
    val defaultVolumeIsRing: Boolean = false,
    val multiSoundsPlay: Boolean = false,
    val showVoiceIsolation: Boolean = true,
    val voiceIsolationEnabled: Boolean = false,
    val ringBtOnly: Boolean = false,
    val muteOnCall: Boolean = true,
    val thermalSafetyMode: Boolean = false,
)

/**
 * Settings > Sound & vibration > "Audio features" in VibeOS v5 (`RamsDesignSystem`, zero Material).
 *
 * Follows `SetSound` (`SettingsV5DeviceScreens.kt:496-571`), `SettingsHardwareScreen` chip groups
 * (`SettingsScreens.kt:962-976`), and `TouchSwitchRow` (`TouchV5Screens.kt:545-581`) so multi-line
 * policy explanations never clip or ellipsize.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioSettingsScreen(
    state: AudioSettingsUiState,
    onBack: () -> Unit = {},
    onSelectDefaultVolumeType: (Int) -> Unit = {},
    onToggleMultiSoundsPlay: (Boolean) -> Unit = {},
    onToggleVoiceIsolation: (Boolean) -> Unit = {},
    onToggleRingBtOnly: (Boolean) -> Unit = {},
    onToggleMuteOnCall: (Boolean) -> Unit = {},
    onToggleThermalSafetyMode: (Boolean) -> Unit = {},
) {
    val d = VibeTheme.dimens

    ListScreen(
        header = {
            ScreenHeader(
                title = stringResource(R.string.audio_features_title),
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SectionLabel(
            text = stringResource(R.string.default_volume_type_title),
            top = 8.dp,
        )
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(top = 4.dp, bottom = 16.dp + d.divider)
                .semantics { selectableGroup() },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Chip(
                text = stringResource(R.string.default_volume_media),
                selected = !state.defaultVolumeIsRing,
                onClick = { onSelectDefaultVolumeType(0) },
            )
            Chip(
                text = stringResource(R.string.default_volume_ring),
                selected = state.defaultVolumeIsRing,
                onClick = { onSelectDefaultVolumeType(1) },
            )
        }

        SectionLabel(
            text = stringResource(R.string.audio_section_playback_calls),
            top = 24.dp,
        )
        AudioSwitchRow(
            title = stringResource(R.string.multi_sounds_play_title),
            subtitle = stringResource(R.string.multi_sounds_play_summary),
            checked = state.multiSoundsPlay,
            onCheckedChange = onToggleMultiSoundsPlay,
        )
        if (state.showVoiceIsolation) {
            AudioSwitchRow(
                title = stringResource(R.string.voice_isolation_title),
                subtitle = stringResource(R.string.voice_isolation_summary),
                checked = state.voiceIsolationEnabled,
                onCheckedChange = onToggleVoiceIsolation,
            )
        }
        AudioSwitchRow(
            title = stringResource(R.string.ring_bt_only_title),
            subtitle = stringResource(R.string.ring_bt_only_summary),
            checked = state.ringBtOnly,
            onCheckedChange = onToggleRingBtOnly,
        )
        AudioSwitchRow(
            title = stringResource(R.string.mute_on_call_title),
            subtitle = stringResource(R.string.mute_on_call_summary),
            checked = state.muteOnCall,
            onCheckedChange = onToggleMuteOnCall,
        )

        SectionLabel(
            text = stringResource(R.string.audio_section_protection),
            top = 24.dp,
        )
        AudioSwitchRow(
            title = stringResource(R.string.thermal_safety_mode_title),
            subtitle = stringResource(R.string.thermal_safety_mode_summary),
            checked = state.thermalSafetyMode,
            onCheckedChange = onToggleThermalSafetyMode,
        )
    }
}

/**
 * Multi-line-capable VibeOS v5 switch row mirroring `ListRow` / `SwitchRow` (`Rows.kt:66-145`)
 * with `heightIn(min = 76.dp)` so full policy explanations wrap cleanly without ellipsizing.
 */
@Composable
private fun AudioSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val d = VibeTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .bottomDivider()
            .vibeClickable(onClick = { onCheckedChange(!checked) }, role = Role.Switch)
            .padding(top = 14.dp, bottom = 14.dp + d.divider),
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
            onCheckedChange = onCheckedChange,
            contentDescription = title,
        )
    }
}
