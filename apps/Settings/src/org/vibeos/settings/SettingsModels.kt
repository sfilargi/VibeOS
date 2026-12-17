/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

/** Navigation routes inside RamsSettings. */
sealed interface SettingsRoute {
    data object Main : SettingsRoute
    data object Display : SettingsRoute
    data object Sound : SettingsRoute
    data object Keyboard : SettingsRoute
    data object Lock : SettingsRoute
    data object About : SettingsRoute
    data object Erase : SettingsRoute
    data object Licences : SettingsRoute
    data object Internet : SettingsRoute
    data class WifiConnect(
        val ssid: String,
        val secured: Boolean,
        val securityTypes: List<Int> = emptyList(),
    ) : SettingsRoute
    data object Bluetooth : SettingsRoute
    data object Hardware : SettingsRoute
}

data class WifiNetworkEntry(
    val ssid: String,
    val secured: Boolean,
    val connected: Boolean,
    val saved: Boolean,
    val levelDbm: Int,
    val securityTypes: List<Int> = emptyList(),
    val savedNetworkId: Int? = null,
) {
    val authKind: WifiSecuritySupport.AuthKind
        get() = if (securityTypes.isNotEmpty()) {
            WifiSecuritySupport.classify(securityTypes)
        } else if (secured) {
            WifiSecuritySupport.AuthKind.PSK
        } else {
            WifiSecuritySupport.AuthKind.OPEN
        }
}

data class BluetoothDeviceEntry(
    val address: String,
    val name: String,
    val paired: Boolean,
    val connected: Boolean,
)

data class DisplayState(
    val brightnessPercent: Int = 65,
    val autoBrightness: Boolean = false,
    val adaptiveToneOn: Boolean = true,
    val colorTemperatureSummary: String = "Default",
    val screenOffChoice: Int = 1,
    val textSizeChoice: Int = 0,
    val showAutoBrightness: Boolean = true,
    val showOplusColorControls: Boolean = false,
)

data class SoundState(
    val ringingPercent: Int = 50,
    val mediaPercent: Int = 33,
    val alarmsPercent: Int = 70,
    val vibrateOn: Boolean = true,
    val keySoundsOn: Boolean = false,
)

data class KeyboardUiState(
    val englishOn: Boolean = true,
    val greekOn: Boolean = true,
    val wordSuggestionsOn: Boolean = true,
    val clipboardHistoryOn: Boolean = false,
)

data class LockState(
    val lockAfterChoice: Int = 0,
    val pinSummary: String = "4 digits",
    val hasFingerprintHardware: Boolean = false,
    val fingerprintEnrolledCount: Int = 0,
    val showFingerprintRow: Boolean = true,
    val credentialProviderSummary: String = "Manage passkey and password services",
    val showPasswordsAndPasskeysRow: Boolean = true,
)

data class AboutState(
    val deviceName: String = "Studio phone",
    val phoneNumber: String = "No SIM",
    val softwareVersion: String = "VibeOS / RamsOS",
    val aboutRowSummary: String = "VibeOS / RamsOS",
    val storageSummary: String = "Unknown",
    val batterySummary: String = "Unknown",
    val showProductionRows: Boolean = true,
    val canErasePhone: Boolean = true,
)

data class InternetState(
    val wifiEnabled: Boolean = false,
    val connectedSsid: String? = null,
    val wifiNetworks: List<WifiNetworkEntry> = emptyList(),
    val wifiScanning: Boolean = false,
    val mobileDataEnabled: Boolean = false,
    val simSummary: String = "No SIM",
    val hasEsimManager: Boolean = false,
    val hasEsimSwitch: Boolean = false,
    val esimSlotSummary: String = "eSIM active on slot 2",
    val wifiError: String? = null,
)

data class BluetoothState(
    val enabled: Boolean = false,
    val discovering: Boolean = false,
    val pairedDevices: List<BluetoothDeviceEntry> = emptyList(),
    val availableDevices: List<BluetoothDeviceEntry> = emptyList(),
)

data class MacanHardwareState(
    val available: Boolean = false,
    val hasCharging: Boolean = false,
    val chargeLimitOn: Boolean = true,
    val chargeLimitLevel: Int = MacanHardwareKeys.DEFAULT_CHARGE_LIMIT_LEVEL,
    val bypassChargingOn: Boolean = false,
    val otgOn: Boolean = false,
    val hasTouch: Boolean = false,
    val doubleTapWakeOn: Boolean = true,
    val gloveModeOn: Boolean = false,
    val rainTouchOn: Boolean = false,
    val raiseToWakeOn: Boolean = false,
    val hasFingerprintPower: Boolean = false,
    val volumeKeyCameraOn: Boolean = false,
    val hasHaptics: Boolean = false,
    val touchHapticsOn: Boolean = true,
    val touchStrengthPercent: Int = MacanHardwareKeys.touchStrengthToPercent(
        MacanHardwareKeys.HAPTICS_DEFAULT_TOUCH,
    ),
    val hasAudio: Boolean = false,
    val multiSoundsOn: Boolean = false,
    val ringBtOnlyOn: Boolean = false,
    val muteOnCallOn: Boolean = true,
    val hasNfcSe: Boolean = false,
    val nfcSeOptions: List<String> = listOf(MacanHardwareKeys.SE_HCE),
    val nfcActiveSe: String = MacanHardwareKeys.SE_HCE,
    val hasEsimSwitch: Boolean = false,
    val esimSlotSummary: String = "eSIM active on slot 2",
    val hasPlusKey: Boolean = false,
    val plusKeySummary: String = "No action",
)

data class SettingsUiState(
    val silenceOn: Boolean = false,
    val flightModeOn: Boolean = false,
    val display: DisplayState = DisplayState(),
    val sound: SoundState = SoundState(),
    val keyboard: KeyboardUiState = KeyboardUiState(),
    val lock: LockState = LockState(),
    val about: AboutState = AboutState(),
    val internet: InternetState = InternetState(),
    val bluetooth: BluetoothState = BluetoothState(),
    val hardware: MacanHardwareState = MacanHardwareState(),
    val showHardwareRow: Boolean = false,
    val showMoreSettingsRow: Boolean = true,
) {
    val displaySummary: String get() = SettingsLogic.screenOffSummary(display.screenOffChoice)
    val soundSummary: String get() = SettingsLogic.soundSummary(sound.ringingPercent, sound.vibrateOn)
    val internetSummary: String
        get() = SettingsLogic.internetSummary(
            flightMode = flightModeOn,
            wifiOn = internet.wifiEnabled,
            wifiSsid = internet.connectedSsid,
            mobileDataOn = internet.mobileDataEnabled,
        )
    val bluetoothSummary: String
        get() = SettingsLogic.bluetoothSummary(
            enabled = bluetooth.enabled,
            connectedCount = bluetooth.pairedDevices.count { it.connected },
            pairedCount = bluetooth.pairedDevices.size,
        )
    val keyboardSummary: String
        get() = RamsKeyboardSettingsContract.summary(keyboard.englishOn, keyboard.greekOn)
    val lockSummary: String
        get() = SettingsLogic.lockAfterSummary(lock.lockAfterChoice)
}
