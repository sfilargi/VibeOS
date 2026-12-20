/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.AppGlobals
import android.app.AppOpsManager
import android.app.INotificationManager
import android.app.LocaleConfig
import android.app.LocaleManager
import android.app.admin.DevicePolicyManager
import android.app.ecm.EnhancedConfirmationManager
import android.app.role.RoleManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.apphibernation.AppHibernationManager
import android.appwidget.AppWidgetManager
import android.companion.AssociationRequest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.om.OverlayManager
import android.content.pm.ApplicationInfo
import android.content.pm.IPackageDataObserver
import android.content.pm.IPackageManager
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.NetworkPolicyManager
import android.net.Uri
import android.os.BatteryStatsManager
import android.os.Build
import android.os.IDeviceIdleController
import android.os.LocaleList
import android.os.Process
import android.os.ServiceManager
import android.os.SystemConfigManager
import android.os.UidBatteryConsumer
import android.os.UserHandle
import android.os.UserManager
import android.os.storage.StorageManager
import android.permission.PermissionControllerManager
import android.provider.DeviceConfig
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Log
import com.android.internal.app.LocaleHelper
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Platform bridge for all native VibeOS v5 Apps pages (`v36-native-apps`).
 *
 * Abstracted so Robolectric tests can inject a deterministic fake bridge that verifies every
 * action, state reload, and visible `SettingsActionErrorHost` failure path.
 */
interface AppsPlatformBridge {
    data class InstalledPackageRecord(
        val packageName: String,
        val uid: Int,
        val userId: Int,
        val label: String,
        val versionName: String?,
        val versionCode: Long,
        val enabled: Boolean,
        val enabledSetting: Int,
        val isSystemApp: Boolean,
        val isUpdatedSystemApp: Boolean,
        val isInstantApp: Boolean,
        val isArchived: Boolean,
        val installed: Boolean,
        val isStopped: Boolean,
        val allowClearUserData: Boolean,
        val externalStorage: Boolean,
        val isResourceOverlay: Boolean,
        val isSignedWithPlatformKey: Boolean,
        val targetSdkVersion: Int,
        val manageSpaceActivityName: String?,
        val requestedPermissions: Set<String>,
        val supportsPictureInPicture: Boolean,
        val storageUuid: UUID = StorageManager.UUID_DEFAULT,
        val icon: Drawable? = null,
    )

    data class StorageBreakdown(
        val appBytes: Long,
        val dataBytes: Long,
        val cacheBytes: Long,
        val volumeLabel: String = "Internal shared storage",
    ) {
        val totalBytes: Long get() = appBytes + dataBytes + cacheBytes
    }

    data class NetworkUsageBreakdown(
        val foregroundBytes: Long,
        val backgroundBytes: Long,
        val isMobileDataCapable: Boolean = true,
    ) {
        val totalBytes: Long get() = foregroundBytes + backgroundBytes
    }

    data class BatteryUsageInfo(
        val percentOfTotal: Double?,
        val foregroundTimeMs: Long,
        val backgroundTimeMs: Long,
    )

    data class DomainVerificationInfo(
        val identifier: UUID,
        val linkHandlingAllowed: Boolean,
        val hostToStateMap: Map<String, Int>,
    )

    data class HibernatingAppRecord(
        val packageName: String,
        val diskBytesSaved: Long,
    )

    data class PermissionSummaryResult(
        val summary: String,
        val enabled: Boolean,
    )

    fun myUserId(): Int
    fun getProfiles(): List<AppProfileTabUi>
    fun isAdminUser(userId: Int): Boolean
    fun hasUserRestriction(restriction: String, userId: Int): Boolean
    fun getInstalledPackages(userId: Int): List<InstalledPackageRecord>
    fun getPackageRecord(packageName: String, userId: Int): InstalledPackageRecord?
    fun getLauncherAndHomePackages(userId: Int): Set<String>
    fun getHomePackages(): Pair<Set<String>, String?>
    fun getHiddenSystemModules(): Set<String>
    fun getHideWhenDisabledPackages(): Set<String>
    fun hasLaunchIntent(packageName: String, userId: Int): Boolean
    fun launchApp(packageName: String, userId: Int)
    fun hasInAppSettingsIntent(packageName: String, userId: Int): Boolean
    fun launchInAppSettings(packageName: String, userId: Int)
    fun isPackageStateProtected(packageName: String, userId: Int): Boolean
    fun isActiveAdmin(packageName: String, userId: Int): Boolean
    fun isProfileOrDeviceOwner(packageName: String, userId: Int): Boolean
    fun isUninstallInQueue(packageName: String): Boolean
    fun isEnabledResourceOverlay(packageName: String, userId: Int): Boolean
    fun isEssentialOrKeepEnabledPackage(packageName: String): Boolean
    fun isOtherUserInstalled(packageName: String, excludeUserId: Int): Boolean
    fun queryPackageRestarted(packageName: String, uid: Int, userId: Int): Boolean
    fun setApplicationEnabledSetting(packageName: String, userId: Int, newState: Int)
    fun forceStopPackage(packageName: String, uid: Int, userId: Int)
    fun startUninstallActivity(packageName: String, userId: Int, forAllUsers: Boolean)
    fun canClearRestrictedSettings(packageName: String, uid: Int): Boolean
    fun clearRestrictedSettings(packageName: String, uid: Int)
    fun getInstallerLabel(packageName: String, userId: Int): String?

    fun getStorageBreakdown(record: InstalledPackageRecord): StorageBreakdown
    fun clearAppUserData(packageName: String, userId: Int): Boolean
    fun clearAppCache(packageName: String, userId: Int): Boolean
    fun launchManageSpaceActivity(packageName: String, className: String, userId: Int)

    fun isBandwidthControlEnabled(): Boolean
    fun getNetworkUsage(uid: Int): NetworkUsageBreakdown
    fun getUidNetworkPolicy(uid: Int): Int
    fun addUidNetworkPolicy(uid: Int, policy: Int)
    fun removeUidNetworkPolicy(uid: Int, policy: Int)
    fun isImmutableBackgroundDataPackage(packageName: String): Boolean

    fun getBatteryUsage(packageName: String, uid: Int): BatteryUsageInfo
    fun getTodayScreenTimeMs(packageName: String): Long
    fun isPowerAllowlisted(packageName: String): Boolean
    fun isSystemOrDefaultPowerApp(packageName: String): Boolean
    fun addPowerAllowlist(packageName: String)
    fun removePowerAllowlist(packageName: String)

    fun checkAppOp(opName: String, uid: Int, packageName: String): Int
    fun setAppOp(opName: String, uid: Int, packageName: String, mode: Int, byUid: Boolean)
    fun getAppOpPermissionPackages(permission: String, userId: Int): Set<String>
    fun hasGrantPermission(permission: String, packageName: String, userId: Int): Boolean
    fun isWatchRoleHolder(packageName: String): Boolean

    fun getPermissionSummary(packageName: String, userId: Int): PermissionSummaryResult
    fun launchManagePermissions(packageName: String, userId: Int)

    fun isBrowserApp(packageName: String, userId: Int): Boolean
    fun getDomainVerificationState(packageName: String, userId: Int): DomainVerificationInfo?
    fun setDomainLinkHandlingAllowed(packageName: String, userId: Int, allowed: Boolean)
    fun setDomainUserSelection(
        packageName: String,
        userId: Int,
        identifier: UUID,
        domains: Set<String>,
        enabled: Boolean,
    )
    fun hasOtherDefaultPreferences(packageName: String, userId: Int): Boolean
    fun clearOtherDefaultPreferences(packageName: String, userId: Int)

    fun getAppSupportedLocales(packageName: String, userId: Int): List<Locale>
    fun getAppCurrentLocale(packageName: String, userId: Int): Locale?
    fun setAppLocale(packageName: String, userId: Int, locale: Locale?)

    fun isHibernationEnabled(): Boolean
    fun isHibernationEligible(packageName: String, userId: Int): Boolean
    fun getHibernatingApps(userId: Int): List<HibernatingAppRecord>
    fun setHibernating(packageName: String, userId: Int, hibernating: Boolean)

    fun resetAllAppPreferences(userId: Int)
}

/**
 * Production AOSP 17 platform bridge for [AppsBackendRepository].
 * Every system call cites its corresponding AOSP 17 Settings / SettingsLib source.
 */
@SuppressLint("MissingPermission", "WrongConstant")
class AndroidAppsPlatformBridge(private val context: Context) : AppsPlatformBridge {
    private val pm: PackageManager = context.packageManager
    private val am: ActivityManager? = context.getSystemService(ActivityManager::class.java)
    private val um: UserManager? = context.getSystemService(UserManager::class.java)
    private val dpm: DevicePolicyManager? = context.getSystemService(DevicePolicyManager::class.java)
    private val aom: AppOpsManager? = context.getSystemService(AppOpsManager::class.java)
    private val ssm: StorageStatsManager? = context.getSystemService(StorageStatsManager::class.java)
    private val sm: StorageManager? = context.getSystemService(StorageManager::class.java)
    private val nsm: NetworkStatsManager? = context.getSystemService(NetworkStatsManager::class.java)
    private val npm: NetworkPolicyManager? = runCatching { NetworkPolicyManager.from(context) }.getOrNull()
    private val cm: ConnectivityManager? = context.getSystemService(ConnectivityManager::class.java)
    private val usm: UsageStatsManager? = context.getSystemService(UsageStatsManager::class.java)
    private val bsm: BatteryStatsManager? = context.getSystemService(BatteryStatsManager::class.java)
    private val roleManager: RoleManager? = context.getSystemService(RoleManager::class.java)
    private val overlayManager: OverlayManager? = context.getSystemService(OverlayManager::class.java)
    private val sysConfigManager: SystemConfigManager? =
        context.getSystemService(SystemConfigManager::class.java)
    private val ecm: EnhancedConfirmationManager? =
        context.getSystemService(EnhancedConfirmationManager::class.java)
    private val widgetManager: AppWidgetManager? = AppWidgetManager.getInstance(context)

    private val deviceIdleService: IDeviceIdleController? by lazy {
        runCatching {
            IDeviceIdleController.Stub.asInterface(
                ServiceManager.getService(Context.DEVICE_IDLE_CONTROLLER),
            )
        }.getOrNull()
    }

    private fun userContext(userId: Int): Context =
        if (userId == myUserId()) {
            context
        } else {
            runCatching { context.createContextAsUser(UserHandle.of(userId), 0) }.getOrDefault(context)
        }

    override fun myUserId(): Int = UserHandle.myUserId()

