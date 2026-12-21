/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.graphics.Color
import android.net.TetheringManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Robolectric behavior, failure-handling, intent-resolution, and RNG screenshot tests for
 * all native VibeOS v5 Network pages (`v36-native-network`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class NativeNetworkSettingsRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private class FakeNetworkBridge : NetworkPlatformBridge {
        var throwOnWifiOp: Throwable? = null
        var throwOnHotspotOp: Throwable? = null
        var throwOnVpnOp: Throwable? = null
        var throwOnDnsOp: Throwable? = null
        var throwOnDataSaverOp: Throwable? = null
        var throwOnMobileOp: Throwable? = null
        var throwOnCastOp: Throwable? = null
        var throwOnPrintOp: Throwable? = null
        var throwOnNfcOp: Throwable? = null

        var certInstallerLaunched = false
        var walletRolePickerLaunched = false

        val savedWifi = mutableListOf(
            WifiSavedNetworkUi(
                networkId = 1,
                ssid = "Studio 5G",
                securityLabel = "WPA3-Personal",
                securityType = WifiSecuritySupport.TYPE_SAE,
                connected = true,
                autoJoinEnabled = true,
                isEnterprise = false,
            ),
            WifiSavedNetworkUi(
                networkId = 2,
                ssid = "Home Fiber",
                securityLabel = "WPA/WPA2-Personal",
                securityType = WifiSecuritySupport.TYPE_PSK,
                connected = false,
                autoJoinEnabled = false,
                isEnterprise = false,
            ),
        )
        var wifiDetail = WifiNetworkDetailUi(
            ssid = "Studio 5G",
            networkId = 1,
            connected = true,
            saved = true,
            isEnterprise = false,
            signalLevel = 4,
            signalLabel = "Excellent",
            frequencyMhz = 5180,
            frequencyLabel = "5 GHz",
            securityLabel = "WPA3-Personal",
            securityType = WifiSecuritySupport.TYPE_SAE,
            wifiStandardLabel = "Wi-Fi 6",
            autoJoinEnabled = true,
            meteredOverride = NetworkSettingsLogic.METERED_AUTO,
            macRandomizationSetting = NetworkSettingsLogic.RANDOMIZATION_AUTO,
            macRandomizationSupported = true,
            sendDhcpHostname = true,
            macAddress = "4a:9c:12:34:56:78",
            ipAddress = "192.168.1.42",
            subnetMask = "255.255.255.0",
            gateway = "192.168.1.1",
            dnsServers = listOf("1.1.1.1", "9.9.9.9"),
            ipv6Addresses = listOf("fe80::1"),
            txLinkSpeedMbps = 1200,
            rxLinkSpeedMbps = 1200,
            canShareQr = true,
            qrPayload = NetworkSettingsLogic.formatWifiQrCode("Studio 5G", "SAE", "studio-pass-2026"),
            qrPassphrase = "studio-pass-2026",
        )
        var wifiPrefs = WifiPreferencesUi(
            autoWakeupEnabled = true,
            autoWakeupAvailable = true,
            notifyOpenNetworks = false,
            wepSupported = true,
            wepAllowed = false,
            cellularFallbackAvailable = true,
            cellularFallbackEnabled = true,
            canInstallCertificates = true,
        )

        var hotspotTethering = HotspotTetheringUi(
            dataSaverOn = false,
            disallowedByAdmin = false,
            wifiHotspotAvailable = true,
            wifiHotspotEnabled = true,
            wifiHotspotSsid = "VibeOS 15R",
            wifiHotspotClientsCount = 1,
            usbAvailable = true,
            usbConnected = true,
            usbTethered = false,
            bluetoothAvailable = true,
            bluetoothTethered = false,
            ethernetAvailable = true,
            ethernetLinkUp = false,
            ethernetTethered = false,
        )
        var hotspotConfig = WifiHotspotConfigUi(
            enabled = true,
            ssid = "VibeOS 15R",
            securityType = NetworkSettingsLogic.HOTSPOT_SECURITY_WPA2_WPA3,
            passphrase = "vibeos-hotspot-key",
            bandOption = NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ_5GHZ,
            supportedBands = listOf(
                NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ,
                NetworkSettingsLogic.HotspotBandOption.BAND_5GHZ,
                NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ_5GHZ,
                NetworkSettingsLogic.HotspotBandOption.BAND_6GHZ,
            ),
            wpa3SaeSupported = true,
            autoShutdownEnabled = true,
            qrPayload = NetworkSettingsLogic.formatHotspotQrCode(
                "VibeOS 15R",
                NetworkSettingsLogic.HOTSPOT_SECURITY_WPA2_WPA3,
                "vibeos-hotspot-key",
            ),
        )

        val vpnProfiles = mutableListOf(
            VpnProfileItemUi(
                key = "p1",
                name = "Office IKEv2",
                type = NetworkSettingsLogic.VPN_TYPE_IKEV2_IPSEC_PSK,
                server = "vpn.office.example",
                ipsecIdentifier = "office-id",
                ipsecSecret = "secret-psk",
                username = "",
                password = "",
                saveLogin = false,
                ipsecUserCert = "",
                ipsecCaCert = "",
                ipsecServerCert = "",
                proxyManual = false,
                proxyHost = "",
                proxyPort = "",
                state = NetworkSettingsLogic.VPN_STATE_CONNECTED,
                isAlwaysOn = false,
                isInsecureLegacy = false,
            ),
        )
        val vpnApps = mutableListOf(
            VpnAppItemUi(
                packageName = "com.wireguard.android",
                userId = 0,
                label = "WireGuard",
                versionName = "1.0.2026",
                connected = false,
                alwaysOnSupported = true,
                isAlwaysOn = false,
                isLockdown = false,
                managedByAdmin = false,
            ),
        )

        var privateDns = PrivateDnsUi(
            mode = NetworkSettingsLogic.PrivateDnsMode.PROVIDER_HOSTNAME,
            hostname = "dns.quad9.net",
            validatedServersPresent = true,
            isAdminUser = true,
            disallowedByAdmin = false,
        )

        var isDataSaverOn = false
        val unrestrictedApps = mutableListOf(
            DataSaverAppEntryUi("org.vibeos.mail", 10101, "Mail", isSystem = false, unrestrictedAllowed = true, backgroundRestricted = false, immutable = false),
            DataSaverAppEntryUi("org.vibeos.browser", 10102, "Browser", isSystem = false, unrestrictedAllowed = false, backgroundRestricted = false, immutable = false),
            DataSaverAppEntryUi("org.vibeos.maps", 10103, "Maps", isSystem = false, unrestrictedAllowed = false, backgroundRestricted = true, immutable = false),
            DataSaverAppEntryUi("com.android.system", 1000, "System Core", isSystem = true, unrestrictedAllowed = true, backgroundRestricted = false, immutable = true),
        )

        val sims = mutableListOf(
            SimSubscriptionUi(
                subId = 1,
                slotIndex = 0,
                displayName = "Cosmote",
                carrierName = "COSMOTE GR",
                number = "+30 697 000 0000",
                isEmbedded = false,
                isActive = true,
                isEnabled = true,
                iconTint = 0xFF006D74.toInt(),
                canDisablePhysical = true,
                mobileDataEnabled = true,
                roamingEnabled = false,
                preferredNetworkOption = NetworkSettingsLogic.PreferredNetworkOption.MODE_5G,
                supportedNetworkOptions = listOf(
                    NetworkSettingsLogic.PreferredNetworkOption.MODE_5G,
                    NetworkSettingsLogic.PreferredNetworkOption.MODE_4G,
                    NetworkSettingsLogic.PreferredNetworkOption.MODE_3G,
                ),
                supports2gProtection = true,
                protect2gEnabled = true,
                supportsVolte = true,
                volteEnabled = true,
                supportsWifiCalling = true,
                wifiCallingEnabled = true,
                wifiCallingMode = NetworkSettingsLogic.WFC_MODE_WIFI_PREFERRED,
            ),
            SimSubscriptionUi(
                subId = 2,
                slotIndex = 1,
                displayName = "Travel eSIM",
                carrierName = "EuroNet",
                number = "",
                isEmbedded = true,
                isActive = true,
                isEnabled = true,
                iconTint = 0xFF995400.toInt(),
                canDisablePhysical = false,
                mobileDataEnabled = false,
                roamingEnabled = true,
                preferredNetworkOption = NetworkSettingsLogic.PreferredNetworkOption.MODE_4G,
                supports2gProtection = true,
                protect2gEnabled = false,
                supportsVolte = true,
                volteEnabled = true,
                supportsWifiCalling = false,
            ),
        )
        var dataSubId = 1
        var voiceSubId = 1
        var smsSubId = 1

        val apns = mutableListOf(
            ApnEntryUi(10L, "Cosmote Internet", "internet", "default,supl", selected = true),
            ApnEntryUi(11L, "Cosmote MMS", "mms", "mms", selected = false),
        )

        var castState = CastUi(
            supported = true,
            wirelessDisplayEnabled = true,
            scanning = false,
            devices = listOf(
                CastDeviceUi("aa:bb:cc:dd:ee:01", "Living Room TV", "Connected", connected = true, connecting = false, remembered = true, available = true),
                CastDeviceUi("aa:bb:cc:dd:ee:02", "Studio Monitor", "Available", connected = false, connecting = false, remembered = false, available = true),
            ),
        )

        var printingState = PrintingUi(
            supported = true,
            disallowedByAdmin = false,
            jobs = listOf(
                PrintJobItemUi("job-1", "BoardingPass.pdf", NetworkSettingsLogic.PRINT_STATE_QUEUED, "Queued", "Brother HL-L2350DW", canCancel = true, canRestart = false),
            ),
            services = listOf(
                PrintServiceItemUi("com.android.bips/.BuiltInPrintService", "Default Print Service", enabled = true, settingsActivityName = "com.android.bips.SettingsActivity"),
            ),
        )
        val discoveredPrinters = listOf(
            DiscoveredPrinterUi("p1", "Brother HL-L2350DW", "192.168.1.90", 1),
        )

        var nfcState = NfcUi(
            supported = true,
            enabled = true,
            disallowedByAdmin = false,
            satelliteDisabled = false,
            secureNfcSupported = true,
            secureNfcEnabled = true,
            usesWalletRole = true,
            defaultPaymentLabel = "Wallet",
            hasPaymentApps = true,
        )

        override fun myUserId(): Int = 0
        override fun getWifiCapabilities() = WifiCapabilitiesUi(wepSupported = true)
        override fun loadSavedWifiNetworks() = savedWifi.toList()
        override fun loadWifiNetworkDetail(ssid: String, networkId: Int?) = wifiDetail
        override fun saveOrConnectWifi(draft: WifiAddEditDraft, connectNow: Boolean) {
            throwOnWifiOp?.let { throw it }
            savedWifi.add(
                WifiSavedNetworkUi(
                    networkId = 99,
                    ssid = draft.ssid,
                    securityLabel = draft.security.label,
                    securityType = draft.security.wifiConfigType,
                    connected = connectNow,
                    autoJoinEnabled = true,
                    isEnterprise = false,
                ),
            )
        }
        override fun forgetWifiNetwork(networkId: Int?, ssid: String) {
            throwOnWifiOp?.let { throw it }
            savedWifi.removeAll { it.ssid == ssid }
            wifiDetail = wifiDetail.copy(saved = false, connected = false)
        }
        override fun disconnectWifi() {
            throwOnWifiOp?.let { throw it }
            wifiDetail = wifiDetail.copy(connected = false)
        }
        override fun connectSavedWifi(networkId: Int) {
            throwOnWifiOp?.let { throw it }
            wifiDetail = wifiDetail.copy(connected = true)
        }
        override fun setWifiAutoJoin(networkId: Int, enabled: Boolean) {
            throwOnWifiOp?.let { throw it }
            wifiDetail = wifiDetail.copy(autoJoinEnabled = enabled)
        }
        override fun setWifiMetered(networkId: Int, meteredOverride: Int) {
            throwOnWifiOp?.let { throw it }
            wifiDetail = wifiDetail.copy(meteredOverride = meteredOverride)
        }
        override fun setWifiPrivacy(networkId: Int, macRandomizationSetting: Int) {
            throwOnWifiOp?.let { throw it }
            wifiDetail = wifiDetail.copy(macRandomizationSetting = macRandomizationSetting)
        }
        override fun setWifiSendDhcpHostname(networkId: Int, enabled: Boolean) {
            throwOnWifiOp?.let { throw it }
            wifiDetail = wifiDetail.copy(sendDhcpHostname = enabled)
        }
        override fun loadWifiPreferences() = wifiPrefs
        override fun setWifiAutoWakeup(enabled: Boolean) {
            throwOnWifiOp?.let { throw it }
            wifiPrefs = wifiPrefs.copy(autoWakeupEnabled = enabled)
        }
        override fun setNotifyOpenNetworks(enabled: Boolean) {
            throwOnWifiOp?.let { throw it }
            wifiPrefs = wifiPrefs.copy(notifyOpenNetworks = enabled)
        }
        override fun setWepAllowed(enabled: Boolean) {
            throwOnWifiOp?.let { throw it }
            wifiPrefs = wifiPrefs.copy(wepAllowed = enabled)
        }
        override fun setCellularFallback(enabled: Boolean) {
            throwOnWifiOp?.let { throw it }
            wifiPrefs = wifiPrefs.copy(cellularFallbackEnabled = enabled)
        }
        override fun launchWifiInstallCertificates() { certInstallerLaunched = true }

        override fun loadHotspotTethering() = hotspotTethering
        override fun setTetheringEnabled(type: Int, enabled: Boolean) {
            throwOnHotspotOp?.let { throw it }
            when (type) {
                TetheringManager.TETHERING_WIFI -> {
                    hotspotTethering = hotspotTethering.copy(wifiHotspotEnabled = enabled)
                    hotspotConfig = hotspotConfig.copy(enabled = enabled)
                }
                TetheringManager.TETHERING_USB ->
                    hotspotTethering = hotspotTethering.copy(usbTethered = enabled)
                TetheringManager.TETHERING_BLUETOOTH ->
                    hotspotTethering = hotspotTethering.copy(bluetoothTethered = enabled)
            }
        }
        override fun loadWifiHotspotConfig() = hotspotConfig
        override fun saveWifiHotspotConfig(
            ssid: String,
            securityType: Int,
            passphrase: String,
            bandOption: NetworkSettingsLogic.HotspotBandOption,
            autoShutdown: Boolean,
        ) {
            throwOnHotspotOp?.let { throw it }
            hotspotConfig = hotspotConfig.copy(
                ssid = ssid,
                securityType = securityType,
                passphrase = passphrase,
                bandOption = bandOption,
                autoShutdownEnabled = autoShutdown,
            )
            hotspotTethering = hotspotTethering.copy(wifiHotspotSsid = ssid)
        }

        override fun loadVpnList() = VpnListUi(
            canManageProfileLockdown = true,
            profiles = vpnProfiles.toList(),
            apps = vpnApps.toList(),
            userCertAliases = listOf("ClientVPNKey"),
            caCertAliases = listOf("CorpRootCA"),
        )
        override fun saveVpnProfile(profile: VpnProfileItemUi, connectNow: Boolean) {
            throwOnVpnOp?.let { throw it }
            val key = profile.key.ifBlank { "p${vpnProfiles.size + 1}" }
            vpnProfiles.removeAll { it.key == key }
            vpnProfiles.add(
                profile.copy(
                    key = key,
                    state = if (connectNow) NetworkSettingsLogic.VPN_STATE_CONNECTED else NetworkSettingsLogic.VPN_STATE_DISCONNECTED,
                ),
            )
        }
        override fun deleteVpnProfile(key: String) {
            throwOnVpnOp?.let { throw it }
            vpnProfiles.removeAll { it.key == key }
        }
        override fun connectVpnProfile(key: String) {
            throwOnVpnOp?.let { throw it }
            val idx = vpnProfiles.indexOfFirst { it.key == key }
            if (idx >= 0) vpnProfiles[idx] = vpnProfiles[idx].copy(state = NetworkSettingsLogic.VPN_STATE_CONNECTED)
        }
        override fun disconnectVpnProfile() {
            throwOnVpnOp?.let { throw it }
            for (i in vpnProfiles.indices) {
                vpnProfiles[i] = vpnProfiles[i].copy(state = NetworkSettingsLogic.VPN_STATE_DISCONNECTED)
            }
        }
        override fun launchVpnApp(packageName: String) {}
        override fun disconnectVpnApp(packageName: String, userId: Int) {
            throwOnVpnOp?.let { throw it }
            val idx = vpnApps.indexOfFirst { it.packageName == packageName }
            if (idx >= 0) vpnApps[idx] = vpnApps[idx].copy(connected = false)
        }
        override fun setVpnAppAlwaysOn(packageName: String, userId: Int, enabled: Boolean, lockdown: Boolean) {
            throwOnVpnOp?.let { throw it }
            val idx = vpnApps.indexOfFirst { it.packageName == packageName }
            if (idx >= 0) vpnApps[idx] = vpnApps[idx].copy(isAlwaysOn = enabled, isLockdown = enabled && lockdown)
        }
        override fun forgetVpnApp(packageName: String, userId: Int) {
            throwOnVpnOp?.let { throw it }
            vpnApps.removeAll { it.packageName == packageName }
        }

        override fun loadPrivateDns() = privateDns
        override fun savePrivateDns(mode: NetworkSettingsLogic.PrivateDnsMode, hostname: String) {
            throwOnDnsOp?.let { throw it }
            privateDns = privateDns.copy(mode = mode, hostname = hostname)
        }

        override fun loadDataSaver() = DataSaverUi(
            enabled = isDataSaverOn,
            hasMobileData = true,
            unrestrictedUserAppCount = unrestrictedApps.count { !it.isSystem && it.unrestrictedAllowed },
        )
        override fun setDataSaverEnabled(enabled: Boolean) {
            throwOnDataSaverOp?.let { throw it }
            isDataSaverOn = enabled
        }
        override fun loadUnrestrictedDataApps() = unrestrictedApps.toList()
        override fun setAppUnrestrictedData(uid: Int, allow: Boolean) {
            throwOnDataSaverOp?.let { throw it }
            val idx = unrestrictedApps.indexOfFirst { it.uid == uid }
            if (idx >= 0) unrestrictedApps[idx] = unrestrictedApps[idx].copy(unrestrictedAllowed = allow)
        }

        override fun loadMobileSims() = MobileSimsUi(
            subscriptions = sims.toList(),
            defaultDataSubId = dataSubId,
            defaultVoiceSubId = voiceSubId,
            defaultSmsSubId = smsSubId,
            hasEsimManager = true,
        )
        override fun setDefaultDataSubId(subId: Int) {
            throwOnMobileOp?.let { throw it }
            dataSubId = subId
        }
        override fun setDefaultVoiceSubId(subId: Int) {
            throwOnMobileOp?.let { throw it }
            voiceSubId = subId
        }
        override fun setDefaultSmsSubId(subId: Int) {
            throwOnMobileOp?.let { throw it }
            smsSubId = subId
        }
        override fun setSimEnabled(subId: Int, enabled: Boolean) {
            throwOnMobileOp?.let { throw it }
            val idx = sims.indexOfFirst { it.subId == subId }
            if (idx >= 0) sims[idx] = sims[idx].copy(isEnabled = enabled)
        }
        override fun updateSimNameAndColor(subId: Int, displayName: String, iconTint: Int) {
            throwOnMobileOp?.let { throw it }
            val idx = sims.indexOfFirst { it.subId == subId }
            if (idx >= 0) sims[idx] = sims[idx].copy(displayName = displayName, iconTint = iconTint)
        }
        override fun setSimMobileData(subId: Int, enabled: Boolean) {
            throwOnMobileOp?.let { throw it }
            val idx = sims.indexOfFirst { it.subId == subId }
            if (idx >= 0) sims[idx] = sims[idx].copy(mobileDataEnabled = enabled)
        }
        override fun setSimRoaming(subId: Int, enabled: Boolean) {
            throwOnMobileOp?.let { throw it }
            val idx = sims.indexOfFirst { it.subId == subId }
            if (idx >= 0) sims[idx] = sims[idx].copy(roamingEnabled = enabled)
        }
        override fun setSimPreferredNetwork(subId: Int, option: NetworkSettingsLogic.PreferredNetworkOption) {
            throwOnMobileOp?.let { throw it }
            val idx = sims.indexOfFirst { it.subId == subId }
            if (idx >= 0) sims[idx] = sims[idx].copy(preferredNetworkOption = option)
        }
        override fun setSim2gProtection(subId: Int, enableProtection: Boolean) {
            throwOnMobileOp?.let { throw it }
            val idx = sims.indexOfFirst { it.subId == subId }
            if (idx >= 0) sims[idx] = sims[idx].copy(protect2gEnabled = enableProtection)
        }
        override fun setSimVolte(subId: Int, enabled: Boolean) {
            throwOnMobileOp?.let { throw it }
            val idx = sims.indexOfFirst { it.subId == subId }
            if (idx >= 0) sims[idx] = sims[idx].copy(volteEnabled = enabled)
        }
        override fun setSimWifiCalling(subId: Int, enabled: Boolean, mode: Int) {
            throwOnMobileOp?.let { throw it }
            val idx = sims.indexOfFirst { it.subId == subId }
            if (idx >= 0) sims[idx] = sims[idx].copy(wifiCallingEnabled = enabled, wifiCallingMode = mode)
        }
        override fun loadApns(subId: Int) = apns.toList()
        override fun selectPreferredApn(subId: Int, apnId: Long) {
            throwOnMobileOp?.let { throw it }
            for (i in apns.indices) apns[i] = apns[i].copy(selected = apns[i].id == apnId)
        }
        override fun saveApn(subId: Int, entry: ApnEntryUi) {
            throwOnMobileOp?.let { throw it }
            if (entry.id >= 0) {
                val idx = apns.indexOfFirst { it.id == entry.id }
                if (idx >= 0) apns[idx] = entry
            } else {
                apns.add(entry.copy(id = 100L + apns.size))
            }
        }
        override fun deleteApn(subId: Int, apnId: Long) {
            throwOnMobileOp?.let { throw it }
            apns.removeAll { it.id == apnId }
        }
        override fun resetApnsToDefault(subId: Int) {
            throwOnMobileOp?.let { throw it }
            apns.clear()
            apns.add(ApnEntryUi(10L, "Cosmote Internet", "internet", "default,supl", selected = true))
        }

        override fun loadCast() = castState
        override fun setWirelessDisplayEnabled(enabled: Boolean) {
            throwOnCastOp?.let { throw it }
            castState = castState.copy(wirelessDisplayEnabled = enabled)
        }
        override fun startWifiDisplayScan() {
            throwOnCastOp?.let { throw it }
        }
        override fun connectWifiDisplay(address: String) {
            throwOnCastOp?.let { throw it }
            castState = castState.copy(
                devices = castState.devices.map { it.copy(connected = it.address == address) },
            )
        }
        override fun disconnectWifiDisplay() {
            throwOnCastOp?.let { throw it }
            castState = castState.copy(
                devices = castState.devices.map { it.copy(connected = false) },
            )
        }
        override fun renameWifiDisplay(address: String, alias: String) {
            throwOnCastOp?.let { throw it }
            castState = castState.copy(
                devices = castState.devices.map { if (it.address == address) it.copy(name = alias) else it },
            )
        }
        override fun forgetWifiDisplay(address: String) {
            throwOnCastOp?.let { throw it }
            castState = castState.copy(devices = castState.devices.filterNot { it.address == address })
        }

        override fun loadPrinting() = printingState
        override fun setPrintServiceEnabled(componentName: String, enabled: Boolean) {
            throwOnPrintOp?.let { throw it }
            printingState = printingState.copy(
                services = printingState.services.map {
                    if (it.componentName == componentName) it.copy(enabled = enabled) else it
                },
            )
        }
        override fun cancelPrintJob(jobId: String) {
            throwOnPrintOp?.let { throw it }
            printingState = printingState.copy(jobs = printingState.jobs.filterNot { it.id == jobId })
        }
        override fun restartPrintJob(jobId: String) {
            throwOnPrintOp?.let { throw it }
        }
        override fun loadDiscoveredPrinters(componentName: String) = discoveredPrinters
        override fun launchPrintServiceActivity(componentName: String, activityClassName: String) {}

        override fun loadNfc() = nfcState
        override fun setNfcEnabled(enabled: Boolean) {
            throwOnNfcOp?.let { throw it }
            nfcState = nfcState.copy(enabled = enabled)
        }
        override fun setSecureNfcEnabled(enabled: Boolean) {
            throwOnNfcOp?.let { throw it }
            nfcState = nfcState.copy(secureNfcEnabled = enabled)
        }
        override fun launchWalletRolePicker() { walletRolePickerLaunched = true }
        override fun setLegacyPaymentService(componentName: String) {
            throwOnNfcOp?.let { throw it }
        }
    }

    @Test
    fun qrCodeEncoder_generatesValidNonBlankQrBitmap() {
        val payload = NetworkSettingsLogic.formatWifiQrCode("Studio 5G", "SAE", "studio-pass-2026")
        val bmp = VibeQrCodeEncoder.encode(payload, 256)
        assertNotNull("Expected valid QR bitmap from zxing-core", bmp)
        assertEquals(256, bmp!!.width)
        assertEquals(256, bmp.height)
        var hasDark = false
        var hasLight = false
        for (y in 0 until 256 step 4) {
            for (x in 0 until 256 step 4) {
                val p = bmp.getPixel(x, y)
                if (p == 0xFF000000.toInt()) hasDark = true
                if (p == 0xFFF4ECDB.toInt()) hasLight = true
            }
        }
        assertTrue("QR bitmap must contain dark modules", hasDark)
        assertTrue("QR bitmap must contain light background", hasLight)
        bmp.recycle()
    }

    @Test
    fun wifiDetailsAndFailure_updatesStateAndShowsErrorOnBackendFailure() {
        val bridge = FakeNetworkBridge()
        val repo = NetworkBackendRepository(bridge)
        var detail by mutableStateOf(repo.loadWifiNetworkDetail("Studio 5G", 1))
        var error by mutableStateOf<String?>(null)

        screenshotRule.composeRule.setContent {
            VibeTheme {
                SettingsActionErrorHost(errorMessage = error, onDismiss = { error = null }) {
                    SetWifiDetailsScreen(
                        detail = detail,
                        onToggleAutoJoin = { on ->
                            val res = repo.setWifiAutoJoin(1, on)
                            error = (res as? SettingsActionResult.Failed)?.message
                            detail = repo.loadWifiNetworkDetail("Studio 5G", 1)
                        },
                        onSetMetered = { m ->
                            val res = repo.setWifiMetered(1, m)
                            error = (res as? SettingsActionResult.Failed)?.message
                            detail = repo.loadWifiNetworkDetail("Studio 5G", 1)
                        },
                    )
                }
            }
        }

        // Toggle Auto-connect off succeeds
        screenshotRule.composeRule.onNodeWithContentDescription("Auto-connect").assertIsOn().performClick()
        screenshotRule.composeRule.onNodeWithContentDescription("Auto-connect").assertIsOff()
        assertFalse(bridge.wifiDetail.autoJoinEnabled)

        // Inject SecurityException: UI must show error and keep real state (false)
        bridge.throwOnWifiOp = SecurityException("NETWORK_SETTINGS denied")
        screenshotRule.composeRule.onNodeWithContentDescription("Auto-connect").performClick()
        screenshotRule.composeRule.onNodeWithText("Couldn’t update auto-connect: NETWORK_SETTINGS denied").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithContentDescription("Auto-connect").assertIsOff()
    }

    @Test
    fun enterpriseWifiAndVpnLockdownRoundTrips_succeedAndPropagateErrors() {
        val bridge = FakeNetworkBridge()
        val repo = NetworkBackendRepository(bridge)

        // Enterprise EAP Wi-Fi saves natively with CA cert & domain
        val eapDraft = WifiAddEditDraft(
            ssid = "Corp-8021X",
            security = NetworkSettingsLogic.WifiSecurityOption.ENTERPRISE_EAP,
            eapMethod = NetworkSettingsLogic.EAP_METHOD_PEAP,
            eapPhase2Method = NetworkSettingsLogic.EAP_PHASE2_MSCHAPV2,
            eapCaCertMode = "CorpRootCA",
            eapDomain = "radius.corp.example",
            eapIdentity = "alex@corp.example",
            password = "secret",
        )
        assertTrue(repo.saveOrConnectWifi(eapDraft, connectNow = true).isOk)
        assertTrue(bridge.savedWifi.any { it.ssid == "Corp-8021X" })

        // Missing domain on Enterprise EAP fails validation visibly
        assertFalse(
            repo.saveOrConnectWifi(eapDraft.copy(eapDomain = ""), connectNow = false).isOk,
        )

        // Built-in IKEv2 VPN profile with Always-on / Lockdown saves cleanly under system UID
        val vpn = repo.loadVpnList()
        assertTrue(vpn.canManageProfileLockdown)
        val lockdownProfile = vpn.profiles.first().copy(isAlwaysOn = true)
        assertTrue(repo.saveVpnProfile(lockdownProfile, connectNow = false).isOk)
        assertTrue(repo.loadVpnList().profiles.first().isAlwaysOn)
    }

    @Test
    fun privateDnsValidationAndFailure_enforcesHostnameAndShowsBackendError() {
        val bridge = FakeNetworkBridge()
        bridge.privateDns = PrivateDnsUi(
            mode = NetworkSettingsLogic.PrivateDnsMode.OFF,
            hostname = "",
            validatedServersPresent = false,
            isAdminUser = true,
        )
        val repo = NetworkBackendRepository(bridge)
        var state by mutableStateOf(repo.loadPrivateDns())
        var error by mutableStateOf<String?>(null)

        screenshotRule.composeRule.setContent {
            VibeTheme {
                SettingsActionErrorHost(errorMessage = error, onDismiss = { error = null }) {
                    SetPrivateDnsScreen(
                        state = state,
                        onSave = { mode, host ->
                            val res = repo.savePrivateDns(mode, host)
                            error = (res as? SettingsActionResult.Failed)?.message
                            state = repo.loadPrivateDns()
                        },
                    )
                }
            }
        }

        screenshotRule.composeRule.onNodeWithText("Private DNS provider hostname").performClick()
        screenshotRule.composeRule.onNodeWithContentDescription("Hostname").performTextInput("1.1.1.1")
        screenshotRule.composeRule.onNodeWithText("Save").performClick()
        screenshotRule.composeRule.onNodeWithText("The hostname you typed isn’t valid").assertIsDisplayed()

        // Backend throw on valid mode switch preserves real state (OFF) and shows error
        bridge.throwOnDnsOp = SecurityException("WRITE_SECURE_SETTINGS denied")
        screenshotRule.composeRule.onNodeWithText("Automatic").performClick()
        screenshotRule.composeRule.onNodeWithText("Save").performClick()
        screenshotRule.composeRule.onNodeWithText("Couldn’t save Private DNS: WRITE_SECURE_SETTINGS denied").assertIsDisplayed()
        assertEquals(NetworkSettingsLogic.PrivateDnsMode.OFF, bridge.privateDns.mode)
    }

    @Test
    fun backendFailuresAcrossAllNetworkDomains_reportVisibleErrorsAndPreserveRealState() {
        val bridge = FakeNetworkBridge()
        val repo = NetworkBackendRepository(bridge)

        // Hotspot failure
        bridge.throwOnHotspotOp = SecurityException("TETHER_PRIVILEGED denied")
        val hotspotFail = repo.setTetheringEnabled(TetheringManager.TETHERING_WIFI, false)
        assertFalse(hotspotFail.isOk)
        assertTrue((hotspotFail as SettingsActionResult.Failed).message.contains("TETHER_PRIVILEGED denied"))
        assertTrue(bridge.hotspotTethering.wifiHotspotEnabled)

        // VPN failure
        bridge.throwOnVpnOp = SecurityException("CONTROL_ALWAYS_ON_VPN denied")
        val vpnFail = repo.setVpnAppAlwaysOn("com.wireguard.android", 0, enabled = true, lockdown = true)
        assertFalse(vpnFail.isOk)
        assertTrue((vpnFail as SettingsActionResult.Failed).message.contains("CONTROL_ALWAYS_ON_VPN denied"))
        assertFalse(bridge.vpnApps.first().isAlwaysOn)

        // Data Saver failure
        bridge.throwOnDataSaverOp = SecurityException("MANAGE_NETWORK_POLICY denied")
        val dsFail = repo.setDataSaverEnabled(true)
        assertFalse(dsFail.isOk)
        assertFalse(bridge.isDataSaverOn)

        // Mobile / 2G protection / APN failure
        bridge.throwOnMobileOp = SecurityException("MODIFY_PHONE_STATE denied")
        val mobileFail = repo.setSim2gProtection(1, false)
        assertFalse(mobileFail.isOk)
        assertTrue(bridge.sims.first().protect2gEnabled)

        // Cast failure
        bridge.throwOnCastOp = SecurityException("CONFIGURE_WIFI_DISPLAY denied")
        val castFail = repo.connectWifiDisplay("aa:bb:cc:dd:ee:02")
        assertFalse(castFail.isOk)

        // Printing failure
        bridge.throwOnPrintOp = SecurityException("WRITE_SECURE_SETTINGS denied")
        val printFail = repo.setPrintServiceEnabled("com.android.bips/.BuiltInPrintService", false)
        assertFalse(printFail.isOk)
        assertTrue(bridge.printingState.services.first().enabled)

        // NFC failure
        bridge.throwOnNfcOp = SecurityException("NFC admin denied")
        val nfcFail = repo.setNfcEnabled(false)
        assertFalse(nfcFail.isOk)
        assertTrue(bridge.nfcState.enabled)
    }

    @Test
    fun migratedPublicNetworkIntents_declaredAtPriority10OnSingleTaskAliases() {
        val candidates = listOf(
            File("vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("../../../../vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("../../../../../vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("AndroidManifest.xml"),
        )
        val manifestFile = candidates.firstOrNull { it.isFile }
        assertNotNull("Cannot locate Settings AndroidManifest.xml from ${File(".").absolutePath}", manifestFile)

        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(manifestFile!!)
        val androidNs = "http://schemas.android.com/apk/res/android"

        // .SettingsActivity itself must remain single-task without android.settings.* filters
        val activities = doc.getElementsByTagName("activity")
        for (i in 0 until activities.length) {
            val act = activities.item(i) as org.w3c.dom.Element
            if (act.getAttributeNS(androidNs, "name") == ".SettingsActivity") {
                assertEquals("", act.getAttributeNS(androidNs, "taskAffinity"))
                assertEquals("", act.getAttributeNS(androidNs, "documentLaunchMode"))
            }
        }

        val declared = LinkedHashMap<String, Int>()
        val aliases = doc.getElementsByTagName("activity-alias")
        for (i in 0 until aliases.length) {
            val alias = aliases.item(i) as org.w3c.dom.Element
            assertEquals(".SettingsActivity", alias.getAttributeNS(androidNs, "targetActivity"))
            assertEquals("true", alias.getAttributeNS(androidNs, "exported"))
            assertEquals("", alias.getAttributeNS(androidNs, "taskAffinity"))
            assertEquals("", alias.getAttributeNS(androidNs, "documentLaunchMode"))
            val filters = alias.getElementsByTagName("intent-filter")
            for (j in 0 until filters.length) {
                val filter = filters.item(j) as org.w3c.dom.Element
                val prio = filter.getAttributeNS(androidNs, "priority").toIntOrNull() ?: 0
                val actions = filter.getElementsByTagName("action")
                for (k in 0 until actions.length) {
                    val action = (actions.item(k) as org.w3c.dom.Element).getAttributeNS(androidNs, "name")
                    declared[action] = maxOf(declared[action] ?: 0, prio)
                }
            }
        }

        val expectedActions = listOf(
            "android.settings.WIRELESS_SETTINGS",
            "android.settings.AIRPLANE_MODE_SETTINGS",
            "com.android.settings.sim.SIM_SUB_INFO_SETTINGS",
            "android.settings.WIFI_SETTINGS",
            "android.settings.NETWORK_PROVIDER_SETTINGS",
            "android.net.wifi.PICK_WIFI_NETWORK",
            "android.settings.WIFI_SAVED_NETWORK_SETTINGS",
            "android.settings.WIFI_IP_SETTINGS",
            "android.settings.WIFI_DETAILS_SETTINGS",
            "android.settings.TETHER_SETTINGS",
            "com.android.settings.WIFI_TETHER_SETTINGS",
            "android.settings.VPN_SETTINGS",
            "android.net.vpn.SETTINGS",
            "android.settings.DATA_SAVER_SETTINGS",
            "android.settings.MOBILE_NETWORK_LIST",
            "android.settings.MANAGE_ALL_SIM_PROFILES_SETTINGS",
            "android.settings.NETWORK_OPERATOR_SETTINGS",
            "android.settings.DATA_ROAMING_SETTINGS",
            "android.settings.APN_SETTINGS",
            "android.settings.BLUETOOTH_SETTINGS",
            "android.settings.CONNECTED_DEVICES",
            "android.settings.CAST_SETTINGS",
            "android.settings.ACTION_PRINT_SETTINGS",
            "android.settings.NFC_SETTINGS",
            "android.settings.NFC_PAYMENT_SETTINGS",
        )
        for (action in expectedActions) {
            val priority = declared[action]
            assertNotNull("Missing migrated network intent alias for $action", priority)
            assertTrue("Priority for $action ($priority) must beat AOSP Settings priority 1", priority!! > 1)
        }
    }

    @Test
    fun captureAllNativeV5NetworkPages() {
        val bridge = FakeNetworkBridge()
        val repo = NetworkBackendRepository(bridge)

        val pages: List<Pair<String, @Composable () -> Unit>> = listOf(
            "NativeNetworkWifiAdd" to {
                SetWifiAddEditScreen(
                    initialDraft = WifiAddEditDraft(
                        ssid = "Studio 5G",
                        security = NetworkSettingsLogic.WifiSecurityOption.WPA3_PERSONAL,
                        staticIp = true,
                        ipAddress = "192.168.1.42",
                        gateway = "192.168.1.1",
                        prefixLength = "24",
                        dns1 = "1.1.1.1",
                    ),
                    capabilities = repo.getWifiCapabilities(),
                )
            },
            "NativeNetworkWifiEnterprise" to {
                SetWifiAddEditScreen(
                    initialDraft = WifiAddEditDraft(
                        ssid = "Corp-8021X",
                        security = NetworkSettingsLogic.WifiSecurityOption.ENTERPRISE_EAP,
                        eapMethod = NetworkSettingsLogic.EAP_METHOD_PEAP,
                        eapPhase2Method = NetworkSettingsLogic.EAP_PHASE2_MSCHAPV2,
                        eapCaCertMode = "CorpRootCA",
                        eapDomain = "radius.corp.example",
                        eapIdentity = "alex@corp.example",
                    ),
                    capabilities = repo.getWifiCapabilities().copy(
                        trustOnFirstUseSupported = true,
                        wifiCaCertAliases = listOf("CorpRootCA"),
                        wifiUserCertAliases = listOf("ClientKey1"),
                    ),
                )
            },
            "NativeNetworkWifiSaved" to {
                SetWifiSavedNetworksScreen(networks = repo.loadSavedWifiNetworks())
            },
            "NativeNetworkWifiDetails" to {
                SetWifiDetailsScreen(detail = repo.loadWifiNetworkDetail("Studio 5G", 1))
            },
            "NativeNetworkWifiPrefs" to {
                SetWifiPreferencesScreen(state = repo.loadWifiPreferences())
            },
            "NativeNetworkHotspotTethering" to {
                SetHotspotTetheringScreen(state = repo.loadHotspotTethering())
            },
            "NativeNetworkWifiHotspot" to {
                SetWifiHotspotScreen(state = repo.loadWifiHotspotConfig())
            },
            "NativeNetworkVpnList" to {
                SetVpnListScreen(state = repo.loadVpnList())
            },
            "NativeNetworkVpnEdit" to {
                val vpn = repo.loadVpnList()
                SetVpnProfileEditScreen(
                    existing = vpn.profiles.first().copy(isAlwaysOn = true),
                    canManageProfileLockdown = vpn.canManageProfileLockdown,
                    userCertAliases = vpn.userCertAliases,
                    caCertAliases = vpn.caCertAliases,
                )
            },
            "NativeNetworkVpnAppDetail" to {
                SetVpnAppDetailScreen(app = repo.loadVpnList().apps.first())
            },
            "NativeNetworkPrivateDns" to {
                SetPrivateDnsScreen(state = repo.loadPrivateDns())
            },
            "NativeNetworkDataSaver" to {
                SetDataSaverScreen(state = repo.loadDataSaver())
            },
            "NativeNetworkUnrestrictedData" to {
                SetUnrestrictedDataScreen(
                    apps = repo.loadUnrestrictedDataApps(),
                    hasMobileData = true,
                )
            },
            "NativeNetworkMobileSims" to {
                SetMobileSimsScreen(state = repo.loadMobileSims())
            },
            "NativeNetworkMobileDetail" to {
                SetMobileNetworkDetailScreen(sim = repo.loadMobileSims().subscriptions.first())
            },
            "NativeNetworkApnList" to {
                SetApnListScreen(apns = repo.loadApns(1))
            },
            "NativeNetworkApnEdit" to {
                SetApnEditScreen(existing = repo.loadApns(1).first())
            },
            "NativeNetworkCast" to {
                SetCastScreen(state = repo.loadCast())
            },
            "NativeNetworkPrinting" to {
                SetPrintingScreen(state = repo.loadPrinting())
            },
            "NativeNetworkPrintService" to {
                val p = repo.loadPrinting()
                SetPrintServiceScreen(
                    service = p.services.first(),
                    printers = repo.loadDiscoveredPrinters(p.services.first().componentName),
                )
            },
            "NativeNetworkNfc" to {
                SetNfcScreen(state = repo.loadNfc())
            },
        )

        for ((name, content) in pages) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureScreen(name = name) {
                VibeTheme {
                    content()
                }
            }
            assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            assertEquals(Color.BLACK, bmp.getPixel(12, 1400))
            bmp.recycle()
        }
    }
}
