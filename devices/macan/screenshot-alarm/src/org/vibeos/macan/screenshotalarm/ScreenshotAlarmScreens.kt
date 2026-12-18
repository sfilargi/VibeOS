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

/** Immutable UI state for [ScreenshotSettingsScreen]. */
data class ScreenshotSettingsUiState(
    val threeFingerSwipeDown: Boolean = true,
    val physicalKeysScreenshot: Boolean = true,
    val hideSystemBar: Boolean = false,
    val screenshotSound: Boolean = true,
    val notifyAppListeners: Boolean = true,
    val showPreviewWindow: Boolean = true,
    val recordPrivacyProtection: Boolean = false,
)

/** Immutable UI state for [PowerOffAlarmSettingsScreen]. */
data class PowerOffAlarmUiState(
    val enabled: Boolean = true,
    val statusText: String = "",
)

/**
 * Settings > System > Gestures > "Screenshot & screen recording"
 * (and stock `oplus.intent.action.SCREENSHOT_SETTINGS`).
 *
 * Mirrors VibeOS v5 Settings sub-screens (`SetGestures` / `SetKeyboard` in
 * `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsV5SystemScreens.kt`).
 */
@Composable
fun ScreenshotSettingsScreen(
    state: ScreenshotSettingsUiState,
    onBack: () -> Unit = {},
    onToggleThreeFingerSwipeDown: (Boolean) -> Unit = {},
    onTogglePhysicalKeysScreenshot: (Boolean) -> Unit = {},
    onToggleHideSystemBar: (Boolean) -> Unit = {},
    onToggleScreenshotSound: (Boolean) -> Unit = {},
    onToggleNotifyAppListeners: (Boolean) -> Unit = {},
    onToggleShowPreviewWindow: (Boolean) -> Unit = {},
    onToggleRecordPrivacyProtection: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = stringResource(R.string.screenshot_settings_title),
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SectionLabel(stringResource(R.string.setting_category_gestures), top = 8.dp)
        WrappingSwitchRow(
            title = stringResource(R.string.setting_three_fingers_title_capture),
            subtitle = stringResource(R.string.setting_three_fingers_summary),
            checked = state.threeFingerSwipeDown,
            onCheckedChange = onToggleThreeFingerSwipeDown,
        )
        WrappingSwitchRow(
            title = stringResource(R.string.setting_physical_keys_title),
            subtitle = stringResource(R.string.setting_physical_keys_summary),
            checked = state.physicalKeysScreenshot,
            onCheckedChange = onTogglePhysicalKeysScreenshot,
        )

        SectionLabel(stringResource(R.string.setting_category_privacy_and_notify))
        WrappingSwitchRow(
            title = stringResource(R.string.setting_title_hide_system_bar),
            checked = state.hideSystemBar,
            onCheckedChange = onToggleHideSystemBar,
        )
        WrappingSwitchRow(
            title = stringResource(R.string.setting_screenshot_prompt_sound),
            checked = state.screenshotSound,
            onCheckedChange = onToggleScreenshotSound,
        )
        WrappingSwitchRow(
            title = stringResource(R.string.settings_screenshot_detect_notify_title),
            subtitle = stringResource(R.string.settings_screenshot_detect_notify_summary),
            checked = state.notifyAppListeners,
            onCheckedChange = onToggleNotifyAppListeners,
        )

        SectionLabel(stringResource(R.string.setting_category_preview))
        WrappingSwitchRow(
            title = stringResource(R.string.setting_title_screenshot_preview),
            subtitle = stringResource(R.string.setting_sub_title_screenshot_preview),
            checked = state.showPreviewWindow,
            onCheckedChange = onToggleShowPreviewWindow,
        )

        SectionLabel(stringResource(R.string.setting_category_screen_recording))
        WrappingSwitchRow(
            title = stringResource(R.string.record_privacy_protection_title),
            subtitle = stringResource(R.string.record_privacy_protection_summary),
            checked = state.recordPrivacyProtection,
            onCheckedChange = onToggleRecordPrivacyProtection,
        )
    }
}

/**
 * Settings > System > "Power-off alarm".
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
