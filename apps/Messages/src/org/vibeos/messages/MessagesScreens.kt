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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.Divider
import com.vibeos.ui.components.FloatingPillButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.KeyboardState
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.LocalFloatingOverlay
import com.vibeos.ui.components.PinnedListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.TextWithCaret
import com.vibeos.ui.components.UnderlineTextField
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.floatingSurface
import com.vibeos.ui.components.snapBorderWidth
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.theme.vibeTopExtraInsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor
import com.vibeos.ui.components.HaloSize

/**
 * Copies a 6-digit verification code to the system clipboard with `ClipDescription.EXTRA_IS_SENSITIVE = true`,
 * so `VibeKeyboard` masks it and forgets it after one minute.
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

/** Converts a production [MessageThread] into v5 [TranscriptItem] entries grouped by day. */
fun buildV5TranscriptItems(
    thread: MessageThread,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    showDeliveryStatus: Boolean = true,
): List<TranscriptItem> {
    val messages = thread.messages
    if (messages.isEmpty()) return emptyList()
    val lastSentId = messages.lastOrNull { it.isMine }?.id
    val isAutomated = (thread.senderKind == SenderKind.Machine)
    val out = ArrayList<TranscriptItem>(messages.size + 4)
    var previousDate: LocalDate? = null
    for (msg in messages) {
        val date = Instant.ofEpochMilli(msg.timestampMillis).atZone(zone).toLocalDate()
        if (date != previousDate) {
            out += TranscriptItem.Day(MessagesFormatting.formatV5DayHeading(msg.timestampMillis, nowMillis, zone))
            previousDate = date
        }
        val caption = MessagesFormatting.formatV5MessageCaption(
            message = msg,
            showDeliveryStatus = showDeliveryStatus && msg.isMine && msg.id == lastSentId,
            zone = zone,
        )
        if (msg.isMine) {
            out += TranscriptItem.Out(
                text = msg.text,
                time = caption,
                attachments = msg.attachments,
            )
        } else {
            val otp = if (isAutomated) MessagesFormatting.extractOtpCode(msg.text) else null
            out += TranscriptItem.In(
                text = msg.text,
                time = caption,
                attachments = msg.attachments,
                otpCode = otp,
            )
        }
    }
    return out
}

// =============================================================================================
// 1. MsgList — conversation list (mockup MsgList.dc.html)
// =============================================================================================

@Composable
fun MsgListScreen(
    conversations: List<ConversationRowModel>,
    archivedCount: Int = 0,
    showArchivedRow: Boolean = true,
    deletedCount: Int = 0,
    onOpenConversation: (Long) -> Unit = {},
    onStartChat: () -> Unit = {},
    onSearch: () -> Unit = {},
    onSettings: () -> Unit = {},
    onOpenArchived: () -> Unit = {},
    onOpenDeleted: () -> Unit = {},
    onClose: () -> Unit = {},
    onArchiveConversation: ((Long) -> Unit)? = null,
    showArchivedUndo: Boolean = false,
    onUndoArchive: () -> Unit = {},
) {
    val d = VibeTheme.dimens
    ListScreen(
        header = {
            ScreenHeader(title = "Messages", nav = HeaderNav.home(onClose)) {
                CircleIconButton(VibeIcons.Search, "Search messages", onSearch)
                CircleIconButton(VibeIcons.MoreVertical, "Messages settings", onSettings)
            }
        },
        bottomPadding = 140.dp,
        overlay = {
            FloatingPillButton(
                icon = VibeIcons.Message,
                text = "Start chat",
                onClick = onStartChat,
                // Outlined, not cream-filled (owner 2026-12-19: "there is no reason for start chat to be
                // filled white. Same in StavMail for writing an email").
                filled = false,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = d.pageMargin, bottom = d.floatingBottom),
            )
            if (showArchivedUndo) {
                // AOSP Messaging shows "archived" with Undo for 5 s after a swipe
                // (ConversationListItemView.java:539-551, SnackBar.java:37 LONG_DURATION_IN_MS).
                FloatingPillButton(
                    icon = VibeIcons.Archive,
                    text = "Archived · Undo",
                    onClick = onUndoArchive,
                    filled = false,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = d.pageMargin, bottom = d.floatingBottom),
                )
            }
        },
    ) {
        if (conversations.isEmpty() && !showArchivedRow && deletedCount == 0) {
            VibeText(
                text = "No messages.",
                style = VibeTheme.type.bodySmall,
                modifier = Modifier.padding(top = 16.dp),
                alpha = VibeAlpha.Muted,
            )
        } else {
            conversations.forEach { c ->
                key(c.id) {
                    if (onArchiveConversation != null) {
                        SwipeToArchive(onArchive = { onArchiveConversation(c.id) }) {
                            ConversationRow(c, onClick = { onOpenConversation(c.id) })
                        }
                    } else {
                        ConversationRow(c, onClick = { onOpenConversation(c.id) })
                    }
                }
            }
            if (showArchivedRow) {
                ListRow(
                    title = "Archived",
                    subtitle = MessagesFormatting.conversationCountLabel(archivedCount),
                    leading = { IconBadge(VibeIcons.Archive) },
                    onClick = onOpenArchived,
                )
            }
            if (deletedCount > 0) {
                ListRow(
                    title = "Deleted",
                    subtitle = MessagesFormatting.deletedSummary(deletedCount),
                    leading = { IconBadge(VibeIcons.Trash) },
                    onClick = onOpenDeleted,
                )
            }
        }
    }
}

