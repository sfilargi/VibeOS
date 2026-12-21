/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.navbar

import org.vibeos.launcher.quickstep.NavBarMode

/**
 * Pure-Kotlin specification for the phone navigation bar window geometry, provided insets,
 * visibility policy, touchability policy, and 3-button layout ordering.
 *
 * Intentionally free of `android.*` dependencies so every rule is verified both by pure-JVM
 * host tests (`./vos test`) and Robolectric Android tests.
 *
 * References:
 *  - AOSP Launcher3 phone taskbar mode:
 *      - `packages/apps/Launcher3/quickstep/src/com/android/launcher3/taskbar/TaskbarActivityContext.java:956-1054, 1785-1792`
 *      - `packages/apps/Launcher3/quickstep/src/com/android/launcher3/taskbar/TaskbarInsetsController.kt:143-187, 268-369, 449-546`
 *      - `packages/apps/Launcher3/quickstep/src/com/android/launcher3/taskbar/TaskbarStashController.java:391-395, 696-775`
 *      - `packages/apps/Launcher3/quickstep/src/com/android/launcher3/taskbar/NavbarButtonsViewController.java:370-374, 535-610, 703-752`
 *      - `packages/apps/Launcher3/quickstep/src/com/android/launcher3/taskbar/navbutton/{AbstractNavButtonLayoutter,PhonePortraitNavLayoutter,PhoneLandscapeNavLayoutter,PhoneSeascapeNavLayoutter}.kt`
 *  - AOSP Launcher3 & SystemUI gesture handle geometry:
 *      - `packages/apps/Launcher3/quickstep/res/values/dimens.xml:396, 420` (`navigation_home_handle_width = 108dp`, `taskbar_stashed_handle_height = 4dp`)
 *      - `packages/apps/Launcher3/quickstep/src/com/android/launcher3/taskbar/StashedHandleViewController.java:168-179` (vertically centered in stashed bar)
 *      - `frameworks/base/packages/SystemUI/res/values/dimens.xml:31-34` (`navigation_handle_radius = 2dp`, `navigation_handle_bottom = 10dp`)
 */
object NavBarStockConstants {
    // AOSP Launcher3 / SystemUI gesture handle geometry (dp).
    const val HANDLE_WIDTH_PORTRAIT_DP = 108f
    const val HANDLE_WIDTH_LANDSCAPE_DP = 108f
    const val HANDLE_HEIGHT_DP = 4f
    const val HANDLE_RADIUS_DP = 2f
    const val HANDLE_BOTTOM_MARGIN_DP = 10f

    // VibeOS v5 gesture handle colors (cream 60% matching HomeBar on dark, dark on light).
    const val HANDLE_LIGHT_COLOR_ARGB = 0x99F4ECDB.toInt()
    const val HANDLE_DARK_COLOR_ARGB = 0x80000000.toInt()
    const val HANDLE_COLOR_ANIM_DURATION_MS = 120L

    // VibeOS v5 3-button nav icon colors (cream on dark, dark on light).
    const val NAV_ICON_LIGHT_COLOR_ARGB = 0xFFF4ECDB.toInt()
    const val NAV_ICON_DARK_COLOR_ARGB = 0x99000000.toInt()

    // Launcher3 3-button interaction constants.
    const val SCREEN_PIN_LONG_PRESS_THRESHOLD_MS = 200L
    const val SCREEN_PIN_LONG_PRESS_RESET_MS = 300L
    const val PREDICTIVE_BACK_TIMEOUT_MS = 100L
    const val AUTODIM_TIMEOUT_MS = 2250L

    // LayoutParams.MATCH_PARENT.
    const val MATCH_PARENT = -1

    // Surface.ROTATION_* values.
    const val ROTATION_0 = 0
    const val ROTATION_90 = 1
    const val ROTATION_180 = 2
    const val ROTATION_270 = 3

    // Window title matching Launcher3 TaskbarActivityContext.WINDOW_TITLE.
    const val WINDOW_TITLE = "Taskbar"
}

/** Edge gravity for the phone navigation bar window. */
enum class NavBarGravity {
    BOTTOM,
    START,
    END,
}

/** Pixel insets on all four screen edges, mirroring `android.graphics.Insets`. */
data class NavBarEdgeInsets(
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
) {
    companion object {
        val NONE = NavBarEdgeInsets(0, 0, 0, 0)
    }
}

