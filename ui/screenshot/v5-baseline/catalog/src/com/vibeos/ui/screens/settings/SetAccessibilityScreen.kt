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
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

private val accessDisplay = listOf(
    SettingsAEntry(VibeIcons.Type, "Display size and text", "Font size, bold text, high contrast", Route.SetDisplayText),
    SettingsAEntry(VibeIcons.Eye, "Color and motion", "Color correction, inversion, remove animations"),
)

private val accessInteraction = listOf(
    SettingsAEntry(VibeIcons.Volume, "TalkBack", "Off"),
    SettingsAEntry(VibeIcons.Pointer, "Select to Speak", "Off"),
    SettingsAEntry(VibeIcons.Pointer, "Switch Access", "Off"),
    SettingsAEntry(VibeIcons.Clock, "Timing controls", "Touch and hold delay, time to take action"),
)

/** Settings › Accessibility (mockup SetAccessibility). */
@Composable
fun SetAccessibilityScreen(nav: Navigator) {
    var removeAnimations by rememberSaveable { mutableStateOf(false) }
    var powerEndsCall by rememberSaveable { mutableStateOf(false) }
    var liveCaption by rememberSaveable { mutableStateOf(false) }

    ListScreen(
        header = {
            ScreenHeader(title = "Accessibility", nav = HeaderNav.back({ nav.back(Route.SetMain) }))
        },
    ) {
        SectionLabel("Display", top = 8.dp)
        accessDisplay.forEach { SettingsAEntryRow(it, nav) }
        SwitchRow(title = "Remove animations", checked = removeAnimations, onCheckedChange = { removeAnimations = it })

        SectionLabel("Interaction")
        accessInteraction.forEach { SettingsAEntryRow(it, nav) }
        SwitchRow(title = "Power button ends call", checked = powerEndsCall, onCheckedChange = { powerEndsCall = it })

        SectionLabel("Audio")
        SwitchRow(
            title = "Live Caption",
            subtitle = "Caption speech on this phone",
            checked = liveCaption,
            onCheckedChange = { liveCaption = it },
        )
        SettingsAEntryRow(SettingsAEntry(VibeIcons.Headphones, "Hearing aids", "None paired"), nav)
        SettingsAValueRow("Audio adjustment", "Mono off")
    }
}

@VibeScreenPreview
@Composable
private fun SetAccessibilityPreview() = PreviewFrame { SetAccessibilityScreen(PreviewNavigator) }
