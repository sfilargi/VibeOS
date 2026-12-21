/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM host unit tests for [NetworkSettingsLogic] (`v36-native-network`).
 */
class NetworkSettingsLogicTest {

    @Test
    fun intentResolution_allMigratedPublicAndInternalActionsResolveCorrectly() {
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.Network,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_WIRELESS_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.Network,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_AIRPLANE_MODE_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.Internet,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_WIFI_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.WifiSavedNetworks,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_WIFI_SAVED_NETWORK_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.WifiPreferences,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_WIFI_IP_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.WifiDetails("Office"),
            NetworkSettingsLogic.resolveNetworkIntent(
                NetworkSettingsLogic.ACTION_WIFI_DETAILS_SETTINGS,
                wifiSsid = "Office",
            ),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.HotspotTethering,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_TETHER_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.WifiHotspot,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_WIFI_TETHER_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.VpnList,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_VPN_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.PrivateDns,
            NetworkSettingsLogic.resolveNetworkIntent(SettingsActions.ACTION_PRIVATE_DNS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.DataSaver,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_DATA_SAVER_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.MobileSims,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_MOBILE_NETWORK_LIST),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.MobileNetworkDetail(3),
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_DATA_ROAMING_SETTINGS, subId = 3),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.ApnList(2),
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_APN_SETTINGS, subId = 2),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.Bluetooth,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_BLUETOOTH_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.Cast,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_CAST_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.Printing,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_PRINT_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.Nfc,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_NFC_SETTINGS),
        )
        assertEquals(
            NetworkSettingsLogic.ResolvedNetworkDestination.Nfc,
            NetworkSettingsLogic.resolveNetworkIntent(NetworkSettingsLogic.ACTION_NFC_PAYMENT_SETTINGS),
        )
        assertNull(NetworkSettingsLogic.resolveNetworkIntent("android.settings.UNKNOWN"))
    }

    @Test
    fun wifiQrFormattingAndValidation_matchAospRules() {
        assertEquals("Home\\;Net\\:1", NetworkSettingsLogic.escapeWifiQrValue("Home;Net:1"))
        assertEquals(
            "WIFI:S:Home\\;Net;T:SAE;P:p\\,ass\\\\1;H:true;;",
            NetworkSettingsLogic.formatWifiQrCode("Home;Net", "SAE", "p,ass\\1", hidden = true),
        )
        assertEquals(
            "WIFI:S:Cafe;;",
            NetworkSettingsLogic.formatWifiQrCode("Cafe", "nopass", null, hidden = false),
        )
        assertEquals("Excellent", NetworkSettingsLogic.wifiSignalLabelFromLevel(4))
        assertEquals("Good", NetworkSettingsLogic.wifiSignalLabelFromLevel(3))
        assertEquals("Fair", NetworkSettingsLogic.wifiSignalLabelFromLevel(2))
        assertEquals("Poor", NetworkSettingsLogic.wifiSignalLabelFromLevel(1))
        assertEquals("2.4 GHz", NetworkSettingsLogic.wifiFrequencyBandLabel(2437))
        assertEquals("5 GHz", NetworkSettingsLogic.wifiFrequencyBandLabel(5180))
        assertEquals("6 GHz", NetworkSettingsLogic.wifiFrequencyBandLabel(6115))
        assertEquals("Wi-Fi 6", NetworkSettingsLogic.wifiStandardLabel(6))
        assertEquals("Wi-Fi 7", NetworkSettingsLogic.wifiStandardLabel(8))
        assertEquals("255.255.255.0", NetworkSettingsLogic.prefixLengthToSubnetMask(24))
        assertEquals("255.255.0.0", NetworkSettingsLogic.prefixLengthToSubnetMask(16))

        assertTrue(NetworkSettingsLogic.isValidIpv4Address("192.168.1.42"))
        assertFalse(NetworkSettingsLogic.isValidIpv4Address("256.1.1.1"))
        assertFalse(NetworkSettingsLogic.isValidIpv4Address("01.2.3.4"))

        // Valid static IP + manual proxy Wi-Fi
        assertNull(
            NetworkSettingsLogic.validateWifiAddEdit(
                ssid = "Studio",
                security = NetworkSettingsLogic.WifiSecurityOption.WPA3_PERSONAL,
                password = "secretpassword",
                staticIp = true,
                ipAddress = "192.168.1.50",
                gateway = "192.168.1.1",
                prefixLength = "24",
                dns1 = "1.1.1.1",
                dns2 = "9.9.9.9",
                proxyMode = NetworkSettingsLogic.PROXY_MANUAL,
                proxyHost = "proxy.local",
                proxyPort = "8080",
            ),
        )
        // Rejects short PSK
        assertNotNull(
            NetworkSettingsLogic.validateWifiAddEdit(
                ssid = "Studio",
                security = NetworkSettingsLogic.WifiSecurityOption.WPA_WPA2_PERSONAL,
                password = "short",
            ),
        )
        // Rejects invalid PAC URL
        assertNotNull(
            NetworkSettingsLogic.validateProxyConfig(
                NetworkSettingsLogic.PROXY_PAC,
                "",
                "",
                "ftp://bad.pac",
            ),
        )
        // Rejects invalid prefix length
        assertNotNull(
            NetworkSettingsLogic.validateWifiAddEdit(
                ssid = "Studio",
                security = NetworkSettingsLogic.WifiSecurityOption.NONE,
                password = "",
                staticIp = true,
                ipAddress = "10.0.0.2",
                prefixLength = "33",
            ),
        )

        // Native Enterprise (EAP) validation (`WifiConfigController2.java:600-635`)
        // Missing CA cert rejected for PEAP
        assertNotNull(
            NetworkSettingsLogic.validateWifiAddEdit(
                ssid = "CorpWifi",
                security = NetworkSettingsLogic.WifiSecurityOption.ENTERPRISE_EAP,
                password = "secret",
                eapMethod = NetworkSettingsLogic.EAP_METHOD_PEAP,
                eapCaCertMode = NetworkSettingsLogic.EAP_CA_UNSPECIFIED,
            ),
        )
        // Missing domain rejected when using system certs or custom CA alias
        assertNotNull(
            NetworkSettingsLogic.validateWifiAddEdit(
                ssid = "CorpWifi",
                security = NetworkSettingsLogic.WifiSecurityOption.ENTERPRISE_EAP,
                password = "secret",
                eapMethod = NetworkSettingsLogic.EAP_METHOD_PEAP,
                eapCaCertMode = NetworkSettingsLogic.EAP_CA_USE_SYSTEM,
                eapDomain = "",
            ),
        )
        // Valid PEAP with custom CA cert alias + domain passes
        assertNull(
            NetworkSettingsLogic.validateWifiAddEdit(
                ssid = "CorpWifi",
                security = NetworkSettingsLogic.WifiSecurityOption.ENTERPRISE_EAP,
                password = "secret",
                eapMethod = NetworkSettingsLogic.EAP_METHOD_PEAP,
                eapCaCertMode = "CorpRootCA",
                eapDomain = "radius.corp.example",
            ),
        )
        // Valid PEAP with Trust on First Use passes without domain
        assertNull(
            NetworkSettingsLogic.validateWifiAddEdit(
                ssid = "CorpWifi",
                security = NetworkSettingsLogic.WifiSecurityOption.ENTERPRISE_EAP,
                password = "secret",
                eapMethod = NetworkSettingsLogic.EAP_METHOD_PEAP,
                eapCaCertMode = NetworkSettingsLogic.EAP_CA_TRUST_ON_FIRST_USE,
            ),
        )
        // TLS requires user cert
        assertNotNull(
            NetworkSettingsLogic.validateWifiAddEdit(
                ssid = "CorpTls",
                security = NetworkSettingsLogic.WifiSecurityOption.ENTERPRISE_EAP,
                password = "",
                eapMethod = NetworkSettingsLogic.EAP_METHOD_TLS,
                eapCaCertMode = NetworkSettingsLogic.EAP_CA_USE_SYSTEM,
                eapDomain = "radius.corp.example",
                eapUserCert = NetworkSettingsLogic.EAP_USER_CERT_NONE,
            ),
        )
        assertNull(
            NetworkSettingsLogic.validateWifiAddEdit(
                ssid = "CorpTls",
                security = NetworkSettingsLogic.WifiSecurityOption.ENTERPRISE_EAP,
                password = "",
                eapMethod = NetworkSettingsLogic.EAP_METHOD_TLS,
                eapCaCertMode = NetworkSettingsLogic.EAP_CA_USE_SYSTEM,
                eapDomain = "radius.corp.example",
                eapUserCert = "ClientKey1",
            ),
        )
        // SIM-based EAP skips CA cert & domain
        assertNull(
            NetworkSettingsLogic.validateWifiAddEdit(
                ssid = "CarrierEap",
                security = NetworkSettingsLogic.WifiSecurityOption.ENTERPRISE_EAP,
                password = "",
                eapMethod = NetworkSettingsLogic.EAP_METHOD_AKA,
            ),
        )
    }

    @Test
    fun hotspotValidationAndQr_matchAospRules() {
        assertNull(NetworkSettingsLogic.validateHotspotSsid("VibeOS Hotspot"))
        assertNotNull(NetworkSettingsLogic.validateHotspotSsid(""))
        assertNotNull(NetworkSettingsLogic.validateHotspotSsid("a".repeat(33)))
        assertNull(
            NetworkSettingsLogic.validateHotspotPassword(
                "",
                NetworkSettingsLogic.HOTSPOT_SECURITY_OPEN,
            ),
        )
        assertNotNull(
            NetworkSettingsLogic.validateHotspotPassword(
                "1234567",
                NetworkSettingsLogic.HOTSPOT_SECURITY_WPA2_WPA3,
            ),
        )
        assertNull(
            NetworkSettingsLogic.validateHotspotPassword(
                "12345678",
                NetworkSettingsLogic.HOTSPOT_SECURITY_WPA2_WPA3,
            ),
        )
        assertEquals(
            "WIFI:S:MySpot;T:SAE;P:pass1234;;",
            NetworkSettingsLogic.formatHotspotQrCode(
                "MySpot",
                NetworkSettingsLogic.HOTSPOT_SECURITY_WPA3_SAE,
                "pass1234",
            ),
        )
        assertEquals("Off", NetworkSettingsLogic.formatHotspotSubtitle(false, "MySpot", 0))
        assertEquals("MySpot · 1 device connected", NetworkSettingsLogic.formatHotspotSubtitle(true, "MySpot", 1))
        assertEquals("MySpot · 3 devices connected", NetworkSettingsLogic.formatHotspotSubtitle(true, "MySpot", 3))
    }

    @Test
    fun vpnValidationAndLegacyFlags_matchAosp17() {
        assertTrue(NetworkSettingsLogic.isLegacyVpnType(0)) // PPTP
        assertTrue(NetworkSettingsLogic.isLegacyVpnType(1)) // L2TP/IPSec PSK
        assertFalse(NetworkSettingsLogic.isLegacyVpnType(NetworkSettingsLogic.VPN_TYPE_IKEV2_IPSEC_PSK))

        assertEquals(
            "Connected / Always on",
            NetworkSettingsLogic.formatVpnItemSubtitle(
                state = NetworkSettingsLogic.VPN_STATE_CONNECTED,
                isAlwaysOn = true,
            ),
        )
        assertEquals(
            "Disconnected / Not secure",
            NetworkSettingsLogic.formatVpnItemSubtitle(
                state = NetworkSettingsLogic.VPN_STATE_DISCONNECTED,
                isAlwaysOn = false,
                isInsecure = true,
            ),
        )
        assertNull(
            NetworkSettingsLogic.validateVpnProfile(
                name = "Work",
                type = NetworkSettingsLogic.VpnTypeOption.IKEV2_IPSEC_PSK,
                server = "vpn.example.com",
                ipsecIdentifier = "client1",
                ipsecSecret = "supersecret",
                userCert = "",
                proxyManual = false,
                proxyHost = "",
                proxyPort = "",
            ),
        )
        // Missing PSK rejected
        assertNotNull(
            NetworkSettingsLogic.validateVpnProfile(
                name = "Work",
                type = NetworkSettingsLogic.VpnTypeOption.IKEV2_IPSEC_PSK,
                server = "vpn.example.com",
                ipsecIdentifier = "client1",
                ipsecSecret = "",
                userCert = "",
                proxyManual = false,
                proxyHost = "",
                proxyPort = "",
            ),
        )
        // RSA requires user cert
        assertNotNull(
            NetworkSettingsLogic.validateVpnProfile(
                name = "Corp",
                type = NetworkSettingsLogic.VpnTypeOption.IKEV2_IPSEC_RSA,
                server = "vpn.example.com",
                ipsecIdentifier = "client1",
                ipsecSecret = "",
                userCert = "",
                proxyManual = false,
                proxyHost = "",
                proxyPort = "",
            ),
        )
        assertTrue(
            NetworkSettingsLogic.isValidVpnLockdownProfile(
                type = NetworkSettingsLogic.VpnTypeOption.IKEV2_IPSEC_USER_PASS,
                server = "vpn.example.com",
                ipsecIdentifier = "id",
                username = "alice",
                password = "pw",
                ipsecSecret = "",
                userCert = "",
            ),
        )
    }

    @Test
    fun privateDnsValidationAndStatus_matchAospRules() {
        assertTrue(NetworkSettingsLogic.isValidPrivateDnsHostname("dns.quad9.net"))
        assertTrue(NetworkSettingsLogic.isValidPrivateDnsHostname("one.one.one.one"))
        assertFalse(NetworkSettingsLogic.isValidPrivateDnsHostname("localhost"))
        assertFalse(NetworkSettingsLogic.isValidPrivateDnsHostname("1.1.1.1"))
        assertFalse(NetworkSettingsLogic.isValidPrivateDnsHostname("-bad.example.com"))
        assertFalse(NetworkSettingsLogic.isValidPrivateDnsHostname("bad.123"))

        assertEquals("The field is required", NetworkSettingsLogic.validatePrivateDnsHostname("   "))
        assertEquals(
            "The hostname you typed isn’t valid",
            NetworkSettingsLogic.validatePrivateDnsHostname("1.1.1.1"),
        )
        assertNull(NetworkSettingsLogic.validatePrivateDnsHostname("dns.quad9.net"))

        assertEquals(
            "Off",
            NetworkSettingsLogic.formatPrivateDnsStatus(NetworkSettingsLogic.PrivateDnsMode.OFF, "", false),
        )
        assertEquals(
            "Automatic",
            NetworkSettingsLogic.formatPrivateDnsStatus(NetworkSettingsLogic.PrivateDnsMode.OPPORTUNISTIC, "", false),
        )
        assertEquals(
            "On",
            NetworkSettingsLogic.formatPrivateDnsStatus(NetworkSettingsLogic.PrivateDnsMode.OPPORTUNISTIC, "", true),
        )
        assertEquals(
            "dns.quad9.net",
            NetworkSettingsLogic.formatPrivateDnsStatus(
                NetworkSettingsLogic.PrivateDnsMode.PROVIDER_HOSTNAME,
                "dns.quad9.net",
                true,
            ),
        )
        assertEquals(
            "Couldn’t connect",
            NetworkSettingsLogic.formatPrivateDnsStatus(
                NetworkSettingsLogic.PrivateDnsMode.PROVIDER_HOSTNAME,
                "dns.quad9.net",
                false,
            ),
        )
    }

    @Test
    fun mobileSim2gProtectionAndApn_matchAosp17() {
        val fullMask = NetworkSettingsLogic.RAF_5G or
            NetworkSettingsLogic.RAF_4G or
            NetworkSettingsLogic.RAF_3G or
            NetworkSettingsLogic.BITMASK_2G
        // 2G bits set -> protection OFF
        assertFalse(NetworkSettingsLogic.is2gProtectionEnabled(fullMask))
        // Turn protection ON -> clears BITMASK_2G
        val protectedMask = NetworkSettingsLogic.apply2gProtectionToggle(fullMask, enableProtection = true)
        assertTrue(NetworkSettingsLogic.is2gProtectionEnabled(protectedMask))
        assertEquals(0L, protectedMask and NetworkSettingsLogic.BITMASK_2G)
        // Turn protection OFF -> restores BITMASK_2G
        val restored = NetworkSettingsLogic.apply2gProtectionToggle(protectedMask, enableProtection = false)
        assertFalse(NetworkSettingsLogic.is2gProtectionEnabled(restored))
        assertEquals(NetworkSettingsLogic.BITMASK_2G, restored and NetworkSettingsLogic.BITMASK_2G)

        assertEquals(
            NetworkSettingsLogic.PreferredNetworkOption.MODE_5G,
            NetworkSettingsLogic.preferredNetworkOptionFromBitmask(fullMask),
        )
        assertEquals(
            NetworkSettingsLogic.PreferredNetworkOption.MODE_4G,
            NetworkSettingsLogic.preferredNetworkOptionFromBitmask(NetworkSettingsLogic.RAF_4G or NetworkSettingsLogic.RAF_3G),
        )
        assertEquals("Cyan", NetworkSettingsLogic.simColorName(0xFF006D74.toInt()))
        assertEquals("Orange", NetworkSettingsLogic.simColorName(0xFF995400.toInt()))

        assertNotNull(NetworkSettingsLogic.validateApnDraft("", "internet"))
        assertNotNull(NetworkSettingsLogic.validateApnDraft("Carrier", ""))
        assertNull(NetworkSettingsLogic.validateApnDraft("Carrier", "internet"))
    }

    @Test
    fun printingDataSaverAndNfcHelpers_matchAospRules() {
        val disabled1 = NetworkSettingsLogic.updateDisabledPrintServices(
            currentRaw = null,
            componentFlattened = "com.android.bips/.BuiltInPrintService",
            enableService = false,
        )
        assertEquals("com.android.bips/.BuiltInPrintService", disabled1)
        val enabledAgain = NetworkSettingsLogic.updateDisabledPrintServices(
            currentRaw = disabled1,
            componentFlattened = "com.android.bips/.BuiltInPrintService",
            enableService = true,
        )
        assertEquals("", enabledAgain)

        assertEquals(
            "1 app allowed to use unrestricted data when Data Saver is on",
            NetworkSettingsLogic.formatUnrestrictedDataSummary(1),
        )
        assertEquals(
            "4 apps allowed to use unrestricted data when Data Saver is on",
            NetworkSettingsLogic.formatUnrestrictedDataSummary(4),
        )

        assertEquals(
            "Unavailable because NFC is off",
            NetworkSettingsLogic.formatContactlessPaymentSummary(false, true, "Wallet"),
        )
        assertEquals(
            "To use, first install a payment app",
            NetworkSettingsLogic.formatContactlessPaymentSummary(true, false, null),
        )
        assertEquals(
            "Not set",
            NetworkSettingsLogic.formatContactlessPaymentSummary(true, true, null),
        )
        assertEquals(
            "Wallet",
            NetworkSettingsLogic.formatContactlessPaymentSummary(true, true, "Wallet"),
        )
    }
}
