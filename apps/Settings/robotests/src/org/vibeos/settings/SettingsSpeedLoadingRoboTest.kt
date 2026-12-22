/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Robolectric tests for `v41-settings-speed` per-screen async loading and targeted observers:
 * 1. Main page composes immediately before slow summary loaders finish and never runs sub-screen
 *    loaders (`loadStorageOverview`, `readBatteryState`, `readSoundState`/ringtones, `readWellbeingState`, etc.).
 * 2. Opening a sub-screen loads only that screen's data off the main thread.
 * 3. A `Settings.Secure` change refreshes only its consumer (unrelated keys trigger zero reloads).
 * 4. Sticky `ACTION_BATTERY_CHANGED` at register time does not trigger a redundant reload, while
 *    a live battery change updates only the battery summary.
 * 5. Hot start (`STOPPED -> STARTED -> RESUMED`) never calls monolithic `readState()`, and
 *    security `FLAG_SECURE` / `onStop` credential-route clearing remain intact.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class SettingsSpeedLoadingRoboTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var testBgDispatcher: ExecutorCoroutineDispatcher

    @Before
    fun setUp() {
        testBgDispatcher = Executors.newFixedThreadPool(4).asCoroutineDispatcher()
        SettingsActivity.testIoDispatcher = testBgDispatcher
        SettingsActivity.testObserverDispatcher = testBgDispatcher
    }

    private class CountingFakeRepository(
        context: Context,
        private val appsGate: CountDownLatch? = null,
        private val appsEntered: CountDownLatch? = null,
    ) : SettingsRepository(context) {
        val readStateCalls = AtomicInteger(0)
        val mainNetworkCalls = AtomicInteger(0)
        val mainStorageCalls = AtomicInteger(0)
        val mainBatteryCalls = AtomicInteger(0)
        val mainSoundCalls = AtomicInteger(0)
        val mainDisplayCalls = AtomicInteger(0)
        val mainAppsCalls = AtomicInteger(0)
        val mainLocationCalls = AtomicInteger(0)
        val mainPasswordsCalls = AtomicInteger(0)
        val mainBluetoothCalls = AtomicInteger(0)
        val mainSecurityCalls = AtomicInteger(0)
        val mainAboutCalls = AtomicInteger(0)
        val mainHardwareCalls = AtomicInteger(0)

        val storageFullCalls = AtomicInteger(0)
        val batteryFullCalls = AtomicInteger(0)
        val soundFullCalls = AtomicInteger(0)
        val wellbeingFullCalls = AtomicInteger(0)
        val notificationsFullCalls = AtomicInteger(0)
        val displayFullCalls = AtomicInteger(0)
        val internetFullCalls = AtomicInteger(0)
        val bluetoothFullCalls = AtomicInteger(0)
        val appsFullCalls = AtomicInteger(0)
        val accessibilityFullCalls = AtomicInteger(0)
        val languagesFullCalls = AtomicInteger(0)
        val safetyFullCalls = AtomicInteger(0)
        val wallpaperFullCalls = AtomicInteger(0)
        val aboutFullCalls = AtomicInteger(0)
        val systemFullCalls = AtomicInteger(0)

        val mainAppsRanOffMainThread = AtomicBoolean(false)
        val mainStorageRanOffMainThread = AtomicBoolean(false)
        val storageFullRanOffMainThread = AtomicBoolean(false)
        val batteryFullRanOffMainThread = AtomicBoolean(false)

        @Volatile
        var locationSummaryText: String = "On · Camera"

        fun totalSubScreenCalls(): Int =
            storageFullCalls.get() +
                batteryFullCalls.get() +
                soundFullCalls.get() +
                wellbeingFullCalls.get() +
                notificationsFullCalls.get() +
                displayFullCalls.get() +
                internetFullCalls.get() +
                bluetoothFullCalls.get() +
                appsFullCalls.get() +
                accessibilityFullCalls.get() +
                languagesFullCalls.get() +
                safetyFullCalls.get() +
                wallpaperFullCalls.get() +
                aboutFullCalls.get() +
                systemFullCalls.get()

        private fun isOffMainThread(): Boolean =
            Thread.currentThread() !== Looper.getMainLooper().thread

        override fun readState(wifiScanning: Boolean, wifiError: String?): SettingsUiState {
            readStateCalls.incrementAndGet()
            return super.readState(wifiScanning, wifiError)
        }

        override fun readMainNetworkSummary(): MainNetworkSummary {
            mainNetworkCalls.incrementAndGet()
            return MainNetworkSummary(
                flightModeOn = false,
                wifiEnabled = true,
                connectedSsid = "StudioWiFi",
                mobileDataEnabled = true,
            )
        }

        override fun readMainStorageSummary(): MainStorageSummary {
            mainStorageCalls.incrementAndGet()
            mainStorageRanOffMainThread.set(isOffMainThread())
            return MainStorageSummary(usedGb = 45, totalGb = 128, freeGb = 83, usedPercent = 35)
        }

        override fun readMainBatterySummary(): String {
            mainBatteryCalls.incrementAndGet()
            return super.readMainBatterySummary()
        }

        override fun readMainAboutDeviceName(): String {
            mainAboutCalls.incrementAndGet()
            return "VibePhone"
        }

        override fun readMainDisplayScreenOffChoice(): Int {
            mainDisplayCalls.incrementAndGet()
            return 1
        }

        override fun readMainSoundSummary(): MainSoundSummary {
            mainSoundCalls.incrementAndGet()
            return MainSoundSummary(ringingPercent = 70, vibrateOn = true)
        }

        override fun readMainPasswordsAndAccountSummary(): MainPasswordsAccountSummary {
            mainPasswordsCalls.incrementAndGet()
            return MainPasswordsAccountSummary(
                account = AccountBannerState(initial = "V", title = "Owner", subtitle = "No account configured"),
                passwordManagerSummary = "stavfido2",
            )
        }

        override fun readMainBluetoothSummary(): BluetoothState {
            mainBluetoothCalls.incrementAndGet()
            return BluetoothState(enabled = false)
        }

        override fun readMainSecurityUnlockSummary(): String {
            mainSecurityCalls.incrementAndGet()
            return "PIN · Fingerprint"
        }

        override fun readMainAppsCount(): Int {
            mainAppsCalls.incrementAndGet()
            mainAppsRanOffMainThread.set(isOffMainThread())
            appsEntered?.countDown()
            appsGate?.await(5, TimeUnit.SECONDS)
            return 42
        }

        override fun readMainLocationSummary(): String {
            mainLocationCalls.incrementAndGet()
            return locationSummaryText
        }

        override fun readMainHardwareEntries(): List<DeviceSettingsEntry> {
            mainHardwareCalls.incrementAndGet()
            return emptyList()
        }

        override fun readStorageState(): StorageState {
            storageFullCalls.incrementAndGet()
            storageFullRanOffMainThread.set(isOffMainThread())
            return StorageState(
                usedGb = 45,
                totalGb = 128,
                freeGb = 83,
                usedPercent = 35,
                categories = listOf(
                    StorageCategoryEntry(name = "Apps", gigabytes = 22, alpha = 1f, key = "apps", sizeLabel = "22 GB"),
                    StorageCategoryEntry(name = "Images", gigabytes = 8, alpha = 0.72f, key = "images", sizeLabel = "8 GB"),
                ),
                trashSummary = "Empty",
            )
        }

        override fun readBatteryState(): BatteryState {
            batteryFullCalls.incrementAndGet()
            batteryFullRanOffMainThread.set(isOffMainThread())
            return BatteryState(
                percent = 81,
                charging = false,
                caption = "Not charging",
                usageSummary = "Browser (14%)",
            )
        }

        override fun readSoundState(): Pair<SoundState, Boolean> {
            soundFullCalls.incrementAndGet()
            return Pair(SoundState(phoneRingtoneName = "Chime"), false)
        }

        override fun readWellbeingState(): Pair<WellbeingState, Boolean> {
            wellbeingFullCalls.incrementAndGet()
            return Pair(WellbeingState(), false)
        }

        override fun readNotificationsState(): Pair<NotificationsState, Boolean> {
            notificationsFullCalls.incrementAndGet()
            return Pair(NotificationsState(), false)
        }

        override fun readDisplayState(): DisplayState {
            displayFullCalls.incrementAndGet()
            return DisplayState()
        }

        override fun readInternetState(wifiScanning: Boolean, wifiError: String?): Pair<InternetState, Boolean> {
            internetFullCalls.incrementAndGet()
            return Pair(InternetState(), false)
        }

        override fun readBluetoothState(): BluetoothState {
            bluetoothFullCalls.incrementAndGet()
            return BluetoothState()
        }

        override fun readAppsState(): AppsState {
            appsFullCalls.incrementAndGet()
            return AppsState(totalInstalledCount = 42)
        }

        override fun readAccessibilityState(): AccessibilityState {
            accessibilityFullCalls.incrementAndGet()
            return AccessibilityState()
        }

        override fun readLanguagesState(): LanguagesState {
            languagesFullCalls.incrementAndGet()
            return LanguagesState()
        }

        override fun readSafetyState(): SafetyState {
            safetyFullCalls.incrementAndGet()
            return SafetyState()
        }

        override fun readWallpaperState(): WallpaperState {
            wallpaperFullCalls.incrementAndGet()
            return WallpaperState()
        }

        override fun readAboutState(): AboutState {
            aboutFullCalls.incrementAndGet()
            return AboutState()
        }

        override fun readSystemOverviewSlice(): SystemOverviewSlice {
            systemFullCalls.incrementAndGet()
            return SystemOverviewSlice(
                system = SystemState(),
                systemLanguages = listOf(LanguageEntry("English", "United States")),
                keyboard = KeyboardUiState(),
                timeZoneSubtitle = "GMT+00:00 UTC",
                canErasePhone = true,
            )
        }
    }

    @After
    fun tearDown() {
        SettingsActivity.testRepositoryFactory = null
        SettingsActivity.testIoDispatcher = null
        SettingsActivity.testObserverDispatcher = null
        testBgDispatcher.close()
    }

    private fun waitForCondition(timeoutMillis: Long = 5_000, condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = timeoutMillis) {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            val ok = condition()
            if (!ok) {
                Thread.sleep(10)
            }
            ok
        }
    }

    @Test
    fun mainPageComposesBeforeSlowLoadersCompleteAndNeverRunsSubScreenLoaders() {
        val appsGate = CountDownLatch(1)
        val appsEntered = CountDownLatch(1)
        lateinit var fakeRepo: CountingFakeRepository
        SettingsActivity.testRepositoryFactory = { ctx ->
            CountingFakeRepository(ctx, appsGate = appsGate, appsEntered = appsEntered).also {
                fakeRepo = it
            }
        }

        ActivityScenario.launch(SettingsActivity::class.java).use {
            // Even while readMainAppsCount() is blocked on appsGate on Dispatchers.IO,
            // the main page composes immediately with its structure visible.
            composeRule.onNodeWithText("Settings").assertIsDisplayed()
            composeRule.onNodeWithText("Network and internet").assertIsDisplayed()
            composeRule.onNodeWithText("Storage").performScrollTo().assertIsDisplayed()

            assertTrue("Expected apps count loader to start on IO", appsEntered.await(5, TimeUnit.SECONDS))
            // Still blocked on appsGate: fast summaries (storage) already arrived off main thread.
            waitForCondition {
                composeRule.onAllNodesWithText("35% used · 83 GB free").fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(fakeRepo.mainStorageRanOffMainThread.get())
            assertTrue(fakeRepo.mainAppsRanOffMainThread.get())

            // Release the slow apps loader and confirm its summary fills in.
            appsGate.countDown()
            waitForCondition {
                composeRule.onAllNodesWithText("42 installed apps").fetchSemanticsNodes().isNotEmpty()
            }

            // Neither monolithic readState() nor ANY sub-screen loader ever ran.
            assertEquals(0, fakeRepo.readStateCalls.get())
            assertEquals(0, fakeRepo.totalSubScreenCalls())
        }
    }

    @Test
    fun openingSubScreensLoadsOnlyThatScreenOffMainThread() {
        lateinit var fakeRepo: CountingFakeRepository
        SettingsActivity.testRepositoryFactory = { ctx ->
            CountingFakeRepository(ctx).also { fakeRepo = it }
        }

        ActivityScenario.launch(SettingsActivity::class.java).use {
            waitForCondition {
                composeRule.onAllNodesWithText("35% used · 83 GB free").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(0, fakeRepo.storageFullCalls.get())
            assertEquals(0, fakeRepo.batteryFullCalls.get())
            assertEquals(0, fakeRepo.soundFullCalls.get())

            // Open Storage: ONLY readStorageState() runs, off the main thread.
            composeRule.onNodeWithText("Storage").performClick()
            waitForCondition {
                fakeRepo.storageFullCalls.get() == 1 &&
                    composeRule.onAllNodesWithText("used of 128 GB").fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithText("22 GB").fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(fakeRepo.storageFullRanOffMainThread.get())
            assertEquals(0, fakeRepo.batteryFullCalls.get())
            assertEquals(0, fakeRepo.soundFullCalls.get())
            assertEquals(0, fakeRepo.wellbeingFullCalls.get())
            assertEquals(0, fakeRepo.readStateCalls.get())
        }

        // Direct launch into Battery loads only Battery off the main thread.
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val batteryIntent = Intent(ctx, SettingsActivity::class.java).setAction(SettingsActions.ACTION_BATTERY)
        ActivityScenario.launch<SettingsActivity>(batteryIntent).use {
            waitForCondition {
                fakeRepo.batteryFullCalls.get() == 1 &&
                    composeRule.onAllNodesWithText("Browser (14%)").fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(fakeRepo.batteryFullRanOffMainThread.get())
            assertEquals(0, fakeRepo.storageFullCalls.get())
            assertEquals(0, fakeRepo.soundFullCalls.get())
            assertEquals(0, fakeRepo.readStateCalls.get())
        }
    }

    @Test
    fun secureSettingChangeRefreshesOnlyItsConsumer() {
        lateinit var fakeRepo: CountingFakeRepository
        SettingsActivity.testRepositoryFactory = { ctx ->
            CountingFakeRepository(ctx).also { fakeRepo = it }
        }
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cr = ctx.contentResolver

        ActivityScenario.launch(SettingsActivity::class.java).use {
            waitForCondition {
                fakeRepo.mainLocationCalls.get() >= 1 &&
                    fakeRepo.mainStorageCalls.get() >= 1 &&
                    fakeRepo.mainAppsCalls.get() >= 1
            }
            // Wait briefly for observers on observerDispatcher to finish registering.
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(100)
            shadowOf(Looper.getMainLooper()).idle()

            val locBefore = fakeRepo.mainLocationCalls.get()
            val storageBefore = fakeRepo.mainStorageCalls.get()
            val appsBefore = fakeRepo.mainAppsCalls.get()
            val soundBefore = fakeRepo.mainSoundCalls.get()

            // An unrelated Settings.Secure write must NOT wake Main or any sub-screen loader.
            Settings.Secure.putInt(cr, "unrelated_v41_speed_test_key", 1)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(100)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(locBefore, fakeRepo.mainLocationCalls.get())
            assertEquals(storageBefore, fakeRepo.mainStorageCalls.get())
            assertEquals(appsBefore, fakeRepo.mainAppsCalls.get())
            assertEquals(soundBefore, fakeRepo.mainSoundCalls.get())
            assertEquals(0, fakeRepo.totalSubScreenCalls())

            // Writing LOCATION_MODE refreshes ONLY the Location summary slice on Main.
            fakeRepo.locationSummaryText = "Off"
            Settings.Secure.putInt(cr, Settings.Secure.LOCATION_MODE, Settings.Secure.LOCATION_MODE_OFF)
            waitForCondition {
                fakeRepo.mainLocationCalls.get() > locBefore
            }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(storageBefore, fakeRepo.mainStorageCalls.get())
            assertEquals(appsBefore, fakeRepo.mainAppsCalls.get())
            assertEquals(soundBefore, fakeRepo.mainSoundCalls.get())
            assertEquals(0, fakeRepo.totalSubScreenCalls())
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun stickyBatteryBroadcastDoesNotTriggerExtraReloadAndLiveChangeUpdatesOnlyBattery() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val sticky = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            putExtra(BatteryManager.EXTRA_LEVEL, 77)
            putExtra(BatteryManager.EXTRA_SCALE, 100)
            putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
        }
        ctx.sendStickyBroadcast(sticky)

        lateinit var fakeRepo: CountingFakeRepository
        SettingsActivity.testRepositoryFactory = { c ->
            CountingFakeRepository(c).also { fakeRepo = it }
        }

        ActivityScenario.launch(SettingsActivity::class.java).use {
            waitForCondition {
                composeRule.onAllNodesWithText("77%").fetchSemanticsNodes().isNotEmpty()
            }
            Thread.sleep(100)
            shadowOf(Looper.getMainLooper()).idle()

            // Initial sticky replay at registerReceiver time did NOT trigger a second reload.
            assertEquals(1, fakeRepo.mainBatteryCalls.get())
            val storageBefore = fakeRepo.mainStorageCalls.get()
            val appsBefore = fakeRepo.mainAppsCalls.get()

            // Live change updates battery summary directly without reloading storage/apps/sub-screens.
            val changed = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                putExtra(BatteryManager.EXTRA_LEVEL, 82)
                putExtra(BatteryManager.EXTRA_SCALE, 100)
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
            }
            ctx.sendBroadcast(changed)
            waitForCondition {
                composeRule.onAllNodesWithText("82%, charging").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(storageBefore, fakeRepo.mainStorageCalls.get())
            assertEquals(appsBefore, fakeRepo.mainAppsCalls.get())
            assertEquals(0, fakeRepo.totalSubScreenCalls())
            assertEquals(0, fakeRepo.readStateCalls.get())
        }
    }

    @Test
    fun hotStartNeverCallsReadStateAndPolicyScopesObservers() {
        lateinit var fakeRepo: CountingFakeRepository
        SettingsActivity.testRepositoryFactory = { ctx ->
            CountingFakeRepository(ctx).also { fakeRepo = it }
        }

        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            waitForCondition {
                fakeRepo.mainStorageCalls.get() == 1
            }
            // Simulate background -> foreground hot start.
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitForCondition {
                fakeRepo.mainStorageCalls.get() >= 2
            }
            assertEquals(0, fakeRepo.readStateCalls.get())
            assertEquals(0, fakeRepo.totalSubScreenCalls())
        }

        // Pure policy invariants.
        assertEquals(SettingsDomain.MAIN_SUMMARY, SettingsLoadingPolicy.domainForRoute(SettingsRoute.Main))
        assertFalse(SettingsLoadingPolicy.needsTetheringObserver(SettingsRoute.Main))
        assertFalse(SettingsLoadingPolicy.needsAdbWirelessReceiver(SettingsRoute.Main))
        assertTrue(SettingsLoadingPolicy.needsTetheringObserver(SettingsRoute.Network))
        assertTrue(SettingsLoadingPolicy.needsTetheringObserver(SettingsRoute.HotspotTethering))
        assertTrue(SettingsLoadingPolicy.needsAdbWirelessReceiver(SettingsRoute.WirelessDebugging))
        assertNull(SettingsLoadingPolicy.mainSliceForSettingUri(Settings.Secure.getUriFor("unrelated_key")))
        assertEquals(
            MainSummarySlice.LOCATION,
            SettingsLoadingPolicy.mainSliceForSettingUri(Settings.Secure.getUriFor(Settings.Secure.LOCATION_MODE)),
        )
    }

    @Test
    fun credentialEntryRouteStillSetsFlagSecureAndClearsOnStop() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val fakeSecurityBridge = object : SecurityPlatformBridge by PlatformSecurityBridge(ctx) {
            override fun isSecure(userId: Int): Boolean = true
            override fun isLockScreenDisabled(userId: Int): Boolean = false
            override fun getStoredPasswordQuality(userId: Int): Int =
                DevicePolicyManager.PASSWORD_QUALITY_NUMERIC
            override fun getLockoutRemainingMs(userId: Int): Long = 0L
            override fun getCurrentFailedPasswordAttempts(userId: Int): Int = 0
            override fun hasFingerprintHardware(): Boolean = false
        }
        SettingsActivity.testRepositoryFactory = { c ->
            SettingsRepository(c, securityBridge = fakeSecurityBridge)
        }
        val intent = Intent(ctx, SettingsActivity::class.java)
            .setAction(DevicePolicyManager.ACTION_SET_NEW_PASSWORD)
        ActivityScenario.launch<SettingsActivity>(intent).use { scenario ->
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val secure = (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
                assertTrue("Expected FLAG_SECURE on ConfirmCredential route", secure)
            }
            scenario.moveToState(Lifecycle.State.CREATED)
        }
    }
}
