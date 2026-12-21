/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

/**
 * UI & domain state models for native VibeOS v5 Network, Wi-Fi, Hotspot/Tethering,
 * VPN, Private DNS, Data Saver, Mobile/SIMs/APNs, Cast, Printing, and NFC pages
 * (`v36-native-network`).
 */

// --- Wi-Fi ---

data class WifiSavedNetworkUi(
    val networkId: Int,
    val ssid: String,
    val securityLabel: String,
    val securityType: Int,
    val connected: Boolean,
    val autoJoinEnabled: Boolean,
    val isEnterprise: Boolean,
    val hiddenSsid: Boolean = false,
)

data class WifiNetworkDetailUi(
    val ssid: String,
    val networkId: Int?,
    val connected: Boolean,
    val saved: Boolean,
    val isEnterprise: Boolean,
    val signalLevel: Int,
    val signalLabel: String,
    val frequencyMhz: Int?,
    val frequencyLabel: String?,
    val securityLabel: String,
    val securityType: Int,
    val wifiStandardLabel: String?,
    val autoJoinEnabled: Boolean,
    val meteredOverride: Int,
    val macRandomizationSetting: Int,
    val macRandomizationSupported: Boolean,
    val sendDhcpHostname: Boolean,
    val macAddress: String?,
    val ipAddress: String?,
    val subnetMask: String?,
    val gateway: String?,
    val dnsServers: List<String>,
    val ipv6Addresses: List<String>,
    val txLinkSpeedMbps: Int?,
    val rxLinkSpeedMbps: Int?,
    val canShareQr: Boolean,
    val qrPayload: String?,
    val qrPassphrase: String?,
    val hiddenSsid: Boolean = false,
    val proxyMode: Int = NetworkSettingsLogic.PROXY_NONE,
    val proxyHost: String = "",
    val proxyPort: String = "",
    val proxyExclusions: String = "",
    val proxyPacUrl: String = "",
    val staticIpMode: Boolean = false,
    val staticPrefixLength: Int = 24,
    // Saved Enterprise (EAP) fields for editing (AOSP WifiConfigController2.java)
    val eapMethod: Int = NetworkSettingsLogic.EAP_METHOD_PEAP,
    val eapPhase2Method: Int = NetworkSettingsLogic.EAP_PHASE2_NONE,
    val eapCaCertMode: String = NetworkSettingsLogic.EAP_CA_UNSPECIFIED,
    val eapOcsp: Int = NetworkSettingsLogic.EAP_OCSP_NONE,
    val eapMinTlsVersion: Int = NetworkSettingsLogic.EAP_TLS_V1_0,
    val eapDomain: String = "",
    val eapUserCert: String = NetworkSettingsLogic.EAP_USER_CERT_NONE,
    val eapIdentity: String = "",
    val eapAnonymousIdentity: String = "",
    val eapCarrierId: Int = -1,
)

data class WifiCapabilitiesUi(
    val wpa3SaeSupported: Boolean = true,
    val enhancedOpenSupported: Boolean = true,
    val macRandomizationSupported: Boolean = true,
    val wepSupported: Boolean = false,
    val canAddWifiConfig: Boolean = true,
    val trustOnFirstUseSupported: Boolean = false,
    val wifiCaCertAliases: List<String> = emptyList(),
    val wifiUserCertAliases: List<String> = emptyList(),
    val activeSims: List<Pair<Int, String>> = emptyList(),
)

data class WifiAddEditDraft(
    val editNetworkId: Int? = null,
    val ssid: String = "",
    val ssidReadOnly: Boolean = false,
    val security: NetworkSettingsLogic.WifiSecurityOption =
        NetworkSettingsLogic.WifiSecurityOption.WPA_WPA2_PERSONAL,
    val password: String = "",
    val hiddenSsid: Boolean = false,
    val meteredOverride: Int = NetworkSettingsLogic.METERED_AUTO,
    val privacyRandomized: Boolean = true,
    val proxyMode: Int = NetworkSettingsLogic.PROXY_NONE,
    val proxyHost: String = "",
    val proxyPort: String = "",
    val proxyExclusions: String = "",
    val proxyPacUrl: String = "",
    val staticIp: Boolean = false,
    val ipAddress: String = "",
    val gateway: String = "",
    val prefixLength: String = "24",
    val dns1: String = "",
    val dns2: String = "",
    // Enterprise (EAP) fields matching AOSP WifiConfigController2.java:780-900
    val eapMethod: Int = NetworkSettingsLogic.EAP_METHOD_PEAP,
    val eapPhase2Method: Int = NetworkSettingsLogic.EAP_PHASE2_NONE,
    val eapCaCertMode: String = NetworkSettingsLogic.EAP_CA_UNSPECIFIED,
    val eapOcsp: Int = NetworkSettingsLogic.EAP_OCSP_NONE,
    val eapMinTlsVersion: Int = NetworkSettingsLogic.EAP_TLS_V1_0,
    val eapDomain: String = "",
    val eapUserCert: String = NetworkSettingsLogic.EAP_USER_CERT_NONE,
    val eapIdentity: String = "",
    val eapAnonymousIdentity: String = "",
    val eapCarrierId: Int = -1,
)

