/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.vibeos.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.Paragraph
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeightPx
import com.vibeos.ui.theme.vibeTextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibeDesignComponentsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun outlineWidthSnapsLikeCssBorder() {
        // CSS Values 4 "snap as a border width": whole device px kept, (0,1) -> 1, >1 floored.
        org.junit.Assert.assertEquals(4f, snapBorderWidth(4.5f), 0f) // 1.5 dp at 3x
        org.junit.Assert.assertEquals(3f, snapBorderWidth(3f), 0f)
        org.junit.Assert.assertEquals(1f, snapBorderWidth(0.5f), 0f)
        org.junit.Assert.assertEquals(0f, snapBorderWidth(0f), 0f)
    }

    @Test
    fun cssBorderInsetAndNormalLineHeightMatchBlinkAt3x() {
        // Blink SimpleFontData::PlatformInit (lroundf(ascent) + lroundf(descent)) for Inter 4.1 at 3x.
        assertEquals(40f, interNormalLineHeightPx(11f * 3f), 0f)
        assertEquals(44f, interNormalLineHeightPx(12f * 3f), 0f)
        assertEquals(47f, interNormalLineHeightPx(13f * 3f), 0f)
        assertEquals(51f, interNormalLineHeightPx(14f * 3f), 0f)
        assertEquals(55f, interNormalLineHeightPx(15f * 3f), 0f)
        assertEquals(59f, interNormalLineHeightPx(16f * 3f), 0f)
        assertEquals(61f, interNormalLineHeightPx(17f * 3f), 0f)
        assertEquals(95f, interNormalLineHeightPx(26f * 3f), 0f)

        var insetPx = 0f
        var labelHeightPx = 0
        var rowValueHeightPx = 0
        composeRule.setContent {
            VibeTheme {
                val density = LocalDensity.current
                insetPx = with(density) { cssBorderInset().toPx() }
                Column {
                    VibeText(
                        text = "About 1 d 4 hr left",
                        style = VibeTheme.type.label,
                        modifier = Modifier.onGloballyPositioned { labelHeightPx = it.size.height },
                    )
                    RowValue(
                        text = "09:41",
                        modifier = Modifier.onGloballyPositioned { rowValueHeightPx = it.size.height },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(4f, insetPx, 0.01f)
        assertEquals(59, labelHeightPx)
        assertEquals(55, rowValueHeightPx)
    }

    @Test
    fun vibeTextStyleUsesSubpixelLinearAdvancesMatchingBlink() {
        val sample = "Wi-Fi, mobile, data saver, hotspot"
        assertEquals(TextMotion.Animated, vibeTextStyle(14.sp).textMotion)
        var lastRight14 = 0f
        var lastRight19 = 0f
        composeRule.setContent {
            VibeTheme {
                val density = LocalDensity.current
                val resolver = LocalFontFamilyResolver.current
                val p14 = Paragraph(
                    text = sample,
                    style = vibeTextStyle(14.sp, FontWeight.Light),
                    constraints = Constraints(),
                    density = density,
                    fontFamilyResolver = resolver,
                )
                val p19 = Paragraph(
                    text = sample,
                    style = vibeTextStyle(19.sp, FontWeight.Light),
                    constraints = Constraints(),
                    density = density,
                    fontFamilyResolver = resolver,
                )
                lastRight14 = p14.getBoundingBox(sample.lastIndex).right
                lastRight19 = p19.getBoundingBox(sample.lastIndex).right
            }
        }
        composeRule.waitForIdle()
        // Chromium Blink linear subpixel advances at 3x: 651.30 px (14sp), 883.89 px (19sp).
        // Under TextMotion.Static integer rounding these drift to 654.73 px (+3.44) and 881.21 px (-2.68).
        assertEquals(651.30f, lastRight14, 0.15f)
        assertEquals(883.89f, lastRight19, 0.15f)
    }

    @Test
    fun screenHeaderAndSwitchRowAndButtonsWorkInVibeTheme() {
        var backed = false
        var saved = false
        var chipClicked = false
        composeRule.setContent {
            VibeTheme {
                var wifiOn by remember { mutableStateOf(false) }
                ListScreen(
                    header = {
                        ScreenHeader(
                            title = "Network",
                            nav = HeaderNav.back(onClick = { backed = true }),
                        )
                    },
                ) {
                    SectionLabel("Connectivity")
                    SwitchRow(
                        title = "Wi-Fi",
                        subtitle = "Home",
                        checked = wifiOn,
                        onCheckedChange = { wifiOn = it },
                        leading = { IconBadge(VibeIcons.Wifi) },
                    )
                    PillButton("Save", onClick = { saved = true }, filled = true)
                    Chip("5 GHz", onClick = { chipClicked = true }, selected = true)
                }
            }
        }

        composeRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(backed)

        val sw = composeRule.onNodeWithContentDescription("Wi-Fi")
        sw.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        sw.assertIsOff()
        sw.performClick()
        sw.assertIsOn()

        composeRule.onNodeWithText("Save").performClick()
        assertTrue(saved)

        composeRule.onNodeWithText("5 GHz").performClick()
        assertTrue(chipClicked)
    }

    @Test
    fun segmentedTabsAndLevelSliderAndKeyboardAndFieldsWork() {
        var selectedTab = 0
        var volume = 40
        var typedState: KeyboardState? = null
        composeRule.setContent {
            VibeTheme {
                var tab by remember { mutableIntStateOf(0) }
                var level by remember { mutableIntStateOf(40) }
                val kb = rememberKeyboardState()
                typedState = kb
                val fieldState = rememberTextFieldState()
                Column {
                    BottomBar {
                        SegmentedTabs(
                            items = listOf("Alarms", "World", "Timer"),
                            selectedIndex = tab,
                            onSelect = {
                                tab = it
                                selectedTab = it
                            },
                        )
                    }
                    LevelSlider(
                        value = level,
                        onValueChange = {
                            level = it
                            volume = it
                        },
                        contentDescription = "Media volume",
                    )
                    UnderlineTextField(
                        state = fieldState,
                        placeholder = "Search",
                        height = 48.dp,
                    )
                    VibeKeyboard(kb)
                }
            }
        }

        val worldTab = composeRule.onNodeWithText("World")
        worldTab.performClick()
        worldTab.assertIsSelected()
        assertEquals(1, selectedTab)

        val slider = composeRule.onNodeWithContentDescription("Media volume")
        slider.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(40f, 0f..100f, steps = 0),
            ),
        )
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(80f) }
        assertEquals(80, volume)

        composeRule.onNodeWithContentDescription("a").performClick()
        composeRule.onNodeWithContentDescription("b").performClick()
        assertEquals("ab", typedState?.text)
    }
}
