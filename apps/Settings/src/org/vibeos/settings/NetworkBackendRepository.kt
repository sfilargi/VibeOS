/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.role.RoleManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothPan
import android.bluetooth.BluetoothProfile
import android.content.ComponentName
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.hardware.display.WifiDisplay
import android.hardware.usb.UsbManager
import android.location.LocationManager
import android.media.MediaRouter
import android.net.ConnectivityManager
import android.net.EthernetManager
import android.net.IpConfiguration
import android.net.LinkAddress
import android.net.NetworkPolicyManager
import android.net.ProxyInfo
import android.net.StaticIpConfiguration
import android.net.TetheringManager
import android.net.Uri
import android.net.VpnManager
import android.net.wifi.SoftApConfiguration
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiEnterpriseConfig
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.os.Process
import android.os.SystemConfigManager
import android.os.UserHandle
import android.os.UserManager
import android.print.PrintJobId
import android.print.PrintJobInfo
import android.print.PrintManager
import android.print.PrinterDiscoverySession
import android.provider.Settings
import android.provider.Telephony
import android.security.Credentials
import android.security.LegacyVpnProfileStore
import android.security.keystore.KeyProperties
import android.security.keystore2.AndroidKeyStoreLoadStoreParameter
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.telephony.euicc.EuiccManager
import android.telephony.ims.ImsMmTelManager
import android.util.Log
import com.android.internal.net.LegacyVpnInfo
import com.android.internal.net.VpnConfig
import com.android.internal.net.VpnProfile
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.PrivateKey
import java.util.EnumMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Encodes a Wi-Fi / Hotspot QR payload using AOSP `zxing-core` (`MultiFormatWriter`),
 * matching `frameworks/base/packages/SettingsLib/src/com/android/settingslib/qrcode/QrCodeGenerator.kt:55-82`.
 */
object VibeQrCodeEncoder {
    fun encode(contents: String, sizePx: Int = 512): Bitmap? {
        if (contents.isEmpty() || sizePx <= 0) return null
        return try {
            val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java)
            hints[EncodeHintType.CHARACTER_SET] = StandardCharsets.UTF_8.name()
            hints[EncodeHintType.MARGIN] = 2
            val matrix = MultiFormatWriter().encode(contents, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            // High-contrast dark modules on cream (#F4ECDB) quiet-zone background for reliable camera scanning.
            val dark = 0xFF000000.toInt()
            val light = 0xFFF4ECDB.toInt()
            for (y in 0 until sizePx) {
                val rowOffset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[rowOffset + x] = if (matrix[x, y]) dark else light
                }
            }
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            }
        } catch (e: Throwable) {
            Log.e(TAG, "QR encode failed", e)
            null
        }
    }

    private const val TAG = "VibeQrCodeEncoder"
}

/**
 * Platform abstraction for all native v5 Network pages so unit & Robolectric behavior tests
 * can inject fake backends and verify real-state preservation and visible error reporting on failure.
 */
interface NetworkPlatformBridge {
    fun myUserId(): Int

    // --- Wi-Fi ---
    fun getWifiCapabilities(): WifiCapabilitiesUi
    fun loadSavedWifiNetworks(): List<WifiSavedNetworkUi>
    fun loadWifiNetworkDetail(ssid: String, networkId: Int?): WifiNetworkDetailUi
    fun saveOrConnectWifi(draft: WifiAddEditDraft, connectNow: Boolean)
    fun forgetWifiNetwork(networkId: Int?, ssid: String)
    fun disconnectWifi()
    fun connectSavedWifi(networkId: Int)
    fun setWifiAutoJoin(networkId: Int, enabled: Boolean)
    fun setWifiMetered(networkId: Int, meteredOverride: Int)
    fun setWifiPrivacy(networkId: Int, macRandomizationSetting: Int)
    fun setWifiSendDhcpHostname(networkId: Int, enabled: Boolean)
    fun loadWifiPreferences(): WifiPreferencesUi
    fun setWifiAutoWakeup(enabled: Boolean)
    fun setNotifyOpenNetworks(enabled: Boolean)
    fun setWepAllowed(enabled: Boolean)
    fun setCellularFallback(enabled: Boolean)
    fun launchWifiInstallCertificates()

    // --- Hotspot & Tethering ---
    fun loadHotspotTethering(): HotspotTetheringUi
    fun setTetheringEnabled(type: Int, enabled: Boolean)
    fun loadWifiHotspotConfig(): WifiHotspotConfigUi
    fun saveWifiHotspotConfig(
        ssid: String,
        securityType: Int,
        passphrase: String,
        bandOption: NetworkSettingsLogic.HotspotBandOption,
        autoShutdown: Boolean,
    )

    // --- VPN ---
    fun loadVpnList(): VpnListUi
    fun saveVpnProfile(profile: VpnProfileItemUi, connectNow: Boolean)
    fun deleteVpnProfile(key: String)
    fun connectVpnProfile(key: String)
    fun disconnectVpnProfile()
    fun launchVpnApp(packageName: String)
    fun disconnectVpnApp(packageName: String, userId: Int)
    fun setVpnAppAlwaysOn(packageName: String, userId: Int, enabled: Boolean, lockdown: Boolean)
    fun forgetVpnApp(packageName: String, userId: Int)

    // --- Private DNS ---
    fun loadPrivateDns(): PrivateDnsUi
    fun savePrivateDns(mode: NetworkSettingsLogic.PrivateDnsMode, hostname: String)

    // --- Data Saver ---
    fun loadDataSaver(): DataSaverUi
    fun setDataSaverEnabled(enabled: Boolean)
    fun loadUnrestrictedDataApps(): List<DataSaverAppEntryUi>
    fun setAppUnrestrictedData(uid: Int, allow: Boolean)

    // --- Mobile Network, SIMs & APNs ---
    fun loadMobileSims(): MobileSimsUi
    fun setDefaultDataSubId(subId: Int)
    fun setDefaultVoiceSubId(subId: Int)
    fun setDefaultSmsSubId(subId: Int)
    fun setSimEnabled(subId: Int, enabled: Boolean)
    fun updateSimNameAndColor(subId: Int, displayName: String, iconTint: Int)
    fun setSimMobileData(subId: Int, enabled: Boolean)
    fun setSimRoaming(subId: Int, enabled: Boolean)
    fun setSimPreferredNetwork(subId: Int, option: NetworkSettingsLogic.PreferredNetworkOption)
    fun setSim2gProtection(subId: Int, enableProtection: Boolean)
    fun setSimVolte(subId: Int, enabled: Boolean)
    fun setSimWifiCalling(subId: Int, enabled: Boolean, mode: Int)
    fun loadApns(subId: Int): List<ApnEntryUi>
    fun selectPreferredApn(subId: Int, apnId: Long)
    fun saveApn(subId: Int, entry: ApnEntryUi)
    fun deleteApn(subId: Int, apnId: Long)
    fun resetApnsToDefault(subId: Int)

    // --- Cast ---
    fun loadCast(): CastUi
    fun setWirelessDisplayEnabled(enabled: Boolean)
    fun startWifiDisplayScan()
    fun connectWifiDisplay(address: String)
    fun disconnectWifiDisplay()
    fun renameWifiDisplay(address: String, alias: String)
    fun forgetWifiDisplay(address: String)

    // --- Printing ---
    fun loadPrinting(): PrintingUi
    fun setPrintServiceEnabled(componentName: String, enabled: Boolean)
    fun cancelPrintJob(jobId: String)
    fun restartPrintJob(jobId: String)
    fun loadDiscoveredPrinters(componentName: String): List<DiscoveredPrinterUi>
    fun launchPrintServiceActivity(componentName: String, activityClassName: String)

    // --- NFC ---
    fun loadNfc(): NfcUi
    fun setNfcEnabled(enabled: Boolean)
    fun setSecureNfcEnabled(enabled: Boolean)
    fun launchWalletRolePicker()
    fun setLegacyPaymentService(componentName: String)
}

/**
 * Live AOSP 17 platform implementation of [NetworkPlatformBridge].
 * Every call matches the exact AOSP `packages/apps/Settings` controller APIs cited in comments.
 */