/**
 * Resolved framework navigation bar pixel dimensions for a display/overlay state.
 *
 * Example at 480 dpi (density 3.0):
 *  - Gesture mode: `stashedHeightPx = 72` (24 dp), `navigationBarFrameHeightPx = 144` (48 dp),
 *    `navigationBarGestureHeightPx = 96` (32 dp).
 *  - 3-button mode: `stashedHeightPx = 72` (24 dp), `navigationBarFrameHeightPx = 144` (48 dp),
 *    `navigationBarGestureHeightPx = 144` (48 dp).
 */
data class NavBarDimensionsPx(
    val stashedHeightPx: Int,
    val navigationBarFrameHeightPx: Int,
    val navigationBarGestureHeightPx: Int,
    val leftEdgeSensitivityPx: Int = 0,
    val rightEdgeSensitivityPx: Int = 0,
)

/** Window dimensions and gravity for a single display rotation. */
data class NavBarRotationWindowSpec(
    val rotation: Int,
    val widthPx: Int,
    val heightPx: Int,
    val gravity: NavBarGravity,
)

/**
 * Provided insets computed for a single rotation, matching the 5 `InsetsFrameProvider` entries
 * in `TaskbarInsetsController.kt:268-328`:
 *  0. `navigationBars` (index 0)
 *  1. `tappableElement` (index 0)
 *  2. `mandatorySystemGestures` (index 0)
 *  3. `systemGestures` (index 0, SOURCE_DISPLAY, left edge)
 *  4. `systemGestures` (index 1, SOURCE_DISPLAY, right edge)
 */
data class NavBarRotationInsetsSpec(
    val rotation: Int,
    val navigationBars: NavBarEdgeInsets,
    val navigationBarsSuppressScrim: Boolean,
    val navigationBarsAnimateResizing: Boolean,
    val tappableElement: NavBarEdgeInsets,
    val mandatorySystemGestures: NavBarEdgeInsets,
    val systemGesturesLeft: NavBarEdgeInsets,
    val systemGesturesRight: NavBarEdgeInsets,
)

/** Computes phone navbar window geometry and provided insets per nav mode and rotation. */
object PhoneNavBarLayoutSpec {

    fun isThreeButtonMode(navBarMode: Int): Boolean = navBarMode == NavBarMode.THREE_BUTTON

    /**
     * Default non-fullscreen window thickness in px, matching
     * `TaskbarActivityContext.getDefaultTaskbarWindowSize()` (`TaskbarActivityContext.java:1785-1792`).
     */
    fun windowSizePx(navBarMode: Int, dims: NavBarDimensionsPx): Int =
        if (isThreeButtonMode(navBarMode)) dims.navigationBarFrameHeightPx else dims.stashedHeightPx

    /**
     * Content height reported for `navigationBars` inset, matching
     * `TaskbarStashController.getContentHeightToReportToApps()` (`TaskbarStashController.java:696-750`).
     */
    fun contentHeightToReportPx(navBarMode: Int, dims: NavBarDimensionsPx): Int =
        if (isThreeButtonMode(navBarMode)) dims.navigationBarFrameHeightPx else dims.stashedHeightPx

    /**
     * Tappable height reported for `tappableElement` inset, matching
     * `TaskbarStashController.getTappableHeightToReportToApps()` (`TaskbarStashController.java:768-771`).
     */
    fun tappableHeightToReportPx(navBarMode: Int, dims: NavBarDimensionsPx): Int {
        val contentHeight = contentHeightToReportPx(navBarMode, dims)
        return if (contentHeight <= dims.stashedHeightPx) 0 else contentHeight
    }

    /**
     * Window size & gravity for a specific `Surface.ROTATION_*`, matching
     * `TaskbarActivityContext.createAllWindowParams()` /
     * `populatePhoneButtonNavModeWindowLayoutParams()` (`TaskbarActivityContext.java:1004-1054`).
     */
    fun windowSpecForRotation(
        navBarMode: Int,
        rotation: Int,
        dims: NavBarDimensionsPx,
    ): NavBarRotationWindowSpec {
        val size = windowSizePx(navBarMode, dims)
        if (!isThreeButtonMode(navBarMode)) {
            return NavBarRotationWindowSpec(
                rotation = rotation,
                widthPx = NavBarStockConstants.MATCH_PARENT,
                heightPx = size,
                gravity = NavBarGravity.BOTTOM,
            )
        }
        return when (rotation) {
            NavBarStockConstants.ROTATION_90 -> NavBarRotationWindowSpec(
                rotation = rotation,
                widthPx = size,
                heightPx = NavBarStockConstants.MATCH_PARENT,
                gravity = NavBarGravity.END,
            )
            NavBarStockConstants.ROTATION_270 -> NavBarRotationWindowSpec(
                rotation = rotation,
                widthPx = size,
                heightPx = NavBarStockConstants.MATCH_PARENT,
                gravity = NavBarGravity.START,
            )
            else -> NavBarRotationWindowSpec(
                rotation = rotation,
                widthPx = NavBarStockConstants.MATCH_PARENT,
                heightPx = size,
                gravity = NavBarGravity.BOTTOM,
            )
        }
    }

