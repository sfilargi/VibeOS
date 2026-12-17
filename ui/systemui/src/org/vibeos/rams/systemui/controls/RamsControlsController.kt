/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.controls

import android.app.ActivityManager
import android.app.NotificationManager
import android.app.StatusBarManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.BrightnessInfo
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemProperties
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Public intent contract shared between SystemUI (`RamsControlsSheet`),
 * `RamsLauncher`, and `RamsSettings` (P4.1).
 */
object RamsControlsIntents {
    private const val TAG = "RamsControlsIntents"

    /** Package and direct sub-page actions handled by `RamsSettings` (P4.1). */
    const val SETTINGS_PACKAGE: String = "org.vibeos.settings"
    const val ACTION_RAMS_INTERNET: String = "org.vibeos.settings.ACTION_INTERNET"
    const val ACTION_RAMS_BLUETOOTH: String = "org.vibeos.settings.ACTION_BLUETOOTH"

    /**
     * Resolves the Internet page intent: prefers `RamsSettings`'s dedicated Internet page when
     * installed, falling back to AOSP's Connectivity panel / Wireless settings otherwise.
     */
    fun internetIntent(context: Context): Intent {
        val ramsIntent = Intent(ACTION_RAMS_INTERNET)
            .setPackage(SETTINGS_PACKAGE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (canResolve(context, ramsIntent)) return ramsIntent

        val panelIntent = Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (canResolve(context, panelIntent)) return panelIntent

        return Intent(Settings.ACTION_WIRELESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * Resolves the Bluetooth page intent: prefers `RamsSettings`'s dedicated Bluetooth page when
     * installed, falling back to AOSP `Settings.ACTION_BLUETOOTH_SETTINGS`.
     */
    fun bluetoothIntent(context: Context): Intent {
        val ramsIntent = Intent(ACTION_RAMS_BLUETOOTH)
            .setPackage(SETTINGS_PACKAGE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (canResolve(context, ramsIntent)) return ramsIntent

        return Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun canResolve(context: Context, intent: Intent): Boolean = runCatching {
        context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
    }.onFailure { err ->
        Log.w(TAG, "Failed to resolve settings activity for ${intent.action}", err)
    }.getOrDefault(false)
}

/**
 * Trigger for `RamsLauncher` and other privileged VibeOS callers to open the single
 * SystemUI Controls overlay via `StatusBarManager.expandSettingsPanel()`.
 */
object RamsControlsTrigger {
    private const val TAG = "RamsControlsTrigger"

    fun expandControls(context: Context) {
        val sbm = context.getSystemService(StatusBarManager::class.java)
        if (sbm == null) {
            Log.e(TAG, "StatusBarManager unavailable; cannot expand Controls")
            return
        }
        runCatching {
            sbm.expandSettingsPanel()
        }.onFailure { err ->
            Log.e(TAG, "StatusBarManager.expandSettingsPanel() failed", err)
        }
    }
}

/**
 * SystemUI interactor bridge supplied by `SystemUI-core` (`RamsControlsHost`).
 *
 * Allows `RamsControlsHost` to bind `RamsControlsSheet` directly to SystemUI's Dagger singletons
 * (`ScreenBrightnessInteractor`, `SystemSettings` + `UserTracker`, `VolumeDialogController`,
 * `FlashlightInteractor` with Oplus patches 0009/0019, `ZenModeController`,
 * `AirplaneModeInteractor`, `ActivityStarter.postStartActivityDismissingKeyguard`) without
 * introducing a circular Soong dependency from `RamsSystemUILib` back onto `SystemUI-core`.
 */
@Immutable
data class RamsControlsSystemBridge(
    val onSetTemporaryBrightnessPercent: ((Int) -> Unit)? = null,
    val onSetBrightnessPercent: ((Int) -> Unit)? = null,
    val onSetAutoBrightness: ((Boolean) -> Unit)? = null,
    val onSetMediaVolumePercent: ((Int) -> Unit)? = null,
    val onSetSilence: ((Boolean) -> Unit)? = null,
    val onSetTorch: ((Boolean) -> Unit)? = null,
    val onSetFlightMode: ((Boolean) -> Unit)? = null,
    val onStartActivity: ((Intent) -> Unit)? = null,
    val oplusFlashlightCompat: Boolean? = null,
    val linearBrightnessSlider: Boolean? = null,
)

/**
 * Externally observed hardware snapshot from SystemUI interactors (`RamsControlsHost`).
 * Fields left null are supplied directly by [RamsControlsController].
 */
@Immutable
data class RamsControlsBridgeOverrides(
    val brightnessPercent: Int? = null,
    val brightnessEditable: Boolean? = null,
    val autoBrightness: Boolean? = null,
    val mediaPercent: Int? = null,
    val silenced: Boolean? = null,
    val hasTorch: Boolean? = null,
    val torchOn: Boolean? = null,
    val torchUnavailableReason: TorchUnavailableReason? = null,
    val flightMode: Boolean? = null,
)

/**
 * Direct-Boot-safe Android platform controller for `RamsControlsSheet`.
 *
 * Reads and mutates real hardware state (logging all platform errors and never faking state
 * that the OS did not confirm):
 * - **Brightness (patch 0002):** `DisplayManager` `BrightnessInfo` + `setBrightness()` using
 *   `ro.vibeos.display.brightness_slider_linear`.
 * - **Auto-brightness (owner requirement):** `Settings.System.SCREEN_BRIGHTNESS_MODE`
 *   (`AUTOMATIC` / `MANUAL`), never forcibly cleared when nudging the brightness slider.
 * - **Media volume (patch 0007):** `AudioManager.STREAM_MUSIC` across native `[min, max]`
 *   (`0..160` stepless on `macan`, `0..15`/`0..25` on other devices).
 * - **Silence (Zen mode):** `NotificationManager.setZenMode` (`ZEN_MODE_IMPORTANT_INTERRUPTIONS`).
 * - **Torch (patches 0009 & 0019):** `CameraManager` back flash with persisted strength level
 *   (`Settings.Secure.flashlight_strength_level`) via `turnOnTorchWithStrengthLevel` and thermal
 *   lockout monitoring (`Settings.System.flashlight_hide_icon` on user 0).
 * - **Flight mode:** Privileged `ConnectivityManager.setAirplaneMode(enabled)`.
 * - **Internet & Bluetooth:** Launches `RamsSettings` sub-pages (or AOSP Settings fallback) and
 *   dismisses Controls.
 */
class RamsControlsController(
    context: Context,
    private val bridge: RamsControlsSystemBridge = RamsControlsSystemBridge(),
) {
    private val appContext: Context = context.applicationContext ?: context
    private val mainHandler = Handler(Looper.getMainLooper())

    private val displayManager: DisplayManager? =
        appContext.getSystemService(DisplayManager::class.java)
    private val audioManager: AudioManager? =
        appContext.getSystemService(AudioManager::class.java)
    private val notificationManager: NotificationManager? =
        appContext.getSystemService(NotificationManager::class.java)
    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(ConnectivityManager::class.java)
    private val cameraManager: CameraManager? =
        appContext.getSystemService(CameraManager::class.java)

    private val useLinearBrightness: Boolean =
        bridge.linearBrightnessSlider
            ?: runCatching {
                SystemProperties.getBoolean(RamsControlsLogic.PROP_LINEAR_BRIGHTNESS, false)
            }.onFailure { err ->
                Log.w(TAG, "Failed to read ${RamsControlsLogic.PROP_LINEAR_BRIGHTNESS}", err)
            }.getOrDefault(false)

    private val oplusFlashlightCompat: Boolean = bridge.oplusFlashlightCompat ?: false

    private val _state = MutableStateFlow(RamsControlsState())
    val state: StateFlow<RamsControlsState> = _state.asStateFlow()

    private var started = false
    private var receiverRegistered = false
    private var settingsObserverRegistered = false
    private var displayListenerRegistered = false
    private var networkCallbackRegistered = false
    private var torchCallbackRegistered = false

    private var torchCameraId: String? = null
    private var torchDefaultLevel: Int? = null
    private var torchMaxLevel: Int? = null
    private var torchCameraInUse: Boolean = false
    private var torchThermalLocked: Boolean = false

    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> applyBatteryIntent(intent)
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> refreshFlightMode()
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> refreshSilence()
                AudioManager.VOLUME_CHANGED_ACTION,
                AudioManager.STREAM_MUTE_CHANGED_ACTION,
                -> refreshMediaVolume()
            }
        }
    }

    private val settingsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshBrightness()
            refreshAutoBrightness()
            refreshFlightMode()
            refreshSilence()
            refreshTorchThermalLockout()
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                refreshBrightness()
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshConnectivity()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
            applyNetworkCapabilities(caps)
        override fun onLost(network: Network) = refreshConnectivity()
    }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == torchCameraId) {
                torchCameraInUse = true
                updateTorchAvailability()
            }
        }

        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                torchCameraInUse = false
                _state.update { it.copy(torchOn = enabled) }
                updateTorchAvailability()
            }
        }
    }

    /** Begins observing all hardware state sources. Safe to call repeatedly. */
    fun start() {
        if (started) return
        started = true

        discoverTorchCamera()
        refreshBrightness()
        refreshAutoBrightness()
        refreshMediaVolume()
        refreshSilence()
        refreshFlightMode()
        refreshConnectivity()
        refreshTorchThermalLockout()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            addAction(AudioManager.VOLUME_CHANGED_ACTION)
            addAction(AudioManager.STREAM_MUTE_CHANGED_ACTION)
        }
        val stickyBattery = runCatching {
            appContext.registerReceiver(broadcastReceiver, filter, null, mainHandler)
        }.onSuccess {
            receiverRegistered = true
        }.onFailure { err ->
            Log.e(TAG, "Failed to register controls broadcast receiver", err)
        }.getOrNull()
        applyBatteryIntent(stickyBattery)

        registerSettingsObservers()

        displayManager?.let { dm ->
            runCatching {
                dm.registerDisplayListener(
                    displayListener,
                    mainHandler,
                    DisplayManager.EVENT_TYPE_DISPLAY_BRIGHTNESS,
                )
                displayListenerRegistered = true
            }.onFailure { err ->
                Log.e(TAG, "Failed to register display brightness listener", err)
            }
        }

        connectivityManager?.let { cm ->
            runCatching {
                cm.registerDefaultNetworkCallback(networkCallback, mainHandler)
                networkCallbackRegistered = true
            }.onFailure { err ->
                Log.e(TAG, "Failed to register default network callback", err)
            }
        }

        if (torchCameraId != null) {
            cameraManager?.let { cm ->
                runCatching {
                    cm.registerTorchCallback(torchCallback, mainHandler)
                    torchCallbackRegistered = true
                }.onFailure { err ->
                    Log.e(TAG, "Failed to register torch callback", err)
                }
            }
        }
    }

    /** Unregisters all platform receivers, observers, and callbacks cleanly. */
    fun stop() {
        if (!started) return
        started = false

        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(broadcastReceiver) }
                .onFailure { err -> Log.w(TAG, "Failed to unregister controls receiver", err) }
            receiverRegistered = false
        }
        if (settingsObserverRegistered) {
            runCatching { appContext.contentResolver.unregisterContentObserver(settingsObserver) }
                .onFailure { err -> Log.w(TAG, "Failed to unregister controls settings observer", err) }
            settingsObserverRegistered = false
        }
        if (displayListenerRegistered) {
            runCatching { displayManager?.unregisterDisplayListener(displayListener) }
                .onFailure { err -> Log.w(TAG, "Failed to unregister display listener", err) }
            displayListenerRegistered = false
        }
        if (networkCallbackRegistered) {
            runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
                .onFailure { err -> Log.w(TAG, "Failed to unregister network callback", err) }
            networkCallbackRegistered = false
        }
        if (torchCallbackRegistered) {
            runCatching { cameraManager?.unregisterTorchCallback(torchCallback) }
                .onFailure { err -> Log.w(TAG, "Failed to unregister torch callback", err) }
            torchCallbackRegistered = false
        }
    }

    /**
     * Merges externally observed SystemUI interactor values onto the controller's live
     * state so `RamsControlsHost` streams authoritative SystemUI state directly into
     * `RamsControlsSheet`.
     */
    fun mergeOverrides(overrides: RamsControlsBridgeOverrides?): RamsControlsState {
        val base = _state.value
        if (overrides == null) return base
        return base.copy(
            brightnessPercent = overrides.brightnessPercent ?: base.brightnessPercent,
            brightnessEditable = overrides.brightnessEditable ?: base.brightnessEditable,
            autoBrightness = overrides.autoBrightness ?: base.autoBrightness,
            mediaPercent = overrides.mediaPercent ?: base.mediaPercent,
            silenced = overrides.silenced ?: base.silenced,
            hasTorch = overrides.hasTorch ?: base.hasTorch,
            torchOn = overrides.torchOn ?: base.torchOn,
            torchUnavailableReason = overrides.torchUnavailableReason ?: base.torchUnavailableReason,
            flightMode = overrides.flightMode ?: base.flightMode,
        )
    }

    /** Sets screen brightness (`0..100`) without disabling Auto-brightness. */
    fun setBrightnessPercent(percent: Int, temporary: Boolean = false) {
        val clamped = percent.coerceIn(0, 100)

        val bridgeCallback = if (temporary) {
            bridge.onSetTemporaryBrightnessPercent ?: bridge.onSetBrightnessPercent
        } else {
            bridge.onSetBrightnessPercent
        }
        if (bridgeCallback != null) {
            bridgeCallback(clamped)
            return
        }

        val info = readBrightnessInfo()
        val dm = displayManager
        if (info == null || dm == null) {
            Log.e(TAG, "Cannot set brightness=$clamped: DisplayManager or BrightnessInfo unavailable")
            return
        }
        val linear = RamsControlsLogic.brightnessPercentToLinear(
            percent = clamped,
            minLinear = info.brightnessMinimum,
            maxLinear = info.brightnessMaximum,
            useLinearSlider = useLinearBrightness,
        )
        runCatching {
            if (temporary) {
                dm.setTemporaryBrightness(Display.DEFAULT_DISPLAY, linear)
            } else {
                dm.setBrightness(Display.DEFAULT_DISPLAY, linear)
            }
        }.onSuccess {
            _state.update { it.copy(brightnessPercent = clamped) }
        }.onFailure { err ->
            Log.e(TAG, "DisplayManager brightness update ($clamped%, temp=$temporary) failed", err)
            refreshBrightness()
        }
    }

    /** Toggles Auto-brightness (`Settings.System.SCREEN_BRIGHTNESS_MODE`). */
    fun setAutoBrightness(enabled: Boolean) {
        bridge.onSetAutoBrightness?.let { callback ->
            callback(enabled)
            return
        }
        val mode = if (enabled) {
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } else {
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        }
        if (putSystemIntForCurrentUser(Settings.System.SCREEN_BRIGHTNESS_MODE, mode)) {
            refreshAutoBrightness()
        }
    }

    /** Sets Media volume (`AudioManager.STREAM_MUSIC`) preserving stepless patch `0007`. */
    fun setMediaVolumePercent(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        bridge.onSetMediaVolumePercent?.let { callback ->
            callback(clamped)
            return
        }
        val am = audioManager
        if (am == null) {
            Log.e(TAG, "AudioManager unavailable; cannot set media volume=$clamped%")
            return
        }
        runCatching {
            val min = am.getStreamMinVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(min + 1)
            val index = RamsControlsLogic.percentToVolumeIndex(clamped, min, max)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        }.onSuccess {
            refreshMediaVolume()
        }.onFailure { err ->
            Log.e(TAG, "AudioManager.setStreamVolume(STREAM_MUSIC, $clamped%) failed", err)
            refreshMediaVolume()
        }
    }

    /** Toggles Silence (priority-only Do Not Disturb). */
    fun setSilence(enabled: Boolean) {
        bridge.onSetSilence?.let { callback ->
            callback(enabled)
            return
        }
        val nm = notificationManager
        if (nm == null) {
            Log.e(TAG, "NotificationManager unavailable; cannot set silence=$enabled")
            return
        }
        val zenMode = if (enabled) {
            Settings.Global.ZEN_MODE_IMPORTANT_INTERRUPTIONS
        } else {
            Settings.Global.ZEN_MODE_OFF
        }
        runCatching {
            nm.setZenMode(zenMode, null, TAG, /* fromUser = */ true)
        }.onSuccess {
            refreshSilence()
        }.onFailure { err ->
            Log.e(TAG, "NotificationManager.setZenMode($zenMode) failed", err)
            refreshSilence()
        }
    }

    /**
     * Toggles the rear torch, respecting Oplus thermal lockout (`flashlight_hide_icon`) and
     * persisted multi-level strength (`flashlight_strength_level`) from patches `0009` and `0019`.
     */
    fun setTorch(enabled: Boolean) {
        val snapshot = _state.value
        if (!RamsControlsLogic.isTorchToggleEnabled(snapshot.hasTorch, snapshot.torchUnavailableReason)) {
            return
        }
        bridge.onSetTorch?.let { callback ->
            callback(enabled)
            return
        }
        val camId = torchCameraId
        val cm = cameraManager
        if (camId == null || cm == null) {
            Log.e(TAG, "Cannot set torch=$enabled: CameraManager or torch camera ID unavailable")
            return
        }
        runCatching {
            if (enabled) {
                val saved = getSecureIntForCurrentUser(
                    RamsControlsLogic.SETTING_FLASHLIGHT_STRENGTH_LEVEL,
                    0,
                )
                val level = RamsControlsLogic.resolveTorchStrengthLevel(
                    savedLevel = saved,
                    defaultLevel = torchDefaultLevel,
                    maxLevel = torchMaxLevel,
                    oplusCompat = oplusFlashlightCompat,
                )
                if (level != null) {
                    cm.turnOnTorchWithStrengthLevel(camId, level)
                } else {
                    cm.setTorchMode(camId, true)
                }
            } else {
                cm.setTorchMode(camId, false)
            }
        }.onSuccess {
            _state.update { it.copy(torchOn = enabled) }
        }.onFailure { err ->
            Log.e(TAG, "CameraManager torch update (enabled=$enabled, cam=$camId) failed", err)
        }
    }

    /** Toggles real Flight mode using SystemUI's privileged `ConnectivityManager.setAirplaneMode`. */
    fun setFlightMode(enabled: Boolean) {
        bridge.onSetFlightMode?.let { callback ->
            callback(enabled)
            return
        }
        val cm = connectivityManager
        if (cm == null) {
            Log.e(TAG, "ConnectivityManager unavailable; cannot set flight mode=$enabled")
            return
        }
        runCatching {
            cm.setAirplaneMode(enabled)
        }.onSuccess {
            refreshFlightMode()
        }.onFailure { err ->
            Log.e(TAG, "ConnectivityManager.setAirplaneMode($enabled) failed", err)
            refreshFlightMode()
        }
    }

    /** Launches `RamsSettings` Internet page (or system fallback). */
    fun openInternet(onDismiss: () -> Unit = {}) {
        launchSettingsPage(RamsControlsIntents.internetIntent(appContext), onDismiss)
    }

    /** Launches `RamsSettings` Bluetooth page (or system fallback). */
    fun openBluetooth(onDismiss: () -> Unit = {}) {
        launchSettingsPage(RamsControlsIntents.bluetoothIntent(appContext), onDismiss)
    }

    private fun launchSettingsPage(intent: Intent, onDismiss: () -> Unit) {
        onDismiss()
        bridge.onStartActivity?.let { starter ->
            starter(intent)
            return
        }
        runCatching { appContext.startActivity(intent) }
            .onFailure { err -> Log.e(TAG, "Failed to start settings activity ${intent.action}", err) }
    }

    /** Applies a battery broadcast intent to [state]. */
    fun applyBatteryIntent(intent: Intent?) {
        if (intent == null) return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        if (level < 0 || scale <= 0) return
        val percent = ((level * 100) / scale).coerceIn(0, 100)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        _state.update { it.copy(batteryPercent = percent, charging = charging) }
    }

    /** Re-reads current screen brightness from `DisplayManager` `BrightnessInfo`. */
    fun refreshBrightness() {
        val info = readBrightnessInfo()
        if (info == null) {
            Log.w(TAG, "Display BrightnessInfo unavailable; leaving brightness state unchanged")
            return
        }
        val pct = RamsControlsLogic.brightnessLinearToPercent(
            linearValue = info.brightness,
            minLinear = info.brightnessMinimum,
            maxLinear = info.brightnessMaximum,
            useLinearSlider = useLinearBrightness,
        )
        _state.update {
            it.copy(
                brightnessPercent = pct,
                brightnessEditable = !info.isBrightnessOverrideByWindow,
            )
        }
    }

    /** Re-reads Auto-brightness mode from `Settings.System.SCREEN_BRIGHTNESS_MODE`. */
    fun refreshAutoBrightness() {
        val mode = getSystemIntForCurrentUser(
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
        )
        val automatic = mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        _state.update { it.copy(autoBrightness = automatic) }
    }

    /** Re-reads `AudioManager.STREAM_MUSIC` index across its native range (`0..160` on macan). */
    fun refreshMediaVolume() {
        val am = audioManager ?: return
        val pct = runCatching {
            val min = am.getStreamMinVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            RamsControlsLogic.volumeIndexToPercent(current, min, max)
        }.onFailure { err ->
            Log.w(TAG, "Failed to read STREAM_MUSIC volume", err)
        }.getOrNull() ?: return
        _state.update { it.copy(mediaPercent = pct) }
    }

    /** Re-reads Silence / Zen mode state. */
    fun refreshSilence() {
        val zenGlobal = runCatching {
            Settings.Global.getInt(
                appContext.contentResolver,
                Settings.Global.ZEN_MODE,
                Settings.Global.ZEN_MODE_OFF,
            )
        }.onFailure { err ->
            Log.w(TAG, "Failed to read Settings.Global.ZEN_MODE", err)
        }.getOrNull()
        val silenced = if (zenGlobal != null && zenGlobal != Settings.Global.ZEN_MODE_OFF) {
            true
        } else {
            runCatching {
                val filter = notificationManager?.currentInterruptionFilter
                    ?: NotificationManager.INTERRUPTION_FILTER_ALL
                filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
                    filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            }.onFailure { err ->
                Log.w(TAG, "Failed to read NotificationManager.currentInterruptionFilter", err)
            }.getOrDefault(false)
        }
        _state.update { it.copy(silenced = silenced) }
    }

    /** Re-reads `Settings.Global.AIRPLANE_MODE_ON`. */
    fun refreshFlightMode() {
        val on = runCatching {
            Settings.Global.getInt(
                appContext.contentResolver,
                Settings.Global.AIRPLANE_MODE_ON,
                0,
            ) == 1
        }.onFailure { err ->
            Log.w(TAG, "Failed to read Settings.Global.AIRPLANE_MODE_ON", err)
        }.getOrDefault(false)
        _state.update { it.copy(flightMode = on) }
    }

    /** Re-reads active default network transport. */
    fun refreshConnectivity() {
        val caps = runCatching {
            connectivityManager?.let { cm -> cm.getNetworkCapabilities(cm.activeNetwork) }
        }.onFailure { err ->
            Log.w(TAG, "Failed to read active network capabilities", err)
        }.getOrNull()
        applyNetworkCapabilities(caps)
    }

    /** Re-reads user 0 `flashlight_hide_icon` thermal lockout flag (patch 0019). */
    fun refreshTorchThermalLockout() {
        if (!oplusFlashlightCompat) {
            torchThermalLocked = false
            updateTorchAvailability()
            return
        }
        val hidden = runCatching {
            Settings.System.getIntForUser(
                appContext.contentResolver,
                RamsControlsLogic.SETTING_FLASHLIGHT_HIDE_ICON,
                0,
                UserHandle.USER_SYSTEM,
            ) == 1
        }.onFailure { err ->
            Log.w(TAG, "Failed to read user-0 ${RamsControlsLogic.SETTING_FLASHLIGHT_HIDE_ICON}", err)
        }.getOrDefault(false)
        torchThermalLocked = hidden
        updateTorchAvailability()
    }

    private fun applyNetworkCapabilities(caps: NetworkCapabilities?) {
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val connection = when {
            caps == null || !online -> ControlsConnection.None
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> ControlsConnection.Wifi
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> ControlsConnection.MobileData
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> ControlsConnection.Cable
            else -> ControlsConnection.Other
        }
        _state.update { it.copy(connection = connection) }
    }

    private fun discoverTorchCamera() {
        val cm = cameraManager
        if (cm == null) {
            torchCameraId = null
            _state.update { it.copy(hasTorch = false, torchOn = false) }
            return
        }
        var foundId: String? = null
        var foundDefault: Int? = null
        var foundMax: Int? = null
        runCatching {
            for (id in cm.cameraIdList) {
                val cc = cm.getCameraCharacteristics(id)
                val hasFlash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = cc.get(CameraCharacteristics.LENS_FACING)
                if (hasFlash && (facing == null || facing == CameraCharacteristics.LENS_FACING_BACK)) {
                    foundId = id
                    foundDefault = cc.get(CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL)
                    foundMax = cc.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL)
                    break
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to enumerate camera flash characteristics", err)
        }
        torchCameraId = foundId
        torchDefaultLevel = foundDefault
        torchMaxLevel = foundMax
        _state.update { it.copy(hasTorch = foundId != null) }
    }

    private fun updateTorchAvailability() {
        val reason = when {
            torchThermalLocked -> TorchUnavailableReason.HighTemperature
            torchCameraInUse -> TorchUnavailableReason.CameraInUse
            else -> TorchUnavailableReason.None
        }
        _state.update { current ->
            current.copy(
                torchUnavailableReason = reason,
                torchOn = if (reason != TorchUnavailableReason.None) false else current.torchOn,
            )
        }
    }

    private fun registerSettingsObservers() {
        val cr = appContext.contentResolver
        var anyRegistered = false
        val uris = listOf(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE),
            Settings.Global.getUriFor(Settings.Global.AIRPLANE_MODE_ON),
            Settings.Global.getUriFor(Settings.Global.ZEN_MODE),
            Settings.System.getUriFor(RamsControlsLogic.SETTING_FLASHLIGHT_HIDE_ICON),
        )
        for (uri in uris) {
            runCatching {
                cr.registerContentObserver(uri, false, settingsObserver)
                anyRegistered = true
            }.onFailure { err ->
                Log.w(TAG, "Failed to register settings observer for $uri", err)
            }
        }
        settingsObserverRegistered = anyRegistered
    }

    private fun readBrightnessInfo(): BrightnessInfo? = runCatching {
        displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.brightnessInfo
    }.onFailure { err ->
        Log.w(TAG, "Failed to read Display.brightnessInfo", err)
    }.getOrNull()

    private fun currentUserId(): Int = runCatching {
        ActivityManager.getCurrentUser()
    }.onFailure { err ->
        Log.w(TAG, "ActivityManager.getCurrentUser() failed; using process user", err)
    }.getOrElse {
        UserHandle.myUserId()
    }

    private fun getSystemIntForCurrentUser(key: String, defaultValue: Int): Int {
        val userId = currentUserId()
        return runCatching {
            Settings.System.getIntForUser(
                appContext.contentResolver,
                key,
                defaultValue,
                userId,
            )
        }.onFailure { err ->
            Log.w(TAG, "Settings.System.getIntForUser($key, user=$userId) failed", err)
        }.getOrDefault(defaultValue)
    }

    private fun putSystemIntForCurrentUser(key: String, value: Int): Boolean {
        val userId = currentUserId()
        return runCatching {
            Settings.System.putIntForUser(
                appContext.contentResolver,
                key,
                value,
                userId,
            )
        }.onFailure { err ->
            Log.e(TAG, "Settings.System.putIntForUser($key=$value, user=$userId) failed", err)
        }.getOrDefault(false)
    }

    private fun getSecureIntForCurrentUser(key: String, defaultValue: Int): Int {
        val userId = currentUserId()
        return runCatching {
            Settings.Secure.getIntForUser(
                appContext.contentResolver,
                key,
                defaultValue,
                userId,
            )
        }.onFailure { err ->
            Log.w(TAG, "Settings.Secure.getIntForUser($key, user=$userId) failed", err)
        }.getOrDefault(defaultValue)
    }

    companion object {
        private const val TAG = "RamsControlsController"
    }
}

/** Remembers and lifecycle-manages a [RamsControlsController]. */
@Composable
fun rememberRamsControlsController(
    bridge: RamsControlsSystemBridge = RamsControlsSystemBridge(),
): RamsControlsController {
    val context = LocalContext.current
    val controller = remember(context.applicationContext, bridge) {
        RamsControlsController(context, bridge)
    }
    DisposableEffect(controller) {
        controller.start()
        onDispose { controller.stop() }
    }
    return controller
}
