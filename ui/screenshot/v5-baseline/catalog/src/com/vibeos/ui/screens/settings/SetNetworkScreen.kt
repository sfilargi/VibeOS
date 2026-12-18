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
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

/** Settings › Network and internet (mockup SetNetwork). */
@Composable
fun SetNetworkScreen(nav: Navigator) {
    var airplane by rememberSaveable { mutableStateOf(false) }

    ListScreen(
        header = {
            ScreenHeader(
                title = "Network and internet",
                nav = HeaderNav.back({ nav.back(Route.SetMain) }),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        ListRow(
            title = "Internet",
            subtitle = "Home",
            leading = { IconBadge(VibeIcons.Wifi) },
            onClick = { nav.go(Route.SetWifi) },
        )
        ListRow(title = "SIMs", subtitle = "Carrier · 5G", leading = { IconBadge(VibeIcons.SimCard) }, onClick = {})
        SwitchRow(
            title = "Airplane mode",
            checked = airplane,
            onCheckedChange = { airplane = it },
            leading = { IconBadge(VibeIcons.Plane) },
        )
        ListRow(title = "Hotspot and tethering", subtitle = "Off", leading = { IconBadge(VibeIcons.Hotspot) }, onClick = {})
        ListRow(title = "Data Saver", subtitle = "Off", leading = { IconBadge(VibeIcons.Download) }, onClick = {})
        ListRow(title = "VPN", subtitle = "None", leading = { IconBadge(VibeIcons.Lock) }, onClick = {})
        ListRow(title = "Private DNS", subtitle = "Automatic", leading = { IconBadge(VibeIcons.Shield) }, onClick = {})
        ListRow(
            title = "Adaptive connectivity",
            subtitle = "Extends battery life by managing connections",
            leading = { IconBadge(VibeIcons.Refresh) },
            onClick = {},
        )
    }
}

@VibeScreenPreview
@Composable
private fun SetNetworkPreview() = PreviewFrame { SetNetworkScreen(PreviewNavigator) }
