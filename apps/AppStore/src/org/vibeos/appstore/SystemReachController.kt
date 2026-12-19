/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Process
import android.os.UserHandle
import android.util.Log
import java.lang.reflect.InvocationTargetException

/**
 * Controls what an installed app is allowed to reach:
 *  - Runtime permissions (`Location`, `Camera`, `Microphone`, `People`) via
 *    `PackageManager.grantRuntimePermission` / `revokeRuntimePermission`.
 *  - `Notifications` (`POST_NOTIFICATIONS`) via `INotificationManager.setNotificationsEnabledForPackage`
 *    plus `POST_NOTIFICATIONS` runtime permission grant/revoke.
 *  - `Internet` via AOSP 17's eBPF per-UID firewall chain
 *    `ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1`, persisted in [AppStoreDatabaseHelper]
 *    only after OS enforcement succeeds and re-applied on `LOCKED_BOOT_COMPLETED` / `BOOT_COMPLETED`.
 */
interface ReachController {
    /**
     * Reads live OS reach states for [packageName]. A `null` value for a kind means the live OS
     * state could not be read ("unknown") and must not be misrepresented as allowed or denied.
     */
    fun readReachStates(packageName: String, requestedReach: List<ReachKind>): Map<ReachKind, Boolean?>
    fun setReachEnabled(packageName: String, kind: ReachKind, enabled: Boolean): Result<Unit>
    fun applyAllReach(packageName: String, states: Map<ReachKind, Boolean>): Result<Unit>
    fun reapplyNetworkFirewall()
}

