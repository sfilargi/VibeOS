/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme

/**
 * Native VibeOS v5 Device sub-screens (`v36-native-system`):
 * - `SetBatterySaverScreen` (AOSP `BatterySaverSettings` + `BatterySaverScheduleSettings`)
 * - `SetStorageTrashScreen` (AOSP `EmptyTrashFragment`)
 * - `SetNightLightScreen` (AOSP `NightDisplaySettings`)
 * - `SetScreenColorTempScreen` (AOSP `OplusScreenColorTemperatureFragment`)
 * - `SetScreenTimeoutScreen` (AOSP `ScreenTimeoutSettings`)
 * - `SetSystemNavigationScreen` (AOSP `SystemNavigationGestureSettings`)
 * - `SetPowerButtonHoldScreen` (AOSP `PowerMenuPreferenceController`)
 */

// ==================== 1. Battery Saver (`BatterySaverSettings`) ====================

/** Settings › Battery › Battery Saver (AOSP `BatterySaverSettings` + `BatterySaverScheduleSettings`). */
@Composable
fun SetBatterySaverScreen(
    state: BatterySaverUiState,
    onBack: () -> Unit = {},
    onToggleBatterySaver: (Boolean) -> Unit = {},
    onSelectScheduleMode: (SystemSettingsLogic.BatterySaverScheduleMode, Int) -> Unit = { _, _ -> },
    onTriggerLevelChange: (Int) -> Unit = {},
    onToggleStickyAutoDisable: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Battery Saver",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Use Battery Saver",
            subtitle = if (state.pluggedIn) {
                "Unavailable while charging"
            } else if (state.enabled) {
                "On"
            } else {
                "Off"
            },
            checked = state.enabled,
            enabled = !state.pluggedIn,
            onCheckedChange = onToggleBatterySaver,
            leading = { IconBadge(VibeIcons.Moon) },
        )

        SectionLabel("Set a schedule")
        SystemSettingsLogic.BatterySaverScheduleMode.entries.forEach { mode ->
            val selected = state.scheduleMode == mode
            val sub = if (mode == SystemSettingsLogic.BatterySaverScheduleMode.PERCENTAGE) {
                "Turn on automatically at ${state.triggerLevelPercent}%"
            } else {
                null
            }
            NetworkRadioRow(
                title = mode.label,
                subtitle = sub,
                selected = selected,
                onClick = { onSelectScheduleMode(mode, state.triggerLevelPercent) },
            )
        }
        if (state.scheduleMode == SystemSettingsLogic.BatterySaverScheduleMode.PERCENTAGE) {
            SettingsLevel(
                label = "Turn on at ${state.triggerLevelPercent}%",
                value = SystemSettingsLogic.batterySaverTriggerToSliderPercent(state.triggerLevelPercent),
                onValueChange = { pct ->
                    onTriggerLevelChange(SystemSettingsLogic.sliderPercentToBatterySaverTrigger(pct))
                },
            )
        }

        SectionLabel("Automatic shutoff")
        SettingsSwitchRow(
            title = "Turn off when charged",
            subtitle = "Battery Saver turns off when your phone charges above ${state.stickyAutoDisableLevel}%",
            checked = state.stickyAutoDisableEnabled,
            onCheckedChange = onToggleStickyAutoDisable,
        )

        SettingsFootnote(
            "To extend battery life, Battery Saver turns on dark theme and turns off or restricts " +
                "background activity, some visual effects, and other features.",
        )
    }
}

// ==================== 2. Storage Trash (`EmptyTrashFragment`) ====================

