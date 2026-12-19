/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

/** Navigation routes inside RamsSettings (VibeOS v5). */
sealed interface SettingsRoute {
    data object Main : SettingsRoute
    data object QuickSettings : SettingsRoute
    data object Network : SettingsRoute
    data object Internet : SettingsRoute
    data class WifiConnect(
        val ssid: String,
        val secured: Boolean,
        val securityTypes: List<Int> = emptyList(),
    ) : SettingsRoute
    data object Bluetooth : SettingsRoute
    data object Apps : SettingsRoute
    data object Notifications : SettingsRoute
    data object AppNotifications : SettingsRoute
    data class AppNotificationDetail(
        val packageName: String,
        val uid: Int = -1,
        val highlightChannelId: String? = null,
        val highlightConversationId: String? = null,
    ) : SettingsRoute
    data class ChannelNotificationDetail(
        val packageName: String,
        val uid: Int,
        val channelId: String,
        val conversationId: String? = null,
    ) : SettingsRoute
    data object NotificationHistory : SettingsRoute
    data object Conversations : SettingsRoute
    data object Bubbles : SettingsRoute
    data class AppBubblesDetail(
        val packageName: String,
        val uid: Int,
    ) : SettingsRoute
    data object LockScreenNotifications : SettingsRoute
    data object Battery : SettingsRoute
    data object BatteryUsage : SettingsRoute
    data object Storage : SettingsRoute
    data object Sound : SettingsRoute
    data object DND : SettingsRoute
    data object Display : SettingsRoute
    data object DisplayText : SettingsRoute
    data object Wallpaper : SettingsRoute
    data object Accessibility : SettingsRoute
    data object Security : SettingsRoute
    data object Lock : SettingsRoute
    data object Location : SettingsRoute
    data object Safety : SettingsRoute
    data object Passwords : SettingsRoute
    data object Wellbeing : SettingsRoute
    data object System : SettingsRoute
    data object Languages : SettingsRoute
    data object Keyboard : SettingsRoute
    data object Gestures : SettingsRoute
    data object DateTime : SettingsRoute
    data object About : SettingsRoute
    data object Hardware : SettingsRoute
    data object Erase : SettingsRoute
    data object Licences : SettingsRoute
    data object Search : SettingsRoute
}

data class WifiNetworkEntry(
    val ssid: String,
    val secured: Boolean,
    val connected: Boolean,
    val saved: Boolean,
    val levelDbm: Int,
    val securityTypes: List<Int> = emptyList(),
    val savedNetworkId: Int? = null,
    val strengthOverride: String? = null,
) {
    val authKind: WifiSecuritySupport.AuthKind
        get() = if (securityTypes.isNotEmpty()) {
            WifiSecuritySupport.classify(securityTypes)
        } else if (secured) {
            WifiSecuritySupport.AuthKind.PSK
        } else {
            WifiSecuritySupport.AuthKind.OPEN
        }

    val strengthLabel: String
        get() = strengthOverride ?: SettingsLogic.wifiSignalStrengthLabel(levelDbm)
}

data class BluetoothDeviceEntry(
    val address: String,
    val name: String,
    val paired: Boolean,
    val connected: Boolean,
    val subtitleOverride: String? = null,
    val kind: DeviceKind = DeviceKind.GENERIC,
) {
    enum class DeviceKind { HEADPHONES, WATCH, CAR, GENERIC }
}

data class AppEntry(
    val packageName: String,
    val label: String,
    val subtitle: String = "",
    val notificationsEnabled: Boolean = true,
    val uid: Int = -1,
    val canToggleNotifications: Boolean = true,
)

data class BatteryUsageEntry(
    val name: String,
    val percent: Int,
)

data class StorageCategoryEntry(
    val name: String,
    val gigabytes: Int,
    val alpha: Float,
)

data class LanguageEntry(
    val name: String,
    val region: String,
)

data class WellbeingDayEntry(
    val label: String,
    val barHeightDp: Int?,
    val today: Boolean = false,
)

data class DisplayState(
    val brightnessPercent: Int = 65,
    val autoBrightness: Boolean = false,
    val adaptiveToneOn: Boolean = true,
    val colorTemperatureSummary: String = "Default",
    val screenOffChoice: Int = 1,
    val textSizeChoice: Int = 0,
    val fontSizePercent: Int = 40,
    val displaySizePercent: Int = 50,
    val darkThemeOn: Boolean = true,
    val nightLightOn: Boolean = false,
    val lockScreenSummary: String = "Show all content",
    val tapToCheckOn: Boolean = true,
    val liftToCheckOn: Boolean = true,
    val autoRotateOn: Boolean = false,
    val smoothDisplayOn: Boolean = true,
    val boldTextOn: Boolean = false,
    val highContrastTextOn: Boolean = false,
    val outlineButtonsOn: Boolean = true,
    val showAutoBrightness: Boolean = true,
    val showOplusColorControls: Boolean = false,
)

