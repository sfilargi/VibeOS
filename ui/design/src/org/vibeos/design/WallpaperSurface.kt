/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow

/**
 * Resolved Compose foreground colors and optional drop shadow for transparent VibeOS surfaces
 * rendered directly over the system/lock wallpaper (Home, Recents, Lockscreen, StatusLine).
 */
@Immutable
data class WallpaperSurfaceColors(
    val primaryText: Color,
    val secondaryText: Color,
    val hairline: Color,
    val textShadow: Shadow?,
) {
    companion object {
        /** Neutral VibeOS Paper defaults (used by `MockScreen` storybook golden tests). */
        val Paper = WallpaperSurfaceColors(
            primaryText = Vibe.Ink,
            secondaryText = Vibe.QuietInk,
            hairline = Vibe.Hairline,
            textShadow = null,
        )

        fun fromSpec(spec: WallpaperTextPaletteSpec, density: Float): WallpaperSurfaceColors {
            val shadow = if (spec.hasTextShadow) {
                Shadow(
                    color = Color(spec.shadowColorArgb),
                    offset = Offset(0f, VibeWallpaperContrastSpec.TEXT_SHADOW_OFFSET_Y_DP * density),
                    blurRadius = VibeWallpaperContrastSpec.TEXT_SHADOW_BLUR_DP * density,
                )
            } else {
                null
            }
            return WallpaperSurfaceColors(
                primaryText = Color(spec.primaryTextArgb),
                secondaryText = Color(spec.secondaryTextArgb),
                hairline = Color(spec.hairlineArgb),
                textShadow = shadow,
            )
        }

        fun fromWallpaperHints(supportsDarkText: Boolean, density: Float): WallpaperSurfaceColors =
            fromSpec(VibeWallpaperContrastSpec.paletteFor(supportsDarkText), density)

        fun forLockscreen(
            supportsDarkText: Boolean,
            isDozing: Boolean,
            density: Float,
        ): WallpaperSurfaceColors =
            fromSpec(VibeWallpaperContrastSpec.lockscreenPaletteFor(supportsDarkText, isDozing), density)
    }
}
