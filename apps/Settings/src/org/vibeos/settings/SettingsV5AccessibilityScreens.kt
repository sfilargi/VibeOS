/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme

/**
 * Native VibeOS v5 Accessibility sub-screens (`v36-native-system`):
 * - `SetColorMotionScreen` (AOSP `ColorAndMotionFragment`)
 * - `SetColorCorrectionScreen` (AOSP `ColorCorrectionScreen`)
 * - `SetColorInversionScreen` (AOSP `ColorInversionScreen`)
 * - `SetMagnificationScreen` (AOSP `MagnificationScreen`)
 * - `SetTimingControlsScreen` (AOSP `AccessibilityControlTimeoutPreferenceFragment` / `LongPressTimeoutPreference` / `AutoclickScreen`)
 * - `SetCaptionsScreen` (AOSP `CaptioningPropertiesFragment` / `CaptioningAppearanceFragment`)
 * - `SetAudioAdjustmentScreen` (AOSP `AudioAdjustmentScreen`)
 * - `SetAccessibilityShortcutsScreen` (AOSP `AccessibilityButtonFragment` / `ShortcutsSettingsFragment`)
 * - `SetAccessibilityServiceDetailScreen` (AOSP `A11yServiceScreen`)
 */

// ==================== 1. Color and motion (`ColorAndMotionFragment`) ====================

@Composable
fun SetColorMotionScreen(
    state: ColorMotionUiState,
    onBack: () -> Unit = {},
    onOpenColorCorrection: () -> Unit = {},
    onOpenColorInversion: () -> Unit = {},
    onToggleRemoveAnimations: (Boolean) -> Unit = {},
    onToggleDisableBlurs: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Color and motion",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (state.colorTransformSupported) {
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.Palette,
                    "Color correction",
                    state.colorCorrectionSummary,
                    onClick = onOpenColorCorrection,
                ),
            )
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.Eye,
                    "Color inversion",
                    if (state.colorInversionOn) "On" else "Off",
                    onClick = onOpenColorInversion,
                ),
            )
        }
        SectionLabel("Motion")
        SettingsSwitchRow(
            title = "Remove animations",
            subtitle = "Turn off screen transitions and motion effects",
            checked = state.removeAnimationsOn,
            onCheckedChange = onToggleRemoveAnimations,
        )
        SettingsSwitchRow(
            title = "Reduce blur effects",
            subtitle = "Turn off window-level blurs for readability",
            checked = state.disableWindowBlursOn,
            onCheckedChange = onToggleDisableBlurs,
        )
    }
}

// ==================== 2. Color correction (`ColorCorrectionScreen`) ====================

@Composable
fun SetColorCorrectionScreen(
    state: ColorCorrectionUiState,
    onBack: () -> Unit = {},
    onToggleEnabled: (Boolean) -> Unit = {},
    onSelectMode: (Int) -> Unit = {},
    onToggleShortcut: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Color correction",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Use color correction",
            checked = state.enabled,
            onCheckedChange = onToggleEnabled,
            leading = { IconBadge(VibeIcons.Palette) },
        )
        SectionLabel("Correction mode")
        SystemSettingsLogic.DALTONIZER_MODES.forEach { choice ->
            NetworkRadioRow(
                title = choice.label,
                subtitle = choice.subtitle,
                selected = state.mode == choice.value,
                onClick = { onSelectMode(choice.value) },
            )
        }
        SectionLabel("Shortcut")
        SettingsSwitchRow(
            title = "Color correction shortcut",
            subtitle = "Show floating accessibility shortcut",
            checked = state.shortcutEnabled,
            onCheckedChange = onToggleShortcut,
        )
        SettingsFootnote("Color correction helps your device compensate for color blindness.")
    }
}

// ==================== 3. Color inversion (`ColorInversionScreen`) ====================

