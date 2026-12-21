/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Rect
import android.view.View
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.vibeos.ui.theme.VibeTheme
import kotlin.coroutines.cancellation.CancellationException
import org.vibeos.launcher.notifications.NotificationDotState
import org.vibeos.launcher.recents.RecentTaskEntry
import org.vibeos.launcher.recents.RecentsOverlay
import org.vibeos.launcher.search.ContactSearchResult
import org.vibeos.launcher.search.HomeSearchCatalog
import org.vibeos.launcher.search.HomeSearchScreen
import org.vibeos.launcher.search.SettingsSearchResult
import org.vibeos.launcher.search.rememberHomeSearchCatalog
import org.vibeos.launcher.widgets.WidgetPickerScreen
import org.vibeos.launcher.widgets.WidgetProviderItem
import org.vibeos.launcher.workspace.ActiveHomeDrag
import org.vibeos.launcher.workspace.ExternalDragBridge
import org.vibeos.launcher.workspace.FolderOverlay
import org.vibeos.launcher.workspace.HomeOptionsOverlay
import org.vibeos.launcher.workspace.WorkspaceGridEngine
import org.vibeos.launcher.workspace.WorkspaceHomeScreen
import org.vibeos.launcher.workspace.WorkspaceItem
import org.vibeos.launcher.workspace.WorkspaceState
import org.vibeos.rams.design.DrawerState

/**
 * Root layer coordinator for VibeOS v5.1 `RamsLauncher`:
 * - Base layer: free-placement multi-page [WorkspaceHomeScreen] with fixed bottom dock and
 *   floating bottom search bar.
 * - Upward sheet: v5 [AllAppsDrawer] opened by swiping up on Home or via `ACTION_ALL_APPS`,
 *   driven 1:1 by [DrawerState] with predictive back.
 * - Overlays: [FolderOverlay], [HomeOptionsOverlay] (`Widgets` / `Wallpaper`),
 *   [WidgetPickerScreen], [HomeSearchScreen] (apps, contacts, settings), and [RecentsOverlay].
 * - Downward gesture anywhere on Home: opens SystemUI's Notifications shade
 *   ([onExpandNotifications] -> `StatusBarManager.expandNotificationsPanel()`).
 * - [homePresses]: incremented by [MainActivity.onNewIntent] on `CATEGORY_HOME`; immediately
 *   resets all open layers and transient state back to Home.
 */
