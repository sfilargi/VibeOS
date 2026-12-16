/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone.incall

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Internal non-exported receiver handling `Notification.CallStyle` PendingIntent actions
 * (`Answer`, `Decline`, `End call`) by forwarding them to [CallStateRepository].
 */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repo = CallStateRepository.instance
        when (intent.action) {
            CallNotificationHelper.ACTION_ANSWER -> repo.answer()
            CallNotificationHelper.ACTION_DECLINE -> repo.decline()
            CallNotificationHelper.ACTION_ANSWER_WAITING -> repo.answerWaitingCall()
            CallNotificationHelper.ACTION_DECLINE_WAITING -> repo.declineWaitingCall()
            CallNotificationHelper.ACTION_END_CALL -> repo.endCall()
        }
    }
}
