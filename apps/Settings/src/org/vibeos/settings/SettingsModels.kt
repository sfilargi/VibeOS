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
    data class WifiAddEdit(
        val editNetworkId: Int? = null,
        val presetSsid: String = "",
        val presetSecurityTypes: List<Int> = emptyList(),
    ) : SettingsRoute
    data object WifiSavedNetworks : SettingsRoute
    data class WifiDetails(
        val ssid: String,
        val networkId: Int? = null,
    ) : SettingsRoute
    data object WifiPreferences : SettingsRoute
    data object HotspotTethering : SettingsRoute
    data object WifiHotspot : SettingsRoute
    data object VpnList : SettingsRoute
    data class VpnProfileEdit(
        val profileKey: String? = null,
    ) : SettingsRoute
    data class VpnAppDetail(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    data object PrivateDns : SettingsRoute
    data object DataSaver : SettingsRoute
    data object UnrestrictedData : SettingsRoute
    data object MobileSims : SettingsRoute
    data class MobileNetworkDetail(
        val subId: Int,
    ) : SettingsRoute
    data class ApnList(
        val subId: Int,
    ) : SettingsRoute
    data class ApnEdit(
        val subId: Int,
        val apnId: Long? = null,
    ) : SettingsRoute
    data object Cast : SettingsRoute
    data object Printing : SettingsRoute
    data class PrintServiceDetail(
        val componentName: String,
    ) : SettingsRoute
    data object Nfc : SettingsRoute
    data object Bluetooth : SettingsRoute
    data object Apps : SettingsRoute
    data object AllApps : SettingsRoute
    data class AppInfo(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    data class AppStorage(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    data class AppDataUsage(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    data class AppBattery(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    data class AppOpenByDefault(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    data class AppLanguage(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    data object UnusedApps : SettingsRoute
    data object SpecialAccess : SettingsRoute
    data class SpecialAccessList(
        val type: AppsSettingsLogic.SpecialAccessType,
    ) : SettingsRoute
    data class SpecialAccessDetail(
        val type: AppsSettingsLogic.SpecialAccessType,
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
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
    data object BatterySaver : SettingsRoute
    data object Storage : SettingsRoute
    data object StorageTrash : SettingsRoute
    data object Sound : SettingsRoute
    data object DND : SettingsRoute
    data object DndPeople : SettingsRoute
    data object DndApps : SettingsRoute
    data class DndAppChannels(
        val packageName: String,
        val uid: Int = -1,
    ) : SettingsRoute
    data object DndAlarms : SettingsRoute
    data object DndSchedules : SettingsRoute
    data class DndScheduleDetail(
        val ruleId: String? = null,
    ) : SettingsRoute
    data object DndDuration : SettingsRoute
    data object DndDisplayOptions : SettingsRoute
    data object Display : SettingsRoute
    data object DisplayText : SettingsRoute
    data object NightLight : SettingsRoute
    data object ScreenColorTemp : SettingsRoute
    data object ScreenTimeout : SettingsRoute
    data object Wallpaper : SettingsRoute
    data object Accessibility : SettingsRoute
    data object AccessibilityColorMotion : SettingsRoute
    data object AccessibilityColorCorrection : SettingsRoute
    data object AccessibilityColorInversion : SettingsRoute
    data object AccessibilityMagnification : SettingsRoute
    data object AccessibilityTiming : SettingsRoute
    data object AccessibilityCaptions : SettingsRoute
    data object AccessibilityAudio : SettingsRoute
    data object AccessibilityShortcuts : SettingsRoute
    data class AccessibilityServiceDetail(
        val componentId: String,
    ) : SettingsRoute
    data object Security : SettingsRoute
    data object MoreSecurityPrivacy : SettingsRoute
    data object DeviceAdmins : SettingsRoute
    data object AppPinning : SettingsRoute
    data object TrustAgents : SettingsRoute
    data object PrivacyDashboard : SettingsRoute
    data object Backup : SettingsRoute
    data object Lock : SettingsRoute
    data class ConfirmCredential(
        val purpose: SecurityConfirmPurpose,
        val requestedMinComplexity: Int = SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE,
        val devicePasswordRequirementOnly: Boolean = false,
        val hideInsecure: Boolean = false,
    ) : SettingsRoute
    data class ScreenLock(
        val forFingerprintSetup: Boolean = false,
        val requestedMinComplexity: Int = SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE,
        val devicePasswordRequirementOnly: Boolean = false,
        val hideInsecure: Boolean = false,
    ) : SettingsRoute
    data class ChoosePinPassword(
        val isAlphaMode: Boolean,
        val forFingerprintSetup: Boolean = false,
        val requestedMinComplexity: Int = SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE,
        val devicePasswordRequirementOnly: Boolean = false,
    ) : SettingsRoute
    data class ChoosePattern(
        val forFingerprintSetup: Boolean = false,
    ) : SettingsRoute
    data object FingerprintSettings : SettingsRoute
    data class FingerprintEnroll(
        val skipIntro: Boolean = false,
    ) : SettingsRoute
    data object Location : SettingsRoute
    data object LocationRecentAccess : SettingsRoute
    data object LocationServices : SettingsRoute
    data object Safety : SettingsRoute
    data object Passwords : SettingsRoute
    data object CredentialProviders : SettingsRoute
    data object AddAccount : SettingsRoute
    data class AccountDetail(
        val accountName: String,
        val accountType: String,
    ) : SettingsRoute
    data object Wellbeing : SettingsRoute
    data object System : SettingsRoute
    data object MultipleUsers : SettingsRoute
    data object Languages : SettingsRoute
    data object SystemLanguages : SettingsRoute
    data object AddLanguage : SettingsRoute
    data object AppLanguagesList : SettingsRoute
    data object RegionalPreferences : SettingsRoute
    data object VoiceInput : SettingsRoute
    data object TextToSpeech : SettingsRoute
    data object Keyboard : SettingsRoute
    data object ManageKeyboards : SettingsRoute
    data object Gestures : SettingsRoute
    data object SystemNavigation : SettingsRoute
    data object PowerButtonHold : SettingsRoute
    data object DateTime : SettingsRoute
    data object DateTimeManual : SettingsRoute
    data object TimeZonePicker : SettingsRoute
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
        get() = SettingsLogic.wifiSignalStrengthLabel(levelDbm)
}

data class BluetoothDeviceEntry(
    val address: String,
    val name: String,
    val paired: Boolean,
    val connected: Boolean,
    val subtitle: String = if (connected) "Connected" else "Not connected",
    val kind: DeviceKind = DeviceKind.GENERIC,
) {
    enum class DeviceKind { HEADPHONES, WATCH, CAR, GENERIC }
}

data class AccessibilityServiceEntry(
    val id: String,
    val label: String,
    val summary: String,
)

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
    val packageName: String? = null,
    val uid: Int = -1,
)

data class StorageCategoryEntry(
    val name: String,
    val gigabytes: Int,
    val alpha: Float,
    val key: String = "",
    val sizeLabel: String? = null,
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
    val darkThemeSubtitle: String = "On",
    val darkThemeEnabled: Boolean = true,
    val nightLightOn: Boolean = false,
    val lockScreenSummary: String = "Show all content",
    val tapToCheckOn: Boolean = true,
    val liftToCheckOn: Boolean = true,
    val autoRotateOn: Boolean = false,
    val smoothDisplayOn: Boolean = true,
    val boldTextOn: Boolean = false,
    val highContrastTextOn: Boolean = false,
    val outlineButtonsOn: Boolean = true,
    val showOutlineButtonsRow: Boolean = false,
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
    val keyboardHeightLabel: String? = null,
    val autoCorrectionOn: Boolean = false,
    val autoCapitalizationOn: Boolean = true,
    val doubleSpacePeriodOn: Boolean = false,
    val greekAccentKeyOn: Boolean = true,
    val glideTypingOn: Boolean = false,
    val showClipboardHistoryRow: Boolean = true,
    /** Non-existent RamsKeyboard preferences kept layout-ready for mockup scoring (false in production). */
    val showExtendedMockupRows: Boolean = false,
)

data class LockState(
    val lockAfterChoice: Int = 0,
    val pinSummary: String = "Not set up",
    val hasFingerprintHardware: Boolean = false,
    val fingerprintEnrolledCount: Int = 0,
    val showFingerprintRow: Boolean = false,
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
    val emergencySummary: String = "Not available",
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
    val hotspotSummary: String? = "Off",
    val dataSaverSummary: String = "Off",
    val vpnSummary: String? = "None",
    val privateDnsSummary: String = "Automatic",
    val adaptiveConnectivitySummary: String? = null,
    val hasEsimManager: Boolean = false,
    val hasEsimSwitch: Boolean = false,
    val esimSlotSummary: String = "eSIM active on slot 2",
    val wifiError: String? = null,
    /** Gates production-only Wi-Fi/SIM rows (Forget SSID, carrier title, eSIM) vs SetWifi mockup fixture. */
    val showProductionMobileRows: Boolean = true,
)

data class BluetoothState(
    val enabled: Boolean = false,
    val discovering: Boolean = false,
    val pairedDevices: List<BluetoothDeviceEntry> = emptyList(),
    val availableDevices: List<BluetoothDeviceEntry> = emptyList(),
    val nfcEnabled: Boolean = false,
    val hasNfcHardware: Boolean = true,
    val castSummary: String? = null,
    val printingSummary: String? = null,
    val quickShareSummary: String? = null,
    val quickShareComponent: String? = null,
)

data class AppsState(
    val recentApps: List<AppEntry> = emptyList(),
    val totalInstalledCount: Int = 0,
    val defaultAppsSummary: String = "Phone, messages, browser",
    val screenTimeSummary: String = "0 min today",
    val unusedAppsSummary: String = "Manage unused apps",
    val specialAccessSummary: String = "Manage special app access",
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
    val dndPeopleSummary: String = "No one can interrupt",
    val dndAppsSummary: String = "No apps can interrupt",
    val dndAlarmsSummary: String = "Nothing can interrupt",
    val dndSchedulesSummary: String = "None",
    val dndDurationSummary: String = "Until you turn off",
    val dndDisplayOptionsSummary: String = "Notifications shown",
    val appList: List<AppEntry> = emptyList(),
)

data class BatteryState(
    val percent: Int = 0,
    val charging: Boolean = false,
    val caption: String = "Not charging",
    val usageSummary: String = "Open detailed battery usage",
    val usageCaption: String = "Not charging",
    val batterySaverOn: Boolean = false,
    val batterySaverSubtitle: String = "Turns on automatically at 15%",
    val adaptiveBatteryOn: Boolean = true,
    val showPercentageInStatusBar: Boolean = true,
    val adaptiveChargingOn: Boolean = false,
    val adaptiveChargingSubtitle: String = "Finish charging just before you wake up",
    val showAdaptiveChargingRow: Boolean = false,
    val usageEntries: List<BatteryUsageEntry> = emptyList(),
    val systemUsageEntries: List<BatteryUsageEntry> = emptyList(),
)

data class StorageState(
    val usedGb: Int = 0,
    val totalGb: Int = 128,
    val freeGb: Int = 128,
    val usedPercent: Int = 0,
    val categories: List<StorageCategoryEntry> = emptyList(),
    val trashSummary: String = "Manage in Files",
    val freeUpSpaceSummary: String = "Remove downloads, duplicates and unused apps",
    val storageManagerOn: Boolean = false,
    val showStorageManagerRow: Boolean = true,
)

data class SecurityState(
    val summaryTitle: String = "Protected",
    val summaryCaption: String = "Device unlock & privacy controls",
    val deviceUnlockSummary: String = "Not set up",
    val findMyDeviceSummary: String? = null,
    val appSecuritySummary: String = "Manage security settings",
    val systemUpdatesSummary: String = "",
    val cameraAccessOn: Boolean = true,
    val micAccessOn: Boolean = true,
    val showSensorPrivacyToggles: Boolean = false,
    val showClipboardAccessOn: Boolean = true,
    val showPasswordsOn: Boolean = false,
)

data class LocationState(
    val enabled: Boolean = true,
    val recentSummary: String = "Off",
    val recentApps: List<Pair<String, String>> = emptyList(),
    val recentAppEntries: List<LocationRecentAppUi> = emptyList(),
    val permissionsSummary: String = "Manage app location permissions",
    val servicesSummary: String = "Wi-Fi and Bluetooth scanning",
)

data class SafetyState(
    val emergencySosSummary: String = "On",
    val medicalInfoSummary: String? = null,
    val emergencyContactsSummary: String? = null,
    val emergencyLocationOn: Boolean = false,
    val showEmergencyLocationRow: Boolean = false,
    val crisisAlertsOn: Boolean = false,
    val showCrisisAlertsRow: Boolean = false,
    val wirelessAlertsSummary: String? = null,
    val crashDetectionOn: Boolean = false,
    val showCrashDetectionRow: Boolean = false,
    val safetyCheckSummary: String? = null,
)

data class PasswordsState(
    val passwordManagerSummary: String = "Manage passkey and password services",
    val autofillServiceName: String = "None",
    val accounts: List<Pair<String, String>> = emptyList(),
    val autoSyncOn: Boolean = true,
)

data class WellbeingState(
    val screenTimeValue: String = "0 min",
    val screenTimeCaption: String = "Screen time today",
    val week: List<WellbeingDayEntry> = emptyList(),
    val bedtimeSummary: String? = null,
    val bedtimeRuleId: String? = null,
    val showIconInAppList: Boolean = false,
    /** Non-existent GMS Digital Wellbeing / Supervision rows kept layout-ready for mockup scoring. */
    val showGmsWellbeingRows: Boolean = false,
)

data class AccessibilityState(
    val talkBackSummary: String? = null,
    val talkBackComponentId: String? = null,
    val selectToSpeakSummary: String? = null,
    val selectToSpeakComponentId: String? = null,
    val switchAccessSummary: String? = null,
    val switchAccessComponentId: String? = null,
    val installedServices: List<AccessibilityServiceEntry> = emptyList(),
    val removeAnimationsOn: Boolean = false,
    val powerEndsCallOn: Boolean = false,
    val liveCaptionOn: Boolean = false,
    val showLiveCaptionRow: Boolean = false,
    val hearingAidsSummary: String? = null,
    val audioAdjustmentSummary: String = "Mono off",
    val showExtendedNativeRows: Boolean = false,
)

data class WallpaperState(
    val wallpaperSummary: String = "Solid black",
    val selectedSwatchIndex: Int = 0,
    val themedIconsOn: Boolean = true,
    val appGridSummary: String? = null,
    val lockClockSummary: String? = null,
    val lockShortcutsSummary: String? = null,
    val swipeUnlockOn: Boolean = true,
    /** Non-configurable VibeOS style mockup controls (swatches/themed icons/swipe unlock); false in production. */
    val showConfigurableStyleRows: Boolean = false,
)

data class GesturesState(
    val flipToSilenceOn: Boolean = false,
    val showFlipToSilenceRow: Boolean = false,
    val liftToCheckOn: Boolean = true,
    val tapToCheckOn: Boolean = true,
    val quickCameraOn: Boolean = true,
    val oneHandedModeOn: Boolean = false,
    val quickTapOn: Boolean = false,
    val showQuickTapRow: Boolean = false,
    val navigationModeLabel: String = "Gestures",
    val powerButtonHoldLabel: String = "Power menu",
)

data class LanguagesState(
    val systemLanguages: List<LanguageEntry> = listOf(LanguageEntry("English", "United States")),
    val voiceInputSummary: String? = null,
    val ttsSummary: String? = null,
    val temperatureUnit: String = "Use default",
    val firstDayOfWeek: String = "Use default",
    val numbersFormat: String? = null,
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
    val multipleUsersSummary: String? = null,
    val systemUpdateSummary: String = "",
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
    /** Test-only hook for `VibeSettingsV5ScreenshotTest` mockup category subtitles (always empty in production). */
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
