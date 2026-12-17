/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.app.ActivityOptions
import android.app.StatusBarManager
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.vibeos.launcher.quickstep.HomeHostCallbacks
import org.vibeos.launcher.quickstep.QuickStepController
import org.vibeos.rams.ledger.LedgerSheet

/**
 * Primary unified HOME + Recents activity for RamsOS (`org.vibeos.launcher`).
 *
 * Owns `ROLE_HOME` via `android:priority="10"` and coordinates directly with
 * [org.vibeos.launcher.quickstep.RamsTouchInteractionService] via [QuickStepController] so
 * bottom-edge gestures on Home stay in-process over the system wallpaper, and app-to-Home /
 * app-to-Recents transitions land cleanly over the wallpaper and scrim.
 */
class MainActivity : ComponentActivity(), HomeHostCallbacks {

    /** Incremented on every `CATEGORY_HOME` intent so [LauncherRoot] returns to the Index. */
    private val homePresses = mutableIntStateOf(0)

    /** Incremented on `ACTION_ALL_APPS` intents to open the All apps sheet. */
    private val allAppsTriggers = mutableIntStateOf(0)

    /** True while in-window Recents is displayed over the wallpaper scrim. */
    private val recentsVisible = mutableStateOf(false)

    @Volatile
    override var isActivityResumed: Boolean = false
        private set

    override val isRecentsOpen: Boolean
        get() = recentsVisible.value

    override val hasOpenLayer: Boolean
        get() = !currentLayerState.isAtHome && !recentsVisible.value

    internal lateinit var repository: InstalledAppsRepository
        private set

    lateinit var wallpaperColorHints: LauncherWallpaperColorHints
        private set

    lateinit var systemUiController: LauncherSystemUiController
        private set

    private lateinit var quickStep: QuickStepController

    /** Latest launcher layer state, read-only for tests and diagnostics. */
    var currentLayerState: LauncherLayerState = LauncherLayerState()
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Transparent edge-to-edge window over the system wallpaper (Theme.RamsLauncher.Home).
        // System bar icon contrast follows wallpaper HINT_SUPPORTS_DARK_TEXT on Home/Recents
        // and flips to light bars (dark icons) when an opaque Paper overlay is open, matching
        // Launcher3 Launcher.java:506-507 / ScrimView.java:125 and stock OplusLauncher
        // Launcher.java:2599 / OplusAllAppsTransitionController.java:1030.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.statusBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        systemUiController = LauncherSystemUiController(window)
        wallpaperColorHints = LauncherWallpaperColorHints(this) { hints ->
            systemUiController.updateUiState(
                SystemUiStateResolver.UI_STATE_BASE_WINDOW,
                WallpaperContrastSpec.supportsDarkText(hints),
            )
        }
        systemUiController.updateUiState(
            SystemUiStateResolver.UI_STATE_BASE_WINDOW,
            wallpaperColorHints.supportsDarkText,
        )
        wallpaperColorHints.start()

        quickStep = QuickStepController.get(this)
        quickStep.attachHomeHost(this)

        // Bind LauncherApps on this Activity so startMainActivity receives the activity token.
        repository = InstalledAppsRepository(
            source = SystemLauncherAppsSource(this),
            store = PrimaryToolsStore(this),
        )
        repository.start()

        if (HomeIntentClassifier.isAllAppsIntent(intent?.action)) {
            allAppsTriggers.intValue++
        }

