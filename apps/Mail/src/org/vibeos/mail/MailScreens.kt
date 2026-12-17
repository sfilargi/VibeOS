/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.BackNote
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.FieldPair
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.FormField
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow
import org.vibeos.rams.design.TimeRow
import java.io.File
import java.time.ZoneId

/**
 * Mailbox list screen covering `mail-inbox`, `mail-inbox-empty`, `mail-deleted`,
 * plus `Drafts` and `Sent`.
 */
@Composable
fun ColumnScope.MailMailboxContent(
    mailbox: Mailbox,
    messages: List<MailMessage>,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    statusNotice: String? = null,
    statusIsError: Boolean = false,
    accountSettingsEmail: String? = null,
    onSelectMailbox: (Mailbox) -> Unit = {},
    onOpenMessage: (MailMessage) -> Unit = {},
    onNewMail: () -> Unit = {},
    onEraseAllDeleted: () -> Unit = {},
    onOpenAccountSettings: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header("Mail", onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Choice(
        label = null,
        options = Mailbox.labels,
        chosen = mailbox.ordinal,
        onChoose = { idx -> onSelectMailbox(Mailbox.fromIndex(idx)) },
    )

    if (mailbox == Mailbox.Deleted && messages.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        Label("Kept here until you erase them.", size = 15.sp, color = Rams.QuietInk)
    }

    if (!statusNotice.isNullOrBlank()) {
        Spacer(Modifier.height(12.dp))
        Label(
            text = statusNotice,
            size = 14.sp,
            color = if (statusIsError) Rams.Red else Rams.QuietInk,
        )
    }

    if (messages.isEmpty()) {
        Spacer(Modifier.height(28.dp))
        Label(MailFormatting.formatEmptyMessage(mailbox), size = 17.sp, color = Rams.QuietInk)
        if (accountSettingsEmail != null && mailbox == Mailbox.Inbox) {
            Spacer(Modifier.height(12.dp))
            Section("Account")
            PageRow("Mail account", accountSettingsEmail, onClick = onOpenAccountSettings)
        }
        Spacer(Modifier.weight(1f))
    } else {
        val grouped = MailFormatting.groupByDay(messages, nowMillis, zoneId)
        Column(
            Modifier
                .weight(1f)
                .clipToBounds()
                .verticalScroll(rememberScrollState()),
        ) {
            for ((sectionTitle, sectionMessages) in grouped) {
                Section(sectionTitle)
                sectionMessages.forEachIndexed { idx, msg ->
                    MailEnvelopeRow(
                        time = MailFormatting.formatRowTime(msg.sentAtMillis, nowMillis, zoneId),
                        from = msg.listPartyLabel().ifBlank { "(Unknown)" },
                        subject = msg.subject.ifBlank { "(No subject)" },
                        new = msg.isNew,
                        automated = msg.isAutomated,
                        onClick = { onOpenMessage(msg) },
                    )
                    if (idx < sectionMessages.lastIndex) {
                        RowLine()
                    }
                }
            }

            if (mailbox == Mailbox.Deleted) {
                Section("Erase")
                PageRow(
                    title = "Erase deleted mail",
                    state = MailFormatting.formatEraseRowSubtitle(messages.size),
                    onClick = onEraseAllDeleted,
                )
            }

            if (accountSettingsEmail != null && mailbox == Mailbox.Inbox) {
                Section("Account")
                PageRow(
                    title = "Mail account",
                    state = accountSettingsEmail,
                    onClick = onOpenAccountSettings,
                )
            }
        }
    }

    val footerCount = MailFormatting.formatFooterCount(mailbox, messages)
    Footer {
        if (footerCount != null) {
            Label(footerCount, size = 15.sp, color = Rams.QuietInk)
        }
        Spacer(Modifier.weight(1f))
        ForwardButton("New mail", onClick = onNewMail)
    }
}

/**
 * Opened mail screen covering `mail-message`, `mail-message-automated`, and `mail-deleted-message`.
 * Untitled header (an opened mail is a Thing), subject as [Name], state line beneath.
 */
@Composable
fun ColumnScope.MailMessageContent(
    message: MailMessage,
    selfEmail: String,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    loadedBitmaps: List<Bitmap> = emptyList(),
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    onTogglePictures: (Boolean) -> Unit = {},
    onOpenAttachment: (MailAttachment) -> Unit = {},
    onForward: () -> Unit = {},
    onReplyAll: () -> Unit = {},
    onReply: () -> Unit = {},
    onDelete: () -> Unit = {},
    onPutBack: () -> Unit = {},
    onEraseSingle: () -> Unit = {},
) {
    val isDeleted = message.mailbox == Mailbox.Deleted
    val stateLine = MailFormatting.formatMessageState(message, selfEmail, nowMillis, zoneId)
    val showReplyAll = !isDeleted && message.mailbox != Mailbox.Sent && message.hasReplyAll(selfEmail)

    Header(title = null, back = "Mail", onBack = onBack, onClose = onClose)
    MailHead(
        subject = message.subject.ifBlank { "(No subject)" },
        state = stateLine,
    )

    Column(
        Modifier
            .weight(1f)
            .clipToBounds()
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(16.dp))

        if (!isDeleted && message.hasRemoteImages) {
            Hairline()
            SwitchRow(
                title = "Pictures",
                state = if (message.picturesLoaded) {
                    "Loaded from the sender's server"
                } else {
                    "Not loaded, so the sender cannot see you read it"
                },
                on = message.picturesLoaded,
                onToggle = onTogglePictures,
            )
            Hairline()
            Spacer(Modifier.height(16.dp))
        }

        Label(message.bodyText, size = 17.sp)

        if (message.picturesLoaded && loadedBitmaps.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            loadedBitmaps.forEachIndexed { idx, bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Picture ${idx + 1}",
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth,
                )
                if (idx < loadedBitmaps.lastIndex) {
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        if (message.attachments.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Hairline()
            for (att in message.attachments) {
                PageRow(
                    title = att.fileName,
                    state = MailFormatting.formatAttachmentSubtitle(att),
                    onClick = { onOpenAttachment(att) },
                )
                Hairline()
            }
        }
    }

    if (!isDeleted) {
        PairRow(
            left = {
                HairlineButton(
                    text = "Forward",
                    onClick = onForward,
                    modifier = Modifier.width(Grid.Button),
                )
            },
            right = {
                if (showReplyAll) {
                    HairlineButton(
                        text = "Reply all",
                        onClick = onReplyAll,
                        modifier = Modifier.width(Grid.Button),
                    )
                }
            },
        )
        Footer {
            HairlineButton("Delete", onClick = onDelete, color = Rams.Red)
            Spacer(Modifier.weight(1f))
            ForwardButton("Reply", onClick = onReply)
        }
    } else {
        Footer {
            HairlineButton("Erase", onClick = onEraseSingle, color = Rams.Red)
            Spacer(Modifier.weight(1f))
            ForwardButton("Put back", onClick = onPutBack)
        }
    }
}

/**
 * Compose / Reply / Reply all / Forward / Draft editing screen covering `mail-new` and `mail-reply`.
 */
@Composable
fun ColumnScope.MailComposeContent(
    draft: ComposeDraft,
    sending: Boolean = false,
    errorText: String? = null,
    onDraftChange: (ComposeDraft) -> Unit = {},
    onRemoveAttachment: (String) -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    onDeleteDraft: () -> Unit = {},
    onSend: () -> Unit = {},
) {
    Header(
        title = draft.mode.headerTitle,
        back = draft.backLabel,
        onBack = onBack,
        onClose = onClose,
    )
    Spacer(Modifier.height(16.dp))
    if (draft.fromAddress.isNotBlank()) {
        Label("From ${draft.fromAddress}", size = 14.sp, color = Rams.QuietInk)
        Spacer(Modifier.height(16.dp))
    }

    Column(
        Modifier
            .weight(1f)
            .clipToBounds()
            .verticalScroll(rememberScrollState()),
    ) {
        FormField(
            label = "To",
            text = draft.to,
            onTextChange = { onDraftChange(draft.copy(to = it)) },
            example = "Anna Weber",
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        if (draft.cc.isNotBlank() || draft.mode == ComposeMode.ReplyAll) {
            FormField(
                label = "Cc",
                text = draft.cc,
                onTextChange = { onDraftChange(draft.copy(cc = it)) },
                example = "Jonas Berg",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )
        }
        FormField(
            label = "Subject",
            text = draft.subject,
            onTextChange = { onDraftChange(draft.copy(subject = it)) },
            singleLine = true,
        )
        FormField(
            label = "Text",
            text = draft.body,
            onTextChange = { onDraftChange(draft.copy(body = it)) },
            minHeight = 168.dp,
        )
        if (draft.attachmentPaths.isNotEmpty()) {
            Hairline()
            for (path in draft.attachmentPaths) {
                val f = File(path)
                val att = MailAttachment(
                    fileName = f.name,
                    mimeType = MailRepository.guessMimeType(f.name),
                    sizeBytes = if (f.exists()) f.length() else 0L,
                    localPath = path,
                )
                PageRow(
                    title = att.fileName,
                    state = "${MailFormatting.inferFileKind(att.fileName, att.mimeType)}  ·  " +
                        "${MailFormatting.formatByteSize(att.sizeBytes)}  ·  Attached",
                    onClick = { onRemoveAttachment(path) },
                )
                Hairline()
            }
            Spacer(Modifier.height(12.dp))
        }
        BackNote("Back keeps what you write in Drafts.")
        if (!errorText.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Label(errorText, size = 15.sp, color = Rams.Red)
        }
    }

    Footer {
        if (draft.hasContent) {
            HairlineButton("Delete", onClick = onDeleteDraft, color = Rams.Red)
        }
        Spacer(Modifier.weight(1f))
        HairlineButton(
            text = if (sending) "Sending" else "Send",
            onClick = onSend,
            color = if (draft.canSend && !sending) Rams.Ink else Rams.QuietInk,
            enabled = draft.canSend && !sending,
        )
    }
}

/**
 * Step-2 permanent erase confirmation screen matching `mail-erase`.
 * Single filled Braun-red `main = true` button at footer left; Back keeps everything in Deleted.
 */
@Composable
fun ColumnScope.MailEraseContent(
    count: Int,
    single: Boolean,
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    onConfirmErase: () -> Unit = {},
) {
    Header("Erase", back = "Mail", onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Label(MailFormatting.formatEraseBody(count, single), size = 17.sp)
    Spacer(Modifier.height(12.dp))
    Label(MailFormatting.formatEraseBackNote(single), size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton(
            text = MailFormatting.formatEraseButtonLabel(count, single),
            onClick = onConfirmErase,
            color = Rams.Red,
            main = true,
        )
    }
}

/**
 * First-run and editable IMAP/SMTP TLS account setup form following `11-forms-and-choices.md`.
 * Accessible on first run, from the bottom of Inbox, and from `RamsSettings` via
 * `org.vibeos.mail.ACTION_ACCOUNT_SETTINGS`.
 */
@Composable
fun ColumnScope.MailAccountSetupContent(
    form: AccountSetupFormState,
    isFirstRun: Boolean,
    backLabel: String = "Mail",
    verifying: Boolean = false,
    errorText: String? = null,
    onFormChange: (AccountSetupFormState) -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    onRemoveAccount: () -> Unit = {},
    onSave: () -> Unit = {},
) {
    Header(
        title = if (isFirstRun) "Mail" else "Mail account",
        back = if (isFirstRun) null else backLabel,
        onBack = onBack,
        onClose = onClose,
    )
    Spacer(Modifier.height(16.dp))

    Column(
        Modifier
            .weight(1f)
            .clipToBounds()
            .verticalScroll(rememberScrollState()),
    ) {
        FormField(
            label = "Address",
            text = form.emailAddress,
            onTextChange = { onFormChange(form.copy(emailAddress = it)) },
            example = "office@studio.example",
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        FormField(
            label = "Name",
            text = form.displayName,
            onTextChange = { onFormChange(form.copy(displayName = it)) },
            example = "Anna Weber",
            singleLine = true,
        )
        FormField(
            label = "Password",
            text = form.password,
            onTextChange = { onFormChange(form.copy(password = it)) },
            example = "App password",
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
            ),
        )

        Section("Receiving (IMAP)")
        Spacer(Modifier.height(16.dp))
        FieldPair(
            value = form.imapHost,
            onValueChange = { onFormChange(form.copy(imapHost = it)) },
            kind = form.imapPort,
            onKindChange = { onFormChange(form.copy(imapPort = it.filter(Char::isDigit))) },
            example = "imap.studio.example",
            kindExample = "993",
            tabular = true,
            valueKeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            kindKeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Spacer(Modifier.height(16.dp))
        Choice(
            label = "Encryption",
            options = listOf("TLS", "STARTTLS"),
            chosen = if (form.imapTls == TlsMode.ImplicitTls) 0 else 1,
            onChoose = { idx ->
                val mode = if (idx == 0) TlsMode.ImplicitTls else TlsMode.StartTls
                val port = if (form.imapPort == "993" || form.imapPort == "143" || form.imapPort.isBlank()) {
                    if (mode == TlsMode.ImplicitTls) "993" else "143"
                } else {
                    form.imapPort
                }
                onFormChange(form.copy(imapTls = mode, imapPort = port))
            },
        )

        Section("Sending (SMTP)")
        Spacer(Modifier.height(16.dp))
        FieldPair(
            value = form.smtpHost,
            onValueChange = { onFormChange(form.copy(smtpHost = it)) },
            kind = form.smtpPort,
            onKindChange = { onFormChange(form.copy(smtpPort = it.filter(Char::isDigit))) },
            example = "smtp.studio.example",
            kindExample = "465",
            tabular = true,
            valueKeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            kindKeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Spacer(Modifier.height(16.dp))
        Choice(
            label = "Encryption",
            options = listOf("TLS", "STARTTLS"),
            chosen = if (form.smtpTls == TlsMode.ImplicitTls) 0 else 1,
            onChoose = { idx ->
                val mode = if (idx == 0) TlsMode.ImplicitTls else TlsMode.StartTls
                val port = if (form.smtpPort == "465" || form.smtpPort == "587" || form.smtpPort.isBlank()) {
                    if (mode == TlsMode.ImplicitTls) "465" else "587"
                } else {
                    form.smtpPort
                }
                onFormChange(form.copy(smtpTls = mode, smtpPort = port))
            },
        )
        Spacer(Modifier.height(20.dp))

        FormField(
            label = "Username",
            text = form.username,
            onTextChange = { onFormChange(form.copy(username = it)) },
            example = "Same as address",
            singleLine = true,
        )

        if (!isFirstRun) {
            BackNote("Back leaves the account unchanged.")
        }
        if (!errorText.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Label(errorText, size = 15.sp, color = Rams.Red)
        }
        Spacer(Modifier.height(16.dp))
    }

    val canSave = form.toAccountOrNull() != null && !verifying
    Footer {
        if (!isFirstRun) {
            HairlineButton("Delete", onClick = onRemoveAccount, color = Rams.Red)
        }
        Spacer(Modifier.weight(1f))
        HairlineButton(
            text = if (verifying) "Checking" else "Save",
            onClick = onSave,
            color = if (canSave) Rams.Ink else Rams.QuietInk,
            enabled = canSave,
        )
    }
}

/** Editable form state for IMAP/SMTP TLS account setup. */
data class AccountSetupFormState(
    val emailAddress: String = "",
    val displayName: String = "",
    val username: String = "",
    val password: String = "",
    val imapHost: String = "",
    val imapPort: String = "993",
    val imapTls: TlsMode = TlsMode.ImplicitTls,
    val smtpHost: String = "",
    val smtpPort: String = "465",
    val smtpTls: TlsMode = TlsMode.ImplicitTls,
) {
    fun toAccountOrNull(): MailAccount? {
        val iPort = imapPort.toIntOrNull() ?: return null
        val sPort = smtpPort.toIntOrNull() ?: return null
        val candidate = MailAccount(
            emailAddress = emailAddress.trim(),
            displayName = displayName.trim(),
            username = username.trim(),
            password = password,
            imapHost = imapHost.trim(),
            imapPort = iPort,
            imapTls = imapTls,
            smtpHost = smtpHost.trim(),
            smtpPort = sPort,
            smtpTls = smtpTls,
        )
        return candidate.takeIf { it.isValid() }
    }

    companion object {
        fun fromAccount(account: MailAccount?): AccountSetupFormState {
            if (account == null) return AccountSetupFormState()
            return AccountSetupFormState(
                emailAddress = account.emailAddress,
                displayName = account.displayName,
                username = account.username,
                password = account.password,
                imapHost = account.imapHost,
                imapPort = account.imapPort.toString(),
                imapTls = account.imapTls,
                smtpHost = account.smtpHost,
                smtpPort = account.smtpPort.toString(),
                smtpTls = account.smtpTls,
            )
        }
    }
}

/* Shared private components matching mockup/apps/Mail.kt verbatim. */

@Composable
private fun MailEnvelopeRow(
    time: String,
    from: String,
    subject: String,
    new: Boolean = false,
    automated: Boolean = false,
    onClick: () -> Unit,
) = TimeRow(time, onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(from, size = 17.sp, weight = FontWeight.Medium)
        if (automated) {
            Spacer(Modifier.width(8.dp))
            Label("Automated", size = 13.sp, color = Rams.QuietInk)
        }
        Spacer(Modifier.weight(1f))
        if (new) Light(on = true, modifier = Modifier.semantics { contentDescription = "New" })
    }
    Spacer(Modifier.height(2.dp))
    Label(subject, size = 15.sp, maxLines = 2, ellipsis = true)
}

@Composable
private fun MailHead(subject: String, state: String) {
    Name(subject)
    Spacer(Modifier.height(8.dp))
    Label(state, size = 14.sp, color = Rams.QuietInk, tabular = true)
}
