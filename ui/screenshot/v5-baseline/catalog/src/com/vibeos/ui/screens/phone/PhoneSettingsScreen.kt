package com.vibeos.ui.screens.phone

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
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

/** One settings entry: [route] null = a button with no destination yet. */
private data class PhoneSettingsEntry(val icon: ImageVector, val title: String, val subtitle: String, val route: Route? = null)

private val PhoneSettingsEntries = listOf(
    PhoneSettingsEntry(VibeIcons.Sliders, "Display options", "Sort order, name format, theme", Route.PhoneDisplayOptions),
    PhoneSettingsEntry(VibeIcons.Bell, "Sounds and vibration", "Ringtone, dialpad tones, vibrate for calls"),
    PhoneSettingsEntry(VibeIcons.MessageText, "Quick responses", "Replies for declining a call with a text", Route.PhoneQuickResponses),
    PhoneSettingsEntry(VibeIcons.SimCard, "Calling accounts", "SIM, Wi-Fi calling, call forwarding"),
    PhoneSettingsEntry(VibeIcons.Ban, "Blocked numbers", "2 numbers · unknown callers allowed", Route.PhoneBlockedNumbers),
    PhoneSettingsEntry(VibeIcons.Voicemail, "Voicemail", "Notifications, greeting, transcription"),
    PhoneSettingsEntry(VibeIcons.Accessibility, "Accessibility", "Real-time text, hearing aids"),
    PhoneSettingsEntry(VibeIcons.Globe, "Assisted dialing", "Add country codes when travelling"),
    PhoneSettingsEntry(VibeIcons.Shield, "Caller ID and spam", "Identify callers, filter spam calls"),
    PhoneSettingsEntry(VibeIcons.Building, "Nearby places", "Search businesses near you"),
    PhoneSettingsEntry(VibeIcons.Gear, "Advanced", "Call recording, flip to silence"),
)

/** Phone › Call settings (mockup PhoneSettings). */
@Composable
fun PhoneSettingsScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(title = "Call settings", nav = HeaderNav.back({ nav.back(Route.PhoneRecents) }))
        },
    ) {
        PhoneSettingsEntries.forEach { entry ->
            ListRow(
                title = entry.title,
                subtitle = entry.subtitle,
                // 72 rows even with a subtitle (mockup S14 / S6).
                height = 72.dp,
                leading = { IconBadge(entry.icon) },
                onClick = { entry.route?.let { nav.go(it) } },
            )
        }
    }
}

@VibeScreenPreview
@Composable
private fun PhoneSettingsPreview() = PreviewFrame { PhoneSettingsScreen(PreviewNavigator) }
