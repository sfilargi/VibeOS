/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.BackNote
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.FactRow
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.FormField
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Scale
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow

/**
 * All RamsSettings screen bodies, built strictly on `RamsDesignSystem` (zero Material).
 *
 * Each of the 7 storybook screens matches `mockup/apps/Settings.kt` (`StorybookScreens["settings-*"]`)
 * verbatim in layout, typography, spacing, and slot map. Production-only rows (Auto-brightness
 * in Display, Fingerprint in Lock and PIN, System update & Open-source licences in About,
 * and Hardware on macan) are controlled via state flags so both exact golden parity and full
 * production screens are verified in host RNG screenshot tests.
 */

@Composable
fun ColumnScope.SettingsMainContent(
    state: SettingsUiState,
    onOpenDisplay: () -> Unit = {},
    onOpenSound: () -> Unit = {},
    onToggleSilence: (Boolean) -> Unit = {},
    onOpenInternet: () -> Unit = {},
    onToggleFlightMode: (Boolean) -> Unit = {},
    onOpenBluetooth: () -> Unit = {},
    onOpenKeyboard: () -> Unit = {},
    onOpenLock: () -> Unit = {},
    onOpenHardware: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenMoreSettings: () -> Unit = {},
    onClose: () -> Unit = {},
    scrollable: Boolean = true,
) {
    Header("Settings", onClose = onClose)
    val bodyModifier = if (scrollable) {
        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
    } else {
        Modifier.fillMaxWidth()
    }
    Column(bodyModifier) {
        Section("Screen and sound")
        PageRow("Display", state.displaySummary, onClick = onOpenDisplay)
        Hairline()
        PageRow("Sound", state.soundSummary, onClick = onOpenSound)
        Hairline()
        SwitchRow(
            title = "Silence",
            state = SettingsLogic.silenceStateText(state.silenceOn),
            on = state.silenceOn,
            onToggle = onToggleSilence,
        )
        Section("Connections")
        PageRow("Internet", state.internetSummary, onClick = onOpenInternet)
        Hairline()
        SwitchRow(
            title = "Flight mode",
            state = SettingsLogic.flightModeStateText(state.flightModeOn),
            on = state.flightModeOn,
            onToggle = onToggleFlightMode,
        )
        Hairline()
        PageRow("Bluetooth", state.bluetoothSummary, onClick = onOpenBluetooth)
        Section("This phone")
        PageRow("Keyboard", state.keyboardSummary, onClick = onOpenKeyboard)
        Hairline()
        PageRow("Lock and PIN", state.lockSummary, onClick = onOpenLock)
        Hairline()
        if (state.showHardwareRow) {
            PageRow("Hardware", "Charging, buttons, touch, haptics and SIM", onClick = onOpenHardware)
            Hairline()
        }
        PageRow("About the phone", state.about.aboutRowSummary, onClick = onOpenAbout)
        if (state.showMoreSettingsRow) {
            Hairline()
            PageRow(
                title = "More settings",
                state = "Apps, notifications, privacy and the rest",
                onClick = onOpenMoreSettings,
            )
        }
    }
}

