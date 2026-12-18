/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow

/**
 * Resolved Compose foreground colors and optional drop shadow for transparent RamsOS surfaces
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
        /** Neutral RamsOS Paper defaults (used by `MockScreen` storybook golden tests). */
        val Paper = WallpaperSurfaceColors(
            primaryText = Rams.Ink,
            secondaryText = Rams.QuietInk,
            hairline = Rams.Hairline,
            textShadow = null,
        )

        fun fromSpec(spec: WallpaperTextPaletteSpec, density: Float): WallpaperSurfaceColors {
            val shadow = if (spec.hasTextShadow) {
                Shadow(
                    color = Color(spec.shadowColorArgb),
                    offset = Offset(0f, RamsWallpaperContrastSpec.TEXT_SHADOW_OFFSET_Y_DP * density),
                    blurRadius = RamsWallpaperContrastSpec.TEXT_SHADOW_BLUR_DP * density,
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
            fromSpec(RamsWallpaperContrastSpec.paletteFor(supportsDarkText), density)

        fun forLockscreen(
            supportsDarkText: Boolean,
            isDozing: Boolean,
            density: Float,
        ): WallpaperSurfaceColors =
            fromSpec(RamsWallpaperContrastSpec.lockscreenPaletteFor(supportsDarkText, isDozing), density)
    }
}
