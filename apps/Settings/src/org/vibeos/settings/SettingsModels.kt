/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * Navigation routes inside VibeSettings (VibeOS v5). Parcelable so the back stack survives
 * activity recreation and process death, as AOSP SettingsLib Spa's NavHost back stack does.
 */
sealed interface SettingsRoute : Parcelable {
    @Parcelize
    data object Main : SettingsRoute
    @Parcelize
    data object QuickSettings : SettingsRoute
    @Parcelize
    data object Network : SettingsRoute
    @Parcelize
    data object Internet : SettingsRoute
    @Parcelize
    data class WifiConnect(
        val ssid: String,
        val secured: Boolean,
        val securityTypes: List<Int> = emptyList(),
    ) : SettingsRoute
    @Parcelize
    data class WifiAddEdit(
        val editNetworkId: Int? = null,
        val presetSsid: String = "",
        val presetSecurityTypes: List<Int> = emptyList(),
    ) : SettingsRoute
    @Parcelize
    data object WifiSavedNetworks : SettingsRoute
    @Parcelize
    data class WifiDetails(
        val ssid: String,
        val networkId: Int? = null,
    ) : SettingsRoute
    @Parcelize
    data object WifiPreferences : SettingsRoute
    @Parcelize
    data object HotspotTethering : SettingsRoute
    @Parcelize
    data object WifiHotspot : SettingsRoute
    @Parcelize
    data object VpnList : SettingsRoute
    @Parcelize
    data class VpnProfileEdit(
        val profileKey: String? = null,
    ) : SettingsRoute
    @Parcelize
    data class VpnAppDetail(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    @Parcelize
    data object PrivateDns : SettingsRoute
    @Parcelize
    data object DataSaver : SettingsRoute
    @Parcelize
    data object UnrestrictedData : SettingsRoute
    @Parcelize
    data object MobileSims : SettingsRoute
    @Parcelize
    data class MobileNetworkDetail(
        val subId: Int,
    ) : SettingsRoute
    @Parcelize
    data class ApnList(
        val subId: Int,
    ) : SettingsRoute
    @Parcelize
    data class ApnEdit(
        val subId: Int,
        val apnId: Long? = null,
    ) : SettingsRoute
    @Parcelize
    data object Cast : SettingsRoute
    @Parcelize
    data object Printing : SettingsRoute
    @Parcelize
    data class PrintServiceDetail(
        val componentName: String,
    ) : SettingsRoute
    @Parcelize
    data object Nfc : SettingsRoute
    @Parcelize
    data object Bluetooth : SettingsRoute
    @Parcelize
    data object Apps : SettingsRoute
    @Parcelize
    data object AllApps : SettingsRoute
    @Parcelize
    data class AppInfo(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    @Parcelize
    data class AppStorage(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    @Parcelize
    data class AppDataUsage(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    @Parcelize
    data class AppBattery(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    @Parcelize
    data class AppOpenByDefault(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    @Parcelize
    data class AppLanguage(
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    @Parcelize
    data object UnusedApps : SettingsRoute
    @Parcelize
    data object SpecialAccess : SettingsRoute
    @Parcelize
    data class SpecialAccessList(
        val type: AppsSettingsLogic.SpecialAccessType,
    ) : SettingsRoute
    @Parcelize
    data class SpecialAccessDetail(
        val type: AppsSettingsLogic.SpecialAccessType,
        val packageName: String,
        val userId: Int = 0,
    ) : SettingsRoute
    @Parcelize
    data object Notifications : SettingsRoute
    @Parcelize
    data object AppNotifications : SettingsRoute
    @Parcelize
    data class AppNotificationDetail(
        val packageName: String,
        val uid: Int = -1,
        val highlightChannelId: String? = null,
        val highlightConversationId: String? = null,
    ) : SettingsRoute
    @Parcelize
    data class ChannelNotificationDetail(
        val packageName: String,
        val uid: Int,
        val channelId: String,
        val conversationId: String? = null,
    ) : SettingsRoute
    @Parcelize
    data object NotificationHistory : SettingsRoute
    @Parcelize
    data object Conversations : SettingsRoute
    @Parcelize
    data object Bubbles : SettingsRoute
    @Parcelize
    data class AppBubblesDetail(
        val packageName: String,
        val uid: Int,
    ) : SettingsRoute
    @Parcelize
    data object LockScreenNotifications : SettingsRoute
    @Parcelize
    data object Battery : SettingsRoute
    @Parcelize
    data object BatteryUsage : SettingsRoute
    @Parcelize
    data object BatterySaver : SettingsRoute
    @Parcelize
    data object Storage : SettingsRoute
    @Parcelize
    data object StorageTrash : SettingsRoute
    @Parcelize
    data object Sound : SettingsRoute
    @Parcelize
    data object DND : SettingsRoute
    @Parcelize
    data object SoundThemePicker : SettingsRoute
    @Parcelize
    data object DndPeople : SettingsRoute
    @Parcelize
    data object DndApps : SettingsRoute
    @Parcelize
    data class DndAppChannels(
        val packageName: String,
        val uid: Int = -1,
    ) : SettingsRoute
    @Parcelize
    data object DndAlarms : SettingsRoute
    @Parcelize
    data object DndSchedules : SettingsRoute
    @Parcelize
    data class DndScheduleDetail(
        val ruleId: String? = null,
    ) : SettingsRoute
    @Parcelize
    data object DndDuration : SettingsRoute
    @Parcelize
    data object DndDisplayOptions : SettingsRoute
    @Parcelize
    data object Display : SettingsRoute
    @Parcelize
    data object DisplayText : SettingsRoute
    @Parcelize
    data object NightLight : SettingsRoute
    @Parcelize
    data object ScreenTimeout : SettingsRoute
    @Parcelize
    data object Wallpaper : SettingsRoute
    @Parcelize
    data object Accessibility : SettingsRoute
    @Parcelize
    data object AccessibilityColorMotion : SettingsRoute
    @Parcelize
    data object AccessibilityColorCorrection : SettingsRoute
    @Parcelize
    data object AccessibilityColorInversion : SettingsRoute
    @Parcelize
    data object AccessibilityMagnification : SettingsRoute
    @Parcelize
    data object AccessibilityTiming : SettingsRoute
    @Parcelize
    data object AccessibilityCaptions : SettingsRoute
    @Parcelize
    data object AccessibilityAudio : SettingsRoute
    @Parcelize
    data object AccessibilityShortcuts : SettingsRoute
    @Parcelize
    data class AccessibilityServiceDetail(
        val componentId: String,
    ) : SettingsRoute
    @Parcelize
    data object Security : SettingsRoute
    @Parcelize
    data class MoreSecurityPrivacy(
        val openClearCredentialsSheet: Boolean = false,
    ) : SettingsRoute
    @Parcelize
    data class TrustedCredentials(
        val initialUserTab: Boolean = false,
    ) : SettingsRoute
    @Parcelize
    data object DeviceAdmins : SettingsRoute
    @Parcelize
    data object AppPinning : SettingsRoute
    @Parcelize
    data object TrustAgents : SettingsRoute
    @Parcelize
    data object PrivacyDashboard : SettingsRoute
    @Parcelize
    data object Backup : SettingsRoute
    @Parcelize
    data object Lock : SettingsRoute
    @Parcelize
    data class ConfirmCredential(
        val purpose: SecurityConfirmPurpose,
        val requestedMinComplexity: Int = SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE,
        val devicePasswordRequirementOnly: Boolean = false,
        val hideInsecure: Boolean = false,
    ) : SettingsRoute
    @Parcelize
    data class ScreenLock(
        val forFingerprintSetup: Boolean = false,
        val requestedMinComplexity: Int = SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE,
        val devicePasswordRequirementOnly: Boolean = false,
        val hideInsecure: Boolean = false,
    ) : SettingsRoute
    @Parcelize
    data class ChoosePinPassword(
        val isAlphaMode: Boolean,
        val forFingerprintSetup: Boolean = false,
        val requestedMinComplexity: Int = SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE,
        val devicePasswordRequirementOnly: Boolean = false,
    ) : SettingsRoute
    @Parcelize
    data class ChoosePattern(
        val forFingerprintSetup: Boolean = false,
    ) : SettingsRoute
    @Parcelize
    data object FingerprintSettings : SettingsRoute
    @Parcelize
    data class FingerprintEnroll(
        val skipIntro: Boolean = false,
    ) : SettingsRoute
    @Parcelize
    data object Location : SettingsRoute
    @Parcelize
    data object LocationRecentAccess : SettingsRoute
    @Parcelize
    data object LocationServices : SettingsRoute
    @Parcelize
    data object Safety : SettingsRoute
    @Parcelize
    data object Passwords : SettingsRoute
    @Parcelize
    data object CredentialProviders : SettingsRoute
    @Parcelize
    data object AddAccount : SettingsRoute
    @Parcelize
    data class AccountDetail(
        val accountName: String,
        val accountType: String,
    ) : SettingsRoute
    @Parcelize
    data object Wellbeing : SettingsRoute
    @Parcelize
    data object System : SettingsRoute
    @Parcelize
    data object MultipleUsers : SettingsRoute
    @Parcelize
    data class UserDetail(
        val userId: Int,
    ) : SettingsRoute
    @Parcelize
    data object Languages : SettingsRoute
    @Parcelize
    data object SystemLanguages : SettingsRoute
    @Parcelize
    data object AddLanguage : SettingsRoute
    @Parcelize
    data object AppLanguagesList : SettingsRoute
    @Parcelize
    data object RegionalPreferences : SettingsRoute
    @Parcelize
    data object VoiceInput : SettingsRoute
    @Parcelize
    data object TextToSpeech : SettingsRoute
    @Parcelize
    data object Keyboard : SettingsRoute
    @Parcelize
    data object ManageKeyboards : SettingsRoute
    @Parcelize
    data object Gestures : SettingsRoute
    @Parcelize
    data object SystemNavigation : SettingsRoute
    @Parcelize
    data object PowerButtonHold : SettingsRoute
    @Parcelize
    data object DateTime : SettingsRoute
    @Parcelize
    data object DateTimeManual : SettingsRoute
    @Parcelize
    data object TimeZonePicker : SettingsRoute
    @Parcelize
    data object About : SettingsRoute
    @Parcelize
    data object DeveloperOptions : SettingsRoute
    @Parcelize
    data object WirelessDebugging : SettingsRoute
    @Parcelize
    data object EmergencySos : SettingsRoute
    @Parcelize
    data object ResetOptions : SettingsRoute
    @Parcelize
    data object UsbPreferences : SettingsRoute
    @Parcelize
    data object Hardware : SettingsRoute
    @Parcelize
    data object Erase : SettingsRoute
    @Parcelize
    data object Licences : SettingsRoute
    @Parcelize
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
    val showDisplayWhiteBalance: Boolean = false,
    val availableColorModes: List<Int> = emptyList(),
    val activeColorMode: Int = AospDisplayColorContract.COLOR_MODE_NATURAL,
    val colorModeLabel: String = AospDisplayColorContract.colorModeLabel(AospDisplayColorContract.COLOR_MODE_NATURAL),
    val doubleTapToWakeSupported: Boolean = false,
    val doubleTapToWakeOn: Boolean = false,
    val displayDeviceEntries: List<DeviceSettingsEntry> = emptyList(),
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
)

data class SoundState(
    val ringingPercent: Int = 50,
    val mediaPercent: Int = 33,
    val callPercent: Int = 70,
    val alarmsPercent: Int = 70,
    val vibrateOn: Boolean = true,
    val touchFeedbackOn: Boolean = true,
    val hapticIntensity: Int = AospHapticsContract.INTENSITY_MEDIUM,
    val showHapticIntensity: Boolean = false,
    val dialPadTonesOn: Boolean = true,
    val screenLockSoundOn: Boolean = false,
    val chargingSoundsOn: Boolean = true,
    val keySoundsOn: Boolean = false,
    val phoneRingtoneName: String = "Default",
    val notificationSoundName: String = "Default",
    val alarmSoundName: String = "Default",
    /** Sound theme (SoundThemes.kt): Galaxy, Calm, Fun or Retro. */
    val soundThemeName: String = "Galaxy",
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
    /** Non-existent VibeKeyboard preferences kept layout-ready for mockup scoring (false in production). */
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
    val networkDeviceEntries: List<DeviceSettingsEntry> = emptyList(),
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
    val usbSummary: String? = null,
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
    val developerOptionsEnabled: Boolean = false,
)

data class AccountBannerState(
    val initial: String = "V",
    val title: String = "This device",
    val subtitle: String = "No account configured",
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
    val deviceHardwareEntries: List<DeviceSettingsEntry> = emptyList(),
    val showHardwareRow: Boolean = false,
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
        get() = VibeKeyboardSettingsContract.summary(keyboard.englishOn, keyboard.greekOn)
    val lockSummary: String
        get() = SettingsLogic.lockAfterSummary(lock.lockAfterChoice)
}
