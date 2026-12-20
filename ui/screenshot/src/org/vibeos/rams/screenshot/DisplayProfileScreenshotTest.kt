/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.screenshot

import android.graphics.Color
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.GridSpec

/**
 * Verifies that [RamsScreenshotRule] accepts a non-default [DisplayProfile] (specifically
 * [DisplayProfile.GRIZZLY], the Pixel 11 Pro placeholder profile) and renders VibeOS v5 screens
 * cleanly at that profile's exact framebuffer dimensions without any hardcoded macan assumptions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w426dp-h952dp-xxhdpi")
class DisplayProfileScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule(profile = DisplayProfile.GRIZZLY)

    @Test
    fun referenceAndGrizzlyDisplayProfilesHaveConsistentGeometry() {
        val macan = DisplayProfile.MACAN
        assertEquals(1272, macan.widthPx)
        assertEquals(2800, macan.heightPx)
        assertEquals(480, macan.densityDpi)
        assertEquals(3.0f, macan.density, 0.001f)
        assertEquals(424f, macan.widthDp, 0.01f)
        assertEquals(45f, macan.cornerDp, 0.001f)
        assertEquals(25.33f, macan.holeWidthDp, 0.01f)
        assertEquals(47f, macan.holeHeightDp, 0.001f)
        assertEquals(23.5f, macan.holeCentreDp, 0.001f)
        assertTrue(macan.udfpsCenterYDp + macan.udfpsRadiusDp < macan.heightDp - GridSpec.BOTTOM_DP - GridSpec.BAND_DP)

        val grizzly = DisplayProfile.GRIZZLY
        assertEquals("grizzly", grizzly.name)
        assertEquals(1280, grizzly.widthPx)
        assertEquals(2856, grizzly.heightPx)
        assertEquals(480, grizzly.densityDpi)
        assertEquals(3.0f, grizzly.density, 0.001f)
        assertTrue(grizzly.widthPx != macan.widthPx)
        assertTrue(grizzly.heightPx != macan.heightPx)
        assertEquals(grizzly.holeHeightDp / 2f, grizzly.holeCentreDp, 0.001f)
    }

    @Test
    fun vibeScreenRendersAtGrizzlyProfileDimensions() {
        val bitmap = screenshotRule.captureScreen(name = "grizzly-smoke") {
            VibeTheme {
                ListScreen(
                    header = {
                        ScreenHeader(
                            title = "Display",
                            nav = HeaderNav.back(onClick = {}),
                        )
                    },
                ) {
                    ListRow(title = "Brightness", subtitle = "Adaptive")
                    ListRow(title = "Timeout", subtitle = "1 minute")
                }
            }
        }
        try {
            assertEquals(DisplayProfile.GRIZZLY.widthPx, bitmap.width)
            assertEquals(DisplayProfile.GRIZZLY.heightPx, bitmap.height)
            // Pure black VibeOS background at top-left and bottom-right corners.
            assertEquals(Color.BLACK, bitmap.getPixel(0, 0))
            assertEquals(Color.BLACK, bitmap.getPixel(bitmap.width - 1, bitmap.height - 1))
        } finally {
            bitmap.recycle()
        }
    }
}
