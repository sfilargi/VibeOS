/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.graphics.Color
import android.net.NetworkPolicyManager
import android.net.Uri
import android.os.UserHandle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Robolectric behavior, intent-resolution, failure-handling, and RNG screenshot tests for
 * all native VibeOS v5 Apps pages (`v36-native-apps`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class NativeAppsSettingsRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private class FakeAppsBridge : AppsPlatformBridge {
        var throwOnForceStop: Throwable? = null
        var throwOnSetAppOp: Throwable? = null
        var throwOnClearCache: Throwable? = null
        var throwOnNetworkPolicy: Throwable? = null
        var throwOnDomainChange: Throwable? = null
        var throwOnLocaleChange: Throwable? = null

        val profileList = mutableListOf(
            AppProfileTabUi(0, "Personal", false),
            AppProfileTabUi(10, "Work", true),
        )
        val packages = LinkedHashMap<Pair<String, Int>, AppsPlatformBridge.InstalledPackageRecord>()
        val launcherPkgs = mutableSetOf("com.example.chat", "com.example.music", "com.example.sys")
        val storageByPkg = LinkedHashMap<String, AppsPlatformBridge.StorageBreakdown>()
        val networkUsageByUid = LinkedHashMap<Int, AppsPlatformBridge.NetworkUsageBreakdown>()
        val uidPolicies = LinkedHashMap<Int, Int>()
        val batteryByPkg = LinkedHashMap<String, AppsPlatformBridge.BatteryUsageInfo>()
        val screenTimeByPkg = LinkedHashMap<String, Long>()
        val powerAllowlist = mutableSetOf<String>()
        val sysPowerApps = mutableSetOf<String>()
        val appOps = LinkedHashMap<Triple<String, Int, String>, Int>()
        val grantedPerms = mutableSetOf<Pair<String, String>>()
        val domainStates = LinkedHashMap<String, AppsPlatformBridge.DomainVerificationInfo>()
        val otherDefaults = mutableSetOf<String>()
        val supportedLocales = LinkedHashMap<String, List<Locale>>()
        val currentLocale = LinkedHashMap<String, Locale?>()
        val hibernating = LinkedHashMap<String, Long>()
        val restrictedSettingsPkgs = mutableSetOf<String>()
        val launchedApps = mutableListOf<String>()
        val launchedPermissions = mutableListOf<String>()
        val uninstalledPkgs = mutableListOf<Pair<String, Boolean>>()
        var resetPrefsCount = 0

        override fun myUserId(): Int = 0
        override fun getProfiles(): List<AppProfileTabUi> = profileList
        override fun isAdminUser(userId: Int): Boolean = true
        override fun hasUserRestriction(restriction: String, userId: Int): Boolean = false
        override fun getInstalledPackages(userId: Int): List<AppsPlatformBridge.InstalledPackageRecord> =
            packages.values.filter { it.userId == userId }
        override fun getPackageRecord(packageName: String, userId: Int) =
            packages[packageName to userId]
        override fun getLauncherAndHomePackages(userId: Int): Set<String> = launcherPkgs
        override fun getHomePackages(): Pair<Set<String>, String?> = Pair(setOf("org.vibeos.launcher"), "org.vibeos.launcher")
        override fun getHiddenSystemModules(): Set<String> = emptySet()
        override fun getHideWhenDisabledPackages(): Set<String> = emptySet()
        override fun hasLaunchIntent(packageName: String, userId: Int): Boolean = packageName in launcherPkgs
        override fun launchApp(packageName: String, userId: Int) { launchedApps += packageName }
        override fun hasInAppSettingsIntent(packageName: String, userId: Int): Boolean = false
        override fun launchInAppSettings(packageName: String, userId: Int) {}
        override fun isPackageStateProtected(packageName: String, userId: Int): Boolean = false
        override fun isActiveAdmin(packageName: String, userId: Int): Boolean = false
        override fun isProfileOrDeviceOwner(packageName: String, userId: Int): Boolean = false
        override fun isUninstallInQueue(packageName: String): Boolean = false
        override fun isEnabledResourceOverlay(packageName: String, userId: Int): Boolean = false
        override fun isEssentialOrKeepEnabledPackage(packageName: String): Boolean = false
        override fun isOtherUserInstalled(packageName: String, excludeUserId: Int): Boolean =
            packages.keys.any { it.first == packageName && it.second != excludeUserId }
        override fun queryPackageRestarted(packageName: String, uid: Int, userId: Int): Boolean = false

        override fun setApplicationEnabledSetting(packageName: String, userId: Int, newState: Int) {
            val cur = packages[packageName to userId] ?: return
            val enabled = newState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            packages[packageName to userId] = cur.copy(enabled = enabled, enabledSetting = newState)
        }

        override fun forceStopPackage(packageName: String, uid: Int, userId: Int) {
            throwOnForceStop?.let { throw it }
            val cur = packages[packageName to userId] ?: return
            packages[packageName to userId] = cur.copy(isStopped = true)
        }

        override fun startUninstallActivity(packageName: String, userId: Int, forAllUsers: Boolean) {
            uninstalledPkgs += packageName to forAllUsers
        }

        override fun canClearRestrictedSettings(packageName: String, uid: Int): Boolean =
            packageName in restrictedSettingsPkgs

        override fun clearRestrictedSettings(packageName: String, uid: Int) {
            restrictedSettingsPkgs.remove(packageName)
        }

        override fun getInstallerLabel(packageName: String, userId: Int): String? =
            if (packageName == "com.example.chat") "F-Droid" else null

        override fun getStorageBreakdown(record: AppsPlatformBridge.InstalledPackageRecord) =
            storageByPkg[record.packageName] ?: AppsPlatformBridge.StorageBreakdown(0, 0, 0)

        override fun clearAppUserData(packageName: String, userId: Int): Boolean {
            val cur = storageByPkg[packageName] ?: return false
            storageByPkg[packageName] = cur.copy(dataBytes = 0L, cacheBytes = 0L)
            return true
        }

        override fun clearAppCache(packageName: String, userId: Int): Boolean {
            throwOnClearCache?.let { throw it }
            val cur = storageByPkg[packageName] ?: return false
            storageByPkg[packageName] = cur.copy(cacheBytes = 0L)
            return true
        }

        override fun launchManageSpaceActivity(packageName: String, className: String, userId: Int) {}
        override fun isBandwidthControlEnabled(): Boolean = true
        override fun getNetworkUsage(uid: Int) =
            networkUsageByUid[uid] ?: AppsPlatformBridge.NetworkUsageBreakdown(0, 0, true)
        override fun getUidNetworkPolicy(uid: Int): Int = uidPolicies[uid] ?: NetworkPolicyManager.POLICY_NONE
        override fun addUidNetworkPolicy(uid: Int, policy: Int) {
            throwOnNetworkPolicy?.let { throw it }
            uidPolicies[uid] = (uidPolicies[uid] ?: 0) or policy
        }
        override fun removeUidNetworkPolicy(uid: Int, policy: Int) {
            throwOnNetworkPolicy?.let { throw it }
            uidPolicies[uid] = (uidPolicies[uid] ?: 0) and policy.inv()
        }
        override fun isImmutableBackgroundDataPackage(packageName: String): Boolean = false
        override fun getBatteryUsage(packageName: String, uid: Int) =
            batteryByPkg[packageName] ?: AppsPlatformBridge.BatteryUsageInfo(null, 0, 0)
        override fun getTodayScreenTimeMs(packageName: String): Long = screenTimeByPkg[packageName] ?: 0L
        override fun isPowerAllowlisted(packageName: String): Boolean = packageName in powerAllowlist
        override fun isSystemOrDefaultPowerApp(packageName: String): Boolean = packageName in sysPowerApps
        override fun addPowerAllowlist(packageName: String) { powerAllowlist += packageName }
        override fun removePowerAllowlist(packageName: String) { powerAllowlist -= packageName }

        override fun checkAppOp(opName: String, uid: Int, packageName: String): Int =
            appOps[Triple(opName, uid, packageName)] ?: AppsSettingsLogic.APP_OPS_MODE_DEFAULT

        override fun setAppOp(opName: String, uid: Int, packageName: String, mode: Int, byUid: Boolean) {
            throwOnSetAppOp?.let { throw it }
            appOps[Triple(opName, uid, packageName)] = mode
        }

        override fun getAppOpPermissionPackages(permission: String, userId: Int): Set<String> =
            packages.values.filter { it.userId == userId && permission in it.requestedPermissions }
                .map { it.packageName }.toSet()

        override fun hasGrantPermission(permission: String, packageName: String, userId: Int): Boolean =
            (permission to packageName) in grantedPerms

        override fun isWatchRoleHolder(packageName: String): Boolean = false

        override fun getPermissionSummary(packageName: String, userId: Int) =
            AppsPlatformBridge.PermissionSummaryResult("Camera, Microphone", enabled = true)

        override fun launchManagePermissions(packageName: String, userId: Int) {
            launchedPermissions += packageName
        }

        override fun isBrowserApp(packageName: String, userId: Int): Boolean = false
        override fun getDomainVerificationState(packageName: String, userId: Int) = domainStates[packageName]
        override fun setDomainLinkHandlingAllowed(packageName: String, userId: Int, allowed: Boolean) {
            throwOnDomainChange?.let { throw it }
            val cur = domainStates[packageName] ?: return
            domainStates[packageName] = cur.copy(linkHandlingAllowed = allowed)
        }
        override fun setDomainUserSelection(
            packageName: String,
            userId: Int,
            identifier: UUID,
            domains: Set<String>,
            enabled: Boolean,
        ) {
            throwOnDomainChange?.let { throw it }
            val cur = domainStates[packageName] ?: return
            val updated = cur.hostToStateMap.toMutableMap()
            val targetState = if (enabled) {
                DomainVerificationUserState.DOMAIN_STATE_SELECTED
            } else {
                DomainVerificationUserState.DOMAIN_STATE_NONE
            }
            domains.forEach { updated[it] = targetState }
            domainStates[packageName] = cur.copy(hostToStateMap = updated)
        }
        override fun hasOtherDefaultPreferences(packageName: String, userId: Int): Boolean =
            packageName in otherDefaults
        override fun clearOtherDefaultPreferences(packageName: String, userId: Int) {
            otherDefaults -= packageName
        }

        override fun getAppSupportedLocales(packageName: String, userId: Int): List<Locale> =
            supportedLocales[packageName].orEmpty()
        override fun getAppCurrentLocale(packageName: String, userId: Int): Locale? =
            currentLocale[packageName]
        override fun setAppLocale(packageName: String, userId: Int, locale: Locale?) {
            throwOnLocaleChange?.let { throw it }
            currentLocale[packageName] = locale
        }

        override fun isHibernationEnabled(): Boolean = true
        override fun isHibernationEligible(packageName: String, userId: Int): Boolean = true
        override fun getHibernatingApps(userId: Int): List<AppsPlatformBridge.HibernatingAppRecord> =
            hibernating.map { (k, v) -> AppsPlatformBridge.HibernatingAppRecord(k, v) }
        override fun setHibernating(packageName: String, userId: Int, hibernating: Boolean) {
            if (hibernating) this.hibernating[packageName] = 0L else this.hibernating.remove(packageName)
        }

        override fun resetAllAppPreferences(userId: Int) {
            resetPrefsCount++
        }
    }

    private fun sampleBridge(): FakeAppsBridge = FakeAppsBridge().apply {
        packages["com.example.chat" to 0] = AppsPlatformBridge.InstalledPackageRecord(
            packageName = "com.example.chat",
            uid = 10201,
            userId = 0,
            label = "Signal",
            versionName = "7.32.1",
            versionCode = 73201L,
            enabled = true,
            enabledSetting = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            isSystemApp = false,
            isUpdatedSystemApp = false,
            isInstantApp = false,
            isArchived = false,
            installed = true,
            isStopped = false,
            allowClearUserData = true,
            externalStorage = false,
            isResourceOverlay = false,
            isSignedWithPlatformKey = false,
            targetSdkVersion = 36,
            manageSpaceActivityName = null,
            requestedPermissions = setOf(
                Manifest.permission.SYSTEM_ALERT_WINDOW,
                Manifest.permission.SCHEDULE_EXACT_ALARM,
                Manifest.permission.USE_FULL_SCREEN_INTENT,
                Manifest.permission.REQUEST_INSTALL_PACKAGES,
            ),
            supportsPictureInPicture = true,
        )
        packages["com.example.music" to 0] = AppsPlatformBridge.InstalledPackageRecord(
            packageName = "com.example.music",
            uid = 10202,
            userId = 0,
            label = "AntennaPod",
            versionName = "3.6.0",
            versionCode = 30600L,
            enabled = false,
            enabledSetting = PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            isSystemApp = true,
            isUpdatedSystemApp = true,
            isInstantApp = false,
            isArchived = false,
            installed = true,
            isStopped = true,
            allowClearUserData = true,
            externalStorage = false,
            isResourceOverlay = false,
            isSignedWithPlatformKey = false,
            targetSdkVersion = 35,
            manageSpaceActivityName = null,
            requestedPermissions = setOf(Manifest.permission.MANAGE_EXTERNAL_STORAGE),
            supportsPictureInPicture = false,
        )
        packages["com.example.sysbg" to 0] = AppsPlatformBridge.InstalledPackageRecord(
            packageName = "com.example.sysbg",
            uid = 10203,
            userId = 0,
            label = "System Carrier Helper",
            versionName = "17",
            versionCode = 17L,
            enabled = true,
            enabledSetting = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            isSystemApp = true,
            isUpdatedSystemApp = false,
            isInstantApp = false,
            isArchived = false,
            installed = true,
            isStopped = false,
            allowClearUserData = false,
            externalStorage = false,
            isResourceOverlay = false,
            isSignedWithPlatformKey = true,
            targetSdkVersion = 36,
            manageSpaceActivityName = null,
            requestedPermissions = setOf(Manifest.permission.PACKAGE_USAGE_STATS),
            supportsPictureInPicture = false,
        )
        packages["com.example.workmail" to 10] = AppsPlatformBridge.InstalledPackageRecord(
            packageName = "com.example.workmail",
            uid = 1010204,
            userId = 10,
            label = "Work Mail",
            versionName = "2.1",
            versionCode = 21L,
            enabled = true,
            enabledSetting = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            isSystemApp = false,
            isUpdatedSystemApp = false,
            isInstantApp = false,
            isArchived = false,
            installed = true,
            isStopped = false,
            allowClearUserData = true,
            externalStorage = false,
            isResourceOverlay = false,
            isSignedWithPlatformKey = false,
            targetSdkVersion = 36,
            manageSpaceActivityName = null,
            requestedPermissions = emptySet(),
            supportsPictureInPicture = false,
        )
        storageByPkg["com.example.chat"] = AppsPlatformBridge.StorageBreakdown(
            appBytes = 142_000_000L,
            dataBytes = 86_400_000L,
            cacheBytes = 18_200_000L,
        )
        storageByPkg["com.example.music"] = AppsPlatformBridge.StorageBreakdown(
            appBytes = 24_000_000L,
            dataBytes = 4_000_000L,
            cacheBytes = 1_200_000L,
        )
        networkUsageByUid[10201] = AppsPlatformBridge.NetworkUsageBreakdown(
            foregroundBytes = 128_500_000L,
            backgroundBytes = 22_300_000L,
            isMobileDataCapable = true,
        )
        batteryByPkg["com.example.chat"] = AppsPlatformBridge.BatteryUsageInfo(
            percentOfTotal = 9.4,
            foregroundTimeMs = 47 * 60_000L,
            backgroundTimeMs = 12 * 60_000L,
        )
        screenTimeByPkg["com.example.chat"] = 47 * 60_000L
        appOps[Triple(AppOpsManager.OPSTR_RUN_ANY_IN_BACKGROUND, 10201, "com.example.chat")] =
            AppsSettingsLogic.APP_OPS_MODE_ALLOWED
        appOps[Triple(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, 10201, "com.example.chat")] =
            AppsSettingsLogic.APP_OPS_MODE_ALLOWED
        appOps[Triple(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, 10201, "com.example.chat")] =
            AppsSettingsLogic.APP_OPS_MODE_ALLOWED
        domainStates["com.example.chat"] = AppsPlatformBridge.DomainVerificationInfo(
            identifier = UUID.fromString("11111111-2222-3333-4444-555555555555"),
            linkHandlingAllowed = true,
            hostToStateMap = mapOf(
                "signal.me" to DomainVerificationUserState.DOMAIN_STATE_VERIFIED,
                "signal.group" to DomainVerificationUserState.DOMAIN_STATE_SELECTED,
                "signal.art" to DomainVerificationUserState.DOMAIN_STATE_NONE,
            ),
        )
        otherDefaults += "com.example.chat"
        supportedLocales["com.example.chat"] = listOf(Locale.US, Locale.forLanguageTag("el-GR"), Locale.GERMANY)
        hibernating["com.example.music"] = 14_500_000L
        restrictedSettingsPkgs += "com.example.chat"
    }

    @Test
    fun backendRoundTripsAllAppsAppInfoStorageDataBatteryOpenByDefaultLanguageUnusedAndSpecialAccess() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bridge = sampleBridge()
        val repo = AppsBackendRepository(ctx, bridge)

        // All apps: Personal profile hides pure system background app by default; Show system reveals it.
        val personalDefault = repo.loadAllAppsState(selectedUserId = 0, showSystem = false)
        assertEquals(2, personalDefault.profiles.size)
        assertEquals(listOf("com.example.music", "com.example.chat"), personalDefault.apps.map { it.packageName })
        assertTrue(AppsSettingsLogic.AllAppsFilter.DISABLED in personalDefault.availableFilters)

        val personalWithSys = repo.loadAllAppsState(selectedUserId = 0, showSystem = true)
        assertEquals(3, personalWithSys.apps.size)

        val disabledOnly = repo.loadAllAppsState(
            selectedUserId = 0,
            filter = AppsSettingsLogic.AllAppsFilter.DISABLED,
        )
        assertEquals(listOf("com.example.music"), disabledOnly.apps.map { it.packageName })

        val sortedBySize = repo.loadAllAppsState(
            selectedUserId = 0,
            sort = AppsSettingsLogic.AllAppsSort.SIZE,
        )
        assertEquals("com.example.chat", sortedBySize.apps.first().packageName)

        // Work profile split
        val workApps = repo.loadAllAppsState(selectedUserId = 10)
        assertEquals(listOf("com.example.workmail"), workApps.apps.map { it.packageName })

        // Reset app preferences
        assertTrue(repo.resetAppPreferences(0).isOk)
        assertEquals(1, bridge.resetPrefsCount)

        // App info checks & actions
        val chatInfo = repo.loadAppInfoState("com.example.chat", 0)
        assertTrue(chatInfo.canOpen)
        assertTrue(chatInfo.showUninstall)
        assertTrue(chatInfo.uninstallEnabled)
        assertTrue(chatInfo.canForceStop)
        assertTrue(chatInfo.showAllowRestrictedSettings)
        assertTrue(chatInfo.showAppLanguageRow)
        assertEquals("Camera, Microphone", chatInfo.permissionsSummary)
        assertEquals("Installed from F-Droid", chatInfo.installerSummary)
        assertTrue(chatInfo.advancedEntries.any { it.type == AppsSettingsLogic.SpecialAccessType.DISPLAY_OVER_OTHER_APPS && it.allowed })
        assertTrue(chatInfo.advancedEntries.any { it.type == AppsSettingsLogic.SpecialAccessType.PICTURE_IN_PICTURE && it.allowed })

        assertTrue(repo.forceStopApp("com.example.chat", 10201, 0).isOk)
        assertFalse(repo.loadAppInfoState("com.example.chat", 0).canForceStop)

        assertTrue(repo.allowRestrictedSettings("com.example.chat", 10201).isOk)
        assertFalse(repo.loadAppInfoState("com.example.chat", 0).showAllowRestrictedSettings)

        // Enable / Disable system app
        assertTrue(repo.setAppEnabled("com.example.music", 0, enabled = true).isOk)
        assertTrue(repo.loadAppInfoState("com.example.music", 0).isEnabled)
        assertTrue(repo.setAppEnabled("com.example.music", 0, enabled = false).isOk)
        assertFalse(repo.loadAppInfoState("com.example.music", 0).isEnabled)

        // Storage & cache
        val storageBefore = repo.loadAppStorageState("com.example.chat", 0)
        assertTrue(storageBefore.canClearCache)
        assertTrue(storageBefore.canClearData)
        assertTrue(repo.clearAppCache("com.example.chat", 0).isOk)
        assertFalse(repo.loadAppStorageState("com.example.chat", 0).canClearCache)
        assertTrue(repo.clearAppStorage("com.example.chat", 0).isOk)
        assertFalse(repo.loadAppStorageState("com.example.chat", 0).canClearData)

        // Mobile data & Wi-Fi
        val dataBefore = repo.loadAppDataUsageState("com.example.chat", 0)
        assertTrue(dataBefore.backgroundDataAllowed)
        assertFalse(dataBefore.unrestrictedDataAllowed)
        assertTrue(repo.setUnrestrictedDataAllowed(10201, true).isOk)
        assertTrue(repo.loadAppDataUsageState("com.example.chat", 0).unrestrictedDataAllowed)
        assertTrue(repo.setBackgroundDataAllowed(10201, false).isOk)
        assertFalse(repo.loadAppDataUsageState("com.example.chat", 0).backgroundDataAllowed)

        // App battery usage
        assertEquals(
            AppsSettingsLogic.BatteryOptimizationMode.OPTIMIZED,
            repo.loadAppBatteryState("com.example.chat", 0).mode,
        )
        assertTrue(
            repo.setBatteryOptimizationMode(
                "com.example.chat",
                10201,
                AppsSettingsLogic.BatteryOptimizationMode.UNRESTRICTED,
            ).isOk,
        )
        assertEquals(
            AppsSettingsLogic.BatteryOptimizationMode.UNRESTRICTED,
            repo.loadAppBatteryState("com.example.chat", 0).mode,
        )
        assertTrue(
            repo.setBatteryOptimizationMode(
                "com.example.chat",
                10201,
                AppsSettingsLogic.BatteryOptimizationMode.RESTRICTED,
            ).isOk,
        )
        assertEquals(
            AppsSettingsLogic.BatteryOptimizationMode.RESTRICTED,
            repo.loadAppBatteryState("com.example.chat", 0).mode,
        )

        // Open by default
        val openBefore = repo.loadAppOpenByDefaultState("com.example.chat", 0)
        assertTrue(openBefore.linkHandlingAllowed)
        assertEquals(listOf("signal.me"), openBefore.verifiedLinks)
        assertEquals(listOf("signal.group"), openBefore.selectedLinks)
        assertEquals(listOf("signal.art"), openBefore.availableLinksToAdd)
        assertTrue(openBefore.hasOtherDefaults)
        assertTrue(repo.setDomainSelected("com.example.chat", 0, "signal.art", true).isOk)
        assertTrue("signal.art" in repo.loadAppOpenByDefaultState("com.example.chat", 0).selectedLinks)
        assertTrue(repo.setDomainLinkHandlingAllowed("com.example.chat", 0, false).isOk)
        assertFalse(repo.loadAppOpenByDefaultState("com.example.chat", 0).linkHandlingAllowed)
        assertTrue(repo.clearDefaultPreferences("com.example.chat", 0).isOk)
        assertFalse(repo.loadAppOpenByDefaultState("com.example.chat", 0).hasOtherDefaults)

        // App language
        assertTrue(repo.setAppLanguage("com.example.chat", 0, "el-GR").isOk)
        assertTrue(
            repo.loadAppLanguageState("com.example.chat", 0).options
                .first { it.languageTag == "el-GR" }.selected,
        )
        assertTrue(repo.setAppLanguage("com.example.chat", 0, null).isOk)
        assertTrue(
            repo.loadAppLanguageState("com.example.chat", 0).options
                .first { it.languageTag == null }.selected,
        )

        // Unused apps
        assertEquals(1, repo.loadUnusedAppsCount())
        assertTrue(repo.removeFromUnused("com.example.music", 0).isOk)
        assertEquals(0, repo.loadUnusedAppsCount())

        // Special app access
        val overlayList = repo.loadSpecialAccessList(AppsSettingsLogic.SpecialAccessType.DISPLAY_OVER_OTHER_APPS, 0)
        assertEquals(listOf("com.example.chat"), overlayList.apps.map { it.packageName })
        assertTrue(
            repo.setSpecialAccessAllowed(
                AppsSettingsLogic.SpecialAccessType.DISPLAY_OVER_OTHER_APPS,
                "com.example.chat",
                10201,
                false,
            ).isOk,
        )
        assertFalse(
            repo.loadSpecialAccessDetail(
                AppsSettingsLogic.SpecialAccessType.DISPLAY_OVER_OTHER_APPS,
                "com.example.chat",
                0,
            ).allowed,
        )
    }

    @Test
    fun refusedSpecialAccessAndForceStopActionsShowVisibleFailureAndPreserveRealState() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bridge = sampleBridge().apply {
            throwOnSetAppOp = SecurityException("missing MANAGE_APP_OPS_MODES")
        }
        val repo = AppsBackendRepository(ctx, bridge)
        val type = AppsSettingsLogic.SpecialAccessType.DISPLAY_OVER_OTHER_APPS

        var detail by mutableStateOf(repo.loadSpecialAccessDetail(type, "com.example.chat", 0))
        var errorMessage by mutableStateOf<String?>(null)

        screenshotRule.composeRule.setContent {
            VibeTheme {
                SettingsActionErrorHost(
                    errorMessage = errorMessage,
                    onDismiss = { errorMessage = null },
                ) {
                    SetSpecialAccessDetailScreen(
                        state = detail,
                        onToggleAllowed = { allowed ->
                            val res = repo.setSpecialAccessAllowed(type, detail.packageName, detail.uid, allowed)
                            errorMessage = (res as? SettingsActionResult.Failed)?.message
                            detail = repo.loadSpecialAccessDetail(type, "com.example.chat", 0)
                        },
                    )
                }
            }
        }

        // Initially allowed (ON).
        screenshotRule.composeRule.onNodeWithContentDescription(type.switchTitle).assertIsOn()

        // Tap switch -> backend throws SecurityException -> error notice shown, switch stays ON.
        screenshotRule.composeRule.onNodeWithContentDescription(type.switchTitle).performClick()
        screenshotRule.composeRule.waitForIdle()

        screenshotRule.composeRule
            .onNodeWithText("Couldn’t update Display over other apps: missing MANAGE_APP_OPS_MODES")
            .assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithContentDescription(type.switchTitle).assertIsOn()

        // Once permitted, toggling turns switch OFF and clears error notice.
        bridge.throwOnSetAppOp = null
        screenshotRule.composeRule.onNodeWithContentDescription(type.switchTitle).performClick()
        screenshotRule.composeRule.waitForIdle()

        screenshotRule.composeRule.onNodeWithContentDescription(type.switchTitle).assertIsOff()
        assertNull(errorMessage)
    }

    @Test
    fun migratedPublicAppsIntentsResolveToVibeSettingsInSingleTaskAffinity() {
        // Locate RamsSettings AndroidManifest.xml from workspace or test runner directory.
        val candidates = listOf(
            File("vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("../../../../vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("../../../../../vendor/vibeos/apps/Settings/AndroidManifest.xml"),
        )
        val manifestFile = candidates.firstOrNull { it.isFile }
        assertNotNull("AndroidManifest.xml not found from ${File(".").absolutePath}", manifestFile)

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifestFile!!)
        val androidNs = "http://schemas.android.com/apk/res/android"
        val aliases = doc.getElementsByTagName("activity-alias")

        // Collect all (action, hasPackageScheme) -> priority declared on aliases targeting .SettingsActivity.
        val declared = LinkedHashMap<Pair<String, Boolean>, Int>()
        for (i in 0 until aliases.length) {
            val alias = aliases.item(i) as org.w3c.dom.Element
            assertEquals(".SettingsActivity", alias.getAttribute("android:targetActivity"))
            assertEquals("true", alias.getAttribute("android:exported"))
            assertTrue(
                "Alias must share org.vibeos.settings task affinity",
                alias.getAttribute("android:taskAffinity").isEmpty(),
            )
            assertTrue(
                "Alias must not set documentLaunchMode",
                alias.getAttribute("android:documentLaunchMode").isEmpty(),
            )
            val filters = alias.getElementsByTagName("intent-filter")
            for (f in 0 until filters.length) {
                val filter = filters.item(f) as org.w3c.dom.Element
                val priority = filter.getAttribute("android:priority").toIntOrNull() ?: 0
                val dataEls = filter.getElementsByTagName("data")
                var hasPkgScheme = false
                for (d in 0 until dataEls.length) {
                    val data = dataEls.item(d) as org.w3c.dom.Element
                    if (data.getAttribute("android:scheme") == "package") hasPkgScheme = true
                }
                val actionEls = filter.getElementsByTagName("action")
                for (a in 0 until actionEls.length) {
                    val act = (actionEls.item(a) as org.w3c.dom.Element).getAttribute("android:name")
                    declared[act to hasPkgScheme] = priority
                }
            }
        }

        val expectedIntents = listOf(
            "android.settings.APPLICATION_DETAILS_SETTINGS" to true,
            "android.intent.action.AUTO_REVOKE_PERMISSIONS" to true,
            "android.settings.APPLICATION_SETTINGS" to false,
            "android.settings.MANAGE_APPLICATIONS_SETTINGS" to false,
            "android.settings.MANAGE_ALL_APPLICATIONS_SETTINGS" to false,
            "android.settings.APP_OPEN_BY_DEFAULT_SETTINGS" to true,
            "com.android.settings.APP_OPEN_BY_DEFAULT_SETTINGS" to true,
            "android.settings.APP_LOCALE_SETTINGS" to true,
            "com.android.settings.APP_STORAGE_SETTINGS" to true,
            "android.settings.IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS" to true,
            "android.settings.action.MANAGE_OVERLAY_PERMISSION" to false,
            "android.settings.action.MANAGE_OVERLAY_PERMISSION" to true,
            "android.settings.action.MANAGE_WRITE_SETTINGS" to false,
            "android.settings.action.MANAGE_WRITE_SETTINGS" to true,
            "android.settings.MANAGE_UNKNOWN_APP_SOURCES" to false,
            "android.settings.MANAGE_UNKNOWN_APP_SOURCES" to true,
            "android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION" to false,
            "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION" to true,
            "android.settings.REQUEST_SCHEDULE_EXACT_ALARM" to false,
            "android.settings.REQUEST_SCHEDULE_EXACT_ALARM" to true,
            "android.settings.USAGE_ACCESS_SETTINGS" to false,
            "android.settings.USAGE_ACCESS_SETTINGS" to true,
            "android.settings.PICTURE_IN_PICTURE_SETTINGS" to false,
            "android.settings.PICTURE_IN_PICTURE_SETTINGS" to true,
            "android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT" to true,
            "android.settings.REQUEST_MANAGE_MEDIA" to false,
            "android.settings.REQUEST_MANAGE_MEDIA" to true,
            "android.settings.REQUEST_MEDIA_ROUTING_CONTROL" to false,
            "android.settings.REQUEST_MEDIA_ROUTING_CONTROL" to true,
            "android.settings.REQUEST_CHANGE_WIFI_STATE" to false,
            "android.settings.TURN_SCREEN_ON_SETTINGS" to false,
            "android.settings.action.WRITE_SYSTEM_PREFERENCES" to false,
            "android.settings.action.WRITE_SYSTEM_PREFERENCES" to true,
        )
        for (key in expectedIntents) {
            val priority = declared[key]
            assertNotNull("Missing migrated intent filter for $key", priority)
            assertTrue(
                "Priority for $key ($priority) must beat AOSP Settings priority 1",
                priority!! > 1,
            )
        }
        // Keep unused-variable check clean
        assertTrue(androidNs.isNotEmpty())
    }

    @Test
    fun captureAllNativeV5AppsPages() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bridge = sampleBridge()
        val repo = AppsBackendRepository(ctx, bridge)

        val allApps = repo.loadAllAppsState(selectedUserId = 0)
        val appInfo = repo.loadAppInfoState("com.example.chat", 0)
        val storage = repo.loadAppStorageState("com.example.chat", 0)
        val dataUsage = repo.loadAppDataUsageState("com.example.chat", 0)
        val battery = repo.loadAppBatteryState("com.example.chat", 0)
        val openByDefault = repo.loadAppOpenByDefaultState("com.example.chat", 0)
        val appLanguage = repo.loadAppLanguageState("com.example.chat", 0)
        val unusedApps = repo.loadUnusedAppsState(0)
        val specialOverview = repo.loadSpecialAccessOverview(0)
        val specialList = repo.loadSpecialAccessList(AppsSettingsLogic.SpecialAccessType.DISPLAY_OVER_OTHER_APPS, 0)
        val specialDetail = repo.loadSpecialAccessDetail(
            AppsSettingsLogic.SpecialAccessType.DISPLAY_OVER_OTHER_APPS,
            "com.example.chat",
            0,
        )

        val pages: List<Pair<String, @Composable () -> Unit>> = listOf(
            "NativeAppsAllApps" to { SetAllAppsScreen(state = allApps) },
            "NativeAppsAppInfo" to { SetAppInfoScreen(state = appInfo) },
            "NativeAppsAppStorage" to { SetAppStorageScreen(state = storage) },
            "NativeAppsAppDataUsage" to { SetAppDataUsageScreen(state = dataUsage) },
            "NativeAppsAppBattery" to { SetAppBatteryScreen(state = battery) },
            "NativeAppsAppOpenByDefault" to { SetAppOpenByDefaultScreen(state = openByDefault) },
            "NativeAppsAppLanguage" to { SetAppLanguageScreen(state = appLanguage) },
            "NativeAppsUnusedApps" to { SetUnusedAppsScreen(state = unusedApps) },
            "NativeAppsSpecialAccess" to { SetSpecialAccessScreen(state = specialOverview) },
            "NativeAppsSpecialAccessList" to { SetSpecialAccessListScreen(state = specialList) },
            "NativeAppsSpecialAccessDetail" to { SetSpecialAccessDetailScreen(state = specialDetail) },
        )

        for ((name, content) in pages) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureScreen(name = name) {
                VibeTheme {
                    content()
                }
            }
            assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            assertEquals(Color.BLACK, bmp.getPixel(12, 1400))
            bmp.recycle()
        }
    }
}
