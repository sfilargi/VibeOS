/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.FloatingCircleButton
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import java.time.DayOfWeek
import java.time.ZoneId

/** Display data for one alarm card on the v5 Clock › Alarm screen. */
data class AlarmRowModel(
    val id: Long,
    val label: String,
    val time: String,
    val period: String,
    val enabled: Boolean,
    val daysOfWeek: Set<DayOfWeek>,
    val repeatSummary: String,
    val soundLabel: String,
    val vibrate: Boolean,
)

/**
 * Clock › Alarm (mockup `ClockAlarm.dc.html`).
 *
 * The expanded alarm (`expandedAlarmId`, defaulting to the first alarm when set) exposes inline
 * day toggles, ringtone, vibrate, and delete rows; collapsed alarms sit beneath it in 112 dp rows.
 */
@Composable
fun ClockAlarmV5Screen(
    alarms: List<AlarmRowModel>,
    expandedAlarmId: Long?,
    startWeekOn: DayOfWeek = DayOfWeek.SUNDAY,
    onSelectExpanded: (Long) -> Unit = {},
    onToggleAlarm: (Long, Boolean) -> Unit = { _, _ -> },
    onToggleDay: (Long, DayOfWeek) -> Unit = { _, _ -> },
    onClickRingtone: (Long) -> Unit = {},
    onToggleVibrate: (Long, Boolean) -> Unit = { _, _ -> },
    onDeleteAlarm: (Long) -> Unit = {},
    onEditAlarm: (Long) -> Unit = {},
    onAddAlarm: () -> Unit = {},
    onSelectTab: (ClockTab) -> Unit = {},
    onHome: () -> Unit = {},
    onSettings: () -> Unit = {},
) {
    val d = VibeTheme.dimens
    val orderedDays = AlarmSchedule.daysStartingOn(startWeekOn)
    val captionStyle = ClockCaptionStyle.withCssNormalLineHeight()

    ListScreen(
        header = { ClockHeader(onHome = onHome, onSettings = onSettings) },
        bottomPadding = 210.dp,
        overlay = {
            // BottomBar is z-index: 3, Add-alarm FAB is z-index: 4 in ClockAlarm.dc.html.
            ClockTabs(ClockTab.Alarm, onSelectTab)
            FloatingCircleButton(
                icon = VibeIcons.Plus,
                contentDescription = "Add alarm",
                onClick = onAddAlarm,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = d.pageMargin, bottom = 132.dp),
            )
        },
    ) {
        if (alarms.isEmpty()) {
            VibeText(
                text = "No alarms",
                style = VibeTheme.type.body,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
            return@ListScreen
        }

        alarms.forEach { alarm ->
            if (alarm.id == expandedAlarmId) {
                // Open alarm: padding 8 / 20, hairline under it (outside the padding).
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bottomDivider()
                        .padding(top = 8.dp, bottom = 20.dp + d.divider),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(d.gap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .vibeClickable({ onEditAlarm(alarm.id) }),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (alarm.label.isNotEmpty()) {
                                VibeText(alarm.label, captionStyle, alpha = VibeAlpha.Muted)
                            }
                            TimeWithPeriod(alarm.time, alarm.period, VibeTheme.type.displayLarge)
                        }
                        VibeSwitch(
                            checked = alarm.enabled,
                            onCheckedChange = { onToggleAlarm(alarm.id, it) },
                            contentDescription = "Alarm ${alarm.time} ${alarm.period}",
                        )
                    }
                    DayPicker(
                        orderedDays = orderedDays,
                        selectedDays = alarm.daysOfWeek,
                        onToggleDay = { day -> onToggleDay(alarm.id, day) },
                    )
                    VibeText(alarm.repeatSummary, captionStyle, alpha = VibeAlpha.Muted)
                    Column {
                        ListRow(
                            title = "Ringtone",
                            leading = { IconBadge(VibeIcons.Bell) },
                            trailing = { RowValue(alarm.soundLabel) },
                            onClick = { onClickRingtone(alarm.id) },
                        )
                        SwitchRow(
                            title = "Vibrate",
                            checked = alarm.vibrate,
                            onCheckedChange = { onToggleVibrate(alarm.id, it) },
                            leading = { IconBadge(VibeIcons.Vibrate) },
                        )
                        ListRow(
                            title = "Delete alarm",
                            leading = { IconBadge(VibeIcons.Trash) },
                            onClick = { onDeleteAlarm(alarm.id) },
                        )
                    }
                }
            } else {
                // Collapsed alarm: 112 content-box row with hairline under it.
                ListRow(
                    height = 112.dp + d.divider,
                    onClick = { onSelectExpanded(alarm.id) },
                    trailing = {
                        VibeSwitch(
                            checked = alarm.enabled,
                            onCheckedChange = { onToggleAlarm(alarm.id, it) },
                            contentDescription = "Alarm ${alarm.time} ${alarm.period}",
                        )
                    },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (alarm.label.isNotEmpty()) {
                            VibeText(alarm.label, captionStyle, alpha = VibeAlpha.Muted)
                        }
                        TimeWithPeriod(alarm.time, alarm.period, VibeTheme.type.displayMedium)
                        VibeText(alarm.repeatSummary, captionStyle, alpha = VibeAlpha.Muted)
                    }
                }
            }
        }
    }
}

/** Maps a persisted [Alarm] into an [AlarmRowModel] for [ClockAlarmV5Screen]. */
internal fun Alarm.toRowModel(
    nowMillis: Long,
    zone: ZoneId,
    startWeekOn: DayOfWeek,
    isExpanded: Boolean,
): AlarmRowModel {
    val (timeStr, periodStr) = AlarmSchedule.formatTime12h(hour, minute)
    val repeat = if (isExpanded) {
        AlarmSchedule.formatRepeatSummary(daysOfWeek, startWeekOn)
    } else {
        AlarmSchedule.formatV5AlarmRepeat(this, nowMillis, zone, startWeekOn)
    }
    return AlarmRowModel(
        id = id,
        label = label.ifBlank { "Alarm" },
        time = timeStr,
        period = periodStr,
        enabled = enabled,
        daysOfWeek = daysOfWeek,
        repeatSummary = repeat,
        soundLabel = sound.displayName,
        vibrate = vibrate,
    )
}
