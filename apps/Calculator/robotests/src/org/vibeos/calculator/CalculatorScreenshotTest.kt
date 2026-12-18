/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calculator

import androidx.compose.runtime.Composable
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class CalculatorScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private fun enter(input: String): CalculatorState {
        var s = CalculatorState()
        for (ch in input) {
            if (ch == ' ') continue
            s = CalculatorEngine.press(s, ch.toString())
        }
        return s
    }

    @Test
    fun captureV5MockupScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()

        if (filter == null || "Calculator" in filter) {
            val state = enter("12×(3+4)")
            val bmp = screenshotRule.captureV5Screen(name = "Calculator", outputDir = outDir) {
                VibeTheme {
                    CalculatorScreen(state = state)
                }
            }
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }

    @Test
    fun captureNativeV5StatesAtMacanResolution() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val captures = listOf<Pair<String, @Composable () -> Unit>>(
            "calculator-empty" to {
                VibeTheme { CalculatorScreen(state = CalculatorState()) }
            },
            "calculator-result" to {
                VibeTheme { CalculatorScreen(state = enter("12×(3+4)=")) }
            },
            "calculator-error" to {
                VibeTheme { CalculatorScreen(state = enter("2485.60÷0=")) }
            },
        )
        for ((name, content) in captures) {
            val bmp = screenshotRule.captureV5Screen(name = name) { content() }
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }
}
