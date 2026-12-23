/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.workspace

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.vibeos.launcher.InstalledApp

/**
 * Reactive repository for the free-placement home screen workspace, backed by
 * [WorkspaceDatabase] (`favorites` SQLite table).
 *
 * - Loads persisted state immediately on [load] (or seeds from installed apps on first run).
 * - Persists every mutation atomically to SQLite.
 * - Cleans up uninstalled packages (apps + folder dissolve + widgets) and notifies
 *   [onDeleteAppWidgetId] whenever a widget row is removed so `AppWidgetHost` releases its ID.
 */
class WorkspaceRepository(
    private val database: WorkspaceDatabase,
    private val onDeleteAppWidgetId: (Int) -> Unit = {},
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow(WorkspaceState())
    val state: StateFlow<WorkspaceState> = _state.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private var seeded: Boolean = false
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val lock = Any()

    constructor(
        context: Context,
        onDeleteAppWidgetId: (Int) -> Unit = {},
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : this(WorkspaceDatabase(context), onDeleteAppWidgetId, ioDispatcher)

    /** Synchronously loads persisted favorites from SQLite (fast local DB read). */
    fun load() {
        synchronized(lock) {
            seeded = database.isSeeded()
            _state.value = database.loadWorkspace()
            _loaded.value = true
        }
    }

    /**
     * Reconciles the workspace against the latest [installedApps] catalog:
     * - On first run (`!seeded`), seeds the default layout from today's 4 home rows (minus
     *   the Communication entry) once [installedApps] is non-empty.
     * - On subsequent runs, points items whose activity moved at the package's current launcher
     *   activity ([WorkspaceGridEngine.repointMovedActivities]) and removes any app items whose
     *   package is no longer installed in that profile (matching Launcher3's
     *   `PackageUpdatedTask` cleanup).
     */
    fun syncWithInstalledApps(installedApps: List<InstalledApp>) {
        val removedWidgets = mutableListOf<Int>()
        val snapshotToSave: WorkspaceState?
        synchronized(lock) {
            if (!_loaded.value) {
                seeded = database.isSeeded()
                _state.value = database.loadWorkspace()
                _loaded.value = true
            }
            if (!seeded) {
                if (installedApps.isEmpty()) return
                val seededState = WorkspaceGridEngine.seedDefaultWorkspace(
                    installedApps = installedApps.map { it.toSpec() },
                )
                seeded = true
                _state.value = seededState
                snapshotToSave = seededState
            } else {
                // Only prune uninstalled packages when the catalog is populated (never wipe on empty Direct Boot).
                if (installedApps.isEmpty()) return
                val installedKeys = installedApps.mapTo(HashSet()) { it.packageName to it.userSerialNumber }
                val installedPkgs = installedApps.mapTo(HashSet()) { it.packageName }
                val before = _state.value
                var current = WorkspaceGridEngine.repointMovedActivities(before, installedApps.map { it.toSpec() })
                val missing = linkedSetOf<Pair<String, Long>>()
                fun inspectApp(app: WorkspaceItem.App) {
                    if (app.intentAction != null) {
                        if (app.packageName !in installedPkgs) {
                            missing.add(app.packageName to app.userSerialNumber)
                        }
                    } else if ((app.packageName to app.userSerialNumber) !in installedKeys) {
                        missing.add(app.packageName to app.userSerialNumber)
                    }
                }
                for (item in current.items) {
                    when (item) {
                        is WorkspaceItem.App -> inspectApp(item)
                        is WorkspaceItem.Folder -> item.items.forEach(::inspectApp)
                        is WorkspaceItem.Widget -> Unit
                    }
                }
                if (missing.isEmpty() && current == before) return
                for ((pkg, serial) in missing) {
                    val res = WorkspaceGridEngine.removePackage(current, pkg, serial)
                    current = res.state
                    removedWidgets.addAll(res.removedWidgetIds)
                }
                _state.value = current
                snapshotToSave = current
            }
        }
        removedWidgets.forEach(onDeleteAppWidgetId)
        if (snapshotToSave != null) {
            persistAsync(snapshotToSave)
        }
    }

    /** Explicitly handles an Android `PACKAGE_REMOVED` callback for [packageName]. */
    fun onPackageRemoved(packageName: String, userSerialNumber: Long? = null) {
        mutate { current ->
            WorkspaceGridEngine.removePackage(current, packageName, userSerialNumber)
        }
    }

    fun addApp(
        app: InstalledApp,
        targetContainer: Int = WorkspaceConstants.CONTAINER_DESKTOP,
        preferredScreen: Int = 0,
        preferredX: Int? = null,
        preferredY: Int? = null,
        allowFolderMerge: Boolean = false,
    ) {
        mutateState { current ->
            WorkspaceGridEngine.addApp(
                state = current,
                app = app.toSpec(),
                targetContainer = targetContainer,
                preferredScreen = preferredScreen,
                preferredX = preferredX,
                preferredY = preferredY,
                allowFolderMerge = allowFolderMerge,
            )
        }
    }

    fun addWidget(
        appWidgetId: Int,
        providerPackage: String,
        providerClass: String,
        label: String,
        spanX: Int,
        spanY: Int,
        minSpanX: Int = 1,
        minSpanY: Int = 1,
        maxSpanX: Int = WorkspaceConstants.DEFAULT_COLUMNS,
        maxSpanY: Int = WorkspaceConstants.DEFAULT_ROWS,
        preferredScreen: Int = 0,
        preferredX: Int? = null,
        preferredY: Int? = null,
    ) {
        mutateState { current ->
            WorkspaceGridEngine.addWidget(
                state = current,
                appWidgetId = appWidgetId,
                providerPackage = providerPackage,
                providerClass = providerClass,
                label = label,
                spanX = spanX,
                spanY = spanY,
                minSpanX = minSpanX,
                minSpanY = minSpanY,
                maxSpanX = maxSpanX,
                maxSpanY = maxSpanY,
                preferredScreen = preferredScreen,
                preferredX = preferredX,
                preferredY = preferredY,
            )
        }
    }

    fun moveItem(
        itemId: Long,
        targetContainer: Int,
        targetScreen: Int,
        targetX: Int,
        targetY: Int,
        allowFolderMerge: Boolean = false,
    ) {
        mutateState { current ->
            WorkspaceGridEngine.moveItem(
                state = current,
                itemId = itemId,
                targetContainer = targetContainer,
                targetScreen = targetScreen,
                targetX = targetX,
                targetY = targetY,
                allowFolderMerge = allowFolderMerge,
            )
        }
    }

    fun renameFolder(folderId: Long, newTitle: String) {
        mutateState { current ->
            WorkspaceGridEngine.renameFolder(current, folderId, newTitle)
        }
    }

    fun removeFromFolder(folderId: Long, appId: Long) {
        mutateState { current ->
            WorkspaceGridEngine.removeFromFolder(current, folderId, appId)
        }
    }

    fun resizeWidget(
        widgetId: Long,
        newCellX: Int,
        newCellY: Int,
        newSpanX: Int,
        newSpanY: Int,
    ) {
        mutateState { current ->
            WorkspaceGridEngine.resizeWidget(current, widgetId, newCellX, newCellY, newSpanX, newSpanY)
        }
    }

    fun removeItem(itemId: Long) {
        mutate { current -> WorkspaceGridEngine.removeItem(current, itemId) }
    }

    /** Closes the DB and cancels background writers. */
    fun close() {
        scope.cancel()
        database.close()
    }

    private fun mutateState(transform: (WorkspaceState) -> WorkspaceState) {
        mutate { current -> WorkspaceMutationResult(transform(current)) }
    }

    private fun mutate(transform: (WorkspaceState) -> WorkspaceMutationResult) {
        val result: WorkspaceMutationResult
        synchronized(lock) {
            val before = _state.value
            result = transform(before)
            if (result.state == before && result.removedWidgetIds.isEmpty()) return
            seeded = true
            _state.value = result.state
        }
        result.removedWidgetIds.forEach(onDeleteAppWidgetId)
        persistAsync(result.state)
    }

    private fun persistAsync(snapshot: WorkspaceState) {
        if (ioDispatcher == Dispatchers.Unconfined) {
            saveSafely(snapshot)
        } else {
            scope.launch { saveSafely(snapshot) }
        }
    }

    private fun saveSafely(snapshot: WorkspaceState) {
        synchronized(lock) {
            try {
                database.saveWorkspace(snapshot, markSeeded = true)
            } catch (e: RuntimeException) {
                Log.e(TAG, "Failed to persist workspace favorites", e)
            }
        }
    }

    companion object {
        private const val TAG = "WorkspaceRepository"
    }
}
