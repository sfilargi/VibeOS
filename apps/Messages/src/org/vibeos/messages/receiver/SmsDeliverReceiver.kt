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
 * ROLE_SMS required component #1: receives `android.provider.Telephony.SMS_DELIVER` broadcasts
 * guarded by `android.permission.BROADCAST_SMS`, reassembles multi-part PDUs per sender on a
 * background executor via `goAsync()`, writes them to `Telephony.Sms.Inbox` with local receipt
 * `DATE`, carrier `DATE_SENT`, and DSDA `SUBSCRIPTION_ID`, and posts a Ledger notification.
 */
class SmsDeliverReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val smsMessages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (smsMessages.isNullOrEmpty()) return

        val receivedAtMillis = System.currentTimeMillis()
        val subscriptionId = intent.getIntExtra(
            SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
            intent.getIntExtra("subscription", SubscriptionManager.INVALID_SUBSCRIPTION_ID),
        )

        // Concatenate multi-part SMS segments from the same originating address.
        val groupedBodies = LinkedHashMap<String, StringBuilder>()
        val smscTimestamps = HashMap<String, Long>()
        for (part in smsMessages) {
            val address = part.displayOriginatingAddress ?: part.originatingAddress ?: continue
            val body = part.displayMessageBody ?: part.messageBody ?: ""
            groupedBodies.getOrPut(address) { StringBuilder() }.append(body)
            smscTimestamps.putIfAbsent(
                address,
                part.timestampMillis.takeIf { it > 0L } ?: receivedAtMillis,
            )
        }
        if (groupedBodies.isEmpty()) return

        val appContext = context.applicationContext
        val entries = groupedBodies.entries.map { (addr, sb) ->
            Triple(addr, sb.toString(), smscTimestamps[addr] ?: receivedAtMillis)
        }
        MessagesExecutors.runReceiverAsync(this) {
            val repo = MessagesRepository(appContext)
            for ((address, body, smscTs) in entries) {
                repo.onIncomingSms(
                    address = address,
                    body = body,
                    timestampMillis = smscTs,
                    receivedAtMillis = receivedAtMillis,
                    subscriptionId = subscriptionId,
                )
            }
        }
    }
}
