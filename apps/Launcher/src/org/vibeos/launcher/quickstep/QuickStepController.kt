/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.quickstep

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.WindowConfiguration
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import android.util.Log
import android.view.Display
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.RemoteAnimationTarget
import android.view.SurfaceControl
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.window.TaskSnapshot
import android.window.TransitionInfo
import com.android.internal.os.IResultReceiver
import com.android.systemui.shared.recents.ISystemUiProxy
import com.android.systemui.shared.system.ActivityManagerWrapper
import com.android.systemui.shared.system.InputMonitorCompat
import com.android.wm.shell.recents.IRecentTasks
import com.android.wm.shell.recents.IRecentTasksListener
import com.android.wm.shell.recents.IRecentsAnimationController
import com.android.wm.shell.recents.IRecentsAnimationRunner
import com.android.wm.shell.shared.GroupedTaskInfo
import com.android.wm.shell.shared.IShellTransitions
import java.io.PrintWriter
import org.vibeos.launcher.MainActivity
import org.vibeos.launcher.recents.QuickSwitchDirection
import org.vibeos.launcher.recents.RecentsActivity
import org.vibeos.launcher.recents.RecentsModelSpec
import org.vibeos.launcher.recents.RecentsRepository

/**
 * Callbacks exposed by the active [MainActivity] so [QuickStepController] can coordinate
 * in-process Home gestures and unified Home+Recents transitions without a second window.
 */
interface HomeHostCallbacks {
    val isActivityResumed: Boolean
    val isRecentsOpen: Boolean
    val hasOpenLayer: Boolean
    fun openRecents(previousAppTaskId: Int)
    fun closeRecents()
    fun resetToHome()
    fun getDecorView(): View?
}

/** Callbacks exposed by fallback [RecentsActivity] when a third-party launcher holds ROLE_HOME. */
interface FallbackRecentsHostCallbacks {
    val isActivityResumed: Boolean
    fun dismissRecents(toHome: Boolean)
    fun getDecorView(): View?
}

/**
 * Process-wide QuickStep & Recents coordinator for VibeLauncher.
 *
 * Bridges [VibeTouchInteractionService] (SystemUI `ILauncherProxy` + `InputMonitorCompat`),
 * WM Shell (`IRecentTasks` / `IRecentsAnimationRunner` / `IRecentsAnimationController`),
 * [MainActivity] (unified Home + Recents), and [RecentsActivity] (3rd-party launcher fallback).
 */