    override fun getProfiles(): List<AppProfileTabUi> {
        val currentUser = myUserId()
        val profiles = runCatching { um?.getProfiles(currentUser) }.getOrNull().orEmpty()
        if (profiles.size <= 1) {
            return listOf(AppProfileTabUi(userId = currentUser, label = "Personal", isWorkProfile = false))
        }
        val tabs = mutableListOf<AppProfileTabUi>()
        for (info in profiles) {
            if (info.isManagedProfile) {
                tabs += AppProfileTabUi(userId = info.id, label = "Work", isWorkProfile = true)
            } else if (info.id == currentUser) {
                tabs += AppProfileTabUi(userId = info.id, label = "Personal", isWorkProfile = false)
            }
        }
        return tabs.ifEmpty { listOf(AppProfileTabUi(currentUser, "Personal", false)) }
    }

    override fun isAdminUser(userId: Int): Boolean =
        runCatching { um?.getUserInfo(userId)?.isAdmin ?: um?.isAdminUser ?: true }.getOrDefault(true)

    override fun hasUserRestriction(restriction: String, userId: Int): Boolean =
        runCatching { um?.hasUserRestrictionForUser(restriction, UserHandle.of(userId)) == true }
            .getOrDefault(false)

    override fun getInstalledPackages(userId: Int): List<AppsPlatformBridge.InstalledPackageRecord> {
        val flags = (
            PackageManager.MATCH_DISABLED_COMPONENTS or
                PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS or
                PackageManager.GET_PERMISSIONS or
                PackageManager.GET_ACTIVITIES
            ).toLong() or PackageManager.MATCH_ARCHIVED_PACKAGES
        val pkgs = runCatching {
            pm.getInstalledPackagesAsUser(PackageManager.PackageInfoFlags.of(flags), userId)
        }.getOrElse { err ->
            Log.w(TAG, "getInstalledPackagesAsUser(user=$userId) failed", err)
            @Suppress("DEPRECATION")
            runCatching {
                pm.getInstalledPackages(
                    PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.GET_PERMISSIONS,
                )
            }.getOrDefault(emptyList())
        }
        return pkgs.mapNotNull { pi -> toPackageRecord(pi, userId) }
    }

    override fun getPackageRecord(
        packageName: String,
        userId: Int,
    ): AppsPlatformBridge.InstalledPackageRecord? {
        val flags = (
            PackageManager.MATCH_DISABLED_COMPONENTS or
                PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS or
                PackageManager.GET_PERMISSIONS or
                PackageManager.GET_ACTIVITIES
            ).toLong() or PackageManager.MATCH_ARCHIVED_PACKAGES
        val pi = runCatching {
            pm.getPackageInfoAsUser(packageName, PackageManager.PackageInfoFlags.of(flags), userId)
        }.getOrNull() ?: runCatching {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(
                packageName,
                PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.GET_PERMISSIONS,
            )
        }.getOrNull() ?: return null
        return toPackageRecord(pi, userId)
    }

