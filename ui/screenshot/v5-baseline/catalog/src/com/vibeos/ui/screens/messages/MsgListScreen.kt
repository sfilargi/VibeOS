package com.vibeos.ui.screens.messages

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingPillButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

private val Conversations = listOf(
    Conversation("Maya", "2:08 PM", "Did you get my voicemail? It’s about Saturday", unread = true),
    Conversation("Jonas", "1:48 PM", "Sounds good, see you then", unread = true),
    Conversation("Mom", "9:02 AM", "Bring the blue dish if you can", unread = true, route = Route.MsgConversation),
    Conversation("Priya", "Yesterday", "You: Lunch was great, thanks!"),
    Conversation("Leo", "Yesterday", "Call you back in a bit"),
    Conversation("Sam", "Tue", "Photo"),
    Conversation("Ben", "Mon", "You: Sent the files"),
    Conversation("Nina", "Dec 14", "Happy birthday!! 🎉"),
    Conversation("Alex", "Dec 12", "You: See you at 4"),
    Conversation("Omar", "Dec 9", "Thanks again"),
)

/** Messages › conversation list (mockup MsgList). */
@Composable
fun MsgListScreen(nav: Navigator) {
    val d = VibeTheme.dimens
    ListScreen(
        header = {
            ScreenHeader(title = "Messages", nav = HeaderNav.home { nav.back(Route.Home) }) {
                CircleIconButton(VibeIcons.Search, "Search messages", { nav.go(Route.MsgSearch) })
                CircleIconButton(VibeIcons.MoreVertical, "Messages settings", { nav.go(Route.MsgSettings) })
            }
        },
        bottomPadding = 140.dp,
        overlay = {
            FloatingPillButton(
                icon = VibeIcons.Message,
                text = "Start chat",
                onClick = { nav.go(Route.MsgNewChat) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = d.pageMargin, bottom = d.floatingBottom),
            )
        },
    ) {
        Conversations.forEach { c ->
            ConversationRow(c, onClick = { c.route?.let(nav::go) })
        }
        ListRow(
            title = "Archived",
            subtitle = "3 conversations",
            leading = { IconBadge(VibeIcons.Archive) },
            onClick = { nav.go(Route.MsgArchived) },
        )
    }
}

@VibeScreenPreview
@Composable
private fun MsgListPreview() = PreviewFrame { MsgListScreen(PreviewNavigator) }
