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
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.RamsScreen
import java.io.File
import java.io.IOException

/** Navigation routes inside [MailActivity]. */
sealed interface MailRoute {
    data class MailboxList(val mailbox: Mailbox = Mailbox.Inbox) : MailRoute
    data class MessageDetail(val messageId: Long, val returnMailbox: Mailbox) : MailRoute
    data class Compose(
        val initialDraft: ComposeDraft,
        val returnRoute: MailRoute,
    ) : MailRoute
    data class EraseConfirm(
        val singleMessageId: Long?,
        val count: Int,
        val returnRoute: MailRoute,
    ) : MailRoute
    data class AccountSetup(
        val isFirstRun: Boolean,
        val backLabel: String = "Mail",
        val finishOnBack: Boolean = false,
    ) : MailRoute
}

/**
 * Single-activity host for `RamsMail` (`org.vibeos.mail`).
 *
 * Handles:
 *  - `MAIN` / `LAUNCHER` / `APP_EMAIL`
 *  - `org.vibeos.mail.ACTION_ACCOUNT_SETTINGS` (from `RamsSettings`)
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
            val latestIntent by incomingIntentState
            RamsMailApp(
                repository = repository,
                incomingIntent = latestIntent,
                onConsumeIntent = { incomingIntentState.value = null },
                onCopySharedUris = { uris -> copySharedUrisToOutbox(uris) },
                onLaunchFilesIntent = { filesIntent ->
                    try {
                        startActivity(filesIntent)
                    } catch (_: Exception) {
                        // Files app unavailable
                    }
                },
                onAccountSaved = { requestNotificationPermissionIfNeeded() },
                onCloseApp = { finish() },
            )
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
            } catch (_: Exception) {
                // Skip unreadable URI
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
        const val ACTION_ACCOUNT_SETTINGS = "org.vibeos.mail.ACTION_ACCOUNT_SETTINGS"
        const val EXTRA_MESSAGE_ID = "org.vibeos.mail.EXTRA_MESSAGE_ID"
        private const val REQ_POST_NOTIFICATIONS = 6301
    }
}

@Composable
internal fun RamsMailApp(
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

    var currentMessages by remember { mutableStateOf<List<MailMessage>>(emptyList()) }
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

    suspend fun refreshList(mailbox: Mailbox) {
        val loaded = withContext(Dispatchers.IO) { repository.listMailbox(mailbox) }
        if ((route as? MailRoute.MailboxList)?.mailbox == mailbox) {
            currentMessages = loaded
        }
    }

    fun triggerSync(mailbox: Mailbox) {
        if (account == null) return
        scope.launch {
            syncNotice = null
            syncIsError = false
            val res = withContext(Dispatchers.IO) { repository.syncMailbox(mailbox) }
            refreshList(mailbox)
            if (res.error != null) {
                syncNotice = res.error
                syncIsError = true
            }
        }
    }

    // Load saved account (Keystore IPC) and initial Inbox list off the main thread.
    LaunchedEffect(Unit) {
        val (loadedAccount, inboxMessages) = withContext(Dispatchers.IO) {
            val acc = repository.loadAccount()
            val inbox = repository.listMailbox(Mailbox.Inbox)
            acc to inbox
        }
        account = loadedAccount
        accountForm = AccountSetupFormState.fromAccount(loadedAccount)
        currentMessages = inboxMessages
        if (route == null) {
            route = if (loadedAccount != null || inboxMessages.isNotEmpty()) {
                MailRoute.MailboxList(Mailbox.Inbox)
            } else {
                MailRoute.AccountSetup(isFirstRun = true)
            }
        }
        initialLoadDone = true
    }

    // Handle external intents (mailto:, ACTION_SEND, ACTION_ACCOUNT_SETTINGS, Ledger tap).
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
                    backLabel = "Settings",
                    finishOnBack = true,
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
                    route = MailRoute.MessageDetail(msg.id, msg.mailbox)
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
                composeDraft = draft
                composeError = null
                route = MailRoute.Compose(draft, MailRoute.MailboxList(Mailbox.Inbox))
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
                composeDraft = draft
                composeError = null
                route = MailRoute.Compose(draft, MailRoute.MailboxList(Mailbox.Inbox))
            }
        }
        onConsumeIntent()
    }

    // Load local list and trigger on-demand IMAP sync whenever a mailbox is opened.
    LaunchedEffect(route, account, initialLoadDone) {
        if (!initialLoadDone) return@LaunchedEffect
        when (val r = route) {
            is MailRoute.MailboxList -> {
                refreshList(r.mailbox)
                triggerSync(r.mailbox)
            }
            is MailRoute.MessageDetail -> {
                val msg = withContext(Dispatchers.IO) { repository.getMessage(r.messageId) }
                if (msg == null) {
                    openedMessage = null
                    route = MailRoute.MailboxList(r.returnMailbox)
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
                if (route == MailRoute.MailboxList(Mailbox.Drafts)) {
                    refreshList(Mailbox.Drafts)
                }
            }
        }
    }

    BackHandler(enabled = route != null && route !is MailRoute.MailboxList) {
        when (val r = route) {
            null, is MailRoute.MailboxList -> onCloseApp()
            is MailRoute.MessageDetail -> route = MailRoute.MailboxList(r.returnMailbox)
            is MailRoute.Compose -> handleComposeBack(r)
            is MailRoute.EraseConfirm -> route = r.returnRoute
            is MailRoute.AccountSetup -> {
                if (r.isFirstRun || r.finishOnBack) {
                    onCloseApp()
                } else {
                    route = MailRoute.MailboxList(Mailbox.Inbox)
                }
            }
        }
    }

    RamsScreen {
        val nowMillis = System.currentTimeMillis()
        when (val r = route) {
            null -> Unit
            is MailRoute.MailboxList -> {
                MailMailboxContent(
                    mailbox = r.mailbox,
                    messages = currentMessages,
                    nowMillis = nowMillis,
                    statusNotice = syncNotice,
                    statusIsError = syncIsError,
                    accountSettingsEmail = account?.emailAddress,
                    onSelectMailbox = { target ->
                        syncNotice = null
                        route = MailRoute.MailboxList(target)
                    },
                    onOpenMessage = { msg ->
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
                            composeDraft = draft
                            composeError = null
                            route = MailRoute.Compose(draft, MailRoute.MailboxList(Mailbox.Drafts))
                        } else {
                            openedMessage = msg
                            route = MailRoute.MessageDetail(msg.id, r.mailbox)
                        }
                    },
                    onNewMail = {
                        val draft = ComposeDraft(
                            mode = ComposeMode.New,
                            backLabel = "Mail",
                            fromAddress = account?.emailAddress.orEmpty(),
                        )
                        composeDraft = draft
                        composeError = null
                        route = MailRoute.Compose(draft, r)
                    },
                    onEraseAllDeleted = {
                        route = MailRoute.EraseConfirm(
                            singleMessageId = null,
                            count = currentMessages.size,
                            returnRoute = MailRoute.MailboxList(Mailbox.Deleted),
                        )
                    },
                    onOpenAccountSettings = {
                        accountForm = AccountSetupFormState.fromAccount(account)
                        accountError = null
                        route = MailRoute.AccountSetup(isFirstRun = false, backLabel = "Mail")
                    },
                    onClose = onCloseApp,
                )
            }

            is MailRoute.MessageDetail -> {
                val msg = openedMessage?.takeIf { it.id == r.messageId }
                if (msg != null) {
                    val selfEmail = account?.emailAddress.orEmpty()
                    MailMessageContent(
                        message = msg,
                        selfEmail = selfEmail,
                        nowMillis = nowMillis,
                        loadedBitmaps = loadedBitmaps,
                        onBack = { route = MailRoute.MailboxList(r.returnMailbox) },
                        onClose = onCloseApp,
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
                        onForward = {
                            val draft = ComposeDraft(
                                mode = ComposeMode.Forward,
                                backLabel = msg.from.displayLabel,
                                fromAddress = selfEmail,
                                subject = MailFormatting.formatForwardSubject(msg.subject),
                                body = msg.bodyText,
                                attachmentPaths = msg.attachments.mapNotNull { it.localPath },
                            )
                            composeDraft = draft
                            composeError = null
                            route = MailRoute.Compose(draft, r)
                        },
                        onReplyAll = {
                            val others = msg.otherRecipients(selfEmail)
                            val draft = ComposeDraft(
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
                            )
                            composeDraft = draft
                            composeError = null
                            route = MailRoute.Compose(draft, r)
                        },
                        onReply = {
                            val draft = ComposeDraft(
                                mode = ComposeMode.Reply,
                                backLabel = msg.from.displayLabel,
                                fromAddress = selfEmail,
                                to = msg.from.formattedRfc5322(),
                                subject = MailFormatting.formatReplySubject(msg.subject),
                                inReplyTo = msg.messageIdHeader,
                                references = listOfNotNull(msg.references, msg.messageIdHeader)
                                    .joinToString(" ")
                                    .ifBlank { null },
                            )
                            composeDraft = draft
                            composeError = null
                            route = MailRoute.Compose(draft, r)
                        },
                        onDelete = {
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.deleteMessage(msg) }
                                route = MailRoute.MailboxList(r.returnMailbox)
                            }
                        },
                        onPutBack = {
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.putBackMessage(msg) }
                                route = MailRoute.MailboxList(Mailbox.Deleted)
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
                    sending = composeSending,
                    errorText = composeError,
                    onDraftChange = { next ->
                        composeDraft = next
                        composeError = null
                    },
                    onRemoveAttachment = { path ->
                        composeDraft = composeDraft.copy(
                            attachmentPaths = composeDraft.attachmentPaths.filterNot { it == path },
                        )
                    },
                    onBack = { handleComposeBack(r) },
                    onClose = {
                        val draftSnapshot = composeDraft
                        if (draftSnapshot.hasContent) {
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.saveDraft(draftSnapshot) }
                                onCloseApp()
                            }
                        } else {
                            onCloseApp()
                        }
                    },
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
                        if (!composeDraft.canSend || composeSending) return@MailComposeContent
                        composeSending = true
                        composeError = null
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { repository.sendDraft(composeDraft) }
                                composeSending = false
                                route = MailRoute.MailboxList(Mailbox.Sent)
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
                    onClose = onCloseApp,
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
                            route = MailRoute.MailboxList(Mailbox.Deleted)
                        }
                    },
                )
            }

            is MailRoute.AccountSetup -> {
                MailAccountSetupContent(
                    form = accountForm,
                    isFirstRun = r.isFirstRun,
                    backLabel = r.backLabel,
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
                            route = MailRoute.MailboxList(Mailbox.Inbox)
                        }
                    },
                    onClose = onCloseApp,
                    onRemoveAccount = {
                        scope.launch {
                            withContext(Dispatchers.IO) { repository.removeAccount() }
                            account = null
                            currentMessages = emptyList()
                            openedMessage = null
                            accountForm = AccountSetupFormState()
                            route = MailRoute.AccountSetup(isFirstRun = true)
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
                                    route = MailRoute.MailboxList(Mailbox.Inbox)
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
}
