/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.BackNote
import org.vibeos.rams.design.FormField
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.Keypad
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.LightButton
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.SwitchRow
import org.vibeos.rams.design.TimeRow

/*
 * Calendar: a month, a day, an event, and the form that makes one.
 *  - The month is a symmetric table, so it is centred: seven equal columns, Monday first, as Clock's
 *    day keys. Figures are tabular, Regular 17sp. Days outside the month are left empty.
 *  - Today carries a short ink bar above its figure, like the index of an instrument; a day with
 *    events carries one 4dp ink dot beneath. One mark each, never a count. Neither is orange: orange
 *    is on or ready, and today is neither.
 *  - Moving through time is a pair of equal buttons above the footer, named for where they go
 *    (Nov 2026, Jan 2027; Sat 12, Mon 14), in the short forms the status line uses. No swiping.
 *  - Times are typed on the PIN pad's keys under a large Light figure, as Clock sets an alarm. A day is
 *    chosen on the month itself: the chosen day shows the orange light before its figure, as the
 *    chosen key of a Choice does.
 *  - Nothing the phone adds by itself: no holidays, no birthdays from People, no travel times.
 */

/** The month: the next event, the table of days, the way to the months around it. */
@Composable
fun CalendarMonthMockup() = MockScreen(status = "20:10") {
    Header("Calendar")
    Spacer(Modifier.height(12.dp))
    Row {
        Label("Next", Modifier.width(Grid.Text), size = 15.sp, color = Rams.QuietInk)
        Label("Mon 09:30  Design review", size = 15.sp, tabular = true)
    }
    Spacer(Modifier.height(20.dp))
    Hairline()
    Month(events = setOf(2, 9, 13, 14, 17, 22, 31))
    Spacer(Modifier.weight(1f))
    PairRow(
        { HairlineButton("Nov 2026", onClick = {}, Modifier.width(Grid.Button)) },
        { HairlineButton("Jan 2027", onClick = {}, Modifier.width(Grid.Button)) },
    )
    Footer {
        Label("10 events", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("New event")
    }
}

/** A day: the Ledger's row, the time at the margin. What is on now is said in words, once. */
@Composable
fun CalendarDayMockup() = MockScreen(status = "20:10") {
    Header("Sun 13 Dec", back = "Calendar")
    Column(Modifier.weight(1f).clipToBounds()) {
        Spacer(Modifier.height(16.dp))
        Event("All day", "Mum's birthday", null)
        RowLine()
        Event("11:00", "Swim", "Until 12:00  ·  London Fields Lido")
        RowLine()
        Event("19:00", "Dinner at Mum's", "Now, until 21:00  ·  Mare Street 12")
    }
    PairRow(
        { HairlineButton("Sat 12", onClick = {}, Modifier.width(Grid.Button)) },
        { HairlineButton("Mon 14", onClick = {}, Modifier.width(Grid.Button)) },
    )
    Footer {
        Label("3 events", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("New event")
    }
}

/** A day with nothing on it: said once, where the list would start; the footer's left stays empty. */
@Composable
fun CalendarDayEmptyMockup() = MockScreen(status = "20:10") {
    Header("Tue 15 Dec", back = "Calendar")
    Spacer(Modifier.height(28.dp))
    Label("No events.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    PairRow(
        { HairlineButton("Mon 14", onClick = {}, Modifier.width(Grid.Button)) },
        { HairlineButton("Wed 16", onClick = {}, Modifier.width(Grid.Button)) },
    )
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("New event")
    }
}

/** An event: what it is, in plain facts, label at the margin and value on the text column. */
@Composable
fun CalendarEventMockup() = MockScreen(status = "20:10") {
    Header(null, back = "Mon 14 Dec")
    Name("Design review")
    Spacer(Modifier.height(16.dp))
    Fact("When", "Mon 14 Dec, 09:30 to 11:00")
    RowLine()
    Fact("Where", "Studio, Brick Lane 91, London E1 6QL")
    RowLine()
    Fact("With", "Anna Weber, Marta Ruiz")
    RowLine()
    Fact("Repeats", "Once")
    RowLine()
    Fact("Alert", "15 minutes before")
    RowLine()
    Fact("Note", "Bring the printed icon sheet.")
    RowLine()
    PageRow("Edit", "Change any of it")
    Hairline()
    Spacer(Modifier.weight(1f))
    Footer { HairlineButton("Delete", onClick = {}, color = Rams.Red) }
}

/** A new event: the title written, the place not yet. Fields are filled; times and the day open their pages. */
@Composable
fun CalendarNewMockup() = MockScreen(status = "20:10") {
    Header("New event", back = "Mon 14 Dec")
    Spacer(Modifier.height(16.dp))
    FormField("Title", "Haircut", example = "Haircut")
    FormField("Place", null, example = "Brick Lane 91")
    Hairline()
    PageRow("Day", "Fri 18 Dec")
    Hairline()
    SwitchRow("All day", "Starts and ends at set times", on = false)
    Hairline()
    PageRow("Starts", "10:00")
    Hairline()
    PageRow("Ends", "10:45")
    Hairline()
    Spacer(Modifier.height(20.dp))
    Choice("Repeats", listOf("Once", "Weekly", "Monthly", "Yearly"), chosen = 0)
    Spacer(Modifier.height(20.dp))
    Hairline()
    Spacer(Modifier.height(20.dp))
    Choice("Alert", listOf("None", "15 min", "1 hour", "1 day"), chosen = 2)
    Spacer(Modifier.height(20.dp))
    Hairline()
    Spacer(Modifier.height(12.dp))
    BackNote("Back leaves the calendar as it was.")
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Save")
    }
}