// =============================================================================================
// 2. MsgConversation — conversation transcript + composer (mockup MsgConversation.dc.html)
// =============================================================================================

private val ComposerShape = RoundedCornerShape(24.dp)
private val ComposerTextStyle = vibeTextStyle(16.sp, FontWeight.Light, 22.sp)

@Composable
fun MsgConversationScreen(
    title: String,
    items: List<TranscriptItem>,
    isAutomated: Boolean = false,
    draft: String = "",
    onDraftChange: (String) -> Unit = {},
    pendingAttachments: List<MessageAttachment> = emptyList(),
    errorMessage: String? = null,
    onRemoveAttachment: (MessageAttachment) -> Unit = {},
    onSend: () -> Unit = {},
    onAttach: () -> Unit = {},
    onCall: () -> Unit = {},
    onVideoCall: () -> Unit = {},
    onDetails: () -> Unit = {},
    onDeleteThread: () -> Unit = {},
    onBack: () -> Unit = {},
    onOpenAttachment: (MessageAttachment) -> Unit = {},
    onCopyCode: ((String) -> Unit)? = null,
    embeddedKeyboard: KeyboardState? = null,
) {
    val colors = VibeTheme.colors
    val borderInset = cssBorderInset()
    val scroll = rememberScrollState()

    LaunchedEffect(items.size) { scroll.scrollTo(0) }

    VibeScreen {
        if (embeddedKeyboard != null) {
            // Mockup / embedded-keyboard layout matching MsgConversation.dc.html
            val has = embeddedKeyboard.text.trim().isNotEmpty()
            ThreadColumn(
                items = items,
                bottomPadding = 400.dp,
                scrollState = scroll,
                startAtEnd = true,
                onOpenAttachment = onOpenAttachment,
                onCopyCode = onCopyCode,
            )
            ConversationHeader(
                title = title,
                onBack = onBack,
                showCallActions = !isAutomated,
                onCall = onCall,
                onVideoCall = onVideoCall,
                onDetails = onDetails,
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = 328.dp)
                    .fillMaxWidth()
                    .blackHalo(ComposerShape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
                    .background(colors.background, ComposerShape),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                CircleIconButton(VibeIcons.Plus, "Attach", onAttach)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .vibeOutline(ComposerShape)
                        .padding(
                            start = 18.dp + borderInset,
                            end = 12.dp + borderInset,
                            top = 12.dp + borderInset,
                            bottom = 12.dp + borderInset,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextWithCaret(
                        text = if (has) embeddedKeyboard.text else "Text message" + embeddedKeyboard.text,
                        style = ComposerTextStyle,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = "Text message" },
                        caretHeight = 20.dp,
                        caretDrop = 4.dp,
                        alpha = if (has) 1f else VibeAlpha.Placeholder,
                    )
                    VibeIcon(VibeIcons.Smile, 20.dp, tint = colors.content.copy(alpha = VibeAlpha.Quiet))
                }
                if (has) {
                    CircleIconButton(VibeIcons.Send, "Send", onSend, filled = true)
                } else {
                    CircleIconButton(VibeIcons.Mic, "Record voice message", {})
                }
            }
            MsgVibeKeyboard(
                state = embeddedKeyboard,
                modifier = Modifier.align(Alignment.BottomCenter),
                enterLabel = "Send",
                onEnter = onSend,
            )
        } else {
            // Production layout with real Android IME (VibeKeyboard) via imePadding()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (items.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = VibeTheme.dimens.pageMargin),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            VibeText(
                                text = "No messages with $title yet.",
                                style = VibeTheme.type.bodySmall,
                                alpha = VibeAlpha.Muted,
                            )
                        }
                    } else {
                        ThreadColumn(
                            items = items,
                            bottomPadding = 24.dp,
                            scrollState = scroll,
                            startAtEnd = true,
                            onOpenAttachment = onOpenAttachment,
                            onCopyCode = onCopyCode,
                        )
                    }
                    ConversationHeader(
                        title = title,
                        onBack = onBack,
                        showCallActions = !isAutomated,
                        onCall = onCall,
                        onVideoCall = onVideoCall,
                        onDetails = onDetails,
                    )
                }

                if (pendingAttachments.isNotEmpty() && !isAutomated) {
                    PendingAttachmentsStrip(
                        attachments = pendingAttachments,
                        onRemove = onRemoveAttachment,
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    VibeText(
                        text = errorMessage,
                        style = VibeTheme.type.supporting,
                        color = colors.accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = VibeTheme.dimens.pageMargin, vertical = 8.dp),
                    )
                }

                if (isAutomated) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = VibeTheme.dimens.pageMargin, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        VibeText(
                            text = MessagesFormatting.AUTOMATED_UNANSWERABLE,
                            style = VibeTheme.type.bodySmall,
                            alpha = VibeAlpha.Muted,
                        )
                        MsgPillButton(
                            text = "Delete",
                            onClick = onDeleteThread,
                            icon = VibeIcons.Trash,
                            iconSize = 18.dp,
                        )
                    }
                } else {
                    val canSend = draft.isNotBlank() || pendingAttachments.isNotEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
                            .blackHalo(ComposerShape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
                            .background(colors.background, ComposerShape),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        CircleIconButton(VibeIcons.Plus, "Attach", onAttach)
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .vibeOutline(ComposerShape)
                                .padding(
                                    start = 18.dp + borderInset,
                                    end = 12.dp + borderInset,
                                    top = 12.dp + borderInset,
                                    bottom = 12.dp + borderInset,
                                ),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicTextField(
                                value = draft,
                                onValueChange = onDraftChange,
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { contentDescription = "Text message" },
                                textStyle = ComposerTextStyle.merge(color = colors.content),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                cursorBrush = SolidColor(colors.accent),
                                decorationBox = { inner ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (draft.isEmpty()) {
                                            VibeText(
                                                text = "Text message",
                                                style = ComposerTextStyle,
                                                alpha = VibeAlpha.Placeholder,
                                            )
                                        }
                                        inner()
                                    }
                                },
                            )
                            VibeIcon(VibeIcons.Smile, 20.dp, tint = colors.content.copy(alpha = VibeAlpha.Quiet))
                        }
                        if (canSend) {
                            CircleIconButton(VibeIcons.Send, "Send", onSend, filled = true)
                        } else {
                            CircleIconButton(VibeIcons.Mic, "Record voice message", {})
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingAttachmentsStrip(
    attachments: List<MessageAttachment>,
    onRemove: (MessageAttachment) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VibeTheme.dimens.pageMargin, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Divider()
        attachments.forEach { att ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBadge(
                    icon = when {
                        att.isImage -> VibeIcons.Image
                        att.isVideo -> VibeIcons.Video
                        att.isAudio -> VibeIcons.Mic
                        else -> VibeIcons.File
                    },
                    size = 40.dp,
                    iconSize = 18.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    VibeTextLine(att.displayName, VibeTheme.type.bodySmall)
                    VibeTextLine(
                        MessagesFormatting.attachmentFallbackLabel(att),
                        VibeTheme.type.supporting,
                        alpha = VibeAlpha.Muted,
                    )
                }
                CircleIconButton(
                    icon = VibeIcons.Close,
                    contentDescription = "Remove ${att.displayName}",
                    onClick = { onRemove(att) },
                    size = 40.dp,
                    iconSize = 18.dp,
                )
            }
        }
    }
}

