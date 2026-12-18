package com.vibeos.ui.screens.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private data class CallDetailsAction(val icon: ImageVector, val label: String, val route: Route? = null)

private val CallDetailsActions = listOf(
    CallDetailsAction(VibeIcons.Phone, "Call", Route.PhoneInCall),
    CallDetailsAction(VibeIcons.Message, "Message"),
    CallDetailsAction(VibeIcons.Video, "Video", Route.PhoneVideoCall),
    CallDetailsAction(VibeIcons.UserPlus, "Contact"),
)

private data class CallDetailsHistory(val icon: ImageVector, val title: String, val detail: String, val new: Boolean = false)

private val CallDetailsHistoryList = listOf(
    CallDetailsHistory(VibeIcons.PhoneMissed, "Missed call", "Today · 2:05 PM", new = true),
    CallDetailsHistory(VibeIcons.PhoneOutgoing, "Outgoing", "Monday · 4:12 PM · 6 min"),
    CallDetailsHistory(VibeIcons.PhoneIncoming, "Incoming", "Dec 9 · 7:30 PM · 14 min"),
    CallDetailsHistory(VibeIcons.PhoneOutgoing, "Outgoing", "Dec 2 · 12:02 PM · 1 min"),
)

private data class CallDetailsNumberAction(val icon: ImageVector, val title: String)

private val CallDetailsNumberActions = listOf(
    CallDetailsNumberAction(VibeIcons.Copy, "Copy number"),
    CallDetailsNumberAction(VibeIcons.Pen, "Edit number before call"),
    CallDetailsNumberAction(VibeIcons.Ban, "Block or report spam"),
    CallDetailsNumberAction(VibeIcons.Trash, "Delete call history"),
)

/** Phone › Call details for one caller: actions, call history, number actions (mockup PhoneCallDetails). */
@Composable
fun PhoneCallDetailsScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Call details",
                nav = HeaderNav.back({ nav.back(Route.PhoneRecents) }),
            ) {
                CircleIconButton(VibeIcons.MoreVertical, "More options", onClick = {})
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            InitialBadge("M", size = 96.dp)
            VibeText("Maya", vibeTextStyle(32.sp, FontWeight.ExtraLight, 40.sp))
            VibeText("Mobile · +1 555 0156", vibeTextStyle(15.sp), alpha = VibeAlpha.Muted)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(bottom = 16.dp + VibeTheme.dimens.divider),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
        ) {
            CallDetailsActions.forEach { action ->
                PhoneFormActionItem(action.icon, action.label) { action.route?.let { nav.go(it) } }
            }
        }

        SectionLabel("History", top = 20.dp)
        CallDetailsHistoryList.forEach { entry ->
            ListRow(height = 64.dp, leading = { PhoneFormIconSlot(entry.icon) }) {
                Row(
                    modifier = if (entry.new) {
                        Modifier.clearAndSetSemantics { contentDescription = "${entry.title}, new" }
                    } else {
                        Modifier
                    },
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RowTitle(entry.title, Modifier.weight(1f, fill = false))
                    if (entry.new) AccentDot()
                }
                RowSubtitle(entry.detail)
            }
        }

        SectionLabel("Number")
        CallDetailsNumberActions.forEach { action ->
            ListRow(
                title = action.title,
                leading = { IconBadge(action.icon) },
                onClick = {},
            )
        }
    }
}

@VibeScreenPreview
@Composable
private fun PhoneCallDetailsPreview() = PreviewFrame { PhoneCallDetailsScreen(PreviewNavigator) }
