/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import java.time.LocalDate

/**
 * All 20 monoline RamsOS system glyphs (plus [Machine] for the signal mark from CategoryStudy).
 * Drawn on a 64-unit grid with 2.5-unit strokes, round caps and joins.
 */
@Deprecated("Replaced by com.vibeos.ui.icons.VibeIcons")
enum class Glyph {
    Phone,
    Messages,
    People,
    Mail,
    Camera,
    Photos,
    Listen,
    Calendar,
    Notes,
    Clock,
    Calculator,
    Maps,
    Browser,
    Files,
    Settings,
    AppStore,
    Watch,
    Read,
    Torch,
    Monogram,
    Machine,
}

/**
 * An app tile on the 64-unit grid: a flat [Rams.Paper] surface, a 1px hairline boundary,
 * a 14.5-unit corner (10dp at the launcher's 44dp), and a 2.5-unit monoline glyph.
 * No shadow. Under the finger it inverts at once (0ms) and returns in 120ms.
 * Every app, system or third-party, is drawn in the same monochrome.
 */
@Deprecated("Replaced by com.vibeos.ui.components.IconBadge / VibeIcon")
@Composable
fun AppTile(
    glyph: Glyph,
    modifier: Modifier = Modifier,
    monogram: Char = ' ',
    size: Dp = Grid.Tile,
    pressed: Boolean = false,
    day: Int? = null,
) {
    val spec: AnimationSpec<Float> = if (pressed) Motion.press() else Motion.release()
    val press by animateFloatAsState(if (pressed) 1f else 0f, spec, label = "tilePress")
    val resolvedDay = day ?: remember { LocalDate.now().dayOfMonth }
    Canvas(modifier.size(size)) {
        drawTile(glyph = glyph, press = press, monogram = monogram, day = resolvedDay)
    }
}

/**
 * Draws a monochrome app tile into the receiver [DrawScope] (64-unit coordinate grid).
 */
@Deprecated("Replaced by com.vibeos.ui.components.IconBadge / VibeIcon")
fun DrawScope.drawTile(
    glyph: Glyph,
    press: Float = 0f,
    monogram: Char = ' ',
    day: Int = 13,
) {
    val s = size.width / GridSpec.TILE_GRID_UNITS
    val bg = lerp(Rams.Paper, Rams.Ink, press)
    val fg = lerp(Rams.Ink, Rams.Paper, press)
    val hair = 1f / s
    withTransform({ scale(s, s, Offset.Zero) }) {
        drawRoundRect(
            color = bg,
            topLeft = Offset.Zero,
            size = Size(GridSpec.TILE_GRID_UNITS, GridSpec.TILE_GRID_UNITS),
            cornerRadius = CornerRadius(GridSpec.TILE_CORNER_UNITS),
        )
        drawRoundRect(
            color = lerp(Rams.QuietInk, Rams.Ink, press),
            topLeft = Offset(hair / 2f, hair / 2f),
            size = Size(GridSpec.TILE_GRID_UNITS - hair, GridSpec.TILE_GRID_UNITS - hair),
            cornerRadius = CornerRadius(GridSpec.TILE_CORNER_UNITS),
            style = Stroke(hair),
        )
        drawGlyph(glyph = glyph, fg = fg, bg = bg, monogram = monogram, day = day)
    }
}

/**
 * A place-tinted tile for Home and All apps shelves only: the whole tile wears [place]'s colour,
 * carrying an optional [glyph] in [place.mark].
 *
 * Per DECISION-2 Option A default, when [place] is [Place.Machine] and [glyph] is null,
 * [showSignal] defaults to true and draws the Machine signal mark (dot + two upward arcs);
 * pass `showSignal = false` for the plain anthracite tile.
 */
