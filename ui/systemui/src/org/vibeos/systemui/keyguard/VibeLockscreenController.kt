/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.keyguard

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Snapshot of live Android platform state observed by [VibeLockscreenController].
 *
 * Direct-Boot-safe by construction:
 *  - Before FBE CE unlock (`isUserUnlocked == false`), [nextEvent] is always `null` and
 *    `CalendarContract` is never queried.
 *  - Active notification counts are bridged directly from SystemUI's real
 *    `ActiveNotificationsInteractor` via [VibeLockscreenBridgeState.notificationIcons].
 */
@Immutable
data class VibeLockscreenSystemState(
    val now: LocalDateTime = LocalDateTime.now(),
    val isUserUnlocked: Boolean = false,
    val showLockscreenNotifications: Boolean = false,
    val allowPrivateNotifications: Boolean = false,
    val dpmDisableUnredactedNotifications: Boolean = true,
    val dpmDisableSecureNotifications: Boolean = true,
    val nextEvent: String? = null,
    val cameraAvailable: Boolean = false,
)

/**
 * Bridge snapshot supplied by `SystemUI-core` (`VibeLockscreenHost`).
 *
 * Keeps `VibeSystemUILib` decoupled from `SystemUI-core` while letting SystemUI inject:
 *  - `FlashlightInteractor` state & toggle (AOSP Camera2 multi-level torch strength);
 *  - `UdfpsOverlayInteractor` + `DeviceEntryUdfpsInteractor` armed state & sensor coordinates
 *    (Owner DECISION-8 Option B: 8 dp unlit ink ring while armed);
 *  - `NotificationLockscreenUserManager` authoritative lockscreen notification privacy flags;
 *  - `KeyguardOcclusionInteractor` / `CameraGestureHelper` secure camera launch (`Scenes.Occluded`);
 *  - `ActiveNotificationsInteractor` aggregate notification counts (zero PII);
 *  - `KeyguardUpdateMonitorCallback.onTimeChanged` time updates ([timeUpdates]);
 *  - Flexiglass `Overlays.Bouncer` unlock transition callback.
 */
@Immutable
data class VibeLockscreenBridgeState(
    val udfpsState: UdfpsLockState = UdfpsLockState.NotArmed,
    val torchOn: Boolean? = null,
    val hasTorch: Boolean? = null,
    val cameraAvailable: Boolean? = null,
    val showLockscreenNotifications: Boolean? = null,
    val allowPrivateNotifications: Boolean? = null,
    val notificationIcons: List<VibeLockNotificationIcon> = emptyList(),
    val supportsDarkText: Boolean? = null,
    val isDozing: Boolean = false,
    val isBouncerOpen: Boolean = false,
    /**
     * Counts AOSP keyguard time updates (`KeyguardUpdateMonitorCallback.onTimeChanged`): the
     * minute tick and `KeyguardUpdateMonitor.triggerTimeUpdate()`, which `KeyguardService` calls
     * when the screen turns on, a doze pulse included. `ACTION_TIME_TICK` is not delivered while
     * the device sleeps, so without this the clock shows the time it fell asleep with until the
     * next tick. Every change refreshes the clock, as AOSP's `ClockEventController` does.
     */
    val timeUpdates: Int = 0,
    val onToggleTorch: (() -> Unit)? = null,
    val onOpenCamera: (() -> Unit)? = null,
    val onUnlock: () -> Unit = {},
    /**
     * The lock icon on the sensor ([UdfpsLockState.Locked]) was long-pressed. `VibeLockscreenHost`
     * runs AOSP's `DeviceEntryIconViewBinder.onLongPressDetected`: returns false when
     * `FalsingManager.isFalseLongTap(LOW_PENALTY)` rejects it, else starts device entry and
     * returns true (the lock face then plays the CONFIRM haptic).
     */
    val onLockIconLongPress: () -> Boolean = { false },
    /**
     * A pointer went down on one of the lock-face swipe tracks (unlock, torch, camera).
     * `VibeLockscreenHost` maps it to `FalsingInteractor.avoidGesture()`; see [VibeLockscreen].
     */
    val onControlPointerDown: () -> Unit = {},
)

/**
 * Direct-Boot-safe platform controller for [LiveVibeLockscreen].
 *
 * Observes clock ticks, user unlock (`ACTION_USER_UNLOCKED`), lockscreen privacy settings
 * (`LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS`, `LOCK_SCREEN_SHOW_NOTIFICATIONS`),
 * `DevicePolicyManager` keyguard restrictions, and (strictly when unlocked + permitted)
 * 7-day `CalendarContract.Instances` next events.
 *
 * All DPM and privacy checks fail closed on error and log failures explicitly.
 * Torch state/control is delegated exclusively to SystemUI's `FlashlightInteractor` via
 * [VibeLockscreenBridgeState] so Camera2 multi-level torch strength stays consistent.
 */