    private fun toPackageRecord(
        pi: PackageInfo,
        userId: Int,
    ): AppsPlatformBridge.InstalledPackageRecord? {
        val app = pi.applicationInfo ?: return null
        val label = runCatching { app.loadLabel(pm).toString() }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: pi.packageName
        val icon = runCatching { pm.getApplicationIcon(app) }.getOrNull()
        val reqPerms = pi.requestedPermissions?.toSet().orEmpty()
        val supportsPip = (pi.activities?.any { it.supportsPictureInPicture() } == true) ||
            Manifest.permission.USE_PINNED_WINDOWING_LAYER in reqPerms
        return AppsPlatformBridge.InstalledPackageRecord(
            packageName = pi.packageName,
            uid = app.uid,
            userId = userId,
            label = label,
            versionName = pi.versionName,
            versionCode = pi.longVersionCode,
            enabled = app.enabled,
            enabledSetting = app.enabledSetting,
            isSystemApp = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            isUpdatedSystemApp = (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
            isInstantApp = app.isInstantApp,
            isArchived = app.isArchived,
            installed = (app.flags and ApplicationInfo.FLAG_INSTALLED) != 0,
            isStopped = (app.flags and ApplicationInfo.FLAG_STOPPED) != 0,
            allowClearUserData = (app.flags and ApplicationInfo.FLAG_ALLOW_CLEAR_USER_DATA) != 0,
            externalStorage = (app.flags and ApplicationInfo.FLAG_EXTERNAL_STORAGE) != 0,
            isResourceOverlay = app.isResourceOverlay,
            isSignedWithPlatformKey = app.isSignedWithPlatformKey,
            targetSdkVersion = app.targetSdkVersion,
            manageSpaceActivityName = app.manageSpaceActivityName,
            requestedPermissions = reqPerms,
            supportsPictureInPicture = supportsPip,
            storageUuid = app.storageUuid ?: StorageManager.UUID_DEFAULT,
            icon = icon,
        )
    }

    override fun getLauncherAndHomePackages(userId: Int): Set<String> {
        val launchIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val flags = (
            PackageManager.MATCH_DISABLED_COMPONENTS or
                PackageManager.MATCH_DIRECT_BOOT_AWARE or
                PackageManager.MATCH_DIRECT_BOOT_UNAWARE
            ).toLong()
        val launcherPkgs = runCatching {
            pm.queryIntentActivitiesAsUser(
                launchIntent,
                PackageManager.ResolveInfoFlags.of(flags),
                userId,
            ).mapNotNull { it.activityInfo?.packageName }
        }.getOrDefault(emptyList())
        val (homePkgs, _) = getHomePackages()
        return (launcherPkgs + homePkgs).toSet()
    }

    override fun getHomePackages(): Pair<Set<String>, String?> {
        val homeActivities = ArrayList<ResolveInfo>()
        val currentHome = runCatching { pm.getHomeActivities(homeActivities) }.getOrNull()
        val homePkgs = mutableSetOf<String>()
        for (ri in homeActivities) {
            val ai = ri.activityInfo ?: continue
            homePkgs += ai.packageName
            val alt = ai.metaData?.getString(ActivityManager.META_HOME_ALTERNATE)
            if (alt != null && runCatching {
                    pm.checkSignatures(alt, ai.packageName) >= PackageManager.SIGNATURE_MATCH
                }.getOrDefault(false)
            ) {
                homePkgs += alt
            }
        }
        return Pair(homePkgs, currentHome?.packageName)
    }

    override fun getHiddenSystemModules(): Set<String> = runCatching {
        pm.getInstalledModules(0).filter { it.isHidden }.mapNotNull { it.packageName }.toSet()
    }.getOrDefault(emptySet())

    override fun getHideWhenDisabledPackages(): Set<String> = runCatching {
        context.resources.getStringArray(com.android.internal.R.array.config_hideWhenDisabled_packageNames)
            .toSet()
    }.getOrDefault(emptySet())

    override fun hasLaunchIntent(packageName: String, userId: Int): Boolean =
        runCatching { userContext(userId).packageManager.getLaunchIntentForPackage(packageName) != null }
            .getOrDefault(false)

    override fun launchApp(packageName: String, userId: Int) {
        val intent = userContext(userId).packageManager.getLaunchIntentForPackage(packageName)
            ?: throw IllegalStateException("App has no launcher activity")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivityAsUser(intent, UserHandle.of(userId))
    }

    override fun hasInAppSettingsIntent(packageName: String, userId: Int): Boolean {
        val intent = Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(packageName)
        return runCatching {
            pm.resolveActivityAsUser(intent, 0, userId) != null
        }.getOrDefault(false)
    }

    override fun launchInAppSettings(packageName: String, userId: Int) {
        val intent = Intent(Intent.ACTION_APPLICATION_PREFERENCES)
            .setPackage(packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivityAsUser(intent, UserHandle.of(userId))
    }

    override fun isPackageStateProtected(packageName: String, userId: Int): Boolean =
        runCatching { pm.isPackageStateProtected(packageName, userId) }.getOrDefault(false)

    override fun isActiveAdmin(packageName: String, userId: Int): Boolean =
        runCatching { dpm?.packageHasActiveAdmins(packageName, userId) == true }.getOrDefault(false)

    override fun isProfileOrDeviceOwner(packageName: String, userId: Int): Boolean = runCatching {
        val manager = dpm ?: return false
        if (manager.isDeviceOwnerAppOnAnyUser(packageName)) return true
        manager.isProfileOwnerApp(packageName)
    }.getOrDefault(false)

    override fun isUninstallInQueue(packageName: String): Boolean =
        runCatching { dpm?.isUninstallInQueue(packageName) == true }.getOrDefault(false)

    override fun isEnabledResourceOverlay(packageName: String, userId: Int): Boolean = runCatching {
        overlayManager?.getOverlayInfo(packageName, UserHandle.of(userId))?.isEnabled == true
    }.getOrDefault(false)

    override fun isEssentialOrKeepEnabledPackage(packageName: String): Boolean {
        if (packageName == context.packageName || packageName == "android") return true
        val provisioning = runCatching {
            context.resources.getString(com.android.internal.R.string.config_deviceProvisioningPackage)
        }.getOrNull()
        if (!provisioning.isNullOrBlank() && provisioning == packageName) return true
        // Essential packages matching SettingsLib Utils.isEssentialPackage
        val essential = setOf(
            "com.android.systemui",
            "com.android.settings",
            "org.vibeos.settings",
            "org.vibeos.launcher",
            "com.android.permissioncontroller",
            "com.android.packageinstaller",
        )
        return packageName in essential
    }

    override fun isOtherUserInstalled(packageName: String, excludeUserId: Int): Boolean = runCatching {
        val users = um?.aliveUsers.orEmpty()
        users.filter { it.id != excludeUserId }.any { user ->
            runCatching {
                pm.getPackageInfoAsUser(packageName, 0, user.id) != null
            }.getOrDefault(false)
        }
    }.getOrDefault(false)

    override fun queryPackageRestarted(packageName: String, uid: Int, userId: Int): Boolean {
        // Mirrors AppForceStopRepository.kt:78-110
        val latch = CountDownLatch(1)
        var restarted = false
        val intent = Intent(
            Intent.ACTION_QUERY_PACKAGE_RESTART,
            Uri.fromParts("package", packageName, null),
        ).apply {
            putExtra(Intent.EXTRA_PACKAGES, arrayOf(packageName))
            putExtra(Intent.EXTRA_UID, uid)
            putExtra(Intent.EXTRA_USER_HANDLE, userId)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                restarted = resultCode != Activity.RESULT_CANCELED
                latch.countDown()
            }
        }
        return runCatching {
            context.sendOrderedBroadcastAsUser(
                intent,
                UserHandle.of(userId),
                Manifest.permission.HANDLE_QUERY_PACKAGE_RESTART,
                receiver,
                null,
                Activity.RESULT_CANCELED,
                null,
                null,
            )
            latch.await(150, TimeUnit.MILLISECONDS)
            restarted
        }.getOrDefault(false)
    }

    override fun setApplicationEnabledSetting(packageName: String, userId: Int, newState: Int) {
        // Mirrors PackageInfoPresenter.kt:126-143
        userContext(userId).packageManager.setApplicationEnabledSetting(packageName, newState, 0)
    }

    override fun forceStopPackage(packageName: String, uid: Int, userId: Int) {
        // Mirrors PackageInfoPresenter.kt:163-191
        val manager = am ?: throw IllegalStateException("ActivityManager unavailable")
        runCatching {
            manager.noteAppRestrictionEnabled(
                packageName,
                uid,
                ActivityManager.RESTRICTION_LEVEL_FORCE_STOPPED,
                true,
                ActivityManager.RESTRICTION_REASON_USER,
                "settings",
                ActivityManager.RESTRICTION_SOURCE_USER,
                0L,
            )
        }
        manager.forceStopPackageAsUser(packageName, userId)
    }

    @Suppress("DEPRECATION")
    override fun startUninstallActivity(packageName: String, userId: Int, forAllUsers: Boolean) {
        // Mirrors AppUtil.kt:28-40
        val intent = Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.fromParts("package", packageName, null))
            .apply {
                putExtra(Intent.EXTRA_UNINSTALL_ALL_USERS, forAllUsers)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        context.startActivityAsUser(intent, UserHandle.of(userId))
    }

    override fun canClearRestrictedSettings(packageName: String, uid: Int): Boolean = runCatching {
        ecm?.isClearRestrictionAllowed(packageName) == true
    }.getOrElse {
        runCatching {
            aom?.checkOpNoThrow(AppOpsManager.OPSTR_ACCESS_RESTRICTED_SETTINGS, uid, packageName) ==
                AppOpsManager.MODE_IGNORED
        }.getOrDefault(false)
    }

    override fun clearRestrictedSettings(packageName: String, uid: Int) {
        // Mirrors AppInfoSettingsMoreOptions.kt:94-108
        val manager = ecm
        if (manager != null) {
            manager.clearRestriction(packageName)
        } else {
            val ops = aom ?: throw IllegalStateException("AppOpsManager unavailable")
            ops.setMode(
                AppOpsManager.OP_ACCESS_RESTRICTED_SETTINGS,
                uid,
                packageName,
                AppOpsManager.MODE_ALLOWED,
            )
        }
    }

    override fun getInstallerLabel(packageName: String, userId: Int): String? = runCatching {
        val installerPkg = pm.getInstallSourceInfo(packageName).installingPackageName
            ?: return@runCatching null
        val appInfo = pm.getApplicationInfoAsUser(installerPkg, 0, userId)
        appInfo.loadLabel(pm).toString()
    }.getOrNull()

    override fun getStorageBreakdown(
        record: AppsPlatformBridge.InstalledPackageRecord,
    ): AppsPlatformBridge.StorageBreakdown {
        val volLabel = runCatching {
            val ai = pm.getApplicationInfoAsUser(record.packageName, 0, record.userId)
            val vol = pm.getPackageCurrentVolume(ai)
            sm?.getBestVolumeDescription(vol)
        }.getOrNull() ?: if (record.externalStorage) "External storage" else "Internal shared storage"

        val stats = runCatching {
            ssm?.queryStatsForPackage(record.storageUuid, record.packageName, UserHandle.of(record.userId))
        }.getOrNull()
        if (stats == null) {
            return AppsPlatformBridge.StorageBreakdown(0L, 0L, 0L, volLabel)
        }
        val cache = stats.cacheBytes
        val data = max(0L, stats.dataBytes - cache)
        return AppsPlatformBridge.StorageBreakdown(
            appBytes = stats.appBytes,
            dataBytes = data,
            cacheBytes = cache,
            volumeLabel = volLabel,
        )
    }

    override fun clearAppUserData(packageName: String, userId: Int): Boolean {
        // Mirrors AppStorageSettings.java:430-455
        val manager = am ?: throw IllegalStateException("ActivityManager unavailable")
        val latch = CountDownLatch(1)
        var succeeded = false
        val observer = object : IPackageDataObserver.Stub() {
            override fun onRemoveCompleted(pkg: String?, success: Boolean) {
                succeeded = success
                latch.countDown()
            }
        }
        val started = userContext(userId).getSystemService(ActivityManager::class.java)
            ?.clearApplicationUserData(packageName, observer)
            ?: manager.clearApplicationUserData(packageName, observer)
        if (!started) return false
        latch.await(5, TimeUnit.SECONDS)
        return succeeded
    }

    override fun clearAppCache(packageName: String, userId: Int): Boolean {
        // Mirrors AppStorageSettings.java:215 -> PackageManager.deleteApplicationCacheFilesAsUser
        val latch = CountDownLatch(1)
        var succeeded = false
        val observer = object : IPackageDataObserver.Stub() {
            override fun onRemoveCompleted(pkg: String?, success: Boolean) {
                succeeded = success
                latch.countDown()
            }
        }
        pm.deleteApplicationCacheFilesAsUser(packageName, userId, observer)
        latch.await(5, TimeUnit.SECONDS)
        return succeeded
    }

    override fun launchManageSpaceActivity(packageName: String, className: String, userId: Int) {
        val intent = Intent(Intent.ACTION_DEFAULT)
            .setClassName(packageName, className)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivityAsUser(intent, UserHandle.of(userId))
    }

    override fun isBandwidthControlEnabled(): Boolean = runCatching {
        npm != null
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    override fun getNetworkUsage(uid: Int): AppsPlatformBridge.NetworkUsageBreakdown {
        val mobileCapable = runCatching {
            val tm = context.getSystemService(TelephonyManager::class.java)
            tm != null && tm.isDataCapable
        }.getOrDefault(true)
        val manager = nsm ?: return AppsPlatformBridge.NetworkUsageBreakdown(0L, 0L, mobileCapable)
        val endMs = System.currentTimeMillis()
        val startMs = endMs - 30L * 24L * 60L * 60L * 1000L
        var fg = 0L
        var bg = 0L
        val bucket = NetworkStats.Bucket()
        for (netType in listOf(ConnectivityManager.TYPE_MOBILE, ConnectivityManager.TYPE_WIFI)) {
            runCatching {
                manager.queryDetailsForUid(netType, null, startMs, endMs, uid)?.use { stats ->
                    while (stats.hasNextBucket()) {
                        stats.getNextBucket(bucket)
                        val bytes = bucket.rxBytes + bucket.txBytes
                        if (bucket.state == NetworkStats.Bucket.STATE_FOREGROUND) {
                            fg += bytes
                        } else {
                            bg += bytes
                        }
                    }
                }
            }
        }
        return AppsPlatformBridge.NetworkUsageBreakdown(fg, bg, mobileCapable)
    }

    override fun getUidNetworkPolicy(uid: Int): Int =
        runCatching { npm?.getUidPolicy(uid) ?: NetworkPolicyManager.POLICY_NONE }
            .getOrDefault(NetworkPolicyManager.POLICY_NONE)

    override fun addUidNetworkPolicy(uid: Int, policy: Int) {
        val manager = npm ?: throw IllegalStateException("NetworkPolicyManager unavailable")
        manager.addUidPolicy(uid, policy)
    }

    override fun removeUidNetworkPolicy(uid: Int, policy: Int) {
        val manager = npm ?: throw IllegalStateException("NetworkPolicyManager unavailable")
        manager.removeUidPolicy(uid, policy)
    }

    override fun isImmutableBackgroundDataPackage(packageName: String): Boolean = runCatching {
        sysConfigManager?.immutableBackgroundAndDataSaverPackages?.contains(packageName) == true
    }.getOrDefault(false)

    override fun getBatteryUsage(packageName: String, uid: Int): AppsPlatformBridge.BatteryUsageInfo {
        var percent: Double? = null
        var fgMs = 0L
        var bgMs = 0L
        runCatching {
            bsm?.batteryUsageStats?.use { stats ->
                val totalPower = stats.consumedPower
                val consumer: UidBatteryConsumer? = stats.uidBatteryConsumers.firstOrNull { it.uid == uid }
                if (consumer != null) {
                    if (totalPower > 0.0 && consumer.consumedPower > 0.0) {
                        percent = (consumer.consumedPower / totalPower) * 100.0
                    }
                    fgMs = consumer.getTimeInStateMs(UidBatteryConsumer.STATE_FOREGROUND)
                    bgMs = consumer.getTimeInStateMs(UidBatteryConsumer.STATE_BACKGROUND)
                }
            }
        }
        if (fgMs == 0L) {
            fgMs = getTodayScreenTimeMs(packageName)
        }
        return AppsPlatformBridge.BatteryUsageInfo(percent, fgMs, bgMs)
    }

    override fun getTodayScreenTimeMs(packageName: String): Long {
        val manager = usm ?: return 0L
        val zone = ZoneId.systemDefault()
        val startMs = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = System.currentTimeMillis()
        return runCatching {
            manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startMs, endMs)
                .filter { it.packageName == packageName }
                .sumOf { it.totalTimeInForeground }
        }.getOrDefault(0L)
    }

    override fun isPowerAllowlisted(packageName: String): Boolean = runCatching {
        deviceIdleService?.isPowerSaveWhitelistApp(packageName) == true
    }.getOrDefault(false)

    override fun isSystemOrDefaultPowerApp(packageName: String): Boolean = runCatching {
        val sys = deviceIdleService?.systemPowerWhitelist?.toSet().orEmpty()
        packageName in sys
    }.getOrDefault(false)

    override fun addPowerAllowlist(packageName: String) {
        val svc = deviceIdleService ?: throw IllegalStateException("DeviceIdleController unavailable")
        svc.addPowerSaveWhitelistApp(packageName)
    }

    override fun removePowerAllowlist(packageName: String) {
        val svc = deviceIdleService ?: throw IllegalStateException("DeviceIdleController unavailable")
        svc.removePowerSaveWhitelistApp(packageName)
    }

    override fun checkAppOp(opName: String, uid: Int, packageName: String): Int {
        val ops = aom ?: return AppOpsManager.MODE_DEFAULT
        return runCatching { ops.checkOpNoThrow(opName, uid, packageName) }
            .getOrDefault(AppOpsManager.MODE_DEFAULT)
    }

    override fun setAppOp(opName: String, uid: Int, packageName: String, mode: Int, byUid: Boolean) {
        // Mirrors AppOpsController.kt:59-77
        val ops = aom ?: throw IllegalStateException("AppOpsManager unavailable")
        val opCode = AppOpsManager.strOpToOp(opName)
        if (byUid) {
            ops.setUidMode(opCode, uid, mode)
        } else {
            ops.setMode(opCode, uid, packageName, mode)
        }
        val permission = AppOpsManager.opToPermission(opCode)
        if (permission != null) {
            runCatching {
                pm.updatePermissionFlags(
                    permission,
                    packageName,
                    PackageManager.FLAG_PERMISSION_USER_SET,
                    PackageManager.FLAG_PERMISSION_USER_SET,
                    UserHandle.getUserHandleForUid(uid),
                )
            }
        }
    }

    override fun getAppOpPermissionPackages(permission: String, userId: Int): Set<String> = runCatching {
        AppGlobals.getPackageManager().getAppOpPermissionPackages(permission, userId)?.toSet().orEmpty()
    }.getOrDefault(emptySet())

    override fun hasGrantPermission(permission: String, packageName: String, userId: Int): Boolean =
        runCatching {
            userContext(userId).packageManager.checkPermission(permission, packageName) ==
                PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

    override fun isWatchRoleHolder(packageName: String): Boolean = runCatching {
        roleManager?.getRoleHolders(AssociationRequest.DEVICE_PROFILE_WATCH)?.contains(packageName) == true
    }.getOrDefault(false)

    override fun getPermissionSummary(
        packageName: String,
        userId: Int,
    ): AppsPlatformBridge.PermissionSummaryResult {
        // Mirrors AppPermissionSummary.kt:85-118 using PermissionControllerManager.getAppPermissions
        val pcm = runCatching {
            userContext(userId).getSystemService(PermissionControllerManager::class.java)
        }.getOrNull()
        if (pcm != null) {
            val latch = CountDownLatch(1)
            var result: AppsPlatformBridge.PermissionSummaryResult? = null
            runCatching {
                pcm.getAppPermissions(
                    packageName,
                    { permissions ->
                        val granted = permissions.filter { it.isGranted }
                        val standardGranted = granted.filter { it.isStandard }.map { it.label.toString() }
                        val additionalCount = granted.count { !it.isStandard }
                        val summary = when {
                            permissions.isEmpty() -> "No permissions requested"
                            standardGranted.isEmpty() && additionalCount == 0 -> "No permissions allowed"
                            additionalCount == 0 -> standardGranted.joinToString(", ")
                            standardGranted.isEmpty() -> "$additionalCount additional"
                            else -> (standardGranted + "$additionalCount additional").joinToString(", ")
                        }
                        result = AppsPlatformBridge.PermissionSummaryResult(
                            summary = summary,
                            enabled = permissions.isNotEmpty(),
                        )
                        latch.countDown()
                    },
                    null,
                )
                latch.await(300, TimeUnit.MILLISECONDS)
            }
            if (result != null) return result!!
        }
        // Honest fallback from PackageInfo requested permissions if PermissionController did not respond synchronously.
        val pi = runCatching {
            pm.getPackageInfoAsUser(packageName, PackageManager.GET_PERMISSIONS, userId)
        }.getOrNull()
        val requested = pi?.requestedPermissions.orEmpty()
        val flags = pi?.requestedPermissionsFlags ?: IntArray(0)
        var runtimeRequested = 0
        var runtimeGranted = 0
        for (i in requested.indices) {
            val permInfo = runCatching { pm.getPermissionInfo(requested[i], 0) }.getOrNull() ?: continue
            if (permInfo.protection == android.content.pm.PermissionInfo.PROTECTION_DANGEROUS) {
                runtimeRequested++
                if (i < flags.size && (flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) {
                    runtimeGranted++
                }
            }
        }
        return when {
            runtimeRequested == 0 -> AppsPlatformBridge.PermissionSummaryResult("No permissions requested", false)
            runtimeGranted == 0 -> AppsPlatformBridge.PermissionSummaryResult("No permissions allowed", true)
            else -> AppsPlatformBridge.PermissionSummaryResult(
                "$runtimeGranted of $runtimeRequested permissions allowed",
                true,
            )
        }
    }

    override fun launchManagePermissions(packageName: String, userId: Int) {
        // Mirrors AppPermissionPreference.kt:61-82 (PermissionController hand-off)
        val intent = Intent(Intent.ACTION_MANAGE_APP_PERMISSIONS).apply {
            putExtra(Intent.EXTRA_PACKAGE_NAME, packageName)
            putExtra("hideInfoButton", true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivityAsUser(intent, UserHandle.of(userId))
    }

    override fun isBrowserApp(packageName: String, userId: Int): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("http://"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(packageName)
        pm.queryIntentActivitiesAsUser(intent, PackageManager.MATCH_ALL, userId)
            .any { it.handleAllWebDataURI }
    }.getOrDefault(false)

    override fun getDomainVerificationState(
        packageName: String,
        userId: Int,
    ): AppsPlatformBridge.DomainVerificationInfo? = runCatching {
        val dvm = userContext(userId).getSystemService(DomainVerificationManager::class.java)
            ?: return@runCatching null
        val state: DomainVerificationUserState = dvm.getDomainVerificationUserState(packageName)
            ?: return@runCatching null
        AppsPlatformBridge.DomainVerificationInfo(
            identifier = state.identifier,
            linkHandlingAllowed = state.isLinkHandlingAllowed,
            hostToStateMap = state.hostToStateMap,
        )
    }.getOrNull()

    override fun setDomainLinkHandlingAllowed(packageName: String, userId: Int, allowed: Boolean) {
        val dvm = userContext(userId).getSystemService(DomainVerificationManager::class.java)
            ?: throw IllegalStateException("DomainVerificationManager unavailable")
        dvm.setDomainVerificationLinkHandlingAllowed(packageName, allowed)
    }

    override fun setDomainUserSelection(
        packageName: String,
        userId: Int,
        identifier: UUID,
        domains: Set<String>,
        enabled: Boolean,
    ) {
        val dvm = userContext(userId).getSystemService(DomainVerificationManager::class.java)
            ?: throw IllegalStateException("DomainVerificationManager unavailable")
        dvm.setDomainVerificationUserSelection(identifier, domains, enabled)
    }

    override fun hasOtherDefaultPreferences(packageName: String, userId: Int): Boolean {
        val hasPreferred = runCatching {
            val filters = ArrayList<android.content.IntentFilter>()
            val activities = ArrayList<ComponentName>()
            @Suppress("DEPRECATION")
            pm.getPreferredActivities(filters, activities, packageName)
            activities.isNotEmpty()
        }.getOrDefault(false)
        val hasWidget = runCatching {
            widgetManager?.hasBindAppWidgetPermission(packageName, userId) == true
        }.getOrDefault(false)
        return hasPreferred || hasWidget
    }

    override fun clearOtherDefaultPreferences(packageName: String, userId: Int) {
        // Mirrors ClearDefaultsPreference.java
        @Suppress("DEPRECATION")
        pm.clearPackagePreferredActivities(packageName)
        runCatching {
            widgetManager?.setBindAppWidgetPermission(packageName, userId, false)
        }
    }

    override fun getAppSupportedLocales(packageName: String, userId: Int): List<Locale> = runCatching {
        val pkgCtx = userContext(userId).createPackageContext(packageName, 0)
        val config = LocaleConfig(pkgCtx)
        if (config.status != LocaleConfig.STATUS_SUCCESS) return@runCatching emptyList()
        val list = config.supportedLocales ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until list.size()) {
                add(list[i])
            }
        }
    }.getOrDefault(emptyList())

    override fun getAppCurrentLocale(packageName: String, userId: Int): Locale? = runCatching {
        val lm = userContext(userId).getSystemService(LocaleManager::class.java)
            ?: return@runCatching null
        val locales = lm.getApplicationLocales(packageName)
        if (locales.isEmpty) null else locales[0]
    }.getOrNull()

    override fun setAppLocale(packageName: String, userId: Int, locale: Locale?) {
        val lm = userContext(userId).getSystemService(LocaleManager::class.java)
            ?: throw IllegalStateException("LocaleManager unavailable")
        val target = if (locale == null) LocaleList.getEmptyLocaleList() else LocaleList(locale)
        lm.setApplicationLocales(packageName, target)
    }

    override fun isHibernationEnabled(): Boolean = runCatching {
        DeviceConfig.getBoolean(DeviceConfig.NAMESPACE_APP_HIBERNATION, "app_hibernation_enabled", true)
    }.getOrDefault(true)

    override fun isHibernationEligible(packageName: String, userId: Int): Boolean {
        val pcm = runCatching {
            userContext(userId).getSystemService(PermissionControllerManager::class.java)
        }.getOrNull() ?: return true
        val latch = CountDownLatch(1)
        var eligible = true
        runCatching {
            pcm.getHibernationEligibility(packageName, context.mainExecutor) { flag ->
                eligible = flag != PermissionControllerManager.HIBERNATION_ELIGIBILITY_EXEMPT_BY_SYSTEM &&
                    flag != PermissionControllerManager.HIBERNATION_ELIGIBILITY_UNKNOWN
                latch.countDown()
            }
            latch.await(250, TimeUnit.MILLISECONDS)
        }
        return eligible
    }

    override fun getHibernatingApps(userId: Int): List<AppsPlatformBridge.HibernatingAppRecord> =
        runCatching {
            val ahm = userContext(userId).getSystemService(AppHibernationManager::class.java)
                ?: return@runCatching emptyList()
            val pkgs = ahm.hibernatingPackagesForUser
            if (pkgs.isEmpty()) return@runCatching emptyList()
            val stats = runCatching { ahm.getHibernationStatsForUser(pkgs.toSet()) }
                .getOrDefault(emptyMap())
            pkgs.map { pkg ->
                AppsPlatformBridge.HibernatingAppRecord(
                    packageName = pkg,
                    diskBytesSaved = stats[pkg]?.diskBytesSaved ?: 0L,
                )
            }
        }.getOrDefault(emptyList())

    override fun setHibernating(packageName: String, userId: Int, hibernating: Boolean) {
        val ahm = userContext(userId).getSystemService(AppHibernationManager::class.java)
            ?: throw IllegalStateException("AppHibernationManager unavailable")
        ahm.setHibernatingForUser(packageName, hibernating)
        if (!hibernating) {
            ahm.setHibernatingGlobally(packageName, false)
        }
    }

    override fun resetAllAppPreferences(userId: Int) {
        // Mirrors ResetAppsHelper.java:118-167
        val ipm = IPackageManager.Stub.asInterface(ServiceManager.getService("package"))
        val inm = INotificationManager.Stub.asInterface(
            ServiceManager.getService(Context.NOTIFICATION_SERVICE),
        )
        val enabledProfiles = runCatching { um?.enabledProfiles }.getOrNull()
            ?: listOf(UserHandle.of(userId))
        for (profile in enabledProfiles) {
            val pid = profile.identifier
            val apps = pm.getInstalledApplicationsAsUser(PackageManager.MATCH_DISABLED_COMPONENTS, pid)
            for (app in apps) {
                runCatching { inm?.clearData(app.packageName, app.uid, false) }
                if (!app.enabled &&
                    runCatching { ipm.getApplicationEnabledSetting(app.packageName, pid) }.getOrNull() ==
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                ) {
                    ipm.setApplicationEnabledSetting(
                        app.packageName,
                        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                        PackageManager.DONT_KILL_APP,
                        pid,
                        context.packageName,
                    )
                }
            }
        }
        ipm.resetApplicationPreferences(userId)
        aom?.resetAllModes()
        val restrictedUids = npm?.getUidsWithPolicy(NetworkPolicyManager.POLICY_REJECT_METERED_BACKGROUND)
            ?: IntArray(0)
        for (uid in restrictedUids) {
            if (UserHandle.getUserId(uid) == userId) {
                npm?.setUidPolicy(uid, NetworkPolicyManager.POLICY_NONE)
            }
        }
    }

    companion object {
        private const val TAG = "AndroidAppsBridge"
    }
}

/**
 * High-level repository backing all native VibeOS v5 Apps screens (`v36-native-apps`).
 * Every mutation returns [SettingsActionResult] with its real cause on failure.
 */
class AppsBackendRepository(
    private val context: Context,
    private val bridge: AppsPlatformBridge = AndroidAppsPlatformBridge(context),
    private val notificationsBackend: NotificationBackendRepository? = null,
) {
    fun myUserId(): Int = bridge.myUserId()

    fun loadUnusedAppsCount(): Int =
        if (!bridge.isHibernationEnabled()) 0 else bridge.getHibernatingApps(bridge.myUserId()).size

    fun loadAllAppsState(
        selectedUserId: Int = bridge.myUserId(),
        filter: AppsSettingsLogic.AllAppsFilter = AppsSettingsLogic.AllAppsFilter.ALL,
        sort: AppsSettingsLogic.AllAppsSort = AppsSettingsLogic.AllAppsSort.NAME,
        showSystem: Boolean = false,
    ): AllAppsState {
        val profiles = bridge.getProfiles()
        val activeUserId = profiles.firstOrNull { it.userId == selectedUserId }?.userId
            ?: profiles.first().userId
        val launcherAndHome = bridge.getLauncherAndHomePackages(activeUserId)
        val hiddenModules = bridge.getHiddenSystemModules()
        val hideWhenDisabled = bridge.getHideWhenDisabledPackages()
        val raw = bridge.getInstalledPackages(activeUserId).filter { pkg ->
            AppsSettingsLogic.isInAppList(
                isInstantApp = pkg.isInstantApp,
                showInstantApps = true,
                isHiddenSystemModule = pkg.packageName in hiddenModules,
                hideWhenDisabled = pkg.packageName in hideWhenDisabled,
                enabled = pkg.enabled,
                isDisabledUntilUsed = pkg.enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED,
                isDisabledByUser = pkg.enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            )
        }
        val visibleForSystemToggle = if (showSystem) {
            raw
        } else {
            raw.filter { pkg ->
                !AppsSettingsLogic.isSystemAppHiddenByDefault(
                    isSystemApp = pkg.isSystemApp,
                    isUpdatedSystemApp = pkg.isUpdatedSystemApp,
                    hasLauncherOrHomeActivity = pkg.packageName in launcherAndHome,
                )
            }
        }
        val hasDisabled = visibleForSystemToggle.any { !it.enabled && !it.isInstantApp }
        val hasInstant = visibleForSystemToggle.any { it.isInstantApp }
        val availableFilters = AppsSettingsLogic.availableAllAppsFilters(hasDisabled, hasInstant)
        val effectiveFilter = if (filter in availableFilters) filter else AppsSettingsLogic.AllAppsFilter.ALL

        val filtered = visibleForSystemToggle.filter { pkg ->
            when (effectiveFilter) {
                AppsSettingsLogic.AllAppsFilter.ALL -> true
                AppsSettingsLogic.AllAppsFilter.ENABLED -> pkg.enabled && !pkg.isInstantApp
                AppsSettingsLogic.AllAppsFilter.DISABLED -> !pkg.enabled && !pkg.isInstantApp
                AppsSettingsLogic.AllAppsFilter.INSTANT -> pkg.isInstantApp
            }
        }

        val items = filtered.map { pkg ->
            val storage = bridge.getStorageBreakdown(pkg)
            val summaryParts = mutableListOf<String>()
            if (storage.totalBytes > 0L) {
                summaryParts += AppsSettingsLogic.formatBytes(storage.totalBytes)
            }
            if (!pkg.installed && !pkg.isArchived) {
                summaryParts += "Not installed for this user"
            } else if (!pkg.enabled && !pkg.isInstantApp) {
                summaryParts += "Disabled"
            }
            AllAppListItemUi(
                packageName = pkg.packageName,
                uid = pkg.uid,
                userId = pkg.userId,
                label = pkg.label,
                summary = summaryParts.joinToString(" · "),
                sizeBytes = storage.totalBytes,
                enabled = pkg.enabled,
                isSystemApp = pkg.isSystemApp,
                isUpdatedSystemApp = pkg.isUpdatedSystemApp,
                isInstantApp = pkg.isInstantApp,
                isArchived = pkg.isArchived,
                installed = pkg.installed,
                icon = pkg.icon,
            )
        }

        val sorted = when (sort) {
            AppsSettingsLogic.AllAppsSort.NAME -> items.sortedBy { it.label.lowercase(Locale.ROOT) }
            AppsSettingsLogic.AllAppsSort.SIZE -> items.sortedWith(
                compareByDescending<AllAppListItemUi> { it.sizeBytes }
                    .thenBy { it.label.lowercase(Locale.ROOT) },
            )
        }

        val canReset = !bridge.hasUserRestriction(UserManager.DISALLOW_APPS_CONTROL, activeUserId)
        return AllAppsState(
            profiles = profiles,
            selectedUserId = activeUserId,
            apps = sorted,
            availableFilters = availableFilters,
            selectedFilter = effectiveFilter,
            selectedSort = sort,
            showSystem = showSystem,
            canResetPreferences = canReset,
        )
    }

    fun loadAppInfoState(packageName: String, userId: Int = bridge.myUserId()): AppInfoState {
        val pkg = bridge.getPackageRecord(packageName, userId)
            ?: return AppInfoState(
                packageName = packageName,
                userId = userId,
                label = packageName,
                exists = false,
                errorMessage = "App not found",
            )

        val disallowControl = bridge.hasUserRestriction(UserManager.DISALLOW_APPS_CONTROL, userId) ||
            bridge.isUninstallInQueue(packageName)
        val isProfileOrDeviceOwner = bridge.isProfileOrDeviceOwner(packageName, userId)
        val isActiveAdmin = bridge.isActiveAdmin(packageName, userId)
        val (homePackages, defaultHome) = bridge.getHomePackages()
        val isDisabledUntilUsed =
            pkg.enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED

        val canOpen = pkg.enabled && bridge.hasLaunchIntent(packageName, userId)
        val showUninstall = !pkg.isSystemApp && !pkg.isInstantApp
        val uninstallEnabled = AppsSettingsLogic.canUninstallUserApp(
            isSystemApp = pkg.isSystemApp,
            isInstalled = pkg.installed,
            isArchived = pkg.isArchived,
            isProfileOrDeviceOwner = isProfileOrDeviceOwner,
            isDisallowControl = disallowControl,
            isHomePackage = packageName in homePackages,
            homePackageCount = homePackages.size,
            isCurrentDefaultHome = packageName == defaultHome,
            isEnabledResourceOverlay = pkg.isResourceOverlay &&
                bridge.isEnabledResourceOverlay(packageName, userId),
        )
        val showDisableOrEnable = pkg.isSystemApp
        val showEnableInstead = !pkg.enabled || isDisabledUntilUsed
        val disableEnabled = if (showEnableInstead) {
            true
        } else {
            AppsSettingsLogic.canDisableSystemApp(
                isSystemApp = pkg.isSystemApp,
                isPackageStateProtected = bridge.isPackageStateProtected(packageName, userId),
                isSignedWithPlatformKey = pkg.isSignedWithPlatformKey,
                isResourceOverlay = pkg.isResourceOverlay,
                isKeepEnabledPackage = bridge.isEssentialOrKeepEnabledPackage(packageName),
                isHomePackage = packageName in homePackages,
                isEssentialPackage = bridge.isEssentialOrKeepEnabledPackage(packageName),
                isProfileOrDeviceOwner = isProfileOrDeviceOwner,
                isDisallowControl = disallowControl,
            )
        }
        val restarted = if (pkg.isStopped) {
            bridge.queryPackageRestarted(packageName, pkg.uid, userId)
        } else {
            false
        }
        val canForceStop = AppsSettingsLogic.canForceStopApp(
            isActiveAdmin = isActiveAdmin,
            isDisallowControl = disallowControl || bridge.isPackageStateProtected(packageName, userId),
            isStoppedFlagSet = pkg.isStopped,
            restartedSinceStop = restarted,
        )

        val isAdmin = bridge.isAdminUser(userId)
        val showUninstallUpdates = !isProfileOrDeviceOwner && pkg.isUpdatedSystemApp && isAdmin
        val showUninstallForAllUsers = !isProfileOrDeviceOwner && isAdmin &&
            !pkg.isSystemApp && !pkg.isInstantApp && bridge.isOtherUserInstalled(packageName, userId)
        val showAllowRestricted = bridge.canClearRestrictedSettings(packageName, pkg.uid)

        val notifSummary = notificationsBackend?.let { nb ->
            val detail = runCatching { nb.loadAppNotificationDetail(packageName, pkg.uid) }.getOrNull()
            when {
                detail == null -> "Manage notifications"
                !detail.notificationsEnabled -> "Off"
                else -> "Allowed"
            }
        } ?: "Manage notifications"

        val permSummary = bridge.getPermissionSummary(packageName, userId)
        val storage = bridge.getStorageBreakdown(pkg)
        val dataAvailable = bridge.isBandwidthControlEnabled()
        val netUsage = if (dataAvailable) bridge.getNetworkUsage(pkg.uid) else null
        val dataTitle = if (netUsage?.isMobileDataCapable == false) "Wi-Fi data usage" else "Mobile data & Wi-Fi"
        val screenTimeMs = bridge.getTodayScreenTimeMs(packageName)

        val batteryInfo = bridge.getBatteryUsage(packageName, pkg.uid)
        val runBgMode = bridge.checkAppOp(AppOpsManager.OPSTR_RUN_ANY_IN_BACKGROUND, pkg.uid, packageName)
        val batteryMode = AppsSettingsLogic.resolveBatteryOptimizationMode(
            runAnyInBackgroundMode = runBgMode,
            isPowerAllowlisted = bridge.isPowerAllowlisted(packageName),
        )

        val supportedLocales = if (!pkg.isSignedWithPlatformKey && bridge.hasLaunchIntent(packageName, userId)) {
            bridge.getAppSupportedLocales(packageName, userId)
        } else {
            emptyList()
        }
        val showAppLanguage = supportedLocales.isNotEmpty()
        val currentLocale = if (showAppLanguage) bridge.getAppCurrentLocale(packageName, userId) else null
        val appLanguageSummary = currentLocale?.let {
            runCatching { LocaleHelper.getDisplayName(it.stripExtensions(), it, true) }
                .getOrElse { _ -> it.getDisplayName(it) }
        } ?: "System default"

        val showOpenByDefault = !pkg.isInstantApp && !bridge.isBrowserApp(packageName, userId)
        val dvmState = if (showOpenByDefault) bridge.getDomainVerificationState(packageName, userId) else null
        val openByDefaultSummary = if (dvmState?.linkHandlingAllowed == true) {
            "Open supported links"
        } else {
            "Don’t open supported links"
        }

        val showHibernation = bridge.isHibernationEnabled() && !pkg.isArchived
        val hibernationEligible = if (showHibernation) bridge.isHibernationEligible(packageName, userId) else false
        val autoRevokeMode = bridge.checkAppOp(
            AppOpsManager.OPSTR_AUTO_REVOKE_PERMISSIONS_IF_UNUSED,
            pkg.uid,
            packageName,
        )
        val hibernationChecked = if (hibernationEligible) {
            when (autoRevokeMode) {
                AppsSettingsLogic.APP_OPS_MODE_DEFAULT -> pkg.targetSdkVersion > Build.VERSION_CODES.Q
                else -> autoRevokeMode == AppsSettingsLogic.APP_OPS_MODE_ALLOWED
            }
        } else {
            false
        }

        val advancedEntries = AppsSettingsLogic.SpecialAccessType.entries
            .filter { it.showInAppInfoAdvanced }
            .mapNotNull { type -> evaluateSpecialAccessForPackage(type, pkg) }

        val installerLabel = bridge.getInstallerLabel(packageName, userId)
        val statusBadge = when {
            pkg.isArchived -> "Archived"
            !pkg.installed -> "Not installed for this user"
            !pkg.enabled -> "Disabled"
            else -> null
        }

        return AppInfoState(
            packageName = pkg.packageName,
            uid = pkg.uid,
            userId = pkg.userId,
            label = pkg.label,
            versionText = AppsSettingsLogic.formatVersionLabel(pkg.versionName, pkg.versionCode),
            statusBadge = statusBadge,
            icon = pkg.icon,
            exists = true,
            isSystemApp = pkg.isSystemApp,
            isEnabled = pkg.enabled,
            canOpen = canOpen,
            showUninstall = showUninstall,
            uninstallEnabled = uninstallEnabled,
            showDisableOrEnable = showDisableOrEnable,
            disableEnabled = disableEnabled,
            showEnableInsteadOfDisable = showEnableInstead,
            canForceStop = canForceStop,
            showUninstallUpdates = showUninstallUpdates,
            showUninstallForAllUsers = showUninstallForAllUsers,
            showAllowRestrictedSettings = showAllowRestricted,
            notificationsSummary = notifSummary,
            permissionsSummary = permSummary.summary,
            permissionsEnabled = permSummary.enabled,
            showStorageRow = pkg.installed,
            storageSummary = AppsSettingsLogic.formatAppStorageSummary(
                storage.totalBytes,
                pkg.externalStorage,
            ),
            showDataUsageRow = dataAvailable,
            dataUsageTitle = dataTitle,
            dataUsageSummary = AppsSettingsLogic.formatAppDataUsageSummary(netUsage?.totalBytes ?: 0L),
            dataUsageEnabled = pkg.installed,
            showScreenTimeRow = pkg.installed && screenTimeMs > 0L,
            screenTimeSummary = "${AppsSettingsLogic.formatUsageDuration(screenTimeMs)} today",
            showBatteryRow = pkg.installed,
            batterySummary = AppsSettingsLogic.formatAppBatterySummary(
                batteryInfo.percentOfTotal,
                batteryMode,
            ),
            showAppLanguageRow = showAppLanguage,
            appLanguageSummary = appLanguageSummary,
            showOpenByDefaultRow = showOpenByDefault,
            openByDefaultSummary = openByDefaultSummary,
            openByDefaultEnabled = pkg.installed && pkg.enabled,
            showHibernationSection = showHibernation,
            hibernationSwitchChecked = hibernationChecked,
            hibernationSwitchEnabled = hibernationEligible,
            advancedEntries = advancedEntries,
            installerSummary = installerLabel?.let { "Installed from $it" },
            hasInAppSettings = bridge.hasInAppSettingsIntent(packageName, userId),
        )
    }

    fun loadAppStorageState(packageName: String, userId: Int = bridge.myUserId()): AppStorageState {
        val pkg = bridge.getPackageRecord(packageName, userId)
            ?: return AppStorageState(packageName = packageName, userId = userId, errorMessage = "App not found")
        val breakdown = bridge.getStorageBreakdown(pkg)
        val disallowControl = bridge.hasUserRestriction(UserManager.DISALLOW_APPS_CONTROL, userId)
        val hasActiveAdmins = bridge.isActiveAdmin(packageName, userId)
        val hasManageSpace = !pkg.manageSpaceActivityName.isNullOrBlank()
        val canClearData = AppsSettingsLogic.canClearAppStorage(
            isSystemApp = pkg.isSystemApp,
            allowClearUserData = pkg.allowClearUserData,
            hasActiveAdmins = hasActiveAdmins,
            hasManageSpaceActivity = hasManageSpace,
            dataBytes = breakdown.dataBytes,
            disallowAppsControl = disallowControl,
        )
        val canClearCache = AppsSettingsLogic.canClearAppCache(
            cacheBytes = breakdown.cacheBytes,
            disallowAppsControl = disallowControl,
        )
        return AppStorageState(
            packageName = pkg.packageName,
            uid = pkg.uid,
            userId = pkg.userId,
            appLabel = pkg.label,
            storageVolumeLabel = breakdown.volumeLabel,
            appSizeText = AppsSettingsLogic.formatBytes(breakdown.appBytes),
            userDataSizeText = AppsSettingsLogic.formatBytes(breakdown.dataBytes),
            cacheSizeText = AppsSettingsLogic.formatBytes(breakdown.cacheBytes),
            totalSizeText = AppsSettingsLogic.formatBytes(breakdown.totalBytes),
            dataBytes = breakdown.dataBytes,
            cacheBytes = breakdown.cacheBytes,
            hasManageSpaceActivity = hasManageSpace,
            canClearData = canClearData,
            canClearCache = canClearCache,
            restrictedByAdmin = disallowControl,
        )
    }

    fun loadAppDataUsageState(packageName: String, userId: Int = bridge.myUserId()): AppDataUsageState {
        val pkg = bridge.getPackageRecord(packageName, userId)
            ?: return AppDataUsageState(packageName = packageName, userId = userId, errorMessage = "App not found")
        val usage = bridge.getNetworkUsage(pkg.uid)
        val policy = bridge.getUidNetworkPolicy(pkg.uid)
        val immutable = bridge.isImmutableBackgroundDataPackage(packageName)
        val bgRestricted = !immutable && (policy and NetworkPolicyManager.POLICY_REJECT_METERED_BACKGROUND) != 0
        val unrestricted = immutable || (policy and NetworkPolicyManager.POLICY_ALLOW_METERED_BACKGROUND) != 0
        return AppDataUsageState(
            packageName = pkg.packageName,
            uid = pkg.uid,
            userId = pkg.userId,
            appLabel = pkg.label,
            title = if (usage.isMobileDataCapable) "Mobile data & Wi-Fi" else "Wi-Fi data usage",
            totalText = AppsSettingsLogic.formatBytes(usage.totalBytes),
            foregroundText = AppsSettingsLogic.formatBytes(usage.foregroundBytes),
            backgroundText = AppsSettingsLogic.formatBytes(usage.backgroundBytes),
            showBackgroundControls = usage.isMobileDataCapable && UserHandle.isApp(pkg.uid),
            backgroundDataAllowed = !bgRestricted,
            unrestrictedDataAllowed = unrestricted,
            controlsImmutable = immutable,
        )
    }

    fun loadAppBatteryState(packageName: String, userId: Int = bridge.myUserId()): AppBatteryState {
        val pkg = bridge.getPackageRecord(packageName, userId)
            ?: return AppBatteryState(packageName = packageName, userId = userId, errorMessage = "App not found")
        val info = bridge.getBatteryUsage(packageName, pkg.uid)
        val opMode = bridge.checkAppOp(AppOpsManager.OPSTR_RUN_ANY_IN_BACKGROUND, pkg.uid, packageName)
        val allowlisted = bridge.isPowerAllowlisted(packageName)
        val mode = AppsSettingsLogic.resolveBatteryOptimizationMode(opMode, allowlisted)
        val sysOrDefault = bridge.isSystemOrDefaultPowerApp(packageName)
        val usageText = if (info.percentOfTotal != null && info.percentOfTotal >= 0.5) {
            "${kotlin.math.round(info.percentOfTotal).toInt()}% since last full charge"
        } else {
            "No battery usage data"
        }
        return AppBatteryState(
            packageName = pkg.packageName,
            uid = pkg.uid,
            userId = pkg.userId,
            appLabel = pkg.label,
            usageSummary = usageText,
            foregroundTimeText = AppsSettingsLogic.formatUsageDuration(info.foregroundTimeMs),
            backgroundTimeText = AppsSettingsLogic.formatUsageDuration(info.backgroundTimeMs),
            mode = mode,
            mutable = !sysOrDefault,
            immutableReason = if (sysOrDefault) {
                "Battery optimization is not available for this essential system app."
            } else {
                null
            },
        )
    }

    fun loadAppOpenByDefaultState(
        packageName: String,
        userId: Int = bridge.myUserId(),
    ): AppOpenByDefaultState {
        val pkg = bridge.getPackageRecord(packageName, userId)
            ?: return AppOpenByDefaultState(packageName = packageName, userId = userId, errorMessage = "App not found")
        val dvm = bridge.getDomainVerificationState(packageName, userId)
        val verified = dvm?.hostToStateMap?.filterValues {
            it == DomainVerificationUserState.DOMAIN_STATE_VERIFIED
        }?.keys?.sorted().orEmpty()
        val selected = dvm?.hostToStateMap?.filterValues {
            it == DomainVerificationUserState.DOMAIN_STATE_SELECTED
        }?.keys?.sorted().orEmpty()
        val available = dvm?.hostToStateMap?.filterValues {
            it == DomainVerificationUserState.DOMAIN_STATE_NONE
        }?.keys?.sorted().orEmpty()
        return AppOpenByDefaultState(
            packageName = pkg.packageName,
            uid = pkg.uid,
            userId = pkg.userId,
            appLabel = pkg.label,
            linkHandlingAllowed = dvm?.linkHandlingAllowed == true,
            canConfigureLinks = dvm != null,
            verifiedLinks = verified,
            selectedLinks = selected,
            availableLinksToAdd = available,
            hasOtherDefaults = bridge.hasOtherDefaultPreferences(packageName, userId),
        )
    }

    fun loadAppLanguageState(packageName: String, userId: Int = bridge.myUserId()): AppLanguageState {
        val pkg = bridge.getPackageRecord(packageName, userId)
            ?: return AppLanguageState(packageName = packageName, userId = userId, errorMessage = "App not found")
        val current = bridge.getAppCurrentLocale(packageName, userId)
        val supported = bridge.getAppSupportedLocales(packageName, userId)
        val options = buildList {
            add(
                AppLocaleOptionUi(
                    languageTag = null,
                    displayName = "System default",
                    selected = current == null,
                ),
            )
            supported.distinctBy { it.toLanguageTag() }
                .sortedBy { it.getDisplayName(Locale.getDefault()).lowercase(Locale.ROOT) }
                .forEach { locale ->
                    val nativeName = runCatching {
                        LocaleHelper.getDisplayName(locale.stripExtensions(), locale, true)
                    }.getOrElse { locale.getDisplayName(locale) }
                    val uiName = locale.getDisplayName(Locale.getDefault())
                    add(
                        AppLocaleOptionUi(
                            languageTag = locale.toLanguageTag(),
                            displayName = nativeName,
                            subtitle = uiName.takeIf { !it.equals(nativeName, ignoreCase = true) },
                            selected = current != null &&
                                current.toLanguageTag().equals(locale.toLanguageTag(), ignoreCase = true),
                        ),
                    )
                }
        }
        return AppLanguageState(
            packageName = pkg.packageName,
            uid = pkg.uid,
            userId = pkg.userId,
            appLabel = pkg.label,
            options = options,
        )
    }

    fun loadUnusedAppsState(userId: Int = bridge.myUserId()): UnusedAppsState {
        if (!bridge.isHibernationEnabled()) {
            return UnusedAppsState(available = false, apps = emptyList())
        }
        val hibernating = bridge.getHibernatingApps(userId)
        val (homePackages, defaultHome) = bridge.getHomePackages()
        val disallowControl = bridge.hasUserRestriction(UserManager.DISALLOW_APPS_CONTROL, userId)
        val items = hibernating.mapNotNull { rec ->
            val pkg = bridge.getPackageRecord(rec.packageName, userId) ?: return@mapNotNull null
            val savedText = if (rec.diskBytesSaved > 0L) {
                "Unused · ${AppsSettingsLogic.formatBytes(rec.diskBytesSaved)} freed"
            } else {
                "Permissions removed and temporary files deleted"
            }
            UnusedAppItemUi(
                packageName = pkg.packageName,
                uid = pkg.uid,
                userId = pkg.userId,
                label = pkg.label,
                summary = savedText,
                canUninstall = AppsSettingsLogic.canUninstallUserApp(
                    isSystemApp = pkg.isSystemApp,
                    isInstalled = pkg.installed,
                    isArchived = pkg.isArchived,
                    isProfileOrDeviceOwner = bridge.isProfileOrDeviceOwner(pkg.packageName, userId),
                    isDisallowControl = disallowControl,
                    isHomePackage = pkg.packageName in homePackages,
                    homePackageCount = homePackages.size,
                    isCurrentDefaultHome = pkg.packageName == defaultHome,
                    isEnabledResourceOverlay = false,
                ),
                icon = pkg.icon,
            )
        }.sortedBy { it.label.lowercase(Locale.ROOT) }
        return UnusedAppsState(available = true, apps = items)
    }

    fun loadSpecialAccessOverview(userId: Int = bridge.myUserId()): SpecialAccessOverviewState {
        val pkgs = bridge.getInstalledPackages(userId)
        val categories = AppsSettingsLogic.SpecialAccessType.entries.map { type ->
            val qualifying = evaluateSpecialAccessList(type, pkgs, userId, showSystem = true)
            val allowedCount = qualifying.count { it.allowed }
            SpecialAccessCategoryUi(
                type = type,
                title = type.title,
                summary = AppsSettingsLogic.formatSpecialAccessCountSummary(allowedCount, qualifying.size),
                allowedCount = allowedCount,
                totalCount = qualifying.size,
            )
        }
        return SpecialAccessOverviewState(categories = categories)
    }

    fun loadSpecialAccessList(
        type: AppsSettingsLogic.SpecialAccessType,
        selectedUserId: Int = bridge.myUserId(),
        showSystem: Boolean = false,
    ): SpecialAccessListState {
        val profiles = bridge.getProfiles()
        val activeUserId = profiles.firstOrNull { it.userId == selectedUserId }?.userId
            ?: profiles.first().userId
        val pkgs = bridge.getInstalledPackages(activeUserId)
        val items = evaluateSpecialAccessList(type, pkgs, activeUserId, showSystem = showSystem)
        return SpecialAccessListState(
            type = type,
            title = type.title,
            profiles = profiles,
            selectedUserId = activeUserId,
            showSystem = showSystem,
            apps = items,
        )
    }

    fun loadSpecialAccessDetail(
        type: AppsSettingsLogic.SpecialAccessType,
        packageName: String,
        userId: Int = bridge.myUserId(),
    ): SpecialAccessDetailState {
        val pkg = bridge.getPackageRecord(packageName, userId)
            ?: return SpecialAccessDetailState(
                type = type,
                title = type.title,
                switchTitle = type.switchTitle,
                footerText = type.footerText,
                packageName = packageName,
                uid = -1,
                userId = userId,
                appLabel = packageName,
                allowed = false,
                changeable = false,
                errorMessage = "App not found",
            )
        val evaluated = evaluateSpecialAccessForPackage(type, pkg)
        val restrictedByAdmin = when (type) {
            AppsSettingsLogic.SpecialAccessType.INSTALL_UNKNOWN_APPS ->
                bridge.hasUserRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES, userId) ||
                    bridge.hasUserRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY, userId)
            else -> false
        }
        return SpecialAccessDetailState(
            type = type,
            title = type.title,
            switchTitle = type.switchTitle,
            footerText = type.footerText,
            packageName = pkg.packageName,
            uid = pkg.uid,
            userId = pkg.userId,
            appLabel = pkg.label,
            versionText = AppsSettingsLogic.formatVersionLabel(pkg.versionName, pkg.versionCode),
            icon = pkg.icon,
            allowed = if (restrictedByAdmin) false else (evaluated?.allowed ?: false),
            changeable = !restrictedByAdmin && (evaluated?.changeable ?: false),
            restrictedReason = when {
                restrictedByAdmin -> "Disabled by your device administrator."
                evaluated == null -> "This app does not request this permission."
                !evaluated.changeable -> "This permission cannot be changed for this app."
                else -> null
            },
        )
    }

    private fun evaluateSpecialAccessList(
        type: AppsSettingsLogic.SpecialAccessType,
        pkgs: List<AppsPlatformBridge.InstalledPackageRecord>,
        userId: Int,
        showSystem: Boolean,
    ): List<SpecialAccessAppItemUi> {
        val launcherAndHome = if (showSystem) emptySet() else bridge.getLauncherAndHomePackages(userId)
        val appOpCandidates = if (type.permission != null && type.permissionHasAppOpFlag) {
            bridge.getAppOpPermissionPackages(type.permission, userId)
        } else {
            emptySet()
        }
        return pkgs.mapNotNull { pkg ->
            val hiddenSystem = !showSystem && AppsSettingsLogic.isSystemAppHiddenByDefault(
                isSystemApp = pkg.isSystemApp,
                isUpdatedSystemApp = pkg.isUpdatedSystemApp,
                hasLauncherOrHomeActivity = pkg.packageName in launcherAndHome,
            )
            if (hiddenSystem) return@mapNotNull null
            val entry = evaluateSpecialAccessForPackage(type, pkg, appOpCandidates) ?: return@mapNotNull null
            SpecialAccessAppItemUi(
                packageName = pkg.packageName,
                uid = pkg.uid,
                userId = pkg.userId,
                label = pkg.label,
                allowed = entry.allowed,
                changeable = entry.changeable,
                isSystemApp = pkg.isSystemApp,
                icon = pkg.icon,
            )
        }.sortedBy { it.label.lowercase(Locale.ROOT) }
    }

    private fun evaluateSpecialAccessForPackage(
        type: AppsSettingsLogic.SpecialAccessType,
        pkg: AppsPlatformBridge.InstalledPackageRecord,
        appOpCandidatePkgs: Set<String> = emptySet(),
    ): AppSpecialAccessEntryUi? {
        if (pkg.packageName == "com.android.systemui") return null
        if (type == AppsSettingsLogic.SpecialAccessType.UNRESTRICTED_DATA) {
            if (!UserHandle.isApp(pkg.uid) || !pkg.installed) return null
            val immutable = bridge.isImmutableBackgroundDataPackage(pkg.packageName)
            val policy = bridge.getUidNetworkPolicy(pkg.uid)
            val allowed = immutable || (policy and NetworkPolicyManager.POLICY_ALLOW_METERED_BACKGROUND) != 0
            return AppSpecialAccessEntryUi(type, type.title, allowed = allowed, changeable = !immutable)
        }
        if (type == AppsSettingsLogic.SpecialAccessType.PICTURE_IN_PICTURE) {
            if (!pkg.installed || !pkg.supportsPictureInPicture) return null
            val mode = bridge.checkAppOp(type.opName!!, pkg.uid, pkg.packageName)
            return AppSpecialAccessEntryUi(
                type = type,
                title = type.title,
                allowed = mode == AppsSettingsLogic.APP_OPS_MODE_ALLOWED,
                changeable = true,
            )
        }
        val perm = type.permission ?: return null
        val opName = type.opName ?: return null
        val hasRequest = (perm in pkg.requestedPermissions) || (pkg.packageName in appOpCandidatePkgs)
        val mode = bridge.checkAppOp(opName, pkg.uid, pkg.packageName)

        if (type == AppsSettingsLogic.SpecialAccessType.INSTALL_UNKNOWN_APPS) {
            if (!hasRequest && mode == AppsSettingsLogic.APP_OPS_MODE_DEFAULT) return null
            return AppSpecialAccessEntryUi(
                type = type,
                title = type.title,
                allowed = mode == AppsSettingsLogic.APP_OPS_MODE_ALLOWED,
                changeable = true,
            )
        }

        if (!hasRequest) return null

        if (type == AppsSettingsLogic.SpecialAccessType.WRITE_SYSTEM_PREFERENCES &&
            !bridge.hasGrantPermission(Manifest.permission.READ_SYSTEM_PREFERENCES, pkg.packageName, pkg.userId)
        ) {
            return null
        }

        if (type == AppsSettingsLogic.SpecialAccessType.MEDIA_ROUTING_CONTROL &&
            !bridge.isWatchRoleHolder(pkg.packageName)
        ) {
            return null
        }

        val hasBroader = type.broaderPermission != null &&
            (type.broaderPermission in pkg.requestedPermissions)
        val trumped = when (type) {
            AppsSettingsLogic.SpecialAccessType.ALARMS_AND_REMINDERS ->
                (Manifest.permission.USE_EXACT_ALARM in pkg.requestedPermissions) ||
                    bridge.isPowerAllowlisted(pkg.packageName)
            else -> hasBroader
        }
        if (trumped && type == AppsSettingsLogic.SpecialAccessType.WIFI_CONTROL) {
            return null
        }
        val hasGrant = bridge.hasGrantPermission(perm, pkg.packageName, pkg.userId)
        val allowed = AppsSettingsLogic.resolveAppOpPermissionAllowed(
            appOpsMode = mode,
            hasGrantPermission = hasGrant,
            hasBroaderPermission = trumped,
        )
        return AppSpecialAccessEntryUi(
            type = type,
            title = type.title,
            allowed = allowed,
            changeable = !trumped,
        )
    }

    // --- Mutations (every failure returns SettingsActionResult.Failed with real cause) ---

    fun launchApp(packageName: String, userId: Int): SettingsActionResult =
        runAppsAction("Couldn’t open app") { bridge.launchApp(packageName, userId) }

    fun launchInAppSettings(packageName: String, userId: Int): SettingsActionResult =
        runAppsAction("Couldn’t open in-app settings") { bridge.launchInAppSettings(packageName, userId) }

    fun launchManagePermissions(packageName: String, userId: Int): SettingsActionResult =
        runAppsAction("Couldn’t open app permissions") { bridge.launchManagePermissions(packageName, userId) }

    fun setAppEnabled(packageName: String, userId: Int, enabled: Boolean): SettingsActionResult {
        val label = if (enabled) "Couldn’t enable app" else "Couldn’t disable app"
        val newState = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
        }
        return runAppsAction(label) { bridge.setApplicationEnabledSetting(packageName, userId, newState) }
    }

