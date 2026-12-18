/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.touch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Pure UI state for one custom drawn gesture slot (Draw ∧, Draw M, Draw W). */
data class CustomGestureSlotState(
    val gestureType: Int,
    val symbol: String,
    val title: String,
    val summary: String,
    val enabled: Boolean,
    val bound: Boolean,
    val boundDescription: String = "",
    val boundIsUnlock: Boolean = false,
    val unlockUsedByOther: Boolean = false,
)

/** Pure UI state for [ScreenOffGesturesScreen]. */
data class ScreenOffGesturesUiState(
    val oEnabled: Boolean = false,
    val vEnabled: Boolean = false,
    val musicEnabled: Boolean = false,
    val customSlots: List<CustomGestureSlotState> = emptyList(),
    val activeSheetGestureType: Int? = null,
    val noticeMessage: String? = null,
) {
    val activeSheetSlot: CustomGestureSlotState?
        get() = activeSheetGestureType?.let { type ->
            customSlots.firstOrNull { it.gestureType == type }
        }
}

/** One launchable app entry shown in [TouchAppPickerScreen]. */
data class TouchAppEntry(
    val label: String,
    val packageName: String,
    val className: String,
)

/** Pure UI state for [TouchModesScreen] ("Touch assist"). */
data class TouchModesUiState(
    val smartTouchSupported: Boolean = false,
    val membraneEnabled: Boolean = false,
    val bagEnabled: Boolean = false,
    val rainstormSupported: Boolean = false,
    val rainstormEnabled: Boolean = false,
    val underwaterMasterSupported: Boolean = false,
    val underwaterMasterEnabled: Boolean = false,
    val edgeMultiGearSupported: Boolean = false,
    val edgeMistouchLevel: Int = 2,
) {
    val hasAnyFeature: Boolean
        get() = smartTouchSupported ||
            rainstormSupported ||
            underwaterMasterSupported ||
            edgeMultiGearSupported
}

/**
 * Settings > System > Gestures > "Screen-off gestures" in VibeOS v5 (`RamsDesignSystem`,
 * zero Material). Follows `SetGestures` (`ListScreen` + `ScreenHeader` + `VibeSwitch` rows +
 * `SectionLabel`) and `PanelDialog` (`PanelParts.kt:135-184`) for the custom gesture action sheet.
 */
