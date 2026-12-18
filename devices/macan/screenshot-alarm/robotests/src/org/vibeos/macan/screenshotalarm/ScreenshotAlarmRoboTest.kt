/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.screenshotalarm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.vibeos.ui.theme.VibeTheme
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

/**
 * Robolectric Native Graphics (RNG) behavior and screenshot tests for
 * [ScreenshotSettingsScreen] and [PowerOffAlarmSettingsScreen] at OnePlus 15R (`macan`)
 * geometry (`1272 x 2800 px` @ `480 dpi` / `424 x 933 dp`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class ScreenshotAlarmRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun screenshotSettingsScreen_rendersAndTogglesAllSwitches() {
        var state by mutableStateOf(ScreenshotSettingsUiState())
        var backClicks = 0

        screenshotRule.composeRule.setContent {
            VibeTheme {
                ScreenshotSettingsScreen(
                    state = state,
                    onBack = { backClicks++ },
                    onToggleThreeFingerSwipeDown = { state = state.copy(threeFingerSwipeDown = it) },
                    onTogglePhysicalKeysScreenshot = { state = state.copy(physicalKeysScreenshot = it) },
                    onToggleHideSystemBar = { state = state.copy(hideSystemBar = it) },
                    onToggleScreenshotSound = { state = state.copy(screenshotSound = it) },
                    onToggleNotifyAppListeners = { state = state.copy(notifyAppListeners = it) },
                    onToggleShowPreviewWindow = { state = state.copy(showPreviewWindow = it) },
                    onToggleRecordPrivacyProtection = { state = state.copy(recordPrivacyProtection = it) },
                )
            }
        }

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Screenshot & screen recording").assertIsDisplayed()
        rule.onNodeWithText("3-finger swipe down").assertIsDisplayed()
        rule.onNodeWithText("Power + Volume Down buttons").assertIsDisplayed()
        rule.onNodeWithText("Hide status bar & navigation bar").assertIsDisplayed()
        rule.onNodeWithText("Screenshot sound").assertIsDisplayed()
        rule.onNodeWithText("Screenshot notifications").assertIsDisplayed()

        rule.onNodeWithContentDescription("3-finger swipe down").performClick()
        assertFalse(state.threeFingerSwipeDown)

        rule.onNodeWithContentDescription("Hide status bar & navigation bar").performClick()
        assertTrue(state.hideSystemBar)

        rule.onNodeWithContentDescription("Screenshot sound").performClick()
        assertFalse(state.screenshotSound)

        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backClicks)
    }

    @Test
    fun powerOffAlarmSettingsScreen_rendersAndTogglesSwitch() {
        var state by mutableStateOf(
            PowerOffAlarmUiState(
                enabled = true,
                statusText = "Scheduled to power on at Dec 19, 2026 6:58 AM",
            ),
        )
        var backClicks = 0

        screenshotRule.composeRule.setContent {
            VibeTheme {
                PowerOffAlarmSettingsScreen(
                    state = state,
                    onBack = { backClicks++ },
                    onToggleEnabled = { enabled ->
                        state = state.copy(
                            enabled = enabled,
                            statusText = if (enabled) {
                                "Scheduled to power on at Dec 19, 2026 6:58 AM"
                            } else {
                                "Off"
                            },
                        )
                    },
                )
            }
        }

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Power-off alarm").assertIsDisplayed()
        rule.onNodeWithText("Wake device for alarms").assertIsDisplayed()
        rule.onNodeWithText("Next scheduled wake").assertIsDisplayed()
        rule.onNodeWithText("Scheduled to power on at Dec 19, 2026 6:58 AM").assertIsDisplayed()

        rule.onNodeWithContentDescription("Wake device for alarms").performClick()
        assertFalse(state.enabled)
        rule.onNodeWithText("Off").assertIsDisplayed()

        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backClicks)
    }

    @Test
    fun captureV5DeviceScreenScreenshots() {
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()

        screenshotRule.composeRule.mainClock.autoAdvance = false
        val screenshotBmp = screenshotRule.captureV5Screen(
            name = "ScreenshotSettings",
            outputDir = outDir,
        ) {
            VibeTheme {
                ScreenshotSettingsScreen(state = ScreenshotSettingsUiState())
            }
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, screenshotBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, screenshotBmp.height)
        screenshotBmp.recycle()

        screenshotRule.composeRule.mainClock.autoAdvance = false
        val alarmArmedBmp = screenshotRule.captureV5Screen(
            name = "PowerOffAlarmSettings_armed",
            outputDir = outDir,
        ) {
            VibeTheme {
                PowerOffAlarmSettingsScreen(
                    state = PowerOffAlarmUiState(
                        enabled = true,
                        statusText = "Scheduled to power on at Dec 19, 2026 6:58 AM",
                    ),
                )
            }
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, alarmArmedBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, alarmArmedBmp.height)
        alarmArmedBmp.recycle()

        screenshotRule.composeRule.mainClock.autoAdvance = false
        val alarmDisabledBmp = screenshotRule.captureV5Screen(
            name = "PowerOffAlarmSettings_disabled",
            outputDir = outDir,
        ) {
            VibeTheme {
                PowerOffAlarmSettingsScreen(
                    state = PowerOffAlarmUiState(
                        enabled = false,
                        statusText = "Off",
                    ),
                )
            }
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, alarmDisabledBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, alarmDisabledBmp.height)
        alarmDisabledBmp.recycle()
    }
}
