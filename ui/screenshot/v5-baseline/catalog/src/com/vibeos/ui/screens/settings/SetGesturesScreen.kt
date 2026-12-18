package com.vibeos.ui.screens.settings

import androidx.compose.runtime.Composable
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

private val GestureSwitches = listOf(
    SettingsBSwitch("Flip to silence", "Turn the phone face down to silence it", on = true),
    SettingsBSwitch("Lift to check phone", on = true),
    SettingsBSwitch("Double tap to check phone", on = true),
    SettingsBSwitch("Quickly open camera", "Press the power button twice", on = true),
    SettingsBSwitch("One-handed mode", "Swipe down on the bottom edge", on = false),
    SettingsBSwitch("Quick tap", "Tap the back of the phone twice to take a screenshot", on = false),
)

/** Settings › System › Gestures (mockup SetGestures). */
@Composable
fun SetGesturesScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Gestures",
                nav = HeaderNav.back({ nav.back(Route.SetSystem) }),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsBSwitchRows(GestureSwitches)
        SettingsBValueRow(title = "Navigation mode", value = "Gestures")
        SettingsBValueRow(title = "Press and hold power button", value = "Power menu", icon = VibeIcons.Power)
    }
}

@VibeScreenPreview
@Composable
private fun SetGesturesPreview() = PreviewFrame { SetGesturesScreen(PreviewNavigator) }
