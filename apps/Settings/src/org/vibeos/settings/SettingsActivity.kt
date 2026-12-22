/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.app.admin.DevicePolicyManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.debug.AdbManager
import android.hardware.display.DisplayManager
import android.hardware.fingerprint.FingerprintManager
import android.location.LocationManager
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.TetheringManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.UserHandle
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.telephony.SubscriptionManager
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.coroutineScope
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Primary Settings activity for VibeOS v5 (`org.vibeos.settings`).
 *
 * Handles launcher entry (`ACTION_MAIN`) plus direct sub-page jumps from Quick Settings /
 * controls (`org.vibeos.settings.ACTION_INTERNET`, `ACTION_BLUETOOTH`, `ACTION_HARDWARE`,
 * `ACTION_BATTERY`, `ACTION_NOTIFICATIONS`, `ACTION_DND*`).
 * External `android.settings.*` intents and `.FallbackHome` remain handled by AOSP
 * `com.android.settings` (styled in VibeOS v5 dark by `VibeOSSettingsRes`).
 */
class SettingsActivity : ComponentActivity() {

    private lateinit var repo: SettingsRepository
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioDispatcher: CoroutineDispatcher
        get() = testIoDispatcher ?: Dispatchers.IO

    private val backStack = mutableStateListOf<SettingsRoute>(SettingsRoute.Main)
    private var launchedDirectly: Boolean = false
    private var isActivityStarted: Boolean by mutableStateOf(false)
    private var startGeneration: Int by mutableIntStateOf(0)
    private var routeRefreshTick: Int by mutableIntStateOf(0)
    private var lastBatterySnapshot: BatteryBroadcastSnapshot? = null
    private var wifiScanning: Boolean = false
    private var wifiError: String? = null
    private var actionError: String? by mutableStateOf(null)
    private var uiState: SettingsUiState by mutableStateOf(SettingsUiState())
    private var notifRevision: Int by mutableIntStateOf(0)
    private var dndRevision: Int by mutableIntStateOf(0)
    private var appsRevision: Int by mutableIntStateOf(0)
    private var securityRevision: Int by mutableIntStateOf(0)
    private var networkRevision: Int by mutableIntStateOf(0)
    private var systemRevision: Int by mutableIntStateOf(0)
    private var devRevision: Int by mutableIntStateOf(0)
    private var buildNumberRemainingTaps: Int by mutableIntStateOf(DeveloperSettingsLogic.TAPS_TO_BE_A_DEVELOPER)
    private var buildNumberHint: String? by mutableStateOf(null)
    private var wirelessPairingCode: String? by mutableStateOf(null)
    private var wirelessPairingAddr: String? by mutableStateOf(null)
    private var pendingSystemRingtoneType: Int? = null
    private var pendingPhotoUserId: Int? = null
    private var trustedCredentialsState: TrustedCredentialsUiState by mutableStateOf(TrustedCredentialsUiState())
    private var trustedCredentialsLoading: Boolean by mutableStateOf(false)
    private var trustedCredentialsRevision: Int by mutableIntStateOf(0)
    private var locationShowSystem: Boolean by mutableStateOf(false)
    private var confirmCredState: ConfirmCredentialUiState by mutableStateOf(ConfirmCredentialUiState())
    private var chooseSecretState: ChoosePinPasswordUiState by mutableStateOf(ChoosePinPasswordUiState())
    private var chooseSecretAutoConfirmManual: Boolean = false
    private var firstSecretDraft: CharArray? = null
    private var choosePatternState: ChoosePatternUiState by mutableStateOf(ChoosePatternUiState())
    private var firstPatternDraft: List<Int>? = null
    private var drawnPatternCells: List<Int> by mutableStateOf(emptyList())
    private var removingFingerprintId: Int? by mutableStateOf(null)
    private var enrollState: FingerprintEnrollUiState by mutableStateOf(FingerprintEnrollUiState())
    private var allAppsUserId: Int by mutableIntStateOf(-1)
    private var allAppsFilter: AppsSettingsLogic.AllAppsFilter by mutableStateOf(AppsSettingsLogic.AllAppsFilter.ALL)
    private var allAppsSort: AppsSettingsLogic.AllAppsSort by mutableStateOf(AppsSettingsLogic.AllAppsSort.NAME)
    private var allAppsShowSystem: Boolean by mutableStateOf(false)
    private var specialAccessUserId: Int by mutableIntStateOf(-1)
    private var specialAccessShowSystem: Boolean by mutableStateOf(false)
    private var showAllChannelsForPkg: String? by mutableStateOf(null)
    private var pendingSoundChannel: SettingsRoute.ChannelNotificationDetail? = null
    private var historySnoozed: List<StatusBarNotification> by mutableStateOf(emptyList())
    private var historyLiveDismissed: List<StatusBarNotification> by mutableStateOf(emptyList())

    private val currentRoute: SettingsRoute
        get() = backStack.lastOrNull() ?: SettingsRoute.Main

