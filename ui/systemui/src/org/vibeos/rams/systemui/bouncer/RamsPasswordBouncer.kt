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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Haptics
import org.vibeos.rams.design.Header
import org.vibeos.rams.systemui.statusbar.RamsStatusLineInputs

/**
 * Production alphanumeric Password bouncer:
 *  - Identical `RamsStatusLine(showTime = true)`, `Header("Enter your password", back = "Lock")`,
 *    and `Footer` (`Emergency call` / `Return to call` green left, `Unlock ↑` right) as PIN.
 *  - Masked filled `Field` (`Rams.LightTone`, `48 dp`, `10 dp` corners, `PasswordVisualTransformation`)
 *    automatically requesting focus so Direct-Boot `RamsKeyboard` opens with clipboard & word
 *    suggestions suppressed (`KeyboardType.Password`).
 *  - Respects `WindowInsets.ime` so field, error message, and footer stay clear above the tray.
 *  - Zeroizes password `CharArray` immediately on submission and clears state on Back, 20-second
 *    inactivity timeout, or disposal.
 */
@Composable
fun RamsPasswordBouncer(
    state: RamsBouncerState,
    bridge: RamsBouncerBridge,
    statusInputs: RamsStatusLineInputs = RamsStatusLineInputs(showTime = true),
    showStatusLine: Boolean = true,
    idleTimeoutMs: Long = RamsBouncerLogic.IDLE_TIMEOUT_MS,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    var password by remember { mutableStateOf("") }
    var isAuthenticating by remember { mutableStateOf(false) }
    val feedback = rememberTransientFeedback()
    val idleTracker = rememberIdleTracker(bridge::elapsedRealtimeMs)

    val lockoutSeconds = rememberLockoutRemainingSeconds(
        lockoutEndElapsedMs = state.lockoutEndElapsedMs,
        elapsedRealtimeMs = bridge::elapsedRealtimeMs,
    )
    val isLockedOut = lockoutSeconds > 0
    val isInputEnabled = !isLockedOut && !isAuthenticating

    DisposableEffect(Unit) {
        onDispose { password = "" }
    }

    LaunchedEffect(isInputEnabled) {
        if (isInputEnabled) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    fun dismissBack() {
        password = ""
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
        onTimeout = { dismissBack() },
    )

    fun submit() {
        idleTracker.recordInteraction()
        if (!RamsBouncerLogic.canSubmitPassword(
                length = password.length,
                minPasswordLength = state.minPasswordLength,
                isLockedOut = isLockedOut,
                isAuthenticating = isAuthenticating,
            )
        ) {
            return
        }
        val chars = password.toCharArray()
        password = ""
        isAuthenticating = true
        scope.launch {
            try {
                val outcome = bridge.authenticatePassword(chars)
                when (outcome) {
                    BouncerAuthOutcome.Succeeded -> {
                        feedback.clear()
                        view.performHapticFeedback(Haptics.confirm)
                    }

                    BouncerAuthOutcome.Failed -> {
                        feedback.transientError = null
                        feedback.showFailureMessage = true
                        view.performHapticFeedback(Haptics.reject)
                    }

                    BouncerAuthOutcome.Skipped -> Unit
                }
            } finally {
                RamsBouncerLogic.zeroizeChars(chars)
                isAuthenticating = false
                idleTracker.recordInteraction()
            }
        }
    }

    val displayMessage = RamsBouncerLogic.resolveDisplayMessage(
        method = BouncerAuthMethod.Password,
        lockoutEndElapsedMs = state.lockoutEndElapsedMs,
        nowElapsedMs = bridge.elapsedRealtimeMs(),
        failedAttempts = state.failedAttempts,
        showFailureMessage = feedback.showFailureMessage,
        upcomingWipe = state.upcomingWipe,
        transientError = feedback.transientError,
        strongAuthFlags = state.strongAuthFlags,
    )

    val canSubmit = RamsBouncerLogic.canSubmitPassword(
        length = password.length,
        minPasswordLength = state.minPasswordLength,
        isLockedOut = isLockedOut,
        isAuthenticating = isAuthenticating,
    )

    RamsBouncerFrame(
        statusInputs = statusInputs,
        showStatusLine = showStatusLine,
        applyImePadding = true,
        onReturnToCall = bridge::onReturnToCall,
        onHardwareKey = { type, keyCode ->
            when {
                keyCode == KeyEvent.KEYCODE_BACK -> {
                    if (type == KeyEventType.KeyUp) dismissBack()
                    true
                }
                type == KeyEventType.KeyDown &&
                    (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) -> {
                    submit()
                    true
                }
                else -> false
            }
        },
        modifier = modifier,
    ) {
        RamsPasswordBouncerContent(
            password = password,
            displayMessage = displayMessage,
            isInputEnabled = isInputEnabled,
            canSubmit = canSubmit,
            canDismissToLock = state.canDismissToLock,
            actionButton = state.actionButton,
            focusRequester = focusRequester,
            onBack = {
                password = ""
                feedback.clear()
                if (state.canDismissToLock) {
                    bridge.onDismissToLock()
                }
            },
            onPasswordChange = { updated ->
                idleTracker.recordInteraction()
                bridge.onUserInteraction()
                if (isInputEnabled) {
                    password = updated
                    feedback.transientError = null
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
                if (isInputEnabled) {
                    submit()
                }
            },
        )
    }
}

/** Pure slot-map body of the Password bouncer for production and host RNG tests. */
@Composable
fun ColumnScope.RamsPasswordBouncerContent(
    password: String,
    displayMessage: BouncerDisplayMessage?,
    isInputEnabled: Boolean,
    canSubmit: Boolean,
    canDismissToLock: Boolean = true,
    actionButton: BouncerActionButtonState = BouncerActionButtonState.EmergencyCall,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onBack: () -> Unit,
    onPasswordChange: (String) -> Unit,
    onEmergencyCall: () -> Unit,
    onReturnToCall: () -> Unit,
    onSubmit: () -> Unit,
) {
    Header(
        title = RamsBouncerLogic.headerTitle(BouncerAuthMethod.Password),
        back = if (canDismissToLock) "Lock" else null,
        close = false,
        onBack = onBack,
    )
    Spacer(Modifier.height(64.dp))
    Field(
        value = password,
        onValueChange = onPasswordChange,
        placeholder = "Password",
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .semantics { testTag = RamsBouncerTags.PASSWORD_FIELD },
        singleLine = true,
        enabled = isInputEnabled,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        contentDescription = "Password",
    )
    Spacer(Modifier.height(20.dp))
    RamsBouncerMessage(message = displayMessage)
    Spacer(Modifier.weight(1f))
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