class SystemReachController(
    private val context: Context,
    private val db: AppStoreDatabaseHelper,
    private val readUidFirewallRuleOp: (ConnectivityManager, Int, Int) -> Int,
    private val setUidFirewallRuleOp: (ConnectivityManager, Int, Int, Int) -> Unit,
    private val setFirewallChainEnabledOp: (ConnectivityManager, Int, Boolean) -> Unit,
    private val setNotificationsEnabledOp: (String, Int, Boolean) -> Unit,
    private val areNotificationsEnabledOp: (String, Int) -> Boolean,
) : ReachController {

    constructor(context: Context, db: AppStoreDatabaseHelper) : this(
        context = context,
        db = db,
        readUidFirewallRuleOp = ::reflectGetUidFirewallRule,
        setUidFirewallRuleOp = { cm, chain, uid, rule -> cm.setUidFirewallRule(chain, uid, rule) },
        setFirewallChainEnabledOp = { cm, chain, enabled -> cm.setFirewallChainEnabled(chain, enabled) },
        setNotificationsEnabledOp = { pkg, uid, enabled ->
            NotificationManager.getService().setNotificationsEnabledForPackage(pkg, uid, enabled)
        },
        areNotificationsEnabledOp = { pkg, uid ->
            NotificationManager.getService().areNotificationsEnabledForPackage(pkg, uid)
        },
    )

    private val pm: PackageManager = context.packageManager

    override fun readReachStates(
        packageName: String,
        requestedReach: List<ReachKind>,
    ): Map<ReachKind, Boolean?> {
        val uid = resolveUid(packageName)
        val out = LinkedHashMap<ReachKind, Boolean?>()
        for (kind in requestedReach) {
            out[kind] = when (kind) {
                ReachKind.Internet -> {
                    if (uid == null) {
                        Log.w(TAG, "Cannot read Internet reach for $packageName: UID unavailable")
                        null
                    } else {
                        readUidNetworkAllowed(uid)
                    }
                }
                ReachKind.Notifications -> {
                    if (uid == null) {
                        Log.w(TAG, "Cannot read Notifications reach for $packageName: UID unavailable")
                        null
                    } else {
                        areNotificationsAllowed(packageName, uid)
                    }
                }
                else -> {
                    kind.androidPermissions.any { perm ->
                        pm.checkPermission(perm, packageName) == PackageManager.PERMISSION_GRANTED
                    }
                }
            }
        }
        return out
    }

    override fun setReachEnabled(packageName: String, kind: ReachKind, enabled: Boolean): Result<Unit> {
        val uid = resolveUid(packageName)
            ?: return Result.failure(
                IllegalStateException("Package $packageName not found; cannot enforce ${kind.name} reach"),
            )
        val user: UserHandle = Process.myUserHandle()
        val enforceResult = runCatching {
            when (kind) {
                ReachKind.Internet -> applyUidNetworkRule(uid, allow = enabled)
                ReachKind.Notifications -> {
                    applyRuntimePermissions(packageName, kind.androidPermissions, enabled, user)
                    applyNotificationsEnabled(packageName, uid, enabled)
                }
                ReachKind.Location -> {
                    val perms = if (enabled) {
                        kind.androidPermissions
                    } else {
                        kind.androidPermissions + "android.permission.ACCESS_BACKGROUND_LOCATION"
                    }
                    applyRuntimePermissions(packageName, perms, enabled, user)
                }
                else -> applyRuntimePermissions(packageName, kind.androidPermissions, enabled, user)
            }
        }
        if (enforceResult.isFailure) {
            return enforceResult
        }
        db.setReachPolicy(packageName, kind, enabled)
        return Result.success(Unit)
    }

    override fun applyAllReach(packageName: String, states: Map<ReachKind, Boolean>): Result<Unit> {
        var firstFailure: Throwable? = null
        for ((kind, enabled) in states) {
            val res = setReachEnabled(packageName, kind, enabled)
            if (res.isFailure) {
                db.removeReachPolicy(packageName, kind)
                if (firstFailure == null) {
                    firstFailure = res.exceptionOrNull()
                }
            }
        }
        return if (firstFailure == null) Result.success(Unit) else Result.failure(firstFailure)
    }

    override fun reapplyNetworkFirewall() {
        val deniedPackages = db.getInternetDeniedPackages()
        val cm = context.getSystemService(ConnectivityManager::class.java)
        if (cm == null) {
            Log.e(TAG, "ConnectivityManager unavailable; cannot reapply eBPF network firewall chain")
            return
        }
        var anyDenied = false
        for (pkg in deniedPackages) {
            val uid = resolveUid(pkg)
            if (uid == null) {
                Log.w(TAG, "Skipping firewall reapply for $pkg: UID unavailable")
                continue
            }
            try {
                setUidFirewallRuleOp(
                    cm,
                    ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1,
                    uid,
                    ConnectivityManager.FIREWALL_RULE_DENY,
                )
                anyDenied = true
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to reapply FIREWALL_CHAIN_OEM_DENY_1 rule for $pkg (uid=$uid)", t)
            }
        }
        // Enable chain AFTER adding UID rules so ConnectivityService immediately closes
        // live TCP sockets belonging to newly denied UIDs.
        if (anyDenied || deniedPackages.isNotEmpty()) {
            try {
                setFirewallChainEnabledOp(cm, ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1, true)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to enable FIREWALL_CHAIN_OEM_DENY_1 during reapply", t)
            }
        }
    }

    private fun applyUidNetworkRule(uid: Int, allow: Boolean) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
            ?: throw IllegalStateException("ConnectivityManager unavailable")
        try {
            // Update UID rule FIRST, then enable chain so ConnectivityService runs
            // closeSocketsForFirewallChainLocked() after the UID is denied.
            setUidFirewallRuleOp(
                cm,
                ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1,
                uid,
                if (allow) ConnectivityManager.FIREWALL_RULE_ALLOW else ConnectivityManager.FIREWALL_RULE_DENY,
            )
            setFirewallChainEnabledOp(cm, ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1, true)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to update FIREWALL_CHAIN_OEM_DENY_1 for uid=$uid allow=$allow", t)
            throw t
        }
    }

    /**
     * Reads the live eBPF firewall rule for [uid] on [ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1].
     *
     * AOSP 17 Connectivity APEX exposes `setUidFirewallRule` / `setFirewallChainEnabled` as
     * `@SystemApi(client = MODULE_LIBRARIES)` but leaves `getUidFirewallRule` `@Hide` with no
     * supported getter API for platform-signed privileged apps. Any reflection or binder failure is
     * logged with its real cause and reported as `null` ("unknown"), never coerced to `false`.
     */
    private fun readUidNetworkAllowed(uid: Int): Boolean? {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        if (cm == null) {
            Log.e(TAG, "ConnectivityManager unavailable while reading firewall rule for uid=$uid")
            return null
        }
        return try {
            when (val rule = readUidFirewallRuleOp(cm, ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1, uid)) {
                ConnectivityManager.FIREWALL_RULE_DENY -> false
                ConnectivityManager.FIREWALL_RULE_ALLOW,
                ConnectivityManager.FIREWALL_RULE_DEFAULT -> true
                else -> {
                    Log.e(TAG, "Unexpected FIREWALL_CHAIN_OEM_DENY_1 rule=$rule for uid=$uid")
                    null
                }
            }
        } catch (t: Throwable) {
            val cause = if (t is InvocationTargetException) t.targetException ?: t else t
            Log.e(TAG, "Failed to read FIREWALL_CHAIN_OEM_DENY_1 rule for uid=$uid", cause)
            null
        }
    }

    private fun applyRuntimePermissions(
        packageName: String,
        permissions: List<String>,
        grant: Boolean,
        user: UserHandle,
    ) {
        val declared = declaredPermissions(packageName)
        for (perm in permissions) {
            if (perm !in declared) continue
            try {
                if (grant) {
                    pm.grantRuntimePermission(packageName, perm, user)
                } else {
                    pm.revokeRuntimePermission(packageName, perm, user)
                }
                pm.updatePermissionFlags(
                    perm,
                    packageName,
                    PackageManager.FLAG_PERMISSION_USER_SET,
                    PackageManager.FLAG_PERMISSION_USER_SET,
                    user,
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Permission update failed for $packageName ($perm -> $grant)", t)
                throw t
            }
        }
    }

    private fun applyNotificationsEnabled(packageName: String, uid: Int, enabled: Boolean) {
        try {
            setNotificationsEnabledOp(packageName, uid, enabled)
        } catch (t: Throwable) {
            Log.e(TAG, "setNotificationsEnabledForPackage failed for $packageName (uid=$uid)", t)
            throw t
        }
    }

    private fun areNotificationsAllowed(packageName: String, uid: Int): Boolean? {
        return try {
            areNotificationsEnabledOp(packageName, uid)
        } catch (t: Throwable) {
            Log.e(TAG, "areNotificationsEnabledForPackage failed for $packageName (uid=$uid)", t)
            null
        }
    }

    private fun declaredPermissions(packageName: String): Set<String> {
        return try {
            val info = pm.getPackageInfo(
                packageName,
                PackageManager.GET_PERMISSIONS or PackageManager.MATCH_DISABLED_COMPONENTS,
            )
            info.requestedPermissions?.toSet().orEmpty()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to read declared permissions for $packageName", t)
            throw t
        }
    }

    private fun resolveUid(packageName: String): Int? {
        return try {
            pm.getApplicationInfo(
                packageName,
                PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES,
            ).uid
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve UID for $packageName", t)
            null
        }
    }

    companion object {
        private const val TAG = "RamsAppStoreReach"

        private fun reflectGetUidFirewallRule(cm: ConnectivityManager, chain: Int, uid: Int): Int {
            val method = ConnectivityManager::class.java.getMethod(
                "getUidFirewallRule",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            val result = method.invoke(cm, chain, uid)
            return result as? Int
                ?: throw IllegalStateException("getUidFirewallRule returned non-Int: $result")
        }
    }
}
