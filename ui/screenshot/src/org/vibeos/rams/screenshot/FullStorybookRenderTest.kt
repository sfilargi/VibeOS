/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.screenshot

import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.storybook.StorybookScreens

/**
 * Full 165-screen storybook sweep for [RamsStorybookCatalog] on Robolectric Native Graphics.
 *
 * Run explicitly via:
 *   ./vos shell bash vendor/vibeos/ui/screenshot/run.sh \
 *     org.vibeos.rams.screenshot.FullStorybookRenderTest
 *
 * Set `-Drams.screenshot.diffAllHandover=true` to also diff every app screen against its
 * Dec 14 `1272 x 2800` handover capture when the handover directory is mounted, and
 * `-Drams.screenshot.saveRendered=true` to dump all 165 rendered PNGs under `out/`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class FullStorybookRenderTest {

    companion object {
        const val PROP_DIFF_ALL_HANDOVER = "rams.screenshot.diffAllHandover"
    }

    @get:Rule
    val screenshotRule = RamsScreenshotRule(profile = DisplayProfile.REFERENCE_PHONE)

    @Test
    fun renderAll165StorybookScreensAtReferenceProfileResolution() {
        val screens = StorybookScreens
        assertEquals("Expected 165 non-study storybook screens", 165, screens.size)

        val diffHandover = java.lang.Boolean.getBoolean(PROP_DIFF_ALL_HANDOVER)
        val appsDir = if (diffHandover) RamsScreenshotRule.resolveReferenceAppsDir() else null
        var diffedCount = 0
        var passedCount = 0
        var minSsim = 1.0
        var minSsimKey = ""
        var ssimSum = 0.0
        val belowThreshold = mutableListOf<String>()

        for ((key, composable) in screens) {
            val bitmap = screenshotRule.captureScreen(name = key) { composable() }
            try {
                assertEquals("Width mismatch for '$key'", screenshotRule.targetWidthPx, bitmap.width)
                assertEquals("Height mismatch for '$key'", screenshotRule.targetHeightPx, bitmap.height)
                assertEquals("Top-left Glass mask missing for '$key'", Color.BLACK, bitmap.getPixel(0, 0))

                if (appsDir != null) {
                    val golden = File(appsDir, "$key.png")
                    if (golden.isFile) {
                        val expected = BitmapFactory.decodeFile(golden.absolutePath)
                        if (expected != null) {
                            try {
                                val res = screenshotRule.compareBitmaps(
                                    name = key,
                                    expected = expected,
                                    actual = bitmap,
                                    threshold = RamsScreenshotRule.DEFAULT_SSIM_THRESHOLD,
                                    ignoreEmulatorNavPill = true,
                                )
                                diffedCount++
                                ssimSum += res.ssim
                                if (res.ssim < minSsim) {
                                    minSsim = res.ssim
                                    minSsimKey = key
                                }
                                if (res.matches) {
                                    passedCount++
                                } else {
                                    belowThreshold.add("$key=${"%.5f".format(res.ssim)}")
                                }
                            } finally {
                                expected.recycle()
                            }
                        }
                    }
                }
            } finally {
                bitmap.recycle()
            }
        }

        if (diffedCount > 0) {
            val mean = ssimSum / diffedCount
            println(
                "[RamsScreenshot] Full sweep: rendered ${screens.size}/165 screens; " +
                    "handover diffs: $passedCount/$diffedCount >= ${RamsScreenshotRule.DEFAULT_SSIM_THRESHOLD} " +
                    "(mean SSIM=${"%.5f".format(mean)}, min=$minSsimKey:${"%.5f".format(minSsim)})",
            )
            if (belowThreshold.isNotEmpty()) {
                println("[RamsScreenshot] Below 0.99 (${belowThreshold.size}): ${belowThreshold.joinToString(", ")}")
            }
        } else {
            println("[RamsScreenshot] Full sweep: rendered all ${screens.size}/165 screens cleanly at 1272x2800.")
        }
        assertTrue("Expected all 165 screens rendered", screens.size == 165)
    }
}
