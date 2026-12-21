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
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.Telephony
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Navigation destinations within VibeMessages (VibeOS v5). */
sealed interface MessagesRoute {
    data object List : MessagesRoute
    data class Conversation(val threadId: Long) : MessagesRoute
    data class Attach(val threadId: Long) : MessagesRoute
    data class Details(val threadId: Long) : MessagesRoute
    data object NewChat : MessagesRoute
    data object Search : MessagesRoute
    data object Archived : MessagesRoute
    data object Settings : MessagesRoute
    data object Notifications : MessagesRoute
    data object Blocked : MessagesRoute
    data object Deleted : MessagesRoute
    data class DeletedDetail(val threadId: Long) : MessagesRoute
    data object Erase : MessagesRoute
}

/**
 * Main VibeMessages activity hosting the VibeOS v5 messaging screens:
 * thread list, conversation transcript, attach sheet, details, new conversation,
 * search, archived, settings, notifications, spam/blocked, soft-deleted, and 2-step erase,
 * plus `ACTION_SEND` / `ACTION_SEND_MULTIPLE` sharing.
 *
 * All ContentProvider, SQLite, attachment, and SmsManager I/O executes on `Dispatchers.IO`.
 */
open class MessagesActivity : ComponentActivity() {

    private lateinit var repository: MessagesRepository
    private lateinit var prefs: MessagesPrefs
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var activeThreads by mutableStateOf<List<MessageThread>>(emptyList())
    /** Thread archived by the last swipe, while its Undo is offered. */
    private var undoArchiveThreadId by mutableStateOf<Long?>(null)
    private var deletedThreads by mutableStateOf<List<MessageThread>>(emptyList())
    private var contacts by mutableStateOf<List<ContactEntry>>(emptyList())
    private var prefsState by mutableStateOf(MessagesPreferencesState())
    private var route by mutableStateOf<MessagesRoute>(MessagesRoute.List)
    private var ephemeralThread by mutableStateOf<MessageThread?>(null)
    private var draftText by mutableStateOf("")
    private var pendingAttachments by mutableStateOf<List<MessageAttachment>>(emptyList())
    private var sendError by mutableStateOf<String?>(null)
    private var nowMillis by mutableLongStateOf(System.currentTimeMillis())
    private var initialLoadDone by mutableStateOf(false)

    private var refreshJob: Job? = null
    private var airplaneReceiverRegistered = false
    private var pendingAttachReturnThreadId: Long? = null
    private var pendingCameraCaptureUri: Uri? = null

