/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.nrdualsim

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class NrDualSimV5RoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun captureAndVerifyDualSimActiveAndSingleSimStates() {
        var nrModeSelected: Int? = null
        var smart5gToggled: Boolean? = null
        var vonrToggledSlot: Int? = null
        var vonrToggledValue: Boolean? = null
        var smartDdsToggled: Boolean? = null
        var tempDdsToggled: Boolean? = null
        var backClicked = false

        // 1. Dual-SIM active state (both SIMs active with VoNR, Smart 5G on, Auto mode, Dual-PS active).
        val dualSimState = NrDualSimUiState(
            selectedNrMode = NrModePolicy.MODE_AUTO,
            smart5gVisible = true,
            smart5gEnabled = true,
            slots = listOf(
                NrDualSimSlotUiState(
                    slotId = 0,
                    displayName = "SIM 1",
                    visible = true,
                    vonrEnabled = true,
                ),
                NrDualSimSlotUiState(
                    slotId = 1,
                    displayName = "SIM 2",
                    visible = true,
                    vonrEnabled = false,
                ),
            ),
            dualSimActive = true,
            smartDdsEnabled = true,
            tempDdsEnabled = false,
            dualDataCapable = true,
            dualPsActive = true,
            msimSubModeString = "MsimSubMode:DSDA;DsdaTxMode:TX_FULL",
        )

        val dualBitmap = screenshotRule.captureV5Screen("NrDualSimDualActive") {
            NrDualSimSettingsScreen(
                state = dualSimState,
                onBack = { backClicked = true },
                onSelectNrMode = { nrModeSelected = it },
                onToggleSmart5g = { smart5gToggled = it },
                onToggleVoNr = { slot, enabled ->
                    vonrToggledSlot = slot
                    vonrToggledValue = enabled
                },
                onToggleSmartDds = { smartDdsToggled = it },
                onToggleTempDds = { tempDdsToggled = it },
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(dualBitmap)
            assertNoRamsPaper(dualBitmap)
            assertTrue(
                "Screen should render VibeOS v5 cream (#F4ECDB)",
                containsColor(dualBitmap, 0xFFF4ECDB.toInt(), tolerance = 16),
            )
            assertTrue(
                "Active switches should render VibeOS v5 orange (#F26B1F)",
                containsColor(dualBitmap, 0xFFF26B1F.toInt(), tolerance = 16),
            )

            screenshotRule.composeRule.onNodeWithText("5G & dual-SIM").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("5G & NR").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("5G network mode").assertIsDisplayed()
            assertEquals(2, screenshotRule.composeRule.onAllNodesWithText("Auto").fetchSemanticsNodes().size)

            screenshotRule.composeRule.onNodeWithText("SA + NSA mode").assertIsDisplayed().performClick()
            assertEquals(NrModePolicy.MODE_SA_PRE, nrModeSelected)

            screenshotRule.composeRule.onNodeWithText("NSA mode").assertIsDisplayed().performClick()
            assertEquals(NrModePolicy.MODE_NSA_ONLY, nrModeSelected)

            screenshotRule.composeRule.onNodeWithText("SA mode").assertIsDisplayed().performClick()
            assertEquals(NrModePolicy.MODE_SA_ONLY, nrModeSelected)

            screenshotRule.composeRule.onNodeWithText("Smart 5G").assertIsDisplayed().performClick()
            assertEquals(false, smart5gToggled)

            screenshotRule.composeRule.onNodeWithText("VoNR calls (SIM 1)").assertIsDisplayed().performClick()
            assertEquals(0, vonrToggledSlot)
            assertEquals(false, vonrToggledValue)

            screenshotRule.composeRule.onNodeWithText("VoNR calls (SIM 2)").assertIsDisplayed().performClick()
            assertEquals(1, vonrToggledSlot)
            assertEquals(true, vonrToggledValue)

            screenshotRule.composeRule.onNodeWithText("Dual-SIM").performScrollTo().assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Auto switch data SIM").performScrollTo().performClick()
            assertEquals(false, smartDdsToggled)

            screenshotRule.composeRule
                .onNodeWithText("Use Internet during calls on secondary SIM")
                .performScrollTo()
                .performClick()
            assertEquals(true, tempDdsToggled)

            screenshotRule.composeRule
                .onNodeWithText("Dual-PS: Active\nMsimSubMode:DSDA;DsdaTxMode:TX_FULL")
                .performScrollTo()
                .assertIsDisplayed()

            screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
            assertTrue("Back button should invoke onBack", backClicked)
        } finally {
            dualBitmap.recycle()
        }

        // 2. Single-SIM state (Dual-SIM toggles disabled, NSA mode selected, Smart 5G off).
        var disabledSmartDdsToggled: Boolean? = null
        var disabledTempDdsToggled: Boolean? = null
        val singleSimState = NrDualSimUiState(
            selectedNrMode = NrModePolicy.MODE_NSA_ONLY,
            smart5gVisible = true,
            smart5gEnabled = false,
            slots = listOf(
                NrDualSimSlotUiState(
                    slotId = 0,
                    displayName = "Carrier 1",
                    visible = true,
                    vonrEnabled = true,
                ),
                NrDualSimSlotUiState(
                    slotId = 1,
                    displayName = "SIM 2",
                    visible = false,
                    vonrEnabled = false,
                ),
            ),
            dualSimActive = false,
            smartDdsEnabled = false,
            tempDdsEnabled = false,
            dualDataCapable = false,
            dualPsActive = false,
            msimSubModeString = "MsimSubMode:DSDS;DsdaTxMode:NONE",
        )

        val singleBitmap = screenshotRule.captureV5Screen("NrDualSimSingleSim") {
            NrDualSimSettingsScreen(
                state = singleSimState,
                onToggleSmartDds = { disabledSmartDdsToggled = it },
                onToggleTempDds = { disabledTempDdsToggled = it },
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(singleBitmap)
            assertNoRamsPaper(singleBitmap)
            screenshotRule.composeRule.onNodeWithText("VoNR calls (Carrier 1)").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("VoNR calls (SIM 2)").assertDoesNotExist()
            screenshotRule.composeRule
                .onNodeWithText("Auto switch data SIM")
                .performScrollTo()
                .assertIsNotEnabled()
                .performClick()
            assertNull("Disabled Smart DDS switch must not fire callback", disabledSmartDdsToggled)
            screenshotRule.composeRule
                .onNodeWithText("Use Internet during calls on secondary SIM")
                .performScrollTo()
                .assertIsNotEnabled()
                .performClick()
            assertNull("Disabled Temp DDS switch must not fire callback", disabledTempDdsToggled)
            screenshotRule.composeRule
                .onNodeWithText("Dual-PS: Unavailable\nMsimSubMode:DSDS;DsdaTxMode:NONE")
                .performScrollTo()
                .assertIsDisplayed()
        } finally {
            singleBitmap.recycle()
        }
    }

    @Test
    fun snapshotMappingPreservesStockNrModeAndSlotVisibilityContracts() {
        val slots = arrayOf(
            NrDualSimController.SlotSnapshot(
                0, 1, "SIM 1", true, true,
                NrModePolicy.MODE_SA_PRE, true, true,
                true, true, true, 1, 3,
            ),
            NrDualSimController.SlotSnapshot(
                1, 2, "SIM 2", true, false,
                NrModePolicy.MODE_SA_PRE, false, false,
                true, true, true, 0, 0,
            ),
        )
        val autoSnapshot = NrDualSimController.UiSnapshot(
            2,
            NrModePolicy.AUTO_MODE_ON,
            NrModePolicy.MODE_NSA_ONLY,
            true,
            true,
            true,
            false,
            true,
            false,
            true,
            "",
            slots,
        )
        val autoUi = NrDualSimSettingsActivity.toUiState(autoSnapshot)
        assertEquals(NrModePolicy.MODE_AUTO, autoUi.selectedNrMode)
        assertTrue(autoUi.dualSimActive)
        assertTrue(autoUi.slots[0].visible)
        assertFalse(autoUi.slots[1].visible)
        assertEquals(NrDualSimUiState.DEFAULT_MSIM_STATUS, autoUi.msimSubModeString)

        val manualSnapshot = NrDualSimController.UiSnapshot(
            1,
            NrModePolicy.AUTO_MODE_OFF,
            NrModePolicy.MODE_NSA_PRE,
            false,
            false,
            false,
            true,
            false,
            false,
            false,
            "MsimSubMode:DSDS;DsdaTxMode:NONE",
            slots,
        )
        val manualUi = NrDualSimSettingsActivity.toUiState(manualSnapshot)
        assertEquals(NrModePolicy.MODE_SA_PRE, manualUi.selectedNrMode)
        assertFalse(manualUi.smart5gVisible)
        assertFalse(manualUi.dualSimActive)
        assertEquals("MsimSubMode:DSDS;DsdaTxMode:NONE", manualUi.msimSubModeString)
    }

    private fun assertDimensionsAndV5BlackSurface(bitmap: Bitmap) {
        assertEquals(1272, bitmap.width)
        assertEquals(2800, bitmap.height)
        val bg = bitmap.getPixel(16, 16)
        assertEquals("Top-left background must be pure v5 black (#000000)", 0xFF000000.toInt(), bg)
    }

    private fun assertNoRamsPaper(bitmap: Bitmap) {
        assertFalse(
            "Screenshot must not contain legacy RamsOS paper (#F2F2F0)",
            containsColor(bitmap, 0xFFF2F2F0.toInt(), tolerance = 6),
        )
    }

    private fun containsColor(bitmap: Bitmap, targetArgb: Int, tolerance: Int): Boolean {
        val tr = (targetArgb shr 16) and 0xFF
        val tg = (targetArgb shr 8) and 0xFF
        val tb = targetArgb and 0xFF
        for (y in 0 until bitmap.height step 2) {
            for (x in 0 until bitmap.width step 2) {
                val p = bitmap.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (abs(r - tr) <= tolerance && abs(g - tg) <= tolerance && abs(b - tb) <= tolerance) {
                    return true
                }
            }
        }
        return false
    }
}
