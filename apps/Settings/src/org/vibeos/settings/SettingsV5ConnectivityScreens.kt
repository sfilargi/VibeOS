/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/**
 * Connectivity VibeOS v5 Settings screens:
 * - `SetNetworkScreen` (mockup SetNetwork)
 * - `SetWifiScreen` (mockup SetWifi)
 * - `SetConnectedScreen` (mockup SetConnected)
 */

/** Settings › Network and internet (mockup SetNetwork). */
@Composable
fun SetNetworkScreen(
    state: InternetState,
    flightModeOn: Boolean,
    onBack: () -> Unit = {},
    onOpenInternet: () -> Unit = {},
    onOpenSims: () -> Unit = {},
    onToggleFlightMode: (Boolean) -> Unit = {},
    onOpenHotspot: () -> Unit = {},
    onOpenDataSaver: () -> Unit = {},
    onOpenVpn: () -> Unit = {},
    onOpenPrivateDns: () -> Unit = {},
    onOpenAdaptiveConnectivity: () -> Unit = {},
) {
    val internetSub = when {
        !state.wifiEnabled -> "Off"
        !state.connectedSsid.isNullOrBlank() -> state.connectedSsid
        else -> "Not connected"
    }
    ListScreen(
        header = {
            ScreenHeader(
                title = "Network and internet",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        ListRow(
            title = "Internet",
            subtitle = internetSub,
            leading = { IconBadge(VibeIcons.Wifi) },
            onClick = onOpenInternet,
        )
        ListRow(
            title = "SIMs",
            subtitle = state.simSummary,
            leading = { IconBadge(VibeIcons.SimCard) },
            onClick = onOpenSims,
        )
        SettingsSwitchRow(
            title = "Airplane mode",
            checked = flightModeOn,
            onCheckedChange = onToggleFlightMode,
            leading = { IconBadge(VibeIcons.Plane) },
        )
        if (state.hotspotSummary != null) {
            ListRow(
                title = "Hotspot and tethering",
                subtitle = state.hotspotSummary,
                leading = { IconBadge(VibeIcons.Hotspot) },
                onClick = onOpenHotspot,
            )
        }
        ListRow(
            title = "Data Saver",
            subtitle = state.dataSaverSummary,
            leading = { IconBadge(VibeIcons.Download) },
            onClick = onOpenDataSaver,
        )
        if (state.vpnSummary != null) {
            ListRow(
                title = "VPN",
                subtitle = state.vpnSummary,
                leading = { IconBadge(VibeIcons.Lock) },
                onClick = onOpenVpn,
            )
        }
        ListRow(
            title = "Private DNS",
            subtitle = state.privateDnsSummary,
            leading = { IconBadge(VibeIcons.Shield) },
            onClick = onOpenPrivateDns,
        )
        if (state.adaptiveConnectivitySummary != null) {
            ListRow(
                title = "Adaptive connectivity",
                subtitle = state.adaptiveConnectivitySummary,
                leading = { IconBadge(VibeIcons.Refresh) },
                onClick = onOpenAdaptiveConnectivity,
            )
        }
    }
}

/** Settings › Network and internet › Internet (mockup SetWifi). */
@Composable
fun SetWifiScreen(
    state: InternetState,
    onBack: () -> Unit = {},
    onToggleWifi: (Boolean) -> Unit = {},
    onSelectWifiNetwork: (WifiNetworkEntry) -> Unit = {},
    onForgetWifi: (String) -> Unit = {},
    onScanWifi: () -> Unit = {},
    onOpenSavedNetworks: () -> Unit = {},
    onOpenNetworkPreferences: () -> Unit = {},
    onOpenCarrier: () -> Unit = {},
    onToggleMobileData: (Boolean) -> Unit = {},
    onOpenEsimManager: () -> Unit = {},
    onLaunchDeviceEntry: (DeviceSettingsEntry) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Internet", nav = HeaderNav.back(onBack))
        },
    ) {
        SettingsSwitchRow(
            title = "Wi-Fi",
            subtitle = "Find and connect to networks",
            checked = state.wifiEnabled,
            onCheckedChange = onToggleWifi,
            leading = { IconBadge(VibeIcons.Wifi) },
        )
        if (!state.wifiError.isNullOrBlank()) {
            VibeText(
                text = state.wifiError,
                style = VibeTheme.type.supporting,
                color = VibeTheme.colors.accent,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (state.wifiEnabled) {
            SectionLabel("Networks", top = 24.dp)
            state.wifiNetworks.forEach { net ->
                WifiNetworkRow(
                    network = net,
                    onClick = { onSelectWifiNetwork(net) },
                )
            }
            if (state.showProductionMobileRows && !state.connectedSsid.isNullOrBlank()) {
                ListRow(
                    title = "Forget ${state.connectedSsid}",
                    subtitle = "Disconnect and remove saved password",
                    leading = { IconBadge(VibeIcons.Trash) },
                    onClick = { onForgetWifi(state.connectedSsid) },
                )
            }
        }
        SettingsEntryRow(
            SettingsEntry(VibeIcons.Plus, "Add network", onClick = onScanWifi),
        )
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Archive,
                "Saved networks",
                "${state.savedNetworkCount} networks",
                onClick = onOpenSavedNetworks,
            ),
        )
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Gear,
                "Network preferences",
                "Turn on Wi-Fi automatically",
                onClick = onOpenNetworkPreferences,
            ),
        )
        SectionLabel("Mobile")
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.SimCard,
                if (state.showProductionMobileRows) state.simSummary else "Carrier",
                state.carrierDetail,
                onClick = onOpenCarrier,
            ),
        )
        SettingsSwitchRow(
            title = "Mobile data",
            subtitle = "Use data when Wi-Fi isn’t available",
            checked = state.mobileDataEnabled,
            onCheckedChange = onToggleMobileData,
        )
        if (state.showProductionMobileRows && state.hasEsimManager) {
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.SimCard,
                    "eSIM profiles",
                    "Download and switch eSIMs",
                    onClick = onOpenEsimManager,
                ),
            )
        }
        if (state.showProductionMobileRows && state.networkDeviceEntries.isNotEmpty()) {
            state.networkDeviceEntries.forEach { entry ->
                SettingsEntryRow(
                    SettingsEntry(
                        VibeIcons.SimCard,
                        entry.title,
                        entry.summary.orEmpty(),
                        onClick = { onLaunchDeviceEntry(entry) },
                    ),
                )
            }
        }
    }
}

