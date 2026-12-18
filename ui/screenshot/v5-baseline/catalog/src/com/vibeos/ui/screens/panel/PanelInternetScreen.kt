package com.vibeos.ui.screens.panel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** Nearby networks: name and signal. */
private val InternetNetworks = listOf(
    "Home" to "Excellent",
    "Studio" to "Good",
    "Café Guest" to "Fair",
    "Neighbor 5G" to "Weak",
)

/** Internet sheet: mobile data, Wi-Fi and its networks (mockup PanelInternet). */
@Composable
fun PanelInternetScreen(nav: Navigator) {
    var data by rememberSaveable { mutableStateOf(true) }
    var wifi by rememberSaveable { mutableStateOf(true) }
    var joined by rememberSaveable { mutableIntStateOf(0) }

    PanelDialog(
        icon = VibeIcons.Wifi,
        title = "Internet",
        onSettings = { nav.go(Route.SetNetwork) },
        onDone = { nav.back(Route.PanelExpanded) },
    ) {
        SwitchRow(
            title = "Mobile data",
            subtitle = "Carrier · 5G",
            checked = data,
            onCheckedChange = { data = it },
            leading = { IconBadge(VibeIcons.SimCard) },
        )
        SwitchRow(
            title = "Wi-Fi",
            checked = wifi,
            onCheckedChange = { wifi = it },
            leading = { IconBadge(VibeIcons.Wifi) },
        )
        if (wifi) {
            InternetNetworks.forEachIndexed { i, (name, strength) ->
                val live = i == joined
                PanelPickRow(
                    icon = VibeIcons.Wifi,
                    name = name,
                    detail = if (live) "Connected · $strength" else strength,
                    live = live,
                    label = (if (live) "Connected to " else "Connect to ") + name,
                    onClick = { joined = i },
                )
            }
        }
        ListRow(
            title = "See all networks",
            leading = { IconBadge(VibeIcons.Plus) },
            onClick = { nav.go(Route.SetWifi) },
        )
    }
}

@VibeScreenPreview
@Composable
private fun PanelInternetPreview() = PreviewFrame { PanelInternetScreen(PreviewNavigator) }
