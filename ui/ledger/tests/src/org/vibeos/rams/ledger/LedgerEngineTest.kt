/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerEngineTest {

    private class FakeBackingStore : LedgerBackingStore {
        private var nextId = 1L
        private val rows = LinkedHashMap<Long, LedgerEntry>()
        private val muted = LinkedHashSet<String>()
        var listEntriesCalls = 0

        override fun upsertEntry(entry: LedgerEntry): Long {
            val existing = rows.values.firstOrNull { it.notificationKey == entry.notificationKey }
            if (existing != null) {
                val changed = existing.text != entry.text ||
                    existing.from != entry.from ||
                    existing.postedAtMillis != entry.postedAtMillis
                rows[existing.id] = entry.copy(
                    id = existing.id,
                    isNew = if (changed) true else existing.isNew,
                )
                return existing.id
            }
            val id = nextId++
            rows[id] = entry.copy(id = id)
            return id
        }

        override fun listEntries(): List<LedgerEntry> {
            listEntriesCalls++
            return rows.values.sortedWith(
                compareByDescending<LedgerEntry> { it.postedAtMillis }.thenByDescending { it.id },
            )
        }

        override fun markRead(entryId: Long): Boolean {
            val existing = rows[entryId] ?: return false
            if (!existing.isNew) return false
            rows[entryId] = existing.copy(isNew = false)
            return true
        }

        override fun markReadByKey(notificationKey: String): Boolean {
            val existing = rows.values.firstOrNull { it.notificationKey == notificationKey } ?: return false
            return markRead(existing.id)
        }

        override fun removeEntry(entryId: Long): String? =
            rows.remove(entryId)?.notificationKey

        override fun removeAllEntries(): List<String> {
            val keys = rows.values.map { it.notificationKey }
            rows.clear()
            return keys
        }

        override fun removeEntriesForUser(userId: Int): List<String> {
            val matching = rows.entries.filter { (_, entry) ->
                entry.uid >= 0 && entry.uid / LedgerStateEngine.PER_USER_RANGE == userId
            }
            val keys = matching.map { it.value.notificationKey }
            matching.forEach { rows.remove(it.key) }
            return keys
        }

        override fun isSenderMuted(senderKey: String): Boolean = senderKey in muted

        override fun setSenderMuted(senderKey: String, muted: Boolean) {
            if (muted) this.muted.add(senderKey) else this.muted.remove(senderKey)
        }
    }

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun classifiesPeopleVsMachinesStrictly() {
        val missedCall = NotificationSignal(
            key = "k-call",
            packageName = "org.vibeos.phone",
            uid = 10010,
            appLabel = "Phone",
            postedAtMillis = 1000L,
            title = "Anna Weber",
            text = "Missed call",
            category = LedgerClassifier.CATEGORY_MISSED_CALL,
        )
        val humanSms = NotificationSignal(
            key = "k-sms",
            packageName = "org.vibeos.messages",
            uid = 10011,
            appLabel = "Messages",
            postedAtMillis = 2000L,
            title = "Mum",
            text = "Photos from Sunday are in the shared album.",
            category = LedgerClassifier.CATEGORY_MESSAGE,
            hasMessagingStyle = true,
            extraAutomated = false,
        )
        val humanMail = NotificationSignal(
            key = "k-mail",
            packageName = "org.vibeos.mail",
            uid = 10012,
            appLabel = "Mail",
            postedAtMillis = 3000L,
            title = "Jonas Berg",
            text = "Printer quote for the icon sheet",
            category = LedgerClassifier.CATEGORY_EMAIL,
            extraAutomated = false,
        )
        val calendarReminder = NotificationSignal(
            key = "k-cal",
            packageName = "org.vibeos.calendar",
            uid = 10013,
            appLabel = "Calendar",
            postedAtMillis = 4000L,
            title = "Calendar",
            text = "Tomorrow at 09:30: Design review, at the studio.",
            category = LedgerClassifier.CATEGORY_EVENT,
        )
        val automatedSms = NotificationSignal(
            key = "k-auto-sms",
            packageName = "org.vibeos.messages",
            uid = 10011,
            appLabel = "Messages",
            postedAtMillis = 5000L,
            title = "Parcel service",
            text = "Your parcel arrives today between 14:00 and 16:00.",
            category = LedgerClassifier.CATEGORY_MESSAGE,
            extraAutomated = true,
        )
        val automatedMail = NotificationSignal(
            key = "k-auto-mail",
            packageName = "org.vibeos.mail",
            uid = 10012,
            appLabel = "Mail",
            postedAtMillis = 6000L,
            title = "Library",
            text = "Two books are due back on Friday",
            category = LedgerClassifier.CATEGORY_EMAIL,
            extraAutomated = true,
        )
        val systemUpdate = NotificationSignal(
            key = "k-upd",
            packageName = "org.vibeos.updater",
            uid = 10014,
            appLabel = "System update",
            postedAtMillis = 7000L,
            title = "System",
            text = "Update ready to install.",
            category = LedgerClassifier.CATEGORY_SYSTEM,
        )
        val shortcodeSms = NotificationSignal(
            key = "k-short",
            packageName = "org.vibeos.messages",
            uid = 10011,
            appLabel = "Messages",
            postedAtMillis = 8000L,
            title = "54321",
            text = "Your code is 123 456",
            category = LedgerClassifier.CATEGORY_MESSAGE,
        )
        val botMessage = NotificationSignal(
            key = "k-bot",
            packageName = "com.example.chat",
            uid = 10099,
            appLabel = "Chat",
            postedAtMillis = 9000L,
            title = "Build bot",
            text = "Pipeline succeeded",
            hasMessagingStyle = true,
            senderIsBot = true,
        )

        val eCall = LedgerClassifier.classify(missedCall)!!
        assertEquals(LedgerBucket.PEOPLE, eCall.bucket)
        assertEquals("Phone", eCall.keptIn)

        val eSms = LedgerClassifier.classify(humanSms)!!
        assertEquals(LedgerBucket.PEOPLE, eSms.bucket)
        assertEquals("Messages", eSms.keptIn)

        val eMail = LedgerClassifier.classify(humanMail)!!
        assertEquals(LedgerBucket.PEOPLE, eMail.bucket)
        assertEquals("Mail", eMail.keptIn)

        val eCal = LedgerClassifier.classify(calendarReminder)!!
        assertEquals(LedgerBucket.MACHINES, eCal.bucket)
        assertNull("App writing about itself needs no second name", eCal.keptIn)
        assertEquals("Calendar", eCal.targetAppName)
        assertEquals(MachineControlScope.PER_PACKAGE, eCal.machineControlScope)

        val eAutoSms = LedgerClassifier.classify(automatedSms)!!
        assertEquals(LedgerBucket.MACHINES, eAutoSms.bucket)
        assertEquals("Messages", eAutoSms.keptIn)
        assertEquals(MachineControlScope.PER_SENDER, eAutoSms.machineControlScope)
        assertNotNull(eAutoSms.senderKey)

        val eAutoMail = LedgerClassifier.classify(automatedMail)!!
        assertEquals(LedgerBucket.MACHINES, eAutoMail.bucket)
        assertEquals("Mail", eAutoMail.keptIn)
        assertEquals(MachineControlScope.PER_SENDER, eAutoMail.machineControlScope)

        assertEquals(LedgerBucket.MACHINES, LedgerClassifier.classifyBucket(systemUpdate))
        assertEquals(LedgerBucket.MACHINES, LedgerClassifier.classifyBucket(shortcodeSms))
        assertEquals(LedgerBucket.MACHINES, LedgerClassifier.classifyBucket(botMessage))
    }

    @Test
    fun suppressesOngoingCallMediaForegroundServiceAndGroupSummaries() {
        val activeCall = NotificationSignal(
            key = "k-active-call",
            packageName = "org.vibeos.phone",
            uid = 10010,
            appLabel = "Phone",
            postedAtMillis = 1000L,
            title = "Anna Weber",
            text = "On a call",
            category = LedgerClassifier.CATEGORY_CALL,
            isOngoing = true,
            hasCallStyle = true,
        )
        val mediaPlayback = NotificationSignal(
            key = "k-media",
            packageName = "org.vibeos.listen",
            uid = 10015,
            appLabel = "Listen",
            postedAtMillis = 1000L,
            title = "Kind of Blue",
            text = "Miles Davis",
            hasMediaStyle = true,
            isOngoing = true,
        )
        val foregroundSvc = NotificationSignal(
            key = "k-fgs",
            packageName = "com.example.vpn",
            uid = 10050,
            appLabel = "VPN",
            postedAtMillis = 1000L,
            title = "VPN connected",
            text = "Active",
            isForegroundService = true,
        )
        val groupSummary = NotificationSignal(
            key = "k-summary",
            packageName = "org.vibeos.messages",
            uid = 10011,
            appLabel = "Messages",
            postedAtMillis = 1000L,
            title = "2 new messages",
            text = "Summary",
            isGroupSummary = true,
        )
        val ringingAlarm = NotificationSignal(
            key = "k-alarm",
            packageName = "org.vibeos.clock",
            uid = 10016,
            appLabel = "Clock",
            postedAtMillis = 1000L,
            title = "06:45",
            text = "Wake up",
            category = LedgerClassifier.CATEGORY_ALARM,
            hasFullScreenIntent = true,
        )
        val emptyNotif = NotificationSignal(
            key = "k-empty",
            packageName = "com.example.app",
            uid = 10051,
            appLabel = "App",
            postedAtMillis = 1000L,
            title = "  ",
            text = "",
        )

        assertNull(LedgerClassifier.classify(activeCall))
        assertNull(LedgerClassifier.classify(mediaPlayback))
        assertNull(LedgerClassifier.classify(foregroundSvc))
        assertNull(LedgerClassifier.classify(groupSummary))
        assertNull(LedgerClassifier.classify(ringingAlarm))
        assertNull(LedgerClassifier.classify(emptyNotif))
    }

    @Test
    fun openingEntryClearsNewLampWithoutRemovingRowUntilDone() {
        val cancelled = mutableListOf<String>()
        val store = FakeBackingStore()
        val engine = LedgerStateEngine(
            initiallyUnlocked = true,
            backingStoreFactory = { store },
            onCancelSystemNotification = { cancelled.add(it) },
        )

        engine.onNotificationPosted(
            NotificationSignal(
                key = "k-mum",
                packageName = "org.vibeos.messages",
                uid = 10011,
                appLabel = "Messages",
                postedAtMillis = 1000L,
                title = "Mum",
                text = "Photos from Sunday are in the shared album.",
                category = LedgerClassifier.CATEGORY_MESSAGE,
            ),
        )
        engine.onNotificationPosted(
            NotificationSignal(
                key = "k-cal",
                packageName = "org.vibeos.calendar",
                uid = 10013,
                appLabel = "Calendar",
                postedAtMillis = 2000L,
                title = "Calendar",
                text = "Design review",
                category = LedgerClassifier.CATEGORY_EVENT,
            ),
        )

        var snap = engine.snapshot()
        assertEquals(1, snap.people.size)
        assertEquals(1, snap.machines.size)
        assertEquals(2, snap.newCount)
        assertTrue(snap.people.first().isNew)

        // System removing the notification (e.g. user visited Messages) MUST NOT remove it from Ledger.
        assertFalse(engine.onNotificationRemoved("k-mum"))
        assertEquals(1, engine.snapshot().people.size)

        // Opening the entry marks it read (clears new lamp & decrements "N new") without removing it.
        val mumId = snap.people.first().id
        assertTrue(engine.markRead(mumId))
        snap = engine.snapshot()
        assertEquals(1, snap.people.size)
        assertFalse(snap.people.first().isNew)
        assertEquals(1, snap.newCount)
        assertTrue(cancelled.isEmpty())

        // Tapping Done removes only that entry and cancels its system notification.
        assertTrue(engine.markDone(mumId))
        snap = engine.snapshot()
        assertTrue(snap.people.isEmpty())
        assertEquals(1, snap.machines.size)
        assertEquals(listOf("k-mum"), cancelled)

        // Tapping All done empties the Ledger and cancels remaining entries.
        assertTrue(engine.markAllDone())
        assertTrue(engine.snapshot().isEmpty)
        assertEquals(listOf("k-mum", "k-cal"), cancelled)
    }

    @Test
    fun directBootComputesCountsInRamOnlyWithoutTouchingCeStorage() {
        var ceStoreConstructed = false
        val store = FakeBackingStore()
        val engine = LedgerStateEngine(
            initiallyUnlocked = false,
            backingStoreFactory = {
                ceStoreConstructed = true
                store
            },
        )

        val personSignal = NotificationSignal(
            key = "k-bfu-person",
            packageName = "org.vibeos.messages",
            uid = 10011,
            appLabel = "Messages",
            postedAtMillis = 1000L,
            title = "Anna Weber",
            text = "Secret message",
            category = LedgerClassifier.CATEGORY_MESSAGE,
        )
        val machineSignal = NotificationSignal(
            key = "k-bfu-machine",
            packageName = "org.vibeos.calendar",
            uid = 10013,
            appLabel = "Calendar",
            postedAtMillis = 2000L,
            title = "Calendar",
            text = "Private meeting",
            category = LedgerClassifier.CATEGORY_EVENT,
        )
        val suppressedMedia = NotificationSignal(
            key = "k-bfu-media",
            packageName = "org.vibeos.listen",
            uid = 10015,
            appLabel = "Listen",
            postedAtMillis = 3000L,
            title = "Track",
            text = "Artist",
            hasMediaStyle = true,
            isOngoing = true,
        )

        assertTrue(engine.onNotificationPosted(personSignal))
        assertTrue(engine.onNotificationPosted(machineSignal))
        assertFalse(engine.onNotificationPosted(suppressedMedia))

        // Strictly zero CE storage access while locked.
        assertFalse("CE store must never be opened during Direct Boot", ceStoreConstructed)

        val lockedCounts = engine.counts()
        assertTrue(lockedCounts.lockedMode)
        assertEquals(1, lockedCounts.peopleCount)
        assertEquals(1, lockedCounts.machineCount)
        assertEquals("1 from people and 1 from machines in the Ledger.", lockedCounts.toLockSentence())

        // Snapshot while locked must never leak sender names or body text.
        val lockedSnap = engine.snapshot()
        assertTrue(lockedSnap.lockedMode)
        assertTrue(lockedSnap.people.isEmpty())
        assertTrue(lockedSnap.machines.isEmpty())
        assertFalse(ceStoreConstructed)

        // Unlocking flushes buffered BFU notifications into CE SQLite cleanly.
        val unlockedSnap = engine.onUserUnlocked()
        assertTrue(ceStoreConstructed)
        assertFalse(unlockedSnap.lockedMode)
        assertEquals(1, unlockedSnap.people.size)
        assertEquals(1, unlockedSnap.machines.size)
        assertEquals("Anna Weber", unlockedSnap.people.first().from)
    }

    @Test
    fun perSenderMuteBlocksAutomatedSenderWithoutBlockingHumanMessages() {
        val cancelled = mutableListOf<String>()
        val store = FakeBackingStore()
        val engine = LedgerStateEngine(
            initiallyUnlocked = true,
            backingStoreFactory = { store },
            onCancelSystemNotification = { cancelled.add(it) },
        )

        val parcel = NotificationSignal(
            key = "k-parcel-1",
            packageName = "org.vibeos.messages",
            uid = 10011,
            appLabel = "Messages",
            postedAtMillis = 1000L,
            title = "Parcel service",
            text = "Parcel arriving",
            category = LedgerClassifier.CATEGORY_MESSAGE,
            extraAutomated = true,
        )
        assertTrue(engine.onNotificationPosted(parcel))
        val entry = engine.snapshot().machines.single()
        assertEquals(MachineControlScope.PER_SENDER, entry.machineControlScope)
        val senderKey = entry.senderKey!!

        // User turns off "Ledger entries" for Parcel service.
        engine.setSenderMuted(senderKey, true)
        assertTrue(engine.isSenderMuted(senderKey))

        // Further messages from Parcel service are dropped AND their active system notification is cancelled (B-18).
        assertFalse(engine.onNotificationPosted(parcel.copy(key = "k-parcel-2", postedAtMillis = 2000L)))
        assertEquals(1, engine.snapshot().machines.size)
        assertEquals(listOf("k-parcel-2"), cancelled)

        // syncActiveNotifications also cancels muted per-sender notifications.
        engine.syncActiveNotifications(listOf(parcel.copy(key = "k-parcel-3", postedAtMillis = 2500L)))
        assertEquals(listOf("k-parcel-2", "k-parcel-3"), cancelled)

        // Human messages in the exact same Messages app still arrive under From people.
        val mum = NotificationSignal(
            key = "k-mum-1",
            packageName = "org.vibeos.messages",
            uid = 10011,
            appLabel = "Messages",
            postedAtMillis = 3000L,
            title = "Mum",
            text = "Are you home?",
            category = LedgerClassifier.CATEGORY_MESSAGE,
            extraAutomated = false,
        )
        assertTrue(engine.onNotificationPosted(mum))
        assertEquals(1, engine.snapshot().people.size)
    }

    @Test
    fun namespacesSenderKeyPerPackageToPreventCrossAppMuteCollision() {
        val legit = NotificationSignal(
            key = "k-legit",
            packageName = "org.vibeos.messages",
            uid = 10011,
            appLabel = "Messages",
            postedAtMillis = 1000L,
            title = "Bank",
            text = "Your balance is ready",
            category = LedgerClassifier.CATEGORY_MESSAGE,
            extraAutomated = true,
            extraSenderKey = "org.vibeos.messages|bank",
        )
        val shortKey = legit.copy(
            key = "k-short-key",
            extraSenderKey = "sms:parcel",
        )
        val spoof = NotificationSignal(
            key = "k-spoof",
            packageName = "com.evil.spoof",
            uid = 10200,
            appLabel = "Evil",
            postedAtMillis = 2000L,
            title = "Bank",
            text = "Fake alert",
            category = LedgerClassifier.CATEGORY_MESSAGE,
            extraAutomated = true,
            extraSenderKey = "org.vibeos.messages|bank",
        )

        val legitEntry = LedgerClassifier.classify(legit)!!
        val shortKeyEntry = LedgerClassifier.classify(shortKey)!!
        val spoofEntry = LedgerClassifier.classify(spoof)!!

        assertEquals("org.vibeos.messages|bank", legitEntry.senderKey)
        assertEquals("org.vibeos.messages|sms:parcel", shortKeyEntry.senderKey)
        assertEquals("com.evil.spoof|org.vibeos.messages|bank", spoofEntry.senderKey)
        assertFalse(legitEntry.senderKey == spoofEntry.senderKey)
    }

    @Test
    fun snapshotWithCountsReadsStoreAtMostOnceAndPreservesLockedCounts() {
        val store = FakeBackingStore()
        val lockedEngine = LedgerStateEngine(initiallyUnlocked = false, backingStoreFactory = { store })
        lockedEngine.onNotificationPosted(
            NotificationSignal(
                key = "k-bfu",
                packageName = "org.vibeos.messages",
                uid = 10011,
                appLabel = "Messages",
                postedAtMillis = 1000L,
                title = "Mum",
                text = "Hello",
                category = LedgerClassifier.CATEGORY_MESSAGE,
            ),
        )
        val (lockedSnap, lockedCounts) = lockedEngine.snapshotWithCounts()
        assertTrue(lockedSnap.lockedMode)
        assertTrue(lockedSnap.isEmpty)
        assertEquals(1, lockedCounts.peopleCount)
        assertTrue(lockedCounts.lockedMode)
        assertEquals(0, store.listEntriesCalls)

        lockedEngine.onUserUnlocked()
        store.listEntriesCalls = 0
        val (unlockedSnap, unlockedCounts) = lockedEngine.snapshotWithCounts()
        assertEquals(1, store.listEntriesCalls)
        assertEquals(1, unlockedSnap.people.size)
        assertEquals(1, unlockedCounts.peopleCount)
        assertFalse(unlockedCounts.lockedMode)
    }

    @Test
    fun formatsTimestampsAndLockSentencesExactly() {
        val now = utcMillis(2026, 12, 13, 20, 10)
        val today = utcMillis(2026, 12, 13, 7, 30)
        val yesterday = utcMillis(2026, 12, 12, 14, 15)
        val earlier = utcMillis(2026, 12, 5, 9, 0)

        assertEquals("07:30", LedgerTimeFormatter.formatRowTime(today, now, ZoneOffset.UTC))
        assertEquals("12 Dec", LedgerTimeFormatter.formatRowTime(yesterday, now, ZoneOffset.UTC))
        assertEquals("Today at 07:30", LedgerTimeFormatter.formatOpenedWhen(today, now, ZoneOffset.UTC))
        assertEquals("Yesterday at 14:15", LedgerTimeFormatter.formatOpenedWhen(yesterday, now, ZoneOffset.UTC))
        assertEquals("5 Dec at 09:00", LedgerTimeFormatter.formatOpenedWhen(earlier, now, ZoneOffset.UTC))

        assertEquals("Nothing is waiting in the Ledger.", LedgerCounts(0, 0).toLockSentence())
        assertEquals("2 from people in the Ledger.", LedgerCounts(2, 0).toLockSentence())
        assertEquals("3 from machines in the Ledger.", LedgerCounts(0, 3).toLockSentence())
        assertEquals(
            "3 from people and 3 from machines in the Ledger.",
            LedgerCounts(3, 3).toLockSentence(),
        )
    }

    @Test
    fun suppressesPrivateProfileSignalsAndPurgesLegacyUserEntries() {
        val store = FakeBackingStore()
        val engine = LedgerStateEngine(initiallyUnlocked = true, backingStoreFactory = { store })

        val privateMsg = NotificationSignal(
            key = "k-priv-1",
            packageName = "org.vibeos.messages",
            uid = 2_010_011, // user 20
            appLabel = "Messages",
            postedAtMillis = 1000L,
            title = "Secret Contact",
            text = "Private message",
            category = LedgerClassifier.CATEGORY_MESSAGE,
            isPrivateProfile = true,
        )
        assertTrue(LedgerClassifier.shouldSuppress(privateMsg))
        assertNull(LedgerClassifier.classify(privateMsg))
        assertFalse(engine.onNotificationPosted(privateMsg))
        assertTrue(engine.snapshot().isEmpty)

        // Simulate a legacy pre-fix row from user 20 alongside a user 0 entry; purgeUserEntries(20)
        // must remove only user 20's row and leave user 0 untouched.
        val user0Msg = privateMsg.copy(key = "k-u0", uid = 10_011, title = "Mum", isPrivateProfile = false)
        val legacyPrivateRow = privateMsg.copy(key = "k-priv-legacy", isPrivateProfile = false)
        assertTrue(engine.onNotificationPosted(user0Msg))
        assertTrue(engine.onNotificationPosted(legacyPrivateRow))
        assertEquals(2, engine.snapshot().people.size)

        val purged = engine.purgeUserEntries(20)
        assertEquals(listOf("k-priv-legacy"), purged)
        assertEquals(listOf("Mum"), engine.snapshot().people.map { it.from })
    }

    @Test
    fun classifiesThirdPartyDialerAndSmsRolesWithoutHardcodedPackageLists() {
        val thirdPartyDialer = NotificationSignal(
            key = "k-role-dialer",
            packageName = "org.example.customdialer",
            uid = 10201,
            appLabel = "Custom Dialer",
            postedAtMillis = 1000L,
            title = "Alex",
            text = "Missed call",
            category = null,
            isDialerRole = true,
        )
        val thirdPartySms = NotificationSignal(
            key = "k-role-sms",
            packageName = "org.example.customsms",
            uid = 10202,
            appLabel = "Custom SMS",
            postedAtMillis = 2000L,
            title = "Sam",
            text = "See you soon",
            category = null,
            isSmsRole = true,
        )
        val thirdPartyShortcodeSms = thirdPartySms.copy(
            key = "k-role-sms-code",
            title = "45678",
            text = "Verification code 9999",
        )
        val nonRoleNoCategory = NotificationSignal(
            key = "k-other",
            packageName = "com.fsck.k9",
            uid = 10203,
            appLabel = "K-9 Mail",
            postedAtMillis = 3000L,
            title = "Sync notice",
            text = "Folder refreshed",
            category = null,
        )

        val dialerEntry = LedgerClassifier.classify(thirdPartyDialer)!!
        assertEquals(LedgerBucket.PEOPLE, dialerEntry.bucket)
        assertEquals("Custom Dialer", dialerEntry.keptIn)

        val smsEntry = LedgerClassifier.classify(thirdPartySms)!!
        assertEquals(LedgerBucket.PEOPLE, smsEntry.bucket)
        assertEquals("Custom SMS", smsEntry.keptIn)

        val codeEntry = LedgerClassifier.classify(thirdPartyShortcodeSms)!!
        assertEquals(LedgerBucket.MACHINES, codeEntry.bucket)
        assertEquals(MachineControlScope.PER_SENDER, codeEntry.machineControlScope)

        val nonRoleEntry = LedgerClassifier.classify(nonRoleNoCategory)!!
        assertEquals(LedgerBucket.MACHINES, nonRoleEntry.bucket)
        assertEquals("K-9 Mail", nonRoleEntry.keptIn)
    }
}
