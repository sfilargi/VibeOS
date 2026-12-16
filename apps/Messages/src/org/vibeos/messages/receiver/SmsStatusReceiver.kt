/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages.receiver

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.vibeos.messages.MessagesRepository

/**
 * Internal receiver handling carrier sent/delivery callbacks for SMS and MMS.
 */
class SmsStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val repo = MessagesRepository(context.applicationContext)
        when (action) {
            ACTION_SMS_SENT -> {
                val smsId = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L)
                if (smsId > 0L) {
                    repo.recordSmsSentResult(smsId, success = (resultCode == Activity.RESULT_OK))
                }
            }
            ACTION_SMS_DELIVERED -> {
                val smsId = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L)
                if (smsId > 0L && resultCode == Activity.RESULT_OK) {
                    repo.recordSmsDelivered(smsId)
                }
            }
            ACTION_MMS_SENT -> {
                val mmsId = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L)
                val pduFile = intent.getStringExtra(EXTRA_PDU_FILE)
                if (mmsId > 0L) {
                    repo.recordMmsSentResult(mmsId, success = (resultCode == Activity.RESULT_OK), pduFileName = pduFile)
                }
            }
            ACTION_MMS_DOWNLOADED -> {
                val pduFile = intent.getStringExtra(EXTRA_PDU_FILE) ?: return
                val fallbackSender = intent.getStringExtra(EXTRA_SENDER_ADDRESS)
                if (resultCode == Activity.RESULT_OK) {
                    repo.onMmsDownloaded(pduFile, fallbackSender)
                }
            }
        }
    }

    companion object {
        const val ACTION_SMS_SENT = "org.vibeos.messages.ACTION_SMS_SENT"
        const val ACTION_SMS_DELIVERED = "org.vibeos.messages.ACTION_SMS_DELIVERED"
        const val ACTION_MMS_SENT = "org.vibeos.messages.ACTION_MMS_SENT"
        const val ACTION_MMS_DOWNLOADED = "org.vibeos.messages.ACTION_MMS_DOWNLOADED"

        const val EXTRA_MESSAGE_ID = "message_id"
        const val EXTRA_THREAD_ID = "thread_id"
        const val EXTRA_PDU_FILE = "pdu_file"
        const val EXTRA_CONTENT_LOCATION = "content_location"
        const val EXTRA_SENDER_ADDRESS = "sender_address"
    }
}
