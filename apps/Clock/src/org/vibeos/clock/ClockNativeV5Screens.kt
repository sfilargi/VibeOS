/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.UnderlineTextField
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.time.DayOfWeek

private val TimeDisplayStyle = vibeTextStyle(56.sp, FontWeight.ExtraLight, 1.em, (-1).sp, tabularNumbers = true)
private val KeypadDigitStyle = vibeTextStyle(26.sp)
private val AlarmKeypadRows: List<List<String?>> = listOf(
    listOf("1", "2", "3"),
    listOf("4", "5", "6"),
    listOf("7", "8", "9"),
    listOf(null, "0", "DEL"),
)

/**
 * Native VibeOS v5 screen (no HTML mockup): create or edit an alarm's time, repeat days, label,
 * ringtone, snooze duration, and vibrate setting, styled strictly on `VibeTheme` and v5 components.
 */
@Composable
fun ClockAlarmEditV5Screen(
    isNew: Boolean,
    buffer: AlarmDigitBuffer,
    selectedDays: Set<DayOfWeek>,
    labelState: TextFieldState,
    sound: AlarmSound,
    snoozeMinutes: Int,
    vibrate: Boolean,
    startWeekOn: DayOfWeek = DayOfWeek.SUNDAY,
    onDigit: (String) -> Unit = {},
    onErase: () -> Unit = {},
    onToggleDay: (DayOfWeek) -> Unit = {},
    onCycleSound: () -> Unit = {},
    onCycleSnooze: () -> Unit = {},
    onVibrateChange: (Boolean) -> Unit = {},
    onDelete: (() -> Unit)? = null,
    onSave: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val orderedDays = AlarmSchedule.daysStartingOn(startWeekOn)
    ListScreen(
        header = {
            ScreenHeader(
                title = if (isNew) "New alarm" else "Edit alarm",
                nav = HeaderNav.close(onClose),
                titleStyle = VibeTheme.type.titleMedium,
            ) {
                PillButton(
                    text = "Save",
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
                .padding(top = 8.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val hours = buffer.groups[0]
            val mins = buffer.groups[1]
            Row(verticalAlignment = Alignment.CenterVertically) {
                VibeText(
                    text = hours,
                    style = TimeDisplayStyle,
                    alpha = if (buffer.typedGroups >= 2) 1f else VibeAlpha.Muted,
                )
                VibeText(":", TimeDisplayStyle, alpha = VibeAlpha.Muted)
                VibeText(
                    text = mins,
                    style = TimeDisplayStyle,
                    alpha = if (buffer.typedGroups >= 1) 1f else VibeAlpha.Muted,
                )
            }
            VibeText(
                text = if (buffer.isValid) {
                    val (t, p) = AlarmSchedule.formatTime12h(buffer.hour, buffer.minute)
                    "$t $p · 24-hour entry"
                } else {
                    "Enter 24-hour time (00:00–23:59)"
                },
                style = ClockCaptionStyle.withCssNormalLineHeight(),
                alpha = VibeAlpha.Muted,
            )
            CircularTimeKeypad(onDigit = onDigit, onErase = onErase)
        }

        SectionLabel("Repeat", top = 12.dp)
        DayPicker(
            orderedDays = orderedDays,
            selectedDays = selectedDays,
            onToggleDay = onToggleDay,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
        )
        VibeText(
            text = AlarmSchedule.formatRepeatSummary(selectedDays, startWeekOn),
            style = ClockCaptionStyle.withCssNormalLineHeight(),
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(bottom = 12.dp),
        )

        SectionLabel("Details", top = 12.dp)
        UnderlineTextField(
            state = labelState,
            placeholder = "Alarm label",
            height = 48.dp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        ListRow(
            title = "Ringtone",
            leading = { IconBadge(VibeIcons.Bell) },
            trailing = { RowValue(sound.displayName) },
            onClick = onCycleSound,
        )
        ListRow(
            title = "Snooze",
            leading = { IconBadge(VibeIcons.Clock) },
            trailing = { RowValue("$snoozeMinutes minutes") },
            onClick = onCycleSnooze,
        )
        SwitchRow(
            title = "Vibrate",
            checked = vibrate,
            onCheckedChange = onVibrateChange,
            leading = { IconBadge(VibeIcons.Vibrate) },
        )
        if (onDelete != null) {
            ListRow(
                title = "Delete alarm",
                leading = { IconBadge(VibeIcons.Trash) },
                onClick = onDelete,
            )
        }
    }
}

/**
 * Native VibeOS v5 screen (no HTML mockup): pick a 24-hour time (used by Bedtime / Wake up
 * editing), using the same circular keypad grammar as `ClockTimer`.
 */
@Composable
fun ClockTimePickerV5Screen(
    title: String,
    buffer: AlarmDigitBuffer,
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
                    text = "Save",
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
                    style = TimeDisplayStyle,
                    alpha = if (buffer.typedGroups >= 2) 1f else VibeAlpha.Muted,
                )
                VibeText(":", TimeDisplayStyle, alpha = VibeAlpha.Muted)
                VibeText(
                    text = buffer.groups[1],
                    style = TimeDisplayStyle,
                    alpha = if (buffer.typedGroups >= 1) 1f else VibeAlpha.Muted,
                )
            }
            VibeText(
                text = if (buffer.isValid) {
                    val (t, p) = AlarmSchedule.formatTime12h(buffer.hour, buffer.minute)
                    "$t $p"
                } else {
                    "Enter 24-hour time (00:00–23:59)"
                },
                style = ClockCaptionStyle.withCssNormalLineHeight(),
                alpha = VibeAlpha.Muted,
            )
            CircularTimeKeypad(onDigit = onDigit, onErase = onErase)
        }
    }
}

/**
 * Native VibeOS v5 radio picker screen (no HTML mockup): selects one option from a list using
 * the `26 dp` outlined circle + `10 dp` orange dot pattern from `ClockAddCity`.
 */
@Composable
fun ClockOptionPickerV5Screen(
    title: String,
    options: List<Pair<String, String?>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 48.dp,
    ) {
        options.forEachIndexed { index, (label, subtitle) ->
            val picked = index == selectedIndex
            ListRow(
                title = label,
                subtitle = subtitle,
                modifier = Modifier.semantics { selected = picked },
                onClick = { onSelect(index) },
                trailing = {
                    Box(
                        Modifier
                            .size(26.dp)
                            .vibeOutline(CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (picked) AccentDot(size = 10.dp)
                    }
                },
            )
        }
    }
}

@Composable
private fun CircularTimeKeypad(
    onDigit: (String) -> Unit,
    onErase: () -> Unit,
) {
    Column(Modifier.width(304.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AlarmKeypadRows.forEach { row ->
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
                                VibeText(key, KeypadDigitStyle)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun rememberAlarmLabelState(initial: String): TextFieldState =
    rememberTextFieldState(initialText = initial)
