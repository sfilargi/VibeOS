/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.vibeos.ui.theme.Inter

private fun mapToInterWeight(weight: FontWeight): FontWeight =
    if (weight.weight <= 250) FontWeight.ExtraLight else FontWeight.Light

/**
 * Legacy typography table re-pointed to VibeOS v5 Inter and cream ink.
 */
@Deprecated("Replaced by com.vibeos.ui.theme.VibeTheme.type and vibeTextStyle")
object RamsType {
    val Clock: TextStyle = fromSpec(TypeStyleSpec.Clock)
    val ThingName: TextStyle = fromSpec(TypeStyleSpec.ThingName)
    val PadDigit: TextStyle = fromSpec(TypeStyleSpec.PadDigit)
    val Title: TextStyle = fromSpec(TypeStyleSpec.Title)
    val AppName: TextStyle = fromSpec(TypeStyleSpec.AppName)
    val Body: TextStyle = fromSpec(TypeStyleSpec.Body)
    val RowTitleStrong: TextStyle = fromSpec(TypeStyleSpec.RowTitleStrong)
    val Button: TextStyle = fromSpec(TypeStyleSpec.Button)
    val Secondary: TextStyle = fromSpec(TypeStyleSpec.Secondary)
    val KeyCommand: TextStyle = fromSpec(TypeStyleSpec.KeyCommand)
    val StatusTime: TextStyle = fromSpec(TypeStyleSpec.StatusTime)
    val Status: TextStyle = fromSpec(TypeStyleSpec.Status)
    val State: TextStyle = fromSpec(TypeStyleSpec.State)
    val Section: TextStyle = fromSpec(TypeStyleSpec.Section)
    val ScaleFigure: TextStyle = fromSpec(TypeStyleSpec.ScaleFigure)

    fun fromSpec(spec: TypeStyleSpec): TextStyle = TextStyle(
        color = if (spec.quietByDefault) Rams.QuietInk else Rams.Ink,
        fontFamily = Inter,
        fontSize = spec.sizeSp.sp,
        fontWeight = mapToInterWeight(FontWeight(spec.weight)),
        fontFeatureSettings = if (spec.tabular) "tnum" else null,
    )
}

/**
 * Legacy text composable re-pointed to Inter and VibeOS v5 cream ink.
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeText / VibeTextLine")
@Composable
fun Label(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = TypeStyleSpec.Button.sizeSp.sp,
    color: Color = Rams.Ink,
    weight: FontWeight = FontWeight.Normal,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    tabular: Boolean = false,
    ellipsis: Boolean = false,
    shadow: Shadow? = null,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontFamily = Inter,
            fontSize = size,
            fontWeight = mapToInterWeight(weight),
            textAlign = align,
            fontFeatureSettings = if (tabular) "tnum" else null,
            shadow = shadow,
        ),
        maxLines = maxLines,
        overflow = if (ellipsis) TextOverflow.Ellipsis else TextOverflow.Clip,
    )
}

/**
 * Named-style overload of [Label] for callers using [RamsType] tokens directly.
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeText / VibeTextLine")
@Composable
fun Label(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    align: TextAlign = TextAlign.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    tabular: Boolean? = null,
    ellipsis: Boolean = false,
) {
    val resolved = style.copy(
        fontFamily = Inter,
        color = if (color != Color.Unspecified) color else style.color,
        textAlign = if (align != TextAlign.Unspecified) align else style.textAlign,
        fontFeatureSettings = when (tabular) {
            true -> "tnum"
            false -> null
            null -> style.fontFeatureSettings
        },
    )
    BasicText(
        text = text,
        modifier = modifier,
        style = resolved,
        maxLines = maxLines,
        overflow = if (ellipsis) TextOverflow.Ellipsis else TextOverflow.Clip,
    )
}

private val canvasTextPaint = ThreadLocal.withInitial {
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        fontFeatureSettings = "tnum"
    }
}
private val canvasRegularTypeface: Typeface by lazy {
    Typeface.create("sans-serif", Typeface.NORMAL)
}
private val canvasMediumTypeface: Typeface by lazy {
    Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

/**
 * Text drawn inside canvases (scales, the Calendar glyph date, monograms, maps),
 * in the same single neutral grotesque typeface with tabular numerals.
 */
fun DrawScope.drawCenteredText(
    text: String,
    x: Float,
    baseline: Float,
    sizePx: Float,
    color: Color,
    mediumWeight: Boolean = false,
) {
    val paint = canvasTextPaint.get()!!
    drawIntoCanvas { canvas ->
        paint.textSize = sizePx
        paint.color = color.toArgb()
        paint.typeface = if (mediumWeight) canvasMediumTypeface else canvasRegularTypeface
        canvas.nativeCanvas.drawText(text, x, baseline, paint)
    }
}