@Composable
fun SetColorInversionScreen(
    state: ColorInversionUiState,
    onBack: () -> Unit = {},
    onToggleEnabled: (Boolean) -> Unit = {},
    onToggleShortcut: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Color inversion",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Use color inversion",
            checked = state.enabled,
            onCheckedChange = onToggleEnabled,
            leading = { IconBadge(VibeIcons.Eye) },
        )
        SettingsSwitchRow(
            title = "Color inversion shortcut",
            subtitle = "Show floating accessibility shortcut",
            checked = state.shortcutEnabled,
            onCheckedChange = onToggleShortcut,
        )
        SettingsFootnote(
            "Color inversion turns light screens dark and dark screens light. Colors change in " +
                "media and images.",
        )
    }
}

// ==================== 4. Magnification (`MagnificationScreen`) ====================

@Composable
fun SetMagnificationScreen(
    state: MagnificationUiState,
    onBack: () -> Unit = {},
    onToggleShortcut: (Boolean) -> Unit = {},
    onSelectMode: (Int) -> Unit = {},
    onToggleBool: (key: String, enabled: Boolean) -> Unit = { _, _ -> },
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Magnification",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Magnification shortcut",
            subtitle = "Quickly zoom in on the screen",
            checked = state.shortcutEnabled,
            onCheckedChange = onToggleShortcut,
            leading = { IconBadge(VibeIcons.Search) },
        )
        SectionLabel("Magnification type")
        SystemSettingsLogic.MAGNIFICATION_MODES.forEach { choice ->
            NetworkRadioRow(
                title = choice.label,
                selected = state.mode == choice.value,
                onClick = { onSelectMode(choice.value) },
            )
        }
        SectionLabel("Options")
        SettingsSwitchRow(
            title = "Keep on while switching apps",
            subtitle = "Magnification stays active when changing apps",
            checked = state.alwaysOnEnabled,
            onCheckedChange = {
                onToggleBool(Settings.Secure.ACCESSIBILITY_MAGNIFICATION_ALWAYS_ON_ENABLED, it)
            },
        )
        SettingsSwitchRow(
            title = "Magnify typing",
            subtitle = "Follow text as you type",
            checked = state.magnifyTypingOn,
            onCheckedChange = {
                onToggleBool(Settings.Secure.ACCESSIBILITY_MAGNIFICATION_FOLLOW_TYPING_ENABLED, it)
            },
        )
        SettingsSwitchRow(
            title = "Pan with one finger",
            subtitle = "Drag with one finger while magnified",
            checked = state.singleFingerPanningOn,
            onCheckedChange = {
                onToggleBool(Settings.Secure.ACCESSIBILITY_SINGLE_FINGER_PANNING_ENABLED, it)
            },
        )
        SettingsSwitchRow(
            title = "Allow diagonal scrolling",
            checked = state.allowDiagonalScrollingOn,
            onCheckedChange = {
                onToggleBool(Settings.Secure.ACCESSIBILITY_ALLOW_DIAGONAL_SCROLLING, it)
            },
        )
    }
}

// ==================== 5. Timing controls (`LongPressTimeoutPreference` / `ActionTimeout` / `Autoclick`) ====================

@Composable
fun SetTimingControlsScreen(
    state: TimingControlsUiState,
    onBack: () -> Unit = {},
    onSelectLongPress: (Int) -> Unit = {},
    onSelectActionTimeout: (Int) -> Unit = {},
    onUpdateAutoclick: (Boolean, Int) -> Unit = { _, _ -> },
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Timing controls",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SectionLabel("Touch and hold delay", top = 8.dp)
        SystemSettingsLogic.LONG_PRESS_OPTIONS.forEach { choice ->
            NetworkRadioRow(
                title = choice.label,
                selected = state.longPressTimeoutMs == choice.value,
                onClick = { onSelectLongPress(choice.value) },
            )
        }

        SectionLabel("Time to take action")
        SystemSettingsLogic.ACTION_TIMEOUT_OPTIONS.forEach { choice ->
            NetworkRadioRow(
                title = choice.label,
                selected = state.actionTimeoutMs == choice.value,
                onClick = { onSelectActionTimeout(choice.value) },
            )
        }
        SettingsFootnote(
            "Choose how long to show messages that ask you to take action, but are visible only " +
                "temporarily. Not all apps support this setting.",
        )

        SectionLabel("Autoclick (dwell timing)")
        SettingsSwitchRow(
            title = "Autoclick when mouse stops",
            subtitle = "Automatically click after the pointer stops moving",
            checked = state.autoclickEnabled,
            onCheckedChange = { on -> onUpdateAutoclick(on, state.autoclickDelayMs) },
        )
        if (state.autoclickEnabled) {
            SystemSettingsLogic.AUTOCLICK_DELAY_OPTIONS.forEach { choice ->
                NetworkRadioRow(
                    title = choice.label,
                    selected = state.autoclickDelayMs == choice.value,
                    onClick = { onUpdateAutoclick(true, choice.value) },
                )
            }
        }
    }
}

