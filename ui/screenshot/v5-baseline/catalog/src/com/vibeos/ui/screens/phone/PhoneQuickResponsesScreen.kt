package com.vibeos.ui.screens.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private val QuickResponsesInitial = listOf(
    "Can’t talk now. What’s up?",
    "I’ll call you right back.",
    "I’ll call you later.",
    "Can’t talk now. Call me later?",
)

/** Phone › Call settings › Quick responses: tap a reply to edit it in place (mockup PhoneQuickResponses). */
@Composable
fun PhoneQuickResponsesScreen(nav: Navigator) {
    // One state per response (the list never changes size, so each keeps its place).
    val texts = QuickResponsesInitial.map { rememberTextFieldState(it) }
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    val focusManager = LocalFocusManager.current
    val text = vibeTextStyle(19.sp, lineHeight = 26.sp)
    val divider = VibeTheme.dimens.divider

    ListScreen(
        header = {
            ScreenHeader(title = "Quick responses", nav = HeaderNav.back({ nav.back(Route.PhoneSettings) }))
        },
    ) {
        VibeText(
            text = "Send one of these as a text when you decline a call. Tap a response to change it.",
            style = vibeTextStyle(15.sp, lineHeight = 22.sp),
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
        )
        texts.forEachIndexed { i, state ->
            // min-height 72 content + the 1 dp line under it (CSS content-box).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .bottomDivider()
                    .padding(bottom = divider)
                    .heightIn(min = 72.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (editing == i) {
                    PhoneFormInput(
                        state = state,
                        label = "Quick response",
                        height = 36.dp,
                        imeAction = ImeAction.Done,
                        onImeAction = { focusManager.clearFocus() },
                        onEscape = { focusManager.clearFocus() },
                        // Only if no other response was opened meanwhile (HTML: blur, then the click).
                        onFocusLost = { if (editing == i) editing = -1 },
                        accent = true,
                        autoFocus = true,
                    )
                } else {
                    val t = state.text.toString()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp)
                            .vibeClickable(onClick = { editing = i }, label = "Edit response: $t"),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VibeIcon(
                            VibeIcons.MessageText,
                            18.dp,
                            tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted),
                        )
                        VibeText(t, text, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun PhoneQuickResponsesPreview() = PreviewFrame { PhoneQuickResponsesScreen(PreviewNavigator) }