@Suppress("DEPRECATION")
@SuppressLint("MissingPermission")
class AndroidNetworkPlatformBridge(
    private val context: Context,
) : NetworkPlatformBridge {

    private val cr = context.contentResolver
    private val pm = context.packageManager
    private val wifiManager: WifiManager? = context.getSystemService(WifiManager::class.java)
    private val connectivityManager: ConnectivityManager? =
        context.getSystemService(ConnectivityManager::class.java)
    private val tetheringManager: TetheringManager? =
        context.getSystemService(TetheringManager::class.java)
    private val vpnManager: VpnManager? = context.getSystemService(VpnManager::class.java)
    private val appOpsManager: AppOpsManager? = context.getSystemService(AppOpsManager::class.java)
    private val userManager: UserManager? = context.getSystemService(UserManager::class.java)
    private val locationManager: LocationManager? = context.getSystemService(LocationManager::class.java)
    private val subscriptionManager: SubscriptionManager? =
        context.getSystemService(SubscriptionManager::class.java)
    private val telephonyManager: TelephonyManager? =
        context.getSystemService(TelephonyManager::class.java)
    private val displayManager: DisplayManager? = context.getSystemService(DisplayManager::class.java)
    private val mediaRouter: MediaRouter? = context.getSystemService(MediaRouter::class.java)
    private val printManager: PrintManager? = context.getSystemService(PrintManager::class.java)
    private val bluetoothAdapter: BluetoothAdapter? =
        context.getSystemService(BluetoothManager::class.java)?.adapter
    private val ethernetManager: EthernetManager? = context.getSystemService(EthernetManager::class.java)
    private val roleManager: RoleManager? = context.getSystemService(RoleManager::class.java)

    override fun myUserId(): Int = try {
        ActivityManager.getCurrentUser()
    } catch (_: Throwable) {
        UserHandle.myUserId()
    }

    // ==================== Wi-Fi ====================

    override fun getWifiCapabilities(): WifiCapabilitiesUi {
        val wm = wifiManager
        val disallowed = runCatching {
            userManager?.hasUserRestriction(UserManager.DISALLOW_ADD_WIFI_CONFIG) == true
        }.getOrDefault(false)
        val (userCerts, caCerts) = loadKeystoreAliases(KeyProperties.NAMESPACE_WIFI)
        val activeSims = runCatching {
            subscriptionManager?.activeSubscriptionInfoList.orEmpty().map { sub ->
                val label = sub.displayName?.toString()?.takeIf { it.isNotBlank() }
                    ?: sub.carrierName?.toString()?.takeIf { it.isNotBlank() }
                    ?: "SIM ${sub.simSlotIndex + 1}"
                sub.carrierId to label
            }
        }.getOrDefault(emptyList())
        return WifiCapabilitiesUi(
            wpa3SaeSupported = runCatching { wm?.isWpa3SaeSupported == true }.getOrDefault(true),
            enhancedOpenSupported = runCatching { wm?.isEnhancedOpenSupported == true }.getOrDefault(true),
            macRandomizationSupported = runCatching {
                wm?.isConnectedMacRandomizationSupported == true
            }.getOrDefault(true),
            wepSupported = runCatching { wm?.isWepSupported == true }.getOrDefault(false),
            canAddWifiConfig = !disallowed,
            trustOnFirstUseSupported = runCatching { wm?.isTrustOnFirstUseSupported == true }.getOrDefault(false),
            wifiCaCertAliases = caCerts,
            wifiUserCertAliases = userCerts,
            activeSims = activeSims,
        )
    }

    /**
     * Port of AOSP `packages/apps/Settings/src/com/android/settings/utils/AndroidKeystoreAliasLoader.java:64-112`.
     * Reads private-key aliases and CA certificate aliases from `AndroidKeyStore` in the requested
     * namespace (`KeyProperties.NAMESPACE_WIFI` for Enterprise Wi-Fi, `null` for AID_SYSTEM VPN certs).
     */
    private fun loadKeystoreAliases(namespace: Int?): Pair<List<String>, List<String>> {
        val userCerts = mutableListOf<String>()
        val caCerts = mutableListOf<String>()
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore")
            if (namespace != null && namespace != KeyProperties.NAMESPACE_APPLICATION) {
                ks.load(AndroidKeyStoreLoadStoreParameter(namespace))
            } else {
                ks.load(null)
            }
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                try {
                    val key = ks.getKey(alias, null)
                    if (key != null) {
                        if (key is PrivateKey) {
                            userCerts.add(alias)
                            val chain = ks.getCertificateChain(alias)
                            if (chain != null && chain.size >= 2) {
                                caCerts.add(alias)
                            }
                        }
                    } else if (ks.getCertificate(alias) != null) {
                        caCerts.add(alias)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to inspect keystore alias $alias (ns=$namespace)", e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load AndroidKeyStore (ns=$namespace)", e)
        }
        return Pair(userCerts.sorted(), caCerts.sorted())
    }

    private fun connectedWifiSsid(): String? {
        val wm = wifiManager ?: return null
        if (!runCatching { wm.isWifiEnabled }.getOrDefault(false)) return null
        return runCatching {
            wm.connectionInfo?.ssid?.removeSurrounding("\"")?.takeIf {
                it.isNotBlank() && it != "<unknown ssid>"
            }
        }.getOrNull()
    }

    private fun primarySecurityTypeOfConfig(cfg: WifiConfiguration): Int {
        val km = cfg.allowedKeyManagement
        return when {
            km.get(WifiConfiguration.KeyMgmt.SUITE_B_192) ->
                WifiSecuritySupport.TYPE_EAP_WPA3_ENTERPRISE_192_BIT
            km.get(WifiConfiguration.KeyMgmt.WPA_EAP_SHA256) ->
                WifiSecuritySupport.TYPE_EAP_WPA3_ENTERPRISE
            km.get(WifiConfiguration.KeyMgmt.WPA_EAP) ||
                km.get(WifiConfiguration.KeyMgmt.IEEE8021X) ->
                WifiSecuritySupport.TYPE_EAP
            km.get(WifiConfiguration.KeyMgmt.SAE) -> WifiSecuritySupport.TYPE_SAE
            km.get(WifiConfiguration.KeyMgmt.WPA_PSK) ||
                km.get(WifiConfiguration.KeyMgmt.WPA2_PSK) ||
                km.get(WifiConfiguration.KeyMgmt.WPA_PSK_SHA256) -> WifiSecuritySupport.TYPE_PSK
            km.get(WifiConfiguration.KeyMgmt.OWE) -> WifiSecuritySupport.TYPE_OWE
            cfg.wepKeys?.any { !it.isNullOrEmpty() } == true -> WifiSecuritySupport.TYPE_WEP
            else -> WifiSecuritySupport.TYPE_OPEN
        }
    }

    private fun isConfigEnterprise(cfg: WifiConfiguration): Boolean {
        val t = primarySecurityTypeOfConfig(cfg)
        return t == WifiSecuritySupport.TYPE_EAP ||
            t == WifiSecuritySupport.TYPE_EAP_WPA3_ENTERPRISE ||
            t == WifiSecuritySupport.TYPE_EAP_WPA3_ENTERPRISE_192_BIT
    }

    /** AOSP `SavedAccessPointsWifiSettings2.java:53-186`. */
    override fun loadSavedWifiNetworks(): List<WifiSavedNetworkUi> {
        val wm = wifiManager ?: return emptyList()
        val activeSsid = connectedWifiSsid()
        val configs = runCatching { wm.configuredNetworks.orEmpty() }.getOrDefault(emptyList())
        return configs.mapNotNull { cfg ->
            val ssid = cfg.SSID?.removeSurrounding("\"")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (cfg.networkId < 0) return@mapNotNull null
            val secType = primarySecurityTypeOfConfig(cfg)
            WifiSavedNetworkUi(
                networkId = cfg.networkId,
                ssid = ssid,
                securityLabel = NetworkSettingsLogic.wifiSecurityLabel(secType),
                securityType = secType,
                connected = ssid == activeSsid,
                autoJoinEnabled = cfg.allowAutojoin,
                isEnterprise = isConfigEnterprise(cfg),
                hiddenSsid = cfg.hiddenSSID,
            )
        }.sortedWith(
            compareByDescending<WifiSavedNetworkUi> { it.connected }
                .thenBy { it.ssid.lowercase() },
        )
    }

    /** AOSP `WifiNetworkDetailsFragment.java` & `WifiDetailPreferenceController2.java:332-835`. */
    override fun loadWifiNetworkDetail(ssid: String, networkId: Int?): WifiNetworkDetailUi {
        val wm = wifiManager
        val activeSsid = connectedWifiSsid()
        val isConnected = ssid == activeSsid

        val privilegedConfigs = runCatching {
            wm?.privilegedConfiguredNetworks.orEmpty()
        }.getOrElse {
            runCatching { wm?.configuredNetworks.orEmpty() }.getOrDefault(emptyList())
        }
        val quoted = "\"$ssid\""
        val cfg = privilegedConfigs.firstOrNull { c ->
            (networkId != null && c.networkId == networkId) ||
                c.SSID == quoted || c.SSID == ssid
        }

        val info = if (isConnected) runCatching { wm?.connectionInfo }.getOrNull() else null
        val matchingScan = runCatching {
            wm?.scanResults.orEmpty()
                .filter { it.SSID == ssid }
                .maxByOrNull { it.level }
        }.getOrNull()

        val secType = cfg?.let { primarySecurityTypeOfConfig(it) }
            ?: matchingScan?.securityTypes?.firstOrNull()
            ?: WifiSecuritySupport.TYPE_OPEN
        val isEnterprise = cfg?.let { isConfigEnterprise(it) }
            ?: WifiSecuritySupport.isEnterprise(WifiSecuritySupport.classify(listOf(secType)))

        val rssi = info?.rssi ?: matchingScan?.level ?: -100
        val signalLevel = runCatching { wm?.calculateSignalLevel(rssi) }.getOrNull()
            ?: when {
                rssi >= -55 -> 4
                rssi >= -67 -> 3
                rssi >= -77 -> 2
                rssi >= -88 -> 1
                else -> 0
            }
        val freqMhz = info?.frequency?.takeIf { it > 0 } ?: matchingScan?.frequency?.takeIf { it > 0 }
        val standardInt = info?.wifiStandard ?: matchingScan?.wifiStandard ?: 0

        val lp = if (isConnected) {
            runCatching {
                val net = wm?.currentNetwork
                if (net != null) connectivityManager?.getLinkProperties(net) else null
            }.getOrNull()
        } else {
            null
        }
        val ipv4Link = lp?.linkAddresses?.firstOrNull { it.address is Inet4Address }
        val ipAddress = ipv4Link?.address?.hostAddress
        val subnetMask = ipv4Link?.prefixLength?.let { NetworkSettingsLogic.prefixLengthToSubnetMask(it) }
        val gateway = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress
        val dnsServers = lp?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
        val ipv6Addresses = lp?.linkAddresses
            ?.mapNotNull { (it.address as? Inet6Address)?.hostAddress }
            .orEmpty()

        val macAddress = info?.macAddress?.takeIf { it.isNotBlank() && it != "02:00:00:00:00:00" }
            ?: runCatching { cfg?.randomizedMacAddress?.toString() }.getOrNull()

        // QR code payload (`WifiDppUtils.java:149-197`)
        val qrToken = if (!isEnterprise) NetworkSettingsLogic.wifiQrSecurityToken(secType) else null
        val passphrase = when (secType) {
            WifiSecuritySupport.TYPE_PSK, WifiSecuritySupport.TYPE_SAE ->
                cfg?.preSharedKey?.removeSurrounding("\"")?.takeIf { it.isNotEmpty() && it != "*" }
            WifiSecuritySupport.TYPE_WEP ->
                cfg?.wepKeys?.getOrNull(cfg.wepTxKeyIndex)?.removeSurrounding("\"")
                    ?.takeIf { it.isNotEmpty() && it != "*" }
            else -> null
        }
        val canShareQr = cfg != null && !isEnterprise && qrToken != null &&
            (qrToken == "nopass" || !passphrase.isNullOrEmpty())
        val qrPayload = if (canShareQr && qrToken != null) {
            NetworkSettingsLogic.formatWifiQrCode(
                ssid = ssid,
                securityToken = qrToken,
                password = passphrase,
                hidden = cfg?.hiddenSSID == true,
            )
        } else {
            null
        }

        val ipCfg = cfg?.ipConfiguration
        val proxyInfo = ipCfg?.httpProxy
        val proxyMode = when (ipCfg?.proxySettings) {
            IpConfiguration.ProxySettings.STATIC -> NetworkSettingsLogic.PROXY_MANUAL
            IpConfiguration.ProxySettings.PAC -> NetworkSettingsLogic.PROXY_PAC
            else -> NetworkSettingsLogic.PROXY_NONE
        }
        val staticIpCfg = ipCfg?.staticIpConfiguration
        val isStaticIp = ipCfg?.ipAssignment == IpConfiguration.IpAssignment.STATIC

        return WifiNetworkDetailUi(
            ssid = ssid,
            networkId = cfg?.networkId ?: networkId,
            connected = isConnected,
            saved = cfg != null,
            isEnterprise = isEnterprise,
            signalLevel = signalLevel,
            signalLabel = if (isConnected || matchingScan != null) {
                NetworkSettingsLogic.wifiSignalLabelFromLevel(signalLevel)
            } else {
                "Not in range"
            },
            frequencyMhz = freqMhz,
            frequencyLabel = freqMhz?.let { NetworkSettingsLogic.wifiFrequencyBandLabel(it) },
            securityLabel = NetworkSettingsLogic.wifiSecurityLabel(secType),
            securityType = secType,
            wifiStandardLabel = NetworkSettingsLogic.wifiStandardLabel(standardInt),
            autoJoinEnabled = cfg?.allowAutojoin ?: true,
            meteredOverride = cfg?.meteredOverride ?: NetworkSettingsLogic.METERED_AUTO,
            macRandomizationSetting = cfg?.macRandomizationSetting ?: NetworkSettingsLogic.RANDOMIZATION_AUTO,
            macRandomizationSupported = runCatching {
                wm?.isConnectedMacRandomizationSupported == true
            }.getOrDefault(true),
            sendDhcpHostname = runCatching { cfg?.isSendDhcpHostnameEnabled == true }.getOrDefault(true),
            macAddress = macAddress,
            ipAddress = ipAddress ?: staticIpCfg?.ipAddress?.address?.hostAddress,
            subnetMask = subnetMask ?: staticIpCfg?.ipAddress?.prefixLength?.let {
                NetworkSettingsLogic.prefixLengthToSubnetMask(it)
            },
            gateway = gateway ?: staticIpCfg?.gateway?.hostAddress,
            dnsServers = dnsServers.ifEmpty {
                staticIpCfg?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
            },
            ipv6Addresses = ipv6Addresses,
            txLinkSpeedMbps = info?.txLinkSpeedMbps?.takeIf { it > 0 },
            rxLinkSpeedMbps = info?.rxLinkSpeedMbps?.takeIf { it > 0 },
            canShareQr = canShareQr,
            qrPayload = qrPayload,
            qrPassphrase = passphrase,
            hiddenSsid = cfg?.hiddenSSID == true,
            proxyMode = proxyMode,
            proxyHost = proxyInfo?.host.orEmpty(),
            proxyPort = proxyInfo?.port?.takeIf { it > 0 }?.toString().orEmpty(),
            proxyExclusions = proxyInfo?.exclusionList?.joinToString(",").orEmpty(),
            proxyPacUrl = proxyInfo?.pacFileUrl?.toString().orEmpty(),
            staticIpMode = isStaticIp,
            staticPrefixLength = staticIpCfg?.ipAddress?.prefixLength ?: 24,
            eapMethod = cfg?.enterpriseConfig?.eapMethod?.takeIf { it >= 0 }
                ?: NetworkSettingsLogic.EAP_METHOD_PEAP,
            eapPhase2Method = cfg?.enterpriseConfig?.phase2Method?.takeIf { it >= 0 }
                ?: NetworkSettingsLogic.EAP_PHASE2_NONE,
            eapCaCertMode = cfg?.enterpriseConfig?.let { ec ->
                when {
                    ec.isTrustOnFirstUseEnabled -> NetworkSettingsLogic.EAP_CA_TRUST_ON_FIRST_USE
                    ec.caPath == NetworkSettingsLogic.SYSTEM_CA_STORE_PATH ->
                        NetworkSettingsLogic.EAP_CA_USE_SYSTEM
                    !ec.caCertificateAliases.isNullOrEmpty() -> ec.caCertificateAliases!!.first()
                    else -> NetworkSettingsLogic.EAP_CA_UNSPECIFIED
                }
            } ?: NetworkSettingsLogic.EAP_CA_UNSPECIFIED,
            eapOcsp = cfg?.enterpriseConfig?.ocsp ?: NetworkSettingsLogic.EAP_OCSP_NONE,
            eapMinTlsVersion = runCatching { cfg?.enterpriseConfig?.minimumTlsVersion }
                .getOrNull() ?: NetworkSettingsLogic.EAP_TLS_V1_0,
            eapDomain = cfg?.enterpriseConfig?.domainSuffixMatch.orEmpty(),
            eapUserCert = cfg?.enterpriseConfig?.clientCertificateAlias?.takeIf { it.isNotBlank() }
                ?: NetworkSettingsLogic.EAP_USER_CERT_NONE,
            eapIdentity = cfg?.enterpriseConfig?.identity.orEmpty(),
            eapAnonymousIdentity = cfg?.enterpriseConfig?.anonymousIdentity.orEmpty(),
            eapCarrierId = cfg?.carrierId ?: -1,
        )
    }

    /** AOSP `WifiConfigController2.getConfig()` (`L723-1122`). */
    override fun saveOrConnectWifi(draft: WifiAddEditDraft, connectNow: Boolean) {
        val wm = wifiManager ?: throw IllegalStateException("WifiManager unavailable")
        val existing = draft.editNetworkId?.let { id ->
            runCatching { wm.privilegedConfiguredNetworks.orEmpty() }
                .getOrElse { wm.configuredNetworks.orEmpty() }
                .firstOrNull { it.networkId == id }
        }
        val config = existing?.let { WifiConfiguration(it) } ?: WifiConfiguration()
        config.SSID = WifiSecuritySupport.quoteWifiString(draft.ssid)
        config.hiddenSSID = draft.hiddenSsid
        config.meteredOverride = draft.meteredOverride
        config.macRandomizationSetting = if (draft.privacyRandomized) {
            WifiConfiguration.RANDOMIZATION_AUTO
        } else {
            WifiConfiguration.RANDOMIZATION_NONE
        }

        val passwordProvided = draft.password.isNotEmpty()
        when (draft.security) {
            NetworkSettingsLogic.WifiSecurityOption.NONE -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_OPEN)
            }
            NetworkSettingsLogic.WifiSecurityOption.ENHANCED_OPEN -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_OWE)
            }
            NetworkSettingsLogic.WifiSecurityOption.WEP -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_WEP)
                if (passwordProvided) {
                    config.wepKeys[0] = if (WifiSecuritySupport.isWepHexKey(draft.password)) {
                        draft.password
                    } else {
                        WifiSecuritySupport.quoteWifiString(draft.password)
                    }
                    config.wepTxKeyIndex = 0
                }
            }
            NetworkSettingsLogic.WifiSecurityOption.WPA_WPA2_PERSONAL -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_PSK)
                if (passwordProvided) {
                    config.preSharedKey = if (WifiSecuritySupport.isPskHexKey(draft.password)) {
                        draft.password
                    } else {
                        WifiSecuritySupport.quoteWifiString(draft.password)
                    }
                }
            }
            NetworkSettingsLogic.WifiSecurityOption.WPA3_PERSONAL -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_SAE)
                if (passwordProvided) {
                    config.preSharedKey = WifiSecuritySupport.quoteWifiString(draft.password)
                }
            }
            NetworkSettingsLogic.WifiSecurityOption.ENTERPRISE_EAP -> {
                // Port of AOSP `WifiConfigController2.getConfig()` (`L780-900`).
                if (existing == null) {
                    config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_EAP)
                }
                val ec = WifiEnterpriseConfig()
                ec.eapMethod = draft.eapMethod
                if (NetworkSettingsLogic.eapShowsPhase2(draft.eapMethod)) {
                    ec.phase2Method = draft.eapPhase2Method
                }
                if (NetworkSettingsLogic.eapShowsSim(draft.eapMethod, draft.eapPhase2Method) &&
                    draft.eapCarrierId >= 0
                ) {
                    config.carrierId = draft.eapCarrierId
                }
                ec.setCaCertificateAliases(null)
                ec.setDomainSuffixMatch(draft.eapDomain.trim())
                if (NetworkSettingsLogic.eapShowsCaCert(draft.eapMethod)) {
                    when (draft.eapCaCertMode) {
                        NetworkSettingsLogic.EAP_CA_UNSPECIFIED -> Unit
                        NetworkSettingsLogic.EAP_CA_TRUST_ON_FIRST_USE -> {
                            ec.enableTrustOnFirstUse(true)
                        }
                        NetworkSettingsLogic.EAP_CA_USE_SYSTEM -> {
                            ec.setCaPath(NetworkSettingsLogic.SYSTEM_CA_STORE_PATH)
                        }
                        else -> {
                            if (draft.eapCaCertMode.isNotBlank()) {
                                ec.setCaCertificateAliases(arrayOf(draft.eapCaCertMode))
                            }
                        }
                    }
                    if (NetworkSettingsLogic.eapShowsDomainAndOcsp(draft.eapMethod, draft.eapCaCertMode)) {
                        ec.ocsp = draft.eapOcsp
                        ec.minimumTlsVersion = draft.eapMinTlsVersion
                    } else {
                        ec.ocsp = WifiEnterpriseConfig.OCSP_NONE
                        ec.minimumTlsVersion = WifiEnterpriseConfig.TLS_V1_0
                    }
                }
                val clientCert = if (
                    draft.eapUserCert == NetworkSettingsLogic.EAP_USER_CERT_NONE ||
                    draft.eapUserCert == NetworkSettingsLogic.EAP_USER_CERT_UNSPECIFIED
                ) {
                    ""
                } else {
                    draft.eapUserCert.trim()
                }
                ec.clientCertificateAlias = clientCert
                when {
                    !NetworkSettingsLogic.eapShowsIdentity(draft.eapMethod) -> {
                        ec.identity = ""
                        ec.anonymousIdentity = ""
                    }
                    !NetworkSettingsLogic.eapShowsAnonymousIdentity(draft.eapMethod) -> {
                        ec.identity = draft.eapIdentity.trim()
                        ec.anonymousIdentity = ""
                    }
                    else -> {
                        ec.identity = draft.eapIdentity.trim()
                        ec.anonymousIdentity = draft.eapAnonymousIdentity.trim()
                    }
                }
                if (NetworkSettingsLogic.eapShowsPassword(draft.eapMethod)) {
                    if (passwordProvided) {
                        ec.password = draft.password
                    } else if (existing?.enterpriseConfig != null) {
                        // Preserve existing saved password when editing without re-entering (`WifiConfigController2.java:891-896`).
                        ec.password = existing.enterpriseConfig.password
                    }
                } else {
                    ec.password = ""
                }
                config.enterpriseConfig = ec
            }
        }

        // IP & Proxy configuration (`WifiConfigController2.java:928-1122`)
        val ipConfig = IpConfiguration()
        if (draft.staticIp) {
            ipConfig.ipAssignment = IpConfiguration.IpAssignment.STATIC
            val addr = InetAddress.getByName(draft.ipAddress.trim())
            val prefix = draft.prefixLength.trim().toIntOrNull()?.coerceIn(0, 32) ?: 24
            val staticBuilder = StaticIpConfiguration.Builder()
                .setIpAddress(LinkAddress(addr, prefix))
            if (draft.gateway.isNotBlank()) {
                staticBuilder.setGateway(InetAddress.getByName(draft.gateway.trim()))
            }
            val dnsList = buildList {
                if (draft.dns1.isNotBlank()) add(InetAddress.getByName(draft.dns1.trim()))
                if (draft.dns2.isNotBlank()) add(InetAddress.getByName(draft.dns2.trim()))
            }
            if (dnsList.isNotEmpty()) {
                staticBuilder.setDnsServers(dnsList)
            }
            ipConfig.staticIpConfiguration = staticBuilder.build()
        } else {
            ipConfig.ipAssignment = IpConfiguration.IpAssignment.DHCP
        }
        when (draft.proxyMode) {
            NetworkSettingsLogic.PROXY_MANUAL -> {
                ipConfig.proxySettings = IpConfiguration.ProxySettings.STATIC
                val exclusions = draft.proxyExclusions.split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                ipConfig.httpProxy = ProxyInfo.buildDirectProxy(
                    draft.proxyHost.trim(),
                    draft.proxyPort.trim().toInt(),
                    exclusions,
                )
            }
            NetworkSettingsLogic.PROXY_PAC -> {
                ipConfig.proxySettings = IpConfiguration.ProxySettings.PAC
                ipConfig.httpProxy = ProxyInfo.buildPacProxy(Uri.parse(draft.proxyPacUrl.trim()))
            }
            else -> {
                ipConfig.proxySettings = IpConfiguration.ProxySettings.NONE
                ipConfig.httpProxy = null
            }
        }
        config.setIpConfiguration(ipConfig)

        if (connectNow) {
            wm.connect(config, null)
        } else {
            wm.save(config, null)
        }
    }

    override fun forgetWifiNetwork(networkId: Int?, ssid: String) {
        val wm = wifiManager ?: throw IllegalStateException("WifiManager unavailable")
        val targetId = networkId ?: wm.configuredNetworks.orEmpty().firstOrNull {
            it.SSID == "\"$ssid\"" || it.SSID == ssid
        }?.networkId ?: throw IllegalStateException("Saved network not found")
        wm.forget(targetId, null)
    }

    override fun disconnectWifi() {
        val wm = wifiManager ?: throw IllegalStateException("WifiManager unavailable")
        if (!wm.disconnect()) {
            throw IllegalStateException("WifiManager.disconnect returned false")
        }
    }

    override fun connectSavedWifi(networkId: Int) {
        val wm = wifiManager ?: throw IllegalStateException("WifiManager unavailable")
        wm.connect(networkId, null)
    }

    override fun setWifiAutoJoin(networkId: Int, enabled: Boolean) {
        val wm = wifiManager ?: throw IllegalStateException("WifiManager unavailable")
        wm.allowAutojoin(networkId, enabled)
    }

    override fun setWifiMetered(networkId: Int, meteredOverride: Int) {
        val wm = wifiManager ?: throw IllegalStateException("WifiManager unavailable")
        val cfg = wm.configuredNetworks.orEmpty().firstOrNull { it.networkId == networkId }
            ?: throw IllegalStateException("Saved network not found")
        cfg.meteredOverride = meteredOverride
        wm.save(cfg, null)
    }

    override fun setWifiPrivacy(networkId: Int, macRandomizationSetting: Int) {
        val wm = wifiManager ?: throw IllegalStateException("WifiManager unavailable")
        val cfg = wm.configuredNetworks.orEmpty().firstOrNull { it.networkId == networkId }
            ?: throw IllegalStateException("Saved network not found")
        cfg.macRandomizationSetting = macRandomizationSetting
        wm.save(cfg, null)
    }

    override fun setWifiSendDhcpHostname(networkId: Int, enabled: Boolean) {
        val wm = wifiManager ?: throw IllegalStateException("WifiManager unavailable")
        val cfg = wm.configuredNetworks.orEmpty().firstOrNull { it.networkId == networkId }
            ?: throw IllegalStateException("Saved network not found")
        cfg.isSendDhcpHostnameEnabled = enabled
        wm.save(cfg, null)
    }

    /** AOSP `ConfigureWifiSettings.java:47-169`. */
    override fun loadWifiPreferences(): WifiPreferencesUi {
        val wm = wifiManager
        val locOn = runCatching { locationManager?.isLocationEnabled == true }.getOrDefault(true)
        val scanAlways = runCatching { wm?.isScanAlwaysAvailable == true }.getOrDefault(true)
        val wakeupEnabled = runCatching { wm?.isAutoWakeupEnabled == true }.getOrDefault(false)
        val wakeupReason = when {
            !locOn -> "Unavailable because location is turned off"
            !scanAlways -> "Unavailable because Wi-Fi scanning is turned off"
            else -> null
        }
        val notifyOpen = Settings.Global.getInt(
            cr,
            Settings.Global.WIFI_NETWORKS_AVAILABLE_NOTIFICATION_ON,
            0,
        ) == 1
        val wepSupported = runCatching { wm?.isWepSupported == true }.getOrDefault(false)
        val wepAllowed = if (wepSupported && wm != null) {
            val allowed = AtomicBoolean(false)
            val latch = CountDownLatch(1)
            runCatching {
                wm.queryWepAllowed({ it.run() }) { res ->
                    allowed.set(res)
                    latch.countDown()
                }
                latch.await(250, TimeUnit.MILLISECONDS)
            }
            allowed.get()
        } else {
            false
        }
        val avoidBadRaw = Settings.Global.getString(cr, "network_avoid_bad_wifi")
        val cellularFallbackEnabled = avoidBadRaw != "0"
        val certIntent = Intent("android.credentials.INSTALL").setComponent(
            ComponentName("com.android.certinstaller", "com.android.certinstaller.CertInstallerMain"),
        )
        val canInstallCert = pm.resolveActivity(certIntent, 0) != null
        return WifiPreferencesUi(
            autoWakeupEnabled = wakeupEnabled,
            autoWakeupAvailable = locOn && scanAlways,
            autoWakeupReason = wakeupReason,
            notifyOpenNetworks = notifyOpen,
            wepSupported = wepSupported,
            wepAllowed = wepAllowed,
            cellularFallbackAvailable = true,
            cellularFallbackEnabled = cellularFallbackEnabled,
            canInstallCertificates = canInstallCert,
        )
    }

    override fun setWifiAutoWakeup(enabled: Boolean) {
        val wm = wifiManager ?: throw IllegalStateException("WifiManager unavailable")
        wm.isAutoWakeupEnabled = enabled
    }

    override fun setNotifyOpenNetworks(enabled: Boolean) {
        Settings.Global.putInt(
            cr,
            Settings.Global.WIFI_NETWORKS_AVAILABLE_NOTIFICATION_ON,
            if (enabled) 1 else 0,
        )
    }

    override fun setWepAllowed(enabled: Boolean) {
        val wm = wifiManager ?: throw IllegalStateException("WifiManager unavailable")
        wm.setWepAllowed(enabled)
    }

    override fun setCellularFallback(enabled: Boolean) {
        Settings.Global.putString(cr, "network_avoid_bad_wifi", if (enabled) "1" else "0")
    }

    override fun launchWifiInstallCertificates() {
        val intent = Intent("android.credentials.INSTALL")
            .setComponent(
                ComponentName("com.android.certinstaller", "com.android.certinstaller.CertInstallerMain"),
            )
            .putExtra("certificate_install_usage", "wifi")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    // ==================== Hotspot & Tethering ====================

    /** AOSP `TetherSettings.java:68-772` & `WifiTetherSettings.java`. */
    override fun loadHotspotTethering(): HotspotTetheringUi {
        val disallowed = runCatching {
            userManager?.hasUserRestriction(UserManager.DISALLOW_CONFIG_TETHERING) == true
        }.getOrDefault(false)
        val dataSaverOn = runCatching {
            NetworkPolicyManager.from(context).restrictBackground
        }.getOrDefault(false)
        val tm = tetheringManager
        val wm = wifiManager
        val softAp = runCatching { wm?.softApConfiguration }.getOrNull()
        val wifiHotspotOn = runCatching { wm?.isWifiApEnabled == true }.getOrDefault(false)
        val wifiRegex = runCatching { tm?.tetherableWifiRegexs.orEmpty() }.getOrDefault(emptyArray())
        val usbRegex = runCatching { tm?.tetherableUsbRegexs.orEmpty() }.getOrDefault(emptyArray())
        val btRegex = runCatching { tm?.tetherableBluetoothRegexs.orEmpty() }.getOrDefault(emptyArray())

        val usbSticky = runCatching {
            context.registerReceiver(null, IntentFilter(UsbManager.ACTION_USB_STATE))
        }.getOrNull()
        val usbConnected = usbSticky?.getBooleanExtra(UsbManager.USB_CONNECTED, false) == true
        val usbTethered = usbSticky?.getBooleanExtra(UsbManager.USB_FUNCTION_RNDIS, false) == true ||
            usbSticky?.getBooleanExtra(UsbManager.USB_FUNCTION_NCM, false) == true

        val btTethered = readBluetoothTetheringOn()
        return HotspotTetheringUi(
            dataSaverOn = dataSaverOn,
            disallowedByAdmin = disallowed,
            wifiHotspotAvailable = wifiRegex.isNotEmpty() || wm != null,
            wifiHotspotEnabled = wifiHotspotOn,
            wifiHotspotSsid = softAp?.ssid?.takeIf { it.isNotBlank() } ?: "AndroidAP",
            wifiHotspotClientsCount = 0,
            usbAvailable = usbRegex.isNotEmpty(),
            usbConnected = usbConnected,
            usbTethered = usbTethered,
            bluetoothAvailable = bluetoothAdapter != null && btRegex.isNotEmpty(),
            bluetoothTethered = btTethered,
            ethernetAvailable = ethernetManager != null,
            ethernetLinkUp = false,
            ethernetTethered = false,
        )
    }

    private fun readBluetoothTetheringOn(): Boolean {
        val adapter = bluetoothAdapter ?: return false
        if (!runCatching { adapter.isEnabled }.getOrDefault(false)) return false
        val result = AtomicBoolean(false)
        val latch = CountDownLatch(1)
        runCatching {
            adapter.getProfileProxy(
                context,
                object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                        runCatching {
                            result.set((proxy as? BluetoothPan)?.isTetheringOn == true)
                        }
                        adapter.closeProfileProxy(BluetoothProfile.PAN, proxy)
                        latch.countDown()
                    }
                    override fun onServiceDisconnected(profile: Int) {
                        latch.countDown()
                    }
                },
                BluetoothProfile.PAN,
            )
            latch.await(200, TimeUnit.MILLISECONDS)
        }
        return result.get()
    }

    override fun setTetheringEnabled(type: Int, enabled: Boolean) {
        val tm = tetheringManager ?: throw IllegalStateException("TetheringManager unavailable")
        if (enabled) {
            if (type == TetheringManager.TETHERING_BLUETOOTH) {
                bluetoothAdapter?.let { if (!it.isEnabled) it.enable() }
            }
            val request = TetheringManager.TetheringRequest.Builder(type).build()
            tm.startTethering(
                request,
                context.mainExecutor,
                object : TetheringManager.StartTetheringCallback {
                    override fun onTetheringFailed(error: Int) {
                        Log.w(TAG, "startTethering(type=$type) failed: error=$error")
                    }
                },
            )
        } else {
            tm.stopTethering(type)
        }
    }

    /** AOSP `WifiTetherSettings.java` & `WifiHotspotRepository.java:360-427`. */
    override fun loadWifiHotspotConfig(): WifiHotspotConfigUi {
        val wm = wifiManager ?: return WifiHotspotConfigUi()
        val cfg = runCatching { wm.softApConfiguration }.getOrNull()
        val enabled = runCatching { wm.isWifiApEnabled }.getOrDefault(false)
        val ssid = cfg?.ssid?.takeIf { it.isNotBlank() } ?: "AndroidAP"
        val security = cfg?.securityType ?: SoftApConfiguration.SECURITY_TYPE_WPA2_PSK
        val passphrase = cfg?.passphrase.orEmpty()
        val autoShutdown = cfg?.isAutoShutdownEnabled ?: true
        val supports5g = runCatching { wm.is5GHzBandSupported }.getOrDefault(true)
        val supports6g = runCatching { wm.is6GHzBandSupported }.getOrDefault(false)
        val supportsBridged = runCatching { wm.isBridgedApConcurrencySupported }.getOrDefault(false)
        val supportedBands = buildList {
            add(NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ)
            if (supports5g) add(NetworkSettingsLogic.HotspotBandOption.BAND_5GHZ)
            if (supports5g && supportsBridged) add(NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ_5GHZ)
            if (supports6g) add(NetworkSettingsLogic.HotspotBandOption.BAND_6GHZ)
            if (supports6g && supportsBridged) add(NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ_6GHZ)
        }
        val channels = runCatching { cfg?.channels }.getOrNull()
        val bands = channels?.let { c -> IntArray(c.size()) { idx -> c.keyAt(idx) } }
        val currentBand = when {
            bands != null && bands.size > 1 && bands.any { (it and SoftApConfiguration.BAND_6GHZ) != 0 } ->
                NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ_6GHZ
            bands != null && bands.size > 1 ->
                NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ_5GHZ
            else -> {
                val single = cfg?.band ?: SoftApConfiguration.BAND_2GHZ
                when {
                    (single and SoftApConfiguration.BAND_6GHZ) != 0 ->
                        NetworkSettingsLogic.HotspotBandOption.BAND_6GHZ
                    (single and SoftApConfiguration.BAND_5GHZ) != 0 ->
                        NetworkSettingsLogic.HotspotBandOption.BAND_5GHZ
                    else -> NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ
                }
            }
        }
        val qrPayload = if (enabled) {
            NetworkSettingsLogic.formatHotspotQrCode(ssid, security, passphrase)
        } else {
            null
        }
        return WifiHotspotConfigUi(
            enabled = enabled,
            ssid = ssid,
            securityType = security,
            passphrase = passphrase,
            bandOption = if (currentBand in supportedBands) currentBand else supportedBands.first(),
            supportedBands = supportedBands,
            wpa3SaeSupported = runCatching { wm.isWpa3SaeSupported }.getOrDefault(true),
            autoShutdownEnabled = autoShutdown,
            qrPayload = qrPayload,
        )
    }

    override fun saveWifiHotspotConfig(
        ssid: String,
        securityType: Int,
        passphrase: String,
        bandOption: NetworkSettingsLogic.HotspotBandOption,
        autoShutdown: Boolean,
    ) {
        val wm = wifiManager ?: throw IllegalStateException("WifiManager unavailable")
        val existing = wm.softApConfiguration
        val builder = SoftApConfiguration.Builder(existing)
            .setSsid(ssid)
            .setPassphrase(
                if (securityType == SoftApConfiguration.SECURITY_TYPE_OPEN) null else passphrase,
                securityType,
            )
            .setAutoShutdownEnabled(autoShutdown)
        when (bandOption) {
            NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ ->
                builder.setBand(SoftApConfiguration.BAND_2GHZ)
            NetworkSettingsLogic.HotspotBandOption.BAND_5GHZ ->
                builder.setBand(SoftApConfiguration.BAND_2GHZ or SoftApConfiguration.BAND_5GHZ)
            NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ_5GHZ ->
                builder.setBands(
                    intArrayOf(
                        SoftApConfiguration.BAND_2GHZ,
                        SoftApConfiguration.BAND_2GHZ or SoftApConfiguration.BAND_5GHZ,
                    ),
                )
            NetworkSettingsLogic.HotspotBandOption.BAND_6GHZ ->
                builder.setBand(
                    SoftApConfiguration.BAND_2GHZ or
                        SoftApConfiguration.BAND_5GHZ or
                        SoftApConfiguration.BAND_6GHZ,
                )
            NetworkSettingsLogic.HotspotBandOption.BAND_2GHZ_6GHZ ->
                builder.setBands(
                    intArrayOf(
                        SoftApConfiguration.BAND_2GHZ,
                        SoftApConfiguration.BAND_2GHZ or
                            SoftApConfiguration.BAND_5GHZ or
                            SoftApConfiguration.BAND_6GHZ,
                    ),
                )
        }
        if (!wm.setSoftApConfiguration(builder.build())) {
            throw IllegalStateException("WifiManager.setSoftApConfiguration returned false")
        }
        // AOSP WifiHotspotRepository.java:673-683 restarts active hotspot to apply changes.
        if (wm.isWifiApEnabled) {
            tetheringManager?.stopTethering(TetheringManager.TETHERING_WIFI)
            tetheringManager?.startTethering(
                TetheringManager.TetheringRequest.Builder(TetheringManager.TETHERING_WIFI).build(),
                context.mainExecutor,
                object : TetheringManager.StartTetheringCallback {},
            )
        }
    }

    // ==================== VPN ====================

    /**
     * Matches `VpnManagerService.updateLockdownVpn()` (`VpnManagerService.java:480-485`):
     * built-in IKEv2 lockdown is available to `AID_SYSTEM` on user 0 or the main user.
     */
    private fun canManageBuiltInLockdown(): Boolean {
        if (UserHandle.getAppId(Process.myUid()) != Process.SYSTEM_UID) return false
        val uid = myUserId()
        return uid == UserHandle.USER_SYSTEM || runCatching { userManager?.isMainUser == true }.getOrDefault(false)
    }

    /** AOSP `VpnSettings.java:650-716`. */
    override fun loadVpnList(): VpnListUi {
        val userId = myUserId()
        val disallowed = runCatching {
            userManager?.hasUserRestriction(UserManager.DISALLOW_CONFIG_VPN) == true
        }.getOrDefault(false)
        val ipsecSupported = pm.hasSystemFeature(PackageManager.FEATURE_IPSEC_TUNNELS)
        val canProfileLockdown = canManageBuiltInLockdown()

        val vm = vpnManager
        val activeLegacyInfo = runCatching { vm?.getLegacyVpnInfo(userId) }.getOrNull()
        val activeVpnConfig = runCatching { vm?.getVpnConfig(userId) }.getOrNull()
        val lockdownKey = runCatching {
            LegacyVpnProfileStore.get(Credentials.LOCKDOWN_VPN)?.let { String(it) }
        }.getOrNull()

        val profiles = runCatching {
            LegacyVpnProfileStore.list(Credentials.VPN).orEmpty().mapNotNull { key ->
                val raw = LegacyVpnProfileStore.get(Credentials.VPN + key) ?: return@mapNotNull null
                val p = VpnProfile.decode(key, raw) ?: return@mapNotNull null
                val state = if (activeLegacyInfo != null && activeLegacyInfo.key == p.key) {
                    activeLegacyInfo.state
                } else {
                    LegacyVpnInfo.STATE_DISCONNECTED
                }
                VpnProfileItemUi(
                    key = p.key,
                    name = p.name.orEmpty(),
                    type = p.type,
                    server = p.server.orEmpty(),
                    ipsecIdentifier = p.ipsecIdentifier.orEmpty(),
                    ipsecSecret = p.ipsecSecret.orEmpty(),
                    username = p.username.orEmpty(),
                    password = p.password.orEmpty(),
                    saveLogin = p.saveLogin,
                    ipsecUserCert = p.ipsecUserCert.orEmpty(),
                    ipsecCaCert = p.ipsecCaCert.orEmpty(),
                    ipsecServerCert = p.ipsecServerCert.orEmpty(),
                    proxyManual = p.proxy != null && !p.proxy.host.isNullOrBlank(),
                    proxyHost = p.proxy?.host.orEmpty(),
                    proxyPort = p.proxy?.port?.takeIf { it > 0 }?.toString().orEmpty(),
                    state = state,
                    isAlwaysOn = key == lockdownKey,
                    isInsecureLegacy = NetworkSettingsLogic.isLegacyVpnType(p.type),
                )
            }
        }.getOrDefault(emptyList())

        val alwaysOnPkg = runCatching { vm?.getAlwaysOnVpnPackageForUser(userId) }.getOrNull()
        val lockdownEnabled = runCatching { vm?.isVpnLockdownEnabled(userId) == true }.getOrDefault(false)
        val activeAppPkg = if (activeVpnConfig != null && !activeVpnConfig.legacy) {
            activeVpnConfig.user
        } else {
            null
        }
        val apps = loadAuthorizedVpnApps(userId, activeAppPkg, alwaysOnPkg, lockdownEnabled)

        val (userCerts, caCerts) = loadAndroidKeystoreAliases()
        return VpnListUi(
            disallowedByAdmin = disallowed,
            ipsecTunnelsSupported = ipsecSupported,
            canManageProfileLockdown = canProfileLockdown,
            profiles = profiles.sortedWith(
                compareByDescending<VpnProfileItemUi> { it.state == LegacyVpnInfo.STATE_CONNECTED }
                    .thenBy { it.name.lowercase() },
            ),
            apps = apps.sortedWith(
                compareByDescending<VpnAppItemUi> { it.connected }
                    .thenBy { it.label.lowercase() },
            ),
            userCertAliases = userCerts,
            caCertAliases = caCerts,
        )
    }

    private fun loadAuthorizedVpnApps(
        userId: Int,
        activeAppPkg: String?,
        alwaysOnPkg: String?,
        lockdownEnabled: Boolean,
    ): List<VpnAppItemUi> {
        val aom = appOpsManager ?: return emptyList()
        val vm = vpnManager
        val pkgOps = runCatching {
            aom.getPackagesForOps(
                intArrayOf(
                    AppOpsManager.OP_ACTIVATE_VPN,
                    AppOpsManager.OP_ACTIVATE_PLATFORM_VPN,
                ),
            ).orEmpty()
        }.getOrDefault(emptyList())
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<VpnAppItemUi>()
        for (entry in pkgOps) {
            if (UserHandle.getUserId(entry.uid) != userId) continue
            val allowed = entry.ops.any { op ->
                (op.op == AppOpsManager.OP_ACTIVATE_VPN || op.op == AppOpsManager.OP_ACTIVATE_PLATFORM_VPN) &&
                    op.mode == AppOpsManager.MODE_ALLOWED
            }
            if (!allowed || !seen.add(entry.packageName)) continue
            val pkgInfo = runCatching { pm.getPackageInfo(entry.packageName, 0) }.getOrNull() ?: continue
            val label = runCatching {
                VpnConfig.getVpnLabel(context, entry.packageName)?.toString()?.takeIf { it.isNotBlank() }
            }.getOrNull() ?: pkgInfo.applicationInfo?.loadLabel(pm)?.toString() ?: entry.packageName
            val isAlwaysOn = entry.packageName == alwaysOnPkg
            val alwaysOnSupported = runCatching {
                vm?.isAlwaysOnVpnPackageSupportedForUser(userId, entry.packageName) == true
            }.getOrDefault(false)
            result.add(
                VpnAppItemUi(
                    packageName = entry.packageName,
                    userId = userId,
                    label = label,
                    versionName = pkgInfo.versionName.orEmpty(),
                    connected = entry.packageName == activeAppPkg,
                    alwaysOnSupported = alwaysOnSupported,
                    isAlwaysOn = isAlwaysOn,
                    isLockdown = isAlwaysOn && lockdownEnabled,
                    managedByAdmin = false,
                ),
            )
        }
        return result
    }

    private fun loadAndroidKeystoreAliases(): Pair<List<String>, List<String>> =
        loadKeystoreAliases(null)

    override fun saveVpnProfile(profile: VpnProfileItemUi, connectNow: Boolean) {
        val key = profile.key.ifBlank { java.lang.Long.toHexString(System.currentTimeMillis()) }
        val vp = VpnProfile(key).apply {
            name = profile.name.trim()
            type = profile.type
            server = profile.server.trim()
            ipsecIdentifier = profile.ipsecIdentifier.trim()
            ipsecSecret = if (profile.type == NetworkSettingsLogic.VPN_TYPE_IKEV2_IPSEC_RSA) {
                profile.ipsecUserCert.trim()
            } else {
                profile.ipsecSecret
            }
            username = profile.username
            password = profile.password
            saveLogin = profile.saveLogin || profile.username.isNotEmpty() || profile.password.isNotEmpty()
            ipsecUserCert = profile.ipsecUserCert.trim()
            ipsecCaCert = profile.ipsecCaCert.trim()
            ipsecServerCert = profile.ipsecServerCert.trim()
            proxy = if (profile.proxyManual && profile.proxyHost.isNotBlank()) {
                ProxyInfo.buildDirectProxy(
                    profile.proxyHost.trim(),
                    profile.proxyPort.trim().toIntOrNull() ?: 0,
                )
            } else {
                null
            }
        }
        if (profile.isAlwaysOn && !vp.isValidLockdownProfile) {
            // AOSP `ConfigDialogFragment.java:178-183`
            throw IllegalStateException(
                "Always-on VPN requires a valid server address, identifier, and credentials",
            )
        }
        if (!LegacyVpnProfileStore.put(Credentials.VPN + vp.key, vp.encode())) {
            throw IllegalStateException("LegacyVpnProfileStore.put returned false")
        }
        if (canManageBuiltInLockdown()) {
            val vm = vpnManager ?: throw IllegalStateException("VpnManager unavailable")
            if (profile.isAlwaysOn) {
                vm.setAlwaysOnVpnPackageForUser(myUserId(), null, false, null)
                if (!LegacyVpnProfileStore.put(Credentials.LOCKDOWN_VPN, vp.key.toByteArray())) {
                    throw IllegalStateException("LegacyVpnProfileStore.put(LOCKDOWN_VPN) returned false")
                }
                if (!vm.updateLockdownVpn()) {
                    throw IllegalStateException("VpnManager.updateLockdownVpn returned false")
                }
            } else {
                val currentLock = LegacyVpnProfileStore.get(Credentials.LOCKDOWN_VPN)?.let { String(it) }
                if (currentLock == vp.key) {
                    LegacyVpnProfileStore.remove(Credentials.LOCKDOWN_VPN)
                    if (!vm.updateLockdownVpn()) {
                        throw IllegalStateException("VpnManager.updateLockdownVpn returned false")
                    }
                }
            }
        } else if (profile.isAlwaysOn) {
            throw IllegalStateException("Always-on VPN for built-in profiles requires system user")
        }
        if (connectNow && !profile.isAlwaysOn) {
            val vm = vpnManager ?: throw IllegalStateException("VpnManager unavailable")
            vm.startLegacyVpn(vp)
        }
    }

    override fun deleteVpnProfile(key: String) {
        val active = runCatching { vpnManager?.getLegacyVpnInfo(myUserId()) }.getOrNull()
        if (active != null && active.key == key) {
            disconnectVpnProfile()
        }
        LegacyVpnProfileStore.remove(Credentials.VPN + key)
        if (canManageBuiltInLockdown()) {
            val currentLock = LegacyVpnProfileStore.get(Credentials.LOCKDOWN_VPN)?.let { String(it) }
            if (currentLock == key) {
                LegacyVpnProfileStore.remove(Credentials.LOCKDOWN_VPN)
                vpnManager?.updateLockdownVpn()
            }
        }
    }

    override fun connectVpnProfile(key: String) {
        val vm = vpnManager ?: throw IllegalStateException("VpnManager unavailable")
        val raw = LegacyVpnProfileStore.get(Credentials.VPN + key)
            ?: throw IllegalStateException("VPN profile not found")
        val vp = VpnProfile.decode(key, raw)
            ?: throw IllegalStateException("Invalid VPN profile")
        vm.startLegacyVpn(vp)
    }

    override fun disconnectVpnProfile() {
        val vm = vpnManager ?: throw IllegalStateException("VpnManager unavailable")
        vm.prepareVpn(null, VpnConfig.LEGACY_VPN, myUserId())
    }

    override fun launchVpnApp(packageName: String) {
        val intent = pm.getLaunchIntentForPackage(packageName)
            ?: throw IllegalStateException("No launch activity for $packageName")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    override fun disconnectVpnApp(packageName: String, userId: Int) {
        val vm = vpnManager ?: throw IllegalStateException("VpnManager unavailable")
        vm.setAlwaysOnVpnPackageForUser(userId, null, false, null)
        vm.prepareVpn(packageName, VpnConfig.LEGACY_VPN, userId)
    }

    override fun setVpnAppAlwaysOn(
        packageName: String,
        userId: Int,
        enabled: Boolean,
        lockdown: Boolean,
    ) {
        val vm = vpnManager ?: throw IllegalStateException("VpnManager unavailable")
        if (!vm.setAlwaysOnVpnPackageForUser(
                userId,
                if (enabled) packageName else null,
                enabled && lockdown,
                null,
            )
        ) {
            throw IllegalStateException("VpnManager.setAlwaysOnVpnPackageForUser returned false")
        }
    }

    override fun forgetVpnApp(packageName: String, userId: Int) {
        val vm = vpnManager ?: throw IllegalStateException("VpnManager unavailable")
        vm.setAlwaysOnVpnPackageForUser(userId, null, false, null)
        vm.setVpnPackageAuthorization(packageName, userId, VpnManager.TYPE_VPN_NONE)
        vm.prepareVpn(packageName, VpnConfig.LEGACY_VPN, userId)
    }

    // ==================== Private DNS ====================

    /** AOSP `PrivateDnsPreferenceController.java` & `PrivateDnsModeDialogPreference.java`. */
    override fun loadPrivateDns(): PrivateDnsUi {
        val mode = NetworkSettingsLogic.parsePrivateDnsMode(
            raw = Settings.Global.getString(cr, "private_dns_mode"),
            defaultRaw = Settings.Global.getString(cr, "private_dns_default_mode"),
        )
        val hostname = Settings.Global.getString(cr, "private_dns_specifier").orEmpty()
        val validated = runCatching {
            val active = connectivityManager?.activeNetwork
            val lp = if (active != null) connectivityManager?.getLinkProperties(active) else null
            !lp?.validatedPrivateDnsServers.isNullOrEmpty()
        }.getOrDefault(false)
        val isAdmin = runCatching { userManager?.isAdminUser == true }.getOrDefault(true)
        val disallowed = runCatching {
            userManager?.hasUserRestriction(UserManager.DISALLOW_CONFIG_PRIVATE_DNS) == true
        }.getOrDefault(false)
        return PrivateDnsUi(
            mode = mode,
            hostname = hostname,
            validatedServersPresent = validated,
            isAdminUser = isAdmin,
            disallowedByAdmin = disallowed,
        )
    }

    override fun savePrivateDns(mode: NetworkSettingsLogic.PrivateDnsMode, hostname: String) {
        if (mode == NetworkSettingsLogic.PrivateDnsMode.PROVIDER_HOSTNAME) {
            Settings.Global.putString(cr, "private_dns_specifier", hostname.trim())
        }
        Settings.Global.putString(cr, "private_dns_mode", mode.globalValue)
    }

    // ==================== Data Saver ====================

    /** AOSP `DataSaverSummary.kt` & `DataSaverBackend.java` & `UnrestrictedDataAccess.java`. */
    override fun loadDataSaver(): DataSaverUi {
        val npm = NetworkPolicyManager.from(context)
        val enabled = runCatching { npm.restrictBackground }.getOrDefault(false)
        val hasMobile = runCatching {
            telephonyManager?.isDataCapable == true
        }.getOrDefault(true)
        val allowedUids = runCatching {
            npm.getUidsWithPolicy(NetworkPolicyManager.POLICY_ALLOW_METERED_BACKGROUND).toSet()
        }.getOrDefault(emptySet())
        val userAppCount = runCatching {
            pm.getInstalledApplications(0).count { app ->
                val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                !isSystem && app.uid in allowedUids
            }
        }.getOrDefault(0)
        return DataSaverUi(
            enabled = enabled,
            hasMobileData = hasMobile,
            unrestrictedUserAppCount = userAppCount,
        )
    }

    override fun setDataSaverEnabled(enabled: Boolean) {
        NetworkPolicyManager.from(context).restrictBackground = enabled
    }

    override fun loadUnrestrictedDataApps(): List<DataSaverAppEntryUi> {
        val npm = NetworkPolicyManager.from(context)
        val allowedUids = runCatching {
            npm.getUidsWithPolicy(NetworkPolicyManager.POLICY_ALLOW_METERED_BACKGROUND).toSet()
        }.getOrDefault(emptySet())
        val rejectedUids = runCatching {
            npm.getUidsWithPolicy(NetworkPolicyManager.POLICY_REJECT_METERED_BACKGROUND).toSet()
        }.getOrDefault(emptySet())
        val immutablePkgs = runCatching {
            context.getSystemService(SystemConfigManager::class.java)
                ?.immutableBackgroundAndDataSaverPackages.orEmpty()
        }.getOrDefault(emptySet())
        val apps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        return apps.filter { UserHandle.isApp(it.uid) && it.enabled }
            .map { app ->
                val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                val isImmutable = app.packageName in immutablePkgs
                DataSaverAppEntryUi(
                    packageName = app.packageName,
                    uid = app.uid,
                    label = runCatching { app.loadLabel(pm).toString() }.getOrDefault(app.packageName),
                    isSystem = isSystem,
                    unrestrictedAllowed = isImmutable || (app.uid in allowedUids),
                    backgroundRestricted = !isImmutable && (app.uid in rejectedUids),
                    immutable = isImmutable,
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    override fun setAppUnrestrictedData(uid: Int, allow: Boolean) {
        val policy = if (allow) {
            NetworkPolicyManager.POLICY_ALLOW_METERED_BACKGROUND
        } else {
            NetworkPolicyManager.POLICY_NONE
        }
        NetworkPolicyManager.from(context).setUidPolicy(uid, policy)
    }

    // ==================== Mobile Network, SIMs & APNs ====================

    /** AOSP `NetworkCellularGroupProvider.kt`, `MobileNetworkSettings.java`, `Enable2gPreferenceController.java`. */
    override fun loadMobileSims(): MobileSimsUi {
        val sm = subscriptionManager
        val rawSubs = runCatching {
            sm?.availableSubscriptionInfoList.orEmpty().ifEmpty {
                sm?.activeSubscriptionInfoList.orEmpty()
            }
        }.getOrDefault(emptyList())
        val activeIds = runCatching {
            sm?.activeSubscriptionInfoList.orEmpty().map { it.subscriptionId }.toSet()
        }.getOrDefault(emptySet())
        val canDisablePsim = runCatching { sm?.canDisablePhysicalSubscription() == true }.getOrDefault(false)
        val airplaneOn = Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON, 0) == 1

        val subs = rawSubs.map { sub ->
            val subId = sub.subscriptionId
            val isActive = subId in activeIds
            val isEnabled = runCatching { sm?.isSubscriptionEnabled(subId) == true }.getOrDefault(isActive)
            val subTm = telephonyManager?.createForSubscriptionId(subId)
            val dataOn = runCatching {
                subTm?.isDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER) == true
            }.getOrDefault(false)
            val roamingOn = runCatching { subTm?.isDataRoamingEnabled == true }.getOrDefault(false)
            val userRaf = runCatching {
                subTm?.getAllowedNetworkTypesForReason(TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER)
            }.getOrNull() ?: NetworkSettingsLogic.PreferredNetworkOption.MODE_5G.rafBitmask
            val supportedRaf = runCatching { subTm?.supportedRadioAccessFamily }.getOrNull()
                ?: NetworkSettingsLogic.PreferredNetworkOption.MODE_5G.rafBitmask
            val carrierRaf = runCatching {
                subTm?.getAllowedNetworkTypesForReason(TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_CARRIER)
            }.getOrNull() ?: supportedRaf
            val enable2gRaf = runCatching {
                subTm?.getAllowedNetworkTypesForReason(TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G)
            }.getOrNull() ?: supportedRaf
            val supportsBitmask = runCatching {
                subTm?.isRadioInterfaceCapabilitySupported(
                    TelephonyManager.CAPABILITY_USES_ALLOWED_NETWORK_TYPES_BITMASK,
                ) == true
            }.getOrDefault(false)
            val supports2g = supportsBitmask && (supportedRaf and NetworkSettingsLogic.BITMASK_2G) != 0L
            val protect2g = NetworkSettingsLogic.is2gProtectionEnabled(enable2gRaf)

            val ims = runCatching { ImsMmTelManager.createForSubscriptionId(subId) }.getOrNull()
            val volteOn = runCatching { ims?.isAdvancedCallingSettingEnabled == true }.getOrDefault(false)
            val supportsVolte = ims != null && isActive
            val wfcOn = runCatching { ims?.isVoWiFiSettingEnabled == true }.getOrDefault(false)
            val wfcMode = runCatching { ims?.voWiFiModeSetting }.getOrNull()
                ?: NetworkSettingsLogic.WFC_MODE_WIFI_PREFERRED
            val inCall = runCatching {
                subTm?.callStateForSubscription != TelephonyManager.CALL_STATE_IDLE
            }.getOrDefault(false)

            val number = runCatching {
                sm?.getPhoneNumber(subId)?.takeIf { it.isNotBlank() }
            }.getOrNull() ?: sub.number.orEmpty()

            SimSubscriptionUi(
                subId = subId,
                slotIndex = sub.simSlotIndex,
                displayName = sub.displayName?.toString()?.takeIf { it.isNotBlank() }
                    ?: sub.carrierName?.toString()?.takeIf { it.isNotBlank() }
                    ?: "SIM ${sub.simSlotIndex + 1}",
                carrierName = sub.carrierName?.toString().orEmpty(),
                number = number,
                isEmbedded = sub.isEmbedded,
                isActive = isActive,
                isEnabled = isEnabled,
                iconTint = sub.iconTint,
                canDisablePhysical = canDisablePsim && !sub.isEmbedded,
                mobileDataEnabled = dataOn,
                roamingEnabled = roamingOn,
                preferredNetworkOption = NetworkSettingsLogic.preferredNetworkOptionFromBitmask(userRaf),
                supportedNetworkOptions = NetworkSettingsLogic.availablePreferredNetworkOptions(
                    supportedRaf = supportedRaf,
                    carrierAllowedRaf = carrierRaf,
                    allow2gInPicker = !protect2g,
                ),
                supports2gProtection = supports2g,
                protect2gEnabled = protect2g,
                supportsVolte = supportsVolte,
                volteEnabled = volteOn,
                supportsWifiCalling = supportsVolte,
                wifiCallingEnabled = wfcOn,
                wifiCallingMode = wfcMode,
                inCallOrAirplane = inCall || airplaneOn,
            )
        }.sortedWith(compareBy<SimSubscriptionUi> { it.slotIndex }.thenBy { it.subId })

        val hasEsimManager = pm.resolveActivity(
            Intent(EuiccManager.ACTION_MANAGE_EMBEDDED_SUBSCRIPTIONS),
            0,
        ) != null
        return MobileSimsUi(
            subscriptions = subs,
            defaultDataSubId = SubscriptionManager.getDefaultDataSubscriptionId(),
            defaultVoiceSubId = SubscriptionManager.getDefaultVoiceSubscriptionId(),
            defaultSmsSubId = SubscriptionManager.getDefaultSmsSubscriptionId(),
            smsAskEveryTimeSupported = runCatching {
                context.resources.getBoolean(com.android.internal.R.bool.config_sms_ask_every_time_support)
            }.getOrDefault(false),
            hasEsimManager = hasEsimManager,
        )
    }

    override fun setDefaultDataSubId(subId: Int) {
        val sm = subscriptionManager ?: throw IllegalStateException("SubscriptionManager unavailable")
        sm.setDefaultDataSubId(subId)
        telephonyManager?.createForSubscriptionId(subId)
            ?.setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER, true)
    }

    override fun setDefaultVoiceSubId(subId: Int) {
        val sm = subscriptionManager ?: throw IllegalStateException("SubscriptionManager unavailable")
        sm.setDefaultVoiceSubscriptionId(subId)
    }

    override fun setDefaultSmsSubId(subId: Int) {
        val sm = subscriptionManager ?: throw IllegalStateException("SubscriptionManager unavailable")
        sm.setDefaultSmsSubId(subId)
    }

    override fun setSimEnabled(subId: Int, enabled: Boolean) {
        val sm = subscriptionManager ?: throw IllegalStateException("SubscriptionManager unavailable")
        sm.setUiccApplicationsEnabled(subId, enabled)
    }

    override fun updateSimNameAndColor(subId: Int, displayName: String, iconTint: Int) {
        val sm = subscriptionManager ?: throw IllegalStateException("SubscriptionManager unavailable")
        sm.setDisplayName(displayName.trim(), subId, SubscriptionManager.NAME_SOURCE_USER_INPUT)
        sm.setIconTint(iconTint, subId)
    }

    override fun setSimMobileData(subId: Int, enabled: Boolean) {
        val tm = telephonyManager ?: throw IllegalStateException("TelephonyManager unavailable")
        tm.createForSubscriptionId(subId)
            .setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER, enabled)
        // AOSP MobileNetworkUtils.java:279-293 disables other active SIMs when enabling on one SIM.
        if (enabled) {
            subscriptionManager?.activeSubscriptionInfoList.orEmpty()
                .filter { it.subscriptionId != subId && !it.isOpportunistic }
                .forEach { other ->
                    tm.createForSubscriptionId(other.subscriptionId)
                        .setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER, false)
                }
        }
    }

    override fun setSimRoaming(subId: Int, enabled: Boolean) {
        val tm = telephonyManager ?: throw IllegalStateException("TelephonyManager unavailable")
        tm.createForSubscriptionId(subId).isDataRoamingEnabled = enabled
    }

    override fun setSimPreferredNetwork(
        subId: Int,
        option: NetworkSettingsLogic.PreferredNetworkOption,
    ) {
        val tm = telephonyManager ?: throw IllegalStateException("TelephonyManager unavailable")
        tm.createForSubscriptionId(subId).setAllowedNetworkTypesForReason(
            TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER,
            option.rafBitmask,
        )
    }

    override fun setSim2gProtection(subId: Int, enableProtection: Boolean) {
        val tm = telephonyManager?.createForSubscriptionId(subId)
            ?: throw IllegalStateException("TelephonyManager unavailable")
        val current = tm.getAllowedNetworkTypesForReason(
            TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G,
        )
        val updated = NetworkSettingsLogic.apply2gProtectionToggle(current, enableProtection)
        tm.setAllowedNetworkTypesForReason(
            TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G,
            updated,
        )
    }

    override fun setSimVolte(subId: Int, enabled: Boolean) {
        ImsMmTelManager.createForSubscriptionId(subId).isAdvancedCallingSettingEnabled = enabled
    }

    override fun setSimWifiCalling(subId: Int, enabled: Boolean, mode: Int) {
        val ims = ImsMmTelManager.createForSubscriptionId(subId)
        ims.isVoWiFiSettingEnabled = enabled
        ims.voWiFiModeSetting = mode
    }

    /** AOSP `ApnSettings.java:67-407` & `ApnRepository.kt:31-206`. */
    override fun loadApns(subId: Int): List<ApnEntryUi> {
        val preferredId = runCatching {
            val prefUri = Uri.withAppendedPath(Telephony.Carriers.PREFERRED_APN_URI, subId.toString())
            cr.query(prefUri, arrayOf(Telephony.Carriers._ID), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else -1L
            } ?: -1L
        }.getOrDefault(-1L)

        val simApnUri = Uri.withAppendedPath(Telephony.Carriers.SIM_APN_URI, subId.toString())
        val projection = arrayOf(
            Telephony.Carriers._ID,
            Telephony.Carriers.NAME,
            Telephony.Carriers.APN,
            Telephony.Carriers.TYPE,
            Telephony.Carriers.PROXY,
            Telephony.Carriers.PORT,
            Telephony.Carriers.USER,
            Telephony.Carriers.PASSWORD,
            Telephony.Carriers.SERVER,
            Telephony.Carriers.MMSC,
            Telephony.Carriers.MMSPROXY,
            Telephony.Carriers.MMSPORT,
            Telephony.Carriers.AUTH_TYPE,
            Telephony.Carriers.PROTOCOL,
            Telephony.Carriers.ROAMING_PROTOCOL,
            Telephony.Carriers.CARRIER_ENABLED,
        )
        val selection = "NOT (type='ia' AND (apn=\"\" OR apn IS NULL)) AND user_visible!=0 AND NOT (type='emergency')"
        val result = mutableListOf<ApnEntryUi>()
        cr.query(simApnUri, projection, selection, null, Telephony.Carriers.DEFAULT_SORT_ORDER)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                result.add(
                    ApnEntryUi(
                        id = id,
                        name = c.getString(1).orEmpty(),
                        apn = c.getString(2).orEmpty(),
                        type = c.getString(3).orEmpty(),
                        selected = id == preferredId,
                        editable = true,
                        proxy = c.getString(4).orEmpty(),
                        port = c.getString(5).orEmpty(),
                        user = c.getString(6).orEmpty(),
                        password = c.getString(7).orEmpty(),
                        server = c.getString(8).orEmpty(),
                        mmsc = c.getString(9).orEmpty(),
                        mmsProxy = c.getString(10).orEmpty(),
                        mmsPort = c.getString(11).orEmpty(),
                        authType = c.getInt(12),
                        protocol = c.getString(13)?.takeIf { it.isNotBlank() } ?: "IPV4V6",
                        roamingProtocol = c.getString(14)?.takeIf { it.isNotBlank() } ?: "IPV4V6",
                        carrierEnabled = c.getInt(15) != 0,
                    ),
                )
            }
        }
        return result
    }

    override fun selectPreferredApn(subId: Int, apnId: Long) {
        val prefUri = Uri.withAppendedPath(Telephony.Carriers.PREFERRED_APN_URI, subId.toString())
        val values = ContentValues().apply { put("apn_id", apnId) }
        cr.update(prefUri, values, null, null)
    }

    override fun saveApn(subId: Int, entry: ApnEntryUi) {
        val values = ContentValues().apply {
            put(Telephony.Carriers.NAME, entry.name.trim())
            put(Telephony.Carriers.APN, entry.apn.trim())
            put(Telephony.Carriers.PROXY, entry.proxy.trim())
            put(Telephony.Carriers.PORT, entry.port.trim())
            put(Telephony.Carriers.USER, entry.user.trim())
            put(Telephony.Carriers.PASSWORD, entry.password)
            put(Telephony.Carriers.SERVER, entry.server.trim())
            put(Telephony.Carriers.MMSC, entry.mmsc.trim())
            put(Telephony.Carriers.MMSPROXY, entry.mmsProxy.trim())
            put(Telephony.Carriers.MMSPORT, entry.mmsPort.trim())
            put(Telephony.Carriers.AUTH_TYPE, entry.authType)
            put(Telephony.Carriers.TYPE, entry.type.trim())
            put(Telephony.Carriers.PROTOCOL, entry.protocol)
            put(Telephony.Carriers.ROAMING_PROTOCOL, entry.roamingProtocol)
            put(Telephony.Carriers.CARRIER_ENABLED, if (entry.carrierEnabled) 1 else 0)
            put(Telephony.Carriers.EDITED_STATUS, Telephony.Carriers.USER_EDITED)
        }
        if (entry.id >= 0L) {
            val uri = ContentUris.withAppendedId(Telephony.Carriers.CONTENT_URI, entry.id)
            cr.update(uri, values, null, null)
        } else {
            val subTm = telephonyManager?.createForSubscriptionId(subId)
            val carrierId = subTm?.simSpecificCarrierId ?: TelephonyManager.UNKNOWN_CARRIER_ID
            if (carrierId != TelephonyManager.UNKNOWN_CARRIER_ID) {
                values.put(Telephony.Carriers.CARRIER_ID, carrierId)
            }
            val numeric = subTm?.simOperator.orEmpty()
            if (numeric.length >= 5) {
                values.put(Telephony.Carriers.NUMERIC, numeric)
                values.put(Telephony.Carriers.MCC, numeric.substring(0, 3))
                values.put(Telephony.Carriers.MNC, numeric.substring(3))
            }
            cr.insert(Telephony.Carriers.CONTENT_URI, values)
                ?: throw IllegalStateException("TelephonyProvider insert returned null")
        }
    }

    override fun deleteApn(subId: Int, apnId: Long) {
        val uri = ContentUris.withAppendedId(Telephony.Carriers.CONTENT_URI, apnId)
        cr.delete(uri, null, null)
    }

    override fun resetApnsToDefault(subId: Int) {
        val uri = Uri.parse("content://telephony/carriers/restore/subId/$subId")
        cr.delete(uri, null, null)
    }

    // ==================== Cast (Wireless Display) ====================

    /** AOSP `WifiDisplaySettings.java:83-595`. */
    override fun loadCast(): CastUi {
        val supported = displayManager != null &&
            pm.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT) &&
            context.getSystemService(Context.WIFI_P2P_SERVICE) != null
        if (!supported) return CastUi(supported = false)
        val wfdOn = Settings.Global.getInt(cr, Settings.Global.WIFI_DISPLAY_ON, 0) != 0
        val status = runCatching { displayManager?.wifiDisplayStatus }.getOrNull()
        val active: WifiDisplay? = status?.activeDisplay
        val activeState = status?.activeDisplayState ?: 0
        val devices = LinkedHashMap<String, CastDeviceUi>()
        status?.displays.orEmpty().forEach { d ->
            val isActive = active != null && active.deviceAddress == d.deviceAddress
            val connected = isActive && activeState == 2 // DISPLAY_STATE_CONNECTED
            val connecting = isActive && activeState == 1 // DISPLAY_STATE_CONNECTING
            val statusText = when {
                connected -> "Connected"
                connecting -> "Connecting…"
                d.isAvailable -> "Available"
                d.isRemembered -> "Saved"
                else -> "Unavailable"
            }
            devices[d.deviceAddress] = CastDeviceUi(
                address = d.deviceAddress,
                name = d.friendlyDisplayName,
                status = statusText,
                connected = connected,
                connecting = connecting,
                remembered = d.isRemembered,
                available = d.isAvailable,
            )
        }
        // Also include MediaRouter remote display routes not already listed
        runCatching {
            val router = mediaRouter
            if (router != null) {
                for (i in 0 until router.routeCount) {
                    val route = router.getRouteAt(i)
                    if (!route.matchesTypes(MediaRouter.ROUTE_TYPE_REMOTE_DISPLAY)) continue
                    val addr = route.deviceAddress ?: route.name?.toString() ?: continue
                    if (addr in devices) continue
                    devices[addr] = CastDeviceUi(
                        address = addr,
                        name = route.name?.toString() ?: addr,
                        status = route.status?.toString()?.takeIf { it.isNotBlank() }
                            ?: if (route.isSelected) "Connected" else "Available",
                        connected = route.isSelected && !route.isConnecting,
                        connecting = route.isConnecting,
                        remembered = false,
                        available = route.isEnabled,
                        isMediaRouterRoute = true,
                    )
                }
            }
        }
        return CastUi(
            supported = true,
            wirelessDisplayEnabled = wfdOn,
            scanning = status?.scanState == 1, // SCAN_STATE_SCANNING
            devices = devices.values.sortedWith(
                compareByDescending<CastDeviceUi> { it.connected }
                    .thenByDescending { it.connecting }
                    .thenByDescending { it.available }
                    .thenBy { it.name.lowercase() },
            ),
        )
    }

    override fun setWirelessDisplayEnabled(enabled: Boolean) {
        Settings.Global.putInt(cr, Settings.Global.WIFI_DISPLAY_ON, if (enabled) 1 else 0)
        if (enabled) {
            runCatching { displayManager?.startWifiDisplayScan() }
        } else {
            runCatching { displayManager?.stopWifiDisplayScan() }
        }
    }

    override fun startWifiDisplayScan() {
        val dm = displayManager ?: throw IllegalStateException("DisplayManager unavailable")
        dm.startWifiDisplayScan()
    }

    override fun connectWifiDisplay(address: String) {
        val dm = displayManager ?: throw IllegalStateException("DisplayManager unavailable")
        dm.connectWifiDisplay(address)
    }

    override fun disconnectWifiDisplay() {
        val dm = displayManager ?: throw IllegalStateException("DisplayManager unavailable")
        dm.disconnectWifiDisplay()
    }

    override fun renameWifiDisplay(address: String, alias: String) {
        val dm = displayManager ?: throw IllegalStateException("DisplayManager unavailable")
        dm.renameWifiDisplay(address, alias.trim().ifEmpty { null })
    }

    override fun forgetWifiDisplay(address: String) {
        val dm = displayManager ?: throw IllegalStateException("DisplayManager unavailable")
        dm.forgetWifiDisplay(address)
    }

    // ==================== Printing ====================

    /** AOSP `PrintSettingsFragment.java`, `PrintServiceSettingsFragment.java`, `UserState.java:1055-1105`. */
    override fun loadPrinting(): PrintingUi {
        val supported = pm.hasSystemFeature(PackageManager.FEATURE_PRINTING)
        val disallowed = runCatching {
            userManager?.hasUserRestriction(UserManager.DISALLOW_PRINTING) == true
        }.getOrDefault(false)
        if (!supported || disallowed) {
            return PrintingUi(supported = supported, disallowedByAdmin = disallowed)
        }
        val globalPm = printManager?.getGlobalPrintManagerForUser(myUserId())
            ?: return PrintingUi(supported = true)
        val jobs = runCatching {
            globalPm.printJobs.map { job ->
                val info = job.info
                val state = info.state
                PrintJobItemUi(
                    id = info.id?.flattenToString().orEmpty(),
                    label = info.label?.takeIf { it.isNotBlank() } ?: "Print job",
                    state = state,
                    stateLabel = NetworkSettingsLogic.printJobStateLabel(state),
                    printerName = info.printerName.orEmpty(),
                    canCancel = state == PrintJobInfo.STATE_QUEUED ||
                        state == PrintJobInfo.STATE_STARTED ||
                        state == PrintJobInfo.STATE_BLOCKED ||
                        state == PrintJobInfo.STATE_FAILED,
                    canRestart = state == PrintJobInfo.STATE_FAILED,
                )
            }
        }.getOrDefault(emptyList())

        val services = runCatching {
            globalPm.getPrintServices(PrintManager.ALL_SERVICES).orEmpty().map { svc ->
                val comp = svc.componentName.flattenToShortString()
                val label = runCatching {
                    svc.resolveInfo.loadLabel(pm).toString()
                }.getOrDefault(svc.componentName.packageName)
                PrintServiceItemUi(
                    componentName = comp,
                    label = label,
                    enabled = svc.isEnabled,
                    settingsActivityName = svc.settingsActivityName?.takeIf { it.isNotBlank() },
                    addPrintersActivityName = svc.addPrintersActivityName?.takeIf { it.isNotBlank() },
                )
            }.sortedBy { it.label.lowercase() }
        }.getOrDefault(emptyList())

        return PrintingUi(
            supported = true,
            disallowedByAdmin = false,
            jobs = jobs,
            services = services,
        )
    }

    /**
     * Writes `Settings.Secure.DISABLED_PRINT_SERVICES` (colon-separated flattened `ComponentName`s).
     * `PrintManagerService.java:853-869` actively observes this setting and immediately updates
     * `UserState` (`UserState.java:1055-1105`), avoiding `setPrintServiceEnabled()`'s `SYSTEM_UID` check.
     */
    override fun setPrintServiceEnabled(componentName: String, enabled: Boolean) {
        val userId = myUserId()
        val parsed = ComponentName.unflattenFromString(componentName)
            ?: throw IllegalArgumentException("Invalid print service component: $componentName")
        val shortName = parsed.flattenToShortString()
        val fullName = parsed.flattenToString()
        val currentRaw = Settings.Secure.getStringForUser(
            cr,
            Settings.Secure.DISABLED_PRINT_SERVICES,
            userId,
        )
        // Normalize both short and full forms so toggling always clears/adds cleanly.
        val cleaned = NetworkSettingsLogic.parseDisabledPrintServices(currentRaw)
            .filterNot { it == shortName || it == fullName }
            .toMutableList()
        if (!enabled) {
            cleaned.add(shortName)
        }
        val encoded = NetworkSettingsLogic.encodeDisabledPrintServices(cleaned)
        Settings.Secure.putStringForUser(
            cr,
            Settings.Secure.DISABLED_PRINT_SERVICES,
            encoded,
            userId,
        )
    }

    override fun cancelPrintJob(jobId: String) {
        val globalPm = printManager?.getGlobalPrintManagerForUser(myUserId())
            ?: throw IllegalStateException("PrintManager unavailable")
        val id = PrintJobId.unflattenFromString(jobId)
            ?: throw IllegalArgumentException("Invalid print job id")
        val job = globalPm.getPrintJob(id) ?: throw IllegalStateException("Print job not found")
        job.cancel()
    }

    override fun restartPrintJob(jobId: String) {
        val globalPm = printManager?.getGlobalPrintManagerForUser(myUserId())
            ?: throw IllegalStateException("PrintManager unavailable")
        val id = PrintJobId.unflattenFromString(jobId)
            ?: throw IllegalArgumentException("Invalid print job id")
        val job = globalPm.getPrintJob(id) ?: throw IllegalStateException("Print job not found")
        job.restart()
    }

    override fun loadDiscoveredPrinters(componentName: String): List<DiscoveredPrinterUi> {
        val globalPm = printManager?.getGlobalPrintManagerForUser(myUserId()) ?: return emptyList()
        val targetComp = ComponentName.unflattenFromString(componentName) ?: return emptyList()
        var session: PrinterDiscoverySession? = null
        return try {
            session = globalPm.createPrinterDiscoverySession()
            val latch = CountDownLatch(1)
            session.setOnPrintersChangeListener { latch.countDown() }
            session.startPrinterDiscovery(null)
            latch.await(250, TimeUnit.MILLISECONDS)
            session.printers
                .filter { it.id.serviceName == targetComp }
                .map { printer ->
                    DiscoveredPrinterUi(
                        id = printer.id.localId,
                        name = printer.name,
                        description = printer.description.orEmpty(),
                        status = printer.status,
                    )
                }
                .sortedBy { it.name.lowercase() }
        } catch (e: Throwable) {
            Log.w(TAG, "Printer discovery failed for $componentName", e)
            emptyList()
        } finally {
            runCatching {
                session?.stopPrinterDiscovery()
                session?.destroy()
            }
        }
    }

    override fun launchPrintServiceActivity(componentName: String, activityClassName: String) {
        val comp = ComponentName.unflattenFromString(componentName)
            ?: throw IllegalArgumentException("Invalid print service component: $componentName")
        val intent = Intent(Intent.ACTION_MAIN)
            .setComponent(ComponentName(comp.packageName, activityClassName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    // ==================== NFC ====================

    /** AOSP `NfcAndPaymentFragment.java`, `SecureNfcPreferenceController.java`, `DefaultPaymentSettingsPreferenceController.java`. */
    override fun loadNfc(): NfcUi {
        val adapter = runCatching { NfcAdapter.getDefaultAdapter(context) }.getOrNull()
            ?: return NfcUi(supported = false)
        val enabled = runCatching { adapter.isEnabled }.getOrDefault(false)
        val disallowed = runCatching {
            userManager?.hasUserRestriction(UserManager.DISALLOW_CHANGE_NEAR_FIELD_COMMUNICATION_RADIO) == true
        }.getOrDefault(false)
        val satOn = Settings.Global.getInt(cr, "satellite_mode_enabled", 0) == 1 &&
            Settings.Global.getString(cr, "satellite_mode_radios").orEmpty().contains("nfc")
        val secureSupported = runCatching { adapter.isSecureNfcSupported }.getOrDefault(false)
        val secureEnabled = if (secureSupported) {
            runCatching { adapter.isSecureNfcEnabled }.getOrDefault(false)
        } else {
            false
        }

        val usesWalletRole = runCatching {
            roleManager?.isRoleAvailable(RoleManager.ROLE_WALLET) == true
        }.getOrDefault(false)

        var defaultPaymentLabel: String? = null
        var hasPaymentApps = false
        val legacyServices = mutableListOf<PaymentServiceItemUi>()

        if (usesWalletRole) {
            val holders = runCatching {
                roleManager?.getRoleHolders(RoleManager.ROLE_WALLET).orEmpty()
            }.getOrDefault(emptyList())
            val holderPkg = holders.firstOrNull()
            if (holderPkg != null) {
                hasPaymentApps = true
                defaultPaymentLabel = runCatching {
                    val ai = pm.getApplicationInfo(holderPkg, 0)
                    pm.getApplicationLabel(ai).toString()
                }.getOrDefault(holderPkg)
            } else {
                // Check if any payment HCE apps exist even when no holder selected yet
                hasPaymentApps = runCatching {
                    CardEmulation.getInstance(adapter)
                        .getServices(CardEmulation.CATEGORY_PAYMENT, myUserId()).isNotEmpty()
                }.getOrDefault(false)
            }
        } else {
            val ce = runCatching { CardEmulation.getInstance(adapter) }.getOrNull()
            val services = runCatching {
                ce?.getServices(CardEmulation.CATEGORY_PAYMENT, myUserId()).orEmpty()
            }.getOrDefault(emptyList())
            hasPaymentApps = services.isNotEmpty()
            val currentDefault = Settings.Secure.getStringForUser(
                cr,
                Settings.Secure.NFC_PAYMENT_DEFAULT_COMPONENT,
                myUserId(),
            )
            services.forEach { svc ->
                val comp = svc.component.flattenToString()
                val label = runCatching { svc.loadLabel(pm).toString() }
                    .getOrDefault(svc.component.packageName)
                val selected = comp == currentDefault ||
                    svc.component.flattenToShortString() == currentDefault
                if (selected) defaultPaymentLabel = label
                legacyServices.add(
                    PaymentServiceItemUi(
                        componentName = comp,
                        label = label,
                        description = svc.description.orEmpty(),
                        selected = selected,
                    ),
                )
            }
        }

        return NfcUi(
            supported = true,
            enabled = enabled,
            disallowedByAdmin = disallowed,
            satelliteDisabled = satOn,
            secureNfcSupported = secureSupported,
            secureNfcEnabled = secureEnabled,
            usesWalletRole = usesWalletRole,
            defaultPaymentLabel = defaultPaymentLabel,
            hasPaymentApps = hasPaymentApps,
            legacyPaymentServices = legacyServices,
        )
    }

    override fun setNfcEnabled(enabled: Boolean) {
        val adapter = NfcAdapter.getDefaultAdapter(context)
            ?: throw IllegalStateException("NFC adapter unavailable")
        val ok = if (enabled) adapter.enable() else adapter.disable()
        if (!ok) throw IllegalStateException("NfcAdapter.${if (enabled) "enable" else "disable"} returned false")
    }

    override fun setSecureNfcEnabled(enabled: Boolean) {
        val adapter = NfcAdapter.getDefaultAdapter(context)
            ?: throw IllegalStateException("NFC adapter unavailable")
        if (!adapter.enableSecureNfc(enabled)) {
            throw IllegalStateException("NfcAdapter.enableSecureNfc($enabled) returned false")
        }
    }

    override fun launchWalletRolePicker() {
        val permController = pm.permissionControllerPackageName
        val intent = Intent(CardEmulation.ACTION_CHANGE_DEFAULT)
            .apply { if (!permController.isNullOrBlank()) setPackage(permController) }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    override fun setLegacyPaymentService(componentName: String) {
        Settings.Secure.putStringForUser(
            cr,
            Settings.Secure.NFC_PAYMENT_DEFAULT_COMPONENT,
            componentName,
            myUserId(),
        )
    }

    companion object {
        private const val TAG = "AndroidNetworkBridge"
    }
}

/**
 * Typed-result wrapper around [NetworkPlatformBridge]: every mutation catches exceptions,
 * logs the real cause, and returns [SettingsActionResult] so the UI always displays failures
 * via `SettingsActionErrorHost` and re-reads real OS state.
 */
class NetworkBackendRepository(
    val bridge: NetworkPlatformBridge,
) {
    private fun runOp(actionLabel: String, opName: String, block: () -> Unit): SettingsActionResult =
        try {
            block()
            SettingsActionResult.Ok
        } catch (e: Throwable) {
            Log.e(TAG, "$opName failed", e)
            SettingsActionResult.failed(actionLabel, e)
        }

    // --- Wi-Fi ---
    fun getWifiCapabilities(): WifiCapabilitiesUi =
        runCatching { bridge.getWifiCapabilities() }.getOrDefault(WifiCapabilitiesUi())

    fun loadSavedWifiNetworks(): List<WifiSavedNetworkUi> =
        runCatching { bridge.loadSavedWifiNetworks() }.getOrDefault(emptyList())

    fun loadWifiNetworkDetail(ssid: String, networkId: Int?): WifiNetworkDetailUi =
        bridge.loadWifiNetworkDetail(ssid, networkId)

    fun saveOrConnectWifi(draft: WifiAddEditDraft, connectNow: Boolean): SettingsActionResult {
        val err = NetworkSettingsLogic.validateWifiAddEdit(
            ssid = draft.ssid,
            security = draft.security,
            password = draft.password,
            passwordOptionalOnEdit = draft.editNetworkId != null,
            staticIp = draft.staticIp,
            ipAddress = draft.ipAddress,
            gateway = draft.gateway,
            prefixLength = draft.prefixLength,
            dns1 = draft.dns1,
            dns2 = draft.dns2,
            proxyMode = draft.proxyMode,
            proxyHost = draft.proxyHost,
            proxyPort = draft.proxyPort,
            proxyPacUrl = draft.proxyPacUrl,
            eapMethod = draft.eapMethod,
            eapCaCertMode = draft.eapCaCertMode,
            eapDomain = draft.eapDomain,
            eapUserCert = draft.eapUserCert,
        )
        if (err != null) return SettingsActionResult.failed("Couldn’t save Wi-Fi network", detail = err)
        return runOp("Couldn’t save Wi-Fi network", "saveOrConnectWifi(${draft.ssid})") {
            bridge.saveOrConnectWifi(draft, connectNow)
        }
    }

    fun forgetWifiNetwork(networkId: Int?, ssid: String): SettingsActionResult =
        runOp("Couldn’t forget $ssid", "forgetWifiNetwork($ssid)") {
            bridge.forgetWifiNetwork(networkId, ssid)
        }

    fun disconnectWifi(): SettingsActionResult =
        runOp("Couldn’t disconnect Wi-Fi", "disconnectWifi") { bridge.disconnectWifi() }

    fun connectSavedWifi(networkId: Int): SettingsActionResult =
        runOp("Couldn’t connect to Wi-Fi", "connectSavedWifi($networkId)") {
            bridge.connectSavedWifi(networkId)
        }

    fun setWifiAutoJoin(networkId: Int, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update auto-connect", "setWifiAutoJoin($networkId,$enabled)") {
            bridge.setWifiAutoJoin(networkId, enabled)
        }

    fun setWifiMetered(networkId: Int, meteredOverride: Int): SettingsActionResult =
        runOp("Couldn’t update network usage", "setWifiMetered($networkId,$meteredOverride)") {
            bridge.setWifiMetered(networkId, meteredOverride)
        }

    fun setWifiPrivacy(networkId: Int, macRandomizationSetting: Int): SettingsActionResult =
        runOp("Couldn’t update Wi-Fi privacy", "setWifiPrivacy($networkId,$macRandomizationSetting)") {
            bridge.setWifiPrivacy(networkId, macRandomizationSetting)
        }

    fun setWifiSendDhcpHostname(networkId: Int, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update device name setting", "setWifiSendDhcpHostname($networkId,$enabled)") {
            bridge.setWifiSendDhcpHostname(networkId, enabled)
        }

    fun loadWifiPreferences(): WifiPreferencesUi =
        runCatching { bridge.loadWifiPreferences() }.getOrDefault(WifiPreferencesUi())

    fun setWifiAutoWakeup(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update Wi-Fi auto turn-on", "setWifiAutoWakeup($enabled)") {
            bridge.setWifiAutoWakeup(enabled)
        }

    fun setNotifyOpenNetworks(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update public network notifications", "setNotifyOpenNetworks($enabled)") {
            bridge.setNotifyOpenNetworks(enabled)
        }

    fun setWepAllowed(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update WEP networks setting", "setWepAllowed($enabled)") {
            bridge.setWepAllowed(enabled)
        }

    fun setCellularFallback(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update mobile data fallback", "setCellularFallback($enabled)") {
            bridge.setCellularFallback(enabled)
        }

    fun launchWifiInstallCertificates(): SettingsActionResult =
        runOp("Couldn’t open certificate installer", "launchWifiInstallCertificates") {
            bridge.launchWifiInstallCertificates()
        }

    // --- Hotspot & Tethering ---
    fun loadHotspotTethering(): HotspotTetheringUi =
        runCatching { bridge.loadHotspotTethering() }.getOrDefault(HotspotTetheringUi())

    fun setTetheringEnabled(type: Int, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change tethering", "setTetheringEnabled($type,$enabled)") {
            bridge.setTetheringEnabled(type, enabled)
        }

    fun loadWifiHotspotConfig(): WifiHotspotConfigUi =
        runCatching { bridge.loadWifiHotspotConfig() }.getOrDefault(WifiHotspotConfigUi())

    fun saveWifiHotspotConfig(
        ssid: String,
        securityType: Int,
        passphrase: String,
        bandOption: NetworkSettingsLogic.HotspotBandOption,
        autoShutdown: Boolean,
    ): SettingsActionResult {
        val ssidErr = NetworkSettingsLogic.validateHotspotSsid(ssid)
        if (ssidErr != null) return SettingsActionResult.failed("Couldn’t update hotspot", detail = ssidErr)
        val passErr = NetworkSettingsLogic.validateHotspotPassword(passphrase, securityType)
        if (passErr != null) return SettingsActionResult.failed("Couldn’t update hotspot", detail = passErr)
        return runOp("Couldn’t update Wi-Fi hotspot", "saveWifiHotspotConfig($ssid)") {
            bridge.saveWifiHotspotConfig(ssid, securityType, passphrase, bandOption, autoShutdown)
        }
    }

    // --- VPN ---
    fun loadVpnList(): VpnListUi =
        runCatching { bridge.loadVpnList() }.getOrDefault(VpnListUi())

    fun saveVpnProfile(profile: VpnProfileItemUi, connectNow: Boolean): SettingsActionResult {
        val typeOpt = NetworkSettingsLogic.vpnTypeFromConstant(profile.type)
            ?: return SettingsActionResult.failed(
                "Couldn’t save VPN profile",
                detail = "Legacy VPN types are not supported in Android 17",
            )
        val err = NetworkSettingsLogic.validateVpnProfile(
            name = profile.name,
            type = typeOpt,
            server = profile.server,
            ipsecIdentifier = profile.ipsecIdentifier,
            ipsecSecret = profile.ipsecSecret,
            userCert = profile.ipsecUserCert,
            proxyManual = profile.proxyManual,
            proxyHost = profile.proxyHost,
            proxyPort = profile.proxyPort,
        )
        if (err != null) return SettingsActionResult.failed("Couldn’t save VPN profile", detail = err)
        return runOp("Couldn’t save VPN profile", "saveVpnProfile(${profile.name})") {
            bridge.saveVpnProfile(profile, connectNow)
        }
    }

    fun deleteVpnProfile(key: String): SettingsActionResult =
        runOp("Couldn’t delete VPN profile", "deleteVpnProfile($key)") {
            bridge.deleteVpnProfile(key)
        }

    fun connectVpnProfile(key: String): SettingsActionResult =
        runOp("Couldn’t connect VPN", "connectVpnProfile($key)") {
            bridge.connectVpnProfile(key)
        }

    fun disconnectVpnProfile(): SettingsActionResult =
        runOp("Couldn’t disconnect VPN", "disconnectVpnProfile") {
            bridge.disconnectVpnProfile()
        }

    fun launchVpnApp(packageName: String): SettingsActionResult =
        runOp("Couldn’t open VPN app", "launchVpnApp($packageName)") {
            bridge.launchVpnApp(packageName)
        }

    fun disconnectVpnApp(packageName: String, userId: Int): SettingsActionResult =
        runOp("Couldn’t disconnect VPN", "disconnectVpnApp($packageName)") {
            bridge.disconnectVpnApp(packageName, userId)
        }

    fun setVpnAppAlwaysOn(
        packageName: String,
        userId: Int,
        enabled: Boolean,
        lockdown: Boolean,
    ): SettingsActionResult =
        runOp("Couldn’t update always-on VPN", "setVpnAppAlwaysOn($packageName,$enabled,$lockdown)") {
            bridge.setVpnAppAlwaysOn(packageName, userId, enabled, lockdown)
        }

    fun forgetVpnApp(packageName: String, userId: Int): SettingsActionResult =
        runOp("Couldn’t forget VPN", "forgetVpnApp($packageName)") {
            bridge.forgetVpnApp(packageName, userId)
        }

    // --- Private DNS ---
    fun loadPrivateDns(): PrivateDnsUi =
        runCatching { bridge.loadPrivateDns() }.getOrDefault(PrivateDnsUi())

    fun savePrivateDns(mode: NetworkSettingsLogic.PrivateDnsMode, hostname: String): SettingsActionResult {
        if (mode == NetworkSettingsLogic.PrivateDnsMode.PROVIDER_HOSTNAME) {
            val err = NetworkSettingsLogic.validatePrivateDnsHostname(hostname)
            if (err != null) return SettingsActionResult.failed("Couldn’t save Private DNS", detail = err)
        }
        return runOp("Couldn’t save Private DNS", "savePrivateDns($mode)") {
            bridge.savePrivateDns(mode, hostname)
        }
    }

    // --- Data Saver ---
    fun loadDataSaver(): DataSaverUi =
        runCatching { bridge.loadDataSaver() }.getOrDefault(DataSaverUi())

    fun setDataSaverEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Data Saver", "setDataSaverEnabled($enabled)") {
            bridge.setDataSaverEnabled(enabled)
        }

    fun loadUnrestrictedDataApps(): List<DataSaverAppEntryUi> =
        runCatching { bridge.loadUnrestrictedDataApps() }.getOrDefault(emptyList())

    fun setAppUnrestrictedData(uid: Int, allow: Boolean): SettingsActionResult =
        runOp("Couldn’t update unrestricted data", "setAppUnrestrictedData($uid,$allow)") {
            bridge.setAppUnrestrictedData(uid, allow)
        }

    // --- Mobile Network, SIMs & APNs ---
    fun loadMobileSims(): MobileSimsUi =
        runCatching { bridge.loadMobileSims() }.getOrDefault(MobileSimsUi())

    fun setDefaultDataSubId(subId: Int): SettingsActionResult =
        runOp("Couldn’t change mobile data SIM", "setDefaultDataSubId($subId)") {
            bridge.setDefaultDataSubId(subId)
        }

    fun setDefaultVoiceSubId(subId: Int): SettingsActionResult =
        runOp("Couldn’t change calls SIM", "setDefaultVoiceSubId($subId)") {
            bridge.setDefaultVoiceSubId(subId)
        }

    fun setDefaultSmsSubId(subId: Int): SettingsActionResult =
        runOp("Couldn’t change texts SIM", "setDefaultSmsSubId($subId)") {
            bridge.setDefaultSmsSubId(subId)
        }

    fun setSimEnabled(subId: Int, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update SIM state", "setSimEnabled($subId,$enabled)") {
            bridge.setSimEnabled(subId, enabled)
        }

    fun updateSimNameAndColor(subId: Int, displayName: String, iconTint: Int): SettingsActionResult {
        if (displayName.trim().isEmpty()) {
            return SettingsActionResult.failed("Couldn’t rename SIM", detail = "Enter a SIM name")
        }
        return runOp("Couldn’t update SIM name and color", "updateSimNameAndColor($subId)") {
            bridge.updateSimNameAndColor(subId, displayName, iconTint)
        }
    }

    fun setSimMobileData(subId: Int, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Mobile data", "setSimMobileData($subId,$enabled)") {
            bridge.setSimMobileData(subId, enabled)
        }

    fun setSimRoaming(subId: Int, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change Roaming", "setSimRoaming($subId,$enabled)") {
            bridge.setSimRoaming(subId, enabled)
        }

    fun setSimPreferredNetwork(
        subId: Int,
        option: NetworkSettingsLogic.PreferredNetworkOption,
    ): SettingsActionResult =
        runOp("Couldn’t change preferred network type", "setSimPreferredNetwork($subId,$option)") {
            bridge.setSimPreferredNetwork(subId, option)
        }

    fun setSim2gProtection(subId: Int, enableProtection: Boolean): SettingsActionResult =
        runOp("Couldn’t update 2G network protection", "setSim2gProtection($subId,$enableProtection)") {
            bridge.setSim2gProtection(subId, enableProtection)
        }

    fun setSimVolte(subId: Int, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update VoLTE", "setSimVolte($subId,$enabled)") {
            bridge.setSimVolte(subId, enabled)
        }

    fun setSimWifiCalling(subId: Int, enabled: Boolean, mode: Int): SettingsActionResult =
        runOp("Couldn’t update Wi-Fi calling", "setSimWifiCalling($subId,$enabled,$mode)") {
            bridge.setSimWifiCalling(subId, enabled, mode)
        }

    fun loadApns(subId: Int): List<ApnEntryUi> =
        runCatching { bridge.loadApns(subId) }.getOrDefault(emptyList())

    fun selectPreferredApn(subId: Int, apnId: Long): SettingsActionResult =
        runOp("Couldn’t select APN", "selectPreferredApn($subId,$apnId)") {
            bridge.selectPreferredApn(subId, apnId)
        }

    fun saveApn(subId: Int, entry: ApnEntryUi): SettingsActionResult {
        val err = NetworkSettingsLogic.validateApnDraft(entry.name, entry.apn)
        if (err != null) return SettingsActionResult.failed("Couldn’t save APN", detail = err)
        return runOp("Couldn’t save APN", "saveApn($subId,${entry.name})") {
            bridge.saveApn(subId, entry)
        }
    }

    fun deleteApn(subId: Int, apnId: Long): SettingsActionResult =
        runOp("Couldn’t delete APN", "deleteApn($subId,$apnId)") {
            bridge.deleteApn(subId, apnId)
        }

    fun resetApnsToDefault(subId: Int): SettingsActionResult =
        runOp("Couldn’t reset APNs to default", "resetApnsToDefault($subId)") {
            bridge.resetApnsToDefault(subId)
        }

    // --- Cast ---
    fun loadCast(): CastUi =
        runCatching { bridge.loadCast() }.getOrDefault(CastUi(supported = false))

    fun setWirelessDisplayEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change wireless display", "setWirelessDisplayEnabled($enabled)") {
            bridge.setWirelessDisplayEnabled(enabled)
        }

    fun startWifiDisplayScan(): SettingsActionResult =
        runOp("Couldn’t scan for displays", "startWifiDisplayScan") {
            bridge.startWifiDisplayScan()
        }

    fun connectWifiDisplay(address: String): SettingsActionResult =
        runOp("Couldn’t connect to display", "connectWifiDisplay($address)") {
            bridge.connectWifiDisplay(address)
        }

    fun disconnectWifiDisplay(): SettingsActionResult =
        runOp("Couldn’t disconnect display", "disconnectWifiDisplay") {
            bridge.disconnectWifiDisplay()
        }

    fun renameWifiDisplay(address: String, alias: String): SettingsActionResult =
        runOp("Couldn’t rename display", "renameWifiDisplay($address)") {
            bridge.renameWifiDisplay(address, alias)
        }

    fun forgetWifiDisplay(address: String): SettingsActionResult =
        runOp("Couldn’t forget display", "forgetWifiDisplay($address)") {
            bridge.forgetWifiDisplay(address)
        }

    // --- Printing ---
    fun loadPrinting(): PrintingUi =
        runCatching { bridge.loadPrinting() }.getOrDefault(PrintingUi(supported = false))

    fun setPrintServiceEnabled(componentName: String, enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update print service", "setPrintServiceEnabled($componentName,$enabled)") {
            bridge.setPrintServiceEnabled(componentName, enabled)
        }

    fun cancelPrintJob(jobId: String): SettingsActionResult =
        runOp("Couldn’t cancel print job", "cancelPrintJob($jobId)") {
            bridge.cancelPrintJob(jobId)
        }

    fun restartPrintJob(jobId: String): SettingsActionResult =
        runOp("Couldn’t restart print job", "restartPrintJob($jobId)") {
            bridge.restartPrintJob(jobId)
        }

    fun loadDiscoveredPrinters(componentName: String): List<DiscoveredPrinterUi> =
        runCatching { bridge.loadDiscoveredPrinters(componentName) }.getOrDefault(emptyList())

    fun launchPrintServiceActivity(componentName: String, activityClassName: String): SettingsActionResult =
        runOp("Couldn’t open print service settings", "launchPrintServiceActivity($componentName)") {
            bridge.launchPrintServiceActivity(componentName, activityClassName)
        }

    // --- NFC ---
    fun loadNfc(): NfcUi =
        runCatching { bridge.loadNfc() }.getOrDefault(NfcUi(supported = false))

    fun setNfcEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t change NFC", "setNfcEnabled($enabled)") {
            bridge.setNfcEnabled(enabled)
        }

    fun setSecureNfcEnabled(enabled: Boolean): SettingsActionResult =
        runOp("Couldn’t update Secure NFC", "setSecureNfcEnabled($enabled)") {
            bridge.setSecureNfcEnabled(enabled)
        }

    fun launchWalletRolePicker(): SettingsActionResult =
        runOp("Couldn’t open contactless payment settings", "launchWalletRolePicker") {
            bridge.launchWalletRolePicker()
        }

    fun setLegacyPaymentService(componentName: String): SettingsActionResult =
        runOp("Couldn’t update default payment app", "setLegacyPaymentService($componentName)") {
            bridge.setLegacyPaymentService(componentName)
        }

    companion object {
        private const val TAG = "NetworkBackendRepo"
    }
}
