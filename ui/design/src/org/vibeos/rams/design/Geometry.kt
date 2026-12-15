/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The target phone RamsOS is built for: OnePlus 15R (CPH2771, macan).
 * 1272 x 2800 px at 480 dpi (3.0x density) -> 424 x 933 dp.
 * Corner radius and display cutout are verified from VibeOSMacanFrameworkRes:
 *   - rounded_corner_radius = 135 px (45.0 dp)
 *   - config_mainBuiltInDisplayCutout = M -38,0 L -38,141 L 38,141 L 38,0 Z (76 x 141 px = 25.33 x 47.0 dp)
 *   - status_bar_height_portrait (sw423dp) = 47.0 dp
 */
object Device {
    val Width: Dp = DeviceSpec.WIDTH_DP.dp
    val Height: Dp = DeviceSpec.HEIGHT_DP.dp

    /** Verified macan display corner radius (135 px at 480 dpi). */
    val Corner: Dp = DeviceSpec.CORNER_DP.dp

    /** Verified macan camera cutout bounding box (76 x 141 px at 480 dpi). */
    val HoleWidth: Dp = DeviceSpec.HOLE_WIDTH_DP.dp
    val HoleHeight: Dp = DeviceSpec.HOLE_HEIGHT_DP.dp

    /** Compatibility aliases used by StatusLine and mockup Glass overlay. */
    val Hole: Dp = HoleWidth
    val HoleCentre: Dp = DeviceSpec.HOLE_CENTRE_DP.dp

    /** Nothing is drawn within this distance of the camera hole on either side. */
    val HoleClearance: Dp = DeviceSpec.HOLE_CLEARANCE_DP.dp

    /** Verified macan ultrasonic UDFPS location ([636, 2089, 98] px at 480 dpi). */
    val UdfpsCenterX: Dp = DeviceSpec.UDFPS_CENTER_X_DP.dp
    val UdfpsCenterY: Dp = DeviceSpec.UDFPS_CENTER_Y_DP.dp
    val UdfpsRadius: Dp = DeviceSpec.UDFPS_RADIUS_DP.dp
}

/**
 * Fixed width of every button: half the content width less half the 9dp gap
 * ((424 - 2 * 24 - 9) / 2 = 183.5dp). Buttons are never sized to their words.
 */
val ButtonWidth: Dp = GridSpec.BUTTON_WIDTH_DP.dp

/**
 * The fixed grid every RamsOS screen hangs from.
 */
object Grid {
    /** Left and right screen margins. */
    val Margin: Dp = GridSpec.MARGIN_DP.dp

    /** Text column measured from the margin: 44dp tile + 17dp gap = 61dp (85dp from screen edge). */
    val Text: Dp = GridSpec.TEXT_OFFSET_DP.dp

    /** Absolute x-position of the text column from the screen edge (24 + 61 = 85dp). */
    val TextColumn: Dp = GridSpec.TEXT_COLUMN_DP.dp

    /** App and place tile size. */
    val Tile: Dp = GridSpec.TILE_DP.dp

    /** Gap between a 44dp tile and its text. */
    val TileGap: Dp = GridSpec.TILE_GAP_DP.dp

    /** Header band, footer band, every button, and every single-line field. */
    val Band: Dp = GridSpec.BAND_DP.dp

    /** Top edge of the header band from the top of the screen (clears 47dp cutout by 12dp). */
    val Top: Dp = GridSpec.TOP_DP.dp

    /** Clearance below the footer band to the bottom edge of the screen. */
    val Bottom: Dp = GridSpec.BOTTOM_DP.dp

    /** Vertical start of page content below the header band. */
    val ContentTop: Dp = GridSpec.CONTENT_TOP_DP.dp

    /** Top edge of the footer band on a 933dp display (933 - 34 - 48 = 851dp). */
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
