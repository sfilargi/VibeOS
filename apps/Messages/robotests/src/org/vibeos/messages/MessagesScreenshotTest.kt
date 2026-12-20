/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithText
import com.vibeos.ui.components.KeyboardLanguage
import com.vibeos.ui.components.KeyboardMode
import com.vibeos.ui.components.rememberKeyboardState
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule
import kotlin.math.abs

/**
 * Captures all 10 VibeOS v5 Messages mockup screens through production `RamsMessagesLib`
 * composables at OnePlus 15R (`macan`) resolution (`1272 x 2800 px` @ `480 dpi` / DPR 3)
 * for offline `pixelmatch` verification against `design/mockups/Msg*.dc.html`, plus verifies
 * the 3 native non-mockup screens (`Deleted`, `DeletedDetail`, `Erase`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class MessagesScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val mockupConversations = listOf(
        ConversationRowModel(1L, "Maya", "2:08 PM", "Did you get my voicemail? It’s about Saturday", unread = true),
        ConversationRowModel(2L, "Jonas", "1:48 PM", "Sounds good, see you then", unread = true),
        ConversationRowModel(3L, "Mom", "9:02 AM", "Bring the blue dish if you can", unread = true),
        ConversationRowModel(4L, "Priya", "Yesterday", "You: Lunch was great, thanks!"),
        ConversationRowModel(5L, "Leo", "Yesterday", "Call you back in a bit"),
        ConversationRowModel(6L, "Sam", "Tue", "Photo"),
        ConversationRowModel(7L, "Ben", "Mon", "You: Sent the files"),
        ConversationRowModel(8L, "Nina", "Dec 14", "Happy birthday!! 🎉"),
        ConversationRowModel(9L, "Alex", "Dec 12", "You: See you at 4"),
        ConversationRowModel(10L, "Omar", "Dec 9", "Thanks again"),
    )

    private val mockupMomThread = listOf(
        TranscriptItem.Day("Monday"),
        TranscriptItem.In("Happy Monday! Call me when you have a minute.", "8:30 AM"),
        TranscriptItem.Out("Great talking. I’ll check the train times for Sunday.", "12:31 PM"),
        TranscriptItem.Day("Yesterday"),
        TranscriptItem.In("Did you get home okay?", "9:15 PM"),
        TranscriptItem.Out("Yes, just walked in. Thanks for dinner!", "9:18 PM"),
        TranscriptItem.Day("Today"),
        TranscriptItem.In("Are you still coming Sunday?", "8:55 AM"),
        TranscriptItem.In("Bring the blue dish if you can", "9:02 AM"),
    )

    private val mockupTopContacts = listOf("Mom", "Maya", "Jonas", "Priya").mapIndexed { i, name ->
        ContactEntry(id = "top_$i", displayName = name, phoneNumber = "+1 555 010$i", label = "Mobile")
    }

    private val mockupAllContacts = listOf("Alex", "Ben", "Leo", "Nina", "Omar", "Rosa", "Sam", "Tom").mapIndexed { i, name ->
        ContactEntry(id = "all_$i", displayName = name, phoneNumber = "+1 555 020$i", label = "Mobile")
    }

    private val mockupSearchResults = listOf(
        SearchResultItem(3L, "Mom", "Great talking. I’ll check the train times for Sunday.", "12:31 PM", clickable = true),
        SearchResultItem(3L, "Mom", "Are you still coming Sunday?", "8:55 AM", clickable = true),
        SearchResultItem(2L, "Jonas", "Are we still on for Sunday brunch?", "Mon", clickable = false),
    )

    private val mockupArchived = listOf(
        ConversationRowModel(11L, "Rosa", "Nov 30", "You: Thanks for the recipe"),
        ConversationRowModel(12L, "Tom", "Nov 12", "Got it"),
        ConversationRowModel(13L, "+1 555 0109", "Oct 3", "Your parcel is out for delivery", initial = "#"),
    )

    private val v5Screens: List<Pair<String, @Composable () -> Unit>> = listOf(
        "MsgList" to {
            MsgListScreen(
                conversations = mockupConversations,
                archivedCount = 3,
                showArchivedRow = true,
                deletedCount = 0,
            )
        },
        "MsgConversation" to {
            val kb = rememberKeyboardState("Yes! I’ll bring the", KeyboardLanguage.English, KeyboardMode.Letters)
            MsgConversationScreen(
                title = "Mom",
                items = mockupMomThread,
                embeddedKeyboard = kb,
            )
        },
        "MsgNewChat" to {
            MsgNewChatScreen(
                topContacts = mockupTopContacts,
                allContacts = mockupAllContacts,
            )
        },
        "MsgSearch" to {
            val query = rememberTextFieldState("Sunday")
            MsgSearchScreen(
                queryState = query,
                selectedFilter = "",
                onSelectFilter = {},
                results = mockupSearchResults,
            )
        },
        "MsgDetails" to {
            MsgDetailsScreen(
                name = "Mom",
                subtitle = "Mobile · +1 555 0142",
                notificationsEnabled = true,
                soundLabel = "Chime",
                pinned = false,
                mediaSubtitle = "None yet",
            )
        },
        "MsgAttach" to {
            MsgAttachScreen(
                title = "Mom",
                items = mockupMomThread,
            )
        },
        "MsgArchived" to {
            MsgArchivedScreen(
                conversations = mockupArchived,
            )
        },
        "MsgBlocked" to {
            MsgBlockedScreen(
                spamProtection = true,
                onSpamProtectionChange = {},
                blockedNumbers = listOf("+1 555 0109", "+1 555 0111"),
                onUnblockNumber = {},
                spamConversationsSubtitle = "4 conversations",
            )
        },
        "MsgNotifications" to {
            MsgNotificationsScreen(
                showNotifications = true,
                onShowNotificationsChange = {},
                showOnLockScreen = true,
                onShowOnLockScreenChange = {},
                popOnScreen = true,
                onPopOnScreenChange = {},
                bubblesEnabled = false,
                onBubblesChange = {},
                vibrateEnabled = true,
                onVibrateChange = {},
                soundLabel = "Chime",
                dotLabel = "On",
            )
        },
        "MsgSettings" to {
            MsgSettingsScreen(
                chatFeaturesSubtitle = "Connected · typing indicators, read receipts",
                blockedSubtitle = "2 blocked",
                outgoingSounds = true,
            )
        },
    )

    @Test
    fun captureAllV5MockupScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val targets = if (filter != null) {
            v5Screens.filter { it.first in filter }
        } else {
            v5Screens
        }
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        var captured = 0
        for ((name, content) in targets) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(name = name, outputDir = outDir) {
                VibeTheme {
                    content()
                }
            }
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
            captured++
        }
        assertEquals(targets.size, captured)
    }

    @Test
    fun nativeNonMockupV5ScreensRenderAtMacanResolution() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val deletedBmp = screenshotRule.captureScreen("messages-v5-deleted") {
            VibeTheme {
                MsgDeletedScreen(conversations = mockupArchived)
            }
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, deletedBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, deletedBmp.height)
        deletedBmp.recycle()

        val detailBmp = screenshotRule.captureScreen("messages-v5-deleted-detail") {
            VibeTheme {
                MsgDeletedDetailScreen(title = "Rosa", items = mockupMomThread)
            }
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, detailBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, detailBmp.height)
        detailBmp.recycle()

        val eraseBmp = screenshotRule.captureScreen("messages-v5-erase") {
            VibeTheme {
                MsgEraseScreen(deletedCount = 3)
            }
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, eraseBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, eraseBmp.height)
        eraseBmp.recycle()
    }

    @Test
    fun msgSearchFilterChipsStayPinnedAndOpaqueOnScroll() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val manyResults = (1..15).map { idx ->
            SearchResultItem(
                threadId = idx.toLong(),
                name = if (idx % 2 == 0) "Mom" else "Jonas",
                text = "Sunday message match #$idx — see you at noon",
                time = "12:${(10 + idx).toString().padStart(2, '0')} PM",
                clickable = true,
            )
        }

        screenshotRule.composeRule.mainClock.autoAdvance = false
        val bmpTop = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                MsgSearchScreen(
                    queryState = rememberTextFieldState("Sunday"),
                    selectedFilter = "Unread",
                    onSelectFilter = {},
                    results = manyResults,
                    scrollState = ScrollState(initial = 0),
                )
            }
        }
        val unreadBefore = screenshotRule.composeRule.onNodeWithText("Unread").fetchSemanticsNode().boundsInRoot
        val starredBefore = screenshotRule.composeRule.onNodeWithText("Starred").fetchSemanticsNode().boundsInRoot
        val firstRowBefore = screenshotRule.composeRule
            .onNodeWithText("Sunday message match #1 — see you at noon")
            .fetchSemanticsNode().boundsInRoot
        try {
            assertEquals("Pinned filter chips must start at headerHeight (104 dp)", 312f, starredBefore.top, 1.5f)
            val sx = ((starredBefore.left + starredBefore.right) / 2f).toInt()
            val topSum = brightestRgbSum(bmpTop, sx, starredBefore.top.toInt(), starredBefore.top.toInt() + 8)
            val botSum = brightestRgbSum(bmpTop, sx, starredBefore.bottom.toInt() - 8, starredBefore.bottom.toInt())
            assertTrue("Starred chip top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("Starred chip top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            bmpTop.recycle()
        }

        // Scroll search results directly behind the pinned filter chip row.
        val bmpScrolled = screenshotRule.captureScreen(name = "MsgSearchScrolled") {
            VibeTheme {
                MsgSearchScreen(
                    queryState = rememberTextFieldState("Sunday"),
                    selectedFilter = "Unread",
                    onSelectFilter = {},
                    results = manyResults,
                    scrollState = ScrollState(initial = 480),
                )
            }
        }
        try {
            val unreadAfter = screenshotRule.composeRule.onNodeWithText("Unread").fetchSemanticsNode().boundsInRoot
            val starredAfter = screenshotRule.composeRule.onNodeWithText("Starred").fetchSemanticsNode().boundsInRoot
            val firstRowAfter = screenshotRule.composeRule
                .onNodeWithText("Sunday message match #1 — see you at noon")
                .fetchSemanticsNode().boundsInRoot

            assertEquals(unreadBefore.top, unreadAfter.top, 0.5f)
            assertEquals(starredBefore.top, starredAfter.top, 0.5f)
            assertTrue("Search results must scroll upward under pinned chips", firstRowAfter.top < firstRowBefore.top - 400f)

            // Selected "Unread" chip interior must be opaque cream (#F4ECDB).
            assertEquals(
                "Selected Unread chip interior must be opaque cream",
                0xFFF4ECDB.toInt(),
                bmpScrolled.getPixel(((unreadAfter.left + unreadAfter.right) / 2f).toInt(), (unreadAfter.top + 16f).toInt()),
            )
            // Unselected "Starred" chip interior must be opaque black (#000000).
            assertEquals(
                "Unselected Starred chip interior must be opaque black",
                Color.BLACK,
                bmpScrolled.getPixel(((starredAfter.left + starredAfter.right) / 2f).toInt(), (starredAfter.top + 16f).toInt()),
            )
        } finally {
            bmpScrolled.recycle()
        }
    }

    private fun brightestRgbSum(bmp: Bitmap, x: Int, y0: Int, y1: Int): Int =
        (y0 until y1).maxOf { y ->
            val px = bmp.getPixel(x, y)
            Color.red(px) + Color.green(px) + Color.blue(px)
        }
}
