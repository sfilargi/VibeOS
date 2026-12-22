/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.app.ActivityOptions
import android.view.View
import android.window.SplashScreen
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Home asks for the solid-colour splash on every launch (see [HomeLaunchOptions]). */
@RunWith(RobolectricTestRunner::class)
class HomeLaunchOptionsTest {

    /**
     * How the system reads the style back from the bundle Home sends: `ActivityOptions(Bundle)`
     * does `opts.getInt(KEY_SPLASH_SCREEN_STYLE)` (frameworks/base ActivityOptions.java:1394), and
     * `toBundle()` leaves the key out for style 0, which is SPLASH_SCREEN_STYLE_SOLID_COLOR (:2576).
     */
    private fun styleReadBySystem(options: ActivityOptions): Int =
        options.toBundle().getInt(KEY_SPLASH_SCREEN_STYLE)

    @Test
    fun launchWithoutTileBoundsAsksForSolidColorSplash() {
        val options = HomeLaunchOptions.create()

        assertEquals(SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR, options.splashScreenStyle)
        assertEquals(SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR, styleReadBySystem(options))
    }

    @Test
    fun tileLaunchKeepsClipRevealAndAsksForSolidColorSplash() {
        val view = View(ApplicationProvider.getApplicationContext())
        val reveal = ActivityOptions.makeClipRevealAnimation(view, 10, 20, 30, 40)
        val revealBundle = reveal.toBundle()

        val options = HomeLaunchOptions.create(reveal)
        val bundle = options.toBundle()

        assertEquals(SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR, options.splashScreenStyle)
        assertEquals(SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR, styleReadBySystem(options))
        // Without the Home style the reveal alone would carry UNDEFINED, which gives the icon.
        assertEquals(SplashScreen.SPLASH_SCREEN_STYLE_UNDEFINED, revealBundle.getInt(KEY_SPLASH_SCREEN_STYLE))
        for (key in revealBundle.keySet() - KEY_SPLASH_SCREEN_STYLE) {
            assertEquals("option $key", revealBundle.get(key), bundle.get(key))
        }
    }

    private companion object {
        // ActivityOptions.KEY_SPLASH_SCREEN_STYLE (hidden), ActivityOptions.java:473.
        const val KEY_SPLASH_SCREEN_STYLE = "android.activity.splashScreenStyle"
    }
}
