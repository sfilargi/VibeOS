/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.workspace

import org.vibeos.launcher.ThemedIcon
import org.vibeos.launcher.rememberThemedIconForSerial
import android.content.ComponentName
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.FloatingSearchPill
import com.vibeos.ui.components.HaloSize
import com.vibeos.ui.components.LocalFloatingOverlay
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.dashedCircleOutline
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTopExtraInsets
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.vibeos.launcher.InstalledApp
import org.vibeos.launcher.TileBoundsHolder
import org.vibeos.launcher.notifications.NotificationDotOverlay
import org.vibeos.launcher.notifications.NotificationDotState
import org.vibeos.launcher.resolveVibeIcon
import org.vibeos.launcher.widgets.AppWidgetResizeOverlay

/** Active drag session on [WorkspaceHomeScreen], matching Launcher3 `DragController` state. */
data class ActiveHomeDrag(
    val item: WorkspaceItem,
    val pointerInRoot: Offset,
    val isExternalFromDrawer: Boolean = false,
    val externalApp: InstalledApp? = null,
    val hoverTarget: DragHoverTarget? = null,
)

/** Bridge allowing [org.vibeos.launcher.AllAppsDrawer] to drive a live drag directly on [WorkspaceHomeScreen]. */
class ExternalDragBridge {
    internal var onStart: ((InstalledApp, Offset) -> Unit)? = null
    internal var onDelta: ((Offset) -> Unit)? = null
    internal var onEnd: (() -> Unit)? = null
    internal var onCancel: (() -> Unit)? = null

    fun start(app: InstalledApp, pointerInRoot: Offset) {
        onStart?.invoke(app, pointerInRoot)
    }

    fun moveBy(delta: Offset) {
        onDelta?.invoke(delta)
    }

    fun end() {
        onEnd?.invoke()
    }

    fun cancel() {
        onCancel?.invoke()
    }
}

/** Live target currently under the dragged item's finger. */
sealed class DragHoverTarget {
    data object Remove : DragHoverTarget()
    data object AppInfo : DragHoverTarget()
    /** Launcher3 `SecondaryDropTarget` (UNINSTALL): only for apps the user may uninstall. */
    data object Uninstall : DragHoverTarget()
    data object Resize : DragHoverTarget()
    data class DockSlot(val slot: Int, val mergeFolder: Boolean) : DragHoverTarget()
    data class DesktopCell(
        val screen: Int,
        val cellX: Int,
        val cellY: Int,
        val mergeFolder: Boolean,
    ) : DragHoverTarget()
}

/**
 * VibeOS v5 free-placement Home screen with multi-page workspace grid, fixed bottom dock
 * (`BottomFloating` look), floating bottom search pill (`FloatingSearchPill`), drag-and-drop
 * (`Remove` / `Uninstall` / `App info` / `Resize`), folders, and Android AppWidgets.
 *
 * Behaviour ported from AOSP Launcher3 (`Workspace.java`, `CellLayout.java`,
 * `LauncherDragController.java`, `DeleteDropTarget.java`, `SecondaryDropTarget.java`,
 * `OptionsPopupView.java`, `AppWidgetResizeFrame.kt`).
 */
