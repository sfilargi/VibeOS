package com.vibeos.ui.screens.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private data class DisplayOptionsChoice(val id: String, val label: String, val detail: String? = null)

private data class DisplayOptionsGroup(val title: String, val initial: String, val choices: List<DisplayOptionsChoice>)

private val DisplayOptionsGroups = listOf(
    DisplayOptionsGroup(
        "Sort by", "first",
        listOf(DisplayOptionsChoice("first", "First name"), DisplayOptionsChoice("last", "Last name")),
    ),
    DisplayOptionsGroup(
        "Name format", "first",
        listOf(
            DisplayOptionsChoice("first", "First name first", "Maya Patel"),
            DisplayOptionsChoice("last", "Last name first", "Patel, Maya"),
        ),
    ),
    DisplayOptionsGroup(
        "Theme", "system",
        listOf(
            DisplayOptionsChoice("system", "System default"),
            DisplayOptionsChoice("light", "Light"),
            DisplayOptionsChoice("dark", "Dark"),
        ),
    ),
)

/** Phone › Call settings › Display options: three single-choice groups (mockup PhoneDisplayOptions). */
@Composable
fun PhoneDisplayOptionsScreen(nav: Navigator) {
    // Selected choice id per group, in DisplayOptionsGroups order.
    val selected = rememberPhoneFormStrings(DisplayOptionsGroups.map { it.initial })

    ListScreen(
        header = {
            ScreenHeader(title = "Display options", nav = HeaderNav.back({ nav.back(Route.PhoneSettings) }))
        },
    ) {
        DisplayOptionsGroups.forEachIndexed { g, group ->
            SectionLabel(group.title, top = 24.dp)
            Column(Modifier.fillMaxWidth().selectableGroup()) {
                group.choices.forEach { choice ->
                    val on = selected[g] == choice.id
                    ListRow(
                        modifier = Modifier.selectable(selected = on, role = Role.RadioButton, onClick = { selected[g] = choice.id }),
                        height = 64.dp,
                        spacing = 16.dp,
                        leading = { RadioMark(on) },
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            VibeText(choice.label, VibeTheme.type.body)
                            choice.detail?.let { VibeText(it, vibeTextStyle(14.sp), alpha = VibeAlpha.Muted) }
                        }
                    }
                }
            }
        }
    }
}

/** 26 outlined circle; the chosen one holds the 10 orange dot. */
@Composable
private fun RadioMark(on: Boolean) {
    Box(Modifier.size(26.dp).vibeOutline(CircleShape), contentAlignment = Alignment.Center) {
        if (on) AccentDot(size = 10.dp)
    }
}

@VibeScreenPreview
@Composable
private fun PhoneDisplayOptionsPreview() = PreviewFrame { PhoneDisplayOptionsScreen(PreviewNavigator) }
