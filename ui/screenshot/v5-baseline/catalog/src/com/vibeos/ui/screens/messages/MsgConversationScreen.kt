package com.vibeos.ui.screens.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HaloSize
import com.vibeos.ui.components.KeyboardLanguage
import com.vibeos.ui.components.KeyboardMode
import com.vibeos.ui.components.KeyboardState
import com.vibeos.ui.components.TextWithCaret
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeKeyboard
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.rememberKeyboardState
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.time.LocalTime

private val ComposerShape = RoundedCornerShape(24.dp)
private val ComposerTextStyle = vibeTextStyle(16.sp, FontWeight.Light, 22.sp)

/** Sent bubbles survive configuration changes as a flat [text, time, text, time, …] list. */
private val SentSaver = listSaver<SnapshotStateList<ThreadItem.Out>, String>(
    save = { sent -> sent.flatMap { listOf(it.text, it.time) } },
    restore = { flat -> flat.chunked(2) { ThreadItem.Out(it[0], it[1]) }.toMutableStateList() },
)

/** "9:02 AM": the mockup's 12-hour clock without a leading zero on the hour. */
private fun clockLabel(now: LocalTime): String {
    val hour = (now.hour % 12).let { if (it == 0) 12 else it }
    val minute = now.minute.toString().padStart(2, '0')
    return "$hour:$minute ${if (now.hour < 12) "AM" else "PM"}"
}

/** Messages › conversation with Mom, typing a reply (mockup MsgConversation). */
@Composable
fun MsgConversationScreen(nav: Navigator) {
    val colors = VibeTheme.colors
    val outline = VibeTheme.dimens.outline
    val kb = rememberKeyboardState("Yes! I’ll bring the", KeyboardLanguage.English, KeyboardMode.Letters)
    val sent = rememberSaveable(saver = SentSaver) { mutableStateListOf<ThreadItem.Out>() }
    val scroll = rememberScrollState()

    // The script's kbEnter(): send the trimmed text as a new bubble, clear, shift on for the next one.
    val send: () -> Unit = {
        val text = kb.text.trim()
        if (text.isNotEmpty()) {
            sent.add(ThreadItem.Out(text, clockLabel(LocalTime.now())))
            kb.text = ""
            kb.shiftNext()
        }
    }
    // Opens at the newest message and returns there after each send.
    LaunchedEffect(sent.size) { scroll.scrollTo(0) }

    val has = kb.text.trim().isNotEmpty()

    VibeScreen {
        ThreadColumn(items = MomThread + sent, bottomPadding = 400.dp, scrollState = scroll, startAtEnd = true)
        MomConversationHeader(nav)

        // Composer: 16 from the sides, 12 above the keyboard.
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
            CircleIconButton(VibeIcons.Plus, "Attach", { nav.go(Route.MsgAttach) })
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .vibeOutline(ComposerShape)
                    .padding(start = 18.dp + outline, end = 12.dp + outline, top = 12.dp + outline, bottom = 12.dp + outline),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Nothing but spaces typed: the placeholder shows, followed by the (invisible) spaces.
                TextWithCaret(
                    text = if (has) kb.text else "Text message" + kb.text,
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
                CircleIconButton(VibeIcons.Send, "Send", send, filled = true)
            } else {
                CircleIconButton(VibeIcons.Mic, "Record voice message", {})
            }
        }

        VibeKeyboard(kb, Modifier.align(Alignment.BottomCenter), enterLabel = "Send", onEnter = send)
    }
}

@VibeScreenPreview
@Composable
private fun MsgConversationPreview() = PreviewFrame { MsgConversationScreen(PreviewNavigator) }
