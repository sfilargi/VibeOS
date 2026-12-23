/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.vibepass.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.screenshot.VibeScreenshotRule

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibePassScreenshotTest {

    @get:Rule
    val screenshotRule = VibeScreenshotRule()

    private fun request(state: RequestUi, pin: String = ""): @Composable () -> Unit = {
        VibeTheme { SecurityKeyRequestScreen(state, Fixtures.request, TextFieldState(pin)) }
    }

    @Test
    fun captureScreensAtMacanResolution() {
        val captures = listOf<Pair<String, @Composable () -> Unit>>(
            "vibepass-settings" to { VibeTheme { VibePassSettingsScreen(Fixtures.settings, NfcState.ON) } },
            "vibepass-settings-nfc-off" to { VibeTheme { VibePassSettingsScreen(Fixtures.settings, NfcState.OFF) } },
            "vibepass-request-tap" to request(Fixtures.waiting),
            "vibepass-request-pin" to request(Fixtures.pin, pin = "1234"),
            "vibepass-request-accounts" to request(Fixtures.accounts),
            "vibepass-request-nfc-off" to request(Fixtures.nfcOff),
            "vibepass-request-error" to request(Fixtures.error),
        )
        for ((name, content) in captures) {
            val bmp = screenshotRule.captureV5Screen(name = name) { content() }
            assertEquals(VibeScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(VibeScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }
}
