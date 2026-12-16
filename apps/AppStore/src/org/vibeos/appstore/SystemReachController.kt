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

/**
 * Controls what an installed app is allowed to reach:
 *  - Runtime permissions (`Location`, `Camera`, `Microphone`, `People`) via
 *    `PackageManager.grantRuntimePermission` / `revokeRuntimePermission`.
 *  - `Ledger` (`POST_NOTIFICATIONS`) via `INotificationManager.setNotificationsEnabledForPackage`
 *    plus `POST_NOTIFICATIONS` runtime permission grant/revoke.
 *  - `Internet` via AOSP 17's eBPF per-UID firewall chain
 *    `ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1`, persisted in [AppStoreDatabaseHelper]
 *    and re-applied on `LOCKED_BOOT_COMPLETED` / `BOOT_COMPLETED`.
 */
interface ReachController {
    fun readReachStates(packageName: String, requestedReach: List<ReachKind>): Map<ReachKind, Boolean>
    fun setReachEnabled(packageName: String, kind: ReachKind, enabled: Boolean)
    fun applyAllReach(packageName: String, states: Map<ReachKind, Boolean>)
    fun reapplyNetworkFirewall()
}

class SystemReachController(
    private val context: Context,
    private val db: AppStoreDatabaseHelper,
) : ReachController {

    private val pm: PackageManager = context.packageManager

    override fun readReachStates(
        packageName: String,
        requestedReach: List<ReachKind>,
    ): Map<ReachKind, Boolean> {
        val persisted = db.getReachPolicies(packageName)
        val uid = resolveUid(packageName)
        val out = LinkedHashMap<ReachKind, Boolean>()
        for (kind in requestedReach) {
            out[kind] = when (kind) {
                ReachKind.Internet -> {
                    val saved = persisted[ReachKind.Internet]
                    if (saved != null) {
                        saved
                    } else if (uid != null) {
                        !isUidNetworkDenied(uid)
                    } else {
                        true
                    }
                }
                ReachKind.Ledger -> {
                    if (uid != null) {
                        areNotificationsAllowed(packageName, uid)
                    } else {
                        persisted[ReachKind.Ledger] ?: false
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

    override fun setReachEnabled(packageName: String, kind: ReachKind, enabled: Boolean) {
        db.setReachPolicy(packageName, kind, enabled)
        val uid = resolveUid(packageName) ?: return
        val user: UserHandle = Process.myUserHandle()
        when (kind) {
            ReachKind.Internet -> applyUidNetworkRule(uid, allow = enabled)
            ReachKind.Ledger -> {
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

    override fun applyAllReach(packageName: String, states: Map<ReachKind, Boolean>) {
        for ((kind, enabled) in states) {
            setReachEnabled(packageName, kind, enabled)
        }
    }

    override fun reapplyNetworkFirewall() {
        val deniedPackages = db.getInternetDeniedPackages()
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        try {
            var anyDenied = false
            for (pkg in deniedPackages) {
                val uid = resolveUid(pkg) ?: continue
                cm.setUidFirewallRule(
                    ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1,
                    uid,
                    ConnectivityManager.FIREWALL_RULE_DENY,
                )
                anyDenied = true
            }
            // Enable chain AFTER adding UID rules so ConnectivityService immediately closes
            // live TCP sockets belonging to newly denied UIDs.
            if (anyDenied || deniedPackages.isNotEmpty()) {
                cm.setFirewallChainEnabled(ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1, true)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to reapply eBPF network firewall chain", t)
        }
    }

    private fun applyUidNetworkRule(uid: Int, allow: Boolean) {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        try {
            // Update UID rule FIRST, then enable chain so ConnectivityService runs
            // closeSocketsForFirewallChainLocked() after the UID is denied.
            cm.setUidFirewallRule(
                ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1,
                uid,
                if (allow) ConnectivityManager.FIREWALL_RULE_ALLOW else ConnectivityManager.FIREWALL_RULE_DENY,
            )
            cm.setFirewallChainEnabled(ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1, true)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to update FIREWALL_CHAIN_OEM_DENY_1 for uid=$uid allow=$allow", t)
        }
    }

    private fun isUidNetworkDenied(uid: Int): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return try {
            val method = ConnectivityManager::class.java.getMethod(
                "getUidFirewallRule",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            val rule = method.invoke(cm, ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1, uid) as? Int
            rule == ConnectivityManager.FIREWALL_RULE_DENY
        } catch (_: Throwable) {
            false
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
                Log.w(TAG, "Permission update failed for $packageName ($perm -> $grant)", t)
            }
        }
    }

    private fun applyNotificationsEnabled(packageName: String, uid: Int, enabled: Boolean) {
        try {
            NotificationManager.getService()
                .setNotificationsEnabledForPackage(packageName, uid, enabled)
        } catch (t: Throwable) {
            Log.w(TAG, "setNotificationsEnabledForPackage failed for $packageName", t)
        }
    }

    private fun areNotificationsAllowed(packageName: String, uid: Int): Boolean {
        return try {
            NotificationManager.getService()
                .areNotificationsEnabledForPackage(packageName, uid)
        } catch (_: Throwable) {
            pm.checkPermission("android.permission.POST_NOTIFICATIONS", packageName) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    private fun declaredPermissions(packageName: String): Set<String> {
        return try {
            val info = pm.getPackageInfo(
                packageName,
                PackageManager.GET_PERMISSIONS or PackageManager.MATCH_DISABLED_COMPONENTS,
            )
            info.requestedPermissions?.toSet().orEmpty()
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private fun resolveUid(packageName: String): Int? {
        return try {
            pm.getApplicationInfo(
                packageName,
                PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES,
            ).uid
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private const val TAG = "RamsAppStoreReach"
    }
}
