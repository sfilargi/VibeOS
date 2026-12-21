/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.charging

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.HaloSize
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlin.math.roundToInt

/**
 * Shared VibeOS v5 building blocks for `VibeOSMacanCharging` screens and system dialogs,
 * following `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsV5Parts.kt` and
 * `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsV5DeviceScreens.kt`
 * (`SetBatteryScreen`, `SetAboutScreen`).
 */

/** Summary block at the top of Battery health and Battery information (mockup `SetBattery` `S94`). */
@Composable
internal fun ChargingSummary(
    value: String,
    caption: String,
    valueStyle: TextStyle = VibeTheme.type.displayLarge,
    valueColor: Color = VibeTheme.colors.content,
    valueAlpha: Float = 1f,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bottomDivider()
            .padding(top = 4.dp, bottom = 24.dp + VibeTheme.dimens.divider),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        VibeText(
            text = value,
            style = valueStyle,
            color = valueColor,
            alpha = valueAlpha,
        )
        VibeText(
            text = caption,
            style = VibeTheme.type.label,
            alpha = VibeAlpha.Quiet,
        )
        content()
    }
}

/**
 * Capsule capacity bar matching `SetBatteryScreen`'s `BatteryBar`
 * (`SettingsV5DeviceScreens.kt:309-325`): 28 dp tall outlined capsule (`vibeOutline` +
 * `cssBorderInset() + 4.dp` inner padding) with rounded fill.
 */
@Composable
internal fun ChargingCapacityBar(
    fraction: Float,
    accentFill: Boolean = false,
) {
    val borderInset = cssBorderInset()
    val fillColor = if (accentFill) VibeTheme.colors.accent else VibeTheme.colors.content
    Box(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .vibeOutline(RoundedCornerShape(14.dp))
            .padding(borderInset + 4.dp)
            .clearAndSetSemantics {},
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(fillColor, RoundedCornerShape(10.dp)),
        )
    }
}

/**
 * Outlined v5 warning card replacing Material `BannerMessagePreference`. Uses the v5
 * black/cream/orange palette only (`vibeOutline`, `cssBorderInset`, `AccentDot`).
 */
@Composable
internal fun ChargingWarningBanner(
    text: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val borderInset = cssBorderInset()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .vibeOutline(shape)
            .padding(borderInset + 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AccentDot(size = 8.dp, modifier = Modifier.padding(top = 5.dp))
        VibeText(
            text = text,
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Quiet,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Variable-height v5 switch row (`minHeight = 76.dp`, `bottomDivider`, `VibeSwitch`) supporting
 * multi-line wrapping descriptions and a dimmed non-interactive disabled state.
 */
@Composable
internal fun ChargingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val d = VibeTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (subtitle != null) 76.dp else 72.dp)
            .bottomDivider()
            .then(
                if (enabled) {
                    Modifier.vibeClickable(onClick = { onCheckedChange(!checked) }, role = Role.Switch)
                } else {
                    Modifier.semantics { disabled() }
                },
            )
            .padding(top = 14.dp, bottom = 14.dp + d.divider)
            .alpha(if (enabled) 1f else VibeAlpha.Placeholder),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RowTitle(title)
            if (subtitle != null) {
                VibeText(subtitle, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
            }
        }
        if (enabled) {
            VibeSwitch(checked = checked, onCheckedChange = onCheckedChange, contentDescription = title)
        } else {
            DisabledVibeSwitch(checked = checked, contentDescription = title)
        }
    }
}

/** Non-interactive visual representation of `VibeSwitch` for disabled controls. */
@Composable
private fun DisabledVibeSwitch(
    checked: Boolean,
    contentDescription: String,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .size(width = 60.dp, height = 36.dp)
            .clip(shape)
            .vibeOutline(shape)
            .semantics {
                this.contentDescription = contentDescription
                disabled()
            }
            .padding(cssBorderInset() + 3.dp),
        horizontalArrangement = if (checked) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { AccentDot() }
        }
        Box(Modifier.size(27.dp).background(VibeTheme.colors.content, CircleShape))
    }
}

