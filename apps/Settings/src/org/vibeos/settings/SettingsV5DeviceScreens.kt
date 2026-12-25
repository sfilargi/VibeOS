/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/**
 * Device & media VibeOS v5 Settings screens:
 * - `SetAppsScreen` (mockup SetApps)
 * - `SetNotificationsScreen` (mockup SetNotifications)
 * - `SetAppNotificationsScreen` (mockup SetAppNotifications)
 * - `SetBatteryScreen` (mockup SetBattery)
 * - `SetBatteryUsageScreen` (mockup SetBatteryUsage)
 * - `SetStorageScreen` (mockup SetStorage)
 * - `SetSoundScreen` (mockup SetSound)
 * - `SetDNDScreen` (mockup SetDND)
 * - `SetAccessibilityScreen` (mockup SetAccessibility)
 */

private fun appIconFor(label: String): ImageVector = when (label.lowercase()) {
    "messages" -> VibeIcons.Message
    "phone" -> VibeIcons.Phone
    "calendar" -> VibeIcons.Calendar
    "clock" -> VibeIcons.AlarmClock
    else -> VibeIcons.Grid
}

/** Settings › Apps (mockup SetApps). */
@Composable
fun SetAppsScreen(
    state: AppsState,
    onBack: () -> Unit = {},
    onOpenApp: (String) -> Unit = {},
    onSeeAllApps: () -> Unit = {},
    onOpenDefaultApps: () -> Unit = {},
    onOpenScreenTime: () -> Unit = {},
    onOpenUnusedApps: () -> Unit = {},
    onOpenBatteryUsage: () -> Unit = {},
    onOpenSpecialAccess: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Apps", nav = HeaderNav.back(onBack))
        },
    ) {
        SectionLabel("Recently opened", top = 8.dp)
        state.recentApps.forEach { app ->
            SettingsEntryRow(
                SettingsEntry(
                    appIconFor(app.label),
                    app.label,
                    app.subtitle,
                    onClick = { onOpenApp(app.packageName) },
                ),
            )
        }
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Grid,
                "See all ${state.totalInstalledCount} apps",
                onClick = onSeeAllApps,
            ),
        )

        SectionLabel("General")
        SettingsEntryRow(
            SettingsEntry(VibeIcons.Check, "Default apps", state.defaultAppsSummary, onClick = onOpenDefaultApps),
        )
        SettingsEntryRow(
            SettingsEntry(VibeIcons.Hourglass, "Screen time", state.screenTimeSummary, onClick = onOpenScreenTime),
        )
        SettingsEntryRow(
            SettingsEntry(VibeIcons.Archive, "Unused apps", state.unusedAppsSummary, onClick = onOpenUnusedApps),
        )
        SettingsEntryRow(
            SettingsEntry(VibeIcons.BatteryHalf, "App battery usage", onClick = onOpenBatteryUsage),
        )
        SettingsEntryRow(
            SettingsEntry(VibeIcons.Key, "Special app access", state.specialAccessSummary, onClick = onOpenSpecialAccess),
        )
    }
}

