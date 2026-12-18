package com.vibeos.ui.screens.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** The six round tiles of the shade, left to right. */
private val ShadeTileIds = listOf("wifi", "bt", "torch", "dnd", "rotate", "saver")

/** One notification card. [fresh] = unread (orange dot, announced as "new"). */
private data class ShadeNotice(
    val icon: ImageVector,
    val source: String,
    val fresh: Boolean,
    val title: String,
    val body: String,
    val route: Route,
)

private val ShadeNotices = listOf(
    ShadeNotice(VibeIcons.Message, "Messages · 9:02 AM", true, "Mom", "Bring the blue dish if you can", Route.MsgConversation),
    ShadeNotice(VibeIcons.PhoneMissed, "Phone · 2:05 PM", true, "Missed call from Maya", "Today, 2:05 PM", Route.PhoneCallDetails),
    ShadeNotice(VibeIcons.Calendar, "Calendar · Soon", false, "Design review", "3:30 – 4:30 PM · Studio, 2nd floor", Route.CalEvent),
    ShadeNotice(VibeIcons.AlarmClock, "Clock · Tomorrow", false, "Alarm tomorrow", "Wake up · 6:30 AM", Route.ClockAlarm),
)

/** Notification shade: clock, six round tiles, grabber, notifications (mockup PanelShade). */
@Composable
fun PanelShadeScreen(nav: Navigator) {
    var on by rememberSaveable(stateSaver = PanelIdSetSaver) { mutableStateOf(PanelTilesOnAtStart) }
    var cleared by rememberSaveable { mutableStateOf(false) }
    val now = rememberPanelNow()
    val margin = VibeTheme.dimens.pageMargin

    VibeScreen {
        // Clock and status, bottom-aligned, 40 from the top.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 40.dp, start = margin, end = margin),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                VibeText(now.panelTime(), vibeTextStyle(52.sp, FontWeight.ExtraLight, 1.em, tabularNumbers = true))
                VibeText(now.panelDate(), vibeTextStyle(15.sp), alpha = VibeAlpha.Quiet)
            }
            PanelStatus()
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 132.dp, start = margin, end = margin),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ShadeTileIds.forEach { id ->
                val tile = PanelTileById.getValue(id)
                ShadeTile(tile, checked = id in on, onFlip = { on = on.flip(id) })
            }
        }

        // Grabber: 48 x 28 target, 40 x 4 bar at Faint.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 204.dp)
                .size(width = 48.dp, height = 28.dp)
                .vibeClickable({ nav.go(Route.PanelExpanded) }, label = "Expand quick settings"),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(width = 40.dp, height = 4.dp)
                    .background(VibeTheme.colors.content.copy(alpha = VibeAlpha.Faint), RoundedCornerShape(2.dp)),
            )
        }

        // Notifications: 248 from the top to 120 from the bottom, scrolling, 12 apart.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 248.dp, bottom = 120.dp, start = margin, end = margin)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!cleared) {
                SectionLabel("Notifications", top = 0.dp, bottom = 8.dp)
                ShadeNotices.forEach { notice -> ShadeCard(notice, onClick = { nav.go(notice.route) }) }
            } else {
                VibeText(
                    text = "No notifications",
                    style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
                    alpha = VibeAlpha.Muted,
                    modifier = Modifier.padding(top = 40.dp),
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = margin, end = margin, bottom = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton("Manage", onClick = { nav.go(Route.SetNotifications) })
            if (!cleared) PillButton("Clear all", onClick = { cleared = true }, filled = true)
        }
    }
}

/** 56 round outlined tile, 22 glyph; when on, the 6 orange dot 7 above the inner bottom edge. */
@Composable
private fun ShadeTile(tile: PanelTile, checked: Boolean, onFlip: () -> Unit) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .vibeOutline(CircleShape)
            .toggleable(value = checked, role = Role.Button, onValueChange = { onFlip() })
            .semantics { contentDescription = tile.label },
        contentAlignment = Alignment.Center,
    ) {
        VibeIcon(tile.icon, 22.dp)
        if (checked) {
            // CSS bottom: 7px is measured from inside the 1.5 border.
            AccentDot(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 7.dp + VibeTheme.dimens.outline),
                size = 6.dp,
            )
        }
    }
}

/** Outlined card (radius 24, padding 16 / 18): 40 glyph, source line, title 17 sp, text 15 sp. */
@Composable
private fun ShadeCard(notice: ShadeNotice, onClick: () -> Unit) {
    val outline = VibeTheme.dimens.outline
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .vibeOutline(shape)
            .vibeClickable(onClick)
            .padding(horizontal = 18.dp + outline, vertical = 16.dp + outline),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconBadge(notice.icon, size = 40.dp, iconSize = 18.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val spoken = if (notice.fresh) "${notice.source}, new" else notice.source
            Row(
                modifier = Modifier
                    .alpha(VibeAlpha.Quiet)
                    .clearAndSetSemantics { contentDescription = spoken },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeText(notice.source, VibeTheme.type.meta)
                if (notice.fresh) AccentDot(size = 6.dp)
            }
            VibeText(notice.title, VibeTheme.type.bodyMedium)
            VibeText(notice.body, vibeTextStyle(15.sp), alpha = PanelTextAlpha)
        }
    }
}

@VibeScreenPreview
@Composable
private fun PanelShadePreview() = PreviewFrame { PanelShadeScreen(PreviewNavigator) }
