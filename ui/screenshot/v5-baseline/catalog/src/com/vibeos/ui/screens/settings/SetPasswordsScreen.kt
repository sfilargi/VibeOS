package com.vibeos.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

/** Settings › Passwords and accounts (mockup SetPasswords). */
@Composable
fun SetPasswordsScreen(nav: Navigator) {
    var autoSync by rememberSaveable { mutableStateOf(true) }

    ListScreen(
        header = {
            ScreenHeader(
                title = "Passwords and accounts",
                nav = HeaderNav.back({ nav.back(Route.SetMain) }),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        ListRow(
            title = "Password manager",
            subtitle = "42 saved passwords and passkeys",
            leading = { IconBadge(VibeIcons.Key) },
            onClick = {},
        )
        SettingsBValueRow(title = "Autofill service", value = "Password manager")

        SectionLabel("Accounts")
        ListRow(title = "Personal", subtitle = "you@example.com", leading = { IconBadge(VibeIcons.User) }, onClick = {})
        ListRow(title = "Work", subtitle = "you@work.example.com", leading = { IconBadge(VibeIcons.Building) }, onClick = {})
        ListRow(title = "Add account", leading = { IconBadge(VibeIcons.Plus) }, onClick = {})
        SwitchRow(
            title = "Automatically sync app data",
            checked = autoSync,
            onCheckedChange = { autoSync = it },
        )
    }
}

@VibeScreenPreview
@Composable
private fun SetPasswordsPreview() = PreviewFrame { SetPasswordsScreen(PreviewNavigator) }
