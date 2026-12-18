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
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

private val savedDevices = listOf(
    SettingsAEntry(VibeIcons.Headphones, "Studio Buds", "Connected · 72% battery"),
    SettingsAEntry(VibeIcons.Watch, "Watch", "Not connected"),
    SettingsAEntry(VibeIcons.Car, "Car audio", "Not connected"),
    SettingsAEntry(VibeIcons.Plus, "Pair new device"),
)

private val connectionServices = listOf(
    SettingsAEntry(VibeIcons.Cast, "Cast", "Not connected"),
    SettingsAEntry(VibeIcons.Printer, "Printing", "1 print service on"),
    SettingsAEntry(VibeIcons.Share, "Quick Share", "Contacts only"),
)

/** Settings › Connected devices (mockup SetConnected). */
@Composable
fun SetConnectedScreen(nav: Navigator) {
    var bluetooth by rememberSaveable { mutableStateOf(true) }
    var nfc by rememberSaveable { mutableStateOf(true) }

    ListScreen(
        header = {
            ScreenHeader(title = "Connected devices", nav = HeaderNav.back({ nav.back(Route.SetMain) }))
        },
    ) {
        SectionLabel("Saved devices", top = 8.dp)
        savedDevices.forEach { SettingsAEntryRow(it, nav) }
        SectionLabel("Connection preferences")
        SwitchRow(
            title = "Bluetooth",
            subtitle = "Visible to nearby devices while settings is open",
            checked = bluetooth,
            onCheckedChange = { bluetooth = it },
            leading = { IconBadge(VibeIcons.Bluetooth) },
        )
        SwitchRow(
            title = "NFC",
            subtitle = "Tap to pay and share",
            checked = nfc,
            onCheckedChange = { nfc = it },
            leading = { IconBadge(VibeIcons.Nfc) },
        )
        connectionServices.forEach { SettingsAEntryRow(it, nav) }
    }
}

@VibeScreenPreview
@Composable
private fun SetConnectedPreview() = PreviewFrame { SetConnectedScreen(PreviewNavigator) }
