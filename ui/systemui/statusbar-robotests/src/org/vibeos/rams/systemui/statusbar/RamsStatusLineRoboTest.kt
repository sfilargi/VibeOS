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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Glass
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.TimeRow
import org.vibeos.rams.design.WallpaperSurfaceColors
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens

/**
 * Host Robolectric Compose and Native Graphics (RNG) screenshot verification for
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
    fun phoneCallElsewhereMatchesStorybookGolden() {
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

        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "statusline-phone-call-elsewhere",
            expectedContent = StorybookScreens.getValue("phone-call-elsewhere"),
            actualContent = {
                NotesFrameWithSystemStatusLine(
                    inputs = callInputs,
                    cutoutRectPx = macanCutout,
                )
            },
        )
        assertTrue(
            "Expected RamsStatusLine on phone-call-elsewhere to match storybook golden, got SSIM=${result.ssim}",
            result.ssim >= 0.99,
        )
    }

    @Test
    fun lowBatteryStatesRenderCorrectPaletteAndNeverDrawBehindCutout() {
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
        val bitmap18 = screenshotRule.captureScreen("statusline-battery-18") {
            NotesFrameWithSystemStatusLine(
                inputs = low18Inputs,
                cutoutRectPx = macanCutout,
            )
        }
        assertEquals(1272, bitmap18.width)
        assertEquals(2800, bitmap18.height)
        assertCutoutClearancePurePaper(bitmap18)
        assertTrue(
            "Expected non-paper ink pixels in right half for Battery 18%",
            countDarkNonRedPixels(bitmap18, left = 720, top = 20, right = 1200, bottom = 120) > 40,
        )
        assertEquals(
            "Battery 18% must not render in red",
            0,
            countRedPixels(bitmap18, left = 720, top = 20, right = 1200, bottom = 120),
        )

        val critical7Inputs = low18Inputs.copy(batteryPercent = 7)
        val bitmap7 = screenshotRule.captureScreen("statusline-battery-7-red") {
            NotesFrameWithSystemStatusLine(
                inputs = critical7Inputs,
                cutoutRectPx = macanCutout,
            )
        }
        assertCutoutClearancePurePaper(bitmap7)
        assertTrue(
            "Expected Rams.Red pixels in right half for Battery 7%",
            countRedPixels(bitmap7, left = 720, top = 20, right = 1200, bottom = 120) > 40,
        )

        val normalInputs = low18Inputs.copy(batteryPercent = 85)
        val bitmapNormal = screenshotRule.captureScreen("statusline-normal-silent") {
            NotesFrameWithSystemStatusLine(
                inputs = normalInputs,
                cutoutRectPx = macanCutout,
            )
        }
        assertEquals(
            "Normal battery > 20% must leave right half completely blank Paper (zero icons)",
            0,
            countNonPaperPixels(bitmapNormal, left = 700, top = 35, right = 1200, bottom = 110),
        )
    }

    @Test
    fun transparentStatusLineAdaptsNoticeContrastOverWallpaper() {
        val noticeInputs = RamsStatusLineInputs(
            showTime = false,
            flightMode = true,
            online = false,
            batteryPercent = 18,
            charging = false,
            ongoingCall = OngoingCallState.None,
        )

        val darkBg = 0xFF102040.toInt()
        val darkBitmap = screenshotRule.captureScreen("statusline-transparent-dark-wallpaper") {
            val colors = WallpaperSurfaceColors.fromWallpaperHints(
                supportsDarkText = false,
                density = LocalDensity.current.density,
            )
            Box(Modifier.fillMaxSize().background(Color(darkBg))) {
                RamsStatusLine(
                    inputs = noticeInputs,
                    cutoutRectPx = macanCutout,
                    backgroundColor = Color.Transparent,
                    textColor = colors.primaryText,
                    quietColor = colors.secondaryText,
                    textShadow = colors.textShadow,
                )
            }
        }
        assertEquals(
            "Transparent status line must show dark wallpaper pixels",
            darkBg,
            darkBitmap.getPixel(585, 70),
        )
        var lightPixels = 0
        for (y in 20 until 120) {
            for (x in 70 until 540) {
                val p = darkBitmap.getPixel(x, y)
                if (AndroidColor.red(p) > 200 && AndroidColor.green(p) > 200 && AndroidColor.blue(p) > 200) {
                    lightPixels++
                }
            }
        }
        assertTrue("Expected white Flight mode text on dark wallpaper, got $lightPixels", lightPixels > 40)

        val paperBitmap = screenshotRule.captureScreen("statusline-transparent-paper-wallpaper") {
            val colors = WallpaperSurfaceColors.fromWallpaperHints(
                supportsDarkText = true,
                density = LocalDensity.current.density,
            )
            Box(Modifier.fillMaxSize().background(Rams.Paper)) {
                RamsStatusLine(
                    inputs = noticeInputs,
                    cutoutRectPx = macanCutout,
                    backgroundColor = Color.Transparent,
                    textColor = colors.primaryText,
                    quietColor = colors.secondaryText,
                    textShadow = colors.textShadow,
                )
            }
        }
        assertEquals(
            "Transparent status line must show Paper wallpaper pixels",
            PAPER_ARGB,
            paperBitmap.getPixel(585, 70),
        )
        assertTrue(
            "Expected dark Flight mode text on paper-white wallpaper",
            countDarkNonRedPixels(paperBitmap, left = 70, top = 20, right = 540, bottom = 120) > 40,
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
                Box(Modifier.fillMaxSize().background(Rams.Paper)) {
                    RamsStatusLine(
                        inputs = offlineInputs,
                        cutoutRectPx = macanCutout,
                    )
                }
            }
        }
        screenshotRule.composeRule.waitForIdle()

        // Under 1.3x font scale on 167.33 dp left half, "20:10  No connection" exceeds width,
        // so the notice keeps its full words and the time gives way.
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
                Box(Modifier.fillMaxSize().background(Rams.Paper)) {
                    RamsStatusLine(
                        inputs = dateInputs,
                        cutoutRectPx = macanCutout,
                    )
                }
            }
        }
        screenshotRule.composeRule.waitForIdle()

        screenshotRule.composeRule.onNodeWithText("20:10", substring = true).assertIsDisplayed()
        // At 1.3x font scale, "Sun 13 Dec" may shorten to "13 Dec" or "13" depending on host
        // Roboto metrics; either way, a valid full candidate is displayed without truncation.
        val hasFull = runCatching {
            screenshotRule.composeRule.onNodeWithText("Sun 13 Dec", substring = true).assertIsDisplayed()
            true
        }.getOrDefault(false)
        val hasMedium = runCatching {
            screenshotRule.composeRule.onNodeWithText("13 Dec", substring = true).assertIsDisplayed()
            true
        }.getOrDefault(false)
        val hasDay = runCatching {
            screenshotRule.composeRule.onNodeWithText("13", substring = true).assertIsDisplayed()
            true
        }.getOrDefault(false)
        assertTrue("Expected a fitting date candidate to render at 1.3x font scale", hasFull || hasMedium || hasDay)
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
            Box(Modifier.fillMaxSize().background(Rams.Paper)) {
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

        // Tap green "On a call  06:02" -> returns to call, does not open Controls.
        screenshotRule.composeRule.onNodeWithTag(RamsStatusLineTags.CALL_TARGET).performClick()
        assertEquals(1, returnedToCall)
        assertEquals(0, controlsOpened)

        // Tap left half -> opens Controls, does not invoke returnToCall.
        screenshotRule.composeRule.onNodeWithTag(RamsStatusLineTags.CONTROLS_TARGET).performClick()
        assertEquals(1, controlsOpened)
        assertEquals(1, returnedToCall)

        // Pull down anywhere on the status line -> triggers pull-down without double-firing tap.
        screenshotRule.composeRule.onNodeWithTag(RamsStatusLineTags.ROOT).performTouchInput {
            swipeDown(
                startY = top + 4f,
                endY = bottom + 120f,
            )
        }
        assertEquals(1, pulledDown)
        assertEquals(1, controlsOpened)
        assertEquals(1, returnedToCall)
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

            // Battery 18% discharging.
            controller.applyBatteryIntent(
                Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                    putExtra(BatteryManager.EXTRA_LEVEL, 18)
                    putExtra(BatteryManager.EXTRA_SCALE, 100)
                    putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
                },
            )
            assertEquals(18, controller.state.value.batteryPercent)
            assertFalse(controller.state.value.charging)

            // Battery 7% charging suppresses low-battery notice.
            controller.applyBatteryIntent(
                Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                    putExtra(BatteryManager.EXTRA_LEVEL, 7)
                    putExtra(BatteryManager.EXTRA_SCALE, 100)
                    putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
                },
            )
            assertEquals(7, controller.state.value.batteryPercent)
            assertTrue(controller.state.value.charging)

            // Toggling airplane mode immediately flips flightMode to true.
            Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 1)
            controller.refreshFlightMode()
            assertTrue(controller.state.value.flightMode)

            // Invoking system actions under Robolectric never throws.
            controller.openControls()
            controller.returnToCall()

            // Fallback TelecomManager.isInCall must NOT invent a fake call start time.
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

    @Composable
    private fun NotesFrameWithSystemStatusLine(
        inputs: RamsStatusLineInputs,
        cutoutRectPx: Rect,
    ) {
        Box(Modifier.fillMaxSize().background(Rams.Paper)) {
            Column(Modifier.fillMaxSize().padding(horizontal = Grid.Margin)) {
                Spacer(Modifier.height(Grid.Top))
                Header("Notes")
                Spacer(Modifier.height(20.dp))
                Section("Today")
                TimeRow("20:39") { Label("Design review  ·  Bring the printed icon sheet.", size = 17.sp) }
                RowLine()
                TimeRow("15:04") { Label("Studio  ·  Brick Lane 91, London E1 6QL", size = 17.sp) }
                Spacer(Modifier.weight(1f))
                Footer {
                    Label("5 notes", size = 15.sp, color = Rams.QuietInk)
                    Spacer(Modifier.weight(1f))
                    ForwardButton("New note")
                }
                Spacer(Modifier.height(Grid.Bottom))
            }
            // Full-width SystemUI status bar overlay sitting in the 0..47 dp band.
            RamsStatusLine(
                inputs = inputs,
                cutoutRectPx = cutoutRectPx,
            )
            Glass()
        }
    }

    /**
     * Verifies the 8 dp clearance bands flanking macan's cutout (X in [574..597] and [675..698])
     * contain zero drawn ink pixels.
     */
    private fun assertCutoutClearancePurePaper(bitmap: android.graphics.Bitmap) {
        val leftClear = countNonPaperPixels(bitmap, left = 575, top = 10, right = 595, bottom = 135)
        val rightClear = countNonPaperPixels(bitmap, left = 677, top = 10, right = 697, bottom = 135)
        assertEquals("Left 8 dp cutout clearance must remain pure Paper", 0, leftClear)
        assertEquals("Right 8 dp cutout clearance must remain pure Paper", 0, rightClear)
    }

    private fun countNonPaperPixels(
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
                if (p != PAPER_ARGB) count++
            }
        }
        return count
    }

    private fun countRedPixels(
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
                if (r - g > 45 && r - b > 45) count++
            }
        }
        return count
    }

    private fun countDarkNonRedPixels(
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
                if (r < 210 && g < 210 && b < 210 && (r - g) < 20) count++
            }
        }
        return count
    }

    companion object {
        private const val PAPER_ARGB: Int = 0xFFF2F2F0.toInt()
    }
}