/** Settings › Storage › Trash (AOSP `EmptyTrashFragment` / `StorageItemPreferenceController`). */
@Composable
fun SetStorageTrashScreen(
    state: StorageTrashUiState,
    onBack: () -> Unit = {},
    onEmptyTrash: () -> Unit = {},
    onOpenExternalTrash: () -> Unit = {},
) {
    var confirmEmpty by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Trash",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleLarge,
                )
            },
        ) {
            SettingsSummary(
                value = state.formattedSize,
                caption = if (state.itemCount == 1) {
                    "1 item in trash"
                } else {
                    "${state.itemCount} items in trash"
                },
            )

            Spacer(Modifier.height(16.dp))
            NetworkPillButton(
                text = "Empty trash",
                onClick = { confirmEmpty = true },
                filled = true,
                enabled = state.trashBytes > 0L || state.itemCount > 0,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.canLaunchExternalTrash) {
                Spacer(Modifier.height(12.dp))
                ListRow(
                    title = "View trashed items",
                    subtitle = "Open in Files",
                    leading = { IconBadge(VibeIcons.Folder) },
                    onClick = onOpenExternalTrash,
                )
            }
            SettingsFootnote(
                "Items in trash are permanently deleted after 30 days. Emptying trash permanently " +
                    "deletes all trashed items now and cannot be undone.",
            )
        }

        if (confirmEmpty) {
            NetworkBottomSheet(
                title = "Empty trash?",
                body = "Permanently delete ${state.formattedSize} of trashed items? You can’t undo this action.",
                onDismiss = { confirmEmpty = false },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { confirmEmpty = false },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Delete",
                        onClick = {
                            confirmEmpty = false
                            onEmptyTrash()
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ==================== 3. Night Light (`NightDisplaySettings`) ====================

/** Settings › Display › Night Light (AOSP `NightDisplaySettings`). */
@Composable
fun SetNightLightScreen(
    state: NightLightUiState,
    onBack: () -> Unit = {},
    onToggleActivated: (Boolean) -> Unit = {},
    onSelectAutoMode: (Int) -> Unit = {},
    onSetCustomTime: (isStart: Boolean, hour: Int, minute: Int) -> Unit = { _, _, _ -> },
    onIntensityChange: (Int) -> Unit = {},
) {
    var editingTimeForStart by remember { mutableStateOf<Boolean?>(null) }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Night Light",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleLarge,
                )
            },
        ) {
            SettingsSwitchRow(
                title = "Use Night Light",
                subtitle = if (state.activated) "On" else "Off",
                checked = state.activated,
                onCheckedChange = onToggleActivated,
                leading = { IconBadge(VibeIcons.Sun) },
            )

            SectionLabel("Schedule")
            NetworkRadioRow(
                title = "None",
                selected = state.autoMode == SystemSettingsLogic.NIGHT_AUTO_DISABLED,
                onClick = { onSelectAutoMode(SystemSettingsLogic.NIGHT_AUTO_DISABLED) },
            )
            NetworkRadioRow(
                title = "Turns on at custom time",
                selected = state.autoMode == SystemSettingsLogic.NIGHT_AUTO_CUSTOM_TIME,
                onClick = { onSelectAutoMode(SystemSettingsLogic.NIGHT_AUTO_CUSTOM_TIME) },
            )
            NetworkRadioRow(
                title = "Turns on from sunset to sunrise",
                subtitle = if (!state.locationEnabled) "Turn on Location for accurate sunset and sunrise" else null,
                selected = state.autoMode == SystemSettingsLogic.NIGHT_AUTO_TWILIGHT,
                onClick = { onSelectAutoMode(SystemSettingsLogic.NIGHT_AUTO_TWILIGHT) },
            )

            if (state.autoMode == SystemSettingsLogic.NIGHT_AUTO_CUSTOM_TIME) {
                SectionLabel("Custom time")
                SettingsValueRow(
                    title = "Start time",
                    value = "%02d:%02d".format(state.startHour, state.startMinute),
                    onClick = { editingTimeForStart = true },
                )
                SettingsValueRow(
                    title = "End time",
                    value = "%02d:%02d".format(state.endHour, state.endMinute),
                    onClick = { editingTimeForStart = false },
                )
            }

            if (state.activated) {
                SectionLabel("Intensity")
                SettingsLevel(
                    label = "Intensity (${state.currentTempKelvin} K)",
                    value = state.intensityPercent,
                    onValueChange = onIntensityChange,
                )
            }

            SettingsFootnote(
                "Night Light tints your screen amber. This makes it easier to look at your screen " +
                    "or read in dim light, and may help you fall asleep more easily.",
            )
        }

        val isStart = editingTimeForStart
        if (isStart != null) {
            var hour by remember(isStart) {
                mutableIntStateOf(if (isStart) state.startHour else state.endHour)
            }
            var minute by remember(isStart) {
                mutableIntStateOf(if (isStart) state.startMinute else state.endMinute)
            }
            NetworkBottomSheet(
                title = if (isStart) "Start time" else "End time",
                onDismiss = { editingTimeForStart = null },
            ) {
                VibeText(
                    text = "%02d:%02d".format(hour, minute),
                    style = VibeTheme.type.displayMedium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NetworkPillButton(
                        text = "−1 hr",
                        onClick = { hour = (hour + 23) % 24 },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "+1 hr",
                        onClick = { hour = (hour + 1) % 24 },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "−15 m",
                        onClick = { minute = (minute + 45) % 60 },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "+15 m",
                        onClick = { minute = (minute + 15) % 60 },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { editingTimeForStart = null },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Save",
                        onClick = {
                            editingTimeForStart = null
                            onSetCustomTime(isStart, hour, minute)
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ==================== 4. Screen Color Temperature (`OplusScreenColorTemperatureFragment`) ====================

/** Settings › Display › Screen color temperature (AOSP patch 0004 `OplusScreenColorTemperatureFragment`). */
@Composable
fun SetScreenColorTempScreen(
    state: ScreenColorTempUiState,
    onBack: () -> Unit = {},
    onSelectPreset: (rgb: String, ballMode: Int) -> Unit = { _, _ -> },
    onSliderChange: (Int) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Screen color temperature",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (state.nightLightOn) {
            SettingsFootnote("Paused while Night Light is on. Turn off Night Light to adjust color temperature.")
        } else if (state.adaptiveToneOn) {
            SettingsFootnote("Paused while Adaptive tone is on. Turn off Adaptive tone to set color temperature manually.")
        }

        SectionLabel("Presets", top = 16.dp)
        NetworkRadioRow(
            title = "Cooler",
            selected = state.presetMode == SystemSettingsLogic.OPLUS_BALL_MODE_COOLER,
            enabled = state.controlsEnabled,
            onClick = {
                onSelectPreset(
                    SystemSettingsLogic.OPLUS_PRESET_COOLER_RGB,
                    SystemSettingsLogic.OPLUS_BALL_MODE_COOLER,
                )
            },
        )
        NetworkRadioRow(
            title = "Default",
            selected = state.presetMode == SystemSettingsLogic.OPLUS_BALL_MODE_DEFAULT,
            enabled = state.controlsEnabled,
            onClick = {
                onSelectPreset(
                    SystemSettingsLogic.OPLUS_PRESET_DEFAULT_RGB,
                    SystemSettingsLogic.OPLUS_BALL_MODE_DEFAULT,
                )
            },
        )
        NetworkRadioRow(
            title = "Warmer",
            selected = state.presetMode == SystemSettingsLogic.OPLUS_BALL_MODE_WARMER,
            enabled = state.controlsEnabled,
            onClick = {
                onSelectPreset(
                    SystemSettingsLogic.OPLUS_PRESET_WARMER_RGB,
                    SystemSettingsLogic.OPLUS_BALL_MODE_WARMER,
                )
            },
        )

        SectionLabel("Fine adjustment")
        if (state.controlsEnabled) {
            SettingsLevel(
                label = "Cooler to warmer",
                value = state.sliderPercent,
                onValueChange = onSliderChange,
            )
        } else {
            VibeText(
                text = "Fine adjustment unavailable while paused",
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

// ==================== 5. Screen Timeout (`ScreenTimeoutSettings`) ====================

/** Settings › Display › Screen timeout (AOSP `ScreenTimeoutSettings`). */
@Composable
fun SetScreenTimeoutScreen(
    state: ScreenTimeoutUiState,
    onBack: () -> Unit = {},
    onSelectTimeout: (Long) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Screen timeout",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SectionLabel("After inactivity", top = 8.dp)
        state.options.forEach { opt ->
            val allowed = opt.millis <= state.maxAdminTimeoutMs
            NetworkRadioRow(
                title = opt.label,
                subtitle = if (!allowed) "Disabled by administrator" else null,
                selected = state.currentTimeoutMs == opt.millis,
                enabled = allowed,
                onClick = { onSelectTimeout(opt.millis) },
            )
        }
    }
}

// ==================== 6. System Navigation (`SystemNavigationGestureSettings`) ====================

/** Settings › System › Gestures › Navigation mode (AOSP `SystemNavigationGestureSettings`). */
@Composable
fun SetSystemNavigationScreen(
    state: SystemNavigationUiState,
    onBack: () -> Unit = {},
    onSelectOverlay: (String) -> Unit = {},
    onSelectLeftSensitivity: (Float) -> Unit = {},
    onSelectRightSensitivity: (Float) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Navigation mode",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SectionLabel("System navigation", top = 8.dp)
        if (state.gestureAvailable) {
            NetworkRadioRow(
                title = "Gesture navigation",
                subtitle = "Swipe up from bottom to go home, swipe from left or right edge to go back",
                selected = state.currentMode == SystemSettingsLogic.NAV_MODE_GESTURAL,
                onClick = { onSelectOverlay(SystemSettingsLogic.OVERLAY_NAV_GESTURAL) },
            )
        }
        if (state.threeButtonAvailable) {
            NetworkRadioRow(
                title = "3-button navigation",
                subtitle = "Go back, home, and switch apps with buttons at the bottom of your screen",
                selected = state.currentMode == SystemSettingsLogic.NAV_MODE_THREE_BUTTON,
                onClick = { onSelectOverlay(SystemSettingsLogic.OVERLAY_NAV_THREE_BUTTON) },
            )
        }

        if (state.currentMode == SystemSettingsLogic.NAV_MODE_GESTURAL) {
            SectionLabel("Back sensitivity — Left edge")
            NetworkChipRow(
                items = SystemSettingsLogic.BACK_SENSITIVITY_LABELS.mapIndexed { idx, label ->
                    label to (idx == state.leftSensitivityIndex)
                },
                onSelect = { idx ->
                    onSelectLeftSensitivity(SystemSettingsLogic.BACK_SENSITIVITY_SCALES[idx])
                },
            )
            SectionLabel("Back sensitivity — Right edge")
            NetworkChipRow(
                items = SystemSettingsLogic.BACK_SENSITIVITY_LABELS.mapIndexed { idx, label ->
                    label to (idx == state.rightSensitivityIndex)
                },
                onSelect = { idx ->
                    onSelectRightSensitivity(SystemSettingsLogic.BACK_SENSITIVITY_SCALES[idx])
                },
            )
            SettingsFootnote("Higher sensitivity may conflict with app gestures along screen edges.")
        }
    }
}

// ==================== 7. Press & Hold Power Button (`PowerMenuPreferenceController`) ====================

/** Settings › System › Gestures › Press and hold power button (AOSP `PowerMenuPreferenceController`). */
@Composable
fun SetPowerButtonHoldScreen(
    state: PowerButtonHoldUiState,
    onBack: () -> Unit = {},
    onSelectBehavior: (Int) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Press and hold power button",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SectionLabel("Hold for power menu", top = 8.dp)
        NetworkRadioRow(
            title = "Power menu",
            subtitle = "Show power off, restart, and emergency options",
            selected = state.longPressBehavior != SystemSettingsLogic.POWER_LONG_PRESS_ASSISTANT,
            onClick = { onSelectBehavior(SystemSettingsLogic.POWER_LONG_PRESS_MENU) },
        )
        NetworkRadioRow(
            title = "Digital assistant",
            subtitle = "Launch the default digital assistant",
            selected = state.longPressBehavior == SystemSettingsLogic.POWER_LONG_PRESS_ASSISTANT,
            onClick = { onSelectBehavior(SystemSettingsLogic.POWER_LONG_PRESS_ASSISTANT) },
        )
    }
}
