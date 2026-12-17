/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.vibeos.rams.design.RamsScreen

/**
 * Primary Settings activity for RamsOS (`org.vibeos.settings`).
 *
 * Handles launcher entry (`ACTION_MAIN`) plus direct sub-page jumps from `RamsControls`
 * (`org.vibeos.settings.ACTION_INTERNET`, `ACTION_BLUETOOTH`, `ACTION_HARDWARE`).
 * External `android.settings.*` intents and `.FallbackHome` remain handled by AOSP
 * `com.android.settings` (styled in Paper by `VibeOSRamsSettingsRes`).
 */
class SettingsActivity : ComponentActivity() {

    private lateinit var repo: SettingsRepository
    private val mainHandler = Handler(Looper.getMainLooper())

    private var route: SettingsRoute by mutableStateOf(SettingsRoute.Main)
    private var launchedDirectly: Boolean = false
    private var wifiScanning: Boolean = false
    private var wifiError: String? = null
    private var uiState: SettingsUiState by mutableStateOf(SettingsUiState())

    private val confirmEraseLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && repo.canErasePhone()) {
                repo.erasePhone()
            }
        }

    private val settingsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshState()
        }
    }

    private val systemReceiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiManager.SCAN_RESULTS_AVAILABLE_ACTION -> {
                    wifiScanning = false
                    refreshState()
                }
                BluetoothDevice.ACTION_FOUND -> {
                    val dev = intent.getParcelableExtra(
                        BluetoothDevice.EXTRA_DEVICE,
                        BluetoothDevice::class.java,
                    )
                    if (dev != null) {
                        repo.recordDiscoveredBluetoothDevice(dev)
                        refreshState()
                    }
                }
                else -> refreshState()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SettingsLauncherMigration.runIfNeeded(this)
        repo = SettingsRepository(applicationContext)
        applyIntentRoute(intent)
        refreshState()

        setContent {
            BackHandler(enabled = route != SettingsRoute.Main) {
                navigateBack()
            }
            RamsScreen {
                when (val current = route) {
                    SettingsRoute.Main -> SettingsMainContent(
                        state = uiState,
                        onOpenDisplay = { route = SettingsRoute.Display },
                        onOpenSound = { route = SettingsRoute.Sound },
                        onToggleSilence = { on ->
                            repo.setSilenceOn(on)
                            refreshState()
                        },
                        onOpenInternet = {
                            wifiError = null
                            route = SettingsRoute.Internet
                            if (uiState.internet.wifiEnabled) {
                                wifiScanning = repo.startWifiScan()
                                refreshState()
                            }
                        },
                        onToggleFlightMode = { on ->
                            repo.setFlightModeOn(on)
                            refreshState()
                        },
                        onOpenBluetooth = {
                            route = SettingsRoute.Bluetooth
                            refreshState()
                        },
                        onOpenKeyboard = { route = SettingsRoute.Keyboard },
                        onOpenLock = { route = SettingsRoute.Lock },
                        onOpenHardware = { route = SettingsRoute.Hardware },
                        onOpenAbout = { route = SettingsRoute.About },
                        onOpenMoreSettings = { repo.launchMoreSettings() },
                        onClose = { finish() },
                    )
                    SettingsRoute.Display -> SettingsDisplayContent(
                        state = uiState.display,
                        onBack = { navigateBack() },
                        onBrightnessChange = { pct ->
                            repo.setBrightnessPercent(pct)
                            uiState = uiState.copy(display = uiState.display.copy(brightnessPercent = pct))
                        },
                        onAutoBrightnessToggle = { on ->
                            repo.setAutoBrightness(on)
                            refreshState()
                        },
                        onAdaptiveToneToggle = { on ->
                            repo.setAdaptiveTone(on)
                            refreshState()
                        },
                        onOpenColorTemperature = { repo.launchScreenColorTemperature() },
                        onScreenOffChoose = { idx ->
                            repo.setScreenOffChoice(idx)
                            refreshState()
                        },
                        onTextSizeChoose = { idx ->
                            repo.setTextSizeChoice(idx)
                            refreshState()
                        },
                    )
                    SettingsRoute.Sound -> SettingsSoundContent(
                        state = uiState.sound,
                        onBack = { navigateBack() },
                        onRingingChange = { pct ->
                            repo.setStreamPercent(AudioManager.STREAM_RING, pct)
                            uiState = uiState.copy(sound = uiState.sound.copy(ringingPercent = pct))
                        },
                        onMediaChange = { pct ->
                            repo.setStreamPercent(AudioManager.STREAM_MUSIC, pct)
                            uiState = uiState.copy(sound = uiState.sound.copy(mediaPercent = pct))
                        },
                        onAlarmsChange = { pct ->
                            repo.setStreamPercent(AudioManager.STREAM_ALARM, pct)
                            uiState = uiState.copy(sound = uiState.sound.copy(alarmsPercent = pct))
                        },
                        onVibrateToggle = { on ->
                            repo.setVibrateOn(on)
                            refreshState()
                        },
                        onKeySoundsToggle = { on ->
                            repo.setKeySoundsOn(on)
                            refreshState()
                        },
                    )
                    SettingsRoute.Keyboard -> SettingsKeyboardContent(
                        state = uiState.keyboard,
                        onBack = { navigateBack() },
                        onEnglishToggle = { on ->
                            repo.setKeyboardLanguageEnabled(RamsKeyboardSettingsContract.LANG_EN, on)
                            refreshState()
                        },
                        onGreekToggle = { on ->
                            repo.setKeyboardLanguageEnabled(RamsKeyboardSettingsContract.LANG_EL, on)
                            refreshState()
                        },
                        onWordSuggestionsToggle = { on ->
                            repo.setWordSuggestionsOn(on)
                            refreshState()
                        },
                        onClipboardHistoryToggle = { on ->
                            repo.setClipboardHistoryOn(on)
                            refreshState()
                        },
                    )
                    SettingsRoute.Lock -> SettingsLockContent(
                        state = uiState.lock,
                        onBack = { navigateBack() },
                        onLockAfterChoose = { idx ->
                            repo.setLockAfterChoice(idx)
                            refreshState()
                        },
                        onChangePin = { repo.launchChangePin() },
                        onFingerprint = { repo.launchFingerprintEnroll() },
                        onPasswordsAndPasskeys = { repo.launchCredentialProviderSettings() },
                    )
                    SettingsRoute.About -> SettingsAboutContent(
                        state = uiState.about,
                        onBack = { navigateBack() },
                        onSystemUpdate = { repo.launchSystemUpdate() },
                        onOpenLicences = { route = SettingsRoute.Licences },
                        onOpenErase = {
                            if (uiState.about.canErasePhone) {
                                route = SettingsRoute.Erase
                            }
                        },
                    )
                    SettingsRoute.Erase -> SettingsEraseContent(
                        onBack = { route = SettingsRoute.About },
                        onConfirmErase = { requestErasePhone() },
                    )
                    SettingsRoute.Licences -> SettingsLicencesContent(
                        onBack = { route = SettingsRoute.About },
                        onOpenSystemNotices = { repo.launchSystemLicenses() },
                    )
                    SettingsRoute.Internet -> SettingsInternetContent(
                        state = uiState.internet,
                        onBack = { navigateBack() },
                        onToggleWifi = { on ->
                            wifiError = null
                            repo.setWifiEnabled(on)
                            if (on) wifiScanning = repo.startWifiScan()
                            refreshState()
                        },
                        onScanWifi = {
                            wifiError = null
                            wifiScanning = repo.startWifiScan()
                            refreshState()
                        },
                        onSelectWifiNetwork = { net ->
                            wifiError = null
                            if (!net.connected) {
                                when {
                                    net.savedNetworkId != null -> {
                                        repo.connectSavedWifi(net.savedNetworkId) { ok ->
                                            mainHandler.post {
                                                wifiError = if (ok) null else "Could not connect to ${net.ssid}."
                                                refreshState()
                                            }
                                        }
                                    }
                                    WifiSecuritySupport.isEnterprise(net.authKind) -> {
                                        if (!repo.launchWifiSettings()) {
                                            wifiError = "Could not open Wi-Fi settings for ${net.ssid}."
                                            refreshState()
                                        }
                                    }
                                    !WifiSecuritySupport.requiresPassword(net.authKind) -> {
                                        repo.connectWifi(net.ssid, null, net.securityTypes) { ok ->
                                            mainHandler.post {
                                                wifiError = if (ok) null else "Could not connect to ${net.ssid}."
                                                refreshState()
                                            }
                                        }
                                    }
                                    else -> {
                                        route = SettingsRoute.WifiConnect(
                                            ssid = net.ssid,
                                            secured = true,
                                            securityTypes = net.securityTypes,
                                        )
                                    }
                                }
                            }
                        },
                        onForgetWifi = { ssid ->
                            repo.forgetWifi(ssid)
                            refreshState()
                        },
                        onToggleMobileData = { on ->
                            repo.setMobileDataEnabled(on)
                            refreshState()
                        },
                        onOpenEsimManager = { repo.launchEsimManager() },
                        onOpenEsimSwitch = {
                            repo.launchComponent(
                                MacanHardwareKeys.PKG_ESIM_SWITCH,
                                MacanHardwareKeys.ACT_ESIM_SWITCH,
                            )
                        },
                        onOpenMoreNetwork = { repo.launchMoreNetworkSettings() },
                    )
                    is SettingsRoute.WifiConnect -> SettingsWifiConnectContent(
                        ssid = current.ssid,
                        secured = current.secured,
                        securityTypes = current.securityTypes,
                        onBack = { route = SettingsRoute.Internet },
                        onConnect = { password ->
                            repo.connectWifi(current.ssid, password, current.securityTypes) { ok ->
                                mainHandler.post {
                                    wifiError = if (ok) null else "Could not connect to ${current.ssid}."
                                    route = SettingsRoute.Internet
                                    refreshState()
                                }
                            }
                        },
                    )
                    SettingsRoute.Bluetooth -> SettingsBluetoothContent(
                        state = uiState.bluetooth,
                        onBack = { navigateBack() },
                        onToggleBluetooth = { on ->
                            repo.setBluetoothEnabled(on)
                            refreshState()
                        },
                        onScan = {
                            repo.startBluetoothDiscovery()
                            refreshState()
                        },
                        onPairDevice = { dev ->
                            repo.pairBluetoothDevice(dev.address)
                            refreshState()
                        },
                        onForgetDevice = { dev ->
                            repo.forgetBluetoothDevice(dev.address)
                            refreshState()
                        },
                    )
                    SettingsRoute.Hardware -> SettingsHardwareContent(
                        state = uiState.hardware,
                        onBack = { navigateBack() },
                        onToggleChargeLimit = { on -> repo.setChargeLimitOn(on); refreshState() },
                        onToggleBypassCharging = { on -> repo.setBypassChargingOn(on); refreshState() },
                        onToggleOtg = { on -> repo.setOtgOn(on); refreshState() },
                        onOpenChargeSettings = {
                            repo.launchComponent(
                                MacanHardwareKeys.PKG_CHARGING,
                                MacanHardwareKeys.ACT_CHARGE_SETTINGS,
                            )
                        },
                        onOpenPlusKey = { repo.launchPlusKeySettings() },
                        onToggleDoubleTapWake = { on -> repo.setDoubleTapWakeOn(on); refreshState() },
                        onToggleGloveMode = { on -> repo.setGloveModeOn(on); refreshState() },
                        onToggleRainTouch = { on -> repo.setRainTouchOn(on); refreshState() },
                        onToggleRaiseToWake = { on -> repo.setRaiseToWakeOn(on); refreshState() },
                        onToggleVolumeKeyCamera = { on -> repo.setVolumeKeyCameraOn(on); refreshState() },
                        onToggleTouchHaptics = { on -> repo.setTouchHapticsOn(on); refreshState() },
                        onTouchStrengthChange = { pct ->
                            repo.setTouchStrengthPercent(pct)
                            uiState = uiState.copy(
                                hardware = uiState.hardware.copy(touchStrengthPercent = pct),
                            )
                        },
                        onToggleMultiSounds = { on -> repo.setMultiSoundsOn(on); refreshState() },
                        onToggleRingBtOnly = { on -> repo.setRingBtOnlyOn(on); refreshState() },
                        onToggleMuteOnCall = { on -> repo.setMuteOnCallOn(on); refreshState() },
                        onOpenAudioSettings = {
                            repo.launchComponent(
                                MacanHardwareKeys.PKG_AUDIO,
                                MacanHardwareKeys.ACT_AUDIO_SETTINGS,
                            )
                        },
                        onChooseNfcSe = { se -> repo.setNfcActiveSe(se); refreshState() },
                        onOpenNfcSeSettings = {
                            repo.launchComponent(
                                MacanHardwareKeys.PKG_NFC_SE,
                                MacanHardwareKeys.ACT_NFC_SE_SETTINGS,
                            )
                        },
                        onOpenEsimSwitch = {
                            repo.launchComponent(
                                MacanHardwareKeys.PKG_ESIM_SWITCH,
                                MacanHardwareKeys.ACT_ESIM_SWITCH,
                            )
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntentRoute(intent)
        refreshState()
    }

    override fun onStart() {
        super.onStart()
        registerObservers()
        refreshState()
    }

    override fun onStop() {
        unregisterObservers()
        super.onStop()
    }

    private fun applyIntentRoute(intent: Intent?) {
        when (intent?.action) {
            SettingsActions.ACTION_INTERNET -> {
                route = SettingsRoute.Internet
                launchedDirectly = true
            }
            SettingsActions.ACTION_BLUETOOTH -> {
                route = SettingsRoute.Bluetooth
                launchedDirectly = true
            }
            SettingsActions.ACTION_HARDWARE -> {
                if (repo.isAdminUser()) {
                    route = SettingsRoute.Hardware
                    launchedDirectly = true
                } else {
                    route = SettingsRoute.Main
                    launchedDirectly = false
                }
            }
            else -> {
                route = SettingsRoute.Main
                launchedDirectly = false
            }
        }
    }

    private fun navigateBack() {
        when (route) {
            SettingsRoute.Main -> finish()
            SettingsRoute.Erase, SettingsRoute.Licences -> route = SettingsRoute.About
            is SettingsRoute.WifiConnect -> route = SettingsRoute.Internet
            else -> {
                if (launchedDirectly) {
                    finish()
                } else {
                    route = SettingsRoute.Main
                }
            }
        }
    }

    private fun requestErasePhone() {
        if (!repo.canErasePhone()) {
            route = SettingsRoute.About
            refreshState()
            return
        }
        if (repo.isDeviceSecure()) {
            val confirmIntent = repo.createConfirmEraseCredentialIntent()
            if (confirmIntent != null) {
                try {
                    confirmEraseLauncher.launch(confirmIntent)
                } catch (_: Throwable) {
                    // Fail closed: never trigger factory reset without confirmed credential.
                }
            }
            return
        }
        repo.erasePhone()
    }

    private fun refreshState() {
        uiState = repo.readState(wifiScanning = wifiScanning, wifiError = wifiError)
    }

    @Suppress("DEPRECATION")
    private fun registerObservers() {
        val uris = listOf(
            Settings.System.CONTENT_URI,
            Settings.Secure.CONTENT_URI,
            Settings.Global.CONTENT_URI,
        )
        for (uri in uris) {
            contentResolver.registerContentObserver(uri, true, settingsObserver)
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(AudioManager.VOLUME_CHANGED_ACTION)
        }
        registerReceiver(systemReceiver, filter, RECEIVER_NOT_EXPORTED)
    }

    private fun unregisterObservers() {
        try {
            contentResolver.unregisterContentObserver(settingsObserver)
        } catch (_: Throwable) {
        }
        try {
            unregisterReceiver(systemReceiver)
        } catch (_: Throwable) {
        }
    }
}