@Composable
fun ColumnScope.SettingsDisplayContent(
    state: DisplayState,
    onBack: () -> Unit = {},
    onBrightnessChange: (Int) -> Unit = {},
    onAutoBrightnessToggle: (Boolean) -> Unit = {},
    onAdaptiveToneToggle: (Boolean) -> Unit = {},
    onOpenColorTemperature: () -> Unit = {},
    onScreenOffChoose: (Int) -> Unit = {},
    onTextSizeChoose: (Int) -> Unit = {},
    scrollable: Boolean = true,
) {
    Header("Display", back = "Settings", onBack = onBack)
    val bodyModifier = if (scrollable) {
        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
    } else {
        Modifier.fillMaxWidth()
    }
    Column(bodyModifier) {
        Spacer(Modifier.height(20.dp))
        Scale(
            label = "Brightness",
            value = state.brightnessPercent,
            onValue = onBrightnessChange,
        )
        Spacer(Modifier.height(8.dp))
        Hairline()
        if (state.showAutoBrightness) {
            SwitchRow(
                title = "Auto-brightness",
                state = SettingsLogic.autoBrightnessStateText(state.autoBrightness),
                on = state.autoBrightness,
                onToggle = onAutoBrightnessToggle,
            )
            Hairline()
        }
        if (state.showOplusColorControls) {
            SwitchRow(
                title = "Adaptive tone",
                state = OplusDisplayCctContract.adaptiveToneStateText(state.adaptiveToneOn),
                on = state.adaptiveToneOn,
                onToggle = onAdaptiveToneToggle,
            )
            Hairline()
            PageRow(
                title = "Screen color temperature",
                state = state.colorTemperatureSummary,
                onClick = onOpenColorTemperature,
            )
            Hairline()
        }
        Spacer(Modifier.height(20.dp))
        Choice(
            label = "Screen off after",
            options = SettingsLogic.SCREEN_OFF_LABELS,
            chosen = state.screenOffChoice,
            onChoose = onScreenOffChoose,
        )
        Spacer(Modifier.height(20.dp))
        Hairline()
        Spacer(Modifier.height(20.dp))
        Choice(
            label = "Text size",
            options = SettingsLogic.TEXT_SIZE_LABELS,
            chosen = state.textSizeChoice,
            onChoose = onTextSizeChoose,
        )
        Spacer(Modifier.height(20.dp))
        Hairline()
    }
}

@Composable
fun ColumnScope.SettingsSoundContent(
    state: SoundState,
    onBack: () -> Unit = {},
    onRingingChange: (Int) -> Unit = {},
    onMediaChange: (Int) -> Unit = {},
    onAlarmsChange: (Int) -> Unit = {},
    onVibrateToggle: (Boolean) -> Unit = {},
    onKeySoundsToggle: (Boolean) -> Unit = {},
) {
    Header("Sound", back = "Settings", onBack = onBack)
    Spacer(Modifier.height(20.dp))
    Scale(label = "Ringing", value = state.ringingPercent, onValue = onRingingChange)
    Spacer(Modifier.height(8.dp))
    Scale(label = "Media", value = state.mediaPercent, onValue = onMediaChange)
    Spacer(Modifier.height(8.dp))
    Scale(label = "Alarms", value = state.alarmsPercent, onValue = onAlarmsChange)
    Spacer(Modifier.height(8.dp))
    Hairline()
    SwitchRow(
        title = "Vibrate",
        state = SettingsLogic.vibrateStateText(state.vibrateOn),
        on = state.vibrateOn,
        onToggle = onVibrateToggle,
    )
    Hairline()
    SwitchRow(
        title = "Key sounds",
        state = SettingsLogic.keySoundsStateText(state.keySoundsOn),
        on = state.keySoundsOn,
        onToggle = onKeySoundsToggle,
    )
    Hairline()
}

@Composable
fun ColumnScope.SettingsKeyboardContent(
    state: KeyboardUiState,
    onBack: () -> Unit = {},
    onEnglishToggle: (Boolean) -> Unit = {},
    onGreekToggle: (Boolean) -> Unit = {},
    onWordSuggestionsToggle: (Boolean) -> Unit = {},
    onClipboardHistoryToggle: (Boolean) -> Unit = {},
) {
    Header("Keyboard", back = "Settings", onBack = onBack)
    Section("Languages")
    SwitchRow(
        title = "English",
        state = if (state.englishOn) "On the language key" else "Off the language key",
        on = state.englishOn,
        onToggle = onEnglishToggle,
    )
    Hairline()
    SwitchRow(
        title = "Ελληνικά",
        state = if (state.greekOn) "On the language key" else "Off the language key",
        on = state.greekOn,
        onToggle = onGreekToggle,
    )
    Section("Writing")
    SwitchRow(
        title = "Word suggestions",
        state = SettingsLogic.wordSuggestionsStateText(state.wordSuggestionsOn),
        on = state.wordSuggestionsOn,
        onToggle = onWordSuggestionsToggle,
    )
    Hairline()
    SwitchRow(
        title = "Clipboard history",
        state = SettingsLogic.clipboardHistoryStateText(state.clipboardHistoryOn),
        on = state.clipboardHistoryOn,
        onToggle = onClipboardHistoryToggle,
    )
}

