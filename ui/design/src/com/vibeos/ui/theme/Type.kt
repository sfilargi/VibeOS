package com.vibeos.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.R
import kotlin.math.floor
import kotlin.math.nextDown

/** Inter, the only typeface: ExtraLight (200) for big numbers and titles, Light (300) for everything else. */
val Inter = FontFamily(
    Font(R.font.inter_extralight, FontWeight.ExtraLight),
    Font(R.font.inter_light, FontWeight.Light),
)

/**
 * Inter's own line height, CSS `normal`: hhea ascender 1984 + descender 494 over 2048 units
 * per em (both bundled weights; lineGap = 0).
 */
private const val InterHheaAscender = 1984f
private const val InterHheaDescender = 494f
private const val InterUnitsPerEm = 2048f
private const val InterNormalLineHeightEm = (InterHheaAscender + InterHheaDescender) / InterUnitsPerEm

/**
 * Blink's CSS `line-height: normal` height in device pixels for Inter 4.1
 * (`SimpleFontData::PlatformInit`: `lroundf(ascent) + lroundf(descent)` with half away from zero).
 *
 * Android's `GraphicsJNI::set_metrics_int` rounds negative `fAscent` via `SkScalarRoundToInt`
 * (`floor(x + 0.5)`), which rounds exact half-integers like `-46.5` (16 sp at 3x) toward zero
 * (`-46` instead of `-47`), making Android's default line box 1 px shorter than Blink's (`58` vs `59`).
 */
fun interNormalLineHeightPx(sizePx: Float): Float =
    floor(sizePx * InterHheaAscender / InterUnitsPerEm + 0.5f) +
        floor(sizePx * InterHheaDescender / InterUnitsPerEm + 0.5f)

/** Blink's CSS `line-height: normal` for Inter 4.1 at [fontSize], expressed in `sp`. */
@Composable
fun interNormalLineHeight(fontSize: TextUnit): TextUnit {
    val density = LocalDensity.current
    return with(density) {
        val targetPx = interNormalLineHeightPx(fontSize.toPx())
        var sp = targetPx.toSp()
        if (sp.toPx() > targetPx) {
            sp = sp.value.nextDown().sp
        }
        sp
    }
}

/**
 * CSS `line-height: normal` adjustment: when Android loses 1 px on a half-integer ascent
 * (`-46.5 -> -46` at 16 sp / 3x), the missing pixel belongs above the baseline (`Alignment.Bottom`,
 * `topRatio = 1f`), keeping descent intact and matching Blink's baseline and box height exactly.
 */
internal val CssNormalLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Bottom,
    trim = LineHeightStyle.Trim.None,
)

/** CSS line box when the line height adds leading: the extra is split evenly above and below. */
private val CssLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

/**
 * CSS line box when the line height is smaller than the font (e.g. `line-height: 1`): the box is
 * exactly the line height, the glyphs centred in it and overflowing it evenly. `Mode.Tight`
 * keeps Compose from padding the layout back out to the font's height.
 */
private val CssTightLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.Both,
    mode = LineHeightStyle.Mode.Tight,
)

/** Whether [lineHeight] is below Inter's own at [size] (negative leading in CSS terms). */
private fun isTight(size: TextUnit, lineHeight: TextUnit): Boolean = when {
    lineHeight.isEm -> lineHeight.value < InterNormalLineHeightEm
    lineHeight.isSp && size.isSp -> lineHeight.value / size.value < InterNormalLineHeightEm
    else -> false
}

/**
 * Builds an Inter style the way the mockups specify one: size, weight, line height, tracking.
 * [lineHeight] unspecified = CSS `normal` (the font's own metrics).
 *
 * Uses [TextMotion.Animated] (`SUBPIXEL_TEXT_FLAG | LINEAR_TEXT_FLAG | HINTING_OFF` in
 * `TextPaintExtensions.android.kt:171-183`) so Skia FreeType uses unhinted linear glyph advances
 * (`SkFontHost_FreeType.cpp:964-967,1382-1385`) and subpixel horizontal positioning rather than
 * legacy integer-rounded hinted advances, matching Blink/HarfBuzz at HiDPI (480 dpi / 3x).
 */