@Composable
fun ScreenOffGesturesScreen(
    state: ScreenOffGesturesUiState,
    onBack: () -> Unit = {},
    onToggleO: (Boolean) -> Unit = {},
    onToggleV: (Boolean) -> Unit = {},
    onToggleMusic: (Boolean) -> Unit = {},
    onOpenCustomSlot: (Int) -> Unit = {},
    onDismissSheet: () -> Unit = {},
    onTurnOffCustom: (Int) -> Unit = {},
    onTurnOnCustom: (Int) -> Unit = {},
    onBindUnlock: (Int) -> Unit = {},
    onUnlockAlreadyUsed: () -> Unit = {},
    onPickContact: (Int) -> Unit = {},
    onOpenAppPicker: (Int) -> Unit = {},
) {
    val sheetSlot = state.activeSheetSlot

    ListScreen(
        header = {
            ScreenHeader(
                title = stringResource(R.string.smart_apperceive_category_blank_screen),
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        overlay = {
            if (sheetSlot != null) {
                CustomGestureActionSheet(
                    slot = sheetSlot,
                    onDismiss = onDismissSheet,
                    onTurnOff = { onTurnOffCustom(sheetSlot.gestureType) },
                    onTurnOn = { onTurnOnCustom(sheetSlot.gestureType) },
                    onBindUnlock = { onBindUnlock(sheetSlot.gestureType) },
                    onUnlockAlreadyUsed = onUnlockAlreadyUsed,
                    onPickContact = { onPickContact(sheetSlot.gestureType) },
                    onOpenAppPicker = { onOpenAppPicker(sheetSlot.gestureType) },
                )
            }
        },
    ) {
        if (!state.noticeMessage.isNullOrBlank()) {
            VibeText(
                text = state.noticeMessage,
                style = VibeTheme.type.supporting,
                color = VibeTheme.colors.accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp),
            )
        }

        TouchSwitchRow(
            title = stringResource(R.string.blank_screen_camera_open_title),
            checked = state.oEnabled,
            onCheckedChange = onToggleO,
            leading = { IconBadge(VibeIcons.Camera) },
        )

        TouchSwitchRow(
            title = stringResource(R.string.blank_screen_flashlight_toggle_title),
            checked = state.vEnabled,
            onCheckedChange = onToggleV,
            leading = { IconBadge(VibeIcons.Flashlight) },
        )

        TouchSwitchRow(
            title = stringResource(R.string.smart_blank_screen_music_title),
            subtitle = stringResource(R.string.smart_blank_screen_music_summary_exp),
            checked = state.musicEnabled,
            onCheckedChange = onToggleMusic,
            leading = { IconBadge(VibeIcons.Music) },
        )

        SectionLabel(stringResource(R.string.more_black_gesture))

        state.customSlots.forEach { slot ->
            ListRow(
                title = slot.title,
                subtitle = slot.summary,
                leading = { InitialBadge(slot.symbol) },
                trailing = if (slot.enabled) {
                    { AccentDot() }
                } else {
                    null
                },
                onClick = { onOpenCustomSlot(slot.gestureType) },
            )
        }
    }
}

/**
 * VibeOS v5 modal action sheet for configuring a custom screen-off gesture (Draw ∧ / M / W).
 * Styled after handover `PanelDialog` (`PanelParts.kt:135-184`) and `PanelPickRow`
 * (`PanelParts.kt:191-216`): 32 dp rounded black card with 1.5 dp cream outline, 52 dp gesture
 * emblem, 28 sp ExtraLight title, 64 dp option rows, and an outlined Cancel pill.
 */
@Composable
fun CustomGestureActionSheet(
    slot: CustomGestureSlotState,
    onDismiss: () -> Unit,
    onTurnOff: () -> Unit,
    onTurnOn: () -> Unit,
    onBindUnlock: () -> Unit,
    onUnlockAlreadyUsed: () -> Unit,
    onPickContact: () -> Unit,
    onOpenAppPicker: () -> Unit,
) {
    val shape = RoundedCornerShape(32.dp)
    val borderInset = cssBorderInset()
    val dismissLabel = stringResource(android.R.string.cancel)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VibeTheme.colors.background.copy(alpha = 0.72f))
            .semantics { contentDescription = dismissLabel }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = 40.dp)
                .fillMaxWidth()
                .heightIn(max = 760.dp)
                .blackHalo(shape)
                .background(VibeTheme.colors.background, shape)
                .vibeOutline(shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .semantics { paneTitle = slot.title }
                .padding(
                    start = 20.dp + borderInset,
                    end = 20.dp + borderInset,
                    top = 24.dp + borderInset,
                    bottom = 20.dp + borderInset,
                )
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InitialBadge(
                    initial = slot.symbol,
                    size = 52.dp,
                    style = vibeTextStyle(22.sp, FontWeight.ExtraLight, 1.em),
                )
                VibeText(
                    text = slot.title,
                    style = vibeTextStyle(28.sp, FontWeight.ExtraLight),
                    modifier = Modifier.semantics { heading() },
                )
                VibeTextLine(
                    text = slot.summary,
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                )
            }

            if (slot.enabled) {
                ActionSheetRow(
                    icon = VibeIcons.Power,
                    label = stringResource(R.string.gesture_action_turn_off),
                    onClick = onTurnOff,
                )
            } else if (slot.bound && !(slot.boundIsUnlock && slot.unlockUsedByOther)) {
                ActionSheetRow(
                    icon = VibeIcons.Check,
                    label = stringResource(R.string.gesture_action_turn_on, slot.boundDescription),
                    live = true,
                    onClick = onTurnOn,
                )
            }

            if (slot.unlockUsedByOther) {
                ActionSheetRow(
                    icon = VibeIcons.Lock,
                    label = stringResource(R.string.system_unlock_and_used_tag),
                    muted = true,
                    onClick = onUnlockAlreadyUsed,
                )
            } else {
                ActionSheetRow(
                    icon = VibeIcons.LockOpen,
                    label = stringResource(R.string.system_unlock_tag),
                    live = slot.enabled && slot.boundIsUnlock,
                    onClick = onBindUnlock,
                )
            }

            ActionSheetRow(
                icon = VibeIcons.Phone,
                label = stringResource(R.string.communication_call_tag),
                onClick = onPickContact,
            )

            ActionSheetRow(
                icon = VibeIcons.Grid,
                label = stringResource(R.string.open_other_app_select_tag),
                onClick = onOpenAppPicker,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                PillButton(
                    text = dismissLabel,
                    onClick = onDismiss,
                )
            }
        }
    }
}

@Composable
private fun ActionSheetRow(
    icon: ImageVector,
    label: String,
    live: Boolean = false,
    muted: Boolean = false,
    onClick: () -> Unit,
) {
    ListRow(
        modifier = if (muted) Modifier.alpha(VibeAlpha.Placeholder) else Modifier,
        height = 64.dp,
        onClick = onClick,
        leading = { IconBadge(icon, size = 40.dp, iconSize = 16.dp) },
        trailing = if (live) {
            { AccentDot(size = 7.dp) }
        } else {
            null
        },
    ) {
        VibeTextLine(label, VibeTheme.type.bodyMedium)
    }
}

/**
 * Full-screen v5 app picker sub-screen for "Open an app" custom screen-off gesture binding.
 * Replaces the legacy AOSP `AlertDialog` list with a scrollable v5 `ListScreen`.
 */
