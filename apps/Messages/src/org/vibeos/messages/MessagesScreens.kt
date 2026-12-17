/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.vibeos.rams.design.DayLabel
import org.vibeos.rams.design.FactRow
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Haptics
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.TimeRow
import org.vibeos.rams.design.hairline
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Copies a 6-digit verification code to the system clipboard with `ClipDescription.EXTRA_IS_SENSITIVE = true`,
 * so `RamsKeyboard` masks it and forgets it after one minute.
 */
fun copySensitiveOtpToClipboard(context: Context, rawSixDigits: String): ClipData {
    val clip = ClipData.newPlainText("Sign-in code", rawSixDigits)
    clip.description.extras = PersistableBundle().apply {
        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
    }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(clip)
    return clip
}

/**
 * Active Messages list screen matching `MessagesMockup` (`Screens.kt:168-205`):
 * day-grouped `Section`s, `TimeRow`s with optional `"Automated"` label and right-edge unread
 * `Light(true)`, optional `Deleted` `PageRow` at list end, and `"N new"` + `New message` footer.
 */
@Composable
fun ColumnScope.MessagesListContent(
    activeThreads: List<MessageThread>,
    deletedCount: Int,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenThread: (MessageThread) -> Unit = {},
    onNewMessage: () -> Unit = {},
    onOpenDeleted: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val sections = remember(activeThreads, nowMillis, zone) {
        MessagesFormatting.groupThreadsByDay(activeThreads, nowMillis, zone)
    }
    val footerCount = remember(activeThreads) {
        MessagesFormatting.formatUnreadFooterCount(activeThreads)
    }

    Header("Messages", close = true, onClose = onClose)

    if (activeThreads.isEmpty() && deletedCount == 0) {
        Column(Modifier.weight(1f).fillMaxWidth()) {
            Spacer(Modifier.height(Grid.SectionTop))
            Label("No messages.", size = 15.sp, color = Rams.QuietInk)
        }
    } else {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            if (activeThreads.isEmpty()) {
                item(key = "empty") {
                    Spacer(Modifier.height(Grid.SectionTop))
                    Label("No messages.", size = 15.sp, color = Rams.QuietInk)
                }
            } else {
                sections.forEach { section ->
                    item(key = "sec_${section.title}") {
                        Section(section.title)
                    }
                    itemsIndexed(
                        items = section.threads,
                        key = { _, t -> "thread_${t.threadId}" },
                    ) { index, thread ->
                        val stamp = MessagesFormatting.formatThreadStamp(
                            timestampMillis = thread.lastTimestampMillis,
                            nowMillis = nowMillis,
                            zone = zone,
                        )
                        val preview = MessagesFormatting.formatThreadPreview(thread.lastMessage)
                        ThreadListRow(
                            time = stamp,
                            name = thread.displayName,
                            preview = preview,
                            unread = thread.unread,
                            automated = (thread.senderKind == SenderKind.Machine),
                            onClick = { onOpenThread(thread) },
                        )
                        if (index < section.threads.lastIndex) {
                            RowLine()
                        }
                    }
                }
            }

            if (deletedCount > 0) {
                item(key = "deleted_section") {
                    Section("Deleted")
                    PageRow(
                        title = "Deleted",
                        state = MessagesFormatting.deletedSummary(deletedCount),
                        onClick = onOpenDeleted,
                    )
                }
            }
        }
    }

    Footer {
        if (footerCount != null) {
            Label(footerCount, size = 15.sp, color = Rams.QuietInk, tabular = true)
        }
        Spacer(Modifier.weight(1f))
        ForwardButton("New message", onClick = onNewMessage)
    }
}