@Deprecated("Replaced by com.vibeos.ui.components.IconBadge / VibeIcon")
@Composable
fun PlaceTile(
    place: Place,
    modifier: Modifier = Modifier,
    glyph: Glyph? = null,
    monogram: Char = ' ',
    size: Dp = Grid.Tile,
    pressed: Boolean = false,
    showSignal: Boolean = (place == Place.Machine && glyph == null),
    day: Int? = null,
) {
    val spec: AnimationSpec<Float> = if (pressed) Motion.press() else Motion.release()
    val press by animateFloatAsState(if (pressed) 1f else 0f, spec, label = "placeTilePress")
    val resolvedDay = day ?: remember { LocalDate.now().dayOfMonth }
    Canvas(modifier.size(size)) {
        drawPlaceTile(
            place = place,
            glyph = glyph,
            press = press,
            monogram = monogram,
            showSignal = showSignal,
            day = resolvedDay,
        )
    }
}

/**
 * Draws a place-tinted tile into the receiver [DrawScope] (64-unit coordinate grid).
 */
@Deprecated("Replaced by com.vibeos.ui.components.IconBadge / VibeIcon")
fun DrawScope.drawPlaceTile(
    place: Place,
    glyph: Glyph? = null,
    press: Float = 0f,
    monogram: Char = ' ',
    showSignal: Boolean = (place == Place.Machine && glyph == null),
    day: Int = 13,
) {
    val s = size.width / GridSpec.TILE_GRID_UNITS
    val bg = lerp(Rams.Paper, Rams.Ink, press)
    val fg = lerp(Rams.Ink, Rams.Paper, press)
    val hair = 1.5f / s
    withTransform({ scale(s, s, Offset.Zero) }) {
        drawRoundRect(
            color = bg,
            topLeft = Offset.Zero,
            size = Size(GridSpec.TILE_GRID_UNITS, GridSpec.TILE_GRID_UNITS),
            cornerRadius = CornerRadius(GridSpec.TILE_CORNER_UNITS),
        )
        drawRoundRect(
            color = Rams.Ink,
            topLeft = Offset(hair / 2f, hair / 2f),
            size = Size(GridSpec.TILE_GRID_UNITS - hair, GridSpec.TILE_GRID_UNITS - hair),
            cornerRadius = CornerRadius(GridSpec.TILE_CORNER_UNITS),
            style = Stroke(hair),
        )
        if (glyph != null) {
            drawGlyph(glyph = glyph, fg = fg, bg = bg, monogram = monogram, day = day)
        } else if (showSignal) {
            drawMachineSignal(fg)
        }
    }
}

/**
 * The Machine's mark from CategoryStudy: a sending point with two upward arcs on the 64-unit grid.
 */
fun DrawScope.drawMachineSignal(color: Color) {
    drawCircle(color, 3.5f, Offset(32f, 42f))
    val stroke = Stroke(GridSpec.GLYPH_STROKE_UNITS, cap = StrokeCap.Round)
    for (r in floatArrayOf(10f, 18f)) {
        drawArc(
            color = color,
            startAngle = 225f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(32f - r, 42f - r),
            size = Size(2f * r, 2f * r),
            style = stroke,
        )
    }
}

private fun parsePath(d: String): Path = PathParser().parsePathString(d).toPath()