// ==================== 6. Caption preferences (`CaptioningPropertiesFragment`) ====================

@Composable
fun SetCaptionsScreen(
    state: CaptionsUiState,
    onBack: () -> Unit = {},
    onToggleEnabled: (Boolean) -> Unit = {},
    onSelectFontScale: (Float) -> Unit = {},
    onSelectPreset: (Int) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Caption preferences",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Show captions",
            subtitle = "Turn on captions in supported apps",
            checked = state.enabled,
            onCheckedChange = onToggleEnabled,
            leading = { IconBadge(VibeIcons.MessageText) },
        )

        SectionLabel("Text size")
        SystemSettingsLogic.CAPTION_FONT_SCALES.forEach { (scale, label) ->
            NetworkRadioRow(
                title = label,
                selected = kotlin.math.abs(state.fontScale - scale) < 0.05f,
                onClick = { onSelectFontScale(scale) },
            )
        }

        SectionLabel("Caption style")
        SystemSettingsLogic.CAPTION_PRESETS.forEach { preset ->
            NetworkRadioRow(
                title = preset.label,
                selected = state.preset == preset.value,
                onClick = { onSelectPreset(preset.value) },
            )
        }
        SettingsValueRow("Language", state.localeLabel)
        SettingsFootnote("Not all apps support these caption preferences.")
    }
}

// ==================== 7. Audio adjustment (`AudioAdjustmentScreen`) ====================

@Composable
fun SetAudioAdjustmentScreen(
    state: AudioAdjustmentUiState,
    onBack: () -> Unit = {},
    onToggleMono: (Boolean) -> Unit = {},
    onBalanceChange: (Float) -> Unit = {},
    onToggleAudioDescription: (Boolean) -> Unit = {},
    onToggleFlashNotifications: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Audio adjustment",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Mono audio",
            subtitle = "Combine channels when playing audio",
            checked = state.monoAudioOn,
            onCheckedChange = onToggleMono,
            leading = { IconBadge(VibeIcons.Volume) },
        )
        SettingsLevel(
            label = "Audio balance (${SystemSettingsLogic.formatAudioBalanceLabel(state.balance)})",
            value = SystemSettingsLogic.audioBalanceToSliderPercent(state.balance),
            onValueChange = { pct ->
                onBalanceChange(SystemSettingsLogic.sliderPercentToAudioBalance(pct))
            },
        )
        SectionLabel("Descriptions & alerts")
        SettingsSwitchRow(
            title = "Audio description",
            subtitle = "Hear a description of what’s happening on screen in supported media",
            checked = state.audioDescriptionOn,
            onCheckedChange = onToggleAudioDescription,
        )
        SettingsSwitchRow(
            title = "Flash notifications",
            subtitle = "Flash the screen when notifications arrive",
            checked = state.flashNotificationsOn,
            onCheckedChange = onToggleFlashNotifications,
        )
    }
}

// ==================== 8. Accessibility shortcuts (`AccessibilityButtonFragment`) ====================

