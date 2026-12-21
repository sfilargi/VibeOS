/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.LevelSlider
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Security, privacy, wellbeing, system, keyboard, languages, gestures, date/time, about,
 * and quick-settings VibeOS v5 screens:
 * - `SetSecurityScreen` (mockup SetSecurity)
 * - `SetLocationScreen` (mockup SetLocation)
 * - `SetSafetyScreen` (mockup SetSafety)
 * - `SetPasswordsScreen` (mockup SetPasswords)
 * - `SetWellbeingScreen` (mockup SetWellbeing)
 * - `SetSystemScreen` (mockup SetSystem)
 * - `SetLanguagesScreen` (mockup SetLanguages)
 * - `SetKeyboardScreen` (mockup SetKeyboard)
 * - `SetGesturesScreen` (mockup SetGestures)
 * - `SetDateTimeScreen` (mockup SetDateTime)
 * - `SetAboutScreen` (mockup SetAbout)
 * - `SettingsQuickScreen` (mockup Settings)
 */

/** Settings › Security and privacy (mockup SetSecurity). */
@Composable
fun SetSecurityScreen(
    state: SecurityState,
    onBack: () -> Unit = {},
    onOpenDeviceUnlock: () -> Unit = {},
    onOpenSecuritySettings: () -> Unit = {},
    onOpenSystemUpdates: () -> Unit = {},
    onOpenPrivacySettings: () -> Unit = {},
    onOpenPermissionManager: () -> Unit = onOpenPrivacySettings,
    onOpenPrivacyDashboard: () -> Unit = onOpenPrivacySettings,
    onToggleCameraAccess: (Boolean) -> Unit = {},
    onToggleMicAccess: (Boolean) -> Unit = {},
    onToggleShowClipboard: (Boolean) -> Unit = {},
    onToggleShowPasswords: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Security and privacy",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SettingsSummary(value = state.summaryTitle, caption = state.summaryCaption)

        SectionLabel("Security", top = 20.dp)
        ListRow(
            title = "Device unlock",
            subtitle = state.deviceUnlockSummary,
            leading = { IconBadge(VibeIcons.Lock) },
            onClick = onOpenDeviceUnlock,
        )
        if (state.findMyDeviceSummary != null) {
            ListRow(
                title = "Find My Device",
                subtitle = state.findMyDeviceSummary,
                leading = { IconBadge(VibeIcons.MapPin) },
                onClick = onOpenSecuritySettings,
            )
        }
        ListRow(
            title = "App security",
            subtitle = state.appSecuritySummary,
            leading = { IconBadge(VibeIcons.Shield) },
            onClick = onOpenSecuritySettings,
        )
        ListRow(
            title = "System updates",
            subtitle = state.systemUpdatesSummary,
            leading = { IconBadge(VibeIcons.Refresh) },
            onClick = onOpenSystemUpdates,
        )

        SectionLabel("Privacy")
        ListRow(
            title = "Permission manager",
            subtitle = "Camera, microphone, location",
            leading = { IconBadge(VibeIcons.Key) },
            onClick = onOpenPermissionManager,
        )
        ListRow(
            title = "Privacy dashboard",
            subtitle = "Which apps used permissions recently",
            leading = { IconBadge(VibeIcons.Eye) },
            onClick = onOpenPrivacyDashboard,
        )
        if (state.showSensorPrivacyToggles) {
            SettingsSwitchRow(
                title = "Camera access",
                subtitle = "For apps and services",
                checked = state.cameraAccessOn,
                onCheckedChange = onToggleCameraAccess,
            )
            SettingsSwitchRow(
                title = "Microphone access",
                subtitle = "For apps and services",
                checked = state.micAccessOn,
                onCheckedChange = onToggleMicAccess,
            )
        }
        SettingsSwitchRow(
            title = "Show clipboard access",
            subtitle = "When apps read copied text",
            checked = state.showClipboardAccessOn,
            onCheckedChange = onToggleShowClipboard,
        )
        SettingsSwitchRow(
            title = "Show passwords",
            subtitle = "Show characters briefly as you type",
            checked = state.showPasswordsOn,
            onCheckedChange = onToggleShowPasswords,
        )
    }
}

