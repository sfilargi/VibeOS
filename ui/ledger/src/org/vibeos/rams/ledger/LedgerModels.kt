/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

/**
 * The two strict parts of the Ledger.
 * A machine never sits among people. The labels say "From" because "People" is an app's name.
 */
enum class LedgerBucket(val sectionTitle: String, val storageCode: String) {
    PEOPLE("From people", "people"),
    MACHINES("From machines", "machines");

    companion object {
        fun fromStorageCode(code: String?): LedgerBucket =
            if (code == PEOPLE.storageCode) PEOPLE else MACHINES
    }
}

/**
 * How a machine entry's "Ledger entries" toggle acts:
 *  - [PER_SENDER]: automated SMS/Mail arriving inside a communication app (`Messages` / `Mail`);
 *    muting mutes only that automated sender without blocking human messages from the app.
 *  - [PER_PACKAGE]: standalone machine app (`Calendar`, delivery/banking/system apps);
 *    toggling calls `INotificationManager.setNotificationsEnabledForPackage(pkg, uid, enabled)`.
 */
enum class MachineControlScope {
    PER_SENDER,
    PER_PACKAGE,
}

/**
 * A single persisted or in-memory Ledger entry.
 *
 * Each entry stays until the person taps `Done` or `All done`. Opening an entry or following
 * "In <App>" clears [isNew] without removing it.
 */
data class LedgerEntry(
    val id: Long = 0L,
    val notificationKey: String,
    val bucket: LedgerBucket,
    val from: String,
    /** Where the item is kept beside the name (e.g. "Phone", "Mail", "Messages"), or null when
     *  the app writes about itself (e.g. "Calendar"). */
    val keptIn: String?,
    /** Full app name used for "In <app>" and "Done takes it out of the Ledger. <app> keeps it." */
    val targetAppName: String?,
    /** Optional explicit subtitle for the "In <App>" PageRow. */
    val targetSubtitle: String? = null,
    val text: String,
    val postedAtMillis: Long,
    val isNew: Boolean = true,
    val isAutomated: Boolean = (bucket == LedgerBucket.MACHINES),
    val packageName: String,
    val uid: Int = -1,
    /** Non-null when [machineControlScope] is [MachineControlScope.PER_SENDER]. */
    val senderKey: String? = null,
    val machineControlScope: MachineControlScope = MachineControlScope.PER_PACKAGE,
)

/**
 * Aggregate waiting counts exposed to Lock screen and Ledger footer.
 * Never carries sender names or message bodies.
 */
data class LedgerCounts(
    val peopleCount: Int = 0,
    val machineCount: Int = 0,
    val newCount: Int = 0,
    val lockedMode: Boolean = false,
) {
    val totalCount: Int get() = peopleCount + machineCount

    /**
     * Exact British-English sentence shown on the Lock face (`LockMockup`, `LockScreen.kt:176-184`).
     */
    fun toLockSentence(): String {
        val peoplePart = "$peopleCount from people"
        val machinesPart = "$machineCount from machines"
        return when {
            peopleCount <= 0 && machineCount <= 0 -> "Nothing is waiting in the Ledger."
            machineCount <= 0 -> "$peoplePart in the Ledger."
            peopleCount <= 0 -> "$machinesPart in the Ledger."
            else -> "$peoplePart and $machinesPart in the Ledger."
        }
    }
}

/**
 * Complete read-only snapshot rendered by `LedgerSheet`.
 */
data class LedgerSnapshot(
    val people: List<LedgerEntry> = emptyList(),
    val machines: List<LedgerEntry> = emptyList(),
    val lockedMode: Boolean = false,
) {
    val isEmpty: Boolean get() = people.isEmpty() && machines.isEmpty()
    val newCount: Int get() = people.count { it.isNew } + machines.count { it.isNew }
    val counts: LedgerCounts
        get() = LedgerCounts(
            peopleCount = people.size,
            machineCount = machines.size,
            newCount = newCount,
            lockedMode = lockedMode,
        )
}

/**
 * Pure-JVM representation of an incoming Android `StatusBarNotification` so [LedgerClassifier]
 * runs identically in production Android and host JVM unit tests.
 */
data class NotificationSignal(
    val key: String,
    val packageName: String,
    val uid: Int,
    val appLabel: String,
    val postedAtMillis: Long,
    val title: String?,
    val text: String?,
    val bigText: String? = null,
    val category: String? = null,
    val isOngoing: Boolean = false,
    val isForegroundService: Boolean = false,
    val isGroupSummary: Boolean = false,
    val isNoClear: Boolean = false,
    val hasMessagingStyle: Boolean = false,
    val hasMediaStyle: Boolean = false,
    val hasCallStyle: Boolean = false,
    val hasFullScreenIntent: Boolean = false,
    val extraAutomated: Boolean? = null,
    val extraSenderKey: String? = null,
    val extraKeptApp: String? = null,
    val extraKeptSubtitle: String? = null,
    val senderIsBot: Boolean = false,
    val channelId: String? = null,
    val tag: String? = null,
    val isPrivateProfile: Boolean = false,
    val isDialerRole: Boolean = false,
    val isSmsRole: Boolean = false,
)
