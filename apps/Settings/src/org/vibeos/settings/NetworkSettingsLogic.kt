/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

/**
 * Pure-JVM logic, mappings, validators, and intent resolution for native VibeOS v5
 * network settings pages (`v36-native-network`). Zero Android framework or Compose imports
 * so host JUnit tests compile and run directly against this file.
 */
object NetworkSettingsLogic {

    // --- Public android.settings.* actions migrated to org.vibeos.settings ---
    // Mirrors packages/apps/Settings/AndroidManifest.xml (priority 10 > AOSP priority 1).
    const val ACTION_WIRELESS_SETTINGS = "android.settings.WIRELESS_SETTINGS"
    const val ACTION_AIRPLANE_MODE_SETTINGS = "android.settings.AIRPLANE_MODE_SETTINGS"
    const val ACTION_SIM_SUB_INFO_SETTINGS = "com.android.settings.sim.SIM_SUB_INFO_SETTINGS"
    const val ACTION_WIFI_SETTINGS = "android.settings.WIFI_SETTINGS"
    const val ACTION_NETWORK_PROVIDER_SETTINGS = "android.settings.NETWORK_PROVIDER_SETTINGS"
    const val ACTION_PICK_WIFI_NETWORK = "android.net.wifi.PICK_WIFI_NETWORK"
    const val ACTION_WIFI_SAVED_NETWORK_SETTINGS = "android.settings.WIFI_SAVED_NETWORK_SETTINGS"
    const val ACTION_WIFI_IP_SETTINGS = "android.settings.WIFI_IP_SETTINGS"
    const val ACTION_WIFI_DETAILS_SETTINGS = "android.settings.WIFI_DETAILS_SETTINGS"
    const val ACTION_TETHER_SETTINGS = "android.settings.TETHER_SETTINGS"
    const val ACTION_WIFI_TETHER_SETTINGS = "com.android.settings.WIFI_TETHER_SETTINGS"
    const val ACTION_VPN_SETTINGS = "android.settings.VPN_SETTINGS"
    const val ACTION_NET_VPN_SETTINGS = "android.net.vpn.SETTINGS"
    const val ACTION_DATA_SAVER_SETTINGS = "android.settings.DATA_SAVER_SETTINGS"
    const val ACTION_MOBILE_NETWORK_LIST = "android.settings.MOBILE_NETWORK_LIST"
    const val ACTION_MANAGE_ALL_SIM_PROFILES_SETTINGS = "android.settings.MANAGE_ALL_SIM_PROFILES_SETTINGS"
    const val ACTION_NETWORK_OPERATOR_SETTINGS = "android.settings.NETWORK_OPERATOR_SETTINGS"
    const val ACTION_DATA_ROAMING_SETTINGS = "android.settings.DATA_ROAMING_SETTINGS"
    const val ACTION_APN_SETTINGS = "android.settings.APN_SETTINGS"
    const val ACTION_BLUETOOTH_SETTINGS = "android.settings.BLUETOOTH_SETTINGS"
    const val ACTION_CONNECTED_DEVICES = "android.settings.CONNECTED_DEVICES"
    const val ACTION_CAST_SETTINGS = "android.settings.CAST_SETTINGS"
    const val ACTION_PRINT_SETTINGS = "android.settings.ACTION_PRINT_SETTINGS"
    const val ACTION_NFC_SETTINGS = "android.settings.NFC_SETTINGS"
    const val ACTION_NFC_PAYMENT_SETTINGS = "android.settings.NFC_PAYMENT_SETTINGS"

    // --- Wi-Fi metered / proxy / privacy constants (AOSP WifiConfiguration & WifiConfigController2) ---
    const val METERED_AUTO = 0
    const val METERED_YES = 1
    const val METERED_NO = 2

    const val PROXY_NONE = 0
    const val PROXY_MANUAL = 1
    const val PROXY_PAC = 2

    const val RANDOMIZATION_NONE = 0
    const val RANDOMIZATION_AUTO = 1

    // --- Wi-Fi Enterprise (EAP) constants matching android.net.wifi.WifiEnterpriseConfig ---
    // AOSP WifiConfigController2.java:780-900,1470-1610.
    const val EAP_METHOD_PEAP = 0
    const val EAP_METHOD_TLS = 1
    const val EAP_METHOD_TTLS = 2
    const val EAP_METHOD_PWD = 3
    const val EAP_METHOD_SIM = 4
    const val EAP_METHOD_AKA = 5
    const val EAP_METHOD_AKA_PRIME = 6

    const val EAP_PHASE2_NONE = 0
    const val EAP_PHASE2_PAP = 1
    const val EAP_PHASE2_MSCHAP = 2
    const val EAP_PHASE2_MSCHAPV2 = 3
    const val EAP_PHASE2_GTC = 4
    const val EAP_PHASE2_SIM = 5
    const val EAP_PHASE2_AKA = 6
    const val EAP_PHASE2_AKA_PRIME = 7

    const val EAP_OCSP_NONE = 0
    const val EAP_OCSP_REQUEST = 1
    const val EAP_OCSP_REQUIRE = 2

    const val EAP_TLS_V1_0 = 0
    const val EAP_TLS_V1_1 = 1
    const val EAP_TLS_V1_2 = 2
    const val EAP_TLS_V1_3 = 3

    const val EAP_CA_UNSPECIFIED = "__UNSPECIFIED__"
    const val EAP_CA_USE_SYSTEM = "__USE_SYSTEM__"
    const val EAP_CA_TRUST_ON_FIRST_USE = "__TOFU__"
    const val EAP_USER_CERT_NONE = "__NONE__"
    const val EAP_USER_CERT_UNSPECIFIED = "__UNSPECIFIED__"
    const val SYSTEM_CA_STORE_PATH = "/system/etc/security/cacerts"

    val EAP_METHOD_OPTIONS: List<Pair<Int, String>> = listOf(
        EAP_METHOD_PEAP to "PEAP",
        EAP_METHOD_TLS to "TLS",
        EAP_METHOD_TTLS to "TTLS",
        EAP_METHOD_PWD to "PWD",
        EAP_METHOD_SIM to "SIM",
        EAP_METHOD_AKA to "AKA",
        EAP_METHOD_AKA_PRIME to "AKA'",
    )

