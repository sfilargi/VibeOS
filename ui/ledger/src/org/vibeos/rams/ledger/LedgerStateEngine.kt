/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

/**
 * Persistence contract for CE SQLite storage once the user has unlocked FBE credential storage.
 * Decoupled from Android SQLite so pure-JVM unit tests can verify every state transition and
 * assert zero CE storage access during Direct Boot.
 */
interface LedgerBackingStore {
    /** Inserts or updates an entry by [LedgerEntry.notificationKey]; returns the stored row ID. */
    fun upsertEntry(entry: LedgerEntry): Long

    /** Returns all active (non-done) entries ordered newest first (`postedAtMillis DESC, id DESC`). */
    fun listEntries(): List<LedgerEntry>

    /** Marks the given entry read (`isNew = false`) without removing it. */
    fun markRead(entryId: Long): Boolean

    /** Marks the given entry read by notification key without removing it. */
    fun markReadByKey(notificationKey: String): Boolean

    /** Removes a single entry when the user taps Done; returns its notificationKey if found. */
    fun removeEntry(entryId: Long): String?

    /** Removes all active entries when the user taps All done; returns their notificationKeys. */
    fun removeAllEntries(): List<String>

    /**
     * Removes all persisted entries belonging to Android user [userId] (e.g. a Private Space
     * profile); returns their notificationKeys.
     */
    fun removeEntriesForUser(userId: Int): List<String> = emptyList()

    /** Returns true when an automated multi-sender key (e.g. automated SMS/Mail sender) is muted. */
    fun isSenderMuted(senderKey: String): Boolean

    /** Persists a per-sender mute choice for an automated SMS/Mail sender. */
    fun setSenderMuted(senderKey: String, muted: Boolean)
}

/**
 * Core Direct-Boot-safe retention state machine for the RamsOS Ledger (pure JVM, zero Android deps).
 *
 * Contract:
 *  - While locked (Direct Boot / BFU, `unlocked == false`): never invokes [backingStoreFactory].
 *    Tracks ONLY `notificationKey -> LedgerBucket` counts in RAM and exposes zero sender/body
 *    entries in [snapshot] (returning [LedgerSnapshot.lockedMode] = true).
 *  - Once unlocked (AFU, `unlocked == true`): lazily initializes CE SQLite via
 *    [backingStoreFactory], flushes any BFU arrivals into CE storage, and keeps every entry until
 *    [markDone] or [markAllDone] is called.
 *  - System notification removal ([onNotificationRemoved]) after unlock NEVER removes a persisted
 *    entry ("Each entry waits here until you say Done.").
 *  - Opening an entry ([markRead]) clears `isNew` (extinguishing its orange lamp and decrementing
 *    "N new") without removing the entry.
 */