@Composable
fun ColumnScope.SettingsLockContent(
    state: LockState,
    onBack: () -> Unit = {},
    onLockAfterChoose: (Int) -> Unit = {},
    onChangePin: () -> Unit = {},
    onFingerprint: () -> Unit = {},
    onPasswordsAndPasskeys: () -> Unit = {},
) {
    Header("Lock and PIN", back = "Settings", onBack = onBack)
    Spacer(Modifier.height(20.dp))
    Choice(
        label = "PIN after the screen goes off",
        options = SettingsLogic.LOCK_AFTER_LABELS,
        chosen = state.lockAfterChoice,
        onChoose = onLockAfterChoose,
    )
    Spacer(Modifier.height(20.dp))
    Hairline()
    PageRow("Change PIN", state.pinSummary, onClick = onChangePin)
    Hairline()
    if (state.showFingerprintRow) {
        PageRow(
            title = "Fingerprint",
            state = SettingsLogic.fingerprintSummary(
                hasHardware = state.hasFingerprintHardware,
                enrolledCount = state.fingerprintEnrolledCount,
            ),
            onClick = onFingerprint,
        )
        Hairline()
    }
    if (state.showPasswordsAndPasskeysRow) {
        PageRow(
            title = "Passwords and passkeys",
            state = state.credentialProviderSummary,
            onClick = onPasswordsAndPasskeys,
        )
        Hairline()
    }
}

@Composable
fun ColumnScope.SettingsAboutContent(
    state: AboutState,
    onBack: () -> Unit = {},
    onSystemUpdate: () -> Unit = {},
    onOpenLicences: () -> Unit = {},
    onOpenErase: () -> Unit = {},
    scrollable: Boolean = true,
) {
    Header("About the phone", back = "Settings", onBack = onBack)
    val bodyModifier = if (scrollable) {
        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
    } else {
        Modifier.fillMaxWidth()
    }
    Column(bodyModifier) {
        Section("This phone")
        FactRow("Name", state.deviceName)
        Hairline()
        FactRow("Number", state.phoneNumber)
        Hairline()
        FactRow("Software", state.softwareVersion)
        Hairline()
        FactRow("Storage", state.storageSummary)
        Hairline()
        FactRow("Battery", state.batterySummary)
        if (state.showProductionRows) {
            Hairline()
            PageRow("System update", "Check for a VibeOS update", onClick = onSystemUpdate)
            Hairline()
            PageRow("Open-source licences", "VibeOS, AOSP, Browser, maps and dictionaries", onClick = onOpenLicences)
        }
        if (state.canErasePhone) {
            Section("Start again")
            PageRow("Erase phone", "Everything on it, for good", onClick = onOpenErase)
        }
    }
}

@Composable
fun ColumnScope.SettingsEraseContent(
    onBack: () -> Unit = {},
    onConfirmErase: () -> Unit = {},
) {
    Header("Erase phone", back = "About the phone", onBack = onBack)
    Spacer(Modifier.height(16.dp))
    Label(
        "Everything on this phone is erased: people, messages, mail, notes, photos and the apps you installed. " +
            "It cannot be undone.",
        size = 17.sp,
    )
    Spacer(Modifier.height(12.dp))
    Label("Back keeps everything as it is.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton(
            text = "Erase phone",
            onClick = onConfirmErase,
            color = Rams.Red,
            main = true,
        )
    }
}

