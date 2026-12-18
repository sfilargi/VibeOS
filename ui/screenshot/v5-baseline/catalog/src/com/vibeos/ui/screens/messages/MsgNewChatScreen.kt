package com.vibeos.ui.screens.messages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private val TopContacts = listOf("Mom", "Maya", "Jonas", "Priya")
private val AllContacts = listOf("Alex", "Ben", "Leo", "Nina", "Omar", "Rosa", "Sam", "Tom")

private val ToFieldShape = RoundedCornerShape(28.dp)
private val ToLabelStyle = vibeTextStyle(16.sp, FontWeight.Light)

/** Messages › new conversation: pick who to write to (mockup MsgNewChat). */
@Composable
fun MsgNewChatScreen(nav: Navigator) {
    val to = rememberTextFieldState()
    val outline = VibeTheme.dimens.outline

    ListScreen(
        header = {
            ScreenHeader(
                title = "New conversation",
                nav = HeaderNav.close({ nav.back(Route.MsgList) }, label = "Cancel"),
            )
        },
    ) {
        Row(
            modifier = Modifier
                .padding(bottom = 8.dp)
                .fillMaxWidth()
                .height(56.dp)
                .vibeOutline(ToFieldShape)
                .padding(horizontal = 20.dp + outline),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeTextLine("To", ToLabelStyle, alpha = VibeAlpha.Muted)
            InlineInput(
                state = to,
                placeholder = "Name, phone number or email",
                label = "To",
                modifier = Modifier.weight(1f),
            )
        }
        ListRow(title = "Create group", leading = { IconBadge(VibeIcons.Users) }, onClick = {})

        SectionLabel("Top contacts", top = 20.dp)
        TopContacts.forEach { name ->
            ContactRow(name, onClick = { if (name == "Mom") nav.go(Route.MsgConversation) })
        }

        SectionLabel("All contacts", top = 24.dp)
        AllContacts.forEach { name -> ContactRow(name, onClick = {}) }
    }
}

/** 72 contact row: initial, name, "Mobile". */
@Composable
private fun ContactRow(name: String, onClick: () -> Unit) {
    ListRow(
        title = name,
        subtitle = "Mobile",
        height = 72.dp,
        leading = { InitialBadge(name.take(1)) },
        onClick = onClick,
    )
}

@VibeScreenPreview
@Composable
private fun MsgNewChatPreview() = PreviewFrame { MsgNewChatScreen(PreviewNavigator) }