    /**
     * Computes the 5 provided insets for a specific rotation and rotated display cutout safe insets,
     * matching `TaskbarInsetsController.kt:268-369`.
     */
    fun insetsSpecForRotation(
        navBarMode: Int,
        rotation: Int,
        dims: NavBarDimensionsPx,
        rotatedCutoutSafeInsets: NavBarEdgeInsets = NavBarEdgeInsets.NONE,
    ): NavBarRotationInsetsSpec {
        val isThreeButton = isThreeButtonMode(navBarMode)
        val isGesture = !isThreeButton
        val windowSpec = windowSpecForRotation(navBarMode, rotation, dims)
        val gravity = windowSpec.gravity

        val contentHeight = contentHeightToReportPx(navBarMode, dims)
        val tappableHeight = tappableHeightToReportPx(navBarMode, dims)
        val mandatoryHeight =
            if (isThreeButton) contentHeight else dims.navigationBarGestureHeightPx

        val navBars = insetsForGravityWithCutout(contentHeight, gravity, rotatedCutoutSafeInsets)
        val tappable = insetsForGravity(tappableHeight, gravity)
        val mandatory =
            insetsForGravityWithCutout(mandatoryHeight, gravity, rotatedCutoutSafeInsets)

        val leftSysGesture =
            if (isThreeButton) NavBarEdgeInsets.NONE
            else NavBarEdgeInsets(left = dims.leftEdgeSensitivityPx)
        val rightSysGesture =
            if (isThreeButton) NavBarEdgeInsets.NONE
            else NavBarEdgeInsets(right = dims.rightEdgeSensitivityPx)

        return NavBarRotationInsetsSpec(
            rotation = rotation,
            navigationBars = navBars,
            navigationBarsSuppressScrim = isGesture,
            navigationBarsAnimateResizing = isGesture,
            tappableElement = tappable,
            mandatorySystemGestures = mandatory,
            systemGesturesLeft = leftSysGesture,
            systemGesturesRight = rightSysGesture,
        )
    }

    fun insetsForGravity(inset: Int, gravity: NavBarGravity): NavBarEdgeInsets =
        when (gravity) {
            NavBarGravity.BOTTOM -> NavBarEdgeInsets(bottom = inset)
            NavBarGravity.START -> NavBarEdgeInsets(left = inset)
            NavBarGravity.END -> NavBarEdgeInsets(right = inset)
        }

    fun insetsForGravityWithCutout(
        inset: Int,
        gravity: NavBarGravity,
        cutout: NavBarEdgeInsets,
    ): NavBarEdgeInsets =
        when (gravity) {
            NavBarGravity.BOTTOM -> NavBarEdgeInsets(bottom = maxOf(inset, cutout.bottom))
            NavBarGravity.START -> NavBarEdgeInsets(left = maxOf(inset, cutout.left))
            NavBarGravity.END -> NavBarEdgeInsets(right = maxOf(inset, cutout.right))
        }
}

/**
 * Mirrors `QuickStepContract.SYSUI_STATE_*` bits relevant to phone navigation bar rendering and
 * lifecycle (`frameworks/base/packages/SystemUI/shared/src/com/android/systemui/shared/system/QuickStepContract.java:60-154`).
 */
