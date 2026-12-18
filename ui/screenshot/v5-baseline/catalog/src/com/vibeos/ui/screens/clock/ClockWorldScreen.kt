package com.vibeos.ui.screens.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.FloatingCircleButton
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val HomeZone: ZoneId = ZoneId.of("America/Los_Angeles")

private val Cities = listOf(
    "New York" to "America/New_York",
    "London" to "Europe/London",
    "Athens" to "Europe/Athens",
    "Tokyo" to "Asia/Tokyo",
)

private val HomeTimeStyle = vibeTextStyle(84.sp, FontWeight.ExtraLight, 1.em, (-2).sp, tabularNumbers = true)
private val HomePeriodStyle = vibeTextStyle(22.sp)
private val CityTimeStyle = vibeTextStyle(36.sp, FontWeight.ExtraLight, tabularNumbers = true)
private val CityPeriodStyle = vibeTextStyle(14.sp)
private val HomeDate = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)

private data class CityTime(val name: String, val time: String, val period: String, val detail: String)

/** Each city's time, and its day and hour difference from home ("Tomorrow, +10 hr"). */
private fun cityTimes(now: Long): List<CityTime> {
    val instant = Instant.ofEpochMilli(now)
    val here = instant.atZone(HomeZone).toLocalDateTime()
    return Cities.map { (name, tz) ->
        val zone = ZoneId.of(tz)
        val there = instant.atZone(zone).toLocalDateTime()
        val diff = (Duration.between(here, there).toMinutes() / 60.0).roundToInt()
        val day = when {
            there.dayOfMonth == here.dayOfMonth -> "Today"
            diff > 0 -> "Tomorrow"
            else -> "Yesterday"
        }
        val (time, period) = clockTime(now, zone)
        CityTime(name, time, period, "$day, ${if (diff >= 0) "+" else ""}$diff hr")
    }
}

/** Clock › Clock: home time and world clock (mockup ClockWorld). */
@Composable
fun ClockWorldScreen(nav: Navigator) {
    val d = VibeTheme.dimens
    val now = rememberNow()
    val (time, period) = clockTime(now, HomeZone)
    val date = HomeDate.format(Instant.ofEpochMilli(now).atZone(HomeZone))
    val cities = remember(now) { cityTimes(now) }

    ListScreen(
        header = { ClockHeader(nav) },
        bottomPadding = 210.dp,
        overlay = {
            FloatingCircleButton(
                icon = VibeIcons.Globe,
                contentDescription = "Add city",
                onClick = { nav.go(Route.ClockAddCity) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = d.pageMargin, bottom = 132.dp),
            )
            ClockTabs(Route.ClockWorld, nav)
        },
    ) {
        // Home time: padding 8 / 28, hairline under it (outside the padding).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(top = 8.dp, bottom = 28.dp + d.divider),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TimeWithPeriod(time, period, HomeTimeStyle, periodStyle = HomePeriodStyle, gap = 8.dp)
            VibeText("$date · Los Angeles", VibeTheme.type.label, alpha = VibeAlpha.Muted)
        }
        SectionLabel("World clock", top = 20.dp)
        cities.forEach { city ->
            // 88 rows (content-box, so the hairline is under the 88).
            ListRow(
                height = 88.dp + d.divider,
                trailing = { TimeWithPeriod(city.time, city.period, CityTimeStyle, periodStyle = CityPeriodStyle, gap = 5.dp) },
            ) {
                VibeText(city.name, ClockNameStyle)
                VibeText(city.detail, ClockCaptionStyle, alpha = VibeAlpha.Muted)
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun ClockWorldPreview() = PreviewFrame { ClockWorldScreen(PreviewNavigator) }
