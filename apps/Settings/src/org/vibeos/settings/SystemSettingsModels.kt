/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

/**
 * UI models for all native VibeOS v5 system/device/accessibility/security-privacy/
 * location/users/accounts/languages/TTS/keyboards/date-time pages (`v36-native-system`).
 */

// --- Battery Saver & Detailed Battery Usage ---

data class BatterySaverUiState(
    val enabled: Boolean = false,
    val pluggedIn: Boolean = false,
    val scheduleMode: SystemSettingsLogic.BatterySaverScheduleMode =
        SystemSettingsLogic.BatterySaverScheduleMode.NONE,
    val triggerLevelPercent: Int = 20,
    val stickyAutoDisableEnabled: Boolean = true,
    val stickyAutoDisableLevel: Int = 90,
)

data class BatteryUsageAppItemUi(
    val name: String,
    val packageName: String?,
    val uid: Int,
    val percent: Int,
    val foregroundTimeMs: Long = 0L,
    val backgroundTimeMs: Long = 0L,
    val isSystem: Boolean = false,
)

// --- Storage ---

data class StorageTrashUiState(
    val trashBytes: Long = 0L,
    val formattedSize: String = "0 B",
    val itemCount: Int = 0,
    val canLaunchExternalTrash: Boolean = false,
)

data class StorageCategorySummaryUi(
    val key: String,
    val title: String,
    val bytes: Long,
    val formattedSize: String,
    val gigabytes: Int,
    val alpha: Float,
    val interactive: Boolean = true,
)

data class StorageOverviewUiState(
    val usedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val usedGb: Int = 0,
    val totalGb: Int = 128,
    val freeGb: Int = 128,
    val usedPercent: Int = 0,
    val categories: List<StorageCategorySummaryUi> = emptyList(),
    val trashBytes: Long = 0L,
    val trashSummary: String = "0 B",
    val canLaunchManageStorage: Boolean = false,
    val storageManagerOn: Boolean = false,
    val showStorageManagerRow: Boolean = true,
)

// --- Display & Navigation ---

data class NightLightUiState(
    val available: Boolean = true,
    val activated: Boolean = false,
    val autoMode: Int = SystemSettingsLogic.NIGHT_AUTO_DISABLED,
    val startHour: Int = 22,
    val startMinute: Int = 0,
    val endHour: Int = 6,
    val endMinute: Int = 0,
    val intensityPercent: Int = 50,
    val minTempKelvin: Int = 2596,
    val maxTempKelvin: Int = 4082,
    val currentTempKelvin: Int = 3339,
    val locationEnabled: Boolean = true,
)

data class ScreenTimeoutUiState(
    val currentTimeoutMs: Long = 60_000L,
    val maxAdminTimeoutMs: Long = Long.MAX_VALUE,
    val options: List<SystemSettingsLogic.TimeoutOption> = SystemSettingsLogic.SCREEN_TIMEOUT_OPTIONS,
)

data class SystemNavigationUiState(
    val currentMode: Int = SystemSettingsLogic.NAV_MODE_GESTURAL,
    val gestureAvailable: Boolean = true,
    val threeButtonAvailable: Boolean = true,
    val leftSensitivityIndex: Int = 1,
    val rightSensitivityIndex: Int = 1,
)

data class PowerButtonHoldUiState(
    val longPressBehavior: Int = SystemSettingsLogic.POWER_LONG_PRESS_MENU,
)

// --- Accessibility ---

data class ColorMotionUiState(
    val colorCorrectionOn: Boolean = false,
    val colorCorrectionSummary: String = "Off",
    val colorInversionOn: Boolean = false,
    val darkThemeOn: Boolean = true,
    val removeAnimationsOn: Boolean = false,
    val disableWindowBlursOn: Boolean = false,
    val colorTransformSupported: Boolean = true,
)

data class ColorCorrectionUiState(
    val enabled: Boolean = false,
    val mode: Int = SystemSettingsLogic.DALTONIZER_DEUTERANOMALY,
    val shortcutEnabled: Boolean = false,
)

data class ColorInversionUiState(
    val enabled: Boolean = false,
    val shortcutEnabled: Boolean = false,
)

data class MagnificationUiState(
    val shortcutEnabled: Boolean = false,
    val mode: Int = SystemSettingsLogic.MAGNIFICATION_MODE_FULLSCREEN,
    val magnifyTypingOn: Boolean = true,
    val alwaysOnEnabled: Boolean = false,
    val singleFingerPanningOn: Boolean = false,
    val allowDiagonalScrollingOn: Boolean = true,
)

data class TimingControlsUiState(
    val longPressTimeoutMs: Int = SystemSettingsLogic.LONG_PRESS_SHORT_MS,
    val actionTimeoutMs: Int = 0,
    val autoclickEnabled: Boolean = false,
    val autoclickDelayMs: Int = 600,
)

