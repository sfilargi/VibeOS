package com.vibeos.ui.screens.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.LevelSlider
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Quick settings: clock, brightness, twelve tiles, now playing, edit / settings / power (mockup PanelExpanded). */
@Composable
fun PanelExpandedScreen(nav: Navigator) {
    var on by rememberSaveable(stateSaver = PanelIdSetSaver) { mutableStateOf(PanelTilesOnAtStart) }
    var brightness by rememberSaveable { mutableIntStateOf(70) }
    val now = rememberPanelNow()
    val margin = VibeTheme.dimens.pageMargin
    val outline = VibeTheme.dimens.outline

    VibeScreen {
        // Clock (34 sp) and date on one baseline, status at the right; 40 from the top.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 40.dp, start = margin, end = margin),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VibeText(
                    text = now.panelTime(),
                    style = vibeTextStyle(34.sp, FontWeight.ExtraLight, tabularNumbers = true),
                    modifier = Modifier.alignByBaseline(),
                )
                VibeText(
                    text = now.panelDate(),
                    style = vibeTextStyle(15.sp),
                    alpha = VibeAlpha.Quiet,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            PanelStatus()
        }

        // Brightness: padding 16 top / 12 bottom, label and level 8 apart; 84 from the top.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 84.dp, start = margin, end = margin)
                .padding(top = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VibeText("Brightness", VibeTheme.type.bodySmall)
            LevelSlider(value = brightness, onValueChange = { brightness = it }, contentDescription = "Brightness")
        }

        // Tiles: two columns, 10 apart; 204 from the top.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 204.dp, start = margin, end = margin),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PanelTiles.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { tile ->
                        WideTile(
                            tile = tile,
                            checked = tile.id in on,
                            onFlip = { on = on.flip(tile.id) },
                            onOpen = { route -> nav.go(route) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Now playing: outlined card, radius 24, padding 14 / 16; 676 from the top.
        val cardShape = RoundedCornerShape(24.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 676.dp, start = margin, end = margin)
                .vibeOutline(cardShape)
                .padding(horizontal = 16.dp + outline, vertical = 14.dp + outline),
            horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(VibeIcons.Music)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                VibeText("Rain on leaves", VibeTheme.type.label)
                VibeText("Sleep sounds · Studio Buds", VibeTheme.type.meta, alpha = VibeAlpha.Soft)
            }
            CircleIconButton(VibeIcons.SkipBack, "Previous", onClick = {}, size = 40.dp, iconSize = 16.dp)
            CircleIconButton(VibeIcons.Pause, "Pause", onClick = {}, size = 44.dp, iconSize = 18.dp, filled = true)
            CircleIconButton(VibeIcons.SkipForward, "Next", onClick = {}, size = 40.dp, iconSize = 16.dp)
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = margin, end = margin, bottom = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(VibeIcons.Pen, "Edit tiles", onClick = { nav.go(Route.PanelEdit) })
            // Page dots: this page filled, the next one outlined.
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).background(VibeTheme.colors.content, CircleShape))
                Box(Modifier.size(8.dp).vibeOutline(CircleShape))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap)) {
                CircleIconButton(VibeIcons.Gear, "Settings", onClick = { nav.go(Route.SetMain) })
                CircleIconButton(VibeIcons.Power, "Power menu", onClick = { nav.go(Route.PanelPower) })
            }
        }
    }
}

/**
 * 64 tall outlined pill tile (padding 10 left / 14 right): 40 round glyph, label 15 sp, detail
 * 12 sp at Soft with the 6 orange dot when on. Internet and Bluetooth open their panel; the
 * others switch.
 */
@Composable
private fun WideTile(
    tile: PanelTile,
    checked: Boolean,
    onFlip: () -> Unit,
    onOpen: (Route) -> Unit,
    modifier: Modifier = Modifier,
) {
    val outline = VibeTheme.dimens.outline
    val shape = RoundedCornerShape(32.dp)
    val detail = if (checked) tile.onText else tile.offText
    val route = tile.route
    val action = if (route != null) {
        Modifier.vibeClickable({ onOpen(route) }, label = "${tile.label}, $detail")
    } else {
        Modifier.toggleable(value = checked, role = Role.Button, onValueChange = { onFlip() })
    }
    Row(
        modifier = modifier
            .height(64.dp)
            .clip(shape)
            .vibeOutline(shape)
            .then(action)
            .padding(start = 10.dp + outline, end = 14.dp + outline),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(tile.icon, size = 40.dp, iconSize = 18.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            VibeTextLine(tile.label, vibeTextStyle(15.sp))
            // CSS opacity 0.75 is on the whole line, dot included.
            Row(
                modifier = Modifier.alpha(VibeAlpha.Soft),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (checked) AccentDot(size = 6.dp)
                VibeTextLine(detail, VibeTheme.type.caption)
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun PanelExpandedPreview() = PreviewFrame { PanelExpandedScreen(PreviewNavigator) }
