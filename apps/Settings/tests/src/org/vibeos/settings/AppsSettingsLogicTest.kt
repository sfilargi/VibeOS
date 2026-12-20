/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM unit tests for [AppsSettingsLogic] (`v36-native-apps`). */
class AppsSettingsLogicTest {

    @Test
    fun batteryOptimizationMode_roundTripsAllThreeModesAndUnknown() {
        for (mode in AppsSettingsLogic.BatteryOptimizationMode.entries) {
            val (opMode, allowlisted) = AppsSettingsLogic.encodeBatteryOptimizationMode(mode)
            assertEquals(
                mode,
                AppsSettingsLogic.resolveBatteryOptimizationMode(opMode, allowlisted),
            )
        }
        // Unknown (MODE_IGNORED + allowlisted) resolves to UNRESTRICTED per BatteryOptimizeUtils.
        assertEquals(
            AppsSettingsLogic.BatteryOptimizationMode.UNRESTRICTED,
            AppsSettingsLogic.resolveBatteryOptimizationMode(
                AppsSettingsLogic.APP_OPS_MODE_IGNORED,
                isPowerAllowlisted = true,
            ),
        )
    }

    @Test
    fun appOpPermissionAllowed_followsAospModesAndBroaderTrump() {
        assertTrue(
            AppsSettingsLogic.resolveAppOpPermissionAllowed(
                AppsSettingsLogic.APP_OPS_MODE_ALLOWED,
                hasGrantPermission = false,
            ),
        )
        assertTrue(
            AppsSettingsLogic.resolveAppOpPermissionAllowed(
                AppsSettingsLogic.APP_OPS_MODE_DEFAULT,
                hasGrantPermission = true,
            ),
        )
        assertFalse(
            AppsSettingsLogic.resolveAppOpPermissionAllowed(
                AppsSettingsLogic.APP_OPS_MODE_DEFAULT,
                hasGrantPermission = false,
            ),
        )
        assertFalse(
            AppsSettingsLogic.resolveAppOpPermissionAllowed(
                AppsSettingsLogic.APP_OPS_MODE_ERRORED,
                hasGrantPermission = true,
            ),
        )
        assertFalse(
            AppsSettingsLogic.resolveAppOpPermissionAllowed(
                AppsSettingsLogic.APP_OPS_MODE_IGNORED,
                hasGrantPermission = true,
            ),
        )
        assertTrue(
            AppsSettingsLogic.resolveAppOpPermissionAllowed(
                AppsSettingsLogic.APP_OPS_MODE_IGNORED,
                hasGrantPermission = false,
                hasBroaderPermission = true,
            ),
        )
    }

    @Test
    fun allAppsFilters_onlyAppearWhenDisabledOrInstantExist() {
        assertTrue(AppsSettingsLogic.availableAllAppsFilters(false, false).isEmpty())
        assertEquals(
            listOf(
                AppsSettingsLogic.AllAppsFilter.ALL,
                AppsSettingsLogic.AllAppsFilter.ENABLED,
                AppsSettingsLogic.AllAppsFilter.DISABLED,
            ),
            AppsSettingsLogic.availableAllAppsFilters(hasDisabled = true, hasInstant = false),
        )
        assertEquals(
            listOf(
                AppsSettingsLogic.AllAppsFilter.ALL,
                AppsSettingsLogic.AllAppsFilter.ENABLED,
                AppsSettingsLogic.AllAppsFilter.DISABLED,
                AppsSettingsLogic.AllAppsFilter.INSTANT,
            ),
            AppsSettingsLogic.availableAllAppsFilters(hasDisabled = true, hasInstant = true),
        )
    }

    @Test
    fun systemAppVisibilityAndAppListInclusion_matchAospRepositoryRules() {
        assertTrue(
            AppsSettingsLogic.isSystemAppHiddenByDefault(
                isSystemApp = true,
                isUpdatedSystemApp = false,
                hasLauncherOrHomeActivity = false,
            ),
        )
        assertFalse(
            AppsSettingsLogic.isSystemAppHiddenByDefault(
                isSystemApp = true,
                isUpdatedSystemApp = true,
                hasLauncherOrHomeActivity = false,
            ),
        )
        assertFalse(
            AppsSettingsLogic.isSystemAppHiddenByDefault(
                isSystemApp = true,
                isUpdatedSystemApp = false,
                hasLauncherOrHomeActivity = true,
            ),
        )
        assertFalse(
            AppsSettingsLogic.isInAppList(
                isInstantApp = true,
                showInstantApps = false,
                isHiddenSystemModule = false,
                hideWhenDisabled = false,
                enabled = true,
                isDisabledUntilUsed = false,
                isDisabledByUser = false,
            ),
        )
        assertTrue(
            AppsSettingsLogic.isInAppList(
                isInstantApp = false,
                showInstantApps = true,
                isHiddenSystemModule = false,
                hideWhenDisabled = false,
                enabled = false,
                isDisabledUntilUsed = false,
                isDisabledByUser = true,
            ),
        )
        assertFalse(
            AppsSettingsLogic.isInAppList(
                isInstantApp = false,
                showInstantApps = true,
                isHiddenSystemModule = true,
                hideWhenDisabled = false,
                enabled = true,
                isDisabledUntilUsed = false,
                isDisabledByUser = false,
            ),
        )
    }

