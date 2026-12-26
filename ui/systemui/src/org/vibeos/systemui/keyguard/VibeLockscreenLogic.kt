/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.keyguard

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import org.vibeos.design.GridSpec

/**
 * What the lock screen knows about one notification: its kind, never its content.
 *
 * [isMessaging] is AOSP's `NotificationMessagingUtil.isMessaging` (MessagingStyle, the default
 * SMS app, or `CATEGORY_MESSAGE`); [isConversation] is the ranking's conversation flag;
 * [isFromDefaultPhoneApp] is `TelecomManager.getDefaultDialerPackage()` == the poster.
 */
data class VibeLockNotificationFacts(
    val category: String?,
    val isMessaging: Boolean,
    val isConversation: Boolean,
    val isFromDefaultPhoneApp: Boolean,
)

/**
 * Ultrasonic UDFPS sensor coordinates in physical pixels supplied by the fingerprint HAL
 * (`UdfpsOverlayInteractor` / `DeviceEntryUdfpsInteractor`).
 */
data class UdfpsSensorPixels(
    val centerXPx: Float,
    val centerYPx: Float,
    val radiusPx: Float,
) {
    val leftPx: Float get() = centerXPx - radiusPx
    val topPx: Float get() = centerYPx - radiusPx
    val rightPx: Float get() = centerXPx + radiusPx
    val bottomPx: Float get() = centerYPx + radiusPx

    fun centerXDp(density: Float): Float = centerXPx / density
    fun centerYDp(density: Float): Float = centerYPx / density
    fun radiusDp(density: Float): Float = radiusPx / density

    fun topDp(density: Float): Float = topPx / density
    fun bottomDp(density: Float): Float = bottomPx / density
    fun leftDp(density: Float): Float = leftPx / density
    fun rightDp(density: Float): Float = rightPx / density

    /**
     * Top-left `(x, y)` in dp for a ring of [ringDiameterDp] centred on this sensor,
     * converted using the live display [density].
     */
    fun ringTopLeftDp(
        density: Float,
        ringDiameterDp: Float = GridSpec.LIGHT_DP,
    ): Pair<Float, Float> {
        val half = ringDiameterDp / 2f
        return (centerXDp(density) - half) to (centerYDp(density) - half)
    }

    /**
     * Returns true when the full sensor touch bounding box `[topDp..bottomDp]` sits strictly
     * between [upperContentBottomDp] and [lowerControlsTopDp].
     */
    fun isClearOfContent(
        upperContentBottomDp: Float,
        lowerControlsTopDp: Float,
        density: Float,
    ): Boolean = topDp(density) > upperContentBottomDp && bottomDp(density) < lowerControlsTopDp
}

/**
 * Armed state for the ultrasonic UDFPS sensor on the lock face (Owner DECISION-8 Option B).
 *
 * When [Armed], the lock face draws a single 8 dp unlit ink ring (`Light(false)`) centred
 * on [sensor] with zero fingerprint icon, zero animation, and zero ripple. When [NotArmed]
 * (e.g. BFU StrongAuth required, lockout, no enrolled prints, Bouncer open, or HAL sensor
 * bounds not yet received), nothing is drawn.
 */
sealed interface UdfpsLockState {
    data object NotArmed : UdfpsLockState
    data class Armed(val sensor: UdfpsSensorPixels) : UdfpsLockState

    /**
     * Fingerprint is not available (after a restart until the PIN is entered, lockout, trust
     * revoked) on a UDFPS device: AOSP's `DeviceEntryIconView` shows `IconType.LOCK` on the
     * sensor and is interactive there (`DeviceEntryIconViewModel.isInteractive`: LOCK ->
     * isUdfpsSupported). The lock face draws a lock on [sensor]; a press held for
     * [longPressMillis] (`config_udfpsDeviceEntryIconLongPress`) opens the bouncer.
     */
    data class Locked(val sensor: UdfpsSensorPixels, val longPressMillis: Long) : UdfpsLockState
}

/**
 * Pure-JVM privacy, formatting, UDFPS geometry, and gesture rules for [VibeLockscreen].
 */
