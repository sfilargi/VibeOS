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
import android.media.RingtoneManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.StatusBarNotification
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme

/**
 * Primary Settings activity for VibeOS v5 (`org.vibeos.settings`).
 *
 * Handles launcher entry (`ACTION_MAIN`) plus direct sub-page jumps from Quick Settings /
 * controls (`org.vibeos.settings.ACTION_INTERNET`, `ACTION_BLUETOOTH`, `ACTION_HARDWARE`, `ACTION_BATTERY`,
 * `ACTION_NOTIFICATIONS`).
 * External `android.settings.*` intents and `.FallbackHome` remain handled by AOSP
 * `com.android.settings` (styled in VibeOS v5 dark by `VibeOSRamsSettingsRes`).
 */
class SettingsActivity : ComponentActivity() {

    private lateinit var repo: SettingsRepository
    private val mainHandler = Handler(Looper.getMainLooper())

    private val backStack = mutableStateListOf<SettingsRoute>(SettingsRoute.Main)
    private var launchedDirectly: Boolean = false
    private var wifiScanning: Boolean = false
    private var wifiError: String? = null
    private var uiState: SettingsUiState by mutableStateOf(SettingsUiState())
    private var notifRevision: Int by mutableIntStateOf(0)
    private var showAllChannelsForPkg: String? by mutableStateOf(null)
    private var pendingSoundChannel: SettingsRoute.ChannelNotificationDetail? = null
    private var historySnoozed: List<StatusBarNotification> by mutableStateOf(emptyList())
    private var historyLiveDismissed: List<StatusBarNotification> by mutableStateOf(emptyList())

    private val currentRoute: SettingsRoute
        get() = backStack.lastOrNull() ?: SettingsRoute.Main

