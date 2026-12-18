package com.vibeos.ui.screens.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Tiles in use when the editor opens, in order; the rest are spare. */
private val EditUsedAtStart = listOf("wifi", "bt", "torch", "dnd", "rotate", "saver", "plane", "hotspot")
private val EditSpareAtStart = listOf("loc", "night", "rec", "cast")

/** Four tiles per row in both grids. */
private const val EditColumns = 4

/** Edit tiles: tap a tile in use to remove it, a spare one to add it (mockup PanelEdit). */
@Composable
fun PanelEditScreen(nav: Navigator) {
    var used by rememberSaveable(stateSaver = PanelIdListSaver) { mutableStateOf(EditUsedAtStart) }
    var spare by rememberSaveable(stateSaver = PanelIdListSaver) { mutableStateOf(EditSpareAtStart) }
    val muted = vibeTextStyle(13.sp, lineHeight = 1.45.em)

    ListScreen(
        header = {
            ScreenHeader(
                title = "Edit tiles",
                nav = HeaderNav.back({ nav.back(Route.PanelExpanded) }),
            ) {
                PillButton("Done", onClick = { nav.back(Route.PanelExpanded) }, filled = true)
            }
        },
    ) {
        SectionLabel("In use · tap to remove", top = 8.dp)
        EditGrid(used, inUse = true) { id ->
            used = used - id
            spare = spare + id
        }
        SectionLabel("Tap to add", top = 20.dp)
        EditGrid(spare, inUse = false) { id ->
            spare = spare - id
            used = used + id
        }
        if (spare.isEmpty()) {
            VibeText("All tiles are in use", vibeTextStyle(15.sp, lineHeight = 1.45.em), alpha = VibeAlpha.Muted)
        }
        VibeText(
            text = "Tiles are shown in this order when you pull down from the top of the screen.",
            style = muted,
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(top = 20.dp),
        )
    }
}

/** Grid of four columns, rows 18 apart, padding 8 top / 16 bottom, each tile centred in its cell. */
@Composable
private fun EditGrid(ids: List<String>, inUse: Boolean, onMove: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        ids.chunked(EditColumns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { id ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                        EditTile(PanelTileById.getValue(id), inUse, onClick = { onMove(id) })
                    }
                }
                repeat(EditColumns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * 60 round outlined tile (22 glyph) with the 22 cream badge (black 12 × or +) 4 outside its
 * top-right inner corner, and the 12 sp label (at most 76 wide) 8 below.
 */
@Composable
private fun EditTile(tile: PanelTile, inUse: Boolean, onClick: () -> Unit) {
    val colors = VibeTheme.colors
    // CSS top / right: -4px are measured from inside the 1.5 border.
    val badgeShift = 4.dp - VibeTheme.dimens.outline
    Column(
        modifier = Modifier.vibeClickable(onClick, label = (if (inUse) "Remove " else "Add ") + tile.label),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(60.dp).vibeOutline(CircleShape), contentAlignment = Alignment.Center) {
            VibeIcon(tile.icon, 22.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = badgeShift, y = -badgeShift)
                    .size(22.dp)
                    .background(colors.content, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                VibeIcon(if (inUse) VibeIcons.CloseBold else VibeIcons.PlusBold, 12.dp, tint = colors.onContent)
            }
        }
        VibeText(
            text = tile.label,
            style = VibeTheme.type.caption,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 76.dp),
        )
    }
}

@VibeScreenPreview
@Composable
private fun PanelEditPreview() = PreviewFrame { PanelEditScreen(PreviewNavigator) }
