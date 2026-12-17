/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.FactRow
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow

/**
 * Pure RamsOS UI for all four setup steps plus the offline time-zone picker sub-page.
 *
 * Designed to sit directly inside [org.vibeos.rams.design.RamsScreen] in production and
 * [org.vibeos.rams.design.MockScreen] in Robolectric Native Graphics screenshot tests.
 */
@Composable
fun ColumnScope.SetupScreenContent(
    state: SetupUiState,
    onBack: () -> Unit = {},
    onSelectLanguage: (SetupLanguage) -> Unit = {},
    onOpenEuicc: () -> Unit = {},
    onToggleWifi: (Boolean) -> Unit = {},
    onOpenWifiSettings: () -> Unit = {},
    onToggleAutoTime: (Boolean) -> Unit = {},
    onToggleAutoTimeZone: (Boolean) -> Unit = {},
    onOpenTimeZonePicker: () -> Unit = {},
    onTimeZoneQueryChange: (String) -> Unit = {},
    onSelectTimeZone: (TimeZoneOption) -> Unit = {},
    onOpenPinEnroll: () -> Unit = {},
    onOpenFingerprintEnroll: () -> Unit = {},
    onNext: () -> Unit = {},
    onSkip: () -> Unit = {},
    onFinish: () -> Unit = {},
) {
    Header(
        title = state.step.title,
        back = state.step.backTitle,
        close = false,
        onBack = onBack,
    )

    if (!state.errorMessage.isNullOrBlank()) {
        Spacer(Modifier.height(10.dp))
        Label(
            text = state.errorMessage,
            size = 14.sp,
            color = Rams.Red,
        )
    }

    when (state.step) {
        SetupStep.LANGUAGE -> LanguageStepBody(
            state = state,
            onSelectLanguage = onSelectLanguage,
            onNext = onNext,
        )
        SetupStep.NETWORK -> NetworkStepBody(
            state = state,
            onOpenEuicc = onOpenEuicc,
            onToggleWifi = onToggleWifi,
            onOpenWifiSettings = onOpenWifiSettings,
            onSkip = onSkip,
            onNext = onNext,
        )
        SetupStep.DATE_TIME -> DateTimeStepBody(
            state = state,
            onToggleAutoTime = onToggleAutoTime,
            onToggleAutoTimeZone = onToggleAutoTimeZone,
            onOpenTimeZonePicker = onOpenTimeZonePicker,
            onSkip = onSkip,
            onNext = onNext,
        )
        SetupStep.TIME_ZONE_PICKER -> TimeZonePickerBody(
            state = state,
            onQueryChange = onTimeZoneQueryChange,
            onSelectTimeZone = onSelectTimeZone,
        )
        SetupStep.LOCK -> LockStepBody(
            state = state,
            onOpenPinEnroll = onOpenPinEnroll,
            onOpenFingerprintEnroll = onOpenFingerprintEnroll,
            onSkip = onFinish,
            onDone = onFinish,
        )
    }
}

@Composable
private fun ColumnScope.LanguageStepBody(
    state: SetupUiState,
    onSelectLanguage: (SetupLanguage) -> Unit,
    onNext: () -> Unit,
) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(16.dp))
        Choice(
            label = "Phone language",
            options = SetupLanguage.entries.map { it.label },
            chosen = SetupLanguage.entries.indexOf(state.language),
            onChoose = { index -> onSelectLanguage(SetupLanguage.entries[index]) },
        )
        Spacer(Modifier.height(14.dp))
        Label(
            text = "Sets the language of this phone and its keyboard.",
            size = 15.sp,
            color = Rams.QuietInk,
        )
        Section("Keyboard")
        FactRow(
            title = "Default keyboard",
            value = state.language.keyboardSummary,
            tabular = false,
        )
    }
    Footer {
        Label(
            text = "Step 1 of 4",
            size = 15.sp,
            color = Rams.QuietInk,
            tabular = true,
        )
        Spacer(Modifier.weight(1f))
        ForwardButton(
            text = "Next",
            arrow = "→",
            onClick = onNext,
        )
    }
}

@Composable
private fun ColumnScope.NetworkStepBody(
    state: SetupUiState,
    onOpenEuicc: () -> Unit,
    onToggleWifi: (Boolean) -> Unit,
    onOpenWifiSettings: () -> Unit,
    onSkip: () -> Unit,
    onNext: () -> Unit,
) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(16.dp))
        Label(
            text = "Optional. This phone works without a connection or an account.",
            size = 15.sp,
            color = Rams.QuietInk,
        )
        Section("Mobile")
        FactRow(
            title = "SIM",
            value = state.simSummary,
            tabular = false,
        )
        Hairline()
        if (state.esimAvailable) {
            PageRow(
                title = "eSIM",
                state = state.esimSummary,
                onClick = onOpenEuicc,
            )
        } else {
            FactRow(
                title = "eSIM",
                value = "Unavailable on this phone",
                tabular = false,
            )
        }
        Section("Wi-Fi")
        SwitchRow(
            title = "Wi-Fi",
            state = state.wifiSummary,
            on = state.wifiEnabled,
            onToggle = onToggleWifi,
        )
        Hairline()
        PageRow(
            title = "Choose a network",
            state = "Open Wi-Fi settings",
            onClick = onOpenWifiSettings,
        )
    }
    Footer {
        HairlineButton(
            text = "Skip",
            onClick = onSkip,
        )
        Spacer(Modifier.weight(1f))
        ForwardButton(
            text = "Next",
            arrow = "→",
            onClick = onNext,
        )
    }
}

