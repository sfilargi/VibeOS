/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private val StopwatchStyle = vibeTextStyle(76.sp, FontWeight.ExtraLight, 1.em, (-1).sp, tabularNumbers = true)
private val SideLabelStyle = vibeTextStyle(15.sp)
private val LapStyle = vibeTextStyle(17.sp, tabularNumbers = true)

/**
 * Clock › Stopwatch (mockup `ClockStopwatch.dc.html`).
 */
@Composable
fun ClockStopwatchV5Screen(
    elapsedMillis: Long,
    running: Boolean,
    laps: List<Long>,
    onToggleStartPause: () -> Unit = {},
    onLapOrReset: () -> Unit = {},
    onSelectTab: (ClockTab) -> Unit = {},
    onHome: () -> Unit = {},
    onSettings: () -> Unit = {},
) {
    val d = VibeTheme.dimens
    val lapTextStyle = LapStyle.withCssNormalLineHeight()

    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 140.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            VibeText(AlarmSchedule.formatStopwatchCompact(elapsedMillis), StopwatchStyle)
            Row(
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleButton(
                    onClick = onLapOrReset,
                    contentDescription = if (running) "Lap" else "Reset",
                    size = 64.dp,
                ) {
                    VibeText(if (running) "Lap" else "Reset", SideLabelStyle)
                }
                CircleIconButton(
                    icon = if (running) VibeIcons.Pause else VibeIcons.Play,
                    contentDescription = if (running) "Pause" else "Start",
                    onClick = onToggleStartPause,
                    size = 80.dp,
                    iconSize = 30.dp,
                    filled = true,
                )
                Spacer(Modifier.width(64.dp))
            }
        }

        // Laps: scrolls between 380 from the top and 120 from the bottom.
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = 380.dp, bottom = 120.dp, start = d.pageMargin, end = d.pageMargin)
                .verticalScroll(rememberScrollState()),
        ) {
            laps.forEachIndexed { i, t ->
                val previous = laps.getOrElse(i + 1) { 0L }
                // 56 rows (content-box, so the hairline is under the 56).
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp + d.divider)
                        .bottomDivider()
                        .padding(bottom = d.divider),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VibeText("Lap ${laps.size - i}", lapTextStyle, Modifier.weight(1f), alpha = VibeAlpha.Muted)
                    VibeText(
                        "+${AlarmSchedule.formatStopwatchCompact(t - previous)}",
                        lapTextStyle,
                        Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                    )
                    VibeText(
                        AlarmSchedule.formatStopwatchCompact(t),
                        lapTextStyle,
                        Modifier.weight(1f),
                        textAlign = TextAlign.End,
                    )
                }
            }
        }

        ClockHeader(onHome = onHome, onSettings = onSettings)
        ClockTabs(ClockTab.Stopwatch, onSelectTab)
    }
}
