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
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

private val notificationApps = listOf(
    SettingsAEntry(VibeIcons.Grid, "App notifications", "On for 38 apps", Route.SetAppNotifications),
    SettingsAEntry(VibeIcons.Clock, "Notification history", "Show recent and snoozed notifications"),
)

private val notificationConversations = listOf(
    SettingsAEntry(VibeIcons.Message, "Conversations", "Mom is a priority conversation"),
    SettingsAEntry(VibeIcons.MessageText, "Bubbles", "On"),
)

/** Settings › Notifications (mockup SetNotifications). */
@Composable
fun SetNotificationsScreen(nav: Navigator) {
    var sensitive by rememberSaveable { mutableStateOf(false) }
    var snooze by rememberSaveable { mutableStateOf(true) }
    var dot by rememberSaveable { mutableStateOf(true) }
    var silent by rememberSaveable { mutableStateOf(false) }
    var flash by rememberSaveable { mutableStateOf(false) }

    ListScreen(
        header = {
            ScreenHeader(title = "Notifications", nav = HeaderNav.back({ nav.back(Route.SetMain) }))
        },
    ) {
        notificationApps.forEach { SettingsAEntryRow(it, nav) }
        SectionLabel("Conversations")
        notificationConversations.forEach { SettingsAEntryRow(it, nav) }
        SectionLabel("Privacy")
        SettingsAValueRow("Notifications on lock screen", "Show all")
        SwitchRow(
            title = "Sensitive notifications",
            subtitle = "Show content when locked",
            checked = sensitive,
            onCheckedChange = { sensitive = it },
        )
        SectionLabel("General")
        SettingsAEntryRow(SettingsAEntry(VibeIcons.Moon, "Do Not Disturb", "Off", Route.SetDND), nav)
        SwitchRow(title = "Allow notification snoozing", checked = snooze, onCheckedChange = { snooze = it })
        SwitchRow(title = "Notification dot on app icon", checked = dot, onCheckedChange = { dot = it })
        SwitchRow(title = "Hide silent notifications in status bar", checked = silent, onCheckedChange = { silent = it })
        SwitchRow(
            title = "Flash notifications",
            subtitle = "Flash the screen for notifications",
            checked = flash,
            onCheckedChange = { flash = it },
        )
    }
}

@VibeScreenPreview
@Composable
private fun SetNotificationsPreview() = PreviewFrame { SetNotificationsScreen(PreviewNavigator) }
