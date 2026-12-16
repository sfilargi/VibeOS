/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

class RamsDesignSpecTest {

    private fun srgbToLinear(channel: Double): Double =
        if (channel <= 0.04045) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)

    private fun linearToSrgb(channel: Double): Double {
        val c = channel.coerceIn(0.0, 1.0)
        return if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1.0 / 2.4) - 0.055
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

    private fun wcagContrast(a: Long, b: Long): Double {
        val l1 = relativeLuminance(a)
        val l2 = relativeLuminance(b)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun oklabLerp(start: Long, stop: Long, fraction: Double): Long {
        fun toOklab(argb: Long): DoubleArray {
            val (sr, sg, sb) = rgb(argb)
            val r = srgbToLinear(sr)
            val g = srgbToLinear(sg)
            val b = srgbToLinear(sb)
            val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            return doubleArrayOf(
                0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
            )
        }
        val a = toOklab(start)
        val b = toOklab(stop)
        val L = a[0] + (b[0] - a[0]) * fraction
        val oa = a[1] + (b[1] - a[1]) * fraction
        val ob = a[2] + (b[2] - a[2]) * fraction
        val l = (L + 0.3963377774 * oa + 0.2158037573 * ob).pow(3)
        val m = (L - 0.1055613458 * oa - 0.0638541728 * ob).pow(3)
        val s = (L - 0.0894841775 * oa - 1.2914855480 * ob).pow(3)
        val r = (linearToSrgb(+4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s) * 255.0).roundToInt()
        val g = (linearToSrgb(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s) * 255.0).roundToInt()
        val bl = (linearToSrgb(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s) * 255.0).roundToInt()
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or bl.toLong()
    }

    @Test
    fun toneColorsMatchOklabLerpFromPaperToInk() {
        assertEquals(RamsSpec.LIGHT_TONE, oklabLerp(RamsSpec.PAPER, RamsSpec.INK, 0.10))
        assertEquals(RamsSpec.DARK_TONE, oklabLerp(RamsSpec.PAPER, RamsSpec.INK, 0.20))
    }

    @Test
    fun readingAndSignalContrastPassesWcagAA() {
        // Primary reading ink on every neutral surface.
        assertTrue(wcagContrast(RamsSpec.INK, RamsSpec.PAPER) >= 13.0)
        assertTrue(wcagContrast(RamsSpec.INK, RamsSpec.LIGHT_TONE) >= 10.5)
        assertTrue(wcagContrast(RamsSpec.INK, RamsSpec.DARK_TONE) >= 8.5)
        assertTrue(wcagContrast(RamsSpec.INK, RamsSpec.KEYBOARD_TRAY) >= 11.0)

        // QuietInk stays #6B6B6B on Paper (>= 4.5:1).
        assertEquals(0xFF6B6B6BL, RamsSpec.QUIET_INK)
        assertTrue(wcagContrast(RamsSpec.QUIET_INK, RamsSpec.PAPER) >= 4.5)

        // Owner contrast decision: darker sub-tokens ONLY for the two flagged LightTone pairs.
        assertEquals(0xFF5B5B5BL, RamsSpec.FIELD_EXAMPLE_INK)
        assertTrue(wcagContrast(RamsSpec.FIELD_EXAMPLE_INK, RamsSpec.LIGHT_TONE) >= 4.5)

        assertEquals(0xFFA33015L, RamsSpec.RED_WORD_ON_TONE)
        assertTrue(wcagContrast(RamsSpec.RED_WORD_ON_TONE, RamsSpec.LIGHT_TONE) >= 4.5)

        // Signal colours on Paper / filled main bodies (Red #B43619 stays everywhere else).
        assertEquals(0xFFB43619L, RamsSpec.RED)
        assertTrue(wcagContrast(RamsSpec.RED, RamsSpec.PAPER) >= 4.5)
        assertTrue(wcagContrast(RamsSpec.GREEN, RamsSpec.PAPER) >= 4.5)
        assertTrue(wcagContrast(RamsSpec.ON_ORANGE, RamsSpec.ORANGE) >= 4.5)

        // Orange fails contrast on Paper (< 3.0) and is strictly forbidden as text.
        assertTrue(wcagContrast(RamsSpec.ORANGE, RamsSpec.PAPER) < 2.5)
    }

    @Test
    fun placeTileContrastAndEqualPastelLightness() {
        val pastels = listOf(
            RamsSpec.PLACE_COMMUNICATION,
            RamsSpec.PLACE_ENTERTAINMENT,
            RamsSpec.PLACE_TOOLS,
        )
        for (tint in pastels) {
            val onPaper = wcagContrast(tint, RamsSpec.PAPER)
            assertTrue("Pastel on paper ratio $onPaper out of 1.7..1.95", onPaper in 1.70..1.95)
            val inkOnTint = wcagContrast(RamsSpec.INK, tint)
            assertTrue("Ink on pastel ratio $inkOnTint < 7.1", inkOnTint >= 7.1)
        }
        assertTrue(wcagContrast(RamsSpec.PAPER, RamsSpec.PLACE_MACHINE) >= 8.0)
    }

    @Test
    fun gridColumnAndButtonMathIsExact() {
        // 24dp margin + 44dp tile + 17dp gap = 85dp text column.
        assertEquals(GridSpec.TEXT_OFFSET_DP, GridSpec.TILE_DP + GridSpec.TILE_GAP_DP, 0.001f)
        assertEquals(85f, GridSpec.MARGIN_DP + GridSpec.TILE_DP + GridSpec.TILE_GAP_DP, 0.001f)
        assertEquals(85f, GridSpec.TEXT_COLUMN_DP, 0.001f)

        // (424 - 48 - 9) / 2 = 183.5dp fixed button width.
        val expectedButton = (DeviceSpec.WIDTH_DP - 2f * GridSpec.MARGIN_DP - GridSpec.KEY_GAP_DP) / 2f
        assertEquals(183.5f, expectedButton, 0.001f)
        assertEquals(expectedButton, GridSpec.BUTTON_WIDTH_DP, 0.001f)

        // Vertical bands on 933dp screen.
        assertEquals(851f, DeviceSpec.HEIGHT_DP - GridSpec.BOTTOM_DP - GridSpec.BAND_DP, 0.001f)
        assertEquals(GridSpec.FOOTER_TOP_DP, DeviceSpec.HEIGHT_DP - GridSpec.BOTTOM_DP - GridSpec.BAND_DP, 0.001f)
        assertTrue(GridSpec.TOP_DP + GridSpec.BAND_DP <= GridSpec.CONTENT_TOP_DP)

        // Accessibility minimum target.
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

        // Header band at 59dp clears the 47dp camera cutout by 12dp (> 8dp clearance).
        val cutoutClearance = GridSpec.TOP_DP - DeviceSpec.HOLE_HEIGHT_DP
        assertEquals(12f, cutoutClearance, 0.001f)
        assertTrue(cutoutClearance > DeviceSpec.HOLE_CLEARANCE_DP)

        // Ultrasonic UDFPS vertical band sits in empty Paper above PairRow (795..843dp).
        val udfpsBottom = DeviceSpec.UDFPS_CENTER_Y_DP + DeviceSpec.UDFPS_RADIUS_DP
        val pairRowTop = GridSpec.FOOTER_TOP_DP - 8f - GridSpec.BAND_DP
        assertTrue("UDFPS bottom $udfpsBottom overlaps PairRow top $pairRowTop", udfpsBottom < pairRowTop)
    }

    @Test
    fun motionAndTypographySpecsMatchGuidelines() {
        assertEquals(0, MotionSpec.PRESS_MS)
        assertEquals(120, MotionSpec.RELEASE_MS)
        assertEquals(200, MotionSpec.STANDARD_MS)
        assertEquals(250, MotionSpec.EMPHASIZED_MS)
        assertEquals(0.2f, MotionSpec.EASE_OUT_X1, 0.0001f)
        assertEquals(0f, MotionSpec.EASE_OUT_Y1, 0.0001f)
        assertEquals(0f, MotionSpec.EASE_OUT_X2, 0.0001f)
        assertEquals(1f, MotionSpec.EASE_OUT_Y2, 0.0001f)

        // Exact 15 named styles from guidelines/tokens.json.
        assertEquals(15, TypeStyleSpec.entries.size)
        assertEquals(15, TypeStyleSpec.entries.map { it.tokenName }.toSet().size)
        assertTrue(TypeStyleSpec.Clock.tabular)
        assertTrue(TypeStyleSpec.StatusTime.tabular)
        assertTrue(TypeStyleSpec.ScaleFigure.tabular)
        assertEquals(88f, TypeStyleSpec.Clock.sizeSp, 0.001f)
        assertEquals(28f, TypeStyleSpec.Title.sizeSp, 0.001f)
        assertEquals(11f, TypeStyleSpec.ScaleFigure.sizeSp, 0.001f)
    }

    @Test
    fun buttonStateColorResolutionEnforcesRulesAndContrast() {
        // Ordinary act: LightTone body, Ink word.
        val ordinary = ButtonSpec.resolve(RamsSpec.INK, main = false, enabled = true)
        assertEquals(RamsSpec.LIGHT_TONE, ordinary.bodyArgb)
        assertEquals(RamsSpec.INK, ordinary.wordArgb)
        assertEquals(false, ordinary.outlined)
        assertEquals(false, ordinary.filled)
        assertEquals(false, ordinary.idle)
        assertTrue(wcagContrast(ordinary.wordArgb, ordinary.bodyArgb) >= 10.0)

        // Destructive side act: LightTone body, darker RedWordOnTone (#A33015) word.
        val destructiveSide = ButtonSpec.resolve(RamsSpec.RED, main = false, enabled = true)
        assertEquals(RamsSpec.LIGHT_TONE, destructiveSide.bodyArgb)
        assertEquals(RamsSpec.RED_WORD_ON_TONE, destructiveSide.wordArgb)
        assertEquals(false, destructiveSide.outlined)
        assertEquals(false, destructiveSide.filled)
        assertTrue(wcagContrast(destructiveSide.wordArgb, destructiveSide.bodyArgb) >= 4.5)

        // Filled main red act (End call, Decline, step-2 Erase): Red (#B43619) body, Paper word.
        val mainRed = ButtonSpec.resolve(RamsSpec.RED, main = true, enabled = true)
        assertEquals(RamsSpec.RED, mainRed.bodyArgb)
        assertEquals(RamsSpec.PAPER, mainRed.wordArgb)
        assertEquals(true, mainRed.filled)
        assertEquals(false, mainRed.outlined)
        assertTrue(wcagContrast(mainRed.wordArgb, mainRed.bodyArgb) >= 4.5)

        // Filled main green act (Call, Answer, Emergency call): Green (#3C7A22) body, Paper word.
        val mainGreen = ButtonSpec.resolve(RamsSpec.GREEN, main = true, enabled = true)
        assertEquals(RamsSpec.GREEN, mainGreen.bodyArgb)
        assertEquals(RamsSpec.PAPER, mainGreen.wordArgb)
        assertEquals(true, mainGreen.filled)
        assertTrue(wcagContrast(mainGreen.wordArgb, mainGreen.bodyArgb) >= 4.5)

        // Idle via QuietInk or enabled = false: Paper body + QuietInk outline + QuietInk word.
        val idleQuiet = ButtonSpec.resolve(RamsSpec.QUIET_INK, main = false, enabled = true)
        assertEquals(RamsSpec.PAPER, idleQuiet.bodyArgb)
        assertEquals(RamsSpec.QUIET_INK, idleQuiet.wordArgb)
        assertEquals(true, idleQuiet.outlined)
        assertEquals(true, idleQuiet.idle)
        assertTrue(wcagContrast(idleQuiet.wordArgb, idleQuiet.bodyArgb) >= 4.5)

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

        // Arbitrary minute-scale position (e.g. 600s track at midpoint -> 300s).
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

        // Inside a rectangle always has distance 0 and wins unconditionally.
        assertEquals(0f, KeyHitSpec.rectDistanceSquared(narrow, 20f, 24f), 0.0001f)
        assertEquals(0, KeyHitSpec.findNearestIndex(rects, 0f, 0f))
        assertEquals(0, KeyHitSpec.findNearestIndex(rects, 39.99f, 24f))
        assertEquals(1, KeyHitSpec.findNearestIndex(rects, 46.01f, 24f))
        assertEquals(2, KeyHitSpec.findNearestIndex(rects, 20f, 60f))

        // Inside the 6px gap between narrow [0..40] and wide [46..146]:
        // Closer to narrow -> narrow; closer to wide -> wide.
        assertEquals(0, KeyHitSpec.findNearestIndex(rects, 42.5f, 24f))
        assertEquals(1, KeyHitSpec.findNearestIndex(rects, 43.5f, 24f))

        // Exact midpoint x = 43.0 has equal edge distance (3.0) to both narrow and wide;
        // tie breaks to nearer centre (narrow centre x = 20, dist 23 vs wide centre x = 96, dist 53).
        assertEquals(0, KeyHitSpec.findNearestIndex(rects, 43f, 24f))
        assertEquals(0, KeyHitSpec.findNearestIndex(listOf(wide, narrow), 43f, 24f).let { if (it == 1) 0 else 1 })

        // Vertical gap midpoint y = 51 between narrow and below (identical size) picks deterministically.
        val vMid = KeyHitSpec.findNearestIndex(rects, 20f, 51f)
        assertTrue(vMid == 0 || vMid == 2)

        // Empty list or only empty rects returns -1.
        assertEquals(-1, KeyHitSpec.findNearestIndex(emptyList(), 10f, 10f))
        assertEquals(-1, KeyHitSpec.findNearestIndex(listOf(empty), 20f, 25f))
    }
}
