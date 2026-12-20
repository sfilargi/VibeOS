/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure-JVM business logic, eligibility rules, formatting, and AOSP 17 intent/special-access
 * mappings for the native VibeOS v5 Apps pages (`v36-native-apps`).
 *
 * Zero Android framework or Compose imports so every rule is covered by pure-JVM host tests.
 *
 * AOSP 17 references:
 * - `packages/apps/Settings/src/com/android/settings/spa/app/AllAppList.kt`
 * - `packages/apps/Settings/src/com/android/settings/spa/app/appinfo/AppInfoSettings.kt`
 * - `packages/apps/Settings/src/com/android/settings/spa/app/appinfo/AppButtonRepository.kt`
 * - `packages/apps/Settings/src/com/android/settings/spa/app/appinfo/AppDisableButton.kt`
 * - `packages/apps/Settings/src/com/android/settings/spa/app/appinfo/AppUninstallButton.kt`
 * - `packages/apps/Settings/src/com/android/settings/spa/app/appinfo/AppForceStopRepository.kt`
 * - `packages/apps/Settings/src/com/android/settings/applications/AppStorageSettings.java`
 * - `packages/apps/Settings/src/com/android/settings/fuelgauge/BatteryOptimizeUtils.java`
 * - `packages/apps/Settings/src/com/android/settings/spa/app/specialaccess/SpecialAppAccess.kt`
 */
object AppsSettingsLogic {

