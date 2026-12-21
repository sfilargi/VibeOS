/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentCallbacks
import android.content.Context
import android.graphics.Insets
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.RotateDrawable
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.InsetsFrameProvider
import android.view.InsetsSource.FLAG_ANIMATE_RESIZING
import android.view.InsetsSource.FLAG_SUPPRESS_SCRIM
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsets.Type.mandatorySystemGestures
import android.view.WindowInsets.Type.navigationBars
import android.view.WindowInsets.Type.systemGestures
import android.view.WindowInsets.Type.tappableElement
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
import android.view.WindowManager.LayoutParams.FLAG_SLIPPERY
import android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
import android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
import android.view.WindowManager.LayoutParams.MATCH_PARENT
import android.view.WindowManager.LayoutParams.PRIVATE_FLAG_NO_MOVE_ANIMATION
import android.view.WindowManager.LayoutParams.TYPE_NAVIGATION_BAR
import androidx.test.core.app.ApplicationProvider
import com.android.systemui.shared.recents.ISystemUiProxy
import java.io.PrintWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.vibeos.launcher.navbar.HandleLumaSampler
import org.vibeos.launcher.navbar.NavBarDimensionsPx
import org.vibeos.launcher.navbar.NavBarStockConstants
import org.vibeos.launcher.navbar.NavBarSysUiFlags
import org.vibeos.launcher.navbar.PhoneNavBarController
import org.vibeos.launcher.navbar.PhoneNavBarWindowHost
import org.vibeos.launcher.navbar.PhoneNavBarWindowParams
import org.vibeos.launcher.quickstep.NavBarMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-480dpi")
class PhoneNavBarRoboTest {

    private lateinit var context: Context

    // 480 dpi (density 3.0): 24 dp = 72 px, 48 dp = 144 px, 32 dp = 96 px.
    private val density3GestureDims = NavBarDimensionsPx(
        stashedHeightPx = 72,
        navigationBarFrameHeightPx = 144,
        navigationBarGestureHeightPx = 96,
        leftEdgeSensitivityPx = 72,
        rightEdgeSensitivityPx = 72,
    )

