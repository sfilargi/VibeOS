/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.quickstep

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin gesture navigation policy, motion-pause detector, target classifier, and app-window
 * transform math for VibeLauncher QuickStep.
 *
 * Intentionally free of `android.*` dependencies so every state transition and physics formula is
 * directly exercised by `./vos test` on the host JVM.
 */
object NavBarMode {
    const val THREE_BUTTON = 0
    const val TWO_BUTTON = 1
    const val GESTURAL = 2

    fun isSwipeUpEnabled(mode: Int): Boolean = mode == GESTURAL || mode == TWO_BUTTON
    fun isGestural(mode: Int): Boolean = mode == GESTURAL
}

/**
 * Mirrors `QuickStepContract.SYSUI_STATE_*` bitmasks from AOSP 17 `SystemUISharedLib`
 * (`frameworks/base/packages/SystemUI/shared/src/com/android/systemui/shared/system/QuickStepContract.java`).
 */
object SystemUiGesturePolicy {
    const val SYSUI_STATE_SCREEN_PINNING = 1L shl 0
    const val SYSUI_STATE_NAV_BAR_HIDDEN = 1L shl 1
    const val SYSUI_STATE_NOTIFICATION_PANEL_EXPANDED = 1L shl 2
    const val SYSUI_STATE_BOUNCER_SHOWING = 1L shl 3
    const val SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING = 1L shl 6
    const val SYSUI_STATE_OVERVIEW_DISABLED = 1L shl 7
    const val SYSUI_STATE_HOME_DISABLED = 1L shl 8
    const val SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING_OCCLUDED = 1L shl 9
    const val SYSUI_STATE_QUICK_SETTINGS_EXPANDED = 1L shl 11
    const val SYSUI_STATE_BUBBLES_EXPANDED = 1L shl 14
    const val SYSUI_STATE_DIALOG_SHOWING = 1L shl 15
    const val SYSUI_STATE_ALLOW_GESTURE_IGNORING_BAR_VISIBILITY = 1L shl 17
    const val SYSUI_STATE_DEVICE_DOZING = 1L shl 21
    const val SYSUI_STATE_DEVICE_DREAMING = 1L shl 27
    const val SYSUI_STATE_NAVIGATION_BAR_DISABLED = 1L shl 37
    const val SYSUI_STATE_BIOMETRIC_PROMPT_SHOWING = 1L shl 42

    private const val GESTURE_BLOCKING_MASK: Long =
        SYSUI_STATE_SCREEN_PINNING or
            SYSUI_STATE_NOTIFICATION_PANEL_EXPANDED or
            SYSUI_STATE_BOUNCER_SHOWING or
            SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING or
            SYSUI_STATE_HOME_DISABLED or
            SYSUI_STATE_QUICK_SETTINGS_EXPANDED or
            SYSUI_STATE_BUBBLES_EXPANDED or
            SYSUI_STATE_DIALOG_SHOWING or
            SYSUI_STATE_DEVICE_DOZING or
            SYSUI_STATE_DEVICE_DREAMING or
            SYSUI_STATE_NAVIGATION_BAR_DISABLED or
            SYSUI_STATE_BIOMETRIC_PROMPT_SHOWING

    /** True when the bottom gesture bar is allowed to capture a swipe-up / quick-switch gesture. */
    fun canStartSystemGesture(sysuiStateFlags: Long, navBarMode: Int): Boolean {
        if (!NavBarMode.isSwipeUpEnabled(navBarMode)) return false
        if ((sysuiStateFlags and GESTURE_BLOCKING_MASK) != 0L) return false
        val navHidden = (sysuiStateFlags and SYSUI_STATE_NAV_BAR_HIDDEN) != 0L
        val ignoreHidden =
            (sysuiStateFlags and SYSUI_STATE_ALLOW_GESTURE_IGNORING_BAR_VISIBILITY) != 0L
        if (navHidden && !ignoreHidden) return false
        return true
    }

    /** True when Recents / Overview can be opened (gestural hold or 3-button Overview). */
    fun isOverviewAllowed(sysuiStateFlags: Long): Boolean {
        val blockedMask =
            SYSUI_STATE_OVERVIEW_DISABLED or
                SYSUI_STATE_SCREEN_PINNING or
                SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING or
                SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING_OCCLUDED or
                SYSUI_STATE_BOUNCER_SHOWING or
                SYSUI_STATE_DEVICE_DOZING or
                SYSUI_STATE_DEVICE_DREAMING
        return (sysuiStateFlags and blockedMask) == 0L
    }

