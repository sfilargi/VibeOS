package com.vibeos.ui.screens.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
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
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

/** Clock › Settings (mockup ClockSettings). */
@Composable
fun ClockSettingsScreen(nav: Navigator) {
    var autoHome by rememberSaveable { mutableStateOf(true) }
    var upcoming by rememberSaveable { mutableStateOf(true) }
    var timerVibrate by rememberSaveable { mutableStateOf(true) }
    var alarmVolume by rememberSaveable { mutableIntStateOf(75) }

    ListScreen(
        header = { ScreenHeader(title = "Settings", nav = HeaderNav.back({ nav.back(Route.ClockAlarm) })) },
    ) {
        SectionLabel("Clock", top = 8.dp)
        ListRow(title = "Style", trailing = { RowValue("Digital") }, onClick = {})
        SwitchRow(
            title = "Automatic home clock",
            subtitle = "Show home time when travelling",
            checked = autoHome,
            onCheckedChange = { autoHome = it },
        )
        ListRow(title = "Home time zone", trailing = { RowValue("Los Angeles") }, onClick = {})
        ListRow(title = "Change date and time", subtitle = "Opens system settings", onClick = {})

        SectionLabel("Alarms")
        ListRow(title = "Silence after", trailing = { RowValue("10 minutes") }, onClick = {})
        ListRow(title = "Snooze length", trailing = { RowValue("10 minutes") }, onClick = {})
        Column(
            modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VibeText("Alarm volume", VibeTheme.type.bodySmall)
            LevelSlider(alarmVolume, { alarmVolume = it }, contentDescription = "Alarm volume")
        }
        ListRow(title = "Gradually increase volume", trailing = { RowValue("Off") }, onClick = {})
        ListRow(title = "Volume buttons", trailing = { RowValue("Control volume") }, onClick = {})
        ListRow(title = "Start week on", trailing = { RowValue("Sunday") }, onClick = {})
        SwitchRow(
            title = "Upcoming alarm notification",
            subtitle = "Shown 2 hours before",
            checked = upcoming,
            onCheckedChange = { upcoming = it },
        )

        SectionLabel("Timers")
        ListRow(title = "Timer sound", trailing = { RowValue("Timer expired") }, onClick = {})
        SwitchRow(title = "Vibrate", checked = timerVibrate, onCheckedChange = { timerVibrate = it })

        SectionLabel("Screen saver")
        ListRow(
            title = "Screen saver",
            subtitle = "Digital clock, night mode",
            leading = { IconBadge(VibeIcons.Moon) },
            onClick = {},
        )
    }
}

@VibeScreenPreview
@Composable
private fun ClockSettingsPreview() = PreviewFrame { ClockSettingsScreen(PreviewNavigator) }
