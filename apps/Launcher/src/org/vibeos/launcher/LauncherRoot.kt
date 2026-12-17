/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import org.vibeos.launcher.places.PlaceDetailScreen
import org.vibeos.launcher.places.PlacesAllAppsDrawer
import org.vibeos.launcher.places.PlacesSpec
import org.vibeos.launcher.places.rememberPlacePageState
import org.vibeos.launcher.places.rememberTorchState
import org.vibeos.launcher.recents.RecentTaskEntry
import org.vibeos.launcher.recents.RecentsOverlay
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.Place
import org.vibeos.rams.design.StatusLineState

/**
 * Root layer coordinator for `RamsLauncher`:
 *  - Base layer: [HomeScreen] (Five-Tools Index by default; Four Places when toggled).
 *  - Upward sheet: Full [AllAppsDrawer] driven by [DrawerState] (filled search, letter sections,
 *    embedded keyboard), overridable via [allAppsSheet] for tests or Phase 6 Four Places.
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
    supportsDarkText: Boolean = false,
    timeOverride: String? = null,
    dateOverride: String? = null,
    nextEventOverride: String? = null,
    useLiveClock: Boolean = true,
    catalogLoaded: Boolean = true,
    privateSpace: PrivateSpaceState? = null,
    onSetPrivateSpaceLocked: (Boolean) -> Unit = {},
    onLayerStateChanged: ((LauncherLayerState) -> Unit)? = null,
    recentsOpen: Boolean = false,
    recentTasks: List<RecentTaskEntry> = emptyList(),
    recentThumbnails: Map<Int, Bitmap> = emptyMap(),
    onOpenRecentTask: (RecentTaskEntry) -> Unit = {},
    onDismissRecentTask: (RecentTaskEntry) -> Unit = {},
    onClearAllRecents: () -> Unit = {},
    onCloseRecents: () -> Unit = {},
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
    var activePlace by remember { mutableStateOf<Place?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var keyboardVisible by rememberSaveable { mutableStateOf(false) }

    val (torchOn, toggleTorch) = rememberTorchState()

    val drawerShown by remember { derivedStateOf { drawer.progress > 0f } }
    val ledgerShown by remember { derivedStateOf { ledger.progress > 0f } }

    // Keep LauncherLayerState in sync with live DrawerState progress and report to observers.
    LaunchedEffect(drawerShown, ledgerShown, activePlace, query, keyboardVisible, recentsOpen) {
        val synced = layerState.copy(
            drawerOpen = drawerShown,
            ledgerOpen = ledgerShown,
            activePlaceName = activePlace?.title,
            searchQuery = if (drawerShown) query else "",
            keyboardVisible = if (drawerShown) keyboardVisible else false,
            recentsOpen = recentsOpen,
        )
        layerState = synced
        onLayerStateChanged?.invoke(synced)
    }

    LaunchedEffect(recentsOpen) {
        if (recentsOpen) {
            activePlace = null
            drawer.animateTo(0f)
            ledger.animateTo(0f)
        }
    }

    // Closing All apps always forgets the search query and returns the list to the top.
    LaunchedEffect(drawerShown) {
        if (!drawerShown) {
            query = ""
            keyboardVisible = false
            listState.scrollToItem(0)
        } else {
            activePlace = null
        }
    }

    LaunchedEffect(ledgerShown) {
        if (ledgerShown) {
            activePlace = null
        }
    }

    // Every HOME intent returns cleanly to the Home Index, closing all open layers.
    LaunchedEffect(homePresses) {
        if (homePresses > 0) {
            activePlace = null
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
            activePlace = null
            layerState = layerState.openDrawer()
            ledger.animateTo(0f)
            drawer.animateTo(1f)
        }
    }

    SheetBackHandler(state = drawer, enabled = drawerShown && !keyboardVisible)
    SheetBackHandler(state = ledger, enabled = ledgerShown)

    val config = LocalConfiguration.current
    val locale = remember(config) {
        val locales = config.locales
        if (!locales.isEmpty) locales[0] else Locale.getDefault()
    }

    val liveNow = if (useLiveClock) rememberLiveClock() else null
    val liveNextEvent = if (useLiveClock && liveNow != null) rememberNextEvent(liveNow) else null

    val timeText = timeOverride ?: liveNow?.let(::formatHomeTime) ?: "00:00"
    val dateText = dateOverride ?: liveNow?.let { formatHomeDate(it, locale) } ?: ""
    val statusDateCandidates = remember(liveNow?.toLocalDate(), locale) {
        liveNow?.toLocalDate()?.let { formatStatusDateCandidates(it, locale) } ?: emptyList()
    }
    val nextEvent = if (useLiveClock) liveNextEvent else nextEventOverride
    val dayOfMonth = liveNow?.dayOfMonth

    val homeSubtitles = remember(allApps, catalogLoaded) {
        PlacesSpec.buildHomeSubtitles(allApps.map { it.toSpec() }, catalogLoaded = catalogLoaded)
    }
    val homeState = HomeUiState(
        time = timeText,
        date = dateText,
        nextEvent = nextEvent,
        primaryApps = primaryApps,
        layoutMode = layoutMode,
        dayOfMonth = dayOfMonth,
        showMachine = false,
        placeDescriptions = PlaceDescriptions(
            communication = homeSubtitles.communication,
            entertainment = homeSubtitles.entertainment,
            tools = homeSubtitles.tools,
        ),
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
            .onSizeChanged { size ->
                val heightPx = size.height.toFloat().coerceAtLeast(1f)
                drawer.travelPx = heightPx
                ledger.travelPx = heightPx
            },
    ) {
        // Hide Home face while translucent Recents is showing over the wallpaper so Home
        // typography never bleeds behind task cards (Launcher3 OverviewState.java:110-117).
        if (!recentsOpen) {
            HomeScreen(
                state = homeState,
                onLaunchApp = onLaunchApp,
                onControls = onOpenControls,
                onLedger = openLedgerAction,
                onAllApps = { drawer.animateTo(1f) },
                supportsDarkText = supportsDarkText,
                onOpenPlace = { place: Place ->
                    if (place != Place.Machine) {
                        activePlace = place
                    }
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
        }

        val openedPlace = activePlace
        if (openedPlace != null && openedPlace != Place.Machine) {
            val placeState = rememberPlacePageState(
                place = openedPlace,
                allApps = allApps,
                nextEvent = nextEvent,
                torchOn = torchOn,
            )
            PlaceDetailScreen(
                state = placeState,
                timeText = timeText,
                dayOfMonth = dayOfMonth,
                onLaunchApp = onLaunchApp,
                onOpenControls = onOpenControls,
                onToggleTorch = toggleTorch,
                onClose = { activePlace = null },
                statusDateCandidates = statusDateCandidates,
            )
        }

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
            } else if (layoutMode == HomeLayoutMode.FourPlaces) {
                PlacesAllAppsDrawer(
                    drawer = drawer,
                    apps = allApps,
                    timeText = timeText,
                    dayOfMonth = dayOfMonth,
                    onLaunchApp = onLaunchApp,
                    onToggleTorch = toggleTorch,
                    onOpenControls = onOpenControls,
                    onClose = { drawer.animateTo(0f) },
                    statusDateCandidates = statusDateCandidates,
                    torchOn = torchOn,
                    privateSpace = privateSpace,
                    onSetPrivateSpaceLocked = onSetPrivateSpaceLocked,
                )
            } else {
                AllAppsDrawer(
                    drawer = drawer,
                    apps = allApps,
                    listState = listState,
                    query = query,
                    onQuery = { query = it },
                    keyboardVisible = keyboardVisible,
                    onKeyboard = { keyboardVisible = it },
                    timeText = timeText,
                    dayOfMonth = dayOfMonth,
                    onLaunchApp = onLaunchApp,
                    onClose = { drawer.animateTo(0f) },
                    statusDateCandidates = statusDateCandidates,
                    onOpenControls = onOpenControls,
                    privateSpace = privateSpace,
                    onSetPrivateSpaceLocked = onSetPrivateSpaceLocked,
                )
            }
        }

        if (ledgerShown && ledgerSheet != null) {
            ledgerSheet(ledger) { ledger.animateTo(0f) }
        }

        if (recentsOpen) {
            RecentsOverlay(
                tasks = recentTasks,
                thumbnails = recentThumbnails,
                status = StatusLineState(
                    time = timeText,
                    date = statusDateCandidates.firstOrNull(),
                    shortDateCandidates = statusDateCandidates,
                ),
                dayOfMonth = dayOfMonth,
                supportsDarkText = supportsDarkText,
                onStatusClick = onOpenControls,
                onOpenTask = onOpenRecentTask,
                onDismissTask = onDismissRecentTask,
                onClearAll = onClearAllRecents,
                onClose = onCloseRecents,
            )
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
