/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.ramexpand

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.io.File

/**
 * Host Robolectric Native Graphics (RNG) screenshot and behavior tests for all user-visible
 * VibeOS v5 states of `VibeOSMacanRamExpand` at OnePlus 15R (`macan`) resolution
 * (`1272 x 2800 px` @ `480 dpi` / `424 x 933 dp`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class VibeRamExpandScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private fun active12GbState(): RamExpandUiState = RamExpandUiState(
        title = "RAM",
        supported = true,
        dataDirectoryEnough = true,
        checked = true,
        optionLabels = listOf("4 GB", "8 GB", "12 GB"),
        selectedLevel = 2,
        footerText = null,
        rebootDialog = null,
    )

    private fun pendingReboot8GbState(): RamExpandUiState = active12GbState().copy(
        selectedLevel = 1,
        footerText = "The settings will take effect after you restart your device.",
    )

    private fun disabledOffState(): RamExpandUiState = active12GbState().copy(
        checked = false,
        footerText = "The settings will take effect after you restart your device.",
    )

    private fun lowStorageState(): RamExpandUiState = active12GbState().copy(
        dataDirectoryEnough = false,
        footerText = "Insufficient storage space. Unable to further expand the RAM.",
    )

    private fun rebootDialogState(): RamExpandUiState = pendingReboot8GbState().copy(
        rebootDialog = RamExpandRebootDialogState(
            message = "New memory will take effect after you restart your device.",
            restartLabel = "Restart now",
            notNowLabel = "Not now",
            discardLabel = "Discard changes",
        ),
    )

    @Test
    fun captureAllRamExpandScreens() {
        val requested = RamsScreenshotRule.requestedV5Screens()
        val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "RamExpandActive12Gb" to {
                VibeTheme { RamExpandScreen(state = active12GbState()) }
            },
            "RamExpandPendingReboot8Gb" to {
                VibeTheme { RamExpandScreen(state = pendingReboot8GbState()) }
            },
            "RamExpandOff" to {
                VibeTheme { RamExpandScreen(state = disabledOffState()) }
            },
            "RamExpandLowStorage" to {
                VibeTheme { RamExpandScreen(state = lowStorageState()) }
            },
            "RamExpandRebootDialog" to {
                VibeTheme { RamExpandScreen(state = rebootDialogState()) }
            },
        )

        var captured = 0
        for ((name, content) in screens) {
            if (requested != null && name !in requested) continue
            val bitmap = screenshotRule.captureV5Screen(name = name, content = content)
            assertEquals("Unexpected width for $name", RamsScreenshotRule.MACAN_WIDTH_PX, bitmap.width)
            assertEquals("Unexpected height for $name", RamsScreenshotRule.MACAN_HEIGHT_PX, bitmap.height)
            val png = File(RamsScreenshotRule.resolveV5CaptureDir(), "$name.png")
            assertTrue("Missing screenshot for $name", png.isFile && png.length() > 0L)
            captured++
        }
        assertTrue("Expected at least one screenshot", captured > 0)
    }

    @Test
    fun togglingSwitchWhenStorageEnoughInvokesCallback() {
        var requested: Boolean? = null
        screenshotRule.composeRule.setContent {
            VibeTheme {
                RamExpandScreen(
                    state = active12GbState(),
                    onToggleExpand = { requested = it },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithContentDescription("RAM expansion").performClick()
        assertEquals(false, requested)
    }

    @Test
    fun togglingSwitchWhenLowStorageIsIgnored() {
        var requested: Boolean? = null
        screenshotRule.composeRule.setContent {
            VibeTheme {
                RamExpandScreen(
                    state = lowStorageState(),
                    onToggleExpand = { requested = it },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithContentDescription("RAM expansion").performClick()
        assertNull(requested)
    }

    @Test
    fun sliderSetProgressWhenEnabledInvokesLevelChange() {
        var selected: Int? = null
        screenshotRule.composeRule.setContent {
            VibeTheme {
                RamExpandScreen(
                    state = active12GbState(),
                    onLevelChange = { selected = it },
                )
            }
        }
        screenshotRule.composeRule
            .onNodeWithContentDescription("Expand by")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        assertEquals(1, selected)
    }

    @Test
    fun sliderSetProgressWhenSwitchOffIsIgnored() {
        var selected: Int? = null
        screenshotRule.composeRule.setContent {
            VibeTheme {
                RamExpandScreen(
                    state = disabledOffState(),
                    onLevelChange = { selected = it },
                )
            }
        }
        screenshotRule.composeRule
            .onNodeWithContentDescription("Expand by")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        assertNull(selected)
    }

    @Test
    fun rebootDialogInvokesAllThreeActions() {
        var restarted = false
        var deferred = false
        var discarded = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                RamExpandScreen(
                    state = rebootDialogState(),
                    onRestartNow = { restarted = true },
                    onNotNow = { deferred = true },
                    onDiscardChanges = { discarded = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Restart now").performClick()
        assertTrue(restarted)
        screenshotRule.composeRule.onNodeWithText("Not now").performClick()
        assertTrue(deferred)
        screenshotRule.composeRule.onNodeWithText("Discard changes").performClick()
        assertTrue(discarded)
    }

    @Test
    fun backButtonInvokesOnBack() {
        var backed = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                RamExpandScreen(
                    state = active12GbState(),
                    onBack = { backed = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(backed)
    }
}
