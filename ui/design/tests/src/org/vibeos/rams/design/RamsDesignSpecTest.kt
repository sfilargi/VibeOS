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
}
