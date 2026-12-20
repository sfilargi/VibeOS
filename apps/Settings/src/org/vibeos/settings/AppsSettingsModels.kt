/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.graphics.drawable.Drawable

/** UI state models for the native VibeOS v5 Apps pages (`v36-native-apps`). */

data class AppProfileTabUi(
    val userId: Int,
    val label: String,
    val isWorkProfile: Boolean = false,
)

data class AllAppListItemUi(
    val packageName: String,
    val uid: Int,
    val userId: Int,
    val label: String,
    val summary: String,
    val sizeBytes: Long = 0L,
    val enabled: Boolean = true,
    val isSystemApp: Boolean = false,
    val isUpdatedSystemApp: Boolean = false,
    val isInstantApp: Boolean = false,
    val isArchived: Boolean = false,
    val installed: Boolean = true,
    val icon: Drawable? = null,
)

data class AllAppsState(
    val profiles: List<AppProfileTabUi> = listOf(AppProfileTabUi(0, "Personal")),
    val selectedUserId: Int = 0,
    val apps: List<AllAppListItemUi> = emptyList(),
    val availableFilters: List<AppsSettingsLogic.AllAppsFilter> = emptyList(),
    val selectedFilter: AppsSettingsLogic.AllAppsFilter = AppsSettingsLogic.AllAppsFilter.ALL,
    val selectedSort: AppsSettingsLogic.AllAppsSort = AppsSettingsLogic.AllAppsSort.NAME,
    val showSystem: Boolean = false,
    val canResetPreferences: Boolean = true,
    val errorMessage: String? = null,
)

data class AppSpecialAccessEntryUi(
    val type: AppsSettingsLogic.SpecialAccessType,
    val title: String,
    val allowed: Boolean,
    val changeable: Boolean = true,
) {
    val summary: String get() = if (allowed) "Allowed" else "Not allowed"
}

data class AppInfoState(
    val packageName: String = "",
    val uid: Int = -1,
    val userId: Int = 0,
    val label: String = "",
    val versionText: String = "",
    val statusBadge: String? = null,
    val icon: Drawable? = null,
    val exists: Boolean = true,
    val isSystemApp: Boolean = false,
    val isEnabled: Boolean = true,
    val canOpen: Boolean = false,
    val showUninstall: Boolean = false,
    val uninstallEnabled: Boolean = false,
    val uninstallLabel: String = "Uninstall",
    val showDisableOrEnable: Boolean = false,
    val disableEnabled: Boolean = false,
    val showEnableInsteadOfDisable: Boolean = false,
    val canForceStop: Boolean = false,
    val showUninstallUpdates: Boolean = false,
    val showUninstallForAllUsers: Boolean = false,
    val showAllowRestrictedSettings: Boolean = false,
    val notificationsSummary: String = "Allowed",
    val permissionsSummary: String = "No permissions requested",
    val permissionsEnabled: Boolean = false,
    val showStorageRow: Boolean = true,
    val storageSummary: String = "0 B used in internal storage",
    val showDataUsageRow: Boolean = true,
    val dataUsageTitle: String = "Mobile data & Wi-Fi",
    val dataUsageSummary: String = "No data used",
    val dataUsageEnabled: Boolean = true,
    val showScreenTimeRow: Boolean = true,
    val screenTimeSummary: String = "0 min today",
    val showBatteryRow: Boolean = true,
    val batterySummary: String = "No battery usage data · Optimized",
    val showAppLanguageRow: Boolean = false,
    val appLanguageSummary: String = "System default",
    val showOpenByDefaultRow: Boolean = true,
    val openByDefaultSummary: String = "Don’t open supported links",
    val openByDefaultEnabled: Boolean = true,
    val showHibernationSection: Boolean = false,
    val hibernationSwitchChecked: Boolean = false,
    val hibernationSwitchEnabled: Boolean = false,
    val advancedEntries: List<AppSpecialAccessEntryUi> = emptyList(),
    val installerSummary: String? = null,
    val hasInAppSettings: Boolean = false,
    val errorMessage: String? = null,
)

data class AppStorageState(
    val packageName: String = "",
    val uid: Int = -1,
    val userId: Int = 0,
    val appLabel: String = "",
    val storageVolumeLabel: String = "Internal shared storage",
    val appSizeText: String = "0 B",
    val userDataSizeText: String = "0 B",
    val cacheSizeText: String = "0 B",
    val totalSizeText: String = "0 B",
    val dataBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val hasManageSpaceActivity: Boolean = false,
    val canClearData: Boolean = false,
    val canClearCache: Boolean = false,
    val restrictedByAdmin: Boolean = false,
    val errorMessage: String? = null,
)

