/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.controls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM host unit tests for [RamsControlsLogic]. */
class RamsControlsLogicTest {

    @Test
    fun deviceFactsMatchesControlsMockupAndHonestStates() {
        assertEquals(
            "Battery 100%, charging  ·  Wi-Fi",
            RamsControlsLogic.deviceFactsText(
                batteryPercent = 100,
                charging = true,
                flightMode = false,
                connection = ControlsConnection.Wifi,
            ),
        )
        assertEquals(
            "Battery 62%  ·  Mobile data",
            RamsControlsLogic.deviceFactsText(
                batteryPercent = 62,
                charging = false,
                flightMode = false,
                connection = ControlsConnection.MobileData,
            ),
        )
        assertEquals(
            "Battery 45%  ·  Flight mode",
            RamsControlsLogic.deviceFactsText(
                batteryPercent = 45,
                charging = false,
                flightMode = true,
                connection = ControlsConnection.None,
            ),
        )
        // Wi-Fi turned back on during Flight mode reports the active connection honestly.
        assertEquals(
            "Battery 45%  ·  Wi-Fi",
            RamsControlsLogic.deviceFactsText(
                batteryPercent = 45,
                charging = false,
                flightMode = true,
                connection = ControlsConnection.Wifi,
            ),
        )
        assertEquals(
            "Battery 14%  ·  No connection",
            RamsControlsLogic.deviceFactsText(
                batteryPercent = 14,
                charging = false,
                flightMode = false,
                connection = ControlsConnection.None,
            ),
        )
        // Unknown battery (< 0) never invents a percentage.
        assertEquals(
            "Wi-Fi",
            RamsControlsLogic.deviceFactsText(
                batteryPercent = -1,
                charging = false,
                flightMode = false,
                connection = ControlsConnection.Wifi,
            ),
        )
    }

    @Test
    fun brightnessLinearSliderMatchesPatch0002() {
        // OnePlus 15R (macan) linear curve: 0..100 maps linearly across [min, max].
        val min = 0.002f
        val max = 1.0f
        assertEquals(min, RamsControlsLogic.brightnessPercentToLinear(0, min, max, useLinearSlider = true), 1e-6f)
        assertEquals(max, RamsControlsLogic.brightnessPercentToLinear(100, min, max, useLinearSlider = true), 1e-6f)
        val mid = RamsControlsLogic.brightnessPercentToLinear(50, min, max, useLinearSlider = true)
        assertEquals((min + max) / 2f, mid, 1e-5f)

        for (p in 0..100) {
            val linear = RamsControlsLogic.brightnessPercentToLinear(p, min, max, useLinearSlider = true)
            val roundTrip = RamsControlsLogic.brightnessLinearToPercent(linear, min, max, useLinearSlider = true)
            assertEquals("Linear round-trip failed for $p%", p, roundTrip)
        }
    }

    @Test
    fun brightnessHlgSliderMatchesAospCurveWhenLinearFlagOff() {
        val min = 0.0f
        val max = 1.0f
        // On the HLG curve, 50% slider sits near 1/12 (~0.0833) of linear brightness.
        val midLinear = RamsControlsLogic.brightnessPercentToLinear(50, min, max, useLinearSlider = false)
        assertEquals(1f / 12f, midLinear, 1e-4f)
        assertEquals(50, RamsControlsLogic.brightnessLinearToPercent(midLinear, min, max, useLinearSlider = false))

        for (p in 0..100) {
            val linear = RamsControlsLogic.brightnessPercentToLinear(p, min, max, useLinearSlider = false)
            val roundTrip = RamsControlsLogic.brightnessLinearToPercent(linear, min, max, useLinearSlider = false)
            assertEquals("HLG round-trip failed for $p%", p, roundTrip)
        }
    }

    @Test
    fun gammaBridgeRoundTripsCleanly() {
        assertEquals(0, RamsControlsLogic.percentToGamma(0))
        assertEquals(65535, RamsControlsLogic.percentToGamma(100))
        for (p in 0..100) {
            val gamma = RamsControlsLogic.percentToGamma(p)
            assertEquals(p, RamsControlsLogic.gammaToPercent(gamma))
        }
    }

