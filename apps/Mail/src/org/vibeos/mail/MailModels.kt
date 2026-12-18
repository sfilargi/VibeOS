/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

/**
 * Real IMAP / local mailboxes.
 */
enum class Mailbox(val label: String, val defaultImapName: String) {
    Inbox("Inbox", "INBOX"),
    Drafts("Drafts", "Drafts"),
    Sent("Sent", "Sent"),
    Deleted("Deleted", "Trash"),
    Archive("Archive", "Archive");

    companion object {
        val labels: List<String> = entries.map { it.label }

        fun fromIndex(index: Int): Mailbox = entries.getOrElse(index) { Inbox }

        fun fromStorage(name: String?): Mailbox =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: Inbox
    }
}

/**
 * The four filter chips on the VibeOS v5 MailInbox screen.
 */
enum class MailFolderTab(val label: String) {
    Inbox("Inbox"),
    Starred("Starred"),
    Sent("Sent"),
    Drafts("Drafts");
}

/**
 * TLS transport mode for IMAP and SMTP. Plaintext without TLS is never allowed.
 */
enum class TlsMode {
    ImplicitTls,
    StartTls;

    companion object {
        fun fromStorage(name: String?): TlsMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: ImplicitTls
    }
}

/**
 * User-configured IMAP + SMTP mail account.
 */
data class MailAccount(
    val emailAddress: String,
    val displayName: String = "",
    val username: String = "",
    val password: String = "",
    val imapHost: String,
    val imapPort: Int = 993,
    val imapTls: TlsMode = TlsMode.ImplicitTls,
    val smtpHost: String,
    val smtpPort: Int = 465,
    val smtpTls: TlsMode = TlsMode.ImplicitTls,
    val inboxFolder: String = "INBOX",
    val draftsFolder: String = "Drafts",
    val sentFolder: String = "Sent",
    val trashFolder: String = "Trash",
    val archiveFolder: String = "Archive",
) {
    val effectiveUsername: String
        get() = username.trim().ifEmpty { emailAddress.trim() }

    val fromAddress: MailAddress
        get() = MailAddress(
            name = displayName.trim().ifEmpty { null },
            address = emailAddress.trim(),
        )

    fun folderFor(mailbox: Mailbox): String = when (mailbox) {
        Mailbox.Inbox -> inboxFolder.ifBlank { "INBOX" }
        Mailbox.Drafts -> draftsFolder.ifBlank { "Drafts" }
        Mailbox.Sent -> sentFolder.ifBlank { "Sent" }
        Mailbox.Deleted -> trashFolder.ifBlank { "Trash" }
        Mailbox.Archive -> archiveFolder.ifBlank { "Archive" }
    }

    fun isValid(): Boolean =
        emailAddress.trim().contains('@') &&
            imapHost.trim().isNotEmpty() &&
            imapPort in 1..65535 &&
            smtpHost.trim().isNotEmpty() &&
            smtpPort in 1..65535 &&
            password.isNotEmpty()
}

/**
 * An RFC 5322 email address with optional display name.
 */
data class MailAddress(
    val name: String?,
    val address: String,
) {
    val displayLabel: String
        get() = name?.trim()?.takeIf { it.isNotEmpty() } ?: address.trim()

    fun formattedRfc5322(): String {
        val cleanAddr = address.trim()
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() } ?: return cleanAddr
        val escaped = cleanName.replace("\\", "\\\\").replace("\"", "\\\"")
        return "\"$escaped\" <$cleanAddr>"
    }
}

/**
 * A file attachment belonging to a [MailMessage].
 */
data class MailAttachment(
    val id: Long = 0L,
    val messageId: Long = 0L,
    val partId: String = "",
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localPath: String? = null,
    val contentId: String? = null,
    val isInline: Boolean = false,
)

/**
 * Parsed attachment with raw bytes held transiently during MIME parsing / disk save.
 */
data class ParsedAttachment(
    val meta: MailAttachment,
    val bytes: ByteArray,
)

/**
 * A mail message stored locally and synchronized with the IMAP server.
 */
data class MailMessage(
    val id: Long = 0L,
    val remoteUid: Long? = null,
    val messageIdHeader: String? = null,
    val inReplyTo: String? = null,
    val references: String? = null,
    val mailbox: Mailbox = Mailbox.Inbox,
    val originMailbox: Mailbox? = null,
    val from: MailAddress,
    val to: List<MailAddress> = emptyList(),
    val cc: List<MailAddress> = emptyList(),
    val subject: String = "",
    val sentAtMillis: Long = 0L,
    val isNew: Boolean = false,
    val isStarred: Boolean = false,
    val isAutomated: Boolean = false,
    val bodyText: String = "",
    val rawHtml: String? = null,
    val hasRemoteImages: Boolean = false,
    val remoteImageUrls: List<String> = emptyList(),
    val picturesLoaded: Boolean = false,
    val attachments: List<MailAttachment> = emptyList(),
) {
    /**
     * Returns the display label shown on list rows: sender for Inbox/Deleted,
     * recipient(s) for Sent/Drafts.
     */
    fun listPartyLabel(): String = when (mailbox) {
        Mailbox.Sent, Mailbox.Drafts -> {
            to.joinToString(", ") { it.displayLabel }.ifBlank { from.displayLabel }
        }
        Mailbox.Inbox, Mailbox.Deleted, Mailbox.Archive -> from.displayLabel
    }

    /**
     * Other recipients besides the user ([selfEmail]) and sender, used to decide
     * whether "Reply all" is offered and how the header state line names recipients.
     */
    fun otherRecipients(selfEmail: String): List<MailAddress> {
        val selfLower = selfEmail.trim().lowercase()
        val fromLower = from.address.trim().lowercase()
        val seen = LinkedHashSet<String>()
        val result = ArrayList<MailAddress>()
        for (addr in to + cc) {
            val key = addr.address.trim().lowercase().ifEmpty { addr.displayLabel.lowercase() }
            if (key.isEmpty()) continue
            if (selfLower.isNotEmpty() && key == selfLower) continue
            if (fromLower.isNotEmpty() && key == fromLower) continue
            if (seen.add(key)) {
                result.add(addr)
            }
        }
        return result
    }

    fun hasReplyAll(selfEmail: String): Boolean = otherRecipients(selfEmail).isNotEmpty()
}

/**
 * Mode for the compose screen, determining its header title and initial fields.
 */
enum class ComposeMode(val headerTitle: String) {
    New("Compose"),
    Reply("Reply"),
    ReplyAll("Reply all"),
    Forward("Forward"),
    Draft("Draft");
}

/**
 * Editable draft state held while writing a new mail, reply, or forward.
 */
data class ComposeDraft(
    val draftId: Long? = null,
    val mode: ComposeMode = ComposeMode.New,
    val backLabel: String = "Mail",
    val fromAddress: String = "",
    val to: String = "",
    val cc: String = "",
    val subject: String = "",
    val body: String = "",
    val inReplyTo: String? = null,
    val references: String? = null,
    val attachmentPaths: List<String> = emptyList(),
) {
    val hasContent: Boolean
        get() = to.isNotBlank() || cc.isNotBlank() || subject.isNotBlank() ||
            body.isNotBlank() || attachmentPaths.isNotEmpty()

    val canSend: Boolean
        get() = to.isNotBlank() && (subject.isNotBlank() || body.isNotBlank())
}

/**
 * Result of parsing an RFC 6068 `mailto:` URI.
 */
data class MailtoRequest(
    val to: String = "",
    val cc: String = "",
    val subject: String = "",
    val body: String = "",
)
