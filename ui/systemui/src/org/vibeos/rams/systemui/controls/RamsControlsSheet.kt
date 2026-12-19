/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.controls

import android.content.Context
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.LevelSlider
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.vibeos.rams.design.ComposeViewOwner
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.StatusLineState
import org.vibeos.rams.systemui.notifications.ControlsSwipeTarget
import org.vibeos.rams.systemui.notifications.RamsControlsPaging
import org.vibeos.rams.systemui.notifications.ramsHorizontalPaging

/** Dimmed scrim alpha behind the pull-down Controls sheet. */
const val RAMS_CONTROLS_SCRIM_ALPHA: Float = 0.22f

/** Pages of the expanded Control center: the v5 PanelExpanded page and the extra controls page. */
private const val EXPANDED_PAGE_COUNT = 2

/** Action callbacks dispatched by [RamsControlsSheet] and [RamsControlsSheetFrame]. */
@Immutable
data class RamsControlsActions(
    val onBrightnessChange: (Int) -> Unit = {},
    val onAutoBrightnessToggle: (Boolean) -> Unit = {},
    val onMediaVolumeChange: (Int) -> Unit = {},
    val onSilenceToggle: (Boolean) -> Unit = {},
    val onTorchToggle: (Boolean) -> Unit = {},
    val onOpenInternet: () -> Unit = {},
    val onFlightModeToggle: (Boolean) -> Unit = {},
    val onOpenBluetooth: () -> Unit = {},
    val onAutoRotateToggle: (Boolean) -> Unit = {},
    val onBatterySaverToggle: (Boolean) -> Unit = {},
    val onLocationToggle: (Boolean) -> Unit = {},
    val onNightLightToggle: (Boolean) -> Unit = {},
    val onWifiToggle: (Boolean) -> Unit = {},
    val onMobileDataToggle: (Boolean) -> Unit = {},
    val onBluetoothToggle: (Boolean) -> Unit = {},
    val onUsedTilesChange: (List<String>) -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onOpenNotificationsSettings: () -> Unit = {},
    val onOpenPowerMenu: () -> Unit = {},
    val onClose: () -> Unit = {},
)

/** Maps real [RamsControlsState] into the VibeOS v5 tile states in user-configured order. */
internal fun buildVibePanelTiles(state: RamsControlsState): List<VibePanelTileState> {
    val orderedIds = state.usedTileIds
        .filter { it in VibePanelCatalog.TILE_BY_ID }
        .ifEmpty { VibePanelCatalog.ALL_TILES.map { it.id } }

    return orderedIds.mapNotNull { id ->
        val spec = VibePanelCatalog.TILE_BY_ID[id] ?: return@mapNotNull null
        when (id) {
            VibePanelCatalog.TILE_WIFI -> {
                val active = state.wifiEnabled || state.connection != ControlsConnection.None
                val detail = when {
                    !state.wifiSsid.isNullOrBlank() -> state.wifiSsid
                    state.connection != ControlsConnection.None -> state.connection.label() ?: "On"
                    state.wifiEnabled -> "On"
                    else -> "Off"
                }
                VibePanelTileState(spec = spec, active = active, detail = detail)
            }

            VibePanelCatalog.TILE_BT -> VibePanelTileState(
                spec = spec,
                active = state.bluetoothEnabled,
                detail = if (state.bluetoothEnabled) {
                    state.bluetoothConnectedName ?: "On"
                } else {
                    "Off"
                },
            )

            VibePanelCatalog.TILE_TORCH -> {
                val enabled = RamsControlsLogic.isTorchToggleEnabled(
                    hasTorch = state.hasTorch,
                    unavailableReason = state.torchUnavailableReason,
                )
                val detail = when (state.torchUnavailableReason) {
                    TorchUnavailableReason.HighTemperature -> "Too warm"
                    TorchUnavailableReason.CameraInUse -> "Camera in use"
                    TorchUnavailableReason.None -> if (state.torchOn) "On" else "Off"
                }
                VibePanelTileState(
                    spec = spec,
                    active = state.torchOn && enabled,
                    detail = detail,
                    enabled = enabled,
                )
            }

            VibePanelCatalog.TILE_DND -> VibePanelTileState(
                spec = spec,
                active = state.silenced,
                detail = if (state.silenced) "On" else "Off",
            )

            VibePanelCatalog.TILE_ROTATE -> VibePanelTileState(
                spec = spec,
                active = state.autoRotate,
                detail = if (state.autoRotate) "On" else "Off",
            )

            VibePanelCatalog.TILE_SAVER -> VibePanelTileState(
                spec = spec,
                active = state.batterySaver,
                detail = if (state.batterySaver) "On" else "${state.batteryPercent.coerceIn(0, 100)}%",
            )

            VibePanelCatalog.TILE_PLANE -> VibePanelTileState(
                spec = spec,
                active = state.flightMode,
                detail = if (state.flightMode) "On" else "Off",
            )

            VibePanelCatalog.TILE_HOTSPOT -> VibePanelTileState(
                spec = spec,
                active = state.hotspotEnabled,
                detail = if (state.hotspotEnabled) "On" else "Off",
            )

            VibePanelCatalog.TILE_LOC -> VibePanelTileState(
                spec = spec,
                active = state.locationEnabled,
                detail = if (state.locationEnabled) "On" else "Off",
            )

            VibePanelCatalog.TILE_NIGHT -> VibePanelTileState(
                spec = spec,
                active = state.nightLight,
                detail = if (state.nightLight) "On" else "Off",
            )

            VibePanelCatalog.TILE_REC -> VibePanelTileState(
                spec = spec,
                active = false,
                detail = "Start",
            )

            VibePanelCatalog.TILE_CAST -> VibePanelTileState(
                spec = spec,
                active = false,
                detail = "Not connected",
            )

            else -> VibePanelTileState(spec = spec, active = false, detail = spec.defaultOffText)
        }
    }
}