    fun forceStopApp(packageName: String, uid: Int, userId: Int): SettingsActionResult =
        runAppsAction("Couldn’t force stop app") { bridge.forceStopPackage(packageName, uid, userId) }

    fun uninstallApp(
        packageName: String,
        userId: Int,
        forAllUsers: Boolean = false,
    ): SettingsActionResult = runAppsAction("Couldn’t start uninstall") {
        bridge.startUninstallActivity(packageName, userId, forAllUsers)
    }

    fun allowRestrictedSettings(packageName: String, uid: Int): SettingsActionResult =
        runAppsAction("Couldn’t allow restricted settings") {
            bridge.clearRestrictedSettings(packageName, uid)
        }

    fun clearAppStorage(packageName: String, userId: Int): SettingsActionResult =
        runAppsAction("Couldn’t clear storage") {
            val ok = bridge.clearAppUserData(packageName, userId)
            if (!ok) throw IllegalStateException("System rejected clearing app data")
        }

    fun clearAppCache(packageName: String, userId: Int): SettingsActionResult =
        runAppsAction("Couldn’t clear cache") {
            val ok = bridge.clearAppCache(packageName, userId)
            if (!ok) throw IllegalStateException("System rejected clearing app cache")
        }

    fun launchManageSpace(packageName: String, userId: Int): SettingsActionResult {
        val pkg = bridge.getPackageRecord(packageName, userId)
            ?: return SettingsActionResult.failed("Couldn’t open storage management", detail = "App not found")
        val cls = pkg.manageSpaceActivityName
            ?: return SettingsActionResult.failed("Couldn’t open storage management", detail = "No activity")
        return runAppsAction("Couldn’t open storage management") {
            bridge.launchManageSpaceActivity(packageName, cls, userId)
        }
    }