    @Test
    fun mediaVolumePreservesMacanSteplessRangePatch0007() {
        // Patch 0007 expands STREAM_MUSIC to 0..160 on macan.
        assertEquals(0, RamsControlsLogic.percentToVolumeIndex(0, minIndex = 0, maxIndex = 160))
        assertEquals(80, RamsControlsLogic.percentToVolumeIndex(50, minIndex = 0, maxIndex = 160))
        assertEquals(160, RamsControlsLogic.percentToVolumeIndex(100, minIndex = 0, maxIndex = 160))
        // Fine stepless resolution: adjacent percentages produce distinct indices (not quantized to 16 steps).
        val idx33 = RamsControlsLogic.percentToVolumeIndex(33, minIndex = 0, maxIndex = 160)
        val idx34 = RamsControlsLogic.percentToVolumeIndex(34, minIndex = 0, maxIndex = 160)
        assertEquals(53, idx33)
        assertEquals(54, idx34)
        assertEquals(33, RamsControlsLogic.volumeIndexToPercent(idx33, minIndex = 0, maxIndex = 160))
        assertEquals(34, RamsControlsLogic.volumeIndexToPercent(idx34, minIndex = 0, maxIndex = 160))

        // Standard 0..15 AOSP range also works cleanly.
        assertEquals(8, RamsControlsLogic.percentToVolumeIndex(50, minIndex = 0, maxIndex = 15))
        assertEquals(100, RamsControlsLogic.volumeIndexToPercent(15, minIndex = 0, maxIndex = 15))
    }

    @Test
    fun torchStrengthResolutionMatchesPatches0009And0019() {
        // Binary flash -> null (use setTorchMode).
        assertNull(RamsControlsLogic.resolveTorchStrengthLevel(savedLevel = 2, defaultLevel = 1, maxLevel = 1, oplusCompat = true))
        assertNull(RamsControlsLogic.resolveTorchStrengthLevel(savedLevel = 2, defaultLevel = null, maxLevel = null, oplusCompat = true))

        // macan levels 1..4, default 2, oplusCompat = true: restores valid saved level.
        assertEquals(4, RamsControlsLogic.resolveTorchStrengthLevel(savedLevel = 4, defaultLevel = 2, maxLevel = 4, oplusCompat = true))
        // Out-of-range saved level falls back to HAL default.
        assertEquals(2, RamsControlsLogic.resolveTorchStrengthLevel(savedLevel = 99, defaultLevel = 2, maxLevel = 4, oplusCompat = true))
        assertEquals(2, RamsControlsLogic.resolveTorchStrengthLevel(savedLevel = 0, defaultLevel = 2, maxLevel = 4, oplusCompat = true))
        // oplusCompat = false ignores saved level and uses HAL default.
        assertEquals(2, RamsControlsLogic.resolveTorchStrengthLevel(savedLevel = 4, defaultLevel = 2, maxLevel = 4, oplusCompat = false))
    }

    @Test
    fun torchAvailabilityAndRowWordingsAreHonest() {
        assertTrue(RamsControlsLogic.isTorchToggleEnabled(hasTorch = true, TorchUnavailableReason.None))
        assertFalse(RamsControlsLogic.isTorchToggleEnabled(hasTorch = false, TorchUnavailableReason.None))
        assertFalse(RamsControlsLogic.isTorchToggleEnabled(hasTorch = true, TorchUnavailableReason.HighTemperature))
        assertFalse(RamsControlsLogic.isTorchToggleEnabled(hasTorch = true, TorchUnavailableReason.CameraInUse))

        assertEquals("Off", RamsControlsLogic.torchStateText(false, TorchUnavailableReason.None))
        assertEquals("On", RamsControlsLogic.torchStateText(true, TorchUnavailableReason.None))
        assertEquals(
            "Unavailable, phone is too warm",
            RamsControlsLogic.torchStateText(false, TorchUnavailableReason.HighTemperature),
        )
        assertEquals(
            "Unavailable, camera is in use",
            RamsControlsLogic.torchStateText(false, TorchUnavailableReason.CameraInUse),
        )

        assertEquals("Adjusts to the light around you", RamsControlsLogic.autoBrightnessStateText(true))
        assertEquals("Set by hand", RamsControlsLogic.autoBrightnessStateText(false))

        assertEquals("Only people and alarms may interrupt", RamsControlsLogic.silenceStateText(true))
        assertEquals("Everything may interrupt", RamsControlsLogic.silenceStateText(false))

        assertEquals("Wi-Fi", RamsControlsLogic.internetStateText(ControlsConnection.Wifi))
        assertEquals("Not connected", RamsControlsLogic.internetStateText(ControlsConnection.None))

        assertEquals("Calls and messages arrive", RamsControlsLogic.flightModeStateText(false))
        assertEquals("All radios off", RamsControlsLogic.flightModeStateText(true))
    }
}
