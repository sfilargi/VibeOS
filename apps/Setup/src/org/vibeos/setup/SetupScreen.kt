/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Bottom clearance on wizard steps that float a bottom action bar (matches ListScreen 140 dp). */
private val WizardListBottomPadding = 140.dp

/** Footnote / helper copy style matching SettingsBFootnote (13 sp / 1.45 em, Light). */
private val FootnoteStyle = vibeTextStyle(13.sp, FontWeight.Light, 1.45.em)

/** Intro description style at the top of optional steps (14 sp / 1.45 em, Light). */
private val IntroStyle = vibeTextStyle(14.sp, FontWeight.Light, 1.45.em)

/** Empty search result message style matching ClockAddCity (16 sp / 1.45 em, Light). */
private val EmptySearchStyle = vibeTextStyle(16.sp, FontWeight.Light, 1.45.em)

/** Supporting subtitle with tabular numerals for dates, times, and UTC offsets. */
private val TabularSubtitleStyle = vibeTextStyle(14.sp, FontWeight.Light, 18.sp, tabularNumbers = true)

/**
 * VibeOS v5 UI for all four first-boot setup steps plus the offline time-zone picker sub-page.
 *
 * Follows the closest VibeOS v5 mockup patterns:
 * - Language: SetLanguages + PhoneDisplayOptions radio rows + SetKeyboard + PanelDialog footer
 * - Network: SetNetwork + SetWifi + PanelDialog footer
 * - Date and time: SetDateTime + PanelDialog footer
 * - Time zone picker: ClockAddCity + SetMain search pill
 * - Lock: SetSecurity + PanelDialog footer
 */
@Composable
fun SetupScreenContent(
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
    when (state.step) {
        SetupStep.LANGUAGE -> LanguageStepScreen(
            state = state,
            onSelectLanguage = onSelectLanguage,
            onNext = onNext,
        )
        SetupStep.NETWORK -> NetworkStepScreen(
            state = state,
            onBack = onBack,
            onOpenEuicc = onOpenEuicc,
            onToggleWifi = onToggleWifi,
            onOpenWifiSettings = onOpenWifiSettings,
            onSkip = onSkip,
            onNext = onNext,
        )
        SetupStep.DATE_TIME -> DateTimeStepScreen(
            state = state,
            onBack = onBack,
            onToggleAutoTime = onToggleAutoTime,
            onToggleAutoTimeZone = onToggleAutoTimeZone,
            onOpenTimeZonePicker = onOpenTimeZonePicker,
            onSkip = onSkip,
            onNext = onNext,
        )
        SetupStep.TIME_ZONE_PICKER -> TimeZonePickerScreen(
            state = state,
            onBack = onBack,
            onQueryChange = onTimeZoneQueryChange,
            onSelectTimeZone = onSelectTimeZone,
        )
        SetupStep.LOCK -> LockStepScreen(
            state = state,
            onBack = onBack,
            onOpenPinEnroll = onOpenPinEnroll,
            onOpenFingerprintEnroll = onOpenFingerprintEnroll,
            onSkip = onFinish,
            onDone = onFinish,
        )
    }
}

@Composable
private fun LanguageStepScreen(
    state: SetupUiState,
    onSelectLanguage: (SetupLanguage) -> Unit,
    onNext: () -> Unit,
) {
    ListScreen(
        header = {
            SetupHeader(step = state.step, onBack = null)
        },
        bottomPadding = WizardListBottomPadding,
        overlay = {
            SetupActionBar(
                primaryLabel = "Next",
                onPrimary = onNext,
            )
        },
    ) {
        ErrorNotice(state.errorMessage)
        SectionLabel("Phone language", top = 8.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
        ) {
            SetupLanguage.entries.forEach { language ->
                val selected = language == state.language
                ListRow(
                    modifier = Modifier.selectable(
                        selected = selected,
                        role = Role.RadioButton,
                        onClick = { onSelectLanguage(language) },
                    ),
                    height = 76.dp,
                    spacing = 16.dp,
                    leading = { RadioMark(selected) },
                ) {
                    RowTitle(language.label)
                    RowSubtitle(language.regionLabel)
                }
            }
        }
        SetupFootnote("Sets the language of this phone and its keyboard.")

        SectionLabel("Keyboard")
        ListRow(
            title = "Default keyboard",
            subtitle = state.language.keyboardSummary,
            leading = { IconBadge(VibeIcons.Globe) },
        )
    }
}