    fun setBackgroundDataAllowed(uid: Int, allowed: Boolean): SettingsActionResult =
        runAppsAction("Couldn’t change background data") {
            if (allowed) {
                bridge.removeUidNetworkPolicy(uid, NetworkPolicyManager.POLICY_REJECT_METERED_BACKGROUND)
            } else {
                bridge.addUidNetworkPolicy(uid, NetworkPolicyManager.POLICY_REJECT_METERED_BACKGROUND)
            }
        }

    fun setUnrestrictedDataAllowed(uid: Int, allowed: Boolean): SettingsActionResult =
        runAppsAction("Couldn’t change unrestricted data") {
            if (allowed) {
                bridge.addUidNetworkPolicy(uid, NetworkPolicyManager.POLICY_ALLOW_METERED_BACKGROUND)
            } else {
                bridge.removeUidNetworkPolicy(uid, NetworkPolicyManager.POLICY_ALLOW_METERED_BACKGROUND)
            }
        }

    fun setBatteryOptimizationMode(
        packageName: String,
        uid: Int,
        mode: AppsSettingsLogic.BatteryOptimizationMode,
    ): SettingsActionResult = runAppsAction("Couldn’t change battery usage mode") {
        val (opMode, allowlist) = AppsSettingsLogic.encodeBatteryOptimizationMode(mode)
        bridge.setAppOp(
            opName = AppOpsManager.OPSTR_RUN_ANY_IN_BACKGROUND,
            uid = uid,
            packageName = packageName,
            mode = opMode,
            byUid = false,
        )
        if (allowlist) {
            bridge.addPowerAllowlist(packageName)
        } else if (bridge.isPowerAllowlisted(packageName)) {
            bridge.removePowerAllowlist(packageName)
        }
    }

