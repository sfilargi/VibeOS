/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.controls

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.rememberDrawerState
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Host Robolectric Compose and Native Graphics (RNG) verification for the VibeOS v5 Quick Settings
 * Panel (`PanelShade`, `PanelExpanded`, `PanelEdit`, `PanelInternet`, `PanelBluetooth`),
 * [RamsControlsController], and [RamsControlsViewFactory] at exact OnePlus 15R (`macan`) geometry.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class RamsControlsRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val fixedNow = LocalDateTime.of(2026, 12, 18, 9, 41)

    @Test
    fun expandedPanelNavigatesToEditInternetBluetoothAndSecondaryPage() {
        var state by mutableStateOf(
            RamsControlsState(
                batteryPercent = 82,
                charging = false,
                flightMode = false,
                connection = ControlsConnection.Wifi,
                wifiEnabled = true,
                wifiSsid = "Home",
                bluetoothEnabled = true,
                bluetoothConnectedName = "Studio Buds",
                brightnessPercent = 70,
                autoBrightness = false,
                showAutoBrightness = true,
                mediaPercent = 40,
                silenced = false,
                hasTorch = true,
                torchOn = false,
            ),
        )
        var torchCalls = 0
        var powerOpened = 0
        var settingsOpened = 0

        val bitmap = screenshotRule.captureScreen("controls-v5-expanded") {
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
                    onWifiToggle = { state = state.copy(wifiEnabled = it) },
                    onBluetoothToggle = { state = state.copy(bluetoothEnabled = it) },
                    onOpenSettings = { settingsOpened++ },
                    onOpenPowerMenu = { powerOpened++ },
                ),
                fullScreen = true,
                initialPage = VibePanelPage.Expanded,
                nowOverride = fixedNow,
            )
        }

        assertEquals(1272, bitmap.width)
        assertEquals(2800, bitmap.height)
        assertEquals("v5 panel canvas must be pure black", AndroidColor.BLACK, bitmap.getPixel(10, 10))

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Brightness").assertIsDisplayed()
        rule.onNodeWithText("Internet").assertIsDisplayed()
        rule.onNodeWithText("Bluetooth").assertIsDisplayed()
        rule.onNodeWithText("Torch").assertIsDisplayed()
        rule.onNodeWithText("Do Not Disturb").assertIsDisplayed()
        rule.onNodeWithText("Airplane mode").assertIsDisplayed()

        // Toggle Torch, DND, Airplane mode directly.
        rule.onNodeWithTag("rams_controls_tile_torch").performClick()
        rule.onNodeWithTag("rams_controls_tile_dnd").performClick()
        rule.onNodeWithTag("rams_controls_tile_plane").performClick()
        rule.waitForIdle()
        assertTrue(state.torchOn)
        assertTrue(state.silenced)
        assertTrue(state.flightMode)
        assertEquals(1, torchCalls)

        // Thermal lockout blocks torch toggle.
        state = state.copy(torchUnavailableReason = TorchUnavailableReason.HighTemperature)
        rule.waitForIdle()
        rule.onNodeWithText("Too warm").assertIsDisplayed()
        rule.onNodeWithTag("rams_controls_tile_torch").performClick()
        rule.waitForIdle()
        assertEquals("Thermal lockout must block torch toggle", 1, torchCalls)

        // Tap Internet -> opens PanelInternet dialog -> Done returns.
        rule.onNodeWithTag("rams_controls_tile_wifi").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Mobile data").assertIsDisplayed()
        rule.onNodeWithText("See all networks").assertIsDisplayed()
        rule.onNodeWithText("Done").performClick()
        rule.waitForIdle()

        // Tap Bluetooth -> opens PanelBluetooth dialog -> Done returns.
        rule.onNodeWithTag("rams_controls_tile_bt").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Pair new device").assertIsDisplayed()
        rule.onNodeWithText("Done").performClick()
        rule.waitForIdle()

        // Tap Edit tiles -> opens PanelEdit -> Done returns.
        rule.onNodeWithContentDescription("Edit tiles").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Edit tiles").assertIsDisplayed()
        rule.onNodeWithText("Done").performClick()
        rule.waitForIdle()

        // Switch to page 2 -> shows owner-required Auto-brightness & Media volume controls.
        rule.onNodeWithContentDescription("Switch quick settings page").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Auto-brightness").assertIsDisplayed()
        rule.onNodeWithText("Set by hand").assertIsDisplayed()
        rule.onNodeWithTag("rams_controls_auto_brightness").performClick()
        rule.waitForIdle()
        assertTrue(state.autoBrightness)
        rule.onNodeWithText("Adjusts to the light around you").assertIsDisplayed()
        rule.onNodeWithTag("rams_controls_media").assertIsDisplayed()

        // Settings & Power buttons fire callbacks.
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.onNodeWithContentDescription("Power menu").performClick()
        assertEquals(1, settingsOpened)
        assertEquals(1, powerOpened)
    }

    @Test
    fun shadeExpandsToQuickSettingsAndUpwardFlingDismissesDrawer() {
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
                initialPage = VibePanelPage.Shade,
            )
        }

        screenshotRule.composeRule.runOnIdle { drawerRef!!.jumpTo(1f) }
        screenshotRule.composeRule.waitForIdle()

        // Shade shows grabber to expand into Quick Settings.
        screenshotRule.composeRule.onNodeWithContentDescription("Expand quick settings").performClick()
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithText("Brightness").assertIsDisplayed()

        // Upward fling dismisses drawer.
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
            val batteryIntent = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                putExtra(BatteryManager.EXTRA_LEVEL, 73)
                putExtra(BatteryManager.EXTRA_SCALE, 100)
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
            }
            controller.applyBatteryIntent(batteryIntent)
            assertEquals(73, controller.state.value.batteryPercent)
            assertTrue(controller.state.value.charging)

            controller.setAutoBrightness(true)
            assertEquals(
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1),
            )
            assertTrue(controller.state.value.autoBrightness)

            controller.setBrightnessPercent(65)
            assertEquals(65, bridgedBrightness)
            assertEquals(
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1),
            )

            controller.setAutoBrightness(false)
            assertFalse(controller.state.value.autoBrightness)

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

            controller.setFlightMode(true)
            assertEquals(true, bridgedFlightMode)
            assertFalse(controller.state.value.flightMode)
            controller.refreshFlightMode()
            assertTrue(controller.state.value.flightMode)

            controller.setAutoRotate(true)
            assertTrue(controller.state.value.autoRotate)
            controller.setAutoRotate(false)
            assertFalse(controller.state.value.autoRotate)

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

            Settings.System.putInt(context.contentResolver, RamsControlsLogic.SETTING_FLASHLIGHT_HIDE_ICON, 1)
            controller.refreshTorchThermalLockout()
            assertEquals(TorchUnavailableReason.HighTemperature, controller.state.value.torchUnavailableReason)
            assertFalse(controller.state.value.torchOn)

            Settings.System.putInt(context.contentResolver, RamsControlsLogic.SETTING_FLASHLIGHT_HIDE_ICON, 0)
            controller.refreshTorchThermalLockout()
            assertEquals(TorchUnavailableReason.None, controller.state.value.torchUnavailableReason)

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

    /**
     * The gear must start an intent that resolves under startActivity's MATCH_DEFAULT_ONLY rule:
     * release 34's implicit MAIN/LAUNCHER intent did not (START_INTENT_NOT_RESOLVED, owner
     * 2026-12-19 "the settings button ... is crashing the control panel").
     */
    @Test
    fun gearIntentNamesTheSettingsLauncherActivity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val component = ComponentName(RamsControlsIntents.SETTINGS_PACKAGE, "org.vibeos.settings.SettingsActivity")
        val pm = shadowOf(context.packageManager)
        assertNull(RamsControlsIntents.settingsIntent(context))

        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )

        val intent = RamsControlsIntents.settingsIntent(context)
        assertNotNull(intent)
        assertEquals(component, intent!!.component)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertNotNull(context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY))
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
            controller.setFlightMode(true)
            assertFalse(controller.state.value.flightMode)
            assertEquals(0, Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, -1))

            val beforePct = controller.state.value.brightnessPercent
            controller.setBrightnessPercent(90)
            assertEquals(beforePct, controller.state.value.brightnessPercent)
            assertEquals(77, Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1))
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
