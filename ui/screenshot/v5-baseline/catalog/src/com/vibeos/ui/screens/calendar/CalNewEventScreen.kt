package com.vibeos.ui.screens.calendar

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.UnderlineTextField
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.vibeTextStyle

/** One row of the form: optional icon badge, subtitle and trailing value. */
private class FormRow(
    val title: String,
    val icon: ImageVector? = null,
    val subtitle: String? = null,
    val value: String? = null,
)

/** The rows under "All day", in order. */
private val FormRows = listOf(
    FormRow("Starts", subtitle = "Thursday, Dec 17", value = "5:00 PM"),
    FormRow("Ends", subtitle = "Thursday, Dec 17", value = "6:00 PM"),
    FormRow("Time zone", VibeIcons.Globe, value = "Pacific"),
    FormRow("Repeat", VibeIcons.Refresh, value = "Does not repeat"),
    FormRow("Add people", VibeIcons.Users),
    FormRow("Add location", VibeIcons.MapPin),
    FormRow("Add video conferencing", VibeIcons.Video),
    FormRow("Notification", VibeIcons.Bell, value = "30 minutes before"),
    FormRow("Calendar", VibeIcons.Calendar, value = "Work"),
    FormRow("Show me as", VibeIcons.Eye, value = "Busy"),
    FormRow("Add description", VibeIcons.File),
    FormRow("Add attachment", VibeIcons.Archive),
)

/** Calendar › New event (mockup CalNewEvent). */
@Composable
fun CalNewEventScreen(nav: Navigator) {
    val title = rememberTextFieldState()
    var allDay by rememberSaveable { mutableStateOf(false) }

    ListScreen(
        header = {
            ScreenHeader(
                title = "New event",
                nav = HeaderNav.close({ nav.back(Route.CalMonth) }, label = "Cancel"),
            ) {
                PillButton("Save", onClick = { nav.go(Route.CalSchedule) }, filled = true)
            }
        },
    ) {
        // 52 tall plus the underline, 30 sp ExtraLight; the line turns orange while typing.
        UnderlineTextField(
            state = title,
            placeholder = "Add title",
            height = 52.dp,
            modifier = Modifier.padding(bottom = 12.dp),
            style = vibeTextStyle(30.sp, FontWeight.ExtraLight),
            contentDescription = "Title",
        )
        SwitchRow(
            title = "All day",
            checked = allDay,
            onCheckedChange = { allDay = it },
            leading = { IconBadge(VibeIcons.Clock) },
        )
        FormRows.forEach { row ->
            ListRow(
                title = row.title,
                subtitle = row.subtitle,
                onClick = {},
                leading = if (row.icon != null) {
                    { IconBadge(row.icon) }
                } else {
                    null
                },
                trailing = if (row.value != null) {
                    { RowValue(row.value) }
                } else {
                    null
                },
            )
        }
    }
}

@VibeScreenPreview
@Composable
private fun CalNewEventPreview() = PreviewFrame { CalNewEventScreen(PreviewNavigator) }
