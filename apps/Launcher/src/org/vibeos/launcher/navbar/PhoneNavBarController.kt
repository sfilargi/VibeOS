/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.navbar

import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Rect
import android.graphics.Region
import android.hardware.display.DisplayManager
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_FRAME
import android.view.ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_REGION
import android.view.WindowManager
import android.widget.FrameLayout
import com.android.internal.app.AssistUtils.INVOCATION_TYPE_HOME_BUTTON_LONG_PRESS
import com.android.internal.app.AssistUtils.INVOCATION_TYPE_KEY
import com.android.internal.policy.GestureNavigationSettingsObserver
import com.android.systemui.shared.recents.ISystemUiProxy
import com.android.systemui.shared.statusbar.phone.BarTransitions
import com.android.systemui.shared.system.ActivityManagerWrapper
import com.android.systemui.shared.system.ActivityManagerWrapper.CLOSE_SYSTEM_WINDOWS_REASON_HOME_KEY
import com.android.systemui.shared.system.ActivityManagerWrapper.CLOSE_SYSTEM_WINDOWS_REASON_RECENTS
import java.io.PrintWriter
import org.vibeos.launcher.quickstep.NavBarMode

/** Abstraction over [WindowManager] for the phone navbar window (testable in Robolectric). */
interface PhoneNavBarWindowHost {
    val windowContext: Context
    val display: Display?
    fun addView(view: View, params: WindowManager.LayoutParams)
    fun updateViewLayout(view: View, params: WindowManager.LayoutParams)
    fun removeViewImmediate(view: View)
    fun getLeftGestureSensitivityPx(): Int
    fun getRightGestureSensitivityPx(): Int
    fun registerGestureSensitivityObserver(onChange: () -> Unit)
    fun unregisterGestureSensitivityObserver()
    fun registerComponentCallbacks(callbacks: ComponentCallbacks)
    fun unregisterComponentCallbacks(callbacks: ComponentCallbacks)
    fun close() {}
}

/** Platform [PhoneNavBarWindowHost] backed by `createWindowContext(TYPE_NAVIGATION_BAR)`. */
class PlatformPhoneNavBarWindowHost(
    private val baseContext: Context,
    private val mainHandler: Handler,
    private val displayId: Int = Display.DEFAULT_DISPLAY,
) : PhoneNavBarWindowHost {

    private val displayManager: DisplayManager? =
        baseContext.getSystemService(DisplayManager::class.java)

    override val display: Display?
        get() = displayManager?.getDisplay(displayId) ?: baseContext.display

    override val windowContext: Context = run {
        val targetDisplay = display
        if (targetDisplay != null) {
            baseContext.createWindowContext(
                targetDisplay,
                WindowManager.LayoutParams.TYPE_NAVIGATION_BAR,
                /* options= */ null,
            )
        } else {
            baseContext.createWindowContext(
                WindowManager.LayoutParams.TYPE_NAVIGATION_BAR,
                /* options= */ null,
            )
        }
    }

    private val windowManager: WindowManager =
        requireNotNull(windowContext.getSystemService(WindowManager::class.java)) {
            "WindowManager unavailable for navigation bar window context on display $displayId"
        }

    private var bgThread: HandlerThread? = null
    private var gestureObserver: GestureNavigationSettingsObserver? = null

    override fun addView(view: View, params: WindowManager.LayoutParams) {
        windowManager.addView(view, params)
    }

    override fun updateViewLayout(view: View, params: WindowManager.LayoutParams) {
        windowManager.updateViewLayout(view, params)
    }

    override fun removeViewImmediate(view: View) {
        windowManager.removeViewImmediate(view)
    }

    override fun getLeftGestureSensitivityPx(): Int =
        gestureObserver?.getLeftSensitivityForCallingUser(windowContext.resources) ?: 0

    override fun getRightGestureSensitivityPx(): Int =
        gestureObserver?.getRightSensitivityForCallingUser(windowContext.resources) ?: 0

    override fun registerGestureSensitivityObserver(onChange: () -> Unit) {
        unregisterGestureSensitivityObserver()
        val thread = HandlerThread("NavBarGestureSettings").apply { start() }
        bgThread = thread
        val observer = GestureNavigationSettingsObserver(
            mainHandler,
            Handler(thread.looper),
            windowContext,
            Runnable(onChange),
        )
        observer.registerForCallingUser()
        gestureObserver = observer
    }

    override fun unregisterGestureSensitivityObserver() {
        gestureObserver?.unregister()
        gestureObserver = null
        bgThread?.quitSafely()
        bgThread = null
    }

    override fun registerComponentCallbacks(callbacks: ComponentCallbacks) {
        windowContext.registerComponentCallbacks(callbacks)
    }

    override fun unregisterComponentCallbacks(callbacks: ComponentCallbacks) {
        windowContext.unregisterComponentCallbacks(callbacks)
    }

    override fun close() {
        unregisterGestureSensitivityObserver()
    }
}

