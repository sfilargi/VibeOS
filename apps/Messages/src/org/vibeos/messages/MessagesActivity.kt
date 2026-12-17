/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.RamsScreen

/** Navigation destinations within RamsMessages. */
sealed interface MessagesRoute {
    data object List : MessagesRoute
    data class Conversation(val threadId: Long) : MessagesRoute
    data class Details(val threadId: Long) : MessagesRoute
    data object NewMessage : MessagesRoute
    data object Deleted : MessagesRoute
    data class DeletedDetail(val threadId: Long) : MessagesRoute
    data object Erase : MessagesRoute
}

/**
 * Main RamsMessages activity hosting thread list, no-bubble transcript, contact picker,
 * soft-Deleted conversations, 2-step Erase, and `ACTION_SEND` / `ACTION_SEND_MULTIPLE` sharing.
 *
 * All ContentProvider, SQLite, attachment, and SmsManager I/O executes on `Dispatchers.IO`.
 */
open class MessagesActivity : ComponentActivity() {

    private lateinit var repository: MessagesRepository
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var activeThreads by mutableStateOf<List<MessageThread>>(emptyList())
    private var deletedThreads by mutableStateOf<List<MessageThread>>(emptyList())
    private var contacts by mutableStateOf<List<ContactEntry>>(emptyList())
    private var route by mutableStateOf<MessagesRoute>(MessagesRoute.List)
    private var ephemeralThread by mutableStateOf<MessageThread?>(null)
    private var draftText by mutableStateOf("")
    private var searchQuery by mutableStateOf("")
    private var pendingAttachments by mutableStateOf<List<MessageAttachment>>(emptyList())
    private var sendError by mutableStateOf<String?>(null)
    private var nowMillis by mutableLongStateOf(System.currentTimeMillis())
    private var initialLoadDone by mutableStateOf(false)

    private var refreshJob: Job? = null
    private var airplaneReceiverRegistered = false

