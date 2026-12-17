/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.ComponentName
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.os.Process
import android.view.ContextThemeWrapper
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.WindowCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.launcher.navbar.GestureHandleView
import org.vibeos.launcher.navbar.HandleLumaSampler
import org.vibeos.launcher.recents.RecentsActivity
import org.vibeos.launcher.recents.RecentsOverlay
import org.vibeos.rams.design.R as DesignR
import org.vibeos.rams.design.RamsSpec
import org.vibeos.rams.design.StatusLineState
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.STORYBOOK_DAY

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class HomeWallpaperWindowTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun homeWindowHasShowWallpaperTransparentBackgroundAndIsNotTranslucent() {
        composeRule.waitForIdle()
        val activity = composeRule.activity
        val window = activity.window

        // FLAG_SHOW_WALLPAPER set from Theme.RamsLauncher.Home (windowShowWallpaper=true).
        assertTrue(
            "MainActivity window must have FLAG_SHOW_WALLPAPER",
            (window.attributes.flags and WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER) != 0,
        )

        // Window background must be transparent (no opaque paper behind Home).
        val bg = window.decorView.background
        val isTransparent = bg == null ||
            (bg is ColorDrawable && bg.color == AndroidColor.TRANSPARENT) ||
            @Suppress("DEPRECATION") (bg.opacity == PixelFormat.TRANSPARENT)
        assertTrue("MainActivity windowBackground must be transparent, got $bg", isTransparent)

        // windowIsTranslucent must be false (matching stock ActivityTheme & Launcher3).
        val ta = activity.obtainStyledAttributes(
            intArrayOf(
                android.R.attr.windowShowWallpaper,
                android.R.attr.windowIsTranslucent,
            ),
        )
        try {
            assertTrue("windowShowWallpaper attr must be true", ta.getBoolean(0, false))
            assertFalse("windowIsTranslucent attr must be false", ta.getBoolean(1, true))
        } finally {
            ta.recycle()
        }

        // Theme.RamsOS for all other apps must stay opaque Paper with windowShowWallpaper=false.
        val otherAppContext = ContextThemeWrapper(activity, DesignR.style.Theme_RamsOS)
        val ramsTa = otherAppContext.obtainStyledAttributes(
            intArrayOf(
                android.R.attr.windowShowWallpaper,
                android.R.attr.windowBackground,
            ),
        )
        try {
            assertFalse("Theme.RamsOS must not set windowShowWallpaper", ramsTa.getBoolean(0, false))
            assertEquals(
                "Theme.RamsOS windowBackground must stay Rams Paper",
                RamsSpec.PAPER.toInt(),
                ramsTa.getColor(1, 0),
            )
        } finally {
            ramsTa.recycle()
        }
    }

    @Test
    fun fallbackRecentsActivityUsesTransparentWallpaperTheme() {
        val controller = Robolectric.buildActivity(RecentsActivity::class.java).setup()
        try {
            val activity = controller.get()
            val window = activity.window
            assertTrue(
                "RecentsActivity window must have FLAG_SHOW_WALLPAPER",
                (window.attributes.flags and WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER) != 0,
            )
            val bg = window.decorView.background
            val isTransparent = bg == null ||
                (bg is ColorDrawable && bg.color == AndroidColor.TRANSPARENT)
            assertTrue("RecentsActivity windowBackground must be transparent, got $bg", isTransparent)
            val ta = activity.obtainStyledAttributes(intArrayOf(android.R.attr.windowIsTranslucent))
            try {
                assertFalse("RecentsActivity must not be translucent", ta.getBoolean(0, true))
            } finally {
                ta.recycle()
            }
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun textPaletteAndSystemBarsFollowHintSupportsDarkTextOnOffAndChange() {
        composeRule.waitForIdle()
        val activity = composeRule.activity
        val window = activity.window
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)

        // Default: HINT_SUPPORTS_DARK_TEXT off -> light text with shadow, light system bar icons.
        val darkWallpaperColors = WallpaperColors(
            AndroidColor.valueOf(AndroidColor.BLACK),
            null,
            null,
            0,
        )
        composeRule.runOnUiThread {
            activity.wallpaperColorHints.onColorsChanged(darkWallpaperColors, WallpaperManager.FLAG_SYSTEM)
        }
        composeRule.waitForIdle()

        assertFalse(activity.wallpaperColorHints.supportsDarkText)
        assertFalse(activity.systemUiController.isLightStatusBar)
        assertFalse(activity.systemUiController.isLightNavigationBar)
        assertFalse(insetsController.isAppearanceLightStatusBars)
        assertFalse(insetsController.isAppearanceLightNavigationBars)
        assertEquals(0, window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
        assertEquals(0, window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)

        val lightTextPalette = HomeSurfaceColors.fromWallpaperHints(
            supportsDarkText = activity.wallpaperColorHints.supportsDarkText,
            density = 3f,
        )
        assertEquals(Color(0xFFFFFFFF), lightTextPalette.primaryText)
        assertNotNull(lightTextPalette.textShadow)
        assertEquals(Color(0xB0000000), lightTextPalette.textShadow?.color)

        // Opening opaque Paper All apps overrides bar icons to dark while drawer is open.
        composeRule.onNodeWithText("All apps").performClick()
        composeRule.waitForIdle()
        assertTrue(activity.currentLayerState.drawerOpen)
        assertTrue(activity.systemUiController.isLightStatusBar)
        assertTrue(activity.systemUiController.isLightNavigationBar)
        assertTrue(insetsController.isAppearanceLightStatusBars)
        assertTrue(insetsController.isAppearanceLightNavigationBars)

        // Closing All apps reverts to dark-wallpaper light system bar icons.
        composeRule.onNodeWithContentDescription("Close").performClick()
        composeRule.waitForIdle()
        assertFalse(activity.currentLayerState.drawerOpen)
        assertFalse(activity.systemUiController.isLightStatusBar)
        assertFalse(activity.systemUiController.isLightNavigationBar)

        // Lock-only wallpaper change must not affect Home system wallpaper hints.
        val lightWallpaperColors = WallpaperColors(
            AndroidColor.valueOf(AndroidColor.WHITE),
            null,
            null,
            WallpaperColors.HINT_SUPPORTS_DARK_TEXT,
        )
        composeRule.runOnUiThread {
            activity.wallpaperColorHints.onColorsChanged(lightWallpaperColors, WallpaperManager.FLAG_LOCK)
        }
        composeRule.waitForIdle()
        assertFalse(activity.wallpaperColorHints.supportsDarkText)

        // System wallpaper switches to light -> dark text with no shadow, dark system bar icons.
        composeRule.runOnUiThread {
            activity.wallpaperColorHints.onColorsChanged(lightWallpaperColors, WallpaperManager.FLAG_SYSTEM)
        }
        composeRule.waitForIdle()

        assertTrue(activity.wallpaperColorHints.supportsDarkText)
        assertTrue(activity.systemUiController.isLightStatusBar)
        assertTrue(activity.systemUiController.isLightNavigationBar)
        assertTrue(insetsController.isAppearanceLightStatusBars)
        assertTrue(insetsController.isAppearanceLightNavigationBars)
        assertNotEquals(0, window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
        assertNotEquals(0, window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)

        val darkTextPalette = HomeSurfaceColors.fromWallpaperHints(
            supportsDarkText = activity.wallpaperColorHints.supportsDarkText,
            density = 3f,
        )
        assertEquals(Color(0xFF000000), darkTextPalette.primaryText)
        assertNull(darkTextPalette.textShadow)

        // Gesture handle follows darkIntensity when luma sampling is disabled and samples luma when enabled.
        var lumaCallback: ((Boolean) -> Unit)? = null
        val handle = GestureHandleView(activity) { _, _, onDarkness ->
            lumaCallback = onDarkness
            object : HandleLumaSampler {
                override fun start(sampledRegion: Rect) = Unit
                override fun stop() = Unit
                override fun setWindowVisible(visible: Boolean) = Unit
                override fun stopAndDestroy() = Unit
                override fun dump(prefix: String, pw: java.io.PrintWriter) = Unit
            }
        }
        handle.onDarkIntensityChanged(0f) // dark wallpaper -> light handle
        assertEquals(0xE6FFFFFF.toInt(), handle.currentHandleColor)
        handle.onDarkIntensityChanged(1f) // light wallpaper -> dark handle
        assertEquals(0x80000000.toInt(), handle.currentHandleColor)

        handle.onNavigationBarLumaSamplingEnabled(true)
        lumaCallback?.invoke(true) // dark wallpaper sampled -> light handle
        assertEquals(0xE6FFFFFF.toInt(), handle.currentHandleColor)
        lumaCallback?.invoke(false) // light wallpaper sampled -> dark handle
        assertEquals(0x80000000.toInt(), handle.currentHandleColor)
        handle.onDestroy()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class HomeWallpaperRenderingTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun homeScreenIsTransparentOverDarkAndLightWallpapersAndAdaptsTextContrast() {
        val state = HomeUiState(
            time = "20:06",
            date = "Sunday 13 December",
            nextEvent = "Mon 09:30  Design review",
            primaryApps = listOf(
                InstalledApp(
                    componentName = ComponentName("org.vibeos.phone", ".PhoneActivity"),
                    userHandle = Process.myUserHandle(),
                    userSerialNumber = 0L,
                    label = "Phone",
                    tool = KnownTool.Phone,
                    glyph = KnownTool.Phone.toGlyph(),
                    monogram = 'P',
                    isWorkProfile = false,
                ),
            ),
            layoutMode = HomeLayoutMode.FourPlaces,
            dayOfMonth = STORYBOOK_DAY,
        )

        val darkWallpaperArgb = 0xFF102040.toInt()
        val darkBitmap = screenshotRule.captureScreen(name = "launcher-home-wallpaper-dark") {
            Box(Modifier.fillMaxSize().background(Color(darkWallpaperArgb))) {
                HomeScreen(
                    state = state,
                    onLaunchApp = { _, _ -> },
                    onControls = {},
                    onLedger = {},
                    onAllApps = {},
                    supportsDarkText = false,
                )
            }
        }
        // Top-left corner pixel must show the underlying wallpaper, never opaque Paper (#F2F2F0).
        assertEquals(darkWallpaperArgb, darkBitmap.getPixel(10, 10))
        // Clock band must contain bright white text pixels (#FFFFFF).
        var brightPixels = 0
        for (y in 560..820 step 2) {
            for (x in 72..760 step 2) {
                val p = darkBitmap.getPixel(x, y)
                if (AndroidColor.red(p) > 235 && AndroidColor.green(p) > 235 && AndroidColor.blue(p) > 235) {
                    brightPixels++
                }
            }
        }
        assertTrue("Expected white clock text pixels over dark wallpaper, found $brightPixels", brightPixels > 500)

        val lightWallpaperArgb = 0xFFF5F5E8.toInt()
        val lightBitmap = screenshotRule.captureScreen(name = "launcher-home-wallpaper-light") {
            Box(Modifier.fillMaxSize().background(Color(lightWallpaperArgb))) {
                HomeScreen(
                    state = state,
                    onLaunchApp = { _, _ -> },
                    onControls = {},
                    onLedger = {},
                    onAllApps = {},
                    supportsDarkText = true,
                )
            }
        }
        assertEquals(lightWallpaperArgb, lightBitmap.getPixel(10, 10))
        var darkPixels = 0
        for (y in 560..820 step 2) {
            for (x in 72..760 step 2) {
                val p = lightBitmap.getPixel(x, y)
                if (AndroidColor.red(p) < 25 && AndroidColor.green(p) < 25 && AndroidColor.blue(p) < 25) {
                    darkPixels++
                }
            }
        }
        assertTrue("Expected dark clock text pixels over light wallpaper, found $darkPixels", darkPixels > 500)
    }

    @Test
    fun recentsOverlayDrawsTranslucentScrimOverWallpaper() {
        val wallpaperArgb = 0xFF2060A0.toInt()
        val bitmap = screenshotRule.captureScreen(name = "launcher-recents-wallpaper") {
            Box(Modifier.fillMaxSize().background(Color(wallpaperArgb))) {
                RecentsOverlay(
                    tasks = emptyList(),
                    thumbnails = emptyMap(),
                    status = StatusLineState(time = "20:06", date = "Sun 13 Dec"),
                    onOpenTask = {},
                    onDismissTask = {},
                    onClearAll = {},
                    onClose = {},
                    supportsDarkText = false,
                )
            }
        }
        val corner = bitmap.getPixel(10, 10)
        // Must not be opaque Paper (#F2F2F0) and must show blue wallpaper darkened by 25% scrim.
        assertNotEquals(RamsSpec.PAPER.toInt(), corner)
        assertTrue(
            "Expected blue-tinted wallpaper through translucent Recents scrim, got #${Integer.toHexString(corner)}",
            AndroidColor.blue(corner) > AndroidColor.red(corner) + 30,
        )
    }
}
