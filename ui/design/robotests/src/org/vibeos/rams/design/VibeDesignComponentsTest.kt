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
import androidx.compose.ui.unit.dp
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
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
