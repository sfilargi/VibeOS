/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.workspace

import kotlin.math.abs
import org.vibeos.launcher.AppEntrySpec
import org.vibeos.launcher.KnownTool
import org.vibeos.launcher.LauncherCatalogSpec

/**
 * Pure-Kotlin workspace model, grid layout engine, folder rules, and first-run seeding
 * for RamsLauncher's free-placement home screen.
 *
 * Ports AOSP Launcher3's `LauncherSettings.Favorites` schema
 * (`packages/apps/Launcher3/src/com/android/launcher3/LauncherSettings.java:63-360`),
 * `CellLayout` / `Workspace` placement and push-aside semantics, `Folder` create/rename/dissolve
 * (`Folder.java:670,1505`), and `PackageUpdatedTask` removal (`PackageUpdatedTask.java:100-170`).
 *
 * Zero Android framework or Compose imports so `./vos test` executes this production logic
 * directly on the host JVM.
 */
object WorkspaceConstants {
    /** Matches `LauncherSettings.Favorites.CONTAINER_DESKTOP`. */
    const val CONTAINER_DESKTOP = -100

    /** Matches `LauncherSettings.Favorites.CONTAINER_HOTSEAT` (fixed bottom dock). */
    const val CONTAINER_HOTSEAT = -101

    /** Matches `LauncherSettings.Favorites.ITEM_TYPE_APPLICATION`. */
    const val ITEM_TYPE_APPLICATION = 0

    /** Matches `LauncherSettings.Favorites.ITEM_TYPE_FOLDER`. */
    const val ITEM_TYPE_FOLDER = 2

    /** Matches `LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET`. */
    const val ITEM_TYPE_APPWIDGET = 4

    const val DEFAULT_COLUMNS = 4
    const val DEFAULT_ROWS = 5
    const val DOCK_SLOTS = 4
    const val DEFAULT_FOLDER_TITLE = "Folder"

    const val ACTION_VIBEOS_SETTINGS_BATTERY = "org.vibeos.settings.ACTION_BATTERY"
    const val ACTION_VIBEOS_SETTINGS_INTERNET = "org.vibeos.settings.ACTION_INTERNET"
    const val ACTION_VIBEOS_SETTINGS_BLUETOOTH = "org.vibeos.settings.ACTION_BLUETOOTH"
    const val ACTION_VIBEOS_SETTINGS_HARDWARE = "org.vibeos.settings.ACTION_HARDWARE"
    const val PACKAGE_VIBEOS_SETTINGS = "org.vibeos.settings"
}

/** A single item placed on the free-placement workspace, fixed bottom dock, or inside a folder. */
sealed class WorkspaceItem {
    abstract val id: Long
    abstract val container: Int
    abstract val screen: Int
    abstract val cellX: Int
    abstract val cellY: Int
    abstract val spanX: Int
    abstract val spanY: Int
    abstract val rank: Int

    /** An application icon or direct system-settings shortcut. */
    data class App(
        override val id: Long,
        override val container: Int,
        override val screen: Int,
        override val cellX: Int,
        override val cellY: Int,
        override val rank: Int = 0,
        val packageName: String,
        val className: String,
        val userSerialNumber: Long = 0L,
        val title: String,
        val intentAction: String? = null,
    ) : WorkspaceItem() {
        override val spanX: Int = 1
        override val spanY: Int = 1

        val tool: KnownTool
            get() = when (intentAction) {
                WorkspaceConstants.ACTION_VIBEOS_SETTINGS_BATTERY,
                WorkspaceConstants.ACTION_VIBEOS_SETTINGS_INTERNET,
                -> KnownTool.Monogram
                else -> LauncherCatalogSpec.resolveTool(packageName)
            }

        val monogram: Char
            get() = LauncherCatalogSpec.monogramChar(title)
    }

    /** A user-created folder containing 2 or more [App] items. */
    data class Folder(
        override val id: Long,
        override val container: Int,
        override val screen: Int,
        override val cellX: Int,
        override val cellY: Int,
        override val rank: Int = 0,
        val title: String,
        val items: List<App>,
    ) : WorkspaceItem() {
        override val spanX: Int = 1
        override val spanY: Int = 1
    }

    /** A resizable Android AppWidget bound to [appWidgetId]. */
    data class Widget(
        override val id: Long,
        override val container: Int = WorkspaceConstants.CONTAINER_DESKTOP,
        override val screen: Int,
        override val cellX: Int,
        override val cellY: Int,
        override val spanX: Int,
        override val spanY: Int,
        val appWidgetId: Int,
        val providerPackage: String,
        val providerClass: String,
        val minSpanX: Int = 1,
        val minSpanY: Int = 1,
        val maxSpanX: Int = WorkspaceConstants.DEFAULT_COLUMNS,
        val maxSpanY: Int = WorkspaceConstants.DEFAULT_ROWS,
        val label: String = "",
    ) : WorkspaceItem() {
        override val rank: Int = 0
    }
}

