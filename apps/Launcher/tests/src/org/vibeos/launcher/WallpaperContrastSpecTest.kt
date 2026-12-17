/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperContrastSpecTest {

    @Test
    fun supportsDarkTextFollowsHintBitExactly() {
        assertFalse(WallpaperContrastSpec.supportsDarkText(0))
        assertFalse(WallpaperContrastSpec.supportsDarkText(WallpaperContrastSpec.HINT_SUPPORTS_DARK_THEME))
        assertTrue(WallpaperContrastSpec.supportsDarkText(WallpaperContrastSpec.HINT_SUPPORTS_DARK_TEXT))
        assertTrue(
            WallpaperContrastSpec.supportsDarkText(
                WallpaperContrastSpec.HINT_SUPPORTS_DARK_TEXT or WallpaperContrastSpec.HINT_SUPPORTS_DARK_THEME,
            ),
        )
    }

    @Test
    fun paletteMatchesStockAndLauncher3LightAndDarkTokens() {
        val lightOnDark = WallpaperContrastSpec.paletteFor(supportsDarkText = false)
        assertFalse(lightOnDark.supportsDarkText)
        assertEquals(0xFFFFFFFFL, lightOnDark.primaryTextArgb)
        assertEquals(0xCCFFFFFFL, lightOnDark.secondaryTextArgb)
        assertEquals(0x33FFFFFFL, lightOnDark.hairlineArgb)
        assertEquals(0xB0000000L, lightOnDark.shadowColorArgb)
        assertTrue(lightOnDark.hasTextShadow)

        val darkOnLight = WallpaperContrastSpec.paletteFor(supportsDarkText = true)
        assertTrue(darkOnLight.supportsDarkText)
        assertEquals(0xFF000000L, darkOnLight.primaryTextArgb)
        assertEquals(0x99000000L, darkOnLight.secondaryTextArgb)
        assertEquals(0x1A000000L, darkOnLight.hairlineArgb)
        assertEquals(0x00000000L, darkOnLight.shadowColorArgb)
        assertFalse(darkOnLight.hasTextShadow)

        // Stock OplusLauncher OverviewState.java:201 (25% alpha) over system_neutral1_900 (#1B1B1B).
        assertEquals(0x401B1B1BL, WallpaperContrastSpec.RECENTS_SCRIM_ARGB)
    }

    @Test
    fun systemUiStateResolverFollowsPriorityOrderAndRevertsCleanly() {
        val resolver = SystemUiStateResolver()

        // Dark wallpaper -> light icons on status & nav bars (isLight = false).
        val darkBase = resolver.updateUiState(SystemUiStateResolver.UI_STATE_BASE_WINDOW, false)
        assertFalse(darkBase.lightStatusBar)
        assertFalse(darkBase.lightNavigationBar)

        // Opaque Paper overlay (All apps / Place detail / Ledger) overrides base window.
        val paperOverlay = resolver.updateUiState(SystemUiStateResolver.UI_STATE_SCRIM_VIEW, true)
        assertTrue(paperOverlay.lightStatusBar)
        assertTrue(paperOverlay.lightNavigationBar)

        // Wallpaper changes to light while overlay is open: bars stay light.
        val lightBaseUnderOverlay = resolver.updateUiState(SystemUiStateResolver.UI_STATE_BASE_WINDOW, true)
        assertTrue(lightBaseUnderOverlay.lightStatusBar)
        assertTrue(lightBaseUnderOverlay.lightNavigationBar)

        // Closing overlay exposes updated light base window.
        val lightBase = resolver.updateUiState(SystemUiStateResolver.UI_STATE_SCRIM_VIEW, 0)
        assertTrue(lightBase.lightStatusBar)
        assertTrue(lightBase.lightNavigationBar)

        // Switching wallpaper back to dark updates bars immediately when no overlay is open.
        val backToDark = resolver.updateUiState(SystemUiStateResolver.UI_STATE_BASE_WINDOW, false)
        assertFalse(backToDark.lightStatusBar)
        assertFalse(backToDark.lightNavigationBar)

        // Independent status-only / nav-only flags in higher slot preserve the other bar.
        val navOnlyLight = resolver.updateUiState(
            SystemUiStateResolver.UI_STATE_ALL_APPS,
            SystemUiStateResolver.FLAG_LIGHT_NAV,
        )
        assertFalse(navOnlyLight.lightStatusBar)
        assertTrue(navOnlyLight.lightNavigationBar)
    }
}
