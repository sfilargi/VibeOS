/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.accessibilityservice.AccessibilityServiceInfo
import android.accounts.AccountManager
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.UiModeManager
import android.app.WallpaperManager
import android.app.admin.DevicePolicyManager
import android.app.backup.IBackupManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.om.IOverlayManager
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.biometrics.BiometricManager
import android.hardware.display.ColorDisplayManager
import android.hardware.display.DisplayManager
import android.hardware.fingerprint.FingerprintManager
import android.icu.text.NumberingSystem
import android.location.LocationManager
import android.media.AudioManager
import android.media.MediaRouter
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkPolicyManager
import android.net.TetheringInterface
import android.net.TetheringManager
import android.net.Uri
import android.net.VpnManager
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.LocaleList
import android.os.PowerManager
import android.os.ServiceManager
import android.os.StatFs
import android.os.Vibrator
import android.os.SystemClock
import android.os.SystemProperties
import android.os.UserHandle
import android.os.UserManager
import android.print.PrintJobInfo
import android.print.PrintManager
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.speech.RecognitionService
import android.speech.tts.TextToSpeech
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.telephony.euicc.EuiccManager
import android.text.format.DateFormat
import android.util.Log
import android.view.Display
import android.view.WindowManagerGlobal
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.CaptioningManager
import android.view.inputmethod.InputMethodManager
import androidx.core.text.util.LocalePreferences
import com.android.internal.net.LegacyVpnInfo
import com.android.internal.net.VpnConfig
import com.android.internal.telephony.CellBroadcastUtils
import java.net.Inet4Address
import java.net.NetworkInterface
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Explicit intent builders for reaching AOSP `com.android.settings` and device companion
 * screens from VibeSettings. Every AOSP Settings intent explicitly pins `com.android.settings`
 * so it can never loop back to `org.vibeos.settings`.
 */
object SettingsIntents {
    fun moreSettingsIntent(): Intent = Intent(AospSettingsTargets.ACTION_AOSP_SETTINGS)
        .setComponent(
            ComponentName(
                AospSettingsTargets.PKG_AOSP_SETTINGS,
                AospSettingsTargets.ACT_HOMEPAGE,
            ),
        )
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun moreSettingsFallbackIntent(): Intent = Intent(AospSettingsTargets.ACTION_AOSP_SETTINGS)
        .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun deviceHardwareEntryIntent(entry: DeviceSettingsEntry): Intent =
        Intent(DeviceHardwareSettingsContract.ACTION_DEVICE_HARDWARE_SETTINGS)
            .setComponent(ComponentName(entry.packageName, entry.className))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun credentialProviderSettingsIntent(): Intent = Intent()
        .setComponent(
            ComponentName(
                AospSettingsTargets.PKG_AOSP_SETTINGS,
                AospSettingsTargets.ACT_ACCOUNT_DASHBOARD,
            ),
        )
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun credentialProviderSettingsFallbackIntent(): Intent =
        Intent(AospSettingsTargets.ACTION_SYNC_SETTINGS)
            .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun wifiSettingsIntent(): Intent =
        Intent(Settings.ACTION_WIFI_SETTINGS)
            .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** Lightweight slices for `SetMainScreen`, `SetSystemScreen`, and `SettingsSearchScreen`. */
data class MainNetworkSummary(
    val flightModeOn: Boolean,
    val wifiEnabled: Boolean,
    val connectedSsid: String?,
    val mobileDataEnabled: Boolean,
)

data class MainSoundSummary(
    val ringingPercent: Int,
    val vibrateOn: Boolean,
)

data class MainStorageSummary(
    val usedGb: Int,
    val totalGb: Int,
    val freeGb: Int,
    val usedPercent: Int,
)

data class MainPasswordsAccountSummary(
    val account: AccountBannerState,
    val passwordManagerSummary: String,
)

data class SystemOverviewSlice(
    val system: SystemState,
    val systemLanguages: List<LanguageEntry>,
    val keyboard: KeyboardUiState,
    val timeZoneSubtitle: String,
    val canErasePhone: Boolean,
)

data class SearchVisibilitySlice(
    val showHardware: Boolean,
    val developerOptionsEnabled: Boolean,
)

/**
 * Live Android platform controller backing [VibeSettings].
 *
 * Reads and writes real AOSP 17 system settings, hardware managers, VibeKeyboard
 * Settings.Secure sync keys, Do Not Disturb Modes policy/schedules, and dynamically discovered
 * device-provided hardware activities ([DeviceHardwareSettingsContract]). Every write or launch
 * returns [SettingsActionResult] with its real cause on failure — no silent swallowing, no
 * retries, no fallbacks.
 *
 * Per-page state readers follow AOSP SettingsLib Spa / AOSP Settings TopLevel* controllers:
 * callers read only the domain slice needed by the active screen, on `Dispatchers.IO`.
 */
open class SettingsRepository(
    private val context: Context,
    dndBridge: DndPlatformBridge = AndroidDndPlatformBridge(context),
    appsBridge: AppsPlatformBridge = AndroidAppsPlatformBridge(context),
    securityBridge: SecurityPlatformBridge = PlatformSecurityBridge(context),
    networkBridge: NetworkPlatformBridge = AndroidNetworkPlatformBridge(context),
    systemBridge: SystemPlatformBridge = AndroidSystemPlatformBridge(context),
    developerBridge: DeveloperBackendBridge = AndroidDeveloperBackendBridge(context),
) {

    private val cr = context.contentResolver
    private val pm = context.packageManager
    val notificationsBackend = NotificationBackendRepository(context)
    val dndBackend = DndBackendRepository(context, dndBridge)
    val appsBackend = AppsBackendRepository(context, appsBridge, notificationsBackend)
    val securityBackend = SecurityBackendRepository(securityBridge)
    val networkBackend = NetworkBackendRepository(networkBridge)
    val systemBackend = SystemBackendRepository(systemBridge)
    val developerBackend = DeveloperBackendRepository(developerBridge)

    private val displayManager: DisplayManager? =
        context.getSystemService(DisplayManager::class.java)
    private val colorDisplayManager: ColorDisplayManager? =
        context.getSystemService(ColorDisplayManager::class.java)
    private val vibrator: Vibrator? =
        context.getSystemService(Vibrator::class.java)
    private val audioManager: AudioManager? =
        context.getSystemService(AudioManager::class.java)
    private val connectivityManager: ConnectivityManager? =
        context.getSystemService(ConnectivityManager::class.java)
    private val vpnManager: VpnManager? =
        context.getSystemService(VpnManager::class.java)
    private val wifiManager: WifiManager? =
        context.getSystemService(WifiManager::class.java)
    private val telephonyManager: TelephonyManager? =
        context.getSystemService(TelephonyManager::class.java)
    private val subscriptionManager: SubscriptionManager? =
        context.getSystemService(SubscriptionManager::class.java)
    private val bluetoothAdapter: BluetoothAdapter? =
        context.getSystemService(BluetoothManager::class.java)?.adapter
    private val keyguardManager: KeyguardManager? =
        context.getSystemService(KeyguardManager::class.java)
    private val fingerprintManager: FingerprintManager? =
        context.getSystemService(FingerprintManager::class.java)
    private val inputMethodManager: InputMethodManager? =
        context.getSystemService(InputMethodManager::class.java)
    private val userManager: UserManager? =
        context.getSystemService(UserManager::class.java)
    private val locationManager: LocationManager? =
        context.getSystemService(LocationManager::class.java)
    private val powerManager: PowerManager? =
        context.getSystemService(PowerManager::class.java)
    private val accountManager: AccountManager? =
        context.getSystemService(AccountManager::class.java)
    private val uiModeManager: UiModeManager? =
        context.getSystemService(UiModeManager::class.java)
    private val printManager: PrintManager? =
        context.getSystemService(PrintManager::class.java)
    private val mediaRouter: MediaRouter? =
        context.getSystemService(MediaRouter::class.java)
    private val usageStatsManager: UsageStatsManager? =
        context.getSystemService(UsageStatsManager::class.java)
    private val accessibilityManager: AccessibilityManager? =
        context.getSystemService(AccessibilityManager::class.java)
    private val captioningManager: CaptioningManager? =
        context.getSystemService(CaptioningManager::class.java)
    private val activityManager: ActivityManager? =
        context.getSystemService(ActivityManager::class.java)

    private val discoveredBluetooth = LinkedHashMap<String, BluetoothDeviceEntry>()

    @Volatile
    private var tetheredTypes: Set<Int> = emptySet()
    private var tetheringCallback: TetheringManager.TetheringEventCallback? = null

    /**
     * Registers a non-blocking `TetheringEventCallback` matching AOSP `TetheredRepository.kt:62-69`,
     * avoiding `TetheringManager.getTetheredIfaces()` which blocks on `waitForStarted()`.
     */
    fun registerTetheringObserver(onChanged: () -> Unit) {
        if (tetheringCallback != null) return
        val tm = try {
            context.getSystemService(TetheringManager::class.java)
        } catch (e: Throwable) {
            Log.w(TAG, "TetheringManager unavailable", e)
            null
        } ?: return
        val cb = object : TetheringManager.TetheringEventCallback {
            override fun onTetheredInterfacesChanged(interfaces: Set<TetheringInterface>) {
                val next = interfaces.map { it.type }.toSet()
                if (next != tetheredTypes) {
                    tetheredTypes = next
                    onChanged()
                }
            }
        }
        try {
            tm.registerTetheringEventCallback(context.mainExecutor, cb)
            tetheringCallback = cb
        } catch (e: Throwable) {
            Log.w(TAG, "TetheringManager.registerTetheringEventCallback failed", e)
        }
    }

    fun unregisterTetheringObserver() {
        val cb = tetheringCallback ?: return
        tetheringCallback = null
        try {
            context.getSystemService(TetheringManager::class.java)?.unregisterTetheringEventCallback(cb)
        } catch (e: Throwable) {
            Log.w(TAG, "TetheringManager.unregisterTetheringEventCallback failed", e)
        }
    }

    private fun currentUserId(): Int = try {
        ActivityManager.getCurrentUser()
    } catch (_: Throwable) {
        UserHandle.myUserId()
    }

    private fun isLinearBrightness(): Boolean =
        SystemProperties.getBoolean(SettingsLogic.PROP_BRIGHTNESS_LINEAR, false)

    fun recordDiscoveredBluetoothDevice(device: BluetoothDevice) {
        val address = device.address ?: return
        @SuppressLint("MissingPermission")
        val name = try {
            device.name?.takeIf { it.isNotBlank() }
        } catch (_: SecurityException) {
            null
        } ?: return
        @SuppressLint("MissingPermission")
        val bonded = try {
            device.bondState == BluetoothDevice.BOND_BONDED
        } catch (_: SecurityException) {
            false
        }
        if (!bonded) {
            discoveredBluetooth[address] = BluetoothDeviceEntry(
                address = address,
                name = name,
                paired = false,
                connected = false,
                subtitle = "Tap to pair",
                kind = classifyBluetoothDevice(device),
            )
        }
    }

    fun clearDiscoveredBluetooth() {
        discoveredBluetooth.clear()
    }

    // --- Lightweight Main-Page Summary Readers (AOSP TopLevel*PreferenceController pattern) ---

    open fun readFlightModeOn(): Boolean =
        Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON, 0) != 0

    open fun readSilenceOn(): Boolean = dndBackend.isDndOn()

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    open fun readMainNetworkSummary(): MainNetworkSummary {
        val flightModeOn = readFlightModeOn()
        val wm = wifiManager
        val wifiEnabled = try {
            wm?.isWifiEnabled ?: false
        } catch (_: Throwable) {
            false
        }
        val connectedSsid = if (wifiEnabled) {
            try {
                wm?.connectionInfo?.ssid
                    ?.removeSurrounding("\"")
                    ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
        val mobileDataEnabled = try {
            telephonyManager?.isDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER)
                ?: false
        } catch (_: Throwable) {
            false
        }
        return MainNetworkSummary(
            flightModeOn = flightModeOn,
            wifiEnabled = wifiEnabled,
            connectedSsid = connectedSsid,
            mobileDataEnabled = mobileDataEnabled,
        )
    }

    /**
     * Lightweight Bluetooth summary for the main page: only enabled state and bonded/connected
     * counts, skipping Cast, Printing, Quick Share, NFC, USB, and per-device battery/class queries.
     */
    @SuppressLint("MissingPermission")
    open fun readMainBluetoothSummary(): BluetoothState {
        val adapter = bluetoothAdapter ?: return BluetoothState(enabled = false)
        val enabled = try {
            adapter.isEnabled
        } catch (_: Throwable) {
            false
        }
        if (!enabled) return BluetoothState(enabled = false)
        val paired = try {
            adapter.bondedDevices.orEmpty().map { dev ->
                val connected = try {
                    dev.isConnected
                } catch (_: Throwable) {
                    false
                }
                BluetoothDeviceEntry(
                    address = dev.address ?: "",
                    name = dev.address ?: "",
                    paired = true,
                    connected = connected,
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
        return BluetoothState(enabled = true, pairedDevices = paired)
    }

    /**
     * Fast launchable-app count for the main page: counts distinct launchable packages without
     * calling `ResolveInfo.loadLabel(pm)` (which opens APK resources for every installed app).
     */
    open fun readMainAppsCount(): Int {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(launcherIntent, 0)
        } catch (_: Throwable) {
            emptyList()
        }
        return resolved.mapNotNull { it.activityInfo?.packageName }.distinct().size
    }

    /**
     * Main-page battery summary from the sticky `ACTION_BATTERY_CHANGED` intent only,
     * matching AOSP `TopLevelBatteryPreferenceController` / `BatteryBroadcastReceiver`
     * without querying `BatteryStatsManager`.
     */
    open fun readBatteryStickySnapshot(): BatteryBroadcastSnapshot? {
        val sticky = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
            null
        } ?: return null
        return BatteryBroadcastSnapshot.fromIntent(sticky)
    }

    open fun readMainBatterySummary(): String {
        val sticky = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
            null
        } ?: return "Unknown"
        return readBatterySummaryFromIntent(sticky)
    }

    open fun readBatterySummaryFromIntent(intent: Intent): String {
        val snap = BatteryBroadcastSnapshot.fromIntent(intent)
        return SettingsLogic.formatBattery(snap.percent, snap.charging)
    }

    /**
     * Fast volume-only storage summary for the main page, matching AOSP
     * `TopLevelStoragePreferenceController.java:70-80` (`PrivateStorageInfo`) without
     * per-package `StorageStatsManager` or `MediaStore` scans.
     */
    open fun readMainStorageSummary(): MainStorageSummary {
        val summary = systemBackend.loadStorageSummary()
        return MainStorageSummary(
            usedGb = summary.usedGb,
            totalGb = summary.totalGb,
            freeGb = summary.freeGb,
            usedPercent = summary.usedPercent,
        )
    }

    open fun readMainSoundSummary(): MainSoundSummary {
        val userId = currentUserId()
        val ringPct = readStreamPercent(AudioManager.STREAM_RING)
        val vibrateOn = Settings.System.getIntForUser(
            cr,
            Settings.System.VIBRATE_WHEN_RINGING,
            1,
            userId,
        ) != 0
        return MainSoundSummary(ringingPercent = ringPct, vibrateOn = vibrateOn)
    }

    open fun readMainDisplayScreenOffChoice(): Int {
        val screenOffMs = Settings.System.getIntForUser(
            cr,
            Settings.System.SCREEN_OFF_TIMEOUT,
            60_000,
            currentUserId(),
        )
        return SettingsLogic.screenOffChoiceForTimeoutMs(screenOffMs)
    }

    open fun readMainSecurityUnlockSummary(): String {
        val userId = currentUserId()
        val deviceSecure = readDeviceSecure(userId)
        val lockKind = securityBackend.currentLockKind(userId)
        val (hasFp, fpCount) = readFingerprintInfo(userId)
        return SecuritySettingsLogic.formatDeviceUnlockSummary(
            lockKind = if (deviceSecure && !lockKind.isSecure) {
                SecuritySettingsLogic.ScreenLockKind.PIN
            } else {
                lockKind
            },
            hasFingerprintHardware = hasFp,
            enrolledFingerprints = fpCount,
        )
    }

    open fun readMainLocationSummary(): String {
        val enabled = try {
            locationManager?.isLocationEnabled == true
        } catch (_: Throwable) {
            false
        }
        if (!enabled) return "Off"
        val showSys = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.LOCATION_SHOW_SYSTEM_OPS,
            0,
            currentUserId(),
        ) == 1
        val recent = systemBackend.loadLocationRecentAccess(showSystem = showSys).entries
        return if (recent.isNotEmpty()) "On · ${recent.first().label}" else "On"
    }

    @SuppressLint("MissingPermission")
    open fun readMainPasswordsAndAccountSummary(): MainPasswordsAccountSummary {
        val userId = currentUserId()
        val credSummary = readCredentialProviderSummary(userId)
        val userName = readCurrentUserName()
        val accounts = try {
            accountManager?.accounts.orEmpty().map { acc -> acc.type to acc.name }
        } catch (_: Throwable) {
            emptyList()
        }
        val first = accounts.firstOrNull()
        val account = if (first != null) {
            val initial = first.second.firstOrNull()?.uppercaseChar()?.toString() ?: "A"
            AccountBannerState(initial = initial, title = first.second, subtitle = first.first)
        } else {
            val displayTitle = userName ?: "This device"
            AccountBannerState(
                initial = displayTitle.firstOrNull()?.uppercaseChar()?.toString() ?: "V",
                title = displayTitle,
                subtitle = "No account configured",
            )
        }
        return MainPasswordsAccountSummary(
            account = account,
            passwordManagerSummary = credSummary,
        )
    }

    open fun readMainAboutDeviceName(): String =
        Settings.Global.getString(cr, Settings.Global.DEVICE_NAME)
            ?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: "VibeOS"

