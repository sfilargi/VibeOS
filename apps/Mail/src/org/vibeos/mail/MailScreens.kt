/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingPillButton
import com.vibeos.ui.components.FloatingSearchPill
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.LocalFloatingOverlay
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.PinnedListScreen
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.flow.distinctUntilChanged
import java.io.File
import java.time.ZoneId
import kotlin.math.nextDown
import kotlin.math.round

/**
 * Mail › Inbox (mockup `MailInbox`).
 *
 * Shows the 4 folder filter chips (`Inbox`, `Starred`, `Sent`, `Drafts`), the 92 dp message rows
 * with initial circle, sender, unread accent dot, timestamp, subject, and body preview, plus the
 * floating `Compose` pill. When [onOpenArchive], [onOpenDeleted], or [onOpenAccountSettings] are
 * wired (live app), a quiet `More` section at the bottom of `Inbox` provides access to `Archive`,
 * `Deleted`, and `Mail account`.
 */
@Composable
fun MailInboxContent(
    selectedTab: MailFolderTab,
    messages: List<MailMessage>,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    statusNotice: String? = null,
    statusIsError: Boolean = false,
    accountSettingsEmail: String? = null,
    archivedCount: Int = 0,
    deletedCount: Int = 0,
    onSelectTab: (MailFolderTab) -> Unit = {},
    onOpenMessage: (MailMessage) -> Unit = {},
    onNewMail: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenArchive: (() -> Unit)? = null,
    onOpenDeleted: (() -> Unit)? = null,
    onOpenAccountSettings: (() -> Unit)? = null,
    onClose: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    PinnedListScreen(
        header = { halo ->
            ScreenHeader(title = "Mail", nav = HeaderNav.home(onClose), halo = halo) {
                CircleIconButton(VibeIcons.Search, "Search mail", onClick = onOpenSearch)
            }
        },
        pinned = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MailFolderTab.entries.forEach { tab ->
                    Chip(
                        text = tab.label,
                        onClick = { onSelectTab(tab) },
                        selected = tab == selectedTab,
                    )
                }
            }
        },
        pinnedBottomGap = 8.dp,
        bottomPadding = 140.dp,
        scrollState = scrollState,
        overlay = {
            FloatingPillButton(
                icon = VibeIcons.Pen,
                text = "Compose",
                onClick = onNewMail,
                // Outlined, not cream-filled (owner 2026-12-19: "there is no reason for start chat to be
                // filled white. Same in StavMail for writing an email").
                filled = false,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 48.dp),
            )
        },
    ) {
        if (!statusNotice.isNullOrBlank()) {
            VibeText(
                text = statusNotice,
                style = vibeTextStyle(14.sp, FontWeight.Light, 20.sp),
                color = if (statusIsError) VibeTheme.colors.accent else VibeTheme.colors.content,
                alpha = if (statusIsError) 1f else VibeAlpha.Muted,
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
            )
        }

        if (messages.isEmpty()) {
            VibeText(
                text = MailFormatting.formatEmptyTabMessage(selectedTab),
                style = vibeTextStyle(17.sp, FontWeight.Light, 24.sp),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 28.dp),
            )
        } else {
            messages.forEach { msg ->
                MailInboxRow(
                    message = msg,
                    nowMillis = nowMillis,
                    zoneId = zoneId,
                    onClick = { onOpenMessage(msg) },
                )
            }
        }

        if (selectedTab == MailFolderTab.Inbox &&
            (onOpenArchive != null || onOpenDeleted != null || onOpenAccountSettings != null)
        ) {
            SectionLabel("Folders", top = 28.dp)
            if (onOpenArchive != null) {
                ListRow(
                    title = "Archive",
                    leading = { IconBadge(VibeIcons.Archive) },
                    trailing = if (archivedCount > 0) ({ RowValue(archivedCount.toString()) }) else null,
                    onClick = onOpenArchive,
                )
            }
            if (onOpenDeleted != null) {
                ListRow(
                    title = "Deleted",
                    leading = { IconBadge(VibeIcons.Trash) },
                    trailing = if (deletedCount > 0) ({ RowValue(deletedCount.toString()) }) else null,
                    onClick = onOpenDeleted,
                )
            }
            if (onOpenAccountSettings != null) {
                ListRow(
                    title = "Mail account",
                    subtitle = accountSettingsEmail ?: "Set up IMAP and SMTP",
                    leading = { IconBadge(VibeIcons.Gear) },
                    onClick = onOpenAccountSettings,
                )
            }
        }
    }
}

