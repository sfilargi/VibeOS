/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.eyedropper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.SavedStateHandle
import com.android.eyedropper.ui.touchscreen.TouchscreenReticle
import com.android.eyedropper.ui.touchscreen.TouchscreenViewModel
import com.android.eyedropper.util.InputMode
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibePalette
import com.vibeos.ui.theme.VibeTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class EyeDropperV5ScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val outDir: File
        get() = File(RamsScreenshotRule.resolveOutputDir(), "v36-aosp-pickers/eyedropper").apply {
            mkdirs()
        }

    @Test
    fun captureEyeDropperV5Reticle() {
        val sample = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val c = Canvas(sample)
        c.drawColor(0xFF000000.toInt())
        val p = Paint().apply { color = 0xFFF26B1F.toInt() }
        c.drawCircle(636f, 1400f, 180f, p)
        p.color = 0xFFF4ECDB.toInt()
        c.drawRect(180f, 1750f, 1092f, 1850f, p)

        val vm = TouchscreenViewModel(SavedStateHandle())
        vm.initialize(
            bitmap = sample,
            onInputModeChange = {},
            onHasCursorChange = { _, _ -> },
            onBoundaryHit = {},
            onColorSelected = {},
            onSelectionCanceled = {},
        )
        vm.activate(Offset(636f, 1400f), InputMode.TOUCHSCREEN)

        val bmp = screenshotRule.captureScreen("01_eyedropper_reticle") {
            val scheme = darkColorScheme(
                primary = VibePalette.Cream,
                onPrimary = VibePalette.Black,
                secondary = VibePalette.Orange,
                onSecondary = VibePalette.Black,
                background = VibePalette.Black,
                onBackground = VibePalette.Cream,
                surface = VibePalette.Black,
                onSurface = VibePalette.Cream,
                surfaceVariant = VibePalette.Black,
                onSurfaceVariant = VibePalette.Cream.copy(alpha = VibeAlpha.Muted),
                surfaceContainerHigh = VibePalette.Black,
                outline = VibePalette.Cream,
                outlineVariant = VibePalette.Cream,
            )
            VibeTheme {
                MaterialTheme(colorScheme = scheme) {
                    Box(Modifier.fillMaxSize().background(VibePalette.Black)) {
                        TouchscreenReticle(viewModel = vm)
                    }
                }
            }
        }
        assertEquals(1272, bmp.width)
        assertEquals(2800, bmp.height)
        screenshotRule.savePng(bmp, File(outDir, "01_eyedropper_reticle.png"))
        assertTrue(File(outDir, "01_eyedropper_reticle.png").length() > 1000L)
    }
}
