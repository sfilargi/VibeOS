/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HaloSize
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.PinEntryLayout
import com.vibeos.ui.components.PinMessage
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.theme.vibeTopExtraInsets
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Native VibeOS v5 Screen lock and Fingerprint Settings screens (`v36-native-security`):
 * - `SetConfirmCredentialScreen` (`ConfirmLockPassword` / `ConfirmLockPattern`)
 * - `SetScreenLockScreen` (`ChooseLockGeneric`)
 * - `SetChoosePinPasswordScreen` (`ChooseLockPassword`)
 * - `SetChoosePatternScreen` (`ChooseLockPattern`)
 * - `SetFingerprintSettingsScreen` (`FingerprintSettings`)
 * - `SetFingerprintEnrollScreen` (`FingerprintEnrollIntroduction` / `FindSensor` / `Enrolling` / `Finish`)
 *
 * Built strictly from existing VibeOS v5 components (`VibeDesignSystem` / `SettingsV5Parts`),
 * zero Material components, zero fake/embedded keyboards (uses system IME `BasicTextField`
 * with `imePadding()`).
 */

@Composable
private fun SecurityPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
    floating: Boolean = com.vibeos.ui.components.LocalFloatingOverlay.current,
) {
    PillButton(
        text = text,
        onClick = if (enabled) onClick else null,
        modifier = modifier.then(
            if (!enabled) Modifier.semantics(mergeDescendants = true) { disabled() } else Modifier,
        ),
        filled = filled,
        floating = floating,
        contentAlpha = if (enabled) 1f else VibeAlpha.Line,
    )
}

@Composable
private fun SecretUnderlineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    contentDescriptionText: String,
    isNumericPin: Boolean,
    enabled: Boolean,
    onSubmit: () -> Unit,
) {
    // Keep the screen-lock PIN/password out of autofill, so a password manager doesn't offer to
    // save it. Same as AOSP: SystemUI PasswordBouncer.kt (importantForAutofill =
    // NO_EXCLUDE_DESCENDANTS on its view, restored on dispose) and Settings
    // choose_lock_password.xml / confirm_lock_password_normal.xml (android:importantForAutofill=
    // "noExcludeDescendants"). Owner 2026-12-22: setting or entering the PIN popped up a
    // "save password" offer.
    val view = LocalView.current
    DisposableEffect(view) {
        val previousImportantForAutofill = view.importantForAutofill
        view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        onDispose { view.importantForAutofill = previousImportantForAutofill }
    }
    val outline = VibeTheme.dimens.outline
    val colors = VibeTheme.colors
    BasicTextField(
        value = value,
        onValueChange = { next ->
            if (isNumericPin) {
                if (next.all { it in '0'..'9' }) onValueChange(next)
            } else {
                onValueChange(next)
            }
        },
        enabled = enabled,
        singleLine = true,
        textStyle = VibeTheme.type.body.merge(color = colors.content),
        cursorBrush = SolidColor(colors.content),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (isNumericPin) KeyboardType.NumberPassword else KeyboardType.Password,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onDone = { onSubmit() },
            onNext = { onSubmit() },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp + outline)
            .bottomDivider(
                color = if (enabled) colors.content else colors.content.copy(alpha = VibeAlpha.Line),
                width = outline,
            )
            .padding(bottom = outline)
            .semantics { contentDescription = contentDescriptionText },
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    VibeTextLine(placeholder, VibeTheme.type.body, alpha = VibeAlpha.Placeholder)
                }
                inner()
            }
        },
    )
}

@Composable
private fun PlainUnderlineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    contentDescriptionText: String,
    onSubmit: () -> Unit,
) {
    val outline = VibeTheme.dimens.outline
    val colors = VibeTheme.colors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = VibeTheme.type.body.merge(color = colors.content),
        cursorBrush = SolidColor(colors.content),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp + outline)
            .bottomDivider(color = colors.content, width = outline)
            .padding(bottom = outline)
            .semantics { contentDescription = contentDescriptionText },
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    VibeTextLine(placeholder, VibeTheme.type.body, alpha = VibeAlpha.Placeholder)
                }
                inner()
            }
        },
    )
}

@Composable
private fun BoxScope.SecurityConfirmOverlay(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val borderInset = cssBorderInset()
    BottomFloating {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .blackHalo(shape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
                .clip(shape)
                .background(VibeTheme.colors.background)
                .vibeOutline(shape)
                .padding(20.dp + borderInset),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VibeText(title, VibeTheme.type.titleMedium)
            VibeText(message, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillButton(
                    text = "Cancel",
                    onClick = onDismiss,
                    filled = false,
                    floating = false,
                )
                PillButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    filled = true,
                    floating = false,
                )
            }
        }
    }
}

/**
 * Interactive 3x3 VibeOS v5 lock pattern grid (Canvas + drag gesture + click/tap input
 * matching AOSP 17 `LockPatternView` & `ChooseLockPattern.java:653`).
 */
