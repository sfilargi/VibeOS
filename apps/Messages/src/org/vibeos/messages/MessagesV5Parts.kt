/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BubbleDefaults
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.HomeBar
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.KeyboardLanguage
import com.vibeos.ui.components.KeyboardMode
import com.vibeos.ui.components.KeyboardState
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.MessageBubble
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.snapBorderWidth
import com.vibeos.ui.components.topDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.theme.vibeTopExtraInsets
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.delay

/**
 * Shared VibeOS v5 building blocks for VibeMessages, ported from handover
 * `ui/screens/messages/MessagesParts.kt` and aligned to CSS border-box snapping
 * and Blink Inter 4.1 line-box metrics.
 */

/**
 * CSS Values 4 "snap as a border width" in Dp, matching `Modifier.vibeOutline` so
 * `box-sizing: border-box` inner padding starts immediately inside the snapped border
 * (4 device px at 3x for 1.5 dp, rather than 4.5 px).
 */
@Composable
internal fun cssBorderInset(width: Dp = VibeTheme.dimens.outline): Dp {
    val density = LocalDensity.current
    return with(density) { snapBorderWidth(width.toPx()).toDp() }
}

/**
 * Inter 4.1 `hhea` CSS `line-height: normal` box height (ascender 1984, descender 494 over
 * 2048 units per em), matching Blink `SimpleFontData::PlatformInit()`
 * (`lroundf(ascent_px) + lroundf(descent_px)`).
 */
@Composable
internal fun interNormalLineHeight(fontSizeSp: Float): TextUnit {
    val density = LocalDensity.current
    return with(density) {
        val sizePx = fontSizeSp.sp.toPx()
        val linePx = (sizePx * 1984f / 2048f).roundToInt() + (sizePx * 494f / 2048f).roundToInt()
        linePx.toSp()
    }
}

/**
 * Local variant of `VibeSwitch` using CSS-snapped `cssBorderInset() + 3.dp` inner padding
 * (13 px at 3x vs `Controls.kt`'s `4.5.dp = 14 px`, avoiding 1 px knob/dot shift).
 * Listed for `v5-design` follow-up.
 */
@Composable
internal fun MsgSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val inset = cssBorderInset() + 3.dp
    Row(
        modifier = modifier
            .size(width = 60.dp, height = 36.dp)
            .clip(shape)
            .vibeOutline(shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            )
            .padding(inset),
        horizontalArrangement = if (checked) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { AccentDot() }
        }
        Box(Modifier.size(27.dp).background(VibeTheme.colors.content, CircleShape))
    }
}

/** Local variant of `SwitchRow` using [MsgSwitch]. */
@Composable
internal fun MsgSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    height: Dp = if (subtitle != null) 76.dp else 72.dp,
    leading: (@Composable () -> Unit)? = null,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        modifier = modifier,
        height = height,
        leading = leading,
        trailing = { MsgSwitch(checked, onCheckedChange, contentDescription = title) },
    )
}

/**
 * Local variant of `PillButton` using CSS-snapped `cssBorderInset()` (4 px at 3x instead of
 * `1.5.dp` = 5 px) so bordered pills and chips match Chromium border-box widths exactly.
 * Listed for `v5-design` follow-up.
 */
@Composable
internal fun MsgPillButton(
    text: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    height: Dp = 48.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 22.dp),
    textStyle: TextStyle = VibeTheme.type.label,
    icon: ImageVector? = null,
    iconSize: Dp = 20.dp,
    contentDescription: String? = null,
    bordered: Boolean = !filled,
) {
    PillButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        filled = filled,
        height = height,
        contentPadding = contentPadding,
        textStyle = textStyle,
        icon = icon,
        iconSize = iconSize,
        contentDescription = contentDescription,
        bordered = bordered || !filled,
    )
}

/**
 * Trailing value (`S17`: 15 sp, Muted, tabular) with Blink-matched `interNormalLineHeight(15f)`.
 * Listed for `v5-design` `RowValue` follow-up.
 */
@Composable
internal fun MsgRowValue(text: String, modifier: Modifier = Modifier) {
    val style = vibeTextStyle(
        size = 15.sp,
        weight = FontWeight.Light,
        lineHeight = interNormalLineHeight(15f),
        tabularNumbers = true,
    )
    VibeTextLine(text, style, modifier, alpha = VibeAlpha.Muted)
}

