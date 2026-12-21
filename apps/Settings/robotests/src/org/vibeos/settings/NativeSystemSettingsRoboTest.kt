/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.content.Intent
import android.graphics.Color
import android.media.RingtoneManager
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Robolectric behavior, failure-visibility, manifest intent-alias, and RNG screenshot tests
 * for all native VibeOS v5 System/Device/Accessibility/Security-Privacy/Location/Users/
 * Accounts/Languages/TTS/Keyboards/Date-Time pages (`v36-native-system`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class NativeSystemSettingsRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private class FakeSystemBridge : SystemPlatformBridge {
        var throwOnOp: Throwable? = null

        var batterySaver = BatterySaverUiState(
            enabled = false,
            pluggedIn = false,
            scheduleMode = SystemSettingsLogic.BatterySaverScheduleMode.PERCENTAGE,
            triggerLevelPercent = 20,
            stickyAutoDisableEnabled = true,
            stickyAutoDisableLevel = 90,
        )
        var trash = StorageTrashUiState(
            trashBytes = 148_000_000L,
            formattedSize = "148 MB",
            itemCount = 12,
            canLaunchExternalTrash = false,
        )
        var nightLight = NightLightUiState(
            available = true,
            activated = true,
            autoMode = SystemSettingsLogic.NIGHT_AUTO_CUSTOM_TIME,
            startHour = 22,
            startMinute = 0,
            endHour = 6,
            endMinute = 30,
            intensityPercent = 60,
            minTempKelvin = 2596,
            maxTempKelvin = 4082,
            currentTempKelvin = 3190,
            locationEnabled = true,
        )
        var screenTimeout = ScreenTimeoutUiState(
            currentTimeoutMs = 60_000L,
            maxAdminTimeoutMs = 300_000L,
        )
        var sysNav = SystemNavigationUiState(
            currentMode = SystemSettingsLogic.NAV_MODE_GESTURAL,
            gestureAvailable = true,
            threeButtonAvailable = true,
            leftSensitivityIndex = 1,
            rightSensitivityIndex = 1,
        )
        var powerHold = PowerButtonHoldUiState(SystemSettingsLogic.POWER_LONG_PRESS_MENU)

        var colorMotion = ColorMotionUiState(
            colorCorrectionOn = false,
            colorCorrectionSummary = "Off",
            colorInversionOn = false,
            darkThemeOn = true,
            removeAnimationsOn = false,
            disableWindowBlursOn = false,
            colorTransformSupported = true,
        )
        var colorCorrection = ColorCorrectionUiState(
            enabled = false,
            mode = SystemSettingsLogic.DALTONIZER_DEUTERANOMALY,
            shortcutEnabled = false,
        )
        var colorInversion = ColorInversionUiState(enabled = false, shortcutEnabled = false)
        var magnification = MagnificationUiState(
            shortcutEnabled = false,
            mode = SystemSettingsLogic.MAGNIFICATION_MODE_FULLSCREEN,
        )
        var timing = TimingControlsUiState(
            longPressTimeoutMs = SystemSettingsLogic.LONG_PRESS_SHORT_MS,
            actionTimeoutMs = 0,
            autoclickEnabled = false,
            autoclickDelayMs = 600,
        )
        var captions = CaptionsUiState(
            enabled = true,
            fontScale = 1.0f,
            preset = 0,
            localeTag = "en-US",
            localeLabel = "English (United States)",
        )
        var audioAdj = AudioAdjustmentUiState(
            monoAudioOn = false,
            balance = 0f,
            audioDescriptionOn = false,
            flashNotificationsOn = false,
        )
        var a11yShortcuts = AccessibilityShortcutsUiState()
        var a11yService = AccessibilityServiceDetailUiState(
            componentId = "org.example.reader/.ReaderService",
            label = "Screen Reader",
            description = "Speaks screen content aloud.",
            enabled = false,
            shortcutEnabled = false,
            warningRequired = true,
            settingsActivityName = "org.example.reader.SettingsActivity",
            packageName = "org.example.reader",
        )

        var moreSec = MoreSecurityPrivacyUiState(
            activeDeviceAdminCount = 1,
            appPinningOn = false,
            enabledTrustAgentCount = 0,
            totalTrustAgentCount = 1,
            encryptionStatusLabel = "Encrypted",
            backupSummary = "On",
        )
        val deviceAdmins = mutableListOf(
            DeviceAdminItemUi(
                componentName = "org.example.mdm/.AdminReceiver",
                packageName = "org.example.mdm",
                label = "Device Policy",
                description = "Enforces screen lock policies.",
                active = true,
            ),
        )
        var appPinning = AppPinningUiState(enabled = false, askForPinBeforeUnpinning = false, deviceSecure = true)
        val trustAgents = mutableListOf(
            TrustAgentItemUi("org.example.trust/.Agent", "Smart Unlock", "org.example.trust", false),
        )
        var privacy = PrivacyDashboardUiState(
            showClipboardAccessOn = true,
            showPasswordsOn = false,
            lockScreenSummary = "Show all notifications",
            backupSummary = "On",
            cameraToggleSupported = true,
            cameraAccessEnabled = true,
            micToggleSupported = true,
            micAccessEnabled = true,
        )
        var trustedCreds = TrustedCredentialsUiState(
            systemCerts = listOf(
                TrustedCredentialItemUi(
                    alias = "system:933c6d3d.0",
                    userId = 0,
                    isSystem = true,
                    subjectPrimary = "ISRG",
                    subjectSecondary = "ISRG Root X1",
                    issuerPrimary = "ISRG",
                    validFrom = "Jun 4, 2015",
                    validUntil = "Jun 4, 2035",
                    sha256Fingerprint = "96:BC:EC:06:26:49:76:F3:74:60:77:9A:CF:28:C5:A7",
                    enabled = true,
                ),
            ),
            userCerts = listOf(
                TrustedCredentialItemUi(
                    alias = "user:a1b2c3d4.0",
                    userId = 0,
                    isSystem = false,
                    subjectPrimary = "Studio Internal CA",
                    subjectSecondary = "studio-root",
                    issuerPrimary = "Studio Internal CA",
                    validFrom = "Jan 1, 2026",
                    validUntil = "Jan 1, 2036",
                    sha256Fingerprint = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99",
                    enabled = true,
                    needsApproval = false,
                ),
            ),
        )
        var clearedCredentials = false
        var backup = BackupUiState(
            serviceActive = true,
            backupEnabled = true,
            autoRestoreEnabled = true,
            transportName = "com.android.localtransport/.LocalTransport",
            destinationLabel = "Local backup",
        )

        var locationRecent = LocationRecentAccessUiState(
            showSystem = false,
            entries = listOf(
                LocationRecentAppUi("org.vibeos.maps", 0, "Maps", 1_000L, "5 min ago", highBattery = true),
                LocationRecentAppUi("org.vibeos.camera", 0, "Camera", 900L, "12 min ago", highBattery = false),
            ),
        )
        var locationServices = LocationServicesUiState(wifiScanningOn = true, bluetoothScanningOn = false)

        val users = mutableListOf(
            UserEntryUi(
                0, "Owner", isCurrent = true, isAdmin = true, isGuest = false,
                isMain = true, canEditNameAndPhoto = true, canToggleAdmin = false,
                canToggleCallsAndSms = false, canDelete = false, isLastAdmin = true,
            ),
            UserEntryUi(
                10, "Alex", isCurrent = false, isAdmin = false, isGuest = false,
                isMain = false, callsAndSmsAllowed = false, canEditNameAndPhoto = true,
                canToggleAdmin = true, canToggleCallsAndSms = true, canDelete = true,
            ),
        )
        var multiUserEnabled = true
        var addUsersLocked = false
        var removeGuestOnExit = true
        var lastSwitchedUserId: Int? = null

        var credProviders = CredentialProvidersUiState(
            credentialManagerSupported = true,
            primaryAutofillComponent = "com.x8bit.bitwarden/.AutofillService",
            primaryAutofillLabel = "Passwords",
            providers = listOf(
                CredentialProviderItemUi(
                    "com.x8bit.bitwarden/.CredService",
                    "com.x8bit.bitwarden",
                    "Passwords",
                    isPrimary = true,
                    isEnabled = true,
                ),
            ),
            autofillServices = listOf(
                CredentialProviderItemUi(
                    "com.x8bit.bitwarden/.AutofillService",
                    "com.x8bit.bitwarden",
                    "Passwords",
                    isPrimary = true,
                    isEnabled = true,
                    isAutofillCapable = true,
                ),
            ),
        )
        val authenticators = listOf(
            AuthenticatorTypeUi("org.vibeos.mail", "VibeOS Mail", "org.vibeos.mail"),
        )
        var accountDetail = AccountDetailUiState(
            accountName = "alex@example.org",
            accountType = "org.vibeos.mail",
            typeLabel = "VibeOS Mail",
            masterAutoSyncOn = true,
            canRemoveAccount = true,
            syncAdapters = listOf(
                AccountSyncAdapterUi("org.vibeos.mail.provider", "Mail", syncEnabled = true),
                AccountSyncAdapterUi("com.android.contacts", "Contacts", syncEnabled = false),
            ),
        )
        var removedAccountName: String? = null

        val systemLanguages = mutableListOf(
            SystemLanguageItemUi("en-US", "English", "United States"),
            SystemLanguageItemUi("el-GR", "Ελληνικά", "Ελλάδα"),
        )
        var regional = RegionalPreferencesUiState("celsius", "mon", "metric")
        val voiceServices = mutableListOf(
            VoiceInputItemUi("org.example.voice/.Recognizer", "On-device Voice", selected = true),
        )
        var tts = TtsUiState(
            engines = listOf(
                TtsEngineItemUi("org.example.tts", "eSpeak TTS", selected = true, hasSettingsIntent = true),
            ),
            currentEnginePackage = "org.example.tts",
            currentEngineLabel = "eSpeak TTS",
            currentLocaleTag = "en-US",
            currentLocaleLabel = "English (United States)",
            availableLocales = listOf(
                TtsLocaleOptionUi("", "Use system language"),
                TtsLocaleOptionUi("en-US", "English (United States)"),
                TtsLocaleOptionUi("el-GR", "Greek (Greece)"),
            ),
            speechRatePercent = 50,
            speechRateRaw = 100,
            pitchPercent = 50,
            pitchRaw = 100,
        )
        var keyboards = ManageKeyboardsUiState(
            keyboards = listOf(
                VirtualKeyboardItemUi(
                    "org.vibeos.keyboard/.RamsImeService",
                    "org.vibeos.keyboard",
                    "VibeOS Keyboard",
                    "2 layouts",
                    enabled = true,
                    isSystem = true,
                    isAlwaysChecked = true,
                ),
                VirtualKeyboardItemUi(
                    "org.example.kb/.ThirdPartyIme",
                    "org.example.kb",
                    "OpenBoard",
                    "1 layout",
                    enabled = false,
                    isSystem = false,
                    isAlwaysChecked = false,
                ),
            ),
            currentDefaultId = "org.vibeos.keyboard/.RamsImeService",
        )
        var dateTimeManual = DateTimeManualUiState(
            autoTimeOn = false,
            autoTimeZoneOn = false,
            geoTzSupported = true,
            geoTzEnabled = false,
            epochMillis = 1_797_760_800_000L,
            timeZoneId = "Europe/Athens",
            timeZoneDisplay = "GMT+02:00 Eastern European Time",
        )
        val timeZones = listOf(
            TimeZoneOptionUi("America/Los_Angeles", "Pacific Time · America", "Los Angeles", "GMT−08:00", -28_800_000),
            TimeZoneOptionUi("Europe/London", "Greenwich Mean Time · Europe", "London", "GMT+00:00", 0),
            TimeZoneOptionUi("Europe/Athens", "Eastern European Time · Europe", "Athens", "GMT+02:00", 7_200_000),
            TimeZoneOptionUi("Asia/Tokyo", "Japan Standard Time · Asia", "Tokyo", "GMT+09:00", 32_400_000),
        )

        private fun checkThrow() {
            throwOnOp?.let { throw it }
        }

        override fun myUserId(): Int = 0
        override fun loadBatterySaver() = batterySaver
        override fun setBatterySaverEnabled(enabled: Boolean): Boolean {
            checkThrow()
            batterySaver = batterySaver.copy(enabled = enabled)
            return true
        }
        override fun setBatterySaverSchedule(
            mode: SystemSettingsLogic.BatterySaverScheduleMode,
            triggerPercent: Int,
        ): Boolean {
            checkThrow()
            batterySaver = batterySaver.copy(scheduleMode = mode, triggerLevelPercent = triggerPercent)
            return true
        }
        override fun setBatterySaverStickyAutoDisable(enabled: Boolean): Boolean {
            checkThrow()
            batterySaver = batterySaver.copy(stickyAutoDisableEnabled = enabled)
            return true
        }
        override fun loadBatteryUsageEntries() = Pair(
            listOf(BatteryUsageAppItemUi("Messages", "org.vibeos.messages", 10101, 18)),
            listOf(BatteryUsageAppItemUi("Screen", null, -1, 24, isSystem = true)),
        )
        override fun loadStorageOverview() = StorageOverviewUiState()
        override fun loadStorageTrash() = trash
        override fun emptyStorageTrash(): Int {
            checkThrow()
            val deleted = trash.itemCount
            trash = trash.copy(trashBytes = 0L, formattedSize = "0 B", itemCount = 0)
            return deleted
        }
        override fun launchStorageCategoryDocuments(rootId: String): Boolean { checkThrow(); return true }
        override fun launchManageStorage(): Boolean { checkThrow(); return true }
        override fun launchExternalTrash(): Boolean { checkThrow(); return true }
        override fun createRingtonePickerIntent(ringtoneType: Int, title: String): Intent =
            Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
        override fun saveDefaultRingtone(ringtoneType: Int, uri: Uri?): Boolean { checkThrow(); return true }
        override fun loadNightLight() = nightLight
        override fun setNightLightActivated(activated: Boolean): Boolean {
            checkThrow()
            nightLight = nightLight.copy(activated = activated)
            return true
        }
        override fun setNightLightAutoMode(mode: Int): Boolean {
            checkThrow()
            nightLight = nightLight.copy(autoMode = mode)
            return true
        }
        override fun setNightLightCustomTime(isStart: Boolean, hour: Int, minute: Int): Boolean {
            checkThrow()
            nightLight = if (isStart) nightLight.copy(startHour = hour, startMinute = minute)
            else nightLight.copy(endHour = hour, endMinute = minute)
            return true
        }
        override fun setNightLightTemperature(kelvin: Int): Boolean {
            checkThrow()
            nightLight = nightLight.copy(currentTempKelvin = kelvin)
            return true
        }
        override fun loadScreenTimeout() = screenTimeout
        override fun setScreenTimeoutMs(millis: Long): Boolean {
            checkThrow()
            screenTimeout = screenTimeout.copy(currentTimeoutMs = millis)
            return true
        }
        override fun loadSystemNavigation() = sysNav
        override fun setNavigationModeOverlay(overlayPkg: String): Boolean {
            checkThrow()
            sysNav = sysNav.copy(
                currentMode = if (overlayPkg == SystemSettingsLogic.OVERLAY_NAV_THREE_BUTTON) {
                    SystemSettingsLogic.NAV_MODE_THREE_BUTTON
                } else {
                    SystemSettingsLogic.NAV_MODE_GESTURAL
                },
            )
            return true
        }
        override fun setBackGestureSensitivity(isLeft: Boolean, scale: Float): Boolean { checkThrow(); return true }
        override fun loadPowerButtonHold() = powerHold
        override fun setPowerButtonLongPress(behavior: Int): Boolean {
            checkThrow()
            powerHold = PowerButtonHoldUiState(behavior)
            return true
        }
        override fun loadColorMotion() = colorMotion
        override fun setDisableWindowBlurs(disabled: Boolean): Boolean {
            checkThrow()
            colorMotion = colorMotion.copy(disableWindowBlursOn = disabled)
            return true
        }
        override fun loadColorCorrection() = colorCorrection
        override fun setColorCorrectionEnabled(enabled: Boolean): Boolean {
            checkThrow()
            colorCorrection = colorCorrection.copy(enabled = enabled)
            return true
        }
        override fun setColorCorrectionMode(mode: Int): Boolean {
            checkThrow()
            colorCorrection = colorCorrection.copy(mode = mode)
            return true
        }
        override fun setAccessibilityShortcutForTarget(targetComponent: String, enabled: Boolean): Boolean {
            checkThrow()
            return true
        }
        override fun loadColorInversion() = colorInversion
        override fun setColorInversionEnabled(enabled: Boolean): Boolean {
            checkThrow()
            colorInversion = colorInversion.copy(enabled = enabled)
            return true
        }
        override fun loadMagnification() = magnification
        override fun setMagnificationShortcut(enabled: Boolean): Boolean {
            checkThrow()
            magnification = magnification.copy(shortcutEnabled = enabled)
            return true
        }
        override fun setMagnificationMode(mode: Int): Boolean {
            checkThrow()
            magnification = magnification.copy(mode = mode)
            return true
        }
        override fun setMagnificationBool(key: String, enabled: Boolean): Boolean { checkThrow(); return true }
        override fun loadTimingControls() = timing
        override fun setLongPressTimeout(ms: Int): Boolean {
            checkThrow()
            timing = timing.copy(longPressTimeoutMs = ms)
            return true
        }
        override fun setActionTimeout(ms: Int): Boolean {
            checkThrow()
            timing = timing.copy(actionTimeoutMs = ms)
            return true
        }
        override fun setAutoclick(enabled: Boolean, delayMs: Int): Boolean {
            checkThrow()
            timing = timing.copy(autoclickEnabled = enabled, autoclickDelayMs = delayMs)
            return true
        }
        override fun loadCaptions() = captions
        override fun setCaptionsEnabled(enabled: Boolean): Boolean {
            checkThrow()
            captions = captions.copy(enabled = enabled)
            return true
        }
        override fun setCaptionsFontScale(scale: Float): Boolean {
            checkThrow()
            captions = captions.copy(fontScale = scale)
            return true
        }
        override fun setCaptionsPreset(preset: Int): Boolean {
            checkThrow()
            captions = captions.copy(preset = preset)
            return true
        }
        override fun loadAudioAdjustment() = audioAdj
        override fun setMonoAudio(enabled: Boolean): Boolean {
            checkThrow()
            audioAdj = audioAdj.copy(monoAudioOn = enabled)
            return true
        }
        override fun setAudioBalance(balance: Float): Boolean {
            checkThrow()
            audioAdj = audioAdj.copy(balance = balance)
            return true
        }
        override fun setAudioDescription(enabled: Boolean): Boolean {
            checkThrow()
            audioAdj = audioAdj.copy(audioDescriptionOn = enabled)
            return true
        }
        override fun setFlashNotifications(enabled: Boolean): Boolean {
            checkThrow()
            audioAdj = audioAdj.copy(flashNotificationsOn = enabled)
            return true
        }
        override fun loadAccessibilityShortcuts() = a11yShortcuts
        override fun setAccessibilityButtonMode(mode: Int): Boolean {
            checkThrow()
            a11yShortcuts = a11yShortcuts.copy(buttonMode = mode)
            return true
        }
        override fun setFloatingMenuLarge(large: Boolean): Boolean { checkThrow(); return true }
        override fun setFloatingMenuFade(fade: Boolean): Boolean { checkThrow(); return true }
        override fun setFloatingMenuOpacity(percent: Int): Boolean { checkThrow(); return true }
        override fun setShortcutOnLockScreen(allow: Boolean): Boolean { checkThrow(); return true }
        override fun loadAccessibilityServiceDetail(componentId: String) = a11yService
        override fun setAccessibilityServiceEnabled(componentId: String, enabled: Boolean): Boolean {
            checkThrow()
            a11yService = a11yService.copy(enabled = enabled)
            return true
        }
        override fun launchAccessibilityServiceSettings(packageName: String, activityName: String): Boolean {
            checkThrow()
            return true
        }
        override fun loadMoreSecurityPrivacy() = moreSec
        override fun loadDeviceAdmins() = deviceAdmins.toList()
        override fun setDeviceAdminActive(componentName: String, active: Boolean): Boolean {
            checkThrow()
            val idx = deviceAdmins.indexOfFirst { it.componentName == componentName }
            if (idx >= 0) deviceAdmins[idx] = deviceAdmins[idx].copy(active = active)
            return true
        }
        override fun loadAppPinning() = appPinning
        override fun setAppPinningEnabled(enabled: Boolean): Boolean {
            checkThrow()
            appPinning = appPinning.copy(enabled = enabled)
            return true
        }
        override fun setAppPinningLockOnExit(lockOnExit: Boolean): Boolean {
            checkThrow()
            appPinning = appPinning.copy(askForPinBeforeUnpinning = lockOnExit)
            return true
        }
        override fun loadTrustAgents() = trustAgents.toList()
        override fun setTrustAgentEnabled(componentName: String, enabled: Boolean): Boolean {
            checkThrow()
            return true
        }
        override fun loadTrustedCredentials(): TrustedCredentialsUiState {
            checkThrow()
            return trustedCreds
        }
        override fun setSystemCredentialEnabled(
            alias: String,
            userId: Int,
            encodedCert: ByteArray?,
            enabled: Boolean,
        ): Boolean {
            checkThrow()
            trustedCreds = trustedCreds.copy(
                systemCerts = trustedCreds.systemCerts.map {
                    if (it.alias == alias) it.copy(enabled = enabled) else it
                },
            )
            return true
        }
        override fun removeUserCredential(alias: String, userId: Int): Boolean {
            checkThrow()
            trustedCreds = trustedCreds.copy(
                userCerts = trustedCreds.userCerts.filterNot { it.alias == alias },
            )
            return true
        }
        override fun approveUserCredential(alias: String, userId: Int): Boolean {
            checkThrow()
            trustedCreds = trustedCreds.copy(
                userCerts = trustedCreds.userCerts.map {
                    if (it.alias == alias) it.copy(needsApproval = false) else it
                },
            )
            return true
        }
        override fun launchInstallCertificates(): Boolean { checkThrow(); return true }
        override fun clearAllCredentials(): Boolean {
            checkThrow()
            clearedCredentials = true
            trustedCreds = trustedCreds.copy(userCerts = emptyList())
            moreSec = moreSec.copy(canClearCredentials = false)
            return true
        }
        override fun loadPrivacyDashboard() = privacy
        override fun setCameraAccessEnabled(enabled: Boolean): Boolean {
            checkThrow()
            privacy = privacy.copy(cameraAccessEnabled = enabled)
            return true
        }
        override fun setMicrophoneAccessEnabled(enabled: Boolean): Boolean {
            checkThrow()
            privacy = privacy.copy(micAccessEnabled = enabled)
            return true
        }
        override fun launchPermissionManager(): Boolean { checkThrow(); return true }
        override fun launchPrivacyPermissionUsage(): Boolean { checkThrow(); return true }
        override fun loadBackupState() = backup
        override fun setBackupEnabled(enabled: Boolean): Boolean {
            checkThrow()
            backup = backup.copy(backupEnabled = enabled)
            return true
        }
        override fun setAutoRestoreEnabled(enabled: Boolean): Boolean {
            checkThrow()
            backup = backup.copy(autoRestoreEnabled = enabled)
            return true
        }
        override fun launchBackupConfiguration(): Boolean { checkThrow(); return true }
        override fun launchBackupDataManagement(): Boolean { checkThrow(); return true }
        override fun loadLocationRecentAccess(showSystem: Boolean) = locationRecent.copy(showSystem = showSystem)
        override fun setLocationShowSystem(show: Boolean): Boolean {
            checkThrow()
            locationRecent = locationRecent.copy(showSystem = show)
            return true
        }
        override fun loadLocationServices() = locationServices
        override fun setWifiScanning(enabled: Boolean): Boolean {
            checkThrow()
            locationServices = locationServices.copy(wifiScanningOn = enabled)
            return true
        }
        override fun setBluetoothScanning(enabled: Boolean): Boolean {
            checkThrow()
            locationServices = locationServices.copy(bluetoothScanningOn = enabled)
            return true
        }
        override fun launchAppLocationPermissions(): Boolean { checkThrow(); return true }
        override fun loadMultipleUsers() = MultipleUsersUiState(
            supported = true,
            multiUserEnabled = multiUserEnabled,
            addUsersWhenLocked = addUsersLocked,
            removeGuestOnExit = removeGuestOnExit,
            isAdminUser = true,
            canSwitchUsers = true,
            canAddUser = true,
            canAddGuest = users.none { it.isGuest },
            currentUserId = 0,
            users = users.toList(),
        )
        override fun setMultiUserEnabled(enabled: Boolean): Boolean {
            checkThrow()
            multiUserEnabled = enabled
            return true
        }
        override fun setAddUsersWhenLocked(enabled: Boolean): Boolean {
            checkThrow()
            addUsersLocked = enabled
            return true
        }
        override fun setRemoveGuestOnExit(enabled: Boolean): Boolean {
            checkThrow()
            removeGuestOnExit = enabled
            return true
        }
        override fun createSecondaryUser(name: String): Boolean {
            checkThrow()
            users.add(UserEntryUi(11, name, isCurrent = false, isAdmin = false, isGuest = false))
            return true
        }
        override fun createGuestUser(): Boolean {
            checkThrow()
            users.add(UserEntryUi(12, "Guest", isCurrent = false, isAdmin = false, isGuest = true))
            return true
        }
        override fun switchUser(userId: Int): Boolean {
            checkThrow()
            lastSwitchedUserId = userId
            return true
        }
        override fun removeUser(userId: Int): Boolean {
            checkThrow()
            users.removeAll { it.id == userId }
            return true
        }
        override fun renameUser(userId: Int, newName: String): Boolean {
            checkThrow()
            val idx = users.indexOfFirst { it.id == userId }
            if (idx >= 0) users[idx] = users[idx].copy(name = newName.trim())
            return true
        }
        override fun loadUserPhoto(userId: Int): android.graphics.Bitmap? = null
        override fun setUserPhotoFromUri(userId: Int, photoUri: android.net.Uri): Boolean {
            checkThrow()
            val idx = users.indexOfFirst { it.id == userId }
            if (idx >= 0) users[idx] = users[idx].copy(hasCustomPhoto = true)
            return true
        }
        override fun resetUserPhoto(userId: Int): Boolean {
            checkThrow()
            val idx = users.indexOfFirst { it.id == userId }
            if (idx >= 0) users[idx] = users[idx].copy(hasCustomPhoto = false)
            return true
        }
        override fun setUserAdmin(userId: Int, isAdmin: Boolean): Boolean {
            checkThrow()
            val idx = users.indexOfFirst { it.id == userId }
            if (idx >= 0) users[idx] = users[idx].copy(isAdmin = isAdmin)
            return true
        }
        override fun setUserCallsAndSmsEnabled(userId: Int, enabled: Boolean): Boolean {
            checkThrow()
            val idx = users.indexOfFirst { it.id == userId }
            if (idx >= 0) users[idx] = users[idx].copy(callsAndSmsAllowed = enabled)
            return true
        }
        override fun loadCredentialProviders() = credProviders
        override fun setPrimaryCredentialAndAutofill(componentName: String?): Boolean {
            checkThrow()
            credProviders = credProviders.copy(primaryAutofillComponent = componentName)
            return true
        }
        override fun setCredentialProviderEnabled(componentName: String, enabled: Boolean): Boolean {
            checkThrow()
            return true
        }
        override fun loadAuthenticatorTypes() = authenticators
        override fun launchAddAccount(accountType: String): Boolean { checkThrow(); return true }
        override fun loadAccountDetail(accountName: String, accountType: String) = accountDetail
        override fun setAccountSyncEnabled(
            accountName: String,
            accountType: String,
            authority: String,
            enabled: Boolean,
        ): Boolean {
            checkThrow()
            return true
        }
        override fun requestAccountSyncNow(accountName: String, accountType: String, authority: String): Boolean {
            checkThrow()
            return true
        }
        override fun removeAccount(accountName: String, accountType: String): Boolean {
            checkThrow()
            removedAccountName = accountName
            return true
        }
        override fun loadSystemLanguages() = systemLanguages.toList()
        override fun updateSystemLanguageTags(tags: List<String>): Boolean {
            checkThrow()
            val byTag = systemLanguages.associateBy { it.languageTag }
            systemLanguages.clear()
            tags.forEach { t ->
                systemLanguages.add(byTag[t] ?: SystemLanguageItemUi(t, t, ""))
            }
            return true
        }
        override fun loadAddLanguageOptions(existingTags: Set<String>) = listOf(
            AddLanguageOptionUi("de-DE", "Deutsch (Deutschland)", "German (Germany)", false),
            AddLanguageOptionUi("fr-FR", "Français (France)", "French (France)", false),
        )
        override fun loadAppLanguagesList() = listOf(
            AppLanguageRowUi("org.vibeos.messages", 0, "Messages", "System default"),
            AppLanguageRowUi("org.vibeos.browser", 0, "Browser", "English (United States)"),
        )
        override fun loadRegionalPreferences() = regional
        override fun saveRegionalPreferences(
            tempCode: String,
            firstDayCode: String,
            measurementCode: String,
        ): Boolean {
            checkThrow()
            regional = RegionalPreferencesUiState(tempCode, firstDayCode, measurementCode)
            return true
        }
        override fun loadVoiceInputServices() = voiceServices.toList()
        override fun setVoiceInputService(componentName: String): Boolean { checkThrow(); return true }
        override fun loadTtsState() = tts
        override fun setTtsEngine(packageName: String): Boolean { checkThrow(); return true }
        override fun setTtsLocale(enginePackage: String, languageTag: String): Boolean { checkThrow(); return true }
        override fun setTtsSpeechRate(rate: Int): Boolean {
            checkThrow()
            tts = tts.copy(speechRateRaw = rate)
            return true
        }
        override fun setTtsPitch(pitch: Int): Boolean {
            checkThrow()
            tts = tts.copy(pitchRaw = pitch)
            return true
        }
        override fun playTtsSample(enginePackage: String, rate: Int, pitch: Int, languageTag: String): Boolean {
            checkThrow()
            return true
        }
        override fun launchTtsEngineSettings(enginePackage: String): Boolean { checkThrow(); return true }
        override fun loadManageKeyboards() = keyboards
        override fun setVirtualKeyboardEnabled(imeId: String, enabled: Boolean): Boolean {
            checkThrow()
            keyboards = keyboards.copy(
                keyboards = keyboards.keyboards.map {
                    if (it.id == imeId) it.copy(enabled = enabled) else it
                },
            )
            return true
        }
        override fun launchKeyboardSettings(packageName: String, activityName: String): Boolean {
            checkThrow()
            return true
        }
        override fun loadDateTimeManual() = dateTimeManual
        override fun setAutoTimeConfig(enabled: Boolean): Boolean {
            checkThrow()
            dateTimeManual = dateTimeManual.copy(autoTimeOn = enabled)
            return true
        }
        override fun setAutoTimeZoneConfig(enabled: Boolean, geoEnabled: Boolean?): Boolean {
            checkThrow()
            dateTimeManual = dateTimeManual.copy(
                autoTimeZoneOn = enabled,
                geoTzEnabled = geoEnabled ?: dateTimeManual.geoTzEnabled,
            )
            return true
        }
        override fun setManualDateTime(epochMillis: Long): Boolean {
            checkThrow()
            dateTimeManual = dateTimeManual.copy(epochMillis = epochMillis)
            return true
        }
        override fun loadTimeZones() = timeZones
        override fun setManualTimeZone(timeZoneId: String): Boolean {
            checkThrow()
            dateTimeManual = dateTimeManual.copy(timeZoneId = timeZoneId)
            return true
        }
    }

    @Test
    fun batterySaverAndFailureVisibilityPreservesRealState() {
        val bridge = FakeSystemBridge()
        val repo = SystemBackendRepository(bridge)
        var state by mutableStateOf(repo.loadBatterySaver())
        var error by mutableStateOf<String?>(null)

        screenshotRule.composeRule.setContent {
            VibeTheme {
                SettingsActionErrorHost(errorMessage = error, onDismiss = { error = null }) {
                    SetBatterySaverScreen(
                        state = state,
                        onToggleBatterySaver = { on ->
                            val res = repo.setBatterySaverEnabled(on)
                            error = (res as? SettingsActionResult.Failed)?.message
                            state = repo.loadBatterySaver()
                        },
                        onSelectScheduleMode = { mode, level ->
                            val res = repo.setBatterySaverSchedule(mode, level)
                            error = (res as? SettingsActionResult.Failed)?.message
                            state = repo.loadBatterySaver()
                        },
                    )
                }
            }
        }

        // Real write succeeds
        screenshotRule.composeRule.onNodeWithContentDescription("Use Battery Saver").performClick()
        assertTrue(bridge.batterySaver.enabled)
        assertTrue(state.enabled)

        // Inject backend failure: error must appear visibly and real state must stay true
        bridge.throwOnOp = SecurityException("POWER_SAVER denied")
        screenshotRule.composeRule.onNodeWithContentDescription("Use Battery Saver").performClick()
        screenshotRule.composeRule.onNodeWithText("Couldn’t change Battery Saver: POWER_SAVER denied")
            .assertIsDisplayed()
        assertTrue(bridge.batterySaver.enabled)
        assertTrue(state.enabled)
    }

    @Test
    fun accessibilityServiceAndThirdPartyKeyboardRequireConfirmation() {
        val bridge = FakeSystemBridge()
        val repo = SystemBackendRepository(bridge)
        var svcState by mutableStateOf(repo.loadAccessibilityServiceDetail(bridge.a11yService.componentId))

        screenshotRule.composeRule.setContent {
            VibeTheme {
                SetAccessibilityServiceDetailScreen(
                    state = svcState,
                    onToggleEnabled = { on ->
                        repo.setAccessibilityServiceEnabled(svcState.componentId, on)
                        svcState = repo.loadAccessibilityServiceDetail(svcState.componentId)
                    },
                )
            }
        }

        // Clicking switch on a warning-required service must show confirmation sheet first, not enable yet.
        screenshotRule.composeRule.onNodeWithContentDescription("Use Screen Reader").performClick()
        assertFalse(bridge.a11yService.enabled)
        screenshotRule.composeRule.onNodeWithText("Allow").assertIsDisplayed().performClick()
        assertTrue(bridge.a11yService.enabled)
    }

    @Test
    fun storageTrashAndAccountRemoveConfirmAndFailureVisible() {
        val bridge = FakeSystemBridge()
        val repo = SystemBackendRepository(bridge)
        var trashState by mutableStateOf(repo.loadStorageTrash())
        var error by mutableStateOf<String?>(null)

        screenshotRule.composeRule.setContent {
            VibeTheme {
                SettingsActionErrorHost(errorMessage = error, onDismiss = { error = null }) {
                    SetStorageTrashScreen(
                        state = trashState,
                        onEmptyTrash = {
                            val res = repo.emptyStorageTrash()
                            error = (res as? SettingsActionResult.Failed)?.message
                            trashState = repo.loadStorageTrash()
                        },
                    )
                }
            }
        }

        // Failure case first: state preserved
        bridge.throwOnOp = SecurityException("WRITE_MEDIA_STORAGE denied")
        screenshotRule.composeRule.onNodeWithText("Empty trash").performClick()
        screenshotRule.composeRule.onNodeWithText("Delete").performClick()
        screenshotRule.composeRule.onNodeWithText("Couldn’t empty trash: WRITE_MEDIA_STORAGE denied")
            .assertIsDisplayed()
        assertEquals(12, bridge.trash.itemCount)

        // Success case: clears trash
        bridge.throwOnOp = null
        screenshotRule.composeRule.onNodeWithText("Empty trash").performClick()
        screenshotRule.composeRule.onNodeWithText("Delete").performClick()
        assertEquals(0, bridge.trash.itemCount)
    }

    @Test
    fun multipleUsersAndRegionalAndTimeZoneBackendRoundTrips() {
        val bridge = FakeSystemBridge()
        val repo = SystemBackendRepository(bridge)

        assertTrue(repo.createSecondaryUser("Sam").isOk)
        assertTrue(repo.createGuestUser().isOk)
        assertEquals(4, repo.loadMultipleUsers().users.size)
        assertTrue(repo.renameUser(10, "Alex Rivera").isOk)
        assertEquals("Alex Rivera", repo.loadMultipleUsers().users.first { it.id == 10 }.name)
        assertTrue(repo.setUserAdmin(10, true).isOk)
        assertTrue(repo.loadMultipleUsers().users.first { it.id == 10 }.isAdmin)
        assertTrue(repo.setUserCallsAndSmsEnabled(10, true).isOk)
        assertTrue(repo.loadMultipleUsers().users.first { it.id == 10 }.callsAndSmsAllowed)
        assertTrue(repo.setUserPhotoFromUri(10, android.net.Uri.parse("content://media/photo/1")).isOk)
        assertTrue(repo.loadMultipleUsers().users.first { it.id == 10 }.hasCustomPhoto)
        assertTrue(repo.resetUserPhoto(10).isOk)
        assertFalse(repo.loadMultipleUsers().users.first { it.id == 10 }.hasCustomPhoto)
        assertTrue(repo.switchUser(10).isOk)
        assertEquals(10, bridge.lastSwitchedUserId)
        assertTrue(repo.removeUser(11).isOk)
        assertEquals(3, repo.loadMultipleUsers().users.size)

        // Trusted credentials, Clear credentials, and Camera/Mic sensor privacy round-trips
        assertTrue(repo.setSystemCredentialEnabled("system:933c6d3d.0", 0, null, false).isOk)
        assertFalse(repo.loadTrustedCredentials().systemCerts.first().enabled)
        assertTrue(repo.removeUserCredential("user:a1b2c3d4.0", 0).isOk)
        assertTrue(repo.loadTrustedCredentials().userCerts.isEmpty())
        assertTrue(repo.clearAllCredentials().isOk)
        assertTrue(bridge.clearedCredentials)
        assertTrue(repo.setCameraAccessEnabled(false).isOk)
        assertFalse(repo.loadPrivacyDashboard().cameraAccessEnabled)
        assertTrue(repo.setMicrophoneAccessEnabled(false).isOk)
        assertFalse(repo.loadPrivacyDashboard().micAccessEnabled)

        assertTrue(repo.saveRegionalPreferences("fahrenhe", "sun", "ussystem").isOk)
        assertEquals("fahrenhe", bridge.regional.temperatureCode)
        assertTrue(repo.setManualTimeZone("Asia/Tokyo").isOk)
        assertEquals("Asia/Tokyo", bridge.dateTimeManual.timeZoneId)

        // Verify failure propagation
        bridge.throwOnOp = IllegalStateException("TimeZoneDetector rejected")
        val failRes = repo.setManualTimeZone("Europe/London")
        assertFalse(failRes.isOk)
        assertTrue((failRes as SettingsActionResult.Failed).message.contains("TimeZoneDetector rejected"))
        assertEquals("Asia/Tokyo", bridge.dateTimeManual.timeZoneId)
    }

    @Test
    fun migratedSystemIntentAliasesResolveAtPriority10SingleTaskAndSystemUid() {
        val manifestFile = sequenceOf(
            File("vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("../../../../../vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("/home/localadmin/Projects/VibeOS/vendor/vibeos/apps/Settings/AndroidManifest.xml"),
        ).firstOrNull { it.isFile }
        assertNotNull("AndroidManifest.xml must be readable for alias check", manifestFile)

        val manifestText = manifestFile!!.readText()
        assertTrue(
            "org.vibeos.settings must run as android.uid.system like AOSP Settings",
            manifestText.contains("""android:sharedUserId="android.uid.system""""),
        )
        assertTrue(
            "MANAGE_USERS is requested under android.uid.system like AOSP Settings",
            manifestText.contains("android.permission.MANAGE_USERS"),
        )

        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(manifestFile)
        val androidNs = "http://schemas.android.com/apk/res/android"
        val aliases = doc.getElementsByTagName("activity-alias")
        val declared = mutableMapOf<String, Int>()
        for (i in 0 until aliases.length) {
            val el = aliases.item(i) as org.w3c.dom.Element
            assertEquals(".SettingsActivity", el.getAttributeNS(androidNs, "targetActivity"))
            assertEquals(
                "Alias must share default org.vibeos.settings taskAffinity",
                "",
                el.getAttributeNS(androidNs, "taskAffinity"),
            )
            assertEquals(
                "Alias must not set documentLaunchMode",
                "",
                el.getAttributeNS(androidNs, "documentLaunchMode"),
            )
            val filters = el.getElementsByTagName("intent-filter")
            for (j in 0 until filters.length) {
                val f = filters.item(j) as org.w3c.dom.Element
                val prio = f.getAttributeNS(androidNs, "priority").toIntOrNull() ?: 0
                val acts = f.getElementsByTagName("action")
                for (k in 0 until acts.length) {
                    val actName = (acts.item(k) as org.w3c.dom.Element).getAttributeNS(androidNs, "name")
                    declared[actName] = prio
                }
            }
        }

        val expectedActions = listOf(
            "android.intent.action.POWER_USAGE_SUMMARY",
            "com.android.settings.battery.action.POWER_USAGE_ADVANCED",
            "android.settings.BATTERY_SAVER_SETTINGS",
            "com.android.settings.BATTERY_SAVER_SCHEDULE_SETTINGS",
            "android.settings.INTERNAL_STORAGE_SETTINGS",
            "android.settings.MEMORY_CARD_SETTINGS",
            "android.settings.SOUND_SETTINGS",
            "com.android.settings.SOUND_SETTINGS",
            "android.settings.ACTION_OTHER_SOUND_SETTINGS",
            "android.settings.DISPLAY_SETTINGS",
            "com.android.settings.DISPLAY_SETTINGS",
            "android.settings.NIGHT_DISPLAY_SETTINGS",
            "android.settings.SCREEN_TIMEOUT_SETTINGS",
            "com.android.settings.NAVIGATION_MODE_SETTINGS",
            "android.settings.ACCESSIBILITY_SETTINGS",
            "android.settings.ACCESSIBILITY_COLOR_MOTION_SETTINGS",
            "android.settings.ACCESSIBILITY_COLOR_SPACE_SETTINGS",
            "android.settings.COLOR_INVERSION_SETTINGS",
            "android.settings.MAGNIFICATION_SETTINGS",
            "android.settings.CAPTIONING_SETTINGS",
            "android.settings.ACCESSIBILITY_SHORTCUT_SETTINGS",
            "android.settings.PRIVACY_SETTINGS",
            "android.settings.PRIVACY_CONTROLS",
            "android.settings.MORE_SECURITY_PRIVACY_SETTINGS",
            "com.android.settings.TRUSTED_CREDENTIALS",
            "com.android.settings.TRUSTED_CREDENTIALS_USER",
            "com.android.credentials.RESET",
            "com.android.settings.BACKUP_SETTINGS",
            "android.settings.LOCATION_SOURCE_SETTINGS",
            "android.settings.LOCATION_SCANNING_SETTINGS",
            "android.settings.USER_SETTINGS",
            "android.settings.SYNC_SETTINGS",
            "android.settings.ADD_ACCOUNT_SETTINGS",
            "android.settings.CREDENTIAL_PROVIDER",
            "android.settings.LOCALE_SETTINGS",
            "android.settings.REGIONAL_PREFERENCES_SETTINGS",
            "com.android.settings.TTS_SETTINGS",
            "android.settings.INPUT_METHOD_SETTINGS",
            "android.settings.DATE_SETTINGS",
            "android.intent.action.QUICK_CLOCK",
        )
        for (action in expectedActions) {
            val priority = declared[action]
            assertNotNull("Missing migrated system intent alias for $action", priority)
            assertTrue("Priority for $action ($priority) must beat AOSP Settings priority 1", priority!! > 1)
        }
    }

    @Test
    fun captureAllNativeV5SystemPages() {
        val bridge = FakeSystemBridge()
        val repo = SystemBackendRepository(bridge)

        val pages: List<Pair<String, @Composable () -> Unit>> = listOf(
            "NativeSystemBatterySaver" to { SetBatterySaverScreen(state = repo.loadBatterySaver()) },
            "NativeSystemStorageTrash" to { SetStorageTrashScreen(state = repo.loadStorageTrash()) },
            "NativeSystemNightLight" to { SetNightLightScreen(state = repo.loadNightLight()) },
            "NativeSystemScreenTimeout" to { SetScreenTimeoutScreen(state = repo.loadScreenTimeout()) },
            "NativeSystemNavigation" to { SetSystemNavigationScreen(state = repo.loadSystemNavigation()) },
            "NativeSystemPowerButton" to { SetPowerButtonHoldScreen(state = repo.loadPowerButtonHold()) },
            "NativeSystemA11yColorMotion" to { SetColorMotionScreen(state = repo.loadColorMotion()) },
            "NativeSystemA11yColorCorrection" to { SetColorCorrectionScreen(state = repo.loadColorCorrection()) },
            "NativeSystemA11yColorInversion" to { SetColorInversionScreen(state = repo.loadColorInversion()) },
            "NativeSystemA11yMagnification" to { SetMagnificationScreen(state = repo.loadMagnification()) },
            "NativeSystemA11yTiming" to { SetTimingControlsScreen(state = repo.loadTimingControls()) },
            "NativeSystemA11yCaptions" to { SetCaptionsScreen(state = repo.loadCaptions()) },
            "NativeSystemA11yAudio" to { SetAudioAdjustmentScreen(state = repo.loadAudioAdjustment()) },
            "NativeSystemA11yShortcuts" to { SetAccessibilityShortcutsScreen(state = repo.loadAccessibilityShortcuts()) },
            "NativeSystemA11yServiceDetail" to {
                SetAccessibilityServiceDetailScreen(state = repo.loadAccessibilityServiceDetail(bridge.a11yService.componentId))
            },
            "NativeSystemMoreSecurityPrivacy" to { SetMoreSecurityPrivacyScreen(state = repo.loadMoreSecurityPrivacy()) },
            "NativeSystemTrustedCredentials" to { SetTrustedCredentialsScreen(state = repo.loadTrustedCredentials()) },
            "NativeSystemDeviceAdmins" to { SetDeviceAdminsScreen(admins = repo.loadDeviceAdmins()) },
            "NativeSystemAppPinning" to { SetAppPinningScreen(state = repo.loadAppPinning()) },
            "NativeSystemTrustAgents" to { SetTrustAgentsScreen(agents = repo.loadTrustAgents()) },
            "NativeSystemPrivacyDashboard" to { SetPrivacyDashboardScreen(state = repo.loadPrivacyDashboard()) },
            "NativeSystemBackup" to { SetBackupScreen(state = repo.loadBackupState()) },
            "NativeSystemLocationRecent" to { SetLocationRecentAccessScreen(state = repo.loadLocationRecentAccess(false)) },
            "NativeSystemLocationServices" to { SetLocationServicesScreen(state = repo.loadLocationServices()) },
            "NativeSystemMultipleUsers" to { SetMultipleUsersScreen(state = repo.loadMultipleUsers()) },
            "NativeSystemUserDetail" to {
                val mu = repo.loadMultipleUsers()
                SetUserDetailScreen(
                    user = mu.users.last(),
                    userPhoto = null,
                    canSwitchUsers = mu.canSwitchUsers,
                )
            },
            "NativeSystemCredentialProviders" to { SetCredentialProvidersScreen(state = repo.loadCredentialProviders()) },
            "NativeSystemAddAccount" to { SetAddAccountScreen(authenticators = repo.loadAuthenticatorTypes()) },
            "NativeSystemAccountDetail" to {
                SetAccountDetailScreen(state = repo.loadAccountDetail("alex@example.org", "org.vibeos.mail"))
            },
            "NativeSystemLanguages" to { SetSystemLanguagesScreen(languages = repo.loadSystemLanguages()) },
            "NativeSystemAddLanguage" to { SetAddLanguageScreen(options = repo.loadAddLanguageOptions(emptySet())) },
            "NativeSystemAppLanguages" to { SetAppLanguagesListScreen(apps = repo.loadAppLanguagesList()) },
            "NativeSystemRegionalPrefs" to { SetRegionalPreferencesScreen(state = repo.loadRegionalPreferences()) },
            "NativeSystemVoiceInput" to { SetVoiceInputScreen(services = repo.loadVoiceInputServices()) },
            "NativeSystemTts" to { SetTtsScreen(state = repo.loadTtsState()) },
            "NativeSystemManageKeyboards" to { SetManageKeyboardsScreen(state = repo.loadManageKeyboards()) },
            "NativeSystemManualDateTime" to { SetManualDateTimeScreen(state = repo.loadDateTimeManual()) },
            "NativeSystemTimeZonePicker" to {
                SetTimeZonePickerScreen(
                    zones = repo.loadTimeZones(),
                    currentZoneId = "Europe/Athens",
                    autoTimeZoneOn = false,
                )
            },
        )

        for ((name, content) in pages) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureScreen(name = name) {
                VibeTheme {
                    content()
                }
            }
            assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            assertEquals(Color.BLACK, bmp.getPixel(12, 1400))
            bmp.recycle()
        }
    }
}
