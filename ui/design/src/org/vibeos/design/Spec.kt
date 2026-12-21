/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.design

/**
 * Pure-JVM numeric specification for VibeOS v5 design tokens and device-independent layout grid.
 *
 * Kept free of Android and Compose imports so host JVM unit tests verify exact constants.
 */
object VibeSpec {
    const val BLACK: Long = 0xFF000000L
    const val CREAM: Long = 0xFFF4ECDBL
    const val ORANGE: Long = 0xFFF26B1FL
    const val CREAM_HIGHLIGHT: Long = 0xFFFBF6ECL
    const val CREAM_SHADE: Long = 0xFFEEE4CFL

    // Cream dimmed by v5 opacity roles (premultiplied-free ARGB).
    const val CREAM_MUTED: Long = 0xB3F4ECDBL       // 0.70 VibeAlpha.Muted
    const val CREAM_SOFT: Long = 0xBFF4ECDBL        // 0.75 VibeAlpha.Soft
    const val CREAM_QUIET: Long = 0xCCF4ECDBL       // 0.80 VibeAlpha.Quiet
    const val CREAM_FAINT: Long = 0x99F4ECDBL       // 0.60 VibeAlpha.Faint
    const val CREAM_PLACEHOLDER: Long = 0x80F4ECDBL // 0.50 VibeAlpha.Placeholder
    const val CREAM_LINE: Long = 0x59F4ECDBL        // 0.35 VibeAlpha.Line
    const val CREAM_ARTWORK: Long = 0x33F4ECDBL     // 0.20 VibeAlpha.Artwork
    const val CREAM_TINT: Long = 0x24F4ECDBL        // 0.14 VibeAlpha.Tint
    const val CREAM_KEY_CAP: Long = 0x1AF4ECDBL     // 0.10 VibeAlpha.KeyCap

    // Legacy semantic aliases re-pointed to the VibeOS v5 palette (merged from the retired
    // legacy Spec object so callers cannot render the retired paper #F2F2F0 look).
    @Deprecated("Use VibeSpec.BLACK or com.vibeos.ui.theme.VibeTheme")
    const val PAPER: Long = BLACK
    @Deprecated("Use VibeSpec.CREAM or com.vibeos.ui.theme.VibeTheme")
    const val INK: Long = CREAM
    @Deprecated("Use VibeSpec.CREAM_MUTED or com.vibeos.ui.theme.VibeTheme")
    const val QUIET_INK: Long = CREAM_MUTED
    @Deprecated("Use VibeSpec.CREAM_PLACEHOLDER or com.vibeos.ui.theme.VibeTheme")
    const val FIELD_EXAMPLE_INK: Long = CREAM_PLACEHOLDER
    @Deprecated("Use VibeSpec.CREAM_LINE or com.vibeos.ui.theme.VibeTheme")
    const val HAIRLINE: Long = CREAM_LINE
    @Deprecated("Use VibeSpec.CREAM_TINT or com.vibeos.ui.theme.VibeTheme")
    const val LIGHT_TONE: Long = CREAM_TINT
    @Deprecated("Use VibeSpec.CREAM_ARTWORK or com.vibeos.ui.theme.VibeTheme")
    const val DARK_TONE: Long = CREAM_ARTWORK
    @Deprecated("Use VibeSpec.BLACK or com.vibeos.ui.theme.VibeTheme")
    const val KEYBOARD_TRAY: Long = BLACK

    @Deprecated("Use VibeSpec.BLACK or com.vibeos.ui.theme.VibeTheme")
    const val ON_ORANGE: Long = BLACK
    @Deprecated("Use VibeSpec.CREAM or com.vibeos.ui.theme.VibeTheme")
    const val GREEN: Long = CREAM
    @Deprecated("Use VibeSpec.ORANGE or com.vibeos.ui.theme.VibeTheme")
    const val RED: Long = ORANGE
    @Deprecated("Use VibeSpec.ORANGE or com.vibeos.ui.theme.VibeTheme")
    const val RED_WORD_ON_TONE: Long = ORANGE

