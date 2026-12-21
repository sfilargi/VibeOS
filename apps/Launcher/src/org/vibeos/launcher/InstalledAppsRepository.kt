/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.UserProperties
import android.database.ContentObserver
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Immutable
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A launchable activity discovered through [LauncherApps] across all profiles in the user's
 * profile group. System apps wear their VibeOS v5 [KnownTool] icon (`toVibeIcon()`);
 * third-party apps render their monogram initial via `InitialBadge`.
 */
@Immutable
data class InstalledApp(
    val componentName: ComponentName,
    val userHandle: UserHandle,
    val userSerialNumber: Long,
    val label: String,
    val tool: KnownTool,
    val monogram: Char,
    val isWorkProfile: Boolean,
    val isPrivateProfile: Boolean = false,
    val isProfilePaused: Boolean = false,
) {
    val packageName: String get() = componentName.packageName
    val className: String get() = componentName.className

    /** Stable storage key for DeviceProtectedStorage primary-tool persistence. */
    val storageKey: String
        get() = LauncherCatalogSpec.formatStorageKey(userSerialNumber, packageName, className)

    /** Spoken/printed word suffix beside work-profile apps ("Work" / "Work · Paused"), never a badge. */
    val profileWord: String?
        get() = LauncherCatalogSpec.profileWord(isWorkProfile, isProfilePaused)

    fun toSpec(): AppEntrySpec = AppEntrySpec(
        packageName = packageName,
        className = className,
        userSerialNumber = userSerialNumber,
        label = label,
        isWorkProfile = isWorkProfile,
        tool = tool,
        monogram = monogram,
        isPrivateProfile = isPrivateProfile,
        isProfilePaused = isProfilePaused,
    )
}

/**
 * Current state of the user's Android Private Space profile (`USER_TYPE_PROFILE_PRIVATE`),
 * matching AOSP Launcher3's `PrivateProfileManager` visibility semantics.
 */
@Immutable
data class PrivateSpaceState(
    val userHandle: UserHandle,
    val isLocked: Boolean,
    val hideWhenLocked: Boolean = false,
) {
    /** Whether the `"Private"` section should appear in All apps browse without typing a search query. */
    val showEntryPoint: Boolean
        get() = !isLocked || !hideWhenLocked
}

/** Combined atomic result from a single [LauncherAppsSource.loadCatalog] query. */
data class LauncherCatalogData(
    val apps: List<InstalledApp>,
    val privateSpace: PrivateSpaceState? = null,
)

/**
 * Resolves the device's system camera package(s) via the standard AOSP still-image camera intent
 * ([MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA], ref: AOSP
 * `frameworks/base/packages/SystemUI/src/com/android/systemui/camera/CameraIntents.kt`).
 */
internal fun resolveSystemCameraPackages(context: Context): Set<String> {
    val pm = runCatching { context.packageManager }.getOrNull() ?: return emptySet()
    val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    val systemMatches = runCatching {
        pm.queryIntentActivities(intent, PackageManager.MATCH_SYSTEM_ONLY)
    }.getOrDefault(emptyList())
    val pkgs = systemMatches.mapNotNull { it.activityInfo?.packageName }.toMutableSet()
    if (pkgs.isEmpty()) {
        runCatching { pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) }
            .getOrNull()?.activityInfo?.packageName?.let { pkgs.add(it) }
    }
    return pkgs
}

/**
 * Abstraction over [LauncherApps] and [UserManager] so [InstalledAppsRepository] runs real
 * query, callback, and launch logic on device and in Robolectric tests alike.
 */
interface LauncherAppsSource {
    fun loadInstalledApps(): List<InstalledApp>
    fun loadCatalog(): LauncherCatalogData = LauncherCatalogData(loadInstalledApps(), null)
    fun registerCallback(onChanged: () -> Unit): AutoCloseable
    fun registerPackageRemovedCallback(onPackageRemoved: (String, Long) -> Unit): AutoCloseable =
        AutoCloseable {}
    fun startMainActivity(
        componentName: ComponentName,
        userHandle: UserHandle,
        sourceBounds: Rect?,
        activityOptions: Bundle?,
    )
    fun startAppDetailsActivity(
        componentName: ComponentName,
        userHandle: UserHandle,
        sourceBounds: Rect?,
        activityOptions: Bundle?,
    ) {}
    fun requestPrivateSpaceLocked(userHandle: UserHandle, lock: Boolean): Boolean = false
}

