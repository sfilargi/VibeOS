/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.LevelSlider
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme

/**
 * Clock › Settings (mockup `ClockSettings.dc.html`).
 */
@Composable
fun ClockSettingsV5Screen(
    settings: ClockSettingsState,
    homeTimeZoneLabel: String,
    alarmVolumePercent: Int,
    timerSoundLabel: String = settings.timerSound.displayName,
    onAutoHomeClockChange: (Boolean) -> Unit = {},
    onClickStyle: () -> Unit = {},
    onClickHomeTimeZone: () -> Unit = {},
    onClickChangeDateTime: () -> Unit = {},
    onClickSilenceAfter: () -> Unit = {},
    onClickSnoozeLength: () -> Unit = {},
    onAlarmVolumeChange: (Int) -> Unit = {},
    onClickGradualVolume: () -> Unit = {},
    onClickVolumeButtons: () -> Unit = {},
    onClickStartWeekOn: () -> Unit = {},
    onUpcomingAlarmNotifChange: (Boolean) -> Unit = {},
    onClickTimerSound: () -> Unit = {},
    onTimerVibrateChange: (Boolean) -> Unit = {},
    onClickScreenSaver: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = { ScreenHeader(title = "Settings", nav = HeaderNav.back(onBack)) },
    ) {
        SectionLabel("Clock", top = 8.dp)
        ListRow(
            title = "Style",
            trailing = { RowValue(settings.style) },
            onClick = onClickStyle,
        )
        SwitchRow(
            title = "Automatic home clock",
            subtitle = "Show home time when travelling",
            checked = settings.autoHomeClock,
            onCheckedChange = onAutoHomeClockChange,
        )
        ListRow(
            title = "Home time zone",
            trailing = { RowValue(homeTimeZoneLabel) },
            onClick = onClickHomeTimeZone,
        )
        ListRow(
            title = "Change date and time",
            subtitle = "Opens system settings",
            onClick = onClickChangeDateTime,
        )

        SectionLabel("Alarms")
        ListRow(
            title = "Silence after",
            trailing = { RowValue(settings.silenceAfterLabel()) },
            onClick = onClickSilenceAfter,
        )
        ListRow(
            title = "Snooze length",
            trailing = { RowValue(settings.snoozeLengthLabel()) },
            onClick = onClickSnoozeLength,
        )
        Column(
            modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VibeText("Alarm volume", VibeTheme.type.bodySmall)
            LevelSlider(
                value = alarmVolumePercent,
                onValueChange = onAlarmVolumeChange,
                contentDescription = "Alarm volume",
            )
        }
        ListRow(
            title = "Gradually increase volume",
            trailing = { RowValue(settings.gradualVolumeLabel()) },
            onClick = onClickGradualVolume,
        )
        ListRow(
            title = "Volume buttons",
            trailing = { RowValue(settings.volumeButtonAction.displayName) },
            onClick = onClickVolumeButtons,
        )
        ListRow(
            title = "Start week on",
            trailing = { RowValue(settings.startWeekOn.fullEnglishName()) },
            onClick = onClickStartWeekOn,
        )
        SwitchRow(
            title = "Upcoming alarm notification",
            subtitle = "Shown 2 hours before",
            checked = settings.upcomingAlarmNotification,
            onCheckedChange = onUpcomingAlarmNotifChange,
        )

        SectionLabel("Timers")
        ListRow(
            title = "Timer sound",
            trailing = { RowValue(timerSoundLabel) },
            onClick = onClickTimerSound,
        )
        SwitchRow(
            title = "Vibrate",
            checked = settings.timerVibrate,
            onCheckedChange = onTimerVibrateChange,
        )

        SectionLabel("Screen saver")
        ListRow(
            title = "Screen saver",
            subtitle = "Digital clock, night mode",
            leading = { IconBadge(VibeIcons.Moon) },
            onClick = onClickScreenSaver,
        )
    }
}