/** Cell coordinate `(cellX, cellY)` on a specific desktop page (`screen`). */
data class GridPosition(
    val screen: Int,
    val cellX: Int,
    val cellY: Int,
)

/** Immutable snapshot of the entire launcher workspace (pages + fixed dock). */
data class WorkspaceState(
    val items: List<WorkspaceItem> = emptyList(),
    val columns: Int = WorkspaceConstants.DEFAULT_COLUMNS,
    val rows: Int = WorkspaceConstants.DEFAULT_ROWS,
    val dockSlots: Int = WorkspaceConstants.DOCK_SLOTS,
    val nextId: Long = 1L,
) {
    /** Total number of desktop pages (always at least 1, page 0). */
    val pageCount: Int
        get() = (items.asSequence()
            .filter { it.container == WorkspaceConstants.CONTAINER_DESKTOP }
            .maxOfOrNull { it.screen + 1 } ?: 1)
            .coerceAtLeast(1)

    fun desktopItems(screen: Int): List<WorkspaceItem> =
        items.filter { it.container == WorkspaceConstants.CONTAINER_DESKTOP && it.screen == screen }

    fun dockItems(): List<WorkspaceItem> =
        items.filter { it.container == WorkspaceConstants.CONTAINER_HOTSEAT }
            .sortedBy { it.cellX }

    fun findItem(id: Long): WorkspaceItem? {
        for (item in items) {
            if (item.id == id) return item
            if (item is WorkspaceItem.Folder) {
                val child = item.items.firstOrNull { it.id == id }
                if (child != null) return child
            }
        }
        return null
    }

    fun findFolderContaining(appId: Long): WorkspaceItem.Folder? =
        items.asSequence()
            .filterIsInstance<WorkspaceItem.Folder>()
            .firstOrNull { folder -> folder.items.any { it.id == appId } }
}

/** Result of any workspace mutation, including any deleted `appWidgetId`s for host cleanup. */
data class WorkspaceMutationResult(
    val state: WorkspaceState,
    val removedWidgetIds: List<Int> = emptyList(),
)

/** Pure-Kotlin engine implementing Launcher3 workspace placement, push-aside, folders, and cleanup. */
object WorkspaceGridEngine {

    private val DEFAULT_DOCK_TOOLS = listOf(
        KnownTool.Phone,
        KnownTool.Messages,
        KnownTool.Camera,
        KnownTool.Settings,
    )

    private val DEFAULT_PAGE_TOOLS = listOf(
        KnownTool.Mail,
        KnownTool.People,
        KnownTool.Photos,
        KnownTool.Listen,
        KnownTool.Calendar,
        KnownTool.Calculator,
        KnownTool.Notes,
        KnownTool.Clock,
        KnownTool.Files,
    )