/**
 * Production [LauncherAppsSource] backed by AOSP's [LauncherApps] and [UserManager].
 *
 * Uses the provided [context] (pass the host [android.app.Activity] when launching so
 * [LauncherApps.startMainActivity] forwards the activity token for smooth window transitions).
 */
class SystemLauncherAppsSource(
    private val context: Context,
    private val callbackHandler: Handler = Handler(Looper.getMainLooper()),
) : LauncherAppsSource {

    private val launcherApps: LauncherApps =
        context.getSystemService(LauncherApps::class.java)
            ?: error("LauncherApps system service unavailable")
    private val userManager: UserManager =
        context.getSystemService(UserManager::class.java)
            ?: error("UserManager system service unavailable")

    override fun loadInstalledApps(): List<InstalledApp> = loadCatalog().apps

    override fun loadCatalog(): LauncherCatalogData {
        val profiles = runCatching { launcherApps.profiles }
            .getOrElse { listOf(Process.myUserHandle()) }
            .ifEmpty { listOf(Process.myUserHandle()) }

        val hidePrivateWhenLocked = readHidePrivateSpaceWhenLocked()
        var privateSpaceState: PrivateSpaceState? = null
        val entries = mutableListOf<InstalledApp>()

        val cameraPackages = resolveSystemCameraPackages(context)

        for (profile in profiles) {
            val userInfo = runCatching { launcherApps.getLauncherUserInfo(profile) }.getOrNull()
            val userType = userInfo?.userType
            val userProps = runCatching { userManager.getUserProperties(profile) }.getOrNull()
            val showInLauncher = userProps?.showInLauncher
            val isPrivate = userType == UserManager.USER_TYPE_PROFILE_PRIVATE ||
                showInLauncher == UserProperties.SHOW_IN_LAUNCHER_SEPARATE ||
                userProps?.profileApiVisibility == UserProperties.PROFILE_API_VISIBILITY_HIDDEN

            val quietOrNull = runCatching { userManager.isQuietModeEnabled(profile) }.getOrNull()
            val unlockedOrNull = runCatching { userManager.isUserUnlocked(profile) }.getOrNull()
            val (isQuiet, isUnlocked) = resolveProfileLockState(
                isPrivate = isPrivate,
                quietOrNull = quietOrNull,
                unlockedOrNull = unlockedOrNull,
            )

            if (isPrivate) {
                val locked = isQuiet || !isUnlocked
                privateSpaceState = PrivateSpaceState(
                    userHandle = profile,
                    isLocked = locked,
                    hideWhenLocked = hidePrivateWhenLocked,
                )
                if (locked) continue
            }

            if (showInLauncher == UserProperties.SHOW_IN_LAUNCHER_NO) continue
            if (isQuiet && userProps?.showInQuietMode == UserProperties.SHOW_IN_QUIET_MODE_HIDDEN) {
                continue
            }

            val serial = userInfo?.userSerialNumber?.toLong()
                ?: runCatching { userManager.getSerialNumberForUser(profile) }
                    .getOrDefault(profile.identifier.toLong())
            val isWork = isManagedProfile(profile, userType)
            val isProfilePaused = isWork && isQuiet
            val activities: List<LauncherActivityInfo> =
                runCatching { launcherApps.getActivityList(null, profile) }
                    .getOrDefault(emptyList())

            for (info in activities) {
                val component = info.componentName
                if (component.packageName == LauncherCatalogSpec.LAUNCHER_PACKAGE) continue
                val label = info.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: component.packageName
                val tool = LauncherCatalogSpec.resolveTool(
                    packageName = component.packageName,
                    cameraPackages = cameraPackages,
                )
                entries.add(
                    InstalledApp(
                        componentName = component,
                        userHandle = profile,
                        userSerialNumber = serial,
                        label = label,
                        tool = tool,
                        monogram = LauncherCatalogSpec.monogramChar(label),
                        isWorkProfile = isWork,
                        isPrivateProfile = isPrivate,
                        isProfilePaused = isProfilePaused,
                    ),
                )
            }
        }
        return LauncherCatalogData(
            apps = entries,
            privateSpace = privateSpaceState,
        )
    }

    override fun registerCallback(onChanged: () -> Unit): AutoCloseable {
        val callback = object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: UserHandle) = onChanged()
            override fun onPackageAdded(packageName: String, user: UserHandle) = onChanged()
            override fun onPackageChanged(packageName: String, user: UserHandle) = onChanged()
            override fun onPackagesAvailable(
                packageNames: Array<out String>,
                user: UserHandle,
                replacing: Boolean,
            ) = onChanged()

            override fun onPackagesUnavailable(
                packageNames: Array<out String>,
                user: UserHandle,
                replacing: Boolean,
            ) = onChanged()

            override fun onPackagesSuspended(
                packageNames: Array<out String>?,
                user: UserHandle?,
            ) = onChanged()

            override fun onPackagesUnsuspended(
                packageNames: Array<out String>?,
                user: UserHandle?,
            ) = onChanged()
        }
        launcherApps.registerCallback(callback, callbackHandler)

        val profileReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                onChanged()
            }
        }
        val profileFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PROFILE_ADDED)
            addAction(Intent.ACTION_PROFILE_REMOVED)
            addAction(Intent.ACTION_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_PROFILE_ACCESSIBLE)
            addAction(Intent.ACTION_PROFILE_INACCESSIBLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
            addAction(Intent.ACTION_USER_UNLOCKED)
            addAction(Intent.ACTION_LOCALE_CHANGED)
        }
        val receiverRegistered = runCatching {
            context.registerReceiver(
                profileReceiver,
                profileFilter,
                /* broadcastPermission = */ null,
                callbackHandler,
                Context.RECEIVER_NOT_EXPORTED,
            )
            true
        }.getOrDefault(false)

        val hidePrivateObserver = object : ContentObserver(callbackHandler) {
            override fun onChange(selfChange: Boolean) {
                onChanged()
            }
        }
        val hidePrivateRegistered = runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(HIDE_PRIVATESPACE_ENTRY_POINT),
                /* notifyForDescendants = */ false,
                hidePrivateObserver,
            )
            true
        }.getOrDefault(false)

        return AutoCloseable {
            runCatching { launcherApps.unregisterCallback(callback) }
            if (receiverRegistered) {
                runCatching { context.unregisterReceiver(profileReceiver) }
            }
            if (hidePrivateRegistered) {
                runCatching { context.contentResolver.unregisterContentObserver(hidePrivateObserver) }
            }
        }
    }

    override fun registerPackageRemovedCallback(
        onPackageRemoved: (String, Long) -> Unit,
    ): AutoCloseable {
        val callback = object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: UserHandle) {
                val serial = runCatching { userManager.getSerialNumberForUser(user) }
                    .getOrDefault(user.identifier.toLong())
                onPackageRemoved(packageName, serial)
            }
            override fun onPackageAdded(packageName: String, user: UserHandle) = Unit
            override fun onPackageChanged(packageName: String, user: UserHandle) = Unit
            override fun onPackagesAvailable(
                packageNames: Array<out String>,
                user: UserHandle,
                replacing: Boolean,
            ) = Unit
            override fun onPackagesUnavailable(
                packageNames: Array<out String>,
                user: UserHandle,
                replacing: Boolean,
            ) = Unit
        }
        launcherApps.registerCallback(callback, callbackHandler)
        return AutoCloseable {
            runCatching { launcherApps.unregisterCallback(callback) }
        }
    }

    override fun startMainActivity(
        componentName: ComponentName,
        userHandle: UserHandle,
        sourceBounds: Rect?,
        activityOptions: Bundle?,
    ) {
        launcherApps.startMainActivity(componentName, userHandle, sourceBounds, activityOptions)
    }

    override fun startAppDetailsActivity(
        componentName: ComponentName,
        userHandle: UserHandle,
        sourceBounds: Rect?,
        activityOptions: Bundle?,
    ) {
        launcherApps.startAppDetailsActivity(componentName, userHandle, sourceBounds, activityOptions)
    }

    override fun requestPrivateSpaceLocked(userHandle: UserHandle, lock: Boolean): Boolean =
        try {
            userManager.requestQuietModeEnabled(lock, userHandle)
        } catch (err: Exception) {
            Log.w(TAG, "requestQuietModeEnabled($lock) failed for user ${userHandle.identifier}", err)
            false
        }

    private fun readHidePrivateSpaceWhenLocked(): Boolean = runCatching {
        Settings.Secure.getInt(context.contentResolver, HIDE_PRIVATESPACE_ENTRY_POINT, 0) != 0
    }.getOrDefault(false)

    private fun isManagedProfile(profile: UserHandle, userType: String?): Boolean {
        if (userType != null) {
            return userType == UserManager.USER_TYPE_PROFILE_MANAGED
        }
        if (profile == Process.myUserHandle()) return false
        return runCatching { userManager.isManagedProfile(profile.identifier) }.getOrDefault(false)
    }

    companion object {
        private const val TAG = "SystemLauncherAppsSrc"
        const val HIDE_PRIVATESPACE_ENTRY_POINT = "hide_privatespace_entry_point"

        /**
         * Resolves `(isQuiet, isUnlocked)` from nullable Binder results, failing **closed**
         * (`isQuiet = true, isUnlocked = false`) for Private Space profiles on any Binder error.
         */
        fun resolveProfileLockState(
            isPrivate: Boolean,
            quietOrNull: Boolean?,
            unlockedOrNull: Boolean?,
        ): Pair<Boolean, Boolean> {
            val isQuiet = quietOrNull ?: isPrivate
            val isUnlocked = unlockedOrNull ?: !isPrivate
            return isQuiet to isUnlocked
        }
    }
}