/**
 * 92-tall v5 message row matching `MailInbox.dc.html`:
 * initial badge, sender + unread accent dot + right-aligned timestamp, subject, and body preview.
 */
@Composable
internal fun MailInboxRow(
    message: MailMessage,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    onClick: () -> Unit,
) {
    val party = message.listPartyLabel().ifBlank { "(Unknown)" }
    val initial = party.trim().firstOrNull()?.uppercase() ?: "?"
    val timeText = MailFormatting.formatV5ListTime(message.sentAtMillis, nowMillis, zoneId)
    val subjectText = message.subject.ifBlank { "(No subject)" }
    val previewText = MailFormatting.formatBodyPreview(message)

    ListRow(
        height = 92.dp,
        onClick = onClick,
        leading = { InitialBadge(initial) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VibeTextLine(
                        text = party,
                        style = vibeTextStyle(18.sp),
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (message.isNew) {
                        AccentDot(Modifier.semantics { contentDescription = "New" })
                    }
                }
                VibeTextLine(
                    text = timeText,
                    style = VibeTheme.type.meta,
                    alpha = VibeAlpha.Muted,
                )
            }
            VibeTextLine(subjectText, vibeTextStyle(15.sp))
            VibeTextLine(previewText, vibeTextStyle(14.sp), alpha = VibeAlpha.Muted)
        }
    }
}

/**
 * Mail › Read one message (mockup `MailRead`).
 *
 * Untitled header with Back, Archive, Delete, and More options; 30 sp subject heading; sender row
 * with initial badge, recipients/time subtitle, and Star toggle; optional Pictures privacy toggle
 * for mail with remote images; body text; 64 dp outlined attachment cards; and Reply / Reply all /
 * Forward (or Put back / Erase for deleted mail) pill actions.
 */
