/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Arrow
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.drawToggle
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Keypad
import org.vibeos.rams.design.Key
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.LightButton
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow

/*
 * Clock: alarms, the timer and the stopwatch.
 *  - Alarms is the app's main page. Timer and Stopwatch are its two inner pages, reached by the pair
 *    of equal buttons above the footer, as Home reaches Controls and the Ledger. No tabs, no swiping.
 *  - Every time and duration is set with the PIN pad's keys: four taps for any time, exact, and the
 *    same object everywhere a figure is entered. Figures fill from the right; figures not yet typed
 *    stay in the quiet ink, so the rule is visible.
 *  - Start and Stop are one function (the run key) and share the footer's right; Reset loses the
 *    measured time, so it is red, at the footer's left, and only there when the count is stopped.
 *  - The ringing alarm takes Home's face in Home's place. One orange light says the alarm is on.
 */

/** Alarms: rows with the toggle; the arrow at the right edge opens the alarm. */
@Composable
fun ClockAlarmsMockup() = MockScreen(status = "20:10") {
    Header("Clock")
    Spacer(Modifier.height(12.dp))
    Row {
        Label("Next", Modifier.width(Grid.Text), size = 15.sp, color = Rams.QuietInk)
        Label("Mon 06:45, in 10 h 35 min", size = 15.sp, tabular = true)
    }
    Spacer(Modifier.height(20.dp))
    Hairline()
    AlarmRow("06:45", "Weekdays  ·  Wake up", on = true)
    Hairline()
    AlarmRow("08:30", "Saturday, Sunday", on = false)
    Hairline()
    AlarmRow("13:40", "Once, Thu 17 Dec  ·  Dentist", on = true)
    Hairline()
    AlarmRow("18:00", "Every day  ·  Tablets", on = false)
    Hairline()
    Spacer(Modifier.weight(1f))
    ClockPair()
    Footer {
        Label("4 alarms", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("New alarm")
    }
}

/** No alarms: the count in the footer says so once; the page stays empty. */
@Composable
fun ClockAlarmsEmptyMockup() = MockScreen(status = "20:10") {
    Header("Clock")
    Spacer(Modifier.height(28.dp))
    Label("No alarms.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    ClockPair()
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("New alarm")
    }
}

/** An alarm: the time as a large figure, set on the keys below; the days as lit keys; Delete, the red act, at the left. */
@Composable
fun ClockAlarmMockup() = MockScreen(status = "20:10") {
    Header(null, back = "Clock")
    Spacer(Modifier.height(8.dp))
    Figure(listOf("06", "45"))
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEachIndexed { i, day ->
            LightButton(day, on = i < 5, Modifier.weight(1f))
        }
    }
    Spacer(Modifier.height(12.dp))
    Hairline()
    PageRow("Wake up", "Bell  ·  snooze 10 minutes")
    Hairline()
    Spacer(Modifier.weight(1f))
    Keypad()
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        ForwardButton("Save")
    }
}

/** The timer being set: 10 minutes typed, the hours not yet reached stay quiet. Start is the forward act. */
@Composable
fun ClockTimerMockup() = MockScreen(status = "20:10") {
    Header("Timer", back = "Clock")
    Spacer(Modifier.height(8.dp))
    Figure(listOf("00", "10", "00"), units = listOf("hours", "minutes", "seconds"), typed = 2)
    Spacer(Modifier.weight(1f))
    Keypad()
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Start")
    }
}

/** The timer running: the figure alone counts down; when it will ring is the one other line. */
@Composable
fun ClockTimerRunningMockup() = MockScreen(status = "20:12") {
    Header("Timer", back = "Clock")
    Spacer(Modifier.height(8.dp))
    Figure(listOf("00", "07", "42"), units = listOf("hours", "minutes", "seconds"))
    Spacer(Modifier.height(20.dp))
    StateLine("Rings at", "20:20")
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Stop")
    }
}

/** The stopwatch running: Stop in Start's place. Nothing can be lost while it runs, so no Reset. */
@Composable
fun ClockStopwatchMockup() = MockScreen(status = "20:10") {
    Header("Stopwatch", back = "Clock")
    Spacer(Modifier.height(8.dp))
    Figure(listOf("00", "04", "12"), units = listOf("hours", "minutes", "seconds"))
    Spacer(Modifier.height(20.dp))
    StateLine("Started at", "20:06")
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Stop")
    }
}

