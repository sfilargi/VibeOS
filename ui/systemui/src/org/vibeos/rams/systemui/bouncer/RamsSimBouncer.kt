/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.bouncer

import android.view.KeyEvent
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Haptics
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Keypad
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.systemui.statusbar.RamsStatusLineInputs

/**
 * Production SIM PIN and 3-step SIM PUK bouncer wired to `SimBouncerInteractor`:
 *  - Identical `PinMockup` geometry (`RamsStatusLine(showTime = true)`, `Header`, centred `16 dp`
 *    dots, centred `15 sp` message, 5-row round-ended `68 dp` `Keypad(starHash = false)`, `Footer`).
 *  - Headers follow the active stage: `"Enter SIM PIN"`, `"Enter SIM PUK"`, `"New SIM PIN"`,
 *    `"Confirm SIM PIN"`.
 *  - Supports GSM 02.17 length validation (4–8 digits for SIM PIN; >= 8 digits for SIM PUK),
 *    3-step PUK entry with mismatch recovery, `supplyIccLockPin` / `supplyIccLockPuk`,
 *    `KeyguardUpdateMonitor.reportSimUnlocked(subId)` via [bridge], and optional `Disable eSIM`
 *    secondary act in `PairRow` left when `isLockedEsim` is true.
 */
@Composable
fun RamsSimBouncer(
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
    val baseSim = state.simState ?: RamsBouncerLogic.initialSimFlowState(
        subscriptionId = -1,
        isPukLocked = false,
    )
    var simFlow by remember(baseSim.subscriptionId, baseSim.isPukLocked) {
        mutableStateOf(baseSim)
    }
    val idleTracker = rememberIdleTracker(bridge::elapsedRealtimeMs)

    // Keep metadata (carrierName, isLockedEsim, activeModemCount) synced without clobbering PUK progress.
    LaunchedEffect(baseSim.carrierName, baseSim.isLockedEsim, baseSim.activeModemCount) {
        simFlow = simFlow.copy(
            carrierName = baseSim.carrierName,
            isLockedEsim = baseSim.isLockedEsim,
            activeModemCount = baseSim.activeModemCount,
        )
    }

    fun clearDigits() {
        RamsBouncerLogic.zeroizeDigits(digits)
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

    RamsBouncerIdleEffect(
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
            RamsBouncerLogic.MAX_SIM_PUK_LENGTH
        } else {
            RamsBouncerLogic.MAX_SIM_PIN_LENGTH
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
        val step = RamsBouncerLogic.advanceSimFlow(simFlow, entry)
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
                    val updated = RamsBouncerLogic.applySimVerificationResult(simFlow, result)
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
                    val updated = RamsBouncerLogic.applySimVerificationResult(simFlow, result)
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

    val canSubmit = RamsBouncerLogic.canSubmitSimInput(
        stage = simFlow.stage,
        digitCount = digits.size,
        isVerifying = simFlow.isVerifying,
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
                    submit()
                    true
                }
                else -> false
            }
        },
        modifier = modifier,
    ) {
        RamsSimBouncerContent(
            simFlow = simFlow,
            enteredDigitsCount = digits.size,
            displayMessage = displayMessage,
            canSubmit = canSubmit,
            canDismissToLock = state.canDismissToLock,
            actionButton = state.actionButton,
            onBack = {
                RamsBouncerLogic.zeroizeDigits(digits)
                bridge.onResetSimPukInput()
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
                        val maxDigits = if (simFlow.stage == SimLockStage.PukCode) {
                            RamsBouncerLogic.MAX_SIM_PUK_LENGTH
                        } else {
                            RamsBouncerLogic.MAX_SIM_PIN_LENGTH
                        }
                        if (digits.size < maxDigits) {
                            digits.add(digit)
                            if (simFlow.errorMessage != null) {
                                simFlow = simFlow.copy(errorMessage = null)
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

/** Pure slot-map body of the SIM PIN / PUK bouncer for production and host RNG tests. */
@Composable
fun ColumnScope.RamsSimBouncerContent(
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
    val (footerLabel, footerArrow) = RamsBouncerLogic.simFooterActionLabel(simFlow.stage)
    val contextLabel = RamsBouncerLogic.simContextLabel(simFlow)

    Header(
        title = RamsBouncerLogic.simHeaderTitle(simFlow.stage),
        back = if (canDismissToLock) "Lock" else null,
        close = false,
        onBack = onBack,
    )
    if (contextLabel != null) {
        Spacer(Modifier.height(12.dp))
        Label(
            text = contextLabel,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { testTag = RamsBouncerTags.SIM_CONTEXT_LABEL },
            size = 14.sp,
            color = Rams.QuietInk,
            align = TextAlign.Center,
        )
        Spacer(Modifier.height(116.dp))
    } else {
        Spacer(Modifier.height(150.dp))
    }
    RamsPinDots(count = enteredDigitsCount)
    Spacer(Modifier.height(20.dp))
    RamsBouncerMessage(message = displayMessage)
    Spacer(Modifier.weight(1f))
    if (simFlow.isLockedEsim) {
        PairRow(
            left = {
                HairlineButton(
                    text = "Disable eSIM",
                    onClick = onDisableEsim,
                    modifier = Modifier
                        .width(Grid.Button)
                        .semantics { testTag = RamsBouncerTags.DISABLE_ESIM_BUTTON },
                    enabled = isInputEnabled,
                )
            },
            right = { Spacer(Modifier.width(Grid.Button)) },
        )
        Spacer(Modifier.height(8.dp))
    }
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
        rightLabel = footerLabel,
        rightArrow = footerArrow,
        canSubmit = canSubmit,
        onSubmit = onSubmit,
    )
}