data class WifiPreferencesUi(
    val autoWakeupEnabled: Boolean = false,
    val autoWakeupAvailable: Boolean = true,
    val autoWakeupReason: String? = null,
    val notifyOpenNetworks: Boolean = false,
    val wepSupported: Boolean = false,
    val wepAllowed: Boolean = false,
    val cellularFallbackAvailable: Boolean = false,
    val cellularFallbackEnabled: Boolean = true,
    val canInstallCertificates: Boolean = true,
)

// --- Hotspot & Tethering ---

data class HotspotTetheringUi(
    val dataSaverOn: Boolean = false,
    val disallowedByAdmin: Boolean = false,
    val wifiHotspotAvailable: Boolean = true,
    val wifiHotspotEnabled: Boolean = false,
    val wifiHotspotSsid: String = "AndroidAP",
    val wifiHotspotClientsCount: Int = 0,
    val usbAvailable: Boolean = false,
    val usbConnected: Boolean = false,
    val usbTethered: Boolean = false,
    val bluetoothAvailable: Boolean = false,
    val bluetoothTethered: Boolean = false,
    val ethernetAvailable: Boolean = false,
    val ethernetLinkUp: Boolean = false,
    val ethernetTethered: Boolean = false,
)

data class WifiHotspotConfigUi(
    val enabled: Boolean = false,
    val ssid: String = "AndroidAP",
    val securityType: Int = NetworkSettingsLogic.HOTSPOT_SECURITY_WPA2_WPA3,
    val passphrase: String = "",
    val bandOption: NetworkSettingsLogic.HotspotBandOption =
        NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ_5GHZ,
    val supportedBands: List<NetworkSettingsLogic.HotspotBandOption> = listOf(
        NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ,
        NetworkSettingsLogic.HotspotBandOption.BAND_5GHZ,
    ),
    val wpa3SaeSupported: Boolean = true,
    val autoShutdownEnabled: Boolean = true,
    val qrPayload: String? = null,
)

// --- VPN ---

data class VpnProfileItemUi(
    val key: String,
    val name: String,
    val type: Int,
    val server: String,
    val ipsecIdentifier: String,
    val ipsecSecret: String,
    val username: String,
    val password: String,
    val saveLogin: Boolean,
    val ipsecUserCert: String,
    val ipsecCaCert: String,
    val ipsecServerCert: String,
    val proxyManual: Boolean,
    val proxyHost: String,
    val proxyPort: String,
    val state: Int,
    val isAlwaysOn: Boolean,
    val isInsecureLegacy: Boolean,
)

data class VpnAppItemUi(
    val packageName: String,
    val userId: Int,
    val label: String,
    val versionName: String,
    val connected: Boolean,
    val alwaysOnSupported: Boolean,
    val isAlwaysOn: Boolean,
    val isLockdown: Boolean,
    val managedByAdmin: Boolean,
)

data class VpnListUi(
    val disallowedByAdmin: Boolean = false,
    val ipsecTunnelsSupported: Boolean = true,
    val canManageProfileLockdown: Boolean = false,
    val profiles: List<VpnProfileItemUi> = emptyList(),
    val apps: List<VpnAppItemUi> = emptyList(),
    val userCertAliases: List<String> = emptyList(),
    val caCertAliases: List<String> = emptyList(),
)

// --- Private DNS ---

data class PrivateDnsUi(
    val mode: NetworkSettingsLogic.PrivateDnsMode = NetworkSettingsLogic.PrivateDnsMode.OPPORTUNISTIC,
    val hostname: String = "",
    val validatedServersPresent: Boolean = false,
    val isAdminUser: Boolean = true,
    val disallowedByAdmin: Boolean = false,
) {
    val statusSummary: String
        get() = NetworkSettingsLogic.formatPrivateDnsStatus(mode, hostname, validatedServersPresent)
}

// --- Data Saver ---

data class DataSaverAppEntryUi(
    val packageName: String,
    val uid: Int,
    val label: String,
    val isSystem: Boolean,
    val unrestrictedAllowed: Boolean,
    val backgroundRestricted: Boolean,
    val immutable: Boolean,
)

