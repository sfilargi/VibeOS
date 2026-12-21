/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Navigation routes inside [MailActivity]. */
sealed interface MailRoute {
    data class Inbox(val tab: MailFolderTab = MailFolderTab.Inbox) : MailRoute
    data class Folder(val mailbox: Mailbox) : MailRoute
    data class Search(val returnTab: MailFolderTab = MailFolderTab.Inbox) : MailRoute
    data class MessageDetail(val messageId: Long, val returnRoute: MailRoute) : MailRoute
    data class Compose(
        val initialDraft: ComposeDraft,
        val returnRoute: MailRoute,
        val sessionKey: Int,
    ) : MailRoute
    data class EraseConfirm(
        val singleMessageId: Long?,
        val count: Int,
        val returnRoute: MailRoute,
    ) : MailRoute
    data class AccountSetup(
        val isFirstRun: Boolean,
        val finishOnBack: Boolean = false,
        val sessionKey: Int = 0,
    ) : MailRoute
}

/**
 * Single-activity host for `VibeMail` (`org.vibeos.mail`).
 *
 * Handles:
 *  - `MAIN` / `LAUNCHER` / `APP_EMAIL`
 *  - `org.vibeos.mail.ACTION_ACCOUNT_SETTINGS` (from `VibeSettings`)
 *  - `ACTION_SENDTO` / `ACTION_VIEW` for `mailto:` URIs
 *  - `ACTION_SEND` / `ACTION_SEND_MULTIPLE` for sharing attachments from `Photos`, `Files`, and `Browser`
 */
class MailActivity : ComponentActivity() {

    private lateinit var repository: MailRepository
    private var incomingIntentState = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        repository = MailRepository(applicationContext)
        incomingIntentState.value = intent

        setContent {
            VibeTheme {
                val latestIntent by incomingIntentState
                VibeMailApp(
                    repository = repository,
                    incomingIntent = latestIntent,
                    onConsumeIntent = { incomingIntentState.value = null },
                    onCopySharedUris = { uris -> copySharedUrisToOutbox(uris) },
                    onLaunchFilesIntent = { filesIntent ->
                        try {
                            startActivity(filesIntent)
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to open attachment in Files", e)
                        }
                    },
                    onAccountSaved = { requestNotificationPermissionIfNeeded() },
                    onCloseApp = { finish() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingIntentState.value = intent
    }

    private fun copySharedUrisToOutbox(uris: List<Uri>): List<String> {
        val outboxDir = File(cacheDir, "outbox").apply { mkdirs() }
        val result = ArrayList<String>()
        for (uri in uris) {
            try {
                val displayName = resolveUriDisplayName(uri) ?: "attachment-${System.currentTimeMillis()}"
                val safeName = Rfc5322MimeParser.sanitizeFileName(displayName)
                val dest = File(outboxDir, safeName)
                contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                if (dest.exists()) {
                    result.add(dest.absolutePath)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Skipping unreadable attachment URI: $uri", e)
            }
        }
        return result
    }

    private fun resolveUriDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") {
            return uri.lastPathSegment
        }
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQ_POST_NOTIFICATIONS,
            )
        }
    }

    companion object {
        private const val TAG = "VibeMail"
        const val ACTION_ACCOUNT_SETTINGS = "org.vibeos.mail.ACTION_ACCOUNT_SETTINGS"
        const val EXTRA_MESSAGE_ID = "org.vibeos.mail.EXTRA_MESSAGE_ID"
        private const val REQ_POST_NOTIFICATIONS = 6301
    }
}