    /**
     * Special app access categories ported from AOSP 17
     * `packages/apps/Settings/src/com/android/settings/spa/app/specialaccess/SpecialAppAccess.kt:62-84`
     * and `packages/apps/Settings/res/xml/special_access.xml`.
     */
    enum class SpecialAccessType(
        val key: String,
        val title: String,
        val switchTitle: String,
        val footerText: String,
        val permission: String?,
        val opName: String?,
        val setModeByUid: Boolean,
        val denyWithIgnored: Boolean,
        val showInAppInfoAdvanced: Boolean,
        val broaderPermission: String? = null,
        val permissionHasAppOpFlag: Boolean = true,
    ) {
        ALL_FILES_ACCESS(
            key = "AllFilesAccess",
            title = "All files access",
            switchTitle = "Allow access to manage all files",
            footerText = "Allow this app to read, modify, and delete all files on this device or any connected storage volumes. If granted, app may access files without your explicit knowledge.",
            permission = "android.permission.MANAGE_EXTERNAL_STORAGE",
            opName = "android:manage_external_storage",
            setModeByUid = true,
            denyWithIgnored = false,
            showInAppInfoAdvanced = true,
        ),
        DISPLAY_OVER_OTHER_APPS(
            key = "DisplayOverOtherApps",
            title = "Display over other apps",
            switchTitle = "Allow display over other apps",
            footerText = "Allow this app to display on top of other apps you’re using. It may interfere with your use of other apps or change what you think you see in other apps.",
            permission = "android.permission.SYSTEM_ALERT_WINDOW",
            opName = "android:system_alert_window",
            setModeByUid = false,
            denyWithIgnored = false,
            showInAppInfoAdvanced = true,
        ),
        MEDIA_MANAGEMENT(
            key = "MediaManagementApps",
            title = "Media management apps",
            switchTitle = "Allow access to manage all media",
            footerText = "Allow this app to modify or delete media files without asking you each time.",
            permission = "android.permission.MANAGE_MEDIA",
            opName = "android:manage_media",
            setModeByUid = true,
            denyWithIgnored = false,
            showInAppInfoAdvanced = true,
        ),
        MEDIA_ROUTING_CONTROL(
            key = "MediaRoutingControl",
            title = "Media routing control",
            switchTitle = "Allow media routing control",
            footerText = "Allow this app to manage media playback and choose output devices for other apps.",
            permission = "android.permission.MEDIA_ROUTING_CONTROL",
            opName = "android:media_routing_control",
            setModeByUid = true,
            denyWithIgnored = false,
            showInAppInfoAdvanced = false,
        ),
        MODIFY_SYSTEM_SETTINGS(
            key = "ModifySystemSettings",
            title = "Modify system settings",
            switchTitle = "Allow modifying system settings",
            footerText = "Allow this app to modify system settings.",
            permission = "android.permission.WRITE_SETTINGS",
            opName = "android:write_settings",
            setModeByUid = false,
            denyWithIgnored = false,
            showInAppInfoAdvanced = true,
        ),
        USE_FULL_SCREEN_INTENT(
            key = "UseFullScreenIntent",
            title = "Full screen notifications",
            switchTitle = "Allow sending full screen notifications",
            footerText = "Allow this app to send full-screen notifications even when your device is locked.",
            permission = "android.permission.USE_FULL_SCREEN_INTENT",
            opName = "android:use_full_screen_intent",
            setModeByUid = true,
            denyWithIgnored = false,
            showInAppInfoAdvanced = true,
        ),
        PICTURE_IN_PICTURE(
            key = "PictureInPicture",
            title = "Picture-in-picture",
            switchTitle = "Allow picture-in-picture",
            footerText = "Allow this app to create a picture-in-picture window while the app is open or after you leave it (for example, to continue watching a video). This window displays on top of other apps you’re using.",
            permission = null,
            opName = "android:picture_in_picture",
            setModeByUid = false,
            denyWithIgnored = false,
            showInAppInfoAdvanced = true,
            permissionHasAppOpFlag = false,
        ),
        INSTALL_UNKNOWN_APPS(
            key = "InstallUnknownApps",
            title = "Install unknown apps",
            switchTitle = "Allow from this source",
            footerText = "Your phone and personal data are more vulnerable to attack by unknown apps. By installing apps from this source, you agree that you are responsible for any damage to your phone or loss of data that may result from their use.",
            permission = "android.permission.REQUEST_INSTALL_PACKAGES",
            opName = "android:request_install_packages",
            setModeByUid = false,
            denyWithIgnored = false,
            showInAppInfoAdvanced = true,
        ),
        ALARMS_AND_REMINDERS(
            key = "AlarmsAndReminders",
            title = "Alarms & reminders",
            switchTitle = "Allow setting alarms and reminders",
            footerText = "Allow this app to set alarms and schedule time-sensitive actions. This lets the app run in the background, which may use more battery. If this permission is off, existing alarms and time-based events scheduled by this app won’t work.",
            permission = "android.permission.SCHEDULE_EXACT_ALARM",
            opName = "android:schedule_exact_alarm",
            setModeByUid = true,
            denyWithIgnored = false,
            showInAppInfoAdvanced = true,
        ),
        USAGE_ACCESS(
            key = "UsageAccess",
            title = "Usage access",
            switchTitle = "Permit usage access",
            footerText = "Usage access allows an app to track what other apps you’re using and how often, as well as your carrier, language settings, and other details.",
            permission = "android.permission.PACKAGE_USAGE_STATS",
            opName = "android:get_usage_stats",
            setModeByUid = true,
            denyWithIgnored = true,
            showInAppInfoAdvanced = true,
        ),
        WIFI_CONTROL(
            key = "WifiControl",
            title = "Wi-Fi control",
            switchTitle = "Allow app to control Wi-Fi",
            footerText = "Allow this app to turn Wi-Fi on or off, scan and connect to Wi-Fi networks, add or remove networks, or start a local-only hotspot.",
            permission = "android.permission.CHANGE_WIFI_STATE",
            opName = "android:change_wifi_state",
            setModeByUid = false,
            denyWithIgnored = true,
            showInAppInfoAdvanced = false,
            broaderPermission = "android.permission.NETWORK_SETTINGS",
            permissionHasAppOpFlag = false,
        ),
        TURN_SCREEN_ON(
            key = "TurnScreenOnApps",
            title = "Turn screen on",
            switchTitle = "Allow turning screen on",
            footerText = "Allow this app to turn the screen on.",
            permission = "android.permission.TURN_SCREEN_ON",
            opName = "android:turn_screen_on",
            setModeByUid = true,
            denyWithIgnored = false,
            showInAppInfoAdvanced = false,
        ),
        LONG_BACKGROUND_TASKS(
            key = "LongBackgroundTasksApps",
            title = "Long background tasks",
            switchTitle = "Allow long background tasks",
            footerText = "Allow this app to run long-running user-initiated background tasks.",
            permission = "android.permission.RUN_USER_INITIATED_JOBS",
            opName = "android:run_user_initiated_jobs",
            setModeByUid = true,
            denyWithIgnored = false,
            showInAppInfoAdvanced = false,
        ),
        WRITE_SYSTEM_PREFERENCES(
            key = "WriteSystemPreferences",
            title = "Write system preferences",
            switchTitle = "Allow writing system preferences",
            footerText = "Allow this app to write system preferences on your behalf.",
            permission = "android.permission.WRITE_SYSTEM_PREFERENCES",
            opName = "android:write_system_preferences",
            setModeByUid = true,
            denyWithIgnored = false,
            showInAppInfoAdvanced = true,
        ),
        UNRESTRICTED_DATA(
            key = "UnrestrictedData",
            title = "Unrestricted mobile data",
            switchTitle = "Unrestricted mobile data usage",
            footerText = "Allow this app to have unrestricted data access when Data Saver is on.",
            permission = null,
            opName = null,
            setModeByUid = false,
            denyWithIgnored = false,
            showInAppInfoAdvanced = false,
            permissionHasAppOpFlag = false,
        );

        companion object {
            fun fromKey(key: String?): SpecialAccessType? =
                entries.firstOrNull { it.key.equals(key, ignoreCase = true) }
        }
    }

