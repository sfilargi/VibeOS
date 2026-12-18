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
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** Sound pickers: title and the chosen sound. */
private val soundChoices = listOf(
    "Phone ringtone" to "Chime",
    "Default notification sound" to "Note",
    "Default alarm sound" to "Morning",
)

/** Settings › Sound and vibration (mockup SetSound). */
@Composable
fun SetSoundScreen(nav: Navigator) {
    var media by rememberSaveable { mutableIntStateOf(60) }
    var call by rememberSaveable { mutableIntStateOf(70) }
    var ring by rememberSaveable { mutableIntStateOf(80) }
    var alarm by rememberSaveable { mutableIntStateOf(75) }
    var vibrateCalls by rememberSaveable { mutableStateOf(true) }
    var haptics by rememberSaveable { mutableStateOf(true) }
    var dialTones by rememberSaveable { mutableStateOf(true) }
    var lockSound by rememberSaveable { mutableStateOf(false) }
    var chargeSound by rememberSaveable { mutableStateOf(true) }
    var touchSounds by rememberSaveable { mutableStateOf(false) }

    ListScreen(
        header = {
            ScreenHeader(title = "Sound and vibration", nav = HeaderNav.back({ nav.back(Route.SetMain) }))
        },
    ) {
        SettingsALevel("Media volume", media) { media = it }
        SettingsALevel("Call volume", call) { call = it }
        SettingsALevel("Ring and notification volume", ring) { ring = it }
        SettingsALevel("Alarm volume", alarm) { alarm = it }

        SectionLabel("Sounds", top = 20.dp)
        SettingsAEntryRow(SettingsAEntry(VibeIcons.Moon, "Do Not Disturb", "Off", Route.SetDND), nav)
        soundChoices.forEach { (title, sound) -> SettingsAValueRow(title, sound) }

        SectionLabel("Vibration")
        SwitchRow(
            title = "Vibrate for calls",
            subtitle = "Vibrate first, then ring gradually",
            checked = vibrateCalls,
            onCheckedChange = { vibrateCalls = it },
        )
        SwitchRow(title = "Touch feedback", checked = haptics, onCheckedChange = { haptics = it })

        SectionLabel("Other sounds")
        SwitchRow(title = "Dial pad tones", checked = dialTones, onCheckedChange = { dialTones = it })
        SwitchRow(title = "Screen locking sound", checked = lockSound, onCheckedChange = { lockSound = it })
        SwitchRow(title = "Charging sounds and vibration", checked = chargeSound, onCheckedChange = { chargeSound = it })
        SwitchRow(title = "Touch sounds", checked = touchSounds, onCheckedChange = { touchSounds = it })
    }
}

@VibeScreenPreview
@Composable
private fun SetSoundPreview() = PreviewFrame { SetSoundScreen(PreviewNavigator) }