object NavBarSysUiFlags {
    const val SCREEN_PINNING = 1L shl 0
    const val NAV_BAR_HIDDEN = 1L shl 1
    const val NOTIFICATION_PANEL_EXPANDED = 1L shl 2
    const val BOUNCER_SHOWING = 1L shl 3
    const val A11Y_BUTTON_CLICKABLE = 1L shl 4
    const val A11Y_BUTTON_LONG_CLICKABLE = 1L shl 5
    const val KEYGUARD_SHOWING = 1L shl 6
    const val OVERVIEW_DISABLED = 1L shl 7
    const val HOME_DISABLED = 1L shl 8
    const val KEYGUARD_OCCLUDED = 1L shl 9
    const val QUICK_SETTINGS_EXPANDED = 1L shl 11
    const val DISABLE_GESTURE_SPLIT_INVOCATION = 1L shl 12
    const val IME_VISIBLE = 1L shl 18
    const val IME_SWITCHER_BUTTON_VISIBLE = 1L shl 20
    const val DEVICE_DOZING = 1L shl 21
    const val BACK_DISABLED = 1L shl 22
    const val DEVICE_DREAMING = 1L shl 27
    const val NOTIFICATION_PANEL_VISIBLE = 1L shl 30
    const val BACK_DISMISS_IME = 1L shl 36
    const val NAVIGATION_BAR_DISABLED = 1L shl 37
}

/** Visibility state for phone navigation bar elements derived from SysUI flags and nav mode. */
data class NavBarUiVisibility(
    val windowEnabled: Boolean,
    val gestureHandleVisible: Boolean,
    val backButtonVisible: Boolean,
    val backButtonRotatedForIme: Boolean,
    val homeButtonVisible: Boolean,
    val recentsButtonVisible: Boolean,
    val imeSwitcherVisible: Boolean,
    val a11yButtonVisible: Boolean,
    val a11yButtonLongClickable: Boolean,
    val screenPinningActive: Boolean,
    val buttonsEnabled: Boolean,
    val touchableWholeFrame: Boolean,
)

/** Logical 3-button slot ordering. */
enum class ThreeButtonSlot {
    BACK,
    HOME,
    RECENTS,
}

/** Pure policy evaluation for phone navbar element visibility, touchability, and button ordering. */
object NavBarVisibilityPolicy {

    fun isNavBarWindowEnabled(sysuiFlags: Long): Boolean =
        (sysuiFlags and NavBarSysUiFlags.NAVIGATION_BAR_DISABLED) == 0L

