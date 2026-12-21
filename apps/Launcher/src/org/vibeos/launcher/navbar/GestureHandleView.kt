/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.navbar

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import android.util.Property
import android.view.View
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import com.android.wm.shell.shared.handles.RegionSamplingHelper
import java.io.PrintWriter
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import org.vibeos.launcher.lib.R

/** Seam over [RegionSamplingHelper] so host Robolectric tests can verify sampling lifecycle. */
interface HandleLumaSampler {
    fun start(sampledRegion: Rect)
    fun stop()
    fun setWindowVisible(visible: Boolean)
    fun stopAndDestroy()
    fun dump(prefix: String, pw: PrintWriter)
}

/** Default platform implementation backed by WM Shell's [RegionSamplingHelper]. */
class PlatformHandleLumaSampler(
    sampledView: View,
    private val regionProvider: () -> Rect,
    private val onRegionDarknessChanged: (Boolean) -> Unit,
    bgExecutor: Executor = BG_EXECUTOR,
) : HandleLumaSampler {

    private val helper = RegionSamplingHelper(
        sampledView,
        object : RegionSamplingHelper.SamplingCallback {
            override fun onRegionDarknessChanged(isRegionDark: Boolean) {
                onRegionDarknessChanged(isRegionDark)
            }

            override fun getSampledRegion(sampledView: View): Rect = regionProvider()
        },
        sampledView.context.mainExecutor,
        bgExecutor,
    )

    override fun start(sampledRegion: Rect) = helper.start(sampledRegion)
    override fun stop() = helper.stop()
    override fun setWindowVisible(visible: Boolean) = helper.setWindowVisible(visible)
    override fun stopAndDestroy() = helper.stopAndDestroy()
    override fun dump(prefix: String, pw: PrintWriter) = helper.dump(prefix, pw)

    companion object {
        private val BG_EXECUTOR: Executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "NavBarLumaSampler").apply { isDaemon = true }
        }
    }
}

/**
 * Gesture navigation handle view and controller for phone mode.
 *
 * Visual geometry follows AOSP Launcher3 / SystemUI:
 *  - `packages/apps/Launcher3/quickstep/res/values/dimens.xml:396, 420` (width 108dp, height 4dp)
 *  - `frameworks/base/packages/SystemUI/res/values/dimens.xml:31-34` (radius 2dp)
 *  - `packages/apps/Launcher3/quickstep/src/com/android/launcher3/taskbar/StashedHandleViewController.java:168-179`
 *    (vertically centered in the stashed gesture bar, 120ms ARGB color animation, `setForceDarkAllowed(false)`).
 *
 * Colors use VibeOS v5 tokens (`navbar_handle_light_color` / `navbar_handle_dark_color`).
 * Sampling & visibility lifecycle follow AOSP Launcher3 `StashedHandleViewController.java:155-379`.
 */