/**
 * Variable-height v5 read-only info row (`minHeight = 76.dp`, `bottomDivider`) for multi-line
 * descriptions such as Battery Booster or the internet-required First use notice.
 */
@Composable
internal fun ChargingInfoRow(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    val d = VibeTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .bottomDivider()
            .padding(top = 14.dp, bottom = 14.dp + d.divider),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RowTitle(title)
            VibeText(subtitle, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
        }
    }
}

/**
 * Single-line v5 row with a trailing muted value (`ListRow` + `RowValue`), optionally disabled
 * (e.g. "Charged by" when Smart charging is off).
 */
@Composable
internal fun ChargingValueRow(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    ListRow(
        title = title,
        modifier = modifier
            .alpha(if (enabled) 1f else VibeAlpha.Placeholder)
            .then(if (!enabled) Modifier.semantics { disabled() } else Modifier),
        onClick = if (enabled) onClick else null,
        trailing = { RowValue(value) },
    )
}

/**
 * Labelled stepped ruler slider following `SettingsLevel` (`SettingsV5Parts.kt:203-217`,
 * mockups `SetSound`/`SetDisplay`), with trailing formatted value and disabled gating.
 */
@Composable
internal fun ChargingScaleRow(
    label: String,
    value: Int,
    valueText: String,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float,
    labels: List<String>,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    divider: Boolean = true,
) {
    val d = VibeTheme.dimens
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (divider) Modifier.bottomDivider() else Modifier)
            .padding(top = 16.dp, bottom = 12.dp + if (divider) d.divider else 0.dp)
            .alpha(if (enabled) 1f else VibeAlpha.Placeholder)
            .then(if (!enabled) Modifier.semantics { disabled() } else Modifier),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeText(label, VibeTheme.type.bodySmall)
            RowValue(valueText)
        }
        ChargingSteppedSlider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            labels = labels,
            contentDescription = label,
            valueText = valueText,
            valueRange = valueRange,
            step = step,
            enabled = enabled,
        )
    }
}

/**
 * Local variant of `ScaleSlider` (`vendor/vibeos/ui/design/.../ScaleSlider.kt:41-147`) whose
 * major ticks align with `labels.size - 1` equal intervals (e.g. 4 intervals for 80/85/90/95/100,
 * 3 intervals for 20/40/60/80) instead of hard-coding 5 intervals (20 ticks), and which disables
 * pointer input and semantics when [enabled] is false. Listed for `v5-design` follow-up.
 */