    fun setDomainLinkHandlingAllowed(
        packageName: String,
        userId: Int,
        allowed: Boolean,
    ): SettingsActionResult = runAppsAction("Couldn’t update link handling") {
        bridge.setDomainLinkHandlingAllowed(packageName, userId, allowed)
    }

    fun setDomainSelected(
        packageName: String,
        userId: Int,
        domain: String,
        selected: Boolean,
    ): SettingsActionResult = runAppsAction("Couldn’t update supported link") {
        val state = bridge.getDomainVerificationState(packageName, userId)
            ?: throw IllegalStateException("Domain verification state unavailable")
        bridge.setDomainUserSelection(packageName, userId, state.identifier, setOf(domain), selected)
    }

    fun clearDefaultPreferences(packageName: String, userId: Int): SettingsActionResult =
        runAppsAction("Couldn’t clear default preferences") {
            bridge.clearOtherDefaultPreferences(packageName, userId)
        }

    fun setAppLanguage(
        packageName: String,
        userId: Int,
        languageTag: String?,
    ): SettingsActionResult = runAppsAction("Couldn’t change app language") {
        val locale = languageTag?.takeIf { it.isNotBlank() }?.let { Locale.forLanguageTag(it) }
        bridge.setAppLocale(packageName, userId, locale)
    }

