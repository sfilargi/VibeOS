// SPDX-License-Identifier: Apache-2.0
package org.vibeos.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.screenshot.VibeScreenshotRule

/** Settings › Sound › Sound theme (SoundThemes.kt, owner decision 2026-12-24). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class SoundThemeSettingsRoboTest {

    @get:Rule
    val screenshotRule = VibeScreenshotRule()

    @Test
    fun soundScreenShowsTheThemeAndOpensItsPicker() {
        var opened = 0
        screenshotRule.composeRule.setContent {
            VibeTheme {
                SetSoundScreen(
                    state = SoundState(soundThemeName = "Calm"),
                    dndOn = false,
                    onOpenSoundTheme = { opened++ },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Sound theme").performScrollTo().assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Calm").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Sound theme").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun pickerListsTheFourThemesWithTheirSoundsAndSelectsOne() {
        val picked = mutableListOf<SoundTheme>()
        screenshotRule.composeRule.setContent {
            VibeTheme {
                SetSoundThemeScreen(currentTheme = "Galaxy", onSelect = { picked += it })
            }
        }
        for (theme in SoundThemes.ALL) {
            screenshotRule.composeRule.onNodeWithText(theme.name).assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText(theme.summary).assertIsDisplayed()
        }
        screenshotRule.composeRule.onNodeWithText("Retro").performClick()
        assertEquals(listOf(SoundThemes.RETRO), picked)
    }
}
