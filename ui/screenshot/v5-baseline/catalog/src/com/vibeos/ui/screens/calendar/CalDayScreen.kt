package com.vibeos.ui.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Grid: 7 AM – 11 PM, 64 per hour, 1040 tall; the list opens scrolled down 96. */
private val DayHours = 7..23
private val HourHeight = 64.dp
private val GridHeight = 1040.dp
private val InitialScroll = 96.dp

/** Shortest block; a block this short shows title and time on one line. */
private val MinBlockHeight = 28.dp

/** Calendar › Day (mockup CalDay). */
@Composable
fun CalDayScreen(nav: Navigator) {
    val colors = VibeTheme.colors
    val hour = rememberHourNow()
    val showNow = hour >= DayHours.first && hour <= DayHours.last
    val events = eventsOn(TodayDate)

    CalendarViewScreen(
        current = Route.CalDay,
        nav = nav,
        scrollState = rememberInitialScroll(InitialScroll),
    ) {
        // Date: 52 cream circle, weekday over the summary.
        Row(
            modifier = Modifier.padding(top = 4.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .background(colors.content, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                VibeText("$TodayDate", vibeTextStyle(22.sp), color = colors.onContent)
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                VibeText(weekdayOf(TodayDate), vibeTextStyle(19.sp))
                VibeText(
                    "${events.size} events · 54° Partly cloudy",
                    vibeTextStyle(14.sp),
                    alpha = VibeAlpha.Muted,
                )
            }
        }
        HourGrid(
            hours = DayHours,
            hourHeight = HourHeight,
            height = GridHeight,
            lineStart = 56.dp,
            labelWidth = 48.dp,
            labelRaise = 8.dp,
            labelStyle = VibeTheme.type.caption,
            labelSeparator = " ",
            modifier = Modifier.padding(top = 8.dp),
        ) {
            events.filter { it.start != null && it.end != null }.forEach { event ->
                val start = event.start ?: 0f
                val end = event.end ?: start
                val height = maxOf(MinBlockHeight, HourHeight * (end - start) - 4.dp)
                DayEventBlock(
                    event = event,
                    compact = height <= MinBlockHeight,
                    onClick = if (event.opensDetails) eventClick(event, nav) else null,
                    modifier = Modifier
                        .padding(start = 62.dp, end = 4.dp)
                        .offset(y = HourHeight * (start - DayHours.first) + 2.dp)
                        .fillMaxWidth()
                        .height(height),
                )
            }
            if (showNow) {
                NowMarker(HourHeight * (hour - DayHours.first), Modifier.padding(start = 50.dp))
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun CalDayPreview() = PreviewFrame { CalDayScreen(PreviewNavigator) }