    private val density3ThreeButtonDims = NavBarDimensionsPx(
        stashedHeightPx = 72,
        navigationBarFrameHeightPx = 144,
        navigationBarGestureHeightPx = 144,
        leftEdgeSensitivityPx = 72,
        rightEdgeSensitivityPx = 72,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun windowParams_gestureMode_matchLauncher3TypeFlagsAndProvidedInsets() {
        val owner = Binder()
        val lp = PhoneNavBarWindowParams.create(
            context = context,
            insetsOwner = owner,
            navBarMode = NavBarMode.GESTURAL,
            dims = density3GestureDims,
            display = null,
            isRunningInTestHarness = false,
        )

        assertEquals(TYPE_NAVIGATION_BAR, lp.type)
        assertEquals(PixelFormat.TRANSLUCENT, lp.format)
        assertEquals(MATCH_PARENT, lp.width)
        assertEquals(72, lp.height)
        assertEquals(Gravity.BOTTOM, lp.gravity)
        assertEquals(NavBarStockConstants.WINDOW_TITLE, lp.title)
        assertEquals(0, lp.fitInsetsTypes)
        assertTrue(lp.receiveInsetsIgnoringZOrder)
        assertEquals(LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS, lp.layoutInDisplayCutoutMode)
        assertEquals(PRIVATE_FLAG_NO_MOVE_ANIMATION, lp.privateFlags)

        // Flags match TaskbarActivityContext.createDefaultWindowLayoutParams().
        assertTrue((lp.flags and (FLAG_NOT_FOCUSABLE or FLAG_ALT_FOCUSABLE_IM)) != 0)
        assertTrue((lp.flags and FLAG_NOT_TOUCH_MODAL) != 0)
        assertTrue((lp.flags and FLAG_SLIPPERY) != 0)
        assertTrue((lp.flags and FLAG_WATCH_OUTSIDE_TOUCH) != 0)

        val providers = lp.providedInsets
        assertNotNull(providers)
        assertEquals(5, providers!!.size)

        // 0: navigationBars (bottom 24 dp = 72 px, SUPPRESS_SCRIM | ANIMATE_RESIZING)
        assertEquals(navigationBars(), providers[0].type)
        assertEquals(0, providers[0].index)
        assertEquals(Insets.of(0, 0, 0, 72), providers[0].insetsSize)
        assertEquals(FLAG_SUPPRESS_SCRIM or FLAG_ANIMATE_RESIZING, providers[0].flags)

        // 1: tappableElement (0 in gesture mode)
        assertEquals(tappableElement(), providers[1].type)
        assertEquals(Insets.of(0, 0, 0, 0), providers[1].insetsSize)

        // 2: mandatorySystemGestures (bottom 32 dp = 96 px)
        assertEquals(mandatorySystemGestures(), providers[2].type)
        assertEquals(Insets.of(0, 0, 0, 96), providers[2].insetsSize)

        // 3 & 4: systemGestures left/right with SOURCE_DISPLAY
        assertEquals(systemGestures(), providers[3].type)
        assertEquals(0, providers[3].index)
        assertEquals(InsetsFrameProvider.SOURCE_DISPLAY, providers[3].source)
        assertEquals(Insets.of(72, 0, 0, 0), providers[3].insetsSize)

        assertEquals(systemGestures(), providers[4].type)
        assertEquals(1, providers[4].index)
        assertEquals(InsetsFrameProvider.SOURCE_DISPLAY, providers[4].source)
        assertEquals(Insets.of(0, 0, 72, 0), providers[4].insetsSize)

        assertEquals(4, lp.paramsForRotation.size)
        for (rot in Surface.ROTATION_0..Surface.ROTATION_270) {
            assertEquals(72, lp.paramsForRotation[rot].height)
            assertEquals(Gravity.BOTTOM, lp.paramsForRotation[rot].gravity)
            assertEquals(Insets.of(0, 0, 0, 72), lp.paramsForRotation[rot].providedInsets[0].insetsSize)
        }
    }

    @Test
    fun windowParams_threeButtonMode_matchLauncher3AcrossRotationsAndPreserveProviderIds() {
        val owner = Binder()
        val gestureLp = PhoneNavBarWindowParams.create(
            context = context,
            insetsOwner = owner,
            navBarMode = NavBarMode.GESTURAL,
            dims = density3GestureDims,
            display = null,
        )
        val buttonLp = PhoneNavBarWindowParams.create(
            context = context,
            insetsOwner = owner,
            navBarMode = NavBarMode.THREE_BUTTON,
            dims = density3ThreeButtonDims,
            display = null,
        )

        assertEquals(TYPE_NAVIGATION_BAR, buttonLp.type)
        assertEquals(MATCH_PARENT, buttonLp.width)
        assertEquals(144, buttonLp.height)
        assertEquals(Gravity.BOTTOM, buttonLp.gravity)

        // WMS requires identical provider count and idEquals across updateViewLayout.
        assertEquals(gestureLp.providedInsets.size, buttonLp.providedInsets.size)
        for (i in gestureLp.providedInsets.indices) {
            assertTrue(
                "Provider[$i] id must remain identical across nav-mode switch",
                gestureLp.providedInsets[i].idEquals(buttonLp.providedInsets[i]),
            )
        }

        // Portrait (ROTATION_0) insets: 48 dp = 144 px on bottom, scrim NOT suppressed.
        assertEquals(Insets.of(0, 0, 0, 144), buttonLp.providedInsets[0].insetsSize)
        assertEquals(0, buttonLp.providedInsets[0].flags)
        assertEquals(Insets.of(0, 0, 0, 144), buttonLp.providedInsets[1].insetsSize)
        assertEquals(Insets.of(0, 0, 0, 144), buttonLp.providedInsets[2].insetsSize)
        assertEquals(Insets.NONE, buttonLp.providedInsets[3].insetsSize)
        assertEquals(Insets.NONE, buttonLp.providedInsets[4].insetsSize)

        // Landscape (ROTATION_90): right edge 144 px x MATCH_PARENT.
        val rot90 = buttonLp.paramsForRotation[Surface.ROTATION_90]
        assertEquals(144, rot90.width)
        assertEquals(MATCH_PARENT, rot90.height)
        assertEquals(Gravity.END, rot90.gravity)
        assertEquals(Insets.of(0, 0, 144, 0), rot90.providedInsets[0].insetsSize)
        assertEquals(Insets.of(0, 0, 144, 0), rot90.providedInsets[1].insetsSize)
        assertEquals(Insets.of(0, 0, 144, 0), rot90.providedInsets[2].insetsSize)

        // Seascape (ROTATION_270): left edge 144 px x MATCH_PARENT.
        val rot270 = buttonLp.paramsForRotation[Surface.ROTATION_270]
        assertEquals(144, rot270.width)
        assertEquals(MATCH_PARENT, rot270.height)
        assertEquals(Gravity.START, rot270.gravity)
        assertEquals(Insets.of(144, 0, 0, 0), rot270.providedInsets[0].insetsSize)
        assertEquals(Insets.of(144, 0, 0, 0), rot270.providedInsets[1].insetsSize)
        assertEquals(Insets.of(144, 0, 0, 0), rot270.providedInsets[2].insetsSize)
    }

    @Test
    fun controllerLifecycle_createSwitchNavModeAndDestroy() {
        val fakeHost = FakeWindowHost(context)
        val fakeSamplers = mutableListOf<FakeLumaSampler>()
        val fakeProxy = RecordingSystemUiProxy()
        var homeClicks = 0
        var recentsClicks = 0

        val controller = PhoneNavBarController(
            serviceContext = context,
            onNavigateHome = { homeClicks++ },
            onToggleOverview = { recentsClicks++ },
            mainHandler = Handler(Looper.getMainLooper()),
            windowHostFactory = { _, _ -> fakeHost },
            samplerFactory = { _, _, onDark ->
                FakeLumaSampler(onDark).also { fakeSamplers.add(it) }
            },
            isRunningInTestHarness = false,
        )

        // Before SystemUI binds, no navbar window exists.
        assertFalse(controller.isWindowShowing())
        assertEquals(0, fakeHost.addCount)

        // 1. SystemUI connects in gesture mode -> TYPE_NAVIGATION_BAR window is created.
        controller.onSystemUiConnected(
            proxy = fakeProxy,
            navBarMode = NavBarMode.GESTURAL,
            sysuiFlags = 0L,
        )
        assertTrue(controller.isWindowShowing())
        assertEquals(1, fakeHost.addCount)
        assertEquals(TYPE_NAVIGATION_BAR, fakeHost.lastLayoutParams!!.type)
        assertTrue(fakeProxy.taskbarStatusCalls.contains(false to false))

        // Gesture handle is attached with AOSP Launcher3 geometry (108dp x 4dp, vertically centered @ 480dpi).
        val handle = controller.getGestureHandleViewForTest()
        assertNotNull(handle)
        assertNull(controller.getThreeButtonNavViewForTest())
        handle!!.measure(
            View.MeasureSpec.makeMeasureSpec(1272, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(72, View.MeasureSpec.EXACTLY),
        )
        handle.layout(0, 0, 1272, 72)
        val bounds = Rect()
        handle.getHandleBounds(bounds)
        assertEquals(324, bounds.width()) // 108 dp * 3
        assertEquals(12, bounds.height()) // 4 dp * 3
        assertEquals(36 + 6, bounds.bottom) // vertically centered in 72 px stashed bar (10 dp from bottom)

        // Luma sampling lifecycle & color contrast switching (#E6FFFFFF / #80000000).
        val sampler = fakeSamplers.last()
        controller.onNavigationBarLumaSamplingEnabled(Display.DEFAULT_DISPLAY, true)
        assertTrue(sampler.started)
        sampler.emitDarkness(isRegionDark = true)
        assertEquals(NavBarStockConstants.HANDLE_LIGHT_COLOR_ARGB, handle.currentHandleColor)
        sampler.emitDarkness(isRegionDark = false)
        assertEquals(NavBarStockConstants.HANDLE_DARK_COLOR_ARGB, handle.currentHandleColor)
        controller.onAppTransitionPending(true)
        assertFalse(sampler.started)
        controller.onAppTransitionPending(false)
        assertTrue(sampler.started)

        // Gesture mode touchable insets: empty REGION so taps pass through to apps and IME.
        val gestureInsetsInfo = ViewTreeObserver.InternalInsetsInfo()
        val gestureModeTouchable = controller.computeTouchableInsets(gestureInsetsInfo)
        assertEquals(
            ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_REGION,
            gestureModeTouchable,
        )
        assertTrue(gestureInsetsInfo.touchableRegion.isEmpty)

        // 2. Switch nav mode GESTURAL -> THREE_BUTTON: window updated in-place, 3-button view shown.
        val gestureProviders = fakeHost.lastLayoutParams!!.providedInsets.copyOf()
        controller.onNavModeChanged(NavBarMode.THREE_BUTTON)
        assertTrue(controller.isWindowShowing())
        assertEquals(1, fakeHost.addCount)
        assertEquals(1, fakeHost.updateCount)
        assertTrue(sampler.destroyed)
        val threeButtonProviders = fakeHost.lastLayoutParams!!.providedInsets
        for (i in gestureProviders.indices) {
            assertTrue(gestureProviders[i].idEquals(threeButtonProviders[i]))
        }

        val threeBtn = controller.getThreeButtonNavViewForTest()
        assertNotNull(threeBtn)
        assertNull(controller.getGestureHandleViewForTest())

        // 3-button mode touchable insets: whole FRAME.
        val buttonInsetsInfo = ViewTreeObserver.InternalInsetsInfo()
        val buttonModeTouchable = controller.computeTouchableInsets(buttonInsetsInfo)
        assertEquals(
            ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_FRAME,
            buttonModeTouchable,
        )

        // 3-button actions: Home, Recents, Back, IME dismiss rotation, IME switcher.
        threeBtn!!.homeButton.performClick()
        threeBtn.recentsButton.performClick()
        assertEquals(1, homeClicks)
        assertEquals(1, recentsClicks)

        // Back touch DOWN+UP dispatches KEYCODE_BACK DOWN and UP to ISystemUiProxy.
        threeBtn.backButton.layout(0, 0, 120, 144)
        val now = SystemClock.uptimeMillis()
        threeBtn.backButton.dispatchTouchEvent(
            MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 60f, 72f, 0),
        )
        threeBtn.backButton.dispatchTouchEvent(
            MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, 60f, 72f, 0),
        )
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(2, fakeProxy.backEvents.size)
        assertEquals(KeyEvent.ACTION_DOWN, fakeProxy.backEvents[0].action)
        assertEquals(KeyEvent.ACTION_UP, fakeProxy.backEvents[1].action)

        // IME visible + back-dismiss + IME switcher visible.
        controller.onSystemUiStateChanged(
            NavBarSysUiFlags.IME_VISIBLE or
                NavBarSysUiFlags.BACK_DISMISS_IME or
                NavBarSysUiFlags.IME_SWITCHER_BUTTON_VISIBLE,
            Display.DEFAULT_DISPLAY,
        )
        val backDrawable = threeBtn.backButton.drawable as RotateDrawable
        assertEquals(10_000, backDrawable.level)
        assertEquals(View.VISIBLE, threeBtn.imeSwitcherButton.visibility)
        threeBtn.imeSwitcherButton.performClick()
        assertEquals(1, fakeProxy.imeSwitcherClicks)

        // 3. SYSUI_STATE_NAVIGATION_BAR_DISABLED removes window; clearing restores it.
        controller.onSystemUiStateChanged(
            NavBarSysUiFlags.NAVIGATION_BAR_DISABLED,
            Display.DEFAULT_DISPLAY,
        )
        assertFalse(controller.isWindowShowing())
        assertEquals(1, fakeHost.removeCount)

        controller.onSystemUiStateChanged(0L, Display.DEFAULT_DISPLAY)
        assertTrue(controller.isWindowShowing())
        assertEquals(2, fakeHost.addCount)

        // 4. SystemUI unbind destroys navbar window cleanly.
        controller.onSystemUiDisconnected()
        assertFalse(controller.isWindowShowing())
        assertEquals(2, fakeHost.removeCount)
        assertNull(controller.getThreeButtonNavViewForTest())
        assertNull(controller.getGestureHandleViewForTest())

        controller.destroy()
    }