// ---------------------------------------------------------------------------------------------
// Conversation list rows (MsgList, MsgArchived, MsgDeleted)
// ---------------------------------------------------------------------------------------------

/** Display model for one conversation row in list screens. */
data class ConversationRowModel(
    val id: Long,
    val name: String,
    val time: String,
    val snippet: String,
    val unread: Boolean = false,
    val initial: String = MessagesFormatting.initialForName(name),
    val automated: Boolean = false,
)

/** Unread last message: CSS opacity 0.95 (read ones are Muted). */
private const val UnreadSnippetAlpha = 0.95f

/**
 * 76 dp conversation row (`S10` / `S12`): 44 dp initial badge, name (19 / 24) with optional
 * orange unread dot, time (13 sp, Muted) pushed to the end, last message (15 / 20) below.
 */
@Composable
internal fun ConversationRow(
    conversation: ConversationRowModel,
    onClick: () -> Unit,
) {
    val type = VibeTheme.type
    val spokenName = buildString {
        append(conversation.name)
        if (conversation.automated) append(", Automated")
        if (conversation.unread) append(", unread")
    }
    ListRow(
        onClick = onClick,
        leading = { InitialBadge(conversation.initial) },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeTextLine(
                    text = conversation.name,
                    style = type.body,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .semantics { contentDescription = spokenName },
                )
                if (conversation.unread) AccentDot()
            }
            VibeTextLine(conversation.time, type.meta, alpha = VibeAlpha.Muted)
        }
        VibeTextLine(
            text = conversation.snippet,
            style = type.bodySmall,
            alpha = if (conversation.unread) UnreadSnippetAlpha else VibeAlpha.Muted,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Conversation transcript (MsgConversation, MsgAttach, MsgDeletedDetail)
// ---------------------------------------------------------------------------------------------

/** One entry in a v5 conversation transcript: a day heading, received bubble, or sent bubble. */
sealed interface TranscriptItem {
    data class Day(val text: String) : TranscriptItem
    data class In(
        val text: String,
        val time: String,
        val attachments: List<MessageAttachment> = emptyList(),
        val otpCode: String? = null,
    ) : TranscriptItem

    data class Out(
        val text: String,
        val time: String,
        val attachments: List<MessageAttachment> = emptyList(),
    ) : TranscriptItem
}

/** Header of a conversation screen: back to list, optional call/video/details actions. */
@Composable
internal fun ConversationHeader(
    title: String,
    onBack: () -> Unit,
    showCallActions: Boolean = true,
    showDetailsAction: Boolean = true,
    onCall: () -> Unit = {},
    onVideoCall: () -> Unit = {},
    onDetails: () -> Unit = {},
) {
    ScreenHeader(title = title, nav = HeaderNav.back(onBack)) {
        if (showCallActions) {
            CircleIconButton(VibeIcons.Phone, "Call $title", onCall)
            CircleIconButton(VibeIcons.Video, "Video call $title", onVideoCall)
        }
        if (showDetailsAction) {
            CircleIconButton(VibeIcons.MoreVertical, "Conversation details", onDetails)
        }
    }
}

/**
 * Scrolling message thread inside the 24 dp page margins, from 120 dp top padding down to
 * [bottomPadding]. When [startAtEnd] is true, scroll value 0 is the bottom (newest message).
 */
@Composable
internal fun ThreadColumn(
    items: List<TranscriptItem>,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    startAtEnd: Boolean = false,
    onOpenAttachment: (MessageAttachment) -> Unit = {},
    onCopyCode: ((String) -> Unit)? = null,
) {
    val d = VibeTheme.dimens
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = d.pageMargin)
            .verticalScroll(scrollState, reverseScrolling = startAtEnd)
            .windowInsetsPadding(vibeTopExtraInsets())
            .padding(top = d.listTop, bottom = bottomPadding),
    ) {
        items.forEach { item ->
            when (item) {
                is TranscriptItem.Day -> TranscriptDayLabel(item.text)
                is TranscriptItem.In -> TranscriptMessage(
                    text = item.text,
                    time = item.time,
                    outgoing = false,
                    attachments = item.attachments,
                    otpCode = item.otpCode,
                    onOpenAttachment = onOpenAttachment,
                    onCopyCode = onCopyCode,
                )
                is TranscriptItem.Out -> TranscriptMessage(
                    text = item.text,
                    time = item.time,
                    outgoing = true,
                    attachments = item.attachments,
                    otpCode = null,
                    onOpenAttachment = onOpenAttachment,
                    onCopyCode = null,
                )
            }
        }
    }
}

