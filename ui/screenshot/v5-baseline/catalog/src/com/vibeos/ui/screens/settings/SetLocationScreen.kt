package com.vibeos.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

/** Settings › Location (mockup SetLocation). */
@Composable
fun SetLocationScreen(nav: Navigator) {
    var useLocation by rememberSaveable { mutableStateOf(true) }

    ListScreen(
        header = {
            ScreenHeader(
                title = "Location",
                nav = HeaderNav.back({ nav.back(Route.SetMain) }),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SwitchRow(
            title = "Use location",
            checked = useLocation,
            onCheckedChange = { useLocation = it },
            leading = { IconBadge(VibeIcons.MapPin) },
        )

        SectionLabel("Recent access", top = 20.dp)
        ListRow(title = "Maps", subtitle = "5 minutes ago", leading = { IconBadge(VibeIcons.MapPin) }, onClick = {})
        ListRow(title = "Weather", subtitle = "1 hour ago", leading = { IconBadge(VibeIcons.Sun) }, onClick = {})
        ListRow(title = "Camera", subtitle = "Yesterday", leading = { IconBadge(VibeIcons.Camera) }, onClick = {})
        ListRow(
            title = "App location permissions",
            subtitle = "6 of 30 apps have access",
            leading = { IconBadge(VibeIcons.Key) },
            onClick = {},
        )
        ListRow(
            title = "Location services",
            subtitle = "Wi-Fi and Bluetooth scanning",
            leading = { IconBadge(VibeIcons.Gear) },
            onClick = {},
        )
        SettingsBFootnote("Location may use GPS, Wi-Fi, mobile networks and sensors to estimate where this phone is.")
    }
}

@VibeScreenPreview
@Composable
private fun SetLocationPreview() = PreviewFrame { SetLocationScreen(PreviewNavigator) }