/** Settings › Notifications (mockup SetNotifications). */
@Composable
fun SetNotificationsScreen(
    state: NotificationsState,
    dndOn: Boolean,
    onBack: () -> Unit = {},
    onOpenAppNotifications: () -> Unit = {},
    onOpenNotificationHistory: () -> Unit = {},
    onOpenConversations: () -> Unit = {},
    onOpenBubbles: () -> Unit = {},
    onOpenLockScreenNotifications: () -> Unit = {},
    onToggleSensitive: (Boolean) -> Unit = {},
    onOpenDnd: () -> Unit = {},
    onToggleSnooze: (Boolean) -> Unit = {},
    onToggleDot: (Boolean) -> Unit = {},
    onToggleHideSilent: (Boolean) -> Unit = {},
    onToggleFlash: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Notifications", nav = HeaderNav.back(onBack))
        },
    ) {
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Grid,
                "App notifications",
                state.appNotificationCountSummary,
                onClick = onOpenAppNotifications,
            ),
        )
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Clock,
                "Notification history",
                "Show recent and snoozed notifications",
                onClick = onOpenNotificationHistory,
            ),
        )
        SectionLabel("Conversations")
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Message,
                "Conversations",
                state.conversationsSummary,
                onClick = onOpenConversations,
            ),
        )
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.MessageText,
                "Bubbles",
                state.bubblesSummary,
                onClick = onOpenBubbles,
            ),
        )
        SectionLabel("Privacy")
        SettingsValueRow(
            "Notifications on lock screen",
            state.lockScreenSummary,
            onClick = onOpenLockScreenNotifications,
        )
        SettingsSwitchRow(
            title = "Sensitive notifications",
            subtitle = "Show content when locked",
            checked = state.sensitiveOnLockScreen,
            onCheckedChange = onToggleSensitive,
        )
        SectionLabel("General")
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Moon,
                "Do Not Disturb",
                if (dndOn) "On" else "Off",
                onClick = onOpenDnd,
            ),
        )
        SettingsSwitchRow(
            title = "Allow notification snoozing",
            checked = state.allowSnoozing,
            onCheckedChange = onToggleSnooze,
        )
        SettingsSwitchRow(
            title = "Notification dot on app icon",
            checked = state.notificationDot,
            onCheckedChange = onToggleDot,
        )
        SettingsSwitchRow(
            title = "Hide silent notifications in status bar",
            checked = state.hideSilentInStatusBar,
            onCheckedChange = onToggleHideSilent,
        )
        SettingsSwitchRow(
            title = "Flash notifications",
            subtitle = "Flash the screen for notifications",
            checked = state.flashNotifications,
            onCheckedChange = onToggleFlash,
        )
    }
}

/** Settings › Notifications › App notifications (mockup SetAppNotifications). */
@Composable
fun SetAppNotificationsScreen(
    state: NotificationsState,
    onBack: () -> Unit = {},
    onOpenApp: (AppEntry) -> Unit = {},
    onToggleApp: (AppEntry, Boolean) -> Unit = { _, _ -> },
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "App notifications",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsFootnote("Turn notifications on or off for each app. Sorted by most recent.")
        state.appList.forEach { app ->
            ListRow(
                title = app.label,
                subtitle = app.subtitle.ifBlank { null },
                onClick = { onOpenApp(app) },
                trailing = {
                    SettingsSwitch(
                        checked = app.notificationsEnabled,
                        onCheckedChange = { on -> onToggleApp(app, on) },
                        contentDescription = app.label,
                        enabled = app.canToggleNotifications,
                    )
                },
            )
        }
    }
}

/** Settings › Battery (mockup SetBattery). */
@Composable
fun SetBatteryScreen(
    state: BatteryState,
    onBack: () -> Unit = {},
    onOpenBatteryUsage: () -> Unit = {},
    onOpenBatterySaver: () -> Unit = {},
    onToggleBatterySaver: (Boolean) -> Unit = {},
    onToggleAdaptiveBattery: (Boolean) -> Unit = {},
    onToggleBatteryPercentage: (Boolean) -> Unit = {},
    onToggleAdaptiveCharging: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Battery", nav = HeaderNav.back(onBack))
        },
    ) {
        SettingsSummary(
            value = "${state.percent}%",
            caption = state.caption,
        ) {
            BatteryBar((state.percent / 100f).coerceIn(0f, 1f))
        }
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.BatteryHalf,
                "Battery usage",
                state.usageSummary,
                onClick = onOpenBatteryUsage,
            ),
        )
        SettingsSwitchRow(
            title = "Battery Saver",
            subtitle = state.batterySaverSubtitle,
            checked = state.batterySaverOn,
            onCheckedChange = onToggleBatterySaver,
            onClick = onOpenBatterySaver,
            leading = { IconBadge(VibeIcons.Moon) },
        )
        SettingsSwitchRow(
            title = "Adaptive Battery",
            subtitle = "Limit battery for apps you don’t use often",
            checked = state.adaptiveBatteryOn,
            onCheckedChange = onToggleAdaptiveBattery,
            leading = { IconBadge(VibeIcons.Refresh) },
        )
        SettingsSwitchRow(
            title = "Battery percentage",
            subtitle = "Show in the status bar",
            checked = state.showPercentageInStatusBar,
            onCheckedChange = onToggleBatteryPercentage,
            leading = { IconBadge(VibeIcons.Info) },
        )
        if (state.showAdaptiveChargingRow) {
            SettingsSwitchRow(
                title = "Adaptive charging",
                subtitle = state.adaptiveChargingSubtitle,
                checked = state.adaptiveChargingOn,
                onCheckedChange = onToggleAdaptiveCharging,
                leading = { IconBadge(VibeIcons.Clock) },
            )
        }
    }
}

