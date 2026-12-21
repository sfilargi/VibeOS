/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.app.Activity
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.vibeos.messages.receiver.QueueFlushReceiver
import org.vibeos.messages.receiver.SmsStatusReceiver
import org.vibeos.messages.service.PendingQueueJobService
import org.vibeos.messages.service.RespondViaMessageService
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger

/**
 * End-to-end Robolectric repository tests covering Release 20 fixes:
 *  - Soft-delete moving threads OUT of TelephonyProvider into VibeMessages' private store,
 *    lossless Put back (SMS fields + MMS fields + addresses + binary parts + thread grouping),
 *    crash recovery (pending delete, mid-restore, and Release 19 v1->v2 OTA upgrade migration).
 *  - B-10: Offline SMS (Telephony.Sms.Outbox) & MMS (Telephony.Mms.Outbox + pending_mms) queueing,
 *    persisted JobScheduler scheduling, and flush when leaving flight mode.
 *  - B-4: Failed MMS download temp `.pdu` cleanup and bounded retry via JobScheduler.
 *  - B-15: Incoming SMS `DATE` (local) vs `DATE_SENT` (SMSC), DSDA `SUBSCRIPTION_ID`,
 *    and multipart SMS partial failure never flipping back to Sent.
 *  - B-11: Receivers and RespondViaMessageService dispatch I/O via [MessagesExecutors.io].
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class MessagesRepositoryTest {

    private lateinit var context: Context
    private lateinit var smsProvider: FakeSmsProvider
    private lateinit var mmsProvider: FakeMmsProvider
    private lateinit var threadsProvider: FakeMmsSmsThreadsProvider
    private lateinit var store: MessagesDeletedStore
    private lateinit var repo: MessagesRepository
    private var nowMillis = 1_765_656_600_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val appCtx = context
        smsProvider = FakeSmsProvider().apply {
            attachInfo(appCtx, ProviderInfo().apply { authority = "sms" })
        }
        mmsProvider = FakeMmsProvider(File(appCtx.cacheDir, "fake_mms_parts_${System.nanoTime()}").apply { mkdirs() }).apply {
            attachInfo(appCtx, ProviderInfo().apply { authority = "mms" })
        }
        threadsProvider = FakeMmsSmsThreadsProvider().apply {
            attachInfo(appCtx, ProviderInfo().apply { authority = "mms-sms" })
        }
        ShadowContentResolver.registerProviderInternal("sms", smsProvider)
        ShadowContentResolver.registerProviderInternal("mms", mmsProvider)
        ShadowContentResolver.registerProviderInternal("mms-sms", threadsProvider)

        Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0)
        store = MessagesDeletedStore(context, "test_repo_${System.nanoTime()}.db")
        repo = MessagesRepository(context, store, clock = { nowMillis })
    }

    @After
    fun tearDown() {
        MessagesExecutors.executorOverride = null
        store.close()
        MmsFileProvider.deletedPartsDir(context).listFiles()?.forEach { it.delete() }
        MmsFileProvider.outboxDir(context).listFiles()?.forEach { it.delete() }
        MmsFileProvider.pduDir(context).listFiles()?.forEach { it.delete() }
    }

    @Test
    fun softDeleteMovesOutOfTelephonyProviderAndPutBackRestoresLosslessly() {
        val threadId = 7L
        val address = "+447700900142"
        val imageBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x11, 0x22, 0x33, 0x44)

        // Seed 1 SMS (with DSDA sub_id, service_center, date vs date_sent, locked, read=0)
        val smsValues = ContentValues().apply {
            put(Telephony.Sms.THREAD_ID, threadId)
            put(Telephony.Sms.ADDRESS, address)
            put(Telephony.Sms.BODY, "Meet at 09:30?")
            put(Telephony.Sms.DATE, 1_765_610_000_000L)
            put(Telephony.Sms.DATE_SENT, 1_765_609_995_000L)
            put(Telephony.Sms.READ, 0)
            put(Telephony.Sms.SEEN, 0)
            put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
            put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_NONE)
            put(Telephony.Sms.SERVICE_CENTER, "+447785016005")
            put(Telephony.Sms.SUBSCRIPTION_ID, 2)
            put(Telephony.Sms.LOCKED, 1)
        }
        val smsUri = context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, smsValues)!!
        val smsId = ContentUris.parseId(smsUri)

        // Seed 1 MMS with text + binary JPEG part + address + DSDA sub_id + subject
        val mmsValues = ContentValues().apply {
            put(Telephony.Mms.THREAD_ID, threadId)
            put(Telephony.Mms.DATE, 1_765_610_100L)
            put(Telephony.Mms.DATE_SENT, 1_765_610_090L)
            put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_INBOX)
            put(Telephony.Mms.READ, 1)
            put(Telephony.Mms.SEEN, 1)
            put(Telephony.Mms.SUBJECT, "Studio photo")
            put(Telephony.Mms.SUBSCRIPTION_ID, 2)
            put(Telephony.Mms.TRANSACTION_ID, "tx-mms-1")
            put(Telephony.Mms.CONTENT_TYPE, "application/vnd.wap.multipart.mixed")
        }
        val mmsUri = context.contentResolver.insert(Telephony.Mms.Inbox.CONTENT_URI, mmsValues)!!
        val mmsId = ContentUris.parseId(mmsUri)
        context.contentResolver.insert(
            Uri.parse("content://mms/$mmsId/addr"),
            ContentValues().apply {
                put(Telephony.Mms.Addr.ADDRESS, address)
                put(Telephony.Mms.Addr.TYPE, 137)
                put(Telephony.Mms.Addr.CHARSET, 106)
            },
        )
        context.contentResolver.insert(
            Uri.parse("content://mms/$mmsId/part"),
            ContentValues().apply {
                put(Telephony.Mms.Part.MSG_ID, mmsId)
                put(Telephony.Mms.Part.SEQ, 0)
                put(Telephony.Mms.Part.CONTENT_TYPE, "text/plain")
                put(Telephony.Mms.Part.TEXT, "Here is the print.")
                put(Telephony.Mms.Part.NAME, "message.txt")
            },
        )
        val imgPartUri = context.contentResolver.insert(
            Uri.parse("content://mms/$mmsId/part"),
            ContentValues().apply {
                put(Telephony.Mms.Part.MSG_ID, mmsId)
                put(Telephony.Mms.Part.SEQ, 1)
                put(Telephony.Mms.Part.CONTENT_TYPE, "image/jpeg")
                put(Telephony.Mms.Part.NAME, "print.jpg")
                put(Telephony.Mms.Part.CONTENT_LOCATION, "print.jpg")
            },
        )!!
        context.contentResolver.openOutputStream(imgPartUri)!!.use { it.write(imageBytes) }

        val (activeBefore, deletedBefore) = repo.loadAllThreads()
        assertEquals(1, activeBefore.size)
        assertTrue(deletedBefore.isEmpty())
        assertEquals(2, activeBefore.first().messages.size)

        // 1-step Delete: MUST move rows OUT of TelephonyProvider completely
        val deletedId = repo.softDeleteThread(activeBefore.first(), nowMillis = nowMillis)
        assertEquals("SMS rows must be removed from TelephonyProvider", 0, smsProvider.rows.size)
        assertEquals("MMS rows must be removed from TelephonyProvider", 0, mmsProvider.mmsRows.size)
        assertEquals("MMS parts must be removed from TelephonyProvider", 0, mmsProvider.partRows.size)
        assertTrue(
            "Private attachment blob must be written to deleted_mms_parts",
            (MmsFileProvider.deletedPartsDir(context).listFiles()?.size ?: 0) == 1,
        )

        val (activeAfterDelete, deletedAfterDelete) = repo.loadAllThreads()
        assertTrue(activeAfterDelete.isEmpty())
        assertEquals(1, deletedAfterDelete.size)
        assertEquals(2, deletedAfterDelete.first().messages.size)
        assertEquals(1, deletedAfterDelete.first().messages[1].attachments.size)

        // Put back: MUST restore all fields, MMS parts & binary bytes, and thread grouping losslessly
        assertTrue(repo.restoreThread(deletedId))
        assertEquals(1, smsProvider.rows.size)
        assertEquals(1, mmsProvider.mmsRows.size)
        assertTrue(store.getArchivedThreads().isEmpty())
        assertEquals(0, MmsFileProvider.deletedPartsDir(context).listFiles()?.size ?: 0)

        val restoredSms = smsProvider.rows.values.first()
        assertEquals(address, restoredSms.getAsString(Telephony.Sms.ADDRESS))
        assertEquals("Meet at 09:30?", restoredSms.getAsString(Telephony.Sms.BODY))
        assertEquals(1_765_610_000_000L, restoredSms.getAsLong(Telephony.Sms.DATE))
        assertEquals(1_765_609_995_000L, restoredSms.getAsLong(Telephony.Sms.DATE_SENT))
        assertEquals("+447785016005", restoredSms.getAsString(Telephony.Sms.SERVICE_CENTER))
        assertEquals(2, restoredSms.getAsInteger(Telephony.Sms.SUBSCRIPTION_ID))
        assertEquals(1, restoredSms.getAsInteger(Telephony.Sms.LOCKED))
        assertEquals(0, restoredSms.getAsInteger(Telephony.Sms.READ))

        val restoredMms = mmsProvider.mmsRows.values.first()
        val restoredMmsId = restoredMms.getAsLong(Telephony.Mms._ID)
        assertEquals(restoredSms.getAsLong(Telephony.Sms.THREAD_ID), restoredMms.getAsLong(Telephony.Mms.THREAD_ID))
        assertEquals("Studio photo", restoredMms.getAsString(Telephony.Mms.SUBJECT))
        assertEquals(2, restoredMms.getAsInteger(Telephony.Mms.SUBSCRIPTION_ID))
        assertEquals("tx-mms-1", restoredMms.getAsString(Telephony.Mms.TRANSACTION_ID))

        val restoredImgPart = mmsProvider.partRows.values.first {
            it.getAsLong(Telephony.Mms.Part.MSG_ID) == restoredMmsId &&
                it.getAsString(Telephony.Mms.Part.CONTENT_TYPE) == "image/jpeg"
        }
        val restoredImgId = restoredImgPart.getAsLong(Telephony.Mms.Part._ID)
        val restoredBytes = mmsProvider.partBytes[restoredImgId]
        assertArrayEquals(imageBytes, restoredBytes)
        assertTrue(smsId > 0L)
    }

    @Test
    fun crashRecoveryCompletesInterruptedDeleteAndMidRestoreWithoutDuplicates() {
        // 1. Simulate crash after writing private copy (STATE_PENDING_PROVIDER_DELETE) before deleting from provider
        val smsUri = context.contentResolver.insert(
            Telephony.Sms.Inbox.CONTENT_URI,
            ContentValues().apply {
                put(Telephony.Sms.THREAD_ID, 5L)
                put(Telephony.Sms.ADDRESS, "+447700900318")
                put(Telephony.Sms.BODY, "Crash before provider delete")
                put(Telephony.Sms.DATE, 1000L)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
            },
        )!!
        val origId = ContentUris.parseId(smsUri)
        val deletedId = store.saveArchivedThread(
            MessagesDeletedStore.ArchivedThreadRecord(
                originalThreadId = 5L,
                address = "+447700900318",
                displayName = "Jonas",
                isAutomated = false,
                snippet = "Crash before provider delete",
                deletedAtMillis = 2000L,
                lastMessageMillis = 1000L,
                state = MessagesDeletedStore.STATE_PENDING_PROVIDER_DELETE,
                smsMessages = listOf(
                    MessagesDeletedStore.ArchivedSmsRecord(
                        origSmsId = origId,
                        address = "+447700900318",
                        dateMillis = 1000L,
                        type = Telephony.Sms.MESSAGE_TYPE_INBOX,
                        body = "Crash before provider delete",
                    ),
                ),
            ),
        )

        repo.recoverPendingOperations()
        assertEquals("Provider row must be deleted by recovery", 0, smsProvider.rows.size)
        assertEquals(MessagesDeletedStore.STATE_DELETED, store.getArchivedThread(deletedId)?.state)

        // 2. Simulate crash mid-restore: SMS #1 already inserted & marked, SMS #2 not yet inserted
        val restored1Uri = context.contentResolver.insert(
            Telephony.Sms.Inbox.CONTENT_URI,
            ContentValues().apply {
                put(Telephony.Sms.THREAD_ID, 9L)
                put(Telephony.Sms.ADDRESS, "+447700900604")
                put(Telephony.Sms.BODY, "First message")
                put(Telephony.Sms.DATE, 3000L)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
            },
        )!!
        val restored1Id = ContentUris.parseId(restored1Uri)
        val midRestoreId = store.saveArchivedThread(
            MessagesDeletedStore.ArchivedThreadRecord(
                originalThreadId = 9L,
                address = "+447700900604",
                displayName = "Marta",
                isAutomated = false,
                snippet = "Second message",
                deletedAtMillis = 4500L,
                lastMessageMillis = 4000L,
                state = MessagesDeletedStore.STATE_RESTORING,
                smsMessages = listOf(
                    MessagesDeletedStore.ArchivedSmsRecord(
                        origSmsId = 101L,
                        address = "+447700900604",
                        dateMillis = 3000L,
                        type = Telephony.Sms.MESSAGE_TYPE_INBOX,
                        body = "First message",
                        restoredProviderId = restored1Id,
                    ),
                    MessagesDeletedStore.ArchivedSmsRecord(
                        origSmsId = 102L,
                        address = "+447700900604",
                        dateMillis = 4000L,
                        type = Telephony.Sms.MESSAGE_TYPE_SENT,
                        body = "Second message",
                        restoredProviderId = null,
                    ),
                ),
            ),
        )

        repo.recoverPendingOperations()
        assertEquals("Must have exactly 2 restored SMS rows (no duplicate of #1)", 2, smsProvider.rows.size)
        assertEquals(null, store.getArchivedThread(midRestoreId))
    }

    @Test
    fun v1ToV2DatabaseUpgradeMigratesRelease19DeletedThreadsOutOfProvider() {
        val dbName = "test_upgrade_v1_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Create a Release 19 (version 1) SQLite DB
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE deleted_threads (
                    thread_id INTEGER PRIMARY KEY,
                    address TEXT NOT NULL,
                    display_name TEXT NOT NULL,
                    is_automated INTEGER NOT NULL DEFAULT 0,
                    snippet TEXT NOT NULL DEFAULT '',
                    deleted_at_millis INTEGER NOT NULL,
                    last_message_millis INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE delivery_status (
                    message_key TEXT PRIMARY KEY,
                    state TEXT NOT NULL,
                    status_time_millis INTEGER
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE pending_sms (
                    sms_id INTEGER PRIMARY KEY,
                    thread_id INTEGER NOT NULL,
                    address TEXT NOT NULL,
                    body TEXT NOT NULL,
                    created_at_millis INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                "INSERT INTO deleted_threads VALUES (12, '+447700900771', 'Mum', 0, 'Hi', 5000, 4900)",
            )
            db.execSQL(
                "INSERT INTO pending_sms VALUES (1, 12, '+447700900771', 'dup body', 4900)",
            )
            db.version = 1
        }

        // Seed the hidden Release 19 thread in TelephonyProvider
        context.contentResolver.insert(
            Telephony.Sms.Inbox.CONTENT_URI,
            ContentValues().apply {
                put(Telephony.Sms.THREAD_ID, 12L)
                put(Telephony.Sms.ADDRESS, "+447700900771")
                put(Telephony.Sms.BODY, "Hi")
                put(Telephony.Sms.DATE, 4900L)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
            },
        )

        val upgradedStore = MessagesDeletedStore(context, dbName)
        try {
            val upgradedRepo = MessagesRepository(context, upgradedStore, clock = { nowMillis })
            val (active, deleted) = upgradedRepo.loadAllThreads()
            assertTrue(active.isEmpty())
            assertEquals("Legacy hidden SMS must be moved out of TelephonyProvider", 0, smsProvider.rows.size)
            assertEquals(1, deleted.size)
            assertEquals(1, deleted.first().messages.size)
            assertEquals("Hi", deleted.first().messages.first().text)
        } finally {
            upgradedStore.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun offlineSmsAndMmsQueueInOutboxScheduleJobAndFlushOnReconnect() {
        // Put phone into flight mode
        Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 1)
        assertFalse(repo.canSendNow())

        // 1. Send SMS while offline -> stored in Telephony.Sms.Outbox, JobScheduler scheduled
        val queuedSms = repo.sendTextMessage("+447700900142", "Waiting in flight mode")!!
        assertEquals(DeliveryState.WaitingForConnection, queuedSms.deliveryState)
        assertEquals(
            Telephony.Sms.MESSAGE_TYPE_OUTBOX,
            smsProvider.rows[queuedSms.id]?.getAsInteger(Telephony.Sms.TYPE),
        )

        val js = context.getSystemService(JobScheduler::class.java)!!
        val scheduledJob = js.getPendingJob(PendingQueueJobService.JOB_ID_FLUSH_QUEUE)
        assertNotNull("PendingQueueJobService must be scheduled when offline", scheduledJob)
        assertEquals(JobInfo.NETWORK_TYPE_ANY, scheduledJob!!.networkType)
        assertTrue(scheduledJob.isPersisted)

        // 2. Send MMS while offline -> stored in Telephony.Mms.Outbox + pending_mms + outbox PDU file
        val attFile = File(MmsFileProvider.attachmentDir(context), "offline.jpg").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val queuedMms = repo.sendMmsMessage(
            address = "+447700900142",
            text = "Photo queued offline",
            attachments = listOf(
                MessageAttachment(
                    id = "att-1",
                    contentUri = Uri.fromFile(attFile).toString(),
                    mimeType = "image/jpeg",
                    displayName = "offline.jpg",
                ),
            ),
        )!!
        assertEquals(DeliveryState.WaitingForConnection, queuedMms.deliveryState)
        val rawMmsId = -queuedMms.id
        assertEquals(
            Telephony.Mms.MESSAGE_BOX_OUTBOX,
            mmsProvider.mmsRows[rawMmsId]?.getAsInteger(Telephony.Mms.MESSAGE_BOX),
        )
        assertEquals(1, store.getPendingMms().size)
        val pendingPduName = store.getPendingMms().first().pduFileName
        assertTrue(File(MmsFileProvider.outboxDir(context), pendingPduName).isFile)

        // 3. Leave flight mode -> flushPendingMessages flushes BOTH SMS and MMS
        Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0)
        val flushed = repo.flushPendingMessages()
        assertEquals(2, flushed)
        assertEquals(
            Telephony.Sms.MESSAGE_TYPE_SENT,
            smsProvider.rows[queuedSms.id]?.getAsInteger(Telephony.Sms.TYPE),
        )
        assertEquals(
            Telephony.Mms.MESSAGE_BOX_SENT,
            mmsProvider.mmsRows[rawMmsId]?.getAsInteger(Telephony.Mms.MESSAGE_BOX),
        )
        assertTrue(store.getPendingMms().isEmpty())

        val shadowSms = shadowOf(context.getSystemService(SmsManager::class.java)!!)
        assertEquals("+447700900142", shadowSms.lastSentTextMessageParams?.destinationAddress)
        assertEquals("Waiting in flight mode", shadowSms.lastSentTextMessageParams?.text)
        assertEquals(MmsFileProvider.outboxUri(pendingPduName), shadowSms.lastSentMultimediaMessageParams?.contentUri)

        // 4. Sent callback cleans up outbox PDU file
        repo.recordMmsSentResult(rawMmsId, success = true, pduFileName = pendingPduName)
        assertFalse(File(MmsFileProvider.outboxDir(context), pendingPduName).exists())
        assertEquals(DeliveryState.Sent, store.getDeliveryStatus(MessagesDeletedStore.mmsKey(rawMmsId))?.state)
    }

    @Test
    fun failedMmsDownloadCleansTempFileAndSchedulesBoundedRetry() {
        val tempPdu = File(MmsFileProvider.pduDir(context), "dl-fail-1.pdu").apply { writeBytes(byteArrayOf(1, 2)) }
        assertTrue(tempPdu.isFile)

        // Attempt 1 fails -> deletes temp PDU, enqueues retry, schedules JobScheduler
        repo.onMmsDownloadResult(
            fileName = tempPdu.name,
            contentLocation = "http://mmsc.example/retry/1",
            fallbackSender = "+447700900142",
            success = false,
        )
        assertFalse("Temp PDU file must be deleted on failure", tempPdu.exists())
        val pending = store.getPendingMmsDownloads()
        assertEquals(1, pending.size)
        assertEquals(1, pending.first().attempts)
        assertNotNull(context.getSystemService(JobScheduler::class.java)!!.getPendingJob(PendingQueueJobService.JOB_ID_FLUSH_QUEUE))

        // Exhaust remaining retries -> removes pending entry and inserts visible placeholder MMS
        for (attempt in 2..MessagesRepository.MAX_MMS_DOWNLOAD_RETRIES) {
            repo.onMmsDownloadResult(
                fileName = null,
                contentLocation = "http://mmsc.example/retry/1",
                fallbackSender = "+447700900142",
                downloadId = pending.first().id,
                success = false,
            )
        }
        assertTrue(store.getPendingMmsDownloads().isEmpty())
        assertEquals(1, mmsProvider.mmsRows.size)
        val placeholderPart = mmsProvider.partRows.values.first()
        assertEquals(MessagesRepository.MMS_DOWNLOAD_FAILED_PLACEHOLDER, placeholderPart.getAsString(Telephony.Mms.Part.TEXT))
    }

    @Test
    fun incomingSmsSeparatesLocalDateFromSmscDateSentAndStoresSubscriptionId() {
        val smscSkewedTime = 1_700_000_000_000L
        val localReceiptTime = 1_765_656_600_000L
        repo.onIncomingSms(
            address = "+447700900142",
            body = "Dual SIM text",
            timestampMillis = smscSkewedTime,
            receivedAtMillis = localReceiptTime,
            subscriptionId = 3,
        )
        assertEquals(1, smsProvider.rows.size)
        val row = smsProvider.rows.values.first()
        assertEquals(localReceiptTime, row.getAsLong(Telephony.Sms.DATE))
        assertEquals(smscSkewedTime, row.getAsLong(Telephony.Sms.DATE_SENT))
        assertEquals(3, row.getAsInteger(Telephony.Sms.SUBSCRIPTION_ID))
    }

    @Test
    fun multipartSmsPartialFailureIsNotOverwrittenByLaterSuccess() {
        val uri = context.contentResolver.insert(
            Telephony.Sms.Sent.CONTENT_URI,
            ContentValues().apply {
                put(Telephony.Sms.THREAD_ID, 2L)
                put(Telephony.Sms.ADDRESS, "+447700900142")
                put(Telephony.Sms.BODY, "Long multipart SMS")
                put(Telephony.Sms.DATE, nowMillis)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
            },
        )!!
        val smsId = ContentUris.parseId(uri)
        store.putDeliveryStatus(MessagesDeletedStore.smsKey(smsId), DeliveryState.Sending, nowMillis)

        // Part 0 fails, then part 1 succeeds -> MUST stay Failed
        repo.recordSmsSentResult(smsId, success = false, partIndex = 0, partCount = 2)
        assertEquals(DeliveryState.Failed, store.getDeliveryStatus(MessagesDeletedStore.smsKey(smsId))?.state)
        assertEquals(Telephony.Sms.MESSAGE_TYPE_FAILED, smsProvider.rows[smsId]?.getAsInteger(Telephony.Sms.TYPE))

        repo.recordSmsSentResult(smsId, success = true, partIndex = 1, partCount = 2)
        assertEquals(DeliveryState.Failed, store.getDeliveryStatus(MessagesDeletedStore.smsKey(smsId))?.state)
        // Delivered callback for another part must also never overwrite Failed
        repo.recordSmsDelivered(smsId)
        assertEquals(DeliveryState.Failed, store.getDeliveryStatus(MessagesDeletedStore.smsKey(smsId))?.state)
    }

    @Test
    fun receiversAndRespondViaMessageServiceDispatchWorkOffMainThread() {
        val dispatched = AtomicInteger(0)
        val recordingExecutor = Executor { r ->
            dispatched.incrementAndGet()
            r.run()
        }
        MessagesExecutors.executorOverride = recordingExecutor

        val statusReceiver = SmsStatusReceiver()
        statusReceiver.onReceive(
            context,
            Intent(SmsStatusReceiver.ACTION_SMS_SENT).apply {
                putExtra(SmsStatusReceiver.EXTRA_MESSAGE_ID, 123L)
            },
        )
        assertEquals(1, dispatched.get())

        val flushReceiver = QueueFlushReceiver()
        flushReceiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(2, dispatched.get())

        val svc = Robolectric.setupService(RespondViaMessageService::class.java)
        svc.onStartCommand(
            Intent(TelephonyManager.ACTION_RESPOND_VIA_MESSAGE, Uri.parse("smsto:+447700900142")).apply {
                putExtra(Intent.EXTRA_TEXT, "Can't talk now.")
            },
            0,
            1,
        )
        assertEquals(3, dispatched.get())
    }

    @Test
    fun providerWriteFailureAbortsSendAndNeverFabricatesIdsOrThreadOne() {
        // 1. Outgoing SMS insert failure: returns null, writes no delivery status, does not send.
        smsProvider.failInserts = true
        val failedSms = repo.sendTextMessage("+447700900142", "Must not send")
        assertEquals(null, failedSms)
        assertTrue(store.getAllDeliveryStatuses().isEmpty())
        assertTrue(smsProvider.rows.isEmpty())

        // 2. Incoming SMS insert failure: returns null and posts no notification for fake thread 1.
        val nm = context.getSystemService(android.app.NotificationManager::class.java)!!
        nm.cancelAll()
        val incomingThread = repo.onIncomingSms("+447700900142", "Incoming fail", nowMillis)
        assertEquals(null, incomingThread)
        assertTrue(shadowOf(nm).allNotifications.isEmpty())

        // 3. Outgoing MMS insert failure: returns null, cleans up temp PDU, writes no status or pending MMS.
        smsProvider.failInserts = false
        mmsProvider.failInserts = true
        val failedMms = repo.sendMmsMessage("+447700900142", "MMS fail", emptyList())
        assertEquals(null, failedMms)
        assertTrue(store.getAllDeliveryStatuses().isEmpty())
        assertTrue(store.getPendingMms().isEmpty())
        assertEquals(0, MmsFileProvider.pduDir(context).listFiles()?.size ?: 0)
        assertEquals(0, MmsFileProvider.outboxDir(context).listFiles()?.size ?: 0)

        // 4. Thread resolution failure: findOrPrepareThreadForAddress returns null instead of fake hash/1L.
        mmsProvider.failInserts = false
        threadsProvider.failQueries = true
        assertEquals(null, repo.findOrPrepareThreadForAddress("+447700900999"))
    }

    // ---- Lightweight in-memory TelephonyProvider test doubles ----

    private class FakeMmsSmsThreadsProvider : ContentProvider() {
        private val threadIds = LinkedHashMap<String, Long>()
        private var nextId = 100L
        var failQueries = false
        override fun onCreate(): Boolean = true
        override fun query(uri: Uri, projection: Array<out String>?, sel: String?, args: Array<out String>?, sort: String?): Cursor {
            if (failQueries) throw SecurityException("Simulated mms-sms failure")
            val recipients = uri.getQueryParameters("recipient").sorted().joinToString(",")
            val id = threadIds.getOrPut(recipients) { nextId++ }
            val cursor = MatrixCursor(arrayOf("_id"))
            cursor.addRow(arrayOf(id))
            return cursor
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, sel: String?, args: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, sel: String?, args: Array<out String>?): Int = 0
    }

    private class FakeSmsProvider : ContentProvider() {
        val rows = LinkedHashMap<Long, ContentValues>()
        private var nextId = 1L
        var failInserts = false

        override fun onCreate(): Boolean = true

        override fun insert(uri: Uri, values: ContentValues?): Uri? {
            if (failInserts) return null
            val id = nextId++
            val copy = ContentValues(values ?: ContentValues())
            copy.put(Telephony.Sms._ID, id)
            if (!copy.containsKey(Telephony.Sms.THREAD_ID)) {
                copy.put(Telephony.Sms.THREAD_ID, 1L)
            }
            rows[id] = copy
            return ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, id)
        }

        override fun query(uri: Uri, projection: Array<out String>?, sel: String?, args: Array<out String>?, sort: String?): Cursor {
            val cols = projection ?: arrayOf(
                Telephony.Sms._ID, Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.DATE_SENT,
                Telephony.Sms.TYPE, Telephony.Sms.READ, Telephony.Sms.STATUS,
                Telephony.Sms.SUBSCRIPTION_ID, Telephony.Sms.SERVICE_CENTER,
                Telephony.Sms.LOCKED, Telephony.Sms.SEEN, Telephony.Sms.ERROR_CODE,
            )
            val singleId = runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it > 0L }
            val filtered = rows.values.filter { row ->
                when {
                    singleId != null -> row.getAsLong(Telephony.Sms._ID) == singleId
                    sel == "${Telephony.Sms.THREAD_ID} = ?" && args != null ->
                        row.getAsLong(Telephony.Sms.THREAD_ID) == args[0].toLong()
                    sel == "${Telephony.Sms.TYPE} IN (?, ?)" && args != null -> {
                        val t = row.getAsInteger(Telephony.Sms.TYPE)
                        t == args[0].toInt() || t == args[1].toInt()
                    }
                    else -> true
                }
            }.sortedBy { it.getAsLong(Telephony.Sms.DATE) ?: 0L }

            val cursor = MatrixCursor(cols)
            for (row in filtered) {
                cursor.addRow(Array<Any?>(cols.size) { i -> row.get(cols[i]) })
            }
            return cursor
        }

        override fun update(uri: Uri, values: ContentValues?, sel: String?, args: Array<out String>?): Int {
            if (values == null) return 0
            val singleId = runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it > 0L }
            var count = 0
            for (row in rows.values) {
                if (singleId != null && row.getAsLong(Telephony.Sms._ID) != singleId) continue
                row.putAll(values)
                count++
            }
            return count
        }

        override fun delete(uri: Uri, sel: String?, args: Array<out String>?): Int {
            val singleId = runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it > 0L }
            if (singleId != null) return if (rows.remove(singleId) != null) 1 else 0
            if (sel != null && sel.startsWith("${Telephony.Sms._ID} IN") && args != null) {
                val ids = args.map { it.toLong() }.toSet()
                val before = rows.size
                rows.keys.removeAll(ids)
                return before - rows.size
            }
            val before = rows.size
            rows.clear()
            return before
        }

        override fun getType(uri: Uri): String? = null
    }

    private class FakeMmsProvider(private val partDir: File) : ContentProvider() {
        val mmsRows = LinkedHashMap<Long, ContentValues>()
        val addrRows = mutableListOf<Pair<Long, ContentValues>>()
        val partRows = LinkedHashMap<Long, ContentValues>()
        val partBytes = LinkedHashMap<Long, ByteArray>()
        private var nextMmsId = 1L
        private var nextPartId = 1L
        var failInserts = false

        override fun onCreate(): Boolean = true

        override fun insert(uri: Uri, values: ContentValues?): Uri? {
            if (failInserts) return null
            val copy = ContentValues(values ?: ContentValues())
            val segments = uri.pathSegments
            return when {
                segments.size == 2 && segments[1] == "addr" -> {
                    val mmsId = segments[0].toLong()
                    addrRows += mmsId to copy
                    Uri.parse("content://mms/$mmsId/addr/${addrRows.size}")
                }
                segments.size == 2 && segments[1] == "part" -> {
                    val mmsId = segments[0].toLong()
                    val pid = nextPartId++
                    copy.put(Telephony.Mms.Part._ID, pid)
                    copy.put(Telephony.Mms.Part.MSG_ID, mmsId)
                    partRows[pid] = copy
                    Uri.parse("content://mms/part/$pid")
                }
                else -> {
                    val id = nextMmsId++
                    copy.put(Telephony.Mms._ID, id)
                    if (!copy.containsKey(Telephony.Mms.THREAD_ID)) {
                        copy.put(Telephony.Mms.THREAD_ID, 1L)
                    }
                    mmsRows[id] = copy
                    ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, id)
                }
            }
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val partId = ContentUris.parseId(uri)
            val file = File(partDir, "part_$partId.bin")
            if (mode.contains("w")) {
                file.writeBytes(ByteArray(0))
                return object : ParcelFileDescriptor(open(file, MODE_CREATE or MODE_TRUNCATE or MODE_READ_WRITE)) {
                    override fun close() {
                        super.close()
                        partBytes[partId] = file.readBytes()
                    }
                }
            }
            partBytes[partId]?.let { file.writeBytes(it) }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun query(uri: Uri, projection: Array<out String>?, sel: String?, args: Array<out String>?, sort: String?): Cursor {
            val segments = uri.pathSegments
            val cols = projection ?: arrayOf("_id")
            val cursor = MatrixCursor(cols)
            when {
                segments.size == 2 && segments[1] == "addr" -> {
                    val mmsId = segments[0].toLong()
                    for ((id, row) in addrRows) {
                        if (id == mmsId) {
                            cursor.addRow(Array<Any?>(cols.size) { i -> row.get(cols[i]) })
                        }
                    }
                }
                segments.isNotEmpty() && segments[0] == "part" -> {
                    val filterMsgId = if (sel == "${Telephony.Mms.Part.MSG_ID} = ?" && args != null) args[0].toLong() else null
                    for (row in partRows.values) {
                        if (filterMsgId != null && row.getAsLong(Telephony.Mms.Part.MSG_ID) != filterMsgId) continue
                        cursor.addRow(Array<Any?>(cols.size) { i -> row.get(cols[i]) })
                    }
                }
                else -> {
                    val singleId = runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it > 0L }
                    val filterThread = if (sel == "${Telephony.Mms.THREAD_ID} = ?" && args != null) args[0].toLong() else null
                    for (row in mmsRows.values) {
                        if (singleId != null && row.getAsLong(Telephony.Mms._ID) != singleId) continue
                        if (filterThread != null && row.getAsLong(Telephony.Mms.THREAD_ID) != filterThread) continue
                        cursor.addRow(Array<Any?>(cols.size) { i -> row.get(cols[i]) })
                    }
                }
            }
            return cursor
        }

        override fun update(uri: Uri, values: ContentValues?, sel: String?, args: Array<out String>?): Int {
            if (values == null) return 0
            val singleId = runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it > 0L }
            var count = 0
            for (row in mmsRows.values) {
                if (singleId != null && row.getAsLong(Telephony.Mms._ID) != singleId) continue
                row.putAll(values)
                count++
            }
            return count
        }

        override fun delete(uri: Uri, sel: String?, args: Array<out String>?): Int {
            val singleId = runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it > 0L }
            val idsToRemove = when {
                singleId != null -> setOf(singleId)
                sel != null && sel.startsWith("${Telephony.Mms._ID} IN") && args != null -> args.map { it.toLong() }.toSet()
                else -> mmsRows.keys.toSet()
            }
            var removed = 0
            for (id in idsToRemove) {
                if (mmsRows.remove(id) != null) removed++
                addrRows.removeAll { it.first == id }
                val pIds = partRows.values.filter { it.getAsLong(Telephony.Mms.Part.MSG_ID) == id }
                    .map { it.getAsLong(Telephony.Mms.Part._ID) }
                for (pid in pIds) {
                    partRows.remove(pid)
                    partBytes.remove(pid)
                }
            }
            return removed
        }

        override fun getType(uri: Uri): String? = null
    }

    @Test
    fun legacyMessagesPrefsDbAndChannel_migrateOnceAndIdempotently() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()

        // 1. MessagesPrefs SharedPreferences migration.
        ctx.getSharedPreferences(MessagesPrefs.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences(MessagesPrefs.LEGACY_PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("vibrate_enabled", false)
            .commit()
        val migratedPrefs = MessagesPrefs(ctx)
        assertFalse(migratedPrefs.loadState().vibrateEnabled)
        assertTrue(ctx.getSharedPreferences(MessagesPrefs.LEGACY_PREFS_NAME, Context.MODE_PRIVATE).all.isEmpty())
        assertFalse(MessagesPrefs(ctx).loadState().vibrateEnabled)

        // 2. MessagesDeletedStore SQLite DB migration.
        ctx.deleteDatabase(MessagesDeletedStore.DB_NAME)
        val legacyDb = ctx.getDatabasePath(MessagesDeletedStore.LEGACY_DB_NAME)
        legacyDb.parentFile?.mkdirs()
        MessagesDeletedStore(ctx, MessagesDeletedStore.LEGACY_DB_NAME).use { it.writableDatabase }
        assertTrue(legacyDb.exists())
        MessagesDeletedStore(ctx).use { it.readableDatabase }
        assertFalse(legacyDb.exists())
        assertTrue(ctx.getDatabasePath(MessagesDeletedStore.DB_NAME).exists())

        // 3. MessagesNotifier channel migration.
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)!!
        nm.deleteNotificationChannel(MessagesNotifier.CHANNEL_ID)
        nm.createNotificationChannel(
            android.app.NotificationChannel(
                MessagesNotifier.LEGACY_CHANNEL_ID,
                MessagesNotifier.CHANNEL_NAME,
                android.app.NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        MessagesNotifier.ensureChannel(ctx)
        assertNull(nm.getNotificationChannel(MessagesNotifier.LEGACY_CHANNEL_ID))
        assertEquals(
            android.app.NotificationManager.IMPORTANCE_HIGH,
            nm.getNotificationChannel(MessagesNotifier.CHANNEL_ID)!!.importance,
        )
        MessagesNotifier.ensureChannel(ctx)
        assertNull(nm.getNotificationChannel(MessagesNotifier.LEGACY_CHANNEL_ID))
    }
}