    /**
     * Seeds the initial workspace on first run from today's 4 home rows (Communication,
     * Entertainment, Tools, Machine — minus the removed Communication screen entry):
     * - Fixed bottom dock (4 slots): Phone, Messages, Camera, Settings.
     * - Page 0: Mail, Contacts, Photos, Listen, Calendar, Calculator, Notes, Clock, Files,
     *   plus Battery and Network direct Settings shortcuts.
     *
     * Only places apps that actually exist in [installedApps] (never invents missing apps).
     */
    fun seedDefaultWorkspace(
        installedApps: List<AppEntrySpec>,
        columns: Int = WorkspaceConstants.DEFAULT_COLUMNS,
        rows: Int = WorkspaceConstants.DEFAULT_ROWS,
        dockSlots: Int = WorkspaceConstants.DOCK_SLOTS,
    ): WorkspaceState {
        val eligible = installedApps.filterNot {
            it.packageName == LauncherCatalogSpec.LAUNCHER_PACKAGE || it.isPrivateProfile
        }

        fun resolveTool(tool: KnownTool): AppEntrySpec? = eligible
            .filter { it.tool == tool }
            .sortedWith(
                compareBy<AppEntrySpec>(
                    { it.isWorkProfile },
                    { !it.packageName.startsWith("org.vibeos.") },
                    { it.packageName },
                    { it.className },
                ),
            )
            .firstOrNull()

        var nextId = 1L
        val items = mutableListOf<WorkspaceItem>()

        // Dock slots 0 until dockSlots
        var dockSlot = 0
        for (tool in DEFAULT_DOCK_TOOLS) {
            if (dockSlot >= dockSlots) break
            val resolved = resolveTool(tool) ?: continue
            items.add(
                WorkspaceItem.App(
                    id = nextId++,
                    container = WorkspaceConstants.CONTAINER_HOTSEAT,
                    screen = dockSlot,
                    cellX = dockSlot,
                    cellY = 0,
                    rank = dockSlot,
                    packageName = resolved.packageName,
                    className = resolved.className,
                    userSerialNumber = resolved.userSerialNumber,
                    title = resolved.label,
                ),
            )
            dockSlot++
        }

        // Page 0 apps from remaining home rows
        var page = 0
        var col = 0
        var row = 0
        fun advanceCell(): GridPosition {
            val pos = GridPosition(page, col, row)
            col++
            if (col >= columns) {
                col = 0
                row++
                if (row >= rows) {
                    row = 0
                    page++
                }
            }
            return pos
        }

        for (tool in DEFAULT_PAGE_TOOLS) {
            val resolved = resolveTool(tool) ?: continue
            val pos = advanceCell()
            items.add(
                WorkspaceItem.App(
                    id = nextId++,
                    container = WorkspaceConstants.CONTAINER_DESKTOP,
                    screen = pos.screen,
                    cellX = pos.cellX,
                    cellY = pos.cellY,
                    packageName = resolved.packageName,
                    className = resolved.className,
                    userSerialNumber = resolved.userSerialNumber,
                    title = resolved.label,
                ),
            )
        }

        // Preserve Battery and Network shortcuts from the Machine row when Settings is installed.
        val settingsApp = resolveTool(KnownTool.Settings)
        if (settingsApp != null) {
            val batteryPos = advanceCell()
            items.add(
                WorkspaceItem.App(
                    id = nextId++,
                    container = WorkspaceConstants.CONTAINER_DESKTOP,
                    screen = batteryPos.screen,
                    cellX = batteryPos.cellX,
                    cellY = batteryPos.cellY,
                    packageName = settingsApp.packageName,
                    className = settingsApp.className,
                    userSerialNumber = settingsApp.userSerialNumber,
                    title = "Battery",
                    intentAction = WorkspaceConstants.ACTION_VIBEOS_SETTINGS_BATTERY,
                ),
            )
            val networkPos = advanceCell()
            items.add(
                WorkspaceItem.App(
                    id = nextId++,
                    container = WorkspaceConstants.CONTAINER_DESKTOP,
                    screen = networkPos.screen,
                    cellX = networkPos.cellX,
                    cellY = networkPos.cellY,
                    packageName = settingsApp.packageName,
                    className = settingsApp.className,
                    userSerialNumber = settingsApp.userSerialNumber,
                    title = "Network",
                    intentAction = WorkspaceConstants.ACTION_VIBEOS_SETTINGS_INTERNET,
                ),
            )
        }

        return WorkspaceState(
            items = items,
            columns = columns,
            rows = rows,
            dockSlots = dockSlots,
            nextId = nextId,
        )
    }

    /** Returns true if the rectangle `(cellX, cellY, spanX, spanY)` fits in bounds and does not overlap any item. */
    fun isAreaVacant(
        state: WorkspaceState,
        screen: Int,
        cellX: Int,
        cellY: Int,
        spanX: Int,
        spanY: Int,
        excludeIds: Set<Long> = emptySet(),
    ): Boolean {
        if (cellX < 0 || cellY < 0 || spanX <= 0 || spanY <= 0) return false
        if (cellX + spanX > state.columns || cellY + spanY > state.rows) return false
        return state.items.none { item ->
            item.container == WorkspaceConstants.CONTAINER_DESKTOP &&
                item.screen == screen &&
                item.id !in excludeIds &&
                rectsOverlap(cellX, cellY, spanX, spanY, item.cellX, item.cellY, item.spanX, item.spanY)
        }
    }

    /** Finds the first vacant cell for `(spanX, spanY)` starting at [preferredScreen], spilling onto new pages if full. */
    fun findVacantCell(
        state: WorkspaceState,
        preferredScreen: Int = 0,
        spanX: Int = 1,
        spanY: Int = 1,
        excludeIds: Set<Long> = emptySet(),
    ): GridPosition {
        val clampedSpanX = spanX.coerceIn(1, state.columns)
        val clampedSpanY = spanY.coerceIn(1, state.rows)
        val startScreen = preferredScreen.coerceAtLeast(0)
        val maxExisting = (state.pageCount - 1).coerceAtLeast(startScreen)
        for (screen in startScreen..maxExisting) {
            findVacantOnScreen(state, screen, clampedSpanX, clampedSpanY, excludeIds)?.let { return it }
        }
        return GridPosition(screen = maxExisting + 1, cellX = 0, cellY = 0)
    }

    private fun findVacantOnScreen(
        state: WorkspaceState,
        screen: Int,
        spanX: Int,
        spanY: Int,
        excludeIds: Set<Long> = emptySet(),
    ): GridPosition? {
        for (y in 0..(state.rows - spanY)) {
            for (x in 0..(state.columns - spanX)) {
                if (isAreaVacant(state, screen, x, y, spanX, spanY, excludeIds)) {
                    return GridPosition(screen, x, y)
                }
            }
        }
        return null
    }

