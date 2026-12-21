/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.callvoice

import android.graphics.Bitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.screenshot.VibeScreenshotRule

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class ClearVoiceV5RoboTest {

    @get:Rule
    val screenshotRule = VibeScreenshotRule()

    @Test
    fun captureAndVerifyClearVoiceOffState() {
        var toggledTo: Boolean? = null
        var backClicked = false

        val bitmap = screenshotRule.captureV5Screen("ClearVoiceOff") {
            ClearVoiceScreen(
                state = ClearVoiceUiState(enabled = false, working = false),
                onBack = { backClicked = true },
                onToggleEnabled = { toggledTo = it },
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(bitmap)
            assertNoLegacyPaper(bitmap)
            assertTrue(
                "Screen should render VibeOS v5 cream (#F4ECDB)",
                containsColor(bitmap, 0xFFF4ECDB.toInt(), tolerance = 16),
            )
            assertFalse(
                "Off state should not show VibeOS v5 orange accent dot",
                containsColor(bitmap, 0xFFF26B1F.toInt(), tolerance = 18),
            )

            screenshotRule.composeRule.onAllNodesWithText("Clear Voice").assertCountEquals(2)
            screenshotRule.composeRule
                .onNodeWithText("Filter out background noise while you're on a call.")
                .assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Status").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Off").assertIsDisplayed()
            screenshotRule.composeRule
                .onNodeWithText(
                    "While you're on a voice or video call, \"Clear Voice\" filters out " +
                        "background noise to ensure crystal-clear communication. You can also " +
                        "turn it on or off in Quick Settings. Calls using headphones are " +
                        "currently not supported.",
                )
                .assertIsDisplayed()

            screenshotRule.composeRule
                .onNodeWithText("Filter out background noise while you're on a call.")
                .performClick()
            assertEquals(true, toggledTo)

            screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
            assertTrue("Back button should invoke onBack", backClicked)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun captureAndVerifyClearVoiceOnState() {
        var toggledTo: Boolean? = null

        val bitmap = screenshotRule.captureV5Screen("ClearVoiceOn") {
            ClearVoiceScreen(
                state = ClearVoiceUiState(enabled = true, working = false),
                onBack = {},
                onToggleEnabled = { toggledTo = it },
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(bitmap)
            assertNoLegacyPaper(bitmap)
            assertTrue(
                "Enabled switch should render VibeOS v5 orange accent dot (#F26B1F)",
                containsColor(bitmap, 0xFFF26B1F.toInt(), tolerance = 18),
            )

            screenshotRule.composeRule.onNodeWithText("Status").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("On").assertIsDisplayed()

            screenshotRule.composeRule.onNodeWithContentDescription("Clear Voice").performClick()
            assertEquals(false, toggledTo)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun captureAndVerifyClearVoiceWorkingState() {
        val bitmap = screenshotRule.captureV5Screen("ClearVoiceWorking") {
            ClearVoiceScreen(
                state = ClearVoiceUiState(enabled = true, working = true),
                onBack = {},
                onToggleEnabled = {},
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(bitmap)
            assertNoLegacyPaper(bitmap)
            assertTrue(
                "Working state should render VibeOS v5 orange accent (#F26B1F)",
                containsColor(bitmap, 0xFFF26B1F.toInt(), tolerance = 18),
            )

            screenshotRule.composeRule.onNodeWithText("Status").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Clear Voice working").assertIsDisplayed()
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun verifyUiStateActivelyWorkingRequiresBothEnabledAndWorking() {
        assertFalse(ClearVoiceUiState(enabled = false, working = false).isActivelyWorking)
        assertFalse(ClearVoiceUiState(enabled = false, working = true).isActivelyWorking)
        assertFalse(ClearVoiceUiState(enabled = true, working = false).isActivelyWorking)
        assertTrue(ClearVoiceUiState(enabled = true, working = true).isActivelyWorking)
    }

    private fun assertDimensionsAndV5BlackSurface(bitmap: Bitmap) {
        assertEquals(1272, bitmap.width)
        assertEquals(2800, bitmap.height)
        assertEquals(
            "Bottom-right margin should be pure VibeOS v5 black (#000000)",
            0xFF000000.toInt(),
            bitmap.getPixel(bitmap.width - 10, bitmap.height - 10),
        )
    }

    private fun assertNoLegacyPaper(bitmap: Bitmap) {
        assertFalse(
            "Screen must not render legacy VibeOS paper (#F2F2F0)",
            containsColor(bitmap, 0xFFF2F2F0.toInt(), tolerance = 4),
        )
    }

    private fun containsColor(bitmap: Bitmap, targetArgb: Int, tolerance: Int): Boolean {
        val tr = (targetArgb shr 16) and 0xFF
        val tg = (targetArgb shr 8) and 0xFF
        val tb = targetArgb and 0xFF
        val step = 4
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val p = bitmap.getPixel(x, y)
                val dr = kotlin.math.abs(((p shr 16) and 0xFF) - tr)
                val dg = kotlin.math.abs(((p shr 8) and 0xFF) - tg)
                val db = kotlin.math.abs((p and 0xFF) - tb)
                if (dr <= tolerance && dg <= tolerance && db <= tolerance) {
                    return true
                }
                x += step
            }
            y += step
        }
        return false
    }
}
