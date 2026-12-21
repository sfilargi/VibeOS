/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

/**
 * Immutable UI state models for the final native VibeOS v5 Settings pages (`v37-settings-all`):
 * - Developer options (`DevelopmentSettingsDashboardFragment`)
 * - Wireless debugging (`AdbWirelessDebuggingFragment`)
 * - Emergency SOS (`EmergencyGestureSettings` / `EmergencyDashboardFragment`)
 * - Reset options (`ResetDashboardFragment`)
 * - USB preferences (`UsbDetailsFragment`)
 * - Sandboxed Google Play (`GmsCompatAppController` + GrapheneOS `GmsCompat`)
 */

data class DeveloperOptionsUiState(
    val enabled: Boolean = false,
    val isAdminUser: Boolean = true,
    // General
    val stayAwakeOn: Boolean = false,
    val oemUnlockSupported: Boolean = false,
    val oemUnlockAllowedByUser: Boolean = false,
    val oemUnlockAllowedByCarrier: Boolean = true,
    val bootloaderAlreadyUnlocked: Boolean = false,
    val automaticSystemUpdatesOn: Boolean = true,
    // Debugging
    val adbEnabled: Boolean = false,
    val wirelessAdbEnabled: Boolean = false,
    val wirelessAdbSummary: String = "Off",
    val adbAuthTimeoutDisabled: Boolean = false,
    val bugreportInPowerOn: Boolean = false,
    val verifyAppsOverUsbOn: Boolean = true,
    val verifyBytecodeDebuggableOn: Boolean = true,
    val viewAttributesOn: Boolean = false,
    val showRefreshRateOn: Boolean = false,
    val forcePeakRefreshRateOn: Boolean = false,
    val showForcePeakRefreshRate: Boolean = false,
    val loggerBufferSize: String = "262144",
    val btSnoopLogMode: String = "disabled",
    // Networking & Bluetooth debug props (AOSP system_app.te:43-54)
    val wifiVerboseLoggingOn: Boolean = false,
    val wifiScanThrottlingOn: Boolean = true,
    val mobileDataAlwaysOn: Boolean = false,
    val tetheringHardwareOffloadOn: Boolean = true,
    val defaultUsbFunction: UsbFunctionOption = UsbFunctionOption.NONE,
    val btAvrcpVersion: String = "avrcp16",
    val btMapVersion: String = "map14",
    val btShowDevicesWithoutNamesOn: Boolean = false,
    val btA2dpOffloadSupported: Boolean = false,
    val btA2dpOffloadDisabled: Boolean = false,
    val btMaxConnectedAudioDevices: String = "",
    val btDefaultMaxConnectedAudioDevices: Int = 5,
    // Input
    val showTouchesOn: Boolean = false,
    val pointerLocationOn: Boolean = false,
    // Drawing
    val showLayoutBoundsOn: Boolean = false,
    val forceRtlOn: Boolean = false,
    val windowAnimationScale: Float = 1.0f,
    val transitionAnimationScale: Float = 1.0f,
    val animatorDurationScale: Float = 1.0f,
    val smallestWidthDp: Int = 411,
    // Hardware accelerated rendering & Monitoring
    val force4xMsaaOn: Boolean = false,
    val disableHwOverlaysOn: Boolean = false,
    val strictModeOn: Boolean = false,
    val profileHwuiRenderingMode: String = "false",
    // Media
    val disableUsbAudioRoutingOn: Boolean = false,
    // Apps
    val dontKeepActivitiesOn: Boolean = false,
    val backgroundProcessLimit: Int = -1,
    val showBackgroundAnrsOn: Boolean = false,
    val forceResizableActivitiesOn: Boolean = false,
    val enableFreeformWindowsOn: Boolean = false,
    val cachedAppsFreezerMode: String = "device_default",
    // Location
    val fullGnssMeasurementsOn: Boolean = false,
)

data class PairedAdbDeviceUi(
    val guid: String,
    val name: String,
    val connected: Boolean,
)

data class WirelessDebuggingUiState(
    val enabled: Boolean = false,
    val deviceName: String = "",
    val ipAndPort: String = "",
    val wifiConnected: Boolean = false,
    val pairingCode: String? = null,
    val pairingIpAndPort: String? = null,
    val pairedDevices: List<PairedAdbDeviceUi> = emptyList(),
)

data class EmergencySosUiState(
    val available: Boolean = true,
    val gestureEnabled: Boolean = true,
    val countdownSoundEnabled: Boolean = true,
    val defaultEmergencyNumber: String = "112",
    val overrideNumber: String = "",
) {
    val activeEmergencyNumber: String
        get() = overrideNumber.trim().ifEmpty { defaultEmergencyNumber }
}

data class ResetOptionsUiState(
    val canResetNetwork: Boolean = true,
    val canResetApps: Boolean = true,
    val canFactoryReset: Boolean = true,
    val hasActiveSim: Boolean = false,
    val activeSubId: Int = -1,
    val activeSubLabel: String = "",
)

enum class UsbFunctionOption(val label: String) {
    MTP("File transfer"),
    RNDIS("USB tethering"),
    MIDI("MIDI"),
    PTP("PTP"),
    NONE("No data transfer"),
}

data class UsbPreferencesUiState(
    val connected: Boolean = false,
    val currentFunction: UsbFunctionOption = UsbFunctionOption.NONE,
    val defaultFunction: UsbFunctionOption = UsbFunctionOption.NONE,
    val controlledByThisDevice: Boolean = false,
    val canSwitchDataRole: Boolean = false,
    val midiSupported: Boolean = true,
    val tetheringSupported: Boolean = true,
    val fileTransferDisallowed: Boolean = false,
)

data class SandboxedGooglePlayUiState(
    val available: Boolean = false,
    val gmsCoreInstalled: Boolean = false,
    val gmsCoreVersion: String = "",
    val gmsCoreEnabled: Boolean = false,
    val gmsCoreBatteryUnrestricted: Boolean = true,
    val playStoreInstalled: Boolean = false,
    val playStoreVersion: String = "",
    val playStoreEnabled: Boolean = false,
    val locationGloballyEnabled: Boolean = true,
    val hasGmsCompatUi: Boolean = false,
)