/**
 * Direct-Boot-safe preference store backed by [Context.createDeviceProtectedStorageContext]
 * for the user's chosen 5 primary Home tools and the [HomeLayoutMode] toggle (`DECISION-1`).
 */
class PrimaryToolsStore(context: Context) {

    private val prefs: SharedPreferences = run {
        val deContext = context.createDeviceProtectedStorageContext()
        org.vibeos.design.StorageMigrations.migrateSharedPreferences(
            deContext,
            LEGACY_PREFS_NAME,
            PREFS_NAME,
        )
        deContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun readPrimaryKeys(): List<String> =
        LauncherCatalogSpec.decodePrimaryKeys(prefs.getString(KEY_PRIMARY_TOOLS, null))

    fun writePrimaryKeys(keys: List<String>) {
        val encoded = LauncherCatalogSpec.encodePrimaryKeys(keys)
        prefs.edit().apply {
            if (encoded.isEmpty()) remove(KEY_PRIMARY_TOOLS) else putString(KEY_PRIMARY_TOOLS, encoded)
        }.apply()
    }

    fun clearPrimaryKeys() {
        prefs.edit().remove(KEY_PRIMARY_TOOLS).apply()
    }

    fun readLayoutMode(): HomeLayoutMode =
        HomeLayoutMode.fromStorage(prefs.getString(KEY_HOME_LAYOUT_MODE, null))

    fun writeLayoutMode(mode: HomeLayoutMode) {
        prefs.edit().putString(KEY_HOME_LAYOUT_MODE, mode.storageValue).apply()
    }

    companion object {
        const val PREFS_NAME = "vibe_launcher_prefs"
        // Legacy r36 SharedPreferences name migrated once to PREFS_NAME on first read.
        const val LEGACY_PREFS_NAME = "rams_launcher_prefs"
        const val KEY_PRIMARY_TOOLS = "primary_tools"
        const val KEY_HOME_LAYOUT_MODE = "home_layout_mode"
    }
}

/**
 * Reactive catalog of installed apps and resolved primary Home tools.
 *
 * Wraps [LauncherAppsSource] + [PrimaryToolsStore], keeping [allApps] alphabetically sorted
 * and [primaryApps] aligned to the user's saved tools (or the fixed 5-tool default order).
 */
class InstalledAppsRepository(
    private val source: LauncherAppsSource,
    private val store: PrimaryToolsStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    private val _allApps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val allApps: StateFlow<List<InstalledApp>> = _allApps.asStateFlow()

    private val _primaryApps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val primaryApps: StateFlow<List<InstalledApp>> = _primaryApps.asStateFlow()

    private val _layoutMode = MutableStateFlow(store.readLayoutMode())
    val layoutMode: StateFlow<HomeLayoutMode> = _layoutMode.asStateFlow()

    private val _privateSpace = MutableStateFlow<PrivateSpaceState?>(null)
    val privateSpace: StateFlow<PrivateSpaceState?> = _privateSpace.asStateFlow()

    private val _catalogLoaded = MutableStateFlow(false)
    val catalogLoaded: StateFlow<Boolean> = _catalogLoaded.asStateFlow()

    private var callbackHandle: AutoCloseable? = null
    private var packageRemovedHandle: AutoCloseable? = null
    private val packageRemovedListeners = mutableListOf<(String, Long) -> Unit>()
    private var scope: CoroutineScope? = null
    private val refreshInFlight = AtomicBoolean(false)
    private val refreshPending = AtomicBoolean(false)

    private fun ensureScope(): CoroutineScope =
        scope ?: CoroutineScope(SupervisorJob() + mainDispatcher).also { scope = it }

    fun addPackageRemovedListener(listener: (String, Long) -> Unit): AutoCloseable {
        synchronized(packageRemovedListeners) {
            packageRemovedListeners.add(listener)
        }
        return AutoCloseable {
            synchronized(packageRemovedListeners) {
                packageRemovedListeners.remove(listener)
            }
        }
    }

    /** Starts listening to [LauncherApps.Callback] and profile broadcasts, and performs a load. */
    fun start() {
        ensureScope()
        if (callbackHandle == null) {
            callbackHandle = source.registerCallback { refresh() }
        }
        if (packageRemovedHandle == null) {
            packageRemovedHandle = source.registerPackageRemovedCallback { pkg, serial ->
                val listeners = synchronized(packageRemovedListeners) {
                    packageRemovedListeners.toList()
                }
                listeners.forEach { it(pkg, serial) }
            }
        }
        refresh()
    }

    /** Unregisters callbacks and cancels any pending background catalog reloads. */
    fun stop() {
        callbackHandle?.close()
        callbackHandle = null
        packageRemovedHandle?.close()
        packageRemovedHandle = null
        scope?.cancel()
        scope = null
        refreshInFlight.set(false)
        refreshPending.set(false)
    }

    /**
     * Re-queries installed apps across all accessible profiles off the main thread on
     * [ioDispatcher], conflating overlapping triggers and publishing updated [StateFlow]s
     * on [mainDispatcher] only when values change.
     */
    fun refresh() {
        if (!refreshInFlight.compareAndSet(false, true)) {
            refreshPending.set(true)
            return
        }
        val activeScope = ensureScope()
        activeScope.launch {
            try {
                do {
                    refreshPending.set(false)
                    val snapshot = withContext(ioDispatcher) { loadCatalogSnapshot() }
                    if (_allApps.value != snapshot.allApps) {
                        _allApps.value = snapshot.allApps
                    }
                    if (_primaryApps.value != snapshot.primaryApps) {
                        _primaryApps.value = snapshot.primaryApps
                    }
                    if (_layoutMode.value != snapshot.layoutMode) {
                        _layoutMode.value = snapshot.layoutMode
                    }
                    if (_privateSpace.value != snapshot.privateSpace) {
                        _privateSpace.value = snapshot.privateSpace
                    }
                    if (!_catalogLoaded.value) {
                        _catalogLoaded.value = true
                    }
                } while (refreshPending.get())
            } finally {
                refreshInFlight.set(false)
                if (refreshPending.compareAndSet(true, false) && scope != null) {
                    refresh()
                }
            }
        }
    }

    private fun loadCatalogSnapshot(): CatalogSnapshot {
        val loaded = source.loadCatalog()
        val privateSpace = loaded.privateSpace
        val raw = if (privateSpace?.isLocked == true) {
            loaded.apps.filterNot { it.isPrivateProfile }
        } else {
            loaded.apps
        }
        val byKey = raw.associateBy { it.storageKey }
        val sortedSpecs = LauncherCatalogSpec.sortAllApps(raw.map { it.toSpec() })
        val sortedApps = sortedSpecs.mapNotNull { byKey[it.storageKey] }

        val configuredKeys = store.readPrimaryKeys()
        val resolvedSpecs = LauncherCatalogSpec.resolvePrimaryEntries(sortedSpecs, configuredKeys)
        val resolvedPrimary = resolvedSpecs.mapNotNull { byKey[it.storageKey] }
        return CatalogSnapshot(
            allApps = sortedApps,
            primaryApps = resolvedPrimary,
            layoutMode = store.readLayoutMode(),
            privateSpace = privateSpace,
        )
    }

    /**
     * Requests locking (`lock = true`) or unlocking (`lock = false`) Private Space off the main
     * thread via [UserManager.requestQuietModeEnabled], matching AOSP Launcher3's
     * `UserProfileManager.setQuietMode()`.
     */
    fun setPrivateSpaceLocked(lock: Boolean) {
        val target = _privateSpace.value?.userHandle ?: return
        ensureScope().launch {
            val changed = withContext(ioDispatcher) {
                source.requestPrivateSpaceLocked(target, lock)
            }
            if (changed) {
                refresh()
            }
        }
    }

    /** Persists user-chosen primary Home tools in DeviceProtectedStorage and refreshes. */
    fun setPrimaryTools(storageKeys: List<String>) {
        store.writePrimaryKeys(storageKeys)
        refresh()
    }

    /** Resets primary Home tools back to the default 5-tool order. */
    fun resetPrimaryTools() {
        store.clearPrimaryKeys()
        refresh()
    }

    /** Switches between [HomeLayoutMode.FiveTools] (default) and [HomeLayoutMode.FourPlaces]. */
    fun setLayoutMode(mode: HomeLayoutMode) {
        store.writeLayoutMode(mode)
        _layoutMode.value = mode
    }

    /** Opens system App info for [app] via [LauncherApps.startAppDetailsActivity] (`PackageManagerHelper.java:127`). */
    fun openAppInfo(app: InstalledApp, sourceBounds: Rect? = null, activityOptions: Bundle? = null): Boolean =
        try {
            source.startAppDetailsActivity(app.componentName, app.userHandle, sourceBounds, activityOptions)
            true
        } catch (err: Exception) {
            Log.w(
                TAG,
                "Failed to open App info for ${app.componentName.flattenToShortString()}",
                err,
            )
            false
        }

    /** Launches [app] via [LauncherApps.startMainActivity] using the tapped tile's bounds. */
    fun launch(app: InstalledApp, sourceBounds: Rect? = null, activityOptions: Bundle? = null): Boolean =
        try {
            source.startMainActivity(app.componentName, app.userHandle, sourceBounds, activityOptions)
            true
        } catch (err: Exception) {
            Log.w(
                TAG,
                "Failed to launch ${app.componentName.flattenToShortString()} for user ${app.userHandle.identifier}",
                err,
            )
            false
        }

    private data class CatalogSnapshot(
        val allApps: List<InstalledApp>,
        val primaryApps: List<InstalledApp>,
        val layoutMode: HomeLayoutMode,
        val privateSpace: PrivateSpaceState?,
    )

    companion object {
        private const val TAG = "InstalledAppsRepo"
    }
}
