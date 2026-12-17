/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.launcher.places.PlaceAppRowModel
import org.vibeos.launcher.places.PlaceDetailScreen
import org.vibeos.launcher.places.PlacePageUiState
import org.vibeos.rams.design.Glyph
import org.vibeos.rams.design.Place
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.STORYBOOK_DAY

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class PlaceDetailScreenTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun slowSubSlopDragScrollsPlaceDetailList() {
        val rows = (1..25).map { i ->
            PlaceAppRowModel(
                name = "Tool ${i.toString().padStart(2, '0')}",
                glyph = Glyph.Monogram,
                subtitle = "Ready",
            )
        }
        val state = PlacePageUiState(place = Place.Tools, rows = rows)

        val rule = screenshotRule.composeRule
        rule.setContent {
            PlaceDetailScreen(
                state = state,
                timeText = "20:06",
                dayOfMonth = STORYBOOK_DAY,
                onLaunchApp = { _, _ -> },
                onOpenControls = {},
                onToggleTorch = {},
                onClose = {},
            )
        }
        rule.waitForIdle()

        val initialY = rule.onNodeWithText("Tool 01").fetchSemanticsNode().positionInRoot.y

        // Slow upward drag made of 2 px sub-slop steps over 300 px must scroll the list.
        rule.onRoot().performTouchInput {
            val x = centerX
            var y = 1800f
            down(Offset(x, y))
            repeat(150) {
                y -= 2f
                advanceEventTime(16L)
                moveTo(Offset(x, y))
            }
            up()
        }
        rule.waitForIdle()

        val afterScrollY = rule.onNodeWithText("Tool 01").fetchSemanticsNode().positionInRoot.y
        assertTrue(
            "Slow 2 px step drag must scroll PlaceDetailScreen (initialY=$initialY, afterY=$afterScrollY)",
            initialY - afterScrollY > 100f,
        )
    }

    @Test
    fun tappingEmptyAreaOfPlaceDetailDoesNotInvokeHomeHandlers() {
        val state = PlacePageUiState(
            place = Place.Communication,
            rows = listOf(PlaceAppRowModel("Phone", Glyph.Phone, "No missed calls")),
        )
        var homeClicks = 0
        var homeLongClicks = 0

        val rule = screenshotRule.composeRule
        rule.setContent {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .combinedClickable(
                            onClick = { homeClicks++ },
                            onLongClick = { homeLongClicks++ },
                        ),
                )
                PlaceDetailScreen(
                    state = state,
                    timeText = "20:06",
                    dayOfMonth = STORYBOOK_DAY,
                    onLaunchApp = { _, _ -> },
                    onOpenControls = {},
                    onToggleTorch = {},
                    onClose = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onRoot().performTouchInput {
            click(Offset(centerX, 2200f))
        }
        rule.waitForIdle()
        rule.onRoot().performTouchInput {
            longClick(Offset(centerX, 2200f))
        }
        rule.waitForIdle()

        assertEquals(0, homeClicks)
        assertEquals(0, homeLongClicks)
    }
}