data class SoundState(
    val ringingPercent: Int = 50,
    val mediaPercent: Int = 33,
    val callPercent: Int = 70,
    val alarmsPercent: Int = 70,
    val vibrateOn: Boolean = true,
    val touchFeedbackOn: Boolean = true,
    val dialPadTonesOn: Boolean = true,
    val screenLockSoundOn: Boolean = false,
    val chargingSoundsOn: Boolean = true,
    val keySoundsOn: Boolean = false,
    val phoneRingtoneName: String = "Default",
    val notificationSoundName: String = "Default",
    val alarmSoundName: String = "Default",
)

data class KeyboardUiState(
    val englishOn: Boolean = true,
    val greekOn: Boolean = true,
    val wordSuggestionsOn: Boolean = true,
    val clipboardHistoryOn: Boolean = false,
    val numberRowOn: Boolean = false,
    val emojiInSymbolsOn: Boolean = true,
    val keyPopupOn: Boolean = true,
    val soundOnKeypressOn: Boolean = false,
    val hapticOnKeypressOn: Boolean = true,
    val keyboardHeightLabel: String = "Normal",
    val autoCorrectionOn: Boolean = true,
    val autoCapitalizationOn: Boolean = true,
    val doubleSpacePeriodOn: Boolean = true,
    val greekAccentKeyOn: Boolean = true,
    val glideTypingOn: Boolean = true,
    val showClipboardHistoryRow: Boolean = true,
)

data class LockState(
    val lockAfterChoice: Int = 0,
    val pinSummary: String = "4 digits",
    val hasFingerprintHardware: Boolean = false,
    val fingerprintEnrolledCount: Int = 0,
    val showFingerprintRow: Boolean = true,
    val credentialProviderSummary: String = "Manage passkey and password services",
    val showPasswordsAndPasskeysRow: Boolean = true,
)

data class AboutState(
    val deviceName: String = "VibeOS",
    val modelName: String = "VibeOS",
    val osVersion: String = "",
    val phoneNumber: String = "No SIM",
    val androidVersion: String = "17",
    val securityPatch: String = "",
    val buildNumber: String = "",
    val ipAddress: String = "Unavailable",
    val wifiMacAddress: String = "Randomized",
    val uptime: String = "00:00:00",
    val totalStorageGb: Int = 128,
    val emergencySummary: String = "Not set up",
    val softwareVersion: String = "VibeOS",
    val aboutRowSummary: String = "VibeOS",
    val storageSummary: String = "Unknown",
    val batterySummary: String = "Unknown",
    val showProductionRows: Boolean = true,
    val canErasePhone: Boolean = true,
)

data class InternetState(
    val wifiEnabled: Boolean = false,
    val connectedSsid: String? = null,
    val wifiNetworks: List<WifiNetworkEntry> = emptyList(),
    val savedNetworkCount: Int = 0,
    val wifiScanning: Boolean = false,
    val mobileDataEnabled: Boolean = false,
    val simSummary: String = "No SIM",
    val carrierDetail: String = "No SIM",
    val hotspotSummary: String = "Off",
    val dataSaverSummary: String = "Off",
    val vpnSummary: String = "None",
    val privateDnsSummary: String = "Automatic",
    val hasEsimManager: Boolean = false,
    val hasEsimSwitch: Boolean = false,
    val esimSlotSummary: String = "eSIM active on slot 2",
    val wifiError: String? = null,
    val showProductionMobileRows: Boolean = true,
)

data class BluetoothState(
    val enabled: Boolean = false,
    val discovering: Boolean = false,
    val pairedDevices: List<BluetoothDeviceEntry> = emptyList(),
    val availableDevices: List<BluetoothDeviceEntry> = emptyList(),
    val nfcEnabled: Boolean = false,
    val castSummary: String = "Not connected",
    val printingSummary: String = "No print services",
    val quickShareSummary: String = "Unavailable",
)

data class AppsState(
    val recentApps: List<AppEntry> = emptyList(),
    val totalInstalledCount: Int = 0,
    val defaultAppsSummary: String = "Phone, messages, browser",
    val screenTimeSummary: String = "Not available",
    val unusedAppsSummary: String = "None",
    val specialAccessSummary: String = "Manage special access",
)

data class NotificationsState(
    val appNotificationCountSummary: String = "Manage app notifications",
    val conversationsSummary: String = "No priority conversations",
    val bubblesSummary: String = "Off",
    val lockScreenSummary: String = "Show all",
    val sensitiveOnLockScreen: Boolean = false,
    val allowSnoozing: Boolean = true,
    val notificationDot: Boolean = true,
    val hideSilentInStatusBar: Boolean = false,
    val flashNotifications: Boolean = false,
    val dndPeopleSummary: String = "Manage exceptions",
    val dndAppsSummary: String = "Manage exceptions",
    val dndAlarmsSummary: String = "Alarms, media",
    val dndSchedulesSummary: String = "None",
    val dndDurationSummary: String = "Until you turn off",
    val dndDisplayOptionsSummary: String = "No sound from notifications",
    val appList: List<AppEntry> = emptyList(),
)