    fun isScreenPinningActive(sysuiStateFlags: Long): Boolean =
        (sysuiStateFlags and SYSUI_STATE_SCREEN_PINNING) != 0L

    fun isKeyguardOccluded(sysuiStateFlags: Long): Boolean =
        (sysuiStateFlags and SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING_OCCLUDED) != 0L
}

/** Hit-region test for bottom-edge navigation gestures (back edges stay owned by SystemUI). */
object HitRegionSpec {
    /**
     * Returns true when the initial touch down `(x, y)` falls inside the bottom navigation
     * gesture region of the display.
     */
    fun isInBottomGestureRegion(
        x: Float,
        y: Float,
        displayWidth: Int,
        displayHeight: Int,
        gestureInsetBottomPx: Float,
    ): Boolean {
        if (displayWidth <= 0 || displayHeight <= 0 || gestureInsetBottomPx <= 0f) return false
        if (x < 0f || x > displayWidth.toFloat()) return false
        return y >= (displayHeight.toFloat() - gestureInsetBottomPx) && y <= displayHeight.toFloat()
    }
}

/**
 * Detects a swipe-up-and-hold motion pause: a Kotlin port of AOSP Launcher3
 * `quickstep/src/com/android/quickstep/util/MotionPauseDetector.java` (phone, not trackpad, and
 * not `makePauseHarderToTrigger`, as `OtherActivityInputConsumer` creates it), with the speeds of
 * Launcher3 `quickstep/res/values/dimens.xml` (`motion_pause_detector_speed_*`).
 *
 * The caller feeds the Y velocity of every move after the touch slop, from a [android.view.VelocityTracker]
 * with `computeCurrentVelocity(1)` (AOSP `SystemVelocityProvider`), and calls [onForcePauseTimeout]
 * when [FORCE_PAUSE_TIMEOUT_MS] pass without a new move (AOSP `mForcePauseTimeout`): a finger held
 * still sends no moves. Pauses are disallowed until the finger is [MIN_DISPLACEMENT_DP] up
 * (`motion_pause_detector_min_displacement_from_app`; `OtherActivityInputConsumer`).
 *
 * Units: velocities in px/ms, density in px/dp.
 */
class MotionPauseClassifier(density: Float) {
    private val speedVerySlow = SPEED_VERY_SLOW_DP_PER_MS * density
    private val speedSomewhatFast = SPEED_SOMEWHAT_FAST_DP_PER_MS * density
    private val speedFast = SPEED_FAST_DP_PER_MS * density

    private var previousVelocity: Float? = null
    private var disallowPause = false
    private var hasEverBeenPaused = false

    var isPaused: Boolean = false
        private set

    fun reset() {
        previousVelocity = null
        disallowPause = false
        hasEverBeenPaused = false
        isPaused = false
    }

    /**
     * AOSP `setDisallowPause` + `addPosition`: [velocityYPxPerMs] is the tracker's Y velocity
     * (negative = up). Returns whether the motion is paused now.
     */
    fun addVelocity(velocityYPxPerMs: Float, disallowPause: Boolean): Boolean {
        this.disallowPause = disallowPause
        val previous = previousVelocity
        previousVelocity = velocityYPxPerMs
        if (previous == null) {
            updatePaused(isPaused)
            return isPaused
        }
        val speed = abs(velocityYPxPerMs)
        val previousSpeed = abs(previous)
        val paused = if (isPaused) {
            // Continue to be paused until moving at a fast speed.
            speed < speedFast || previousSpeed < speedFast
        } else if ((velocityYPxPerMs < 0) != (previous < 0)) {
            // Just changing directions, not necessarily stopping.
            false
        } else {
            var p = speed < speedVerySlow && previousSpeed < speedVerySlow
            if (!p && !hasEverBeenPaused) {
                // The first pause also counts on a rapid deceleration, so it feels responsive.
                p = speed < previousSpeed * RAPID_DECELERATION_FACTOR && speed < speedSomewhatFast
            }
            p
        }
        updatePaused(paused)
        return isPaused
    }

    /** AOSP `mForcePauseTimeout`: no move for [FORCE_PAUSE_TIMEOUT_MS] means the finger is held. */
    fun onForcePauseTimeout(): Boolean {
        updatePaused(true)
        return isPaused
    }

    private fun updatePaused(paused: Boolean) {
        isPaused = paused && !disallowPause
        if (isPaused) hasEverBeenPaused = true
    }