data class CaptionsUiState(
    val enabled: Boolean = false,
    val fontScale: Float = 1.0f,
    val preset: Int = 0,
    val localeTag: String = "",
    val localeLabel: String = "Default",
)

data class AudioAdjustmentUiState(
    val monoAudioOn: Boolean = false,
    val balance: Float = 0f,
    val audioDescriptionOn: Boolean = false,
    val flashNotificationsOn: Boolean = false,
)

data class AccessibilityShortcutsUiState(
    val buttonMode: Int = SystemSettingsLogic.A11Y_BUTTON_MODE_FLOATING,
    val floatingSizeLarge: Boolean = false,
    val floatingFadeOn: Boolean = true,
    val floatingOpacityPercent: Int = 55,
    val allowOnLockScreen: Boolean = false,
)

data class AccessibilityServiceDetailUiState(
    val componentId: String = "",
    val label: String = "",
    val description: String = "",
    val enabled: Boolean = false,
    val shortcutEnabled: Boolean = false,
    val warningRequired: Boolean = true,
    val settingsActivityName: String? = null,
    val packageName: String = "",
)

// --- Security, Privacy & Backup ---

data class MoreSecurityPrivacyUiState(
    val activeDeviceAdminCount: Int = 0,
    val appPinningOn: Boolean = false,
    val enabledTrustAgentCount: Int = 0,
    val totalTrustAgentCount: Int = 0,
    val encryptionStatusLabel: String = "Encrypted",
    val backupSummary: String = "Off",
    val canOpenTrustedCredentials: Boolean = true,
    val canInstallCertificates: Boolean = true,
    val canClearCredentials: Boolean = false,
    val credentialsDisallowedByAdmin: Boolean = false,
    val deviceSecureForCredentials: Boolean = false,
)

data class TrustedCredentialItemUi(
    val alias: String,
    val userId: Int,
    val isSystem: Boolean,
    val subjectPrimary: String,
    val subjectSecondary: String = "",
    val issuerPrimary: String = "",
    val validFrom: String = "",
    val validUntil: String = "",
    val sha256Fingerprint: String = "",
    val enabled: Boolean = true,
    val needsApproval: Boolean = false,
    val encodedCert: ByteArray? = null,
)

data class TrustedCredentialsUiState(
    val systemCerts: List<TrustedCredentialItemUi> = emptyList(),
    val userCerts: List<TrustedCredentialItemUi> = emptyList(),
    val disallowedByAdmin: Boolean = false,
)

data class DeviceAdminItemUi(
    val componentName: String,
    val packageName: String,
    val label: String,
    val description: String,
    val active: Boolean,
    val isProfileOrDeviceOwner: Boolean = false,
)

data class AppPinningUiState(
    val enabled: Boolean = false,
    val askForPinBeforeUnpinning: Boolean = false,
    val deviceSecure: Boolean = false,
)

data class TrustAgentItemUi(
    val componentName: String,
    val label: String,
    val summary: String,
    val enabled: Boolean,
)

data class PrivacyDashboardUiState(
    val showClipboardAccessOn: Boolean = true,
    val showPasswordsOn: Boolean = false,
    val lockScreenSummary: String = "Show all",
    val backupSummary: String = "Off",
    val cameraToggleSupported: Boolean = false,
    val cameraAccessEnabled: Boolean = true,
    val cameraToggleDisallowedByAdmin: Boolean = false,
    val micToggleSupported: Boolean = false,
    val micAccessEnabled: Boolean = true,
    val micToggleDisallowedByAdmin: Boolean = false,
)

data class BackupUiState(
    val serviceActive: Boolean = false,
    val backupEnabled: Boolean = false,
    val autoRestoreEnabled: Boolean = false,
    val transportName: String = "",
    val destinationLabel: String = "No backup service configured",
    val hasConfigIntent: Boolean = false,
    val hasDataManagementIntent: Boolean = false,
    val dataManagementLabel: String = "Manage backup data",
)

// --- Location ---

data class LocationRecentAppUi(
    val packageName: String,
    val userId: Int,
    val label: String,
    val lastAccessTimeMs: Long,
    val timeSummary: String,
    val highBattery: Boolean = false,
    val isSystem: Boolean = false,
)

data class LocationRecentAccessUiState(
    val showSystem: Boolean = false,
    val entries: List<LocationRecentAppUi> = emptyList(),
)

data class LocationServicesUiState(
    val wifiScanningOn: Boolean = false,
    val bluetoothScanningOn: Boolean = false,
    val wifiScanningAvailable: Boolean = true,
    val bluetoothScanningAvailable: Boolean = true,
)

// --- Multiple Users ---

