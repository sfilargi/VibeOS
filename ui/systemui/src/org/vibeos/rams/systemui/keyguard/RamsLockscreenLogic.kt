/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.keyguard

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import org.vibeos.rams.design.DeviceSpec
import org.vibeos.rams.design.GridSpec

/**
 * Aggregate active notification counts shown on the lock face from SystemUI's real
 * `ActiveNotificationsInteractor` pipeline (zero PII: integer counts only).
 */
data class RamsLockscreenNotificationCounts(
    val missedCalls: Int = 0,
    val messages: Int = 0,
    val other: Int = 0,
) {
    val safeMissedCalls: Int get() = missedCalls.coerceAtLeast(0)
    val safeMessages: Int get() = messages.coerceAtLeast(0)
    val safeOther: Int get() = other.coerceAtLeast(0)
    val totalCount: Int get() = safeMissedCalls + safeMessages + safeOther

    /**
     * Accessible summary describing the lock-face notification badges without exposing
     * sender names or message content.
     */
    fun toContentDescription(): String {
        val parts = buildList {
            if (safeMissedCalls > 0) {
                add("$safeMissedCalls ${if (safeMissedCalls == 1) "missed call" else "missed calls"}")
            }
            if (safeMessages > 0) {
                add("$safeMessages ${if (safeMessages == 1) "unread message" else "unread messages"}")
            }
            if (safeOther > 0) {
                add("$safeOther ${if (safeOther == 1) "notification" else "notifications"}")
            }
        }
        return if (parts.isEmpty()) "No notifications" else parts.joinToString(", ")
    }
}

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

    fun centerXDp(density: Float = DeviceSpec.DENSITY): Float = centerXPx / density
    fun centerYDp(density: Float = DeviceSpec.DENSITY): Float = centerYPx / density
    fun radiusDp(density: Float = DeviceSpec.DENSITY): Float = radiusPx / density

    fun topDp(density: Float = DeviceSpec.DENSITY): Float = topPx / density
    fun bottomDp(density: Float = DeviceSpec.DENSITY): Float = bottomPx / density
    fun leftDp(density: Float = DeviceSpec.DENSITY): Float = leftPx / density
    fun rightDp(density: Float = DeviceSpec.DENSITY): Float = rightPx / density

    /**
     * Top-left `(x, y)` in dp for the single 8 dp unlit ink ring (`Light(false)`) centred
     * on this ultrasonic sensor per Owner DECISION-8 Option B.
     */
    fun ringTopLeftDp(
        density: Float = DeviceSpec.DENSITY,
        ringDiameterDp: Float = GridSpec.LIGHT_DP,
    ): Pair<Float, Float> {
        val half = ringDiameterDp / 2f
        return (centerXDp(density) - half) to (centerYDp(density) - half)
    }

    /**
     * Returns true when the full sensor touch bounding box `[topDp..bottomDp]` sits strictly
     * between [upperContentBottomDp] (Face + Ledger) and [lowerControlsTopDp] (PairRow).
     */
    fun isClearOfContent(
        upperContentBottomDp: Float,
        lowerControlsTopDp: Float,
        density: Float = DeviceSpec.DENSITY,
    ): Boolean = topDp(density) > upperContentBottomDp && bottomDp(density) < lowerControlsTopDp

    companion object {
        const val DEFAULT_CENTER_X_PX: Float = 636f
        const val DEFAULT_CENTER_Y_PX: Float = 2089f
        const val DEFAULT_RADIUS_PX: Float = 98f

        val MACAN: UdfpsSensorPixels = UdfpsSensorPixels(
            centerXPx = DEFAULT_CENTER_X_PX,
            centerYPx = DEFAULT_CENTER_Y_PX,
            radiusPx = DEFAULT_RADIUS_PX,
        )
    }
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
}

/**
 * Pure-JVM privacy, formatting, UDFPS geometry, and gesture rules for [RamsLockscreen].
 */
object RamsLockscreenLogic {

    /** Minimum vertical upward drag distance (in dp) anywhere on the lock face to open Bouncer. */
    const val SWIPE_UNLOCK_THRESHOLD_DP: Float = 120f

    /** Top offset above [Face] inside the content column, matching `HomeMockup` and `LockMockup`. */
    const val FACE_TOP_SPACER_DP: Float = GridSpec.BAND_DP + 66f

    /** Top edge of the bottom `PairRow` (`Torch` / `Camera`) on a 933 dp display (`851 - 8 - 48`). */
    const val PAIR_ROW_TOP_DP: Float = GridSpec.FOOTER_TOP_DP - 8f - GridSpec.BAND_DP

    /** Bottom edge of the bottom `PairRow` (`851 - 8 = 843 dp`). */
    const val PAIR_ROW_BOTTOM_DP: Float = GridSpec.FOOTER_TOP_DP - 8f

    /** Gap between the `Face` bottom hairline and the Ledger count sentence. */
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
        density: Float = DeviceSpec.DENSITY,
        thresholdDp: Float = SWIPE_UNLOCK_THRESHOLD_DP,
    ): Boolean {
        val thresholdPx = thresholdDp * density
        return upwardDeltaYPx > thresholdPx && upwardDeltaYPx > abs(deltaXRawPx)
    }
}
