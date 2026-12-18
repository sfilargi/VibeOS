package com.vibeos.ui.screens.calendar

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingCircleButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SegmentedTabs
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay
import java.time.LocalTime

// ---------------------------------------------------------------------------------------------
// Sample data shared by the calendar mockups: December 2026, today = Thursday, December 17.
// ---------------------------------------------------------------------------------------------

/** The month every calendar mockup shows. */
internal const val MonthName = "December"

/** Today in the mockups. */
internal const val TodayDate = 17

private val WeekdayNames = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")

/** Weekday of a December 2026 date (December 1 is a Tuesday), as the mockups' `names[(d + 1) % 7]`. */
internal fun weekdayOf(day: Int): String = WeekdayNames[(day + 1) % 7]

/**
 * One event. [start] / [end] are hours of the day (9.5 = 9:30); null = all day.
 * [detail] is "time · place"; [opensDetails] = the event links to CalEvent.
 */
internal class CalendarEvent(
    val day: Int,
    val start: Float?,
    val end: Float?,
    val title: String,
    val detail: String,
    val opensDetails: Boolean = false,
) {
    /** The time part of [detail] ("9:30 AM – 9:45 AM"). */
    val time: String get() = detail.substringBefore(" · ")
}

/** The mockups' `events` table (CalMonth script), in date order. */
internal val DecemberEvents = listOf(
    CalendarEvent(10, 19f, 21f, "Book club", "7 PM – 9 PM · Rosa’s place"),
    CalendarEvent(14, null, null, "Nina’s birthday", "All day"),
    CalendarEvent(15, 10f, 11f, "1:1 with Ben", "10 AM – 11 AM · Video call"),
    CalendarEvent(16, 13f, 14.5f, "Workshop", "1 PM – 2:30 PM · Studio"),
    CalendarEvent(17, 9.5f, 9.75f, "Standup", "9:30 AM – 9:45 AM · Video call"),
    CalendarEvent(17, 12.5f, 13.5f, "Lunch with Priya", "12:30 PM – 1:30 PM · Corner café"),
    CalendarEvent(17, 15.5f, 16.5f, "Design review", "3:30 PM – 4:30 PM · Studio, 2nd floor", opensDetails = true),
    CalendarEvent(18, 10f, 11f, "Dentist", "10 AM – 11 AM · 12 Main Street"),
    CalendarEvent(19, 9f, 12f, "Hike with Maya", "9 AM – 12 PM · Ridge trail"),
    CalendarEvent(20, 18f, 21f, "Dinner at Mom’s", "6 PM – 9 PM · 12 Elm Street"),
    CalendarEvent(21, 14f, 15f, "Team retro", "2 PM – 3 PM · Studio"),
    CalendarEvent(24, null, null, "Christmas Eve", "All day"),
    CalendarEvent(25, null, null, "Christmas Day", "All day · Holiday"),
    CalendarEvent(31, 21f, 24f, "New Year’s Eve party", "9 PM – 12 AM · Jonas’s place"),
)

internal fun eventsOn(day: Int): List<CalendarEvent> = DecemberEvents.filter { it.day == day }

/** Where tapping an event goes: the one with details opens CalEvent, the others do nothing yet. */
internal fun eventClick(event: CalendarEvent, nav: Navigator): () -> Unit =
    if (event.opensDetails) ({ nav.go(Route.CalEvent) }) else ({})

// ---------------------------------------------------------------------------------------------
// The frame of the four views: header, list, view tabs, floating "New event".
// ---------------------------------------------------------------------------------------------

private val CalendarViews = listOf(
    "Schedule" to Route.CalSchedule,
    "Day" to Route.CalDay,
    "Week" to Route.CalWeek,
    "Month" to Route.CalMonth,
)

/** Header of the four views: Home, "December", Today (17) and Calendar settings. */
@Composable
internal fun CalendarHeader(nav: Navigator) {
    ScreenHeader(title = MonthName, nav = HeaderNav.home { nav.back(Route.Home) }) {
        CircleButton(onClick = { nav.go(Route.CalDay) }, contentDescription = "Today, $MonthName $TodayDate") {
            VibeText("$TodayDate", VibeTheme.type.label)
        }
        CircleIconButton(VibeIcons.MoreVertical, "Calendar settings", { nav.go(Route.CalSettings) })
    }
}

/**
 * One of the four calendar views: the list under [CalendarHeader] (bottom padding 210 for the
 * bar and the floating button), the Schedule / Day / Week / Month tabs and "New event".
 * [pinned] is drawn under the header but above the list (the week's day strip).
 */
@Composable
internal fun CalendarViewScreen(
    current: Route,
    nav: Navigator,
    topPadding: Dp = VibeTheme.dimens.listTop,
    scrollState: ScrollState = rememberScrollState(),
    pinned: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    ListScreen(
        header = {
            Box {
                pinned()
                CalendarHeader(nav)
            }
        },
        bottomPadding = 210.dp,
        topPadding = topPadding,
        scrollState = scrollState,
        overlay = {
            BottomFloating {
                BottomBar {
                    SegmentedTabs(
                        items = CalendarViews.map { it.first },
                        selectedIndex = CalendarViews.indexOfFirst { it.second == current },
                        onSelect = { nav.switchTo(CalendarViews[it].second) },
                    )
                }
            }
            FloatingCircleButton(
                icon = VibeIcons.Plus,
                contentDescription = "New event",
                onClick = { nav.go(Route.CalNewEvent) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 132.dp),
            )
        },
        content = content,
    )
}

