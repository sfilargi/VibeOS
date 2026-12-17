/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.statusbar

import android.app.StatusBarManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Snapshot of live Android platform state observed by [RamsStatusLineController].
 *
 * Uses only Direct-Boot-safe APIs (sticky battery broadcast, `Settings.Global`,
 * `ConnectivityManager`, `TelecomManager`, system clock) so it is safe to run in
 * SystemUI before FBE Credential-Encrypted storage unlocks.
 */
@Immutable
data class RamsStatusLineSystemState(
    val now: LocalDateTime = LocalDateTime.now(),
    val batteryPercent: Int = -1,
    val charging: Boolean = false,
    val flightMode: Boolean = false,
    val online: Boolean = true,
    val telecomInCall: Boolean = false,
    val telecomCallStartTimeMs: Long? = null,
)

/**
 * Bridge snapshot supplied by SystemUI's `OngoingCallInteractor` in P3.7.
 *
 * Keeps `RamsSystemUILib` decoupled from `SystemUI-core` while preserving exact
 * ongoing-call visibility (`!isCallUiVisible`), notification start time, and
 * optional custom return-to-call callback (falling back to
 * `TelecomManager.showInCallScreen(false)`).
 */
@Immutable
data class OngoingCallBridgeState(
    val isInCall: Boolean = false,
    val startTimeMs: Long = 0L,
    val isCallUiVisible: Boolean = false,
    val onReturnToCall: (() -> Unit)? = null,
)

/**
 * Observes live clock, battery, flight mode, connectivity, and telecom call state
 * for [LiveRamsStatusLine], and dispatches Controls-open and return-to-call actions.
 */