data class UserEntryUi(
    val id: Int,
    val name: String,
    val isCurrent: Boolean,
    val isAdmin: Boolean,
    val isGuest: Boolean,
    val isInitialized: Boolean = true,
    val isMain: Boolean = false,
    val hasCustomPhoto: Boolean = false,
    val callsAndSmsAllowed: Boolean = true,
    val canEditNameAndPhoto: Boolean = true,
    val canToggleAdmin: Boolean = false,
    val canToggleCallsAndSms: Boolean = false,
    val canDelete: Boolean = false,
    val isLastAdmin: Boolean = false,
)

data class MultipleUsersUiState(
    val supported: Boolean = true,
    val multiUserEnabled: Boolean = false,
    val addUsersWhenLocked: Boolean = false,
    val removeGuestOnExit: Boolean = true,
    val isAdminUser: Boolean = true,
    val canSwitchUsers: Boolean = true,
    val canAddUser: Boolean = true,
    val canAddGuest: Boolean = true,
    val currentUserId: Int = 0,
    val users: List<UserEntryUi> = emptyList(),
)

// --- Accounts & Credential Providers ---

data class CredentialProviderItemUi(
    val componentName: String,
    val packageName: String,
    val label: String,
    val isPrimary: Boolean,
    val isEnabled: Boolean,
    val isAutofillCapable: Boolean = false,
)

data class CredentialProvidersUiState(
    val credentialManagerSupported: Boolean = true,
    val primaryAutofillComponent: String? = null,
    val primaryAutofillLabel: String = "None",
    val providers: List<CredentialProviderItemUi> = emptyList(),
    val autofillServices: List<CredentialProviderItemUi> = emptyList(),
)

data class AuthenticatorTypeUi(
    val accountType: String,
    val label: String,
    val packageName: String,
)

data class AccountSyncAdapterUi(
    val authority: String,
    val label: String,
    val syncEnabled: Boolean,
    val syncingNow: Boolean = false,
    val lastSuccessTimeMs: Long = 0L,
)

data class AccountDetailUiState(
    val accountName: String = "",
    val accountType: String = "",
    val typeLabel: String = "",
    val masterAutoSyncOn: Boolean = true,
    val canRemoveAccount: Boolean = true,
    val syncAdapters: List<AccountSyncAdapterUi> = emptyList(),
)

// --- Languages, Regional Preferences, Voice Input, TTS ---

data class SystemLanguageItemUi(
    val languageTag: String,
    val displayName: String,
    val regionName: String,
)

data class AddLanguageOptionUi(
    val languageTag: String,
    val nativeName: String,
    val localizedName: String,
    val alreadyAdded: Boolean = false,
)

data class AppLanguageRowUi(
    val packageName: String,
    val userId: Int,
    val label: String,
    val currentLanguageLabel: String,
)

data class RegionalPreferencesUiState(
    val temperatureCode: String = "",
    val firstDayCode: String = "",
    val measurementCode: String = "",
)

data class VoiceInputItemUi(
    val componentName: String,
    val label: String,
    val selected: Boolean,
)

data class TtsEngineItemUi(
    val packageName: String,
    val label: String,
    val selected: Boolean,
    val hasSettingsIntent: Boolean = false,
)

data class TtsLocaleOptionUi(
    val languageTag: String,
    val label: String,
)

data class TtsUiState(
    val engines: List<TtsEngineItemUi> = emptyList(),
    val currentEnginePackage: String = "",
    val currentEngineLabel: String = "None",
    val currentLocaleTag: String = "",
    val currentLocaleLabel: String = "Use system language",
    val availableLocales: List<TtsLocaleOptionUi> = emptyList(),
    val speechRatePercent: Int = 50,
    val speechRateRaw: Int = 100,
    val pitchPercent: Int = 50,
    val pitchRaw: Int = 100,
)

// --- Virtual Keyboards ---

data class VirtualKeyboardItemUi(
    val id: String,
    val packageName: String,
    val label: String,
    val subtitle: String,
    val enabled: Boolean,
    val isSystem: Boolean,
    val isAlwaysChecked: Boolean,
    val allowedByAdmin: Boolean = true,
    val settingsActivityName: String? = null,
)

data class ManageKeyboardsUiState(
    val keyboards: List<VirtualKeyboardItemUi> = emptyList(),
    val currentDefaultId: String = "",
)

// --- Date & Time ---

data class DateTimeManualUiState(
    val autoTimeOn: Boolean = true,
    val autoTimeZoneOn: Boolean = true,
    val geoTzSupported: Boolean = false,
    val geoTzEnabled: Boolean = false,
    val epochMillis: Long = 0L,
    val timeZoneId: String = "UTC",
    val timeZoneDisplay: String = "GMT+00:00 Coordinated Universal Time",
)

data class TimeZoneOptionUi(
    val id: String,
    val displayName: String,
    val cityName: String,
    val gmtOffsetText: String,
    val offsetMillis: Int,
)