object VibeLockscreenLogic {
    /**
     * The lock screen shows "human" notifications only (owner, 2026-12-19: "Show notifications
     * only for mail apps. Message apps. And phone apps."). Calls and messages as AOSP's Do Not
     * Disturb defines them (`ZenModeFiltering.isCall`: the default phone app or
     * `CATEGORY_CALL`; `isMessage`: `NotificationMessagingUtil.isMessaging`; `isConversation`),
     * plus `CATEGORY_MISSED_CALL` and `CATEGORY_EMAIL` (AOSP has no mail bucket; mail apps,
     * VibeOS Mail and StavMail included, mark their notifications with this category).
     */
    fun isHumanNotification(facts: VibeLockNotificationFacts): Boolean =
        facts.isFromDefaultPhoneApp ||
            facts.isMessaging ||
            facts.isConversation ||
            facts.category in HUMAN_CATEGORIES

    /** AOSP shows at most 3 notification icons on the always-on display (`max_notif_icons_on_aod`). */
    const val MAX_LOCK_NOTIFICATION_ICONS = 3

    /**
     * One icon per app (owner 2026-12-21: "we shouldn't see more than one"), the first in shade
     * order. AOSP's always-on display shows one icon per top-level entry, so an app whose
     * notifications sit in two entries (NotificationManagerService auto-groups alerting and
     * silent notifications separately, and a second notification is top level until it is
     * auto-grouped) showed twice. [appOf] is the app's identity: the uid (app and user).
     */
    fun <T> oneIconPerApp(items: List<T>, appOf: (T) -> Int): List<T> = items.distinctBy(appOf)

    /**
     * Icons of apps whose notification is pulsing (waking the dozing screen) come first, so the
     * pulsing icon is never the one hidden behind the overflow dot; otherwise shade order.
     */
    fun <T> pulsingFirst(items: List<T>, isPulsing: (T) -> Boolean): List<T> =
        items.filter(isPulsing) + items.filterNot(isPulsing)

    /**
     * `Notification.CATEGORY_CALL`, `CATEGORY_MISSED_CALL`, `CATEGORY_MESSAGE`, `CATEGORY_EMAIL`
     * (values written out: this file also compiles for the pure-JVM keyguard tests; the
     * keyguard Robolectric test checks them against android.app.Notification).
     */
    val HUMAN_CATEGORIES: Set<String> = setOf("call", "missed_call", "msg", "email")

    /** Spoken summary of the icon row: app names only, never senders or content. */
    fun notificationIconsDescription(appNames: List<String>): String {
        val apps = appNames.distinct()
        return if (apps.isEmpty()) "No notifications" else "Notifications from " + apps.joinToString(", ")
    }


    /** Minimum vertical upward drag distance (in dp) anywhere on the lock face to open Bouncer. */
    const val SWIPE_UNLOCK_THRESHOLD_DP: Float = 120f

    /** Top offset above [Face] inside the content column. */
    const val FACE_TOP_SPACER_DP: Float = GridSpec.BAND_DP + 66f

    /** Gap between the `Face` bottom hairline and the notification summary line. */
    const val LEDGER_TOP_GAP_DP: Float = 14f

    private val TIME_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    /**
     * Returns true ONLY when querying `CalendarContract.Instances` for the lock face's
     * `"Next"` commitment is permitted:
     *  - FBE Credential-Encrypted storage must be unlocked ([isUserUnlocked]);
     *  - `Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS` must be enabled;
     *  - `Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS` must be enabled (`== 1`);
     *  - DevicePolicyManager must not disable secure or unredacted lockscreen notifications;
     *  - `READ_CALENDAR` permission must be granted.
     */
    fun canQueryNextEvent(
        isUserUnlocked: Boolean,
        allowPrivateNotifications: Boolean,
        showLockscreenNotifications: Boolean = true,
        dpmDisableUnredactedNotifications: Boolean = false,
        dpmDisableSecureNotifications: Boolean = false,
        hasReadCalendarPermission: Boolean = true,
    ): Boolean = isUserUnlocked &&
        allowPrivateNotifications &&
        showLockscreenNotifications &&
        !dpmDisableUnredactedNotifications &&
        !dpmDisableSecureNotifications &&
        hasReadCalendarPermission

