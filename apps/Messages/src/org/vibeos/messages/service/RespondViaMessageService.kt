/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import org.vibeos.messages.MessagesExecutors
import org.vibeos.messages.MessagesFormatting
import org.vibeos.messages.MessagesRepository

/**
 * ROLE_SMS required component #3: handles `android.intent.action.RESPOND_VIA_MESSAGE` from
 * Telecom / InCallService so the user can reject an incoming call with a quick SMS.
 * Offloads all ContentProvider/SmsManager I/O to [MessagesExecutors.io].
 */
class RespondViaMessageService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != TelephonyManager.ACTION_RESPOND_VIA_MESSAGE) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val body = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val parsed = MessagesFormatting.parseSmsUri(intent.dataString, body)
        if (body.isEmpty() || parsed.recipients.isEmpty()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val subscriptionId = intent.getIntExtra(
            SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
            intent.getIntExtra("subscription", SubscriptionManager.INVALID_SUBSCRIPTION_ID),
        )
        val appContext = applicationContext
        val recipients = parsed.recipients
        MessagesExecutors.io.execute {
            try {
                val repo = MessagesRepository(appContext)
                for (recipient in recipients) {
                    repo.sendTextMessage(recipient, body, subscriptionId)
                }
            } finally {
                stopSelf(startId)
            }
        }
        return START_REDELIVER_INTENT
    }
}
