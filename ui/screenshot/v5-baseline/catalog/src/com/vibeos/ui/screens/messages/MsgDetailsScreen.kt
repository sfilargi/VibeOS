package com.vibeos.ui.screens.messages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private class ContactAction(val icon: ImageVector, val label: String, val route: Route)

private val ContactActions = listOf(
    ContactAction(VibeIcons.Phone, "Call", Route.PhoneInCall),
    ContactAction(VibeIcons.Video, "Video", Route.PhoneVideoCall),
    ContactAction(VibeIcons.Info, "Contact", Route.PhoneContactDetails),
)

private val NameStyle = vibeTextStyle(32.sp, FontWeight.ExtraLight)
private val NumberStyle = vibeTextStyle(15.sp, FontWeight.Light)

/** Messages › conversation details for Mom (mockup MsgDetails). */
@Composable
fun MsgDetailsScreen(nav: Navigator) {
    var notifications by rememberSaveable { mutableStateOf(true) }
    var pinned by rememberSaveable { mutableStateOf(false) }

    ListScreen(
        header = { ScreenHeader(title = "Details", nav = HeaderNav.back({ nav.back(Route.MsgConversation) })) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            InitialBadge("M", size = 96.dp)
            VibeText("Mom", NameStyle, Modifier.semantics { heading() })
            VibeText("Mobile · +1 555 0142", NumberStyle, alpha = VibeAlpha.Muted)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                // content-box: 20 padding, then the 1 px hairline under it.
                .padding(bottom = 20.dp + VibeTheme.dimens.divider),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
        ) {
            ContactActions.forEach { action ->
                CircleAction(
                    icon = action.icon,
                    label = action.label,
                    onClick = { nav.go(action.route) },
                    circleSize = 56.dp,
                    iconSize = 22.dp,
                    modifier = Modifier.width(72.dp),
                )
            }
        }

        SectionLabel("Conversation", top = 20.dp)
        SwitchRow(
            title = "Notifications",
            subtitle = "Sound, pop on screen",
            checked = notifications,
            onCheckedChange = { notifications = it },
            leading = { IconBadge(VibeIcons.Bell) },
        )
        ListRow(title = "Sound", subtitle = "Chime", leading = { IconBadge(VibeIcons.Bell) }, onClick = {})
        SwitchRow(
            title = "Pin conversation",
            subtitle = "Keep at the top of the list",
            checked = pinned,
            onCheckedChange = { pinned = it },
            leading = { IconBadge(VibeIcons.Tag) },
        )
        ListRow(title = "Photos and videos", subtitle = "None yet", leading = { IconBadge(VibeIcons.Image) }, onClick = {})
        ListRow(title = "Archive", leading = { IconBadge(VibeIcons.Archive) }, onClick = {})
        ListRow(title = "Block and report spam", leading = { IconBadge(VibeIcons.Ban) }, onClick = {})
        ListRow(title = "Delete conversation", leading = { IconBadge(VibeIcons.Trash) }, onClick = {})
    }
}

@VibeScreenPreview
@Composable
private fun MsgDetailsPreview() = PreviewFrame { MsgDetailsScreen(PreviewNavigator) }
