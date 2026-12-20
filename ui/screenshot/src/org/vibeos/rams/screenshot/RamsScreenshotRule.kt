/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.screenshot

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.view.Display
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalCursorBlinkEnabled
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import java.io.File
import java.io.FileOutputStream
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import com.vibeos.ui.theme.VibeTheme
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import platform.test.screenshot.HardwareRenderingRule
import platform.test.screenshot.captureToBitmapAsync
import platform.test.screenshot.matchers.MSSIMMatcher
import platform.test.screenshot.matchers.PixelPerfectMatcher

/** Result of comparing a rendered RamsOS screen against a reference bitmap. */
data class ScreenshotDiffResult(
    val matches: Boolean,
    val ssim: Double,
    val pixelsCompared: Int,
    val pixelsSimilar: Int,
    val pixelsDifferent: Int,
    val width: Int,
    val height: Int,
    val actualFile: File? = null,
    val diffFile: File? = null,
)

/**
 * Host Robolectric Native Graphics (RNG) screenshot test rule for VibeOS.
 *
 * Renders Composables on the configured [DisplayProfile] framebuffer geometry
 * (default [DisplayProfile.REFERENCE_PHONE]: `1272 x 2800 px` at `480 dpi` / `424 x 933.33 dp`;
 * also supports [DisplayProfile.GRIZZLY] or custom profiles) with zero Material dependencies,
 * compares captures via `platform-screenshot-diff-core`'s [MSSIMMatcher], and writes
 * side-by-side `[Expected | Actual | Pixel Diff]` PNG artifacts into `out/` on failure.
 */
