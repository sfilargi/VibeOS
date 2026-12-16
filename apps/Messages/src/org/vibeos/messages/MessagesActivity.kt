/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.content.Intent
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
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
 */
open class MessagesActivity : ComponentActivity() {

    private lateinit var repository: MessagesRepository

    private var activeThreads by mutableStateOf<List<MessageThread>>(emptyList())
    private var deletedThreads by mutableStateOf<List<MessageThread>>(emptyList())
    private var contacts by mutableStateOf<List<ContactEntry>>(emptyList())
    private var route by mutableStateOf<MessagesRoute>(MessagesRoute.List)
    private var ephemeralThread by mutableStateOf<MessageThread?>(null)
    private var draftText by mutableStateOf("")
    private var searchQuery by mutableStateOf("")
    private var pendingAttachments by mutableStateOf<List<MessageAttachment>>(emptyList())
    private var nowMillis by mutableLongStateOf(System.currentTimeMillis())

    private val smsObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refreshData()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        repository = MessagesRepository(applicationContext)
        refreshData()
        handleIncomingIntent(intent)

        runCatching {
            contentResolver.registerContentObserver(Telephony.MmsSms.CONTENT_URI, true, smsObserver)
            contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, smsObserver)
        }

        setContent {
            MessagesRoot()
        }
    }

    override fun onResume() {
        super.onResume()
        repository.flushPendingMessages()
        refreshData()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        refreshData()
        handleIncomingIntent(intent)
    }

    override fun onDestroy() {
        runCatching { contentResolver.unregisterContentObserver(smsObserver) }
        super.onDestroy()
    }

    private fun refreshData() {
        nowMillis = System.currentTimeMillis()
        val (active, deleted) = repository.loadAllThreads()
        activeThreads = active
        deletedThreads = deleted
        val currentRoute = route
        if (currentRoute is MessagesRoute.Conversation) {
            val matched = active.firstOrNull { it.threadId == currentRoute.threadId }
            if (matched != null) {
                ephemeralThread = null
                if (matched.unread) {
                    repository.markThreadRead(matched.threadId)
                    activeThreads = active.map {
                        if (it.threadId == matched.threadId) it.copy(unread = false) else it
                    }
                }
            }
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action

        // 1. Opened from a Ledger notification
        val extraThreadId = intent.getLongExtra(MessagesNotifier.EXTRA_THREAD_ID, -1L)
        if (extraThreadId > 0L) {
            openThreadById(extraThreadId, intent.getStringExtra(MessagesNotifier.EXTRA_ADDRESS))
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
                    openThreadForAddress(firstRecipient)
                } else {
                    openNewMessagePicker()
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
                pendingAttachments = uris.map { repository.describeAttachmentUri(it, intent.type) }
            }
            openNewMessagePicker()
        }
    }

    private fun openThreadById(threadId: Long, fallbackAddress: String?) {
        val existing = activeThreads.firstOrNull { it.threadId == threadId }
        if (existing != null) {
            repository.markThreadRead(existing.threadId)
            ephemeralThread = null
            route = MessagesRoute.Conversation(existing.threadId)
            refreshData()
        } else if (!fallbackAddress.isNullOrBlank()) {
            openThreadForAddress(fallbackAddress)
        }
    }

    private fun openThreadForAddress(address: String) {
        val thread = repository.findOrPrepareThreadForAddress(address)
        if (thread.unread) {
            repository.markThreadRead(thread.threadId)
        }
        ephemeralThread = if (thread.messages.isEmpty()) thread else null
        route = MessagesRoute.Conversation(thread.threadId)
        refreshData()
    }

    private fun openNewMessagePicker() {
        contacts = repository.loadContacts()
        searchQuery = ""
        route = MessagesRoute.NewMessage
    }

    private fun currentThread(threadId: Long): MessageThread? =
        activeThreads.firstOrNull { it.threadId == threadId }
            ?: ephemeralThread?.takeIf { it.threadId == threadId }

    private fun sendCurrentDraft(thread: MessageThread) {
        val text = draftText.trim()
        val attachments = pendingAttachments
        if (text.isEmpty() && attachments.isEmpty()) return

        if (attachments.isNotEmpty()) {
            repository.sendMmsMessage(thread.address, text, attachments)
        } else {
            repository.sendTextMessage(thread.address, text)
        }
        draftText = ""
        pendingAttachments = emptyList()
        ephemeralThread = null
        refreshData()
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
                            repository.markThreadRead(thread.threadId)
                            draftText = ""
                            ephemeralThread = null
                            route = MessagesRoute.Conversation(thread.threadId)
                            refreshData()
                        },
                        onNewMessage = { openNewMessagePicker() },
                        onOpenDeleted = { route = MessagesRoute.Deleted },
                        onClose = { finish() },
                    )
                }

                is MessagesRoute.Conversation -> {
                    val thread = currentThread(r.threadId)
                    if (thread == null) {
                        route = MessagesRoute.List
                    } else {
                        ConversationContent(
                            thread = thread,
                            draft = draftText,
                            onDraftChange = { draftText = it },
                            nowMillis = nowMillis,
                            pendingAttachments = pendingAttachments,
                            onRemoveAttachment = { att ->
                                pendingAttachments = pendingAttachments.filterNot { it.id == att.id }
                            },
                            onSend = { sendCurrentDraft(thread) },
                            onOpenAttachment = ::openAttachment,
                            onOpenDetails = { route = MessagesRoute.Details(thread.threadId) },
                            onDeleteThread = {
                                repository.softDeleteThread(thread)
                                ephemeralThread = null
                                route = MessagesRoute.List
                                refreshData()
                            },
                            onBack = {
                                ephemeralThread = null
                                route = MessagesRoute.List
                            },
                        )
                    }
                }

                is MessagesRoute.Details -> {
                    val thread = currentThread(r.threadId)
                    if (thread == null) {
                        route = MessagesRoute.List
                    } else {
                        ThreadDetailsContent(
                            thread = thread,
                            onOpenInPeople = thread.contactLookupUri?.let { uri ->
                                { openContactInPeople(uri) }
                            },
                            onDelete = {
                                repository.softDeleteThread(thread)
                                ephemeralThread = null
                                route = MessagesRoute.List
                                refreshData()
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
                        onPickContact = { contact -> openThreadForAddress(contact.phoneNumber) },
                        onPickRawNumber = { number -> openThreadForAddress(number) },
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
                    if (thread == null) {
                        route = MessagesRoute.Deleted
                    } else {
                        DeletedThreadDetailContent(
                            thread = thread,
                            nowMillis = nowMillis,
                            onPutBack = {
                                repository.restoreThread(thread.threadId)
                                route = MessagesRoute.List
                                refreshData()
                            },
                            onBack = { route = MessagesRoute.Deleted },
                        )
                    }
                }

                is MessagesRoute.Erase -> {
                    EraseThreadsContent(
                        deletedCount = deletedThreads.size,
                        onConfirmErase = {
                            repository.eraseAllDeletedThreads()
                            route = MessagesRoute.List
                            refreshData()
                        },
                        onBack = { route = MessagesRoute.Deleted },
                    )
                }
            }
        }
    }
}