data class AppDataUsageState(
    val packageName: String = "",
    val uid: Int = -1,
    val userId: Int = 0,
    val appLabel: String = "",
    val title: String = "Mobile data & Wi-Fi",
    val totalText: String = "0 B",
    val foregroundText: String = "0 B",
    val backgroundText: String = "0 B",
    val showBackgroundControls: Boolean = true,
    val backgroundDataAllowed: Boolean = true,
    val unrestrictedDataAllowed: Boolean = false,
    val controlsImmutable: Boolean = false,
    val restrictedByAdmin: Boolean = false,
    val errorMessage: String? = null,
)

data class AppBatteryState(
    val packageName: String = "",
    val uid: Int = -1,
    val userId: Int = 0,
    val appLabel: String = "",
    val usageSummary: String = "No battery usage data",
    val foregroundTimeText: String = "0 min",
    val backgroundTimeText: String = "0 min",
    val mode: AppsSettingsLogic.BatteryOptimizationMode =
        AppsSettingsLogic.BatteryOptimizationMode.OPTIMIZED,
    val mutable: Boolean = true,
    val immutableReason: String? = null,
    val errorMessage: String? = null,
) {
    val allowBackgroundUsage: Boolean
        get() = mode != AppsSettingsLogic.BatteryOptimizationMode.RESTRICTED
}

data class AppOpenByDefaultState(
    val packageName: String = "",
    val uid: Int = -1,
    val userId: Int = 0,
    val appLabel: String = "",
    val linkHandlingAllowed: Boolean = false,
    val canConfigureLinks: Boolean = false,
    val verifiedLinks: List<String> = emptyList(),
    val selectedLinks: List<String> = emptyList(),
    val availableLinksToAdd: List<String> = emptyList(),
    val hasOtherDefaults: Boolean = false,
    val errorMessage: String? = null,
)

data class AppLocaleOptionUi(
    val languageTag: String?,
    val displayName: String,
    val subtitle: String? = null,
    val selected: Boolean = false,
)

data class AppLanguageState(
    val packageName: String = "",
    val uid: Int = -1,
    val userId: Int = 0,
    val appLabel: String = "",
    val options: List<AppLocaleOptionUi> = emptyList(),
    val errorMessage: String? = null,
)

data class UnusedAppItemUi(
    val packageName: String,
    val uid: Int,
    val userId: Int,
    val label: String,
    val summary: String,
    val canUninstall: Boolean,
    val icon: Drawable? = null,
)

data class UnusedAppsState(
    val available: Boolean = true,
    val apps: List<UnusedAppItemUi> = emptyList(),
    val errorMessage: String? = null,
)

data class SpecialAccessCategoryUi(
    val type: AppsSettingsLogic.SpecialAccessType,
    val title: String,
    val summary: String,
    val allowedCount: Int,
    val totalCount: Int,
)

data class SpecialAccessOverviewState(
    val categories: List<SpecialAccessCategoryUi> = emptyList(),
    val errorMessage: String? = null,
)

data class SpecialAccessAppItemUi(
    val packageName: String,
    val uid: Int,
    val userId: Int,
    val label: String,
    val allowed: Boolean,
    val changeable: Boolean = true,
    val isSystemApp: Boolean = false,
    val icon: Drawable? = null,
) {
    val summary: String get() = if (allowed) "Allowed" else "Not allowed"
}

data class SpecialAccessListState(
    val type: AppsSettingsLogic.SpecialAccessType,
    val title: String,
    val profiles: List<AppProfileTabUi> = listOf(AppProfileTabUi(0, "Personal")),
    val selectedUserId: Int = 0,
    val showSystem: Boolean = false,
    val apps: List<SpecialAccessAppItemUi> = emptyList(),
    val errorMessage: String? = null,
)

data class SpecialAccessDetailState(
    val type: AppsSettingsLogic.SpecialAccessType,
    val title: String,
    val switchTitle: String,
    val footerText: String,
    val packageName: String,
    val uid: Int,
    val userId: Int,
    val appLabel: String,
    val versionText: String = "",
    val icon: Drawable? = null,
    val allowed: Boolean = false,
    val changeable: Boolean = true,
    val restrictedReason: String? = null,
    val errorMessage: String? = null,
)