class GestureHandleView(
    context: Context,
    private val samplerFactory: (
        View,
        () -> Rect,
        (Boolean) -> Unit,
    ) -> HandleLumaSampler = { view, regionProvider, onDarkness ->
        PlatformHandleLumaSampler(view, regionProvider, onDarkness)
    },
) : View(context) {

    @ColorInt
    private val lightHandleColor: Int =
        ContextCompat.getColor(context, R.color.navbar_handle_light_color)

    @ColorInt
    private val darkHandleColor: Int =
        ContextCompat.getColor(context, R.color.navbar_handle_dark_color)

    private val handleWidthPortraitPx: Int =
        resources.getDimensionPixelSize(R.dimen.navbar_handle_width_portrait)
    private val handleWidthLandscapePx: Int =
        resources.getDimensionPixelSize(R.dimen.navbar_handle_width_landscape)
    private val handleHeightPx: Int =
        resources.getDimensionPixelSize(R.dimen.navbar_handle_height)
    private val handleRadiusPx: Float =
        resources.getDimension(R.dimen.navbar_handle_radius)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handleBounds = Rect()
    private val handleDrawRect = RectF()
    private val sampledRegion = Rect()
    private val tmpLocation = IntArray(2)

    private var colorAnimator: ObjectAnimator? = null
    private var isRegionDark: Boolean? = null
    private var lumaSampler: HandleLumaSampler? = null

    private var isLumaSamplingEnabled: Boolean = false
    private var isAppTransitionPending: Boolean = false
    private var isNavBarHidden: Boolean = false
    private var isHandleAllowedVisible: Boolean = true
    private var isDestroyed: Boolean = false

    @ColorInt
    var currentHandleColor: Int = lightHandleColor
        private set

    init {
        isFocusable = false
        isClickable = false
        setWillNotDraw(false)
        setForceDarkAllowed(false)

        val initialDark = readSavedRegionDark()
        updateHandleColor(isRegionDark = initialDark, animate = false)
        lumaSampler = try {
            samplerFactory(this, ::getSampledRegion, ::onLumaSampledDarknessChanged)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to create HandleLumaSampler", e)
            null
        }
    }

    fun getHandleBounds(out: Rect) {
        out.set(handleBounds)
    }

    fun getSampledRegion(): Rect = sampledRegion

    fun onNavigationBarLumaSamplingEnabled(enable: Boolean) {
        isLumaSamplingEnabled = enable
        updateSamplingState()
    }

    fun setAppTransitionPending(pending: Boolean) {
        isAppTransitionPending = pending
        updateSamplingState()
    }

    fun onDarkIntensityChanged(darkIntensity: Float) {
        // When luma sampling is disabled (e.g. launcher home or before SystemUI enables sampling),
        // mirror SystemUI's LightBarTransitionsController dark intensity so contrast stays accurate.
        if (!isLumaSamplingEnabled) {
            val regionDark = darkIntensity < 0.5f
            updateHandleColor(isRegionDark = regionDark, animate = isAttachedToWindow)
        }
    }

    fun applyVisibility(handleVisible: Boolean, navBarHidden: Boolean) {
        isHandleAllowedVisible = handleVisible
        isNavBarHidden = navBarHidden
        visibility = if (handleVisible) VISIBLE else INVISIBLE
        updateSamplingState()
    }

    fun updateHandleColor(isRegionDark: Boolean, animate: Boolean) {
        if (this.isRegionDark != null && this.isRegionDark == isRegionDark) {
            return
        }
        this.isRegionDark = isRegionDark
        val targetColor = if (isRegionDark) lightHandleColor else darkHandleColor
        colorAnimator?.cancel()
        colorAnimator = null
        if (animate && isAttachedToWindow) {
            colorAnimator = ObjectAnimator.ofArgb(this, HANDLE_COLOR_PROPERTY, targetColor).apply {
                duration = NavBarStockConstants.HANDLE_COLOR_ANIM_DURATION_MS
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        colorAnimator = null
                    }
                })
                start()
            }
        } else {
            setHandlePaintColor(targetColor)
        }
    }

    fun onDestroy() {
        isDestroyed = true
        colorAnimator?.cancel()
        colorAnimator = null
        lumaSampler?.stopAndDestroy()
        lumaSampler = null
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        recomputeHandleBounds()
        if (changed) {
            updateSamplingState()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (handleBounds.isEmpty) {
            recomputeHandleBounds()
        }
        if (handleBounds.isEmpty) return
        handleDrawRect.set(handleBounds)
        canvas.drawRoundRect(handleDrawRect, handleRadiusPx, handleRadiusPx, paint)
    }

    fun dump(prefix: String, pw: PrintWriter) {
        pw.println("${prefix}GestureHandleView:")
        pw.println("$prefix  visible=${visibility == VISIBLE} handleBounds=$handleBounds sampledRegion=$sampledRegion")
        pw.println("$prefix  isRegionDark=$isRegionDark color=#${Integer.toHexString(currentHandleColor)}")
        pw.println("$prefix  lumaSamplingEnabled=$isLumaSamplingEnabled appTransitionPending=$isAppTransitionPending navBarHidden=$isNavBarHidden")
        lumaSampler?.dump("$prefix  ", pw)
    }

    private fun recomputeHandleBounds() {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val targetWidth = (if (isLandscape) handleWidthLandscapePx else handleWidthPortraitPx)
            .coerceAtMost(w)
        val centerX = w / 2
        // AOSP Launcher3 StashedHandleViewController.java:168-174: center the handle vertically
        // in the stashed taskbar frame (for a 24dp bar with 4dp handle, 10dp above and below).
        val centerY = h / 2
        val halfHeight = handleHeightPx / 2
        val topY = (centerY - halfHeight).coerceAtLeast(0)
        val bottomY = (topY + handleHeightPx).coerceAtMost(h)
        handleBounds.set(
            centerX - targetWidth / 2,
            topY,
            centerX + targetWidth / 2,
            bottomY,
        )
        pivotX = centerX.toFloat()
        pivotY = (topY + bottomY) * 0.5f

        getLocationOnScreen(tmpLocation)
        tmpLocation[0] -= Math.round(translationX)
        tmpLocation[1] -= Math.round(translationY)
        sampledRegion.set(handleBounds)
        sampledRegion.offset(tmpLocation[0], tmpLocation[1])
    }

    private fun onLumaSampledDarknessChanged(isDark: Boolean) {
        if (isDestroyed) return
        updateHandleColor(isRegionDark = isDark, animate = true)
        saveRegionDark(isDark)
    }

    private fun shouldSample(): Boolean =
        !isDestroyed && isHandleAllowedVisible && isLumaSamplingEnabled && !isAppTransitionPending

    private fun updateSamplingState() {
        val sampler = lumaSampler ?: return
        val active = shouldSample()
        sampler.setWindowVisible(active && !isNavBarHidden)
        if (active && !handleBounds.isEmpty) {
            recomputeHandleBounds()
            sampler.start(sampledRegion)
        } else {
            sampler.stop()
        }
    }

    private fun setHandlePaintColor(@ColorInt color: Int) {
        currentHandleColor = color
        paint.color = color
        invalidate()
    }

    private fun readSavedRegionDark(): Boolean = try {
        val storageContext = context.createDeviceProtectedStorageContext()
        storageContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(PREF_REGION_IS_DARK, true)
    } catch (e: RuntimeException) {
        Log.w(TAG, "Failed to read saved handle contrast preference", e)
        true
    }

    private fun saveRegionDark(isDark: Boolean) {
        try {
            val storageContext = context.createDeviceProtectedStorageContext()
            storageContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(PREF_REGION_IS_DARK, isDark)
                .apply()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to persist handle contrast preference", e)
        }
    }

    companion object {
        private const val TAG = "GestureHandleView"
        private const val PREFS_NAME = "org.vibeos.launcher.navbar"
        private const val PREF_REGION_IS_DARK = "stashed_handle_region_is_dark"

        private val HANDLE_COLOR_PROPERTY =
            object : Property<GestureHandleView, Int>(Int::class.java, "handleColor") {
                override fun get(view: GestureHandleView): Int = view.currentHandleColor
                override fun set(view: GestureHandleView, value: Int) {
                    view.setHandlePaintColor(value)
                }
            }
    }
}
