package com.vibeos.ui.screens.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay

/** Keypad keys in grid order; the twelfth cell is the delete button. */
private val TimerKeys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "00", "0")

private val EntryDigitStyle = vibeTextStyle(56.sp, FontWeight.ExtraLight, 1.em, tabularNumbers = true)
private val KeyStyle = vibeTextStyle(26.sp)
private val RemainingStyle = vibeTextStyle(64.sp, FontWeight.ExtraLight, 1.em, tabularNumbers = true)

/** Track colour of the ring: rgba(244,236,219,0.25). */
private const val RingTrackAlpha = 0.25f

/** 1:05:00 / 5:00 — hours only when there are some. */
private fun formatTimer(s: Int): String {
    val h = s / 3600
    val m = (s % 3600) / 60
    val x = s % 60
    val head = if (h > 0) "$h:${m.toString().padStart(2, '0')}" else "$m"
    return "$head:${x.toString().padStart(2, '0')}"
}

/** Clock › Timer: keypad entry, then the running ring (mockup ClockTimer). */
@Composable
fun ClockTimerScreen(nav: Navigator) {
    var entry by rememberSaveable { mutableStateOf("500") }
    var running by rememberSaveable { mutableStateOf(false) }
    var paused by rememberSaveable { mutableStateOf(false) }
    var total by rememberSaveable { mutableIntStateOf(0) }
    var left by rememberSaveable { mutableIntStateOf(0) }
    var done by rememberSaveable { mutableStateOf(false) }

    // One tick a second while running; a paused tick changes nothing.
    LaunchedEffect(running) {
        if (running) {
            while (true) {
                delay(1000)
                if (!paused && left > 0) {
                    left -= 1
                    done = left == 0
                }
            }
        }
    }

    VibeScreen {
        if (!running) {
            TimerEntry(
                entry = entry,
                onKey = { k ->
                    val next = (entry + k).trimStart('0')
                    if (next.length <= 6) entry = next
                },
                onDelete = { entry = entry.dropLast(1) },
                onStart = {
                    val d = entry.padStart(6, '0')
                    val t = d.substring(0, 2).toInt() * 3600 + d.substring(2, 4).toInt() * 60 + d.substring(4, 6).toInt()
                    if (t > 0) {
                        total = t; left = t; paused = false; running = true
                    }
                },
            )
        } else {
            TimerRunning(
                left = left,
                total = total,
                paused = paused,
                done = done,
                onCancel = { running = false; paused = false; done = false },
                onTogglePause = { paused = !paused },
                onAddMinute = { left += 60; total += 60; done = false },
            )
        }
        ClockHeader(nav)
        ClockTabs(Route.ClockTimer, nav)
    }
}

@Composable
private fun TimerEntry(entry: String, onKey: (String) -> Unit, onDelete: () -> Unit, onStart: () -> Unit) {
    val d = entry.padStart(6, '0')
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 124.dp, start = VibeTheme.dimens.pageMargin, end = VibeTheme.dimens.pageMargin),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // hh h mm m ss s, on one baseline; each unit has 8 after it.
        Row(
            modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "Timer length" },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(d.substring(0, 2) to "h", d.substring(2, 4) to "m", d.substring(4, 6) to "s").forEach { (digits, unit) ->
                VibeText(digits, EntryDigitStyle, Modifier.alignByBaseline())
                VibeText(unit, ClockPeriodStyle, Modifier.alignByBaseline().padding(end = 8.dp))
            }
        }
        // 3-column keypad, 304 wide, 14 between rows.
        Column(Modifier.width(304.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            (TimerKeys + null).chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { key ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            if (key != null) {
                                CircleButton(onClick = { onKey(key) }, contentDescription = null, size = 72.dp) {
                                    VibeText(key, KeyStyle)
                                }
                            } else {
                                CircleIconButton(
                                    icon = VibeIcons.Backspace,
                                    contentDescription = "Delete digit",
                                    onClick = onDelete,
                                    size = 72.dp,
                                    iconSize = 26.dp,
                                    outlined = false,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (entry.isNotEmpty()) {
            CircleIconButton(VibeIcons.Play, "Start timer", onStart, size = 76.dp, iconSize = 28.dp, filled = true)
        }
    }
}

@Composable
private fun TimerRunning(
    left: Int,
    total: Int,
    paused: Boolean,
    done: Boolean,
    onCancel: () -> Unit,
    onTogglePause: () -> Unit,
    onAddMinute: () -> Unit,
) {
    val colors = VibeTheme.colors
    val frac = if (total > 0) left.toFloat() / total else 1f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 150.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
            // The SVG ring, viewBox 0 0 300 300 rotated -90°: r 140 track (1.5) and the
            // orange arc (3, round caps) whose length is the time left.
            Canvas(Modifier.fillMaxSize()) {
                val r = 140.dp.toPx()
                val c = Offset(size.width / 2, size.height / 2)
                rotate(-90f) {
                    drawCircle(
                        color = colors.content.copy(alpha = RingTrackAlpha),
                        radius = r,
                        center = c,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                    if (frac > 0f) {
                        drawArc(
                            color = colors.accent,
                            startAngle = 0f,
                            sweepAngle = 360f * frac,
                            useCenter = false,
                            topLeft = Offset(c.x - r, c.y - r),
                            size = Size(r * 2, r * 2),
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VibeText(formatTimer(left), RemainingStyle)
                VibeText("of ${formatTimer(total)}", ClockCaptionStyle, alpha = VibeAlpha.Muted)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(VibeIcons.Trash, "Delete timer", onCancel, size = 56.dp, iconSize = 22.dp)
            CircleIconButton(
                icon = if (paused) VibeIcons.Play else VibeIcons.Pause,
                contentDescription = if (paused) "Resume" else "Pause",
                onClick = onTogglePause,
                size = 76.dp,
                iconSize = 28.dp,
                filled = true,
            )
            PillButton("+1:00", onAddMinute, height = 56.dp, contentPadding = PaddingValues(horizontal = 18.dp))
        }
        if (done) {
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccentDot()
                VibeText("Time’s up", VibeTheme.type.label)
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun ClockTimerPreview() = PreviewFrame { ClockTimerScreen(PreviewNavigator) }