// =============================================================================================
// 3. MsgAttach — attachment bottom sheet over dimmed thread (mockup MsgAttach.dc.html)
// =============================================================================================

enum class AttachOptionKind(val icon: ImageVector, val label: String) {
    Gallery(VibeIcons.Image, "Gallery"),
    Camera(VibeIcons.Camera, "Camera"),
    Files(VibeIcons.File, "Files"),
    Location(VibeIcons.MapPin, "Location"),
    Contact(VibeIcons.User, "Contact"),
    ScheduleSend(VibeIcons.Clock, "Schedule send"),
    Stickers(VibeIcons.Smile, "Stickers"),
    Voice(VibeIcons.Mic, "Voice"),
}

private const val AttachColumns = 4
private val AttachSheetRadius = 28.dp

@Composable
fun MsgAttachScreen(
    title: String,
    items: List<TranscriptItem>,
    onBack: () -> Unit = {},
    onCall: () -> Unit = {},
    onVideoCall: () -> Unit = {},
    onDetails: () -> Unit = {},
    onClose: () -> Unit = {},
    onSelectOption: (AttachOptionKind) -> Unit = {},
) {
    val colors = VibeTheme.colors
    val d = VibeTheme.dimens
    val borderInset = cssBorderInset()
    val sheetTitleStyle = vibeTextStyle(
        size = 26.sp,
        weight = FontWeight.ExtraLight,
        lineHeight = interNormalLineHeight(26f),
    )

    VibeScreen {
        // The thread behind the sheet at opacity .35 (header stays at full opacity).
        ThreadColumn(
            items = items,
            bottomPadding = 330.dp,
            modifier = Modifier.alpha(VibeAlpha.Line),
        )
        ConversationHeader(
            title = title,
            onBack = onBack,
            onCall = onCall,
            onVideoCall = onVideoCall,
            onDetails = onDetails,
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(colors.background, RoundedCornerShape(topStart = AttachSheetRadius, topEnd = AttachSheetRadius))
                .topEdgeOutline(AttachSheetRadius)
                .semantics { paneTitle = "Attach" }
                .padding(start = d.pageMargin, end = d.pageMargin, top = 16.dp + borderInset, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeText("Attach", sheetTitleStyle, Modifier.semantics { heading() })
                CircleIconButton(VibeIcons.Close, "Close", onClose)
            }
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                AttachOptionKind.entries.chunked(AttachColumns).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { option ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                CircleAction(
                                    icon = option.icon,
                                    label = option.label,
                                    onClick = { onSelectOption(option) },
                                    circleSize = 60.dp,
                                    iconSize = 24.dp,
                                )
                            }
                        }
                    }
                }
            }
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 108.dp, height = 4.dp)
                    .background(colors.content.copy(alpha = VibeAlpha.Faint), RoundedCornerShape(2.dp)),
            )
        }
    }
}

