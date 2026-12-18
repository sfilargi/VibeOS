/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A 62 dp setting row with a Braun [Toggle] at the right edge.
 *
 * Supports two interaction patterns (DESIGN-RULES.md):
 *  1. Standard switch row (`onOpen == null`): tapping anywhere on the 62 dp row toggles [on]
 *     as a single accessible [Role.Switch] target.
 *  2. Dual-action row (`onOpen != null`, e.g. Clock alarm rows): tapping the text zone opens
 *     the item's page while the right-edge [Toggle] switches [on] independently.
 */
@Deprecated("Replaced by com.vibeos.ui.components.SwitchRow")
@Composable
fun SwitchRow(
    title: String,
    state: String,
    on: Boolean,
    onToggle: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
    onOpen: (() -> Unit)? = null,
    tabularTitle: Boolean = false,
    tabularState: Boolean = false,
) {
    val view = LocalView.current

    if (onOpen != null) {
        val textInteraction = remember { MutableInteractionSource() }
        val pressed by textInteraction.collectIsPressedAsState()
        Row(
            modifier.fillMaxWidth().heightIn(min = Grid.Row),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = Grid.Row)
                    .background(if (pressed) lerp(Rams.Paper, Rams.Ink, 0.06f) else Rams.Paper)
                    .clickable(
                        interactionSource = textInteraction,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "Open $title",
                    ) {
                        view.performHapticFeedback(Haptics.click)
                        onOpen()
                    }
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Label(title, size = 17.sp, tabular = tabularTitle)
                Label(state, size = 13.sp, color = Rams.QuietInk, tabular = tabularState)
            }
            Spacer(Modifier.width(12.dp))
            Toggle(
                checked = on,
                onChange = onToggle,
                description = title,
            )
        }
    } else {
        val rowInteraction = remember { MutableInteractionSource() }
        val rowToggleModifier = if (onToggle != null) {
            Modifier.toggleable(
                value = on,
                interactionSource = rowInteraction,
                indication = null,
                role = Role.Switch,
            ) { next ->
                view.performHapticFeedback(Haptics.tick)
                onToggle(next)
            }
        } else {
            Modifier.semantics(mergeDescendants = true) {
                role = Role.Switch
                toggleableState = ToggleableState(on)
            }
        }
        Row(
            modifier
                .fillMaxWidth()
                .heightIn(min = Grid.Row)
                .then(rowToggleModifier)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Label(title, size = 17.sp, tabular = tabularTitle)
                Label(state, size = 13.sp, color = Rams.QuietInk, tabular = tabularState)
            }
            Spacer(Modifier.width(12.dp))
            ToggleVisual(checked = on, animated = (onToggle != null))
        }
    }
}

/**
 * A 62 dp row that opens another page: title, optional state line beneath in [Rams.QuietInk],
 * and a drawn right-pointing [Arrow] at the right edge.
 */
@Deprecated("Replaced by com.vibeos.ui.components.ListRow")
@Composable
fun PageRow(
    title: String,
    state: String? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    tabularState: Boolean = false,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val clickModifier = if (onClick != null) {
        Modifier
            .background(if (pressed) lerp(Rams.Paper, Rams.Ink, 0.06f) else Rams.Paper)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = "Open $title",
            ) {
                view.performHapticFeedback(Haptics.click)
                onClick()
            }
    } else {
        Modifier
    }

    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Grid.Row)
            .then(clickModifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Label(title, size = 17.sp)
            if (state != null) {
                Label(state, size = 13.sp, color = Rams.QuietInk, tabular = tabularState)
            }
        }
        Spacer(Modifier.width(12.dp))
        Arrow(Rams.Ink, degrees = 180f)
    }
}

/**
 * A 62 dp read-only fact or detail row: title and quiet value beneath, with neither toggle nor arrow.
 * Optional [onClick] supports opening deleted-item inspection pages.
 */
@Deprecated("Replaced by com.vibeos.ui.components.ListRow")
@Composable
fun FactRow(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    tabular: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val clickModifier = if (onClick != null) {
        Modifier
            .background(if (pressed) lerp(Rams.Paper, Rams.Ink, 0.06f) else Rams.Paper)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                view.performHapticFeedback(Haptics.click)
                onClick()
            }
    } else {
        Modifier
    }

    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = Grid.Row)
            .then(clickModifier)
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Label(title, size = 17.sp)
        Label(value, size = 13.sp, color = Rams.QuietInk, tabular = tabular)
    }
}