    private val confirmEraseLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && repo.canErasePhone()) {
                runAction { repo.erasePhone() }
            }
        }

    private val confirmDevOptionsLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val res = runDevAction { repo.developerBackend.setDeveloperOptionsEnabled(true) }
                if (res.isOk) {
                    buildNumberRemainingTaps = 0
                    buildNumberHint = "You are now a developer!"
                }
            }
        }

    private val confirmOemUnlockLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                runDevAction { repo.developerBackend.setOemUnlockAllowedByUser(true) }
            }
        }

    private val confirmClearCredentialsLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                executeClearCredentialsAsync()
            }
        }

    private val pickUserPhotoLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uid = pendingPhotoUserId
            pendingPhotoUserId = null
            val uri = result.data?.data
            if (result.resultCode == RESULT_OK && uid != null && uri != null) {
                runSystemAction { repo.systemBackend.setUserPhotoFromUri(uid, uri) }
            }
        }

    private val ringtonePickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val target = pendingSoundChannel
            val sysType = pendingSystemRingtoneType
            pendingSoundChannel = null
            pendingSystemRingtoneType = null
            if (result.resultCode == RESULT_OK) {
                val pickedUri = result.data?.getParcelableExtra(
                    RingtoneManager.EXTRA_RINGTONE_PICKED_URI,
                    Uri::class.java,
                )
                if (target != null) {
                    runNotifAction {
                        repo.notificationsBackend.setChannelSound(
                            packageName = target.packageName,
                            uid = target.uid,
                            channelId = target.channelId,
                            conversationId = target.conversationId,
                            uri = pickedUri,
                        )
                    }
                } else if (sysType != null) {
                    runSystemAction {
                        repo.systemBackend.saveDefaultRingtone(sysType, pickedUri)
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = testRepositoryFactory?.invoke(applicationContext) ?: SettingsRepository(applicationContext)
        // Run one-time AOSP Settings launcher migration off the main thread so cold start
        // does no synchronous ContentResolver/PackageManager binder work before frame 0.
        lifecycle.coroutineScope.launch(ioDispatcher) {
            SettingsLauncherMigration.runIfNeeded(applicationContext)
        }
        applyIntentRoute(intent)

        setContent {
            BackHandler(enabled = backStack.size > 1 || launchedDirectly) {
                navigateBack()
            }
            val curRoute = currentRoute
            LaunchedEffect(curRoute) {
                updateWindowSecureFlag(curRoute)
            }
            // Per-route async loader modeled on AOSP SettingsLib Spa per-page coroutine
            // loading on Dispatchers.IO (`frameworks/base/packages/SettingsLib/Spa`).
            var lastLoadedRoute by remember { mutableStateOf<SettingsRoute?>(null) }
            LaunchedEffect(curRoute, startGeneration, routeRefreshTick) {
                if (startGeneration > 0) {
                    val isRefresh = lastLoadedRoute == curRoute
                    lastLoadedRoute = curRoute
                    loadActiveRoute(curRoute, isRefresh = isRefresh)
                }
            }
            // Targeted, route-scoped observers modeled on AOSP SettingsLib Spa
            // (`ContentChangeFlow.kt:26-44`, `SettingsGlobalChangeFlow.kt:22-24`,
            // `BroadcastReceiverFlow.kt:37-61`) and AOSP `BatteryBroadcastReceiver.java:118-160`.
            // Only URIs, broadcasts, and callbacks needed by `curRoute` are registered while STARTED.
            LaunchedEffect(curRoute, isActivityStarted) {
                if (isActivityStarted) {
                    observeActiveRoute(curRoute)
                }
            }
            DisposableEffect(curRoute, isActivityStarted) {
                val needTether = isActivityStarted && SettingsLoadingPolicy.needsTetheringObserver(curRoute)
                if (needTether) {
                    repo.registerTetheringObserver {
                        if (SettingsLoadingPolicy.domainForRoute(currentRoute) == SettingsDomain.NETWORK_DETAIL) {
                            networkRevision++
                        } else {
                            requestRouteRefresh()
                        }
                    }
                }
                onDispose {
                    if (needTether) {
                        repo.unregisterTetheringObserver()
                    }
                }
            }
            VibeTheme {
                SettingsActionErrorHost(
                    errorMessage = actionError,
                    onDismiss = { actionError = null },
                ) {
                    val cur = currentRoute
                    if (!renderMainAndNetworkRoute(cur) &&
                        !renderAppsAndNotifRoute(cur) &&
                        !renderDeviceAndA11yRoute(cur)
                    ) {
                        renderSecurityAndSystemRoute(cur)
                    }
                }
            }
        }
    }

    /**
     * Loads per-screen state off the main thread on [ioDispatcher] whenever [keys] change,
     * keeping the last loaded value visible across refreshes so controls never flicker back
     * to defaults.
     *
     * Modeled on AOSP SettingsLib Spa per-page coroutine loading (`produceState` / `Dispatchers.IO`,
     * `frameworks/base/packages/SettingsLib/Spa`).
     */
    @Composable
    private fun <T> rememberAsyncState(
        vararg keys: Any?,
        initialValue: T,
        errorLabel: String = "Couldn’t load settings",
        loader: () -> T,
    ): T {
        val state by produceState(initialValue = initialValue, keys = keys) {
            try {
                value = withContext(ioDispatcher) { loader() }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                Log.e(TAG, "$errorLabel failed", e)
                reportResult(SettingsActionResult.failed(errorLabel, e))
            }
        }
        return state
    }

    @Composable
    private fun renderMainAndNetworkRoute(current: SettingsRoute): Boolean {
        when (current) {
                        SettingsRoute.Main -> SetMainScreen(
                            state = uiState,
                            onClose = { finish() },
                            onOpenSearch = { navigateTo(SettingsRoute.Search) },
                            onOpenAccount = { navigateTo(SettingsRoute.Passwords) },
                            onOpenRoute = { target ->
                                if (target == SettingsRoute.Internet) openInternet() else navigateTo(target)
                            },
                        )
                        SettingsRoute.QuickSettings -> SettingsQuickScreen(
                            state = uiState,
                            onBack = { navigateBack() },
                            onBrightnessChange = { pct ->
                                runSliderAction(
                                    action = { repo.setBrightnessPercent(pct) },
                                    optimistic = {
                                        uiState = uiState.copy(display = uiState.display.copy(brightnessPercent = pct))
                                    },
                                )
                            },
                            onVolumeChange = { pct ->
                                runSliderAction(
                                    action = { repo.setStreamPercent(AudioManager.STREAM_MUSIC, pct) },
                                    optimistic = {
                                        uiState = uiState.copy(sound = uiState.sound.copy(mediaPercent = pct))
                                    },
                                )
                            },
                            onToggleWifi = { on -> runAction { repo.setWifiEnabled(on) } },
                            onToggleBluetooth = { on -> runAction { repo.setBluetoothEnabled(on) } },
                            onToggleFlightMode = { on -> runAction { repo.setFlightModeOn(on) } },
                            onToggleDnd = { on -> runDndAction { repo.setSilenceOn(on) } },
                            onOpenRoute = { target -> navigateTo(target) },
                        )
                        SettingsRoute.Network -> SetNetworkScreen(
                            state = uiState.internet,
                            flightModeOn = uiState.flightModeOn,
                            onBack = { navigateBack() },
                            onOpenInternet = { openInternet() },
                            onOpenSims = { navigateTo(SettingsRoute.MobileSims) },
                            onToggleFlightMode = { on -> runAction { repo.setFlightModeOn(on) } },
                            onOpenHotspot = { navigateTo(SettingsRoute.HotspotTethering) },
                            onOpenDataSaver = { navigateTo(SettingsRoute.DataSaver) },
                            onOpenVpn = { navigateTo(SettingsRoute.VpnList) },
                            onOpenPrivateDns = { navigateTo(SettingsRoute.PrivateDns) },
                            onOpenAdaptiveConnectivity = {
                                runAction(refresh = false) { repo.launchMoreNetworkSettings() }
                            },
                        )
                        SettingsRoute.Internet -> SetWifiScreen(
                            state = uiState.internet,
                            onBack = { navigateBack() },
                            onToggleWifi = { on ->
                                wifiError = null
                                val res = repo.setWifiEnabled(on)
                                reportResult(res)
                                if (res.isOk && on) {
                                    val scanRes = repo.startWifiScan()
                                    wifiScanning = scanRes.isOk
                                    if (!scanRes.isOk) reportResult(scanRes)
                                }
                                refreshState()
                            },
                            onSelectWifiNetwork = { net -> handleSelectWifiNetwork(net) },
                            onForgetWifi = { ssid -> runAction { repo.forgetWifi(ssid) } },
                            onScanWifi = { navigateTo(SettingsRoute.WifiAddEdit()) },
                            onOpenSavedNetworks = { navigateTo(SettingsRoute.WifiSavedNetworks) },
                            onOpenNetworkPreferences = { navigateTo(SettingsRoute.WifiPreferences) },
                            onOpenCarrier = {
                                lifecycle.coroutineScope.launch {
                                    val sims = withContext(ioDispatcher) {
                                        repo.networkBackend.loadMobileSims().subscriptions
                                    }
                                    val active = sims.filter { it.isActive }
                                    if (active.size == 1) {
                                        navigateTo(SettingsRoute.MobileNetworkDetail(active.first().subId))
                                    } else {
                                        navigateTo(SettingsRoute.MobileSims)
                                    }
                                }
                            },
                            onToggleMobileData = { on -> runAction { repo.setMobileDataEnabled(on) } },
                            onOpenEsimManager = { runAction(refresh = false) { repo.launchEsimManager() } },
                            onLaunchDeviceEntry = { entry ->
                                runAction(refresh = false) { repo.launchDeviceSettingsEntry(entry) }
                            },
                        )
                        is SettingsRoute.WifiConnect -> SettingsWifiConnectScreen(
                            ssid = current.ssid,
                            secured = current.secured,
                            securityTypes = current.securityTypes,
                            onBack = { navigateBack() },
                            onConnect = { password ->
                                repo.connectWifi(current.ssid, password, current.securityTypes) { res ->
                                    mainHandler.post {
                                        wifiError = (res as? SettingsActionResult.Failed)?.message
                                        reportResult(res)
                                        navigateBack()
                                        refreshState()
                                    }
                                }
                            },
                        )
                        is SettingsRoute.WifiAddEdit -> {
                            val addEditLoaded = rememberAsyncState(
                                current,
                                networkRevision,
                                initialValue = Pair(WifiCapabilitiesUi(), WifiAddEditDraft()),
                                errorLabel = "Couldn’t load Wi-Fi form",
                            ) {
                                val caps = repo.networkBackend.getWifiCapabilities()
                                val draft = if (current.editNetworkId != null && current.presetSsid.isNotBlank()) {
                                    val d = repo.networkBackend.loadWifiNetworkDetail(
                                        current.presetSsid,
                                        current.editNetworkId,
                                    )
                                    WifiAddEditDraft(
                                        editNetworkId = d.networkId,
                                        ssid = d.ssid,
                                        ssidReadOnly = true,
                                        security = NetworkSettingsLogic.securityOptionFromTypes(
                                            listOf(d.securityType),
                                            caps.wpa3SaeSupported,
                                            caps.enhancedOpenSupported,
                                        ),
                                        hiddenSsid = d.hiddenSsid,
                                        meteredOverride = d.meteredOverride,
                                        privacyRandomized =
                                            d.macRandomizationSetting != NetworkSettingsLogic.RANDOMIZATION_NONE,
                                        proxyMode = d.proxyMode,
                                        proxyHost = d.proxyHost,
                                        proxyPort = d.proxyPort,
                                        proxyExclusions = d.proxyExclusions,
                                        proxyPacUrl = d.proxyPacUrl,
                                        staticIp = d.staticIpMode,
                                        ipAddress = d.ipAddress.orEmpty(),
                                        gateway = d.gateway.orEmpty(),
                                        prefixLength = d.staticPrefixLength.toString(),
                                        dns1 = d.dnsServers.getOrNull(0).orEmpty(),
                                        dns2 = d.dnsServers.getOrNull(1).orEmpty(),
                                        eapMethod = d.eapMethod,
                                        eapPhase2Method = d.eapPhase2Method,
                                        eapCaCertMode = d.eapCaCertMode,
                                        eapOcsp = d.eapOcsp,
                                        eapMinTlsVersion = d.eapMinTlsVersion,
                                        eapDomain = d.eapDomain,
                                        eapUserCert = d.eapUserCert,
                                        eapIdentity = d.eapIdentity,
                                        eapAnonymousIdentity = d.eapAnonymousIdentity,
                                        eapCarrierId = d.eapCarrierId,
                                    )
                                } else if (current.presetSsid.isNotBlank()) {
                                    WifiAddEditDraft(
                                        ssid = current.presetSsid,
                                        ssidReadOnly = true,
                                        security = NetworkSettingsLogic.securityOptionFromTypes(
                                            current.presetSecurityTypes,
                                            caps.wpa3SaeSupported,
                                            caps.enhancedOpenSupported,
                                        ),
                                    )
                                } else {
                                    WifiAddEditDraft()
                                }
                                Pair(caps, draft)
                            }
                            val (caps, initialDraft) = addEditLoaded
                            SetWifiAddEditScreen(
                                initialDraft = initialDraft,
                                capabilities = caps,
                                isConnectingExisting = current.editNetworkId == null && current.presetSsid.isNotBlank(),
                                onBack = { navigateBack() },
                                onSubmit = { draft, connectNow ->
                                    val res = runNetworkAction {
                                        repo.networkBackend.saveOrConnectWifi(draft, connectNow)
                                    }
                                    if (res.isOk) navigateBack()
                                },
                                onInstallCertificates = {
                                    runNetworkAction(refresh = false) {
                                        repo.networkBackend.launchWifiInstallCertificates()
                                    }
                                },
                            )
                        }
                        SettingsRoute.WifiSavedNetworks -> {
                            val saved = rememberAsyncState(
                                networkRevision,
                                initialValue = emptyList<WifiSavedNetworkUi>(),
                                errorLabel = "Couldn’t load saved networks",
                            ) {
                                repo.networkBackend.loadSavedWifiNetworks()
                            }
                            SetWifiSavedNetworksScreen(
                                networks = saved,
                                onBack = { navigateBack() },
                                onSelectNetwork = { net ->
                                    navigateTo(SettingsRoute.WifiDetails(net.ssid, net.networkId))
                                },
                            )
                        }
                        is SettingsRoute.WifiDetails -> {
                            val detail = rememberAsyncState<WifiNetworkDetailUi?>(
                                current.ssid,
                                current.networkId,
                                networkRevision,
                                initialValue = null,
                                errorLabel = "Couldn’t load network details",
                            ) {
                                repo.networkBackend.loadWifiNetworkDetail(current.ssid, current.networkId)
                            }
                            if (detail != null) {
                                SetWifiDetailsScreen(
                                    detail = detail,
                                    onBack = { navigateBack() },
                                    onModify = {
                                        val id = detail.networkId
                                        if (id != null) {
                                            navigateTo(
                                                SettingsRoute.WifiAddEdit(
                                                    editNetworkId = id,
                                                    presetSsid = detail.ssid,
                                                    presetSecurityTypes = listOf(detail.securityType),
                                                ),
                                            )
                                        }
                                    },
                                    onForget = {
                                        val res = runNetworkAction {
                                            repo.networkBackend.forgetWifiNetwork(detail.networkId, detail.ssid)
                                        }
                                        if (res.isOk) navigateBack()
                                    },
                                    onDisconnect = {
                                        runNetworkAction { repo.networkBackend.disconnectWifi() }
                                    },
                                    onConnect = {
                                        detail.networkId?.let { id ->
                                            runNetworkAction { repo.networkBackend.connectSavedWifi(id) }
                                        }
                                    },
                                    onToggleAutoJoin = { on ->
                                        detail.networkId?.let { id ->
                                            runNetworkAction { repo.networkBackend.setWifiAutoJoin(id, on) }
                                        }
                                    },
                                    onSetMetered = { m ->
                                        detail.networkId?.let { id ->
                                            runNetworkAction { repo.networkBackend.setWifiMetered(id, m) }
                                        }
                                    },
                                    onSetPrivacy = { p ->
                                        detail.networkId?.let { id ->
                                            runNetworkAction { repo.networkBackend.setWifiPrivacy(id, p) }
                                        }
                                    },
                                    onToggleSendDhcpHostname = { on ->
                                        detail.networkId?.let { id ->
                                            runNetworkAction { repo.networkBackend.setWifiSendDhcpHostname(id, on) }
                                        }
                                    },
                                )
                            }
                        }
                        SettingsRoute.WifiPreferences -> {
                            val prefs = rememberAsyncState(
                                networkRevision,
                                initialValue = WifiPreferencesUi(),
                                errorLabel = "Couldn’t load Wi-Fi preferences",
                            ) {
                                repo.networkBackend.loadWifiPreferences()
                            }
                            SetWifiPreferencesScreen(
                                state = prefs,
                                onBack = { navigateBack() },
                                onToggleAutoWakeup = { on ->
                                    runNetworkAction { repo.networkBackend.setWifiAutoWakeup(on) }
                                },
                                onToggleNotifyOpen = { on ->
                                    runNetworkAction { repo.networkBackend.setNotifyOpenNetworks(on) }
                                },
                                onToggleWepAllowed = { on ->
                                    runNetworkAction { repo.networkBackend.setWepAllowed(on) }
                                },
                                onToggleCellularFallback = { on ->
                                    runNetworkAction { repo.networkBackend.setCellularFallback(on) }
                                },
                                onInstallCertificates = {
                                    runNetworkAction(refresh = false) {
                                        repo.networkBackend.launchWifiInstallCertificates()
                                    }
                                },
                            )
                        }
                        SettingsRoute.HotspotTethering -> {
                            val tether = rememberAsyncState(
                                networkRevision,
                                initialValue = HotspotTetheringUi(),
                                errorLabel = "Couldn’t load hotspot settings",
                            ) {
                                repo.networkBackend.loadHotspotTethering()
                            }
                            SetHotspotTetheringScreen(
                                state = tether,
                                onBack = { navigateBack() },
                                onOpenWifiHotspot = { navigateTo(SettingsRoute.WifiHotspot) },
                                onToggleWifiHotspot = { on ->
                                    runNetworkAction {
                                        repo.networkBackend.setTetheringEnabled(TetheringManager.TETHERING_WIFI, on)
                                    }
                                },
                                onToggleUsbTethering = { on ->
                                    runNetworkAction {
                                        repo.networkBackend.setTetheringEnabled(TetheringManager.TETHERING_USB, on)
                                    }
                                },
                                onToggleBluetoothTethering = { on ->
                                    runNetworkAction {
                                        repo.networkBackend.setTetheringEnabled(TetheringManager.TETHERING_BLUETOOTH, on)
                                    }
                                },
                                onToggleEthernetTethering = { on ->
                                    runNetworkAction {
                                        repo.networkBackend.setTetheringEnabled(TetheringManager.TETHERING_ETHERNET, on)
                                    }
                                },
                            )
                        }
                        SettingsRoute.WifiHotspot -> {
                            val cfg = rememberAsyncState(
                                networkRevision,
                                initialValue = WifiHotspotConfigUi(),
                                errorLabel = "Couldn’t load Wi-Fi hotspot settings",
                            ) {
                                repo.networkBackend.loadWifiHotspotConfig()
                            }
                            SetWifiHotspotScreen(
                                state = cfg,
                                onBack = { navigateBack() },
                                onToggleHotspot = { on ->
                                    runNetworkAction {
                                        repo.networkBackend.setTetheringEnabled(TetheringManager.TETHERING_WIFI, on)
                                    }
                                },
                                onSaveConfig = { ssid, sec, pass, band, autoOff ->
                                    runNetworkAction {
                                        repo.networkBackend.saveWifiHotspotConfig(ssid, sec, pass, band, autoOff)
                                    }
                                },
                            )
                        }
                        SettingsRoute.VpnList -> {
                            val vpnState = rememberAsyncState(
                                networkRevision,
                                initialValue = VpnListUi(),
                                errorLabel = "Couldn’t load VPN list",
                            ) {
                                repo.networkBackend.loadVpnList()
                            }
                            SetVpnListScreen(
                                state = vpnState,
                                onBack = { navigateBack() },
                                onAddProfile = { navigateTo(SettingsRoute.VpnProfileEdit(null)) },
                                onConnectProfile = { p ->
                                    runNetworkAction { repo.networkBackend.connectVpnProfile(p.key) }
                                },
                                onDisconnectProfile = {
                                    runNetworkAction { repo.networkBackend.disconnectVpnProfile() }
                                },
                                onEditProfile = { p ->
                                    navigateTo(SettingsRoute.VpnProfileEdit(p.key))
                                },
                                onOpenAppVpn = { app ->
                                    if (app.connected) {
                                        navigateTo(SettingsRoute.VpnAppDetail(app.packageName, app.userId))
                                    } else {
                                        runNetworkAction(refresh = false) {
                                            repo.networkBackend.launchVpnApp(app.packageName)
                                        }
                                    }
                                },
                                onManageAppVpn = { app ->
                                    navigateTo(SettingsRoute.VpnAppDetail(app.packageName, app.userId))
                                },
                            )
                        }
                        is SettingsRoute.VpnProfileEdit -> {
                            val vpnState = rememberAsyncState(
                                networkRevision,
                                initialValue = VpnListUi(),
                                errorLabel = "Couldn’t load VPN profiles",
                            ) {
                                repo.networkBackend.loadVpnList()
                            }
                            val existing = vpnState.profiles.firstOrNull { it.key == current.profileKey }
                            SetVpnProfileEditScreen(
                                existing = existing,
                                canManageProfileLockdown = vpnState.canManageProfileLockdown,
                                userCertAliases = vpnState.userCertAliases,
                                caCertAliases = vpnState.caCertAliases,
                                onBack = { navigateBack() },
                                onSave = { profile, connectNow ->
                                    val res = runNetworkAction {
                                        repo.networkBackend.saveVpnProfile(profile, connectNow)
                                    }
                                    if (res.isOk) navigateBack()
                                },
                                onDelete = { key ->
                                    val res = runNetworkAction { repo.networkBackend.deleteVpnProfile(key) }
                                    if (res.isOk) navigateBack()
                                },
                            )
                        }
                        is SettingsRoute.VpnAppDetail -> {
                            val vpnState = rememberAsyncState(
                                networkRevision,
                                initialValue = VpnListUi(),
                                errorLabel = "Couldn’t load VPN details",
                            ) {
                                repo.networkBackend.loadVpnList()
                            }
                            val app = vpnState.apps.firstOrNull {
                                it.packageName == current.packageName && it.userId == current.userId
                            } ?: VpnAppItemUi(
                                packageName = current.packageName,
                                userId = current.userId,
                                label = current.packageName,
                                versionName = "",
                                connected = false,
                                alwaysOnSupported = false,
                                isAlwaysOn = false,
                                isLockdown = false,
                                managedByAdmin = false,
                            )
                            SetVpnAppDetailScreen(
                                app = app,
                                onBack = { navigateBack() },
                                onToggleAlwaysOn = { on ->
                                    runNetworkAction {
                                        repo.networkBackend.setVpnAppAlwaysOn(
                                            app.packageName,
                                            app.userId,
                                            enabled = on,
                                            lockdown = on && app.isLockdown,
                                        )
                                    }
                                },
                                onToggleLockdown = { lock ->
                                    runNetworkAction {
                                        repo.networkBackend.setVpnAppAlwaysOn(
                                            app.packageName,
                                            app.userId,
                                            enabled = app.isAlwaysOn,
                                            lockdown = lock,
                                        )
                                    }
                                },
                                onDisconnect = {
                                    runNetworkAction {
                                        repo.networkBackend.disconnectVpnApp(app.packageName, app.userId)
                                    }
                                },
                                onForget = {
                                    val res = runNetworkAction {
                                        repo.networkBackend.forgetVpnApp(app.packageName, app.userId)
                                    }
                                    if (res.isOk) navigateBack()
                                },
                            )
                        }
                        SettingsRoute.PrivateDns -> {
                            val dnsState = rememberAsyncState(
                                networkRevision,
                                initialValue = PrivateDnsUi(),
                                errorLabel = "Couldn’t load Private DNS",
                            ) {
                                repo.networkBackend.loadPrivateDns()
                            }
                            SetPrivateDnsScreen(
                                state = dnsState,
                                onBack = { navigateBack() },
                                onSave = { mode, host ->
                                    val res = runNetworkAction {
                                        repo.networkBackend.savePrivateDns(mode, host)
                                    }
                                    if (res.isOk) navigateBack()
                                },
                            )
                        }
                        SettingsRoute.DataSaver -> {
                            val dsState = rememberAsyncState(
                                networkRevision,
                                initialValue = DataSaverUi(),
                                errorLabel = "Couldn’t load Data Saver",
                            ) {
                                repo.networkBackend.loadDataSaver()
                            }
                            SetDataSaverScreen(
                                state = dsState,
                                onBack = { navigateBack() },
                                onToggleDataSaver = { on ->
                                    runNetworkAction { repo.networkBackend.setDataSaverEnabled(on) }
                                },
                                onOpenUnrestrictedData = { navigateTo(SettingsRoute.UnrestrictedData) },
                            )
                        }
                        SettingsRoute.UnrestrictedData -> {
                            val (dsState, apps) = rememberAsyncState(
                                networkRevision,
                                initialValue = Pair(DataSaverUi(), emptyList<DataSaverAppEntryUi>()),
                                errorLabel = "Couldn’t load unrestricted data apps",
                            ) {
                                Pair(
                                    repo.networkBackend.loadDataSaver(),
                                    repo.networkBackend.loadUnrestrictedDataApps(),
                                )
                            }
                            SetUnrestrictedDataScreen(
                                apps = apps,
                                hasMobileData = dsState.hasMobileData,
                                onBack = { navigateBack() },
                                onToggleApp = { app, allow ->
                                    runNetworkAction {
                                        repo.networkBackend.setAppUnrestrictedData(app.uid, allow)
                                    }
                                },
                                onOpenAppDataUsage = { app ->
                                    navigateTo(
                                        SettingsRoute.AppDataUsage(
                                            app.packageName,
                                            repo.networkBackend.bridge.myUserId(),
                                        ),
                                    )
                                },
                            )
                        }
                        SettingsRoute.MobileSims -> {
                            val simsState = rememberAsyncState(
                                networkRevision,
                                initialValue = MobileSimsUi(),
                                errorLabel = "Couldn’t load SIMs",
                            ) {
                                repo.networkBackend.loadMobileSims()
                            }
                            SetMobileSimsScreen(
                                state = simsState,
                                onBack = { navigateBack() },
                                onSelectSim = { sim ->
                                    navigateTo(SettingsRoute.MobileNetworkDetail(sim.subId))
                                },
                                onSetDefaultVoice = { id ->
                                    runNetworkAction { repo.networkBackend.setDefaultVoiceSubId(id) }
                                },
                                onSetDefaultSms = { id ->
                                    runNetworkAction { repo.networkBackend.setDefaultSmsSubId(id) }
                                },
                                onSetDefaultData = { id ->
                                    runNetworkAction { repo.networkBackend.setDefaultDataSubId(id) }
                                },
                                onOpenEsimManager = {
                                    runAction(refresh = false) { repo.launchEsimManager() }
                                },
                                onLaunchDeviceEntry = { entry ->
                                    runAction(refresh = false) { repo.launchDeviceSettingsEntry(entry) }
                                },
                            )
                        }
                        is SettingsRoute.MobileNetworkDetail -> {
                            val simsState = rememberAsyncState<MobileSimsUi?>(
                                networkRevision,
                                initialValue = null,
                                errorLabel = "Couldn’t load mobile network",
                            ) {
                                repo.networkBackend.loadMobileSims()
                            }
                            if (simsState != null) {
                                val sim = simsState.subscriptions.firstOrNull { it.subId == current.subId }
                                    ?: simsState.subscriptions.firstOrNull()
                                if (sim == null) {
                                    SetMobileSimsScreen(
                                        state = simsState,
                                        onBack = { navigateBack() },
                                        onOpenEsimManager = {
                                            runAction(refresh = false) { repo.launchEsimManager() }
                                        },
                                    )
                                } else {
                                    SetMobileNetworkDetailScreen(
                                        sim = sim,
                                        onBack = { navigateBack() },
                                        onToggleSimEnabled = { on ->
                                            runNetworkAction { repo.networkBackend.setSimEnabled(sim.subId, on) }
                                        },
                                        onRenameAndColor = { name, tint ->
                                            runNetworkAction {
                                                repo.networkBackend.updateSimNameAndColor(sim.subId, name, tint)
                                            }
                                        },
                                        onToggleMobileData = { on ->
                                            runNetworkAction { repo.networkBackend.setSimMobileData(sim.subId, on) }
                                        },
                                        onToggleRoaming = { on ->
                                            runNetworkAction { repo.networkBackend.setSimRoaming(sim.subId, on) }
                                        },
                                        onSelectPreferredNetwork = { opt ->
                                            runNetworkAction {
                                                repo.networkBackend.setSimPreferredNetwork(sim.subId, opt)
                                            }
                                        },
                                        onToggle2gProtection = { on ->
                                            runNetworkAction {
                                                repo.networkBackend.setSim2gProtection(sim.subId, on)
                                            }
                                        },
                                        onToggleVolte = { on ->
                                            runNetworkAction { repo.networkBackend.setSimVolte(sim.subId, on) }
                                        },
                                        onUpdateWifiCalling = { on, mode ->
                                            runNetworkAction {
                                                repo.networkBackend.setSimWifiCalling(sim.subId, on, mode)
                                            }
                                        },
                                        onOpenApns = { navigateTo(SettingsRoute.ApnList(sim.subId)) },
                                        onOpenEsimManager = {
                                            runAction(refresh = false) { repo.launchEsimManager() }
                                        },
                                    )
                                }
                            }
                        }
                        is SettingsRoute.ApnList -> {
                            val (effectiveSubId, apns) = rememberAsyncState(
                                current.subId,
                                networkRevision,
                                initialValue = Pair(current.subId, emptyList<ApnEntryUi>()),
                                errorLabel = "Couldn’t load access point names",
                            ) {
                                val subId = if (current.subId >= 0) {
                                    current.subId
                                } else {
                                    val sims = repo.networkBackend.loadMobileSims()
                                    sims.defaultDataSubId.takeIf { it >= 0 }
                                        ?: sims.subscriptions.firstOrNull()?.subId
                                        ?: -1
                                }
                                val list = if (subId >= 0) repo.networkBackend.loadApns(subId) else emptyList()
                                Pair(subId, list)
                            }
                            SetApnListScreen(
                                apns = apns,
                                onBack = { navigateBack() },
                                onSelectPreferred = { apn ->
                                    runNetworkAction {
                                        repo.networkBackend.selectPreferredApn(effectiveSubId, apn.id)
                                    }
                                },
                                onEditApn = { apn ->
                                    navigateTo(SettingsRoute.ApnEdit(effectiveSubId, apn.id))
                                },
                                onAddApn = {
                                    navigateTo(SettingsRoute.ApnEdit(effectiveSubId, null))
                                },
                                onResetDefault = {
                                    runNetworkAction {
                                        repo.networkBackend.resetApnsToDefault(effectiveSubId)
                                    }
                                },
                            )
                        }
                        is SettingsRoute.ApnEdit -> {
                            val existing = rememberAsyncState<ApnEntryUi?>(
                                current.subId,
                                current.apnId,
                                networkRevision,
                                initialValue = null,
                                errorLabel = "Couldn’t load access point",
                            ) {
                                if (current.apnId != null && current.subId >= 0) {
                                    repo.networkBackend.loadApns(current.subId)
                                        .firstOrNull { it.id == current.apnId }
                                } else {
                                    null
                                }
                            }
                            SetApnEditScreen(
                                existing = existing,
                                onBack = { navigateBack() },
                                onSave = { entry ->
                                    val res = runNetworkAction {
                                        repo.networkBackend.saveApn(current.subId, entry)
                                    }
                                    if (res.isOk) navigateBack()
                                },
                                onDelete = { id ->
                                    val res = runNetworkAction {
                                        repo.networkBackend.deleteApn(current.subId, id)
                                    }
                                    if (res.isOk) navigateBack()
                                },
                            )
                        }
                        SettingsRoute.Cast -> {
                            val castState = rememberAsyncState(
                                networkRevision,
                                initialValue = CastUi(),
                                errorLabel = "Couldn’t load Cast settings",
                            ) {
                                repo.networkBackend.loadCast()
                            }
                            LaunchedEffect(castState.wirelessDisplayEnabled) {
                                if (castState.supported && castState.wirelessDisplayEnabled) {
                                    withContext(ioDispatcher) { repo.networkBackend.startWifiDisplayScan() }
                                }
                            }
                            SetCastScreen(
                                state = castState,
                                onBack = { navigateBack() },
                                onToggleWirelessDisplay = { on ->
                                    runNetworkAction { repo.networkBackend.setWirelessDisplayEnabled(on) }
                                },
                                onScan = {
                                    runNetworkAction { repo.networkBackend.startWifiDisplayScan() }
                                },
                                onConnect = { dev ->
                                    runNetworkAction { repo.networkBackend.connectWifiDisplay(dev.address) }
                                },
                                onDisconnect = {
                                    runNetworkAction { repo.networkBackend.disconnectWifiDisplay() }
                                },
                                onRename = { dev, alias ->
                                    runNetworkAction {
                                        repo.networkBackend.renameWifiDisplay(dev.address, alias)
                                    }
                                },
                                onForget = { dev ->
                                    runNetworkAction { repo.networkBackend.forgetWifiDisplay(dev.address) }
                                },
                            )
                        }
                        SettingsRoute.Printing -> {
                            val printState = rememberAsyncState(
                                networkRevision,
                                initialValue = PrintingUi(),
                                errorLabel = "Couldn’t load printing settings",
                            ) {
                                repo.networkBackend.loadPrinting()
                            }
                            SetPrintingScreen(
                                state = printState,
                                onBack = { navigateBack() },
                                onOpenService = { svc ->
                                    navigateTo(SettingsRoute.PrintServiceDetail(svc.componentName))
                                },
                                onCancelJob = { job ->
                                    runNetworkAction { repo.networkBackend.cancelPrintJob(job.id) }
                                },
                                onRestartJob = { job ->
                                    runNetworkAction { repo.networkBackend.restartPrintJob(job.id) }
                                },
                            )
                        }
                        is SettingsRoute.PrintServiceDetail -> {
                            val (svc, printers) = rememberAsyncState(
                                current.componentName,
                                networkRevision,
                                initialValue = Pair(
                                    PrintServiceItemUi(
                                        componentName = current.componentName,
                                        label = current.componentName,
                                        enabled = false,
                                    ),
                                    emptyList<DiscoveredPrinterUi>(),
                                ),
                                errorLabel = "Couldn’t load print service",
                            ) {
                                val printState = repo.networkBackend.loadPrinting()
                                val item = printState.services.firstOrNull {
                                    it.componentName == current.componentName
                                } ?: PrintServiceItemUi(
                                    componentName = current.componentName,
                                    label = current.componentName,
                                    enabled = false,
                                )
                                val discovered = if (item.enabled) {
                                    repo.networkBackend.loadDiscoveredPrinters(item.componentName)
                                } else {
                                    emptyList()
                                }
                                Pair(item, discovered)
                            }
                            SetPrintServiceScreen(
                                service = svc,
                                printers = printers,
                                onBack = { navigateBack() },
                                onToggleEnabled = { on ->
                                    runNetworkAction {
                                        repo.networkBackend.setPrintServiceEnabled(svc.componentName, on)
                                    }
                                },
                                onRefreshPrinters = { networkRevision++ },
                                onOpenAddPrinters = {
                                    svc.addPrintersActivityName?.let { act ->
                                        runNetworkAction(refresh = false) {
                                            repo.networkBackend.launchPrintServiceActivity(svc.componentName, act)
                                        }
                                    }
                                },
                                onOpenServiceSettings = {
                                    svc.settingsActivityName?.let { act ->
                                        runNetworkAction(refresh = false) {
                                            repo.networkBackend.launchPrintServiceActivity(svc.componentName, act)
                                        }
                                    }
                                },
                            )
                        }
                        SettingsRoute.Nfc -> {
                            val nfcState = rememberAsyncState(
                                networkRevision,
                                initialValue = NfcUi(),
                                errorLabel = "Couldn’t load NFC settings",
                            ) {
                                repo.networkBackend.loadNfc()
                            }
                            SetNfcScreen(
                                state = nfcState,
                                onBack = { navigateBack() },
                                onToggleNfc = { on ->
                                    runNetworkAction { repo.networkBackend.setNfcEnabled(on) }
                                },
                                onToggleSecureNfc = { on ->
                                    runNetworkAction { repo.networkBackend.setSecureNfcEnabled(on) }
                                },
                                onOpenContactlessPayments = {
                                    runNetworkAction(refresh = false) {
                                        repo.networkBackend.launchWalletRolePicker()
                                    }
                                },
                                onSelectLegacyPayment = { svc ->
                                    runNetworkAction {
                                        repo.networkBackend.setLegacyPaymentService(svc.componentName)
                                    }
                                },
                                onLaunchDeviceEntry = { entry ->
                                    runAction(refresh = false) { repo.launchDeviceSettingsEntry(entry) }
                                },
                            )
                        }
                        SettingsRoute.Bluetooth -> SetConnectedScreen(
                            state = uiState.bluetooth,
                            onBack = { navigateBack() },
                            onForgetDevice = { dev -> runAction { repo.forgetBluetoothDevice(dev.address) } },
                            onScanDevices = { runAction { repo.startBluetoothDiscovery() } },
                            onPairDevice = { dev -> runAction { repo.pairBluetoothDevice(dev.address) } },
                            onToggleBluetooth = { on -> runAction { repo.setBluetoothEnabled(on) } },
                            onToggleNfc = { on -> runAction { repo.setNfcEnabled(on) } },
                            onOpenNfc = { navigateTo(SettingsRoute.Nfc) },
                            onOpenCast = { navigateTo(SettingsRoute.Cast) },
                            onOpenPrinting = { navigateTo(SettingsRoute.Printing) },
                            onOpenQuickShare = {
                                runAction(refresh = false) {
                                    repo.launchQuickShare(uiState.bluetooth.quickShareComponent)
                                }
                            },
                            onOpenUsbPreferences = { navigateTo(SettingsRoute.UsbPreferences) },
                        )
            else -> return false
        }
        return true
    }

    @Composable
    private fun renderAppsAndNotifRoute(current: SettingsRoute): Boolean {
        when (current) {
                        SettingsRoute.Apps -> SetAppsScreen(
                            state = uiState.apps,
                            onBack = { navigateBack() },
                            onOpenApp = { pkg ->
                                navigateTo(SettingsRoute.AppInfo(pkg, repo.appsBackend.myUserId()))
                            },
                            onSeeAllApps = { navigateTo(SettingsRoute.AllApps) },
                            onOpenDefaultApps = {
                                runAction(refresh = false) {
                                    repo.launchAospAction(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
                                }
                            },
                            onOpenScreenTime = { navigateTo(SettingsRoute.Wellbeing) },
                            onOpenUnusedApps = { navigateTo(SettingsRoute.UnusedApps) },
                            onOpenBatteryUsage = { navigateTo(SettingsRoute.BatteryUsage) },
                            onOpenSpecialAccess = { navigateTo(SettingsRoute.SpecialAccess) },
                            onOpenSandboxedGooglePlay = { navigateTo(SettingsRoute.SandboxedGooglePlay) },
                        )
                        SettingsRoute.AllApps -> {
                            val selectedUser = if (allAppsUserId >= 0) allAppsUserId else repo.appsBackend.myUserId()
                            val allAppsState = rememberAsyncState(
                                appsRevision,
                                selectedUser,
                                allAppsFilter,
                                allAppsSort,
                                allAppsShowSystem,
                                initialValue = AllAppsState(selectedUserId = selectedUser),
                                errorLabel = "Couldn’t load installed apps",
                            ) {
                                repo.appsBackend.loadAllAppsState(
                                    selectedUserId = selectedUser,
                                    filter = allAppsFilter,
                                    sort = allAppsSort,
                                    showSystem = allAppsShowSystem,
                                )
                            }
                            SetAllAppsScreen(
                                state = allAppsState,
                                onBack = { navigateBack() },
                                onSelectProfile = { uid -> allAppsUserId = uid },
                                onSelectFilter = { filter -> allAppsFilter = filter },
                                onSelectSort = { sort -> allAppsSort = sort },
                                onToggleShowSystem = { show -> allAppsShowSystem = show },
                                onOpenApp = { pkg, userId ->
                                    navigateTo(SettingsRoute.AppInfo(pkg, userId))
                                },
                                onResetAppPreferences = {
                                    runAppsAction { repo.appsBackend.resetAppPreferences(allAppsState.selectedUserId) }
                                },
                            )
                        }
                        is SettingsRoute.AppInfo -> {
                            val appInfoState = rememberAsyncState(
                                current,
                                appsRevision,
                                notifRevision,
                                initialValue = AppInfoState(
                                    packageName = current.packageName,
                                    userId = current.userId,
                                    label = current.packageName,
                                ),
                                errorLabel = "Couldn’t load app info",
                            ) {
                                repo.appsBackend.loadAppInfoState(current.packageName, current.userId)
                            }
                            SetAppInfoScreen(
                                state = appInfoState,
                                onBack = { navigateBack() },
                                onOpenApp = {
                                    runAppsAction(refresh = false) {
                                        repo.appsBackend.launchApp(current.packageName, current.userId)
                                    }
                                },
                                onUninstall = {
                                    runAppsAction(refresh = false) {
                                        repo.appsBackend.uninstallApp(current.packageName, current.userId)
                                    }
                                },
                                onDisable = {
                                    runAppsAction {
                                        repo.appsBackend.setAppEnabled(current.packageName, current.userId, enabled = false)
                                    }
                                },
                                onEnable = {
                                    runAppsAction {
                                        repo.appsBackend.setAppEnabled(current.packageName, current.userId, enabled = true)
                                    }
                                },
                                onForceStop = {
                                    runAppsAction {
                                        repo.appsBackend.forceStopApp(
                                            current.packageName,
                                            appInfoState.uid,
                                            current.userId,
                                        )
                                    }
                                },
                                onUninstallUpdates = {
                                    runAppsAction(refresh = false) {
                                        repo.appsBackend.uninstallApp(
                                            current.packageName,
                                            current.userId,
                                            forAllUsers = false,
                                        )
                                    }
                                },
                                onUninstallForAllUsers = {
                                    runAppsAction(refresh = false) {
                                        repo.appsBackend.uninstallApp(
                                            current.packageName,
                                            current.userId,
                                            forAllUsers = true,
                                        )
                                    }
                                },
                                onAllowRestrictedSettings = {
                                    runAppsAction {
                                        repo.appsBackend.allowRestrictedSettings(current.packageName, appInfoState.uid)
                                    }
                                },
                                onOpenInAppSettings = {
                                    runAppsAction(refresh = false) {
                                        repo.appsBackend.launchInAppSettings(current.packageName, current.userId)
                                    }
                                },
                                onOpenNotifications = {
                                    showAllChannelsForPkg = null
                                    navigateTo(
                                        SettingsRoute.AppNotificationDetail(
                                            packageName = current.packageName,
                                            uid = appInfoState.uid,
                                        ),
                                    )
                                },
                                onOpenPermissions = {
                                    runAppsAction(refresh = false) {
                                        repo.appsBackend.launchManagePermissions(current.packageName, current.userId)
                                    }
                                },
                                onOpenStorage = {
                                    navigateTo(SettingsRoute.AppStorage(current.packageName, current.userId))
                                },
                                onOpenDataUsage = {
                                    navigateTo(SettingsRoute.AppDataUsage(current.packageName, current.userId))
                                },
                                onOpenScreenTime = { navigateTo(SettingsRoute.Wellbeing) },
                                onOpenBattery = {
                                    navigateTo(SettingsRoute.AppBattery(current.packageName, current.userId))
                                },
                                onOpenAppLanguage = {
                                    navigateTo(SettingsRoute.AppLanguage(current.packageName, current.userId))
                                },
                                onOpenOpenByDefault = {
                                    navigateTo(SettingsRoute.AppOpenByDefault(current.packageName, current.userId))
                                },
                                onToggleHibernation = { checked ->
                                    runAppsAction {
                                        repo.appsBackend.setHibernationSwitch(
                                            current.packageName,
                                            appInfoState.uid,
                                            current.userId,
                                            checked,
                                        )
                                    }
                                },
                                onOpenSpecialAccessDetail = { type ->
                                    navigateTo(
                                        SettingsRoute.SpecialAccessDetail(
                                            type = type,
                                            packageName = current.packageName,
                                            userId = current.userId,
                                        ),
                                    )
                                },
                            )
                        }
                        is SettingsRoute.AppStorage -> {
                            val storageState = rememberAsyncState(
                                current,
                                appsRevision,
                                initialValue = AppStorageState(
                                    packageName = current.packageName,
                                    userId = current.userId,
                                ),
                                errorLabel = "Couldn’t load app storage",
                            ) {
                                repo.appsBackend.loadAppStorageState(current.packageName, current.userId)
                            }
                            SetAppStorageScreen(
                                state = storageState,
                                onBack = { navigateBack() },
                                onClearStorage = {
                                    runAppsAction {
                                        repo.appsBackend.clearAppStorage(current.packageName, current.userId)
                                    }
                                },
                                onManageSpace = {
                                    runAppsAction(refresh = false) {
                                        repo.appsBackend.launchManageSpace(current.packageName, current.userId)
                                    }
                                },
                                onClearCache = {
                                    runAppsAction {
                                        repo.appsBackend.clearAppCache(current.packageName, current.userId)
                                    }
                                },
                            )
                        }
                        is SettingsRoute.AppDataUsage -> {
                            val dataState = rememberAsyncState(
                                current,
                                appsRevision,
                                initialValue = AppDataUsageState(
                                    packageName = current.packageName,
                                    userId = current.userId,
                                ),
                                errorLabel = "Couldn’t load app data usage",
                            ) {
                                repo.appsBackend.loadAppDataUsageState(current.packageName, current.userId)
                            }
                            SetAppDataUsageScreen(
                                state = dataState,
                                onBack = { navigateBack() },
                                onToggleBackgroundData = { allowed ->
                                    runAppsAction {
                                        repo.appsBackend.setBackgroundDataAllowed(dataState.uid, allowed)
                                    }
                                },
                                onToggleUnrestrictedData = { allowed ->
                                    runAppsAction {
                                        repo.appsBackend.setUnrestrictedDataAllowed(dataState.uid, allowed)
                                    }
                                },
                            )
                        }
                        is SettingsRoute.AppBattery -> {
                            val batteryState = rememberAsyncState(
                                current,
                                appsRevision,
                                initialValue = AppBatteryState(
                                    packageName = current.packageName,
                                    userId = current.userId,
                                ),
                                errorLabel = "Couldn’t load app battery usage",
                            ) {
                                repo.appsBackend.loadAppBatteryState(current.packageName, current.userId)
                            }
                            SetAppBatteryScreen(
                                state = batteryState,
                                onBack = { navigateBack() },
                                onToggleAllowBackground = { allow ->
                                    val nextMode = if (allow) {
                                        AppsSettingsLogic.BatteryOptimizationMode.OPTIMIZED
                                    } else {
                                        AppsSettingsLogic.BatteryOptimizationMode.RESTRICTED
                                    }
                                    runAppsAction {
                                        repo.appsBackend.setBatteryOptimizationMode(
                                            current.packageName,
                                            batteryState.uid,
                                            nextMode,
                                        )
                                    }
                                },
                                onSelectMode = { mode ->
                                    runAppsAction {
                                        repo.appsBackend.setBatteryOptimizationMode(
                                            current.packageName,
                                            batteryState.uid,
                                            mode,
                                        )
                                    }
                                },
                            )
                        }
                        is SettingsRoute.AppOpenByDefault -> {
                            val openState = rememberAsyncState(
                                current,
                                appsRevision,
                                initialValue = AppOpenByDefaultState(
                                    packageName = current.packageName,
                                    userId = current.userId,
                                ),
                                errorLabel = "Couldn’t load default links",
                            ) {
                                repo.appsBackend.loadAppOpenByDefaultState(current.packageName, current.userId)
                            }
                            SetAppOpenByDefaultScreen(
                                state = openState,
                                onBack = { navigateBack() },
                                onToggleOpenSupportedLinks = { allowed ->
                                    runAppsAction {
                                        repo.appsBackend.setDomainLinkHandlingAllowed(
                                            current.packageName,
                                            current.userId,
                                            allowed,
                                        )
                                    }
                                },
                                onToggleDomain = { domain, selected ->
                                    runAppsAction {
                                        repo.appsBackend.setDomainSelected(
                                            current.packageName,
                                            current.userId,
                                            domain,
                                            selected,
                                        )
                                    }
                                },
                                onClearDefaults = {
                                    runAppsAction {
                                        repo.appsBackend.clearDefaultPreferences(current.packageName, current.userId)
                                    }
                                },
                            )
                        }
                        is SettingsRoute.AppLanguage -> {
                            val langState = rememberAsyncState(
                                current,
                                appsRevision,
                                initialValue = AppLanguageState(
                                    packageName = current.packageName,
                                    userId = current.userId,
                                ),
                                errorLabel = "Couldn’t load app language",
                            ) {
                                repo.appsBackend.loadAppLanguageState(current.packageName, current.userId)
                            }
                            SetAppLanguageScreen(
                                state = langState,
                                onBack = { navigateBack() },
                                onSelectLocale = { tag ->
                                    runAppsAction {
                                        repo.appsBackend.setAppLanguage(current.packageName, current.userId, tag)
                                    }
                                },
                            )
                        }
                        SettingsRoute.UnusedApps -> {
                            val unusedState = rememberAsyncState(
                                appsRevision,
                                initialValue = UnusedAppsState(),
                                errorLabel = "Couldn’t load unused apps",
                            ) {
                                repo.appsBackend.loadUnusedAppsState()
                            }
                            SetUnusedAppsScreen(
                                state = unusedState,
                                onBack = { navigateBack() },
                                onOpenApp = { pkg, userId ->
                                    navigateTo(SettingsRoute.AppInfo(pkg, userId))
                                },
                                onUninstallApp = { pkg, userId ->
                                    runAppsAction(refresh = false) {
                                        repo.appsBackend.uninstallApp(pkg, userId)
                                    }
                                },
                                onRemoveFromUnused = { pkg, userId ->
                                    runAppsAction {
                                        repo.appsBackend.removeFromUnused(pkg, userId)
                                    }
                                },
                            )
                        }
                        SettingsRoute.SpecialAccess -> {
                            val overviewState = rememberAsyncState(
                                appsRevision,
                                initialValue = SpecialAccessOverviewState(),
                                errorLabel = "Couldn’t load special app access",
                            ) {
                                repo.appsBackend.loadSpecialAccessOverview()
                            }
                            SetSpecialAccessScreen(
                                state = overviewState,
                                onBack = { navigateBack() },
                                onOpenCategory = { type ->
                                    navigateTo(SettingsRoute.SpecialAccessList(type))
                                },
                            )
                        }
                        is SettingsRoute.SpecialAccessList -> {
                            val selectedUser = if (specialAccessUserId >= 0) {
                                specialAccessUserId
                            } else {
                                repo.appsBackend.myUserId()
                            }
                            val listState = rememberAsyncState(
                                current,
                                appsRevision,
                                selectedUser,
                                specialAccessShowSystem,
                                initialValue = SpecialAccessListState(
                                    type = current.type,
                                    title = current.type.title,
                                ),
                                errorLabel = "Couldn’t load special access list",
                            ) {
                                repo.appsBackend.loadSpecialAccessList(
                                    type = current.type,
                                    selectedUserId = selectedUser,
                                    showSystem = specialAccessShowSystem,
                                )
                            }
                            SetSpecialAccessListScreen(
                                state = listState,
                                onBack = { navigateBack() },
                                onSelectProfile = { uid -> specialAccessUserId = uid },
                                onToggleShowSystem = { show -> specialAccessShowSystem = show },
                                onOpenApp = { pkg, userId ->
                                    navigateTo(SettingsRoute.SpecialAccessDetail(current.type, pkg, userId))
                                },
                            )
                        }
                        is SettingsRoute.SpecialAccessDetail -> {
                            val detailState = rememberAsyncState(
                                current,
                                appsRevision,
                                initialValue = SpecialAccessDetailState(
                                    type = current.type,
                                    title = current.type.title,
                                    switchTitle = current.type.switchTitle,
                                    footerText = current.type.footerText,
                                    packageName = current.packageName,
                                    uid = -1,
                                    userId = current.userId,
                                    appLabel = current.packageName,
                                ),
                                errorLabel = "Couldn’t load special access details",
                            ) {
                                repo.appsBackend.loadSpecialAccessDetail(
                                    type = current.type,
                                    packageName = current.packageName,
                                    userId = current.userId,
                                )
                            }
                            SetSpecialAccessDetailScreen(
                                state = detailState,
                                onBack = { navigateBack() },
                                onToggleAllowed = { allowed ->
                                    runAppsAction {
                                        repo.appsBackend.setSpecialAccessAllowed(
                                            type = current.type,
                                            packageName = current.packageName,
                                            uid = detailState.uid,
                                            allowed = allowed,
                                        )
                                    }
                                },
                            )
                        }
                        SettingsRoute.Notifications -> SetNotificationsScreen(
                            state = uiState.notifications,
                            dndOn = uiState.silenceOn,
                            onBack = { navigateBack() },
                            onOpenAppNotifications = { navigateTo(SettingsRoute.AppNotifications) },
                            onOpenNotificationHistory = { navigateTo(SettingsRoute.NotificationHistory) },
                            onOpenConversations = { navigateTo(SettingsRoute.Conversations) },
                            onOpenBubbles = { navigateTo(SettingsRoute.Bubbles) },
                            onOpenLockScreenNotifications = { navigateTo(SettingsRoute.LockScreenNotifications) },
                            onToggleSensitive = { on -> runAction { repo.setSensitiveNotifications(on) } },
                            onOpenDnd = { navigateTo(SettingsRoute.DND) },
                            onToggleSnooze = { on -> runAction { repo.setAllowNotificationSnoozing(on) } },
                            onToggleDot = { on -> runAction { repo.setNotificationDot(on) } },
                            onToggleHideSilent = { on -> runAction { repo.setHideSilentNotifications(on) } },
                            onToggleFlash = { on -> runAction { repo.setFlashNotifications(on) } },
                        )
                        SettingsRoute.AppNotifications -> SetAppNotificationsScreen(
                            state = uiState.notifications,
                            onBack = { navigateBack() },
                            onOpenApp = { app ->
                                showAllChannelsForPkg = null
                                navigateTo(
                                    SettingsRoute.AppNotificationDetail(
                                        packageName = app.packageName,
                                        uid = app.uid,
                                    ),
                                )
                            },
                            onToggleApp = { app, on ->
                                runNotifAction {
                                    repo.notificationsBackend.setAppNotificationsEnabled(app.packageName, app.uid, on)
                                }
                            },
                        )
                        is SettingsRoute.AppNotificationDetail -> {
                            val showAll = showAllChannelsForPkg == current.packageName
                            val appDetail = rememberAsyncState(
                                current,
                                notifRevision,
                                showAll,
                                initialValue = AppNotificationDetailState(
                                    packageName = current.packageName,
                                    uid = current.uid,
                                    appLabel = current.packageName,
                                ),
                                errorLabel = "Couldn’t load app notifications",
                            ) {
                                repo.notificationsBackend.loadAppNotificationDetail(
                                    packageName = current.packageName,
                                    requestedUid = current.uid,
                                    showAllChannels = showAll,
                                    highlightChannelId = current.highlightChannelId,
                                    highlightConversationId = current.highlightConversationId,
                                )
                            }
                            SetAppNotificationDetailScreen(
                                state = appDetail,
                                onBack = { navigateBack() },
                                onToggleAppNotifications = { on ->
                                    runNotifAction {
                                        repo.notificationsBackend.setAppNotificationsEnabled(
                                            appDetail.packageName,
                                            appDetail.uid,
                                            on,
                                        )
                                    }
                                },
                                onToggleGroupBlocked = { groupId, blocked ->
                                    runNotifAction {
                                        repo.notificationsBackend.setChannelGroupBlocked(
                                            appDetail.packageName,
                                            appDetail.uid,
                                            groupId,
                                            blocked,
                                        )
                                    }
                                },
                                onToggleChannel = { channelId, on ->
                                    runNotifAction {
                                        repo.notificationsBackend.setChannelEnabled(
                                            appDetail.packageName,
                                            appDetail.uid,
                                            channelId,
                                            conversationId = null,
                                            enabled = on,
                                        )
                                    }
                                },
                                onOpenChannel = { channelId, convoId ->
                                    navigateTo(
                                        SettingsRoute.ChannelNotificationDetail(
                                            packageName = appDetail.packageName,
                                            uid = appDetail.uid,
                                            channelId = channelId,
                                            conversationId = convoId,
                                        ),
                                    )
                                },
                                onShowAllChannels = {
                                    showAllChannelsForPkg = current.packageName
                                },
                                onToggleDefaultAllowSound = { allow ->
                                    runNotifAction {
                                        repo.notificationsBackend.setDefaultChannelAllowSound(
                                            appDetail.packageName,
                                            appDetail.uid,
                                            allow,
                                        )
                                    }
                                },
                                onSelectDefaultVisibility = { vis ->
                                    val def = appDetail.defaultChannel
                                    if (def != null) {
                                        runNotifAction {
                                            repo.notificationsBackend.setChannelLockScreenVisibility(
                                                appDetail.packageName,
                                                appDetail.uid,
                                                NotificationSettingsLogic.DEFAULT_CHANNEL_ID,
                                                null,
                                                vis,
                                                def.globalVisibility,
                                            )
                                        }
                                    }
                                },
                                onToggleDefaultOverrideDnd = { bypass ->
                                    runNotifAction {
                                        repo.notificationsBackend.setChannelBypassDnd(
                                            appDetail.packageName,
                                            appDetail.uid,
                                            NotificationSettingsLogic.DEFAULT_CHANNEL_ID,
                                            null,
                                            bypass,
                                        )
                                    }
                                },
                                onToggleAppBadge = { show ->
                                    runNotifAction {
                                        repo.notificationsBackend.setAppShowBadge(
                                            appDetail.packageName,
                                            appDetail.uid,
                                            show,
                                        )
                                    }
                                },
                                onOpenAppBubbles = {
                                    navigateTo(
                                        SettingsRoute.AppBubblesDetail(
                                            packageName = appDetail.packageName,
                                            uid = appDetail.uid,
                                        ),
                                    )
                                },
                                onOpenAdditionalSettings = {
                                    runNotifAction(refresh = false) {
                                        repo.notificationsBackend.launchAdditionalAppSettings(appDetail.packageName)
                                    }
                                },
                            )
                        }
                        is SettingsRoute.ChannelNotificationDetail -> {
                            val channelState = rememberAsyncState(
                                current,
                                notifRevision,
                                initialValue = ChannelNotificationState(
                                    packageName = current.packageName,
                                    uid = current.uid,
                                    channelId = current.channelId,
                                    conversationId = current.conversationId,
                                ),
                                errorLabel = "Couldn’t load notification category",
                            ) {
                                repo.notificationsBackend.loadChannelDetail(
                                    packageName = current.packageName,
                                    requestedUid = current.uid,
                                    channelId = current.channelId,
                                    conversationId = current.conversationId,
                                )
                            }
                            SetChannelNotificationScreen(
                                state = channelState,
                                onBack = { navigateBack() },
                                onToggleChannelEnabled = { on ->
                                    runNotifAction {
                                        repo.notificationsBackend.setChannelEnabled(
                                            channelState.packageName,
                                            channelState.uid,
                                            channelState.channelId,
                                            channelState.conversationId,
                                            on,
                                        )
                                    }
                                },
                                onSelectAlertMode = { mode ->
                                    runNotifAction {
                                        repo.notificationsBackend.setChannelAlertMode(
                                            channelState.packageName,
                                            channelState.uid,
                                            channelState.channelId,
                                            channelState.conversationId,
                                            mode,
                                        )
                                    }
                                },
                                onSelectConversationPriority = { mode ->
                                    val cid = channelState.conversationId
                                    if (!cid.isNullOrEmpty()) {
                                        runNotifAction {
                                            repo.notificationsBackend.setConversationPriority(
                                                channelState.packageName,
                                                channelState.uid,
                                                channelState.channelId,
                                                cid,
                                                mode,
                                            )
                                        }
                                    }
                                },
                                onTogglePopOnScreen = { pop ->
                                    runNotifAction {
                                        repo.notificationsBackend.setChannelPopOnScreen(
                                            channelState.packageName,
                                            channelState.uid,
                                            channelState.channelId,
                                            channelState.conversationId,
                                            pop,
                                        )
                                    }
                                },
                                onToggleMinimized = { min ->
                                    runNotifAction {
                                        repo.notificationsBackend.setChannelMinimized(
                                            channelState.packageName,
                                            channelState.uid,
                                            channelState.channelId,
                                            channelState.conversationId,
                                            min,
                                        )
                                    }
                                },
                                onPickSound = {
                                    pendingSoundChannel = current
                                    try {
                                        ringtonePickerLauncher.launch(
                                            repo.notificationsBackend.createSoundPickerIntent(channelState),
                                        )
                                    } catch (e: Throwable) {
                                        pendingSoundChannel = null
                                        reportResult(SettingsActionResult.failed("Couldn’t open sound picker", e))
                                    }
                                },
                                onToggleVibration = { vib ->
                                    runNotifAction {
                                        repo.notificationsBackend.setChannelVibration(
                                            channelState.packageName,
                                            channelState.uid,
                                            channelState.channelId,
                                            channelState.conversationId,
                                            vib,
                                        )
                                    }
                                },
                                onToggleLights = { lights ->
                                    runNotifAction {
                                        repo.notificationsBackend.setChannelLights(
                                            channelState.packageName,
                                            channelState.uid,
                                            channelState.channelId,
                                            channelState.conversationId,
                                            lights,
                                        )
                                    }
                                },
                                onSelectLockScreenVisibility = { vis ->
                                    runNotifAction {
                                        repo.notificationsBackend.setChannelLockScreenVisibility(
                                            channelState.packageName,
                                            channelState.uid,
                                            channelState.channelId,
                                            channelState.conversationId,
                                            vis,
                                            channelState.globalVisibility,
                                        )
                                    }
                                },
                                onToggleBadge = { show ->
                                    runNotifAction {
                                        repo.notificationsBackend.setChannelShowBadge(
                                            channelState.packageName,
                                            channelState.uid,
                                            channelState.channelId,
                                            channelState.conversationId,
                                            show,
                                        )
                                    }
                                },
                                onToggleOverrideDnd = { bypass ->
                                    runNotifAction {
                                        repo.notificationsBackend.setChannelBypassDnd(
                                            channelState.packageName,
                                            channelState.uid,
                                            channelState.channelId,
                                            channelState.conversationId,
                                            bypass,
                                        )
                                    }
                                },
                                onToggleBubbleConversation = { allow ->
                                    val cid = channelState.conversationId
                                    if (!cid.isNullOrEmpty()) {
                                        runNotifAction {
                                            repo.notificationsBackend.setConversationAllowBubbles(
                                                channelState.packageName,
                                                channelState.uid,
                                                channelState.channelId,
                                                cid,
                                                allow,
                                            )
                                        }
                                    }
                                },
                                onOpenAppBubbles = {
                                    navigateTo(
                                        SettingsRoute.AppBubblesDetail(
                                            packageName = channelState.packageName,
                                            uid = channelState.uid,
                                        ),
                                    )
                                },
                                onDemoteConversation = {
                                    val cid = channelState.conversationId
                                    if (!cid.isNullOrEmpty()) {
                                        val ok = runNotifAction {
                                            repo.notificationsBackend.setConversationDemoted(
                                                channelState.packageName,
                                                channelState.uid,
                                                channelState.channelId,
                                                cid,
                                                demoted = true,
                                            )
                                        }
                                        if (ok) navigateBack()
                                    }
                                },
                                onPromoteConversation = {
                                    val cid = channelState.conversationId
                                    if (!cid.isNullOrEmpty()) {
                                        val ok = runNotifAction {
                                            repo.notificationsBackend.setConversationDemoted(
                                                channelState.packageName,
                                                channelState.uid,
                                                channelState.channelId,
                                                cid,
                                                demoted = false,
                                            )
                                        }
                                        if (ok) navigateBack()
                                    }
                                },
                            )
                        }
                        SettingsRoute.NotificationHistory -> {
                            val historyState = rememberAsyncState(
                                notifRevision,
                                historySnoozed,
                                historyLiveDismissed,
                                initialValue = NotificationHistoryState(),
                                errorLabel = "Couldn’t load notification history",
                            ) {
                                repo.notificationsBackend.loadNotificationHistory(
                                    snoozedSbns = historySnoozed,
                                    liveDismissedSbns = historyLiveDismissed,
                                )
                            }
                            DisposableEffect(historyState.enabled) {
                                val handle = if (historyState.enabled) {
                                    repo.notificationsBackend.registerHistoryListener { snoozed, dismissed ->
                                        mainHandler.post {
                                            historySnoozed = snoozed
                                            historyLiveDismissed = dismissed
                                        }
                                    }
                                } else {
                                    null
                                }
                                onDispose { handle?.unregister() }
                            }
                            SetNotificationHistoryScreen(
                                state = historyState,
                                onBack = { navigateBack() },
                                onToggleHistory = { enabled ->
                                    val ok = runNotifAction {
                                        repo.notificationsBackend.setNotificationHistoryEnabled(enabled)
                                    }
                                    if (ok && !enabled) {
                                        historySnoozed = emptyList()
                                        historyLiveDismissed = emptyList()
                                    }
                                },
                                onOpenItem = { item ->
                                    if (!item.channelId.isNullOrBlank()) {
                                        navigateTo(
                                            SettingsRoute.ChannelNotificationDetail(
                                                packageName = item.packageName,
                                                uid = item.uid,
                                                channelId = item.channelId,
                                                conversationId = item.conversationId,
                                            ),
                                        )
                                    } else {
                                        navigateTo(
                                            SettingsRoute.AppNotificationDetail(
                                                packageName = item.packageName,
                                                uid = item.uid,
                                            ),
                                        )
                                    }
                                },
                            )
                        }
                        SettingsRoute.Conversations -> {
                            val convoState = rememberAsyncState(
                                notifRevision,
                                initialValue = ConversationsState(),
                                errorLabel = "Couldn’t load conversations",
                            ) {
                                repo.notificationsBackend.loadConversationsState()
                            }
                            SetConversationsScreen(
                                state = convoState,
                                onBack = { navigateBack() },
                                onOpenConversation = { entry ->
                                    navigateTo(
                                        SettingsRoute.ChannelNotificationDetail(
                                            packageName = entry.packageName,
                                            uid = entry.uid,
                                            channelId = entry.channelId,
                                            conversationId = entry.conversationId,
                                        ),
                                    )
                                },
                                onOpenRecentConversation = { entry ->
                                    val ok = runNotifAction {
                                        repo.notificationsBackend.materializeRecentConversationChannel(entry)
                                    }
                                    if (ok) {
                                        navigateTo(
                                            SettingsRoute.ChannelNotificationDetail(
                                                packageName = entry.packageName,
                                                uid = entry.uid,
                                                channelId = entry.parentChannelId,
                                                conversationId = entry.conversationId,
                                            ),
                                        )
                                    }
                                },
                                onRemoveRecent = { entry ->
                                    runNotifAction {
                                        repo.notificationsBackend.removeRecentConversation(entry)
                                    }
                                },
                                onClearAllRecent = {
                                    runNotifAction {
                                        repo.notificationsBackend.removeAllRecentConversations()
                                    }
                                },
                            )
                        }
                        SettingsRoute.Bubbles -> {
                            val bubblesState = rememberAsyncState(
                                notifRevision,
                                initialValue = BubblesState(),
                                errorLabel = "Couldn’t load bubbles settings",
                            ) {
                                repo.notificationsBackend.loadBubblesState()
                            }
                            SetBubblesScreen(
                                state = bubblesState,
                                onBack = { navigateBack() },
                                onToggleGlobalBubbles = { on ->
                                    runNotifAction {
                                        repo.notificationsBackend.setBubblesGloballyEnabled(on)
                                    }
                                },
                                onOpenAppBubbles = { app ->
                                    navigateTo(
                                        SettingsRoute.AppBubblesDetail(
                                            packageName = app.packageName,
                                            uid = app.uid,
                                        ),
                                    )
                                },
                            )
                        }
                        is SettingsRoute.AppBubblesDetail -> {
                            val appBubblesState = rememberAsyncState(
                                current,
                                notifRevision,
                                initialValue = AppBubblesState(
                                    packageName = current.packageName,
                                    uid = current.uid,
                                    appLabel = current.packageName,
                                ),
                                errorLabel = "Couldn’t load app bubbles settings",
                            ) {
                                repo.notificationsBackend.loadAppBubblesState(
                                    packageName = current.packageName,
                                    requestedUid = current.uid,
                                )
                            }
                            SetAppBubblesScreen(
                                state = appBubblesState,
                                onBack = { navigateBack() },
                                onSelectPreference = { pref ->
                                    runNotifAction {
                                        repo.notificationsBackend.setAppBubblePreference(
                                            appBubblesState.packageName,
                                            appBubblesState.uid,
                                            pref,
                                        )
                                    }
                                },
                                onResetConversationBubble = { entry ->
                                    runNotifAction {
                                        repo.notificationsBackend.resetConversationBubbleOverride(entry)
                                    }
                                },
                            )
                        }
                        SettingsRoute.LockScreenNotifications -> {
                            val lockNotifState = rememberAsyncState(
                                notifRevision,
                                initialValue = LockScreenNotificationsState(),
                                errorLabel = "Couldn’t load lock screen notifications",
                            ) {
                                repo.notificationsBackend.loadLockScreenNotificationsState()
                            }
                            SetLockScreenNotificationsScreen(
                                state = lockNotifState,
                                onBack = { navigateBack() },
                                onToggleShowNotifications = { on ->
                                    runNotifAction {
                                        repo.notificationsBackend.setLockScreenShowNotifications(on)
                                    }
                                },
                                onToggleShowSilent = { on ->
                                    runNotifAction {
                                        repo.notificationsBackend.setLockScreenShowSilent(on)
                                    }
                                },
                                onToggleShowSensitive = { on ->
                                    runNotifAction {
                                        repo.notificationsBackend.setLockScreenShowSensitive(on)
                                    }
                                },
                                onToggleShowSeen = { on ->
                                    runNotifAction {
                                        repo.notificationsBackend.setLockScreenShowSeen(on)
                                    }
                                },
                            )
                        }
            else -> return false
        }
        return true
    }

    @Composable
    private fun renderDeviceAndA11yRoute(current: SettingsRoute): Boolean {
        when (current) {
                        SettingsRoute.Battery -> SetBatteryScreen(
                            state = uiState.battery,
                            onBack = { navigateBack() },
                            onOpenBatteryUsage = { navigateTo(SettingsRoute.BatteryUsage) },
                            onOpenBatterySaver = { navigateTo(SettingsRoute.BatterySaver) },
                            onToggleBatterySaver = { on -> runAction { repo.setBatterySaver(on) } },
                            onToggleAdaptiveBattery = { on -> runAction { repo.setAdaptiveBattery(on) } },
                            onToggleBatteryPercentage = { on -> runAction { repo.setBatteryPercentage(on) } },
                            onToggleAdaptiveCharging = {},
                        )
                        SettingsRoute.BatteryUsage -> SetBatteryUsageScreen(
                            state = uiState.battery,
                            onBack = { navigateBack() },
                            onOpenAppBattery = { pkg, uid ->
                                val userId = if (uid >= 0) UserHandle.getUserId(uid) else repo.appsBackend.myUserId()
                                navigateTo(SettingsRoute.AppBattery(pkg, userId))
                            },
                        )
                        SettingsRoute.BatterySaver -> {
                            val bsState = rememberAsyncState(
                                systemRevision,
                                initialValue = BatterySaverUiState(),
                                errorLabel = "Couldn’t load Battery Saver",
                            ) {
                                repo.systemBackend.loadBatterySaver()
                            }
                            SetBatterySaverScreen(
                                state = bsState,
                                onBack = { navigateBack() },
                                onToggleBatterySaver = { on ->
                                    runSystemAction { repo.systemBackend.setBatterySaverEnabled(on) }
                                },
                                onSelectScheduleMode = { mode, level ->
                                    runSystemAction { repo.systemBackend.setBatterySaverSchedule(mode, level) }
                                },
                                onTriggerLevelChange = { level ->
                                    runSystemAction {
                                        repo.systemBackend.setBatterySaverSchedule(
                                            SystemSettingsLogic.BatterySaverScheduleMode.PERCENTAGE,
                                            level,
                                        )
                                    }
                                },
                                onToggleStickyAutoDisable = { on ->
                                    runSystemAction { repo.systemBackend.setBatterySaverStickyAutoDisable(on) }
                                },
                            )
                        }
                        SettingsRoute.Storage -> SetStorageScreen(
                            state = uiState.storage,
                            onBack = { navigateBack() },
                            onOpenCategory = { cat ->
                                when (cat.key) {
                                    "apps", "games" -> {
                                        allAppsSort = AppsSettingsLogic.AllAppsSort.SIZE
                                        navigateTo(SettingsRoute.AllApps)
                                    }
                                    "images" -> runSystemAction(refresh = false) {
                                        repo.systemBackend.launchStorageCategoryDocuments("images_root")
                                    }
                                    "videos" -> runSystemAction(refresh = false) {
                                        repo.systemBackend.launchStorageCategoryDocuments("videos_root")
                                    }
                                    "audio" -> runSystemAction(refresh = false) {
                                        repo.systemBackend.launchStorageCategoryDocuments("audio_root")
                                    }
                                    "documents" -> runSystemAction(refresh = false) {
                                        repo.systemBackend.launchStorageCategoryDocuments("documents_root")
                                    }
                                    else -> {}
                                }
                            },
                            onOpenTrash = { navigateTo(SettingsRoute.StorageTrash) },
                            onOpenFreeUpSpace = {
                                lifecycle.coroutineScope.launch {
                                    val canManage = withContext(ioDispatcher) {
                                        repo.systemBackend.loadStorageOverview().canLaunchManageStorage
                                    }
                                    if (canManage) {
                                        runSystemAction(refresh = false) { repo.systemBackend.launchManageStorage() }
                                    } else {
                                        allAppsSort = AppsSettingsLogic.AllAppsSort.SIZE
                                        navigateTo(SettingsRoute.AllApps)
                                    }
                                }
                            },
                            onToggleStorageManager = { on -> runAction { repo.setStorageManagerEnabled(on) } },
                        )
                        SettingsRoute.StorageTrash -> {
                            val trashState = rememberAsyncState(
                                systemRevision,
                                initialValue = StorageTrashUiState(),
                                errorLabel = "Couldn’t load trash",
                            ) {
                                repo.systemBackend.loadStorageTrash()
                            }
                            SetStorageTrashScreen(
                                state = trashState,
                                onBack = { navigateBack() },
                                onEmptyTrash = {
                                    runSystemAction { repo.systemBackend.emptyStorageTrash() }
                                },
                                onOpenExternalTrash = {
                                    runSystemAction(refresh = false) { repo.systemBackend.launchExternalTrash() }
                                },
                            )
                        }
                        SettingsRoute.Sound -> SetSoundScreen(
                            state = uiState.sound,
                            dndOn = uiState.silenceOn,
                            onBack = { navigateBack() },
                            onMediaChange = { pct ->
                                runSliderAction(
                                    action = { repo.setStreamPercent(AudioManager.STREAM_MUSIC, pct) },
                                    optimistic = {
                                        uiState = uiState.copy(sound = uiState.sound.copy(mediaPercent = pct))
                                    },
                                )
                            },
                            onCallChange = { pct ->
                                runSliderAction(
                                    action = { repo.setStreamPercent(AudioManager.STREAM_VOICE_CALL, pct) },
                                    optimistic = {
                                        uiState = uiState.copy(sound = uiState.sound.copy(callPercent = pct))
                                    },
                                )
                            },
                            onRingingChange = { pct ->
                                runSliderAction(
                                    action = { repo.setStreamPercent(AudioManager.STREAM_RING, pct) },
                                    optimistic = {
                                        uiState = uiState.copy(sound = uiState.sound.copy(ringingPercent = pct))
                                    },
                                )
                            },
                            onAlarmsChange = { pct ->
                                runSliderAction(
                                    action = { repo.setStreamPercent(AudioManager.STREAM_ALARM, pct) },
                                    optimistic = {
                                        uiState = uiState.copy(sound = uiState.sound.copy(alarmsPercent = pct))
                                    },
                                )
                            },
                            onOpenDnd = { navigateTo(SettingsRoute.DND) },
                            onPickRingtone = {
                                launchSystemRingtonePicker(RingtoneManager.TYPE_RINGTONE, "Phone ringtone")
                            },
                            onPickNotificationSound = {
                                launchSystemRingtonePicker(
                                    RingtoneManager.TYPE_NOTIFICATION,
                                    "Default notification sound",
                                )
                            },
                            onPickAlarmSound = {
                                launchSystemRingtonePicker(RingtoneManager.TYPE_ALARM, "Default alarm sound")
                            },
                            onVibrateToggle = { on -> runAction { repo.setVibrateOn(on) } },
                            onTouchFeedbackToggle = { on -> runAction { repo.setTouchHapticsOn(on) } },
                            onHapticIntensityChange = { level ->
                                runSliderAction(
                                    action = { repo.setHapticIntensity(level) },
                                    optimistic = {
                                        uiState = uiState.copy(
                                            sound = uiState.sound.copy(hapticIntensity = level),
                                        )
                                    },
                                )
                            },
                            onDialPadTonesToggle = { on -> runAction { repo.setDialPadTones(on) } },
                            onScreenLockSoundToggle = { on -> runAction { repo.setScreenLockSound(on) } },
                            onChargingSoundsToggle = { on -> runAction { repo.setChargingSounds(on) } },
                            onTouchSoundsToggle = { on -> runAction { repo.setKeySoundsOn(on) } },
                        )
                        SettingsRoute.DND -> SetDNDScreen(
                            dndOn = uiState.silenceOn,
                            state = uiState.notifications,
                            onBack = { navigateBack() },
                            onToggleDnd = { on -> runDndAction { repo.setSilenceOn(on) } },
                            onOpenPeople = { navigateTo(SettingsRoute.DndPeople) },
                            onOpenApps = { navigateTo(SettingsRoute.DndApps) },
                            onOpenAlarms = { navigateTo(SettingsRoute.DndAlarms) },
                            onOpenSchedules = { navigateTo(SettingsRoute.DndSchedules) },
                            onOpenDuration = { navigateTo(SettingsRoute.DndDuration) },
                            onOpenDisplayOptions = { navigateTo(SettingsRoute.DndDisplayOptions) },
                        )
                        SettingsRoute.DndPeople -> {
                            val policyState = rememberAsyncState(
                                dndRevision,
                                initialValue = DndPolicyState(),
                                errorLabel = "Couldn’t load Do Not Disturb settings",
                            ) {
                                repo.dndBackend.loadPolicyState()
                            }
                            SetDndPeopleScreen(
                                state = policyState,
                                onBack = { navigateBack() },
                                onSelectCallSenders = { senders ->
                                    runDndAction { repo.dndBackend.setCallSenders(senders) }
                                },
                                onToggleRepeatCallers = { allow ->
                                    runDndAction { repo.dndBackend.setRepeatCallersAllowed(allow) }
                                },
                                onSelectMessageSenders = { senders ->
                                    runDndAction { repo.dndBackend.setMessageSenders(senders) }
                                },
                                onSelectConversationSenders = { senders ->
                                    runDndAction { repo.dndBackend.setConversationSenders(senders) }
                                },
                            )
                        }
                        SettingsRoute.DndApps -> {
                            val appsState = rememberAsyncState(
                                dndRevision,
                                initialValue = DndAppsState(),
                                errorLabel = "Couldn’t load Do Not Disturb apps",
                            ) {
                                repo.dndBackend.loadDndAppsState(repo.readLaunchableApps())
                            }
                            SetDndAppsScreen(
                                state = appsState,
                                onBack = { navigateBack() },
                                onSetAllowPriorityChannels = { allow ->
                                    runDndAction { repo.dndBackend.setAllowPriorityChannels(allow) }
                                },
                                onOpenAppChannels = { app ->
                                    navigateTo(
                                        SettingsRoute.DndAppChannels(
                                            packageName = app.packageName,
                                            uid = app.uid,
                                        ),
                                    )
                                },
                            )
                        }
                        is SettingsRoute.DndAppChannels -> {
                            val appBypassState = rememberAsyncState(
                                current,
                                dndRevision,
                                initialValue = DndAppBypassDetailState(
                                    packageName = current.packageName,
                                    uid = current.uid,
                                    appLabel = current.packageName,
                                ),
                                errorLabel = "Couldn’t load app Do Not Disturb channels",
                            ) {
                                repo.dndBackend.loadAppBypassDetail(current.packageName, current.uid)
                            }
                            SetDndAppChannelsScreen(
                                state = appBypassState,
                                onBack = { navigateBack() },
                                onToggleAllChannels = { bypass ->
                                    runDndAction {
                                        repo.dndBackend.setAllAppChannelsBypassDnd(
                                            appBypassState.packageName,
                                            appBypassState.uid,
                                            bypass,
                                        )
                                    }
                                },
                                onToggleChannel = { channelId, bypass ->
                                    runDndAction {
                                        repo.dndBackend.setChannelBypassDnd(
                                            appBypassState.packageName,
                                            appBypassState.uid,
                                            channelId,
                                            bypass,
                                        )
                                    }
                                },
                            )
                        }
                        SettingsRoute.DndAlarms -> {
                            val policyState = rememberAsyncState(
                                dndRevision,
                                initialValue = DndPolicyState(),
                                errorLabel = "Couldn’t load Do Not Disturb alarms",
                            ) {
                                repo.dndBackend.loadPolicyState()
                            }
                            SetDndAlarmsScreen(
                                state = policyState,
                                onBack = { navigateBack() },
                                onToggleCategory = { cat, allow ->
                                    runDndAction { repo.dndBackend.setOtherSoundCategory(cat, allow) }
                                },
                            )
                        }
                        SettingsRoute.DndDisplayOptions -> {
                            val policyState = rememberAsyncState(
                                dndRevision,
                                initialValue = DndPolicyState(),
                                errorLabel = "Couldn’t load Do Not Disturb display options",
                            ) {
                                repo.dndBackend.loadPolicyState()
                            }
                            SetDndDisplayOptionsScreen(
                                state = policyState,
                                onBack = { navigateBack() },
                                onSelectPreset = { preset ->
                                    runDndAction { repo.dndBackend.setVisualPreset(preset) }
                                },
                                onToggleEffect = { effectBit, suppressed ->
                                    runDndAction {
                                        repo.dndBackend.setVisualEffectSuppressed(effectBit, suppressed)
                                    }
                                },
                            )
                        }
                        SettingsRoute.DndDuration -> {
                            val policyState = rememberAsyncState(
                                dndRevision,
                                initialValue = DndPolicyState(),
                                errorLabel = "Couldn’t load Do Not Disturb duration",
                            ) {
                                repo.dndBackend.loadPolicyState()
                            }
                            SetDndDurationScreen(
                                durationMinutes = policyState.durationMinutes,
                                onBack = { navigateBack() },
                                onSelectDuration = { minutes ->
                                    runDndAction { repo.dndBackend.setDurationMinutes(minutes) }
                                },
                            )
                        }
                        SettingsRoute.DndSchedules -> {
                            val schedulesState = rememberAsyncState(
                                dndRevision,
                                initialValue = DndSchedulesState(),
                                errorLabel = "Couldn’t load Do Not Disturb schedules",
                            ) {
                                repo.dndBackend.loadSchedulesState(use24Hour = repo.readUse24Hour())
                            }
                            SetDndSchedulesScreen(
                                state = schedulesState,
                                onBack = { navigateBack() },
                                onToggleSchedule = { id, on ->
                                    runDndAction { repo.dndBackend.setScheduleEnabled(id, on) }
                                },
                                onOpenSchedule = { id ->
                                    navigateTo(SettingsRoute.DndScheduleDetail(ruleId = id))
                                },
                                onAddSchedule = {
                                    navigateTo(SettingsRoute.DndScheduleDetail(ruleId = null))
                                },
                            )
                        }
                        is SettingsRoute.DndScheduleDetail -> {
                            val (use24Hour, schedulesState) = rememberAsyncState(
                                current,
                                dndRevision,
                                initialValue = Pair(uiState.dateTime.use24HourOn, DndSchedulesState()),
                                errorLabel = "Couldn’t load Do Not Disturb schedule",
                            ) {
                                val u24 = repo.readUse24Hour()
                                Pair(u24, repo.dndBackend.loadSchedulesState(use24Hour = u24))
                            }
                            val target = current.ruleId?.let { id ->
                                schedulesState.schedules.firstOrNull { it.id == id }
                            }
                            SetDndScheduleDetailScreen(
                                schedule = target,
                                use24Hour = use24Hour,
                                onBack = { navigateBack() },
                                onSaveTimeSchedule = { ruleId, name, days, sh, sm, eh, em, exitAlarm, enabled ->
                                    val res = runDndAction {
                                        repo.dndBackend.saveTimeSchedule(
                                            ruleId = ruleId,
                                            name = name,
                                            days = days,
                                            startHour = sh,
                                            startMinute = sm,
                                            endHour = eh,
                                            endMinute = em,
                                            exitAtAlarm = exitAlarm,
                                            enabled = enabled,
                                            use24Hour = use24Hour,
                                        )
                                    }
                                    if (res.isOk) navigateBack()
                                },
                                onToggleSchedule = { id, on ->
                                    runDndAction { repo.dndBackend.setScheduleEnabled(id, on) }
                                },
                                onDeleteSchedule = { id ->
                                    val res = runDndAction { repo.dndBackend.deleteSchedule(id) }
                                    if (res.isOk) navigateBack()
                                },
                            )
                        }
                        SettingsRoute.Display -> SetDisplayScreen(
                            state = uiState.display,
                            onBack = { navigateBack() },
                            onBrightnessChange = { pct ->
                                runSliderAction(
                                    action = { repo.setBrightnessPercent(pct) },
                                    optimistic = {
                                        uiState = uiState.copy(display = uiState.display.copy(brightnessPercent = pct))
                                    },
                                )
                            },
                            onAutoBrightnessToggle = { on -> runAction { repo.setAutoBrightness(on) } },
                            onDarkThemeToggle = { on -> runAction { repo.setDarkTheme(on) } },
                            onNightLightToggle = { on -> runAction { repo.setNightLight(on) } },
                            onOpenNightLight = { navigateTo(SettingsRoute.NightLight) },
                            onOpenDisplayText = { navigateTo(SettingsRoute.DisplayText) },
                            onAdaptiveToneToggle = { on -> runAction { repo.setAdaptiveTone(on) } },
                            onCycleColorMode = {
                                val next = AospDisplayColorContract.nextColorMode(
                                    uiState.display.availableColorModes,
                                    uiState.display.activeColorMode,
                                )
                                if (next != null) {
                                    runAction { repo.setColorMode(next) }
                                }
                            },
                            onDoubleTapToWakeToggle = { on -> runAction { repo.setDoubleTapWakeOn(on) } },
                            onLaunchDisplayDeviceEntry = { entry ->
                                runAction(refresh = false) { repo.launchDeviceSettingsEntry(entry) }
                            },
                            onOpenLockScreen = { navigateTo(SettingsRoute.Lock) },
                            onCycleScreenTimeout = { navigateTo(SettingsRoute.ScreenTimeout) },
                            onTapToCheckToggle = { on -> runAction { repo.setTapToCheckOn(on) } },
                            onLiftToCheckToggle = { on -> runAction { repo.setLiftToCheck(on) } },
                            onAutoRotateToggle = { on -> runAction { repo.setAutoRotate(on) } },
                            onSmoothDisplayToggle = { on -> runAction { repo.setSmoothDisplay(on) } },
                        )
                        SettingsRoute.NightLight -> {
                            val nlState = rememberAsyncState(
                                systemRevision,
                                initialValue = NightLightUiState(),
                                errorLabel = "Couldn’t load Night Light",
                            ) {
                                repo.systemBackend.loadNightLight()
                            }
                            SetNightLightScreen(
                                state = nlState,
                                onBack = { navigateBack() },
                                onToggleActivated = { on ->
                                    runSystemAction { repo.systemBackend.setNightLightActivated(on) }
                                },
                                onSelectAutoMode = { mode ->
                                    runSystemAction { repo.systemBackend.setNightLightAutoMode(mode) }
                                },
                                onSetCustomTime = { isStart, h, m ->
                                    runSystemAction { repo.systemBackend.setNightLightCustomTime(isStart, h, m) }
                                },
                                onIntensityChange = { pct ->
                                    val kelvin = SystemSettingsLogic.intensityPercentToNightTemp(
                                        pct,
                                        nlState.minTempKelvin,
                                        nlState.maxTempKelvin,
                                    )
                                    runSystemAction { repo.systemBackend.setNightLightTemperature(kelvin) }
                                },
                            )
                        }
                        SettingsRoute.ScreenTimeout -> {
                            val timeoutState = rememberAsyncState(
                                systemRevision,
                                initialValue = ScreenTimeoutUiState(),
                                errorLabel = "Couldn’t load screen timeout",
                            ) {
                                repo.systemBackend.loadScreenTimeout()
                            }
                            SetScreenTimeoutScreen(
                                state = timeoutState,
                                onBack = { navigateBack() },
                                onSelectTimeout = { ms ->
                                    runSystemAction { repo.systemBackend.setScreenTimeoutMs(ms) }
                                },
                            )
                        }
                        SettingsRoute.DisplayText -> SetDisplayTextScreen(
                            state = uiState.display,
                            onBack = { navigateBack() },
                            onFontSizeChange = { pct ->
                                runSliderAction(
                                    action = { repo.setFontSizePercent(pct) },
                                    optimistic = {
                                        uiState = uiState.copy(display = uiState.display.copy(fontSizePercent = pct))
                                    },
                                )
                            },
                            onDisplaySizeChange = { pct ->
                                runSliderAction(
                                    action = { repo.setDisplaySizePercent(pct) },
                                    optimistic = {
                                        uiState = uiState.copy(display = uiState.display.copy(displaySizePercent = pct))
                                    },
                                )
                            },
                            onBoldTextToggle = { on -> runAction { repo.setBoldText(on) } },
                            onHighContrastToggle = { on -> runAction { repo.setHighContrastText(on) } },
                            onResetSettings = { runAction { repo.resetDisplayTextSettings() } },
                        )
                        SettingsRoute.Wallpaper -> SetWallpaperScreen(
                            state = uiState.wallpaper,
                            onBack = { navigateBack() },
                            onChangeWallpaper = {
                                runAction(refresh = false) { repo.launchAospAction(Intent.ACTION_SET_WALLPAPER) }
                            },
                        )
                        SettingsRoute.Accessibility -> SetAccessibilityScreen(
                            state = uiState.accessibility,
                            onBack = { navigateBack() },
                            onOpenDisplayText = { navigateTo(SettingsRoute.DisplayText) },
                            onOpenColorMotion = { navigateTo(SettingsRoute.AccessibilityColorMotion) },
                            onOpenMagnification = { navigateTo(SettingsRoute.AccessibilityMagnification) },
                            onOpenTimingControls = { navigateTo(SettingsRoute.AccessibilityTiming) },
                            onOpenCaptions = { navigateTo(SettingsRoute.AccessibilityCaptions) },
                            onOpenShortcuts = { navigateTo(SettingsRoute.AccessibilityShortcuts) },
                            onOpenAudioAdjustment = { navigateTo(SettingsRoute.AccessibilityAudio) },
                            onOpenHearingAids = { navigateTo(SettingsRoute.Bluetooth) },
                            onOpenService = { compId ->
                                navigateTo(SettingsRoute.AccessibilityServiceDetail(compId))
                            },
                            onToggleRemoveAnimations = { on -> runAction { repo.setRemoveAnimations(on) } },
                            onTogglePowerEndsCall = { on -> runAction { repo.setPowerEndsCall(on) } },
                            onToggleLiveCaption = {
                                runAction(refresh = false) {
                                    repo.launchAospAction("com.android.settings.action.live_caption")
                                }
                            },
                        )
                        SettingsRoute.AccessibilityColorMotion -> {
                            val cmState = rememberAsyncState(
                                systemRevision,
                                initialValue = ColorMotionUiState(),
                                errorLabel = "Couldn’t load color and motion settings",
                            ) {
                                repo.systemBackend.loadColorMotion()
                            }
                            SetColorMotionScreen(
                                state = cmState,
                                onBack = { navigateBack() },
                                onOpenColorCorrection = { navigateTo(SettingsRoute.AccessibilityColorCorrection) },
                                onOpenColorInversion = { navigateTo(SettingsRoute.AccessibilityColorInversion) },
                                onToggleRemoveAnimations = { on ->
                                    runSystemAction { repo.setRemoveAnimations(on) }
                                },
                                onToggleDisableBlurs = { on ->
                                    runSystemAction { repo.systemBackend.setDisableWindowBlurs(on) }
                                },
                            )
                        }
                        SettingsRoute.AccessibilityColorCorrection -> {
                            val ccState = rememberAsyncState(
                                systemRevision,
                                initialValue = ColorCorrectionUiState(),
                                errorLabel = "Couldn’t load color correction",
                            ) {
                                repo.systemBackend.loadColorCorrection()
                            }
                            SetColorCorrectionScreen(
                                state = ccState,
                                onBack = { navigateBack() },
                                onToggleEnabled = { on ->
                                    runSystemAction { repo.systemBackend.setColorCorrectionEnabled(on) }
                                },
                                onSelectMode = { mode ->
                                    runSystemAction { repo.systemBackend.setColorCorrectionMode(mode) }
                                },
                                onToggleShortcut = { on ->
                                    runSystemAction {
                                        repo.systemBackend.setAccessibilityShortcut(
                                            AndroidSystemPlatformBridge.TARGET_DALTONIZER,
                                            on,
                                        )
                                    }
                                },
                            )
                        }
                        SettingsRoute.AccessibilityColorInversion -> {
                            val invState = rememberAsyncState(
                                systemRevision,
                                initialValue = ColorInversionUiState(),
                                errorLabel = "Couldn’t load color inversion",
                            ) {
                                repo.systemBackend.loadColorInversion()
                            }
                            SetColorInversionScreen(
                                state = invState,
                                onBack = { navigateBack() },
                                onToggleEnabled = { on ->
                                    runSystemAction { repo.systemBackend.setColorInversionEnabled(on) }
                                },
                                onToggleShortcut = { on ->
                                    runSystemAction {
                                        repo.systemBackend.setAccessibilityShortcut(
                                            AndroidSystemPlatformBridge.TARGET_COLOR_INVERSION,
                                            on,
                                        )
                                    }
                                },
                            )
                        }
                        SettingsRoute.AccessibilityMagnification -> {
                            val magState = rememberAsyncState(
                                systemRevision,
                                initialValue = MagnificationUiState(),
                                errorLabel = "Couldn’t load magnification settings",
                            ) {
                                repo.systemBackend.loadMagnification()
                            }
                            SetMagnificationScreen(
                                state = magState,
                                onBack = { navigateBack() },
                                onToggleShortcut = { on ->
                                    runSystemAction { repo.systemBackend.setMagnificationShortcut(on) }
                                },
                                onSelectMode = { mode ->
                                    runSystemAction { repo.systemBackend.setMagnificationMode(mode) }
                                },
                                onToggleBool = { key, on ->
                                    runSystemAction { repo.systemBackend.setMagnificationBool(key, on) }
                                },
                            )
                        }
                        SettingsRoute.AccessibilityTiming -> {
                            val timingState = rememberAsyncState(
                                systemRevision,
                                initialValue = TimingControlsUiState(),
                                errorLabel = "Couldn’t load timing controls",
                            ) {
                                repo.systemBackend.loadTimingControls()
                            }
                            SetTimingControlsScreen(
                                state = timingState,
                                onBack = { navigateBack() },
                                onSelectLongPress = { ms ->
                                    runSystemAction { repo.systemBackend.setLongPressTimeout(ms) }
                                },
                                onSelectActionTimeout = { ms ->
                                    runSystemAction { repo.systemBackend.setActionTimeout(ms) }
                                },
                                onUpdateAutoclick = { on, delay ->
                                    runSystemAction { repo.systemBackend.setAutoclick(on, delay) }
                                },
                            )
                        }
                        SettingsRoute.AccessibilityCaptions -> {
                            val capState = rememberAsyncState(
                                systemRevision,
                                initialValue = CaptionsUiState(),
                                errorLabel = "Couldn’t load caption preferences",
                            ) {
                                repo.systemBackend.loadCaptions()
                            }
                            SetCaptionsScreen(
                                state = capState,
                                onBack = { navigateBack() },
                                onToggleEnabled = { on ->
                                    runSystemAction { repo.systemBackend.setCaptionsEnabled(on) }
                                },
                                onSelectFontScale = { scale ->
                                    runSystemAction { repo.systemBackend.setCaptionsFontScale(scale) }
                                },
                                onSelectPreset = { preset ->
                                    runSystemAction { repo.systemBackend.setCaptionsPreset(preset) }
                                },
                            )
                        }
                        SettingsRoute.AccessibilityAudio -> {
                            val audState = rememberAsyncState(
                                systemRevision,
                                initialValue = AudioAdjustmentUiState(),
                                errorLabel = "Couldn’t load audio adjustment",
                            ) {
                                repo.systemBackend.loadAudioAdjustment()
                            }
                            SetAudioAdjustmentScreen(
                                state = audState,
                                onBack = { navigateBack() },
                                onToggleMono = { on ->
                                    runSystemAction { repo.systemBackend.setMonoAudio(on) }
                                },
                                onBalanceChange = { bal ->
                                    runSystemAction { repo.systemBackend.setAudioBalance(bal) }
                                },
                                onToggleAudioDescription = { on ->
                                    runSystemAction { repo.systemBackend.setAudioDescription(on) }
                                },
                                onToggleFlashNotifications = { on ->
                                    runSystemAction { repo.systemBackend.setFlashNotifications(on) }
                                },
                            )
                        }
                        SettingsRoute.AccessibilityShortcuts -> {
                            val scState = rememberAsyncState(
                                systemRevision,
                                initialValue = AccessibilityShortcutsUiState(),
                                errorLabel = "Couldn’t load accessibility shortcuts",
                            ) {
                                repo.systemBackend.loadAccessibilityShortcuts()
                            }
                            SetAccessibilityShortcutsScreen(
                                state = scState,
                                onBack = { navigateBack() },
                                onSelectButtonMode = { mode ->
                                    runSystemAction { repo.systemBackend.setAccessibilityButtonMode(mode) }
                                },
                                onToggleFloatingLarge = { large ->
                                    runSystemAction { repo.systemBackend.setFloatingMenuLarge(large) }
                                },
                                onToggleFloatingFade = { fade ->
                                    runSystemAction { repo.systemBackend.setFloatingMenuFade(fade) }
                                },
                                onOpacityChange = { pct ->
                                    runSystemAction { repo.systemBackend.setFloatingMenuOpacity(pct) }
                                },
                                onToggleLockScreen = { allow ->
                                    runSystemAction { repo.systemBackend.setShortcutOnLockScreen(allow) }
                                },
                            )
                        }
                        is SettingsRoute.AccessibilityServiceDetail -> {
                            val svcState = rememberAsyncState(
                                current.componentId,
                                systemRevision,
                                initialValue = AccessibilityServiceDetailUiState(
                                    componentId = current.componentId,
                                ),
                                errorLabel = "Couldn’t load accessibility service",
                            ) {
                                repo.systemBackend.loadAccessibilityServiceDetail(current.componentId)
                            }
                            SetAccessibilityServiceDetailScreen(
                                state = svcState,
                                onBack = { navigateBack() },
                                onToggleEnabled = { on ->
                                    runSystemAction {
                                        repo.systemBackend.setAccessibilityServiceEnabled(svcState.componentId, on)
                                    }
                                },
                                onToggleShortcut = { on ->
                                    runSystemAction {
                                        repo.systemBackend.setAccessibilityShortcut(svcState.componentId, on)
                                    }
                                },
                                onOpenServiceSettings = {
                                    svcState.settingsActivityName?.let { act ->
                                        runSystemAction(refresh = false) {
                                            repo.systemBackend.launchAccessibilityServiceSettings(
                                                svcState.packageName,
                                                act,
                                            )
                                        }
                                    }
                                },
                            )
                        }
            else -> return false
        }
        return true
    }

    @Composable
    private fun renderSecurityAndSystemRoute(current: SettingsRoute) {
        when (current) {
                        SettingsRoute.Security -> SetSecurityScreen(
                            state = uiState.security,
                            onBack = { navigateBack() },
                            onOpenDeviceUnlock = { navigateTo(SettingsRoute.Lock) },
                            onOpenSecuritySettings = { navigateTo(SettingsRoute.MoreSecurityPrivacy()) },
                            onOpenSystemUpdates = { runAction(refresh = false) { repo.launchSystemUpdate() } },
                            onOpenPrivacySettings = { navigateTo(SettingsRoute.PrivacyDashboard) },
                            onOpenPermissionManager = {
                                runSystemAction(refresh = false) { repo.systemBackend.launchPermissionManager() }
                            },
                            onOpenPrivacyDashboard = {
                                runSystemAction(refresh = false) { repo.systemBackend.launchPrivacyPermissionUsage() }
                            },
                            onToggleShowClipboard = { on -> runAction { repo.setShowClipboardAccess(on) } },
                            onToggleShowPasswords = { on -> runAction { repo.setShowPasswords(on) } },
                        )
                        is SettingsRoute.MoreSecurityPrivacy -> {
                            val mspState = rememberAsyncState(
                                systemRevision,
                                initialValue = MoreSecurityPrivacyUiState(),
                                errorLabel = "Couldn’t load security settings",
                            ) {
                                repo.systemBackend.loadMoreSecurityPrivacy()
                            }
                            SetMoreSecurityPrivacyScreen(
                                state = mspState,
                                autoOpenClearSheet = current.openClearCredentialsSheet,
                                onBack = { navigateBack() },
                                onOpenDeviceAdmins = { navigateTo(SettingsRoute.DeviceAdmins) },
                                onOpenAppPinning = { navigateTo(SettingsRoute.AppPinning) },
                                onOpenTrustAgents = { navigateTo(SettingsRoute.TrustAgents) },
                                onOpenBackup = { navigateTo(SettingsRoute.Backup) },
                                onOpenTrustedCredentials = {
                                    navigateTo(SettingsRoute.TrustedCredentials())
                                },
                                onOpenInstallCertificates = {
                                    runSystemAction(refresh = false) { repo.systemBackend.launchInstallCertificates() }
                                },
                                onConfirmClearCredentials = { requestClearCredentials() },
                            )
                        }
                        is SettingsRoute.TrustedCredentials -> {
                            LaunchedEffect(trustedCredentialsRevision) {
                                loadTrustedCredentialsAsync()
                            }
                            SetTrustedCredentialsScreen(
                                state = trustedCredentialsState,
                                loading = trustedCredentialsLoading,
                                initialUserTab = current.initialUserTab,
                                onBack = { navigateBack() },
                                onToggleSystemCert = { cert, enable ->
                                    runTrustedCredentialOpAsync {
                                        repo.systemBackend.setSystemCredentialEnabled(
                                            cert.alias,
                                            cert.userId,
                                            cert.encodedCert,
                                            enable,
                                        )
                                    }
                                },
                                onRemoveUserCert = { cert ->
                                    runTrustedCredentialOpAsync {
                                        repo.systemBackend.removeUserCredential(cert.alias, cert.userId)
                                    }
                                },
                                onApproveUserCert = { cert ->
                                    runTrustedCredentialOpAsync {
                                        repo.systemBackend.approveUserCredential(cert.alias, cert.userId)
                                    }
                                },
                            )
                        }
                        SettingsRoute.DeviceAdmins -> {
                            val admins = rememberAsyncState(
                                systemRevision,
                                initialValue = emptyList<DeviceAdminItemUi>(),
                                errorLabel = "Couldn’t load device admin apps",
                            ) {
                                repo.systemBackend.loadDeviceAdmins()
                            }
                            SetDeviceAdminsScreen(
                                admins = admins,
                                onBack = { navigateBack() },
                                onSetActive = { comp, active ->
                                    runSystemAction { repo.systemBackend.setDeviceAdminActive(comp, active) }
                                },
                            )
                        }
                        SettingsRoute.AppPinning -> {
                            val pinState = rememberAsyncState(
                                systemRevision,
                                initialValue = AppPinningUiState(),
                                errorLabel = "Couldn’t load app pinning",
                            ) {
                                repo.systemBackend.loadAppPinning()
                            }
                            SetAppPinningScreen(
                                state = pinState,
                                onBack = { navigateBack() },
                                onToggleEnabled = { on ->
                                    runSystemAction { repo.systemBackend.setAppPinningEnabled(on) }
                                },
                                onToggleLockOnExit = { on ->
                                    runSystemAction { repo.systemBackend.setAppPinningLockOnExit(on) }
                                },
                            )
                        }
                        SettingsRoute.TrustAgents -> {
                            val agents = rememberAsyncState(
                                systemRevision,
                                initialValue = emptyList<TrustAgentItemUi>(),
                                errorLabel = "Couldn’t load trust agents",
                            ) {
                                repo.systemBackend.loadTrustAgents()
                            }
                            SetTrustAgentsScreen(
                                agents = agents,
                                onBack = { navigateBack() },
                                onToggleAgent = { comp, on ->
                                    runSystemAction { repo.systemBackend.setTrustAgentEnabled(comp, on) }
                                },
                            )
                        }
                        SettingsRoute.PrivacyDashboard -> {
                            val privState = rememberAsyncState(
                                systemRevision,
                                initialValue = PrivacyDashboardUiState(),
                                errorLabel = "Couldn’t load privacy dashboard",
                            ) {
                                repo.systemBackend.loadPrivacyDashboard()
                            }
                            SetPrivacyDashboardScreen(
                                state = privState,
                                onBack = { navigateBack() },
                                onOpenPermissionManager = {
                                    runSystemAction(refresh = false) { repo.systemBackend.launchPermissionManager() }
                                },
                                onOpenPermissionUsage = {
                                    runSystemAction(refresh = false) { repo.systemBackend.launchPrivacyPermissionUsage() }
                                },
                                onToggleCameraAccess = { on ->
                                    runSystemAction { repo.systemBackend.setCameraAccessEnabled(on) }
                                },
                                onToggleMicrophoneAccess = { on ->
                                    runSystemAction { repo.systemBackend.setMicrophoneAccessEnabled(on) }
                                },
                                onOpenLockScreenNotifications = {
                                    navigateTo(SettingsRoute.LockScreenNotifications)
                                },
                                onToggleShowClipboard = { on -> runSystemAction { repo.setShowClipboardAccess(on) } },
                                onToggleShowPasswords = { on -> runSystemAction { repo.setShowPasswords(on) } },
                                onOpenBackup = { navigateTo(SettingsRoute.Backup) },
                            )
                        }
                        SettingsRoute.Backup -> {
                            val bkState = rememberAsyncState(
                                systemRevision,
                                initialValue = BackupUiState(),
                                errorLabel = "Couldn’t load backup settings",
                            ) {
                                repo.systemBackend.loadBackupState()
                            }
                            SetBackupScreen(
                                state = bkState,
                                onBack = { navigateBack() },
                                onToggleBackup = { on ->
                                    runSystemAction { repo.systemBackend.setBackupEnabled(on) }
                                },
                                onToggleAutoRestore = { on ->
                                    runSystemAction { repo.systemBackend.setAutoRestoreEnabled(on) }
                                },
                                onOpenConfigure = {
                                    runSystemAction(refresh = false) { repo.systemBackend.launchBackupConfiguration() }
                                },
                                onOpenDataManagement = {
                                    runSystemAction(refresh = false) { repo.systemBackend.launchBackupDataManagement() }
                                },
                            )
                        }
                        SettingsRoute.Lock -> SettingsLockScreen(
                            state = uiState.lock,
                            onBack = { navigateBack() },
                            onLockAfterChoose = { idx -> runAction { repo.setLockAfterChoice(idx) } },
                            onChangePin = { openScreenLockFlow() },
                            onFingerprint = { openFingerprintFlow(startInEnroll = false) },
                            onPasswordsAndPasskeys = { navigateTo(SettingsRoute.CredentialProviders) },
                        )
                        is SettingsRoute.ConfirmCredential -> SetConfirmCredentialScreen(
                            state = confirmCredState,
                            onCancel = { cancelSecurityFlow() },
                            onSubmitPinOrPassword = { chars ->
                                submitConfirmCredential(
                                    route = current,
                                    input = SecurityPlatformBridge.CredentialInput(
                                        kind = confirmCredState.currentKind,
                                        secretChars = chars,
                                    ),
                                )
                            },
                            onSubmitPattern = { cells ->
                                submitConfirmCredential(
                                    route = current,
                                    input = SecurityPlatformBridge.CredentialInput(
                                        kind = SecuritySettingsLogic.ScreenLockKind.PATTERN,
                                        patternCells = cells,
                                    ),
                                )
                            },
                            onLockoutExpired = {
                                confirmCredState = repo.securityBackend.loadConfirmCredentialState()
                            },
                        )
                        is SettingsRoute.ScreenLock -> {
                            val pickerState = rememberAsyncState(
                                current,
                                securityRevision,
                                initialValue = ScreenLockPickerUiState(),
                                errorLabel = "Couldn’t load screen lock options",
                            ) {
                                repo.securityBackend.loadScreenLockPickerState(
                                    hideInsecure = current.hideInsecure,
                                    forFingerprintSetup = current.forFingerprintSetup,
                                    requestedMinComplexity = current.requestedMinComplexity,
                                    devicePasswordRequirementOnly = current.devicePasswordRequirementOnly,
                                )
                            }
                            SetScreenLockScreen(
                                state = pickerState,
                                onBack = { navigateBack() },
                                onSelectLockKind = { kind ->
                                    when (kind) {
                                        SecuritySettingsLogic.ScreenLockKind.NONE,
                                        SecuritySettingsLogic.ScreenLockKind.SWIPE -> {
                                            clearScreenLockNow(
                                                disableLockScreen = kind == SecuritySettingsLogic.ScreenLockKind.NONE,
                                            )
                                        }
                                        SecuritySettingsLogic.ScreenLockKind.PIN -> {
                                            openChooseSecret(
                                                isAlphaMode = false,
                                                forFingerprintSetup = current.forFingerprintSetup,
                                                requestedMinComplexity = current.requestedMinComplexity,
                                                devicePasswordRequirementOnly = current.devicePasswordRequirementOnly,
                                            )
                                        }
                                        SecuritySettingsLogic.ScreenLockKind.PASSWORD -> {
                                            openChooseSecret(
                                                isAlphaMode = true,
                                                forFingerprintSetup = current.forFingerprintSetup,
                                                requestedMinComplexity = current.requestedMinComplexity,
                                                devicePasswordRequirementOnly = current.devicePasswordRequirementOnly,
                                            )
                                        }
                                        SecuritySettingsLogic.ScreenLockKind.PATTERN -> {
                                            openChoosePattern(forFingerprintSetup = current.forFingerprintSetup)
                                        }
                                    }
                                },
                                onConfirmRemoveLock = { disableLockScreen ->
                                    clearScreenLockNow(disableLockScreen = disableLockScreen)
                                },
                                onToggleVisiblePattern = { on ->
                                    runSecurityAction { repo.securityBackend.setVisiblePattern(on) }
                                },
                                onToggleEnhancedPinPrivacy = { on ->
                                    runSecurityAction { repo.securityBackend.setPinEnhancedPrivacy(on) }
                                },
                                onToggleAutoPinConfirm = { on ->
                                    runSecurityAction { repo.securityBackend.setAutoPinConfirm(on) }
                                },
                                onTogglePowerButtonLocks = { on ->
                                    runSecurityAction { repo.securityBackend.setPowerButtonInstantlyLocks(on) }
                                },
                                onLockAfterChoose = { idx ->
                                    runSecurityAction { repo.securityBackend.setLockAfterChoice(idx) }
                                },
                            )
                        }
                        is SettingsRoute.ChoosePinPassword -> SetChoosePinPasswordScreen(
                            state = chooseSecretState,
                            onInputChanged = { chars ->
                                updateChooseSecretValidation(current, chars)
                            },
                            onToggleAutoPinConfirm = { checked ->
                                chooseSecretAutoConfirmManual = true
                                chooseSecretState = chooseSecretState.copy(autoPinConfirmChecked = checked)
                            },
                            onSubmitFirst = { chars ->
                                handleChooseSecretFirstSubmit(current, chars)
                            },
                            onSubmitConfirm = { chars ->
                                handleChooseSecretConfirmSubmit(current, chars)
                            },
                            onCancel = { cancelChooseSecretOrPattern() },
                        )
                        is SettingsRoute.ChoosePattern -> SetChoosePatternScreen(
                            state = choosePatternState,
                            drawnCells = drawnPatternCells,
                            onCellsChange = { cells ->
                                drawnPatternCells = cells
                                if (choosePatternState.stage == ChoosePatternStage.TOO_SHORT) {
                                    choosePatternState = choosePatternState.copy(stage = ChoosePatternStage.DRAW)
                                } else if (choosePatternState.stage == ChoosePatternStage.CONFIRM_MISMATCH) {
                                    choosePatternState = choosePatternState.copy(stage = ChoosePatternStage.CONFIRM)
                                }
                            },
                            onPatternDragComplete = { cells ->
                                handleChoosePatternComplete(current, cells, fromButton = false)
                            },
                            onClear = {
                                drawnPatternCells = emptyList()
                                if (choosePatternState.stage == ChoosePatternStage.FIRST_VALID) {
                                    firstPatternDraft = null
                                    choosePatternState = choosePatternState.copy(stage = ChoosePatternStage.DRAW)
                                } else if (choosePatternState.stage == ChoosePatternStage.CONFIRMED) {
                                    choosePatternState = choosePatternState.copy(stage = ChoosePatternStage.CONFIRM)
                                }
                            },
                            onNextOrConfirm = {
                                handleChoosePatternComplete(current, drawnPatternCells, fromButton = true)
                            },
                            onCancel = { cancelChooseSecretOrPattern() },
                        )
                        SettingsRoute.FingerprintSettings -> {
                            val fpState = rememberAsyncState(
                                securityRevision,
                                removingFingerprintId,
                                initialValue = FingerprintSettingsUiState(),
                                errorLabel = "Couldn’t load fingerprints",
                            ) {
                                repo.securityBackend.loadFingerprintSettingsState(
                                    removingId = removingFingerprintId,
                                )
                            }
                            SetFingerprintSettingsScreen(
                                state = fpState,
                                onBack = { navigateBack() },
                                onAddFingerprint = { startFingerprintEnrollRoute(skipIntro = false) },
                                onRenameFingerprint = { id, newName ->
                                    runSecurityAction { repo.securityBackend.renameFingerprint(id, newName) }
                                },
                                onDeleteFingerprint = { entry ->
                                    removingFingerprintId = entry.biometricId
                                    repo.securityBackend.removeFingerprint(entry) { res ->
                                        removingFingerprintId = null
                                        reportResult(res)
                                        securityRevision++
                                        refreshState()
                                    }
                                },
                                onToggleKeyguardUnlock = { on ->
                                    runSecurityAction { repo.securityBackend.setFingerprintKeyguardEnabled(on) }
                                },
                                onToggleAppVerify = { on ->
                                    runSecurityAction { repo.securityBackend.setFingerprintAppEnabled(on) }
                                },
                                onToggleScreenOffUdfps = { on ->
                                    runSecurityAction { repo.securityBackend.setScreenOffUdfpsEnabled(on) }
                                },
                            )
                        }
                        is SettingsRoute.FingerprintEnroll -> SetFingerprintEnrollScreen(
                            state = enrollState,
                            onCancel = { cancelFingerprintEnroll() },
                            onAgreeIntro = {
                                enrollState = enrollState.copy(step = FingerprintEnrollStep.FIND_SENSOR)
                            },
                            onStartEnrolling = { beginHardwareEnrollment() },
                            onRetry = { beginHardwareEnrollment() },
                            onAddAnother = {
                                enrollState = FingerprintEnrollUiState(
                                    step = FingerprintEnrollStep.FIND_SENSOR,
                                    sensor = repo.securityBackend.bridge.getFingerprintSensorInfo(),
                                )
                            },
                            onDone = { finishFingerprintEnroll() },
                        )
                        SettingsRoute.Location -> SetLocationScreen(
                            state = uiState.location,
                            onBack = { navigateBack() },
                            onToggleLocation = { on -> runAction { repo.setLocationEnabled(on) } },
                            onOpenRecentAccess = { navigateTo(SettingsRoute.LocationRecentAccess) },
                            onOpenRecentApp = { pkg, uid -> navigateTo(SettingsRoute.AppInfo(pkg, uid)) },
                            onOpenLocationPermissions = {
                                runSystemAction(refresh = false) { repo.systemBackend.launchAppLocationPermissions() }
                            },
                            onOpenLocationServices = { navigateTo(SettingsRoute.LocationServices) },
                        )
                        SettingsRoute.LocationRecentAccess -> {
                            val recentState = rememberAsyncState(
                                systemRevision,
                                locationShowSystem,
                                initialValue = LocationRecentAccessUiState(showSystem = locationShowSystem),
                                errorLabel = "Couldn’t load recent location access",
                            ) {
                                repo.systemBackend.loadLocationRecentAccess(locationShowSystem)
                            }
                            SetLocationRecentAccessScreen(
                                state = recentState,
                                onBack = { navigateBack() },
                                onToggleShowSystem = { show ->
                                    locationShowSystem = show
                                    runSystemAction { repo.systemBackend.setLocationShowSystem(show) }
                                },
                                onOpenApp = { pkg, uid -> navigateTo(SettingsRoute.AppInfo(pkg, uid)) },
                            )
                        }
                        SettingsRoute.LocationServices -> {
                            val lsState = rememberAsyncState(
                                systemRevision,
                                initialValue = LocationServicesUiState(),
                                errorLabel = "Couldn’t load location services",
                            ) {
                                repo.systemBackend.loadLocationServices()
                            }
                            SetLocationServicesScreen(
                                state = lsState,
                                onBack = { navigateBack() },
                                onToggleWifiScanning = { on ->
                                    runSystemAction { repo.systemBackend.setWifiScanning(on) }
                                },
                                onToggleBluetoothScanning = { on ->
                                    runSystemAction { repo.systemBackend.setBluetoothScanning(on) }
                                },
                            )
                        }
                        SettingsRoute.Safety -> SetSafetyScreen(
                            state = uiState.safety,
                            onBack = { navigateBack() },
                            onOpenEmergencySos = { navigateTo(SettingsRoute.EmergencySos) },
                            onOpenMedicalInfo = { runAction(refresh = false) { repo.launchMedicalInfo() } },
                            onOpenEmergencyContacts = { runAction(refresh = false) { repo.launchEmergencyContacts() } },
                            onOpenWirelessAlerts = { runAction(refresh = false) { repo.launchWirelessAlerts() } },
                        )
                        SettingsRoute.Passwords -> SetPasswordsScreen(
                            state = uiState.passwords,
                            onBack = { navigateBack() },
                            onOpenCredentialProviders = { navigateTo(SettingsRoute.CredentialProviders) },
                            onOpenAccountDetail = { accountName, accountType ->
                                navigateTo(SettingsRoute.AccountDetail(accountName, accountType))
                            },
                            onOpenAddAccount = { navigateTo(SettingsRoute.AddAccount) },
                            onToggleAutoSync = { on -> runAction { repo.setAutoSync(on) } },
                        )
                        SettingsRoute.CredentialProviders -> {
                            val cpState = rememberAsyncState(
                                systemRevision,
                                initialValue = CredentialProvidersUiState(),
                                errorLabel = "Couldn’t load credential providers",
                            ) {
                                repo.systemBackend.loadCredentialProviders()
                            }
                            SetCredentialProvidersScreen(
                                state = cpState,
                                onBack = { navigateBack() },
                                onSelectPrimaryAutofill = { comp ->
                                    runSystemAction { repo.systemBackend.setPrimaryCredentialAndAutofill(comp) }
                                },
                                onToggleCredentialProvider = { comp, on ->
                                    runSystemAction { repo.systemBackend.setCredentialProviderEnabled(comp, on) }
                                },
                            )
                        }
                        SettingsRoute.AddAccount -> {
                            val types = rememberAsyncState(
                                systemRevision,
                                initialValue = emptyList<AuthenticatorTypeUi>(),
                                errorLabel = "Couldn’t load account types",
                            ) {
                                repo.systemBackend.loadAuthenticatorTypes()
                            }
                            SetAddAccountScreen(
                                authenticators = types,
                                onBack = { navigateBack() },
                                onSelectType = { type ->
                                    runSystemAction(refresh = false) {
                                        repo.systemBackend.launchAddAccount(type)
                                    }
                                },
                            )
                        }
                        is SettingsRoute.AccountDetail -> {
                            val detail = rememberAsyncState(
                                current,
                                systemRevision,
                                initialValue = AccountDetailUiState(
                                    accountName = current.accountName,
                                    accountType = current.accountType,
                                ),
                                errorLabel = "Couldn’t load account details",
                            ) {
                                repo.systemBackend.loadAccountDetail(current.accountName, current.accountType)
                            }
                            SetAccountDetailScreen(
                                state = detail,
                                onBack = { navigateBack() },
                                onToggleSync = { auth, on ->
                                    runSystemAction {
                                        repo.systemBackend.setAccountSyncEnabled(
                                            current.accountName,
                                            current.accountType,
                                            auth,
                                            on,
                                        )
                                    }
                                },
                                onSyncNow = { auth ->
                                    runSystemAction {
                                        repo.systemBackend.requestAccountSyncNow(
                                            current.accountName,
                                            current.accountType,
                                            auth,
                                        )
                                    }
                                },
                                onRemoveAccount = {
                                    val res = runSystemAction {
                                        repo.systemBackend.removeAccount(current.accountName, current.accountType)
                                    }
                                    if (res.isOk) navigateBack()
                                },
                            )
                        }
                        SettingsRoute.Wellbeing -> SetWellbeingScreen(
                            state = uiState.wellbeing,
                            dndOn = uiState.silenceOn,
                            onBack = { navigateBack() },
                            onOpenBedtime = {
                                val ruleId = uiState.wellbeing.bedtimeRuleId
                                if (ruleId != null) {
                                    navigateTo(SettingsRoute.DndScheduleDetail(ruleId = ruleId))
                                } else {
                                    navigateTo(SettingsRoute.DndSchedules)
                                }
                            },
                            onOpenManageNotifications = { navigateTo(SettingsRoute.AppNotifications) },
                            onOpenDnd = { navigateTo(SettingsRoute.DND) },
                        )
                        SettingsRoute.System -> SetSystemScreen(
                            languagesSubtitle = uiState.languages.systemLanguages.joinToString(", ") { it.name },
                            keyboardSubtitle = uiState.keyboardSummary,
                            dateTimeSubtitle = uiState.dateTime.timeZoneSubtitle,
                            system = uiState.system,
                            canErasePhone = uiState.about.canErasePhone,
                            onBack = { navigateBack() },
                            onOpenLanguages = { navigateTo(SettingsRoute.Languages) },
                            onOpenKeyboard = { navigateTo(SettingsRoute.Keyboard) },
                            onOpenGestures = { navigateTo(SettingsRoute.Gestures) },
                            onOpenDateTime = { navigateTo(SettingsRoute.DateTime) },
                            onOpenBackup = { navigateTo(SettingsRoute.Backup) },
                            onOpenMultipleUsers = { navigateTo(SettingsRoute.MultipleUsers) },
                            onOpenSystemUpdate = { runAction(refresh = false) { repo.launchSystemUpdate() } },
                            onOpenDeveloperOptions = { navigateTo(SettingsRoute.DeveloperOptions) },
                            onOpenResetOptions = { navigateTo(SettingsRoute.ResetOptions) },
                        )
                        SettingsRoute.MultipleUsers -> {
                            val muState = rememberAsyncState(
                                systemRevision,
                                initialValue = MultipleUsersUiState(),
                                errorLabel = "Couldn’t load users",
                            ) {
                                repo.systemBackend.loadMultipleUsers()
                            }
                            SetMultipleUsersScreen(
                                state = muState,
                                onBack = { navigateBack() },
                                onToggleMultiUser = { on ->
                                    runSystemAction { repo.systemBackend.setMultiUserEnabled(on) }
                                },
                                onToggleAddWhenLocked = { on ->
                                    runSystemAction { repo.systemBackend.setAddUsersWhenLocked(on) }
                                },
                                onToggleRemoveGuestOnExit = { on ->
                                    runSystemAction { repo.systemBackend.setRemoveGuestOnExit(on) }
                                },
                                onCreateUser = { name ->
                                    runSystemAction { repo.systemBackend.createSecondaryUser(name) }
                                },
                                onCreateGuest = {
                                    runSystemAction { repo.systemBackend.createGuestUser() }
                                },
                                onOpenUserDetail = { id ->
                                    navigateTo(SettingsRoute.UserDetail(id))
                                },
                                onSwitchUser = { id ->
                                    runSystemAction(refresh = false) { repo.systemBackend.switchUser(id) }
                                },
                                onRemoveUser = { id ->
                                    runSystemAction { repo.systemBackend.removeUser(id) }
                                },
                            )
                        }
                        is SettingsRoute.UserDetail -> {
                            val loaded = rememberAsyncState<Pair<MultipleUsersUiState, android.graphics.Bitmap?>?>(
                                current.userId,
                                systemRevision,
                                initialValue = null,
                                errorLabel = "Couldn’t load user details",
                            ) {
                                val mu = repo.systemBackend.loadMultipleUsers()
                                val pic = if (mu.users.any { it.id == current.userId }) {
                                    repo.systemBackend.loadUserPhoto(current.userId)
                                } else {
                                    null
                                }
                                Pair(mu, pic)
                            }
                            if (loaded != null) {
                                val (muState, photo) = loaded
                                val target = muState.users.firstOrNull { it.id == current.userId }
                                if (target == null) {
                                    LaunchedEffect(current.userId) { navigateBack() }
                                } else {
                                    SetUserDetailScreen(
                                        user = target,
                                        userPhoto = photo,
                                        canSwitchUsers = muState.canSwitchUsers,
                                        onBack = { navigateBack() },
                                        onRename = { newName ->
                                            runSystemAction { repo.systemBackend.renameUser(target.id, newName) }
                                        },
                                        onPickPhoto = { launchUserPhotoPicker(target.id) },
                                        onRemovePhoto = {
                                            runSystemAction { repo.systemBackend.resetUserPhoto(target.id) }
                                        },
                                        onSetAdmin = { isAdmin ->
                                            runSystemAction { repo.systemBackend.setUserAdmin(target.id, isAdmin) }
                                        },
                                        onSetCallsAndSms = { enabled ->
                                            runSystemAction {
                                                repo.systemBackend.setUserCallsAndSmsEnabled(target.id, enabled)
                                            }
                                        },
                                        onSwitchUser = {
                                            runSystemAction(refresh = false) { repo.systemBackend.switchUser(target.id) }
                                        },
                                        onRemoveUser = {
                                            val res = runSystemAction { repo.systemBackend.removeUser(target.id) }
                                            if (res.isOk) navigateBack()
                                        },
                                    )
                                }
                            }
                        }
                        SettingsRoute.Languages -> SetLanguagesScreen(
                            state = uiState.languages,
                            onBack = { navigateBack() },
                            onOpenSystemLanguages = { navigateTo(SettingsRoute.SystemLanguages) },
                            onAddLanguage = { navigateTo(SettingsRoute.AddLanguage) },
                            onOpenAppLanguages = { navigateTo(SettingsRoute.AppLanguagesList) },
                            onOpenVoiceInputSettings = { navigateTo(SettingsRoute.VoiceInput) },
                            onOpenTtsSettings = { navigateTo(SettingsRoute.TextToSpeech) },
                            onOpenRegionalPreferences = { navigateTo(SettingsRoute.RegionalPreferences) },
                        )
                        SettingsRoute.SystemLanguages -> {
                            val langs = rememberAsyncState(
                                systemRevision,
                                initialValue = emptyList<SystemLanguageItemUi>(),
                                errorLabel = "Couldn’t load system languages",
                            ) {
                                repo.systemBackend.loadSystemLanguages()
                            }
                            SetSystemLanguagesScreen(
                                languages = langs,
                                onBack = { navigateBack() },
                                onAddLanguage = { navigateTo(SettingsRoute.AddLanguage) },
                                onMoveUp = { idx ->
                                    val tags = SystemSettingsLogic.moveListItem(
                                        langs.map { it.languageTag },
                                        idx,
                                        idx - 1,
                                    )
                                    runSystemAction { repo.systemBackend.updateSystemLanguageTags(tags) }
                                },
                                onMoveDown = { idx ->
                                    val tags = SystemSettingsLogic.moveListItem(
                                        langs.map { it.languageTag },
                                        idx,
                                        idx + 1,
                                    )
                                    runSystemAction { repo.systemBackend.updateSystemLanguageTags(tags) }
                                },
                                onRemove = { idx ->
                                    val tags = langs.map { it.languageTag }.filterIndexed { i, _ -> i != idx }
                                    if (tags.isNotEmpty()) {
                                        runSystemAction { repo.systemBackend.updateSystemLanguageTags(tags) }
                                    }
                                },
                            )
                        }
                        SettingsRoute.AddLanguage -> {
                            val (currentTags, options) = rememberAsyncState(
                                systemRevision,
                                initialValue = Pair(emptyList<String>(), emptyList<AddLanguageOptionUi>()),
                                errorLabel = "Couldn’t load available languages",
                            ) {
                                val tags = repo.systemBackend.loadSystemLanguages().map { it.languageTag }
                                Pair(tags, repo.systemBackend.loadAddLanguageOptions(tags.toSet()))
                            }
                            SetAddLanguageScreen(
                                options = options,
                                onBack = { navigateBack() },
                                onSelectLanguage = { tag ->
                                    val next = (currentTags + tag).distinct()
                                    val res = runSystemAction {
                                        repo.systemBackend.updateSystemLanguageTags(next)
                                    }
                                    if (res.isOk) navigateBack()
                                },
                            )
                        }
                        SettingsRoute.AppLanguagesList -> {
                            val apps = rememberAsyncState(
                                systemRevision,
                                initialValue = emptyList<AppLanguageRowUi>(),
                                errorLabel = "Couldn’t load app languages",
                            ) {
                                repo.systemBackend.loadAppLanguagesList()
                            }
                            SetAppLanguagesListScreen(
                                apps = apps,
                                onBack = { navigateBack() },
                                onSelectApp = { pkg, uid ->
                                    navigateTo(SettingsRoute.AppLanguage(pkg, uid))
                                },
                            )
                        }
                        SettingsRoute.RegionalPreferences -> {
                            val regState = rememberAsyncState(
                                systemRevision,
                                initialValue = RegionalPreferencesUiState(),
                                errorLabel = "Couldn’t load regional preferences",
                            ) {
                                repo.systemBackend.loadRegionalPreferences()
                            }
                            SetRegionalPreferencesScreen(
                                state = regState,
                                onBack = { navigateBack() },
                                onSave = { temp, fw, ms ->
                                    runSystemAction {
                                        repo.systemBackend.saveRegionalPreferences(temp, fw, ms)
                                    }
                                },
                            )
                        }
                        SettingsRoute.VoiceInput -> {
                            val voiceServices = rememberAsyncState(
                                systemRevision,
                                initialValue = emptyList<VoiceInputItemUi>(),
                                errorLabel = "Couldn’t load voice input services",
                            ) {
                                repo.systemBackend.loadVoiceInputServices()
                            }
                            SetVoiceInputScreen(
                                services = voiceServices,
                                onBack = { navigateBack() },
                                onSelectService = { comp ->
                                    runSystemAction { repo.systemBackend.setVoiceInputService(comp) }
                                },
                            )
                        }
                        SettingsRoute.TextToSpeech -> {
                            val ttsState = rememberAsyncState(
                                systemRevision,
                                initialValue = TtsUiState(),
                                errorLabel = "Couldn’t load text-to-speech settings",
                            ) {
                                repo.systemBackend.loadTtsState()
                            }
                            SetTtsScreen(
                                state = ttsState,
                                onBack = { navigateBack() },
                                onSelectEngine = { pkg ->
                                    runSystemAction { repo.systemBackend.setTtsEngine(pkg) }
                                },
                                onSelectLocale = { tag ->
                                    runSystemAction {
                                        repo.systemBackend.setTtsLocale(ttsState.currentEnginePackage, tag)
                                    }
                                },
                                onSpeechRateChange = { rate ->
                                    runSystemAction { repo.systemBackend.setTtsSpeechRate(rate) }
                                },
                                onPitchChange = { pitch ->
                                    runSystemAction { repo.systemBackend.setTtsPitch(pitch) }
                                },
                                onPlaySample = {
                                    runSystemAction(refresh = false) {
                                        repo.systemBackend.playTtsSample(
                                            ttsState.currentEnginePackage,
                                            ttsState.speechRateRaw,
                                            ttsState.pitchRaw,
                                            ttsState.currentLocaleTag,
                                        )
                                    }
                                },
                                onReset = {
                                    runSystemAction {
                                        val r1 = repo.systemBackend.setTtsSpeechRate(SystemSettingsLogic.TTS_DEFAULT_RATE)
                                        val r2 = repo.systemBackend.setTtsPitch(SystemSettingsLogic.TTS_DEFAULT_PITCH)
                                        if (!r1.isOk) r1 else r2
                                    }
                                },
                                onOpenEngineSettings = { pkg ->
                                    runSystemAction(refresh = false) {
                                        repo.systemBackend.launchTtsEngineSettings(pkg)
                                    }
                                },
                            )
                        }
                        SettingsRoute.Keyboard -> SetKeyboardScreen(
                            state = uiState.keyboard,
                            onBack = { navigateBack() },
                            onToggleEnglish = {
                                runAction {
                                    repo.setKeyboardLanguageEnabled(
                                        VibeKeyboardSettingsContract.LANG_EN,
                                        !uiState.keyboard.englishOn,
                                    )
                                }
                            },
                            onToggleGreek = {
                                runAction {
                                    repo.setKeyboardLanguageEnabled(
                                        VibeKeyboardSettingsContract.LANG_EL,
                                        !uiState.keyboard.greekOn,
                                    )
                                }
                            },
                            onOpenInputMethods = { navigateTo(SettingsRoute.ManageKeyboards) },
                            onToggleHapticOnKeypress = { on -> runAction { repo.setTouchHapticsOn(on) } },
                            onToggleWordSuggestions = { on -> runAction { repo.setWordSuggestionsOn(on) } },
                            onToggleClipboardHistory = { on -> runAction { repo.setClipboardHistoryOn(on) } },
                        )
                        SettingsRoute.ManageKeyboards -> {
                            val kbState = rememberAsyncState(
                                systemRevision,
                                initialValue = ManageKeyboardsUiState(),
                                errorLabel = "Couldn’t load keyboards",
                            ) {
                                repo.systemBackend.loadManageKeyboards()
                            }
                            SetManageKeyboardsScreen(
                                state = kbState,
                                onBack = { navigateBack() },
                                onToggleKeyboard = { id, on ->
                                    runSystemAction { repo.systemBackend.setVirtualKeyboardEnabled(id, on) }
                                },
                                onOpenKeyboardSettings = { pkg, act ->
                                    runSystemAction(refresh = false) {
                                        repo.systemBackend.launchKeyboardSettings(pkg, act)
                                    }
                                },
                            )
                        }
                        SettingsRoute.Gestures -> SetGesturesScreen(
                            state = uiState.gestures,
                            onBack = { navigateBack() },
                            onToggleLiftToCheck = { on -> runAction { repo.setLiftToCheck(on) } },
                            onToggleTapToCheck = { on -> runAction { repo.setTapToCheckOn(on) } },
                            onToggleQuickCamera = { on -> runAction { repo.setQuickCamera(on) } },
                            onToggleOneHanded = { on -> runAction { repo.setOneHandedMode(on) } },
                            onOpenNavigationSettings = { navigateTo(SettingsRoute.SystemNavigation) },
                            onOpenPowerButtonHold = { navigateTo(SettingsRoute.PowerButtonHold) },
                        )
                        SettingsRoute.SystemNavigation -> {
                            val navState = rememberAsyncState(
                                systemRevision,
                                initialValue = SystemNavigationUiState(),
                                errorLabel = "Couldn’t load navigation mode",
                            ) {
                                repo.systemBackend.loadSystemNavigation()
                            }
                            SetSystemNavigationScreen(
                                state = navState,
                                onBack = { navigateBack() },
                                onSelectOverlay = { pkg ->
                                    runSystemAction { repo.systemBackend.setNavigationModeOverlay(pkg) }
                                },
                                onSelectLeftSensitivity = { scale ->
                                    runSystemAction { repo.systemBackend.setBackGestureSensitivity(true, scale) }
                                },
                                onSelectRightSensitivity = { scale ->
                                    runSystemAction { repo.systemBackend.setBackGestureSensitivity(false, scale) }
                                },
                            )
                        }
                        SettingsRoute.PowerButtonHold -> {
                            val pbState = rememberAsyncState(
                                systemRevision,
                                initialValue = PowerButtonHoldUiState(),
                                errorLabel = "Couldn’t load power button settings",
                            ) {
                                repo.systemBackend.loadPowerButtonHold()
                            }
                            SetPowerButtonHoldScreen(
                                state = pbState,
                                onBack = { navigateBack() },
                                onSelectBehavior = { behavior ->
                                    runSystemAction { repo.systemBackend.setPowerButtonLongPress(behavior) }
                                },
                            )
                        }
                        SettingsRoute.DateTime -> SetDateTimeScreen(
                            state = uiState.dateTime,
                            onBack = { navigateBack() },
                            onToggleAutoTime = { on ->
                                runSystemAction { repo.systemBackend.setAutoTimeConfig(on) }
                            },
                            onToggleAutoTimeZone = { on ->
                                runSystemAction { repo.systemBackend.setAutoTimeZoneConfig(on) }
                            },
                            onOpenManualDateTime = { navigateTo(SettingsRoute.DateTimeManual) },
                            onOpenTimeZonePicker = { navigateTo(SettingsRoute.TimeZonePicker) },
                            onToggleLocaleDefault = { on -> runAction { repo.setUseLocaleDefaultTimeFormat(on) } },
                            onToggleUse24Hour = { on -> runAction { repo.setUse24Hour(on) } },
                        )
                        SettingsRoute.DateTimeManual -> {
                            val dtState = rememberAsyncState(
                                systemRevision,
                                initialValue = DateTimeManualUiState(),
                                errorLabel = "Couldn’t load date and time",
                            ) {
                                repo.systemBackend.loadDateTimeManual()
                            }
                            SetManualDateTimeScreen(
                                state = dtState,
                                onBack = { navigateBack() },
                                onToggleAutoTime = { on ->
                                    runSystemAction { repo.systemBackend.setAutoTimeConfig(on) }
                                },
                                onSaveEpochMillis = { ms ->
                                    val res = runSystemAction { repo.systemBackend.setManualDateTime(ms) }
                                    if (res.isOk) navigateBack()
                                },
                                onToggleGeoTz = { on ->
                                    runSystemAction {
                                        repo.systemBackend.setAutoTimeZoneConfig(dtState.autoTimeZoneOn, on)
                                    }
                                },
                            )
                        }
                        SettingsRoute.TimeZonePicker -> {
                            val dtState = rememberAsyncState(
                                systemRevision,
                                initialValue = DateTimeManualUiState(),
                                errorLabel = "Couldn’t load time zone",
                            ) {
                                repo.systemBackend.loadDateTimeManual()
                            }
                            val zones = rememberAsyncState(
                                Unit,
                                initialValue = emptyList<TimeZoneOptionUi>(),
                                errorLabel = "Couldn’t load time zones",
                            ) {
                                repo.systemBackend.loadTimeZones()
                            }
                            SetTimeZonePickerScreen(
                                zones = zones,
                                currentZoneId = dtState.timeZoneId,
                                autoTimeZoneOn = dtState.autoTimeZoneOn,
                                onBack = { navigateBack() },
                                onSelectZone = { id ->
                                    val res = runSystemAction { repo.systemBackend.setManualTimeZone(id) }
                                    if (res.isOk) navigateBack()
                                },
                            )
                        }
                        SettingsRoute.About -> SetAboutScreen(
                            state = uiState.about,
                            onBack = { navigateBack() },
                            onOpenEmergencyInfo = { navigateTo(SettingsRoute.Safety) },
                            onOpenLicences = { navigateTo(SettingsRoute.Licences) },
                            onBuildNumberTap = { handleBuildNumberTap() },
                            onRenameDevice = { newName ->
                                runDevAction { repo.developerBackend.setDeviceName(newName) }
                            },
                            buildNumberHint = buildNumberHint,
                        )
                        SettingsRoute.DeveloperOptions -> {
                            val devState = rememberAsyncState(
                                devRevision,
                                initialValue = DeveloperOptionsUiState(),
                                errorLabel = "Couldn’t load developer options",
                            ) {
                                repo.developerBackend.readDeveloperOptionsState()
                            }
                            SetDeveloperOptionsScreen(
                                state = devState,
                                onBack = { navigateBack() },
                                onToggleMaster = { on ->
                                    runDevAction { repo.developerBackend.setDeveloperOptionsEnabled(on) }
                                },
                                onToggleStayAwake = { on ->
                                    runDevAction { repo.developerBackend.setStayAwake(on) }
                                },
                                onToggleOemUnlock = { on ->
                                    if (on) requestOemUnlock()
                                    else runDevAction { repo.developerBackend.setOemUnlockAllowedByUser(false) }
                                },
                                onToggleAutoSystemUpdates = { on ->
                                    runDevAction { repo.developerBackend.setAutomaticSystemUpdates(on) }
                                },
                                onToggleAdb = { on ->
                                    runDevAction { repo.developerBackend.setAdbEnabled(on) }
                                },
                                onToggleWirelessAdb = { on ->
                                    runDevAction { repo.developerBackend.setWirelessAdbEnabled(on) }
                                },
                                onOpenWirelessAdb = { navigateTo(SettingsRoute.WirelessDebugging) },
                                onRevokeAdbKeys = {
                                    runDevAction { repo.developerBackend.revokeAdbKeys() }
                                },
                                onToggleAdbAuthTimeout = { disabled ->
                                    runDevAction { repo.developerBackend.setAdbAuthTimeoutDisabled(disabled) }
                                },
                                onToggleBugreportInPower = { on ->
                                    runDevAction { repo.developerBackend.setBugreportInPower(on) }
                                },
                                onToggleVerifyAppsOverUsb = { on ->
                                    runDevAction { repo.developerBackend.setVerifyAppsOverUsb(on) }
                                },
                                onToggleVerifyBytecodeDebuggable = { on ->
                                    runDevAction { repo.developerBackend.setVerifyBytecodeDebuggable(on) }
                                },
                                onToggleViewAttributes = { on ->
                                    runDevAction { repo.developerBackend.setViewAttributes(on) }
                                },
                                onToggleShowRefreshRate = { on ->
                                    runDevAction { repo.developerBackend.setShowRefreshRate(on) }
                                },
                                onToggleForcePeakRefreshRate = { on ->
                                    runDevAction { repo.developerBackend.setForcePeakRefreshRate(on) }
                                },
                                onSelectLoggerBufferSize = { size ->
                                    runDevAction { repo.developerBackend.setLoggerBufferSize(size) }
                                },
                                onSelectBtSnoopLogMode = { mode ->
                                    runDevAction { repo.developerBackend.setBtSnoopLogMode(mode) }
                                },
                                onToggleWifiVerboseLogging = { on ->
                                    runDevAction { repo.developerBackend.setWifiVerboseLogging(on) }
                                },
                                onToggleWifiScanThrottling = { on ->
                                    runDevAction { repo.developerBackend.setWifiScanThrottling(on) }
                                },
                                onToggleMobileDataAlwaysOn = { on ->
                                    runDevAction { repo.developerBackend.setMobileDataAlwaysOn(on) }
                                },
                                onToggleTetheringHardwareOffload = { on ->
                                    runDevAction { repo.developerBackend.setTetheringHardwareOffload(on) }
                                },
                                onSelectDefaultUsbFunction = { opt ->
                                    runDevAction { repo.developerBackend.setDefaultUsbFunction(opt) }
                                },
                                onSelectBtAvrcpVersion = { v ->
                                    runDevAction { repo.developerBackend.setBtAvrcpVersion(v) }
                                },
                                onSelectBtMapVersion = { v ->
                                    runDevAction { repo.developerBackend.setBtMapVersion(v) }
                                },
                                onToggleBtShowDevicesWithoutNames = { on ->
                                    runDevAction { repo.developerBackend.setBtShowDevicesWithoutNames(on) }
                                },
                                onToggleBtA2dpOffloadDisabled = { disabled ->
                                    runDevAction { repo.developerBackend.setBtA2dpOffloadDisabled(disabled) }
                                },
                                onSelectBtMaxConnectedAudioDevices = { v ->
                                    runDevAction { repo.developerBackend.setBtMaxConnectedAudioDevices(v) }
                                },
                                onToggleShowTouches = { on ->
                                    runDevAction { repo.developerBackend.setShowTouches(on) }
                                },
                                onTogglePointerLocation = { on ->
                                    runDevAction { repo.developerBackend.setPointerLocation(on) }
                                },
                                onToggleShowLayoutBounds = { on ->
                                    runDevAction { repo.developerBackend.setShowLayoutBounds(on) }
                                },
                                onToggleForceRtl = { on ->
                                    runDevAction { repo.developerBackend.setForceRtl(on) }
                                },
                                onSelectAnimationScale = { which, scale ->
                                    runDevAction { repo.developerBackend.setAnimationScale(which, scale) }
                                },
                                onSetSmallestWidthDp = { dp ->
                                    runDevAction { repo.developerBackend.setSmallestWidthDp(dp) }
                                },
                                onToggleForce4xMsaa = { on ->
                                    runDevAction { repo.developerBackend.setForce4xMsaa(on) }
                                },
                                onToggleDisableHwOverlays = { on ->
                                    runDevAction { repo.developerBackend.setDisableHwOverlays(on) }
                                },
                                onToggleStrictMode = { on ->
                                    runDevAction { repo.developerBackend.setStrictMode(on) }
                                },
                                onSelectProfileHwuiRendering = { mode ->
                                    runDevAction { repo.developerBackend.setProfileHwuiRenderingMode(mode) }
                                },
                                onToggleDisableUsbAudioRouting = { on ->
                                    runDevAction { repo.developerBackend.setDisableUsbAudioRouting(on) }
                                },
                                onToggleDontKeepActivities = { on ->
                                    runDevAction { repo.developerBackend.setDontKeepActivities(on) }
                                },
                                onSelectBackgroundProcessLimit = { limit ->
                                    runDevAction { repo.developerBackend.setBackgroundProcessLimit(limit) }
                                },
                                onToggleShowBackgroundAnrs = { on ->
                                    runDevAction { repo.developerBackend.setShowBackgroundAnrs(on) }
                                },
                                onToggleForceResizableActivities = { on ->
                                    runDevAction { repo.developerBackend.setForceResizableActivities(on) }
                                },
                                onToggleEnableFreeformWindows = { on ->
                                    runDevAction { repo.developerBackend.setEnableFreeformWindows(on) }
                                },
                                onSelectCachedAppsFreezer = { mode ->
                                    runDevAction { repo.developerBackend.setCachedAppsFreezerMode(mode) }
                                },
                                onToggleFullGnssMeasurements = { on ->
                                    runDevAction { repo.developerBackend.setFullGnssMeasurements(on) }
                                },
                            )
                        }
                        SettingsRoute.WirelessDebugging -> {
                            val wdState = rememberAsyncState(
                                devRevision,
                                wirelessPairingCode,
                                wirelessPairingAddr,
                                initialValue = WirelessDebuggingUiState(
                                    pairingCode = wirelessPairingCode,
                                    pairingIpAndPort = wirelessPairingAddr,
                                ),
                                errorLabel = "Couldn’t load wireless debugging",
                            ) {
                                repo.developerBackend.readWirelessDebuggingState().copy(
                                    pairingCode = wirelessPairingCode,
                                    pairingIpAndPort = wirelessPairingAddr,
                                )
                            }
                            SetWirelessDebuggingScreen(
                                state = wdState,
                                onBack = {
                                    if (wirelessPairingCode != null) {
                                        wirelessPairingCode = null
                                        wirelessPairingAddr = null
                                        repo.developerBackend.stopPairing()
                                    }
                                    navigateBack()
                                },
                                onToggleEnabled = { on ->
                                    runDevAction { repo.developerBackend.setWirelessAdbEnabled(on) }
                                },
                                onStartPairingByCode = {
                                    runDevAction { repo.developerBackend.startPairingByCode() }
                                },
                                onCancelPairing = {
                                    wirelessPairingCode = null
                                    wirelessPairingAddr = null
                                    runDevAction { repo.developerBackend.stopPairing() }
                                },
                                onForgetPairedDevice = { guid ->
                                    runDevAction { repo.developerBackend.unpairAdbDevice(guid) }
                                },
                            )
                        }
                        SettingsRoute.EmergencySos -> {
                            val sosState = rememberAsyncState(
                                devRevision,
                                initialValue = EmergencySosUiState(),
                                errorLabel = "Couldn’t load Emergency SOS",
                            ) {
                                repo.developerBackend.readEmergencySosState()
                            }
                            SetEmergencySosScreen(
                                state = sosState,
                                onBack = { navigateBack() },
                                onToggleGesture = { on ->
                                    runDevAction { repo.developerBackend.setEmergencyGestureEnabled(on) }
                                },
                                onToggleCountdownSound = { on ->
                                    runDevAction { repo.developerBackend.setEmergencyCountdownSoundEnabled(on) }
                                },
                                onSaveNumberOverride = { num ->
                                    runDevAction { repo.developerBackend.setEmergencyNumberOverride(num) }
                                },
                            )
                        }
                        SettingsRoute.ResetOptions -> {
                            val resetState = rememberAsyncState(
                                devRevision,
                                initialValue = ResetOptionsUiState(),
                                errorLabel = "Couldn’t load reset options",
                            ) {
                                repo.developerBackend.readResetOptionsState()
                            }
                            SetResetOptionsScreen(
                                state = resetState,
                                onBack = { navigateBack() },
                                onResetMobileNetwork = { subId ->
                                    runDevAction { repo.developerBackend.resetMobileNetworkSettings(subId) }
                                },
                                onResetBluetoothWifi = {
                                    runDevAction { repo.developerBackend.resetBluetoothAndWifi() }
                                },
                                onResetAppPreferences = {
                                    runAppsAction { repo.appsBackend.resetAppPreferences() }
                                },
                                onOpenErasePhone = { navigateTo(SettingsRoute.Erase) },
                            )
                        }
                        SettingsRoute.UsbPreferences -> {
                            val usbState = rememberAsyncState(
                                devRevision,
                                initialValue = UsbPreferencesUiState(),
                                errorLabel = "Couldn’t load USB preferences",
                            ) {
                                repo.developerBackend.readUsbPreferencesState()
                            }
                            SetUsbPreferencesScreen(
                                state = usbState,
                                onBack = { navigateBack() },
                                onSelectControlledByThisDevice = { thisDev ->
                                    runDevAction { repo.developerBackend.setUsbControlledByThisDevice(thisDev) }
                                },
                                onSelectUsbFunction = { opt ->
                                    runDevAction { repo.developerBackend.setCurrentUsbFunction(opt) }
                                },
                            )
                        }
                        SettingsRoute.SandboxedGooglePlay -> {
                            val gplayState = rememberAsyncState(
                                devRevision,
                                initialValue = SandboxedGooglePlayUiState(),
                                errorLabel = "Couldn’t load Sandboxed Google Play",
                            ) {
                                repo.developerBackend.readSandboxedGooglePlayState()
                            }
                            SetSandboxedGooglePlayScreen(
                                state = gplayState,
                                onBack = { navigateBack() },
                                onOpenPlayServicesAppInfo = {
                                    navigateTo(
                                        SettingsRoute.AppInfo(
                                            "com.google.android.gms",
                                            repo.appsBackend.myUserId(),
                                        ),
                                    )
                                },
                                onOpenPlayStoreAppInfo = {
                                    navigateTo(
                                        SettingsRoute.AppInfo(
                                            "com.android.vending",
                                            repo.appsBackend.myUserId(),
                                        ),
                                    )
                                },
                                onOpenGoogleSettings = {
                                    runDevAction(refresh = false) { repo.developerBackend.launchGoogleSettings() }
                                },
                                onOpenGoogleLocationAccuracy = {
                                    runDevAction(refresh = false) {
                                        repo.developerBackend.launchGoogleLocationAccuracy()
                                    }
                                },
                                onOpenGmsCompatSettings = {
                                    runDevAction(refresh = false) { repo.developerBackend.launchGmsCompatSettings() }
                                },
                                onOpenLocationSettings = { navigateTo(SettingsRoute.Location) },
                                onOpenPlayServicesBattery = {
                                    navigateTo(
                                        SettingsRoute.AppBattery(
                                            "com.google.android.gms",
                                            repo.appsBackend.myUserId(),
                                        ),
                                    )
                                },
                            )
                        }
                        SettingsRoute.Erase -> SettingsEraseScreen(
                            onBack = { navigateBack() },
                            onConfirmErase = { requestErasePhone() },
                        )
                        SettingsRoute.Licences -> SettingsLicencesScreen(
                            onBack = { navigateBack() },
                            onOpenSystemNotices = { runAction(refresh = false) { repo.launchSystemLicenses() } },
                        )
                        SettingsRoute.Hardware -> SettingsHardwareScreen(
                            entries = uiState.deviceHardwareEntries,
                            onBack = { navigateBack() },
                            onLaunchEntry = { entry ->
                                runAction(refresh = false) { repo.launchDeviceSettingsEntry(entry) }
                            },
                        )
                        SettingsRoute.Search -> SettingsSearchScreen(
                            showHardware = uiState.showHardwareRow,
                            showDeveloperOptions = uiState.system.developerOptionsEnabled,
                            showSandboxedGooglePlay = uiState.apps.sandboxedGooglePlaySummary != null,
                            onBack = { navigateBack() },
                            onOpenRoute = { target ->
                                navigateBack()
                                if (target == SettingsRoute.Internet) openInternet() else navigateTo(target)
                            },
                        )
            else -> Unit
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        actionError = null
        applyIntentRoute(intent)
        requestRouteRefresh()
    }

    override fun onStart() {
        super.onStart()
        isActivityStarted = true
        startGeneration++
    }

    override fun onStop() {
        isActivityStarted = false
        if (!isChangingConfigurations && isPrivilegedSecurityRoute(currentRoute)) {
            clearSecurityDraftsAndSession()
            while (backStack.size > 1 && isPrivilegedSecurityRoute(backStack.last())) {
                backStack.removeAt(backStack.lastIndex)
            }
        }
        super.onStop()
    }

    override fun onDestroy() {
        clearSecurityDraftsAndSession()
        super.onDestroy()
    }

    private fun reportResult(result: SettingsActionResult) {
        actionError = when (result) {
            is SettingsActionResult.Ok -> null
            is SettingsActionResult.Failed -> result.message
        }
    }

    private inline fun runAction(
        refresh: Boolean = true,
        block: () -> SettingsActionResult,
    ): SettingsActionResult {
        val result = block()
        reportResult(result)
        if (refresh || !result.isOk) {
            refreshState()
        }
        return result
    }

    private inline fun runSliderAction(
        action: () -> SettingsActionResult,
        optimistic: () -> Unit,
    ) {
        val result = action()
        reportResult(result)
        if (result.isOk) {
            optimistic()
        } else {
            refreshState()
        }
    }

    private inline fun runDndAction(block: () -> SettingsActionResult): SettingsActionResult {
        val result = block()
        reportResult(result)
        dndRevision++
        if (SettingsLoadingPolicy.domainForRoute(currentRoute) != SettingsDomain.DND_DETAIL) {
            requestRouteRefresh()
        }
        return result
    }

    private inline fun runAppsAction(
        refresh: Boolean = true,
        block: () -> SettingsActionResult,
    ): SettingsActionResult {
        val result = block()
        reportResult(result)
        appsRevision++
        if ((refresh || !result.isOk) &&
            SettingsLoadingPolicy.domainForRoute(currentRoute) != SettingsDomain.APPS_DETAIL
        ) {
            requestRouteRefresh()
        }
        return result
    }

    private inline fun runSecurityAction(
        refresh: Boolean = true,
        block: () -> SettingsActionResult,
    ): SettingsActionResult {
        val result = block()
        reportResult(result)
        securityRevision++
        if ((refresh || !result.isOk) &&
            SettingsLoadingPolicy.domainForRoute(currentRoute) != SettingsDomain.CREDENTIAL_DETAIL
        ) {
            requestRouteRefresh()
        }
        return result
    }

    private fun isCredentialEntryRoute(route: SettingsRoute): Boolean = when (route) {
        is SettingsRoute.ConfirmCredential,
        is SettingsRoute.ChoosePinPassword,
        is SettingsRoute.ChoosePattern -> true
        else -> false
    }

    private fun isPrivilegedSecurityRoute(route: SettingsRoute): Boolean = when (route) {
        is SettingsRoute.ConfirmCredential,
        is SettingsRoute.ScreenLock,
        is SettingsRoute.ChoosePinPassword,
        is SettingsRoute.ChoosePattern,
        SettingsRoute.FingerprintSettings,
        is SettingsRoute.FingerprintEnroll -> true
        else -> false
    }

    private fun updateWindowSecureFlag(route: SettingsRoute) {
        if (isCredentialEntryRoute(route)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun clearSecurityDrafts() {
        firstSecretDraft?.fill('\u0000')
        firstSecretDraft = null
        firstPatternDraft = null
        drawnPatternCells = emptyList()
        chooseSecretAutoConfirmManual = false
    }

    private fun clearSecurityDraftsAndSession() {
        clearSecurityDrafts()
        repo.securityBackend.clearSession()
    }

    private fun openScreenLockFlow(
        requestedMinComplexity: Int = SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE,
        devicePasswordRequirementOnly: Boolean = false,
        hideInsecure: Boolean = false,
    ) {
        actionError = null
        clearSecurityDrafts()
        if (repo.securityBackend.isDeviceSecure()) {
            confirmCredState = repo.securityBackend.loadConfirmCredentialState()
            navigateTo(
                SettingsRoute.ConfirmCredential(
                    purpose = SecurityConfirmPurpose.OPEN_SCREEN_LOCK,
                    requestedMinComplexity = requestedMinComplexity,
                    devicePasswordRequirementOnly = devicePasswordRequirementOnly,
                    hideInsecure = hideInsecure,
                ),
            )
        } else {
            navigateTo(
                SettingsRoute.ScreenLock(
                    forFingerprintSetup = false,
                    requestedMinComplexity = requestedMinComplexity,
                    devicePasswordRequirementOnly = devicePasswordRequirementOnly,
                    hideInsecure = hideInsecure,
                ),
            )
        }
    }

    private fun openFingerprintFlow(startInEnroll: Boolean) {
        actionError = null
        clearSecurityDrafts()
        if (!repo.securityBackend.bridge.hasFingerprintHardware()) {
            reportResult(
                SettingsActionResult.failed(
                    "Fingerprint unavailable",
                    detail = "no fingerprint sensor detected",
                ),
            )
            return
        }
        if (repo.securityBackend.isDeviceSecure()) {
            confirmCredState = repo.securityBackend.loadConfirmCredentialState()
            navigateTo(
                SettingsRoute.ConfirmCredential(
                    purpose = if (startInEnroll) {
                        SecurityConfirmPurpose.START_FINGERPRINT_ENROLL
                    } else {
                        SecurityConfirmPurpose.OPEN_FINGERPRINT_SETTINGS
                    },
                ),
            )
        } else {
            // AOSP FingerprintSettings.launchChooseOrConfirmLock: require a secure screen lock
            // before enrolling fingerprints.
            navigateTo(
                SettingsRoute.ScreenLock(
                    forFingerprintSetup = true,
                    hideInsecure = true,
                ),
            )
        }
    }

    private fun submitConfirmCredential(
        route: SettingsRoute.ConfirmCredential,
        input: SecurityPlatformBridge.CredentialInput,
    ) {
        confirmCredState = confirmCredState.copy(verifying = true, errorMessage = null)
        val needGkHandle = route.purpose != SecurityConfirmPurpose.OPEN_SCREEN_LOCK
        repo.securityBackend.verifyCurrentCredential(
            input = input,
            requestGatekeeperPasswordHandle = needGkHandle,
        ) { result ->
            input.zeroize()
            if (result.matched) {
                confirmCredState = confirmCredState.copy(verifying = false, errorMessage = null)
                when (route.purpose) {
                    SecurityConfirmPurpose.OPEN_SCREEN_LOCK -> {
                        replaceTopRoute(
                            SettingsRoute.ScreenLock(
                                forFingerprintSetup = false,
                                requestedMinComplexity = route.requestedMinComplexity,
                                devicePasswordRequirementOnly = route.devicePasswordRequirementOnly,
                                hideInsecure = route.hideInsecure,
                            ),
                        )
                    }
                    SecurityConfirmPurpose.OPEN_FINGERPRINT_SETTINGS,
                    SecurityConfirmPurpose.START_FINGERPRINT_ENROLL -> {
                        repo.securityBackend.ensureFingerprintChallengeAndHat { hatRes ->
                            if (!hatRes.isOk) {
                                reportResult(hatRes)
                                cancelSecurityFlow()
                            } else if (route.purpose == SecurityConfirmPurpose.START_FINGERPRINT_ENROLL) {
                                replaceTopRoute(SettingsRoute.FingerprintEnroll(skipIntro = false))
                                initEnrollState(skipIntro = false)
                            } else {
                                replaceTopRoute(SettingsRoute.FingerprintSettings)
                                securityRevision++
                            }
                        }
                    }
                }
            } else {
                val wrongLabel = when (confirmCredState.currentKind) {
                    SecuritySettingsLogic.ScreenLockKind.PATTERN -> "Wrong pattern"
                    SecuritySettingsLogic.ScreenLockKind.PASSWORD -> "Wrong password"
                    else -> "Wrong PIN"
                }
                val lockoutMs = maxOf(result.timeoutMs, repo.securityBackend.bridge.getLockoutRemainingMs(repo.securityBackend.myUserId()))
                confirmCredState = confirmCredState.copy(
                    verifying = false,
                    errorMessage = result.errorMessage ?: wrongLabel,
                    lockoutRemainingMs = lockoutMs,
                    failedAttempts = repo.securityBackend.bridge.getCurrentFailedPasswordAttempts(
                        repo.securityBackend.myUserId(),
                    ),
                )
            }
        }
    }

    private fun clearScreenLockNow(disableLockScreen: Boolean) {
        repo.securityBackend.clearScreenLock(disableLockScreen = disableLockScreen) { res ->
            reportResult(res)
            securityRevision++
            refreshState()
            if (res.isOk) {
                if (backStack.size > 1) {
                    backStack.removeAt(backStack.lastIndex)
                } else if (launchedDirectly) {
                    setResult(RESULT_OK)
                    finish()
                }
            }
        }
    }

    private fun openChooseSecret(
        isAlphaMode: Boolean,
        forFingerprintSetup: Boolean,
        requestedMinComplexity: Int,
        devicePasswordRequirementOnly: Boolean,
    ) {
        clearSecurityDrafts()
        val initialMessages = repo.securityBackend.validateNewPinOrPassword(
            chars = CharArray(0),
            isAlphaMode = isAlphaMode,
            requestedMinComplexity = requestedMinComplexity,
            devicePasswordRequirementOnly = devicePasswordRequirementOnly,
        )
        chooseSecretState = ChoosePinPasswordUiState(
            isAlphaMode = isAlphaMode,
            stage = ChooseSecretStage.ENTER,
            validationMessages = initialMessages,
            isCurrentInputValid = false,
            showAutoPinConfirmOption = false,
            autoPinConfirmChecked = false,
            saving = false,
            forFingerprintSetup = forFingerprintSetup,
        )
        navigateTo(
            SettingsRoute.ChoosePinPassword(
                isAlphaMode = isAlphaMode,
                forFingerprintSetup = forFingerprintSetup,
                requestedMinComplexity = requestedMinComplexity,
                devicePasswordRequirementOnly = devicePasswordRequirementOnly,
            ),
        )
    }

    private fun updateChooseSecretValidation(
        route: SettingsRoute.ChoosePinPassword,
        chars: CharArray,
    ) {
        val messages = repo.securityBackend.validateNewPinOrPassword(
            chars = chars,
            isAlphaMode = route.isAlphaMode,
            requestedMinComplexity = route.requestedMinComplexity,
            devicePasswordRequirementOnly = route.devicePasswordRequirementOnly,
        )
        val valid = messages.isEmpty() && chars.isNotEmpty()
        val showAutoConfirm = valid &&
            !route.isAlphaMode &&
            chars.size >= SecuritySettingsLogic.MIN_AUTO_PIN_CONFIRM_LENGTH
        val autoChecked = if (!showAutoConfirm) {
            false
        } else if (chooseSecretAutoConfirmManual) {
            chooseSecretState.autoPinConfirmChecked
        } else {
            chars.size == SecuritySettingsLogic.MIN_AUTO_PIN_CONFIRM_LENGTH
        }
        chooseSecretState = chooseSecretState.copy(
            validationMessages = messages,
            isCurrentInputValid = valid,
            showAutoPinConfirmOption = showAutoConfirm,
            autoPinConfirmChecked = autoChecked,
            errorMessage = null,
        )
    }

    private fun handleChooseSecretFirstSubmit(
        route: SettingsRoute.ChoosePinPassword,
        chars: CharArray,
    ) {
        val messages = repo.securityBackend.validateNewPinOrPassword(
            chars = chars,
            isAlphaMode = route.isAlphaMode,
            requestedMinComplexity = route.requestedMinComplexity,
            devicePasswordRequirementOnly = route.devicePasswordRequirementOnly,
        )
        if (messages.isNotEmpty()) {
            chars.fill('\u0000')
            chooseSecretState = chooseSecretState.copy(
                validationMessages = messages,
                isCurrentInputValid = false,
            )
            return
        }
        firstSecretDraft?.fill('\u0000')
        firstSecretDraft = chars
        chooseSecretState = chooseSecretState.copy(
            stage = ChooseSecretStage.CONFIRM,
            validationMessages = emptyList(),
            errorMessage = null,
        )
    }

    private fun handleChooseSecretConfirmSubmit(
        route: SettingsRoute.ChoosePinPassword,
        chars: CharArray,
    ) {
        val first = firstSecretDraft
        if (first == null || !first.contentEquals(chars)) {
            chars.fill('\u0000')
            chooseSecretState = chooseSecretState.copy(stage = ChooseSecretStage.CONFIRM_MISMATCH)
            return
        }
        chooseSecretState = chooseSecretState.copy(saving = true, errorMessage = null)
        val input = SecurityPlatformBridge.CredentialInput(
            kind = if (route.isAlphaMode) {
                SecuritySettingsLogic.ScreenLockKind.PASSWORD
            } else {
                SecuritySettingsLogic.ScreenLockKind.PIN
            },
            secretChars = chars,
        )
        val autoConfirm = if (!route.isAlphaMode) chooseSecretState.autoPinConfirmChecked else null
        repo.securityBackend.saveNewCredential(
            newInput = input,
            autoPinConfirm = autoConfirm,
            requestGatekeeperPasswordHandle = route.forFingerprintSetup,
        ) { res ->
            input.zeroize()
            clearSecurityDrafts()
            chooseSecretState = chooseSecretState.copy(saving = false)
            reportResult(res)
            securityRevision++
            refreshState()
            if (res.isOk) {
                completeCredentialCreation(forFingerprintSetup = route.forFingerprintSetup)
            } else {
                chooseSecretState = chooseSecretState.copy(
                    stage = ChooseSecretStage.ENTER,
                    errorMessage = (res as? SettingsActionResult.Failed)?.message,
                )
            }
        }
    }

    private fun openChoosePattern(forFingerprintSetup: Boolean) {
        clearSecurityDrafts()
        choosePatternState = ChoosePatternUiState(
            stage = ChoosePatternStage.DRAW,
            saving = false,
            forFingerprintSetup = forFingerprintSetup,
        )
        navigateTo(SettingsRoute.ChoosePattern(forFingerprintSetup = forFingerprintSetup))
    }

    private fun handleChoosePatternComplete(
        route: SettingsRoute.ChoosePattern,
        cells: List<Int>,
        fromButton: Boolean,
    ) {
        when (choosePatternState.stage) {
            ChoosePatternStage.DRAW,
            ChoosePatternStage.TOO_SHORT -> {
                if (!SecuritySettingsLogic.isPatternValid(cells)) {
                    drawnPatternCells = emptyList()
                    choosePatternState = choosePatternState.copy(stage = ChoosePatternStage.TOO_SHORT)
                    return
                }
                firstPatternDraft = cells.toList()
                if (fromButton) {
                    drawnPatternCells = emptyList()
                    choosePatternState = choosePatternState.copy(stage = ChoosePatternStage.CONFIRM)
                } else {
                    choosePatternState = choosePatternState.copy(stage = ChoosePatternStage.FIRST_VALID)
                }
            }
            ChoosePatternStage.FIRST_VALID -> {
                if (fromButton && firstPatternDraft != null) {
                    drawnPatternCells = emptyList()
                    choosePatternState = choosePatternState.copy(stage = ChoosePatternStage.CONFIRM)
                }
            }
            ChoosePatternStage.CONFIRM,
            ChoosePatternStage.CONFIRM_MISMATCH -> {
                val first = firstPatternDraft
                if (first == null || cells != first) {
                    drawnPatternCells = emptyList()
                    choosePatternState = choosePatternState.copy(stage = ChoosePatternStage.CONFIRM_MISMATCH)
                    return
                }
                if (!fromButton) {
                    choosePatternState = choosePatternState.copy(stage = ChoosePatternStage.CONFIRMED)
                    return
                }
                saveConfirmedPattern(route, first)
            }
            ChoosePatternStage.CONFIRMED -> {
                val first = firstPatternDraft
                if (fromButton && first != null) {
                    saveConfirmedPattern(route, first)
                }
            }
        }
    }

    private fun saveConfirmedPattern(
        route: SettingsRoute.ChoosePattern,
        cells: List<Int>,
    ) {
        choosePatternState = choosePatternState.copy(saving = true, errorMessage = null)
        val input = SecurityPlatformBridge.CredentialInput(
            kind = SecuritySettingsLogic.ScreenLockKind.PATTERN,
            patternCells = cells,
        )
        repo.securityBackend.saveNewCredential(
            newInput = input,
            autoPinConfirm = null,
            requestGatekeeperPasswordHandle = route.forFingerprintSetup,
        ) { res ->
            clearSecurityDrafts()
            choosePatternState = choosePatternState.copy(saving = false)
            reportResult(res)
            securityRevision++
            refreshState()
            if (res.isOk) {
                completeCredentialCreation(forFingerprintSetup = route.forFingerprintSetup)
            } else {
                choosePatternState = choosePatternState.copy(
                    stage = ChoosePatternStage.DRAW,
                    errorMessage = (res as? SettingsActionResult.Failed)?.message,
                )
            }
        }
    }

    private fun completeCredentialCreation(forFingerprintSetup: Boolean) {
        if (forFingerprintSetup) {
            repo.securityBackend.ensureFingerprintChallengeAndHat { hatRes ->
                if (!hatRes.isOk) {
                    reportResult(hatRes)
                    cancelSecurityFlow()
                } else {
                    popSecuritySetupRoutes()
                    navigateTo(SettingsRoute.FingerprintEnroll(skipIntro = false))
                    initEnrollState(skipIntro = false)
                }
            }
        } else {
            popSecuritySetupRoutes()
            repo.securityBackend.clearSession()
            if (launchedDirectly) {
                setResult(RESULT_OK)
                finish()
            }
        }
    }

    private fun popSecuritySetupRoutes() {
        while (backStack.size > 1 && (
                backStack.last() is SettingsRoute.ChoosePinPassword ||
                    backStack.last() is SettingsRoute.ChoosePattern ||
                    backStack.last() is SettingsRoute.ScreenLock ||
                    backStack.last() is SettingsRoute.ConfirmCredential
                )
        ) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    private fun cancelChooseSecretOrPattern() {
        clearSecurityDrafts()
        navigateBack()
    }

    private fun cancelSecurityFlow() {
        clearSecurityDraftsAndSession()
        navigateBack()
    }

    private fun startFingerprintEnrollRoute(skipIntro: Boolean) {
        initEnrollState(skipIntro = skipIntro)
        navigateTo(SettingsRoute.FingerprintEnroll(skipIntro = skipIntro))
    }

    private fun initEnrollState(skipIntro: Boolean) {
        val sensor = repo.securityBackend.bridge.getFingerprintSensorInfo()
        enrollState = FingerprintEnrollUiState(
            step = if (skipIntro) FingerprintEnrollStep.FIND_SENSOR else FingerprintEnrollStep.INTRO,
            sensor = sensor,
        )
    }

    private fun beginHardwareEnrollment() {
        val sensor = repo.securityBackend.bridge.getFingerprintSensorInfo()
        enrollState = FingerprintEnrollUiState(
            step = FingerprintEnrollStep.ENROLLING,
            sensor = sensor,
            totalSteps = -1,
            remainingSteps = -1,
            progressFraction = 0f,
            stageTitle = SecuritySettingsLogic.UdfpsEnrollStage.UNKNOWN.title,
            stageDescription = SecuritySettingsLogic.UdfpsEnrollStage.UNKNOWN.description,
            overlayShown = !sensor.isUdfps,
        )
        val listener = object : SecurityPlatformBridge.EnrollListener {
            override fun onEnrollmentHelp(helpMsgId: Int, helpString: String?) {
                if (!helpString.isNullOrBlank()) {
                    mainHandler.post {
                        enrollState = enrollState.copy(helpMessage = helpString)
                    }
                }
            }

            override fun onEnrollmentError(errMsgId: Int, errString: String?) {
                mainHandler.post {
                    if (errMsgId == FingerprintManager.FINGERPRINT_ERROR_CANCELED) {
                        return@post
                    }
                    enrollState = enrollState.copy(
                        step = FingerprintEnrollStep.ERROR,
                        errorMessage = errString?.takeIf { it.isNotBlank() }
                            ?: "Fingerprint enrollment error ($errMsgId)",
                        pointerDown = false,
                    )
                }
            }

            override fun onEnrollmentProgress(remaining: Int) {
                mainHandler.post {
                    val total = if (enrollState.totalSteps <= 0) remaining.coerceAtLeast(1) else enrollState.totalSteps
                    if (remaining == 0) {
                        repo.securityBackend.cancelEnrollment()
                        val enrolled = repo.securityBackend.bridge.getEnrolledFingerprints(
                            repo.securityBackend.myUserId(),
                        ).size
                        val maxT = enrollState.sensor.maxTemplates
                        enrollState = enrollState.copy(
                            step = FingerprintEnrollStep.FINISH,
                            totalSteps = total,
                            remainingSteps = 0,
                            progressFraction = 1f,
                            helpMessage = null,
                            pointerDown = false,
                            enrolledCount = enrolled,
                            canAddAnother = enrolled < maxT,
                        )
                        securityRevision++
                        refreshState()
                    } else {
                        val stage = SecuritySettingsLogic.udfpsEnrollStage(
                            totalSteps = total,
                            remainingSteps = remaining,
                            thresholds = enrollState.sensor.stageThresholds,
                        )
                        enrollState = enrollState.copy(
                            totalSteps = total,
                            remainingSteps = remaining,
                            progressFraction = SecuritySettingsLogic.enrollmentProgressFraction(total, remaining),
                            stageTitle = stage.title,
                            stageDescription = stage.description,
                            helpMessage = null,
                        )
                    }
                }
            }

            override fun onAcquired(isAcquiredGood: Boolean) {
                mainHandler.post {
                    enrollState = enrollState.copy(pointerDown = false)
                }
            }

            override fun onUdfpsPointerDown(sensorId: Int) {
                mainHandler.post {
                    enrollState = enrollState.copy(pointerDown = true)
                }
            }

            override fun onUdfpsPointerUp(sensorId: Int) {
                mainHandler.post {
                    enrollState = enrollState.copy(pointerDown = false)
                }
            }

            override fun onUdfpsOverlayShown() {
                mainHandler.post {
                    enrollState = enrollState.copy(overlayShown = true)
                }
            }
        }
        val res = repo.securityBackend.startEnrollment(listener)
        if (!res.isOk) {
            enrollState = enrollState.copy(
                step = FingerprintEnrollStep.ERROR,
                errorMessage = (res as? SettingsActionResult.Failed)?.message,
            )
            reportResult(res)
        }
    }

    private fun cancelFingerprintEnroll() {
        repo.securityBackend.cancelEnrollment()
        navigateBack()
    }

    private fun finishFingerprintEnroll() {
        repo.securityBackend.cancelEnrollment()
        securityRevision++
        refreshState()
        if (backStack.size > 1 && backStack[backStack.lastIndex - 1] == SettingsRoute.FingerprintSettings) {
            navigateBack()
        } else if (launchedDirectly) {
            setResult(RESULT_OK)
            clearSecurityDraftsAndSession()
            finish()
        } else {
            replaceTopRoute(SettingsRoute.FingerprintSettings)
        }
    }

    private fun replaceTopRoute(target: SettingsRoute) {
        actionError = null
        if (backStack.isEmpty()) {
            backStack.add(target)
        } else {
            backStack[backStack.lastIndex] = target
        }
    }

    private inline fun runNotifAction(
        refresh: Boolean = true,
        block: () -> Boolean,
    ): Boolean {
        val ok = block()
        val result = if (ok) {
            SettingsActionResult.Ok
        } else {
            repo.notificationsBackend.lastActionResult.takeIf { !it.isOk }
                ?: SettingsActionResult.failed("Couldn’t update notification setting")
        }
        reportResult(result)
        notifRevision++
        if ((refresh || !ok) &&
            SettingsLoadingPolicy.domainForRoute(currentRoute) != SettingsDomain.NOTIFICATIONS_DETAIL
        ) {
            requestRouteRefresh()
        }
        return ok
    }

    private fun openInternet() {
        wifiError = null
        navigateTo(SettingsRoute.Internet)
        lifecycle.coroutineScope.launch {
            val enabled = withContext(ioDispatcher) { repo.readMainNetworkSummary().wifiEnabled }
            if (enabled && currentRoute == SettingsRoute.Internet) {
                val scanRes = withContext(ioDispatcher) { repo.startWifiScan() }
                wifiScanning = scanRes.isOk
                if (!scanRes.isOk) reportResult(scanRes)
                requestRouteRefresh()
            }
        }
    }

    private inline fun runNetworkAction(
        refresh: Boolean = true,
        block: () -> SettingsActionResult,
    ): SettingsActionResult {
        val result = block()
        reportResult(result)
        networkRevision++
        val domain = SettingsLoadingPolicy.domainForRoute(currentRoute)
        if ((refresh || !result.isOk) &&
            domain != SettingsDomain.NETWORK_DETAIL &&
            domain != SettingsDomain.CONNECTED_DETAIL
        ) {
            requestRouteRefresh()
        }
        return result
    }

    private inline fun runSystemAction(
        refresh: Boolean = true,
        block: () -> SettingsActionResult,
    ): SettingsActionResult {
        val result = block()
        reportResult(result)
        systemRevision++
        if ((refresh || !result.isOk) && !isSystemRevisionDetailDomain(SettingsLoadingPolicy.domainForRoute(currentRoute))) {
            requestRouteRefresh()
        }
        return result
    }

    private fun isSystemRevisionDetailDomain(domain: SettingsDomain?): Boolean = when (domain) {
        SettingsDomain.BATTERY_DETAIL,
        SettingsDomain.STORAGE_DETAIL,
        SettingsDomain.DISPLAY_DETAIL,
        SettingsDomain.ACCESSIBILITY_DETAIL,
        SettingsDomain.SECURITY_DETAIL,
        SettingsDomain.LOCATION_DETAIL,
        SettingsDomain.PASSWORDS_DETAIL,
        SettingsDomain.SYSTEM_DETAIL,
        SettingsDomain.LANGUAGES_DETAIL,
        SettingsDomain.KEYBOARD_DETAIL,
        SettingsDomain.GESTURES_DETAIL,
        SettingsDomain.DATE_TIME_DETAIL,
        -> true
        else -> false
    }

    private fun launchSystemRingtonePicker(ringtoneType: Int, title: String) {
        pendingSoundChannel = null
        pendingSystemRingtoneType = ringtoneType
        try {
            ringtonePickerLauncher.launch(
                repo.systemBackend.createRingtonePickerIntent(ringtoneType, title),
            )
        } catch (e: Throwable) {
            pendingSystemRingtoneType = null
            reportResult(SettingsActionResult.failed("Couldn’t open sound picker", e))
        }
    }

    private fun handleSelectWifiNetwork(net: WifiNetworkEntry) {
        wifiError = null
        if (net.connected) {
            navigateTo(SettingsRoute.WifiDetails(net.ssid, net.savedNetworkId))
            return
        }
        when {
            net.savedNetworkId != null -> {
                repo.connectSavedWifi(net.savedNetworkId) { res ->
                    mainHandler.post {
                        wifiError = (res as? SettingsActionResult.Failed)?.message
                        reportResult(res)
                        refreshState()
                    }
                }
            }
            WifiSecuritySupport.isEnterprise(net.authKind) -> {
                navigateTo(
                    SettingsRoute.WifiAddEdit(
                        presetSsid = net.ssid,
                        presetSecurityTypes = net.securityTypes,
                    ),
                )
            }
            !WifiSecuritySupport.requiresPassword(net.authKind) -> {
                repo.connectWifi(net.ssid, null, net.securityTypes) { res ->
                    mainHandler.post {
                        wifiError = (res as? SettingsActionResult.Failed)?.message
                        reportResult(res)
                        refreshState()
                    }
                }
            }
            else -> {
                navigateTo(
                    SettingsRoute.WifiAddEdit(
                        presetSsid = net.ssid,
                        presetSecurityTypes = net.securityTypes,
                    ),
                )
            }
        }
    }

    private fun navigateTo(target: SettingsRoute) {
        actionError = null
        if (backStack.lastOrNull() != target) {
            backStack.add(target)
        }
    }

    private fun navigateBack() {
        actionError = null
        val leaving = backStack.lastOrNull()
        if (leaving is SettingsRoute.FingerprintEnroll) {
            repo.securityBackend.cancelEnrollment()
        }
        if (leaving is SettingsRoute.ChoosePinPassword || leaving is SettingsRoute.ChoosePattern) {
            clearSecurityDrafts()
        }
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
            val next = backStack.lastOrNull()
            if (leaving != null && isPrivilegedSecurityRoute(leaving) &&
                (next == null || !isPrivilegedSecurityRoute(next))
            ) {
                clearSecurityDraftsAndSession()
            }
        } else {
            clearSecurityDraftsAndSession()
            finish()
        }
    }

    private fun applyIntentRoute(intent: Intent?) {
        backStack.clear()
        when (intent?.action) {
            SettingsActions.ACTION_INTERNET -> {
                backStack.add(SettingsRoute.Internet)
                launchedDirectly = true
            }
            SettingsActions.ACTION_BLUETOOTH -> {
                backStack.add(SettingsRoute.Bluetooth)
                launchedDirectly = true
            }
            SettingsActions.ACTION_BATTERY -> {
                backStack.add(SettingsRoute.Battery)
                launchedDirectly = true
            }
            SettingsActions.ACTION_NOTIFICATIONS -> {
                backStack.add(SettingsRoute.Notifications)
                launchedDirectly = true
            }
            SettingsActions.ACTION_APP_NOTIFICATIONS -> {
                val pkg = intent.getStringExtra(Settings.EXTRA_APP_PACKAGE)?.takeIf { it.isNotBlank() }
                if (pkg != null) {
                    val uid = intent.getIntExtra(Settings.EXTRA_APP_UID, -1)
                    val channelId = intent.getStringExtra(Settings.EXTRA_CHANNEL_ID)
                        ?: intent.getStringExtra(AospSettingsTargets.EXTRA_FRAGMENT_ARG_KEY)
                    val convoId = intent.getStringExtra(Settings.EXTRA_CONVERSATION_ID)
                    backStack.add(
                        SettingsRoute.AppNotificationDetail(
                            packageName = pkg,
                            uid = uid,
                            highlightChannelId = channelId?.takeIf { it.isNotBlank() },
                            highlightConversationId = convoId?.takeIf { it.isNotBlank() },
                        ),
                    )
                } else {
                    backStack.add(SettingsRoute.AppNotifications)
                }
                launchedDirectly = true
            }
            SettingsActions.ACTION_CONVERSATIONS -> {
                backStack.add(SettingsRoute.Conversations)
                launchedDirectly = true
            }
            SettingsActions.ACTION_NOTIFICATION_HISTORY -> {
                backStack.add(SettingsRoute.NotificationHistory)
                launchedDirectly = true
            }
            SettingsActions.ACTION_BUBBLES -> {
                backStack.add(SettingsRoute.Bubbles)
                launchedDirectly = true
            }
            SettingsActions.ACTION_LOCK_SCREEN_NOTIFICATIONS -> {
                backStack.add(SettingsRoute.LockScreenNotifications)
                launchedDirectly = true
            }
            SettingsActions.ACTION_DND -> {
                backStack.add(SettingsRoute.DND)
                launchedDirectly = true
            }
            SettingsActions.ACTION_DND_PEOPLE -> {
                backStack.add(SettingsRoute.DndPeople)
                launchedDirectly = true
            }
            SettingsActions.ACTION_DND_APPS -> {
                backStack.add(SettingsRoute.DndApps)
                launchedDirectly = true
            }
            SettingsActions.ACTION_DND_ALARMS -> {
                backStack.add(SettingsRoute.DndAlarms)
                launchedDirectly = true
            }
            SettingsActions.ACTION_DND_SCHEDULES -> {
                backStack.add(SettingsRoute.DndSchedules)
                launchedDirectly = true
            }
            SettingsActions.ACTION_DND_DURATION -> {
                backStack.add(SettingsRoute.DndDuration)
                launchedDirectly = true
            }
            SettingsActions.ACTION_DND_DISPLAY -> {
                backStack.add(SettingsRoute.DndDisplayOptions)
                launchedDirectly = true
            }
            SettingsActions.ACTION_HARDWARE -> {
                if (repo.isAdminUser()) {
                    backStack.add(SettingsRoute.Hardware)
                    launchedDirectly = true
                } else {
                    backStack.add(SettingsRoute.Main)
                    launchedDirectly = false
                }
            }
            else -> {
                val resolvedNetwork = resolveNetworkRouteFromIntent(intent)
                if (resolvedNetwork != null) {
                    backStack.add(resolvedNetwork)
                    launchedDirectly = true
                } else {
                    val resolvedSecurity = resolveSecurityRouteFromIntent(intent)
                    if (resolvedSecurity != null) {
                        backStack.add(resolvedSecurity)
                        launchedDirectly = true
                    } else {
                        val resolvedApps = resolveAppsRouteFromIntent(intent)
                        if (resolvedApps != null) {
                            backStack.add(resolvedApps)
                            launchedDirectly = true
                        } else {
                            val resolvedSystem = resolveSystemRouteFromIntent(intent)
                            if (resolvedSystem != null) {
                                backStack.add(resolvedSystem)
                                launchedDirectly = true
                            } else {
                                val resolvedMore = when (DeveloperSettingsLogic.resolveDestinationForAction(intent?.action)) {
                                    DeveloperSettingsLogic.ResolvedMoreDestination.Main -> SettingsRoute.Main
                                    DeveloperSettingsLogic.ResolvedMoreDestination.DeveloperOptions -> SettingsRoute.DeveloperOptions
                                    DeveloperSettingsLogic.ResolvedMoreDestination.WirelessDebugging -> SettingsRoute.WirelessDebugging
                                    DeveloperSettingsLogic.ResolvedMoreDestination.EmergencySos -> SettingsRoute.EmergencySos
                                    DeveloperSettingsLogic.ResolvedMoreDestination.ResetOptions -> SettingsRoute.ResetOptions
                                    DeveloperSettingsLogic.ResolvedMoreDestination.UsbPreferences -> SettingsRoute.UsbPreferences
                                    DeveloperSettingsLogic.ResolvedMoreDestination.SandboxedGooglePlay -> SettingsRoute.SandboxedGooglePlay
                                    DeveloperSettingsLogic.ResolvedMoreDestination.About -> SettingsRoute.About
                                    null -> null
                                }
                                if (resolvedMore != null) {
                                    backStack.add(resolvedMore)
                                    launchedDirectly = resolvedMore != SettingsRoute.Main
                                } else {
                                    backStack.add(SettingsRoute.Main)
                                    launchedDirectly = false
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun resolveNetworkRouteFromIntent(intent: Intent?): SettingsRoute? {
        if (intent == null) return null
        val subId = intent.getIntExtra(
            Settings.EXTRA_SUB_ID,
            intent.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, -1),
        )
        val wifiKey = intent.getStringExtra("key_chosen_wifientry_key")
            ?: intent.getStringExtra("ssid")
        return when (val dest = NetworkSettingsLogic.resolveNetworkIntent(intent.action, subId, wifiKey)) {
            NetworkSettingsLogic.ResolvedNetworkDestination.Network -> SettingsRoute.Network
            NetworkSettingsLogic.ResolvedNetworkDestination.Internet -> SettingsRoute.Internet
            NetworkSettingsLogic.ResolvedNetworkDestination.WifiSavedNetworks -> SettingsRoute.WifiSavedNetworks
            NetworkSettingsLogic.ResolvedNetworkDestination.WifiPreferences -> SettingsRoute.WifiPreferences
            is NetworkSettingsLogic.ResolvedNetworkDestination.WifiDetails ->
                dest.ssid?.let { SettingsRoute.WifiDetails(it) } ?: SettingsRoute.Internet
            NetworkSettingsLogic.ResolvedNetworkDestination.HotspotTethering -> SettingsRoute.HotspotTethering
            NetworkSettingsLogic.ResolvedNetworkDestination.WifiHotspot -> SettingsRoute.WifiHotspot
            NetworkSettingsLogic.ResolvedNetworkDestination.VpnList -> SettingsRoute.VpnList
            NetworkSettingsLogic.ResolvedNetworkDestination.PrivateDns -> SettingsRoute.PrivateDns
            NetworkSettingsLogic.ResolvedNetworkDestination.DataSaver -> SettingsRoute.DataSaver
            NetworkSettingsLogic.ResolvedNetworkDestination.MobileSims -> SettingsRoute.MobileSims
            is NetworkSettingsLogic.ResolvedNetworkDestination.MobileNetworkDetail ->
                SettingsRoute.MobileNetworkDetail(dest.subId)
            is NetworkSettingsLogic.ResolvedNetworkDestination.ApnList ->
                SettingsRoute.ApnList(dest.subId)
            NetworkSettingsLogic.ResolvedNetworkDestination.Bluetooth -> SettingsRoute.Bluetooth
            NetworkSettingsLogic.ResolvedNetworkDestination.Cast -> SettingsRoute.Cast
            NetworkSettingsLogic.ResolvedNetworkDestination.Printing -> SettingsRoute.Printing
            NetworkSettingsLogic.ResolvedNetworkDestination.Nfc -> SettingsRoute.Nfc
            null -> null
        }
    }

    private fun resolveSecurityRouteFromIntent(intent: Intent?): SettingsRoute? {
        if (intent == null) return null
        val requestedMinComplexity = intent.getIntExtra(
            DevicePolicyManager.EXTRA_PASSWORD_COMPLEXITY,
            SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE,
        )
        val deviceOnly = intent.getBooleanExtra(
            DevicePolicyManager.EXTRA_DEVICE_PASSWORD_REQUIREMENT_ONLY,
            false,
        )
        return when (
            val dest = SecuritySettingsLogic.resolveSecurityIntent(
                action = intent.action,
                requestedMinComplexity = requestedMinComplexity,
                devicePasswordRequirementOnly = deviceOnly,
            )
        ) {
            SecuritySettingsLogic.ResolvedSecurityDestination.Security -> SettingsRoute.Security
            is SecuritySettingsLogic.ResolvedSecurityDestination.ScreenLock -> {
                if (repo.securityBackend.isDeviceSecure()) {
                    confirmCredState = repo.securityBackend.loadConfirmCredentialState()
                    SettingsRoute.ConfirmCredential(
                        purpose = SecurityConfirmPurpose.OPEN_SCREEN_LOCK,
                        requestedMinComplexity = dest.requestedMinComplexity,
                        devicePasswordRequirementOnly = dest.devicePasswordRequirementOnly,
                        hideInsecure = dest.hideInsecure,
                    )
                } else {
                    SettingsRoute.ScreenLock(
                        forFingerprintSetup = false,
                        requestedMinComplexity = dest.requestedMinComplexity,
                        devicePasswordRequirementOnly = dest.devicePasswordRequirementOnly,
                        hideInsecure = dest.hideInsecure,
                    )
                }
            }
            SecuritySettingsLogic.ResolvedSecurityDestination.FingerprintSettings -> {
                if (!repo.securityBackend.bridge.hasFingerprintHardware()) {
                    SettingsRoute.Lock
                } else if (repo.securityBackend.isDeviceSecure()) {
                    confirmCredState = repo.securityBackend.loadConfirmCredentialState()
                    SettingsRoute.ConfirmCredential(
                        purpose = SecurityConfirmPurpose.OPEN_FINGERPRINT_SETTINGS,
                    )
                } else {
                    SettingsRoute.ScreenLock(
                        forFingerprintSetup = true,
                        hideInsecure = true,
                    )
                }
            }
            SecuritySettingsLogic.ResolvedSecurityDestination.FingerprintEnroll -> {
                if (!repo.securityBackend.bridge.hasFingerprintHardware()) {
                    SettingsRoute.Lock
                } else if (repo.securityBackend.isDeviceSecure()) {
                    confirmCredState = repo.securityBackend.loadConfirmCredentialState()
                    SettingsRoute.ConfirmCredential(
                        purpose = SecurityConfirmPurpose.START_FINGERPRINT_ENROLL,
                    )
                } else {
                    SettingsRoute.ScreenLock(
                        forFingerprintSetup = true,
                        hideInsecure = true,
                    )
                }
            }
            null -> null
        }
    }

    private fun resolveAppsRouteFromIntent(intent: Intent?): SettingsRoute? {
        if (intent == null) return null
        val pkgFromUri = intent.data?.takeIf { it.scheme == "package" }?.schemeSpecificPart
            ?: intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME)
        val userHandle = intent.getParcelableExtra(Intent.EXTRA_USER, UserHandle::class.java)
        val userId = userHandle?.identifier
            ?: intent.getIntExtra(Intent.EXTRA_USER_HANDLE, repo.appsBackend.myUserId())
        val specialKey = intent.getStringExtra(SettingsActions.EXTRA_SPECIAL_ACCESS_KEY)
        return when (val dest = AppsSettingsLogic.resolveAppsIntent(intent.action, pkgFromUri, userId, specialKey)) {
            is AppsSettingsLogic.ResolvedAppsDestination.AppInfo ->
                SettingsRoute.AppInfo(dest.packageName, dest.userId)
            AppsSettingsLogic.ResolvedAppsDestination.AllApps -> SettingsRoute.AllApps
            AppsSettingsLogic.ResolvedAppsDestination.UnusedApps -> SettingsRoute.UnusedApps
            AppsSettingsLogic.ResolvedAppsDestination.SpecialAccess -> SettingsRoute.SpecialAccess
            is AppsSettingsLogic.ResolvedAppsDestination.SpecialAccessList ->
                SettingsRoute.SpecialAccessList(dest.type)
            is AppsSettingsLogic.ResolvedAppsDestination.SpecialAccessDetail ->
                SettingsRoute.SpecialAccessDetail(dest.type, dest.packageName, dest.userId)
            is AppsSettingsLogic.ResolvedAppsDestination.AppStorage ->
                SettingsRoute.AppStorage(dest.packageName, dest.userId)
            is AppsSettingsLogic.ResolvedAppsDestination.AppDataUsage ->
                SettingsRoute.AppDataUsage(dest.packageName, dest.userId)
            is AppsSettingsLogic.ResolvedAppsDestination.AppOpenByDefault ->
                SettingsRoute.AppOpenByDefault(dest.packageName, dest.userId)
            is AppsSettingsLogic.ResolvedAppsDestination.AppLanguage ->
                SettingsRoute.AppLanguage(dest.packageName, dest.userId)
            null -> null
        }
    }

    private fun resolveSystemRouteFromIntent(intent: Intent?): SettingsRoute? {
        if (intent == null) return null
        return when (SystemSettingsLogic.resolveSystemIntent(intent.action)) {
            SystemSettingsLogic.ResolvedSystemDestination.Battery -> SettingsRoute.Battery
            SystemSettingsLogic.ResolvedSystemDestination.BatteryUsage -> SettingsRoute.BatteryUsage
            SystemSettingsLogic.ResolvedSystemDestination.BatterySaver -> SettingsRoute.BatterySaver
            SystemSettingsLogic.ResolvedSystemDestination.Storage -> SettingsRoute.Storage
            SystemSettingsLogic.ResolvedSystemDestination.Sound -> SettingsRoute.Sound
            SystemSettingsLogic.ResolvedSystemDestination.Display -> SettingsRoute.Display
            SystemSettingsLogic.ResolvedSystemDestination.NightLight -> SettingsRoute.NightLight
            SystemSettingsLogic.ResolvedSystemDestination.ScreenTimeout -> SettingsRoute.ScreenTimeout
            SystemSettingsLogic.ResolvedSystemDestination.SystemNavigation -> SettingsRoute.SystemNavigation
            SystemSettingsLogic.ResolvedSystemDestination.Accessibility -> SettingsRoute.Accessibility
            SystemSettingsLogic.ResolvedSystemDestination.AccessibilityColorMotion ->
                SettingsRoute.AccessibilityColorMotion
            SystemSettingsLogic.ResolvedSystemDestination.AccessibilityColorCorrection ->
                SettingsRoute.AccessibilityColorCorrection
            SystemSettingsLogic.ResolvedSystemDestination.AccessibilityColorInversion ->
                SettingsRoute.AccessibilityColorInversion
            SystemSettingsLogic.ResolvedSystemDestination.AccessibilityMagnification ->
                SettingsRoute.AccessibilityMagnification
            SystemSettingsLogic.ResolvedSystemDestination.AccessibilityCaptions ->
                SettingsRoute.AccessibilityCaptions
            SystemSettingsLogic.ResolvedSystemDestination.AccessibilityShortcuts ->
                SettingsRoute.AccessibilityShortcuts
            SystemSettingsLogic.ResolvedSystemDestination.MoreSecurityPrivacy ->
                SettingsRoute.MoreSecurityPrivacy()
            SystemSettingsLogic.ResolvedSystemDestination.TrustedCredentials ->
                SettingsRoute.TrustedCredentials(
                    initialUserTab = intent.action == "com.android.settings.TRUSTED_CREDENTIALS_USER",
                )
            SystemSettingsLogic.ResolvedSystemDestination.ClearCredentials ->
                SettingsRoute.MoreSecurityPrivacy(openClearCredentialsSheet = true)
            SystemSettingsLogic.ResolvedSystemDestination.PrivacyDashboard ->
                SettingsRoute.PrivacyDashboard
            SystemSettingsLogic.ResolvedSystemDestination.Backup -> SettingsRoute.Backup
            SystemSettingsLogic.ResolvedSystemDestination.Location -> SettingsRoute.Location
            SystemSettingsLogic.ResolvedSystemDestination.LocationServices -> SettingsRoute.LocationServices
            SystemSettingsLogic.ResolvedSystemDestination.MultipleUsers -> SettingsRoute.MultipleUsers
            SystemSettingsLogic.ResolvedSystemDestination.PasswordsAccounts -> SettingsRoute.Passwords
            SystemSettingsLogic.ResolvedSystemDestination.AddAccount -> SettingsRoute.AddAccount
            SystemSettingsLogic.ResolvedSystemDestination.CredentialProviders -> SettingsRoute.CredentialProviders
            SystemSettingsLogic.ResolvedSystemDestination.SystemLanguages -> SettingsRoute.SystemLanguages
            SystemSettingsLogic.ResolvedSystemDestination.RegionalPreferences -> SettingsRoute.RegionalPreferences
            SystemSettingsLogic.ResolvedSystemDestination.TextToSpeech -> SettingsRoute.TextToSpeech
            SystemSettingsLogic.ResolvedSystemDestination.ManageKeyboards -> SettingsRoute.ManageKeyboards
            SystemSettingsLogic.ResolvedSystemDestination.DateTime -> SettingsRoute.DateTime
            null -> null
        }
    }

    private fun runDevAction(
        refresh: Boolean = true,
        block: () -> SettingsActionResult,
    ): SettingsActionResult {
        val result = block()
        reportResult(result)
        devRevision++
        val domain = SettingsLoadingPolicy.domainForRoute(currentRoute)
        if (refresh && domain != SettingsDomain.SAFETY_DETAIL && domain != SettingsDomain.DEVELOPER_DETAIL) {
            requestRouteRefresh()
        }
        return result
    }

    private fun handleBuildNumberTap() {
        val result = DeveloperSettingsLogic.onBuildNumberTap(
            alreadyEnabled = repo.developerBackend.isDeveloperOptionsEnabled(),
            isAdminOrDemoUser = repo.developerBackend.isAdminOrDemoUser(),
            debuggingDisallowed = repo.developerBackend.isDebuggingDisallowed(),
            currentRemainingTaps = buildNumberRemainingTaps,
        )
        buildNumberRemainingTaps = result.remainingTaps
        buildNumberHint = result.message
        if (result.shouldRequestUnlock) {
            if (repo.isDeviceSecure()) {
                val confirmIntent = repo.createConfirmDeveloperOptionsCredentialIntent()
                if (confirmIntent != null) {
                    try {
                        confirmDevOptionsLauncher.launch(confirmIntent)
                    } catch (e: Throwable) {
                        reportResult(SettingsActionResult.failed("Couldn’t confirm screen lock", e))
                    }
                    return
                }
            }
            val res = runDevAction { repo.developerBackend.setDeveloperOptionsEnabled(true) }
            if (res.isOk) {
                buildNumberRemainingTaps = 0
                buildNumberHint = "You are now a developer!"
            }
        }
    }

    private fun requestOemUnlock() {
        if (repo.isDeviceSecure()) {
            val confirmIntent = repo.createConfirmOemUnlockCredentialIntent()
            if (confirmIntent != null) {
                try {
                    confirmOemUnlockLauncher.launch(confirmIntent)
                } catch (e: Throwable) {
                    reportResult(SettingsActionResult.failed("Couldn’t confirm screen lock", e))
                }
                return
            }
        }
        runDevAction { repo.developerBackend.setOemUnlockAllowedByUser(true) }
    }

    /**
     * Port of AOSP `CredentialStorage.ResetDialog` (`CredentialStorage.java:187-194`):
     * confirms screen lock when secure before resetting KeyStore & KeyChain off the main thread.
     */
    private fun requestClearCredentials() {
        if (repo.isDeviceSecure()) {
            val confirmIntent = repo.createConfirmClearCredentialsIntent()
            if (confirmIntent != null) {
                try {
                    confirmClearCredentialsLauncher.launch(confirmIntent)
                } catch (e: Throwable) {
                    reportResult(SettingsActionResult.failed("Couldn’t confirm screen lock", e))
                }
                return
            }
        }
        executeClearCredentialsAsync()
    }

    private fun executeClearCredentialsAsync() {
        Thread({
            val res = repo.systemBackend.clearAllCredentials()
            mainHandler.post {
                reportResult(res)
                systemRevision++
                trustedCredentialsRevision++
                refreshState()
            }
        }, "ClearCredentials").start()
    }

    private fun loadTrustedCredentialsAsync() {
        trustedCredentialsLoading = true
        Thread({
            val loaded = runCatching { repo.systemBackend.loadTrustedCredentials() }
            mainHandler.post {
                trustedCredentialsLoading = false
                loaded.onSuccess { trustedCredentialsState = it }
                    .onFailure { err ->
                        reportResult(SettingsActionResult.failed("Couldn’t load trusted credentials", err))
                    }
            }
        }, "TrustedCredentialsLoader").start()
    }

    private fun runTrustedCredentialOpAsync(block: () -> SettingsActionResult) {
        Thread({
            val res = block()
            mainHandler.post {
                reportResult(res)
                systemRevision++
                trustedCredentialsRevision++
            }
        }, "TrustedCredentialOp").start()
    }

    private fun launchUserPhotoPicker(userId: Int) {
        pendingPhotoUserId = userId
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            pickUserPhotoLauncher.launch(intent)
        } catch (e: Throwable) {
            pendingPhotoUserId = null
            reportResult(SettingsActionResult.failed("Couldn’t open photo picker", e))
        }
    }

    private fun requestErasePhone() {
        if (!repo.canErasePhone()) {
            reportResult(SettingsActionResult.failed("Couldn’t erase phone", detail = "not allowed for this user"))
            navigateBack()
            refreshState()
            return
        }
        if (repo.isDeviceSecure()) {
            val confirmIntent = repo.createConfirmEraseCredentialIntent()
            if (confirmIntent != null) {
                try {
                    confirmEraseLauncher.launch(confirmIntent)
                } catch (e: Throwable) {
                    // Fail closed: never trigger factory reset without confirmed credential.
                    reportResult(SettingsActionResult.failed("Couldn’t confirm screen lock", e))
                }
            } else {
                reportResult(SettingsActionResult.failed("Couldn’t confirm screen lock", detail = "Keyguard unavailable"))
            }
            return
        }
        runAction { repo.erasePhone() }
    }

    /**
     * Triggers an async reload of only the currently visible route's domain on [ioDispatcher],
     * replacing the previous monolithic main-thread `SettingsRepository.readState()`.
     */
    private fun refreshState() {
        requestRouteRefresh()
    }

    private fun requestRouteRefresh() {
        routeRefreshTick++
    }

    /**
     * Loads ONLY the state needed by [route] off the main thread on [ioDispatcher],
     * modeled on AOSP SettingsLib Spa per-page coroutine loaders and AOSP Settings
     * `TopLevel*PreferenceController` async summary loaders.
     */
    private suspend fun loadActiveRoute(route: SettingsRoute, isRefresh: Boolean = false) {
        val domain = SettingsLoadingPolicy.domainForRoute(route) ?: return
        try {
            when (domain) {
                SettingsDomain.MAIN_SUMMARY -> loadMainSummaries()
                SettingsDomain.QUICK_SETTINGS -> {
                    val quick = withContext(ioDispatcher) { repo.readQuickSettingsState() }
                    uiState = uiState.copy(
                        silenceOn = quick.silenceOn,
                        flightModeOn = quick.flightModeOn,
                        display = uiState.display.copy(brightnessPercent = quick.display.brightnessPercent),
                        sound = uiState.sound.copy(mediaPercent = quick.sound.mediaPercent),
                        internet = uiState.internet.copy(
                            wifiEnabled = quick.internet.wifiEnabled,
                            connectedSsid = quick.internet.connectedSsid,
                            mobileDataEnabled = quick.internet.mobileDataEnabled,
                        ),
                        bluetooth = quick.bluetooth,
                        battery = uiState.battery.copy(percent = quick.battery.percent),
                        lock = uiState.lock.copy(pinSummary = quick.lock.pinSummary),
                        storage = uiState.storage.copy(
                            usedGb = quick.storage.usedGb,
                            totalGb = quick.storage.totalGb,
                            freeGb = quick.storage.freeGb,
                            usedPercent = quick.storage.usedPercent,
                        ),
                    )
                }
                SettingsDomain.NETWORK -> {
                    val (internet, flightMode) = withContext(ioDispatcher) {
                        repo.readInternetState(wifiScanning = wifiScanning, wifiError = wifiError)
                    }
                    uiState = uiState.copy(internet = internet, flightModeOn = flightMode)
                }
                SettingsDomain.NETWORK_DETAIL,
                SettingsDomain.CONNECTED_DETAIL,
                -> {
                    if (isRefresh) networkRevision++
                }
                SettingsDomain.BLUETOOTH -> {
                    val bt = withContext(ioDispatcher) { repo.readBluetoothState() }
                    uiState = uiState.copy(bluetooth = bt)
                }
                SettingsDomain.APPS -> {
                    val apps = withContext(ioDispatcher) { repo.readAppsState() }
                    uiState = uiState.copy(apps = apps)
                }
                SettingsDomain.APPS_DETAIL -> {
                    if (isRefresh) appsRevision++
                }
                SettingsDomain.NOTIFICATIONS -> {
                    val (notifications, silenceOn) = withContext(ioDispatcher) {
                        repo.readNotificationsState()
                    }
                    uiState = uiState.copy(notifications = notifications, silenceOn = silenceOn)
                }
                SettingsDomain.NOTIFICATIONS_DETAIL -> {
                    if (isRefresh) notifRevision++
                }
                SettingsDomain.DND -> {
                    val (dndNotif, silenceOn) = withContext(ioDispatcher) {
                        repo.readDndOverviewState()
                    }
                    uiState = uiState.copy(
                        silenceOn = silenceOn,
                        notifications = uiState.notifications.copy(
                            dndPeopleSummary = dndNotif.dndPeopleSummary,
                            dndAppsSummary = dndNotif.dndAppsSummary,
                            dndAlarmsSummary = dndNotif.dndAlarmsSummary,
                            dndSchedulesSummary = dndNotif.dndSchedulesSummary,
                            dndDurationSummary = dndNotif.dndDurationSummary,
                            dndDisplayOptionsSummary = dndNotif.dndDisplayOptionsSummary,
                            appList = dndNotif.appList,
                        ),
                    )
                }
                SettingsDomain.DND_DETAIL -> {
                    if (isRefresh) dndRevision++
                }
                SettingsDomain.BATTERY -> {
                    val battery = withContext(ioDispatcher) { repo.readBatteryState() }
                    uiState = uiState.copy(battery = battery)
                }
                SettingsDomain.BATTERY_DETAIL,
                SettingsDomain.STORAGE_DETAIL,
                SettingsDomain.DISPLAY_DETAIL,
                SettingsDomain.ACCESSIBILITY_DETAIL,
                SettingsDomain.SECURITY_DETAIL,
                SettingsDomain.LOCATION_DETAIL,
                SettingsDomain.PASSWORDS_DETAIL,
                SettingsDomain.SYSTEM_DETAIL,
                SettingsDomain.LANGUAGES_DETAIL,
                SettingsDomain.KEYBOARD_DETAIL,
                SettingsDomain.GESTURES_DETAIL,
                SettingsDomain.DATE_TIME_DETAIL,
                -> {
                    if (isRefresh) systemRevision++
                }
                SettingsDomain.STORAGE -> {
                    val storage = withContext(ioDispatcher) { repo.readStorageState() }
                    uiState = uiState.copy(storage = storage)
                }
                SettingsDomain.SOUND -> {
                    val (sound, silenceOn) = withContext(ioDispatcher) { repo.readSoundState() }
                    uiState = uiState.copy(sound = sound, silenceOn = silenceOn)
                }
                SettingsDomain.DISPLAY -> {
                    val display = withContext(ioDispatcher) { repo.readDisplayState() }
                    uiState = uiState.copy(display = display)
                }
                SettingsDomain.WALLPAPER -> {
                    val wallpaper = withContext(ioDispatcher) { repo.readWallpaperState() }
                    uiState = uiState.copy(wallpaper = wallpaper)
                }
                SettingsDomain.ACCESSIBILITY -> {
                    val accessibility = withContext(ioDispatcher) { repo.readAccessibilityState() }
                    uiState = uiState.copy(accessibility = accessibility)
                }
                SettingsDomain.SECURITY -> {
                    val security = withContext(ioDispatcher) { repo.readSecurityState() }
                    uiState = uiState.copy(security = security)
                }
                SettingsDomain.LOCK -> {
                    val lock = withContext(ioDispatcher) { repo.readLockState() }
                    uiState = uiState.copy(lock = lock)
                }
                SettingsDomain.CREDENTIAL_DETAIL -> {
                    if (isRefresh) securityRevision++
                }
                SettingsDomain.LOCATION -> {
                    val location = withContext(ioDispatcher) { repo.readLocationState() }
                    uiState = uiState.copy(location = location)
                }
                SettingsDomain.SAFETY -> {
                    val safety = withContext(ioDispatcher) { repo.readSafetyState() }
                    uiState = uiState.copy(safety = safety)
                }
                SettingsDomain.SAFETY_DETAIL,
                SettingsDomain.DEVELOPER_DETAIL,
                -> {
                    if (isRefresh) devRevision++
                }
                SettingsDomain.PASSWORDS -> {
                    val passwords = withContext(ioDispatcher) { repo.readPasswordsState() }
                    uiState = uiState.copy(passwords = passwords)
                }
                SettingsDomain.WELLBEING -> {
                    val (wellbeing, silenceOn) = withContext(ioDispatcher) {
                        repo.readWellbeingState()
                    }
                    uiState = uiState.copy(wellbeing = wellbeing, silenceOn = silenceOn)
                }
                SettingsDomain.SYSTEM -> {
                    val slice = withContext(ioDispatcher) { repo.readSystemOverviewSlice() }
                    uiState = uiState.copy(
                        system = slice.system,
                        languages = uiState.languages.copy(systemLanguages = slice.systemLanguages),
                        keyboard = slice.keyboard,
                        dateTime = uiState.dateTime.copy(timeZoneSubtitle = slice.timeZoneSubtitle),
                        about = uiState.about.copy(canErasePhone = slice.canErasePhone),
                    )
                }
                SettingsDomain.LANGUAGES -> {
                    val languages = withContext(ioDispatcher) { repo.readLanguagesState() }
                    uiState = uiState.copy(languages = languages)
                }
                SettingsDomain.KEYBOARD -> {
                    val keyboard = withContext(ioDispatcher) { repo.readKeyboardState() }
                    uiState = uiState.copy(keyboard = keyboard)
                }
                SettingsDomain.GESTURES -> {
                    val gestures = withContext(ioDispatcher) { repo.readGesturesState() }
                    uiState = uiState.copy(gestures = gestures)
                }
                SettingsDomain.DATE_TIME -> {
                    val dateTime = withContext(ioDispatcher) { repo.readDateTimeState() }
                    uiState = uiState.copy(dateTime = dateTime)
                }
                SettingsDomain.ABOUT -> {
                    val about = withContext(ioDispatcher) { repo.readAboutState() }
                    uiState = uiState.copy(about = about)
                }
                SettingsDomain.HARDWARE -> {
                    val entries = withContext(ioDispatcher) { repo.readMainHardwareEntries() }
                    uiState = uiState.copy(
                        deviceHardwareEntries = entries,
                        showHardwareRow = entries.isNotEmpty(),
                    )
                }
                SettingsDomain.SEARCH -> {
                    val vis = withContext(ioDispatcher) { repo.readSearchVisibility() }
                    uiState = uiState.copy(
                        showHardwareRow = vis.showHardware,
                        system = uiState.system.copy(developerOptionsEnabled = vis.developerOptionsEnabled),
                        apps = uiState.apps.copy(sandboxedGooglePlaySummary = vis.sandboxedGooglePlaySummary),
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to load route state for $domain", e)
        }
    }

    /**
     * Loads only the lightweight row summaries displayed on `SetMainScreen` concurrently on
     * [ioDispatcher], updating `uiState` as each arrives so the first frame draws immediately
     * without waiting on binder/disk I/O or any sub-screen loader.
     */
    private suspend fun loadMainSummaries() = coroutineScope {
        launch { loadMainSummarySlice(MainSummarySlice.NETWORK) }
        launch { loadMainSummarySlice(MainSummarySlice.STORAGE) }
        launch { loadMainSummarySlice(MainSummarySlice.BATTERY) }
        launch { loadMainSummarySlice(MainSummarySlice.ABOUT) }
        launch { loadMainSummarySlice(MainSummarySlice.DISPLAY) }
        launch { loadMainSummarySlice(MainSummarySlice.SOUND) }
        launch { loadMainSummarySlice(MainSummarySlice.PASSWORDS_ACCOUNT) }
        launch { loadMainSummarySlice(MainSummarySlice.BLUETOOTH) }
        launch { loadMainSummarySlice(MainSummarySlice.SECURITY) }
        launch { loadMainSummarySlice(MainSummarySlice.APPS) }
        launch { loadMainSummarySlice(MainSummarySlice.LOCATION) }
        launch { loadMainSummarySlice(MainSummarySlice.HARDWARE) }
    }

    private suspend fun loadMainSummarySlice(slice: MainSummarySlice) {
        try {
            when (slice) {
                MainSummarySlice.NETWORK -> {
                    val net = withContext(ioDispatcher) { repo.readMainNetworkSummary() }
                    uiState = uiState.copy(
                        flightModeOn = net.flightModeOn,
                        internet = uiState.internet.copy(
                            wifiEnabled = net.wifiEnabled,
                            connectedSsid = net.connectedSsid,
                            mobileDataEnabled = net.mobileDataEnabled,
                        ),
                    )
                }
                MainSummarySlice.STORAGE -> {
                    val storage = withContext(ioDispatcher) { repo.readMainStorageSummary() }
                    uiState = uiState.copy(
                        storage = uiState.storage.copy(
                            usedGb = storage.usedGb,
                            totalGb = storage.totalGb,
                            freeGb = storage.freeGb,
                            usedPercent = storage.usedPercent,
                        ),
                    )
                }
                MainSummarySlice.BATTERY -> {
                    val (summary, snap) = withContext(ioDispatcher) {
                        Pair(repo.readMainBatterySummary(), repo.readBatteryStickySnapshot())
                    }
                    if (snap != null) lastBatterySnapshot = snap
                    uiState = uiState.copy(about = uiState.about.copy(batterySummary = summary))
                }
                MainSummarySlice.ABOUT -> {
                    val name = withContext(ioDispatcher) { repo.readMainAboutDeviceName() }
                    uiState = uiState.copy(
                        about = uiState.about.copy(deviceName = name, aboutRowSummary = name),
                    )
                }
                MainSummarySlice.DISPLAY -> {
                    val choice = withContext(ioDispatcher) { repo.readMainDisplayScreenOffChoice() }
                    uiState = uiState.copy(display = uiState.display.copy(screenOffChoice = choice))
                }
                MainSummarySlice.SOUND -> {
                    val sound = withContext(ioDispatcher) { repo.readMainSoundSummary() }
                    uiState = uiState.copy(
                        sound = uiState.sound.copy(
                            ringingPercent = sound.ringingPercent,
                            vibrateOn = sound.vibrateOn,
                        ),
                    )
                }
                MainSummarySlice.PASSWORDS_ACCOUNT -> {
                    val pwAcct = withContext(ioDispatcher) { repo.readMainPasswordsAndAccountSummary() }
                    uiState = uiState.copy(
                        account = pwAcct.account,
                        passwords = uiState.passwords.copy(
                            passwordManagerSummary = pwAcct.passwordManagerSummary,
                        ),
                    )
                }
                MainSummarySlice.BLUETOOTH -> {
                    val bt = withContext(ioDispatcher) { repo.readMainBluetoothSummary() }
                    uiState = uiState.copy(bluetooth = bt)
                }
                MainSummarySlice.SECURITY -> {
                    val unlock = withContext(ioDispatcher) { repo.readMainSecurityUnlockSummary() }
                    uiState = uiState.copy(
                        security = uiState.security.copy(deviceUnlockSummary = unlock),
                    )
                }
                MainSummarySlice.APPS -> {
                    val count = withContext(ioDispatcher) { repo.readMainAppsCount() }
                    uiState = uiState.copy(apps = uiState.apps.copy(totalInstalledCount = count))
                }
                MainSummarySlice.LOCATION -> {
                    val loc = withContext(ioDispatcher) { repo.readMainLocationSummary() }
                    uiState = uiState.copy(location = uiState.location.copy(recentSummary = loc))
                }
                MainSummarySlice.HARDWARE -> {
                    val entries = withContext(ioDispatcher) { repo.readMainHardwareEntries() }
                    uiState = uiState.copy(
                        deviceHardwareEntries = entries,
                        showHardwareRow = entries.isNotEmpty(),
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to load main summary slice $slice", e)
        }
    }

    /**
     * Collects only the Settings URIs and system broadcasts relevant to [route], using AOSP
     * SettingsLib Spa-style Flows (`settingsUrisChangeFlow` with `notifyForDescendants = false`
     * and `broadcastReceiverFlow` with `ignoreInitialSticky = true`).
     *
     * Automatically unregisters every observer when navigating away or on `onStop()`.
     */
    @Suppress("DEPRECATION")
    private suspend fun observeActiveRoute(route: SettingsRoute) = coroutineScope {
        val domain = SettingsLoadingPolicy.domainForRoute(route) ?: return@coroutineScope
        val observerDispatcher = testObserverDispatcher ?: Dispatchers.Default

        val uris = SettingsLoadingPolicy.settingKeysForDomain(domain).toUris()
        if (uris.isNotEmpty()) {
            launch {
                settingsUrisChangeFlow(
                    uris = uris,
                    sendInitial = false,
                    dispatcher = observerDispatcher,
                ).collect { changedUri ->
                    if (domain == SettingsDomain.MAIN_SUMMARY) {
                        val slice = SettingsLoadingPolicy.mainSliceForSettingUri(changedUri)
                        if (slice != null) {
                            loadMainSummarySlice(slice)
                        }
                    } else {
                        loadActiveRoute(route, isRefresh = true)
                    }
                }
            }
        }

        val actions = SettingsLoadingPolicy.broadcastActionsForDomain(domain)
        if (actions.isNotEmpty()) {
            val filter = IntentFilter().apply {
                for (a in actions) addAction(a)
            }
            launch {
                broadcastReceiverFlow(
                    intentFilter = filter,
                    flags = RECEIVER_NOT_EXPORTED,
                    ignoreInitialSticky = true,
                    dispatcher = observerDispatcher,
                ).collect { intent ->
                    handleDomainBroadcast(route, domain, intent)
                }
            }
        }

        if (SettingsLoadingPolicy.needsPackageReceiver(domain)) {
            val pkgFilter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_RESTARTED)
                addDataScheme("package")
            }
            launch {
                broadcastReceiverFlow(
                    intentFilter = pkgFilter,
                    flags = RECEIVER_NOT_EXPORTED,
                    ignoreInitialSticky = true,
                    dispatcher = observerDispatcher,
                ).collect { intent ->
                    val pkg = intent.data?.schemeSpecificPart
                    if (intent.action == Intent.ACTION_PACKAGE_FULLY_REMOVED &&
                        route is SettingsRoute.AppInfo &&
                        route.packageName == pkg
                    ) {
                        navigateBack()
                    } else if (domain == SettingsDomain.MAIN_SUMMARY) {
                        launch { loadMainSummarySlice(MainSummarySlice.APPS) }
                        launch { loadMainSummarySlice(MainSummarySlice.HARDWARE) }
                    } else if (domain == SettingsDomain.APPS_DETAIL) {
                        appsRevision++
                    } else {
                        loadActiveRoute(route, isRefresh = true)
                    }
                }
            }
        }

        if (SettingsLoadingPolicy.needsAdbWirelessReceiver(route)) {
            val adbFilter = IntentFilter().apply {
                addAction(AdbManager.WIRELESS_DEBUG_PAIRING_RESULT_ACTION)
                addAction(AdbManager.WIRELESS_DEBUG_PAIRED_DEVICES_ACTION)
                addAction(AdbManager.WIRELESS_DEBUG_STATE_CHANGED_ACTION)
            }
            launch {
                broadcastReceiverFlow(
                    intentFilter = adbFilter,
                    flags = RECEIVER_EXPORTED,
                    ignoreInitialSticky = true,
                    dispatcher = observerDispatcher,
                ).collect { intent ->
                    handleAdbWirelessBroadcast(intent)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun handleDomainBroadcast(
        route: SettingsRoute,
        domain: SettingsDomain,
        intent: Intent,
    ) {
        when (intent.action) {
            Intent.ACTION_BATTERY_CHANGED -> {
                val snap = BatteryBroadcastSnapshot.fromIntent(intent)
                if (snap == lastBatterySnapshot) return
                lastBatterySnapshot = snap
                when (domain) {
                    SettingsDomain.MAIN_SUMMARY,
                    SettingsDomain.ABOUT,
                    -> {
                        val summary = repo.readBatterySummaryFromIntent(intent)
                        uiState = uiState.copy(about = uiState.about.copy(batterySummary = summary))
                    }
                    SettingsDomain.QUICK_SETTINGS -> {
                        val pct = snap.percent ?: return
                        uiState = uiState.copy(battery = uiState.battery.copy(percent = pct))
                    }
                    else -> loadActiveRoute(route, isRefresh = true)
                }
            }
            WifiManager.SCAN_RESULTS_AVAILABLE_ACTION -> {
                wifiScanning = false
                loadActiveRoute(route, isRefresh = true)
            }
            BluetoothDevice.ACTION_FOUND -> {
                val dev = intent.getParcelableExtra(
                    BluetoothDevice.EXTRA_DEVICE,
                    BluetoothDevice::class.java,
                )
                if (dev != null) {
                    repo.recordDiscoveredBluetoothDevice(dev)
                    loadActiveRoute(route, isRefresh = true)
                }
            }
            AudioManager.VOLUME_CHANGED_ACTION -> {
                if (domain == SettingsDomain.MAIN_SUMMARY) {
                    val stream = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", AudioManager.STREAM_RING)
                    if (stream == AudioManager.STREAM_RING) {
                        loadMainSummarySlice(MainSummarySlice.SOUND)
                    }
                } else {
                    loadActiveRoute(route, isRefresh = true)
                }
            }
            Intent.ACTION_AIRPLANE_MODE_CHANGED,
            WifiManager.WIFI_STATE_CHANGED_ACTION,
            WifiManager.NETWORK_STATE_CHANGED_ACTION,
            -> {
                if (domain == SettingsDomain.MAIN_SUMMARY) {
                    loadMainSummarySlice(MainSummarySlice.NETWORK)
                } else {
                    loadActiveRoute(route, isRefresh = true)
                }
            }
            BluetoothAdapter.ACTION_STATE_CHANGED,
            BluetoothDevice.ACTION_BOND_STATE_CHANGED,
            -> {
                if (domain == SettingsDomain.MAIN_SUMMARY) {
                    loadMainSummarySlice(MainSummarySlice.BLUETOOTH)
                } else {
                    loadActiveRoute(route, isRefresh = true)
                }
            }
            LocationManager.MODE_CHANGED_ACTION -> {
                if (domain == SettingsDomain.MAIN_SUMMARY) {
                    loadMainSummarySlice(MainSummarySlice.LOCATION)
                } else {
                    loadActiveRoute(route, isRefresh = true)
                }
            }
            PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                if (domain == SettingsDomain.MAIN_SUMMARY) {
                    loadMainSummarySlice(MainSummarySlice.BATTERY)
                } else {
                    loadActiveRoute(route, isRefresh = true)
                }
            }
            else -> loadActiveRoute(route, isRefresh = true)
        }
    }

    private suspend fun handleAdbWirelessBroadcast(intent: Intent) {
        when (intent.action) {
            AdbManager.WIRELESS_DEBUG_PAIRING_RESULT_ACTION -> {
                when (intent.getIntExtra(AdbManager.WIRELESS_STATUS_EXTRA, AdbManager.WIRELESS_STATUS_FAIL)) {
                    AdbManager.WIRELESS_STATUS_PAIRING_CODE -> {
                        wirelessPairingCode = intent.getStringExtra(AdbManager.WIRELESS_PAIRING_CODE_EXTRA)
                    }
                    AdbManager.WIRELESS_STATUS_CONNECTED -> {
                        val port = intent.getIntExtra(AdbManager.WIRELESS_DEBUG_PORT_EXTRA, 0)
                        if (port > 0) {
                            val base = withContext(ioDispatcher) {
                                repo.developerBackend.readWirelessDebuggingState().ipAndPort
                                    .substringBefore(":")
                            }
                            wirelessPairingAddr = if (base.isNotBlank()) "$base:$port" else ":$port"
                        }
                    }
                    AdbManager.WIRELESS_STATUS_SUCCESS,
                    AdbManager.WIRELESS_STATUS_FAIL,
                    -> {
                        wirelessPairingCode = null
                        wirelessPairingAddr = null
                        devRevision++
                    }
                }
            }
            AdbManager.WIRELESS_DEBUG_PAIRED_DEVICES_ACTION,
            AdbManager.WIRELESS_DEBUG_STATE_CHANGED_ACTION,
            -> {
                devRevision++
            }
        }
    }

    companion object {
        private const val TAG = "SettingsActivity"

        @androidx.annotation.VisibleForTesting
        var testRepositoryFactory: ((Context) -> SettingsRepository)? = null

        @androidx.annotation.VisibleForTesting
        var testIoDispatcher: CoroutineDispatcher? = null

        @androidx.annotation.VisibleForTesting
        var testObserverDispatcher: CoroutineDispatcher? = null
    }
}