private object GlyphPaths {
    val phone = parsePath(
        "M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57" +
            ".55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 " +
            "0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z",
    )
    val bubble = parsePath("M14 16 H50 A4 4 0 0 1 54 20 V40 A4 4 0 0 1 50 44 H28 L19 51 V44 H14 A4 4 0 0 1 10 40 V20 A4 4 0 0 1 14 16 Z")
    val envelope = parsePath("M13 18 H51 A3 3 0 0 1 54 21 V43 A3 3 0 0 1 51 46 H13 A3 3 0 0 1 10 43 V21 A3 3 0 0 1 13 18 Z")
    val flap = parsePath("M11 20 L32 35 L53 20")
    val camera = parsePath("M12 22 H22 L26 16 H38 L42 22 H52 A3 3 0 0 1 55 25 V45 A3 3 0 0 1 52 48 H12 A3 3 0 0 1 9 45 V25 A3 3 0 0 1 12 22 Z")
    val frame = parsePath("M13 14 H51 A3 3 0 0 1 54 17 V47 A3 3 0 0 1 51 50 H13 A3 3 0 0 1 10 47 V17 A3 3 0 0 1 13 14 Z")
    val mountains = parsePath("M11 44 L24 31 L33 40 L40 33 L53 46")
    val noteFlag = parsePath("M38 15 C40 21 46 22 47 29")
    val calendar = parsePath("M15 16 H49 A3 3 0 0 1 52 19 V49 A3 3 0 0 1 49 52 H15 A3 3 0 0 1 12 49 V19 A3 3 0 0 1 15 16 Z")
    val page = parsePath("M17 12 H47 A3 3 0 0 1 50 15 V49 A3 3 0 0 1 47 52 H17 A3 3 0 0 1 14 49 V15 A3 3 0 0 1 17 12 Z")
    val calculator = parsePath("M20 10 H44 A4 4 0 0 1 48 14 V50 A4 4 0 0 1 44 54 H20 A4 4 0 0 1 16 50 V14 A4 4 0 0 1 20 10 Z")
    val map = parsePath("M10 18 L24 13 L40 19 L54 14 V46 L40 51 L24 45 L10 50 Z")
    val folder = parsePath("M10 20 A3 3 0 0 1 13 17 H25 L29 21 H51 A3 3 0 0 1 54 24 V45 A3 3 0 0 1 51 48 H13 A3 3 0 0 1 10 45 Z")
    val shoulders = parsePath("M15 51 C15 41.5 22.5 36.5 32 36.5 C41.5 36.5 49 41.5 49 51")
    val tray = parsePath("M12 37 V47 A3 3 0 0 0 15 50 H49 A3 3 0 0 0 52 47 V37")
    val screen = parsePath("M13 14 H51 A3 3 0 0 1 54 17 V41 A3 3 0 0 1 51 44 H13 A3 3 0 0 1 10 41 V17 A3 3 0 0 1 13 14 Z")
    val play = parsePath("M28 22 L40 29 L28 36 Z")
    val book = parsePath(
        "M32 19 C26 15 18 15 10 17 V47 C18 45 26 45 32 49 C38 45 46 45 54 47 V17 C46 15 38 15 32 19 Z",
    )
    val torchHead = parsePath("M20 11 H44 L39 25 H25 Z")
    val torchBody = parsePath("M25 25 H39 V50 A3 3 0 0 1 36 53 H28 A3 3 0 0 1 25 50 Z")
}

/**
 * Monoline glyphs, 2.5 units, round caps and joins, on the 64-unit grid.
 * [bg] fills knobs that sit on lines (Settings sliders).
 */