@Composable
private fun NetworkStepScreen(
    state: SetupUiState,
    onBack: () -> Unit,
    onOpenEuicc: () -> Unit,
    onToggleWifi: (Boolean) -> Unit,
    onOpenWifiSettings: () -> Unit,
    onSkip: () -> Unit,
    onNext: () -> Unit,
) {
    ListScreen(
        header = {
            SetupHeader(step = state.step, onBack = onBack)
        },
        bottomPadding = WizardListBottomPadding,
        overlay = {
            SetupActionBar(
                secondaryLabel = "Skip",
                onSecondary = onSkip,
                primaryLabel = "Next",
                onPrimary = onNext,
            )
        },
    ) {
        ErrorNotice(state.errorMessage)
        SetupIntro("Optional. This phone works without a connection or an account.")

        SectionLabel("Mobile", top = 20.dp)
        ListRow(
            title = "SIM",
            subtitle = state.simSummary,
            leading = { IconBadge(VibeIcons.SimCard) },
        )
        if (state.esimAvailable) {
            ListRow(
                title = "eSIM",
                subtitle = state.esimSummary,
                leading = { IconBadge(VibeIcons.Plus) },
                onClick = onOpenEuicc,
            )
        } else {
            ListRow(
                title = "eSIM",
                subtitle = "Unavailable on this phone",
                leading = { IconBadge(VibeIcons.SimCard) },
            )
        }

        SectionLabel("Wi-Fi")
        SwitchRow(
            title = "Wi-Fi",
            subtitle = state.wifiSummary,
            checked = state.wifiEnabled,
            onCheckedChange = onToggleWifi,
            leading = { IconBadge(VibeIcons.Wifi) },
        )
        ListRow(
            title = "Choose a network",
            subtitle = "Open Wi-Fi settings",
            leading = { IconBadge(VibeIcons.Gear) },
            onClick = onOpenWifiSettings,
        )
    }
}

@Composable
private fun DateTimeStepScreen(
    state: SetupUiState,
    onBack: () -> Unit,
    onToggleAutoTime: (Boolean) -> Unit,
    onToggleAutoTimeZone: (Boolean) -> Unit,
    onOpenTimeZonePicker: () -> Unit,
    onSkip: () -> Unit,
    onNext: () -> Unit,
) {
    ListScreen(
        header = {
            SetupHeader(step = state.step, onBack = onBack)
        },
        bottomPadding = WizardListBottomPadding,
        overlay = {
            SetupActionBar(
                secondaryLabel = "Skip",
                onSecondary = onSkip,
                primaryLabel = "Next",
                onPrimary = onNext,
            )
        },
    ) {
        ErrorNotice(state.errorMessage)
        SectionLabel("Automatic", top = 8.dp)
        SwitchRow(
            title = "Set time automatically",
            subtitle = if (state.autoTime) "Uses the network time" else "Set by hand",
            checked = state.autoTime,
            onCheckedChange = onToggleAutoTime,
        )
        SwitchRow(
            title = "Set time zone automatically",
            subtitle = if (state.autoTimeZone) "Uses the network time zone" else "Set by hand",
            checked = state.autoTimeZone,
            onCheckedChange = onToggleAutoTimeZone,
        )

        SectionLabel("Current")
        ListRow(
            height = 76.dp,
            leading = { IconBadge(VibeIcons.Clock) },
        ) {
            RowTitle("Date and time")
            VibeTextLine(
                text = state.formattedDateTime,
                style = TabularSubtitleStyle,
                alpha = VibeAlpha.Muted,
            )
        }
        ListRow(
            height = 76.dp,
            onClick = onOpenTimeZonePicker,
            leading = { IconBadge(VibeIcons.Globe) },
        ) {
            RowTitle("Time zone")
            VibeTextLine(
                text = state.timeZoneSummary,
                style = TabularSubtitleStyle,
                alpha = VibeAlpha.Muted,
            )
        }
    }
}

