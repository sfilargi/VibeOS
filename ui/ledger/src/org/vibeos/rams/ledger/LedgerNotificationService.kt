/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.UserProperties
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.util.Log
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Privileged, Direct-Boot-aware [NotificationListenerService] hosted inside `RamsLauncher`
 * (`org.vibeos.launcher`) and pre-granted via `config_defaultListenerAccessPackages`.
 *
 * Collects incoming notifications into [LedgerRepository]:
 *  - Before FBE unlock (Direct Boot): tracks only RAM `(peopleCount, machineCount)` without
 *    touching CE SQLite or exposing private sender/body strings.
 *  - After FBE unlock (`ACTION_USER_UNLOCKED`): transitions to CE SQLite persistence and keeps
 *    every entry until the person taps `Done` or `All done`.
 *  - Private Space (`USER_TYPE_PROFILE_PRIVATE` / `PROFILE_API_VISIBILITY_HIDDEN`) notifications
 *    are strictly excluded from user 0's Ledger so they never persist or leak while locked.
 */
class LedgerNotificationService : NotificationListenerService() {

    private var unlockReceiverRegistered = false

    private val workerExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "LedgerNotificationWorker").apply { isDaemon = true }
    }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            val user = intent.getParcelableExtra(Intent.EXTRA_USER, UserHandle::class.java)
            val pending = runCatching { goAsync() }
                .onFailure { err -> Log.w(TAG, "goAsync() failed for action=$action", err) }
                .getOrNull()
            val submitted = enqueueWork {
                try {
                    val appCtx = applicationContext
                    val repo = LedgerRepository.getInstance(appCtx)
                    when (action) {
                        Intent.ACTION_USER_UNLOCKED -> {
                            repo.onUserUnlocked()
                            syncCurrentActiveNotifications(repo)
                        }
                        Intent.ACTION_PROFILE_UNAVAILABLE,
                        Intent.ACTION_PROFILE_INACCESSIBLE,
                        Intent.ACTION_PROFILE_REMOVED,
                        -> {
                            if (user != null && isPrivateProfileUser(appCtx, user)) {
                                repo.purgeUserEntries(user.identifier)
                            } else {
                                purgePrivateProfileEntries(appCtx, repo)
                            }
                        }
                    }
                } finally {
                    pending?.finish()
                }
            }
            if (!submitted) {
                pending?.finish()
            }
        }
    }

    private fun enqueueWork(block: () -> Unit): Boolean {
        if (workerExecutor.isShutdown) return false
        return try {
            workerExecutor.execute {
                runCatching(block).onFailure { err ->
                    Log.w(TAG, "Ledger notification worker failed", err)
                }
            }
            true
        } catch (_: RejectedExecutionException) {
            false
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_UNLOCKED)
            addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_PROFILE_INACCESSIBLE)
            addAction(Intent.ACTION_PROFILE_REMOVED)
        }
        registerReceiver(unlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        unlockReceiverRegistered = true
    }

    override fun onDestroy() {
        if (unlockReceiverRegistered) {
            runCatching { unregisterReceiver(unlockReceiver) }
                .onFailure { err -> Log.w(TAG, "unregisterReceiver failed", err) }
            unlockReceiverRegistered = false
        }
        LedgerRepository.getInstanceIfCreated()?.attachCancelCallback(null)
        workerExecutor.shutdown()
        super.onDestroy()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val appCtx = applicationContext
        val repo = LedgerRepository.getInstance(appCtx)
        repo.attachCancelCallback { key ->
            runCatching { cancelNotification(key) }
                .onFailure { Log.w(TAG, "cancelNotification failed for $key", it) }
        }
        enqueueWork {
            if (LedgerRepository.isContextUserUnlocked(appCtx)) {
                repo.onUserUnlocked()
            }
            syncCurrentActiveNotifications(repo)
        }
    }

    override fun onListenerDisconnected() {
        LedgerRepository.getInstanceIfCreated()?.attachCancelCallback(null)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        enqueueWork {
            val appCtx = applicationContext
            if (isPrivateProfileUser(appCtx, sbn.user)) {
                return@enqueueWork
            }
            val repo = LedgerRepository.getInstance(appCtx)
            if (!repo.engine.isUnlocked && LedgerRepository.isContextUserUnlocked(appCtx)) {
                repo.onUserUnlocked()
            }
            val signal = extractSignal(appCtx, sbn)
            repo.onNotificationPosted(signal, sbn.notification?.contentIntent)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        val key = sbn.key
        enqueueWork {
            LedgerRepository.getInstance(applicationContext).onNotificationRemoved(key)
        }
    }

    private fun syncCurrentActiveNotifications(repo: LedgerRepository) {
        purgePrivateProfileEntries(this, repo)
        val active = runCatching { activeNotifications }
            .onFailure { err -> Log.e(TAG, "Failed to read activeNotifications", err) }
            .getOrNull() ?: return
        val signals = ArrayList<NotificationSignal>(active.size)
        val intents = HashMap<String, PendingIntent?>(active.size)
        for (sbn in active) {
            if (isPrivateProfileUser(this, sbn.user)) continue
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

            val trustExtras = isTrustedExtrasPackage(context, sbn.packageName)
            val extraAutomated: Boolean? = if (
                trustExtras &&
                extras != null &&
                extras.containsKey(LedgerContract.EXTRA_AUTOMATED)
            ) {
                extras.getBoolean(LedgerContract.EXTRA_AUTOMATED)
            } else {
                null
            }

            val senderIsBot = detectBotSender(extras)
            val appLabel = resolvePackageLabel(context, sbn.packageName)
            val isDialerRole = isRoleHolder(context, sbn.packageName, RoleManager.ROLE_DIALER)
            val isSmsRole = isRoleHolder(context, sbn.packageName, RoleManager.ROLE_SMS)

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
                extraSenderKey = if (trustExtras) extras?.getString(LedgerContract.EXTRA_SENDER_KEY) else null,
                extraKeptApp = if (trustExtras) extras?.getString(LedgerContract.EXTRA_KEPT_APP) else null,
                extraKeptSubtitle = if (trustExtras) extras?.getString(LedgerContract.EXTRA_KEPT_SUBTITLE) else null,
                senderIsBot = senderIsBot,
                channelId = n.channelId,
                tag = sbn.tag,
                isPrivateProfile = isPrivateProfileUser(context, sbn.user),
                isDialerRole = isDialerRole,
                isSmsRole = isSmsRole,
            )
        }

        /**
         * Returns `true` only when [packageName] shares the platform signing certificate with this
         * host (`RamsLauncher`), so untrusted third-party apps cannot spoof `EXTRA_KEPT_APP`,
         * `EXTRA_AUTOMATED`, `EXTRA_SENDER_KEY`, or `EXTRA_KEPT_SUBTITLE`.
         */
        fun isTrustedExtrasPackage(context: Context, packageName: String): Boolean {
            if (packageName.isEmpty()) return false
            if (packageName == context.packageName) return true
            return runCatching {
                context.packageManager.checkSignatures(context.packageName, packageName) ==
                    PackageManager.SIGNATURE_MATCH
            }.onFailure { err ->
                Log.w(TAG, "checkSignatures failed for $packageName", err)
            }.getOrDefault(false)
        }

        /**
         * Returns `true` if [user] belongs to Private Space (or an unrecognized non-self,
         * non-managed profile on Binder failure — fail closed so Private Space notifications
         * never enter user 0's persistent Ledger).
         */
        fun isPrivateProfileUser(context: Context, user: UserHandle?): Boolean {
            if (user == null) return false
            val myUser = Process.myUserHandle()
            if (user == myUser) return false

            val launcherApps = context.getSystemService(LauncherApps::class.java)
            val userManager = context.getSystemService(UserManager::class.java)
            val userType = runCatching { launcherApps?.getLauncherUserInfo(user)?.userType }
                .onFailure { err -> Log.w(TAG, "getLauncherUserInfo failed for $user", err) }
                .getOrNull()
            val userProps = runCatching { userManager?.getUserProperties(user) }
                .onFailure { err -> Log.w(TAG, "getUserProperties failed for $user", err) }
                .getOrNull()
            val isManaged = if (userType == null && userProps == null) {
                runCatching { userManager?.isManagedProfile(user.identifier) }
                    .onFailure { err -> Log.w(TAG, "isManagedProfile failed for $user", err) }
                    .getOrNull()
            } else {
                null
            }
            return classifyPrivateProfileUser(
                isSameUser = false,
                userType = userType,
                showInLauncher = userProps?.showInLauncher,
                profileApiVisibility = userProps?.profileApiVisibility,
                isManagedProfile = isManaged,
            )
        }

        fun classifyPrivateProfileUser(
            isSameUser: Boolean,
            userType: String?,
            showInLauncher: Int?,
            profileApiVisibility: Int?,
            isManagedProfile: Boolean?,
        ): Boolean {
            if (isSameUser) return false
            if (userType == UserManager.USER_TYPE_PROFILE_PRIVATE) return true
            if (showInLauncher == UserProperties.SHOW_IN_LAUNCHER_SEPARATE) return true
            if (profileApiVisibility == UserProperties.PROFILE_API_VISIBILITY_HIDDEN) return true
            if (userType == null && showInLauncher == null && profileApiVisibility == null) {
                return isManagedProfile != true
            }
            return false
        }

        internal fun purgePrivateProfileEntries(context: Context, repo: LedgerRepository) {
            val launcherApps = context.getSystemService(LauncherApps::class.java)
            val profiles = runCatching { launcherApps?.profiles }
                .onFailure { err -> Log.w(TAG, "Failed to query LauncherApps.profiles", err) }
                .getOrNull().orEmpty()
            val purgedUsers = HashSet<Int>()
            for (profile in profiles) {
                if (isPrivateProfileUser(context, profile) && purgedUsers.add(profile.identifier)) {
                    repo.purgeUserEntries(profile.identifier)
                }
            }
            // Also sweep any pre-existing CE rows (e.g. after OTA from Release 19) whose uid
            // resolves to a private profile even if that profile wasn't returned above.
            val snap = repo.snapshot.value
            val myUserId = Process.myUserHandle().identifier
            for (entry in snap.people + snap.machines) {
                if (entry.uid < 0) continue
                val entryUserId = entry.uid / LedgerStateEngine.PER_USER_RANGE
                if (entryUserId == myUserId || entryUserId in purgedUsers) continue
                if (isPrivateProfileUser(context, UserHandle.of(entryUserId))) {
                    purgedUsers.add(entryUserId)
                    repo.purgeUserEntries(entryUserId)
                }
            }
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

        internal fun isRoleHolder(
            context: Context,
            packageName: String,
            roleName: String,
        ): Boolean {
            if (packageName.isEmpty()) return false
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null) {
                val canQueryRoleHolders =
                    context.checkSelfPermission(Manifest.permission.GET_ROLE_HOLDERS) ==
                        PackageManager.PERMISSION_GRANTED ||
                        context.checkSelfPermission(Manifest.permission.MANAGE_ROLE_HOLDERS) ==
                        PackageManager.PERMISSION_GRANTED
                if (canQueryRoleHolders) {
                    val holders = runCatching { roleManager.getRoleHolders(roleName) }
                        .onFailure { err ->
                            Log.w(TAG, "RoleManager.getRoleHolders($roleName) failed", err)
                        }
                        .getOrNull()
                    if (holders != null) {
                        return packageName in holders
                    }
                }
            }
            return when (roleName) {
                RoleManager.ROLE_DIALER -> {
                    val defaultDialer = runCatching {
                        context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
                    }.onFailure { err ->
                        Log.w(TAG, "TelecomManager.getDefaultDialerPackage() failed", err)
                    }.getOrNull()
                    defaultDialer == packageName
                }
                RoleManager.ROLE_SMS -> {
                    val defaultSms = runCatching {
                        roleManager?.getSmsRoleHolder(Process.myUserHandle().identifier)
                            ?: Telephony.Sms.getDefaultSmsPackage(context)
                    }.onFailure { err ->
                        Log.w(TAG, "Failed to resolve ROLE_SMS holder", err)
                    }.getOrNull()
                    defaultSms == packageName
                }
                else -> false
            }
        }

        private fun resolvePackageLabel(context: Context, packageName: String): String =
            runCatching {
                val pm = context.packageManager
                val appInfo = pm.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0),
                )
                pm.getApplicationLabel(appInfo).toString()
            }.onFailure { err ->
                Log.w(TAG, "Failed to resolve application label for $packageName", err)
            }.getOrDefault("")
    }
}