@Composable
private fun ThreadListRow(
    time: String,
    name: String,
    preview: String,
    unread: Boolean,
    automated: Boolean,
    onClick: () -> Unit,
) {
    val spoken = buildString {
        append(name)
        if (automated) append(", Automated")
        if (unread) append(", new")
    }
    TimeRow(
        time = time,
        modifier = Modifier.semantics { contentDescription = spoken },
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(
                text = name,
                modifier = Modifier.weight(1f, fill = false),
                size = 17.sp,
                weight = FontWeight.Medium,
                maxLines = 1,
                ellipsis = true,
            )
            if (automated) {
                Spacer(Modifier.width(8.dp))
                Label("Automated", size = 13.sp, color = Rams.QuietInk, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            if (unread) {
                Spacer(Modifier.width(8.dp))
                Light(on = true)
            }
        }
        Spacer(Modifier.height(2.dp))
        Label(preview, size = 15.sp, maxLines = 2, ellipsis = true)
    }
}

private sealed interface TranscriptEntry {
    val key: String
}

private data class DayHeaderEntry(
    val label: String,
    override val key: String,
) : TranscriptEntry

private data class MessageEntry(
    val message: ChatMessage,
    val isLastSent: Boolean,
    override val key: String,
) : TranscriptEntry

private fun buildTranscriptEntries(
    messages: List<ChatMessage>,
    nowMillis: Long,
    zone: ZoneId,
): List<TranscriptEntry> {
    if (messages.isEmpty()) return emptyList()
    val lastSentId = messages.lastOrNull { it.isMine }?.id
    val out = ArrayList<TranscriptEntry>(messages.size + 4)
    var previousDate: LocalDate? = null
    for (msg in messages) {
        val date = Instant.ofEpochMilli(msg.timestampMillis).atZone(zone).toLocalDate()
        if (date != previousDate) {
            out += DayHeaderEntry(
                label = MessagesFormatting.conversationDayLabel(msg.timestampMillis, nowMillis, zone),
                key = "day_${date}",
            )
            previousDate = date
        }
        out += MessageEntry(
            message = msg,
            isLastSent = (msg.isMine && msg.id == lastSentId),
            key = "msg_${msg.protocol}_${msg.id}",
        )
    }
    return out
}

/**
 * Conversation transcript matching `ConversationMockup` (`Screens.kt:209-249`):
 * zero bubbles, received text flush-left from margin (`end = Grid.Text`), sent text held to right
 * (`start = Grid.Text`, lines flush-left), honest delivery wording, 6-digit sensitive OTP copy button
 * on automated messages, and filled `Field` + `Send` footer (or `"Automated messages cannot be answered."`
 * + red `Delete` for automated threads).
 */
@Composable
fun ColumnScope.ConversationContent(
    thread: MessageThread,
    draft: String,
    onDraftChange: (String) -> Unit,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    pendingAttachments: List<MessageAttachment> = emptyList(),
    errorMessage: String? = null,
    onRemoveAttachment: (MessageAttachment) -> Unit = {},
    onSend: () -> Unit = {},
    onOpenAttachment: (MessageAttachment) -> Unit = {},
    onOpenDetails: () -> Unit = {},
    onDeleteThread: () -> Unit = {},
    onBack: () -> Unit = {},
    onCopyCode: ((String) -> Unit)? = null,
) {
    val entries = remember(thread.messages, nowMillis, zone) {
        buildTranscriptEntries(thread.messages, nowMillis, zone)
    }
    val listState = rememberLazyListState()
    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty()) {
            listState.scrollToItem(entries.size)
        }
    }

    Header(null, back = "Messages", close = false, onBack = onBack)

    Name(
        text = thread.displayName,
        modifier = Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.Button,
            onClickLabel = "Conversation details",
            onClick = onOpenDetails,
        ),
        tabular = thread.displayName == thread.address && thread.senderKind == SenderKind.Person,
    )

    Column(Modifier.weight(1f).fillMaxWidth().imePadding()) {
        if (entries.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                Label("No messages with ${thread.displayName} yet.", size = 15.sp, color = Rams.QuietInk)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                state = listState,
                verticalArrangement = Arrangement.Bottom,
            ) {
                items(entries, key = { it.key }) { entry ->
                    when (entry) {
                        is DayHeaderEntry -> DayLabel(entry.label)
                        is MessageEntry -> {
                            val timeLine = MessagesFormatting.formatMessageTimestampLine(
                                message = entry.message,
                                showDeliveryStatus = entry.isLastSent,
                                zone = zone,
                            )
                            if (entry.message.isMine) {
                                SentMessageBlock(
                                    message = entry.message,
                                    timeLine = timeLine,
                                    onOpenAttachment = onOpenAttachment,
                                )
                            } else {
                                ReceivedMessageBlock(
                                    message = entry.message,
                                    timeLine = timeLine,
                                    isAutomated = (thread.senderKind == SenderKind.Machine),
                                    onOpenAttachment = onOpenAttachment,
                                    onCopyCode = onCopyCode,
                                )
                            }
                        }
                    }
                }
                item(key = "bottom_pad") {
                    Spacer(Modifier.height(16.dp))
                }
            }
        }

        if (pendingAttachments.isNotEmpty() && thread.senderKind == SenderKind.Person) {
            Hairline()
            PendingAttachmentsBar(
                attachments = pendingAttachments,
                onRemove = onRemoveAttachment,
            )
        }

        if (!errorMessage.isNullOrBlank()) {
            Label(
                text = errorMessage,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                size = 14.sp,
                color = Rams.Red,
            )
        }

        if (thread.senderKind == SenderKind.Machine) {
            Label(
                text = MessagesFormatting.AUTOMATED_UNANSWERABLE,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                size = 15.sp,
                color = Rams.QuietInk,
            )
            Footer {
                HairlineButton("Delete", onClick = onDeleteThread, color = Rams.Red)
            }
        } else {
            val canSend = draft.isNotBlank() || pendingAttachments.isNotEmpty()
            Footer {
                Field(
                    value = draft,
                    onValueChange = onDraftChange,
                    placeholder = "Message",
                    modifier = Modifier.weight(1f),
                    singleLine = false,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    contentDescription = "Message",
                )
                Spacer(Modifier.width(8.dp))
                HairlineButton(
                    text = "Send",
                    onClick = onSend,
                    color = if (canSend) Rams.Ink else Rams.QuietInk,
                    enabled = canSend,
                )
            }
        }
    }
}