@Composable
fun LauncherRoot(
    allApps: List<InstalledApp>,
    homePresses: Int,
    allAppsTriggers: Int = 0,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onExpandNotifications: () -> Unit,
    modifier: Modifier = Modifier,
    workspace: WorkspaceState? = null,
    notificationDots: NotificationDotState = NotificationDotState(),
    onLaunchWorkspaceApp: (WorkspaceItem.App, Rect?) -> Unit = { _, _ -> },
    onOpenAppInfo: (WorkspaceItem.App) -> Unit = {},
    canUninstall: (WorkspaceItem.App) -> Boolean = { false },
    onUninstallApp: (WorkspaceItem.App) -> Unit = {},
    onMoveItem: (
        itemId: Long,
        targetContainer: Int,
        targetScreen: Int,
        targetX: Int,
        targetY: Int,
        allowFolderMerge: Boolean,
    ) -> Unit = { _, _, _, _, _, _ -> },
    onRemoveItem: (Long) -> Unit = {},
    onRenameFolder: (Long, String) -> Unit = { _, _ -> },
    onRemoveFromFolder: (Long, Long) -> Unit = { _, _ -> },
    onDropDrawerApp: (
        app: InstalledApp,
        targetContainer: Int,
        targetScreen: Int,
        targetX: Int,
        targetY: Int,
        allowFolderMerge: Boolean,
    ) -> Unit = { _, _, _, _, _, _ -> },
    onResizeWidget: (widgetId: Long, cellX: Int, cellY: Int, spanX: Int, spanY: Int) -> Unit = { _, _, _, _, _ -> },
    widgetProvidersProvider: () -> List<WidgetProviderItem> = { emptyList() },
    onSelectWidgetToAdd: (WidgetProviderItem, Int) -> Unit = { _, _ -> },
    onOpenWallpaper: () -> Unit = {},
    onCallContact: (ContactSearchResult) -> Unit = {},
    onMessageContact: (ContactSearchResult) -> Unit = {},
    onOpenContact: (ContactSearchResult) -> Unit = {},
    onOpenSetting: (SettingsSearchResult) -> Unit = {},
    searchCatalogOverride: HomeSearchCatalog? = null,
    widgetViewFactory: ((appWidgetId: Int, provider: ComponentName, widthDp: Int, heightDp: Int) -> View?)? = null,
    onUpdateWidgetViewSize: ((View, Int, Int) -> Unit)? = null,
    transparentHome: Boolean = false,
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
) {
    VibeTheme {
        val scope = rememberCoroutineScope()
        val view = LocalView.current
        val density = LocalDensity.current
        val flingPx = with(density) { 400.dp.toPx() }
        val shadeTriggerPx = with(density) { 48.dp.toPx() }
        val drawer = remember(scope, view, flingPx) { DrawerState(scope, view, flingPx) }
        val listState = rememberLazyListState()

        val fallbackWorkspace = remember(allApps) {
            WorkspaceGridEngine.seedDefaultWorkspace(allApps.map { it.toSpec() })
        }
        val activeWorkspace = workspace ?: fallbackWorkspace

        var layerState by remember { mutableStateOf(LauncherLayerState()) }
        var searchOpen by rememberSaveable { mutableStateOf(false) }
        var widgetPickerOpen by rememberSaveable { mutableStateOf(false) }
        var homeOptionsOpen by rememberSaveable { mutableStateOf(false) }
        var openFolderId by rememberSaveable { mutableStateOf<Long?>(null) }
        var resizingWidgetId by rememberSaveable { mutableStateOf<Long?>(null) }
        var currentPage by rememberSaveable { mutableIntStateOf(0) }
        var pendingDrawerApp by remember { mutableStateOf<InstalledApp?>(null) }
        var externalDrag by remember { mutableStateOf<ActiveHomeDrag?>(null) }
        var drawerDraggingToHome by remember { mutableStateOf(false) }
        val externalDragBridge = remember { ExternalDragBridge() }
        var widgetProviders by remember { mutableStateOf<List<WidgetProviderItem>>(emptyList()) }
        var query by rememberSaveable { mutableStateOf("") }
        var keyboardVisible by rememberSaveable { mutableStateOf(false) }
        var downwardPullPx by remember { mutableFloatStateOf(0f) }
        var shadeTriggeredInDrag by remember { mutableStateOf(false) }

        val drawerShown by remember { derivedStateOf { drawer.progress > 0f } }

        // Close open folder automatically if it was dissolved or removed.
        val openFolder = remember(activeWorkspace, openFolderId) {
            openFolderId?.let { id -> activeWorkspace.findItem(id) as? WorkspaceItem.Folder }
        }
        LaunchedEffect(openFolderId, openFolder) {
            if (openFolderId != null && openFolder == null) {
                openFolderId = null
            }
        }

        // Sync LauncherLayerState with live layers and report to observers.
        LaunchedEffect(
            drawerShown,
            searchOpen,
            widgetPickerOpen,
            homeOptionsOpen,
            openFolderId,
            query,
            keyboardVisible,
            recentsOpen,
        ) {
            val synced = layerState.copy(
                drawerOpen = drawerShown,
                searchOpen = searchOpen,
                widgetPickerOpen = widgetPickerOpen,
                homeOptionsOpen = homeOptionsOpen,
                openFolderId = openFolderId,
                activePlaceName = null,
                searchQuery = if (drawerShown) query else "",
                keyboardVisible = if (drawerShown) keyboardVisible else false,
                recentsOpen = recentsOpen,
            )
            layerState = synced
            onLayerStateChanged?.invoke(synced)
        }

        LaunchedEffect(recentsOpen) {
            if (recentsOpen) {
                searchOpen = false
                widgetPickerOpen = false
                homeOptionsOpen = false
                openFolderId = null
                resizingWidgetId = null
                pendingDrawerApp = null
                drawer.animateTo(0f)
            }
        }

        LaunchedEffect(drawerShown) {
            if (!drawerShown) {
                query = ""
                keyboardVisible = false
                listState.scrollToItem(0)
            } else {
                searchOpen = false
                widgetPickerOpen = false
                homeOptionsOpen = false
                openFolderId = null
                resizingWidgetId = null
            }
        }

        // Every HOME intent returns cleanly to Home, closing all open layers.
        LaunchedEffect(homePresses) {
            if (homePresses > 0) {
                searchOpen = false
                widgetPickerOpen = false
                homeOptionsOpen = false
                openFolderId = null
                resizingWidgetId = null
                pendingDrawerApp = null
                externalDrag = null
                layerState = layerState.resetToHome()
                query = ""
                keyboardVisible = false
                drawer.animateTo(0f)
                onLayerStateChanged?.invoke(layerState)
            }
        }

        // ACTION_ALL_APPS opens the All apps drawer.
        LaunchedEffect(allAppsTriggers) {
            if (allAppsTriggers > 0) {
                searchOpen = false
                widgetPickerOpen = false
                homeOptionsOpen = false
                openFolderId = null
                resizingWidgetId = null
                layerState = layerState.openDrawer()
                drawer.animateTo(1f)
            }
        }

        SheetBackHandler(state = drawer, enabled = drawerShown && !keyboardVisible)

        val noModalOpen = !searchOpen && !widgetPickerOpen && !homeOptionsOpen &&
            openFolder == null && resizingWidgetId == null
        val homeCoveredByOpaqueSheet = searchOpen ||
            widgetPickerOpen ||
            (drawer.progress >= 0.99f && !drawerDraggingToHome)

        Box(
            modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    val heightPx = size.height.toFloat().coerceAtLeast(1f)
                    drawer.travelPx = heightPx
                }
                // The drag layer, as Launcher3's DragLayer: once a drawer app's long-press starts
                // a drag (onAllAppsItemLongClick -> beginDragShared), BaseDragLayer.
                // onInterceptTouchEvent hands every later touch to the DragController's DragDriver.
                // Here the Initial pass sees the touch before anything below it and consumes it, so
                // the drawer row that started the drag stops, and it may leave the screen when the
                // drawer resets. Like DragDriver, it follows the primary pointer: a move moves the
                // drag (ACTION_MOVE), a lift drops it (ACTION_UP), and a lift Compose has already
                // consumed, its synthetic cancel (as in waitForUpOrCancellation), cancels it
                // (ACTION_CANCEL).
                .pointerInput(externalDragBridge) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (!drawerDraggingToHome) continue
                            val change = event.changes.firstOrNull() ?: continue
                            val delta = change.position - change.previousPosition
                            if (change.changedToUpIgnoreConsumed()) {
                                val cancelled = change.isConsumed
                                change.consume()
                                drawerDraggingToHome = false
                                if (cancelled) {
                                    externalDragBridge.cancel()
                                } else {
                                    if (delta != Offset.Zero) externalDragBridge.moveBy(delta)
                                    externalDragBridge.end()
                                }
                            } else if (change.pressed) {
                                change.consume()
                                if (delta != Offset.Zero) externalDragBridge.moveBy(delta)
                            }
                        }
                    }
                },
        ) {
            if (!recentsOpen) {
                WorkspaceHomeScreen(
                    workspace = activeWorkspace,
                    onLaunchApp = onLaunchWorkspaceApp,
                    onOpenFolder = { folder -> openFolderId = folder.id },
                    onOpenAppInfo = onOpenAppInfo,
                    canUninstall = canUninstall,
                    onUninstallApp = onUninstallApp,
                    onMoveItem = onMoveItem,
                    onRemoveItem = onRemoveItem,
                    onResizeWidget = onResizeWidget,
                    onOpenHomeOptions = { homeOptionsOpen = true },
                    onOpenSearch = { searchOpen = true },
                    notificationDots = notificationDots,
                    transparentBackground = transparentHome,
                    pendingDrawerApp = pendingDrawerApp,
                    onDropDrawerApp = { app, container, screen, x, y, merge ->
                        onDropDrawerApp(app, container, screen, x, y, merge)
                        pendingDrawerApp = null
                    },
                    onCancelDrawerApp = { pendingDrawerApp = null },
                    externalDrag = externalDrag,
                    onClearExternalDrag = {
                        externalDrag = null
                        drawerDraggingToHome = false
                    },
                    externalDragBridge = externalDragBridge,
                    onExternalDragUnplaced = { unplacedApp ->
                        pendingDrawerApp = unplacedApp
                    },
                    initialPage = currentPage,
                    onCurrentPageChanged = { currentPage = it },
                    resizingWidgetId = resizingWidgetId,
                    onResizingWidgetChanged = { resizingWidgetId = it },
                    widgetViewFactory = widgetViewFactory,
                    onUpdateWidgetViewSize = onUpdateWidgetViewSize,
                    modifier = Modifier
                        .then(if (homeCoveredByOpaqueSheet) Modifier.clearAndSetSemantics {} else Modifier)
                        .draggable(
                            enabled = noModalOpen && externalDrag == null,
                            state = rememberDraggableState { deltaPx ->
                                when {
                                    drawer.progress > 0f -> drawer.dragBy(deltaPx)
                                    deltaPx < 0f -> {
                                        downwardPullPx = 0f
                                        drawer.dragBy(deltaPx)
                                    }
                                    deltaPx > 0f -> {
                                        downwardPullPx += deltaPx
                                        if (!shadeTriggeredInDrag && downwardPullPx >= shadeTriggerPx) {
                                            shadeTriggeredInDrag = true
                                            onExpandNotifications()
                                        }
                                    }
                                }
                            },
                            orientation = Orientation.Vertical,
                            onDragStopped = { velocity ->
                                when {
                                    drawer.progress > 0f -> drawer.settle(velocity)
                                    !shadeTriggeredInDrag &&
                                        (downwardPullPx >= shadeTriggerPx || velocity > flingPx) -> {
                                        onExpandNotifications()
                                    }
                                }
                                downwardPullPx = 0f
                                shadeTriggeredInDrag = false
                            },
                        ),
                )
            }

            if (openFolder != null) {
                FolderOverlay(
                    folder = openFolder,
                    onLaunchApp = onLaunchWorkspaceApp,
                    onRenameFolder = onRenameFolder,
                    onStartDragFromFolder = { folder, app ->
                        openFolderId = null
                        // Remove app from folder onto workspace first or begin placement; moving out of folder
                        // onto the current page lets the user immediately position or drop it anywhere.
                        onMoveItem(
                            app.id,
                            org.vibeos.launcher.workspace.WorkspaceConstants.CONTAINER_DESKTOP,
                            currentPage,
                            folder.cellX,
                            folder.cellY,
                            false,
                        )
                    },
                    onRemoveFromFolder = onRemoveFromFolder,
                    onDismiss = { openFolderId = null },
                    notificationDots = notificationDots,
                )
            }

            if (homeOptionsOpen) {
                HomeOptionsOverlay(
                    onOpenWidgets = {
                        widgetProviders = widgetProvidersProvider()
                        widgetPickerOpen = true
                    },
                    onOpenWallpaper = onOpenWallpaper,
                    onDismiss = { homeOptionsOpen = false },
                )
            }

            if (widgetPickerOpen) {
                WidgetPickerScreen(
                    providers = widgetProviders,
                    onSelectWidget = { provider ->
                        widgetPickerOpen = false
                        onSelectWidgetToAdd(provider, currentPage)
                    },
                    onClose = { widgetPickerOpen = false },
                )
            }

            if (searchOpen) {
                val catalog = searchCatalogOverride ?: rememberHomeSearchCatalog()
                HomeSearchScreen(
                    apps = allApps,
                    contacts = catalog.contacts,
                    settingsPages = catalog.settings,
                    onLaunchApp = { app, bounds ->
                        searchOpen = false
                        onLaunchApp(app, bounds)
                    },
                    onCallContact = { contact ->
                        searchOpen = false
                        onCallContact(contact)
                    },
                    onMessageContact = { contact ->
                        searchOpen = false
                        onMessageContact(contact)
                    },
                    onOpenContact = { contact ->
                        searchOpen = false
                        onOpenContact(contact)
                    },
                    onOpenSetting = { page ->
                        searchOpen = false
                        onOpenSetting(page)
                    },
                    onClose = { searchOpen = false },
                    notificationDots = notificationDots,
                )
            }

            if (drawerShown || drawerDraggingToHome) {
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
                        notificationDots = notificationDots,
                        privateSpace = privateSpace,
                        onSetPrivateSpaceLocked = onSetPrivateSpaceLocked,
                        hiddenDuringDragToHome = drawerDraggingToHome,
                        // The row only starts the drag; the drag layer above owns it to the drop.
                        onStartDragToHome = { app, startPos ->
                            drawerDraggingToHome = true
                            drawer.animateTo(0f)
                            externalDragBridge.start(app, startPos)
                        },
                    )
                }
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