/**
 * Sheet's `border-top: 1.5px` with 28 dp top corners using CSS-snapped border width
 * (`snapBorderWidth`: 4 px at 3x), matching `Modifier.vibeOutline`.
 */
@Composable
private fun Modifier.topEdgeOutline(radius: Dp): Modifier {
    val color = VibeTheme.colors.content
    val width = VibeTheme.dimens.outline
    return drawBehind {
        val w = snapBorderWidth(width.toPx())
        val r = radius.toPx()
        val half = w / 2f
        val edge = Path().apply {
            moveTo(half, r)
            arcTo(Rect(half, half, 2 * r - half, 2 * r - half), 180f, 90f, false)
            lineTo(size.width - r, half)
            arcTo(Rect(size.width - 2 * r + half, half, size.width - half, 2 * r - half), 270f, 90f, false)
        }
        drawPath(edge, color, style = Stroke(w))
    }
}

// =============================================================================================
// 4. MsgNewChat — new conversation recipient picker (mockup MsgNewChat.dc.html)
// =============================================================================================

private val ToFieldShape = RoundedCornerShape(28.dp)

@Composable
fun MsgNewChatScreen(
    topContacts: List<ContactEntry>,
    allContacts: List<ContactEntry>,
    toState: TextFieldState = rememberTextFieldState(),
    sharingSummary: String? = null,
    onPickContact: (ContactEntry) -> Unit = {},
    onPickRawNumber: (String) -> Unit = {},
    onCreateGroup: () -> Unit = {},
    onCancel: () -> Unit = {},
) {
    val borderInset = cssBorderInset()
    val toLabelStyle = vibeTextStyle(16.sp, FontWeight.Light, lineHeight = interNormalLineHeight(16f))
    val trimmed = toState.text.toString().trim()
    val canMessageRaw = MessagesFormatting.isDialableNumber(trimmed)

    val filteredTop = remember(topContacts, trimmed) { filterContacts(topContacts, trimmed) }
    val filteredAll = remember(allContacts, trimmed) { filterContacts(allContacts, trimmed) }

    ListScreen(
        header = {
            ScreenHeader(
                title = "New conversation",
                nav = HeaderNav.close(onCancel, label = "Cancel"),
            )
        },
    ) {
        Row(
            modifier = Modifier
                .padding(bottom = 8.dp)
                .fillMaxWidth()
                .height(56.dp)
                .vibeOutline(ToFieldShape)
                .padding(horizontal = 20.dp + borderInset),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeTextLine("To", toLabelStyle, alpha = VibeAlpha.Muted)
            InlineInput(
                state = toState,
                placeholder = "Name, phone number or email",
                label = "To",
                modifier = Modifier.weight(1f),
            )
        }

        if (!sharingSummary.isNullOrBlank()) {
            VibeText(
                text = sharingSummary,
                style = VibeTheme.type.supporting,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                alpha = VibeAlpha.Muted,
            )
        }

        if (canMessageRaw) {
            ListRow(
                title = "Message $trimmed",
                subtitle = "Phone number",
                height = 72.dp,
                leading = { IconBadge(VibeIcons.Message) },
                onClick = { onPickRawNumber(trimmed) },
            )
        }

        ListRow(
            title = "Create group",
            leading = { IconBadge(VibeIcons.Users) },
            onClick = onCreateGroup,
        )

        if (filteredTop.isNotEmpty()) {
            SectionLabel("Top contacts", top = 20.dp)
            filteredTop.forEach { contact ->
                NewChatContactRow(contact, onClick = { onPickContact(contact) })
            }
        }

        if (filteredAll.isNotEmpty()) {
            SectionLabel("All contacts", top = 24.dp)
            filteredAll.forEach { contact ->
                NewChatContactRow(contact, onClick = { onPickContact(contact) })
            }
        }

        if (filteredTop.isEmpty() && filteredAll.isEmpty() && !canMessageRaw) {
            VibeText(
                text = if (trimmed.isEmpty()) "No contacts with phone numbers." else "No contacts match \"$trimmed\".",
                style = VibeTheme.type.bodySmall,
                modifier = Modifier.padding(top = 24.dp),
                alpha = VibeAlpha.Muted,
            )
        }
    }
}

private fun filterContacts(contacts: List<ContactEntry>, trimmedQuery: String): List<ContactEntry> {
    if (trimmedQuery.isEmpty()) return contacts
    val qLower = trimmedQuery.lowercase()
    val qDigits = MessagesFormatting.normalizeAddress(trimmedQuery)
    return contacts.filter { c ->
        c.displayName.lowercase().contains(qLower) ||
            (qDigits.isNotEmpty() && MessagesFormatting.normalizeAddress(c.phoneNumber).contains(qDigits))
    }
}

