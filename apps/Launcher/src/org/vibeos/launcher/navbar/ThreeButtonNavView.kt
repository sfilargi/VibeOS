/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.navbar

import android.animation.ArgbEvaluator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.RotateDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.android.systemui.shared.navigationbar.KeyButtonRipple
import com.android.systemui.shared.statusbar.phone.BarTransitions
import java.io.PrintWriter
import java.util.concurrent.atomic.AtomicBoolean
import org.vibeos.launcher.lib.R

/** Outgoing actions triggered by the 3-button navigation bar. */
interface ThreeButtonNavCallbacks {
    fun onBackKeyEvent(keyEvent: KeyEvent)
    fun onHomeClick()
    fun onHomeLongPress(sourceBounds: Rect)
    fun onRecentsClick()
    fun onRecentsBoundsChanged(bounds: Rect)
    fun onImeSwitcherClick()
    fun onImeSwitcherLongClick()
    fun onImeSwitcherGravityChanged(gravity: Int)
    fun onA11yClick(longClick: Boolean)
    fun onStopScreenPinning()
}

/**
 * Phone 3-button navigation bar view (Back, Home, Overview + IME switcher & Accessibility
 * contextual buttons) with portrait, landscape (`ROTATION_90`), and seascape (`ROTATION_270`)
 * layouts and [BarTransitions] background/auto-dim handling.
 *
 * Ported directly from AOSP Launcher3 phone mode:
 *  - `NavbarButtonsViewController.java:339-1328`
 *  - `TaskbarNavButtonController.java:154-476`
 *  - `PhonePortraitNavLayoutter.kt`, `PhoneLandscapeNavLayoutter.kt`, `PhoneSeascapeNavLayoutter.kt`
 *  - `TaskbarTransitions.java:28-135`
 */