@Composable
private fun BatteryBar(fraction: Float) {
    val borderInset = cssBorderInset()
    Box(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .vibeOutline(RoundedCornerShape(14.dp))
            .padding(borderInset + 4.dp),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(VibeTheme.colors.content, RoundedCornerShape(10.dp)),
        )
    }
}

/** Bar scale matching mockup (18% fills 90% of track). */
private const val BatteryUsageBarScalePercent = 20f

/** Settings › Battery › Battery usage (mockup SetBatteryUsage). */
@Composable
fun SetBatteryUsageScreen(
    state: BatteryState,
    onBack: () -> Unit = {},
    onOpenSystemBatteryUsage: () -> Unit = {},
    onOpenAppBattery: (packageName: String, uid: Int) -> Unit = { _, _ -> },
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Battery usage",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSummary(value = "${state.percent}%", caption = state.usageCaption)
        SectionLabel("By app", top = 20.dp)
        if (state.usageEntries.isEmpty()) {
            SettingsFootnote("No per-app battery usage data recorded yet since last full charge.")
        } else {
            state.usageEntries.forEach { entry ->
                BatteryUsageRow(
                    share = entry,
                    onClick = entry.packageName?.let { pkg -> { onOpenAppBattery(pkg, entry.uid) } },
                )
            }
        }
        if (state.systemUsageEntries.isNotEmpty()) {
            SectionLabel("System")
            state.systemUsageEntries.forEach { entry ->
                BatteryUsageRow(share = entry, onClick = null)
            }
        }
    }
}

@Composable
private fun BatteryUsageRow(
    share: BatteryUsageEntry,
    onClick: (() -> Unit)? = null,
) {
    val d = VibeTheme.dimens
    val borderInset = cssBorderInset()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.vibeClickable(onClick = onClick) else Modifier)
            .bottomDivider()
            .padding(top = 14.dp, bottom = 14.dp + d.divider),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            VibeTextLine(share.name, VibeTheme.type.bodyMedium, Modifier.weight(1f))
            VibeTextLine(
                text = "${share.percent}%",
                style = vibeTextStyle(15.sp, tabularNumbers = true),
                alpha = VibeAlpha.Soft,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(12.dp)
                .vibeOutline(RoundedCornerShape(6.dp))
                .padding(borderInset + 4.dp)
                .clearAndSetSemantics {},
        ) {
            Box(
                Modifier
                    .fillMaxWidth((share.percent / BatteryUsageBarScalePercent).coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(VibeTheme.colors.content, RoundedCornerShape(2.dp)),
            )
        }
    }
}

/** Settings › Storage (mockup SetStorage). */
@Composable
fun SetStorageScreen(
    state: StorageState,
    onBack: () -> Unit = {},
    onOpenStorageManager: () -> Unit = {},
    onOpenCategory: (StorageCategoryEntry) -> Unit = { onOpenStorageManager() },
    onOpenTrash: () -> Unit = onOpenStorageManager,
    onOpenFreeUpSpace: () -> Unit = onOpenStorageManager,
    onToggleStorageManager: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Storage", nav = HeaderNav.back(onBack))
        },
    ) {
        SettingsSummary(value = "${state.usedGb} GB", caption = "used of ${state.totalGb} GB") {
            StorageBar(categories = state.categories, freeGb = state.freeGb)
        }
        state.categories.forEach {
            SettingsValueRow(
                title = it.name,
                value = it.sizeLabel ?: "${it.gigabytes} GB",
                onClick = { onOpenCategory(it) },
            )
        }
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Trash,
                "Trash",
                state.trashSummary,
                onClick = onOpenTrash,
            ),
        )
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Download,
                "Free up space",
                state.freeUpSpaceSummary,
                onClick = onOpenFreeUpSpace,
            ),
        )
        if (state.showStorageManagerRow) {
            SettingsSwitchRow(
                title = "Storage manager",
                subtitle = "Remove backed-up photos after 90 days",
                checked = state.storageManagerOn,
                onCheckedChange = onToggleStorageManager,
            )
        }
    }
}