    @Deprecated("Use VibeSpec.BLACK or com.vibeos.ui.theme.VibeTheme")
    const val PLACE_COMMUNICATION: Long = BLACK
    @Deprecated("Use VibeSpec.BLACK or com.vibeos.ui.theme.VibeTheme")
    const val PLACE_ENTERTAINMENT: Long = BLACK
    @Deprecated("Use VibeSpec.BLACK or com.vibeos.ui.theme.VibeTheme")
    const val PLACE_TOOLS: Long = BLACK
    @Deprecated("Use VibeSpec.BLACK or com.vibeos.ui.theme.VibeTheme")
    const val PLACE_MACHINE: Long = BLACK

    @Deprecated("Use VibeSpec.BLACK or com.vibeos.ui.theme.VibeTheme")
    const val GLASS: Long = BLACK
}

/**
 * Transitional reference-phone constants kept strictly for `ui/systemui` callers pending track
 * `v37-systemui` migration (audit rows 11-12).
 *
 * Runtime UI must NEVER read these constants; read live [android.view.WindowInsets],
 * [android.view.DisplayCutout], [android.view.RoundedCorner], and
 * `FingerprintManager.getSensorPropertiesInternal()` instead. Host screenshot tests use
 * `DisplayProfile` in `vendor/vibeos/ui/screenshot`.
 */
@Deprecated(
    "Do not read device constants at runtime; use WindowInsets/DisplayCutout/RoundedCorner/" +
        "FingerprintManager, or DisplayProfile in ui/screenshot for tests.",
)
object DeviceSpec {
    const val WIDTH_PX: Int = 1272
    const val HEIGHT_PX: Int = 2800
    const val DENSITY: Float = 3.0f
    const val HOLE_HEIGHT_DP: Float = 47f
    const val HOLE_CLEARANCE_DP: Float = 8f
    const val UDFPS_CENTER_X_DP: Float = 212f
    const val UDFPS_CENTER_Y_DP: Float = 696.33f
    const val UDFPS_RADIUS_DP: Float = 32.67f
}

/**
 * The VibeOS layout grid (all values in dp except 64-unit tile grid constants).
 */
object GridSpec {
    const val MARGIN_DP: Float = 24f
    const val TILE_DP: Float = 44f
    const val TILE_GAP_DP: Float = 17f

    /** Text column offset from margin: 44dp tile + 17dp gap = 61dp (85dp from screen edge). */
    const val TEXT_OFFSET_DP: Float = 61f
    const val TEXT_COLUMN_DP: Float = 85f

    /** Minimum horizontal clearance kept clear on either side of a top display cutout. */
    const val CUTOUT_CLEARANCE_DP: Float = 8f

    /** Vertical clearance between the live status bar / display cutout inset and the header band. */
    const val HEADER_TOP_GAP_DP: Float = 12f

    /** Header band, footer band, every button, and every single-line field. */
    const val BAND_DP: Float = 48f

    /** Legacy fixed header-top fallback for headless layouts without window insets. */
    @Deprecated("Derive top clearance at runtime from WindowInsets.statusBars / displayCutout + HEADER_TOP_GAP_DP")
    const val TOP_DP: Float = 59f

    /** Space below the footer band to the bottom edge. */
    const val BOTTOM_DP: Float = 34f

    /** Legacy fixed content-top fallback for headless layouts without window insets. */
    @Deprecated("Derive content top at runtime from live status/cutout insets + header height")
    const val CONTENT_TOP_DP: Float = 108f

    /** Legacy fixed footer-top coordinate on a 933dp reference viewport (933 - 34 - 48 = 851). */
    @Deprecated("Derive footer placement at runtime from container height minus BOTTOM_DP and BAND_DP")
    const val FOOTER_TOP_DP: Float = 851f

    /** Corner radius of surfaces that show (fields, tiles, windows). */
    const val CORNER_DP: Float = 10f

    /** Round-ended radius for 68dp keypad keys (half their height). */
    const val KEY_CORNER_DP: Float = 34f

    /** Width of a field's kind beside its value (e.g. "Mobile", "Work"). */
    const val PAIR_DP: Float = 112f

    /** Keypad key height (5 rows, ending 24dp above the footer). */
    const val KEY_HEIGHT_DP: Float = 68f

    /** Gap between keypad keys and between paired buttons. */
    const val KEY_GAP_DP: Float = 9f

    /** Reference width of a paired button on a 424dp viewport: (424 - 2*24 - 9) / 2 = 183.5dp. */
    const val BUTTON_WIDTH_DP: Float = 183.5f