fun vibeTextStyle(
    size: TextUnit,
    weight: FontWeight = FontWeight.Light,
    lineHeight: TextUnit = TextUnit.Unspecified,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    tabularNumbers: Boolean = false,
): TextStyle = TextStyle(
    fontFamily = Inter,
    fontWeight = weight,
    fontSize = size,
    lineHeight = lineHeight,
    letterSpacing = letterSpacing,
    fontFeatureSettings = if (tabularNumbers) "tnum" else null,
    lineHeightStyle = if (isTight(size, lineHeight)) CssTightLineHeight else CssLineHeight,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    textMotion = TextMotion.Animated,
)

/** The type scale used across the mockups, by role. Sizes are CSS px = sp. */
@Immutable
data class VibeTypography(
    /** Lock-screen clock: 96 / 1, 200, -3. */
    val clockHero: TextStyle = vibeTextStyle(96.sp, FontWeight.ExtraLight, 1.em, (-3).sp, tabularNumbers = true),
    /** Big numbers (timer, stopwatch, alarm ringing): 56 / 1, 200, -1. */
    val displayLarge: TextStyle = vibeTextStyle(56.sp, FontWeight.ExtraLight, 1.em, (-1).sp, tabularNumbers = true),
    /** Home clock: 48 / 1, 200, -1.5. */
    val displayClock: TextStyle = vibeTextStyle(48.sp, FontWeight.ExtraLight, 1.em, (-1.5).sp, tabularNumbers = true),
    /** Medium numbers: 44 / 1, 200, -1. */
    val displayMedium: TextStyle = vibeTextStyle(44.sp, FontWeight.ExtraLight, 1.em, (-1).sp, tabularNumbers = true),
    /** Screen title in the header of an app's main screen: 30 / 48, 200, -0.4. */
    val titleLarge: TextStyle = vibeTextStyle(30.sp, FontWeight.ExtraLight, 48.sp, (-0.4).sp),
    /** Screen title of a sub-screen (settings pages): 25 / 48, 200, -0.4. */
    val titleMedium: TextStyle = vibeTextStyle(25.sp, FontWeight.ExtraLight, 48.sp, (-0.4).sp),
    /** Group number / large value: 26, 200. */
    val number: TextStyle = vibeTextStyle(26.sp, FontWeight.ExtraLight, tabularNumbers = true),
    /** Primary text of a list row: 19 / 24, 300. */
    val body: TextStyle = vibeTextStyle(19.sp, FontWeight.Light, 24.sp),
    /** 18, 300 (lock-screen weather, initials at 200). */
    val bodyLarge: TextStyle = vibeTextStyle(18.sp, FontWeight.Light, 24.sp),
    /** 17, 300. */
    val bodyMedium: TextStyle = vibeTextStyle(17.sp, FontWeight.Light),
    /** 16, 300: buttons, input text. Matches Blink's CSS `line-height: normal` (59 px at 3x). */
    val label: TextStyle = vibeTextStyle(16.sp, FontWeight.Light, lineHeight = InterNormalLineHeightEm.em)
        .copy(lineHeightStyle = CssNormalLineHeight),
    /** 15 / 20, 300: secondary lines, tab labels, values. */
    val bodySmall: TextStyle = vibeTextStyle(15.sp, FontWeight.Light, 20.sp),
    /** Subtitle of a list row: 14 / 18, 300 (shown at Muted). */
    val supporting: TextStyle = vibeTextStyle(14.sp, FontWeight.Light, 18.sp),
    /** Section header inside a list: 13 / 18, 300, +0.4 (shown at Muted). */
    val section: TextStyle = vibeTextStyle(13.sp, FontWeight.Light, 18.sp, 0.4.sp),
    /** Home group heading: 14 / 20, 300, +0.4 (shown at Muted). */
    val group: TextStyle = vibeTextStyle(14.sp, FontWeight.Light, 20.sp, 0.4.sp),
    /** Meta (time stamps, counts): 13, 300. */
    val meta: TextStyle = vibeTextStyle(13.sp, FontWeight.Light),
    /** Captions: 12, 300. */
    val caption: TextStyle = vibeTextStyle(12.sp, FontWeight.Light),
    /** Scale numbers under a level: 11 / 14, 300, tabular. */
    val scale: TextStyle = vibeTextStyle(11.sp, FontWeight.Light, 14.sp, tabularNumbers = true),
) {
    /** Inline meta text sharing the label's CSS normal line box and baseline. */
    val metaInLabelLineBox: TextStyle = meta.copy(
        lineHeight = (label.fontSize.value * InterNormalLineHeightEm).sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None),
    )
}
