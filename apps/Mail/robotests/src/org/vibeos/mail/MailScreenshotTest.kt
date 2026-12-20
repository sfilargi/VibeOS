/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/**
 * Robolectric Native Graphics (`1272 x 2800 px` @ `480 dpi` / DPR 3) VibeOS v5 screenshot tests
 * capturing all 3 Mail mockups (`MailInbox`, `MailRead`, `MailCompose`) through production
 * `RamsMailLib` composables for offline pixelmatch scoring, plus geometry render checks for all
 * native non-mockup v5 Mail screens (`MailSearch`, `MailFolder` Deleted/Archive, `MailErase`,
 * `MailAccountSetup`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class MailScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("UTC")

    private fun millis(month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private val nowDec17 = millis(12, 17, 14, 10)
    private val selfEmail = "you@example.com"

    // Sample data matching design/mockups/MailInbox.dc.html.
    private fun mockupInboxMessages(): List<MailMessage> = listOf(
        MailMessage(
            id = 1L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Priya", "priya@example.com"),
            to = listOf(MailAddress("You", selfEmail)),
            subject = "Lunch photos",
            bodyText = "Here are the ones from the café — the light was great.",
            sentAtMillis = millis(12, 17, 13, 58),
            isNew = true,
        ),
        MailMessage(
            id = 2L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Studio", "studio@example.com"),
            to = listOf(
                MailAddress("You", selfEmail),
                MailAddress("Priya", "priya@example.com"),
                MailAddress("Jonas", "jonas@example.com"),
                MailAddress("Ben", "ben@example.com"),
            ),
            subject = "Design review agenda",
            bodyText = "Lock screen, home, Phone flows. Please bring notes on the sliders.",
            sentAtMillis = millis(12, 17, 11, 4),
            isNew = true,
        ),
        MailMessage(
            id = 3L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Ben", "ben@example.com"),
            to = listOf(MailAddress("You", selfEmail)),
            subject = "Files for Monday",
            bodyText = "I\u2019ve put the exports in the shared folder.",
            sentAtMillis = millis(12, 16, 16, 0),
        ),
        MailMessage(
            id = 4L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Bank", "alerts@bank.example"),
            to = listOf(MailAddress("You", selfEmail)),
            subject = "Your December statement is ready",
            bodyText = "Sign in to view your statement.",
            sentAtMillis = millis(12, 15, 9, 0),
        ),
        MailMessage(
            id = 5L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Rosa", "rosa@example.com"),
            to = listOf(MailAddress("You", selfEmail)),
            subject = "Book club pick",
            bodyText = "How about something short for January?",
            sentAtMillis = millis(12, 12, 18, 30),
        ),
        MailMessage(
            id = 6L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Mom", "mom@example.com"),
            to = listOf(MailAddress("You", selfEmail)),
            subject = "Recipe",
            bodyText = "The blue dish one — you asked for it last time!",
            sentAtMillis = millis(12, 9, 12, 15),
        ),
    )

    // Sample data matching design/mockups/MailRead.dc.html.
    private fun mockupReadMessage(): MailMessage = MailMessage(
        id = 2L,
        mailbox = Mailbox.Inbox,
        from = MailAddress("Studio", "studio@example.com"),
        to = listOf(
            MailAddress("You", selfEmail),
            MailAddress("Priya", "priya@example.com"),
            MailAddress("Jonas", "jonas@example.com"),
            MailAddress("Ben", "ben@example.com"),
        ),
        subject = "Design review agenda",
        sentAtMillis = millis(12, 17, 11, 4),
        bodyText = "Hi all,\n\n" +
            "For today\u2019s review at 3:30 we\u2019ll walk through the lock screen, the home screen " +
            "and the Phone flows. Please bring notes on the action sliders — especially the " +
            "emergency slider on the PIN screen.\n\n" +
            "The prototype link is in the calendar invite.\n\n" +
            "Thanks,\nStudio",
        attachments = listOf(
            MailAttachment(
                fileName = "review-notes.pdf",
                mimeType = "application/pdf",
                sizeBytes = 240_000L,
            ),
        ),
    )

    // Sample data matching design/mockups/MailCompose.dc.html.
    private fun mockupComposeDraft(): ComposeDraft = ComposeDraft(
        mode = ComposeMode.New,
        fromAddress = selfEmail,
        to = "mom@example.com",
        subject = "",
        body = "",
    )

    private val v5MockupScreens: List<Pair<String, @Composable () -> Unit>> = listOf(
        "MailInbox" to {
            VibeTheme {
                MailInboxContent(
                    selectedTab = MailFolderTab.Inbox,
                    messages = mockupInboxMessages(),
                    nowMillis = nowDec17,
                    zoneId = zone,
                )
            }
        },
        "MailRead" to {
            VibeTheme {
                MailReadContent(
                    message = mockupReadMessage(),
                    selfEmail = selfEmail,
                    nowMillis = nowDec17,
                    zoneId = zone,
                )
            }
        },
        "MailCompose" to {
            VibeTheme {
                MailComposeContent(
                    draft = mockupComposeDraft(),
                )
            }
        },
    )

    @Test
    fun captureV5MockupScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val targets = if (filter != null) {
            v5MockupScreens.filter { (name, _) -> name in filter }
        } else {
            v5MockupScreens
        }
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        var captured = 0
        for ((name, content) in targets) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(name = name, outputDir = outDir, content = content)
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
            captured++
        }
        assertEquals(targets.size, captured)
    }

    @Test
    fun nativeNonMockupScreensRenderAtMacanGeometry() {
        // Skip native smoke renders when invoked with a specific v5 pixelmatch screen filter.
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val nativeScreens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "mail-search" to {
                VibeTheme {
                    MailSearchContent(
                        query = "review",
                        results = listOf(mockupInboxMessages()[1]),
                        nowMillis = nowDec17,
                        zoneId = zone,
                    )
                }
            },
            "mail-deleted" to {
                VibeTheme {
                    MailFolderContent(
                        mailbox = Mailbox.Deleted,
                        messages = listOf(mockupInboxMessages()[2].copy(mailbox = Mailbox.Deleted)),
                        nowMillis = nowDec17,
                        zoneId = zone,
                    )
                }
            },
            "mail-archive" to {
                VibeTheme {
                    MailFolderContent(
                        mailbox = Mailbox.Archive,
                        messages = listOf(mockupInboxMessages()[3].copy(mailbox = Mailbox.Archive)),
                        nowMillis = nowDec17,
                        zoneId = zone,
                    )
                }
            },
            "mail-erase" to {
                VibeTheme {
                    MailEraseContent(count = 5, single = false)
                }
            },
            "mail-account-setup" to {
                VibeTheme {
                    MailAccountSetupContent(
                        form = AccountSetupFormState(),
                        isFirstRun = true,
                    )
                }
            },
        )

        for ((name, content) in nativeScreens) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureScreen(name = name, content = content)
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }

    @Test
    fun mailInboxFolderChipsStayPinnedAndOpaqueOnScroll() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val base = mockupInboxMessages()
        val manyMessages = base + base.mapIndexed { idx, msg ->
            msg.copy(id = 100L + idx, subject = "${msg.subject} (follow-up)")
        }

        screenshotRule.composeRule.mainClock.autoAdvance = false
        val bmpTop = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                MailInboxContent(
                    selectedTab = MailFolderTab.Inbox,
                    messages = manyMessages,
                    nowMillis = nowDec17,
                    zoneId = zone,
                    scrollState = ScrollState(initial = 0),
                )
            }
        }
        val inboxBefore = screenshotRule.composeRule.onNodeWithText("Inbox").fetchSemanticsNode().boundsInRoot
        val starredBefore = screenshotRule.composeRule.onNodeWithText("Starred").fetchSemanticsNode().boundsInRoot
        val priyaBefore = screenshotRule.composeRule.onNodeWithText("Lunch photos").fetchSemanticsNode().boundsInRoot
        try {
            assertEquals("Pinned folder chips must start at headerHeight (104 dp)", 312f, starredBefore.top, 1.5f)
            val sx = ((starredBefore.left + starredBefore.right) / 2f).toInt()
            val topSum = brightestRgbSum(bmpTop, sx, starredBefore.top.toInt(), starredBefore.top.toInt() + 8)
            val botSum = brightestRgbSum(bmpTop, sx, starredBefore.bottom.toInt() - 8, starredBefore.bottom.toInt())
            assertTrue("Starred chip top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("Starred chip top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            bmpTop.recycle()
        }

        // Scroll email rows directly behind the pinned folder chips.
        val bmpScrolled = screenshotRule.captureScreen(name = "MailInboxScrolled") {
            VibeTheme {
                MailInboxContent(
                    selectedTab = MailFolderTab.Inbox,
                    messages = manyMessages,
                    nowMillis = nowDec17,
                    zoneId = zone,
                    scrollState = ScrollState(initial = 480),
                )
            }
        }
        try {
            val inboxAfter = screenshotRule.composeRule.onNodeWithText("Inbox").fetchSemanticsNode().boundsInRoot
            val starredAfter = screenshotRule.composeRule.onNodeWithText("Starred").fetchSemanticsNode().boundsInRoot
            val priyaAfter = screenshotRule.composeRule.onNodeWithText("Lunch photos").fetchSemanticsNode().boundsInRoot

            assertEquals(inboxBefore.top, inboxAfter.top, 0.5f)
            assertEquals(starredBefore.top, starredAfter.top, 0.5f)
            assertTrue("Inbox list must scroll upward under pinned chips", priyaAfter.top < priyaBefore.top - 400f)

            // Selected "Inbox" chip interior must be opaque cream (#F4ECDB).
            assertEquals(
                "Selected Inbox chip interior must be opaque cream",
                0xFFF4ECDB.toInt(),
                bmpScrolled.getPixel(((inboxAfter.left + inboxAfter.right) / 2f).toInt(), (inboxAfter.top + 14f).toInt()),
            )
            // Unselected "Starred" chip interior must be opaque black (#000000).
            assertEquals(
                "Unselected Starred chip interior must be opaque black",
                Color.BLACK,
                bmpScrolled.getPixel(((starredAfter.left + starredAfter.right) / 2f).toInt(), (starredAfter.top + 14f).toInt()),
            )
        } finally {
            bmpScrolled.recycle()
        }
    }

    @Test
    fun mailSearchBarStaysPinnedAndUndimmedOnScroll() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val base = mockupInboxMessages()
        val manyResults = base + base.mapIndexed { idx, msg ->
            msg.copy(id = 200L + idx, subject = "${msg.subject} #$idx")
        }
        screenshotRule.composeRule.mainClock.autoAdvance = false

        val bmpTop = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                MailSearchContent(
                    query = "review",
                    results = manyResults,
                    nowMillis = nowDec17,
                    zoneId = zone,
                    scrollState = ScrollState(initial = 0),
                )
            }
        }
        val fieldBefore = screenshotRule.composeRule
            .onNodeWithContentDescription("Search mail")
            .fetchSemanticsNode().boundsInRoot
        val firstResultBefore = screenshotRule.composeRule
            .onNodeWithText("Lunch photos")
            .fetchSemanticsNode().boundsInRoot
        try {
            // Outer 52 dp pill sits at headerHeight = 104 dp = 312 px .. 468 px (at 3x DPR).
            val topSum = brightestRgbSum(bmpTop, 636, 312, 320)
            val botSum = brightestRgbSum(bmpTop, 636, 460, 468)
            assertTrue("Mail search pill top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("Mail search pill top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            bmpTop.recycle()
        }

        val bmpScrolled = screenshotRule.captureScreen(name = "MailSearchScrolled") {
            VibeTheme {
                MailSearchContent(
                    query = "review",
                    results = manyResults,
                    nowMillis = nowDec17,
                    zoneId = zone,
                    scrollState = ScrollState(initial = 480),
                )
            }
        }
        try {
            val fieldAfter = screenshotRule.composeRule
                .onNodeWithContentDescription("Search mail")
                .fetchSemanticsNode().boundsInRoot
            val firstResultAfter = screenshotRule.composeRule
                .onNodeWithText("Lunch photos")
                .fetchSemanticsNode().boundsInRoot
            assertEquals(fieldBefore.top, fieldAfter.top, 0.5f)
            assertEquals(fieldBefore.bottom, fieldAfter.bottom, 0.5f)
            assertTrue("Mail search results must scroll upward", firstResultAfter.top < firstResultBefore.top - 400f)
            assertEquals(
                "Pinned Mail search pill interior must be opaque black",
                Color.BLACK,
                bmpScrolled.getPixel(920, 390),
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
