/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.navbar

import android.content.Context
import android.content.res.Resources
import android.graphics.Insets
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Display
import android.view.DisplayInfo
import android.view.Gravity
import android.view.InsetsFrameProvider
import android.view.InsetsFrameProvider.SOURCE_DISPLAY
import android.view.InsetsSource.FLAG_ANIMATE_RESIZING
import android.view.InsetsSource.FLAG_SUPPRESS_SCRIM
import android.view.Surface
import android.view.WindowInsets.Type.mandatorySystemGestures
import android.view.WindowInsets.Type.navigationBars
import android.view.WindowInsets.Type.systemGestures
import android.view.WindowInsets.Type.tappableElement
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
import android.view.WindowManager.LayoutParams.FLAG_SLIPPERY
import android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
import android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
import android.view.WindowManager.LayoutParams.PRIVATE_FLAG_NO_MOVE_ANIMATION
import android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
import android.view.WindowManager.LayoutParams.TYPE_NAVIGATION_BAR
import org.vibeos.launcher.lib.R

/**
 * Builds [WindowManager.LayoutParams] (with `paramsForRotation` and `providedInsets`) for the
 * phone navigation bar window, matching AOSP Launcher3:
 *  - `TaskbarActivityContext.java:956-1054`
 *  - `TaskbarInsetsController.kt:143-187, 268-369`
 */
object PhoneNavBarWindowParams {

    const val INDEX_LEFT = 0
    const val INDEX_RIGHT = 1

    /**
     * Resolves framework navigation bar dimensions from [resources], matching
     * `TaskbarStashController.java:391-395`, `TaskbarActivityContext.java:1788-1792`,
     * and `TaskbarInsetsController.kt:303-307`.
     */
    fun resolveDimensions(
        resources: Resources,
        leftEdgeSensitivityPx: Int = 0,
        rightEdgeSensitivityPx: Int = 0,
    ): NavBarDimensionsPx {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val stashedHeight = getFrameworkDimenPx(
            resources,
            "taskbar_stashed_size",
            fallback = (24f * density).toInt(),
        )
        val frameHeight = getFrameworkDimenPx(
            resources,
            "navigation_bar_frame_height",
            fallback = getFrameworkDimenPx(
                resources,
                "navigation_bar_height",
                fallback = (48f * density).toInt(),
            ),
        )
        val gestureHeight = getFrameworkDimenPx(
            resources,
            "navigation_bar_gesture_height",
            fallback = frameHeight,
        )
        return NavBarDimensionsPx(
            stashedHeightPx = stashedHeight,
            navigationBarFrameHeightPx = frameHeight,
            navigationBarGestureHeightPx = gestureHeight,
            leftEdgeSensitivityPx = leftEdgeSensitivityPx,
            rightEdgeSensitivityPx = rightEdgeSensitivityPx,
        )
    }

    /**
     * Reads `com.android.internal.R.bool.config_imeDrawsImeNavBar`, matching
     * `TaskbarFeatureEvaluator.kt:57-61`.
     */
    fun resolveImeDrawsImeNavBar(resources: Resources): Boolean {
        val id = resources.getIdentifier("config_imeDrawsImeNavBar", "bool", "android")
        return if (id != 0) resources.getBoolean(id) else false
    }

    /**
     * Creates a complete [WindowManager.LayoutParams] for `TYPE_NAVIGATION_BAR` including
     * `paramsForRotation` (ROTATION_0..ROTATION_270) and the 5 `providedInsets` providers.
     *
     * Callers MUST pass the same [insetsOwner] `IBinder` across subsequent `updateViewLayout`
     * calls on the same attached window, as WMS enforces `InsetsFrameProvider.idEquals`
     * (`WindowManagerService.java:2718`).
     */
    fun create(
        context: Context,
        insetsOwner: IBinder,
        navBarMode: Int,
        dims: NavBarDimensionsPx,
        display: Display? = context.display,
        isRunningInTestHarness: Boolean = false,
    ): WindowManager.LayoutParams {
        val currentRotation = display?.rotation ?: Surface.ROTATION_0
        val baseSize = PhoneNavBarLayoutSpec.windowSizePx(navBarMode, dims)

        val rootLp = createSingleLayoutParams(
            context = context,
            baseSize = baseSize,
            isRunningInTestHarness = isRunningInTestHarness,
        )

        val paramsForRotation = Array(4) { rot ->
            val rotLp = createSingleLayoutParams(
                context = context,
                baseSize = baseSize,
                isRunningInTestHarness = isRunningInTestHarness,
            )
            val rotSpec = PhoneNavBarLayoutSpec.windowSpecForRotation(navBarMode, rot, dims)
            rotLp.width = rotSpec.widthPx
            rotLp.height = rotSpec.heightPx
            rotLp.gravity = rotSpec.gravity.toAndroidGravity()

            val cutout = rotatedCutoutSafeInsets(display, rot)
            val insetsSpec = PhoneNavBarLayoutSpec.insetsSpecForRotation(
                navBarMode = navBarMode,
                rotation = rot,
                dims = dims,
                rotatedCutoutSafeInsets = cutout,
            )
            rotLp.providedInsets = buildProvidedInsets(insetsOwner, insetsSpec)
            rotLp
        }
        rootLp.paramsForRotation = paramsForRotation

        val currentParams = paramsForRotation[currentRotation.coerceIn(0, 3)]
        rootLp.width = currentParams.width
        rootLp.height = currentParams.height
        rootLp.gravity = currentParams.gravity

        val currentCutout = rotatedCutoutSafeInsets(display, currentRotation)
        val currentInsetsSpec = PhoneNavBarLayoutSpec.insetsSpecForRotation(
            navBarMode = navBarMode,
            rotation = currentRotation,
            dims = dims,
            rotatedCutoutSafeInsets = currentCutout,
        )
        rootLp.providedInsets = buildProvidedInsets(insetsOwner, currentInsetsSpec)
        return rootLp
    }