/**
 * A 64 dp app row: 44 dp tile at the margin, name on the 85 dp text column, optional quiet
 * word suffix (e.g. "Work" for work-profile apps), optional state line (for Place pages),
 * and optional unread orange [Light] at the right edge.
 */
@Deprecated("Replaced by com.vibeos.ui.components.ListRow with IconBadge")
@Composable
fun AppRow(
    name: String,
    glyph: Glyph,
    modifier: Modifier = Modifier,
    monogram: Char = name.firstOrNull() ?: ' ',
    subtitle: String? = null,
    badgeText: String? = null,
    new: Boolean = false,
    place: Place? = null,
    line: Boolean = true,
    day: Int? = null,
    onClick: (() -> Unit)? = null,
    textColor: Color = Rams.Ink,
    quietColor: Color = Rams.QuietInk,
    hairlineColor: Color = Rams.Hairline,
    textShadow: Shadow? = null,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            role = Role.Button,
            onClickLabel = "Open $name",
        ) {
            view.performHapticFeedback(Haptics.click)
            onClick()
        }
    } else {
        Modifier
    }

    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Grid.RowTile)
            .then(clickModifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (place != null) {
            PlaceTile(
                place = place,
                glyph = glyph,
                monogram = monogram,
                size = Grid.Tile,
                pressed = pressed,
                day = day,
            )
        } else {
            AppTile(
                glyph = glyph,
                monogram = monogram,
                size = Grid.Tile,
                pressed = pressed,
                day = day,
            )
        }
        Spacer(Modifier.width(Grid.Text - Grid.Tile))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(name, size = 18.sp, color = textColor, shadow = textShadow)
                if (badgeText != null) {
                    Spacer(Modifier.width(8.dp))
                    Label(badgeText, size = 13.sp, color = quietColor, shadow = textShadow)
                }
            }
            if (subtitle != null) {
                Label(subtitle, size = 14.sp, color = quietColor, shadow = textShadow)
            }
        }
        if (new) {
            Spacer(Modifier.width(12.dp))
            Light(on = true)
        }
    }
    if (line) RowLine(color = hairlineColor)
}

/**
 * A 72 dp Place row for Four-Places Home and All apps: [PlaceTile] at the margin,
 * place title and description on the text column.
 */
@Deprecated("Replaced by VibeOS v5 list rows; Four Places are retired")
@Composable
fun PlaceRow(
    place: Place,
    description: String,
    modifier: Modifier = Modifier,
    showSignal: Boolean = (place == Place.Machine),
    line: Boolean = true,
    onClick: (() -> Unit)? = null,
    textColor: Color = Rams.Ink,
    quietColor: Color = Rams.QuietInk,
    hairlineColor: Color = Rams.Hairline,
    textShadow: Shadow? = null,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            role = Role.Button,
            onClickLabel = "Open ${place.title}",
        ) {
            view.performHapticFeedback(Haptics.click)
            onClick()
        }
    } else {
        Modifier
    }

    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Grid.RowPlace)
            .then(clickModifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaceTile(
            place = place,
            size = Grid.Tile,
            pressed = pressed,
            showSignal = showSignal,
        )
        Spacer(Modifier.width(Grid.Text - Grid.Tile))
        Column(Modifier.weight(1f)) {
            Label(place.title, size = 18.sp, color = textColor, shadow = textShadow)
            Label(description, size = 14.sp, color = quietColor, shadow = textShadow)
        }
    }
    if (line) RowLine(color = hairlineColor)
}

/**
 * The row of everything that arrives (Ledger, Notes, Messages, Mail, Calls, Podcasts):
 * tabular time or date in the 61 dp margin column, content starting on the 85 dp text column.
 */
@Deprecated("Replaced by com.vibeos.ui.components.ListRow")
@Composable
fun TimeRow(
    time: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val clickModifier = if (onClick != null) {
        Modifier
            .background(if (pressed) lerp(Rams.Paper, Rams.Ink, 0.06f) else Rams.Paper)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                view.performHapticFeedback(Haptics.click)
                onClick()
            }
    } else {
        Modifier
    }

    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Grid.MinTarget)
            .then(clickModifier)
            .padding(vertical = 12.dp),
    ) {
        Label(time, Modifier.width(Grid.Text), size = 15.sp, color = Rams.QuietInk, tabular = true)
        Column(Modifier.weight(1f), content = content)
    }
}
