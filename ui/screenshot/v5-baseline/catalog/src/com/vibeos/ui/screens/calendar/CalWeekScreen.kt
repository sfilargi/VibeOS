package com.vibeos.ui.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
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

/** The week shown: Sunday 13 – Saturday 19. */
private val WeekDays = 13..19

/** Grid: 8 AM – 10 PM, 52 per hour, 740 tall; the list opens scrolled down one hour (52). */
private val WeekHours = 8..22
private val HourHeight = 52.dp
private val GridHeight = 740.dp
private val InitialScroll = 52.dp

/** Time column on the left of the strip and the grid. */
private val TimeColumn = 40.dp

/** Calendar › Week (mockup CalWeek). */
@Composable
fun CalWeekScreen(nav: Navigator) {
    val hour = rememberHourNow()
    val showNow = hour >= WeekHours.first && hour <= WeekHours.last

    CalendarViewScreen(
        current = Route.CalWeek,
        nav = nav,
        topPadding = 184.dp,
        scrollState = rememberInitialScroll(InitialScroll),
        pinned = {
            WeekStrip(
                Modifier
                    .padding(top = 116.dp, start = 24.dp, end = 24.dp)
                    .fillMaxWidth(),
            )
        },
    ) {
        HourGrid(
            hours = WeekHours,
            hourHeight = HourHeight,
            height = GridHeight,
            lineStart = TimeColumn,
            labelWidth = 36.dp,
            labelRaise = 7.dp,
            labelStyle = vibeTextStyle(11.sp),
            labelSeparator = "",
        ) {
            val columnLine = VibeTheme.colors.content.copy(alpha = 0.15f)
            Row(Modifier.fillMaxSize()) {
                Spacer(Modifier.width(TimeColumn))
                WeekDays.forEach { day ->
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .drawBehind { drawRect(columnLine, Offset.Zero, Size(1.dp.toPx(), size.height)) },
                    ) {
                        eventsOn(day).filter { it.start != null && it.end != null }.forEach { event ->
                            val start = event.start ?: 0f
                            val end = event.end ?: start
                            val top = HourHeight * (start - WeekHours.first) + 1.5.dp
                            val height = maxOf(20.dp, HourHeight * (end - start) - 3.dp)
                            WeekEventBlock(
                                event = event,
                                filled = day == TodayDate,
                                label = "${event.title}, ${weekdayOf(day)} ${event.time}",
                                onClick = if (event.opensDetails) eventClick(event, nav) else null,
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .offset(y = top)
                                    .fillMaxWidth()
                                    .height(height),
                            )
                        }
                        if (day == TodayDate && showNow) {
                            NowMarker(HourHeight * (hour - WeekHours.first))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Day strip pinned under the header at 116: weekday letter (12, Muted) over the 32 date circle
 * (15; today filled cream), 8 below, black with a halo cast downward (0 8 12 4).
 */
@Composable
private fun WeekStrip(modifier: Modifier = Modifier) {
    val colors = VibeTheme.colors
    Row(
        modifier
            .dropShadow(
                shape = RectangleShape,
                shadow = Shadow(radius = 12.dp, color = colors.background, spread = 4.dp, offset = DpOffset(0.dp, 8.dp)),
            )
            .background(colors.background)
            .padding(bottom = 8.dp),
    ) {
        Spacer(Modifier.width(TimeColumn))
        WeekDays.forEach { day ->
            val today = day == TodayDate
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                VibeText(weekdayOf(day).take(1), VibeTheme.type.caption, alpha = VibeAlpha.Muted)
                Box(
                    Modifier
                        .size(32.dp)
                        .then(if (today) Modifier.background(colors.content, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    VibeText(
                        text = "$day",
                        style = vibeTextStyle(15.sp),
                        color = if (today) colors.onContent else colors.content,
                    )
                }
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun CalWeekPreview() = PreviewFrame { CalWeekScreen(PreviewNavigator) }
