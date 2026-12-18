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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.vibeos.ui.theme.VibeTheme
import kotlin.coroutines.cancellation.CancellationException
import org.vibeos.launcher.recents.RecentTaskEntry
import org.vibeos.launcher.recents.RecentsOverlay
import org.vibeos.rams.design.DrawerState

/**
 * Root layer coordinator for VibeOS v5 `RamsLauncher`:
 * - Base layer: v5 [HomeScreen] (categorised Home matching `Home.dc.html`).
 * - Upward sheet: v5 [AllAppsDrawer] opened by swiping up on Home or via `ACTION_ALL_APPS`,
 *   driven 1:1 by [DrawerState] with predictive back.
 * - Category layer: v5 [CommunicationScreen] opened by tapping `"Communication"` on Home.
 * - Downward gesture / top grabber: opens SystemUI notifications & quick settings panel
 *   ([onExpandNotifications]), or an optional [ledgerSheet] if supplied by tests.
 * - Recents layer: v5 [RecentsOverlay] coordinated with QuickStep / 3-button Overview.
 * - [homePresses]: incremented by [MainActivity.onNewIntent] on `CATEGORY_HOME`; immediately
 *   resets all open layers and transient drawer state back to Home.
 */
@Composable
fun LauncherRoot(
    allApps: List<InstalledApp>,
    homePresses: Int,
    allAppsTriggers: Int = 0,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onOpenHomeTarget: (HomeAppTarget, Rect?) -> Unit,
    onExpandNotifications: () -> Unit,
    onCallPerson: (CommunicationPerson) -> Unit = {},
    onMessagePerson: (CommunicationPerson) -> Unit = {},
    onOpenPerson: (CommunicationPerson) -> Unit = {},
    modifier: Modifier = Modifier,
    transparentHome: Boolean = false,
    timeOverride: String? = null,
    weatherOverride: HomeGlanceData? = null,
    calendarEventOverride: HomeGlanceData? = null,
    communicationTabsOverride: List<CommunicationTab>? = null,
    useLiveClock: Boolean = true,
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
    VibeTheme {
        val scope = rememberCoroutineScope()
        val view = LocalView.current
        val density = LocalDensity.current
        val flingPx = with(density) { 400.dp.toPx() }
        val shadeTriggerPx = with(density) { 48.dp.toPx() }
        val drawer = remember(scope, view, flingPx) { DrawerState(scope, view, flingPx) }
        val ledger = remember(scope, view, flingPx) { DrawerState(scope, view, flingPx) }
        val listState = rememberLazyListState()

        var layerState by remember { mutableStateOf(LauncherLayerState()) }
        var communicationOpen by rememberSaveable { mutableStateOf(false) }
        var query by rememberSaveable { mutableStateOf("") }
        var keyboardVisible by rememberSaveable { mutableStateOf(false) }
        var downwardPullPx by remember { mutableFloatStateOf(0f) }

        val drawerShown by remember { derivedStateOf { drawer.progress > 0f } }
        val ledgerShown by remember { derivedStateOf { ledger.progress > 0f } }

        // Keep LauncherLayerState in sync with live layers and report to observers.
        LaunchedEffect(drawerShown, ledgerShown, communicationOpen, query, keyboardVisible, recentsOpen) {
            val synced = layerState.copy(
                drawerOpen = drawerShown,
                ledgerOpen = ledgerShown,
                activePlaceName = if (communicationOpen) "Communication" else null,
                searchQuery = if (drawerShown) query else "",
                keyboardVisible = if (drawerShown) keyboardVisible else false,
                recentsOpen = recentsOpen,
            )
            layerState = synced
            onLayerStateChanged?.invoke(synced)
        }

        LaunchedEffect(recentsOpen) {
            if (recentsOpen) {
                communicationOpen = false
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
                communicationOpen = false
            }
        }

        LaunchedEffect(ledgerShown) {
            if (ledgerShown) {
                communicationOpen = false
            }
        }

        // Every HOME intent returns cleanly to Home, closing all open layers.
        LaunchedEffect(homePresses) {
            if (homePresses > 0) {
                communicationOpen = false
                layerState = layerState.resetToHome()
                query = ""
                keyboardVisible = false
                drawer.animateTo(0f)
                ledger.animateTo(0f)
                onLayerStateChanged?.invoke(layerState)
            }
        }

        // ACTION_ALL_APPS opens the All apps drawer.
        LaunchedEffect(allAppsTriggers) {
            if (allAppsTriggers > 0) {
                communicationOpen = false
                layerState = layerState.openDrawer()
                ledger.animateTo(0f)
                drawer.animateTo(1f)
            }
        }

        SheetBackHandler(state = drawer, enabled = drawerShown && !keyboardVisible)
        SheetBackHandler(state = ledger, enabled = ledgerShown)

        val liveNow = if (useLiveClock) rememberLiveClock() else null
        val liveEvent = if (useLiveClock && liveNow != null) rememberNextHomeEvent(liveNow) else null

        val clockText = timeOverride ?: liveNow?.let(::formatV5HomeClock) ?: "12:00"
        val calendarEvent = if (useLiveClock) liveEvent else calendarEventOverride

        val homeState = HomeUiState(
            clockText = clockText,
            weather = weatherOverride,
            calendarEvent = calendarEvent,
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
            // typography never bleeds behind task cards.
            if (!recentsOpen) {
                HomeScreen(
                    state = homeState,
                    onOpenTarget = onOpenHomeTarget,
                    onExpandNotifications = onExpandNotifications,
                    onLedger = openLedgerAction,
                    onOpenCommunication = { communicationOpen = true },
                    transparentBackground = transparentHome,
                    modifier = Modifier.draggable(
                        state = rememberDraggableState { deltaPx ->
                            when {
                                ledgerSheet != null && ledger.progress > 0f -> ledger.dragBy(-deltaPx)
                                drawer.progress > 0f -> drawer.dragBy(deltaPx)
                                ledgerSheet != null && deltaPx > 0f -> ledger.dragBy(-deltaPx)
                                deltaPx < 0f -> {
                                    downwardPullPx = 0f
                                    drawer.dragBy(deltaPx)
                                }
                                deltaPx > 0f -> {
                                    downwardPullPx += deltaPx
                                }
                            }
                        },
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity ->
                            when {
                                ledgerSheet != null && ledger.progress > 0f -> ledger.settle(-velocity)
                                drawer.progress > 0f -> drawer.settle(velocity)
                                downwardPullPx >= shadeTriggerPx || velocity > flingPx -> {
                                    onExpandNotifications()
                                }
                            }
                            downwardPullPx = 0f
                        },
                    ),
                )
            }

            if (communicationOpen) {
                val tabs = communicationTabsOverride ?: rememberCommunicationTabs()
                CommunicationScreen(
                    tabs = tabs,
                    onBack = { communicationOpen = false },
                    onCall = onCallPerson,
                    onMessage = onMessagePerson,
                    onOpenPerson = onOpenPerson,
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
                } else {
                    AllAppsDrawer(
                        drawer = drawer,
                        apps = allApps,
                        listState = listState,
                        query = query,
                        onQuery = { query = it },
                        keyboardVisible = keyboardVisible,
                        onKeyboard = { keyboardVisible = it },
                        onLaunchApp = onLaunchApp,
                        onClose = { drawer.animateTo(0f) },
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
                    onOpenTask = onOpenRecentTask,
                    onDismissTask = onDismissRecentTask,
                    onClearAll = onClearAllRecents,
                    onClose = onCloseRecents,
                    transparentScrim = transparentHome,
                )
            }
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