class RamsStatusLineController(
    context: Context,
    private val clockNow: () -> LocalDateTime = { LocalDateTime.now() },
    private val epochMillisNow: () -> Long = { System.currentTimeMillis() },
) {
    private val appContext: Context = context.applicationContext ?: context
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(RamsStatusLineSystemState(now = clockNow()))
    val state: StateFlow<RamsStatusLineSystemState> = _state.asStateFlow()

    private var started = false
    private var receiverRegistered = false
    private var observerRegistered = false
    private var networkCallbackRegistered = false

    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(ConnectivityManager::class.java)
    private val telecomManager: TelecomManager? =
        appContext.getSystemService(TelecomManager::class.java)
    private val statusBarManager: StatusBarManager? =
        appContext.getSystemService(StatusBarManager::class.java)

    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> applyBatteryIntent(intent)
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> refreshFlightMode()
                Intent.ACTION_TIME_TICK,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_LOCALE_CHANGED,
                -> refreshClock()
                TelephonyManager.ACTION_PHONE_STATE_CHANGED -> refreshTelecomCallState()
            }
        }
    }

    private val airplaneModeObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshFlightMode()
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshConnectivity()
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            applyNetworkCapabilities(caps)
        }

        override fun onLost(network: Network) {
            refreshConnectivity()
        }
    }

    /** Begins observing system status sources. Safe to call repeatedly. */
    fun start() {
        if (started) return
        started = true

        refreshClock()
        refreshFlightMode()
        refreshConnectivity()
        refreshTelecomCallState()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_LOCALE_CHANGED)
            addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        }
        val stickyBattery = runCatching {
            appContext.registerReceiver(
                broadcastReceiver,
                filter,
                /* broadcastPermission = */ null,
                mainHandler,
            )
        }.onSuccess {
            receiverRegistered = true
        }.onFailure { err ->
            Log.e(TAG, "Failed to register status-line broadcast receiver", err)
        }.getOrNull()
        applyBatteryIntent(stickyBattery)

        runCatching {
            appContext.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.AIRPLANE_MODE_ON),
                /* notifyForDescendants = */ false,
                airplaneModeObserver,
            )
            observerRegistered = true
        }.onFailure { err ->
            Log.e(TAG, "Failed to register airplane mode observer", err)
        }

        connectivityManager?.let { cm ->
            runCatching {
                cm.registerDefaultNetworkCallback(networkCallback, mainHandler)
                networkCallbackRegistered = true
            }.onFailure { err ->
                Log.e(TAG, "Failed to register default network callback", err)
            }
        }
    }

    /** Stops all receivers, observers, and callbacks cleanly. */
    fun stop() {
        if (!started) return
        started = false

        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(broadcastReceiver) }
                .onFailure { err -> Log.w(TAG, "Failed to unregister status-line receiver", err) }
            receiverRegistered = false
        }
        if (observerRegistered) {
            runCatching { appContext.contentResolver.unregisterContentObserver(airplaneModeObserver) }
                .onFailure { err -> Log.w(TAG, "Failed to unregister airplane mode observer", err) }
            observerRegistered = false
        }
        if (networkCallbackRegistered) {
            runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
                .onFailure { err -> Log.w(TAG, "Failed to unregister default network callback", err) }
            networkCallbackRegistered = false
        }
    }

    /** Expands the Quick Settings / Controls panel via platform [StatusBarManager]. */
    fun openControls() {
        val sbm = statusBarManager
        if (sbm == null) {
            Log.e(TAG, "StatusBarManager unavailable; cannot expand Controls")
            return
        }
        runCatching { sbm.expandSettingsPanel() }
            .onFailure { err -> Log.e(TAG, "StatusBarManager.expandSettingsPanel() failed", err) }
    }

    /** Returns the user to the active call screen via [TelecomManager.showInCallScreen]. */
    fun returnToCall() {
        val tm = telecomManager
        if (tm == null) {
            Log.e(TAG, "TelecomManager unavailable; cannot show in-call screen")
            return
        }
        runCatching { tm.showInCallScreen(/* showDialpad = */ false) }
            .onFailure { err -> Log.e(TAG, "TelecomManager.showInCallScreen() failed", err) }
    }

    /** Refreshes the wall-clock timestamp immediately. */
    fun refreshClock() {
        val now = clockNow()
        _state.update { it.copy(now = now) }
    }

    /** Applies a battery sticky/broadcast intent to the observed state. */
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

    /** Re-reads `Settings.Global.AIRPLANE_MODE_ON` immediately. */
    fun refreshFlightMode() {
        val flightMode = runCatching {
            Settings.Global.getInt(
                appContext.contentResolver,
                Settings.Global.AIRPLANE_MODE_ON,
                0,
            ) == 1
        }.onFailure { err ->
            Log.w(TAG, "Failed to read AIRPLANE_MODE_ON", err)
        }.getOrDefault(false)
        _state.update { it.copy(flightMode = flightMode) }
    }

    /** Re-reads default network internet capability immediately. */
    fun refreshConnectivity() {
        val caps = runCatching {
            connectivityManager?.let { cm -> cm.getNetworkCapabilities(cm.activeNetwork) }
        }.onFailure { err ->
            Log.w(TAG, "Failed to read active network capabilities", err)
        }.getOrNull()
        applyNetworkCapabilities(caps)
    }

    private fun applyNetworkCapabilities(caps: NetworkCapabilities?) {
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        _state.update { it.copy(online = online) }
    }

    /**
     * Re-reads `TelecomManager.isInCall` immediately.
     *
     * Never invents a call connect timestamp when only `isInCall` is known (real call
     * start times come from SystemUI's `OngoingCallInteractor`); `RamsStatusLineLogic`
     * renders `"On a call"` without a timer whenever `telecomCallStartTimeMs` is null.
     */
    fun refreshTelecomCallState() {
        val inCall = runCatching { telecomManager?.isInCall == true }
            .onFailure { err -> Log.w(TAG, "Failed to query TelecomManager.isInCall", err) }
            .getOrDefault(false)
        _state.update { current ->
            current.copy(
                telecomInCall = inCall,
                telecomCallStartTimeMs = null,
            )
        }
    }

    companion object {
        private const val TAG = "RamsStatusLineController"
    }
}

/** Remembers and lifecycle-manages a [RamsStatusLineController]. */
@Composable
fun rememberRamsStatusLineController(): RamsStatusLineController {
    val context = LocalContext.current
    val controller = remember(context.applicationContext) {
        RamsStatusLineController(context)
    }
    DisposableEffect(controller) {
        controller.start()
        onDispose { controller.stop() }
    }
    return controller
}