    private val smsObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleRefresh(debounceMillis = OBSERVER_DEBOUNCE_MILLIS)
        }
    }

    private val airplaneModeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action != Intent.ACTION_AIRPLANE_MODE_CHANGED) return
            val stateOn = intent.getBooleanExtra("state", false)
            if (!stateOn) {
                activityScope.launch {
                    withContext(Dispatchers.IO) {
                        repository.flushPendingMessages()
                        repository.retryPendingMmsDownloads()
                    }
                    refreshDataNow()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        repository = MessagesRepository(applicationContext)

        runCatching {
            contentResolver.registerContentObserver(Telephony.MmsSms.CONTENT_URI, true, smsObserver)
            contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, smsObserver)
        }

        setContent {
            MessagesRoot()
        }

        activityScope.launch {
            refreshDataNow()
            handleIncomingIntentAsync(intent)
        }
    }

    override fun onStart() {
        super.onStart()
        if (!airplaneReceiverRegistered) {
            runCatching {
                registerReceiver(
                    airplaneModeReceiver,
                    IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED),
                    Context.RECEIVER_NOT_EXPORTED,
                )
                airplaneReceiverRegistered = true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        activityScope.launch {
            withContext(Dispatchers.IO) {
                repository.flushPendingMessages()
                repository.retryPendingMmsDownloads()
            }
            refreshDataNow()
        }
    }

    override fun onStop() {
        if (airplaneReceiverRegistered) {
            runCatching { unregisterReceiver(airplaneModeReceiver) }
            airplaneReceiverRegistered = false
        }
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        activityScope.launch {
            refreshDataNow()
            handleIncomingIntentAsync(intent)
        }
    }

    override fun onDestroy() {
        runCatching { contentResolver.unregisterContentObserver(smsObserver) }
        activityScope.cancel()
        super.onDestroy()
    }

    private fun scheduleRefresh(debounceMillis: Long = 0L) {
        refreshJob?.cancel()
        refreshJob = activityScope.launch {
            if (debounceMillis > 0L) {
                delay(debounceMillis)
            }
            refreshDataNow()
        }
    }

    private suspend fun refreshDataNow() {
        val currentRoute = route
        val activeConversationId = (currentRoute as? MessagesRoute.Conversation)?.threadId
        val result = withContext(Dispatchers.IO) {
            val (loadedActive, loadedDeleted) = repository.loadAllThreads()
            var finalActive = loadedActive
            if (activeConversationId != null) {
                val matched = loadedActive.firstOrNull { it.threadId == activeConversationId }
                if (matched != null && matched.unread) {
                    repository.markThreadRead(matched.threadId)
                    finalActive = loadedActive.map {
                        if (it.threadId == matched.threadId) it.copy(unread = false) else it
                    }
                }
            }
            finalActive to loadedDeleted
        }
        nowMillis = System.currentTimeMillis()
        activeThreads = result.first
        deletedThreads = result.second
        if (activeConversationId != null && result.first.any { it.threadId == activeConversationId }) {
            ephemeralThread = null
        }
        initialLoadDone = true
    }

    private suspend fun handleIncomingIntentAsync(intent: Intent?) {
        if (intent == null) return
        val action = intent.action

        // 1. Opened from a Ledger notification
        val extraThreadId = intent.getLongExtra(MessagesNotifier.EXTRA_THREAD_ID, -1L)
        if (extraThreadId > 0L) {
            openThreadByIdAsync(extraThreadId, intent.getStringExtra(MessagesNotifier.EXTRA_ADDRESS))
            return
        }

        // 2. SENDTO / VIEW sms:, smsto:, mms:, mmsto:
        if (action == Intent.ACTION_SENDTO || action == Intent.ACTION_VIEW) {
            val scheme = intent.data?.scheme?.lowercase()
            if (scheme in setOf("sms", "smsto", "mms", "mmsto")) {
                val extraBody = intent.getStringExtra("sms_body") ?: intent.getStringExtra(Intent.EXTRA_TEXT)
                val parsed = MessagesFormatting.parseSmsUri(intent.dataString, extraBody)
                if (!parsed.body.isNullOrEmpty()) {
                    draftText = parsed.body
                }
                val firstRecipient = parsed.recipients.firstOrNull()
                if (firstRecipient != null) {
                    openThreadForAddressAsync(firstRecipient)
                } else {
                    openNewMessagePickerAsync()
                }
                return
            }
        }

        // 3. ACTION_SEND / ACTION_SEND_MULTIPLE from RamsPhotos, RamsFiles, or Browser
        if (action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!sharedText.isNullOrEmpty()) {
                draftText = sharedText
            }
            val uris = ArrayList<Uri>()
            if (action == Intent.ACTION_SEND) {
                @Suppress("DEPRECATION")
                val single = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (single != null) uris.add(single)
            } else {
                @Suppress("DEPRECATION")
                val multiple = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                if (multiple != null) uris.addAll(multiple)
            }
            if (uris.isNotEmpty()) {
                val fallbackMime = intent.type
                pendingAttachments = withContext(Dispatchers.IO) {
                    uris.map { repository.describeAttachmentUri(it, fallbackMime) }
                }
            }
            openNewMessagePickerAsync()
        }
    }

    private suspend fun openThreadByIdAsync(threadId: Long, fallbackAddress: String?) {
        val existing = activeThreads.firstOrNull { it.threadId == threadId }
        if (existing != null) {
            if (existing.unread) {
                withContext(Dispatchers.IO) { repository.markThreadRead(existing.threadId) }
            }
            ephemeralThread = null
            route = MessagesRoute.Conversation(existing.threadId)
            refreshDataNow()
        } else if (!fallbackAddress.isNullOrBlank()) {
            openThreadForAddressAsync(fallbackAddress)
        }
    }

    private suspend fun openThreadForAddressAsync(address: String) {
        val thread = withContext(Dispatchers.IO) {
            val prepared = repository.findOrPrepareThreadForAddress(address) ?: return@withContext null
            if (prepared.unread) {
                repository.markThreadRead(prepared.threadId)
            }
            prepared
        }
        if (thread == null) {
            android.util.Log.e("RamsMessages", "Could not open or create conversation for $address")
            return
        }
        sendError = null
        ephemeralThread = if (thread.messages.isEmpty()) thread else null
        route = MessagesRoute.Conversation(thread.threadId)
        refreshDataNow()
    }

    private suspend fun openNewMessagePickerAsync() {
        searchQuery = ""
        route = MessagesRoute.NewMessage
        contacts = withContext(Dispatchers.IO) { repository.loadContacts() }
    }

    private fun currentThread(threadId: Long): MessageThread? =
        activeThreads.firstOrNull { it.threadId == threadId }
            ?: ephemeralThread?.takeIf { it.threadId == threadId }

    private fun sendCurrentDraft(thread: MessageThread) {
        val text = draftText.trim()
        val attachments = pendingAttachments
        if (text.isEmpty() && attachments.isEmpty()) return

        sendError = null
        draftText = ""
        pendingAttachments = emptyList()

        activityScope.launch {
            val sent = withContext(Dispatchers.IO) {
                if (attachments.isNotEmpty()) {
                    repository.sendMmsMessage(thread.address, text, attachments)
                } else {
                    repository.sendTextMessage(thread.address, text)
                }
            }
            if (sent == null) {
                if (draftText.isEmpty()) draftText = text
                if (pendingAttachments.isEmpty()) pendingAttachments = attachments
                sendError = "Could not save message. Check that Messages is your default SMS app."
            } else {
                ephemeralThread = null
                refreshDataNow()
            }
        }
    }

    private fun openAttachment(attachment: MessageAttachment) {
        val uri = Uri.parse(attachment.contentUri)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, attachment.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // Prefer RamsPhotos for images/videos and RamsFiles/system viewer otherwise.
            if (attachment.isImage || attachment.isVideo) {
                setPackage("org.vibeos.photos")
            }
        }
        runCatching { startActivity(viewIntent) }.onFailure {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, attachment.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { startActivity(fallback) }
        }
    }

    private fun openContactInPeople(lookupUri: String) {
        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(lookupUri)).apply {
            setPackage("org.vibeos.people")
        }
        runCatching { startActivity(viewIntent) }.onFailure {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(lookupUri))) }
        }
    }

    @Composable
    private fun MessagesRoot() {
        // Redirect out of deleted/missing routes only after initial async load completes,
        // never mutating Compose state during composition.
        LaunchedEffect(route, activeThreads, deletedThreads, ephemeralThread, initialLoadDone) {
            if (!initialLoadDone) return@LaunchedEffect
            when (val r = route) {
                is MessagesRoute.Conversation -> {
                    if (currentThread(r.threadId) == null) route = MessagesRoute.List
                }
                is MessagesRoute.Details -> {
                    if (currentThread(r.threadId) == null) route = MessagesRoute.List
                }
                is MessagesRoute.DeletedDetail -> {
                    if (deletedThreads.none { it.threadId == r.threadId }) route = MessagesRoute.Deleted
                }
                else -> Unit
            }
        }

        BackHandler(enabled = route !is MessagesRoute.List) {
            route = when (val r = route) {
                is MessagesRoute.Details -> MessagesRoute.Conversation(r.threadId)
                is MessagesRoute.DeletedDetail -> MessagesRoute.Deleted
                is MessagesRoute.Erase -> MessagesRoute.Deleted
                else -> {
                    ephemeralThread = null
                    MessagesRoute.List
                }
            }
        }

        RamsScreen {
            when (val r = route) {
                is MessagesRoute.List -> {
                    MessagesListContent(
                        activeThreads = activeThreads,
                        deletedCount = deletedThreads.size,
                        nowMillis = nowMillis,
                        onOpenThread = { thread ->
                            draftText = ""
                            sendError = null
                            ephemeralThread = null
                            route = MessagesRoute.Conversation(thread.threadId)
                            if (thread.unread) {
                                activeThreads = activeThreads.map {
                                    if (it.threadId == thread.threadId) it.copy(unread = false) else it
                                }
                                activityScope.launch {
                                    withContext(Dispatchers.IO) { repository.markThreadRead(thread.threadId) }
                                }
                            }
                        },
                        onNewMessage = { activityScope.launch { openNewMessagePickerAsync() } },
                        onOpenDeleted = { route = MessagesRoute.Deleted },
                        onClose = { finish() },
                    )
                }

                is MessagesRoute.Conversation -> {
                    val thread = currentThread(r.threadId)
                    if (thread != null) {
                        ConversationContent(
                            thread = thread,
                            draft = draftText,
                            onDraftChange = {
                                draftText = it
                                sendError = null
                            },
                            nowMillis = nowMillis,
                            pendingAttachments = pendingAttachments,
                            errorMessage = sendError,
                            onRemoveAttachment = { att ->
                                pendingAttachments = pendingAttachments.filterNot { it.id == att.id }
                            },
                            onSend = { sendCurrentDraft(thread) },
                            onOpenAttachment = ::openAttachment,
                            onOpenDetails = { route = MessagesRoute.Details(thread.threadId) },
                            onDeleteThread = {
                                sendError = null
                                ephemeralThread = null
                                route = MessagesRoute.List
                                activityScope.launch {
                                    withContext(Dispatchers.IO) { repository.softDeleteThread(thread) }
                                    refreshDataNow()
                                }
                            },
                            onBack = {
                                sendError = null
                                ephemeralThread = null
                                route = MessagesRoute.List
                            },
                        )
                    }
                }

                is MessagesRoute.Details -> {
                    val thread = currentThread(r.threadId)
                    if (thread != null) {
                        ThreadDetailsContent(
                            thread = thread,
                            onOpenInPeople = thread.contactLookupUri?.let { uri ->
                                { openContactInPeople(uri) }
                            },
                            onDelete = {
                                ephemeralThread = null
                                route = MessagesRoute.List
                                activityScope.launch {
                                    withContext(Dispatchers.IO) { repository.softDeleteThread(thread) }
                                    refreshDataNow()
                                }
                            },
                            onBack = { route = MessagesRoute.Conversation(r.threadId) },
                        )
                    }
                }

                is MessagesRoute.NewMessage -> {
                    val sharingSummary = when {
                        pendingAttachments.size == 1 ->
                            "Attaching ${pendingAttachments.first().displayName}"
                        pendingAttachments.size > 1 ->
                            "Attaching ${pendingAttachments.size} items"
                        draftText.isNotBlank() ->
                            "Choose a person for your message"
                        else -> null
                    }
                    NewMessageContent(
                        contacts = contacts,
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        sharingSummary = sharingSummary,
                        onPickContact = { contact ->
                            activityScope.launch { openThreadForAddressAsync(contact.phoneNumber) }
                        },
                        onPickRawNumber = { number ->
                            activityScope.launch { openThreadForAddressAsync(number) }
                        },
                        onBack = {
                            pendingAttachments = emptyList()
                            route = MessagesRoute.List
                        },
                    )
                }

                is MessagesRoute.Deleted -> {
                    DeletedThreadsContent(
                        deletedThreads = deletedThreads,
                        nowMillis = nowMillis,
                        onOpenDeletedThread = { t -> route = MessagesRoute.DeletedDetail(t.threadId) },
                        onOpenErase = { route = MessagesRoute.Erase },
                        onBack = { route = MessagesRoute.List },
                    )
                }

                is MessagesRoute.DeletedDetail -> {
                    val thread = deletedThreads.firstOrNull { it.threadId == r.threadId }
                    if (thread != null) {
                        DeletedThreadDetailContent(
                            thread = thread,
                            nowMillis = nowMillis,
                            onPutBack = {
                                route = MessagesRoute.List
                                activityScope.launch {
                                    withContext(Dispatchers.IO) { repository.restoreThread(thread.threadId) }
                                    refreshDataNow()
                                }
                            },
                            onBack = { route = MessagesRoute.Deleted },
                        )
                    }
                }

                is MessagesRoute.Erase -> {
                    EraseThreadsContent(
                        deletedCount = deletedThreads.size,
                        onConfirmErase = {
                            route = MessagesRoute.List
                            activityScope.launch {
                                withContext(Dispatchers.IO) { repository.eraseAllDeletedThreads() }
                                refreshDataNow()
                            }
                        },
                        onBack = { route = MessagesRoute.Deleted },
                    )
                }
            }
        }
    }

    companion object {
        private const val OBSERVER_DEBOUNCE_MILLIS = 100L
    }
}