class QuickStepController private constructor(private val appContext: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    val recentsRepository = RecentsRepository(appContext)

    @Volatile
    private var systemUiProxy: ISystemUiProxy? = null

    @Volatile
    private var recentTasks: IRecentTasks? = null

    @Volatile
    private var shellTransitions: IShellTransitions? = null

    @Volatile
    var sysuiStateFlags: Long = 0L
        private set

    @Volatile
    var navBarMode: Int = NavBarMode.GESTURAL
        private set

    @Volatile
    private var homeHost: HomeHostCallbacks? = null

    @Volatile
    private var fallbackRecentsHost: FallbackRecentsHostCallbacks? = null

    private var activeInputMonitor: InputMonitorCompat? = null
    private var activeTransition: RecentsTransitionSession? = null
    private var activeGesture: GestureInputSession? = null
    private var cachedPendingIntent: PendingIntent? = null
    private var lastGestureTarget: String = "none"
    private var lastRecentsSourceTaskId: Int = -1
    private var recentTasksListenerRegistered = false

    private val recentTasksListener = object : IRecentTasksListener.Stub() {
        override fun onRecentTasksChanged(updatedFlags: Int) {
            recentsRepository.refreshAsync()
        }

        override fun onRunningTaskAppeared(taskInfo: android.app.ActivityManager.RunningTaskInfo) {}
        override fun onRunningTaskVanished(taskInfo: android.app.ActivityManager.RunningTaskInfo) {}
        override fun onRunningTaskChanged(taskInfo: android.app.ActivityManager.RunningTaskInfo) {}
        override fun onTaskMovedToFront(taskToFront: GroupedTaskInfo) {}
        override fun onTaskMinimized(taskInfo: android.app.ActivityManager.RunningTaskInfo) {}
        override fun onTaskInfoChanged(taskInfo: android.app.ActivityManager.RunningTaskInfo) {}
        override fun onVisibleTasksChanged(visibleTasks: Array<GroupedTaskInfo>) {}
    }

    fun attachHomeHost(host: HomeHostCallbacks) {
        homeHost = host
    }

    fun detachHomeHost(host: HomeHostCallbacks) {
        if (homeHost === host) {
            homeHost = null
        }
    }

    fun attachFallbackRecentsHost(host: FallbackRecentsHostCallbacks) {
        fallbackRecentsHost = host
    }

    fun detachFallbackRecentsHost(host: FallbackRecentsHostCallbacks) {
        if (fallbackRecentsHost === host) {
            fallbackRecentsHost = null
        }
    }

    fun setInputMonitor(monitor: InputMonitorCompat?) {
        activeInputMonitor = monitor
    }

    fun updateNavBarMode(mode: Int) {
        navBarMode = mode
    }

    fun onSystemUiStateChanged(stateFlags: Long, displayId: Int) {
        if (displayId == Display.DEFAULT_DISPLAY) {
            sysuiStateFlags = stateFlags
        }
    }

    fun onInitialize(params: Bundle) {
        mainHandler.post {
            unregisterRecentTasksListenerLocked()
            val sysUiBinder = params.getBinder(ISystemUiProxy.DESCRIPTOR)
            val recentTasksBinder = params.getBinder(IRecentTasks.DESCRIPTOR)
            val transitionsBinder = params.getBinder(IShellTransitions.DESCRIPTOR)

            systemUiProxy = sysUiBinder?.let { ISystemUiProxy.Stub.asInterface(it) }
            recentTasks = recentTasksBinder?.let { IRecentTasks.Stub.asInterface(it) }
            shellTransitions = transitionsBinder?.let { IShellTransitions.Stub.asInterface(it) }

            recentsRepository.setRecentTasksProxy(recentTasks)

            val rt = recentTasks
            if (rt != null) {
                try {
                    rt.registerRecentTasksListener(recentTasksListener)
                    recentTasksListenerRegistered = true
                } catch (e: RemoteException) {
                    Log.e(TAG, "Failed to register IRecentTasksListener", e)
                }
            } else {
                Log.w(TAG, "onInitialize bundle missing IRecentTasks binder")
            }
            Log.i(
                TAG,
                "QuickStep initialized (sysUi=${systemUiProxy != null}, recentTasks=${recentTasks != null}, " +
                    "transitions=${shellTransitions != null})",
            )
        }
    }

    fun onServiceDisconnected() {
        mainHandler.post {
            activeGesture?.cancel()
            activeGesture = null
            activeTransition?.forceFinish(toHome = false, sendUserLeaveHint = false)
            activeTransition = null
            unregisterRecentTasksListenerLocked()
            recentsRepository.setRecentTasksProxy(null)
            systemUiProxy = null
            recentTasks = null
            shellTransitions = null
            activeInputMonitor = null
        }
    }

    /** Handles bottom-edge MotionEvents delivered by [VibeTouchInteractionService]'s InputMonitor. */
    fun onInputEvent(event: MotionEvent) {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            // Do not interrupt a settling transition; wait for it to finish cleanly.
            if (activeTransition?.isSettling == true) {
                return
            }
            if (!SystemUiGesturePolicy.canStartSystemGesture(sysuiStateFlags, navBarMode)) {
                return
            }
            if (recentsRepository.isLockTaskActive()) {
                return
            }
            val metrics = displayMetrics()
            val gestureInsetBottom = bottomGestureInsetPx()
            if (!HitRegionSpec.isInBottomGestureRegion(
                    x = event.rawX,
                    y = event.rawY,
                    displayWidth = metrics.width,
                    displayHeight = metrics.height,
                    gestureInsetBottomPx = gestureInsetBottom,
                )
            ) {
                return
            }
            activeGesture?.cancel()
            val origin = resolveGestureOrigin()
            activeGesture = GestureInputSession(
                origin = origin,
                displayWidth = metrics.width,
                displayHeight = metrics.height,
                density = metrics.density,
                startCornerRadiusPx = displayCornerRadiusPx(metrics.density),
                cardCornerRadiusPx = CARD_CORNER_RADIUS_DP * metrics.density,
            ).also { it.onDown(event) }
            return
        }

        val session = activeGesture ?: return
        when (action) {
            MotionEvent.ACTION_MOVE -> session.onMove(event)
            MotionEvent.ACTION_UP -> {
                session.onUp(event, canceled = false)
                activeGesture = null
            }
            MotionEvent.ACTION_CANCEL -> {
                session.onUp(event, canceled = true)
                activeGesture = null
            }
        }
    }

    /** Called by SystemUI when the 3-button Overview button or Alt+Tab is toggled. */
    fun onOverviewToggle() {
        mainHandler.post {
            if (!SystemUiGesturePolicy.isOverviewAllowed(sysuiStateFlags) ||
                recentsRepository.isLockTaskActive()
            ) {
                Log.d(TAG, "onOverviewToggle ignored: overview disabled or lock-task active")
                return@post
            }
            ActivityManagerWrapper.getInstance().closeSystemWindows(CLOSE_SYSTEM_WINDOWS_RECENTS)
            val home = homeHost
            if (home != null && home.isActivityResumed) {
                if (home.isRecentsOpen) {
                    val prevTaskId = lastRecentsSourceTaskId
                    home.closeRecents()
                    if (prevTaskId > 0) {
                        recentsRepository.launchTaskById(prevTaskId)
                        lastRecentsSourceTaskId = -1
                    }
                } else {
                    lastRecentsSourceTaskId = -1
                    recentsRepository.refreshAsync()
                    home.openRecents(previousAppTaskId = -1)
                    notifyOverviewShown(true)
                }
                return@post
            }
            val fallback = fallbackRecentsHost
            if (fallback != null && fallback.isActivityResumed) {
                fallback.dismissRecents(toHome = false)
                return@post
            }
            // An app is in the foreground: start a Shell recents transition settling into Recents.
            startOverviewFromApp()
        }
    }

    fun onOverviewShown(triggeredFromAltTab: Boolean) {
        mainHandler.post {
            if (!SystemUiGesturePolicy.isOverviewAllowed(sysuiStateFlags) ||
                recentsRepository.isLockTaskActive()
            ) {
                return@post
            }
            ActivityManagerWrapper.getInstance().closeSystemWindows(CLOSE_SYSTEM_WINDOWS_RECENTS)
            val home = homeHost
            if (home != null && home.isActivityResumed) {
                if (!home.isRecentsOpen) {
                    lastRecentsSourceTaskId = -1
                    recentsRepository.refreshAsync()
                    home.openRecents(previousAppTaskId = -1)
                    notifyOverviewShown(true)
                }
                return@post
            }
            val fallback = fallbackRecentsHost
            if (fallback != null && fallback.isActivityResumed) return@post
            startOverviewFromApp()
        }
    }

    fun onOverviewHidden(triggeredFromAltTab: Boolean, triggeredFromHomeKey: Boolean) {
        mainHandler.post {
            val home = homeHost
            if (home != null && home.isRecentsOpen) {
                val prevTaskId = lastRecentsSourceTaskId
                home.closeRecents()
                notifyOverviewShown(false)
                if (!triggeredFromHomeKey && prevTaskId > 0) {
                    recentsRepository.launchTaskById(prevTaskId)
                }
                lastRecentsSourceTaskId = -1
                return@post
            }
            val fallback = fallbackRecentsHost
            if (fallback != null && fallback.isActivityResumed) {
                fallback.dismissRecents(toHome = triggeredFromHomeKey)
                notifyOverviewShown(false)
            }
        }
    }

    fun onCloseSystemDialogs() {
        mainHandler.post {
            val home = homeHost
            if (home != null && home.isRecentsOpen) {
                home.closeRecents()
                notifyOverviewShown(false)
            }
        }
    }

    /** Called by the 3-button navigation bar Home button (matches Launcher3 `OverviewCommandHelper.HOME`). */
    fun navigateHomeFromNavBar() {
        mainHandler.post {
            val home = homeHost
            if (home != null && home.isActivityResumed) {
                if (home.isRecentsOpen) {
                    home.closeRecents()
                    notifyOverviewShown(false)
                } else if (home.hasOpenLayer) {
                    home.resetToHome()
                }
                return@post
            }
            val fallback = fallbackRecentsHost
            if (fallback != null && fallback.isActivityResumed) {
                fallback.dismissRecents(toHome = true)
                notifyOverviewShown(false)
                return@post
            }
            val homeIntent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                appContext.startActivity(homeIntent)
            } catch (e: RuntimeException) {
                Log.e(TAG, "Failed to launch Home activity from 3-button Home key", e)
            }
        }
    }

    fun notifyOverviewShown(shown: Boolean) {
        val proxy = systemUiProxy ?: return
        try {
            if (shown) {
                proxy.onOverviewShown(Display.DEFAULT_DISPLAY)
            } else {
                proxy.onOverviewHidden(Display.DEFAULT_DISPLAY)
            }
        } catch (e: RemoteException) {
            Log.w(TAG, "Failed to notify SystemUI overview visibility=$shown", e)
        }
    }

    fun isOwnPackageDefaultHome(): Boolean {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = appContext.packageManager.resolveActivity(
            homeIntent,
            PackageManager.MATCH_DEFAULT_ONLY,
        )
        return resolved?.activityInfo?.packageName == appContext.packageName
    }

    fun dump(pw: PrintWriter) {
        pw.println("VibeLauncher QuickStepController:")
        pw.println("  package=${appContext.packageName}")
        pw.println("  defaultHome=${isOwnPackageDefaultHome()}")
        pw.println("  navBarMode=$navBarMode")
        pw.println("  sysuiStateFlags=0x${sysuiStateFlags.toString(16)}")
        pw.println("  systemUiProxy=${systemUiProxy != null}")
        pw.println("  recentTasks=${recentTasks != null}")
        pw.println("  shellTransitions=${shellTransitions != null}")
        pw.println("  inputMonitorActive=${activeInputMonitor != null}")
        pw.println("  homeHostAttached=${homeHost != null} resumed=${homeHost?.isActivityResumed == true} recentsOpen=${homeHost?.isRecentsOpen == true}")
        pw.println("  fallbackRecentsAttached=${fallbackRecentsHost != null} resumed=${fallbackRecentsHost?.isActivityResumed == true}")
        pw.println("  activeTransition=${activeTransition != null}")
        pw.println("  cachedRecentTasks=${recentsRepository.tasks.value.size}")
        pw.println("  lastGestureTarget=$lastGestureTarget")
    }

    private fun resolveGestureOrigin(): GestureOrigin {
        if (SystemUiGesturePolicy.isKeyguardOccluded(sysuiStateFlags)) {
            return GestureOrigin.LOCKED_OCCLUDED
        }
        val home = homeHost
        if (home != null && home.isActivityResumed) {
            return when {
                home.isRecentsOpen -> GestureOrigin.HOME_RECENTS
                home.hasOpenLayer -> GestureOrigin.HOME_LAYER_OPEN
                else -> GestureOrigin.HOME_IDLE
            }
        }
        return GestureOrigin.APP
    }

    private fun startOverviewFromApp() {
        val metrics = displayMetrics()
        val session = startRecentsTransitionSession(
            displayWidth = metrics.width,
            displayHeight = metrics.height,
            startCornerRadiusPx = displayCornerRadiusPx(metrics.density),
            cardCornerRadiusPx = CARD_CORNER_RADIUS_DP * metrics.density,
            immediateTarget = GestureTarget.RECENTS,
        )
        if (session == null) {
            // IRecentTasks is unavailable: log clearly and launch the Recents/Home component directly.
            Log.e(TAG, "Cannot start Shell recents transition for Overview button: IRecentTasks unavailable")
        }
    }

    private fun startRecentsTransitionSession(
        displayWidth: Int,
        displayHeight: Int,
        startCornerRadiusPx: Float,
        cardCornerRadiusPx: Float,
        immediateTarget: GestureTarget? = null,
    ): RecentsTransitionSession? {
        val rt = recentTasks
        if (rt == null) {
            Log.e(TAG, "startRecentsTransitionSession failed: IRecentTasks is null")
            return null
        }

        // Clean up any stale unfinished transition before starting a new one.
        activeTransition?.forceFinish(toHome = false, sendUserLeaveHint = false)
        activeTransition = null

        val useUnifiedHome = isOwnPackageDefaultHome()
        val fillInIntent = if (useUnifiedHome) {
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .setComponent(ComponentName(appContext, MainActivity::class.java))
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Intent.ACTION_MAIN)
                .setComponent(ComponentName(appContext, RecentsActivity::class.java))
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val options = ActivityOptions.makeBasic().apply {
            setPendingIntentBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS,
            )
            setTransientLaunch()
            setLaunchDisplayId(Display.DEFAULT_DISPLAY)
        }

        val session = RecentsTransitionSession(
            useUnifiedHome = useUnifiedHome,
            displayWidth = displayWidth,
            displayHeight = displayHeight,
            startCornerRadiusPx = startCornerRadiusPx,
            cardCornerRadiusPx = cardCornerRadiusPx,
            pendingTargetOnStart = immediateTarget,
        )
        activeTransition = session

        try {
            rt.startRecentsTransition(
                getOrCreateRecentsPendingIntent(),
                fillInIntent,
                options.toBundle(),
                /* wct= */ null,
                appContext.iApplicationThread,
                session.runnerStub,
            )
        } catch (e: RemoteException) {
            Log.e(TAG, "IRecentTasks.startRecentsTransition threw RemoteException", e)
            activeTransition = null
            return null
        }
        return session
    }

    private fun getOrCreateRecentsPendingIntent(): PendingIntent {
        cachedPendingIntent?.let { return it }
        val creatorOpts = ActivityOptions.makeBasic().apply {
            setPendingIntentCreatorBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
            )
            setLaunchDisplayId(Display.DEFAULT_DISPLAY)
            launchWindowingMode = WindowConfiguration.WINDOWING_MODE_FULLSCREEN
        }
        val pi = PendingIntent.getActivity(
            appContext,
            0,
            Intent().setPackage(appContext.packageName),
            PendingIntent.FLAG_MUTABLE or
                PendingIntent.FLAG_ALLOW_UNSAFE_IMPLICIT_INTENT or
                Intent.FILL_IN_COMPONENT or
                PendingIntent.FLAG_CANCEL_CURRENT,
            creatorOpts.toBundle(),
        )
        cachedPendingIntent = pi
        return pi
    }

    private fun unregisterRecentTasksListenerLocked() {
        if (recentTasksListenerRegistered) {
            try {
                recentTasks?.unregisterRecentTasksListener(recentTasksListener)
            } catch (e: RemoteException) {
                Log.w(TAG, "Failed to unregister IRecentTasksListener", e)
            }
            recentTasksListenerRegistered = false
        }
    }

    private data class DisplayMetricsSnapshot(
        val width: Int,
        val height: Int,
        val density: Float,
    )

    private fun displayMetrics(): DisplayMetricsSnapshot {
        val wm = appContext.getSystemService(WindowManager::class.java)
        val bounds = wm?.currentWindowMetrics?.bounds
        val dm = appContext.resources.displayMetrics
        return DisplayMetricsSnapshot(
            width = bounds?.width()?.takeIf { it > 0 } ?: dm.widthPixels,
            height = bounds?.height()?.takeIf { it > 0 } ?: dm.heightPixels,
            density = dm.density.coerceAtLeast(1f),
        )
    }

    private fun bottomGestureInsetPx(): Float {
        val res = appContext.resources
        val id = res.getIdentifier("navigation_bar_gesture_height", "dimen", "android")
        val dimenPx = if (id != 0) res.getDimensionPixelSize(id).toFloat() else 0f
        val minPx = MIN_BOTTOM_GESTURE_HEIGHT_DP * res.displayMetrics.density
        return maxOf(dimenPx, minPx)
    }

    private fun displayCornerRadiusPx(density: Float): Float {
        val res = appContext.resources
        val id = res.getIdentifier("rounded_corner_radius", "dimen", "android")
        val px = if (id != 0) res.getDimensionPixelSize(id).toFloat() else 0f
        return if (px > 0f) px else DEFAULT_DISPLAY_CORNER_RADIUS_DP * density
    }

    /**
     * Tracks a single bottom-edge pointer sequence from `ACTION_DOWN` through `ACTION_UP`/`CANCEL`.
     *
     * When [origin] is a Home state (`HOME_IDLE` / `HOME_LAYER_OPEN` / `HOME_RECENTS`), handles the
     * entire gesture **in-process** with zero WM Shell transition so Home never shrinks or
     * re-attaches. When [origin] is `APP`, drives a live [RecentsTransitionSession].
     */
    private inner class GestureInputSession(
        private val origin: GestureOrigin,
        private val displayWidth: Int,
        private val displayHeight: Int,
        private val density: Float,
        private val startCornerRadiusPx: Float,
        private val cardCornerRadiusPx: Float,
    ) {
        private val touchSlopPx = ViewConfiguration.get(appContext).scaledTouchSlop.toFloat()
        private val pauseClassifier = MotionPauseClassifier(density = density)
        private val velocityTracker: VelocityTracker = VelocityTracker.obtain()
        // AOSP MotionPauseDetector.SystemVelocityProvider: its own tracker, fed the moves after slop.
        private val pauseVelocityTracker: VelocityTracker = VelocityTracker.obtain()
        private val forcePause = Runnable { onPauseChanged(pauseClassifier.onForcePauseTimeout()) }

        private var downX = 0f
        private var downY = 0f
        private var passedSlop = false
        private var pauseNotified = false
        private var transition: RecentsTransitionSession? = null
        private var initialTopTaskId: Int = -1

        fun onDown(event: MotionEvent) {
            downX = event.rawX
            downY = event.rawY
            pauseClassifier.reset()
            velocityTracker.addMovement(event)
            if (origin == GestureOrigin.APP) {
                initialTopTaskId = recentsRepository.getTopRunningTask()?.taskId ?: -1
            }
        }

        fun onMove(event: MotionEvent) {
            velocityTracker.addMovement(event)
            val dx = event.rawX - downX
            val dy = event.rawY - downY

            if (!passedSlop) {
                if (!GestureClassifier.hasPassedSlop(dx, dy, touchSlopPx)) {
                    return
                }
                // Only capture upward or horizontal bottom-bar gestures; ignore downward swipes.
                if (dy > touchSlopPx * 0.5f) {
                    return
                }
                passedSlop = true
                activeInputMonitor?.pilferPointers()
                if (origin == GestureOrigin.APP) {
                    transition = startRecentsTransitionSession(
                        displayWidth = displayWidth,
                        displayHeight = displayHeight,
                        startCornerRadiusPx = startCornerRadiusPx,
                        cardCornerRadiusPx = cardCornerRadiusPx,
                    )
                }
            }

            val isHorizontal = GestureClassifier.isHorizontalQuickSwitchAngle(dx, dy, touchSlopPx)
            val overviewAllowed = SystemUiGesturePolicy.isOverviewAllowed(sysuiStateFlags)
            // AOSP OtherActivityInputConsumer: pauses count only once the finger is far enough up.
            val minSwipeMet = -dy >= MotionPauseClassifier.MIN_DISPLACEMENT_DP * density
            pauseVelocityTracker.addMovement(event)
            pauseVelocityTracker.computeCurrentVelocity(1)
            mainHandler.removeCallbacks(forcePause)
            mainHandler.postDelayed(forcePause, MotionPauseClassifier.FORCE_PAUSE_TIMEOUT_MS)
            onPauseChanged(
                pauseClassifier.addVelocity(
                    velocityYPxPerMs = pauseVelocityTracker.yVelocity,
                    disallowPause = !minSwipeMet || isHorizontal || !overviewAllowed ||
                        origin == GestureOrigin.LOCKED_OCCLUDED,
                ),
            )

            if (origin == GestureOrigin.APP) {
                val transform = AppWindowTransformSpec.computeDragTransform(
                    dxPx = dx,
                    dyPx = dy,
                    displayWidthPx = displayWidth,
                    displayHeightPx = displayHeight,
                    startCornerRadiusPx = startCornerRadiusPx,
                    cardCornerRadiusPx = cardCornerRadiusPx,
                )
                transition?.applyLiveDragTransform(transform)
            }
        }

        private fun onPauseChanged(paused: Boolean) {
            if (paused && !pauseNotified) {
                pauseNotified = true
                performPauseHaptic()
                if (origin == GestureOrigin.APP) {
                    if (initialTopTaskId > 0) {
                        recentsRepository.captureSnapshotAsync(initialTopTaskId)
                    }
                    recentsRepository.refreshAsync(captureTopTaskId = initialTopTaskId)
                    if (isOwnPackageDefaultHome()) {
                        homeHost?.openRecents(previousAppTaskId = initialTopTaskId)
                    }
                } else if (origin == GestureOrigin.HOME_IDLE || origin == GestureOrigin.HOME_LAYER_OPEN) {
                    lastRecentsSourceTaskId = -1
                    recentsRepository.refreshAsync()
                    homeHost?.openRecents(previousAppTaskId = -1)
                    notifyOverviewShown(true)
                }
            } else if (!paused && pauseNotified && origin == GestureOrigin.APP) {
                // User moved fast after pausing (AOSP: faster than motion_pause_detector_speed_fast)
                // -> returning to Home, hide Recents preview.
                pauseNotified = false
                if (isOwnPackageDefaultHome()) {
                    homeHost?.closeRecents()
                }
            }
        }

        fun onUp(event: MotionEvent, canceled: Boolean) {
            mainHandler.removeCallbacks(forcePause)
            pauseVelocityTracker.recycle()
            velocityTracker.addMovement(event)
            velocityTracker.computeCurrentVelocity(1000)
            val vx = velocityTracker.xVelocity
            val vy = velocityTracker.yVelocity
            velocityTracker.recycle()

            if (!passedSlop) {
                transition?.forceFinish(toHome = false, sendUserLeaveHint = false)
                transition = null
                return
            }

            val dx = event.rawX - downX
            val dy = event.rawY - downY
            val currentTasks = recentsRepository.tasks.value
            val currentTaskId = if (origin == GestureOrigin.APP) initialTopTaskId else -1
            val hasNext = RecentsModelSpec.resolveQuickSwitchTarget(
                tasks = currentTasks,
                currentTaskId = currentTaskId,
                direction = QuickSwitchDirection.NEXT_OLDER,
            ) != null
            val hasPrev = RecentsModelSpec.resolveQuickSwitchTarget(
                tasks = currentTasks,
                currentTaskId = currentTaskId,
                direction = QuickSwitchDirection.PREV_NEWER,
            ) != null

            val target = GestureClassifier.classifyRelease(
                GestureReleaseInput(
                    origin = origin,
                    dxPx = dx,
                    dyPx = dy,
                    velocityXPxPerSec = vx,
                    velocityYPxPerSec = vy,
                    isPaused = pauseClassifier.isPaused,
                    isCanceled = canceled,
                    overviewAllowed = SystemUiGesturePolicy.isOverviewAllowed(sysuiStateFlags),
                    hasNextTask = hasNext,
                    hasPrevTask = hasPrev,
                    density = density,
                    displayHeightPx = displayHeight,
                ),
            )
            lastGestureTarget = "${origin.name}->${target.name}"

            when (origin) {
                GestureOrigin.HOME_IDLE,
                GestureOrigin.HOME_LAYER_OPEN,
                GestureOrigin.HOME_RECENTS -> handleHomeInProcessRelease(target)

                GestureOrigin.LOCKED_OCCLUDED -> {
                    if (target == GestureTarget.HOME) {
                        val homeIntent = Intent(Intent.ACTION_MAIN)
                            .addCategory(Intent.CATEGORY_HOME)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        try {
                            appContext.startActivity(homeIntent)
                        } catch (e: RuntimeException) {
                            Log.w(TAG, "Failed to return to keyguard/home from occluded app", e)
                        }
                    }
                }

                GestureOrigin.APP -> {
                    val active = transition
                    if (active != null) {
                        active.settleTo(target, initialTopTaskId)
                    } else if (target == GestureTarget.HOME) {
                        // Transition could not start (e.g. IRecentTasks null); log explicitly.
                        Log.e(TAG, "No active Shell RecentsTransition for APP->HOME release")
                    }
                }
            }
        }

        fun cancel() {
            mainHandler.removeCallbacks(forcePause)
            pauseVelocityTracker.recycle()
            velocityTracker.recycle()
            transition?.forceFinish(toHome = false, sendUserLeaveHint = false)
            transition = null
        }

        private fun handleHomeInProcessRelease(target: GestureTarget) {
            val home = homeHost ?: return
            when (target) {
                GestureTarget.HOME -> {
                    if (home.isRecentsOpen) {
                        home.closeRecents()
                        notifyOverviewShown(false)
                    } else if (home.hasOpenLayer) {
                        home.resetToHome()
                    }
                    // When already on HOME_IDLE, intentionally stay calmly on Home with zero window
                    // shrink and zero WM transition.
                }
                GestureTarget.RECENTS -> {
                    if (!home.isRecentsOpen) {
                        lastRecentsSourceTaskId = -1
                        recentsRepository.refreshAsync()
                        home.openRecents(previousAppTaskId = -1)
                        notifyOverviewShown(true)
                    }
                }
                GestureTarget.QUICK_SWITCH_NEXT -> {
                    val targetTask = RecentsModelSpec.resolveQuickSwitchTarget(
                        tasks = recentsRepository.tasks.value,
                        currentTaskId = -1,
                        direction = QuickSwitchDirection.NEXT_OLDER,
                    )
                    if (targetTask != null) {
                        recentsRepository.launchTask(targetTask)
                    }
                }
                GestureTarget.QUICK_SWITCH_PREV,
                GestureTarget.CANCEL_RETURN_TO_APP -> Unit
            }
        }

        private fun performPauseHaptic() {
            homeHost?.getDecorView()?.performHapticFeedback(
                HapticFeedbackConstants.GESTURE_START,
            )
        }
    }

    /**
     * Owns one WM Shell `IRecentsAnimationRunner` / `IRecentsAnimationController` lifecycle,
     * applying synchronized `SurfaceControl.Transaction` updates to closing app leashes while
     * holding the opening Home/Recents leash cleanly visible (`alpha = 1f`).
     */
    private inner class RecentsTransitionSession(
        private val useUnifiedHome: Boolean,
        private val displayWidth: Int,
        private val displayHeight: Int,
        private val startCornerRadiusPx: Float,
        private val cardCornerRadiusPx: Float,
        private var pendingTargetOnStart: GestureTarget? = null,
    ) {
        private var controller: IRecentsAnimationController? = null
        private var closingTargets: List<RemoteAnimationTarget> = emptyList()
        private var openingHomeTargets: List<RemoteAnimationTarget> = emptyList()
        private var currentTransform: AppWindowTransform =
            AppWindowTransformSpec.fullscreenTransform(startCornerRadiusPx)
        private var pendingSourceTaskId: Int = -1
        private var settleAnimator: ValueAnimator? = null
        private var finished = false
        private var awaitingAppearedTaskId: Int = -1

        var isSettling: Boolean = false
            private set

        val runnerStub: IRecentsAnimationRunner.Stub = object : IRecentsAnimationRunner.Stub() {
            override fun onAnimationStart(
                ctrl: IRecentsAnimationController,
                apps: Array<RemoteAnimationTarget>?,
                wallpapers: Array<RemoteAnimationTarget>?,
                homeContentInsets: Rect?,
                extras: Bundle?,
                info: TransitionInfo?,
            ) {
                mainHandler.post {
                    handleAnimationStart(ctrl, apps ?: emptyArray())
                }
            }

            override fun onAnimationCanceled(
                taskIds: IntArray?,
                taskSnapshots: Array<TaskSnapshot>?,
            ) {
                mainHandler.post {
                    Log.d(TAG, "RecentsTransition canceled by Shell")
                    cleanupLocked()
                }
            }

            override fun onTasksAppeared(
                app: Array<RemoteAnimationTarget>?,
                transitionInfo: TransitionInfo?,
            ) {
                mainHandler.post {
                    handleTasksAppeared(app ?: emptyArray())
                }
            }
        }

        fun applyLiveDragTransform(transform: AppWindowTransform) {
            currentTransform = transform
            if (finished || controller == null) return
            applyClosingTransform(transform)
        }

        fun settleTo(target: GestureTarget, sourceTaskId: Int) {
            if (finished) return
            pendingSourceTaskId = sourceTaskId
            if (controller == null) {
                pendingTargetOnStart = target
                return
            }
            runSettle(target)
        }

        fun forceFinish(toHome: Boolean, sendUserLeaveHint: Boolean) {
            if (finished) return
            settleAnimator?.cancel()
            settleAnimator = null
            val ctrl = controller
            if (ctrl != null) {
                finishController(ctrl, toHome, sendUserLeaveHint)
            } else {
                cleanupLocked()
            }
        }

        private fun handleAnimationStart(
            ctrl: IRecentsAnimationController,
            apps: Array<RemoteAnimationTarget>,
        ) {
            if (finished) {
                finishController(ctrl, moveHomeToTop = false, sendUserLeaveHint = false)
                return
            }
            controller = ctrl
            closingTargets = apps.filter {
                it.mode == RemoteAnimationTarget.MODE_CLOSING &&
                    it.windowConfiguration.activityType != WindowConfiguration.ACTIVITY_TYPE_HOME &&
                    it.windowConfiguration.activityType != WindowConfiguration.ACTIVITY_TYPE_RECENTS
            }
            openingHomeTargets = apps.filter {
                it.windowConfiguration.activityType == WindowConfiguration.ACTIVITY_TYPE_HOME ||
                    it.windowConfiguration.activityType == WindowConfiguration.ACTIVITY_TYPE_RECENTS
            }

            if (pendingSourceTaskId <= 0) {
                pendingSourceTaskId = closingTargets.firstOrNull()?.taskId ?: -1
            }

            // Shell starts opening ACTIVITY_TYPE_HOME at alpha 0f (RecentsTransitionHandler.java:1019).
            // Reveal Home immediately once drawn (or right away if already resumed) so Home sits
            // cleanly over the wallpaper behind the closing app.
            revealOpeningHomeWhenDrawn()
            applyClosingTransform(currentTransform)

            val pending = pendingTargetOnStart
            if (pending != null) {
                pendingTargetOnStart = null
                runSettle(pending)
            }
        }

        private fun revealOpeningHomeWhenDrawn() {
            val targets = openingHomeTargets
            if (targets.isEmpty()) return
            val decor = if (useUnifiedHome) homeHost?.getDecorView() else fallbackRecentsHost?.getDecorView()
            val revealAction = {
                if (!finished) {
                    val tx = SurfaceControl.Transaction()
                    try {
                        for (t in targets) {
                            val leash = t.leash
                            if (leash != null && leash.isValid) {
                                tx.setAlpha(leash, 1f)
                                tx.show(leash)
                            }
                        }
                        tx.apply()
                    } finally {
                        tx.close()
                    }
                }
            }
            if (decor != null && decor.isAttachedToWindow) {
                decor.viewTreeObserver.registerFrameCommitCallback(revealAction)
                decor.invalidate()
            } else {
                revealAction()
            }
        }

        private fun applyClosingTransform(transform: AppWindowTransform) {
            if (closingTargets.isEmpty()) return
            val tx = SurfaceControl.Transaction()
            try {
                for (t in closingTargets) {
                    val leash = t.leash ?: continue
                    if (!leash.isValid) continue
                    tx.setMatrix(leash, transform.scale, 0f, 0f, transform.scale)
                    tx.setPosition(leash, transform.translateX, transform.translateY)
                    tx.setCornerRadius(leash, transform.cornerRadiusPx)
                    tx.setAlpha(leash, transform.alpha)
                    tx.show(leash)
                }
                tx.apply()
            } finally {
                tx.close()
            }
        }

        private fun runSettle(target: GestureTarget) {
            val ctrl = controller ?: return
            isSettling = true
            val resolvedTarget = when (target) {
                GestureTarget.QUICK_SWITCH_NEXT,
                GestureTarget.QUICK_SWITCH_PREV -> {
                    val dir = if (target == GestureTarget.QUICK_SWITCH_NEXT) {
                        QuickSwitchDirection.NEXT_OLDER
                    } else {
                        QuickSwitchDirection.PREV_NEWER
                    }
                    val next = RecentsModelSpec.resolveQuickSwitchTarget(
                        tasks = recentsRepository.tasks.value,
                        currentTaskId = pendingSourceTaskId,
                        direction = dir,
                    )
                    if (next != null) {
                        startQuickSwitch(ctrl, next.taskId, dir)
                        return
                    }
                    GestureTarget.CANCEL_RETURN_TO_APP
                }
                else -> target
            }

            when (resolvedTarget) {
                GestureTarget.HOME -> {
                    if (useUnifiedHome) {
                        homeHost?.resetToHome()
                        notifyOverviewShown(false)
                    }
                    setWillFinishToHomeSafe(ctrl, true)
                    val end = AppWindowTransformSpec.homeSettleEndTransform(
                        displayWidthPx = displayWidth,
                        displayHeightPx = displayHeight,
                        cardCornerRadiusPx = cardCornerRadiusPx,
                    )
                    animateClosingTo(end, HOME_SETTLE_DURATION_MS) {
                        finishController(ctrl, moveHomeToTop = true, sendUserLeaveHint = true)
                    }
                }

                GestureTarget.RECENTS -> {
                    lastRecentsSourceTaskId = pendingSourceTaskId
                    recentsRepository.refreshAsync(captureTopTaskId = pendingSourceTaskId)
                    if (useUnifiedHome) {
                        homeHost?.openRecents(previousAppTaskId = pendingSourceTaskId)
                    }
                    notifyOverviewShown(true)
                    setWillFinishToHomeSafe(ctrl, true)
                    val end = AppWindowTransformSpec.recentsCardEndTransform(
                        displayWidthPx = displayWidth,
                        displayHeightPx = displayHeight,
                        cardCornerRadiusPx = cardCornerRadiusPx,
                    )
                    animateClosingTo(end, RECENTS_SETTLE_DURATION_MS) {
                        finishController(ctrl, moveHomeToTop = true, sendUserLeaveHint = false)
                    }
                }

                GestureTarget.CANCEL_RETURN_TO_APP,
                GestureTarget.QUICK_SWITCH_NEXT,
                GestureTarget.QUICK_SWITCH_PREV -> {
                    if (useUnifiedHome) {
                        homeHost?.closeRecents()
                    }
                    setWillFinishToHomeSafe(ctrl, false)
                    val end = AppWindowTransformSpec.fullscreenTransform(startCornerRadiusPx)
                    animateClosingTo(end, CANCEL_SETTLE_DURATION_MS) {
                        finishController(ctrl, moveHomeToTop = false, sendUserLeaveHint = false)
                    }
                }
            }
        }

        private fun startQuickSwitch(
            ctrl: IRecentsAnimationController,
            targetTaskId: Int,
            direction: QuickSwitchDirection,
        ) {
            if (useUnifiedHome) {
                homeHost?.closeRecents()
            }
            setWillFinishToHomeSafe(ctrl, false)
            awaitingAppearedTaskId = targetTaskId

            val slideDir = if (direction == QuickSwitchDirection.NEXT_OLDER) 1f else -1f
            val slideEnd = currentTransform.copy(
                translateX = slideDir * displayWidth.toFloat(),
                alpha = 0.85f,
            )

            val launched = recentsRepository.launchTaskById(targetTaskId)
            if (!launched) {
                awaitingAppearedTaskId = -1
                val cancelEnd = AppWindowTransformSpec.fullscreenTransform(startCornerRadiusPx)
                animateClosingTo(cancelEnd, CANCEL_SETTLE_DURATION_MS) {
                    finishController(ctrl, moveHomeToTop = false, sendUserLeaveHint = false)
                }
                return
            }

            animateClosingTo(slideEnd, QUICK_SWITCH_DURATION_MS) {
                // If onTasksAppeared already finished or didn't fire in time, finish transition cleanly
                // with moveHomeToTop = false so WM keeps the newly started task on top.
                if (!finished) {
                    finishController(ctrl, moveHomeToTop = false, sendUserLeaveHint = false)
                }
            }
        }

        private fun handleTasksAppeared(appeared: Array<RemoteAnimationTarget>) {
            if (finished) return
            val ctrl = controller ?: return
            if (awaitingAppearedTaskId <= 0) return

            val matched = appeared.firstOrNull { it.taskId == awaitingAppearedTaskId }
                ?: appeared.firstOrNull()
                ?: return
            awaitingAppearedTaskId = -1

            val leash = matched.leash
            if (leash != null && leash.isValid) {
                val tx = SurfaceControl.Transaction()
                try {
                    tx.setMatrix(leash, 1f, 0f, 0f, 1f)
                    tx.setPosition(leash, 0f, 0f)
                    tx.setCornerRadius(leash, startCornerRadiusPx)
                    tx.setAlpha(leash, 1f)
                    tx.show(leash)
                    tx.apply()
                } finally {
                    tx.close()
                }
            }
            settleAnimator?.cancel()
            finishController(ctrl, moveHomeToTop = false, sendUserLeaveHint = false)
        }

        private fun animateClosingTo(
            target: AppWindowTransform,
            durationMs: Long,
            onEnd: () -> Unit,
        ) {
            settleAnimator?.cancel()
            val start = currentTransform
            val anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = durationMs
                interpolator = DecelerateInterpolator(2f)
                addUpdateListener { va ->
                    if (finished) return@addUpdateListener
                    val t = AppWindowTransformSpec.lerp(start, target, va.animatedFraction)
                    currentTransform = t
                    applyClosingTransform(t)
                }
                addListener(object : AnimatorListenerAdapter() {
                    private var canceled = false
                    override fun onAnimationCancel(animation: Animator) {
                        canceled = true
                    }
                    override fun onAnimationEnd(animation: Animator) {
                        if (!canceled && !finished) {
                            onEnd()
                        }
                    }
                })
            }
            settleAnimator = anim
            anim.start()
        }

        private fun setWillFinishToHomeSafe(ctrl: IRecentsAnimationController, toHome: Boolean) {
            try {
                ctrl.setWillFinishToHome(toHome)
            } catch (e: RemoteException) {
                Log.w(TAG, "IRecentsAnimationController.setWillFinishToHome($toHome) failed", e)
            }
        }

        private fun finishController(
            ctrl: IRecentsAnimationController,
            moveHomeToTop: Boolean,
            sendUserLeaveHint: Boolean,
        ) {
            if (finished) return
            finished = true
            isSettling = false
            settleAnimator?.cancel()
            settleAnimator = null

            val finishCb = object : IResultReceiver.Stub() {
                override fun send(resultCode: Int, resultData: Bundle?) {
                    mainHandler.post {
                        cleanupLocked()
                    }
                }
            }
            try {
                ctrl.finish(moveHomeToTop, sendUserLeaveHint, finishCb)
            } catch (e: RemoteException) {
                Log.e(TAG, "IRecentsAnimationController.finish($moveHomeToTop) failed", e)
                cleanupLocked()
            }
        }

        private fun cleanupLocked() {
            finished = true
            isSettling = false
            settleAnimator?.cancel()
            settleAnimator = null
            controller = null
            closingTargets = emptyList()
            openingHomeTargets = emptyList()
            if (activeTransition === this) {
                activeTransition = null
            }
        }
    }

    companion object {
        private const val TAG = "VibeQuickStep"
        private const val CLOSE_SYSTEM_WINDOWS_RECENTS = "recentapps"
        private const val MIN_BOTTOM_GESTURE_HEIGHT_DP = 32f
        private const val DEFAULT_DISPLAY_CORNER_RADIUS_DP = 24f
        private const val CARD_CORNER_RADIUS_DP = 10f
        private const val HOME_SETTLE_DURATION_MS = 200L
        private const val RECENTS_SETTLE_DURATION_MS = 180L
        private const val CANCEL_SETTLE_DURATION_MS = 160L
        private const val QUICK_SWITCH_DURATION_MS = 220L

        @Volatile
        private var instance: QuickStepController? = null

        fun get(context: Context): QuickStepController {
            return instance ?: synchronized(this) {
                instance ?: QuickStepController(context.applicationContext).also { instance = it }
            }
        }
    }
}