    fun setHibernationSwitch(
        packageName: String,
        uid: Int,
        userId: Int,
        manageIfUnused: Boolean,
    ): SettingsActionResult = runAppsAction("Couldn’t update unused app setting") {
        val mode = if (manageIfUnused) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED
        bridge.setAppOp(
            opName = AppOpsManager.OPSTR_AUTO_REVOKE_PERMISSIONS_IF_UNUSED,
            uid = uid,
            packageName = packageName,
            mode = mode,
            byUid = true,
        )
        if (!manageIfUnused) {
            bridge.setHibernating(packageName, userId, hibernating = false)
        }
    }

    fun removeFromUnused(packageName: String, userId: Int): SettingsActionResult =
        runAppsAction("Couldn’t remove app from unused list") {
            bridge.setHibernating(packageName, userId, hibernating = false)
        }

    fun setSpecialAccessAllowed(
        type: AppsSettingsLogic.SpecialAccessType,
        packageName: String,
        uid: Int,
        allowed: Boolean,
    ): SettingsActionResult {
        if (type == AppsSettingsLogic.SpecialAccessType.UNRESTRICTED_DATA) {
            return setUnrestrictedDataAllowed(uid, allowed)
        }
        val opName = type.opName
            ?: return SettingsActionResult.failed("Couldn’t update ${type.title}", detail = "Unsupported op")
        val mode = when {
            allowed -> AppOpsManager.MODE_ALLOWED
            type.denyWithIgnored -> AppOpsManager.MODE_IGNORED
            else -> AppOpsManager.MODE_ERRORED
        }
        return runAppsAction("Couldn’t update ${type.title}") {
            bridge.setAppOp(
                opName = opName,
                uid = uid,
                packageName = packageName,
                mode = mode,
                byUid = type.setModeByUid,
            )
        }
    }

    fun resetAppPreferences(userId: Int = bridge.myUserId()): SettingsActionResult =
        runAppsAction("Couldn’t reset app preferences") {
            bridge.resetAllAppPreferences(userId)
        }

    private inline fun runAppsAction(label: String, block: () -> Unit): SettingsActionResult = try {
        block()
        SettingsActionResult.Ok
    } catch (e: Throwable) {
        Log.e(TAG, "$label failed", e)
        SettingsActionResult.failed(label, e)
    }

    companion object {
        private const val TAG = "AppsBackendRepository"
    }
}
