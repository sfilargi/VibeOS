package com.vibeos.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.LevelSlider
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme

/**
 * One settings row as data: optional 44 icon badge, title, optional subtitle and the screen it
 * opens ([route] null = a `<button>` with no target yet, still clickable).
 */
internal data class SettingsAEntry(
    val icon: ImageVector?,
    val title: String,
    val subtitle: String? = null,
    val route: Route? = null,
)

/** [SettingsAEntry] drawn as a list row: 76 with a subtitle, 72 without. */
@Composable
internal fun SettingsAEntryRow(entry: SettingsAEntry, nav: Navigator) {
    val icon = entry.icon
    ListRow(
        title = entry.title,
        subtitle = entry.subtitle,
        leading = if (icon != null) {
            { IconBadge(icon) }
        } else {
            null
        },
        onClick = { entry.route?.let { nav.go(it) } },
    )
}

/** 72 row with a trailing muted value (`S6` + `S17`), e.g. "Phone ringtone · Chime". */
@Composable
internal fun SettingsAValueRow(title: String, value: String) {
    ListRow(title = title, onClick = {}, trailing = { RowValue(value) })
}

/** Labelled level (`S59`): 15 / 20 label, 8 gap, the 0–100 ruler; padding 16 top, 12 bottom. */
@Composable
internal fun SettingsALevel(label: String, value: Int, onValueChange: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VibeText(label, VibeTheme.type.bodySmall)
        LevelSlider(value = value, onValueChange = onValueChange, contentDescription = label)
    }
}

/**
 * Summary block at the top of Battery and Storage (`S94`): big number (`S75`), quiet caption
 * (`S95`) and a 28 tall [bar], 10 apart; padding 4 top, 24 bottom, hairline under it.
 */
@Composable
internal fun SettingsASummary(value: String, caption: String, bar: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bottomDivider()
            .padding(top = 4.dp, bottom = 24.dp + VibeTheme.dimens.divider),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        VibeText(value, VibeTheme.type.displayLarge)
        VibeText(caption, VibeTheme.type.label, alpha = VibeAlpha.Quiet)
        bar()
    }
}