    /** Standard row heights: 62dp without tile, 64dp with tile, 72dp for a Place on Home. */
    const val ROW_DP: Float = 62f
    const val ROW_TILE_DP: Float = 64f
    const val ROW_PLACE_DP: Float = 72f

    /** Vertical spacing rhythm. */
    const val SECTION_TOP_DP: Float = 28f
    const val FORM_TOP_DP: Float = 16f
    const val LABEL_GAP_DP: Float = 8f
    const val FIELD_GAP_DP: Float = 20f

    /** Keyboard tray spacing. */
    const val KEYBOARD_GAP_DP: Float = 6f
    const val KEYBOARD_LOW_DP: Float = 22f

    /** Indicator light socket and lit orange lamp diameters. */
    const val LIGHT_DP: Float = 8f
    const val LAMP_DP: Float = 5f

    /** Minimum accessible touch target size. */
    const val MIN_TARGET_DP: Float = 48f

    /** Monoline glyph drawing grid and stroke weights. */
    const val TILE_GRID_UNITS: Float = 64f
    const val TILE_CORNER_UNITS: Float = 14.5f
    const val GLYPH_STROKE_UNITS: Float = 2.5f
    const val MARK_STROKE_DP: Float = 1.5f
    const val NEEDLE_STROKE_DP: Float = 2f
}

/**
 * Motion timing and easing curve (zero bounce, zero overshoot, 2D only).
 */
object MotionSpec {
    const val PRESS_MS: Int = 0
    const val RELEASE_MS: Int = 120
    const val STANDARD_MS: Int = 200
    const val EMPHASIZED_MS: Int = 250

    const val EASE_OUT_X1: Float = 0.2f
    const val EASE_OUT_Y1: Float = 0f
    const val EASE_OUT_X2: Float = 0f
    const val EASE_OUT_Y2: Float = 1f
}

/**
 * All 15 named typographic styles from guidelines/tokens.json.
 */
enum class TypeStyleSpec(
    val tokenName: String,
    val sizeSp: Float,
    val weight: Int,
    val tabular: Boolean,
    val quietByDefault: Boolean = false,
) {
    Clock("clock", 88f, 300, tabular = true),
    ThingName("thing-name", 34f, 300, tabular = false),
    PadDigit("pad-digit", 32f, 300, tabular = false),
    Title("title", 28f, 500, tabular = false),
    AppName("app-name", 18f, 400, tabular = false),
    Body("body", 17f, 400, tabular = false),
    RowTitleStrong("row-title-strong", 17f, 500, tabular = false),
    Button("button", 16f, 400, tabular = false),
    Secondary("secondary", 15f, 400, tabular = false),
    KeyCommand("key-command", 15f, 500, tabular = false),
    StatusTime("status-time", 14f, 500, tabular = true),
    Status("status", 14f, 400, tabular = false),
    State("state", 13f, 400, tabular = false, quietByDefault = true),
    Section("section", 13f, 500, tabular = false, quietByDefault = true),
    ScaleFigure("scale-figure", 11f, 400, tabular = true, quietByDefault = true),
}

/**
 * Pure-JVM specification for Toggle geometry and touch bounds.
 * The drawn track is 56 x 32 dp centered inside a 56 x 48 dp touch target.
 */
object ToggleSpec {
    const val WIDTH_DP: Float = 56f
    const val TRACK_HEIGHT_DP: Float = 32f
    const val TOUCH_HEIGHT_DP: Float = GridSpec.MIN_TARGET_DP
    const val INSET_DP: Float = 4f
    const val THUMB_DIAMETER_DP: Float = TRACK_HEIGHT_DP - 2f * INSET_DP
}

/**
 * Resolved static colours for a [HairlineButton] before press inversion.
 */
data class ButtonColorSpec(
    val bodyArgb: Long,
    val wordArgb: Long,
    val outlined: Boolean,
    val filled: Boolean,
    val idle: Boolean,
)

/**
 * Pure-JVM button state colour resolver enforcing DESIGN-RULES.md and the owner's contrast decision:
 *  - Idle / not ready: Paper body + 1px QuietInk outline + QuietInk word.
 *  - Filled main act (main = true with Red or Green): solid Red (#B43619) or Green (#3C7A22) body + Paper word.
 *  - Destructive side act (main = false with Red): LightTone body + RedWordOnTone (#A33015, 5.06:1).
 *  - Ordinary act: LightTone body + requested ink colour (default Ink #262626).
 */