class RamsScreenshotRule(
    val profile: DisplayProfile = DisplayProfile.REFERENCE_PHONE,
    val defaultThreshold: Double = DEFAULT_SSIM_THRESHOLD,
) : TestRule {

    constructor(
        targetWidthPx: Int,
        targetHeightPx: Int,
        defaultThreshold: Double = DEFAULT_SSIM_THRESHOLD,
    ) : this(
        profile = DisplayProfile(
            name = "custom",
            widthPx = targetWidthPx,
            heightPx = targetHeightPx,
            densityDpi = DisplayProfile.REFERENCE_PHONE.densityDpi,
        ),
        defaultThreshold = defaultThreshold,
    )

    val targetWidthPx: Int get() = profile.widthPx
    val targetHeightPx: Int get() = profile.heightPx
    val targetDensityDpi: Int get() = profile.densityDpi

    companion object {
        val DEFAULT_PROFILE: DisplayProfile = DisplayProfile.REFERENCE_PHONE
        const val REFERENCE_WIDTH_PX = 1272
        const val REFERENCE_HEIGHT_PX = 2800
        const val REFERENCE_DENSITY_DPI = 480

        @Deprecated("Use DisplayProfile.MACAN.widthPx or screenshotRule.targetWidthPx")
        const val MACAN_WIDTH_PX = REFERENCE_WIDTH_PX
        @Deprecated("Use DisplayProfile.MACAN.heightPx or screenshotRule.targetHeightPx")
        const val MACAN_HEIGHT_PX = REFERENCE_HEIGHT_PX
        @Deprecated("Use DisplayProfile.MACAN.densityDpi or screenshotRule.targetDensityDpi")
        const val MACAN_DENSITY_DPI = REFERENCE_DENSITY_DPI

        const val DEFAULT_SSIM_THRESHOLD = 0.99

        const val PROP_OUTPUT_DIR = "rams.screenshot.outputDir"
        const val PROP_REFERENCE_DIR = "rams.screenshot.referenceDir"
        const val PROP_SAVE_RENDERED = "rams.screenshot.saveRendered"
        const val PROP_V5_CAPTURE_DIR = "vibe.pixelmatch.captureDir"
        const val PROP_V5_SCREENS = "vibe.pixelmatch.screens"

        /** Resolves the optional comma-separated screen filter (`-Dvibe.pixelmatch.screens=Main,Home`). */
        fun requestedV5Screens(): Set<String>? =
            System.getProperty(PROP_V5_SCREENS)
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                ?.takeIf { it.isNotEmpty() }

        /** Resolves the directory where [captureV5Screen] writes `<Name>.png` + `<Name>.meta.json`. */
        fun resolveV5CaptureDir(): File {
            System.getProperty(PROP_V5_CAPTURE_DIR)?.takeIf { it.isNotBlank() }?.let {
                return File(it).apply { mkdirs() }
            }
            return File(resolveOutputDir(), "v5-captures").apply { mkdirs() }
        }

        /**
         * Resolves the artifact output directory under `out/host/linux-x86/rams-screenshots`
         * (overridable via `-Drams.screenshot.outputDir=...`).
         */
        fun resolveOutputDir(): File {
            System.getProperty(PROP_OUTPUT_DIR)?.takeIf { it.isNotBlank() }?.let {
                return File(it).apply { mkdirs() }
            }
            val candidates = listOf(
                File("/src/out/host/linux-x86/rams-screenshots"),
                findTreeOutDir()?.let { File(it, "host/linux-x86/rams-screenshots") },
                File(System.getProperty("java.io.tmpdir", "/tmp"), "rams-screenshots"),
            )
            val chosen = candidates.filterNotNull().firstOrNull { dir ->
                dir.parentFile?.exists() == true || dir.mkdirs()
            } ?: File(System.getProperty("java.io.tmpdir", "/tmp"), "rams-screenshots")
            chosen.mkdirs()
            return chosen
        }

        /**
         * Locates the Dec 14 handover `1272 x 2800` mockup PNG directory if mounted in the
         * build environment (`-Drams.screenshot.referenceDir=...` takes precedence).
         */
        fun resolveReferenceAppsDir(): File? {
            System.getProperty(PROP_REFERENCE_DIR)?.takeIf { it.isNotBlank() }?.let { path ->
                val f = File(path)
                if (f.isDirectory) return f
            }
            val home = System.getenv("HOME") ?: System.getProperty("user.home")
            val candidates = listOfNotNull(
                home?.let { File(it, "ui-redesign/handover/RamsOS/mockups/apps") },
                home?.let { File(it, ".cache/vibeos/home/ui-redesign/handover/RamsOS/mockups/apps") },
                File("/home/builder/ui-redesign/handover/RamsOS/mockups/apps"),
            )
            return candidates.firstOrNull { it.isDirectory }
        }

        /** Locates the parent `handover/RamsOS/mockups` directory if mounted. */
        fun resolveHandoverMockupsRoot(): File? = resolveReferenceAppsDir()?.parentFile

        private fun findTreeOutDir(): File? {
            var cur: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
            repeat(8) {
                if (cur == null) return null
                if (cur!!.name == "out" && File(cur, "host").isDirectory) return cur
                val childOut = File(cur, "out")
                if (childOut.isDirectory && File(childOut, "host").isDirectory) return childOut
                cur = cur!!.parentFile
            }
            return null
        }
    }

    private val hardwareRenderingRule = HardwareRenderingRule()
    private val displayGeometryRule = DisplayProfileGeometryRule(profile)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var contentHostInstalled = false
    private val activeContent = androidx.compose.runtime.mutableStateOf<Pair<Int, (@Composable () -> Unit)?>>(0 to null)

    private val chain: RuleChain = RuleChain
        .outerRule(hardwareRenderingRule)
        .around(displayGeometryRule)
        .around(composeRule)

    override fun apply(base: Statement, description: Description): Statement =
        chain.apply(
            object : Statement() {
                override fun evaluate() {
                    contentHostInstalled = false
                    activeContent.value = 0 to null
                    base.evaluate()
                }
            },
            description,
        )

    /**
     * Renders [content] full-screen at [targetWidthPx] x [targetHeightPx] (default `1272 x 2800`)
     * with cursor blinking disabled and returns an `ARGB_8888` [Bitmap].
     *
     * May be called multiple times within the same JUnit test method: the first call installs a
     * reusable root slot on [ComponentActivity], and subsequent calls swap the active composable
     * cleanly under a fresh `key(generation)` scope.
     */
    fun captureScreen(
        name: String? = null,
        content: @Composable () -> Unit,
    ): Bitmap {
        val nextGen = activeContent.value.first + 1
        if (!contentHostInstalled) {
            contentHostInstalled = true
            val activity = composeRule.activity
            activity.runOnUiThread {
                activity.window.setDecorFitsSystemWindows(false)
            }
            activeContent.value = nextGen to content
            composeRule.setContent {
                val (gen, slot) = activeContent.value
                CompositionLocalProvider(LocalCursorBlinkEnabled provides false) {
                    androidx.compose.runtime.key(gen) {
                        Box(Modifier.fillMaxSize()) {
                            slot?.invoke()
                        }
                    }
                }
            }
        } else {
            composeRule.runOnUiThread {
                activeContent.value = nextGen to content
                Snapshot.sendApplyNotifications()
            }
        }
        if (!composeRule.mainClock.autoAdvance) {
            // Pump 3 frames when autoAdvance is disabled (used for screens with infinite
            // LaunchedEffect clock loops):
            //   1) Recompose the new key(gen) slot and launch initial effects.
            //   2) Apply state/scroll mutations from LaunchedEffect / withFrameNanos and re-layout.
            //   3) Complete final Choreographer draw traversal before capturing the framebuffer.
            repeat(3) {
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
            }
        } else {
            composeRule.waitForIdle()
        }

        val rootView = (composeRule.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val captured = captureViewExact(rootView)

        if (name != null && java.lang.Boolean.getBoolean(PROP_SAVE_RENDERED)) {
            val renderedDir = File(resolveOutputDir(), "rendered").apply { mkdirs() }
            savePng(captured, File(renderedDir, "$name.png"))
        }
        return captured
    }

    /**
     * Captures a VibeOS v5 screen inside [VibeTheme] at the active [profile] resolution
     * (default `1272 x 2800 px` @ `480 dpi` / DPR 3) and writes `<outputDir>/<name>.png` plus
     * `<outputDir>/<name>.meta.json` (capture epoch, timezone, and geometry) for the
     * containerized `pixelmatch` scoring tool.
     */
    fun captureV5Screen(
        name: String,
        outputDir: File = resolveV5CaptureDir(),
        epochSeconds: Long? = null,
        timezoneId: String = TimeZone.getDefault().id,
        content: @Composable () -> Unit,
    ): Bitmap {
        val epoch = epochSeconds ?: (System.currentTimeMillis() / 1000L)
        val bitmap = captureScreen(name = null) {
            VibeTheme {
                content()
            }
        }
        outputDir.mkdirs()
        savePng(bitmap, File(outputDir, "$name.png"))
        val dpr = if (profile.density % 1f == 0f) {
            profile.density.toInt().toString()
        } else {
            profile.density.toString()
        }
        val metaJson = """{"name":"$name","epoch":$epoch,"timezone":"$timezoneId","width":$targetWidthPx,"height":$targetHeightPx,"dpr":$dpr}"""
        File(outputDir, "$name.meta.json").writeText(metaJson, Charsets.UTF_8)
        return bitmap
    }

    /**
     * Captures [content] and diffs it against a reference PNG on disk using [MSSIMMatcher].
     * Writes side-by-side diff artifacts into `out/host/linux-x86/rams-screenshots/diffs/`
     * whenever SSIM falls below [threshold].
     *
     * Set [ignoreEmulatorNavPill] to `true` only when comparing against external `adb screencap`
     * emulator captures (`handover/RamsOS/mockups/apps/<key>.png`) that include SystemUI's bottom
     * gesture-navigation handle in the bottom 20 dp clearance below `KeyboardLow` (22 dp).
     */
    fun assertMatchesGoldenFile(
        name: String,
        goldenFile: File,
        threshold: Double = defaultThreshold,
        ignoreEmulatorNavPill: Boolean = false,
        content: @Composable () -> Unit,
    ): ScreenshotDiffResult {
        require(goldenFile.isFile) { "Golden PNG not found: ${goldenFile.absolutePath}" }
        val expected = BitmapFactory.decodeFile(goldenFile.absolutePath)
            ?: error("Failed to decode golden PNG: ${goldenFile.absolutePath}")
        val actual = captureScreen(name = name, content = content)
        val result = compareBitmaps(
            name = name,
            expected = expected,
            actual = actual,
            threshold = threshold,
            ignoreEmulatorNavPill = ignoreEmulatorNavPill,
        )
        if (!result.matches) {
            throw AssertionError(
                "Screenshot '$name' failed golden match against ${goldenFile.name}: " +
                    "SSIM=${"%.5f".format(result.ssim)} < $threshold " +
                    "(${result.pixelsDifferent}/${result.pixelsCompared} px differed). " +
                    "Side-by-side diff written to: ${result.diffFile?.absolutePath}",
            )
        }
        return result
    }

    /**
     * Captures both [expectedContent] (e.g. from `RamsStorybookCatalog` `StorybookScreens[key]`)
     * and [actualContent] in the same test and asserts MSSIM >= [threshold].
     */
    fun assertMatchesReferenceComposable(
        name: String,
        threshold: Double = defaultThreshold,
        expectedContent: @Composable () -> Unit,
        actualContent: @Composable () -> Unit,
    ): ScreenshotDiffResult {
        val expectedBitmap = captureScreen(name = null, content = expectedContent)
        try {
            return assertMatchesReferenceComposable(
                name = name,
                expectedBitmap = expectedBitmap,
                threshold = threshold,
                actualContent = actualContent,
            )
        } finally {
            expectedBitmap.recycle()
        }
    }

    /**
     * Captures [actualContent] and diffs it against a pre-captured [expectedBitmap].
     */
    fun assertMatchesReferenceComposable(
        name: String,
        expectedBitmap: Bitmap,
        threshold: Double = defaultThreshold,
        actualContent: @Composable () -> Unit,
    ): ScreenshotDiffResult {
        val actual = captureScreen(name = name, content = actualContent)
        val result = compareBitmaps(
            name = name,
            expected = expectedBitmap,
            actual = actual,
            threshold = threshold,
        )
        if (!result.matches) {
            throw AssertionError(
                "Screenshot '$name' regressed against reference: " +
                    "SSIM=${"%.5f".format(result.ssim)} < $threshold " +
                    "(${result.pixelsDifferent}/${result.pixelsCompared} px differed). " +
                    "Side-by-side diff written to: ${result.diffFile?.absolutePath}",
            )
        }
        return result
    }

    /**
     * Compares [expected] and [actual] with [MSSIMMatcher] (`platform-screenshot-diff-core`).
     * Writes `[Expected | Actual | Pixel Diff]` side-by-side PNG and raw expected/actual PNGs
     * to [outputDir] when the comparison fails or [writeArtifactsOnPass] is true.
     */
    fun compareBitmaps(
        name: String,
        expected: Bitmap,
        actual: Bitmap,
        threshold: Double = defaultThreshold,
        outputDir: File = File(resolveOutputDir(), "diffs"),
        writeArtifactsOnPass: Boolean = false,
        ignoreEmulatorNavPill: Boolean = false,
    ): ScreenshotDiffResult {
        require(expected.width == actual.width && expected.height == actual.height) {
            "Dimension mismatch for '$name': expected ${expected.width}x${expected.height}, " +
                "actual ${actual.width}x${actual.height}"
        }
        val width = expected.width
        val height = expected.height
        val expectedPixels = IntArray(width * height)
        val actualPixels = IntArray(width * height)
        expected.getPixels(expectedPixels, 0, width, 0, 0, width, height)
        actual.getPixels(actualPixels, 0, width, 0, 0, width, height)

        if (ignoreEmulatorNavPill &&
            width == DisplayProfile.REFERENCE_PHONE.widthPx &&
            height == DisplayProfile.REFERENCE_PHONE.heightPx
        ) {
            // Handover PNGs were captured via adb screencap on an emulator whose SystemUI drew
            // a centred gesture-nav pill in the bottom 16 dp (y=2752..2788), strictly below
            // KeyboardLow (22 dp = 66 px, y=2734) and Grid.Bottom (34 dp = 102 px, y=2698).
            val xStart = (width / 2 - 220).coerceAtLeast(0)
            val xEnd = (width / 2 + 220).coerceAtMost(width)
            val yStart = (height - 48).coerceAtLeast(0)
            val yEnd = (height - 12).coerceAtMost(height)
            for (y in yStart until yEnd) {
                val rowOff = y * width
                for (x in xStart until xEnd) {
                    expectedPixels[rowOff + x] = actualPixels[rowOff + x]
                }
            }
        }

        val matcher = MSSIMMatcher(threshold)
        val match = matcher.compareBitmaps(expectedPixels, actualPixels, width, height)
        val stats = match.comparisonStatistics
        val compared = stats.numberPixelsCompared.coerceAtLeast(1)
        val similar = stats.numberPixelsSimilar
        val ssim = similar.toDouble() / compared.toDouble()

        var actualFile: File? = null
        var diffFile: File? = null
        if (!match.matches || writeArtifactsOnPass) {
            outputDir.mkdirs()
            val expectedFile = File(outputDir, "$name.expected.png")
            actualFile = File(outputDir, "$name.actual.png")
            diffFile = File(outputDir, "$name.diff.png")
            savePng(expected, expectedFile)
            savePng(actual, actualFile)

            val diffLayer = match.diff
                ?: PixelPerfectMatcher()
                    .compareBitmaps(expectedPixels, actualPixels, width, height)
                    .diff
            val sideBySide = buildSideBySideDiff(expected, actual, diffLayer)
            savePng(sideBySide, diffFile)
            sideBySide.recycle()
        }

        return ScreenshotDiffResult(
            matches = match.matches,
            ssim = ssim,
            pixelsCompared = stats.numberPixelsCompared,
            pixelsSimilar = stats.numberPixelsSimilar,
            pixelsDifferent = stats.numberPixelsDifferent,
            width = width,
            height = height,
            actualFile = actualFile,
            diffFile = diffFile,
        )
    }

    /** Writes a bitmap as lossless PNG to [dest]. */
    fun savePng(bitmap: Bitmap, dest: File) {
        dest.parentFile?.mkdirs()
        FileOutputStream(dest).use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                "Failed to encode PNG: ${dest.absolutePath}"
            }
        }
    }

    private fun captureViewExact(rootView: View): Bitmap {
        val raw = try {
            rootView.captureToBitmapAsync().get(10, TimeUnit.SECONDS)
        } catch (_: Throwable) {
            drawViewSoftware(rootView, targetWidthPx, targetHeightPx)
        }

        if (raw.width == targetWidthPx && raw.height == targetHeightPx) {
            return raw.ensureArgb8888()
        }

        // If Robolectric's integer dp qualifier left a 1px discrepancy,
        // re-layout the root view to the exact DisplayProfile framebuffer dimensions.
        return drawViewSoftware(rootView, targetWidthPx, targetHeightPx)
    }

    private fun drawViewSoftware(view: View, widthPx: Int, heightPx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        composeRule.activity.runOnUiThread {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, widthPx, heightPx)
            val canvas = Canvas(bitmap)
            view.draw(canvas)
        }
        if (!composeRule.mainClock.autoAdvance) {
            composeRule.mainClock.advanceTimeByFrame()
        }
        composeRule.waitForIdle()
        return bitmap
    }

    private fun Bitmap.ensureArgb8888(): Bitmap =
        if (config == Bitmap.Config.ARGB_8888) this else copy(Bitmap.Config.ARGB_8888, false)

    /**
     * Produces a 3-panel side-by-side inspection PNG: `[Expected | Actual | Highlighted Diff]`.
     * Differing pixels appear in solid magenta on top of a dimmed actual backdrop.
     */
    private fun buildSideBySideDiff(expected: Bitmap, actual: Bitmap, diffMask: Bitmap?): Bitmap {
        val w = expected.width
        val h = expected.height
        val gap = 8
        val composite = Bitmap.createBitmap(w * 3 + gap * 2, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composite)
        canvas.drawColor(Color.rgb(38, 38, 38))

        canvas.drawBitmap(expected, 0f, 0f, null)
        canvas.drawBitmap(actual, (w + gap).toFloat(), 0f, null)

        val panel3X = (w * 2 + gap * 2).toFloat()
        val dimPaint = Paint().apply { alpha = 90 }
        canvas.drawBitmap(actual, panel3X, 0f, dimPaint)
        if (diffMask != null) {
            canvas.drawBitmap(diffMask, panel3X, 0f, null)
        }
        return composite
    }
}