    /** Filter options mirroring `AllAppList.kt:178-183`. */
    enum class AllAppsFilter(val label: String) {
        ALL("All apps"),
        ENABLED("Enabled"),
        DISABLED("Disabled"),
        INSTANT("Instant apps"),
    }

    /** Sort modes for the All apps list. */
    enum class AllAppsSort(val label: String) {
        NAME("Name"),
        SIZE("Size"),
    }

    /** Battery optimization modes mirroring `BatteryOptimizeUtils.java:75-78`. */
    enum class BatteryOptimizationMode(val label: String, val summary: String) {
        UNRESTRICTED(
            label = "Unrestricted",
            summary = "Allow battery usage in background without restrictions. May use more battery.",
        ),
        OPTIMIZED(
            label = "Optimized",
            summary = "Optimize based on your usage. Recommended for most apps.",
        ),
        RESTRICTED(
            label = "Restricted",
            summary = "Restrict battery usage while in background. App may not work as expected.",
        ),
    }

    /** AppOps mode constants matching `android.app.AppOpsManager`. */
    const val APP_OPS_MODE_ALLOWED = 0
    const val APP_OPS_MODE_IGNORED = 1
    const val APP_OPS_MODE_ERRORED = 2
    const val APP_OPS_MODE_DEFAULT = 3

    /**
     * Resolves AOSP `BatteryOptimizeUtils.getAppOptimizationMode`
     * (`packages/apps/Settings/src/com/android/settings/fuelgauge/BatteryOptimizeUtils.java:103-115`).
     */
    fun resolveBatteryOptimizationMode(
        runAnyInBackgroundMode: Int,
        isPowerAllowlisted: Boolean,
    ): BatteryOptimizationMode = when {
        !isPowerAllowlisted && runAnyInBackgroundMode == APP_OPS_MODE_IGNORED ->
            BatteryOptimizationMode.RESTRICTED
        isPowerAllowlisted && runAnyInBackgroundMode == APP_OPS_MODE_ALLOWED ->
            BatteryOptimizationMode.UNRESTRICTED
        !isPowerAllowlisted && runAnyInBackgroundMode == APP_OPS_MODE_ALLOWED ->
            BatteryOptimizationMode.OPTIMIZED
        // Unknown (allowlisted + ignored) resolves to Unrestricted per ignoreUnknownMode=true.
        else -> BatteryOptimizationMode.UNRESTRICTED
    }