    /** Finds the vacant cell on [screen] nearest to `(nearX, nearY)` (Launcher3 `CellLayout.findNearestArea`). */
    private fun findNearestVacantOnScreen(
        state: WorkspaceState,
        screen: Int,
        nearX: Int,
        nearY: Int,
        spanX: Int,
        spanY: Int,
        excludeIds: Set<Long> = emptySet(),
    ): GridPosition? {
        var best: GridPosition? = null
        var bestDist = Int.MAX_VALUE
        for (y in 0..(state.rows - spanY)) {
            for (x in 0..(state.columns - spanX)) {
                if (!isAreaVacant(state, screen, x, y, spanX, spanY, excludeIds)) continue
                val dist = abs(x - nearX) * abs(x - nearX) + abs(y - nearY) * abs(y - nearY)
                if (dist < bestDist) {
                    bestDist = dist
                    best = GridPosition(screen, x, y)
                }
            }
        }
        return best
    }

    /** Adds a new app icon (e.g., dragged from All apps drawer) to the workspace or dock. */
    fun addApp(
        state: WorkspaceState,
        app: AppEntrySpec,
        targetContainer: Int = WorkspaceConstants.CONTAINER_DESKTOP,
        preferredScreen: Int = 0,
        preferredX: Int? = null,
        preferredY: Int? = null,
        allowFolderMerge: Boolean = false,
    ): WorkspaceState {
        val newId = state.nextId
        val placeholder = WorkspaceItem.App(
            id = newId,
            container = WorkspaceConstants.CONTAINER_DESKTOP,
            screen = preferredScreen.coerceAtLeast(0),
            cellX = 0,
            cellY = 0,
            packageName = app.packageName,
            className = app.className,
            userSerialNumber = app.userSerialNumber,
            title = app.label,
        )
        if (targetContainer == WorkspaceConstants.CONTAINER_HOTSEAT && preferredX != null) {
            val withTemp = state.copy(items = state.items + placeholder, nextId = newId + 1)
            val moved = moveItem(
                state = withTemp,
                itemId = newId,
                targetContainer = WorkspaceConstants.CONTAINER_HOTSEAT,
                targetScreen = preferredX.coerceIn(0, state.dockSlots - 1),
                targetX = preferredX.coerceIn(0, state.dockSlots - 1),
                targetY = 0,
                allowFolderMerge = allowFolderMerge,
            )
            return if (moved.items.any { it.id == newId } || moved.findFolderContaining(newId) != null) {
                moved
            } else {
                addApp(state, app, WorkspaceConstants.CONTAINER_DESKTOP, preferredScreen)
            }
        }
        if (targetContainer == WorkspaceConstants.CONTAINER_DESKTOP && preferredX != null && preferredY != null) {
            val withTemp = state.copy(items = state.items + placeholder, nextId = newId + 1)
            return moveItem(
                state = withTemp,
                itemId = newId,
                targetContainer = WorkspaceConstants.CONTAINER_DESKTOP,
                targetScreen = preferredScreen.coerceAtLeast(0),
                targetX = preferredX.coerceIn(0, state.columns - 1),
                targetY = preferredY.coerceIn(0, state.rows - 1),
                allowFolderMerge = allowFolderMerge,
            )
        }
        val vacant = findVacantCell(state, preferredScreen, 1, 1)
        val placed = placeholder.copy(screen = vacant.screen, cellX = vacant.cellX, cellY = vacant.cellY)
        return state.copy(items = state.items + placed, nextId = newId + 1)
    }

    /** Adds an AppWidget to the workspace at the requested cell or first vacant spot matching its span. */
    fun addWidget(
        state: WorkspaceState,
        appWidgetId: Int,
        providerPackage: String,
        providerClass: String,
        label: String,
        spanX: Int,
        spanY: Int,
        minSpanX: Int = 1,
        minSpanY: Int = 1,
        maxSpanX: Int = state.columns,
        maxSpanY: Int = state.rows,
        preferredScreen: Int = 0,
        preferredX: Int? = null,
        preferredY: Int? = null,
    ): WorkspaceState {
        val clampedMinX = minSpanX.coerceIn(1, state.columns)
        val clampedMinY = minSpanY.coerceIn(1, state.rows)
        val clampedMaxX = maxSpanX.coerceIn(clampedMinX, state.columns)
        val clampedMaxY = maxSpanY.coerceIn(clampedMinY, state.rows)
        val clampedSpanX = spanX.coerceIn(clampedMinX, clampedMaxX)
        val clampedSpanY = spanY.coerceIn(clampedMinY, clampedMaxY)

        val pos = if (preferredX != null && preferredY != null &&
            isAreaVacant(state, preferredScreen.coerceAtLeast(0), preferredX, preferredY, clampedSpanX, clampedSpanY)
        ) {
            GridPosition(preferredScreen.coerceAtLeast(0), preferredX, preferredY)
        } else {
            findVacantCell(state, preferredScreen, clampedSpanX, clampedSpanY)
        }

        val widget = WorkspaceItem.Widget(
            id = state.nextId,
            container = WorkspaceConstants.CONTAINER_DESKTOP,
            screen = pos.screen,
            cellX = pos.cellX,
            cellY = pos.cellY,
            spanX = clampedSpanX,
            spanY = clampedSpanY,
            appWidgetId = appWidgetId,
            providerPackage = providerPackage,
            providerClass = providerClass,
            minSpanX = clampedMinX,
            minSpanY = clampedMinY,
            maxSpanX = clampedMaxX,
            maxSpanY = clampedMaxY,
            label = label,
        )
        return state.copy(items = state.items + widget, nextId = state.nextId + 1)
    }