    @Test
    fun appInfoButtonEligibility_matchesAospConditions() {
        // System app disable guards
        assertTrue(
            AppsSettingsLogic.canDisableSystemApp(
                isSystemApp = true,
                isPackageStateProtected = false,
                isSignedWithPlatformKey = false,
                isResourceOverlay = false,
                isKeepEnabledPackage = false,
                isHomePackage = false,
                isEssentialPackage = false,
                isProfileOrDeviceOwner = false,
                isDisallowControl = false,
            ),
        )
        assertFalse(
            AppsSettingsLogic.canDisableSystemApp(
                isSystemApp = true,
                isPackageStateProtected = false,
                isSignedWithPlatformKey = true,
                isResourceOverlay = false,
                isKeepEnabledPackage = false,
                isHomePackage = false,
                isEssentialPackage = false,
                isProfileOrDeviceOwner = false,
                isDisallowControl = false,
            ),
        )
        assertFalse(
            AppsSettingsLogic.canDisableSystemApp(
                isSystemApp = true,
                isPackageStateProtected = false,
                isSignedWithPlatformKey = false,
                isResourceOverlay = false,
                isKeepEnabledPackage = false,
                isHomePackage = true,
                isEssentialPackage = false,
                isProfileOrDeviceOwner = false,
                isDisallowControl = false,
            ),
        )

        // User app uninstall guards
        assertTrue(
            AppsSettingsLogic.canUninstallUserApp(
                isSystemApp = false,
                isInstalled = true,
                isArchived = false,
                isProfileOrDeviceOwner = false,
                isDisallowControl = false,
                isHomePackage = false,
                homePackageCount = 1,
                isCurrentDefaultHome = false,
                isEnabledResourceOverlay = false,
            ),
        )
        assertFalse(
            AppsSettingsLogic.canUninstallUserApp(
                isSystemApp = false,
                isInstalled = true,
                isArchived = false,
                isProfileOrDeviceOwner = false,
                isDisallowControl = false,
                isHomePackage = true,
                homePackageCount = 1,
                isCurrentDefaultHome = true,
                isEnabledResourceOverlay = false,
            ),
        )

        // Force stop guards
        assertTrue(AppsSettingsLogic.canForceStopApp(false, false, isStoppedFlagSet = false, restartedSinceStop = false))
        assertFalse(AppsSettingsLogic.canForceStopApp(false, false, isStoppedFlagSet = true, restartedSinceStop = false))
        assertTrue(AppsSettingsLogic.canForceStopApp(false, false, isStoppedFlagSet = true, restartedSinceStop = true))
        assertFalse(AppsSettingsLogic.canForceStopApp(isActiveAdmin = true, false, false, false))

        // Storage guards
        assertTrue(AppsSettingsLogic.canClearAppStorage(false, true, false, false, 4096L, false))
        assertFalse(AppsSettingsLogic.canClearAppStorage(true, false, false, false, 4096L, false))
        assertFalse(AppsSettingsLogic.canClearAppStorage(false, true, true, false, 4096L, false))
        assertFalse(AppsSettingsLogic.canClearAppStorage(false, true, false, false, 0L, false))
        assertTrue(AppsSettingsLogic.canClearAppStorage(true, false, true, hasManageSpaceActivity = true, 0L, false))
        assertTrue(AppsSettingsLogic.canClearAppCache(1024L, false))
        assertFalse(AppsSettingsLogic.canClearAppCache(0L, false))
        assertFalse(AppsSettingsLogic.canClearAppCache(1024L, disallowAppsControl = true))
    }

