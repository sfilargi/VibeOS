/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.app.Notification
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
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
        val items = buildV5TranscriptItems(bankThread, 1_765_656_600_000L, ZoneId.of("UTC"))

        composeRule.setContent {
            VibeTheme {
                MsgConversationScreen(
                    title = bankThread.displayName,
                    items = items,
                    isAutomated = true,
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
    fun personConversationSendButtonAppearsOnlyWhenDraftNonBlank() {
        var draft by mutableStateOf("")
        var sentCount = 0

        composeRule.setContent {
            VibeTheme {
                MsgConversationScreen(
                    title = "Anna Weber",
                    items = emptyList(),
                    isAutomated = false,
                    draft = draft,
                    onDraftChange = { draft = it },
                    onSend = { sentCount++ },
                )
            }
        }

        composeRule.onNodeWithContentDescription("Record voice message").assertIsDisplayed()
        composeRule.runOnIdle { draft = "On my way." }
        composeRule.onNodeWithContentDescription("Send").assertIsDisplayed().performClick()
        assertEquals(1, sentCount)
    }

    @Test
    fun notificationExtrasDistinguishPeopleAndMachines() {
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
        assertFalse(humanNotification.extras.getBoolean(MessagesNotifier.EXTRA_NOTIFICATION_AUTOMATED, true))
        assertEquals("Messages", humanNotification.extras.getString(MessagesNotifier.EXTRA_NOTIFICATION_APP))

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
        assertTrue(machineNotification.extras.getBoolean(MessagesNotifier.EXTRA_NOTIFICATION_AUTOMATED, false))
        assertEquals(
            "org.vibeos.messages|parcel service",
            machineNotification.extras.getString(MessagesNotifier.EXTRA_NOTIFICATION_SENDER_KEY),
        )
        assertEquals("Messages", machineNotification.extras.getString(MessagesNotifier.EXTRA_NOTIFICATION_APP))
    }

    @Test
    fun unreadThreadRowExposesTalkBackUnreadSemantics() {
        val rows = listOf(
            ConversationRowModel(1L, "Anna Weber", "9:12 AM", "Running late.", unread = true),
            ConversationRowModel(2L, "Jonas Berg", "8:40 AM", "Thanks.", unread = false),
        )

        composeRule.setContent {
            VibeTheme {
                MsgListScreen(conversations = rows, archivedCount = 0)
            }
        }

        composeRule.onNodeWithContentDescription("Anna Weber, unread").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Jonas Berg").assertIsDisplayed()
    }

    @Test
    fun swipingAConversationEitherWayArchivesItAndUndoIsOffered() {
        val rows = listOf(
            ConversationRowModel(1L, "Anna Weber", "9:12 AM", "Running late."),
            ConversationRowModel(2L, "Jonas Berg", "8:40 AM", "Thanks."),
        )
        val archived = mutableListOf<Long>()
        var undone = 0
        var showUndo by mutableStateOf(false)

        composeRule.setContent {
            VibeTheme {
                MsgListScreen(
                    conversations = rows,
                    onArchiveConversation = { archived += it; showUndo = true },
                    showArchivedUndo = showUndo,
                    onUndoArchive = { undone++; showUndo = false },
                )
            }
        }

        // A short drag (under 40 % and slow) springs back (ConversationListSwipeHelper.java:400-430).
        composeRule.onNodeWithContentDescription("Anna Weber").performTouchInput {
            swipe(start = centerLeft + Offset(20f, 0f), end = centerLeft + Offset(80f, 0f), durationMillis = 1000)
        }
        composeRule.waitForIdle()
        assertTrue(archived.isEmpty())

        composeRule.onNodeWithContentDescription("Anna Weber").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Jonas Berg").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(listOf(1L, 2L), archived)

        composeRule.onNodeWithText("Archived · Undo").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, undone)
    }

    @Test
    fun prefsPersistArchiveAutoUnarchivePinAndMute() {
        val prefs = MessagesPrefs(context)
        prefs.archiveThread(threadId = 77L, archivedAtMillis = 1_000L)
        assertTrue(prefs.isThreadArchived(77L, lastMessageMillis = 1_000L))
        // Receiving a newer message automatically moves the thread back to the inbox.
        assertFalse(prefs.isThreadArchived(77L, lastMessageMillis = 2_000L))

        prefs.setPinned(77L, true)
        prefs.setMuted(77L, true)
        assertTrue(77L in prefs.loadState().pinnedThreadIds)
        assertFalse(prefs.shouldNotifyThread(77L))

        prefs.setMuted(77L, false)
        prefs.setPinned(77L, false)
        assertTrue(prefs.shouldNotifyThread(77L))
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

    @Test
    fun attachCameraTileSelectsCameraAndPreparesImageCaptureIntentWithFileProviderUri() {
        var selected: AttachOptionKind? = null
        composeRule.setContent {
            VibeTheme {
                MsgAttachScreen(
                    title = "Mom",
                    items = emptyList(),
                    onSelectOption = { selected = it },
                )
            }
        }
        composeRule.onNodeWithText("Camera").assertIsDisplayed().performClick()
        assertEquals(AttachOptionKind.Camera, selected)

        val provider = Robolectric.buildContentProvider(MmsFileProvider::class.java)
            .create(ProviderInfo().apply { authority = MmsFileProvider.AUTHORITY })
            .get()
        val outputUri = MmsFileProvider.createCameraCaptureUri(context)
        assertEquals("content", outputUri.scheme)
        assertEquals(MmsFileProvider.AUTHORITY, outputUri.authority)
        assertEquals("image/jpeg", provider.getType(outputUri))

        // Verify ActivityResultContracts.TakePicture emits ACTION_IMAGE_CAPTURE + EXTRA_OUTPUT + grants.
        val captureIntent = ActivityResultContracts.TakePicture().createIntent(context, outputUri)
        assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, captureIntent.action)
        assertEquals(outputUri, captureIntent.getParcelableExtra(MediaStore.EXTRA_OUTPUT, Uri::class.java))
        assertTrue((captureIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertTrue((captureIntent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0)

        // Write simulated JPEG payload through MmsFileProvider and verify deletion cleans up.
        val payload = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
        provider.openFile(outputUri, "w").use { pfd ->
            java.io.FileOutputStream(pfd.fileDescriptor).use { it.write(payload) }
        }
        val repo = MessagesRepository(context)
        val described = repo.describeAttachmentUri(outputUri, "image/jpeg")
        assertEquals("image/jpeg", described.mimeType)
        assertEquals(payload.size.toLong(), described.sizeBytes)
        assertEquals(1, provider.delete(outputUri, null, null))
    }
}
