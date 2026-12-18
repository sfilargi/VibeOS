package com.vibeos.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

private val recentApps = listOf(
    SettingsAEntry(VibeIcons.Message, "Messages", "2 minutes ago"),
    SettingsAEntry(VibeIcons.Phone, "Phone", "5 minutes ago"),
    SettingsAEntry(VibeIcons.Calendar, "Calendar", "1 hour ago"),
    SettingsAEntry(VibeIcons.AlarmClock, "Clock", "Today"),
    SettingsAEntry(VibeIcons.Grid, "See all 42 apps"),
)

private val generalApps = listOf(
    SettingsAEntry(VibeIcons.Check, "Default apps", "Phone, messages, browser"),
    SettingsAEntry(VibeIcons.Hourglass, "Screen time", "2 h 14 min today"),
    SettingsAEntry(VibeIcons.Archive, "Unused apps", "3 unused apps"),
    SettingsAEntry(VibeIcons.BatteryHalf, "App battery usage", route = Route.SetBatteryUsage),
    SettingsAEntry(VibeIcons.Key, "Special app access", "4 apps can use unrestricted data"),
)

/** Settings › Apps (mockup SetApps). */
@Composable
fun SetAppsScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(title = "Apps", nav = HeaderNav.back({ nav.back(Route.SetMain) }))
        },
    ) {
        SectionLabel("Recently opened", top = 8.dp)
        recentApps.forEach { SettingsAEntryRow(it, nav) }
        SectionLabel("General")
        generalApps.forEach { SettingsAEntryRow(it, nav) }
    }
}

@VibeScreenPreview
@Composable
private fun SetAppsPreview() = PreviewFrame { SetAppsScreen(PreviewNavigator) }