    companion object {
        const val SPEED_VERY_SLOW_DP_PER_MS = 0.0285f
        const val SPEED_SOMEWHAT_FAST_DP_PER_MS = 0.285f
        const val SPEED_FAST_DP_PER_MS = 1.4f
        const val RAPID_DECELERATION_FACTOR = 0.6f
        const val FORCE_PAUSE_TIMEOUT_MS = 300L
        const val MIN_DISPLACEMENT_DP = 40f
    }
}

/** Where the bottom-edge gesture began. */
enum class GestureOrigin {
    /** A normal app (or third-party launcher) is in the foreground. */
    APP,
    /** VibeLauncher is already resumed on the base Home screen. */
    HOME_IDLE,
    /** VibeLauncher is already resumed with an in-launcher layer (All apps / Ledger / Place) open. */
    HOME_LAYER_OPEN,
    /** VibeLauncher is already resumed showing Recents. */
    HOME_RECENTS,
    /** An activity is showing over the lockscreen (keyguard occluded, e.g. secure camera). */
    LOCKED_OCCLUDED,
}

/** Resolved outcome of a bottom-edge navigation gesture. */
enum class GestureTarget {
    HOME,
    RECENTS,
    QUICK_SWITCH_NEXT,
    QUICK_SWITCH_PREV,
    CANCEL_RETURN_TO_APP,
}

data class GestureReleaseInput(
    val origin: GestureOrigin,
    /** Horizontal displacement from ACTION_DOWN (positive = right). */
    val dxPx: Float,
    /** Vertical displacement from ACTION_DOWN (negative = upward). */
    val dyPx: Float,
    /** Horizontal release velocity in px/s (positive = right). */
    val velocityXPxPerSec: Float,
    /** Vertical release velocity in px/s (negative = upward). */
    val velocityYPxPerSec: Float,
    val isPaused: Boolean,
    val isCanceled: Boolean,
    val overviewAllowed: Boolean,
    val hasNextTask: Boolean,
    val hasPrevTask: Boolean,
    val density: Float,
    val displayHeightPx: Int,
)

/**
 * Classifies a bottom-edge gesture on release, matching AOSP QuickStep behavior
 * (`packages/apps/Launcher3/quickstep/src/com/android/quickstep/inputconsumers/OtherActivityInputConsumer.java`):
 *  - From APP:
 *      - Horizontal swipe along bottom bar (<= 15 deg from horizontal, or horizontal fling) -> Quick-switch
 *      - Swipe up and hold (motion pause) -> Recents
 *      - Swipe up (fling or sufficient upward drag without hold) -> Home
 *      - Downward fling / short drag / cancel -> Return to app
 *  - From HOME_IDLE (single unified launcher, zero WM transition):
 *      - Horizontal swipe right along bottom bar -> Quick-switch to most recent app (if any)
 *      - Swipe up and hold -> Recents (in-place inside MainActivity over the wallpaper scrim)
 *      - Quick swipe up -> Home (stay on Home, zero window shrink)
 *  - From HOME_LAYER_OPEN (All apps / Ledger / Place open):
 *      - Swipe up and hold -> Recents
 *      - Quick swipe up -> Home (close layer)
 *  - From HOME_RECENTS:
 *      - Swipe up -> Home (close Recents)
 *  - From LOCKED_OCCLUDED:
 *      - Swipe up -> Home (dismiss occluded activity back to lockscreen, never open Recents)
 */
object GestureClassifier {
    /** AOSP `OtherActivityInputConsumer.OVERVIEW_MIN_DEGREES = 15`. */
    const val QUICK_SWITCH_MAX_DEGREES = 15.0

    fun isHorizontalQuickSwitchAngle(dxPx: Float, dyPx: Float, touchSlopPx: Float): Boolean {
        val absX = abs(dxPx)
        val upY = max(0f, -dyPx)
        if (absX < touchSlopPx) return false
        val angleDeg = Math.toDegrees(atan2(upY.toDouble(), absX.toDouble()))
        return angleDeg <= QUICK_SWITCH_MAX_DEGREES
    }

    fun hasPassedSlop(dxPx: Float, dyPx: Float, touchSlopPx: Float): Boolean =
        hypot(dxPx.toDouble(), dyPx.toDouble()) >= touchSlopPx.toDouble()

