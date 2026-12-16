/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.vibeos.rams.design.RamsScreen
import java.time.ZoneId

/** Navigation routes inside RamsAppStore. */
sealed interface AppStoreRoute {
    data object Main : AppStoreRoute
    data object Search : AppStoreRoute
    data class AppDetail(val packageName: String, val backLabel: String, val returnToSearch: Boolean) : AppStoreRoute
    data object Deleted : AppStoreRoute
    data class DeletedApp(val packageName: String) : AppStoreRoute
    data object EraseConfirm : AppStoreRoute
}

/**
 * Main entry point for RamsAppStore (`org.vibeos.appstore`).
 * Fetches the verified F-Droid Index v2 catalog on open, and drives all 12 RamsOS App store screens.
 */
class AppStoreActivity : ComponentActivity() {

    private lateinit var repository: AppStoreRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repository = AppStoreRepository.createDefault(applicationContext)
        repository.loadInitialState()

        setContent {
            AppStoreRoot(
                repository = repository,
                onFinish = { finish() },
            )
        }
    }
}

@Composable
fun AppStoreRoot(
    repository: AppStoreRepository,
    onFinish: () -> Unit,
    autoRefreshOnOpen: Boolean = true,
    nowMillisProvider: () -> Long = { System.currentTimeMillis() },
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val uiState by repository.state.collectAsState()
    val scope = rememberCoroutineScope()

    var route by remember { mutableStateOf<AppStoreRoute>(AppStoreRoute.Main) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Installed, 1 = Updates
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        if (autoRefreshOnOpen) {
            scope.launch(Dispatchers.IO) {
                repository.refreshIndex()
            }
        }
    }

    val navigateBack: () -> Unit = {
        route = when (val r = route) {
            AppStoreRoute.Main -> {
                onFinish()
                AppStoreRoute.Main
            }
            AppStoreRoute.Search -> {
                searchQuery = ""
                AppStoreRoute.Main
            }
            is AppStoreRoute.AppDetail ->
                if (r.returnToSearch) AppStoreRoute.Search else AppStoreRoute.Main
            AppStoreRoute.Deleted -> AppStoreRoute.Main
            is AppStoreRoute.DeletedApp -> AppStoreRoute.Deleted
            AppStoreRoute.EraseConfirm -> AppStoreRoute.Deleted
        }
    }

    BackHandler(enabled = route != AppStoreRoute.Main) {
        navigateBack()
    }

    RamsScreen {
        when (val r = route) {
            AppStoreRoute.Main -> {
                if (selectedTab == 0) {
                    AppStoreInstalledContent(
                        installedApps = uiState.installedApps,
                        deletedApps = uiState.deletedApps,
                        onSearchTap = { route = AppStoreRoute.Search },
                        onSelectTab = { selectedTab = it },
                        onOpenApp = { pkg ->
                            route = AppStoreRoute.AppDetail(
                                packageName = pkg,
                                backLabel = "App store",
                                returnToSearch = false,
                            )
                        },
                        onOpenDeleted = { route = AppStoreRoute.Deleted },
                        onClose = onFinish,
                    )
                } else {
                    AppStoreUpdatesContent(
                        updates = uiState.updates,
                        automaticUpdates = uiState.automaticUpdates,
                        lastCheckedMillis = uiState.lastCheckedMillis,
                        nowMillis = nowMillisProvider(),
                        zone = zone,
                        onSearchTap = { route = AppStoreRoute.Search },
                        onSelectTab = { selectedTab = it },
                        onToggleAutomaticUpdates = { enabled ->
                            scope.launch(Dispatchers.IO) {
                                repository.setAutomaticUpdates(enabled)
                            }
                        },
                        onOpenApp = { pkg ->
                            route = AppStoreRoute.AppDetail(
                                packageName = pkg,
                                backLabel = "App store",
                                returnToSearch = false,
                            )
                        },
                        onUpdateAll = {
                            scope.launch(Dispatchers.IO) {
                                repository.updateAllManual()
                            }
                        },
                        onClose = onFinish,
                    )
                }
            }

            AppStoreRoute.Search -> {
                val installedSet = uiState.installedApps.map { it.packageName }.toSet()
                val rawMatches = remember(searchQuery, uiState.indexLoaded, uiState.installedApps) {
                    repository.search(searchQuery)
                }
                val rows = rawMatches.map { pkg ->
                    val installedRec = uiState.installedApps.firstOrNull { it.packageName == pkg.packageName }
                    val size = installedRec?.totalSizeBytes
                        ?: pkg.versions.firstOrNull()?.sizeBytes ?: 0L
                    SearchResultRow(
                        packageName = pkg.packageName,
                        name = pkg.name,
                        summary = pkg.summary,
                        sizeBytes = size,
                        installed = pkg.packageName in installedSet,
                    )
                }
                AppStoreSearchContent(
                    query = searchQuery,
                    results = rows,
                    onQueryChange = { searchQuery = it },
                    onOpenApp = { pkg ->
                        route = AppStoreRoute.AppDetail(
                            packageName = pkg,
                            backLabel = "Search",
                            returnToSearch = true,
                        )
                    },
                    onBack = navigateBack,
                    onClose = onFinish,
                )
            }

            is AppStoreRoute.AppDetail -> {
                val detail = repository.buildDetailState(r.packageName)
                if (detail == null) {
                    LaunchedEffect(r.packageName) { navigateBack() }
                } else {
                    AppStoreAppDetailContent(
                        detail = detail,
                        backDestination = r.backLabel,
                        onToggleReach = { kind, enabled ->
                            scope.launch(Dispatchers.IO) {
                                repository.toggleReach(r.packageName, kind, enabled)
                            }
                        },
                        onInstallOrUpdate = {
                            scope.launch(Dispatchers.IO) {
                                repository.installOrUpdate(r.packageName)
                            }
                        },
                        onStop = { repository.stopInstall(r.packageName) },
                        onDelete = {
                            scope.launch(Dispatchers.IO) {
                                if (repository.softDelete(r.packageName).isSuccess) {
                                    route = AppStoreRoute.Main
                                }
                            }
                        },
                        onBack = navigateBack,
                        onClose = onFinish,
                    )
                }
            }

            AppStoreRoute.Deleted -> {
                AppStoreDeletedContent(
                    deletedApps = uiState.deletedApps,
                    nowMillis = nowMillisProvider(),
                    zone = zone,
                    onOpenDeletedApp = { pkg -> route = AppStoreRoute.DeletedApp(pkg) },
                    onOpenErase = { route = AppStoreRoute.EraseConfirm },
                    onBack = navigateBack,
                    onClose = onFinish,
                )
            }

            is AppStoreRoute.DeletedApp -> {
                val record = uiState.deletedApps.firstOrNull { it.packageName == r.packageName }
                if (record == null) {
                    LaunchedEffect(r.packageName) { route = AppStoreRoute.Deleted }
                } else {
                    AppStoreDeletedAppContent(
                        app = record,
                        nowMillis = nowMillisProvider(),
                        zone = zone,
                        onPutBack = {
                            scope.launch(Dispatchers.IO) {
                                if (repository.putBack(r.packageName).isSuccess) {
                                    route = AppStoreRoute.Main
                                }
                            }
                        },
                        onBack = navigateBack,
                        onClose = onFinish,
                    )
                }
            }

            AppStoreRoute.EraseConfirm -> {
                AppStoreEraseContent(
                    deletedApps = uiState.deletedApps,
                    onConfirmErase = {
                        scope.launch(Dispatchers.IO) {
                            repository.eraseAllDeleted()
                            route = AppStoreRoute.Main
                        }
                    },
                    onBack = navigateBack,
                    onClose = onFinish,
                )
            }
        }
    }
}