@Composable
private fun ColumnScope.DateTimeStepBody(
    state: SetupUiState,
    onToggleAutoTime: (Boolean) -> Unit,
    onToggleAutoTimeZone: (Boolean) -> Unit,
    onOpenTimeZonePicker: () -> Unit,
    onSkip: () -> Unit,
    onNext: () -> Unit,
) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(16.dp))
        Section("Automatic")
        SwitchRow(
            title = "Set time automatically",
            state = if (state.autoTime) "Uses the network time" else "Set by hand",
            on = state.autoTime,
            onToggle = onToggleAutoTime,
        )
        Hairline()
        SwitchRow(
            title = "Set time zone automatically",
            state = if (state.autoTimeZone) "Uses the network time zone" else "Set by hand",
            on = state.autoTimeZone,
            onToggle = onToggleAutoTimeZone,
        )
        Section("Current")
        FactRow(
            title = "Date and time",
            value = state.formattedDateTime,
            tabular = true,
        )
        Hairline()
        PageRow(
            title = "Time zone",
            state = state.timeZoneSummary,
            onClick = onOpenTimeZonePicker,
            tabularState = true,
        )
    }
    Footer {
        HairlineButton(
            text = "Skip",
            onClick = onSkip,
        )
        Spacer(Modifier.weight(1f))
        ForwardButton(
            text = "Next",
            arrow = "→",
            onClick = onNext,
        )
    }
}

@Composable
private fun ColumnScope.TimeZonePickerBody(
    state: SetupUiState,
    onQueryChange: (String) -> Unit,
    onSelectTimeZone: (TimeZoneOption) -> Unit,
) {
    val filtered = state.filteredTimeZones()
    Spacer(Modifier.height(16.dp))
    Field(
        value = state.timeZoneQuery,
        onValueChange = onQueryChange,
        placeholder = "London",
        modifier = Modifier.fillMaxWidth(),
        search = true,
        contentDescription = "Search time zones",
    )
    Spacer(Modifier.height(12.dp))
    if (filtered.isEmpty()) {
        Spacer(Modifier.height(16.dp))
        Label(
            text = "No time zone matches \u201c${state.timeZoneQuery.trim()}\u201d.",
            size = 17.sp,
            color = Rams.QuietInk,
        )
        Spacer(Modifier.weight(1f))
    } else {
        LazyColumn(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            itemsIndexed(filtered, key = { _, item -> item.id }) { index, option ->
                if (index > 0) Hairline()
                FactRow(
                    title = option.displayName,
                    value = option.offsetLabel,
                    tabular = true,
                    onClick = { onSelectTimeZone(option) },
                )
            }
        }
    }
    Footer {
        if (filtered.isNotEmpty()) {
            val countLabel = if (filtered.size == 1) "1 time zone" else "${filtered.size} time zones"
            Label(
                text = countLabel,
                size = 15.sp,
                color = Rams.QuietInk,
                tabular = true,
            )
        }
    }
}

@Composable
private fun ColumnScope.LockStepBody(
    state: SetupUiState,
    onOpenPinEnroll: () -> Unit,
    onOpenFingerprintEnroll: () -> Unit,
    onSkip: () -> Unit,
    onDone: () -> Unit,
) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(16.dp))
        Label(
            text = "Protect this phone with a PIN and your fingerprint. You can change this later in Settings.",
            size = 15.sp,
            color = Rams.QuietInk,
        )
        Section("Screen lock")
        PageRow(
            title = "Lock PIN",
            state = if (state.hasScreenLock) "Set" else "Not set",
            onClick = onOpenPinEnroll,
        )
        Hairline()
        if (state.canEnrollFingerprint) {
            PageRow(
                title = "Fingerprint",
                state = if (state.hasFingerprint) "Enrolled" else "Not set",
                onClick = onOpenFingerprintEnroll,
            )
        } else {
            FactRow(
                title = "Fingerprint",
                value = "Unavailable on this phone",
                tabular = false,
            )
        }
    }
    Footer {
        HairlineButton(
            text = "Skip",
            onClick = onSkip,
        )
        Spacer(Modifier.weight(1f))
        ForwardButton(
            text = "Done",
            onClick = onDone,
        )
    }
}