/**
 * Sets Robolectric's default display to the configured [DisplayProfile] physical framebuffer
 * dimensions and density before Activity launch so integer dp qualifiers do not truncate height.
 */
private class DisplayProfileGeometryRule(
    private val profile: DisplayProfile,
) : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            if (Build.FINGERPRINT.contains("robolectric")) {
                applyRobolectricDisplaySize()
            }
            base.evaluate()
        }
    }

    private fun applyRobolectricDisplaySize() {
        try {
            val dmgClass = Class.forName("android.hardware.display.DisplayManagerGlobal")
            val dmg = dmgClass.getMethod("getInstance").invoke(null)
            val display = dmgClass.getMethod("getRealDisplay", Int::class.javaPrimitiveType)
                .invoke(dmg, Display.DEFAULT_DISPLAY) as? Display ?: return

            val shadowsClass = Class.forName("org.robolectric.Shadows")
            val shadowDisplay = shadowsClass.getMethod("shadowOf", Display::class.java)
                .invoke(null, display)
            val shadowCls = shadowDisplay.javaClass
            shadowCls.getMethod("setWidth", Int::class.javaPrimitiveType).invoke(shadowDisplay, profile.widthPx)
            shadowCls.getMethod("setHeight", Int::class.javaPrimitiveType).invoke(shadowDisplay, profile.heightPx)
            shadowCls.getMethod("setRealWidth", Int::class.javaPrimitiveType).invoke(shadowDisplay, profile.widthPx)
            shadowCls.getMethod("setRealHeight", Int::class.javaPrimitiveType).invoke(shadowDisplay, profile.heightPx)
            shadowCls.getMethod("setDensityDpi", Int::class.javaPrimitiveType)
                .invoke(shadowDisplay, profile.densityDpi)
        } catch (_: Throwable) {
            // Fallback handled in RamsScreenshotRule.captureViewExact.
        }
    }
}