@Composable
private fun NewChatContactRow(contact: ContactEntry, onClick: () -> Unit) {
    ListRow(
        title = contact.displayName,
        subtitle = contact.label?.takeIf { it.isNotBlank() } ?: contact.phoneNumber,
        height = 72.dp,
        leading = { InitialBadge(MessagesFormatting.initialForName(contact.displayName)) },
        onClick = onClick,
    )
}

// =============================================================================================
// 5. MsgSearch — search messages + filter chips (mockup MsgSearch.dc.html)
// =============================================================================================

data class SearchResultItem(
    val threadId: Long,
    val name: String,
    val text: String,
    val time: String,
    val initial: String = MessagesFormatting.initialForName(name),
    val clickable: Boolean = true,
)

private val SearchFilterLabels = listOf("Unread", "Starred", "Images", "Videos", "Places", "Links")
private val SearchFieldShape = RoundedCornerShape(24.dp)
private val SearchEmptyStyle = vibeTextStyle(16.sp, FontWeight.Light, 1.45.em)

@Composable
fun MsgSearchScreen(
    queryState: TextFieldState,
    selectedFilter: String,
    onSelectFilter: (String) -> Unit,
    results: List<SearchResultItem>,
    onResultClick: (SearchResultItem) -> Unit = {},
    onBack: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    val d = VibeTheme.dimens
    val q = queryState.text.toString().trim()
    val chipStyle = vibeTextStyle(15.sp, FontWeight.Light, lineHeight = interNormalLineHeight(15f))
    val resultNameStyle = vibeTextStyle(19.sp, FontWeight.Light, lineHeight = interNormalLineHeight(19f))
    val resultTimeStyle = vibeTextStyle(13.sp, FontWeight.Light, lineHeight = interNormalLineHeight(13f))
    val resultSnippetStyle = vibeTextStyle(15.sp, FontWeight.Light, lineHeight = interNormalLineHeight(15f))

    PinnedListScreen(
        header = { halo -> MsgSearchHeader(queryState, onBack = onBack, halo = halo) },
        pinned = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = d.pageMargin),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SearchFilterLabels.forEach { label ->
                    val on = selectedFilter == label
                    MsgPillButton(
                        text = label,
                        onClick = { onSelectFilter(if (on) "" else label) },
                        modifier = Modifier.semantics { selected = on },
                        filled = on,
                        bordered = true,
                        height = 40.dp,
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        textStyle = chipStyle,
                    )
                }
            }
        },
        pinnedBottomGap = 8.dp,
        pinnedHorizontalPadding = 0.dp,
        scrollState = scrollState,
    ) {
        SectionLabel(
            text = "Messages",
            top = 16.dp,
            modifier = Modifier.semantics {
                stateDescription = "${results.size} results"
                liveRegion = LiveRegionMode.Polite
            },
        )

        results.forEach { r ->
            ListRow(
                height = 76.dp + d.divider,
                onClick = if (r.clickable) ({ onResultClick(r) }) else null,
                leading = { InitialBadge(r.initial) },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VibeTextLine(r.name, resultNameStyle, Modifier.weight(1f))
                    VibeTextLine(r.time, resultTimeStyle, alpha = VibeAlpha.Muted)
                }
                VibeTextLine(r.text, resultSnippetStyle, alpha = VibeAlpha.Quiet)
            }
        }

        if ((q.isNotEmpty() || selectedFilter.isNotEmpty()) && results.isEmpty()) {
            VibeText(
                text = "No messages match",
                style = SearchEmptyStyle,
                modifier = Modifier.padding(top = 32.dp),
                alpha = VibeAlpha.Muted,
            )
        }
    }
}

@Composable
private fun MsgSearchHeader(
    query: TextFieldState,
    onBack: () -> Unit,
    halo: Boolean = true,
) {
    val d = VibeTheme.dimens
    val borderInset = cssBorderInset()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (halo) {
                    Modifier.floatingSurface(blur = HaloSize.Header.blur, spread = HaloSize.Header.spread)
                } else {
                    Modifier.background(VibeTheme.colors.background)
                },
            )
            .windowInsetsPadding(vibeTopExtraInsets())
            .height(d.headerHeight)
            .padding(start = d.pageMargin, end = d.pageMargin, top = d.headerTop, bottom = d.headerBottom),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalFloatingOverlay provides false) {
            CircleIconButton(VibeIcons.ArrowLeft, "Back", onBack)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .vibeOutline(SearchFieldShape)
                    .padding(start = 18.dp + borderInset, end = 4.dp + borderInset),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeIcon(VibeIcons.Search, 18.dp)
                InlineInput(
                    state = query,
                    placeholder = "Search messages",
                    label = "Search messages",
                    modifier = Modifier.weight(1f),
                )
                CircleIconButton(
                    icon = VibeIcons.Close,
                    contentDescription = "Clear search",
                    onClick = { query.clearText() },
                    size = 40.dp,
                    iconSize = 18.dp,
                    outlined = false,
                )
            }
        }
    }
}

// =============================================================================================
// 6. MsgDetails — conversation details (mockup MsgDetails.dc.html)
// =============================================================================================

