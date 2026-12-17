/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.Window
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.core.view.WindowCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.vibeos.rams.design.Rams

/**
 * Foreground colors and shadow used by Home and Recents over the system wallpaper (or Paper
 * defaults inside storybook golden tests).
 */
@Immutable
data class HomeSurfaceColors(
    val primaryText: Color,
    val secondaryText: Color,
    val hairline: Color,
    val textShadow: Shadow?,
) {
    companion object {
        /** Neutral RamsOS Paper defaults (used by `MockScreen` storybook golden tests). */
        val Paper = HomeSurfaceColors(
            primaryText = Rams.Ink,
            secondaryText = Rams.QuietInk,
            hairline = Rams.Hairline,
            textShadow = null,
        )

        /**
         * Resolves workspace foreground colors and shadow from `HINT_SUPPORTS_DARK_TEXT`,
         * matching stock OplusLauncher `Themes.java:14-31` / `oplauncher-res.txt:13205-13208,
         * 133645-133662` and AOSP Launcher3 `Themes.java:45-60` / `styles.xml:62-66, 111-116`.
         */
        fun fromWallpaperHints(supportsDarkText: Boolean, density: Float): HomeSurfaceColors {
            val spec = WallpaperContrastSpec.paletteFor(supportsDarkText)
            val shadow = if (spec.hasTextShadow) {
                Shadow(
                    color = Color(spec.shadowColorArgb),
                    offset = Offset(0f, WallpaperContrastSpec.TEXT_SHADOW_OFFSET_Y_DP * density),
                    blurRadius = WallpaperContrastSpec.TEXT_SHADOW_BLUR_DP * density,
                )
            } else {
                null
            }
            return HomeSurfaceColors(
                primaryText = Color(spec.primaryTextArgb),
                secondaryText = Color(spec.secondaryTextArgb),
                hairline = Color(spec.hairlineArgb),
                textShadow = shadow,
            )
        }
    }
}

/**
 * Tracks system wallpaper color hints via [WallpaperManager.getWallpaperColors] and
 * [WallpaperManager.OnColorsChangedListener], mirroring AOSP Launcher3
 * `WallpaperColorHints.kt:38-101` and stock OplusLauncher `BaseDraggingActivity.java:181-188,
 * 194-196, 252-262`.
 */
class LauncherWallpaperColorHints(
    context: Context,
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
    private val onHintsChanged: ((Int) -> Unit)? = null,
) : WallpaperManager.OnColorsChangedListener {

    private val wallpaperManager: WallpaperManager? =
        context.getSystemService(WallpaperManager::class.java)

    private val _colorHints = MutableStateFlow(readSystemColorHints())
    val colorHints: StateFlow<Int> = _colorHints.asStateFlow()

    val supportsDarkText: Boolean
        get() = WallpaperContrastSpec.supportsDarkText(_colorHints.value)

    private var registered = false

    fun start() {
        if (registered) return
        val wm = wallpaperManager
        if (wm == null) {
            Log.w(TAG, "WallpaperManager unavailable; cannot observe wallpaper color hints")
            return
        }
        val current = readSystemColorHints()
        if (_colorHints.value != current) {
            _colorHints.value = current
            onHintsChanged?.invoke(current)
        }
        try {
            wm.addOnColorsChangedListener(this, mainHandler)
            registered = true
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to register WallpaperManager.OnColorsChangedListener", e)
        }
    }

    fun stop() {
        if (!registered) return
        registered = false
        try {
            wallpaperManager?.removeOnColorsChangedListener(this)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to unregister WallpaperManager.OnColorsChangedListener", e)
        }
    }

    override fun onColorsChanged(colors: WallpaperColors?, which: Int) {
        if ((which and WallpaperManager.FLAG_SYSTEM) == 0) return
        val newHints = colors?.colorHints ?: 0
        if (_colorHints.value != newHints) {
            _colorHints.value = newHints
            onHintsChanged?.invoke(newHints)
        }
    }

    private fun readSystemColorHints(): Int {
        val wm = wallpaperManager ?: return 0
        return try {
            wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.colorHints ?: 0
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to query initial system wallpaper colors", e)
            0
        }
    }

    companion object {
        private const val TAG = "RamsWallpaperHints"
    }
}

/**
 * Priority-ordered system bar icon contrast controller for `MainActivity` and `RecentsActivity`.
 *
 * Mirrors AOSP Launcher3 `SystemUiController.java:31-107` and stock OplusLauncher
 * `SystemUiController.java:11-55`, applying the resolved state via both
 * [WindowCompat.getInsetsController] (`APPEARANCE_LIGHT_STATUS_BARS` /
 * `APPEARANCE_LIGHT_NAVIGATION_BARS`, required on AOSP 17 `ViewRootImpl.java:3826-3836`)
 * and `decorView.systemUiVisibility` light-bar flags.
 */
class LauncherSystemUiController(private val window: Window) {

    private val resolver = SystemUiStateResolver()

    val isLightStatusBar: Boolean
        get() = resolver.lightStatusBar

    val isLightNavigationBar: Boolean
        get() = resolver.lightNavigationBar

    fun updateUiState(uiState: Int, isLight: Boolean) {
        applyAppearance(resolver.updateUiState(uiState, isLight))
    }

    fun updateUiState(uiState: Int, flags: Int) {
        applyAppearance(resolver.updateUiState(uiState, flags))
    }

    @Suppress("DEPRECATION")
    private fun applyAppearance(appearance: SystemBarAppearance) {
        val decorView = window.decorView
        WindowCompat.getInsetsController(window, decorView).apply {
            isAppearanceLightStatusBars = appearance.lightStatusBar
            isAppearanceLightNavigationBars = appearance.lightNavigationBar
        }
        val oldVis = decorView.systemUiVisibility
        var newVis = oldVis
        newVis = if (appearance.lightStatusBar) {
            newVis or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        } else {
            newVis and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        }
        newVis = if (appearance.lightNavigationBar) {
            newVis or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        } else {
            newVis and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
        }
        if (newVis != oldVis) {
            decorView.systemUiVisibility = newVis
        }
    }
}
