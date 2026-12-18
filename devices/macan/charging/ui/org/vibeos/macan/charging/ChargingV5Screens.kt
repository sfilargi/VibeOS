/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.charging

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.Divider
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Visual tone for the Battery health capacity readout (mapped strictly to v5 inks). */
enum class CapacityTone {
    /** >= 80 %: cream content ink. */
    NORMAL,
    /** 1..79 % or not obtained: orange accent ink. */
    ACCENT,
    /** 0 % ("Calculating..."): muted cream ink. */
    MUTED,
}

/** UI state for `HealthActivity` ("Battery health"). */
data class BatteryHealthUiState(
    val title: String = "Battery health",
    val capacityTitle: String = "Maximum capacity",
    val capacityText: String = "",
    val capacityPercent: Int? = null,
    val capacityTone: CapacityTone = CapacityTone.NORMAL,
    val capacityDescription: String = "",
    val warningText: String? = null,
    val boosterTitle: String = "Battery Booster",
    val boosterSummary: String = "",
    val smartTitle: String = "Smart charging",
    val smartSummary: String = "",
    val smartOn: Boolean = false,
    val readyByTitle: String = "Charged by",
    val readyByText: String = "",
    val limitTitle: String = "Custom charging limit",
    val limitOn: Boolean = true,
    val limitSliderTitle: String = "Battery",
    val limitLevel: Int = 80,
    val limitLevelText: String = "80%",
    val limitDescription: String = "",
    val showResume: Boolean = false,
    val resumeTitle: String = "Resume charging at 95%",
    val resumeSummary: String = "",
    val resumeOn: Boolean = true,
)

/** UI state for `ChargeSettingsActivity` ("Charging settings"). */
data class ChargeSettingsUiState(
    val title: String = "Charging settings",
    val showRapid: Boolean = false,
    val rapidTitle: String = "Smart rapid charging",
    val rapidSummary: String = "",
    val rapidOn: Boolean = false,
    val bypassTitle: String = "Bypass charging",
    val bypassSummary: String = "",
    val bypassOn: Boolean = false,
    val plugged: Boolean = false,
    val thresholdTitle: String = "Threshold",
    val thresholdValue: Int = 20,
    val thresholdText: String = "20%",
    val footerText: String = "",
)

/** UI state for `BatteryInfoActivity` ("Battery information", `*#*#588#*#*`). */
data class BatteryInfoUiState(
    val title: String = "Battery information",
    val capacityTitle: String = "Maximum capacity",
    val capacityValue: String = "",
    val manufacturedTitle: String = "Manufacture date",
    val manufacturedValue: String = "",
    val firstUseTitle: String = "First use",
    val firstUseValue: String = "",
    val firstUseIsNote: Boolean = false,
    val cyclesTitle: String = "Cycle count",
    val cyclesValue: String = "",
)

/**
 * Right-to-left 4-digit 24-hour time entry buffer (`HH:MM`) for the Smart charging "Charged by"
 * picker, ported from `vendor/vibeos/apps/Clock/src/org/vibeos/clock/ClockModels.kt:96-140`.
 */
data class ChargingTimeBuffer(
    val digits: String = "",
    val pristine: Boolean = false,
) {
    val padded: String
        get() = digits.padStart(MAX_DIGITS, '0')

    val groups: List<String>
        get() = listOf(padded.substring(0, 2), padded.substring(2, 4))

    val typedGroups: Int
        get() = when {
            digits.isEmpty() -> 0
            digits.length <= 2 -> 1
            else -> 2
        }

    val hour: Int
        get() = padded.substring(0, 2).toInt()

    val minute: Int
        get() = padded.substring(2, 4).toInt()

    val minuteOfDay: Int
        get() = hour * 60 + minute

    val isValid: Boolean
        get() = digits.isNotEmpty() && hour in 0..23 && minute in 0..59

    fun append(digit: String): ChargingTimeBuffer {
        if (digit.length != 1 || !digit[0].isDigit()) return this
        if (pristine) return ChargingTimeBuffer(digits = digit, pristine = false)
        if (digits.length >= MAX_DIGITS) return this
        return ChargingTimeBuffer(digits = digits + digit, pristine = false)
    }

    fun erase(): ChargingTimeBuffer =
        if (digits.isEmpty()) this else ChargingTimeBuffer(digits = digits.dropLast(1), pristine = false)

    companion object {
        const val MAX_DIGITS = 4

        fun fromMinuteOfDay(minuteOfDay: Int): ChargingTimeBuffer {
            val clamped = minuteOfDay.coerceIn(0, 23 * 60 + 59)
            return ChargingTimeBuffer(
                digits = "%02d%02d".format(clamped / 60, clamped % 60),
                pristine = true,
            )
        }
    }
}