@Composable
fun TouchAppPickerScreen(
    apps: List<TouchAppEntry>,
    loading: Boolean = false,
    onBack: () -> Unit = {},
    onSelectApp: (TouchAppEntry) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = stringResource(R.string.open_other_app_select_tag),
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (loading) {
            VibeText(
                text = stringResource(R.string.touch_loading_apps),
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 16.dp),
            )
        } else if (apps.isEmpty()) {
            VibeText(
                text = stringResource(R.string.action_app_not_found),
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 16.dp),
            )
        } else {
            apps.forEach { app ->
                val initial = app.label.trim().take(1).uppercase().ifEmpty { "?" }
                ListRow(
                    title = app.label,
                    height = 68.dp,
                    leading = { InitialBadge(initial, size = 40.dp) },
                    onClick = { onSelectApp(app) },
                )
            }
        }
    }
}

/**
 * Settings > System > Gestures > "Touch assist" (`TouchModesActivity`) in VibeOS v5.
 *
 * Kept disabled on macan via `TouchModes.ENABLE_*` and `android:enabled="false"` in the manifest,
 * matching stock OnePlus, while providing a complete v5 Compose UI for portability and tests.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TouchModesScreen(
    state: TouchModesUiState,
    onBack: () -> Unit = {},
    onToggleMembrane: (Boolean) -> Unit = {},
    onToggleBag: (Boolean) -> Unit = {},
    onToggleRainstorm: (Boolean) -> Unit = {},
    onToggleUnderwaterMaster: (Boolean) -> Unit = {},
    onSelectEdgeMistouchLevel: (Int) -> Unit = {},
) {
    val edgeLabels = listOf(
        stringResource(R.string.edge_prevent_mistouch_level_null),
        stringResource(R.string.edge_prevent_mistouch_level_weak),
        stringResource(R.string.edge_prevent_mistouch_level_default),
        stringResource(R.string.edge_prevent_mistouch_level_strong),
    )

    ListScreen(
        header = {
            ScreenHeader(
                title = stringResource(R.string.touch_mode),
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (state.smartTouchSupported) {
            TouchSwitchRow(
                title = stringResource(R.string.oplus_smart_touch_membrane),
                subtitle = stringResource(R.string.oplus_smart_touch_membrane_summary),
                checked = state.membraneEnabled,
                onCheckedChange = onToggleMembrane,
                leading = { IconBadge(VibeIcons.Shield) },
            )
            TouchSwitchRow(
                title = stringResource(R.string.oplus_smart_touch_bag),
                subtitle = stringResource(
                    if (state.bagEnabled) {
                        R.string.oplus_smart_touch_bag_auto_close
                    } else {
                        R.string.oplus_smart_touch_bag_summary
                    },
                ),
                checked = state.bagEnabled,
                onCheckedChange = onToggleBag,
                leading = { IconBadge(VibeIcons.Lock) },
            )
        }

        if (state.rainstormSupported) {
            TouchSwitchRow(
                title = stringResource(R.string.oplus_smart_touch_rainstorm_new),
                subtitle = stringResource(
                    if (state.rainstormEnabled) {
                        R.string.oplus_smart_touch_bag_auto_close
                    } else {
                        R.string.oplus_smart_touch_rainstorm_summary
                    },
                ),
                checked = state.rainstormEnabled,
                onCheckedChange = onToggleRainstorm,
                leading = { IconBadge(VibeIcons.CloudSun) },
            )
        }

        if (state.underwaterMasterSupported) {
            TouchSwitchRow(
                title = stringResource(R.string.underwater_camera_title),
                subtitle = if (state.underwaterMasterEnabled) {
                    stringResource(R.string.oplus_smart_touch_bag_auto_close)
                } else {
                    null
                },
                checked = state.underwaterMasterEnabled,
                onCheckedChange = onToggleUnderwaterMaster,
                leading = { IconBadge(VibeIcons.Camera) },
            )
        }

        if (state.edgeMultiGearSupported) {
            val activeLevel = state.edgeMistouchLevel.takeIf { it in 0..3 } ?: 2
            SectionLabel(
                text = stringResource(R.string.edge_prevent_mistouch_title),
                top = if (state.smartTouchSupported || state.rainstormSupported || state.underwaterMasterSupported) {
                    24.dp
                } else {
                    8.dp
                },
            )
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 16.dp)
                    .semantics { selectableGroup() },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                edgeLabels.forEachIndexed { level, label ->
                    Chip(
                        text = label,
                        selected = level == activeLevel,
                        onClick = { onSelectEdgeMistouchLevel(level) },
                    )
                }
            }
        }
    }
}

/**
 * Multi-line-capable VibeOS v5 switch row mirroring `ListRow` / `SwitchRow` (`Rows.kt:66-145`)
 * with `heightIn(min = ...)` so multi-line titles and full gesture explanations never clip or
 * ellipsize. Tapping either the row or the trailing [VibeSwitch] flips the state.
 */
@Composable
private fun TouchSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val d = VibeTheme.dimens
    val minHeight = if (subtitle != null) 76.dp else 72.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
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