@Composable
fun VibePatternGrid(
    selectedCells: List<Int>,
    enabled: Boolean,
    isError: Boolean = false,
    onCellsChange: (List<Int>) -> Unit,
    onPatternDragComplete: (List<Int>) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val contentColor = VibeTheme.colors.content
    val accentColor = VibeTheme.colors.accent
    val lineColor = if (isError) accentColor else contentColor
    val gridSize = 276.dp
    val cellSize = 92.dp
    var currentCells by remember { mutableStateOf(selectedCells) }
    currentCells = selectedCells
    var dragPointer by remember { mutableStateOf<Offset?>(null) }

    Box(
        modifier = modifier
            .size(gridSize)
            .semantics { contentDescription = "Pattern grid" }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val cellW = size.width / 3f
                val cellH = size.height / 3f
                val hitRadius = minOf(cellW, cellH) * 0.36f
                fun hitCell(pos: Offset): Int? {
                    for (idx in 0..8) {
                        val cx = (idx % 3 + 0.5f) * cellW
                        val cy = (idx / 3 + 0.5f) * cellH
                        if (hypot((pos.x - cx).toDouble(), (pos.y - cy).toDouble()) <= hitRadius) {
                            return idx
                        }
                    }
                    return null
                }
                detectDragGestures(
                    onDragStart = { start ->
                        dragPointer = start
                        val hit = hitCell(start)
                        val next = if (hit != null) listOf(hit) else emptyList()
                        currentCells = next
                        onCellsChange(next)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        dragPointer = change.position
                        val hit = hitCell(change.position)
                        if (hit != null) {
                            val updated = SecuritySettingsLogic.appendPatternCell(currentCells, hit)
                            if (updated != currentCells) {
                                currentCells = updated
                                onCellsChange(updated)
                            }
                        }
                    },
                    onDragEnd = {
                        dragPointer = null
                        if (currentCells.isNotEmpty()) {
                            onPatternDragComplete(currentCells)
                        }
                    },
                    onDragCancel = {
                        dragPointer = null
                    },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cellW = size.width / 3f
            val cellH = size.height / 3f
            fun centerOf(idx: Int): Offset = Offset(
                x = (idx % 3 + 0.5f) * cellW,
                y = (idx / 3 + 0.5f) * cellH,
            )
            // Connecting segments
            for (i in 0 until selectedCells.size - 1) {
                drawLine(
                    color = lineColor.copy(alpha = 0.85f),
                    start = centerOf(selectedCells[i]),
                    end = centerOf(selectedCells[i + 1]),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            val activeDrag = dragPointer
            if (activeDrag != null && selectedCells.isNotEmpty()) {
                drawLine(
                    color = lineColor.copy(alpha = 0.45f),
                    start = centerOf(selectedCells.last()),
                    end = activeDrag,
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            // 9 dots
            for (idx in 0..8) {
                val c = centerOf(idx)
                val selected = idx in selectedCells
                if (selected) {
                    drawCircle(
                        color = lineColor,
                        radius = 22.dp.toPx(),
                        center = c,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                    drawCircle(
                        color = lineColor,
                        radius = 7.dp.toPx(),
                        center = c,
                    )
                } else {
                    drawCircle(
                        color = contentColor.copy(alpha = if (enabled) 0.55f else VibeAlpha.Line),
                        radius = 6.dp.toPx(),
                        center = c,
                    )
                }
            }
        }

        // Accessible tap targets for click-input / TalkBack / Robolectric interaction.
        Column(modifier = Modifier.fillMaxSize()) {
            for (row in 0..2) {
                Row(modifier = Modifier.fillMaxWidth().height(cellSize)) {
                    for (col in 0..2) {
                        val idx = row * 3 + col
                        Box(
                            modifier = Modifier
                                .size(cellSize)
                                .semantics {
                                    contentDescription = "Pattern dot ${idx + 1}"
                                    role = Role.Button
                                }
                                .then(
                                    if (enabled) {
                                        Modifier.vibeClickable(
                                            onClick = {
                                                val updated = SecuritySettingsLogic.appendPatternCell(
                                                    selectedCells,
                                                    idx,
                                                )
                                                onCellsChange(updated)
                                            },
                                        )
                                    } else {
                                        Modifier
                                    },
                                ),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Settings › Security › Confirm current screen lock (`ConfirmLockPassword` / `ConfirmLockPattern`).
 */
@Composable
fun SetConfirmCredentialScreen(
    state: ConfirmCredentialUiState,
    onCancel: () -> Unit = {},
    onSubmitPinOrPassword: (CharArray) -> Unit = {},
    onSubmitPattern: (List<Int>) -> Unit = {},
    onLockoutExpired: () -> Unit = {},
) {
    var secretText by remember(state.currentKind) { mutableStateOf("") }
    var patternCells by remember(state.currentKind) { mutableStateOf<List<Int>>(emptyList()) }
    var remainingLockoutMs by remember(state.lockoutRemainingMs) {
        mutableLongStateOf(state.lockoutRemainingMs)
    }

    LaunchedEffect(state.lockoutRemainingMs) {
        remainingLockoutMs = state.lockoutRemainingMs
        while (remainingLockoutMs > 0L) {
            delay(1_000L)
            remainingLockoutMs = (remainingLockoutMs - 1_000L).coerceAtLeast(0L)
            if (remainingLockoutMs == 0L) {
                onLockoutExpired()
            }
        }
    }

    val isLockedOut = remainingLockoutMs > 0L
    val isPattern = state.currentKind == SecuritySettingsLogic.ScreenLockKind.PATTERN
    val isPin = state.currentKind == SecuritySettingsLogic.ScreenLockKind.PIN
    val inputEnabled = !state.verifying && !isLockedOut

    if (isPin) {
        // The shared VibeOS PIN screen, same as the lock screen (owner 2026-12-22: "all screens
        // should reuse that screen"). No text field, so nothing is offered to autofill.
        val canEnter = inputEnabled && secretText.isNotEmpty()
        val alert = when {
            isLockedOut -> SecuritySettingsLogic.formatLockoutCountdown(remainingLockoutMs)
            !state.errorMessage.isNullOrBlank() -> state.errorMessage
            else -> null
        }
        VibeScreen {
            PinEntryLayout(
                digitCount = secretText.length,
                enabled = inputEnabled,
                canEnter = canEnter,
                onDigit = { digit ->
                    if (secretText.length < SecuritySettingsLogic.MAX_PASSWORD_LENGTH) {
                        secretText += digit
                    }
                },
                onBackspace = { secretText = secretText.dropLast(1) },
                onEnter = {
                    if (canEnter) {
                        val chars = secretText.toCharArray()
                        secretText = ""
                        onSubmitPinOrPassword(chars)
                    }
                },
                onBack = {
                    secretText = ""
                    onCancel()
                },
                title = state.title,
                enterLabel = if (state.verifying) "Checking" else "Next",
                message = { m ->
                    PinMessage(text = alert ?: state.subtitle, isAlert = alert != null, modifier = m)
                },
            )
        }
        return
    }

    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = VibeTheme.dimens.pageMargin)
                .windowInsetsPadding(vibeTopExtraInsets())
                .padding(top = VibeTheme.dimens.listTop, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            VibeText(
                text = state.subtitle,
                style = VibeTheme.type.bodySmall,
                alpha = VibeAlpha.Muted,
            )

            if (isPattern) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    VibePatternGrid(
                        selectedCells = patternCells,
                        enabled = inputEnabled,
                        isError = !state.errorMessage.isNullOrBlank(),
                        onCellsChange = { patternCells = it },
                        onPatternDragComplete = { cells ->
                            if (cells.size >= SecuritySettingsLogic.MIN_LOCK_PATTERN_SIZE) {
                                onSubmitPattern(cells)
                                patternCells = emptyList()
                            }
                        },
                    )
                }
            } else {
                SecretUnderlineField(
                    value = secretText,
                    onValueChange = { secretText = it },
                    placeholder = if (isPin) "Enter PIN" else "Enter password",
                    contentDescriptionText = if (isPin) "Current PIN" else "Current password",
                    isNumericPin = isPin,
                    enabled = inputEnabled,
                    onSubmit = {
                        if (inputEnabled && secretText.isNotEmpty()) {
                            val chars = secretText.toCharArray()
                            secretText = ""
                            onSubmitPinOrPassword(chars)
                        }
                    },
                )
            }

            if (isLockedOut) {
                VibeText(
                    text = SecuritySettingsLogic.formatLockoutCountdown(remainingLockoutMs),
                    style = VibeTheme.type.supporting,
                    color = VibeTheme.colors.accent,
                )
            } else if (!state.errorMessage.isNullOrBlank()) {
                VibeText(
                    text = state.errorMessage,
                    style = VibeTheme.type.supporting,
                    color = VibeTheme.colors.accent,
                )
            }
        }

        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(
                title = state.title,
                nav = HeaderNav.back(onCancel),
                titleStyle = VibeTheme.type.titleMedium,
            )
        }

        BottomFloating(modifier = Modifier.imePadding()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PillButton(
                    text = if (isPattern && patternCells.isNotEmpty()) "Clear" else "Cancel",
                    onClick = {
                        if (isPattern && patternCells.isNotEmpty()) {
                            patternCells = emptyList()
                        } else {
                            secretText = ""
                            patternCells = emptyList()
                            onCancel()
                        }
                    },
                    filled = false,
                    modifier = Modifier.weight(1f),
                )
                val canSubmit = inputEnabled && if (isPattern) {
                    patternCells.size >= SecuritySettingsLogic.MIN_LOCK_PATTERN_SIZE
                } else {
                    secretText.isNotEmpty()
                }
                SecurityPillButton(
                    text = if (state.verifying) "Checking…" else "Next",
                    onClick = {
                        if (!canSubmit) return@SecurityPillButton
                        if (isPattern) {
                            val cells = patternCells
                            patternCells = emptyList()
                            onSubmitPattern(cells)
                        } else {
                            val chars = secretText.toCharArray()
                            secretText = ""
                            onSubmitPinOrPassword(chars)
                        }
                    },
                    filled = true,
                    enabled = canSubmit,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Settings › Security › Device unlock › Screen lock (`ChooseLockGeneric`).
 */
@Composable
fun SetScreenLockScreen(
    state: ScreenLockPickerUiState,
    onBack: () -> Unit = {},
    onSelectLockKind: (SecuritySettingsLogic.ScreenLockKind) -> Unit = {},
    onConfirmRemoveLock: (disableLockScreen: Boolean) -> Unit = {},
    onToggleVisiblePattern: (Boolean) -> Unit = {},
    onToggleEnhancedPinPrivacy: (Boolean) -> Unit = {},
    onToggleAutoPinConfirm: (Boolean) -> Unit = {},
    onTogglePowerButtonLocks: (Boolean) -> Unit = {},
    onLockAfterChoose: (Int) -> Unit = {},
) {
    var pendingRemoveKind by remember { mutableStateOf<SecuritySettingsLogic.ScreenLockKind?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = if (state.forFingerprintSetup) "Choose screen lock" else "Screen lock",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                )
            },
        ) {
            SectionLabel("Unlock selection", top = 8.dp)
            state.options.forEach { option ->
                val icon = when (option.kind) {
                    SecuritySettingsLogic.ScreenLockKind.NONE -> VibeIcons.Ban
                    SecuritySettingsLogic.ScreenLockKind.SWIPE -> VibeIcons.LockOpen
                    SecuritySettingsLogic.ScreenLockKind.PATTERN -> VibeIcons.Grid
                    SecuritySettingsLogic.ScreenLockKind.PIN -> VibeIcons.Dialpad
                    SecuritySettingsLogic.ScreenLockKind.PASSWORD -> VibeIcons.Key
                }
                ListRow(
                    title = option.title,
                    subtitle = option.subtitle,
                    leading = { IconBadge(icon) },
                    trailing = if (option.selected) {
                        { VibeIcon(VibeIcons.Check, 18.dp) }
                    } else {
                        null
                    },
                    onClick = if (option.enabled) {
                        {
                            if (!option.kind.isSecure && state.currentKind.isSecure) {
                                pendingRemoveKind = option.kind
                            } else {
                                onSelectLockKind(option.kind)
                            }
                        }
                    } else {
                        null
                    },
                )
            }

            if (!state.footerNotice.isNullOrBlank()) {
                SettingsFootnote(state.footerNotice)
            }

            if (!state.forFingerprintSetup && state.currentKind.isSecure) {
                SectionLabel("Screen lock settings")
                if (state.showVisiblePatternToggle) {
                    SettingsSwitchRow(
                        title = "Make pattern visible",
                        checked = state.visiblePatternOn,
                        onCheckedChange = onToggleVisiblePattern,
                    )
                }
                if (state.showEnhancedPinPrivacyToggle) {
                    SettingsSwitchRow(
                        title = "Enhanced PIN privacy",
                        subtitle = "Disable animations while entering PIN",
                        checked = state.enhancedPinPrivacyOn,
                        onCheckedChange = onToggleEnhancedPinPrivacy,
                    )
                }
                if (state.showAutoPinConfirmToggle) {
                    SettingsSwitchRow(
                        title = "Auto-confirm unlock",
                        subtitle = "Unlock without tapping Enter for a 6-digit or longer PIN",
                        checked = state.autoPinConfirmOn,
                        onCheckedChange = onToggleAutoPinConfirm,
                    )
                }
                if (state.showPowerButtonLocksToggle) {
                    SettingsSwitchRow(
                        title = "Power button instantly locks",
                        checked = state.powerButtonLocksOn,
                        onCheckedChange = onTogglePowerButtonLocks,
                    )
                }
                SectionLabel("Lock after screen timeout", top = 16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingsLogic.LOCK_AFTER_LABELS.forEachIndexed { idx, label ->
                        Chip(
                            text = label,
                            selected = idx == state.lockAfterChoice,
                            onClick = { onLockAfterChoose(idx) },
                        )
                    }
                }
            }
        }

        val removeTarget = pendingRemoveKind
        if (removeTarget != null) {
            SecurityConfirmOverlay(
                title = "Remove screen lock?",
                message = SecuritySettingsLogic.removeScreenLockWarningMessage(
                    hasFingerprints = state.hasEnrolledFingerprints,
                ),
                confirmLabel = "Delete",
                onConfirm = {
                    pendingRemoveKind = null
                    onConfirmRemoveLock(removeTarget == SecuritySettingsLogic.ScreenLockKind.NONE)
                },
                onDismiss = { pendingRemoveKind = null },
            )
        }
    }
}

/**
 * Settings › Security › Set a PIN / Set a password (`ChooseLockPassword`).
 */
@Composable
fun SetChoosePinPasswordScreen(
    state: ChoosePinPasswordUiState,
    onInputChanged: (CharArray) -> Unit = {},
    onToggleAutoPinConfirm: (Boolean) -> Unit = {},
    onSubmitFirst: (CharArray) -> Unit = {},
    onSubmitConfirm: (CharArray) -> Unit = {},
    onCancel: () -> Unit = {},
) {
    var inputText by remember(state.isAlphaMode, state.stage) {
        mutableStateOf("")
    }

    val title = when (state.stage) {
        ChooseSecretStage.ENTER -> if (state.isAlphaMode) "Set a password" else "Set a PIN"
        ChooseSecretStage.CONFIRM,
        ChooseSecretStage.CONFIRM_MISMATCH ->
            if (state.isAlphaMode) "Re-enter your password" else "Re-enter your PIN"
    }
    val placeholder = when (state.stage) {
        ChooseSecretStage.ENTER -> if (state.isAlphaMode) "Enter new password" else "Enter new PIN"
        ChooseSecretStage.CONFIRM,
        ChooseSecretStage.CONFIRM_MISMATCH ->
            if (state.isAlphaMode) "Re-enter password" else "Re-enter PIN"
    }
    val submitLabel = when {
        state.saving -> "Saving…"
        state.stage == ChooseSecretStage.ENTER -> "Next"
        else -> "Confirm"
    }
    val canSubmit = !state.saving && when (state.stage) {
        ChooseSecretStage.ENTER -> state.isCurrentInputValid && inputText.isNotEmpty()
        ChooseSecretStage.CONFIRM,
        ChooseSecretStage.CONFIRM_MISMATCH ->
            inputText.length >= SecuritySettingsLogic.MIN_LOCK_PASSWORD_SIZE
    }

    fun triggerSubmit() {
        if (!canSubmit) return
        val chars = inputText.toCharArray()
        inputText = ""
        if (state.stage == ChooseSecretStage.ENTER) {
            onSubmitFirst(chars)
        } else {
            onSubmitConfirm(chars)
        }
    }

    fun updateInput(next: String) {
        inputText = next
        if (state.stage == ChooseSecretStage.ENTER) {
            val copy = next.toCharArray()
            onInputChanged(copy)
            copy.fill('\u0000')
        }
    }

    if (!state.isAlphaMode) {
        // The shared VibeOS PIN screen, same as the lock screen (owner 2026-12-22: "all screens
        // should reuse that screen"). No text field, so nothing is offered to autofill.
        val alert = when {
            state.stage == ChooseSecretStage.CONFIRM_MISMATCH -> "PINs don’t match"
            !state.errorMessage.isNullOrBlank() -> state.errorMessage
            state.stage == ChooseSecretStage.ENTER && inputText.isNotEmpty() &&
                state.validationMessages.isNotEmpty() -> state.validationMessages.joinToString("\n")
            else -> null
        }
        val prompt = when {
            state.stage != ChooseSecretStage.ENTER -> "Enter the same PIN again"
            state.forFingerprintSetup -> "For security, set a screen lock before adding a fingerprint."
            state.validationMessages.isNotEmpty() -> state.validationMessages.joinToString("\n")
            else -> "Enter a new PIN"
        }
        VibeScreen {
            PinEntryLayout(
                digitCount = inputText.length,
                enabled = !state.saving,
                canEnter = canSubmit,
                onDigit = { digit ->
                    if (inputText.length < SecuritySettingsLogic.MAX_PASSWORD_LENGTH) {
                        updateInput(inputText + digit)
                    }
                },
                onBackspace = { if (inputText.isNotEmpty()) updateInput(inputText.dropLast(1)) },
                onEnter = { triggerSubmit() },
                onBack = {
                    inputText = ""
                    onCancel()
                },
                title = title,
                enterLabel = submitLabel,
                message = { m -> PinMessage(text = alert ?: prompt, isAlert = alert != null, modifier = m) },
            )
            if (state.stage == ChooseSecretStage.ENTER && state.showAutoPinConfirmOption) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(
                            start = VibeTheme.dimens.pageMargin,
                            end = VibeTheme.dimens.pageMargin,
                            bottom = VibeTheme.dimens.floatingBottom,
                        ),
                ) {
                    SettingsSwitchRow(
                        title = "Auto-confirm unlock",
                        subtitle = "Unlock without tapping Enter",
                        checked = state.autoPinConfirmChecked,
                        onCheckedChange = onToggleAutoPinConfirm,
                    )
                }
            }
        }
        return
    }

    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = VibeTheme.dimens.pageMargin)
                .windowInsetsPadding(vibeTopExtraInsets())
                .padding(top = VibeTheme.dimens.listTop, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.forFingerprintSetup && state.stage == ChooseSecretStage.ENTER) {
                VibeText(
                    text = "For security, set a screen lock before adding a fingerprint.",
                    style = VibeTheme.type.bodySmall,
                    alpha = VibeAlpha.Muted,
                )
            }

            SecretUnderlineField(
                value = inputText,
                onValueChange = { next ->
                    inputText = next
                    if (state.stage == ChooseSecretStage.ENTER) {
                        val copy = next.toCharArray()
                        onInputChanged(copy)
                        copy.fill('\u0000')
                    }
                },
                placeholder = placeholder,
                contentDescriptionText = title,
                isNumericPin = !state.isAlphaMode,
                enabled = !state.saving,
                onSubmit = { triggerSubmit() },
            )

            if (state.stage == ChooseSecretStage.CONFIRM_MISMATCH) {
                VibeText(
                    text = if (state.isAlphaMode) "Passwords don’t match" else "PINs don’t match",
                    style = VibeTheme.type.supporting,
                    color = VibeTheme.colors.accent,
                )
            } else if (state.stage == ChooseSecretStage.ENTER && state.validationMessages.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.validationMessages.forEach { msg ->
                        VibeText(
                            text = msg,
                            style = VibeTheme.type.supporting,
                            color = if (inputText.isEmpty()) {
                                VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted)
                            } else {
                                VibeTheme.colors.accent
                            },
                        )
                    }
                }
            }

            if (!state.errorMessage.isNullOrBlank()) {
                VibeText(
                    text = state.errorMessage,
                    style = VibeTheme.type.supporting,
                    color = VibeTheme.colors.accent,
                )
            }

            if (state.stage == ChooseSecretStage.ENTER && state.showAutoPinConfirmOption) {
                SettingsSwitchRow(
                    title = "Auto-confirm unlock",
                    subtitle = "Unlock without tapping Enter",
                    checked = state.autoPinConfirmChecked,
                    onCheckedChange = onToggleAutoPinConfirm,
                )
            }
        }

        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(
                title = title,
                nav = HeaderNav.back(
                    onClick = {
                        inputText = ""
                        onCancel()
                    },
                ),
                titleStyle = VibeTheme.type.titleMedium,
            )
        }

        BottomFloating(modifier = Modifier.imePadding()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PillButton(
                    text = if (inputText.isNotEmpty()) "Clear" else "Cancel",
                    onClick = {
                        if (inputText.isNotEmpty()) {
                            inputText = ""
                            if (state.stage == ChooseSecretStage.ENTER) {
                                onInputChanged(CharArray(0))
                            }
                        } else {
                            onCancel()
                        }
                    },
                    filled = false,
                    modifier = Modifier.weight(1f),
                )
                SecurityPillButton(
                    text = submitLabel,
                    onClick = { triggerSubmit() },
                    filled = true,
                    enabled = canSubmit,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Settings › Security › Draw an unlock pattern (`ChooseLockPattern`).
 */
@Composable
fun SetChoosePatternScreen(
    state: ChoosePatternUiState,
    drawnCells: List<Int>,
    onCellsChange: (List<Int>) -> Unit = {},
    onPatternDragComplete: (List<Int>) -> Unit = {},
    onClear: () -> Unit = {},
    onNextOrConfirm: () -> Unit = {},
    onCancel: () -> Unit = {},
) {
    val title = when (state.stage) {
        ChoosePatternStage.DRAW,
        ChoosePatternStage.TOO_SHORT,
        ChoosePatternStage.FIRST_VALID -> "Set a pattern"
        ChoosePatternStage.CONFIRM,
        ChoosePatternStage.CONFIRM_MISMATCH,
        ChoosePatternStage.CONFIRMED -> "Confirm pattern"
    }
    val guidance = when (state.stage) {
        ChoosePatternStage.DRAW -> "Draw an unlock pattern. Connect at least 4 dots."
        ChoosePatternStage.TOO_SHORT -> SecuritySettingsLogic.patternTooShortMessage()
        ChoosePatternStage.FIRST_VALID -> "Pattern recorded"
        ChoosePatternStage.CONFIRM -> "Draw pattern again to confirm"
        ChoosePatternStage.CONFIRM_MISMATCH -> "Try again — patterns don’t match"
        ChoosePatternStage.CONFIRMED -> "Your new unlock pattern"
    }
    val isError = state.stage == ChoosePatternStage.TOO_SHORT ||
        state.stage == ChoosePatternStage.CONFIRM_MISMATCH
    val canAdvance = !state.saving && (
        state.stage == ChoosePatternStage.FIRST_VALID ||
            state.stage == ChoosePatternStage.CONFIRMED ||
            SecuritySettingsLogic.isPatternValid(drawnCells)
        )
    val primaryLabel = when {
        state.saving -> "Saving…"
        state.stage == ChoosePatternStage.CONFIRM ||
            state.stage == ChoosePatternStage.CONFIRM_MISMATCH ||
            state.stage == ChoosePatternStage.CONFIRMED -> "Confirm"
        else -> "Next"
    }

    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = VibeTheme.dimens.pageMargin)
                .windowInsetsPadding(vibeTopExtraInsets())
                .padding(top = VibeTheme.dimens.listTop, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            VibeText(
                text = guidance,
                style = VibeTheme.type.bodySmall,
                color = if (isError) VibeTheme.colors.accent else VibeTheme.colors.content,
                alpha = if (isError) 1f else VibeAlpha.Muted,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!state.errorMessage.isNullOrBlank()) {
                VibeText(
                    text = state.errorMessage,
                    style = VibeTheme.type.supporting,
                    color = VibeTheme.colors.accent,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
            VibePatternGrid(
                selectedCells = drawnCells,
                enabled = !state.saving,
                isError = isError,
                onCellsChange = onCellsChange,
                onPatternDragComplete = onPatternDragComplete,
            )
        }

        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(
                title = title,
                nav = HeaderNav.back(onCancel),
                titleStyle = VibeTheme.type.titleMedium,
            )
        }

        BottomFloating {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PillButton(
                    text = if (drawnCells.isNotEmpty()) "Clear" else "Cancel",
                    onClick = { if (drawnCells.isNotEmpty()) onClear() else onCancel() },
                    filled = false,
                    modifier = Modifier.weight(1f),
                )
                SecurityPillButton(
                    text = primaryLabel,
                    onClick = onNextOrConfirm,
                    filled = true,
                    enabled = canAdvance,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Settings › Security › Device unlock › Fingerprint (`FingerprintSettings`).
 */
@Composable
fun SetFingerprintSettingsScreen(
    state: FingerprintSettingsUiState,
    onBack: () -> Unit = {},
    onAddFingerprint: () -> Unit = {},
    onRenameFingerprint: (biometricId: Int, newName: String) -> Unit = { _, _ -> },
    onDeleteFingerprint: (FingerprintEntryUi) -> Unit = {},
    onToggleKeyguardUnlock: (Boolean) -> Unit = {},
    onToggleAppVerify: (Boolean) -> Unit = {},
    onToggleScreenOffUdfps: (Boolean) -> Unit = {},
) {
    var renamingTarget by remember { mutableStateOf<FingerprintEntryUi?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deletingTarget by remember { mutableStateOf<FingerprintEntryUi?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Fingerprint",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleLarge,
                )
            },
        ) {
            if (!state.hasHardware) {
                SettingsFootnote("No fingerprint sensor is available on this phone.")
                return@ListScreen
            }

            SectionLabel("Enrolled fingerprints", top = 8.dp)
            if (state.fingerprints.isEmpty()) {
                SettingsFootnote("No fingerprints added yet.")
            } else {
                state.fingerprints.forEach { fp ->
                    ListRow(
                        title = fp.name,
                        subtitle = if (fp.removing) "Removing…" else "Tap to rename",
                        leading = { IconBadge(VibeIcons.Shield) },
                        trailing = {
                            CircleIconButton(
                                icon = VibeIcons.Trash,
                                contentDescription = "Delete ${fp.name}",
                                onClick = {
                                    if (!fp.removing) {
                                        deletingTarget = fp
                                    }
                                },
                                size = 40.dp,
                                iconSize = 18.dp,
                            )
                        },
                        onClick = if (!fp.removing) {
                            {
                                renamingTarget = fp
                                renameDraft = fp.name
                            }
                        } else {
                            null
                        },
                    )
                }
            }

            ListRow(
                title = "Add fingerprint",
                subtitle = state.addSubtitle,
                leading = { IconBadge(VibeIcons.Plus) },
                onClick = if (state.canAddFingerprint) onAddFingerprint else null,
            )

            if (state.fingerprints.isNotEmpty() && !state.adminDisabled) {
                SectionLabel("Use fingerprint to")
                SettingsSwitchRow(
                    title = "Unlock your phone",
                    checked = state.keyguardUnlockOn,
                    onCheckedChange = onToggleKeyguardUnlock,
                )
                SettingsSwitchRow(
                    title = "Verify it’s you in apps",
                    checked = state.appVerifyOn,
                    onCheckedChange = onToggleAppVerify,
                )
                if (state.showScreenOffUdfpsToggle) {
                    SettingsSwitchRow(
                        title = "Screen-off Fingerprint Unlock",
                        subtitle = "Unlock even when the screen is off",
                        checked = state.screenOffUdfpsOn,
                        onCheckedChange = onToggleScreenOffUdfps,
                    )
                }
            }

            SettingsFootnote(
                "In addition to unlocking your phone, you can also use your fingerprint to authorize purchases and app access.",
            )
        }

        // Rename bottom sheet
        val renameFp = renamingTarget
        if (renameFp != null) {
            val shape = RoundedCornerShape(24.dp)
            val borderInset = cssBorderInset()
            BottomFloating(modifier = Modifier.imePadding()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blackHalo(shape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
                        .clip(shape)
                        .background(VibeTheme.colors.background)
                        .vibeOutline(shape)
                        .padding(20.dp + borderInset),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VibeText("Rename fingerprint", VibeTheme.type.titleMedium)
                    PlainUnderlineField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it },
                        placeholder = "Fingerprint name",
                        contentDescriptionText = "Fingerprint name",
                        onSubmit = {
                            val trimmed = renameDraft.trim()
                            if (trimmed.isNotEmpty()) {
                                renamingTarget = null
                                onRenameFingerprint(renameFp.biometricId, trimmed)
                            }
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    ) {
                        PillButton(
                            text = "Cancel",
                            onClick = { renamingTarget = null },
                            filled = false,
                            floating = false,
                        )
                        SecurityPillButton(
                            text = "Save",
                            onClick = {
                                val trimmed = renameDraft.trim()
                                if (trimmed.isNotEmpty()) {
                                    renamingTarget = null
                                    onRenameFingerprint(renameFp.biometricId, trimmed)
                                }
                            },
                            filled = true,
                            enabled = renameDraft.trim().isNotEmpty(),
                            floating = false,
                        )
                    }
                }
            }
        }

        // Delete confirmation sheet
        val deleteFp = deletingTarget
        if (deleteFp != null) {
            val isLast = state.fingerprints.size <= 1
            SecurityConfirmOverlay(
                title = if (isLast) "Remove all fingerprints?" else "Remove fingerprint?",
                message = SecuritySettingsLogic.deleteFingerprintWarning(
                    name = deleteFp.name,
                    isLastFingerprint = isLast,
                ),
                confirmLabel = "Delete",
                onConfirm = {
                    deletingTarget = null
                    onDeleteFingerprint(deleteFp)
                },
                onDismiss = { deletingTarget = null },
            )
        }
    }
}

/**
 * Settings › Security › Fingerprint › Enroll (`FingerprintEnrollIntroduction` /
 * `FingerprintEnrollFindSensor` / `FingerprintEnrollEnrolling` / `FingerprintEnrollFinish`).
 *
 * On UDFPS devices, `FingerprintManager.enroll(..., ENROLL_ENROLL, ENROLL_REASON_SETTINGS)`
 * activates SystemUI's transparent `UdfpsTouchOverlay` (`UdfpsTouchOverlay.kt:23-26`) which
 * routes touches to the HAL and sends `onUdfpsOverlayShown` / `onUdfpsPointerDown` / `onUdfpsPointerUp`.
 * Just like AOSP `UdfpsEnrollEnrollingView.java:316-336`, this screen renders the v5 sensor
 * progress ring directly at the physical scaled sensor coordinates.
 */
@Composable
fun SetFingerprintEnrollScreen(
    state: FingerprintEnrollUiState,
    onCancel: () -> Unit = {},
    onAgreeIntro: () -> Unit = {},
    onStartEnrolling: () -> Unit = {},
    onRetry: () -> Unit = {},
    onAddAnother: () -> Unit = {},
    onDone: () -> Unit = {},
) {
    val density = LocalDensity.current
    val scaled = SecuritySettingsLogic.scaleUdfpsSensor(
        centerXPx = state.sensor.centerXPx,
        centerYPx = state.sensor.centerYPx,
        radiusPx = state.sensor.radiusPx,
        scaleFactor = state.sensor.scaleFactor,
    )
    val hasPhysicalUdfpsCoords = state.sensor.isUdfps &&
        scaled.centerX > 0f && scaled.centerY > 0f && scaled.radiusPx > 0f

    VibeScreen {
        when (state.step) {
            FingerprintEnrollStep.INTRO -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = VibeTheme.dimens.pageMargin)
                        .windowInsetsPadding(vibeTopExtraInsets())
                        .padding(top = VibeTheme.dimens.listTop, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    VibeText(
                        text = "Use your fingerprint to unlock your phone or verify it’s you, like when you sign in to apps or approve a purchase.",
                        style = VibeTheme.type.bodyMedium,
                    )
                    VibeText(
                        text = "Your fingerprint data is stored securely on this device and never leaves the phone. You can remove your fingerprints at any time in Settings.",
                        style = VibeTheme.type.bodySmall,
                        alpha = VibeAlpha.Muted,
                    )
                }
                Box(Modifier.align(Alignment.TopStart)) {
                    ScreenHeader(
                        title = "Allow fingerprint unlock",
                        nav = HeaderNav.back(onCancel),
                        titleStyle = VibeTheme.type.titleMedium,
                    )
                }
                BottomFloating {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PillButton(
                            text = "Cancel",
                            onClick = onCancel,
                            filled = false,
                            modifier = Modifier.weight(1f),
                        )
                        PillButton(
                            text = "I agree",
                            onClick = onAgreeIntro,
                            filled = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            FingerprintEnrollStep.FIND_SENSOR -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = VibeTheme.dimens.pageMargin)
                        .windowInsetsPadding(vibeTopExtraInsets())
                        .padding(top = VibeTheme.dimens.listTop, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    VibeText(
                        text = "How to set up your fingerprint",
                        style = VibeTheme.type.bodyLarge,
                    )
                    VibeText(
                        text = if (state.sensor.isUdfps) {
                            "The fingerprint sensor is on your screen. You’ll capture your fingerprint on the next screen."
                        } else {
                            "Locate the fingerprint sensor on your phone. You’ll capture your fingerprint on the next screen."
                        },
                        style = VibeTheme.type.bodySmall,
                        alpha = VibeAlpha.Muted,
                    )
                    VibeText(
                        text = "Tap Start when you’re ready to press and hold your finger on the marked area.",
                        style = VibeTheme.type.bodySmall,
                        alpha = VibeAlpha.Muted,
                    )
                }
                if (hasPhysicalUdfpsCoords) {
                    UdfpsSensorRingAtPhysicalCoords(
                        centerXPx = scaled.centerX,
                        centerYPx = scaled.centerY,
                        radiusPx = scaled.radiusPx,
                        progressFraction = 0f,
                        pointerDown = false,
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        VibeFingerprintRing(
                            diameterDp = 96.dp,
                            progressFraction = 0f,
                            pointerDown = false,
                        )
                    }
                }
                Box(Modifier.align(Alignment.TopStart)) {
                    ScreenHeader(
                        title = "Add fingerprint",
                        nav = HeaderNav.back(onCancel),
                        titleStyle = VibeTheme.type.titleMedium,
                    )
                }
                BottomFloating {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PillButton(
                            text = "Cancel",
                            onClick = onCancel,
                            filled = false,
                            modifier = Modifier.weight(1f),
                        )
                        PillButton(
                            text = "Start",
                            onClick = onStartEnrolling,
                            filled = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            FingerprintEnrollStep.ENROLLING -> {
                val pct = (state.progressFraction * 100f).roundToInt().coerceIn(0, 100)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = VibeTheme.dimens.pageMargin)
                        .windowInsetsPadding(vibeTopExtraInsets())
                        .padding(top = VibeTheme.dimens.listTop, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VibeText(
                        text = "$pct%",
                        style = vibeTextStyle(40.sp, FontWeight.ExtraLight, 1.em, tabularNumbers = true),
                    )
                    VibeText(
                        text = state.stageTitle,
                        style = VibeTheme.type.bodyLarge,
                    )
                    VibeText(
                        text = state.stageDescription,
                        style = VibeTheme.type.bodySmall,
                        alpha = VibeAlpha.Muted,
                    )
                    if (!state.helpMessage.isNullOrBlank()) {
                        VibeText(
                            text = state.helpMessage,
                            style = VibeTheme.type.supporting,
                            color = VibeTheme.colors.accent,
                        )
                    }
                }

                // Render sensor target at exact physical UDFPS coordinates once SystemUI's
                // transparent touch overlay is attached (or unconditionally if non-UDFPS).
                if (hasPhysicalUdfpsCoords) {
                    if (state.overlayShown || state.totalSteps > 0) {
                        UdfpsSensorRingAtPhysicalCoords(
                            centerXPx = scaled.centerX,
                            centerYPx = scaled.centerY,
                            radiusPx = scaled.radiusPx,
                            progressFraction = state.progressFraction,
                            pointerDown = state.pointerDown,
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        VibeFingerprintRing(
                            diameterDp = 112.dp,
                            progressFraction = state.progressFraction,
                            pointerDown = state.pointerDown,
                        )
                    }
                }

                Box(Modifier.align(Alignment.TopStart)) {
                    ScreenHeader(
                        title = "Add fingerprint",
                        nav = HeaderNav.back(onCancel),
                        titleStyle = VibeTheme.type.titleMedium,
                    )
                }

                // Keep Cancel button clear of the UDFPS sensor area (bottom-start pill)
                val cancelBottomPadding = if (hasPhysicalUdfpsCoords) {
                    with(density) { 28.dp }
                } else {
                    VibeTheme.dimens.floatingBottom
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(
                            start = VibeTheme.dimens.pageMargin,
                            end = VibeTheme.dimens.pageMargin,
                            bottom = cancelBottomPadding,
                        ),
                ) {
                    PillButton(
                        text = "Cancel",
                        onClick = onCancel,
                        filled = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            FingerprintEnrollStep.FINISH -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = VibeTheme.dimens.pageMargin)
                        .windowInsetsPadding(vibeTopExtraInsets())
                        .padding(top = VibeTheme.dimens.listTop, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    VibeText(
                        text = "Whenever you see the fingerprint icon, you can use your fingerprint to unlock your phone or verify it’s you.",
                        style = VibeTheme.type.bodyMedium,
                    )
                    VibeText(
                        text = SettingsLogic.fingerprintSummary(
                            hasHardware = true,
                            enrolledCount = state.enrolledCount.coerceAtLeast(1),
                        ),
                        style = VibeTheme.type.bodySmall,
                        alpha = VibeAlpha.Muted,
                    )
                }
                Box(Modifier.align(Alignment.TopStart)) {
                    ScreenHeader(
                        title = "Fingerprint added",
                        nav = HeaderNav.back(onDone),
                        titleStyle = VibeTheme.type.titleMedium,
                    )
                }
                BottomFloating {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (state.canAddAnother) {
                            PillButton(
                                text = "Add another",
                                onClick = onAddAnother,
                                filled = false,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        PillButton(
                            text = "Done",
                            onClick = onDone,
                            filled = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            FingerprintEnrollStep.ERROR -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = VibeTheme.dimens.pageMargin)
                        .windowInsetsPadding(vibeTopExtraInsets())
                        .padding(top = VibeTheme.dimens.listTop, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    VibeText(
                        text = state.errorMessage ?: "Fingerprint enrollment couldn’t be completed.",
                        style = VibeTheme.type.bodyMedium,
                        color = VibeTheme.colors.accent,
                    )
                    VibeText(
                        text = "Make sure the screen and your finger are clean and dry, then try again.",
                        style = VibeTheme.type.bodySmall,
                        alpha = VibeAlpha.Muted,
                    )
                }
                Box(Modifier.align(Alignment.TopStart)) {
                    ScreenHeader(
                        title = "Enrollment stopped",
                        nav = HeaderNav.back(onCancel),
                        titleStyle = VibeTheme.type.titleMedium,
                    )
                }
                BottomFloating {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PillButton(
                            text = "Done",
                            onClick = onCancel,
                            filled = false,
                            modifier = Modifier.weight(1f),
                        )
                        PillButton(
                            text = "Try again",
                            onClick = onRetry,
                            filled = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.UdfpsSensorRingAtPhysicalCoords(
    centerXPx: Float,
    centerYPx: Float,
    radiusPx: Float,
    progressFraction: Float,
    pointerDown: Boolean,
) {
    val density = LocalDensity.current
    val outerRadiusPx = radiusPx + with(density) { 14.dp.toPx() }
    val boxSizeDp = with(density) { (outerRadiusPx * 2f).toDp() }
    val leftPx = (centerXPx - outerRadiusPx).roundToInt()
    val topPx = (centerYPx - outerRadiusPx).roundToInt()
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .offset { IntOffset(leftPx, topPx) },
    ) {
        VibeFingerprintRing(
            diameterDp = boxSizeDp,
            progressFraction = progressFraction,
            pointerDown = pointerDown,
        )
    }
}

/**
 * VibeOS v5 dashed fingerprint sensor mark (matching handover `FingerprintScreen.kt`)
 * with an orange/cream progress arc during enrollment.
 */
@Composable
private fun VibeFingerprintRing(
    diameterDp: androidx.compose.ui.unit.Dp,
    progressFraction: Float,
    pointerDown: Boolean,
) {
    val ink = VibeTheme.colors.content
    val accent = VibeTheme.colors.accent
    Canvas(
        modifier = Modifier
            .size(diameterDp)
            .semantics {
                contentDescription = "Fingerprint sensor"
                role = Role.Image
            },
    ) {
        val innerRadius = (size.minDimension / 2f) - 14.dp.toPx()
        val progressRadius = (size.minDimension / 2f) - 3.dp.toPx()

        if (pointerDown) {
            drawCircle(
                color = ink.copy(alpha = 0.14f),
                radius = innerRadius.coerceAtLeast(16.dp.toPx()),
            )
        }
        // Dashed sensor circle matching handover FingerprintScreen.kt
        drawCircle(
            color = ink,
            radius = innerRadius.coerceAtLeast(16.dp.toPx()),
            style = Stroke(
                width = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.238.dp.toPx())),
            ),
        )
        // Outer progress track
        drawCircle(
            color = ink.copy(alpha = VibeAlpha.Line),
            radius = progressRadius.coerceAtLeast(20.dp.toPx()),
            style = Stroke(width = 2.dp.toPx()),
        )
        if (progressFraction > 0f) {
            drawArc(
                color = accent,
                startAngle = -90f,
                sweepAngle = 360f * progressFraction.coerceIn(0f, 1f),
                useCenter = false,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}
