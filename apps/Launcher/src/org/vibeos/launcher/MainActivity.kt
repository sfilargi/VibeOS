/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.app.ActivityOptions
import android.app.StatusBarManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.vibeos.rams.ledger.LedgerSheet

/**
 * Primary HOME activity for RamsOS (`org.vibeos.launcher`).
 *
 * Owns `ROLE_HOME` via `android:priority="10"` while headless `Launcher3QuickStep` handles
 * system gesture navigation and Paper-styled Recents (Owner DECISION-4 Option A).
 */
class MainActivity : ComponentActivity() {

    /** Incremented on every `CATEGORY_HOME` intent so [LauncherRoot] returns to the Index. */
    private val homePresses = mutableIntStateOf(0)

    /** Incremented on `ACTION_ALL_APPS` intents to open the All apps sheet. */
    private val allAppsTriggers = mutableIntStateOf(0)

    internal lateinit var repository: InstalledAppsRepository
        private set

    /** Latest launcher layer state, read-only for tests and diagnostics. */
    var currentLayerState: LauncherLayerState = LauncherLayerState()
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Flat Paper surface with dark system bar icons, edge-to-edge under the cutout.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.statusBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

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

            LauncherRoot(
                primaryApps = primaryApps,
                allApps = allApps,
                layoutMode = layoutMode,
                homePresses = homePresses.intValue,
                allAppsTriggers = allAppsTriggers.intValue,
                onLaunchApp = { app, bounds -> launchFromTile(app, bounds) },
                onOpenControls = { expandControlsPanel() },
                onExpandNotifications = { expandNotificationsPanel() },
                catalogLoaded = catalogLoaded,
                privateSpace = privateSpace,
                onSetPrivateSpaceLocked = { lock -> repository.setPrivateSpaceLocked(lock) },
                onLayerStateChanged = { currentLayerState = it },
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

    override fun onDestroy() {
        if (::repository.isInitialized) {
            repository.stop()
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        when {
            HomeIntentClassifier.isAllAppsIntent(intent.action) -> {
                allAppsTriggers.intValue++
            }
            HomeIntentClassifier.isHomeResetIntent(intent.action, intent.categories) -> {
                homePresses.intValue++
            }
        }
    }

    private fun launchFromTile(app: InstalledApp, sourceBounds: Rect?) {
        val optionsBundle = sourceBounds?.let { bounds ->
            val decor = window.decorView
            val origin = IntArray(2)
            decor.getLocationOnScreen(origin)
            runCatching {
                ActivityOptions.makeClipRevealAnimation(
                    decor,
                    bounds.left - origin[0],
                    bounds.top - origin[1],
                    bounds.width().coerceAtLeast(1),
                    bounds.height().coerceAtLeast(1),
                ).toBundle()
            }.getOrNull()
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
        runCatching {
            getSystemService(StatusBarManager::class.java)?.expandSettingsPanel()
        }
    }

    private fun expandNotificationsPanel() {
        runCatching {
            getSystemService(StatusBarManager::class.java)?.expandNotificationsPanel()
        }
    }
}
