package com.vibeos.ui.screens.messages

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private val InitiallyBlocked = listOf("+1 555 0109", "+1 555 0111")

private val NumberStyle = vibeTextStyle(19.sp, FontWeight.Light)
private val UnblockStyle = vibeTextStyle(14.sp, FontWeight.Light)
private val EmptyStyle = vibeTextStyle(15.sp, FontWeight.Light, 1.45.em)

/** Messages › settings › spam and blocked numbers (mockup MsgBlocked). */
@Composable
fun MsgBlockedScreen(nav: Navigator) {
    var spam by rememberSaveable { mutableStateOf(true) }
    var blocked by rememberSaveable { mutableStateOf(InitiallyBlocked) }
    val d = VibeTheme.dimens

    ListScreen(
        header = { ScreenHeader(title = "Spam and blocked", nav = HeaderNav.back({ nav.back(Route.MsgSettings) })) },
    ) {
        SwitchRow(
            title = "Spam protection",
            subtitle = "Warn about suspected spam messages",
            checked = spam,
            onCheckedChange = { spam = it },
            leading = { IconBadge(VibeIcons.Shield) },
        )
        ListRow(
            title = "Spam and blocked conversations",
            subtitle = "4 conversations",
            leading = { IconBadge(VibeIcons.Archive) },
            onClick = {},
        )

        SectionLabel("Blocked numbers", top = 24.dp)
        blocked.forEachIndexed { i, number ->
            // height: 72px without border-box: the 1 px hairline comes on top.
            ListRow(
                height = 72.dp + d.divider,
                leading = { IconBadge(VibeIcons.Ban) },
                trailing = {
                    PillButton(
                        text = "Unblock",
                        onClick = { blocked = blocked.filterIndexed { j, _ -> j != i } },
                        height = 40.dp,
                        contentPadding = PaddingValues(horizontal = 16.dp + d.outline),
                        textStyle = UnblockStyle,
                        contentDescription = "Unblock $number",
                    )
                },
            ) {
                VibeTextLine(number, NumberStyle)
            }
        }
        if (blocked.isEmpty()) {
            VibeText("No blocked numbers", EmptyStyle, Modifier.padding(top = 20.dp), alpha = VibeAlpha.Muted)
        }

        ListRow(title = "Add a number", leading = { IconBadge(VibeIcons.Plus) }, onClick = {})
    }
}

@VibeScreenPreview
@Composable
private fun MsgBlockedPreview() = PreviewFrame { MsgBlockedScreen(PreviewNavigator) }
