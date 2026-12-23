/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.bouncer

import android.view.KeyEvent
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.PinEntryLayout
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.launch
import org.vibeos.design.Haptics
import org.vibeos.systemui.statusbar.VibeStatusLineInputs

/**
 * Production VibeOS v5 SIM PIN and 3-step SIM PUK bouncer wired to `SimBouncerInteractor`:
 *  - Identical VibeOS v5 circular keypad and emergency groove geometry as [VibePinBouncer].
 *  - Headers follow the active stage: `"Enter SIM PIN"`, `"Enter SIM PUK"`, `"New SIM PIN"`,
 *    `"Confirm SIM PIN"`.
 *  - Supports GSM 02.17 length validation (4–8 digits for SIM PIN; >= 8 digits for SIM PUK),
 *    3-step PUK entry with mismatch recovery, `supplyIccLockPin` / `supplyIccLockPuk`,
 *    `KeyguardUpdateMonitor.reportSimUnlocked(subId)` via [bridge], and optional `Disable eSIM`.
 */
@Composable
fun VibeSimBouncer(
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
    val baseSim = state.simState ?: VibeBouncerLogic.initialSimFlowState(
        subscriptionId = -1,
        isPukLocked = false,
    )
    var simFlow by remember(baseSim.subscriptionId) {
        mutableStateOf(baseSim)
    }
    val idleTracker = rememberIdleTracker(bridge::elapsedRealtimeMs)

    // Keep metadata synced and promote Pin -> PukCode when Telephony broadcasts PUK_REQUIRED
    // without wiping errorMessage or clobbering in-progress 3-step PUK entry.
    LaunchedEffect(
        baseSim.isPukLocked,
        baseSim.carrierName,
        baseSim.isLockedEsim,
        baseSim.activeModemCount,
    ) {
        simFlow = VibeBouncerLogic.syncSimFlowMetadata(simFlow, baseSim)
    }

    fun clearDigits() {
        VibeBouncerLogic.zeroizeDigits(digits)
    }

    DisposableEffect(Unit) {
        onDispose {
            clearDigits()
            bridge.onResetSimPukInput()
        }
    }

    fun dismissBack() {
        clearDigits()
        bridge.onResetSimPukInput()
        if (state.canDismissToLock) {
            bridge.onDismissToLock()
        }
    }

    VibeBouncerIdleEffect(
        lastInteractionElapsedMs = idleTracker.lastInteractionElapsedMs,
        elapsedRealtimeMs = bridge::elapsedRealtimeMs,
        paused = simFlow.isVerifying,
        timeoutMs = idleTimeoutMs,
        onTimeout = {
            clearDigits()
            if (state.canDismissToLock) {
                bridge.onResetSimPukInput()
                bridge.onDismissToLock()
            }
        },
    )

    val isInputEnabled = !simFlow.isVerifying

    fun appendDigit(digit: Int) {
        idleTracker.recordInteraction()
        bridge.onUserInteraction()
        if (!isInputEnabled) return
        val maxDigits = if (simFlow.stage == SimLockStage.PukCode) {
            VibeBouncerLogic.MAX_SIM_PUK_LENGTH
        } else {
            VibeBouncerLogic.MAX_SIM_PIN_LENGTH
        }
        if (digits.size >= maxDigits) return
        digits.add(digit)
        if (simFlow.errorMessage != null) {
            simFlow = simFlow.copy(errorMessage = null)
        }
    }

    fun eraseLast() {
        idleTracker.recordInteraction()
        bridge.onUserInteraction()
        if (!isInputEnabled || digits.isEmpty()) return
        digits.removeAt(digits.lastIndex)
    }

    fun submit() {
        idleTracker.recordInteraction()
        if (!isInputEnabled) return
        val entry = digits.joinToString(separator = "")
        val step = VibeBouncerLogic.advanceSimFlow(simFlow, entry)
        clearDigits()

        when (step) {
            is SimFlowStep.StateChanged -> {
                simFlow = step.state
                if (step.isError) {
                    view.performHapticFeedback(Haptics.reject)
                } else {
                    view.performHapticFeedback(Haptics.click)
                }
            }

            is SimFlowStep.SubmitPin -> {
                simFlow = step.state
                scope.launch {
                    val result = bridge.verifySimPin(simFlow.subscriptionId, step.pin)
                    val updated = VibeBouncerLogic.applySimVerificationResult(simFlow, result)
                    simFlow = updated
                    if (updated.isUnlocked) {
                        view.performHapticFeedback(Haptics.confirm)
                    } else {
                        view.performHapticFeedback(Haptics.reject)
                    }
                    idleTracker.recordInteraction()
                }
            }

            is SimFlowStep.SubmitPuk -> {
                simFlow = step.state
                scope.launch {
                    val result = bridge.verifySimPuk(
                        subscriptionId = simFlow.subscriptionId,
                        puk = step.puk,
                        newPin = step.newPin,
                    )
                    bridge.onResetSimPukInput()
                    val updated = VibeBouncerLogic.applySimVerificationResult(simFlow, result)
                    simFlow = updated
                    if (updated.isUnlocked) {
                        view.performHapticFeedback(Haptics.confirm)
                    } else {
                        view.performHapticFeedback(Haptics.reject)
                    }
                    idleTracker.recordInteraction()
                }
            }
        }
    }

    val displayMessage: BouncerDisplayMessage? = when {
        simFlow.isVerifying -> BouncerDisplayMessage(
            text = "Checking SIM…",
            tone = BouncerMessageTone.Quiet,
        )
        !simFlow.errorMessage.isNullOrBlank() -> BouncerDisplayMessage(
            text = simFlow.errorMessage.orEmpty(),
            tone = BouncerMessageTone.Alert,
        )
        !state.externalMessage.isNullOrBlank() -> BouncerDisplayMessage(
            text = state.externalMessage,
            tone = BouncerMessageTone.Alert,
        )
        else -> null
    }

    val canSubmit = VibeBouncerLogic.canSubmitSimInput(
        stage = simFlow.stage,
        digitCount = digits.size,
        isVerifying = simFlow.isVerifying,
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
                    submit()
                    true
                }
                else -> false
            }
        },
        modifier = modifier,
    ) {
        VibeSimBouncerContent(
            simFlow = simFlow,
            enteredDigitsCount = digits.size,
            displayMessage = displayMessage,
            canSubmit = canSubmit,
            canDismissToLock = state.canDismissToLock,
            actionButton = state.actionButton,
            onBack = { dismissBack() },
            onDigit = { label ->
                val digit = label.singleOrNull()?.digitToIntOrNull()
                if (digit != null && !simFlow.isVerifying) {
                    appendDigit(digit)
                }
            },
            onErase = {
                if (!simFlow.isVerifying) {
                    eraseLast()
                }
            },
            onDisableEsim = {
                idleTracker.recordInteraction()
                bridge.onDisableEsim()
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
                if (isInputEnabled) {
                    submit()
                }
            },
        )
    }
}

