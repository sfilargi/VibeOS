/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.bouncer

import android.view.KeyEvent
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.vibeos.rams.design.Haptics
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Keypad
import org.vibeos.rams.systemui.statusbar.RamsStatusLineInputs

/**
 * Production PIN bouncer matching `PinMockup` (`Screens.kt:86-107`, `colour-code.png`):
 *  - `RamsStatusLine(showTime = true)` in the top band
 *  - `Header("Enter your PIN", back = "Lock")` (no CloseKey)
 *  - Centred `16 dp` `Rams.Ink` dots (`8 dp` spacing, digits never shown)
 *  - Centred `15 sp` red error/lockout/wipe sentence or quiet StrongAuth prompt
 *  - Unified 5-row round-ended `68 dp` `Keypad(starHash = false)` disabled during lockout
 *  - `Footer` with filled green `Emergency call` (or `Return to call`) left and `Unlock ↑` right
 *    (idle outline until `>= minPinLength` digits and not locked out, then active `LightTone`/`Ink`)
 *  - 20-second touch-inactivity timeout clearing the digit buffer and returning to Lock
 */
@Composable
fun RamsPinBouncer(
    state: RamsBouncerState,
    bridge: RamsBouncerBridge,
    statusInputs: RamsStatusLineInputs = RamsStatusLineInputs(showTime = true),
    showStatusLine: Boolean = true,
    idleTimeoutMs: Long = RamsBouncerLogic.IDLE_TIMEOUT_MS,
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
        RamsBouncerLogic.zeroizeDigits(digits)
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

    RamsBouncerIdleEffect(
        lastInteractionElapsedMs = idleTracker.lastInteractionElapsedMs,
        elapsedRealtimeMs = bridge::elapsedRealtimeMs,
        paused = isAuthenticating,
        timeoutMs = idleTimeoutMs,
        onTimeout = {
            RamsBouncerLogic.zeroizeDigits(digits)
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
            ?: RamsBouncerLogic.MAX_PIN_LENGTH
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

    val displayMessage = RamsBouncerLogic.resolveDisplayMessage(
        method = BouncerAuthMethod.Pin,
        lockoutEndElapsedMs = state.lockoutEndElapsedMs,
        nowElapsedMs = bridge.elapsedRealtimeMs(),
        failedAttempts = state.failedAttempts,
        showFailureMessage = feedback.showFailureMessage,
        upcomingWipe = state.upcomingWipe,
        transientError = feedback.transientError,
        strongAuthFlags = state.strongAuthFlags,
    )

    val canSubmit = RamsBouncerLogic.canSubmitPin(
        digitCount = digits.size,
        minPinLength = state.minPinLength,
        isLockedOut = isLockedOut,
        isAuthenticating = isAuthenticating,
    )

    RamsBouncerFrame(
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
        RamsPinBouncerContent(
            enteredDigitsCount = digits.size,
            displayMessage = displayMessage,
            isInputEnabled = isInputEnabled,
            canSubmit = canSubmit,
            canDismissToLock = state.canDismissToLock,
            actionButton = state.actionButton,
            onBack = {
                RamsBouncerLogic.zeroizeDigits(digits)
                feedback.clear()
                if (state.canDismissToLock) {
                    bridge.onDismissToLock()
                }
            },
            onDigit = { label ->
                val digit = label.singleOrNull()?.digitToIntOrNull()
                if (digit != null) {
                    idleTracker.recordInteraction()
                    bridge.onUserInteraction()
                    if (isInputEnabled) {
                        val maxLen = state.hintedPinLength?.takeIf { state.isAutoConfirmEnabled }
                            ?: RamsBouncerLogic.MAX_PIN_LENGTH
                        if (digits.size < maxLen) {
                            digits.add(digit)
                            feedback.transientError = null
                            if (state.isAutoConfirmEnabled &&
                                state.hintedPinLength != null &&
                                digits.size == state.hintedPinLength
                            ) {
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
 * Pure slot-map body of the PIN bouncer, composable inside either [RamsBouncerFrame] (production)
 * or `MockScreen` (host RNG golden screenshot diff against `StorybookScreens["pin"]`).
 */
@Composable
fun ColumnScope.RamsPinBouncerContent(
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
    Header(
        title = RamsBouncerLogic.headerTitle(BouncerAuthMethod.Pin),
        back = if (canDismissToLock) "Lock" else null,
        close = false,
        onBack = onBack,
    )
    Spacer(Modifier.height(150.dp))
    RamsPinDots(count = enteredDigitsCount)
    Spacer(Modifier.height(20.dp))
    RamsBouncerMessage(message = displayMessage)
    Spacer(Modifier.weight(1f))
    Keypad(
        starHash = false,
        erase = true,
        eraseEnabled = isInputEnabled && enteredDigitsCount > 0,
        onDigit = if (isInputEnabled) onDigit else null,
        onErase = if (isInputEnabled && enteredDigitsCount > 0) onErase else null,
    )
    RamsBouncerFooter(
        actionButton = actionButton,
        onEmergencyCall = onEmergencyCall,
        onReturnToCall = onReturnToCall,
        rightLabel = "Unlock",
        rightArrow = "↑",
        canSubmit = canSubmit,
        onSubmit = onSubmit,
    )
}
