/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.controls

import android.Manifest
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
import kotlin.math.roundToInt

/**
 * Public intent and broadcast contract shared between SystemUI (`RamsControlsSheet`),
 * `RamsLauncher`, and `RamsSettings` (P4.1).
 */
object RamsControlsIntents {
    /**
     * Internal privileged broadcast action for opening the SystemUI Controls overlay when a
     * caller cannot invoke `StatusBarManager.expandSettingsPanel()` directly.
     * Protected by `android.permission.STATUS_BAR`.
     */
    const val ACTION_EXPAND_CONTROLS: String = "org.vibeos.rams.systemui.ACTION_EXPAND_CONTROLS"
    const val PERMISSION_EXPAND_CONTROLS: String = Manifest.permission.STATUS_BAR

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
    }.getOrDefault(false)
}

/**
 * Convenience trigger for `RamsLauncher` and other privileged VibeOS callers to open the single
 * SystemUI Controls overlay via `StatusBarManager.expandSettingsPanel()`, with a privileged
 * broadcast fallback (`ACTION_EXPAND_CONTROLS`) if `StatusBarManager` is unavailable.
 */
object RamsControlsTrigger {
    fun expandControls(context: Context) {
        val expanded = runCatching {
            val sbm = context.getSystemService(StatusBarManager::class.java)
            if (sbm != null) {
                sbm.expandSettingsPanel()
                true
            } else {
                false
            }
        }.getOrDefault(false)

        if (!expanded) {
            runCatching {
                context.sendBroadcast(
                    Intent(RamsControlsIntents.ACTION_EXPAND_CONTROLS)
                        .setPackage("com.android.systemui"),
                    RamsControlsIntents.PERMISSION_EXPAND_CONTROLS,
                )
            }
        }
    }
}

/**
 * BroadcastReceiver hook registered by SystemUI (P3.7) to forward
 * [RamsControlsIntents.ACTION_EXPAND_CONTROLS] into the Controls sheet / QuickSettings scene.
 */
class RamsControlsExpandReceiver(
    private val onExpand: () -> Unit,
) : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == RamsControlsIntents.ACTION_EXPAND_CONTROLS) {
            onExpand()
        }
    }

    companion object {
        fun register(context: Context, onExpand: () -> Unit): RamsControlsExpandReceiver {
            val receiver = RamsControlsExpandReceiver(onExpand)
            val filter = IntentFilter(RamsControlsIntents.ACTION_EXPAND_CONTROLS)
            context.registerReceiver(
                receiver,
                filter,
                RamsControlsIntents.PERMISSION_EXPAND_CONTROLS,
                Handler(Looper.getMainLooper()),
                Context.RECEIVER_EXPORTED,
            )
            return receiver
        }
    }
}

/**
 * Optional SystemUI interactor bridge supplied by P3.7 (`SystemUI-core`).
 *
 * Allows `P3.7` to bind `RamsControlsSheet` directly to SystemUI's Dagger singletons
 * (`ScreenBrightnessInteractor`, `FlashlightInteractor` with Oplus patches 0009/0019,
 * `ZenModeController`, `ActivityStarter.postStartActivityDismissingKeyguard`) without introducing
 * a circular Soong dependency from `RamsSystemUILib` back onto `SystemUI-core`.
 *
 * Any null callback falls back seamlessly to [RamsControlsController]'s Direct-Boot-safe Android
 * platform implementation.
 */
@Immutable
data class RamsControlsSystemBridge(
    val onSetTemporaryBrightnessPercent: ((Int) -> Unit)? = null,
    val onSetBrightnessPercent: ((Int) -> Unit)? = null,
    val onSetAutoBrightness: ((Boolean) -> Unit)? = null,
    val onSetSilence: ((Boolean) -> Unit)? = null,
    val onSetTorch: ((Boolean) -> Unit)? = null,
    val onSetFlightMode: ((Boolean) -> Unit)? = null,
    val onStartActivity: ((Intent) -> Unit)? = null,
    val oplusFlashlightCompat: Boolean? = null,
    val linearBrightnessSlider: Boolean? = null,
)

/**
 * Optional externally pushed hardware snapshot from SystemUI interactors (P3.7).
 * Fields left null are supplied directly by [RamsControlsController].
 */
@Immutable
data class RamsControlsBridgeOverrides(
    val brightnessPercent: Int? = null,
    val brightnessEditable: Boolean? = null,
    val silenced: Boolean? = null,
    val hasTorch: Boolean? = null,
    val torchOn: Boolean? = null,
    val torchUnavailableReason: TorchUnavailableReason? = null,
)

