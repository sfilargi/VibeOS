/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.nfcse

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
 * VibeOS v5 states of `VibeOSMacanNfcSe` at OnePlus 15R (`macan`) resolution
 * (`1272 x 2800 px` @ `480 dpi` / `424 x 933 dp`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class VibeNfcSeScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private fun nfcOnState(): NfcSeUiState = NfcSeUiState(
        nfcEnabled = true,
        seOptions = listOf(
            NfcSeOption("HCE", "HCE Wallet (Host card emulation)"),
            NfcSeOption("Embedded SE", "Embedded SE (eSE1)"),
            NfcSeOption("SIM1", "SIM 1"),
        ),
        activeSe = "HCE",
        hceRegionEnabled = true,
        chipName = "SN220T",
        antennaAreaValue = "top (34 mm, 48 mm on 68 x 146 mm)",
        hceModeValue = "0",
        omapiReadersValue = "eSE1 (present), SIM1 (present), SIM2 (absent)",
    )

    private fun nfcOffState(): NfcSeUiState = nfcOnState().copy(
        nfcEnabled = false,
        activeSe = "Embedded SE",
        hceRegionEnabled = false,
        omapiReadersValue = "error: SecurityException",
    )

    @Test
    fun captureAllNfcSeScreens() {
        val requested = RamsScreenshotRule.requestedV5Screens()
        val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "NfcSeSettings" to {
                VibeTheme { NfcSeSettingsScreen(state = nfcOnState()) }
            },
            "NfcSeSettingsScrolled" to {
                VibeTheme {
                    val scrollState = remember { ScrollState(initial = 0) }
                    LaunchedEffect(scrollState.maxValue) {
                        if (scrollState.maxValue > 0) {
                            scrollState.scrollTo(scrollState.maxValue)
                        }
                    }
                    NfcSeSettingsScreen(
                        state = nfcOnState(),
                        scrollState = scrollState,
                    )
                }
            },
            "NfcSeSettingsNfcOff" to {
                VibeTheme { NfcSeSettingsScreen(state = nfcOffState()) }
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
    fun selectingSeWhenNfcOnInvokesCallback() {
        var selected: String? = null
        screenshotRule.composeRule.setContent {
            VibeTheme {
                NfcSeSettingsScreen(
                    state = nfcOnState(),
                    onSelectSe = { selected = it },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Embedded SE (eSE1)").performClick()
        assertEquals("Embedded SE", selected)
    }

    @Test
    fun selectingSeWhenNfcOffIsIgnored() {
        var selected: String? = null
        screenshotRule.composeRule.setContent {
            VibeTheme {
                NfcSeSettingsScreen(
                    state = nfcOffState(),
                    onSelectSe = { selected = it },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("HCE Wallet (Host card emulation)").performClick()
        assertNull("SE selection must be ignored when NFC is off", selected)
    }

    @Test
    fun hceRegionSwitchAndResetInvokeCallbacks() {
        var regionState: Boolean? = null
        var resetCalled = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                NfcSeSettingsScreen(
                    state = nfcOnState(),
                    onToggleHceRegion = { regionState = it },
                    onResetHce = { resetCalled = true },
                )
            }
        }
        screenshotRule.composeRule
            .onNodeWithContentDescription("Allow HCE access-card Type-A configuration")
            .performClick()
        assertEquals(false, regionState)

        screenshotRule.composeRule
            .onNodeWithText("Reset HCE Type-A configuration")
            .performClick()
        assertTrue("Reset button should invoke callback", resetCalled)
    }

    @Test
    fun backButtonInvokesCallback() {
        var backed = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                NfcSeSettingsScreen(
                    state = nfcOnState(),
                    onBack = { backed = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
        assertTrue("Back button should invoke callback", backed)
    }
}
