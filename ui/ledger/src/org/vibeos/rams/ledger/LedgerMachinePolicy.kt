/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import android.app.INotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.ServiceManager
import android.util.Log

/**
 * Controls whether a machine entry's source may write to the Ledger.
 * People entries never expose this toggle ("People always may: the Ledger never filters a person.").
 */
interface LedgerMachinePolicyController {
    /** Returns whether [entry]'s machine source is currently allowed to write to the Ledger. */
    fun areEntriesEnabled(entry: LedgerEntry): Boolean

    /** Enables or disables Ledger entries for [entry]'s machine source. Returns the applied state. */
    fun setEntriesEnabled(entry: LedgerEntry, enabled: Boolean): Boolean
}

/**
 * Production controller bridging machine toggles to:
 *  - [LedgerStateEngine.setSenderMuted] for automated SMS/Mail senders (`MachineControlScope.PER_SENDER`)
 *    so muting "Parcel service" in Messages never blocks human messages from Messages.
 *  - `INotificationManager.setNotificationsEnabledForPackage(pkg, uid, enabled)` for standalone
 *    machine apps (`MachineControlScope.PER_PACKAGE`), authorised by `RamsLauncher`'s platform-signed
 *    `android.permission.STATUS_BAR_SERVICE` permission.
 */
class SystemLedgerMachinePolicyController(
    private val context: Context,
    private val engine: LedgerStateEngine,
    private val notificationManagerProvider: () -> INotificationManager? = { defaultNotificationManager() },
) : LedgerMachinePolicyController {

    override fun areEntriesEnabled(entry: LedgerEntry): Boolean {
        if (entry.bucket != LedgerBucket.MACHINES) return true
        if (entry.machineControlScope == MachineControlScope.PER_SENDER && entry.senderKey != null) {
            return !engine.isSenderMuted(entry.senderKey)
        }
        val uid = resolveUid(entry) ?: return true
        val nm = notificationManagerProvider()
        if (nm == null) {
            Log.w(TAG, "INotificationManager unavailable while reading state for ${entry.packageName}")
            return true
        }
        return runCatching {
            nm.areNotificationsEnabledForPackage(entry.packageName, uid)
        }.onFailure { err ->
            Log.e(TAG, "areNotificationsEnabledForPackage failed for ${entry.packageName} (uid=$uid)", err)
        }.getOrDefault(true)
    }

    override fun setEntriesEnabled(entry: LedgerEntry, enabled: Boolean): Boolean {
        if (entry.bucket != LedgerBucket.MACHINES) return true
        if (entry.machineControlScope == MachineControlScope.PER_SENDER && entry.senderKey != null) {
            engine.setSenderMuted(entry.senderKey, muted = !enabled)
            return enabled
        }
        val uid = resolveUid(entry)
        if (uid == null) {
            Log.e(
                TAG,
                "Cannot set notifications enabled=$enabled for ${entry.packageName}: UID lookup failed",
            )
            return true
        }
        val nm = notificationManagerProvider()
        if (nm == null) {
            Log.e(
                TAG,
                "Cannot set notifications enabled=$enabled for ${entry.packageName}: INotificationManager unavailable",
            )
            return true
        }
        return runCatching {
            nm.setNotificationsEnabledForPackage(entry.packageName, uid, enabled)
            nm.areNotificationsEnabledForPackage(entry.packageName, uid)
        }.onFailure { err ->
            Log.e(TAG, "setNotificationsEnabledForPackage($enabled) failed for ${entry.packageName} (uid=$uid)", err)
        }.getOrElse {
            runCatching {
                nm.areNotificationsEnabledForPackage(entry.packageName, uid)
            }.onFailure { readErr ->
                Log.e(TAG, "areNotificationsEnabledForPackage read-back failed for ${entry.packageName} (uid=$uid)", readErr)
            }.getOrDefault(true)
        }
    }

    private fun resolveUid(entry: LedgerEntry): Int? {
        if (entry.uid >= 0) return entry.uid
        return runCatching {
            context.packageManager.getApplicationInfo(entry.packageName, PackageManager.ApplicationInfoFlags.of(0)).uid
        }.onFailure { err ->
            Log.e(TAG, "Failed to resolve UID for ${entry.packageName}", err)
        }.getOrNull()
    }

    companion object {
        private const val TAG = "LedgerMachinePolicy"

        private fun defaultNotificationManager(): INotificationManager? =
            runCatching {
                val binder = ServiceManager.getService(Context.NOTIFICATION_SERVICE)
                if (binder == null) {
                    Log.e(TAG, "ServiceManager returned null binder for ${Context.NOTIFICATION_SERVICE}")
                    null
                } else {
                    INotificationManager.Stub.asInterface(binder)
                }
            }.onFailure { err ->
                Log.e(TAG, "Failed to obtain INotificationManager binder", err)
            }.getOrNull()
    }
}