@Composable
fun MailReadContent(
    message: MailMessage,
    selfEmail: String,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    loadedBitmaps: List<Bitmap> = emptyList(),
    onBack: () -> Unit = {},
    onArchive: () -> Unit = {},
    onDelete: () -> Unit = {},
    onToggleStar: () -> Unit = {},
    onMarkUnread: () -> Unit = {},
    onMoveToInbox: () -> Unit = {},
    onTogglePictures: (Boolean) -> Unit = {},
    onOpenAttachment: (MailAttachment) -> Unit = {},
    onReply: () -> Unit = {},
    onReplyAll: () -> Unit = {},
    onForward: () -> Unit = {},
    onPutBack: () -> Unit = {},
    onEraseSingle: () -> Unit = {},
) {
    val isDeleted = message.mailbox == Mailbox.Deleted
    val isArchived = message.mailbox == Mailbox.Archive
    val senderLabel = message.from.displayLabel.ifBlank { "(Unknown)" }
    val senderInitial = senderLabel.trim().firstOrNull()?.uppercase() ?: "?"
    val metaLine = MailFormatting.formatV5RecipientsMeta(message, selfEmail, nowMillis, zoneId)
    val showReplyAll = !isDeleted && message.mailbox != Mailbox.Sent && message.hasReplyAll(selfEmail)
    var showMoreMenu by remember(message.id) { mutableStateOf(false) }

    ListScreen(
        header = {
            ScreenHeader(title = "", nav = HeaderNav.back(onBack)) {
                if (!isDeleted && !isArchived) {
                    CircleIconButton(VibeIcons.Archive, "Archive", onClick = onArchive)
                }
                if (!isDeleted) {
                    CircleIconButton(VibeIcons.Trash, "Delete", onClick = onDelete)
                } else {
                    CircleIconButton(VibeIcons.Trash, "Erase", onClick = onEraseSingle)
                }
                CircleIconButton(
                    icon = VibeIcons.MoreVertical,
                    contentDescription = "More options",
                    onClick = { showMoreMenu = !showMoreMenu },
                )
            }
        },
    ) {
        VibeText(
            text = message.subject.ifBlank { "(No subject)" },
            style = vibeTextStyle(30.sp, FontWeight.ExtraLight, 36.sp),
            modifier = Modifier
                .padding(bottom = 16.dp)
                .semantics { heading() },
        )

        ListRow(
            title = senderLabel,
            subtitle = metaLine,
            leading = { InitialBadge(senderInitial) },
            trailing = {
                CircleIconButton(
                    icon = if (message.isStarred) VibeIcons.StarFilled else VibeIcons.Star,
                    contentDescription = if (message.isStarred) "Unstar" else "Star",
                    onClick = onToggleStar,
                    size = 44.dp,
                    iconSize = 18.dp,
                )
            },
        )

        if (showMoreMenu) {
            SectionLabel("Actions", top = 16.dp, bottom = 4.dp)
            if (!isDeleted) {
                ListRow(
                    title = "Mark as unread",
                    height = 64.dp,
                    leading = { IconBadge(VibeIcons.Mail) },
                    onClick = {
                        showMoreMenu = false
                        onMarkUnread()
                    },
                )
            }
            if (isArchived || isDeleted) {
                ListRow(
                    title = "Move to Inbox",
                    height = 64.dp,
                    leading = { IconBadge(VibeIcons.RotateCcw) },
                    onClick = {
                        showMoreMenu = false
                        if (isDeleted) onPutBack() else onMoveToInbox()
                    },
                )
            }
        }

        if (!isDeleted && message.hasRemoteImages) {
            SwitchRow(
                title = "Pictures",
                subtitle = if (message.picturesLoaded) {
                    "Loaded from the sender's server"
                } else {
                    "Not loaded, so the sender cannot see you read it"
                },
                checked = message.picturesLoaded,
                onCheckedChange = onTogglePictures,
            )
        }

        VibeText(
            text = message.bodyText,
            style = vibeTextStyle(
                size = 17.sp,
                weight = FontWeight.Light,
                lineHeight = cssMultipliedLineHeight(17.sp, 1.55f),
            ),
            modifier = Modifier
                .padding(vertical = 20.dp)
                .cssFractionalParagraphHeight(17.sp, 1.55f),
        )

        if (message.picturesLoaded && loadedBitmaps.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                loadedBitmaps.forEachIndexed { idx, bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Picture ${idx + 1}",
                        modifier = Modifier.fillMaxWidth(),
                        contentScale = ContentScale.FillWidth,
                    )
                }
            }
        }

        if (message.attachments.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                message.attachments.forEach { att ->
                    MailAttachmentCard(
                        label = MailFormatting.formatV5AttachmentLabel(att),
                        onClick = { onOpenAttachment(att) },
                    )
                }
            }
        }

        Row(
            modifier = Modifier.padding(top = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!isDeleted) {
                PillButton("Reply", onClick = onReply, filled = true)
                if (showReplyAll) {
                    PillButton("Reply all", onClick = onReplyAll)
                }
                PillButton("Forward", onClick = onForward)
            } else {
                PillButton("Put back", onClick = onPutBack, filled = true)
                PillButton("Erase", onClick = onEraseSingle)
            }
        }
    }
}

/** Outlined 64-tall attachment card matching `MailRead.dc.html` with CSS border-box inset. */
@Composable
private fun MailAttachmentCard(
    label: String,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val borderInset = cssBorderInset()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(shape)
            .vibeOutline(shape)
            .vibeClickable(onClick)
            .padding(horizontal = 16.dp + borderInset),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.File, 20.dp)
        VibeTextLine(label, vibeTextStyle(15.sp), Modifier.weight(1f))
        VibeIcon(VibeIcons.Download, 20.dp)
    }
}