@Composable
fun MsgDetailsScreen(
    name: String,
    subtitle: String,
    initial: String = MessagesFormatting.initialForName(name),
    notificationsEnabled: Boolean = true,
    onNotificationsChange: (Boolean) -> Unit = {},
    soundLabel: String = "Chime",
    onSoundClick: () -> Unit = {},
    pinned: Boolean = false,
    onPinnedChange: (Boolean) -> Unit = {},
    mediaSubtitle: String = "None yet",
    onMediaClick: () -> Unit = {},
    isArchived: Boolean = false,
    onArchiveClick: () -> Unit = {},
    onBlockClick: () -> Unit = {},
    onDeleteClick: () -> Unit = {},
    onCallClick: () -> Unit = {},
    onVideoClick: () -> Unit = {},
    onContactClick: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val nameStyle = vibeTextStyle(32.sp, FontWeight.ExtraLight, lineHeight = interNormalLineHeight(32f))
    val numberStyle = vibeTextStyle(15.sp, FontWeight.Light, lineHeight = interNormalLineHeight(15f))

    ListScreen(
        header = { ScreenHeader(title = "Details", nav = HeaderNav.back(onBack)) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            InitialBadge(initial, size = 96.dp)
            VibeText(name, nameStyle, Modifier.semantics { heading() })
            VibeText(subtitle, numberStyle, alpha = VibeAlpha.Muted)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(bottom = 20.dp + VibeTheme.dimens.divider),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
        ) {
            CircleAction(VibeIcons.Phone, "Call", onCallClick, circleSize = 56.dp, iconSize = 22.dp, modifier = Modifier.width(72.dp))
            CircleAction(VibeIcons.Video, "Video", onVideoClick, circleSize = 56.dp, iconSize = 22.dp, modifier = Modifier.width(72.dp))
            CircleAction(VibeIcons.Info, "Contact", onContactClick, circleSize = 56.dp, iconSize = 22.dp, modifier = Modifier.width(72.dp))
        }

        SectionLabel("Conversation", top = 20.dp)
        MsgSwitchRow(
            title = "Notifications",
            subtitle = "Sound, pop on screen",
            checked = notificationsEnabled,
            onCheckedChange = onNotificationsChange,
            leading = { IconBadge(VibeIcons.Bell) },
        )
        ListRow(
            title = "Sound",
            subtitle = soundLabel,
            leading = { IconBadge(VibeIcons.Bell) },
            onClick = onSoundClick,
        )
        MsgSwitchRow(
            title = "Pin conversation",
            subtitle = "Keep at the top of the list",
            checked = pinned,
            onCheckedChange = onPinnedChange,
            leading = { IconBadge(VibeIcons.Tag) },
        )
        ListRow(
            title = "Photos and videos",
            subtitle = mediaSubtitle,
            leading = { IconBadge(VibeIcons.Image) },
            onClick = onMediaClick,
        )
        ListRow(
            title = if (isArchived) "Unarchive" else "Archive",
            leading = { IconBadge(VibeIcons.Archive) },
            onClick = onArchiveClick,
        )
        ListRow(
            title = "Block and report spam",
            leading = { IconBadge(VibeIcons.Ban) },
            onClick = onBlockClick,
        )
        ListRow(
            title = "Delete conversation",
            leading = { IconBadge(VibeIcons.Trash) },
            onClick = onDeleteClick,
        )
    }
}

// =============================================================================================
// 7. MsgArchived — archived conversations (mockup MsgArchived.dc.html)
// =============================================================================================

@Composable
fun MsgArchivedScreen(
    conversations: List<ConversationRowModel>,
    onOpenConversation: (Long) -> Unit = {},
    onBack: () -> Unit = {},
) {
    // CSS line-height: 1.45 on 15px = 21.75 CSS px -> Blink floors per-line height to 21.75*3 = 65 px.
    val density = LocalDensity.current
    val noteLineHeight = with(density) { floor(15.sp.toPx() * 1.45f).toSp() }
    val noteStyle = vibeTextStyle(15.sp, FontWeight.Light, lineHeight = noteLineHeight)

    ListScreen(
        header = { ScreenHeader(title = "Archived", nav = HeaderNav.back(onBack)) },
    ) {
        VibeText(
            text = "Archived conversations move back to your inbox when someone replies.",
            style = noteStyle,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            alpha = VibeAlpha.Muted,
        )
        conversations.forEach { c ->
            ConversationRow(c, onClick = { onOpenConversation(c.id) })
        }
    }
}

// =============================================================================================
// 8. MsgBlocked — spam protection & blocked numbers (mockup MsgBlocked.dc.html)
// =============================================================================================

