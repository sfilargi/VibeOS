package com.vibeos.ui.screens.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.SwipeDirection
import com.vibeos.ui.components.SwipeTrack
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay
import java.time.LocalTime

/**
 * The current time as the lock and home screens show it: 12-hour, no AM/PM ("9:41"),
 * refreshed every second like the mockups' script.
 */
@Composable
internal fun rememberClockText(): String {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = LocalTime.now()
        }
    }
    val hour = now.hour % 12
    return "${if (hour == 0) 12 else hour}:${now.minute.toString().padStart(2, '0')}"
}

/** The live clock, centred across the page. */
@Composable
internal fun LiveClock(style: TextStyle, modifier: Modifier = Modifier) {
    VibeText(
        text = rememberClockText(),
        style = style,
        modifier = modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
}

/**
 * One centred glance line: an icon, a fact and a quieter detail (Soft), e.g.
 * "☁ 54° Partly cloudy". [style] carries tabular numbers (the mockups set them on the numbers;
 * the other words have no digits, so one style serves the whole line).
 */
@Composable
internal fun GlanceLine(
    icon: ImageVector,
    iconSize: Dp,
    gap: Dp,
    style: TextStyle,
    text: String,
    detail: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(icon, iconSize)
        VibeText(text, style)
        VibeText(detail, style, alpha = VibeAlpha.Soft)
    }
}

private data class LockNotice(val icon: ImageVector, val count: String, val what: String)

private val LockNotices = listOf(
    LockNotice(VibeIcons.PhoneMissed, "2", "missed calls"),
    LockNotice(VibeIcons.Message, "5", "unread messages"),
)

/** Lock-screen text: 18 / 24, 300, tabular numbers. */
private val LockLine: TextStyle = vibeTextStyle(18.sp, FontWeight.Light, 24.sp, tabularNumbers = true)

/** Clock (top 96), weather (212) and what is waiting (252): the top of both lock screens. */
@Composable
internal fun BoxScope.LockGlance() {
    LiveClock(VibeTheme.type.clockHero, Modifier.align(Alignment.TopStart).padding(top = 96.dp))
    GlanceLine(
        icon = VibeIcons.CloudSun,
        iconSize = 22.dp,
        gap = 10.dp,
        style = LockLine,
        text = "54°",
        detail = "Partly cloudy",
        modifier = Modifier.align(Alignment.TopStart).padding(top = 212.dp),
    )
    Row(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(top = 252.dp)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LockNotices.forEach { notice ->
            Row(
                modifier = Modifier.clearAndSetSemantics { contentDescription = "${notice.count} ${notice.what}" },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeIcon(notice.icon, 20.dp)
                VibeText(notice.count, LockLine)
            }
        }
    }
}

/** Torch (swipe left) and camera (swipe right): two 174 x 60 grooves, 48 above the bottom. */
@Composable
internal fun BoxScope.LockShortcuts() {
    BottomFloating(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SwipeTrack(
                direction = SwipeDirection.Left,
                length = 174.dp,
                goalIcon = VibeIcons.Flashlight,
                contentDescription = "Swipe left to turn on the torch",
                knobSize = 48.dp,
                goalIconSize = 22.dp,
            )
            SwipeTrack(
                direction = SwipeDirection.Right,
                length = 174.dp,
                goalIcon = VibeIcons.Camera,
                contentDescription = "Swipe right to open the camera",
                knobSize = 48.dp,
                goalIconSize = 22.dp,
            )
        }
    }
}
