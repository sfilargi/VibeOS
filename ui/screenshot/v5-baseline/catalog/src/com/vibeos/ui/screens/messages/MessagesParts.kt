package com.vibeos.ui.screens.messages

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

// ---------------------------------------------------------------------------------------------
// Conversation list rows (MsgList, MsgArchived)
// ---------------------------------------------------------------------------------------------

/** One conversation in a list: who, when, the last message, and whether it is unread. */
internal data class Conversation(
    val name: String,
    val time: String,
    val snippet: String,
    val unread: Boolean = false,
    val initial: String = name.take(1),
    val route: Route? = null,
)

/** Unread last message: CSS opacity 0.95 (read ones are Muted). */
private const val UnreadSnippetAlpha = 0.95f

/**
 * 76 conversation row: 44 initial, name (19 / 24) with the orange unread dot, time (13, Muted)
 * pushed to the end, last message (15 / 20) below.
 */
@Composable
internal fun ConversationRow(conversation: Conversation, onClick: () -> Unit) {
    val type = VibeTheme.type
    ListRow(onClick = onClick, leading = { InitialBadge(conversation.initial) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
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
                        .then(
                            if (conversation.unread) {
                                Modifier.semantics { contentDescription = "${conversation.name}, unread" }
                            } else {
                                Modifier
                            },
                        ),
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
// The thread with Mom (MsgConversation, MsgAttach)
// ---------------------------------------------------------------------------------------------

/** One entry of a thread: a day heading, a received bubble or a sent bubble. */
internal sealed interface ThreadItem {
    data class Day(val text: String) : ThreadItem
    data class In(val text: String, val time: String) : ThreadItem
    data class Out(val text: String, val time: String) : ThreadItem
}

internal val MomThread: List<ThreadItem> = listOf(
    ThreadItem.Day("Monday"),
    ThreadItem.In("Happy Monday! Call me when you have a minute.", "8:30 AM"),
    ThreadItem.Out("Great talking. I’ll check the train times for Sunday.", "12:31 PM"),
    ThreadItem.Day("Yesterday"),
    ThreadItem.In("Did you get home okay?", "9:15 PM"),
    ThreadItem.Out("Yes, just walked in. Thanks for dinner!", "9:18 PM"),
    ThreadItem.Day("Today"),
    ThreadItem.In("Are you still coming Sunday?", "8:55 AM"),
    ThreadItem.In("Bring the blue dish if you can", "9:02 AM"),
)

/** Header of the conversation with Mom: back to the list, call, video call, details. */
@Composable
internal fun MomConversationHeader(nav: Navigator) {
    ScreenHeader(title = "Mom", nav = HeaderNav.back({ nav.back(Route.MsgList) })) {
        CircleIconButton(VibeIcons.Phone, "Call Mom", { nav.go(Route.PhoneInCall) })
        CircleIconButton(VibeIcons.Video, "Video call Mom", { nav.go(Route.PhoneVideoCall) })
        CircleIconButton(VibeIcons.MoreVertical, "Conversation details", { nav.go(Route.MsgDetails) })
    }
}

/**
 * The scrolling thread: inside the page margins, from 120 down, [bottomPadding] at the end.
 * [startAtEnd] shows the newest messages first (the mockup scrolls to the bottom on open):
 * scroll value 0 is then the bottom of the thread.
 */
@Composable
internal fun ThreadColumn(
    items: List<ThreadItem>,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    startAtEnd: Boolean = false,
) {
    val d = VibeTheme.dimens
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = d.pageMargin)
            .verticalScroll(scrollState, reverseScrolling = startAtEnd)
            .padding(top = d.listTop, bottom = bottomPadding),
    ) {
        items.forEach { item ->
            when (item) {
                is ThreadItem.Day -> DayLabel(item.text)
                is ThreadItem.In -> Bubble(item.text, item.time, outgoing = false)
                is ThreadItem.Out -> Bubble(item.text, item.time, outgoing = true)
            }
        }
    }
}

private val DayStyle = vibeTextStyle(13.sp, letterSpacing = 0.4.sp)
private val BubbleStyle = vibeTextStyle(16.sp, FontWeight.Light, 22.sp)
private val InShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp)
private val OutShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)

@Composable
private fun DayLabel(text: String) {
    VibeText(
        text = text,
        style = DayStyle,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = 10.dp),
        alpha = VibeAlpha.Muted,
        textAlign = TextAlign.Center,
    )
}

/**
 * Message bubble (max 272): received = outlined, corner 6 bottom-left; sent = filled cream with
 * black text, corner 6 bottom-right. Time (12, Muted) under it, 6 in from the bubble's side.
 */
@Composable
private fun Bubble(text: String, time: String, outgoing: Boolean) {
    val colors = VibeTheme.colors
    // border-box padding 11 / 16; the received bubble's 1.5 border sits inside it.
    val inset = if (outgoing) 0.dp else VibeTheme.dimens.outline
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier
                .widthIn(max = 272.dp)
                .then(
                    if (outgoing) Modifier.background(colors.content, OutShape) else Modifier.vibeOutline(InShape),
                )
                .padding(horizontal = 16.dp + inset, vertical = 11.dp + inset),
        ) {
            VibeText(text, BubbleStyle, color = if (outgoing) colors.onContent else colors.content)
        }
        VibeTextLine(
            text = time,
            style = VibeTheme.type.caption,
            modifier = Modifier.padding(start = if (outgoing) 0.dp else 6.dp, end = if (outgoing) 6.dp else 0.dp),
            alpha = VibeAlpha.Muted,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Small shared pieces
// ---------------------------------------------------------------------------------------------

/**
 * Round outlined icon with a 13 sp label under it (8 apart), clickable as one button:
 * Attach options (60 / 24) and the Details actions (56 / 22).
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
    Column(
        modifier = modifier.vibeClickable(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconBadge(icon, size = circleSize, iconSize = iconSize)
        VibeText(label, VibeTheme.type.meta)
    }
}

private val InputStyle = vibeTextStyle(16.sp, FontWeight.Light)

/**
 * Borderless one-line input (40 tall, 16 sp) with a placeholder at Placeholder alpha; the box
 * around it belongs to the caller. [label] is the hidden `<label>`.
 */
@Composable
internal fun InlineInput(
    state: TextFieldState,
    placeholder: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    VibeTextField(
        state = state,
        placeholder = placeholder,
        modifier = modifier.height(40.dp),
        style = InputStyle,
        contentDescription = label,
    )
}