object ButtonSpec {
    fun resolve(colorArgb: Long, main: Boolean, enabled: Boolean): ButtonColorSpec {
        val idle = !enabled || colorArgb == VibeSpec.QUIET_INK
        if (idle) {
            return ButtonColorSpec(
                bodyArgb = VibeSpec.PAPER,
                wordArgb = VibeSpec.QUIET_INK,
                outlined = true,
                filled = false,
                idle = true,
            )
        }
        val filled = main && (colorArgb == VibeSpec.RED || colorArgb == VibeSpec.GREEN)
        if (filled) {
            return ButtonColorSpec(
                bodyArgb = colorArgb,
                wordArgb = VibeSpec.PAPER,
                outlined = false,
                filled = true,
                idle = false,
            )
        }
        val word = if (colorArgb == VibeSpec.RED || colorArgb == VibeSpec.RED_WORD_ON_TONE) {
            VibeSpec.RED_WORD_ON_TONE
        } else {
            colorArgb
        }
        return ButtonColorSpec(
            bodyArgb = VibeSpec.LIGHT_TONE,
            wordArgb = word,
            outlined = false,
            filled = false,
            idle = false,
        )
    }
}

/**
 * Pure-JVM logic for the unified 5-row VibeOS keypad and right-filling large figures.
 */
object KeypadSpec {
    const val ROWS: Int = 5
    const val COLS: Int = 3
    const val BOTTOM_CLEARANCE_DP: Float = 24f

    fun rows(starHash: Boolean = false, erase: Boolean = true): List<List<String>> {
        val row4 = if (starHash) listOf("*", "0", "#") else listOf("", "0", "")
        val row5 = listOf("", "", if (erase) "Erase" else "")
        return listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            row4,
            row5,
        )
    }

    /**
     * Formats right-filling digit strings (e.g. "1000" for 3 groups of 2 -> ["00", "10", "00"], typed = 2)
     * so groups not yet reached stay in quiet ink while typed groups render in ink.
     */
    fun formatRightFilled(
        digits: String,
        groupCount: Int,
        groupWidth: Int = 2,
    ): Pair<List<String>, Int> {
        require(groupCount > 0) { "groupCount must be positive" }
        require(groupWidth > 0) { "groupWidth must be positive" }
        val totalSlots = groupCount * groupWidth
        val clean = digits.filter { it.isDigit() }.takeLast(totalSlots)
        val padded = clean.padStart(totalSlots, '0')
        val groups = (0 until groupCount).map { i ->
            padded.substring(i * groupWidth, (i + 1) * groupWidth)
        }
        val typedGroups = if (clean.isEmpty()) 0 else ((clean.length - 1) / groupWidth) + 1
        return groups to typedGroups
    }
}

/**
 * Pure-JVM calibrated scale coordinate and detent math.
 */
object ScaleSpec {
    const val TRACK_HEIGHT_DP: Float = 48f
    const val END_PAD_DP: Float = 8f
    const val BASELINE_Y_DP: Float = 12f
    const val MINOR_TICK_DP: Float = 5f
    const val MAJOR_TICK_DP: Float = 10f
    const val LABEL_OFFSET_DP: Float = 28f
    const val DEFAULT_MAX: Int = 100
    const val DEFAULT_MINOR_STEP: Int = 5
    const val DEFAULT_MAJOR_STEP: Int = 10

    fun valueForX(x: Float, width: Float, padPx: Float, length: Int = DEFAULT_MAX): Int {
        if (length <= 0) return 0
        val usable = (width - 2f * padPx).coerceAtLeast(1f)
        val fraction = ((x - padPx) / usable).coerceIn(0f, 1f)
        return Math.round(fraction * length).coerceIn(0, length)
    }

    fun crossedMajorDetent(previous: Int, current: Int, majorStep: Int = DEFAULT_MAJOR_STEP): Boolean {
        if (majorStep <= 0) return false
        return (previous / majorStep) != (current / majorStep)
    }
}

/**
 * Pure-JVM StatusLine notice priority and colour rules.
 */
object StatusLineSpec {
    data class Notice(
        val text: String,
        val colorArgb: Long,
        val mediumWeight: Boolean = false,
    )

    fun connectionNotice(flightMode: Boolean, online: Boolean): Notice? = when {
        flightMode -> Notice("Flight mode", VibeSpec.INK)
        !online -> Notice("No connection", VibeSpec.INK)
        else -> null
    }