/** Settings › Location (mockup SetLocation). */
@Composable
fun SetLocationScreen(
    state: LocationState,
    onBack: () -> Unit = {},
    onToggleLocation: (Boolean) -> Unit = {},
    onOpenLocationSettings: () -> Unit = {},
    onOpenRecentAccess: () -> Unit = onOpenLocationSettings,
    onOpenRecentApp: (packageName: String, userId: Int) -> Unit = { _, _ -> onOpenRecentAccess() },
    onOpenLocationPermissions: () -> Unit = onOpenLocationSettings,
    onOpenLocationServices: () -> Unit = onOpenLocationSettings,
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Location",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Use location",
            checked = state.enabled,
            onCheckedChange = onToggleLocation,
            leading = { IconBadge(VibeIcons.MapPin) },
        )

        SectionLabel("Recent access", top = 20.dp)
        if (state.recentAppEntries.isNotEmpty()) {
            state.recentAppEntries.take(3).forEach { entry ->
                val icon = when (entry.label.lowercase()) {
                    "weather" -> VibeIcons.Sun
                    "camera" -> VibeIcons.Camera
                    else -> VibeIcons.MapPin
                }
                ListRow(
                    title = entry.label,
                    subtitle = entry.timeSummary,
                    leading = { IconBadge(icon) },
                    onClick = { onOpenRecentApp(entry.packageName, entry.userId) },
                )
            }
            ListRow(
                title = "See all",
                leading = { IconBadge(VibeIcons.Clock) },
                onClick = onOpenRecentAccess,
            )
        } else {
            state.recentApps.forEach { (app, time) ->
                val icon = when (app.lowercase()) {
                    "weather" -> VibeIcons.Sun
                    "camera" -> VibeIcons.Camera
                    else -> VibeIcons.MapPin
                }
                ListRow(
                    title = app,
                    subtitle = time,
                    leading = { IconBadge(icon) },
                    onClick = onOpenRecentAccess,
                )
            }
        }
        ListRow(
            title = "App location permissions",
            subtitle = state.permissionsSummary,
            leading = { IconBadge(VibeIcons.Key) },
            onClick = onOpenLocationPermissions,
        )
        ListRow(
            title = "Location services",
            subtitle = state.servicesSummary,
            leading = { IconBadge(VibeIcons.Gear) },
            onClick = onOpenLocationServices,
        )
        SettingsFootnote("Location may use GPS, Wi-Fi, mobile networks and sensors to estimate where this phone is.")
    }
}

/** Settings › Safety and emergency (mockup SetSafety). */
@Composable
fun SetSafetyScreen(
    state: SafetyState,
    onBack: () -> Unit = {},
    onOpenEmergencySos: () -> Unit = {},
    onOpenMedicalInfo: () -> Unit = {},
    onOpenEmergencyContacts: () -> Unit = {},
    onOpenWirelessAlerts: () -> Unit = {},
    onToggleEmergencyLocation: (Boolean) -> Unit = {},
    onToggleCrisisAlerts: (Boolean) -> Unit = {},
    onToggleCrashDetection: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Safety and emergency",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        ListRow(
            title = "Emergency SOS",
            subtitle = state.emergencySosSummary,
            leading = { IconBadge(VibeIcons.Siren) },
            onClick = onOpenEmergencySos,
        )
        if (state.medicalInfoSummary != null) {
            ListRow(
                title = "Medical information",
                subtitle = state.medicalInfoSummary,
                leading = { IconBadge(VibeIcons.File) },
                onClick = onOpenMedicalInfo,
            )
        }
        if (state.emergencyContactsSummary != null) {
            ListRow(
                title = "Emergency contacts",
                subtitle = state.emergencyContactsSummary,
                leading = { IconBadge(VibeIcons.Users) },
                onClick = onOpenEmergencyContacts,
            )
        }
        if (state.showEmergencyLocationRow) {
            SettingsSwitchRow(
                title = "Emergency Location Service",
                subtitle = "Send location to emergency services",
                checked = state.emergencyLocationOn,
                onCheckedChange = onToggleEmergencyLocation,
            )
        }
        if (state.showCrisisAlertsRow) {
            SettingsSwitchRow(
                title = "Crisis alerts",
                subtitle = "Natural disasters and public emergencies",
                checked = state.crisisAlertsOn,
                onCheckedChange = onToggleCrisisAlerts,
            )
        }
        if (state.wirelessAlertsSummary != null) {
            ListRow(
                title = "Wireless emergency alerts",
                subtitle = state.wirelessAlertsSummary,
                leading = { IconBadge(VibeIcons.Bell) },
                onClick = onOpenWirelessAlerts,
            )
        }
        if (state.showCrashDetectionRow) {
            SettingsSwitchRow(
                title = "Car crash detection",
                subtitle = "Call emergency services after a crash",
                checked = state.crashDetectionOn,
                onCheckedChange = onToggleCrashDetection,
                leading = { IconBadge(VibeIcons.Car) },
            )
        }
        if (state.safetyCheckSummary != null) {
            ListRow(
                title = "Safety check",
                subtitle = state.safetyCheckSummary,
                leading = { IconBadge(VibeIcons.Shield) },
                onClick = onOpenEmergencySos,
            )
        }
    }
}