    val EAP_OCSP_OPTIONS: List<Pair<Int, String>> = listOf(
        EAP_OCSP_NONE to "Do not verify",
        EAP_OCSP_REQUEST to "Request certificate status",
        EAP_OCSP_REQUIRE to "Require certificate status",
    )

    val EAP_MIN_TLS_OPTIONS: List<Pair<Int, String>> = listOf(
        EAP_TLS_V1_0 to "TLS v1.0",
        EAP_TLS_V1_1 to "TLS v1.1",
        EAP_TLS_V1_2 to "TLS v1.2",
        EAP_TLS_V1_3 to "TLS v1.3",
    )

    fun eapPhase2OptionsFor(eapMethod: Int): List<Pair<Int, String>> = when (eapMethod) {
        EAP_METHOD_PEAP -> listOf(
            EAP_PHASE2_NONE to "None",
            EAP_PHASE2_MSCHAPV2 to "MSCHAPV2",
            EAP_PHASE2_GTC to "GTC",
            EAP_PHASE2_SIM to "SIM",
            EAP_PHASE2_AKA to "AKA",
            EAP_PHASE2_AKA_PRIME to "AKA'",
        )
        EAP_METHOD_TTLS -> listOf(
            EAP_PHASE2_NONE to "None",
            EAP_PHASE2_PAP to "PAP",
            EAP_PHASE2_MSCHAP to "MSCHAP",
            EAP_PHASE2_MSCHAPV2 to "MSCHAPV2",
            EAP_PHASE2_GTC to "GTC",
        )
        else -> emptyList()
    }

    fun eapShowsPhase2(eapMethod: Int): Boolean =
        eapMethod == EAP_METHOD_PEAP || eapMethod == EAP_METHOD_TTLS

    fun eapShowsCaCert(eapMethod: Int): Boolean =
        eapMethod == EAP_METHOD_PEAP || eapMethod == EAP_METHOD_TLS || eapMethod == EAP_METHOD_TTLS

    fun eapShowsDomainAndOcsp(eapMethod: Int, caCertMode: String): Boolean =
        eapShowsCaCert(eapMethod) &&
            caCertMode != EAP_CA_UNSPECIFIED &&
            caCertMode != EAP_CA_TRUST_ON_FIRST_USE &&
            caCertMode.isNotBlank()

    fun eapShowsUserCert(eapMethod: Int): Boolean =
        eapMethod == EAP_METHOD_PEAP || eapMethod == EAP_METHOD_TLS || eapMethod == EAP_METHOD_TTLS

    fun eapRequiresUserCert(eapMethod: Int): Boolean = eapMethod == EAP_METHOD_TLS

    fun eapShowsIdentity(eapMethod: Int): Boolean =
        eapMethod != EAP_METHOD_SIM && eapMethod != EAP_METHOD_AKA && eapMethod != EAP_METHOD_AKA_PRIME

    fun eapShowsAnonymousIdentity(eapMethod: Int): Boolean =
        eapMethod == EAP_METHOD_PEAP || eapMethod == EAP_METHOD_TTLS

    fun eapShowsPassword(eapMethod: Int): Boolean =
        eapMethod == EAP_METHOD_PEAP || eapMethod == EAP_METHOD_TTLS || eapMethod == EAP_METHOD_PWD

    fun eapShowsSim(eapMethod: Int, phase2Method: Int): Boolean =
        eapMethod == EAP_METHOD_SIM ||
            eapMethod == EAP_METHOD_AKA ||
            eapMethod == EAP_METHOD_AKA_PRIME ||
            (eapMethod == EAP_METHOD_PEAP &&
                (phase2Method == EAP_PHASE2_SIM ||
                    phase2Method == EAP_PHASE2_AKA ||
                    phase2Method == EAP_PHASE2_AKA_PRIME))

    // --- Hotspot security constants (AOSP SoftApConfiguration.SECURITY_TYPE_*) ---
    const val HOTSPOT_SECURITY_OPEN = 0
    const val HOTSPOT_SECURITY_WPA2_PSK = 1
    const val HOTSPOT_SECURITY_WPA2_WPA3 = 2
    const val HOTSPOT_SECURITY_WPA3_SAE = 3

    // --- VPN profile types (AOSP VpnProfile.TYPE_*) ---
    const val VPN_TYPE_IKEV2_IPSEC_USER_PASS = 6
    const val VPN_TYPE_IKEV2_IPSEC_PSK = 7
    const val VPN_TYPE_IKEV2_IPSEC_RSA = 8

    // --- VPN states (AOSP LegacyVpnInfo.STATE_*) ---
    const val VPN_STATE_DISCONNECTED = 0
    const val VPN_STATE_INITIALIZING = 1
    const val VPN_STATE_CONNECTING = 2
    const val VPN_STATE_CONNECTED = 3
    const val VPN_STATE_TIMEOUT = 4
    const val VPN_STATE_FAILED = 5

    // --- Wi-Fi Calling mode constants (AOSP ImsMmTelManager.WIFI_MODE_*) ---
    const val WFC_MODE_WIFI_ONLY = 0
    const val WFC_MODE_CELLULAR_PREFERRED = 1
    const val WFC_MODE_WIFI_PREFERRED = 2

    // --- 2G bitmask matching AOSP Enable2gPreferenceController.java:78-83 ---
    // GSM(1<<0) | GPRS(1<<0? note TelephonyManager: GPRS=1<<0, EDGE=1<<1, CDMA=1<<3, 1xRTT=1<<6, GSM=1<<15)
    const val NETWORK_TYPE_BITMASK_GPRS = 1L shl 0
    const val NETWORK_TYPE_BITMASK_EDGE = 1L shl 1
    const val NETWORK_TYPE_BITMASK_UMTS = 1L shl 2
    const val NETWORK_TYPE_BITMASK_CDMA = 1L shl 3
    const val NETWORK_TYPE_BITMASK_1XRTT = 1L shl 6
    const val NETWORK_TYPE_BITMASK_HSDPA = 1L shl 7
    const val NETWORK_TYPE_BITMASK_HSUPA = 1L shl 8
    const val NETWORK_TYPE_BITMASK_HSPA = 1L shl 9
    const val NETWORK_TYPE_BITMASK_LTE = 1L shl 12
    const val NETWORK_TYPE_BITMASK_HSPAP = 1L shl 14
    const val NETWORK_TYPE_BITMASK_GSM = 1L shl 15
    const val NETWORK_TYPE_BITMASK_LTE_CA = 1L shl 18
    const val NETWORK_TYPE_BITMASK_NR = 1L shl 19

