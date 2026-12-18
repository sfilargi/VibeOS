/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.haptics

import android.graphics.Bitmap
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
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class HapticsV5RoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun captureAndVerifyDefaultMacanScreen() {
        var backClicked = false
        var toggled: Boolean? = null
        var ringPatternOpened = false

        val defaultState = HapticsUiState(
            hapticFeedbackEnabled = true,
            touchStrength = HapticsPolicy.DEFAULT_TOUCH,
            supportsTouchStyle = false,
            ringStrength = HapticsPolicy.DEFAULT_RING,
            ringtonePattern = HapticsPolicy.RINGTONE_SYNC,
            notificationStrength = HapticsPolicy.DEFAULT_NOTIFICATION,
        )

        val bitmap = screenshotRule.captureV5Screen("HapticsDefault") {
            HapticsSettingsScreen(
                state = defaultState,
                onBack = { backClicked = true },
                onToggleSystemHaptics = { toggled = it },
                onOpenRingPatternSheet = { ringPatternOpened = true },
            )
        }
        try {
            assertDimensionsAndV5Palette(bitmap, expectAccent = true)
            screenshotRule.composeRule.onAllNodesWithText("Vibration intensity")[0].assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Get haptic feedback for touches, swipes, and more.")
                .assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Haptic intensity").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Ringtone").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Vibration pattern").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Sync with ringtone").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Notification").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText(
                "Linear motor vibration intensity applies across touch, keyboard, call, and notification haptics.",
            ).assertIsDisplayed()
            assertEquals(
                "How touches feel must be hidden on macan (supportsTouchStyle=false)",
                0,
                screenshotRule.composeRule.onAllNodesWithText("How touches feel").fetchSemanticsNodes().size,
            )

            screenshotRule.composeRule.onNodeWithContentDescription("System haptics").performClick()
            assertEquals(false, toggled)
            screenshotRule.composeRule.onNodeWithText("Vibration pattern").performClick()
            assertTrue("Tapping Vibration pattern should open sheet", ringPatternOpened)
            screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
            assertTrue("Back button should invoke onBack", backClicked)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun captureAndVerifyTouchHapticsDisabledState() {
        val disabledState = HapticsUiState(
            hapticFeedbackEnabled = false,
            touchStrength = HapticsPolicy.TOUCH_MIN,
            supportsTouchStyle = false,
            ringStrength = 1500,
            ringtonePattern = HapticsPolicy.RINGTONE_WALTZ,
            notificationStrength = 1200,
        )

        val bitmap = screenshotRule.captureV5Screen("HapticsTouchDisabled") {
            HapticsSettingsScreen(state = disabledState)
        }
        try {
            assertDimensionsAndV5Palette(bitmap, expectAccent = true)
            screenshotRule.composeRule.onNodeWithText("Waltz").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Haptic intensity").assertIsDisplayed()
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun captureAndVerifyRingtonePatternSheet() {
        var selectedPattern: Int? = null
        var dismissed = false

        val sheetState = HapticsUiState(
            hapticFeedbackEnabled = true,
            touchStrength = HapticsPolicy.DEFAULT_TOUCH,
            supportsTouchStyle = false,
            ringStrength = HapticsPolicy.DEFAULT_RING,
            ringtonePattern = HapticsPolicy.RINGTONE_HEARTBEAT,
            notificationStrength = HapticsPolicy.DEFAULT_NOTIFICATION,
            activeSheet = HapticsSheet.RingtonePattern,
        )

        val bitmap = screenshotRule.captureV5Screen("HapticsRingtonePatternSheet") {
            HapticsSettingsScreen(
                state = sheetState,
                onSelectRingPattern = { selectedPattern = it },
                onDismissSheet = { dismissed = true },
            )
        }
        try {
            assertDimensionsAndV5Palette(bitmap, expectAccent = true)
            screenshotRule.composeRule.onNodeWithText("Sync with ringtone").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Waltz").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Syncopation").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Long").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Volley").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("No vibration").assertIsDisplayed()

            screenshotRule.composeRule.onNodeWithText("Volley").performClick()
            assertEquals(HapticsPolicy.RINGTONE_VOLLEY, selectedPattern)
            screenshotRule.composeRule.onNodeWithText("Cancel").performClick()
            assertTrue("Cancel pill should dismiss sheet", dismissed)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun captureAndVerifyTouchStyleSheet() {
        var selectedStyle: Int? = null

        val styleSheetState = HapticsUiState(
            hapticFeedbackEnabled = true,
            touchStrength = HapticsPolicy.DEFAULT_TOUCH,
            supportsTouchStyle = true,
            touchStyle = HapticsPolicy.TOUCH_STYLE_GENTLE,
            ringStrength = HapticsPolicy.DEFAULT_RING,
            ringtonePattern = HapticsPolicy.RINGTONE_SYNC,
            notificationStrength = HapticsPolicy.DEFAULT_NOTIFICATION,
            activeSheet = HapticsSheet.TouchStyle,
        )

        val bitmap = screenshotRule.captureV5Screen("HapticsTouchStyleSheet") {
            HapticsSettingsScreen(
                state = styleSheetState,
                onSelectTouchStyle = { selectedStyle = it },
            )
        }
        try {
            assertDimensionsAndV5Palette(bitmap, expectAccent = true)
            screenshotRule.composeRule.onNodeWithText("Crisp").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Crisp").performClick()
            assertEquals(HapticsPolicy.TOUCH_STYLE_CRISP, selectedStyle)
        } finally {
            bitmap.recycle()
        }
    }

    private fun assertDimensionsAndV5Palette(bitmap: Bitmap, expectAccent: Boolean) {
        assertEquals("Expected macan width", 1272, bitmap.width)
        assertEquals("Expected macan height", 2800, bitmap.height)
        val bg = bitmap.getPixel(10, 10)
        assertEquals("Top-left pixel should be VibeOS v5 black (#000000)", 0xFF000000.toInt(), bg)
        assertFalse(
            "Screen must not render legacy RamsOS paper (#F2F2F0)",
            containsColor(bitmap, 0xFFF2F2F0.toInt(), tolerance = 8),
        )
        assertTrue(
            "Screen should render VibeOS v5 cream (#F4ECDB)",
            containsColor(bitmap, 0xFFF4ECDB.toInt(), tolerance = 16),
        )
        if (expectAccent) {
            assertTrue(
                "Screen should render VibeOS v5 orange accent (#F26B1F)",
                containsColor(bitmap, 0xFFF26B1F.toInt(), tolerance = 16),
            )
        }
    }

    private fun containsColor(bitmap: Bitmap, argb: Int, tolerance: Int): Boolean {
        val tr = (argb ushr 16) and 0xFF
        val tg = (argb ushr 8) and 0xFF
        val tb = argb and 0xFF
        for (y in 0 until bitmap.height step 4) {
            for (x in 0 until bitmap.width step 4) {
                val p = bitmap.getPixel(x, y)
                val dr = kotlin.math.abs(((p ushr 16) and 0xFF) - tr)
                val dg = kotlin.math.abs(((p ushr 8) and 0xFF) - tg)
                val db = kotlin.math.abs((p and 0xFF) - tb)
                if (dr <= tolerance && dg <= tolerance && db <= tolerance) {
                    return true
                }
            }
        }
        return false
    }
}