/** Settings › Passwords and accounts (mockup SetPasswords). */
@Composable
fun SetPasswordsScreen(
    state: PasswordsState,
    onBack: () -> Unit = {},
    onOpenCredentialProviders: () -> Unit = {},
    onOpenAccountDetail: (accountName: String, accountType: String) -> Unit = { _, _ -> onOpenCredentialProviders() },
    onOpenAddAccount: () -> Unit = {},
    onToggleAutoSync: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Passwords and accounts",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        ListRow(
            title = "Password manager",
            subtitle = state.passwordManagerSummary,
            leading = { IconBadge(VibeIcons.Key) },
            onClick = onOpenCredentialProviders,
        )
        SettingsValueRow(
            title = "Autofill service",
            value = state.autofillServiceName,
            onClick = onOpenCredentialProviders,
        )

        SectionLabel("Accounts")
        state.accounts.forEachIndexed { idx, (accountType, accountName) ->
            ListRow(
                title = accountType,
                subtitle = accountName,
                leading = { IconBadge(if (idx == 0) VibeIcons.User else VibeIcons.Building) },
                onClick = { onOpenAccountDetail(accountName, accountType) },
            )
        }
        ListRow(
            title = "Add account",
            leading = { IconBadge(VibeIcons.Plus) },
            onClick = onOpenAddAccount,
        )
        SettingsSwitchRow(
            title = "Automatically sync app data",
            checked = state.autoSyncOn,
            onCheckedChange = onToggleAutoSync,
        )
    }
}

private val WellbeingFutureBarHeight = 4.dp
private const val WellbeingFutureBarAlpha = 0.3f

/** Settings › Digital wellbeing (mockup SetWellbeing). */
@Composable
fun SetWellbeingScreen(
    state: WellbeingState,
    dndOn: Boolean,
    onBack: () -> Unit = {},
    onOpenBedtime: () -> Unit = {},
    onOpenManageNotifications: () -> Unit = {},
    onOpenDnd: () -> Unit = {},
    onToggleShowIcon: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Digital wellbeing",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSummary(value = state.screenTimeValue, caption = state.screenTimeCaption) {
            if (state.week.isNotEmpty()) {
                WellbeingChart(state.week)
            }
        }

        val showDisconnectSection = state.showGmsWellbeingRows || state.bedtimeSummary != null
        if (showDisconnectSection) {
            SectionLabel("Ways to disconnect", top = 20.dp)
            if (state.showGmsWellbeingRows) {
                ListRow(
                    title = "Dashboard",
                    subtitle = "App timers and usage",
                    leading = { IconBadge(VibeIcons.Grid) },
                    onClick = {},
                )
            }
            if (state.bedtimeSummary != null) {
                ListRow(
                    title = "Bedtime mode",
                    subtitle = state.bedtimeSummary,
                    leading = { IconBadge(VibeIcons.Bed) },
                    onClick = onOpenBedtime,
                )
            }
            if (state.showGmsWellbeingRows) {
                ListRow(
                    title = "Focus mode",
                    subtitle = "Pause distracting apps",
                    leading = { IconBadge(VibeIcons.Hourglass) },
                    onClick = {},
                )
            }
        }

        SectionLabel("Reduce interruptions", top = if (showDisconnectSection) 28.dp else 20.dp)
        ListRow(
            title = "Manage notifications",
            leading = { IconBadge(VibeIcons.Bell) },
            onClick = onOpenManageNotifications,
        )
        ListRow(
            title = "Do Not Disturb",
            subtitle = if (dndOn) "On" else "Off",
            leading = { IconBadge(VibeIcons.Moon) },
            onClick = onOpenDnd,
        )
        if (state.showGmsWellbeingRows) {
            SettingsSwitchRow(
                title = "Show icon in the app list",
                checked = state.showIconInAppList,
                onCheckedChange = onToggleShowIcon,
            )
            ListRow(
                title = "Parental controls",
                subtitle = "Add content restrictions",
                leading = { IconBadge(VibeIcons.Users) },
                onClick = {},
            )
        }
    }
}

