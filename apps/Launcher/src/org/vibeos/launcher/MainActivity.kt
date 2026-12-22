/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.app.ActivityOptions
import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.UserManager
import android.provider.Settings as AndroidSettings
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.vibeos.launcher.notifications.NotificationDotController
import org.vibeos.launcher.quickstep.HomeHostCallbacks
import org.vibeos.launcher.quickstep.QuickStepController
import org.vibeos.launcher.search.ContactSearchResult
import org.vibeos.launcher.search.SettingsSearchResult
import org.vibeos.launcher.widgets.PendingWidgetAdd
import org.vibeos.launcher.widgets.SystemWidgetManagerFacade
import org.vibeos.launcher.widgets.WidgetManagerFacade
import org.vibeos.launcher.widgets.WidgetProviderItem
import org.vibeos.launcher.workspace.UninstallSpec
import org.vibeos.launcher.workspace.WorkspaceItem
import org.vibeos.launcher.workspace.WorkspaceRepository

/**
 * Primary unified HOME + Recents activity for VibeOS v5.1 (`org.vibeos.launcher`).
 *
 * Owns `ROLE_HOME` via `android:priority="10"`, hosts the free-placement workspace
 * ([WorkspaceRepository]), Android AppWidget host ([SystemWidgetManagerFacade]), on-device
 * universal search (apps, contacts, Settings), and coordinates directly with
 * [org.vibeos.launcher.quickstep.VibeTouchInteractionService] via [QuickStepController].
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

    internal lateinit var workspaceRepository: WorkspaceRepository
        private set

    internal lateinit var widgetHost: WidgetManagerFacade
        private set

    internal lateinit var notificationDotController: NotificationDotController
        private set

    private var packageRemovedHandle: AutoCloseable? = null
    private lateinit var themedIcons: LauncherAppsThemedIconSource
    private var pendingWidgetAdd: PendingWidgetAdd? = null

    lateinit var wallpaperColorHints: LauncherWallpaperColorHints
        private set

    lateinit var systemUiController: LauncherSystemUiController
        private set

    private lateinit var quickStep: QuickStepController

    /** Latest launcher layer state, read-only for tests and diagnostics. */
    var currentLayerState: LauncherLayerState = LauncherLayerState()
        private set

    private val bindWidgetLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val pending = pendingWidgetAdd ?: return@registerForActivityResult
            if (result.resultCode == RESULT_OK) {
                completeWidgetBindOrConfigure(pending)
            } else {
                widgetHost.deleteAppWidgetId(pending.appWidgetId)
                pendingWidgetAdd = null
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        // Show the status bar on Home so the first swipe from the top reaches SystemUI
        // Dual Shade directly (left half -> Notifications shade, right half -> Control center).
        WindowCompat.getInsetsController(window, window.decorView).apply {
            show(WindowInsetsCompat.Type.statusBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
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

        widgetHost = SystemWidgetManagerFacade(this)
        workspaceRepository = WorkspaceRepository(
            context = this,
            onDeleteAppWidgetId = { id -> widgetHost.deleteAppWidgetId(id) },
        )
        workspaceRepository.load()

        repository = InstalledAppsRepository(
            source = SystemLauncherAppsSource(this),
            store = PrimaryToolsStore(this),
        )
        packageRemovedHandle = repository.addPackageRemovedListener { pkg, serial ->
            workspaceRepository.onPackageRemoved(pkg, serial)
        }
        repository.start()

        themedIcons = LauncherAppsThemedIconSource(this)
        themedIcons.start()

        notificationDotController = NotificationDotController(this)
        notificationDotController.start()

        if (HomeIntentClassifier.isAllAppsIntent(intent?.action)) {
            allAppsTriggers.intValue++
        }

        setContent {
            val allApps by repository.allApps.collectAsState()
            val catalogLoaded by repository.catalogLoaded.collectAsState()
            val workspace by workspaceRepository.state.collectAsState()
            val notificationDots by notificationDotController.repository.state.collectAsState()
            val privateSpace by repository.privateSpace.collectAsState()
            val recentTasks by quickStep.recentsRepository.tasks.collectAsState()
            val recentThumbnails by quickStep.recentsRepository.thumbnails.collectAsState()

            LaunchedEffect(allApps, catalogLoaded) {
                if (catalogLoaded) {
                    workspaceRepository.syncWithInstalledApps(allApps)
                }
            }

            CompositionLocalProvider(LocalThemedIconSource provides themedIcons) {
            LauncherRoot(
                allApps = allApps,
                homePresses = homePresses.intValue,
                allAppsTriggers = allAppsTriggers.intValue,
                workspace = workspace,
                notificationDots = notificationDots,
                onLaunchApp = { app, bounds -> launchFromTile(app, bounds) },
                onLaunchWorkspaceApp = { item, bounds -> launchWorkspaceApp(item, allApps, bounds) },
                onOpenAppInfo = { item -> openAppInfo(item, allApps) },
                canUninstall = { item -> canUninstall(item, allApps) },
                onUninstallApp = { item -> uninstallApp(item, allApps) },
                onMoveItem = { itemId, container, screen, x, y, merge ->
                    workspaceRepository.moveItem(itemId, container, screen, x, y, merge)
                },
                onRemoveItem = { itemId -> workspaceRepository.removeItem(itemId) },
                onRenameFolder = { folderId, title -> workspaceRepository.renameFolder(folderId, title) },
                onRemoveFromFolder = { folderId, appId -> workspaceRepository.removeFromFolder(folderId, appId) },
                onDropDrawerApp = { app, container, screen, x, y, merge ->
                    workspaceRepository.addApp(app, container, screen, x, y, merge)
                },
                onResizeWidget = { widgetId, cellX, cellY, spanX, spanY ->
                    workspaceRepository.resizeWidget(widgetId, cellX, cellY, spanX, spanY)
                },
                widgetProvidersProvider = { widgetHost.getInstalledProviders() },
                onSelectWidgetToAdd = { provider, screen -> startAddWidgetFlow(provider, screen) },
                onOpenWallpaper = { openWallpaperPicker() },
                onCallContact = { contact -> callContact(contact) },
                onMessageContact = { contact -> messageContact(contact) },
                onOpenContact = { contact -> openContact(contact) },
                onOpenSetting = { page -> openSettingPage(page) },
                widgetViewFactory = { widgetId, provider, widthDp, heightDp ->
                    widgetHost.createHostView(this@MainActivity, widgetId, provider, widthDp, heightDp)
                },
                onUpdateWidgetViewSize = { view, widthDp, heightDp ->
                    widgetHost.updateHostViewSize(view, widthDp, heightDp)
                },
                onExpandNotifications = { expandNotificationsPanel() },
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
            )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        widgetHost.startListening()
        repository.refresh()
        if (::notificationDotController.isInitialized) {
            notificationDotController.syncBadgingSetting()
        }
    }

    override fun onStop() {
        widgetHost.stopListening()
        super.onStop()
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
        packageRemovedHandle?.close()
        packageRemovedHandle = null
        if (::wallpaperColorHints.isInitialized) {
            wallpaperColorHints.stop()
        }
        if (::quickStep.isInitialized) {
            quickStep.detachHomeHost(this)
        }
        if (::repository.isInitialized) {
            repository.stop()
        }
        if (::themedIcons.isInitialized) {
            themedIcons.stop()
        }
        if (::notificationDotController.isInitialized) {
            notificationDotController.stop()
        }
        if (::workspaceRepository.isInitialized) {
            workspaceRepository.close()
        }
        super.onDestroy()
    }

    @Deprecated("Required for AppWidgetHost.startAppWidgetConfigureActivityForResult")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SystemWidgetManagerFacade.REQUEST_CONFIGURE_APPWIDGET) {
            val pending = pendingWidgetAdd ?: return
            pendingWidgetAdd = null
            if (resultCode == RESULT_OK) {
                commitWidgetToWorkspace(pending)
            } else {
                widgetHost.deleteAppWidgetId(pending.appWidgetId)
            }
        }
    }

    private fun startAddWidgetFlow(provider: WidgetProviderItem, targetScreen: Int) {
        val appWidgetId = widgetHost.allocateAppWidgetId()
        val pending = PendingWidgetAdd(
            appWidgetId = appWidgetId,
            provider = provider,
            targetScreen = targetScreen,
        )
        pendingWidgetAdd = pending
        if (widgetHost.bindAppWidgetIdIfAllowed(appWidgetId, provider.provider)) {
            completeWidgetBindOrConfigure(pending)
        } else {
            val bindIntent = widgetHost.createBindIntent(appWidgetId, provider.provider)
            try {
                bindWidgetLauncher.launch(bindIntent)
            } catch (e: RuntimeException) {
                Log.w(TAG, "ACTION_APPWIDGET_BIND failed for ${provider.provider}", e)
                widgetHost.deleteAppWidgetId(appWidgetId)
                pendingWidgetAdd = null
            }
        }
    }

    private fun completeWidgetBindOrConfigure(pending: PendingWidgetAdd) {
        if (pending.provider.needsConfigure()) {
            val started = widgetHost.startConfigureActivity(
                activity = this,
                appWidgetId = pending.appWidgetId,
                requestCode = SystemWidgetManagerFacade.REQUEST_CONFIGURE_APPWIDGET,
            )
            if (!started) {
                widgetHost.deleteAppWidgetId(pending.appWidgetId)
                pendingWidgetAdd = null
            }
        } else {
            pendingWidgetAdd = null
            commitWidgetToWorkspace(pending)
        }
    }

    private fun commitWidgetToWorkspace(pending: PendingWidgetAdd) {
        val p = pending.provider
        workspaceRepository.addWidget(
            appWidgetId = pending.appWidgetId,
            providerPackage = p.provider.packageName,
            providerClass = p.provider.className,
            label = p.widgetLabel,
            spanX = p.spanX,
            spanY = p.spanY,
            minSpanX = p.minSpanX,
            minSpanY = p.minSpanY,
            maxSpanX = p.maxSpanX,
            maxSpanY = p.maxSpanY,
            preferredScreen = pending.targetScreen,
            preferredX = pending.targetX,
            preferredY = pending.targetY,
        )
    }

    private fun updateOverlaySystemBarContrast(state: LauncherLayerState) {
        if (!::systemUiController.isInitialized) return
        val hasOpaqueDarkOverlay = state.drawerOpen ||
            state.searchOpen ||
            state.widgetPickerOpen ||
            state.homeOptionsOpen ||
            state.openFolderId != null
        if (hasOpaqueDarkOverlay) {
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

    private fun launchWorkspaceApp(
        item: WorkspaceItem.App,
        allApps: List<InstalledApp>,
        sourceBounds: Rect?,
    ) {
        val options = buildLaunchOptions(sourceBounds)
        if (!item.intentAction.isNullOrBlank()) {
            val direct = Intent(item.intentAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(direct, options)
                return
            } catch (e: RuntimeException) {
                Log.w(TAG, "Direct action ${item.intentAction} failed for ${item.title}", e)
            }
        }
        val exact = allApps.firstOrNull {
            it.packageName == item.packageName &&
                it.className == item.className &&
                it.userSerialNumber == item.userSerialNumber
        } ?: allApps.firstOrNull {
            it.packageName == item.packageName && it.userSerialNumber == item.userSerialNumber
        } ?: allApps.firstOrNull {
            it.packageName == item.packageName
        }
        if (exact != null) {
            launchFromTile(exact, sourceBounds)
            return
        }
        val launchIntent = packageManager.getLaunchIntentForPackage(item.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launchIntent != null) {
            try {
                startActivity(launchIntent, options)
                return
            } catch (e: RuntimeException) {
                Log.w(TAG, "Fallback launch failed for ${item.packageName}", e)
            }
        }
        Log.w(TAG, "No launchable app found for ${item.packageName}/${item.className}")
    }

    private fun openAppInfo(item: WorkspaceItem.App, allApps: List<InstalledApp>) {
        val matched = allApps.firstOrNull {
            it.packageName == item.packageName && it.userSerialNumber == item.userSerialNumber
        } ?: allApps.firstOrNull { it.packageName == item.packageName }
        // Route directly to VibeOS Settings' native v5 App info page (single Settings task in Recents),
        // keeping the platform LauncherApps / APPLICATION_DETAILS_SETTINGS fallback for anything not
        // handled by VibeSettings.
        val vibeAppInfo = Intent(
            "org.vibeos.settings.ACTION_APP_INFO",
            Uri.fromParts("package", item.packageName, null),
        ).apply {
            setPackage("org.vibeos.settings")
            if (matched != null) {
                putExtra(Intent.EXTRA_USER, matched.userHandle)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (packageManager.resolveActivity(vibeAppInfo, 0) != null) {
            try {
                startActivity(vibeAppInfo, buildLaunchOptions(null))
                return
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to open VibeOS App info for ${item.packageName}", e)
            }
        }
        if (matched != null && repository.openAppInfo(matched, activityOptions = buildLaunchOptions(null))) {
            return
        }
        val fallback = Intent(
            AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", item.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(fallback, buildLaunchOptions(null))
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to open App info for ${item.packageName}", e)
        }
    }

    private fun matchInstalled(item: WorkspaceItem.App, allApps: List<InstalledApp>): InstalledApp? =
        allApps.firstOrNull {
            it.packageName == item.packageName && it.userSerialNumber == item.userSerialNumber
        }

    /** Launcher3 `SecondaryDropTarget.supportsDrop` (see [UninstallSpec]). */
    private fun canUninstall(item: WorkspaceItem.App, allApps: List<InstalledApp>): Boolean {
        val matched = matchInstalled(item, allApps) ?: return false
        val info = try {
            getSystemService(LauncherApps::class.java)
                ?.resolveActivity(Intent().setComponent(matched.componentName), matched.userHandle)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot resolve ${item.packageName} for uninstall", e)
            null
        }
        val restrictions = getSystemService(UserManager::class.java)?.getUserRestrictions(matched.userHandle)
        return UninstallSpec.canUninstall(
            resolves = info != null,
            isSystemApp = info != null && (info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            isPrivateProfile = matched.isPrivateProfile,
            uninstallRestricted = restrictions != null && (
                restrictions.getBoolean(UserManager.DISALLOW_APPS_CONTROL, false) ||
                    restrictions.getBoolean(UserManager.DISALLOW_UNINSTALL_APPS, false)
                ),
        )
    }

    /**
     * Launcher3 `SecondaryDropTarget.performUninstall`: the platform's ACTION_DELETE confirmation
     * (PackageInstaller) asks the user; Home prunes the icon once the package is gone.
     */
    private fun uninstallApp(item: WorkspaceItem.App, allApps: List<InstalledApp>) {
        val matched = matchInstalled(item, allApps)
        if (matched == null || !canUninstall(item, allApps)) {
            Log.w(TAG, "Uninstall not offered for ${item.packageName}")
            return
        }
        val intent = Intent(Intent.ACTION_DELETE)
            .setData(Uri.fromParts("package", matched.packageName, matched.className))
            .putExtra(Intent.EXTRA_USER, matched.userHandle)
            .setFlags(UninstallSpec.DELETE_INTENT_FLAGS)
        try {
            startActivity(intent, buildLaunchOptions(null))
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to start uninstall for ${item.packageName}", e)
        }
    }

    private fun openWallpaperPicker() {
        // Matches Launcher3 WorkspaceLongPressOptions.kt:414 (Intent.ACTION_SET_WALLPAPER).
        val intent = Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Choose wallpaper")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent, buildLaunchOptions(null))
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to open wallpaper picker", e)
        }
    }

    private fun callContact(contact: ContactSearchResult) {
        val number = contact.phoneNumber
        if (!number.isNullOrBlank()) {
            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(dialIntent, buildLaunchOptions(null))
                return
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to start ACTION_DIAL for ${contact.name}", e)
            }
        }
        openContact(contact)
    }

    private fun messageContact(contact: ContactSearchResult) {
        val number = contact.phoneNumber
        if (!number.isNullOrBlank()) {
            val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(smsIntent, buildLaunchOptions(null))
                return
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to start ACTION_SENDTO for ${contact.name}", e)
            }
        }
        openContact(contact)
    }

    private fun openContact(contact: ContactSearchResult) {
        val uriStr = contact.contactUriString
        if (!uriStr.isNullOrBlank()) {
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(uriStr))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(viewIntent, buildLaunchOptions(null))
                return
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to open contact ${contact.name}", e)
            }
        }
        Log.w(TAG, "No URI available for contact ${contact.name}")
    }

    private fun openSettingPage(page: SettingsSearchResult) {
        val intent = Intent(page.intentAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply {
            if (!page.targetPackage.isNullOrBlank() && !page.targetClass.isNullOrBlank()) {
                component = ComponentName(page.targetPackage, page.targetClass)
            } else if (!page.targetPackage.isNullOrBlank()) {
                setPackage(page.targetPackage)
            }
        }
        try {
            startActivity(intent, buildLaunchOptions(null))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Settings action ${page.intentAction} unavailable; opening Settings root", e)
            runCatching {
                startActivity(
                    Intent(AndroidSettings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    buildLaunchOptions(null),
                )
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Settings action ${page.intentAction} denied; opening Settings root", e)
            runCatching {
                startActivity(
                    Intent(AndroidSettings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    buildLaunchOptions(null),
                )
            }
        }
    }

    /**
     * Options for an activity started from Home: the tapped tile's clip-reveal animation when there
     * is one, always with the Home splash style ([HomeLaunchOptions]).
     */
    private fun buildLaunchOptions(sourceBounds: Rect?): Bundle =
        HomeLaunchOptions.create(sourceBounds?.let(::clipRevealFrom)).toBundle()

    private fun clipRevealFrom(bounds: Rect): ActivityOptions? {
        val decor = window.decorView
        val origin = IntArray(2)
        decor.getLocationOnScreen(origin)
        return try {
            ActivityOptions.makeClipRevealAnimation(
                decor,
                bounds.left - origin[0],
                bounds.top - origin[1],
                bounds.width().coerceAtLeast(1),
                bounds.height().coerceAtLeast(1),
            )
        } catch (e: RuntimeException) {
            Log.w(TAG, "makeClipRevealAnimation failed", e)
            null
        }
    }

    private fun launchFromTile(app: InstalledApp, sourceBounds: Rect?) {
        val optionsBundle = buildLaunchOptions(sourceBounds)
        if (!repository.launch(app, sourceBounds, optionsBundle)) {
            Log.w(TAG, "Launch failed for ${app.componentName.flattenToShortString()}; refreshing catalog")
            repository.refresh()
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
        private const val TAG = "VibeLauncher"
    }
}
