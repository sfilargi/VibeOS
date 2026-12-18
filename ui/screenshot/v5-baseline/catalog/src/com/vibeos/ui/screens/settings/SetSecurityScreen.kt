package com.vibeos.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

private val PrivacySwitches = listOf(
    SettingsBSwitch("Camera access", "For apps and services", on = true),
    SettingsBSwitch("Microphone access", "For apps and services", on = true),
    SettingsBSwitch("Show clipboard access", "When apps read copied text", on = true),
    SettingsBSwitch("Show passwords", "Show characters briefly as you type", on = false),
)

/** Settings › Security and privacy (mockup SetSecurity). */
@Composable
fun SetSecurityScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Security and privacy",
                nav = HeaderNav.back({ nav.back(Route.SetMain) }),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SettingsBSummary(value = "All clear", caption = "Last checked today at 2:40 PM")

        SectionLabel("Security", top = 20.dp)
        ListRow(
            title = "Device unlock",
            subtitle = "PIN and fingerprint",
            leading = { IconBadge(VibeIcons.Lock) },
            onClick = { nav.go(Route.Pin) },
        )
        ListRow(title = "Find My Device", subtitle = "On", leading = { IconBadge(VibeIcons.MapPin) }, onClick = {})
        ListRow(title = "App security", subtitle = "Apps scanned today", leading = { IconBadge(VibeIcons.Shield) }, onClick = {})
        ListRow(title = "System updates", subtitle = "December 1, 2026", leading = { IconBadge(VibeIcons.Refresh) }, onClick = {})

        SectionLabel("Privacy")
        ListRow(
            title = "Permission manager",
            subtitle = "Camera, microphone, location",
            leading = { IconBadge(VibeIcons.Key) },
            onClick = {},
        )
        ListRow(
            title = "Privacy dashboard",
            subtitle = "Which apps used permissions recently",
            leading = { IconBadge(VibeIcons.Eye) },
            onClick = {},
        )
        SettingsBSwitchRows(PrivacySwitches)
    }
}

@VibeScreenPreview
@Composable
private fun SetSecurityPreview() = PreviewFrame { SetSecurityScreen(PreviewNavigator) }
