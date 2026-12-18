package com.vibeos.ui.screens.messages

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.vibeTextStyle

private val ArchivedConversations = listOf(
    Conversation("Rosa", "Nov 30", "You: Thanks for the recipe"),
    Conversation("Tom", "Nov 12", "Got it"),
    Conversation("+1 555 0109", "Oct 3", "Your parcel is out for delivery", initial = "#"),
)

private val NoteStyle = vibeTextStyle(15.sp, FontWeight.Light, 1.45.em)

/** Messages › archived conversations (mockup MsgArchived). */
@Composable
fun MsgArchivedScreen(nav: Navigator) {
    ListScreen(
        header = { ScreenHeader(title = "Archived", nav = HeaderNav.back({ nav.back(Route.MsgList) })) },
    ) {
        VibeText(
            text = "Archived conversations move back to your inbox when someone replies.",
            style = NoteStyle,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            alpha = VibeAlpha.Muted,
        )
        ArchivedConversations.forEach { c -> ConversationRow(c, onClick = {}) }
    }
}

@VibeScreenPreview
@Composable
private fun MsgArchivedPreview() = PreviewFrame { MsgArchivedScreen(PreviewNavigator) }
