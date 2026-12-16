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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.vibeos.rams.design.CalibratedSlider
import org.vibeos.rams.design.ComposeViewOwner
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.StatusLine
import org.vibeos.rams.design.StatusLineState
import org.vibeos.rams.design.SwitchRow

/** Dimmed scrim alpha behind the pull-down Controls sheet (`0.22f` `Rams.Ink`). */
const val RAMS_CONTROLS_SCRIM_ALPHA: Float = 0.22f

/** Action callbacks dispatched by [RamsControlsContent] and [RamsControlsSheet]. */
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
    val onClose: () -> Unit = {},
)

/**
 * Pure stateless body of the RamsOS Controls surface:
 * `Header("Controls")`, one quiet `DeviceFacts` line, `Brightness` and `Media` calibrated scales,
 * `Auto-brightness` switch (owner requirement), `Silence` switch, optional `Torch` switch,
 * `Internet` page row, privileged `Flight mode` switch, and `Bluetooth` page row.
 *
 * Matches `ControlsMockup` (`Screens.kt:231-252`) grid, typography, and spacing 1:1.
 */
@Composable
fun ColumnScope.RamsControlsContent(
    state: RamsControlsState,
    actions: RamsControlsActions,
) {
    Header(
        title = "Controls",
        close = true,
        onClose = actions.onClose,
        closeDescription = "Close controls",
    )
    Spacer(Modifier.height(12.dp))
    Label(
        text = RamsControlsLogic.deviceFactsText(
            batteryPercent = state.batteryPercent,
            charging = state.charging,
            flightMode = state.flightMode,
            connection = state.connection,
        ),
        modifier = Modifier.testTag("rams_controls_facts"),
        size = 14.sp,
        color = Rams.QuietInk,
        tabular = true,
    )
    Spacer(Modifier.height(20.dp))
    CalibratedSlider(
        label = "Brightness",
        value = state.brightnessPercent,
        onValue = actions.onBrightnessChange,
        modifier = Modifier.testTag("rams_controls_brightness"),
        enabled = state.brightnessEditable,
    )
    Spacer(Modifier.height(8.dp))
    CalibratedSlider(
        label = "Media",
        value = state.mediaPercent,
        onValue = actions.onMediaVolumeChange,
        modifier = Modifier.testTag("rams_controls_media"),
    )
    Spacer(Modifier.height(8.dp))
    Hairline()
    if (state.showAutoBrightness) {
        SwitchRow(
            title = "Auto-brightness",
            state = RamsControlsLogic.autoBrightnessStateText(state.autoBrightness),
            on = state.autoBrightness,
            onToggle = actions.onAutoBrightnessToggle,
            modifier = Modifier.testTag("rams_controls_auto_brightness"),
        )
        Hairline()
    }
    SwitchRow(
        title = "Silence",
        state = RamsControlsLogic.silenceStateText(state.silenced),
        on = state.silenced,
        onToggle = actions.onSilenceToggle,
        modifier = Modifier.testTag("rams_controls_silence"),
    )
    Hairline()
    if (state.hasTorch) {
        val torchEnabled = RamsControlsLogic.isTorchToggleEnabled(
            hasTorch = state.hasTorch,
            unavailableReason = state.torchUnavailableReason,
        )
        SwitchRow(
            title = "Torch",
            state = RamsControlsLogic.torchStateText(state.torchOn, state.torchUnavailableReason),
            on = state.torchOn && torchEnabled,
            onToggle = if (torchEnabled) actions.onTorchToggle else null,
            modifier = Modifier.testTag("rams_controls_torch"),
        )
        Hairline()
    }
    PageRow(
        title = "Internet",
        state = RamsControlsLogic.internetStateText(state.connection),
        onClick = actions.onOpenInternet,
        modifier = Modifier.testTag("rams_controls_internet"),
    )
    Hairline()
    SwitchRow(
        title = "Flight mode",
        state = RamsControlsLogic.flightModeStateText(state.flightMode),
        on = state.flightMode,
        onToggle = actions.onFlightModeToggle,
        modifier = Modifier.testTag("rams_controls_flight_mode"),
    )
    Hairline()
    PageRow(
        title = "Bluetooth",
        state = state.bluetoothSubtitle,
        onClick = actions.onOpenBluetooth,
        modifier = Modifier.testTag("rams_controls_bluetooth"),
    )
    Hairline()
}

