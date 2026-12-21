/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.ContactsContract
import android.provider.OpenableColumns
import android.provider.Settings
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import org.vibeos.messages.receiver.SmsStatusReceiver
import org.vibeos.messages.service.PendingQueueJobService
import java.io.File
import java.util.UUID

/**
 * Production SMS/MMS & Contacts repository backed by AOSP `TelephonyProvider`, `SmsManager`,
 * `ContactsContract`, and [MessagesDeletedStore] (private soft-deleted archive, honest delivery
 * status, multipart send tracking, and offline MMS / download retry queues).
 */
class MessagesRepository(
    private val context: Context,
    private val deletedStore: MessagesDeletedStore = MessagesDeletedStore(context),
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private data class ResolvedContact(
        val displayName: String,
        val lookupUri: String?,
    )

    fun isFlightModeEnabled(): Boolean = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    } catch (_: Exception) {
        false
    }

    /**
     * SMS travels over the cellular network (or Wi-Fi calling when flight mode is off);
     * in flight mode, messages wait honestly until the connection returns.
     */
    fun canSendNow(): Boolean {
        if (isFlightModeEnabled()) return false
        val tm = context.getSystemService(TelephonyManager::class.java)
        if (tm != null && tm.simState == TelephonyManager.SIM_STATE_ABSENT) {
            return false
        }
        val cm = context.getSystemService(ConnectivityManager::class.java)
        if (cm != null) {
            val active = cm.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            if (caps != null && (
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    )
            ) {
                return true
            }
        }
        // Cellular voice/SMS registration can exist even when mobile data is disabled.
        return tm == null || tm.simState == TelephonyManager.SIM_STATE_READY ||
            tm.simState == TelephonyManager.SIM_STATE_UNKNOWN
    }

    /**
     * Completes any soft-delete, legacy OTA migration, or Put-back operation interrupted by a
     * crash or process kill, and removes any unreferenced attachment blob files.
     */
    fun recoverPendingOperations() {
        val pending = deletedStore.getThreadsNeedingRecovery()
        for (record in pending) {
            when (record.state) {
                MessagesDeletedStore.STATE_LEGACY_MIGRATE -> {
                    val archived = captureThreadArchiveFromProvider(
                        threadId = record.originalThreadId,
                        address = record.address,
                        displayName = record.displayName,
                        isAutomated = record.isAutomated,
                        snippet = record.snippet,
                        deletedAtMillis = record.deletedAtMillis,
                        lastMessageMillis = record.lastMessageMillis,
                    )
                    deletedStore.saveArchivedThread(
                        archived.copy(state = MessagesDeletedStore.STATE_PENDING_PROVIDER_DELETE),
                        existingDeletedId = record.deletedId,
                    )
                    deleteArchivedOriginalsFromProvider(archived)
                    deletedStore.updateArchivedThreadState(record.deletedId, MessagesDeletedStore.STATE_DELETED)
                }

                MessagesDeletedStore.STATE_PENDING_PROVIDER_DELETE -> {
                    deleteArchivedOriginalsFromProvider(record)
                    deletedStore.updateArchivedThreadState(record.deletedId, MessagesDeletedStore.STATE_DELETED)
                }

                MessagesDeletedStore.STATE_RESTORING -> {
                    restoreArchivedThreadInternal(record)
                }
            }
        }
        sweepOrphanDeletedPartFiles()
    }

    fun loadAllThreads(): Pair<List<MessageThread>, List<MessageThread>> {
        recoverPendingOperations()

        val statusOverrides = deletedStore.getAllDeliveryStatuses()
        val messagesByThread = LinkedHashMap<Long, MutableList<ChatMessage>>()

        loadSmsMessages(messagesByThread, statusOverrides)
        loadMmsMessages(messagesByThread, statusOverrides)

        val contactCache = HashMap<String, ResolvedContact?>()
        val active = mutableListOf<MessageThread>()

        for ((threadId, msgs) in messagesByThread) {
            if (msgs.isEmpty()) continue
            msgs.sortBy { it.timestampMillis }
            val address = msgs.firstOrNull { it.address.isNotBlank() }?.address ?: continue
            val senderKind = MessagesFormatting.classifySender(address)
            val resolved = if (senderKind == SenderKind.Person) {
                resolveContact(address, contactCache)
            } else {
                null
            }
            val displayName = resolved?.displayName ?: address
            val unread = msgs.any { !it.isMine && !it.isRead }
            active += MessageThread(
                threadId = threadId,
                address = address,
                displayName = displayName,
                senderKind = senderKind,
                messages = msgs,
                unread = unread,
                contactLookupUri = resolved?.lookupUri,
                deletedAtMillis = null,
            )
        }

        val deleted = loadDeletedThreadsFromStore(contactCache)

        active.sortByDescending { it.lastTimestampMillis }
        deleted.sortByDescending { it.deletedAtMillis ?: it.lastTimestampMillis }
        return active to deleted
    }

    fun loadThread(threadId: Long): MessageThread? {
        val (active, deleted) = loadAllThreads()
        return active.firstOrNull { it.threadId == threadId }
            ?: deleted.firstOrNull { it.threadId == threadId }
    }

    private data class PersistedMms(
        val mmsId: Long,
        val threadId: Long,
    )

    private fun resolveThreadIdOrNull(address: String): Long? = try {
        Telephony.Threads.getOrCreateThreadId(context, address).takeIf { it > 0L }
            ?: run {
                Log.e(TAG, "Telephony.Threads.getOrCreateThreadId returned invalid id for $address")
                null
            }
    } catch (e: Throwable) {
        Log.e(TAG, "Telephony.Threads.getOrCreateThreadId failed for $address", e)
        null
    }

    fun findOrPrepareThreadForAddress(address: String): MessageThread? {
        val clean = address.trim()
        if (clean.isEmpty()) return null
        val normalized = MessagesFormatting.normalizeAddress(clean)
        val (active, _) = loadAllThreads()
        active.firstOrNull { MessagesFormatting.normalizeAddress(it.address) == normalized }?.let { return it }

        val threadId = resolveThreadIdOrNull(clean) ?: return null
        val senderKind = MessagesFormatting.classifySender(clean)
        val resolved = if (senderKind == SenderKind.Person) resolveContact(clean, HashMap()) else null
        return MessageThread(
            threadId = threadId,
            address = clean,
            displayName = resolved?.displayName ?: clean,
            senderKind = senderKind,
            messages = emptyList(),
            unread = false,
            contactLookupUri = resolved?.lookupUri,
        )
    }

    fun loadContacts(): List<ContactEntry> {
        val entries = mutableListOf<ContactEntry>()
        val seen = HashSet<String>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone._ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL,
            ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
        )
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1)?.trim().orEmpty()
                    val number = c.getString(2)?.trim().orEmpty()
                    if (name.isEmpty() || number.isEmpty()) continue
                    val dedupeKey = "${name.lowercase()}|${MessagesFormatting.normalizeAddress(number)}"
                    if (!seen.add(dedupeKey)) continue
                    val type = c.getInt(3)
                    val customLabel = c.getString(4)
                    val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                        context.resources,
                        type,
                        customLabel,
                    )?.toString()
                    val lookupKey = c.getString(5)
                    val contactId = c.getLong(6)
                    val lookupUri = if (!lookupKey.isNullOrBlank()) {
                        ContactsContract.Contacts.getLookupUri(contactId, lookupKey)?.toString()
                    } else {
                        null
                    }
                    entries += ContactEntry(
                        id = id,
                        displayName = name,
                        phoneNumber = number,
                        label = label,
                        lookupUri = lookupUri,
                    )
                }
            }
        }
        return entries
    }

    /** Marks unread SMS and MMS in [threadId] as read. Returns true if any row changed. */
    fun markThreadRead(threadId: Long): Boolean {
        val values = ContentValues().apply {
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
        }
        val smsUpdated = runCatching {
            context.contentResolver.update(
                Telephony.Sms.CONTENT_URI,
                values,
                "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0",
                arrayOf(threadId.toString()),
            )
        }.getOrDefault(0)
        val mmsValues = ContentValues().apply {
            put(Telephony.Mms.READ, 1)
            put(Telephony.Mms.SEEN, 1)
        }
        val mmsUpdated = runCatching {
            context.contentResolver.update(
                Telephony.Mms.CONTENT_URI,
                mmsValues,
                "${Telephony.Mms.THREAD_ID} = ? AND ${Telephony.Mms.READ} = 0",
                arrayOf(threadId.toString()),
            )
        }.getOrDefault(0)
        MessagesNotifier.cancelThreadNotification(context, threadId)
        return smsUpdated > 0 || mmsUpdated > 0
    }

    /**
     * Sends an SMS (or queues it honestly in `Telephony.Sms.Outbox` as "Waiting for connection"
     * and schedules [PendingQueueJobService] when offline / in flight mode).
     */
    fun sendTextMessage(
        address: String,
        text: String,
        subscriptionId: Int = SubscriptionManager.INVALID_SUBSCRIPTION_ID,
    ): ChatMessage? {
        val cleanAddress = address.trim()
        val cleanText = text.trim()
        if (cleanAddress.isEmpty() || cleanText.isEmpty()) return null

        val now = clock()
        val canSend = canSendNow()
        val initialState = if (canSend) DeliveryState.Sending else DeliveryState.WaitingForConnection
        val boxUri = if (canSend) Telephony.Sms.Sent.CONTENT_URI else Telephony.Sms.Outbox.CONTENT_URI
        val smsType = if (canSend) Telephony.Sms.MESSAGE_TYPE_SENT else Telephony.Sms.MESSAGE_TYPE_OUTBOX

        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, cleanAddress)
            put(Telephony.Sms.BODY, cleanText)
            put(Telephony.Sms.DATE, now)
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
            put(Telephony.Sms.TYPE, smsType)
            put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_PENDING)
            if (subscriptionId >= 0) {
                put(Telephony.Sms.SUBSCRIPTION_ID, subscriptionId)
            }
        }
        val insertedUri = try {
            context.contentResolver.insert(boxUri, values)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to persist outgoing SMS into $boxUri for $cleanAddress", e)
            return null
        }
        if (insertedUri == null) {
            Log.e(TAG, "TelephonyProvider returned null URI persisting outgoing SMS into $boxUri for $cleanAddress")
            return null
        }
        val smsId = try {
            ContentUris.parseId(insertedUri).takeIf { it > 0L }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to parse SMS ID from inserted URI $insertedUri", e)
            null
        } ?: run {
            Log.e(TAG, "TelephonyProvider returned invalid SMS ID for URI $insertedUri")
            return null
        }
        val threadId = lookupThreadIdForSms(smsId) ?: resolveThreadIdOrNull(cleanAddress)
        if (threadId == null) {
            Log.e(TAG, "Failed to resolve threadId for persisted SMS id=$smsId; aborting send")
            runCatching {
                context.contentResolver.delete(
                    ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, smsId),
                    null,
                    null,
                )
            }
            return null
        }

        deletedStore.putDeliveryStatus(MessagesDeletedStore.smsKey(smsId), initialState, now)

        if (canSend) {
            dispatchSmsViaManager(smsId, threadId, cleanAddress, cleanText, subscriptionId)
        } else {
            PendingQueueJobService.schedule(context)
        }

        return ChatMessage(
            id = smsId,
            threadId = threadId,
            address = cleanAddress,
            text = cleanText,
            timestampMillis = now,
            isMine = true,
            isRead = true,
            protocol = MessageProtocol.Sms,
            deliveryState = initialState,
            statusTimeMillis = now,
        )
    }

    /**
     * Sends an MMS with optional text and attached content URIs via MmsService, or queues it in
     * `Telephony.Mms.Outbox` + `pending_mms` and schedules [PendingQueueJobService] when offline.
     */
    fun sendMmsMessage(
        address: String,
        text: String,
        attachments: List<MessageAttachment>,
        subscriptionId: Int = SubscriptionManager.INVALID_SUBSCRIPTION_ID,
    ): ChatMessage? {
        val cleanAddress = address.trim()
        val cleanText = text.trim()
        if (cleanAddress.isEmpty() || (cleanText.isEmpty() && attachments.isEmpty())) return null

        val now = clock()
        val outgoingParts = mutableListOf<MmsPduCodec.OutgoingPart>()
        for (att in attachments) {
            val bytes = readBytesForAttachment(Uri.parse(att.contentUri)) ?: continue
            outgoingParts += MmsPduCodec.OutgoingPart(
                contentType = att.mimeType.ifBlank { "application/octet-stream" },
                fileName = att.displayName.ifBlank { "attachment" },
                data = bytes,
            )
        }

        val txId = "vibe-${UUID.randomUUID().toString().take(12)}"
        val pdu = MmsPduCodec.encodeSendReq(
            transactionId = txId,
            recipients = listOf(cleanAddress),
            text = cleanText.takeIf { it.isNotEmpty() },
            attachments = outgoingParts,
            nowMillis = now,
        )

        val canSend = canSendNow()
        val pduName = "$txId.pdu"
        val pduFile = if (canSend) {
            File(MmsFileProvider.pduDir(context), pduName)
        } else {
            File(MmsFileProvider.outboxDir(context), pduName)
        }
        pduFile.writeBytes(pdu)
        val pduUri = if (canSend) MmsFileProvider.pduUri(pduName) else MmsFileProvider.outboxUri(pduName)

        val messageBox = if (canSend) Telephony.Mms.MESSAGE_BOX_SENT else Telephony.Mms.MESSAGE_BOX_OUTBOX
        val persisted = insertLocalMms(
            address = cleanAddress,
            text = cleanText,
            attachments = outgoingParts,
            isIncoming = false,
            messageBox = messageBox,
            timestampMillis = now,
            subscriptionId = subscriptionId,
        )
        if (persisted == null) {
            Log.e(TAG, "Failed to persist outgoing MMS for $cleanAddress; aborting send")
            pduFile.delete()
            return null
        }
        val mmsId = persisted.mmsId
        val threadId = persisted.threadId

        val state = if (canSend) DeliveryState.Sending else DeliveryState.WaitingForConnection
        deletedStore.putDeliveryStatus(MessagesDeletedStore.mmsKey(mmsId), state, now)

        if (canSend) {
            dispatchMmsViaManager(mmsId, pduName, pduUri, subscriptionId)
        } else {
            deletedStore.enqueuePendingMms(
                MessagesDeletedStore.PendingMmsRecord(
                    mmsId = mmsId,
                    pduFileName = pduName,
                    subscriptionId = subscriptionId,
                    createdAtMillis = now,
                ),
            )
            PendingQueueJobService.schedule(context)
        }

        return ChatMessage(
            id = -mmsId,
            threadId = threadId,
            address = cleanAddress,
            text = cleanText,
            timestampMillis = now,
            isMine = true,
            isRead = true,
            protocol = MessageProtocol.Mms,
            deliveryState = state,
            statusTimeMillis = now,
            attachments = attachments,
        )
    }

    /**
     * Flushes queued "Waiting for connection" SMS from `Telephony.Sms.Outbox` and queued outgoing
     * MMS from `Telephony.Mms.Outbox` + `pending_mms` once connectivity is back.
     */
    fun flushPendingMessages(): Int {
        if (!canSendNow()) {
            if (hasPendingWork()) PendingQueueJobService.schedule(context)
            return 0
        }
        var flushed = 0

        // 1. Flush pending SMS directly from Telephony.Sms (OUTBOX / QUEUED)
        val outboxSms = loadOutboxSms()
        for (sms in outboxSms) {
            deletedStore.putDeliveryStatus(
                MessagesDeletedStore.smsKey(sms.id),
                DeliveryState.Sending,
                clock(),
            )
            runCatching {
                val values = ContentValues().apply {
                    put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
                }
                context.contentResolver.update(
                    ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, sms.id),
                    values,
                    null,
                    null,
                )
            }
            dispatchSmsViaManager(sms.id, sms.threadId, sms.address, sms.body, sms.subscriptionId)
            flushed++
        }

        // 2. Flush pending outgoing MMS
        val pendingMms = deletedStore.getPendingMms()
        for (item in pendingMms) {
            deletedStore.removePendingMms(item.mmsId)
            val pduFile = File(MmsFileProvider.outboxDir(context), item.pduFileName)
            val fallbackFile = File(MmsFileProvider.pduDir(context), item.pduFileName)
            val pduUri = when {
                pduFile.isFile -> MmsFileProvider.outboxUri(item.pduFileName)
                fallbackFile.isFile -> MmsFileProvider.pduUri(item.pduFileName)
                else -> null
            }
            if (!mmsRowExistsInOutbox(item.mmsId)) {
                pduFile.delete()
                fallbackFile.delete()
                continue
            }
            if (pduUri == null) {
                recordMmsSentResult(item.mmsId, success = false, pduFileName = item.pduFileName)
                continue
            }
            deletedStore.putDeliveryStatus(
                MessagesDeletedStore.mmsKey(item.mmsId),
                DeliveryState.Sending,
                clock(),
            )
            runCatching {
                val values = ContentValues().apply {
                    put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_SENT)
                }
                context.contentResolver.update(
                    ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, item.mmsId),
                    values,
                    null,
                    null,
                )
            }
            dispatchMmsViaManager(item.mmsId, item.pduFileName, pduUri, item.subscriptionId)
            flushed++
        }

        if (!hasPendingWork()) {
            PendingQueueJobService.cancel(context)
        }
        return flushed
    }

    /** Retries transiently failed incoming MMS downloads queued in [MessagesDeletedStore]. */
    fun retryPendingMmsDownloads(): Int {
        if (!canSendNow()) return 0
        val pending = deletedStore.getPendingMmsDownloads()
        var started = 0
        for (item in pending) {
            if (item.attempts >= MAX_MMS_DOWNLOAD_RETRIES) {
                deletedStore.removePendingMmsDownload(item.id)
                continue
            }
            val launched = startMmsDownload(
                contentLocation = item.contentLocation,
                senderAddress = item.senderAddress,
                transactionId = item.transactionId,
                downloadId = item.id,
                subscriptionId = item.subscriptionId,
            )
            if (launched) started++
        }
        return started
    }

    fun hasPendingWork(): Boolean =
        loadOutboxSms().isNotEmpty() ||
            deletedStore.getPendingMms().isNotEmpty() ||
            deletedStore.getPendingMmsDownloads().isNotEmpty()

    /**
     * Inserts an incoming SMS from `SMS_DELIVER`, storing local receipt time in `DATE`,
     * carrier SMSC time in `DATE_SENT`, and DSDA `SUBSCRIPTION_ID` when supplied, then posts a notification.
     */
    fun onIncomingSms(
        address: String,
        body: String,
        timestampMillis: Long,
        receivedAtMillis: Long = clock(),
        subscriptionId: Int = SubscriptionManager.INVALID_SUBSCRIPTION_ID,
    ): Long? {
        val cleanAddress = address.trim()
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, cleanAddress)
            put(Telephony.Sms.BODY, body)
            put(Telephony.Sms.DATE, receivedAtMillis)
            put(Telephony.Sms.DATE_SENT, timestampMillis)
            put(Telephony.Sms.READ, 0)
            put(Telephony.Sms.SEEN, 0)
            put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
            if (subscriptionId >= 0) {
                put(Telephony.Sms.SUBSCRIPTION_ID, subscriptionId)
            }
        }
        val insertedUri = try {
            context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to persist incoming SMS from $cleanAddress into TelephonyProvider", e)
            return null
        }
        if (insertedUri == null) {
            Log.e(TAG, "TelephonyProvider returned null URI for incoming SMS from $cleanAddress")
            return null
        }
        val smsId = try {
            ContentUris.parseId(insertedUri).takeIf { it > 0L }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to parse SMS ID from incoming URI $insertedUri", e)
            null
        } ?: run {
            Log.e(TAG, "TelephonyProvider returned invalid SMS ID for incoming URI $insertedUri")
            return null
        }
        val threadId = lookupThreadIdForSms(smsId) ?: resolveThreadIdOrNull(cleanAddress)
        if (threadId == null) {
            Log.e(TAG, "Failed to resolve threadId for incoming SMS id=$smsId; skipping notification")
            return null
        }

        val senderKind = MessagesFormatting.classifySender(cleanAddress)
        val displayName = if (senderKind == SenderKind.Person) {
            resolveContact(cleanAddress, HashMap())?.displayName ?: cleanAddress
        } else {
            cleanAddress
        }

        MessagesNotifier.notifyIncomingMessage(
            context = context,
            threadId = threadId,
            address = cleanAddress,
            displayName = displayName,
            senderKind = senderKind,
            body = body,
            timestampMillis = receivedAtMillis,
        )
        return threadId
    }

    /** Handles an incoming `WAP_PUSH_DELIVER` MMS notification by requesting download via MmsService. */
    fun onIncomingMmsWapPush(
        pdu: ByteArray,
        subscriptionId: Int = SubscriptionManager.INVALID_SUBSCRIPTION_ID,
    ): Boolean {
        val ind = MmsPduCodec.parseNotificationInd(pdu) ?: return false
        if (!canSendNow()) {
            deletedStore.upsertPendingMmsDownload(
                MessagesDeletedStore.PendingMmsDownloadRecord(
                    contentLocation = ind.contentLocation,
                    senderAddress = ind.from,
                    transactionId = ind.transactionId,
                    subscriptionId = subscriptionId,
                    attempts = 0,
                    createdAtMillis = clock(),
                ),
            )
            PendingQueueJobService.schedule(context)
            return true
        }
        val launched = startMmsDownload(
            contentLocation = ind.contentLocation,
            senderAddress = ind.from,
            transactionId = ind.transactionId,
            downloadId = -1L,
            subscriptionId = subscriptionId,
        )
        if (!launched) {
            deletedStore.upsertPendingMmsDownload(
                MessagesDeletedStore.PendingMmsDownloadRecord(
                    contentLocation = ind.contentLocation,
                    senderAddress = ind.from,
                    transactionId = ind.transactionId,
                    subscriptionId = subscriptionId,
                    attempts = 1,
                    createdAtMillis = clock(),
                ),
            )
            PendingQueueJobService.schedule(context, minLatencyMillis = RETRY_BASE_DELAY_MILLIS)
        }
        return launched
    }

    /**
     * Handles completion of `ACTION_MMS_DOWNLOADED`: always deletes the temp `.pdu` file, stores
     * decoded parts on success, or schedules a bounded retry via [PendingQueueJobService] on failure.
     */
    fun onMmsDownloadResult(
        fileName: String?,
        contentLocation: String?,
        fallbackSender: String?,
        downloadId: Long = -1L,
        subscriptionId: Int = SubscriptionManager.INVALID_SUBSCRIPTION_ID,
        success: Boolean,
    ): Long? {
        val file = fileName?.takeIf { it.isNotBlank() }?.let { File(MmsFileProvider.pduDir(context), it) }
        val bytes = try {
            if (success && file != null && file.isFile) {
                runCatching { file.readBytes() }.getOrNull()
            } else {
                null
            }
        } finally {
            file?.delete()
        }

        if (!success) {
            handleFailedMmsDownload(
                contentLocation = contentLocation,
                fallbackSender = fallbackSender,
                downloadId = downloadId,
                subscriptionId = subscriptionId,
            )
            return null
        }

        if (downloadId > 0L) {
            deletedStore.removePendingMmsDownload(downloadId)
        } else if (!contentLocation.isNullOrBlank()) {
            deletedStore.removePendingMmsDownloadByLocation(contentLocation)
        }

        if (bytes == null) return null

        val retrieved = MmsPduCodec.parseRetrieveConf(bytes, fallbackNowMillis = clock()) ?: return null
        val sender = retrieved.from?.takeIf { it.isNotBlank() } ?: fallbackSender ?: "Unknown"
        val textParts = retrieved.parts.mapNotNull { it.textOrNull()?.trim() }.filter { it.isNotEmpty() }
        val text = textParts.joinToString("\n")
        val binaryParts = retrieved.parts.filter { it.textOrNull() == null }
            .mapIndexed { idx, part ->
                val ext = extensionForMime(part.contentType)
                val safeName = sanitizeFileName(part.fileName ?: "attachment_${idx + 1}.$ext")
                MmsPduCodec.OutgoingPart(part.contentType, safeName, part.data)
            }

        val persisted = insertLocalMms(
            address = sender,
            text = text,
            attachments = binaryParts,
            isIncoming = true,
            messageBox = Telephony.Mms.MESSAGE_BOX_INBOX,
            timestampMillis = retrieved.dateMillis,
            subscriptionId = subscriptionId,
        )
        if (persisted == null) {
            Log.e(TAG, "Failed to persist downloaded MMS from $sender; skipping notification")
            return null
        }
        val threadId = persisted.threadId

        val senderKind = MessagesFormatting.classifySender(sender)
        val displayName = if (senderKind == SenderKind.Person) {
            resolveContact(sender, HashMap())?.displayName ?: sender
        } else {
            sender
        }
        val preview = text.ifBlank {
            when (binaryParts.size) {
                0 -> "Multimedia message"
                1 -> if (binaryParts.first().contentType.startsWith("image/")) "Photo" else binaryParts.first().fileName
                else -> "${binaryParts.size} attachments"
            }
        }
        MessagesNotifier.notifyIncomingMessage(
            context = context,
            threadId = threadId,
            address = sender,
            displayName = displayName,
            senderKind = senderKind,
            body = preview,
            timestampMillis = retrieved.dateMillis,
        )
        return threadId
    }

    /** Backwards-compatible wrapper for callers invoking success path directly. */
    fun onMmsDownloaded(fileName: String, fallbackSender: String?): Long? =
        onMmsDownloadResult(
            fileName = fileName,
            contentLocation = null,
            fallbackSender = fallbackSender,
            success = true,
        )

    fun recordSmsSentResult(
        smsId: Long,
        success: Boolean,
        partIndex: Int = 0,
        partCount: Int = 1,
    ) {
        val now = clock()
        val key = MessagesDeletedStore.smsKey(smsId)
        val existing = deletedStore.getDeliveryStatus(key)?.state

        if (partCount > 1) {
            val outcome = deletedStore.recordSmsPartSentResult(smsId, partIndex, partCount, success)
            when (outcome) {
                MessagesFormatting.MultipartSendOutcome.InProgress -> {
                    // Keep Sending (or Failed if an earlier part already failed).
                }
                MessagesFormatting.MultipartSendOutcome.AllSent -> {
                    if (existing != DeliveryState.Failed) {
                        deletedStore.putDeliveryStatus(key, DeliveryState.Sent, now)
                    }
                }
                MessagesFormatting.MultipartSendOutcome.Failed -> {
                    deletedStore.putDeliveryStatus(key, DeliveryState.Failed, now)
                    markSmsProviderFailed(smsId)
                }
            }
            return
        }

        val nextState = if (success) DeliveryState.Sent else DeliveryState.Failed
        deletedStore.putDeliveryStatus(key, nextState, now)
        if (!success) {
            markSmsProviderFailed(smsId)
        }
    }

    fun recordSmsDelivered(smsId: Long) {
        val key = MessagesDeletedStore.smsKey(smsId)
        if (deletedStore.getDeliveryStatus(key)?.state == DeliveryState.Failed) {
            return
        }
        val now = clock()
        deletedStore.putDeliveryStatus(key, DeliveryState.Delivered, now)
        runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_COMPLETE)
            }
            context.contentResolver.update(
                ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, smsId),
                values,
                null,
                null,
            )
        }
    }

    fun recordMmsSentResult(mmsId: Long, success: Boolean, pduFileName: String?) {
        if (!pduFileName.isNullOrBlank()) {
            File(MmsFileProvider.pduDir(context), pduFileName).delete()
            File(MmsFileProvider.outboxDir(context), pduFileName).delete()
        }
        val now = clock()
        deletedStore.putDeliveryStatus(
            MessagesDeletedStore.mmsKey(mmsId),
            if (success) DeliveryState.Sent else DeliveryState.Failed,
            now,
        )
        if (!success) {
            runCatching {
                val values = ContentValues().apply {
                    put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_FAILED)
                }
                context.contentResolver.update(
                    ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, mmsId),
                    values,
                    null,
                    null,
                )
            }
        }
    }

    /**
     * 1-step reversible Delete: crash-safely moves the entire conversation (all SMS fields, MMS
     * fields, addresses, and binary parts) OUT of `TelephonyProvider` into VibeMessages' private
     * store so other SMS apps and `READ_SMS` holders cannot see it until Put back or Erase.
     *
     * Crash-safety order:
     *  1. Copy all rows + binary MMS part streams into private store (`STATE_PENDING_PROVIDER_DELETE`).
     *  2. Delete the archived row IDs from `TelephonyProvider`.
     *  3. Transition private record to `STATE_DELETED`.
     */
    fun softDeleteThread(thread: MessageThread, nowMillis: Long = clock()): Long {
        val archived = captureThreadArchiveFromProvider(
            threadId = thread.threadId,
            address = thread.address,
            displayName = thread.displayName,
            isAutomated = thread.senderKind == SenderKind.Machine,
            snippet = MessagesFormatting.formatThreadPreview(thread.lastMessage),
            deletedAtMillis = nowMillis,
            lastMessageMillis = thread.lastTimestampMillis,
        )

        val deletedId = deletedStore.saveArchivedThread(
            archived.copy(state = MessagesDeletedStore.STATE_PENDING_PROVIDER_DELETE),
        )

        deleteArchivedOriginalsFromProvider(archived)
        deletedStore.updateArchivedThreadState(deletedId, MessagesDeletedStore.STATE_DELETED)
        MessagesNotifier.cancelThreadNotification(context, thread.threadId)
        return deletedId
    }

    /**
     * Restores a soft-deleted thread losslessly back into `TelephonyProvider` (all SMS/MMS fields,
     * binary parts, and thread grouping). Crash-safe: tracks per-row `restored_provider_id` and
     * only removes the private archive once every row is inserted into `TelephonyProvider`.
     */
    fun restoreThread(deletedId: Long): Boolean {
        val initial = deletedStore.getArchivedThread(deletedId) ?: return false
        if (initial.state == MessagesDeletedStore.STATE_PENDING_PROVIDER_DELETE ||
            initial.state == MessagesDeletedStore.STATE_LEGACY_MIGRATE
        ) {
            recoverPendingOperations()
            val refreshed = deletedStore.getArchivedThread(deletedId) ?: return false
            return restoreArchivedThreadInternal(refreshed)
        }
        return restoreArchivedThreadInternal(initial)
    }

    /** 2-step permanent Erase: permanently deletes all conversations in VibeMessages' private Deleted store. */
    fun eraseAllDeletedThreads(): Int {
        recoverPendingOperations()
        val (count, blobs) = deletedStore.clearAllArchivedThreads()
        deleteDeletedPartFiles(blobs)
        sweepOrphanDeletedPartFiles()
        return count
    }

    /** Resolves metadata for a shared attachment URI (e.g. from VibePhotos or VibeFiles). */
    fun describeAttachmentUri(uri: Uri, fallbackMime: String?): MessageAttachment {
        val cr = context.contentResolver
        val mime = cr.getType(uri) ?: fallbackMime ?: "application/octet-stream"
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "attachment"
        var size = -1L
        runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.takeIf { it.isNotBlank() }?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        return MessageAttachment(
            id = UUID.randomUUID().toString(),
            contentUri = uri.toString(),
            mimeType = mime,
            displayName = name,
            sizeBytes = size,
        )
    }

    // ---- Private archive & restore helpers ----

    private fun captureThreadArchiveFromProvider(
        threadId: Long,
        address: String,
        displayName: String,
        isAutomated: Boolean,
        snippet: String,
        deletedAtMillis: Long,
        lastMessageMillis: Long,
    ): MessagesDeletedStore.ArchivedThreadRecord {
        val statusOverrides = deletedStore.getAllDeliveryStatuses()
        val archivedSms = queryFullSmsForThread(threadId, statusOverrides)
        val archivedMms = queryFullMmsForThread(threadId, statusOverrides)
        return MessagesDeletedStore.ArchivedThreadRecord(
            originalThreadId = threadId,
            address = address,
            displayName = displayName,
            isAutomated = isAutomated,
            snippet = snippet,
            deletedAtMillis = deletedAtMillis,
            lastMessageMillis = lastMessageMillis,
            state = MessagesDeletedStore.STATE_PENDING_PROVIDER_DELETE,
            smsMessages = archivedSms,
            mmsMessages = archivedMms,
        )
    }

    private fun queryFullSmsForThread(
        threadId: Long,
        statusOverrides: Map<String, MessagesDeletedStore.DeliveryStatusRecord>,
    ): List<MessagesDeletedStore.ArchivedSmsRecord> {
        val out = mutableListOf<MessagesDeletedStore.ArchivedSmsRecord>()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.PERSON,
            Telephony.Sms.DATE,
            Telephony.Sms.DATE_SENT,
            Telephony.Sms.PROTOCOL,
            Telephony.Sms.READ,
            Telephony.Sms.STATUS,
            Telephony.Sms.TYPE,
            Telephony.Sms.REPLY_PATH_PRESENT,
            Telephony.Sms.SUBJECT,
            Telephony.Sms.BODY,
            Telephony.Sms.SERVICE_CENTER,
            Telephony.Sms.LOCKED,
            Telephony.Sms.SUBSCRIPTION_ID,
            Telephony.Sms.ERROR_CODE,
            Telephony.Sms.SEEN,
        )
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId.toString()),
                "${Telephony.Sms.DATE} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val origId = c.longOrDefault(Telephony.Sms._ID, 0L)
                    if (origId <= 0L) continue
                    val override = statusOverrides[MessagesDeletedStore.smsKey(origId)]
                    out += MessagesDeletedStore.ArchivedSmsRecord(
                        origSmsId = origId,
                        address = c.stringOrNull(Telephony.Sms.ADDRESS)?.trim().orEmpty(),
                        person = c.longOrNull(Telephony.Sms.PERSON),
                        dateMillis = c.longOrDefault(Telephony.Sms.DATE, 0L),
                        dateSentMillis = c.longOrDefault(Telephony.Sms.DATE_SENT, 0L),
                        protocol = c.intOrNull(Telephony.Sms.PROTOCOL),
                        read = c.intOrDefault(Telephony.Sms.READ, 1),
                        status = c.intOrDefault(Telephony.Sms.STATUS, Telephony.Sms.STATUS_NONE),
                        type = c.intOrDefault(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX),
                        replyPathPresent = c.intOrNull(Telephony.Sms.REPLY_PATH_PRESENT),
                        subject = c.stringOrNull(Telephony.Sms.SUBJECT),
                        body = c.stringOrNull(Telephony.Sms.BODY).orEmpty(),
                        serviceCenter = c.stringOrNull(Telephony.Sms.SERVICE_CENTER),
                        locked = c.intOrDefault(Telephony.Sms.LOCKED, 0),
                        subscriptionId = c.intOrDefault(Telephony.Sms.SUBSCRIPTION_ID, -1),
                        errorCode = c.intOrDefault(Telephony.Sms.ERROR_CODE, 0),
                        seen = c.intOrDefault(Telephony.Sms.SEEN, 1),
                        deliveryState = override?.state,
                        statusTimeMillis = override?.statusTimeMillis,
                    )
                }
            }
        }
        return out
    }

    private fun queryFullMmsForThread(
        threadId: Long,
        statusOverrides: Map<String, MessagesDeletedStore.DeliveryStatusRecord>,
    ): List<MessagesDeletedStore.ArchivedMmsRecord> {
        val out = mutableListOf<MessagesDeletedStore.ArchivedMmsRecord>()
        val projection = arrayOf(
            Telephony.Mms._ID,
            Telephony.Mms.DATE,
            Telephony.Mms.DATE_SENT,
            Telephony.Mms.MESSAGE_BOX,
            Telephony.Mms.READ,
            Telephony.Mms.MESSAGE_ID,
            Telephony.Mms.SUBJECT,
            Telephony.Mms.SUBJECT_CHARSET,
            Telephony.Mms.CONTENT_TYPE,
            Telephony.Mms.CONTENT_LOCATION,
            Telephony.Mms.EXPIRY,
            Telephony.Mms.MESSAGE_CLASS,
            Telephony.Mms.MESSAGE_TYPE,
            Telephony.Mms.MMS_VERSION,
            Telephony.Mms.MESSAGE_SIZE,
            Telephony.Mms.PRIORITY,
            Telephony.Mms.READ_REPORT,
            Telephony.Mms.REPORT_ALLOWED,
            Telephony.Mms.RESPONSE_STATUS,
            Telephony.Mms.STATUS,
            Telephony.Mms.TRANSACTION_ID,
            Telephony.Mms.DELIVERY_REPORT,
            Telephony.Mms.LOCKED,
            Telephony.Mms.SUBSCRIPTION_ID,
            Telephony.Mms.SEEN,
            Telephony.Mms.TEXT_ONLY,
        )
        runCatching {
            context.contentResolver.query(
                Telephony.Mms.CONTENT_URI,
                projection,
                "${Telephony.Mms.THREAD_ID} = ?",
                arrayOf(threadId.toString()),
                "${Telephony.Mms.DATE} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val origId = c.longOrDefault(Telephony.Mms._ID, 0L)
                    if (origId <= 0L) continue
                    val override = statusOverrides[MessagesDeletedStore.mmsKey(origId)]
                    out += MessagesDeletedStore.ArchivedMmsRecord(
                        origMmsId = origId,
                        dateSeconds = c.longOrDefault(Telephony.Mms.DATE, 0L),
                        dateSentSeconds = c.longOrDefault(Telephony.Mms.DATE_SENT, 0L),
                        messageBox = c.intOrDefault(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_INBOX),
                        read = c.intOrDefault(Telephony.Mms.READ, 1),
                        messageId = c.stringOrNull(Telephony.Mms.MESSAGE_ID),
                        subject = c.stringOrNull(Telephony.Mms.SUBJECT),
                        subjectCharset = c.intOrNull(Telephony.Mms.SUBJECT_CHARSET),
                        contentType = c.stringOrNull(Telephony.Mms.CONTENT_TYPE),
                        contentLocation = c.stringOrNull(Telephony.Mms.CONTENT_LOCATION),
                        expiry = c.longOrNull(Telephony.Mms.EXPIRY),
                        messageClass = c.stringOrNull(Telephony.Mms.MESSAGE_CLASS),
                        messageType = c.intOrNull(Telephony.Mms.MESSAGE_TYPE),
                        mmsVersion = c.intOrNull(Telephony.Mms.MMS_VERSION),
                        messageSize = c.longOrNull(Telephony.Mms.MESSAGE_SIZE),
                        priority = c.intOrNull(Telephony.Mms.PRIORITY),
                        readReport = c.intOrNull(Telephony.Mms.READ_REPORT),
                        reportAllowed = c.intOrNull(Telephony.Mms.REPORT_ALLOWED),
                        responseStatus = c.intOrNull(Telephony.Mms.RESPONSE_STATUS),
                        status = c.intOrNull(Telephony.Mms.STATUS),
                        transactionId = c.stringOrNull(Telephony.Mms.TRANSACTION_ID),
                        deliveryReport = c.intOrNull(Telephony.Mms.DELIVERY_REPORT),
                        locked = c.intOrDefault(Telephony.Mms.LOCKED, 0),
                        subscriptionId = c.intOrDefault(Telephony.Mms.SUBSCRIPTION_ID, -1),
                        seen = c.intOrDefault(Telephony.Mms.SEEN, 1),
                        textOnly = c.intOrDefault(Telephony.Mms.TEXT_ONLY, 0),
                        deliveryState = override?.state,
                        statusTimeMillis = override?.statusTimeMillis,
                        addresses = queryAllMmsAddresses(origId),
                        parts = archiveMmsParts(origId),
                    )
                }
            }
        }
        return out
    }

    private fun queryAllMmsAddresses(mmsId: Long): List<MessagesDeletedStore.ArchivedMmsAddrRecord> {
        val out = mutableListOf<MessagesDeletedStore.ArchivedMmsAddrRecord>()
        runCatching {
            context.contentResolver.query(
                Uri.parse("content://mms/$mmsId/addr"),
                arrayOf(
                    Telephony.Mms.Addr.ADDRESS,
                    Telephony.Mms.Addr.TYPE,
                    Telephony.Mms.Addr.CHARSET,
                ),
                null,
                null,
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val addr = c.stringOrNull(Telephony.Mms.Addr.ADDRESS) ?: continue
                    out += MessagesDeletedStore.ArchivedMmsAddrRecord(
                        address = addr,
                        type = c.intOrDefault(Telephony.Mms.Addr.TYPE, 137),
                        charset = c.intOrDefault(Telephony.Mms.Addr.CHARSET, 106),
                    )
                }
            }
        }
        return out
    }

    private fun archiveMmsParts(mmsId: Long): List<MessagesDeletedStore.ArchivedMmsPartRecord> {
        val out = mutableListOf<MessagesDeletedStore.ArchivedMmsPartRecord>()
        val partBaseUri = Uri.parse("content://mms/part")
        val blobDir = MmsFileProvider.deletedPartsDir(context)
        runCatching {
            context.contentResolver.query(
                partBaseUri,
                arrayOf(
                    Telephony.Mms.Part._ID,
                    Telephony.Mms.Part.SEQ,
                    Telephony.Mms.Part.CONTENT_TYPE,
                    Telephony.Mms.Part.NAME,
                    Telephony.Mms.Part.CHARSET,
                    Telephony.Mms.Part.CONTENT_DISPOSITION,
                    Telephony.Mms.Part.FILENAME,
                    Telephony.Mms.Part.CONTENT_ID,
                    Telephony.Mms.Part.CONTENT_LOCATION,
                    Telephony.Mms.Part.TEXT,
                ),
                "${Telephony.Mms.Part.MSG_ID} = ?",
                arrayOf(mmsId.toString()),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val partId = c.longOrDefault(Telephony.Mms.Part._ID, 0L)
                    val ct = c.stringOrNull(Telephony.Mms.Part.CONTENT_TYPE).orEmpty()
                    val text = c.stringOrNull(Telephony.Mms.Part.TEXT)
                    var blobFileName: String? = null
                    var sizeBytes = -1L

                    val isTextLike = ct.startsWith("text/", ignoreCase = true) ||
                        ct.equals("application/smil", ignoreCase = true)
                    if (!isTextLike && partId > 0L) {
                        val partUri = ContentUris.withAppendedId(partBaseUri, partId)
                        runCatching {
                            context.contentResolver.openInputStream(partUri)?.use { input ->
                                val name = "part-${UUID.randomUUID()}.bin"
                                val dest = File(blobDir, name)
                                dest.outputStream().use { output ->
                                    input.copyTo(output)
                                }
                                blobFileName = name
                                sizeBytes = dest.length()
                            }
                        }
                    }

                    out += MessagesDeletedStore.ArchivedMmsPartRecord(
                        seq = c.intOrDefault(Telephony.Mms.Part.SEQ, 0),
                        contentType = ct,
                        name = c.stringOrNull(Telephony.Mms.Part.NAME),
                        charset = c.intOrNull(Telephony.Mms.Part.CHARSET),
                        contentDisposition = c.stringOrNull(Telephony.Mms.Part.CONTENT_DISPOSITION),
                        fileName = c.stringOrNull(Telephony.Mms.Part.FILENAME),
                        contentId = c.stringOrNull(Telephony.Mms.Part.CONTENT_ID),
                        contentLocation = c.stringOrNull(Telephony.Mms.Part.CONTENT_LOCATION),
                        text = text,
                        blobFileName = blobFileName,
                        sizeBytes = sizeBytes,
                    )
                }
            }
        }
        return out
    }

    private fun deleteArchivedOriginalsFromProvider(record: MessagesDeletedStore.ArchivedThreadRecord) {
        val smsIds = record.smsMessages.map { it.origSmsId }.filter { it > 0L }
        deleteIdsInChunks(Telephony.Sms.CONTENT_URI, Telephony.Sms._ID, smsIds)
        for (smsId in smsIds) {
            deletedStore.removeDeliveryStatus(MessagesDeletedStore.smsKey(smsId))
            deletedStore.clearSmsPartStatus(smsId)
        }

        val mmsIds = record.mmsMessages.map { it.origMmsId }.filter { it > 0L }
        deleteIdsInChunks(Telephony.Mms.CONTENT_URI, Telephony.Mms._ID, mmsIds)
        for (mmsId in mmsIds) {
            deletedStore.removeDeliveryStatus(MessagesDeletedStore.mmsKey(mmsId))
            val pduFile = deletedStore.removePendingMms(mmsId)
            if (!pduFile.isNullOrBlank()) {
                File(MmsFileProvider.outboxDir(context), pduFile).delete()
                File(MmsFileProvider.pduDir(context), pduFile).delete()
            }
        }
    }

    private fun deleteIdsInChunks(uri: Uri, idColumn: String, ids: List<Long>) {
        if (ids.isEmpty()) return
        for (chunk in ids.chunked(SQLITE_IN_CHUNK_SIZE)) {
            val placeholders = chunk.joinToString(",") { "?" }
            val args = chunk.map { it.toString() }.toTypedArray()
            runCatching {
                context.contentResolver.delete(uri, "$idColumn IN ($placeholders)", args)
            }
        }
    }

    private fun restoreArchivedThreadInternal(record: MessagesDeletedStore.ArchivedThreadRecord): Boolean {
        deletedStore.updateArchivedThreadState(record.deletedId, MessagesDeletedStore.STATE_RESTORING)

        val recipients = collectRestoreRecipients(record)
        val restoredThreadId = try {
            if (recipients.isNotEmpty()) {
                Telephony.Threads.getOrCreateThreadId(context, recipients)
            } else {
                record.originalThreadId
            }
        } catch (e: Throwable) {
            Log.w(TAG, "getOrCreateThreadId failed during restore; using archived threadId=${record.originalThreadId}", e)
            record.originalThreadId
        }

        var restoredAnyOutboxSms = false

        for (sms in record.smsMessages) {
            if (sms.restoredProviderId != null) continue
            val cv = ContentValues().apply {
                put(Telephony.Sms.THREAD_ID, restoredThreadId)
                put(Telephony.Sms.ADDRESS, sms.address)
                if (sms.person != null) put(Telephony.Sms.PERSON, sms.person)
                put(Telephony.Sms.DATE, sms.dateMillis)
                put(Telephony.Sms.DATE_SENT, sms.dateSentMillis)
                if (sms.protocol != null) put(Telephony.Sms.PROTOCOL, sms.protocol)
                put(Telephony.Sms.READ, sms.read)
                put(Telephony.Sms.STATUS, sms.status)
                put(Telephony.Sms.TYPE, sms.type)
                if (sms.replyPathPresent != null) put(Telephony.Sms.REPLY_PATH_PRESENT, sms.replyPathPresent)
                if (sms.subject != null) put(Telephony.Sms.SUBJECT, sms.subject)
                put(Telephony.Sms.BODY, sms.body)
                if (sms.serviceCenter != null) put(Telephony.Sms.SERVICE_CENTER, sms.serviceCenter)
                put(Telephony.Sms.LOCKED, sms.locked)
                if (sms.subscriptionId >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, sms.subscriptionId)
                put(Telephony.Sms.ERROR_CODE, sms.errorCode)
                put(Telephony.Sms.SEEN, sms.seen)
            }
            val inserted = runCatching {
                context.contentResolver.insert(Telephony.Sms.CONTENT_URI, cv)
            }.getOrNull() ?: return false
            val newId = runCatching { ContentUris.parseId(inserted) }.getOrNull() ?: return false
            deletedStore.markArchivedSmsRestored(sms.rowId, newId)
            if (sms.deliveryState != null) {
                deletedStore.putDeliveryStatus(
                    MessagesDeletedStore.smsKey(newId),
                    sms.deliveryState,
                    sms.statusTimeMillis,
                )
            }
            if (sms.type == Telephony.Sms.MESSAGE_TYPE_OUTBOX || sms.type == Telephony.Sms.MESSAGE_TYPE_QUEUED) {
                restoredAnyOutboxSms = true
            }
        }

        val blobDir = MmsFileProvider.deletedPartsDir(context)
        for (mms in record.mmsMessages) {
            if (mms.restoredProviderId != null) continue
            val cv = ContentValues().apply {
                put(Telephony.Mms.THREAD_ID, restoredThreadId)
                put(Telephony.Mms.DATE, mms.dateSeconds)
                put(Telephony.Mms.DATE_SENT, mms.dateSentSeconds)
                put(Telephony.Mms.MESSAGE_BOX, mms.messageBox)
                put(Telephony.Mms.READ, mms.read)
                if (mms.messageId != null) put(Telephony.Mms.MESSAGE_ID, mms.messageId)
                if (mms.subject != null) put(Telephony.Mms.SUBJECT, mms.subject)
                if (mms.subjectCharset != null) put(Telephony.Mms.SUBJECT_CHARSET, mms.subjectCharset)
                if (mms.contentType != null) put(Telephony.Mms.CONTENT_TYPE, mms.contentType)
                if (mms.contentLocation != null) put(Telephony.Mms.CONTENT_LOCATION, mms.contentLocation)
                if (mms.expiry != null) put(Telephony.Mms.EXPIRY, mms.expiry)
                if (mms.messageClass != null) put(Telephony.Mms.MESSAGE_CLASS, mms.messageClass)
                if (mms.messageType != null) put(Telephony.Mms.MESSAGE_TYPE, mms.messageType)
                if (mms.mmsVersion != null) put(Telephony.Mms.MMS_VERSION, mms.mmsVersion)
                if (mms.messageSize != null) put(Telephony.Mms.MESSAGE_SIZE, mms.messageSize)
                if (mms.priority != null) put(Telephony.Mms.PRIORITY, mms.priority)
                if (mms.readReport != null) put(Telephony.Mms.READ_REPORT, mms.readReport)
                if (mms.reportAllowed != null) put(Telephony.Mms.REPORT_ALLOWED, mms.reportAllowed)
                if (mms.responseStatus != null) put(Telephony.Mms.RESPONSE_STATUS, mms.responseStatus)
                if (mms.status != null) put(Telephony.Mms.STATUS, mms.status)
                if (mms.transactionId != null) put(Telephony.Mms.TRANSACTION_ID, mms.transactionId)
                if (mms.deliveryReport != null) put(Telephony.Mms.DELIVERY_REPORT, mms.deliveryReport)
                put(Telephony.Mms.LOCKED, mms.locked)
                if (mms.subscriptionId >= 0) put(Telephony.Mms.SUBSCRIPTION_ID, mms.subscriptionId)
                put(Telephony.Mms.SEEN, mms.seen)
                put(Telephony.Mms.TEXT_ONLY, mms.textOnly)
            }
            val inserted = runCatching {
                context.contentResolver.insert(Telephony.Mms.CONTENT_URI, cv)
            }.getOrNull() ?: return false
            val newMmsId = runCatching { ContentUris.parseId(inserted) }.getOrNull() ?: return false

            for (addr in mms.addresses) {
                val acv = ContentValues().apply {
                    put(Telephony.Mms.Addr.ADDRESS, addr.address)
                    put(Telephony.Mms.Addr.TYPE, addr.type)
                    put(Telephony.Mms.Addr.CHARSET, addr.charset)
                }
                val addrUri = runCatching {
                    context.contentResolver.insert(Uri.parse("content://mms/$newMmsId/addr"), acv)
                }.getOrNull()
                if (addrUri == null) {
                    runCatching {
                        context.contentResolver.delete(ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, newMmsId), null, null)
                    }
                    return false
                }
            }

            for (part in mms.parts) {
                val pcv = ContentValues().apply {
                    put(Telephony.Mms.Part.MSG_ID, newMmsId)
                    put(Telephony.Mms.Part.SEQ, part.seq)
                    put(Telephony.Mms.Part.CONTENT_TYPE, part.contentType)
                    if (part.name != null) put(Telephony.Mms.Part.NAME, part.name)
                    if (part.charset != null) put(Telephony.Mms.Part.CHARSET, part.charset)
                    if (part.contentDisposition != null) put(Telephony.Mms.Part.CONTENT_DISPOSITION, part.contentDisposition)
                    if (part.fileName != null) put(Telephony.Mms.Part.FILENAME, part.fileName)
                    if (part.contentId != null) put(Telephony.Mms.Part.CONTENT_ID, part.contentId)
                    if (part.contentLocation != null) put(Telephony.Mms.Part.CONTENT_LOCATION, part.contentLocation)
                    if (part.text != null) put(Telephony.Mms.Part.TEXT, part.text)
                }
                val partUri = runCatching {
                    context.contentResolver.insert(Uri.parse("content://mms/$newMmsId/part"), pcv)
                }.getOrNull()
                if (partUri == null) {
                    runCatching {
                        context.contentResolver.delete(ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, newMmsId), null, null)
                    }
                    return false
                }

                if (!part.blobFileName.isNullOrBlank()) {
                    val srcFile = File(blobDir, part.blobFileName)
                    if (srcFile.isFile) {
                        val copied = runCatching {
                            context.contentResolver.openOutputStream(partUri)?.use { os ->
                                srcFile.inputStream().use { ins -> ins.copyTo(os) }
                            } != null
                        }.getOrDefault(false)
                        if (!copied) {
                            runCatching {
                                context.contentResolver.delete(ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, newMmsId), null, null)
                            }
                            return false
                        }
                    }
                }
            }

            deletedStore.markArchivedMmsRestored(mms.rowId, newMmsId)
            if (mms.deliveryState != null) {
                deletedStore.putDeliveryStatus(
                    MessagesDeletedStore.mmsKey(newMmsId),
                    mms.deliveryState,
                    mms.statusTimeMillis,
                )
            }
        }

        val blobs = deletedStore.removeArchivedThread(record.deletedId)
        deleteDeletedPartFiles(blobs)
        if (restoredAnyOutboxSms) {
            PendingQueueJobService.schedule(context)
        }
        return true
    }

    private fun collectRestoreRecipients(record: MessagesDeletedStore.ArchivedThreadRecord): Set<String> {
        val recipients = LinkedHashSet<String>()
        for (sms in record.smsMessages) {
            val addr = sms.address.trim()
            if (addr.isNotEmpty()) recipients.add(addr)
        }
        for (mms in record.mmsMessages) {
            val isMine = mms.messageBox != Telephony.Mms.MESSAGE_BOX_INBOX
            val desiredTypes = if (isMine) setOf(151, 130, 129) else setOf(137)
            for (addr in mms.addresses) {
                val clean = addr.address.trim()
                if (clean.isEmpty() || clean.equals("insert-address-token", ignoreCase = true)) continue
                if (addr.type in desiredTypes) recipients.add(clean)
            }
        }
        if (recipients.isEmpty() && record.address.isNotBlank()) {
            recipients.add(record.address.trim())
        }
        return recipients
    }

    private fun loadDeletedThreadsFromStore(
        contactCache: MutableMap<String, ResolvedContact?>,
    ): MutableList<MessageThread> {
        val archivedList = deletedStore.getArchivedThreads(includeNonDeleted = false)
        val out = ArrayList<MessageThread>(archivedList.size)
        for (rec in archivedList) {
            val msgs = mutableListOf<ChatMessage>()
            for (sms in rec.smsMessages) {
                if (sms.type == Telephony.Sms.MESSAGE_TYPE_DRAFT) continue
                val isMine = sms.type != Telephony.Sms.MESSAGE_TYPE_INBOX
                msgs += ChatMessage(
                    id = sms.rowId,
                    threadId = rec.deletedId,
                    address = sms.address,
                    text = sms.body,
                    timestampMillis = sms.dateMillis,
                    isMine = isMine,
                    isRead = true,
                    protocol = MessageProtocol.Sms,
                    deliveryState = sms.deliveryState,
                    statusTimeMillis = sms.statusTimeMillis,
                )
            }
            for (mms in rec.mmsMessages) {
                if (mms.messageBox == Telephony.Mms.MESSAGE_BOX_DRAFTS) continue
                val isMine = mms.messageBox != Telephony.Mms.MESSAGE_BOX_INBOX
                val targetType = if (isMine) 151 else 137
                val addr = mms.addresses.firstOrNull {
                    it.type == targetType && it.address.isNotBlank() &&
                        !it.address.equals("insert-address-token", ignoreCase = true)
                }?.address ?: rec.address
                val dateMillis = if (mms.dateSeconds < 10_000_000_000L) mms.dateSeconds * 1000L else mms.dateSeconds
                val textLines = mutableListOf<String>()
                val attachments = mutableListOf<MessageAttachment>()
                for ((idx, part) in mms.parts.withIndex()) {
                    if (part.contentType.equals("application/smil", ignoreCase = true)) continue
                    if (part.contentType.startsWith("text/plain", ignoreCase = true)) {
                        val t = part.text?.trim().orEmpty()
                        if (t.isNotEmpty()) textLines += t
                    } else if (part.contentType.isNotBlank()) {
                        val name = part.name?.takeIf { it.isNotBlank() }
                            ?: part.fileName?.takeIf { it.isNotBlank() }
                            ?: part.contentLocation?.takeIf { it.isNotBlank() }
                            ?: "attachment_${idx + 1}.${extensionForMime(part.contentType)}"
                        attachments += MessageAttachment(
                            id = "deleted-mms-part-${mms.rowId}-$idx",
                            contentUri = "",
                            mimeType = part.contentType,
                            displayName = name,
                            sizeBytes = part.sizeBytes,
                        )
                    }
                }
                msgs += ChatMessage(
                    id = -mms.rowId,
                    threadId = rec.deletedId,
                    address = addr,
                    text = textLines.joinToString("\n"),
                    timestampMillis = dateMillis,
                    isMine = isMine,
                    isRead = true,
                    protocol = MessageProtocol.Mms,
                    deliveryState = mms.deliveryState,
                    statusTimeMillis = mms.statusTimeMillis,
                    attachments = attachments,
                )
            }
            msgs.sortBy { it.timestampMillis }
            val senderKind = if (rec.isAutomated) SenderKind.Machine else MessagesFormatting.classifySender(rec.address)
            val resolved = if (senderKind == SenderKind.Person) resolveContact(rec.address, contactCache) else null
            val displayName = resolved?.displayName
                ?: rec.displayName.takeIf { it.isNotBlank() }
                ?: rec.address
            out += MessageThread(
                threadId = rec.deletedId,
                address = rec.address,
                displayName = displayName,
                senderKind = senderKind,
                messages = msgs,
                unread = false,
                contactLookupUri = resolved?.lookupUri,
                deletedAtMillis = rec.deletedAtMillis,
            )
        }
        return out
    }

    private fun deleteDeletedPartFiles(fileNames: List<String>) {
        if (fileNames.isEmpty()) return
        val dir = MmsFileProvider.deletedPartsDir(context)
        for (name in fileNames) {
            File(dir, name).delete()
        }
    }

    private fun sweepOrphanDeletedPartFiles() {
        val dir = MmsFileProvider.deletedPartsDir(context)
        val files = dir.listFiles() ?: return
        if (files.isEmpty()) return
        val referenced = deletedStore.getAllReferencedBlobFiles()
        for (f in files) {
            if (f.isFile && f.name !in referenced) {
                f.delete()
            }
        }
    }

    // ---- SMS/MMS dispatch & download helpers ----

    private fun smsManagerForSubscription(subscriptionId: Int): SmsManager? {
        val defaultMgr = context.getSystemService(SmsManager::class.java) ?: return null
        return if (subscriptionId >= 0) {
            runCatching { defaultMgr.createForSubscriptionId(subscriptionId) }.getOrDefault(defaultMgr)
        } else {
            defaultMgr
        }
    }

    private fun dispatchSmsViaManager(
        smsId: Long,
        threadId: Long,
        address: String,
        body: String,
        subscriptionId: Int = SubscriptionManager.INVALID_SUBSCRIPTION_ID,
    ) {
        val smsManager = smsManagerForSubscription(subscriptionId) ?: return
        runCatching {
            val parts = runCatching { smsManager.divideMessage(body) }.getOrElse { arrayListOf(body) }
            if (parts.size <= 1) {
                val sentPi = buildSmsStatusPendingIntent(
                    action = SmsStatusReceiver.ACTION_SMS_SENT,
                    smsId = smsId,
                    threadId = threadId,
                    partIndex = 0,
                    partCount = 1,
                )
                val deliveredPi = buildSmsStatusPendingIntent(
                    action = SmsStatusReceiver.ACTION_SMS_DELIVERED,
                    smsId = smsId,
                    threadId = threadId,
                    partIndex = 0,
                    partCount = 1,
                )
                smsManager.sendTextMessage(address, null, body, sentPi, deliveredPi)
            } else {
                deletedStore.clearSmsPartStatus(smsId)
                val sentList = ArrayList<PendingIntent>(parts.size)
                val delivList = ArrayList<PendingIntent>(parts.size)
                for (i in parts.indices) {
                    sentList.add(
                        buildSmsStatusPendingIntent(
                            action = SmsStatusReceiver.ACTION_SMS_SENT,
                            smsId = smsId,
                            threadId = threadId,
                            partIndex = i,
                            partCount = parts.size,
                        ),
                    )
                    delivList.add(
                        buildSmsStatusPendingIntent(
                            action = SmsStatusReceiver.ACTION_SMS_DELIVERED,
                            smsId = smsId,
                            threadId = threadId,
                            partIndex = i,
                            partCount = parts.size,
                        ),
                    )
                }
                smsManager.sendMultipartTextMessage(address, null, parts, sentList, delivList)
            }
        }.onFailure {
            recordSmsSentResult(smsId, success = false)
        }
    }

    private fun buildSmsStatusPendingIntent(
        action: String,
        smsId: Long,
        threadId: Long,
        partIndex: Int,
        partCount: Int,
    ): PendingIntent {
        val intent = Intent(context, SmsStatusReceiver::class.java).apply {
            this.action = action
            data = Uri.parse("vibeos://sms-status/$action/$smsId/$partIndex")
            putExtra(SmsStatusReceiver.EXTRA_MESSAGE_ID, smsId)
            putExtra(SmsStatusReceiver.EXTRA_THREAD_ID, threadId)
            putExtra(SmsStatusReceiver.EXTRA_PART_INDEX, partIndex)
            putExtra(SmsStatusReceiver.EXTRA_PART_COUNT, partCount)
        }
        val requestCode = ((smsId * 1009L + partIndex * 2L + if (action == SmsStatusReceiver.ACTION_SMS_DELIVERED) 1L else 0L) and 0x7FFFFFFFL).toInt()
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    private fun dispatchMmsViaManager(
        mmsId: Long,
        pduFileName: String,
        pduUri: Uri,
        subscriptionId: Int = SubscriptionManager.INVALID_SUBSCRIPTION_ID,
    ) {
        val sentIntent = Intent(context, SmsStatusReceiver::class.java).apply {
            action = SmsStatusReceiver.ACTION_MMS_SENT
            data = Uri.parse("vibeos://mms-sent/$mmsId")
            putExtra(SmsStatusReceiver.EXTRA_MESSAGE_ID, mmsId)
            putExtra(SmsStatusReceiver.EXTRA_PDU_FILE, pduFileName)
        }
        val sentPi = PendingIntent.getBroadcast(
            context,
            (mmsId and 0x7FFFFFFFL).toInt(),
            sentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        runCatching {
            val smsManager = smsManagerForSubscription(subscriptionId)
                ?: throw IllegalStateException("SmsManager unavailable")
            smsManager.sendMultimediaMessage(context, pduUri, null, null, sentPi)
        }.onFailure {
            recordMmsSentResult(mmsId, success = false, pduFileName = pduFileName)
        }
    }

    private fun startMmsDownload(
        contentLocation: String,
        senderAddress: String?,
        transactionId: String?,
        downloadId: Long,
        subscriptionId: Int,
    ): Boolean {
        val fileName = "dl-${UUID.randomUUID().toString().take(12)}.pdu"
        val downloadUri = MmsFileProvider.pduUri(fileName)
        val downloadedIntent = Intent(context, SmsStatusReceiver::class.java).apply {
            action = SmsStatusReceiver.ACTION_MMS_DOWNLOADED
            data = Uri.parse("vibeos://mms-download/$fileName")
            putExtra(SmsStatusReceiver.EXTRA_PDU_FILE, fileName)
            putExtra(SmsStatusReceiver.EXTRA_CONTENT_LOCATION, contentLocation)
            putExtra(SmsStatusReceiver.EXTRA_SENDER_ADDRESS, senderAddress)
            putExtra(SmsStatusReceiver.EXTRA_DOWNLOAD_ID, downloadId)
            putExtra(SmsStatusReceiver.EXTRA_SUBSCRIPTION_ID, subscriptionId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            (fileName.hashCode() and 0x7FFFFFFF),
            downloadedIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val smsManager = smsManagerForSubscription(subscriptionId) ?: return false
        return runCatching {
            smsManager.downloadMultimediaMessage(context, contentLocation, downloadUri, null, pi)
            true
        }.getOrDefault(false)
    }

    private fun handleFailedMmsDownload(
        contentLocation: String?,
        fallbackSender: String?,
        downloadId: Long,
        subscriptionId: Int,
    ) {
        val existing = if (downloadId > 0L) {
            deletedStore.getPendingMmsDownloadById(downloadId)
        } else if (!contentLocation.isNullOrBlank()) {
            deletedStore.getPendingMmsDownloads().firstOrNull { it.contentLocation == contentLocation }
        } else {
            null
        }
        val location = contentLocation?.takeIf { it.isNotBlank() } ?: existing?.contentLocation
        val sender = fallbackSender?.takeIf { it.isNotBlank() } ?: existing?.senderAddress
        val nextAttempts = (existing?.attempts ?: 0) + 1

        if (!location.isNullOrBlank() && nextAttempts < MAX_MMS_DOWNLOAD_RETRIES) {
            deletedStore.upsertPendingMmsDownload(
                MessagesDeletedStore.PendingMmsDownloadRecord(
                    id = existing?.id ?: 0L,
                    contentLocation = location,
                    senderAddress = sender,
                    transactionId = existing?.transactionId,
                    subscriptionId = if (subscriptionId >= 0) subscriptionId else (existing?.subscriptionId ?: -1),
                    attempts = nextAttempts,
                    createdAtMillis = existing?.createdAtMillis ?: clock(),
                ),
            )
            PendingQueueJobService.schedule(
                context,
                minLatencyMillis = nextAttempts * RETRY_BASE_DELAY_MILLIS,
            )
        } else {
            if (existing != null) {
                deletedStore.removePendingMmsDownload(existing.id)
            } else if (!location.isNullOrBlank()) {
                deletedStore.removePendingMmsDownloadByLocation(location)
            }
            // Insert a visible placeholder in Inbox once bounded retries are exhausted so MMS is never silently dropped.
            if (!sender.isNullOrBlank()) {
                insertLocalMms(
                    address = sender,
                    text = MMS_DOWNLOAD_FAILED_PLACEHOLDER,
                    attachments = emptyList(),
                    isIncoming = true,
                    messageBox = Telephony.Mms.MESSAGE_BOX_INBOX,
                    timestampMillis = clock(),
                    subscriptionId = subscriptionId,
                )
            }
        }
    }

    private fun markSmsProviderFailed(smsId: Long) {
        runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_FAILED)
            }
            context.contentResolver.update(
                ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, smsId),
                values,
                null,
                null,
            )
        }
    }

    private data class OutboxSmsItem(
        val id: Long,
        val threadId: Long,
        val address: String,
        val body: String,
        val subscriptionId: Int,
    )

    private fun loadOutboxSms(): List<OutboxSmsItem> {
        val out = mutableListOf<OutboxSmsItem>()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.SUBSCRIPTION_ID,
        )
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                "${Telephony.Sms.TYPE} IN (?, ?)",
                arrayOf(
                    Telephony.Sms.MESSAGE_TYPE_OUTBOX.toString(),
                    Telephony.Sms.MESSAGE_TYPE_QUEUED.toString(),
                ),
                "${Telephony.Sms.DATE} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.longOrDefault(Telephony.Sms._ID, 0L)
                    val threadId = c.longOrDefault(Telephony.Sms.THREAD_ID, 0L)
                    val address = c.stringOrNull(Telephony.Sms.ADDRESS)?.trim().orEmpty()
                    val body = c.stringOrNull(Telephony.Sms.BODY).orEmpty()
                    val subId = c.intOrDefault(Telephony.Sms.SUBSCRIPTION_ID, -1)
                    if (id > 0L && address.isNotEmpty() && body.isNotEmpty()) {
                        out += OutboxSmsItem(id, threadId, address, body, subId)
                    }
                }
            }
        }
        return out
    }

    private fun mmsRowExistsInOutbox(mmsId: Long): Boolean = runCatching {
        context.contentResolver.query(
            ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, mmsId),
            arrayOf(Telephony.Mms.MESSAGE_BOX),
            null,
            null,
            null,
        )?.use { c ->
            c.moveToFirst() && c.getInt(0) == Telephony.Mms.MESSAGE_BOX_OUTBOX
        } ?: false
    }.getOrDefault(false)

    // ---- TelephonyProvider load & insert helpers ----

    private fun loadSmsMessages(
        out: MutableMap<Long, MutableList<ChatMessage>>,
        statusOverrides: Map<String, MessagesDeletedStore.DeliveryStatusRecord>,
    ) {
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
            Telephony.Sms.READ,
            Telephony.Sms.STATUS,
        )
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val threadId = c.getLong(1)
                    val address = c.getString(2)?.trim().orEmpty()
                    val body = c.getString(3).orEmpty()
                    val date = c.getLong(4)
                    val type = c.getInt(5)
                    val read = c.getInt(6) != 0
                    val status = c.getInt(7)
                    if (type == Telephony.Sms.MESSAGE_TYPE_DRAFT) continue
                    val isMine = type != Telephony.Sms.MESSAGE_TYPE_INBOX
                    val override = statusOverrides[MessagesDeletedStore.smsKey(id)]
                    val deliveryState = when {
                        !isMine -> null
                        override != null -> override.state
                        type == Telephony.Sms.MESSAGE_TYPE_FAILED -> DeliveryState.Failed
                        type == Telephony.Sms.MESSAGE_TYPE_OUTBOX || type == Telephony.Sms.MESSAGE_TYPE_QUEUED ->
                            DeliveryState.WaitingForConnection
                        status == Telephony.Sms.STATUS_COMPLETE -> DeliveryState.Delivered
                        else -> DeliveryState.Sent
                    }
                    out.getOrPut(threadId) { mutableListOf() }.add(
                        ChatMessage(
                            id = id,
                            threadId = threadId,
                            address = address,
                            text = body,
                            timestampMillis = date,
                            isMine = isMine,
                            isRead = read || isMine,
                            protocol = MessageProtocol.Sms,
                            deliveryState = deliveryState,
                            statusTimeMillis = override?.statusTimeMillis,
                        ),
                    )
                }
            }
        }
    }

    private fun loadMmsMessages(
        out: MutableMap<Long, MutableList<ChatMessage>>,
        statusOverrides: Map<String, MessagesDeletedStore.DeliveryStatusRecord>,
    ) {
        val projection = arrayOf(
            Telephony.Mms._ID,
            Telephony.Mms.THREAD_ID,
            Telephony.Mms.DATE,
            Telephony.Mms.MESSAGE_BOX,
            Telephony.Mms.READ,
        )
        runCatching {
            context.contentResolver.query(
                Telephony.Mms.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Mms.DATE} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val threadId = c.getLong(1)
                    // Telephony.Mms.DATE is stored in seconds since epoch.
                    val rawDate = c.getLong(2)
                    val dateMillis = if (rawDate < 10_000_000_000L) rawDate * 1000L else rawDate
                    val box = c.getInt(3)
                    val read = c.getInt(4) != 0
                    if (box == Telephony.Mms.MESSAGE_BOX_DRAFTS) continue
                    val isMine = box != Telephony.Mms.MESSAGE_BOX_INBOX
                    val address = loadMmsAddress(id, isMine).orEmpty()
                    val (text, attachments) = loadMmsParts(id)
                    val override = statusOverrides[MessagesDeletedStore.mmsKey(id)]
                    val deliveryState = when {
                        !isMine -> null
                        override != null -> override.state
                        box == Telephony.Mms.MESSAGE_BOX_FAILED -> DeliveryState.Failed
                        box == Telephony.Mms.MESSAGE_BOX_OUTBOX -> DeliveryState.WaitingForConnection
                        else -> DeliveryState.Sent
                    }
                    out.getOrPut(threadId) { mutableListOf() }.add(
                        ChatMessage(
                            id = -id, // Distinct from SMS IDs
                            threadId = threadId,
                            address = address,
                            text = text,
                            timestampMillis = dateMillis,
                            isMine = isMine,
                            isRead = read || isMine,
                            protocol = MessageProtocol.Mms,
                            deliveryState = deliveryState,
                            statusTimeMillis = override?.statusTimeMillis,
                            attachments = attachments,
                        ),
                    )
                }
            }
        }
    }

    private fun loadMmsAddress(mmsId: Long, isMine: Boolean): String? {
        val uri = Uri.parse("content://mms/$mmsId/addr")
        val targetType = if (isMine) 151 else 137 // PduHeaders.TO = 151, PduHeaders.FROM = 137
        var fallback: String? = null
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(Telephony.Mms.Addr.ADDRESS, Telephony.Mms.Addr.TYPE),
                null,
                null,
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val addr = c.getString(0)?.trim().orEmpty()
                    val type = c.getInt(1)
                    if (addr.isEmpty() || addr.equals("insert-address-token", ignoreCase = true)) continue
                    if (type == targetType) return addr
                    if (fallback == null) fallback = addr
                }
            }
        }
        return fallback
    }

    private fun loadMmsParts(mmsId: Long): Pair<String, List<MessageAttachment>> {
        val textLines = mutableListOf<String>()
        val attachments = mutableListOf<MessageAttachment>()
        val partUri = Uri.parse("content://mms/part")
        runCatching {
            context.contentResolver.query(
                partUri,
                arrayOf(
                    Telephony.Mms.Part._ID,
                    Telephony.Mms.Part.CONTENT_TYPE,
                    Telephony.Mms.Part.TEXT,
                    Telephony.Mms.Part.NAME,
                    Telephony.Mms.Part.CONTENT_LOCATION,
                ),
                "${Telephony.Mms.Part.MSG_ID} = ?",
                arrayOf(mmsId.toString()),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val partId = c.getLong(0)
                    val ct = c.getString(1)?.trim().orEmpty()
                    if (ct.equals("application/smil", ignoreCase = true)) continue
                    if (ct.startsWith("text/plain", ignoreCase = true)) {
                        val t = c.getString(2)?.trim().orEmpty()
                        if (t.isNotEmpty()) textLines += t
                    } else if (ct.isNotEmpty()) {
                        val name = c.getString(3)?.takeIf { it.isNotBlank() }
                            ?: c.getString(4)?.takeIf { it.isNotBlank() }
                            ?: "attachment_${partId}.${extensionForMime(ct)}"
                        attachments += MessageAttachment(
                            id = "mms-part-$partId",
                            contentUri = ContentUris.withAppendedId(partUri, partId).toString(),
                            mimeType = ct,
                            displayName = name,
                        )
                    }
                }
            }
        }
        return textLines.joinToString("\n") to attachments
    }

    private fun insertLocalMms(
        address: String,
        text: String,
        attachments: List<MmsPduCodec.OutgoingPart>,
        isIncoming: Boolean,
        messageBox: Int,
        timestampMillis: Long,
        subscriptionId: Int = SubscriptionManager.INVALID_SUBSCRIPTION_ID,
    ): PersistedMms? {
        val threadId = resolveThreadIdOrNull(address) ?: return null
        val mmsUri = when (messageBox) {
            Telephony.Mms.MESSAGE_BOX_INBOX -> Telephony.Mms.Inbox.CONTENT_URI
            Telephony.Mms.MESSAGE_BOX_OUTBOX -> Telephony.Mms.Outbox.CONTENT_URI
            Telephony.Mms.MESSAGE_BOX_SENT -> Telephony.Mms.Sent.CONTENT_URI
            else -> Telephony.Mms.CONTENT_URI
        }
        val values = ContentValues().apply {
            put(Telephony.Mms.THREAD_ID, threadId)
            put(Telephony.Mms.DATE, timestampMillis / 1000L)
            put(Telephony.Mms.MESSAGE_BOX, messageBox)
            put(Telephony.Mms.READ, if (isIncoming) 0 else 1)
            put(Telephony.Mms.SEEN, if (isIncoming) 0 else 1)
            put(Telephony.Mms.MESSAGE_TYPE, if (isIncoming) MmsPduCodec.TYPE_RETRIEVE_CONF else MmsPduCodec.TYPE_SEND_REQ)
            put(Telephony.Mms.MMS_VERSION, 18)
            put(Telephony.Mms.CONTENT_TYPE, "application/vnd.wap.multipart.mixed")
            if (subscriptionId >= 0) {
                put(Telephony.Mms.SUBSCRIPTION_ID, subscriptionId)
            }
        }
        val inserted = try {
            context.contentResolver.insert(mmsUri, values)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to insert MMS into $mmsUri for $address", e)
            return null
        }
        if (inserted == null) {
            Log.e(TAG, "TelephonyProvider returned null URI inserting MMS into $mmsUri for $address")
            return null
        }
        val mmsId = try {
            ContentUris.parseId(inserted).takeIf { it > 0L }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to parse MMS ID from inserted URI $inserted", e)
            null
        } ?: run {
            Log.e(TAG, "TelephonyProvider returned invalid MMS ID for URI $inserted")
            return null
        }

        // Insert Addr row
        try {
            val addrValues = ContentValues().apply {
                put(Telephony.Mms.Addr.ADDRESS, address)
                put(Telephony.Mms.Addr.TYPE, if (isIncoming) 137 else 151)
                put(Telephony.Mms.Addr.CHARSET, 106)
            }
            if (context.contentResolver.insert(Uri.parse("content://mms/$mmsId/addr"), addrValues) == null) {
                Log.e(TAG, "Failed to insert MMS addr row for mmsId=$mmsId")
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Exception inserting MMS addr row for mmsId=$mmsId", e)
        }

        // Insert text part
        if (text.isNotBlank()) {
            try {
                val pv = ContentValues().apply {
                    put(Telephony.Mms.Part.MSG_ID, mmsId)
                    put(Telephony.Mms.Part.CONTENT_TYPE, "text/plain")
                    put(Telephony.Mms.Part.CHARSET, 106)
                    put(Telephony.Mms.Part.TEXT, text)
                    put(Telephony.Mms.Part.NAME, "message.txt")
                }
                if (context.contentResolver.insert(Uri.parse("content://mms/$mmsId/part"), pv) == null) {
                    Log.e(TAG, "Failed to insert MMS text part for mmsId=$mmsId")
                }
            } catch (e: Throwable) {
                Log.e(TAG, "Exception inserting MMS text part for mmsId=$mmsId", e)
            }
        }

        // Insert binary attachment parts
        for (att in attachments) {
            try {
                val pv = ContentValues().apply {
                    put(Telephony.Mms.Part.MSG_ID, mmsId)
                    put(Telephony.Mms.Part.CONTENT_TYPE, att.contentType)
                    put(Telephony.Mms.Part.NAME, att.fileName)
                    put(Telephony.Mms.Part.CONTENT_LOCATION, att.fileName)
                }
                val partUri = context.contentResolver.insert(Uri.parse("content://mms/$mmsId/part"), pv)
                if (partUri != null) {
                    context.contentResolver.openOutputStream(partUri)?.use { os ->
                        os.write(att.data)
                    }
                } else {
                    Log.e(TAG, "Failed to insert MMS binary part ${att.fileName} for mmsId=$mmsId")
                }
            } catch (e: Throwable) {
                Log.e(TAG, "Exception writing MMS binary part ${att.fileName} for mmsId=$mmsId", e)
            }
        }
        return PersistedMms(mmsId = mmsId, threadId = threadId)
    }

    private fun lookupThreadIdForSms(smsId: Long): Long? = runCatching {
        context.contentResolver.query(
            ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, smsId),
            arrayOf(Telephony.Sms.THREAD_ID),
            null,
            null,
            null,
        )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
    }.getOrNull()

    private fun resolveContact(
        address: String,
        cache: MutableMap<String, ResolvedContact?>,
    ): ResolvedContact? {
        val key = MessagesFormatting.normalizeAddress(address)
        if (cache.containsKey(key)) return cache[key]
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address))
        val result = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.PhoneLookup.DISPLAY_NAME,
                    ContactsContract.PhoneLookup._ID,
                    ContactsContract.PhoneLookup.LOOKUP_KEY,
                ),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)?.trim().orEmpty()
                    val contactId = c.getLong(1)
                    val lookupKey = c.getString(2)
                    val lookupUri = if (!lookupKey.isNullOrBlank()) {
                        ContactsContract.Contacts.getLookupUri(contactId, lookupKey)?.toString()
                    } else {
                        null
                    }
                    if (name.isNotEmpty()) ResolvedContact(name, lookupUri) else null
                } else {
                    null
                }
            }
        }.getOrNull()
        cache[key] = result
        return result
    }

    private fun readBytesForAttachment(uri: Uri): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    }.getOrNull()

    private fun extensionForMime(mime: String): String = when (mime.lowercase()) {
        "image/jpeg", "image/jpg" -> "jpg"
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "video/mp4" -> "mp4"
        "video/3gpp" -> "3gp"
        "application/pdf" -> "pdf"
        "text/plain" -> "txt"
        else -> "bin"
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "attachment.bin" }

    private fun Cursor.stringOrNull(colName: String): String? {
        val idx = getColumnIndex(colName)
        return if (idx < 0 || isNull(idx)) null else getString(idx)
    }

    private fun Cursor.intOrNull(colName: String): Int? {
        val idx = getColumnIndex(colName)
        return if (idx < 0 || isNull(idx)) null else getInt(idx)
    }

    private fun Cursor.intOrDefault(colName: String, default: Int): Int = intOrNull(colName) ?: default

    private fun Cursor.longOrNull(colName: String): Long? {
        val idx = getColumnIndex(colName)
        return if (idx < 0 || isNull(idx)) null else getLong(idx)
    }

    private fun Cursor.longOrDefault(colName: String, default: Long): Long = longOrNull(colName) ?: default

    companion object {
        private const val TAG = "VibeMessagesRepo"
        const val MAX_MMS_DOWNLOAD_RETRIES = 3
        const val MMS_DOWNLOAD_FAILED_PLACEHOLDER = "Multimedia message could not be downloaded."
        private const val RETRY_BASE_DELAY_MILLIS = 30_000L
        private const val SQLITE_IN_CHUNK_SIZE = 500
    }
}
