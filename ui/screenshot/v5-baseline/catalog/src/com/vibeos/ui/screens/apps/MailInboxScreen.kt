package com.vibeos.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingPillButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private val Folders = listOf("Inbox", "Starred", "Sent", "Drafts")

private data class InboxMail(
    val sender: String,
    val time: String,
    val subject: String,
    val preview: String,
    val unread: Boolean = false,
    /** Only this message is wired to the reading screen in the mockup. */
    val opens: Boolean = false,
)

private val Messages = listOf(
    InboxMail("Priya", "1:58 PM", "Lunch photos", "Here are the ones from the café — the light was great.", unread = true),
    InboxMail(
        "Studio", "11:04 AM", "Design review agenda",
        "Lock screen, home, Phone flows. Please bring notes on the sliders.",
        unread = true, opens = true,
    ),
    InboxMail("Ben", "Yesterday", "Files for Monday", "I’ve put the exports in the shared folder."),
    InboxMail("Bank", "Dec 15", "Your December statement is ready", "Sign in to view your statement."),
    InboxMail("Rosa", "Dec 12", "Book club pick", "How about something short for January?"),
    InboxMail("Mom", "Dec 9", "Recipe", "The blue dish one — you asked for it last time!"),
)

/** Mail › Inbox (mockup MailInbox). */
@Composable
fun MailInboxScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(title = "Mail", nav = HeaderNav.home { nav.back(Route.Home) }) {
                CircleIconButton(VibeIcons.Search, "Search mail", onClick = {})
            }
        },
        bottomPadding = 140.dp,
        overlay = {
            FloatingPillButton(
                icon = VibeIcons.Pen,
                text = "Compose",
                onClick = { nav.go(Route.MailCompose) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 48.dp),
            )
        },
    ) {
        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Folders.forEachIndexed { i, folder -> Chip(folder, onClick = null, selected = i == 0) }
        }
        Messages.forEach { mail ->
            MailRow(mail, onClick = if (mail.opens) ({ nav.go(Route.MailRead) }) else ({}))
        }
    }
}

/** 92-tall message row: initial, sender + unread dot + time, subject, first line. */
@Composable
private fun MailRow(mail: InboxMail, onClick: () -> Unit) {
    ListRow(
        height = 92.dp,
        onClick = onClick,
        leading = { InitialBadge(mail.sender.take(1)) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeText(mail.sender, vibeTextStyle(18.sp))
                if (mail.unread) AccentDot(Modifier.semantics { contentDescription = "unread" })
                // margin-left: auto — the time takes the rest of the line, right-aligned.
                VibeTextLine(
                    text = mail.time,
                    style = VibeTheme.type.meta,
                    alpha = VibeAlpha.Muted,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
            VibeTextLine(mail.subject, vibeTextStyle(15.sp))
            VibeTextLine(mail.preview, vibeTextStyle(14.sp), alpha = VibeAlpha.Muted)
        }
    }
}

@VibeScreenPreview
@Composable
private fun MailInboxPreview() = PreviewFrame { MailInboxScreen(PreviewNavigator) }
