/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.notifications

import org.vibeos.launcher.workspace.WorkspaceItem

/**
 * Package + user-profile key for notification dots, mirroring AOSP Launcher3's
 * `com.android.launcher3.util.PackageUserKey` (`packages/apps/Launcher3/src/com/android/launcher3/notification/NotificationListener.java:155-169`).
 *
 * Scoped by [userSerialNumber] (`UserManager.getSerialNumberForUser`) so Work and Private Space
 * notifications only badge their own profile's app icons.
 */
data class DotPackageKey(
    val packageName: String,
    val userSerialNumber: Long,
)

/**
 * Pure-Kotlin snapshot of the fields needed to decide whether a notification produces an app-icon
 * dot, decoupled from `StatusBarNotification` / `NotificationListenerService.Ranking` so host JVM
 * tests (`./vos test`) and Robolectric tests exercise the exact production filtering logic.
 */
data class DotNotificationRecord(
    val key: String,
    val packageName: String,
    val userSerialNumber: Long,
    val canShowBadge: Boolean = true,
    val channelId: String? = "default",
    val channelCanShowBadge: Boolean = true,
    val isSuppressedByDnd: Boolean = false,
    val isBubbleSuppressed: Boolean = false,
    val isOngoing: Boolean = false,
    val isGroupSummary: Boolean = false,
    val hasTitleOrText: Boolean = true,
    /**
     * `Notification.getBadgeIconType()` (`BADGE_ICON_NONE = 0`, `BADGE_ICON_SMALL = 1`,
     * `BADGE_ICON_LARGE = 2`). Per AOSP `Notification.java:2032-2045,4813,5320`, `BADGE_ICON_NONE`
     * is the default for standard notifications and requests numeric/dot badging rather than
     * suppressing badges.
     */
    val badgeIconType: Int = BADGE_ICON_NONE,
) {
    val packageKey: DotPackageKey
        get() = DotPackageKey(packageName, userSerialNumber)

    companion object {
        const val BADGE_ICON_NONE = 0
        const val BADGE_ICON_SMALL = 1
        const val BADGE_ICON_LARGE = 2
    }
}

/**
 * Immutable set of active dot-worthy notification keys for one `(packageName, userSerialNumber)`,
 * ported from AOSP Launcher3 `packages/apps/Launcher3/src/com/android/launcher3/dot/DotInfo.kt`.
 *
 * VibeOS v5 displays orange dots only (no numeric counts), so [hasDot] is the sole UI query.
 */
data class DotInfo(
    val notificationKeys: Set<String> = emptySet(),
) {
    val hasDot: Boolean
        get() = notificationKeys.isNotEmpty()

    fun addKey(key: String): DotInfo =
        if (key in notificationKeys) this else DotInfo(notificationKeys + key)

    fun removeKey(key: String): DotInfo =
        if (key !in notificationKeys) this else DotInfo(notificationKeys - key)
}

/**
 * Dot-worthiness filter ported from:
 * - AOSP Launcher3 `NotificationListener.notificationIsValidForUI`
 *   (`packages/apps/Launcher3/src/com/android/launcher3/notification/NotificationListener.java:309-332`)
 * - AOSP `NotificationManagerService` `BadgeExtractor.process`
 *   (`frameworks/base/services/core/java/com/android/server/notification/BadgeExtractor.java:47-76`)
 * - Stock OnePlus `OplusLauncher` `NotificationListener.notificationIsValidForUI`
 *   (`com/android/launcher3/notification/NotificationListener.java:217-277`)
 */
object NotificationDotFilter {
    /** Matches `NotificationChannel.DEFAULT_CHANNEL_ID`. */
    const val DEFAULT_CHANNEL_ID = "miscellaneous"

    /**
     * Returns `true` when [record] should cause a notification dot on its app icon.
     *
     * Note on `Notification.getBadgeIconType()`: per AOSP `Notification.java:2032-2045,5320`,
     * `BADGE_ICON_NONE` (0) is the default on all notifications and means "show as number/dot
     * rather than an icon", never "hide badge", so all valid badge icon types are eligible.
     */
    fun isDotWorthy(record: DotNotificationRecord): Boolean {
        if (record.key.isEmpty() || record.packageName.isEmpty()) return false
        if (!record.canShowBadge) return false
        if (record.channelId == null || !record.channelCanShowBadge) return false
        if (record.isSuppressedByDnd) return false
        if (record.isBubbleSuppressed) return false
        if (record.channelId == DEFAULT_CHANNEL_ID && record.isOngoing) return false
        if (record.isGroupSummary) return false
        if (!record.hasTitleOrText) return false
        return true
    }
}

