/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone.incall

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibeos.ui.theme.VibeTheme
import org.vibeos.phone.AndroidPhoneSettingsStore
import org.vibeos.phone.PhoneActivity

/**
 * Full-screen incoming and active call activity (`showWhenLocked`, `turnScreenOn`,
 * `directBootAware`).
 *
 * Observes [CallStateRepository.instance] and finishes automatically when no call remains, or
 * immediately when Back closes an active call screen (leaving the call running in the
 * background via `VibeInCallService`'s ongoing `CallStyle` notification).
 */
class InCallActivity : ComponentActivity() {
    private val repository: CallStateRepository = CallStateRepository.instance

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val initialOpenKeypad = intent?.getBooleanExtra(EXTRA_OPEN_KEYPAD, false) == true

        setContent {
            val call by repository.callState.collectAsStateWithLifecycle()
            val openKeypadRequests by repository.openKeypadRequests.collectAsStateWithLifecycle()
            val quickResponses = remember { AndroidPhoneSettingsStore(this).loadQuickResponses() }

            LaunchedEffect(call?.phase, call?.waitingCall?.callId) {
                val active = call
                if (active == null || active.phase == ActiveCallPhase.DISCONNECTED) {
                    finish()
                } else {
                    updateKeepScreenOn(active.isIncoming || active.waitingCall != null)
                }
            }

            val currentCall = call
            if (currentCall != null && currentCall.phase != ActiveCallPhase.DISCONNECTED) {
                VibeTheme {
                    InCallScreenHost(
                        call = currentCall,
                        initialShowKeypad = initialOpenKeypad,
                        openKeypadRequests = openKeypadRequests,
                        onKeypadRequestConsumed = { repository.consumeOpenKeypadRequests() },
                        quickResponses = quickResponses,
                        onSilence = { repository.silenceRinger() },
                        onDecline = { repository.decline() },
                        onAnswer = { repository.answer() },
                        onRejectWithMessage = { msg -> repository.rejectWithMessage(msg) },
                        onAnswerWaiting = { repository.answerWaitingCall() },
                        onDeclineWaiting = { repository.declineWaitingCall() },
                        onSwapCalls = { repository.swapCalls() },
                        onEndHeldCall = { repository.endHeldCall() },
                        onToggleMute = { muted -> repository.setMuted(muted) },
                        onToggleSpeaker = { speaker -> repository.setSpeaker(speaker) },
                        onAddCall = {
                            val dialIntent = Intent(this, PhoneActivity::class.java).apply {
                                action = Intent.ACTION_DIAL
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { startActivity(dialIntent) }
                        },
                        onDtmfDigit = { digit -> repository.sendDtmfTone(digit) },
                        onEndCall = { repository.endCall() },
                        onCloseScreen = { finish() },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        repository.setInCallActivityVisible(true)
        val current = repository.callState.value
        if (current == null || current.phase == ActiveCallPhase.DISCONNECTED) {
            finish()
        }
    }

    override fun onStop() {
        repository.setInCallActivityVisible(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_KEYPAD, false)) {
            repository.requestOpenKeypad()
        }
    }

    private fun updateKeepScreenOn(keepOn: Boolean) {
        if (keepOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    companion object {
        const val EXTRA_OPEN_KEYPAD = "org.vibeos.phone.incall.OPEN_KEYPAD"

        fun createIntent(context: Context, openKeypad: Boolean = false): Intent =
            Intent(context, InCallActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION
                if (openKeypad) {
                    putExtra(EXTRA_OPEN_KEYPAD, true)
                }
            }
    }
}
