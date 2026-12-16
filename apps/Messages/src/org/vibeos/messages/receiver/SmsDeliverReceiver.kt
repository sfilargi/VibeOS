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
 * ROLE_SMS required component #1: receives `android.provider.Telephony.SMS_DELIVER` broadcasts
 * guarded by `android.permission.BROADCAST_SMS`, reassembles multi-part PDUs per sender, writes
 * them to `Telephony.Sms.Inbox`, and posts a Ledger-classified `MessagingStyle` notification.
 */
class SmsDeliverReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val smsMessages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (smsMessages.isNullOrEmpty()) return

        // Concatenate multi-part SMS segments from the same originating address.
        val groupedBodies = LinkedHashMap<String, StringBuilder>()
        val timestamps = HashMap<String, Long>()
        for (part in smsMessages) {
            val address = part.displayOriginatingAddress ?: part.originatingAddress ?: continue
            val body = part.displayMessageBody ?: part.messageBody ?: ""
            groupedBodies.getOrPut(address) { StringBuilder() }.append(body)
            timestamps.putIfAbsent(address, part.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis())
        }

        val repo = MessagesRepository(context.applicationContext)
        for ((address, sb) in groupedBodies) {
            repo.onIncomingSms(
                address = address,
                body = sb.toString(),
                timestampMillis = timestamps[address] ?: System.currentTimeMillis(),
            )
        }
    }
}
