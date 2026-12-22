// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.launcher

import android.app.ActivityOptions
import android.window.SplashScreen

/**
 * Activity options for every activity Home starts.
 *
 * With no splash style in the options, a new task started from Home gets the app-icon splash
 * screen (`ActivityRecord.shouldUseSolidColorSplashScreen`, frameworks/base
 * services/core/java/com/android/server/wm/ActivityRecord.java:7430, "only show icon for new
 * task"). Launcher3 asks for the icon only when it animates the tapped icon into the window, and
 * asks for [SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR] for launches without that animation
 * (`QuickstepLauncher.getActivityLaunchOptions`, packages/apps/Launcher3 quickstep/src/com/
 * android/launcher3/uioverrides/QuickstepLauncher.java:1435-1440). VibeOS Home has no
 * icon-to-window animation, so it always asks for the solid-colour splash: the app's own
 * background is shown until its first frame.
 */
object HomeLaunchOptions {
    /** Applies the Home splash style to [base], or to basic options when there is none. */
    fun create(base: ActivityOptions? = null): ActivityOptions =
        (base ?: ActivityOptions.makeBasic()).apply {
            setSplashScreenStyle(SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR)
        }
}