@Composable
fun ColumnScope.SettingsLicencesContent(
    onBack: () -> Unit = {},
    onOpenSystemNotices: () -> Unit = {},
) {
    Header("Open-source licences", back = "About the phone", onBack = onBack)
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
        Section("VibeOS Browser")
        FactRow(
            "VibeOS Browser",
            "Chromium (BSD-3-Clause), FFmpeg (LGPL-2.1), Hunspell (MPL-1.1), Symphonia (MPL-2.0)",
        )
        Spacer(Modifier.height(6.dp))
        Label(
            "Full third-party browser credits are available in VibeOS Browser at chrome://credits " +
                "(Settings → About → Legal information).",
            size = 14.sp,
            color = Rams.QuietInk,
        )
        Spacer(Modifier.height(14.dp))
        Hairline()
        Section("Offline maps")
        FactRow("OpenStreetMap", "Map data © OpenStreetMap contributors (ODbL-1.0)")
        Spacer(Modifier.height(6.dp))
        Label(
            "https://www.openstreetmap.org/copyright · https://opendatacommons.org/licenses/odbl/1-0/",
            size = 14.sp,
            color = Rams.QuietInk,
        )
        Spacer(Modifier.height(14.dp))
        Hairline()
        Section("Keyboard dictionaries")
        Spacer(Modifier.height(14.dp))
        Label(
            "English and Greek word lists (en.txt, el.txt) are adapted from FrequencyWords " +
                "(Hermit Dave and contributors), derived from the OpenSubtitles / OPUS corpus, " +
                "and distributed under Creative Commons Attribution-ShareAlike 4.0 International (CC BY-SA 4.0).",
            size = 15.sp,
        )
        Spacer(Modifier.height(14.dp))
        Hairline()
        Section("Operating system")
        FactRow("VibeOS and RamsOS", "Apache License 2.0")
        Hairline()
        FactRow("Android Open Source Project", "Apache License 2.0 and component licences")
        Hairline()
        FactRow("StavFido2 and OpenEUICC", "GNU GPL-3.0 and LGPL-2.1 (see System notices)")
        Hairline()
        PageRow("System notices", "All third-party licences on this phone", onClick = onOpenSystemNotices)
        Hairline()
    }
}

@Composable
fun ColumnScope.SettingsInternetContent(
    state: InternetState,
    onBack: () -> Unit = {},
    onToggleWifi: (Boolean) -> Unit = {},
    onScanWifi: () -> Unit = {},
    onSelectWifiNetwork: (WifiNetworkEntry) -> Unit = {},
    onForgetWifi: (String) -> Unit = {},
    onToggleMobileData: (Boolean) -> Unit = {},
    onOpenEsimManager: () -> Unit = {},
    onOpenEsimSwitch: () -> Unit = {},
    onOpenMoreNetwork: () -> Unit = {},
) {
    Header("Internet", back = "Settings", onBack = onBack)
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
        Section("Wi-Fi")
        SwitchRow(
            title = "Wi-Fi",
            state = when {
                !state.wifiEnabled -> "Off"
                !state.connectedSsid.isNullOrBlank() -> "Connected to ${state.connectedSsid}"
                else -> "Not connected"
            },
            on = state.wifiEnabled,
            onToggle = onToggleWifi,
        )
        if (!state.wifiError.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Label(state.wifiError, size = 14.sp, color = Rams.Red)
            Spacer(Modifier.height(6.dp))
        }
        if (state.wifiEnabled) {
            Hairline()
            PageRow(
                title = "Scan for networks",
                state = if (state.wifiScanning) "Looking for nearby networks" else "Look for nearby Wi-Fi",
                onClick = onScanWifi,
            )
            if (state.wifiNetworks.isEmpty()) {
                Hairline()
                Spacer(Modifier.height(14.dp))
                Label("No Wi-Fi networks found.", size = 15.sp, color = Rams.QuietInk)
                Spacer(Modifier.height(14.dp))
            } else {
                for (net in state.wifiNetworks) {
                    Hairline()
                    val status = when {
                        net.connected -> "Connected"
                        net.saved -> "Saved"
                        WifiSecuritySupport.isEnterprise(net.authKind) -> "Enterprise · Opens Wi-Fi settings"
                        net.authKind == WifiSecuritySupport.AuthKind.OWE ||
                            net.authKind == WifiSecuritySupport.AuthKind.OWE_TRANSITION -> "Open (encrypted)"
                        net.secured -> "Password required"
                        else -> "Open"
                    }
                    PageRow(
                        title = net.ssid,
                        state = status,
                        onClick = { onSelectWifiNetwork(net) },
                    )
                }
            }
            if (!state.connectedSsid.isNullOrBlank()) {
                Hairline()
                PageRow(
                    title = "Forget ${state.connectedSsid}",
                    state = "Disconnect and remove saved password",
                    onClick = { onForgetWifi(state.connectedSsid) },
                )
            }
        }
        Section("Mobile network")
        SwitchRow(
            title = "Mobile data",
            state = if (state.mobileDataEnabled) "Uses your mobile plan when Wi-Fi is off" else "Off",
            on = state.mobileDataEnabled,
            onToggle = onToggleMobileData,
        )
        Hairline()
        FactRow("SIM", state.simSummary)
        if (state.hasEsimManager) {
            Hairline()
            PageRow("eSIM profiles", "Download and switch eSIMs", onClick = onOpenEsimManager)
        }
        if (state.hasEsimSwitch) {
            Hairline()
            PageRow("SIM 2 and eSIM switch", state.esimSlotSummary, onClick = onOpenEsimSwitch)
        }
        Hairline()
        PageRow("More network settings", "APN, roaming and VPN", onClick = onOpenMoreNetwork)
        Hairline()
    }
}

