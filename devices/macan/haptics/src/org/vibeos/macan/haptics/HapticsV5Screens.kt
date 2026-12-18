/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.haptics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScaleSlider
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlin.math.roundToInt

/** Active modal choice sheet on [HapticsSettingsScreen]. */
enum class HapticsSheet {
    TouchStyle,
    RingtonePattern,
}

/** Pure UI state for [HapticsSettingsScreen]. */
data class HapticsUiState(
    val hapticFeedbackEnabled: Boolean = true,
    val touchStrength: Int = HapticsPolicy.DEFAULT_TOUCH,
    val supportsTouchStyle: Boolean = false,
    val touchStyle: Int = HapticsPolicy.TOUCH_STYLE_CRISP,
    val ringStrength: Int = HapticsPolicy.DEFAULT_RING,
    val ringtonePattern: Int = HapticsPolicy.RINGTONE_SYNC,
    val notificationStrength: Int = HapticsPolicy.DEFAULT_NOTIFICATION,
    val activeSheet: HapticsSheet? = null,
)

private data class HapticsOption(
    val value: Int,
    val labelRes: Int,
)

private val TouchStyleOptions = listOf(
    HapticsOption(HapticsPolicy.TOUCH_STYLE_CRISP, R.string.touch_style_crisp),
    HapticsOption(HapticsPolicy.TOUCH_STYLE_GENTLE, R.string.touch_style_gentle),
)

private val RingtonePatternOptions = listOf(
    HapticsOption(HapticsPolicy.RINGTONE_SYNC, R.string.ringtone_pattern_sync),
    HapticsOption(HapticsPolicy.RINGTONE_WALTZ, R.string.ringtone_pattern_waltz),
    HapticsOption(HapticsPolicy.RINGTONE_SYNCOPATION, R.string.ringtone_pattern_syncopation),
    HapticsOption(HapticsPolicy.RINGTONE_HEARTBEAT, R.string.ringtone_pattern_heartbeat),
    HapticsOption(HapticsPolicy.RINGTONE_LONG, R.string.ringtone_pattern_long),
    HapticsOption(HapticsPolicy.RINGTONE_VOLLEY, R.string.ringtone_pattern_volley),
    HapticsOption(HapticsPolicy.RINGTONE_NONE, R.string.ringtone_pattern_none),
)

private val StrengthScaleLabels = listOf("0", "20", "40", "60", "80", "100")

/**
 * Settings > Sound & vibration > "Vibration intensity" in VibeOS v5 (`RamsDesignSystem`,
 * zero Material). Follows `SetSound` (`SettingsV5DeviceScreens.kt:496-571`,
 * `SettingsV5Parts.kt:202-217`) for ruler sliders and switch rows, and handover `PanelDialog`
 * (`PanelParts.kt:135-216`) for the vibration pattern and touch style choice sheets.
 */