@Composable
private fun ReceivedMessageBlock(
    message: ChatMessage,
    timeLine: String,
    isAutomated: Boolean,
    onOpenAttachment: (MessageAttachment) -> Unit,
    onCopyCode: ((String) -> Unit)?,
) {
    val otpCode = remember(message.text, isAutomated) {
        if (isAutomated) MessagesFormatting.extractOtpCode(message.text) else null
    }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, end = Grid.Text)) {
        if (message.text.isNotBlank()) {
            Label(message.text, size = 17.sp)
        }
        message.attachments.forEach { att ->
            Spacer(Modifier.height(6.dp))
            AttachmentRow(att, onClick = { onOpenAttachment(att) })
        }
        if (otpCode != null) {
            Spacer(Modifier.height(8.dp))
            CopyCodeButton(code = otpCode, onCopyCode = onCopyCode)
        }
        Spacer(Modifier.height(2.dp))
        Label(timeLine, size = 13.sp, color = Rams.QuietInk, tabular = true)
    }
}

@Composable
private fun SentMessageBlock(
    message: ChatMessage,
    timeLine: String,
    onOpenAttachment: (MessageAttachment) -> Unit,
) {
    Box(
        Modifier.fillMaxWidth().padding(top = 12.dp, start = Grid.Text),
        contentAlignment = Alignment.TopEnd,
    ) {
        Column {
            if (message.text.isNotBlank()) {
                Label(message.text, size = 17.sp)
            }
            message.attachments.forEach { att ->
                Spacer(Modifier.height(6.dp))
                AttachmentRow(att, onClick = { onOpenAttachment(att) })
            }
            Spacer(Modifier.height(2.dp))
            Label(timeLine, size = 13.sp, color = Rams.QuietInk, tabular = true)
        }
    }
}

@Composable
private fun AttachmentRow(
    attachment: MessageAttachment,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val kindWord = MessagesFormatting.attachmentFallbackLabel(attachment)
    val subtitle = buildString {
        append(kindWord)
        if (attachment.sizeBytes > 0L) {
            append(" · ")
            append(MessagesFormatting.formatByteSize(attachment.sizeBytes))
        }
    }
    Row(
        modifier = Modifier
            .heightIn(min = Grid.MinTarget)
            .clip(RoundedCornerShape(Grid.Corner))
            .background(if (pressed) lerp(Rams.LightTone, Rams.Ink, 0.12f) else Rams.LightTone)
            .border(hairline(), Rams.Hairline, RoundedCornerShape(Grid.Corner))
            .clickable(interaction, indication = null, role = Role.Button, onClickLabel = "Open ${attachment.displayName}") {
                view.performHapticFeedback(Haptics.click)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Label(attachment.displayName, size = 15.sp, weight = FontWeight.Medium, maxLines = 1, ellipsis = true)
            Label(subtitle, size = 13.sp, color = Rams.QuietInk, tabular = true, maxLines = 1)
        }
    }
}

@Composable
private fun PendingAttachmentsBar(
    attachments: List<MessageAttachment>,
    onRemove: (MessageAttachment) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        attachments.forEach { att ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = Grid.MinTarget),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Label(att.displayName, size = 15.sp, weight = FontWeight.Medium, maxLines = 1, ellipsis = true)
                    Label(MessagesFormatting.attachmentFallbackLabel(att), size = 13.sp, color = Rams.QuietInk)
                }
                Spacer(Modifier.width(8.dp))
                HairlineButton(
                    text = "Remove",
                    onClick = { onRemove(att) },
                    color = Rams.Red,
                )
            }
        }
    }
}