/** One Wi-Fi network row (`S146`, 72 dp): name 19 sp + orange dot when connected, detail 14 sp muted. */
@Composable
private fun WifiNetworkRow(
    network: WifiNetworkEntry,
    onClick: () -> Unit,
) {
    val stateText = when {
        network.connected -> "Connected"
        network.secured -> "Secured"
        else -> "Open"
    }
    val label = (if (network.connected) "Connected to " else "Connect to ") + network.ssid
    ListRow(
        modifier = Modifier.semantics { contentDescription = label },
        height = 72.dp,
        onClick = onClick,
        leading = { IconBadge(VibeIcons.Wifi) },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeText(network.ssid, vibeTextStyle(19.sp))
            if (network.connected) AccentDot()
        }
        VibeText("$stateText · ${network.strengthLabel}", vibeTextStyle(14.sp), alpha = VibeAlpha.Muted)
    }
}

/** Settings › Connected devices (mockup SetConnected). */
@Composable
fun SetConnectedScreen(
    state: BluetoothState,
    onBack: () -> Unit = {},
    onForgetDevice: (BluetoothDeviceEntry) -> Unit = {},
    onScanDevices: () -> Unit = {},
    onPairDevice: (BluetoothDeviceEntry) -> Unit = {},
    onToggleBluetooth: (Boolean) -> Unit = {},
    onToggleNfc: (Boolean) -> Unit = {},
    onOpenNfc: (() -> Unit)? = null,
    onOpenCast: () -> Unit = {},
    onOpenPrinting: () -> Unit = {},
    onOpenQuickShare: () -> Unit = {},
    onOpenUsbPreferences: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Connected devices", nav = HeaderNav.back(onBack))
        },
    ) {
        SectionLabel("Saved devices", top = 8.dp)
        state.pairedDevices.forEach { dev ->
            val icon = when (dev.kind) {
                BluetoothDeviceEntry.DeviceKind.HEADPHONES -> VibeIcons.Headphones
                BluetoothDeviceEntry.DeviceKind.WATCH -> VibeIcons.Watch
                BluetoothDeviceEntry.DeviceKind.CAR -> VibeIcons.Car
                BluetoothDeviceEntry.DeviceKind.GENERIC -> VibeIcons.Bluetooth
            }
            SettingsEntryRow(
                SettingsEntry(icon, dev.name, dev.subtitle, onClick = { onForgetDevice(dev) }),
            )
        }
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Plus,
                "Pair new device",
                if (state.discovering) "Looking for nearby devices" else null,
                onClick = onScanDevices,
            ),
        )
        state.availableDevices.forEach { dev ->
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.Bluetooth,
                    dev.name,
                    "Tap to pair",
                    onClick = { onPairDevice(dev) },
                ),
            )
        }

        SectionLabel("Connection preferences")
        if (state.usbSummary != null) {
            SettingsEntryRow(
                SettingsEntry(VibeIcons.Zap, "USB", state.usbSummary, onClick = onOpenUsbPreferences),
            )
        }
        SettingsSwitchRow(
            title = "Bluetooth",
            subtitle = "Visible to nearby devices while settings is open",
            checked = state.enabled,
            onCheckedChange = onToggleBluetooth,
            leading = { IconBadge(VibeIcons.Bluetooth) },
        )
        if (state.hasNfcHardware) {
            SettingsSwitchRow(
                title = "NFC",
                subtitle = "Tap to pay and share",
                checked = state.nfcEnabled,
                onCheckedChange = onToggleNfc,
                onClick = onOpenNfc,
                leading = { IconBadge(VibeIcons.Nfc) },
            )
        }
        if (state.castSummary != null) {
            SettingsEntryRow(
                SettingsEntry(VibeIcons.Cast, "Cast", state.castSummary, onClick = onOpenCast),
            )
        }
        if (state.printingSummary != null) {
            SettingsEntryRow(
                SettingsEntry(VibeIcons.Printer, "Printing", state.printingSummary, onClick = onOpenPrinting),
            )
        }
        if (state.quickShareSummary != null) {
            SettingsEntryRow(
                SettingsEntry(VibeIcons.Share, "Quick Share", state.quickShareSummary, onClick = onOpenQuickShare),
            )
        }
    }
}
