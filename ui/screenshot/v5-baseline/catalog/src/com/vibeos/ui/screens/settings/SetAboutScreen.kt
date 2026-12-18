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
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

/** A read-only fact about the phone: name and value. */
private data class SetAboutFact(val title: String, val value: String)

private val DeviceFacts = listOf(
    SetAboutFact("Model", "Prototype"),
    SetAboutFact("Android version", "17"),
    SetAboutFact("Security update", "December 1, 2026"),
    SetAboutFact("Build number", "CREAM.261217"),
)

private val StatusFacts = listOf(
    SetAboutFact("IP address", "192.168.1.24"),
    SetAboutFact("Wi-Fi MAC address", "Randomized"),
    SetAboutFact("Up time", "42:18:07"),
)

/** Settings › About phone (mockup SetAbout). */
@Composable
fun SetAboutScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "About phone",
                nav = HeaderNav.back({ nav.back(Route.SetMain) }),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsBSummary(value = "My phone", caption = "Prototype · 128 GB")
        SettingsBValueRow(title = "Phone number", value = "+1 555 0100")
        ListRow(
            title = "Emergency information",
            subtitle = "Mom · medical info",
            leading = { IconBadge(VibeIcons.File) },
            onClick = {},
        )
        ListRow(title = "Legal information", leading = { IconBadge(VibeIcons.File) }, onClick = {})

        SectionLabel("Device")
        DeviceFacts.forEach { SettingsBValueRow(title = it.title, value = it.value) }

        SectionLabel("Status")
        StatusFacts.forEach { SettingsBValueRow(title = it.title, value = it.value) }
    }
}

@VibeScreenPreview
@Composable
private fun SetAboutPreview() = PreviewFrame { SetAboutScreen(PreviewNavigator) }