@Composable
fun MsgBlockedScreen(
    spamProtection: Boolean,
    onSpamProtectionChange: (Boolean) -> Unit,
    blockedNumbers: List<String>,
    onUnblockNumber: (String) -> Unit,
    onAddNumber: (String) -> Unit = {},
    spamConversationsSubtitle: String = "0 conversations",
    onOpenSpamConversations: () -> Unit = {},
    canBlockNumbers: Boolean = true,
    onBack: () -> Unit = {},
) {
    val d = VibeTheme.dimens
    var addingNumber by rememberSaveable { mutableStateOf(false) }
    val newNumberState = rememberTextFieldState()
    val numberStyle = vibeTextStyle(19.sp, FontWeight.Light, lineHeight = interNormalLineHeight(19f))
    val unblockStyle = vibeTextStyle(14.sp, FontWeight.Light, lineHeight = interNormalLineHeight(14f))
    val emptyStyle = vibeTextStyle(15.sp, FontWeight.Light, 1.45.em)

    ListScreen(
        header = { ScreenHeader(title = "Spam and blocked", nav = HeaderNav.back(onBack)) },
    ) {
        MsgSwitchRow(
            title = "Spam protection",
            subtitle = "Warn about suspected spam messages",
            checked = spamProtection,
            onCheckedChange = onSpamProtectionChange,
            leading = { IconBadge(VibeIcons.Shield) },
        )
        ListRow(
            title = "Spam and blocked conversations",
            subtitle = spamConversationsSubtitle,
            leading = { IconBadge(VibeIcons.Archive) },
            onClick = onOpenSpamConversations,
        )

        SectionLabel("Blocked numbers", top = 24.dp)
        blockedNumbers.forEach { number ->
            ListRow(
                height = 72.dp + d.divider,
                leading = { IconBadge(VibeIcons.Ban) },
                trailing = {
                    MsgPillButton(
                        text = "Unblock",
                        onClick = { onUnblockNumber(number) },
                        height = 40.dp,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        textStyle = unblockStyle,
                        contentDescription = "Unblock $number",
                    )
                },
            ) {
                VibeTextLine(number, numberStyle)
            }
        }
        if (blockedNumbers.isEmpty()) {
            VibeText(
                text = if (canBlockNumbers) "No blocked numbers" else "Set Messages as default SMS app to manage blocked numbers",
                style = emptyStyle,
                modifier = Modifier.padding(top = 20.dp),
                alpha = VibeAlpha.Muted,
            )
        }

        if (addingNumber) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                UnderlineTextField(
                    state = newNumberState,
                    placeholder = "Phone number",
                    height = 48.dp,
                    accent = true,
                    contentDescription = "Phone number to block",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MsgPillButton(
                        text = "Block",
                        filled = true,
                        onClick = {
                            val trimmed = newNumberState.text.toString().trim()
                            if (trimmed.isNotEmpty()) {
                                onAddNumber(trimmed)
                                newNumberState.clearText()
                                addingNumber = false
                            }
                        },
                    )
                    MsgPillButton(
                        text = "Cancel",
                        onClick = {
                            newNumberState.clearText()
                            addingNumber = false
                        },
                    )
                }
            }
        } else {
            ListRow(
                title = "Add a number",
                leading = { IconBadge(VibeIcons.Plus) },
                onClick = { if (canBlockNumbers) addingNumber = true },
            )
        }
    }
}

// =============================================================================================
// 9. MsgNotifications — notification settings (mockup MsgNotifications.dc.html)
// =============================================================================================

@Composable
fun MsgNotificationsScreen(
    showNotifications: Boolean,
    onShowNotificationsChange: (Boolean) -> Unit,
    showOnLockScreen: Boolean,
    onShowOnLockScreenChange: (Boolean) -> Unit,
    popOnScreen: Boolean,
    onPopOnScreenChange: (Boolean) -> Unit,
    bubblesEnabled: Boolean,
    onBubblesChange: (Boolean) -> Unit,
    vibrateEnabled: Boolean,
    onVibrateChange: (Boolean) -> Unit,
    soundLabel: String = "Chime",
    onSoundClick: () -> Unit = {},
    dotLabel: String = "On",
    onDotClick: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = { ScreenHeader(title = "Notifications", nav = HeaderNav.back(onBack)) },
    ) {
        MsgSwitchRow(
            title = "Show notifications",
            subtitle = "For new messages and replies",
            checked = showNotifications,
            onCheckedChange = onShowNotificationsChange,
        )
        MsgSwitchRow(
            title = "On lock screen",
            subtitle = "Show message content",
            checked = showOnLockScreen,
            onCheckedChange = onShowOnLockScreenChange,
        )
        MsgSwitchRow(
            title = "Pop on screen",
            subtitle = "Show a preview at the top of the screen",
            checked = popOnScreen,
            onCheckedChange = onPopOnScreenChange,
        )
        MsgSwitchRow(
            title = "Bubbles",
            subtitle = "Float conversations over other apps",
            checked = bubblesEnabled,
            onCheckedChange = onBubblesChange,
        )
        MsgSwitchRow(
            title = "Vibrate",
            checked = vibrateEnabled,
            onCheckedChange = onVibrateChange,
        )
        ListRow(
            title = "Sound",
            onClick = onSoundClick,
            trailing = { MsgRowValue(soundLabel) },
        )
        ListRow(
            title = "Notification dot",
            onClick = onDotClick,
            trailing = { MsgRowValue(dotLabel) },
        )
    }
}

// =============================================================================================
// 10. MsgSettings — messages settings (mockup MsgSettings.dc.html)
// =============================================================================================