    const val BITMASK_2G: Long =
        NETWORK_TYPE_BITMASK_GSM or
            NETWORK_TYPE_BITMASK_GPRS or
            NETWORK_TYPE_BITMASK_EDGE or
            NETWORK_TYPE_BITMASK_CDMA or
            NETWORK_TYPE_BITMASK_1XRTT

    // AOSP RadioAccessFamily bitmasks for standard GSM/WCDMA/LTE/NR modes
    // (EnabledNetworkModePreferenceController.java:638-880)
    const val RAF_2G: Long = NETWORK_TYPE_BITMASK_GSM or NETWORK_TYPE_BITMASK_GPRS or NETWORK_TYPE_BITMASK_EDGE
    const val RAF_3G: Long = NETWORK_TYPE_BITMASK_UMTS or NETWORK_TYPE_BITMASK_HSDPA or
        NETWORK_TYPE_BITMASK_HSUPA or NETWORK_TYPE_BITMASK_HSPA or NETWORK_TYPE_BITMASK_HSPAP
    const val RAF_4G: Long = NETWORK_TYPE_BITMASK_LTE or NETWORK_TYPE_BITMASK_LTE_CA
    const val RAF_5G: Long = NETWORK_TYPE_BITMASK_NR

    // --- Print job states (AOSP PrintJobInfo.STATE_*) ---
    const val PRINT_STATE_CREATED = 1
    const val PRINT_STATE_QUEUED = 2
    const val PRINT_STATE_STARTED = 3
    const val PRINT_STATE_BLOCKED = 4
    const val PRINT_STATE_COMPLETED = 5
    const val PRINT_STATE_FAILED = 6
    const val PRINT_STATE_CANCELED = 7

    sealed interface ResolvedNetworkDestination {
        data object Network : ResolvedNetworkDestination
        data object Internet : ResolvedNetworkDestination
        data object WifiSavedNetworks : ResolvedNetworkDestination
        data object WifiPreferences : ResolvedNetworkDestination
        data class WifiDetails(val ssid: String? = null) : ResolvedNetworkDestination
        data object HotspotTethering : ResolvedNetworkDestination
        data object WifiHotspot : ResolvedNetworkDestination
        data object VpnList : ResolvedNetworkDestination
        data object PrivateDns : ResolvedNetworkDestination
        data object DataSaver : ResolvedNetworkDestination
        data object MobileSims : ResolvedNetworkDestination
        data class MobileNetworkDetail(val subId: Int) : ResolvedNetworkDestination
        data class ApnList(val subId: Int) : ResolvedNetworkDestination
        data object Bluetooth : ResolvedNetworkDestination
        data object Cast : ResolvedNetworkDestination
        data object Printing : ResolvedNetworkDestination
        data object Nfc : ResolvedNetworkDestination
    }

    /**
     * Resolves migrated public `android.settings.*` and internal `org.vibeos.settings.*` network
     * actions to their native VibeOS v5 destination.
     */
    fun resolveNetworkIntent(
        action: String?,
        subId: Int = -1,
        wifiSsid: String? = null,
    ): ResolvedNetworkDestination? = when (action) {
        SettingsActions.ACTION_NETWORK,
        ACTION_WIRELESS_SETTINGS,
        ACTION_AIRPLANE_MODE_SETTINGS,
        ACTION_SIM_SUB_INFO_SETTINGS -> ResolvedNetworkDestination.Network

        SettingsActions.ACTION_INTERNET,
        ACTION_WIFI_SETTINGS,
        ACTION_NETWORK_PROVIDER_SETTINGS,
        ACTION_PICK_WIFI_NETWORK -> ResolvedNetworkDestination.Internet

        SettingsActions.ACTION_WIFI_SAVED,
        ACTION_WIFI_SAVED_NETWORK_SETTINGS -> ResolvedNetworkDestination.WifiSavedNetworks

        SettingsActions.ACTION_WIFI_PREFERENCES,
        ACTION_WIFI_IP_SETTINGS -> ResolvedNetworkDestination.WifiPreferences

        ACTION_WIFI_DETAILS_SETTINGS -> {
            val cleaned = wifiSsid?.trim()?.takeIf { it.isNotEmpty() }
            if (cleaned != null) {
                ResolvedNetworkDestination.WifiDetails(cleaned)
            } else {
                ResolvedNetworkDestination.Internet
            }
        }

        SettingsActions.ACTION_HOTSPOT,
        ACTION_TETHER_SETTINGS -> ResolvedNetworkDestination.HotspotTethering

        ACTION_WIFI_TETHER_SETTINGS -> ResolvedNetworkDestination.WifiHotspot

        SettingsActions.ACTION_VPN,
        ACTION_VPN_SETTINGS,
        ACTION_NET_VPN_SETTINGS -> ResolvedNetworkDestination.VpnList

        SettingsActions.ACTION_PRIVATE_DNS -> ResolvedNetworkDestination.PrivateDns

        SettingsActions.ACTION_DATA_SAVER,
        ACTION_DATA_SAVER_SETTINGS -> ResolvedNetworkDestination.DataSaver

        SettingsActions.ACTION_SIMS,
        ACTION_MOBILE_NETWORK_LIST,
        ACTION_MANAGE_ALL_SIM_PROFILES_SETTINGS -> ResolvedNetworkDestination.MobileSims

        ACTION_NETWORK_OPERATOR_SETTINGS,
        ACTION_DATA_ROAMING_SETTINGS -> {
            if (subId >= 0) {
                ResolvedNetworkDestination.MobileNetworkDetail(subId)
            } else {
                ResolvedNetworkDestination.MobileSims
            }
        }

        ACTION_APN_SETTINGS -> ResolvedNetworkDestination.ApnList(subId)

        SettingsActions.ACTION_BLUETOOTH,
        ACTION_BLUETOOTH_SETTINGS,
        ACTION_CONNECTED_DEVICES -> ResolvedNetworkDestination.Bluetooth

        SettingsActions.ACTION_CAST,
        ACTION_CAST_SETTINGS -> ResolvedNetworkDestination.Cast

        SettingsActions.ACTION_PRINTING,
        ACTION_PRINT_SETTINGS -> ResolvedNetworkDestination.Printing

        SettingsActions.ACTION_NFC,
        ACTION_NFC_SETTINGS,
        ACTION_NFC_PAYMENT_SETTINGS -> ResolvedNetworkDestination.Nfc

        else -> null
    }