@Composable
private fun CopyCodeButton(
    code: String,
    onCopyCode: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var copied by remember(code) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2500)
            copied = false
        }
    }
    val pretty = MessagesFormatting.formatOtpForDisplay(code)
    HairlineButton(
        text = if (copied) "Copied. Forgotten in a minute." else "Copy code $pretty",
        onClick = {
            if (onCopyCode != null) {
                onCopyCode(code)
            } else {
                copySensitiveOtpToClipboard(context, code)
            }
            view.performHapticFeedback(Haptics.confirm)
            copied = true
        },
    )
}

/**
 * Conversation details page (opened by tapping the person's Name on a conversation):
 * shows phone number / sender fact, optional "In People" link, and 1-step red Delete at footer left.
 */
@Composable
fun ColumnScope.ThreadDetailsContent(
    thread: MessageThread,
    onOpenInPeople: (() -> Unit)? = null,
    onDelete: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    Header(null, back = thread.displayName, close = false, onBack = onBack)
    Name(thread.displayName)
    Spacer(Modifier.height(16.dp))
    Hairline()
    FactRow(
        title = if (thread.senderKind == SenderKind.Machine) "Sender" else "Number",
        value = if (thread.senderKind == SenderKind.Machine) {
            "${thread.address} · Automated"
        } else {
            thread.address
        },
        tabular = true,
    )
    Hairline()
    if (onOpenInPeople != null) {
        PageRow(title = "In People", state = "Open contact", onClick = onOpenInPeople)
        Hairline()
    }
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton("Delete", onClick = onDelete, color = Rams.Red)
    }
}

/**
 * Contact & number picker for starting a new message (or choosing a recipient for shared media).
 */