@Composable
private fun TimeZonePickerScreen(
    state: SetupUiState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectTimeZone: (TimeZoneOption) -> Unit,
) {
    val d = VibeTheme.dimens
    val filtered = state.filteredTimeZones()
    val countLabel = if (filtered.size == 1) "1 time zone" else "${filtered.size} time zones"

    val queryState = rememberTextFieldState(initialText = state.timeZoneQuery)
    LaunchedEffect(queryState) {
        snapshotFlow { queryState.text.toString() }.collect { current ->
            if (current != state.timeZoneQuery) {
                onQueryChange(current)
            }
        }
    }
    LaunchedEffect(state.timeZoneQuery) {
        if (queryState.text.toString() != state.timeZoneQuery) {
            queryState.setTextAndPlaceCursorAtEnd(state.timeZoneQuery)
        }
    }

    VibeScreen {
        if (filtered.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = d.pageMargin)
                    .padding(top = 180.dp, bottom = d.listBottom),
            ) {
                ErrorNotice(state.errorMessage)
                VibeText(
                    text = "No time zone matches \u201c${state.timeZoneQuery.trim()}\u201d.",
                    style = EmptySearchStyle,
                    alpha = VibeAlpha.Muted,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = d.pageMargin),
                contentPadding = PaddingValues(top = 176.dp, bottom = d.listBottom),
            ) {
                if (!state.errorMessage.isNullOrBlank()) {
                    item(key = "__error__") {
                        ErrorNotice(state.errorMessage)
                    }
                }
                items(filtered, key = { it.id }) { option ->
                    val current = option.id == state.timeZoneId
                    ListRow(
                        height = 72.dp,
                        onClick = { onSelectTimeZone(option) },
                        trailing = if (current) {
                            { AccentDot(size = 8.dp) }
                        } else {
                            null
                        },
                    ) {
                        RowTitle(option.displayName)
                        VibeTextLine(
                            text = option.offsetLabel,
                            style = TabularSubtitleStyle,
                            alpha = VibeAlpha.Muted,
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .blackHalo()
                .background(VibeTheme.colors.background),
        ) {
            ScreenHeader(
                title = state.step.title,
                nav = HeaderNav.back(onBack, label = "Back to ${state.step.backTitle}"),
                titleStyle = VibeTheme.type.titleMedium,
            ) {
                if (filtered.isNotEmpty()) {
                    RowValue(countLabel)
                }
            }
            TimeZoneSearchPill(
                state = queryState,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = d.pageMargin, end = d.pageMargin, top = 4.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun LockStepScreen(
    state: SetupUiState,
    onBack: () -> Unit,
    onOpenPinEnroll: () -> Unit,
    onOpenFingerprintEnroll: () -> Unit,
    onSkip: () -> Unit,
    onDone: () -> Unit,
) {
    ListScreen(
        header = {
            SetupHeader(step = state.step, onBack = onBack)
        },
        bottomPadding = WizardListBottomPadding,
        overlay = {
            SetupActionBar(
                secondaryLabel = "Skip",
                onSecondary = onSkip,
                primaryLabel = "Done",
                onPrimary = onDone,
            )
        },
    ) {
        ErrorNotice(state.errorMessage)
        SetupIntro(
            "Protect this phone with a PIN and your fingerprint. You can change this later in Settings.",
        )

        SectionLabel("Screen lock", top = 20.dp)
        ListRow(
            title = "Lock PIN",
            subtitle = if (state.hasScreenLock) "Set" else "Not set",
            leading = { IconBadge(VibeIcons.Lock) },
            trailing = if (state.hasScreenLock) {
                { AccentDot() }
            } else {
                null
            },
            onClick = onOpenPinEnroll,
        )
        if (state.canEnrollFingerprint) {
            ListRow(
                title = "Fingerprint",
                subtitle = if (state.hasFingerprint) "Enrolled" else "Not set",
                leading = { IconBadge(VibeIcons.Shield) },
                trailing = if (state.hasFingerprint) {
                    { AccentDot() }
                } else {
                    null
                },
                onClick = onOpenFingerprintEnroll,
            )
        } else {
            ListRow(
                title = "Fingerprint",
                subtitle = "Unavailable on this phone",
                leading = { IconBadge(VibeIcons.Shield) },
            )
        }
    }
}

@Composable
private fun SetupHeader(
    step: SetupStep,
    onBack: (() -> Unit)?,
) {
    val nav = if (onBack != null && step.backTitle != null) {
        HeaderNav.back(onBack, label = "Back to ${step.backTitle}")
    } else {
        null
    }
    ScreenHeader(
        title = step.title,
        nav = nav,
        titleStyle = if (nav == null) VibeTheme.type.titleLarge else VibeTheme.type.titleMedium,
    ) {
        step.stepLabel?.let { label ->
            RowValue(label)
        }
    }
}

/**
 * Floating bottom action bar (48 dp above bottom edge, inside 24 dp margins) matching
 * [com.vibeos.ui.components.BottomFloating] and PanelDialog's secondary/primary PillButton pair.
 */
@Composable
private fun BoxScope.SetupActionBar(
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val pillShape = RoundedCornerShape(24.dp)
    BottomFloating {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (secondaryLabel != null && onSecondary != null) {
                PillButton(
                    text = secondaryLabel,
                    onClick = onSecondary,
                    modifier = Modifier
                        .blackHalo(pillShape, blur = 16.dp, spread = 10.dp)
                        .background(VibeTheme.colors.background, pillShape),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            PillButton(
                text = primaryLabel,
                onClick = onPrimary,
                filled = true,
                modifier = Modifier.blackHalo(pillShape, blur = 16.dp, spread = 10.dp),
            )
        }
    }
}

/** 26 dp outlined circle; the selected item holds the 10 dp orange AccentDot (PhoneDisplayOptions). */
@Composable
private fun RadioMark(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .vibeOutline(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            AccentDot(size = 10.dp)
        }
    }
}

/** Outlined 52 dp search pill (SetMain + ClockAddCity pattern) with inline clear control. */
@Composable
private fun TimeZoneSearchPill(
    state: androidx.compose.foundation.text.input.TextFieldState,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(26.dp)
    val borderInset = cssBorderInset()
    Row(
        modifier = modifier
            .height(52.dp)
            .vibeOutline(shape)
            .padding(
                start = 18.dp + borderInset,
                end = 6.dp + borderInset,
                top = borderInset,
                bottom = borderInset,
            ),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.Search, 18.dp)
        VibeTextField(
            state = state,
            placeholder = "London",
            modifier = Modifier
                .weight(1f)
                .height(40.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            contentDescription = "Search time zones",
        )
        if (state.text.isNotEmpty()) {
            CircleIconButton(
                icon = VibeIcons.Close,
                contentDescription = "Clear search",
                onClick = { state.clearText() },
                size = 40.dp,
                iconSize = 18.dp,
                outlined = false,
            )
        }
    }
}

/** Outlined error card using the VibeOS v5 orange accent ink so errors remain unmistakable. */
@Composable
private fun ErrorNotice(message: String?) {
    if (message.isNullOrBlank()) return
    val shape = RoundedCornerShape(20.dp)
    val borderInset = cssBorderInset()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 16.dp)
            .vibeOutline(shape)
            .padding(
                horizontal = 16.dp + borderInset,
                vertical = 14.dp + borderInset,
            ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.Info, 18.dp, tint = VibeTheme.colors.accent)
        VibeText(
            text = message,
            style = VibeTheme.type.supporting,
            color = VibeTheme.colors.accent,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Supporting intro paragraph shown at the top of optional steps. */
@Composable
private fun SetupIntro(text: String) {
    VibeText(
        text = text,
        style = IntroStyle,
        alpha = VibeAlpha.Muted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp),
    )
}

/** Footnote below a list group (SettingsBFootnote: 13 sp / 1.45 em, Muted, 16 dp top padding). */
@Composable
private fun SetupFootnote(text: String) {
    VibeText(
        text = text,
        style = FootnoteStyle,
        alpha = VibeAlpha.Muted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    )
}
