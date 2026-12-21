/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HaloSize
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.LevelSlider
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Shared VibeOS v5 building blocks for RamsSettings screens, ported from
 * handover `SettingsAParts.kt` and `SettingsBParts.kt`.
 */

/**
 * CSS Values 4 "snap as a border width" in Dp, matching `Modifier.vibeOutline` so
 * `box-sizing: border-box` inner padding starts immediately inside the snapped border
 * (4 device px at 3x for 1.5 dp, rather than 4.5 px).
 */
@Composable
internal fun cssBorderInset(width: Dp = VibeTheme.dimens.outline): Dp {
    val density = LocalDensity.current
    return with(density) {
        val px = width.toPx()
        val snapped = when {
            px <= 0f -> 0f
            px < 1f -> 1f
            else -> floor(px)
        }
        snapped.toDp()
    }
}

/**
 * Inter 4.1 `hhea` CSS `line-height: normal` box height (ascender 1984, descender 494 over
 * 2048 units per em, matching `Type.kt` and Blink's integer ascent+descent line box rounding
 * `ceil(ascent_px) + ceil(descent_px)`).
 */
@Composable
internal fun interNormalLineHeight(fontSizeSp: Float): TextUnit {
    val density = LocalDensity.current
    return with(density) {
        val sizePx = fontSizeSp.sp.toPx()
        val linePx = ceil(sizePx * 1984f / 2048f) + ceil(sizePx * 494f / 2048f)
        linePx.toSp()
    }
}

/**
 * Local variant of `VibeSwitch` using CSS-snapped `cssBorderInset() + 3.dp` inner padding
 * (13 px at 3x vs `Controls.kt`'s `4.5.dp = 14 px`, avoiding 1 px knob/dot shift).
 * Listed for `v5-design` follow-up.
 */
@Composable
internal fun SettingsSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(18.dp)
    val inset = cssBorderInset() + 3.dp
    val contentAlpha = if (enabled) 1f else VibeAlpha.Line
    Row(
        modifier = modifier
            .size(width = 60.dp, height = 36.dp)
            .clip(shape)
            .vibeOutline(shape, color = VibeTheme.colors.content.copy(alpha = contentAlpha))
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            )
            .padding(inset),
        horizontalArrangement = if (checked) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { AccentDot() }
        }
        Box(
            Modifier
                .size(27.dp)
                .background(VibeTheme.colors.content.copy(alpha = contentAlpha), CircleShape),
        )
    }
}

/** Local variant of `SwitchRow` using [SettingsSwitch]. */
@Composable
internal fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    height: Dp = if (subtitle != null) 76.dp else 72.dp,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        modifier = modifier,
        height = height,
        onClick = onClick,
        leading = leading,
        trailing = {
            SettingsSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                contentDescription = title,
                enabled = enabled,
            )
        },
    )
}

/** One settings navigation entry: optional 44 dp icon badge, title, optional subtitle, click action. */
internal data class SettingsEntry(
    val icon: ImageVector?,
    val title: String,
    val subtitle: String? = null,
    val onClick: () -> Unit = {},
)

/** [SettingsEntry] drawn as a list row: 76 dp with a subtitle, 72 dp without. */
@Composable
internal fun SettingsEntryRow(entry: SettingsEntry) {
    val icon = entry.icon
    ListRow(
        title = entry.title,
        subtitle = entry.subtitle,
        leading = if (icon != null) {
            { IconBadge(icon) }
        } else {
            null
        },
        onClick = entry.onClick,
    )
}

/**
 * Row with a trailing muted value (`S6` 72 dp / `S10` 76 dp with subtitle).
 * Uses `interNormalLineHeight(15f)` matching CSS `S17` `font-size: 15px` normal line box
 * (listed for `v5-design` `RowValue` follow-up).
 */
@Composable
internal fun SettingsValueRow(
    title: String,
    value: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onClick: () -> Unit = {},
) {
    val valueStyle = VibeTheme.type.bodySmall.copy(
        lineHeight = interNormalLineHeight(15f),
        fontFeatureSettings = "tnum",
    )
    ListRow(
        title = title,
        subtitle = subtitle,
        leading = if (icon != null) {
            { IconBadge(icon) }
        } else {
            null
        },
        onClick = onClick,
        trailing = { VibeTextLine(value, valueStyle, alpha = VibeAlpha.Muted) },
    )
}

/** Labelled level (`S59`): 15 / 20 label, 8 dp gap, 0–100 ruler; 16 dp top, 12 dp bottom. */
@Composable
internal fun SettingsLevel(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
) {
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
 * Summary block at the top of Battery, Storage, Security, Wellbeing, About (`S94`):
 * 56 sp display value (`S75`), 16 sp quiet caption (`S95`), optional bar/chart,
 * 10 dp apart; 4 dp top, 24 dp bottom, hairline under it.
 */
@Composable
internal fun SettingsSummary(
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
        VibeText(
            caption,
            VibeTheme.type.label.copy(lineHeight = interNormalLineHeight(16f)),
            alpha = VibeAlpha.Quiet,
        )
        content()
    }
}

/**
 * Footnote under or above a list (`S187`): 13 / 1.45 at Muted, 16 dp above.
 * Computes the paragraph's block height from exact CSS `round(lineCount * 13 * 1.45 * density)`
 * rather than Android StaticLayout's per-line integer ceiling (`lineCount * round(56.55)` = +1 px
 * on 2-line footnotes).
 */
@Composable
internal fun SettingsFootnote(text: String) {
    val density = LocalDensity.current
    val exactLinePx = with(density) { (13f * 1.45f).sp.toPx() }
    val perLinePx = exactLinePx.roundToInt().coerceAtLeast(1)
    VibeText(
        text = text,
        style = vibeTextStyle(13.sp, lineHeight = 1.45.em),
        alpha = VibeAlpha.Muted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val lineCount = (placeable.height.toFloat() / perLinePx.toFloat()).roundToInt().coerceAtLeast(1)
                val targetHeight = (lineCount * exactLinePx).roundToInt()
                layout(placeable.width, targetHeight) {
                    placeable.placeRelative(0, 0)
                }
            },
    )
}

/**
 * Wraps a Settings screen and displays a concise v5 floating status notice whenever an action
 * fails. Built strictly from existing v5 components (`BottomFloating`, `blackHalo`, `vibeOutline`,
 * `VibeText`, `CircleIconButton`). Renders zero pixels when [errorMessage] is null.
 */
@Composable
fun SettingsActionErrorHost(
    errorMessage: String?,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        content()
        if (!errorMessage.isNullOrBlank()) {
            val shape = RoundedCornerShape(20.dp)
            val borderInset = cssBorderInset()
            BottomFloating {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blackHalo(shape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
                        .clip(shape)
                        .background(VibeTheme.colors.background)
                        .vibeOutline(shape, color = VibeTheme.colors.accent)
                        .padding(
                            start = 16.dp + borderInset,
                            end = 10.dp + borderInset,
                            top = 12.dp + borderInset,
                            bottom = 12.dp + borderInset,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VibeText(
                        text = errorMessage,
                        style = VibeTheme.type.supporting,
                        color = VibeTheme.colors.accent,
                        modifier = Modifier.weight(1f),
                    )
                    CircleIconButton(
                        icon = VibeIcons.Close,
                        contentDescription = "Dismiss error",
                        onClick = onDismiss,
                        size = 32.dp,
                        iconSize = 16.dp,
                        outlined = false,
                    )
                }
            }
        }
    }
}