        setContent {
            val primaryApps by repository.primaryApps.collectAsState()
            val allApps by repository.allApps.collectAsState()
            val layoutMode by repository.layoutMode.collectAsState()
            val privateSpace by repository.privateSpace.collectAsState()
            val catalogLoaded by repository.catalogLoaded.collectAsState()
            val recentTasks by quickStep.recentsRepository.tasks.collectAsState()
            val recentThumbnails by quickStep.recentsRepository.thumbnails.collectAsState()
            val colorHints by wallpaperColorHints.colorHints.collectAsState()
            val supportsDarkText = WallpaperContrastSpec.supportsDarkText(colorHints)

            LauncherRoot(
                primaryApps = primaryApps,
                allApps = allApps,
                layoutMode = layoutMode,
                homePresses = homePresses.intValue,
                allAppsTriggers = allAppsTriggers.intValue,
                onLaunchApp = { app, bounds -> launchFromTile(app, bounds) },
                onOpenControls = { expandControlsPanel() },
                onExpandNotifications = { expandNotificationsPanel() },
                supportsDarkText = supportsDarkText,
                catalogLoaded = catalogLoaded,
                privateSpace = privateSpace,
                onSetPrivateSpaceLocked = { lock -> repository.setPrivateSpaceLocked(lock) },
                onLayerStateChanged = { state ->
                    currentLayerState = state
                    updateOverlaySystemBarContrast(state)
                },
                recentsOpen = recentsVisible.value,
                recentTasks = recentTasks,
                recentThumbnails = recentThumbnails,
                onOpenRecentTask = { entry ->
                    recentsVisible.value = false
                    quickStep.notifyOverviewShown(false)
                    quickStep.recentsRepository.launchTask(entry)
                },
                onDismissRecentTask = { entry ->
                    quickStep.recentsRepository.dismissTask(entry)
                    if (quickStep.recentsRepository.tasks.value.isEmpty()) {
                        closeRecents()
                        quickStep.notifyOverviewShown(false)
                    }
                },
                onClearAllRecents = {
                    quickStep.recentsRepository.clearAllTasks()
                    closeRecents()
                    quickStep.notifyOverviewShown(false)
                },
                onCloseRecents = {
                    closeRecents()
                    quickStep.notifyOverviewShown(false)
                },
                ledgerSheet = { ledger, onClose ->
                    LedgerSheet(
                        drawer = ledger,
                        onClose = onClose,
                        onStatusClick = { expandControlsPanel() },
                    )
                },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        repository.refresh()
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
    }

    override fun onPause() {
        isActivityResumed = false
        super.onPause()
    }

    override fun onDestroy() {
        if (::wallpaperColorHints.isInitialized) {
            wallpaperColorHints.stop()
        }
        if (::quickStep.isInitialized) {
            quickStep.detachHomeHost(this)
        }
        if (::repository.isInitialized) {
            repository.stop()
        }
        super.onDestroy()
    }

    private fun updateOverlaySystemBarContrast(state: LauncherLayerState) {
        if (!::systemUiController.isInitialized) return
        val hasOpaquePaperOverlay =
            state.drawerOpen || state.ledgerOpen || state.activePlaceName != null
        if (hasOpaquePaperOverlay) {
            systemUiController.updateUiState(SystemUiStateResolver.UI_STATE_SCRIM_VIEW, isLight = true)
        } else {
            systemUiController.updateUiState(SystemUiStateResolver.UI_STATE_SCRIM_VIEW, 0)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        when {
            HomeIntentClassifier.isAllAppsIntent(intent.action) -> {
                recentsVisible.value = false
                allAppsTriggers.intValue++
            }
            HomeIntentClassifier.isHomeResetIntent(intent.action, intent.categories) -> {
                recentsVisible.value = false
                if (::quickStep.isInitialized) {
                    quickStep.notifyOverviewShown(false)
                }
                homePresses.intValue++
            }
        }
    }

    override fun openRecents(previousAppTaskId: Int) {
        runOnUiThread {
            recentsVisible.value = true
        }
    }

    override fun closeRecents() {
        runOnUiThread {
            recentsVisible.value = false
        }
    }

    override fun resetToHome() {
        runOnUiThread {
            recentsVisible.value = false
            homePresses.intValue++
        }
    }

    override fun getDecorView(): View? = window?.decorView

    private fun launchFromTile(app: InstalledApp, sourceBounds: Rect?) {
        val optionsBundle = sourceBounds?.let { bounds ->
            val decor = window.decorView
            val origin = IntArray(2)
            decor.getLocationOnScreen(origin)
            try {
                ActivityOptions.makeClipRevealAnimation(
                    decor,
                    bounds.left - origin[0],
                    bounds.top - origin[1],
                    bounds.width().coerceAtLeast(1),
                    bounds.height().coerceAtLeast(1),
                ).toBundle()
            } catch (e: RuntimeException) {
                Log.w(TAG, "makeClipRevealAnimation failed", e)
                null
            }
        }
        if (!repository.launch(app, sourceBounds, optionsBundle)) {
            Log.w(TAG, "Launch failed for ${app.componentName.flattenToShortString()}; refreshing catalog")
            repository.refresh()
        }
    }

    companion object {
        private const val TAG = "RamsLauncher"
    }

    private fun expandControlsPanel() {
        try {
            getSystemService(StatusBarManager::class.java)?.expandSettingsPanel()
        } catch (e: RuntimeException) {
            Log.w(TAG, "expandSettingsPanel failed", e)
        }
    }

    private fun expandNotificationsPanel() {
        try {
            getSystemService(StatusBarManager::class.java)?.expandNotificationsPanel()
        } catch (e: RuntimeException) {
            Log.w(TAG, "expandNotificationsPanel failed", e)
        }
    }
}