/** A new event with nothing written: Save waits in the quiet ink, as Send and Call do. */
@Composable
fun CalendarNewEmptyMockup() = MockScreen(status = "20:10") {
    Header("New event", back = "Mon 14 Dec")
    Spacer(Modifier.height(16.dp))
    FormField("Title", null, example = "Haircut")
    FormField("Place", null, example = "Brick Lane 91")
    Hairline()
    PageRow("Day", "Mon 14 Dec")
    Hairline()
    SwitchRow("All day", "Starts and ends at set times", on = false)
    Hairline()
    PageRow("Starts", "09:00")
    Hairline()
    PageRow("Ends", "10:00")
    Hairline()
    Spacer(Modifier.height(20.dp))
    Choice("Repeats", listOf("Once", "Weekly", "Monthly", "Yearly"), chosen = 0)
    Spacer(Modifier.height(20.dp))
    Hairline()
    Spacer(Modifier.height(20.dp))
    Choice("Alert", listOf("None", "15 min", "1 hour", "1 day"), chosen = 0)
    Spacer(Modifier.height(20.dp))
    Hairline()
    Spacer(Modifier.height(12.dp))
    BackNote("Back leaves the calendar as it was.")
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        HairlineButton("Save", onClick = {}, color = Rams.QuietInk)
    }
}

/** The start, typed on the keys as Clock sets an alarm: figures fill from the right. */
@Composable
fun CalendarStartsMockup() = MockScreen(status = "20:10") {
    Header("Starts", back = "New event")
    Spacer(Modifier.height(8.dp))
    Figure(listOf("10", "00"))
    Spacer(Modifier.height(20.dp))
    Label("Haircut  ·  Fri 18 Dec", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Keypad()
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Done")
    }
}

/** The day chosen on the month itself: the chosen day shows the orange light, as a Choice does. */
@Composable
fun CalendarPickDayMockup() = MockScreen(status = "20:10") {
    Header("Day", back = "New event")
    Spacer(Modifier.height(12.dp))
    Label("Haircut", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(20.dp))
    Hairline()
    Month(events = setOf(2, 9, 13, 14, 17, 22, 31), chosen = 18)
    Spacer(Modifier.weight(1f))
    PairRow(
        { HairlineButton("Nov 2026", onClick = {}, Modifier.width(Grid.Button)) },
        { HairlineButton("Jan 2027", onClick = {}, Modifier.width(Grid.Button)) },
    )
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Done")
    }
}

