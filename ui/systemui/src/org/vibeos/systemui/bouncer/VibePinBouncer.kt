/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.bouncer

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTopExtraInsets
import kotlinx.coroutines.launch
import org.vibeos.design.Haptics
import org.vibeos.systemui.statusbar.VibeStatusLineInputs

/** One key of the v5 PIN pad (`Pin.dc.html:30-39`). */
private sealed interface VibePinKey {
    data class Digit(val digit: String) : VibePinKey
    data object Reset : VibePinKey
    data object Delete : VibePinKey
}

/** 1–9, then Reset, 0, Delete: four rows of three. */
private val VibePinKeys: List<VibePinKey> =
    (1..9).map { VibePinKey.Digit(it.toString()) } +
        listOf(VibePinKey.Reset, VibePinKey.Digit("0"), VibePinKey.Delete)

/**
 * Production VibeOS v5 PIN bouncer matching mockup `Pin` (`Pin.dc.html`, `PinScreen.kt`):
 *  - Top-left `48 dp` circular back button (`top = 40.dp, start = 24.dp`, `22 dp` ArrowLeft)
 *  - Centred `14 dp` cream PIN dots (`20 dp` apart, `top = 250.dp`, digits never exposed)
 *  - Error/lockout/wipe/StrongAuth readout above dots (`top = 196.dp`) and filled `Unlock`
 *    confirmation pill (`top = 276.dp`, shown only once `>= minPinLength` digits entered)
 *  - `280 dp` wide keypad centred at `top = 328.dp` (`72 dp` circular outlined keys, `32 dp`
 *    column gap, `20 dp` row gap; `RotateCcw` reset, `0`, `Backspace` delete)
 *  - Full-width `"Swipe right to make an emergency call"` `SwipeTrack` (`bottom = 48.dp`)
 *    wired to `BouncerActionButtonInteractor` (real emergency dialer / return to call)
 *  - Hardware keyboard input, lockout enforcement, and 20-second idle auto-clear
 */