    fun rightNotice(
        batteryPercent: Int,
        charging: Boolean,
        ongoingCallDuration: String?,
    ): Notice? = when {
        !ongoingCallDuration.isNullOrEmpty() -> Notice(
            text = "On a call  $ongoingCallDuration",
            colorArgb = VibeSpec.GREEN,
            mediumWeight = true,
        )
        !charging && batteryPercent <= 20 -> Notice(
            text = "Battery $batteryPercent%",
            colorArgb = if (batteryPercent <= 10) VibeSpec.RED else VibeSpec.QUIET_INK,
            mediumWeight = false,
        )
        else -> null
    }
}

/**
 * Pure-JVM DrawerState settling and halfway-tick rules.
 */
object DrawerSpec {
    fun settleTarget(progress: Float, velocity: Float, flingThreshold: Float): Float = when {
        velocity < -flingThreshold -> 1f
        velocity > flingThreshold -> 0f
        progress >= 0.5f -> 1f
        else -> 0f
    }

    fun crossedHalfway(before: Float, after: Float): Boolean =
        (before < 0.5f) != (after < 0.5f)
}

/**
 * Pure-JVM axis-aligned rectangle used for nearest-key hit routing.
 */
data class KeyBoundsRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val isEmpty: Boolean get() = right <= left || bottom <= top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

/**
 * Pure-JVM nearest-key routing math shared by [Keypad], [VibeImeKeyboard], and [NumericKeyboard].
 *
 * Distance to a key rectangle is 0 inside (or on the boundary of) the rectangle and Euclidean
 * distance to the nearest rectangle edge/corner outside it. Ties are broken by the nearer
 * rectangle centre.
 */
object KeyHitSpec {
    private const val RELATIVE_TIE_EPSILON: Float = 1e-4f

    fun rectDistanceSquared(rect: KeyBoundsRect, x: Float, y: Float): Float {
        val dx = when {
            x < rect.left -> rect.left - x
            x > rect.right -> x - rect.right
            else -> 0f
        }
        val dy = when {
            y < rect.top -> rect.top - y
            y > rect.bottom -> y - rect.bottom
            else -> 0f
        }
        return dx * dx + dy * dy
    }

    fun centerDistanceSquared(rect: KeyBoundsRect, x: Float, y: Float): Float {
        val dx = x - rect.centerX
        val dy = y - rect.centerY
        return dx * dx + dy * dy
    }

    /**
     * Returns the index of the non-empty rectangle in [rects] nearest to ([x], [y]), or `-1`
     * if [rects] contains no non-empty rectangles.
     */
    fun findNearestIndex(rects: List<KeyBoundsRect>, x: Float, y: Float): Int {
        var bestIndex = -1
        var bestRectDistSq = Float.POSITIVE_INFINITY
        var bestCenterDistSq = Float.POSITIVE_INFINITY
        for (i in rects.indices) {
            val rect = rects[i]
            if (rect.isEmpty) continue
            val rectDistSq = rectDistanceSquared(rect, x, y)
            val centerDistSq = centerDistanceSquared(rect, x, y)
            if (bestIndex < 0) {
                bestIndex = i
                bestRectDistSq = rectDistSq
                bestCenterDistSq = centerDistSq
                continue
            }
            val better = when {
                rectDistSq == 0f && bestRectDistSq > 0f -> true
                bestRectDistSq == 0f && rectDistSq > 0f -> false
                else -> {
                    val eps = RELATIVE_TIE_EPSILON * maxOf(1f, bestRectDistSq)
                    when {
                        rectDistSq < bestRectDistSq - eps -> true
                        kotlin.math.abs(rectDistSq - bestRectDistSq) <= eps -> {
                            val centerEps = RELATIVE_TIE_EPSILON * maxOf(1f, bestCenterDistSq)
                            centerDistSq < bestCenterDistSq - centerEps
                        }
                        else -> false
                    }
                }
            }
            if (better) {
                bestIndex = i
                bestRectDistSq = rectDistSq
                bestCenterDistSq = centerDistSq
            }
        }
        return bestIndex
    }
}

/**
 * Pure-JVM ARGB token set for wallpaper-backed VibeOS surfaces (Home, Recents, Lockscreen,
 * and transparent StatusLine over wallpaper).
 */
