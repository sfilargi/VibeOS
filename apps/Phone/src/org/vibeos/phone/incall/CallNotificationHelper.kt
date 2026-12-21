/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone.incall

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import org.vibeos.phone.lib.R

/**
 * Builds Direct-Boot-safe `Notification.CallStyle` notifications for incoming and ongoing calls.
 *
 * - Incoming calls post on an `IMPORTANCE_HIGH` silent channel with `fullScreenIntent` pointing
 *   to [InCallActivity] so calls present full-screen over Lockscreen and other apps even when
 *   heads-up banners are disabled (`def_heads_up_enabled = 0`).
 * - Ongoing calls post via `startForeground(..., FOREGROUND_SERVICE_TYPE_PHONE_CALL)` with
 *   `Notification.CallStyle.forOngoingCall` and `setWhen(connectTimeMillis)`, which feeds
 *   SystemUI's `OngoingCallInteractor` to display green `"On a call  MM:SS"` in `VibeStatusLine`
 *   whenever `InCallActivity` is closed (`isAppVisible == false`), while `LedgerClassifier`
 *   suppresses `CallStyle` notifications from Ledger.
 */
object CallNotificationHelper {
    const val CALL_NOTIFICATION_ID = 4701
    const val WAITING_CALL_NOTIFICATION_ID = 4702
    const val CHANNEL_INCOMING_CALL = "vibe_phone_incoming_call"
    // Legacy r36 channel IDs migrated once (preserving user choices) and deleted.
    const val LEGACY_CHANNEL_INCOMING_CALL = "rams_phone_incoming_call"
    const val CHANNEL_ONGOING_CALL = "vibe_phone_ongoing_call"
    const val LEGACY_CHANNEL_ONGOING_CALL = "rams_phone_ongoing_call"

    const val ACTION_ANSWER = "org.vibeos.phone.incall.ACTION_ANSWER"
    const val ACTION_DECLINE = "org.vibeos.phone.incall.ACTION_DECLINE"
    const val ACTION_ANSWER_WAITING = "org.vibeos.phone.incall.ACTION_ANSWER_WAITING"
    const val ACTION_DECLINE_WAITING = "org.vibeos.phone.incall.ACTION_DECLINE_WAITING"
    const val ACTION_END_CALL = "org.vibeos.phone.incall.ACTION_END_CALL"

    private const val REQ_CONTENT = 100
    private const val REQ_FULL_SCREEN = 101
    private const val REQ_ANSWER = 102
    private const val REQ_DECLINE = 103
    private const val REQ_END_CALL = 104
    private const val REQ_WAITING_CONTENT = 105
    private const val REQ_WAITING_FULL_SCREEN = 106
    private const val REQ_ANSWER_WAITING = 107
    private const val REQ_DECLINE_WAITING = 108

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        org.vibeos.design.StorageMigrations.migrateNotificationChannel(
            nm = nm,
            oldId = LEGACY_CHANNEL_INCOMING_CALL,
            newId = CHANNEL_INCOMING_CALL,
            name = "Incoming calls",
            defaultImportance = NotificationManager.IMPORTANCE_HIGH,
        ) {
            description = "Full-screen presentation for incoming calls"
            // Telecom Ringer owns ringtone and vibration; channel stays silent to avoid double alerts.
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        org.vibeos.design.StorageMigrations.migrateNotificationChannel(
            nm = nm,
            oldId = LEGACY_CHANNEL_ONGOING_CALL,
            newId = CHANNEL_ONGOING_CALL,
            name = "Ongoing calls",
            defaultImportance = NotificationManager.IMPORTANCE_LOW,
        ) {
            description = "Active call status line bridge"
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
    }

    fun buildCallNotification(context: Context, state: ActiveCallUiState): Notification {
        ensureChannels(context)
        val person = Person.Builder()
            .setName(state.displayTitle.ifBlank { "Phone call" })
            .setImportant(true)
            .build()

        val contentIntent = PendingIntent.getActivity(
            context,
            REQ_CONTENT,
            InCallActivity.createIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return if (state.isIncoming) {
            val fullScreenIntent = PendingIntent.getActivity(
                context,
                REQ_FULL_SCREEN,
                InCallActivity.createIntent(context),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val declineIntent = buildActionPendingIntent(context, ACTION_DECLINE, REQ_DECLINE)
            val answerIntent = buildActionPendingIntent(context, ACTION_ANSWER, REQ_ANSWER)

            Notification.Builder(context, CHANNEL_INCOMING_CALL)
                .setSmallIcon(R.drawable.ic_phone_call)
                .setCategory(Notification.CATEGORY_CALL)
                .setOngoing(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(contentIntent)
                .setFullScreenIntent(fullScreenIntent, /* highPriority = */ true)
                .setStyle(Notification.CallStyle.forIncomingCall(person, declineIntent, answerIntent))
                .build()
        } else {
            val endCallIntent = buildActionPendingIntent(context, ACTION_END_CALL, REQ_END_CALL)
            val hasConnectTime = state.connectTimeMillis > 0L

            Notification.Builder(context, CHANNEL_ONGOING_CALL)
                .setSmallIcon(R.drawable.ic_phone_call)
                .setCategory(Notification.CATEGORY_CALL)
                .setOngoing(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(contentIntent)
                .setWhen(if (hasConnectTime) state.connectTimeMillis else 0L)
                .setShowWhen(hasConnectTime)
                .setUsesChronometer(hasConnectTime)
                .setStyle(Notification.CallStyle.forOngoingCall(person, endCallIntent))
                .build()
        }
    }

    fun buildWaitingCallNotification(
        context: Context,
        waiting: SecondaryCallUiState,
    ): Notification {
        ensureChannels(context)
        val person = Person.Builder()
            .setName(waiting.displayTitle.ifBlank { "Incoming call" })
            .setImportant(true)
            .build()

        val contentIntent = PendingIntent.getActivity(
            context,
            REQ_WAITING_CONTENT,
            InCallActivity.createIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val fullScreenIntent = PendingIntent.getActivity(
            context,
            REQ_WAITING_FULL_SCREEN,
            InCallActivity.createIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val declineIntent = buildActionPendingIntent(
            context,
            ACTION_DECLINE_WAITING,
            REQ_DECLINE_WAITING,
        )
        val answerIntent = buildActionPendingIntent(
            context,
            ACTION_ANSWER_WAITING,
            REQ_ANSWER_WAITING,
        )

        return Notification.Builder(context, CHANNEL_INCOMING_CALL)
            .setSmallIcon(R.drawable.ic_phone_call)
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(contentIntent)
            .setFullScreenIntent(fullScreenIntent, /* highPriority = */ true)
            .setStyle(Notification.CallStyle.forIncomingCall(person, declineIntent, answerIntent))
            .build()
    }

    fun cancelCallNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.cancel(CALL_NOTIFICATION_ID) }
    }

    fun cancelWaitingCallNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.cancel(WAITING_CALL_NOTIFICATION_ID) }
    }

    private fun buildActionPendingIntent(
        context: Context,
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, CallActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