/**
 * Owns the phone `TYPE_NAVIGATION_BAR` window lifecycle, provided insets, gesture handle,
 * and 3-button navigation layout for RamsLauncher on single-display phones.
 *
 * Ports AOSP Launcher3 phone taskbar mode:
 *  - `TaskbarManagerImpl.java` (creation, recreation on nav-mode/config/flag changes, destruction)
 *  - `PerDisplayTaskbarResource.kt` + `SafeViewManager.kt` (root window management)
 *  - `TaskbarActivityContext.java` (`TYPE_NAVIGATION_BAR`, layout params, `notifyUpdateLayoutParams`)
 *  - `TaskbarInsetsController.kt` (5 `InsetsFrameProvider`s & `OnComputeInternalInsetsListener`)
 *  - `StashedHandleViewController.java` + `NavbarButtonsViewController.java`
 */
class PhoneNavBarController(
    private val serviceContext: Context,
    private val onNavigateHome: () -> Unit,
    private val onToggleOverview: () -> Unit,
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
    private val windowHostFactory: (Context, Handler) -> PhoneNavBarWindowHost = { ctx, h ->
        PlatformPhoneNavBarWindowHost(ctx, h, Display.DEFAULT_DISPLAY)
    },
    private val samplerFactory: (
        View,
        () -> Rect,
        (Boolean) -> Unit,
    ) -> HandleLumaSampler = { view, regionProvider, onDarkness ->
        PlatformHandleLumaSampler(view, regionProvider, onDarkness)
    },
    private val isRunningInTestHarness: Boolean = false,
) {
    // Single persistent IBinder owner across window lifetime: WMS forbids changing
    // InsetsFrameProvider IDs on updateViewLayout (WindowManagerService.java:2718).
    private val insetsOwner: IBinder = Binder()

    private var windowHost: PhoneNavBarWindowHost? = null
    private var rootLayout: FrameLayout? = null
    private var gestureHandleView: GestureHandleView? = null
    private var threeButtonNavView: ThreeButtonNavView? = null

    private var systemUiProxy: ISystemUiProxy? = null
    private var isSystemUiBound: Boolean = false
    private var isWindowAttached: Boolean = false
    private var hasSystemDecorations: Boolean = true
    private var isDestroyed: Boolean = false

    // Shared state preserved across navbar recreations (mirrors TaskbarSharedState).
    var currentNavBarMode: Int = NavBarMode.GESTURAL
        private set
    var currentSysuiFlags: Long = 0L
        private set
    private var darkIntensity: Float = 0f
    private var isLumaSamplingEnabled: Boolean = false
    private var isAppTransitionPending: Boolean = false
    private var transitionMode: Int = BarTransitions.MODE_TRANSPARENT
    private var wallpaperVisible: Boolean = false
    private var assistantLongPressEnabled: Boolean = false
    private var flipButtonOrder: Boolean = false
    private var isUserSetupComplete: Boolean = true
    private var currentImeDrawsImeNavBar: Boolean = false
    private var currentVisibility: NavBarUiVisibility = NavBarVisibilityPolicy.evaluate(
        navBarMode = NavBarMode.GESTURAL,
        sysuiFlags = 0L,
        imeDrawsImeNavBar = true,
    )

    var lastLayoutParams: WindowManager.LayoutParams? = null
        private set

    private var addRetryCount: Int = 0
    private var pendingAddRetry: Runnable? = null
    private var observersRegistered: Boolean = false

    private val componentCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            mainHandler.post {
                if (isSystemUiBound && !isDestroyed) {
                    recreateIfNeeded("windowContext.onConfigurationChanged")
                }
            }
        }

        override fun onLowMemory() {}
    }

    private val settingsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshSettingsFromProvider()
            if (isSystemUiBound && !isDestroyed) {
                recreateIfNeeded("settingsChanged")
            }
        }
    }

    private val shutdownReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SHUTDOWN) {
                Log.i(TAG, "ACTION_SHUTDOWN received; removing navigation bar window")
                removeWindowAndContent()
            }
        }
    }

    private val insetsTouchabilityListener =
        ViewTreeObserver.OnComputeInternalInsetsListener { insetsInfo ->
            computeTouchableInsets(insetsInfo)
        }

    private val attachStateListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            v.viewTreeObserver.addOnComputeInternalInsetsListener(insetsTouchabilityListener)
        }

        override fun onViewDetachedFromWindow(v: View) {
            v.viewTreeObserver.removeOnComputeInternalInsetsListener(insetsTouchabilityListener)
        }
    }

    private val threeButtonCallbacks = object : ThreeButtonNavCallbacks {
        override fun onBackKeyEvent(keyEvent: KeyEvent) {
            val proxy = systemUiProxy ?: return
            try {
                proxy.onBackEvent(keyEvent, Display.DEFAULT_DISPLAY)
            } catch (e: RemoteException) {
                Log.e(TAG, "ISystemUiProxy.onBackEvent failed", e)
            }
        }

        override fun onHomeClick() {
            ActivityManagerWrapper.getInstance().closeSystemWindows(CLOSE_SYSTEM_WINDOWS_REASON_HOME_KEY)
            onNavigateHome()
        }

        override fun onHomeLongPress(sourceBounds: Rect) {
            val proxy = systemUiProxy ?: return
            val args = Bundle().apply {
                putInt(INVOCATION_TYPE_KEY, INVOCATION_TYPE_HOME_BUTTON_LONG_PRESS)
            }
            try {
                proxy.startAssistant(args)
            } catch (e: RemoteException) {
                Log.e(TAG, "ISystemUiProxy.startAssistant failed", e)
            }
        }

        override fun onRecentsClick() {
            ActivityManagerWrapper.getInstance().closeSystemWindows(CLOSE_SYSTEM_WINDOWS_REASON_RECENTS)
            onToggleOverview()
        }

        override fun onRecentsBoundsChanged(bounds: Rect) {
            val proxy = systemUiProxy ?: return
            try {
                proxy.notifyRecentsButtonPositionChanged(bounds)
            } catch (e: RemoteException) {
                Log.w(TAG, "ISystemUiProxy.notifyRecentsButtonPositionChanged failed", e)
            }
        }

        override fun onImeSwitcherClick() {
            val proxy = systemUiProxy ?: return
            try {
                proxy.onImeSwitcherPressed()
            } catch (e: RemoteException) {
                Log.e(TAG, "ISystemUiProxy.onImeSwitcherPressed failed", e)
            }
        }

        override fun onImeSwitcherLongClick() {
            val proxy = systemUiProxy ?: return
            try {
                proxy.onImeSwitcherLongPress()
            } catch (e: RemoteException) {
                Log.e(TAG, "ISystemUiProxy.onImeSwitcherLongPress failed", e)
            }
        }

        override fun onImeSwitcherGravityChanged(gravity: Int) {
            val proxy = systemUiProxy ?: return
            try {
                proxy.notifyImeSwitcherButtonPositionChanged(gravity)
            } catch (e: RemoteException) {
                Log.w(TAG, "ISystemUiProxy.notifyImeSwitcherButtonPositionChanged failed", e)
            }
        }

        override fun onA11yClick(longClick: Boolean) {
            val proxy = systemUiProxy ?: return
            try {
                if (longClick) {
                    proxy.notifyAccessibilityButtonLongClicked()
                } else {
                    proxy.notifyAccessibilityButtonClicked(Display.DEFAULT_DISPLAY)
                }
            } catch (e: RemoteException) {
                Log.e(TAG, "ISystemUiProxy accessibility button call failed", e)
            }
        }

        override fun onStopScreenPinning() {
            val proxy = systemUiProxy ?: return
            try {
                proxy.stopScreenPinning()
            } catch (e: RemoteException) {
                Log.e(TAG, "ISystemUiProxy.stopScreenPinning failed", e)
            }
        }
    }

    /** Called when SystemUI binds and calls `ILauncherProxy.onInitialize`. */
    fun onSystemUiConnected(proxy: ISystemUiProxy?, navBarMode: Int, sysuiFlags: Long) {
        if (isDestroyed) return
        systemUiProxy = proxy
        isSystemUiBound = true
        hasSystemDecorations = true
        currentNavBarMode = navBarMode
        currentSysuiFlags = sysuiFlags
        refreshSettingsFromProvider()
        ensureObserversRegistered()
        recreateIfNeeded("onSystemUiConnected")
    }

    /** Called when SystemUI calls `ILauncherProxy.onUnbind`. */
    fun onSystemUiDisconnected() {
        isSystemUiBound = false
        systemUiProxy = null
        removeWindowAndContent()
        unregisterObservers()
    }

    /** Called when navigation mode switches (e.g. gestural <-> 3-button). */
    fun onNavModeChanged(navBarMode: Int) {
        val changed = currentNavBarMode != navBarMode
        currentNavBarMode = navBarMode
        if (isSystemUiBound && !isDestroyed && (changed || !isWindowAttached)) {
            recreateIfNeeded("onNavModeChanged($navBarMode)")
        }
    }

    /** Called on service configuration changes (density, orientation, overlays). */
    fun onConfigurationChanged(newConfig: Configuration) {
        if (isSystemUiBound && !isDestroyed) {
            recreateIfNeeded("service.onConfigurationChanged")
        }
    }

    /** Called on `ILauncherProxy.onSystemUiStateChanged`. */
    fun onSystemUiStateChanged(stateFlags: Long, displayId: Int) {
        if (displayId != Display.DEFAULT_DISPLAY || isDestroyed) return
        val changed = stateFlags xor currentSysuiFlags
        currentSysuiFlags = stateFlags
        if (!isSystemUiBound) return

        if ((changed and NavBarSysUiFlags.NAVIGATION_BAR_DISABLED) != 0L) {
            recreateIfNeeded("SYSUI_STATE_NAVIGATION_BAR_DISABLED")
            return
        }
        applyCurrentUiState()
    }

    fun onDisplayAddSystemDecorations(displayId: Int) {
        if (displayId != Display.DEFAULT_DISPLAY || isDestroyed) return
        hasSystemDecorations = true
        if (isSystemUiBound) {
            recreateIfNeeded("onDisplayAddSystemDecorations")
        }
    }

    fun onDisplayRemoveSystemDecorations(displayId: Int) {
        if (displayId != Display.DEFAULT_DISPLAY) return
        hasSystemDecorations = false
        removeWindowAndContent()
    }

    fun onDisplayRemoved(displayId: Int) {
        if (displayId != Display.DEFAULT_DISPLAY) return
        hasSystemDecorations = false
        removeWindowAndContent()
    }

    fun onNavButtonsDarkIntensityChanged(intensity: Float) {
        darkIntensity = intensity.coerceIn(0f, 1f)
        threeButtonNavView?.onDarkIntensityChanged(darkIntensity)
        gestureHandleView?.onDarkIntensityChanged(darkIntensity)
    }

    fun onNavigationBarLumaSamplingEnabled(displayId: Int, enable: Boolean) {
        if (displayId != Display.DEFAULT_DISPLAY) return
        isLumaSamplingEnabled = enable
        gestureHandleView?.onNavigationBarLumaSamplingEnabled(enable)
    }

    fun onAppTransitionPending(pending: Boolean) {
        isAppTransitionPending = pending
        gestureHandleView?.setAppTransitionPending(pending)
    }

    fun onTransitionModeUpdated(barMode: Int, checkBarModes: Boolean) {
        transitionMode = barMode
        threeButtonNavView?.onTransitionModeUpdated(barMode, checkBarModes)
    }

    fun checkNavBarModes(displayId: Int) {
        if (displayId != Display.DEFAULT_DISPLAY) return
        threeButtonNavView?.checkNavBarModes()
    }

    fun finishBarAnimations(displayId: Int) {
        if (displayId != Display.DEFAULT_DISPLAY) return
        threeButtonNavView?.finishBarAnimations()
    }

    fun touchAutoDim(displayId: Int, reset: Boolean) {
        if (displayId != Display.DEFAULT_DISPLAY) return
        threeButtonNavView?.touchAutoDim(reset)
    }

    fun transitionTo(displayId: Int, barMode: Int, animate: Boolean) {
        if (displayId != Display.DEFAULT_DISPLAY) return
        transitionMode = barMode
        threeButtonNavView?.transitionTo(barMode, animate)
    }

    fun updateWallpaperVisibility(displayId: Int, visible: Boolean) {
        if (displayId != Display.DEFAULT_DISPLAY) return
        wallpaperVisible = visible
        threeButtonNavView?.setWallpaperVisible(visible)
    }

    fun onAssistantAvailable(longPressHomeEnabled: Boolean) {
        assistantLongPressEnabled = longPressHomeEnabled
        threeButtonNavView?.setAssistantLongPressEnabled(longPressHomeEnabled)
    }

    fun isWindowShowing(): Boolean = isWindowAttached

    fun getRootLayoutForTest(): FrameLayout? = rootLayout
    fun getGestureHandleViewForTest(): GestureHandleView? = gestureHandleView
    fun getThreeButtonNavViewForTest(): ThreeButtonNavView? = threeButtonNavView

    /** Destroys the controller permanently (called from `Service.onDestroy`). */
    fun destroy() {
        isDestroyed = true
        onSystemUiDisconnected()
        windowHost?.let { host ->
            try {
                host.unregisterComponentCallbacks(componentCallbacks)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to unregister componentCallbacks", e)
            }
            host.close()
        }
        windowHost = null
    }

    /** Exposed for tests to verify `OnComputeInternalInsetsListener` output directly. */
    fun computeTouchableInsets(insetsInfo: ViewTreeObserver.InternalInsetsInfo): Int {
        insetsInfo.touchableRegion.setEmpty()
        val root = rootLayout
        if (root == null || root.alpha < ALPHA_CUTOFF_THRESHOLD || !currentVisibility.windowEnabled) {
            insetsInfo.setTouchableInsets(TOUCHABLE_INSETS_REGION)
            return TOUCHABLE_INSETS_REGION
        }
        if (currentVisibility.touchableWholeFrame) {
            insetsInfo.setTouchableInsets(TOUCHABLE_INSETS_FRAME)
            return TOUCHABLE_INSETS_FRAME
        }
        threeButtonNavView?.addVisibleButtonsRegion(root, insetsInfo.touchableRegion)
        insetsInfo.setTouchableInsets(TOUCHABLE_INSETS_REGION)
        return TOUCHABLE_INSETS_REGION
    }

    fun dump(pw: PrintWriter) {
        pw.println("PhoneNavBarController:")
        pw.println("  systemUiBound=$isSystemUiBound windowAttached=$isWindowAttached hasSystemDecorations=$hasSystemDecorations")
        pw.println("  navBarMode=$currentNavBarMode sysuiFlags=0x${currentSysuiFlags.toString(16)} imeDrawsImeNavBar=$currentImeDrawsImeNavBar")
        pw.println("  darkIntensity=$darkIntensity lumaSampling=$isLumaSamplingEnabled transitionMode=$transitionMode")
        val lp = lastLayoutParams
        if (lp != null) {
            pw.println("  window: type=${lp.type} title=${lp.title} size=${lp.width}x${lp.height} gravity=${lp.gravity} flags=0x${lp.flags.toString(16)}")
            lp.providedInsets?.forEach { provider ->
                pw.println("  providedInset: type=${provider.type} index=${provider.index} source=${provider.source} size=${provider.insetsSize} flags=0x${provider.flags.toString(16)}")
            }
        } else {
            pw.println("  window: none")
        }
        gestureHandleView?.dump("  ", pw)
        threeButtonNavView?.dump("  ", pw)
    }

    private fun recreateIfNeeded(reason: String) {
        if (isDestroyed || !isSystemUiBound) return

        // Always report non-large-screen taskbar status to SystemUI (TaskbarManagerImpl.java:912).
        notifyTaskbarStatusDisabled()

        val enabled = hasSystemDecorations &&
            NavBarVisibilityPolicy.isNavBarWindowEnabled(currentSysuiFlags)
        if (!enabled) {
            Log.i(TAG, "recreateIfNeeded($reason): navbar disabled or no system decorations; removing window")
            removeWindowAndContent()
            return
        }

        val host = ensureWindowHost()
        val ctx = host.windowContext
        val res = ctx.resources
        val dims = PhoneNavBarWindowParams.resolveDimensions(
            resources = res,
            leftEdgeSensitivityPx = host.getLeftGestureSensitivityPx(),
            rightEdgeSensitivityPx = host.getRightGestureSensitivityPx(),
        )
        currentImeDrawsImeNavBar = PhoneNavBarWindowParams.resolveImeDrawsImeNavBar(res)

        val lp = PhoneNavBarWindowParams.create(
            context = ctx,
            insetsOwner = insetsOwner,
            navBarMode = currentNavBarMode,
            dims = dims,
            display = host.display,
            isRunningInTestHarness = isRunningInTestHarness,
        )
        lastLayoutParams = lp

        val root = ensureRootLayout(ctx)
        rebuildContentViews(root, ctx, host.display?.rotation ?: Surface.ROTATION_0)
        applyCurrentUiState()

        if (!isWindowAttached) {
            attachWindowWithRetry(host, root, lp, reason)
        } else {
            try {
                host.updateViewLayout(root, lp)
                Log.i(
                    TAG,
                    "Updated phone navbar window ($reason): mode=$currentNavBarMode size=${lp.width}x${lp.height} gravity=${lp.gravity}",
                )
            } catch (e: RuntimeException) {
                Log.e(TAG, "updateViewLayout failed ($reason)", e)
            }
        }
    }

    private fun ensureWindowHost(): PhoneNavBarWindowHost {
        windowHost?.let { return it }
        val created = windowHostFactory(serviceContext, mainHandler)
        created.registerComponentCallbacks(componentCallbacks)
        created.registerGestureSensitivityObserver {
            mainHandler.post {
                if (isSystemUiBound && !isDestroyed && isWindowAttached) {
                    recreateIfNeeded("gestureSensitivityChanged")
                }
            }
        }
        windowHost = created
        return created
    }

    private fun ensureRootLayout(ctx: Context): FrameLayout {
        rootLayout?.let { return it }
        return FrameLayout(ctx).apply {
            clipChildren = false
            clipToPadding = false
            addOnAttachStateChangeListener(attachStateListener)
        }.also { rootLayout = it }
    }

    private fun rebuildContentViews(root: FrameLayout, ctx: Context, rotation: Int) {
        destroyContentViews()
        root.removeAllViews()

        if (PhoneNavBarLayoutSpec.isThreeButtonMode(currentNavBarMode)) {
            val navView = ThreeButtonNavView(
                context = ctx,
                displayId = Display.DEFAULT_DISPLAY,
                callbacks = threeButtonCallbacks,
                handler = mainHandler,
            ).apply {
                setAssistantLongPressEnabled(assistantLongPressEnabled)
                setWallpaperVisible(wallpaperVisible)
                onDarkIntensityChanged(darkIntensity)
                onTransitionModeUpdated(transitionMode, checkBarModes = false)
                layoutForRotation(rotation = rotation, flipBySetting = flipButtonOrder)
            }
            threeButtonNavView = navView
            root.addView(
                navView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        } else {
            val handleView = GestureHandleView(
                context = ctx,
                samplerFactory = samplerFactory,
            ).apply {
                onNavigationBarLumaSamplingEnabled(isLumaSamplingEnabled)
                setAppTransitionPending(isAppTransitionPending)
                onDarkIntensityChanged(darkIntensity)
            }
            gestureHandleView = handleView
            root.addView(
                handleView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        }
    }

    private fun applyCurrentUiState() {
        val isUnlocked = isUserUnlocked()
        val vis = NavBarVisibilityPolicy.evaluate(
            navBarMode = currentNavBarMode,
            sysuiFlags = currentSysuiFlags,
            imeDrawsImeNavBar = currentImeDrawsImeNavBar,
            isUserSetupComplete = isUserSetupComplete,
            isUserUnlocked = isUnlocked,
        )
        currentVisibility = vis
        val navBarHidden = (currentSysuiFlags and NavBarSysUiFlags.NAV_BAR_HIDDEN) != 0L
        gestureHandleView?.applyVisibility(
            handleVisible = vis.gestureHandleVisible,
            navBarHidden = navBarHidden,
        )
        threeButtonNavView?.applyVisibility(vis = vis, navBarHidden = navBarHidden)
        rootLayout?.requestLayout()
    }

    private fun attachWindowWithRetry(
        host: PhoneNavBarWindowHost,
        root: FrameLayout,
        lp: WindowManager.LayoutParams,
        reason: String,
    ) {
        cancelPendingAddRetry()
        addRetryCount = 0
        tryAddWindow(host, root, lp, reason)
    }

    private fun tryAddWindow(
        host: PhoneNavBarWindowHost,
        root: FrameLayout,
        lp: WindowManager.LayoutParams,
        reason: String,
    ) {
        if (isDestroyed || !isSystemUiBound || isWindowAttached) return
        try {
            host.addView(root, lp)
            isWindowAttached = true
            addRetryCount = 0
            Log.i(
                TAG,
                "Attached phone TYPE_NAVIGATION_BAR window ($reason): mode=$currentNavBarMode size=${lp.width}x${lp.height} gravity=${lp.gravity}",
            )
        } catch (e: WindowManager.BadTokenException) {
            scheduleAddRetry(host, root, lp, reason, e)
        } catch (e: WindowManager.InvalidDisplayException) {
            scheduleAddRetry(host, root, lp, reason, e)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to add phone TYPE_NAVIGATION_BAR window ($reason)", e)
        }
    }

    private fun scheduleAddRetry(
        host: PhoneNavBarWindowHost,
        root: FrameLayout,
        lp: WindowManager.LayoutParams,
        reason: String,
        error: RuntimeException,
    ) {
        if (addRetryCount >= MAX_ADD_RETRIES) {
            Log.e(TAG, "Exhausted $MAX_ADD_RETRIES retries adding TYPE_NAVIGATION_BAR window ($reason)", error)
            return
        }
        val delayMs = INITIAL_RETRY_DELAY_MS shl addRetryCount
        addRetryCount++
        Log.w(TAG, "Retrying TYPE_NAVIGATION_BAR addView in ${delayMs}ms (attempt $addRetryCount/$MAX_ADD_RETRIES, $reason)", error)
        val task = Runnable {
            pendingAddRetry = null
            tryAddWindow(host, root, lastLayoutParams ?: lp, reason)
        }
        pendingAddRetry = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun cancelPendingAddRetry() {
        pendingAddRetry?.let { mainHandler.removeCallbacks(it) }
        pendingAddRetry = null
    }

    private fun removeWindowAndContent() {
        cancelPendingAddRetry()
        destroyContentViews()
        val root = rootLayout
        val host = windowHost
        if (root != null) {
            root.removeAllViews()
            if (isWindowAttached && host != null) {
                try {
                    host.removeViewImmediate(root)
                    Log.i(TAG, "Removed phone TYPE_NAVIGATION_BAR window")
                } catch (e: RuntimeException) {
                    Log.w(TAG, "Failed to remove phone TYPE_NAVIGATION_BAR window", e)
                }
            }
        }
        isWindowAttached = false
        lastLayoutParams = null
    }

    private fun destroyContentViews() {
        gestureHandleView?.onDestroy()
        gestureHandleView = null
        threeButtonNavView?.onDestroy()
        threeButtonNavView = null
    }

    private fun notifyTaskbarStatusDisabled() {
        val proxy = systemUiProxy ?: return
        try {
            proxy.notifyTaskbarStatus(/* visible= */ false, /* stashed= */ false)
        } catch (e: RemoteException) {
            Log.w(TAG, "ISystemUiProxy.notifyTaskbarStatus(false, false) failed", e)
        }
    }

    private fun ensureObserversRegistered() {
        if (observersRegistered) return
        try {
            val cr = serviceContext.contentResolver
            cr.registerContentObserver(
                Settings.Secure.getUriFor(SETTINGS_NAVBAR_KEY_ORDER),
                false,
                settingsObserver,
            )
            cr.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.USER_SETUP_COMPLETE),
                false,
                settingsObserver,
            )
            serviceContext.registerReceiver(
                shutdownReceiver,
                IntentFilter(Intent.ACTION_SHUTDOWN),
                Context.RECEIVER_NOT_EXPORTED,
            )
            observersRegistered = true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to register navbar settings/shutdown observers", e)
        }
    }

    private fun unregisterObservers() {
        if (!observersRegistered) return
        observersRegistered = false
        try {
            serviceContext.contentResolver.unregisterContentObserver(settingsObserver)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to unregister navbar settings observer", e)
        }
        try {
            serviceContext.unregisterReceiver(shutdownReceiver)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to unregister shutdown receiver", e)
        }
    }

    private fun refreshSettingsFromProvider() {
        try {
            val cr = serviceContext.contentResolver
            flipButtonOrder = Settings.Secure.getInt(cr, SETTINGS_NAVBAR_KEY_ORDER, 0) != 0
            isUserSetupComplete = Settings.Secure.getInt(cr, Settings.Secure.USER_SETUP_COMPLETE, 1) != 0
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to read navbar settings", e)
        }
    }

    private fun isUserUnlocked(): Boolean = try {
        serviceContext.getSystemService(UserManager::class.java)?.isUserUnlocked ?: true
    } catch (_: RuntimeException) {
        true
    }

    companion object {
        private const val TAG = "PhoneNavBarController"
        private const val SETTINGS_NAVBAR_KEY_ORDER = "navigationbar_key_order"
        private const val ALPHA_CUTOFF_THRESHOLD = 0.01f
        private const val MAX_ADD_RETRIES = 5
        private const val INITIAL_RETRY_DELAY_MS = 100L
    }
}
