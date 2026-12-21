/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Coordinates local SQLite storage, IMAP4rev1 sync, SMTP sending, attachment saving
 * into `/storage/emulated/0/Mail`, `VibeFiles` handoff, on-demand remote image loading,
 * and standard notifications for new messages.
 */
class MailRepository(
    private val context: Context,
    val db: MailDatabaseHelper = MailDatabaseHelper(context),
    val accountStore: AccountStore = AccountStore(context),
    private val imapClient: ImapClient = ImapClient(),
    private val smtpClient: SmtpClient = SmtpClient(),
    private val mailDirOverride: File? = null,
) {

    data class SyncResult(
        val syncedCount: Int,
        val newlyArrived: List<MailMessage>,
        val error: String? = null,
    )

    fun loadAccount(): MailAccount? = accountStore.load()

    fun listMailbox(mailbox: Mailbox): List<MailMessage> = db.listMessages(mailbox)

    fun listStarred(): List<MailMessage> = db.listStarredMessages()

    fun searchMessages(query: String): List<MailMessage> = db.searchMessages(query)

    fun getMessage(id: Long): MailMessage? = db.getMessage(id)

    /**
     * Verifies IMAP + SMTP TLS connections, discovers server SPECIAL-USE folder names,
     * and persists the configured account.
     */
    @Throws(IOException::class)
    fun verifyAndSaveAccount(rawAccount: MailAccount): MailAccount {
        val folders = imapClient.verifyAndDiscoverFolders(rawAccount)
        smtpClient.verifyConnection(rawAccount)
        val resolved = rawAccount.copy(
            inboxFolder = folders.inbox,
            draftsFolder = folders.drafts,
            sentFolder = folders.sent,
            trashFolder = folders.trash,
            archiveFolder = folders.archive,
        )
        accountStore.save(resolved)
        return resolved
    }

    fun saveAccountWithoutNetwork(account: MailAccount) {
        accountStore.save(account)
    }

    fun removeAccount() {
        accountStore.clear()
        db.clearAll()
    }

    /**
     * Synchronizes [mailbox] from the IMAP server on demand using `BODY.PEEK[]`.
     * Newly arrived unseen Inbox messages post standard notifications.
     */
    fun syncMailbox(mailbox: Mailbox, limit: Int = 50): SyncResult {
        val account = accountStore.load() ?: return SyncResult(0, emptyList())
        val folder = account.folderFor(mailbox)
        return try {
            val fetched = imapClient.fetchRecentMessages(account, folder, limit)
            val newlyArrived = ArrayList<MailMessage>()
            for (remote in fetched) {
                val parsed = Rfc5322MimeParser.parse(
                    rawBytes = remote.rawBytes,
                    mailbox = mailbox,
                    remoteUid = remote.uid,
                    isNew = !remote.isSeen && mailbox == Mailbox.Inbox,
                    isStarred = remote.isFlagged,
                )
                val savedAttachments = parsed.parsedAttachments.map { att ->
                    val savedFile = saveAttachmentBytes(att.meta.fileName, att.bytes)
                    att.meta.copy(
                        localPath = savedFile?.absolutePath,
                        sizeBytes = att.bytes.size.toLong(),
                    )
                }
                val toStore = parsed.message.copy(attachments = savedAttachments)
                val (msgId, inserted) = db.upsertSyncedMessage(toStore)
                if (inserted && mailbox == Mailbox.Inbox && toStore.isNew) {
                    val stored = toStore.copy(id = msgId)
                    newlyArrived.add(stored)
                    postIncomingNotification(stored)
                }
            }
            SyncResult(syncedCount = fetched.size, newlyArrived = newlyArrived)
        } catch (e: IOException) {
            SyncResult(
                syncedCount = 0,
                newlyArrived = emptyList(),
                error = e.message ?: "Could not reach the mail server.",
            )
        }
    }

    /** Marks a message read locally and updates `\Seen` on the IMAP server when possible. */
    fun markMessageRead(message: MailMessage) {
        if (!message.isNew) return
        db.markRead(message.id)
        val account = accountStore.load() ?: return
        val uid = message.remoteUid ?: return
        try {
            imapClient.markSeen(account, account.folderFor(message.mailbox), uid)
        } catch (_: IOException) {
            // Local read state is already saved; server flag will reconcile later.
        }
    }

    /** Marks a message unread locally and clears `\Seen` on the IMAP server when possible. */
    fun markMessageUnread(message: MailMessage) {
        db.markUnread(message.id)
        val account = accountStore.load() ?: return
        val uid = message.remoteUid ?: return
        try {
            imapClient.markUnread(account, account.folderFor(message.mailbox), uid)
        } catch (_: IOException) {
            // Local unread state is already saved.
        }
    }

    /** Toggles starred state locally and updates `\Flagged` on the IMAP server when possible. */
    fun setMessageStarred(message: MailMessage, starred: Boolean) {
        db.setStarred(message.id, starred)
        val account = accountStore.load() ?: return
        val uid = message.remoteUid ?: return
        try {
            imapClient.setFlagged(account, account.folderFor(message.mailbox), uid, starred)
        } catch (_: IOException) {
            // Local starred state is already saved.
        }
    }

    /** Moves [message] to local `Archive` and server `\Archive` when configured. */
    fun archiveMessage(message: MailMessage): MailMessage? {
        val originalBox = message.mailbox
        val sourceUid = message.remoteUid
        var updated = db.archiveMessage(message.id, newRemoteUid = null)
        val account = accountStore.load()
        if (account != null && sourceUid != null && originalBox != Mailbox.Archive) {
            try {
                val archiveUid = imapClient.moveMessage(
                    account = account,
                    fromFolder = account.folderFor(originalBox),
                    toFolder = account.archiveFolder,
                    uid = sourceUid,
                    messageIdHeader = message.messageIdHeader,
                )
                if (archiveUid != null) {
                    db.updateRemoteUid(message.id, archiveUid)
                    updated = db.getMessage(message.id)
                }
            } catch (_: IOException) {
                // Local Archive state is preserved until next sync.
            }
        }
        return updated
    }

    /**
     * Persists the `Pictures` switch opt-in for [messageId].
     * Remote URLs are ONLY fetched when [load] is true; turning it off fetches nothing.
     */
    fun setPicturesLoaded(messageId: Long, load: Boolean) {
        db.setPicturesLoaded(messageId, load)
    }

    /**
     * Fetches remote images for [message] strictly after the user switched `Pictures` on.
     * Never sends cookies or Referer headers and caps per-image download size at 4 MB.
     */
    fun loadRemoteImagesForMessage(message: MailMessage): List<Bitmap> {
        if (!message.picturesLoaded || message.remoteImageUrls.isEmpty()) return emptyList()
        val bitmaps = ArrayList<Bitmap>()
        for (urlStr in message.remoteImageUrls.take(MAX_REMOTE_IMAGES)) {
            val bmp = fetchSingleBitmap(urlStr) ?: continue
            bitmaps.add(bmp)
        }
        return bitmaps
    }

    /**
     * Saves or updates a draft in local SQLite (`Mailbox.Drafts`).
     * Called automatically when pressing `Back` on Compose ("Back keeps what you write in Drafts.").
     */
    fun saveDraft(draft: ComposeDraft, nowMillis: Long = System.currentTimeMillis()): MailMessage? {
        if (!draft.hasContent) return null
        val account = accountStore.load()
        val from = account?.fromAddress ?: MailAddress(null, draft.fromAddress)
        val toList = Rfc5322MimeParser.parseAddressList(draft.to)
        val ccList = Rfc5322MimeParser.parseAddressList(draft.cc)
        val attachments = draft.attachmentPaths.mapNotNull { path ->
            val f = File(path)
            if (!f.exists()) return@mapNotNull null
            MailAttachment(
                fileName = f.name,
                mimeType = guessMimeType(f.name),
                sizeBytes = f.length(),
                localPath = f.absolutePath,
            )
        }
        val msg = MailMessage(
            id = draft.draftId ?: 0L,
            inReplyTo = draft.inReplyTo,
            references = draft.references,
            mailbox = Mailbox.Drafts,
            from = from,
            to = toList,
            cc = ccList,
            subject = draft.subject.trim(),
            sentAtMillis = nowMillis,
            isNew = false,
            isAutomated = false,
            bodyText = draft.body,
            attachments = attachments,
        )
        val savedId = if (draft.draftId != null && db.getMessage(draft.draftId) != null) {
            db.updateMessage(msg)
            draft.draftId
        } else {
            db.insertMessage(msg)
        }
        return db.getMessage(savedId)
    }

    /**
     * Sends [draft] over SMTP TLS, appends a copy to IMAP `Sent`, records it locally in `Sent`,
     * and removes any local draft entry.
     */
    @Throws(IOException::class)
    fun sendDraft(draft: ComposeDraft, nowMillis: Long = System.currentTimeMillis()): MailMessage {
        val account = accountStore.load()
            ?: throw IOException("Set up a mail account before sending.")
        val toList = Rfc5322MimeParser.parseAddressList(draft.to)
        val ccList = Rfc5322MimeParser.parseAddressList(draft.cc)
        val allRecipients = toList + ccList
        if (allRecipients.none { it.address.contains('@') }) {
            throw IOException("Enter an email address in To.")
        }

        val outgoingAttachments = draft.attachmentPaths.mapNotNull { path ->
            val f = File(path)
            if (!f.exists() || !f.isFile) return@mapNotNull null
            Rfc5322MessageBuilder.OutgoingAttachment(
                fileName = f.name,
                mimeType = guessMimeType(f.name),
                bytes = f.readBytes(),
            )
        }

        val rawBytes = Rfc5322MessageBuilder.build(
            from = account.fromAddress,
            to = toList,
            cc = ccList,
            subject = draft.subject.trim(),
            bodyText = draft.body,
            inReplyTo = draft.inReplyTo,
            references = draft.references,
            attachments = outgoingAttachments,
            sentAtMillis = nowMillis,
        )

        smtpClient.sendMessage(account, allRecipients, rawBytes)

        // Best-effort IMAP APPEND to Sent so other clients see the sent mail.
        try {
            imapClient.appendMessage(account, account.sentFolder, listOf("\\Seen"), rawBytes)
        } catch (_: IOException) {
            // Message was already accepted by SMTP.
        }

        // Remove local draft if this came from Drafts.
        if (draft.draftId != null) {
            db.eraseMessage(draft.draftId)
        }

        val sentAttachments = outgoingAttachments.mapIndexed { idx, a ->
            MailAttachment(
                partId = "sent.$idx",
                fileName = a.fileName,
                mimeType = a.mimeType,
                sizeBytes = a.bytes.size.toLong(),
                localPath = draft.attachmentPaths.getOrNull(idx),
            )
        }
        val sentMsg = MailMessage(
            mailbox = Mailbox.Sent,
            from = account.fromAddress,
            to = toList,
            cc = ccList,
            subject = draft.subject.trim(),
            sentAtMillis = nowMillis,
            isNew = false,
            isAutomated = false,
            bodyText = draft.body,
            attachments = sentAttachments,
        )
        val id = db.insertMessage(sentMsg)
        return db.getMessage(id) ?: sentMsg.copy(id = id)
    }

    /**
     * 1-step reversible Delete: moves [message] to local `Deleted` (recording `originMailbox`),
     * clears the source-mailbox `remoteUid`, moves the message to IMAP Trash on the server,
     * and persists the confirmed Trash UID returned by `[COPYUID]` or fallback `Message-ID` search.
     */
    fun deleteMessage(message: MailMessage): MailMessage? {
        val originalBox = message.mailbox
        val sourceUid = message.remoteUid
        var updated = db.softDelete(message.id, newRemoteUid = null)
        val account = accountStore.load()
        if (account != null && sourceUid != null && originalBox != Mailbox.Deleted) {
            try {
                val trashUid = imapClient.moveMessage(
                    account = account,
                    fromFolder = account.folderFor(originalBox),
                    toFolder = account.trashFolder,
                    uid = sourceUid,
                    messageIdHeader = message.messageIdHeader,
                )
                if (trashUid != null) {
                    db.updateRemoteUid(message.id, trashUid)
                    updated = db.getMessage(message.id)
                }
            } catch (_: IOException) {
                // Local Deleted state is preserved with remoteUid = null until Trash sync.
            }
        }
        return updated
    }

    /**
     * 1-step Put back: returns a deleted [message] to its origin mailbox locally and on IMAP,
     * using only a confirmed Trash UID and recording the confirmed destination UID.
     */
    fun putBackMessage(message: MailMessage): MailMessage? {
        val targetMailbox = message.originMailbox ?: Mailbox.Inbox
        val trashUid = if (message.mailbox == Mailbox.Deleted) message.remoteUid else null
        var restored = db.putBack(message.id, newRemoteUid = null)
        val account = accountStore.load()
        if (account != null && trashUid != null) {
            try {
                val restoredUid = imapClient.moveMessage(
                    account = account,
                    fromFolder = account.trashFolder,
                    toFolder = account.folderFor(targetMailbox),
                    uid = trashUid,
                    messageIdHeader = message.messageIdHeader,
                )
                if (restoredUid != null) {
                    db.updateRemoteUid(message.id, restoredUid)
                    restored = db.getMessage(message.id)
                }
            } catch (_: IOException) {
                // Local restoration is preserved with remoteUid = null until next sync.
            }
        }
        return restored
    }

    /**
     * 2-step permanent Erase for a single deleted message: removes from SQLite and
     * issues IMAP `\Deleted` + `EXPUNGE` on the server only when a confirmed Trash UID is known.
     */
    fun eraseSingleDeleted(message: MailMessage) {
        val confirmedTrashUid = if (message.mailbox == Mailbox.Deleted) message.remoteUid else null
        db.eraseMessage(message.id)
        val account = accountStore.load()
        if (account != null && confirmedTrashUid != null) {
            try {
                imapClient.eraseMessages(account, account.trashFolder, listOf(confirmedTrashUid))
            } catch (_: IOException) {
                // Already erased locally.
            }
        }
    }

    /**
     * 2-step permanent Erase for all deleted messages: removes from SQLite and
     * issues IMAP `\Deleted` + `EXPUNGE` only for confirmed remote UIDs in Trash.
     */
    fun eraseAllDeleted() {
        val deleted = db.eraseAllDeleted()
        val uids = deleted.mapNotNull { it.remoteUid }
        val account = accountStore.load()
        if (account != null && uids.isNotEmpty()) {
            try {
                imapClient.eraseMessages(account, account.trashFolder, uids)
            } catch (_: IOException) {
                // Already erased locally.
            }
        }
    }

    /**
     * App-private directory where Mail saves received attachments (always writable under
     * Android 17 scoped storage and shared via unexported [FileProvider] into `VibeFiles`).
     */
    fun attachmentsDirectory(): File {
        mailDirOverride?.let {
            if (!it.exists()) it.mkdirs()
            return it
        }
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(base, "Mail")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** Saves attachment bytes into Mail's attachment directory without overwriting existing files. */
    fun saveAttachmentBytes(rawFileName: String, bytes: ByteArray): File? {
        return try {
            val dir = attachmentsDirectory()
            val safeName = Rfc5322MimeParser.sanitizeFileName(rawFileName)
            var target = File(dir, safeName)
            if (target.exists() && target.length() == bytes.size.toLong()) {
                return target
            }
            if (target.exists()) {
                val dot = safeName.lastIndexOf('.')
                val stem = if (dot > 0) safeName.substring(0, dot) else safeName
                val ext = if (dot > 0) safeName.substring(dot) else ""
                var idx = 2
                while (target.exists() && idx < 1000) {
                    target = File(dir, "$stem ($idx)$ext")
                    idx++
                }
            }
            target.writeBytes(bytes)
            target
        } catch (_: IOException) {
            null
        }
    }

    /**
     * Builds an `ACTION_VIEW` intent targeting `VibeFiles` (`org.vibeos.files/.FilesActivity`)
     * with a `FileProvider` `content://` URI, `FLAG_GRANT_READ_URI_PERMISSION`,
     * `EXTRA_BACK_LABEL = "Mail"`, and `EXTRA_ORIGIN_INFO` so `Files` saves/renders its
     * attachment detail page and returns cleanly to `Mail` on Back.
     */
    fun buildOpenInFilesIntent(
        attachment: MailAttachment,
        message: MailMessage,
        nowMillis: Long = System.currentTimeMillis(),
    ): Intent? {
        val path = attachment.localPath ?: return null
        val file = File(path)
        if (!file.exists()) return null
        val contentUri = try {
            FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, file)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val mime = attachment.mimeType.ifBlank { guessMimeType(file.name) }
        return Intent(Intent.ACTION_VIEW).apply {
            component = ComponentName(FILES_PACKAGE, FILES_ACTIVITY)
            setDataAndType(contentUri, mime)
            clipData = ClipData.newRawUri(attachment.fileName, contentUri)
            putExtra(EXTRA_FILES_BACK_LABEL, "Mail")
            putExtra(EXTRA_FILES_ORIGIN_INFO, MailFormatting.formatAttachmentOriginInfo(message, nowMillis))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Posts a notification (`CATEGORY_EMAIL`, `NOTIFICATION_EXTRA_AUTOMATED`,
     * `NOTIFICATION_EXTRA_SENDER_KEY`) distinguishing human mail from RFC-3834 automated mail.
     */
    internal fun postIncomingNotification(message: MailMessage) {
        try {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            ensureNotificationChannel(context)

            val openIntent = Intent(context, MailActivity::class.java).apply {
                putExtra(MailActivity.EXTRA_MESSAGE_ID, message.id)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pi = PendingIntent.getActivity(
                context,
                message.id.toInt(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val extras = Bundle().apply {
                putBoolean(NOTIFICATION_EXTRA_AUTOMATED, message.isAutomated)
                val senderId = message.from.address.trim().lowercase(Locale.ROOT)
                    .ifEmpty { message.from.displayLabel.lowercase(Locale.ROOT) }
                putString(NOTIFICATION_EXTRA_SENDER_KEY, "org.vibeos.mail|$senderId")
            }

            val notification = Notification.Builder(context, CHANNEL_NEW_MAIL)
                .setCategory(Notification.CATEGORY_EMAIL)
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(message.from.displayLabel)
                .setContentText(message.subject.ifBlank { message.bodyText.take(120) })
                .setContentIntent(pi)
                .setAutoCancel(true)
                .addExtras(extras)
                .build()

            nm.notify(message.id.toInt(), notification)
        } catch (_: Exception) {
            // Notification permission may be revoked by user; never fail sync.
        }
    }

    private fun fetchSingleBitmap(urlStr: String): Bitmap? {
        val lower = urlStr.lowercase(Locale.ROOT)
        if (!lower.startsWith("https://")) {
            // Never fetch cleartext http:// images (manifest sets usesCleartextTraffic=false).
            return null
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty("Accept", "image/*")
            }
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_REMOTE_IMAGE_BYTES) return null
                    out.write(buf, 0, n)
                }
                val bytes = out.toByteArray()
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        const val FILE_PROVIDER_AUTHORITY = "org.vibeos.mail.provider"
        const val FILES_PACKAGE = "org.vibeos.files"
        const val FILES_ACTIVITY = "org.vibeos.files.FilesActivity"
        const val EXTRA_FILES_BACK_LABEL = "org.vibeos.files.EXTRA_BACK_LABEL"
        const val EXTRA_FILES_ORIGIN_INFO = "org.vibeos.files.EXTRA_ORIGIN_INFO"

        const val NOTIFICATION_EXTRA_AUTOMATED = "org.vibeos.extra.AUTOMATED"
        const val NOTIFICATION_EXTRA_SENDER_KEY = "org.vibeos.extra.SENDER_KEY"

        const val CHANNEL_NEW_MAIL = "vibe_mail_incoming"
        // Legacy r36 channel ID migrated once (preserving user choices) and deleted.
        const val LEGACY_CHANNEL_NEW_MAIL = "rams_mail_incoming"
        private const val MAX_REMOTE_IMAGES = 12
        private const val MAX_REMOTE_IMAGE_BYTES = 4 * 1024 * 1024

        fun ensureNotificationChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            org.vibeos.design.StorageMigrations.migrateNotificationChannel(
                nm = nm,
                oldId = LEGACY_CHANNEL_NEW_MAIL,
                newId = CHANNEL_NEW_MAIL,
                name = "Mail",
                defaultImportance = NotificationManager.IMPORTANCE_DEFAULT,
            )
        }

        fun guessMimeType(fileName: String): String {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return when (ext) {
                "pdf" -> "application/pdf"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "txt" -> "text/plain"
                "csv" -> "text/csv"
                "zip" -> "application/zip"
                else -> "application/octet-stream"
            }
        }
    }
}