@Composable
private fun WellbeingChart(week: List<WellbeingDayEntry>) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, start = 4.dp, end = 4.dp)
            .height(132.dp)
            .clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        week.forEach { day ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(day.barHeightDp?.dp ?: WellbeingFutureBarHeight)
                        .alpha(if (day.barHeightDp == null) WellbeingFutureBarAlpha else 1f)
                        .vibeOutline(shape)
                        .then(if (day.today) Modifier.background(colors.content, shape) else Modifier),
                )
                VibeText(
                    text = day.label,
                    style = VibeTheme.type.caption,
                    alpha = if (day.today) 1f else VibeAlpha.Muted,
                )
            }
        }
    }
}

/** Settings › System (mockup SetSystem). */
@Composable
fun SetSystemScreen(
    languagesSubtitle: String,
    keyboardSubtitle: String,
    dateTimeSubtitle: String,
    system: SystemState,
    canErasePhone: Boolean,
    onBack: () -> Unit = {},
    onOpenLanguages: () -> Unit = {},
    onOpenKeyboard: () -> Unit = {},
    onOpenGestures: () -> Unit = {},
    onOpenDateTime: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenMultipleUsers: () -> Unit = {},
    onOpenSystemUpdate: () -> Unit = {},
    onOpenDeveloperOptions: () -> Unit = {},
    onOpenResetOptions: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "System",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        ListRow(
            title = "Languages",
            subtitle = languagesSubtitle,
            leading = { IconBadge(VibeIcons.Languages) },
            onClick = onOpenLanguages,
        )
        ListRow(
            title = "Keyboard",
            subtitle = keyboardSubtitle,
            leading = { IconBadge(VibeIcons.Type) },
            onClick = onOpenKeyboard,
        )
        ListRow(
            title = "Gestures",
            subtitle = "Quick tap, flip to silence, one-handed mode",
            leading = { IconBadge(VibeIcons.Pointer) },
            onClick = onOpenGestures,
        )
        ListRow(
            title = "Date and time",
            subtitle = dateTimeSubtitle,
            leading = { IconBadge(VibeIcons.Clock) },
            onClick = onOpenDateTime,
        )
        ListRow(
            title = "Backup",
            subtitle = system.backupSummary,
            leading = { IconBadge(VibeIcons.Refresh) },
            onClick = onOpenBackup,
        )
        if (system.multipleUsersSummary != null) {
            ListRow(
                title = "Multiple users",
                subtitle = system.multipleUsersSummary,
                leading = { IconBadge(VibeIcons.Users) },
                onClick = onOpenMultipleUsers,
            )
        }
        ListRow(
            title = "System update",
            subtitle = system.systemUpdateSummary,
            leading = { IconBadge(VibeIcons.Download) },
            onClick = onOpenSystemUpdate,
        )
        if (system.developerOptionsEnabled) {
            ListRow(
                title = "Developer options",
                subtitle = "Debugging, animation scales, hardware layers",
                leading = { IconBadge(VibeIcons.Sliders) },
                onClick = onOpenDeveloperOptions,
            )
        }
        if (canErasePhone) {
            ListRow(
                title = "Reset options",
                subtitle = "Reset network, apps or the whole phone",
                leading = { IconBadge(VibeIcons.Trash) },
                onClick = onOpenResetOptions,
            )
        }
    }
}