    /** Maps a desired [BatteryOptimizationMode] to `(appOpsMode, shouldBeAllowlisted)`. */
    fun encodeBatteryOptimizationMode(mode: BatteryOptimizationMode): Pair<Int, Boolean> = when (mode) {
        BatteryOptimizationMode.RESTRICTED -> Pair(APP_OPS_MODE_IGNORED, false)
        BatteryOptimizationMode.OPTIMIZED -> Pair(APP_OPS_MODE_ALLOWED, false)
        BatteryOptimizationMode.UNRESTRICTED -> Pair(APP_OPS_MODE_ALLOWED, true)
    }

    /**
     * Resolves an AppOps-backed permission state matching
     * `AppOpsPermissionController.kt:42-51` and `AppOpPermissionAppList.kt:120-128`.
     */
    fun resolveAppOpPermissionAllowed(
        appOpsMode: Int,
        hasGrantPermission: Boolean,
        hasBroaderPermission: Boolean = false,
    ): Boolean = when {
        hasBroaderPermission -> true
        appOpsMode == APP_OPS_MODE_ALLOWED -> true
        appOpsMode == APP_OPS_MODE_DEFAULT -> hasGrantPermission
        else -> false
    }

    /**
     * Available filter chips for `AllAppList`, matching `AllAppList.kt:99-111`.
     * Returns empty list when there are neither disabled nor instant apps.
     */
    fun availableAllAppsFilters(
        hasDisabled: Boolean,
        hasInstant: Boolean,
    ): List<AllAppsFilter> {
        if (!hasDisabled && !hasInstant) return emptyList()
        return buildList {
            add(AllAppsFilter.ALL)
            add(AllAppsFilter.ENABLED)
            if (hasDisabled) add(AllAppsFilter.DISABLED)
            if (hasInstant) add(AllAppsFilter.INSTANT)
        }
    }

    /**
     * Whether an app is treated as a hidden-by-default system app in `AllAppList` / Special Access,
     * matching `AppListRepository.kt:230-231`:
     * `app.isSystemApp && !app.isUpdatedSystemApp && app.packageName !in homeOrLauncherPackages`.
     */
    fun isSystemAppHiddenByDefault(
        isSystemApp: Boolean,
        isUpdatedSystemApp: Boolean,
        hasLauncherOrHomeActivity: Boolean,
    ): Boolean = isSystemApp && !isUpdatedSystemApp && !hasLauncherOrHomeActivity

    /**
     * Whether a package passes the base `AppListRepository` inclusion rules
     * (`AppListRepository.kt:247-257`).
     */
    fun isInAppList(
        isInstantApp: Boolean,
        showInstantApps: Boolean,
        isHiddenSystemModule: Boolean,
        hideWhenDisabled: Boolean,
        enabled: Boolean,
        isDisabledUntilUsed: Boolean,
        isDisabledByUser: Boolean,
    ): Boolean = when {
        !showInstantApps && isInstantApp -> false
        isHiddenSystemModule -> false
        hideWhenDisabled -> enabled && !isDisabledUntilUsed
        enabled -> true
        else -> isDisabledByUser
    }

    /**
     * Whether a system app's Disable button should be enabled, mirroring
     * `AppDisableButton.kt:61-91`.
     */
    fun canDisableSystemApp(
        isSystemApp: Boolean,
        isPackageStateProtected: Boolean,
        isSignedWithPlatformKey: Boolean,
        isResourceOverlay: Boolean,
        isKeepEnabledPackage: Boolean,
        isHomePackage: Boolean,
        isEssentialPackage: Boolean,
        isProfileOrDeviceOwner: Boolean,
        isDisallowControl: Boolean,
    ): Boolean {
        if (!isSystemApp) return false
        return !isPackageStateProtected &&
            !isSignedWithPlatformKey &&
            !isResourceOverlay &&
            !isKeepEnabledPackage &&
            !isHomePackage &&
            !isEssentialPackage &&
            !isProfileOrDeviceOwner &&
            !isDisallowControl
    }