/**
 * Interactive pull-down `RamsControlsSheet` driven by [DrawerState] (`0f` = closed, `1f` = open).
 *
 * Slides down 1:1 from the top over the active screen with a `0.22f` [Rams.Ink] dimmed scrim.
 * Tapping the scrim, pressing [Header]'s `CloseKey`, pressing system `Back`, or dragging/flinging
 * upward closes the sheet in `200 ms` (`Motion.standard()`).
 */
@Composable
fun RamsControlsSheet(
    drawer: DrawerState,
    state: RamsControlsState,
    actions: RamsControlsActions,
    modifier: Modifier = Modifier,
    status: StatusLineState? = null,
    fullScreen: Boolean = false,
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
 * Stateless progress-driven `RamsControlsSheet` for SystemUI's Flexiglass `Scenes.QuickSettings`
 * and `Scenes.Shade` (P3.7) where the scene container owns the drag physics.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RamsControlsSheetFrame(
    progress: Float,
    state: RamsControlsState,
    actions: RamsControlsActions,
    modifier: Modifier = Modifier,
    status: StatusLineState? = null,
    fullScreen: Boolean = false,
    onDismissScrim: () -> Unit = actions.onClose,
    onMeasuredHeightPx: (Float) -> Unit = {},
    sheetGestureModifier: Modifier = Modifier,
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    if (clampedProgress <= 0f) return

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val cutout = WindowInsets.displayCutout
    val statusTopDp = with(density) { WindowInsets.statusBarsIgnoringVisibility.getTop(density).toDp() }
    val cutoutLeftDp = with(density) { cutout.getLeft(density, layoutDirection).toDp() }
    val cutoutRightDp = with(density) { cutout.getRight(density, layoutDirection).toDp() }

    val topBandHeight = max(Grid.Top, statusTopDp)
    val startPadding = max(Grid.Margin, cutoutLeftDp)
    val endPadding = max(Grid.Margin, cutoutRightDp)
    val scrollState = rememberScrollState()

    Box(modifier.fillMaxSize()) {
        if (!fullScreen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .testTag("rams_controls_scrim")
                    .graphicsLayer { alpha = clampedProgress }
                    .background(Rams.Ink.copy(alpha = RAMS_CONTROLS_SCRIM_ALPHA))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Close controls",
                        onClick = onDismissScrim,
                    ),
            )
        }

        val containerModifier = if (fullScreen) {
            Modifier.fillMaxSize()
        } else {
            Modifier.fillMaxWidth()
        }

        Column(
            containerModifier
                .testTag("rams_controls_sheet")
                .onSizeChanged { onMeasuredHeightPx(it.height.toFloat()) }
                .graphicsLayer {
                    if (!fullScreen) {
                        translationY = -(1f - clampedProgress) * size.height
                    }
                }
                .background(Rams.Paper)
                .then(
                    if (!fullScreen) {
                        Modifier.drawBehind {
                            drawLine(
                                color = Rams.Hairline,
                                start = Offset(0f, size.height - 1f),
                                end = Offset(size.width, size.height - 1f),
                                strokeWidth = 1f,
                            )
                        }
                    } else {
                        Modifier
                    },
                )
                // Consume background pointers so taps on Paper never pass through to the scrim.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent()
                        }
                    }
                }
                .then(sheetGestureModifier)
                .padding(start = startPadding, end = endPadding)
                .padding(bottom = if (fullScreen) Grid.Bottom else 24.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(topBandHeight)) {
                if (status != null) {
                    StatusLine(state = status)
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (fullScreen) Modifier.weight(1f) else Modifier)
                    .verticalScroll(scrollState, enabled = scrollState.maxValue > 0),
            ) {
                RamsControlsContent(state = state, actions = actions)
            }
        }
    }
}

/**
 * Live `RamsControlsSheet` wired to [RamsControlsController] and optional P3.7 SystemUI
 * interactor bridge/overrides.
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
) {
    val controllerState by controller.state.collectAsState()
    val overrides by overridesFlow.collectAsState()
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
        onDismissScrim = onClose,
    )
}

/**
 * Factory for mounting `RamsControlsSheet` inside non-Activity SystemUI overlay windows (P3.7),
 * attaching a [ComposeViewOwner] lifecycle host and forwarding hardware Back key presses to
 * [onClose].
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
