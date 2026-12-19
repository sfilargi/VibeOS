/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.notifications

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import android.os.ServiceManager
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.vibeos.launcher.InstalledApp

/** Convenience lookup for an [InstalledApp] in [AllAppsDrawer] and [HomeSearchScreen]. */
fun NotificationDotState.hasDot(app: InstalledApp): Boolean =
    hasDot(app.packageName, app.userSerialNumber)

/**
 * Thread-safe repository publishing [NotificationDotState] to the launcher UI, mirroring AOSP
 * Launcher3's `NotificationRepository` + `PopupDataProvider`
 * (`packages/apps/Launcher3/src/com/android/launcher3/notification/NotificationRepository.kt:23-41`,
 * `packages/apps/Launcher3/src/com/android/launcher3/popup/PopupDataProvider.java:56-137`).
 *
 * Uses [instance] for the live process while remaining directly instantiable in Robolectric tests.
 */
class NotificationDotRepository {
    private val lock = Any()
    private val store = NotificationDotStore()
    private var badgingEnabled: Boolean = true

    private val _state = MutableStateFlow(NotificationDotState())
    val state: StateFlow<NotificationDotState> = _state.asStateFlow()

    fun onNotificationPosted(record: DotNotificationRecord) {
        synchronized(lock) {
            val dots = store.onPosted(record)
            _state.value = NotificationDotState(dotsByPackage = dots, badgingEnabled = badgingEnabled)
        }
    }

    fun onNotificationRemoved(notificationKey: String) {
        synchronized(lock) {
            val dots = store.onRemoved(notificationKey)
            _state.value = NotificationDotState(dotsByPackage = dots, badgingEnabled = badgingEnabled)
        }
    }

    fun onFullRefresh(records: List<DotNotificationRecord>) {
        synchronized(lock) {
            val dots = store.onFullRefresh(records)
            _state.value = NotificationDotState(dotsByPackage = dots, badgingEnabled = badgingEnabled)
        }
    }

    fun setBadgingEnabled(enabled: Boolean) {
        synchronized(lock) {
            badgingEnabled = enabled
            _state.value = NotificationDotState(
                dotsByPackage = store.snapshot(),
                badgingEnabled = enabled,
            )
        }
    }

    fun reset() {
        synchronized(lock) {
            badgingEnabled = true
            store.clear()
            _state.value = NotificationDotState()
        }
    }

    companion object {
        val instance: NotificationDotRepository = NotificationDotRepository()
    }
}

/**
 * Launcher [NotificationListenerService] feeding [NotificationDotRepository].
 *
 * Ports AOSP Launcher3's `NotificationListener`
 * (`packages/apps/Launcher3/src/com/android/launcher3/notification/NotificationListener.java:55-332`):
 * - Declared in `AndroidManifest.xml` with `BIND_NOTIFICATION_LISTENER_SERVICE`
 *   (`packages/apps/Launcher3/AndroidManifest-common.xml:158-166`).
 * - Also supports privileged `registerAsSystemService` registration used by AOSP SystemUI
 *   (`frameworks/base/packages/SystemUI/src/com/android/systemui/statusbar/NotificationListener.java:264-272`)
 *   and stock OnePlus `OplusLauncher` (`defpackage/zf0.java:78-84`), authorized via
 *   `STATUS_BAR_SERVICE` in `NotificationManagerService.registerListener`
 *   (`NotificationManagerService.java:6522-6525,7426-7430`).
 */
class LauncherNotificationListener(
    private val repository: NotificationDotRepository = NotificationDotRepository.instance,
) : NotificationListenerService() {

    @Volatile
    private var isConnected: Boolean = false

    @Volatile
    internal var registeredAsSystemService: Boolean = false

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        if (!registeredAsSystemService) {
            boundInstance = this
        }
        Log.i(TAG, "onListenerConnected (systemService=$registeredAsSystemService)")
        refreshActiveNotifications(currentRanking)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
        if (boundInstance === this) {
            boundInstance = null
        }
        Log.i(TAG, "onListenerDisconnected (systemService=$registeredAsSystemService)")
        repository.onFullRefresh(emptyList())
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        if (sbn == null) return
        val record = toDotNotificationRecord(sbn, rankingMap ?: currentRanking) ?: return
        repository.onNotificationPosted(record)
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification?,
        rankingMap: RankingMap?,
        reason: Int,
    ) {
        if (sbn == null) return
        repository.onNotificationRemoved(sbn.key)
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) {
        if (!isConnected) return
        refreshActiveNotifications(rankingMap ?: currentRanking)
    }

    internal fun refreshActiveNotifications(rankingMap: RankingMap?) {
        if (!isConnected) {
            repository.onFullRefresh(emptyList())
            return
        }
        val active = getActiveNotificationsSafely()
        val effectiveRanking = rankingMap ?: currentRanking
        val records = active.mapNotNull { sbn -> toDotNotificationRecord(sbn, effectiveRanking) }
        repository.onFullRefresh(records)
    }

    private fun getActiveNotificationsSafely(): Array<StatusBarNotification> {
        return try {
            activeNotifications ?: emptyArray()
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to read active notifications", e)
            emptyArray()
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Listener not bound when reading active notifications", e)
            emptyArray()
        }
    }

    private fun toDotNotificationRecord(
        sbn: StatusBarNotification,
        rankingMap: RankingMap?,
    ): DotNotificationRecord? {
        val notification = sbn.notification ?: return null
        val ranking = Ranking()
        val hasRanking = rankingMap?.getRanking(sbn.key, ranking) == true
        val channel = if (hasRanking) ranking.channel else null
        val extras = notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)
        val isSuppressedByDnd = hasRanking &&
            !ranking.matchesInterruptionFilter() &&
            (ranking.suppressedVisualEffects and NotificationManager.Policy.SUPPRESSED_EFFECT_BADGE) != 0
        val isBubbleSuppressed = notification.bubbleMetadata?.isNotificationSuppressed == true
        val userManager = resolveUserManager()
        val userSerial = if (userManager != null) {
            userManager.getSerialNumberForUser(sbn.user).takeIf { it >= 0L } ?: 0L
        } else {
            0L
        }
        return DotNotificationRecord(
            key = sbn.key,
            packageName = sbn.packageName,
            userSerialNumber = userSerial,
            canShowBadge = hasRanking && ranking.canShowBadge(),
            channelId = channel?.id,
            channelCanShowBadge = channel?.canShowBadge() == true,
            isSuppressedByDnd = isSuppressedByDnd,
            isBubbleSuppressed = isBubbleSuppressed,
            isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0,
            isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
            hasTitleOrText = !TextUtils.isEmpty(title) || !TextUtils.isEmpty(text),
            badgeIconType = notification.badgeIconType,
        )
    }

    private fun resolveUserManager(): UserManager? {
        // NotificationListenerService.getContext() returns mSystemContext when registered via
        // registerAsSystemService (NotificationListenerService.java:1800) and `this` when bound.
        val ctx: Context = runCatching { context }.getOrNull() ?: applicationContext ?: return null
        return ctx.getSystemService(UserManager::class.java)
    }

    companion object {
        private const val TAG = "LauncherNotifListener"

        @Volatile
        internal var boundInstance: LauncherNotificationListener? = null

        val isBoundConnected: Boolean
            get() = boundInstance?.isConnected == true
    }
}

