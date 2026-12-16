/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.UserManager
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-scoped Ledger coordinator inside `RamsLauncher`.
 *
 * Bridges [LedgerNotificationService], [LedgerStateEngine] (CE SQLite / BFU RAM),
 * [LedgerMachinePolicyController], [LedgerCountProvider] notifications, and [LedgerSheet] UI.
 */
class LedgerRepository(
    private val appContext: Context,
    initiallyUnlocked: Boolean,
    backingStoreFactory: () -> LedgerBackingStore,
    policyControllerFactory: (LedgerStateEngine) -> LedgerMachinePolicyController = { engine ->
        SystemLedgerMachinePolicyController(appContext, engine)
    },
    private val notifyCountsChanged: () -> Unit = {
        runCatching {
            appContext.contentResolver.notifyChange(LedgerContract.COUNTS_URI, null)
        }
    },
) {
    @Volatile
    private var cancelCallback: ((String) -> Unit)? = null

    private val pendingIntents = ConcurrentHashMap<String, PendingIntent>()

    val engine: LedgerStateEngine = LedgerStateEngine(
        initiallyUnlocked = initiallyUnlocked,
        backingStoreFactory = backingStoreFactory,
        onCancelSystemNotification = { key ->
            pendingIntents.remove(key)
            cancelCallback?.invoke(key)
        },
    )

    val machinePolicy: LedgerMachinePolicyController = policyControllerFactory(engine)

    private val _snapshot = MutableStateFlow(engine.snapshot())
    val snapshot: StateFlow<LedgerSnapshot> = _snapshot.asStateFlow()

    private val _counts = MutableStateFlow(engine.counts())
    val counts: StateFlow<LedgerCounts> = _counts.asStateFlow()

    fun attachCancelCallback(callback: ((String) -> Unit)?) {
        cancelCallback = callback
    }

    fun onUserUnlocked() {
        engine.onUserUnlocked()
        publishState()
    }

    fun syncActiveNotifications(
        signals: List<NotificationSignal>,
        intentsByKey: Map<String, PendingIntent?> = emptyMap(),
    ) {
        intentsByKey.forEach { (key, intent) ->
            if (intent != null) pendingIntents[key] = intent else pendingIntents.remove(key)
        }
        engine.syncActiveNotifications(signals)
        publishState()
    }

    fun onNotificationPosted(signal: NotificationSignal, contentIntent: PendingIntent? = null) {
        if (contentIntent != null) {
            pendingIntents[signal.key] = contentIntent
        }
        if (engine.onNotificationPosted(signal)) {
            publishState()
        }
    }

    fun onNotificationRemoved(notificationKey: String) {
        pendingIntents.remove(notificationKey)
        if (engine.onNotificationRemoved(notificationKey)) {
            publishState()
        }
    }

    /** Marks the entry read (clears `new` light) without removing it from the Ledger. */
    fun markRead(entryId: Long) {
        if (engine.markRead(entryId)) {
            publishState()
        }
    }

    /** Removes one entry from the Ledger and cancels its active system notification. */
    fun markDone(entryId: Long) {
        if (engine.markDone(entryId)) {
            publishState()
        }
    }

    /** Removes every waiting entry from the Ledger and cancels active system notifications. */
    fun markAllDone() {
        if (engine.markAllDone()) {
            publishState()
        }
    }

    /** Purges any entries belonging to Android user [userId] without cancelling system notifications. */
    fun purgeUserEntries(userId: Int): Boolean {
        val removedKeys = engine.purgeUserEntries(userId)
        if (removedKeys.isEmpty()) return false
        for (key in removedKeys) {
            pendingIntents.remove(key)
        }
        publishState()
        return true
    }

    fun areMachineEntriesEnabled(entry: LedgerEntry): Boolean =
        machinePolicy.areEntriesEnabled(entry)

    fun setMachineEntriesEnabled(entry: LedgerEntry, enabled: Boolean): Boolean =
        machinePolicy.setEntriesEnabled(entry, enabled)

    /**
     * Marks [entry] read (without removing it) and opens the owning app via the notification's
     * cached [PendingIntent] or the package's launch intent.
     */
    fun openInApp(entry: LedgerEntry, hostContext: Context = appContext): Boolean {
        markRead(entry.id)
        val pi = pendingIntents[entry.notificationKey]
        if (pi != null) {
            val sent = runCatching {
                val options = ActivityOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                    )
                }.toBundle()
                pi.send(hostContext, 0, null, null, null, null, options)
                true
            }.onFailure { err ->
                Log.w(TAG, "PendingIntent failed for ${entry.packageName}, falling back to launch intent", err)
            }.getOrDefault(false)
            if (sent) return true
        }

        val launchIntent = hostContext.packageManager.getLaunchIntentForPackage(entry.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return false
        return runCatching {
            hostContext.startActivity(launchIntent)
            true
        }.onFailure { err ->
            Log.w(TAG, "Launch intent failed for ${entry.packageName}", err)
        }.getOrDefault(false)
    }

    fun refreshFromStore() {
        if (!engine.isUnlocked && isContextUserUnlocked(appContext)) {
            engine.onUserUnlocked()
        }
        publishState()
    }

    private fun publishState() {
        val nextSnapshot = engine.snapshot()
        val nextCounts = engine.counts()
        _snapshot.value = nextSnapshot
        val countsChanged = _counts.value != nextCounts
        _counts.value = nextCounts
        if (countsChanged) {
            notifyCountsChanged()
        }
    }

    companion object {
        private const val TAG = "LedgerRepository"

        @Volatile
        private var instance: LedgerRepository? = null

        fun getInstance(context: Context): LedgerRepository {
            val existing = instance
            if (existing != null) return existing
            return synchronized(this) {
                instance ?: run {
                    val appCtx = context.applicationContext ?: context
                    val unlocked = isContextUserUnlocked(appCtx)
                    LedgerRepository(
                        appContext = appCtx,
                        initiallyUnlocked = unlocked,
                        backingStoreFactory = {
                            SqliteLedgerBackingStore(appCtx)
                        },
                    ).also { instance = it }
                }
            }
        }

        /** Visible for Robolectric tests to inject an isolated repository instance. */
        fun setInstanceForTesting(repo: LedgerRepository?) {
            synchronized(this) {
                instance = repo
            }
        }

        internal fun isContextUserUnlocked(context: Context): Boolean {
            val um = context.getSystemService(UserManager::class.java)
            return um?.isUserUnlocked ?: true
        }
    }
}
