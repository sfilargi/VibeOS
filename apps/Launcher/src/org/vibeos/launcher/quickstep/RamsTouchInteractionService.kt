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
import com.android.systemui.shared.system.InputChannelCompat
import com.android.systemui.shared.system.InputMonitorCompat
import java.io.FileDescriptor
import java.io.PrintWriter

/**
 * SystemUI QuickStep provider service (`android.intent.action.QUICKSTEP_SERVICE`) for RamsLauncher.
 *
 * Bound directly by SystemUI's `LauncherProxyService` via `config_recentsComponentName`. Owns the
 * bottom-bar `InputMonitorCompat` in gesture navigation mode and forwards 3-button / Alt+Tab
 * Overview commands and Shell proxies to [QuickStepController].
 */
class RamsTouchInteractionService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var controller: QuickStepController

    private var inputMonitor: InputMonitorCompat? = null
    private var inputReceiver: InputChannelCompat.InputEventReceiver? = null
    private var isBoundToSystemUi = false

    private val navModeObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshNavigationModeAndMonitor()
        }
    }

    private val proxyBinder = object : ILauncherProxy.Stub() {
        override fun onInitialize(params: Bundle) {
            controller.onInitialize(params)
            mainHandler.post {
                isBoundToSystemUi = true
                refreshNavigationModeAndMonitor()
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
        }

        override fun onUnbind(reply: IRemoteCallback?) {
            mainHandler.post {
                isBoundToSystemUi = false
                disposeInputMonitor()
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

        // SystemUI / Taskbar / Assistant / Desktop callbacks unused on single-display RamsOS phones.
        override fun onActiveNavBarRegionChanges(activeRegion: Region?) {}
        override fun onAssistantAvailable(available: Boolean, longPressHomeEnabled: Boolean) {}
        override fun onAssistantVisibilityChanged(visibility: Float) {}
        override fun onAssistantOverrideInvoked(invocationType: Int) {}
        override fun onRotationProposal(rotation: Int, isValid: Boolean) {}
        override fun disable(displayId: Int, state1: Int, state2: Int, animate: Boolean) {}
        override fun onSystemBarAttributesChanged(displayId: Int, behavior: Int) {}
        override fun onTransitionModeUpdated(barMode: Int, checkBarModes: Boolean) {}
        override fun onNavButtonsDarkIntensityChanged(darkIntensity: Float) {}
        override fun onNavigationBarLumaSamplingEnabled(displayId: Int, enable: Boolean) {}
        override fun enterStageSplitFromRunningApp(displayId: Int, leftOrTop: Boolean) {}
        override fun onTaskbarToggled() {}
        override fun updateWallpaperVisibility(displayId: Int, visible: Boolean) {}
        override fun checkNavBarModes(displayId: Int) {}
        override fun finishBarAnimations(displayId: Int) {}
        override fun touchAutoDim(displayid: Int, reset: Boolean) {}
        override fun transitionTo(displayId: Int, barMode: Int, animate: Boolean) {}
        override fun appTransitionPending(pending: Boolean) {}
        override fun onDisplayAddSystemDecorations(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayRemoveSystemDecorations(displayId: Int) {}
        override fun onActionCornerActivated(action: Int, displayId: Int) {}
        override fun invokeContextualSearch(entryPoint: Int, config: ContextualSearchConfig?) {}
    }

    override fun onCreate() {
        super.onCreate()
        controller = QuickStepController.get(this)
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
        Log.i(TAG, "SystemUI bound RamsTouchInteractionService")
        return proxyBinder
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshNavigationModeAndMonitor()
    }

    override fun onDestroy() {
        try {
            contentResolver.unregisterContentObserver(navModeObserver)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to unregister navigation_mode ContentObserver", e)
        }
        disposeInputMonitor()
        controller.onServiceDisconnected()
        super.onDestroy()
    }

    override fun dump(fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        writer.println("RamsTouchInteractionService:")
        writer.println("  boundToSystemUi=$isBoundToSystemUi")
        writer.println("  inputMonitor=${inputMonitor != null}")
        controller.dump(writer)
    }

    private fun refreshNavigationModeAndMonitor() {
        val mode = readNavigationMode()
        controller.updateNavBarMode(mode)
        if (NavBarMode.isSwipeUpEnabled(mode)) {
            ensureInputMonitor()
        } else {
            disposeInputMonitor()
        }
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
        private const val TAG = "RamsTIS"
        private const val INPUT_MONITOR_NAME = "vibeos-swipe-up"
        private const val SETTINGS_NAVIGATION_MODE = "navigation_mode"
    }
}
