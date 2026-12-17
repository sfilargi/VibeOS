/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.controls

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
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
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.Glass
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.StatusLineState
import org.vibeos.rams.design.rememberDrawerState
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens

/**
 * Host Robolectric Compose and Native Graphics (RNG) screenshot verification for
 * [RamsControlsSheet], [RamsControlsContent], [RamsControlsController], and
 * [RamsControlsViewFactory] at exact OnePlus 15R (`macan`) geometry
 * (`424 x 933 dp`, `1272 x 2800 px @ 480 dpi`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class RamsControlsRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun controlsMatchesStorybookGolden() {
        val mockupState = RamsControlsState(
            batteryPercent = 100,
            charging = true,
            flightMode = false,
            connection = ControlsConnection.Wifi,
            brightnessPercent = 65,
            autoBrightness = false,
            showAutoBrightness = false,
            mediaPercent = 33,
            silenced = true,
            hasTorch = true,
            torchOn = false,
            torchUnavailableReason = TorchUnavailableReason.None,
        )
        val mockupStatus = StatusLineState(
            time = "20:06",
            date = "Sun 13 Dec",
            batteryPercent = 100,
            charging = true,
            online = true,
            flightMode = false,
        )

        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "controls-storybook-golden",
            expectedContent = StorybookScreens.getValue("controls"),
            actualContent = {
                Box(Modifier.fillMaxSize()) {
                    RamsControlsSheetFrame(
                        progress = 1f,
                        state = mockupState,
                        actions = RamsControlsActions(),
                        status = mockupStatus,
                        fullScreen = true,
                    )
                    Glass()
                }
            },
        )
        assertTrue(
            "Expected RamsControlsSheet to match ControlsMockup golden, got SSIM=${result.ssim}",
            result.ssim >= 0.99,
        )
    }

    @Test
    fun productionControlsWithAutoBrightnessAndDimmedScrimRendersCleanly() {
        val productionState = RamsControlsState(
            batteryPercent = 84,
            charging = false,
            flightMode = false,
            connection = ControlsConnection.Wifi,
            brightnessPercent = 65,
            autoBrightness = true,
            showAutoBrightness = true,
            mediaPercent = 33,
            silenced = true,
            hasTorch = true,
            torchOn = false,
            torchUnavailableReason = TorchUnavailableReason.None,
        )
        val status = StatusLineState(
            time = "20:06",
            date = "Sun 13 Dec",
            batteryPercent = 84,
            charging = false,
            online = true,
            flightMode = false,
        )

        val bitmap = screenshotRule.captureScreen("controls-production-auto-brightness") {
            Box(Modifier.fillMaxSize().background(Rams.Paper)) {
                RamsControlsSheetFrame(
                    progress = 1f,
                    state = productionState,
                    actions = RamsControlsActions(),
                    status = status,
                    fullScreen = false,
                )
                Glass()
            }
        }

        assertEquals(1272, bitmap.width)
        assertEquals(2800, bitmap.height)

        // Verify all production rows (including owner-required Auto-brightness) and touch targets.
        screenshotRule.composeRule.onNodeWithText("Controls").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Battery 84%  ·  Wi-Fi").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Auto-brightness").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Adjusts to the light around you").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Silence").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Torch").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Internet").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Flight mode").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Bluetooth").assertIsDisplayed()

        screenshotRule.composeRule.onNodeWithContentDescription("Close controls")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        screenshotRule.composeRule.onNodeWithTag("rams_controls_auto_brightness")
            .assertHeightIsAtLeast(48.dp)
        screenshotRule.composeRule.onNodeWithTag("rams_controls_flight_mode")
            .assertHeightIsAtLeast(48.dp)

        // Bottom region below the sheet must show the 0.22f dimmed scrim over Paper (darker than #F2F2F0).
        val scrimPixel = bitmap.getPixel(636, 2550)
        val r = AndroidColor.red(scrimPixel)
        val g = AndroidColor.green(scrimPixel)
        val b = AndroidColor.blue(scrimPixel)
        // Paper (242) blended with 22% Ink (38) ~= 197.
        assertTrue(
            "Expected dimmed 0.22f Ink scrim below sheet (~197), got rgb($r,$g,$b)",
            r in 180..215 && g in 180..215 && b in 180..215,
        )
    }

    @Test
    fun interactiveControlsToggleAndThermalLockoutBlocksTorch() {
        var state by mutableStateOf(
            RamsControlsState(
                brightnessPercent = 50,
                autoBrightness = false,
                showAutoBrightness = true,
                mediaPercent = 40,
                silenced = false,
                hasTorch = true,
                torchOn = false,
                flightMode = false,
            ),
        )
        var internetOpened = 0
        var bluetoothOpened = 0
        var torchCalls = 0

        screenshotRule.composeRule.setContent {
            RamsControlsSheetFrame(
                progress = 1f,
                state = state,
                actions = RamsControlsActions(
                    onAutoBrightnessToggle = { state = state.copy(autoBrightness = it) },
                    onSilenceToggle = { state = state.copy(silenced = it) },
                    onTorchToggle = {
                        torchCalls++
                        state = state.copy(torchOn = it)
                    },
                    onFlightModeToggle = { state = state.copy(flightMode = it) },
                    onOpenInternet = { internetOpened++ },
                    onOpenBluetooth = { bluetoothOpened++ },
                ),
                fullScreen = true,
            )
        }

        // Auto-brightness toggle flips copy from "Set by hand" to "Adjusts to the light around you".
        screenshotRule.composeRule.onNodeWithText("Set by hand").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithTag("rams_controls_auto_brightness").performClick()
        screenshotRule.composeRule.waitForIdle()
        assertTrue(state.autoBrightness)
        screenshotRule.composeRule.onNodeWithText("Adjusts to the light around you").assertIsDisplayed()

        // Silence & Flight mode toggles mutate state and wording immediately.
        screenshotRule.composeRule.onNodeWithTag("rams_controls_silence").performClick()
        screenshotRule.composeRule.onNodeWithTag("rams_controls_flight_mode").performClick()
        screenshotRule.composeRule.onNodeWithTag("rams_controls_torch").performClick()
        screenshotRule.composeRule.onNodeWithTag("rams_controls_internet").performClick()
        screenshotRule.composeRule.onNodeWithTag("rams_controls_bluetooth").performClick()
        screenshotRule.composeRule.waitForIdle()

        assertTrue(state.silenced)
        assertTrue(state.flightMode)
        assertTrue(state.torchOn)
        assertEquals(1, torchCalls)
        assertEquals(1, internetOpened)
        assertEquals(1, bluetoothOpened)
        screenshotRule.composeRule.onNodeWithText("All radios off").assertIsDisplayed()

        // High-temperature thermal lockout (patch 0019) disables torch and refuses clicks.
        state = state.copy(torchUnavailableReason = TorchUnavailableReason.HighTemperature)
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithText("Unavailable, phone is too warm").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithTag("rams_controls_torch").performClick()
        screenshotRule.composeRule.waitForIdle()
        assertEquals("Thermal lockout must block torch toggle", 1, torchCalls)
    }

    @Test
    fun closeKeyScrimTapAndUpwardFlingDismissDrawerSheet() {
        var drawerRef: DrawerState? = null
        var closeCount = 0

        screenshotRule.composeRule.setContent {
            val drawer = rememberDrawerState()
            drawerRef = drawer
            RamsControlsSheet(
                drawer = drawer,
                state = RamsControlsState(),
                actions = RamsControlsActions(onClose = { closeCount++ }),
                fullScreen = false,
            )
        }

        // 1. Open and dismiss via CloseKey.
        screenshotRule.composeRule.runOnIdle { drawerRef!!.jumpTo(1f) }
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithContentDescription("Close controls").performClick()
        screenshotRule.composeRule.mainClock.advanceTimeBy(300L)
        screenshotRule.composeRule.waitForIdle()
        assertEquals(0f, drawerRef!!.progress, 0.01f)
        assertEquals(1, closeCount)

        // 2. Open and dismiss via tapping dimmed scrim below the sheet (not through the sheet).
        screenshotRule.composeRule.runOnIdle { drawerRef!!.jumpTo(1f) }
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithTag("rams_controls_scrim").performTouchInput {
            click(Offset(centerX, bottom - 40f))
        }
        screenshotRule.composeRule.mainClock.advanceTimeBy(300L)
        screenshotRule.composeRule.waitForIdle()
        assertEquals(0f, drawerRef!!.progress, 0.01f)
        assertEquals(2, closeCount)

        // 3. Open and dismiss via upward fling on the sheet.
        screenshotRule.composeRule.runOnIdle { drawerRef!!.jumpTo(1f) }
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithTag("rams_controls_sheet").performTouchInput {
            swipeUp(startY = bottom * 0.9f, endY = top + 50f, durationMillis = 120L)
        }
        screenshotRule.composeRule.mainClock.advanceTimeBy(300L)
        screenshotRule.composeRule.waitForIdle()
        assertEquals(0f, drawerRef!!.progress, 0.01f)
    }

    @Test
    fun controllerReadsAndMutatesHardwareSettingsAndHandlesThermalLockout() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var bridgedFlightMode: Boolean? = null
        var bridgedBrightness: Int? = null
        val controller = RamsControlsController(
            context = context,
            bridge = RamsControlsSystemBridge(
                oplusFlashlightCompat = true,
                linearBrightnessSlider = true,
                onSetBrightnessPercent = { percent -> bridgedBrightness = percent },
                onSetFlightMode = { enabled ->
                    bridgedFlightMode = enabled
                    Settings.Global.putInt(
                        context.contentResolver,
                        Settings.Global.AIRPLANE_MODE_ON,
                        if (enabled) 1 else 0,
                    )
                },
            ),
        )
        controller.start()
        try {
            // Battery intent -> DeviceFacts state.
            val batteryIntent = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                putExtra(BatteryManager.EXTRA_LEVEL, 73)
                putExtra(BatteryManager.EXTRA_SCALE, 100)
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
            }
            controller.applyBatteryIntent(batteryIntent)
            assertEquals(73, controller.state.value.batteryPercent)
            assertTrue(controller.state.value.charging)

            // Auto-brightness writes Settings.System.SCREEN_BRIGHTNESS_MODE.
            controller.setAutoBrightness(true)
            assertEquals(
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
                Settings.System.getInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    -1,
                ),
            )
            assertTrue(controller.state.value.autoBrightness)

            // Dragging Brightness slider delegates to bridge and does NOT forcibly turn off Auto-brightness.
            controller.setBrightnessPercent(65)
            assertEquals(65, bridgedBrightness)
            assertEquals(
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
                Settings.System.getInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    -1,
                ),
            )

            controller.setAutoBrightness(false)
            assertEquals(
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                Settings.System.getInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    -1,
                ),
            )
            assertFalse(controller.state.value.autoBrightness)

            // Media volume writes AudioManager.STREAM_MUSIC and reads back cleanly.
            val am = context.getSystemService(AudioManager::class.java)!!
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            controller.setMediaVolumePercent(50)
            val expectedIdx = RamsControlsLogic.percentToVolumeIndex(50, 0, maxVol)
            assertEquals(expectedIdx, am.getStreamVolume(AudioManager.STREAM_MUSIC))
            controller.refreshMediaVolume()
            assertEquals(
                RamsControlsLogic.volumeIndexToPercent(expectedIdx, 0, maxVol),
                controller.state.value.mediaPercent,
            )

            // Flight mode delegates to bridge without faking state before OS confirms.
            controller.setFlightMode(true)
            assertEquals(true, bridgedFlightMode)
            assertFalse("Must not fake flightMode before OS/override confirms", controller.state.value.flightMode)
            controller.refreshFlightMode()
            assertTrue(controller.state.value.flightMode)
            assertEquals(
                1,
                Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0),
            )

            // Bridge overrides apply authoritative SystemUI interactor state cleanly.
            val merged = controller.mergeOverrides(
                RamsControlsBridgeOverrides(
                    brightnessPercent = 65,
                    autoBrightness = true,
                    mediaPercent = 80,
                    flightMode = false,
                ),
            )
            assertEquals(65, merged.brightnessPercent)
            assertTrue(merged.autoBrightness)
            assertEquals(80, merged.mediaPercent)
            assertFalse(merged.flightMode)

            // Patch 0019 thermal lockout: flashlight_hide_icon = 1 marks torch HighTemperature.
            Settings.System.putInt(
                context.contentResolver,
                RamsControlsLogic.SETTING_FLASHLIGHT_HIDE_ICON,
                1,
            )
            controller.refreshTorchThermalLockout()
            assertEquals(
                TorchUnavailableReason.HighTemperature,
                controller.state.value.torchUnavailableReason,
            )
            assertFalse(controller.state.value.torchOn)

            Settings.System.putInt(
                context.contentResolver,
                RamsControlsLogic.SETTING_FLASHLIGHT_HIDE_ICON,
                0,
            )
            controller.refreshTorchThermalLockout()
            assertEquals(
                TorchUnavailableReason.None,
                controller.state.value.torchUnavailableReason,
            )

            // Intent resolution for Internet & Bluetooth pages.
            val internet = RamsControlsIntents.internetIntent(context)
            val bluetooth = RamsControlsIntents.bluetoothIntent(context)
            assertNotNull(internet.action)
            assertNotNull(bluetooth.action)
            assertTrue((internet.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
            assertTrue((bluetooth.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        } finally {
            controller.stop()
            Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0)
        }
    }

    @Test
    fun failedHardwareCallsNeverFakeStateOrWriteRawSettings() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 77)

        val noConnOrDisplayContext = object : android.content.ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getSystemService(name: String): Any? = when (name) {
                Context.CONNECTIVITY_SERVICE, Context.DISPLAY_SERVICE -> null
                else -> super.getSystemService(name)
            }
        }
        val controller = RamsControlsController(context = noConnOrDisplayContext)
        controller.start()
        try {
            // Flight mode failure MUST NOT write raw AIRPLANE_MODE_ON or flip UI state.
            controller.setFlightMode(true)
            assertFalse(controller.state.value.flightMode)
            assertEquals(
                0,
                Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, -1),
            )

            // Brightness failure (no DisplayManager/BrightnessInfo) MUST NOT write legacy 0..255 setting.
            val beforePct = controller.state.value.brightnessPercent
            controller.setBrightnessPercent(90)
            assertEquals(beforePct, controller.state.value.brightnessPercent)
            assertEquals(
                77,
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1),
            )
        } finally {
            controller.stop()
        }
    }

    @Test
    fun viewFactoryHandlesBackKeyAndTriggerDoesNotSendBroadcastFallback() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val noSbmContext = object : android.content.ContextWrapper(context) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.STATUS_BAR_SERVICE) null else super.getSystemService(name)
        }
        RamsControlsTrigger.expandControls(noSbmContext)
        assertTrue(
            "RamsControlsTrigger must not fall back to custom broadcasts when StatusBarManager is absent",
            org.robolectric.Shadows.shadowOf(context as android.app.Application).broadcastIntents.isEmpty(),
        )

        var closed = 0
        val (view, owner) = RamsControlsViewFactory.create(
            context = context,
            onClose = { closed++ },
        )
        try {
            val handled = view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
            assertTrue(handled)
            assertEquals(1, closed)
        } finally {
            owner.onDestroy()
        }
    }
}