@Composable
private fun StorageBar(categories: List<StorageCategoryEntry>, freeGb: Int) {
    val cream = VibeTheme.colors.content
    val nonZero = categories.filter { it.gigabytes > 0 }
    val totalGb = nonZero.sumOf { it.gigabytes } + freeGb.coerceAtLeast(0)
    if (totalGb <= 0) return
    val gap = 3.dp
    val borderInset = cssBorderInset()
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp)),
    ) {
        val count = nonZero.size + if (freeGb > 0) 1 else 0
        val totalGaps = gap * (count - 1).coerceAtLeast(0)
        // CSS Flexbox §9.2.3: border-box free segment with flex: N 1 0 has hypothetical
        // main size clamped to its horizontal borders (2 * borderInset) before distributing
        // remaining flex-grow space.
        val freeBase = if (freeGb > 0) borderInset * 2 else 0.dp
        val distributable = (maxWidth - totalGaps - freeBase).coerceAtLeast(0.dp)
        Row(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            nonZero.forEach { category ->
                Box(
                    Modifier
                        .width(distributable * (category.gigabytes.toFloat() / totalGb.toFloat()))
                        .fillMaxHeight()
                        .background(cream.copy(alpha = category.alpha)),
                )
            }
            if (freeGb > 0) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .vibeOutline(
                            RoundedCornerShape(
                                topStart = 0.dp,
                                bottomStart = 0.dp,
                                topEnd = 14.dp,
                                bottomEnd = 14.dp,
                            ),
                        ),
                )
            }
        }
    }
}

/** Settings › Sound and vibration (mockup SetSound). */
@Composable
fun SetSoundScreen(
    state: SoundState,
    dndOn: Boolean,
    onBack: () -> Unit = {},
    onMediaChange: (Int) -> Unit = {},
    onCallChange: (Int) -> Unit = {},
    onRingingChange: (Int) -> Unit = {},
    onAlarmsChange: (Int) -> Unit = {},
    onOpenDnd: () -> Unit = {},
    onOpenSoundPicker: () -> Unit = {},
    onOpenSoundTheme: () -> Unit = {},
    onPickRingtone: () -> Unit = onOpenSoundPicker,
    onPickNotificationSound: () -> Unit = onOpenSoundPicker,
    onPickAlarmSound: () -> Unit = onOpenSoundPicker,
    onVibrateToggle: (Boolean) -> Unit = {},
    onTouchFeedbackToggle: (Boolean) -> Unit = {},
    onHapticIntensityChange: (Int) -> Unit = {},
    onDialPadTonesToggle: (Boolean) -> Unit = {},
    onScreenLockSoundToggle: (Boolean) -> Unit = {},
    onChargingSoundsToggle: (Boolean) -> Unit = {},
    onTouchSoundsToggle: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Sound and vibration", nav = HeaderNav.back(onBack))
        },
    ) {
        SettingsLevel("Media volume", state.mediaPercent, onMediaChange)
        SettingsLevel("Call volume", state.callPercent, onCallChange)
        SettingsLevel("Ring and notification volume", state.ringingPercent, onRingingChange)
        SettingsLevel("Alarm volume", state.alarmsPercent, onAlarmsChange)

        SectionLabel("Sounds", top = 20.dp)
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Moon,
                "Do Not Disturb",
                if (dndOn) "On" else "Off",
                onClick = onOpenDnd,
            ),
        )
        SettingsValueRow("Sound theme", state.soundThemeName, onClick = onOpenSoundTheme)
        SettingsValueRow("Phone ringtone", state.phoneRingtoneName, onClick = onPickRingtone)
        SettingsValueRow("Default notification sound", state.notificationSoundName, onClick = onPickNotificationSound)
        SettingsValueRow("Default alarm sound", state.alarmSoundName, onClick = onPickAlarmSound)

        SectionLabel("Vibration")
        SettingsSwitchRow(
            title = "Vibrate for calls",
            subtitle = "Vibrate first, then ring gradually",
            checked = state.vibrateOn,
            onCheckedChange = onVibrateToggle,
        )
        SettingsSwitchRow(
            title = "Touch feedback",
            checked = state.touchFeedbackOn,
            onCheckedChange = onTouchFeedbackToggle,
        )
        if (state.showHapticIntensity) {
            SettingsLevel(
                label = "Haptic intensity (${AospHapticsContract.intensityLabel(state.hapticIntensity)})",
                value = AospHapticsContract.intensityToPercent(state.hapticIntensity),
                onValueChange = { pct ->
                    onHapticIntensityChange(AospHapticsContract.percentToIntensity(pct))
                },
            )
        }

        SectionLabel("Other sounds")
        SettingsSwitchRow(
            title = "Dial pad tones",
            checked = state.dialPadTonesOn,
            onCheckedChange = onDialPadTonesToggle,
        )
        SettingsSwitchRow(
            title = "Screen locking sound",
            checked = state.screenLockSoundOn,
            onCheckedChange = onScreenLockSoundToggle,
        )
        SettingsSwitchRow(
            title = "Charging sounds and vibration",
            checked = state.chargingSoundsOn,
            onCheckedChange = onChargingSoundsToggle,
        )
        SettingsSwitchRow(
            title = "Touch sounds",
            checked = state.keySoundsOn,
            onCheckedChange = onTouchSoundsToggle,
        )
    }
}

