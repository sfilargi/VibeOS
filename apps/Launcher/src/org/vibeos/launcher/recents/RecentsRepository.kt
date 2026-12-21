/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.recents

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.TaskInfo
import android.app.WindowConfiguration
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Process
import android.os.RemoteException
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import android.util.LruCache
import com.android.systemui.shared.system.ActivityManagerWrapper
import com.android.wm.shell.recents.IRecentTasks
import com.android.wm.shell.shared.GroupedTaskInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Loads recent tasks via WM Shell's [IRecentTasks], fetches task snapshots via
 * [ActivityManagerWrapper] / `TaskSnapshotManager`, resolves cross-profile labels and profile
 * badges (Personal, Work, Private Space), and executes task launch / dismiss / clear-all actions.
 */
class RecentsRepository(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val amWrapper: ActivityManagerWrapper = ActivityManagerWrapper.getInstance()
    private val userManager: UserManager? = appContext.getSystemService(UserManager::class.java)
    private val launcherApps: LauncherApps? = appContext.getSystemService(LauncherApps::class.java)
    private val packageManager: PackageManager = appContext.packageManager

    @Volatile
    private var recentTasksProxy: IRecentTasks? = null

    private val thumbnailCache = object : LruCache<Int, Bitmap>(MAX_CACHED_THUMBNAILS) {}

    private val _tasks = MutableStateFlow<List<RecentTaskEntry>>(emptyList())
    val tasks: StateFlow<List<RecentTaskEntry>> = _tasks.asStateFlow()

    private val _thumbnails = MutableStateFlow<Map<Int, Bitmap>>(emptyMap())
    val thumbnails: StateFlow<Map<Int, Bitmap>> = _thumbnails.asStateFlow()

    fun setRecentTasksProxy(proxy: IRecentTasks?) {
        recentTasksProxy = proxy
        if (proxy != null) {
            refreshAsync()
        }
    }

    /**
     * Synchronously returns the current top running task on the default display (if available),
     * preferring WM Shell's [IRecentTasks.getRunningTasks].
     */
    fun getTopRunningTask(): ActivityManager.RunningTaskInfo? {
        val proxy = recentTasksProxy
        if (proxy != null) {
            try {
                val running = proxy.getRunningTasks(MAX_RUNNING_TASKS)
                if (!running.isNullOrEmpty()) {
                    return running.firstOrNull { it.displayId == 0 } ?: running[0]
                }
            } catch (e: RemoteException) {
                Log.e(TAG, "IRecentTasks.getRunningTasks failed", e)
            }
        }
        return try {
            val running = amWrapper.getRunningTasks(
                /* filterOnlyVisibleRecents= */ false,
                /* displayId= */ 0,
            )
            running.firstOrNull()
        } catch (e: RuntimeException) {
            Log.e(TAG, "ActivityManagerWrapper.getRunningTasks failed", e)
            null
        }
    }

    /** Asynchronously refreshes the recent task list and updates visible task thumbnails. */
    fun refreshAsync(captureTopTaskId: Int = -1, onComplete: (() -> Unit)? = null) {
        scope.launch {
            refreshNow(captureTopTaskId)
            onComplete?.invoke()
        }
    }

    /** Synchronous refresh intended to run on a background worker thread. */
    fun refreshNow(captureTopTaskId: Int = -1): List<RecentTaskEntry> {
        val proxy = recentTasksProxy
        if (proxy == null) {
            Log.w(TAG, "refreshNow skipped: IRecentTasks binder is not connected")
            return _tasks.value
        }

        val grouped: Array<GroupedTaskInfo> = try {
            proxy.getRecentTasks(
                MAX_RECENT_TASKS,
                ActivityManager.RECENT_IGNORE_UNAVAILABLE,
                Process.myUserHandle().identifier,
            ) ?: emptyArray()
        } catch (e: RemoteException) {
            Log.e(TAG, "IRecentTasks.getRecentTasks failed", e)
            return _tasks.value
        }

        val topRunningId = getTopRunningTask()?.taskId ?: -1
        val privateUnlocked = isPrivateSpaceUnlocked()
        val rawEntries = ArrayList<RecentTaskEntry>(grouped.size)
        for (group in grouped) {
            val entry = toRecentTaskEntry(group, topRunningId) ?: continue
            rawEntries.add(entry)
        }

        val filtered = RecentsModelSpec.filterTasks(
            rawTasks = rawEntries,
            privateSpaceUnlocked = privateUnlocked,
            ownLauncherPackage = appContext.packageName,
        )
        _tasks.value = filtered

        // Capture a fresh snapshot for the just-pausing top task if requested, then load cached
        // snapshots for visible cards.
        val updatedThumbs = LinkedHashMap<Int, Bitmap>(filtered.size)
        if (captureTopTaskId > 0) {
            val fresh = amWrapper.takeTaskThumbnail(captureTopTaskId).thumbnail
            if (fresh != null) {
                synchronized(thumbnailCache) { thumbnailCache.put(captureTopTaskId, fresh) }
                updatedThumbs[captureTopTaskId] = fresh
            }
        }
        for (entry in filtered) {
            val id = entry.taskId
            if (updatedThumbs.containsKey(id)) continue
            val existing = synchronized(thumbnailCache) { thumbnailCache.get(id) }
            if (existing != null && !existing.isRecycled) {
                updatedThumbs[id] = existing
                continue
            }
            val loaded = amWrapper.getTaskThumbnail(id, /* isLowResolution= */ false).thumbnail
                ?: amWrapper.getTaskThumbnail(id, /* isLowResolution= */ true).thumbnail
            if (loaded != null && !loaded.isRecycled) {
                synchronized(thumbnailCache) { thumbnailCache.put(id, loaded) }
                updatedThumbs[id] = loaded
            }
        }
        _thumbnails.value = updatedThumbs
        return filtered
    }

    /** Captures a fresh snapshot for [taskId] on the background thread and publishes it immediately. */
    fun captureSnapshotAsync(taskId: Int) {
        if (taskId <= 0) return
        scope.launch {
            val bmp = amWrapper.takeTaskThumbnail(taskId).thumbnail
            if (bmp != null && !bmp.isRecycled) {
                synchronized(thumbnailCache) { thumbnailCache.put(taskId, bmp) }
                val next = HashMap(_thumbnails.value)
                next[taskId] = bmp
                _thumbnails.value = next
            }
        }
    }

    /** Launches [entry] from Recents via `ActivityTaskManager.startActivityFromRecents`. */
    fun launchTask(entry: RecentTaskEntry, options: ActivityOptions? = null): Boolean {
        val opts = options ?: ActivityOptions.makeBasic()
        val ok = amWrapper.startActivityFromRecents(entry.taskId, opts)
        if (!ok) {
            Log.w(TAG, "startActivityFromRecents failed for taskId=${entry.taskId} (${entry.packageName})")
        }
        return ok
    }

    /** Launches [taskId] directly (used by horizontal quick-switch). */
    fun launchTaskById(taskId: Int, options: ActivityOptions? = null): Boolean {
        val opts = options ?: ActivityOptions.makeBasic()
        val ok = amWrapper.startActivityFromRecents(taskId, opts)
        if (!ok) {
            Log.w(TAG, "startActivityFromRecents failed for taskId=$taskId")
        }
        return ok
    }

    /** Dismisses one task (or both tasks of a split pair) from Recents and updates local state. */
    fun dismissTask(entry: RecentTaskEntry) {
        _tasks.value = RecentsModelSpec.dismissTask(_tasks.value, entry.taskId)
        synchronized(thumbnailCache) {
            thumbnailCache.remove(entry.taskId)
            if (entry.isSplitPair && entry.secondaryTaskId > 0) {
                thumbnailCache.remove(entry.secondaryTaskId)
            }
        }
        scope.launch {
            amWrapper.removeTask(entry.taskId)
            if (entry.isSplitPair && entry.secondaryTaskId > 0) {
                amWrapper.removeTask(entry.secondaryTaskId)
            }
        }
    }

    /** Removes all visible recent tasks and clears thumbnail cache. */
    fun clearAllTasks() {
        _tasks.value = emptyList()
        synchronized(thumbnailCache) { thumbnailCache.evictAll() }
        _thumbnails.value = emptyMap()
        scope.launch {
            amWrapper.removeAllRecentTasks()
        }
    }

    fun isLockTaskActive(): Boolean =
        amWrapper.isLockToAppActive() || amWrapper.isLockTaskKioskModeActive()

    private fun toRecentTaskEntry(
        rawGroup: GroupedTaskInfo,
        topRunningTaskId: Int,
    ): RecentTaskEntry? {
        val group = try {
            rawGroup.baseGroupedTask
        } catch (e: RuntimeException) {
            Log.w(TAG, "Skipping malformed GroupedTaskInfo", e)
            return null
        }
        val primary: TaskInfo = group.taskInfo1 ?: return null
        val secondary: TaskInfo? =
            if (group.type == GroupedTaskInfo.TYPE_SPLIT) group.taskInfo2 else null

        val activityType = primary.topActivityType
        val isHomeOrRecents =
            activityType == WindowConfiguration.ACTIVITY_TYPE_HOME ||
                activityType == WindowConfiguration.ACTIVITY_TYPE_RECENTS
        val baseIntent = primary.baseIntent
        val excluded =
            (baseIntent.flags and Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS) != 0
        val component = primary.topActivity ?: primary.baseActivity ?: baseIntent.component
        val pkg = component?.packageName ?: baseIntent.`package` ?: return null
        val userId = primary.userId
        val profileKind = classifyProfile(userId)
        val label = resolveLabel(pkg, component?.className, userId)
        val secondaryComponent =
            secondary?.let { it.topActivity ?: it.baseActivity ?: it.baseIntent.component }
        val secondaryPkg = secondaryComponent?.packageName ?: secondary?.baseIntent?.`package`
        val secondaryLabel =
            if (secondary != null && secondaryPkg != null) {
                resolveLabel(secondaryPkg, secondaryComponent?.className, secondary.userId)
            } else {
                null
            }

        return RecentTaskEntry(
            taskId = primary.taskId,
            packageName = pkg,
            componentName = component?.flattenToShortString() ?: pkg,
            label = label,
            userId = userId,
            profileKind = profileKind,
            lastActiveTime = primary.lastActiveTime,
            excludedFromRecents = excluded,
            isHomeOrRecents = isHomeOrRecents,
            isTopRunning = primary.taskId == topRunningTaskId ||
                (secondary != null && secondary.taskId == topRunningTaskId),
            isSplitPair = secondary != null,
            secondaryTaskId = secondary?.taskId ?: -1,
            secondaryPackageName = secondaryPkg,
            secondaryLabel = secondaryLabel,
        )
    }

    private fun classifyProfile(userId: Int): TaskProfileKind {
        if (userId == Process.myUserHandle().identifier) return TaskProfileKind.PERSONAL
        val um = userManager ?: return TaskProfileKind.PERSONAL
        val handle = UserHandle.of(userId)
        return try {
            val props = um.getUserProperties(handle)
            when {
                um.isManagedProfile(userId) -> TaskProfileKind.WORK
                props.showInQuietMode == android.content.pm.UserProperties.SHOW_IN_QUIET_MODE_HIDDEN ->
                    TaskProfileKind.PRIVATE
                else -> TaskProfileKind.PERSONAL
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to classify profile for userId=$userId", e)
            TaskProfileKind.PERSONAL
        }
    }

    /** Fail-closed check matching InstalledAppsRepository: Private Space is hidden while locked. */
    private fun isPrivateSpaceUnlocked(): Boolean {
        val um = userManager ?: return false
        val la = launcherApps ?: return false
        val myUser = Process.myUserHandle()
        for (profile in la.profiles) {
            if (profile == myUser) continue
            try {
                val props = um.getUserProperties(profile)
                if (props.showInQuietMode ==
                    android.content.pm.UserProperties.SHOW_IN_QUIET_MODE_HIDDEN
                ) {
                    return !um.isQuietModeEnabled(profile) && um.isUserUnlocked(profile)
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "Private Space state query failed for $profile", e)
                return false
            }
        }
        return false
    }

    private fun resolveLabel(packageName: String, className: String?, userId: Int): String {
        val userHandle = UserHandle.of(userId)
        val la = launcherApps
        if (la != null) {
            try {
                val activities = la.getActivityList(packageName, userHandle)
                val exact = className?.let { cn ->
                    activities.firstOrNull { it.componentName.className == cn }
                }
                val match = exact ?: activities.firstOrNull()
                if (match != null) {
                    val label = match.label.toString().trim()
                    if (label.isNotEmpty()) return label
                }
                val appInfo = la.getApplicationInfo(packageName, 0, userHandle)
                if (appInfo != null) {
                    val label = packageManager.getApplicationLabel(appInfo).toString().trim()
                    if (label.isNotEmpty()) return label
                }
            } catch (e: PackageManager.NameNotFoundException) {
                Log.w(TAG, "Package not found resolving Recents label for $packageName/$userId", e)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to resolve Recents label via LauncherApps for $packageName/$userId", e)
            }
        }
        return try {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString().trim().ifEmpty { packageName }
        } catch (e: PackageManager.NameNotFoundException) {
            Log.w(TAG, "Package not found in PackageManager for $packageName", e)
            packageName
        }
    }

    companion object {
        private const val TAG = "VibeRecentsRepo"
        private const val MAX_RECENT_TASKS = 32
        private const val MAX_RUNNING_TASKS = 4
        private const val MAX_CACHED_THUMBNAILS = 16
    }
}