@Composable
fun VibePinBouncer(
    state: VibeBouncerState,
    bridge: VibeBouncerBridge,
    statusInputs: VibeStatusLineInputs = VibeStatusLineInputs(showTime = true),
    showStatusLine: Boolean = true,
    idleTimeoutMs: Long = VibeBouncerLogic.IDLE_TIMEOUT_MS,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val digits = remember { mutableStateListOf<Int>() }
    var isAuthenticating by remember { mutableStateOf(false) }
    val feedback = rememberTransientFeedback()
    val idleTracker = rememberIdleTracker(bridge::elapsedRealtimeMs)

    val lockoutSeconds = rememberLockoutRemainingSeconds(
        lockoutEndElapsedMs = state.lockoutEndElapsedMs,
        elapsedRealtimeMs = bridge::elapsedRealtimeMs,
    )
    val isLockedOut = lockoutSeconds > 0
    val isInputEnabled = !isLockedOut && !isAuthenticating

    fun clearBuffer() {
        VibeBouncerLogic.zeroizeDigits(digits)
    }

    DisposableEffect(Unit) {
        onDispose { clearBuffer() }
    }

    fun dismissBack() {
        clearBuffer()
        feedback.clear()
        if (state.canDismissToLock) {
            bridge.onDismissToLock()
        }
    }

    VibeBouncerIdleEffect(
        lastInteractionElapsedMs = idleTracker.lastInteractionElapsedMs,
        elapsedRealtimeMs = bridge::elapsedRealtimeMs,
        paused = isAuthenticating,
        timeoutMs = idleTimeoutMs,
        onTimeout = {
            VibeBouncerLogic.zeroizeDigits(digits)
            feedback.clear()
            if (state.canDismissToLock) {
                bridge.onDismissToLock()
            }
        },
    )

    fun submit(tryAutoConfirm: Boolean) {
        if (!isInputEnabled) return
        val minRequired = if (tryAutoConfirm) {
            state.hintedPinLength ?: state.minPinLength
        } else {
            state.minPinLength
        }
        if (digits.size < minRequired) return

        val attempt = digits.toList()
        isAuthenticating = true
        scope.launch {
            try {
                val outcome = bridge.authenticatePin(attempt, tryAutoConfirm = tryAutoConfirm)
                when (outcome) {
                    BouncerAuthOutcome.Succeeded -> {
                        clearBuffer()
                        feedback.clear()
                        view.performHapticFeedback(Haptics.confirm)
                    }

                    BouncerAuthOutcome.Failed -> {
                        clearBuffer()
                        feedback.transientError = null
                        feedback.showFailureMessage = true
                        view.performHapticFeedback(Haptics.reject)
                    }

                    BouncerAuthOutcome.Skipped -> {
                        if (!tryAutoConfirm) {
                            clearBuffer()
                        }
                    }
                }
            } finally {
                isAuthenticating = false
                idleTracker.recordInteraction()
            }
        }
    }

    fun appendDigit(digit: Int) {
        idleTracker.recordInteraction()
        bridge.onUserInteraction()
        if (!isInputEnabled) return
        val maxLen = state.hintedPinLength?.takeIf { state.isAutoConfirmEnabled }
            ?: VibeBouncerLogic.MAX_PIN_LENGTH
        if (digits.size >= maxLen) return
        digits.add(digit)
        feedback.transientError = null
        if (state.isAutoConfirmEnabled && state.hintedPinLength != null && digits.size == state.hintedPinLength) {
            submit(tryAutoConfirm = true)
        }
    }

    fun eraseLast() {
        idleTracker.recordInteraction()
        bridge.onUserInteraction()
        if (!isInputEnabled || digits.isEmpty()) return
        digits.removeAt(digits.lastIndex)
    }

    val displayMessage = VibeBouncerLogic.resolveDisplayMessage(
        method = BouncerAuthMethod.Pin,
        lockoutEndElapsedMs = state.lockoutEndElapsedMs,
        nowElapsedMs = bridge.elapsedRealtimeMs(),
        failedAttempts = state.failedAttempts,
        showFailureMessage = feedback.showFailureMessage,
        upcomingWipe = state.upcomingWipe,
        transientError = feedback.transientError,
        strongAuthFlags = state.strongAuthFlags,
    )

    val canSubmit = VibeBouncerLogic.canSubmitPin(
        digitCount = digits.size,
        minPinLength = state.minPinLength,
        isLockedOut = isLockedOut,
        isAuthenticating = isAuthenticating,
    )

    VibeBouncerFrame(
        statusInputs = statusInputs,
        showStatusLine = showStatusLine,
        onReturnToCall = bridge::onReturnToCall,
        onHardwareKey = { type, keyCode ->
            when {
                keyCode == KeyEvent.KEYCODE_BACK -> {
                    if (type == KeyEventType.KeyUp) dismissBack()
                    true
                }
                type != KeyEventType.KeyDown -> false
                keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                    appendDigit(keyCode - KeyEvent.KEYCODE_0)
                    true
                }
                keyCode in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> {
                    appendDigit(keyCode - KeyEvent.KEYCODE_NUMPAD_0)
                    true
                }
                keyCode == KeyEvent.KEYCODE_DEL -> {
                    eraseLast()
                    true
                }
                keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    submit(tryAutoConfirm = false)
                    true
                }
                else -> false
            }
        },
        modifier = modifier,
    ) {
        VibePinBouncerContent(
            enteredDigitsCount = digits.size,
            displayMessage = displayMessage,
            isInputEnabled = isInputEnabled,
            canSubmit = canSubmit,
            canDismissToLock = state.canDismissToLock,
            actionButton = state.actionButton,
            onBack = { dismissBack() },
            onDigit = { label ->
                val digit = label.singleOrNull()?.digitToIntOrNull()
                if (digit != null) {
                    idleTracker.recordInteraction()
                    bridge.onUserInteraction()
                    if (isInputEnabled) {
                        val maxLen = state.hintedPinLength?.takeIf { state.isAutoConfirmEnabled }
                            ?: VibeBouncerLogic.MAX_PIN_LENGTH
                        if (digits.size < maxLen) {
                            digits.add(digit)
                            feedback.transientError = null
                            if (state.isAutoConfirmEnabled && state.hintedPinLength != null && digits.size == state.hintedPinLength) {
                                submit(tryAutoConfirm = true)
                            }
                        }
                    }
                }
            },
            onReset = {
                idleTracker.recordInteraction()
                bridge.onUserInteraction()
                if (isInputEnabled && digits.isNotEmpty()) {
                    clearBuffer()
                }
            },
            onErase = {
                idleTracker.recordInteraction()
                bridge.onUserInteraction()
                if (isInputEnabled && digits.isNotEmpty()) {
                    digits.removeAt(digits.lastIndex)
                }
            },
            onEmergencyCall = {
                idleTracker.recordInteraction()
                bridge.onEmergencyCall()
            },
            onReturnToCall = {
                idleTracker.recordInteraction()
                bridge.onReturnToCall()
            },
            onSubmit = {
                idleTracker.recordInteraction()
                if (isInputEnabled) {
                    submit(tryAutoConfirm = false)
                }
            },
        )
    }
}

