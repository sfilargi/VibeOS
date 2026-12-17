/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.recents

import android.app.StatusBarManager
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.Locale
import org.vibeos.launcher.LauncherSystemUiController
import org.vibeos.launcher.LauncherWallpaperColorHints
import org.vibeos.launcher.SystemUiStateResolver
import org.vibeos.launcher.WallpaperContrastSpec
import org.vibeos.launcher.formatHomeTime
import org.vibeos.launcher.formatStatusDateCandidates
import org.vibeos.launcher.quickstep.FallbackRecentsHostCallbacks
import org.vibeos.launcher.quickstep.QuickStepController
import org.vibeos.launcher.rememberLiveClock
import org.vibeos.rams.design.StatusLineState

/**
 * Fallback Recents activity declared in framework `config_recentsComponentName`
 * (`org.vibeos.launcher/org.vibeos.launcher.recents.RecentsActivity`).
 *
 * When RamsLauncher holds `ROLE_HOME` (default VibeOS), Recents is hosted directly inside
 * [org.vibeos.launcher.MainActivity] with zero window switch. When a user selects a third-party
 * Home app, WM Shell launches this activity (`ACTIVITY_TYPE_RECENTS`) over the system wallpaper
 * with the same Recents scrim and wallpaper-hint contrast (matching AOSP Launcher3
 * `RecentsActivity.java:426-427` and stock OplusLauncher `oplauncher-manifest.txt:812-813`).
 */
class RecentsActivity : ComponentActivity(), FallbackRecentsHostCallbacks {

    private lateinit var quickStep: QuickStepController
    lateinit var wallpaperColorHints: LauncherWallpaperColorHints
        private set
    lateinit var systemUiController: LauncherSystemUiController
        private set

    @Volatile
    override var isActivityResumed: Boolean = false
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
        quickStep.attachFallbackRecentsHost(this)
        quickStep.recentsRepository.refreshAsync()

        setContent {
            val tasks by quickStep.recentsRepository.tasks.collectAsState()
            val thumbnails by quickStep.recentsRepository.thumbnails.collectAsState()
            val colorHints by wallpaperColorHints.colorHints.collectAsState()
            val supportsDarkText = WallpaperContrastSpec.supportsDarkText(colorHints)
            val config = LocalConfiguration.current
            val locale = remember(config) {
                val locales = config.locales
                if (!locales.isEmpty) locales[0] else Locale.getDefault()
            }
            val now = rememberLiveClock()
            val timeText = formatHomeTime(now)
            val dateCandidates = remember(now.toLocalDate(), locale) {
                formatStatusDateCandidates(now.toLocalDate(), locale)
            }

            RecentsOverlay(
                tasks = tasks,
                thumbnails = thumbnails,
                status = StatusLineState(
                    time = timeText,
                    date = dateCandidates.firstOrNull(),
                    shortDateCandidates = dateCandidates,
                ),
                dayOfMonth = now.dayOfMonth,
                supportsDarkText = supportsDarkText,
                onStatusClick = { expandControlsPanel() },
                onOpenTask = { entry ->
                    quickStep.recentsRepository.launchTask(entry)
                    finish()
                },
                onDismissTask = { entry ->
                    quickStep.recentsRepository.dismissTask(entry)
                    if (quickStep.recentsRepository.tasks.value.isEmpty()) {
                        dismissRecents(toHome = true)
                    }
                },
                onClearAll = {
                    quickStep.recentsRepository.clearAllTasks()
                    dismissRecents(toHome = true)
                },
                onClose = { dismissRecents(toHome = true) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        quickStep.recentsRepository.refreshAsync()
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
            quickStep.detachFallbackRecentsHost(this)
            quickStep.notifyOverviewShown(false)
        }
        super.onDestroy()
    }

    override fun dismissRecents(toHome: Boolean) {
        quickStep.notifyOverviewShown(false)
        if (toHome) {
            val homeIntent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(homeIntent)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to start HOME activity from RecentsActivity", e)
            }
        }
        finish()
    }

    override fun getDecorView(): View? = window?.decorView

    private fun expandControlsPanel() {
        try {
            getSystemService(StatusBarManager::class.java)?.expandSettingsPanel()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to expand controls panel from RecentsActivity", e)
        }
    }

    companion object {
        private const val TAG = "RamsRecentsActivity"
    }
}