@Composable
private fun ChargingSteppedSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    labels: List<String>,
    contentDescription: String,
    valueText: String,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    labelWidth: Dp = 28.dp,
) {
    val colors = VibeTheme.colors
    val currentOnChange by rememberUpdatedState(onValueChange)
    val majorIntervals = (labels.size - 1).coerceAtLeast(1)
    val totalTicks = majorIntervals * 4
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(60.dp)
            .semantics {
                this.contentDescription = contentDescription
                stateDescription = valueText
                progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange, steps = (majorIntervals - 1).coerceAtLeast(0))
                if (enabled) {
                    setProgress { target ->
                        val stepped = (target / step).roundToInt() * step
                        currentOnChange(stepped.coerceIn(valueRange.start, valueRange.endInclusive))
                        true
                    }
                } else {
                    disabled()
                }
            },
    ) {
        val start = 12.dp
        val scale = maxWidth - 24.dp
        val span = valueRange.endInclusive - valueRange.start
        fun xFor(v: Float): Dp = start + scale * ((v - valueRange.start) / span)
        fun valueAt(px: Float, density: Float): Float {
            val raw = valueRange.start + ((px / density) - start.value) / scale.value * span
            val stepped = (raw / step).roundToInt() * step
            return stepped.coerceIn(valueRange.start, valueRange.endInclusive)
        }
        val x = xFor(value.coerceIn(valueRange.start, valueRange.endInclusive))

        val pointerModifier = if (enabled) {
            Modifier
                .pointerInput(valueRange, step) {
                    detectTapGestures { currentOnChange(valueAt(it.x, density)) }
                }
                .pointerInput(valueRange, step) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        currentOnChange(valueAt(change.position.x, density))
                    }
                }
        } else {
            Modifier
        }

        Canvas(Modifier.fillMaxSize().then(pointerModifier)) {
            val fillW = (x - 11.dp).toPx().coerceAtLeast(0f)
            drawRoundRect(
                color = colors.content.copy(alpha = VibeAlpha.Tint),
                topLeft = Offset(11.dp.toPx(), 30.dp.toPx()),
                size = Size(fillW, 28.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
            for (i in 0..totalTicks) {
                val h = when {
                    i % 4 == 0 -> 22.dp
                    i % 2 == 0 -> 14.dp
                    else -> 8.dp
                }
                val tx = ((start + scale * (i / totalTicks.toFloat())).toPx() * 2).roundToInt() / 2f
                drawRect(
                    color = colors.content,
                    topLeft = Offset(tx, (56.dp - h).toPx()),
                    size = Size(1.dp.toPx(), h.toPx()),
                )
            }
            drawRoundRect(
                color = colors.accent,
                topLeft = Offset((x - 1.dp).toPx(), 24.dp.toPx()),
                size = Size(2.dp.toPx(), 34.dp.toPx()),
                cornerRadius = CornerRadius(1.dp.toPx()),
            )
            drawRoundRect(
                color = colors.accent,
                topLeft = Offset((x - 8.dp).toPx(), 56.dp.toPx()),
                size = Size(16.dp.toPx(), 5.dp.toPx()),
                cornerRadius = CornerRadius(2.5.dp.toPx()),
            )
        }
        labels.forEachIndexed { i, text ->
            Box(
                Modifier
                    .offset(x = start + scale * (i / majorIntervals.toFloat()) - labelWidth / 2, y = 4.dp)
                    .width(labelWidth),
            ) {
                VibeText(
                    text = text,
                    style = VibeTheme.type.scale,
                    alpha = VibeAlpha.Soft,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Footnote under a section or slider (`13 sp / 1.45 em` at Muted, 16 dp top; `SettingsBParts.kt:58-67`). */
@Composable
internal fun ChargingFootnote(
    text: String,
    modifier: Modifier = Modifier,
) {
    VibeText(
        text = text,
        style = vibeTextStyle(13.sp, lineHeight = 1.45.em),
        alpha = VibeAlpha.Muted,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    )
}

/**
 * Outlined v5 alert dialog card used by `VibeSystemDialog` (for `Protection` notify-code
 * alerts and `Thermal` high-temperature shutdown countdown) and screenshot tests.
 */
@Composable
fun ChargingAlertCard(
    title: String?,
    message: String,
    positiveLabel: String,
    negativeLabel: String?,
    onPositive: () -> Unit,
    onNegative: (() -> Unit)? = null,
    urgent: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    val borderInset = cssBorderInset()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .blackHalo(shape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
            .background(VibeTheme.colors.background, shape)
            .vibeOutline(shape)
            .padding(borderInset + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!title.isNullOrBlank()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (urgent) {
                    AccentDot(size = 8.dp)
                }
                VibeText(
                    text = title,
                    style = vibeTextStyle(21.sp, lineHeight = 26.sp),
                )
            }
            VibeText(
                text = message.trim(),
                style = vibeTextStyle(15.sp, lineHeight = 22.sp),
                alpha = VibeAlpha.Quiet,
            )
        } else if (urgent) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                AccentDot(size = 8.dp, modifier = Modifier.padding(top = 7.dp))
                VibeText(
                    text = message.trim(),
                    style = vibeTextStyle(15.sp, lineHeight = 22.sp),
                    alpha = VibeAlpha.Quiet,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            VibeText(
                text = message.trim(),
                style = vibeTextStyle(15.sp, lineHeight = 22.sp),
                alpha = VibeAlpha.Quiet,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!negativeLabel.isNullOrBlank()) {
                PillButton(
                    text = negativeLabel,
                    onClick = onNegative ?: {},
                    filled = false,
                )
            }
            PillButton(
                text = positiveLabel,
                onClick = onPositive,
                filled = true,
            )
        }
    }
}
