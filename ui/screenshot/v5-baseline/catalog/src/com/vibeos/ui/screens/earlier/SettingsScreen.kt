package com.vibeos.ui.screens.earlier

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.LevelSlider
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private data class Level(val label: String, val initial: Int)

private data class Toggle(val label: String, val initial: Boolean, val onText: String, val offText: String)

private data class SettingLink(val label: String, val value: String = "")

private val Levels = listOf(
    Level("Brightness", 70),
    Level("Volume", 45),
)

private val Toggles = listOf(
    Toggle("Wi-Fi", true, "Connected · Home", "Off"),
    Toggle("Bluetooth", true, "On · No devices", "Off"),
    Toggle("Airplane mode", false, "On", "Off"),
    Toggle("Do not disturb", false, "On", "Off"),
)

private val Links = listOf(
    SettingLink("Display"),
    SettingLink("Sound"),
    SettingLink("Battery", "82%"),
    SettingLink("Security", "PIN"),
    SettingLink("Storage", "64 of 128 GB"),
    SettingLink("About"),
)

/** Trailing value of a link row: 14 / 18, 300, tabular (Muted). */
private val LinkValueStyle = vibeTextStyle(14.sp, FontWeight.Light, 18.sp, tabularNumbers = true)

/** Settings, first draft: levels, switches, then links (mockup Settings). */
@Composable
fun SettingsScreen(nav: Navigator) {
    var levels by rememberSaveable { mutableStateOf(Levels.map { it.initial }) }
    var toggles by rememberSaveable { mutableStateOf(Toggles.map { it.initial }) }

    ListScreen(
        header = { ScreenHeader("Settings", HeaderNav.back({ nav.back(Route.Home) })) },
        topPadding = 124.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Levels.forEachIndexed { index, level ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    VibeText(level.label, VibeTheme.type.bodySmall)
                    LevelSlider(
                        value = levels[index],
                        onValueChange = { v -> levels = levels.toMutableList().also { it[index] = v } },
                        contentDescription = level.label,
                    )
                }
            }
        }
        Spacer(Modifier.height(32.dp))
        Toggles.forEachIndexed { index, toggle ->
            val on = toggles[index]
            SwitchRow(
                title = toggle.label,
                subtitle = if (on) toggle.onText else toggle.offText,
                checked = on,
                onCheckedChange = { v -> toggles = toggles.toMutableList().also { it[index] = v } },
                // S85 is content-box: 72 of content, the hairline below it.
                height = 72.dp + VibeTheme.dimens.divider,
            )
        }
        Spacer(Modifier.height(16.dp))
        Links.forEach { link ->
            ListRow(
                height = 72.dp,
                onClick = {},
                trailing = {
                    VibeTextLine(link.value, LinkValueStyle, alpha = VibeAlpha.Muted)
                    IconBadge(VibeIcons.ArrowRight, size = 40.dp)
                },
            ) {
                RowTitle(link.label)
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun SettingsPreview() = PreviewFrame { SettingsScreen(PreviewNavigator) }