class VibeLockscreenController(
    context: Context,
    private val targetUserId: Int = context.userId,
    private val clockNow: () -> LocalDateTime = { LocalDateTime.now() },
    private val epochMillisNow: () -> Long = { System.currentTimeMillis() },
    private val localeProvider: () -> Locale = { Locale.getDefault() },
    private val isUserUnlockedProvider: (() -> Boolean)? = null,
    private val hasReadCalendarPermissionProvider: (() -> Boolean)? = null,
    private val ioExecutor: Executor = DEFAULT_IO_EXECUTOR,
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
) {
    // Keep the user-scoped Context (e.g. UserTracker.userContext) intact rather than falling
    // back to applicationContext, which in SystemUI always belongs to USER_SYSTEM (user 0).
    private val userContext: Context = context
    private val userManager: UserManager? = userContext.getSystemService(UserManager::class.java)
    private val devicePolicyManager: DevicePolicyManager? =
        userContext.getSystemService(DevicePolicyManager::class.java)

    @Volatile
    private var bridgeShowLockscreenNotifications: Boolean? = null

    @Volatile
    private var bridgeAllowPrivateNotifications: Boolean? = null

    private val _state = MutableStateFlow(
        VibeLockscreenSystemState(
            now = clockNow(),
            isUserUnlocked = readUserUnlocked(),
        ),
    )
    val state: StateFlow<VibeLockscreenSystemState> = _state.asStateFlow()

    private var started = false
    private var receiverRegistered = false
    private var settingsObserverRegistered = false
    private var calendarObserverRegistered = false

    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_TIME_TICK,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_LOCALE_CHANGED,
                -> {
                    refreshClock()
                    refreshNextEventAsync()
                }
                Intent.ACTION_USER_UNLOCKED -> {
                    refreshPolicyAndUnlockState()
                    ensureCalendarObserverIfUnlocked()
                    refreshNextEventAsync()
                }
                DevicePolicyManager.ACTION_DEVICE_POLICY_MANAGER_STATE_CHANGED -> {
                    refreshPolicyAndUnlockState()
                    refreshNextEventAsync()
                }
            }
        }
    }

    private val settingsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshPolicyAndUnlockState()
            refreshNextEventAsync()
        }
    }

    private val calendarObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshNextEventAsync()
        }
    }

    /**
     * Supplies authoritative SystemUI interactor policy flags from `NotificationLockscreenUserManager`
     * (via `VibeLockscreenHost`), immediately re-evaluating calendar/notification visibility.
     */
    fun setBridgePolicyOverrides(
        showLockscreenNotifications: Boolean?,
        allowPrivateNotifications: Boolean?,
    ) {
        if (bridgeShowLockscreenNotifications == showLockscreenNotifications &&
            bridgeAllowPrivateNotifications == allowPrivateNotifications
        ) {
            return
        }
        bridgeShowLockscreenNotifications = showLockscreenNotifications
        bridgeAllowPrivateNotifications = allowPrivateNotifications
        if (started) {
            refreshPolicyAndUnlockState()
            refreshNextEventAsync()
        }
    }

    /** Starts observing all Direct-Boot-safe lockscreen data sources. Safe to call repeatedly. */
    fun start() {
        if (started) return
        started = true

        refreshClock()
        refreshPolicyAndUnlockState()
        refreshNextEventAsync()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_LOCALE_CHANGED)
            addAction(Intent.ACTION_USER_UNLOCKED)
            addAction(DevicePolicyManager.ACTION_DEVICE_POLICY_MANAGER_STATE_CHANGED)
        }
        runCatching {
            userContext.registerReceiver(
                broadcastReceiver,
                filter,
                /* broadcastPermission = */ null,
                mainHandler,
            )
            receiverRegistered = true
        }.onFailure { err ->
            Log.e(TAG, "Failed to register lockscreen broadcast receiver for user $targetUserId", err)
        }

        runCatching {
            val allowPrivateUri =
                Settings.Secure.getUriFor(Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS)
            val showNotifUri =
                Settings.Secure.getUriFor(Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS)
            if (targetUserId == UserHandle.myUserId()) {
                userContext.contentResolver.registerContentObserver(
                    allowPrivateUri,
                    /* notifyForDescendants = */ false,
                    settingsObserver,
                )
                userContext.contentResolver.registerContentObserver(
                    showNotifUri,
                    /* notifyForDescendants = */ false,
                    settingsObserver,
                )
            } else {
                userContext.contentResolver.registerContentObserver(
                    allowPrivateUri,
                    /* notifyForDescendants = */ false,
                    settingsObserver,
                    targetUserId,
                )
                userContext.contentResolver.registerContentObserver(
                    showNotifUri,
                    /* notifyForDescendants = */ false,
                    settingsObserver,
                    targetUserId,
                )
            }
            settingsObserverRegistered = true
        }.onFailure { err ->
            Log.e(TAG, "Failed to register lockscreen settings observer for user $targetUserId", err)
        }

        ensureCalendarObserverIfUnlocked()
    }

    /** Unregisters all receivers, observers, and callbacks cleanly. */
    fun stop() {
        if (!started) return
        started = false

        if (receiverRegistered) {
            runCatching { userContext.unregisterReceiver(broadcastReceiver) }
                .onFailure { err -> Log.w(TAG, "Failed to unregister lockscreen receiver", err) }
            receiverRegistered = false
        }
        if (settingsObserverRegistered) {
            runCatching { userContext.contentResolver.unregisterContentObserver(settingsObserver) }
                .onFailure { err -> Log.w(TAG, "Failed to unregister settings observer", err) }
            settingsObserverRegistered = false
        }
        if (calendarObserverRegistered) {
            runCatching { userContext.contentResolver.unregisterContentObserver(calendarObserver) }
                .onFailure { err -> Log.w(TAG, "Failed to unregister calendar observer", err) }
            calendarObserverRegistered = false
        }
    }

    /** Refreshes the wall-clock timestamp immediately. */
    fun refreshClock() {
        val now = clockNow()
        _state.update { it.copy(now = now) }
    }

    /**
     * Re-reads user unlock state, `Settings.Secure` lockscreen notification preferences,
     * and `DevicePolicyManager` keyguard restrictions immediately.
     *
     * Every error path fails closed (hiding notifications, private content, and camera)
     * and logs the real cause.
     */
    fun refreshPolicyAndUnlockState() {
        val unlocked = readUserUnlocked()
        val bridgeShow = bridgeShowLockscreenNotifications
        val bridgePrivate = bridgeAllowPrivateNotifications

        val showNotifications = bridgeShow ?: runCatching {
            Settings.Secure.getIntForUser(
                userContext.contentResolver,
                Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS,
                1,
                targetUserId,
            ) != 0
        }.onFailure { err ->
            Log.e(
                TAG,
                "Failed to read LOCK_SCREEN_SHOW_NOTIFICATIONS for user $targetUserId; failing closed",
                err,
            )
        }.getOrDefault(false)

        // Fail closed (default 0) matching AOSP NotificationLockscreenUserManagerImpl.
        val allowPrivate = bridgePrivate ?: runCatching {
            Settings.Secure.getIntForUser(
                userContext.contentResolver,
                Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS,
                0,
                targetUserId,
            ) != 0
        }.onFailure { err ->
            Log.e(
                TAG,
                "Failed to read LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS for user $targetUserId; failing closed",
                err,
            )
        }.getOrDefault(false)

        val dpmFeatures = runCatching {
            val dpm = devicePolicyManager
            if (dpm == null) {
                Log.e(TAG, "DevicePolicyManager unavailable for user $targetUserId; failing closed")
                return@runCatching DPM_FAIL_CLOSED_FEATURES
            }
            if (targetUserId == UserHandle.myUserId()) {
                dpm.getKeyguardDisabledFeatures(null)
            } else {
                dpm.getKeyguardDisabledFeatures(null, targetUserId)
            }
        }.onFailure { err ->
            Log.e(
                TAG,
                "Failed to query DevicePolicyManager.getKeyguardDisabledFeatures for user $targetUserId; failing closed",
                err,
            )
        }.getOrDefault(DPM_FAIL_CLOSED_FEATURES)

        val disableUnredacted =
            if (bridgePrivate != null) {
                !bridgePrivate
            } else {
                (dpmFeatures and DevicePolicyManager.KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS) != 0
            }
        val disableSecureNotifications =
            if (bridgeShow != null) {
                !bridgeShow
            } else {
                (dpmFeatures and DevicePolicyManager.KEYGUARD_DISABLE_SECURE_NOTIFICATIONS) != 0
            }
        val disableSecureCamera =
            (dpmFeatures and DevicePolicyManager.KEYGUARD_DISABLE_SECURE_CAMERA) != 0
        val dpmCameraDisabled = runCatching {
            val dpm = devicePolicyManager
            if (dpm == null) {
                Log.e(TAG, "DevicePolicyManager unavailable for user $targetUserId; disabling camera")
                return@runCatching true
            }
            if (targetUserId == UserHandle.myUserId()) {
                dpm.getCameraDisabled(null)
            } else {
                dpm.getCameraDisabled(null, targetUserId)
            }
        }.onFailure { err ->
            Log.e(
                TAG,
                "Failed to query DevicePolicyManager.getCameraDisabled for user $targetUserId; failing closed",
                err,
            )
        }.getOrDefault(true)
        val hasCameraHardware = runCatching {
            userContext.packageManager?.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) == true
        }.onFailure { err ->
            Log.e(TAG, "Failed to query FEATURE_CAMERA_ANY; failing closed", err)
        }.getOrDefault(false)
        val cameraAvailable = VibeLockscreenLogic.canLaunchSecureCamera(
            cameraHardwarePresent = hasCameraHardware,
            dpmCameraDisabled = dpmCameraDisabled,
            dpmKeyguardSecureCameraDisabled = disableSecureCamera,
        )

        val canQueryNext = VibeLockscreenLogic.canQueryNextEvent(
            isUserUnlocked = unlocked,
            allowPrivateNotifications = allowPrivate,
            showLockscreenNotifications = showNotifications,
            dpmDisableUnredactedNotifications = disableUnredacted,
            dpmDisableSecureNotifications = disableSecureNotifications,
            hasReadCalendarPermission = readHasCalendarPermission(),
        )

        _state.update { current ->
            current.copy(
                isUserUnlocked = unlocked,
                showLockscreenNotifications = showNotifications,
                allowPrivateNotifications = allowPrivate,
                dpmDisableUnredactedNotifications = disableUnredacted,
                dpmDisableSecureNotifications = disableSecureNotifications,
                nextEvent = if (canQueryNext) current.nextEvent else null,
                cameraAvailable = cameraAvailable,
            )
        }
    }

    /**
     * Queries `CalendarContract.Instances` off the main thread **ONLY** when
     * [VibeLockscreenLogic.canQueryNextEvent] permits it (FBE unlocked AND
     * `LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS == 1` AND `READ_CALENDAR` granted AND
     * not disabled by DPM). Otherwise clears [VibeLockscreenSystemState.nextEvent] to
     * `null` without ever touching `ContentResolver`.
     */
    fun refreshNextEventAsync() {
        val snapshot = _state.value
        val allowed = VibeLockscreenLogic.canQueryNextEvent(
            isUserUnlocked = snapshot.isUserUnlocked,
            allowPrivateNotifications = snapshot.allowPrivateNotifications,
            showLockscreenNotifications = snapshot.showLockscreenNotifications,
            dpmDisableUnredactedNotifications = snapshot.dpmDisableUnredactedNotifications,
            dpmDisableSecureNotifications = snapshot.dpmDisableSecureNotifications,
            hasReadCalendarPermission = readHasCalendarPermission(),
        )
        if (!allowed) {
            _state.update { it.copy(nextEvent = null) }
            return
        }
        val now = snapshot.now
        val locale = localeProvider()
        ioExecutor.execute {
            // Re-verify gate inside background worker to close any lock/policy race.
            val current = _state.value
            val stillAllowed = VibeLockscreenLogic.canQueryNextEvent(
                isUserUnlocked = current.isUserUnlocked,
                allowPrivateNotifications = current.allowPrivateNotifications,
                showLockscreenNotifications = current.showLockscreenNotifications,
                dpmDisableUnredactedNotifications = current.dpmDisableUnredactedNotifications,
                dpmDisableSecureNotifications = current.dpmDisableSecureNotifications,
                hasReadCalendarPermission = readHasCalendarPermission(),
            )
            if (!stillAllowed) {
                _state.update { it.copy(nextEvent = null) }
                return@execute
            }
            val next = queryNextCalendarEvent(now = now, locale = locale)
            _state.update { it.copy(nextEvent = next) }
        }
    }

    /**
     * Launches the secure camera over the locked keyguard via
     * [MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE] (no-op if disabled by policy).
     */
    fun launchSecureCamera(): Boolean {
        if (!_state.value.cameraAvailable) return false
        return runCatching {
            val intent = buildSecureCameraIntent()
            if (targetUserId == UserHandle.myUserId()) {
                userContext.startActivity(intent)
            } else {
                userContext.startActivityAsUser(intent, UserHandle.of(targetUserId))
            }
            true
        }.onFailure { err ->
            Log.e(TAG, "Failed to launch secure camera for user $targetUserId", err)
        }.getOrDefault(false)
    }

    private fun readUserUnlocked(): Boolean =
        isUserUnlockedProvider?.invoke()
            ?: runCatching {
                val um = userManager
                if (um == null) {
                    Log.w(TAG, "UserManager unavailable for user $targetUserId; failing closed as locked")
                    return@runCatching false
                }
                if (targetUserId == UserHandle.myUserId()) {
                    um.isUserUnlocked
                } else {
                    um.isUserUnlocked(targetUserId)
                }
            }.onFailure { err ->
                Log.w(TAG, "Failed to query isUserUnlocked for user $targetUserId; failing closed", err)
            }.getOrDefault(false)

    private fun readHasCalendarPermission(): Boolean =
        hasReadCalendarPermissionProvider?.invoke()
            ?: (ContextCompat.checkSelfPermission(userContext, Manifest.permission.READ_CALENDAR) ==
                PackageManager.PERMISSION_GRANTED)

    private fun ensureCalendarObserverIfUnlocked() {
        if (calendarObserverRegistered || !readUserUnlocked()) return
        runCatching {
            if (targetUserId == UserHandle.myUserId()) {
                userContext.contentResolver.registerContentObserver(
                    CalendarContract.CONTENT_URI,
                    /* notifyForDescendants = */ true,
                    calendarObserver,
                )
            } else {
                userContext.contentResolver.registerContentObserver(
                    CalendarContract.CONTENT_URI,
                    /* notifyForDescendants = */ true,
                    calendarObserver,
                    targetUserId,
                )
            }
            calendarObserverRegistered = true
        }.onFailure { err ->
            Log.w(TAG, "Failed to register Calendar observer for user $targetUserId", err)
        }
    }

    private fun queryNextCalendarEvent(now: LocalDateTime, locale: Locale): String? {
        val startMs = epochMillisNow()
        val endMs = startMs + SEVEN_DAYS_MILLIS
        val baseUri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(startMs.toString())
            .appendPath(endMs.toString())
            .build()
        val uri =
            if (targetUserId == UserHandle.myUserId()) {
                baseUri
            } else {
                ContentProvider.maybeAddUserId(baseUri, targetUserId)
            }
        return runCatching {
            userContext.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN),
                "${CalendarContract.Instances.ALL_DAY} = 0 AND ${CalendarContract.Instances.BEGIN} >= ?",
                arrayOf(startMs.toString()),
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val title = cursor.getString(0)
                val beginMs = cursor.getLong(1)
                val begin = Instant.ofEpochMilli(beginMs)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDateTime()
                VibeLockscreenLogic.formatNextEvent(
                    now = now,
                    eventStart = begin,
                    rawTitle = title,
                    locale = locale,
                )
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to query next calendar event for user $targetUserId", err)
        }.getOrNull()
    }

    companion object {
        private const val TAG = "VibeLockscreenCtrl"
        private const val SEVEN_DAYS_MILLIS: Long = 7L * 24L * 3600L * 1000L

        private const val DPM_FAIL_CLOSED_FEATURES: Int =
            DevicePolicyManager.KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS or
                DevicePolicyManager.KEYGUARD_DISABLE_SECURE_NOTIFICATIONS or
                DevicePolicyManager.KEYGUARD_DISABLE_SECURE_CAMERA

        private val DEFAULT_IO_EXECUTOR: Executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "VibeLockscreenIO").apply { isDaemon = true }
        }

        /**
         * Builds the standard AOSP secure camera intent matching
         * `CameraIntents.DEFAULT_SECURE_CAMERA_INTENT_ACTION` so `KeyguardOcclusionInteractor`
         * opens the device's secure camera activity in `Scenes.Occluded` without unlocking.
         */
        fun buildSecureCameraIntent(): Intent =
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                )
            }
    }
}

/** Remembers and lifecycle-manages a [VibeLockscreenController] scoped to [userContext]/[userId]. */
@Composable
fun rememberVibeLockscreenController(
    userContext: Context = LocalContext.current,
    userId: Int = userContext.userId,
): VibeLockscreenController {
    val controller = remember(userContext, userId) {
        VibeLockscreenController(context = userContext, targetUserId = userId)
    }
    DisposableEffect(controller) {
        controller.start()
        onDispose { controller.stop() }
    }
    return controller
}