/* Private parts. */

/**
 * December 2026 as a table: the month's name, the weekday labels as a section label, then five weeks.
 * December starts on a Tuesday; days of other months are left empty.
 */
@Composable
private fun Month(events: Set<Int>, today: Int = 13, chosen: Int? = null) {
    Label("December 2026", Modifier.padding(top = 28.dp), size = 17.sp, weight = FontWeight.Medium)
    Spacer(Modifier.height(16.dp))
    Row(Modifier.fillMaxWidth()) {
        listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEach {
            Label(
                it,
                Modifier.weight(1f),
                size = 13.sp,
                color = Rams.QuietInk,
                weight = FontWeight.Medium,
                align = TextAlign.Center,
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    Hairline()
    Spacer(Modifier.height(4.dp))
    val first = 1 // Monday is 0; 1 December 2026 is a Tuesday.
    (0 until 5).forEach { week ->
        Row(Modifier.fillMaxWidth()) {
            (0 until 7).forEach { d ->
                val day = week * 7 + d - first + 1
                Day(
                    if (day in 1..31) day else null,
                    today = day == today,
                    events = day in events,
                    chosen = day == chosen,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * One day of the table, 64dp tall as an app row: the index bar above the figure when it is today, the dot beneath
 * when something is on, the orange light before the figure when it is the chosen day.
 */
@Composable
private fun Day(day: Int?, today: Boolean, events: Boolean, chosen: Boolean, modifier: Modifier) {
    Column(modifier.height(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (day == null) return@Column
        Spacer(Modifier.height(12.dp))
        Box(Modifier.size(20.dp, 2.dp).background(if (today) Rams.Ink else Color.Transparent))
        Spacer(Modifier.height(4.dp))
        Box(contentAlignment = Alignment.Center) {
            Label(day.toString(), size = 17.sp, tabular = true)
            if (chosen) Box(Modifier.align(Alignment.CenterStart).offset(x = (-14).dp)) { Light(on = true) }
        }
        Spacer(Modifier.height(5.dp))
        Box(Modifier.size(4.dp).clip(CircleShape).background(if (events) Rams.Ink else Color.Transparent))
    }
}

/** An event in a day: Messages' row. The title in Medium, how long and where beneath in the quiet ink. */
@Composable
private fun Event(time: String, title: String, line: String?) = TimeRow(time) {
    Label(title, size = 17.sp, weight = FontWeight.Medium)
    if (line != null) {
        Spacer(Modifier.height(2.dp))
        Label(line, size = 15.sp, color = Rams.QuietInk, tabular = true)
    }
}

/** A fact of an event: the label in the margin column, as the face's "Next"; the value on the text column. */
@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Label(label, Modifier.width(Grid.Text), size = 15.sp, color = Rams.QuietInk)
        Label(value, Modifier.weight(1f), size = 17.sp, tabular = true)
    }
}

/** Clock's large figure: groups of two in Light 88sp; groups not yet typed stay in the quiet ink. */
@Composable
private fun Figure(groups: List<String>, typed: Int = groups.size) {
    Row(Modifier.offset(x = (-4).dp)) {
        groups.forEachIndexed { i, g ->
            val ink: Color = if (i < groups.size - typed) Rams.QuietInk else Rams.Ink
            Label(g, size = 88.sp, weight = FontWeight.Light, color = ink, tabular = true)
            if (i < groups.lastIndex) Label(":", size = 88.sp, weight = FontWeight.Light, color = ink)
        }
    }
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val calendarMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "calendar-month" to { CalendarMonthMockup() },
    "calendar-day" to { CalendarDayMockup() },
    "calendar-day-empty" to { CalendarDayEmptyMockup() },
    "calendar-event" to { CalendarEventMockup() },
    "calendar-new-empty" to { CalendarNewEmptyMockup() },
    "calendar-new" to { CalendarNewMockup() },
    "calendar-starts" to { CalendarStartsMockup() },
    "calendar-pick-day" to { CalendarPickDayMockup() },
)