private val LimitLabels = listOf("80", "85", "90", "95", "100")
private val BypassLabels = listOf("20", "40", "60", "80")

private val TimePickerDisplayStyle = vibeTextStyle(56.sp, FontWeight.ExtraLight, 1.em, (-1).sp, tabularNumbers = true)
private val TimePickerDigitStyle = vibeTextStyle(28.sp, FontWeight.ExtraLight, 1.em, tabularNumbers = true)
private val TimePickerKeypadRows = listOf(
    listOf("1", "2", "3"),
    listOf("4", "5", "6"),
    listOf("7", "8", "9"),
    listOf(null, "0", "DEL"),
)

/** Settings › Battery › Battery health (v5 design, following `SetBattery` and `SettingsHardware`). */
@Composable
fun BatteryHealthScreen(
    state: BatteryHealthUiState,
    onBack: () -> Unit = {},
    onToggleSmart: (Boolean) -> Unit = {},
    onPickReadyBy: () -> Unit = {},
    onToggleLimit: (Boolean) -> Unit = {},
    onLimitLevelChange: (Int) -> Unit = {},
    onToggleResume: (Boolean) -> Unit = {},
) {
    val valueColor = when (state.capacityTone) {
        CapacityTone.ACCENT -> VibeTheme.colors.accent
        else -> VibeTheme.colors.content
    }
    val valueAlpha = if (state.capacityTone == CapacityTone.MUTED) VibeAlpha.Muted else 1f
    val valueStyle = if (state.capacityPercent != null) {
        VibeTheme.type.displayLarge
    } else {
        VibeTheme.type.titleLarge
    }

    ListScreen(
        header = {
            ScreenHeader(
                title = state.title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (!state.warningText.isNullOrBlank()) {
            ChargingWarningBanner(text = state.warningText)
            Spacer(Modifier.height(16.dp))
        }

        ChargingSummary(
            value = state.capacityText.ifEmpty { "—" },
            caption = state.capacityTitle,
            valueStyle = valueStyle,
            valueColor = valueColor,
            valueAlpha = valueAlpha,
        ) {
            state.capacityPercent?.let { pct ->
                ChargingCapacityBar(
                    fraction = pct / 100f,
                    accentFill = state.capacityTone == CapacityTone.ACCENT,
                )
            }
            if (state.capacityDescription.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                VibeText(
                    text = state.capacityDescription,
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                )
            }
        }

        ChargingInfoRow(
            title = state.boosterTitle,
            subtitle = state.boosterSummary,
            leading = { IconBadge(VibeIcons.BatteryHalf) },
        )

        SectionLabel(text = "Charging protection", top = 24.dp)
        ChargingSwitchRow(
            title = state.smartTitle,
            subtitle = state.smartSummary,
            checked = state.smartOn,
            onCheckedChange = onToggleSmart,
        )
        ChargingValueRow(
            title = state.readyByTitle,
            value = state.readyByText,
            enabled = state.smartOn,
            onClick = onPickReadyBy,
        )

        ChargingSwitchRow(
            title = state.limitTitle,
            checked = state.limitOn,
            onCheckedChange = onToggleLimit,
        )
        ChargingScaleRow(
            label = state.limitSliderTitle,
            value = state.limitLevel,
            valueText = state.limitLevelText,
            valueRange = 80f..100f,
            step = 5f,
            labels = LimitLabels,
            enabled = state.limitOn,
            divider = false,
            onValueChange = onLimitLevelChange,
        )
        if (state.limitDescription.isNotBlank()) {
            ChargingFootnote(text = state.limitDescription)
        }

        if (state.showResume) {
            Spacer(Modifier.height(16.dp))
            Divider()
            ChargingSwitchRow(
                title = state.resumeTitle,
                subtitle = state.resumeSummary,
                checked = state.resumeOn,
                onCheckedChange = onToggleResume,
            )
        }
    }
}

/**
 * VibeOS v5 24-hour time picker for Smart charging's "Charged by" schedule, replacing AOSP
 * `TimePickerDialog` with the circular keypad grammar of `ClockTimePickerV5Screen`
 * (`vendor/vibeos/apps/Clock/src/org/vibeos/clock/ClockNativeV5Screens.kt:187-323`).
 */
@Composable
fun ChargedByTimePickerScreen(
    title: String,
    buffer: ChargingTimeBuffer,
    previewText: String,
    hintText: String = "Enter 24-hour time (00:00–23:59)",
    saveLabel: String = "Save",
    onDigit: (String) -> Unit = {},
    onErase: () -> Unit = {},
    onSave: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            ) {
                PillButton(
                    text = saveLabel,
                    onClick = if (buffer.isValid) onSave else null,
                    filled = buffer.isValid,
                )
            }
        },
        bottomPadding = 48.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VibeText(
                    text = buffer.groups[0],
                    style = TimePickerDisplayStyle,
                    alpha = if (buffer.typedGroups >= 2) 1f else VibeAlpha.Muted,
                )
                VibeText(":", TimePickerDisplayStyle, alpha = VibeAlpha.Muted)
                VibeText(
                    text = buffer.groups[1],
                    style = TimePickerDisplayStyle,
                    alpha = if (buffer.typedGroups >= 1) 1f else VibeAlpha.Muted,
                )
            }
            VibeText(
                text = if (buffer.isValid) previewText else hintText,
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
            )
            Column(
                modifier = Modifier.width(304.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                TimePickerKeypadRows.forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { key ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                when (key) {
                                    null -> Box(Modifier.size(72.dp))
                                    "DEL" -> CircleIconButton(
                                        icon = VibeIcons.Backspace,
                                        contentDescription = "Delete digit",
                                        onClick = onErase,
                                        size = 72.dp,
                                        iconSize = 26.dp,
                                        outlined = false,
                                    )
                                    else -> CircleButton(
                                        onClick = { onDigit(key) },
                                        contentDescription = key,
                                        size = 72.dp,
                                    ) {
                                        VibeText(key, TimePickerDigitStyle)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Settings › Battery › Charging settings (v5 design, following `SetSound` and `SettingsHardware`). */
@Composable
fun ChargeSettingsScreen(
    state: ChargeSettingsUiState,
    onBack: () -> Unit = {},
    onToggleRapid: (Boolean) -> Unit = {},
    onToggleBypass: (Boolean) -> Unit = {},
    onBypassValueChange: (Int) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = state.title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (state.showRapid) {
            ChargingSwitchRow(
                title = state.rapidTitle,
                subtitle = state.rapidSummary,
                checked = state.rapidOn,
                onCheckedChange = onToggleRapid,
            )
        }

        ChargingSwitchRow(
            title = state.bypassTitle,
            subtitle = state.bypassSummary,
            checked = state.bypassOn,
            enabled = state.plugged,
            onCheckedChange = onToggleBypass,
        )
        ChargingScaleRow(
            label = state.thresholdTitle,
            value = state.thresholdValue,
            valueText = state.thresholdText,
            valueRange = 20f..80f,
            step = 20f,
            labels = BypassLabels,
            enabled = true,
            divider = false,
            onValueChange = onBypassValueChange,
        )
        if (state.footerText.isNotBlank()) {
            ChargingFootnote(text = state.footerText)
        }
    }
}

/** `*#*#588#*#*` › Battery information (v5 design, following `SetAboutScreen`). */
@Composable
fun BatteryInfoScreen(
    state: BatteryInfoUiState,
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = state.title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        ChargingSummary(
            value = state.capacityValue.ifEmpty { "—" },
            caption = state.capacityTitle,
            valueStyle = if (state.capacityValue.endsWith("%")) {
                VibeTheme.type.displayLarge
            } else {
                VibeTheme.type.titleLarge
            },
        )
        ChargingValueRow(
            title = state.capacityTitle,
            value = state.capacityValue,
        )
        ChargingValueRow(
            title = state.manufacturedTitle,
            value = state.manufacturedValue,
        )
        if (state.firstUseIsNote) {
            ChargingInfoRow(
                title = state.firstUseTitle,
                subtitle = state.firstUseValue,
            )
        } else {
            ChargingValueRow(
                title = state.firstUseTitle,
                value = state.firstUseValue,
            )
        }
        ChargingValueRow(
            title = state.cyclesTitle,
            value = state.cyclesValue,
        )
    }
}

/**
 * Full-screen dimmed preview wrapper around [ChargingAlertCard] for visual verification
 * and Robolectric screenshot tests of system alert dialogs (`Protection`, `Thermal`).
 */
@Composable
fun ChargingAlertOverlay(
    title: String?,
    message: String,
    positiveLabel: String,
    negativeLabel: String?,
    urgent: Boolean = false,
    onPositive: () -> Unit = {},
    onNegative: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VibeTheme.colors.background)
            .padding(horizontal = VibeTheme.dimens.pageMargin),
        contentAlignment = Alignment.Center,
    ) {
        ChargingAlertCard(
            title = title,
            message = message,
            positiveLabel = positiveLabel,
            negativeLabel = negativeLabel,
            onPositive = onPositive,
            onNegative = onNegative,
            urgent = urgent,
        )
    }
}
