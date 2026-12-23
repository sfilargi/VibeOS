/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Navigation routes inside VibeAppStore. */
sealed interface AppStoreRoute {
    data object Main : AppStoreRoute
    data object Search : AppStoreRoute
    data class AppDetail(val packageName: String, val backLabel: String, val returnToSearch: Boolean) : AppStoreRoute
    data object Deleted : AppStoreRoute
    data class DeletedApp(val packageName: String) : AppStoreRoute
    data object EraseConfirm : AppStoreRoute
}

/**
 * Main entry point for VibeAppStore (`org.vibeos.appstore`).
 * Fetches the verified F-Droid Index v2 catalog on open, and drives all 12 VibeOS v5 App store screens.
 */
class AppStoreActivity : ComponentActivity() {

    private lateinit var repository: AppStoreRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        repository = AppStoreRepository.createDefault(applicationContext)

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
        withContext(Dispatchers.IO) {
            repository.loadInitialState()
            if (autoRefreshOnOpen) {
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

    VibeTheme {
        when (val r = route) {
            AppStoreRoute.Main -> {
                if (selectedTab == 0) {
                    AppStoreInstalledContent(
                        installedApps = uiState.installedApps,
                        deletedApps = uiState.deletedApps,
                        repoErrors = uiState.repoErrorMessages,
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
                        isRefreshing = uiState.isRefreshing,
                        indexLoaded = uiState.indexLoaded,
                        repoErrors = uiState.repoErrorMessages,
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
                val rows = remember(searchQuery, uiState.catalogRevision, uiState.installedApps) {
                    repository.searchRows(searchQuery)
                }
                AppStoreSearchContent(
                    query = searchQuery,
                    results = rows,
                    indexLoaded = uiState.indexLoaded,
                    isRefreshing = uiState.isRefreshing,
                    repoErrors = uiState.repoErrorMessages,
                    onQueryChange = { searchQuery = it },
                    onOpenApp = { pkg ->
                        route = AppStoreRoute.AppDetail(
                            packageName = pkg,
                            backLabel = "Search",
                            returnToSearch = true,
                        )
                    },
                    onBack = navigateBack,
                )
            }

            is AppStoreRoute.AppDetail -> {
                // Built from the collected uiState (not the repository's current value), so
                // this branch recomposes when a reach toggle or install progress changes it.
                val detail = repository.buildDetailState(r.packageName, uiState)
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
                            scope.launch {
                                val deleted = withContext(Dispatchers.IO) {
                                    repository.softDelete(r.packageName).isSuccess
                                }
                                if (deleted) {
                                    route = AppStoreRoute.Main
                                }
                            }
                        },
                        onBack = navigateBack,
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
                            scope.launch {
                                val restored = withContext(Dispatchers.IO) {
                                    repository.putBack(r.packageName).isSuccess
                                }
                                if (restored) {
                                    route = AppStoreRoute.Main
                                }
                            }
                        },
                        onBack = navigateBack,
                    )
                }
            }

            AppStoreRoute.EraseConfirm -> {
                AppStoreEraseContent(
                    deletedApps = uiState.deletedApps,
                    onConfirmErase = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                repository.eraseAllDeleted()
                            }
                            route = AppStoreRoute.Main
                        }
                    },
                    onBack = navigateBack,
                )
            }
        }
    }
}