data class DataSaverUi(
    val enabled: Boolean = false,
    val hasMobileData: Boolean = true,
    val unrestrictedUserAppCount: Int = 0,
)

// --- Mobile Network, SIMs & APNs ---

data class SimSubscriptionUi(
    val subId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String,
    val number: String,
    val isEmbedded: Boolean,
    val isActive: Boolean,
    val isEnabled: Boolean,
    val iconTint: Int,
    val canDisablePhysical: Boolean = true,
    val mobileDataEnabled: Boolean = false,
    val roamingEnabled: Boolean = false,
    val preferredNetworkOption: NetworkSettingsLogic.PreferredNetworkOption =
        NetworkSettingsLogic.PreferredNetworkOption.MODE_5G,
    val supportedNetworkOptions: List<NetworkSettingsLogic.PreferredNetworkOption> = listOf(
        NetworkSettingsLogic.PreferredNetworkOption.MODE_5G,
        NetworkSettingsLogic.PreferredNetworkOption.MODE_4G,
        NetworkSettingsLogic.PreferredNetworkOption.MODE_3G,
    ),
    val supports2gProtection: Boolean = false,
    val protect2gEnabled: Boolean = false,
    val supportsVolte: Boolean = false,
    val volteEnabled: Boolean = false,
    val supportsWifiCalling: Boolean = false,
    val wifiCallingEnabled: Boolean = false,
    val wifiCallingMode: Int = NetworkSettingsLogic.WFC_MODE_WIFI_PREFERRED,
    val inCallOrAirplane: Boolean = false,
)

data class MobileSimsUi(
    val subscriptions: List<SimSubscriptionUi> = emptyList(),
    val defaultDataSubId: Int = -1,
    val defaultVoiceSubId: Int = -1,
    val defaultSmsSubId: Int = -1,
    val smsAskEveryTimeSupported: Boolean = false,
    val hasEsimManager: Boolean = false,
    val deviceEntries: List<DeviceSettingsEntry> = emptyList(),
)

data class ApnEntryUi(
    val id: Long,
    val name: String,
    val apn: String,
    val type: String,
    val selected: Boolean,
    val editable: Boolean = true,
    val proxy: String = "",
    val port: String = "",
    val user: String = "",
    val password: String = "",
    val server: String = "",
    val mmsc: String = "",
    val mmsProxy: String = "",
    val mmsPort: String = "",
    val authType: Int = -1,
    val protocol: String = "IPV4V6",
    val roamingProtocol: String = "IPV4V6",
    val carrierEnabled: Boolean = true,
)

// --- Cast (Wireless Display) ---

data class CastDeviceUi(
    val address: String,
    val name: String,
    val status: String,
    val connected: Boolean,
    val connecting: Boolean,
    val remembered: Boolean,
    val available: Boolean,
    val isMediaRouterRoute: Boolean = false,
)

data class CastUi(
    val supported: Boolean = true,
    val wirelessDisplayEnabled: Boolean = false,
    val scanning: Boolean = false,
    val devices: List<CastDeviceUi> = emptyList(),
)

// --- Printing ---

data class PrintJobItemUi(
    val id: String,
    val label: String,
    val state: Int,
    val stateLabel: String,
    val printerName: String,
    val canCancel: Boolean,
    val canRestart: Boolean,
)

data class PrintServiceItemUi(
    val componentName: String,
    val label: String,
    val enabled: Boolean,
    val settingsActivityName: String? = null,
    val addPrintersActivityName: String? = null,
)

data class DiscoveredPrinterUi(
    val id: String,
    val name: String,
    val description: String,
    val status: Int,
)

data class PrintingUi(
    val supported: Boolean = true,
    val disallowedByAdmin: Boolean = false,
    val jobs: List<PrintJobItemUi> = emptyList(),
    val services: List<PrintServiceItemUi> = emptyList(),
)

// --- NFC ---

data class PaymentServiceItemUi(
    val componentName: String,
    val label: String,
    val description: String,
    val selected: Boolean,
)

data class NfcUi(
    val supported: Boolean = true,
    val enabled: Boolean = false,
    val disallowedByAdmin: Boolean = false,
    val satelliteDisabled: Boolean = false,
    val secureNfcSupported: Boolean = false,
    val secureNfcEnabled: Boolean = false,
    val usesWalletRole: Boolean = true,
    val defaultPaymentLabel: String? = null,
    val hasPaymentApps: Boolean = false,
    val legacyPaymentServices: List<PaymentServiceItemUi> = emptyList(),
    val deviceEntries: List<DeviceSettingsEntry> = emptyList(),
)