@Composable
internal fun VibeMailApp(
    repository: MailRepository,
    incomingIntent: Intent?,
    onConsumeIntent: () -> Unit,
    onCopySharedUris: (List<Uri>) -> List<String>,
    onLaunchFilesIntent: (Intent) -> Unit,
    onAccountSaved: () -> Unit = {},
    onCloseApp: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var initialLoadDone by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf<MailAccount?>(null) }
    var route by remember { mutableStateOf<MailRoute?>(null) }
    var sessionCounter by remember { mutableIntStateOf(1) }

    var currentMessages by remember { mutableStateOf<List<MailMessage>>(emptyList()) }
    var archivedCount by remember { mutableIntStateOf(0) }
    var deletedCount by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<MailMessage>>(emptyList()) }

    var openedMessage by remember { mutableStateOf<MailMessage?>(null) }
    var loadedBitmaps by remember { mutableStateOf<List<Bitmap>>(emptyList()) }

    var composeDraft by remember { mutableStateOf(ComposeDraft()) }
    var composeSending by remember { mutableStateOf(false) }
    var composeError by remember { mutableStateOf<String?>(null) }

    var accountForm by remember { mutableStateOf(AccountSetupFormState()) }
    var accountVerifying by remember { mutableStateOf(false) }
    var accountError by remember { mutableStateOf<String?>(null) }

    var syncNotice by remember { mutableStateOf<String?>(null) }
    var syncIsError by remember { mutableStateOf(false) }

    val attachLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) { onCopySharedUris(uris) }
                if (copied.isNotEmpty()) {
                    composeDraft = composeDraft.copy(
                        attachmentPaths = (composeDraft.attachmentPaths + copied).distinct(),
                    )
                }
            }
        }
    }

    fun openCompose(draft: ComposeDraft, returnRoute: MailRoute) {
        val nextKey = ++sessionCounter
        composeDraft = draft
        composeError = null
        route = MailRoute.Compose(draft, returnRoute, nextKey)
    }

    suspend fun refreshFolderCounts() {
        val (arc, del) = withContext(Dispatchers.IO) {
            repository.listMailbox(Mailbox.Archive).size to repository.listMailbox(Mailbox.Deleted).size
        }
        archivedCount = arc
        deletedCount = del
    }

    suspend fun refreshTab(tab: MailFolderTab) {
        val loaded = withContext(Dispatchers.IO) {
            when (tab) {
                MailFolderTab.Inbox -> repository.listMailbox(Mailbox.Inbox)
                MailFolderTab.Starred -> repository.listStarred()
                MailFolderTab.Sent -> repository.listMailbox(Mailbox.Sent)
                MailFolderTab.Drafts -> repository.listMailbox(Mailbox.Drafts)
            }
        }
        if ((route as? MailRoute.Inbox)?.tab == tab) {
            currentMessages = loaded
        }
        refreshFolderCounts()
    }

    suspend fun refreshFolder(mailbox: Mailbox) {
        val loaded = withContext(Dispatchers.IO) { repository.listMailbox(mailbox) }
        if ((route as? MailRoute.Folder)?.mailbox == mailbox) {
            currentMessages = loaded
        }
        refreshFolderCounts()
    }

    fun triggerSync(mailbox: Mailbox, onRefreshed: suspend () -> Unit) {
        if (account == null) return
        scope.launch {
            syncNotice = null
            syncIsError = false
            val res = withContext(Dispatchers.IO) { repository.syncMailbox(mailbox) }
            onRefreshed()
            if (res.error != null) {
                syncNotice = res.error
                syncIsError = true
            }
        }
    }

    // Load saved account (Keystore IPC) and initial Inbox list off the main thread.
    LaunchedEffect(Unit) {
        val (loadedAccount, inboxMessages, arcCount, delCount) = withContext(Dispatchers.IO) {
            val acc = repository.loadAccount()
            val inbox = repository.listMailbox(Mailbox.Inbox)
            val arc = repository.listMailbox(Mailbox.Archive).size
            val del = repository.listMailbox(Mailbox.Deleted).size
            InitialMailLoad(acc, inbox, arc, del)
        }
        account = loadedAccount
        accountForm = AccountSetupFormState.fromAccount(loadedAccount)
        currentMessages = inboxMessages
        archivedCount = arcCount
        deletedCount = delCount
        if (route == null) {
            route = if (loadedAccount != null || inboxMessages.isNotEmpty()) {
                MailRoute.Inbox(MailFolderTab.Inbox)
            } else {
                MailRoute.AccountSetup(isFirstRun = true, sessionKey = ++sessionCounter)
            }
        }
        initialLoadDone = true
    }

    // Handle external intents (mailto:, ACTION_SEND, ACTION_ACCOUNT_SETTINGS, notification tap).
    LaunchedEffect(incomingIntent, initialLoadDone) {
        if (!initialLoadDone) return@LaunchedEffect
        val intent = incomingIntent ?: return@LaunchedEffect
        val action = intent.action
        when {
            action == MailActivity.ACTION_ACCOUNT_SETTINGS -> {
                accountForm = AccountSetupFormState.fromAccount(account)
                accountError = null
                route = MailRoute.AccountSetup(
                    isFirstRun = (account == null),
                    finishOnBack = true,
                    sessionKey = ++sessionCounter,
                )
            }
            intent.hasExtra(MailActivity.EXTRA_MESSAGE_ID) -> {
                val msgId = intent.getLongExtra(MailActivity.EXTRA_MESSAGE_ID, -1L)
                val msg = if (msgId > 0L) {
                    withContext(Dispatchers.IO) { repository.getMessage(msgId) }
                } else {
                    null
                }
                if (msg != null) {
                    openedMessage = msg
                    route = MailRoute.MessageDetail(msg.id, MailRoute.Inbox(MailFolderTab.Inbox))
                }
            }
            (action == Intent.ACTION_SENDTO || action == Intent.ACTION_VIEW) &&
                intent.dataString?.startsWith("mailto:", ignoreCase = true) == true -> {
                val req = Rfc5322MimeParser.parseMailtoUri(intent.dataString.orEmpty())
                val draft = ComposeDraft(
                    mode = ComposeMode.New,
                    backLabel = "Mail",
                    fromAddress = account?.emailAddress.orEmpty(),
                    to = req.to,
                    cc = req.cc,
                    subject = req.subject,
                    body = req.body,
                )
                openCompose(draft, MailRoute.Inbox(MailFolderTab.Inbox))
            }
            action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE -> {
                val toExtras = intent.getStringArrayExtra(Intent.EXTRA_EMAIL)?.joinToString(", ").orEmpty()
                val subjectExtra = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
                val textExtra = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                val uris = ArrayList<Uri>()
                @Suppress("DEPRECATION")
                if (action == Intent.ACTION_SEND) {
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { uris.add(it) }
                } else {
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { uris.addAll(it) }
                }
                val copiedPaths = withContext(Dispatchers.IO) { onCopySharedUris(uris) }
                val draft = ComposeDraft(
                    mode = ComposeMode.New,
                    backLabel = "Mail",
                    fromAddress = account?.emailAddress.orEmpty(),
                    to = toExtras,
                    subject = subjectExtra,
                    body = textExtra,
                    attachmentPaths = copiedPaths,
                )
                openCompose(draft, MailRoute.Inbox(MailFolderTab.Inbox))
            }
        }
        onConsumeIntent()
    }

    // Load local list and trigger on-demand IMAP sync whenever a mailbox or message is opened.
    LaunchedEffect(route, account, initialLoadDone) {
        if (!initialLoadDone) return@LaunchedEffect
        when (val r = route) {
            is MailRoute.Inbox -> {
                refreshTab(r.tab)
                val syncBox = when (r.tab) {
                    MailFolderTab.Inbox -> Mailbox.Inbox
                    MailFolderTab.Starred -> Mailbox.Inbox
                    MailFolderTab.Sent -> Mailbox.Sent
                    MailFolderTab.Drafts -> Mailbox.Drafts
                }
                triggerSync(syncBox) { refreshTab(r.tab) }
            }
            is MailRoute.Folder -> {
                refreshFolder(r.mailbox)
                triggerSync(r.mailbox) { refreshFolder(r.mailbox) }
            }
            is MailRoute.Search -> {
                searchResults = if (searchQuery.isBlank()) {
                    emptyList()
                } else {
                    withContext(Dispatchers.IO) { repository.searchMessages(searchQuery) }
                }
            }
            is MailRoute.MessageDetail -> {
                val msg = withContext(Dispatchers.IO) { repository.getMessage(r.messageId) }
                if (msg == null) {
                    openedMessage = null
                    route = r.returnRoute
                } else {
                    openedMessage = if (msg.isNew) msg.copy(isNew = false) else msg
                    loadedBitmaps = emptyList()
                    if (msg.isNew) {
                        scope.launch(Dispatchers.IO) {
                            repository.markMessageRead(msg)
                        }
                    }
                    if (msg.picturesLoaded && msg.remoteImageUrls.isNotEmpty()) {
                        loadedBitmaps = withContext(Dispatchers.IO) {
                            repository.loadRemoteImagesForMessage(msg)
                        }
                    }
                }
            }
            else -> Unit
        }
    }

    val handleComposeBack: (MailRoute.Compose) -> Unit = { composeRoute ->
        val draftSnapshot = composeDraft
        route = composeRoute.returnRoute
        if (draftSnapshot.hasContent) {
            scope.launch {
                withContext(Dispatchers.IO) { repository.saveDraft(draftSnapshot) }
                if (route == MailRoute.Inbox(MailFolderTab.Drafts)) {
                    refreshTab(MailFolderTab.Drafts)
                }
            }
        }
    }

    val openMessageOrDraft: (MailMessage, MailRoute) -> Unit = { msg, returnRoute ->
        if (msg.mailbox == Mailbox.Drafts) {
            val draft = ComposeDraft(
                draftId = msg.id,
                mode = ComposeMode.Draft,
                backLabel = "Mail",
                fromAddress = account?.emailAddress ?: msg.from.address,
                to = msg.to.joinToString(", ") { it.formattedRfc5322() },
                cc = msg.cc.joinToString(", ") { it.formattedRfc5322() },
                subject = msg.subject,
                body = msg.bodyText,
                inReplyTo = msg.inReplyTo,
                references = msg.references,
                attachmentPaths = msg.attachments.mapNotNull { it.localPath },
            )
            openCompose(draft, returnRoute)
        } else {
            openedMessage = msg
            route = MailRoute.MessageDetail(msg.id, returnRoute)
        }
    }

    BackHandler(enabled = route != null && route !is MailRoute.Inbox) {
        when (val r = route) {
            null, is MailRoute.Inbox -> onCloseApp()
            is MailRoute.Folder -> route = MailRoute.Inbox(MailFolderTab.Inbox)
            is MailRoute.Search -> route = MailRoute.Inbox(r.returnTab)
            is MailRoute.MessageDetail -> route = r.returnRoute
            is MailRoute.Compose -> handleComposeBack(r)
            is MailRoute.EraseConfirm -> route = r.returnRoute
            is MailRoute.AccountSetup -> {
                if (r.isFirstRun || r.finishOnBack) {
                    onCloseApp()
                } else {
                    route = MailRoute.Inbox(MailFolderTab.Inbox)
                }
            }
        }
    }

    val nowMillis = System.currentTimeMillis()
    when (val r = route) {
        null -> Unit

        is MailRoute.Inbox -> {
            MailInboxContent(
                selectedTab = r.tab,
                messages = currentMessages,
                nowMillis = nowMillis,
                statusNotice = syncNotice,
                statusIsError = syncIsError,
                accountSettingsEmail = account?.emailAddress,
                archivedCount = archivedCount,
                deletedCount = deletedCount,
                onSelectTab = { target ->
                    syncNotice = null
                    route = MailRoute.Inbox(target)
                },
                onOpenMessage = { msg -> openMessageOrDraft(msg, r) },
                onNewMail = {
                    openCompose(
                        ComposeDraft(
                            mode = ComposeMode.New,
                            backLabel = "Mail",
                            fromAddress = account?.emailAddress.orEmpty(),
                        ),
                        r,
                    )
                },
                onOpenSearch = {
                    searchQuery = ""
                    searchResults = emptyList()
                    route = MailRoute.Search(returnTab = r.tab)
                },
                onOpenArchive = {
                    syncNotice = null
                    route = MailRoute.Folder(Mailbox.Archive)
                },
                onOpenDeleted = {
                    syncNotice = null
                    route = MailRoute.Folder(Mailbox.Deleted)
                },
                onOpenAccountSettings = {
                    accountForm = AccountSetupFormState.fromAccount(account)
                    accountError = null
                    route = MailRoute.AccountSetup(
                        isFirstRun = false,
                        sessionKey = ++sessionCounter,
                    )
                },
                onClose = onCloseApp,
            )
        }

        is MailRoute.Folder -> {
            MailFolderContent(
                mailbox = r.mailbox,
                messages = currentMessages,
                nowMillis = nowMillis,
                statusNotice = syncNotice,
                statusIsError = syncIsError,
                onOpenMessage = { msg -> openMessageOrDraft(msg, r) },
                onEraseAllDeleted = {
                    route = MailRoute.EraseConfirm(
                        singleMessageId = null,
                        count = currentMessages.size,
                        returnRoute = r,
                    )
                },
                onBack = { route = MailRoute.Inbox(MailFolderTab.Inbox) },
            )
        }

        is MailRoute.Search -> {
            MailSearchContent(
                query = searchQuery,
                results = searchResults,
                nowMillis = nowMillis,
                onQueryChange = { next ->
                    searchQuery = next
                    scope.launch {
                        searchResults = if (next.isBlank()) {
                            emptyList()
                        } else {
                            withContext(Dispatchers.IO) { repository.searchMessages(next) }
                        }
                    }
                },
                onOpenMessage = { msg -> openMessageOrDraft(msg, r) },
                onBack = { route = MailRoute.Inbox(r.returnTab) },
            )
        }

        is MailRoute.MessageDetail -> {
            val msg = openedMessage?.takeIf { it.id == r.messageId }
            if (msg != null) {
                val selfEmail = account?.emailAddress.orEmpty()
                MailReadContent(
                    message = msg,
                    selfEmail = selfEmail,
                    nowMillis = nowMillis,
                    loadedBitmaps = loadedBitmaps,
                    onBack = { route = r.returnRoute },
                    onArchive = {
                        scope.launch {
                            withContext(Dispatchers.IO) { repository.archiveMessage(msg) }
                            route = r.returnRoute
                        }
                    },
                    onDelete = {
                        scope.launch {
                            withContext(Dispatchers.IO) { repository.deleteMessage(msg) }
                            route = r.returnRoute
                        }
                    },
                    onToggleStar = {
                        val nextStar = !msg.isStarred
                        openedMessage = msg.copy(isStarred = nextStar)
                        scope.launch(Dispatchers.IO) {
                            repository.setMessageStarred(msg, nextStar)
                        }
                    },
                    onMarkUnread = {
                        scope.launch {
                            withContext(Dispatchers.IO) { repository.markMessageUnread(msg) }
                            route = r.returnRoute
                        }
                    },
                    onMoveToInbox = {
                        scope.launch {
                            withContext(Dispatchers.IO) { repository.putBackMessage(msg) }
                            route = r.returnRoute
                        }
                    },
                    onTogglePictures = { nextOn ->
                        val updated = msg.copy(picturesLoaded = nextOn)
                        openedMessage = updated
                        if (!nextOn) {
                            loadedBitmaps = emptyList()
                        }
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                repository.setPicturesLoaded(msg.id, nextOn)
                            }
                            if (nextOn) {
                                loadedBitmaps = withContext(Dispatchers.IO) {
                                    repository.loadRemoteImagesForMessage(updated)
                                }
                            }
                        }
                    },
                    onOpenAttachment = { att ->
                        scope.launch {
                            val filesIntent = withContext(Dispatchers.IO) {
                                repository.buildOpenInFilesIntent(att, msg)
                            }
                            if (filesIntent != null) {
                                onLaunchFilesIntent(filesIntent)
                            }
                        }
                    },
                    onReply = {
                        openCompose(
                            ComposeDraft(
                                mode = ComposeMode.Reply,
                                backLabel = msg.from.displayLabel,
                                fromAddress = selfEmail,
                                to = msg.from.formattedRfc5322(),
                                subject = MailFormatting.formatReplySubject(msg.subject),
                                inReplyTo = msg.messageIdHeader,
                                references = listOfNotNull(msg.references, msg.messageIdHeader)
                                    .joinToString(" ")
                                    .ifBlank { null },
                            ),
                            r,
                        )
                    },
                    onReplyAll = {
                        val others = msg.otherRecipients(selfEmail)
                        openCompose(
                            ComposeDraft(
                                mode = ComposeMode.ReplyAll,
                                backLabel = msg.from.displayLabel,
                                fromAddress = selfEmail,
                                to = msg.from.formattedRfc5322(),
                                cc = others.joinToString(", ") { it.formattedRfc5322() },
                                subject = MailFormatting.formatReplySubject(msg.subject),
                                inReplyTo = msg.messageIdHeader,
                                references = listOfNotNull(msg.references, msg.messageIdHeader)
                                    .joinToString(" ")
                                    .ifBlank { null },
                            ),
                            r,
                        )
                    },
                    onForward = {
                        openCompose(
                            ComposeDraft(
                                mode = ComposeMode.Forward,
                                backLabel = msg.from.displayLabel,
                                fromAddress = selfEmail,
                                subject = MailFormatting.formatForwardSubject(msg.subject),
                                body = msg.bodyText,
                                attachmentPaths = msg.attachments.mapNotNull { it.localPath },
                            ),
                            r,
                        )
                    },
                    onPutBack = {
                        scope.launch {
                            withContext(Dispatchers.IO) { repository.putBackMessage(msg) }
                            route = MailRoute.Folder(Mailbox.Deleted)
                        }
                    },
                    onEraseSingle = {
                        route = MailRoute.EraseConfirm(
                            singleMessageId = msg.id,
                            count = 1,
                            returnRoute = r,
                        )
                    },
                )
            }
        }

        is MailRoute.Compose -> {
            MailComposeContent(
                draft = composeDraft,
                sessionKey = r.sessionKey,
                sending = composeSending,
                errorText = composeError,
                onDraftChange = { next ->
                    composeDraft = next
                    composeError = null
                },
                onAttachFile = { attachLauncher.launch(arrayOf("*/*")) },
                onRemoveAttachment = { path ->
                    composeDraft = composeDraft.copy(
                        attachmentPaths = composeDraft.attachmentPaths.filterNot { it == path },
                    )
                },
                onBack = { handleComposeBack(r) },
                onDeleteDraft = {
                    val draftSnapshot = composeDraft
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            val saved = if (draftSnapshot.draftId != null) {
                                repository.getMessage(draftSnapshot.draftId)
                            } else if (draftSnapshot.hasContent) {
                                repository.saveDraft(draftSnapshot)
                            } else {
                                null
                            }
                            if (saved != null) {
                                repository.deleteMessage(saved)
                            }
                        }
                        route = r.returnRoute
                    }
                },
                onSend = {
                    if (composeSending) return@MailComposeContent
                    if (!composeDraft.canSend) {
                        composeError = if (composeDraft.to.isBlank()) {
                            "Enter an email address in To."
                        } else {
                            "Enter a subject or message before sending."
                        }
                        return@MailComposeContent
                    }
                    composeSending = true
                    composeError = null
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { repository.sendDraft(composeDraft) }
                            composeSending = false
                            route = MailRoute.Inbox(MailFolderTab.Sent)
                        } catch (e: IOException) {
                            composeSending = false
                            composeError = e.message ?: "Could not send the mail."
                        }
                    }
                },
            )
        }

        is MailRoute.EraseConfirm -> {
            MailEraseContent(
                count = r.count,
                single = (r.singleMessageId != null),
                onBack = { route = r.returnRoute },
                onConfirmErase = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            if (r.singleMessageId != null) {
                                repository.getMessage(r.singleMessageId)?.let {
                                    repository.eraseSingleDeleted(it)
                                }
                            } else {
                                repository.eraseAllDeleted()
                            }
                        }
                        route = MailRoute.Folder(Mailbox.Deleted)
                    }
                },
            )
        }

        is MailRoute.AccountSetup -> {
            MailAccountSetupContent(
                form = accountForm,
                sessionKey = r.sessionKey,
                isFirstRun = r.isFirstRun,
                verifying = accountVerifying,
                errorText = accountError,
                onFormChange = { next ->
                    accountForm = next
                    accountError = null
                },
                onBack = {
                    if (r.finishOnBack) {
                        onCloseApp()
                    } else {
                        route = MailRoute.Inbox(MailFolderTab.Inbox)
                    }
                },
                onClose = onCloseApp,
                onRemoveAccount = {
                    scope.launch {
                        withContext(Dispatchers.IO) { repository.removeAccount() }
                        account = null
                        currentMessages = emptyList()
                        archivedCount = 0
                        deletedCount = 0
                        openedMessage = null
                        accountForm = AccountSetupFormState()
                        route = MailRoute.AccountSetup(isFirstRun = true, sessionKey = ++sessionCounter)
                    }
                },
                onSave = {
                    val candidate = accountForm.toAccountOrNull() ?: return@MailAccountSetupContent
                    accountVerifying = true
                    accountError = null
                    scope.launch {
                        try {
                            val verified = withContext(Dispatchers.IO) {
                                repository.verifyAndSaveAccount(candidate)
                            }
                            account = verified
                            accountVerifying = false
                            onAccountSaved()
                            if (r.finishOnBack) {
                                onCloseApp()
                            } else {
                                route = MailRoute.Inbox(MailFolderTab.Inbox)
                            }
                        } catch (e: IOException) {
                            accountVerifying = false
                            accountError = e.message ?: "Could not reach the mail server."
                        }
                    }
                },
            )
        }
    }
}

private data class InitialMailLoad(
    val account: MailAccount?,
    val inbox: List<MailMessage>,
    val archivedCount: Int,
    val deletedCount: Int,
)