@Composable
fun ColumnScope.NewMessageContent(
    contacts: List<ContactEntry>,
    query: String,
    onQueryChange: (String) -> Unit,
    sharingSummary: String? = null,
    onPickContact: (ContactEntry) -> Unit = {},
    onPickRawNumber: (String) -> Unit = {},
    onBack: () -> Unit = {},
) {
    val trimmed = query.trim()
    val filtered = remember(contacts, trimmed) {
        if (trimmed.isEmpty()) {
            contacts
        } else {
            val qLower = trimmed.lowercase()
            val qDigits = MessagesFormatting.normalizeAddress(trimmed)
            contacts.filter { c ->
                c.displayName.lowercase().contains(qLower) ||
                    (qDigits.isNotEmpty() && MessagesFormatting.normalizeAddress(c.phoneNumber).contains(qDigits))
            }.sortedWith(
                compareByDescending<ContactEntry> { it.displayName.lowercase().startsWith(qLower) }
                    .thenBy { it.displayName.lowercase() },
            )
        }
    }
    val grouped = remember(filtered) {
        filtered.groupBy { entry ->
            val first = entry.displayName.firstOrNull()?.uppercaseChar() ?: '#'
            if (first.isLetter()) first.toString() else "#"
        }
    }
    val canMessageRaw = MessagesFormatting.isDialableNumber(trimmed)

    Header("New message", back = "Messages", close = false, onBack = onBack)
    Spacer(Modifier.height(16.dp))
    Field(
        value = query,
        onValueChange = onQueryChange,
        placeholder = "Search people or number",
        modifier = Modifier.fillMaxWidth(),
        search = true,
        contentDescription = "Search people or number",
    )
    if (!sharingSummary.isNullOrBlank()) {
        Spacer(Modifier.height(12.dp))
        Label(sharingSummary, size = 14.sp, color = Rams.QuietInk)
    }

    LazyColumn(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
        if (canMessageRaw) {
            item(key = "raw_number") {
                Spacer(Modifier.height(12.dp))
                Hairline()
                PageRow(
                    title = "Message $trimmed",
                    state = "Number",
                    onClick = { onPickRawNumber(trimmed) },
                    tabularState = true,
                )
                Hairline()
            }
        }
        if (filtered.isEmpty() && !canMessageRaw) {
            item(key = "no_contacts") {
                Spacer(Modifier.height(Grid.SectionTop))
                Label(
                    text = if (trimmed.isEmpty()) "No people with phone numbers." else "No one called \"$trimmed\".",
                    size = 15.sp,
                    color = Rams.QuietInk,
                )
            }
        } else {
            grouped.forEach { (letter, people) ->
                item(key = "letter_$letter") {
                    Section(letter)
                }
                itemsIndexed(people, key = { _, c -> "contact_${c.id}" }) { index, contact ->
                    ContactPickRow(contact = contact, onClick = { onPickContact(contact) })
                    if (index < people.lastIndex) {
                        Hairline()
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactPickRow(
    contact: ContactEntry,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Grid.Row)
            .background(if (pressed) lerp(Rams.Paper, Rams.Ink, 0.06f) else Rams.Paper)
            .clickable(interaction, indication = null, role = Role.Button) {
                view.performHapticFeedback(Haptics.click)
                onClick()
            }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Label(contact.displayName, size = 17.sp, maxLines = 1, ellipsis = true)
            Label(contact.phoneNumber, size = 13.sp, color = Rams.QuietInk, tabular = true, maxLines = 1)
        }
        if (!contact.label.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Label(contact.label, size = 13.sp, color = Rams.QuietInk)
        }
    }
}

/**
 * Deleted conversations list (1-step Delete lands here; never auto-emptied).
 */
@Composable
fun ColumnScope.DeletedThreadsContent(
    deletedThreads: List<MessageThread>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenDeletedThread: (MessageThread) -> Unit = {},
    onOpenErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val sections = remember(deletedThreads, nowMillis, zone) {
        MessagesFormatting.groupThreadsByDay(deletedThreads, nowMillis, zone, useDeletedTime = true)
    }

    Header("Deleted", back = "Messages", close = false, onBack = onBack)

    if (deletedThreads.isEmpty()) {
        Column(Modifier.weight(1f).fillMaxWidth()) {
            Spacer(Modifier.height(Grid.SectionTop))
            Label("No deleted messages.", size = 15.sp, color = Rams.QuietInk)
        }
    } else {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            sections.forEach { section ->
                item(key = "del_sec_${section.title}") {
                    Section(section.title)
                }
                itemsIndexed(section.threads, key = { _, t -> "del_${t.threadId}" }) { index, thread ->
                    val ts = thread.deletedAtMillis ?: thread.lastTimestampMillis
                    val stamp = MessagesFormatting.formatThreadStamp(ts, nowMillis, zone)
                    ThreadListRow(
                        time = stamp,
                        name = thread.displayName,
                        preview = MessagesFormatting.formatThreadPreview(thread.lastMessage),
                        unread = false,
                        automated = (thread.senderKind == SenderKind.Machine),
                        onClick = { onOpenDeletedThread(thread) },
                    )
                    if (index < section.threads.lastIndex) {
                        RowLine()
                    }
                }
            }
            item(key = "erase_section") {
                Section("Erase")
                PageRow(
                    title = "Erase deleted messages",
                    state = MessagesFormatting.eraseRowSubtitle(deletedThreads.size),
                    onClick = onOpenErase,
                )
            }
        }
    }
}

/**
 * Read-only inspection of a soft-deleted conversation with `Put back` as its forward act.
 */
@Composable
fun ColumnScope.DeletedThreadDetailContent(
    thread: MessageThread,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onPutBack: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val entries = remember(thread.messages, nowMillis, zone) {
        buildTranscriptEntries(thread.messages, nowMillis, zone)
    }

    Header(null, back = "Deleted", close = false, onBack = onBack)
    Name(thread.displayName)
    Label("Kept in Deleted until you erase it.", size = 14.sp, color = Rams.QuietInk)

    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
        verticalArrangement = Arrangement.Bottom,
    ) {
        items(entries, key = { it.key }) { entry ->
            when (entry) {
                is DayHeaderEntry -> DayLabel(entry.label)
                is MessageEntry -> {
                    val timeLine = MessagesFormatting.formatMessageTimestampLine(
                        message = entry.message,
                        showDeliveryStatus = false,
                        zone = zone,
                    )
                    if (entry.message.isMine) {
                        SentMessageBlock(entry.message, timeLine, onOpenAttachment = {})
                    } else {
                        ReceivedMessageBlock(entry.message, timeLine, isAutomated = false, onOpenAttachment = {}, onCopyCode = null)
                    }
                }
            }
        }
        item(key = "del_pad") {
            Spacer(Modifier.height(16.dp))
        }
    }

    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back", onClick = onPutBack)
    }
}

/**
 * Step 2 of Erase: states exact loss in plain British English with filled red `main = true` button.
 */
@Composable
fun ColumnScope.EraseThreadsContent(
    deletedCount: Int,
    onConfirmErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    Header("Erase deleted messages", back = "Deleted", close = false, onBack = onBack)
    Spacer(Modifier.height(Grid.FormTop))
    Label(MessagesFormatting.eraseLossStatement(deletedCount), size = 17.sp)
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton(
            text = MessagesFormatting.eraseButtonLabel(deletedCount),
            onClick = onConfirmErase,
            color = Rams.Red,
            main = true,
        )
    }
}