    open fun readMainHardwareEntries(): List<DeviceSettingsEntry> = queryDeviceSettingsEntries()

    // --- Per-Screen Domain Readers (called only when their screen opens, on Dispatchers.IO) ---

    private fun readDeviceSecure(userId: Int): Boolean = try {
        securityBackend.isDeviceSecure(userId) || (keyguardManager?.isDeviceSecure(userId) == true)
    } catch (_: Throwable) {
        false
    }

    private fun readPowerSaveMode(): Boolean = try {
        powerManager?.isPowerSaveMode == true
    } catch (_: Throwable) {
        false
    }

    private fun readTapToCheckOn(userId: Int): Boolean = Settings.Secure.getIntForUser(
        cr,
        Settings.Secure.DOZE_TAP_SCREEN_GESTURE,
        if (context.resources.getBoolean(
                com.android.internal.R.bool.config_dozeTapGestureEnabled,
            )
        ) 1 else 0,
        userId,
    ) != 0

    private fun readLiftToCheckOn(userId: Int): Boolean = Settings.Secure.getIntForUser(
        cr,
        "doze_pulse_on_pick_up",
        1,
        userId,
    ) != 0

    open fun readDisplayState(): DisplayState {
        val userId = currentUserId()
        val deviceHardwareEntries = queryDeviceSettingsEntries()
        val sensitive = Settings.Secure.getIntForUser(
            cr,
            "lock_screen_allow_private_notifications",
            1,
            userId,
        ) != 0
        return readDisplayStateInternal(
            userId = userId,
            powerSaveMode = readPowerSaveMode(),
            sensitiveOnLockScreen = sensitive,
            deviceHardwareEntries = deviceHardwareEntries,
        )
    }

    private fun readDisplayStateInternal(
        userId: Int,
        powerSaveMode: Boolean,
        sensitiveOnLockScreen: Boolean,
        deviceHardwareEntries: List<DeviceSettingsEntry>,
    ): DisplayState {
        val linear = isLinearBrightness()
        val brightnessFloat = try {
            displayManager?.getBrightness(Display.DEFAULT_DISPLAY)
                ?: Float.NaN.also { Log.e(TAG, "DisplayManager unavailable while reading brightness") }
        } catch (e: Throwable) {
            Log.e(TAG, "DisplayManager.getBrightness failed", e)
            Float.NaN
        }
        val brightnessPercent = if (!brightnessFloat.isNaN()) {
            SettingsLogic.brightnessFloatToPercent(brightnessFloat, linear = linear)
        } else {
            0
        }
        val autoBrightness = Settings.System.getIntForUser(
            cr,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            userId,
        ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        val showDisplayWhiteBalance = runCatching {
            ColorDisplayManager.isDisplayWhiteBalanceAvailable(context)
        }.getOrDefault(false)
        val adaptiveToneOn = if (showDisplayWhiteBalance) {
            runCatching { colorDisplayManager?.isDisplayWhiteBalanceEnabled }
                .getOrNull()
                ?: (Settings.Secure.getIntForUser(
                    cr,
                    AospDisplayColorContract.SECURE_DISPLAY_WHITE_BALANCE_ENABLED,
                    1,
                    userId,
                ) == 1)
        } else {
            false
        }
        val nightLightOn = runCatching {
            colorDisplayManager?.isNightDisplayActivated
        }.getOrNull() ?: (Settings.Secure.getIntForUser(
            cr,
            AospDisplayColorContract.SECURE_NIGHT_DISPLAY_ACTIVATED,
            0,
            userId,
        ) == 1)
        val availableColorModes = runCatching {
            context.resources.getIntArray(com.android.internal.R.array.config_availableColorModes).toList()
        }.getOrDefault(emptyList())
        val activeColorMode = runCatching {
            colorDisplayManager?.colorMode
        }.getOrNull() ?: availableColorModes.firstOrNull() ?: AospDisplayColorContract.COLOR_MODE_NATURAL
        val doubleTapToWakeSupported = runCatching {
            context.resources.getBoolean(com.android.internal.R.bool.config_supportDoubleTapWake)
        }.getOrDefault(false)
        val doubleTapToWakeOn = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.DOUBLE_TAP_TO_WAKE,
            if (doubleTapToWakeSupported) 1 else 0,
            userId,
        ) != 0
        val screenOffMs = Settings.System.getIntForUser(
            cr,
            Settings.System.SCREEN_OFF_TIMEOUT,
            60_000,
            userId,
        )
        val fontScale = Settings.System.getFloatForUser(
            cr,
            Settings.System.FONT_SCALE,
            1.0f,
            userId,
        )
        val displaySizePercent = readDisplaySizePercent()
        // AOSP DarkModeStorage.kt:46-47
        val darkThemeOn =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val darkThemeSubtitle = SettingsLogic.formatDarkThemeSubtitle(darkThemeOn, powerSaveMode)
        val autoRotateOn = Settings.System.getIntForUser(
            cr,
            Settings.System.ACCELEROMETER_ROTATION,
            0,
            userId,
        ) != 0
        val peakRefresh = Settings.System.getFloatForUser(
            cr,
            "peak_refresh_rate",
            120f,
            userId,
        )
        val smoothDisplayOn = peakRefresh > 65f
        val tapToCheckOn = readTapToCheckOn(userId)
        val liftToCheckOn = readLiftToCheckOn(userId)
        val boldTextOn = Settings.Secure.getIntForUser(
            cr,
            "font_weight_adjustment",
            0,
            userId,
        ) > 0
        val highContrastOn = Settings.Secure.getIntForUser(
            cr,
            "high_text_contrast_enabled",
            0,
            userId,
        ) != 0

        return DisplayState(
            brightnessPercent = brightnessPercent,
            autoBrightness = autoBrightness,
            adaptiveToneOn = adaptiveToneOn,
            showDisplayWhiteBalance = showDisplayWhiteBalance,
            availableColorModes = availableColorModes,
            activeColorMode = activeColorMode,
            colorModeLabel = AospDisplayColorContract.colorModeLabel(activeColorMode),
            doubleTapToWakeSupported = doubleTapToWakeSupported,
            doubleTapToWakeOn = doubleTapToWakeOn,
            displayDeviceEntries = DeviceHardwareSettingsContract.entriesForCategory(
                deviceHardwareEntries,
                DeviceHardwareSettingsContract.CATEGORY_DISPLAY,
            ),
            screenOffChoice = SettingsLogic.screenOffChoiceForTimeoutMs(screenOffMs),
            textSizeChoice = SettingsLogic.textSizeChoiceForFontScale(fontScale),
            fontSizePercent = SettingsLogic.fontScaleToPercent(fontScale),
            displaySizePercent = displaySizePercent,
            darkThemeOn = darkThemeOn,
            darkThemeSubtitle = darkThemeSubtitle,
            darkThemeEnabled = !powerSaveMode,
            nightLightOn = nightLightOn,
            lockScreenSummary = if (sensitiveOnLockScreen) {
                "Show all content"
            } else {
                "Hide sensitive content"
            },
            tapToCheckOn = tapToCheckOn,
            liftToCheckOn = liftToCheckOn,
            autoRotateOn = autoRotateOn,
            smoothDisplayOn = smoothDisplayOn,
            boldTextOn = boldTextOn,
            highContrastTextOn = highContrastOn,
            outlineButtonsOn = true,
            showOutlineButtonsRow = false,
            showAutoBrightness = true,
        )
    }

    open fun readSoundState(): Pair<SoundState, Boolean> {
        val userId = currentUserId()
        return Pair(readSoundStateInternal(userId), readSilenceOn())
    }

    private fun readSoundStateInternal(userId: Int): SoundState {
        val ringPct = readStreamPercent(AudioManager.STREAM_RING)
        val mediaPct = readStreamPercent(AudioManager.STREAM_MUSIC)
        val callPct = readStreamPercent(AudioManager.STREAM_VOICE_CALL)
        val alarmPct = readStreamPercent(AudioManager.STREAM_ALARM)
        val vibrateOn = Settings.System.getIntForUser(
            cr,
            Settings.System.VIBRATE_WHEN_RINGING,
            1,
            userId,
        ) != 0
        val touchFeedbackOn = Settings.System.getIntForUser(
            cr,
            Settings.System.HAPTIC_FEEDBACK_ENABLED,
            1,
            userId,
        ) != 0
        val hasVibrator = runCatching { vibrator?.hasVibrator() == true }.getOrDefault(false)
        val hapticIntensity = Settings.System.getIntForUser(
            cr,
            AospHapticsContract.SYS_HAPTIC_FEEDBACK_INTENSITY,
            AospHapticsContract.INTENSITY_MEDIUM,
            userId,
        ).coerceIn(AospHapticsContract.INTENSITY_OFF, AospHapticsContract.INTENSITY_HIGH)
        val dialPadTonesOn = Settings.System.getIntForUser(
            cr,
            Settings.System.DTMF_TONE_WHEN_DIALING,
            1,
            userId,
        ) != 0
        val screenLockSoundOn = Settings.System.getIntForUser(
            cr,
            "lockscreen_sounds_enabled",
            0,
            userId,
        ) != 0
        val chargingSoundsOn = Settings.Secure.getIntForUser(
            cr,
            "charging_sounds_enabled",
            1,
            userId,
        ) != 0
        val keySoundsOn = Settings.System.getIntForUser(
            cr,
            Settings.System.SOUND_EFFECTS_ENABLED,
            0,
            userId,
        ) != 0
        return SoundState(
            ringingPercent = ringPct,
            mediaPercent = mediaPct,
            callPercent = callPct,
            alarmsPercent = alarmPct,
            vibrateOn = vibrateOn,
            touchFeedbackOn = touchFeedbackOn,
            hapticIntensity = hapticIntensity,
            showHapticIntensity = hasVibrator,
            dialPadTonesOn = dialPadTonesOn,
            screenLockSoundOn = screenLockSoundOn,
            chargingSoundsOn = chargingSoundsOn,
            keySoundsOn = keySoundsOn,
            phoneRingtoneName = readRingtoneTitle(RingtoneManager.TYPE_RINGTONE),
            notificationSoundName = readRingtoneTitle(RingtoneManager.TYPE_NOTIFICATION),
            alarmSoundName = readRingtoneTitle(RingtoneManager.TYPE_ALARM),
            soundThemeName = readSoundTheme(userId)?.name ?: "None",
        )
    }

    // --- Sound themes (SoundThemes.kt) ---

    private fun overlayManager(): IOverlayManager =
        IOverlayManager.Stub.asInterface(ServiceManager.getService(Context.OVERLAY_SERVICE))
            ?: throw IllegalStateException("OverlayManager unavailable")

    /** The theme whose overlay is on for [userId], or null when none is (no theme overlays installed). */
    private fun readSoundTheme(userId: Int): SoundTheme? = try {
        val om = overlayManager()
        SoundThemes.ALL.firstOrNull { om.getOverlayInfo(it.overlayPackage, userId)?.isEnabled == true }
    } catch (e: Throwable) {
        Log.e(TAG, "readSoundTheme failed", e)
        null
    }

