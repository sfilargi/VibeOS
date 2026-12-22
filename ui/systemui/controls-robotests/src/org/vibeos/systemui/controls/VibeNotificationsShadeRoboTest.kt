/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.controls

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.vibeos.ui.icons.VibeIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.screenshot.DisplayProfile
import org.vibeos.screenshot.VibeScreenshotRule
import org.vibeos.systemui.notifications.VibeConversationMessage
import org.vibeos.systemui.notifications.VibeGroupedChild
import org.vibeos.systemui.notifications.VibeNotificationsShadeTags
import org.vibeos.systemui.notifications.VibeNotificationsStyle
import org.vibeos.systemui.notifications.VibeShadeNotificationItem
import org.vibeos.systemui.notifications.VibeThemedNotificationShade

/**
 * Host Robolectric Native Graphics (RNG) verification for the VibeOS v5 themed Notifications Shade
 * (Dual Shade left half): media card, conversation notification with inline actions, grouped
 * notification with child count, standard snoozeable card, pure `#000000` canvas, `#F4ECDB`
 * outlined 24 dp cards, and floating opaque haloed `"Manage"` and `"Clear all"` pills.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibeNotificationsShadeRoboTest {

    @get:Rule
    val screenshotRule = VibeScreenshotRule()

    private fun sampleItems(): List<VibeShadeNotificationItem> = listOf(
        VibeShadeNotificationItem.Conversation(
            id = "conv-mom",
            icon = VibeIcons.Message,
            appName = "Messages",
            time = "9:02 AM",
            fresh = true,
            senderInitial = "M",
            conversationTitle = "Mom",
            messages = listOf(
                VibeConversationMessage("Mom", "Bring the blue dish if you can"),
                VibeConversationMessage("Mom", "Dinner is at 7"),
            ),
            actions = listOf("Reply", "Mark as read"),
        ),
        VibeShadeNotificationItem.Group(
            id = "group-mail",
            icon = VibeIcons.Mail,
            appName = "Mail",
            time = "1:58 PM",
            fresh = true,
            children = listOf(
                VibeGroupedChild("Priya", "Lunch photos from the café", "1:58 PM"),
                VibeGroupedChild("Ben", "Files for Monday are ready", "1:12 PM"),
                VibeGroupedChild("Studio", "Invoice #412 confirmed", "11:40 AM"),
            ),
            expanded = true,
        ),
        VibeShadeNotificationItem.Standard(
            id = "std-calendar",
            icon = VibeIcons.Calendar,
            source = "Calendar · Soon",
            fresh = false,
            title = "Design review",
            body = "3:30 – 4:30 PM · Studio, 2nd floor",
            actions = listOf("Snooze"),
            snoozeable = true,
        ),
        VibeShadeNotificationItem.Standard(
            id = "std-alarm",
            icon = VibeIcons.AlarmClock,
            source = "Clock · Tomorrow",
            fresh = false,
            title = "Alarm tomorrow",
            body = "Wake up · 6:30 AM",
            snoozeable = true,
        ),
    )

    @Test
    fun themedShadeRendersGroupConversationMediaAndOpaqueFloatingPills() {
        var manageClicks = 0
        var clearAllClicks = 0
        var playToggles = 0

        screenshotRule.composeRule.mainClock.autoAdvance = false
        val bmp = screenshotRule.captureScreen("notifications-shade-v5-full") {
            VibeThemedNotificationShade(
                timeText = "9:41",
                dateText = "Fri, Dec 18",
                batteryPercent = 82,
                wifiConnected = true,
                media = VibePanelMedia(
                    title = "Rain on leaves",
                    subtitle = "Sleep sounds · Studio Buds",
                    playing = true,
                ),
                items = sampleItems(),
                onToggleMediaPlay = { playToggles++ },
                onManage = { manageClicks++ },
                onClearAll = { clearAllClicks++ },
            )
        }
        try {
            assertEquals(DisplayProfile.REFERENCE_PHONE.widthPx, bmp.width)
            assertEquals(DisplayProfile.REFERENCE_PHONE.heightPx, bmp.height)
            assertEquals("Shade canvas must be pure black", AndroidColor.BLACK, bmp.getPixel(16, 16))

            // Verify key sections are displayed: Media, Conversation, Group, Standard, Floating pills.
            screenshotRule.composeRule.onNodeWithTag(VibeNotificationsShadeTags.HEADER).assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithTag(VibeNotificationsShadeTags.MEDIA_CARD).assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Rain on leaves").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Bring the blue dish if you can").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Reply").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Priya").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Ben").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Design review").assertIsDisplayed()

            val manageBounds = screenshotRule.composeRule
                .onNodeWithTag(VibeNotificationsShadeTags.MANAGE_BUTTON)
                .fetchSemanticsNode().boundsInRoot
            val clearBounds = screenshotRule.composeRule
                .onNodeWithTag(VibeNotificationsShadeTags.CLEAR_ALL_BUTTON)
                .fetchSemanticsNode().boundsInRoot

            // Interior of outlined Manage pill is opaque black; filled Clear all pill is opaque cream.
            val managePixel = bmp.getPixel(
                ((manageBounds.left + manageBounds.right) / 2f).toInt(),
                (manageBounds.top + 18f).toInt(),
            )
            val clearPixel = bmp.getPixel(
                ((clearBounds.left + clearBounds.right) / 2f).toInt(),
                (clearBounds.top + 18f).toInt(),
            )
            assertEquals("Manage pill interior must be opaque black", AndroidColor.BLACK, managePixel)
            assertEquals("Clear all pill interior must be opaque cream", 0xFFF4ECDB.toInt(), clearPixel)

            // Verify card outline snapping matches CSS Values 4 (4 px at 480 dpi / DPR 3)
            // and header/stack top padding reflects DECISION-3=A (NSSL owns section headers).
            assertEquals(4, VibeNotificationsStyle.snappedOutlinePx(density = 3f))
            assertEquals(124f, VibeNotificationsStyle.FLOATING_HEADER_HEIGHT_DP)
            assertEquals(136f, VibeNotificationsStyle.STACK_TOP_PADDING_DP)
            screenshotRule.composeRule.onNodeWithText("Notifications").assertIsDisplayed()

            // Verify actions fire cleanly.
            screenshotRule.composeRule.onNodeWithTag(VibeNotificationsShadeTags.MANAGE_BUTTON).performClick()
            screenshotRule.composeRule.onNodeWithTag(VibeNotificationsShadeTags.CLEAR_ALL_BUTTON).performClick()
            assertEquals(1, manageClicks)
            assertEquals(1, clearAllClicks)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun themedShadeScrollsCardsBeneathOpaqueHeaderAndBottomPills() {
        screenshotRule.composeRule.mainClock.autoAdvance = false
        val bmpScrolled = screenshotRule.captureScreen("notifications-shade-v5-scrolled") {
            VibeThemedNotificationShade(
                timeText = "9:41",
                dateText = "Fri, Dec 18",
                batteryPercent = 82,
                wifiConnected = true,
                media = VibePanelMedia(
                    title = "Rain on leaves",
                    subtitle = "Sleep sounds · Studio Buds",
                    playing = true,
                ),
                items = sampleItems(),
                scrollState = ScrollState(initial = 420),
            )
        }
        try {
            // Top opaque header area between clock and bottom of header must occlude scrolled cards.
            val headerCenterPixel = bmpScrolled.getPixel(bmpScrolled.width / 2, 180)
            assertEquals("Top floating header must occlude scrolled cards", AndroidColor.BLACK, headerCenterPixel)

            // Bottom floating pills remain opaque even when cards scroll behind them.
            val clearBounds = screenshotRule.composeRule
                .onNodeWithTag(VibeNotificationsShadeTags.CLEAR_ALL_BUTTON)
                .fetchSemanticsNode().boundsInRoot
            val clearPixel = bmpScrolled.getPixel(
                ((clearBounds.left + clearBounds.right) / 2f).toInt(),
                (clearBounds.top + 18f).toInt(),
            )
            assertEquals(0xFFF4ECDB.toInt(), clearPixel)
            assertTrue("Footer must stay pinned near bottom", clearBounds.top > 2400f)
        } finally {
            bmpScrolled.recycle()
        }
    }

    @Test
    fun emptyShadeHidesClearAllAndShowsManageAndEmptyText() {
        screenshotRule.composeRule.setContent {
            VibeThemedNotificationShade(
                timeText = "9:41",
                dateText = "Fri, Dec 18",
                batteryPercent = 82,
                wifiConnected = true,
                items = emptyList(),
                media = null,
            )
        }
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithTag(VibeNotificationsShadeTags.EMPTY_STATE).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithTag(VibeNotificationsShadeTags.MANAGE_BUTTON).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithTag(VibeNotificationsShadeTags.CLEAR_ALL_BUTTON).assertDoesNotExist()
    }
}