    private val openDocumentsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        val returnThreadId = pendingAttachReturnThreadId
        pendingAttachReturnThreadId = null
        if (uris.isNotEmpty()) {
            activityScope.launch {
                val described = withContext(Dispatchers.IO) {
                    uris.map { uri -> repository.describeAttachmentUri(uri, null) }
                }
                pendingAttachments = pendingAttachments + described
            }
        }
        if (returnThreadId != null) {
            route = MessagesRoute.Conversation(returnThreadId)
        }
    }

    // Launches MediaStore.ACTION_IMAGE_CAPTURE with MediaStore.EXTRA_OUTPUT and explicit read/write
    // URI permission grants (ActivityResultContracts.TakePicture, ActivityResultContracts.kt:276-294).
    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { captured: Boolean ->
        val returnThreadId = pendingAttachReturnThreadId
        val captureUri = pendingCameraCaptureUri
        pendingAttachReturnThreadId = null
        pendingCameraCaptureUri = null
        if (captureUri != null) {
            activityScope.launch {
                if (captured) {
                    val described = withContext(Dispatchers.IO) {
                        val att = repository.describeAttachmentUri(captureUri, "image/jpeg")
                        if (att.sizeBytes > 0L) {
                            att
                        } else {
                            contentResolver.delete(captureUri, null, null)
                            null
                        }
                    }
                    if (described != null) {
                        pendingAttachments = pendingAttachments + described
                    } else {
                        Log.w(TAG, "Camera capture completed with empty output for $captureUri")
                        sendError = "Could not attach photo from camera."
                    }
                } else {
                    withContext(Dispatchers.IO) {
                        contentResolver.delete(captureUri, null, null)
                    }
                }
            }
        }
        if (returnThreadId != null) {
            route = MessagesRoute.Conversation(returnThreadId)
        }
    }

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
        if (savedInstanceState != null) {
            if (savedInstanceState.containsKey(STATE_PENDING_ATTACH_THREAD_ID)) {
                pendingAttachReturnThreadId = savedInstanceState.getLong(STATE_PENDING_ATTACH_THREAD_ID)
            }
            pendingCameraCaptureUri = savedInstanceState.getString(STATE_PENDING_CAMERA_URI)?.let(Uri::parse)
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        repository = MessagesRepository(applicationContext)
        prefs = MessagesPrefs(applicationContext)

        runCatching {
            contentResolver.registerContentObserver(Telephony.MmsSms.CONTENT_URI, true, smsObserver)
            contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, smsObserver)
        }.onFailure { e ->
            Log.w(TAG, "Could not register Telephony ContentObserver", e)
        }

        setContent {
            VibeTheme {
                MessagesRoot()
            }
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
            }.onFailure { e ->
                Log.w(TAG, "Could not register airplane mode receiver", e)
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

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingAttachReturnThreadId?.let { outState.putLong(STATE_PENDING_ATTACH_THREAD_ID, it) }
        pendingCameraCaptureUri?.let { outState.putString(STATE_PENDING_CAMERA_URI, it.toString()) }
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
        val activeConversationId = when (currentRoute) {
            is MessagesRoute.Conversation -> currentRoute.threadId
            is MessagesRoute.Attach -> currentRoute.threadId
            else -> null
        }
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
            // Auto-unarchive threads that received a newer message since being archived.
            for (thread in finalActive) {
                prefs.isThreadArchived(thread.threadId, thread.lastTimestampMillis)
            }
            val loadedPrefs = prefs.loadState()
            Triple(finalActive, loadedDeleted, loadedPrefs)
        }
        nowMillis = System.currentTimeMillis()
        activeThreads = result.first
        deletedThreads = result.second
        prefsState = result.third
        if (activeConversationId != null && result.first.any { it.threadId == activeConversationId }) {
            ephemeralThread = null
        }
        initialLoadDone = true
    }

    private fun refreshPrefsAsync() {
        activityScope.launch {
            prefsState = withContext(Dispatchers.IO) { prefs.loadState() }
        }
    }

    private suspend fun handleIncomingIntentAsync(intent: Intent?) {
        if (intent == null) return
        val action = intent.action

        // 1. Opened from a notification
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
                    openNewChatPickerAsync()
                }
                return
            }
        }

        // 3. ACTION_SEND / ACTION_SEND_MULTIPLE from VibePhotos, VibeFiles, or Browser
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
            openNewChatPickerAsync()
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
            Log.e(TAG, "Could not open or create conversation for $address")
            return
        }
        sendError = null
        ephemeralThread = if (thread.messages.isEmpty()) thread else null
        route = MessagesRoute.Conversation(thread.threadId)
        refreshDataNow()
    }

    private suspend fun openNewChatPickerAsync() {
        route = MessagesRoute.NewChat
        contacts = withContext(Dispatchers.IO) { repository.loadContacts() }
    }

    private fun currentThread(threadId: Long): MessageThread? =
        activeThreads.firstOrNull { it.threadId == threadId }
            ?: ephemeralThread?.takeIf { it.threadId == threadId }

    private fun openThreadFromList(thread: MessageThread) {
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
    }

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
            if (attachment.isImage || attachment.isVideo) {
                setPackage("org.vibeos.photos")
            }
        }
        runCatching { startActivity(viewIntent) }.onFailure {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, attachment.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { startActivity(fallback) }.onFailure { e ->
                Log.w(TAG, "No activity available to view attachment ${attachment.mimeType}", e)
            }
        }
    }

    private fun dialAddress(address: String) {
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(address)}"))
        runCatching { startActivity(dialIntent) }.onFailure { e ->
            Log.w(TAG, "Could not launch dialer for $address", e)
        }
    }

    private fun openContactForThread(thread: MessageThread) {
        val lookupUri = thread.contactLookupUri
        if (!lookupUri.isNullOrBlank()) {
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(lookupUri)).apply {
                setPackage("org.vibeos.people")
            }
            runCatching { startActivity(viewIntent) }.onFailure {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(lookupUri))) }
                    .onFailure { e -> Log.w(TAG, "Could not open contact $lookupUri", e) }
            }
        } else {
            val insertIntent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                type = ContactsContract.RawContacts.CONTENT_TYPE
                putExtra(ContactsContract.Intents.Insert.PHONE, thread.address)
            }
            runCatching { startActivity(insertIntent) }.onFailure { e ->
                Log.w(TAG, "Could not open insert contact intent", e)
            }
        }
    }

    private fun openNotificationChannelSettings() {
        MessagesNotifier.ensureChannel(applicationContext)
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, MessagesNotifier.CHANNEL_ID)
        }
        runCatching { startActivity(intent) }.onFailure {
            openAppNotificationSettings()
        }
    }

    private fun openAppNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        runCatching { startActivity(intent) }.onFailure { e ->
            Log.w(TAG, "Could not open notification settings", e)
        }
    }

    private fun openDisplaySettings() {
        runCatching { startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }.onFailure { e ->
            Log.w(TAG, "Could not open display settings", e)
        }
    }

    private fun launchAttachmentPicker(threadId: Long, option: AttachOptionKind) {
        when (option) {
            AttachOptionKind.Gallery -> {
                pendingAttachReturnThreadId = threadId
                openDocumentsLauncher.launch(arrayOf("image/*", "video/*"))
            }
            AttachOptionKind.Camera -> {
                activityScope.launch {
                    val captureUri = runCatching {
                        withContext(Dispatchers.IO) {
                            MmsFileProvider.createCameraCaptureUri(applicationContext)
                        }
                    }.onFailure { e ->
                        Log.e(TAG, "Failed to prepare camera capture output file", e)
                    }.getOrNull()
                    if (captureUri == null) {
                        sendError = "Could not open camera."
                        route = MessagesRoute.Conversation(threadId)
                        return@launch
                    }
                    pendingAttachReturnThreadId = threadId
                    pendingCameraCaptureUri = captureUri
                    runCatching {
                        takePictureLauncher.launch(captureUri)
                    }.onFailure { e ->
                        Log.e(TAG, "No camera activity available for ACTION_IMAGE_CAPTURE", e)
                        pendingAttachReturnThreadId = null
                        pendingCameraCaptureUri = null
                        withContext(Dispatchers.IO) {
                            contentResolver.delete(captureUri, null, null)
                        }
                        sendError = "Could not open camera."
                        route = MessagesRoute.Conversation(threadId)
                    }
                }
            }
            AttachOptionKind.Files -> {
                pendingAttachReturnThreadId = threadId
                openDocumentsLauncher.launch(arrayOf("*/*"))
            }
            // Location, Contact, ScheduleSend, Stickers, Voice: no backend yet (DECISION)
            else -> {
                route = MessagesRoute.Conversation(threadId)
            }
        }
    }

    private fun MessageThread.toConversationRowModel(
        now: Long,
        zone: ZoneId,
        useDeletedTime: Boolean = false,
    ): ConversationRowModel {
        val ts = if (useDeletedTime) (deletedAtMillis ?: lastTimestampMillis) else lastTimestampMillis
        return ConversationRowModel(
            id = threadId,
            name = displayName,
            time = MessagesFormatting.formatV5ThreadStamp(ts, now, zone),
            snippet = MessagesFormatting.formatThreadPreview(lastMessage),
            unread = !useDeletedTime && unread,
            initial = MessagesFormatting.initialForName(displayName),
            automated = (senderKind == SenderKind.Machine),
        )
    }

    @Composable
    private fun MessagesRoot() {
        val zone = ZoneId.systemDefault()

        // Partition active threads into inbox vs archived using persisted archive timestamps.
        val (inboxThreads, archivedThreads) = remember(activeThreads, prefsState) {
            val archivedMap = prefsState.archivedTimestamps
            val pinnedIds = prefsState.pinnedThreadIds
            val inbox = mutableListOf<MessageThread>()
            val archived = mutableListOf<MessageThread>()
            for (t in activeThreads) {
                val archivedAt = archivedMap[t.threadId]
                if (archivedAt != null && t.lastTimestampMillis <= archivedAt) {
                    archived += t
                } else {
                    inbox += t
                }
            }
            val sortedInbox = inbox.sortedWith(
                compareByDescending<MessageThread> { it.threadId in pinnedIds }
                    .thenByDescending { it.lastTimestampMillis },
            )
            sortedInbox to archived
        }

        LaunchedEffect(route, activeThreads, deletedThreads, ephemeralThread, initialLoadDone) {
            if (!initialLoadDone) return@LaunchedEffect
            when (val r = route) {
                is MessagesRoute.Conversation -> {
                    if (currentThread(r.threadId) == null) route = MessagesRoute.List
                }
                is MessagesRoute.Attach -> {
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
                is MessagesRoute.Attach -> MessagesRoute.Conversation(r.threadId)
                is MessagesRoute.Details -> MessagesRoute.Conversation(r.threadId)
                is MessagesRoute.Notifications -> MessagesRoute.Settings
                is MessagesRoute.Blocked -> MessagesRoute.Settings
                is MessagesRoute.DeletedDetail -> MessagesRoute.Deleted
                is MessagesRoute.Erase -> MessagesRoute.Deleted
                is MessagesRoute.NewChat -> {
                    pendingAttachments = emptyList()
                    MessagesRoute.List
                }
                else -> {
                    ephemeralThread = null
                    MessagesRoute.List
                }
            }
        }

        when (val r = route) {
            is MessagesRoute.List -> {
                val rows = remember(inboxThreads, nowMillis, zone) {
                    inboxThreads.map { it.toConversationRowModel(nowMillis, zone) }
                }
                MsgListScreen(
                    conversations = rows,
                    archivedCount = archivedThreads.size,
                    showArchivedRow = true,
                    deletedCount = deletedThreads.size,
                    onOpenConversation = { id ->
                        inboxThreads.firstOrNull { it.threadId == id }?.let(::openThreadFromList)
                    },
                    onStartChat = { activityScope.launch { openNewChatPickerAsync() } },
                    onSearch = { route = MessagesRoute.Search },
                    onSettings = {
                        refreshPrefsAsync()
                        route = MessagesRoute.Settings
                    },
                    onOpenArchived = { route = MessagesRoute.Archived },
                    onOpenDeleted = { route = MessagesRoute.Deleted },
                    onClose = { finish() },
                    onArchiveConversation = { id ->
                        inboxThreads.firstOrNull { it.threadId == id }?.let { thread ->
                            prefs.archiveThread(thread.threadId, thread.lastTimestampMillis)
                            refreshPrefsAsync()
                            undoArchiveThreadId = thread.threadId
                        }
                    },
                    showArchivedUndo = undoArchiveThreadId != null,
                    onUndoArchive = {
                        undoArchiveThreadId?.let { prefs.unarchiveThread(it) }
                        refreshPrefsAsync()
                        undoArchiveThreadId = null
                    },
                )
                LaunchedEffect(undoArchiveThreadId) {
                    if (undoArchiveThreadId != null) {
                        delay(ARCHIVE_UNDO_MS)
                        undoArchiveThreadId = null
                    }
                }
            }

            is MessagesRoute.Conversation -> {
                val thread = currentThread(r.threadId)
                if (thread != null) {
                    val items = remember(thread, nowMillis, zone) {
                        buildV5TranscriptItems(thread, nowMillis, zone)
                    }
                    MsgConversationScreen(
                        title = thread.displayName,
                        items = items,
                        isAutomated = (thread.senderKind == SenderKind.Machine),
                        draft = draftText,
                        onDraftChange = {
                            draftText = it
                            sendError = null
                        },
                        pendingAttachments = pendingAttachments,
                        errorMessage = sendError,
                        onRemoveAttachment = { att ->
                            pendingAttachments = pendingAttachments.filterNot { it.id == att.id }
                        },
                        onSend = { sendCurrentDraft(thread) },
                        onAttach = { route = MessagesRoute.Attach(thread.threadId) },
                        onCall = { dialAddress(thread.address) },
                        onVideoCall = { dialAddress(thread.address) },
                        onDetails = { route = MessagesRoute.Details(thread.threadId) },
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
                        onOpenAttachment = ::openAttachment,
                    )
                }
            }

            is MessagesRoute.Attach -> {
                val thread = currentThread(r.threadId)
                if (thread != null) {
                    val items = remember(thread, nowMillis, zone) {
                        buildV5TranscriptItems(thread, nowMillis, zone)
                    }
                    MsgAttachScreen(
                        title = thread.displayName,
                        items = items,
                        onBack = { route = MessagesRoute.List },
                        onCall = { dialAddress(thread.address) },
                        onVideoCall = { dialAddress(thread.address) },
                        onDetails = { route = MessagesRoute.Details(thread.threadId) },
                        onClose = { route = MessagesRoute.Conversation(thread.threadId) },
                        onSelectOption = { option -> launchAttachmentPicker(thread.threadId, option) },
                    )
                }
            }

            is MessagesRoute.Details -> {
                val thread = currentThread(r.threadId)
                if (thread != null) {
                    val isArchived = prefsState.archivedTimestamps.containsKey(thread.threadId)
                    val isPinned = thread.threadId in prefsState.pinnedThreadIds
                    val notificationsEnabled = thread.threadId !in prefsState.mutedThreadIds
                    val mediaCount = remember(thread.messages) {
                        thread.messages.sumOf { msg -> msg.attachments.count { it.isImage || it.isVideo } }
                    }
                    val mediaSubtitle = when (mediaCount) {
                        0 -> "None yet"
                        1 -> "1 item"
                        else -> "$mediaCount items"
                    }
                    val subtitle = if (thread.senderKind == SenderKind.Machine) {
                        "Automated · ${thread.address}"
                    } else {
                        "Mobile · ${thread.address}"
                    }
                    MsgDetailsScreen(
                        name = thread.displayName,
                        subtitle = subtitle,
                        notificationsEnabled = notificationsEnabled,
                        onNotificationsChange = { enabled ->
                            prefs.setMuted(thread.threadId, !enabled)
                            refreshPrefsAsync()
                        },
                        soundLabel = "Default",
                        onSoundClick = ::openNotificationChannelSettings,
                        pinned = isPinned,
                        onPinnedChange = { pinned ->
                            prefs.setPinned(thread.threadId, pinned)
                            refreshPrefsAsync()
                        },
                        mediaSubtitle = mediaSubtitle,
                        onMediaClick = {
                            val firstMedia = thread.messages.flatMap { it.attachments }
                                .firstOrNull { it.isImage || it.isVideo }
                            if (firstMedia != null) openAttachment(firstMedia)
                        },
                        isArchived = isArchived,
                        onArchiveClick = {
                            if (isArchived) {
                                prefs.unarchiveThread(thread.threadId)
                            } else {
                                prefs.archiveThread(thread.threadId, thread.lastTimestampMillis)
                            }
                            refreshPrefsAsync()
                            route = MessagesRoute.List
                        },
                        onBlockClick = {
                            activityScope.launch {
                                withContext(Dispatchers.IO) {
                                    if (prefs.canUseBlockedNumberProvider()) {
                                        prefs.blockNumber(thread.address)
                                    }
                                    prefs.archiveThread(thread.threadId, thread.lastTimestampMillis)
                                }
                                refreshDataNow()
                                route = MessagesRoute.List
                            }
                        },
                        onDeleteClick = {
                            ephemeralThread = null
                            route = MessagesRoute.List
                            activityScope.launch {
                                withContext(Dispatchers.IO) { repository.softDeleteThread(thread) }
                                refreshDataNow()
                            }
                        },
                        onCallClick = { dialAddress(thread.address) },
                        onVideoClick = { dialAddress(thread.address) },
                        onContactClick = { openContactForThread(thread) },
                        onBack = { route = MessagesRoute.Conversation(thread.threadId) },
                    )
                }
            }

            is MessagesRoute.NewChat -> {
                val toState = rememberTextFieldState()
                val sharingSummary = when {
                    pendingAttachments.size == 1 -> "Attaching ${pendingAttachments.first().displayName}"
                    pendingAttachments.size > 1 -> "Attaching ${pendingAttachments.size} items"
                    draftText.isNotBlank() -> "Choose a person for your message"
                    else -> null
                }
                val (topContacts, remainingContacts) = remember(contacts, activeThreads) {
                    val recentAddresses = activeThreads
                        .asSequence()
                        .filter { it.senderKind == SenderKind.Person }
                        .map { MessagesFormatting.normalizeAddress(it.address) }
                        .take(4)
                        .toSet()
                    val top = contacts.filter {
                        MessagesFormatting.normalizeAddress(it.phoneNumber) in recentAddresses
                    }.take(4)
                    val topIds = top.map { it.id }.toSet()
                    top to contacts.filterNot { it.id in topIds }
                }
                MsgNewChatScreen(
                    topContacts = topContacts,
                    allContacts = remainingContacts,
                    toState = toState,
                    sharingSummary = sharingSummary,
                    onPickContact = { contact ->
                        activityScope.launch { openThreadForAddressAsync(contact.phoneNumber) }
                    },
                    onPickRawNumber = { number ->
                        activityScope.launch { openThreadForAddressAsync(number) }
                    },
                    onCreateGroup = {},
                    onCancel = {
                        pendingAttachments = emptyList()
                        route = MessagesRoute.List
                    },
                )
            }

            is MessagesRoute.Search -> {
                val queryState = rememberTextFieldState()
                var selectedFilter by rememberSaveable { mutableStateOf("") }
                val q = queryState.text.toString().trim().lowercase()
                val pinnedIds = prefsState.pinnedThreadIds

                val results = remember(activeThreads, q, selectedFilter, pinnedIds, nowMillis, zone) {
                    if (q.isEmpty() && selectedFilter.isEmpty()) {
                        emptyList()
                    } else {
                        val matches = mutableListOf<SearchResultItem>()
                        for (thread in activeThreads) {
                            if (selectedFilter == "Unread" && !thread.unread) continue
                            if (selectedFilter == "Starred" && thread.threadId !in pinnedIds) continue
                            for (msg in thread.messages.asReversed()) {
                                val filterOk = when (selectedFilter) {
                                    "Images" -> msg.attachments.any { it.isImage }
                                    "Videos" -> msg.attachments.any { it.isVideo }
                                    "Links" -> MessagesFormatting.containsLink(msg.text)
                                    "Places" -> msg.text.contains("maps.", ignoreCase = true) ||
                                        msg.text.contains("geo:", ignoreCase = true)
                                    else -> true
                                }
                                if (!filterOk) continue
                                val textToSearch = MessagesFormatting.formatThreadPreview(msg)
                                val queryOk = q.isEmpty() ||
                                    msg.text.lowercase().contains(q) ||
                                    thread.displayName.lowercase().contains(q) ||
                                    thread.address.lowercase().contains(q)
                                if (queryOk) {
                                    matches += SearchResultItem(
                                        threadId = thread.threadId,
                                        name = thread.displayName,
                                        text = textToSearch,
                                        time = MessagesFormatting.formatV5ThreadStamp(msg.timestampMillis, nowMillis, zone),
                                        initial = MessagesFormatting.initialForName(thread.displayName),
                                    )
                                }
                            }
                        }
                        matches
                    }
                }

                MsgSearchScreen(
                    queryState = queryState,
                    selectedFilter = selectedFilter,
                    onSelectFilter = { selectedFilter = it },
                    results = results,
                    onResultClick = { item ->
                        activeThreads.firstOrNull { it.threadId == item.threadId }?.let(::openThreadFromList)
                    },
                    onBack = { route = MessagesRoute.List },
                )
            }

            is MessagesRoute.Archived -> {
                val rows = remember(archivedThreads, nowMillis, zone) {
                    archivedThreads.map { it.toConversationRowModel(nowMillis, zone) }
                }
                MsgArchivedScreen(
                    conversations = rows,
                    onOpenConversation = { id ->
                        archivedThreads.firstOrNull { it.threadId == id }?.let(::openThreadFromList)
                    },
                    onBack = { route = MessagesRoute.List },
                )
            }

            is MessagesRoute.Settings -> {
                val blockedCount = prefsState.blockedNumbers.size
                MsgSettingsScreen(
                    chatFeaturesSubtitle = "SMS and MMS",
                    blockedSubtitle = "$blockedCount blocked",
                    outgoingSounds = prefsState.outgoingSounds,
                    onOutgoingSoundsChange = { enabled ->
                        prefs.setOutgoingSounds(enabled)
                        refreshPrefsAsync()
                    },
                    onNotifications = { route = MessagesRoute.Notifications },
                    onAppearance = ::openDisplaySettings,
                    onBlocked = {
                        refreshPrefsAsync()
                        route = MessagesRoute.Blocked
                    },
                    onBack = { route = MessagesRoute.List },
                )
            }

            is MessagesRoute.Notifications -> {
                MsgNotificationsScreen(
                    showNotifications = prefsState.showNotifications,
                    onShowNotificationsChange = { enabled ->
                        prefs.setShowNotifications(enabled)
                        refreshPrefsAsync()
                    },
                    showOnLockScreen = prefsState.showOnLockScreen,
                    onShowOnLockScreenChange = { enabled ->
                        prefs.setShowOnLockScreen(enabled)
                        refreshPrefsAsync()
                    },
                    popOnScreen = prefsState.popOnScreen,
                    onPopOnScreenChange = { enabled ->
                        prefs.setPopOnScreen(enabled)
                        refreshPrefsAsync()
                    },
                    bubblesEnabled = prefsState.bubblesEnabled,
                    onBubblesChange = { enabled ->
                        prefs.setBubblesEnabled(enabled)
                        refreshPrefsAsync()
                    },
                    vibrateEnabled = prefsState.vibrateEnabled,
                    onVibrateChange = { enabled ->
                        prefs.setVibrateEnabled(enabled)
                        refreshPrefsAsync()
                    },
                    soundLabel = "Default",
                    onSoundClick = ::openNotificationChannelSettings,
                    dotLabel = if (prefsState.showNotifications) "On" else "Off",
                    onDotClick = ::openAppNotificationSettings,
                    onBack = { route = MessagesRoute.Settings },
                )
            }

            is MessagesRoute.Blocked -> {
                MsgBlockedScreen(
                    spamProtection = prefsState.spamProtection,
                    onSpamProtectionChange = { enabled ->
                        prefs.setSpamProtection(enabled)
                        refreshPrefsAsync()
                    },
                    blockedNumbers = prefsState.blockedNumbers,
                    onUnblockNumber = { number ->
                        activityScope.launch {
                            withContext(Dispatchers.IO) { prefs.unblockNumber(number) }
                            refreshPrefsAsync()
                        }
                    },
                    onAddNumber = { number ->
                        activityScope.launch {
                            withContext(Dispatchers.IO) { prefs.blockNumber(number) }
                            refreshPrefsAsync()
                        }
                    },
                    spamConversationsSubtitle = MessagesFormatting.conversationCountLabel(0),
                    canBlockNumbers = prefsState.canBlockNumbers,
                    onBack = { route = MessagesRoute.Settings },
                )
            }

            is MessagesRoute.Deleted -> {
                val rows = remember(deletedThreads, nowMillis, zone) {
                    deletedThreads.map { it.toConversationRowModel(nowMillis, zone, useDeletedTime = true) }
                }
                MsgDeletedScreen(
                    conversations = rows,
                    onOpenDeletedConversation = { id -> route = MessagesRoute.DeletedDetail(id) },
                    onOpenErase = { route = MessagesRoute.Erase },
                    onBack = { route = MessagesRoute.List },
                )
            }

            is MessagesRoute.DeletedDetail -> {
                val thread = deletedThreads.firstOrNull { it.threadId == r.threadId }
                if (thread != null) {
                    val items = remember(thread, nowMillis, zone) {
                        buildV5TranscriptItems(thread, nowMillis, zone, showDeliveryStatus = false)
                    }
                    MsgDeletedDetailScreen(
                        title = thread.displayName,
                        items = items,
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
                MsgEraseScreen(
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

    companion object {
        private const val TAG = "VibeMessages"
        private const val OBSERVER_DEBOUNCE_MILLIS = 100L
        /** AOSP Messaging SnackBar.java:37 LONG_DURATION_IN_MS: Undo stays 5 s after a swipe. */
        private const val ARCHIVE_UNDO_MS = 5000L
        private const val STATE_PENDING_ATTACH_THREAD_ID = "pending_attach_thread_id"
        private const val STATE_PENDING_CAMERA_URI = "pending_camera_uri"
    }
}
