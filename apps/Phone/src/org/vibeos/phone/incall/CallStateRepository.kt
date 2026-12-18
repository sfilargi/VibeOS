/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone.incall

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Control bridge from the in-call UI / notification actions back to the bound
 * [RamsInCallService] (or a test fake in host/Robolectric tests).
 */
interface CallControlDelegate {
    fun answer()
    fun decline()
    fun rejectWithMessage(message: String) = decline()
    fun answerWaitingCall() = answer()
    fun declineWaitingCall() = decline()
    fun swapCalls() = Unit
    fun endHeldCall() = Unit
    fun endCall()
    fun silenceRinger()
    fun setCallMuted(muted: Boolean)
    fun setSpeaker(enabled: Boolean)
    fun sendDtmfTone(digit: Char)
}

/**
 * Shared in-process state repository between [RamsInCallService], [InCallActivity],
 * and [CallActionReceiver].
 *
 * Holds no static Android Context references, keeping all state immutable and safe across
 * Direct Boot (BFU), activity recreation, and host tests.
 */
class CallStateRepository {
    private val _callState = MutableStateFlow<ActiveCallUiState?>(null)
    val callState: StateFlow<ActiveCallUiState?> = _callState.asStateFlow()

    private val _inCallActivityVisible = MutableStateFlow(false)
    val inCallActivityVisible: StateFlow<Boolean> = _inCallActivityVisible.asStateFlow()

    private val _openKeypadRequests = MutableStateFlow(0)
    val openKeypadRequests: StateFlow<Int> = _openKeypadRequests.asStateFlow()

    @Volatile
    private var delegate: CallControlDelegate? = null

    @Volatile
    private var visibilityListener: ((Boolean) -> Unit)? = null

    fun attachDelegate(
        controlDelegate: CallControlDelegate?,
        onActivityVisibilityChanged: ((Boolean) -> Unit)? = null,
    ) {
        delegate = controlDelegate
        visibilityListener = onActivityVisibilityChanged
        onActivityVisibilityChanged?.invoke(_inCallActivityVisible.value)
    }

    fun detachDelegate(controlDelegate: CallControlDelegate) {
        if (delegate === controlDelegate) {
            delegate = null
            visibilityListener = null
        }
    }

    fun updateCallState(state: ActiveCallUiState?) {
        _callState.value = state
        if (state == null || state.phase == ActiveCallPhase.DISCONNECTED) {
            _openKeypadRequests.value = 0
        }
    }

    fun transformCallState(transform: (ActiveCallUiState) -> ActiveCallUiState) {
        _callState.update { current -> current?.let(transform) }
    }

    fun setInCallActivityVisible(visible: Boolean) {
        if (_inCallActivityVisible.value != visible) {
            _inCallActivityVisible.value = visible
        }
        visibilityListener?.invoke(visible)
    }

    fun requestOpenKeypad() {
        _openKeypadRequests.update { it + 1 }
    }

    fun consumeOpenKeypadRequests() {
        _openKeypadRequests.value = 0
    }

    fun answer() {
        delegate?.answer()
    }

    fun decline() {
        delegate?.decline()
    }

    fun rejectWithMessage(message: String) {
        delegate?.rejectWithMessage(message)
    }

    fun answerWaitingCall() {
        delegate?.answerWaitingCall()
    }

    fun declineWaitingCall() {
        delegate?.declineWaitingCall()
    }

    fun swapCalls() {
        delegate?.swapCalls()
    }

    fun endHeldCall() {
        delegate?.endHeldCall()
    }

    fun endCall() {
        delegate?.endCall()
    }

    fun silenceRinger() {
        delegate?.silenceRinger()
        _callState.update { current ->
            if (current != null && current.isIncoming) {
                current.copy(ringerSilenced = true)
            } else {
                current
            }
        }
    }

    fun setMuted(muted: Boolean) {
        delegate?.setCallMuted(muted)
    }

    fun setSpeaker(enabled: Boolean) {
        delegate?.setSpeaker(enabled)
    }

    fun sendDtmfTone(digit: Char) {
        if (!InCallFormatting.isValidDtmfChar(digit)) return
        delegate?.sendDtmfTone(digit)
        _callState.update { current ->
            if (current != null && current.isOngoing) {
                current.copy(dtmfTones = current.dtmfTones + digit)
            } else {
                current
            }
        }
    }

    /** Resets all state (primarily for tests). */
    fun reset() {
        delegate = null
        visibilityListener = null
        _callState.value = null
        _inCallActivityVisible.value = false
        _openKeypadRequests.value = 0
    }

    companion object {
        val instance: CallStateRepository = CallStateRepository()
    }
}