    // --- Wi-Fi security, formatting & validation (WifiConfigController2 & WifiNetworkDetailsFragment) ---

    enum class WifiSecurityOption(
        val label: String,
        val wifiConfigType: Int,
        val authKind: WifiSecuritySupport.AuthKind,
    ) {
        NONE("None", WifiSecuritySupport.TYPE_OPEN, WifiSecuritySupport.AuthKind.OPEN),
        ENHANCED_OPEN("Enhanced Open", WifiSecuritySupport.TYPE_OWE, WifiSecuritySupport.AuthKind.OWE),
        WEP("WEP", WifiSecuritySupport.TYPE_WEP, WifiSecuritySupport.AuthKind.WEP),
        WPA_WPA2_PERSONAL("WPA/WPA2-Personal", WifiSecuritySupport.TYPE_PSK, WifiSecuritySupport.AuthKind.PSK),
        WPA3_PERSONAL("WPA3-Personal", WifiSecuritySupport.TYPE_SAE, WifiSecuritySupport.AuthKind.SAE),
        ENTERPRISE_EAP("WPA/WPA2/WPA3-Enterprise", WifiSecuritySupport.TYPE_EAP, WifiSecuritySupport.AuthKind.ENTERPRISE),
    }

    fun availableWifiSecurityOptions(
        wpa3SaeSupported: Boolean,
        enhancedOpenSupported: Boolean,
    ): List<WifiSecurityOption> = buildList {
        add(WifiSecurityOption.NONE)
        if (enhancedOpenSupported) add(WifiSecurityOption.ENHANCED_OPEN)
        add(WifiSecurityOption.WEP)
        add(WifiSecurityOption.WPA_WPA2_PERSONAL)
        if (wpa3SaeSupported) add(WifiSecurityOption.WPA3_PERSONAL)
        add(WifiSecurityOption.ENTERPRISE_EAP)
    }

    fun securityOptionFromTypes(
        securityTypes: Collection<Int>,
        wpa3SaeSupported: Boolean = true,
        enhancedOpenSupported: Boolean = true,
    ): WifiSecurityOption = when (
        WifiSecuritySupport.classify(securityTypes, wpa3SaeSupported, enhancedOpenSupported)
    ) {
        WifiSecuritySupport.AuthKind.OPEN -> WifiSecurityOption.NONE
        WifiSecuritySupport.AuthKind.OWE,
        WifiSecuritySupport.AuthKind.OWE_TRANSITION -> WifiSecurityOption.ENHANCED_OPEN
        WifiSecuritySupport.AuthKind.WEP -> WifiSecurityOption.WEP
        WifiSecuritySupport.AuthKind.PSK,
        WifiSecuritySupport.AuthKind.PSK_SAE_TRANSITION -> WifiSecurityOption.WPA_WPA2_PERSONAL
        WifiSecuritySupport.AuthKind.SAE -> WifiSecurityOption.WPA3_PERSONAL
        WifiSecuritySupport.AuthKind.ENTERPRISE -> WifiSecurityOption.ENTERPRISE_EAP
    }

    fun wifiSecurityLabel(securityType: Int): String = when (securityType) {
        WifiSecuritySupport.TYPE_OPEN -> "None"
        WifiSecuritySupport.TYPE_OWE -> "Enhanced Open"
        WifiSecuritySupport.TYPE_WEP -> "WEP"
        WifiSecuritySupport.TYPE_PSK -> "WPA/WPA2-Personal"
        WifiSecuritySupport.TYPE_SAE -> "WPA3-Personal"
        WifiSecuritySupport.TYPE_EAP -> "WPA/WPA2-Enterprise"
        WifiSecuritySupport.TYPE_EAP_WPA3_ENTERPRISE -> "WPA3-Enterprise"
        WifiSecuritySupport.TYPE_EAP_WPA3_ENTERPRISE_192_BIT -> "WPA3-Enterprise 192-bit"
        else -> "Secured"
    }

    /** AOSP `R.array.wifi_signal`: `["Poor", "Poor", "Fair", "Good", "Excellent"]`. */
    fun wifiSignalLabelFromLevel(level0To4: Int): String = when (level0To4.coerceIn(0, 4)) {
        4 -> "Excellent"
        3 -> "Good"
        2 -> "Fair"
        else -> "Poor"
    }

    fun wifiFrequencyBandLabel(frequencyMhz: Int): String? = when {
        frequencyMhz in 2400..2500 -> "2.4 GHz"
        frequencyMhz in 4900..5900 -> "5 GHz"
        frequencyMhz in 5925..7125 -> "6 GHz"
        frequencyMhz >= 58000 -> "60 GHz"
        else -> null
    }

    /** Maps `ScanResult.WIFI_STANDARD_*` to human label (`WifiEntry.getStandardString`). */
    fun wifiStandardLabel(standard: Int): String? = when (standard) {
        1 -> "Legacy"
        4 -> "Wi-Fi 4"
        5 -> "Wi-Fi 5"
        6 -> "Wi-Fi 6"
        7 -> "Wi-Fi 6"
        8 -> "Wi-Fi 7"
        else -> null
    }