@Composable
fun ColumnScope.SettingsWifiConnectContent(
    ssid: String,
    secured: Boolean,
    securityTypes: List<Int> = emptyList(),
    onBack: () -> Unit = {},
    onConnect: (String) -> Unit = {},
) {
    var password by remember(ssid) { mutableStateOf("") }
    val authKind = if (securityTypes.isNotEmpty()) {
        WifiSecuritySupport.classify(securityTypes)
    } else if (secured) {
        WifiSecuritySupport.AuthKind.PSK
    } else {
        WifiSecuritySupport.AuthKind.OPEN
    }
    Header(ssid, back = "Internet", onBack = onBack)
    Spacer(Modifier.height(16.dp))
    if (secured) {
        FormField(
            label = "Password",
            text = password,
            onTextChange = { password = it },
            example = if (authKind == WifiSecuritySupport.AuthKind.WEP) {
                "5 or 13 characters, or hex key"
            } else {
                "At least 8 characters"
            },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            // Matches AOSP wifi_network_config.xml:350 (android:inputType="textPassword") and
            // Compose KeyboardOptions.SecureTextField (KeyboardOptions.kt:90-91).
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
            ),
        )
        BackNote("Back leaves the network disconnected.")
    } else {
        Label("This network has no password.", size = 17.sp)
        Spacer(Modifier.height(8.dp))
        Label("What you send over an open network can be read nearby.", size = 14.sp, color = Rams.QuietInk)
    }
    Spacer(Modifier.weight(1f))
    val ready = !secured || WifiSecuritySupport.isPasswordValid(authKind, password)
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton(
            text = "Connect",
            onClick = { if (ready) onConnect(password) },
            color = if (ready) Rams.Ink else Rams.QuietInk,
        )
    }
}

