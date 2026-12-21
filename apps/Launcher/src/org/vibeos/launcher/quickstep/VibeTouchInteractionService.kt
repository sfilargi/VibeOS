/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.quickstep

import android.app.Service
import android.app.contextualsearch.ContextualSearchConfig
import android.content.Intent
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Region
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.IRemoteCallback
import android.os.Looper
import android.os.RemoteException
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.InputEvent
import android.view.MotionEvent
import com.android.systemui.shared.recents.ILauncherProxy
import com.android.systemui.shared.recents.ISystemUiProxy
import com.android.systemui.shared.system.InputChannelCompat
import com.android.systemui.shared.system.InputMonitorCompat
import java.io.FileDescriptor
import java.io.PrintWriter
import org.vibeos.launcher.navbar.PhoneNavBarController

/**
 * SystemUI QuickStep provider service (`android.intent.action.QUICKSTEP_SERVICE`) for VibeLauncher.
 *
 * Bound directly by SystemUI's `LauncherProxyService` via `config_recentsComponentName`. Owns:
 *  - the bottom-bar `InputMonitorCompat` in gesture navigation mode,
 *  - the phone `TYPE_NAVIGATION_BAR` window via [PhoneNavBarController] (required when AOSP 17
 *    SystemUI's `TaskbarDelegate` is active on phones with `enable_taskbar_on_phones=true`), and
 *  - 3-button / Alt+Tab Overview command forwarding to [QuickStepController].
 */
