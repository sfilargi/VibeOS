/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

/**
 * Pure-JVM specification for wallpaper-hint text contrast and priority-ordered system bar
 * appearance on Home and Recents.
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
    const val HINT_SUPPORTS_DARK_TEXT: Int = 1 shl 0

    /** Mirrors `android.app.WallpaperColors.HINT_SUPPORTS_DARK_THEME` (1 << 1). */
    const val HINT_SUPPORTS_DARK_THEME: Int = 1 shl 1

    /**
     * Stock OplusLauncher `OverviewState.java:201` (0.25f alpha) over `Scrim.java:38`
     * (`wallpaper_popup_scrim` = `@android:color/system_neutral1_900` = `#1B1B1B`).
     */
    const val RECENTS_SCRIM_ARGB: Long = 0x401B1B1BL

    /** Shadow blur radius in dp for light text over dark wallpapers (`styles.xml:402`). */
    const val TEXT_SHADOW_BLUR_DP: Float = 1.5f

    /** Shadow vertical offset in dp for light text over dark wallpapers (`styles.xml:406`). */
    const val TEXT_SHADOW_OFFSET_Y_DP: Float = 0.5f

    /** Returns true when the wallpaper color hints allow dark text and dark system bar icons. */
    fun supportsDarkText(colorHints: Int): Boolean =
        (colorHints and HINT_SUPPORTS_DARK_TEXT) != 0

    /** Resolves exact ARGB foreground/divider/shadow tokens for Home and Recents over wallpaper. */
    fun paletteFor(supportsDarkText: Boolean): WallpaperTextPaletteSpec =
        if (supportsDarkText) DARK_TEXT_PALETTE else LIGHT_TEXT_PALETTE

    /**
     * Light text over dark/normal wallpaper (`HINT_SUPPORTS_DARK_TEXT` off):
     *  - primary `#FFFFFFFF` (`workspace_text_color_light`, `oplauncher-res.txt:13207-13208`)
     *  - secondary `#CCFFFFFF` (`Launcher3 colors.xml:74` `text_color_tertiary_dark`)
     *  - hairline `#33FFFFFF` (`launcher_all_apps_divider_color` night, `oplauncher-res.txt:10943`)
     *  - shadow `#B0000000` (`workspaceShadowColor`, `styles.xml:64`, `oplauncher-res.txt:133647`)
     */
    val LIGHT_TEXT_PALETTE = WallpaperTextPaletteSpec(
        supportsDarkText = false,
        primaryTextArgb = 0xFFFFFFFFL,
        secondaryTextArgb = 0xCCFFFFFFL,
        hairlineArgb = 0x33FFFFFFL,
        shadowColorArgb = 0xB0000000L,
        hasTextShadow = true,
    )

    /**
     * Dark text over light/bright wallpaper (`HINT_SUPPORTS_DARK_TEXT` on):
     *  - primary `#FF000000` (`workspace_text_color_dark`, `oplauncher-res.txt:13205-13206`)
     *  - secondary `#99000000` (60% black; matches `navbar_icon_dark_color` & stock dark secondary)
     *  - hairline `#1A000000` (`launcher_all_apps_divider_color` day, `oplauncher-res.txt:10942`)
     *  - shadow `#00000000` (none; `styles.xml:113`, `oplauncher-res.txt:133660`)
     */
    val DARK_TEXT_PALETTE = WallpaperTextPaletteSpec(
        supportsDarkText = true,
        primaryTextArgb = 0xFF000000L,
        secondaryTextArgb = 0x99000000L,
        hairlineArgb = 0x1A000000L,
        shadowColorArgb = 0x00000000L,
        hasTextShadow = false,
    )
}

/** Pure-JVM ARGB token set for wallpaper-backed launcher surfaces. */
data class WallpaperTextPaletteSpec(
    val supportsDarkText: Boolean,
    val primaryTextArgb: Long,
    val secondaryTextArgb: Long,
    val hairlineArgb: Long,
    val shadowColorArgb: Long,
    val hasTextShadow: Boolean,
)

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
