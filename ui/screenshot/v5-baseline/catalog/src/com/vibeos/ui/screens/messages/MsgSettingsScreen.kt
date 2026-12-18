package com.vibeos.ui.screens.messages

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
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** Messages › settings (mockup MsgSettings). */
@Composable
fun MsgSettingsScreen(nav: Navigator) {
    var sounds by rememberSaveable { mutableStateOf(true) }

    ListScreen(
        header = { ScreenHeader(title = "Settings", nav = HeaderNav.back({ nav.back(Route.MsgList) })) },
    ) {
        ListRow(
            title = "Chat features",
            subtitle = "Connected · typing indicators, read receipts",
            leading = { IconBadge(VibeIcons.Message) },
            onClick = {},
        )
        ListRow(
            title = "Notifications",
            subtitle = "Sound, lock screen, bubbles",
            leading = { IconBadge(VibeIcons.Bell) },
            onClick = { nav.go(Route.MsgNotifications) },
        )
        ListRow(title = "Appearance", subtitle = "Theme, text size", leading = { IconBadge(VibeIcons.Palette) }, onClick = {})
        ListRow(
            title = "Spam protection and blocked",
            subtitle = "2 blocked",
            leading = { IconBadge(VibeIcons.Shield) },
            onClick = { nav.go(Route.MsgBlocked) },
        )
        ListRow(
            title = "Suggestions",
            subtitle = "Smart reply, suggested actions",
            leading = { IconBadge(VibeIcons.MessageText) },
            onClick = {},
        )
        ListRow(
            title = "Automatic previews",
            subtitle = "Show link previews",
            leading = { IconBadge(VibeIcons.Link) },
            onClick = {},
        )
        SwitchRow(
            title = "Outgoing message sounds",
            checked = sounds,
            onCheckedChange = { sounds = it },
            leading = { IconBadge(VibeIcons.Volume) },
        )
        ListRow(
            title = "Advanced",
            subtitle = "Group messaging, auto-download, delivery reports",
            leading = { IconBadge(VibeIcons.Gear) },
            onClick = {},
        )
        ListRow(title = "About, terms and privacy", leading = { IconBadge(VibeIcons.Info) }, onClick = {})
    }
}

@VibeScreenPreview
@Composable
private fun MsgSettingsPreview() = PreviewFrame { MsgSettingsScreen(PreviewNavigator) }
