/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.bouncer

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.launch
import org.vibeos.rams.design.Haptics
import org.vibeos.rams.systemui.statusbar.RamsStatusLineInputs

private sealed interface SimPinKey {
    data class Digit(val digit: String) : SimPinKey
    data object Reset : SimPinKey
    data object Delete : SimPinKey
}

private val SimPinKeys: List<SimPinKey> =
    (1..9).map { SimPinKey.Digit(it.toString()) } +
        listOf(SimPinKey.Reset, SimPinKey.Digit("0"), SimPinKey.Delete)

/**
 * Production VibeOS v5 SIM PIN and 3-step SIM PUK bouncer wired to `SimBouncerInteractor`:
 *  - Identical VibeOS v5 circular keypad and emergency groove geometry as [RamsPinBouncer].
 *  - Headers follow the active stage: `"Enter SIM PIN"`, `"Enter SIM PUK"`, `"New SIM PIN"`,
 *    `"Confirm SIM PIN"`.
 *  - Supports GSM 02.17 length validation (4–8 digits for SIM PIN; >= 8 digits for SIM PUK),
 *    3-step PUK entry with mismatch recovery, `supplyIccLockPin` / `supplyIccLockPuk`,
 *    `KeyguardUpdateMonitor.reportSimUnlocked(subId)` via [bridge], and optional `Disable eSIM`.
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
        simFlow = RamsBouncerLogic.syncSimFlowMetadata(simFlow, baseSim)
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

    fun resetAll() {
        idleTracker.recordInteraction()
        bridge.onUserInteraction()
        if (!isInputEnabled || digits.isEmpty()) return
        clearDigits()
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
            onBack = { dismissBack() },
            onDigit = { label ->
                val digit = label.singleOrNull()?.digitToIntOrNull()
                if (digit != null && !simFlow.isVerifying) {
                    appendDigit(digit)
                }
            },
            onReset = {
                if (!simFlow.isVerifying) {
                    resetAll()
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

/** Pure VibeOS v5 body of the SIM PIN / PUK bouncer for production and host RNG tests. */
@Composable
fun BoxScope.RamsSimBouncerContent(
    simFlow: SimFlowState,
    enteredDigitsCount: Int,
    displayMessage: BouncerDisplayMessage?,
    canSubmit: Boolean,
    canDismissToLock: Boolean = true,
    actionButton: BouncerActionButtonState = BouncerActionButtonState.EmergencyCall,
    onBack: () -> Unit,
    onDigit: (String) -> Unit,
    onReset: () -> Unit = {},
    onErase: () -> Unit,
    onDisableEsim: () -> Unit = {},
    onEmergencyCall: () -> Unit,
    onReturnToCall: () -> Unit,
    onSubmit: () -> Unit,
) {
    val d = VibeTheme.dimens
    val isInputEnabled = !simFlow.isVerifying
    val (footerLabel, _) = RamsBouncerLogic.simFooterActionLabel(simFlow.stage)
    val contextLabel = RamsBouncerLogic.simContextLabel(simFlow)

    Row(
        modifier = Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .padding(top = d.headerTop, start = d.pageMargin, end = d.pageMargin),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canDismissToLock) {
            CircleIconButton(
                icon = VibeIcons.ArrowLeft,
                contentDescription = "Back",
                onClick = onBack,
                iconSize = 22.dp,
            )
        }
        VibeText(
            text = RamsBouncerLogic.simHeaderTitle(simFlow.stage),
            style = VibeTheme.type.titleMedium,
            maxLines = 1,
        )
    }

    if (contextLabel != null) {
        VibeText(
            text = contextLabel,
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(top = 128.dp, start = d.pageMargin, end = d.pageMargin)
                .semantics { testTag = RamsBouncerTags.SIM_CONTEXT_LABEL },
        )
    }

    RamsBouncerMessage(
        message = displayMessage,
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(top = 186.dp),
    )

    RamsPinDots(
        count = enteredDigitsCount,
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(top = 240.dp),
    )

    Row(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 272.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (simFlow.isLockedEsim) {
            PillButton(
                text = "Disable eSIM",
                onClick = if (isInputEnabled) onDisableEsim else null,
                height = 40.dp,
                modifier = Modifier.semantics { testTag = RamsBouncerTags.DISABLE_ESIM_BUTTON },
            )
        }
        if (canSubmit) {
            PillButton(
                text = footerLabel,
                onClick = onSubmit,
                filled = true,
                height = 40.dp,
                modifier = Modifier.semantics { testTag = RamsBouncerTags.SUBMIT_BUTTON },
            )
        }
    }

    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 328.dp)
            .width(280.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        SimPinKeys.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                row.forEach { key ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        when (key) {
                            is SimPinKey.Digit -> VibePinKeyButton(
                                label = key.digit,
                                enabled = isInputEnabled,
                                onClick = { onDigit(key.digit) },
                            ) {
                                VibeText(key.digit, VibePinKeyDigitStyle)
                            }

                            SimPinKey.Reset -> VibePinKeyButton(
                                label = "Reset",
                                enabled = isInputEnabled,
                                onClick = onReset,
                            ) {
                                VibeIcon(VibeIcons.RotateCcw, 24.dp)
                            }

                            SimPinKey.Delete -> VibePinKeyButton(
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

    VibeBouncerEmergencyTrack(
        actionButton = actionButton,
        onEmergencyCall = onEmergencyCall,
        onReturnToCall = onReturnToCall,
    )
}
