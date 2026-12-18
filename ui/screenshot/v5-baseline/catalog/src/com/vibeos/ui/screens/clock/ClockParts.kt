package com.vibeos.ui.screens.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SegmentedTabs
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The clock's five sections, in the order of the bottom tabs. */
private val ClockSections = listOf(
    Route.ClockAlarm to "Alarm",
    Route.ClockWorld to "Clock",
    Route.ClockTimer to "Timer",
    Route.ClockStopwatch to "Stopwatch",
    Route.ClockBedtime to "Bedtime",
)

/** S25: 14 sp, 300, no line height (shown at Muted). */
internal val ClockCaptionStyle: TextStyle = vibeTextStyle(14.sp)

/** S42: the AM / PM after a time, 18 sp, 300. */
internal val ClockPeriodStyle: TextStyle = vibeTextStyle(18.sp)

/** S47: a city name, 19 sp, 300, no line height. */
internal val ClockNameStyle: TextStyle = vibeTextStyle(19.sp)

/** CSS `opacity: 0.85` on the clock's quiet prose lines (not one of the VibeAlpha roles). */
internal const val ClockProseAlpha = 0.85f

/** Header of the clock's main sections: Home, "Clock", settings. */
@Composable
internal fun ClockHeader(nav: Navigator) {
    ScreenHeader(title = "Clock", nav = HeaderNav.home { nav.back(Route.Home) }) {
        CircleIconButton(VibeIcons.MoreVertical, "Clock settings", { nav.go(Route.ClockSettings) })
    }
}

/** The bottom bar with the clock's sections; [current] is the filled one. */
@Composable
internal fun BoxScope.ClockTabs(current: Route, nav: Navigator) {
    BottomFloating {
        BottomBar {
            SegmentedTabs(
                items = ClockSections.map { it.second },
                selectedIndex = ClockSections.indexOfFirst { it.first == current },
                onSelect = { i ->
                    val to = ClockSections[i].first
                    if (to != current) nav.switchTo(to)
                },
                modifier = Modifier.semantics { contentDescription = "Clock sections" },
            )
        }
    }
}

/** A time and its AM / PM on one baseline (S83 and its variants). */
@Composable
internal fun TimeWithPeriod(
    time: String,
    period: String,
    timeStyle: TextStyle,
    modifier: Modifier = Modifier,
    periodStyle: TextStyle = ClockPeriodStyle,
    gap: Dp = 6.dp,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
        VibeText(time, timeStyle, Modifier.alignByBaseline())
        VibeText(period, periodStyle, Modifier.alignByBaseline())
    }
}

private val DayNames = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
private val DayLetterStyle = vibeTextStyle(15.sp)

/** "Repeat on": seven 42 round day buttons, spread across the width; a picked day is filled cream. */
@Composable
internal fun DayPicker(days: List<Boolean>, onFlip: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = VibeTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Repeat on" },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        "SMTWTFS".forEachIndexed { i, letter ->
            val on = days[i]
            CircleButton(
                onClick = { onFlip(i) },
                contentDescription = DayNames[i],
                modifier = Modifier.semantics { selected = on },
                size = 42.dp,
                filled = on,
                outlined = true,
            ) {
                VibeText(letter.toString(), DayLetterStyle, color = if (on) colors.onContent else colors.content)
            }
        }
    }
}

/** [days] with day [i] flipped. */
internal fun List<Boolean>.flipped(i: Int): List<Boolean> = mapIndexed { j, on -> if (j == i) !on else on }

/** The repeat summary under a day picker: Every day / Weekdays / Weekends / "Mon, Wed" / Not scheduled. */
internal fun daySummary(days: List<Boolean>): String {
    val picked = DayNames.filterIndexed { i, _ -> days[i] }
    return when {
        picked.size == 7 -> "Every day"
        picked.size == 5 && !days[0] && !days[6] -> "Weekdays"
        picked.size == 2 && days[0] && days[6] -> "Weekends"
        picked.isEmpty() -> "Not scheduled"
        else -> picked.joinToString(", ") { it.take(3) }
    }
}

/** Wall-clock time in ms, refreshed every second (the mockups' 1 s `setInterval`). */
@Composable
internal fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

private val HourMinute = DateTimeFormatter.ofPattern("h:mm", Locale.US)
private val DayPeriod = DateTimeFormatter.ofPattern("a", Locale.US)

/** "6:30" and "AM" for [now] in [zone] (en-US `hour: numeric, minute: 2-digit`). */
internal fun clockTime(now: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<String, String> {
    val t = Instant.ofEpochMilli(now).atZone(zone)
    return HourMinute.format(t) to DayPeriod.format(t)
}