/**
 * Direct-Boot-safe Android platform controller for `RamsControlsSheet`.
 *
 * Reads and mutates real hardware state:
 * - **Brightness (patch 0002):** `DisplayManager` `BrightnessInfo` + `setBrightness()` using
 *   `ro.vibeos.display.brightness_slider_linear` (with `Settings.System.SCREEN_BRIGHTNESS` fallback
 *   when `BrightnessInfo` is absent in host Robolectric environments).
 * - **Auto-brightness (owner requirement):** `Settings.System.SCREEN_BRIGHTNESS_MODE`
 *   (`AUTOMATIC` / `MANUAL`), never forcibly cleared when nudging the brightness slider.
 * - **Media volume (patch 0007):** `AudioManager.STREAM_MUSIC` across native `[min, max]`
 *   (`0..160` stepless on `macan`, `0..15`/`0..25` on other devices).
 * - **Silence (Zen mode):** `NotificationManager` priority-only DND (`ZEN_MODE_IMPORTANT_INTERRUPTIONS`).
 * - **Torch (patches 0009 & 0019):** `CameraManager` back flash with persisted strength level
 *   (`Settings.Secure.flashlight_strength_level`) via `turnOnTorchWithStrengthLevel` and thermal
 *   lockout monitoring (`Settings.System.flashlight_hide_icon` on user 0).
 * - **Flight mode:** Privileged `ConnectivityManager.setAirplaneMode(enabled)` (with safe
 *   `Settings.Global.AIRPLANE_MODE_ON` fallback in unprivileged tests).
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
            }.getOrDefault(false)

    private val oplusFlashlightCompat: Boolean =
        bridge.oplusFlashlightCompat ?: readOplusFlashlightCompatFlag()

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
            }
        }

        connectivityManager?.let { cm ->
            runCatching {
                cm.registerDefaultNetworkCallback(networkCallback, mainHandler)
                networkCallbackRegistered = true
            }
        }

        if (torchCameraId != null) {
            cameraManager?.let { cm ->
                runCatching {
                    cm.registerTorchCallback(torchCallback, mainHandler)
                    torchCallbackRegistered = true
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
            receiverRegistered = false
        }
        if (settingsObserverRegistered) {
            runCatching { appContext.contentResolver.unregisterContentObserver(settingsObserver) }
            settingsObserverRegistered = false
        }
        if (displayListenerRegistered) {
            runCatching { displayManager?.unregisterDisplayListener(displayListener) }
            displayListenerRegistered = false
        }
        if (networkCallbackRegistered) {
            runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
            networkCallbackRegistered = false
        }
        if (torchCallbackRegistered) {
            runCatching { cameraManager?.unregisterTorchCallback(torchCallback) }
            torchCallbackRegistered = false
        }
    }

    /**
     * Merges optional externally observed SystemUI interactor values onto the controller's live
     * state so P3.7 can stream `ScreenBrightnessInteractor` / `FlashlightInteractor` /
     * `ZenModeController` directly into `RamsControlsSheet`.
     */
    fun mergeOverrides(overrides: RamsControlsBridgeOverrides?): RamsControlsState {
        val base = _state.value
        if (overrides == null) return base
        return base.copy(
            brightnessPercent = overrides.brightnessPercent ?: base.brightnessPercent,
            brightnessEditable = overrides.brightnessEditable ?: base.brightnessEditable,
            silenced = overrides.silenced ?: base.silenced,
            hasTorch = overrides.hasTorch ?: base.hasTorch,
            torchOn = overrides.torchOn ?: base.torchOn,
            torchUnavailableReason = overrides.torchUnavailableReason ?: base.torchUnavailableReason,
        )
    }

    /** Sets screen brightness (`0..100`) without disabling Auto-brightness. */
    fun setBrightnessPercent(percent: Int, temporary: Boolean = false) {
        val clamped = percent.coerceIn(0, 100)
        _state.update { it.copy(brightnessPercent = clamped) }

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
        if (info != null && dm != null) {
            val linear = RamsControlsLogic.brightnessPercentToLinear(
                percent = clamped,
                minLinear = info.brightnessMinimum,
                maxLinear = info.brightnessMaximum,
                useLinearSlider = useLinearBrightness,
            )
            val applied = runCatching {
                if (temporary) {
                    dm.setTemporaryBrightness(Display.DEFAULT_DISPLAY, linear)
                } else {
                    dm.setBrightness(Display.DEFAULT_DISPLAY, linear)
                }
                true
            }.getOrDefault(false)
            if (applied) return
        }

        // Fallback for environments where Display.brightnessInfo is unavailable (e.g. Robolectric).
        val rawInt = ((clamped * 255f) / 100f).roundToInt().coerceIn(1, 255)
        putSystemIntForCurrentUser(Settings.System.SCREEN_BRIGHTNESS, rawInt)
    }

    /** Toggles Auto-brightness (`Settings.System.SCREEN_BRIGHTNESS_MODE`). */
    fun setAutoBrightness(enabled: Boolean) {
        _state.update { it.copy(autoBrightness = enabled) }
        bridge.onSetAutoBrightness?.let { callback ->
            callback(enabled)
            return
        }
        val mode = if (enabled) {
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } else {
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        }
        putSystemIntForCurrentUser(Settings.System.SCREEN_BRIGHTNESS_MODE, mode)
    }

    /** Sets Media volume (`AudioManager.STREAM_MUSIC`) preserving stepless patch `0007`. */
    fun setMediaVolumePercent(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        _state.update { it.copy(mediaPercent = clamped) }
        val am = audioManager ?: return
        runCatching {
            val min = am.getStreamMinVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(min + 1)
            val index = RamsControlsLogic.percentToVolumeIndex(clamped, min, max)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        }
    }

    /** Toggles Silence (priority-only Do Not Disturb). */
    fun setSilence(enabled: Boolean) {
        _state.update { it.copy(silenced = enabled) }
        bridge.onSetSilence?.let { callback ->
            callback(enabled)
            return
        }
        val nm = notificationManager ?: return
        val zenMode = if (enabled) {
            Settings.Global.ZEN_MODE_IMPORTANT_INTERRUPTIONS
        } else {
            Settings.Global.ZEN_MODE_OFF
        }
        val applied = runCatching {
            nm.setZenMode(zenMode, null, TAG, /* fromUser = */ true)
            true
        }.getOrDefault(false)
        if (!applied) {
            runCatching {
                nm.setInterruptionFilter(
                    if (enabled) {
                        NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    } else {
                        NotificationManager.INTERRUPTION_FILTER_ALL
                    },
                )
            }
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
            _state.update { it.copy(torchOn = enabled) }
            callback(enabled)
            return
        }
        val camId = torchCameraId ?: return
        val cm = cameraManager ?: return
        val applied = runCatching {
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
            true
        }.getOrDefault(false)
        if (applied) {
            _state.update { it.copy(torchOn = enabled) }
        }
    }

    /** Toggles real Flight mode using SystemUI's privileged `ConnectivityManager.setAirplaneMode`. */
    fun setFlightMode(enabled: Boolean) {
        _state.update { it.copy(flightMode = enabled) }
        bridge.onSetFlightMode?.let { callback ->
            callback(enabled)
            return
        }
        val applied = runCatching {
            connectivityManager?.setAirplaneMode(enabled)
            connectivityManager != null
        }.getOrDefault(false)
        if (!applied) {
            runCatching {
                Settings.Global.putInt(
                    appContext.contentResolver,
                    Settings.Global.AIRPLANE_MODE_ON,
                    if (enabled) 1 else 0,
                )
            }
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

    /** Re-reads current screen brightness from `DisplayManager` (or `Settings.System` fallback). */
    fun refreshBrightness() {
        val info = readBrightnessInfo()
        if (info != null) {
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
            return
        }
        val raw = getSystemIntForCurrentUser(Settings.System.SCREEN_BRIGHTNESS, 128)
        val pct = ((raw * 100f) / 255f).roundToInt().coerceIn(0, 100)
        _state.update { it.copy(brightnessPercent = pct, brightnessEditable = true) }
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
        }.getOrNull()
        val silenced = if (zenGlobal != null && zenGlobal != Settings.Global.ZEN_MODE_OFF) {
            true
        } else {
            runCatching {
                val filter = notificationManager?.currentInterruptionFilter
                    ?: NotificationManager.INTERRUPTION_FILTER_ALL
                filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
                    filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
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
        }.getOrDefault(false)
        _state.update { it.copy(flightMode = on) }
    }

    /** Re-reads active default network transport. */
    fun refreshConnectivity() {
        val caps = runCatching {
            connectivityManager?.let { cm -> cm.getNetworkCapabilities(cm.activeNetwork) }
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
        }.getOrElse {
            runCatching {
                Settings.System.getInt(
                    appContext.contentResolver,
                    RamsControlsLogic.SETTING_FLASHLIGHT_HIDE_ICON,
                    0,
                ) == 1
            }.getOrDefault(false)
        }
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
            }
        }
        settingsObserverRegistered = anyRegistered
    }

    private fun readBrightnessInfo(): BrightnessInfo? = runCatching {
        displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.brightnessInfo
    }.getOrNull()

    private fun readOplusFlashlightCompatFlag(): Boolean = runCatching {
        val res = appContext.resources
        val id = res.getIdentifier("config_flashlightOplusCompat", "bool", appContext.packageName)
        if (id != 0) res.getBoolean(id) else false
    }.getOrDefault(false)

    private fun currentUserId(): Int = runCatching {
        ActivityManager.getCurrentUser()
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
        }.getOrElse {
            runCatching {
                Settings.System.getInt(appContext.contentResolver, key, defaultValue)
            }.getOrDefault(defaultValue)
        }
    }

    private fun putSystemIntForCurrentUser(key: String, value: Int) {
        val userId = currentUserId()
        val applied = runCatching {
            Settings.System.putIntForUser(
                appContext.contentResolver,
                key,
                value,
                userId,
            )
        }.getOrDefault(false)
        if (!applied) {
            runCatching {
                Settings.System.putInt(appContext.contentResolver, key, value)
            }
        }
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
        }.getOrElse {
            runCatching {
                Settings.Secure.getInt(appContext.contentResolver, key, defaultValue)
            }.getOrDefault(defaultValue)
        }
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