/**
 * Pure VibeOS v5 body of the SIM PIN / PUK bouncer for production and host RNG tests: the shared
 * VibeOS PIN screen ([PinEntryLayout], owner 2026-12-22 "all screens should reuse that screen")
 * with the stage title, SIM card line, optional "Disable eSIM", and the emergency swipe track.
 */
@Composable
fun BoxScope.VibeSimBouncerContent(
    simFlow: SimFlowState,
    enteredDigitsCount: Int,
    displayMessage: BouncerDisplayMessage?,
    canSubmit: Boolean,
    canDismissToLock: Boolean = true,
    actionButton: BouncerActionButtonState = BouncerActionButtonState.EmergencyCall,
    onBack: () -> Unit,
    onDigit: (String) -> Unit,
    onErase: () -> Unit,
    onDisableEsim: () -> Unit = {},
    onEmergencyCall: () -> Unit,
    onReturnToCall: () -> Unit,
    onSubmit: () -> Unit,
) {
    val isInputEnabled = !simFlow.isVerifying
    val (enterLabel, _) = VibeBouncerLogic.simFooterActionLabel(simFlow.stage)
    val contextLabel = VibeBouncerLogic.simContextLabel(simFlow)

    PinEntryLayout(
        digitCount = enteredDigitsCount,
        enabled = isInputEnabled,
        canEnter = canSubmit,
        onDigit = { onDigit(it.toString()) },
        onBackspace = onErase,
        onEnter = onSubmit,
        onBack = if (canDismissToLock) onBack else null,
        title = VibeBouncerLogic.simHeaderTitle(simFlow.stage),
        enterLabel = enterLabel,
        enterTestTag = VibeBouncerTags.SUBMIT_BUTTON,
        dotsTestTag = VibeBouncerTags.PIN_DOTS,
        context = if (contextLabel != null) {
            { m ->
                VibeText(
                    text = contextLabel,
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                    textAlign = TextAlign.Center,
                    modifier = m.semantics { testTag = VibeBouncerTags.SIM_CONTEXT_LABEL },
                )
            }
        } else {
            null
        },
        message = if (displayMessage != null) {
            { m -> VibeBouncerMessage(message = displayMessage, modifier = m) }
        } else {
            null
        },
        action = if (simFlow.isLockedEsim) {
            { m ->
                PillButton(
                    text = "Disable eSIM",
                    onClick = if (isInputEnabled) onDisableEsim else null,
                    height = 40.dp,
                    modifier = m.semantics { testTag = VibeBouncerTags.DISABLE_ESIM_BUTTON },
                )
            }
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
