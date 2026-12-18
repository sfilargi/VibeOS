/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.nfcse

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme

/**
 * VibeOS v5 building blocks for `VibeOSMacanNfcSe`, following
 * `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsV5Parts.kt`,
 * `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsV5SystemScreens.kt`
 * (`SetAboutScreen`), and `vendor/vibeos/devices/macan/charging/ui/.../ChargingV5Parts.kt`.
 */

/** Outlined v5 notice card with leading orange [AccentDot] (used when NFC is turned off). */
@Composable
internal fun NfcNoticeCard(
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
 * Single-choice v5 list row (`minHeight = 72.dp`, `bottomDivider`) with a leading badge
 * and a trailing cream-ring radio indicator (orange [AccentDot] when [selected]).
 */
@Composable
internal fun NfcRadioRow(
    title: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    val d = VibeTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .bottomDivider()
            .then(
                if (enabled) {
                    Modifier.selectable(
                        selected = selected,
                        role = Role.RadioButton,
                        onClick = onClick,
                    )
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
        }
        Box(
            modifier = Modifier
                .size(24.dp)
                .vibeOutline(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                AccentDot(size = 10.dp)
            }
        }
    }
}

/**
 * Variable-height v5 switch row (`minHeight = 76.dp`, `bottomDivider`, `VibeSwitch`) supporting
 * multi-line wrapping descriptions.
 */
@Composable
internal fun NfcSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val d = VibeTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (subtitle != null) 76.dp else 72.dp)
            .bottomDivider()
            .vibeClickable(onClick = { onCheckedChange(!checked) }, role = Role.Switch)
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
            if (subtitle != null) {
                VibeText(subtitle, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
            }
        }
        VibeSwitch(checked = checked, onCheckedChange = onCheckedChange, contentDescription = title)
    }
}

/** Variable-height read-only v5 info row (`minHeight = 76.dp`, `bottomDivider`). */
@Composable
internal fun NfcInfoRow(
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
 * Read-only key/value diagnostic row matching `SetAboutScreen`'s `SettingsValueRow`
 * (`SettingsV5SystemScreens.kt:865-874`). When [multilineValue] is true, the value wraps cleanly
 * beneath the title so long OMAPI reader lists or error messages are never truncated.
 */
@Composable
internal fun NfcDiagnosticRow(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    multilineValue: Boolean = false,
) {
    val d = VibeTheme.dimens
    if (multilineValue) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .bottomDivider()
                .padding(top = 14.dp, bottom = 14.dp + d.divider),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RowTitle(title)
            VibeText(
                text = value,
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
            )
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .bottomDivider()
                .padding(top = 14.dp, bottom = 14.dp + d.divider),
            horizontalArrangement = Arrangement.spacedBy(d.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowTitle(title, modifier = Modifier.weight(1f))
            RowValue(value)
        }
    }
}

/**
 * Outlined v5 card pairing a proportional rear OnePlus 15R (`macan`, 68 x 146 mm, tap center
 * x = 34 mm, y = 48 mm) NFC antenna illustration with guidance copy.
 */
@Composable
internal fun NfcAntennaHintCard(
    bodyText: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    val borderInset = cssBorderInset()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .vibeOutline(shape)
            .padding(borderInset + 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NfcAntennaDiagram(
            modifier = Modifier
                .size(width = 76.dp, height = 163.dp)
                .clearAndSetSemantics {},
        )
        VibeText(
            text = bodyText,
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Quiet,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Monoline VibeOS v5 vector diagram of `macan`'s rear NFC detection point
 * (`68 mm x 146 mm`, tap center `x = 34 mm, y = 48 mm`), drawn strictly with theme tokens.
 */
@Composable
private fun NfcAntennaDiagram(modifier: Modifier = Modifier) {
    val content = VibeTheme.colors.content
    val accent = VibeTheme.colors.accent
    val line = VibeTheme.colors.line
    val bodyFill = content.copy(alpha = 0.06f)
    val lensStroke = content.copy(alpha = VibeAlpha.Muted)
    val accentGlow = accent.copy(alpha = VibeAlpha.Tint)

    Canvas(modifier = modifier) {
        val strokePx = 1.5.dp.toPx()
        val fineStrokePx = 1.dp.toPx()
        val half = strokePx / 2f
        val bodyRadius = CornerRadius(11.dp.toPx(), 11.dp.toPx())
        val bodySize = Size(size.width - strokePx, size.height - strokePx)

        // Phone silhouette (68 x 146 mm)
        drawRoundRect(
            color = bodyFill,
            topLeft = Offset(half, half),
            size = bodySize,
            cornerRadius = bodyRadius,
        )
        drawRoundRect(
            color = content,
            topLeft = Offset(half, half),
            size = bodySize,
            cornerRadius = bodyRadius,
            style = Stroke(width = strokePx),
        )

        // Upper-left dual rear camera island
        val camLeft = size.width * 0.10f
        val camTop = size.height * 0.045f
        val camW = size.width * 0.255f
        val camH = size.height * 0.15f
        drawRoundRect(
            color = line,
            topLeft = Offset(camLeft, camTop),
            size = Size(camW, camH),
            cornerRadius = CornerRadius(4.5.dp.toPx(), 4.5.dp.toPx()),
            style = Stroke(width = fineStrokePx),
        )
        val lensCx = camLeft + camW * 0.5f
        val lensR = camW * 0.21f
        drawCircle(
            color = lensStroke,
            radius = lensR,
            center = Offset(lensCx, camTop + camH * 0.30f),
            style = Stroke(width = fineStrokePx),
        )
        drawCircle(
            color = lensStroke,
            radius = lensR,
            center = Offset(lensCx, camTop + camH * 0.70f),
            style = Stroke(width = fineStrokePx),
        )

        // Verified NFC tap center: x = 34/68 (0.50), y = 48/146 (~0.3288)
        val tapCenter = Offset(size.width * (34f / 68f), size.height * (48f / 146f))
        drawCircle(
            color = accentGlow,
            radius = size.width * 0.30f,
            center = tapCenter,
        )
        drawCircle(
            color = line,
            radius = size.width * 0.27f,
            center = tapCenter,
            style = Stroke(width = fineStrokePx),
        )
        drawCircle(
            color = lensStroke,
            radius = size.width * 0.195f,
            center = tapCenter,
            style = Stroke(width = strokePx),
        )
        drawCircle(
            color = accent,
            radius = size.width * 0.118f,
            center = tapCenter,
            style = Stroke(width = strokePx),
        )
        drawCircle(
            color = accent,
            radius = size.width * 0.05f,
            center = tapCenter,
        )
    }
}