@Composable
fun ColumnScope.SettingsBluetoothContent(
    state: BluetoothState,
    onBack: () -> Unit = {},
    onToggleBluetooth: (Boolean) -> Unit = {},
    onScan: () -> Unit = {},
    onPairDevice: (BluetoothDeviceEntry) -> Unit = {},
    onForgetDevice: (BluetoothDeviceEntry) -> Unit = {},
) {
    Header("Bluetooth", back = "Settings", onBack = onBack)
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
        Section("Bluetooth")
        SwitchRow(
            title = "Bluetooth",
            state = if (state.enabled) "Visible while this page is open" else "Off",
            on = state.enabled,
            onToggle = onToggleBluetooth,
        )
        if (state.enabled) {
            Section("Paired devices")
            if (state.pairedDevices.isEmpty()) {
                Spacer(Modifier.height(14.dp))
                Label("No paired devices.", size = 15.sp, color = Rams.QuietInk)
                Spacer(Modifier.height(14.dp))
            } else {
                state.pairedDevices.forEachIndexed { idx, dev ->
                    if (idx > 0) Hairline()
                    PageRow(
                        title = dev.name,
                        state = if (dev.connected) "Connected · Tap to forget" else "Saved · Tap to forget",
                        onClick = { onForgetDevice(dev) },
                    )
                }
            }
            Section("Available devices")
            PageRow(
                title = "Scan for devices",
                state = if (state.discovering) "Looking for nearby devices" else "Find devices ready to pair",
                onClick = onScan,
            )
            for (dev in state.availableDevices) {
                Hairline()
                PageRow(
                    title = dev.name,
                    state = "Tap to pair",
                    onClick = { onPairDevice(dev) },
                )
            }
            Hairline()
        }
    }
}

