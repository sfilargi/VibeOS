package com.vibeos.ui.screens.earlier

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.time.LocalTime

private enum class EntryKind { Day, Call, In, Out }

private data class MomEntry(
    val kind: EntryKind,
    val text: String,
    val time: String = "",
    val isNew: Boolean = false,
)

private val MomHistory = listOf(
    MomEntry(EntryKind.Day, "Monday"),
    MomEntry(EntryKind.In, "Happy Monday! Call me when you have a minute.", "8:30 AM"),
    MomEntry(EntryKind.Call, "Call · 18 min", "12:10 PM"),
    MomEntry(EntryKind.Out, "Great talking. I’ll check the train times for Sunday.", "12:31 PM"),
    MomEntry(EntryKind.Day, "Yesterday"),
    MomEntry(EntryKind.Call, "Missed call", "5:45 PM"),
    MomEntry(EntryKind.Call, "Call · 12 min", "6:40 PM"),
    MomEntry(EntryKind.In, "Did you get home okay?", "9:15 PM"),
    MomEntry(EntryKind.Out, "Yes, just walked in. Thanks for dinner!", "9:18 PM"),
    MomEntry(EntryKind.Day, "Today"),
    MomEntry(EntryKind.Call, "Call · 4 min", "8:10 AM"),
    MomEntry(EntryKind.In, "Are you still coming Sunday?", "8:55 AM"),
    MomEntry(EntryKind.In, "Bring the blue dish if you can", "9:02 AM", isNew = true),
)

/** Messages sent on this screen (text, time pairs) survive configuration changes. */
private val SentSaver = listSaver<SnapshotStateList<MomEntry>, String>(
    save = { sent -> sent.flatMap { listOf(it.text, it.time) } },
    restore = { saved -> saved.chunked(2).map { (text, time) -> MomEntry(EntryKind.Out, text, time) }.toMutableStateList() },
)

/** Day label: 13 / 16, 300, +0.4 (Muted). */
private val DayStyle = vibeTextStyle(13.sp, FontWeight.Light, 16.sp, 0.4.sp)

/** Time beside a call: 13 / 20, 300, tabular (Muted). */
private val CallTimeStyle = vibeTextStyle(13.sp, FontWeight.Light, 20.sp, tabularNumbers = true)

/** Message text: 16 / 22, 300. */
private val BubbleStyle = vibeTextStyle(16.sp, FontWeight.Light, 22.sp)

/** Time under a message: 12 / 16, 300, tabular (Muted). */
private val BubbleTimeStyle = vibeTextStyle(12.sp, FontWeight.Light, 16.sp, tabularNumbers = true)

/** Composer placeholder: the mockup's `::placeholder { opacity: .6 }`. */
private const val ComposerPlaceholderAlpha = VibeAlpha.Faint

private val BubbleMaxWidth = 272.dp
private val IncomingShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp)
private val OutgoingShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)

/** "9:41 AM", as the script stamps a sent message. */
private fun nowStamp(): String {
    val now = LocalTime.now()
    val hour = now.hour % 12
    return "${if (hour == 0) 12 else hour}:${now.minute.toString().padStart(2, '0')} " +
        if (now.hour < 12) "AM" else "PM"
}

/** Mom: messages and calls with one person, composer at the bottom (mockup Mom). */
@Composable
fun MomScreen(nav: Navigator) {
    val draft = rememberTextFieldState()
    val sent = rememberSaveable(saver = SentSaver) { mutableStateListOf() }
    // Opens at the newest entry: a scroll past the end is clamped to the end on first layout.
    val scroll = remember { ScrollState(Int.MAX_VALUE) }
    // After sending, keep the newest message in view (once the new bubble has been laid out).
    LaunchedEffect(sent.size) {
        withFrameNanos { }
        scroll.scrollTo(scroll.maxValue)
    }

    fun send() {
        val text = draft.text.toString().trim()
        if (text.isEmpty()) return
        sent += MomEntry(EntryKind.Out, text, nowStamp())
        draft.clearText()
    }

    ListScreen(
        header = { MomHeader(nav) },
        bottomPadding = 132.dp,
        scrollState = scroll,
        overlay = { Composer(draft, onSend = ::send) },
    ) {
        (MomHistory + sent).forEach { MomEntryView(it) }
    }
}

/**
 * The header: Back, the name as a link to the contact details, and Edit. Same layout as
 * ScreenHeader, whose title cannot be a link.
 */