@Composable
fun HapticsSettingsScreen(
    state: HapticsUiState,
    onBack: () -> Unit = {},
    onToggleSystemHaptics: (Boolean) -> Unit = {},
    onTouchStrengthChange: (Int) -> Unit = {},
    onOpenTouchStyleSheet: () -> Unit = {},
    onSelectTouchStyle: (Int) -> Unit = {},
    onRingStrengthChange: (Int) -> Unit = {},
    onOpenRingPatternSheet: () -> Unit = {},
    onSelectRingPattern: (Int) -> Unit = {},
    onNotificationStrengthChange: (Int) -> Unit = {},
    onDismissSheet: () -> Unit = {},
) {
    val touchStyleLabel = stringResource(touchStyleLabelRes(state.touchStyle))
    val ringPatternLabel = stringResource(ringtonePatternLabelRes(state.ringtonePattern))

    ListScreen(
        header = {
            ScreenHeader(
                title = stringResource(R.string.string_vibration_intensity),
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
        overlay = {
            when (state.activeSheet) {
                HapticsSheet.TouchStyle -> HapticsChoiceSheet(
                    icon = VibeIcons.Sliders,
                    title = stringResource(R.string.touch_style_title),
                    subtitle = touchStyleLabel,
                    options = TouchStyleOptions,
                    selectedValue = HapticsPolicy.normalizeTouchStyle(state.touchStyle),
                    onSelect = onSelectTouchStyle,
                    onDismiss = onDismissSheet,
                )
                HapticsSheet.RingtonePattern -> HapticsChoiceSheet(
                    icon = VibeIcons.Volume,
                    title = stringResource(R.string.ringtone_pattern_title),
                    subtitle = ringPatternLabel,
                    options = RingtonePatternOptions,
                    selectedValue = if (HapticsPolicy.isValidRingtonePattern(state.ringtonePattern)) {
                        state.ringtonePattern
                    } else {
                        HapticsPolicy.RINGTONE_SYNC
                    },
                    onSelect = onSelectRingPattern,
                    onDismiss = onDismissSheet,
                )
                null -> Unit
            }
        },
    ) {
        // --- Touch haptics section ---
        SectionLabel(stringResource(R.string.system_haptics), top = 8.dp)

        SwitchRow(
            title = stringResource(R.string.system_haptics),
            subtitle = stringResource(R.string.system_haptics_tips),
            checked = state.hapticFeedbackEnabled,
            onCheckedChange = onToggleSystemHaptics,
        )

        HapticsStrengthSlider(
            label = stringResource(R.string.haptic_feed_strength),
            value = state.touchStrength,
            min = HapticsPolicy.TOUCH_MIN,
            max = HapticsPolicy.STRENGTH_MAX,
            enabled = state.hapticFeedbackEnabled,
            onValueChange = onTouchStrengthChange,
        )

        if (state.supportsTouchStyle) {
            ListRow(
                title = stringResource(R.string.touch_style_title),
                modifier = if (state.hapticFeedbackEnabled) {
                    Modifier
                } else {
                    Modifier.alpha(VibeAlpha.Line)
                },
                onClick = if (state.hapticFeedbackEnabled) onOpenTouchStyleSheet else null,
                trailing = { RowValue(touchStyleLabel) },
            )
        }

        // --- Ringtone & Notification section ---
        SectionLabel(stringResource(R.string.string_vibration_intensity), top = 24.dp)

        HapticsStrengthSlider(
            label = stringResource(R.string.oplus_ring_option_title),
            subtitle = stringResource(R.string.ring_vibration_intensity_purpose),
            value = state.ringStrength,
            min = HapticsPolicy.RING_MIN,
            max = HapticsPolicy.STRENGTH_MAX,
            enabled = true,
            onValueChange = onRingStrengthChange,
        )

        ListRow(
            title = stringResource(R.string.ringtone_pattern_title),
            onClick = onOpenRingPatternSheet,
            trailing = { RowValue(ringPatternLabel) },
        )

        HapticsStrengthSlider(
            label = stringResource(R.string.oplus_notification_option_title),
            subtitle = stringResource(R.string.notification_vibration_intensity_purpose),
            value = state.notificationStrength,
            min = HapticsPolicy.NOTIFICATION_MIN,
            max = HapticsPolicy.STRENGTH_MAX,
            enabled = true,
            onValueChange = onNotificationStrengthChange,
        )

        VibeText(
            text = stringResource(
                if (state.supportsTouchStyle) R.string.touch_style_tips else R.string.haptics_footer,
            ),
            style = vibeTextStyle(13.sp, FontWeight.Light, 1.45.em),
            alpha = VibeAlpha.Muted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        )
    }
}

/**
 * Labelled stepless strength ruler styled after `SettingsLevel` (`SettingsV5Parts.kt:202-217`),
 * snapping in [HapticsPolicy.STRENGTH_STEP] (100) increments across `[min, max]`.
 */
@Composable
private fun HapticsStrengthSlider(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    enabled: Boolean,
    onValueChange: (Int) -> Unit,
    subtitle: String? = null,
) {
    val clamped = HapticsPolicy.snapToStep(value, min, max, HapticsPolicy.STRENGTH_STEP)
    val percent = ((clamped - min) * 100f / (max - min).coerceAtLeast(1)).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier else Modifier.alpha(VibeAlpha.Line))
            .padding(top = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VibeText(label, VibeTheme.type.bodySmall)
        if (subtitle != null) {
            VibeText(
                text = subtitle,
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
            )
        }
        ScaleSlider(
            value = clamped.toFloat(),
            onValueChange = { raw ->
                if (enabled) {
                    val snapped = HapticsPolicy.snapToStep(
                        raw.roundToInt(),
                        min,
                        max,
                        HapticsPolicy.STRENGTH_STEP,
                    )
                    if (snapped != clamped) {
                        onValueChange(snapped)
                    }
                }
            },
            labels = StrengthScaleLabels,
            contentDescription = label,
            valueText = "$percent%",
            valueRange = min.toFloat()..max.toFloat(),
            step = HapticsPolicy.STRENGTH_STEP.toFloat(),
        )
    }
}

/**
 * VibeOS v5 modal choice sheet for selecting vibration pattern or touch style.
 * Styled after handover `PanelDialog` (`PanelParts.kt:135-216`): 32 dp rounded black card
 * with 1.5 dp cream outline, 52 dp emblem, 28 sp ExtraLight title, 64 dp option rows with
 * an orange [AccentDot] on the active selection, and an outlined Cancel pill.
 */
@Composable
private fun HapticsChoiceSheet(
    icon: ImageVector,
    title: String,
    subtitle: String,
    options: List<HapticsOption>,
    selectedValue: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(32.dp)
    val borderInset = cssBorderInset()
    val dismissLabel = stringResource(android.R.string.cancel)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VibeTheme.colors.background.copy(alpha = 0.72f))
            .semantics { contentDescription = dismissLabel }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = 40.dp)
                .fillMaxWidth()
                .heightIn(max = 760.dp)
                .blackHalo(shape)
                .background(VibeTheme.colors.background, shape)
                .vibeOutline(shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .semantics { paneTitle = title }
                .padding(
                    start = 20.dp + borderInset,
                    end = 20.dp + borderInset,
                    top = 24.dp + borderInset,
                    bottom = 20.dp + borderInset,
                )
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconBadge(icon = icon, size = 52.dp, iconSize = 22.dp)
                VibeText(
                    text = title,
                    style = vibeTextStyle(28.sp, FontWeight.ExtraLight),
                    modifier = Modifier.semantics { heading() },
                )
                VibeTextLine(
                    text = subtitle,
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                )
            }

            options.forEach { option ->
                val selected = option.value == selectedValue
                ListRow(
                    height = 64.dp,
                    onClick = { onSelect(option.value) },
                    role = Role.RadioButton,
                    trailing = if (selected) {
                        { AccentDot() }
                    } else {
                        null
                    },
                ) {
                    RowTitle(stringResource(option.labelRes))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                PillButton(
                    text = dismissLabel,
                    onClick = onDismiss,
                )
            }
        }
    }
}

private fun touchStyleLabelRes(style: Int): Int =
    if (HapticsPolicy.normalizeTouchStyle(style) == HapticsPolicy.TOUCH_STYLE_GENTLE) {
        R.string.touch_style_gentle
    } else {
        R.string.touch_style_crisp
    }

private fun ringtonePatternLabelRes(pattern: Int): Int = when (pattern) {
    HapticsPolicy.RINGTONE_WALTZ -> R.string.ringtone_pattern_waltz
    HapticsPolicy.RINGTONE_SYNCOPATION -> R.string.ringtone_pattern_syncopation
    HapticsPolicy.RINGTONE_HEARTBEAT -> R.string.ringtone_pattern_heartbeat
    HapticsPolicy.RINGTONE_LONG -> R.string.ringtone_pattern_long
    HapticsPolicy.RINGTONE_VOLLEY -> R.string.ringtone_pattern_volley
    HapticsPolicy.RINGTONE_NONE -> R.string.ringtone_pattern_none
    else -> R.string.ringtone_pattern_sync
}
