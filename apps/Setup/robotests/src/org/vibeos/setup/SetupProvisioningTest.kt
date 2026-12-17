/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.setup

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class SetupProvisioningTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun completeSetupWritesProvisionedSettingsDisablesActivityAndLaunchesHome() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val resolver = context.contentResolver
        val component = ComponentName(context, SetupActivity::class.java)

        // Fresh wiped-data state: neither flag is set and SetupActivity is enabled.
        Settings.Global.putInt(resolver, Settings.Global.DEVICE_PROVISIONED, 0)
        Settings.Secure.putInt(resolver, Settings.Secure.USER_SETUP_COMPLETE, 0)
        context.packageManager.setComponentEnabledSetting(
            component,
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            PackageManager.DONT_KILL_APP,
        )
        assertFalse(SetupProvisioner.isAlreadyProvisioned(resolver))

        var launchedIntent: Intent? = null
        SetupProvisioner.completeSetup(
            context = context,
            activityClass = SetupActivity::class.java,
            launchHome = { launchedIntent = it },
        )

        assertEquals(1, Settings.Global.getInt(resolver, Settings.Global.DEVICE_PROVISIONED, 0))
        assertEquals(1, Settings.Secure.getInt(resolver, Settings.Secure.USER_SETUP_COMPLETE, 0))
        assertTrue(SetupProvisioner.isAlreadyProvisioned(resolver))

        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            context.packageManager.getComponentEnabledSetting(component),
        )

        val home = launchedIntent
        assertNotNull("Expected HOME intent to be launched on completion", home)
        assertEquals(Intent.ACTION_MAIN, home!!.action)
        assertTrue(home.hasCategory(Intent.CATEGORY_HOME))
        assertTrue((home.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertTrue((home.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK) != 0)
    }

    @Test
    fun alreadyProvisionedRequiresBothGlobalAndSecureFlags() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val resolver = context.contentResolver

        Settings.Global.putInt(resolver, Settings.Global.DEVICE_PROVISIONED, 1)
        Settings.Secure.putInt(resolver, Settings.Secure.USER_SETUP_COMPLETE, 0)
        assertFalse(SetupProvisioner.isAlreadyProvisioned(resolver))

        Settings.Global.putInt(resolver, Settings.Global.DEVICE_PROVISIONED, 0)
        Settings.Secure.putInt(resolver, Settings.Secure.USER_SETUP_COMPLETE, 1)
        assertFalse(SetupProvisioner.isAlreadyProvisioned(resolver))

        Settings.Global.putInt(resolver, Settings.Global.DEVICE_PROVISIONED, 1)
        Settings.Secure.putInt(resolver, Settings.Secure.USER_SETUP_COMPLETE, 1)
        assertTrue(SetupProvisioner.isAlreadyProvisioned(resolver))
    }

    @Test
    fun ensureRamsKeyboardDefaultSetsDefaultAndPreservesOtherImes() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val resolver = context.contentResolver
        Settings.Secure.putString(
            resolver,
            Settings.Secure.ENABLED_INPUT_METHODS,
            "com.example.other/.Ime",
        )

        SetupProvisioner.ensureRamsKeyboardDefault(context, SetupLanguage.GREEK)

        assertEquals(
            SetupProvisioner.RAMS_IME_ID,
            Settings.Secure.getString(resolver, Settings.Secure.DEFAULT_INPUT_METHOD),
        )
        val enabled = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_INPUT_METHODS)
        assertEquals("${SetupProvisioner.RAMS_IME_ID}:com.example.other/.Ime", enabled)

        // Calling a second time must not duplicate RamsKeyboard.
        SetupProvisioner.ensureRamsKeyboardDefault(context, SetupLanguage.ENGLISH)
        assertEquals(
            "${SetupProvisioner.RAMS_IME_ID}:com.example.other/.Ime",
            Settings.Secure.getString(resolver, Settings.Secure.ENABLED_INPUT_METHODS),
        )
    }

    @Test
    fun timeZoneFormattingAndFilteringWorkOffline() {
        val sampleInstant = Instant.parse("2026-12-13T20:10:00Z")
        assertEquals("Sun 13 Dec 2026 · 20:10", SetupTimeZones.formatDateTime(sampleInstant, ZoneId.of("UTC")))
        assertEquals("UTC", SetupTimeZones.formatOffset(ZoneId.of("UTC"), sampleInstant))
        assertEquals("UTC+02:00", SetupTimeZones.formatOffset(ZoneId.of("Europe/Athens"), sampleInstant))
        assertEquals("Athens · UTC+02:00", SetupTimeZones.formatSummary("Europe/Athens", sampleInstant))

        val options = listOf(
            TimeZoneOption("Europe/Athens", "Athens", "Europe · UTC+02:00"),
            TimeZoneOption("Europe/London", "London", "Europe · UTC"),
            TimeZoneOption("America/New_York", "New York", "America · UTC−05:00"),
        )
        val state = SetupUiState(timeZones = options, timeZoneQuery = "athens")
        assertEquals(listOf(options[0]), state.filteredTimeZones())
    }

    @Test
    fun renderAllSetupStepsAndVerifyInteractions() {
        var selectedLanguage: SetupLanguage? = null
        var nextClicks = 0
        var skipClicks = 0
        var backClicks = 0
        var doneClicks = 0
        var wifiToggled: Boolean? = null
        var euiccOpened = 0
        var pinOpened = 0
        var fpOpened = 0

        val sampleTimeZones = listOf(
            TimeZoneOption("Europe/Athens", "Athens", "Europe · UTC+02:00"),
            TimeZoneOption("Europe/Berlin", "Berlin", "Europe · UTC+01:00"),
            TimeZoneOption("Europe/London", "London", "Europe · UTC"),
            TimeZoneOption("America/New_York", "New York", "America · UTC−05:00"),
        )

        // Step 1: Language
        val langBitmap = screenshotRule.captureScreen("setup-language") {
            MockScreen(status = null) {
                SetupScreenContent(
                    state = SetupUiState(
                        step = SetupStep.LANGUAGE,
                        language = SetupLanguage.ENGLISH,
                    ),
                    onSelectLanguage = { selectedLanguage = it },
                    onNext = { nextClicks++ },
                )
            }
        }
        assertDimensionsAndPaperSurface(langBitmap)
        screenshotRule.composeRule.onNodeWithText("Language").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Ελληνικά").performClick()
        screenshotRule.composeRule.onNodeWithText("Next").performClick()
        assertEquals(SetupLanguage.GREEK, selectedLanguage)
        assertEquals(1, nextClicks)

        // Step 2: Network (SIM / eSIM / Wi-Fi)
        val networkBitmap = screenshotRule.captureScreen("setup-network") {
            MockScreen(status = null) {
                SetupScreenContent(
                    state = SetupUiState(
                        step = SetupStep.NETWORK,
                        simSummary = "No SIM inserted",
                        esimSummary = "Add or manage an eSIM",
                        esimAvailable = true,
                        wifiEnabled = false,
                        wifiSummary = "Off",
                    ),
                    onBack = { backClicks++ },
                    onOpenEuicc = { euiccOpened++ },
                    onToggleWifi = { wifiToggled = it },
                    onSkip = { skipClicks++ },
                    onNext = { nextClicks++ },
                )
            }
        }
        assertDimensionsAndPaperSurface(networkBitmap)
        screenshotRule.composeRule.onNodeWithText("Network").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithContentDescription("Back to Language").performClick()
        screenshotRule.composeRule.onNodeWithText("eSIM").performClick()
        screenshotRule.composeRule.onNode(hasText("Wi-Fi") and isToggleable()).performClick()
        screenshotRule.composeRule.onNodeWithText("Skip").performClick()
        assertEquals(1, backClicks)
        assertEquals(1, euiccOpened)
        assertEquals(true, wifiToggled)
        assertEquals(1, skipClicks)

        // Step 3: Date and time
        val dateTimeBitmap = screenshotRule.captureScreen("setup-datetime") {
            MockScreen(status = null) {
                SetupScreenContent(
                    state = SetupUiState(
                        step = SetupStep.DATE_TIME,
                        autoTime = true,
                        autoTimeZone = true,
                        formattedDateTime = "Sun 13 Dec 2026 · 20:10",
                        timeZoneId = "Europe/London",
                        timeZoneSummary = "London · UTC",
                    ),
                    onNext = { nextClicks++ },
                )
            }
        }
        assertDimensionsAndPaperSurface(dateTimeBitmap)
        screenshotRule.composeRule.onNode(hasText("Date and time") and isHeading()).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Sun 13 Dec 2026 · 20:10").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("London · UTC").assertIsDisplayed()

        // Sub-page: Time zone picker
        val tzBitmap = screenshotRule.captureScreen("setup-timezone") {
            MockScreen(status = null) {
                SetupScreenContent(
                    state = SetupUiState(
                        step = SetupStep.TIME_ZONE_PICKER,
                        timeZones = sampleTimeZones,
                    ),
                )
            }
        }
        assertDimensionsAndPaperSurface(tzBitmap)
        screenshotRule.composeRule.onNodeWithText("Time zone").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Athens").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("4 time zones").assertIsDisplayed()

        // Step 4: Lock PIN & Fingerprint
        val lockBitmap = screenshotRule.captureScreen("setup-lock") {
            MockScreen(status = null) {
                SetupScreenContent(
                    state = SetupUiState(
                        step = SetupStep.LOCK,
                        hasScreenLock = false,
                        hasFingerprint = false,
                        canEnrollFingerprint = true,
                    ),
                    onOpenPinEnroll = { pinOpened++ },
                    onOpenFingerprintEnroll = { fpOpened++ },
                    onFinish = { doneClicks++ },
                )
            }
        }
        assertDimensionsAndPaperSurface(lockBitmap)
        screenshotRule.composeRule.onNodeWithText("Lock").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Lock PIN").performClick()
        screenshotRule.composeRule.onNodeWithText("Fingerprint").performClick()
        screenshotRule.composeRule.onNodeWithText("Done").performClick()
        assertEquals(1, pinOpened)
        assertEquals(1, fpOpened)
        assertEquals(1, doneClicks)
    }

    @Test
    fun otaCleanupReceiverDisablesSetupComponentsOnlyWhenProvisioned() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val resolver = context.contentResolver
        val activityComp = ComponentName(context, SetupActivity::class.java)
        val receiverComp = ComponentName(context, SetupOtaCleanupReceiver::class.java)
        val receiver = SetupOtaCleanupReceiver()

        // Unprovisioned fresh boot: receiver must leave SetupActivity enabled.
        Settings.Global.putInt(resolver, Settings.Global.DEVICE_PROVISIONED, 0)
        Settings.Secure.putInt(resolver, Settings.Secure.USER_SETUP_COMPLETE, 0)
        context.packageManager.setComponentEnabledSetting(
            activityComp,
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            PackageManager.DONT_KILL_APP,
        )
        context.packageManager.setComponentEnabledSetting(
            receiverComp,
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            PackageManager.DONT_KILL_APP,
        )
        receiver.onReceive(context, Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED))
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            context.packageManager.getComponentEnabledSetting(activityComp),
        )

        // Already-provisioned OTA boot: receiver disables SetupActivity and itself.
        Settings.Global.putInt(resolver, Settings.Global.DEVICE_PROVISIONED, 1)
        Settings.Secure.putInt(resolver, Settings.Secure.USER_SETUP_COMPLETE, 1)
        receiver.onReceive(context, Intent(Intent.ACTION_PRE_BOOT_COMPLETED))
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            context.packageManager.getComponentEnabledSetting(activityComp),
        )
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            context.packageManager.getComponentEnabledSetting(receiverComp),
        )
    }

    @Test
    fun completeSetupPropagatesLaunchFailureAndErrorMessageRenders() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val result = SetupProvisioner.completeSetup(
            context = context,
            activityClass = SetupActivity::class.java,
            launchHome = { throw SecurityException("Simulated HOME launch failure") },
        )
        assertTrue(result.isFailure)

        screenshotRule.captureScreen("setup-error-banner") {
            MockScreen(status = null) {
                SetupScreenContent(
                    state = SetupUiState(
                        step = SetupStep.NETWORK,
                        errorMessage = "Could not change Wi-Fi state.",
                    ),
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Could not change Wi-Fi state.").assertIsDisplayed()
    }

    private fun assertDimensionsAndPaperSurface(bitmap: Bitmap) {
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bitmap.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bitmap.height)
        val sample = bitmap.getPixel(bitmap.width / 2, (bitmap.height * 0.72f).toInt())
        assertEquals(0xFFF2F2F0.toInt(), sample)
    }
}
