/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.ui

import android.graphics.Color
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

/**
 * Host entry point used by [org.vibeos.camera.CameraActivity] (Java) to mount the
 * RamsOS Compose UI with edge-to-edge light bars and macan display-cutout support.
 */
object CameraUiHost {

    interface SurfaceListener {
        fun onSurfaceReady(surfaceView: SurfaceView)
        fun onSurfaceDestroyed()
    }

    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        stateHolder: CameraUiStateHolder,
        callbacks: CameraUiCallbacks,
        surfaceListener: SurfaceListener,
    ) {
        activity.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        activity.window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        activity.setContent {
            CameraScreen(
                state = stateHolder.state,
                callbacks = callbacks,
                onSurfaceReady = surfaceListener::onSurfaceReady,
                onSurfaceDestroyed = surfaceListener::onSurfaceDestroyed,
            )
        }
    }
}