/** Abstraction for connecting/disconnecting the notification listener (injectable for tests). */
interface NotificationListenerRegistrar {
    fun register(context: Context, repository: NotificationDotRepository)
    fun unregister()
}

/**
 * Production registrar using `NotificationListenerService.registerAsSystemService` (matching
 * SystemUI `NotificationListener.java:264-272` and stock OnePlus `OplusLauncher` `zf0.java:78-84`).
 *
 * Authorized by `RamsLauncher`'s platform-signed `android.permission.STATUS_BAR_SERVICE`
 * (`NotificationManagerService.java:6522-6525,7426-7430`), so dots work immediately on clean
 * install and OTA upgrades without adding `config_defaultListenerAccessPackages`.
 */
class SystemNotificationListenerRegistrar : NotificationListenerRegistrar {
    private var activeListener: LauncherNotificationListener? = null

    override fun register(context: Context, repository: NotificationDotRepository) {
        if (activeListener != null || LauncherNotificationListener.isBoundConnected) return
        if (ServiceManager.getService(Context.NOTIFICATION_SERVICE) == null) {
            Log.e(TAG, "NOTIFICATION_SERVICE binder unavailable; cannot register listener")
            return
        }
        val appContext = context.applicationContext ?: context
        val listener = LauncherNotificationListener(repository).apply {
            registeredAsSystemService = true
        }
        val component = ComponentName(appContext, LauncherNotificationListener::class.java)
        try {
            listener.registerAsSystemService(appContext, component, UserHandle.USER_ALL)
            activeListener = listener
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to register LauncherNotificationListener as system service", e)
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing STATUS_BAR_SERVICE for LauncherNotificationListener registration", e)
        }
    }

    override fun unregister() {
        val listener = activeListener ?: return
        activeListener = null
        try {
            listener.unregisterAsSystemService()
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to unregister LauncherNotificationListener", e)
        }
    }

    companion object {
        private const val TAG = "LauncherNotifRegistrar"
    }
}

/**
 * Observes `Settings.Secure.NOTIFICATION_BADGING` ("Notification dots", default on = `1`,
 * matching `packages/apps/Launcher3/src/com/android/launcher3/util/SettingsCache.java:66-68` and
 * `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsRepository.kt:1845,2069`) and
 * manages [LauncherNotificationListener] registration accordingly.
 */
class NotificationDotController(
    private val context: Context,
    val repository: NotificationDotRepository = NotificationDotRepository.instance,
    private val registrar: NotificationListenerRegistrar = SystemNotificationListenerRegistrar(),
    private val handler: Handler = Handler(Looper.getMainLooper()),
) {
    private var started = false

    private val badgingObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            syncBadgingSetting()
        }
    }

    fun start() {
        if (started) return
        started = true
        context.contentResolver.registerContentObserver(
            NOTIFICATION_BADGING_URI,
            false,
            badgingObserver,
        )
        syncBadgingSetting()
    }

    fun stop() {
        if (!started) return
        started = false
        context.contentResolver.unregisterContentObserver(badgingObserver)
        registrar.unregister()
    }

    fun syncBadgingSetting() {
        val enabled = isBadgingEnabled(context)
        repository.setBadgingEnabled(enabled)
        if (enabled) {
            registrar.register(context, repository)
        } else {
            registrar.unregister()
            LauncherNotificationListener.boundInstance?.let { bound ->
                runCatching { bound.requestUnbind() }
                    .onFailure { Log.w(TAG, "Failed to unbind notification listener", it) }
            }
        }
    }

    companion object {
        private const val TAG = "NotificationDotCtrl"
        val NOTIFICATION_BADGING_URI =
            Settings.Secure.getUriFor(Settings.Secure.NOTIFICATION_BADGING)

        fun isBadgingEnabled(context: Context): Boolean =
            Settings.Secure.getInt(
                context.contentResolver,
                Settings.Secure.NOTIFICATION_BADGING,
                1,
            ) != 0
    }
}
