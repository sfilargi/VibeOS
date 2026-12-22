/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.accessibilityservice.AccessibilityServiceInfo
import android.accounts.Account
import android.accounts.AccountManager
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.admin.DeviceAdminInfo
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.app.backup.IBackupManager
import android.app.time.Capabilities
import android.app.time.TimeConfiguration
import android.app.time.TimeManager
import android.app.time.TimeZoneConfiguration
import android.app.timedetector.TimeDetector
import android.app.timezonedetector.TimeZoneDetector
import android.app.usage.StorageStatsManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.om.IOverlayManager
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.credentials.CredentialManager
import android.credentials.SetEnabledProvidersException
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.SensorPrivacyManager
import android.hardware.display.ColorDisplayManager
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.net.VpnManager
import android.net.http.SslCertificate
import android.net.wifi.WifiManager
import android.os.BatteryConsumer
import android.os.BatteryManager
import android.os.BatteryStatsManager
import android.os.BatteryUsageStatsQuery
import android.os.Bundle
import android.os.Environment
import android.os.LocaleList
import android.os.OutcomeReceiver
import android.os.PowerManager
import android.os.ServiceManager
import android.os.StatFs
import android.os.SystemProperties
import android.os.UidBatteryConsumer
import android.os.UserHandle
import android.os.UserManager
import android.os.storage.StorageManager
import android.permission.PermissionControllerManager
import android.provider.DeviceConfig
import android.provider.MediaStore
import android.provider.Settings
import android.security.Credentials
import android.security.KeyChain
import android.security.LegacyVpnProfileStore
import android.security.keystore.KeyProperties
import android.security.keystore2.AndroidKeyStoreLoadStoreParameter
import android.service.autofill.AutofillService
import android.service.trust.TrustAgentService
import android.speech.RecognitionService
import android.speech.tts.TextToSpeech
import android.speech.tts.TtsEngines
import android.telephony.TelephonyManager
import android.util.Log
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.CaptioningManager
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.text.util.LocalePreferences
import com.android.internal.app.LocalePicker
import com.android.internal.app.LocaleStore
import com.android.internal.net.VpnConfig
import com.android.internal.util.UserIcons
import com.android.internal.widget.LockPatternUtils
import java.security.KeyStore
import java.security.MessageDigest
import java.text.DateFormat
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Platform abstraction for all `v36-native-system` backend operations so every screen and
 * error path can be exercised deterministically in Robolectric tests.
 */
interface SystemPlatformBridge {
    fun myUserId(): Int

    // Battery
    fun loadBatterySaver(): BatterySaverUiState
    fun setBatterySaverEnabled(enabled: Boolean): Boolean
    fun setBatterySaverSchedule(mode: SystemSettingsLogic.BatterySaverScheduleMode, triggerPercent: Int): Boolean
    fun setBatterySaverStickyAutoDisable(enabled: Boolean): Boolean
    fun loadBatteryUsageEntries(): Pair<List<BatteryUsageAppItemUi>, List<BatteryUsageAppItemUi>>

    // Storage
    /**
     * Lightweight volume summary (`totalGb`, `freeGb`, `usedGb`, `usedPercent`) for the main
     * Settings page without per-package `StorageStatsManager` or `MediaStore` queries, matching
     * AOSP `packages/apps/Settings/src/com/android/settings/deviceinfo/TopLevelStoragePreferenceController.java:70-80`.
     */
    fun loadStorageSummary(): StorageOverviewUiState = loadStorageOverview()
    fun loadStorageOverview(): StorageOverviewUiState
    fun loadStorageTrash(): StorageTrashUiState
    fun emptyStorageTrash(): Int
    fun launchStorageCategoryDocuments(rootId: String): Boolean
    fun launchManageStorage(): Boolean
    fun launchExternalTrash(): Boolean

    // Sound pickers
    fun createRingtonePickerIntent(ringtoneType: Int, title: String): Intent
    fun saveDefaultRingtone(ringtoneType: Int, uri: Uri?): Boolean

    // Display & Navigation
    fun loadNightLight(): NightLightUiState
    fun setNightLightActivated(activated: Boolean): Boolean
    fun setNightLightAutoMode(mode: Int): Boolean
    fun setNightLightCustomTime(isStart: Boolean, hour: Int, minute: Int): Boolean
    fun setNightLightTemperature(kelvin: Int): Boolean
    fun loadScreenTimeout(): ScreenTimeoutUiState
    fun setScreenTimeoutMs(millis: Long): Boolean
    fun loadSystemNavigation(): SystemNavigationUiState
    fun setNavigationModeOverlay(overlayPkg: String): Boolean
    fun setBackGestureSensitivity(isLeft: Boolean, scale: Float): Boolean
    fun loadPowerButtonHold(): PowerButtonHoldUiState
    fun setPowerButtonLongPress(behavior: Int): Boolean

    // Accessibility
    fun loadColorMotion(): ColorMotionUiState
    fun setDisableWindowBlurs(disabled: Boolean): Boolean
    fun loadColorCorrection(): ColorCorrectionUiState
    fun setColorCorrectionEnabled(enabled: Boolean): Boolean
    fun setColorCorrectionMode(mode: Int): Boolean
    fun setAccessibilityShortcutForTarget(targetComponent: String, enabled: Boolean): Boolean
    fun loadColorInversion(): ColorInversionUiState
    fun setColorInversionEnabled(enabled: Boolean): Boolean
    fun loadMagnification(): MagnificationUiState
    fun setMagnificationShortcut(enabled: Boolean): Boolean
    fun setMagnificationMode(mode: Int): Boolean
    fun setMagnificationBool(key: String, enabled: Boolean): Boolean
    fun loadTimingControls(): TimingControlsUiState
    fun setLongPressTimeout(ms: Int): Boolean
    fun setActionTimeout(ms: Int): Boolean
    fun setAutoclick(enabled: Boolean, delayMs: Int): Boolean
    fun loadCaptions(): CaptionsUiState
    fun setCaptionsEnabled(enabled: Boolean): Boolean
    fun setCaptionsFontScale(scale: Float): Boolean
    fun setCaptionsPreset(preset: Int): Boolean
    fun loadAudioAdjustment(): AudioAdjustmentUiState
    fun setMonoAudio(enabled: Boolean): Boolean
    fun setAudioBalance(balance: Float): Boolean
    fun setAudioDescription(enabled: Boolean): Boolean
    fun setFlashNotifications(enabled: Boolean): Boolean
    fun loadAccessibilityShortcuts(): AccessibilityShortcutsUiState
    fun setAccessibilityButtonMode(mode: Int): Boolean
    fun setFloatingMenuLarge(large: Boolean): Boolean
    fun setFloatingMenuFade(fade: Boolean): Boolean
    fun setFloatingMenuOpacity(percent: Int): Boolean
    fun setShortcutOnLockScreen(allow: Boolean): Boolean
    fun loadAccessibilityServiceDetail(componentId: String): AccessibilityServiceDetailUiState
    fun setAccessibilityServiceEnabled(componentId: String, enabled: Boolean): Boolean
    fun launchAccessibilityServiceSettings(packageName: String, activityName: String): Boolean

    // Security, Privacy & Backup
    fun loadMoreSecurityPrivacy(): MoreSecurityPrivacyUiState
    fun loadDeviceAdmins(): List<DeviceAdminItemUi>
    fun setDeviceAdminActive(componentName: String, active: Boolean): Boolean
    fun loadAppPinning(): AppPinningUiState
    fun setAppPinningEnabled(enabled: Boolean): Boolean
    fun setAppPinningLockOnExit(lockOnExit: Boolean): Boolean
    fun loadTrustAgents(): List<TrustAgentItemUi>
    fun setTrustAgentEnabled(componentName: String, enabled: Boolean): Boolean
    fun loadTrustedCredentials(): TrustedCredentialsUiState
    fun setSystemCredentialEnabled(alias: String, userId: Int, encodedCert: ByteArray?, enabled: Boolean): Boolean
    fun removeUserCredential(alias: String, userId: Int): Boolean
    fun approveUserCredential(alias: String, userId: Int): Boolean
    fun launchInstallCertificates(): Boolean
    fun clearAllCredentials(): Boolean
    fun loadPrivacyDashboard(): PrivacyDashboardUiState
    fun setCameraAccessEnabled(enabled: Boolean): Boolean
    fun setMicrophoneAccessEnabled(enabled: Boolean): Boolean
    fun launchPermissionManager(): Boolean
    fun launchPrivacyPermissionUsage(): Boolean
    fun loadBackupState(): BackupUiState
    fun setBackupEnabled(enabled: Boolean): Boolean
    fun setAutoRestoreEnabled(enabled: Boolean): Boolean
    fun launchBackupConfiguration(): Boolean
    fun launchBackupDataManagement(): Boolean

    // Location
    fun loadLocationRecentAccess(showSystem: Boolean): LocationRecentAccessUiState
    fun setLocationShowSystem(show: Boolean): Boolean
    fun loadLocationServices(): LocationServicesUiState
    fun setWifiScanning(enabled: Boolean): Boolean
    fun setBluetoothScanning(enabled: Boolean): Boolean
    fun launchAppLocationPermissions(): Boolean

    // Multiple Users
    fun loadMultipleUsers(): MultipleUsersUiState
    fun setMultiUserEnabled(enabled: Boolean): Boolean
    fun setAddUsersWhenLocked(enabled: Boolean): Boolean
    fun setRemoveGuestOnExit(enabled: Boolean): Boolean
    fun createSecondaryUser(name: String): Boolean
    fun createGuestUser(): Boolean
    fun switchUser(userId: Int): Boolean
    fun removeUser(userId: Int): Boolean
    fun renameUser(userId: Int, newName: String): Boolean
    fun loadUserPhoto(userId: Int): Bitmap?
    fun setUserPhotoFromUri(userId: Int, photoUri: Uri): Boolean
    fun resetUserPhoto(userId: Int): Boolean
    fun setUserAdmin(userId: Int, isAdmin: Boolean): Boolean
    fun setUserCallsAndSmsEnabled(userId: Int, enabled: Boolean): Boolean

    // Accounts & Credential Providers
    fun loadCredentialProviders(): CredentialProvidersUiState
    fun setPrimaryCredentialAndAutofill(componentName: String?): Boolean
    fun setCredentialProviderEnabled(componentName: String, enabled: Boolean): Boolean
    fun loadAuthenticatorTypes(): List<AuthenticatorTypeUi>
    fun launchAddAccount(accountType: String): Boolean
    fun loadAccountDetail(accountName: String, accountType: String): AccountDetailUiState
    fun setAccountSyncEnabled(accountName: String, accountType: String, authority: String, enabled: Boolean): Boolean
    fun requestAccountSyncNow(accountName: String, accountType: String, authority: String): Boolean
    fun removeAccount(accountName: String, accountType: String): Boolean

    // Languages, Regional, Voice Input, TTS
    fun loadSystemLanguages(): List<SystemLanguageItemUi>
    fun updateSystemLanguageTags(tags: List<String>): Boolean
    fun loadAddLanguageOptions(existingTags: Set<String>): List<AddLanguageOptionUi>
    fun loadAppLanguagesList(): List<AppLanguageRowUi>
    fun loadRegionalPreferences(): RegionalPreferencesUiState
    fun saveRegionalPreferences(tempCode: String, firstDayCode: String, measurementCode: String): Boolean
    fun loadVoiceInputServices(): List<VoiceInputItemUi>
    fun setVoiceInputService(componentName: String): Boolean
    fun loadTtsState(): TtsUiState
    fun setTtsEngine(packageName: String): Boolean
    fun setTtsLocale(enginePackage: String, languageTag: String): Boolean
    fun setTtsSpeechRate(rate: Int): Boolean
    fun setTtsPitch(pitch: Int): Boolean
    fun playTtsSample(enginePackage: String, rate: Int, pitch: Int, languageTag: String): Boolean
    fun launchTtsEngineSettings(enginePackage: String): Boolean

    // Virtual Keyboards
    fun loadManageKeyboards(): ManageKeyboardsUiState
    fun setVirtualKeyboardEnabled(imeId: String, enabled: Boolean): Boolean
    fun launchKeyboardSettings(packageName: String, activityName: String): Boolean

    // Date & Time
    fun loadDateTimeManual(): DateTimeManualUiState
    fun setAutoTimeConfig(enabled: Boolean): Boolean
    fun setAutoTimeZoneConfig(enabled: Boolean, geoEnabled: Boolean? = null): Boolean
    fun setManualDateTime(epochMillis: Long): Boolean
    fun loadTimeZones(): List<TimeZoneOptionUi>
    fun setManualTimeZone(timeZoneId: String): Boolean
}

/**
 * Real AOSP 17 platform implementation of [SystemPlatformBridge].
 * Every method cites its AOSP 17 controller and throws on failure so [SystemBackendRepository]
 * reports the exact failure cause to the user via [SettingsActionErrorHost].
 */
@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
class AndroidSystemPlatformBridge(private val context: Context) : SystemPlatformBridge {

    private val cr: ContentResolver = context.contentResolver
    private val pm: PackageManager = context.packageManager
    private val powerManager: PowerManager? = context.getSystemService(PowerManager::class.java)
    private val batteryStatsManager: BatteryStatsManager? =
        context.getSystemService(BatteryStatsManager::class.java)
    private val storageStatsManager: StorageStatsManager? =
        context.getSystemService(StorageStatsManager::class.java)
    private val activityManager: ActivityManager? =
        context.getSystemService(ActivityManager::class.java)
    private val colorDisplayManager: ColorDisplayManager? =
        context.getSystemService(ColorDisplayManager::class.java)
    private val locationManager: LocationManager? =
        context.getSystemService(LocationManager::class.java)
    private val accessibilityManager: AccessibilityManager? =
        context.getSystemService(AccessibilityManager::class.java)
    private val captioningManager: CaptioningManager? =
        context.getSystemService(CaptioningManager::class.java)
    private val devicePolicyManager: DevicePolicyManager? =
        context.getSystemService(DevicePolicyManager::class.java)
    private val appOpsManager: AppOpsManager? =
        context.getSystemService(AppOpsManager::class.java)
    private val wifiManager: WifiManager? =
        context.getSystemService(WifiManager::class.java)
    private val userManager: UserManager? =
        context.getSystemService(UserManager::class.java)
    private val accountManager: AccountManager? =
        context.getSystemService(AccountManager::class.java)
    private val credentialManager: CredentialManager? =
        context.getSystemService(CredentialManager::class.java)
    private val inputMethodManager: InputMethodManager? =
        context.getSystemService(InputMethodManager::class.java)
    private val timeManager: TimeManager? =
        context.getSystemService(TimeManager::class.java)
    private val timeDetector: TimeDetector? =
        context.getSystemService(TimeDetector::class.java)
    private val timeZoneDetector: TimeZoneDetector? =
        context.getSystemService(TimeZoneDetector::class.java)
    private val sensorPrivacyManager: SensorPrivacyManager? =
        context.getSystemService(SensorPrivacyManager::class.java)
    private val telephonyManager: TelephonyManager? =
        context.getSystemService(TelephonyManager::class.java)
    private val vpnManager: VpnManager? =
        context.getSystemService(VpnManager::class.java)
    private val lockPatternUtils: LockPatternUtils = LockPatternUtils(context)
    private var activeTts: TextToSpeech? = null

    override fun myUserId(): Int = UserHandle.myUserId()

    // --- Battery (PowerUsageAdvanced / BatterySaverSettings / BatterySaverUtils) ---

