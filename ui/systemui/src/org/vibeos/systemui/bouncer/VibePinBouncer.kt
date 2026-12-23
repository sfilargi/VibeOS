/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.bouncer

import android.view.KeyEvent
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.LocalView
import com.vibeos.ui.components.PinEntryLayout
import kotlinx.coroutines.launch
import org.vibeos.design.Haptics
import org.vibeos.systemui.statusbar.VibeStatusLineInputs

/**
 * Production VibeOS v5 PIN bouncer matching mockup `Pin` (`Pin.dc.html`, `PinScreen.kt`):
 *  - Top-left `48 dp` circular back button (`top = 40.dp, start = 24.dp`, `22 dp` ArrowLeft)
 *  - Centred `14 dp` cream PIN dots (`20 dp` apart, `top = 250.dp`, digits never exposed)
 *  - Error/lockout/wipe/StrongAuth readout above dots (`top = 196.dp`)
 *  - `280 dp` wide keypad centred at `top = 328.dp` (`72 dp` circular outlined keys, `32 dp`
 *    column gap, `20 dp` row gap); bottom row Backspace · 0 · Enter, Enter live once
 *    `>= minPinLength` digits are in (shared [PinEntryLayout], owner 2026-12-22)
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
 * Pure v5 body of the PIN bouncer, composable inside [VibeBouncerFrame]: the shared VibeOS PIN
 * screen ([PinEntryLayout]: back top left, dots, keypad with Backspace · 0 · Enter) plus the
 * full-width emergency swipe track at the bottom (owner 2026-12-22: keep the track).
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
    onErase: () -> Unit,
    onEmergencyCall: () -> Unit,
    onReturnToCall: () -> Unit,
    onSubmit: () -> Unit,
) {
    PinEntryLayout(
        digitCount = enteredDigitsCount,
        enabled = isInputEnabled,
        canEnter = canSubmit,
        onDigit = { onDigit(it.toString()) },
        onBackspace = onErase,
        onEnter = onSubmit,
        onBack = if (canDismissToLock) onBack else null,
        enterLabel = "Unlock",
        enterTestTag = VibeBouncerTags.SUBMIT_BUTTON,
        dotsTestTag = VibeBouncerTags.PIN_DOTS,
        message = if (displayMessage != null) {
            { m -> VibeBouncerMessage(message = displayMessage, modifier = m) }
        } else {
            null
        },
    )

    VibeBouncerEmergencyTrack(
        actionButton = actionButton,
        onEmergencyCall = onEmergencyCall,
        onReturnToCall = onReturnToCall,
    )
}