/**
 * Mail › Compose (mockup `MailCompose`).
 *
 * Close/Discard button on left, title (`Compose` for new mail), Attach file and filled Send button
 * on right; `From`, `To`, optional `Cc`, `Subject` underlined rows (60 dp + 1 dp divider); and
 * multi-line message editor (`min = 320.dp`, `17.sp`, `1.5.em`).
 */
@Composable
fun MailComposeContent(
    draft: ComposeDraft,
    sessionKey: Int = 0,
    sending: Boolean = false,
    errorText: String? = null,
    onDraftChange: (ComposeDraft) -> Unit = {},
    onAttachFile: () -> Unit = {},
    onRemoveAttachment: (String) -> Unit = {},
    onBack: () -> Unit = {},
    onDeleteDraft: () -> Unit = {},
    onSend: () -> Unit = {},
) {
    key(sessionKey) {
        val fromState = rememberTextFieldState(draft.fromAddress)
        val toState = rememberTextFieldState(draft.to)
        val ccState = rememberTextFieldState(draft.cc)
        val subjectState = rememberTextFieldState(draft.subject)
        val bodyState = rememberTextFieldState(draft.body)

        LaunchedEffect(fromState, toState, ccState, subjectState, bodyState) {
            snapshotFlow {
                ComposeFieldSnapshot(
                    from = fromState.text.toString(),
                    to = toState.text.toString(),
                    cc = ccState.text.toString(),
                    subject = subjectState.text.toString(),
                    body = bodyState.text.toString(),
                )
            }
                .distinctUntilChanged()
                .collect { snap ->
                    if (snap.from != draft.fromAddress ||
                        snap.to != draft.to ||
                        snap.cc != draft.cc ||
                        snap.subject != draft.subject ||
                        snap.body != draft.body
                    ) {
                        onDraftChange(
                            draft.copy(
                                fromAddress = snap.from,
                                to = snap.to,
                                cc = snap.cc,
                                subject = snap.subject,
                                body = snap.body,
                            ),
                        )
                    }
                }
        }

        ListScreen(
            header = {
                ScreenHeader(
                    title = draft.mode.headerTitle,
                    nav = HeaderNav.close(onBack, label = "Discard"),
                ) {
                    CircleIconButton(VibeIcons.Archive, "Attach file", onClick = onAttachFile)
                    CircleIconButton(
                        icon = VibeIcons.Send,
                        contentDescription = if (sending) "Sending" else "Send",
                        onClick = if (sending) null else onSend,
                        filled = true,
                    )
                }
            },
        ) {
            ComposeField(
                label = "From",
                state = fromState,
                placeholder = "",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )
            ComposeField(
                label = "To",
                state = toState,
                placeholder = "Recipients",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )
            if (draft.cc.isNotBlank() || draft.mode == ComposeMode.ReplyAll) {
                ComposeField(
                    label = "Cc",
                    state = ccState,
                    placeholder = "Cc",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                )
            }
            ComposeField(
                label = "Subject",
                state = subjectState,
                placeholder = "Subject",
            )
            VibeTextField(
                state = bodyState,
                placeholder = "Compose email",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .heightIn(min = 320.dp),
                style = vibeTextStyle(17.sp, FontWeight.Light, 1.5.em),
                singleLine = false,
                contentDescription = "Message",
            )

            if (draft.attachmentPaths.isNotEmpty()) {
                SectionLabel("Attachments", top = 16.dp)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    draft.attachmentPaths.forEach { path ->
                        val file = File(path)
                        val size = if (file.exists()) file.length() else 0L
                        val label = "${file.name} · ${MailFormatting.formatByteSize(size)}"
                        val shape = RoundedCornerShape(20.dp)
                        val borderInset = cssBorderInset()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .clip(shape)
                                .vibeOutline(shape)
                                .padding(start = 16.dp + borderInset, end = 12.dp + borderInset),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VibeIcon(VibeIcons.File, 20.dp)
                            VibeTextLine(label, vibeTextStyle(15.sp), Modifier.weight(1f))
                            CircleIconButton(
                                icon = VibeIcons.Close,
                                contentDescription = "Remove ${file.name}",
                                onClick = { onRemoveAttachment(path) },
                                size = 36.dp,
                                iconSize = 16.dp,
                            )
                        }
                    }
                }
            }

            if (!errorText.isNullOrBlank()) {
                VibeText(
                    text = errorText,
                    style = vibeTextStyle(15.sp, FontWeight.Light, 22.sp),
                    color = VibeTheme.colors.accent,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }

            if (draft.draftId != null) {
                Row(modifier = Modifier.padding(top = 20.dp)) {
                    PillButton("Delete draft", onClick = onDeleteDraft)
                }
            }
        }
    }
}

