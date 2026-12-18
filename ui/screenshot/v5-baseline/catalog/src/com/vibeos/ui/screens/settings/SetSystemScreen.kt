package com.vibeos.ui.screens.settings

import androidx.compose.runtime.Composable
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

/** Settings › System (mockup SetSystem). */
@Composable
fun SetSystemScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "System",
                nav = HeaderNav.back({ nav.back(Route.SetMain) }),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        ListRow(
            title = "Languages",
            subtitle = "English, Ελληνικά",
            leading = { IconBadge(VibeIcons.Languages) },
            onClick = { nav.go(Route.SetLanguages) },
        )
        ListRow(
            title = "Keyboard",
            subtitle = "English, Greek",
            leading = { IconBadge(VibeIcons.Type) },
            onClick = { nav.go(Route.SetKeyboard) },
        )
        ListRow(
            title = "Gestures",
            subtitle = "Quick tap, flip to silence, one-handed mode",
            leading = { IconBadge(VibeIcons.Pointer) },
            onClick = { nav.go(Route.SetGestures) },
        )
        ListRow(
            title = "Date and time",
            subtitle = "GMT−08:00 Pacific Standard Time",
            leading = { IconBadge(VibeIcons.Clock) },
            onClick = { nav.go(Route.SetDateTime) },
        )
        ListRow(title = "Backup", subtitle = "On", leading = { IconBadge(VibeIcons.Refresh) }, onClick = {})
        ListRow(title = "Multiple users", subtitle = "Signed in as you", leading = { IconBadge(VibeIcons.Users) }, onClick = {})
        ListRow(title = "System update", subtitle = "Up to date", leading = { IconBadge(VibeIcons.Download) }, onClick = {})
        ListRow(
            title = "Reset options",
            subtitle = "Reset network, apps or the whole phone",
            leading = { IconBadge(VibeIcons.Trash) },
            onClick = {},
        )
    }
}

@VibeScreenPreview
@Composable
private fun SetSystemPreview() = PreviewFrame { SetSystemScreen(PreviewNavigator) }