    private class FakeWindowHost(override val windowContext: Context) : PhoneNavBarWindowHost {
        override val display: Display? = null
        var addCount = 0
        var updateCount = 0
        var removeCount = 0
        var lastLayoutParams: WindowManager.LayoutParams? = null
        var attachedView: View? = null

        override fun addView(view: View, params: WindowManager.LayoutParams) {
            addCount++
            attachedView = view
            lastLayoutParams = params
        }

        override fun updateViewLayout(view: View, params: WindowManager.LayoutParams) {
            updateCount++
            lastLayoutParams = params
        }

        override fun removeViewImmediate(view: View) {
            removeCount++
            attachedView = null
        }

        override fun getLeftGestureSensitivityPx(): Int = 72
        override fun getRightGestureSensitivityPx(): Int = 72
        override fun registerGestureSensitivityObserver(onChange: () -> Unit) {}
        override fun unregisterGestureSensitivityObserver() {}
        override fun registerComponentCallbacks(callbacks: ComponentCallbacks) {}
        override fun unregisterComponentCallbacks(callbacks: ComponentCallbacks) {}
    }

    private class FakeLumaSampler(
        private val onDarkness: (Boolean) -> Unit,
    ) : HandleLumaSampler {
        var started = false
        var isWindowVisibleState = false
        var destroyed = false

        fun emitDarkness(isRegionDark: Boolean) {
            onDarkness(isRegionDark)
        }

        override fun start(sampledRegion: Rect) {
            started = true
        }

        override fun stop() {
            started = false
        }

        override fun setWindowVisible(visible: Boolean) {
            isWindowVisibleState = visible
        }

        override fun stopAndDestroy() {
            started = false
            destroyed = true
        }

        override fun dump(prefix: String, pw: PrintWriter) {}
    }

    private class RecordingSystemUiProxy : ISystemUiProxy.Default() {
        val taskbarStatusCalls = mutableListOf<Pair<Boolean, Boolean>>()
        val backEvents = mutableListOf<KeyEvent>()
        var imeSwitcherClicks = 0

        override fun notifyTaskbarStatus(visible: Boolean, stashed: Boolean) {
            taskbarStatusCalls.add(visible to stashed)
        }

        override fun onBackEvent(keyEvent: KeyEvent?, displayId: Int) {
            if (keyEvent != null) {
                backEvents.add(keyEvent)
            }
        }

        override fun onImeSwitcherPressed() {
            imeSwitcherClicks++
        }
    }
}
