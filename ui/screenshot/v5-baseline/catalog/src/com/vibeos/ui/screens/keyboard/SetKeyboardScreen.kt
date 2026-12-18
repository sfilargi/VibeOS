package com.vibeos.ui.screens.keyboard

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
import com.vibeos.ui.screens.settings.SettingsBSwitch
import com.vibeos.ui.screens.settings.SettingsBSwitchRows
import com.vibeos.ui.screens.settings.SettingsBValueRow
import com.vibeos.ui.theme.VibeTheme

private val PreferenceSwitches = listOf(
    SettingsBSwitch("Number row", on = false),
    SettingsBSwitch("Emoji in the symbols keyboard", on = true),
    SettingsBSwitch("Show a larger key when pressed", on = true),
    SettingsBSwitch("Sound on keypress", on = false),
    SettingsBSwitch("Haptic feedback on keypress", on = true),
)

private val CorrectionSwitches = listOf(
    SettingsBSwitch("Show suggestions", on = true),
    SettingsBSwitch("Auto-correction", on = true),
    SettingsBSwitch("Auto-capitalization", on = true),
    SettingsBSwitch("Double-space period", on = true),
    SettingsBSwitch("Greek accent key", "Tap ΄ then a vowel", on = true),
)

private val GlideSwitches = listOf(
    SettingsBSwitch("Glide typing", "Slide through letters to type", on = true),
)

/** Settings › System › Keyboard (mockup SetKeyboard). */
@Composable
fun SetKeyboardScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Keyboard",
                nav = HeaderNav.back({ nav.back(Route.SetSystem) }),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SectionLabel("Languages", top = 8.dp)
        ListRow(
            title = "English (US)",
            subtitle = "QWERTY",
            leading = { IconBadge(VibeIcons.Globe) },
            onClick = { nav.go(Route.KeyboardEnglish) },
        )
        ListRow(
            title = "Ελληνικά",
            subtitle = "Greek",
            leading = { IconBadge(VibeIcons.Globe) },
            onClick = { nav.go(Route.KeyboardGreek) },
        )
        ListRow(title = "Add keyboard", leading = { IconBadge(VibeIcons.Plus) }, onClick = {})

        SectionLabel("Preferences")
        SettingsBSwitchRows(PreferenceSwitches)
        SettingsBValueRow(title = "Keyboard height", value = "Normal")

        SectionLabel("Text correction")
        SettingsBSwitchRows(CorrectionSwitches)

        SectionLabel("Glide typing")
        SettingsBSwitchRows(GlideSwitches)
    }
}

@VibeScreenPreview
@Composable
private fun SetKeyboardPreview() = PreviewFrame { SetKeyboardScreen(PreviewNavigator) }