    fun classifyRelease(input: GestureReleaseInput): GestureTarget {
        if (input.isCanceled) {
            return when (input.origin) {
                GestureOrigin.APP, GestureOrigin.LOCKED_OCCLUDED -> GestureTarget.CANCEL_RETURN_TO_APP
                GestureOrigin.HOME_IDLE, GestureOrigin.HOME_LAYER_OPEN -> GestureTarget.HOME
                GestureOrigin.HOME_RECENTS -> GestureTarget.RECENTS
            }
        }

        val flingThresholdPxPerSec = 500f * input.density
        val quickSwitchMinDxPx = 40f * input.density
        val homeCommitMinUpPx = min(96f * input.density, input.displayHeightPx * 0.14f)
        val upDisp = -input.dyPx
        val absDx = abs(input.dxPx)
        val absVx = abs(input.velocityXPxPerSec)
        val absVy = abs(input.velocityYPxPerSec)
        val isHorizontalFling = absVx >= flingThresholdPxPerSec && absVx > absVy * 1.25f
        val isVerticalUpFling =
            input.velocityYPxPerSec <= -flingThresholdPxPerSec && absVy >= absVx
        val isVerticalDownFling =
            input.velocityYPxPerSec >= flingThresholdPxPerSec && absVy >= absVx
        val isHorizontalDrag =
            absDx >= quickSwitchMinDxPx &&
                isHorizontalQuickSwitchAngle(input.dxPx, input.dyPx, quickSwitchMinDxPx * 0.5f)

        return when (input.origin) {
            GestureOrigin.LOCKED_OCCLUDED -> {
                if (isVerticalDownFling) {
                    GestureTarget.CANCEL_RETURN_TO_APP
                } else if (isVerticalUpFling || upDisp >= homeCommitMinUpPx) {
                    GestureTarget.HOME
                } else {
                    GestureTarget.CANCEL_RETURN_TO_APP
                }
            }

            GestureOrigin.HOME_RECENTS -> {
                if (isVerticalUpFling || upDisp >= homeCommitMinUpPx) {
                    GestureTarget.HOME
                } else {
                    GestureTarget.RECENTS
                }
            }

            GestureOrigin.HOME_IDLE, GestureOrigin.HOME_LAYER_OPEN -> {
                if (input.origin == GestureOrigin.HOME_IDLE &&
                    (isHorizontalFling || isHorizontalDrag)
                ) {
                    val swipingRight =
                        if (isHorizontalFling) input.velocityXPxPerSec > 0f else input.dxPx > 0f
                    if (swipingRight && input.hasNextTask) {
                        return GestureTarget.QUICK_SWITCH_NEXT
                    }
                }
                // AOSP AbsSwipeUpHandler: a release after a pause is never a fling
                // (`isFling = mGestureStarted && !mIsMotionPaused`), so it goes to Recents.
                if (input.isPaused && input.overviewAllowed) {
                    GestureTarget.RECENTS
                } else {
                    // Quick swipe up on Home stays on Home (or closes open Home layer), never
                    // starting a WM transition or shrinking the Home window.
                    GestureTarget.HOME
                }
            }

            GestureOrigin.APP -> {
                if ((isHorizontalFling || isHorizontalDrag) && !input.isPaused) {
                    val swipingRight =
                        if (isHorizontalFling) input.velocityXPxPerSec > 0f else input.dxPx > 0f
                    return if (swipingRight && input.hasNextTask) {
                        GestureTarget.QUICK_SWITCH_NEXT
                    } else if (!swipingRight && input.hasPrevTask) {
                        GestureTarget.QUICK_SWITCH_PREV
                    } else {
                        GestureTarget.CANCEL_RETURN_TO_APP
                    }
                }
                // AOSP AbsSwipeUpHandler: a release after a pause is never a fling
                // (`isFling = mGestureStarted && !mIsMotionPaused`), so it goes to Recents.
                if (input.isPaused && input.overviewAllowed) {
                    return GestureTarget.RECENTS
                }
                if (isVerticalDownFling) {
                    return GestureTarget.CANCEL_RETURN_TO_APP
                }
                if (isVerticalUpFling || upDisp >= homeCommitMinUpPx) {
                    return GestureTarget.HOME
                }
                GestureTarget.CANCEL_RETURN_TO_APP
            }
        }
    }
}

/** Live surface transform applied to the closing app leash during a bottom-edge drag. */
data class AppWindowTransform(
    val scale: Float,
    val translateX: Float,
    val translateY: Float,
    val cornerRadiusPx: Float,
    val alpha: Float,
)

/** Pure transform math for the closing app window leash during swipe-up / quick-switch. */
object AppWindowTransformSpec {
    private const val MIN_DRAG_SCALE = 0.56f
    private const val HORIZONTAL_FOLLOW_FACTOR = 0.85f
    private const val VERTICAL_DRAG_SPAN_FRACTION = 0.55f