    fun meteredLabel(meteredOverride: Int): String = when (meteredOverride) {
        METERED_YES -> "Treat as metered"
        METERED_NO -> "Treat as unmetered"
        else -> "Detect automatically"
    }

    fun privacyLabel(macRandomizationSetting: Int): String = when (macRandomizationSetting) {
        RANDOMIZATION_NONE -> "Use device MAC"
        else -> "Use randomized MAC"
    }

    fun proxyLabel(proxyMode: Int): String = when (proxyMode) {
        PROXY_MANUAL -> "Manual"
        PROXY_PAC -> "Proxy Auto-Config"
        else -> "None"
    }

    /**
     * Escapes Wi-Fi QR special chars (`\`, `,`, `;`, `:`) matching AOSP
     * `WifiNetworkConfig.java:155-185`.
     */
    fun escapeWifiQrValue(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            if (ch == '\\' || ch == ',' || ch == ';' || ch == ':') {
                sb.append('\\')
            }
            sb.append(ch)
        }
        return sb.toString()
    }

    /**
     * Builds AOSP `WifiNetworkConfig` QR payload (`WIFI:S:...;T:...;P:...;H:...;;`),
     * matching `WifiDppUtils.java:149-197` and `WifiQrCode.java:69-72`.
     */
    fun formatWifiQrCode(
        ssid: String,
        securityToken: String,
        password: String?,
        hidden: Boolean = false,
    ): String {
        val sb = StringBuilder("WIFI:S:")
        sb.append(escapeWifiQrValue(ssid)).append(';')
        if (securityToken.isNotEmpty() && securityToken != "nopass") {
            sb.append("T:").append(securityToken).append(';')
        }
        if (!password.isNullOrEmpty() && securityToken != "nopass") {
            sb.append("P:").append(escapeWifiQrValue(password)).append(';')
        }
        if (hidden) {
            sb.append("H:true;")
        }
        sb.append(';')
        return sb.toString()
    }

    fun wifiQrSecurityToken(securityType: Int): String? = when (securityType) {
        WifiSecuritySupport.TYPE_OPEN, WifiSecuritySupport.TYPE_OWE -> "nopass"
        WifiSecuritySupport.TYPE_WEP -> "WEP"
        WifiSecuritySupport.TYPE_PSK -> "WPA"
        WifiSecuritySupport.TYPE_SAE -> "SAE"
        else -> null
    }

    /** Strict IPv4 dotted-quad check (matches AOSP `InetAddresses.parseNumericAddress` for IPv4). */
    fun isValidIpv4Address(raw: String): Boolean {
        val trimmed = raw.trim()
        val parts = trimmed.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            if (part.isEmpty() || part.length > 3 || !part.all { it.isDigit() }) return false
            if (part.length > 1 && part.startsWith('0')) return false
            val num = part.toIntOrNull() ?: return false
            num in 0..255
        }
    }

    /** Converts IPv4 prefix length `0..32` to dotted subnet mask (AOSP `Inet4AddressUtils`). */
    fun prefixLengthToSubnetMask(prefixLength: Int): String {
        val clamped = prefixLength.coerceIn(0, 32)
        val mask = if (clamped == 0) 0L else (0xFFFFFFFFL shl (32 - clamped)) and 0xFFFFFFFFL
        return "${(mask ushr 24) and 0xFF}.${(mask ushr 16) and 0xFF}.${(mask ushr 8) and 0xFF}.${mask and 0xFF}"
    }

    /** Validates Manual or PAC proxy configuration matching AOSP `ProxyUtils.validate`. */
    fun validateProxyConfig(
        proxyMode: Int,
        host: String,
        port: String,
        pacUrl: String,
    ): String? = when (proxyMode) {
        PROXY_NONE -> null
        PROXY_MANUAL -> {
            val h = host.trim()
            if (h.isEmpty()) {
                "Enter a proxy hostname"
            } else if (!isValidIpv4Address(h) && !isValidHostnameLabelSequence(h)) {
                "Proxy hostname isn’t valid"
            } else {
                val p = port.trim().toIntOrNull()
                if (p == null || p !in 1..65535) {
                    "Enter a proxy port between 1 and 65535"
                } else {
                    null
                }
            }
        }
        PROXY_PAC -> {
            val url = pacUrl.trim()
            if (url.isEmpty()) {
                "Enter a PAC URL"
            } else if (!url.startsWith("http://", ignoreCase = true) &&
                !url.startsWith("https://", ignoreCase = true)
            ) {
                "PAC URL must start with http:// or https://"
            } else {
                null
            }
        }
        else -> null
    }

    /** Validates Add/Edit Wi-Fi form matching AOSP `WifiConfigController2.isSubmittable` (L600-635). */
    fun validateWifiAddEdit(
        ssid: String,
        security: WifiSecurityOption,
        password: String,
        passwordOptionalOnEdit: Boolean = false,
        staticIp: Boolean = false,
        ipAddress: String = "",
        gateway: String = "",
        prefixLength: String = "24",
        dns1: String = "",
        dns2: String = "",
        proxyMode: Int = PROXY_NONE,
        proxyHost: String = "",
        proxyPort: String = "",
        proxyPacUrl: String = "",
        eapMethod: Int = EAP_METHOD_PEAP,
        eapCaCertMode: String = EAP_CA_UNSPECIFIED,
        eapDomain: String = "",
        eapUserCert: String = EAP_USER_CERT_NONE,
    ): String? {
        val ssidBytes = ssid.toByteArray(Charsets.UTF_8).size
        if (ssid.isEmpty()) return "Enter a network name"
        if (ssidBytes > 32) return "Network name must be 32 bytes or fewer"
        if (security == WifiSecurityOption.ENTERPRISE_EAP) {
            if (eapShowsCaCert(eapMethod)) {
                if (eapCaCertMode.isBlank() || eapCaCertMode == EAP_CA_UNSPECIFIED) {
                    return "Select a CA certificate"
                }
                if (eapShowsDomainAndOcsp(eapMethod, eapCaCertMode) && eapDomain.isBlank()) {
                    return "Enter a server domain"
                }
            }
            if (eapRequiresUserCert(eapMethod) &&
                (eapUserCert.isBlank() ||
                    eapUserCert == EAP_USER_CERT_NONE ||
                    eapUserCert == EAP_USER_CERT_UNSPECIFIED)
            ) {
                return "Select a user certificate"
            }
        } else if (WifiSecuritySupport.requiresPassword(security.authKind)) {
            if (!(passwordOptionalOnEdit && password.isEmpty()) &&
                !WifiSecuritySupport.isPasswordValid(security.authKind, password)
            ) {
                return when (security) {
                    WifiSecurityOption.WEP -> "WEP key must be 5/13 ASCII characters or 10/26/58 hex digits"
                    WifiSecurityOption.WPA3_PERSONAL -> "Password must be 1 to 63 characters"
                    else -> "Password must be 8 to 63 characters (or 64 hex digits)"
                }
            }
        }
        val proxyErr = validateProxyConfig(proxyMode, proxyHost, proxyPort, proxyPacUrl)
        if (proxyErr != null) return proxyErr
        if (staticIp) {
            if (!isValidIpv4Address(ipAddress)) return "Enter a valid IP address"
            if (gateway.isNotBlank() && !isValidIpv4Address(gateway)) return "Enter a valid gateway address"
            val prefix = prefixLength.trim().toIntOrNull()
            if (prefix == null || prefix !in 0..32) return "Network prefix length must be between 0 and 32"
            if (dns1.isNotBlank() && !isValidIpv4Address(dns1)) return "Enter a valid DNS 1 address"
            if (dns2.isNotBlank() && !isValidIpv4Address(dns2)) return "Enter a valid DNS 2 address"
        }
        return null
    }

    // --- Hotspot & Tethering (WifiTetherSettings / WifiHotspotRepository) ---

    enum class HotspotBandOption(val label: String) {
        BAND_2GHZ("2.4 GHz"),
        BAND_5GHZ("5 GHz"),
        BAND_2GHZ_5GHZ("2.4 and 5 GHz"),
        BAND_6GHZ("6 GHz"),
        BAND_2GHZ_6GHZ("2.4 and 6 GHz"),
    }

    fun hotspotSecurityLabel(securityType: Int): String = when (securityType) {
        HOTSPOT_SECURITY_WPA3_SAE -> "WPA3-Personal"
        HOTSPOT_SECURITY_WPA2_WPA3 -> "WPA2/WPA3-Personal"
        HOTSPOT_SECURITY_WPA2_PSK -> "WPA2-Personal"
        HOTSPOT_SECURITY_OPEN -> "None"
        else -> "WPA2-Personal"
    }

    fun availableHotspotSecurities(wpa3SaeSupported: Boolean): List<Int> = buildList {
        if (wpa3SaeSupported) {
            add(HOTSPOT_SECURITY_WPA3_SAE)
            add(HOTSPOT_SECURITY_WPA2_WPA3)
        }
        add(HOTSPOT_SECURITY_WPA2_PSK)
        add(HOTSPOT_SECURITY_OPEN)
    }

    /** AOSP `WifiTetherSSIDPreferenceController`: 1..32 UTF-8 bytes. */
    fun validateHotspotSsid(ssid: String): String? {
        val bytes = ssid.toByteArray(Charsets.UTF_8).size
        return when {
            bytes == 0 -> "Enter a hotspot name"
            bytes > 32 -> "Hotspot name must be 32 bytes or fewer"
            else -> null
        }
    }

    /** AOSP `WifiUtils.isHotspotPasswordValid`: 8..63 UTF-8 bytes when secured. */
    fun validateHotspotPassword(password: String, securityType: Int): String? {
        if (securityType == HOTSPOT_SECURITY_OPEN) return null
        val bytes = password.toByteArray(Charsets.UTF_8).size
        return when {
            bytes < 8 -> "Password must be at least 8 characters"
            bytes > 63 -> "Password must be 63 characters or fewer"
            else -> null
        }
    }

    fun formatHotspotQrCode(ssid: String, securityType: Int, passphrase: String?): String {
        val token = when (securityType) {
            HOTSPOT_SECURITY_OPEN -> "nopass"
            HOTSPOT_SECURITY_WPA3_SAE -> "SAE"
            else -> "WPA"
        }
        return formatWifiQrCode(ssid, token, passphrase, hidden = false)
    }

    fun formatHotspotSubtitle(enabled: Boolean, ssid: String, clientsCount: Int): String = when {
        !enabled -> "Off"
        clientsCount == 1 -> "$ssid · 1 device connected"
        clientsCount > 1 -> "$ssid · $clientsCount devices connected"
        else -> "$ssid · On"
    }

    // --- VPN (VpnSettings / ConfigDialog / ManageablePreference) ---

    enum class VpnTypeOption(val typeConstant: Int, val label: String) {
        IKEV2_IPSEC_USER_PASS(VPN_TYPE_IKEV2_IPSEC_USER_PASS, "IKEv2/IPSec MSCHAPv2"),
        IKEV2_IPSEC_PSK(VPN_TYPE_IKEV2_IPSEC_PSK, "IKEv2/IPSec PSK"),
        IKEV2_IPSEC_RSA(VPN_TYPE_IKEV2_IPSEC_RSA, "IKEv2/IPSec RSA"),
    }

    fun vpnTypeFromConstant(type: Int): VpnTypeOption? =
        VpnTypeOption.entries.firstOrNull { it.typeConstant == type }

    /** AOSP `VpnProfile.isLegacyType`: types 0..5 (PPTP/L2TP/IPSec Xauth) are deprecated in AOSP 17. */
    fun isLegacyVpnType(type: Int): Boolean = type in 0..5

    /** AOSP `res/values/arrays.xml:999-1013` (`vpn_states`). */
    fun vpnStateLabel(state: Int): String = when (state) {
        VPN_STATE_INITIALIZING -> "Initializing…"
        VPN_STATE_CONNECTING -> "Connecting…"
        VPN_STATE_CONNECTED -> "Connected"
        VPN_STATE_TIMEOUT -> "Timeout"
        VPN_STATE_FAILED -> "Unsuccessful"
        else -> "Disconnected"
    }

    /** AOSP `ManageablePreference.java:109-133`. */
    fun formatVpnItemSubtitle(
        state: Int,
        isAlwaysOn: Boolean,
        isLockdown: Boolean = false,
        isInsecure: Boolean = false,
    ): String {
        val parts = mutableListOf(vpnStateLabel(state))
        if (isAlwaysOn) {
            parts.add(if (isLockdown) "Always on · Block without VPN" else "Always on")
        }
        if (isInsecure) {
            parts.add("Not secure")
        }
        return parts.joinToString(" / ")
    }

    /** AOSP `ConfigDialog.java:403-432` validation for the 3 AOSP 17 IKEv2 VPN types. */
    fun validateVpnProfile(
        name: String,
        type: VpnTypeOption,
        server: String,
        ipsecIdentifier: String,
        ipsecSecret: String,
        userCert: String,
        proxyManual: Boolean,
        proxyHost: String,
        proxyPort: String,
    ): String? {
        if (name.trim().isEmpty()) return "Enter a VPN name"
        if (server.trim().isEmpty()) return "Enter a server address"
        if (ipsecIdentifier.trim().isEmpty()) return "Enter an IPSec identifier"
        if (type == VpnTypeOption.IKEV2_IPSEC_PSK && ipsecSecret.isEmpty()) {
            return "Enter an IPSec pre-shared key"
        }
        if (type == VpnTypeOption.IKEV2_IPSEC_RSA && userCert.trim().isEmpty()) {
            return "Select an IPSec user certificate"
        }
        if (proxyManual) {
            val proxyErr = validateProxyConfig(PROXY_MANUAL, proxyHost, proxyPort, "")
            if (proxyErr != null) return proxyErr
        }
        return null
    }

    /** AOSP `Ikev2VpnProfile.isValidVpnProfile` (`Ikev2VpnProfile.java:693-719`). */
    fun isValidVpnLockdownProfile(
        type: VpnTypeOption,
        server: String,
        ipsecIdentifier: String,
        username: String,
        password: String,
        ipsecSecret: String,
        userCert: String,
    ): Boolean {
        if (server.trim().isEmpty() || ipsecIdentifier.trim().isEmpty()) return false
        return when (type) {
            VpnTypeOption.IKEV2_IPSEC_USER_PASS -> username.isNotEmpty() && password.isNotEmpty()
            VpnTypeOption.IKEV2_IPSEC_PSK -> ipsecSecret.isNotEmpty()
            VpnTypeOption.IKEV2_IPSEC_RSA -> userCert.trim().isNotEmpty()
        }
    }

    // --- Private DNS (PrivateDnsModeDialogPreference & PrivateDnsPreferenceController) ---

    enum class PrivateDnsMode(val globalValue: String, val intMode: Int, val label: String) {
        OFF("off", 1, "Off"),
        OPPORTUNISTIC("opportunistic", 2, "Automatic"),
        PROVIDER_HOSTNAME("hostname", 3, "Private DNS provider hostname"),
    }

    fun parsePrivateDnsMode(raw: String?, defaultRaw: String? = null): PrivateDnsMode {
        val effective = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            ?: defaultRaw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        return when (effective) {
            "off" -> PrivateDnsMode.OFF
            "hostname" -> PrivateDnsMode.PROVIDER_HOSTNAME
            else -> PrivateDnsMode.OPPORTUNISTIC
        }
    }

    private fun isValidHostnameLabelSequence(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        val labels = host.split('.')
        if (labels.any { it.isEmpty() || it.length > 63 }) return false
        return labels.all { label ->
            val first = label.first()
            val last = label.last()
            if (!first.isLetterOrDigit() || !last.isLetterOrDigit()) return false
            label.all { ch -> ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' }
        }
    }

    /**
     * Matches Guava `InternetDomainName.isValid(hostname)` used by AOSP
     * `PrivateDnsModeDialogPreference.java:242-276`: valid multi-label DNS hostname,
     * rejecting bare IPv4 literals and single-label names.
     */
    fun isValidPrivateDnsHostname(raw: String): Boolean {
        val host = raw.trim().removeSuffix(".")
        if (host.isEmpty() || host.length > 253) return false
        val labels = host.split('.')
        if (labels.size < 2) return false
        if (isValidIpv4Address(host)) return false
        if (!isValidHostnameLabelSequence(host)) return false
        // Top-level label cannot be all digits
        if (labels.last().all { it.isDigit() }) return false
        return true
    }

    /** Exact AOSP `PrivateDnsModeDialogPreference.java:242-276` validation strings. */
    fun validatePrivateDnsHostname(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "The field is required"
        if (!isValidPrivateDnsHostname(trimmed)) return "The hostname you typed isn’t valid"
        return null
    }

    /** Exact AOSP `PrivateDnsPreferenceController.java:122-140` summary logic. */
    fun formatPrivateDnsStatus(
        mode: PrivateDnsMode,
        hostname: String,
        validatedServersPresent: Boolean,
    ): String = when (mode) {
        PrivateDnsMode.OFF -> "Off"
        PrivateDnsMode.OPPORTUNISTIC -> if (validatedServersPresent) "On" else "Automatic"
        PrivateDnsMode.PROVIDER_HOSTNAME -> {
            if (validatedServersPresent && hostname.isNotBlank()) hostname.trim() else "Couldn’t connect"
        }
    }

    // --- Data Saver (DataSaverController.kt:78-92) ---

    fun formatUnrestrictedDataSummary(count: Int): String = when (count) {
        1 -> "1 app allowed to use unrestricted data when Data Saver is on"
        else -> "$count apps allowed to use unrestricted data when Data Saver is on"
    }

    // --- Mobile Network, SIMs & APNs ---

    data class SimColorPreset(
        val name: String,
        val storageArgb: Int,
        val displayDarkArgb: Int,
    )

    /**
     * Exact AOSP 17 SIM color presets (`packages/apps/Settings/res/values/arrays.xml:1139-1156`,
     * `RenameMobileNetworkDialogFragment.java:105-118`).
     */
    val SIM_COLOR_PRESETS: List<SimColorPreset> = listOf(
        SimColorPreset("Cyan", 0xFF006D74.toInt(), 0xFF4DD0E1.toInt()),
        SimColorPreset("Blue", 0xFF185ABC.toInt(), 0xFF8AB4F8.toInt()),
        SimColorPreset("Green", 0xFF137333.toInt(), 0xFF81C995.toInt()),
        SimColorPreset("Purple", 0xFF7627BB.toInt(), 0xFFC58AF9.toInt()),
        SimColorPreset("Pink", 0xFFB80672.toInt(), 0xFFFF8BCB.toInt()),
        SimColorPreset("Orange", 0xFF995400.toInt(), 0xFFFCAD70.toInt()),
    )

    fun simColorName(storageArgb: Int): String =
        SIM_COLOR_PRESETS.firstOrNull {
            it.storageArgb == storageArgb || it.displayDarkArgb == storageArgb
        }?.name ?: "Cyan"

    enum class PreferredNetworkOption(val label: String, val rafBitmask: Long) {
        MODE_5G("5G (recommended)", RAF_5G or RAF_4G or RAF_3G or RAF_2G),
        MODE_4G("4G", RAF_4G or RAF_3G or RAF_2G),
        MODE_3G("3G", RAF_3G or RAF_2G),
        MODE_2G("2G", RAF_2G),
    }

    fun preferredNetworkOptionFromBitmask(bitmask: Long): PreferredNetworkOption = when {
        (bitmask and NETWORK_TYPE_BITMASK_NR) != 0L -> PreferredNetworkOption.MODE_5G
        (bitmask and RAF_4G) != 0L -> PreferredNetworkOption.MODE_4G
        (bitmask and RAF_3G) != 0L -> PreferredNetworkOption.MODE_3G
        else -> PreferredNetworkOption.MODE_2G
    }

    fun availablePreferredNetworkOptions(
        supportedRaf: Long,
        carrierAllowedRaf: Long,
        allow2gInPicker: Boolean,
    ): List<PreferredNetworkOption> = buildList {
        val effective = supportedRaf and carrierAllowedRaf
        if ((effective and NETWORK_TYPE_BITMASK_NR) != 0L) add(PreferredNetworkOption.MODE_5G)
        if ((effective and RAF_4G) != 0L) add(PreferredNetworkOption.MODE_4G)
        if ((effective and RAF_3G) != 0L) add(PreferredNetworkOption.MODE_3G)
        if (allow2gInPicker && (effective and RAF_2G) != 0L) add(PreferredNetworkOption.MODE_2G)
        if (isEmpty()) add(PreferredNetworkOption.MODE_4G)
    }

    /**
     * AOSP 17 `Enable2gPreferenceController.java:256-320`:
     * "2G network protection" is **inverted** relative to the bitmask — protection is ON when
     * `BITMASK_2G` bits are **cleared** (`== 0L`).
     */
    fun is2gProtectionEnabled(allowedBitmaskForEnable2g: Long): Boolean =
        (allowedBitmaskForEnable2g and BITMASK_2G) == 0L

    fun apply2gProtectionToggle(currentAllowedBitmask: Long, enableProtection: Boolean): Long =
        if (enableProtection) {
            currentAllowedBitmask and BITMASK_2G.inv()
        } else {
            currentAllowedBitmask or BITMASK_2G
        }

    fun wifiCallingModeLabel(mode: Int): String = when (mode) {
        WFC_MODE_WIFI_ONLY -> "Wi-Fi only"
        WFC_MODE_CELLULAR_PREFERRED -> "Call over mobile network"
        else -> "Call over Wi-Fi"
    }

    fun apnAuthTypeLabel(authType: Int): String = when (authType) {
        0 -> "None"
        1 -> "PAP"
        2 -> "CHAP"
        3 -> "PAP or CHAP"
        else -> "Not set"
    }

    fun apnProtocolLabel(protocol: String): String = when (protocol.uppercase()) {
        "IP" -> "IPv4"
        "IPV6" -> "IPv6"
        else -> "IPv4/IPv6"
    }

    fun validateApnDraft(name: String, apn: String): String? = when {
        name.trim().isEmpty() -> "The Name field can’t be empty"
        apn.trim().isEmpty() -> "The APN field can’t be empty"
        else -> null
    }

    // --- Printing (`UserState.java:1055-1105`) ---

    fun parseDisabledPrintServices(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.split(':')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toCollection(LinkedHashSet())
    }

    fun encodeDisabledPrintServices(disabledComponents: Collection<String>): String =
        disabledComponents.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(":")

    fun updateDisabledPrintServices(
        currentRaw: String?,
        componentFlattened: String,
        enableService: Boolean,
    ): String {
        val set = parseDisabledPrintServices(currentRaw).toMutableSet()
        if (enableService) {
            set.remove(componentFlattened)
        } else {
            set.add(componentFlattened)
        }
        return encodeDisabledPrintServices(set)
    }

    fun printJobStateLabel(state: Int): String = when (state) {
        PRINT_STATE_QUEUED -> "Queued"
        PRINT_STATE_STARTED -> "Printing"
        PRINT_STATE_BLOCKED -> "Blocked"
        PRINT_STATE_FAILED -> "Failed"
        PRINT_STATE_COMPLETED -> "Completed"
        PRINT_STATE_CANCELED -> "Canceled"
        else -> "Preparing"
    }

    // --- NFC (`NfcAndPaymentFragment` / `DefaultPaymentSettingsPreferenceController`) ---

    fun formatContactlessPaymentSummary(
        nfcEnabled: Boolean,
        hasPaymentApps: Boolean,
        defaultPaymentLabel: String?,
    ): String = when {
        !nfcEnabled -> "Unavailable because NFC is off"
        !hasPaymentApps -> "To use, first install a payment app"
        !defaultPaymentLabel.isNullOrBlank() -> defaultPaymentLabel
        else -> "Not set"
    }
}
