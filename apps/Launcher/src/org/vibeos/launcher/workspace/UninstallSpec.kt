// SPDX-License-Identifier: Apache-2.0
package org.vibeos.launcher.workspace

/**
 * When Home offers the "Uninstall" drop target, ported from AOSP Launcher3
 * `SecondaryDropTarget.supportsDrop` / `getUninstallTarget` and `UserCache.isUninstallDisabled`:
 * the activity must still resolve, the app must not be a system app (`ApplicationInfo.FLAG_SYSTEM`,
 * so preinstalled apps never offer it, even when updated), the profile must not be the private
 * space, and the user must not carry `DISALLOW_UNINSTALL_APPS` or `DISALLOW_APPS_CONTROL`.
 */
object UninstallSpec {
    fun canUninstall(
        resolves: Boolean,
        isSystemApp: Boolean,
        isPrivateProfile: Boolean,
        uninstallRestricted: Boolean,
    ): Boolean = resolves && !isSystemApp && !isPrivateProfile && !uninstallRestricted

    /** Launcher3 `R.string.delete_package_intent`: DELETE, NEW_TASK | EXCLUDE_FROM_RECENTS. */
    const val DELETE_INTENT_FLAGS: Int = 0x10800000
}
