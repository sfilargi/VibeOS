/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.app.Notification
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.RamsScreen
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class MessagesBehaviorTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun sensitiveOtpCopyMarksClipboardExtraIsSensitive() {
        val clip = copySensitiveOtpToClipboard(context, "482913")
        assertEquals("482913", clip.getItemAt(0).text.toString())
        assertTrue(
            "Expected ClipDescription.EXTRA_IS_SENSITIVE == true",
            clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true,
        )

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val primary = clipboard.primaryClip
        assertNotNull(primary)
        assertEquals("482913", primary!!.getItemAt(0).text.toString())
        assertTrue(primary.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true)
    }

    @Test
    fun automatedConversationOffersCopyCodeAndBlocksComposer() {
        val bankThread = MessageThread(
            threadId = 3L,
            address = "Bank",
            displayName = "Bank",
            senderKind = SenderKind.Machine,
            messages = listOf(
                ChatMessage(
                    id = 301L,
                    threadId = 3L,
                    address = "Bank",
                    text = "Your sign-in code is 482 913. It expires in 10 minutes.",
                    timestampMillis = 1_765_612_680_000L,
                    isMine = false,
                ),
            ),
        )

        composeRule.setContent {
            RamsScreen {
                ConversationContent(
                    thread = bankThread,
                    draft = "",
                    onDraftChange = {},
                    nowMillis = 1_765_656_600_000L,
                    zone = ZoneId.of("UTC"),
                )
            }
        }

        composeRule.onNodeWithText("Automated messages cannot be answered.").assertIsDisplayed()
        composeRule.onNodeWithText("Copy code 482 913").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Copied. Forgotten in a minute.").assertIsDisplayed()

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val primary = clipboard.primaryClip
        assertNotNull(primary)
        assertEquals("482913", primary!!.getItemAt(0).text.toString())
        assertTrue(primary.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true)
    }

    @Test
    fun personConversationSendButtonActivatesOnlyWhenDraftNonBlank() {
        var draft by mutableStateOf("")
        var sentCount = 0
        val anna = MessageThread(
            threadId = 1L,
            address = "+447700900142",
            displayName = "Anna Weber",
            senderKind = SenderKind.Person,
            messages = emptyList(),
        )

        composeRule.setContent {
            RamsScreen {
                ConversationContent(
                    thread = anna,
                    draft = draft,
                    onDraftChange = { draft = it },
                    nowMillis = 1_765_656_600_000L,
                    zone = ZoneId.of("UTC"),
                    onSend = { sentCount++ },
                )
            }
        }

        composeRule.onNodeWithText("Send").assertIsNotEnabled()
        composeRule.runOnIdle { draft = "On my way." }
        composeRule.onNodeWithText("Send").assertIsEnabled().performClick()
        assertEquals(1, sentCount)
    }

    @Test
    fun ledgerNotificationExtrasDistinguishPeopleAndMachines() {
        val humanNotification = MessagesNotifier.buildIncomingNotification(
            context = context,
            threadId = 1L,
            address = "+447700900142",
            displayName = "Anna Weber",
            senderKind = SenderKind.Person,
            body = "Running ten minutes late.",
            timestampMillis = 1_765_617_120_000L,
        )
        assertEquals(Notification.CATEGORY_MESSAGE, humanNotification.category)
        assertFalse(humanNotification.extras.getBoolean(MessagesNotifier.EXTRA_LEDGER_AUTOMATED, true))
        assertEquals("Messages", humanNotification.extras.getString(MessagesNotifier.EXTRA_LEDGER_KEPT_APP))

        val machineNotification = MessagesNotifier.buildIncomingNotification(
            context = context,
            threadId = 2L,
            address = "Parcel service",
            displayName = "Parcel service",
            senderKind = SenderKind.Machine,
            body = "Your parcel arrives today.",
            timestampMillis = 1_765_614_600_000L,
        )
        assertEquals(Notification.CATEGORY_MESSAGE, machineNotification.category)
        assertTrue(machineNotification.extras.getBoolean(MessagesNotifier.EXTRA_LEDGER_AUTOMATED, false))
        assertEquals(
            "org.vibeos.messages|parcel service",
            machineNotification.extras.getString(MessagesNotifier.EXTRA_LEDGER_SENDER_KEY),
        )
        assertEquals("Messages", machineNotification.extras.getString(MessagesNotifier.EXTRA_LEDGER_KEPT_APP))
    }

    @Test
    fun unreadThreadRowExposesTalkBackNewSemantics() {
        val threads = listOf(
            MessageThread(
                threadId = 1L,
                address = "+447700900142",
                displayName = "Anna Weber",
                senderKind = SenderKind.Person,
                messages = listOf(
                    ChatMessage(
                        id = 101L,
                        threadId = 1L,
                        address = "+447700900142",
                        text = "Running late.",
                        timestampMillis = 1_765_617_120_000L,
                        isMine = false,
                        isRead = false,
                    ),
                ),
                unread = true,
            ),
            MessageThread(
                threadId = 2L,
                address = "+447700900318",
                displayName = "Jonas Berg",
                senderKind = SenderKind.Person,
                messages = listOf(
                    ChatMessage(
                        id = 201L,
                        threadId = 2L,
                        address = "+447700900318",
                        text = "Thanks.",
                        timestampMillis = 1_765_610_000_000L,
                        isMine = false,
                        isRead = true,
                    ),
                ),
                unread = false,
            ),
        )

        composeRule.setContent {
            RamsScreen {
                MessagesListContent(
                    activeThreads = threads,
                    deletedCount = 0,
                    nowMillis = 1_765_656_600_000L,
                    zone = ZoneId.of("UTC"),
                )
            }
        }

        composeRule.onNodeWithContentDescription("Anna Weber, new").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Jonas Berg").assertIsDisplayed()
    }

    @Test
    fun deletedStorePersistsPrivateArchiveDeliveryStatusAndPendingQueues() {
        val store = MessagesDeletedStore(context, "test_messages_deleted_${System.nanoTime()}.db")
        try {
            val deletedId = store.saveArchivedThread(
                MessagesDeletedStore.ArchivedThreadRecord(
                    originalThreadId = 42L,
                    address = "+447700900318",
                    displayName = "Jonas Berg",
                    isAutomated = false,
                    snippet = "Thanks.",
                    deletedAtMillis = 1_000L,
                    lastMessageMillis = 900L,
                    state = MessagesDeletedStore.STATE_DELETED,
                    smsMessages = listOf(
                        MessagesDeletedStore.ArchivedSmsRecord(
                            origSmsId = 10L,
                            address = "+447700900318",
                            dateMillis = 900L,
                            dateSentMillis = 890L,
                            type = 1,
                            body = "Thanks.",
                            subscriptionId = 2,
                        ),
                    ),
                ),
            )
            val archived = store.getArchivedThreads()
            assertEquals(1, archived.size)
            assertEquals(deletedId, archived.first().deletedId)
            assertEquals(1, archived.first().smsMessages.size)
            assertEquals(2, archived.first().smsMessages.first().subscriptionId)

            store.removeArchivedThread(deletedId)
            assertTrue(store.getArchivedThreads().isEmpty())

            store.putDeliveryStatus(MessagesDeletedStore.smsKey(7L), DeliveryState.WaitingForConnection, 2_000L)
            val statuses = store.getAllDeliveryStatuses()
            assertEquals(DeliveryState.WaitingForConnection, statuses["sms:7"]?.state)

            store.enqueuePendingMms(
                MessagesDeletedStore.PendingMmsRecord(
                    mmsId = 99L,
                    pduFileName = "tx-99.pdu",
                    subscriptionId = 1,
                    createdAtMillis = 2_000L,
                ),
            )
            assertEquals(1, store.getPendingMms().size)
            assertEquals("tx-99.pdu", store.removePendingMms(99L))
            assertTrue(store.getPendingMms().isEmpty())

            val dlId = store.upsertPendingMmsDownload(
                MessagesDeletedStore.PendingMmsDownloadRecord(
                    contentLocation = "http://mmsc.example/dl/1",
                    senderAddress = "+447700900142",
                    transactionId = "tx-dl-1",
                    subscriptionId = 1,
                    attempts = 1,
                    createdAtMillis = 3_000L,
                ),
            )
            assertEquals(1, store.getPendingMmsDownloads().size)
            store.removePendingMmsDownload(dlId)
            assertTrue(store.getPendingMmsDownloads().isEmpty())
        } finally {
            store.close()
        }
    }
}