    private val confirmEraseLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && repo.canErasePhone()) {
                repo.erasePhone()
            }
        }

    private val ringtonePickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val target = pendingSoundChannel
            pendingSoundChannel = null
            if (result.resultCode == RESULT_OK && target != null) {
                val pickedUri = result.data?.getParcelableExtra(
                    RingtoneManager.EXTRA_RINGTONE_PICKED_URI,
                    Uri::class.java,
                )
                repo.notificationsBackend.setChannelSound(
                    packageName = target.packageName,
                    uid = target.uid,
                    channelId = target.channelId,
                    conversationId = target.conversationId,
                    uri = pickedUri,
                )
                notifRevision++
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
            BackHandler(enabled = backStack.size > 1 || launchedDirectly) {
                navigateBack()
            }
            VibeTheme {
                when (val current = currentRoute) {
                    SettingsRoute.Main -> SetMainScreen(
                        state = uiState,
                        onClose = { finish() },
                        onOpenSearch = { navigateTo(SettingsRoute.Search) },
                        onOpenAccount = { navigateTo(SettingsRoute.Passwords) },
                        onOpenRoute = { target ->
                            if (target == SettingsRoute.Internet) openInternet() else navigateTo(target)
                        },
                        onOpenMoreSettings = { repo.launchMoreSettings() },
                    )
                    SettingsRoute.QuickSettings -> SettingsQuickScreen(
                        state = uiState,
                        onBack = { navigateBack() },
                        onBrightnessChange = { pct ->
                            repo.setBrightnessPercent(pct)
                            uiState = uiState.copy(display = uiState.display.copy(brightnessPercent = pct))
                        },
                        onVolumeChange = { pct ->
                            repo.setStreamPercent(AudioManager.STREAM_MUSIC, pct)
                            uiState = uiState.copy(sound = uiState.sound.copy(mediaPercent = pct))
                        },
                        onToggleWifi = { on ->
                            repo.setWifiEnabled(on)
                            refreshState()
                        },
                        onToggleBluetooth = { on ->
                            repo.setBluetoothEnabled(on)
                            refreshState()
                        },
                        onToggleFlightMode = { on ->
                            repo.setFlightModeOn(on)
                            refreshState()
                        },
                        onToggleDnd = { on ->
                            repo.setSilenceOn(on)
                            refreshState()
                        },
                        onOpenRoute = { target -> navigateTo(target) },
                    )
                    SettingsRoute.Network -> SetNetworkScreen(
                        state = uiState.internet,
                        flightModeOn = uiState.flightModeOn,
                        onBack = { navigateBack() },
                        onOpenInternet = { openInternet() },
                        onOpenSims = {
                            if (uiState.internet.hasEsimManager) {
                                repo.launchEsimManager()
                            } else if (uiState.internet.hasEsimSwitch) {
                                repo.launchComponent(
                                    MacanHardwareKeys.PKG_ESIM_SWITCH,
                                    MacanHardwareKeys.ACT_ESIM_SWITCH,
                                )
                            } else {
                                repo.launchMoreNetworkSettings()
                            }
                        },
                        onToggleFlightMode = { on ->
                            repo.setFlightModeOn(on)
                            refreshState()
                        },
                        onOpenHotspot = { repo.launchMoreNetworkSettings() },
                        onOpenDataSaver = { repo.launchAospAction(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS) },
                        onOpenVpn = { repo.launchAospAction(Settings.ACTION_VPN_SETTINGS) },
                        onOpenPrivateDns = { repo.launchMoreNetworkSettings() },
                        onOpenAdaptiveConnectivity = { repo.launchMoreNetworkSettings() },
                    )
                    SettingsRoute.Internet -> SetWifiScreen(
                        state = uiState.internet,
                        onBack = { navigateBack() },
                        onToggleWifi = { on ->
                            wifiError = null
                            repo.setWifiEnabled(on)
                            if (on) wifiScanning = repo.startWifiScan()
                            refreshState()
                        },
                        onSelectWifiNetwork = { net -> handleSelectWifiNetwork(net) },
                        onForgetWifi = { ssid ->
                            repo.forgetWifi(ssid)
                            refreshState()
                        },
                        onScanWifi = {
                            wifiError = null
                            wifiScanning = repo.startWifiScan()
                            refreshState()
                        },
                        onOpenSavedNetworks = { repo.launchWifiSettings() },
                        onOpenNetworkPreferences = { repo.launchWifiSettings() },
                        onOpenCarrier = { repo.launchMoreNetworkSettings() },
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
                    )
                    is SettingsRoute.WifiConnect -> SettingsWifiConnectScreen(
                        ssid = current.ssid,
                        secured = current.secured,
                        securityTypes = current.securityTypes,
                        onBack = { navigateBack() },
                        onConnect = { password ->
                            repo.connectWifi(current.ssid, password, current.securityTypes) { ok ->
                                mainHandler.post {
                                    wifiError = if (ok) null else "Could not connect to ${current.ssid}."
                                    navigateBack()
                                    refreshState()
                                }
                            }
                        },
                    )
                    SettingsRoute.Bluetooth -> SetConnectedScreen(
                        state = uiState.bluetooth,
                        onBack = { navigateBack() },
                        onForgetDevice = { dev ->
                            repo.forgetBluetoothDevice(dev.address)
                            refreshState()
                        },
                        onScanDevices = {
                            repo.startBluetoothDiscovery()
                            refreshState()
                        },
                        onPairDevice = { dev ->
                            repo.pairBluetoothDevice(dev.address)
                            refreshState()
                        },
                        onToggleBluetooth = { on ->
                            repo.setBluetoothEnabled(on)
                            refreshState()
                        },
                        onToggleNfc = { on ->
                            repo.setNfcEnabled(on)
                            refreshState()
                        },
                        onOpenCast = { repo.launchAospAction(Settings.ACTION_CAST_SETTINGS) },
                        onOpenPrinting = { repo.launchAospAction(Settings.ACTION_PRINT_SETTINGS) },
                        onOpenQuickShare = {},
                    )
                    SettingsRoute.Apps -> SetAppsScreen(
                        state = uiState.apps,
                        onBack = { navigateBack() },
                        onOpenApp = { pkg -> repo.launchAppDetails(pkg) },
                        onSeeAllApps = { repo.launchAospAction(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS) },
                        onOpenDefaultApps = { repo.launchAospAction(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS) },
                        onOpenScreenTime = { navigateTo(SettingsRoute.Wellbeing) },
                        onOpenUnusedApps = { repo.launchAospAction(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS) },
                        onOpenBatteryUsage = { navigateTo(SettingsRoute.BatteryUsage) },
                        onOpenSpecialAccess = { repo.launchAospAction(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS) },
                    )
                    SettingsRoute.Notifications -> SetNotificationsScreen(
                        state = uiState.notifications,
                        dndOn = uiState.silenceOn,
                        onBack = { navigateBack() },
                        onOpenAppNotifications = { navigateTo(SettingsRoute.AppNotifications) },
                        onOpenNotificationHistory = { navigateTo(SettingsRoute.NotificationHistory) },
                        onOpenConversations = { navigateTo(SettingsRoute.Conversations) },
                        onOpenBubbles = { navigateTo(SettingsRoute.Bubbles) },
                        onOpenLockScreenNotifications = { navigateTo(SettingsRoute.LockScreenNotifications) },
                        onToggleSensitive = { on -> repo.setSensitiveNotifications(on); refreshState() },
                        onOpenDnd = { navigateTo(SettingsRoute.DND) },
                        onToggleSnooze = { on -> repo.setAllowNotificationSnoozing(on); refreshState() },
                        onToggleDot = { on -> repo.setNotificationDot(on); refreshState() },
                        onToggleHideSilent = { on -> repo.setHideSilentNotifications(on); refreshState() },
                        onToggleFlash = { on -> repo.setFlashNotifications(on); refreshState() },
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
                            repo.notificationsBackend.setAppNotificationsEnabled(app.packageName, app.uid, on)
                            refreshState()
                        },
                    )
                    is SettingsRoute.AppNotificationDetail -> {
                        val showAll = showAllChannelsForPkg == current.packageName
                        val appDetail = remember(current, notifRevision, showAll, uiState.notifications) {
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
                                repo.notificationsBackend.setAppNotificationsEnabled(
                                    appDetail.packageName,
                                    appDetail.uid,
                                    on,
                                )
                                notifRevision++
                                refreshState()
                            },
                            onToggleGroupBlocked = { groupId, blocked ->
                                repo.notificationsBackend.setChannelGroupBlocked(
                                    appDetail.packageName,
                                    appDetail.uid,
                                    groupId,
                                    blocked,
                                )
                                notifRevision++
                            },
                            onToggleChannel = { channelId, on ->
                                repo.notificationsBackend.setChannelEnabled(
                                    appDetail.packageName,
                                    appDetail.uid,
                                    channelId,
                                    conversationId = null,
                                    enabled = on,
                                )
                                notifRevision++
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
                                repo.notificationsBackend.setDefaultChannelAllowSound(
                                    appDetail.packageName,
                                    appDetail.uid,
                                    allow,
                                )
                                notifRevision++
                            },
                            onSelectDefaultVisibility = { vis ->
                                val def = appDetail.defaultChannel
                                if (def != null) {
                                    repo.notificationsBackend.setChannelLockScreenVisibility(
                                        appDetail.packageName,
                                        appDetail.uid,
                                        NotificationSettingsLogic.DEFAULT_CHANNEL_ID,
                                        null,
                                        vis,
                                        def.globalVisibility,
                                    )
                                    notifRevision++
                                }
                            },
                            onToggleDefaultOverrideDnd = { bypass ->
                                repo.notificationsBackend.setChannelBypassDnd(
                                    appDetail.packageName,
                                    appDetail.uid,
                                    NotificationSettingsLogic.DEFAULT_CHANNEL_ID,
                                    null,
                                    bypass,
                                )
                                notifRevision++
                            },
                            onToggleAppBadge = { show ->
                                repo.notificationsBackend.setAppShowBadge(
                                    appDetail.packageName,
                                    appDetail.uid,
                                    show,
                                )
                                notifRevision++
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
                                repo.notificationsBackend.launchAdditionalAppSettings(appDetail.packageName)
                            },
                        )
                    }
                    is SettingsRoute.ChannelNotificationDetail -> {
                        val channelState = remember(current, notifRevision, uiState.notifications) {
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
                                repo.notificationsBackend.setChannelEnabled(
                                    channelState.packageName,
                                    channelState.uid,
                                    channelState.channelId,
                                    channelState.conversationId,
                                    on,
                                )
                                notifRevision++
                                refreshState()
                            },
                            onSelectAlertMode = { mode ->
                                repo.notificationsBackend.setChannelAlertMode(
                                    channelState.packageName,
                                    channelState.uid,
                                    channelState.channelId,
                                    channelState.conversationId,
                                    mode,
                                )
                                notifRevision++
                            },
                            onSelectConversationPriority = { mode ->
                                val cid = channelState.conversationId
                                if (!cid.isNullOrEmpty()) {
                                    repo.notificationsBackend.setConversationPriority(
                                        channelState.packageName,
                                        channelState.uid,
                                        channelState.channelId,
                                        cid,
                                        mode,
                                    )
                                    notifRevision++
                                    refreshState()
                                }
                            },
                            onTogglePopOnScreen = { pop ->
                                repo.notificationsBackend.setChannelPopOnScreen(
                                    channelState.packageName,
                                    channelState.uid,
                                    channelState.channelId,
                                    channelState.conversationId,
                                    pop,
                                )
                                notifRevision++
                            },
                            onToggleMinimized = { min ->
                                repo.notificationsBackend.setChannelMinimized(
                                    channelState.packageName,
                                    channelState.uid,
                                    channelState.channelId,
                                    channelState.conversationId,
                                    min,
                                )
                                notifRevision++
                            },
                            onPickSound = {
                                pendingSoundChannel = current
                                try {
                                    ringtonePickerLauncher.launch(
                                        repo.notificationsBackend.createSoundPickerIntent(channelState),
                                    )
                                } catch (_: Throwable) {
                                    pendingSoundChannel = null
                                }
                            },
                            onToggleVibration = { vib ->
                                repo.notificationsBackend.setChannelVibration(
                                    channelState.packageName,
                                    channelState.uid,
                                    channelState.channelId,
                                    channelState.conversationId,
                                    vib,
                                )
                                notifRevision++
                            },
                            onToggleLights = { lights ->
                                repo.notificationsBackend.setChannelLights(
                                    channelState.packageName,
                                    channelState.uid,
                                    channelState.channelId,
                                    channelState.conversationId,
                                    lights,
                                )
                                notifRevision++
                            },
                            onSelectLockScreenVisibility = { vis ->
                                repo.notificationsBackend.setChannelLockScreenVisibility(
                                    channelState.packageName,
                                    channelState.uid,
                                    channelState.channelId,
                                    channelState.conversationId,
                                    vis,
                                    channelState.globalVisibility,
                                )
                                notifRevision++
                            },
                            onToggleBadge = { show ->
                                repo.notificationsBackend.setChannelShowBadge(
                                    channelState.packageName,
                                    channelState.uid,
                                    channelState.channelId,
                                    channelState.conversationId,
                                    show,
                                )
                                notifRevision++
                            },
                            onToggleOverrideDnd = { bypass ->
                                repo.notificationsBackend.setChannelBypassDnd(
                                    channelState.packageName,
                                    channelState.uid,
                                    channelState.channelId,
                                    channelState.conversationId,
                                    bypass,
                                )
                                notifRevision++
                            },
                            onToggleBubbleConversation = { allow ->
                                val cid = channelState.conversationId
                                if (!cid.isNullOrEmpty()) {
                                    repo.notificationsBackend.setConversationAllowBubbles(
                                        channelState.packageName,
                                        channelState.uid,
                                        channelState.channelId,
                                        cid,
                                        allow,
                                    )
                                    notifRevision++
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
                                    repo.notificationsBackend.setConversationDemoted(
                                        channelState.packageName,
                                        channelState.uid,
                                        channelState.channelId,
                                        cid,
                                        demoted = true,
                                    )
                                    notifRevision++
                                    refreshState()
                                    navigateBack()
                                }
                            },
                            onPromoteConversation = {
                                val cid = channelState.conversationId
                                if (!cid.isNullOrEmpty()) {
                                    repo.notificationsBackend.setConversationDemoted(
                                        channelState.packageName,
                                        channelState.uid,
                                        channelState.channelId,
                                        cid,
                                        demoted = false,
                                    )
                                    notifRevision++
                                    refreshState()
                                    navigateBack()
                                }
                            },
                        )
                    }
                    SettingsRoute.NotificationHistory -> {
                        val historyState = remember(
                            notifRevision,
                            historySnoozed,
                            historyLiveDismissed,
                            uiState.notifications,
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
                                repo.notificationsBackend.setNotificationHistoryEnabled(enabled)
                                if (!enabled) {
                                    historySnoozed = emptyList()
                                    historyLiveDismissed = emptyList()
                                }
                                notifRevision++
                                refreshState()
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
                        val convoState = remember(notifRevision, uiState.notifications) {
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
                                repo.notificationsBackend.materializeRecentConversationChannel(entry)
                                notifRevision++
                                navigateTo(
                                    SettingsRoute.ChannelNotificationDetail(
                                        packageName = entry.packageName,
                                        uid = entry.uid,
                                        channelId = entry.parentChannelId,
                                        conversationId = entry.conversationId,
                                    ),
                                )
                            },
                            onRemoveRecent = { entry ->
                                repo.notificationsBackend.removeRecentConversation(entry)
                                notifRevision++
                            },
                            onClearAllRecent = {
                                repo.notificationsBackend.removeAllRecentConversations()
                                notifRevision++
                            },
                        )
                    }
                    SettingsRoute.Bubbles -> {
                        val bubblesState = remember(notifRevision, uiState.notifications) {
                            repo.notificationsBackend.loadBubblesState()
                        }
                        SetBubblesScreen(
                            state = bubblesState,
                            onBack = { navigateBack() },
                            onToggleGlobalBubbles = { on ->
                                repo.notificationsBackend.setBubblesGloballyEnabled(on)
                                notifRevision++
                                refreshState()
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
                        val appBubblesState = remember(current, notifRevision, uiState.notifications) {
                            repo.notificationsBackend.loadAppBubblesState(
                                packageName = current.packageName,
                                requestedUid = current.uid,
                            )
                        }
                        SetAppBubblesScreen(
                            state = appBubblesState,
                            onBack = { navigateBack() },
                            onSelectPreference = { pref ->
                                repo.notificationsBackend.setAppBubblePreference(
                                    appBubblesState.packageName,
                                    appBubblesState.uid,
                                    pref,
                                )
                                notifRevision++
                                refreshState()
                            },
                            onResetConversationBubble = { entry ->
                                repo.notificationsBackend.resetConversationBubbleOverride(entry)
                                notifRevision++
                            },
                        )
                    }
                    SettingsRoute.LockScreenNotifications -> {
                        val lockNotifState = remember(notifRevision, uiState.notifications) {
                            repo.notificationsBackend.loadLockScreenNotificationsState()
                        }
                        SetLockScreenNotificationsScreen(
                            state = lockNotifState,
                            onBack = { navigateBack() },
                            onToggleShowNotifications = { on ->
                                repo.notificationsBackend.setLockScreenShowNotifications(on)
                                notifRevision++
                                refreshState()
                            },
                            onToggleShowSilent = { on ->
                                repo.notificationsBackend.setLockScreenShowSilent(on)
                                notifRevision++
                                refreshState()
                            },
                            onToggleShowSensitive = { on ->
                                repo.notificationsBackend.setLockScreenShowSensitive(on)
                                notifRevision++
                                refreshState()
                            },
                            onToggleShowSeen = { on ->
                                repo.notificationsBackend.setLockScreenShowSeen(on)
                                notifRevision++
                                refreshState()
                            },
                        )
                    }
                    SettingsRoute.Battery -> SetBatteryScreen(
                        state = uiState.battery,
                        onBack = { navigateBack() },
                        onOpenBatteryUsage = { navigateTo(SettingsRoute.BatteryUsage) },
                        onToggleBatterySaver = { on -> repo.setBatterySaver(on); refreshState() },
                        onToggleAdaptiveBattery = { on -> repo.setAdaptiveBattery(on); refreshState() },
                        onToggleBatteryPercentage = { on -> repo.setBatteryPercentage(on); refreshState() },
                        onToggleAdaptiveCharging = { on ->
                            if (uiState.hardware.hasCharging) {
                                repo.setChargeLimitOn(on)
                                refreshState()
                            } else {
                                uiState = uiState.copy(
                                    battery = uiState.battery.copy(adaptiveChargingOn = on),
                                )
                            }
                        },
                    )
                    SettingsRoute.BatteryUsage -> SetBatteryUsageScreen(
                        state = uiState.battery,
                        onBack = { navigateBack() },
                        onOpenSystemBatteryUsage = { repo.launchAospAction(Intent.ACTION_POWER_USAGE_SUMMARY) },
                    )
                    SettingsRoute.Storage -> SetStorageScreen(
                        state = uiState.storage,
                        onBack = { navigateBack() },
                        onOpenStorageManager = { repo.launchAospAction(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) },
                        onToggleStorageManager = { on ->
                            uiState = uiState.copy(storage = uiState.storage.copy(storageManagerOn = on))
                        },
                    )
                    SettingsRoute.Sound -> SetSoundScreen(
                        state = uiState.sound,
                        dndOn = uiState.silenceOn,
                        onBack = { navigateBack() },
                        onMediaChange = { pct ->
                            repo.setStreamPercent(AudioManager.STREAM_MUSIC, pct)
                            uiState = uiState.copy(sound = uiState.sound.copy(mediaPercent = pct))
                        },
                        onCallChange = { pct ->
                            repo.setStreamPercent(AudioManager.STREAM_VOICE_CALL, pct)
                            uiState = uiState.copy(sound = uiState.sound.copy(callPercent = pct))
                        },
                        onRingingChange = { pct ->
                            repo.setStreamPercent(AudioManager.STREAM_RING, pct)
                            uiState = uiState.copy(sound = uiState.sound.copy(ringingPercent = pct))
                        },
                        onAlarmsChange = { pct ->
                            repo.setStreamPercent(AudioManager.STREAM_ALARM, pct)
                            uiState = uiState.copy(sound = uiState.sound.copy(alarmsPercent = pct))
                        },
                        onOpenDnd = { navigateTo(SettingsRoute.DND) },
                        onOpenSoundPicker = { repo.launchAospAction(Settings.ACTION_SOUND_SETTINGS) },
                        onVibrateToggle = { on -> repo.setVibrateOn(on); refreshState() },
                        onTouchFeedbackToggle = { on -> repo.setTouchHapticsOn(on); refreshState() },
                        onDialPadTonesToggle = { on -> repo.setDialPadTones(on); refreshState() },
                        onScreenLockSoundToggle = { on -> repo.setScreenLockSound(on); refreshState() },
                        onChargingSoundsToggle = { on -> repo.setChargingSounds(on); refreshState() },
                        onTouchSoundsToggle = { on -> repo.setKeySoundsOn(on); refreshState() },
                    )
                    SettingsRoute.DND -> SetDNDScreen(
                        dndOn = uiState.silenceOn,
                        state = uiState.notifications,
                        onBack = { navigateBack() },
                        onToggleDnd = { on -> repo.setSilenceOn(on); refreshState() },
                        onOpenDndPriority = { repo.launchAospAction(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS) },
                    )
                    SettingsRoute.Display -> SetDisplayScreen(
                        state = uiState.display,
                        onBack = { navigateBack() },
                        onBrightnessChange = { pct ->
                            repo.setBrightnessPercent(pct)
                            uiState = uiState.copy(display = uiState.display.copy(brightnessPercent = pct))
                        },
                        onAutoBrightnessToggle = { on -> repo.setAutoBrightness(on); refreshState() },
                        onDarkThemeToggle = {},
                        onNightLightToggle = { on -> repo.setNightLight(on); refreshState() },
                        onOpenDisplayText = { navigateTo(SettingsRoute.DisplayText) },
                        onAdaptiveToneToggle = { on -> repo.setAdaptiveTone(on); refreshState() },
                        onOpenColorTemperature = { repo.launchScreenColorTemperature() },
                        onOpenLockScreen = { navigateTo(SettingsRoute.Lock) },
                        onCycleScreenTimeout = {
                            val next = (uiState.display.screenOffChoice + 1) % SettingsLogic.SCREEN_OFF_LABELS.size
                            repo.setScreenOffChoice(next)
                            refreshState()
                        },
                        onTapToCheckToggle = { on -> repo.setTapToCheckOn(on); refreshState() },
                        onLiftToCheckToggle = { on -> repo.setLiftToCheck(on); refreshState() },
                        onAutoRotateToggle = { on -> repo.setAutoRotate(on); refreshState() },
                        onSmoothDisplayToggle = { on -> repo.setSmoothDisplay(on); refreshState() },
                    )
                    SettingsRoute.DisplayText -> SetDisplayTextScreen(
                        state = uiState.display,
                        onBack = { navigateBack() },
                        onFontSizeChange = { pct ->
                            repo.setFontSizePercent(pct)
                            uiState = uiState.copy(display = uiState.display.copy(fontSizePercent = pct))
                        },
                        onDisplaySizeChange = { pct ->
                            uiState = uiState.copy(display = uiState.display.copy(displaySizePercent = pct))
                        },
                        onBoldTextToggle = { on -> repo.setBoldText(on); refreshState() },
                        onHighContrastToggle = { on -> repo.setHighContrastText(on); refreshState() },
                        onOutlineButtonsToggle = {},
                        onResetSettings = { repo.resetDisplayTextSettings(); refreshState() },
                    )
                    SettingsRoute.Wallpaper -> SetWallpaperScreen(
                        state = uiState.wallpaper,
                        onBack = { navigateBack() },
                        onChangeWallpaper = { repo.launchAospAction(Intent.ACTION_SET_WALLPAPER) },
                        onPickSwatch = { idx ->
                            uiState = uiState.copy(wallpaper = uiState.wallpaper.copy(selectedSwatchIndex = idx))
                        },
                        onThemedIconsToggle = { on ->
                            uiState = uiState.copy(wallpaper = uiState.wallpaper.copy(themedIconsOn = on))
                        },
                        onSwipeUnlockToggle = { on ->
                            uiState = uiState.copy(wallpaper = uiState.wallpaper.copy(swipeUnlockOn = on))
                        },
                    )
                    SettingsRoute.Accessibility -> SetAccessibilityScreen(
                        state = uiState.accessibility,
                        onBack = { navigateBack() },
                        onOpenDisplayText = { navigateTo(SettingsRoute.DisplayText) },
                        onOpenSystemAccessibility = { repo.launchAospAction(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
                        onToggleRemoveAnimations = { on -> repo.setRemoveAnimations(on); refreshState() },
                        onTogglePowerEndsCall = { on -> repo.setPowerEndsCall(on); refreshState() },
                        onToggleLiveCaption = { on ->
                            uiState = uiState.copy(accessibility = uiState.accessibility.copy(liveCaptionOn = on))
                        },
                    )
                    SettingsRoute.Security -> SetSecurityScreen(
                        state = uiState.security,
                        onBack = { navigateBack() },
                        onOpenDeviceUnlock = { navigateTo(SettingsRoute.Lock) },
                        onOpenSecuritySettings = { repo.launchAospAction(Settings.ACTION_SECURITY_SETTINGS) },
                        onOpenSystemUpdates = { repo.launchSystemUpdate() },
                        onOpenPrivacySettings = { repo.launchAospAction(Settings.ACTION_PRIVACY_SETTINGS) },
                        onToggleCameraAccess = { on ->
                            uiState = uiState.copy(security = uiState.security.copy(cameraAccessOn = on))
                        },
                        onToggleMicAccess = { on ->
                            uiState = uiState.copy(security = uiState.security.copy(micAccessOn = on))
                        },
                        onToggleShowClipboard = { on -> repo.setShowClipboardAccess(on); refreshState() },
                        onToggleShowPasswords = { on -> repo.setShowPasswords(on); refreshState() },
                    )
                    SettingsRoute.Lock -> SettingsLockScreen(
                        state = uiState.lock,
                        onBack = { navigateBack() },
                        onLockAfterChoose = { idx -> repo.setLockAfterChoice(idx); refreshState() },
                        onChangePin = { repo.launchChangePin() },
                        onFingerprint = { repo.launchFingerprintEnroll() },
                        onPasswordsAndPasskeys = { repo.launchCredentialProviderSettings() },
                    )
                    SettingsRoute.Location -> SetLocationScreen(
                        state = uiState.location,
                        onBack = { navigateBack() },
                        onToggleLocation = { on -> repo.setLocationEnabled(on); refreshState() },
                        onOpenLocationSettings = { repo.launchAospAction(Settings.ACTION_LOCATION_SOURCE_SETTINGS) },
                    )
                    SettingsRoute.Safety -> SetSafetyScreen(
                        state = uiState.safety,
                        onBack = { navigateBack() },
                        onOpenEmergencyInfo = { repo.launchAospAction(Settings.ACTION_SETTINGS) },
                        onToggleEmergencyLocation = { on ->
                            uiState = uiState.copy(safety = uiState.safety.copy(emergencyLocationOn = on))
                        },
                        onToggleCrisisAlerts = { on ->
                            uiState = uiState.copy(safety = uiState.safety.copy(crisisAlertsOn = on))
                        },
                        onToggleCrashDetection = { on ->
                            uiState = uiState.copy(safety = uiState.safety.copy(crashDetectionOn = on))
                        },
                    )
                    SettingsRoute.Passwords -> SetPasswordsScreen(
                        state = uiState.passwords,
                        onBack = { navigateBack() },
                        onOpenCredentialProviders = { repo.launchCredentialProviderSettings() },
                        onOpenAddAccount = { repo.launchAospAction(Settings.ACTION_ADD_ACCOUNT) },
                        onToggleAutoSync = { on -> repo.setAutoSync(on); refreshState() },
                    )
                    SettingsRoute.Wellbeing -> SetWellbeingScreen(
                        state = uiState.wellbeing,
                        dndOn = uiState.silenceOn,
                        onBack = { navigateBack() },
                        onOpenManageNotifications = { navigateTo(SettingsRoute.AppNotifications) },
                        onOpenDnd = { navigateTo(SettingsRoute.DND) },
                        onToggleShowIcon = { on ->
                            uiState = uiState.copy(wellbeing = uiState.wellbeing.copy(showIconInAppList = on))
                        },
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
                        onOpenBackup = { repo.launchAospAction(Settings.ACTION_PRIVACY_SETTINGS) },
                        onOpenMultipleUsers = { repo.launchAospAction(Settings.ACTION_USER_SETTINGS) },
                        onOpenSystemUpdate = { repo.launchSystemUpdate() },
                        onOpenResetOptions = {
                            if (uiState.about.canErasePhone) {
                                navigateTo(SettingsRoute.Erase)
                            }
                        },
                    )
                    SettingsRoute.Languages -> SetLanguagesScreen(
                        state = uiState.languages,
                        onBack = { navigateBack() },
                        onOpenLocaleSettings = { repo.launchAospAction(Settings.ACTION_LOCALE_SETTINGS) },
                        onOpenTtsSettings = { repo.launchAospAction("com.android.settings.TTS_SETTINGS") },
                    )
                    SettingsRoute.Keyboard -> SetKeyboardScreen(
                        state = uiState.keyboard,
                        onBack = { navigateBack() },
                        onToggleEnglish = {
                            repo.setKeyboardLanguageEnabled(
                                RamsKeyboardSettingsContract.LANG_EN,
                                !uiState.keyboard.englishOn,
                            )
                            refreshState()
                        },
                        onToggleGreek = {
                            repo.setKeyboardLanguageEnabled(
                                RamsKeyboardSettingsContract.LANG_EL,
                                !uiState.keyboard.greekOn,
                            )
                            refreshState()
                        },
                        onOpenInputMethods = { repo.launchAospAction(Settings.ACTION_INPUT_METHOD_SETTINGS) },
                        onToggleNumberRow = { on ->
                            uiState = uiState.copy(keyboard = uiState.keyboard.copy(numberRowOn = on))
                        },
                        onToggleEmojiInSymbols = { on ->
                            uiState = uiState.copy(keyboard = uiState.keyboard.copy(emojiInSymbolsOn = on))
                        },
                        onToggleKeyPopup = { on ->
                            uiState = uiState.copy(keyboard = uiState.keyboard.copy(keyPopupOn = on))
                        },
                        onToggleSoundOnKeypress = { on -> repo.setKeySoundsOn(on); refreshState() },
                        onToggleHapticOnKeypress = { on -> repo.setTouchHapticsOn(on); refreshState() },
                        onToggleWordSuggestions = { on -> repo.setWordSuggestionsOn(on); refreshState() },
                        onToggleAutoCorrection = { on ->
                            uiState = uiState.copy(keyboard = uiState.keyboard.copy(autoCorrectionOn = on))
                        },
                        onToggleAutoCapitalization = { on ->
                            uiState = uiState.copy(keyboard = uiState.keyboard.copy(autoCapitalizationOn = on))
                        },
                        onToggleDoubleSpacePeriod = { on ->
                            uiState = uiState.copy(keyboard = uiState.keyboard.copy(doubleSpacePeriodOn = on))
                        },
                        onToggleGreekAccentKey = { on ->
                            uiState = uiState.copy(keyboard = uiState.keyboard.copy(greekAccentKeyOn = on))
                        },
                        onToggleClipboardHistory = { on -> repo.setClipboardHistoryOn(on); refreshState() },
                        onToggleGlideTyping = { on ->
                            uiState = uiState.copy(keyboard = uiState.keyboard.copy(glideTypingOn = on))
                        },
                    )
                    SettingsRoute.Gestures -> SetGesturesScreen(
                        state = uiState.gestures,
                        onBack = { navigateBack() },
                        onToggleFlipToSilence = { on ->
                            uiState = uiState.copy(gestures = uiState.gestures.copy(flipToSilenceOn = on))
                        },
                        onToggleLiftToCheck = { on -> repo.setLiftToCheck(on); refreshState() },
                        onToggleTapToCheck = { on -> repo.setTapToCheckOn(on); refreshState() },
                        onToggleQuickCamera = { on -> repo.setQuickCamera(on); refreshState() },
                        onToggleOneHanded = { on -> repo.setOneHandedMode(on); refreshState() },
                        onToggleQuickTap = { on ->
                            uiState = uiState.copy(gestures = uiState.gestures.copy(quickTapOn = on))
                        },
                        onOpenNavigationSettings = { repo.launchMoreSettings() },
                    )
                    SettingsRoute.DateTime -> SetDateTimeScreen(
                        state = uiState.dateTime,
                        onBack = { navigateBack() },
                        onToggleAutoTime = { on -> repo.setAutoTime(on); refreshState() },
                        onToggleAutoTimeZone = { on -> repo.setAutoTimeZone(on); refreshState() },
                        onOpenDateSettings = { repo.launchAospAction(Settings.ACTION_DATE_SETTINGS) },
                        onToggleLocaleDefault = { on ->
                            uiState = uiState.copy(dateTime = uiState.dateTime.copy(localeDefaultOn = on))
                        },
                        onToggleUse24Hour = { on -> repo.setUse24Hour(on); refreshState() },
                    )
                    SettingsRoute.About -> SetAboutScreen(
                        state = uiState.about,
                        onBack = { navigateBack() },
                        onOpenEmergencyInfo = { navigateTo(SettingsRoute.Safety) },
                        onOpenLicences = { navigateTo(SettingsRoute.Licences) },
                    )
                    SettingsRoute.Erase -> SettingsEraseScreen(
                        onBack = { navigateBack() },
                        onConfirmErase = { requestErasePhone() },
                    )
                    SettingsRoute.Licences -> SettingsLicencesScreen(
                        onBack = { navigateBack() },
                        onOpenSystemNotices = { repo.launchSystemLicenses() },
                    )
                    SettingsRoute.Hardware -> SettingsHardwareScreen(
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
                    SettingsRoute.Search -> SettingsSearchScreen(
                        showHardware = uiState.showHardwareRow,
                        onBack = { navigateBack() },
                        onOpenRoute = { target ->
                            navigateBack()
                            if (target == SettingsRoute.Internet) openInternet() else navigateTo(target)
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

    private fun openInternet() {
        wifiError = null
        navigateTo(SettingsRoute.Internet)
        if (uiState.internet.wifiEnabled) {
            wifiScanning = repo.startWifiScan()
            refreshState()
        }
    }

    private fun handleSelectWifiNetwork(net: WifiNetworkEntry) {
        wifiError = null
        if (net.connected) return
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
                navigateTo(
                    SettingsRoute.WifiConnect(
                        ssid = net.ssid,
                        secured = true,
                        securityTypes = net.securityTypes,
                    ),
                )
            }
        }
    }

    private fun navigateTo(target: SettingsRoute) {
        if (backStack.lastOrNull() != target) {
            backStack.add(target)
        }
    }

    private fun navigateBack() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        } else {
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
                backStack.add(SettingsRoute.Main)
                launchedDirectly = false
            }
        }
    }

    private fun requestErasePhone() {
        if (!repo.canErasePhone()) {
            navigateBack()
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