@Composable
fun ColumnScope.SettingsHardwareContent(
    state: MacanHardwareState,
    onBack: () -> Unit = {},
    onToggleChargeLimit: (Boolean) -> Unit = {},
    onToggleBypassCharging: (Boolean) -> Unit = {},
    onToggleOtg: (Boolean) -> Unit = {},
    onOpenChargeSettings: () -> Unit = {},
    onOpenPlusKey: () -> Unit = {},
    onToggleDoubleTapWake: (Boolean) -> Unit = {},
    onToggleGloveMode: (Boolean) -> Unit = {},
    onToggleRainTouch: (Boolean) -> Unit = {},
    onToggleRaiseToWake: (Boolean) -> Unit = {},
    onToggleVolumeKeyCamera: (Boolean) -> Unit = {},
    onToggleTouchHaptics: (Boolean) -> Unit = {},
    onTouchStrengthChange: (Int) -> Unit = {},
    onToggleMultiSounds: (Boolean) -> Unit = {},
    onToggleRingBtOnly: (Boolean) -> Unit = {},
    onToggleMuteOnCall: (Boolean) -> Unit = {},
    onOpenAudioSettings: () -> Unit = {},
    onChooseNfcSe: (String) -> Unit = {},
    onOpenNfcSeSettings: () -> Unit = {},
    onOpenEsimSwitch: () -> Unit = {},
) {
    Header("Hardware", back = "Settings", onBack = onBack)
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
        if (state.hasCharging) {
            Section("Charging and battery")
            SwitchRow(
                title = "Charge limit (${state.chargeLimitLevel}%)",
                state = if (state.chargeLimitOn) "Stops charging at ${state.chargeLimitLevel}%" else "Charges to 100%",
                on = state.chargeLimitOn,
                onToggle = onToggleChargeLimit,
            )
            Hairline()
            SwitchRow(
                title = "Bypass charging",
                state = if (state.bypassChargingOn) "Power goes around the battery when plugged in" else "Off",
                on = state.bypassChargingOn,
                onToggle = onToggleBypassCharging,
            )
            Hairline()
            SwitchRow(
                title = "OTG connection",
                state = if (state.otgOn) "Powers USB devices plugged into the port" else "Off",
                on = state.otgOn,
                onToggle = onToggleOtg,
            )
            Hairline()
            PageRow(
                title = "More charging settings",
                state = "Smart schedule and battery health",
                onClick = onOpenChargeSettings,
            )
        }
        if (state.hasPlusKey) {
            Section("Buttons")
            PageRow(
                title = "Plus key",
                state = state.plusKeySummary,
                onClick = onOpenPlusKey,
            )
        }
        if (state.hasTouch || state.hasFingerprintPower) {
            Section("Touch and wake")
            if (state.hasTouch) {
                SwitchRow(
                    title = "Double-tap to wake",
                    state = if (state.doubleTapWakeOn) "Wakes the screen when tapped twice" else "Off",
                    on = state.doubleTapWakeOn,
                    onToggle = onToggleDoubleTapWake,
                )
                Hairline()
                SwitchRow(
                    title = "Gloves mode",
                    state = if (state.gloveModeOn) "Higher touch sensitivity for gloves" else "Off",
                    on = state.gloveModeOn,
                    onToggle = onToggleGloveMode,
                )
                Hairline()
                SwitchRow(
                    title = "Rain touch mode",
                    state = if (state.rainTouchOn) "Keeps touch working with water on the glass" else "Off",
                    on = state.rainTouchOn,
                    onToggle = onToggleRainTouch,
                )
                Hairline()
                SwitchRow(
                    title = "Raise to wake",
                    state = if (state.raiseToWakeOn) "Wakes the screen when picked up" else "Off",
                    on = state.raiseToWakeOn,
                    onToggle = onToggleRaiseToWake,
                )
            }
            if (state.hasFingerprintPower) {
                if (state.hasTouch) Hairline()
                SwitchRow(
                    title = "Volume keys launch camera",
                    state = if (state.volumeKeyCameraOn) "Double-press volume down while screen is off" else "Off",
                    on = state.volumeKeyCameraOn,
                    onToggle = onToggleVolumeKeyCamera,
                )
            }
        }
        if (state.hasHaptics) {
            Section("Haptics")
            SwitchRow(
                title = "Touch haptics",
                state = if (state.touchHapticsOn) "On" else "Off",
                on = state.touchHapticsOn,
                onToggle = onToggleTouchHaptics,
            )
            Hairline()
            Spacer(Modifier.height(16.dp))
            Scale(
                label = "Touch strength",
                value = state.touchStrengthPercent,
                onValue = onTouchStrengthChange,
            )
            Spacer(Modifier.height(8.dp))
        }
        if (state.hasAudio) {
            Section("Audio")
            SwitchRow(
                title = "Simultaneous media",
                state = if (state.multiSoundsOn) "Apps may play sound at the same time" else "One app plays at a time",
                on = state.multiSoundsOn,
                onToggle = onToggleMultiSounds,
            )
            Hairline()
            SwitchRow(
                title = "Ring on Bluetooth only",
                state = if (state.ringBtOnlyOn) "Ringtone plays only on connected headset" else "Ringtone plays on speaker and headset",
                on = state.ringBtOnlyOn,
                onToggle = onToggleRingBtOnly,
            )
            Hairline()
            SwitchRow(
                title = "Mute media on calls",
                state = if (state.muteOnCallOn) "Silences other audio during voice calls" else "Off",
                on = state.muteOnCallOn,
                onToggle = onToggleMuteOnCall,
            )
            Hairline()
            PageRow("More audio features", "Default volume button and thermal safety", onClick = onOpenAudioSettings)
        }
        if (state.hasNfcSe || state.hasEsimSwitch) {
            Section("NFC and SIM")
            if (state.hasNfcSe) {
                if (state.nfcSeOptions.size > 1) {
                    Spacer(Modifier.height(16.dp))
                    val chosenIdx = state.nfcSeOptions.indexOf(state.nfcActiveSe).coerceAtLeast(0)
                    Choice(
                        label = "NFC payment route",
                        options = state.nfcSeOptions,
                        chosen = chosenIdx,
                        onChoose = { idx -> onChooseNfcSe(state.nfcSeOptions[idx]) },
                    )
                    Spacer(Modifier.height(16.dp))
                    Hairline()
                }
                PageRow(
                    title = "Secure element and NFC",
                    state = "Active route: ${state.nfcActiveSe}",
                    onClick = onOpenNfcSeSettings,
                )
            }
            if (state.hasEsimSwitch) {
                if (state.hasNfcSe) Hairline()
                PageRow(
                    title = "SIM 2 and eSIM switch",
                    state = state.esimSlotSummary,
                    onClick = onOpenEsimSwitch,
                )
            }
            Hairline()
        }
        Spacer(Modifier.height(16.dp))
    }
}
