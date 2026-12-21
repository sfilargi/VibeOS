/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.ramexpand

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
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScaleSlider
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
 * VibeOS v5 building blocks for `VibeOSMacanRamExpand`, following
 * `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsV5Parts.kt` and
 * `vendor/vibeos/devices/macan/esim-switch/ui/org/vibeos/macan/esimswitch/EsimSwitchV5Parts.kt`.
 */

/**
 * Variable-height v5 switch row (`minHeight = 76.dp`, `bottomDivider`, [VibeSwitch]) supporting
 * multi-line wrapping summaries and an explicit [enabled] state.
 */
@Composable
internal fun RamExpandSwitchRow(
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

/**
 * Discrete v5 ruler slider for RAM expansion size (`4 GB` / `8 GB` / `12 GB`), built on
 * [ScaleSlider] and [RowValue] following `SettingsLevel` (`SettingsV5Parts.kt:203-217`).
 */
@Composable
internal fun RamExpandSizeSection(
    title: String,
    optionLabels: List<String>,
    selectedLevel: Int,
    enabled: Boolean,
    onLevelChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (optionLabels.size < 2) return
    val clampedLevel = selectedLevel.coerceIn(0, optionLabels.lastIndex)
    val selectedLabel = optionLabels[clampedLevel]
    val d = VibeTheme.dimens
    Column(
        modifier = modifier
            .fillMaxWidth()
            .bottomDivider()
            .padding(top = 18.dp, bottom = 16.dp + d.divider)
            .alpha(if (enabled) 1f else VibeAlpha.Placeholder)
            .then(if (!enabled) Modifier.semantics { disabled() } else Modifier),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowTitle(title)
            RowValue(selectedLabel)
        }
        ScaleSlider(
            value = clampedLevel.toFloat(),
            onValueChange = { raw ->
                if (enabled) {
                    val idx = raw.roundToInt().coerceIn(0, optionLabels.lastIndex)
                    if (idx != clampedLevel) {
                        onLevelChange(idx)
                    }
                }
            },
            labels = optionLabels,
            contentDescription = title,
            valueText = selectedLabel,
            modifier = Modifier.padding(horizontal = 8.dp),
            valueRange = 0f..optionLabels.lastIndex.toFloat(),
            step = 1f,
            labelWidth = 40.dp,
        )
    }
}

/** Footnote under the list (`13 sp / 1.45 em` at Muted, `16 dp` top; `SettingsV5Parts.kt:254`). */
@Composable
internal fun RamExpandFootnote(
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
 * Centered v5 3-button reboot prompt overlay replacing the legacy DeviceDefault `AlertDialog`
 * (`EsimSwitchV5Parts.kt:189-254`). Tapping outside the dialog does not dismiss it, preserving
 * `setCanceledOnTouchOutside(false)`.
 */
@Composable
internal fun RamExpandRebootDialogOverlay(
    message: String,
    restartLabel: String,
    notNowLabel: String,
    discardLabel: String,
    onRestartNow: () -> Unit,
    onNotNow: () -> Unit,
    onDiscard: () -> Unit,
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
                onClick = {},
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
                .padding(borderInset + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VibeText(
                text = message,
                style = vibeTextStyle(21.sp, lineHeight = 26.sp),
            )
            Spacer(Modifier.height(8.dp))
            PillButton(
                text = restartLabel,
                onClick = onRestartNow,
                filled = true,
                modifier = Modifier.fillMaxWidth(),
            )
            PillButton(
                text = notNowLabel,
                onClick = onNotNow,
                filled = false,
                modifier = Modifier.fillMaxWidth(),
            )
            PillButton(
                text = discardLabel,
                onClick = onDiscard,
                filled = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
