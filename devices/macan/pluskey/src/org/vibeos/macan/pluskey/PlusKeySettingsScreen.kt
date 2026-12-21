/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.pluskey

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** UI state for [PlusKeySettingsScreen]. */
data class PlusKeySettingsUiState(
    val action: String = PlusKeyLogic.ACTION_NOTHING,
    val cameraMode: String = Actions.MODE_PHOTO,
    val errorMessage: String? = null,
) {
    val cameraModeEnabled: Boolean
        get() = PlusKeyLogic.ACTION_CAMERA == action
}

internal data class PlusKeyActionOption(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val summaryRes: Int,
    val icon: ImageVector,
)

internal data class PlusKeyCameraModeOption(
    val id: String,
    @StringRes val labelRes: Int,
)

internal val PlusKeyActionOptions: List<PlusKeyActionOption> = listOf(
    PlusKeyActionOption(
        id = PlusKeyLogic.ACTION_RING_MODE,
        titleRes = R.string.action_ring_mode,
        summaryRes = R.string.summary_ring_mode,
        icon = VibeIcons.Volume,
    ),
    PlusKeyActionOption(
        id = PlusKeyLogic.ACTION_NO_DISTURB,
        titleRes = R.string.action_no_disturb,
        summaryRes = R.string.summary_no_disturb,
        icon = VibeIcons.Moon,
    ),
    PlusKeyActionOption(
        id = PlusKeyLogic.ACTION_CAMERA,
        titleRes = R.string.action_camera,
        summaryRes = R.string.summary_camera,
        icon = VibeIcons.Camera,
    ),
    PlusKeyActionOption(
        id = PlusKeyLogic.ACTION_FLASH_LIGHT,
        titleRes = R.string.action_flash_light,
        summaryRes = R.string.summary_flash_light,
        icon = VibeIcons.Flashlight,
    ),
    PlusKeyActionOption(
        id = PlusKeyLogic.ACTION_SCREEN_SHOT,
        titleRes = R.string.action_screenshot,
        summaryRes = R.string.summary_screenshot,
        icon = VibeIcons.Image,
    ),
    PlusKeyActionOption(
        id = PlusKeyLogic.ACTION_NOTHING,
        titleRes = R.string.action_nothing,
        summaryRes = R.string.summary_nothing,
        icon = VibeIcons.Ban,
    ),
)

internal val PlusKeyCameraModeOptions: List<PlusKeyCameraModeOption> = listOf(
    PlusKeyCameraModeOption(Actions.MODE_PHOTO, R.string.camera_photo),
    PlusKeyCameraModeOption(Actions.MODE_SELFIE, R.string.camera_selfie),
    PlusKeyCameraModeOption(Actions.MODE_VIDEO, R.string.camera_video),
)

private val FootnoteStyle = vibeTextStyle(13.sp, FontWeight.Light, 1.45.em)

/**
 * Settings > Plus Key screen built on the VibeOS v5 design system (`VibeDesignSystem`, zero
 * Material). Follows `SetGestures` / `SetNetwork` (`ListScreen` + `ScreenHeader` + `IconBadge`
 * `ListRow`), `PhoneDisplayOptions` (26 dp `RadioMark` with 10 dp orange `AccentDot`),
 * `SetLanguages` (`13 sp / 1.45 em` muted footnote), and `SettingsLockScreen` (`Chip` row for
 * the 3-way Camera mode picker).
 */
@Composable
fun PlusKeySettingsScreen(
    state: PlusKeySettingsUiState,
    onBack: () -> Unit = {},
    onSelectAction: (String) -> Unit = {},
    onSelectCameraMode: (String) -> Unit = {},
) {
    val activeOption = PlusKeyActionOptions.firstOrNull { it.id == state.action }
        ?: PlusKeyActionOptions.last()

    ListScreen(
        header = {
            ScreenHeader(
                title = stringResource(R.string.app_name),
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (!state.errorMessage.isNullOrBlank()) {
            VibeText(
                text = state.errorMessage,
                style = VibeTheme.type.supporting,
                color = VibeTheme.colors.accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp),
            )
        }

        SectionLabel(stringResource(R.string.pref_action_title), top = 8.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
        ) {
            PlusKeyActionOptions.forEach { option ->
                val selected = option.id == activeOption.id
                ListRow(
                    modifier = Modifier.selectable(
                        selected = selected,
                        role = Role.RadioButton,
                        onClick = { onSelectAction(option.id) },
                    ),
                    height = 72.dp,
                    leading = { IconBadge(option.icon) },
                    trailing = { PlusKeyRadioMark(selected = selected) },
                ) {
                    RowTitle(stringResource(option.titleRes))
                }
            }
        }

        VibeText(
            text = stringResource(activeOption.summaryRes),
            style = FootnoteStyle,
            alpha = VibeAlpha.Muted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        )

        val cameraEnabled = state.cameraModeEnabled
        val cameraAlpha = if (cameraEnabled) 1f else VibeAlpha.Placeholder
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = cameraAlpha },
        ) {
            SectionLabel(stringResource(R.string.pref_camera_mode_title), top = 28.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlusKeyCameraModeOptions.forEach { mode ->
                    val selected = mode.id == state.cameraMode
                    Chip(
                        text = stringResource(mode.labelRes),
                        selected = selected,
                        onClick = if (cameraEnabled) {
                            { onSelectCameraMode(mode.id) }
                        } else {
                            null
                        },
                        modifier = Modifier.semantics(mergeDescendants = true) {
                            if (!cameraEnabled) disabled()
                        },
                    )
                }
            }
        }
    }
}

/** 26 dp outlined circle holding a 10 dp orange [AccentDot] when selected (mockup PhoneDisplayOptions). */
@Composable
private fun PlusKeyRadioMark(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .vibeOutline(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) AccentDot(size = 10.dp)
    }
}