/** The stopwatch stopped: Start goes on counting; Reset, which loses the time, is red at the left. */
@Composable
fun ClockStopwatchStoppedMockup() = MockScreen(status = "20:11") {
    Header("Stopwatch", back = "Clock")
    Spacer(Modifier.height(8.dp))
    Figure(listOf("00", "04", "12"), units = listOf("hours", "minutes", "seconds"))
    Spacer(Modifier.height(20.dp))
    StateLine("Stopped at", "20:10")
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton("Reset", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        ForwardButton("Start")
    }
}

/**
 * The alarm ringing: Home's face in Home's place, so the time is where the eye expects it. One orange
 * light, the alarm's own light from its toggle, says it is on. Stop ends it: the forward act, at the
 * right. Snooze waits above it, with its length on the key.
 */
@Composable
fun ClockRingingMockup() = MockScreen {
    Spacer(Modifier.height(Grid.Band + 66.dp))
    Label("Monday 14 December", size = 15.sp, color = Rams.QuietInk)
    Label("06:45", Modifier.offset(x = (-4).dp), size = 88.sp, weight = FontWeight.Light, tabular = true)
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(Grid.Text)) { Light(on = true) }
        Label("Wake up  ·  snooze 10 minutes", size = 15.sp)
    }
    Spacer(Modifier.weight(1f))
    PairRow({ HairlineButton("Snooze", onClick = {}, Modifier.width(Grid.Button)) }, {})
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Stop")
    }
}

/* Private parts. */

/** Timer and Stopwatch, the app's inner pages: an equal pair above the footer, as on Home. */
@Composable
private fun ClockPair() = PairRow(
    { HairlineButton("Timer", onClick = {}, Modifier.width(Grid.Button)) },
    { HairlineButton("Stopwatch", onClick = {}, Modifier.width(Grid.Button)) },
)

/**
 * An alarm row: the switch row, its toggle at the right edge as everywhere. Touching the time opens
 * the alarm, as touching a message opens it.
 */
@Composable
private fun AlarmRow(time: String, state: String, on: Boolean) {
    Row(Modifier.fillMaxWidth().height(62.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(time, size = 17.sp, tabular = true)
            Label(state, size = 13.sp, color = Rams.QuietInk)
        }
        Canvas(Modifier.size(56.dp, 32.dp)) { drawToggle(if (on) 1f else 0f) }
    }
}

/**
 * A large figure: groups of two digits in Light 88sp, tabular, flush left. With [units], each group
 * carries its unit below. Groups after the first [typed] from the right are still to be typed and
 * stay in the quiet ink. The figure moves 4dp left so its ink meets the margin, as the face does.
 */
@Composable
private fun Figure(groups: List<String>, units: List<String>? = null, typed: Int = groups.size) {
    Row(Modifier.offset(x = (-4).dp)) {
        groups.forEachIndexed { i, g ->
            val ink: Color = if (i < groups.size - typed) Rams.QuietInk else Rams.Ink
            Column {
                Label(g, size = 88.sp, weight = FontWeight.Light, color = ink, tabular = true)
                if (units != null) Label(units[i], Modifier.padding(start = 4.dp), size = 13.sp, color = Rams.QuietInk)
            }
            if (i < groups.lastIndex) Label(":", size = 88.sp, weight = FontWeight.Light, color = ink)
        }
    }
}

/** One quiet line under the figure, as Lock sets its Ledger line: a sentence from the margin. */
@Composable
private fun StateLine(label: String, time: String) =
    Label("$label $time", size = 15.sp, color = Rams.QuietInk, tabular = true)

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val clockMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "clock-alarms" to { ClockAlarmsMockup() },
    "clock-alarms-empty" to { ClockAlarmsEmptyMockup() },
    "clock-alarm" to { ClockAlarmMockup() },
    "clock-timer" to { ClockTimerMockup() },
    "clock-timer-running" to { ClockTimerRunningMockup() },
    "clock-stopwatch" to { ClockStopwatchMockup() },
    "clock-stopwatch-stopped" to { ClockStopwatchStoppedMockup() },
    "clock-ringing" to { ClockRingingMockup() },
)
