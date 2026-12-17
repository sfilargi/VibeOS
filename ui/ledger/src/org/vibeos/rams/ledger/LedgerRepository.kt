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
import android.provider.CallLog
import android.telecom.TelecomManager
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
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
        }.onFailure { err ->
            Log.w(TAG, "Failed to notify LedgerCountProvider observers", err)
        }
    },
    initialLoadOnInit: Boolean = true,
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

    private val _snapshot: MutableStateFlow<LedgerSnapshot>
    val snapshot: StateFlow<LedgerSnapshot>

    private val _counts: MutableStateFlow<LedgerCounts>
    val counts: StateFlow<LedgerCounts>

    init {
        val (initialSnapshot, initialCounts) = if (initialLoadOnInit) {
            engine.snapshotWithCounts()
        } else {
            LedgerSnapshot(lockedMode = !initiallyUnlocked) to
                LedgerCounts(lockedMode = !initiallyUnlocked)
        }
        _snapshot = MutableStateFlow(initialSnapshot)
        snapshot = _snapshot.asStateFlow()
        _counts = MutableStateFlow(initialCounts)
        counts = _counts.asStateFlow()
    }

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
     * cached [PendingIntent] or a fallback launch intent.
     */
    fun openInApp(entry: LedgerEntry, hostContext: Context = appContext): Boolean {
        markRead(entry.id)
        return launchEntryApp(entry, hostContext)
    }

    /**
     * Opens the owning app for [entry] without touching SQLite (so UI callers can run [markRead]
     * on a background dispatcher first).
     */
    fun launchEntryApp(entry: LedgerEntry, hostContext: Context = appContext): Boolean {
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

        val launchIntent = resolveFallbackLaunchIntent(entry, hostContext) ?: return false
        return runCatching {
            hostContext.startActivity(launchIntent)
            true
        }.onFailure { err ->
            Log.w(TAG, "Launch intent failed for ${entry.packageName}", err)
        }.getOrDefault(false)
    }

    internal fun resolveFallbackLaunchIntent(
        entry: LedgerEntry,
        hostContext: Context = appContext,
    ): Intent? {
        val pm = hostContext.packageManager
        pm.getLaunchIntentForPackage(entry.packageName)?.let {
            return it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (entry.packageName in TELECOM_SYSTEM_PACKAGES) {
            val callLogIntent = Intent(Intent.ACTION_VIEW)
                .setType(CallLog.Calls.CONTENT_TYPE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (callLogIntent.resolveActivity(pm) != null) {
                return callLogIntent
            }
            val defaultDialer = runCatching {
                hostContext.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
            }.onFailure { err ->
                Log.w(TAG, "Failed to query defaultDialerPackage", err)
            }.getOrNull()
            if (!defaultDialer.isNullOrBlank()) {
                pm.getLaunchIntentForPackage(defaultDialer)?.let {
                    return it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            pm.getLaunchIntentForPackage(DEFAULT_PHONE_PACKAGE)?.let {
                return it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return null
    }

    fun refreshFromStore() {
        if (!engine.isUnlocked && isContextUserUnlocked(appContext)) {
            engine.onUserUnlocked()
        }
        publishState()
    }

    private fun publishState() {
        val (nextSnapshot, nextCounts) = engine.snapshotWithCounts()
        _snapshot.value = nextSnapshot
        val countsChanged = _counts.value != nextCounts
        _counts.value = nextCounts
        if (countsChanged) {
            notifyCountsChanged()
        }
    }

    companion object {
        private const val TAG = "LedgerRepository"
        private const val DEFAULT_PHONE_PACKAGE = "org.vibeos.phone"
        private val TELECOM_SYSTEM_PACKAGES = setOf(
            "com.android.server.telecom",
            "com.android.phone",
        )

        private val initIoExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "LedgerRepositoryInit").apply { isDaemon = true }
        }

        @Volatile
        private var instance: LedgerRepository? = null

        fun getInstance(context: Context): LedgerRepository {
            val existing = instance
            if (existing != null) return existing
            return synchronized(this) {
                instance ?: run {
                    val appCtx = context.applicationContext ?: context
                    val unlocked = isContextUserUnlocked(appCtx)
                    val repo = LedgerRepository(
                        appContext = appCtx,
                        initiallyUnlocked = unlocked,
                        backingStoreFactory = {
                            SqliteLedgerBackingStore(appCtx)
                        },
                        initialLoadOnInit = false,
                    )
                    instance = repo
                    if (unlocked) {
                        initIoExecutor.execute {
                            runCatching { repo.refreshFromStore() }
                                .onFailure { err -> Log.w(TAG, "Initial Ledger load failed", err) }
                        }
                    }
                    repo
                }
            }
        }

        internal fun getInstanceIfCreated(): LedgerRepository? = instance

        /** Visible for Robolectric tests to inject an isolated repository instance. */
        fun setInstanceForTesting(repo: LedgerRepository?) {
            synchronized(this) {
                instance = repo
            }
        }

        internal fun isContextUserUnlocked(context: Context): Boolean {
            val um = context.getSystemService(UserManager::class.java)
            if (um == null) {
                Log.w(TAG, "UserManager unavailable; failing closed as locked")
                return false
            }
            return runCatching { um.isUserUnlocked }
                .onFailure { err -> Log.w(TAG, "UserManager.isUserUnlocked failed; failing closed", err) }
                .getOrDefault(false)
        }
    }
}