class VibeTouchInteractionService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var controller: QuickStepController
    private lateinit var navBarController: PhoneNavBarController

    private var inputMonitor: InputMonitorCompat? = null
    private var inputReceiver: InputChannelCompat.InputEventReceiver? = null
    private var isBoundToSystemUi = false

    private val navModeObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            val mode = refreshNavigationModeAndMonitor()
            navBarController.onNavModeChanged(mode)
        }
    }

    private val proxyBinder = object : ILauncherProxy.Stub() {
        override fun onInitialize(params: Bundle) {
            controller.onInitialize(params)
            val sysUiProxy = params.getBinder(ISystemUiProxy.DESCRIPTOR)
                ?.let { ISystemUiProxy.Stub.asInterface(it) }
            mainHandler.post {
                isBoundToSystemUi = true
                val mode = refreshNavigationModeAndMonitor()
                navBarController.onSystemUiConnected(
                    proxy = sysUiProxy,
                    navBarMode = mode,
                    sysuiFlags = controller.sysuiStateFlags,
                )
            }
        }

        override fun onOverviewToggle() {
            controller.onOverviewToggle()
        }

        override fun onOverviewShown(triggeredFromAltTab: Boolean) {
            controller.onOverviewShown(triggeredFromAltTab)
        }

        override fun onOverviewHidden(triggeredFromAltTab: Boolean, triggeredFromHomeKey: Boolean) {
            controller.onOverviewHidden(triggeredFromAltTab, triggeredFromHomeKey)
        }

        override fun onSystemUiStateChanged(stateFlags: Long, displayId: Int) {
            controller.onSystemUiStateChanged(stateFlags, displayId)
            mainHandler.post {
                navBarController.onSystemUiStateChanged(stateFlags, displayId)
            }
        }

        override fun onUnbind(reply: IRemoteCallback?) {
            mainHandler.post {
                isBoundToSystemUi = false
                disposeInputMonitor()
                navBarController.onSystemUiDisconnected()
                controller.onServiceDisconnected()
                if (reply != null) {
                    try {
                        reply.sendResult(null)
                    } catch (e: RemoteException) {
                        Log.w(TAG, "Failed to acknowledge onUnbind to SystemUI", e)
                    }
                }
            }
        }

        override fun closeSystemDialogs(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                controller.onCloseSystemDialogs()
            }
        }

        // Phone navigation bar SystemUI -> Launcher callbacks (matches Launcher3 TISBinder.kt).
        override fun onAssistantAvailable(available: Boolean, longPressHomeEnabled: Boolean) {
            mainHandler.post {
                navBarController.onAssistantAvailable(longPressHomeEnabled)
            }
        }

        override fun onTransitionModeUpdated(barMode: Int, checkBarModes: Boolean) {
            mainHandler.post {
                navBarController.onTransitionModeUpdated(barMode, checkBarModes)
            }
        }

        override fun onNavButtonsDarkIntensityChanged(darkIntensity: Float) {
            mainHandler.post {
                navBarController.onNavButtonsDarkIntensityChanged(darkIntensity)
            }
        }

        override fun onNavigationBarLumaSamplingEnabled(displayId: Int, enable: Boolean) {
            mainHandler.post {
                navBarController.onNavigationBarLumaSamplingEnabled(displayId, enable)
            }
        }

        override fun updateWallpaperVisibility(displayId: Int, visible: Boolean) {
            mainHandler.post {
                navBarController.updateWallpaperVisibility(displayId, visible)
            }
        }

        override fun checkNavBarModes(displayId: Int) {
            mainHandler.post {
                navBarController.checkNavBarModes(displayId)
            }
        }

        override fun finishBarAnimations(displayId: Int) {
            mainHandler.post {
                navBarController.finishBarAnimations(displayId)
            }
        }

        override fun touchAutoDim(displayid: Int, reset: Boolean) {
            mainHandler.post {
                navBarController.touchAutoDim(displayid, reset)
            }
        }

        override fun transitionTo(displayId: Int, barMode: Int, animate: Boolean) {
            mainHandler.post {
                navBarController.transitionTo(displayId, barMode, animate)
            }
        }

        override fun appTransitionPending(pending: Boolean) {
            mainHandler.post {
                navBarController.onAppTransitionPending(pending)
            }
        }

        override fun onDisplayAddSystemDecorations(displayId: Int) {
            mainHandler.post {
                navBarController.onDisplayAddSystemDecorations(displayId)
            }
        }

        override fun onDisplayRemoved(displayId: Int) {
            mainHandler.post {
                navBarController.onDisplayRemoved(displayId)
            }
        }

        override fun onDisplayRemoveSystemDecorations(displayId: Int) {
            mainHandler.post {
                navBarController.onDisplayRemoveSystemDecorations(displayId)
            }
        }

        // Tablet/desktop/rotation-suggestion/assistant-gesture callbacks out of scope for phone navbar.
        override fun onActiveNavBarRegionChanges(activeRegion: Region?) {}
        override fun onAssistantVisibilityChanged(visibility: Float) {}
        override fun onAssistantOverrideInvoked(invocationType: Int) {}
        override fun onRotationProposal(rotation: Int, isValid: Boolean) {}
        override fun disable(displayId: Int, state1: Int, state2: Int, animate: Boolean) {}
        override fun onSystemBarAttributesChanged(displayId: Int, behavior: Int) {}
        override fun enterStageSplitFromRunningApp(displayId: Int, leftOrTop: Boolean) {}
        override fun onTaskbarToggled() {}
        override fun onActionCornerActivated(action: Int, displayId: Int) {}
        override fun invokeContextualSearch(entryPoint: Int, config: ContextualSearchConfig?) {}
    }

    override fun onCreate() {
        super.onCreate()
        controller = QuickStepController.get(this)
        navBarController = PhoneNavBarController(
            serviceContext = this,
            onNavigateHome = { controller.navigateHomeFromNavBar() },
            onToggleOverview = { controller.onOverviewToggle() },
            mainHandler = mainHandler,
        )
        try {
            contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(SETTINGS_NAVIGATION_MODE),
                /* notifyForDescendants= */ false,
                navModeObserver,
            )
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to register navigation_mode ContentObserver", e)
        }
        refreshNavigationModeAndMonitor()
    }

    override fun onBind(intent: Intent?): IBinder {
        Log.i(TAG, "SystemUI bound VibeTouchInteractionService")
        return proxyBinder
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val mode = refreshNavigationModeAndMonitor()
        navBarController.onNavModeChanged(mode)
        navBarController.onConfigurationChanged(newConfig)
    }

    override fun onDestroy() {
        try {
            contentResolver.unregisterContentObserver(navModeObserver)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to unregister navigation_mode ContentObserver", e)
        }
        disposeInputMonitor()
        navBarController.destroy()
        controller.onServiceDisconnected()
        super.onDestroy()
    }

    override fun dump(fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        writer.println("VibeTouchInteractionService:")
        writer.println("  boundToSystemUi=$isBoundToSystemUi")
        writer.println("  inputMonitor=${inputMonitor != null}")
        navBarController.dump(writer)
        controller.dump(writer)
    }

    private fun refreshNavigationModeAndMonitor(): Int {
        val mode = readNavigationMode()
        controller.updateNavBarMode(mode)
        if (NavBarMode.isSwipeUpEnabled(mode)) {
            ensureInputMonitor()
        } else {
            disposeInputMonitor()
        }
        return mode
    }

    private fun readNavigationMode(): Int {
        // Settings.Secure.NAVIGATION_MODE is written by SystemUI NavigationModeController on every
        // nav-bar overlay switch (0=3-button, 1=2-button, 2=gestural); fall back to the framework
        // resource on first boot before Settings.Secure is populated.
        val fromSettings = Settings.Secure.getInt(contentResolver, SETTINGS_NAVIGATION_MODE, -1)
        if (fromSettings >= 0) {
            return fromSettings
        }
        val res = resources
        val id = res.getIdentifier("config_navBarInteractionMode", "integer", "android")
        if (id != 0) {
            return res.getInteger(id)
        }
        return NavBarMode.GESTURAL
    }

    private fun ensureInputMonitor() {
        if (inputMonitor != null) return
        try {
            val monitor = InputMonitorCompat(INPUT_MONITOR_NAME, Display.DEFAULT_DISPLAY, this)
            val receiver = monitor.getInputReceiver(
                Looper.getMainLooper(),
                Choreographer.getInstance(),
                this::onInputEvent,
            )
            inputMonitor = monitor
            inputReceiver = receiver
            controller.setInputMonitor(monitor)
            Log.i(TAG, "Gesture InputMonitorCompat attached on display 0")
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to create gesture InputMonitorCompat", e)
            disposeInputMonitor()
        }
    }

    private fun disposeInputMonitor() {
        controller.setInputMonitor(null)
        inputReceiver?.let {
            try {
                it.dispose()
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to dispose InputEventReceiver", e)
            }
        }
        inputReceiver = null
        inputMonitor?.let {
            try {
                it.dispose()
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to dispose InputMonitorCompat", e)
            }
        }
        inputMonitor = null
    }

    private fun onInputEvent(event: InputEvent) {
        if (event is MotionEvent) {
            controller.onInputEvent(event)
        }
    }

    companion object {
        private const val TAG = "VibeTIS"
        private const val INPUT_MONITOR_NAME = "vibeos-swipe-up"
        private const val SETTINGS_NAVIGATION_MODE = "navigation_mode"
    }
}