    /**
     * Whether a user (non-system) app's Uninstall button should be enabled, mirroring
     * `AppButtonRepository.kt:88-109` & `119-134`.
     */
    fun canUninstallUserApp(
        isSystemApp: Boolean,
        isInstalled: Boolean,
        isArchived: Boolean,
        isProfileOrDeviceOwner: Boolean,
        isDisallowControl: Boolean,
        isHomePackage: Boolean,
        homePackageCount: Int,
        isCurrentDefaultHome: Boolean,
        isEnabledResourceOverlay: Boolean,
    ): Boolean {
        if (isSystemApp) return false
        if (!isInstalled && !isArchived) return false
        if (isProfileOrDeviceOwner || isDisallowControl || isEnabledResourceOverlay) return false
        if (isHomePackage) {
            if (homePackageCount <= 1) return false
            if (isCurrentDefaultHome && isSystemApp) return false
        }
        return true
    }

    /**
     * Whether the Force stop button should be enabled, mirroring
     * `AppForceStopRepository.kt:62-73`.
     */
    fun canForceStopApp(
        isActiveAdmin: Boolean,
        isDisallowControl: Boolean,
        isStoppedFlagSet: Boolean,
        restartedSinceStop: Boolean,
    ): Boolean = when {
        isActiveAdmin -> false
        isDisallowControl -> false
        !isStoppedFlagSet -> true
        else -> restartedSinceStop
    }

    /**
     * Whether Clear storage is enabled on `AppStorageSettings`, mirroring
     * `AppStorageSettings.java:328-360`.
     */
    fun canClearAppStorage(
        isSystemApp: Boolean,
        allowClearUserData: Boolean,
        hasActiveAdmins: Boolean,
        hasManageSpaceActivity: Boolean,
        dataBytes: Long,
        disallowAppsControl: Boolean,
    ): Boolean {
        if (disallowAppsControl) return false
        if (hasManageSpaceActivity) return true
        val isNonClearableSystemApp = isSystemApp && !allowClearUserData
        if (isNonClearableSystemApp || hasActiveAdmins) return false
        return dataBytes > 0L
    }

    /**
     * Whether Clear cache is enabled on `AppStorageSettings`, mirroring
     * `AppStorageSettings.java:510-530`.
     */
    fun canClearAppCache(
        cacheBytes: Long,
        disallowAppsControl: Boolean,
    ): Boolean = !disallowAppsControl && cacheBytes > 0L

    /** Formats a byte count cleanly matching Android's SI storage size conventions. */
    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1_000.0
        val mb = 1_000_000.0
        val gb = 1_000_000_000.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.1f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    /** Formats App info storage summary (`storage_summary_format`). */
    fun formatAppStorageSummary(totalBytes: Long, externalStorage: Boolean): String {
        val location = if (externalStorage) "external storage" else "internal storage"
        return "${formatBytes(totalBytes)} used in $location"
    }

    /** Formats App info battery summary (`battery_summary` / `no_battery_summary`). */
    fun formatAppBatterySummary(percent: Double?, mode: BatteryOptimizationMode): String {
        val usagePart = if (percent != null && percent >= 0.5) {
            "${percent.roundToInt()}% since last full charge"
        } else {
            "No battery usage data"
        }
        return "$usagePart · ${mode.label}"
    }

    /** Formats App info data usage summary. */
    fun formatAppDataUsageSummary(totalBytes: Long): String =
        if (totalBytes <= 0L) "No data used" else "${formatBytes(totalBytes)} used"

