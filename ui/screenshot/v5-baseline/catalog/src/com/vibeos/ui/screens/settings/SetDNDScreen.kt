package com.vibeos.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

/** Settings › Sound › Do Not Disturb (mockup SetDND). */
@Composable
fun SetDNDScreen(nav: Navigator) {
    var dnd by rememberSaveable { mutableStateOf(false) }

    ListScreen(
        header = {
            ScreenHeader(
                title = "Do Not Disturb",
                nav = HeaderNav.back({ nav.back(Route.SetSound) }),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SwitchRow(
            title = "Do Not Disturb",
            subtitle = "Silence calls and notifications",
            checked = dnd,
            onCheckedChange = { dnd = it },
            leading = { IconBadge(VibeIcons.Moon) },
        )

        SectionLabel("What can interrupt")
        ListRow(
            title = "People",
            subtitle = "Starred contacts and repeat callers can call",
            leading = { IconBadge(VibeIcons.Users) },
            onClick = {},
        )
        ListRow(
            title = "Apps",
            subtitle = "Clock and Calendar can interrupt",
            leading = { IconBadge(VibeIcons.Grid) },
            onClick = {},
        )
        ListRow(
            title = "Alarms and other interruptions",
            subtitle = "Alarms, media",
            leading = { IconBadge(VibeIcons.AlarmClock) },
            onClick = {},
        )

        SectionLabel("General")
        ListRow(
            title = "Schedules",
            subtitle = "Sleeping · 10:30 PM – 6:30 AM",
            leading = { IconBadge(VibeIcons.Clock) },
            onClick = {},
        )
        SettingsBValueRow(title = "Duration for quick settings", value = "Until you turn off")
        ListRow(
            title = "Display options for hidden notifications",
            subtitle = "No sound from notifications",
            leading = { IconBadge(VibeIcons.Eye) },
            onClick = {},
        )
    }
}

@VibeScreenPreview
@Composable
private fun SetDNDPreview() = PreviewFrame { SetDNDScreen(PreviewNavigator) }
