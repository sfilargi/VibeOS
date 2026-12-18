package com.vibeos.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Mail › Compose (mockup MailCompose). */
@Composable
fun MailComposeScreen(nav: Navigator) {
    val from = rememberTextFieldState("you@example.com")
    val to = rememberTextFieldState("mom@example.com")
    val subject = rememberTextFieldState()
    val body = rememberTextFieldState()

    ListScreen(
        header = {
            ScreenHeader(
                title = "Compose",
                nav = HeaderNav.close({ nav.back(Route.MailInbox) }, label = "Discard"),
            ) {
                CircleIconButton(VibeIcons.Archive, "Attach file", onClick = {})
                CircleIconButton(VibeIcons.Send, "Send", onClick = { nav.back(Route.MailInbox) }, filled = true)
            }
        },
    ) {
        ComposeField("From", from, placeholder = "")
        ComposeField("To", to, placeholder = "Recipients")
        ComposeField("Subject", subject, placeholder = "Subject")
        // flex: 1 0 320px — at least 320 tall, 12 below the fields.
        VibeTextField(
            state = body,
            placeholder = "Compose email",
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .heightIn(min = 320.dp),
            style = vibeTextStyle(17.sp, FontWeight.Light, 1.5.em),
            singleLine = false,
            contentDescription = "Message",
        )
    }
}

/**
 * One header field: 64-wide label, the input (40 tall, 17 sp), hairline under it.
 * The row has no border-box sizing in the mockup: 60 of content plus the 1 dp line.
 */
@Composable
private fun ComposeField(label: String, state: TextFieldState, placeholder: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp + VibeTheme.dimens.divider)
            .bottomDivider()
            .padding(bottom = VibeTheme.dimens.divider),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeText(label, vibeTextStyle(15.sp), Modifier.width(64.dp), alpha = VibeAlpha.Muted)
        VibeTextField(
            state = state,
            placeholder = placeholder,
            modifier = Modifier
                .weight(1f)
                .height(40.dp),
            style = vibeTextStyle(17.sp),
            contentDescription = label,
        )
    }
}

@VibeScreenPreview
@Composable
private fun MailComposePreview() = PreviewFrame { MailComposeScreen(PreviewNavigator) }
