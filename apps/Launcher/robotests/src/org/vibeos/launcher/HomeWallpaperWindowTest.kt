/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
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
import androidx.compose.ui.test.performClick
import androidx.core.view.WindowCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.launcher.navbar.GestureHandleView
import org.vibeos.launcher.navbar.HandleLumaSampler
import org.vibeos.launcher.navbar.NavBarStockConstants
import org.vibeos.launcher.recents.RecentsActivity
import org.vibeos.launcher.recents.RecentsOverlay
import org.vibeos.rams.design.R as DesignR
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class HomeWallpaperWindowTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun homeWindowHasShowWallpaperTransparentBackgroundAndVibeThemeIsBlack() {
        composeRule.waitForIdle()
        val activity = composeRule.activity
        val window = activity.window
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)

        // Home keeps the status bar visible (stock OxygenOS behaviour) so the first top-edge
        // swipe reaches SystemUI directly instead of only revealing a hidden status bar.
        assertEquals(
            "MainActivity must keep status bars visible with BEHAVIOR_DEFAULT",
            androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_DEFAULT,
            insetsController.systemBarsBehavior,
        )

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

        // Theme.VibeOS: opaque black #000000 with windowShowWallpaper=false.
        val otherAppContext = ContextThemeWrapper(activity, DesignR.style.Theme_VibeOS)
        val vibeTa = otherAppContext.obtainStyledAttributes(
            intArrayOf(
                android.R.attr.windowShowWallpaper,
                android.R.attr.windowBackground,
            ),
        )
        try {
            assertFalse("Theme.VibeOS must not set windowShowWallpaper", vibeTa.getBoolean(0, false))
            assertEquals(
                "Theme.VibeOS windowBackground must be VibeOS v5 black",
                AndroidColor.BLACK,
                vibeTa.getColor(1, -1),
            )
        } finally {
            vibeTa.recycle()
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
    fun systemBarsFollowWallpaperHintsAndStayLightOverDarkV5Overlays() {
        composeRule.waitForIdle()
        val activity = composeRule.activity
        val window = activity.window
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)

        // Default dark #000000 wallpaper -> light system bar icons.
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

        // Switch wallpaper to light -> dark system bar icons on Home.
        val lightWallpaperColors = WallpaperColors(
            AndroidColor.valueOf(AndroidColor.WHITE),
            null,
            null,
            WallpaperColors.HINT_SUPPORTS_DARK_TEXT,
        )
        composeRule.runOnUiThread {
            activity.wallpaperColorHints.onColorsChanged(lightWallpaperColors, WallpaperManager.FLAG_SYSTEM)
        }
        composeRule.waitForIdle()
        assertTrue(activity.systemUiController.isLightStatusBar)
        assertTrue(activity.systemUiController.isLightNavigationBar)

        // Opening opaque #000000 v5 All apps drawer flips system bar icons to light (isLight = false).
        composeRule.runOnUiThread {
            InstrumentationRegistry.getInstrumentation()
                .callActivityOnNewIntent(activity, Intent(Intent.ACTION_ALL_APPS))
        }
        composeRule.waitForIdle()
        assertTrue(activity.currentLayerState.drawerOpen)
        assertFalse(activity.systemUiController.isLightStatusBar)
        assertFalse(activity.systemUiController.isLightNavigationBar)
        assertEquals(0, window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)

        // Closing All apps reverts to the underlying wallpaper contrast.
        composeRule.onNodeWithContentDescription("Close").performClick()
        composeRule.waitForIdle()
        assertFalse(activity.currentLayerState.drawerOpen)
        assertTrue(activity.systemUiController.isLightStatusBar)

        // Lock-only wallpaper change must not affect Home system wallpaper hints.
        composeRule.runOnUiThread {
            activity.wallpaperColorHints.onColorsChanged(darkWallpaperColors, WallpaperManager.FLAG_LOCK)
        }
        composeRule.waitForIdle()
        assertTrue(activity.wallpaperColorHints.supportsDarkText)

        // Gesture handle uses v5 cream (#99F4ECDB) on dark and #80000000 on light.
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
        assertEquals(NavBarStockConstants.HANDLE_LIGHT_COLOR_ARGB, handle.currentHandleColor)
        handle.onDarkIntensityChanged(1f)
        assertEquals(NavBarStockConstants.HANDLE_DARK_COLOR_ARGB, handle.currentHandleColor)
        handle.onNavigationBarLumaSamplingEnabled(true)
        lumaCallback?.invoke(true)
        assertEquals(NavBarStockConstants.HANDLE_LIGHT_COLOR_ARGB, handle.currentHandleColor)
        lumaCallback?.invoke(false)
        assertEquals(NavBarStockConstants.HANDLE_DARK_COLOR_ARGB, handle.currentHandleColor)
        handle.onDestroy()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class HomeWallpaperRenderingTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun homeScreenIsTransparentOverSystemWallpaperAndDrawsV5CreamIcons() {
        val wallpaperArgb = 0xFF000000.toInt()
        val workspace = org.vibeos.launcher.workspace.WorkspaceGridEngine.seedDefaultWorkspace(
            listOf(
                AppEntrySpec("org.vibeos.phone", ".PhoneActivity", 0L, "Phone", false),
                AppEntrySpec("org.vibeos.messages", ".MessagesActivity", 0L, "Messages", false),
                AppEntrySpec("org.vibeos.mail", ".MailActivity", 0L, "Mail", false),
                AppEntrySpec("org.vibeos.settings", ".SettingsActivity", 0L, "Settings", false),
            ),
        )
        val bitmap = screenshotRule.captureScreen(name = "launcher-home-v5-wallpaper") {
            VibeTheme {
                Box(Modifier.fillMaxSize().background(Color(wallpaperArgb))) {
                    org.vibeos.launcher.workspace.WorkspaceHomeScreen(
                        workspace = workspace,
                        onLaunchApp = { _, _ -> },
                        onOpenFolder = {},
                        onOpenAppInfo = {},
                        onMoveItem = { _, _, _, _, _, _ -> },
                        onRemoveItem = {},
                        onResizeWidget = { _, _, _, _, _ -> },
                        onOpenHomeOptions = {},
                        onOpenSearch = {},
                        onExpandNotifications = {},
                        transparentBackground = true,
                    )
                }
            }
        }
        assertEquals(wallpaperArgb, bitmap.getPixel(10, 10))

        // Workspace and bottom search pill must contain v5 cream outline/glyph pixels (#F4ECDB).
        var creamPixels = 0
        for (y in 200..2680 step 4) {
            for (x in 100..1170 step 4) {
                val p = bitmap.getPixel(x, y)
                if (AndroidColor.red(p) > 220 && AndroidColor.green(p) > 210 && AndroidColor.blue(p) > 195) {
                    creamPixels++
                }
            }
        }
        assertTrue("Expected v5 cream icon/search pixels over dark wallpaper, found $creamPixels", creamPixels > 300)
    }

    @Test
    fun recentsOverlayDrawsTranslucentDarkScrimOverWallpaper() {
        val wallpaperArgb = 0xFF2060A0.toInt()
        val bitmap = screenshotRule.captureScreen(name = "launcher-recents-v5-wallpaper") {
            VibeTheme {
                Box(Modifier.fillMaxSize().background(Color(wallpaperArgb))) {
                    RecentsOverlay(
                        tasks = emptyList(),
                        thumbnails = emptyMap(),
                        onOpenTask = {},
                        onDismissTask = {},
                        onClearAll = {},
                        onClose = {},
                        transparentScrim = true,
                    )
                }
            }
        }
        // Sample below the black header halo (y = 500) to confirm translucent dark scrim over wallpaper.
        val sample = bitmap.getPixel(40, 500)
        assertNotEquals(AndroidColor.BLACK, sample)
        assertTrue(
            "Expected blue-tinted wallpaper through translucent Recents scrim, got #${Integer.toHexString(sample)}",
            AndroidColor.blue(sample) > AndroidColor.red(sample) + 30,
        )
    }
}