    /**
     * Applies [theme]: its overlay (the touch and keyboard sounds; the others of the category go
     * off), its charging and low-battery sounds, then its ringtone and notification sound. Fails
     * without changing the sounds when the theme's files are not on the phone.
     */
    fun setSoundTheme(theme: SoundTheme): SettingsActionResult =
        runWrite("Couldn’t change Sound theme", "setSoundTheme(${theme.name})") {
            val ringtone = internalSoundUri(theme.ringtoneFile, MediaStore.Audio.AudioColumns.IS_RINGTONE)
                ?: throw IllegalStateException("${theme.ringtoneFile} is not on the phone")
            val notification = internalSoundUri(theme.notificationFile, MediaStore.Audio.AudioColumns.IS_NOTIFICATION)
                ?: throw IllegalStateException("${theme.notificationFile} is not on the phone")
            val userId = currentUserId()
            overlayManager().setEnabledExclusiveInCategory(theme.overlayPackage, userId) &&
                Settings.Global.putString(cr, Settings.Global.CHARGING_STARTED_SOUND, theme.chargingStartedSound) &&
                Settings.Global.putString(cr, Settings.Global.LOW_BATTERY_SOUND, theme.lowBatterySound) &&
                run {
                    RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, ringtone)
                    RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_NOTIFICATION, notification)
                    true
                }
        }

    private var soundThemePreview: Ringtone? = null

    /** Plays [theme]'s notification sound once, as SoundPicker previews a sound when it is picked. */
    fun playSoundThemePreview(theme: SoundTheme) {
        soundThemePreview?.stop()
        val uri = internalSoundUri(theme.notificationFile, MediaStore.Audio.AudioColumns.IS_NOTIFICATION) ?: return
        soundThemePreview = RingtoneManager.getRingtone(context, uri)?.also { it.play() }
    }

    /**
     * A sound shipped with the system, found by file name the way RingtoneManager finds the default
     * ringtone (computeDefaultRingtoneUri): internal volume, display name, type column = 1,
     * canonical uri.
     */
    private fun internalSoundUri(file: String, typeColumn: String): android.net.Uri? {
        val base = MediaStore.Audio.Media.INTERNAL_CONTENT_URI
        cr.query(
            base,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND $typeColumn=?",
            arrayOf(file, "1"),
            null,
        )?.use { c ->
            if (c.moveToFirst()) return cr.canonicalizeOrElse(ContentUris.withAppendedId(base, c.getLong(0)))
        }
        return null
    }

    open fun readKeyboardState(): KeyboardUiState = readKeyboardStateInternal(currentUserId())

    private fun readKeyboardStateInternal(userId: Int): KeyboardUiState {
        val (enOn, elOn) = VibeKeyboardSettingsContract.parseEnabledLanguages(
            Settings.Secure.getStringForUser(
                cr,
                VibeKeyboardSettingsContract.SECURE_LANGUAGES,
                userId,
            ),
        )
        val wordSuggestionsOn = Settings.Secure.getIntForUser(
            cr,
            VibeKeyboardSettingsContract.SECURE_WORD_SUGGESTIONS,
            1,
            userId,
        ) != 0
        val clipboardHistoryOn = Settings.Secure.getIntForUser(
            cr,
            VibeKeyboardSettingsContract.SECURE_CLIPBOARD_HISTORY,
            1,
            userId,
        ) != 0
        val touchFeedbackOn = Settings.System.getIntForUser(
            cr,
            Settings.System.HAPTIC_FEEDBACK_ENABLED,
            1,
            userId,
        ) != 0
        val keySoundsOn = Settings.System.getIntForUser(
            cr,
            Settings.System.SOUND_EFFECTS_ENABLED,
            0,
            userId,
        ) != 0
        return KeyboardUiState(
            englishOn = enOn,
            greekOn = elOn,
            wordSuggestionsOn = wordSuggestionsOn,
            clipboardHistoryOn = clipboardHistoryOn,
            numberRowOn = false,
            emojiInSymbolsOn = false,
            keyPopupOn = true,
            soundOnKeypressOn = keySoundsOn,
            hapticOnKeypressOn = touchFeedbackOn,
            keyboardHeightLabel = null,
            autoCorrectionOn = false,
            autoCapitalizationOn = true,
            doubleSpacePeriodOn = false,
            greekAccentKeyOn = true,
            glideTypingOn = false,
            showClipboardHistoryRow = true,
            showExtendedMockupRows = false,
        )
    }

    open fun readLockState(): LockState {
        val userId = currentUserId()
        val lockKind = securityBackend.currentLockKind(userId)
        val (hasFp, fpCount) = readFingerprintInfo(userId)
        val credentialProviderSummary = readCredentialProviderSummary(userId)
        return readLockStateInternal(userId, lockKind, hasFp, fpCount, credentialProviderSummary)
    }

    private fun readLockStateInternal(
        userId: Int,
        lockKind: SecuritySettingsLogic.ScreenLockKind,
        hasFp: Boolean,
        fpCount: Int,
        credentialProviderSummary: String,
    ): LockState {
        val lockAfterMs = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.LOCK_SCREEN_LOCK_AFTER_TIMEOUT,
            0,
            userId,
        )
        return LockState(
            lockAfterChoice = SettingsLogic.lockAfterChoiceForMs(lockAfterMs),
            pinSummary = SecuritySettingsLogic.formatScreenLockSubtitle(lockKind),
            hasFingerprintHardware = hasFp,
            fingerprintEnrolledCount = fpCount,
            showFingerprintRow = hasFp,
            credentialProviderSummary = credentialProviderSummary,
            showPasswordsAndPasskeysRow = true,
        )
    }

    open fun readInternetState(
        wifiScanning: Boolean = false,
        wifiError: String? = null,
    ): Pair<InternetState, Boolean> {
        val userId = currentUserId()
        val networkEntries = DeviceHardwareSettingsContract.entriesForCategory(
            queryDeviceSettingsEntries(),
            DeviceHardwareSettingsContract.CATEGORY_NETWORK,
        )
        return Pair(
            readInternetState(
                userId = userId,
                wifiScanning = wifiScanning,
                wifiError = wifiError,
                networkDeviceEntries = networkEntries,
            ),
            readFlightModeOn(),
        )
    }

    open fun readBluetoothState(): BluetoothState = readBluetoothState(currentUserId())

    open fun readLaunchableApps(): List<AppEntry> = queryLaunchableApps()

    open fun readAppsState(): AppsState {
        val launchableApps = queryLaunchableApps()
        val todayScreenTime = readTodayScreenTimeValue()
        return readAppsStateInternal(launchableApps, todayScreenTime)
    }

    open fun readNotificationsState(): Pair<NotificationsState, Boolean> {
        val userId = currentUserId()
        val launchableApps = queryLaunchableApps()
        val dndSummaries = dndBackend.loadOverviewSummaries(launchableApps)
        return Pair(
            readNotificationsState(userId, launchableApps, dndSummaries),
            readSilenceOn(),
        )
    }

    open fun readDndOverviewState(): Pair<NotificationsState, Boolean> {
        val launchableApps = queryLaunchableApps()
        val dndSummaries = dndBackend.loadOverviewSummaries(launchableApps)
        return Pair(
            NotificationsState(
                dndPeopleSummary = dndSummaries.peopleSummary,
                dndAppsSummary = dndSummaries.appsSummary,
                dndAlarmsSummary = dndSummaries.alarmsSummary,
                dndSchedulesSummary = dndSummaries.schedulesSummary,
                dndDurationSummary = dndSummaries.durationSummary,
                dndDisplayOptionsSummary = dndSummaries.displayOptionsSummary,
                appList = launchableApps,
            ),
            readSilenceOn(),
        )
    }

    open fun readBatteryState(): BatteryState = readBatteryState(currentUserId(), readPowerSaveMode())

    open fun readStorageState(): StorageState = readStorageState(currentUserId())

    open fun readSecurityState(): SecurityState {
        val userId = currentUserId()
        val deviceSecure = readDeviceSecure(userId)
        val lockKind = securityBackend.currentLockKind(userId)
        val (hasFp, fpCount) = readFingerprintInfo(userId)
        val patch = Build.VERSION.SECURITY_PATCH?.takeIf { it.isNotBlank() }.orEmpty()
        val sysUpdateSummary = SettingsLogic.formatSystemUpdateSummary(
            vibeosVersion = SystemProperties.get(SettingsLogic.PROP_VIBEOS_VERSION, ""),
            incremental = Build.VERSION.INCREMENTAL,
        )
        return readSecurityState(userId, deviceSecure, lockKind, hasFp, fpCount, patch, sysUpdateSummary)
    }

    open fun readLocationState(): LocationState = readLocationStateInternal()

    open fun readSafetyState(): SafetyState = readSafetyState(currentUserId(), readCurrentUserName())

    open fun readPasswordsState(): PasswordsState {
        val userId = currentUserId()
        return readPasswordsState(userId, readCredentialProviderSummary(userId))
    }

    open fun readWellbeingState(): Pair<WellbeingState, Boolean> {
        val dndSummaries = dndBackend.loadOverviewSummaries(emptyList())
        return Pair(readWellbeingState(dndSummaries), readSilenceOn())
    }

    open fun readAccessibilityState(): AccessibilityState = readAccessibilityState(currentUserId())

    open fun readWallpaperState(): WallpaperState = readWallpaperStateInternal()

    open fun readGesturesState(): GesturesState {
        val userId = currentUserId()
        return readGesturesState(userId, readTapToCheckOn(userId), readLiftToCheckOn(userId))
    }

    open fun readLanguagesState(): LanguagesState = readLanguagesState(currentUserId())

    open fun readDateTimeState(): DateTimeState = readDateTimeState(currentUserId())

    open fun readUse24Hour(): Boolean = readDateTimeState(currentUserId()).use24HourOn

    open fun readAboutState(): AboutState {
        val userName = readCurrentUserName()
        val emergencySummary = readEmergencyInfoSummary(userName)
        return readAboutState(emergencySummary)
    }

    open fun readSystemOverviewSlice(): SystemOverviewSlice {
        val userId = currentUserId()
        val userName = readCurrentUserName()
        val list = LocaleList.getDefault()
        val langs = buildList {
            for (i in 0 until list.size()) {
                val loc = list.get(i)
                add(
                    LanguageEntry(
                        name = loc.getDisplayLanguage(loc).replaceFirstChar { it.titlecase(loc) },
                        region = loc.getDisplayCountry(loc),
                    ),
                )
            }
            if (isEmpty()) add(LanguageEntry("English", "United States"))
        }
        val dateTime = readDateTimeState(userId)
        return SystemOverviewSlice(
            system = readSystemState(userId, userName),
            systemLanguages = langs,
            keyboard = readKeyboardStateInternal(userId),
            timeZoneSubtitle = dateTime.timeZoneSubtitle,
            canErasePhone = canErasePhone(),
        )
    }

    open fun readQuickSettingsState(): SettingsUiState {
        val userId = currentUserId()
        val linear = isLinearBrightness()
        val brightnessFloat = try {
            displayManager?.getBrightness(Display.DEFAULT_DISPLAY) ?: Float.NaN
        } catch (_: Throwable) {
            Float.NaN
        }
        val brightnessPercent = if (!brightnessFloat.isNaN()) {
            SettingsLogic.brightnessFloatToPercent(brightnessFloat, linear = linear)
        } else {
            0
        }
        val mediaPct = readStreamPercent(AudioManager.STREAM_MUSIC)
        val net = readMainNetworkSummary()
        val bt = readMainBluetoothSummary()
        val silenceOn = readSilenceOn()
        val sticky = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
            null
        }
        val batteryPct = sticky?.let { BatteryBroadcastSnapshot.fromIntent(it).percent } ?: 0
        val lockKind = securityBackend.currentLockKind(userId)
        val storage = readMainStorageSummary()
        return SettingsUiState(
            silenceOn = silenceOn,
            flightModeOn = net.flightModeOn,
            display = DisplayState(brightnessPercent = brightnessPercent),
            sound = SoundState(mediaPercent = mediaPct),
            internet = InternetState(
                wifiEnabled = net.wifiEnabled,
                connectedSsid = net.connectedSsid,
                mobileDataEnabled = net.mobileDataEnabled,
            ),
            bluetooth = bt,
            battery = BatteryState(percent = batteryPct),
            lock = LockState(pinSummary = SecuritySettingsLogic.formatScreenLockSubtitle(lockKind)),
            storage = StorageState(
                usedGb = storage.usedGb,
                totalGb = storage.totalGb,
                freeGb = storage.freeGb,
                usedPercent = storage.usedPercent,
            ),
        )
    }

    open fun readSearchVisibility(): SearchVisibilitySlice {
        val entries = queryDeviceSettingsEntries()
        return SearchVisibilitySlice(
            showHardware = entries.isNotEmpty(),
            developerOptionsEnabled = developerBackend.isDeveloperOptionsEnabled(),
        )
    }

    /**
     * Full monolithic snapshot retained for backward-compatible unit/Robolectric tests;
     * production [SettingsActivity] loads only the active screen's domain slice off the main thread.
     */
    open fun readState(wifiScanning: Boolean = false, wifiError: String? = null): SettingsUiState {
        val userId = currentUserId()
        val powerSaveMode = readPowerSaveMode()
        val silenceOn = readSilenceOn()
        val flightModeOn = readFlightModeOn()
        val deviceSecure = readDeviceSecure(userId)
        val lockKind = securityBackend.currentLockKind(userId)
        val (hasFp, fpCount) = readFingerprintInfo(userId)
        val credentialProviderSummary = readCredentialProviderSummary(userId)

        val userName = readCurrentUserName()
        val deviceHardwareEntries = queryDeviceSettingsEntries()
        val internet = readInternetState(
            userId = userId,
            wifiScanning = wifiScanning,
            wifiError = wifiError,
            networkDeviceEntries = DeviceHardwareSettingsContract.entriesForCategory(
                deviceHardwareEntries,
                DeviceHardwareSettingsContract.CATEGORY_NETWORK,
            ),
        )
        val bluetooth = readBluetoothState(userId = userId)
        val launchableApps = queryLaunchableApps()
        val dndSummaries = dndBackend.loadOverviewSummaries(launchableApps)
        val notifications = readNotificationsState(userId, launchableApps, dndSummaries)
        val wellbeing = readWellbeingState(dndSummaries)
        val apps = readAppsStateInternal(launchableApps, wellbeing.screenTimeValue)
        val safety = readSafetyState(userId, userName)
        val system = readSystemState(userId, userName)
        val about = readAboutState(safety.medicalInfoSummary ?: safety.emergencyContactsSummary)
        val battery = readBatteryState(userId, powerSaveMode)
        val storage = readStorageState(userId)
        val security = readSecurityState(
            userId,
            deviceSecure,
            lockKind,
            hasFp,
            fpCount,
            about.securityPatch,
            system.systemUpdateSummary,
        )
        val location = readLocationStateInternal()
        val passwords = readPasswordsState(userId, credentialProviderSummary)
        val accessibility = readAccessibilityState(userId)
        val wallpaper = readWallpaperStateInternal()
        val gestures = readGesturesState(userId, readTapToCheckOn(userId), readLiftToCheckOn(userId))
        val languages = readLanguagesState(userId)
        val dateTime = readDateTimeState(userId)
        val account = readAccountBannerState(passwords, userName)

        return SettingsUiState(
            silenceOn = silenceOn,
            flightModeOn = flightModeOn,
            account = account,
            display = readDisplayStateInternal(
                userId = userId,
                powerSaveMode = powerSaveMode,
                sensitiveOnLockScreen = notifications.sensitiveOnLockScreen,
                deviceHardwareEntries = deviceHardwareEntries,
            ),
            sound = readSoundStateInternal(userId),
            keyboard = readKeyboardStateInternal(userId),
            lock = readLockStateInternal(userId, lockKind, hasFp, fpCount, credentialProviderSummary),
            about = about,
            internet = internet,
            bluetooth = bluetooth,
            apps = apps,
            notifications = notifications,
            battery = battery,
            storage = storage,
            security = security,
            location = location,
            safety = safety,
            passwords = passwords,
            wellbeing = wellbeing,
            accessibility = accessibility,
            wallpaper = wallpaper,
            gestures = gestures,
            languages = languages,
            dateTime = dateTime,
            system = system,
            deviceHardwareEntries = deviceHardwareEntries,
            showHardwareRow = deviceHardwareEntries.isNotEmpty(),
            mainSubtitlesOverride = emptyMap(),
        )
    }

    // --- Write Helpers (no retries, no fallbacks, log & return real cause) ---

    private inline fun runWrite(actionLabel: String, logTag: String, block: () -> Boolean): SettingsActionResult =
        try {
            if (block()) {
                SettingsActionResult.Ok
            } else {
                Log.e(TAG, "$logTag returned false")
                SettingsActionResult.failed(actionLabel, detail = "rejected by system")
            }
        } catch (e: Throwable) {
            Log.e(TAG, "$logTag failed", e)
            SettingsActionResult.failed(actionLabel, e)
        }

    // --- Display & Sound & System Toggles ---

    fun setBrightnessPercent(percent: Int): SettingsActionResult {
        val dm = displayManager
        if (dm == null) {
            Log.e(TAG, "DisplayManager unavailable; cannot set brightness")
            return SettingsActionResult.failed("Couldn’t change brightness", detail = "DisplayManager unavailable")
        }
        val value = SettingsLogic.percentToBrightnessFloat(percent, linear = isLinearBrightness())
        return runWrite("Couldn’t change brightness", "DisplayManager.setBrightness($percent)") {
            dm.setBrightness(Display.DEFAULT_DISPLAY, value)
            true
        }
    }

    fun setAutoBrightness(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Adaptive brightness", "setAutoBrightness($enabled)") {
            val mode = if (enabled) {
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
            } else {
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            }
            Settings.System.putIntForUser(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, mode, currentUserId())
        }

    /** AOSP DarkModeStorage.kt:50 (`UiModeManager.setNightModeActivated`). */
    fun setDarkTheme(enabled: Boolean): SettingsActionResult {
        val umm = uiModeManager
        if (umm == null) {
            Log.e(TAG, "UiModeManager unavailable; cannot set dark theme")
            return SettingsActionResult.failed("Couldn’t change Dark theme", detail = "UiModeManager unavailable")
        }
        return runWrite("Couldn’t change Dark theme", "UiModeManager.setNightModeActivated($enabled)") {
            umm.setNightModeActivated(enabled)
        }
    }

    fun setAdaptiveTone(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Adaptive tone", "setAdaptiveTone($enabled)") {
            val cdm = colorDisplayManager
            if (cdm != null) {
                cdm.setDisplayWhiteBalanceEnabled(enabled)
            } else {
                Settings.Secure.putIntForUser(
                    cr,
                    AospDisplayColorContract.SECURE_DISPLAY_WHITE_BALANCE_ENABLED,
                    if (enabled) 1 else 0,
                    currentUserId(),
                )
            }
        }

    fun setColorMode(mode: Int): SettingsActionResult =
        runWrite("Couldn’t change display colors", "setColorMode($mode)") {
            val cdm = colorDisplayManager
                ?: throw IllegalStateException("ColorDisplayManager unavailable")
            cdm.setColorMode(mode)
            true
        }

    fun launchCredentialProviderSettings(): SettingsActionResult =
        startActivityResult("Couldn’t open Passwords and passkeys", SettingsIntents.credentialProviderSettingsIntent())

    fun launchDeviceSettingsEntry(entry: DeviceSettingsEntry): SettingsActionResult =
        startActivityResult("Couldn’t open ${entry.title}", SettingsIntents.deviceHardwareEntryIntent(entry))

    fun setScreenOffChoice(choiceIndex: Int): SettingsActionResult =
        runWrite("Couldn’t change screen timeout", "setScreenOffChoice($choiceIndex)") {
            val ms = SettingsLogic.SCREEN_OFF_MS.getOrElse(choiceIndex) { 60_000 }
            Settings.System.putIntForUser(cr, Settings.System.SCREEN_OFF_TIMEOUT, ms, currentUserId())
        }

    fun setTextSizeChoice(choiceIndex: Int): SettingsActionResult =
        runWrite("Couldn’t change text size", "setTextSizeChoice($choiceIndex)") {
            val scale = SettingsLogic.TEXT_SIZE_SCALES.getOrElse(choiceIndex) { 1.0f }
            Settings.System.putFloatForUser(cr, Settings.System.FONT_SCALE, scale, currentUserId())
        }

    fun setStreamPercent(stream: Int, percent: Int): SettingsActionResult {
        val am = audioManager
        if (am == null) {
            Log.e(TAG, "AudioManager unavailable; cannot set stream $stream volume")
            return SettingsActionResult.failed("Couldn’t change volume", detail = "AudioManager unavailable")
        }
        return runWrite("Couldn’t change volume", "AudioManager.setStreamVolume($stream, $percent)") {
            val minIdx = try {
                am.getStreamMinVolume(stream)
            } catch (_: Throwable) {
                0
            }
            val maxIdx = am.getStreamMaxVolume(stream)
            val idx = SettingsLogic.percentToVolumeIndex(percent, minIdx, maxIdx)
            am.setStreamVolume(stream, idx, 0)
            true
        }
    }

    fun setVibrateOn(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Vibrate for calls", "setVibrateOn($enabled)") {
            val userId = currentUserId()
            val ok1 = Settings.System.putIntForUser(
                cr,
                Settings.System.VIBRATE_WHEN_RINGING,
                if (enabled) 1 else 0,
                userId,
            )
            val ok2 = Settings.System.putIntForUser(
                cr,
                "ring_vibration_intensity",
                if (enabled) 2 else 0,
                userId,
            )
            ok1 && ok2
        }

    fun setKeySoundsOn(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Touch sounds", "setKeySoundsOn($enabled)") {
            val userId = currentUserId()
            val v = if (enabled) 1 else 0
            val ok1 = Settings.System.putIntForUser(cr, Settings.System.SOUND_EFFECTS_ENABLED, v, userId)
            val ok2 = Settings.System.putIntForUser(cr, Settings.System.DTMF_TONE_WHEN_DIALING, v, userId)
            ok1 && ok2
        }

    fun setSilenceOn(enabled: Boolean): SettingsActionResult = dndBackend.setDndEnabled(enabled)

    fun setFlightModeOn(enabled: Boolean): SettingsActionResult {
        val cm = connectivityManager
        if (cm == null) {
            Log.e(TAG, "ConnectivityManager unavailable; cannot set airplane mode")
            return SettingsActionResult.failed("Couldn’t change Airplane mode", detail = "ConnectivityManager unavailable")
        }
        return runWrite("Couldn’t change Airplane mode", "ConnectivityManager.setAirplaneMode($enabled)") {
            cm.setAirplaneMode(enabled)
            true
        }
    }

    // --- Keyboard ---

    fun setKeyboardLanguageEnabled(code: String, enabled: Boolean): SettingsActionResult {
        val userId = currentUserId()
        val (curEn, curEl) = VibeKeyboardSettingsContract.parseEnabledLanguages(
            Settings.Secure.getStringForUser(cr, VibeKeyboardSettingsContract.SECURE_LANGUAGES, userId),
        )
        val next = VibeKeyboardSettingsContract.toggleLanguage(curEn, curEl, code, enabled)
            ?: return SettingsActionResult.failed(
                "Couldn’t turn off keyboard language",
                detail = "at least one language must stay on",
            )
        return runWrite("Couldn’t update keyboard languages", "setKeyboardLanguageEnabled($code, $enabled)") {
            val encoded = VibeKeyboardSettingsContract.encodeEnabledLanguages(next.first, next.second)
            val ok = Settings.Secure.putStringForUser(
                cr,
                VibeKeyboardSettingsContract.SECURE_LANGUAGES,
                encoded,
                userId,
            )
            if (ok) syncVibeKeyboardSubtypes(next.first, next.second, userId)
            ok
        }
    }

    fun setWordSuggestionsOn(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Show suggestions", "setWordSuggestionsOn($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                VibeKeyboardSettingsContract.SECURE_WORD_SUGGESTIONS,
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setClipboardHistoryOn(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Clipboard history", "setClipboardHistoryOn($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                VibeKeyboardSettingsContract.SECURE_CLIPBOARD_HISTORY,
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    private fun syncVibeKeyboardSubtypes(english: Boolean, greek: Boolean, userId: Int) {
        val imm = inputMethodManager ?: return
        val vibeInfo = try {
            imm.inputMethodList.firstOrNull { it.packageName == VibeKeyboardSettingsContract.IME_PACKAGE }
        } catch (_: Throwable) {
            null
        } ?: return

        val wantedSubtypes = mutableListOf<Int>()
        for (i in 0 until vibeInfo.subtypeCount) {
            val subtype = vibeInfo.getSubtypeAt(i)
            val locale = subtype.locale.lowercase()
            if ((english && locale.startsWith("en")) || (greek && locale.startsWith("el"))) {
                wantedSubtypes.add(subtype.hashCode())
            }
        }
        if (wantedSubtypes.isEmpty()) return

        val existing = Settings.Secure.getStringForUser(
            cr,
            Settings.Secure.ENABLED_INPUT_METHODS,
            userId,
        ).orEmpty()
        val imeId = vibeInfo.id
        val newEntry = buildString {
            append(imeId)
            for (hash in wantedSubtypes) {
                append(';').append(hash)
            }
        }
        val entries = existing.split(':').filter { it.isNotBlank() }.toMutableList()
        val idx = entries.indexOfFirst { it.substringBefore(';') == imeId }
        if (idx >= 0) {
            entries[idx] = newEntry
        } else {
            entries.add(newEntry)
        }
        Settings.Secure.putStringForUser(
            cr,
            Settings.Secure.ENABLED_INPUT_METHODS,
            entries.joinToString(":"),
            userId,
        )
    }

    // --- Lock & PIN & Factory Reset ---

    fun setLockAfterChoice(choiceIndex: Int): SettingsActionResult =
        runWrite("Couldn’t change lock timeout", "setLockAfterChoice($choiceIndex)") {
            val ms = SettingsLogic.LOCK_AFTER_MS.getOrElse(choiceIndex) { 0 }
            Settings.Secure.putIntForUser(
                cr,
                Settings.Secure.LOCK_SCREEN_LOCK_AFTER_TIMEOUT,
                ms,
                currentUserId(),
            )
        }

    fun launchChangePin(): SettingsActionResult =
        startActivityResult(
            "Couldn’t open screen lock settings",
            Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )

    fun launchFingerprintEnroll(): SettingsActionResult =
        startActivityResult(
            "Couldn’t open Fingerprint settings",
            Intent(Settings.ACTION_BIOMETRIC_ENROLL)
                .putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_STRONG,
                )
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )

    fun launchSystemUpdate(): SettingsActionResult = startActivityResult(
        "Couldn’t open System update",
        Intent("android.settings.SYSTEM_UPDATE_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    fun launchSystemLicenses(): SettingsActionResult = startActivityResult(
        "Couldn’t open System notices",
        Intent("android.settings.LICENSE").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    fun isAdminUser(): Boolean = try {
        userManager?.isAdminUser == true
    } catch (_: Throwable) {
        false
    }

    fun canErasePhone(): Boolean {
        val um = userManager ?: return false
        return try {
            um.isAdminUser && !um.hasUserRestriction(UserManager.DISALLOW_FACTORY_RESET)
        } catch (_: Throwable) {
            false
        }
    }

    fun isDeviceSecure(): Boolean = try {
        keyguardManager?.isDeviceSecure == true
    } catch (_: Throwable) {
        false
    }

    @Suppress("DEPRECATION")
    fun createConfirmEraseCredentialIntent(): Intent? {
        val km = keyguardManager ?: return null
        if (!km.isDeviceSecure) return null
        return km.createConfirmDeviceCredentialIntent(
            "Erase phone",
            "Confirm your screen lock to erase everything on this phone.",
        )
    }

    @Suppress("DEPRECATION")
    fun createConfirmDeveloperOptionsCredentialIntent(): Intent? {
        val km = keyguardManager ?: return null
        if (!km.isDeviceSecure) return null
        return km.createConfirmDeviceCredentialIntent(
            "Developer options",
            "Confirm your screen lock to turn on developer options.",
        )
    }

    @Suppress("DEPRECATION")
    fun createConfirmOemUnlockCredentialIntent(): Intent? {
        val km = keyguardManager ?: return null
        if (!km.isDeviceSecure) return null
        return km.createConfirmDeviceCredentialIntent(
            "OEM unlocking",
            "Confirm your screen lock to allow OEM unlocking.",
        )
    }

    @Suppress("DEPRECATION")
    fun createConfirmClearCredentialsIntent(): Intent? {
        val km = keyguardManager ?: return null
        if (!km.isDeviceSecure) return null
        return km.createConfirmDeviceCredentialIntent(
            "Clear credentials",
            "Confirm your screen lock to remove all installed certificates.",
        )
    }

    fun erasePhone(): SettingsActionResult {
        if (!canErasePhone()) {
            Log.w(TAG, "Refusing factory reset: non-admin user or DISALLOW_FACTORY_RESET active")
            return SettingsActionResult.failed(
                "Couldn’t erase phone",
                detail = "not allowed for this user",
            )
        }
        return runWrite("Couldn’t erase phone", "ACTION_FACTORY_RESET") {
            val intent = Intent(Intent.ACTION_FACTORY_RESET).apply {
                setPackage("android")
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                putExtra(Intent.EXTRA_REASON, "VibeSettings.ErasePhone")
                putExtra(Intent.EXTRA_WIPE_EXTERNAL_STORAGE, true)
                putExtra(Intent.EXTRA_WIPE_ESIMS, false)
            }
            context.sendBroadcast(intent)
            true
        }
    }

    // --- Internet & Wi-Fi ---

    @Suppress("DEPRECATION")
    fun setWifiEnabled(enabled: Boolean): SettingsActionResult {
        val wm = wifiManager
            ?: return SettingsActionResult.failed("Couldn’t change Wi-Fi", detail = "WifiManager unavailable")
        return runWrite("Couldn’t change Wi-Fi", "WifiManager.setWifiEnabled($enabled)") {
            wm.setWifiEnabled(enabled)
        }
    }

    @Suppress("DEPRECATION")
    fun startWifiScan(): SettingsActionResult {
        val wm = wifiManager
            ?: return SettingsActionResult.failed("Couldn’t scan for Wi-Fi networks", detail = "WifiManager unavailable")
        return runWrite("Couldn’t scan for Wi-Fi networks", "WifiManager.startScan()") {
            wm.startScan()
        }
    }

    @Suppress("DEPRECATION")
    fun connectSavedWifi(networkId: Int, onResult: (SettingsActionResult) -> Unit) {
        val wm = wifiManager
        if (wm == null) {
            Log.e(TAG, "WifiManager unavailable; cannot connect saved networkId=$networkId")
            onResult(SettingsActionResult.failed("Couldn’t connect to Wi-Fi", detail = "WifiManager unavailable"))
            return
        }
        try {
            wm.connect(
                networkId,
                object : WifiManager.ActionListener {
                    override fun onSuccess() = onResult(SettingsActionResult.Ok)
                    override fun onFailure(reason: Int) {
                        Log.w(TAG, "WifiManager.connect(networkId=$networkId) failed: reason=$reason")
                        onResult(SettingsActionResult.failed("Couldn’t connect to Wi-Fi", detail = "error $reason"))
                    }
                },
            )
        } catch (e: Throwable) {
            Log.e(TAG, "WifiManager.connect(networkId=$networkId) threw", e)
            onResult(SettingsActionResult.failed("Couldn’t connect to Wi-Fi", e))
        }
    }

    fun launchWifiSettings(): SettingsActionResult =
        startActivityResult("Couldn’t open Wi-Fi settings", SettingsIntents.wifiSettingsIntent())

    @Suppress("DEPRECATION")
    fun connectWifi(
        ssid: String,
        password: String?,
        securityTypes: List<Int>,
        onResult: (SettingsActionResult) -> Unit,
    ) {
        val wm = wifiManager
        if (wm == null) {
            Log.e(TAG, "WifiManager unavailable; cannot connect to $ssid")
            onResult(SettingsActionResult.failed("Couldn’t connect to $ssid", detail = "WifiManager unavailable"))
            return
        }
        val authKind = WifiSecuritySupport.classify(
            securityTypes = securityTypes,
            wpa3SaeSupported = runCatching { wm.isWpa3SaeSupported }.getOrDefault(true),
            enhancedOpenSupported = runCatching { wm.isEnhancedOpenSupported }.getOrDefault(true),
        )
        if (WifiSecuritySupport.isEnterprise(authKind)) {
            Log.w(TAG, "Enterprise (EAP) Wi-Fi network $ssid must be configured via AOSP Wi-Fi settings")
            onResult(SettingsActionResult.failed("Couldn’t connect to $ssid", detail = "requires Enterprise Wi-Fi settings"))
            return
        }
        val config = buildWifiConfiguration(ssid, password, authKind)
        if (config == null) {
            Log.w(TAG, "Invalid credentials for Wi-Fi network $ssid (authKind=$authKind)")
            onResult(SettingsActionResult.failed("Couldn’t connect to $ssid", detail = "invalid password"))
            return
        }
        try {
            wm.connect(
                config,
                object : WifiManager.ActionListener {
                    override fun onSuccess() = onResult(SettingsActionResult.Ok)
                    override fun onFailure(reason: Int) {
                        Log.w(TAG, "WifiManager.connect failed for $ssid (authKind=$authKind): reason=$reason")
                        onResult(SettingsActionResult.failed("Couldn’t connect to $ssid", detail = "error $reason"))
                    }
                },
            )
            // For OWE transition networks, also save an OPEN config matching StandardWifiEntry.
            if (authKind == WifiSecuritySupport.AuthKind.OWE_TRANSITION) {
                val openConfig = WifiConfiguration().apply {
                    SSID = WifiSecuritySupport.quoteWifiString(ssid)
                    setSecurityParams(WifiConfiguration.SECURITY_TYPE_OPEN)
                }
                wm.save(openConfig, null)
            }
        } catch (e: Throwable) {
            Log.e(TAG, "WifiManager.connect threw for $ssid (authKind=$authKind)", e)
            onResult(SettingsActionResult.failed("Couldn’t connect to $ssid", e))
        }
    }

    @Suppress("DEPRECATION")
    fun buildWifiConfiguration(
        ssid: String,
        password: String?,
        authKind: WifiSecuritySupport.AuthKind,
    ): WifiConfiguration? {
        if (WifiSecuritySupport.isEnterprise(authKind)) return null
        val pass = password.orEmpty()
        if (WifiSecuritySupport.requiresPassword(authKind) &&
            !WifiSecuritySupport.isPasswordValid(authKind, pass)
        ) {
            return null
        }
        val config = WifiConfiguration()
        config.SSID = WifiSecuritySupport.quoteWifiString(ssid)
        when (authKind) {
            WifiSecuritySupport.AuthKind.OPEN -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_OPEN)
            }
            WifiSecuritySupport.AuthKind.OWE,
            WifiSecuritySupport.AuthKind.OWE_TRANSITION -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_OWE)
            }
            WifiSecuritySupport.AuthKind.SAE -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_SAE)
                config.preSharedKey = WifiSecuritySupport.quoteWifiString(pass)
            }
            WifiSecuritySupport.AuthKind.PSK,
            WifiSecuritySupport.AuthKind.PSK_SAE_TRANSITION -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_PSK)
                config.preSharedKey = if (WifiSecuritySupport.isPskHexKey(pass)) {
                    pass
                } else {
                    WifiSecuritySupport.quoteWifiString(pass)
                }
            }
            WifiSecuritySupport.AuthKind.WEP -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_WEP)
                config.wepKeys[0] = if (WifiSecuritySupport.isWepHexKey(pass)) {
                    pass
                } else {
                    WifiSecuritySupport.quoteWifiString(pass)
                }
                config.wepTxKeyIndex = 0
            }
            WifiSecuritySupport.AuthKind.ENTERPRISE -> return null
        }
        return config
    }

    @Suppress("DEPRECATION")
    private fun wifiConfigurationSecurityFamily(config: WifiConfiguration): String {
        val km = config.allowedKeyManagement
        if (km.get(WifiConfiguration.KeyMgmt.WPA_EAP) ||
            km.get(WifiConfiguration.KeyMgmt.IEEE8021X) ||
            km.get(WifiConfiguration.KeyMgmt.SUITE_B_192) ||
            km.get(WifiConfiguration.KeyMgmt.WPA_EAP_SHA256) ||
            km.get(WifiConfiguration.KeyMgmt.WAPI_CERT) ||
            km.get(WifiConfiguration.KeyMgmt.OSEN)
        ) {
            return WifiSecuritySupport.FAMILY_EAP
        }
        if (km.get(WifiConfiguration.KeyMgmt.SAE) ||
            km.get(WifiConfiguration.KeyMgmt.WPA_PSK) ||
            km.get(WifiConfiguration.KeyMgmt.WPA2_PSK) ||
            km.get(WifiConfiguration.KeyMgmt.WPA_PSK_SHA256) ||
            km.get(WifiConfiguration.KeyMgmt.WAPI_PSK)
        ) {
            return WifiSecuritySupport.FAMILY_PSK_SAE
        }
        if (config.wepKeys?.any { !it.isNullOrEmpty() } == true) {
            return WifiSecuritySupport.FAMILY_WEP
        }
        return WifiSecuritySupport.FAMILY_OPEN_OWE
    }

    @Suppress("DEPRECATION")
    fun forgetWifi(ssid: String): SettingsActionResult {
        val wm = wifiManager
            ?: return SettingsActionResult.failed("Couldn’t forget $ssid", detail = "WifiManager unavailable")
        return runWrite("Couldn’t forget $ssid", "WifiManager.forget($ssid)") {
            val quoted = "\"$ssid\""
            val match = wm.configuredNetworks?.firstOrNull { it.SSID == quoted || it.SSID == ssid }
                ?: throw IllegalStateException("saved network not found")
            wm.forget(match.networkId, null)
            true
        }
    }

    fun setMobileDataEnabled(enabled: Boolean): SettingsActionResult {
        val tm = telephonyManager
            ?: return SettingsActionResult.failed("Couldn’t change Mobile data", detail = "TelephonyManager unavailable")
        return runWrite("Couldn’t change Mobile data", "TelephonyManager.setDataEnabledForReason($enabled)") {
            tm.setDataEnabledForReason(
                TelephonyManager.DATA_ENABLED_REASON_USER,
                enabled,
            )
            true
        }
    }

    fun launchEsimManager(): SettingsActionResult = startActivityResult(
        "Couldn’t open eSIM profiles",
        Intent(EuiccManager.ACTION_MANAGE_EMBEDDED_SUBSCRIPTIONS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    fun launchMoreNetworkSettings(): SettingsActionResult = startActivityResult(
        "Couldn’t open network settings",
        Intent(Settings.ACTION_WIRELESS_SETTINGS)
            .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    fun launchHotspotSettings(): SettingsActionResult = startActivityResult(
        "Couldn’t open Hotspot and tethering",
        Intent(Settings.ACTION_TETHER_SETTINGS)
            .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    // --- Bluetooth ---

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun setBluetoothEnabled(enabled: Boolean): SettingsActionResult {
        val adapter = bluetoothAdapter
            ?: return SettingsActionResult.failed("Couldn’t change Bluetooth", detail = "Bluetooth unavailable")
        return runWrite("Couldn’t change Bluetooth", "BluetoothAdapter.setEnabled($enabled)") {
            if (enabled) adapter.enable() else adapter.disable()
        }
    }

    @SuppressLint("MissingPermission")
    fun startBluetoothDiscovery(): SettingsActionResult {
        val adapter = bluetoothAdapter
            ?: return SettingsActionResult.failed("Couldn’t scan for Bluetooth devices", detail = "Bluetooth unavailable")
        return runWrite("Couldn’t scan for Bluetooth devices", "BluetoothAdapter.startDiscovery()") {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            discoveredBluetooth.clear()
            adapter.startDiscovery()
        }
    }

    @SuppressLint("MissingPermission")
    fun pairBluetoothDevice(address: String): SettingsActionResult {
        val adapter = bluetoothAdapter
            ?: return SettingsActionResult.failed("Couldn’t pair device", detail = "Bluetooth unavailable")
        return runWrite("Couldn’t pair device", "BluetoothDevice.createBond($address)") {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            adapter.getRemoteDevice(address).createBond()
        }
    }

    @SuppressLint("MissingPermission")
    fun forgetBluetoothDevice(address: String): SettingsActionResult {
        val adapter = bluetoothAdapter
            ?: return SettingsActionResult.failed("Couldn’t forget device", detail = "Bluetooth unavailable")
        return runWrite("Couldn’t forget device", "BluetoothDevice.removeBond($address)") {
            adapter.getRemoteDevice(address).removeBond()
        }
    }

    fun launchQuickShare(componentName: String?): SettingsActionResult {
        val comp = componentName?.let { ComponentName.unflattenFromString(it) }
            ?: return SettingsActionResult.failed("Quick Share is unavailable", detail = "no service configured")
        return startActivityResult(
            "Couldn’t open Quick Share",
            Intent().setComponent(comp).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    // --- Standard AOSP Gestures, Haptics & Display Writers ---

    /** Tap to check phone (AOSP TapScreenGesturePreferenceController). */
    fun setTapToCheckOn(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Tap to check phone", "setTapToCheckOn($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                Settings.Secure.DOZE_TAP_SCREEN_GESTURE,
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    /** Double-tap to wake (AOSP DoubleTapScreenPreferenceController / Settings.Secure.DOUBLE_TAP_TO_WAKE). */
    fun setDoubleTapWakeOn(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Double-tap to wake", "setDoubleTapWakeOn($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                Settings.Secure.DOUBLE_TAP_TO_WAKE,
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    /** Touch feedback haptics toggle (AOSP HapticFeedbackPreferenceController). */
    fun setTouchHapticsOn(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Touch feedback", "setTouchHapticsOn($enabled)") {
            Settings.System.putIntForUser(
                cr,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    /** Standard AOSP haptic feedback intensity (0..3, Vibrator.VIBRATION_INTENSITY_*). */
    fun setHapticIntensity(level: Int): SettingsActionResult =
        runWrite("Couldn’t change Haptic intensity", "setHapticIntensity($level)") {
            val clamped = level.coerceIn(AospHapticsContract.INTENSITY_OFF, AospHapticsContract.INTENSITY_HIGH)
            Settings.System.putIntForUser(
                cr,
                AospHapticsContract.SYS_HAPTIC_FEEDBACK_INTENSITY,
                clamped,
                currentUserId(),
            )
        }

    fun launchComponent(pkg: String, cls: String): SettingsActionResult = startActivityResult(
        "Couldn’t open settings page",
        Intent().setComponent(ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    // --- Additional v5 Settings Writers ---

    fun setNightLight(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Night Light", "setNightLight($enabled)") {
            val cdm = colorDisplayManager
            if (cdm != null) {
                cdm.setNightDisplayActivated(enabled)
            } else {
                Settings.Secure.putIntForUser(
                    cr,
                    AospDisplayColorContract.SECURE_NIGHT_DISPLAY_ACTIVATED,
                    if (enabled) 1 else 0,
                    currentUserId(),
                )
            }
        }

    fun setAutoRotate(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Auto-rotate", "setAutoRotate($enabled)") {
            Settings.System.putIntForUser(
                cr,
                Settings.System.ACCELEROMETER_ROTATION,
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setSmoothDisplay(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Smooth display", "setSmoothDisplay($enabled)") {
            Settings.System.putFloatForUser(
                cr,
                "peak_refresh_rate",
                if (enabled) 120f else 60f,
                currentUserId(),
            )
        }

    fun setLiftToCheck(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Lift to check phone", "setLiftToCheck($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                "doze_pulse_on_pick_up",
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setFontSizePercent(percent: Int): SettingsActionResult =
        runWrite("Couldn’t change Font size", "setFontSizePercent($percent)") {
            val scale = SettingsLogic.percentToFontScale(percent)
            Settings.System.putFloatForUser(cr, Settings.System.FONT_SCALE, scale, currentUserId())
        }

    /**
     * Applies Display size via `IWindowManager.setForcedDisplayDensityRatio` / `clearForcedDisplayDensityForUser`,
     * matching AOSP `DisplayDensityUtils.java:443-475` (`WRITE_SECURE_SETTINGS`).
     */
    fun setDisplaySizePercent(percent: Int): SettingsActionResult {
        val wm = WindowManagerGlobal.getWindowManagerService()
            ?: return SettingsActionResult.failed("Couldn’t change Display size", detail = "WindowManager unavailable")
        val userId = currentUserId()
        return runWrite("Couldn’t change Display size", "setDisplaySizePercent($percent)") {
            val p = percent.coerceIn(0, 100)
            if (p in 45..55) {
                wm.clearForcedDisplayDensityForUser(Display.DEFAULT_DISPLAY, userId)
            } else {
                // Map 0..100 to density ratio 0.85..1.30 around default 1.0 at 50%.
                val ratio = if (p < 50) {
                    0.85f + (p / 50f) * 0.15f
                } else {
                    1.0f + ((p - 50f) / 50f) * 0.30f
                }
                wm.setForcedDisplayDensityRatio(Display.DEFAULT_DISPLAY, ratio, userId)
            }
            true
        }
    }

    fun setBoldText(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Bold text", "setBoldText($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                "font_weight_adjustment",
                if (enabled) 300 else 0,
                currentUserId(),
            )
        }

    fun setHighContrastText(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change High contrast text", "setHighContrastText($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                "high_text_contrast_enabled",
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun resetDisplayTextSettings(): SettingsActionResult =
        runWrite("Couldn’t reset display settings", "resetDisplayTextSettings()") {
            val userId = currentUserId()
            val ok1 = Settings.System.putFloatForUser(cr, Settings.System.FONT_SCALE, 1.0f, userId)
            val ok2 = Settings.Secure.putIntForUser(cr, "font_weight_adjustment", 0, userId)
            val ok3 = Settings.Secure.putIntForUser(cr, "high_text_contrast_enabled", 0, userId)
            try {
                WindowManagerGlobal.getWindowManagerService()
                    ?.clearForcedDisplayDensityForUser(Display.DEFAULT_DISPLAY, userId)
            } catch (e: Throwable) {
                Log.w(TAG, "clearForcedDisplayDensityForUser failed during reset", e)
            }
            ok1 && ok2 && ok3
        }

    fun setDialPadTones(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Dial pad tones", "setDialPadTones($enabled)") {
            Settings.System.putIntForUser(
                cr,
                Settings.System.DTMF_TONE_WHEN_DIALING,
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setScreenLockSound(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Screen locking sound", "setScreenLockSound($enabled)") {
            Settings.System.putIntForUser(
                cr,
                "lockscreen_sounds_enabled",
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setChargingSounds(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Charging sounds", "setChargingSounds($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                "charging_sounds_enabled",
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setSensitiveNotifications(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Sensitive notifications", "setSensitiveNotifications($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                "lock_screen_allow_private_notifications",
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setAllowNotificationSnoozing(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Notification snoozing", "setAllowNotificationSnoozing($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                "show_notification_snooze",
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setNotificationDot(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Notification dot", "setNotificationDot($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                "notification_badging",
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setHideSilentNotifications(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Hide silent notifications", "setHideSilentNotifications($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                "notification_show_silent_icons",
                if (enabled) 0 else 1,
                currentUserId(),
            )
        }

    fun setFlashNotifications(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Flash notifications", "setFlashNotifications($enabled)") {
            Settings.System.putIntForUser(
                cr,
                "screen_flash_notification",
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setBatterySaver(enabled: Boolean): SettingsActionResult {
        val pmSvc = powerManager
            ?: return SettingsActionResult.failed("Couldn’t change Battery Saver", detail = "PowerManager unavailable")
        return runWrite("Couldn’t change Battery Saver", "PowerManager.setPowerSaveModeEnabled($enabled)") {
            pmSvc.setPowerSaveModeEnabled(enabled)
        }
    }

    fun setAdaptiveBattery(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Adaptive Battery", "setAdaptiveBattery($enabled)") {
            Settings.Global.putInt(cr, "adaptive_battery_management_enabled", if (enabled) 1 else 0)
        }

    fun setBatteryPercentage(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Battery percentage", "setBatteryPercentage($enabled)") {
            Settings.System.putIntForUser(
                cr,
                "status_bar_show_battery_percent",
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    /** AOSP `AutomaticStorageManagementSwitchPreferenceController.java:91-93`. */
    fun setStorageManagerEnabled(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Storage manager", "setStorageManagerEnabled($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                Settings.Secure.AUTOMATIC_STORAGE_MANAGER_ENABLED,
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setShowClipboardAccess(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Show clipboard access", "setShowClipboardAccess($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                "clipboard_show_access_notifications",
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setShowPasswords(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Show passwords", "setShowPasswords($enabled)") {
            Settings.System.putIntForUser(
                cr,
                Settings.System.TEXT_SHOW_PASSWORD,
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setLocationEnabled(enabled: Boolean): SettingsActionResult {
        val lm = locationManager
            ?: return SettingsActionResult.failed("Couldn’t change Location", detail = "LocationManager unavailable")
        return runWrite("Couldn’t change Location", "LocationManager.setLocationEnabledForUser($enabled)") {
            lm.setLocationEnabledForUser(enabled, UserHandle.of(currentUserId()))
            true
        }
    }

    fun setAutoSync(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Auto-sync", "ContentResolver.setMasterSyncAutomatically($enabled)") {
            ContentResolver.setMasterSyncAutomatically(enabled)
            true
        }

    fun setRemoveAnimations(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Remove animations", "setRemoveAnimations($enabled)") {
            val scale = if (enabled) 0f else 1f
            val ok1 = Settings.Global.putFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, scale)
            val ok2 = Settings.Global.putFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, scale)
            val ok3 = Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
            ok1 && ok2 && ok3
        }

    fun setPowerEndsCall(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Power button ends call", "setPowerEndsCall($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                Settings.Secure.INCALL_POWER_BUTTON_BEHAVIOR,
                if (enabled) 2 else 1,
                currentUserId(),
            )
        }

    fun setOneHandedMode(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change One-handed mode", "setOneHandedMode($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                "one_handed_mode_enabled",
                if (enabled) 1 else 0,
                currentUserId(),
            )
        }

    fun setQuickCamera(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Quickly open camera", "setQuickCamera($enabled)") {
            Settings.Secure.putIntForUser(
                cr,
                "camera_double_tap_power_gesture_disabled",
                if (enabled) 0 else 1,
                currentUserId(),
            )
        }

    fun setAutoTime(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Set time automatically", "setAutoTime($enabled)") {
            Settings.Global.putInt(cr, Settings.Global.AUTO_TIME, if (enabled) 1 else 0)
        }

    fun setAutoTimeZone(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change Set time zone automatically", "setAutoTimeZone($enabled)") {
            Settings.Global.putInt(cr, Settings.Global.AUTO_TIME_ZONE, if (enabled) 1 else 0)
        }

    /** AOSP `TimeFormatOptionsController.kt:54-71` (`null` = Automatic / locale default). */
    fun setUseLocaleDefaultTimeFormat(useLocaleDefault: Boolean): SettingsActionResult =
        runWrite("Couldn’t change time format", "setUseLocaleDefaultTimeFormat($useLocaleDefault)") {
            val value = if (useLocaleDefault) {
                null
            } else if (DateFormat.is24HourFormat(context)) {
                "24"
            } else {
                "12"
            }
            Settings.System.putStringForUser(cr, Settings.System.TIME_12_24, value, currentUserId())
        }

    fun setUse24Hour(enabled: Boolean): SettingsActionResult =
        runWrite("Couldn’t change 24-hour format", "setUse24Hour($enabled)") {
            Settings.System.putStringForUser(
                cr,
                Settings.System.TIME_12_24,
                if (enabled) "24" else "12",
                currentUserId(),
            )
        }

    fun setNfcEnabled(enabled: Boolean): SettingsActionResult {
        val adapter = try {
            NfcAdapter.getDefaultAdapter(context)
        } catch (e: Throwable) {
            Log.e(TAG, "NfcAdapter.getDefaultAdapter failed", e)
            return SettingsActionResult.failed("Couldn’t change NFC", e)
        } ?: return SettingsActionResult.failed("Couldn’t change NFC", detail = "NFC hardware unavailable")
        return runWrite("Couldn’t change NFC", "NfcAdapter.setEnabled($enabled)") {
            if (enabled) adapter.enable() else adapter.disable()
        }
    }

    fun launchAospAction(action: String): SettingsActionResult {
        val pinned = Intent(action)
            .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (canResolve(pinned)) {
            return startActivityResult("Couldn’t open settings", pinned)
        }
        return startActivityResult(
            "Couldn’t open settings",
            Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun launchAppDetails(packageName: String): SettingsActionResult = startActivityResult(
        "Couldn’t open app info",
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    fun launchMedicalInfo(): SettingsActionResult = startActivityResult(
        "Couldn’t open Medical information",
        Intent(ACTION_EDIT_MEDICAL_INFO)
            .setPackage(PKG_EMERGENCY_INFO)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    fun launchEmergencyContacts(): SettingsActionResult = startActivityResult(
        "Couldn’t open Emergency contacts",
        Intent(ACTION_EDIT_EMERGENCY_INFO)
            .setPackage(PKG_EMERGENCY_INFO)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    fun launchWirelessAlerts(): SettingsActionResult {
        val cbPkg = try {
            CellBroadcastUtils.getDefaultCellBroadcastReceiverPackageName(context)
        } catch (e: Throwable) {
            Log.w(TAG, "CellBroadcastUtils.getDefaultCellBroadcastReceiverPackageName failed", e)
            null
        }
        if (cbPkg.isNullOrBlank()) {
            return SettingsActionResult.failed(
                "Couldn’t open Wireless emergency alerts",
                detail = "cell broadcast receiver unavailable",
            )
        }
        return startActivityResult(
            "Couldn’t open Wireless emergency alerts",
            Intent(Intent.ACTION_MAIN)
                .setComponent(ComponentName(cbPkg, "com.android.cellbroadcastreceiver.CellBroadcastSettings"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun launchRegionalPreferences(): SettingsActionResult =
        launchAospAction(Settings.ACTION_REGIONAL_PREFERENCES_SETTINGS)

    // --- Internal Readers ---

    private fun readDisplaySizePercent(): Int {
        return try {
            val wm = WindowManagerGlobal.getWindowManagerService() ?: return 50
            val initial = wm.getInitialDisplayDensity(Display.DEFAULT_DISPLAY)
            val current = context.resources.displayMetrics.densityDpi
            if (initial <= 0 || current <= 0) return 50
            val ratio = current.toFloat() / initial.toFloat()
            when {
                ratio <= 1.0f -> (((ratio - 0.85f) / 0.15f) * 50f).roundToInt().coerceIn(0, 50)
                else -> (50f + ((ratio - 1.0f) / 0.30f) * 50f).roundToInt().coerceIn(50, 100)
            }
        } catch (_: Throwable) {
            50
        }
    }

    private fun readStreamPercent(stream: Int): Int {
        val am = audioManager ?: return 0
        val minIdx = try {
            am.getStreamMinVolume(stream)
        } catch (_: Throwable) {
            0
        }
        val maxIdx = am.getStreamMaxVolume(stream)
        val curIdx = am.getStreamVolume(stream)
        return SettingsLogic.volumeIndexToPercent(curIdx, minIdx, maxIdx)
    }

    @Suppress("DEPRECATION")
    private fun readFingerprintInfo(userId: Int): Pair<Boolean, Int> {
        val fm = fingerprintManager ?: return Pair(false, 0)
        return try {
            val hasHw = fm.isHardwareDetected
            val count = if (hasHw) fm.getEnrolledFingerprints(userId)?.size ?: 0 else 0
            Pair(hasHw, count)
        } catch (_: Throwable) {
            Pair(false, 0)
        }
    }

    private fun readCurrentUserName(): String? = try {
        userManager?.userName?.takeIf { it.isNotBlank() }
    } catch (e: Throwable) {
        Log.w(TAG, "UserManager.getUserName failed", e)
        null
    }

    @SuppressLint("MissingPermission")
    private fun readAboutState(emergencySummary: String?): AboutState {
        val deviceName = Settings.Global.getString(cr, Settings.Global.DEVICE_NAME)
            ?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: "VibeOS"
        val modelName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "VibeOS"
        val osVersion = SettingsLogic.formatOsVersion(
            vibeosVersion = SystemProperties.get(SettingsLogic.PROP_VIBEOS_VERSION, ""),
            incremental = Build.VERSION.INCREMENTAL,
        )
        val androidVersion = Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: "17"
        val phoneNumber = readOwnPhoneNumber()
        val patch = Build.VERSION.SECURITY_PATCH?.takeIf { it.isNotBlank() }.orEmpty()
        val buildNumber = Build.DISPLAY?.takeIf { it.isNotBlank() }.orEmpty()
        val software = if (patch.isNotEmpty()) "VibeOS, $patch" else "VibeOS"

        var totalGb = 128
        val storage = try {
            val stat = StatFs(Environment.getDataDirectory().path)
            totalGb = (stat.totalBytes / 1_000_000_000.0).roundToInt().coerceAtLeast(1)
            SettingsLogic.formatStorage(stat.availableBytes, stat.totalBytes)
        } catch (_: Throwable) {
            "Unknown"
        }

        val batterySticky = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
            null
        }
        val battery = if (batterySticky != null) {
            val level = batterySticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = batterySticky.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else null
            val status = batterySticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            SettingsLogic.formatBattery(pct, charging)
        } else {
            "Unknown"
        }

        return AboutState(
            deviceName = deviceName,
            modelName = modelName,
            osVersion = osVersion,
            phoneNumber = phoneNumber,
            androidVersion = androidVersion,
            securityPatch = patch,
            buildNumber = buildNumber,
            ipAddress = readLocalIpv4(),
            wifiMacAddress = "Randomized",
            uptime = SettingsLogic.formatUptime(SystemClock.elapsedRealtime()),
            totalStorageGb = totalGb,
            emergencySummary = emergencySummary ?: "Not available",
            softwareVersion = software,
            aboutRowSummary = deviceName,
            storageSummary = storage,
            batterySummary = battery,
            showProductionRows = true,
            canErasePhone = canErasePhone(),
        )
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun readOwnPhoneNumber(): String {
        val sm = subscriptionManager
        val tm = telephonyManager
        if (sm == null && tm == null) {
            Log.w(TAG, "Telephony services unavailable while reading own phone number")
            return "Unknown"
        }
        return try {
            val subs = sm?.activeSubscriptionInfoList.orEmpty()
            var hadError = false
            for (sub in subs) {
                val num = try {
                    sm?.getPhoneNumber(sub.subscriptionId)
                } catch (e: Throwable) {
                    Log.w(TAG, "SubscriptionManager.getPhoneNumber failed for subId=${sub.subscriptionId}", e)
                    hadError = true
                    null
                }
                if (!num.isNullOrBlank()) return num
            }
            val line1 = try {
                tm?.line1Number
            } catch (e: Throwable) {
                Log.w(TAG, "TelephonyManager.getLine1Number failed", e)
                hadError = true
                null
            }
            if (!line1.isNullOrBlank()) return line1
            if (hadError || sm == null) return "Unknown"
            if (subs.isNotEmpty()) return "Number not stored on SIM"
            "No SIM"
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to read own phone number", e)
            "Unknown"
        }
    }

    /**
     * Reads Hotspot & tethering summary matching AOSP `TetherPreferenceController.kt:99-108`
     * & `TetheredRepository.kt:62-69` (non-blocking `TetheringEventCallback` + `WifiManager.isWifiApEnabled`).
     */
    private fun readHotspotSummary(): String? {
        val disallowed = try {
            userManager?.hasUserRestriction(UserManager.DISALLOW_CONFIG_TETHERING) == true
        } catch (_: Throwable) {
            false
        }
        if (disallowed) return null
        val types = tetheredTypes
        val hotspotOn = (TetheringManager.TETHERING_WIFI in types) || try {
            wifiManager?.isWifiApEnabled == true
        } catch (e: Throwable) {
            Log.w(TAG, "WifiManager.isWifiApEnabled failed", e)
            false
        }
        val otherTetherOn = types.any { it != TetheringManager.TETHERING_WIFI }
        return SettingsLogic.formatHotspotSummary(hotspotOn = hotspotOn, otherTetheringOn = otherTetherOn)
    }

    /**
     * Reads Data Saver state matching AOSP `DataSaverBackend.java:73-75` & `DataSaverPreference.java:57-59`.
     */
    private fun readDataSaverSummary(): String = try {
        val restricted = NetworkPolicyManager.from(context).restrictBackground
        if (restricted) "On" else "Off"
    } catch (e: Throwable) {
        Log.w(TAG, "NetworkPolicyManager.getRestrictBackground failed", e)
        "Off"
    }

    /**
     * Reads active VPN state matching AOSP `VpnPreferenceController.java:93-209`.
     */
    private fun readVpnSummary(userId: Int): String? {
        val disallowed = try {
            userManager?.hasUserRestriction(UserManager.DISALLOW_CONFIG_VPN) == true
        } catch (_: Throwable) {
            false
        }
        if (disallowed) return null
        val vm = vpnManager ?: return "None"
        return try {
            val cfg = vm.getVpnConfig(userId)
            if (cfg != null) {
                if (cfg.legacy) {
                    val legacyInfo = vm.getLegacyVpnInfo(userId)
                    if (legacyInfo != null && legacyInfo.state == LegacyVpnInfo.STATE_CONNECTED) {
                        "Connected"
                    } else {
                        "None"
                    }
                } else {
                    VpnConfig.getVpnLabel(context, cfg.user)?.toString()?.takeIf { it.isNotBlank() }
                        ?: resolveAppLabel(cfg.user)
                        ?: "Connected"
                }
            } else {
                "None"
            }
        } catch (e: Throwable) {
            Log.w(TAG, "VpnManager.getVpnConfig failed", e)
            "None"
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun readInternetState(
        userId: Int,
        wifiScanning: Boolean,
        wifiError: String?,
        networkDeviceEntries: List<DeviceSettingsEntry> = emptyList(),
    ): InternetState {
        val wm = wifiManager
        val wifiEnabled = try {
            wm?.isWifiEnabled ?: false
        } catch (_: Throwable) {
            false
        }
        val connectedSsid = if (wifiEnabled) {
            try {
                wm?.connectionInfo?.ssid
                    ?.removeSurrounding("\"")
                    ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }

        val savedBySsidAndFamily = LinkedHashMap<Pair<String, String>, Int>()
        val savedBySsid = LinkedHashMap<String, Int>()
        if (wifiEnabled) {
            try {
                for (cfg in wm?.configuredNetworks.orEmpty()) {
                    val ssid = cfg.SSID?.removeSurrounding("\"")?.takeIf { it.isNotBlank() } ?: continue
                    if (cfg.networkId < 0) continue
                    val family = wifiConfigurationSecurityFamily(cfg)
                    savedBySsidAndFamily.putIfAbsent(ssid to family, cfg.networkId)
                    savedBySsid.putIfAbsent(ssid, cfg.networkId)
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to read configured Wi-Fi networks", e)
            }
        }

        val networks = if (wifiEnabled) {
            try {
                val typesBySsid = LinkedHashMap<String, LinkedHashSet<Int>>()
                val bestLevelBySsid = LinkedHashMap<String, Int>()
                for (sr in wm?.scanResults.orEmpty()) {
                    val ssid = sr.SSID?.takeIf { it.isNotBlank() } ?: continue
                    val types = typesBySsid.getOrPut(ssid) { LinkedHashSet() }
                    for (t in sr.securityTypes) {
                        types.add(t)
                    }
                    val prevLevel = bestLevelBySsid[ssid]
                    if (prevLevel == null || sr.level > prevLevel) {
                        bestLevelBySsid[ssid] = sr.level
                    }
                }
                val wpa3SaeSupported = runCatching { wm?.isWpa3SaeSupported == true }.getOrDefault(true)
                val enhancedOpenSupported =
                    runCatching { wm?.isEnhancedOpenSupported == true }.getOrDefault(true)
                val bestBySsid = LinkedHashMap<String, WifiNetworkEntry>()
                for ((ssid, typesSet) in typesBySsid) {
                    val typesList = typesSet.toList()
                    val authKind = WifiSecuritySupport.classify(
                        securityTypes = typesList,
                        wpa3SaeSupported = wpa3SaeSupported,
                        enhancedOpenSupported = enhancedOpenSupported,
                    )
                    val family = WifiSecuritySupport.securityFamily(authKind)
                    val savedId = savedBySsidAndFamily[ssid to family]
                    val secured = WifiSecuritySupport.requiresPassword(authKind) ||
                        WifiSecuritySupport.isEnterprise(authKind)
                    bestBySsid[ssid] = WifiNetworkEntry(
                        ssid = ssid,
                        secured = secured,
                        connected = ssid == connectedSsid,
                        saved = savedId != null,
                        levelDbm = bestLevelBySsid[ssid] ?: -100,
                        securityTypes = typesList,
                        savedNetworkId = savedId,
                    )
                }
                if (connectedSsid != null && connectedSsid !in bestBySsid) {
                    val connectedSavedId = savedBySsid[connectedSsid]
                    bestBySsid[connectedSsid] = WifiNetworkEntry(
                        ssid = connectedSsid,
                        secured = true,
                        connected = true,
                        saved = connectedSavedId != null,
                        levelDbm = 0,
                        savedNetworkId = connectedSavedId,
                    )
                }
                bestBySsid.values.sortedWith(
                    compareByDescending<WifiNetworkEntry> { it.connected }
                        .thenByDescending { it.saved }
                        .thenByDescending { it.levelDbm }
                        .thenBy { it.ssid.lowercase() },
                )
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to read Wi-Fi scan results", e)
                emptyList()
            }
        } else {
            emptyList()
        }

        val mobileDataEnabled = try {
            telephonyManager?.isDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER)
                ?: false
        } catch (_: Throwable) {
            false
        }
        val simSummary = readSimSummary()
        val hasEsimManager = canResolve(Intent(EuiccManager.ACTION_MANAGE_EMBEDDED_SUBSCRIPTIONS))

        val privateDnsMode = Settings.Global.getString(cr, "private_dns_mode")
        val privateDnsSpec = Settings.Global.getString(cr, "private_dns_specifier")
        val privateDnsSummary = SettingsLogic.privateDnsLabel(privateDnsMode, privateDnsSpec)

        return InternetState(
            wifiEnabled = wifiEnabled,
            connectedSsid = connectedSsid,
            wifiNetworks = networks,
            savedNetworkCount = savedBySsid.size,
            wifiScanning = wifiScanning,
            mobileDataEnabled = mobileDataEnabled,
            simSummary = simSummary,
            carrierDetail = simSummary,
            hotspotSummary = readHotspotSummary(),
            dataSaverSummary = readDataSaverSummary(),
            vpnSummary = readVpnSummary(userId),
            privateDnsSummary = privateDnsSummary,
            // AOSP AdaptiveConnectivityPreferenceController.java:46-47 disables by default (config_show_adaptive_connectivity=false).
            adaptiveConnectivitySummary = null,
            hasEsimManager = hasEsimManager,
            networkDeviceEntries = networkDeviceEntries,
            wifiError = wifiError,
            showProductionMobileRows = true,
        )
    }

    @SuppressLint("MissingPermission")
    private fun readSimSummary(): String {
        val sm = subscriptionManager
        if (sm == null) {
            Log.w(TAG, "SubscriptionManager unavailable while reading SIM summary")
            return "Unknown"
        }
        return try {
            val subs = sm.activeSubscriptionInfoList.orEmpty()
            if (subs.isEmpty()) {
                "No SIM"
            } else {
                subs.joinToString(" · ") { sub ->
                    val name = sub.carrierName?.toString()?.takeIf { it.isNotBlank() }
                        ?: sub.displayName?.toString()?.takeIf { it.isNotBlank() }
                        ?: "SIM ${sub.simSlotIndex + 1}"
                    if (sub.isEmbedded) "$name (eSIM)" else name
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to read SIM summary", e)
            "Unknown"
        }
    }

    @SuppressLint("MissingPermission")
    private fun classifyBluetoothDevice(device: BluetoothDevice): BluetoothDeviceEntry.DeviceKind {
        val btClass = try {
            device.bluetoothClass
        } catch (_: Throwable) {
            null
        } ?: return BluetoothDeviceEntry.DeviceKind.GENERIC
        return when (btClass.deviceClass) {
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER -> BluetoothDeviceEntry.DeviceKind.HEADPHONES
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE -> BluetoothDeviceEntry.DeviceKind.CAR
            BluetoothClass.Device.WEARABLE_WRIST_WATCH -> BluetoothDeviceEntry.DeviceKind.WATCH
            else -> when (btClass.majorDeviceClass) {
                BluetoothClass.Device.Major.AUDIO_VIDEO -> BluetoothDeviceEntry.DeviceKind.HEADPHONES
                BluetoothClass.Device.Major.WEARABLE -> BluetoothDeviceEntry.DeviceKind.WATCH
                else -> BluetoothDeviceEntry.DeviceKind.GENERIC
            }
        }
    }

    /** AOSP `WifiDisplayPreferenceController.java:78-97` & `WifiDisplaySettings.java:253-257`. */
    private fun readCastSummary(): String? {
        val available = displayManager != null &&
            pm.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT) &&
            context.getSystemService(Context.WIFI_P2P_SERVICE) != null
        if (!available) return null
        val router = mediaRouter ?: return "Not connected"
        return try {
            val count = router.routeCount
            for (i in 0 until count) {
                val route = router.getRouteAt(i)
                if (route.matchesTypes(MediaRouter.ROUTE_TYPE_REMOTE_DISPLAY) &&
                    route.isSelected &&
                    !route.isConnecting
                ) {
                    val status = route.status?.toString()?.takeIf { it.isNotBlank() }
                    return status ?: "Connected"
                }
            }
            "Not connected"
        } catch (e: Throwable) {
            Log.w(TAG, "MediaRouter remote display query failed", e)
            "Not connected"
        }
    }

    /** AOSP `PrintSettingPreferenceController.java:86, 140-186`. */
    private fun readPrintingSummary(userId: Int): String? {
        val hasPrinting = pm.hasSystemFeature(PackageManager.FEATURE_PRINTING)
        val disallowed = try {
            userManager?.hasUserRestriction(UserManager.DISALLOW_PRINTING) == true
        } catch (_: Throwable) {
            false
        }
        if (!hasPrinting || disallowed) return null
        val pmSvc = printManager ?: return "Off"
        return try {
            val globalPm = pmSvc.getGlobalPrintManagerForUser(userId)
            val activeJobs = globalPm.printJobs.count { job ->
                when (job.info.state) {
                    PrintJobInfo.STATE_QUEUED,
                    PrintJobInfo.STATE_STARTED,
                    PrintJobInfo.STATE_BLOCKED,
                    PrintJobInfo.STATE_FAILED -> true
                    else -> false
                }
            }
            val enabledServices = globalPm.getPrintServices(PrintManager.ENABLED_SERVICES).orEmpty().size
            SettingsLogic.formatPrintingSummary(activeJobs, enabledServices)
        } catch (e: Throwable) {
            Log.w(TAG, "PrintManager query failed", e)
            "Off"
        }
    }

    /** AOSP `NearbySharePreferenceController.kt:47-64` (`Settings.Secure.NEARBY_SHARING_COMPONENT`). */
    private fun readQuickShare(userId: Int): Pair<String?, String?> {
        val raw = Settings.Secure.getStringForUser(cr, "nearby_sharing_component", userId)
            ?.takeIf { it.isNotBlank() } ?: return Pair(null, null)
        val comp = ComponentName.unflattenFromString(raw) ?: return Pair(null, null)
        val resolved = try {
            pm.resolveActivity(Intent().setComponent(comp), PackageManager.MATCH_DEFAULT_ONLY)
        } catch (_: Throwable) {
            null
        } ?: return Pair(null, null)
        val label = resolved.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: "On"
        return Pair(label, raw)
    }

    @SuppressLint("MissingPermission")
    private fun readBluetoothState(userId: Int): BluetoothState {
        val castSummary = readCastSummary()
        val printingSummary = readPrintingSummary(userId)
        val (quickShareSummary, quickShareComponent) = readQuickShare(userId)
        val nfcAdapter = try {
            NfcAdapter.getDefaultAdapter(context)
        } catch (_: Throwable) {
            null
        }
        val hasNfc = nfcAdapter != null || pm.hasSystemFeature(PackageManager.FEATURE_NFC)
        val nfcEnabled = try {
            nfcAdapter?.isEnabled == true
        } catch (_: Throwable) {
            false
        }
        val usbState = developerBackend.readUsbPreferencesState()
        val usbSummary = if (usbState.connected) usbState.currentFunction.label else null
        val adapter = bluetoothAdapter ?: return BluetoothState(
            enabled = false,
            discovering = false,
            pairedDevices = emptyList(),
            availableDevices = emptyList(),
            nfcEnabled = nfcEnabled,
            hasNfcHardware = hasNfc,
            castSummary = castSummary,
            printingSummary = printingSummary,
            quickShareSummary = quickShareSummary,
            quickShareComponent = quickShareComponent,
            usbSummary = usbSummary,
        )
        val enabled = try {
            adapter.isEnabled
        } catch (_: Throwable) {
            false
        }
        if (!enabled) {
            return BluetoothState(
                enabled = false,
                discovering = false,
                pairedDevices = emptyList(),
                availableDevices = emptyList(),
                nfcEnabled = nfcEnabled,
                hasNfcHardware = hasNfc,
                castSummary = castSummary,
                printingSummary = printingSummary,
                quickShareSummary = quickShareSummary,
                quickShareComponent = quickShareComponent,
                usbSummary = usbSummary,
            )
        }

        val paired = try {
            adapter.bondedDevices.orEmpty().map { dev ->
                val name = dev.name?.takeIf { it.isNotBlank() } ?: dev.address
                val connected = try {
                    dev.isConnected
                } catch (_: Throwable) {
                    false
                }
                val battery = if (connected) {
                    try {
                        dev.batteryLevel
                    } catch (_: Throwable) {
                        BluetoothDevice.BATTERY_LEVEL_UNKNOWN
                    }
                } else {
                    BluetoothDevice.BATTERY_LEVEL_UNKNOWN
                }
                BluetoothDeviceEntry(
                    address = dev.address,
                    name = name,
                    paired = true,
                    connected = connected,
                    subtitle = SettingsLogic.formatBluetoothDeviceSubtitle(connected, battery),
                    kind = classifyBluetoothDevice(dev),
                )
            }.sortedWith(
                compareByDescending<BluetoothDeviceEntry> { it.connected }
                    .thenBy { it.name.lowercase() },
            )
        } catch (_: Throwable) {
            emptyList()
        }
        val pairedAddresses = paired.map { it.address }.toSet()
        val available = discoveredBluetooth.values
            .filterNot { it.address in pairedAddresses }
            .sortedBy { it.name.lowercase() }
        val discovering = try {
            adapter.isDiscovering
        } catch (_: Throwable) {
            false
        }
        return BluetoothState(
            enabled = true,
            discovering = discovering,
            pairedDevices = paired,
            availableDevices = available,
            nfcEnabled = nfcEnabled,
            hasNfcHardware = hasNfc,
            castSummary = castSummary,
            printingSummary = printingSummary,
            quickShareSummary = quickShareSummary,
            quickShareComponent = quickShareComponent,
            usbSummary = usbSummary,
        )
    }

    /**
     * Dynamically discovers device-provided hardware settings activities using the standard
     * [DeviceHardwareSettingsContract.ACTION_DEVICE_HARDWARE_SETTINGS] intent, modeled on
     * AOSP SettingsLib `TileUtils` (`TileUtils.java:149-225`, `MATCH_SYSTEM_ONLY | GET_META_DATA`).
     */
    fun queryDeviceSettingsEntries(): List<DeviceSettingsEntry> {
        if (!isAdminUser()) return emptyList()
        val intent = Intent(DeviceHardwareSettingsContract.ACTION_DEVICE_HARDWARE_SETTINGS)
        val matches = runCatching {
            pm.queryIntentActivities(
                intent,
                PackageManager.GET_META_DATA or PackageManager.MATCH_SYSTEM_ONLY,
            )
        }.getOrDefault(emptyList())
        val entries = matches.mapNotNull { info ->
            val act = info.activityInfo ?: return@mapNotNull null
            if (!act.enabled) return@mapNotNull null
            val meta = act.metaData
            val appRes = runCatching { pm.getResourcesForApplication(act.applicationInfo) }.getOrNull()
            fun readMetaString(key: String): String? {
                if (meta == null || !meta.containsKey(key)) return null
                val resId = meta.getInt(key, 0)
                if (resId != 0 && appRes != null) {
                    return runCatching { appRes.getString(resId) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                }
                return meta.getString(key)?.trim()?.takeIf { it.isNotEmpty() }
            }
            val title = readMetaString(DeviceHardwareSettingsContract.META_TITLE)
                ?: runCatching { info.loadLabel(pm)?.toString()?.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            val summary = readMetaString(DeviceHardwareSettingsContract.META_SUMMARY)
            val category = readMetaString(DeviceHardwareSettingsContract.META_CATEGORY)
                ?: DeviceHardwareSettingsContract.CATEGORY_HARDWARE
            val order = meta?.getInt(
                DeviceHardwareSettingsContract.META_ORDER,
                DeviceHardwareSettingsContract.DEFAULT_ORDER,
            ) ?: DeviceHardwareSettingsContract.DEFAULT_ORDER
            DeviceSettingsEntry(
                packageName = act.packageName,
                className = act.name,
                title = title,
                summary = summary,
                category = category,
                order = order,
            )
        }
        return DeviceHardwareSettingsContract.sortEntries(entries)
    }

    private fun readCredentialProviderSummary(userId: Int): String {
        val primaryRaw = Settings.Secure.getStringForUser(
            cr,
            AospSettingsTargets.SECURE_CREDENTIAL_SERVICE_PRIMARY,
            userId,
        )
        val enabledRaw = Settings.Secure.getStringForUser(
            cr,
            AospSettingsTargets.SECURE_CREDENTIAL_SERVICE,
            userId,
        )
        val enabledPkgs = AospSettingsTargets.parseCredentialProviderPackages(enabledRaw)
        val primaryPkg = AospSettingsTargets.parsePrimaryCredentialProviderPackage(primaryRaw)
            ?: enabledPkgs.firstOrNull()
        val primaryLabel = primaryPkg?.let { resolveAppLabel(it) }
        val totalCount = (enabledPkgs + listOfNotNull(primaryPkg)).distinct().size
        return AospSettingsTargets.credentialProviderSummary(primaryLabel, totalCount)
    }

    private fun readRingtoneTitle(type: Int): String = try {
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, type)
        if (uri == null) {
            "None"
        } else {
            RingtoneManager.getRingtone(context, uri)?.getTitle(context)?.takeIf { it.isNotBlank() }
                ?: "Default"
        }
    } catch (_: Throwable) {
        "Default"
    }

    private fun queryLaunchableApps(): List<AppEntry> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(launcherIntent, 0)
        } catch (_: Throwable) {
            emptyList()
        }
        return resolved
            .mapNotNull { ri ->
                val ai = ri.activityInfo ?: return@mapNotNull null
                val pkg = ai.packageName ?: return@mapNotNull null
                val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                val uid = ai.applicationInfo?.uid ?: -1
                AppEntry(packageName = pkg, label = label, subtitle = pkg, uid = uid)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    private fun readAppsStateInternal(entries: List<AppEntry>, screenTimeValue: String): AppsState {
        val unusedCount = appsBackend.loadUnusedAppsCount()
        return AppsState(
            recentApps = entries.take(4),
            totalInstalledCount = entries.size,
            defaultAppsSummary = "Phone, messages, browser",
            screenTimeSummary = "$screenTimeValue today",
            unusedAppsSummary = AppsSettingsLogic.formatUnusedAppsSummary(unusedCount),
            specialAccessSummary = "Manage special app access",
        )
    }

    private fun readTodayScreenTimeValue(): String {
        val usm = usageStatsManager ?: return SettingsLogic.formatScreenTimeDuration(0L)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val startMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = System.currentTimeMillis()
        if (endMs <= startMs) return SettingsLogic.formatScreenTimeDuration(0L)
        val fgMs = try {
            queryDayScreenTime(usm, startMs, endMs).first
        } catch (e: Throwable) {
            Log.w(TAG, "UsageStatsManager today screen time query failed", e)
            0L
        }
        return SettingsLogic.formatScreenTimeDuration(fgMs)
    }

    private fun readEmergencyInfoSummary(userName: String?): String? {
        val hasEmergencyInfo = canResolve(
            Intent(ACTION_EDIT_EMERGENCY_INFO).setPackage(PKG_EMERGENCY_INFO),
        )
        val hasMedicalInfo = canResolve(
            Intent(ACTION_EDIT_MEDICAL_INFO).setPackage(PKG_EMERGENCY_INFO),
        )
        return if (hasMedicalInfo || hasEmergencyInfo) {
            if (!userName.isNullOrBlank()) "Info & contacts for $userName" else "Manage emergency info"
        } else {
            null
        }
    }

    private fun readNotificationsState(
        userId: Int,
        apps: List<AppEntry>,
        dndSummaries: DndOverviewSummaries,
    ): NotificationsState {
        val sensitive = Settings.Secure.getIntForUser(
            cr,
            "lock_screen_allow_private_notifications",
            1,
            userId,
        ) != 0
        val snooze = Settings.Secure.getIntForUser(cr, "show_notification_snooze", 1, userId) != 0
        val dot = Settings.Secure.getIntForUser(cr, "notification_badging", 1, userId) != 0
        val hideSilent = Settings.Secure.getIntForUser(cr, "notification_show_silent_icons", 1, userId) == 0
        val flash = Settings.System.getIntForUser(cr, "screen_flash_notification", 0, userId) != 0
        val bubbles = notificationsBackend.isBubblesGloballyEnabled(userId)
        val (convoSummary, lockSummary, loadedApps) = notificationsBackend.loadNotificationsOverview(userId)
        val allApps = loadedApps.ifEmpty { apps }
        val enabledCount = allApps.count { it.notificationsEnabled }
        return NotificationsState(
            appNotificationCountSummary = if (allApps.isNotEmpty()) {
                "On for $enabledCount of ${allApps.size} apps"
            } else {
                "Manage app notifications"
            },
            conversationsSummary = convoSummary,
            bubblesSummary = if (bubbles) "On" else "Off",
            lockScreenSummary = lockSummary,
            sensitiveOnLockScreen = sensitive,
            allowSnoozing = snooze,
            notificationDot = dot,
            hideSilentInStatusBar = hideSilent,
            flashNotifications = flash,
            dndPeopleSummary = dndSummaries.peopleSummary,
            dndAppsSummary = dndSummaries.appsSummary,
            dndAlarmsSummary = dndSummaries.alarmsSummary,
            dndSchedulesSummary = dndSummaries.schedulesSummary,
            dndDurationSummary = dndSummaries.durationSummary,
            dndDisplayOptionsSummary = dndSummaries.displayOptionsSummary,
            appList = allApps,
        )
    }

    private fun readBatteryState(
        userId: Int,
        powerSaveMode: Boolean,
    ): BatteryState {
        val sticky = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
            null
        }
        val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else 0
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val adaptive = Settings.Global.getInt(cr, "adaptive_battery_management_enabled", 1) != 0
        val showPct = Settings.System.getIntForUser(cr, "status_bar_show_battery_percent", 1, userId) != 0
        val caption = when {
            status == BatteryManager.BATTERY_STATUS_FULL -> "Fully charged"
            charging -> "Charging"
            else -> "Not charging"
        }
        val saverState = systemBackend.loadBatterySaver()
        val saverSub = SystemSettingsLogic.formatBatterySaverScheduleSummary(
            saverState.scheduleMode,
            saverState.triggerLevelPercent,
        )
        val (appUsage, sysUsage) = systemBackend.loadBatteryUsageEntries()
        val appEntries = appUsage.map {
            BatteryUsageEntry(
                name = it.name,
                percent = it.percent,
                packageName = it.packageName,
                uid = it.uid,
            )
        }
        val sysEntries = sysUsage.map {
            BatteryUsageEntry(
                name = it.name,
                percent = it.percent,
                packageName = null,
                uid = -1,
            )
        }
        val usageSummary = if (appEntries.isNotEmpty()) {
            val top = appEntries.first()
            "${top.name} (${top.percent}%)"
        } else {
            "View battery usage by app"
        }
        return BatteryState(
            percent = pct,
            charging = charging,
            caption = caption,
            usageSummary = usageSummary,
            usageCaption = caption,
            batterySaverOn = powerSaveMode,
            batterySaverSubtitle = saverSub,
            adaptiveBatteryOn = adaptive,
            showPercentageInStatusBar = showPct,
            adaptiveChargingOn = false,
            adaptiveChargingSubtitle = "Finish charging just before you wake up",
            showAdaptiveChargingRow = false,
            usageEntries = appEntries,
            systemUsageEntries = sysEntries,
        )
    }

    private fun readStorageState(userId: Int): StorageState {
        val overview = systemBackend.loadStorageOverview()
        val cats = overview.categories.map { cat ->
            StorageCategoryEntry(
                name = cat.title,
                gigabytes = cat.gigabytes,
                alpha = cat.alpha,
                key = cat.key,
                sizeLabel = cat.formattedSize,
            )
        }
        return StorageState(
            usedGb = overview.usedGb,
            totalGb = overview.totalGb,
            freeGb = overview.freeGb,
            usedPercent = overview.usedPercent,
            categories = cats,
            trashSummary = overview.trashSummary,
            freeUpSpaceSummary = if (overview.canLaunchManageStorage) {
                "Open storage cleanup"
            } else {
                "Review trash and largest apps"
            },
            storageManagerOn = overview.storageManagerOn,
            showStorageManagerRow = overview.showStorageManagerRow,
        )
    }

    private fun readSecurityState(
        userId: Int,
        deviceSecure: Boolean,
        lockKind: SecuritySettingsLogic.ScreenLockKind,
        hasFp: Boolean,
        fpCount: Int,
        securityPatch: String,
        systemUpdateSummary: String,
    ): SecurityState {
        val showClipboard = Settings.Secure.getIntForUser(
            cr,
            "clipboard_show_access_notifications",
            1,
            userId,
        ) != 0
        val showPasswords = Settings.System.getIntForUser(
            cr,
            Settings.System.TEXT_SHOW_PASSWORD,
            0,
            userId,
        ) != 0
        val unlockSummary = SecuritySettingsLogic.formatDeviceUnlockSummary(
            lockKind = if (deviceSecure && !lockKind.isSecure) {
                SecuritySettingsLogic.ScreenLockKind.PIN
            } else {
                lockKind
            },
            hasFingerprintHardware = hasFp,
            enrolledFingerprints = fpCount,
        )
        return SecurityState(
            summaryTitle = if (deviceSecure) "Protected" else "Unprotected",
            summaryCaption = if (securityPatch.isNotEmpty()) {
                "Security update: $securityPatch"
            } else {
                "Device unlock & privacy controls"
            },
            deviceUnlockSummary = unlockSummary,
            // AOSP has no Find My Device (GMS-only).
            findMyDeviceSummary = null,
            appSecuritySummary = "Manage security settings",
            systemUpdatesSummary = securityPatch.ifEmpty { systemUpdateSummary },
            // SensorPrivacyManager requires OBSERVE/MANAGE_SENSOR_PRIVACY (internal|role|installer).
            cameraAccessOn = true,
            micAccessOn = true,
            showSensorPrivacyToggles = false,
            showClipboardAccessOn = showClipboard,
            showPasswordsOn = showPasswords,
        )
    }

    private fun readLocationStateInternal(): LocationState {
        val enabled = try {
            locationManager?.isLocationEnabled == true
        } catch (_: Throwable) {
            false
        }
        val showSys = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.LOCATION_SHOW_SYSTEM_OPS,
            0,
            currentUserId(),
        ) == 1
        val recent = systemBackend.loadLocationRecentAccess(showSystem = showSys).entries
        val recentPairs = recent.take(3).map { it.label to it.timeSummary }
        val recentSummary = when {
            !enabled -> "Off"
            recent.isNotEmpty() -> "On · ${recent.first().label}"
            else -> "On"
        }
        return LocationState(
            enabled = enabled,
            recentSummary = recentSummary,
            recentApps = recentPairs,
            recentAppEntries = recent,
            permissionsSummary = "Manage app location permissions",
            servicesSummary = "Wi-Fi and Bluetooth scanning",
        )
    }

    /**
     * Reads Safety & emergency state matching:
     * - `EmergencyGestureEntrypointPreferenceController.java:91-96` (`Settings.Secure.EMERGENCY_GESTURE_ENABLED`)
     * - `EmergencyInfoPreferenceController.java:56-111` (`com.android.emergency`)
     * - `EmergencyBroadcastPreferenceController.java:79-139` (`cellbroadcasts-app`)
     * GMS-only rows (ELS, Crisis alerts, Car crash detection, Safety check) are hidden in production.
     */
    private fun readSafetyState(userId: Int, userName: String?): SafetyState {
        val sosState = developerBackend.readEmergencySosState()
        val emergencySosSummary = DeveloperSettingsLogic.emergencySosSummary(
            gestureEnabled = sosState.gestureEnabled,
            activeNumber = sosState.activeEmergencyNumber,
        )

        val hasEmergencyInfo = canResolve(
            Intent(ACTION_EDIT_EMERGENCY_INFO).setPackage(PKG_EMERGENCY_INFO),
        )
        val hasMedicalInfo = canResolve(
            Intent(ACTION_EDIT_MEDICAL_INFO).setPackage(PKG_EMERGENCY_INFO),
        )
        val infoSummary = if (hasEmergencyInfo) {
            if (!userName.isNullOrBlank()) "Info & contacts for $userName" else "Manage emergency info"
        } else {
            null
        }
        val medicalSummary = if (hasMedicalInfo) infoSummary else null

        val wirelessAlertsSummary = readWirelessAlertsSummary()

        return SafetyState(
            emergencySosSummary = emergencySosSummary,
            medicalInfoSummary = medicalSummary,
            emergencyContactsSummary = infoSummary,
            emergencyLocationOn = false,
            showEmergencyLocationRow = false,
            crisisAlertsOn = false,
            showCrisisAlertsRow = false,
            wirelessAlertsSummary = wirelessAlertsSummary,
            crashDetectionOn = false,
            showCrashDetectionRow = false,
            safetyCheckSummary = null,
        )
    }

    /** AOSP `EmergencyBroadcastPreferenceController.java:79-139`. */
    private fun readWirelessAlertsSummary(): String? {
        if (!isAdminUser()) return null
        val disallowed = try {
            userManager?.hasUserRestriction(UserManager.DISALLOW_CONFIG_CELL_BROADCASTS) == true
        } catch (_: Throwable) {
            false
        }
        if (disallowed) return null
        val appLinksEnabled = try {
            val res = context.resources
            res.getBoolean(com.android.internal.R.bool.config_cellBroadcastAppLinks) &&
                !res.getBoolean(com.android.internal.R.bool.config_disable_all_cb_messages)
        } catch (_: Throwable) {
            false
        }
        if (!appLinksEnabled) return null
        val cbPkg = try {
            CellBroadcastUtils.getDefaultCellBroadcastReceiverPackageName(context)
        } catch (_: Throwable) {
            null
        }
        if (cbPkg.isNullOrBlank()) return null
        return try {
            val bundle = cr.call(
                "cellbroadcasts-app",
                Telephony.CellBroadcasts.CALL_METHOD_GET_PREFERENCE,
                "enable_alerts_master_toggle",
                null,
            )
            if (bundle != null && bundle.containsKey("enable_alerts_master_toggle")) {
                if (bundle.getBoolean("enable_alerts_master_toggle", true)) "On" else "Off"
            } else {
                "On"
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Error calling cellbroadcasts-app", e)
            "Manage alerts"
        }
    }

    @SuppressLint("MissingPermission")
    private fun readPasswordsState(userId: Int, credSummary: String): PasswordsState {
        val autofillRaw = Settings.Secure.getStringForUser(cr, "autofill_service", userId)
        val autofillPkg = autofillRaw?.substringBefore('/')?.takeIf { it.isNotBlank() }
        val autofillLabel = autofillPkg?.let { resolveAppLabel(it) } ?: "None"
        val accounts = try {
            accountManager?.accounts.orEmpty().map { acc -> acc.type to acc.name }
        } catch (_: Throwable) {
            emptyList()
        }
        val autoSync = try {
            ContentResolver.getMasterSyncAutomatically()
        } catch (_: Throwable) {
            true
        }
        return PasswordsState(
            passwordManagerSummary = credSummary,
            autofillServiceName = autofillLabel,
            accounts = accounts,
            autoSyncOn = autoSync,
        )
    }

    /**
     * Reads real screen time & 7-day chart from `UsageStatsManager` (`PACKAGE_USAGE_STATS`,
     * citing AOSP `RecentAppStatsMixin.java:183-189`) and real Bedtime mode from `DndBackendRepository`
     * (`AutomaticZenRule.TYPE_BEDTIME`).
     */
    private fun readWellbeingState(dndSummaries: DndOverviewSummaries): WellbeingState {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        // Sunday..Saturday week matching the mockup chart labels S M T W T F S.
        val daysSinceSunday = if (today.dayOfWeek == DayOfWeek.SUNDAY) 0 else today.dayOfWeek.value
        val weekStartDate = today.minusDays(daysSinceSunday.toLong())
        val labels = listOf("S", "M", "T", "W", "T", "F", "S")
        val nowMs = System.currentTimeMillis()

        val dailyMs = MutableList<Long?>(7) { idx ->
            val date = weekStartDate.plusDays(idx.toLong())
            if (date.isAfter(today)) null else 0L
        }
        var todayUnlocks = 0

        val usm = usageStatsManager
        if (usm != null) {
            try {
                for (idx in 0 until 7) {
                    val date = weekStartDate.plusDays(idx.toLong())
                    if (date.isAfter(today)) continue
                    val startMs = date.atStartOfDay(zone).toInstant().toEpochMilli()
                    val endMs = if (date == today) {
                        nowMs
                    } else {
                        date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    }
                    if (endMs <= startMs) continue
                    val (fgMs, unlocks) = queryDayScreenTime(usm, startMs, endMs)
                    dailyMs[idx] = fgMs
                    if (date == today) {
                        todayUnlocks = unlocks
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "UsageStatsManager screen time query failed", e)
            }
        }

        val barHeights = SettingsLogic.scaleWellbeingBarHeights(dailyMs)
        val weekEntries = labels.indices.map { idx ->
            val date = weekStartDate.plusDays(idx.toLong())
            WellbeingDayEntry(
                label = labels[idx],
                barHeightDp = barHeights[idx],
                today = date == today,
            )
        }
        val todayMs = dailyMs[daysSinceSunday] ?: 0L
        return WellbeingState(
            screenTimeValue = SettingsLogic.formatScreenTimeDuration(todayMs),
            screenTimeCaption = SettingsLogic.formatScreenTimeCaption(todayUnlocks),
            week = weekEntries,
            bedtimeSummary = dndSummaries.bedtimeSummary,
            bedtimeRuleId = dndSummaries.bedtimeRuleId,
            showIconInAppList = false,
            showGmsWellbeingRows = false,
        )
    }

    private fun queryDayScreenTime(
        usm: UsageStatsManager,
        startMs: Long,
        endMs: Long,
    ): Pair<Long, Int> {
        // Matches AOSP RecentAppStatsMixin.java:183-189 (UsageStatsManager.queryUsageStats).
        var totalFgMs = 0L
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startMs, endMs).orEmpty()
        for (s in stats) {
            if (s.lastTimeUsed >= startMs) {
                totalFgMs += s.totalTimeInForeground
            }
        }
        var unlocks = 0
        val events = usm.queryEvents(startMs, endMs)
        if (events != null) {
            val ev = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(ev)
                if (ev.eventType == UsageEvents.Event.KEYGUARD_HIDDEN) {
                    unlocks++
                }
            }
        }
        return Pair(totalFgMs.coerceAtLeast(0L), unlocks)
    }

    /**
     * Reads Accessibility state matching:
     * - `AccessibilitySettings.java:277-305, 368-436` (`AccessibilityManager` + `ENABLED_ACCESSIBILITY_SERVICES`)
     * - `AccessibilityHearingAidPreferenceController.java:132-171` & `HearingAidHelper.java:64-102`
     * - `LiveCaptionPreferenceController.java:41-68`
     */
    @SuppressLint("MissingPermission")
    private fun readAccessibilityState(userId: Int): AccessibilityState {
        val animScale = Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val powerEnds = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.INCALL_POWER_BUTTON_BEHAVIOR,
            1,
            userId,
        ) == 2
        val mono = Settings.System.getIntForUser(cr, "master_mono", 0, userId) != 0

        val enabledSet = Settings.Secure.getStringForUser(
            cr,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            userId,
        ).orEmpty()
            .split(':')
            .mapNotNull { ComponentName.unflattenFromString(it.trim()) }
            .toSet()

        val installed: List<AccessibilityServiceInfo> = try {
            accessibilityManager?.installedAccessibilityServiceList.orEmpty()
        } catch (e: Throwable) {
            Log.w(TAG, "AccessibilityManager.getInstalledAccessibilityServiceList failed", e)
            emptyList()
        }

        var talkBackSummary: String? = null
        var talkBackComponentId: String? = null
        var selectToSpeakSummary: String? = null
        var selectToSpeakComponentId: String? = null
        var switchAccessSummary: String? = null
        var switchAccessComponentId: String? = null
        val otherServices = mutableListOf<AccessibilityServiceEntry>()

        for (svc in installed) {
            val comp = svc.componentName ?: continue
            val enabled = comp in enabledSet
            val stateWord = if (enabled) "On" else "Off"
            val label = svc.resolveInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
                ?: comp.className.substringAfterLast('.')
            val clsLower = comp.className.lowercase()
            when {
                "talkback" in clsLower -> {
                    talkBackSummary = stateWord
                    talkBackComponentId = comp.flattenToString()
                }
                "selecttospeak" in clsLower -> {
                    selectToSpeakSummary = stateWord
                    selectToSpeakComponentId = comp.flattenToString()
                }
                "switchaccess" in clsLower -> {
                    switchAccessSummary = stateWord
                    switchAccessComponentId = comp.flattenToString()
                }
                else -> otherServices.add(
                    AccessibilityServiceEntry(
                        id = comp.flattenToString(),
                        label = label,
                        summary = stateWord,
                    ),
                )
            }
        }

        val liveCaptionPkg = try {
            pm.systemCaptionsServicePackageName?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
        val showLiveCaption = liveCaptionPkg != null && canResolve(
            Intent("com.android.settings.action.live_caption").setPackage(liveCaptionPkg),
        )
        val liveCaptionOn = if (showLiveCaption) {
            try {
                captioningManager?.isSystemAudioCaptioningEnabled == true
            } catch (_: Throwable) {
                false
            }
        } else {
            false
        }

        val hearingAidsSupported =
            SystemProperties.getBoolean("bluetooth.profile.asha.central.enabled", false) ||
                SystemProperties.getBoolean("bluetooth.profile.hap.client.enabled", false)
        val hearingAidsSummary = if (hearingAidsSupported) {
            val connected = try {
                val adapter = bluetoothAdapter
                adapter != null && adapter.isEnabled && (
                    adapter.getProfileConnectionState(BluetoothProfile.HEARING_AID) ==
                        BluetoothProfile.STATE_CONNECTED ||
                        adapter.getProfileConnectionState(BluetoothProfile.HAP_CLIENT) ==
                        BluetoothProfile.STATE_CONNECTED
                    )
            } catch (_: Throwable) {
                false
            }
            if (connected) "Connected" else "Set up and manage hearing aids"
        } else {
            null
        }

        return AccessibilityState(
            talkBackSummary = talkBackSummary,
            talkBackComponentId = talkBackComponentId,
            selectToSpeakSummary = selectToSpeakSummary,
            selectToSpeakComponentId = selectToSpeakComponentId,
            switchAccessSummary = switchAccessSummary,
            switchAccessComponentId = switchAccessComponentId,
            installedServices = otherServices.sortedBy { it.label.lowercase() },
            removeAnimationsOn = animScale == 0f,
            powerEndsCallOn = powerEnds,
            liveCaptionOn = liveCaptionOn,
            showLiveCaptionRow = showLiveCaption,
            hearingAidsSummary = hearingAidsSummary,
            audioAdjustmentSummary = if (mono) "Mono on" else "Mono off",
            showExtendedNativeRows = true,
        )
    }

    /**
     * Reads real wallpaper status from `WallpaperManager`.
     * VibeOS Launcher (`WorkspaceSpec.kt:38-40`) and Lockscreen (`VibeLockscreen.kt:238-424`)
     * have fixed palette/icons/grid/clock/shortcuts with no user settings, so non-configurable
     * rows are hidden in production (`showConfigurableStyleRows = false`, summaries = `null`).
     */
    private fun readWallpaperStateInternal(): WallpaperState {
        val summary = try {
            val wm = WallpaperManager.getInstance(context)
            val liveInfo = wm.wallpaperInfo
            when {
                liveInfo != null ->
                    liveInfo.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: "Live wallpaper"
                wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM) <= 0 -> "Solid black"
                else -> "Custom wallpaper"
            }
        } catch (e: Throwable) {
            Log.w(TAG, "WallpaperManager query failed", e)
            "Solid black"
        }
        return WallpaperState(
            wallpaperSummary = summary,
            selectedSwatchIndex = 0,
            themedIconsOn = true,
            appGridSummary = null,
            lockClockSummary = null,
            lockShortcutsSummary = null,
            swipeUnlockOn = true,
            showConfigurableStyleRows = false,
        )
    }

    private fun readGesturesState(
        userId: Int,
        tapToCheckOn: Boolean,
        liftToCheckOn: Boolean,
    ): GesturesState {
        val quickCamera = Settings.Secure.getIntForUser(
            cr,
            "camera_double_tap_power_gesture_disabled",
            0,
            userId,
        ) == 0
        val oneHanded = Settings.Secure.getIntForUser(cr, "one_handed_mode_enabled", 0, userId) != 0
        val navMode = Settings.Secure.getIntForUser(cr, "navigation_mode", 2, userId)
        val defaultLongPress = try {
            context.resources.getInteger(com.android.internal.R.integer.config_longPressOnPowerBehavior)
        } catch (_: Throwable) {
            1
        }
        val powerLongPress = Settings.Global.getInt(
            cr,
            Settings.Global.POWER_BUTTON_LONG_PRESS,
            defaultLongPress,
        )
        return GesturesState(
            flipToSilenceOn = false,
            showFlipToSilenceRow = false,
            liftToCheckOn = liftToCheckOn,
            tapToCheckOn = tapToCheckOn,
            quickCameraOn = quickCamera,
            oneHandedModeOn = oneHanded,
            quickTapOn = false,
            showQuickTapRow = false,
            navigationModeLabel = SettingsLogic.navigationModeLabel(navMode),
            powerButtonHoldLabel = SettingsLogic.formatPowerButtonLongPress(powerLongPress),
        )
    }

    /**
     * Reads Languages, Speech, and AOSP 17 Regional preferences matching:
     * - `DefaultVoiceInputPreferenceController.java:62-63`, `VoiceInputHelper.java:105`
     * - `TtsPreferenceController.java:37-42`, `TextToSpeechSettings.java:20`
     * - `TemperatureUnitPreferenceController.java:56-66`
     * - `FirstDayOfWeekPreferenceController.java:56-65`
     * - `NumberingSystemController.java:51-68`
     */
    private fun readLanguagesState(userId: Int): LanguagesState {
        val list = LocaleList.getDefault()
        val entries = mutableListOf<LanguageEntry>()
        for (i in 0 until list.size()) {
            val loc = list.get(i)
            val name = loc.getDisplayLanguage(loc).replaceFirstChar { it.titlecase(loc) }
            val region = loc.getDisplayCountry(loc)
            entries.add(LanguageEntry(name = name, region = region))
        }
        if (entries.isEmpty()) {
            entries.add(LanguageEntry("English", "United States"))
        }

        // Voice input
        val recognizers = try {
            pm.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        } catch (_: Throwable) {
            emptyList()
        }
        val voiceInputSummary = if (recognizers.isNotEmpty()) {
            val raw = Settings.Secure.getStringForUser(cr, Settings.Secure.VOICE_RECOGNITION_SERVICE, userId)
            val comp = raw?.let { ComponentName.unflattenFromString(it) }
            val match = recognizers.firstOrNull { ri ->
                comp != null &&
                    ri.serviceInfo?.packageName == comp.packageName &&
                    ri.serviceInfo?.name == comp.className
            }
            match?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
                ?: comp?.packageName?.let { resolveAppLabel(it) }
                ?: "None"
        } else {
            null
        }

        // Text-to-speech
        val ttsEngines = try {
            pm.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0)
        } catch (_: Throwable) {
            emptyList()
        }
        val ttsSummary = if (ttsEngines.isNotEmpty()) {
            val synthPkg = Settings.Secure.getStringForUser(cr, Settings.Secure.TTS_DEFAULT_SYNTH, userId)
            val engineLabel = synthPkg?.takeIf { it.isNotBlank() }?.let { resolveAppLabel(it) }
                ?: ttsEngines.firstOrNull()?.loadLabel(pm)?.toString()
            val rate = Settings.Secure.getIntForUser(cr, Settings.Secure.TTS_DEFAULT_RATE, 100, userId)
            SettingsLogic.formatTtsSummary(engineLabel, rate)
        } else {
            null
        }

        // Regional preferences (Settings.System.LOCALE_PREFERENCES + LocalePreferences)
        val record = Settings.System.getStringForUser(cr, Settings.System.LOCALE_PREFERENCES, userId)
            ?.takeIf { it.isNotBlank() }
        val prefLocale = record?.let { Locale.forLanguageTag(it) }
        val tempCode = try {
            if (prefLocale != null) {
                LocalePreferences.getTemperatureUnit(prefLocale, false)
            } else {
                LocalePreferences.getTemperatureUnit(false)
            }
        } catch (_: Throwable) {
            ""
        }
        val firstDayCode = try {
            if (prefLocale != null) {
                LocalePreferences.getFirstDayOfWeek(prefLocale, false)
            } else {
                LocalePreferences.getFirstDayOfWeek(false)
            }
        } catch (_: Throwable) {
            ""
        }

        // Numbers format: only shown when an active locale specifies an explicit `nu` Unicode extension,
        // matching AOSP `NumberingSystemController.java:51-68`.
        val primaryLocale = if (list.size() > 0) list.get(0) else Locale.getDefault()
        val nuExt = primaryLocale.getUnicodeLocaleType("nu")
            ?: prefLocale?.getUnicodeLocaleType("nu")
        val numbersFormat = if (!nuExt.isNullOrBlank()) {
            try {
                NumberingSystem.getInstanceByName(nuExt)?.description ?: nuExt
            } catch (_: Throwable) {
                nuExt
            }
        } else {
            null
        }

        return LanguagesState(
            systemLanguages = entries,
            voiceInputSummary = voiceInputSummary,
            ttsSummary = ttsSummary,
            temperatureUnit = SettingsLogic.formatTemperatureUnit(tempCode),
            firstDayOfWeek = SettingsLogic.formatFirstDayOfWeek(firstDayCode),
            numbersFormat = numbersFormat,
        )
    }

    private fun readDateTimeState(userId: Int): DateTimeState {
        val autoTime = Settings.Global.getInt(cr, Settings.Global.AUTO_TIME, 1) != 0
        val autoTz = Settings.Global.getInt(cr, Settings.Global.AUTO_TIME_ZONE, 1) != 0
        val timeFmt = Settings.System.getStringForUser(cr, Settings.System.TIME_12_24, userId)
        val localeDefault = timeFmt.isNullOrBlank()
        val use24 = if (localeDefault) {
            try {
                DateFormat.is24HourFormat(context)
            } catch (_: Throwable) {
                false
            }
        } else {
            timeFmt == "24"
        }
        val tz = TimeZone.getDefault()
        val offsetMin = tz.rawOffset / 60_000
        val sign = if (offsetMin >= 0) "+" else "−"
        val absMin = kotlin.math.abs(offsetMin)
        val offsetStr = "GMT%s%02d:%02d".format(sign, absMin / 60, absMin % 60)
        val displayName = try {
            ZoneId.systemDefault().getDisplayName(TextStyle.FULL, Locale.getDefault())
        } catch (_: Throwable) {
            tz.displayName
        }
        val city = tz.id.substringAfterLast('/').replace('_', ' ')
        return DateTimeState(
            autoTimeOn = autoTime,
            autoTimeZoneOn = autoTz,
            timeZoneSubtitle = "$offsetStr $displayName",
            timeZoneCity = city,
            localeDefaultOn = localeDefault,
            use24HourOn = use24,
        )
    }

    /**
     * Reads System summaries matching:
     * - `BackupSettingsHelper.java:90-96, 191, 218-235` (`IBackupManager`)
     * - `MultiUserPreferenceController.java:34-44` (`UserManager.supportsMultipleUsers()` + `QUERY_USERS`)
     * - `VibeOSUpdater` (`UpdaterActivity.kt:70-75` version properties)
     */
    private fun readSystemState(userId: Int, userName: String?): SystemState {
        val backupSummary = try {
            val bm = ServiceManager.getService(Context.BACKUP_SERVICE)?.let {
                IBackupManager.Stub.asInterface(it)
            }
            if (bm == null || !bm.isBackupServiceActive(userId)) {
                "Off"
            } else if (!bm.isBackupEnabled) {
                "Off"
            } else {
                val transport = bm.currentTransport
                val dest = transport?.let { bm.getDestinationString(it) }
                dest?.takeIf { it.isNotBlank() } ?: "On"
            }
        } catch (e: Throwable) {
            Log.e(TAG, "IBackupManager query failed", e)
            "Unavailable"
        }

        val multipleUsersSummary = if (UserHandle.MU_ENABLED && UserManager.supportsMultipleUsers()) {
            if (!userName.isNullOrBlank()) "Signed in as $userName" else "Signed in as owner"
        } else {
            null
        }

        val systemUpdateSummary = SettingsLogic.formatSystemUpdateSummary(
            vibeosVersion = SystemProperties.get(SettingsLogic.PROP_VIBEOS_VERSION, ""),
            incremental = Build.VERSION.INCREMENTAL,
        )

        return SystemState(
            backupSummary = backupSummary,
            multipleUsersSummary = multipleUsersSummary,
            systemUpdateSummary = systemUpdateSummary,
            developerOptionsEnabled = developerBackend.isDeveloperOptionsEnabled(),
        )
    }

    private fun readAccountBannerState(passwords: PasswordsState, userName: String?): AccountBannerState {
        val first = passwords.accounts.firstOrNull()
        return if (first != null) {
            val initial = first.second.firstOrNull()?.uppercaseChar()?.toString() ?: "A"
            AccountBannerState(
                initial = initial,
                title = first.second,
                subtitle = first.first,
            )
        } else {
            val displayTitle = userName ?: "This device"
            AccountBannerState(
                initial = displayTitle.firstOrNull()?.uppercaseChar()?.toString() ?: "V",
                title = displayTitle,
                subtitle = "No account configured",
            )
        }
    }

    private fun readLocalIpv4(): String = try {
        val ifaces = NetworkInterface.getNetworkInterfaces()
        var found: String? = null
        while (ifaces != null && ifaces.hasMoreElements() && found == null) {
            val nif = ifaces.nextElement()
            if (!nif.isUp || nif.isLoopback) continue
            val addrs = nif.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    found = addr.hostAddress
                    break
                }
            }
        }
        found ?: "Unavailable"
    } catch (_: Throwable) {
        "Unavailable"
    }

    private fun resolveAppLabel(pkg: String): String? = try {
        val info = pm.getApplicationInfo(pkg, 0)
        pm.getApplicationLabel(info)?.toString()?.takeIf { it.isNotBlank() }
    } catch (_: PackageManager.NameNotFoundException) {
        null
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

    private fun startActivityResult(actionLabel: String, intent: Intent): SettingsActionResult = try {
        context.startActivity(intent)
        SettingsActionResult.Ok
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "No activity for intent $intent", e)
        SettingsActionResult.failed(actionLabel, detail = "activity not found")
    } catch (e: SecurityException) {
        Log.w(TAG, "Permission denied starting $intent", e)
        SettingsActionResult.failed(actionLabel, e)
    } catch (e: Throwable) {
        Log.e(TAG, "Failed to start $intent", e)
        SettingsActionResult.failed(actionLabel, e)
    }

    companion object {
        private const val TAG = "SettingsRepository"
        private const val PKG_EMERGENCY_INFO = "com.android.emergency"
        private const val ACTION_EDIT_EMERGENCY_INFO = "android.settings.EDIT_EMERGENCY_INFO"
        private const val ACTION_EDIT_MEDICAL_INFO = "android.emergency.EDIT_MEDICAL_INFO"
    }
}