private fun toggleTileById(
    id: String,
    state: RamsControlsState,
    actions: RamsControlsActions,
    onOpenDialog: (VibePanelPage) -> Unit,
) {
    when (id) {
        VibePanelCatalog.TILE_WIFI -> onOpenDialog(VibePanelPage.Internet)
        VibePanelCatalog.TILE_BT -> onOpenDialog(VibePanelPage.Bluetooth)
        VibePanelCatalog.TILE_TORCH -> actions.onTorchToggle(!state.torchOn)
        VibePanelCatalog.TILE_DND -> actions.onSilenceToggle(!state.silenced)
        VibePanelCatalog.TILE_ROTATE -> actions.onAutoRotateToggle(!state.autoRotate)
        VibePanelCatalog.TILE_SAVER -> actions.onBatterySaverToggle(!state.batterySaver)
        VibePanelCatalog.TILE_PLANE -> actions.onFlightModeToggle(!state.flightMode)
        VibePanelCatalog.TILE_LOC -> actions.onLocationToggle(!state.locationEnabled)
        VibePanelCatalog.TILE_NIGHT -> actions.onNightLightToggle(!state.nightLight)
        VibePanelCatalog.TILE_HOTSPOT -> actions.onOpenInternet()
        VibePanelCatalog.TILE_REC,
        VibePanelCatalog.TILE_CAST,
        -> actions.onOpenSettings()
    }
}

/**
 * Interactive pull-down VibeOS v5 Quick Settings / Shade panel driven by [DrawerState]
 * (`0f` = closed, `1f` = open).
 */
@Composable
fun RamsControlsSheet(
    drawer: DrawerState,
    state: RamsControlsState,
    actions: RamsControlsActions,
    modifier: Modifier = Modifier,
    status: StatusLineState? = null,
    fullScreen: Boolean = true,
    initialPage: VibePanelPage = VibePanelPage.Expanded,
) {
    if (drawer.progress <= 0f) return

    val closeAction = {
        drawer.animateTo(0f)
        actions.onClose()
    }
    val sheetActions = remember(actions, drawer) {
        actions.copy(onClose = closeAction)
    }

    RamsControlsSheetFrame(
        progress = drawer.progress,
        state = state,
        actions = sheetActions,
        modifier = modifier.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyUp && event.key == Key.Back && drawer.progress > 0f) {
                closeAction()
                true
            } else {
                false
            }
        },
        status = status,
        fullScreen = fullScreen,
        initialPage = initialPage,
        onDismissScrim = closeAction,
        onMeasuredHeightPx = { heightPx -> drawer.travelPx = heightPx.coerceAtLeast(1f) },
        sheetGestureModifier = Modifier.draggable(
            state = rememberDraggableState { deltaY -> drawer.dragBy(-deltaY) },
            orientation = Orientation.Vertical,
            onDragStopped = { velocityY -> drawer.settle(-velocityY) },
        ),
    )
}

