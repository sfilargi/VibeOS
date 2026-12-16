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
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.ContactsContract
import android.provider.OpenableColumns
import android.provider.Settings
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import org.vibeos.messages.receiver.SmsStatusReceiver
import java.io.File
import java.util.UUID

/**
 * Production SMS/MMS & Contacts repository backed by AOSP `TelephonyProvider`, `SmsManager`,
 * `ContactsContract`, and [MessagesDeletedStore] (soft-Deleted threads & honest delivery status).
 */
class MessagesRepository(
    private val context: Context,
    private val deletedStore: MessagesDeletedStore = MessagesDeletedStore(context),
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

    fun loadAllThreads(): Pair<List<MessageThread>, List<MessageThread>> {
        val deletedById = deletedStore.getDeletedThreads().associateBy { it.threadId }
        val statusOverrides = deletedStore.getAllDeliveryStatuses()
        val messagesByThread = LinkedHashMap<Long, MutableList<ChatMessage>>()

        loadSmsMessages(messagesByThread, statusOverrides)
        loadMmsMessages(messagesByThread, statusOverrides)

        val contactCache = HashMap<String, ResolvedContact?>()
        val active = mutableListOf<MessageThread>()
        val deleted = mutableListOf<MessageThread>()

        for ((threadId, msgs) in messagesByThread) {
            if (msgs.isEmpty()) continue
            msgs.sortBy { it.timestampMillis }
            val address = msgs.firstOrNull { it.address.isNotBlank() }?.address
                ?: deletedById[threadId]?.address
                ?: continue
            val senderKind = MessagesFormatting.classifySender(address)
            val resolved = if (senderKind == SenderKind.Person) {
                resolveContact(address, contactCache)
            } else {
                null
            }
            val displayName = resolved?.displayName
                ?: deletedById[threadId]?.displayName?.takeIf { it.isNotBlank() }
                ?: address
            val unread = msgs.any { !it.isMine && !it.isRead }
            val deletedRecord = deletedById[threadId]
            val thread = MessageThread(
                threadId = threadId,
                address = address,
                displayName = displayName,
                senderKind = senderKind,
                messages = msgs,
                unread = unread && deletedRecord == null,
                contactLookupUri = resolved?.lookupUri,
                deletedAtMillis = deletedRecord?.deletedAtMillis,
            )
            if (deletedRecord != null) {
                deleted += thread
            } else {
                active += thread
            }
        }

        // Preserve any soft-deleted thread record even if TelephonyProvider has no visible rows.
        val seenDeleted = deleted.mapTo(HashSet()) { it.threadId }
        for ((threadId, rec) in deletedById) {
            if (threadId !in seenDeleted) {
                deleted += MessageThread(
                    threadId = threadId,
                    address = rec.address,
                    displayName = rec.displayName,
                    senderKind = if (rec.isAutomated) SenderKind.Machine else SenderKind.Person,
                    messages = emptyList(),
                    unread = false,
                    deletedAtMillis = rec.deletedAtMillis,
                )
            }
        }

        active.sortByDescending { it.lastTimestampMillis }
        deleted.sortByDescending { it.deletedAtMillis ?: it.lastTimestampMillis }
        return active to deleted
    }

    fun loadThread(threadId: Long): MessageThread? {
        val (active, deleted) = loadAllThreads()
        return active.firstOrNull { it.threadId == threadId }
            ?: deleted.firstOrNull { it.threadId == threadId }
    }

    fun findOrPrepareThreadForAddress(address: String): MessageThread {
        val clean = address.trim()
        val normalized = MessagesFormatting.normalizeAddress(clean)
        val (active, deleted) = loadAllThreads()
        active.firstOrNull { MessagesFormatting.normalizeAddress(it.address) == normalized }?.let { return it }
        deleted.firstOrNull { MessagesFormatting.normalizeAddress(it.address) == normalized }?.let {
            deletedStore.restoreThread(it.threadId)
            return it.copy(deletedAtMillis = null)
        }
        val threadId = runCatching {
            Telephony.Threads.getOrCreateThreadId(context, clean)
        }.getOrElse {
            (normalized.hashCode().toLong() and 0x7FFFFFFFL).coerceAtLeast(1L)
        }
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

    fun markThreadRead(threadId: Long) {
        val values = ContentValues().apply {
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
        }
        runCatching {
            context.contentResolver.update(
                Telephony.Sms.CONTENT_URI,
                values,
                "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0",
                arrayOf(threadId.toString()),
            )
        }
        val mmsValues = ContentValues().apply {
            put(Telephony.Mms.READ, 1)
            put(Telephony.Mms.SEEN, 1)
        }
        runCatching {
            context.contentResolver.update(
                Telephony.Mms.CONTENT_URI,
                mmsValues,
                "${Telephony.Mms.THREAD_ID} = ? AND ${Telephony.Mms.READ} = 0",
                arrayOf(threadId.toString()),
            )
        }
        MessagesNotifier.cancelThreadNotification(context, threadId)
    }

    /**
     * Sends an SMS (or queues it honestly as "Waiting for connection" when offline / flight mode).
     */
    fun sendTextMessage(address: String, text: String): ChatMessage? {
        val cleanAddress = address.trim()
        val cleanText = text.trim()
        if (cleanAddress.isEmpty() || cleanText.isEmpty()) return null

        val now = System.currentTimeMillis()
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
        }
        val insertedUri = runCatching { context.contentResolver.insert(boxUri, values) }.getOrNull()
        val smsId = insertedUri?.let { runCatching { ContentUris.parseId(it) }.getOrNull() } ?: now
        val threadId = lookupThreadIdForSms(smsId) ?: runCatching {
            Telephony.Threads.getOrCreateThreadId(context, cleanAddress)
        }.getOrElse { (MessagesFormatting.normalizeAddress(cleanAddress).hashCode().toLong() and 0x7FFFFFFFL).coerceAtLeast(1L) }

        deletedStore.restoreThread(threadId)
        deletedStore.putDeliveryStatus(MessagesDeletedStore.smsKey(smsId), initialState, now)

        if (canSend) {
            dispatchSmsViaManager(smsId, threadId, cleanAddress, cleanText)
        } else {
            deletedStore.enqueuePendingSms(
                MessagesDeletedStore.PendingSmsRecord(
                    smsId = smsId,
                    threadId = threadId,
                    address = cleanAddress,
                    body = cleanText,
                    createdAtMillis = now,
                ),
            )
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

    /** Sends an MMS with optional text and one or more attached content URIs via MmsService. */
    fun sendMmsMessage(
        address: String,
        text: String,
        attachments: List<MessageAttachment>,
    ): ChatMessage? {
        val cleanAddress = address.trim()
        val cleanText = text.trim()
        if (cleanAddress.isEmpty() || (cleanText.isEmpty() && attachments.isEmpty())) return null

        val now = System.currentTimeMillis()
        val outgoingParts = mutableListOf<MmsPduCodec.OutgoingPart>()
        for (att in attachments) {
            val bytes = readBytesForAttachment(Uri.parse(att.contentUri)) ?: continue
            outgoingParts += MmsPduCodec.OutgoingPart(
                contentType = att.mimeType.ifBlank { "application/octet-stream" },
                fileName = att.displayName.ifBlank { "attachment" },
                data = bytes,
            )
        }

        val txId = "rams-${UUID.randomUUID().toString().take(12)}"
        val pdu = MmsPduCodec.encodeSendReq(
            transactionId = txId,
            recipients = listOf(cleanAddress),
            text = cleanText.takeIf { it.isNotEmpty() },
            attachments = outgoingParts,
            nowMillis = now,
        )

        val pduName = "$txId.pdu"
        val pduFile = File(MmsFileProvider.pduDir(context), pduName)
        pduFile.writeBytes(pdu)
        val pduUri = MmsFileProvider.pduUri(pduName)

        val mmsId = insertLocalMms(
            address = cleanAddress,
            text = cleanText,
            attachments = outgoingParts,
            isIncoming = false,
            timestampMillis = now,
        )
        val threadId = runCatching {
            Telephony.Threads.getOrCreateThreadId(context, cleanAddress)
        }.getOrElse { (MessagesFormatting.normalizeAddress(cleanAddress).hashCode().toLong() and 0x7FFFFFFFL).coerceAtLeast(1L) }

        val canSend = canSendNow()
        val state = if (canSend) DeliveryState.Sending else DeliveryState.WaitingForConnection
        deletedStore.putDeliveryStatus(MessagesDeletedStore.mmsKey(mmsId), state, now)

        if (canSend) {
            val sentIntent = Intent(context, SmsStatusReceiver::class.java).apply {
                action = SmsStatusReceiver.ACTION_MMS_SENT
                putExtra(SmsStatusReceiver.EXTRA_MESSAGE_ID, mmsId)
                putExtra(SmsStatusReceiver.EXTRA_PDU_FILE, pduName)
            }
            val sentPi = PendingIntent.getBroadcast(
                context,
                (mmsId and 0x7FFFFFFFL).toInt(),
                sentIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            runCatching {
                val smsManager = context.getSystemService(SmsManager::class.java)
                smsManager?.sendMultimediaMessage(context, pduUri, null, null, sentPi)
            }.onFailure {
                deletedStore.putDeliveryStatus(MessagesDeletedStore.mmsKey(mmsId), DeliveryState.Failed, System.currentTimeMillis())
            }
        }

        return ChatMessage(
            id = mmsId,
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

    /** Flushes any queued "Waiting for connection" SMS messages once cellular radio is back. */
    fun flushPendingMessages(): Int {
        if (!canSendNow()) return 0
        val pending = deletedStore.getPendingSms()
        var flushed = 0
        for (item in pending) {
            deletedStore.removePendingSms(item.smsId)
            deletedStore.putDeliveryStatus(
                MessagesDeletedStore.smsKey(item.smsId),
                DeliveryState.Sending,
                System.currentTimeMillis(),
            )
            runCatching {
                val values = ContentValues().apply {
                    put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
                }
                context.contentResolver.update(
                    ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, item.smsId),
                    values,
                    null,
                    null,
                )
            }
            dispatchSmsViaManager(item.smsId, item.threadId, item.address, item.body)
            flushed++
        }
        return flushed
    }

    /** Inserts an incoming SMS from `SMS_DELIVER`, restores thread if deleted, and notifies Ledger. */
    fun onIncomingSms(address: String, body: String, timestampMillis: Long): Long {
        val cleanAddress = address.trim()
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, cleanAddress)
            put(Telephony.Sms.BODY, body)
            put(Telephony.Sms.DATE, timestampMillis)
            put(Telephony.Sms.DATE_SENT, timestampMillis)
            put(Telephony.Sms.READ, 0)
            put(Telephony.Sms.SEEN, 0)
            put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
        }
        val insertedUri = runCatching {
            context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
        }.getOrNull()
        val smsId = insertedUri?.let { runCatching { ContentUris.parseId(it) }.getOrNull() }
        val threadId = smsId?.let(::lookupThreadIdForSms)
            ?: runCatching { Telephony.Threads.getOrCreateThreadId(context, cleanAddress) }.getOrElse { 1L }

        deletedStore.restoreThread(threadId)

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
            timestampMillis = timestampMillis,
        )
        return threadId
    }

    /** Handles an incoming `WAP_PUSH_DELIVER` MMS notification by requesting download via MmsService. */
    fun onIncomingMmsWapPush(pdu: ByteArray): Boolean {
        val ind = MmsPduCodec.parseNotificationInd(pdu) ?: return false
        val fileName = "dl-${UUID.randomUUID().toString().take(12)}.pdu"
        val downloadUri = MmsFileProvider.pduUri(fileName)
        val downloadedIntent = Intent(context, SmsStatusReceiver::class.java).apply {
            action = SmsStatusReceiver.ACTION_MMS_DOWNLOADED
            putExtra(SmsStatusReceiver.EXTRA_PDU_FILE, fileName)
            putExtra(SmsStatusReceiver.EXTRA_CONTENT_LOCATION, ind.contentLocation)
            putExtra(SmsStatusReceiver.EXTRA_SENDER_ADDRESS, ind.from)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            (fileName.hashCode() and 0x7FFFFFFF),
            downloadedIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val smsManager = context.getSystemService(SmsManager::class.java) ?: return false
        return runCatching {
            smsManager.downloadMultimediaMessage(context, ind.contentLocation, downloadUri, null, pi)
            true
        }.getOrDefault(false)
    }

    /** Processes a downloaded `M-Retrieve.conf` file, stores parts, and posts a Ledger notification. */
    fun onMmsDownloaded(fileName: String, fallbackSender: String?): Long? {
        val file = File(MmsFileProvider.pduDir(context), fileName)
        if (!file.isFile) return null
        val bytes = runCatching { file.readBytes() }.getOrNull()
        file.delete()
        if (bytes == null) return null

        val retrieved = MmsPduCodec.parseRetrieveConf(bytes) ?: return null
        val sender = retrieved.from?.takeIf { it.isNotBlank() } ?: fallbackSender ?: "Unknown"
        val textParts = retrieved.parts.mapNotNull { it.textOrNull()?.trim() }.filter { it.isNotEmpty() }
        val text = textParts.joinToString("\n")
        val binaryParts = retrieved.parts.filter { it.textOrNull() == null }
            .mapIndexed { idx, part ->
                val ext = extensionForMime(part.contentType)
                val safeName = sanitizeFileName(part.fileName ?: "attachment_${idx + 1}.$ext")
                MmsPduCodec.OutgoingPart(part.contentType, safeName, part.data)
            }

        insertLocalMms(
            address = sender,
            text = text,
            attachments = binaryParts,
            isIncoming = true,
            timestampMillis = retrieved.dateMillis,
        )
        val threadId = runCatching { Telephony.Threads.getOrCreateThreadId(context, sender) }.getOrElse { 1L }
        deletedStore.restoreThread(threadId)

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

    fun recordSmsSentResult(smsId: Long, success: Boolean) {
        val now = System.currentTimeMillis()
        val nextState = if (success) DeliveryState.Sent else DeliveryState.Failed
        deletedStore.putDeliveryStatus(MessagesDeletedStore.smsKey(smsId), nextState, now)
        if (!success) {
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
    }

    fun recordSmsDelivered(smsId: Long) {
        val now = System.currentTimeMillis()
        deletedStore.putDeliveryStatus(MessagesDeletedStore.smsKey(smsId), DeliveryState.Delivered, now)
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
        }
        val now = System.currentTimeMillis()
        deletedStore.putDeliveryStatus(
            MessagesDeletedStore.mmsKey(mmsId),
            if (success) DeliveryState.Sent else DeliveryState.Failed,
            now,
        )
    }

    /** 1-step reversible Delete: moves thread to Deleted without destroying TelephonyProvider rows. */
    fun softDeleteThread(thread: MessageThread, nowMillis: Long = System.currentTimeMillis()) {
        markThreadRead(thread.threadId)
        deletedStore.markThreadDeleted(
            MessagesDeletedStore.DeletedThreadRecord(
                threadId = thread.threadId,
                address = thread.address,
                displayName = thread.displayName,
                isAutomated = thread.senderKind == SenderKind.Machine,
                snippet = MessagesFormatting.formatThreadPreview(thread.lastMessage),
                deletedAtMillis = nowMillis,
                lastMessageMillis = thread.lastTimestampMillis,
            ),
        )
    }

    /** Restores a soft-deleted thread cleanly as it was. */
    fun restoreThread(threadId: Long): Boolean = deletedStore.restoreThread(threadId)

    /** 2-step permanent Erase: deletes all conversations in Deleted from TelephonyProvider. */
    fun eraseAllDeletedThreads(): Int {
        val threadIds = deletedStore.clearAllDeleted()
        for (threadId in threadIds) {
            runCatching {
                context.contentResolver.delete(
                    Telephony.Sms.CONTENT_URI,
                    "${Telephony.Sms.THREAD_ID} = ?",
                    arrayOf(threadId.toString()),
                )
            }
            runCatching {
                context.contentResolver.delete(
                    Telephony.Mms.CONTENT_URI,
                    "${Telephony.Mms.THREAD_ID} = ?",
                    arrayOf(threadId.toString()),
                )
            }
            MessagesNotifier.cancelThreadNotification(context, threadId)
        }
        return threadIds.size
    }

    /** Resolves metadata for a shared attachment URI (e.g. from RamsPhotos or RamsFiles). */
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

    private fun dispatchSmsViaManager(smsId: Long, threadId: Long, address: String, body: String) {
        val smsManager = context.getSystemService(SmsManager::class.java) ?: return
        val sentIntent = Intent(context, SmsStatusReceiver::class.java).apply {
            action = SmsStatusReceiver.ACTION_SMS_SENT
            putExtra(SmsStatusReceiver.EXTRA_MESSAGE_ID, smsId)
            putExtra(SmsStatusReceiver.EXTRA_THREAD_ID, threadId)
        }
        val deliveredIntent = Intent(context, SmsStatusReceiver::class.java).apply {
            action = SmsStatusReceiver.ACTION_SMS_DELIVERED
            putExtra(SmsStatusReceiver.EXTRA_MESSAGE_ID, smsId)
            putExtra(SmsStatusReceiver.EXTRA_THREAD_ID, threadId)
        }
        val sentPi = PendingIntent.getBroadcast(
            context,
            ((smsId * 2L) and 0x7FFFFFFFL).toInt(),
            sentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val deliveredPi = PendingIntent.getBroadcast(
            context,
            ((smsId * 2L + 1L) and 0x7FFFFFFFL).toInt(),
            deliveredIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        runCatching {
            val parts = smsManager.divideMessage(body)
            if (parts.size <= 1) {
                smsManager.sendTextMessage(address, null, body, sentPi, deliveredPi)
            } else {
                val sentList = ArrayList<PendingIntent>(parts.size)
                val delivList = ArrayList<PendingIntent>(parts.size)
                for (i in parts.indices) {
                    sentList.add(sentPi)
                    delivList.add(deliveredPi)
                }
                smsManager.sendMultipartTextMessage(address, null, parts, sentList, delivList)
            }
        }.onFailure {
            recordSmsSentResult(smsId, success = false)
        }
    }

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
        timestampMillis: Long,
    ): Long {
        val threadId = runCatching { Telephony.Threads.getOrCreateThreadId(context, address) }.getOrElse { 1L }
        val mmsUri = if (isIncoming) Telephony.Mms.Inbox.CONTENT_URI else Telephony.Mms.Sent.CONTENT_URI
        val values = ContentValues().apply {
            put(Telephony.Mms.THREAD_ID, threadId)
            put(Telephony.Mms.DATE, timestampMillis / 1000L)
            put(Telephony.Mms.MESSAGE_BOX, if (isIncoming) Telephony.Mms.MESSAGE_BOX_INBOX else Telephony.Mms.MESSAGE_BOX_SENT)
            put(Telephony.Mms.READ, if (isIncoming) 0 else 1)
            put(Telephony.Mms.SEEN, if (isIncoming) 0 else 1)
            put(Telephony.Mms.MESSAGE_TYPE, if (isIncoming) MmsPduCodec.TYPE_RETRIEVE_CONF else MmsPduCodec.TYPE_SEND_REQ)
            put(Telephony.Mms.MMS_VERSION, 18)
            put(Telephony.Mms.CONTENT_TYPE, "application/vnd.wap.multipart.mixed")
        }
        val inserted = runCatching { context.contentResolver.insert(mmsUri, values) }.getOrNull()
        val mmsId = inserted?.let { runCatching { ContentUris.parseId(it) }.getOrNull() } ?: timestampMillis

        // Insert Addr row
        runCatching {
            val addrValues = ContentValues().apply {
                put(Telephony.Mms.Addr.ADDRESS, address)
                put(Telephony.Mms.Addr.TYPE, if (isIncoming) 137 else 151)
                put(Telephony.Mms.Addr.CHARSET, 106)
            }
            context.contentResolver.insert(Uri.parse("content://mms/$mmsId/addr"), addrValues)
        }

        // Insert text part
        if (text.isNotBlank()) {
            runCatching {
                val pv = ContentValues().apply {
                    put(Telephony.Mms.Part.MSG_ID, mmsId)
                    put(Telephony.Mms.Part.CONTENT_TYPE, "text/plain")
                    put(Telephony.Mms.Part.CHARSET, 106)
                    put(Telephony.Mms.Part.TEXT, text)
                    put(Telephony.Mms.Part.NAME, "message.txt")
                }
                context.contentResolver.insert(Uri.parse("content://mms/$mmsId/part"), pv)
            }
        }

        // Insert binary attachment parts
        for (att in attachments) {
            runCatching {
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
                }
            }
        }
        return mmsId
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
}
