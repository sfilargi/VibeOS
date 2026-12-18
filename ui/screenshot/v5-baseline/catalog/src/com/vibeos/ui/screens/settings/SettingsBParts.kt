package com.vibeos.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/*
 * Pieces shared by the settings sub-screens Security … Display text (and Keyboard settings).
 */

/**
 * The summary block that opens some settings pages (S94): a 56 sp value ("All clear", "82%"),
 * a 16 sp caption at Quiet, then optional [content] (the wellbeing chart). 10 apart, 4 above,
 * 24 below, hairline at the bottom.
 */
@Composable
internal fun SettingsBSummary(
    value: String,
    caption: String,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bottomDivider()
            .padding(top = 4.dp, bottom = 24.dp + VibeTheme.dimens.divider),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        VibeText(value, VibeTheme.type.displayLarge)
        VibeText(caption, VibeTheme.type.label, alpha = VibeAlpha.Quiet)
        content()
    }
}

/** Footnote under a list (S187): 13 / 1.45 at Muted, 16 above. */
@Composable
internal fun SettingsBFootnote(text: String) {
    VibeText(
        text = text,
        style = vibeTextStyle(13.sp, lineHeight = 1.45.em),
        alpha = VibeAlpha.Muted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    )
}

/**
 * A row that shows its current value at the end (S6 72 / S10 76 with a [subtitle]):
 * title, optional leading [icon] badge, trailing [value].
 */
@Composable
internal fun SettingsBValueRow(
    title: String,
    value: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onClick: () -> Unit = {},
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        leading = if (icon != null) {
            { IconBadge(icon) }
        } else {
            null
        },
        onClick = onClick,
        trailing = { RowValue(value) },
    )
}

/** One switch of a run of [SwitchRow]s: its texts and its initial state from the mockup. */
internal data class SettingsBSwitch(
    val title: String,
    val subtitle: String? = null,
    val on: Boolean,
)

/** A run of plain switch rows (no badge), each with its own saved on/off state. */
@Composable
internal fun SettingsBSwitchRows(items: List<SettingsBSwitch>) {
    val on = rememberSettingsBSwitches(items.map { it.on })
    items.forEachIndexed { i, item ->
        SwitchRow(
            title = item.title,
            subtitle = item.subtitle,
            checked = on[i],
            onCheckedChange = { on[i] = it },
        )
    }
}

/** On/off states of several switches, saved across configuration changes. */
@Composable
internal fun rememberSettingsBSwitches(initial: List<Boolean>): SnapshotStateList<Boolean> =
    rememberSaveable(
        saver = listSaver<SnapshotStateList<Boolean>, Boolean>(
            save = { it.toList() },
            restore = { it.toMutableStateList() },
        ),
    ) { initial.toMutableStateList() }
