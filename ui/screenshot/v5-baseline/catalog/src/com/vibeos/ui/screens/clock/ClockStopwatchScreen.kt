package com.vibeos.ui.screens.clock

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay

private val StopwatchStyle = vibeTextStyle(76.sp, FontWeight.ExtraLight, 1.em, (-1).sp, tabularNumbers = true)
private val SideLabelStyle = vibeTextStyle(15.sp)
private val LapStyle = vibeTextStyle(17.sp, tabularNumbers = true)

/** 1:24.36 / 8.12 — minutes only when there are some, then hundredths. */
private fun formatStopwatch(t: Long): String {
    val m = t / 60000
    val s = (t % 60000) / 1000
    val c = (t % 1000) / 10
    val head = if (m > 0) "$m:${s.toString().padStart(2, '0')}" else "$s"
    return "$head.${c.toString().padStart(2, '0')}"
}

/** Clock › Stopwatch (mockup ClockStopwatch). */
@Composable
fun ClockStopwatchScreen(nav: Navigator) {
    val d = VibeTheme.dimens
    var running by rememberSaveable { mutableStateOf(false) }
    var base by rememberSaveable { mutableLongStateOf(84360L) }
    var startAt by rememberSaveable { mutableLongStateOf(0L) }
    var laps by rememberSaveable { mutableStateOf(listOf(84360L, 57120L, 28940L)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Redraw every 50 ms while running.
    LaunchedEffect(running) {
        if (running) {
            while (true) {
                now = System.currentTimeMillis()
                delay(50)
            }
        }
    }

    fun elapsed(at: Long): Long = base + if (running) at - startAt else 0L

    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 140.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            VibeText(formatStopwatch(elapsed(now)), StopwatchStyle)
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleButton(
                    onClick = {
                        if (running) {
                            laps = listOf(elapsed(System.currentTimeMillis())) + laps
                        } else {
                            base = 0L
                            laps = emptyList()
                        }
                    },
                    contentDescription = null,
                    size = 64.dp,
                ) {
                    VibeText(if (running) "Lap" else "Reset", SideLabelStyle)
                }
                CircleIconButton(
                    icon = if (running) VibeIcons.Pause else VibeIcons.Play,
                    contentDescription = if (running) "Pause" else "Start",
                    onClick = {
                        val t = System.currentTimeMillis()
                        if (running) {
                            base = elapsed(t)
                            running = false
                        } else {
                            startAt = t
                            now = t
                            running = true
                        }
                    },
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
                    VibeText("Lap ${laps.size - i}", LapStyle, Modifier.weight(1f), alpha = VibeAlpha.Muted)
                    VibeText("+${formatStopwatch(t - previous)}", LapStyle, Modifier.weight(1f), textAlign = TextAlign.Center)
                    VibeText(formatStopwatch(t), LapStyle, Modifier.weight(1f), textAlign = TextAlign.End)
                }
            }
        }

        ClockHeader(nav)
        ClockTabs(Route.ClockStopwatch, nav)
    }
}

@VibeScreenPreview
@Composable
private fun ClockStopwatchPreview() = PreviewFrame { ClockStopwatchScreen(PreviewNavigator) }