/**
 * Pure v5 body of the PIN bouncer (mockup `Pin.dc.html`), composable inside [VibeBouncerFrame].
 */
@Composable
fun BoxScope.VibePinBouncerContent(
    enteredDigitsCount: Int,
    displayMessage: BouncerDisplayMessage?,
    isInputEnabled: Boolean,
    canSubmit: Boolean,
    canDismissToLock: Boolean = true,
    actionButton: BouncerActionButtonState = BouncerActionButtonState.EmergencyCall,
    onBack: () -> Unit,
    onDigit: (String) -> Unit,
    onReset: () -> Unit = {},
    onErase: () -> Unit,
    onEmergencyCall: () -> Unit,
    onReturnToCall: () -> Unit,
    onSubmit: () -> Unit,
) {
    val d = VibeTheme.dimens

    if (canDismissToLock) {
        CircleIconButton(
            icon = VibeIcons.ArrowLeft,
            contentDescription = "Back",
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(vibeTopExtraInsets())
                .padding(top = d.headerTop, start = d.pageMargin),
            iconSize = 22.dp,
        )
    }

    if (displayMessage != null) {
        VibeBouncerMessage(
            message = displayMessage,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 196.dp),
        )
    }

    // Entered digits: 14 dp dots, 20 dp apart, centred at top 250 dp (`Pin.dc.html:25`).
    VibePinDots(
        count = enteredDigitsCount,
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(top = 250.dp),
    )

    if (canSubmit) {
        PillButton(
            text = "Unlock",
            onClick = onSubmit,
            filled = true,
            height = 40.dp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 276.dp)
                .semantics { testTag = VibeBouncerTags.SUBMIT_BUTTON },
        )
    }

    // Keypad: 280 dp wide at top 328 dp, centred; 3 columns 32 dp apart, rows 20 dp apart.
    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 328.dp)
            .width(280.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        VibePinKeys.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                row.forEach { key ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        when (key) {
                            is VibePinKey.Digit -> VibePinKeyButton(
                                label = key.digit,
                                enabled = isInputEnabled,
                                onClick = { onDigit(key.digit) },
                            ) {
                                VibeText(key.digit, VibePinKeyDigitStyle)
                            }

                            VibePinKey.Reset -> VibePinKeyButton(
                                label = "Reset",
                                enabled = isInputEnabled,
                                onClick = onReset,
                            ) {
                                VibeIcon(VibeIcons.RotateCcw, 24.dp)
                            }

                            VibePinKey.Delete -> VibePinKeyButton(
                                label = "Delete",
                                enabled = isInputEnabled,
                                onClick = onErase,
                            ) {
                                VibeIcon(VibeIcons.Backspace, 24.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    // Emergency call: full-width groove (left 24, right 24), 48 above the bottom (`Pin.dc.html:40`).
    VibeBouncerEmergencyTrack(
        actionButton = actionButton,
        onEmergencyCall = onEmergencyCall,
        onReturnToCall = onReturnToCall,
    )
}
