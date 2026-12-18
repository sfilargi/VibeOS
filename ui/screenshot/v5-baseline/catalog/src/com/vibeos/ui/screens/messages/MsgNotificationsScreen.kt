package com.vibeos.ui.screens.messages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** Messages › settings › notifications (mockup MsgNotifications). */
@Composable
fun MsgNotificationsScreen(nav: Navigator) {
    var all by rememberSaveable { mutableStateOf(true) }
    var lock by rememberSaveable { mutableStateOf(true) }
    var pop by rememberSaveable { mutableStateOf(true) }
    var bubbles by rememberSaveable { mutableStateOf(false) }
    var vibrate by rememberSaveable { mutableStateOf(true) }

    ListScreen(
        header = { ScreenHeader(title = "Notifications", nav = HeaderNav.back({ nav.back(Route.MsgSettings) })) },
    ) {
        SwitchRow(
            title = "Show notifications",
            subtitle = "For new messages and replies",
            checked = all,
            onCheckedChange = { all = it },
        )
        SwitchRow(title = "On lock screen", subtitle = "Show message content", checked = lock, onCheckedChange = { lock = it })
        SwitchRow(
            title = "Pop on screen",
            subtitle = "Show a preview at the top of the screen",
            checked = pop,
            onCheckedChange = { pop = it },
        )
        SwitchRow(
            title = "Bubbles",
            subtitle = "Float conversations over other apps",
            checked = bubbles,
            onCheckedChange = { bubbles = it },
        )
        SwitchRow(title = "Vibrate", checked = vibrate, onCheckedChange = { vibrate = it })
        ListRow(title = "Sound", onClick = {}, trailing = { RowValue("Chime") })
        ListRow(title = "Notification dot", onClick = {}, trailing = { RowValue("On") })
    }
}

@VibeScreenPreview
@Composable
private fun MsgNotificationsPreview() = PreviewFrame { MsgNotificationsScreen(PreviewNavigator) }
