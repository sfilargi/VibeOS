/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.esimswitch

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * VibeOS v5 states of `VibeOSMacanEsimSwitch` at OnePlus 15R (`macan`) resolution
 * (`1272 x 2800 px` @ `480 dpi` / `424 x 933 dp`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class VibeEsimSwitchScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private fun esimActiveState(): EsimSwitchUiState = EsimSwitchUiState(
        switchSupported = true,
        esimActive = true,
        airplaneMode = false,
        busy = false,
        euiccReady = true,
        switchSummary = "Download an eSIM profile and enable it to use eSIM.",
        slot2ModeValue = "eSIM (built-in eUICC)",
    )

    private fun psim2ActiveState(): EsimSwitchUiState = esimActiveState().copy(
        esimActive = false,
        euiccReady = false,
        slot2ModeValue = "SIM 2 (physical SIM tray)",
    )

    private fun airplaneModeState(): EsimSwitchUiState = esimActiveState().copy(
        airplaneMode = true,
        switchSummary = "Turn off Airplane mode to switch between eSIM and SIM 2.",
    )

    private fun busyState(): EsimSwitchUiState = esimActiveState().copy(
        busy = true,
        switchSummary = "Disabling...",
    )

    private fun enableDialogState(migrationTip: Boolean): EsimSwitchUiState =
        psim2ActiveState().copy(
            confirmDialog = EsimConfirmDialogState(
                title = "Enable eSIM?",
                message = if (migrationTip) {
                    "Any SIM card in slot 2 will be unavailable. To use an eSIM and a SIM card at the same time, move your SIM card to slot 1."
                } else {
                    "Any SIM card in slot 2 will be unavailable."
                },
                confirmLabel = "Enable",
                cancelLabel = "Cancel",
            ),
        )

    @Test
    fun captureAllEsimSwitchScreens() {
        val requested = RamsScreenshotRule.requestedV5Screens()
        val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "EsimSwitchEsimActive" to {
                VibeTheme { EsimSwitchScreen(state = esimActiveState()) }
            },
            "EsimSwitchPsim2Active" to {
                VibeTheme { EsimSwitchScreen(state = psim2ActiveState()) }
            },
            "EsimSwitchAirplaneMode" to {
                VibeTheme { EsimSwitchScreen(state = airplaneModeState()) }
            },
            "EsimSwitchBusy" to {
                VibeTheme { EsimSwitchScreen(state = busyState()) }
            },
            "EsimSwitchEnableDialog" to {
                VibeTheme { EsimSwitchScreen(state = enableDialogState(migrationTip = false)) }
            },
            "EsimSwitchEnableMigrationDialog" to {
                VibeTheme { EsimSwitchScreen(state = enableDialogState(migrationTip = true)) }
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
    fun togglingSwitchWhenEnabledInvokesCallback() {
        var requested: Boolean? = null
        screenshotRule.composeRule.setContent {
            VibeTheme {
                EsimSwitchScreen(
                    state = esimActiveState(),
                    onToggleEsim = { requested = it },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithContentDescription("eSIM").performClick()
        assertEquals(false, requested)
    }

    @Test
    fun togglingSwitchWhenAirplaneModeIsIgnored() {
        var requested: Boolean? = null
        screenshotRule.composeRule.setContent {
            VibeTheme {
                EsimSwitchScreen(
                    state = airplaneModeState(),
                    onToggleEsim = { requested = it },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithContentDescription("eSIM").performClick()
        assertNull(requested)
    }

    @Test
    fun manageProfilesInvokesCallbackOnlyWhenEnabled() {
        var clicked = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                EsimSwitchScreen(
                    state = esimActiveState(),
                    onManageProfiles = { clicked = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Manage eSIM profiles").performClick()
        assertTrue(clicked)
    }

    @Test
    fun manageProfilesIgnoredWhenEuiccNotReady() {
        var clicked = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                EsimSwitchScreen(
                    state = esimActiveState().copy(euiccReady = false),
                    onManageProfiles = { clicked = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Manage eSIM profiles").performClick()
        assertFalse(clicked)
    }

    @Test
    fun enableConfirmDialogInvokesConfirmAndCancel() {
        var confirmed = false
        var dismissed = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                EsimSwitchScreen(
                    state = enableDialogState(migrationTip = true),
                    onConfirmEnable = { confirmed = true },
                    onDismissDialog = { dismissed = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Enable").performClick()
        assertTrue(confirmed)
        screenshotRule.composeRule.onNodeWithText("Cancel").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun backButtonInvokesOnBack() {
        var backed = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                EsimSwitchScreen(
                    state = esimActiveState(),
                    onBack = { backed = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(backed)
    }
}
