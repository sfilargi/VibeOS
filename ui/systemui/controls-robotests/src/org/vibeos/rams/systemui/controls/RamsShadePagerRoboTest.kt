/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.LayoutDirection
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.rememberDrawerState
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Host Robolectric verification of Compose [androidx.compose.foundation.pager.HorizontalPager]
 * paging inside the Control center, covering:
 *  - finger-following horizontal drags and fling settling between Control center pages 0 and 1,
 *  - standard Compose nested-scroll handoff at the page-0 start edge (matching AOSP
 *    `SceneTransitionLayout` `Swipe.End -> ReplaceByOverlay(Overlays.NotificationsShade)`),
 *  - horizontal drag protection for both Brightness (page 0) and Media (page 1) sliders,
 *  - vertical shade dismissal,
 *  - RTL mirroring, and
 *  - sub-page (`Edit` / `Internet` / `Bluetooth`) paging suppression.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class RamsShadePagerRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val fixedNow = LocalDateTime.of(2026, 12, 18, 9, 41)

    @Test
    fun controlsHorizontalPagerSwipesBetweenPagesAndHandsOffStartEdgeViaNestedScroll() {
        var unconsumedNestedX = 0f
        var canPageToNotif = true
        var lastBrightness = 50
        var lastMedia = 40

        val parentConnection = object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput) {
                    unconsumedNestedX += available.x
                }
                return Offset.Zero
            }
        }

        screenshotRule.composeRule.setContent {
            Box(Modifier.fillMaxSize().nestedScroll(parentConnection)) {
                RamsControlsSheetFrame(
                    progress = 1f,
                    state = RamsControlsState(
                        batteryPercent = 82,
                        brightnessPercent = lastBrightness,
                        mediaPercent = lastMedia,
                        wifiEnabled = true,
                        wifiSsid = "Home-5G",
                        connection = ControlsConnection.Wifi,
                    ),
                    actions = RamsControlsActions(
                        onBrightnessChange = { lastBrightness = it },
                        onMediaVolumeChange = { lastMedia = it },
                    ),
                    nowOverride = fixedNow,
                    onCanPageToNotificationsChanged = { canPageToNotif = it },
                )
            }
        }

        val rule = screenshotRule.composeRule
        val pager = rule.onNodeWithTag("rams_controls_pager")

        // Page 0 starts visible and allows outer Notifications handoff.
        rule.onNodeWithTag("rams_controls_tile_torch").assertIsDisplayed()
        assertTrue(canPageToNotif)

        // 1. Horizontal drag on Brightness slider updates brightness without paging or nested scroll.
        rule.onNodeWithTag("rams_controls_brightness").performTouchInput {
            swipe(
                start = Offset(width * 0.25f, height * 0.5f),
                end = Offset(width * 0.85f, height * 0.5f),
                durationMillis = 200L,
            )
        }
        rule.waitForIdle()
        assertTrue("Expected brightness slider to change (was $lastBrightness)", lastBrightness > 60)
        assertEquals(0f, unconsumedNestedX, 0.01f)
        rule.onNodeWithTag("rams_controls_tile_torch").assertIsDisplayed()

        // 2. Swiping right on page 0 hands unconsumed positive delta to parent NestedScrollConnection.
        pager.performTouchInput {
            swipe(
                start = Offset(250f, 1800f),
                end = Offset(950f, 1800f),
                durationMillis = 200L,
            )
        }
        rule.waitForIdle()
        assertTrue("Expected positive unconsumed nested scroll x (was $unconsumedNestedX)", unconsumedNestedX > 200f)

        // 3. Swiping left on page 0 pages smoothly to page 1 (Auto-brightness + Media slider).
        unconsumedNestedX = 0f
        pager.performTouchInput {
            swipe(
                start = Offset(950f, 1800f),
                end = Offset(200f, 1800f),
                durationMillis = 200L,
            )
        }
        rule.waitForIdle()
        rule.onNodeWithTag("rams_controls_auto_brightness").assertIsDisplayed()
        rule.onNodeWithTag("rams_controls_media").assertIsDisplayed()

        // 4. Horizontal drag on Media slider (page 1) updates media volume and stays on page 1.
        rule.onNodeWithTag("rams_controls_media").performTouchInput {
            swipe(
                start = Offset(width * 0.25f, height * 0.5f),
                end = Offset(width * 0.85f, height * 0.5f),
                durationMillis = 200L,
            )
        }
        rule.waitForIdle()
        assertTrue("Expected media slider to change (was $lastMedia)", lastMedia > 60)
        rule.onNodeWithTag("rams_controls_auto_brightness").assertIsDisplayed()

        // 5. Swiping right on page 1 returns to page 0.
        pager.performTouchInput {
            swipe(
                start = Offset(200f, 1800f),
                end = Offset(950f, 1800f),
                durationMillis = 200L,
            )
        }
        rule.waitForIdle()
        rule.onNodeWithTag("rams_controls_tile_torch").assertIsDisplayed()

        // 6. Entering Edit mode suppresses Notifications handoff until Done returns to Expanded.
        rule.onNodeWithContentDescription("Edit tiles").performClick()
        rule.waitForIdle()
        assertFalse(canPageToNotif)
        rule.onNodeWithText("Done").performClick()
        rule.waitForIdle()
        assertTrue(canPageToNotif)
    }

    @Test
    fun controlsHorizontalPagerMirrorsInRtl() {
        var unconsumedNestedX = 0f
        val parentConnection = object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput) {
                    unconsumedNestedX += available.x
                }
                return Offset.Zero
            }
        }

        screenshotRule.composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(Modifier.fillMaxSize().nestedScroll(parentConnection)) {
                    RamsControlsSheetFrame(
                        progress = 1f,
                        state = RamsControlsState(batteryPercent = 82, brightnessPercent = 50),
                        actions = RamsControlsActions(),
                        nowOverride = fixedNow,
                    )
                }
            }
        }

        val rule = screenshotRule.composeRule
        val pager = rule.onNodeWithTag("rams_controls_pager")

        // In RTL, page 0's start edge is on the right: swiping left hands off negative delta.
        pager.performTouchInput {
            swipe(
                start = Offset(950f, 1800f),
                end = Offset(250f, 1800f),
                durationMillis = 200L,
            )
        }
        rule.waitForIdle()
        assertTrue("Expected negative unconsumed nested scroll x in RTL (was $unconsumedNestedX)", unconsumedNestedX < -200f)

        // In RTL, swiping right advances from page 0 to page 1.
        pager.performTouchInput {
            swipe(
                start = Offset(200f, 1800f),
                end = Offset(950f, 1800f),
                durationMillis = 200L,
            )
        }
        rule.waitForIdle()
        rule.onNodeWithTag("rams_controls_auto_brightness").assertIsDisplayed()
    }

    @Test
    fun verticalSwipeUpDismissesControlsSheetWithHorizontalPagerActive() {
        var drawerRef: DrawerState? = null
        var closed = false

        screenshotRule.composeRule.setContent {
            val drawer = rememberDrawerState()
            drawerRef = drawer
            RamsControlsSheet(
                drawer = drawer,
                state = RamsControlsState(),
                actions = RamsControlsActions(onClose = { closed = true }),
                fullScreen = false,
                initialPage = VibePanelPage.Expanded,
            )
        }

        val rule = screenshotRule.composeRule
        rule.runOnIdle { drawerRef!!.jumpTo(1f) }
        rule.waitForIdle()
        rule.onNodeWithTag("rams_controls_tile_torch").assertIsDisplayed()

        rule.onNodeWithTag("rams_controls_sheet").performTouchInput {
            swipeUp(startY = bottom * 0.85f, endY = top + 80f, durationMillis = 150L)
        }
        rule.mainClock.advanceTimeBy(300L)
        rule.waitForIdle()
        assertEquals(0f, drawerRef!!.progress, 0.01f)
    }
}