/**
 * Settings › Sound › Sound theme (SoundThemes.kt), like Samsung's System sound theme: one theme
 * on at a time; picking one applies it and plays its notification sound.
 */
@Composable
fun SetSoundThemeScreen(
    currentTheme: String,
    onBack: () -> Unit = {},
    onSelect: (SoundTheme) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Sound theme", nav = HeaderNav.back(onBack))
        },
    ) {
        SectionLabel("Themes", top = 8.dp)
        for (theme in SoundThemes.ALL) {
            NetworkRadioRow(
                title = theme.name,
                subtitle = theme.summary,
                selected = theme.name == currentTheme,
                onClick = { onSelect(theme) },
            )
        }
        SettingsFootnote(
            "A theme changes the touch, keyboard, charging and low battery sounds, and sets the " +
                "ringtone and notification sound shown under it. You can still pick other sounds.",
        )
    }
}

/** Settings › Sound › Do Not Disturb (mockup SetDND). */
@Composable
fun SetDNDScreen(
    dndOn: Boolean,
    state: NotificationsState,
    onBack: () -> Unit = {},
    onToggleDnd: (Boolean) -> Unit = {},
    onOpenPeople: () -> Unit = {},
    onOpenApps: () -> Unit = {},
    onOpenAlarms: () -> Unit = {},
    onOpenSchedules: () -> Unit = {},
    onOpenDuration: () -> Unit = {},
    onOpenDisplayOptions: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Do Not Disturb",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Do Not Disturb",
            subtitle = "Silence calls and notifications",
            checked = dndOn,
            onCheckedChange = onToggleDnd,
            leading = { IconBadge(VibeIcons.Moon) },
        )

        SectionLabel("What can interrupt")
        ListRow(
            title = "People",
            subtitle = state.dndPeopleSummary,
            leading = { IconBadge(VibeIcons.Users) },
            onClick = onOpenPeople,
        )
        ListRow(
            title = "Apps",
            subtitle = state.dndAppsSummary,
            leading = { IconBadge(VibeIcons.Grid) },
            onClick = onOpenApps,
        )
        ListRow(
            title = "Alarms and other interruptions",
            subtitle = state.dndAlarmsSummary,
            leading = { IconBadge(VibeIcons.AlarmClock) },
            onClick = onOpenAlarms,
        )

        SectionLabel("General")
        ListRow(
            title = "Schedules",
            subtitle = state.dndSchedulesSummary,
            leading = { IconBadge(VibeIcons.Clock) },
            onClick = onOpenSchedules,
        )
        SettingsValueRow("Duration for quick settings", state.dndDurationSummary, onClick = onOpenDuration)
        ListRow(
            title = "Display options for hidden notifications",
            subtitle = state.dndDisplayOptionsSummary,
            leading = { IconBadge(VibeIcons.Eye) },
            onClick = onOpenDisplayOptions,
        )
    }
}