    /** Formats duration in milliseconds as `"1 hr 12 min"`, `"14 min"`, or `"< 1 min"`. */
    fun formatUsageDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "0 min"
        val totalMinutes = (durationMs / 60_000L).toInt()
        if (totalMinutes == 0) return "< 1 min"
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours > 0 && minutes > 0 -> "$hours hr $minutes min"
            hours > 0 -> "$hours hr"
            else -> "$minutes min"
        }
    }

    /** Formats Unused apps count summary mirroring `HibernatedAppsPreferenceController.java:75-83`. */
    fun formatUnusedAppsSummary(unusedCount: Int): String = when (unusedCount) {
        0 -> "0 unused apps"
        1 -> "1 unused app"
        else -> "$unusedCount unused apps"
    }

    /** Formats verified links row title mirroring `AppLaunchSettings.java`. */
    fun formatVerifiedLinksTitle(count: Int): String = when (count) {
        0 -> "No verified links"
        1 -> "1 verified link"
        else -> "$count verified links"
    }

    /** Formats special access category count summary (`"N apps allowed"`). */
    fun formatSpecialAccessCountSummary(allowedCount: Int, totalCount: Int): String = when {
        totalCount == 0 -> "No apps"
        allowedCount == 0 -> "None of $totalCount apps allowed"
        allowedCount == 1 -> "1 of $totalCount apps allowed"
        else -> "$allowedCount of $totalCount apps allowed"
    }

    /** Formats App info header version text (`"Version 1.2.3"`). */
    fun formatVersionLabel(versionName: String?, versionCode: Long): String {
        val clean = versionName?.trim().orEmpty()
        return if (clean.isNotEmpty()) "Version $clean" else "Version $versionCode"
    }

    /** Pure-JVM destination resolved from a public `android.settings.*` or VibeOS Apps intent. */
    sealed interface ResolvedAppsDestination {
        data class AppInfo(val packageName: String, val userId: Int) : ResolvedAppsDestination
        data object AllApps : ResolvedAppsDestination
        data object UnusedApps : ResolvedAppsDestination
        data object SpecialAccess : ResolvedAppsDestination
        data class SpecialAccessList(val type: SpecialAccessType) : ResolvedAppsDestination
        data class SpecialAccessDetail(
            val type: SpecialAccessType,
            val packageName: String,
            val userId: Int,
        ) : ResolvedAppsDestination
        data class AppStorage(val packageName: String, val userId: Int) : ResolvedAppsDestination
        data class AppDataUsage(val packageName: String, val userId: Int) : ResolvedAppsDestination
        data class AppOpenByDefault(val packageName: String, val userId: Int) : ResolvedAppsDestination
        data class AppLanguage(val packageName: String, val userId: Int) : ResolvedAppsDestination
    }

    /**
     * Maps every migrated public `android.settings.*` / `org.vibeos.settings.*` intent action
     * (plus optional `package:<pkg>` URI) to its native [ResolvedAppsDestination].
     *
     * Mirrors `packages/apps/Settings/AndroidManifest.xml` intent filters so third-party apps,
     * VibeOS Launcher, and VibeOS Settings all land in the single `org.vibeos.settings` task.
     */
    fun resolveAppsIntent(
        action: String?,
        packageFromUri: String?,
        userId: Int,
        specialAccessKeyExtra: String? = null,
    ): ResolvedAppsDestination? {
        val pkg = packageFromUri?.takeIf { it.isNotBlank() }
        return when (action) {
            SettingsActions.ACTION_APP_INFO,
            "android.settings.APPLICATION_DETAILS_SETTINGS",
            "android.intent.action.AUTO_REVOKE_PERMISSIONS" ->
                if (pkg != null) ResolvedAppsDestination.AppInfo(pkg, userId) else ResolvedAppsDestination.AllApps

            SettingsActions.ACTION_ALL_APPS,
            "android.settings.APPLICATION_SETTINGS",
            "android.settings.MANAGE_APPLICATIONS_SETTINGS",
            "android.settings.MANAGE_ALL_APPLICATIONS_SETTINGS" ->
                ResolvedAppsDestination.AllApps

            SettingsActions.ACTION_UNUSED_APPS ->
                ResolvedAppsDestination.UnusedApps

            SettingsActions.ACTION_SPECIAL_APP_ACCESS -> {
                val type = SpecialAccessType.fromKey(specialAccessKeyExtra)
                when {
                    type != null && pkg != null -> ResolvedAppsDestination.SpecialAccessDetail(type, pkg, userId)
                    type != null -> ResolvedAppsDestination.SpecialAccessList(type)
                    else -> ResolvedAppsDestination.SpecialAccess
                }
            }

            "com.android.settings.APP_STORAGE_SETTINGS" ->
                if (pkg != null) ResolvedAppsDestination.AppStorage(pkg, userId) else ResolvedAppsDestination.AllApps

            "android.settings.IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS" ->
                if (pkg != null) ResolvedAppsDestination.AppDataUsage(pkg, userId) else ResolvedAppsDestination.AllApps

            "android.settings.APP_OPEN_BY_DEFAULT_SETTINGS",
            "com.android.settings.APP_OPEN_BY_DEFAULT_SETTINGS" ->
                if (pkg != null) ResolvedAppsDestination.AppOpenByDefault(pkg, userId) else ResolvedAppsDestination.AllApps

            "android.settings.APP_LOCALE_SETTINGS" ->
                if (pkg != null) ResolvedAppsDestination.AppLanguage(pkg, userId) else ResolvedAppsDestination.AllApps

            "android.settings.action.MANAGE_OVERLAY_PERMISSION",
            "android.settings.MANAGE_APP_OVERLAY_PERMISSION" ->
                specialRoute(SpecialAccessType.DISPLAY_OVER_OTHER_APPS, pkg, userId)

            "android.settings.action.MANAGE_WRITE_SETTINGS" ->
                specialRoute(SpecialAccessType.MODIFY_SYSTEM_SETTINGS, pkg, userId)

            "android.settings.MANAGE_UNKNOWN_APP_SOURCES" ->
                specialRoute(SpecialAccessType.INSTALL_UNKNOWN_APPS, pkg, userId)

            "android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION",
            "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION" ->
                specialRoute(SpecialAccessType.ALL_FILES_ACCESS, pkg, userId)

            "android.settings.REQUEST_SCHEDULE_EXACT_ALARM" ->
                specialRoute(SpecialAccessType.ALARMS_AND_REMINDERS, pkg, userId)

            "android.settings.USAGE_ACCESS_SETTINGS" ->
                specialRoute(SpecialAccessType.USAGE_ACCESS, pkg, userId)

            "android.settings.PICTURE_IN_PICTURE_SETTINGS" ->
                specialRoute(SpecialAccessType.PICTURE_IN_PICTURE, pkg, userId)

            "android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT" ->
                specialRoute(SpecialAccessType.USE_FULL_SCREEN_INTENT, pkg, userId)

            "android.settings.REQUEST_MANAGE_MEDIA" ->
                specialRoute(SpecialAccessType.MEDIA_MANAGEMENT, pkg, userId)

            "android.settings.REQUEST_MEDIA_ROUTING_CONTROL" ->
                specialRoute(SpecialAccessType.MEDIA_ROUTING_CONTROL, pkg, userId)

            "android.settings.REQUEST_CHANGE_WIFI_STATE" ->
                specialRoute(SpecialAccessType.WIFI_CONTROL, pkg, userId)

            "android.settings.TURN_SCREEN_ON_SETTINGS" ->
                specialRoute(SpecialAccessType.TURN_SCREEN_ON, pkg, userId)

            "android.settings.action.WRITE_SYSTEM_PREFERENCES" ->
                specialRoute(SpecialAccessType.WRITE_SYSTEM_PREFERENCES, pkg, userId)

            else -> null
        }
    }

    private fun specialRoute(
        type: SpecialAccessType,
        pkg: String?,
        userId: Int,
    ): ResolvedAppsDestination = if (pkg != null) {
        ResolvedAppsDestination.SpecialAccessDetail(type, pkg, userId)
    } else {
        ResolvedAppsDestination.SpecialAccessList(type)
    }
}