@Composable
fun MsgSettingsScreen(
    chatFeaturesSubtitle: String = "SMS and MMS",
    blockedSubtitle: String = "0 blocked",
    outgoingSounds: Boolean = true,
    onOutgoingSoundsChange: (Boolean) -> Unit = {},
    onChatFeatures: () -> Unit = {},
    onNotifications: () -> Unit = {},
    onAppearance: () -> Unit = {},
    onBlocked: () -> Unit = {},
    onSuggestions: () -> Unit = {},
    onAutomaticPreviews: () -> Unit = {},
    onAdvanced: () -> Unit = {},
    onAbout: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = { ScreenHeader(title = "Settings", nav = HeaderNav.back(onBack)) },
    ) {
        ListRow(
            title = "Chat features",
            subtitle = chatFeaturesSubtitle,
            leading = { IconBadge(VibeIcons.Message) },
            onClick = onChatFeatures,
        )
        ListRow(
            title = "Notifications",
            subtitle = "Sound, lock screen, bubbles",
            leading = { IconBadge(VibeIcons.Bell) },
            onClick = onNotifications,
        )
        ListRow(
            title = "Appearance",
            subtitle = "Theme, text size",
            leading = { IconBadge(VibeIcons.Palette) },
            onClick = onAppearance,
        )
        ListRow(
            title = "Spam protection and blocked",
            subtitle = blockedSubtitle,
            leading = { IconBadge(VibeIcons.Shield) },
            onClick = onBlocked,
        )
        ListRow(
            title = "Suggestions",
            subtitle = "Smart reply, suggested actions",
            leading = { IconBadge(VibeIcons.MessageText) },
            onClick = onSuggestions,
        )
        ListRow(
            title = "Automatic previews",
            subtitle = "Show link previews",
            leading = { IconBadge(VibeIcons.Link) },
            onClick = onAutomaticPreviews,
        )
        MsgSwitchRow(
            title = "Outgoing message sounds",
            checked = outgoingSounds,
            onCheckedChange = onOutgoingSoundsChange,
            leading = { IconBadge(VibeIcons.Volume) },
        )
        ListRow(
            title = "Advanced",
            subtitle = "Group messaging, auto-download, delivery reports",
            leading = { IconBadge(VibeIcons.Gear) },
            onClick = onAdvanced,
        )
        ListRow(
            title = "About, terms and privacy",
            leading = { IconBadge(VibeIcons.Info) },
            onClick = onAbout,
        )
    }
}

// =============================================================================================
// Native Non-Mockup Screens Styled in VibeOS v5 (Deleted, DeletedDetail, Erase)
// =============================================================================================

/** Soft-deleted conversations kept in VibeMessages' private store until Put back or Erase. */
@Composable
fun MsgDeletedScreen(
    conversations: List<ConversationRowModel>,
    onOpenDeletedConversation: (Long) -> Unit = {},
    onOpenErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = { ScreenHeader(title = "Deleted", nav = HeaderNav.back(onBack)) },
    ) {
        VibeText(
            text = "Deleted conversations are removed from your phone's message store and kept here until you erase them.",
            style = VibeTheme.type.bodySmall,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            alpha = VibeAlpha.Muted,
        )
        if (conversations.isEmpty()) {
            VibeText(
                text = "No deleted messages.",
                style = VibeTheme.type.bodySmall,
                modifier = Modifier.padding(top = 12.dp),
                alpha = VibeAlpha.Muted,
            )
        } else {
            conversations.forEach { c ->
                ConversationRow(c, onClick = { onOpenDeletedConversation(c.id) })
            }
            SectionLabel("Erase", top = 24.dp)
            ListRow(
                title = "Erase deleted messages",
                subtitle = MessagesFormatting.eraseRowSubtitle(conversations.size),
                leading = { IconBadge(VibeIcons.Trash) },
                onClick = onOpenErase,
            )
        }
    }
}

/** Read-only view of a soft-deleted conversation with "Put back" forward action. */
@Composable
fun MsgDeletedDetailScreen(
    title: String,
    items: List<TranscriptItem>,
    onPutBack: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val d = VibeTheme.dimens
    VibeScreen {
        ThreadColumn(
            items = items,
            bottomPadding = 140.dp,
            startAtEnd = true,
        )
        ConversationHeader(
            title = title,
            onBack = onBack,
            showCallActions = false,
            showDetailsAction = false,
        )
        BottomFloating(alignment = Alignment.BottomEnd) {
            MsgPillButton(
                text = "Put back",
                onClick = onPutBack,
                filled = true,
            )
        }
    }
}

/** Step 2 permanent erase confirmation screen in VibeOS v5 style. */
@Composable
fun MsgEraseScreen(
    deletedCount: Int,
    onConfirmErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    VibeScreen {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Erase deleted messages",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                )
            },
            bottomPadding = 140.dp,
        ) {
            VibeText(
                text = MessagesFormatting.eraseLossStatement(deletedCount),
                style = VibeTheme.type.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
            Spacer(Modifier.height(16.dp))
        }
        BottomFloating {
            MsgPillButton(
                text = MessagesFormatting.eraseButtonLabel(deletedCount),
                onClick = onConfirmErase,
                filled = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