    /**
     * Moves [itemId] (from desktop, dock, or out of a folder) to `(targetContainer, targetScreen, targetX, targetY)`.
     *
     * - When [allowFolderMerge] is true and an [WorkspaceItem.App] is dropped onto another
     *   [WorkspaceItem.App], creates a new [WorkspaceItem.Folder].
     * - When [allowFolderMerge] is true and an [WorkspaceItem.App] is dropped onto a
     *   [WorkspaceItem.Folder], appends it to that folder.
     * - Otherwise pushes conflicting items aside to the nearest vacant cells on that screen
     *   (or swaps with a single same-sized occupant when the screen/dock is full).
     */
    fun moveItem(
        state: WorkspaceState,
        itemId: Long,
        targetContainer: Int,
        targetScreen: Int,
        targetX: Int,
        targetY: Int,
        allowFolderMerge: Boolean = false,
    ): WorkspaceState {
        val sourceFolder = state.findFolderContaining(itemId)
        val moving = if (sourceFolder != null) {
            sourceFolder.items.firstOrNull { it.id == itemId }
        } else {
            state.items.firstOrNull { it.id == itemId }
        } ?: return state

        // Widgets cannot live in the fixed bottom dock.
        if (moving is WorkspaceItem.Widget && targetContainer == WorkspaceConstants.CONTAINER_HOTSEAT) {
            return state
        }

        val normScreen = if (targetContainer == WorkspaceConstants.CONTAINER_HOTSEAT) {
            targetX.coerceIn(0, state.dockSlots - 1)
        } else {
            targetScreen.coerceAtLeast(0)
        }
        val normX = if (targetContainer == WorkspaceConstants.CONTAINER_HOTSEAT) {
            normScreen
        } else {
            targetX.coerceIn(0, state.columns - moving.spanX)
        }
        val normY = if (targetContainer == WorkspaceConstants.CONTAINER_HOTSEAT) {
            0
        } else {
            targetY.coerceIn(0, state.rows - moving.spanY)
        }

        // No-op if dropped back onto its exact same cell.
        if (sourceFolder == null &&
            moving.container == targetContainer &&
            moving.screen == normScreen &&
            moving.cellX == normX &&
            moving.cellY == normY
        ) {
            return state
        }

        // Extract moving item from its source (and dissolve source folder if only 1 item remains).
        val baseState = if (sourceFolder != null) {
            extractFromFolder(state, sourceFolder.id, itemId)
        } else {
            state.copy(items = state.items.filterNot { it.id == itemId })
        }

        // Folder creation / addition when an App is dropped directly on an App or Folder.
        if (allowFolderMerge && moving is WorkspaceItem.App) {
            val occupant = baseState.items.firstOrNull { item ->
                item.container == targetContainer &&
                    if (targetContainer == WorkspaceConstants.CONTAINER_HOTSEAT) {
                        item.cellX == normX
                    } else {
                        item.screen == normScreen &&
                            rectsOverlap(normX, normY, 1, 1, item.cellX, item.cellY, item.spanX, item.spanY)
                    }
            }
            if (occupant is WorkspaceItem.App) {
                val folderId = baseState.nextId
                val firstChild = occupant.copy(container = folderId.toInt(), screen = 0, cellX = 0, cellY = 0, rank = 0)
                val secondChild = moving.copy(container = folderId.toInt(), screen = 0, cellX = 0, cellY = 0, rank = 1)
                val folder = WorkspaceItem.Folder(
                    id = folderId,
                    container = occupant.container,
                    screen = occupant.screen,
                    cellX = occupant.cellX,
                    cellY = occupant.cellY,
                    rank = occupant.rank,
                    title = WorkspaceConstants.DEFAULT_FOLDER_TITLE,
                    items = listOf(firstChild, secondChild),
                )
                val updated = baseState.items.filterNot { it.id == occupant.id } + folder
                return stripEmptyTrailingPages(baseState.copy(items = updated, nextId = folderId + 1))
            }
            if (occupant is WorkspaceItem.Folder) {
                val appended = moving.copy(
                    container = occupant.id.toInt(),
                    screen = 0,
                    cellX = 0,
                    cellY = 0,
                    rank = occupant.items.size,
                )
                val updatedFolder = occupant.copy(items = occupant.items + appended)
                val updated = baseState.items.map { if (it.id == occupant.id) updatedFolder else it }
                return stripEmptyTrailingPages(baseState.copy(items = updated))
            }
        }

        // Hotseat (dock) move: place in slot, push or swap existing occupant.
        if (targetContainer == WorkspaceConstants.CONTAINER_HOTSEAT) {
            val placed = reposition(moving, WorkspaceConstants.CONTAINER_HOTSEAT, normScreen, normX, 0, normX)
            val occupant = baseState.items.firstOrNull {
                it.container == WorkspaceConstants.CONTAINER_HOTSEAT && it.cellX == normX
            }
            if (occupant == null) {
                return stripEmptyTrailingPages(baseState.copy(items = baseState.items + placed))
            }
            // Try nearest open dock slot first.
            val openSlot = (0 until state.dockSlots)
                .filter { slot ->
                    slot != normX && baseState.items.none {
                        it.container == WorkspaceConstants.CONTAINER_HOTSEAT && it.cellX == slot
                    }
                }
                .minByOrNull { abs(it - normX) }
            if (openSlot != null) {
                val shifted = reposition(occupant, WorkspaceConstants.CONTAINER_HOTSEAT, openSlot, openSlot, 0, openSlot)
                val updated = baseState.items.map { if (it.id == occupant.id) shifted else it } + placed
                return stripEmptyTrailingPages(baseState.copy(items = updated))
            }
            // Dock is full: swap occupant into the moving item's old position (if same 1x1 size).
            if (sourceFolder == null && moving.spanX == 1 && moving.spanY == 1) {
                val swapped = reposition(occupant, moving.container, moving.screen, moving.cellX, moving.cellY, moving.rank)
                val updated = baseState.items.map { if (it.id == occupant.id) swapped else it } + placed
                return stripEmptyTrailingPages(baseState.copy(items = updated))
            }
            // Otherwise push occupant to first vacant desktop cell on page 0.
            val desktopSpot = findVacantCell(baseState, preferredScreen = 0, spanX = 1, spanY = 1)
            val pushed = reposition(occupant, WorkspaceConstants.CONTAINER_DESKTOP, desktopSpot.screen, desktopSpot.cellX, desktopSpot.cellY, 0)
            val updated = baseState.items.map { if (it.id == occupant.id) pushed else it } + placed
            return stripEmptyTrailingPages(baseState.copy(items = updated))
        }

        // Desktop move: check conflicts and push aside displaced items cleanly.
        val placed = reposition(moving, WorkspaceConstants.CONTAINER_DESKTOP, normScreen, normX, normY, 0)
        val conflicts = baseState.items.filter { item ->
            item.container == WorkspaceConstants.CONTAINER_DESKTOP &&
                item.screen == normScreen &&
                rectsOverlap(normX, normY, placed.spanX, placed.spanY, item.cellX, item.cellY, item.spanX, item.spanY)
        }
        if (conflicts.isEmpty()) {
            return stripEmptyTrailingPages(baseState.copy(items = baseState.items + placed))
        }

        // Try pushing each conflicting item to the nearest vacant spot on the same screen.
        val relocated = pushConflictsAside(baseState, placed, conflicts)
        if (relocated != null) {
            return stripEmptyTrailingPages(relocated)
        }

        // Fallback when page is full: if single conflict of identical span and moving came from desktop/dock, swap.
        if (conflicts.size == 1 && sourceFolder == null) {
            val single = conflicts.first()
            if (single.spanX == moving.spanX && single.spanY == moving.spanY &&
                (moving.container == WorkspaceConstants.CONTAINER_DESKTOP || single !is WorkspaceItem.Widget)
            ) {
                val swapped = reposition(single, moving.container, moving.screen, moving.cellX, moving.cellY, moving.rank)
                val updated = baseState.items.map { if (it.id == single.id) swapped else it } + placed
                return stripEmptyTrailingPages(baseState.copy(items = updated))
            }
        }

        // Cannot fit without losing items -> revert cleanly.
        return state
    }

