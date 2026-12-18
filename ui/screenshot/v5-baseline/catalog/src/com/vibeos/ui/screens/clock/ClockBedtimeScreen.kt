package com.vibeos.ui.screens.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private data class SleepTime(val icon: ImageVector, val label: String, val time: String, val period: String)

private val SleepTimes = listOf(
    SleepTime(VibeIcons.Moon, "Bedtime", "10:30", "PM"),
    SleepTime(VibeIcons.Sun, "Wake up", "6:30", "AM"),
)

private val SleepTimeStyle = vibeTextStyle(40.sp, FontWeight.ExtraLight, 1.em, (-1).sp, tabularNumbers = true)
private val ProseStyle = vibeTextStyle(16.sp, lineHeight = 1.45.em)

/** Clock › Bedtime (mockup ClockBedtime). */
@Composable
fun ClockBedtimeScreen(nav: Navigator) {
    val d = VibeTheme.dimens
    var bedtimeMode by rememberSaveable { mutableStateOf(true) }
    var sunrise by rememberSaveable { mutableStateOf(false) }
    var windDown by rememberSaveable { mutableStateOf(true) }
    var days by rememberSaveable { mutableStateOf(listOf(false, true, true, true, true, true, false)) }

    ListScreen(
        header = { ClockHeader(nav) },
        bottomPadding = 140.dp,
        overlay = { ClockTabs(Route.ClockBedtime, nav) },
    ) {
        // Bedtime and wake-up times side by side: padding 8 / 24, hairline under it.
        Row(
            Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(top = 8.dp, bottom = 24.dp + d.divider),
        ) {
            SleepTimes.forEach { s ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .vibeClickable({}),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconBadge(s.icon, size = 48.dp, iconSize = 20.dp)
                    VibeText(s.label, ClockCaptionStyle, alpha = VibeAlpha.Muted)
                    TimeWithPeriod(s.time, s.period, SleepTimeStyle)
                }
            }
        }
        VibeText(
            text = "8 hours of sleep · weekdays",
            style = ProseStyle,
            alpha = ClockProseAlpha,
            modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
        )
        DayPicker(days, onFlip = { days = days.flipped(it) }, modifier = Modifier.padding(bottom = 16.dp))
        SwitchRow(
            title = "Bedtime mode",
            subtitle = "Silence calls and notifications, dim the screen",
            checked = bedtimeMode,
            onCheckedChange = { bedtimeMode = it },
            leading = { IconBadge(VibeIcons.Moon) },
        )
        SwitchRow(
            title = "Sunrise alarm",
            subtitle = "Brighten the screen before the alarm",
            checked = sunrise,
            onCheckedChange = { sunrise = it },
            leading = { IconBadge(VibeIcons.Sun) },
        )
        SwitchRow(
            title = "Wind down reminder",
            subtitle = "30 minutes before bedtime",
            checked = windDown,
            onCheckedChange = { windDown = it },
            leading = { IconBadge(VibeIcons.Bell) },
        )
        ListRow(
            title = "Sleep sounds",
            subtitle = "Rain on leaves",
            leading = { IconBadge(VibeIcons.Music) },
            onClick = {},
        )
        ListRow(
            title = "Recent sleep",
            subtitle = "Average 7 h 20 min this week",
            leading = { IconBadge(VibeIcons.Hourglass) },
            onClick = {},
        )
    }
}

@VibeScreenPreview
@Composable
private fun ClockBedtimePreview() = PreviewFrame { ClockBedtimeScreen(PreviewNavigator) }