@Composable
fun SetAccessibilityShortcutsScreen(
    state: AccessibilityShortcutsUiState,
    onBack: () -> Unit = {},
    onSelectButtonMode: (Int) -> Unit = {},
    onToggleFloatingLarge: (Boolean) -> Unit = {},
    onToggleFloatingFade: (Boolean) -> Unit = {},
    onOpacityChange: (Int) -> Unit = {},
    onToggleLockScreen: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Accessibility shortcuts",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SectionLabel("Accessibility button location", top = 8.dp)
        NetworkRadioRow(
            title = "Floating over other apps",
            selected = state.buttonMode == SystemSettingsLogic.A11Y_BUTTON_MODE_FLOATING,
            onClick = { onSelectButtonMode(SystemSettingsLogic.A11Y_BUTTON_MODE_FLOATING) },
        )
        NetworkRadioRow(
            title = "Navigation bar",
            selected = state.buttonMode == SystemSettingsLogic.A11Y_BUTTON_MODE_NAV_BAR,
            onClick = { onSelectButtonMode(SystemSettingsLogic.A11Y_BUTTON_MODE_NAV_BAR) },
        )
        NetworkRadioRow(
            title = "Gesture",
            subtitle = "Swipe up from bottom with two fingers",
            selected = state.buttonMode == SystemSettingsLogic.A11Y_BUTTON_MODE_GESTURE,
            onClick = { onSelectButtonMode(SystemSettingsLogic.A11Y_BUTTON_MODE_GESTURE) },
        )

        if (state.buttonMode == SystemSettingsLogic.A11Y_BUTTON_MODE_FLOATING) {
            SectionLabel("Floating button")
            SettingsSwitchRow(
                title = "Large button",
                checked = state.floatingSizeLarge,
                onCheckedChange = onToggleFloatingLarge,
            )
            SettingsSwitchRow(
                title = "Fade when not in use",
                checked = state.floatingFadeOn,
                onCheckedChange = onToggleFloatingFade,
            )
            if (state.floatingFadeOn) {
                SettingsLevel(
                    label = "Transparency when not in use (${state.floatingOpacityPercent}%)",
                    value = state.floatingOpacityPercent,
                    onValueChange = onOpacityChange,
                )
            }
        }

        SectionLabel("Lock screen")
        SettingsSwitchRow(
            title = "Allow from lock screen",
            subtitle = "Use volume-key shortcut from the lock screen",
            checked = state.allowOnLockScreen,
            onCheckedChange = onToggleLockScreen,
        )
    }
}

// ==================== 9. Installed Accessibility Service (`A11yServiceScreen`) ====================

@Composable
fun SetAccessibilityServiceDetailScreen(
    state: AccessibilityServiceDetailUiState,
    onBack: () -> Unit = {},
    onToggleEnabled: (Boolean) -> Unit = {},
    onToggleShortcut: (Boolean) -> Unit = {},
    onOpenServiceSettings: () -> Unit = {},
) {
    var confirmEnable by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = state.label.ifBlank { "Accessibility service" },
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                )
            },
        ) {
            SettingsSwitchRow(
                title = "Use ${state.label}",
                checked = state.enabled,
                onCheckedChange = { on ->
                    if (on && state.warningRequired) {
                        confirmEnable = true
                    } else {
                        onToggleEnabled(on)
                    }
                },
                leading = { IconBadge(VibeIcons.Accessibility) },
            )
            SettingsSwitchRow(
                title = "${state.label} shortcut",
                subtitle = "Toggle from the accessibility shortcut",
                checked = state.shortcutEnabled,
                onCheckedChange = onToggleShortcut,
            )
            if (!state.settingsActivityName.isNullOrBlank()) {
                ListRow(
                    title = "Settings",
                    subtitle = "Configure ${state.label}",
                    leading = { IconBadge(VibeIcons.Gear) },
                    onClick = onOpenServiceSettings,
                )
            }
            if (state.description.isNotBlank()) {
                SettingsFootnote(state.description)
            }
        }

        if (confirmEnable) {
            NetworkBottomSheet(
                title = "Allow ${state.label} to have full control of your device?",
                body = "Full control is appropriate for apps that help you with accessibility needs, " +
                    "but not for most apps. This service can view and control the screen and " +
                    "perform actions on your behalf.",
                onDismiss = { confirmEnable = false },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Deny",
                        onClick = { confirmEnable = false },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Allow",
                        onClick = {
                            confirmEnable = false
                            onToggleEnabled(true)
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