    fun evaluate(
        navBarMode: Int,
        sysuiFlags: Long,
        imeDrawsImeNavBar: Boolean,
        isUserSetupComplete: Boolean = true,
        isUserUnlocked: Boolean = true,
    ): NavBarUiVisibility {
        val isThreeButton = navBarMode == NavBarMode.THREE_BUTTON
        val isGesture = !isThreeButton
        val windowEnabled = isNavBarWindowEnabled(sysuiFlags)

        val keyguardShowing = (sysuiFlags and NavBarSysUiFlags.KEYGUARD_SHOWING) != 0L
        val keyguardOccluded = (sysuiFlags and NavBarSysUiFlags.KEYGUARD_OCCLUDED) != 0L
        val bouncerShowing = (sysuiFlags and NavBarSysUiFlags.BOUNCER_SHOWING) != 0L
        val dozing = (sysuiFlags and NavBarSysUiFlags.DEVICE_DOZING) != 0L
        val dreaming = (sysuiFlags and NavBarSysUiFlags.DEVICE_DREAMING) != 0L
        val homeDisabled = (sysuiFlags and NavBarSysUiFlags.HOME_DISABLED) != 0L
        val backDisabled = (sysuiFlags and NavBarSysUiFlags.BACK_DISABLED) != 0L
        val recentsDisabled = (sysuiFlags and NavBarSysUiFlags.OVERVIEW_DISABLED) != 0L
        val imeVisible = (sysuiFlags and NavBarSysUiFlags.IME_VISIBLE) != 0L
        val backDismissIme = (sysuiFlags and NavBarSysUiFlags.BACK_DISMISS_IME) != 0L
        val imeSwitcherFlag = (sysuiFlags and NavBarSysUiFlags.IME_SWITCHER_BUTTON_VISIBLE) != 0L
        val a11yVisible = (sysuiFlags and NavBarSysUiFlags.A11Y_BUTTON_CLICKABLE) != 0L
        val a11yLongClickable = (sysuiFlags and NavBarSysUiFlags.A11Y_BUTTON_LONG_CLICKABLE) != 0L
        val screenPinning = (sysuiFlags and NavBarSysUiFlags.SCREEN_PINNING) != 0L
        val shadeExpanded =
            (sysuiFlags and NavBarSysUiFlags.NOTIFICATION_PANEL_VISIBLE) != 0L ||
                (sysuiFlags and NavBarSysUiFlags.NOTIFICATION_PANEL_EXPANDED) != 0L ||
                (sysuiFlags and NavBarSysUiFlags.QUICK_SETTINGS_EXPANDED) != 0L
        val splitAnimRunning =
            (sysuiFlags and NavBarSysUiFlags.DISABLE_GESTURE_SPLIT_INVOCATION) != 0L

        val keyguardVisible = keyguardShowing || keyguardOccluded || dozing
        val onlyBackForBouncer = bouncerShowing && keyguardShowing

        // Gesture handle visibility (StashedHandleViewController.java:155-156, 361-364).
        val gestureHandleVisible = windowEnabled && isGesture && !homeDisabled && !dreaming && !dozing

        // 3-button back visibility (NavbarButtonsViewController.java:536-547).
        val showingBackOnKeyguard = !keyguardVisible || onlyBackForBouncer || keyguardOccluded
        val backVisible = windowEnabled &&
            !backDisabled &&
            (!isGesture || !isUserSetupComplete) &&
            showingBackOnKeyguard &&
            !(imeDrawsImeNavBar && imeVisible && !isUserSetupComplete)

        // 3-button home visibility (NavbarButtonsViewController.java:703-709).
        val homeVisible = windowEnabled &&
            isThreeButton &&
            (!keyguardVisible || keyguardOccluded) &&
            !homeDisabled &&
            isUserUnlocked

        // 3-button recents visibility (NavbarButtonsViewController.java:599-603).
        val recentsVisible = windowEnabled &&
            isThreeButton &&
            !keyguardVisible &&
            !recentsDisabled

        // IME switcher visibility (NavbarButtonsViewController.java:359-373):
        // Only rendered by navbar when IME does not draw its own nav bar, and A11y takes precedence
        // in phone mode when both overlap.
        val imeSwitcherVisible = windowEnabled &&
            !imeDrawsImeNavBar &&
            imeSwitcherFlag &&
            !a11yVisible

        val a11yShown = windowEnabled && isThreeButton && a11yVisible

        // Touchability (TaskbarInsetsController.kt:449-461):
        // Phone 3-button mode takes whole frame touches (when setup complete, shade not expanded,
        // and not overridden by IME rendering nav buttons). Gesture mode uses TOUCHABLE_INSETS_REGION
        // (empty region unless a contextual button is visible) so taps pass through to apps/IME.
        val touchableWholeFrame = windowEnabled &&
            isThreeButton &&
            isUserSetupComplete &&
            !shadeExpanded &&
            (!imeVisible || !imeDrawsImeNavBar)

        return NavBarUiVisibility(
            windowEnabled = windowEnabled,
            gestureHandleVisible = gestureHandleVisible,
            backButtonVisible = backVisible,
            backButtonRotatedForIme = backDismissIme,
            homeButtonVisible = homeVisible,
            recentsButtonVisible = recentsVisible,
            imeSwitcherVisible = imeSwitcherVisible,
            a11yButtonVisible = a11yShown,
            a11yButtonLongClickable = a11yLongClickable,
            screenPinningActive = screenPinning,
            buttonsEnabled = !splitAnimRunning,
            touchableWholeFrame = touchableWholeFrame,
        )
    }

    /**
     * Resolves 3-button order (start-to-end in portrait, top-to-bottom in landscape/seascape),
     * matching `AbstractNavButtonLayoutter.kt:128-155`, `PhoneLandscapeNavLayoutter.kt:121-127`,
     * and `PhoneSeascapeNavLayoutter.kt:56-59`.
     */
    fun threeButtonOrder(
        rotation: Int,
        flipBySetting: Boolean,
        isRtl: Boolean,
    ): List<ThreeButtonSlot> {
        val flipped = when (rotation) {
            NavBarStockConstants.ROTATION_90 -> !(flipBySetting xor isRtl)
            NavBarStockConstants.ROTATION_270 -> flipBySetting xor isRtl
            else -> flipBySetting
        }
        return if (flipped) {
            listOf(ThreeButtonSlot.RECENTS, ThreeButtonSlot.HOME, ThreeButtonSlot.BACK)
        } else {
            listOf(ThreeButtonSlot.BACK, ThreeButtonSlot.HOME, ThreeButtonSlot.RECENTS)
        }
    }
}
