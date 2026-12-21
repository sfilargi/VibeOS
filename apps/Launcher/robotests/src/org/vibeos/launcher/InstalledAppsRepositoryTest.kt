/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.icons.VibeIcons
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InstalledAppsRepositoryTest {

    private lateinit var context: Context
    private lateinit var store: PrimaryToolsStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        store = PrimaryToolsStore(context)
        store.clearPrimaryKeys()
        store.writeLayoutMode(HomeLayoutMode.FiveTools)
    }

    @Test
    fun mapsKnownPackagesToVibeIconsAndThirdPartyToMonogram() {
        val personal = Process.myUserHandle()
        val work = UserHandle.of(10)
        val source = FakeLauncherAppsSource(
            mutableListOf(
                makeApp("org.vibeos.phone", ".PhoneActivity", personal, 0L, "Phone", false),
                makeApp("com.android.messaging", ".Main", personal, 0L, "Messages", false),
                makeApp("org.vibeos.camera", ".CameraActivity", personal, 0L, "Camera", false),
                makeApp("org.vibeos.notes", ".NotesActivity", personal, 0L, "Notes", false),
                makeApp("org.vibeos.maps", ".MapsActivity", personal, 0L, "Maps", false),
                makeApp("org.vibeos.browser", ".BrowserActivity", personal, 0L, "Browser", false),
                makeApp("org.fdroid.fdroid", ".Main", personal, 0L, "F-Droid", false),
                makeApp("com.example.bank", ".Main", personal, 0L, "Bank", false),
                makeApp("com.example.bank", ".Main", work, 10L, "Bank", true),
            ),
        )
        val repo = InstalledAppsRepository(
            source = source,
            store = store,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        )
        repo.start()

        val all = repo.allApps.value
        val byKey = all.associateBy { it.storageKey }

        assertEquals(VibeIcons.Phone, byKey["0/org.vibeos.phone/.PhoneActivity"]?.tool?.toVibeIcon())
        assertEquals(VibeIcons.Message, byKey["0/com.android.messaging/.Main"]?.tool?.toVibeIcon())
        assertEquals(VibeIcons.Camera, byKey["0/org.vibeos.camera/.CameraActivity"]?.tool?.toVibeIcon())
        assertEquals(VibeIcons.Pen, byKey["0/org.vibeos.notes/.NotesActivity"]?.tool?.toVibeIcon())
        assertEquals(VibeIcons.MapPin, byKey["0/org.vibeos.maps/.MapsActivity"]?.tool?.toVibeIcon())
        assertEquals(VibeIcons.Globe, byKey["0/org.vibeos.browser/.BrowserActivity"]?.tool?.toVibeIcon())
        assertEquals(VibeIcons.Download, byKey["0/org.fdroid.fdroid/.Main"]?.tool?.toVibeIcon())

        val personalBank = byKey.getValue("0/com.example.bank/.Main")
        assertEquals(KnownTool.Monogram, personalBank.tool)
        assertNull(personalBank.tool.toVibeIcon())
        assertEquals('B', personalBank.monogram)
        assertFalse(personalBank.isWorkProfile)
        assertNull(personalBank.profileWord)

        val workBank = byKey.getValue("10/com.example.bank/.Main")
        assertEquals(KnownTool.Monogram, workBank.tool)
        assertEquals('B', workBank.monogram)
        assertTrue(workBank.isWorkProfile)
        assertEquals("Work", workBank.profileWord)

        assertEquals(
            listOf("Phone", "Messages", "Camera", "Notes", "Maps"),
            repo.primaryApps.value.map { it.label },
        )
        repo.stop()
    }

    @Test
    fun liveInstallAndUninstallCallbackUpdatesCatalogAndPrimaryTools() {
        val personal = Process.myUserHandle()
        val phone = makeApp("org.vibeos.phone", ".PhoneActivity", personal, 0L, "Phone", false)
        val camera = makeApp("org.vibeos.camera", ".CameraActivity", personal, 0L, "Camera", false)
        val notes = makeApp("org.vibeos.notes", ".NotesActivity", personal, 0L, "Notes", false)
        val signal = makeApp("org.thoughtcrime.securesms", ".Main", personal, 0L, "Signal", false)

        val source = FakeLauncherAppsSource(mutableListOf(phone, camera))
        val repo = InstalledAppsRepository(
            source = source,
            store = store,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        )
        repo.start()
        assertEquals(listOf("Phone", "Camera"), repo.primaryApps.value.map { it.label })

        source.entries.add(notes)
        source.entries.add(signal)
        source.dispatchChanged()
        assertEquals(listOf("Phone", "Camera", "Notes"), repo.primaryApps.value.map { it.label })
        assertTrue(repo.allApps.value.any { it.label == "Signal" && it.tool == KnownTool.Monogram && it.monogram == 'S' })

        source.entries.remove(notes)
        source.dispatchChanged()
        assertEquals(listOf("Phone", "Camera"), repo.primaryApps.value.map { it.label })
        assertFalse(repo.allApps.value.any { it.packageName == "org.vibeos.notes" })

        repo.stop()
        assertTrue(source.unregistered)
    }

    @Test
    fun customPrimaryToolsPersistInDeviceProtectedStorageAndLaunchWithTileBounds() {
        val personal = Process.myUserHandle()
        val phone = makeApp("org.vibeos.phone", ".PhoneActivity", personal, 0L, "Phone", false)
        val browser = makeApp("org.vibeos.browser", ".BrowserActivity", personal, 0L, "Browser", false)
        val bank = makeApp("com.example.bank", ".Main", personal, 0L, "Bank", false)
        val source = FakeLauncherAppsSource(mutableListOf(phone, browser, bank))

        val repo = InstalledAppsRepository(
            source = source,
            store = store,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        )
        repo.start()
        repo.setPrimaryTools(listOf(bank.storageKey, browser.storageKey))

        val reloadedRepo = InstalledAppsRepository(
            source = source,
            store = PrimaryToolsStore(context),
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        )
        reloadedRepo.start()
        assertEquals(listOf("Bank", "Browser"), reloadedRepo.primaryApps.value.map { it.label })

        val bounds = Rect(72, 912, 204, 1044)
        val opts = Bundle().apply { putString("test_anim", "clip_reveal") }
        assertTrue(reloadedRepo.launch(bank, bounds, opts))
        assertEquals(bank.componentName, source.lastLaunchedComponent)
        assertEquals(personal, source.lastLaunchedUser)
        assertEquals(bounds, source.lastLaunchedBounds)
        assertEquals("clip_reveal", source.lastLaunchedOptions?.getString("test_anim"))

        reloadedRepo.stop()
        repo.stop()
    }

    @Test
    fun defaultRepositoryRefreshesOffCallingThread() {
        val personal = Process.myUserHandle()
        val callerThread = Thread.currentThread()
        val loadThread = AtomicReference<Thread?>()
        val loaded = CountDownLatch(1)
        val phone = makeApp("org.vibeos.phone", ".PhoneActivity", personal, 0L, "Phone", false)

        val asyncSource = object : LauncherAppsSource {
            override fun loadInstalledApps(): List<InstalledApp> {
                loadThread.set(Thread.currentThread())
                loaded.countDown()
                return listOf(phone)
            }

            override fun registerCallback(onChanged: () -> Unit): AutoCloseable = AutoCloseable {}

            override fun startMainActivity(
                componentName: ComponentName,
                userHandle: UserHandle,
                sourceBounds: Rect?,
                activityOptions: Bundle?,
            ) {}
        }

        val repo = InstalledAppsRepository(
            source = asyncSource,
            store = store,
            mainDispatcher = Dispatchers.Unconfined,
        )
        repo.start()
        assertTrue("Expected background catalog load to run", loaded.await(5, TimeUnit.SECONDS))
        assertNotEquals(
            "Expected LauncherApps catalog load off the main/caller thread",
            callerThread,
            loadThread.get(),
        )
        repo.stop()
    }

    @Test
    fun launchReturnsFalseOnStaleActivityWithoutThrowingAndPausedWorkCarriesSuffix() {
        val work = UserHandle.of(10)
        val pausedWorkMail = makeApp(
            "org.vibeos.mail",
            ".MailActivity",
            work,
            10L,
            "Mail",
            isWork = true,
            isProfilePaused = true,
        )
        val privateNotes = makeApp(
            "org.vibeos.notes",
            ".NotesActivity",
            UserHandle.of(20),
            20L,
            "Notes",
            isWork = false,
            isPrivate = true,
        )
        val source = FakeLauncherAppsSource(mutableListOf(pausedWorkMail, privateNotes)).apply {
            throwOnLaunch = ActivityNotFoundException("stale entry")
        }
        val repo = InstalledAppsRepository(
            source = source,
            store = store,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        )
        repo.start()

        assertEquals("Work · Paused", repo.allApps.value.first { it.isWorkProfile }.profileWord)
        assertTrue("Private app must not be promoted to Home primary tools", repo.primaryApps.value.isEmpty())
        assertFalse(repo.launch(pausedWorkMail))
        repo.stop()
    }

    @Test
    fun privateSpaceFailClosedOnBinderErrorsAndLockUnlockToggleCallsQuietMode() {
        assertEquals(
            true to false,
            SystemLauncherAppsSource.resolveProfileLockState(
                isPrivate = true,
                quietOrNull = null,
                unlockedOrNull = null,
            ),
        )
        assertEquals(
            false to true,
            SystemLauncherAppsSource.resolveProfileLockState(
                isPrivate = false,
                quietOrNull = null,
                unlockedOrNull = null,
            ),
        )

        val personal = Process.myUserHandle()
        val privateUser = UserHandle.of(20)
        val phone = makeApp("org.vibeos.phone", ".PhoneActivity", personal, 0L, "Phone", false)
        val vault = makeApp("com.example.vault", ".Main", privateUser, 20L, "Vault", false, isPrivate = true)

        val source = FakeLauncherAppsSource(mutableListOf(phone, vault)).apply {
            privateSpaceState = PrivateSpaceState(userHandle = privateUser, isLocked = true)
        }
        val repo = InstalledAppsRepository(
            source = source,
            store = store,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        )
        assertFalse(repo.catalogLoaded.value)
        repo.start()
        assertTrue(repo.catalogLoaded.value)

        assertTrue(repo.privateSpace.value?.isLocked == true)
        assertFalse(repo.allApps.value.any { it.isPrivateProfile })

        repo.setPrivateSpaceLocked(false)
        assertEquals(listOf(privateUser to false), source.quietModeRequests)
        assertTrue(repo.privateSpace.value?.isLocked == false)
        assertTrue(repo.allApps.value.any { it.packageName == "com.example.vault" })

        repo.setPrivateSpaceLocked(true)
        assertEquals(listOf(privateUser to false, privateUser to true), source.quietModeRequests)
        assertTrue(repo.privateSpace.value?.isLocked == true)
        assertFalse(repo.allApps.value.any { it.isPrivateProfile })

        repo.stop()
    }

    private fun makeApp(
        pkg: String,
        cls: String,
        user: UserHandle,
        serial: Long,
        label: String,
        isWork: Boolean,
        isPrivate: Boolean = false,
        isProfilePaused: Boolean = false,
    ): InstalledApp {
        val tool = LauncherCatalogSpec.resolveTool(pkg)
        return InstalledApp(
            componentName = ComponentName(pkg, cls),
            userHandle = user,
            userSerialNumber = serial,
            label = label,
            tool = tool,
            monogram = LauncherCatalogSpec.monogramChar(label),
            isWorkProfile = isWork,
            isPrivateProfile = isPrivate,
            isProfilePaused = isProfilePaused,
        )
    }

    private class FakeLauncherAppsSource(
        val entries: MutableList<InstalledApp>,
    ) : LauncherAppsSource {
        private var listener: (() -> Unit)? = null
        var unregistered: Boolean = false
        var throwOnLaunch: RuntimeException? = null
        var lastLaunchedComponent: ComponentName? = null
        var lastLaunchedUser: UserHandle? = null
        var lastLaunchedBounds: Rect? = null
        var lastLaunchedOptions: Bundle? = null
        var privateSpaceState: PrivateSpaceState? = null
        val quietModeRequests = mutableListOf<Pair<UserHandle, Boolean>>()

        override fun loadInstalledApps(): List<InstalledApp> = entries.toList()

        override fun loadCatalog(): LauncherCatalogData =
            LauncherCatalogData(apps = entries.toList(), privateSpace = privateSpaceState)

        override fun requestPrivateSpaceLocked(userHandle: UserHandle, lock: Boolean): Boolean {
            quietModeRequests.add(userHandle to lock)
            privateSpaceState = privateSpaceState?.copy(isLocked = lock)
            return true
        }

        override fun registerCallback(onChanged: () -> Unit): AutoCloseable {
            listener = onChanged
            return AutoCloseable {
                listener = null
                unregistered = true
            }
        }

        fun dispatchChanged() {
            listener?.invoke()
        }

        override fun startMainActivity(
            componentName: ComponentName,
            userHandle: UserHandle,
            sourceBounds: Rect?,
            activityOptions: Bundle?,
        ) {
            throwOnLaunch?.let { throw it }
            lastLaunchedComponent = componentName
            lastLaunchedUser = userHandle
            lastLaunchedBounds = sourceBounds
            lastLaunchedOptions = activityOptions
        }
    }

    @Test
    fun legacyLauncherPrefsAndWorkspaceDb_migrateOnceAndIdempotently() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val deCtx = ctx.createDeviceProtectedStorageContext()

        // 1. PrimaryToolsStore DE SharedPreferences migration.
        deCtx.getSharedPreferences(PrimaryToolsStore.PREFS_NAME, android.content.Context.MODE_PRIVATE)
            .edit().clear().commit()
        deCtx.getSharedPreferences(PrimaryToolsStore.LEGACY_PREFS_NAME, android.content.Context.MODE_PRIVATE)
            .edit()
            .putString(PrimaryToolsStore.KEY_HOME_LAYOUT_MODE, HomeLayoutMode.FiveTools.storageValue)
            .putString(
                PrimaryToolsStore.KEY_PRIMARY_TOOLS,
                LauncherCatalogSpec.encodePrimaryKeys(listOf("phone", "messages")),
            )
            .commit()

        val migratedStore = PrimaryToolsStore(ctx)
        assertEquals(HomeLayoutMode.FiveTools, migratedStore.readLayoutMode())
        assertEquals(listOf("phone", "messages"), migratedStore.readPrimaryKeys())
        assertTrue(
            deCtx.getSharedPreferences(PrimaryToolsStore.LEGACY_PREFS_NAME, android.content.Context.MODE_PRIVATE)
                .all.isEmpty(),
        )
        // Second init is a no-op.
        assertEquals(HomeLayoutMode.FiveTools, PrimaryToolsStore(ctx).readLayoutMode())

        // 2. WorkspaceDatabase DE SQLite DB migration.
        deCtx.deleteDatabase(org.vibeos.launcher.workspace.WorkspaceDatabase.DATABASE_NAME)
        val legacyDb = deCtx.getDatabasePath(org.vibeos.launcher.workspace.WorkspaceDatabase.LEGACY_DATABASE_NAME)
        legacyDb.parentFile?.mkdirs()
        org.vibeos.launcher.workspace.WorkspaceDatabase(
            ctx,
            org.vibeos.launcher.workspace.WorkspaceDatabase.LEGACY_DATABASE_NAME,
        ).use { db ->
            db.writableDatabase
        }
        assertTrue(legacyDb.exists())
        org.vibeos.launcher.workspace.WorkspaceDatabase(ctx).use { db ->
            db.readableDatabase
        }
        assertFalse(legacyDb.exists())
        assertTrue(
            deCtx.getDatabasePath(org.vibeos.launcher.workspace.WorkspaceDatabase.DATABASE_NAME).exists(),
        )
    }
}
