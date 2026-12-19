/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.statusbar

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.os.BatteryManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.theme.VibePalette
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Host Robolectric Compose and Native Graphics (RNG) verification for VibeOS v5
 * [RamsStatusLine] and [RamsStatusLineController] at exact OnePlus 15R (`macan`)
 * geometry (`424 x 933 dp`, `1272 x 2800 px @ 480 dpi`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class RamsStatusLineRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val macanCutout = Rect(598, 0, 674, 141)

    @Test
    fun v5StatusLineLowBatteryAndCallRenderCreamAndOrangeAndKeepCutoutClear() {
        val low18Inputs = RamsStatusLineInputs(
            showTime = true,
            timeText = "20:10",
            dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
            flightMode = false,
            online = true,
            batteryPercent = 18,
            charging = false,
            ongoingCall = OngoingCallState.None,
        )
        val bitmap18 = screenshotRule.captureScreen("statusline-v5-battery-18") {
            Box(Modifier.fillMaxSize().background(VibePalette.Black)) {
                RamsStatusLine(
                    inputs = low18Inputs,
                    cutoutRectPx = macanCutout,
                    backgroundColor = VibePalette.Black,
                )
            }
        }
        assertEquals(1272, bitmap18.width)
        assertEquals(2800, bitmap18.height)
        assertCutoutClearancePureBlack(bitmap18)
        assertTrue(
            "Expected cream text pixels in right half for Battery 18%",
            countBrightPixels(bitmap18, left = 720, top = 20, right = 1200, bottom = 120) > 40,
        )
        assertEquals(
            "Battery 18% must not render in orange accent",
            0,
            countOrangePixels(bitmap18, left = 720, top = 20, right = 1200, bottom = 120),
        )

        val critical7Inputs = low18Inputs.copy(batteryPercent = 7)
        val bitmap7 = screenshotRule.captureScreen("statusline-v5-battery-7") {
            Box(Modifier.fillMaxSize().background(VibePalette.Black)) {
                RamsStatusLine(
                    inputs = critical7Inputs,
                    cutoutRectPx = macanCutout,
                    backgroundColor = VibePalette.Black,
                )
            }
        }
        assertCutoutClearancePureBlack(bitmap7)
        assertTrue(
            "Expected v5 orange (#F26B1F) pixels in right half for Battery 7%",
            countOrangePixels(bitmap7, left = 720, top = 20, right = 1200, bottom = 120) > 40,
        )

        val callInputs = low18Inputs.copy(
            batteryPercent = 82,
            ongoingCall = OngoingCallState.Backgrounded(formattedDuration = "06:02"),
        )
        val bitmapCall = screenshotRule.captureScreen("statusline-v5-call") {
            Box(Modifier.fillMaxSize().background(VibePalette.Black)) {
                RamsStatusLine(
                    inputs = callInputs,
                    cutoutRectPx = macanCutout,
                    backgroundColor = VibePalette.Black,
                )
            }
        }
        assertCutoutClearancePureBlack(bitmapCall)
        assertTrue(
            "Expected orange call AccentDot in right half for ongoing call",
            countOrangePixels(bitmapCall, left = 720, top = 20, right = 1200, bottom = 120) > 100,
        )

        val normalInputs = low18Inputs.copy(batteryPercent = 85)
        val bitmapNormal = screenshotRule.captureScreen("statusline-v5-normal-silent") {
            Box(Modifier.fillMaxSize().background(VibePalette.Black)) {
                RamsStatusLine(
                    inputs = normalInputs,
                    cutoutRectPx = macanCutout,
                    backgroundColor = VibePalette.Black,
                )
            }
        }
        assertEquals(
            "Normal battery > 20% must leave right half pure black",
            0,
            countNonBlackPixels(bitmapNormal, left = 700, top = 35, right = 1200, bottom = 110),
        )
    }

    @Test
    fun fontScale13xDropsTimeSoNoConnectionKeepsFullWords() {
        val offlineInputs = RamsStatusLineInputs(
            showTime = true,
            timeText = "20:10",
            dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
            flightMode = false,
            online = false,
            batteryPercent = 85,
            charging = false,
            ongoingCall = OngoingCallState.None,
        )

        screenshotRule.composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 3f, fontScale = 1.3f)) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    RamsStatusLine(
                        inputs = offlineInputs,
                        cutoutRectPx = macanCutout,
                    )
                }
            }
        }
        screenshotRule.composeRule.waitForIdle()

        screenshotRule.composeRule.onNodeWithText("No connection", substring = true).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("20:10", substring = true).assertDoesNotExist()
    }

    @Test
    fun fontScale13xShortensDateWithoutClipping() {
        val dateInputs = RamsStatusLineInputs(
            showTime = true,
            timeText = "20:10",
            dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
            flightMode = false,
            online = true,
            batteryPercent = 85,
            charging = false,
            ongoingCall = OngoingCallState.None,
        )

        screenshotRule.composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 3f, fontScale = 1.3f)) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    RamsStatusLine(
                        inputs = dateInputs,
                        cutoutRectPx = macanCutout,
                    )
                }
            }
        }
        screenshotRule.composeRule.waitForIdle()

        screenshotRule.composeRule.onNodeWithText("20:10", substring = true).assertIsDisplayed()
        val hasCandidate = listOf("Sun 13 Dec", "13 Dec", "13").any { candidate ->
            runCatching {
                screenshotRule.composeRule.onNodeWithText(candidate, substring = true).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        assertTrue("Expected a fitting date candidate to render at 1.3x font scale", hasCandidate)
    }

    @Test
    fun tapAndPullDownOpenControlsAndCallTapReturnsToCall() {
        var controlsOpened = 0
        var pulledDown = 0
        var returnedToCall = 0

        val callInputs = RamsStatusLineInputs(
            showTime = true,
            timeText = "20:18",
            dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
            flightMode = false,
            online = true,
            batteryPercent = 82,
            charging = false,
            ongoingCall = OngoingCallState.Backgrounded(formattedDuration = "06:02"),
        )

        screenshotRule.composeRule.setContent {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                RamsStatusLine(
                    inputs = callInputs,
                    cutoutRectPx = macanCutout,
                    onOpenControls = { controlsOpened++ },
                    onPullDownControls = { pulledDown++ },
                    onReturnToCall = { returnedToCall++ },
                )
            }
        }
        screenshotRule.composeRule.waitForIdle()

        screenshotRule.composeRule.onNodeWithTag(RamsStatusLineTags.CALL_TARGET).performClick()
        assertEquals(1, returnedToCall)
        assertEquals(0, controlsOpened)

        screenshotRule.composeRule.onNodeWithTag(RamsStatusLineTags.CONTROLS_TARGET).performClick()
        assertEquals(1, controlsOpened)
        assertEquals(1, returnedToCall)

        screenshotRule.composeRule.onNodeWithTag(RamsStatusLineTags.ROOT).performTouchInput {
            swipeDown(startY = top + 4f, endY = bottom + 120f)
        }
        assertEquals(1, pulledDown)
        assertEquals(1, controlsOpened)
        assertEquals(1, returnedToCall)
    }

    @Test
    fun leftHalfPullOpensNotificationsAndRightHalfPullOpensControls() {
        var notifPulled = 0
        var controlsPulled = 0
        var notifTapped = 0
        var controlsTapped = 0

        val inputs = RamsStatusLineInputs(
            showTime = true,
            timeText = "20:18",
            dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
            flightMode = false,
            online = true,
            batteryPercent = 82,
            charging = false,
            ongoingCall = OngoingCallState.None,
        )

        screenshotRule.composeRule.setContent {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                RamsStatusLine(
                    inputs = inputs,
                    cutoutRectPx = macanCutout,
                    onOpenNotifications = { notifTapped++ },
                    onPullDownNotifications = { notifPulled++ },
                    onOpenControls = { controlsTapped++ },
                    onPullDownControls = { controlsPulled++ },
                )
            }
        }
        screenshotRule.composeRule.waitForIdle()

        // Swipe down in left half (x = 200 px < 636 px) -> Notifications shade.
        screenshotRule.composeRule.onNodeWithTag(RamsStatusLineTags.ROOT).performTouchInput {
            swipe(
                start = Offset(width * 0.2f, top + 4f),
                end = Offset(width * 0.2f, bottom + 120f),
            )
        }
        assertEquals(1, notifPulled)
        assertEquals(0, controlsPulled)

        // Swipe down in right half (x = 1000 px >= 636 px) -> Control center.
        screenshotRule.composeRule.onNodeWithTag(RamsStatusLineTags.ROOT).performTouchInput {
            swipe(
                start = Offset(width * 0.8f, top + 4f),
                end = Offset(width * 0.8f, bottom + 120f),
            )
        }
        assertEquals(1, notifPulled)
        assertEquals(1, controlsPulled)

        // Split tap targets also route left -> Notifications and right -> Control center.
        screenshotRule.composeRule.onNodeWithTag(RamsStatusLineTags.NOTIFICATIONS_TARGET).performClick()
        assertEquals(1, notifTapped)
        assertEquals(0, controlsTapped)

        screenshotRule.composeRule.onNodeWithTag(RamsStatusLineTags.CONTROLS_TARGET).performClick()
        assertEquals(1, notifTapped)
        assertEquals(1, controlsTapped)
    }

    @Test
    fun controllerTracksBatteryAndAirplaneModeImmediately() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val fixedNow = LocalDateTime.of(2026, 12, 13, 20, 10)
        val controller = RamsStatusLineController(
            context = context,
            clockNow = { fixedNow },
            epochMillisNow = { 1_000_000L },
        )
        Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0)
        controller.start()
        try {
            assertFalse(controller.state.value.flightMode)

            controller.applyBatteryIntent(
                Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                    putExtra(BatteryManager.EXTRA_LEVEL, 18)
                    putExtra(BatteryManager.EXTRA_SCALE, 100)
                    putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
                },
            )
            assertEquals(18, controller.state.value.batteryPercent)
            assertFalse(controller.state.value.charging)

            controller.applyBatteryIntent(
                Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                    putExtra(BatteryManager.EXTRA_LEVEL, 7)
                    putExtra(BatteryManager.EXTRA_SCALE, 100)
                    putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
                },
            )
            assertEquals(7, controller.state.value.batteryPercent)
            assertTrue(controller.state.value.charging)

            Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 1)
            controller.refreshFlightMode()
            assertTrue(controller.state.value.flightMode)

            controller.openControls()
            controller.returnToCall()

            val telecom = context.getSystemService(android.telecom.TelecomManager::class.java)!!
            org.robolectric.Shadows.shadowOf(telecom).setIsInCall(true)
            controller.refreshTelecomCallState()
            assertTrue(controller.state.value.telecomInCall)
            assertEquals(null, controller.state.value.telecomCallStartTimeMs)
            val resolved = RamsStatusLineLogic.resolveOngoingCallState(
                externalInCall = null,
                externalStartTimeMs = 0L,
                externalCallUiVisible = false,
                telecomInCall = controller.state.value.telecomInCall,
                telecomStartTimeMs = controller.state.value.telecomCallStartTimeMs,
                nowEpochMs = 2_000_000L,
            )
            assertEquals(
                "On a call",
                RamsStatusLineLogic.rightNotice(80, false, resolved)?.text,
            )
        } finally {
            controller.stop()
            Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0)
        }
    }

    private fun assertCutoutClearancePureBlack(bitmap: android.graphics.Bitmap) {
        val leftClear = countNonBlackPixels(bitmap, left = 575, top = 10, right = 595, bottom = 135)
        val rightClear = countNonBlackPixels(bitmap, left = 677, top = 10, right = 697, bottom = 135)
        assertEquals("Left 8 dp cutout clearance must remain pure black", 0, leftClear)
        assertEquals("Right 8 dp cutout clearance must remain pure black", 0, rightClear)
    }

    private fun countNonBlackPixels(
        bitmap: android.graphics.Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Int {
        var count = 0
        for (y in top until bottom) {
            for (x in left until right) {
                if (bitmap.getPixel(x, y) != AndroidColor.BLACK) count++
            }
        }
        return count
    }

    private fun countOrangePixels(
        bitmap: android.graphics.Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Int {
        var count = 0
        for (y in top until bottom) {
            for (x in left until right) {
                val p = bitmap.getPixel(x, y)
                val r = AndroidColor.red(p)
                val g = AndroidColor.green(p)
                val b = AndroidColor.blue(p)
                if (r > 180 && g in 50..150 && b < 80) count++
            }
        }
        return count
    }

    private fun countBrightPixels(
        bitmap: android.graphics.Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Int {
        var count = 0
        for (y in top until bottom) {
            for (x in left until right) {
                val p = bitmap.getPixel(x, y)
                if (AndroidColor.red(p) > 100 && AndroidColor.green(p) > 95 && AndroidColor.blue(p) > 85) {
                    count++
                }
            }
        }
        return count
    }
}