private data class ComposeFieldSnapshot(
    val from: String,
    val to: String,
    val cc: String,
    val subject: String,
    val body: String,
)

/**
 * One header field: 64-wide label, the input (40 tall, 17 sp), hairline under it.
 * The row has no border-box sizing in `MailCompose.dc.html`: 60 of content plus the 1 dp line.
 */
@Composable
private fun ComposeField(
    label: String,
    state: TextFieldState,
    placeholder: String,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp + VibeTheme.dimens.divider)
            .bottomDivider()
            .padding(bottom = VibeTheme.dimens.divider),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeText(label, vibeTextStyle(15.sp), Modifier.width(64.dp), alpha = VibeAlpha.Muted)
        VibeTextField(
            state = state,
            placeholder = placeholder,
            modifier = Modifier
                .weight(1f)
                .height(40.dp),
            style = vibeTextStyle(17.sp),
            keyboardOptions = keyboardOptions,
            contentDescription = label,
        )
    }
}

/**
 * Native non-mockup screen: local Search across cached messages (v5 design).
 */
@Composable
fun MailSearchContent(
    query: String,
    results: List<MailMessage>,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    onQueryChange: (String) -> Unit = {},
    onOpenMessage: (MailMessage) -> Unit = {},
    onBack: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    val searchState = rememberTextFieldState(query)
    LaunchedEffect(searchState) {
        snapshotFlow { searchState.text.toString() }
            .distinctUntilChanged()
            .collect { onQueryChange(it) }
    }

    PinnedListScreen(
        header = { halo ->
            ScreenHeader(title = "Search", nav = HeaderNav.back(onBack), halo = halo)
        },
        pinned = {
            FloatingSearchPill(
                height = 52.dp,
                floating = LocalFloatingOverlay.current,
                horizontalPadding = 16.dp,
            ) {
                VibeIcon(VibeIcons.Search, 18.dp, tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted))
                VibeTextField(
                    state = searchState,
                    placeholder = "Search mail",
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp),
                    style = vibeTextStyle(16.sp),
                    contentDescription = "Search mail",
                )
                if (searchState.text.isNotEmpty()) {
                    CircleIconButton(
                        icon = VibeIcons.Close,
                        contentDescription = "Clear search",
                        onClick = { searchState.setTextAndPlaceCursorAtEnd("") },
                        size = 32.dp,
                        iconSize = 16.dp,
                        outlined = false,
                    )
                }
            }
        },
        pinnedBottomGap = 12.dp,
        scrollState = scrollState,
    ) {
        when {
            query.isBlank() -> {
                VibeText(
                    text = "Search senders, subjects, and message text.",
                    style = vibeTextStyle(15.sp, FontWeight.Light, 22.sp),
                    alpha = VibeAlpha.Muted,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            results.isEmpty() -> {
                VibeText(
                    text = "No matching mail.",
                    style = vibeTextStyle(17.sp, FontWeight.Light, 24.sp),
                    alpha = VibeAlpha.Muted,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            else -> {
                results.forEach { msg ->
                    MailInboxRow(
                        message = msg,
                        nowMillis = nowMillis,
                        zoneId = zoneId,
                        onClick = { onOpenMessage(msg) },
                    )
                }
            }
        }
    }
}

/**
 * Native non-mockup screen: Archive and Deleted mailbox folders (v5 design).
 */
@Composable
fun MailFolderContent(
    mailbox: Mailbox,
    messages: List<MailMessage>,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    statusNotice: String? = null,
    statusIsError: Boolean = false,
    onOpenMessage: (MailMessage) -> Unit = {},
    onEraseAllDeleted: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = mailbox.label, nav = HeaderNav.back(onBack))
        },
    ) {
        if (mailbox == Mailbox.Deleted && messages.isNotEmpty()) {
            VibeText(
                text = "Kept here until you erase them.",
                style = vibeTextStyle(15.sp, FontWeight.Light, 22.sp),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }

        if (!statusNotice.isNullOrBlank()) {
            VibeText(
                text = statusNotice,
                style = vibeTextStyle(14.sp, FontWeight.Light, 20.sp),
                color = if (statusIsError) VibeTheme.colors.accent else VibeTheme.colors.content,
                alpha = if (statusIsError) 1f else VibeAlpha.Muted,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }

        if (messages.isEmpty()) {
            VibeText(
                text = MailFormatting.formatEmptyMessage(mailbox),
                style = vibeTextStyle(17.sp, FontWeight.Light, 24.sp),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 20.dp),
            )
        } else {
            messages.forEach { msg ->
                MailInboxRow(
                    message = msg,
                    nowMillis = nowMillis,
                    zoneId = zoneId,
                    onClick = { onOpenMessage(msg) },
                )
            }

            if (mailbox == Mailbox.Deleted) {
                SectionLabel("Erase", top = 28.dp)
                ListRow(
                    title = "Erase deleted mail",
                    subtitle = MailFormatting.formatEraseRowSubtitle(messages.size),
                    leading = { IconBadge(VibeIcons.Trash) },
                    onClick = onEraseAllDeleted,
                )
            }
        }
    }
}

/**
 * Native non-mockup screen: 2-step permanent erase confirmation (v5 design).
 */
@Composable
fun MailEraseContent(
    count: Int,
    single: Boolean,
    onBack: () -> Unit = {},
    onConfirmErase: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Erase", nav = HeaderNav.back(onBack))
        },
    ) {
        VibeText(
            text = MailFormatting.formatEraseBody(count, single),
            style = vibeTextStyle(17.sp, FontWeight.Light, 1.55.em),
            modifier = Modifier.padding(top = 8.dp),
        )
        VibeText(
            text = MailFormatting.formatEraseBackNote(single),
            style = vibeTextStyle(15.sp, FontWeight.Light, 22.sp),
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(top = 12.dp),
        )
        Row(
            modifier = Modifier.padding(top = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PillButton(
                text = MailFormatting.formatEraseButtonLabel(count, single),
                onClick = onConfirmErase,
                filled = true,
            )
            PillButton(
                text = "Cancel",
                onClick = onBack,
            )
        }
    }
}

