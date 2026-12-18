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
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.FloatingCircleButton
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme

private data class Alarm(val label: String, val time: String, val period: String, val repeat: String)

/** The open alarm at the top of the list. */
private val WakeUp = Alarm("Wake up", "6:30", "AM", "")

/** The closed alarms under it. */
private val OtherAlarms = listOf(
    Alarm("Weekend", "7:45", "AM", "Sat, Sun"),
    Alarm("Leave for Mom’s", "5:15", "PM", "Sun, Dec 20"),
    Alarm("Medication", "9:00", "PM", "Every day"),
)

/** Clock › Alarm (mockup ClockAlarm). */
@Composable
fun ClockAlarmScreen(nav: Navigator) {
    val d = VibeTheme.dimens
    var wakeUpOn by rememberSaveable { mutableStateOf(true) }
    var vibrate by rememberSaveable { mutableStateOf(true) }
    var othersOn by rememberSaveable { mutableStateOf(listOf(false, true, false)) }
    var days by rememberSaveable { mutableStateOf(listOf(false, true, true, true, true, true, false)) }

    ListScreen(
        header = { ClockHeader(nav) },
        bottomPadding = 210.dp,
        overlay = {
            FloatingCircleButton(
                icon = VibeIcons.Plus,
                contentDescription = "Add alarm",
                onClick = {},
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = d.pageMargin, bottom = 132.dp),
            )
            ClockTabs(Route.ClockAlarm, nav)
        },
    ) {
        // The open alarm: padding 8 / 20, hairline under it (outside the padding).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(top = 8.dp, bottom = 20.dp + d.divider),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(d.gap), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VibeText(WakeUp.label, ClockCaptionStyle, alpha = VibeAlpha.Muted)
                    TimeWithPeriod(WakeUp.time, WakeUp.period, VibeTheme.type.displayLarge)
                }
                VibeSwitch(wakeUpOn, { wakeUpOn = it }, contentDescription = "Alarm ${WakeUp.time} ${WakeUp.period}")
            }
            DayPicker(days, onFlip = { days = days.flipped(it) })
            VibeText(daySummary(days), ClockCaptionStyle, alpha = VibeAlpha.Muted)
            Column {
                ListRow(
                    title = "Ringtone",
                    leading = { IconBadge(VibeIcons.Bell) },
                    trailing = { RowValue("Morning") },
                    onClick = {},
                )
                SwitchRow(
                    title = "Vibrate",
                    checked = vibrate,
                    onCheckedChange = { vibrate = it },
                    leading = { IconBadge(VibeIcons.Vibrate) },
                )
                ListRow(title = "Delete alarm", leading = { IconBadge(VibeIcons.Trash) }, onClick = {})
            }
        }

        // Closed alarms: 112 rows (content-box, so the hairline is under the 112).
        OtherAlarms.forEachIndexed { i, alarm ->
            ListRow(
                height = 112.dp + d.divider,
                trailing = {
                    VibeSwitch(
                        checked = othersOn[i],
                        onCheckedChange = { on -> othersOn = othersOn.mapIndexed { j, v -> if (j == i) on else v } },
                        contentDescription = "Alarm ${alarm.time} ${alarm.period}",
                    )
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VibeText(alarm.label, ClockCaptionStyle, alpha = VibeAlpha.Muted)
                    TimeWithPeriod(alarm.time, alarm.period, VibeTheme.type.displayMedium)
                    VibeText(alarm.repeat, ClockCaptionStyle, alpha = VibeAlpha.Muted)
                }
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun ClockAlarmPreview() = PreviewFrame { ClockAlarmScreen(PreviewNavigator) }