/** Settings › System › Languages (mockup SetLanguages). */
@Composable
fun SetLanguagesScreen(
    state: LanguagesState,
    onBack: () -> Unit = {},
    onOpenLocaleSettings: () -> Unit = {},
    onOpenSystemLanguages: () -> Unit = onOpenLocaleSettings,
    onAddLanguage: () -> Unit = onOpenLocaleSettings,
    onOpenAppLanguages: () -> Unit = onOpenLocaleSettings,
    onOpenVoiceInputSettings: () -> Unit = {},
    onOpenTtsSettings: () -> Unit = {},
    onOpenRegionalPreferences: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Languages",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SectionLabel("System languages", top = 8.dp)
        state.systemLanguages.forEachIndexed { i, language ->
            ListRow(
                title = language.name,
                subtitle = language.region,
                leading = { RankNumber(i + 1) },
                trailing = { DragHandle() },
                onClick = onOpenSystemLanguages,
            )
        }
        ListRow(
            title = "Add a language",
            leading = { IconBadge(VibeIcons.Plus) },
            onClick = onAddLanguage,
        )
        SettingsFootnote("Drag a language to change its order. Apps use the first one they support.")

        SectionLabel("Apps")
        ListRow(
            title = "App languages",
            subtitle = "Choose a language for each app",
            leading = { IconBadge(VibeIcons.Grid) },
            onClick = onOpenAppLanguages,
        )

        if (state.voiceInputSummary != null || state.ttsSummary != null) {
            SectionLabel("Speech")
            if (state.voiceInputSummary != null) {
                ListRow(
                    title = "Voice input",
                    subtitle = state.voiceInputSummary,
                    leading = { IconBadge(VibeIcons.Mic) },
                    onClick = onOpenVoiceInputSettings,
                )
            }
            if (state.ttsSummary != null) {
                ListRow(
                    title = "Text-to-speech output",
                    subtitle = state.ttsSummary,
                    leading = { IconBadge(VibeIcons.Volume) },
                    onClick = onOpenTtsSettings,
                )
            }
        }

        SectionLabel("Regional preferences")
        SettingsValueRow("Temperature", state.temperatureUnit, onClick = onOpenRegionalPreferences)
        SettingsValueRow("First day of week", state.firstDayOfWeek, onClick = onOpenRegionalPreferences)
        if (state.numbersFormat != null) {
            SettingsValueRow("Numbers", state.numbersFormat, onClick = onOpenRegionalPreferences)
        }
    }
}

@Composable
private fun RankNumber(rank: Int) {
    VibeText(
        text = rank.toString(),
        style = vibeTextStyle(22.sp, FontWeight.ExtraLight),
        alpha = VibeAlpha.Muted,
        modifier = Modifier.width(28.dp),
    )
}

@Composable
private fun DragHandle() {
    val bar = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) {
            Box(Modifier.size(width = 18.dp, height = 1.5.dp).background(bar))
        }
    }
}

/** Settings › System › Keyboard (mockup SetKeyboard, synced live with VibeKeyboard). */
@Composable
fun SetKeyboardScreen(
    state: KeyboardUiState,
    onBack: () -> Unit = {},
    onToggleEnglish: () -> Unit = {},
    onToggleGreek: () -> Unit = {},
    onOpenInputMethods: () -> Unit = {},
    onToggleNumberRow: (Boolean) -> Unit = {},
    onToggleEmojiInSymbols: (Boolean) -> Unit = {},
    onToggleKeyPopup: (Boolean) -> Unit = {},
    onToggleSoundOnKeypress: (Boolean) -> Unit = {},
    onToggleHapticOnKeypress: (Boolean) -> Unit = {},
    onToggleWordSuggestions: (Boolean) -> Unit = {},
    onToggleAutoCorrection: (Boolean) -> Unit = {},
    onToggleAutoCapitalization: (Boolean) -> Unit = {},
    onToggleDoubleSpacePeriod: (Boolean) -> Unit = {},
    onToggleGreekAccentKey: (Boolean) -> Unit = {},
    onToggleClipboardHistory: (Boolean) -> Unit = {},
    onToggleGlideTyping: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Keyboard",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SectionLabel("Languages", top = 8.dp)
        ListRow(
            title = "English (US)",
            subtitle = if (state.englishOn) "QWERTY" else "Off",
            leading = { IconBadge(VibeIcons.Globe) },
            onClick = onToggleEnglish,
        )
        ListRow(
            title = "Ελληνικά",
            subtitle = if (state.greekOn) "Greek" else "Off",
            leading = { IconBadge(VibeIcons.Globe) },
            onClick = onToggleGreek,
        )
        ListRow(
            title = "Add keyboard",
            leading = { IconBadge(VibeIcons.Plus) },
            onClick = onOpenInputMethods,
        )

        SectionLabel("Preferences")
        if (state.showExtendedMockupRows) {
            SettingsSwitchRow("Number row", state.numberRowOn, onToggleNumberRow)
            SettingsSwitchRow("Emoji in the symbols keyboard", state.emojiInSymbolsOn, onToggleEmojiInSymbols)
            SettingsSwitchRow("Show a larger key when pressed", state.keyPopupOn, onToggleKeyPopup)
            SettingsSwitchRow("Sound on keypress", state.soundOnKeypressOn, onToggleSoundOnKeypress)
        }
        SettingsSwitchRow("Haptic feedback on keypress", state.hapticOnKeypressOn, onToggleHapticOnKeypress)
        if (state.keyboardHeightLabel != null) {
            SettingsValueRow("Keyboard height", state.keyboardHeightLabel)
        }

        SectionLabel("Text correction")
        SettingsSwitchRow("Show suggestions", state.wordSuggestionsOn, onToggleWordSuggestions)
        if (state.showExtendedMockupRows) {
            SettingsSwitchRow("Auto-correction", state.autoCorrectionOn, onToggleAutoCorrection)
            SettingsSwitchRow("Auto-capitalization", state.autoCapitalizationOn, onToggleAutoCapitalization)
            SettingsSwitchRow("Double-space period", state.doubleSpacePeriodOn, onToggleDoubleSpacePeriod)
            SettingsSwitchRow(
                title = "Greek accent key",
                subtitle = "Tap ΄ then a vowel",
                checked = state.greekAccentKeyOn,
                onCheckedChange = onToggleGreekAccentKey,
            )
        }
        if (state.showClipboardHistoryRow) {
            SettingsSwitchRow(
                title = "Clipboard history",
                subtitle = SettingsLogic.clipboardHistoryStateText(state.clipboardHistoryOn),
                checked = state.clipboardHistoryOn,
                onCheckedChange = onToggleClipboardHistory,
            )
        }

        if (state.showExtendedMockupRows) {
            SectionLabel("Glide typing")
            SettingsSwitchRow(
                title = "Glide typing",
                subtitle = "Slide through letters to type",
                checked = state.glideTypingOn,
                onCheckedChange = onToggleGlideTyping,
            )
        }
    }
}