class ThreeButtonNavView(
    context: Context,
    private val displayId: Int,
    private val callbacks: ThreeButtonNavCallbacks,
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : FrameLayout(context) {

    private val lightIconColor: Int = ContextCompat.getColor(context, R.color.navbar_icon_light_color)
    private val darkIconColor: Int = ContextCompat.getColor(context, R.color.navbar_icon_dark_color)
    private val homeButtonSizePx: Int =
        resources.getDimensionPixelSize(R.dimen.navbar_phone_home_button_size)
    private val contentPaddingPx: Int =
        resources.getDimensionPixelSize(R.dimen.navbar_phone_content_padding)
    private val buttonIconSizePx: Int =
        resources.getDimensionPixelSize(R.dimen.navbar_button_icon_size)

    val startContextualContainer = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
    }
    val navButtonContainer = LinearLayout(context).apply {
        clipChildren = false
        clipToPadding = false
    }
    val endContextualContainer = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
    }

    val backButton: ImageView
    val homeButton: ImageView
    val recentsButton: ImageView
    val imeSwitcherButton: ImageView
    val a11yButton: ImageView
    private val contextualSpace = Space(context)

    private val allButtons = mutableListOf<ImageView>()
    private val backRotateDrawable: RotateDrawable
    private val transitions: PhoneBarTransitions

    private var currentRotation: Int = Surface.ROTATION_0
    private var flipButtonOrderBySetting: Boolean = false
    private var darkIntensity: Float = 0f
    private var transitionMode: Int = BarTransitions.MODE_TRANSPARENT
    private var isNavBarHidden: Boolean = false
    private var screenPinningActive: Boolean = false
    private var assistantLongPressEnabled: Boolean = false
    private var lastSentBackAction: Int = KeyEvent.ACTION_UP
    private var lastImeSwitcherGravity: Int = Gravity.CENTER

    // Screen unpinning combo (TaskbarNavButtonController.java:301-350).
    private var longPressedUnpinMask: Int = 0
    private var lastScreenPinLongPressMs: Long = 0L
    private val resetScreenUnpinRunnable = Runnable { resetScreenUnpin() }
    private val autoDimRunnable = Runnable { transitions.setAutoDim(true) }

    private val tempRect = Rect()
    private val tempLocation = IntArray(2)

    init {
        clipChildren = false
        clipToPadding = false

        addView(startContextualContainer)
        addView(navButtonContainer)
        addView(endContextualContainer)

        backRotateDrawable = RotateDrawable().apply {
            drawable = ContextCompat.getDrawable(context, R.drawable.ic_sysbar_back)
            fromDegrees = 0f
            toDegrees = if (isConfigRtl()) 90f else -90f
            level = 0
        }
        backButton = createNavButton(R.string.navbar_button_back).apply {
            setImageDrawable(backRotateDrawable)
            setupBackButtonInteraction(this)
        }
        homeButton = createNavButton(R.string.navbar_button_home, R.drawable.ic_sysbar_home).apply {
            setOnClickListener {
                if (lastSentBackAction == KeyEvent.ACTION_DOWN) return@setOnClickListener
                callbacks.onHomeClick()
            }
            setOnLongClickListener { view ->
                if (lastSentBackAction == KeyEvent.ACTION_DOWN) return@setOnLongClickListener false
                if (screenPinningActive || !assistantLongPressEnabled) return@setOnLongClickListener false
                view.getBoundsOnScreen(tempRect)
                callbacks.onHomeLongPress(Rect(tempRect))
                playLongPressFeedback(view)
                true
            }
            attachPressHaptic(this)
        }
        recentsButton = createNavButton(R.string.navbar_button_recents, R.drawable.ic_sysbar_recent).apply {
            setOnClickListener {
                if (lastSentBackAction == KeyEvent.ACTION_DOWN) return@setOnClickListener
                if (!screenPinningActive) {
                    callbacks.onRecentsClick()
                }
            }
            setOnLongClickListener { view ->
                if (onBackOrRecentsLongPress(UNPIN_BIT_RECENTS)) {
                    playLongPressFeedback(view)
                    true
                } else {
                    false
                }
            }
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> notifyRecentsBounds() }
            attachPressHaptic(this)
        }
        val imeSwitcherResId = resources.getIdentifier("ic_ime_switcher", "drawable", "android")
        imeSwitcherButton = createNavButton(
            R.string.navbar_button_ime_switcher,
            imeSwitcherResId,
        ).apply {
            setOnClickListener {
                if (lastSentBackAction == KeyEvent.ACTION_DOWN) return@setOnClickListener
                callbacks.onImeSwitcherClick()
            }
            setOnLongClickListener { view ->
                if (lastSentBackAction == KeyEvent.ACTION_DOWN) return@setOnLongClickListener false
                callbacks.onImeSwitcherLongClick()
                playLongPressFeedback(view)
                true
            }
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> notifyImeSwitcherGravity() }
            attachPressHaptic(this)
            visibility = GONE
        }
        a11yButton = createNavButton(
            R.string.navbar_button_a11y,
            R.drawable.ic_sysbar_accessibility_button,
        ).apply {
            setOnClickListener {
                if (lastSentBackAction == KeyEvent.ACTION_DOWN) return@setOnClickListener
                callbacks.onA11yClick(longClick = false)
            }
            setOnLongClickListener { view ->
                if (lastSentBackAction == KeyEvent.ACTION_DOWN) return@setOnLongClickListener false
                callbacks.onA11yClick(longClick = true)
                playLongPressFeedback(view)
                true
            }
            attachPressHaptic(this)
            visibility = GONE
        }

        allButtons.addAll(listOf(backButton, homeButton, recentsButton, imeSwitcherButton, a11yButton))

        transitions = PhoneBarTransitions(this, navButtonContainer)
        transitions.init()

        updateButtonColors()
        layoutForRotation(currentRotation, flipButtonOrderBySetting)
    }

    fun layoutForRotation(rotation: Int, flipBySetting: Boolean, screenWidthPx: Int = 0, screenHeightPx: Int = 0) {
        currentRotation = rotation
        flipButtonOrderBySetting = flipBySetting
        val isRtl = isConfigRtl()
        backRotateDrawable.toDegrees = if (isRtl) 90f else -90f

        val dm = resources.displayMetrics
        val totalSpanPx = when (rotation) {
            Surface.ROTATION_90, Surface.ROTATION_270 ->
                if (screenHeightPx > 0) screenHeightPx else dm.heightPixels
            else ->
                if (screenWidthPx > 0) screenWidthPx else dm.widthPixels
        }

        val order = NavBarVisibilityPolicy.threeButtonOrder(
            rotation = rotation,
            flipBySetting = flipBySetting,
            isRtl = isRtl,
        )
        val vertical = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270

        navButtonContainer.removeAllViews()
        navButtonContainer.orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        navButtonContainer.gravity = Gravity.CENTER
        for (slot in order) {
            val button = when (slot) {
                ThreeButtonSlot.BACK -> backButton
                ThreeButtonSlot.HOME -> homeButton
                ThreeButtonSlot.RECENTS -> recentsButton
            }
            val lp = LinearLayout.LayoutParams(
                if (vertical) LayoutParams.MATCH_PARENT else buttonIconSizePx,
                if (vertical) buttonIconSizePx else LayoutParams.MATCH_PARENT,
            )
            navButtonContainer.addView(button, lp)
        }

        // Proportions from PhonePortraitNavLayoutter / PhoneLandscapeNavLayoutter:
        // left : back : space(home) : overview : right = 0.25 : 0.5 : 1 : 0.5 : 0.25
        val roundedCornerMargin = roundedCornerContentPaddingPx()
        val contentSpan = (totalSpanPx - roundedCornerMargin * 2 - contentPaddingPx * 2).coerceAtLeast(1)
        val contextualSize = (contentSpan / 2.5f * 0.25f).toInt().coerceAtLeast(1)
        val sideButtonSize = contextualSize * 2
        val navContainerSpan = (contentSpan - contextualSize * 2).coerceAtLeast(1)
        val spaceInBetween = ((navContainerSpan - homeButtonSizePx - sideButtonSize * 2) / 2f)
            .coerceAtLeast(0f)
        val halfGap = (spaceInBetween / 2f).toInt()
        val outerMargin = contextualSize + contentPaddingPx + roundedCornerMargin

        if (!vertical) {
            val navParams = LayoutParams(navContainerSpan, LayoutParams.MATCH_PARENT).apply {
                marginStart = outerMargin
                marginEnd = outerMargin
            }
            navButtonContainer.layoutParams = navParams

            for (i in 0 until navButtonContainer.childCount) {
                val childLp = navButtonContainer.getChildAt(i).layoutParams as LinearLayout.LayoutParams
                when (i) {
                    0 -> {
                        childLp.width = sideButtonSize
                        childLp.marginEnd = halfGap
                    }
                    navButtonContainer.childCount - 1 -> {
                        childLp.width = sideButtonSize
                        childLp.marginStart = halfGap
                    }
                    else -> {
                        childLp.width = homeButtonSizePx
                        childLp.marginStart = halfGap
                        childLp.marginEnd = halfGap
                    }
                }
            }

            startContextualContainer.removeAllViews()
            endContextualContainer.removeAllViews()
            startContextualContainer.layoutParams = LayoutParams(contextualSize, LayoutParams.MATCH_PARENT).apply {
                marginStart = roundedCornerMargin + contentPaddingPx
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }
            endContextualContainer.layoutParams = LayoutParams(contextualSize, LayoutParams.MATCH_PARENT).apply {
                marginEnd = roundedCornerMargin + contentPaddingPx
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }
            startContextualContainer.addView(contextualSpace, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            endContextualContainer.addView(imeSwitcherButton, centeredFrameParams())
            endContextualContainer.addView(a11yButton, centeredFrameParams())
        } else {
            val navParams = LayoutParams(LayoutParams.MATCH_PARENT, navContainerSpan).apply {
                topMargin = outerMargin
                bottomMargin = outerMargin
            }
            navButtonContainer.layoutParams = navParams

            for (i in 0 until navButtonContainer.childCount) {
                val childLp = navButtonContainer.getChildAt(i).layoutParams as LinearLayout.LayoutParams
                when (i) {
                    0 -> {
                        childLp.height = sideButtonSize
                        childLp.bottomMargin = halfGap
                    }
                    navButtonContainer.childCount - 1 -> {
                        childLp.height = sideButtonSize
                        childLp.topMargin = halfGap
                    }
                    else -> {
                        childLp.height = homeButtonSizePx
                        childLp.topMargin = halfGap
                        childLp.bottomMargin = halfGap
                    }
                }
            }

            startContextualContainer.removeAllViews()
            endContextualContainer.removeAllViews()
            startContextualContainer.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, contextualSize).apply {
                topMargin = roundedCornerMargin + contentPaddingPx
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            }
            endContextualContainer.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, contextualSize).apply {
                bottomMargin = roundedCornerMargin + contentPaddingPx
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
            if (rotation == Surface.ROTATION_270) {
                // Seascape: contextual buttons at bottom (PhoneSeascapeNavLayoutter.kt:83-91).
                startContextualContainer.addView(contextualSpace, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
                endContextualContainer.addView(imeSwitcherButton, centeredFrameParams())
                endContextualContainer.addView(a11yButton, centeredFrameParams())
            } else {
                // Landscape (ROTATION_90): contextual buttons at top (PhoneLandscapeNavLayoutter.kt:151-159).
                startContextualContainer.addView(imeSwitcherButton, centeredFrameParams())
                startContextualContainer.addView(a11yButton, centeredFrameParams())
                endContextualContainer.addView(contextualSpace, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            }
        }
        requestLayout()
    }

    fun applyVisibility(vis: NavBarUiVisibility, navBarHidden: Boolean) {
        isNavBarHidden = navBarHidden
        screenPinningActive = vis.screenPinningActive

        backButton.visibility = if (vis.backButtonVisible) VISIBLE else INVISIBLE
        backRotateDrawable.level = if (vis.backButtonRotatedForIme) 10_000 else 0
        homeButton.visibility = if (vis.homeButtonVisible) VISIBLE else INVISIBLE
        recentsButton.visibility = if (vis.recentsButtonVisible) VISIBLE else INVISIBLE
        imeSwitcherButton.visibility = if (vis.imeSwitcherVisible) VISIBLE else GONE
        a11yButton.visibility = if (vis.a11yButtonVisible) VISIBLE else GONE
        a11yButton.isLongClickable = vis.a11yButtonLongClickable

        homeButton.isLongClickable = assistantLongPressEnabled && !screenPinningActive
        backButton.isLongClickable = screenPinningActive
        recentsButton.isLongClickable = screenPinningActive

        for (i in 0 until navButtonContainer.childCount) {
            navButtonContainer.getChildAt(i).isEnabled = vis.buttonsEnabled
        }
    }

    fun setAssistantLongPressEnabled(enabled: Boolean) {
        assistantLongPressEnabled = enabled
        homeButton.isLongClickable = enabled && !screenPinningActive
    }

    fun onDarkIntensityChanged(intensity: Float) {
        darkIntensity = intensity.coerceIn(0f, 1f)
        updateButtonColors()
        transitions.onDarkIntensityChanged(darkIntensity)
    }

    fun setWallpaperVisible(visible: Boolean) {
        transitions.setWallpaperVisibility(visible)
    }

    fun onTransitionModeUpdated(barMode: Int, checkBarModes: Boolean) {
        transitionMode = barMode
        if (checkBarModes) {
            checkNavBarModes()
        }
    }

    fun checkNavBarModes() {
        transitions.transitionTo(transitionMode, !isNavBarHidden)
    }

    fun finishBarAnimations() {
        transitions.finishAnimations()
    }

    fun touchAutoDim(reset: Boolean) {
        transitions.setAutoDim(false)
        handler.removeCallbacks(autoDimRunnable)
        if (reset) {
            handler.postDelayed(autoDimRunnable, NavBarStockConstants.AUTODIM_TIMEOUT_MS)
        }
    }

    fun transitionTo(@BarTransitions.TransitionMode barMode: Int, animate: Boolean) {
        transitionMode = barMode
        transitions.transitionTo(barMode, animate)
    }

    fun addVisibleButtonsRegion(parent: ViewGroup, outRegion: Region) {
        for (button in allButtons) {
            if (button.visibility == VISIBLE && button.width > 0 && button.height > 0) {
                tempRect.set(0, 0, button.width, button.height)
                parent.offsetDescendantRectToMyCoords(button, tempRect)
                outRegion.op(tempRect, Region.Op.UNION)
            }
        }
    }

    fun onDestroy() {
        handler.removeCallbacks(resetScreenUnpinRunnable)
        handler.removeCallbacks(autoDimRunnable)
        transitions.destroy()
    }

    fun dump(prefix: String, pw: PrintWriter) {
        pw.println("${prefix}ThreeButtonNavView:")
        pw.println("$prefix  rotation=$currentRotation flipOrder=$flipButtonOrderBySetting darkIntensity=$darkIntensity")
        pw.println("$prefix  back=${backButton.visibility == VISIBLE} (imeDown=${backRotateDrawable.level > 0}) home=${homeButton.visibility == VISIBLE} recents=${recentsButton.visibility == VISIBLE}")
        pw.println("$prefix  imeSwitcher=${imeSwitcherButton.visibility == VISIBLE} a11y=${a11yButton.visibility == VISIBLE} screenPinned=$screenPinningActive")
        pw.println("$prefix  transitionMode=${BarTransitions.modeToString(transitions.mode)}")
    }

    private fun createNavButton(
        @StringRes contentDescriptionRes: Int,
        @DrawableRes drawableRes: Int = 0,
    ): ImageView = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = context.getString(contentDescriptionRes)
        if (drawableRes != 0) {
            setImageResource(drawableRes)
        }
        background = KeyButtonRipple(context, this, R.dimen.navbar_key_button_ripple_max_width)
    }

    private fun updateButtonColors() {
        val iconColor = ArgbEvaluator.getInstance()
            .evaluate(darkIntensity, lightIconColor, darkIconColor) as Int
        val tint = ColorStateList.valueOf(iconColor)
        for (button in allButtons) {
            button.imageTintList = tint
            (button.background as? KeyButtonRipple)?.setDarkIntensity(darkIntensity)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupBackButtonInteraction(buttonView: View) {
        // Predictive-back DOWN/UP delivery matching NavbarButtonsViewController.java:1151-1218.
        buttonView.isClickable = true
        buttonView.accessibilityDelegate = object : AccessibilityDelegate() {
            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                if (action == AccessibilityNodeInfo.ACTION_CLICK) {
                    sendBackKeyEvent(KeyEvent.ACTION_DOWN, cancelled = false)
                    sendBackKeyEvent(KeyEvent.ACTION_UP, cancelled = false)
                    return true
                }
                return super.performAccessibilityAction(host, action, args)
            }
        }

        val hitRect = RectF()
        val hasSentDown = AtomicBoolean(false)
        val longPressTimeout = Runnable {
            sendBackKeyEvent(KeyEvent.ACTION_DOWN, cancelled = false)
            hasSentDown.set(true)
        }
        buttonView.setOnTouchListener { v, event ->
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_DOWN) {
                hasSentDown.set(false)
                handler.postDelayed(longPressTimeout, NavBarStockConstants.PREDICTIVE_BACK_TIMEOUT_MS)
                hitRect.set(0f, 0f, v.width.toFloat(), v.height.toFloat())
                v.performHapticFeedback(
                    HapticFeedbackConstants.VIRTUAL_KEY,
                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING,
                )
            }
            val isCancelled = action == MotionEvent.ACTION_CANCEL ||
                (!hitRect.contains(event.x, event.y) &&
                    (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP))
            if (action != MotionEvent.ACTION_UP && !isCancelled) {
                return@setOnTouchListener false
            }
            handler.removeCallbacks(longPressTimeout)
            if (!hasSentDown.get()) {
                if (isCancelled) {
                    return@setOnTouchListener false
                }
                sendBackKeyEvent(KeyEvent.ACTION_DOWN, cancelled = false)
            }
            sendBackKeyEvent(KeyEvent.ACTION_UP, cancelled = isCancelled)
            if (action == MotionEvent.ACTION_UP && !isCancelled) {
                v.playSoundEffect(SoundEffectConstants.CLICK)
                v.performClick()
            }
            false
        }
        buttonView.setOnLongClickListener { view ->
            if (onBackOrRecentsLongPress(UNPIN_BIT_BACK)) {
                playLongPressFeedback(view)
            }
            false
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachPressHaptic(view: View) {
        view.setOnTouchListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                v.performHapticFeedback(
                    HapticFeedbackConstants.VIRTUAL_KEY,
                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING,
                )
            }
            false
        }
    }

    private fun sendBackKeyEvent(action: Int, cancelled: Boolean) {
        if (action == lastSentBackAction) return
        val now = SystemClock.uptimeMillis()
        val keyEvent = KeyEvent(now, now, action, KeyEvent.KEYCODE_BACK, 0).apply {
            displayId = this@ThreeButtonNavView.displayId
            if (cancelled) cancel()
        }
        lastSentBackAction = action
        callbacks.onBackKeyEvent(keyEvent)
    }

    private fun onBackOrRecentsLongPress(bit: Int): Boolean {
        if (!screenPinningActive) return false
        longPressedUnpinMask = longPressedUnpinMask or bit
        val now = SystemClock.uptimeMillis()
        if (lastScreenPinLongPressMs == 0L) {
            lastScreenPinLongPressMs = now
            handler.postDelayed(resetScreenUnpinRunnable, NavBarStockConstants.SCREEN_PIN_LONG_PRESS_RESET_MS)
            return true
        }
        if ((now - lastScreenPinLongPressMs) > NavBarStockConstants.SCREEN_PIN_LONG_PRESS_THRESHOLD_MS) {
            resetScreenUnpin()
            return false
        }
        if ((longPressedUnpinMask and UNPIN_COMBO) == UNPIN_COMBO) {
            handler.removeCallbacks(resetScreenUnpinRunnable)
            longPressedUnpinMask = 0
            lastScreenPinLongPressMs = 0L
            callbacks.onStopScreenPinning()
        }
        return true
    }

    private fun resetScreenUnpin() {
        if (longPressedUnpinMask == UNPIN_BIT_BACK) {
            sendBackKeyEvent(KeyEvent.ACTION_DOWN, cancelled = false)
            sendBackKeyEvent(KeyEvent.ACTION_UP, cancelled = false)
        }
        longPressedUnpinMask = 0
        lastScreenPinLongPressMs = 0L
    }

    private fun playLongPressFeedback(view: View) {
        view.playSoundEffect(SoundEffectConstants.CLICK)
        view.performHapticFeedback(
            HapticFeedbackConstants.LONG_PRESS,
            HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING,
        )
    }

    private fun notifyRecentsBounds() {
        if (recentsButton.width <= 0 || recentsButton.height <= 0) return
        recentsButton.getLocationOnScreen(tempLocation)
        callbacks.onRecentsBoundsChanged(
            Rect(
                tempLocation[0],
                tempLocation[1],
                tempLocation[0] + recentsButton.width,
                tempLocation[1] + recentsButton.height,
            ),
        )
    }

    private fun notifyImeSwitcherGravity() {
        if (imeSwitcherButton.width <= 0 || imeSwitcherButton.height <= 0) return
        imeSwitcherButton.getLocationOnScreen(tempLocation)
        val dm = resources.displayMetrics
        var gravity = Gravity.BOTTOM
        gravity = if (tempLocation[0] + imeSwitcherButton.width / 2 < dm.widthPixels / 2) {
            gravity or Gravity.LEFT
        } else {
            gravity or Gravity.RIGHT
        }
        if (tempLocation[1] + imeSwitcherButton.height / 2 < dm.heightPixels / 2) {
            gravity = (gravity and Gravity.BOTTOM.inv()) or Gravity.TOP
        }
        if (lastImeSwitcherGravity != gravity) {
            lastImeSwitcherGravity = gravity
            callbacks.onImeSwitcherGravityChanged(gravity)
        }
    }

    private fun roundedCornerContentPaddingPx(): Int {
        val id = resources.getIdentifier("rounded_corner_content_padding", "dimen", "android")
        return if (id != 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun isConfigRtl(): Boolean =
        resources.configuration.layoutDirection == LAYOUT_DIRECTION_RTL

    private fun centeredFrameParams(): LayoutParams =
        LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER)

    /**
     * Mirrors AOSP `BarTransitions.java` + `TaskbarTransitions.java` for phone 3-button mode
     * without referencing compiled `com.android.internal.R.color` integer IDs directly.
     */
    private class PhoneBarTransitions(
        private val barView: View,
        private val navButtons: View,
    ) {
        private val semiTransparentColor: Int = run {
            val res = barView.resources
            val id = res.getIdentifier("system_bar_background_semi_transparent", "color", "android")
            if (id != 0) res.getColor(id, barView.context.theme) else 0x66000000
        }
        private val gradientDrawable: Drawable? =
            ContextCompat.getDrawable(barView.context, R.drawable.nav_background)
        private val colorDrawable = ColorDrawable(Color.TRANSPARENT)

        var mode: Int = BarTransitions.MODE_TRANSPARENT
            private set

        private var wallpaperVisible = false
        private var lightsOut = false
        private var autoDim = false
        private var darkIntensity = 0f

        fun init() {
            applyModeBackground(mode)
            applyLightsOut(animate = false, force = true)
        }

        fun destroy() {
            navButtons.animate().cancel()
        }

        fun setWallpaperVisibility(visible: Boolean) {
            wallpaperVisible = visible
            applyLightsOut(animate = true, force = false)
        }

        fun setAutoDim(autoDim: Boolean) {
            if (this.autoDim == autoDim) return
            this.autoDim = autoDim
            applyLightsOut(animate = true, force = false)
        }

        fun transitionTo(@BarTransitions.TransitionMode newMode: Int, animate: Boolean) {
            if (mode == newMode) return
            mode = newMode
            applyModeBackground(newMode)
            applyLightsOut(animate = animate, force = false)
        }

        fun finishAnimations() {
            navButtons.animate().cancel()
            applyLightsOut(animate = false, force = true)
        }

        fun onDarkIntensityChanged(intensity: Float) {
            darkIntensity = intensity
            if (autoDim) {
                applyLightsOut(animate = false, force = true)
            }
        }

        private fun applyModeBackground(barMode: Int) {
            when (barMode) {
                BarTransitions.MODE_TRANSLUCENT -> {
                    barView.background = gradientDrawable
                }
                BarTransitions.MODE_SEMI_TRANSPARENT -> {
                    colorDrawable.color = semiTransparentColor
                    barView.background = colorDrawable
                }
                BarTransitions.MODE_OPAQUE_DARK,
                BarTransitions.MODE_LIGHTS_OUT -> {
                    colorDrawable.color = Color.BLACK
                    barView.background = colorDrawable
                }
                BarTransitions.MODE_OPAQUE_LIGHT -> {
                    colorDrawable.color = Color.WHITE
                    barView.background = colorDrawable
                }
                else -> {
                    colorDrawable.color = Color.TRANSPARENT
                    barView.background = colorDrawable
                }
            }
        }

        private fun applyLightsOut(animate: Boolean, force: Boolean) {
            val isOut = mode == BarTransitions.MODE_LIGHTS_OUT ||
                mode == BarTransitions.MODE_LIGHTS_OUT_TRANSPARENT ||
                autoDim
            if (!force && isOut == lightsOut) return
            lightsOut = isOut
            navButtons.animate().cancel()
            val darkBump = darkIntensity / 10f
            val targetAlpha = if (isOut) 0.6f + darkBump else 1f
            if (!animate) {
                navButtons.alpha = targetAlpha
            } else {
                val duration =
                    if (isOut) BarTransitions.LIGHTS_OUT_DURATION else BarTransitions.LIGHTS_IN_DURATION
                navButtons.animate()
                    .alpha(targetAlpha)
                    .setDuration(duration.toLong())
                    .start()
            }
        }
    }

    companion object {
        private const val UNPIN_BIT_BACK = 1
        private const val UNPIN_BIT_RECENTS = 2
        private const val UNPIN_COMBO = UNPIN_BIT_BACK or UNPIN_BIT_RECENTS
    }
}