    override fun loadBatterySaver(): BatterySaverUiState {
        val enabled = powerManager?.isPowerSaveMode == true
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = (sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val trigger = Settings.Global.getInt(cr, Settings.Global.LOW_POWER_MODE_TRIGGER_LEVEL, 0)
        val scheduleMode = if (trigger > 0) {
            SystemSettingsLogic.BatterySaverScheduleMode.PERCENTAGE
        } else {
            SystemSettingsLogic.BatterySaverScheduleMode.NONE
        }
        val effectiveTrigger = if (trigger > 0) {
            SystemSettingsLogic.clampBatterySaverTriggerLevel(trigger)
        } else {
            SystemSettingsLogic.BATTERY_SAVER_MIN_TRIGGER
        }
        val stickyAutoOff = Settings.Global.getInt(
            cr,
            Settings.Global.LOW_POWER_MODE_STICKY_AUTO_DISABLE_ENABLED,
            1,
        ) != 0
        val stickyLevel = Settings.Global.getInt(
            cr,
            Settings.Global.LOW_POWER_MODE_STICKY_AUTO_DISABLE_LEVEL,
            SystemSettingsLogic.BATTERY_SAVER_DEFAULT_STICKY_LEVEL,
        )
        return BatterySaverUiState(
            enabled = enabled,
            pluggedIn = plugged,
            scheduleMode = scheduleMode,
            triggerLevelPercent = effectiveTrigger,
            stickyAutoDisableEnabled = stickyAutoOff,
            stickyAutoDisableLevel = stickyLevel,
        )
    }

    override fun setBatterySaverEnabled(enabled: Boolean): Boolean {
        val pmSvc = powerManager ?: throw IllegalStateException("PowerManager unavailable")
        if (enabled) {
            Settings.Secure.putIntForUser(
                cr,
                Settings.Secure.LOW_POWER_WARNING_ACKNOWLEDGED,
                1,
                myUserId(),
            )
            Settings.Secure.putIntForUser(
                cr,
                Settings.Secure.EXTRA_LOW_POWER_WARNING_ACKNOWLEDGED,
                1,
                myUserId(),
            )
        }
        return pmSvc.setPowerSaveModeEnabled(enabled)
    }

    override fun setBatterySaverSchedule(
        mode: SystemSettingsLogic.BatterySaverScheduleMode,
        triggerPercent: Int,
    ): Boolean {
        val level = when (mode) {
            SystemSettingsLogic.BatterySaverScheduleMode.NONE -> 0
            SystemSettingsLogic.BatterySaverScheduleMode.PERCENTAGE ->
                SystemSettingsLogic.clampBatterySaverTriggerLevel(triggerPercent)
        }
        val ok1 = Settings.Global.putInt(
            cr,
            Settings.Global.AUTOMATIC_POWER_SAVE_MODE,
            PowerManager.POWER_SAVE_MODE_TRIGGER_PERCENTAGE,
        )
        val ok2 = Settings.Global.putInt(cr, Settings.Global.LOW_POWER_MODE_TRIGGER_LEVEL, level)
        return ok1 && ok2
    }

    override fun setBatterySaverStickyAutoDisable(enabled: Boolean): Boolean =
        Settings.Global.putInt(
            cr,
            Settings.Global.LOW_POWER_MODE_STICKY_AUTO_DISABLE_ENABLED,
            if (enabled) 1 else 0,
        )

    override fun loadBatteryUsageEntries(): Pair<List<BatteryUsageAppItemUi>, List<BatteryUsageAppItemUi>> {
        val bsm = batteryStatsManager ?: return Pair(emptyList(), emptyList())
        val stats = try {
            val query = BatteryUsageStatsQuery.Builder()
                .includeProcessStateData()
                .build()
            bsm.getBatteryUsageStats(query)
        } catch (e: Throwable) {
            Log.w(TAG, "BatteryStatsManager.getBatteryUsageStats failed", e)
            return Pair(emptyList(), emptyList())
        }
        try {
            val totalMah = stats.consumedPower
            val rawApps = mutableListOf<Triple<UidBatteryConsumer, Double, String>>()
            for (consumer in stats.uidBatteryConsumers) {
                val mah = consumer.consumedPower
                if (mah <= 0.05) continue
                val pkg = consumer.packageWithHighestDrain
                    ?: pm.getPackagesForUid(consumer.uid)?.firstOrNull()
                val label = pkg?.let { resolveAppLabel(it) } ?: "UID ${consumer.uid}"
                rawApps.add(Triple(consumer, mah, label))
            }
            rawApps.sortByDescending { it.second }
            val topApps = rawApps.take(25)
            val appPercents = SystemSettingsLogic.computeBatterySharePercents(
                topApps.map { it.second },
                totalMah,
            )
            val appItems = topApps.mapIndexed { idx, (consumer, _, label) ->
                val pkg = consumer.packageWithHighestDrain
                    ?: pm.getPackagesForUid(consumer.uid)?.firstOrNull()
                val fgMs = consumer.getTimeInProcessStateMs(BatteryConsumer.PROCESS_STATE_FOREGROUND)
                val bgMs = consumer.getTimeInProcessStateMs(BatteryConsumer.PROCESS_STATE_BACKGROUND)
                BatteryUsageAppItemUi(
                    name = label,
                    packageName = pkg,
                    uid = consumer.uid,
                    percent = appPercents[idx],
                    foregroundTimeMs = fgMs,
                    backgroundTimeMs = bgMs,
                    isSystem = false,
                )
            }

            // System components from AGGREGATE_BATTERY_CONSUMER_SCOPE_DEVICE (`DataProcessor.java:1980-1981`)
            val agg = stats.getAggregateBatteryConsumer(
                android.os.BatteryUsageStats.AGGREGATE_BATTERY_CONSUMER_SCOPE_DEVICE,
            )
            val systemComponents = listOf(
                BatteryConsumer.POWER_COMPONENT_SCREEN to "Screen",
                BatteryConsumer.POWER_COMPONENT_MOBILE_RADIO to "Mobile network",
                BatteryConsumer.POWER_COMPONENT_WIFI to "Wi-Fi",
                BatteryConsumer.POWER_COMPONENT_CPU to "CPU",
                BatteryConsumer.POWER_COMPONENT_BLUETOOTH to "Bluetooth",
                BatteryConsumer.POWER_COMPONENT_IDLE to "Phone idle",
                BatteryConsumer.POWER_COMPONENT_AMBIENT_DISPLAY to "Ambient display",
                BatteryConsumer.POWER_COMPONENT_CAMERA to "Camera",
                BatteryConsumer.POWER_COMPONENT_GNSS to "GPS",
                BatteryConsumer.POWER_COMPONENT_AUDIO to "Audio",
            )
            val rawSys = systemComponents.mapNotNull { (comp, name) ->
                val mah = agg.getConsumedPower(comp)
                if (mah > 0.05) name to mah else null
            }.sortedByDescending { it.second }
            val sysPercents = SystemSettingsLogic.computeBatterySharePercents(
                rawSys.map { it.second },
                totalMah,
            )
            val sysItems = rawSys.mapIndexed { idx, (name, _) ->
                BatteryUsageAppItemUi(
                    name = name,
                    packageName = null,
                    uid = -1,
                    percent = sysPercents[idx],
                    isSystem = true,
                )
            }
            return Pair(appItems, sysItems)
        } finally {
            try {
                stats.close()
            } catch (_: Throwable) {
            }
        }
    }

    // --- Storage (`StorageDashboardFragment` / `StorageAsyncLoader` / `EmptyTrashFragment`) ---

    /**
     * Fast volume-only storage summary matching AOSP `TopLevelStoragePreferenceController.java:70-80`
     * (`PrivateStorageInfo`): avoids iterating installed packages via `StorageStatsManager` or
     * querying `MediaStore`, which belong on `SettingsRoute.Storage` (`StorageDashboardFragment` /
     * `StorageAsyncLoader`).
     */
    override fun loadStorageSummary(): StorageOverviewUiState {
        val totalBytes: Long
        val freeBytes: Long
        try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val ssm = storageStatsManager
            if (ssm != null) {
                totalBytes = runCatching { ssm.getTotalBytes(StorageManager.UUID_DEFAULT) }
                    .getOrDefault(stat.totalBytes)
                freeBytes = runCatching { ssm.getFreeBytes(StorageManager.UUID_DEFAULT) }
                    .getOrDefault(stat.availableBytes)
            } else {
                totalBytes = stat.totalBytes
                freeBytes = stat.availableBytes
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to query volume summary bytes", e)
            return StorageOverviewUiState()
        }
        val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
        val totalGb = SystemSettingsLogic.bytesToRoundedGb(totalBytes).coerceAtLeast(1)
        val freeGb = SystemSettingsLogic.bytesToRoundedGb(freeBytes).coerceIn(0, totalGb)
        val usedGb = (totalGb - freeGb).coerceAtLeast(0)
        return StorageOverviewUiState(
            usedBytes = usedBytes,
            totalBytes = totalBytes,
            freeBytes = freeBytes,
            usedGb = usedGb,
            totalGb = totalGb,
            freeGb = freeGb,
            usedPercent = SettingsLogic.storageUsedPercent(freeBytes, totalBytes),
        )
    }

    override fun loadStorageOverview(): StorageOverviewUiState {
        val userId = myUserId()
        val storageManagerOn = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.AUTOMATIC_STORAGE_MANAGER_ENABLED,
            if (SystemProperties.getBoolean("ro.storage_manager.enabled", false)) 1 else 0,
            userId,
        ) != 0
        val showStorageManager = activityManager?.isLowRamDevice != true
        val canManage = canResolve(Intent(StorageManager.ACTION_MANAGE_STORAGE))

        val totalBytes: Long
        val freeBytes: Long
        val dataTotalBytes: Long
        try {
            val stat = StatFs(Environment.getDataDirectory().path)
            dataTotalBytes = stat.totalBytes
            val ssm = storageStatsManager
            if (ssm != null) {
                totalBytes = runCatching { ssm.getTotalBytes(StorageManager.UUID_DEFAULT) }
                    .getOrDefault(stat.totalBytes)
                freeBytes = runCatching { ssm.getFreeBytes(StorageManager.UUID_DEFAULT) }
                    .getOrDefault(stat.availableBytes)
            } else {
                totalBytes = stat.totalBytes
                freeBytes = stat.availableBytes
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to query volume bytes", e)
            return StorageOverviewUiState(
                storageManagerOn = storageManagerOn,
                showStorageManagerRow = showStorageManager,
                canLaunchManageStorage = canManage,
            )
        }
        val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
        val systemBytes = (totalBytes - dataTotalBytes).coerceAtLeast(0L)

        var appsBytes = 0L
        var gamesBytes = 0L
        val ssm = storageStatsManager
        if (ssm != null) {
            val userHandle = UserHandle.of(userId)
            val installed = runCatching {
                pm.getInstalledApplicationsAsUser(PackageManager.MATCH_UNINSTALLED_PACKAGES, userId)
            }.getOrDefault(emptyList())
            for (app in installed) {
                try {
                    val st = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, app.packageName, userHandle)
                    val cacheQuota = runCatching {
                        ssm.getCacheQuotaBytes(StorageManager.UUID_DEFAULT.toString(), app.uid)
                    }.getOrDefault(0L)
                    val cache = if (cacheQuota in 1 until st.cacheBytes) cacheQuota else st.cacheBytes
                    val size = st.appBytes + (st.dataBytes - st.cacheBytes).coerceAtLeast(0L) + cache
                    if (app.category == ApplicationInfo.CATEGORY_GAME ||
                        (app.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                    ) {
                        gamesBytes += size
                    } else {
                        appsBytes += size
                    }
                } catch (_: Throwable) {
                }
            }
        }

        val imagesBytes = queryMediaSumBytes(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        val videosBytes = queryMediaSumBytes(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        val audioBytes = queryMediaSumBytes(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
        val docsBytes = queryFilesSumBytes(
            "${MediaStore.Files.FileColumns.MEDIA_TYPE}=?",
            arrayOf(MediaStore.Files.FileColumns.MEDIA_TYPE_DOCUMENT.toString()),
        )
        val trashBytes = queryTrashBytes().first
        val attributed = appsBytes + gamesBytes + imagesBytes + videosBytes + audioBytes +
            docsBytes + trashBytes + systemBytes
        val tempBytes = SystemSettingsLogic.computeTemporaryFilesBytes(usedBytes, attributed)

        val categories = buildList {
            add(categoryItem("apps", "Apps", appsBytes, 1.0f, interactive = true))
            if (gamesBytes > 0L) add(categoryItem("games", "Games", gamesBytes, 0.85f, interactive = true))
            add(categoryItem("images", "Images", imagesBytes, 0.72f, interactive = true))
            add(categoryItem("videos", "Videos", videosBytes, 0.58f, interactive = true))
            add(categoryItem("audio", "Audio", audioBytes, 0.48f, interactive = true))
            add(categoryItem("documents", "Documents and other", docsBytes, 0.40f, interactive = true))
            add(categoryItem("system", "System", systemBytes, 0.30f, interactive = false))
            if (tempBytes > 0L) {
                add(categoryItem("temporary", "Temporary system files", tempBytes, 0.22f, interactive = false))
            }
        }
        val totalGb = SystemSettingsLogic.bytesToRoundedGb(totalBytes).coerceAtLeast(1)
        val freeGb = SystemSettingsLogic.bytesToRoundedGb(freeBytes).coerceIn(0, totalGb)
        val usedGb = (totalGb - freeGb).coerceAtLeast(0)
        return StorageOverviewUiState(
            usedBytes = usedBytes,
            totalBytes = totalBytes,
            freeBytes = freeBytes,
            usedGb = usedGb,
            totalGb = totalGb,
            freeGb = freeGb,
            usedPercent = SettingsLogic.storageUsedPercent(freeBytes, totalBytes),
            categories = categories,
            trashBytes = trashBytes,
            trashSummary = if (trashBytes > 0L) SystemSettingsLogic.formatByteSize(trashBytes) else "Empty",
            canLaunchManageStorage = canManage,
            storageManagerOn = storageManagerOn,
            showStorageManagerRow = showStorageManager,
        )
    }

    private fun categoryItem(
        key: String,
        title: String,
        bytes: Long,
        alpha: Float,
        interactive: Boolean,
    ): StorageCategorySummaryUi = StorageCategorySummaryUi(
        key = key,
        title = title,
        bytes = bytes,
        formattedSize = SystemSettingsLogic.formatByteSize(bytes),
        gigabytes = SystemSettingsLogic.bytesToRoundedGb(bytes),
        alpha = alpha,
        interactive = interactive,
    )

    private fun queryMediaSumBytes(uri: Uri): Long = try {
        val args = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns.VOLUME_NAME}=?")
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(MediaStore.VOLUME_EXTERNAL_PRIMARY))
        }
        cr.query(uri, arrayOf("sum(${MediaStore.MediaColumns.SIZE})"), args, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0).coerceAtLeast(0L) else 0L
        } ?: 0L
    } catch (_: Throwable) {
        0L
    }