/**
 * Native non-mockup screen: First-run and editable IMAP/SMTP TLS account setup form (v5 design).
 */
@Composable
fun MailAccountSetupContent(
    form: AccountSetupFormState,
    sessionKey: Int = 0,
    isFirstRun: Boolean,
    verifying: Boolean = false,
    errorText: String? = null,
    onFormChange: (AccountSetupFormState) -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    onRemoveAccount: () -> Unit = {},
    onSave: () -> Unit = {},
) {
    key(sessionKey) {
        val emailState = rememberTextFieldState(form.emailAddress)
        val nameState = rememberTextFieldState(form.displayName)
        val passwordState = rememberTextFieldState(form.password)
        val imapHostState = rememberTextFieldState(form.imapHost)
        val imapPortState = rememberTextFieldState(form.imapPort)
        val smtpHostState = rememberTextFieldState(form.smtpHost)
        val smtpPortState = rememberTextFieldState(form.smtpPort)
        val usernameState = rememberTextFieldState(form.username)

        var imapTls by remember { mutableStateOf(form.imapTls) }
        var smtpTls by remember { mutableStateOf(form.smtpTls) }

        LaunchedEffect(
            emailState,
            nameState,
            passwordState,
            imapHostState,
            imapPortState,
            smtpHostState,
            smtpPortState,
            usernameState,
        ) {
            snapshotFlow {
                AccountSetupFormState(
                    emailAddress = emailState.text.toString(),
                    displayName = nameState.text.toString(),
                    username = usernameState.text.toString(),
                    password = passwordState.text.toString(),
                    imapHost = imapHostState.text.toString(),
                    imapPort = imapPortState.text.toString().filter(Char::isDigit),
                    imapTls = imapTls,
                    smtpHost = smtpHostState.text.toString(),
                    smtpPort = smtpPortState.text.toString().filter(Char::isDigit),
                    smtpTls = smtpTls,
                )
            }
                .distinctUntilChanged()
                .collect { next ->
                    if (next != form) onFormChange(next)
                }
        }

        val canSave = form.toAccountOrNull() != null && !verifying

        ListScreen(
            header = {
                ScreenHeader(
                    title = if (isFirstRun) "Mail" else "Mail account",
                    nav = if (isFirstRun) HeaderNav.home(onClose) else HeaderNav.back(onBack),
                )
            },
        ) {
            SectionLabel("Account", top = 8.dp)
            ComposeField(
                label = "Address",
                state = emailState,
                placeholder = "you@example.com",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )
            ComposeField(
                label = "Name",
                state = nameState,
                placeholder = "Your name",
            )
            SecureComposeField(
                label = "Password",
                state = passwordState,
                placeholder = "App password",
            )
            ComposeField(
                label = "User",
                state = usernameState,
                placeholder = "Same as address",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )

            SectionLabel("Receiving (IMAP)", top = 28.dp)
            ComposeField(
                label = "Host",
                state = imapHostState,
                placeholder = "imap.example.com",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            ComposeField(
                label = "Port",
                state = imapPortState,
                placeholder = "993",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Row(
                modifier = Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Chip(
                    text = "TLS",
                    selected = imapTls == TlsMode.ImplicitTls,
                    onClick = {
                        imapTls = TlsMode.ImplicitTls
                        val cur = imapPortState.text.toString()
                        if (cur == "143" || cur.isBlank()) imapPortState.setTextAndPlaceCursorAtEnd("993")
                        onFormChange(form.copy(imapTls = TlsMode.ImplicitTls, imapPort = imapPortState.text.toString()))
                    },
                )
                Chip(
                    text = "STARTTLS",
                    selected = imapTls == TlsMode.StartTls,
                    onClick = {
                        imapTls = TlsMode.StartTls
                        val cur = imapPortState.text.toString()
                        if (cur == "993" || cur.isBlank()) imapPortState.setTextAndPlaceCursorAtEnd("143")
                        onFormChange(form.copy(imapTls = TlsMode.StartTls, imapPort = imapPortState.text.toString()))
                    },
                )
            }

            SectionLabel("Sending (SMTP)", top = 28.dp)
            ComposeField(
                label = "Host",
                state = smtpHostState,
                placeholder = "smtp.example.com",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            ComposeField(
                label = "Port",
                state = smtpPortState,
                placeholder = "465",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Row(
                modifier = Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Chip(
                    text = "TLS",
                    selected = smtpTls == TlsMode.ImplicitTls,
                    onClick = {
                        smtpTls = TlsMode.ImplicitTls
                        val cur = smtpPortState.text.toString()
                        if (cur == "587" || cur.isBlank()) smtpPortState.setTextAndPlaceCursorAtEnd("465")
                        onFormChange(form.copy(smtpTls = TlsMode.ImplicitTls, smtpPort = smtpPortState.text.toString()))
                    },
                )
                Chip(
                    text = "STARTTLS",
                    selected = smtpTls == TlsMode.StartTls,
                    onClick = {
                        smtpTls = TlsMode.StartTls
                        val cur = smtpPortState.text.toString()
                        if (cur == "465" || cur.isBlank()) smtpPortState.setTextAndPlaceCursorAtEnd("587")
                        onFormChange(form.copy(smtpTls = TlsMode.StartTls, smtpPort = smtpPortState.text.toString()))
                    },
                )
            }

            if (!errorText.isNullOrBlank()) {
                VibeText(
                    text = errorText,
                    style = vibeTextStyle(15.sp, FontWeight.Light, 22.sp),
                    color = VibeTheme.colors.accent,
                    modifier = Modifier.padding(top = 20.dp),
                )
            }

            Row(
                modifier = Modifier.padding(top = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PillButton(
                    text = if (verifying) "Checking" else "Save",
                    onClick = if (canSave) onSave else null,
                    filled = canSave,
                )
                if (!isFirstRun) {
                    PillButton(
                        text = "Remove",
                        onClick = onRemoveAccount,
                    )
                }
            }
        }
    }
}

@Composable
private fun SecureComposeField(
    label: String,
    state: TextFieldState,
    placeholder: String,
) {
    val colors = VibeTheme.colors
    val style: TextStyle = vibeTextStyle(17.sp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp + VibeTheme.dimens.divider)
            .bottomDivider()
            .padding(bottom = VibeTheme.dimens.divider),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeText(label, vibeTextStyle(15.sp), Modifier.width(64.dp), alpha = VibeAlpha.Muted)
        BasicSecureTextField(
            state = state,
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .semantics { contentDescription = label },
            textStyle = style.merge(color = colors.content),
            textObfuscationMode = TextObfuscationMode.Hidden,
            cursorBrush = SolidColor(colors.content),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
            ),
            decorator = { field ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    if (state.text.isEmpty() && placeholder.isNotEmpty()) {
                        VibeTextLine(placeholder, style, alpha = VibeAlpha.Placeholder)
                    }
                    field()
                }
            },
        )
    }
}

/**
 * Matches Chromium Blink's rounded device-pixel line height for a unitless CSS `line-height`
 * multiplier (e.g., `17px * 1.55 = 26.35 CSS px -> 79 device px` at 3x), preventing Android's
 * `LineHeightStyleSpan` from ceiling `79.05` to `80 px` and drifting vertically across multi-line
 * paragraphs.
 */
@Composable
private fun cssMultipliedLineHeight(fontSize: TextUnit, multiplier: Float): TextUnit {
    val density = LocalDensity.current
    return with(density) {
        val targetPx = round(fontSize.toPx() * multiplier)
        var sp = targetPx.toSp()
        if (sp.toPx() > targetPx) {
            sp = sp.value.nextDown().sp
        }
        sp
    }
}

/**
 * Preserves Blink's fractional `LayoutUnit` paragraph height (`round(lineCount * fontSizePx * multiplier)`)
 * when Android's integer per-line `StaticLayout` (`lineCount * round(fontSizePx * multiplier)`)
 * drops the accumulated sub-pixel remainder (e.g., `12 * 79.05 = 948.6 -> 949 px` vs `12 * 79 = 948 px`).
 */
@Composable
private fun Modifier.cssFractionalParagraphHeight(
    fontSize: TextUnit,
    multiplier: Float,
): Modifier {
    val exactLinePx = with(LocalDensity.current) { fontSize.toPx() * multiplier }
    val intLinePx = round(exactLinePx).toInt()
    if (intLinePx <= 0) return this
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val lineCount = placeable.height / intLinePx
        val expectedHeight = if (lineCount > 0) {
            round(lineCount * exactLinePx).toInt()
        } else {
            placeable.height
        }
        layout(placeable.width, maxOf(placeable.height, expectedHeight)) {
            placeable.placeRelative(0, 0)
        }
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
