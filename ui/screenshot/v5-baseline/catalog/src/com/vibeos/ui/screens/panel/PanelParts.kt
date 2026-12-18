package com.vibeos.ui.screens.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** CSS opacity 0.85 of the panel's status line and notification text (between Soft and Quiet). */
internal const val PanelTextAlpha = 0.85f

/**
 * One quick-settings tile: what it switches, its glyph, the detail line when on / off and,
 * for Internet and Bluetooth, the panel it opens instead of toggling.
 */
internal data class PanelTile(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val onText: String,
    val offText: String,
    val route: Route? = null,
)

/** Every tile, in the order of the mockups' `tiles` table. */
internal val PanelTiles = listOf(
    PanelTile("wifi", "Internet", VibeIcons.Wifi, "Home", "Off", Route.PanelInternet),
    PanelTile("bt", "Bluetooth", VibeIcons.Bluetooth, "Studio Buds", "Off", Route.PanelBluetooth),
    PanelTile("torch", "Torch", VibeIcons.Flashlight, "On", "Off"),
    PanelTile("dnd", "Do Not Disturb", VibeIcons.Moon, "On", "Off"),
    PanelTile("rotate", "Auto-rotate", VibeIcons.RotateCw, "On", "Off"),
    PanelTile("saver", "Battery Saver", VibeIcons.BatteryHalf, "On", "82%"),
    PanelTile("plane", "Airplane mode", VibeIcons.Plane, "On", "Off"),
    PanelTile("hotspot", "Hotspot", VibeIcons.Hotspot, "On", "Off"),
    PanelTile("loc", "Location", VibeIcons.MapPin, "On", "Off"),
    PanelTile("night", "Night Light", VibeIcons.Sun, "On until 7 AM", "Off"),
    PanelTile("rec", "Screen record", VibeIcons.Target, "Recording", "Start"),
    PanelTile("cast", "Cast", VibeIcons.Cast, "Connected", "Not connected"),
)

internal val PanelTileById: Map<String, PanelTile> = PanelTiles.associateBy { it.id }

/** Tiles that are on when the panel opens (the mockups' `sw` state). */
internal val PanelTilesOnAtStart = setOf("wifi", "bt", "loc")

/** Saves a set / list of tile ids across configuration changes. */
internal val PanelIdSetSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })
internal val PanelIdListSaver = listSaver<List<String>, String>(save = { it }, restore = { it })

/** The set with [id] switched: removed if present, added if not. */
internal fun Set<String>.flip(id: String): Set<String> = if (id in this) this - id else this + id

private val PanelTimeFormat = DateTimeFormatter.ofPattern("h:mm", Locale.US)
private val PanelDateFormat = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

/** The live clock of the panel, refreshed every 15 s like the mockup's timer. */
@Composable
internal fun rememberPanelNow(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = LocalDateTime.now()
        }
    }
    return now
}

/** "9:41" — hour and minutes without AM / PM. */
internal fun LocalDateTime.panelTime(): String = format(PanelTimeFormat)

/** "Thu, Dec 17". */
internal fun LocalDateTime.panelDate(): String = format(PanelDateFormat)

/** Status at the top right of the panel: Wi-Fi 16, battery 18, "82%", 14 sp, all at 0.85. */
@Composable
internal fun PanelStatus(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.alpha(PanelTextAlpha),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.Wifi, 16.dp)
        VibeIcon(VibeIcons.BatteryHalf, 18.dp)
        VibeText("82%", vibeTextStyle(14.sp))
    }
}

/**
 * The Internet / Bluetooth sheet: 16 from the sides, 40 from the bottom, outlined with radius 32,
 * at most 760 tall. A 52 round glyph and 28 sp title on top, [content] rows 4 apart, then
 * Settings (outlined) and Done (filled).
 */
@Composable
internal fun PanelDialog(
    icon: ImageVector,
    title: String,
    onSettings: () -> Unit,
    onDone: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val outline = VibeTheme.dimens.outline
    val shape = RoundedCornerShape(32.dp)
    VibeScreen {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = 40.dp)
                .fillMaxWidth()
                .heightIn(max = 760.dp)
                .background(VibeTheme.colors.background, shape)
                .vibeOutline(shape)
                .semantics { paneTitle = title }
                // CSS padding 24 20 20 sits inside the 1.5 border.
                .padding(start = 20.dp + outline, end = 20.dp + outline, top = 24.dp + outline, bottom = 20.dp + outline),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconBadge(icon, size = 52.dp, iconSize = 22.dp)
                VibeText(
                    text = title,
                    style = vibeTextStyle(28.sp, FontWeight.ExtraLight),
                    modifier = Modifier.semantics { heading() },
                )
            }
            content()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PillButton("Settings", onClick = onSettings)
                PillButton("Done", onClick = onDone, filled = true)
            }
        }
    }
}

/**
 * A network or device in a [PanelDialog]: 64 tall, 40 round glyph (16), name 17 sp with the
 * 7 orange dot when it is the live one, detail 13 sp Muted. Tapping it picks / toggles it.
 */
@Composable
internal fun PanelPickRow(
    icon: ImageVector,
    name: String,
    detail: String,
    live: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    ListRow(
        modifier = Modifier.semantics { contentDescription = label },
        height = 64.dp,
        onClick = onClick,
        leading = { IconBadge(icon, size = 40.dp, iconSize = 16.dp) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeTextLine(name, VibeTheme.type.bodyMedium)
                if (live) AccentDot(size = 7.dp)
            }
            VibeText(detail, VibeTheme.type.meta, alpha = VibeAlpha.Muted)
        }
    }
}
