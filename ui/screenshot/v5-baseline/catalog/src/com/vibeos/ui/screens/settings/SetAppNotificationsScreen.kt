package com.vibeos.ui.screens.settings

import androidx.compose.runtime.Composable
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

/** Every app, most recent first: what it notifies about and whether it may. */
private val Apps = listOf(
    SettingsBSwitch("Messages", "Mom, Jonas, Maya", on = true),
    SettingsBSwitch("Phone", "Calls and voicemail", on = true),
    SettingsBSwitch("Mail", "Inbox", on = true),
    SettingsBSwitch("Calendar", "Event reminders", on = true),
    SettingsBSwitch("Clock", "Alarms and timers", on = true),
    SettingsBSwitch("Music", "Now playing", on = false),
    SettingsBSwitch("Photos", "Memories", on = false),
    SettingsBSwitch("Podcasts", "New episodes", on = true),
    SettingsBSwitch("Files", "Downloads", on = false),
    SettingsBSwitch("Notes", "Reminders", on = false),
)

/** Settings › Notifications › App notifications (mockup SetAppNotifications). */
@Composable
fun SetAppNotificationsScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "App notifications",
                nav = HeaderNav.back({ nav.back(Route.SetNotifications) }),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsBFootnote("Turn notifications on or off for each app. Sorted by most recent.")
        SettingsBSwitchRows(Apps)
    }
}

@VibeScreenPreview
@Composable
private fun SetAppNotificationsPreview() = PreviewFrame { SetAppNotificationsScreen(PreviewNavigator) }
