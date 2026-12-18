/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.os.Bundle

/**
 * Posts incoming SMS/MMS notifications using `Notification.MessagingStyle` with explicit
 * RamsOS Ledger extras (`LedgerContract`) so `RamsLedgerLib` classifies human messages into
 * "From people" and automated shortcodes / alphanumeric senders into "From machines" with
 * per-sender "Ledger entries" control.
 */
object MessagesNotifier {

    const val CHANNEL_ID = "rams_messages"
    const val CHANNEL_NAME = "Messages"

    // Exact keys matching org.vibeos.rams.ledger.LedgerContract (verified in host tests).
    const val EXTRA_LEDGER_AUTOMATED = "org.vibeos.rams.extra.AUTOMATED"
    const val EXTRA_LEDGER_SENDER_KEY = "org.vibeos.rams.extra.SENDER_KEY"
    const val EXTRA_LEDGER_KEPT_APP = "org.vibeos.rams.extra.KEPT_APP"
    const val EXTRA_LEDGER_KEPT_SUBTITLE = "org.vibeos.rams.extra.KEPT_SUBTITLE"

    const val EXTRA_THREAD_ID = "org.vibeos.messages.extra.THREAD_ID"
    const val EXTRA_ADDRESS = "org.vibeos.messages.extra.ADDRESS"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Incoming text and multimedia messages"
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun buildIncomingNotification(
        context: Context,
        threadId: Long,
        address: String,
        displayName: String,
        senderKind: SenderKind,
        body: String,
        timestampMillis: Long,
    ): Notification {
        ensureChannel(context)
        val isAutomated = (senderKind == SenderKind.Machine)
        val openIntent = Intent(context, MessagesActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(EXTRA_THREAD_ID, threadId)
            putExtra(EXTRA_ADDRESS, address)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationIdForThread(threadId),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val selfPerson = Person.Builder().setName("You").build()
        val senderPerson = Person.Builder()
            .setName(displayName)
            .setKey(address)
            .setBot(isAutomated)
            .build()

        val style = Notification.MessagingStyle(selfPerson)
            .addMessage(body, timestampMillis, senderPerson)

        val extras = Bundle().apply {
            putBoolean(EXTRA_LEDGER_AUTOMATED, isAutomated)
            putString(EXTRA_LEDGER_SENDER_KEY, MessagesFormatting.ledgerSenderKey(displayName))
            putString(EXTRA_LEDGER_KEPT_APP, "Messages")
            putString(
                EXTRA_LEDGER_KEPT_SUBTITLE,
                if (isAutomated) "Automated message" else address,
            )
        }

        return Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentTitle(displayName)
            .setContentText(body)
            .setWhen(timestampMillis)
            .setShowWhen(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setStyle(style)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .addExtras(extras)
            .build()
    }

    fun notifyIncomingMessage(
        context: Context,
        threadId: Long,
        address: String,
        displayName: String,
        senderKind: SenderKind,
        body: String,
        timestampMillis: Long,
    ) {
        if (!MessagesPrefs(context).shouldNotifyThread(threadId)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val notification = buildIncomingNotification(
            context = context,
            threadId = threadId,
            address = address,
            displayName = displayName,
            senderKind = senderKind,
            body = body,
            timestampMillis = timestampMillis,
        )
        runCatching {
            nm.notify(notificationIdForThread(threadId), notification)
        }
    }

    fun cancelThreadNotification(context: Context, threadId: Long) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(notificationIdForThread(threadId))
    }

    fun notificationIdForThread(threadId: Long): Int = (threadId and 0x7FFFFFFFL).toInt().coerceAtLeast(1)
}