class LedgerStateEngine(
    initiallyUnlocked: Boolean,
    private val backingStoreFactory: () -> LedgerBackingStore,
    private val onCancelSystemNotification: (String) -> Unit = {},
) {
    private val lock = Any()
    private var unlocked: Boolean = initiallyUnlocked
    private var backingStore: LedgerBackingStore? = null

    // Direct Boot (BFU) RAM-only state: strictly cleared on unlock.
    private val lockedBuckets = LinkedHashMap<String, LedgerBucket>()
    private val pendingLockedSignals = LinkedHashMap<String, NotificationSignal>()

    val isUnlocked: Boolean
        get() = synchronized(lock) { unlocked }

    private fun requireStoreLocked(): LedgerBackingStore {
        check(unlocked) { "CE LedgerBackingStore must never be accessed before FBE unlock" }
        return backingStore ?: backingStoreFactory().also { backingStore = it }
    }

    /**
     * Transitions from BFU RAM-only mode to unlocked CE SQLite mode, flushing any notifications
     * that arrived before unlock into CE storage. Idempotent if already unlocked.
     */
    fun onUserUnlocked(): LedgerSnapshot {
        val suppressedKeys = ArrayList<String>()
        val snap = synchronized(lock) {
            if (!unlocked) {
                unlocked = true
                val store = requireStoreLocked()
                val pending = pendingLockedSignals.values.toList()
                lockedBuckets.clear()
                pendingLockedSignals.clear()
                for (signal in pending) {
                    ingestUnlockedLocked(store, signal, suppressedKeys)
                }
            }
            snapshotLocked()
        }
        for (key in suppressedKeys) {
            onCancelSystemNotification(key)
        }
        return snap
    }

    /**
     * Synchronizes the current list of active system notifications (e.g. on listener connect).
     * Never removes previously persisted CE entries that are no longer in the system shade.
     */
    fun syncActiveNotifications(signals: List<NotificationSignal>): LedgerSnapshot {
        val suppressedKeys = ArrayList<String>()
        val snap = synchronized(lock) {
            if (!unlocked) {
                lockedBuckets.clear()
                pendingLockedSignals.clear()
                for (signal in signals) {
                    val bucket = LedgerClassifier.classifyBucket(signal) ?: continue
                    lockedBuckets[signal.key] = bucket
                    pendingLockedSignals[signal.key] = signal
                }
                return@synchronized snapshotLocked()
            }

            val store = requireStoreLocked()
            for (signal in signals) {
                ingestUnlockedLocked(store, signal, suppressedKeys)
            }
            snapshotLocked()
        }
        for (key in suppressedKeys) {
            onCancelSystemNotification(key)
        }
        return snap
    }

    /** Handles an incoming notification. Returns true if state/counts changed. */
    fun onNotificationPosted(signal: NotificationSignal): Boolean {
        val suppressedKeys = ArrayList<String>(1)
        val changed = synchronized(lock) {
            if (!unlocked) {
                val bucket = LedgerClassifier.classifyBucket(signal) ?: return@synchronized false
                lockedBuckets[signal.key] = bucket
                pendingLockedSignals[signal.key] = signal
                return@synchronized true
            }
            val store = requireStoreLocked()
            ingestUnlockedLocked(store, signal, suppressedKeys)
        }
        for (key in suppressedKeys) {
            onCancelSystemNotification(key)
        }
        return changed
    }

    /**
     * Handles a notification removed by the system or posting app.
     *  - In BFU RAM-only mode: removes from active RAM count map.
     *  - In unlocked CE mode: intentionally keeps the persisted Ledger row until `Done`!
     */
    fun onNotificationRemoved(notificationKey: String): Boolean = synchronized(lock) {
        if (!unlocked) {
            pendingLockedSignals.remove(notificationKey)
            return lockedBuckets.remove(notificationKey) != null
        }
        false
    }

    /** Marks an entry read (extinguishes the orange `new` lamp) without removing it. */
    fun markRead(entryId: Long): Boolean = synchronized(lock) {
        if (!unlocked) return false
        requireStoreLocked().markRead(entryId)
    }

    /** Marks an entry read by notification key without removing it. */
    fun markReadByKey(notificationKey: String): Boolean = synchronized(lock) {
        if (!unlocked) return false
        requireStoreLocked().markReadByKey(notificationKey)
    }

    /** Removes a single entry when the user taps `Done` and cancels its system notification. */
    fun markDone(entryId: Long): Boolean {
        val removedKey = synchronized(lock) {
            if (!unlocked) return false
            requireStoreLocked().removeEntry(entryId)
        } ?: return false
        onCancelSystemNotification(removedKey)
        return true
    }

    /** Removes all waiting entries when the user taps `All done` and cancels active notifications. */
    fun markAllDone(): Boolean {
        val removedKeys = synchronized(lock) {
            if (!unlocked) return false
            requireStoreLocked().removeAllEntries()
        }
        if (removedKeys.isEmpty()) return false
        for (key in removedKeys) {
            onCancelSystemNotification(key)
        }
        return true
    }

    /**
     * Purges any RAM or persisted entries belonging to Android user [userId] (used to ensure
     * Private Space notifications never linger in user 0's Ledger). Returns removed keys.
     */
    fun purgeUserEntries(userId: Int): List<String> = synchronized(lock) {
        if (userId < 0) return emptyList()
        if (!unlocked) {
            val removed = ArrayList<String>()
            val iter = pendingLockedSignals.entries.iterator()
            while (iter.hasNext()) {
                val (key, signal) = iter.next()
                if (signal.uid >= 0 && signal.uid / PER_USER_RANGE == userId) {
                    iter.remove()
                    lockedBuckets.remove(key)
                    removed.add(key)
                }
            }
            return removed
        }
        requireStoreLocked().removeEntriesForUser(userId)
    }

    /** Returns true if a per-sender automated machine entry is currently muted. */
    fun isSenderMuted(senderKey: String): Boolean = synchronized(lock) {
        if (!unlocked) return false
        requireStoreLocked().isSenderMuted(senderKey)
    }

    /** Updates per-sender mute state for automated SMS/Mail machine senders. */
    fun setSenderMuted(senderKey: String, muted: Boolean) = synchronized(lock) {
        if (!unlocked) return
        requireStoreLocked().setSenderMuted(senderKey, muted)
    }

    /** Returns current aggregate counts (safe to call in both BFU Direct Boot and unlocked modes). */
    fun counts(): LedgerCounts = synchronized(lock) {
        if (!unlocked) {
            return lockedCountsLocked()
        }
        snapshotLocked().counts
    }

    /** Returns current UI snapshot (empty entries + `lockedMode = true` while in BFU). */
    fun snapshot(): LedgerSnapshot = synchronized(lock) {
        snapshotLocked()
    }

    /**
     * Returns both the current [LedgerSnapshot] and [LedgerCounts] in a single store read
     * (preserving RAM-only counts while locked in Direct Boot mode).
     */
    fun snapshotWithCounts(): Pair<LedgerSnapshot, LedgerCounts> = synchronized(lock) {
        if (!unlocked) {
            val snap = LedgerSnapshot(
                people = emptyList(),
                machines = emptyList(),
                lockedMode = true,
            )
            snap to lockedCountsLocked()
        } else {
            val snap = snapshotLocked()
            snap to snap.counts
        }
    }

    private fun lockedCountsLocked(): LedgerCounts {
        var people = 0
        var machines = 0
        for (bucket in lockedBuckets.values) {
            if (bucket == LedgerBucket.PEOPLE) people++ else machines++
        }
        return LedgerCounts(
            peopleCount = people,
            machineCount = machines,
            newCount = people + machines,
            lockedMode = true,
        )
    }

    private fun ingestUnlockedLocked(
        store: LedgerBackingStore,
        signal: NotificationSignal,
        suppressedKeys: MutableList<String>,
    ): Boolean {
        val entry = LedgerClassifier.classify(signal) ?: return false
        if (entry.bucket == LedgerBucket.MACHINES &&
            entry.machineControlScope == MachineControlScope.PER_SENDER &&
            entry.senderKey != null &&
            store.isSenderMuted(entry.senderKey)
        ) {
            suppressedKeys.add(signal.key)
            return false
        }
        store.upsertEntry(entry)
        return true
    }

    private fun snapshotLocked(): LedgerSnapshot {
        if (!unlocked) {
            return LedgerSnapshot(
                people = emptyList(),
                machines = emptyList(),
                lockedMode = true,
            )
        }
        val all = requireStoreLocked().listEntries()
        val people = all.filter { it.bucket == LedgerBucket.PEOPLE }
        val machines = all.filter { it.bucket == LedgerBucket.MACHINES }
        return LedgerSnapshot(
            people = people,
            machines = machines,
            lockedMode = false,
        )
    }

    companion object {
        const val PER_USER_RANGE = 100_000
    }
}
