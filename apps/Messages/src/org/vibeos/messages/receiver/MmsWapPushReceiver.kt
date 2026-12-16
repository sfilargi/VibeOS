/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import org.vibeos.messages.MessagesRepository

/**
 * ROLE_SMS required component #2: receives `android.provider.Telephony.WAP_PUSH_DELIVER`
 * (`application/vnd.wap.mms-message`) guarded by `android.permission.BROADCAST_WAP_PUSH`,
 * decodes `M-Notification.ind`, and delegates download to AOSP `MmsService`.
 */
class MmsWapPushReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        val pdu = intent.getByteArrayExtra("data") ?: return
        val repo = MessagesRepository(context.applicationContext)
        repo.onIncomingMmsWapPush(pdu)
    }
}
