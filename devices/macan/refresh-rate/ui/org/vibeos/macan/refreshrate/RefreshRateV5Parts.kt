/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.refreshrate

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/**
 * VibeOS v5 building blocks for `VibeOSMacanRefreshRate`, following
 * `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsV5Parts.kt`,
 * `vendor/vibeos/devices/macan/nfc-se/ui/org/vibeos/macan/nfcse/NfcSeV5Parts.kt`, and
 * `vendor/vibeos/devices/macan/esim-switch/ui/org/vibeos/macan/esimswitch/EsimSwitchV5Parts.kt`.
 */

/**
 * Variable-height single-choice v5 list row (`minHeight = 76.dp`, `bottomDivider`) with
 * multi-line wrapping summary and a trailing cream-ring radio indicator (orange [AccentDot]
 * when [selected]), matching `NfcRadioRow` (`NfcSeV5Parts.kt:82-130`).
 */
@Composable
internal fun RefreshRateRadioRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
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
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RowTitle(title)
            VibeText(subtitle, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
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
 * Navigation row into a sub-page (`ListRow` with leading badge and trailing arrow).
 */
@Composable
internal fun RefreshRateActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    ListRow(
        title = title,
        modifier = modifier,
        leading = leading,
        trailing = {
            VibeIcon(
                icon = VibeIcons.ArrowRight,
                size = 18.dp,
                tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted),
            )
        },
        onClick = onClick,
    )
}

/**
 * Per-app switch row (`minHeight = 72.dp`, `bottomDivider`, [VibeSwitch]) with the app's
 * launcher icon (or [InitialBadge] fallback when no icon bitmap is supplied).
 */
@Composable
internal fun RefreshRateAppSwitchRow(
    label: String,
    icon: ImageBitmap?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val d = VibeTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .bottomDivider()
            .vibeClickable(onClick = { onCheckedChange(!checked) }, role = Role.Switch)
            .padding(top = 12.dp, bottom = 12.dp + d.divider),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                modifier = Modifier
                    .size(d.badge)
                    .clip(RoundedCornerShape(12.dp)),
            )
        } else {
            InitialBadge(initial = label.trim().take(1).uppercase().ifEmpty { "?" })
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RowTitle(label)
        }
        VibeSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = label,
        )
    }
}

/**
 * Footnote under the list (`13 sp / 1.45 em`, `16 dp` top; `SettingsV5Parts.kt:254`).
 * Uses [VibeTheme.colors.accent] when [isWarning] is true (e.g. Battery Saver 60 Hz lock).
 */
@Composable
internal fun RefreshRateFootnote(
    text: String,
    modifier: Modifier = Modifier,
    isWarning: Boolean = false,
) {
    VibeText(
        text = text,
        style = vibeTextStyle(13.sp, lineHeight = 1.45.em),
        color = if (isWarning) VibeTheme.colors.accent else VibeTheme.colors.content,
        alpha = if (isWarning) 1f else VibeAlpha.Muted,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    )
}

/**
 * Explicit error card when `/my_product/etc/refresh_rate_config.xml` cannot be read or parsed.
 */
@Composable
internal fun RefreshRateErrorCard(
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val borderInset = cssBorderInset()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .vibeOutline(shape)
            .padding(borderInset + 18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeIcon(
                icon = VibeIcons.Info,
                size = 20.dp,
                tint = VibeTheme.colors.accent,
            )
            RowTitle(title)
        }
        VibeText(
            text = summary,
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
        )
    }
}

/**
 * Centered v5 confirmation dialog overlay replacing the legacy DeviceDefault `AlertDialog`
 * (`EsimSwitchV5Parts.kt:189-254`).
 */
@Composable
internal fun RefreshRateConfirmDialogOverlay(
    title: String,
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
                .blackHalo(shape, blur = 18.dp, spread = 8.dp)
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
                style = vibeTextStyle(19.sp, lineHeight = 26.sp),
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
