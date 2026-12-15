/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vibeos.rams.design.Glyph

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
    fun mapsKnownPackagesToDrawnGlyphsAndThirdPartyToMonogram() {
        val personal = Process.myUserHandle()
        val work = UserHandle.of(10)
        val source = FakeLauncherAppsSource(
            mutableListOf(
                makeApp("org.vibeos.phone", ".PhoneActivity", personal, 0L, "Phone", false),
                makeApp("com.android.messaging", ".Main", personal, 0L, "Messages", false),
                makeApp("com.oplus.camera", ".CameraActivity", personal, 0L, "Camera", false),
                makeApp("org.vibeos.notes", ".NotesActivity", personal, 0L, "Notes", false),
                makeApp("org.vibeos.maps", ".MapsActivity", personal, 0L, "Maps", false),
                makeApp("org.vibeos.browser", ".BrowserActivity", personal, 0L, "Browser", false),
                makeApp("org.fdroid.fdroid", ".Main", personal, 0L, "F-Droid", false),
                makeApp("com.example.bank", ".Main", personal, 0L, "Bank", false),
                makeApp("com.example.bank", ".Main", work, 10L, "Bank", true),
            ),
        )
        val repo = InstalledAppsRepository(source, store)
        repo.start()

        val all = repo.allApps.value
        val byKey = all.associateBy { it.storageKey }

        assertEquals(Glyph.Phone, byKey["0/org.vibeos.phone/.PhoneActivity"]?.glyph)
        assertEquals(Glyph.Messages, byKey["0/com.android.messaging/.Main"]?.glyph)
        assertEquals(Glyph.Camera, byKey["0/com.oplus.camera/.CameraActivity"]?.glyph)
        assertEquals(Glyph.Notes, byKey["0/org.vibeos.notes/.NotesActivity"]?.glyph)
        assertEquals(Glyph.Maps, byKey["0/org.vibeos.maps/.MapsActivity"]?.glyph)
        assertEquals(Glyph.Browser, byKey["0/org.vibeos.browser/.BrowserActivity"]?.glyph)
        assertEquals(Glyph.AppStore, byKey["0/org.fdroid.fdroid/.Main"]?.glyph)

        val personalBank = byKey.getValue("0/com.example.bank/.Main")
        assertEquals(Glyph.Monogram, personalBank.glyph)
        assertEquals('B', personalBank.monogram)
        assertFalse(personalBank.isWorkProfile)
        assertNull(personalBank.profileWord)

        val workBank = byKey.getValue("10/com.example.bank/.Main")
        assertEquals(Glyph.Monogram, workBank.glyph)
        assertEquals('B', workBank.monogram)
        assertTrue(workBank.isWorkProfile)
        assertEquals("Work", workBank.profileWord)

        // Default primary 5 tools appear in exact HomeMockup order.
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
        val camera = makeApp("com.oplus.camera", ".CameraActivity", personal, 0L, "Camera", false)
        val notes = makeApp("org.vibeos.notes", ".NotesActivity", personal, 0L, "Notes", false)
        val signal = makeApp("org.thoughtcrime.securesms", ".Main", personal, 0L, "Signal", false)

        val source = FakeLauncherAppsSource(mutableListOf(phone, camera))
        val repo = InstalledAppsRepository(source, store)
        repo.start()
        assertEquals(listOf("Phone", "Camera"), repo.primaryApps.value.map { it.label })

        // Install Notes & Signal -> callback refreshes live StateFlows.
        source.entries.add(notes)
        source.entries.add(signal)
        source.dispatchChanged()
        assertEquals(listOf("Phone", "Camera", "Notes"), repo.primaryApps.value.map { it.label })
        assertTrue(repo.allApps.value.any { it.label == "Signal" && it.glyph == Glyph.Monogram && it.monogram == 'S' })

        // Uninstall Notes -> removed from primary and all apps immediately.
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

        val repo = InstalledAppsRepository(source, store)
        repo.start()
        repo.setPrimaryTools(listOf(bank.storageKey, browser.storageKey))

        // Re-read from a fresh PrimaryToolsStore instance backed by DeviceProtectedStorage.
        val reloadedRepo = InstalledAppsRepository(source, PrimaryToolsStore(context))
        reloadedRepo.start()
        assertEquals(listOf("Bank", "Browser"), reloadedRepo.primaryApps.value.map { it.label })

        // Launching passes exact component, userHandle, tile sourceBounds, and ActivityOptions bundle.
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

    private fun makeApp(
        pkg: String,
        cls: String,
        user: UserHandle,
        serial: Long,
        label: String,
        isWork: Boolean,
    ): InstalledApp {
        val tool = LauncherCatalogSpec.resolveTool(pkg)
        return InstalledApp(
            componentName = ComponentName(pkg, cls),
            userHandle = user,
            userSerialNumber = serial,
            label = label,
            tool = tool,
            glyph = tool.toGlyph(),
            monogram = LauncherCatalogSpec.monogramChar(label),
            isWorkProfile = isWork,
        )
    }

    private class FakeLauncherAppsSource(
        val entries: MutableList<InstalledApp>,
    ) : LauncherAppsSource {
        private var listener: (() -> Unit)? = null
        var unregistered: Boolean = false
        var lastLaunchedComponent: ComponentName? = null
        var lastLaunchedUser: UserHandle? = null
        var lastLaunchedBounds: Rect? = null
        var lastLaunchedOptions: Bundle? = null

        override fun loadInstalledApps(): List<InstalledApp> = entries.toList()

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
            lastLaunchedComponent = componentName
            lastLaunchedUser = userHandle
            lastLaunchedBounds = sourceBounds
            lastLaunchedOptions = activityOptions
        }
    }
}