@Composable
fun WorkspaceHomeScreen(
    workspace: WorkspaceState,
    onLaunchApp: (WorkspaceItem.App, Rect?) -> Unit,
    onOpenFolder: (WorkspaceItem.Folder) -> Unit,
    onOpenAppInfo: (WorkspaceItem.App) -> Unit,
    /**
     * Whether [onUninstallApp] may be offered for this app: Launcher3
     * `SecondaryDropTarget.supportsDrop` (not a system app, uninstall not restricted for the user).
     */
    canUninstall: (WorkspaceItem.App) -> Boolean = { false },
    /** Starts the platform uninstall confirmation (Launcher3 `SecondaryDropTarget.performUninstall`). */
    onUninstallApp: (WorkspaceItem.App) -> Unit = {},
    onMoveItem: (
        itemId: Long,
        targetContainer: Int,
        targetScreen: Int,
        targetX: Int,
        targetY: Int,
        allowFolderMerge: Boolean,
    ) -> Unit,
    onRemoveItem: (Long) -> Unit,
    onResizeWidget: (widgetId: Long, cellX: Int, cellY: Int, spanX: Int, spanY: Int) -> Unit,
    onOpenHomeOptions: () -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
    notificationDots: NotificationDotState = NotificationDotState(),
    transparentBackground: Boolean = false,
    pendingDrawerApp: InstalledApp? = null,
    onDropDrawerApp: (
        app: InstalledApp,
        targetContainer: Int,
        targetScreen: Int,
        targetX: Int,
        targetY: Int,
        allowFolderMerge: Boolean,
    ) -> Unit = { _, _, _, _, _, _ -> },
    onCancelDrawerApp: () -> Unit = {},
    externalDrag: ActiveHomeDrag? = null,
    onClearExternalDrag: () -> Unit = {},
    externalDragBridge: ExternalDragBridge? = null,
    onExternalDragUnplaced: (InstalledApp) -> Unit = {},
    initialPage: Int = 0,
    onCurrentPageChanged: (Int) -> Unit = {},
    resizingWidgetId: Long? = null,
    onResizingWidgetChanged: (Long?) -> Unit = {},
    widgetViewFactory: ((appWidgetId: Int, provider: ComponentName, widthDp: Int, heightDp: Int) -> View?)? = null,
    onUpdateWidgetViewSize: ((View, Int, Int) -> Unit)? = null,
) {
    val colors = VibeTheme.colors
    val margin = VibeTheme.dimens.pageMargin
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val bgColor = if (transparentBackground) Color.Transparent else colors.background

    var activeDrag by remember { mutableStateOf<ActiveHomeDrag?>(externalDrag) }
    LaunchedEffect(externalDrag) {
        if (externalDrag != null) {
            activeDrag = externalDrag
        }
    }

    var rootBounds by remember { mutableStateOf(ComposeRect.Zero) }
    var gridBounds by remember { mutableStateOf(ComposeRect.Zero) }
    var dockBounds by remember { mutableStateOf(ComposeRect.Zero) }
    var removeBounds by remember { mutableStateOf(ComposeRect.Zero) }
    var appInfoBounds by remember { mutableStateOf(ComposeRect.Zero) }
    var uninstallBounds by remember { mutableStateOf(ComposeRect.Zero) }
    var resizeBounds by remember { mutableStateOf(ComposeRect.Zero) }

    val draggingNow = activeDrag != null
    val basePageCount = workspace.pageCount
    val currentPageHasItems = workspace.desktopItems(basePageCount - 1).isNotEmpty()
    val pagerPageCount = if (draggingNow && currentPageHasItems) basePageCount + 1 else basePageCount
    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, (pagerPageCount - 1).coerceAtLeast(0)),
        pageCount = { pagerPageCount },
    )

    LaunchedEffect(pagerState.currentPage) {
        onCurrentPageChanged(pagerState.currentPage)
    }

    // Edge-hover page flip during drag (Launcher3 Workspace spring-loaded page switch).
    val edgeThresholdPx = with(density) { 40.dp.toPx() }
    val dragPointerX = activeDrag?.pointerInRoot?.x
    LaunchedEffect(draggingNow, dragPointerX, pagerState.currentPage, pagerPageCount) {
        if (!draggingNow || dragPointerX == null || rootBounds.width <= 0f) return@LaunchedEffect
        val nearLeft = dragPointerX < rootBounds.left + edgeThresholdPx && pagerState.currentPage > 0
        val nearRight = dragPointerX > rootBounds.right - edgeThresholdPx && pagerState.currentPage < pagerPageCount - 1
        if (nearLeft || nearRight) {
            delay(550L)
            val target = if (nearRight) pagerState.currentPage + 1 else pagerState.currentPage - 1
            if (target in 0 until pagerPageCount) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                pagerState.animateScrollToPage(target)
            }
        }
    }

    fun resolveHoverTarget(drag: ActiveHomeDrag, pointer: Offset): DragHoverTarget? {
        if (removeBounds != ComposeRect.Zero && removeBounds.contains(pointer)) {
            return DragHoverTarget.Remove
        }
        if (drag.item is WorkspaceItem.App &&
            uninstallBounds != ComposeRect.Zero &&
            uninstallBounds.contains(pointer) &&
            canUninstall(drag.item)
        ) {
            return DragHoverTarget.Uninstall
        }
        if (drag.item is WorkspaceItem.App &&
            !drag.isExternalFromDrawer &&
            appInfoBounds != ComposeRect.Zero &&
            appInfoBounds.contains(pointer)
        ) {
            return DragHoverTarget.AppInfo
        }
        if (drag.item is WorkspaceItem.Widget &&
            resizeBounds != ComposeRect.Zero &&
            resizeBounds.contains(pointer)
        ) {
            return DragHoverTarget.Resize
        }
        if (drag.item !is WorkspaceItem.Widget && dockBounds != ComposeRect.Zero && dockBounds.contains(pointer)) {
            val slotWidth = (dockBounds.width / workspace.dockSlots.coerceAtLeast(1)).coerceAtLeast(1f)
            val rawSlot = ((pointer.x - dockBounds.left) / slotWidth).toInt().coerceIn(0, workspace.dockSlots - 1)
            val slotCenterX = dockBounds.left + (rawSlot + 0.5f) * slotWidth
            val inCenter = abs(pointer.x - slotCenterX) <= slotWidth * 0.28f
            val occupant = workspace.dockItems().firstOrNull { it.cellX == rawSlot && it.id != drag.item.id }
            val merge = inCenter && drag.item is WorkspaceItem.App &&
                (occupant is WorkspaceItem.App || occupant is WorkspaceItem.Folder)
            return DragHoverTarget.DockSlot(rawSlot, mergeFolder = merge)
        }
        if (gridBounds != ComposeRect.Zero && gridBounds.contains(pointer)) {
            val cellW = (gridBounds.width / workspace.columns.coerceAtLeast(1)).coerceAtLeast(1f)
            val cellH = (gridBounds.height / workspace.rows.coerceAtLeast(1)).coerceAtLeast(1f)
            val cellX = ((pointer.x - gridBounds.left) / cellW).toInt()
                .coerceIn(0, workspace.columns - drag.item.spanX)
            val cellY = ((pointer.y - gridBounds.top) / cellH).toInt()
                .coerceIn(0, workspace.rows - drag.item.spanY)
            val cellCenterX = gridBounds.left + (cellX + 0.5f) * cellW
            val cellCenterY = gridBounds.top + (cellY + 0.5f) * cellH
            val inCenter = abs(pointer.x - cellCenterX) <= cellW * 0.28f &&
                abs(pointer.y - cellCenterY) <= cellH * 0.28f
            val page = pagerState.currentPage
            val occupant = workspace.desktopItems(page).firstOrNull { item ->
                item.id != drag.item.id &&
                    cellX >= item.cellX && cellX < item.cellX + item.spanX &&
                    cellY >= item.cellY && cellY < item.cellY + item.spanY
            }
            val merge = inCenter && drag.item is WorkspaceItem.App &&
                (occupant is WorkspaceItem.App || occupant is WorkspaceItem.Folder)
            return DragHoverTarget.DesktopCell(page, cellX, cellY, mergeFolder = merge)
        }
        return null
    }

    fun finishDrag(drag: ActiveHomeDrag) {
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        when (val target = drag.hoverTarget) {
            is DragHoverTarget.Remove -> {
                if (drag.isExternalFromDrawer) {
                    onCancelDrawerApp()
                } else {
                    onRemoveItem(drag.item.id)
                }
            }
            is DragHoverTarget.Uninstall -> {
                // Launcher3 SecondaryDropTarget: the item stays where it was; the platform
                // confirmation decides, and WorkspaceRepository prunes the package once removed.
                if (drag.isExternalFromDrawer) onCancelDrawerApp()
                if (drag.item is WorkspaceItem.App) {
                    onUninstallApp(drag.item)
                }
            }
            is DragHoverTarget.AppInfo -> {
                if (drag.item is WorkspaceItem.App) {
                    onOpenAppInfo(drag.item)
                }
            }
            is DragHoverTarget.Resize -> {
                if (drag.item is WorkspaceItem.Widget) {
                    onResizingWidgetChanged(drag.item.id)
                }
            }
            is DragHoverTarget.DockSlot -> {
                if (drag.isExternalFromDrawer && drag.externalApp != null) {
                    onDropDrawerApp(
                        drag.externalApp,
                        WorkspaceConstants.CONTAINER_HOTSEAT,
                        target.slot,
                        target.slot,
                        0,
                        target.mergeFolder,
                    )
                } else {
                    onMoveItem(
                        drag.item.id,
                        WorkspaceConstants.CONTAINER_HOTSEAT,
                        target.slot,
                        target.slot,
                        0,
                        target.mergeFolder,
                    )
                }
            }
            is DragHoverTarget.DesktopCell -> {
                if (drag.isExternalFromDrawer && drag.externalApp != null) {
                    onDropDrawerApp(
                        drag.externalApp,
                        WorkspaceConstants.CONTAINER_DESKTOP,
                        target.screen,
                        target.cellX,
                        target.cellY,
                        target.mergeFolder,
                    )
                } else {
                    onMoveItem(
                        drag.item.id,
                        WorkspaceConstants.CONTAINER_DESKTOP,
                        target.screen,
                        target.cellX,
                        target.cellY,
                        target.mergeFolder,
                    )
                }
            }
            null -> {
                if (drag.isExternalFromDrawer && drag.externalApp != null) {
                    onExternalDragUnplaced(drag.externalApp)
                }
            }
        }
        activeDrag = null
        onClearExternalDrag()
    }

    // Bind ExternalDragBridge so AllAppsDrawer long-press drags reuse Home's exact hit-testing.
    LaunchedEffect(externalDragBridge, workspace, pagerState.currentPage) {
        if (externalDragBridge == null) return@LaunchedEffect
        externalDragBridge.onStart = { app, pointer ->
            val tempItem = WorkspaceItem.App(
                id = -1L,
                container = WorkspaceConstants.CONTAINER_DESKTOP,
                screen = pagerState.currentPage,
                cellX = 0,
                cellY = 0,
                packageName = app.packageName,
                className = app.className,
                userSerialNumber = app.userSerialNumber,
                title = app.label,
            )
            val started = ActiveHomeDrag(
                item = tempItem,
                pointerInRoot = pointer,
                isExternalFromDrawer = true,
                externalApp = app,
            )
            activeDrag = started.copy(hoverTarget = resolveHoverTarget(started, pointer))
        }
        externalDragBridge.onDelta = { delta ->
            activeDrag?.let { current ->
                val nextPointer = current.pointerInRoot + delta
                activeDrag = current.copy(
                    pointerInRoot = nextPointer,
                    hoverTarget = resolveHoverTarget(current, nextPointer),
                )
            }
        }
        externalDragBridge.onEnd = {
            activeDrag?.let(::finishDrag)
        }
        externalDragBridge.onCancel = {
            activeDrag = null
            onClearExternalDrag()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .onGloballyPositioned { coords -> rootBounds = coords.boundsInRoot() },
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // No top grabber (owner, 2026-12-19): it sat on the front-camera hole, and pulling
            // down anywhere on Home opens notifications.
            Spacer(
                Modifier
                    .windowInsetsPadding(vibeTopExtraInsets())
                    .height(VibeTheme.dimens.headerHeight - 8.dp),
            )

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !draggingNow && resizingWidgetId == null,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = margin)
                    .onGloballyPositioned { coords -> gridBounds = coords.boundsInRoot() },
            ) { page ->
                WorkspaceGridPage(
                    page = page,
                    items = workspace.desktopItems(page),
                    columns = workspace.columns,
                    rows = workspace.rows,
                    activeDrag = activeDrag,
                    pendingDrawerApp = pendingDrawerApp,
                    notificationDots = notificationDots,
                    onTapEmpty = { cellX, cellY ->
                        if (pendingDrawerApp != null) {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            onDropDrawerApp(
                                pendingDrawerApp,
                                WorkspaceConstants.CONTAINER_DESKTOP,
                                page,
                                cellX,
                                cellY,
                                false,
                            )
                        }
                    },
                    onLongPressEmpty = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        onOpenHomeOptions()
                    },
                    onLaunchApp = { app, bounds ->
                        if (pendingDrawerApp != null) {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            onDropDrawerApp(
                                pendingDrawerApp,
                                WorkspaceConstants.CONTAINER_DESKTOP,
                                page,
                                app.cellX,
                                app.cellY,
                                true,
                            )
                        } else {
                            onLaunchApp(app, bounds)
                        }
                    },
                    onOpenFolder = { folder ->
                        if (pendingDrawerApp != null) {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            onDropDrawerApp(
                                pendingDrawerApp,
                                WorkspaceConstants.CONTAINER_DESKTOP,
                                page,
                                folder.cellX,
                                folder.cellY,
                                true,
                            )
                        } else {
                            onOpenFolder(folder)
                        }
                    },
                    onStartDrag = { item, pointer ->
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        val started = ActiveHomeDrag(item = item, pointerInRoot = pointer)
                        activeDrag = started.copy(hoverTarget = resolveHoverTarget(started, pointer))
                    },
                    onDragDelta = { delta ->
                        activeDrag?.let { current ->
                            val nextPointer = current.pointerInRoot + delta
                            activeDrag = current.copy(
                                pointerInRoot = nextPointer,
                                hoverTarget = resolveHoverTarget(current, nextPointer),
                            )
                        }
                    },
                    onDragEnd = { activeDrag?.let(::finishDrag) },
                    onDragCancel = {
                        activeDrag = null
                        onClearExternalDrag()
                    },
                    onTapWidgetResize = { widget -> onResizingWidgetChanged(widget.id) },
                    widgetViewFactory = widgetViewFactory,
                    onUpdateWidgetViewSize = onUpdateWidgetViewSize,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (pagerPageCount > 1) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(pagerPageCount) { idx ->
                            val selected = idx == pagerState.currentPage
                            Box(
                                modifier = Modifier
                                    .size(if (selected) 7.dp else 5.dp)
                                    .background(
                                        color = if (selected) {
                                            colors.content
                                        } else {
                                            colors.content.copy(alpha = VibeAlpha.Line)
                                        },
                                        shape = CircleShape,
                                    )
                                    .vibeClickable(
                                        onClick = { scope.launch { pagerState.animateScrollToPage(idx) } },
                                        label = "Home page ${idx + 1}",
                                    ),
                            )
                        }
                    }
                }
            }

            HomeDockRow(
                dockItems = workspace.dockItems(),
                dockSlots = workspace.dockSlots,
                activeDrag = activeDrag,
                pendingDrawerApp = pendingDrawerApp,
                notificationDots = notificationDots,
                onTapSlot = { slot, occupant, bounds ->
                    if (pendingDrawerApp != null) {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onDropDrawerApp(
                            pendingDrawerApp,
                            WorkspaceConstants.CONTAINER_HOTSEAT,
                            slot,
                            slot,
                            0,
                            occupant != null,
                        )
                    } else {
                        when (occupant) {
                            is WorkspaceItem.App -> onLaunchApp(occupant, bounds)
                            is WorkspaceItem.Folder -> onOpenFolder(occupant)
                            else -> Unit
                        }
                    }
                },
                onStartDrag = { item, pointer ->
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    val started = ActiveHomeDrag(item = item, pointerInRoot = pointer)
                    activeDrag = started.copy(hoverTarget = resolveHoverTarget(started, pointer))
                },
                onDragDelta = { delta ->
                    activeDrag?.let { current ->
                        val nextPointer = current.pointerInRoot + delta
                        activeDrag = current.copy(
                            pointerInRoot = nextPointer,
                            hoverTarget = resolveHoverTarget(current, nextPointer),
                        )
                    }
                },
                onDragEnd = { activeDrag?.let(::finishDrag) },
                onDragCancel = {
                    activeDrag = null
                    onClearExternalDrag()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = margin)
                    .padding(top = 8.dp, bottom = 16.dp)
                    .onGloballyPositioned { coords -> dockBounds = coords.boundsInRoot() },
            )

            Spacer(Modifier.height(48.dp + VibeTheme.dimens.floatingBottom))
        }

        BottomFloating(bottom = VibeTheme.dimens.floatingBottom) {
            // Nothing scrolls under the home search bar and the dock sits 16 dp above it: the
            // small halo keeps the dock icons' lower edge at full brightness (owner, 2026-12-19).
            FloatingSearchPill(
                haloBlur = HaloSize.Small.blur,
                haloSpread = HaloSize.Small.spread,
                onClick = onOpenSearch,
                role = Role.Button,
                contentDescription = "Search apps, contacts, settings",
            ) {
                VibeIcon(
                    icon = VibeIcons.Search,
                    size = 18.dp,
                    tint = colors.content.copy(alpha = VibeAlpha.Muted),
                )
                VibeTextLine(
                    text = "Search",
                    style = VibeTheme.type.label,
                    alpha = VibeAlpha.Placeholder,
                )
            }
        }

        if (pendingDrawerApp != null && activeDrag == null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(vibeTopExtraInsets())
                    .padding(top = VibeTheme.dimens.headerTop, start = margin, end = margin),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillButton(
                    text = "Tap a spot to place ${pendingDrawerApp.label}",
                    onClick = null,
                    height = 44.dp,
                    floating = true,
                    contentPadding = PaddingValues(horizontal = 18.dp),
                )
                PillButton(
                    text = "Cancel",
                    onClick = onCancelDrawerApp,
                    height = 44.dp,
                    floating = true,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                )
            }
        }

        activeDrag?.let { drag ->
            HomeDropTargetsBar(
                drag = drag,
                onRemoveBounds = { removeBounds = it },
                onAppInfoBounds = { appInfoBounds = it },
                onUninstallBounds = { uninstallBounds = it },
                onResizeBounds = { resizeBounds = it },
                showUninstall = (drag.item as? WorkspaceItem.App)?.let(canUninstall) == true,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(vibeTopExtraInsets())
                    .padding(top = VibeTheme.dimens.headerTop, start = margin, end = margin),
            )

            DragPreviewGhost(
                item = drag.item,
                pointerInRoot = drag.pointerInRoot,
                rootOffset = rootBounds.topLeft,
            )
        }

        val resizingWidget = resizingWidgetId?.let { id ->
            workspace.items.firstOrNull { it.id == id } as? WorkspaceItem.Widget
        }
        if (resizingWidget != null && gridBounds != ComposeRect.Zero) {
            AppWidgetResizeOverlay(
                widget = resizingWidget,
                gridBoundsInRoot = gridBounds,
                columns = workspace.columns,
                rows = workspace.rows,
                onResize = { newX, newY, newSpanX, newSpanY ->
                    onResizeWidget(resizingWidget.id, newX, newY, newSpanX, newSpanY)
                },
                onDismiss = { onResizingWidgetChanged(null) },
            )
        }
    }
}

