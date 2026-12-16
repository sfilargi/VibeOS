/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SubscriptionManager
import org.vibeos.messages.MessagesExecutors
import org.vibeos.messages.MessagesRepository

/**
 * ROLE_SMS required component #2: receives `android.provider.Telephony.WAP_PUSH_DELIVER`
 * (`application/vnd.wap.mms-message`) guarded by `android.permission.BROADCAST_WAP_PUSH`,
 * decodes `M-Notification.ind` off the main thread via `goAsync()`, and delegates download
 * to AOSP `MmsService` (preserving DSDA `SUBSCRIPTION_ID`).
 */
class MmsWapPushReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        val pdu = intent.getByteArrayExtra("data") ?: return
        val subscriptionId = intent.getIntExtra(
            SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
            intent.getIntExtra("subscription", SubscriptionManager.INVALID_SUBSCRIPTION_ID),
        )
        val appContext = context.applicationContext
        MessagesExecutors.runReceiverAsync(this) {
            MessagesRepository(appContext).onIncomingMmsWapPush(pdu, subscriptionId)
        }
    }
}
