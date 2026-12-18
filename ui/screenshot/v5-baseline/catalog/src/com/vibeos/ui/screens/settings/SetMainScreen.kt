package com.vibeos.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private val sections = listOf(
    SettingsAEntry(VibeIcons.Wifi, "Network and internet", "Wi-Fi, mobile, data saver, hotspot", Route.SetNetwork),
    SettingsAEntry(VibeIcons.Bluetooth, "Connected devices", "Bluetooth, pairing", Route.SetConnected),
    SettingsAEntry(VibeIcons.Grid, "Apps", "Recent apps, default apps", Route.SetApps),
    SettingsAEntry(VibeIcons.Bell, "Notifications", "Notification history, conversations", Route.SetNotifications),
    SettingsAEntry(VibeIcons.BatteryHalf, "Battery", "82% · about 1 day left", Route.SetBattery),
    SettingsAEntry(VibeIcons.HardDrive, "Storage", "50% used · 64 GB free", Route.SetStorage),
    SettingsAEntry(VibeIcons.Volume, "Sound and vibration", "Volume, haptics, Do Not Disturb", Route.SetSound),
    SettingsAEntry(VibeIcons.Sun, "Display", "Brightness, dark theme, font size", Route.SetDisplay),
    SettingsAEntry(VibeIcons.Palette, "Wallpaper and style", "Colors, themed icons, app grid", Route.SetWallpaper),
    SettingsAEntry(VibeIcons.Accessibility, "Accessibility", "Display, interaction, audio", Route.SetAccessibility),
    SettingsAEntry(VibeIcons.Shield, "Security and privacy", "Device unlock, app security, permissions", Route.SetSecurity),
    SettingsAEntry(VibeIcons.MapPin, "Location", "On · 6 apps have access", Route.SetLocation),
    SettingsAEntry(VibeIcons.Siren, "Safety and emergency", "Emergency SOS, medical info, alerts", Route.SetSafety),
    SettingsAEntry(VibeIcons.Key, "Passwords and accounts", "Saved passwords, autofill, accounts", Route.SetPasswords),
    SettingsAEntry(VibeIcons.Hourglass, "Digital wellbeing", "Screen time, app timers, bedtime", Route.SetWellbeing),
    SettingsAEntry(VibeIcons.Gear, "System", "Languages, keyboard, gestures, time, backup", Route.SetSystem),
    SettingsAEntry(VibeIcons.Info, "About phone", "Prototype", Route.SetAbout),
)

/** Settings, the root list (mockup SetMain). */
@Composable
fun SetMainScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(title = "Settings", nav = HeaderNav.home { nav.back(Route.Home) })
        },
    ) {
        SearchButton()
        ListRow(
            title = "Your account",
            subtitle = "you@example.com · backup on",
            height = 80.dp,
            onClick = {},
            leading = {
                InitialBadge(
                    initial = "Y",
                    size = 52.dp,
                    style = vibeTextStyle(22.sp, FontWeight.ExtraLight, 1.em),
                )
            },
        )
        sections.forEach { SettingsAEntryRow(it, nav) }
    }
}

/** "Search settings": 52 tall outlined pill, 18 icon and 16 sp muted text, 12 above the account row. */
@Composable
private fun SearchButton() {
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier = Modifier
            .padding(bottom = 12.dp)
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .vibeOutline(shape)
            .vibeClickable(onClick = {})
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.Search, 18.dp)
        VibeText("Search settings", VibeTheme.type.label, alpha = VibeAlpha.Muted)
    }
}

@VibeScreenPreview
@Composable
private fun SetMainPreview() = PreviewFrame { SetMainScreen(PreviewNavigator) }