    @Test
    fun formatters_produceExpectedStrings() {
        assertEquals("0 B", AppsSettingsLogic.formatBytes(0))
        assertEquals("512 B", AppsSettingsLogic.formatBytes(512))
        assertEquals("12.5 KB", AppsSettingsLogic.formatBytes(12_500))
        assertEquals("48.2 MB", AppsSettingsLogic.formatBytes(48_200_000))
        assertEquals("1.50 GB", AppsSettingsLogic.formatBytes(1_500_000_000))
        assertEquals("48.2 MB used in internal storage", AppsSettingsLogic.formatAppStorageSummary(48_200_000, false))
        assertEquals("No data used", AppsSettingsLogic.formatAppDataUsageSummary(0))
        assertEquals("14% since last full charge · Optimized", AppsSettingsLogic.formatAppBatterySummary(13.8, AppsSettingsLogic.BatteryOptimizationMode.OPTIMIZED))
        assertEquals("No battery usage data · Restricted", AppsSettingsLogic.formatAppBatterySummary(null, AppsSettingsLogic.BatteryOptimizationMode.RESTRICTED))
        assertEquals("1 hr 15 min", AppsSettingsLogic.formatUsageDuration(75 * 60_000L))
        assertEquals("< 1 min", AppsSettingsLogic.formatUsageDuration(20_000L))
        assertEquals("0 unused apps", AppsSettingsLogic.formatUnusedAppsSummary(0))
        assertEquals("1 unused app", AppsSettingsLogic.formatUnusedAppsSummary(1))
        assertEquals("3 unused apps", AppsSettingsLogic.formatUnusedAppsSummary(3))
        assertEquals("2 verified links", AppsSettingsLogic.formatVerifiedLinksTitle(2))
        assertEquals("1 of 4 apps allowed", AppsSettingsLogic.formatSpecialAccessCountSummary(1, 4))
        assertEquals("Version 2.4.1", AppsSettingsLogic.formatVersionLabel("2.4.1", 20401))
    }

    @Test
    fun resolveAppsIntent_mapsEveryMigratedPublicAndVibeIntent() {
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.AppInfo("com.example.foo", 0),
            AppsSettingsLogic.resolveAppsIntent("android.settings.APPLICATION_DETAILS_SETTINGS", "com.example.foo", 0),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.AppInfo("com.example.work", 10),
            AppsSettingsLogic.resolveAppsIntent(SettingsActions.ACTION_APP_INFO, "com.example.work", 10),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.AllApps,
            AppsSettingsLogic.resolveAppsIntent("android.settings.MANAGE_ALL_APPLICATIONS_SETTINGS", null, 0),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.AllApps,
            AppsSettingsLogic.resolveAppsIntent("android.settings.MANAGE_APPLICATIONS_SETTINGS", null, 0),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.UnusedApps,
            AppsSettingsLogic.resolveAppsIntent(SettingsActions.ACTION_UNUSED_APPS, null, 0),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.AppStorage("com.example.foo", 0),
            AppsSettingsLogic.resolveAppsIntent("com.android.settings.APP_STORAGE_SETTINGS", "com.example.foo", 0),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.AppDataUsage("com.example.foo", 0),
            AppsSettingsLogic.resolveAppsIntent("android.settings.IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS", "com.example.foo", 0),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.AppOpenByDefault("com.example.foo", 0),
            AppsSettingsLogic.resolveAppsIntent("android.settings.APP_OPEN_BY_DEFAULT_SETTINGS", "com.example.foo", 0),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.AppLanguage("com.example.foo", 0),
            AppsSettingsLogic.resolveAppsIntent("android.settings.APP_LOCALE_SETTINGS", "com.example.foo", 0),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.SpecialAccessList(AppsSettingsLogic.SpecialAccessType.DISPLAY_OVER_OTHER_APPS),
            AppsSettingsLogic.resolveAppsIntent("android.settings.action.MANAGE_OVERLAY_PERMISSION", null, 0),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.SpecialAccessDetail(
                AppsSettingsLogic.SpecialAccessType.DISPLAY_OVER_OTHER_APPS,
                "com.example.foo",
                0,
            ),
            AppsSettingsLogic.resolveAppsIntent("android.settings.action.MANAGE_OVERLAY_PERMISSION", "com.example.foo", 0),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.SpecialAccessDetail(
                AppsSettingsLogic.SpecialAccessType.ALL_FILES_ACCESS,
                "com.example.files",
                0,
            ),
            AppsSettingsLogic.resolveAppsIntent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION", "com.example.files", 0),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.SpecialAccessDetail(
                AppsSettingsLogic.SpecialAccessType.USE_FULL_SCREEN_INTENT,
                "com.example.alarm",
                0,
            ),
            AppsSettingsLogic.resolveAppsIntent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", "com.example.alarm", 0),
        )
        assertEquals(
            AppsSettingsLogic.ResolvedAppsDestination.SpecialAccessList(AppsSettingsLogic.SpecialAccessType.USAGE_ACCESS),
            AppsSettingsLogic.resolveAppsIntent("android.settings.USAGE_ACCESS_SETTINGS", null, 0),
        )
        assertNull(AppsSettingsLogic.resolveAppsIntent("android.settings.WIRELESS_SETTINGS", null, 0))
    }
}
