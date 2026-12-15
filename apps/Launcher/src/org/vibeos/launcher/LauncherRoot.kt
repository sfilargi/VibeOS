/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.graphics.Rect
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import org.vibeos.rams.design.AppRow
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Place
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.StatusLineState

/**
 * Root layer coordinator for `RamsLauncher`:
 *  - Base layer: [HomeScreen] (Five-Tools Index by default; Four Places when toggled).
 *  - Upward sheet: All apps drawer driven by [DrawerState] (`P2.4` plugs full `AllAppsDrawer`
 *    into [allAppsSheet]; a clean alphabetical fallback list runs out of the box in `P2.3`).
 *  - Downward sheet: Optional in-launcher [ledgerSheet] (`P3.1` plugs `RamsLedgerLib` here;
 *    until then [onExpandNotifications] delegates to SystemUI's notifications panel).
 *  - [homePresses]: incremented by [MainActivity.onNewIntent] on `CATEGORY_HOME`; immediately
 *    resets all open layers and transient drawer state back to Home.
 */
@Composable
fun LauncherRoot(
    primaryApps: List<InstalledApp>,
    allApps: List<InstalledApp>,
    layoutMode: HomeLayoutMode,
    homePresses: Int,
    allAppsTriggers: Int = 0,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onOpenControls: () -> Unit,
    onExpandNotifications: () -> Unit,
    modifier: Modifier = Modifier,
    timeOverride: String? = null,
    dateOverride: String? = null,
    nextEventOverride: String? = null,
    useLiveClock: Boolean = true,
    onLayerStateChanged: ((LauncherLayerState) -> Unit)? = null,
    allAppsSheet: (@Composable (
        drawer: DrawerState,
        apps: List<InstalledApp>,
        listState: LazyListState,
        query: String,
        onQuery: (String) -> Unit,
        keyboardVisible: Boolean,
        onKeyboard: (Boolean) -> Unit,
        onLaunchApp: (InstalledApp, Rect?) -> Unit,
        onClose: () -> Unit,
    ) -> Unit)? = null,
    ledgerSheet: (@Composable (ledger: DrawerState, onClose: () -> Unit) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val flingPx = with(LocalDensity.current) { 400.dp.toPx() }
    val drawer = remember(scope, view, flingPx) { DrawerState(scope, view, flingPx) }
    val ledger = remember(scope, view, flingPx) { DrawerState(scope, view, flingPx) }
    val listState = rememberLazyListState()

    var layerState by remember { mutableStateOf(LauncherLayerState()) }
    var query by rememberSaveable { mutableStateOf("") }
    var keyboardVisible by rememberSaveable { mutableStateOf(false) }

    val drawerShown by remember { derivedStateOf { drawer.progress > 0f } }
    val ledgerShown by remember { derivedStateOf { ledger.progress > 0f } }

    // Keep LauncherLayerState in sync with live DrawerState progress and report to observers.
    LaunchedEffect(drawerShown, ledgerShown, query, keyboardVisible) {
        val synced = layerState.copy(
            drawerOpen = drawerShown,
            ledgerOpen = ledgerShown,
            searchQuery = if (drawerShown) query else "",
            keyboardVisible = if (drawerShown) keyboardVisible else false,
        )
        layerState = synced
        onLayerStateChanged?.invoke(synced)
    }

    // Closing All apps always forgets the search query and returns the list to the top.
    LaunchedEffect(drawerShown) {
        if (!drawerShown) {
            query = ""
            keyboardVisible = false
            listState.scrollToItem(0)
        }
    }

    // Every HOME intent returns cleanly to the Home Index, closing all open layers.
    LaunchedEffect(homePresses) {
        if (homePresses > 0) {
            layerState = layerState.resetToHome()
            query = ""
            keyboardVisible = false
            drawer.animateTo(0f)
            ledger.animateTo(0f)
            onLayerStateChanged?.invoke(layerState)
        }
    }

    // ACTION_ALL_APPS opens the All apps sheet.
    LaunchedEffect(allAppsTriggers) {
        if (allAppsTriggers > 0) {
            layerState = layerState.openDrawer()
            ledger.animateTo(0f)
            drawer.animateTo(1f)
        }
    }

    SheetBackHandler(state = drawer, enabled = drawerShown && !keyboardVisible)
    SheetBackHandler(state = ledger, enabled = ledgerShown)

    val liveNow = if (useLiveClock) rememberLiveClock() else null
    val liveNextEvent = if (useLiveClock && liveNow != null) rememberNextEvent(liveNow) else null

    val timeText = timeOverride ?: liveNow?.let(::formatHomeTime) ?: "00:00"
    val dateText = dateOverride ?: liveNow?.let(::formatHomeDate) ?: ""
    val nextEvent = if (useLiveClock) liveNextEvent else nextEventOverride
    val dayOfMonth = liveNow?.dayOfMonth

    val homeState = HomeUiState(
        time = timeText,
        date = dateText,
        nextEvent = nextEvent,
        primaryApps = primaryApps,
        layoutMode = layoutMode,
        dayOfMonth = dayOfMonth,
    )

    val openLedgerAction: () -> Unit = {
        if (ledgerSheet != null) {
            ledger.animateTo(1f)
        } else {
            onExpandNotifications()
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Rams.Paper)
            .onSizeChanged { size ->
                val heightPx = size.height.toFloat().coerceAtLeast(1f)
                drawer.travelPx = heightPx
                ledger.travelPx = heightPx
            },
    ) {
        HomeScreen(
            state = homeState,
            onLaunchApp = onLaunchApp,
            onControls = onOpenControls,
            onLedger = openLedgerAction,
            onAllApps = { drawer.animateTo(1f) },
            onOpenPlace = { place: Place ->
                layerState = layerState.copy(activePlaceName = place.title)
                onLayerStateChanged?.invoke(layerState)
            },
            modifier = Modifier.draggable(
                state = rememberDraggableState { deltaPx ->
                    when {
                        ledgerSheet != null && ledger.progress > 0f -> ledger.dragBy(-deltaPx)
                        drawer.progress > 0f -> drawer.dragBy(deltaPx)
                        ledgerSheet != null && deltaPx > 0f -> ledger.dragBy(-deltaPx)
                        deltaPx < 0f -> drawer.dragBy(deltaPx)
                    }
                },
                orientation = Orientation.Vertical,
                onDragStopped = { velocity ->
                    when {
                        ledgerSheet != null && ledger.progress > 0f -> ledger.settle(-velocity)
                        drawer.progress > 0f -> drawer.settle(velocity)
                    }
                },
            ),
        )

        if (drawerShown) {
            if (allAppsSheet != null) {
                allAppsSheet(
                    drawer,
                    allApps,
                    listState,
                    query,
                    { query = it },
                    keyboardVisible,
                    { keyboardVisible = it },
                    onLaunchApp,
                    { drawer.animateTo(0f) },
                )
            } else {
                BasicAllAppsSheet(
                    drawer = drawer,
                    apps = allApps,
                    listState = listState,
                    timeText = timeText,
                    dayOfMonth = dayOfMonth,
                    onLaunchApp = onLaunchApp,
                    onClose = { drawer.animateTo(0f) },
                )
            }
        }

        if (ledgerShown && ledgerSheet != null) {
            ledgerSheet(ledger) { ledger.animateTo(0f) }
        }
    }
}

/** Predictive back previews sheet dismissal under the thumb, then commits or restores. */
@Composable
private fun SheetBackHandler(state: DrawerState, enabled: Boolean) {
    PredictiveBackHandler(enabled = enabled) { events ->
        val start = state.progress
        try {
            events.collect { event -> state.jumpTo(start - 0.25f * event.progress) }
            state.animateTo(0f)
        } catch (cancelled: CancellationException) {
            state.animateTo(start)
            throw cancelled
        }
    }
}

/**
 * Minimal alphabetical All apps sheet included in `P2.3` so tapping `All apps ↑` or swiping up
 * immediately lists and launches real installed apps; replaced with full search & embedded
 * keyboard (`AllAppsDrawer.kt`) in `P2.4`.
 */
@Composable
private fun BasicAllAppsSheet(
    drawer: DrawerState,
    apps: List<InstalledApp>,
    listState: LazyListState,
    timeText: String,
    dayOfMonth: Int?,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onClose: () -> Unit,
) {
    val view = LocalView.current
    val tileSizePx = with(LocalDensity.current) { Grid.Tile.roundToPx() }

    RamsScreen(
        status = StatusLineState(time = timeText),
        modifier = Modifier.graphicsLayer {
            translationY = (1f - drawer.progress) * drawer.travelPx
        },
    ) {
        Header(title = "All apps", close = true, onClose = onClose)
        Spacer(Modifier.height(16.dp))
        if (apps.isEmpty()) {
            Label("No apps installed.", color = Rams.QuietInk)
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
            ) {
                items(apps, key = { it.storageKey }) { app ->
                    var tileBounds by remember(app.storageKey) { mutableStateOf<Rect?>(null) }
                    AppRow(
                        name = app.label,
                        glyph = app.glyph,
                        monogram = app.monogram,
                        badgeText = app.profileWord,
                        line = true,
                        day = dayOfMonth,
                        modifier = Modifier.onGloballyPositioned { coords ->
                            val windowPos = coords.positionInWindow()
                            val origin = IntArray(2)
                            view.getLocationOnScreen(origin)
                            val left = origin[0] + windowPos.x.roundToInt()
                            val top = origin[1] + windowPos.y.roundToInt() +
                                ((coords.size.height - tileSizePx) / 2).coerceAtLeast(0)
                            tileBounds = Rect(left, top, left + tileSizePx, top + tileSizePx)
                        },
                        onClick = { onLaunchApp(app, tileBounds) },
                    )
                }
            }
        }
    }
}