/** Settings › Accessibility (mockup SetAccessibility). */
@Composable
fun SetAccessibilityScreen(
    state: AccessibilityState,
    onBack: () -> Unit = {},
    onOpenDisplayText: () -> Unit = {},
    onOpenSystemAccessibility: () -> Unit = {},
    onOpenColorMotion: () -> Unit = onOpenSystemAccessibility,
    onOpenMagnification: () -> Unit = onOpenSystemAccessibility,
    onOpenTimingControls: () -> Unit = onOpenSystemAccessibility,
    onOpenCaptions: () -> Unit = onOpenSystemAccessibility,
    onOpenShortcuts: () -> Unit = onOpenSystemAccessibility,
    onOpenAudioAdjustment: () -> Unit = onOpenSystemAccessibility,
    onOpenHearingAids: () -> Unit = onOpenSystemAccessibility,
    onOpenService: (String) -> Unit = { onOpenSystemAccessibility() },
    onToggleRemoveAnimations: (Boolean) -> Unit = {},
    onTogglePowerEndsCall: (Boolean) -> Unit = {},
    onToggleLiveCaption: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Accessibility", nav = HeaderNav.back(onBack))
        },
    ) {
        SectionLabel("Display", top = 8.dp)
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Type,
                "Display size and text",
                "Font size, bold text, high contrast",
                onClick = onOpenDisplayText,
            ),
        )
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Eye,
                "Color and motion",
                "Color correction, inversion, remove animations",
                onClick = onOpenColorMotion,
            ),
        )
        if (state.showExtendedNativeRows) {
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.Search,
                    "Magnification",
                    "Zoom in on the screen",
                    onClick = onOpenMagnification,
                ),
            )
        }
        SettingsSwitchRow(
            title = "Remove animations",
            checked = state.removeAnimationsOn,
            onCheckedChange = onToggleRemoveAnimations,
        )

        SectionLabel("Interaction")
        if (state.talkBackSummary != null) {
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.Volume,
                    "TalkBack",
                    state.talkBackSummary,
                    onClick = {
                        state.talkBackComponentId?.let(onOpenService) ?: onOpenSystemAccessibility()
                    },
                ),
            )
        }
        if (state.selectToSpeakSummary != null) {
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.Pointer,
                    "Select to Speak",
                    state.selectToSpeakSummary,
                    onClick = {
                        state.selectToSpeakComponentId?.let(onOpenService) ?: onOpenSystemAccessibility()
                    },
                ),
            )
        }
        if (state.switchAccessSummary != null) {
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.Pointer,
                    "Switch Access",
                    state.switchAccessSummary,
                    onClick = {
                        state.switchAccessComponentId?.let(onOpenService) ?: onOpenSystemAccessibility()
                    },
                ),
            )
        }
        state.installedServices.forEach { svc ->
            SettingsEntryRow(
                SettingsEntry(VibeIcons.Accessibility, svc.label, svc.summary, onClick = { onOpenService(svc.id) }),
            )
        }
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Clock,
                "Timing controls",
                "Touch and hold delay, time to take action",
                onClick = onOpenTimingControls,
            ),
        )
        SettingsSwitchRow(
            title = "Power button ends call",
            checked = state.powerEndsCallOn,
            onCheckedChange = onTogglePowerEndsCall,
        )
        if (state.showExtendedNativeRows) {
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.Sliders,
                    "Accessibility shortcuts",
                    "Button location and lock screen shortcut",
                    onClick = onOpenShortcuts,
                ),
            )
        }

        SectionLabel("Audio")
        if (state.showLiveCaptionRow) {
            SettingsSwitchRow(
                title = "Live Caption",
                subtitle = "Caption speech on this phone",
                checked = state.liveCaptionOn,
                onCheckedChange = onToggleLiveCaption,
            )
        }
        if (state.showExtendedNativeRows) {
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.MessageText,
                    "Caption preferences",
                    "Caption size and style",
                    onClick = onOpenCaptions,
                ),
            )
        }
        if (state.hearingAidsSummary != null) {
            SettingsEntryRow(
                SettingsEntry(VibeIcons.Headphones, "Hearing aids", state.hearingAidsSummary, onClick = onOpenHearingAids),
            )
        }
        SettingsValueRow("Audio adjustment", state.audioAdjustmentSummary, onClick = onOpenAudioAdjustment)
    }
}