@Composable
private fun WorkspaceGridPage(
    page: Int,
    items: List<WorkspaceItem>,
    columns: Int,
    rows: Int,
    activeDrag: ActiveHomeDrag?,
    pendingDrawerApp: InstalledApp?,
    notificationDots: NotificationDotState,
    onTapEmpty: (cellX: Int, cellY: Int) -> Unit,
    onLongPressEmpty: () -> Unit,
    onLaunchApp: (WorkspaceItem.App, Rect?) -> Unit,
    onOpenFolder: (WorkspaceItem.Folder) -> Unit,
    onStartDrag: (WorkspaceItem, Offset) -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onTapWidgetResize: (WorkspaceItem.Widget) -> Unit,
    widgetViewFactory: ((Int, ComponentName, Int, Int) -> View?)?,
    onUpdateWidgetViewSize: ((View, Int, Int) -> Unit)?,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val iconSizePx = with(density) { 56.dp.roundToPx() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .semantics { contentDescription = "Home screen page ${page + 1}" },
    ) {
        val cellWidth = maxWidth / columns.coerceAtLeast(1)
        val cellHeight = maxHeight / rows.coerceAtLeast(1)
        val cellWidthPx = with(density) { cellWidth.toPx() }.coerceAtLeast(1f)
        val cellHeightPx = with(density) { cellHeight.toPx() }.coerceAtLeast(1f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(page, pendingDrawerApp) {
                    detectTapGestures(
                        onTap = { pos ->
                            if (pendingDrawerApp != null) {
                                val cx = (pos.x / cellWidthPx).toInt().coerceIn(0, columns - 1)
                                val cy = (pos.y / cellHeightPx).toInt().coerceIn(0, rows - 1)
                                onTapEmpty(cx, cy)
                            }
                        },
                        onLongPress = { onLongPressEmpty() },
                    )
                },
        )

        val hover = activeDrag?.hoverTarget as? DragHoverTarget.DesktopCell
        if (hover != null && hover.screen == page) {
            val dragSpanX = activeDrag.item.spanX
            val dragSpanY = activeDrag.item.spanY
            if (hover.mergeFolder) {
                Box(
                    modifier = Modifier
                        .offset(x = cellWidth * hover.cellX, y = cellHeight * hover.cellY)
                        .size(width = cellWidth, height = cellHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .padding(bottom = 18.dp)
                            .size(66.dp)
                            .vibeOutline(CircleShape, width = 2.dp, color = VibeTheme.colors.accent),
                    )
                }
            } else {
                val previewShape = RoundedCornerShape(18.dp)
                Box(
                    modifier = Modifier
                        .offset(x = cellWidth * hover.cellX, y = cellHeight * hover.cellY)
                        .size(width = cellWidth * dragSpanX, height = cellHeight * dragSpanY)
                        .padding(6.dp)
                        .vibeOutline(
                            shape = previewShape,
                            color = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted),
                        ),
                )
            }
        }

        items.forEach { item ->
            val isDraggingSelf = activeDrag?.item?.id == item.id && !activeDrag.isExternalFromDrawer
            var itemRootPos by remember(item.id) { mutableStateOf(Offset.Zero) }
            val boundsHolder = remember(item.id) { TileBoundsHolder() }

            Box(
                modifier = Modifier
                    .offset(x = cellWidth * item.cellX, y = cellHeight * item.cellY)
                    .size(width = cellWidth * item.spanX, height = cellHeight * item.spanY)
                    .alpha(if (isDraggingSelf) 0.25f else 1f)
                    .onGloballyPositioned { coords ->
                        itemRootPos = coords.positionInRoot()
                        boundsHolder.update(view, coords, iconSizePx)
                    }
                    .pointerInput(item.id, item.cellX, item.cellY, item.screen) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { localOffset ->
                                onStartDrag(item, itemRootPos + localOffset)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onDragDelta(dragAmount)
                            },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragCancel() },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                when (item) {
                    is WorkspaceItem.App -> {
                        HomeAppTile(
                            app = item,
                            onClick = { onLaunchApp(item, boundsHolder.snapshotOrNull()) },
                            hasDot = notificationDots.hasDot(item),
                            dotTag = "notification-dot-home-${item.packageName}",
                        )
                    }
                    is WorkspaceItem.Folder -> {
                        HomeFolderTile(
                            folder = item,
                            onClick = { onOpenFolder(item) },
                            hasDot = notificationDots.hasFolderDot(item),
                            dotTag = "notification-dot-folder-${item.id}",
                        )
                    }
                    is WorkspaceItem.Widget -> {
                        HomeWidgetTile(
                            widget = item,
                            widthDp = cellWidth * item.spanX,
                            heightDp = cellHeight * item.spanY,
                            widgetViewFactory = widgetViewFactory,
                            onUpdateWidgetViewSize = onUpdateWidgetViewSize,
                            onRequestResize = { onTapWidgetResize(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeAppTile(
    app: WorkspaceItem.App,
    onClick: () -> Unit,
    hasDot: Boolean = false,
    dotTag: String? = null,
    showLabel: Boolean = true,
    floatingHalo: Boolean = false,
) {
    val icon = app.resolveVibeIcon()
    val themed = if (icon == null) {
        rememberThemedIconForSerial(app.packageName, app.className, app.userSerialNumber, 24.dp)
    } else {
        null
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .vibeClickable(onClick, label = app.title)
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .then(
                    if (floatingHalo) {
                        Modifier.blackHalo(CircleShape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
                    } else {
                        Modifier
                    },
                )
                .size(56.dp)
                .background(VibeTheme.colors.background, CircleShape)
                .vibeOutline(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            when {
                icon != null -> VibeIcon(icon, 24.dp)
                themed != null -> ThemedIcon(themed, 24.dp, app.packageName)
                else -> VibeText(app.monogram.toString(), VibeTheme.type.bodyLarge)
            }
            NotificationDotOverlay(iconSize = 56.dp, hasDot = hasDot, tag = dotTag)
        }
        if (showLabel) {
            VibeTextLine(
                text = app.title,
                style = VibeTheme.type.caption,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun HomeFolderTile(
    folder: WorkspaceItem.Folder,
    onClick: () -> Unit,
    hasDot: Boolean = false,
    dotTag: String? = null,
    showLabel: Boolean = true,
    floatingHalo: Boolean = false,
) {
    val previewApps = remember(folder.items) { folder.items.take(4) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .vibeClickable(onClick, label = "${folder.title} folder, ${folder.items.size} apps")
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .then(
                    if (floatingHalo) {
                        Modifier.blackHalo(CircleShape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
                    } else {
                        Modifier
                    },
                )
                .size(56.dp)
                .background(VibeTheme.colors.background, CircleShape)
                .vibeOutline(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                for (rowIdx in 0..1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (colIdx in 0..1) {
                            val child = previewApps.getOrNull(rowIdx * 2 + colIdx)
                            Box(
                                modifier = Modifier.size(14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (child != null) {
                                    val childIcon = child.resolveVibeIcon()
                                    val childThemed = if (childIcon == null) {
                                        rememberThemedIconForSerial(
                                            child.packageName,
                                            child.className,
                                            child.userSerialNumber,
                                            13.dp,
                                        )
                                    } else {
                                        null
                                    }
                                    when {
                                        childIcon != null -> VibeIcon(childIcon, 13.dp)
                                        childThemed != null -> ThemedIcon(childThemed, 13.dp, child.packageName)
                                        else -> VibeText(child.monogram.toString(), VibeTheme.type.scale)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            NotificationDotOverlay(iconSize = 56.dp, hasDot = hasDot, tag = dotTag)
        }
        if (showLabel) {
            VibeTextLine(
                text = folder.title,
                style = VibeTheme.type.caption,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun HomeWidgetTile(
    widget: WorkspaceItem.Widget,
    widthDp: Dp,
    heightDp: Dp,
    widgetViewFactory: ((Int, ComponentName, Int, Int) -> View?)?,
    onUpdateWidgetViewSize: ((View, Int, Int) -> Unit)?,
    onRequestResize: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val provider = remember(widget.providerPackage, widget.providerClass) {
        ComponentName(widget.providerPackage, widget.providerClass)
    }
    val hostW = (widthDp.value - 12f).roundToInt().coerceAtLeast(32)
    val hostH = (heightDp.value - 12f).roundToInt().coerceAtLeast(32)
    val hostView = remember(widget.appWidgetId, widget.providerPackage, widget.providerClass, widgetViewFactory) {
        widgetViewFactory?.invoke(widget.appWidgetId, provider, hostW, hostH)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(6.dp)
            .clip(shape)
            .background(VibeTheme.colors.background)
            .vibeOutline(shape, color = VibeTheme.colors.line)
            .semantics {
                contentDescription = "${widget.label.ifBlank { "Widget" }}, ${widget.spanX} by ${widget.spanY}"
            },
        contentAlignment = Alignment.Center,
    ) {
        if (hostView != null) {
            AndroidView(
                factory = { hostView },
                update = { view -> onUpdateWidgetViewSize?.invoke(view, hostW, hostH) },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .vibeClickable(onRequestResize, label = "Resize ${widget.label}")
                    .padding(cssBorderInset() + 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VibeTextLine(
                        text = widget.label.ifBlank { "Widget" },
                        style = VibeTheme.type.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    VibeTextLine(
                        text = "${widget.spanX} × ${widget.spanY}",
                        style = VibeTheme.type.meta,
                        alpha = VibeAlpha.Muted,
                    )
                }
                VibeTextLine(
                    text = widget.providerPackage,
                    style = VibeTheme.type.caption,
                    alpha = VibeAlpha.Muted,
                )
            }
        }
    }
}

@Composable
private fun HomeDockRow(
    dockItems: List<WorkspaceItem>,
    dockSlots: Int,
    activeDrag: ActiveHomeDrag?,
    pendingDrawerApp: InstalledApp?,
    notificationDots: NotificationDotState,
    onTapSlot: (slot: Int, occupant: WorkspaceItem?, bounds: Rect?) -> Unit,
    onStartDrag: (WorkspaceItem, Offset) -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val iconSizePx = with(density) { 56.dp.roundToPx() }
    val bySlot = remember(dockItems) { dockItems.associateBy { it.cellX } }
    val hoverDock = activeDrag?.hoverTarget as? DragHoverTarget.DockSlot

    CompositionLocalProvider(LocalFloatingOverlay provides true) {
        // Equal cells, one per slot, as Launcher3's Hotseat is a CellLayout sharing the
        // workspace's column geometry (DeviceProfile hotseat padding): with as many slots as
        // Home columns, each dock icon sits under its Home column (owner 2026-12-19: "Camera
        // is not aligned to browser"). The drop hit-test above uses the same equal slots.
        Row(
            modifier = modifier.height(64.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (slot in 0 until dockSlots) {
              Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                val occupant = bySlot[slot]
                val isHovered = hoverDock?.slot == slot
                val isMerge = isHovered && hoverDock?.mergeFolder == true
                val isDraggingSelf = occupant != null && activeDrag?.item?.id == occupant.id
                var slotRootPos by remember(slot) { mutableStateOf(Offset.Zero) }
                val boundsHolder = remember(slot) { TileBoundsHolder() }

                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .onGloballyPositioned { coords ->
                            slotRootPos = coords.positionInRoot()
                            boundsHolder.update(view, coords, iconSizePx)
                        }
                        .then(
                            if (occupant != null) {
                                Modifier.pointerInput(occupant.id, slot) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { localOffset ->
                                            onStartDrag(occupant, slotRootPos + localOffset)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            onDragDelta(dragAmount)
                                        },
                                        onDragEnd = { onDragEnd() },
                                        onDragCancel = { onDragCancel() },
                                    )
                                }
                            } else if (pendingDrawerApp != null) {
                                Modifier.vibeClickable(
                                    onClick = { onTapSlot(slot, null, null) },
                                    label = "Place in dock slot ${slot + 1}",
                                )
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isMerge) {
                        Box(
                            Modifier
                                .size(64.dp)
                                .vibeOutline(CircleShape, width = 2.dp, color = VibeTheme.colors.accent),
                        )
                    }
                    when (occupant) {
                        is WorkspaceItem.App -> {
                            Box(Modifier.alpha(if (isDraggingSelf) 0.25f else 1f)) {
                                HomeAppTile(
                                    app = occupant,
                                    onClick = { onTapSlot(slot, occupant, boundsHolder.snapshotOrNull()) },
                                    hasDot = notificationDots.hasDot(occupant),
                                    dotTag = "notification-dot-dock-${occupant.packageName}",
                                    showLabel = false,
                                    floatingHalo = true,
                                )
                            }
                        }
                        is WorkspaceItem.Folder -> {
                            Box(Modifier.alpha(if (isDraggingSelf) 0.25f else 1f)) {
                                HomeFolderTile(
                                    folder = occupant,
                                    onClick = { onTapSlot(slot, occupant, boundsHolder.snapshotOrNull()) },
                                    hasDot = notificationDots.hasFolderDot(occupant),
                                    dotTag = "notification-dot-dock-folder-${occupant.id}",
                                    showLabel = false,
                                    floatingHalo = true,
                                )
                            }
                        }
                        else -> {
                            if ((activeDrag != null && activeDrag.item !is WorkspaceItem.Widget) ||
                                pendingDrawerApp != null
                            ) {
                                Box(
                                    Modifier
                                        .size(56.dp)
                                        .then(
                                            if (isHovered) {
                                                Modifier.vibeOutline(CircleShape, width = 2.dp, color = VibeTheme.colors.accent)
                                            } else {
                                                Modifier.dashedCircleOutline()
                                            },
                                        ),
                                )
                            }
                        }
                    }
                }
              }
            }
        }
    }
}

@Composable
private fun HomeDropTargetsBar(
    drag: ActiveHomeDrag,
    onRemoveBounds: (ComposeRect) -> Unit,
    onAppInfoBounds: (ComposeRect) -> Unit,
    onResizeBounds: (ComposeRect) -> Unit,
    modifier: Modifier = Modifier,
    onUninstallBounds: (ComposeRect) -> Unit = {},
    showUninstall: Boolean = false,
) {
    val removeLabel = if (drag.isExternalFromDrawer) "Cancel" else "Remove"
    val removeHovered = drag.hoverTarget is DragHoverTarget.Remove
    val appInfoHovered = drag.hoverTarget is DragHoverTarget.AppInfo
    val uninstallHovered = drag.hoverTarget is DragHoverTarget.Uninstall
    val resizeHovered = drag.hoverTarget is DragHoverTarget.Resize

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Launcher3: Remove/Cancel is a cross (ic_remove_no_shadow), Uninstall a bin
        // (ic_uninstall_no_shadow), so the two never look alike.
        DropTargetPill(
            text = removeLabel,
            icon = VibeIcons.Close,
            hovered = removeHovered,
            modifier = Modifier.onGloballyPositioned { onRemoveBounds(it.boundsInRoot()) },
        )
        if (drag.item is WorkspaceItem.App && showUninstall) {
            DropTargetPill(
                text = "Uninstall",
                icon = VibeIcons.Trash,
                hovered = uninstallHovered,
                modifier = Modifier.onGloballyPositioned { onUninstallBounds(it.boundsInRoot()) },
            )
        } else {
            onUninstallBounds(ComposeRect.Zero)
        }
        if (drag.item is WorkspaceItem.App && !drag.isExternalFromDrawer) {
            DropTargetPill(
                text = "App info",
                icon = VibeIcons.Info,
                hovered = appInfoHovered,
                modifier = Modifier.onGloballyPositioned { onAppInfoBounds(it.boundsInRoot()) },
            )
        } else {
            onAppInfoBounds(ComposeRect.Zero)
        }
        if (drag.item is WorkspaceItem.Widget) {
            DropTargetPill(
                text = "Resize",
                icon = VibeIcons.Grid,
                hovered = resizeHovered,
                modifier = Modifier.onGloballyPositioned { onResizeBounds(it.boundsInRoot()) },
            )
        } else {
            onResizeBounds(ComposeRect.Zero)
        }
    }
}

@Composable
private fun DropTargetPill(
    text: String,
    icon: ImageVector,
    hovered: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(22.dp)
    val strokeColor = if (hovered) colors.accent else colors.content
    val inkColor = if (hovered) colors.accent else colors.content
    Row(
        modifier = modifier
            // Label the whole pill (outline included), like a Launcher3 ButtonDropTarget view.
            .semantics { contentDescription = text }
            .blackHalo(shape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
            .height(44.dp)
            .clip(shape)
            .background(colors.background)
            .vibeOutline(shape, color = strokeColor)
            .padding(cssBorderInset())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(icon, 18.dp, tint = inkColor)
        VibeTextLine(text, VibeTheme.type.label, color = inkColor)
    }
}

@Composable
private fun DragPreviewGhost(
    item: WorkspaceItem,
    pointerInRoot: Offset,
    rootOffset: Offset,
) {
    val density = LocalDensity.current
    val halfPx = with(density) { 44.dp.toPx() }
    val x = (pointerInRoot.x - rootOffset.x - halfPx).roundToInt()
    val y = (pointerInRoot.y - rootOffset.y - halfPx).roundToInt()

    Box(
        modifier = Modifier
            .offset { IntOffset(x, y) }
            .size(88.dp)
            .graphicsLayer {
                scaleX = 1.08f
                scaleY = 1.08f
            },
        contentAlignment = Alignment.Center,
    ) {
        when (item) {
            is WorkspaceItem.App -> HomeAppTile(app = item, onClick = {}, floatingHalo = true)
            is WorkspaceItem.Folder -> HomeFolderTile(folder = item, onClick = {}, floatingHalo = true)
            is WorkspaceItem.Widget -> {
                val shape = RoundedCornerShape(18.dp)
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .blackHalo(shape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
                        .clip(shape)
                        .background(VibeTheme.colors.background)
                        .vibeOutline(shape, color = VibeTheme.colors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    VibeTextLine("${item.spanX} × ${item.spanY}", VibeTheme.type.meta)
                }
            }
        }
    }
}