    /** Creates a folder by dropping [draggedAppId] onto [targetAppId]. */
    fun createFolder(
        state: WorkspaceState,
        targetAppId: Long,
        draggedAppId: Long,
        title: String = WorkspaceConstants.DEFAULT_FOLDER_TITLE,
    ): WorkspaceState {
        val target = state.items.firstOrNull { it.id == targetAppId } as? WorkspaceItem.App ?: return state
        val moved = moveItem(
            state = state,
            itemId = draggedAppId,
            targetContainer = target.container,
            targetScreen = target.screen,
            targetX = target.cellX,
            targetY = target.cellY,
            allowFolderMerge = true,
        )
        val createdFolder = moved.items.firstOrNull {
            it is WorkspaceItem.Folder && it.items.any { child -> child.id == targetAppId }
        } as? WorkspaceItem.Folder ?: return moved
        return if (title != createdFolder.title) renameFolder(moved, createdFolder.id, title) else moved
    }

    /** Renames [folderId] to [newTitle] (falls back to `"Folder"` if blank). */
    fun renameFolder(state: WorkspaceState, folderId: Long, newTitle: String): WorkspaceState {
        val clean = newTitle.trim().ifEmpty { WorkspaceConstants.DEFAULT_FOLDER_TITLE }
        return state.copy(
            items = state.items.map { item ->
                if (item is WorkspaceItem.Folder && item.id == folderId) item.copy(title = clean) else item
            },
        )
    }

