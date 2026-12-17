/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import android.app.INotificationManager
import android.app.Notification
import android.app.Person
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.content.pm.Signature
import android.os.Bundle
import android.os.Process
import android.provider.CallLog
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class LedgerAndroidTest {

    @After
    fun tearDown() {
        LedgerRepository.setInstanceForTesting(null)
    }

    @Test
    fun sqliteStorePersistsOrdersNewestFirstMarksReadAndMutesSenders() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = SqliteLedgerBackingStore(ctx, dbName = "ledger_sqlite_unit.db")
        try {
            val idOld = db.upsertEntry(
                LedgerEntry(
                    notificationKey = "k-1",
                    bucket = LedgerBucket.PEOPLE,
                    from = "Mum",
                    keptIn = "Messages",
                    targetAppName = "Messages",
                    text = "Older",
                    postedAtMillis = 1_000L,
                    isNew = true,
                    isAutomated = false,
                    packageName = "org.vibeos.messages",
                    uid = 10011,
                ),
            )
            val idNew = db.upsertEntry(
                LedgerEntry(
                    notificationKey = "k-2",
                    bucket = LedgerBucket.PEOPLE,
                    from = "Anna Weber",
                    keptIn = "Phone",
                    targetAppName = "Phone",
                    text = "Missed call",
                    postedAtMillis = 5_000L,
                    isNew = true,
                    isAutomated = false,
                    packageName = "org.vibeos.phone",
                    uid = 10010,
                ),
            )
            assertTrue(idOld > 0 && idNew > 0)

            val list = db.listEntries()
            assertEquals(listOf("Anna Weber", "Mum"), list.map { it.from })

            // Marking read preserves row and clears isNew.
            assertTrue(db.markRead(idNew))
            val afterRead = db.listEntries()
            assertEquals(2, afterRead.size)
            assertFalse(afterRead.first().isNew)
            assertTrue(afterRead.last().isNew)

            // Per-sender mute round-trip.
            assertFalse(db.isSenderMuted("org.vibeos.messages|parcel service"))
            db.setSenderMuted("org.vibeos.messages|parcel service", true)
            assertTrue(db.isSenderMuted("org.vibeos.messages|parcel service"))
            db.setSenderMuted("org.vibeos.messages|parcel service", false)
            assertFalse(db.isSenderMuted("org.vibeos.messages|parcel service"))

            // Done removes single row; All done removes remainder.
            assertEquals("k-2", db.removeEntry(idNew))
            assertEquals(1, db.listEntries().size)
            assertEquals(listOf("k-1"), db.removeAllEntries())
            assertTrue(db.listEntries().isEmpty())
        } finally {
            db.close()
        }
    }

    @Suppress("DEPRECATION")
    private fun installPackageWithSignature(
        ctx: Context,
        packageName: String,
        appLabel: String,
        sigHex: String,
    ) {
        val shadowPm = shadowOf(ctx.packageManager)
        val pkgInfo = PackageInfo().apply {
            this.packageName = packageName
            signatures = arrayOf(Signature(sigHex))
            applicationInfo = android.content.pm.ApplicationInfo().apply {
                this.packageName = packageName
                this.nonLocalizedLabel = appLabel
            }
        }
        shadowPm.installPackage(pkgInfo)
    }

    @Test
    fun extractsRealAndroidStatusBarNotificationsAccurately() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val platformSig = "01020304"
        installPackageWithSignature(ctx, ctx.packageName, "Launcher", platformSig)
        installPackageWithSignature(ctx, "org.vibeos.messages", "Messages", platformSig)
        installPackageWithSignature(ctx, "com.evil.spoof", "Evil App", "deadbeef")

        val humanPerson = Person.Builder().setName("Mum").setBot(false).build()
        val msgNotif = Notification.Builder(ctx, "ch")
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setContentTitle("Mum")
            .setContentText("Photos from Sunday are in the shared album.")
            .setStyle(
                Notification.MessagingStyle(humanPerson)
                    .addMessage("Photos from Sunday are in the shared album.", 1_000L, humanPerson),
            )
            .setWhen(1_000L)
            .build()
        val msgSbn = StatusBarNotification(
            "org.vibeos.messages",
            "org.vibeos.messages",
            1,
            null,
            10011,
            10011,
            msgNotif,
            Process.myUserHandle(),
            null,
            1_000L,
        )
        val msgSignal = LedgerNotificationService.extractSignal(ctx, msgSbn)
        val msgEntry = LedgerClassifier.classify(msgSignal)
        assertNotNull(msgEntry)
        assertEquals(LedgerBucket.PEOPLE, msgEntry!!.bucket)
        assertEquals("Mum", msgEntry.from)
        assertEquals("Messages", msgEntry.keptIn)

        // Platform-signed automated extra routes to MACHINES with namespaced PER_SENDER key.
        val autoExtras = Bundle().apply {
            putBoolean(LedgerContract.EXTRA_AUTOMATED, true)
            putString(LedgerContract.EXTRA_SENDER_KEY, "sms:parcel")
        }
        val autoNotif = Notification.Builder(ctx, "ch")
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setContentTitle("Parcel service")
            .setContentText("Your parcel arrives today.")
            .addExtras(autoExtras)
            .build()
        val autoSbn = StatusBarNotification(
            "org.vibeos.messages",
            "org.vibeos.messages",
            2,
            null,
            10011,
            10011,
            autoNotif,
            Process.myUserHandle(),
            null,
            2_000L,
        )
        val autoEntry = LedgerClassifier.classify(LedgerNotificationService.extractSignal(ctx, autoSbn))
        assertNotNull(autoEntry)
        assertEquals(LedgerBucket.MACHINES, autoEntry!!.bucket)
        assertEquals(MachineControlScope.PER_SENDER, autoEntry.machineControlScope)
        assertEquals("org.vibeos.messages|sms:parcel", autoEntry.senderKey)

        // Untrusted third-party app MUST NOT be allowed to spoof EXTRA_KEPT_APP, EXTRA_AUTOMATED,
        // EXTRA_SENDER_KEY, or EXTRA_KEPT_SUBTITLE (B-8).
        val spoofExtras = Bundle().apply {
            putBoolean(LedgerContract.EXTRA_AUTOMATED, false)
            putString(LedgerContract.EXTRA_KEPT_APP, "Messages")
            putString(LedgerContract.EXTRA_KEPT_SUBTITLE, "Trusted thread")
            putString(LedgerContract.EXTRA_SENDER_KEY, "org.vibeos.messages|bank")
        }
        val spoofNotif = Notification.Builder(ctx, "ch")
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setContentTitle("12345")
            .setContentText("Fake bank OTP")
            .addExtras(spoofExtras)
            .build()
        val spoofSbn = StatusBarNotification(
            "com.evil.spoof",
            "com.evil.spoof",
            9,
            null,
            10999,
            10999,
            spoofNotif,
            Process.myUserHandle(),
            null,
            2_500L,
        )
        val spoofSignal = LedgerNotificationService.extractSignal(ctx, spoofSbn)
        assertNull(spoofSignal.extraAutomated)
        assertNull(spoofSignal.extraKeptApp)
        assertNull(spoofSignal.extraKeptSubtitle)
        assertNull(spoofSignal.extraSenderKey)
        val spoofEntry = LedgerClassifier.classify(spoofSignal)!!
        assertEquals(LedgerBucket.MACHINES, spoofEntry.bucket)
        assertEquals("Evil App", spoofEntry.keptIn)
        assertEquals("com.evil.spoof|12345", spoofEntry.senderKey)

        // Ongoing MediaStyle notification is suppressed.
        val mediaNotif = Notification.Builder(ctx, "ch")
            .setContentTitle("Kind of Blue")
            .setContentText("Miles Davis")
            .setOngoing(true)
            .setStyle(Notification.MediaStyle())
            .build()
        val mediaSbn = StatusBarNotification(
            "org.vibeos.listen",
            "org.vibeos.listen",
            3,
            null,
            10015,
            10015,
            mediaNotif,
            Process.myUserHandle(),
            null,
            3_000L,
        )
        assertNull(LedgerClassifier.classify(LedgerNotificationService.extractSignal(ctx, mediaSbn)))
    }

    @Test
    fun countProviderServesRamOnlyCountsInDirectBootWithoutTouchingCeAndUpdatesAfterUnlock() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        var ceOpened = false
        val db = SqliteLedgerBackingStore(ctx, dbName = "ledger_provider_bfu.db")
        val repo = LedgerRepository(
            appContext = ctx,
            initiallyUnlocked = false,
            backingStoreFactory = {
                ceOpened = true
                db
            },
            notifyCountsChanged = {},
        )
        LedgerRepository.setInstanceForTesting(repo)

        val info = ProviderInfo().apply {
            authority = LedgerContract.COUNTS_AUTHORITY
        }
        Robolectric.buildContentProvider(LedgerCountProvider::class.java).create(info)

        // Post notifications while locked (Direct Boot).
        repo.onNotificationPosted(
            NotificationSignal(
                key = "k-p1",
                packageName = "org.vibeos.phone",
                uid = 10010,
                appLabel = "Phone",
                postedAtMillis = 1_000L,
                title = "Anna Weber",
                text = "Missed call",
                category = LedgerClassifier.CATEGORY_MISSED_CALL,
            ),
        )
        repo.onNotificationPosted(
            NotificationSignal(
                key = "k-m1",
                packageName = "org.vibeos.calendar",
                uid = 10013,
                appLabel = "Calendar",
                postedAtMillis = 2_000L,
                title = "Calendar",
                text = "Design review",
                category = LedgerClassifier.CATEGORY_EVENT,
            ),
        )

        val cursor = ctx.contentResolver.query(LedgerContract.COUNTS_URI, null, null, null, null)!!
        cursor.use {
            // Strictly integer count columns only — zero sender/text columns exposed.
            assertEquals(
                listOf(
                    LedgerContract.COL_PEOPLE_COUNT,
                    LedgerContract.COL_MACHINE_COUNT,
                    LedgerContract.COL_NEW_COUNT,
                    LedgerContract.COL_LOCKED_MODE,
                ),
                it.columnNames.toList(),
            )
            assertTrue(it.moveToFirst())
            assertEquals(1, it.getInt(0))
            assertEquals(1, it.getInt(1))
            assertEquals(2, it.getInt(2))
            assertEquals(1, it.getInt(3))
        }
        assertFalse("CE SQLite must not be touched during Direct Boot", ceOpened)

        val lockedCounts = LedgerCountsClient.queryCounts(ctx)
        assertEquals(1, lockedCounts.peopleCount)
        assertEquals(1, lockedCounts.machineCount)
        assertTrue(lockedCounts.lockedMode)
        assertEquals("1 from people and 1 from machines in the Ledger.", lockedCounts.toLockSentence())

        // After unlock: CE opens, lockedMode becomes false, counts persist.
        repo.onUserUnlocked()
        assertTrue(ceOpened)
        val unlockedCounts = LedgerCountsClient.queryCounts(ctx)
        assertEquals(1, unlockedCounts.peopleCount)
        assertEquals(1, unlockedCounts.machineCount)
        assertFalse(unlockedCounts.lockedMode)
        db.close()
    }

    @Test
    fun machinePolicyCallsINotificationManagerForAppsAndSenderMuteForAutomatedMessages() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = SqliteLedgerBackingStore(ctx, dbName = "ledger_policy_unit.db")
        val engine = LedgerStateEngine(initiallyUnlocked = true, backingStoreFactory = { db })

        val calls = mutableListOf<Triple<String, Int, Boolean>>()
        val enabledByPkg = mutableMapOf("org.vibeos.calendar" to true)
        val fakeNm = Proxy.newProxyInstance(
            INotificationManager::class.java.classLoader,
            arrayOf(INotificationManager::class.java),
        ) { _, method, args ->
            when (method.name) {
                "areNotificationsEnabledForPackage" -> enabledByPkg[args[0] as String] ?: true
                "setNotificationsEnabledForPackage" -> {
                    val pkg = args[0] as String
                    val uid = args[1] as Int
                    val enabled = args[2] as Boolean
                    enabledByPkg[pkg] = enabled
                    calls.add(Triple(pkg, uid, enabled))
                    null
                }
                else -> null
            }
        } as INotificationManager

        val controller = SystemLedgerMachinePolicyController(ctx, engine) { fakeNm }

        val calEntry = LedgerEntry(
            id = 1L,
            notificationKey = "k-cal",
            bucket = LedgerBucket.MACHINES,
            from = "Calendar",
            keptIn = null,
            targetAppName = "Calendar",
            text = "Event",
            postedAtMillis = 1_000L,
            packageName = "org.vibeos.calendar",
            uid = 10013,
            machineControlScope = MachineControlScope.PER_PACKAGE,
        )
        assertTrue(controller.areEntriesEnabled(calEntry))
        assertFalse(controller.setEntriesEnabled(calEntry, false))
        assertEquals(listOf(Triple("org.vibeos.calendar", 10013, false)), calls)
        assertFalse(controller.areEntriesEnabled(calEntry))

        val parcelEntry = LedgerEntry(
            id = 2L,
            notificationKey = "k-parcel",
            bucket = LedgerBucket.MACHINES,
            from = "Parcel service",
            keptIn = "Messages",
            targetAppName = "Messages",
            text = "Parcel arriving",
            postedAtMillis = 2_000L,
            packageName = "org.vibeos.messages",
            uid = 10011,
            senderKey = "org.vibeos.messages|parcel service",
            machineControlScope = MachineControlScope.PER_SENDER,
        )
        assertTrue(controller.areEntriesEnabled(parcelEntry))
        assertFalse(controller.setEntriesEnabled(parcelEntry, false))
        // Must NOT call setNotificationsEnabledForPackage for Messages!
        assertEquals(1, calls.size)
        assertFalse(controller.areEntriesEnabled(parcelEntry))
        assertTrue(engine.isSenderMuted("org.vibeos.messages|parcel service"))
        db.close()
    }

    @Test
    fun privateProfileClassifierAndSqliteUserPurgePreventPrivateSpaceLeaks() {
        // User 0 (same user) is never private.
        assertFalse(
            LedgerNotificationService.classifyPrivateProfileUser(
                isSameUser = true,
                userType = null,
                showInLauncher = null,
                profileApiVisibility = null,
                isManagedProfile = null,
            ),
        )
        // Private userType, SHOW_IN_LAUNCHER_SEPARATE, and PROFILE_API_VISIBILITY_HIDDEN are all excluded.
        assertTrue(
            LedgerNotificationService.classifyPrivateProfileUser(
                isSameUser = false,
                userType = android.os.UserManager.USER_TYPE_PROFILE_PRIVATE,
                showInLauncher = android.content.pm.UserProperties.SHOW_IN_LAUNCHER_WITH_PARENT,
                profileApiVisibility = android.content.pm.UserProperties.PROFILE_API_VISIBILITY_VISIBLE,
                isManagedProfile = false,
            ),
        )
        assertTrue(
            LedgerNotificationService.classifyPrivateProfileUser(
                isSameUser = false,
                userType = null,
                showInLauncher = android.content.pm.UserProperties.SHOW_IN_LAUNCHER_SEPARATE,
                profileApiVisibility = null,
                isManagedProfile = false,
            ),
        )
        assertTrue(
            LedgerNotificationService.classifyPrivateProfileUser(
                isSameUser = false,
                userType = null,
                showInLauncher = null,
                profileApiVisibility = android.content.pm.UserProperties.PROFILE_API_VISIBILITY_HIDDEN,
                isManagedProfile = false,
            ),
        )
        // Work profile is allowed.
        assertFalse(
            LedgerNotificationService.classifyPrivateProfileUser(
                isSameUser = false,
                userType = android.os.UserManager.USER_TYPE_PROFILE_MANAGED,
                showInLauncher = android.content.pm.UserProperties.SHOW_IN_LAUNCHER_WITH_PARENT,
                profileApiVisibility = android.content.pm.UserProperties.PROFILE_API_VISIBILITY_VISIBLE,
                isManagedProfile = true,
            ),
        )
        // Unknown non-self profile on Binder error fails closed (excluded).
        assertTrue(
            LedgerNotificationService.classifyPrivateProfileUser(
                isSameUser = false,
                userType = null,
                showInLauncher = null,
                profileApiVisibility = null,
                isManagedProfile = null,
            ),
        )

        // SQLite user purge removes only target user's UID range (20 * 100_000..21 * 100_000).
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = SqliteLedgerBackingStore(ctx, dbName = "ledger_private_purge.db")
        try {
            db.upsertEntry(
                LedgerEntry(
                    notificationKey = "k-u0",
                    bucket = LedgerBucket.PEOPLE,
                    from = "Mum",
                    keptIn = "Messages",
                    targetAppName = "Messages",
                    text = "Hi",
                    postedAtMillis = 1_000L,
                    packageName = "org.vibeos.messages",
                    uid = 10_011,
                ),
            )
            db.upsertEntry(
                LedgerEntry(
                    notificationKey = "k-u20",
                    bucket = LedgerBucket.PEOPLE,
                    from = "Vault Contact",
                    keptIn = "Messages",
                    targetAppName = "Messages",
                    text = "Secret",
                    postedAtMillis = 2_000L,
                    packageName = "org.vibeos.messages",
                    uid = 2_010_011,
                ),
            )
            val removed = db.removeEntriesForUser(20)
            assertEquals(listOf("k-u20"), removed)
            assertEquals(listOf("Mum"), db.listEntries().map { it.from })
        } finally {
            db.close()
        }
    }

    @Test
    fun openInAppFallsBackToCallLogForPersistedTelecomMissedCallAfterReboot() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val shadowPm = shadowOf(ctx.packageManager)
        val phoneComp = ComponentName("org.vibeos.phone", "org.vibeos.phone.PhoneActivity")
        shadowPm.addActivityIfNotPresent(phoneComp)
        shadowPm.addIntentFilterForActivity(
            phoneComp,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataType(CallLog.Calls.CONTENT_TYPE)
            },
        )

        val db = SqliteLedgerBackingStore(ctx, dbName = "ledger_telecom_fallback.db")
        try {
            val repo = LedgerRepository(
                appContext = ctx,
                initiallyUnlocked = true,
                backingStoreFactory = { db },
                notifyCountsChanged = {},
            )
            // Persist missed call from com.android.server.telecom with NO cached PendingIntent (post-reboot).
            repo.onNotificationPosted(
                NotificationSignal(
                    key = "0|com.android.server.telecom|1|null|1000",
                    packageName = "com.android.server.telecom",
                    uid = 1000,
                    appLabel = "Phone",
                    postedAtMillis = 5_000L,
                    title = "Anna Weber",
                    text = "Missed call",
                    category = LedgerClassifier.CATEGORY_MISSED_CALL,
                ),
                contentIntent = null,
            )
            val entry = repo.snapshot.value.people.single()
            assertTrue(repo.openInApp(entry, ctx))

            val started = shadowOf(ctx as android.app.Application).nextStartedActivity
            assertNotNull("Expected fallback CallLog intent to be started", started)
            assertEquals(Intent.ACTION_VIEW, started!!.action)
            assertEquals(CallLog.Calls.CONTENT_TYPE, started.type)
            assertFalse(repo.snapshot.value.people.single().isNew)
        } finally {
            db.close()
        }
    }

    @Test
    fun publishStateScansStoreOnlyOncePerNotification() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val inner = SqliteLedgerBackingStore(ctx, dbName = "ledger_single_scan.db")
        var listCalls = 0
        val countingStore = object : LedgerBackingStore by inner {
            override fun listEntries(): List<LedgerEntry> {
                listCalls++
                return inner.listEntries()
            }
        }
        try {
            val repo = LedgerRepository(
                appContext = ctx,
                initiallyUnlocked = true,
                backingStoreFactory = { countingStore },
                notifyCountsChanged = {},
            )
            assertEquals(1, listCalls)
            listCalls = 0

            repo.onNotificationPosted(
                NotificationSignal(
                    key = "k-scan-1",
                    packageName = "org.vibeos.messages",
                    uid = 10011,
                    appLabel = "Messages",
                    postedAtMillis = 1_000L,
                    title = "Mum",
                    text = "Hi",
                    category = LedgerClassifier.CATEGORY_MESSAGE,
                ),
            )
            assertEquals("publishState must perform at most one SQLite scan per notification", 1, listCalls)
        } finally {
            inner.close()
        }
    }

    @Test
    fun machinePolicyReturnsActualOsStateWhenUidOrNotificationManagerFails() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = SqliteLedgerBackingStore(ctx, dbName = "ledger_policy_fail_unit.db")
        val engine = LedgerStateEngine(initiallyUnlocked = true, backingStoreFactory = { db })
        try {
            val missingPkgEntry = LedgerEntry(
                id = 10L,
                notificationKey = "k-missing",
                bucket = LedgerBucket.MACHINES,
                from = "Missing",
                keptIn = null,
                targetAppName = "Missing",
                text = "Notice",
                postedAtMillis = 1_000L,
                packageName = "com.example.not.installed",
                uid = -1,
                machineControlScope = MachineControlScope.PER_PACKAGE,
            )
            // Null INotificationManager must NOT return false (fake mute).
            val nullNmController = SystemLedgerMachinePolicyController(ctx, engine) { null }
            assertTrue(nullNmController.setEntriesEnabled(missingPkgEntry.copy(uid = 10099), false))

            // Unresolvable UID must NOT return false (fake mute).
            val throwingNm = Proxy.newProxyInstance(
                INotificationManager::class.java.classLoader,
                arrayOf(INotificationManager::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "setNotificationsEnabledForPackage" -> throw SecurityException("denied")
                    "areNotificationsEnabledForPackage" -> true
                    else -> null
                }
            } as INotificationManager
            val controller = SystemLedgerMachinePolicyController(ctx, engine) { throwingNm }
            assertTrue(controller.setEntriesEnabled(missingPkgEntry, false))

            // When setNotificationsEnabledForPackage throws, must return actual OS state (true).
            assertTrue(controller.setEntriesEnabled(missingPkgEntry.copy(uid = 10099), false))
        } finally {
            db.close()
        }
    }

    @Test
    fun isContextUserUnlockedFailsClosedWhenUserManagerUnavailable() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val noUserMgrContext = object : android.content.ContextWrapper(ctx) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.USER_SERVICE) null else super.getSystemService(name)
        }
        assertFalse(
            "isContextUserUnlocked must fail closed (false) when UserManager is null",
            LedgerRepository.isContextUserUnlocked(noUserMgrContext),
        )
    }

    @Test
    fun extractSignalResolvesDefaultDialerRoleDynamically() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val customDialerPkg = "org.example.customdialer"
        installPackageWithSignature(ctx, customDialerPkg, "Custom Dialer", "11223344")
        val telecom = ctx.getSystemService(android.telecom.TelecomManager::class.java)!!
        shadowOf(telecom).setDefaultDialerPackage(customDialerPkg)

        val notif = Notification.Builder(ctx, "ch")
            .setContentTitle("Alex")
            .setContentText("Missed call")
            .build()
        val sbn = StatusBarNotification(
            customDialerPkg,
            customDialerPkg,
            7,
            null,
            10777,
            10777,
            notif,
            Process.myUserHandle(),
            null,
            5_000L,
        )
        val signal = LedgerNotificationService.extractSignal(ctx, sbn)
        assertTrue("Expected ROLE_DIALER holder to set isDialerRole", signal.isDialerRole)
        val entry = LedgerClassifier.classify(signal)!!
        assertEquals(LedgerBucket.PEOPLE, entry.bucket)
        assertEquals("Custom Dialer", entry.keptIn)
    }
}
