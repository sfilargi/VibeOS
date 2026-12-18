package com.vibeos.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.vibeTextStyle

private const val Body = "Hi all,\n\n" +
    "For today’s review at 3:30 we’ll walk through the lock screen, the home screen and the Phone flows. " +
    "Please bring notes on the action sliders — especially the emergency slider on the PIN screen.\n\n" +
    "The prototype link is in the calendar invite.\n\n" +
    "Thanks,\nStudio"

/** Mail › one message (mockup MailRead). */
@Composable
fun MailReadScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(title = "", nav = HeaderNav.back({ nav.back(Route.MailInbox) })) {
                CircleIconButton(VibeIcons.Archive, "Archive", onClick = {})
                CircleIconButton(VibeIcons.Trash, "Delete", onClick = {})
                CircleIconButton(VibeIcons.MoreVertical, "More options", onClick = {})
            }
        },
    ) {
        VibeText(
            text = "Design review agenda",
            style = vibeTextStyle(30.sp, FontWeight.ExtraLight, 36.sp),
            modifier = Modifier
                .padding(bottom = 16.dp)
                .semantics { heading() },
        )
        ListRow(
            title = "Studio",
            subtitle = "to you, Priya, Jonas, Ben · 11:04 AM",
            leading = { InitialBadge("S") },
            trailing = { CircleIconButton(VibeIcons.Star, "Star", onClick = {}, size = 44.dp, iconSize = 18.dp) },
        )
        VibeText(
            text = Body,
            style = vibeTextStyle(17.sp, FontWeight.Light, 1.55.em),
            modifier = Modifier.padding(vertical = 20.dp),
        )
        Attachment("review-notes.pdf · 240 KB")
        Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Reply", onClick = { nav.go(Route.MailCompose) }, filled = true)
            PillButton("Reply all", onClick = { nav.go(Route.MailCompose) })
            PillButton("Forward", onClick = { nav.go(Route.MailCompose) })
        }
    }
}

/** Outlined 64-tall attachment line: file icon, name and size, download glyph. */
@Composable
private fun Attachment(name: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .vibeOutline(RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.File, 20.dp)
        VibeText(name, vibeTextStyle(15.sp), Modifier.weight(1f))
        VibeIcon(VibeIcons.Download, 20.dp)
    }
}

@VibeScreenPreview
@Composable
private fun MailReadPreview() = PreviewFrame { MailReadScreen(PreviewNavigator) }
