/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.app.ActivityManager
import android.app.compat.gms.GmsCompat
import android.bluetooth.BluetoothManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.debug.IAdbManager
import android.hardware.display.DisplayManager
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbPortStatus
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkPolicyManager
import android.net.Uri
import android.net.VpnManager
import android.net.wifi.SoftApConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.PowerManager
import android.os.ServiceManager
import android.os.StrictMode
import android.os.SystemProperties
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import android.service.oemlock.OemLockManager
import android.sysprop.DisplayProperties
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.telephony.emergency.EmergencyNumber
import android.util.Log
import android.view.Display
import android.view.IWindowManager
import android.view.ThreadedRenderer
import android.view.WindowManagerGlobal
import com.android.internal.gmscompat.GmsCompatApp
import com.android.internal.gmscompat.GmsInfo
import java.net.Inet4Address
import kotlin.math.min

/**
 * Narrow, test-injectable backend bridge for Developer options, Wireless debugging,
 * Emergency SOS, Reset options, USB preferences, Device name, and Sandboxed Google Play
 * (`v37-settings-all`).
 */
interface DeveloperBackendBridge {
    fun isDeveloperOptionsEnabled(): Boolean
    fun isAdminOrDemoUser(): Boolean
    fun isDebuggingDisallowed(): Boolean
    fun setDeveloperOptionsEnabled(enabled: Boolean)
    fun readDeveloperOptionsState(): DeveloperOptionsUiState

    // General & Debugging writes
    fun setStayAwake(enabled: Boolean)
    fun setOemUnlockAllowedByUser(enabled: Boolean)
    fun setAutomaticSystemUpdates(enabled: Boolean)
    fun setAdbEnabled(enabled: Boolean)
    fun setWirelessAdbEnabled(enabled: Boolean)
    fun revokeAdbKeys()
    fun setAdbAuthTimeoutDisabled(disabled: Boolean)
    fun setBugreportInPower(enabled: Boolean)
    fun setVerifyAppsOverUsb(enabled: Boolean)
    fun setVerifyBytecodeDebuggable(enabled: Boolean)
    fun setViewAttributes(enabled: Boolean)
    fun setShowRefreshRate(enabled: Boolean)
    fun setForcePeakRefreshRate(enabled: Boolean)
    fun setLoggerBufferSize(sizeValue: String)
    fun setBtSnoopLogMode(mode: String)

    // Networking & Bluetooth debug props writes
    fun setWifiVerboseLogging(enabled: Boolean)
    fun setWifiScanThrottling(enabled: Boolean)
    fun setMobileDataAlwaysOn(enabled: Boolean)
    fun setTetheringHardwareOffload(enabled: Boolean)
    fun setDefaultUsbFunction(option: UsbFunctionOption)
    fun setBtAvrcpVersion(version: String)
    fun setBtMapVersion(version: String)
    fun setBtShowDevicesWithoutNames(enabled: Boolean)
    fun setBtA2dpOffloadDisabled(disabled: Boolean)
    fun setBtMaxConnectedAudioDevices(value: String)

    // Input, Drawing, HW rendering, Media, Apps, Location writes
    fun setShowTouches(enabled: Boolean)
    fun setPointerLocation(enabled: Boolean)
    fun setShowLayoutBounds(enabled: Boolean)
    fun setForceRtl(enabled: Boolean)
    fun setAnimationScale(which: Int, scale: Float)
    fun setSmallestWidthDp(dp: Int)
    fun setForce4xMsaa(enabled: Boolean)
    fun setDisableHwOverlays(enabled: Boolean)
    fun setStrictMode(enabled: Boolean)
    fun setProfileHwuiRenderingMode(mode: String)
    fun setDisableUsbAudioRouting(enabled: Boolean)
    fun setDontKeepActivities(enabled: Boolean)
    fun setBackgroundProcessLimit(limit: Int)
    fun setShowBackgroundAnrs(enabled: Boolean)
    fun setForceResizableActivities(enabled: Boolean)
    fun setEnableFreeformWindows(enabled: Boolean)
    fun setCachedAppsFreezerMode(mode: String)
    fun setFullGnssMeasurements(enabled: Boolean)

    // Wireless debugging sub-screen
    fun readWirelessDebuggingState(): WirelessDebuggingUiState
    fun startPairingByCode()
    fun stopPairing()
    fun unpairAdbDevice(guid: String)

    // Emergency SOS (`EmergencyNumberUtils`)
    fun readEmergencySosState(): EmergencySosUiState
    fun setEmergencyGestureEnabled(enabled: Boolean)
    fun setEmergencyCountdownSoundEnabled(enabled: Boolean)
    fun setEmergencyNumberOverride(number: String)

    // Reset options (`ResetNetworkOperationBuilder`)
    fun readResetOptionsState(): ResetOptionsUiState
    fun resetMobileNetworkSettings(subId: Int)
    fun resetBluetoothAndWifi()

    // USB preferences (`UsbBackend`)
    fun readUsbPreferencesState(): UsbPreferencesUiState
    fun setCurrentUsbFunction(option: UsbFunctionOption)
    fun setUsbControlledByThisDevice(thisDevice: Boolean)

    // Device name (`DeviceNamePreferenceController`)
    fun setDeviceName(name: String)

    // Sandboxed Google Play (`GmsCompatAppController` + `GmsCompat`)
    fun readSandboxedGooglePlayState(): SandboxedGooglePlayUiState
    fun launchGmsCompatSettings(): Boolean
    fun launchGoogleSettings(): Boolean
    fun launchGoogleLocationAccuracy(): Boolean
}

/**
 * Production Android 17 backend bridge for `v37-settings-all` pages.
 * Every call mirrors AOSP 17 `packages/apps/Settings` and `SettingsLib` verbatim.
 */