    /**
     * Returns true when lockscreen notifications and aggregate counts may be displayed
     * on the lock face. Hidden only when the user or device admin disabled lockscreen
     * notifications.
     */
    fun canShowLockscreenNotifications(
        showLockscreenNotifications: Boolean = true,
        dpmDisableSecureNotifications: Boolean = false,
    ): Boolean = showLockscreenNotifications && !dpmDisableSecureNotifications

    /**
     * Returns true when the secure Camera button may be shown/launched from the lock face.
     */
    fun canLaunchSecureCamera(
        cameraHardwarePresent: Boolean,
        dpmCameraDisabled: Boolean = false,
        dpmKeyguardSecureCameraDisabled: Boolean = false,
    ): Boolean = cameraHardwarePresent &&
        !dpmCameraDisabled &&
        !dpmKeyguardSecureCameraDisabled

    /** Formats [now] for the 88 sp Lock clock face (`"HH:mm"`), matching `HomeScreen`. */
    fun formatLockTime(now: LocalDateTime): String = now.format(TIME_FORMATTER)

    /** Formats [now] in VibeOS v5 12-hour format without AM/PM (`"9:41"`), matching mockups `Main` & `Fingerprint`. */
    fun formatV5Clock(now: LocalDateTime): String {
        val hour = now.hour % 12
        return "${if (hour == 0) 12 else hour}:${now.minute.toString().padStart(2, '0')}"
    }

    /** Formats [now] in VibeOS v5 concise date format (`"Fri, Dec 18"`). */
    fun formatV5Date(now: LocalDateTime, locale: Locale = Locale.getDefault()): String =
        now.format(DateTimeFormatter.ofPattern("EEE, MMM d", locale))

    /** Diameter in dp of the VibeOS v5 dashed fingerprint sensor ring (`Fingerprint.dc.html`). */
    const val V5_FINGERPRINT_RING_DIAMETER_DP: Float = 96f

    /** Lock glyph on the sensor while fingerprint is unavailable ([UdfpsLockState.Locked]). */
    const val V5_LOCK_ICON_SIZE_DP: Float = 32f

    /** Top offset in dp of the dashed fingerprint ring in mockup `Fingerprint.dc.html`. */
    const val V5_FINGERPRINT_MOCKUP_TOP_DP: Float = 494f

    /** Formats [now] for the quiet Lock date line (`"Sunday 13 December"`), matching `HomeScreen`. */
    fun formatLockDate(now: LocalDateTime, locale: Locale = Locale.getDefault()): String =
        now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale))

    /**
     * Formats a calendar event start timestamp and title into the `"Next"` row string
     * (`"09:30  Design review"` when today, or `"Mon 09:30  Design review"` on another day),
     * matching `HomeScreen.queryNextCalendarEvent` identically so nothing shifts on unlock.
     */
    fun formatNextEvent(
        now: LocalDateTime,
        eventStart: LocalDateTime,
        rawTitle: String?,
        locale: Locale = Locale.getDefault(),
    ): String? {
        val title = rawTitle?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val dayPrefix = if (eventStart.toLocalDate().isEqual(now.toLocalDate())) {
            ""
        } else {
            eventStart.format(DateTimeFormatter.ofPattern("EEE ", locale))
        }
        return "$dayPrefix${formatLockTime(eventStart)}  $title"
    }

    /**
     * Returns true when a vertical upward drag from `(startX, startY)` to `(endX, endY)`
     * exceeds [SWIPE_UNLOCK_THRESHOLD_DP] (in pixels) and is predominantly vertical.
     * Stationary touches (e.g. ultrasonic fingerprint touch) always return false.
     */
    fun shouldTriggerSwipeUpUnlock(
        deltaXRawPx: Float,
        upwardDeltaYPx: Float,
        density: Float,
        thresholdDp: Float = SWIPE_UNLOCK_THRESHOLD_DP,
    ): Boolean {
        val thresholdPx = thresholdDp * density
        return upwardDeltaYPx > thresholdPx && upwardDeltaYPx > abs(deltaXRawPx)
    }
}
