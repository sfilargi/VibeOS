package com.vibeos.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** Settings › Display (mockup SetDisplay). */
@Composable
fun SetDisplayScreen(nav: Navigator) {
    var brightness by rememberSaveable { mutableIntStateOf(70) }
    var adaptive by rememberSaveable { mutableStateOf(true) }
    var dark by rememberSaveable { mutableStateOf(true) }
    var nightLight by rememberSaveable { mutableStateOf(false) }
    var tapToWake by rememberSaveable { mutableStateOf(true) }
    var liftToCheck by rememberSaveable { mutableStateOf(true) }
    var autoRotate by rememberSaveable { mutableStateOf(false) }
    var smooth by rememberSaveable { mutableStateOf(true) }

    ListScreen(
        header = {
            ScreenHeader(title = "Display", nav = HeaderNav.back({ nav.back(Route.SetMain) }))
        },
    ) {
        SettingsALevel("Brightness", brightness) { brightness = it }
        SwitchRow(
            title = "Adaptive brightness",
            subtitle = "Adjust to your surroundings",
            checked = adaptive,
            onCheckedChange = { adaptive = it },
        )

        SectionLabel("Appearance", top = 20.dp)
        SwitchRow(
            title = "Dark theme",
            subtitle = "Always on for this OS",
            checked = dark,
            onCheckedChange = { dark = it },
            leading = { IconBadge(VibeIcons.Moon) },
        )
        SwitchRow(
            title = "Night Light",
            subtitle = "Tint the screen amber at night",
            checked = nightLight,
            onCheckedChange = { nightLight = it },
            leading = { IconBadge(VibeIcons.Sun) },
        )
        SettingsAEntryRow(
            SettingsAEntry(VibeIcons.Type, "Display size and text", "Font size, display size, bold text", Route.SetDisplayText),
            nav,
        )

        SectionLabel("Lock display")
        SettingsAValueRow("Lock screen", "Show all content")
        SettingsAValueRow("Screen timeout", "1 minute")
        SwitchRow(title = "Tap to wake", checked = tapToWake, onCheckedChange = { tapToWake = it })
        SwitchRow(title = "Lift to check phone", checked = liftToCheck, onCheckedChange = { liftToCheck = it })

        SectionLabel("Other")
        SwitchRow(
            title = "Auto-rotate screen",
            checked = autoRotate,
            onCheckedChange = { autoRotate = it },
            leading = { IconBadge(VibeIcons.RotateCw) },
        )
        SwitchRow(
            title = "Smooth display",
            subtitle = "Up to 120 Hz",
            checked = smooth,
            onCheckedChange = { smooth = it },
        )
    }
}

@VibeScreenPreview
@Composable
private fun SetDisplayPreview() = PreviewFrame { SetDisplayScreen(PreviewNavigator) }
