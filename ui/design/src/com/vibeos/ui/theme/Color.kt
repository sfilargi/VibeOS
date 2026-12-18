package com.vibeos.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** The three inks of VibeOS v5, plus the two knob shades of the cream. */
object VibePalette {
    val Black = Color(0xFF000000)
    val Cream = Color(0xFFF4ECDB)
    val Orange = Color(0xFFF26B1F)
    val CreamHighlight = Color(0xFFFBF6EC)
    val CreamShade = Color(0xFFEEE4CF)
}

/**
 * Text and glyph emphasis. The mockups dim cream by opacity, never by another colour;
 * these are the opacities they use, by role.
 */
object VibeAlpha {
    /** Supporting text: subtitles, section labels, meta values (CSS opacity 0.7). */
    const val Muted = 0.7f
    /** Weather / secondary inline text (0.75). */
    const val Soft = 0.75f
    /** Body copy that is a little quieter than titles (0.8). */
    const val Quiet = 0.8f
    /** Grabber bars and footnotes (0.6). */
    const val Faint = 0.6f
    /** Placeholder text in inputs (0.5). */
    const val Placeholder = 0.5f
    /** Hairline dividers and quiet outlines (0.35). */
    const val Line = 0.35f
    /** Filled-but-quiet tint, e.g. level fill and key caps (0.14 / 0.1). */
    const val Tint = 0.14f
    const val KeyCap = 0.1f
    /** Placeholder artwork tiles (0.2). */
    const val Artwork = 0.2f
    /** Camera viewfinder surface, foreground scene fill, grid and capture overlays. */
    const val ViewfinderSurface = 0.05f
    const val ViewfinderForeground = 0.16f
    const val ViewfinderGrid = 0.3f
    const val ViewfinderOverlay = 0.85f
}

@Immutable
data class VibeColors(
    /** The page. */
    val background: Color = VibePalette.Black,
    /** Text, outlines and glyphs on the page. */
    val content: Color = VibePalette.Cream,
    /** The one accent: live state (unread, on, now, selected value). */
    val accent: Color = VibePalette.Orange,
    /** Text and glyphs on a cream (filled) control. */
    val onContent: Color = VibePalette.Black,
    /** 1 dp row dividers and quiet outlines. */
    val line: Color = VibePalette.Cream.copy(alpha = VibeAlpha.Line),
    /** Knob gradient (swipe controls). */
    val knobHighlight: Color = VibePalette.CreamHighlight,
    val knobShade: Color = VibePalette.CreamShade,
)