/** Scroll state that starts [offset] down (the mockups' `scrollTop` on mount). */
@Composable
internal fun rememberInitialScroll(offset: Dp): ScrollState =
    rememberScrollState(with(LocalDensity.current) { offset.roundToPx() })

// ---------------------------------------------------------------------------------------------
// Event pieces.
// ---------------------------------------------------------------------------------------------

/** The 4-wide cream bar that leads an event row (Month, Schedule). Size comes from [modifier]. */
@Composable
internal fun EventBar(modifier: Modifier = Modifier) {
    Box(
        modifier
            .width(4.dp)
            .background(VibeTheme.colors.content, RoundedCornerShape(2.dp)),
    )
}

/** Title in a week block: 10 / 12, hyphenated, cut by the block. */
private val WeekBlockText: TextStyle = vibeTextStyle(10.sp, FontWeight.Light, 12.sp).copy(hyphens = Hyphens.Auto)

/**
 * Event block in a week column: radius 8, 1.5 outline, padding 3 / 4, title only.
 * Today's events are filled cream with black text. Place and size it with [modifier].
 */
@Composable
internal fun WeekEventBlock(
    event: CalendarEvent,
    filled: Boolean,
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(8.dp)
    val outline = VibeTheme.dimens.outline
    Box(
        modifier
            .clip(shape)
            .then(if (filled) Modifier.background(colors.content) else Modifier)
            .vibeOutline(shape)
            .vibeClickable(onClick, label = label)
            .padding(horizontal = 4.dp + outline, vertical = 3.dp + outline),
    ) {
        VibeText(
            text = event.title,
            style = WeekBlockText,
            color = if (filled) colors.onContent else colors.content,
            overflow = TextOverflow.Visible,
            modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true),
        )
    }
}

/**
 * Event block on the day grid: radius 14, 1.5 outline. Normal: title (16) over "time · place"
 * (13, Muted), padding 10 / 14. [compact] (the 28-tall minimum): title (14) and time (13) side
 * by side, padding 6 / 14. Place and size it with [modifier].
 */
@Composable
internal fun DayEventBlock(
    event: CalendarEvent,
    compact: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    val outline = VibeTheme.dimens.outline
    val box = modifier
        .clip(shape)
        .vibeOutline(shape)
        .vibeClickable(onClick)
    val overflowing = Modifier.wrapContentHeight(Alignment.Top, unbounded = true)
    if (compact) {
        Row(
            box.padding(horizontal = 14.dp + outline, vertical = 6.dp + outline),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VibeText(event.title, vibeTextStyle(14.sp), overflowing, overflow = TextOverflow.Visible)
            VibeText(
                event.time, VibeTheme.type.meta, overflowing,
                alpha = VibeAlpha.Muted, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
            )
        }
    } else {
        Column(
            box.padding(horizontal = 14.dp + outline, vertical = 10.dp + outline),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            VibeText(event.title, VibeTheme.type.label, overflowing, overflow = TextOverflow.Visible)
            VibeText(
                event.detail, VibeTheme.type.meta, overflowing,
                alpha = VibeAlpha.Muted, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Time grid and the "now" line.
// ---------------------------------------------------------------------------------------------

private fun hourLabel(hour: Int, separator: String): String = when {
    hour < 12 -> "$hour${separator}AM"
    hour == 12 -> "12${separator}PM"
    else -> "${hour - 12}${separator}PM"
}

/**
 * Hour grid ([height] tall): for every hour in [hours], a 1 dp line from [lineStart] to the end
 * at `i × hourHeight`, and its label ([labelWidth] wide, raised [labelRaise], Muted).
 * [labelSeparator] is the space between number and AM/PM ("7 AM" vs "8AM").
 * [content] places the events over it.
 */
@Composable
internal fun HourGrid(
    hours: IntRange,
    hourHeight: Dp,
    height: Dp,
    lineStart: Dp,
    labelWidth: Dp,
    labelRaise: Dp,
    labelStyle: TextStyle,
    labelSeparator: String,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val line = VibeTheme.colors.line
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                val x = lineStart.toPx()
                for (i in 0 until hours.count()) {
                    drawRect(line, Offset(x, (hourHeight * i).toPx()), Size(size.width - x, 1.dp.toPx()))
                }
            },
    ) {
        hours.forEachIndexed { i, hour ->
            VibeText(
                text = hourLabel(hour, labelSeparator),
                style = labelStyle,
                alpha = VibeAlpha.Muted,
                maxLines = 1,
                modifier = Modifier
                    .offset(y = hourHeight * i - labelRaise)
                    .width(labelWidth),
            )
        }
        content()
    }
}

/** The current time as hours (14.5 = 2:30 PM), refreshed every 30 s like the mockups' timer. */
@Composable
internal fun rememberHourNow(): Float {
    var hour by remember { mutableFloatStateOf(currentHour()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            hour = currentHour()
        }
    }
    return hour
}

private fun currentHour(): Float {
    val now = LocalTime.now()
    return now.hour + now.minute / 60f
}

/**
 * The orange "now" line: 2 tall at [y], full width of its box, with a 10 dot whose left edge
 * is 4 before the line's start (both centred on the line).
 */
@Composable
internal fun NowMarker(y: Dp, modifier: Modifier = Modifier) {
    val accent = VibeTheme.colors.accent
    Box(
        modifier
            .offset(y = y - 4.dp)
            .fillMaxWidth()
            .height(10.dp),
    ) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .fillMaxWidth()
                .height(2.dp)
                .background(accent),
        )
        Box(
            Modifier
                .offset(x = (-4).dp)
                .size(10.dp)
                .background(accent, CircleShape),
        )
    }
}