    /**
     * Removes [appId] from [folderId].
     * Dissolves the folder into its single remaining app when `remaining.size == 1`
     * (matching Launcher3 `Folder.replaceFolderWithFinalItem`), or deletes the folder if empty.
     */
    fun removeFromFolder(state: WorkspaceState, folderId: Long, appId: Long): WorkspaceState =
        stripEmptyTrailingPages(extractFromFolder(state, folderId, appId))

    /**
     * Resizes [widgetId] to `(newCellX, newCellY, newSpanX, newSpanY)`, clamping to the widget's
     * min/max spans and grid dimensions, and pushing aside displaced items if possible.
     */
    fun resizeWidget(
        state: WorkspaceState,
        widgetId: Long,
        newCellX: Int,
        newCellY: Int,
        newSpanX: Int,
        newSpanY: Int,
    ): WorkspaceState {
        val widget = state.items.firstOrNull { it.id == widgetId } as? WorkspaceItem.Widget ?: return state
        val clampedSpanX = newSpanX.coerceIn(widget.minSpanX.coerceAtLeast(1), widget.maxSpanX.coerceAtMost(state.columns))
        val clampedSpanY = newSpanY.coerceIn(widget.minSpanY.coerceAtLeast(1), widget.maxSpanY.coerceAtMost(state.rows))
        val clampedX = newCellX.coerceIn(0, state.columns - clampedSpanX)
        val clampedY = newCellY.coerceIn(0, state.rows - clampedSpanY)

        if (clampedX == widget.cellX && clampedY == widget.cellY &&
            clampedSpanX == widget.spanX && clampedSpanY == widget.spanY
        ) {
            return state
        }

        val resized = widget.copy(
            cellX = clampedX,
            cellY = clampedY,
            spanX = clampedSpanX,
            spanY = clampedSpanY,
        )
        val withoutSelf = state.copy(items = state.items.filterNot { it.id == widgetId })
        val conflicts = withoutSelf.items.filter { item ->
            item.container == WorkspaceConstants.CONTAINER_DESKTOP &&
                item.screen == widget.screen &&
                rectsOverlap(clampedX, clampedY, clampedSpanX, clampedSpanY, item.cellX, item.cellY, item.spanX, item.spanY)
        }
        if (conflicts.isEmpty()) {
            return withoutSelf.copy(items = withoutSelf.items + resized)
        }
        return pushConflictsAside(withoutSelf, resized, conflicts) ?: state
    }

    /** Removes [itemId] (desktop app, dock app, widget, folder, or app inside a folder). */
    fun removeItem(state: WorkspaceState, itemId: Long): WorkspaceMutationResult {
        val parentFolder = state.findFolderContaining(itemId)
        if (parentFolder != null) {
            return WorkspaceMutationResult(removeFromFolder(state, parentFolder.id, itemId))
        }
        val target = state.items.firstOrNull { it.id == itemId } ?: return WorkspaceMutationResult(state)
        val removedWidgets = if (target is WorkspaceItem.Widget) listOf(target.appWidgetId) else emptyList()
        val remaining = state.items.filterNot { it.id == itemId }
        return WorkspaceMutationResult(
            state = stripEmptyTrailingPages(state.copy(items = remaining)),
            removedWidgetIds = removedWidgets,
        )
    }

