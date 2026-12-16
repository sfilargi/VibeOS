/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class MessagesScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("UTC")
    // Sunday 13 December 2026, 20:10 UTC (matches MessagesMockup & ConversationMockup)
    private val nowMillis = millis(2026, 12, 13, 20, 10)

    private fun millis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun sampleThreads(): List<MessageThread> = listOf(
        MessageThread(
            threadId = 1L,
            address = "+44 7700 900142",
            displayName = "Anna Weber",
            senderKind = SenderKind.Person,
            messages = listOf(
                ChatMessage(
                    id = 101L,
                    threadId = 1L,
                    address = "+44 7700 900142",
                    text = "Are we still on for the design review tomorrow?",
                    timestampMillis = millis(2026, 12, 12, 21, 4),
                    isMine = true,
                ),
                ChatMessage(
                    id = 102L,
                    threadId = 1L,
                    address = "+44 7700 900142",
                    text = "Yes. 09:30 at the studio.",
                    timestampMillis = millis(2026, 12, 12, 21, 10),
                    isMine = false,
                ),
                ChatMessage(
                    id = 103L,
                    threadId = 1L,
                    address = "+44 7700 900142",
                    text = "Good. I'll bring the printed icon sheet.",
                    timestampMillis = millis(2026, 12, 13, 8, 53),
                    isMine = true,
                    deliveryState = DeliveryState.Read,
                    statusTimeMillis = millis(2026, 12, 13, 8, 55),
                ),
                ChatMessage(
                    id = 104L,
                    threadId = 1L,
                    address = "+44 7700 900142",
                    text = "Running ten minutes late. Start without me.",
                    timestampMillis = millis(2026, 12, 13, 9, 12),
                    isMine = false,
                    isRead = false,
                ),
            ),
            unread = true,
        ),
        MessageThread(
            threadId = 2L,
            address = "Parcel service",
            displayName = "Parcel service",
            senderKind = SenderKind.Machine,
            messages = listOf(
                ChatMessage(
                    id = 201L,
                    threadId = 2L,
                    address = "Parcel service",
                    text = "Your parcel arrives today between 14:00 and 16:00.",
                    timestampMillis = millis(2026, 12, 13, 8, 30),
                    isMine = false,
                ),
            ),
            unread = false,
        ),
        MessageThread(
            threadId = 3L,
            address = "Bank",
            displayName = "Bank",
            senderKind = SenderKind.Machine,
            messages = listOf(
                ChatMessage(
                    id = 301L,
                    threadId = 3L,
                    address = "Bank",
                    text = "Your sign-in code is 482 913. It expires in 10 minutes. Do not share it.",
                    timestampMillis = millis(2026, 12, 13, 7, 58),
                    isMine = false,
                ),
            ),
            unread = false,
        ),
        MessageThread(
            threadId = 4L,
            address = "+44 7700 900771",
            displayName = "Mum",
            senderKind = SenderKind.Person,
            messages = listOf(
                ChatMessage(
                    id = 401L,
                    threadId = 4L,
                    address = "+44 7700 900771",
                    text = "Photos from Sunday are in the shared album.",
                    timestampMillis = millis(2026, 12, 13, 7, 30),
                    isMine = false,
                    isRead = false,
                ),
            ),
            unread = true,
        ),
        MessageThread(
            threadId = 5L,
            address = "+44 7700 900318",
            displayName = "Jonas Berg",
            senderKind = SenderKind.Person,
            messages = listOf(
                ChatMessage(
                    id = 501L,
                    threadId = 5L,
                    address = "+44 7700 900318",
                    text = "Thanks. See you there.",
                    timestampMillis = millis(2026, 12, 12, 18, 40),
                    isMine = false,
                ),
            ),
            unread = false,
        ),
        MessageThread(
            threadId = 6L,
            address = "+44 7700 900604",
            displayName = "Marta Ruiz",
            senderKind = SenderKind.Person,
            messages = listOf(
                ChatMessage(
                    id = 601L,
                    threadId = 6L,
                    address = "+44 7700 900604",
                    text = "Agreed. I'll change it.",
                    timestampMillis = millis(2026, 12, 9, 16, 47),
                    isMine = true,
                ),
            ),
            unread = false,
        ),
    )

    @Test
    fun messagesListMatchesStorybookGolden() {
        val threads = sampleThreads()
        screenshotRule.assertMatchesReferenceComposable(
            name = "messages-list",
            expectedContent = StorybookScreens.getValue("messages"),
            actualContent = {
                MockScreen(status = "20:10") {
                    MessagesListContent(
                        activeThreads = threads,
                        deletedCount = 0,
                        nowMillis = nowMillis,
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun conversationMatchesStorybookGolden() {
        val anna = sampleThreads().first()
        screenshotRule.assertMatchesReferenceComposable(
            name = "messages-conversation",
            expectedContent = StorybookScreens.getValue("conversation"),
            actualContent = {
                MockScreen(status = "20:10") {
                    ConversationContent(
                        thread = anna,
                        draft = "",
                        onDraftChange = {},
                        nowMillis = nowMillis,
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun automatedOtpEmptyNewDeletedAndEraseRenderAtMacanResolution() {
        val threads = sampleThreads()
        val bank = threads[2]
        val deleted = listOf(
            threads[4].copy(deletedAtMillis = millis(2026, 12, 13, 19, 40)),
            threads[5].copy(deletedAtMillis = millis(2026, 12, 12, 11, 20)),
        )

        val bankBmp = screenshotRule.captureScreen("messages-automated-otp") {
            MockScreen(status = "20:10") {
                ConversationContent(
                    thread = bank,
                    draft = "",
                    onDraftChange = {},
                    nowMillis = nowMillis,
                    zone = zone,
                )
            }
        }
        assertEquals(1272, bankBmp.width)
        assertEquals(2800, bankBmp.height)

        val emptyBmp = screenshotRule.captureScreen("messages-empty") {
            MockScreen(status = "20:10") {
                MessagesListContent(
                    activeThreads = emptyList(),
                    deletedCount = 0,
                    nowMillis = nowMillis,
                    zone = zone,
                )
            }
        }
        assertEquals(1272, emptyBmp.width)
        assertEquals(2800, emptyBmp.height)

        val newBmp = screenshotRule.captureScreen("messages-new") {
            MockScreen(status = "20:10") {
                NewMessageContent(
                    contacts = listOf(
                        ContactEntry("1", "Anna Weber", "+44 7700 900142", "Mobile"),
                        ContactEntry("2", "Jonas Berg", "+44 7700 900318", "Mobile"),
                    ),
                    query = "",
                    onQueryChange = {},
                )
            }
        }
        assertEquals(1272, newBmp.width)
        assertEquals(2800, newBmp.height)

        val deletedBmp = screenshotRule.captureScreen("messages-deleted") {
            MockScreen(status = "20:10") {
                DeletedThreadsContent(
                    deletedThreads = deleted,
                    nowMillis = nowMillis,
                    zone = zone,
                )
            }
        }
        assertEquals(1272, deletedBmp.width)
        assertEquals(2800, deletedBmp.height)

        val eraseBmp = screenshotRule.captureScreen("messages-erase") {
            MockScreen(status = "20:10") {
                EraseThreadsContent(deletedCount = deleted.size)
            }
        }
        assertEquals(1272, eraseBmp.width)
        assertEquals(2800, eraseBmp.height)
    }
}
