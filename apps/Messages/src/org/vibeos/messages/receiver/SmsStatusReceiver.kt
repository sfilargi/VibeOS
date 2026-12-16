/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages.receiver

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SubscriptionManager
import org.vibeos.messages.MessagesExecutors
import org.vibeos.messages.MessagesRepository

/**
 * Internal receiver handling carrier sent/delivery/download callbacks for SMS and MMS
 * asynchronously via `goAsync()` and [MessagesExecutors.io].
 */
class SmsStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val ok = (resultCode == Activity.RESULT_OK)
        val appContext = context.applicationContext
        when (action) {
            ACTION_SMS_SENT -> {
                val smsId = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L)
                val partIndex = intent.getIntExtra(EXTRA_PART_INDEX, 0)
                val partCount = intent.getIntExtra(EXTRA_PART_COUNT, 1)
                if (smsId > 0L) {
                    MessagesExecutors.runReceiverAsync(this) {
                        MessagesRepository(appContext).recordSmsSentResult(
                            smsId = smsId,
                            success = ok,
                            partIndex = partIndex,
                            partCount = partCount,
                        )
                    }
                }
            }
            ACTION_SMS_DELIVERED -> {
                val smsId = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L)
                if (smsId > 0L && ok) {
                    MessagesExecutors.runReceiverAsync(this) {
                        MessagesRepository(appContext).recordSmsDelivered(smsId)
                    }
                }
            }
            ACTION_MMS_SENT -> {
                val mmsId = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L)
                val pduFile = intent.getStringExtra(EXTRA_PDU_FILE)
                if (mmsId > 0L) {
                    MessagesExecutors.runReceiverAsync(this) {
                        MessagesRepository(appContext).recordMmsSentResult(
                            mmsId = mmsId,
                            success = ok,
                            pduFileName = pduFile,
                        )
                    }
                }
            }
            ACTION_MMS_DOWNLOADED -> {
                val pduFile = intent.getStringExtra(EXTRA_PDU_FILE)
                val contentLocation = intent.getStringExtra(EXTRA_CONTENT_LOCATION)
                val fallbackSender = intent.getStringExtra(EXTRA_SENDER_ADDRESS)
                val downloadId = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)
                val subId = intent.getIntExtra(EXTRA_SUBSCRIPTION_ID, SubscriptionManager.INVALID_SUBSCRIPTION_ID)
                MessagesExecutors.runReceiverAsync(this) {
                    MessagesRepository(appContext).onMmsDownloadResult(
                        fileName = pduFile,
                        contentLocation = contentLocation,
                        fallbackSender = fallbackSender,
                        downloadId = downloadId,
                        subscriptionId = subId,
                        success = ok,
                    )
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
        const val EXTRA_PART_INDEX = "part_index"
        const val EXTRA_PART_COUNT = "part_count"
        const val EXTRA_PDU_FILE = "pdu_file"
        const val EXTRA_CONTENT_LOCATION = "content_location"
        const val EXTRA_SENDER_ADDRESS = "sender_address"
        const val EXTRA_DOWNLOAD_ID = "download_id"
        const val EXTRA_SUBSCRIPTION_ID = "subscription_id"
    }
}
