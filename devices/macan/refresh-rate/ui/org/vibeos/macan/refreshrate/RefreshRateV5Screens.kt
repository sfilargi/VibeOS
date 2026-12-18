/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.refreshrate

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme

/** Stock OxygenOS screen refresh-rate picker modes (`oplus_customize_screen_refresh_rate`). */
enum class RefreshRateMode {
    AUTO,
    STANDARD,
    HIGH,
}

/** Immutable UI state for `RefreshRateSettingsActivity` ("Screen refresh rate"). */
data class RefreshRateSettingsUiState(
    val title: String = "Screen refresh rate",
    val mode: RefreshRateMode = RefreshRateMode.AUTO,
    val forced60: Boolean = false,
    val autoTitle: String = "Auto select",
    val autoSummary: String =
        "Automatically select the best screen refresh rate to achieve a balance between battery usage and smoothness.",
    val standardTitle: String = "Standard",
    val standardSummary: String = "A maximum refresh rate of 60 Hz to conserve battery life",
    val highTitle: String = "High",
    val highSummary: String =
        "Uses a refresh rate up to 120 Hz for an optimal visual effect and a smooth experience. This may increase battery usage and cause the device to heat up. You can further specify the refresh rate for individual apps.",
    val supportedAppsTitle: String = "Supported apps",
    val footerText: String =
        "Dynamic refresh rate switching technology enables the display refresh rate to dynamically switch to lower refresh rates to save power and keep your system running smoothly.",
)

/** One supported app row in `AppRefreshRateActivity`. */
data class AppRefreshRateItem(
    val packageName: String,
    val label: String,
    val checked: Boolean,
    val icon: ImageBitmap? = null,
)

/** Explicit error state when `/my_product/etc/refresh_rate_config.xml` fails to load. */
data class AppRefreshRateErrorState(
    val title: String,
    val summary: String,
)

/** Immutable UI state for `AppRefreshRateActivity` ("Supported apps"). */
data class AppRefreshRateUiState(
    val title: String = "Supported apps",
    val resetActionLabel: String = "Restore to defaults",
    val resetDialogTitle: String = "Restore all apps' refresh rates to their default settings.",
    val confirmLabel: String = "Confirm",
    val cancelLabel: String = "Cancel",
    val loading: Boolean = false,
    val apps: List<AppRefreshRateItem> = emptyList(),
    val catalogError: AppRefreshRateErrorState? = null,
    val showResetDialog: Boolean = false,
)

/**
 * Settings › Display › Screen refresh rate (VibeOS v5 design, following `SetDisplayScreen`
 * in `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsScreens.kt:273`).
 */
@Composable
fun RefreshRateSettingsScreen(
    state: RefreshRateSettingsUiState,
    onBack: () -> Unit = {},
    onSelectMode: (RefreshRateMode) -> Unit = {},
    onOpenSupportedApps: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    val autoSelected = !state.forced60 && state.mode == RefreshRateMode.AUTO
    val standardSelected = state.forced60 || state.mode == RefreshRateMode.STANDARD
    val highSelected = !state.forced60 && state.mode == RefreshRateMode.HIGH
    val showSupportedApps = !state.forced60 && state.mode == RefreshRateMode.HIGH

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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
        ) {
            RefreshRateRadioRow(
                title = state.autoTitle,
                subtitle = state.autoSummary,
                selected = autoSelected,
                enabled = !state.forced60,
                onClick = { onSelectMode(RefreshRateMode.AUTO) },
            )
            RefreshRateRadioRow(
                title = state.standardTitle,
                subtitle = state.standardSummary,
                selected = standardSelected,
                enabled = !state.forced60,
                onClick = { onSelectMode(RefreshRateMode.STANDARD) },
            )
            RefreshRateRadioRow(
                title = state.highTitle,
                subtitle = state.highSummary,
                selected = highSelected,
                enabled = !state.forced60,
                onClick = { onSelectMode(RefreshRateMode.HIGH) },
            )
        }
        if (showSupportedApps) {
            RefreshRateActionRow(
                title = state.supportedAppsTitle,
                leading = { IconBadge(VibeIcons.Grid) },
                onClick = onOpenSupportedApps,
            )
        }
        RefreshRateFootnote(
            text = state.footerText,
            isWarning = state.forced60,
        )
    }
}

/**
 * Settings › Display › Screen refresh rate › Supported apps (VibeOS v5 design, following
 * `SetAppNotificationsScreen` in `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsV5DeviceScreens.kt:221`).
 */
@Composable
fun AppRefreshRateScreen(
    state: AppRefreshRateUiState,
    onBack: () -> Unit = {},
    onToggleApp: (String, Boolean) -> Unit = { _, _ -> },
    onRequestReset: () -> Unit = {},
    onConfirmReset: () -> Unit = {},
    onDismissReset: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = state.title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
                actions = {
                    if (state.catalogError == null) {
                        CircleIconButton(
                            icon = VibeIcons.RotateCcw,
                            contentDescription = state.resetActionLabel,
                            onClick = onRequestReset,
                        )
                    }
                },
            )
        },
        scrollState = scrollState,
        overlay = {
            if (state.showResetDialog) {
                RefreshRateConfirmDialogOverlay(
                    title = state.resetDialogTitle,
                    confirmLabel = state.confirmLabel,
                    cancelLabel = state.cancelLabel,
                    onConfirm = onConfirmReset,
                    onDismiss = onDismissReset,
                )
            }
        },
    ) {
        val error = state.catalogError
        if (error != null) {
            RefreshRateErrorCard(
                title = error.title,
                summary = error.summary,
            )
        } else if (!state.loading) {
            state.apps.forEach { app ->
                RefreshRateAppSwitchRow(
                    label = app.label,
                    icon = app.icon,
                    checked = app.checked,
                    onCheckedChange = { checked -> onToggleApp(app.packageName, checked) },
                )
            }
        }
    }
}
