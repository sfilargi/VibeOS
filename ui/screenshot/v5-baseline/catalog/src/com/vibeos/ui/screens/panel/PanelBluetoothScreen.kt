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

/** Saved devices: name and glyph. */
private val BluetoothDevices = listOf(
    "Studio Buds" to VibeIcons.Headphones,
    "Watch" to VibeIcons.Watch,
    "Car audio" to VibeIcons.Car,
)

/** No device connected. */
private const val NoDevice = -1

/** Bluetooth sheet: the switch and the saved devices (mockup PanelBluetooth). */
@Composable
fun PanelBluetoothScreen(nav: Navigator) {
    var bluetooth by rememberSaveable { mutableStateOf(true) }
    var connected by rememberSaveable { mutableIntStateOf(0) }

    PanelDialog(
        icon = VibeIcons.Bluetooth,
        title = "Bluetooth",
        onSettings = { nav.go(Route.SetConnected) },
        onDone = { nav.back(Route.PanelExpanded) },
    ) {
        SwitchRow(
            title = "Bluetooth",
            checked = bluetooth,
            onCheckedChange = { bluetooth = it },
            leading = { IconBadge(VibeIcons.Bluetooth) },
        )
        if (bluetooth) {
            BluetoothDevices.forEachIndexed { i, (name, icon) ->
                val live = i == connected
                PanelPickRow(
                    icon = icon,
                    name = name,
                    detail = if (live) "Connected · 72% battery" else "Saved",
                    live = live,
                    label = (if (live) "Disconnect " else "Connect ") + name,
                    onClick = { connected = if (live) NoDevice else i },
                )
            }
        }
        ListRow(
            title = "Pair new device",
            leading = { IconBadge(VibeIcons.Plus) },
            onClick = { nav.go(Route.SetConnected) },
        )
    }
}

@VibeScreenPreview
@Composable
private fun PanelBluetoothPreview() = PreviewFrame { PanelBluetoothScreen(PreviewNavigator) }