/**
 * Immutable UI snapshot of active notification dots, mirroring AOSP Launcher3's
 * `PopupDataProvider.getDotInfoForItem`
 * (`packages/apps/Launcher3/src/com/android/launcher3/popup/PopupDataProvider.java:112-137`)
 * and `FolderDotInfo.hasDot`
 * (`packages/apps/Launcher3/src/com/android/launcher3/dot/FolderDotInfo.java:35-53`).
 */
data class NotificationDotState(
    val dotsByPackage: Map<DotPackageKey, DotInfo> = emptyMap(),
    val badgingEnabled: Boolean = true,
) {
    /** True when `(packageName, userSerialNumber)` has at least one dot-worthy notification. */
    fun hasDot(packageName: String, userSerialNumber: Long): Boolean {
        if (!badgingEnabled) return false
        return dotsByPackage[DotPackageKey(packageName, userSerialNumber)]?.hasDot == true
    }

    /**
     * True when a home/dock/folder [WorkspaceItem.App] should display a dot.
     *
     * Direct Settings-action shortcuts (`intentAction != null`, such as Battery and Network) are
     * excluded so Settings notifications only badge the Settings app icon itself.
     */
    fun hasDot(app: WorkspaceItem.App): Boolean {
        if (app.intentAction != null) return false
        return hasDot(app.packageName, app.userSerialNumber)
    }

    /**
     * True when any app inside [folder] has a dot, matching Launcher3's `FolderIcon.updateDotInfo`
     * (`packages/apps/Launcher3/src/com/android/launcher3/folder/FolderIcon.java:529`) and
     * stock `OplusLauncher`'s `FolderDotInfo.hasDot` (`com/android/launcher3/dot/FolderDotInfo.java:33`).
     */
    fun hasFolderDot(folder: WorkspaceItem.Folder): Boolean {
        if (!badgingEnabled) return false
        return folder.items.any { hasDot(it) }
    }
}

/**
 * Stateful notification-key store mirroring `NotificationListener.mPackageUserToDotInfos`
 * (`packages/apps/Launcher3/src/com/android/launcher3/notification/NotificationListener.java:70-185`).
 */
class NotificationDotStore {
    private val dotsByPackage = LinkedHashMap<DotPackageKey, DotInfo>()
    private val keyToPackage = HashMap<String, DotPackageKey>()

    fun onPosted(record: DotNotificationRecord): Map<DotPackageKey, DotInfo> {
        if (!NotificationDotFilter.isDotWorthy(record)) {
            return onRemoved(record.key)
        }
        val pkgKey = record.packageKey
        val previousPkg = keyToPackage[record.key]
        if (previousPkg != null && previousPkg != pkgKey) {
            removeKeyFromPackage(previousPkg, record.key)
        }
        val current = dotsByPackage[pkgKey] ?: DotInfo()
        dotsByPackage[pkgKey] = current.addKey(record.key)
        keyToPackage[record.key] = pkgKey
        return snapshot()
    }

    fun onRemoved(notificationKey: String): Map<DotPackageKey, DotInfo> {
        val pkgKey = keyToPackage.remove(notificationKey) ?: return snapshot()
        removeKeyFromPackage(pkgKey, notificationKey)
        return snapshot()
    }

    fun onFullRefresh(records: List<DotNotificationRecord>): Map<DotPackageKey, DotInfo> {
        dotsByPackage.clear()
        keyToPackage.clear()
        for (record in records) {
            if (!NotificationDotFilter.isDotWorthy(record)) continue
            val pkgKey = record.packageKey
            val current = dotsByPackage[pkgKey] ?: DotInfo()
            dotsByPackage[pkgKey] = current.addKey(record.key)
            keyToPackage[record.key] = pkgKey
        }
        return snapshot()
    }

    fun clear(): Map<DotPackageKey, DotInfo> {
        dotsByPackage.clear()
        keyToPackage.clear()
        return emptyMap()
    }

    fun snapshot(): Map<DotPackageKey, DotInfo> = dotsByPackage.toMap()

    private fun removeKeyFromPackage(pkgKey: DotPackageKey, notificationKey: String) {
        val current = dotsByPackage[pkgKey] ?: return
        val updated = current.removeKey(notificationKey)
        if (updated.hasDot) {
            dotsByPackage[pkgKey] = updated
        } else {
            dotsByPackage.remove(pkgKey)
        }
    }
}
