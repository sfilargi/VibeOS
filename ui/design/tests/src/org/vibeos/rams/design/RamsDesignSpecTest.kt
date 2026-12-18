/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
@file:Suppress("DEPRECATION")

package org.vibeos.rams.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class RamsDesignSpecTest {

    private fun srgbToLinear(channel: Double): Double =
        if (channel <= 0.04045) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)

    private fun compositeOver(fgArgb: Long, bgArgb: Long): Long {
        val a = ((fgArgb ushr 24) and 0xFF) / 255.0
        val fr = ((fgArgb shr 16) and 0xFF).toDouble()
        val fg = ((fgArgb shr 8) and 0xFF).toDouble()
        val fb = (fgArgb and 0xFF).toDouble()
        val br = ((bgArgb shr 16) and 0xFF).toDouble()
        val bg = ((bgArgb shr 8) and 0xFF).toDouble()
        val bb = (bgArgb and 0xFF).toDouble()
        val r = (fr * a + br * (1.0 - a)).toLong().coerceIn(0L, 255L)
        val g = (fg * a + bg * (1.0 - a)).toLong().coerceIn(0L, 255L)
        val b = (fb * a + bb * (1.0 - a)).toLong().coerceIn(0L, 255L)
        return (0xFFL shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun rgb(argb: Long): Triple<Double, Double, Double> = Triple(
        ((argb shr 16) and 0xFF) / 255.0,
        ((argb shr 8) and 0xFF) / 255.0,
        (argb and 0xFF) / 255.0,
    )

    private fun relativeLuminance(argb: Long): Double {
        val (r, g, b) = rgb(argb)
        return 0.2126 * srgbToLinear(r) + 0.7152 * srgbToLinear(g) + 0.0722 * srgbToLinear(b)
    }

    private fun wcagContrast(fg: Long, bg: Long): Double {
        val effFg = if (((fg ushr 24) and 0xFF) < 0xFF) compositeOver(fg, bg) else fg
        val l1 = relativeLuminance(effFg)
        val l2 = relativeLuminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    @Test
    fun vibeV5PaletteAndContrastPassWcagAA() {
        assertEquals(0xFF000000L, VibeSpec.BLACK)
        assertEquals(0xFFF4ECDBL, VibeSpec.CREAM)
        assertEquals(0xFFF26B1FL, VibeSpec.ORANGE)
        assertEquals(0xFFFBF6ECL, VibeSpec.CREAM_HIGHLIGHT)
        assertEquals(0xFFEEE4CFL, VibeSpec.CREAM_SHADE)

        // Cream on Black >= 17.5:1 (AAA).
        assertTrue(wcagContrast(VibeSpec.CREAM, VibeSpec.BLACK) >= 17.5)
        // Muted Cream (70% alpha) composited over Black >= 8.5:1 (AAA).
        assertTrue(wcagContrast(VibeSpec.CREAM_MUTED, VibeSpec.BLACK) >= 8.5)
        // Placeholder Cream (50% alpha) composited over Black >= 4.5:1 (AA).
        assertTrue(wcagContrast(VibeSpec.CREAM_PLACEHOLDER, VibeSpec.BLACK) >= 4.5)
        // Orange accent on Black >= 6.5:1 (AA large & normal).
        assertTrue(wcagContrast(VibeSpec.ORANGE, VibeSpec.BLACK) >= 6.5)
        // Black text on Cream filled button >= 17.5:1 (AAA).
        assertTrue(wcagContrast(VibeSpec.BLACK, VibeSpec.CREAM) >= 17.5)
    }

    @Test
    fun legacyRamsSpecTokensRepointedToVibeV5AndNeverPaper() {
        assertEquals(VibeSpec.BLACK, RamsSpec.PAPER)
        assertEquals(VibeSpec.CREAM, RamsSpec.INK)
        assertEquals(VibeSpec.CREAM_MUTED, RamsSpec.QUIET_INK)
        assertEquals(VibeSpec.CREAM_PLACEHOLDER, RamsSpec.FIELD_EXAMPLE_INK)
        assertEquals(VibeSpec.CREAM_LINE, RamsSpec.HAIRLINE)
        assertEquals(VibeSpec.CREAM_TINT, RamsSpec.LIGHT_TONE)
        assertEquals(VibeSpec.CREAM_ARTWORK, RamsSpec.DARK_TONE)
        assertEquals(VibeSpec.BLACK, RamsSpec.KEYBOARD_TRAY)
        assertEquals(VibeSpec.ORANGE, RamsSpec.ORANGE)
        assertEquals(VibeSpec.BLACK, RamsSpec.ON_ORANGE)
        assertEquals(VibeSpec.CREAM, RamsSpec.GREEN)
        assertEquals(VibeSpec.ORANGE, RamsSpec.RED)
        assertEquals(VibeSpec.ORANGE, RamsSpec.RED_WORD_ON_TONE)
        assertEquals(VibeSpec.BLACK, RamsSpec.PLACE_COMMUNICATION)
        assertEquals(VibeSpec.BLACK, RamsSpec.PLACE_ENTERTAINMENT)
        assertEquals(VibeSpec.BLACK, RamsSpec.PLACE_TOOLS)
        assertEquals(VibeSpec.BLACK, RamsSpec.PLACE_MACHINE)

        // Retired RamsOS Paper/Ink/Pastel hex values must never reappear.
        assertNotEquals(0xFFF2F2F0L, RamsSpec.PAPER)
        assertNotEquals(0xFF262626L, RamsSpec.INK)
        assertNotEquals(0xFFF08A1DL, RamsSpec.ORANGE)
    }

    @Test
    fun gridColumnAndButtonMathIsExact() {
        assertEquals(GridSpec.TEXT_OFFSET_DP, GridSpec.TILE_DP + GridSpec.TILE_GAP_DP, 0.001f)
        assertEquals(85f, GridSpec.MARGIN_DP + GridSpec.TILE_DP + GridSpec.TILE_GAP_DP, 0.001f)
        assertEquals(85f, GridSpec.TEXT_COLUMN_DP, 0.001f)

        val expectedButton = (DeviceSpec.WIDTH_DP - 2f * GridSpec.MARGIN_DP - GridSpec.KEY_GAP_DP) / 2f
        assertEquals(183.5f, expectedButton, 0.001f)
        assertEquals(expectedButton, GridSpec.BUTTON_WIDTH_DP, 0.001f)

        assertEquals(851f, DeviceSpec.HEIGHT_DP - GridSpec.BOTTOM_DP - GridSpec.BAND_DP, 0.001f)
        assertEquals(GridSpec.FOOTER_TOP_DP, DeviceSpec.HEIGHT_DP - GridSpec.BOTTOM_DP - GridSpec.BAND_DP, 0.001f)
        assertTrue(GridSpec.TOP_DP + GridSpec.BAND_DP <= GridSpec.CONTENT_TOP_DP)

        assertTrue(GridSpec.BAND_DP >= GridSpec.MIN_TARGET_DP)
        assertTrue(GridSpec.KEY_HEIGHT_DP >= GridSpec.MIN_TARGET_DP)
    }

    @Test
    fun verifiedMacanDeviceGeometryMatchesOverlayPixels() {
        assertEquals(DeviceSpec.WIDTH_DP, DeviceSpec.WIDTH_PX / DeviceSpec.DENSITY, 0.001f)
        assertEquals(DeviceSpec.CORNER_DP, DeviceSpec.CORNER_PX / DeviceSpec.DENSITY, 0.001f)
        assertEquals(DeviceSpec.HOLE_WIDTH_DP, DeviceSpec.HOLE_WIDTH_PX / DeviceSpec.DENSITY, 0.01f)
        assertEquals(DeviceSpec.HOLE_HEIGHT_DP, DeviceSpec.HOLE_HEIGHT_PX / DeviceSpec.DENSITY, 0.001f)
        assertEquals(DeviceSpec.HOLE_HEIGHT_DP, DeviceSpec.HOLE_CENTRE_DP * 2f, 0.001f)

        val cutoutClearance = GridSpec.TOP_DP - DeviceSpec.HOLE_HEIGHT_DP
        assertEquals(12f, cutoutClearance, 0.001f)
        assertTrue(cutoutClearance > DeviceSpec.HOLE_CLEARANCE_DP)

        val udfpsBottom = DeviceSpec.UDFPS_CENTER_Y_DP + DeviceSpec.UDFPS_RADIUS_DP
        val pairRowTop = GridSpec.FOOTER_TOP_DP - 8f - GridSpec.BAND_DP
        assertTrue("UDFPS bottom $udfpsBottom overlaps PairRow top $pairRowTop", udfpsBottom < pairRowTop)
    }

    @Test
    fun motionAndTypographySpecsMatch() {
        assertEquals(0, MotionSpec.PRESS_MS)
        assertEquals(120, MotionSpec.RELEASE_MS)
        assertEquals(200, MotionSpec.STANDARD_MS)
        assertEquals(250, MotionSpec.EMPHASIZED_MS)
        assertEquals(0.2f, MotionSpec.EASE_OUT_X1, 0.0001f)
        assertEquals(0f, MotionSpec.EASE_OUT_Y1, 0.0001f)
        assertEquals(0f, MotionSpec.EASE_OUT_X2, 0.0001f)
        assertEquals(1f, MotionSpec.EASE_OUT_Y2, 0.0001f)

        assertEquals(15, TypeStyleSpec.entries.size)
        assertEquals(15, TypeStyleSpec.entries.map { it.tokenName }.toSet().size)
        assertTrue(TypeStyleSpec.Clock.tabular)
        assertTrue(TypeStyleSpec.StatusTime.tabular)
        assertTrue(TypeStyleSpec.ScaleFigure.tabular)
    }

    @Test
    fun buttonStateColorResolutionUsesVibeV5Tokens() {
        val ordinary = ButtonSpec.resolve(RamsSpec.INK, main = false, enabled = true)
        assertEquals(RamsSpec.LIGHT_TONE, ordinary.bodyArgb)
        assertEquals(RamsSpec.INK, ordinary.wordArgb)
        assertEquals(false, ordinary.outlined)
        assertEquals(false, ordinary.filled)
        assertEquals(false, ordinary.idle)

        val destructiveSide = ButtonSpec.resolve(RamsSpec.RED, main = false, enabled = true)
        assertEquals(RamsSpec.LIGHT_TONE, destructiveSide.bodyArgb)
        assertEquals(RamsSpec.RED_WORD_ON_TONE, destructiveSide.wordArgb)
        assertEquals(false, destructiveSide.filled)

        val mainRed = ButtonSpec.resolve(RamsSpec.RED, main = true, enabled = true)
        assertEquals(RamsSpec.RED, mainRed.bodyArgb)
        assertEquals(RamsSpec.PAPER, mainRed.wordArgb)
        assertEquals(true, mainRed.filled)

        val mainGreen = ButtonSpec.resolve(RamsSpec.GREEN, main = true, enabled = true)
        assertEquals(RamsSpec.GREEN, mainGreen.bodyArgb)
        assertEquals(RamsSpec.PAPER, mainGreen.wordArgb)
        assertEquals(true, mainGreen.filled)

        val idleQuiet = ButtonSpec.resolve(RamsSpec.QUIET_INK, main = false, enabled = true)
        assertEquals(RamsSpec.PAPER, idleQuiet.bodyArgb)
        assertEquals(RamsSpec.QUIET_INK, idleQuiet.wordArgb)
        assertEquals(true, idleQuiet.outlined)
        assertEquals(true, idleQuiet.idle)

        val idleDisabled = ButtonSpec.resolve(RamsSpec.RED, main = true, enabled = false)
        assertEquals(RamsSpec.PAPER, idleDisabled.bodyArgb)
        assertEquals(RamsSpec.QUIET_INK, idleDisabled.wordArgb)
        assertEquals(true, idleDisabled.outlined)
        assertEquals(false, idleDisabled.filled)
        assertEquals(true, idleDisabled.idle)
    }

    @Test
    fun toggleAndScaleMeetMinimumTouchTargets() {
        assertTrue(ToggleSpec.WIDTH_DP >= GridSpec.MIN_TARGET_DP)
        assertTrue(ToggleSpec.TOUCH_HEIGHT_DP >= GridSpec.MIN_TARGET_DP)
        assertEquals(32f, ToggleSpec.TRACK_HEIGHT_DP, 0.001f)
        assertEquals(24f, ToggleSpec.THUMB_DIAMETER_DP, 0.001f)
        assertTrue(ToggleSpec.TOUCH_HEIGHT_DP <= GridSpec.ROW_DP)

        assertTrue(ScaleSpec.TRACK_HEIGHT_DP >= GridSpec.MIN_TARGET_DP)
        assertTrue(GridSpec.ROW_DP >= GridSpec.MIN_TARGET_DP)
        assertTrue(GridSpec.ROW_TILE_DP >= GridSpec.MIN_TARGET_DP)
        assertTrue(GridSpec.ROW_PLACE_DP >= GridSpec.MIN_TARGET_DP)
    }

    @Test
    fun keypadLayoutAndRightFilledFigureMath() {
        val pin = KeypadSpec.rows(starHash = false, erase = true)
        assertEquals(5, pin.size)
        assertTrue(pin.all { it.size == 3 })
        assertEquals(listOf("", "0", ""), pin[3])
        assertEquals(listOf("", "", "Erase"), pin[4])

        val dial = KeypadSpec.rows(starHash = true, erase = true)
        assertEquals(listOf("*", "0", "#"), dial[3])

        val dtmf = KeypadSpec.rows(starHash = true, erase = false)
        assertEquals(listOf("", "", ""), dtmf[4])

        assertEquals(listOf("00", "00") to 0, KeypadSpec.formatRightFilled("", 2))
        assertEquals(listOf("00", "05") to 1, KeypadSpec.formatRightFilled("5", 2))
        assertEquals(listOf("06", "45") to 2, KeypadSpec.formatRightFilled("645", 2))
        assertEquals(listOf("00", "10", "00") to 2, KeypadSpec.formatRightFilled("1000", 3))
        assertEquals(listOf("23", "45", "67") to 3, KeypadSpec.formatRightFilled("1234567", 3))
    }

    @Test
    fun scaleCoordinateMappingAndMajorDetents() {
        assertEquals(0, ScaleSpec.valueForX(0f, 300f, 10f, 100))
        assertEquals(0, ScaleSpec.valueForX(10f, 300f, 10f, 100))
        assertEquals(50, ScaleSpec.valueForX(150f, 300f, 10f, 100))
        assertEquals(100, ScaleSpec.valueForX(290f, 300f, 10f, 100))
        assertEquals(100, ScaleSpec.valueForX(400f, 300f, 10f, 100))
        assertEquals(300, ScaleSpec.valueForX(150f, 300f, 10f, 600))

        assertTrue(ScaleSpec.crossedMajorDetent(9, 10, 10))
        assertTrue(ScaleSpec.crossedMajorDetent(20, 19, 10))
        assertEquals(false, ScaleSpec.crossedMajorDetent(11, 18, 10))
        assertTrue(ScaleSpec.crossedMajorDetent(59, 60, 60))
    }

    @Test
    fun statusLineNoticePriorityAndColors() {
        assertEquals(null, StatusLineSpec.connectionNotice(flightMode = false, online = true))
        assertEquals("Flight mode", StatusLineSpec.connectionNotice(flightMode = true, online = false)?.text)
        assertEquals("No connection", StatusLineSpec.connectionNotice(flightMode = false, online = false)?.text)

        assertEquals(null, StatusLineSpec.rightNotice(batteryPercent = 80, charging = false, ongoingCallDuration = null))
        assertEquals(null, StatusLineSpec.rightNotice(batteryPercent = 5, charging = true, ongoingCallDuration = null))

        val warn = StatusLineSpec.rightNotice(batteryPercent = 18, charging = false, ongoingCallDuration = null)
        assertEquals("Battery 18%", warn?.text)
        assertEquals(RamsSpec.QUIET_INK, warn?.colorArgb)

        val critical = StatusLineSpec.rightNotice(batteryPercent = 7, charging = false, ongoingCallDuration = null)
        assertEquals("Battery 7%", critical?.text)
        assertEquals(RamsSpec.RED, critical?.colorArgb)

        val call = StatusLineSpec.rightNotice(batteryPercent = 7, charging = false, ongoingCallDuration = "06:02")
        assertEquals("On a call  06:02", call?.text)
        assertEquals(RamsSpec.GREEN, call?.colorArgb)
        assertEquals(true, call?.mediumWeight)
    }

    @Test
    fun drawerSettleAndHalfwayTickRules() {
        assertEquals(1f, DrawerSpec.settleTarget(0.2f, velocity = -800f, flingThreshold = 500f), 0.001f)
        assertEquals(0f, DrawerSpec.settleTarget(0.8f, velocity = 800f, flingThreshold = 500f), 0.001f)
        assertEquals(1f, DrawerSpec.settleTarget(0.5f, velocity = 0f, flingThreshold = 500f), 0.001f)
        assertEquals(0f, DrawerSpec.settleTarget(0.49f, velocity = 0f, flingThreshold = 500f), 0.001f)
        assertTrue(DrawerSpec.crossedHalfway(0.49f, 0.51f))
        assertTrue(DrawerSpec.crossedHalfway(0.51f, 0.49f))
        assertEquals(false, DrawerSpec.crossedHalfway(0.1f, 0.4f))
    }

    @Test
    fun keyHitSpecNearestRectAndCentreTieBreaking() {
        val narrow = KeyBoundsRect(left = 0f, top = 0f, right = 40f, bottom = 48f)
        val wide = KeyBoundsRect(left = 46f, top = 0f, right = 146f, bottom = 48f)
        val below = KeyBoundsRect(left = 0f, top = 54f, right = 40f, bottom = 102f)
        val empty = KeyBoundsRect(left = 20f, top = 20f, right = 20f, bottom = 40f)
        val rects = listOf(narrow, wide, below, empty)

        assertEquals(0f, KeyHitSpec.rectDistanceSquared(narrow, 20f, 24f), 0.0001f)
        assertEquals(0, KeyHitSpec.findNearestIndex(rects, 0f, 0f))
        assertEquals(0, KeyHitSpec.findNearestIndex(rects, 39.99f, 24f))
        assertEquals(1, KeyHitSpec.findNearestIndex(rects, 46.01f, 24f))
        assertEquals(2, KeyHitSpec.findNearestIndex(rects, 20f, 60f))
        assertEquals(0, KeyHitSpec.findNearestIndex(rects, 42.5f, 24f))
        assertEquals(1, KeyHitSpec.findNearestIndex(rects, 43.5f, 24f))
        assertEquals(0, KeyHitSpec.findNearestIndex(rects, 43f, 24f))
        assertEquals(0, KeyHitSpec.findNearestIndex(listOf(wide, narrow), 43f, 24f).let { if (it == 1) 0 else 1 })

        val vMid = KeyHitSpec.findNearestIndex(rects, 20f, 51f)
        assertTrue(vMid == 0 || vMid == 2)
        assertEquals(-1, KeyHitSpec.findNearestIndex(emptyList(), 10f, 10f))
        assertEquals(-1, KeyHitSpec.findNearestIndex(listOf(empty), 20f, 25f))
    }
}
