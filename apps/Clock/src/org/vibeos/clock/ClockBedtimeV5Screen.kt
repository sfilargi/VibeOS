/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.time.DayOfWeek

private val SleepTimeStyle = vibeTextStyle(40.sp, FontWeight.ExtraLight, 1.em, (-1).sp, tabularNumbers = true)
private val BedtimeProseStyle = vibeTextStyle(16.sp, lineHeight = 1.45.em)

/**
 * Floor-centered vertical alignment matching CSS Flexbox when a fractional line-height (`16 * 1.45`
 * = `23.2 px` = `69.6` device px at 3x) precedes `76 dp` rows whose inner content box is `225 px`
 * (odd) while `IconBadge` (`132 px`), text stack (`138 px`), and `VibeSwitch` (`108 px`) are even.
 */
private val CssFloorCenterVertically = Alignment.Vertical { size, space -> (space - size) / 2 }

/**
 * Clock › Bedtime (mockup `ClockBedtime.dc.html`).
 */
@Composable
fun ClockBedtimeV5Screen(
    config: BedtimeConfig,
    recentSleepSubtitle: String,
    startWeekOn: DayOfWeek = DayOfWeek.SUNDAY,
    onEditBedtime: () -> Unit = {},
    onEditWakeUp: () -> Unit = {},
    onToggleDay: (DayOfWeek) -> Unit = {},
    onBedtimeModeChange: (Boolean) -> Unit = {},
    onSunriseAlarmChange: (Boolean) -> Unit = {},
    onWindDownChange: (Boolean) -> Unit = {},
    onClickSleepSounds: () -> Unit = {},
    onClickRecentSleep: () -> Unit = {},
    onSelectTab: (ClockTab) -> Unit = {},
    onHome: () -> Unit = {},
    onSettings: () -> Unit = {},
) {
    val d = VibeTheme.dimens
    val orderedDays = AlarmSchedule.daysStartingOn(startWeekOn)
    val (bedTimeStr, bedPeriod) = AlarmSchedule.formatTime12h(config.bedtimeHour, config.bedtimeMinute)
    val (wakeTimeStr, wakePeriod) = AlarmSchedule.formatTime12h(config.wakeHour, config.wakeMinute)
    val captionStyle = ClockCaptionStyle.withCssNormalLineHeight()
    val periodStyle = ClockPeriodStyle.withCssNormalLineHeight()

    ListScreen(
        header = { ClockHeader(onHome = onHome, onSettings = onSettings) },
        bottomPadding = 140.dp,
        overlay = { ClockTabs(ClockTab.Bedtime, onSelectTab) },
    ) {
        // Bedtime and wake-up times side by side: padding 8 / 24, hairline under it.
        Row(
            Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(top = 8.dp, bottom = 24.dp + d.divider),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .vibeClickable(onEditBedtime),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconBadge(VibeIcons.Moon, size = 48.dp, iconSize = 20.dp)
                VibeText("Bedtime", captionStyle, alpha = VibeAlpha.Muted)
                TimeWithPeriod(bedTimeStr, bedPeriod, SleepTimeStyle, periodStyle = periodStyle)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .vibeClickable(onEditWakeUp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconBadge(VibeIcons.Sun, size = 48.dp, iconSize = 20.dp)
                VibeText("Wake up", captionStyle, alpha = VibeAlpha.Muted)
                TimeWithPeriod(wakeTimeStr, wakePeriod, SleepTimeStyle, periodStyle = periodStyle)
            }
        }
        VibeText(
            text = AlarmSchedule.formatSleepSummary(config, startWeekOn),
            style = BedtimeProseStyle,
            alpha = ClockProseAlpha,
            modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
        )
        DayPicker(
            orderedDays = orderedDays,
            selectedDays = config.daysOfWeek,
            onToggleDay = onToggleDay,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        BedtimeSwitchRow(
            title = "Bedtime mode",
            subtitle = "Silence calls and notifications, dim the screen",
            checked = config.bedtimeMode,
            onCheckedChange = onBedtimeModeChange,
            leading = { IconBadge(VibeIcons.Moon) },
        )
        BedtimeSwitchRow(
            title = "Sunrise alarm",
            subtitle = "Brighten the screen before the alarm",
            checked = config.sunriseAlarm,
            onCheckedChange = onSunriseAlarmChange,
            leading = { IconBadge(VibeIcons.Sun) },
        )
        BedtimeSwitchRow(
            title = "Wind down reminder",
            subtitle = "30 minutes before bedtime",
            checked = config.windDownReminder,
            onCheckedChange = onWindDownChange,
            leading = { IconBadge(VibeIcons.Bell) },
        )
        BedtimeListRow(
            title = "Sleep sounds",
            subtitle = config.sleepSound,
            leading = { IconBadge(VibeIcons.Music) },
            onClick = onClickSleepSounds,
        )
        BedtimeListRow(
            title = "Recent sleep",
            subtitle = recentSleepSubtitle,
            leading = { IconBadge(VibeIcons.Hourglass) },
            onClick = onClickRecentSleep,
        )
    }
}

@Composable
private fun BedtimeSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    leading: @Composable () -> Unit,
) {
    BedtimeListRow(
        title = title,
        subtitle = subtitle,
        leading = leading,
        trailing = { VibeSwitch(checked, onCheckedChange, contentDescription = title) },
    )
}

@Composable
private fun BedtimeListRow(
    title: String,
    subtitle: String,
    leading: @Composable () -> Unit,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val d = VibeTheme.dimens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(76.dp)
            .bottomDivider()
            .vibeClickable(onClick, Role.Button)
            .padding(bottom = d.divider),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = CssFloorCenterVertically,
    ) {
        leading()
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RowTitle(title)
            RowSubtitle(subtitle)
        }
        trailing?.invoke(this)
    }
}
