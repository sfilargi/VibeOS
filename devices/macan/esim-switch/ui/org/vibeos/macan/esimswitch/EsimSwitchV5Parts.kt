/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.esimswitch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.HaloSize
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowTitle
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

/**
 * VibeOS v5 building blocks for `VibeOSMacanEsimSwitch`, following
 * `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsV5Parts.kt`,
 * `vendor/vibeos/devices/macan/nfc-se/ui/org/vibeos/macan/nfcse/NfcSeV5Parts.kt`, and
 * `vendor/vibeos/devices/macan/charging/ui/org/vibeos/macan/charging/ChargingV5Parts.kt`.
 */

/**
 * Variable-height v5 switch row (`minHeight = 76.dp`, `bottomDivider`, [VibeSwitch]) supporting
 * multi-line wrapping summaries and an explicit [enabled] state.
 */
@Composable
internal fun EsimSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val d = VibeTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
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
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RowTitle(title)
            VibeText(subtitle, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
        }
        VibeSwitch(
            checked = checked,
            onCheckedChange = { newValue -> if (enabled) onCheckedChange(newValue) },
            contentDescription = title,
        )
    }
}

/** Variable-height read-only v5 status row (`minHeight = 76.dp`, `bottomDivider`). */
@Composable
internal fun EsimInfoRow(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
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
        trailing?.invoke()
    }
}

/** Variable-height clickable v5 navigation row (`minHeight = 76.dp`, `bottomDivider`) with [enabled]. */
@Composable
internal fun EsimActionRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    val d = VibeTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .bottomDivider()
            .then(
                if (enabled) {
                    Modifier.vibeClickable(onClick = onClick, role = Role.Button)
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
            VibeText(subtitle, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
        }
    }
}

/** Footnote under the list (`13 sp / 1.45 em` at Muted, `16 dp` top; `SettingsV5Parts.kt:254`). */
@Composable
internal fun EsimFootnote(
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
 * Centered v5 confirmation dialog overlay replacing the legacy DeviceDefault `AlertDialog`
 * (`ChargingV5Parts.kt:491-570`).
 */
@Composable
internal fun EsimConfirmDialogOverlay(
    title: String,
    message: String,
    confirmLabel: String,
    cancelLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    val borderInset = cssBorderInset()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VibeTheme.colors.background.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .padding(horizontal = VibeTheme.dimens.pageMargin),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .blackHalo(shape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
                .background(VibeTheme.colors.background, shape)
                .vibeOutline(shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(borderInset + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            VibeText(
                text = title,
                style = vibeTextStyle(21.sp, lineHeight = 26.sp),
            )
            VibeText(
                text = message.trim(),
                style = vibeTextStyle(15.sp, lineHeight = 22.sp),
                alpha = VibeAlpha.Quiet,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillButton(
                    text = cancelLabel,
                    onClick = onDismiss,
                    filled = false,
                )
                PillButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    filled = true,
                )
            }
        }
    }
}
