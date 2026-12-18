/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.app.ActivityOptions
import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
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
 * Primary unified HOME + Recents activity for VibeOS v5 (`org.vibeos.launcher`).
 *
 * Owns `ROLE_HOME` via `android:priority="10"` and coordinates directly with
 * [org.vibeos.launcher.quickstep.RamsTouchInteractionService] via [QuickStepController] so
 * bottom-edge gestures on Home stay in-process over the system wallpaper, and app-to-Home /
 * app-to-Recents transitions land cleanly over the wallpaper and scrim.
 */
class MainActivity : ComponentActivity(), HomeHostCallbacks {

    /** Incremented on every `CATEGORY_HOME` intent so [LauncherRoot] returns to Home. */
    private val homePresses = mutableIntStateOf(0)

    /** Incremented on `ACTION_ALL_APPS` intents to open the All apps drawer. */
    private val allAppsTriggers = mutableIntStateOf(0)

    /** True while in-window Recents is displayed over the dark scrim. */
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
        // Default VibeOS v5 wallpaper is pure #000000; system bar icons stay light on dark
        // surfaces and adapt to wallpaper HINT_SUPPORTS_DARK_TEXT on Home if a custom wallpaper
        // is set. All opaque v5 overlays (All apps, Communication) are #000000 so bar icons stay
        // light while open.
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
            val allApps by repository.allApps.collectAsState()
            val privateSpace by repository.privateSpace.collectAsState()
            val recentTasks by quickStep.recentsRepository.tasks.collectAsState()
            val recentThumbnails by quickStep.recentsRepository.thumbnails.collectAsState()

            LauncherRoot(
                allApps = allApps,
                homePresses = homePresses.intValue,
                allAppsTriggers = allAppsTriggers.intValue,
                onLaunchApp = { app, bounds -> launchFromTile(app, bounds) },
                onOpenHomeTarget = { target, bounds -> launchHomeTarget(target, allApps, bounds) },
                onExpandNotifications = { expandNotificationsPanel() },
                onCallPerson = { person -> callPerson(person, allApps) },
                onMessagePerson = { person -> messagePerson(person, allApps) },
                onOpenPerson = { person -> openPerson(person, allApps) },
                transparentHome = true,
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
        val hasOpaqueDarkOverlay =
            state.drawerOpen || state.ledgerOpen || state.activePlaceName != null
        if (hasOpaqueDarkOverlay) {
            // VibeOS v5 overlays are pure #000000: keep system bar icons light (isLight = false).
            systemUiController.updateUiState(SystemUiStateResolver.UI_STATE_SCRIM_VIEW, isLight = false)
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

    private fun launchHomeTarget(
        target: HomeAppTarget,
        allApps: List<InstalledApp>,
        sourceBounds: Rect?,
    ) {
        val installed = HomeAppTarget.resolveInstalledApp(target, allApps)
        if (installed != null) {
            launchFromTile(installed, sourceBounds)
            return
        }
        val options = buildClipRevealOptions(sourceBounds)
        for (intent in target.fallbackIntents()) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(intent, options)
                return
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "Fallback intent ${intent.action} unavailable for Home target ${target.name}", e)
            } catch (e: SecurityException) {
                Log.w(TAG, "Fallback intent ${intent.action} denied for Home target ${target.name}", e)
            }
        }
        Log.w(TAG, "No launchable app or fallback intent found for Home target ${target.name}")
    }

    private fun callPerson(person: CommunicationPerson, allApps: List<InstalledApp>) {
        val number = person.phoneNumber
        if (!number.isNullOrBlank()) {
            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(dialIntent)
                return
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to start ACTION_DIAL for ${person.name}", e)
            }
        }
        launchHomeTarget(HomeAppTarget.Phone, allApps, null)
    }

    private fun messagePerson(person: CommunicationPerson, allApps: List<InstalledApp>) {
        val number = person.phoneNumber
        if (!number.isNullOrBlank()) {
            val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(smsIntent)
                return
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to start ACTION_SENDTO for ${person.name}", e)
            }
        }
        launchHomeTarget(HomeAppTarget.Messages, allApps, null)
    }

    private fun openPerson(person: CommunicationPerson, allApps: List<InstalledApp>) {
        val uri = person.contactUri
        if (uri != null) {
            val viewIntent = Intent(Intent.ACTION_VIEW, uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(viewIntent)
                return
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to open contact ${person.name}", e)
            }
        }
        launchHomeTarget(HomeAppTarget.Contacts, allApps, null)
    }

    private fun buildClipRevealOptions(sourceBounds: Rect?): Bundle? = sourceBounds?.let { bounds ->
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

    private fun launchFromTile(app: InstalledApp, sourceBounds: Rect?) {
        val optionsBundle = buildClipRevealOptions(sourceBounds)
        if (!repository.launch(app, sourceBounds, optionsBundle)) {
            Log.w(TAG, "Launch failed for ${app.componentName.flattenToShortString()}; refreshing catalog")
            repository.refresh()
        }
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

    companion object {
        private const val TAG = "RamsLauncher"
    }
}
