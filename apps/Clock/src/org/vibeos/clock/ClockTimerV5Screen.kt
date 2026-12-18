/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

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
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Keypad keys in grid order; the twelfth cell is the delete button. */
private val TimerKeys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "00", "0")

private val EntryDigitStyle = vibeTextStyle(56.sp, FontWeight.ExtraLight, 1.em, tabularNumbers = true)
private val KeyStyle = vibeTextStyle(26.sp)
private val RemainingStyle = vibeTextStyle(64.sp, FontWeight.ExtraLight, 1.em, tabularNumbers = true)

/** Track colour of the ring: rgba(244,236,219,0.25). */
private const val RingTrackAlpha = 0.25f

/**
 * Clock › Timer: keypad entry when idle, circular progress ring when running/paused
 * (mockup `ClockTimer.dc.html`).
 */
@Composable
fun ClockTimerV5Screen(
    entryDigits: String,
    timerState: TimerState,
    nowElapsedRealtime: Long,
    onAppendKey: (String) -> Unit = {},
    onDeleteDigit: () -> Unit = {},
    onStartTimer: () -> Unit = {},
    onCancelTimer: () -> Unit = {},
    onTogglePause: () -> Unit = {},
    onAddMinute: () -> Unit = {},
    onSelectTab: (ClockTab) -> Unit = {},
    onHome: () -> Unit = {},
    onSettings: () -> Unit = {},
) {
    VibeScreen {
        when (timerState) {
            TimerState.Idle -> {
                TimerEntryView(
                    entry = entryDigits,
                    onKey = onAppendKey,
                    onDelete = onDeleteDigit,
                    onStart = onStartTimer,
                )
            }
            is TimerState.Running -> {
                val remainingMs = timerState.remainingMillis(nowElapsedRealtime)
                val leftSec = ((remainingMs + 999L) / 1000L).toInt().coerceAtLeast(0)
                val totalSec = ((timerState.durationMillis + 999L) / 1000L).toInt().coerceAtLeast(1)
                TimerRunningView(
                    leftSeconds = leftSec,
                    totalSeconds = totalSec,
                    paused = false,
                    done = remainingMs == 0L,
                    onCancel = onCancelTimer,
                    onTogglePause = onTogglePause,
                    onAddMinute = onAddMinute,
                )
            }
            is TimerState.Paused -> {
                val leftSec = ((timerState.remainingMillis + 999L) / 1000L).toInt().coerceAtLeast(0)
                val totalSec = ((timerState.durationMillis + 999L) / 1000L).toInt().coerceAtLeast(1)
                TimerRunningView(
                    leftSeconds = leftSec,
                    totalSeconds = totalSec,
                    paused = true,
                    done = timerState.remainingMillis == 0L,
                    onCancel = onCancelTimer,
                    onTogglePause = onTogglePause,
                    onAddMinute = onAddMinute,
                )
            }
        }
        ClockHeader(onHome = onHome, onSettings = onSettings)
        ClockTabs(ClockTab.Timer, onSelectTab)
    }
}

@Composable
private fun TimerEntryView(
    entry: String,
    onKey: (String) -> Unit,
    onDelete: () -> Unit,
    onStart: () -> Unit,
) {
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
private fun TimerRunningView(
    leftSeconds: Int,
    totalSeconds: Int,
    paused: Boolean,
    done: Boolean,
    onCancel: () -> Unit,
    onTogglePause: () -> Unit,
    onAddMinute: () -> Unit,
) {
    val colors = VibeTheme.colors
    val frac = if (totalSeconds > 0) (leftSeconds.toFloat() / totalSeconds).coerceIn(0f, 1f) else 1f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 150.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
            // SVG ring, viewBox 0 0 300 300 rotated -90°: r 140 track (1.5) and orange arc (3, round caps).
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
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VibeText(AlarmSchedule.formatTimerCompact(leftSeconds), RemainingStyle)
                VibeText(
                    text = "of ${AlarmSchedule.formatTimerCompact(totalSeconds)}",
                    style = ClockCaptionStyle.withCssNormalLineHeight(),
                    alpha = VibeAlpha.Muted,
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
