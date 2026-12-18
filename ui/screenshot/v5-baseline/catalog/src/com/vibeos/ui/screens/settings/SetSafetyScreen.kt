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

/** Settings › Safety and emergency (mockup SetSafety). */
@Composable
fun SetSafetyScreen(nav: Navigator) {
    var emergencyLocation by rememberSaveable { mutableStateOf(true) }
    var crisisAlerts by rememberSaveable { mutableStateOf(true) }
    var crashDetection by rememberSaveable { mutableStateOf(false) }

    ListScreen(
        header = {
            ScreenHeader(
                title = "Safety and emergency",
                nav = HeaderNav.back({ nav.back(Route.SetMain) }),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        ListRow(
            title = "Emergency SOS",
            subtitle = "Press the power button 5 times",
            leading = { IconBadge(VibeIcons.Siren) },
            onClick = {},
        )
        ListRow(
            title = "Medical information",
            subtitle = "Allergies, medications, blood type",
            leading = { IconBadge(VibeIcons.File) },
            onClick = {},
        )
        ListRow(title = "Emergency contacts", subtitle = "Mom", leading = { IconBadge(VibeIcons.Users) }, onClick = {})
        SwitchRow(
            title = "Emergency Location Service",
            subtitle = "Send location to emergency services",
            checked = emergencyLocation,
            onCheckedChange = { emergencyLocation = it },
        )
        SwitchRow(
            title = "Crisis alerts",
            subtitle = "Natural disasters and public emergencies",
            checked = crisisAlerts,
            onCheckedChange = { crisisAlerts = it },
        )
        ListRow(
            title = "Wireless emergency alerts",
            subtitle = "Extreme threats, AMBER alerts",
            leading = { IconBadge(VibeIcons.Bell) },
            onClick = {},
        )
        SwitchRow(
            title = "Car crash detection",
            subtitle = "Call emergency services after a crash",
            checked = crashDetection,
            onCheckedChange = { crashDetection = it },
            leading = { IconBadge(VibeIcons.Car) },
        )
        ListRow(
            title = "Safety check",
            subtitle = "Check in with contacts while out",
            leading = { IconBadge(VibeIcons.Shield) },
            onClick = {},
        )
    }
}

@VibeScreenPreview
@Composable
private fun SetSafetyPreview() = PreviewFrame { SetSafetyScreen(PreviewNavigator) }
