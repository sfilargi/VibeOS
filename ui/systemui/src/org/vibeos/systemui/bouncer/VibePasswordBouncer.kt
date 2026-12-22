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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTopExtraInsets
import kotlinx.coroutines.launch
import org.vibeos.design.Haptics
import org.vibeos.systemui.statusbar.VibeStatusLineInputs

/**
 * Production VibeOS v5 alphanumeric Password bouncer:
 *  - Pure black `#000000` surface, `#F4ECDB` cream outline field, `#F26B1F` orange caret/alerts.
 *  - Masked outlined password input automatically requesting focus with `KeyboardType.Password`.
 *  - Respects `WindowInsets.ime` so field, message, and actions stay clear above the keyboard.
 *  - Zeroizes password `CharArray` immediately in `finally` on submission and clears state on
 *    Back, 20-second inactivity timeout, or disposal.
 */
@Composable
fun VibePasswordBouncer(
    state: VibeBouncerState,
    bridge: VibeBouncerBridge,
    statusInputs: VibeStatusLineInputs = VibeStatusLineInputs(showTime = true),
    showStatusLine: Boolean = true,
    idleTimeoutMs: Long = VibeBouncerLogic.IDLE_TIMEOUT_MS,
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

    VibeBouncerIdleEffect(
        lastInteractionElapsedMs = idleTracker.lastInteractionElapsedMs,
        elapsedRealtimeMs = bridge::elapsedRealtimeMs,
        paused = isAuthenticating,
        timeoutMs = idleTimeoutMs,
        onTimeout = { dismissBack() },
    )

    fun submit() {
        idleTracker.recordInteraction()
        if (!VibeBouncerLogic.canSubmitPassword(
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
                VibeBouncerLogic.zeroizeChars(chars)
                isAuthenticating = false
                idleTracker.recordInteraction()
            }
        }
    }

    val displayMessage = VibeBouncerLogic.resolveDisplayMessage(
        method = BouncerAuthMethod.Password,
        lockoutEndElapsedMs = state.lockoutEndElapsedMs,
        nowElapsedMs = bridge.elapsedRealtimeMs(),
        failedAttempts = state.failedAttempts,
        showFailureMessage = feedback.showFailureMessage,
        upcomingWipe = state.upcomingWipe,
        transientError = feedback.transientError,
        strongAuthFlags = state.strongAuthFlags,
    )

    val canSubmit = VibeBouncerLogic.canSubmitPassword(
        length = password.length,
        minPasswordLength = state.minPasswordLength,
        isLockedOut = isLockedOut,
        isAuthenticating = isAuthenticating,
    )

    VibeBouncerFrame(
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
        VibePasswordBouncerContent(
            password = password,
            displayMessage = displayMessage,
            isInputEnabled = isInputEnabled,
            canSubmit = canSubmit,
            canDismissToLock = state.canDismissToLock,
            actionButton = state.actionButton,
            focusRequester = focusRequester,
            onBack = { dismissBack() },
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

/** Pure VibeOS v5 body of the Password bouncer for production and host RNG tests. */
@Composable
fun BoxScope.VibePasswordBouncerContent(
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
    val d = VibeTheme.dimens
    val colors = VibeTheme.colors
    val fieldShape = RoundedCornerShape(26.dp)

    Row(
        modifier = Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .windowInsetsPadding(vibeTopExtraInsets())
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
            text = VibeBouncerLogic.headerTitle(BouncerAuthMethod.Password),
            style = VibeTheme.type.titleMedium,
            maxLines = 1,
        )
    }

    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(top = 180.dp, start = d.pageMargin, end = d.pageMargin),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .alpha(if (isInputEnabled) 1f else VibeAlpha.Muted)
                .vibeOutline(fieldShape)
                .padding(horizontal = 20.dp + d.outline),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (password.isEmpty()) {
                VibeText(
                    text = "Password",
                    style = VibeTheme.type.label,
                    alpha = VibeAlpha.Placeholder,
                )
            }
            BasicTextField(
                value = password,
                onValueChange = onPasswordChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .semantics {
                        testTag = VibeBouncerTags.PASSWORD_FIELD
                        contentDescription = "Password"
                    },
                enabled = isInputEnabled,
                singleLine = true,
                textStyle = VibeTheme.type.label.copy(color = colors.content),
                cursorBrush = SolidColor(colors.accent),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            )
        }

        VibeBouncerMessage(message = displayMessage)

        Spacer(Modifier.height(4.dp))

        PillButton(
            text = "Unlock",
            onClick = if (canSubmit) onSubmit else null,
            filled = canSubmit,
            modifier = Modifier
                .alpha(if (canSubmit) 1f else VibeAlpha.Muted)
                .semantics { testTag = VibeBouncerTags.SUBMIT_BUTTON },
        )
    }

    VibeBouncerEmergencyTrack(
        actionButton = actionButton,
        onEmergencyCall = onEmergencyCall,
        onReturnToCall = onReturnToCall,
    )
}