data class BatteryState(
    val percent: Int = 82,
    val charging: Boolean = false,
    val caption: String = "Battery status",
    val usageSummary: String = "View app battery usage",
    val usageCaption: String = "Battery usage",
    val batterySaverOn: Boolean = false,
    val adaptiveBatteryOn: Boolean = true,
    val showPercentageInStatusBar: Boolean = true,
    val adaptiveChargingOn: Boolean = true,
    val usageEntries: List<BatteryUsageEntry> = emptyList(),
)

data class StorageState(
    val usedGb: Int = 0,
    val totalGb: Int = 128,
    val freeGb: Int = 128,
    val usedPercent: Int = 0,
    val categories: List<StorageCategoryEntry> = emptyList(),
    val trashSummary: String = "Empty",
    val freeUpSpaceSummary: String = "Remove downloads, duplicates and unused apps",
    val storageManagerOn: Boolean = false,
)

data class SecurityState(
    val summaryTitle: String = "Protected",
    val summaryCaption: String = "Screen lock active",
    val deviceUnlockSummary: String = "PIN and fingerprint",
    val findMyDeviceSummary: String = "Off",
    val appSecuritySummary: String = "Verify installed apps",
    val systemUpdatesSummary: String = "",
    val cameraAccessOn: Boolean = true,
    val micAccessOn: Boolean = true,
    val showClipboardAccessOn: Boolean = true,
    val showPasswordsOn: Boolean = false,
)

data class LocationState(
    val enabled: Boolean = true,
    val recentSummary: String = "Off",
    val recentApps: List<Pair<String, String>> = emptyList(),
    val permissionsSummary: String = "Manage app permissions",
    val servicesSummary: String = "Wi-Fi and Bluetooth scanning",
)

data class SafetyState(
    val emergencySosSummary: String = "Press the power button 5 times",
    val medicalInfoSummary: String = "Allergies, medications, blood type",
    val emergencyContactsSummary: String = "Not set",
    val emergencyLocationOn: Boolean = true,
    val crisisAlertsOn: Boolean = true,
    val wirelessAlertsSummary: String = "Extreme threats, AMBER alerts",
    val crashDetectionOn: Boolean = false,
    val safetyCheckSummary: String = "Check in with contacts while out",
)

data class PasswordsState(
    val passwordManagerSummary: String = "Manage passkey and password services",
    val autofillServiceName: String = "None",
    val accounts: List<Pair<String, String>> = emptyList(),
    val autoSyncOn: Boolean = true,
)

data class WellbeingState(
    val screenTimeValue: String = "—",
    val screenTimeCaption: String = "Screen time not tracked",
    val week: List<WellbeingDayEntry> = emptyList(),
    val bedtimeSummary: String = "Off",
    val showIconInAppList: Boolean = false,
)

data class AccessibilityState(
    val talkBackSummary: String = "Off",
    val selectToSpeakSummary: String = "Off",
    val switchAccessSummary: String = "Off",
    val removeAnimationsOn: Boolean = false,
    val powerEndsCallOn: Boolean = false,
    val liveCaptionOn: Boolean = false,
    val hearingAidsSummary: String = "None paired",
    val audioAdjustmentSummary: String = "Mono off",
)

data class WallpaperState(
    val wallpaperSummary: String = "Solid black",
    val selectedSwatchIndex: Int = 0,
    val themedIconsOn: Boolean = true,
    val appGridSummary: String = "4 × 4",
    val lockClockSummary: String = "Large, thin",
    val lockShortcutsSummary: String = "Torch and camera",
    val swipeUnlockOn: Boolean = true,
)

data class GesturesState(
    val flipToSilenceOn: Boolean = false,
    val liftToCheckOn: Boolean = true,
    val tapToCheckOn: Boolean = true,
    val quickCameraOn: Boolean = true,
    val oneHandedModeOn: Boolean = false,
    val quickTapOn: Boolean = false,
    val navigationModeLabel: String = "Gestures",
    val powerButtonHoldLabel: String = "Power menu",
)

data class LanguagesState(
    val systemLanguages: List<LanguageEntry> = listOf(LanguageEntry("English", "United States")),
    val voiceInputSummary: String = "English (US)",
    val ttsSummary: String = "Rate 1.0",
    val temperatureUnit: String = "Celsius",
    val firstDayOfWeek: String = "Monday",
    val numbersFormat: String = "1,234.56",
)

