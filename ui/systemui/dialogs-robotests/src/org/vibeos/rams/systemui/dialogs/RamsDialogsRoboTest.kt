/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.dialogs

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsSpec
import org.vibeos.rams.design.StatusLineState
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Host Robolectric Compose and Native Graphics (RNG) screenshot verification for
 * [RamsVolumeDialogOverlay], [RamsVolumeSheet], and [RamsPowerMenu] at exact OnePlus 15R
 * (`macan`) geometry (`424 x 933 dp`, `1272 x 2800 px @ 480 dpi`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class RamsDialogsRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun volumeSheetRendersPaperCardBorderSteplessScaleAndZeroShadow() {
        var reportedStream = -1
        var reportedRawIndex = -1
        val state = RamsVolumeState(
            stream = RamsVolumeStream.MEDIA,
            level = 100, // 100/160 stepless macan media volume -> scale 63
            minLevel = 0,
            maxLevel = 160,
        )

        val bitmap = screenshotRule.captureScreen(name = "dialogs-volume-media") {
            Box(Modifier.fillMaxSize().background(Rams.Paper)) {
                RamsVolumeDialogOverlay(
                    state = state,
                    onSetStreamLevel = { stream, raw ->
                        reportedStream = stream
                        reportedRawIndex = raw
                    },
                    onConfirmSafetyWarning = {},
                    onCancelSafetyWarning = {},
                    onDismiss = {},
                    autoDismissEnabled = false,
                )
            }
        }

        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bitmap.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bitmap.height)

        screenshotRule.composeRule.onNodeWithTag(RamsVolumeTags.CARD).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Media").assertIsDisplayed()

        // Verify zero shadow outside the card and crisp 1px QuietInk border on the card edge.
        val cardBounds = screenshotRule.composeRule.onNodeWithTag(RamsVolumeTags.CARD).getBoundsInRoot()
        val topPx = (cardBounds.top.value * 3f).toInt()
        val leftPx = (cardBounds.left.value * 3f).toInt()
        val rightPx = (cardBounds.right.value * 3f).toInt()
        val midX = (leftPx + rightPx) / 2

        // Above the card must be pure Paper (zero drop shadow halo).
        assertColorNear(
            expected = RamsSpec.PAPER.toInt(),
            actual = bitmap.getPixel(midX, (topPx - 12).coerceAtLeast(0)),
            label = "above volume card (no shadow)",
        )
        // Top border line at card top edge must contain QuietInk pixels.
        var foundBorder = false
        for (y in (topPx - 1).coerceAtLeast(0)..(topPx + 2)) {
            if (isColorNear(RamsSpec.QUIET_INK.toInt(), bitmap.getPixel(midX, y), tolerance = 24)) {
                foundBorder = true
                break
            }
        }
        assertTrue("Expected 1px QuietInk border at top of volume card (topPx=$topPx)", foundBorder)

        // Verify CalibratedSlider a11y setProgress maps onto raw 0..160 stepless index.
        screenshotRule.composeRule.onNodeWithContentDescription("Media")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(50f) }
        screenshotRule.composeRule.waitForIdle()
        assertEquals(RamsVolumeStream.MEDIA.streamType, reportedStream)
        assertEquals(80, reportedRawIndex)
    }

    @Test
    fun volumeSafetyWarningRendersTwoEqualButtonsAndPausesAutoDismiss() {
        var confirmed = false
        var cancelled = false
        var dismissed = false

        val state = RamsVolumeState(
            stream = RamsVolumeStream.MEDIA,
            level = 120,
            minLevel = 0,
            maxLevel = 160,
            safetyWarningVisible = true,
        )

        val bitmap = screenshotRule.captureScreen(name = "dialogs-volume-safety") {
            Box(Modifier.fillMaxSize().background(Rams.Paper)) {
                RamsVolumeDialogOverlay(
                    state = state,
                    onSetStreamLevel = { _, _ -> },
                    onConfirmSafetyWarning = { confirmed = true },
                    onCancelSafetyWarning = { cancelled = true },
                    onDismiss = { dismissed = true },
                    autoDismissEnabled = true,
                )
            }
        }

        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bitmap.width)
        screenshotRule.composeRule.onNodeWithText(RamsVolumeLogic.SAFETY_WARNING_MESSAGE)
            .assertIsDisplayed()

        val cancelBounds = screenshotRule.composeRule.onNodeWithTag(RamsVolumeTags.SAFETY_CANCEL)
            .getBoundsInRoot()
        val confirmBounds = screenshotRule.composeRule.onNodeWithTag(RamsVolumeTags.SAFETY_CONFIRM)
            .getBoundsInRoot()

        // Two equal 183.5 x 48 dp buttons side by side with 9 dp gap.
        assertEquals(183.5f, cancelBounds.width.value, 1.0f)
        assertEquals(183.5f, confirmBounds.width.value, 1.0f)
        assertEquals(48f, cancelBounds.height.value, 1.0f)
        assertEquals(48f, confirmBounds.height.value, 1.0f)
        assertEquals(cancelBounds.top.value, confirmBounds.top.value, 0.5f)
        assertEquals(9f, confirmBounds.left.value - cancelBounds.right.value, 1.0f)

        // Advance past 3s: auto-dismiss must remain paused while safety warning is visible.
        screenshotRule.composeRule.mainClock.advanceTimeBy(5_000L)
        screenshotRule.composeRule.waitForIdle()
        assertFalse("Safety warning must not auto-dismiss before user answers", dismissed)

        screenshotRule.composeRule.onNodeWithTag(RamsVolumeTags.SAFETY_CANCEL).performClick()
        screenshotRule.composeRule.onNodeWithTag(RamsVolumeTags.SAFETY_CONFIRM).performClick()
        assertTrue(cancelled)
        assertTrue(confirmed)
    }

    @Test
    fun volumeAutoDismissesAfterThreeSecondsAndResetsOnHardwareKeyBump() {
        var dismissedCount = 0
        var state by mutableStateOf(
            RamsVolumeState(
                stream = RamsVolumeStream.RINGING,
                level = 8,
                minLevel = 0,
                maxLevel = 16,
                interactionGeneration = 1L,
            ),
        )

        screenshotRule.composeRule.setContent {
            RamsVolumeSheet(
                state = state,
                onSetStreamLevel = { _, _ -> },
                onConfirmSafetyWarning = {},
                onCancelSafetyWarning = {},
                onDismiss = { dismissedCount++ },
                autoDismissEnabled = true,
            )
        }
        screenshotRule.composeRule.waitForIdle()

        // 2.9s untouched: still visible.
        screenshotRule.composeRule.mainClock.advanceTimeBy(2_900L)
        screenshotRule.composeRule.waitForIdle()
        assertEquals(0, dismissedCount)

        // Hardware volume key bump resets the 3s timer.
        state = state.copy(level = 9, interactionGeneration = 2L)
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.mainClock.advanceTimeBy(2_900L)
        screenshotRule.composeRule.waitForIdle()
        assertEquals(0, dismissedCount)

        // Crossing 3.0s after last interaction triggers onDismiss.
        screenshotRule.composeRule.mainClock.advanceTimeBy(200L)
        screenshotRule.composeRule.waitForIdle()
        assertEquals(1, dismissedCount)
    }

    @Test
    fun powerMenuUnlockedVerifiesSlotMapSingleMainButtonAndActions() {
        var powerOffClicks = 0
        var restartClicks = 0
        var lockNowClicks = 0
        var emergencyClicks = 0
        var closeClicks = 0

        val bitmap = screenshotRule.captureScreen(name = "dialogs-power-unlocked") {
            RamsPowerMenu(
                state = RamsPowerMenuState(
                    showLockNow = true,
                    showEmergencyCall = true,
                ),
                status = StatusLineState(time = "20:10", date = "Sun 13 Dec"),
                onPowerOff = { powerOffClicks++ },
                onRestart = { restartClicks++ },
                onLockNow = { lockNowClicks++ },
                onEmergencyCall = { emergencyClicks++ },
                onClose = { closeClicks++ },
            )
        }

        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bitmap.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bitmap.height)

        screenshotRule.composeRule.onNodeWithText("Power").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithContentDescription("Close").assertIsDisplayed()

        val restartBounds = screenshotRule.composeRule.onNodeWithTag(RamsPowerMenuTags.RESTART)
            .getBoundsInRoot()
        val lockNowBounds = screenshotRule.composeRule.onNodeWithTag(RamsPowerMenuTags.LOCK_NOW)
            .getBoundsInRoot()
        val powerOffBounds = screenshotRule.composeRule.onNodeWithTag(RamsPowerMenuTags.POWER_OFF)
            .getBoundsInRoot()
        val emergencyBounds = screenshotRule.composeRule.onNodeWithTag(RamsPowerMenuTags.EMERGENCY_CALL)
            .getBoundsInRoot()

        // Slot map geometry: every button is 183.5 x 48 dp on the two fixed columns (24 dp & 216.5 dp).
        for (b in listOf(restartBounds, lockNowBounds, powerOffBounds, emergencyBounds)) {
            assertEquals(183.5f, b.width.value, 1.0f)
            assertEquals(48f, b.height.value, 1.0f)
        }
        assertEquals(24f, restartBounds.left.value, 1.0f)
        assertEquals(24f, powerOffBounds.left.value, 1.0f)
        assertEquals(216.5f, lockNowBounds.left.value, 1.0f)
        assertEquals(216.5f, emergencyBounds.left.value, 1.0f)
        // PairRow sits 8 dp above Footer.
        assertEquals(8f, powerOffBounds.top.value - restartBounds.bottom.value, 1.0f)
        assertEquals(powerOffBounds.top.value, emergencyBounds.top.value, 0.5f)
        assertEquals(restartBounds.top.value, lockNowBounds.top.value, 0.5f)

        // Single filled main button rule verified on rendered pixels:
        // Power off has solid Rams.Red (#B43619) fill; all other buttons have Rams.LightTone (#DBDBD9).
        assertColorNear(
            expected = RamsSpec.RED.toInt(),
            actual = sampleButtonBody(bitmap, powerOffBounds),
            label = "Power off filled red body",
        )
        assertColorNear(
            expected = RamsSpec.LIGHT_TONE.toInt(),
            actual = sampleButtonBody(bitmap, restartBounds),
            label = "Restart LightTone body",
        )
        assertColorNear(
            expected = RamsSpec.LIGHT_TONE.toInt(),
            actual = sampleButtonBody(bitmap, lockNowBounds),
            label = "Lock now LightTone body",
        )
        assertColorNear(
            expected = RamsSpec.LIGHT_TONE.toInt(),
            actual = sampleButtonBody(bitmap, emergencyBounds),
            label = "Emergency call LightTone body (not second filled main)",
        )

        // Full-bleed Paper background in the open middle area.
        assertColorNear(
            expected = RamsSpec.PAPER.toInt(),
            actual = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2),
            label = "Power menu Paper background",
        )

        // Interactive callbacks fire cleanly.
        screenshotRule.composeRule.onNodeWithTag(RamsPowerMenuTags.RESTART).performClick()
        screenshotRule.composeRule.onNodeWithTag(RamsPowerMenuTags.LOCK_NOW).performClick()
        screenshotRule.composeRule.onNodeWithTag(RamsPowerMenuTags.POWER_OFF).performClick()
        screenshotRule.composeRule.onNodeWithTag(RamsPowerMenuTags.EMERGENCY_CALL).performClick()
        screenshotRule.composeRule.onNodeWithContentDescription("Close").performClick()

        assertEquals(1, restartClicks)
        assertEquals(1, lockNowClicks)
        assertEquals(1, powerOffClicks)
        assertEquals(1, emergencyClicks)
        assertEquals(1, closeClicks)
    }

    @Test
    fun powerMenuLockedAndShutdownRenderCleanSlotMap() {
        val lockedBitmap = screenshotRule.captureScreen(name = "dialogs-power-locked") {
            RamsPowerMenu(
                state = RamsPowerMenuState(
                    showLockNow = false,
                    showEmergencyCall = true,
                ),
                onPowerOff = {},
                onRestart = {},
                onLockNow = {},
                onEmergencyCall = {},
                onClose = {},
            )
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, lockedBitmap.width)
        val emergencyBounds = screenshotRule.composeRule.onNodeWithTag(RamsPowerMenuTags.EMERGENCY_CALL)
            .getBoundsInRoot()
        val restartBounds = screenshotRule.composeRule.onNodeWithTag(RamsPowerMenuTags.RESTART)
            .getBoundsInRoot()
        // When Lock now is absent, Emergency call moves into PairRow right and Power off sits alone in Footer.
        assertEquals(restartBounds.top.value, emergencyBounds.top.value, 0.5f)
        assertEquals(216.5f, emergencyBounds.left.value, 1.0f)

        val shutdownBitmap = screenshotRule.captureScreen(name = "dialogs-power-shutdown") {
            RamsPowerMenu(
                state = RamsPowerMenuState(actionInProgress = PowerAction.POWER_OFF),
                onPowerOff = {},
                onRestart = {},
                onLockNow = {},
                onEmergencyCall = {},
                onClose = {},
            )
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, shutdownBitmap.width)
        screenshotRule.composeRule.onNodeWithText(RamsPowerMenuLogic.SHUTTING_DOWN_MESSAGE)
            .assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithTag(RamsPowerMenuTags.POWER_OFF).assertDoesNotExist()
    }

    private fun sampleButtonBody(
        bitmap: Bitmap,
        bounds: androidx.compose.ui.unit.DpRect,
    ): Int {
        // Sample inside the left pill cap (x = left + 14 dp, vertical centre) away from text glyphs.
        val x = ((bounds.left.value + 14f) * 3f).toInt().coerceIn(0, bitmap.width - 1)
        val y = (((bounds.top.value + bounds.bottom.value) / 2f) * 3f).toInt()
            .coerceIn(0, bitmap.height - 1)
        return bitmap.getPixel(x, y)
    }

    private fun assertColorNear(expected: Int, actual: Int, label: String, tolerance: Int = 8) {
        assertTrue(
            "$label: expected #${Integer.toHexString(expected)}, got #${Integer.toHexString(actual)}",
            isColorNear(expected, actual, tolerance),
        )
    }

    private fun isColorNear(expected: Int, actual: Int, tolerance: Int): Boolean {
        return abs(AndroidColor.red(expected) - AndroidColor.red(actual)) <= tolerance &&
            abs(AndroidColor.green(expected) - AndroidColor.green(actual)) <= tolerance &&
            abs(AndroidColor.blue(expected) - AndroidColor.blue(actual)) <= tolerance
    }
}