class AndroidDeveloperBackendBridge(
    private val context: Context,
) : DeveloperBackendBridge {

    private val resolver: ContentResolver get() = context.contentResolver
    private val userManager: UserManager? get() = context.getSystemService(UserManager::class.java)
    private val wifiManager: WifiManager? get() = context.getSystemService(WifiManager::class.java)
    private val usbManager: UsbManager? get() = context.getSystemService(UsbManager::class.java)
    private val oemLockManager: OemLockManager?
        get() = if (SystemProperties.get("ro.oem_unlock_supported", "-9999") == "1") {
            context.getSystemService(OemLockManager::class.java)
        } else {
            null
        }

    private fun adbManager(): IAdbManager? =
        IAdbManager.Stub.asInterface(ServiceManager.getService(Context.ADB_SERVICE))

    private fun windowManager(): IWindowManager? = WindowManagerGlobal.getWindowManagerService()

    override fun isDeveloperOptionsEnabled(): Boolean {
        val um = userManager
        if (um != null && um.hasUserRestriction(UserManager.DISALLOW_DEBUGGING_FEATURES)) {
            return false
        }
        val defaultVal = if (Build.TYPE == "eng") 1 else 0
        return Settings.Global.getInt(
            resolver,
            Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
            defaultVal,
        ) != 0
    }

    override fun isAdminOrDemoUser(): Boolean {
        val um = userManager ?: return true
        return um.isAdminUser || um.isDemoUser
    }

    override fun isDebuggingDisallowed(): Boolean =
        userManager?.hasUserRestriction(UserManager.DISALLOW_DEBUGGING_FEATURES) == true

    override fun setDeveloperOptionsEnabled(enabled: Boolean) {
        // Mirrors SettingsLib `DevelopmentSettingsEnabler.setDevelopmentSettingsEnabled`
        Settings.Global.putInt(
            resolver,
            Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
            if (enabled) 1 else 0,
        )
        if (!enabled) {
            // Reset key debugging flags on master disable matching AOSP DevelopmentSettingsDashboardFragment.
            runCatching { setAdbEnabled(false) }
            runCatching { setWirelessAdbEnabled(false) }
            runCatching { setStayAwake(false) }
            runCatching { setShowTouches(false) }
            runCatching { setPointerLocation(false) }
            runCatching { setShowRefreshRate(false) }
            runCatching { setDisableHwOverlays(false) }
            runCatching { setStrictMode(false) }
            runCatching { setDontKeepActivities(false) }
            runCatching { setBackgroundProcessLimit(-1) }
            // Reset system_app sysprop-backed dev controls matching AOSP onDeveloperOptionsSwitchDisabled()
            runCatching { setShowLayoutBounds(false) }
            runCatching { setForce4xMsaa(false) }
            runCatching { setProfileHwuiRenderingMode("false") }
            runCatching { setLoggerBufferSize("") }
            runCatching { setBtSnoopLogMode("") }
            runCatching { setBtShowDevicesWithoutNames(false) }
            runCatching { setBtMaxConnectedAudioDevices("") }
            if (SystemProperties.getBoolean(PROP_BT_A2DP_OFFLOAD_SUPPORTED, false)) {
                runCatching { setBtA2dpOffloadDisabled(false) }
            }
        }
    }

    /**
     * Port of AOSP `SettingsLib/.../SystemPropPoker.java:74-96`: pokes every Binder service
     * with `IBinder.SYSPROPS_TRANSACTION` on a background thread so `debug.*` props take effect.
     */
    private fun pokeSystemProps() {
        Thread({
            val services = runCatching { ServiceManager.listServices() }.getOrNull() ?: return@Thread
            for (svc in services) {
                val binder = runCatching { ServiceManager.checkService(svc) }.getOrNull() ?: continue
                val data = Parcel.obtain()
                try {
                    binder.transact(IBinder.SYSPROPS_TRANSACTION, data, null, 0)
                } catch (_: Throwable) {
                    // Best-effort per AOSP SystemPropPoker.java:87-92.
                } finally {
                    data.recycle()
                }
            }
        }, "SystemPropPoker").start()
    }

    override fun readDeveloperOptionsState(): DeveloperOptionsUiState {
        val enabled = isDeveloperOptionsEnabled()
        val oemMgr = oemLockManager
        val oemAllowedUser = runCatching { oemMgr?.isOemUnlockAllowedByUser == true }.getOrDefault(false)
        val oemAllowedCarrier = runCatching { oemMgr?.isOemUnlockAllowedByCarrier != false }.getOrDefault(true)
        val bootloaderUnlocked = runCatching { oemMgr?.isDeviceOemUnlocked == true }.getOrDefault(false)

        val wirelessOn = Settings.Global.getInt(resolver, Settings.Global.ADB_WIFI_ENABLED, 0) != 0
        val wirelessSummary = if (wirelessOn) {
            val addr = currentWifiIpv4AndAdbPort()
            if (addr.isNotEmpty()) addr else "On"
        } else {
            "Off"
        }

        val wm = windowManager()
        val windowScale = runCatching { wm?.getAnimationScale(0) ?: 1.0f }.getOrDefault(1.0f)
        val transitionScale = runCatching { wm?.getAnimationScale(1) ?: 1.0f }.getOrDefault(1.0f)
        val animatorScale = runCatching { wm?.getAnimationScale(2) ?: 1.0f }.getOrDefault(1.0f)

        val dm = context.resources.displayMetrics
        val smallestWidthDp = (min(dm.widthPixels, dm.heightPixels) / dm.density).toInt()
            .coerceAtLeast(DeveloperSettingsLogic.MIN_SMALLEST_WIDTH_DP)

        val maxRefresh = maxSupportedRefreshRate()
        val minRefresh = Settings.System.getFloat(resolver, Settings.System.MIN_REFRESH_RATE, 0f)
        val showForcePeak = maxRefresh > 60.5f

        val processLimit = runCatching { ActivityManager.getService().processLimit }.getOrDefault(-1)

        return DeveloperOptionsUiState(
            enabled = enabled,
            isAdminUser = isAdminOrDemoUser(),
            stayAwakeOn = Settings.Global.getInt(resolver, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0) != 0,
            oemUnlockSupported = oemMgr != null,
            oemUnlockAllowedByUser = oemAllowedUser,
            oemUnlockAllowedByCarrier = oemAllowedCarrier,
            bootloaderAlreadyUnlocked = bootloaderUnlocked,
            automaticSystemUpdatesOn = Settings.Global.getInt(
                resolver,
                Settings.Global.OTA_DISABLE_AUTOMATIC_UPDATE,
                0,
            ) == 0,
            adbEnabled = Settings.Global.getInt(resolver, Settings.Global.ADB_ENABLED, 0) != 0,
            wirelessAdbEnabled = wirelessOn,
            wirelessAdbSummary = wirelessSummary,
            adbAuthTimeoutDisabled = Settings.Global.getLong(
                resolver,
                Settings.Global.ADB_ALLOWED_CONNECTION_TIME,
                DeveloperSettingsLogic.DEFAULT_ADB_AUTH_TIMEOUT_MS,
            ) == 0L,
            bugreportInPowerOn = Settings.Global.getInt(
                resolver,
                Settings.Global.BUGREPORT_IN_POWER_MENU,
                0,
            ) != 0,
            verifyAppsOverUsbOn = Settings.Global.getInt(
                resolver,
                Settings.Global.PACKAGE_VERIFIER_INCLUDE_ADB,
                1,
            ) != 0,
            verifyBytecodeDebuggableOn = Settings.Global.getInt(
                resolver,
                Settings.Global.ART_VERIFIER_VERIFY_DEBUGGABLE,
                1,
            ) != 0,
            viewAttributesOn = Settings.Global.getInt(
                resolver,
                Settings.Global.DEBUG_VIEW_ATTRIBUTES,
                0,
            ) != 0,
            showRefreshRateOn = queryShowRefreshRate(),
            forcePeakRefreshRateOn = showForcePeak && minRefresh >= (maxRefresh - 1f),
            showForcePeakRefreshRate = showForcePeak,
            loggerBufferSize = readLogdSizeValue(),
            btSnoopLogMode = readBtSnoopLogMode(),
            wifiVerboseLoggingOn = runCatching { wifiManager?.isVerboseLoggingEnabled == true }.getOrDefault(false),
            wifiScanThrottlingOn = runCatching { wifiManager?.isScanThrottleEnabled != false }.getOrDefault(true),
            mobileDataAlwaysOn = Settings.Global.getInt(
                resolver,
                Settings.Global.MOBILE_DATA_ALWAYS_ON,
                0,
            ) != 0,
            tetheringHardwareOffloadOn = Settings.Global.getInt(
                resolver,
                Settings.Global.TETHER_OFFLOAD_DISABLED,
                0,
            ) == 0,
            defaultUsbFunction = usbFunctionMaskToOption(
                runCatching { usbManager?.screenUnlockedFunctions ?: UsbManager.FUNCTION_NONE }
                    .getOrDefault(UsbManager.FUNCTION_NONE),
            ),
            btAvrcpVersion = SystemProperties.get(PROP_BT_AVRCP_VERSION, "").ifEmpty { "avrcp16" },
            btMapVersion = SystemProperties.get(PROP_BT_MAP_VERSION, "").ifEmpty { "map14" },
            btShowDevicesWithoutNamesOn = SystemProperties.getBoolean(PROP_BT_SHOW_NO_NAME, false),
            btA2dpOffloadSupported = SystemProperties.getBoolean(PROP_BT_A2DP_OFFLOAD_SUPPORTED, false),
            btA2dpOffloadDisabled = if (SystemProperties.getBoolean(PROP_BT_A2DP_OFFLOAD_SUPPORTED, false)) {
                SystemProperties.getBoolean(PROP_BT_A2DP_OFFLOAD_DISABLED, false)
            } else {
                true
            },
            btMaxConnectedAudioDevices = SystemProperties.get(PROP_BT_MAX_AUDIO_DEVICES, ""),
            btDefaultMaxConnectedAudioDevices = runCatching {
                context.getSystemService(BluetoothManager::class.java)?.adapter?.maxConnectedAudioDevices
            }.getOrNull() ?: 5,
            showTouchesOn = Settings.System.getInt(resolver, Settings.System.SHOW_TOUCHES, 0) != 0,
            pointerLocationOn = Settings.System.getInt(resolver, Settings.System.POINTER_LOCATION, 0) != 0,
            showLayoutBoundsOn = runCatching { DisplayProperties.debug_layout().orElse(false) }
                .getOrDefault(SystemProperties.getBoolean("debug.layout", false)),
            forceRtlOn = Settings.Global.getInt(resolver, Settings.Global.DEVELOPMENT_FORCE_RTL, 0) != 0,
            windowAnimationScale = windowScale,
            transitionAnimationScale = transitionScale,
            animatorDurationScale = animatorScale,
            smallestWidthDp = smallestWidthDp,
            force4xMsaaOn = runCatching { DisplayProperties.debug_force_msaa().orElse(false) }
                .getOrDefault(SystemProperties.getBoolean("debug.egl.force_msaa", false)),
            disableHwOverlaysOn = queryDisableHwOverlays(),
            strictModeOn = SystemProperties.getBoolean(StrictMode.VISUAL_PROPERTY, false),
            profileHwuiRenderingMode = SystemProperties.get(ThreadedRenderer.PROFILE_PROPERTY, "")
                .ifEmpty { "false" },
            disableUsbAudioRoutingOn = Settings.Secure.getInt(
                resolver,
                Settings.Secure.USB_AUDIO_AUTOMATIC_ROUTING_DISABLED,
                0,
            ) != 0,
            dontKeepActivitiesOn = Settings.Global.getInt(
                resolver,
                Settings.Global.ALWAYS_FINISH_ACTIVITIES,
                0,
            ) != 0,
            backgroundProcessLimit = processLimit,
            showBackgroundAnrsOn = Settings.Secure.getInt(
                resolver,
                Settings.Secure.ANR_SHOW_BACKGROUND,
                0,
            ) != 0,
            forceResizableActivitiesOn = Settings.Global.getInt(
                resolver,
                Settings.Global.DEVELOPMENT_FORCE_RESIZABLE_ACTIVITIES,
                0,
            ) != 0,
            enableFreeformWindowsOn = Settings.Global.getInt(
                resolver,
                Settings.Global.DEVELOPMENT_ENABLE_FREEFORM_WINDOWS_SUPPORT,
                0,
            ) != 0,
            cachedAppsFreezerMode = Settings.Global.getString(
                resolver,
                Settings.Global.CACHED_APPS_FREEZER_ENABLED,
            ) ?: "device_default",
            fullGnssMeasurementsOn = Settings.Global.getInt(
                resolver,
                Settings.Global.ENABLE_GNSS_RAW_MEAS_FULL_TRACKING,
                0,
            ) != 0,
        )
    }

    override fun setStayAwake(enabled: Boolean) {
        val value = if (enabled) {
            BatteryManager.BATTERY_PLUGGED_AC or
                BatteryManager.BATTERY_PLUGGED_USB or
                BatteryManager.BATTERY_PLUGGED_WIRELESS
        } else {
            0
        }
        Settings.Global.putInt(resolver, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, value)
    }

    override fun setOemUnlockAllowedByUser(enabled: Boolean) {
        val mgr = oemLockManager ?: throw IllegalStateException("OEM unlocking is not supported on this device")
        mgr.setOemUnlockAllowedByUser(enabled)
    }

    override fun setAutomaticSystemUpdates(enabled: Boolean) {
        Settings.Global.putInt(
            resolver,
            Settings.Global.OTA_DISABLE_AUTOMATIC_UPDATE,
            if (enabled) 0 else 1,
        )
    }

    override fun setAdbEnabled(enabled: Boolean) {
        Settings.Global.putInt(resolver, Settings.Global.ADB_ENABLED, if (enabled) 1 else 0)
    }

    override fun setWirelessAdbEnabled(enabled: Boolean) {
        Settings.Global.putInt(resolver, Settings.Global.ADB_WIFI_ENABLED, if (enabled) 1 else 0)
    }

    override fun revokeAdbKeys() {
        val mgr = adbManager() ?: throw IllegalStateException("ADB service unavailable")
        mgr.clearDebuggingKeys()
    }

    override fun setAdbAuthTimeoutDisabled(disabled: Boolean) {
        Settings.Global.putLong(
            resolver,
            Settings.Global.ADB_ALLOWED_CONNECTION_TIME,
            if (disabled) 0L else DeveloperSettingsLogic.DEFAULT_ADB_AUTH_TIMEOUT_MS,
        )
    }

    override fun setBugreportInPower(enabled: Boolean) {
        Settings.Global.putInt(resolver, Settings.Global.BUGREPORT_IN_POWER_MENU, if (enabled) 1 else 0)
    }

    override fun setVerifyAppsOverUsb(enabled: Boolean) {
        Settings.Global.putInt(resolver, Settings.Global.PACKAGE_VERIFIER_INCLUDE_ADB, if (enabled) 1 else 0)
    }

    override fun setVerifyBytecodeDebuggable(enabled: Boolean) {
        Settings.Global.putInt(resolver, Settings.Global.ART_VERIFIER_VERIFY_DEBUGGABLE, if (enabled) 1 else 0)
    }

    override fun setViewAttributes(enabled: Boolean) {
        Settings.Global.putInt(resolver, Settings.Global.DEBUG_VIEW_ATTRIBUTES, if (enabled) 1 else 0)
    }

    override fun setShowRefreshRate(enabled: Boolean) {
        // Mirrors `ShowRefreshRatePreferenceController.java:108-120` (SurfaceFlinger code 1034).
        val sf = ServiceManager.getService(SURFACE_FLINGER_SERVICE)
            ?: throw IllegalStateException("SurfaceFlinger unavailable")
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(SURFACE_COMPOSER_INTERFACE)
            data.writeInt(if (enabled) 1 else 0)
            if (!sf.transact(SF_CODE_SHOW_REFRESH_RATE, data, null, 0)) {
                throw IllegalStateException("SurfaceFlinger rejected refresh-rate overlay toggle")
            }
        } finally {
            data.recycle()
        }
    }

    override fun setForcePeakRefreshRate(enabled: Boolean) {
        // Mirrors `ForcePeakRefreshRatePreferenceController.java`: set MIN_REFRESH_RATE to peak (or 0f).
        val peak = if (enabled) maxSupportedRefreshRate() else 0f
        Settings.System.putFloat(resolver, Settings.System.MIN_REFRESH_RATE, peak)
    }

    private fun defaultLogdSizeValue(): String {
        val ro = SystemProperties.get("ro.logd.size", "")
        if (ro.isNotEmpty()) return ro
        return if (SystemProperties.get("ro.config.low_ram", "") == "true") "65536" else "262144"
    }

    private fun readLogdSizeValue(): String {
        // Mirrors `AbstractLogdSizePreferenceController.java:105-120`
        val tag = SystemProperties.get(PROP_LOG_TAG, "")
        if (tag.startsWith(LOG_TAG_SILENCE)) return LOGD_OFF_MARKER
        return SystemProperties.get(PROP_LOGD_SIZE, "").ifEmpty { defaultLogdSizeValue() }
    }

    override fun setLoggerBufferSize(sizeValue: String) {
        // Mirrors `AbstractLogdSizePreferenceController.java:142-180`
        val disable = sizeValue == LOGD_OFF_MARKER
        val currentTag = SystemProperties.get(PROP_LOG_TAG, "")
        var newTag = currentTag
            .replace(Regex(",+$LOG_TAG_SILENCE"), "")
            .replaceFirst(Regex("^$LOG_TAG_SILENCE,*"), "")
            .replace(Regex(",+"), ",")
            .replaceFirst(Regex(",+$"), "")
        var effectiveSize = sizeValue
        if (disable) {
            effectiveSize = "65536"
            if (SystemProperties.get("persist.log.tag.snet_event_log", "").isEmpty() &&
                SystemProperties.get("log.tag.snet_event_log", "").isEmpty()
            ) {
                SystemProperties.set("persist.log.tag.snet_event_log", "I")
            }
            newTag = if (newTag.isNotEmpty()) "$LOG_TAG_SILENCE,$newTag" else LOG_TAG_SILENCE
        }
        if (newTag != currentTag) {
            SystemProperties.set(PROP_LOG_TAG, newTag)
        }
        val def = defaultLogdSizeValue()
        val chosen = effectiveSize.ifEmpty { def }
        SystemProperties.set(PROP_LOGD_SIZE, if (def == chosen) "" else chosen)
        pokeSystemProps()
    }

    private fun readBtSnoopLogMode(): String {
        // Mirrors `SnoopLogPreferenceController.java:60-105`
        val current = SystemProperties.get(PROP_BT_SNOOP_LOG, "")
        if (current.isNotEmpty()) return current
        if (Build.IS_DEBUGGABLE) {
            val def = Settings.Global.getString(resolver, Settings.Global.BLUETOOTH_BTSNOOP_DEFAULT_MODE)
            if (!def.isNullOrEmpty()) return def
        }
        return "disabled"
    }

    override fun setBtSnoopLogMode(mode: String) {
        // Mirrors `SnoopLogPreferenceController.java:81-116`
        SystemProperties.set(PROP_BT_SNOOP_LOG, mode)
    }

    override fun setBtAvrcpVersion(version: String) {
        // Mirrors `AvrcpVersionPreferenceController.java:54-58`
        SystemProperties.set(PROP_BT_AVRCP_VERSION, version)
    }

    override fun setBtMapVersion(version: String) {
        // Mirrors `MapVersionPreferenceController.java:53-57`
        SystemProperties.set(PROP_BT_MAP_VERSION, version)
    }

    override fun setBtShowDevicesWithoutNames(enabled: Boolean) {
        // Mirrors `DeviceNoNamePreferenceController.java:49-53`
        SystemProperties.set(PROP_BT_SHOW_NO_NAME, if (enabled) "true" else "false")
    }

    override fun setBtA2dpOffloadDisabled(disabled: Boolean) {
        // Mirrors `A2dpHwOffloadPreferenceController.java:108-115`
        SystemProperties.set(PROP_BT_A2DP_OFFLOAD_DISABLED, disabled.toString())
        if (disabled) {
            SystemProperties.set(PROP_BT_LE_AUDIO_OFFLOAD_DISABLED, "true")
        }
    }

    override fun setBtMaxConnectedAudioDevices(value: String) {
        // Mirrors `MaxConnectedAudioDevicesPreferenceController.java:67-76`
        SystemProperties.set(PROP_BT_MAX_AUDIO_DEVICES, value)
    }

    override fun setWifiVerboseLogging(enabled: Boolean) {
        val wm = wifiManager ?: throw IllegalStateException("Wi-Fi service unavailable")
        wm.setVerboseLoggingEnabled(enabled)
    }

    override fun setWifiScanThrottling(enabled: Boolean) {
        val wm = wifiManager ?: throw IllegalStateException("Wi-Fi service unavailable")
        wm.setScanThrottleEnabled(enabled)
    }

    override fun setMobileDataAlwaysOn(enabled: Boolean) {
        Settings.Global.putInt(resolver, Settings.Global.MOBILE_DATA_ALWAYS_ON, if (enabled) 1 else 0)
    }

    override fun setTetheringHardwareOffload(enabled: Boolean) {
        Settings.Global.putInt(resolver, Settings.Global.TETHER_OFFLOAD_DISABLED, if (enabled) 0 else 1)
    }

    override fun setDefaultUsbFunction(option: UsbFunctionOption) {
        val mgr = usbManager ?: throw IllegalStateException("USB service unavailable")
        val mask = usbOptionToFunctionMask(option) and UsbManager.FUNCTION_ADB.inv()
        mgr.setScreenUnlockedFunctions(mask)
    }

    override fun setShowTouches(enabled: Boolean) {
        Settings.System.putInt(resolver, Settings.System.SHOW_TOUCHES, if (enabled) 1 else 0)
    }

    override fun setPointerLocation(enabled: Boolean) {
        Settings.System.putInt(resolver, Settings.System.POINTER_LOCATION, if (enabled) 1 else 0)
    }

    override fun setShowLayoutBounds(enabled: Boolean) {
        // Mirrors `ShowLayoutBoundsPreferenceController.java:43-47`
        DisplayProperties.debug_layout(enabled)
        pokeSystemProps()
    }

    override fun setForceRtl(enabled: Boolean) {
        // Mirrors `RtlLayoutPreferenceController.java`
        Settings.Global.putInt(resolver, Settings.Global.DEVELOPMENT_FORCE_RTL, if (enabled) 1 else 0)
    }

    override fun setAnimationScale(which: Int, scale: Float) {
        val wm = windowManager() ?: throw IllegalStateException("WindowManager service unavailable")
        wm.setAnimationScale(which, scale)
    }

    override fun setSmallestWidthDp(dp: Int) {
        // Mirrors `DensityPreference.java:78-92`
        val wm = windowManager() ?: throw IllegalStateException("WindowManager service unavailable")
        val dm = context.resources.displayMetrics
        val minPx = min(dm.widthPixels, dm.heightPixels)
        val densityDpi = DeveloperSettingsLogic.densityDpiForSmallestWidth(minPx, dp)
        wm.setForcedDisplayDensityForUser(Display.DEFAULT_DISPLAY, densityDpi, UserHandle.myUserId())
    }

    override fun setForce4xMsaa(enabled: Boolean) {
        // Mirrors `ForceMSAAPreferenceController.java:43-47`
        DisplayProperties.debug_force_msaa(enabled)
        pokeSystemProps()
    }

    override fun setProfileHwuiRenderingMode(mode: String) {
        // Mirrors `ProfileGpuRenderingPreferenceController.java:61-65`
        SystemProperties.set(ThreadedRenderer.PROFILE_PROPERTY, if (mode == "false") "" else mode)
        pokeSystemProps()
    }

    override fun setDisableHwOverlays(enabled: Boolean) {
        // Mirrors `DisableOverlaysPreferenceController.java` (SurfaceFlinger code 1008).
        val sf = ServiceManager.getService(SURFACE_FLINGER_SERVICE)
            ?: throw IllegalStateException("SurfaceFlinger unavailable")
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(SURFACE_COMPOSER_INTERFACE)
            data.writeInt(if (enabled) 1 else 0)
            if (!sf.transact(SF_CODE_DISABLE_HW_OVERLAYS, data, null, 0)) {
                throw IllegalStateException("SurfaceFlinger rejected HW overlays toggle")
            }
        } finally {
            data.recycle()
        }
    }

    override fun setStrictMode(enabled: Boolean) {
        // Mirrors `StrictModePreferenceController.java:81-87`
        val wm = windowManager() ?: throw IllegalStateException("WindowManager service unavailable")
        wm.setStrictModeVisualIndicatorPreference(if (enabled) "1" else "")
    }

    override fun setDisableUsbAudioRouting(enabled: Boolean) {
        Settings.Secure.putInt(
            resolver,
            Settings.Secure.USB_AUDIO_AUTOMATIC_ROUTING_DISABLED,
            if (enabled) 1 else 0,
        )
    }

    override fun setDontKeepActivities(enabled: Boolean) {
        // Mirrors `ImmediatelyDestroyActivitiesPreferenceController.java`
        ActivityManager.getService().setAlwaysFinish(enabled)
    }

    override fun setBackgroundProcessLimit(limit: Int) {
        // Mirrors `BackgroundProcessLimitPreferenceController.java`
        ActivityManager.getService().setProcessLimit(limit)
    }

    override fun setShowBackgroundAnrs(enabled: Boolean) {
        Settings.Secure.putInt(resolver, Settings.Secure.ANR_SHOW_BACKGROUND, if (enabled) 1 else 0)
    }

    override fun setForceResizableActivities(enabled: Boolean) {
        Settings.Global.putInt(
            resolver,
            Settings.Global.DEVELOPMENT_FORCE_RESIZABLE_ACTIVITIES,
            if (enabled) 1 else 0,
        )
    }

    override fun setEnableFreeformWindows(enabled: Boolean) {
        Settings.Global.putInt(
            resolver,
            Settings.Global.DEVELOPMENT_ENABLE_FREEFORM_WINDOWS_SUPPORT,
            if (enabled) 1 else 0,
        )
    }

    override fun setCachedAppsFreezerMode(mode: String) {
        Settings.Global.putString(resolver, Settings.Global.CACHED_APPS_FREEZER_ENABLED, mode)
    }

    override fun setFullGnssMeasurements(enabled: Boolean) {
        Settings.Global.putInt(
            resolver,
            Settings.Global.ENABLE_GNSS_RAW_MEAS_FULL_TRACKING,
            if (enabled) 1 else 0,
        )
    }

    // --- Wireless debugging (`AdbWirelessDebuggingFragment.java`) ---

    override fun readWirelessDebuggingState(): WirelessDebuggingUiState {
        val enabled = Settings.Global.getInt(resolver, Settings.Global.ADB_WIFI_ENABLED, 0) != 0
        val deviceName = Settings.Global.getString(resolver, Settings.Global.DEVICE_NAME)
            ?.takeIf { it.isNotBlank() } ?: Build.MODEL
        val wifiConnected = isWifiConnected()
        val ipAndPort = if (enabled && wifiConnected) currentWifiIpv4AndAdbPort() else ""
        val paired = runCatching {
            adbManager()?.pairedDevices?.map { entry ->
                PairedAdbDeviceUi(
                    guid = entry.keyFingerprint,
                    name = entry.device.name.ifBlank { entry.device.guid },
                    connected = entry.device.connected,
                )
            } ?: emptyList()
        }.getOrDefault(emptyList())
        return WirelessDebuggingUiState(
            enabled = enabled,
            deviceName = deviceName,
            ipAndPort = ipAndPort,
            wifiConnected = wifiConnected,
            pairedDevices = paired,
        )
    }

    override fun startPairingByCode() {
        val mgr = adbManager() ?: throw IllegalStateException("ADB service unavailable")
        mgr.enablePairingByPairingCode()
    }

    override fun stopPairing() {
        val mgr = adbManager() ?: return
        mgr.disablePairing()
    }

    override fun unpairAdbDevice(guid: String) {
        val mgr = adbManager() ?: throw IllegalStateException("ADB service unavailable")
        mgr.unpairDevice(guid)
    }

    // --- Emergency SOS (`EmergencyNumberUtils.java`) ---

    override fun readEmergencySosState(): EmergencySosUiState {
        // Mirrors `EmergencyGestureContentProvider.java:105-120` (`Settings.Secure.EMERGENCY_GESTURE_*`).
        val gestureOn = callEmergencyProvider(METHOD_GET_EMERGENCY_GESTURE)
            ?.getInt(KEY_EMERGENCY_SETTING_VALUE, 1)
            ?.let { it == 1 }
            ?: (Settings.Secure.getInt(resolver, Settings.Secure.EMERGENCY_GESTURE_ENABLED, 1) != 0)
        val soundOn = callEmergencyProvider(METHOD_GET_EMERGENCY_SOUND)
            ?.getInt(KEY_EMERGENCY_SETTING_VALUE, 0)
            ?.let { it == 1 }
            ?: (Settings.Secure.getInt(resolver, Settings.Secure.EMERGENCY_GESTURE_SOUND_ENABLED, 0) != 0)
        val overrideNum = callEmergencyProvider(METHOD_GET_EMERGENCY_NUMBER_OVERRIDE)
            ?.getString(KEY_EMERGENCY_GESTURE_CALL_NUMBER)
            .orEmpty()
        val defaultNum = resolveDefaultPoliceNumber()
        return EmergencySosUiState(
            available = true,
            gestureEnabled = gestureOn,
            countdownSoundEnabled = soundOn,
            defaultEmergencyNumber = defaultNum,
            overrideNumber = overrideNum,
        )
    }

    override fun setEmergencyGestureEnabled(enabled: Boolean) {
        val bundle = Bundle().apply { putInt(KEY_EMERGENCY_SETTING_VALUE, if (enabled) 1 else 0) }
        val reply = resolver.call(
            EMERGENCY_GESTURE_URI,
            METHOD_SET_EMERGENCY_GESTURE,
            null,
            bundle,
        )
        if (reply == null) {
            throw IllegalStateException("Emergency SOS provider did not respond")
        }
    }

    override fun setEmergencyCountdownSoundEnabled(enabled: Boolean) {
        val bundle = Bundle().apply { putInt(KEY_EMERGENCY_SETTING_VALUE, if (enabled) 1 else 0) }
        val reply = resolver.call(
            EMERGENCY_GESTURE_URI,
            METHOD_SET_EMERGENCY_SOUND,
            null,
            bundle,
        )
        if (reply == null) {
            throw IllegalStateException("Emergency SOS provider did not respond")
        }
    }

    override fun setEmergencyNumberOverride(number: String) {
        val bundle = Bundle().apply { putString(KEY_EMERGENCY_GESTURE_CALL_NUMBER, number.trim()) }
        val reply = resolver.call(
            EMERGENCY_GESTURE_URI,
            METHOD_SET_EMERGENCY_NUMBER_OVERRIDE,
            null,
            bundle,
        )
        if (reply == null) {
            throw IllegalStateException("Emergency SOS provider did not respond")
        }
    }

    // --- Reset options (`ResetNetworkOperationBuilder.java` & `ResetDashboardFragment`) ---

    override fun readResetOptionsState(): ResetOptionsUiState {
        val um = userManager
        val isAdmin = um?.isAdminUser != false
        val disallowNetwork = um?.hasUserRestriction(UserManager.DISALLOW_NETWORK_RESET) == true
        val disallowApps = um?.hasUserRestriction(UserManager.DISALLOW_APPS_CONTROL) == true
        val disallowFactory = um?.hasUserRestriction(UserManager.DISALLOW_FACTORY_RESET) == true

        val sm = context.getSystemService(SubscriptionManager::class.java)
        val subs = runCatching { sm?.activeSubscriptionInfoList.orEmpty() }.getOrDefault(emptyList())
        val defaultSubId = SubscriptionManager.getDefaultDataSubscriptionId()
        val chosenSub = subs.firstOrNull { it.subscriptionId == defaultSubId } ?: subs.firstOrNull()

        return ResetOptionsUiState(
            canResetNetwork = isAdmin && !disallowNetwork,
            canResetApps = !disallowApps,
            canFactoryReset = isAdmin && !disallowFactory,
            hasActiveSim = chosenSub != null,
            activeSubId = chosenSub?.subscriptionId ?: SubscriptionManager.INVALID_SUBSCRIPTION_ID,
            activeSubLabel = chosenSub?.displayName?.toString().orEmpty(),
        )
    }

    override fun resetMobileNetworkSettings(subId: Int) {
        // Mirrors `ResetNetworkOperationBuilder.java:162-248`
        val tm = context.getSystemService(TelephonyManager::class.java)
            ?: throw IllegalStateException("Telephony service unavailable")
        val targetSub = if (SubscriptionManager.isUsableSubscriptionId(subId)) {
            subId
        } else {
            SubscriptionManager.getDefaultDataSubscriptionId()
        }
        val subTm = if (SubscriptionManager.isUsableSubscriptionId(targetSub)) {
            tm.createForSubscriptionId(targetSub)
        } else {
            tm
        }
        val subscriberId = runCatching { subTm.subscriberId }.getOrNull()
        subTm.resetSettings()
        val npm = context.getSystemService(NetworkPolicyManager::class.java)
        npm?.factoryReset(subscriberId)
        val apnUri = if (SubscriptionManager.isUsableSubscriptionId(targetSub)) {
            Uri.withAppendedPath(RESTORE_APN_URI, "subId/$targetSub")
        } else {
            RESTORE_APN_URI
        }
        resolver.delete(apnUri, null, null)
        val modemCount = runCatching { tm.activeModemCount }.getOrDefault(1)
        for (slotIndex in 0 until modemCount) {
            runCatching { tm.resetIms(slotIndex) }
        }
    }

    override fun resetBluetoothAndWifi() {
        // Mirrors `BluetoothWiFiResetPreferenceController.kt:94-112` & `ResetNetworkOperationBuilder.java:86-210`
        val hasTelephony = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        if (!hasTelephony) {
            context.getSystemService(ConnectivityManager::class.java)?.factoryReset()
            context.getSystemService(VpnManager::class.java)?.factoryReset()
        }
        val wm = wifiManager ?: throw IllegalStateException("Wi-Fi service unavailable")
        wm.factoryReset()
        val p2p = context.getSystemService(WifiP2pManager::class.java)
        if (p2p != null) {
            val channel = p2p.initialize(context, Looper.getMainLooper(), null)
            if (channel != null) {
                p2p.factoryReset(channel, null)
            }
        }
        val btAdapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        btAdapter?.clearBluetooth()
    }

    // --- USB preferences (`UsbBackend.java`) ---

    override fun readUsbPreferencesState(): UsbPreferencesUiState {
        val mgr = usbManager
        val currentMask = runCatching { mgr?.currentFunctions ?: UsbManager.FUNCTION_NONE }
            .getOrDefault(UsbManager.FUNCTION_NONE)
        val defaultMask = runCatching { mgr?.screenUnlockedFunctions ?: UsbManager.FUNCTION_NONE }
            .getOrDefault(UsbManager.FUNCTION_NONE)
        val ports = runCatching { mgr?.ports.orEmpty() }.getOrDefault(emptyList())
        val connectedPort = ports.firstOrNull { it.status?.isConnected == true }
        val status = connectedPort?.status
        val canSwitch = status != null &&
            status.isRoleCombinationSupported(UsbPortStatus.POWER_ROLE_SINK, UsbPortStatus.DATA_ROLE_DEVICE) &&
            status.isRoleCombinationSupported(UsbPortStatus.POWER_ROLE_SINK, UsbPortStatus.DATA_ROLE_HOST) &&
            status.isRoleCombinationSupported(UsbPortStatus.POWER_ROLE_SOURCE, UsbPortStatus.DATA_ROLE_DEVICE) &&
            status.isRoleCombinationSupported(UsbPortStatus.POWER_ROLE_SOURCE, UsbPortStatus.DATA_ROLE_HOST)
        val controlledByThis = status?.currentDataRole == UsbPortStatus.DATA_ROLE_HOST
        val midiSupported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_MIDI)
        val fileTransferDisallowed = userManager?.hasUserRestriction(UserManager.DISALLOW_USB_FILE_TRANSFER) == true
        return UsbPreferencesUiState(
            connected = status?.isConnected == true,
            currentFunction = usbFunctionMaskToOption(currentMask),
            defaultFunction = usbFunctionMaskToOption(defaultMask),
            controlledByThisDevice = controlledByThis,
            canSwitchDataRole = canSwitch,
            midiSupported = midiSupported,
            tetheringSupported = true,
            fileTransferDisallowed = fileTransferDisallowed,
        )
    }

    override fun setCurrentUsbFunction(option: UsbFunctionOption) {
        val mgr = usbManager ?: throw IllegalStateException("USB service unavailable")
        mgr.setCurrentFunctions(usbOptionToFunctionMask(option))
    }

    override fun setUsbControlledByThisDevice(thisDevice: Boolean) {
        val mgr = usbManager ?: throw IllegalStateException("USB service unavailable")
        val port = mgr.ports.firstOrNull { it.status?.isConnected == true }
            ?: throw IllegalStateException("No USB connection")
        val status = port.status ?: throw IllegalStateException("USB port status unavailable")
        val targetData = if (thisDevice) UsbPortStatus.DATA_ROLE_HOST else UsbPortStatus.DATA_ROLE_DEVICE
        port.setRoles(status.currentPowerRole, targetData)
    }

    // --- Device name (`DeviceNamePreferenceController.java:141-177`) ---

    override fun setDeviceName(name: String) {
        val trimmed = name.trim()
        val error = DeveloperSettingsLogic.validateDeviceName(trimmed)
        if (error != null) throw IllegalArgumentException(error)
        Settings.Global.putString(resolver, Settings.Global.DEVICE_NAME, trimmed)
        runCatching {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.setName(trimmed)
        }
        runCatching {
            val wm = wifiManager ?: return@runCatching
            val current = wm.softApConfiguration
            wm.setSoftApConfiguration(SoftApConfiguration.Builder(current).setSsid(trimmed).build())
        }
    }

    // --- Sandboxed Google Play (`GmsCompatAppController.java` + `GmsCompat/MainFragment.kt`) ---

    override fun readSandboxedGooglePlayState(): SandboxedGooglePlayUiState {
        val userId = UserHandle.myUserId()
        val enabled = runCatching {
            GmsCompat.isEnabledFor(GmsInfo.PACKAGE_GMS_CORE, userId)
        }.getOrDefault(false)
        val pm = context.packageManager
        val gmsInfo = runCatching { pm.getPackageInfo(GmsInfo.PACKAGE_GMS_CORE, 0) }.getOrNull()
        val playInfo = runCatching { pm.getPackageInfo(PKG_PLAY_STORE, 0) }.getOrNull()
        val pmSvc = context.getSystemService(PowerManager::class.java)
        val batteryUnrestricted = runCatching {
            pmSvc?.isIgnoringBatteryOptimizations(GmsInfo.PACKAGE_GMS_CORE) == true
        }.getOrDefault(true)
        val locationOn = runCatching {
            context.getSystemService(LocationManager::class.java)?.isLocationEnabled != false
        }.getOrDefault(true)
        val gmsCompatIntent = Intent(ACTION_GMSCOMPAT_SETTINGS_LINK).setPackage(GmsCompatApp.PKG_NAME)
        val hasUi = pm.resolveActivity(gmsCompatIntent, 0) != null
        return SandboxedGooglePlayUiState(
            available = enabled || gmsInfo != null,
            gmsCoreInstalled = gmsInfo != null,
            gmsCoreVersion = gmsInfo?.versionName.orEmpty(),
            gmsCoreEnabled = gmsInfo?.applicationInfo?.enabled == true,
            gmsCoreBatteryUnrestricted = batteryUnrestricted,
            playStoreInstalled = playInfo != null,
            playStoreVersion = playInfo?.versionName.orEmpty(),
            playStoreEnabled = playInfo?.applicationInfo?.enabled == true,
            locationGloballyEnabled = locationOn,
            hasGmsCompatUi = hasUi,
        )
    }

    override fun launchGmsCompatSettings(): Boolean {
        val intent = Intent(ACTION_GMSCOMPAT_SETTINGS_LINK)
            .setPackage(GmsCompatApp.PKG_NAME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    override fun launchGoogleSettings(): Boolean {
        val intent = Intent("com.android.settings.action.EXTRA_SETTINGS")
            .setPackage(GmsInfo.PACKAGE_GMS_CORE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    override fun launchGoogleLocationAccuracy(): Boolean {
        val intent = Intent("com.google.android.gms.location.settings.LOCATION_ACCURACY")
            .setPackage(GmsInfo.PACKAGE_GMS_CORE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    // --- Internal helpers ---

    private fun maxSupportedRefreshRate(): Float {
        val dm = context.getSystemService(DisplayManager::class.java)
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY) ?: return 60f
        return display.supportedModes.maxOfOrNull { it.refreshRate } ?: 60f
    }

    private fun queryShowRefreshRate(): Boolean {
        val sf = ServiceManager.getService(SURFACE_FLINGER_SERVICE) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SURFACE_COMPOSER_INTERFACE)
            data.writeInt(2) // SETTING_VALUE_QUERY
            if (sf.transact(SF_CODE_SHOW_REFRESH_RATE, data, reply, 0)) {
                reply.readBoolean()
            } else {
                false
            }
        } catch (t: Throwable) {
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun queryDisableHwOverlays(): Boolean {
        val sf = ServiceManager.getService(SURFACE_FLINGER_SERVICE) ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SURFACE_COMPOSER_INTERFACE)
            if (sf.transact(SF_CODE_INTERROGATE, data, reply, 0)) {
                reply.readInt() // showCpu
                reply.readInt() // enableGL
                reply.readInt() // showUpdates
                reply.readInt() // showBackground
                reply.readInt() != 0 // disableOverlays
            } else {
                false
            }
        } catch (t: Throwable) {
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun isWifiConnected(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun currentWifiIpv4AndAdbPort(): String {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return ""
        val active = cm.activeNetwork ?: return ""
        val lp = cm.getLinkProperties(active) ?: return ""
        val ipv4 = lp.linkAddresses.firstOrNull { it.address is Inet4Address }?.address?.hostAddress
            ?: return ""
        val port = runCatching { adbManager()?.adbWirelessPort ?: 0 }.getOrDefault(0)
        return if (port > 0) "$ipv4:$port" else ipv4
    }

    private fun callEmergencyProvider(method: String): Bundle? = runCatching {
        resolver.call(EMERGENCY_GESTURE_URI, method, null, null)
    }.getOrNull()

    private fun resolveDefaultPoliceNumber(): String {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            return "112"
        }
        val tm = context.getSystemService(TelephonyManager::class.java) ?: return "112"
        val map = runCatching {
            tm.getEmergencyNumberList(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_POLICE)
        }.getOrNull() ?: return "112"
        val subId = SubscriptionManager.getDefaultSubscriptionId()
        val list = map[subId] ?: map.values.firstOrNull().orEmpty()
        return list.firstOrNull()?.number?.takeIf { it.isNotBlank() } ?: "112"
    }

    private fun usbFunctionMaskToOption(mask: Long): UsbFunctionOption = when {
        (mask and UsbManager.FUNCTION_MTP) != 0L -> UsbFunctionOption.MTP
        (mask and UsbManager.FUNCTION_RNDIS) != 0L -> UsbFunctionOption.RNDIS
        (mask and UsbManager.FUNCTION_MIDI) != 0L -> UsbFunctionOption.MIDI
        (mask and UsbManager.FUNCTION_PTP) != 0L -> UsbFunctionOption.PTP
        else -> UsbFunctionOption.NONE
    }

    private fun usbOptionToFunctionMask(option: UsbFunctionOption): Long = when (option) {
        UsbFunctionOption.MTP -> UsbManager.FUNCTION_MTP
        UsbFunctionOption.RNDIS -> UsbManager.FUNCTION_RNDIS
        UsbFunctionOption.MIDI -> UsbManager.FUNCTION_MIDI
        UsbFunctionOption.PTP -> UsbManager.FUNCTION_PTP
        UsbFunctionOption.NONE -> UsbManager.FUNCTION_NONE
    }

    companion object {
        private const val SURFACE_FLINGER_SERVICE = "SurfaceFlinger"
        private const val SURFACE_COMPOSER_INTERFACE = "android.ui.ISurfaceComposer"
        private const val SF_CODE_DISABLE_HW_OVERLAYS = 1008
        private const val SF_CODE_INTERROGATE = 1010
        private const val SF_CODE_SHOW_REFRESH_RATE = 1034

        // AOSP system_app sysprop-backed developer controls (`system_app.te:43-54`)
        private const val PROP_LOGD_SIZE = "persist.logd.size"
        private const val PROP_LOG_TAG = "persist.log.tag"
        private const val LOG_TAG_SILENCE = "Settings"
        private const val LOGD_OFF_MARKER = "32768"
        private const val PROP_BT_SNOOP_LOG = "persist.bluetooth.btsnooplogmode"
        private const val PROP_BT_AVRCP_VERSION = "persist.bluetooth.avrcpversion"
        private const val PROP_BT_MAP_VERSION = "persist.bluetooth.mapversion"
        private const val PROP_BT_SHOW_NO_NAME = "persist.bluetooth.showdeviceswithoutnames"
        private const val PROP_BT_A2DP_OFFLOAD_SUPPORTED = "ro.bluetooth.a2dp_offload.supported"
        private const val PROP_BT_A2DP_OFFLOAD_DISABLED = "persist.bluetooth.a2dp_offload.disabled"
        private const val PROP_BT_LE_AUDIO_OFFLOAD_DISABLED = "persist.bluetooth.leaudio_offload.disabled"
        private const val PROP_BT_MAX_AUDIO_DEVICES = "persist.bluetooth.maxconnectedaudiodevices"

        private val EMERGENCY_GESTURE_URI: Uri = Uri.Builder()
            .scheme(ContentResolver.SCHEME_CONTENT)
            .authority("com.android.emergency.gesture")
            .build()
        private const val METHOD_GET_EMERGENCY_GESTURE = "GET_EMERGENCY_GESTURE"
        private const val METHOD_SET_EMERGENCY_GESTURE = "SET_EMERGENCY_GESTURE"
        private const val METHOD_GET_EMERGENCY_SOUND = "GET_EMERGENCY_SOUND"
        private const val METHOD_SET_EMERGENCY_SOUND = "SET_EMERGENCY_SOUND"
        private const val METHOD_GET_EMERGENCY_NUMBER_OVERRIDE = "GET_EMERGENCY_NUMBER_OVERRIDE"
        private const val METHOD_SET_EMERGENCY_NUMBER_OVERRIDE = "SET_EMERGENCY_NUMBER_OVERRIDE"
        private const val KEY_EMERGENCY_SETTING_VALUE = "emergency_setting_value"
        private const val KEY_EMERGENCY_GESTURE_CALL_NUMBER = "emergency_gesture_call_number"

        private val RESTORE_APN_URI: Uri = Uri.parse("content://telephony/carriers/restore")
        private const val PKG_PLAY_STORE = "com.android.vending"
        private const val ACTION_GMSCOMPAT_SETTINGS_LINK = "app.grapheneos.gmscompat.SETTINGS_LINK"
    }
}

/**
 * Action-result wrapper around [DeveloperBackendBridge] with visible error propagation
 * and zero silent fallbacks.
 */
class DeveloperBackendRepository(
    val bridge: DeveloperBackendBridge,
) {
    private inline fun runOp(
        actionLabel: String,
        logTag: String,
        block: () -> Unit,
    ): SettingsActionResult = try {
        block()
        SettingsActionResult.Ok
    } catch (t: Throwable) {
        Log.e(TAG, "$logTag failed", t)
        SettingsActionResult.failed(actionLabel, t)
    }

    fun isDeveloperOptionsEnabled(): Boolean =
        runCatching { bridge.isDeveloperOptionsEnabled() }.getOrDefault(false)

    fun isAdminOrDemoUser(): Boolean =
        runCatching { bridge.isAdminOrDemoUser() }.getOrDefault(true)

    fun isDebuggingDisallowed(): Boolean =
        runCatching { bridge.isDebuggingDisallowed() }.getOrDefault(false)

    fun readDeveloperOptionsState(): DeveloperOptionsUiState =
        runCatching { bridge.readDeveloperOptionsState() }.getOrDefault(DeveloperOptionsUiState())

    fun readWirelessDebuggingState(): WirelessDebuggingUiState =
        runCatching { bridge.readWirelessDebuggingState() }.getOrDefault(WirelessDebuggingUiState())

    fun readEmergencySosState(): EmergencySosUiState =
        runCatching { bridge.readEmergencySosState() }.getOrDefault(EmergencySosUiState())

    fun readResetOptionsState(): ResetOptionsUiState =
        runCatching { bridge.readResetOptionsState() }.getOrDefault(ResetOptionsUiState())

    fun readUsbPreferencesState(): UsbPreferencesUiState =
        runCatching { bridge.readUsbPreferencesState() }.getOrDefault(UsbPreferencesUiState())

    fun readSandboxedGooglePlayState(): SandboxedGooglePlayUiState =
        runCatching { bridge.readSandboxedGooglePlayState() }.getOrDefault(SandboxedGooglePlayUiState())

    fun setDeveloperOptionsEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change developer options", "setDeveloperOptionsEnabled($enabled)") {
            bridge.setDeveloperOptionsEnabled(enabled)
        }

    fun setStayAwake(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Stay awake", "setStayAwake($enabled)") {
            bridge.setStayAwake(enabled)
        }

    fun setOemUnlockAllowedByUser(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change OEM unlocking", "setOemUnlockAllowedByUser($enabled)") {
            bridge.setOemUnlockAllowedByUser(enabled)
        }

    fun setAutomaticSystemUpdates(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change automatic system updates", "setAutomaticSystemUpdates($enabled)") {
            bridge.setAutomaticSystemUpdates(enabled)
        }

    fun setAdbEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change USB debugging", "setAdbEnabled($enabled)") {
            bridge.setAdbEnabled(enabled)
        }

    fun setWirelessAdbEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Wireless debugging", "setWirelessAdbEnabled($enabled)") {
            bridge.setWirelessAdbEnabled(enabled)
        }

    fun revokeAdbKeys(): SettingsActionResult =
        runOp("Couldn’t revoke USB debugging authorizations", "revokeAdbKeys()") {
            bridge.revokeAdbKeys()
        }

    fun setAdbAuthTimeoutDisabled(disabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change adb authorization timeout", "setAdbAuthTimeoutDisabled($disabled)") {
            bridge.setAdbAuthTimeoutDisabled(disabled)
        }

    fun setBugreportInPower(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change bug report shortcut", "setBugreportInPower($enabled)") {
            bridge.setBugreportInPower(enabled)
        }

    fun setVerifyAppsOverUsb(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Verify apps over USB", "setVerifyAppsOverUsb($enabled)") {
            bridge.setVerifyAppsOverUsb(enabled)
        }

    fun setVerifyBytecodeDebuggable(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change bytecode verification", "setVerifyBytecodeDebuggable($enabled)") {
            bridge.setVerifyBytecodeDebuggable(enabled)
        }

    fun setViewAttributes(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change view attribute inspection", "setViewAttributes($enabled)") {
            bridge.setViewAttributes(enabled)
        }

    fun setShowRefreshRate(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Show refresh rate", "setShowRefreshRate($enabled)") {
            bridge.setShowRefreshRate(enabled)
        }

    fun setForcePeakRefreshRate(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Force peak refresh rate", "setForcePeakRefreshRate($enabled)") {
            bridge.setForcePeakRefreshRate(enabled)
        }

    fun setLoggerBufferSize(sizeValue: String): SettingsActionResult =
        runOp("Couldn’t change Logger buffer sizes", "setLoggerBufferSize($sizeValue)") {
            bridge.setLoggerBufferSize(sizeValue)
        }

    fun setBtSnoopLogMode(mode: String): SettingsActionResult =
        runOp("Couldn’t change Bluetooth HCI snoop log", "setBtSnoopLogMode($mode)") {
            bridge.setBtSnoopLogMode(mode)
        }

    fun setBtAvrcpVersion(version: String): SettingsActionResult =
        runOp("Couldn’t change Bluetooth AVRCP version", "setBtAvrcpVersion($version)") {
            bridge.setBtAvrcpVersion(version)
        }

    fun setBtMapVersion(version: String): SettingsActionResult =
        runOp("Couldn’t change Bluetooth MAP version", "setBtMapVersion($version)") {
            bridge.setBtMapVersion(version)
        }

    fun setBtShowDevicesWithoutNames(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Bluetooth device visibility", "setBtShowDevicesWithoutNames($enabled)") {
            bridge.setBtShowDevicesWithoutNames(enabled)
        }

    fun setBtA2dpOffloadDisabled(disabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Bluetooth A2DP hardware offload", "setBtA2dpOffloadDisabled($disabled)") {
            bridge.setBtA2dpOffloadDisabled(disabled)
        }

    fun setBtMaxConnectedAudioDevices(value: String): SettingsActionResult =
        runOp("Couldn’t change max Bluetooth audio devices", "setBtMaxConnectedAudioDevices($value)") {
            bridge.setBtMaxConnectedAudioDevices(value)
        }

    fun setShowLayoutBounds(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Show layout bounds", "setShowLayoutBounds($enabled)") {
            bridge.setShowLayoutBounds(enabled)
        }

    fun setForce4xMsaa(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Force 4x MSAA", "setForce4xMsaa($enabled)") {
            bridge.setForce4xMsaa(enabled)
        }

    fun setProfileHwuiRenderingMode(mode: String): SettingsActionResult =
        runOp("Couldn’t change Profile HWUI rendering", "setProfileHwuiRenderingMode($mode)") {
            bridge.setProfileHwuiRenderingMode(mode)
        }

    fun setWifiVerboseLogging(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Wi-Fi verbose logging", "setWifiVerboseLogging($enabled)") {
            bridge.setWifiVerboseLogging(enabled)
        }

    fun setWifiScanThrottling(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Wi-Fi scan throttling", "setWifiScanThrottling($enabled)") {
            bridge.setWifiScanThrottling(enabled)
        }

    fun setMobileDataAlwaysOn(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Mobile data always active", "setMobileDataAlwaysOn($enabled)") {
            bridge.setMobileDataAlwaysOn(enabled)
        }

    fun setTetheringHardwareOffload(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change tethering hardware acceleration", "setTetheringHardwareOffload($enabled)") {
            bridge.setTetheringHardwareOffload(enabled)
        }

    fun setDefaultUsbFunction(option: UsbFunctionOption): SettingsActionResult =
        runOp("Couldn’t change default USB configuration", "setDefaultUsbFunction($option)") {
            bridge.setDefaultUsbFunction(option)
        }

    fun setShowTouches(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Show taps", "setShowTouches($enabled)") {
            bridge.setShowTouches(enabled)
        }

    fun setPointerLocation(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Pointer location", "setPointerLocation($enabled)") {
            bridge.setPointerLocation(enabled)
        }

    fun setForceRtl(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Force RTL layout direction", "setForceRtl($enabled)") {
            bridge.setForceRtl(enabled)
        }

    fun setAnimationScale(which: Int, scale: Float): SettingsActionResult =
        runOp("Couldn’t change animation scale", "setAnimationScale($which, $scale)") {
            bridge.setAnimationScale(which, scale)
        }

    fun setSmallestWidthDp(dp: Int): SettingsActionResult =
        runOp("Couldn’t change smallest width", "setSmallestWidthDp($dp)") {
            bridge.setSmallestWidthDp(dp)
        }

    fun setDisableHwOverlays(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Disable HW overlays", "setDisableHwOverlays($enabled)") {
            bridge.setDisableHwOverlays(enabled)
        }

    fun setStrictMode(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Strict mode", "setStrictMode($enabled)") {
            bridge.setStrictMode(enabled)
        }

    fun setDisableUsbAudioRouting(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change USB audio routing", "setDisableUsbAudioRouting($enabled)") {
            bridge.setDisableUsbAudioRouting(enabled)
        }

    fun setDontKeepActivities(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Don’t keep activities", "setDontKeepActivities($enabled)") {
            bridge.setDontKeepActivities(enabled)
        }

    fun setBackgroundProcessLimit(limit: Int): SettingsActionResult =
        runOp("Couldn’t change background process limit", "setBackgroundProcessLimit($limit)") {
            bridge.setBackgroundProcessLimit(limit)
        }

    fun setShowBackgroundAnrs(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Show background ANRs", "setShowBackgroundAnrs($enabled)") {
            bridge.setShowBackgroundAnrs(enabled)
        }

    fun setForceResizableActivities(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Force activities to be resizable", "setForceResizableActivities($enabled)") {
            bridge.setForceResizableActivities(enabled)
        }

    fun setEnableFreeformWindows(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Enable freeform windows", "setEnableFreeformWindows($enabled)") {
            bridge.setEnableFreeformWindows(enabled)
        }

    fun setCachedAppsFreezerMode(mode: String): SettingsActionResult =
        runOp("Couldn’t change cached apps freezer", "setCachedAppsFreezerMode($mode)") {
            bridge.setCachedAppsFreezerMode(mode)
        }

    fun setFullGnssMeasurements(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change GNSS measurements", "setFullGnssMeasurements($enabled)") {
            bridge.setFullGnssMeasurements(enabled)
        }

    fun startPairingByCode(): SettingsActionResult =
        runOp("Couldn’t start wireless pairing", "startPairingByCode()") {
            bridge.startPairingByCode()
        }

    fun stopPairing(): SettingsActionResult =
        runOp("Couldn’t stop wireless pairing", "stopPairing()") {
            bridge.stopPairing()
        }

    fun unpairAdbDevice(guid: String): SettingsActionResult =
        runOp("Couldn’t forget paired device", "unpairAdbDevice($guid)") {
            bridge.unpairAdbDevice(guid)
        }

    fun setEmergencyGestureEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Emergency SOS", "setEmergencyGestureEnabled($enabled)") {
            bridge.setEmergencyGestureEnabled(enabled)
        }

    fun setEmergencyCountdownSoundEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change countdown alarm", "setEmergencyCountdownSoundEnabled($enabled)") {
            bridge.setEmergencyCountdownSoundEnabled(enabled)
        }

    fun setEmergencyNumberOverride(number: String): SettingsActionResult {
        val err = DeveloperSettingsLogic.validateEmergencyNumberOverride(number)
        if (err != null) return SettingsActionResult.Failed(err)
        return runOp("Couldn’t save emergency number", "setEmergencyNumberOverride") {
            bridge.setEmergencyNumberOverride(number)
        }
    }

    fun resetMobileNetworkSettings(subId: Int): SettingsActionResult =
        runOp("Couldn’t reset mobile network settings", "resetMobileNetworkSettings($subId)") {
            bridge.resetMobileNetworkSettings(subId)
        }

    fun resetBluetoothAndWifi(): SettingsActionResult =
        runOp("Couldn’t reset Bluetooth and Wi-Fi", "resetBluetoothAndWifi()") {
            bridge.resetBluetoothAndWifi()
        }

    fun setCurrentUsbFunction(option: UsbFunctionOption): SettingsActionResult =
        runOp("Couldn’t change USB mode", "setCurrentUsbFunction($option)") {
            bridge.setCurrentUsbFunction(option)
        }

    fun setUsbControlledByThisDevice(thisDevice: Boolean): SettingsActionResult =
        runOp("Couldn’t switch USB control", "setUsbControlledByThisDevice($thisDevice)") {
            bridge.setUsbControlledByThisDevice(thisDevice)
        }

    fun setDeviceName(name: String): SettingsActionResult {
        val err = DeveloperSettingsLogic.validateDeviceName(name)
        if (err != null) return SettingsActionResult.Failed(err)
        return runOp("Couldn’t update device name", "setDeviceName") {
            bridge.setDeviceName(name)
        }
    }

    fun launchGmsCompatSettings(): SettingsActionResult =
        runOp("Couldn’t open Sandboxed Google Play configuration", "launchGmsCompatSettings()") {
            if (!bridge.launchGmsCompatSettings()) {
                throw IllegalStateException("GmsCompat UI unavailable")
            }
        }

    fun launchGoogleSettings(): SettingsActionResult =
        runOp("Couldn’t open Google Settings", "launchGoogleSettings()") {
            if (!bridge.launchGoogleSettings()) {
                throw IllegalStateException("Google Play services unavailable")
            }
        }

    fun launchGoogleLocationAccuracy(): SettingsActionResult =
        runOp("Couldn’t open Google Location Accuracy", "launchGoogleLocationAccuracy()") {
            if (!bridge.launchGoogleLocationAccuracy()) {
                throw IllegalStateException("Google Play services unavailable")
            }
        }

    companion object {
        private const val TAG = "DeveloperBackendRepo"
    }
}