data class WallpaperTextPaletteSpec(
    val supportsDarkText: Boolean,
    val primaryTextArgb: Long,
    val secondaryTextArgb: Long,
    val hairlineArgb: Long,
    val shadowColorArgb: Long,
    val hasTextShadow: Boolean,
)

/**
 * Shared pure-JVM wallpaper contrast specification reused by `VibeLauncher` (Home / Recents)
 * and `VibeSystemUILib` (Lockscreen / StatusLine).
 *
 * References:
 *  - AOSP `frameworks/base/core/java/android/app/WallpaperColors.java:77,593-595` (`HINT_SUPPORTS_DARK_TEXT = 1 << 0`)
 *  - AOSP `frameworks/base/packages/SystemUI/src/com/android/systemui/colorextraction/SysuiColorExtractor.java:99,128-130`,
 *    `frameworks/base/core/java/com/android/internal/colorextraction/types/Tonal.java:249-273`
 *  - AOSP `packages/apps/Launcher3/src/com/android/launcher3/util/Themes.java:45-60`,
 *    `res/values/styles.xml:62-66,111-116,397-407`, `res/values/colors.xml:74`
 */
object VibeWallpaperContrastSpec {
    /** Mirrors `android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT` (`1 << 0`). */
    const val HINT_SUPPORTS_DARK_TEXT: Int = 1 shl 0

    /** Mirrors `android.app.WallpaperColors.HINT_SUPPORTS_DARK_THEME` (`1 << 1`). */
    const val HINT_SUPPORTS_DARK_THEME: Int = 1 shl 1

    /** Shadow blur radius in dp for light text over dark wallpapers (`Launcher3 styles.xml:402`). */
    const val TEXT_SHADOW_BLUR_DP: Float = 1.5f

    /** Shadow vertical offset in dp for light text over dark wallpapers (`Launcher3 styles.xml:406`). */
    const val TEXT_SHADOW_OFFSET_Y_DP: Float = 0.5f

    /** Returns true when `WallpaperColors.getColorHints()` allows dark foreground text. */
    fun supportsDarkText(colorHints: Int): Boolean =
        (colorHints and HINT_SUPPORTS_DARK_TEXT) != 0

    /** Light text over dark/normal wallpaper (`HINT_SUPPORTS_DARK_TEXT` off). */
    val LIGHT_TEXT_PALETTE = WallpaperTextPaletteSpec(
        supportsDarkText = false,
        primaryTextArgb = 0xFFFFFFFFL,
        secondaryTextArgb = 0xCCFFFFFFL,
        hairlineArgb = 0x33FFFFFFL,
        shadowColorArgb = 0xB0000000L,
        hasTextShadow = true,
    )

    /** Dark text over light/bright wallpaper (`HINT_SUPPORTS_DARK_TEXT` on, including `#F2F2F0` Paper). */
    val DARK_TEXT_PALETTE = WallpaperTextPaletteSpec(
        supportsDarkText = true,
        primaryTextArgb = 0xFF000000L,
        secondaryTextArgb = 0x99000000L,
        hairlineArgb = 0x1A000000L,
        shadowColorArgb = 0x00000000L,
        hasTextShadow = false,
    )

    /** Crisp white text with no drop shadow on solid black AOD (`LightRevealScrim` / `ScrimState.AOD`). */
    val AOD_TEXT_PALETTE = WallpaperTextPaletteSpec(
        supportsDarkText = false,
        primaryTextArgb = 0xFFFFFFFFL,
        secondaryTextArgb = 0xCCFFFFFFL,
        hairlineArgb = 0x33FFFFFFL,
        shadowColorArgb = 0x00000000L,
        hasTextShadow = false,
    )

    /** Resolves ARGB tokens for an awake wallpaper-backed surface. */
    fun paletteFor(supportsDarkText: Boolean): WallpaperTextPaletteSpec =
        if (supportsDarkText) DARK_TEXT_PALETTE else LIGHT_TEXT_PALETTE

    /**
     * Resolves ARGB tokens for Lockscreen: while dozing on black AOD, forces white-on-black
     * contrast with no shadow; while awake, follows the lock wallpaper's `HINT_SUPPORTS_DARK_TEXT`.
     */
    fun lockscreenPaletteFor(supportsDarkText: Boolean, isDozing: Boolean): WallpaperTextPaletteSpec =
        if (isDozing) AOD_TEXT_PALETTE else paletteFor(supportsDarkText)
}