/** Settings › System › Gestures (mockup SetGestures). */
@Composable
fun SetGesturesScreen(
    state: GesturesState,
    onBack: () -> Unit = {},
    onToggleFlipToSilence: (Boolean) -> Unit = {},
    onToggleLiftToCheck: (Boolean) -> Unit = {},
    onToggleTapToCheck: (Boolean) -> Unit = {},
    onToggleQuickCamera: (Boolean) -> Unit = {},
    onToggleOneHanded: (Boolean) -> Unit = {},
    onToggleQuickTap: (Boolean) -> Unit = {},
    onOpenNavigationSettings: () -> Unit = {},
    onOpenPowerButtonHold: () -> Unit = onOpenNavigationSettings,
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Gestures",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (state.showFlipToSilenceRow) {
            SettingsSwitchRow(
                title = "Flip to silence",
                subtitle = "Turn the phone face down to silence it",
                checked = state.flipToSilenceOn,
                onCheckedChange = onToggleFlipToSilence,
            )
        }
        SettingsSwitchRow("Lift to check phone", state.liftToCheckOn, onToggleLiftToCheck)
        SettingsSwitchRow("Tap to check phone", state.tapToCheckOn, onToggleTapToCheck)
        SettingsSwitchRow(
            title = "Quickly open camera",
            subtitle = "Press the power button twice",
            checked = state.quickCameraOn,
            onCheckedChange = onToggleQuickCamera,
        )
        SettingsSwitchRow(
            title = "One-handed mode",
            subtitle = "Swipe down on the bottom edge",
            checked = state.oneHandedModeOn,
            onCheckedChange = onToggleOneHanded,
        )
        if (state.showQuickTapRow) {
            SettingsSwitchRow(
                title = "Quick tap",
                subtitle = "Tap the back of the phone twice to take a screenshot",
                checked = state.quickTapOn,
                onCheckedChange = onToggleQuickTap,
            )
        }
        SettingsValueRow("Navigation mode", state.navigationModeLabel, onClick = onOpenNavigationSettings)
        SettingsValueRow(
            title = "Press and hold power button",
            value = state.powerButtonHoldLabel,
            icon = VibeIcons.Power,
            onClick = onOpenPowerButtonHold,
        )
    }
}

private const val DateTimeTickMillis = 15_000L
private val DateTimeDateFormat = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
private val DateTime12Format = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val DateTime24Format = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