fun DrawScope.drawGlyph(
    glyph: Glyph,
    fg: Color,
    bg: Color,
    monogram: Char = ' ',
    day: Int = 13,
) {
    val line = Stroke(GridSpec.GLYPH_STROKE_UNITS, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val c = Offset(32f, 32f)
    fun seg(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(fg, Offset(x1, y1), Offset(x2, y2), GridSpec.GLYPH_STROKE_UNITS, StrokeCap.Round)

    when (glyph) {
        Glyph.Phone -> withTransform({ translate(8f, 8f); scale(2f, 2f, Offset.Zero) }) {
            drawPath(GlyphPaths.phone, fg, style = Stroke(1.25f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Glyph.Messages -> {
            drawPath(GlyphPaths.bubble, fg, style = line)
            seg(18f, 26f, 46f, 26f)
            seg(18f, 34f, 38f, 34f)
        }
        Glyph.Mail -> {
            drawPath(GlyphPaths.envelope, fg, style = line)
            drawPath(GlyphPaths.flap, fg, style = line)
        }
        Glyph.Camera -> {
            drawPath(GlyphPaths.camera, fg, style = line)
            drawCircle(fg, 8f, Offset(32f, 35f), style = line)
            drawCircle(fg, 1.8f, Offset(47f, 28f))
        }
        Glyph.People -> {
            drawCircle(fg, 8.5f, Offset(32f, 23f), style = line)
            drawPath(GlyphPaths.shoulders, fg, style = line)
        }
        Glyph.Photos -> {
            drawPath(GlyphPaths.frame, fg, style = line)
            drawPath(GlyphPaths.mountains, fg, style = line)
            drawCircle(fg, 3.5f, Offset(42f, 24f), style = line)
        }
        Glyph.Listen -> {
            seg(38f, 15f, 38f, 42f)
            drawCircle(fg, 5.5f, Offset(32.5f, 42f), style = line)
            drawPath(GlyphPaths.noteFlag, fg, style = line)
        }
        Glyph.Calendar -> {
            drawPath(GlyphPaths.calendar, fg, style = line)
            seg(12f, 25f, 52f, 25f)
            seg(22f, 11f, 22f, 19f)
            seg(42f, 11f, 42f, 19f)
            drawCenteredText(day.toString(), 32f, 44.5f, 15f, fg, mediumWeight = true)
        }
        Glyph.Notes -> {
            drawPath(GlyphPaths.page, fg, style = line)
            seg(21f, 23f, 43f, 23f)
            seg(21f, 31f, 43f, 31f)
            seg(21f, 39f, 35f, 39f)
        }
        Glyph.Clock -> {
            drawCircle(fg, 20f, c, style = line)
            seg(32f, 32f, 25f, 28f)
            seg(32f, 32f, 43f, 25.5f)
            drawCircle(fg, 2f, c)
        }
        Glyph.Calculator -> {
            drawPath(GlyphPaths.calculator, fg, style = line)
            seg(22f, 20f, 42f, 20f)
            for (row in 0..2) {
                for (col in 0..2) {
                    drawCircle(fg, 2.2f, Offset(24f + col * 8f, 32f + row * 8f))
                }
            }
        }
        Glyph.Maps -> {
            drawPath(GlyphPaths.map, fg, style = line)
            seg(24f, 13f, 24f, 45f)
            seg(40f, 19f, 40f, 51f)
        }
        Glyph.Browser -> {
            drawCircle(fg, 20f, c, style = line)
            drawOval(fg, Offset(24f, 12f), Size(16f, 40f), style = line)
            seg(12f, 32f, 52f, 32f)
        }
        Glyph.Files -> {
            drawPath(GlyphPaths.folder, fg, style = line)
            seg(10f, 27f, 54f, 27f)
        }
        Glyph.Settings -> {
            // Sliders, not a gear: settings adjust things.
            for ((y, x) in listOf(20f to 24f, 32f to 40f, 44f to 29f)) {
                seg(12f, y, 52f, y)
                drawCircle(bg, 4.5f, Offset(x, y))
                drawCircle(fg, 4.5f, Offset(x, y), style = line)
            }
        }
        Glyph.AppStore -> {
            // Software arriving on the phone: an arrow into a tray.
            seg(32f, 12f, 32f, 38f)
            seg(23f, 29f, 32f, 38f)
            seg(41f, 29f, 32f, 38f)
            drawPath(GlyphPaths.tray, fg, style = line)
        }
        Glyph.Watch -> {
            drawPath(GlyphPaths.screen, fg, style = line)
            drawPath(GlyphPaths.play, fg, style = line)
            seg(24f, 51f, 40f, 51f)
        }
        Glyph.Read -> {
            drawPath(GlyphPaths.book, fg, style = line)
            seg(32f, 19f, 32f, 49f)
        }
        Glyph.Torch -> {
            drawPath(GlyphPaths.torchHead, fg, style = line)
            drawPath(GlyphPaths.torchBody, fg, style = line)
            drawCircle(fg, 2.2f, Offset(32f, 34f))
        }
        Glyph.Monogram -> drawCenteredText(monogram.uppercase(), 32f, 41f, 26f, fg)
        Glyph.Machine -> drawMachineSignal(fg)
    }
}
