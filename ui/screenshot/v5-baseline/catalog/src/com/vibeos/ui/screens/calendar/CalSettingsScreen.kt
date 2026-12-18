package com.vibeos.ui.screens.calendar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.vibeTextStyle

/** The calendars the phone shows, and whether each starts shown. */
private val Calendars = listOf(
    "Personal" to true,
    "Work" to true,
    "Birthdays" to true,
    "Holidays in United States" to true,
    "Holidays in Greece" to false,
)

/** Calendar › Settings (mockup CalSettings). */
@Composable
fun CalSettingsScreen(nav: Navigator) {
    var deviceTimeZone by rememberSaveable { mutableStateOf(true) }
    var showDeclined by rememberSaveable { mutableStateOf(false) }
    var weekNumber by rememberSaveable { mutableStateOf(false) }
    var dimPast by rememberSaveable { mutableStateOf(true) }
    var shown by rememberSaveable { mutableStateOf(Calendars.map { it.second }) }

    ListScreen(
        header = {
            ScreenHeader(title = "Settings", nav = HeaderNav.back({ nav.back(Route.CalMonth) }))
        },
    ) {
        SectionLabel("General", top = 8.dp)
        ListRow(title = "Start of the week", onClick = {}, trailing = { RowValue("Sunday") })
        SwitchRow(
            title = "Use device time zone",
            subtitle = "Pacific Standard Time",
            checked = deviceTimeZone,
            onCheckedChange = { deviceTimeZone = it },
        )
        ListRow(title = "Default event duration", onClick = {}, trailing = { RowValue("60 minutes") })
        SwitchRow(title = "Show declined events", checked = showDeclined, onCheckedChange = { showDeclined = it })
        SwitchRow(title = "Show week number", checked = weekNumber, onCheckedChange = { weekNumber = it })
        SwitchRow(title = "Dim past events", checked = dimPast, onCheckedChange = { dimPast = it })
        ListRow(title = "Default notification", onClick = {}, trailing = { RowValue("30 minutes before") })
        ListRow(title = "Notification settings", onClick = {}, leading = { IconBadge(VibeIcons.Bell) })
        ListRow(
            title = "Quick responses",
            subtitle = "Replies to guests",
            onClick = {},
            leading = { IconBadge(VibeIcons.MessageText) },
        )

        SectionLabel("Calendars", top = 28.dp)
        Calendars.forEachIndexed { i, (name, _) ->
            val on = shown[i]
            ListRow(
                modifier = Modifier.toggleable(
                    value = on,
                    role = Role.Checkbox,
                    onValueChange = { checked -> shown = shown.toMutableList().also { it[i] = checked } },
                ),
                height = 64.dp,
                spacing = 16.dp,
                leading = { CalendarCheck(on) },
            ) {
                VibeTextLine(name, vibeTextStyle(19.sp))
            }
        }
        ListRow(title = "Add calendar", onClick = {}, leading = { IconBadge(VibeIcons.Plus) })
    }
}

/** 24 outlined square (radius 7) with the 10 orange dot when the calendar is shown. */
@Composable
private fun CalendarCheck(checked: Boolean) {
    Box(
        Modifier
            .size(24.dp)
            .vibeOutline(RoundedCornerShape(7.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) AccentDot(size = 10.dp)
    }
}

@VibeScreenPreview
@Composable
private fun CalSettingsPreview() = PreviewFrame { CalSettingsScreen(PreviewNavigator) }
