/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.design

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Transitional device-geometry aliases kept strictly for `ui/systemui` (`VibeStatusLine.kt`)
 * pending track `v37-systemui` migration (audit row 11).
 *
 * Runtime UI must read live [vibeStatusBarWindowInsets], [readTopDisplayCutoutRect], and
 * [readDisplayCornerRadiusPx] in the layout phase instead of hardcoded device constants.
 */
@Suppress("DEPRECATION")
@Deprecated(
    "Do not read device constants at runtime; use vibeStatusBarWindowInsets(), " +
        "readTopDisplayCutoutRect(), and readDisplayCornerRadiusPx() in the layout phase.",
)
object Device {
    val Hole: Dp = 25.33f.dp
    val HoleCentre: Dp = (DeviceSpec.HOLE_HEIGHT_DP / 2f).dp
    val HoleClearance: Dp = Grid.CutoutClearance
}

/**
 * Reference width of a paired button on a 424 dp viewport:
 * half the content width less half the 9 dp gap ((424 - 2 * 24 - 9) / 2 = 183.5 dp).
 */
val ButtonWidth: Dp = GridSpec.BUTTON_WIDTH_DP.dp

/**
 * The shared VibeOS layout grid.
 */
object Grid {
    /** Left and right screen margins. */
    val Margin: Dp = GridSpec.MARGIN_DP.dp

    /** Text column measured from the margin: 44dp tile + 17dp gap = 61dp (85dp from screen edge). */
    val Text: Dp = GridSpec.TEXT_OFFSET_DP.dp

    /** Absolute x-position of the text column from the screen edge (24 + 61 = 85dp). */
    val TextColumn: Dp = GridSpec.TEXT_COLUMN_DP.dp

    /** Minimum horizontal clearance kept clear on either side of a display cutout. */
    val CutoutClearance: Dp = GridSpec.CUTOUT_CLEARANCE_DP.dp

    /** Vertical clearance between the live status bar / display cutout inset and the header band. */
    val HeaderTopGap: Dp = GridSpec.HEADER_TOP_GAP_DP.dp

    /** App and place tile size. */
    val Tile: Dp = GridSpec.TILE_DP.dp

    /** Gap between a 44dp tile and its text. */
    val TileGap: Dp = GridSpec.TILE_GAP_DP.dp

    /** Header band, footer band, every button, and every single-line field. */
    val Band: Dp = GridSpec.BAND_DP.dp

    /** Legacy fixed header-top fallback for headless layouts without window insets. */
    @Suppress("DEPRECATION")
    @Deprecated("Derive top clearance at runtime from WindowInsets.statusBars / displayCutout + Grid.HeaderTopGap")
    val Top: Dp = GridSpec.TOP_DP.dp

    /** Clearance below the footer band to the bottom edge of the screen. */
    val Bottom: Dp = GridSpec.BOTTOM_DP.dp

    /** Legacy fixed content-top fallback for headless layouts without window insets. */
    @Suppress("DEPRECATION")
    @Deprecated("Derive content top at runtime from live status/cutout insets + header height")
    val ContentTop: Dp = GridSpec.CONTENT_TOP_DP.dp

    /** Legacy fixed footer-top coordinate on a 933dp reference viewport (933 - 34 - 48 = 851dp). */
    @Suppress("DEPRECATION")
    @Deprecated("Derive footer placement at runtime from container height minus Grid.Bottom and Grid.Band")
    val FooterTop: Dp = GridSpec.FOOTER_TOP_DP.dp

    /** Corner radius of surfaces that show (fields, tiles, windows). Pressed controls are round. */
    val Corner: Dp = GridSpec.CORNER_DP.dp

    /** Round-ended corner radius for 68dp keypad keys (half their height). */
    val KeyCorner: Dp = GridSpec.KEY_CORNER_DP.dp

    /** Width of a field's kind beside its value (e.g. "Mobile", "Work"). */
    val Pair: Dp = GridSpec.PAIR_DP.dp

    /** Fixed width of every button (183.5dp). */
    val Button: Dp = ButtonWidth

    /** Keypad key height and spacing. */
    val Key: Dp = GridSpec.KEY_HEIGHT_DP.dp
    val KeyGap: Dp = GridSpec.KEY_GAP_DP.dp

    /** Standard list row heights. */
    val Row: Dp = GridSpec.ROW_DP.dp
    val RowTile: Dp = GridSpec.ROW_TILE_DP.dp
    val RowPlace: Dp = GridSpec.ROW_PLACE_DP.dp

    /** Vertical spacing rhythm for sections and forms. */
    val SectionTop: Dp = GridSpec.SECTION_TOP_DP.dp
    val FormTop: Dp = GridSpec.FORM_TOP_DP.dp
    val LabelGap: Dp = GridSpec.LABEL_GAP_DP.dp
    val FieldGap: Dp = GridSpec.FIELD_GAP_DP.dp

    /** System keyboard tray spacing. */
    val KeyboardGap: Dp = GridSpec.KEYBOARD_GAP_DP.dp
    val KeyboardLow: Dp = GridSpec.KEYBOARD_LOW_DP.dp

    /** Indicator light socket (8dp) and lit orange lamp (5dp). */
    val Light: Dp = GridSpec.LIGHT_DP.dp
    val Lamp: Dp = GridSpec.LAMP_DP.dp

    /** Minimum accessible touch target size. */
    val MinTarget: Dp = GridSpec.MIN_TARGET_DP.dp

    /** Standard vector stroke weights. */
    val MarkStroke: Dp = GridSpec.MARK_STROKE_DP.dp
    val NeedleStroke: Dp = GridSpec.NEEDLE_STROKE_DP.dp
}