data class DateTimeState(
    val autoTimeOn: Boolean = true,
    val autoTimeZoneOn: Boolean = true,
    val timeZoneSubtitle: String = "GMT+00:00 Coordinated Universal Time",
    val timeZoneCity: String = "UTC",
    val localeDefaultOn: Boolean = true,
    val use24HourOn: Boolean = false,
)

data class SystemState(
    val backupSummary: String = "Off",
    val multipleUsersSummary: String = "Signed in as owner",
    val systemUpdateSummary: String = "Check for updates",
)

data class AccountBannerState(
    val initial: String = "V",
    val title: String = "This device",
    val subtitle: String = "No account configured",
)

data class MacanHardwareState(
    val available: Boolean = false,
    val hasCharging: Boolean = false,
    val chargeLimitOn: Boolean = true,
    val chargeLimitLevel: Int = MacanHardwareKeys.DEFAULT_CHARGE_LIMIT_LEVEL,
    val bypassChargingOn: Boolean = false,
    val otgOn: Boolean = false,
    val hasTouch: Boolean = false,
    val doubleTapWakeOn: Boolean = true,
    val gloveModeOn: Boolean = false,
    val rainTouchOn: Boolean = false,
    val raiseToWakeOn: Boolean = false,
    val hasFingerprintPower: Boolean = false,
    val volumeKeyCameraOn: Boolean = false,
    val hasHaptics: Boolean = false,
    val touchHapticsOn: Boolean = true,
    val touchStrengthPercent: Int = MacanHardwareKeys.touchStrengthToPercent(
        MacanHardwareKeys.HAPTICS_DEFAULT_TOUCH,
    ),
    val hasAudio: Boolean = false,
    val multiSoundsOn: Boolean = false,
    val ringBtOnlyOn: Boolean = false,
    val muteOnCallOn: Boolean = true,
    val hasNfcSe: Boolean = false,
    val nfcSeOptions: List<String> = listOf(MacanHardwareKeys.SE_HCE),
    val nfcActiveSe: String = MacanHardwareKeys.SE_HCE,
    val hasEsimSwitch: Boolean = false,
    val esimSlotSummary: String = "eSIM active on slot 2",
    val hasPlusKey: Boolean = false,
    val plusKeySummary: String = "No action",
)

data class SettingsUiState(
    val silenceOn: Boolean = false,
    val flightModeOn: Boolean = false,
    val account: AccountBannerState = AccountBannerState(),
    val display: DisplayState = DisplayState(),
    val sound: SoundState = SoundState(),
    val keyboard: KeyboardUiState = KeyboardUiState(),
    val lock: LockState = LockState(),
    val about: AboutState = AboutState(),
    val internet: InternetState = InternetState(),
    val bluetooth: BluetoothState = BluetoothState(),
    val apps: AppsState = AppsState(),
    val notifications: NotificationsState = NotificationsState(),
    val battery: BatteryState = BatteryState(),
    val storage: StorageState = StorageState(),
    val security: SecurityState = SecurityState(),
    val location: LocationState = LocationState(),
    val safety: SafetyState = SafetyState(),
    val passwords: PasswordsState = PasswordsState(),
    val wellbeing: WellbeingState = WellbeingState(),
    val accessibility: AccessibilityState = AccessibilityState(),
    val wallpaper: WallpaperState = WallpaperState(),
    val gestures: GesturesState = GesturesState(),
    val languages: LanguagesState = LanguagesState(),
    val dateTime: DateTimeState = DateTimeState(),
    val system: SystemState = SystemState(),
    val hardware: MacanHardwareState = MacanHardwareState(),
    val showHardwareRow: Boolean = false,
    val showMoreSettingsRow: Boolean = true,
    val mainSubtitlesOverride: Map<String, String> = emptyMap(),
) {
    val displaySummary: String get() = SettingsLogic.screenOffSummary(display.screenOffChoice)
    val soundSummary: String get() = SettingsLogic.soundSummary(sound.ringingPercent, sound.vibrateOn)
    val internetSummary: String
        get() = SettingsLogic.internetSummary(
            flightMode = flightModeOn,
            wifiOn = internet.wifiEnabled,
            wifiSsid = internet.connectedSsid,
            mobileDataOn = internet.mobileDataEnabled,
        )
    val bluetoothSummary: String
        get() = SettingsLogic.bluetoothSummary(
            enabled = bluetooth.enabled,
            connectedCount = bluetooth.pairedDevices.count { it.connected },
            pairedCount = bluetooth.pairedDevices.size,
        )
    val keyboardSummary: String
        get() = RamsKeyboardSettingsContract.summary(keyboard.englishOn, keyboard.greekOn)
    val lockSummary: String
        get() = SettingsLogic.lockAfterSummary(lock.lockAfterChoice)
}