    /**
     * Removes all items belonging to uninstalled [packageName] (and optional [userSerialNumber]),
     * dissolving any folders left with <= 1 app and returning any deleted widget IDs.
     */
    fun removePackage(
        state: WorkspaceState,
        packageName: String,
        userSerialNumber: Long? = null,
    ): WorkspaceMutationResult {
        val removedWidgets = mutableListOf<Int>()
        val updated = mutableListOf<WorkspaceItem>()

        for (item in state.items) {
            when (item) {
                is WorkspaceItem.App -> {
                    val matchesPkg = item.packageName == packageName &&
                        (userSerialNumber == null || item.userSerialNumber == userSerialNumber)
                    if (!matchesPkg) updated.add(item)
                }
                is WorkspaceItem.Widget -> {
                    if (item.providerPackage == packageName) {
                        removedWidgets.add(item.appWidgetId)
                    } else {
                        updated.add(item)
                    }
                }
                is WorkspaceItem.Folder -> {
                    val kept = item.items.filterNot { child ->
                        child.packageName == packageName &&
                            (userSerialNumber == null || child.userSerialNumber == userSerialNumber)
                    }
                    when (kept.size) {
                        0 -> { /* drop empty folder */ }
                        1 -> {
                            val sole = kept.first()
                            updated.add(
                                sole.copy(
                                    container = item.container,
                                    screen = item.screen,
                                    cellX = item.cellX,
                                    cellY = item.cellY,
                                    rank = item.rank,
                                ),
                            )
                        }
                        else -> updated.add(
                            item.copy(items = kept.mapIndexed { idx, app -> app.copy(rank = idx) }),
                        )
                    }
                }
            }
        }

        return WorkspaceMutationResult(
            state = stripEmptyTrailingPages(state.copy(items = updated)),
            removedWidgetIds = removedWidgets,
        )
    }

    private fun extractFromFolder(state: WorkspaceState, folderId: Long, appId: Long): WorkspaceState {
        val updated = mutableListOf<WorkspaceItem>()
        for (item in state.items) {
            if (item is WorkspaceItem.Folder && item.id == folderId) {
                val kept = item.items.filterNot { it.id == appId }
                when (kept.size) {
                    0 -> { /* drop empty folder */ }
                    1 -> {
                        val sole = kept.first()
                        updated.add(
                            sole.copy(
                                container = item.container,
                                screen = item.screen,
                                cellX = item.cellX,
                                cellY = item.cellY,
                                rank = item.rank,
                            ),
                        )
                    }
                    else -> updated.add(
                        item.copy(items = kept.mapIndexed { idx, app -> app.copy(rank = idx) }),
                    )
                }
            } else {
                updated.add(item)
            }
        }
        return state.copy(items = updated)
    }

    private fun pushConflictsAside(
        baseState: WorkspaceState,
        placed: WorkspaceItem,
        conflicts: List<WorkspaceItem>,
    ): WorkspaceState? {
        val conflictIds = conflicts.map { it.id }.toSet()
        var working = baseState.copy(
            items = baseState.items.filterNot { it.id in conflictIds } + placed,
        )
        // Relocate largest conflicting items first so multi-cell widgets find room reliably.
        val ordered = conflicts.sortedByDescending { it.spanX * it.spanY }
        for (item in ordered) {
            val spot = findNearestVacantOnScreen(
                state = working,
                screen = placed.screen,
                nearX = item.cellX,
                nearY = item.cellY,
                spanX = item.spanX,
                spanY = item.spanY,
            ) ?: return null
            working = working.copy(
                items = working.items + reposition(item, WorkspaceConstants.CONTAINER_DESKTOP, spot.screen, spot.cellX, spot.cellY, 0),
            )
        }
        return working
    }

    private fun stripEmptyTrailingPages(state: WorkspaceState): WorkspaceState {
        val usedScreens = state.items.asSequence()
            .filter { it.container == WorkspaceConstants.CONTAINER_DESKTOP }
            .map { it.screen }
            .toSortedSet()
        if (usedScreens.isEmpty()) return state
        // Keep page 0 always; compact any empty gap pages above 0 so pages remain contiguous.
        val mapping = HashMap<Int, Int>()
        mapping[0] = 0
        var nextScreen = 1
        for (screen in usedScreens) {
            if (screen > 0) {
                mapping[screen] = nextScreen++
            }
        }
        val needsRemap = mapping.any { (old, mapped) -> old != mapped }
        if (!needsRemap) return state
        val remapped = state.items.map { item ->
            if (item.container == WorkspaceConstants.CONTAINER_DESKTOP) {
                val mapped = mapping[item.screen] ?: item.screen
                reposition(item, item.container, mapped, item.cellX, item.cellY, item.rank)
            } else {
                item
            }
        }
        return state.copy(items = remapped)
    }

    private fun reposition(
        item: WorkspaceItem,
        container: Int,
        screen: Int,
        cellX: Int,
        cellY: Int,
        rank: Int,
    ): WorkspaceItem = when (item) {
        is WorkspaceItem.App -> item.copy(container = container, screen = screen, cellX = cellX, cellY = cellY, rank = rank)
        is WorkspaceItem.Folder -> item.copy(container = container, screen = screen, cellX = cellX, cellY = cellY, rank = rank)
        is WorkspaceItem.Widget -> item.copy(container = container, screen = screen, cellX = cellX, cellY = cellY)
    }

    private fun rectsOverlap(
        ax: Int,
        ay: Int,
        aw: Int,
        ah: Int,
        bx: Int,
        by: Int,
        bw: Int,
        bh: Int,
    ): Boolean = ax < bx + bw && ax + aw > bx && ay < by + bh && ay + ah > by
}