/** Settings › System › Date and time (mockup SetDateTime). */
@Composable
fun SetDateTimeScreen(
    state: DateTimeState,
    onBack: () -> Unit = {},
    onToggleAutoTime: (Boolean) -> Unit = {},
    onToggleAutoTimeZone: (Boolean) -> Unit = {},
    onOpenDateSettings: () -> Unit = {},
    onOpenManualDateTime: () -> Unit = onOpenDateSettings,
    onOpenTimeZonePicker: () -> Unit = onOpenDateSettings,
    onToggleLocaleDefault: (Boolean) -> Unit = {},
    onToggleUse24Hour: (Boolean) -> Unit = {},
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(DateTimeTickMillis)
            now = System.currentTimeMillis()
        }
    }
    val dateTime = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    val dateText = DateTimeDateFormat.format(dateTime)
    val timeText = (if (state.use24HourOn) DateTime24Format else DateTime12Format).format(dateTime)

    ListScreen(
        header = {
            ScreenHeader(
                title = "Date and time",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Set time automatically",
            subtitle = "Use network-provided time",
            checked = state.autoTimeOn,
            onCheckedChange = onToggleAutoTime,
        )
        SettingsValueRow("Date", dateText, onClick = onOpenManualDateTime)
        SettingsValueRow("Time", timeText, onClick = onOpenManualDateTime)

        SectionLabel("Time zone")
        SettingsSwitchRow(
            title = "Set time zone automatically",
            subtitle = "Use location",
            checked = state.autoTimeZoneOn,
            onCheckedChange = onToggleAutoTimeZone,
        )
        SettingsValueRow(
            title = "Time zone",
            subtitle = state.timeZoneSubtitle,
            value = state.timeZoneCity,
            onClick = onOpenTimeZonePicker,
        )

        SectionLabel("Time format")
        SettingsSwitchRow(
            title = "Use locale default",
            checked = state.localeDefaultOn,
            onCheckedChange = onToggleLocaleDefault,
        )
        SettingsSwitchRow(
            title = "Use 24-hour format",
            subtitle = "13:00",
            checked = state.use24HourOn,
            onCheckedChange = onToggleUse24Hour,
        )
    }
}

