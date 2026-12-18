package com.vibeos.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.vibeTextStyle

/** A Wi-Fi network in range: name, whether it is locked, signal strength. */
private data class WifiNetwork(val name: String, val secured: Boolean, val strength: String)

private val wifiNetworks = listOf(
    WifiNetwork("Home", true, "Excellent"),
    WifiNetwork("Studio", true, "Good"),
    WifiNetwork("Café Guest", false, "Fair"),
    WifiNetwork("Neighbor 5G", true, "Weak"),
    WifiNetwork("Library", false, "Weak"),
)

private val wifiMore = listOf(
    SettingsAEntry(VibeIcons.Plus, "Add network"),
    SettingsAEntry(VibeIcons.Archive, "Saved networks", "6 networks"),
    SettingsAEntry(VibeIcons.Gear, "Network preferences", "Turn on Wi-Fi automatically"),
)

/** Settings › Network and internet › Internet (mockup SetWifi). */
@Composable
fun SetWifiScreen(nav: Navigator) {
    var wifi by rememberSaveable { mutableStateOf(true) }
    var data by rememberSaveable { mutableStateOf(true) }
    var joined by rememberSaveable { mutableIntStateOf(0) }

    ListScreen(
        header = {
            ScreenHeader(title = "Internet", nav = HeaderNav.back({ nav.back(Route.SetNetwork) }))
        },
    ) {
        SwitchRow(
            title = "Wi-Fi",
            subtitle = "Find and connect to networks",
            checked = wifi,
            onCheckedChange = { wifi = it },
            leading = { IconBadge(VibeIcons.Wifi) },
        )
        if (wifi) {
            SectionLabel("Networks", top = 24.dp)
            wifiNetworks.forEachIndexed { i, network ->
                NetworkRow(network, joined = i == joined, onPick = { joined = i })
            }
        }
        wifiMore.forEach { SettingsAEntryRow(it, nav) }
        SectionLabel("Mobile")
        SettingsAEntryRow(SettingsAEntry(VibeIcons.SimCard, "Carrier", "Connected · 5G"), nav)
        SwitchRow(
            title = "Mobile data",
            subtitle = "Use data when Wi-Fi isn’t available",
            checked = data,
            onCheckedChange = { data = it },
        )
    }
}

/**
 * One network (`S146`, 72): name 19 sp with the orange dot when joined, detail 14 sp muted
 * ("Connected · Excellent", "Secured · Good", "Open · Fair"). Tapping joins it.
 */
@Composable
private fun NetworkRow(network: WifiNetwork, joined: Boolean, onPick: () -> Unit) {
    val state = if (joined) "Connected" else if (network.secured) "Secured" else "Open"
    val label = (if (joined) "Connected to " else "Connect to ") + network.name
    ListRow(
        modifier = Modifier.semantics { contentDescription = label },
        height = 72.dp,
        onClick = onPick,
        leading = { IconBadge(VibeIcons.Wifi) },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeText(network.name, vibeTextStyle(19.sp))
            if (joined) AccentDot()
        }
        VibeText("$state · ${network.strength}", vibeTextStyle(14.sp), alpha = VibeAlpha.Muted)
    }
}

@VibeScreenPreview
@Composable
private fun SetWifiPreview() = PreviewFrame { SetWifiScreen(PreviewNavigator) }