private val AttachmentCardShape = RoundedCornerShape(14.dp)

@Composable
private fun TranscriptDayLabel(text: String) {
    val dayStyle = vibeTextStyle(
        size = 13.sp,
        weight = FontWeight.Light,
        lineHeight = interNormalLineHeight(13f),
        letterSpacing = 0.4.sp,
    )
    VibeText(
        text = text,
        style = dayStyle,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = 10.dp),
        alpha = VibeAlpha.Muted,
        textAlign = TextAlign.Center,
    )
}

/**
 * One transcript message: the shared v5 [MessageBubble] (received outlined faintly, sent
 * filled cream), with its attachments and one-time code inside.
 * Caption time (12 sp, Muted) beneath, 6 dp inset from the bubble's side.
 */
@Composable
private fun TranscriptMessage(
    text: String,
    time: String,
    outgoing: Boolean,
    attachments: List<MessageAttachment>,
    otpCode: String?,
    onOpenAttachment: (MessageAttachment) -> Unit,
    onCopyCode: ((String) -> Unit)?,
) {
    val captionStyle = vibeTextStyle(12.sp, FontWeight.Light, lineHeight = interNormalLineHeight(12f))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        MessageBubble(outgoing = outgoing) { ink ->
            if (attachments.isEmpty() && otpCode == null) {
                VibeText(text, BubbleDefaults.TextStyle, color = ink)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (text.isNotBlank()) {
                        VibeText(text, BubbleDefaults.TextStyle, color = ink)
                    }
                    attachments.forEach { att ->
                        BubbleAttachmentCard(
                            attachment = att,
                            outgoing = outgoing,
                            onClick = { onOpenAttachment(att) },
                        )
                    }
                    if (otpCode != null) {
                        SensitiveOtpCopyPill(code = otpCode, onCopyCode = onCopyCode)
                    }
                }
            }
        }
        VibeTextLine(
            text = time,
            style = captionStyle,
            modifier = Modifier.padding(start = if (outgoing) 0.dp else 6.dp, end = if (outgoing) 6.dp else 0.dp),
            alpha = VibeAlpha.Muted,
        )
    }
}

@Composable
private fun BubbleAttachmentCard(
    attachment: MessageAttachment,
    outgoing: Boolean,
    onClick: () -> Unit,
) {
    val colors = VibeTheme.colors
    val ink = if (outgoing) colors.onContent else colors.content
    val kindWord = MessagesFormatting.attachmentFallbackLabel(attachment)
    val subtitle = buildString {
        append(kindWord)
        if (attachment.sizeBytes > 0L) {
            append(" · ")
            append(MessagesFormatting.formatByteSize(attachment.sizeBytes))
        }
    }
    val icon = when {
        attachment.isImage -> VibeIcons.Image
        attachment.isVideo -> VibeIcons.Video
        attachment.isAudio -> VibeIcons.Mic
        else -> VibeIcons.File
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(AttachmentCardShape)
            .background(if (outgoing) colors.onContent.copy(alpha = 0.08f) else colors.content.copy(alpha = 0.10f))
            .clickable(role = Role.Button, onClickLabel = "Open ${attachment.displayName}", onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(icon, 18.dp, tint = ink)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            VibeTextLine(attachment.displayName, VibeTheme.type.bodySmall, color = ink)
            VibeTextLine(subtitle, VibeTheme.type.caption, color = ink, alpha = VibeAlpha.Muted)
        }
    }
}

@Composable
private fun SensitiveOtpCopyPill(
    code: String,
    onCopyCode: ((String) -> Unit)?,
) {
    val context = LocalContext.current
    var copied by remember(code) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2500)
            copied = false
        }
    }
    val pretty = MessagesFormatting.formatOtpForDisplay(code)
    MsgPillButton(
        text = if (copied) "Copied. Forgotten in a minute." else "Copy code $pretty",
        onClick = {
            if (onCopyCode != null) {
                onCopyCode(code)
            } else {
                copySensitiveOtpToClipboard(context, code)
            }
            copied = true
        },
        height = 40.dp,
        contentPadding = PaddingValues(horizontal = 16.dp),
        textStyle = VibeTheme.type.supporting.copy(lineHeight = TextStyle.Default.lineHeight),
    )
}

// ---------------------------------------------------------------------------------------------
// Small shared pieces (Attach options, Details actions, inline inputs)
// ---------------------------------------------------------------------------------------------

