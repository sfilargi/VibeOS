package com.vibeos.ui.screens.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Days from today on that have events, in order. */
private val UpcomingDays: Map<Int, List<CalendarEvent>> =
    DecemberEvents.filter { it.day >= TodayDate }.groupBy { it.day }

private fun dayHeading(day: Int): String {
    val name = when (day) {
        TodayDate -> "Today"
        TodayDate + 1 -> "Tomorrow"
        else -> weekdayOf(day)
    }
    return "$name, $MonthName"
}

/** Calendar › Schedule (mockup CalSchedule). */
@Composable
fun CalScheduleScreen(nav: Navigator) {
    CalendarViewScreen(current = Route.CalSchedule, nav = nav) {
        UpcomingDays.forEach { (day, events) ->
            // Day heading: date (26, ExtraLight) and "Today, December" (14, Muted) on one baseline.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 22.dp, bottom = 6.dp)
                    .semantics(mergeDescendants = true) { heading() },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VibeText("$day", VibeTheme.type.number, Modifier.alignByBaseline())
                VibeText(dayHeading(day), vibeTextStyle(14.sp), Modifier.alignByBaseline(), alpha = VibeAlpha.Muted)
            }
            events.forEach { event ->
                ListRow(
                    height = 72.dp,
                    onClick = eventClick(event, nav),
                    leading = { EventBar(Modifier.padding(vertical = 14.dp).fillMaxHeight()) },
                ) {
                    RowTitle(event.title)
                    RowSubtitle(event.detail)
                }
            }
        }
        VibeText(
            text = "January 1 · New Year’s Day",
            style = vibeTextStyle(14.sp, lineHeight = 1.45.em),
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(top = 22.dp),
        )
    }
}

@VibeScreenPreview
@Composable
private fun CalSchedulePreview() = PreviewFrame { CalScheduleScreen(PreviewNavigator) }
