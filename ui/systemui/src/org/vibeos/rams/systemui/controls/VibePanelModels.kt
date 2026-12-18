/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.controls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import kotlin.math.floor

/** Pages navigated inside the VibeOS v5 Quick Settings / Notification Shade panel. */
enum class VibePanelPage {
    Shade,
    Expanded,
    Edit,
    Internet,
    Bluetooth,
}

/**
 * Computes the exact CSS Values 4 snapped border width in [Dp] matching `Modifier.vibeOutline`
 * (`floor(px)` for `px >= 1f`, `1f` for `0 < px < 1f`). Adding this inset to inner padding
 * reproduces CSS `box-sizing: border-box` without the +1 px rounding drift at DPR 3 (`1.5 dp`
 * = `4.5 px` -> `4 px`, not `5 px`).
 */
@Composable
internal fun snappedOutlineInset(width: Dp = VibeTheme.dimens.outline): Dp {
    val density = LocalDensity.current
    val rawPx = with(density) { width.toPx() }
    val snappedPx = when {
        rawPx <= 0f -> 0f
        rawPx < 1f -> 1f
        else -> floor(rawPx)
    }
    return with(density) { snappedPx.toDp() }
}

/** One quick-settings tile descriptor in the VibeOS v5 panel catalog. */
@Immutable
data class VibePanelTileSpec(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val defaultOnText: String,
    val defaultOffText: String,
    val opensDialog: VibePanelPage? = null,
)

/** Live rendered tile snapshot (real OS state + subtitle). */
@Immutable
data class VibePanelTileState(
    val spec: VibePanelTileSpec,
    val active: Boolean,
    val detail: String,
    val enabled: Boolean = true,
)

/** One notification card displayed in [VibePanelShadeScreen] (mockup `PanelShade`). */
@Immutable
data class VibePanelNotice(
    val id: String,
    val icon: ImageVector,
    val source: String,
    val fresh: Boolean,
    val title: String,
    val body: String,
)

/** Active media playback snapshot for the Now Playing card in [VibePanelExpandedScreen]. */
@Immutable
data class VibePanelMedia(
    val title: String,
    val subtitle: String,
    val playing: Boolean = true,
)

/** One Wi-Fi network row in [VibePanelInternetDialog] (mockup `PanelInternet`). */
@Immutable
data class VibeInternetNetwork(
    val id: String,
    val name: String,
    val detail: String,
    val connected: Boolean,
)

/** One saved Bluetooth device row in [VibePanelBluetoothDialog] (mockup `PanelBluetooth`). */
@Immutable
data class VibeBluetoothDevice(
    val address: String,
    val name: String,
    val detail: String,
    val icon: ImageVector,
    val connected: Boolean,
)

/** Canonical VibeOS v5 Quick Settings tile catalog matching `PanelParts.kt` (`PanelExpanded.dc.html`). */
object VibePanelCatalog {
    const val TILE_WIFI = "wifi"
    const val TILE_BT = "bt"
    const val TILE_TORCH = "torch"
    const val TILE_DND = "dnd"
    const val TILE_ROTATE = "rotate"
    const val TILE_SAVER = "saver"
    const val TILE_PLANE = "plane"
    const val TILE_HOTSPOT = "hotspot"
    const val TILE_LOC = "loc"
    const val TILE_NIGHT = "night"
    const val TILE_REC = "rec"
    const val TILE_CAST = "cast"

    val ALL_TILES: List<VibePanelTileSpec> = listOf(
        VibePanelTileSpec(TILE_WIFI, "Internet", VibeIcons.Wifi, "Connected", "Off", VibePanelPage.Internet),
        VibePanelTileSpec(TILE_BT, "Bluetooth", VibeIcons.Bluetooth, "On", "Off", VibePanelPage.Bluetooth),
        VibePanelTileSpec(TILE_TORCH, "Torch", VibeIcons.Flashlight, "On", "Off"),
        VibePanelTileSpec(TILE_DND, "Do Not Disturb", VibeIcons.Moon, "On", "Off"),
        VibePanelTileSpec(TILE_ROTATE, "Auto-rotate", VibeIcons.RotateCw, "On", "Off"),
        VibePanelTileSpec(TILE_SAVER, "Battery Saver", VibeIcons.BatteryHalf, "On", "Off"),
        VibePanelTileSpec(TILE_PLANE, "Airplane mode", VibeIcons.Plane, "On", "Off"),
        VibePanelTileSpec(TILE_HOTSPOT, "Hotspot", VibeIcons.Hotspot, "On", "Off"),
        VibePanelTileSpec(TILE_LOC, "Location", VibeIcons.MapPin, "On", "Off"),
        VibePanelTileSpec(TILE_NIGHT, "Night Light", VibeIcons.Sun, "On", "Off"),
        VibePanelTileSpec(TILE_REC, "Screen record", VibeIcons.Target, "Recording", "Start"),
        VibePanelTileSpec(TILE_CAST, "Cast", VibeIcons.Cast, "Connected", "Not connected"),
    )

    val TILE_BY_ID: Map<String, VibePanelTileSpec> = ALL_TILES.associateBy { it.id }

    val DEFAULT_SHADE_IDS: List<String> = listOf(
        TILE_WIFI, TILE_BT, TILE_TORCH, TILE_DND, TILE_ROTATE, TILE_SAVER,
    )

    val DEFAULT_EDIT_USED_IDS: List<String> = listOf(
        TILE_WIFI, TILE_BT, TILE_TORCH, TILE_DND, TILE_ROTATE, TILE_SAVER, TILE_PLANE, TILE_HOTSPOT,
    )

    val DEFAULT_EDIT_SPARE_IDS: List<String> = listOf(
        TILE_LOC, TILE_NIGHT, TILE_REC, TILE_CAST,
    )
}
