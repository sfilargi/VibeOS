/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.screenshot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.RamsSpec
import org.vibeos.rams.storybook.Mockups
import org.vibeos.rams.storybook.RepresentativeScreens
import org.vibeos.rams.storybook.StorybookScreens
import org.vibeos.rams.storybook.apps.AppMockups

/**
 * Host Robolectric Native Graphics (`graphicsMode=NATIVE`) golden screenshot verification suite
 * for VibeOS at the default [DisplayProfile.REFERENCE_PHONE] resolution
 * (`424 x 933 dp`, `1272 x 2800 px` @ `480 dpi`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class StorybookGoldenTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule(profile = DisplayProfile.REFERENCE_PHONE)

    @Test
    fun storybookCatalogCoversAll165NonStudyScreens() {
        assertEquals("Expected 9 core + 6 Four-Places screens in Mockups", 15, Mockups.size)
        assertEquals("Expected 150 app storybook screens in AppMockups", 150, AppMockups.size)
        assertEquals("Expected 165 total non-study storybook screens", 165, StorybookScreens.size)
        for (key in RepresentativeScreens) {
            assertTrue("Missing representative screen '$key'", StorybookScreens.containsKey(key))
        }
    }

    @Test
    fun renderHomeAtReferenceProfileResolution() {
        verifyScreen("home", expectedTokens = listOf(RamsSpec.PAPER, RamsSpec.LIGHT_TONE, RamsSpec.INK))
    }

    @Test
    fun renderLockAtReferenceProfileResolution() {
        verifyScreen("lock", expectedTokens = listOf(RamsSpec.PAPER, RamsSpec.LIGHT_TONE, RamsSpec.INK))
    }

    @Test
    fun renderPinAtReferenceProfileResolution() {
        verifyScreen(
            "pin",
            expectedTokens = listOf(
                RamsSpec.PAPER,
                RamsSpec.LIGHT_TONE,
                RamsSpec.DARK_TONE,
                RamsSpec.GREEN,
                RamsSpec.RED,
                RamsSpec.INK,
            ),
        )
    }

    @Test
    fun renderControlsAtReferenceProfileResolution() {
        verifyScreen(
            "controls",
            expectedTokens = listOf(
                RamsSpec.PAPER,
                RamsSpec.ORANGE,
                RamsSpec.DARK_TONE,
                RamsSpec.INK,
            ),
        )
    }

    @Test
    fun renderSettingsMainAndDiffAgainstHandoverGolden() {
        verifyScreen(
            "settings-main",
            expectedTokens = listOf(RamsSpec.PAPER, RamsSpec.INK, RamsSpec.QUIET_INK),
            requireHandoverGoldenIfPresent = true,
        )
    }

    @Test
    fun renderPhoneIncomingAndDiffAgainstHandoverGolden() {
        verifyScreen(
            "phone-incoming",
            expectedTokens = listOf(RamsSpec.PAPER, RamsSpec.GREEN, RamsSpec.RED, RamsSpec.LIGHT_TONE),
            requireHandoverGoldenIfPresent = true,
        )
    }

    @Test
    fun renderCalculatorSumAndDiffAgainstHandoverGolden() {
        verifyScreen(
            "calculator-sum",
            expectedTokens = listOf(
                RamsSpec.PAPER,
                RamsSpec.LIGHT_TONE,
                RamsSpec.DARK_TONE,
                RamsSpec.ORANGE,
                RamsSpec.RED,
            ),
            requireHandoverGoldenIfPresent = true,
        )
    }

    @Test
    fun renderKeyboardLettersAndDiffAgainstHandoverGolden() {
        verifyScreen(
            "keyboard-letters",
            expectedTokens = listOf(
                RamsSpec.PAPER,
                RamsSpec.KEYBOARD_TRAY,
                RamsSpec.DARK_TONE,
                RamsSpec.INK,
            ),
            requireHandoverGoldenIfPresent = true,
        )
    }

    @Test
    fun renderCategoriesHomeAtReferenceProfileResolution() {
        verifyScreen(
            "categories-home",
            expectedTokens = listOf(
                RamsSpec.PAPER,
                RamsSpec.PLACE_COMMUNICATION,
                RamsSpec.PLACE_ENTERTAINMENT,
                RamsSpec.PLACE_TOOLS,
                RamsSpec.PLACE_MACHINE,
            ),
        )
    }

    @Test
    fun regressionProducesSideBySideDiffArtifactInOut() {
        val clean = screenshotRule.captureScreen("home-regression-base") {
            StorybookScreens.getValue("home")()
        }
        assertEquals(screenshotRule.targetWidthPx, clean.width)
        assertEquals(screenshotRule.targetHeightPx, clean.height)

        // Introduce a visible regression block (violating Paper surface with a foreign bar).
        val broken = clean.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(broken)
        val paint = Paint().apply { color = Color.rgb(0, 120, 255) }
        canvas.drawRect(100f, 300f, 1172f, 1200f, paint)

        val diffOutDir = File(RamsScreenshotRule.resolveOutputDir(), "regression-check")
        val result = screenshotRule.compareBitmaps(
            name = "home-synthetic-regression",
            expected = clean,
            actual = broken,
            threshold = RamsScreenshotRule.DEFAULT_SSIM_THRESHOLD,
            outputDir = diffOutDir,
        )

        assertFalse("Synthetic regression must fail MSSIM >= 0.99", result.matches)
        assertTrue("Expected SSIM < 0.99 on mutated bitmap, got ${result.ssim}", result.ssim < 0.99)
        assertNotNull("Expected side-by-side diff artifact path", result.diffFile)
        assertTrue("Diff PNG must exist on disk", result.diffFile!!.isFile)
        assertTrue("Diff PNG must be non-empty", result.diffFile!!.length() > 1000)

        // Clean up the synthetic regression artifacts? Keep them in out/ so reviewers can inspect.
        clean.recycle()
        broken.recycle()
    }

    private fun verifyScreen(
        key: String,
        expectedTokens: List<Long>,
        requireHandoverGoldenIfPresent: Boolean = false,
    ) {
        val composable = StorybookScreens.getValue(key)
        val captured = screenshotRule.captureScreen(name = key) { composable() }
        assertEquals(
            "Screen '$key' width must be ${screenshotRule.targetWidthPx}",
            screenshotRule.targetWidthPx,
            captured.width,
        )
        assertEquals(
            "Screen '$key' height must be ${screenshotRule.targetHeightPx}",
            screenshotRule.targetHeightPx,
            captured.height,
        )

        // Verify corner glass mask is black (0, 0) and page surface contains expected design tokens.
        assertEquals(
            "Top-left corner of '$key' must be black Glass mask",
            Color.BLACK,
            captured.getPixel(0, 0),
        )
        val presentColors = sampleDistinctRgb(captured)
        for (tokenArgb in expectedTokens) {
            val rgb = (tokenArgb and 0xFFFFFFL).toInt()
            assertTrue(
                "Screen '$key' missing expected Rams token #${"%06X".format(rgb)}",
                hasColorNear(presentColors, rgb, tolerance = 3),
            )
        }

        // Write rendered capture into out/host/linux-x86/rams-screenshots/representative/ for inspection.
        val repDir = File(RamsScreenshotRule.resolveOutputDir(), "representative")
        screenshotRule.savePng(captured, File(repDir, "$key.png"))

        // If handover Dec 14 1272x2800 PNG exists, diff directly with MSSIMMatcher(0.99).
        val goldenFile = resolveHandoverGolden(key)
        if (goldenFile != null) {
            val expected = android.graphics.BitmapFactory.decodeFile(goldenFile.absolutePath)
            assertNotNull("Failed to decode ${goldenFile.absolutePath}", expected)
            val result = screenshotRule.compareBitmaps(
                name = key,
                expected = expected,
                actual = captured,
                threshold = RamsScreenshotRule.DEFAULT_SSIM_THRESHOLD,
                ignoreEmulatorNavPill = true,
            )
            println(
                "[RamsScreenshot] $key vs ${goldenFile.name}: " +
                    "SSIM=${"%.5f".format(result.ssim)} " +
                    "(diffPx=${result.pixelsDifferent}/${result.pixelsCompared}, matches=${result.matches})",
            )
            assertTrue(
                "Screen '$key' SSIM=${"%.5f".format(result.ssim)} < ${RamsScreenshotRule.DEFAULT_SSIM_THRESHOLD} " +
                    "against ${goldenFile.absolutePath} (diff: ${result.diffFile?.absolutePath})",
                result.matches,
            )
            expected.recycle()
        } else {
            assertFalse(
                "Handover golden expected for '$key' when handover directory is mounted",
                requireHandoverGoldenIfPresent && RamsScreenshotRule.resolveReferenceAppsDir() != null,
            )
            // Determinism self-check: a second render of the same screen must match at SSIM = 1.0.
            val second = screenshotRule.captureScreen { composable() }
            val selfDiff = screenshotRule.compareBitmaps(
                name = "$key-determinism",
                expected = captured,
                actual = second,
                threshold = 1.0,
            )
            println("[RamsScreenshot] $key determinism: SSIM=${"%.5f".format(selfDiff.ssim)}")
            assertTrue("Screen '$key' must render deterministically (SSIM=${selfDiff.ssim})", selfDiff.matches)
            second.recycle()
        }

        captured.recycle()
    }

    private fun resolveHandoverGolden(key: String): File? {
        val appsDir = RamsScreenshotRule.resolveReferenceAppsDir() ?: return null
        val appPng = File(appsDir, "$key.png")
        if (appPng.isFile) return appPng
        return null
    }

    private fun sampleDistinctRgb(bitmap: Bitmap): HashSet<Int> {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val set = HashSet<Int>(1024)
        var i = 0
        while (i < pixels.size) {
            set.add(pixels[i] and 0xFFFFFF)
            i += 2
        }
        return set
    }

    private fun hasColorNear(colors: Set<Int>, targetRgb: Int, tolerance: Int): Boolean {
        if (colors.contains(targetRgb)) return true
        val tr = (targetRgb shr 16) and 0xFF
        val tg = (targetRgb shr 8) and 0xFF
        val tb = targetRgb and 0xFF
        for (c in colors) {
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            if (kotlin.math.abs(r - tr) <= tolerance &&
                kotlin.math.abs(g - tg) <= tolerance &&
                kotlin.math.abs(b - tb) <= tolerance
            ) {
                return true
            }
        }
        return false
    }
}