    private fun createSingleLayoutParams(
        context: Context,
        baseSize: Int,
        isRunningInTestHarness: Boolean,
    ): WindowManager.LayoutParams {
        // Matches TaskbarActivityContext.createDefaultWindowLayoutParams() (:956-998)
        // with enable_global_keyboard_window_navigation=false (default in AOSP 17).
        var flags = FLAG_NOT_FOCUSABLE or FLAG_SLIPPERY or FLAG_NOT_TOUCH_MODAL
        if (!isRunningInTestHarness) {
            flags = flags or FLAG_WATCH_OUTSIDE_TOUCH
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            baseSize,
            TYPE_NAVIGATION_BAR,
            flags,
            PixelFormat.TRANSLUCENT,
        )
        lp.title = NavBarStockConstants.WINDOW_TITLE
        lp.packageName = context.packageName
        lp.gravity = Gravity.BOTTOM
        lp.fitInsetsTypes = 0
        lp.receiveInsetsIgnoringZOrder = true
        lp.softInputMode = SOFT_INPUT_ADJUST_NOTHING
        lp.layoutInDisplayCutoutMode = LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        lp.privateFlags = PRIVATE_FLAG_NO_MOVE_ANIMATION
        lp.accessibilityTitle = context.getString(R.string.navbar_phone_a11y_title)
        return lp
    }

    private fun buildProvidedInsets(
        insetsOwner: IBinder,
        spec: NavBarRotationInsetsSpec,
    ): Array<InsetsFrameProvider> {
        val navBarFlags =
            (if (spec.navigationBarsSuppressScrim) FLAG_SUPPRESS_SCRIM else 0) or
                (if (spec.navigationBarsAnimateResizing) FLAG_ANIMATE_RESIZING else 0)
        return arrayOf(
            InsetsFrameProvider(insetsOwner, 0, navigationBars())
                .setFlags(navBarFlags, FLAG_SUPPRESS_SCRIM or FLAG_ANIMATE_RESIZING)
                .setInsetsSize(spec.navigationBars.toAndroidInsets()),
            InsetsFrameProvider(insetsOwner, 0, tappableElement())
                .setInsetsSize(spec.tappableElement.toAndroidInsets()),
            InsetsFrameProvider(insetsOwner, 0, mandatorySystemGestures())
                .setInsetsSize(spec.mandatorySystemGestures.toAndroidInsets()),
            InsetsFrameProvider(insetsOwner, INDEX_LEFT, systemGestures())
                .setSource(SOURCE_DISPLAY)
                .setInsetsSize(spec.systemGesturesLeft.toAndroidInsets()),
            InsetsFrameProvider(insetsOwner, INDEX_RIGHT, systemGestures())
                .setSource(SOURCE_DISPLAY)
                .setInsetsSize(spec.systemGesturesRight.toAndroidInsets()),
        )
    }

    private fun rotatedCutoutSafeInsets(display: Display?, targetRotation: Int): NavBarEdgeInsets {
        val d = display ?: return NavBarEdgeInsets.NONE
        val cutout = d.cutout ?: return NavBarEdgeInsets.NONE
        val currentRotation = d.rotation
        val info = DisplayInfo()
        d.getDisplayInfo(info)
        if (info.logicalWidth <= 0 || info.logicalHeight <= 0) {
            return NavBarEdgeInsets(
                left = cutout.safeInsetLeft,
                top = cutout.safeInsetTop,
                right = cutout.safeInsetRight,
                bottom = cutout.safeInsetBottom,
            )
        }
        val rotated = cutout.getRotated(
            info.logicalWidth,
            info.logicalHeight,
            currentRotation,
            targetRotation,
        )
        return NavBarEdgeInsets(
            left = rotated.safeInsetLeft,
            top = rotated.safeInsetTop,
            right = rotated.safeInsetRight,
            bottom = rotated.safeInsetBottom,
        )
    }

    private fun getFrameworkDimenPx(res: Resources, name: String, fallback: Int): Int {
        val id = res.getIdentifier(name, "dimen", "android")
        return if (id != 0) res.getDimensionPixelSize(id) else fallback
    }

    private fun NavBarGravity.toAndroidGravity(): Int = when (this) {
        NavBarGravity.BOTTOM -> Gravity.BOTTOM
        NavBarGravity.START -> Gravity.START
        NavBarGravity.END -> Gravity.END
    }

    private fun NavBarEdgeInsets.toAndroidInsets(): Insets =
        Insets.of(left, top, right, bottom)
}
