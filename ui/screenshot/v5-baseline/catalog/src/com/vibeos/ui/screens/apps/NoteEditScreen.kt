package com.vibeos.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.contentDescription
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
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.TextWithCaret
import com.vibeos.ui.components.VibeKeyboard
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.rememberKeyboardState
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private const val InitialText = "Bring the blue dish.\nTrain at 4:12, back by 9.\nΕυχαριστώ μαμά!"

/** Notes › a note being typed, keyboard up (mockup NoteEdit). */
@Composable
fun NoteEditScreen(nav: Navigator) {
    val keyboard = rememberKeyboardState(text = InitialText)

    VibeScreen {
        // The note fills the page between the header and 16 above the keyboard (bottom: 332).
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 116.dp, start = 24.dp, end = 24.dp, bottom = 332.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VibeText(
                text = "Sunday at Mom’s",
                style = vibeTextStyle(30.sp, FontWeight.ExtraLight),
                modifier = Modifier.semantics { heading() },
            )
            VibeText("Edited just now", VibeTheme.type.meta, alpha = VibeAlpha.Faint)
            TextWithCaret(
                text = keyboard.text,
                style = vibeTextStyle(18.sp, FontWeight.Light, 1.55.em),
                caretHeight = 22.dp,
                caretDrop = 4.dp,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .semantics { contentDescription = "Note" },
            )
        }
        VibeKeyboard(keyboard, Modifier.align(Alignment.BottomCenter))
        ScreenHeader(title = "", nav = HeaderNav.back({ nav.back(Route.NotesList) })) {
            CircleIconButton(VibeIcons.Check, "Add checklist", onClick = {})
            CircleIconButton(VibeIcons.Share, "Share", onClick = {})
            CircleIconButton(VibeIcons.MoreVertical, "More options", onClick = {})
        }
    }
}

@VibeScreenPreview
@Composable
private fun NoteEditPreview() = PreviewFrame { NoteEditScreen(PreviewNavigator) }