    private fun queryFilesSumBytes(selection: String, selectionArgs: Array<String>): Long = try {
        val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val args = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
        }
        cr.query(uri, arrayOf("sum(${MediaStore.MediaColumns.SIZE})"), args, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0).coerceAtLeast(0L) else 0L
        } ?: 0L
    } catch (_: Throwable) {
        0L
    }

    private fun queryTrashBytes(): Pair<Long, Int> = try {
        val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val args = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        cr.query(uri, arrayOf("sum(${MediaStore.MediaColumns.SIZE})", "count(*)"), args, null)?.use { c ->
            if (c.moveToFirst()) {
                Pair(c.getLong(0).coerceAtLeast(0L), c.getInt(1).coerceAtLeast(0))
            } else {
                Pair(0L, 0)
            }
        } ?: Pair(0L, 0)
    } catch (_: Throwable) {
        Pair(0L, 0)
    }

    override fun loadStorageTrash(): StorageTrashUiState {
        val (bytes, count) = queryTrashBytes()
        return StorageTrashUiState(
            trashBytes = bytes,
            formattedSize = SystemSettingsLogic.formatByteSize(bytes),
            itemCount = count,
            canLaunchExternalTrash = canResolve(Intent("android.settings.VIEW_TRASH")),
        )
    }

    override fun emptyStorageTrash(): Int {
        val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val args = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        return cr.delete(uri, args)
    }

    override fun launchStorageCategoryDocuments(rootId: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("content://com.android.providers.media.documents/root/$rootId")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }

    override fun launchManageStorage(): Boolean {
        val intent = Intent(StorageManager.ACTION_MANAGE_STORAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    override fun launchExternalTrash(): Boolean {
        val intent = Intent("android.settings.VIEW_TRASH").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    // --- Sound Pickers (`DefaultRingtonePreference.java:38-89`, `RingtonePreference.java:177-191`) ---

    override fun createRingtonePickerIntent(ringtoneType: Int, title: String): Intent {
        val existing = runCatching {
            RingtoneManager.getActualDefaultRingtoneUri(context, ringtoneType)
        }.getOrNull()
        return Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, ringtoneType)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, title)
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_AUDIO_ATTRIBUTES_FLAGS,
                AudioAttributes.FLAG_BYPASS_INTERRUPTION_POLICY,
            )
        }
    }

    override fun saveDefaultRingtone(ringtoneType: Int, uri: Uri?): Boolean {
        RingtoneManager.setActualDefaultRingtoneUri(context, ringtoneType, uri)
        return true
    }

    // --- Display & Navigation (`NightDisplaySettings`, `ScreenTimeoutSettings`, `SystemNavigationGestureSettings`) ---

    override fun loadNightLight(): NightLightUiState {
        val cdm = colorDisplayManager
        val available = ColorDisplayManager.isNightDisplayAvailable(context) && cdm != null
        val minK = runCatching { ColorDisplayManager.getMinimumColorTemperature(context) }.getOrDefault(2596)
        val maxK = runCatching { ColorDisplayManager.getMaximumColorTemperature(context) }.getOrDefault(4082)
        val activated = runCatching { cdm?.isNightDisplayActivated == true }.getOrDefault(false)
        val autoMode = runCatching { cdm?.nightDisplayAutoMode ?: 0 }.getOrDefault(0)
        val start = runCatching { cdm?.nightDisplayCustomStartTime }.getOrNull() ?: LocalTime.of(22, 0)
        val end = runCatching { cdm?.nightDisplayCustomEndTime }.getOrNull() ?: LocalTime.of(6, 0)
        val curK = runCatching { cdm?.nightDisplayColorTemperature ?: ((minK + maxK) / 2) }
            .getOrDefault((minK + maxK) / 2)
        val locOn = runCatching { locationManager?.isLocationEnabled == true }.getOrDefault(false)
        return NightLightUiState(
            available = available,
            activated = activated,
            autoMode = autoMode,
            startHour = start.hour,
            startMinute = start.minute,
            endHour = end.hour,
            endMinute = end.minute,
            intensityPercent = SystemSettingsLogic.nightTempToIntensityPercent(curK, minK, maxK),
            minTempKelvin = minK,
            maxTempKelvin = maxK,
            currentTempKelvin = curK,
            locationEnabled = locOn,
        )
    }

    override fun setNightLightActivated(activated: Boolean): Boolean {
        val cdm = colorDisplayManager ?: throw IllegalStateException("ColorDisplayManager unavailable")
        return cdm.setNightDisplayActivated(activated)
    }

    override fun setNightLightAutoMode(mode: Int): Boolean {
        val cdm = colorDisplayManager ?: throw IllegalStateException("ColorDisplayManager unavailable")
        return cdm.setNightDisplayAutoMode(mode)
    }

    override fun setNightLightCustomTime(isStart: Boolean, hour: Int, minute: Int): Boolean {
        val cdm = colorDisplayManager ?: throw IllegalStateException("ColorDisplayManager unavailable")
        val time = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        return if (isStart) cdm.setNightDisplayCustomStartTime(time) else cdm.setNightDisplayCustomEndTime(time)
    }

    override fun setNightLightTemperature(kelvin: Int): Boolean {
        val cdm = colorDisplayManager ?: throw IllegalStateException("ColorDisplayManager unavailable")
        return cdm.setNightDisplayColorTemperature(kelvin)
    }

    override fun loadScreenTimeout(): ScreenTimeoutUiState {
        val cur = Settings.System.getLongForUser(cr, Settings.System.SCREEN_OFF_TIMEOUT, 30_000L, myUserId())
        val maxAdmin = runCatching {
            val v = devicePolicyManager?.getMaximumTimeToLock(null, myUserId()) ?: 0L
            if (v > 0L) v else Long.MAX_VALUE
        }.getOrDefault(Long.MAX_VALUE)
        return ScreenTimeoutUiState(currentTimeoutMs = cur, maxAdminTimeoutMs = maxAdmin)
    }

    override fun setScreenTimeoutMs(millis: Long): Boolean =
        Settings.System.putLongForUser(cr, Settings.System.SCREEN_OFF_TIMEOUT, millis, myUserId())

    override fun loadSystemNavigation(): SystemNavigationUiState {
        val userId = myUserId()
        val mode = runCatching {
            context.resources.getInteger(com.android.internal.R.integer.config_navBarInteractionMode)
        }.getOrDefault(Settings.Secure.getIntForUser(cr, "navigation_mode", 2, userId))
        val gestAvail = isPackageInstalled(SystemSettingsLogic.OVERLAY_NAV_GESTURAL)
        val threeAvail = isPackageInstalled(SystemSettingsLogic.OVERLAY_NAV_THREE_BUTTON)
        val left = Settings.Secure.getFloatForUser(cr, Settings.Secure.BACK_GESTURE_INSET_SCALE_LEFT, 1.0f, userId)
        val right = Settings.Secure.getFloatForUser(cr, Settings.Secure.BACK_GESTURE_INSET_SCALE_RIGHT, 1.0f, userId)
        return SystemNavigationUiState(
            currentMode = mode,
            gestureAvailable = gestAvail,
            threeButtonAvailable = threeAvail,
            leftSensitivityIndex = SystemSettingsLogic.sensitivityScaleToIndex(left),
            rightSensitivityIndex = SystemSettingsLogic.sensitivityScaleToIndex(right),
        )
    }

    override fun setNavigationModeOverlay(overlayPkg: String): Boolean {
        val om = IOverlayManager.Stub.asInterface(ServiceManager.getService(Context.OVERLAY_SERVICE))
            ?: throw IllegalStateException("OverlayManager unavailable")
        return om.setEnabledExclusiveInCategory(overlayPkg, myUserId())
    }

    override fun setBackGestureSensitivity(isLeft: Boolean, scale: Float): Boolean {
        val key = if (isLeft) {
            Settings.Secure.BACK_GESTURE_INSET_SCALE_LEFT
        } else {
            Settings.Secure.BACK_GESTURE_INSET_SCALE_RIGHT
        }
        return Settings.Secure.putFloatForUser(cr, key, scale, myUserId())
    }

    override fun loadPowerButtonHold(): PowerButtonHoldUiState {
        val defaultVal = runCatching {
            context.resources.getInteger(com.android.internal.R.integer.config_longPressOnPowerBehavior)
        }.getOrDefault(SystemSettingsLogic.POWER_LONG_PRESS_MENU)
        val cur = Settings.Global.getInt(cr, Settings.Global.POWER_BUTTON_LONG_PRESS, defaultVal)
        return PowerButtonHoldUiState(longPressBehavior = cur)
    }

    override fun setPowerButtonLongPress(behavior: Int): Boolean =
        Settings.Global.putInt(cr, Settings.Global.POWER_BUTTON_LONG_PRESS, behavior)

    // --- Accessibility (Color/Motion, Daltonizer, Inversion, Magnification, Timing, Captions, Audio, Shortcuts, Services) ---

    override fun loadColorMotion(): ColorMotionUiState {
        val userId = myUserId()
        val ccOn = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_DISPLAY_DALTONIZER_ENABLED,
            0,
            userId,
        ) == 1
        val ccMode = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_DISPLAY_DALTONIZER,
            SystemSettingsLogic.DALTONIZER_DEUTERANOMALY,
            userId,
        )
        val invOn = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_DISPLAY_INVERSION_ENABLED,
            0,
            userId,
        ) == 1
        val animScale = Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val disableBlurs = Settings.Global.getInt(cr, Settings.Global.DISABLE_WINDOW_BLURS, 0) == 1
        val supported = runCatching { ColorDisplayManager.isColorTransformAccelerated(context) }.getOrDefault(true)
        return ColorMotionUiState(
            colorCorrectionOn = ccOn,
            colorCorrectionSummary = if (ccOn) SystemSettingsLogic.daltonizerModeLabel(ccMode) else "Off",
            colorInversionOn = invOn,
            darkThemeOn = true,
            removeAnimationsOn = animScale == 0f,
            disableWindowBlursOn = disableBlurs,
            colorTransformSupported = supported,
        )
    }

    override fun setDisableWindowBlurs(disabled: Boolean): Boolean =
        Settings.Global.putInt(cr, Settings.Global.DISABLE_WINDOW_BLURS, if (disabled) 1 else 0)

    override fun loadColorCorrection(): ColorCorrectionUiState {
        val userId = myUserId()
        val enabled = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_DISPLAY_DALTONIZER_ENABLED,
            0,
            userId,
        ) == 1
        val mode = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_DISPLAY_DALTONIZER,
            SystemSettingsLogic.DALTONIZER_DEUTERANOMALY,
            userId,
        )
        return ColorCorrectionUiState(
            enabled = enabled,
            mode = mode,
            shortcutEnabled = isShortcutEnabledForTarget(TARGET_DALTONIZER),
        )
    }

    override fun setColorCorrectionEnabled(enabled: Boolean): Boolean =
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_DISPLAY_DALTONIZER_ENABLED,
            if (enabled) 1 else 0,
            myUserId(),
        )

    override fun setColorCorrectionMode(mode: Int): Boolean =
        Settings.Secure.putIntForUser(cr, Settings.Secure.ACCESSIBILITY_DISPLAY_DALTONIZER, mode, myUserId())

    override fun setAccessibilityShortcutForTarget(targetComponent: String, enabled: Boolean): Boolean {
        val am = accessibilityManager ?: throw IllegalStateException("AccessibilityManager unavailable")
        am.enableShortcutsForTargets(
            enabled,
            com.android.internal.accessibility.common.ShortcutConstants.UserShortcutType.SOFTWARE,
            setOf(targetComponent),
            myUserId(),
        )
        return true
    }

    private fun isShortcutEnabledForTarget(target: String): Boolean = try {
        val am = accessibilityManager ?: return false
        val software = am.getAccessibilityShortcutTargets(
            com.android.internal.accessibility.common.ShortcutConstants.UserShortcutType.SOFTWARE,
        )
        val hardware = am.getAccessibilityShortcutTargets(
            com.android.internal.accessibility.common.ShortcutConstants.UserShortcutType.HARDWARE,
        )
        target in software || target in hardware
    } catch (_: Throwable) {
        false
    }

    override fun loadColorInversion(): ColorInversionUiState {
        val enabled = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_DISPLAY_INVERSION_ENABLED,
            0,
            myUserId(),
        ) == 1
        return ColorInversionUiState(
            enabled = enabled,
            shortcutEnabled = isShortcutEnabledForTarget(TARGET_COLOR_INVERSION),
        )
    }

    override fun setColorInversionEnabled(enabled: Boolean): Boolean =
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_DISPLAY_INVERSION_ENABLED,
            if (enabled) 1 else 0,
            myUserId(),
        )

    override fun loadMagnification(): MagnificationUiState {
        val userId = myUserId()
        val mode = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_MAGNIFICATION_CAPABILITY,
            SystemSettingsLogic.MAGNIFICATION_MODE_FULLSCREEN,
            userId,
        )
        val shortcut = isShortcutEnabledForTarget(TARGET_MAGNIFICATION) ||
            Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.ACCESSIBILITY_DISPLAY_MAGNIFICATION_ENABLED,
                0,
                userId,
            ) == 1
        return MagnificationUiState(
            shortcutEnabled = shortcut,
            mode = mode,
            magnifyTypingOn = Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.ACCESSIBILITY_MAGNIFICATION_FOLLOW_TYPING_ENABLED,
                1,
                userId,
            ) == 1,
            alwaysOnEnabled = Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.ACCESSIBILITY_MAGNIFICATION_ALWAYS_ON_ENABLED,
                0,
                userId,
            ) == 1,
            singleFingerPanningOn = Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.ACCESSIBILITY_SINGLE_FINGER_PANNING_ENABLED,
                0,
                userId,
            ) == 1,
            allowDiagonalScrollingOn = Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.ACCESSIBILITY_ALLOW_DIAGONAL_SCROLLING,
                1,
                userId,
            ) == 1,
        )
    }

    override fun setMagnificationShortcut(enabled: Boolean): Boolean {
        val am = accessibilityManager ?: throw IllegalStateException("AccessibilityManager unavailable")
        am.enableShortcutsForTargets(
            enabled,
            com.android.internal.accessibility.common.ShortcutConstants.UserShortcutType.SOFTWARE,
            setOf(TARGET_MAGNIFICATION),
            myUserId(),
        )
        return true
    }

    override fun setMagnificationMode(mode: Int): Boolean =
        Settings.Secure.putIntForUser(cr, Settings.Secure.ACCESSIBILITY_MAGNIFICATION_CAPABILITY, mode, myUserId())

    override fun setMagnificationBool(key: String, enabled: Boolean): Boolean =
        Settings.Secure.putIntForUser(cr, key, if (enabled) 1 else 0, myUserId())

    override fun loadTimingControls(): TimingControlsUiState {
        val userId = myUserId()
        return TimingControlsUiState(
            longPressTimeoutMs = Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.LONG_PRESS_TIMEOUT,
                SystemSettingsLogic.LONG_PRESS_SHORT_MS,
                userId,
            ),
            actionTimeoutMs = Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.ACCESSIBILITY_INTERACTIVE_UI_TIMEOUT_MS,
                0,
                userId,
            ),
            autoclickEnabled = Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.ACCESSIBILITY_AUTOCLICK_ENABLED,
                0,
                userId,
            ) == 1,
            autoclickDelayMs = Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.ACCESSIBILITY_AUTOCLICK_DELAY,
                600,
                userId,
            ),
        )
    }

    override fun setLongPressTimeout(ms: Int): Boolean =
        Settings.Secure.putIntForUser(cr, Settings.Secure.LONG_PRESS_TIMEOUT, ms, myUserId())

    override fun setActionTimeout(ms: Int): Boolean {
        val userId = myUserId()
        val ok1 = Settings.Secure.putIntForUser(cr, Settings.Secure.ACCESSIBILITY_INTERACTIVE_UI_TIMEOUT_MS, ms, userId)
        val ok2 = Settings.Secure.putIntForUser(cr, Settings.Secure.ACCESSIBILITY_NON_INTERACTIVE_UI_TIMEOUT_MS, ms, userId)
        return ok1 && ok2
    }

    override fun setAutoclick(enabled: Boolean, delayMs: Int): Boolean {
        val userId = myUserId()
        val ok1 = Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_AUTOCLICK_ENABLED,
            if (enabled) 1 else 0,
            userId,
        )
        val ok2 = Settings.Secure.putIntForUser(cr, Settings.Secure.ACCESSIBILITY_AUTOCLICK_DELAY, delayMs, userId)
        return ok1 && ok2
    }

    override fun loadCaptions(): CaptionsUiState {
        val userId = myUserId()
        val enabled = Settings.Secure.getIntForUser(cr, Settings.Secure.ACCESSIBILITY_CAPTIONING_ENABLED, 0, userId) == 1
        val fontScale = Settings.Secure.getFloatForUser(cr, Settings.Secure.ACCESSIBILITY_CAPTIONING_FONT_SCALE, 1.0f, userId)
        val preset = Settings.Secure.getIntForUser(cr, Settings.Secure.ACCESSIBILITY_CAPTIONING_PRESET, 0, userId)
        val localeTag = Settings.Secure.getStringForUser(cr, Settings.Secure.ACCESSIBILITY_CAPTIONING_LOCALE, userId)
            .orEmpty()
        val localeLabel = if (localeTag.isBlank()) {
            "Default"
        } else {
            Locale.forLanguageTag(localeTag.replace('_', '-')).displayName.ifBlank { localeTag }
        }
        return CaptionsUiState(
            enabled = enabled,
            fontScale = fontScale,
            preset = preset,
            localeTag = localeTag,
            localeLabel = localeLabel,
        )
    }

    override fun setCaptionsEnabled(enabled: Boolean): Boolean =
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_CAPTIONING_ENABLED,
            if (enabled) 1 else 0,
            myUserId(),
        )

    override fun setCaptionsFontScale(scale: Float): Boolean =
        Settings.Secure.putFloatForUser(cr, Settings.Secure.ACCESSIBILITY_CAPTIONING_FONT_SCALE, scale, myUserId())

    override fun setCaptionsPreset(preset: Int): Boolean =
        Settings.Secure.putIntForUser(cr, Settings.Secure.ACCESSIBILITY_CAPTIONING_PRESET, preset, myUserId())

    override fun loadAudioAdjustment(): AudioAdjustmentUiState {
        val userId = myUserId()
        return AudioAdjustmentUiState(
            monoAudioOn = Settings.System.getIntForUser(cr, Settings.System.MASTER_MONO, 0, userId) == 1,
            balance = Settings.System.getFloatForUser(cr, Settings.System.MASTER_BALANCE, 0f, userId),
            audioDescriptionOn = Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.ENABLED_ACCESSIBILITY_AUDIO_DESCRIPTION_BY_DEFAULT,
                0,
                userId,
            ) == 1,
            flashNotificationsOn = Settings.System.getIntForUser(cr, "screen_flash_notification", 0, userId) == 1,
        )
    }

    override fun setMonoAudio(enabled: Boolean): Boolean =
        Settings.System.putIntForUser(cr, Settings.System.MASTER_MONO, if (enabled) 1 else 0, myUserId())

    override fun setAudioBalance(balance: Float): Boolean =
        Settings.System.putFloatForUser(cr, Settings.System.MASTER_BALANCE, balance.coerceIn(-1f, 1f), myUserId())

    override fun setAudioDescription(enabled: Boolean): Boolean =
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.ENABLED_ACCESSIBILITY_AUDIO_DESCRIPTION_BY_DEFAULT,
            if (enabled) 1 else 0,
            myUserId(),
        )

    override fun setFlashNotifications(enabled: Boolean): Boolean =
        Settings.System.putIntForUser(cr, "screen_flash_notification", if (enabled) 1 else 0, myUserId())

    override fun loadAccessibilityShortcuts(): AccessibilityShortcutsUiState {
        val userId = myUserId()
        val mode = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_BUTTON_MODE,
            SystemSettingsLogic.A11Y_BUTTON_MODE_FLOATING,
            userId,
        )
        val large = Settings.Secure.getIntForUser(cr, Settings.Secure.ACCESSIBILITY_FLOATING_MENU_SIZE, 0, userId) == 1
        val fade = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_FLOATING_MENU_FADE_ENABLED,
            1,
            userId,
        ) == 1
        val opacity = Settings.Secure.getFloatForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_FLOATING_MENU_OPACITY,
            0.55f,
            userId,
        )
        val lock = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_SHORTCUT_ON_LOCK_SCREEN,
            0,
            userId,
        ) == 1
        return AccessibilityShortcutsUiState(
            buttonMode = mode,
            floatingSizeLarge = large,
            floatingFadeOn = fade,
            floatingOpacityPercent = (opacity * 100f).roundToInt().coerceIn(10, 100),
            allowOnLockScreen = lock,
        )
    }

    override fun setAccessibilityButtonMode(mode: Int): Boolean =
        Settings.Secure.putIntForUser(cr, Settings.Secure.ACCESSIBILITY_BUTTON_MODE, mode, myUserId())

    override fun setFloatingMenuLarge(large: Boolean): Boolean =
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_FLOATING_MENU_SIZE,
            if (large) 1 else 0,
            myUserId(),
        )

    override fun setFloatingMenuFade(fade: Boolean): Boolean =
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_FLOATING_MENU_FADE_ENABLED,
            if (fade) 1 else 0,
            myUserId(),
        )

    override fun setFloatingMenuOpacity(percent: Int): Boolean =
        Settings.Secure.putFloatForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_FLOATING_MENU_OPACITY,
            (percent.coerceIn(10, 100) / 100f),
            myUserId(),
        )

    override fun setShortcutOnLockScreen(allow: Boolean): Boolean =
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_SHORTCUT_ON_LOCK_SCREEN,
            if (allow) 1 else 0,
            myUserId(),
        )

    override fun loadAccessibilityServiceDetail(componentId: String): AccessibilityServiceDetailUiState {
        val targetComp = ComponentName.unflattenFromString(componentId)
        val installed = runCatching { accessibilityManager?.installedAccessibilityServiceList.orEmpty() }
            .getOrDefault(emptyList())
        val info: AccessibilityServiceInfo? = installed.firstOrNull { svc ->
            svc.componentName == targetComp || svc.componentName?.flattenToShortString() == componentId
        }
        val flatFull = info?.componentName?.flattenToString() ?: targetComp?.flattenToString() ?: componentId
        val enabledRaw = Settings.Secure.getStringForUser(
            cr,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            myUserId(),
        ).orEmpty()
        val enabledSet = enabledRaw.split(':').mapNotNull { ComponentName.unflattenFromString(it.trim()) }.toSet()
        val comp = info?.componentName ?: targetComp
        val isEnabled = comp != null && comp in enabledSet
        val label = info?.resolveInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
            ?: comp?.className?.substringAfterLast('.') ?: componentId
        val description = runCatching { info?.loadDescription(pm)?.toString() }.getOrNull().orEmpty()
        val warningRequired = if (info != null) {
            runCatching { accessibilityManager?.isAccessibilityServiceWarningRequired(info) ?: true }
                .getOrDefault(true)
        } else {
            true
        }
        return AccessibilityServiceDetailUiState(
            componentId = flatFull,
            label = label,
            description = description,
            enabled = isEnabled,
            shortcutEnabled = isShortcutEnabledForTarget(flatFull),
            warningRequired = warningRequired,
            settingsActivityName = info?.settingsActivityName?.takeIf { it.isNotBlank() },
            packageName = comp?.packageName.orEmpty(),
        )
    }

    override fun setAccessibilityServiceEnabled(componentId: String, enabled: Boolean): Boolean {
        val userId = myUserId()
        val raw = Settings.Secure.getStringForUser(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, userId)
        val comp = ComponentName.unflattenFromString(componentId)
        val flat = comp?.flattenToString() ?: componentId
        // Remove both short and full forms before updating
        val cleaned = raw.orEmpty()
            .split(':')
            .map { it.trim() }
            .filter { it.isNotEmpty() && ComponentName.unflattenFromString(it) != comp }
            .toMutableList()
        if (enabled) cleaned.add(flat)
        val next = cleaned.joinToString(":")
        val ok1 = Settings.Secure.putStringForUser(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next, userId)
        val ok2 = Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.ACCESSIBILITY_ENABLED,
            if (next.isNotEmpty()) 1 else 0,
            userId,
        )
        return ok1 && ok2
    }

    override fun launchAccessibilityServiceSettings(packageName: String, activityName: String): Boolean {
        val intent = Intent(Intent.ACTION_MAIN)
            .setComponent(ComponentName(packageName, activityName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    // --- Security, Privacy & Backup (`MoreSecurityPrivacyFragment`, `DeviceAdminSettings`, `ScreenPinningSettings`, `TrustAgentSettings`, `BackupSettingsFragment`) ---

    override fun loadMoreSecurityPrivacy(): MoreSecurityPrivacyUiState {
        val admins = loadDeviceAdmins()
        val pinning = loadAppPinning()
        val agents = loadTrustAgents()
        val encStatus = runCatching { devicePolicyManager?.storageEncryptionStatus }
            .getOrDefault(DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER)
        val encLabel = when (encStatus) {
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE,
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY,
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER -> "Encrypted"
            else -> "Not encrypted"
        }
        val backup = loadBackupState()
        val userId = myUserId()
        val credDisallowed = runCatching {
            userManager?.hasUserRestriction(UserManager.DISALLOW_CONFIG_CREDENTIALS) == true
        }.getOrDefault(false)
        val hasCreds = !credDisallowed && hasClearableCredentials()
        val secure = runCatching { lockPatternUtils.isSecure(userId) }.getOrDefault(false)
        return MoreSecurityPrivacyUiState(
            activeDeviceAdminCount = admins.count { it.active },
            appPinningOn = pinning.enabled,
            enabledTrustAgentCount = agents.count { it.enabled },
            totalTrustAgentCount = agents.size,
            encryptionStatusLabel = encLabel,
            backupSummary = if (backup.backupEnabled) backup.destinationLabel else "Off",
            canOpenTrustedCredentials = true,
            canInstallCertificates = canResolve(Intent("com.android.credentials.INSTALL")),
            canClearCredentials = hasCreds,
            credentialsDisallowedByAdmin = credDisallowed,
            deviceSecureForCredentials = secure,
        )
    }

    /**
     * Port of AOSP `ResetCredentialsPreferenceController.java:43-95`:
     * checks both the AID_SYSTEM `AndroidKeyStore` namespace and `KeyProperties.NAMESPACE_WIFI`.
     */
    private fun hasClearableCredentials(): Boolean {
        val defaultHasAliases = runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore")
            ks.load(null)
            ks.aliases().hasMoreElements()
        }.getOrDefault(false)
        if (defaultHasAliases) return true
        if (myUserId() == UserHandle.USER_SYSTEM) {
            val wifiHasAliases = runCatching {
                val ks = KeyStore.getInstance("AndroidKeyStore")
                ks.load(AndroidKeyStoreLoadStoreParameter(KeyProperties.NAMESPACE_WIFI))
                ks.aliases().hasMoreElements()
            }.getOrDefault(false)
            if (wifiHasAliases) return true
        }
        return false
    }

    override fun loadDeviceAdmins(): List<DeviceAdminItemUi> {
        val dpm = devicePolicyManager ?: return emptyList()
        val activeSet = dpm.activeAdmins.orEmpty().toSet()
        val resolved = runCatching {
            pm.queryBroadcastReceivers(
                Intent(DeviceAdminReceiver.ACTION_DEVICE_ADMIN_ENABLED),
                PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS,
            )
        }.getOrDefault(emptyList())
        return resolved.mapNotNull { ri ->
            val info = runCatching { DeviceAdminInfo(context, ri) }.getOrNull() ?: return@mapNotNull null
            if (!info.isVisible && info.component !in activeSet) return@mapNotNull null
            val isOwner = runCatching {
                dpm.isProfileOwnerApp(info.packageName) || dpm.isDeviceOwnerApp(info.packageName)
            }.getOrDefault(false)
            DeviceAdminItemUi(
                componentName = info.component.flattenToString(),
                packageName = info.packageName,
                label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: info.packageName,
                description = runCatching { info.loadDescription(pm)?.toString() }.getOrNull().orEmpty(),
                active = info.component in activeSet,
                isProfileOrDeviceOwner = isOwner,
            )
        }.sortedWith(compareByDescending<DeviceAdminItemUi> { it.active }.thenBy { it.label.lowercase() })
    }

    override fun setDeviceAdminActive(componentName: String, active: Boolean): Boolean {
        val dpm = devicePolicyManager ?: throw IllegalStateException("DevicePolicyManager unavailable")
        val comp = ComponentName.unflattenFromString(componentName)
            ?: throw IllegalArgumentException("Invalid component: $componentName")
        if (active) {
            dpm.setActiveAdmin(comp, false)
        } else {
            dpm.removeActiveAdmin(comp)
        }
        return true
    }

    override fun loadAppPinning(): AppPinningUiState {
        val userId = myUserId()
        val enabled = Settings.System.getIntForUser(cr, Settings.System.LOCK_TO_APP_ENABLED, 0, userId) != 0
        val lockOnExit = Settings.Secure.getIntForUser(cr, Settings.Secure.LOCK_TO_APP_EXIT_LOCKED, 0, userId) != 0
        val secure = runCatching { lockPatternUtils.isSecure(userId) }.getOrDefault(false)
        return AppPinningUiState(
            enabled = enabled,
            askForPinBeforeUnpinning = lockOnExit,
            deviceSecure = secure,
        )
    }

    override fun setAppPinningEnabled(enabled: Boolean): Boolean =
        Settings.System.putIntForUser(cr, Settings.System.LOCK_TO_APP_ENABLED, if (enabled) 1 else 0, myUserId())

    override fun setAppPinningLockOnExit(lockOnExit: Boolean): Boolean =
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.LOCK_TO_APP_EXIT_LOCKED,
            if (lockOnExit) 1 else 0,
            myUserId(),
        )

    override fun loadTrustAgents(): List<TrustAgentItemUi> {
        val userId = myUserId()
        val enabledAgents = runCatching { lockPatternUtils.getEnabledTrustAgents(userId).orEmpty().toSet() }
            .getOrDefault(emptySet())
        val services = runCatching {
            pm.queryIntentServices(Intent(TrustAgentService.SERVICE_INTERFACE), PackageManager.GET_META_DATA)
        }.getOrDefault(emptyList())
        return services.mapNotNull { ri ->
            val si = ri.serviceInfo ?: return@mapNotNull null
            val comp = ComponentName(si.packageName, si.name)
            val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: si.packageName
            TrustAgentItemUi(
                componentName = comp.flattenToString(),
                label = label,
                summary = si.packageName,
                enabled = comp in enabledAgents,
            )
        }.sortedBy { it.label.lowercase() }
    }

    override fun setTrustAgentEnabled(componentName: String, enabled: Boolean): Boolean {
        val userId = myUserId()
        val comp = ComponentName.unflattenFromString(componentName)
            ?: throw IllegalArgumentException("Invalid component: $componentName")
        val current = lockPatternUtils.getEnabledTrustAgents(userId).orEmpty().toMutableList()
        current.removeAll { it == comp }
        if (enabled) current.add(comp)
        lockPatternUtils.setEnabledTrustAgents(current, userId)
        return true
    }

    /**
     * Port of AOSP `TrustedCredentialsFragment.java:730-910`: binds `KeyChain.bindAsUser`
     * (must be called off the main thread) to enumerate system and user CA certificates.
     */
    override fun loadTrustedCredentials(): TrustedCredentialsUiState {
        val userId = myUserId()
        val disallowed = runCatching {
            userManager?.hasUserRestriction(UserManager.DISALLOW_CONFIG_CREDENTIALS) == true
        }.getOrDefault(false)
        val dateFmt = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())
        val systemCerts = mutableListOf<TrustedCredentialItemUi>()
        val userCerts = mutableListOf<TrustedCredentialItemUi>()
        val userSecure = runCatching { lockPatternUtils.isSecure(userId) }.getOrDefault(false)
        val hasOwner = runCatching {
            val dpm = devicePolicyManager
            dpm != null && (dpm.deviceOwnerComponentOnAnyUser != null ||
                dpm.getProfileOwnerAsUser(userId) != null)
        }.getOrDefault(false)

        KeyChain.bindAsUser(context, UserHandle.of(userId)).use { conn ->
            val service = conn.service
            val sysAliases = service.systemCaAliases?.list.orEmpty()
            for (alias in sysAliases) {
                val encoded = runCatching { service.getEncodedCaCertificate(alias, true) }.getOrNull() ?: continue
                val enabled = runCatching { service.containsCaAlias(alias) }.getOrDefault(true)
                systemCerts.add(
                    parseTrustedCertItem(
                        alias = alias,
                        userId = userId,
                        isSystem = true,
                        encoded = encoded,
                        enabled = enabled,
                        needsApproval = false,
                        dateFmt = dateFmt,
                    ),
                )
            }
            val usrAliases = service.userCaAliases?.list.orEmpty()
            for (alias in usrAliases) {
                val encoded = runCatching { service.getEncodedCaCertificate(alias, true) }.getOrNull() ?: continue
                val approved = runCatching {
                    devicePolicyManager?.isCaCertApproved(alias, userId) == true
                }.getOrDefault(true)
                userCerts.add(
                    parseTrustedCertItem(
                        alias = alias,
                        userId = userId,
                        isSystem = false,
                        encoded = encoded,
                        enabled = true,
                        needsApproval = !hasOwner && userSecure && !approved,
                        dateFmt = dateFmt,
                    ),
                )
            }
        }
        val comparator = compareBy<TrustedCredentialItemUi> { it.subjectPrimary.lowercase() }
            .thenBy { it.subjectSecondary.lowercase() }
        return TrustedCredentialsUiState(
            systemCerts = systemCerts.sortedWith(comparator),
            userCerts = userCerts.sortedWith(comparator),
            disallowedByAdmin = disallowed,
        )
    }

    private fun parseTrustedCertItem(
        alias: String,
        userId: Int,
        isSystem: Boolean,
        encoded: ByteArray,
        enabled: Boolean,
        needsApproval: Boolean,
        dateFmt: DateFormat,
    ): TrustedCredentialItemUi {
        val x509 = KeyChain.toCertificate(encoded)
        val ssl = SslCertificate(x509)
        val (primary, secondary) = SystemSettingsLogic.formatCertSubject(
            cn = ssl.issuedTo.cName.orEmpty(),
            o = ssl.issuedTo.oName.orEmpty(),
            ou = ssl.issuedTo.uName.orEmpty(),
            dName = ssl.issuedTo.dName.orEmpty(),
        )
        val issuer = ssl.issuedBy.oName.orEmpty().ifBlank {
            ssl.issuedBy.cName.orEmpty().ifBlank { ssl.issuedBy.dName.orEmpty() }
        }
        val sha256 = runCatching {
            SystemSettingsLogic.formatSha256Fingerprint(
                MessageDigest.getInstance("SHA-256").digest(encoded),
            )
        }.getOrDefault("")
        return TrustedCredentialItemUi(
            alias = alias,
            userId = userId,
            isSystem = isSystem,
            subjectPrimary = primary.ifBlank { alias },
            subjectSecondary = secondary,
            issuerPrimary = issuer,
            validFrom = ssl.validNotBeforeDate?.let { dateFmt.format(it) }.orEmpty(),
            validUntil = ssl.validNotAfterDate?.let { dateFmt.format(it) }.orEmpty(),
            sha256Fingerprint = sha256,
            enabled = enabled,
            needsApproval = needsApproval,
            encodedCert = encoded,
        )
    }

    /** Port of AOSP `TrustedCredentialsFragment.AliasOperation` (`L1035-1055`). */
    override fun setSystemCredentialEnabled(
        alias: String,
        userId: Int,
        encodedCert: ByteArray?,
        enabled: Boolean,
    ): Boolean {
        KeyChain.bindAsUser(context, UserHandle.of(userId)).use { conn ->
            val service = conn.service
            return if (enabled) {
                val bytes = encodedCert ?: service.getEncodedCaCertificate(alias, true)
                    ?: throw IllegalStateException("Certificate data unavailable for $alias")
                service.installCaCertificate(bytes) != null
            } else {
                service.deleteCaCertificate(alias)
            }
        }
    }

    override fun removeUserCredential(alias: String, userId: Int): Boolean {
        KeyChain.bindAsUser(context, UserHandle.of(userId)).use { conn ->
            return conn.service.deleteCaCertificate(alias)
        }
    }

    override fun approveUserCredential(alias: String, userId: Int): Boolean {
        val dpm = devicePolicyManager ?: throw IllegalStateException("DevicePolicyManager unavailable")
        return dpm.approveCaCert(alias, userId, true)
    }

    override fun launchInstallCertificates(): Boolean {
        context.startActivity(
            Intent("com.android.credentials.INSTALL")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return true
    }

    /**
     * Port of AOSP `CredentialStorage.ResetKeyStoreAndKeyChain` (`CredentialStorage.java:202-248`):
     * resets user KeyStore + KeyChain (off main thread) and tears down any active legacy VPN.
     */
    override fun clearAllCredentials(): Boolean {
        val userId = myUserId()
        if (userManager?.hasUserRestriction(UserManager.DISALLOW_CONFIG_CREDENTIALS) == true) {
            throw SecurityException("Blocked by your admin")
        }
        lockPatternUtils.resetKeyStore(userId)
        val ok = KeyChain.bind(context).use { conn -> conn.service.reset() }
        if (!ok) {
            throw IllegalStateException("KeyChainService.reset returned false")
        }
        runCatching {
            val vm = vpnManager
            if (vm != null && vm.getLegacyVpnInfo(userId) != null) {
                LegacyVpnProfileStore.remove(Credentials.LOCKDOWN_VPN)
                vm.updateLockdownVpn()
                vm.prepareVpn(null, VpnConfig.LEGACY_VPN, userId)
            }
        }
        return true
    }

    override fun loadPrivacyDashboard(): PrivacyDashboardUiState {
        val userId = myUserId()
        val clip = Settings.Secure.getIntForUser(cr, "clipboard_show_access_notifications", 1, userId) != 0
        val pw = Settings.System.getIntForUser(cr, Settings.System.TEXT_SHOW_PASSWORD, 0, userId) != 0
        val showLock = Settings.Secure.getIntForUser(cr, "lock_screen_show_notifications", 1, userId) != 0
        val allowPriv = Settings.Secure.getIntForUser(cr, "lock_screen_allow_private_notifications", 1, userId) != 0
        val lockSummary = when {
            !showLock -> "Don’t show notifications"
            !allowPriv -> "Hide sensitive content"
            else -> "Show all notifications"
        }
        val backup = loadBackupState()
        // Port of AOSP `CameraToggleController.java` + `MicToggleController.java` + `SensorToggleController.java:77-92`
        val spm = sensorPrivacyManager
        val camSupported = spm != null &&
            runCatching { spm.supportsSensorToggle(SensorPrivacyManager.Sensors.CAMERA) }.getOrDefault(false) &&
            runCatching {
                DeviceConfig.getBoolean(DeviceConfig.NAMESPACE_PRIVACY, "camera_toggle_enabled", true)
            }.getOrDefault(true)
        val camAccessOn = if (camSupported && spm != null) {
            !runCatching {
                spm.isSensorPrivacyEnabled(
                    SensorPrivacyManager.TOGGLE_TYPE_SOFTWARE,
                    SensorPrivacyManager.Sensors.CAMERA,
                )
            }.getOrDefault(false)
        } else {
            true
        }
        val camDisallowed = runCatching {
            userManager?.hasUserRestriction(UserManager.DISALLOW_CAMERA_TOGGLE) == true
        }.getOrDefault(false)

        val micSupported = spm != null &&
            runCatching { spm.supportsSensorToggle(SensorPrivacyManager.Sensors.MICROPHONE) }.getOrDefault(false) &&
            runCatching {
                DeviceConfig.getBoolean(DeviceConfig.NAMESPACE_PRIVACY, "mic_toggle_enabled", true)
            }.getOrDefault(true)
        val micAccessOn = if (micSupported && spm != null) {
            !runCatching {
                spm.isSensorPrivacyEnabled(
                    SensorPrivacyManager.TOGGLE_TYPE_SOFTWARE,
                    SensorPrivacyManager.Sensors.MICROPHONE,
                )
            }.getOrDefault(false)
        } else {
            true
        }
        val micDisallowed = runCatching {
            userManager?.hasUserRestriction(UserManager.DISALLOW_MICROPHONE_TOGGLE) == true
        }.getOrDefault(false)

        return PrivacyDashboardUiState(
            showClipboardAccessOn = clip,
            showPasswordsOn = pw,
            lockScreenSummary = lockSummary,
            backupSummary = if (backup.backupEnabled) backup.destinationLabel else "Off",
            cameraToggleSupported = camSupported,
            cameraAccessEnabled = camAccessOn,
            cameraToggleDisallowedByAdmin = camDisallowed,
            micToggleSupported = micSupported,
            micAccessEnabled = micAccessOn,
            micToggleDisallowedByAdmin = micDisallowed,
        )
    }

    override fun setCameraAccessEnabled(enabled: Boolean): Boolean {
        val spm = sensorPrivacyManager ?: throw IllegalStateException("SensorPrivacyManager unavailable")
        if (userManager?.hasUserRestriction(UserManager.DISALLOW_CAMERA_TOGGLE) == true) {
            throw SecurityException("Blocked by your admin")
        }
        // SensorPrivacy enabled=true means blocked (`SensorToggleController.java:91`)
        spm.setSensorPrivacy(
            SensorPrivacyManager.Sources.SETTINGS,
            SensorPrivacyManager.Sensors.CAMERA,
            !enabled,
        )
        return true
    }

    override fun setMicrophoneAccessEnabled(enabled: Boolean): Boolean {
        val spm = sensorPrivacyManager ?: throw IllegalStateException("SensorPrivacyManager unavailable")
        if (userManager?.hasUserRestriction(UserManager.DISALLOW_MICROPHONE_TOGGLE) == true) {
            throw SecurityException("Blocked by your admin")
        }
        spm.setSensorPrivacy(
            SensorPrivacyManager.Sources.SETTINGS,
            SensorPrivacyManager.Sensors.MICROPHONE,
            !enabled,
        )
        return true
    }

    override fun launchPermissionManager(): Boolean {
        val intent = Intent(Intent.ACTION_MANAGE_PERMISSIONS).apply {
            pm.permissionControllerPackageName?.takeIf { it.isNotBlank() }?.let { setPackage(it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }

    override fun launchPrivacyPermissionUsage(): Boolean {
        val intent = Intent(Intent.ACTION_REVIEW_PERMISSION_USAGE).apply {
            pm.permissionControllerPackageName?.takeIf { it.isNotBlank() }?.let { setPackage(it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }

    private fun backupService(): IBackupManager? =
        ServiceManager.getService(Context.BACKUP_SERVICE)?.let { IBackupManager.Stub.asInterface(it) }

    override fun loadBackupState(): BackupUiState {
        val bm = backupService() ?: return BackupUiState()
        val userId = myUserId()
        return try {
            val active = bm.isBackupServiceActive(userId)
            val enabled = active && bm.isBackupEnabled
            val autoRestore = Settings.Secure.getIntForUser(cr, Settings.Secure.BACKUP_AUTO_RESTORE, 1, userId) == 1
            val transport = bm.currentTransport.orEmpty()
            val dest = transport.takeIf { it.isNotBlank() }?.let { bm.getDestinationString(it) }
                ?.takeIf { it.isNotBlank() } ?: if (enabled) "On" else "Off"
            val cfgIntent = transport.takeIf { it.isNotBlank() }?.let { bm.getConfigurationIntent(it) }
            val dmIntent = transport.takeIf { it.isNotBlank() }?.let { bm.getDataManagementIntent(it) }
            val dmLabel = transport.takeIf { it.isNotBlank() }
                ?.let { runCatching { bm.getDataManagementLabelForUser(userId, it)?.toString() }.getOrNull() }
                ?.takeIf { it.isNotBlank() } ?: "Manage backup data"
            BackupUiState(
                serviceActive = active,
                backupEnabled = enabled,
                autoRestoreEnabled = autoRestore,
                transportName = transport,
                destinationLabel = dest,
                hasConfigIntent = cfgIntent != null && canResolve(cfgIntent),
                hasDataManagementIntent = dmIntent != null && canResolve(dmIntent),
                dataManagementLabel = dmLabel,
            )
        } catch (e: Throwable) {
            Log.w(TAG, "IBackupManager read failed", e)
            BackupUiState()
        }
    }

    override fun setBackupEnabled(enabled: Boolean): Boolean {
        val bm = backupService() ?: throw IllegalStateException("BackupManager unavailable")
        bm.setBackupEnabled(enabled)
        return true
    }

    override fun setAutoRestoreEnabled(enabled: Boolean): Boolean {
        val bm = backupService() ?: throw IllegalStateException("BackupManager unavailable")
        bm.setAutoRestore(enabled)
        return true
    }

    override fun launchBackupConfiguration(): Boolean {
        val bm = backupService() ?: throw IllegalStateException("BackupManager unavailable")
        val transport = bm.currentTransport ?: throw IllegalStateException("No backup transport")
        val intent = bm.getConfigurationIntent(transport)
            ?: throw IllegalStateException("No backup configuration activity")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    override fun launchBackupDataManagement(): Boolean {
        val bm = backupService() ?: throw IllegalStateException("BackupManager unavailable")
        val transport = bm.currentTransport ?: throw IllegalStateException("No backup transport")
        val intent = bm.getDataManagementIntent(transport)
            ?: throw IllegalStateException("No backup management activity")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    // --- Location (`LocationSettings`, `RecentLocationApps`, `LocationServices`) ---

    override fun loadLocationRecentAccess(showSystem: Boolean): LocationRecentAccessUiState {
        val aom = appOpsManager ?: return LocationRecentAccessUiState(showSystem = showSystem)
        val now = System.currentTimeMillis()
        val cutoff = now - TimeUnit.HOURS.toMillis(24)
        val ops = intArrayOf(
            AppOpsManager.OP_MONITOR_LOCATION,
            AppOpsManager.OP_MONITOR_HIGH_POWER_LOCATION,
            AppOpsManager.OP_FINE_LOCATION,
            AppOpsManager.OP_COARSE_LOCATION,
        )
        val pkgOps = runCatching { aom.getPackagesForOps(ops).orEmpty() }.getOrDefault(emptyList())
        val byPkg = LinkedHashMap<Pair<String, Int>, LocationRecentAppUi>()
        for (pOps in pkgOps) {
            val pkg = pOps.packageName ?: continue
            val uid = pOps.uid
            val userId = UserHandle.getUserId(uid)
            var latestMs = 0L
            var highBattery = false
            for (opEntry in pOps.ops) {
                val t = opEntry.getLastAccessTime(AppOpsManager.OP_FLAGS_ALL_TRUSTED)
                if (t > latestMs) latestMs = t
                if (opEntry.op == AppOpsManager.OP_MONITOR_HIGH_POWER_LOCATION && t >= cutoff) {
                    highBattery = true
                }
            }
            if (latestMs < cutoff) continue
            val appInfo = runCatching { pm.getApplicationInfoAsUser(pkg, 0, userId) }.getOrNull()
            val isSys = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (!showSystem && isSys && pkg == "android") continue
            if (!showSystem && isSys && pm.getLaunchIntentForPackage(pkg) == null) continue
            val label = appInfo?.let { pm.getApplicationLabel(it)?.toString()?.takeIf { s -> s.isNotBlank() } } ?: pkg
            val key = pkg to userId
            val existing = byPkg[key]
            if (existing == null || latestMs > existing.lastAccessTimeMs) {
                byPkg[key] = LocationRecentAppUi(
                    packageName = pkg,
                    userId = userId,
                    label = label,
                    lastAccessTimeMs = latestMs,
                    timeSummary = SystemSettingsLogic.formatRelativeLocationTime(latestMs, now),
                    highBattery = highBattery || (existing?.highBattery == true),
                    isSystem = isSys,
                )
            }
        }
        return LocationRecentAccessUiState(
            showSystem = showSystem,
            entries = byPkg.values.sortedByDescending { it.lastAccessTimeMs },
        )
    }

    override fun setLocationShowSystem(show: Boolean): Boolean =
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.LOCATION_SHOW_SYSTEM_OPS,
            if (show) 1 else 0,
            myUserId(),
        )

    override fun loadLocationServices(): LocationServicesUiState {
        val wifiAvail = wifiManager != null && pm.hasSystemFeature(PackageManager.FEATURE_WIFI)
        val btAvail = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        val wifiScan = if (wifiAvail) runCatching { wifiManager?.isScanAlwaysAvailable == true }.getOrDefault(false) else false
        val btScan = Settings.Global.getInt(cr, Settings.Global.BLE_SCAN_ALWAYS_AVAILABLE, 0) == 1
        return LocationServicesUiState(
            wifiScanningOn = wifiScan,
            bluetoothScanningOn = btScan,
            wifiScanningAvailable = wifiAvail,
            bluetoothScanningAvailable = btAvail,
        )
    }

    override fun setWifiScanning(enabled: Boolean): Boolean {
        val wm = wifiManager ?: throw IllegalStateException("WifiManager unavailable")
        wm.setScanAlwaysAvailable(enabled)
        return true
    }

    override fun setBluetoothScanning(enabled: Boolean): Boolean =
        Settings.Global.putInt(cr, Settings.Global.BLE_SCAN_ALWAYS_AVAILABLE, if (enabled) 1 else 0)

    override fun launchAppLocationPermissions(): Boolean {
        val intent = Intent(Intent.ACTION_MANAGE_PERMISSION_APPS).apply {
            pm.permissionControllerPackageName?.takeIf { it.isNotBlank() }?.let { setPackage(it) }
            putExtra(Intent.EXTRA_PERMISSION_NAME, "android.permission-group.LOCATION")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }

    // --- Multiple Users (`UserSettings.java` & `UserDetailsSettings.java`, full `MANAGE_USERS` under `android.uid.system`) ---

    override fun loadMultipleUsers(): MultipleUsersUiState {
        val um = userManager ?: return MultipleUsersUiState(supported = false)
        val supported = UserHandle.MU_ENABLED && UserManager.supportsMultipleUsers()
        val curId = myUserId()
        val isAdmin = runCatching { um.isAdminUser }.getOrDefault(false)
        val enabled = Settings.Global.getInt(cr, Settings.Global.USER_SWITCHER_ENABLED, 0) == 1
        val addLocked = Settings.Global.getInt(cr, Settings.Global.ADD_USERS_WHEN_LOCKED, 0) == 1
        val removeGuest = Settings.Global.getInt(cr, Settings.Global.REMOVE_GUEST_ON_EXIT, 1) == 1
        val switchable = runCatching {
            um.userSwitchability == UserManager.SWITCHABILITY_STATUS_OK
        }.getOrDefault(false)
        val canAddUser = isAdmin && runCatching {
            um.canAddMoreUsers(UserManager.USER_TYPE_FULL_SECONDARY)
        }.getOrDefault(false)
        val canAddGuest = runCatching {
            um.canAddMoreUsers(UserManager.USER_TYPE_FULL_GUEST)
        }.getOrDefault(false)
        val voiceCapable = runCatching { telephonyManager?.isVoiceCapable == true }.getOrDefault(false)
        val disallowRemove = runCatching {
            um.hasUserRestriction(UserManager.DISALLOW_REMOVE_USER)
        }.getOrDefault(false)
        val disallowGrantAdmin = runCatching {
            um.hasUserRestriction(UserManager.DISALLOW_GRANT_ADMIN)
        }.getOrDefault(false)
        val aliveFull = runCatching {
            um.aliveUsers.filter { it.supportsSwitchTo() && it.isFull }
        }.getOrDefault(emptyList())
        val adminCount = aliveFull.count { it.isAdmin && !it.isGuest }
        val users = aliveFull
            .map { info ->
                val isCurrent = info.id == curId
                val isMain = info.isMain
                val callsAllowed = !runCatching {
                    um.hasUserRestriction(UserManager.DISALLOW_OUTGOING_CALLS, UserHandle.of(info.id))
                }.getOrDefault(false)
                val canToggleAdmin = isAdmin &&
                    !disallowGrantAdmin &&
                    !isMain &&
                    !info.isGuest &&
                    !info.isRestricted &&
                    UserManager.isMultipleAdminEnabled()
                val canToggleCalls = isAdmin &&
                    voiceCapable &&
                    !isMain &&
                    !info.isGuest &&
                    !info.isRestricted
                val canDelete = isAdmin && !disallowRemove && !isMain && !isCurrent
                UserEntryUi(
                    id = info.id,
                    name = info.name?.takeIf { it.isNotBlank() }
                        ?: if (info.isGuest) "Guest" else "User ${info.id}",
                    isCurrent = isCurrent,
                    isAdmin = info.isAdmin,
                    isGuest = info.isGuest,
                    isInitialized = info.isInitialized,
                    isMain = isMain,
                    hasCustomPhoto = !info.iconPath.isNullOrBlank(),
                    callsAndSmsAllowed = callsAllowed,
                    canEditNameAndPhoto = !info.isGuest && (isCurrent || isAdmin),
                    canToggleAdmin = canToggleAdmin,
                    canToggleCallsAndSms = canToggleCalls,
                    canDelete = canDelete,
                    isLastAdmin = info.isAdmin && adminCount <= 1,
                )
            }
            .sortedWith(
                compareByDescending<UserEntryUi> { it.isCurrent }
                    .thenByDescending { it.isAdmin }
                    .thenBy { it.isGuest }
                    .thenBy { it.name.lowercase() },
            )
        return MultipleUsersUiState(
            supported = supported,
            multiUserEnabled = enabled,
            addUsersWhenLocked = addLocked,
            removeGuestOnExit = removeGuest,
            isAdminUser = isAdmin,
            canSwitchUsers = switchable,
            canAddUser = canAddUser,
            canAddGuest = canAddGuest && users.none { it.isGuest },
            currentUserId = curId,
            users = users,
        )
    }

    override fun setMultiUserEnabled(enabled: Boolean): Boolean =
        Settings.Global.putInt(cr, Settings.Global.USER_SWITCHER_ENABLED, if (enabled) 1 else 0)

    override fun setAddUsersWhenLocked(enabled: Boolean): Boolean =
        Settings.Global.putInt(cr, Settings.Global.ADD_USERS_WHEN_LOCKED, if (enabled) 1 else 0)

    override fun setRemoveGuestOnExit(enabled: Boolean): Boolean =
        Settings.Global.putInt(cr, Settings.Global.REMOVE_GUEST_ON_EXIT, if (enabled) 1 else 0)

    override fun createSecondaryUser(name: String): Boolean {
        val um = userManager ?: throw IllegalStateException("UserManager unavailable")
        val trimmed = name.trim().ifEmpty { "New user" }
        val created = um.createUser(trimmed, UserManager.USER_TYPE_FULL_SECONDARY, 0)
        return created != null
    }

    override fun createGuestUser(): Boolean {
        val um = userManager ?: throw IllegalStateException("UserManager unavailable")
        val guest = um.createGuest(context)
        return guest != null
    }

    override fun switchUser(userId: Int): Boolean =
        ActivityManager.getService().switchUser(userId)

    override fun removeUser(userId: Int): Boolean {
        val um = userManager ?: throw IllegalStateException("UserManager unavailable")
        val res = um.removeUserWhenPossible(UserHandle.of(userId), false)
        return res == UserManager.REMOVE_RESULT_REMOVED ||
            res == UserManager.REMOVE_RESULT_DEFERRED ||
            res == UserManager.REMOVE_RESULT_ALREADY_BEING_REMOVED
    }

    override fun renameUser(userId: Int, newName: String): Boolean {
        val um = userManager ?: throw IllegalStateException("UserManager unavailable")
        val trimmed = newName.trim()
        require(trimmed.isNotEmpty()) { "User name must not be blank" }
        um.setUserName(userId, trimmed)
        return true
    }

    override fun loadUserPhoto(userId: Int): Bitmap? =
        runCatching { userManager?.getUserIcon(userId) }.getOrNull()

    /**
     * Port of AOSP `EditUserPhotoController`: decodes chosen image URI, center-crops to square,
     * scales to `com.android.internal.R.dimen.user_icon_size`, and writes via `UserManager.setUserIcon`.
     */
    override fun setUserPhotoFromUri(userId: Int, photoUri: Uri): Boolean {
        val um = userManager ?: throw IllegalStateException("UserManager unavailable")
        val decoded = cr.openInputStream(photoUri)?.use { BitmapFactory.decodeStream(it) }
            ?: throw IllegalStateException("Unable to decode selected photo")
        val targetSize = runCatching {
            context.resources.getDimensionPixelSize(com.android.internal.R.dimen.user_icon_size)
        }.getOrDefault(256).coerceIn(64, 512)
        val side = min(decoded.width, decoded.height)
        val x = (decoded.width - side) / 2
        val y = (decoded.height - side) / 2
        val cropped = Bitmap.createBitmap(decoded, x, y, side, side)
        val scaled = Bitmap.createScaledBitmap(cropped, targetSize, targetSize, true)
        um.setUserIcon(userId, scaled)
        if (scaled !== cropped) cropped.recycle()
        if (cropped !== decoded) decoded.recycle()
        return true
    }

    override fun resetUserPhoto(userId: Int): Boolean {
        val um = userManager ?: throw IllegalStateException("UserManager unavailable")
        val drawable = UserIcons.getDefaultUserIcon(context.resources, userId, false)
        val bitmap = UserIcons.convertToBitmap(drawable)
        um.setUserIcon(userId, bitmap)
        return true
    }

    /** Port of AOSP `UserDetailsSettings.updateUserAdminStatus` (`UserDetailsSettings.java:743-755`). */
    override fun setUserAdmin(userId: Int, isAdmin: Boolean): Boolean {
        val um = userManager ?: throw IllegalStateException("UserManager unavailable")
        if (!isAdmin) {
            val adminCount = um.aliveUsers.count { it.isAdmin && !it.isGuest }
            val target = um.getUserInfo(userId)
            if (target != null && target.isAdmin && adminCount <= 1) {
                throw IllegalStateException("Cannot remove admin rights from the only admin user")
            }
            um.revokeUserAdmin(userId)
        } else {
            um.setUserAdmin(userId)
        }
        return true
    }

    /** Port of AOSP `UserDetailsSettings.enableCallsAndSms` (`UserDetailsSettings.java:727-734`). */
    override fun setUserCallsAndSmsEnabled(userId: Int, enabled: Boolean): Boolean {
        val um = userManager ?: throw IllegalStateException("UserManager unavailable")
        val profiles = um.getProfileIdsWithDisabled(userId)
        for (pid in profiles) {
            val handle = UserHandle.of(pid)
            um.setUserRestriction(UserManager.DISALLOW_OUTGOING_CALLS, !enabled, handle)
            um.setUserRestriction(UserManager.DISALLOW_SMS, !enabled, handle)
        }
        return true
    }

    // --- Accounts & Credential Providers (`AccountDashboardFragment`, `DefaultCombinedPicker`, `AddAccountSettings`, `AccountSyncSettings`) ---

    override fun loadCredentialProviders(): CredentialProvidersUiState {
        val userId = myUserId()
        val cm = credentialManager
        val cmSupported = cm != null && runCatching { CredentialManager.isServiceEnabled(context) }.getOrDefault(false)
        val primaryAutofillRaw = Settings.Secure.getStringForUser(cr, Settings.Secure.AUTOFILL_SERVICE, userId)
            ?.takeIf { it.isNotBlank() }
        val primaryAutofillComp = primaryAutofillRaw?.let { ComponentName.unflattenFromString(it) }
        val primaryAutofillLabel = primaryAutofillComp?.packageName?.let { resolveAppLabel(it) } ?: "None"

        val credProviders = if (cmSupported && cm != null) {
            runCatching {
                cm.getCredentialProviderServices(
                    userId,
                    CredentialManager.PROVIDER_FILTER_USER_PROVIDERS_INCLUDING_HIDDEN,
                ).map { info ->
                    val comp = info.componentName
                    CredentialProviderItemUi(
                        componentName = comp.flattenToString(),
                        packageName = comp.packageName,
                        label = info.getLabel(context)?.toString()?.takeIf { it.isNotBlank() }
                            ?: resolveAppLabel(comp.packageName) ?: comp.packageName,
                        isPrimary = info.isPrimary,
                        isEnabled = info.isEnabled,
                        isAutofillCapable = false,
                    )
                }.sortedBy { it.label.lowercase() }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val autofillResolved = runCatching {
            pm.queryIntentServices(Intent(AutofillService.SERVICE_INTERFACE), PackageManager.GET_META_DATA)
        }.getOrDefault(emptyList())
        val autofillList = autofillResolved.mapNotNull { ri ->
            val si = ri.serviceInfo ?: return@mapNotNull null
            val comp = ComponentName(si.packageName, si.name)
            val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
                ?: resolveAppLabel(si.packageName) ?: si.packageName
            CredentialProviderItemUi(
                componentName = comp.flattenToString(),
                packageName = si.packageName,
                label = label,
                isPrimary = comp == primaryAutofillComp,
                isEnabled = comp == primaryAutofillComp,
                isAutofillCapable = true,
            )
        }.sortedBy { it.label.lowercase() }

        return CredentialProvidersUiState(
            credentialManagerSupported = cmSupported,
            primaryAutofillComponent = primaryAutofillRaw,
            primaryAutofillLabel = primaryAutofillLabel,
            providers = credProviders,
            autofillServices = autofillList,
        )
    }

    override fun setPrimaryCredentialAndAutofill(componentName: String?): Boolean {
        val userId = myUserId()
        val ok = Settings.Secure.putStringForUser(
            cr,
            Settings.Secure.AUTOFILL_SERVICE,
            componentName.orEmpty(),
            userId,
        )
        // If this package also has a CredentialProviderService, mark it primary in CredentialManager.
        val cm = credentialManager
        if (cm != null && CredentialManager.isServiceEnabled(context)) {
            val all = runCatching {
                cm.getCredentialProviderServices(
                    userId,
                    CredentialManager.PROVIDER_FILTER_USER_PROVIDERS_INCLUDING_HIDDEN,
                )
            }.getOrDefault(emptyList())
            val selectedPkg = componentName?.let { ComponentName.unflattenFromString(it)?.packageName }
            val primaryMatches = if (selectedPkg != null) {
                all.filter { it.componentName.packageName == selectedPkg }
                    .map { it.componentName.flattenToString() }
            } else {
                emptyList()
            }
            val enabledList = (all.filter { it.isEnabled }.map { it.componentName.flattenToString() } + primaryMatches)
                .distinct()
            if (primaryMatches.isNotEmpty() || selectedPkg == null) {
                applyCredentialManagerProviders(cm, primaryMatches, enabledList, userId)
            }
        }
        return ok
    }

    override fun setCredentialProviderEnabled(componentName: String, enabled: Boolean): Boolean {
        val userId = myUserId()
        val cm = credentialManager ?: throw IllegalStateException("CredentialManager unavailable")
        val all = cm.getCredentialProviderServices(
            userId,
            CredentialManager.PROVIDER_FILTER_USER_PROVIDERS_INCLUDING_HIDDEN,
        )
        val primary = all.filter { it.isPrimary }.map { it.componentName.flattenToString() }.toMutableList()
        val providers = all.filter { it.isEnabled }.map { it.componentName.flattenToString() }.toMutableList()
        if (enabled) {
            if (componentName !in providers) providers.add(componentName)
        } else {
            providers.remove(componentName)
            primary.remove(componentName)
        }
        applyCredentialManagerProviders(cm, primary, providers, userId)
        return true
    }

    private fun applyCredentialManagerProviders(
        cm: CredentialManager,
        primary: List<String>,
        providers: List<String>,
        userId: Int,
    ) {
        val latch = CountDownLatch(1)
        var failure: Throwable? = null
        cm.setEnabledProviders(
            primary,
            providers,
            userId,
            { it.run() },
            object : OutcomeReceiver<Void, SetEnabledProvidersException> {
                override fun onResult(result: Void?) {
                    latch.countDown()
                }

                override fun onError(error: SetEnabledProvidersException) {
                    failure = error
                    latch.countDown()
                }
            },
        )
        latch.await(2, TimeUnit.SECONDS)
        failure?.let { throw it }
    }

    override fun loadAuthenticatorTypes(): List<AuthenticatorTypeUi> {
        val am = accountManager ?: return emptyList()
        val types = runCatching { am.getAuthenticatorTypesAsUser(myUserId()) }.getOrDefault(emptyArray())
        return types.map { desc ->
            val label = try {
                val res = pm.getResourcesForApplication(desc.packageName)
                if (desc.labelId != 0) res.getText(desc.labelId).toString() else desc.type
            } catch (_: Throwable) {
                resolveAppLabel(desc.packageName) ?: desc.type
            }
            AuthenticatorTypeUi(
                accountType = desc.type,
                label = label,
                packageName = desc.packageName,
            )
        }.sortedBy { it.label.lowercase() }
    }

    override fun launchAddAccount(accountType: String): Boolean {
        val am = accountManager ?: throw IllegalStateException("AccountManager unavailable")
        val latch = CountDownLatch(1)
        var launchIntent: Intent? = null
        var error: Throwable? = null
        am.addAccountAsUser(
            accountType,
            null,
            null,
            Bundle(),
            null,
            { future ->
                try {
                    val bundle = future.result
                    launchIntent = bundle?.getParcelable(AccountManager.KEY_INTENT, Intent::class.java)
                } catch (e: Throwable) {
                    error = e
                } finally {
                    latch.countDown()
                }
            },
            null,
            UserHandle.of(myUserId()),
        )
        latch.await(3, TimeUnit.SECONDS)
        error?.let { throw it }
        val intent = launchIntent ?: return true
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    override fun loadAccountDetail(accountName: String, accountType: String): AccountDetailUiState {
        val userId = myUserId()
        val account = Account(accountName, accountType)
        val typeLabel = loadAuthenticatorTypes().firstOrNull { it.accountType == accountType }?.label ?: accountType
        val masterAuto = runCatching { ContentResolver.getMasterSyncAutomaticallyAsUser(userId) }.getOrDefault(true)
        val syncAdapters = runCatching {
            val activeSyncs = ContentResolver.getCurrentSyncsAsUser(userId)
                .filter { it.account == account }
                .map { it.authority }
                .toSet()
            ContentResolver.getSyncAdapterTypesAsUser(userId)
                .filter { it.accountType == accountType && it.isUserVisible }
                .filter { ContentResolver.getIsSyncableAsUser(account, it.authority, userId) > 0 }
                .map { adapter ->
                    val pi = pm.resolveContentProviderAsUser(adapter.authority, 0, userId)
                    val label = pi?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: adapter.authority
                    val status = ContentResolver.getSyncStatusAsUser(account, adapter.authority, userId)
                    AccountSyncAdapterUi(
                        authority = adapter.authority,
                        label = label,
                        syncEnabled = ContentResolver.getSyncAutomaticallyAsUser(account, adapter.authority, userId),
                        syncingNow = adapter.authority in activeSyncs,
                        lastSuccessTimeMs = status?.lastSuccessTime ?: 0L,
                    )
                }
                .sortedBy { it.label.lowercase() }
        }.getOrDefault(emptyList())
        val canRemove = runCatching {
            userManager?.hasUserRestriction(UserManager.DISALLOW_MODIFY_ACCOUNTS) != true
        }.getOrDefault(true)
        return AccountDetailUiState(
            accountName = accountName,
            accountType = accountType,
            typeLabel = typeLabel,
            masterAutoSyncOn = masterAuto,
            canRemoveAccount = canRemove,
            syncAdapters = syncAdapters,
        )
    }

    override fun setAccountSyncEnabled(
        accountName: String,
        accountType: String,
        authority: String,
        enabled: Boolean,
    ): Boolean {
        ContentResolver.setSyncAutomaticallyAsUser(Account(accountName, accountType), authority, enabled, myUserId())
        return true
    }

    override fun requestAccountSyncNow(accountName: String, accountType: String, authority: String): Boolean {
        val extras = Bundle().apply {
            putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
            putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
        }
        ContentResolver.requestSyncAsUser(Account(accountName, accountType), authority, myUserId(), extras)
        return true
    }

    override fun removeAccount(accountName: String, accountType: String): Boolean {
        val am = accountManager ?: throw IllegalStateException("AccountManager unavailable")
        val future = am.removeAccountAsUser(
            Account(accountName, accountType),
            null,
            null,
            null,
            UserHandle.of(myUserId()),
        )
        val bundle = future.getResult(5, TimeUnit.SECONDS)
        return bundle?.getBoolean(AccountManager.KEY_BOOLEAN_RESULT, false) == true
    }

    // --- Languages, Regional Preferences, Voice Input & TTS (`LocaleListEditor`, `RegionalPreferencesDataUtils`, `TextToSpeechSettings`) ---

    override fun loadSystemLanguages(): List<SystemLanguageItemUi> {
        val list = LocaleList.getDefault()
        val out = mutableListOf<SystemLanguageItemUi>()
        for (i in 0 until list.size()) {
            val loc = list.get(i)
            val name = loc.getDisplayLanguage(loc).replaceFirstChar { it.titlecase(loc) }
            val region = loc.getDisplayCountry(loc)
            out.add(SystemLanguageItemUi(loc.toLanguageTag(), name, region))
        }
        return out
    }

    override fun updateSystemLanguageTags(tags: List<String>): Boolean {
        if (tags.isEmpty()) throw IllegalArgumentException("At least one language is required")
        val locales = tags.map { Locale.forLanguageTag(it) }.toTypedArray()
        LocalePicker.updateLocales(LocaleList(*locales))
        return true
    }

    override fun loadAddLanguageOptions(existingTags: Set<String>): List<AddLanguageOptionUi> {
        val uiLocale = Locale.getDefault()
        val assetLocales = runCatching {
            LocalePicker.getAllAssetLocales(context, false).map { it.locale }
        }.getOrDefault(emptyList())
        val source = if (assetLocales.isNotEmpty()) assetLocales else Locale.getAvailableLocales().filter {
            it.language.isNotBlank() && it.country.isNotBlank()
        }
        val existingNorm = existingTags.map { Locale.forLanguageTag(it).toLanguageTag() }.toSet()
        return source
            .distinctBy { it.toLanguageTag() }
            .map { loc ->
                val tag = loc.toLanguageTag()
                val nativeName = loc.getDisplayName(loc).replaceFirstChar { it.titlecase(loc) }
                val localized = loc.getDisplayName(uiLocale).replaceFirstChar { it.titlecase(uiLocale) }
                AddLanguageOptionUi(
                    languageTag = tag,
                    nativeName = nativeName,
                    localizedName = localized,
                    alreadyAdded = tag in existingNorm,
                )
            }
            .sortedBy { it.localizedName.lowercase() }
    }

    override fun loadAppLanguagesList(): List<AppLanguageRowUi> {
        val userId = myUserId()
        val lm = context.getSystemService(android.app.LocaleManager::class.java)
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(launcherIntent, 0) }.getOrDefault(emptyList())
        return resolved.mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
            val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            val appLocales = runCatching { lm?.getApplicationLocales(pkg) }.getOrNull()
            val curLabel = if (appLocales != null && !appLocales.isEmpty) {
                val loc = appLocales.get(0)
                loc.getDisplayName(loc).replaceFirstChar { it.titlecase(loc) }
            } else {
                "System default"
            }
            AppLanguageRowUi(
                packageName = pkg,
                userId = userId,
                label = label,
                currentLanguageLabel = curLabel,
            )
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    override fun loadRegionalPreferences(): RegionalPreferencesUiState {
        val record = Settings.System.getStringForUser(cr, Settings.System.LOCALE_PREFERENCES, myUserId())
            ?.takeIf { it.isNotBlank() }
        val prefLocale = record?.let { Locale.forLanguageTag(it) }
        val temp = prefLocale?.getUnicodeLocaleType("mu")
            ?: runCatching { LocalePreferences.getTemperatureUnit(false) }.getOrDefault("")
        val fw = prefLocale?.getUnicodeLocaleType("fw")
            ?: runCatching { LocalePreferences.getFirstDayOfWeek(false) }.getOrDefault("")
        val ms = prefLocale?.getUnicodeLocaleType("ms").orEmpty()
        return RegionalPreferencesUiState(
            temperatureCode = temp.orEmpty(),
            firstDayCode = fw.orEmpty(),
            measurementCode = ms,
        )
    }

    override fun saveRegionalPreferences(
        tempCode: String,
        firstDayCode: String,
        measurementCode: String,
    ): Boolean {
        val userId = myUserId()
        val tag = SystemSettingsLogic.buildRegionalPreferenceTag(tempCode, firstDayCode, measurementCode)
        val ok = Settings.System.putStringForUser(cr, Settings.System.LOCALE_PREFERENCES, tag, userId)
        // Mirror RegionalPreferencesDataUtils.savePreference: also apply Unicode extensions onto LocaleList.
        val current = LocaleList.getDefault()
        val updated = Array(current.size()) { i ->
            val b = Locale.Builder().setLocale(current.get(i))
            b.setUnicodeLocaleKeyword("mu", tempCode.takeIf { it.isNotBlank() })
            b.setUnicodeLocaleKeyword("fw", firstDayCode.takeIf { it.isNotBlank() })
            b.setUnicodeLocaleKeyword("ms", measurementCode.takeIf { it.isNotBlank() })
            b.build()
        }
        LocalePicker.updateLocales(LocaleList(*updated))
        return ok
    }

    override fun loadVoiceInputServices(): List<VoiceInputItemUi> {
        val current = Settings.Secure.getStringForUser(cr, Settings.Secure.VOICE_RECOGNITION_SERVICE, myUserId())
            ?.let { ComponentName.unflattenFromString(it) }
        val resolved = runCatching {
            pm.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), PackageManager.GET_META_DATA)
        }.getOrDefault(emptyList())
        return resolved.mapNotNull { ri ->
            val si = ri.serviceInfo ?: return@mapNotNull null
            val comp = ComponentName(si.packageName, si.name)
            VoiceInputItemUi(
                componentName = comp.flattenToString(),
                label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: si.packageName,
                selected = comp == current,
            )
        }.sortedBy { it.label.lowercase() }
    }

    override fun setVoiceInputService(componentName: String): Boolean =
        Settings.Secure.putStringForUser(cr, Settings.Secure.VOICE_RECOGNITION_SERVICE, componentName, myUserId())

    override fun loadTtsState(): TtsUiState {
        val userId = myUserId()
        val helper = TtsEngines(context)
        val engines = runCatching { helper.engines.orEmpty() }.getOrDefault(emptyList())
        val defaultPkg = Settings.Secure.getStringForUser(cr, Settings.Secure.TTS_DEFAULT_SYNTH, userId)
            ?.takeIf { it.isNotBlank() } ?: helper.defaultEngine.orEmpty()
        val engineItems = engines.map { eng ->
            TtsEngineItemUi(
                packageName = eng.name,
                label = eng.label?.takeIf { it.isNotBlank() } ?: resolveAppLabel(eng.name) ?: eng.name,
                selected = eng.name == defaultPkg,
                hasSettingsIntent = runCatching { helper.getSettingsIntent(eng.name) != null }.getOrDefault(false),
            )
        }.sortedBy { it.label.lowercase() }
        val curEngineLabel = engineItems.firstOrNull { it.selected }?.label
            ?: defaultPkg.takeIf { it.isNotBlank() }?.let { resolveAppLabel(it) } ?: "None"
        val localePref = if (defaultPkg.isNotBlank()) {
            runCatching { helper.getLocalePrefForEngine(defaultPkg) }.getOrNull()
        } else {
            null
        }
        val localeTag = localePref?.toLanguageTag().orEmpty()
        val localeLabel = if (localePref != null) {
            localePref.displayName.ifBlank { localeTag }
        } else {
            "Use system language"
        }
        val rate = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.TTS_DEFAULT_RATE,
            SystemSettingsLogic.TTS_DEFAULT_RATE,
            userId,
        )
        val pitch = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.TTS_DEFAULT_PITCH,
            SystemSettingsLogic.TTS_DEFAULT_PITCH,
            userId,
        )
        val localeOptions = buildList {
            add(TtsLocaleOptionUi("", "Use system language"))
            val defaults = LocaleList.getDefault()
            for (i in 0 until defaults.size()) {
                val loc = defaults.get(i)
                add(TtsLocaleOptionUi(loc.toLanguageTag(), loc.displayName))
            }
            for (loc in listOf(Locale.US, Locale.UK, Locale.GERMANY, Locale.FRANCE, Locale.ITALY, Locale.JAPAN)) {
                val tag = loc.toLanguageTag()
                if (none { it.languageTag == tag }) {
                    add(TtsLocaleOptionUi(tag, loc.displayName))
                }
            }
        }
        return TtsUiState(
            engines = engineItems,
            currentEnginePackage = defaultPkg,
            currentEngineLabel = curEngineLabel,
            currentLocaleTag = localeTag,
            currentLocaleLabel = localeLabel,
            availableLocales = localeOptions,
            speechRatePercent = SystemSettingsLogic.ttsRateToSliderPercent(rate),
            speechRateRaw = rate,
            pitchPercent = SystemSettingsLogic.ttsPitchToSliderPercent(pitch),
            pitchRaw = pitch,
        )
    }

    override fun setTtsEngine(packageName: String): Boolean =
        Settings.Secure.putStringForUser(cr, Settings.Secure.TTS_DEFAULT_SYNTH, packageName, myUserId())

    override fun setTtsLocale(enginePackage: String, languageTag: String): Boolean {
        val helper = TtsEngines(context)
        val locale = languageTag.takeIf { it.isNotBlank() }?.let { Locale.forLanguageTag(it) }
        helper.updateLocalePrefForEngine(enginePackage, locale)
        return true
    }

    override fun setTtsSpeechRate(rate: Int): Boolean =
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.TTS_DEFAULT_RATE,
            rate.coerceIn(SystemSettingsLogic.TTS_MIN_RATE, SystemSettingsLogic.TTS_MAX_RATE),
            myUserId(),
        )

    override fun setTtsPitch(pitch: Int): Boolean =
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.TTS_DEFAULT_PITCH,
            pitch.coerceIn(SystemSettingsLogic.TTS_MIN_PITCH, SystemSettingsLogic.TTS_MAX_PITCH),
            myUserId(),
        )

    override fun playTtsSample(enginePackage: String, rate: Int, pitch: Int, languageTag: String): Boolean {
        activeTts?.shutdown()
        var ttsRef: TextToSpeech? = null
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                val tts = ttsRef ?: return@OnInitListener
                val loc = languageTag.takeIf { it.isNotBlank() }?.let { Locale.forLanguageTag(it) } ?: Locale.getDefault()
                tts.language = loc
                tts.setSpeechRate(rate / 100f)
                tts.setPitch(pitch / 100f)
                tts.speak("This is an example of speech synthesis.", TextToSpeech.QUEUE_FLUSH, null, "vibeos_sample")
            }
        }
        ttsRef = if (enginePackage.isNotBlank()) {
            TextToSpeech(context, listener, enginePackage)
        } else {
            TextToSpeech(context, listener)
        }
        activeTts = ttsRef
        return true
    }

    override fun launchTtsEngineSettings(enginePackage: String): Boolean {
        val intent = TtsEngines(context).getSettingsIntent(enginePackage)
            ?: throw IllegalStateException("Engine has no settings activity")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    // --- Virtual Keyboards (`AvailableVirtualKeyboardFragment.java`, `InputMethodPreference.java`) ---

    override fun loadManageKeyboards(): ManageKeyboardsUiState {
        val imm = inputMethodManager ?: return ManageKeyboardsUiState()
        val allImes = runCatching { imm.inputMethodList.orEmpty() }.getOrDefault(emptyList())
        val enabledIds = runCatching { imm.enabledInputMethodList.orEmpty().map { it.id }.toSet() }
            .getOrDefault(emptySet())
        val defaultId = Settings.Secure.getStringForUser(cr, Settings.Secure.DEFAULT_INPUT_METHOD, myUserId()).orEmpty()
        val permitted = runCatching { devicePolicyManager?.permittedInputMethods }.getOrNull()
        val enabledSystemAsciiCount = allImes.count { imi ->
            imi.id in enabledIds && isSystemIme(imi) && imi.isAuxiliaryIme.not()
        }
        val items = allImes.map { imi ->
            val isSys = isSystemIme(imi)
            val isEnabled = imi.id in enabledIds
            val alwaysChecked = isEnabled && isSys && !imi.isAuxiliaryIme && enabledSystemAsciiCount <= 1
            val allowed = permitted == null || imi.packageName in permitted
            val label = imi.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: imi.packageName
            val subCount = imi.subtypeCount
            val subText = if (subCount > 0) "$subCount layouts" else imi.packageName
            VirtualKeyboardItemUi(
                id = imi.id,
                packageName = imi.packageName,
                label = label,
                subtitle = subText,
                enabled = isEnabled,
                isSystem = isSys,
                isAlwaysChecked = alwaysChecked,
                allowedByAdmin = allowed,
                settingsActivityName = imi.settingsActivity?.takeIf { it.isNotBlank() },
            )
        }.sortedWith(compareByDescending<VirtualKeyboardItemUi> { it.enabled }.thenBy { it.label.lowercase() })
        return ManageKeyboardsUiState(keyboards = items, currentDefaultId = defaultId)
    }

    private fun isSystemIme(imi: InputMethodInfo): Boolean =
        ((imi.serviceInfo?.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) != 0

    override fun setVirtualKeyboardEnabled(imeId: String, enabled: Boolean): Boolean {
        val userId = myUserId()
        val raw = Settings.Secure.getStringForUser(cr, Settings.Secure.ENABLED_INPUT_METHODS, userId)
        val updated = SystemSettingsLogic.updateEnabledInputMethods(raw, imeId, enabled)
        if (updated.isBlank()) {
            throw IllegalStateException("At least one keyboard must stay enabled")
        }
        val ok = Settings.Secure.putStringForUser(cr, Settings.Secure.ENABLED_INPUT_METHODS, updated, userId)
        val currentDefault = Settings.Secure.getStringForUser(cr, Settings.Secure.DEFAULT_INPUT_METHOD, userId)
        if (!enabled && currentDefault == imeId) {
            val fallback = updated.split(':').firstOrNull()?.substringBefore(';').orEmpty()
            if (fallback.isNotEmpty()) {
                Settings.Secure.putStringForUser(cr, Settings.Secure.DEFAULT_INPUT_METHOD, fallback, userId)
            }
        }
        return ok
    }

    override fun launchKeyboardSettings(packageName: String, activityName: String): Boolean {
        val intent = Intent(Intent.ACTION_MAIN)
            .setClassName(packageName, activityName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    // --- Date & Time (`DateTimeSettings`, `TimeManager`, `TimeDetector`, `TimeZoneDetector`) ---

    override fun loadDateTimeManual(): DateTimeManualUiState {
        val tm = timeManager
        val autoTime = runCatching {
            tm?.timeCapabilitiesAndConfig?.configuration?.isAutoDetectionEnabled
        }.getOrNull() ?: (Settings.Global.getInt(cr, Settings.Global.AUTO_TIME, 1) != 0)
        val tzCapCfg = runCatching { tm?.timeZoneCapabilitiesAndConfig }.getOrNull()
        val autoTz = tzCapCfg?.configuration?.isAutoDetectionEnabled
            ?: (Settings.Global.getInt(cr, Settings.Global.AUTO_TIME_ZONE, 1) != 0)
        val geoSupported = tzCapCfg?.capabilities?.configureGeoDetectionEnabledCapability
            ?.let { it != Capabilities.CAPABILITY_NOT_SUPPORTED } ?: false
        val geoEnabled = tzCapCfg?.configuration?.isGeoDetectionEnabled ?: false
        val tz = TimeZone.getDefault()
        val offsetStr = SystemSettingsLogic.formatGmtOffset(tz.getOffset(System.currentTimeMillis()))
        val disp = runCatching { ZoneId.systemDefault().getDisplayName(TextStyle.FULL, Locale.getDefault()) }
            .getOrDefault(tz.displayName)
        return DateTimeManualUiState(
            autoTimeOn = autoTime,
            autoTimeZoneOn = autoTz,
            geoTzSupported = geoSupported,
            geoTzEnabled = geoEnabled,
            epochMillis = System.currentTimeMillis(),
            timeZoneId = tz.id,
            timeZoneDisplay = "$offsetStr $disp",
        )
    }

    override fun setAutoTimeConfig(enabled: Boolean): Boolean {
        val tm = timeManager
        if (tm != null) {
            val cfg = TimeConfiguration.Builder().setAutoDetectionEnabled(enabled).build()
            if (tm.updateTimeConfiguration(cfg)) return true
        }
        return Settings.Global.putInt(cr, Settings.Global.AUTO_TIME, if (enabled) 1 else 0)
    }

    override fun setAutoTimeZoneConfig(enabled: Boolean, geoEnabled: Boolean?): Boolean {
        val tm = timeManager
        if (tm != null) {
            val builder = TimeZoneConfiguration.Builder().setAutoDetectionEnabled(enabled)
            if (geoEnabled != null) builder.setGeoDetectionEnabled(geoEnabled)
            if (tm.updateTimeZoneConfiguration(builder.build())) return true
        }
        return Settings.Global.putInt(cr, Settings.Global.AUTO_TIME_ZONE, if (enabled) 1 else 0)
    }

    override fun setManualDateTime(epochMillis: Long): Boolean {
        val td = timeDetector ?: throw IllegalStateException("TimeDetector unavailable")
        val suggestion = TimeDetector.createManualTimeSuggestion(epochMillis, "VibeSettings: Set time")
        return td.suggestManualTime(suggestion)
    }

    override fun loadTimeZones(): List<TimeZoneOptionUi> {
        val now = System.currentTimeMillis()
        val locale = Locale.getDefault()
        return TimeZone.getAvailableIDs()
            .filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") }
            .distinct()
            .map { id ->
                val tz = TimeZone.getTimeZone(id)
                val offset = tz.getOffset(now)
                val city = id.substringAfterLast('/').replace('_', ' ')
                val region = id.substringBefore('/').replace('_', ' ')
                val disp = runCatching {
                    ZoneId.of(id).getDisplayName(TextStyle.FULL, locale)
                }.getOrDefault(tz.displayName)
                TimeZoneOptionUi(
                    id = id,
                    displayName = "$disp · $region",
                    cityName = city,
                    gmtOffsetText = SystemSettingsLogic.formatGmtOffset(offset),
                    offsetMillis = offset,
                )
            }
            .sortedWith(compareBy<TimeZoneOptionUi> { it.offsetMillis }.thenBy { it.cityName.lowercase() })
    }

    override fun setManualTimeZone(timeZoneId: String): Boolean {
        val tzd = timeZoneDetector ?: throw IllegalStateException("TimeZoneDetector unavailable")
        val suggestion = TimeZoneDetector.createManualTimeZoneSuggestion(timeZoneId, "VibeSettings: Set time zone")
        return tzd.suggestManualTimeZone(suggestion)
    }

    // --- Helpers ---

    private fun resolveAppLabel(pkg: String): String? = try {
        val info = pm.getApplicationInfo(pkg, 0)
        pm.getApplicationLabel(info)?.toString()?.takeIf { it.isNotBlank() }
    } catch (_: Throwable) {
        null
    }

    private fun isPackageInstalled(pkg: String): Boolean = try {
        pm.getPackageInfo(pkg, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun canResolve(intent: Intent): Boolean =
        pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null

    companion object {
        private const val TAG = "SystemPlatformBridge"
        const val TARGET_DALTONIZER =
            "com.android.server.accessibility/com.android.server.accessibility.Daltonizer"
        const val TARGET_COLOR_INVERSION =
            "com.android.server.accessibility/com.android.server.accessibility.ColorInversion"
        const val TARGET_MAGNIFICATION =
            "com.android.server.accessibility.MagnificationController"
    }
}

/**
 * Backend repository wrapping [SystemPlatformBridge] with uniform [SettingsActionResult]
 * error reporting — never swallows exceptions, always logs and surfaces real failure causes.
 */
class SystemBackendRepository(
    val bridge: SystemPlatformBridge,
) {
    private inline fun runOp(label: String, detail: String, block: () -> Boolean): SettingsActionResult = try {
        if (block()) {
            SettingsActionResult.Ok
        } else {
            Log.w(TAG, "$detail returned false")
            SettingsActionResult.failed(label, detail = "system rejected change")
        }
    } catch (e: Throwable) {
        Log.e(TAG, "$detail failed", e)
        SettingsActionResult.failed(label, e)
    }

    // Battery
    fun loadBatterySaver(): BatterySaverUiState = bridge.loadBatterySaver()
    fun setBatterySaverEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Battery Saver", "setBatterySaverEnabled($enabled)") {
            bridge.setBatterySaverEnabled(enabled)
        }

    fun setBatterySaverSchedule(
        mode: SystemSettingsLogic.BatterySaverScheduleMode,
        triggerPercent: Int,
    ): SettingsActionResult = runOp(
        "Couldn’t update Battery Saver schedule",
        "setBatterySaverSchedule($mode, $triggerPercent)",
    ) {
        bridge.setBatterySaverSchedule(mode, triggerPercent)
    }

    fun setBatterySaverStickyAutoDisable(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update Battery Saver shutoff", "setBatterySaverStickyAutoDisable($enabled)") {
            bridge.setBatterySaverStickyAutoDisable(enabled)
        }

    fun loadBatteryUsageEntries(): Pair<List<BatteryUsageAppItemUi>, List<BatteryUsageAppItemUi>> =
        bridge.loadBatteryUsageEntries()

    // Storage
    fun loadStorageSummary(): StorageOverviewUiState = bridge.loadStorageSummary()
    fun loadStorageOverview(): StorageOverviewUiState = bridge.loadStorageOverview()
    fun loadStorageTrash(): StorageTrashUiState = bridge.loadStorageTrash()
    fun emptyStorageTrash(): SettingsActionResult =
        runOp("Couldn’t empty trash", "emptyStorageTrash()") {
            bridge.emptyStorageTrash() >= 0
        }

    fun launchStorageCategoryDocuments(rootId: String): SettingsActionResult =
        runOp("Couldn’t open files category", "launchStorageCategoryDocuments($rootId)") {
            bridge.launchStorageCategoryDocuments(rootId)
        }

    fun launchManageStorage(): SettingsActionResult =
        runOp("Couldn’t open storage manager", "launchManageStorage()") {
            bridge.launchManageStorage()
        }

    fun launchExternalTrash(): SettingsActionResult =
        runOp("Couldn’t open trash", "launchExternalTrash()") {
            bridge.launchExternalTrash()
        }

    // Sound pickers
    fun createRingtonePickerIntent(ringtoneType: Int, title: String): Intent =
        bridge.createRingtonePickerIntent(ringtoneType, title)

    fun saveDefaultRingtone(ringtoneType: Int, uri: Uri?): SettingsActionResult =
        runOp("Couldn’t update sound", "saveDefaultRingtone($ringtoneType)") {
            bridge.saveDefaultRingtone(ringtoneType, uri)
        }

    // Display & Navigation
    fun loadNightLight(): NightLightUiState = bridge.loadNightLight()
    fun setNightLightActivated(activated: Boolean): SettingsActionResult =
        runOp("Couldn’t change Night Light", "setNightLightActivated($activated)") {
            bridge.setNightLightActivated(activated)
        }

    fun setNightLightAutoMode(mode: Int): SettingsActionResult =
        runOp("Couldn’t change Night Light schedule", "setNightLightAutoMode($mode)") {
            bridge.setNightLightAutoMode(mode)
        }

    fun setNightLightCustomTime(isStart: Boolean, hour: Int, minute: Int): SettingsActionResult =
        runOp("Couldn’t change Night Light time", "setNightLightCustomTime($isStart,$hour:$minute)") {
            bridge.setNightLightCustomTime(isStart, hour, minute)
        }

    fun setNightLightTemperature(kelvin: Int): SettingsActionResult =
        runOp("Couldn’t change Night Light intensity", "setNightLightTemperature($kelvin)") {
            bridge.setNightLightTemperature(kelvin)
        }

    fun loadScreenTimeout(): ScreenTimeoutUiState = bridge.loadScreenTimeout()
    fun setScreenTimeoutMs(millis: Long): SettingsActionResult =
        runOp("Couldn’t change screen timeout", "setScreenTimeoutMs($millis)") {
            bridge.setScreenTimeoutMs(millis)
        }

    fun loadSystemNavigation(): SystemNavigationUiState = bridge.loadSystemNavigation()
    fun setNavigationModeOverlay(overlayPkg: String): SettingsActionResult =
        runOp("Couldn’t change navigation mode", "setNavigationModeOverlay($overlayPkg)") {
            bridge.setNavigationModeOverlay(overlayPkg)
        }

    fun setBackGestureSensitivity(isLeft: Boolean, scale: Float): SettingsActionResult =
        runOp("Couldn’t change back gesture sensitivity", "setBackGestureSensitivity($isLeft,$scale)") {
            bridge.setBackGestureSensitivity(isLeft, scale)
        }

    fun loadPowerButtonHold(): PowerButtonHoldUiState = bridge.loadPowerButtonHold()
    fun setPowerButtonLongPress(behavior: Int): SettingsActionResult =
        runOp("Couldn’t change power button setting", "setPowerButtonLongPress($behavior)") {
            bridge.setPowerButtonLongPress(behavior)
        }

    // Accessibility
    fun loadColorMotion(): ColorMotionUiState = bridge.loadColorMotion()
    fun setDisableWindowBlurs(disabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change window blur setting", "setDisableWindowBlurs($disabled)") {
            bridge.setDisableWindowBlurs(disabled)
        }

    fun loadColorCorrection(): ColorCorrectionUiState = bridge.loadColorCorrection()
    fun setColorCorrectionEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change color correction", "setColorCorrectionEnabled($enabled)") {
            bridge.setColorCorrectionEnabled(enabled)
        }

    fun setColorCorrectionMode(mode: Int): SettingsActionResult =
        runOp("Couldn’t change color correction mode", "setColorCorrectionMode($mode)") {
            bridge.setColorCorrectionMode(mode)
        }

    fun setAccessibilityShortcut(targetComponent: String, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update accessibility shortcut", "setAccessibilityShortcut($targetComponent,$enabled)") {
            bridge.setAccessibilityShortcutForTarget(targetComponent, enabled)
        }

    fun loadColorInversion(): ColorInversionUiState = bridge.loadColorInversion()
    fun setColorInversionEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change color inversion", "setColorInversionEnabled($enabled)") {
            bridge.setColorInversionEnabled(enabled)
        }

    fun loadMagnification(): MagnificationUiState = bridge.loadMagnification()
    fun setMagnificationShortcut(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change magnification shortcut", "setMagnificationShortcut($enabled)") {
            bridge.setMagnificationShortcut(enabled)
        }

    fun setMagnificationMode(mode: Int): SettingsActionResult =
        runOp("Couldn’t change magnification type", "setMagnificationMode($mode)") {
            bridge.setMagnificationMode(mode)
        }

    fun setMagnificationBool(key: String, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change magnification setting", "setMagnificationBool($key,$enabled)") {
            bridge.setMagnificationBool(key, enabled)
        }

    fun loadTimingControls(): TimingControlsUiState = bridge.loadTimingControls()
    fun setLongPressTimeout(ms: Int): SettingsActionResult =
        runOp("Couldn’t change touch and hold delay", "setLongPressTimeout($ms)") {
            bridge.setLongPressTimeout(ms)
        }

    fun setActionTimeout(ms: Int): SettingsActionResult =
        runOp("Couldn’t change time to take action", "setActionTimeout($ms)") {
            bridge.setActionTimeout(ms)
        }

    fun setAutoclick(enabled: Boolean, delayMs: Int): SettingsActionResult =
        runOp("Couldn’t change autoclick", "setAutoclick($enabled,$delayMs)") {
            bridge.setAutoclick(enabled, delayMs)
        }

    fun loadCaptions(): CaptionsUiState = bridge.loadCaptions()
    fun setCaptionsEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change captions", "setCaptionsEnabled($enabled)") {
            bridge.setCaptionsEnabled(enabled)
        }

    fun setCaptionsFontScale(scale: Float): SettingsActionResult =
        runOp("Couldn’t change caption size", "setCaptionsFontScale($scale)") {
            bridge.setCaptionsFontScale(scale)
        }

    fun setCaptionsPreset(preset: Int): SettingsActionResult =
        runOp("Couldn’t change caption style", "setCaptionsPreset($preset)") {
            bridge.setCaptionsPreset(preset)
        }

    fun loadAudioAdjustment(): AudioAdjustmentUiState = bridge.loadAudioAdjustment()
    fun setMonoAudio(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change mono audio", "setMonoAudio($enabled)") {
            bridge.setMonoAudio(enabled)
        }

    fun setAudioBalance(balance: Float): SettingsActionResult =
        runOp("Couldn’t change audio balance", "setAudioBalance($balance)") {
            bridge.setAudioBalance(balance)
        }

    fun setAudioDescription(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change audio description", "setAudioDescription($enabled)") {
            bridge.setAudioDescription(enabled)
        }

    fun setFlashNotifications(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change flash notifications", "setFlashNotifications($enabled)") {
            bridge.setFlashNotifications(enabled)
        }

    fun loadAccessibilityShortcuts(): AccessibilityShortcutsUiState = bridge.loadAccessibilityShortcuts()
    fun setAccessibilityButtonMode(mode: Int): SettingsActionResult =
        runOp("Couldn’t change shortcut location", "setAccessibilityButtonMode($mode)") {
            bridge.setAccessibilityButtonMode(mode)
        }

    fun setFloatingMenuLarge(large: Boolean): SettingsActionResult =
        runOp("Couldn’t change floating button size", "setFloatingMenuLarge($large)") {
            bridge.setFloatingMenuLarge(large)
        }

    fun setFloatingMenuFade(fade: Boolean): SettingsActionResult =
        runOp("Couldn’t change fade setting", "setFloatingMenuFade($fade)") {
            bridge.setFloatingMenuFade(fade)
        }

    fun setFloatingMenuOpacity(percent: Int): SettingsActionResult =
        runOp("Couldn’t change opacity", "setFloatingMenuOpacity($percent)") {
            bridge.setFloatingMenuOpacity(percent)
        }

    fun setShortcutOnLockScreen(allow: Boolean): SettingsActionResult =
        runOp("Couldn’t change lock screen shortcut", "setShortcutOnLockScreen($allow)") {
            bridge.setShortcutOnLockScreen(allow)
        }

    fun loadAccessibilityServiceDetail(componentId: String): AccessibilityServiceDetailUiState =
        bridge.loadAccessibilityServiceDetail(componentId)

    fun setAccessibilityServiceEnabled(componentId: String, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change accessibility service", "setAccessibilityServiceEnabled($componentId,$enabled)") {
            bridge.setAccessibilityServiceEnabled(componentId, enabled)
        }

    fun launchAccessibilityServiceSettings(packageName: String, activityName: String): SettingsActionResult =
        runOp("Couldn’t open service settings", "launchAccessibilityServiceSettings($packageName/$activityName)") {
            bridge.launchAccessibilityServiceSettings(packageName, activityName)
        }

    // Security, Privacy & Backup
    fun loadMoreSecurityPrivacy(): MoreSecurityPrivacyUiState = bridge.loadMoreSecurityPrivacy()
    fun loadDeviceAdmins(): List<DeviceAdminItemUi> = bridge.loadDeviceAdmins()
    fun setDeviceAdminActive(componentName: String, active: Boolean): SettingsActionResult =
        runOp("Couldn’t update device admin", "setDeviceAdminActive($componentName,$active)") {
            bridge.setDeviceAdminActive(componentName, active)
        }

    fun loadAppPinning(): AppPinningUiState = bridge.loadAppPinning()
    fun setAppPinningEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change app pinning", "setAppPinningEnabled($enabled)") {
            bridge.setAppPinningEnabled(enabled)
        }

    fun setAppPinningLockOnExit(lockOnExit: Boolean): SettingsActionResult =
        runOp("Couldn’t change app pinning lock", "setAppPinningLockOnExit($lockOnExit)") {
            bridge.setAppPinningLockOnExit(lockOnExit)
        }

    fun loadTrustAgents(): List<TrustAgentItemUi> = bridge.loadTrustAgents()
    fun setTrustAgentEnabled(componentName: String, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change trust agent", "setTrustAgentEnabled($componentName,$enabled)") {
            bridge.setTrustAgentEnabled(componentName, enabled)
        }

    fun loadTrustedCredentials(): TrustedCredentialsUiState = bridge.loadTrustedCredentials()

    fun setSystemCredentialEnabled(
        alias: String,
        userId: Int,
        encodedCert: ByteArray?,
        enabled: Boolean,
    ): SettingsActionResult =
        runOp(
            if (enabled) "Couldn’t enable certificate" else "Couldn’t disable certificate",
            "setSystemCredentialEnabled($alias,$enabled)",
        ) {
            bridge.setSystemCredentialEnabled(alias, userId, encodedCert, enabled)
        }

    fun removeUserCredential(alias: String, userId: Int): SettingsActionResult =
        runOp("Couldn’t remove certificate", "removeUserCredential($alias)") {
            bridge.removeUserCredential(alias, userId)
        }

    fun approveUserCredential(alias: String, userId: Int): SettingsActionResult =
        runOp("Couldn’t trust certificate", "approveUserCredential($alias)") {
            bridge.approveUserCredential(alias, userId)
        }

    fun launchInstallCertificates(): SettingsActionResult =
        runOp("Couldn’t open certificate installer", "launchInstallCertificates()") {
            bridge.launchInstallCertificates()
        }

    fun clearAllCredentials(): SettingsActionResult =
        runOp("Couldn’t clear credentials", "clearAllCredentials()") {
            bridge.clearAllCredentials()
        }

    fun loadPrivacyDashboard(): PrivacyDashboardUiState = bridge.loadPrivacyDashboard()

    fun setCameraAccessEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change camera access", "setCameraAccessEnabled($enabled)") {
            bridge.setCameraAccessEnabled(enabled)
        }

    fun setMicrophoneAccessEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change microphone access", "setMicrophoneAccessEnabled($enabled)") {
            bridge.setMicrophoneAccessEnabled(enabled)
        }

    fun launchPermissionManager(): SettingsActionResult =
        runOp("Couldn’t open Permission manager", "launchPermissionManager()") {
            bridge.launchPermissionManager()
        }

    fun launchPrivacyPermissionUsage(): SettingsActionResult =
        runOp("Couldn’t open Privacy dashboard", "launchPrivacyPermissionUsage()") {
            bridge.launchPrivacyPermissionUsage()
        }

    fun loadBackupState(): BackupUiState = bridge.loadBackupState()
    fun setBackupEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change backup", "setBackupEnabled($enabled)") {
            bridge.setBackupEnabled(enabled)
        }

    fun setAutoRestoreEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change automatic restore", "setAutoRestoreEnabled($enabled)") {
            bridge.setAutoRestoreEnabled(enabled)
        }

    fun launchBackupConfiguration(): SettingsActionResult =
        runOp("Couldn’t open backup settings", "launchBackupConfiguration()") {
            bridge.launchBackupConfiguration()
        }

    fun launchBackupDataManagement(): SettingsActionResult =
        runOp("Couldn’t open backup data", "launchBackupDataManagement()") {
            bridge.launchBackupDataManagement()
        }

    // Location
    fun loadLocationRecentAccess(showSystem: Boolean): LocationRecentAccessUiState =
        bridge.loadLocationRecentAccess(showSystem)

    fun setLocationShowSystem(show: Boolean): SettingsActionResult =
        runOp("Couldn’t update location filter", "setLocationShowSystem($show)") {
            bridge.setLocationShowSystem(show)
        }

    fun loadLocationServices(): LocationServicesUiState = bridge.loadLocationServices()
    fun setWifiScanning(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Wi-Fi scanning", "setWifiScanning($enabled)") {
            bridge.setWifiScanning(enabled)
        }

    fun setBluetoothScanning(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Bluetooth scanning", "setBluetoothScanning($enabled)") {
            bridge.setBluetoothScanning(enabled)
        }

    fun launchAppLocationPermissions(): SettingsActionResult =
        runOp("Couldn’t open app location permissions", "launchAppLocationPermissions()") {
            bridge.launchAppLocationPermissions()
        }

    // Multiple Users
    fun loadMultipleUsers(): MultipleUsersUiState = bridge.loadMultipleUsers()
    fun setMultiUserEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change multiple users", "setMultiUserEnabled($enabled)") {
            bridge.setMultiUserEnabled(enabled)
        }

    fun setAddUsersWhenLocked(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change lock-screen user setting", "setAddUsersWhenLocked($enabled)") {
            bridge.setAddUsersWhenLocked(enabled)
        }

    fun setRemoveGuestOnExit(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change guest activity setting", "setRemoveGuestOnExit($enabled)") {
            bridge.setRemoveGuestOnExit(enabled)
        }

    fun createSecondaryUser(name: String): SettingsActionResult =
        runOp("Couldn’t add user", "createSecondaryUser($name)") {
            bridge.createSecondaryUser(name)
        }

    fun createGuestUser(): SettingsActionResult =
        runOp("Couldn’t add guest", "createGuestUser()") {
            bridge.createGuestUser()
        }

    fun switchUser(userId: Int): SettingsActionResult =
        runOp("Couldn’t switch user", "switchUser($userId)") {
            bridge.switchUser(userId)
        }

    fun removeUser(userId: Int): SettingsActionResult =
        runOp("Couldn’t remove user", "removeUser($userId)") {
            bridge.removeUser(userId)
        }

    fun renameUser(userId: Int, newName: String): SettingsActionResult {
        val err = SystemSettingsLogic.validateUserName(newName)
        if (err != null) return SettingsActionResult.failed("Couldn’t rename user", detail = err)
        return runOp("Couldn’t rename user", "renameUser($userId)") {
            bridge.renameUser(userId, newName)
        }
    }

    fun loadUserPhoto(userId: Int): Bitmap? = bridge.loadUserPhoto(userId)

    fun setUserPhotoFromUri(userId: Int, photoUri: Uri): SettingsActionResult =
        runOp("Couldn’t update user photo", "setUserPhotoFromUri($userId)") {
            bridge.setUserPhotoFromUri(userId, photoUri)
        }

    fun resetUserPhoto(userId: Int): SettingsActionResult =
        runOp("Couldn’t remove user photo", "resetUserPhoto($userId)") {
            bridge.resetUserPhoto(userId)
        }

    fun setUserAdmin(userId: Int, isAdmin: Boolean): SettingsActionResult =
        runOp("Couldn’t update admin status", "setUserAdmin($userId,$isAdmin)") {
            bridge.setUserAdmin(userId, isAdmin)
        }

    fun setUserCallsAndSmsEnabled(userId: Int, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update phone calls & SMS", "setUserCallsAndSmsEnabled($userId,$enabled)") {
            bridge.setUserCallsAndSmsEnabled(userId, enabled)
        }

    // Accounts & Credential Providers
    fun loadCredentialProviders(): CredentialProvidersUiState = bridge.loadCredentialProviders()
    fun setPrimaryCredentialAndAutofill(componentName: String?): SettingsActionResult =
        runOp("Couldn’t update password & autofill service", "setPrimaryCredentialAndAutofill($componentName)") {
            bridge.setPrimaryCredentialAndAutofill(componentName)
        }

    fun setCredentialProviderEnabled(componentName: String, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update credential provider", "setCredentialProviderEnabled($componentName,$enabled)") {
            bridge.setCredentialProviderEnabled(componentName, enabled)
        }

    fun loadAuthenticatorTypes(): List<AuthenticatorTypeUi> = bridge.loadAuthenticatorTypes()
    fun launchAddAccount(accountType: String): SettingsActionResult =
        runOp("Couldn’t add account", "launchAddAccount($accountType)") {
            bridge.launchAddAccount(accountType)
        }

    fun loadAccountDetail(accountName: String, accountType: String): AccountDetailUiState =
        bridge.loadAccountDetail(accountName, accountType)

    fun setAccountSyncEnabled(
        accountName: String,
        accountType: String,
        authority: String,
        enabled: Boolean,
    ): SettingsActionResult = runOp("Couldn’t update account sync", "setAccountSyncEnabled($authority,$enabled)") {
        bridge.setAccountSyncEnabled(accountName, accountType, authority, enabled)
    }

    fun requestAccountSyncNow(accountName: String, accountType: String, authority: String): SettingsActionResult =
        runOp("Couldn’t start sync", "requestAccountSyncNow($authority)") {
            bridge.requestAccountSyncNow(accountName, accountType, authority)
        }

    fun removeAccount(accountName: String, accountType: String): SettingsActionResult =
        runOp("Couldn’t remove account", "removeAccount($accountType)") {
            bridge.removeAccount(accountName, accountType)
        }

    // Languages, Regional, Voice Input, TTS
    fun loadSystemLanguages(): List<SystemLanguageItemUi> = bridge.loadSystemLanguages()
    fun updateSystemLanguageTags(tags: List<String>): SettingsActionResult =
        runOp("Couldn’t update languages", "updateSystemLanguageTags(${tags.size})") {
            bridge.updateSystemLanguageTags(tags)
        }

    fun loadAddLanguageOptions(existingTags: Set<String>): List<AddLanguageOptionUi> =
        bridge.loadAddLanguageOptions(existingTags)

    fun loadAppLanguagesList(): List<AppLanguageRowUi> = bridge.loadAppLanguagesList()
    fun loadRegionalPreferences(): RegionalPreferencesUiState = bridge.loadRegionalPreferences()
    fun saveRegionalPreferences(
        tempCode: String,
        firstDayCode: String,
        measurementCode: String,
    ): SettingsActionResult = runOp(
        "Couldn’t update regional preferences",
        "saveRegionalPreferences($tempCode,$firstDayCode,$measurementCode)",
    ) {
        bridge.saveRegionalPreferences(tempCode, firstDayCode, measurementCode)
    }

    fun loadVoiceInputServices(): List<VoiceInputItemUi> = bridge.loadVoiceInputServices()
    fun setVoiceInputService(componentName: String): SettingsActionResult =
        runOp("Couldn’t change voice input", "setVoiceInputService($componentName)") {
            bridge.setVoiceInputService(componentName)
        }

    fun loadTtsState(): TtsUiState = bridge.loadTtsState()
    fun setTtsEngine(packageName: String): SettingsActionResult =
        runOp("Couldn’t change speech engine", "setTtsEngine($packageName)") {
            bridge.setTtsEngine(packageName)
        }

    fun setTtsLocale(enginePackage: String, languageTag: String): SettingsActionResult =
        runOp("Couldn’t change speech language", "setTtsLocale($languageTag)") {
            bridge.setTtsLocale(enginePackage, languageTag)
        }

    fun setTtsSpeechRate(rate: Int): SettingsActionResult =
        runOp("Couldn’t change speech rate", "setTtsSpeechRate($rate)") {
            bridge.setTtsSpeechRate(rate)
        }

    fun setTtsPitch(pitch: Int): SettingsActionResult =
        runOp("Couldn’t change speech pitch", "setTtsPitch($pitch)") {
            bridge.setTtsPitch(pitch)
        }

    fun playTtsSample(enginePackage: String, rate: Int, pitch: Int, languageTag: String): SettingsActionResult =
        runOp("Couldn’t play speech sample", "playTtsSample($enginePackage)") {
            bridge.playTtsSample(enginePackage, rate, pitch, languageTag)
        }

    fun launchTtsEngineSettings(enginePackage: String): SettingsActionResult =
        runOp("Couldn’t open engine settings", "launchTtsEngineSettings($enginePackage)") {
            bridge.launchTtsEngineSettings(enginePackage)
        }

    // Virtual Keyboards
    fun loadManageKeyboards(): ManageKeyboardsUiState = bridge.loadManageKeyboards()
    fun setVirtualKeyboardEnabled(imeId: String, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update keyboard", "setVirtualKeyboardEnabled($imeId,$enabled)") {
            bridge.setVirtualKeyboardEnabled(imeId, enabled)
        }

    fun launchKeyboardSettings(packageName: String, activityName: String): SettingsActionResult =
        runOp("Couldn’t open keyboard settings", "launchKeyboardSettings($packageName)") {
            bridge.launchKeyboardSettings(packageName, activityName)
        }

    // Date & Time
    fun loadDateTimeManual(): DateTimeManualUiState = bridge.loadDateTimeManual()
    fun setAutoTimeConfig(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change automatic time", "setAutoTimeConfig($enabled)") {
            bridge.setAutoTimeConfig(enabled)
        }

    fun setAutoTimeZoneConfig(enabled: Boolean, geoEnabled: Boolean? = null): SettingsActionResult =
        runOp("Couldn’t change automatic time zone", "setAutoTimeZoneConfig($enabled,$geoEnabled)") {
            bridge.setAutoTimeZoneConfig(enabled, geoEnabled)
        }

    fun setManualDateTime(epochMillis: Long): SettingsActionResult =
        runOp("Couldn’t set date and time", "setManualDateTime($epochMillis)") {
            bridge.setManualDateTime(epochMillis)
        }

    fun loadTimeZones(): List<TimeZoneOptionUi> = bridge.loadTimeZones()
    fun setManualTimeZone(timeZoneId: String): SettingsActionResult =
        runOp("Couldn’t change time zone", "setManualTimeZone($timeZoneId)") {
            bridge.setManualTimeZone(timeZoneId)
        }

    companion object {
        private const val TAG = "SystemBackendRepository"
    }
}
