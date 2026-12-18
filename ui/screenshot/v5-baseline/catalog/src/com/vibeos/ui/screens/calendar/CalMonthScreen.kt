package com.vibeos.ui.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** One cell of the month grid; [inMonth] = December (other months are dimmed and inert). */
private class MonthCell(val day: Int, val inMonth: Boolean, val label: String)

private fun decemberLabel(day: Int): String {
    val count = eventsOn(day).size
    val events = when (count) {
        0 -> ""
        1 -> ", 1 event"
        else -> ", $count events"
    }
    return "${weekdayOf(day)}, $MonthName $day$events"
}

/** Five weeks, Sunday first: November 29 – January 2. */
private val MonthCells: List<MonthCell> = buildList {
    add(MonthCell(29, false, "November 29"))
    add(MonthCell(30, false, "November 30"))
    for (day in 1..31) add(MonthCell(day, true, decemberLabel(day)))
    add(MonthCell(1, false, "January 1"))
    add(MonthCell(2, false, "January 2"))
}

private val WeekdayLetters = listOf("S", "M", "T", "W", "T", "F", "S")

/** Calendar › Month (mockup CalMonth). */
@Composable
fun CalMonthScreen(nav: Navigator) {
    var selected by rememberSaveable { mutableIntStateOf(TodayDate) }
    val events = eventsOn(selected)

    CalendarViewScreen(current = Route.CalMonth, nav = nav) {
        // Weekday letters + day grid, 4 between rows, 12 above the hairline.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(bottom = 12.dp + VibeTheme.dimens.divider),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.fillMaxWidth()) {
                WeekdayLetters.forEach { letter ->
                    VibeText(
                        text = letter,
                        style = VibeTheme.type.meta,
                        alpha = VibeAlpha.Muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            MonthCells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { cell ->
                        DayCell(
                            cell = cell,
                            isSelected = cell.inMonth && cell.day == selected,
                            onPick = { if (cell.inMonth) selected = cell.day },
                        )
                    }
                }
            }
        }
        VibeText(
            text = "${weekdayOf(selected)}, $MonthName $selected",
            style = vibeTextStyle(15.sp),
            modifier = Modifier
                .padding(top = 20.dp, bottom = 4.dp)
                .semantics { heading() },
        )
        events.forEach { event ->
            MonthEventRow(event, onClick = if (event.opensDetails) eventClick(event, nav) else null)
        }
        if (events.isEmpty()) {
            VibeText(
                text = "Nothing planned",
                style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

/**
 * Day button, 56 tall: the 36 date circle (today filled cream, the selected day tinted .16)
 * over a 6-tall row of up to two 5 dots (one per event, two for several).
 */
@Composable
private fun RowScope.DayCell(cell: MonthCell, isSelected: Boolean, onPick: () -> Unit) {
    val colors = VibeTheme.colors
    val today = cell.inMonth && cell.day == TodayDate
    val dots = if (cell.inMonth) eventsOn(cell.day).size.coerceAtMost(2) else 0
    val circle = when {
        today -> colors.content
        isSelected -> colors.content.copy(alpha = 0.16f)
        else -> null
    }
    Column(
        modifier = Modifier
            .weight(1f)
            .height(56.dp)
            .alpha(if (cell.inMonth) 1f else VibeAlpha.Line)
            .vibeClickable(onPick, label = cell.label)
            .semantics { selected = isSelected },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .then(if (circle != null) Modifier.background(circle, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            VibeText(
                text = "${cell.day}",
                style = vibeTextStyle(16.sp, tabularNumbers = true),
                color = if (today) colors.onContent else colors.content,
            )
        }
        Row(Modifier.height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(dots) {
                Box(Modifier.size(5.dp).background(colors.content, CircleShape))
            }
        }
    }
}

/** Event under the grid: at least 72 tall plus the hairline, 4 x 40 bar, title 19 over detail 14. */
@Composable
private fun MonthEventRow(event: CalendarEvent, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bottomDivider()
            .vibeClickable(onClick)
            .padding(bottom = VibeTheme.dimens.divider)
            .heightIn(min = 72.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EventBar(Modifier.height(40.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            VibeText(event.title, vibeTextStyle(19.sp))
            VibeText(event.detail, vibeTextStyle(14.sp), alpha = VibeAlpha.Muted)
        }
    }
}

@VibeScreenPreview
@Composable
private fun CalMonthPreview() = PreviewFrame { CalMonthScreen(PreviewNavigator) }
