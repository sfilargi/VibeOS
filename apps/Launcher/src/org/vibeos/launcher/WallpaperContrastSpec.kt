/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import org.vibeos.rams.design.RamsWallpaperContrastSpec
import org.vibeos.rams.design.WallpaperTextPaletteSpec

/**
 * Pure-JVM specification for wallpaper-hint text contrast and priority-ordered system bar
 * appearance on Home and Recents. Delegates shared palette tokens to [RamsWallpaperContrastSpec]
 * in `RamsDesignSystem` so Home, Recents, Lockscreen, and StatusLine stay identical.
 *
 * References:
 *  - Stock OplusLauncher: `Themes.java:14-31, 53-69` (`HINT_SUPPORTS_DARK_TEXT`),
 *    `SystemUiController.java:11-55`, `OverviewState.java:200-202`, `Scrim.java:38, 43-45`,
 *    `oplauncher-res.txt:10942-10943, 12836-12839, 13172-13173, 13205-13208, 133645-133662`.
 *  - AOSP Launcher3: `Themes.java:45-60`, `SystemUiController.java:31-107`,
 *    `res/values/styles.xml:62-66, 111-116, 160-166, 397-407`, `res/values/colors.xml:50-51, 74`.
 */
object WallpaperContrastSpec {

    /** Mirrors `android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT` (1 << 0). */
    const val HINT_SUPPORTS_DARK_TEXT: Int = RamsWallpaperContrastSpec.HINT_SUPPORTS_DARK_TEXT

    /** Mirrors `android.app.WallpaperColors.HINT_SUPPORTS_DARK_THEME` (1 << 1). */
    const val HINT_SUPPORTS_DARK_THEME: Int = RamsWallpaperContrastSpec.HINT_SUPPORTS_DARK_THEME

    /**
     * Stock OplusLauncher `OverviewState.java:201` (0.25f alpha) over `Scrim.java:38`
     * (`wallpaper_popup_scrim` = `@android:color/system_neutral1_900` = `#1B1B1B`).
     */
    const val RECENTS_SCRIM_ARGB: Long = 0x401B1B1BL

    /** Shadow blur radius in dp for light text over dark wallpapers (`styles.xml:402`). */
    const val TEXT_SHADOW_BLUR_DP: Float = RamsWallpaperContrastSpec.TEXT_SHADOW_BLUR_DP

    /** Shadow vertical offset in dp for light text over dark wallpapers (`styles.xml:406`). */
    const val TEXT_SHADOW_OFFSET_Y_DP: Float = RamsWallpaperContrastSpec.TEXT_SHADOW_OFFSET_Y_DP

    /** Returns true when the wallpaper color hints allow dark text and dark system bar icons. */
    fun supportsDarkText(colorHints: Int): Boolean =
        RamsWallpaperContrastSpec.supportsDarkText(colorHints)

    /** Resolves exact ARGB foreground/divider/shadow tokens for Home and Recents over wallpaper. */
    fun paletteFor(supportsDarkText: Boolean): WallpaperTextPaletteSpec =
        RamsWallpaperContrastSpec.paletteFor(supportsDarkText)

    val LIGHT_TEXT_PALETTE: WallpaperTextPaletteSpec = RamsWallpaperContrastSpec.LIGHT_TEXT_PALETTE

    val DARK_TEXT_PALETTE: WallpaperTextPaletteSpec = RamsWallpaperContrastSpec.DARK_TEXT_PALETTE
}

/** Resolved effective system bar icon light/dark appearance. */
data class SystemBarAppearance(
    val lightStatusBar: Boolean,
    val lightNavigationBar: Boolean,
)

/**
 * Pure-JVM 5-slot priority state machine mirroring AOSP Launcher3
 * `SystemUiController.java:31-107` and stock OplusLauncher `SystemUiController.java:11-55`.
 */
class SystemUiStateResolver(
    initialLightStatusBar: Boolean = false,
    initialLightNavigationBar: Boolean = false,
) {
    private val states = IntArray(STATE_COUNT)

    var lightStatusBar: Boolean = initialLightStatusBar
        private set

    var lightNavigationBar: Boolean = initialLightNavigationBar
        private set

    fun updateUiState(uiState: Int, isLight: Boolean): SystemBarAppearance =
        updateUiState(
            uiState,
            if (isLight) (FLAG_LIGHT_NAV or FLAG_LIGHT_STATUS) else (FLAG_DARK_NAV or FLAG_DARK_STATUS),
        )

    fun updateUiState(uiState: Int, flags: Int): SystemBarAppearance {
        require(uiState in 0 until STATE_COUNT) { "Invalid uiState: $uiState" }
        states[uiState] = flags
        return resolve()
    }

    fun getStateFlags(uiState: Int): Int {
        require(uiState in 0 until STATE_COUNT) { "Invalid uiState: $uiState" }
        return states[uiState]
    }

    fun resolve(): SystemBarAppearance {
        var statusLight = lightStatusBar
        var navLight = lightNavigationBar
        for (stateFlag in states) {
            if ((stateFlag and FLAG_LIGHT_NAV) != 0) {
                navLight = true
            } else if ((stateFlag and FLAG_DARK_NAV) != 0) {
                navLight = false
            }
            if ((stateFlag and FLAG_LIGHT_STATUS) != 0) {
                statusLight = true
            } else if ((stateFlag and FLAG_DARK_STATUS) != 0) {
                statusLight = false
            }
        }
        lightStatusBar = statusLight
        lightNavigationBar = navLight
        return SystemBarAppearance(
            lightStatusBar = statusLight,
            lightNavigationBar = navLight,
        )
    }

    companion object {
        const val UI_STATE_BASE_WINDOW: Int = 0
        const val UI_STATE_SCRIM_VIEW: Int = 1
        const val UI_STATE_WIDGET_BOTTOM_SHEET: Int = 2
        const val UI_STATE_FULLSCREEN_TASK: Int = 3
        const val UI_STATE_ALL_APPS: Int = 4
        const val STATE_COUNT: Int = 5

        const val FLAG_LIGHT_NAV: Int = 1 shl 0
        const val FLAG_DARK_NAV: Int = 1 shl 1
        const val FLAG_LIGHT_STATUS: Int = 1 shl 2
        const val FLAG_DARK_STATUS: Int = 1 shl 3
    }
}
