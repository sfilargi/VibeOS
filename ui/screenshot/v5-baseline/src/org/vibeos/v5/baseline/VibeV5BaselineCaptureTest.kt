/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.v5.baseline

import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.navigation.RouteScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.DisplayProfile
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Captures every handover v5 screen (or the subset named in `-Dvibe.pixelmatch.screens=...`)
 * at the default [DisplayProfile.REFERENCE_PHONE] resolution (`1272 x 2800 px` @ `480 dpi` / DPR 3)
 * into `-Dvibe.pixelmatch.captureDir=...` for offline pixelmatch scoring against the HTML mockups.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibeV5BaselineCaptureTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule(profile = DisplayProfile.REFERENCE_PHONE)

    @Test
    fun captureAllHandoverScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val routes = if (filter != null) {
            Route.entries.filter { it.name in filter }
        } else {
            Route.entries
        }
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        var captured = 0
        for (route in routes) {
            // Pause auto-advance so infinite LaunchedEffect clock/timer loops settle cleanly.
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(name = route.name, outputDir = outDir) {
                RouteScreen(route, PreviewNavigator)
            }
            assertEquals(screenshotRule.targetWidthPx, bmp.width)
            assertEquals(screenshotRule.targetHeightPx, bmp.height)
            bmp.recycle()
            captured++
        }
        assertEquals(routes.size, captured)
    }
}
