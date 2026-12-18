package com.vibeos.ui.screens.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Which way a call went: the word in the detail line and its small icon. */
private enum class CallKind(val word: String) {
    Missed("Missed"),
    Outgoing("Outgoing"),
    Incoming("Incoming");

    val icon: ImageVector
        get() = when (this) {
            Missed -> VibeIcons.PhoneMissed
            Outgoing -> VibeIcons.PhoneOutgoing
            Incoming -> VibeIcons.PhoneIncoming
        }
}

private data class RecentCall(
    val name: String,
    val kind: CallKind,
    val time: String,
    val duration: String = "",
    val isNew: Boolean = false,
    val opens: Route? = null,
)

private val RecentDays = listOf(
    "Today" to listOf(
        RecentCall("Maya", CallKind.Missed, "2:05 PM", isNew = true, opens = Route.PhoneCallDetails),
        RecentCall("Priya", CallKind.Outgoing, "11:20 AM", "3 min"),
        RecentCall("Mom", CallKind.Incoming, "8:10 AM", "4 min"),
    ),
    "Yesterday" to listOf(
        RecentCall("Mom (2)", CallKind.Outgoing, "6:40 PM", "12 min"),
        RecentCall("Leo", CallKind.Missed, "5:30 PM", isNew = true),
        RecentCall("Sam", CallKind.Incoming, "1:15 PM", "8 min"),
    ),
    "Monday" to listOf(
        RecentCall("Alex", CallKind.Outgoing, "4:02 PM", "2 min"),
        RecentCall("Mom", CallKind.Outgoing, "12:10 PM", "18 min"),
    ),
    "Sunday" to listOf(
        RecentCall("Omar", CallKind.Missed, "7:20 PM"),
        RecentCall("Jonas", CallKind.Incoming, "10:45 AM", "21 min"),
    ),
    "Earlier" to listOf(
        RecentCall("Rosa", CallKind.Outgoing, "Dec 12", "5 min"),
        RecentCall("Ben", CallKind.Incoming, "Dec 11", "1 min"),
        RecentCall("+1 555 0109", CallKind.Missed, "Dec 10"),
    ),
)

/** The filter chips: label and whether it shows only missed calls. */
private val Filters = listOf("All" to false, "Missed" to true)

/** "Mom (2)" → "Mom": the repeat count is not part of the name. */
private val RepeatCount = Regex(""" \(\d+\)$""")

/** Phone › Recents (mockup PhoneRecents). */
@Composable
fun PhoneRecentsScreen(nav: Navigator) {
    var missedOnly by rememberSaveable { mutableStateOf(false) }

    PhoneTabsScreen(nav, Route.PhoneRecents) {
        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Filters.forEach { (label, missed) ->
                val on = missedOnly == missed
                PillButton(
                    text = label,
                    onClick = { missedOnly = missed },
                    modifier = Modifier.semantics { selected = on },
                    filled = on,
                    bordered = true,
                    height = 40.dp,
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    textStyle = vibeTextStyle(15.sp, FontWeight.Light),
                )
            }
        }
        RecentDays.forEach { (day, calls) ->
            val shown = calls.filter { !missedOnly || it.kind == CallKind.Missed }
            if (shown.isNotEmpty()) {
                SectionLabel(day, top = 20.dp, bottom = 4.dp)
                shown.forEach { RecentRow(it, nav) }
            }
        }
    }
}

@Composable
private fun RecentRow(call: RecentCall, nav: Navigator) {
    val detail = listOf(call.kind.word, call.time, call.duration).filter { it.isNotEmpty() }.joinToString(" · ")
    val label = call.name + ", " + detail + if (call.isNew) ", new" else ""
    ListRow(
        modifier = if (call.opens != null) Modifier.semantics { contentDescription = label } else Modifier,
        height = 72.dp,
        onClick = call.opens?.let { r -> { nav.go(r) } },
        leading = { InitialBadge(phoneTabsInitial(call.name)) },
        trailing = {
            CircleIconButton(
                icon = VibeIcons.Phone,
                contentDescription = "Call " + call.name.replace(RepeatCount, ""),
                onClick = { nav.go(Route.PhoneInCall) },
                size = 44.dp,
                iconSize = 18.dp,
            )
        },
    ) {
        PhoneTabsTitleWithDot(call.name, call.isNew)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            VibeIcon(call.kind.icon, 14.dp, tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted))
            VibeTextLine(detail, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
        }
    }
}

@VibeScreenPreview
@Composable
private fun PhoneRecentsPreview() = PreviewFrame { PhoneRecentsScreen(PreviewNavigator) }
