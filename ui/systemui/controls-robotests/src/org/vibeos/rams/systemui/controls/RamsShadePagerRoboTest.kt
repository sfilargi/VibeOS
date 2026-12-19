/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.LayoutDirection
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.systemui.notifications.ControlsSwipeTarget
import org.vibeos.rams.systemui.notifications.RamsControlsPaging
import org.vibeos.rams.systemui.notifications.RamsShadePagerLogic
import org.vibeos.rams.systemui.notifications.ShadePage
import org.vibeos.rams.systemui.notifications.ShadePagerThresholds
import org.vibeos.rams.systemui.notifications.ramsShadeHorizontalPager

/**
 * Host Robolectric verification of stock OxygenOS horizontal shade paging between Notifications
 * (`Overlays.NotificationsShade`) and Control center (`Overlays.QuickSettingsShade`), covering
 * both directions, stock thresholds (`1.6x` touchSlop, `30 dp` / `250 dp/s` fling, `90 dp` drag),
 * RTL mirroring, notification card exclusion, brightness slider priority, and edit-mode gating,
 * and the Control center's own pages in the same row (Notifications | page 1 | page 2).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class RamsShadePagerRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val fixedNow = LocalDateTime.of(2026, 12, 18, 9, 41)

    @Test
    fun stockThresholdsAndDirectionMathMatchOplusSwipeDetector() {
        val density = 3f
        val touchSlop = 24f // 8 dp at xxhdpi (3x)

        // Horizontal lock needs 1.6 * touchSlop (38.4 px) and |dx| > |dy|.
        assertFalse(RamsShadePagerLogic.isHorizontalLock(38f, 0f, touchSlop))
        assertTrue(RamsShadePagerLogic.isHorizontalLock(38.4f, 0f, touchSlop))
        assertFalse(RamsShadePagerLogic.isHorizontalLock(50f, 50f, touchSlop))

        // Vertical lock needs 1.0 * touchSlop and |dy| >= |dx|.
        assertFalse(RamsShadePagerLogic.isVerticalLock(0f, 23.9f, touchSlop))
        assertTrue(RamsShadePagerLogic.isVerticalLock(10f, 24f, touchSlop))
        assertTrue(RamsShadePagerLogic.isVerticalLock(24f, 24f, touchSlop))

        // Slow drag boundary: 90 dp (270 px at 3x).
        assertFalse(
            RamsShadePagerLogic.shouldSwitchPage(
                currentPage = ShadePage.Notifications,
                isRtl = false,
                displacementXPx = -89.9f * density,
                velocityXPxPerSec = 0f,
                density = density,
            ),
        )
        assertTrue(
            RamsShadePagerLogic.shouldSwitchPage(
                currentPage = ShadePage.Notifications,
                isRtl = false,
                displacementXPx = -90f * density,
                velocityXPxPerSec = 0f,
                density = density,
            ),
        )

        // Fling boundary: 30 dp displacement AND 250 dp/s velocity.
        assertFalse(
            RamsShadePagerLogic.shouldSwitchPage(
                currentPage = ShadePage.Controls,
                isRtl = false,
                displacementXPx = 29.9f * density,
                velocityXPxPerSec = 400f * density,
                density = density,
            ),
        )
        assertFalse(
            RamsShadePagerLogic.shouldSwitchPage(
                currentPage = ShadePage.Controls,
                isRtl = false,
                displacementXPx = 60f * density,
                velocityXPxPerSec = 249.9f * density,
                density = density,
            ),
        )
        assertTrue(
            RamsShadePagerLogic.shouldSwitchPage(
                currentPage = ShadePage.Controls,
                isRtl = false,
                displacementXPx = 30f * density,
                velocityXPxPerSec = 250f * density,
                density = density,
            ),
        )

        // Reversed velocity cancels even past 90 dp displacement.
        assertFalse(
            RamsShadePagerLogic.shouldSwitchPage(
                currentPage = ShadePage.Notifications,
                isRtl = false,
                displacementXPx = -120f * density,
                velocityXPxPerSec = 50f * density,
                density = density,
            ),
        )

        // RTL mirrors both directions.
        assertEquals(-1f, RamsShadePagerLogic.expectedSwipeSign(ShadePage.Notifications, isRtl = false))
        assertEquals(1f, RamsShadePagerLogic.expectedSwipeSign(ShadePage.Controls, isRtl = false))
        assertEquals(1f, RamsShadePagerLogic.expectedSwipeSign(ShadePage.Notifications, isRtl = true))
        assertEquals(-1f, RamsShadePagerLogic.expectedSwipeSign(ShadePage.Controls, isRtl = true))
        assertTrue(
            RamsShadePagerLogic.shouldSwitchPage(
                currentPage = ShadePage.Notifications,
                isRtl = true,
                displacementXPx = 90f * density,
                velocityXPxPerSec = 0f,
                density = density,
            ),
        )
        assertTrue(
            RamsShadePagerLogic.shouldSwitchPage(
                currentPage = ShadePage.Controls,
                isRtl = true,
                displacementXPx = -90f * density,
                velocityXPxPerSec = 0f,
                density = density,
            ),
        )

        // Empty-space hot zone excludes cards and footer pills when notifications exist.
        assertTrue(
            RamsShadePagerLogic.isInNotificationsEmptySpace(
                xPx = 600f,
                yPx = 1200f,
                widthPx = 1272f,
                heightPx = 2800f,
                hasNotifications = false,
                footerTopPx = 2476f,
            ),
        )
        assertFalse(
            RamsShadePagerLogic.isInNotificationsEmptySpace(
                xPx = 600f,
                yPx = 2600f,
                widthPx = 1272f,
                heightPx = 2800f,
                hasNotifications = false,
                footerTopPx = 2476f,
            ),
        )
        assertFalse(
            RamsShadePagerLogic.isInNotificationsEmptySpace(
                xPx = 600f,
                yPx = 800f,
                widthPx = 1272f,
                heightPx = 2800f,
                hasNotifications = true,
                cardAreaTopPx = 450f,
                cardAreaBottomPx = 1400f,
                footerTopPx = 2476f,
            ),
        )
        assertTrue(
            RamsShadePagerLogic.isInNotificationsEmptySpace(
                xPx = 600f,
                yPx = 1800f,
                widthPx = 1272f,
                heightPx = 2800f,
                hasNotifications = true,
                cardAreaTopPx = 450f,
                cardAreaBottomPx = 1400f,
                footerTopPx = 2476f,
            ),
        )
    }

    @Test
    fun notificationsEmptySpaceSwitchesToControlsOnDragAndFlingAndIgnoresBelowThresholdOrCardArea() {
        var switchCount = 0
        val density = 3f
        val cardTopPx = 450f
        val cardBottomPx = 1400f
        val footerTopPx = 2476f

        screenshotRule.composeRule.setContent {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("notif_pager_surface")
                    .ramsShadeHorizontalPager(
                        currentPage = ShadePage.Notifications,
                        canStartAt = { downPos, size ->
                            RamsShadePagerLogic.isInNotificationsEmptySpace(
                                xPx = downPos.x,
                                yPx = downPos.y,
                                widthPx = size.width.toFloat(),
                                heightPx = size.height.toFloat(),
                                hasNotifications = true,
                                cardAreaTopPx = cardTopPx,
                                cardAreaBottomPx = cardBottomPx,
                                footerTopPx = footerTopPx,
                            )
                        },
                        onSwitchPage = { switchCount++ },
                    ),
            )
        }

        val surface = screenshotRule.composeRule.onNodeWithTag("notif_pager_surface")

        // 1. Slow drag < 90 dp (60 dp over 600 ms = 100 dp/s < 250 dp/s) -> must NOT switch.
        surface.performTouchInput {
            swipe(
                start = Offset(900f, 1800f),
                end = Offset(900f - 60f * density, 1800f),
                durationMillis = 600L,
            )
        }
        assertEquals(0, switchCount)

        // 2. Short fast flick < 30 dp (20 dp over 40 ms) -> must NOT switch.
        surface.performTouchInput {
            swipe(
                start = Offset(900f, 1800f),
                end = Offset(900f - 20f * density, 1800f),
                durationMillis = 40L,
            )
        }
        assertEquals(0, switchCount)

        // 3. Wrong direction (swipe right on Notifications in LTR) -> must NOT switch.
        surface.performTouchInput {
            swipe(
                start = Offset(300f, 1800f),
                end = Offset(300f + 150f * density, 1800f),
                durationMillis = 150L,
            )
        }
        assertEquals(0, switchCount)

        // 4. Swipe starting inside notification card area (y = 800) -> must NOT switch.
        surface.performTouchInput {
            swipe(
                start = Offset(900f, 800f),
                end = Offset(900f - 140f * density, 800f),
                durationMillis = 120L,
            )
        }
        assertEquals(0, switchCount)

        // 5. Slow drag >= 90 dp (110 dp over 700 ms) in empty space -> switches to Controls.
        surface.performTouchInput {
            swipe(
                start = Offset(900f, 1800f),
                end = Offset(900f - 110f * density, 1800f),
                durationMillis = 700L,
            )
        }
        assertEquals(1, switchCount)

        // 6. Fast fling >= 30 dp & >= 250 dp/s (45 dp over 60 ms = 750 dp/s) -> switches to Controls.
        surface.performTouchInput {
            swipe(
                start = Offset(900f, 1800f),
                end = Offset(900f - 45f * density, 1800f),
                durationMillis = 60L,
            )
        }
        assertEquals(2, switchCount)
    }

    @Test
    fun controlsSheetSwipesRightToNotificationsWhileBrightnessSliderAndEditPageStayProtected() {
        var pageToNotifCount = 0
        var lastBrightness = 50
        val density = 3f

        screenshotRule.composeRule.setContent {
            RamsControlsSheetFrame(
                progress = 1f,
                state = RamsControlsState(
                    batteryPercent = 82,
                    brightnessPercent = 50,
                    wifiEnabled = true,
                    wifiSsid = "Home-5G",
                    connection = ControlsConnection.Wifi,
                ),
                actions = RamsControlsActions(
                    onBrightnessChange = { lastBrightness = it },
                ),
                nowOverride = fixedNow,
                onPageToNotifications = { pageToNotifCount++ },
            )
        }

        val sheet = screenshotRule.composeRule.onNodeWithTag("rams_controls_sheet")

        // 1. Horizontal drag on the Brightness slider must adjust brightness and NEVER page away.
        screenshotRule.composeRule.onNodeWithTag("rams_controls_brightness").performTouchInput {
            swipe(
                start = Offset(width * 0.25f, height * 0.5f),
                end = Offset(width * 0.85f, height * 0.5f),
                durationMillis = 200L,
            )
        }
        assertTrue("Expected brightness slider to change value (was $lastBrightness)", lastBrightness > 60)
        assertEquals(0, pageToNotifCount)

        // 2. Slow drag right < 90 dp (60 dp over 600 ms) in empty lower shade space -> must NOT switch.
        sheet.performTouchInput {
            swipe(
                start = Offset(250f, 2200f),
                end = Offset(250f + 60f * density, 2200f),
                durationMillis = 600L,
            )
        }
        assertEquals(0, pageToNotifCount)

        // 3. Slow drag right >= 90 dp (110 dp over 700 ms) in empty lower shade space -> switches!
        sheet.performTouchInput {
            swipe(
                start = Offset(250f, 2200f),
                end = Offset(250f + 110f * density, 2200f),
                durationMillis = 700L,
            )
        }
        assertEquals(1, pageToNotifCount)

        // 4. Fast fling right >= 30 dp & >= 250 dp/s (45 dp over 60 ms) -> switches!
        sheet.performTouchInput {
            swipe(
                start = Offset(250f, 2200f),
                end = Offset(250f + 45f * density, 2200f),
                durationMillis = 60L,
            )
        }
        assertEquals(2, pageToNotifCount)
    }

    @Test
    fun controlsPagingTargetsChainNotificationsPage1AndPage2() {
        fun target(page: Int, sign: Float, rtl: Boolean = false, toNotifications: Boolean = true) =
            RamsControlsPaging.target(page, pageCount = 2, swipeSign = sign, isRtl = rtl, canPageToNotifications = toNotifications)

        // LTR: right (+1) goes back toward Notifications, left (-1) goes to the next page.
        assertEquals(ControlsSwipeTarget.Notifications, target(0, 1f))
        assertEquals(ControlsSwipeTarget.NextPage, target(0, -1f))
        assertEquals(ControlsSwipeTarget.PreviousPage, target(1, 1f))
        assertNull(target(1, -1f))
        // Without a Notifications shade to page to, page 1's back swipe leads nowhere.
        assertNull(target(0, 1f, toNotifications = false))
        // RTL mirrors both directions.
        assertEquals(ControlsSwipeTarget.Notifications, target(0, -1f, rtl = true))
        assertEquals(ControlsSwipeTarget.NextPage, target(0, 1f, rtl = true))
        assertEquals(ControlsSwipeTarget.PreviousPage, target(1, -1f, rtl = true))
        assertNull(target(1, 1f, rtl = true))
    }

    @Test
    fun controlsSheetSwipesLeftAndRightBetweenItsPagesAndBackToNotifications() {
        var pageToNotifCount = 0
        val density = 3f

        screenshotRule.composeRule.setContent {
            RamsControlsSheetFrame(
                progress = 1f,
                state = RamsControlsState(
                    batteryPercent = 82,
                    brightnessPercent = 50,
                    wifiEnabled = true,
                    wifiSsid = "Home-5G",
                    connection = ControlsConnection.Wifi,
                ),
                actions = RamsControlsActions(),
                nowOverride = fixedNow,
                onPageToNotifications = { pageToNotifCount++ },
            )
        }
        val rule = screenshotRule.composeRule
        val sheet = rule.onNodeWithTag("rams_controls_sheet")
        fun swipeBy(dp: Float) = sheet.performTouchInput {
            swipe(start = Offset(700f, 2200f), end = Offset(700f + dp * density, 2200f), durationMillis = 700L)
        }

        // Page 1: a short left drag (60 dp < 90 dp) stays.
        swipeBy(-60f)
        rule.waitForIdle()
        rule.onNodeWithTag("rams_controls_auto_brightness").assertDoesNotExist()

        // Page 1 -> page 2 with a left drag past 90 dp.
        swipeBy(-110f)
        rule.waitForIdle()
        rule.onNodeWithTag("rams_controls_auto_brightness").assertIsDisplayed()
        rule.onNodeWithTag("rams_controls_media").assertIsDisplayed()

        // Page 2 is the last page: a further left swipe changes nothing.
        swipeBy(-110f)
        rule.waitForIdle()
        rule.onNodeWithTag("rams_controls_auto_brightness").assertIsDisplayed()
        assertEquals(0, pageToNotifCount)

        // Page 2 -> page 1 with a right drag; it does not skip to Notifications.
        swipeBy(110f)
        rule.waitForIdle()
        rule.onNodeWithTag("rams_controls_auto_brightness").assertDoesNotExist()
        assertEquals(0, pageToNotifCount)

        // Page 1 -> Notifications with a right drag, as before.
        swipeBy(110f)
        rule.waitForIdle()
        assertEquals(1, pageToNotifCount)
    }

    @Test
    fun controlsEditSubPageDisablesHorizontalPaging() {
        var pageToNotifCount = 0
        val density = 3f

        screenshotRule.composeRule.setContent {
            RamsControlsSheetFrame(
                progress = 1f,
                state = RamsControlsState(batteryPercent = 82),
                actions = RamsControlsActions(),
                initialPage = VibePanelPage.Edit,
                nowOverride = fixedNow,
                onPageToNotifications = { pageToNotifCount++ },
            )
        }

        screenshotRule.composeRule.onNodeWithTag("rams_controls_sheet").performTouchInput {
            swipe(
                start = Offset(250f, 1800f),
                end = Offset(250f + 140f * density, 1800f),
                durationMillis = 120L,
            )
        }
        assertEquals(0, pageToNotifCount)
    }

    @Test
    fun rtlNotificationsSwipesRightToControls() {
        var notifToControls = 0
        val density = 3f

        screenshotRule.composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("rtl_notif_surface")
                        .ramsShadeHorizontalPager(
                            currentPage = ShadePage.Notifications,
                            thresholds = ShadePagerThresholds.StockOxygenOs,
                            onSwitchPage = { notifToControls++ },
                        ),
                )
            }
        }

        val notifSurface = screenshotRule.composeRule.onNodeWithTag("rtl_notif_surface")
        // In RTL, Notifications is on the right: swipe left must NOT switch; swipe right MUST switch.
        notifSurface.performTouchInput {
            swipe(
                start = Offset(900f, 1500f),
                end = Offset(900f - 140f * density, 1500f),
                durationMillis = 120L,
            )
        }
        assertEquals(0, notifToControls)

        notifSurface.performTouchInput {
            swipe(
                start = Offset(250f, 1500f),
                end = Offset(250f + 140f * density, 1500f),
                durationMillis = 120L,
            )
        }
        assertEquals(1, notifToControls)
    }

    @Test
    fun rtlControlsPagesAreMirroredAndSwipeLeftFromPage1ToNotifications() {
        var controlsToNotif = 0
        val density = 3f

        screenshotRule.composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                RamsControlsSheetFrame(
                    progress = 1f,
                    state = RamsControlsState(batteryPercent = 82),
                    actions = RamsControlsActions(),
                    nowOverride = fixedNow,
                    onPageToNotifications = { controlsToNotif++ },
                )
            }
        }

        val rule = screenshotRule.composeRule
        val sheet = rule.onNodeWithTag("rams_controls_sheet")
        fun swipeRight() = sheet.performTouchInput {
            swipe(start = Offset(250f, 2200f), end = Offset(250f + 140f * density, 2200f), durationMillis = 120L)
        }
        fun swipeLeft() = sheet.performTouchInput {
            swipe(start = Offset(900f, 2200f), end = Offset(900f - 140f * density, 2200f), durationMillis = 120L)
        }
        // In RTL the row is mirrored: page 2 | page 1 | Notifications. Swiping right on page 1
        // goes to page 2, never to Notifications.
        swipeRight()
        rule.waitForIdle()
        assertEquals(0, controlsToNotif)
        rule.onNodeWithTag("rams_controls_auto_brightness").assertIsDisplayed()

        // Swiping left on page 2 comes back to page 1, not to Notifications.
        swipeLeft()
        rule.waitForIdle()
        assertEquals(0, controlsToNotif)
        rule.onNodeWithTag("rams_controls_auto_brightness").assertDoesNotExist()

        // Swiping left on page 1 goes to Notifications.
        swipeLeft()
        rule.waitForIdle()
        assertEquals(1, controlsToNotif)
    }
}
