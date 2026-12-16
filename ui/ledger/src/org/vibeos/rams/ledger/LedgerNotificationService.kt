/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Privileged, Direct-Boot-aware [NotificationListenerService] hosted inside `RamsLauncher`
 * (`org.vibeos.launcher`) and pre-granted via `config_defaultListenerAccessPackages`.
 *
 * Collects incoming notifications into [LedgerRepository]:
 *  - Before FBE unlock (Direct Boot): tracks only RAM `(peopleCount, machineCount)` without
 *    touching CE SQLite or exposing private sender/body strings.
 *  - After FBE unlock (`ACTION_USER_UNLOCKED`): transitions to CE SQLite persistence and keeps
 *    every entry until the person taps `Done` or `All done`.
 */
class LedgerNotificationService : NotificationListenerService() {

    private var unlockReceiverRegistered = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_UNLOCKED) {
                val repo = LedgerRepository.getInstance(applicationContext)
                repo.onUserUnlocked()
                syncCurrentActiveNotifications(repo)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter(Intent.ACTION_USER_UNLOCKED)
        registerReceiver(unlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        unlockReceiverRegistered = true
    }

    override fun onDestroy() {
        if (unlockReceiverRegistered) {
            runCatching { unregisterReceiver(unlockReceiver) }
            unlockReceiverRegistered = false
        }
        LedgerRepository.getInstance(applicationContext).attachCancelCallback(null)
        super.onDestroy()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val repo = LedgerRepository.getInstance(applicationContext)
        repo.attachCancelCallback { key ->
            runCatching { cancelNotification(key) }
                .onFailure { Log.w(TAG, "cancelNotification failed for $key", it) }
        }
        if (LedgerRepository.isContextUserUnlocked(applicationContext)) {
            repo.onUserUnlocked()
        }
        syncCurrentActiveNotifications(repo)
    }

    override fun onListenerDisconnected() {
        LedgerRepository.getInstance(applicationContext).attachCancelCallback(null)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val repo = LedgerRepository.getInstance(applicationContext)
        if (!repo.engine.isUnlocked && LedgerRepository.isContextUserUnlocked(applicationContext)) {
            repo.onUserUnlocked()
        }
        val signal = extractSignal(this, sbn)
        repo.onNotificationPosted(signal, sbn.notification?.contentIntent)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        LedgerRepository.getInstance(applicationContext).onNotificationRemoved(sbn.key)
    }

    private fun syncCurrentActiveNotifications(repo: LedgerRepository) {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val signals = ArrayList<NotificationSignal>(active.size)
        val intents = HashMap<String, PendingIntent?>(active.size)
        for (sbn in active) {
            signals.add(extractSignal(this, sbn))
            intents[sbn.key] = sbn.notification?.contentIntent
        }
        repo.syncActiveNotifications(signals, intents)
    }

    companion object {
        private const val TAG = "LedgerNotificationSvc"

        private val TEMPLATE_MESSAGING = Notification.MessagingStyle::class.java.name
        private val TEMPLATE_MEDIA = Notification.MediaStyle::class.java.name
        private val TEMPLATE_CALL = Notification.CallStyle::class.java.name

        /**
         * Converts an Android [StatusBarNotification] into a pure-JVM [NotificationSignal].
         */
        fun extractSignal(context: Context, sbn: StatusBarNotification): NotificationSignal {
            val n = sbn.notification ?: Notification()
            val extras = n.extras
            val template = extras?.getString(Notification.EXTRA_TEMPLATE)
            val flags = n.flags

            val hasMessagingStyle = template == TEMPLATE_MESSAGING
            val hasMediaStyle = template == TEMPLATE_MEDIA ||
                extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true
            val hasCallStyle = template == TEMPLATE_CALL

            val title = extras?.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
                ?.takeIf { it.isNotBlank() }
                ?: extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()

            val extraAutomated: Boolean? = if (extras != null && extras.containsKey(LedgerContract.EXTRA_AUTOMATED)) {
                extras.getBoolean(LedgerContract.EXTRA_AUTOMATED)
            } else {
                null
            }

            val senderIsBot = detectBotSender(extras)
            val appLabel = resolvePackageLabel(context, sbn.packageName)

            val postedAt = when {
                n.`when` > 0L -> n.`when`
                sbn.postTime > 0L -> sbn.postTime
                else -> System.currentTimeMillis()
            }

            return NotificationSignal(
                key = sbn.key,
                packageName = sbn.packageName,
                uid = sbn.uid,
                appLabel = appLabel,
                postedAtMillis = postedAt,
                title = title,
                text = text,
                bigText = bigText,
                category = n.category,
                isOngoing = sbn.isOngoing || (flags and Notification.FLAG_ONGOING_EVENT) != 0,
                isForegroundService = (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0,
                isGroupSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0,
                isNoClear = (flags and Notification.FLAG_NO_CLEAR) != 0,
                hasMessagingStyle = hasMessagingStyle,
                hasMediaStyle = hasMediaStyle,
                hasCallStyle = hasCallStyle,
                hasFullScreenIntent = n.fullScreenIntent != null,
                extraAutomated = extraAutomated,
                extraSenderKey = extras?.getString(LedgerContract.EXTRA_SENDER_KEY),
                extraKeptApp = extras?.getString(LedgerContract.EXTRA_KEPT_APP),
                extraKeptSubtitle = extras?.getString(LedgerContract.EXTRA_KEPT_SUBTITLE),
                senderIsBot = senderIsBot,
                channelId = n.channelId,
                tag = sbn.tag,
            )
        }

        private fun detectBotSender(extras: android.os.Bundle?): Boolean {
            if (extras == null) return false
            val people: ArrayList<Person>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelableArrayList(Notification.EXTRA_PEOPLE_LIST, Person::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelableArrayList(Notification.EXTRA_PEOPLE_LIST)
            }
            if (people != null && people.isNotEmpty() && people.all { it.isBot }) {
                return true
            }
            val messagingUser: Person? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_MESSAGING_PERSON, Person::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelable(Notification.EXTRA_MESSAGING_PERSON)
            }
            if (messagingUser?.isBot == true) return true
            return false
        }

        private fun resolvePackageLabel(context: Context, packageName: String): String =
            runCatching {
                val pm = context.packageManager
                val appInfo = pm.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0),
                )
                pm.getApplicationLabel(appInfo).toString()
            }.getOrDefault("")
    }
}