    /**
     * Computes live transform for the closing app leash as the user drags `(dxPx, dyPx)` from
     * the bottom edge. Keeps the scaled app centered horizontally around the finger while smoothly
     * shrinking from `1.0f` to `MIN_DRAG_SCALE`.
     */
    fun computeDragTransform(
        dxPx: Float,
        dyPx: Float,
        displayWidthPx: Int,
        displayHeightPx: Int,
        startCornerRadiusPx: Float,
        cardCornerRadiusPx: Float,
    ): AppWindowTransform {
        val w = displayWidthPx.coerceAtLeast(1).toFloat()
        val h = displayHeightPx.coerceAtLeast(1).toFloat()
        val up = max(0f, -dyPx)
        val rawProgress = up / (h * VERTICAL_DRAG_SPAN_FRACTION)
        // Smooth rubber-band past 1.0 so pulling high never inverts scale.
        val progress =
            if (rawProgress <= 1f) rawProgress
            else 1f + (1f - 1f / (1f + (rawProgress - 1f))) * 0.15f

        val scale = (1f - (1f - MIN_DRAG_SCALE) * progress).coerceIn(0.45f, 1f)
        val scaledW = w * scale
        val scaledH = h * scale
        val centerOffsetX = (w - scaledW) * 0.5f + dxPx * HORIZONTAL_FOLLOW_FACTOR
        // Anchor bottom edge near finger lift while keeping top inside screen.
        val bottomLift = min(up * 0.65f, h * 0.42f)
        val topY = (h - scaledH) - bottomLift
        val cornerT = rawProgress.coerceIn(0f, 1f)
        val cornerRadius = startCornerRadiusPx + (cardCornerRadiusPx - startCornerRadiusPx) * cornerT

        return AppWindowTransform(
            scale = scale,
            translateX = centerOffsetX,
            translateY = topY,
            cornerRadiusPx = cornerRadius,
            alpha = 1f,
        )
    }

    /** Linear interpolation between two [AppWindowTransform] states for settle animations. */
    fun lerp(start: AppWindowTransform, end: AppWindowTransform, fraction: Float): AppWindowTransform {
        val t = fraction.coerceIn(0f, 1f)
        return AppWindowTransform(
            scale = start.scale + (end.scale - start.scale) * t,
            translateX = start.translateX + (end.translateX - start.translateX) * t,
            translateY = start.translateY + (end.translateY - start.translateY) * t,
            cornerRadiusPx = start.cornerRadiusPx + (end.cornerRadiusPx - start.cornerRadiusPx) * t,
            alpha = start.alpha + (end.alpha - start.alpha) * t,
        )
    }

    /** End transform when settling an app window cleanly into VibeLauncher Home. */
    fun homeSettleEndTransform(
        displayWidthPx: Int,
        displayHeightPx: Int,
        cardCornerRadiusPx: Float,
    ): AppWindowTransform {
        val w = displayWidthPx.coerceAtLeast(1).toFloat()
        val h = displayHeightPx.coerceAtLeast(1).toFloat()
        val endScale = 0.34f
        return AppWindowTransform(
            scale = endScale,
            translateX = (w - w * endScale) * 0.5f,
            translateY = h * 0.52f,
            cornerRadiusPx = cardCornerRadiusPx * 1.4f,
            alpha = 0f,
        )
    }

    /** End transform when settling back to the fullscreen app (gesture cancelled). */
    fun fullscreenTransform(displayCornerRadiusPx: Float): AppWindowTransform =
        AppWindowTransform(
            scale = 1f,
            translateX = 0f,
            translateY = 0f,
            cornerRadiusPx = displayCornerRadiusPx,
            alpha = 1f,
        )

    /** End transform when landing the pausing app leash into the centered Recents card. */
    fun recentsCardEndTransform(
        displayWidthPx: Int,
        displayHeightPx: Int,
        cardCornerRadiusPx: Float,
    ): AppWindowTransform {
        val w = displayWidthPx.coerceAtLeast(1).toFloat()
        val h = displayHeightPx.coerceAtLeast(1).toFloat()
        val cardScale = 0.66f
        val scaledW = w * cardScale
        val scaledH = h * cardScale
        return AppWindowTransform(
            scale = cardScale,
            translateX = (w - scaledW) * 0.5f,
            translateY = (h - scaledH) * 0.48f,
            cornerRadiusPx = cardCornerRadiusPx,
            alpha = 0f,
        )
    }
}
