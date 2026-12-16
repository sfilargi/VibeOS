/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.telephony.TelephonyManager
import org.vibeos.messages.MessagesFormatting
import org.vibeos.messages.MessagesRepository

/**
 * ROLE_SMS required component #3: handles `android.intent.action.RESPOND_VIA_MESSAGE` from
 * Telecom / InCallService so the user can reject an incoming call with a quick SMS.
 */
class RespondViaMessageService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == TelephonyManager.ACTION_RESPOND_VIA_MESSAGE) {
            val body = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            val parsed = MessagesFormatting.parseSmsUri(intent.dataString, body)
            if (body.isNotEmpty() && parsed.recipients.isNotEmpty()) {
                val repo = MessagesRepository(applicationContext)
                for (recipient in parsed.recipients) {
                    repo.sendTextMessage(recipient, body)
                }
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