/**
 * Round outlined icon with a 13 sp label under it (8 dp apart), clickable as one button:
 * Attach options (60 / 24) and Details actions (56 / 22).
 */
@Composable
internal fun CircleAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    circleSize: Dp,
    iconSize: Dp,
    modifier: Modifier = Modifier,
) {
    val labelStyle = vibeTextStyle(13.sp, FontWeight.Light, lineHeight = interNormalLineHeight(13f))
    Column(
        modifier = modifier.vibeClickable(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconBadge(icon, size = circleSize, iconSize = iconSize)
        VibeText(label, labelStyle)
    }
}

/**
 * Borderless one-line input (40 dp tall, 16 sp) with a placeholder at Placeholder alpha;
 * the pill/box frame around it belongs to the caller.
 */
@Composable
internal fun InlineInput(
    state: TextFieldState,
    placeholder: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val inputStyle = vibeTextStyle(16.sp, FontWeight.Light, lineHeight = interNormalLineHeight(16f))
    VibeTextField(
        state = state,
        placeholder = placeholder,
        modifier = modifier.height(40.dp),
        style = inputStyle,
        contentDescription = label,
    )
}

// ---------------------------------------------------------------------------------------------
// CSS Flexbox §9.2.3-accurate local keyboard variant for MsgConversation mockup verification
// (Listed for v5-design follow-up in Keyboard.kt)
// ---------------------------------------------------------------------------------------------

private val MsgKeyLayouts = mapOf(
    "en" to listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").map { r -> r.map(Char::toString) },
    "el" to listOf(
        listOf(";", "ς", "ε", "ρ", "τ", "υ", "θ", "ι", "ο", "π"),
        listOf("α", "σ", "δ", "φ", "γ", "η", "ξ", "κ", "λ", "΄"),
        listOf("ζ", "χ", "ψ", "ω", "β", "ν", "μ"),
    ),
    "sym" to listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "€", "_", "&", "-", "+", "(", ")", "/"),
        listOf("*", "\"", "'", ":", ";", "!", "?"),
    ),
    "sym2" to listOf(
        listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"),
        listOf("£", "¢", "$", "¥", "^", "°", "=", "{", "}", "\\"),
        listOf("%", "©", "®", "™", "✓", "[", "]"),
    ),
)

private enum class MsgKeyLook { Plain, Special, Enter }

private data class MsgKeySpec(
    val look: MsgKeyLook,
    val label: String,
    val weight: Float,
    val dot: Boolean = false,
    val onClick: () -> Unit,
    val content: @Composable () -> Unit,
)

/**
 * Local variant of `VibeKeyboard` whose key rows follow CSS Flexbox §9.2.3 (`flex: w 1 0` with
 * `box-sizing: border-box`): bordered (`Special`) keys start at `2 * snappedBorderPx` base width
 * before remaining free space is distributed by `weight`. Listed for `v5-design` follow-up.
 */