/** Settings › About phone (mockup SetAbout). */
@Composable
fun SetAboutScreen(
    state: AboutState,
    onBack: () -> Unit = {},
    onOpenEmergencyInfo: () -> Unit = {},
    onOpenLicences: () -> Unit = {},
    onBuildNumberTap: () -> Unit = {},
    onRenameDevice: (String) -> Unit = {},
    buildNumberHint: String? = null,
) {
    var editingName by remember { mutableStateOf(false) }
    var nameDraft by remember(state.deviceName) { mutableStateOf(state.deviceName) }
    var nameError by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "About phone",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleLarge,
                )
            },
        ) {
            SettingsSummary(
                value = state.deviceName,
                caption = "${state.modelName} · ${state.totalStorageGb} GB",
            )
            if (state.showProductionRows) {
                SettingsValueRow(
                    title = "Device name",
                    value = state.deviceName,
                    onClick = {
                        nameDraft = state.deviceName
                        nameError = null
                        editingName = true
                    },
                )
            }
            SettingsValueRow("Phone number", state.phoneNumber)
            ListRow(
                title = "Emergency information",
                subtitle = state.emergencySummary,
                leading = { IconBadge(VibeIcons.File) },
                onClick = onOpenEmergencyInfo,
            )
            ListRow(
                title = "Legal information",
                leading = { IconBadge(VibeIcons.File) },
                onClick = onOpenLicences,
            )

            SectionLabel("Device")
            SettingsValueRow("Model", state.modelName)
            SettingsValueRow("OS version", state.osVersion.ifEmpty { "Unknown" })
            SettingsValueRow("Android version", state.androidVersion)
            SettingsValueRow("Security update", state.securityPatch.ifEmpty { "Unknown" })
            SettingsValueRow(
                title = "Build number",
                value = state.buildNumber.ifEmpty { "Unknown" },
                subtitle = buildNumberHint,
                onClick = if (state.showProductionRows) onBuildNumberTap else { {} },
            )

            SectionLabel("Status")
            SettingsValueRow("IP address", state.ipAddress)
            SettingsValueRow("Wi-Fi MAC address", state.wifiMacAddress)
            SettingsValueRow("Up time", state.uptime)
        }

        if (editingName) {
            NetworkBottomSheet(
                title = "Device name",
                body = "Your device name is visible to apps on your phone, and to other devices when you connect via Bluetooth or Wi-Fi hotspot.",
                onDismiss = { editingName = false },
            ) {
                Column(
                    modifier = Modifier.imePadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val outline = VibeTheme.dimens.outline
                    val colors = VibeTheme.colors
                    BasicTextField(
                        value = nameDraft,
                        onValueChange = {
                            nameDraft = it
                            nameError = null
                        },
                        singleLine = true,
                        textStyle = VibeTheme.type.body.merge(color = colors.content),
                        cursorBrush = SolidColor(colors.content),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp + outline)
                            .bottomDivider(color = colors.content, width = outline)
                            .padding(bottom = outline)
                            .semantics { contentDescription = "Device name" },
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                                if (nameDraft.isEmpty()) {
                                    VibeTextLine("Device name", VibeTheme.type.body, alpha = VibeAlpha.Placeholder)
                                }
                                inner()
                            }
                        },
                    )
                    nameError?.let { err ->
                        VibeText(err, VibeTheme.type.supporting, color = VibeTheme.colors.accent)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        NetworkPillButton(
                            text = "Cancel",
                            onClick = { editingName = false },
                            modifier = Modifier.weight(1f),
                        )
                        NetworkPillButton(
                            text = "OK",
                            onClick = {
                                val err = DeveloperSettingsLogic.validateDeviceName(nameDraft)
                                if (err != null) {
                                    nameError = err
                                } else {
                                    editingName = false
                                    onRenameDevice(nameDraft.trim())
                                }
                            },
                            filled = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

private val QuickLinkValueStyle = vibeTextStyle(14.sp, FontWeight.Light, 18.sp, tabularNumbers = true)

/** Quick Settings draft layout (mockup Settings). */
@Composable
fun SettingsQuickScreen(
    state: SettingsUiState,
    onBack: () -> Unit = {},
    onBrightnessChange: (Int) -> Unit = {},
    onVolumeChange: (Int) -> Unit = {},
    onToggleWifi: (Boolean) -> Unit = {},
    onToggleBluetooth: (Boolean) -> Unit = {},
    onToggleFlightMode: (Boolean) -> Unit = {},
    onToggleDnd: (Boolean) -> Unit = {},
    onOpenRoute: (SettingsRoute) -> Unit = {},
) {
    val wifiSub = if (state.internet.wifiEnabled) {
        val ssid = state.internet.connectedSsid
        if (!ssid.isNullOrBlank()) "Connected · $ssid" else "On"
    } else {
        "Off"
    }
    val btSub = if (state.bluetooth.enabled) {
        val connected = state.bluetooth.pairedDevices.count { it.connected }
        if (connected > 0) "On · $connected connected" else "On · No devices"
    } else {
        "Off"
    }
    val links = listOf(
        Triple("Display", "", SettingsRoute.Display),
        Triple("Sound", "", SettingsRoute.Sound),
        Triple("Battery", "${state.battery.percent}%", SettingsRoute.Battery),
        Triple("Security", state.lock.pinSummary, SettingsRoute.Security),
        Triple("Storage", "${state.storage.usedGb} of ${state.storage.totalGb} GB", SettingsRoute.Storage),
        Triple("About", "", SettingsRoute.About),
    )

    ListScreen(
        header = { ScreenHeader("Settings", HeaderNav.back(onBack)) },
        topPadding = 124.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VibeText("Brightness", VibeTheme.type.bodySmall)
                LevelSlider(
                    value = state.display.brightnessPercent,
                    onValueChange = onBrightnessChange,
                    contentDescription = "Brightness",
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VibeText("Volume", VibeTheme.type.bodySmall)
                LevelSlider(
                    value = state.sound.mediaPercent,
                    onValueChange = onVolumeChange,
                    contentDescription = "Volume",
                )
            }
        }
        Spacer(Modifier.height(32.dp))
        val toggleHeight = 72.dp + VibeTheme.dimens.divider
        SettingsSwitchRow("Wi-Fi", state.internet.wifiEnabled, onToggleWifi, subtitle = wifiSub, height = toggleHeight)
        SettingsSwitchRow("Bluetooth", state.bluetooth.enabled, onToggleBluetooth, subtitle = btSub, height = toggleHeight)
        SettingsSwitchRow(
            title = "Airplane mode",
            subtitle = if (state.flightModeOn) "On" else "Off",
            checked = state.flightModeOn,
            onCheckedChange = onToggleFlightMode,
            height = toggleHeight,
        )
        SettingsSwitchRow(
            title = "Do not disturb",
            subtitle = if (state.silenceOn) "On" else "Off",
            checked = state.silenceOn,
            onCheckedChange = onToggleDnd,
            height = toggleHeight,
        )
        Spacer(Modifier.height(16.dp))
        links.forEach { (label, value, route) ->
            ListRow(
                height = 72.dp,
                onClick = { onOpenRoute(route) },
                trailing = {
                    VibeTextLine(value, QuickLinkValueStyle, alpha = VibeAlpha.Muted)
                    IconBadge(VibeIcons.ArrowRight, size = 40.dp)
                },
            ) {
                RowTitle(label)
            }
        }
    }
}