/**
 * Stateless progress-driven VibeOS v5 Quick Settings panel for SystemUI's Flexiglass
 * `Scenes.QuickSettings`, `Scenes.Shade`, `QuickSettingsShadeOverlay`, and
 * `NotificationsShadeOverlay`.
 *
 * Hosts all 5 v5 panel surfaces (`PanelShade`, `PanelExpanded`, `PanelEdit`, `PanelInternet`,
 * `PanelBluetooth`) plus Page 2 owner-requested `Auto-brightness` and `Media` controls.
 */
@Composable
fun RamsControlsSheetFrame(
    progress: Float,
    state: RamsControlsState,
    actions: RamsControlsActions,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") status: StatusLineState? = null,
    fullScreen: Boolean = true,
    initialPage: VibePanelPage = VibePanelPage.Expanded,
    nowOverride: LocalDateTime? = null,
    notices: List<VibePanelNotice> = emptyList(),
    media: VibePanelMedia? = null,
    wifiNetworks: List<VibeInternetNetwork> = emptyList(),
    bluetoothDevices: List<VibeBluetoothDevice> = emptyList(),
    onDismissScrim: () -> Unit = actions.onClose,
    onMeasuredHeightPx: (Float) -> Unit = {},
    sheetGestureModifier: Modifier = Modifier,
    onPageToNotifications: (() -> Unit)? = null,
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    if (clampedProgress <= 0f) return

    var page by remember(initialPage) { mutableStateOf(initialPage) }
    var expandedPageIndex by remember { mutableIntStateOf(0) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Notifications | page 1 | page 2 (RamsControlsPaging).
    val controlsSwipeTarget: (Float) -> ControlsSwipeTarget? = { sign ->
        RamsControlsPaging.target(
            pageIndex = expandedPageIndex,
            pageCount = EXPANDED_PAGE_COUNT,
            swipeSign = sign,
            isRtl = isRtl,
            canPageToNotifications = onPageToNotifications != null,
        )
    }
    var localNow by remember { mutableStateOf(nowOverride ?: LocalDateTime.now()) }

    if (nowOverride == null) {
        LaunchedEffect(Unit) {
            while (true) {
                localNow = LocalDateTime.now()
                delay(15_000L)
            }
        }
    } else {
        localNow = nowOverride
    }

    val timeText = localNow.formatPanelTime()
    val dateText = localNow.formatPanelDate()
    val tiles = remember(state) { buildVibePanelTiles(state) }
    val wifiConnected = state.connection == ControlsConnection.Wifi || state.wifiEnabled

    val allIds = remember { VibePanelCatalog.ALL_TILES.map { it.id } }
    val usedIds = state.usedTileIds.filter { it in VibePanelCatalog.TILE_BY_ID }
        .ifEmpty { VibePanelCatalog.DEFAULT_EDIT_USED_IDS }
    val spareIds = allIds.filter { it !in usedIds }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("rams_controls_sheet")
            .onSizeChanged { onMeasuredHeightPx(it.height.toFloat()) }
            .graphicsLayer {
                if (!fullScreen) {
                    translationY = -(1f - clampedProgress) * size.height
                }
            }
            .ramsHorizontalPaging(
                enabled = page == VibePanelPage.Expanded,
                canSwipe = { sign -> controlsSwipeTarget(sign) != null },
                onSwipe = { sign ->
                    when (controlsSwipeTarget(sign)) {
                        ControlsSwipeTarget.Notifications -> onPageToNotifications?.invoke()
                        ControlsSwipeTarget.PreviousPage -> expandedPageIndex -= 1
                        ControlsSwipeTarget.NextPage -> expandedPageIndex += 1
                        null -> Unit
                    }
                },
            )
            .then(sheetGestureModifier),
    ) {
        when (page) {
            VibePanelPage.Shade -> {
                VibePanelShadeScreen(
                    timeText = timeText,
                    dateText = dateText,
                    batteryPercent = state.batteryPercent,
                    wifiConnected = wifiConnected,
                    tiles = tiles.take(6),
                    notices = notices,
                    onToggleTile = { id ->
                        toggleTileById(id, state, actions) { dialog -> page = dialog }
                    },
                    onExpand = { page = VibePanelPage.Expanded },
                    onClickNotice = { onDismissScrim() },
                    onManage = actions.onOpenNotificationsSettings,
                    onClearAll = {},
                )
            }

            VibePanelPage.Expanded -> {
                VibePanelExpandedScreen(
                    timeText = timeText,
                    dateText = dateText,
                    batteryPercent = state.batteryPercent,
                    wifiConnected = wifiConnected,
                    brightnessPercent = state.brightnessPercent,
                    brightnessEditable = state.brightnessEditable,
                    onBrightnessChange = actions.onBrightnessChange,
                    tiles = tiles,
                    onTileClick = { tile ->
                        toggleTileById(tile.spec.id, state, actions) { dialog -> page = dialog }
                    },
                    media = media,
                    onEditTiles = { page = VibePanelPage.Edit },
                    onOpenSettings = actions.onOpenSettings,
                    onOpenPower = actions.onOpenPowerMenu,
                    pageIndex = expandedPageIndex,
                    onSelectPage = { expandedPageIndex = it },
                    secondaryPageContent = {
                        SectionLabel("Display & sound", top = 0.dp)
                        if (state.showAutoBrightness) {
                            SwitchRow(
                                title = "Auto-brightness",
                                subtitle = RamsControlsLogic.autoBrightnessStateText(state.autoBrightness),
                                checked = state.autoBrightness,
                                onCheckedChange = actions.onAutoBrightnessToggle,
                                leading = { IconBadge(VibeIcons.Sun) },
                                modifier = Modifier
                                    .vibeClickable(
                                        onClick = { actions.onAutoBrightnessToggle(!state.autoBrightness) },
                                    )
                                    .testTag("rams_controls_auto_brightness"),
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VibeText("Media", VibeTheme.type.bodySmall)
                            LevelSlider(
                                value = state.mediaPercent,
                                onValueChange = actions.onMediaVolumeChange,
                                contentDescription = "Media",
                                modifier = Modifier.testTag("rams_controls_media"),
                            )
                        }
                    },
                )
            }

            VibePanelPage.Edit -> {
                VibePanelEditScreen(
                    usedIds = usedIds,
                    spareIds = spareIds,
                    onRemoveTile = { id -> actions.onUsedTilesChange(usedIds - id) },
                    onAddTile = { id -> actions.onUsedTilesChange(usedIds + id) },
                    onBack = { page = VibePanelPage.Expanded },
                    onDone = { page = VibePanelPage.Expanded },
                )
            }

            VibePanelPage.Internet -> {
                VibePanelInternetDialog(
                    mobileDataEnabled = state.mobileDataEnabled,
                    mobileDataSubtitle = state.carrierLabel.ifBlank {
                        if (state.mobileDataEnabled) "On" else "Off"
                    },
                    onMobileDataChange = actions.onMobileDataToggle,
                    wifiEnabled = state.wifiEnabled,
                    onWifiChange = actions.onWifiToggle,
                    networks = wifiNetworks,
                    onSelectNetwork = { actions.onOpenInternet() },
                    onSeeAllNetworks = actions.onOpenInternet,
                    onSettings = actions.onOpenInternet,
                    onDone = { page = VibePanelPage.Expanded },
                )
            }

            VibePanelPage.Bluetooth -> {
                VibePanelBluetoothDialog(
                    bluetoothEnabled = state.bluetoothEnabled,
                    onBluetoothChange = actions.onBluetoothToggle,
                    devices = bluetoothDevices,
                    onToggleDevice = { actions.onOpenBluetooth() },
                    onPairNewDevice = actions.onOpenBluetooth,
                    onSettings = actions.onOpenBluetooth,
                    onDone = { page = VibePanelPage.Expanded },
                )
            }
        }
    }
}

/**
 * Live VibeOS v5 Quick Settings panel wired to [RamsControlsController] and SystemUI
 * interactor bridge/overrides (`RamsControlsHost`).
 */
@Composable
fun LiveRamsControlsSheet(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float = 1f,
    fullScreen: Boolean = false,
    status: StatusLineState? = null,
    bridge: RamsControlsSystemBridge = RamsControlsSystemBridge(),
    overridesFlow: StateFlow<RamsControlsBridgeOverrides?> = remember { MutableStateFlow(null) },
    controller: RamsControlsController = rememberRamsControlsController(bridge),
    onPageToNotifications: (() -> Unit)? = null,
) {
    val controllerState by controller.state.collectAsState()
    val overrides by overridesFlow.collectAsState()
    val wifiNetworks by controller.wifiNetworks.collectAsState()
    val bluetoothDevices by controller.bluetoothDevices.collectAsState()
    val mergedState = remember(controllerState, overrides) {
        if (overrides == null) {
            controllerState
        } else {
            controller.mergeOverrides(overrides)
        }
    }
    val actions = remember(controller, onClose) {
        RamsControlsActions(
            onBrightnessChange = { controller.setBrightnessPercent(it) },
            onAutoBrightnessToggle = { controller.setAutoBrightness(it) },
            onMediaVolumeChange = { controller.setMediaVolumePercent(it) },
            onSilenceToggle = { controller.setSilence(it) },
            onTorchToggle = { controller.setTorch(it) },
            onOpenInternet = { controller.openInternet(onDismiss = onClose) },
            onFlightModeToggle = { controller.setFlightMode(it) },
            onOpenBluetooth = { controller.openBluetooth(onDismiss = onClose) },
            onAutoRotateToggle = { controller.setAutoRotate(it) },
            onBatterySaverToggle = { controller.setBatterySaver(it) },
            onLocationToggle = { controller.setLocationEnabled(it) },
            onNightLightToggle = { controller.setNightLight(it) },
            onWifiToggle = { controller.setWifiEnabled(it) },
            onMobileDataToggle = { controller.setMobileDataEnabled(it) },
            onBluetoothToggle = { controller.setBluetoothEnabled(it) },
            onUsedTilesChange = { controller.setUsedTileIds(it) },
            onOpenSettings = { controller.openSettings(onDismiss = onClose) },
            onOpenNotificationsSettings = { controller.openNotificationsSettings(onDismiss = onClose) },
            onOpenPowerMenu = { controller.openPowerMenu(onDismiss = onClose) },
            onClose = onClose,
        )
    }
    RamsControlsSheetFrame(
        progress = progress,
        state = mergedState,
        actions = actions,
        modifier = modifier,
        status = status,
        fullScreen = fullScreen,
        wifiNetworks = wifiNetworks,
        bluetoothDevices = bluetoothDevices,
        onDismissScrim = onClose,
        onPageToNotifications = onPageToNotifications,
    )
}

/**
 * Factory for mounting the VibeOS v5 Quick Settings panel inside non-Activity SystemUI overlay windows.
 */
object RamsControlsViewFactory {
    fun create(
        context: Context,
        onClose: () -> Unit,
        progressFlow: StateFlow<Float> = MutableStateFlow(1f),
        statusFlow: StateFlow<StatusLineState?> = MutableStateFlow(null),
        bridge: RamsControlsSystemBridge = RamsControlsSystemBridge(),
        overridesFlow: StateFlow<RamsControlsBridgeOverrides?> = MutableStateFlow(null),
        fullScreen: Boolean = false,
    ): Pair<View, ComposeViewOwner> {
        val owner = ComposeViewOwner()
        owner.onCreate()
        val container = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    onClose()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        owner.attachTo(container)
        val composeView = ComposeView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setContent {
                val progress by progressFlow.collectAsState()
                val status by statusFlow.collectAsState()
                LiveRamsControlsSheet(
                    onClose = onClose,
                    progress = progress,
                    fullScreen = fullScreen,
                    status = status,
                    bridge = bridge,
                    overridesFlow = overridesFlow,
                )
            }
        }
        container.addView(composeView)
        return container to owner
    }
}
