package com.vibeos.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The mockup refreshes the shown date and time every 15 s. */
private const val ClockTickMillis = 15_000L

/** "December 17, 2026" (en-US long date). */
private val DateFormat = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)

/** "2:40 PM" (en-US, 12-hour) or "14:40" (24-hour). */
private val Time12Format = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val Time24Format = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

/** Settings › System › Date and time (mockup SetDateTime). */
@Composable
fun SetDateTimeScreen(nav: Navigator) {
    var autoTime by rememberSaveable { mutableStateOf(true) }
    var autoTimeZone by rememberSaveable { mutableStateOf(true) }
    var localeDefault by rememberSaveable { mutableStateOf(true) }
    var use24Hour by rememberSaveable { mutableStateOf(false) }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(ClockTickMillis)
            now = System.currentTimeMillis()
        }
    }
    val dateTime = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    val date = DateFormat.format(dateTime)
    val time = (if (use24Hour) Time24Format else Time12Format).format(dateTime)

    ListScreen(
        header = {
            ScreenHeader(
                title = "Date and time",
                nav = HeaderNav.back({ nav.back(Route.SetSystem) }),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SwitchRow(
            title = "Set time automatically",
            subtitle = "Use network-provided time",
            checked = autoTime,
            onCheckedChange = { autoTime = it },
        )
        SettingsBValueRow(title = "Date", value = date)
        SettingsBValueRow(title = "Time", value = time)

        SectionLabel("Time zone")
        SwitchRow(
            title = "Set time zone automatically",
            subtitle = "Use location",
            checked = autoTimeZone,
            onCheckedChange = { autoTimeZone = it },
        )
        SettingsBValueRow(
            title = "Time zone",
            subtitle = "GMT−08:00 Pacific Standard Time",
            value = "Los Angeles",
        )

        SectionLabel("Time format")
        SwitchRow(
            title = "Use locale default",
            checked = localeDefault,
            onCheckedChange = { localeDefault = it },
        )
        SwitchRow(
            title = "Use 24-hour format",
            subtitle = "13:00",
            checked = use24Hour,
            onCheckedChange = { use24Hour = it },
        )
    }
}

@VibeScreenPreview
@Composable
private fun SetDateTimePreview() = PreviewFrame { SetDateTimeScreen(PreviewNavigator) }