@Composable
internal fun MsgVibeKeyboard(
    state: KeyboardState,
    modifier: Modifier = Modifier,
    enterLabel: String = "Enter",
    onEnter: (() -> Unit)? = null,
) {
    val colors = VibeTheme.colors
    val greek = state.language == KeyboardLanguage.Greek
    val letters = state.mode == KeyboardMode.Letters
    val layout = when (state.mode) {
        KeyboardMode.Letters -> if (greek) MsgKeyLayouts.getValue("el") else MsgKeyLayouts.getValue("en")
        KeyboardMode.Symbols -> MsgKeyLayouts.getValue("sym")
        KeyboardMode.MoreSymbols -> MsgKeyLayouts.getValue("sym2")
    }
    val upper = state.shift && letters

    fun letterSpec(ch: String): MsgKeySpec =
        if (ch == "΄") {
            MsgKeySpec(MsgKeyLook.Plain, "Accent", 1f, dot = state.accent, onClick = state::toggleAccent) {
                MsgKeyText("΄", 21.sp)
            }
        } else {
            val label = if (upper) ch.uppercase() else ch
            MsgKeySpec(MsgKeyLook.Plain, label, 1f, onClick = { state.type(ch) }) {
                MsgKeyText(label, 21.sp)
            }
        }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(316.dp)
            .background(colors.background)
            .topDivider()
            .padding(top = 5.dp)
            .semantics { contentDescription = "${state.language.label} keyboard" },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Suggestions strip: S103 places border-left: 1px on items 1 and 2 (none on item 0),
        // so CSS flex: 1 1 0 splits (width - 2 * 1dp) equally across the 3 suggestion slots.
        val suggestionStyle = vibeTextStyle(16.sp, FontWeight.Light, lineHeight = interNormalLineHeight(16f))
        Row(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            state.suggestions.forEachIndexed { i, word ->
                if (i > 0) {
                    Spacer(
                        Modifier
                            .width(VibeTheme.dimens.divider)
                            .height(40.dp)
                            .background(colors.line),
                    )
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .vibeClickable(onClick = { state.pick(word) })
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    VibeTextLine(word, suggestionStyle, textAlign = TextAlign.Center)
                }
            }
        }

        // Rows 1 and 2
        layout.take(2).forEachIndexed { r, keys ->
            MsgKeyRow(
                specs = keys.map(::letterSpec),
                horizontalPadding = if (r == 1 && keys.size == 9) 26.dp else 6.dp,
            )
        }

        // Row 3: shift / more symbols, letters, backspace
        val row3 = buildList {
            if (letters) {
                add(
                    MsgKeySpec(
                        look = MsgKeyLook.Special,
                        label = if (state.capsLock) "Caps lock on" else "Shift",
                        weight = 1.5f,
                        dot = state.shift,
                        onClick = { state.pressShift() },
                    ) { VibeIcon(VibeIcons.Shift, 20.dp) },
                )
            } else {
                add(
                    MsgKeySpec(
                        look = MsgKeyLook.Special,
                        label = "More symbols",
                        weight = 1.5f,
                        onClick = state::toggleMoreSymbols,
                    ) { MsgKeyText(if (state.mode == KeyboardMode.Symbols) "=\\<" else "?123", 15.sp) },
                )
            }
            layout[2].forEach { add(letterSpec(it)) }
            add(
                MsgKeySpec(
                    look = MsgKeyLook.Special,
                    label = "Delete",
                    weight = 1.5f,
                    onClick = state::backspace,
                ) { VibeIcon(VibeIcons.Backspace, 20.dp) },
            )
        }
        MsgKeyRow(specs = row3)

        // Row 4: mode, comma, globe, space, period, enter
        val row4 = listOf(
            MsgKeySpec(
                look = MsgKeyLook.Special,
                label = if (letters) "Symbols" else "Letters",
                weight = 1.5f,
                onClick = state::toggleSymbols,
            ) { MsgKeyText(if (letters) "?123" else state.language.lettersKey, 15.sp) },
            MsgKeySpec(MsgKeyLook.Plain, ",", 1f, onClick = { state.type(",") }) { MsgKeyText(",", 21.sp) },
            MsgKeySpec(
                look = MsgKeyLook.Special,
                label = if (greek) "Switch to English" else "Switch to Greek",
                weight = 1f,
                onClick = state::switchLanguage,
            ) { VibeIcon(VibeIcons.Globe, 19.dp) },
            MsgKeySpec(MsgKeyLook.Plain, "Space", 4.5f, onClick = state::space) {
                MsgKeyText(state.language.spaceLabel, 14.sp, alpha = VibeAlpha.Muted)
            },
            MsgKeySpec(MsgKeyLook.Plain, ".", 1f, onClick = { state.type(".") }) { MsgKeyText(".", 21.sp) },
            MsgKeySpec(
                look = MsgKeyLook.Enter,
                label = enterLabel,
                weight = 1.5f,
                onClick = onEnter ?: state::newLine,
            ) { VibeIcon(VibeIcons.Enter, 20.dp, tint = colors.onContent) },
        )
        MsgKeyRow(specs = row4)

        HomeBar(Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun MsgKeyRow(
    specs: List<MsgKeySpec>,
    horizontalPadding: Dp = 6.dp,
) {
    val colors = VibeTheme.colors
    val outlineDp = VibeTheme.dimens.outline
    val shape = RoundedCornerShape(10.dp)
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        content = {
            specs.forEach { spec ->
                Box(
                    Modifier
                        .clip(shape)
                        .then(
                            when (spec.look) {
                                MsgKeyLook.Plain -> Modifier.background(colors.content.copy(alpha = VibeAlpha.KeyCap))
                                MsgKeyLook.Special -> Modifier.vibeOutline(shape)
                                MsgKeyLook.Enter -> Modifier.background(colors.content)
                            },
                        )
                        .vibeClickable(spec.onClick, label = spec.label),
                    contentAlignment = Alignment.Center,
                ) {
                    spec.content()
                    if (spec.dot) {
                        AccentDot(Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = 6.dp), size = 6.dp)
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val totalWidth = constraints.maxWidth
        val keyHeight = 48.dp.roundToPx()
        val gapPx = 6.dp.roundToPx()
        val borderPx = snapBorderWidth(outlineDp.toPx())
        val baseWidths = FloatArray(specs.size) { i ->
            if (specs[i].look == MsgKeyLook.Special) 2f * borderPx else 0f
        }
        val totalGap = gapPx * (specs.size - 1).coerceAtLeast(0)
        val totalBase = baseWidths.sum()
        val totalWeight = specs.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
        val freeSpace = (totalWidth - totalGap - totalBase).coerceAtLeast(0f)

        // Cumulative float-to-int rounding avoids drifting gaps while matching CSS flexbox layout.
        var cursorF = 0f
        val xs = IntArray(specs.size)
        val ws = IntArray(specs.size)
        for (i in specs.indices) {
            val wF = baseWidths[i] + freeSpace * (specs[i].weight / totalWeight)
            val startPx = cursorF.roundToInt()
            val endPx = (cursorF + wF).roundToInt()
            xs[i] = startPx
            ws[i] = (endPx - startPx).coerceAtLeast(0)
            cursorF += wF + gapPx
        }

        val placeables = measurables.mapIndexed { i, m ->
            m.measure(Constraints.fixed(ws[i], keyHeight))
        }
        layout(totalWidth, keyHeight) {
            placeables.forEachIndexed { i, p ->
                p.placeRelative(xs[i], 0)
            }
        }
    }
}

@Composable
private fun MsgKeyText(text: String, size: TextUnit, alpha: Float = 1f) {
    val style = vibeTextStyle(size, FontWeight.Light, lineHeight = interNormalLineHeight(size.value))
    VibeTextLine(text, style, alpha = alpha, textAlign = TextAlign.Center)
}

/** AOSP Messaging ConversationListSwipeHelper.java:44-45: share of the row width that archives. */
private const val SwipeDismissFraction = 0.4f
private const val SwipeFlingFraction = 0.05f
/** AOSP Messaging res/values/constants.xml:84 swipe_duration_ms. */
private const val SwipeDurationMs = 300

/**
 * Swipe a conversation row left or right to archive it, as AOSP Messaging does
 * (packages/apps/Messaging/src/com/android/messaging/ui/conversationlist/ConversationListSwipeHelper.java):
 * the row archives when dragged past 40 % of its width, or flung faster than the system's minimum
 * fling velocity in the drag's direction after moving at least 5 % (isTargetSwipedFastEnough /
 * isTargetSwipedFarEnough, :400-430); otherwise it springs back. While it moves, the archive icon
 * shows on the uncovered side (ConversationListItemView.java:525-535).
 */
@Composable
internal fun SwipeToArchive(
    onArchive: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // The drag moves the row synchronously; only the settle after release animates.
    var offsetX by remember { mutableFloatStateOf(0f) }
    var widthPx by remember { mutableIntStateOf(0) }
    val minFling = android.view.ViewConfiguration.get(LocalContext.current).scaledMinimumFlingVelocity.toFloat()
    val dragState = rememberDraggableState { delta -> offsetX += delta }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { widthPx = it.width }
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                onDragStopped = { velocity ->
                    val x = offsetX
                    val w = widthPx.toFloat().coerceAtLeast(1f)
                    val fastEnough = abs(velocity) > minFling &&
                        (velocity > 0f) == (x > 0f) &&
                        abs(x) > SwipeFlingFraction * w
                    val farEnough = (velocity >= 0f) == (x > 0f) && abs(x) > SwipeDismissFraction * w
                    if (x != 0f && (fastEnough || farEnough)) {
                        animate(x, sign(x) * w, animationSpec = tween(SwipeDurationMs)) { v, _ -> offsetX = v }
                        onArchive()
                        offsetX = 0f
                    } else {
                        animate(x, 0f, animationSpec = tween(SwipeDurationMs)) { v, _ -> offsetX = v }
                    }
                },
            ),
    ) {
        if (offsetX != 0f) {
            Box(
                modifier = Modifier.matchParentSize().padding(horizontal = VibeTheme.dimens.pageMargin),
                contentAlignment = if (offsetX > 0f) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                VibeIcon(VibeIcons.Archive, 24.dp)
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .background(VibeTheme.colors.background),
        ) {
            content()
        }
    }
}
