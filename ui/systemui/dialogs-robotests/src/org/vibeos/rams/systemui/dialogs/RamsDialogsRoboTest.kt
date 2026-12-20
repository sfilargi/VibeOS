/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.dialogs

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.DisplayProfile
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Host Robolectric Compose and Native Graphics (RNG) verification for VibeOS v5
 * [RamsVolumeDialogOverlay], [RamsVolumeSheet], and [RamsPowerMenu] (mockup `PanelPower`)
 * on the reference phone display profile.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class RamsDialogsRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun volumeSheetRendersV5BlackOutlinedCardAndSteplessScale() {
        var reportedStream = -1
        var reportedRawIndex = -1
        val state = RamsVolumeState(
            stream = RamsVolumeStream.MEDIA,
            level = 100, // 100/160 multi-step media volume -> scale 63
            minLevel = 0,
            maxLevel = 160,
        )

        val bitmap = screenshotRule.captureScreen(name = "dialogs-v5-volume-media") {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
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

        assertEquals(DisplayProfile.REFERENCE_PHONE.widthPx, bitmap.width)
        assertEquals(DisplayProfile.REFERENCE_PHONE.heightPx, bitmap.height)

        screenshotRule.composeRule.onNodeWithTag(RamsVolumeTags.CARD).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Media").assertIsDisplayed()

        // Verify cream v5 outline along top of card.
        val cardBounds = screenshotRule.composeRule.onNodeWithTag(RamsVolumeTags.CARD).getBoundsInRoot()
        val topPx = (cardBounds.top.value * 3f).toInt()
        val midX = ((cardBounds.left.value + cardBounds.right.value) / 2f * 3f).toInt()
        var foundCreamBorder = false
        for (y in (topPx - 2).coerceAtLeast(0)..(topPx + 6)) {
            if (isColorNear(0xFFF4ECDB.toInt(), bitmap.getPixel(midX, y), tolerance = 28)) {
                foundCreamBorder = true
                break
            }
        }
        assertTrue("Expected cream v5 vibeOutline at top of volume card (topPx=$topPx)", foundCreamBorder)

        // Verify LevelSlider a11y setProgress maps onto raw 0..160 stepless index.
        screenshotRule.composeRule.onNodeWithContentDescription("Media")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(50f) }
        screenshotRule.composeRule.waitForIdle()
        assertEquals(RamsVolumeStream.MEDIA.streamType, reportedStream)
        assertEquals(80, reportedRawIndex)
    }

    @Test
    fun volumeSafetyWarningRendersV5ButtonsAndPausesAutoDismiss() {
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

        val bitmap = screenshotRule.captureScreen(name = "dialogs-v5-volume-safety") {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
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

        assertEquals(DisplayProfile.REFERENCE_PHONE.widthPx, bitmap.width)
        screenshotRule.composeRule.onNodeWithText(RamsVolumeLogic.SAFETY_WARNING_MESSAGE)
            .assertIsDisplayed()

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

        screenshotRule.composeRule.mainClock.advanceTimeBy(2_900L)
        screenshotRule.composeRule.waitForIdle()
        assertEquals(0, dismissedCount)

        state = state.copy(level = 9, interactionGeneration = 2L)
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.mainClock.advanceTimeBy(2_900L)
        screenshotRule.composeRule.waitForIdle()
        assertEquals(0, dismissedCount)

        screenshotRule.composeRule.mainClock.advanceTimeBy(200L)
        screenshotRule.composeRule.waitForIdle()
        assertEquals(1, dismissedCount)
    }

    @Test
    fun powerMenuRendersV5GroovesLockdownAndTriggersSwipeActions() {
        var powerOffCount = 0
        var lockNowClicks = 0
        var closeClicks = 0

        val bitmap = screenshotRule.captureScreen(name = "dialogs-v5-power-unlocked") {
            RamsPowerMenu(
                state = RamsPowerMenuState(
                    showLockNow = true,
                    showEmergencyCall = true,
                ),
                onPowerOff = { powerOffCount++ },
                onRestart = {},
                onLockNow = { lockNowClicks++ },
                onEmergencyCall = {},
                onClose = { closeClicks++ },
            )
        }

        assertEquals(DisplayProfile.REFERENCE_PHONE.widthPx, bitmap.width)
        assertEquals(DisplayProfile.REFERENCE_PHONE.heightPx, bitmap.height)
        assertEquals("Power menu canvas must be pure black", AndroidColor.BLACK, bitmap.getPixel(50, 2750))

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Power").assertIsDisplayed()
        rule.onNodeWithText("Power off").assertIsDisplayed()
        rule.onNodeWithText("Restart").assertIsDisplayed()
        rule.onNodeWithText("Emergency").assertIsDisplayed()
        rule.onNodeWithText("Lockdown").assertIsDisplayed()
        rule.onNodeWithText("Swipe a button all the way right to confirm").assertIsDisplayed()

        rule.onNodeWithTag(RamsPowerMenuTags.LOCK_NOW).performClick()
        rule.onNodeWithContentDescription("Close").performClick()
        assertEquals(1, lockNowClicks)
        assertEquals(1, closeClicks)

        // Swipe right on Power off knob confirms and shows Powering off… status.
        rule.onNodeWithTag(RamsPowerMenuTags.POWER_OFF).performTouchInput {
            swipeRight(startX = centerX, endX = centerX + 1000f)
        }
        rule.mainClock.advanceTimeBy(500L)
        rule.waitForIdle()
        assertEquals(1, powerOffCount)
        rule.onNodeWithText("Powering off…").assertIsDisplayed()
    }

    @Test
    fun powerMenuSystemShutdownShowsStatusAndHidesCloseButton() {
        val shutdownBitmap = screenshotRule.captureScreen(name = "dialogs-v5-power-shutdown") {
            RamsPowerMenu(
                state = RamsPowerMenuState(
                    showLockNow = false,
                    showEmergencyCall = false,
                    actionInProgress = PowerAction.POWER_OFF,
                ),
                onPowerOff = {},
                onRestart = {},
                onLockNow = {},
                onEmergencyCall = {},
                onClose = {},
            )
        }
        assertEquals(DisplayProfile.REFERENCE_PHONE.widthPx, shutdownBitmap.width)
        screenshotRule.composeRule.onNodeWithText("Powering off…").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithContentDescription("Close").assertDoesNotExist()
        screenshotRule.composeRule.onNodeWithTag(RamsPowerMenuTags.LOCK_NOW).assertDoesNotExist()
    }

    private fun isColorNear(expected: Int, actual: Int, tolerance: Int): Boolean {
        return abs(AndroidColor.red(expected) - AndroidColor.red(actual)) <= tolerance &&
            abs(AndroidColor.green(expected) - AndroidColor.green(actual)) <= tolerance &&
            abs(AndroidColor.blue(expected) - AndroidColor.blue(actual)) <= tolerance
    }
}