@Composable
private fun MomHeader(nav: Navigator) {
    val d = VibeTheme.dimens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .blackHalo()
            .background(VibeTheme.colors.background)
            .height(d.headerHeight)
            .padding(start = d.pageMargin, end = d.pageMargin, top = d.headerTop, bottom = d.headerBottom),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(VibeIcons.ArrowLeft, "Back", { nav.back(Route.Communication) })
        Box(Modifier.weight(1f)) {
            VibeTextLine(
                text = "Mom",
                style = VibeTheme.type.titleLarge,
                modifier = Modifier
                    .vibeClickable({ nav.go(Route.MomDetails) })
                    .semantics { heading() },
            )
        }
        CircleIconButton(VibeIcons.Pen, "Edit contact details", { nav.go(Route.MomDetails) })
    }
}

@Composable
private fun MomEntryView(entry: MomEntry) {
    when (entry.kind) {
        EntryKind.Day -> DayLabel(entry.text)
        EntryKind.Call -> CallLine(entry)
        EntryKind.In -> IncomingMessage(entry)
        EntryKind.Out -> OutgoingMessage(entry)
    }
}

/** "Today": centred, 24 above, 12 below. */
@Composable
private fun DayLabel(text: String) {
    VibeText(
        text = text,
        style = DayStyle,
        alpha = VibeAlpha.Muted,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp, bottom = 12.dp),
    )
}

/** A call: 32 phone ring, what happened, when. 44 tall, 8 above and below, centred. */
@Composable
private fun CallLine(entry: MomEntry) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .height(44.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(VibeIcons.Phone, size = 32.dp, iconSize = 14.dp)
        VibeText(entry.text, VibeTheme.type.bodySmall)
        VibeText(entry.time, CallTimeStyle, alpha = VibeAlpha.Muted)
    }
}

/** Mom's message: outlined bubble on the left, time (and the orange "new" dot) under it. */
@Composable
private fun IncomingMessage(entry: MomEntry) {
    val outline = VibeTheme.dimens.outline
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        VibeText(
            text = entry.text,
            style = BubbleStyle,
            modifier = Modifier
                .widthIn(max = BubbleMaxWidth)
                .vibeOutline(IncomingShape)
                // 12 / 16 padding inside the 1.5 border (border-box).
                .padding(horizontal = 16.dp + outline, vertical = 12.dp + outline),
        )
        Row(
            modifier = Modifier
                .padding(start = 6.dp)
                .clearAndSetSemantics {
                    contentDescription = if (entry.isNew) "${entry.time}, new" else entry.time
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeText(entry.time, BubbleTimeStyle, alpha = VibeAlpha.Muted)
            if (entry.isNew) AccentDot()
        }
    }
}

/** My message: filled cream bubble on the right, time under it. */
@Composable
private fun OutgoingMessage(entry: MomEntry) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.End,
    ) {
        VibeText(
            text = entry.text,
            style = BubbleStyle,
            color = VibeTheme.colors.onContent,
            modifier = Modifier
                .widthIn(max = BubbleMaxWidth)
                .background(VibeTheme.colors.content, OutgoingShape)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
        VibeText(entry.time, BubbleTimeStyle, alpha = VibeAlpha.Muted, modifier = Modifier.padding(end = 6.dp))
    }
}

/**
 * Bottom bar: the message field (outlined 60 pill, cream Send button inside) and Call (60),
 * 12 apart, on black with the halo, 48 above the bottom.
 */
@Composable
private fun BoxScope.Composer(draft: TextFieldState, onSend: () -> Unit) {
    val colors = VibeTheme.colors
    val outline = VibeTheme.dimens.outline
    val shape = RoundedCornerShape(30.dp)
    BottomFloating(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .blackHalo(shape)
                .background(colors.background, shape),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(60.dp)
                    .vibeOutline(shape)
                    // padding 0 4.5 0 22 inside the 1.5 border (border-box).
                    .padding(start = 22.dp + outline, end = 4.5.dp + outline),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeTextField(
                    state = draft,
                    placeholder = "Message",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    placeholderAlpha = ComposerPlaceholderAlpha,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    onKeyboardAction = { onSend() },
                    contentDescription = "Message Mom",
                )
                CircleIconButton(VibeIcons.ArrowUp, "Send", onSend, filled = true, iconSize = 20.dp)
            }
            CircleIconButton(VibeIcons.Phone, "Call Mom", onClick = {}, size = 60.dp, iconSize = 22.dp)
        }
    }
}

@VibeScreenPreview
@Composable
private fun MomPreview() = PreviewFrame { MomScreen(PreviewNavigator) }
