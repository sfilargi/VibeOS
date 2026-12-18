package com.vibeos.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import kotlin.math.roundToInt

/**
 * The ruler slider (volume, brightness, playback position): 60 tall. 21 printed ticks
 * (long every 4th, medium every 2nd), six numbers over them, a quiet fill up to the value and
 * the orange needle (2 x 34 stem + 16 x 5 foot). Drag or tap anywhere to set the value.
 * The scale runs from 12 to width − 12.
 */
@Composable
fun ScaleSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    labels: List<String>,
    contentDescription: String,
    valueText: String,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..100f,
    step: Float = 1f,
    labelWidth: Dp = 28.dp,
    labelStyle: TextStyle = VibeTheme.type.scale,
    tickIntervals: Int = 20,
    scaleWidth: Dp? = null,
    roundTickPositions: Boolean = true,
    keyboardEnabled: Boolean = false,
) {
    val colors = VibeTheme.colors
    val currentOnChange by rememberUpdatedState(onValueChange)
    fun stepped(raw: Float): Float =
        ((raw / step).roundToInt() * step).coerceIn(valueRange.start, valueRange.endInclusive)

    val keyboard = if (keyboardEnabled) {
        Modifier.onKeyEvent { event ->
            val target = when (event.key) {
                Key.DirectionLeft, Key.DirectionDown -> value - step
                Key.DirectionRight, Key.DirectionUp -> value + step
                Key.MoveHome -> valueRange.start
                Key.MoveEnd -> valueRange.endInclusive
                else -> return@onKeyEvent false
            }
            if (event.type == KeyEventType.KeyDown) currentOnChange(stepped(target))
            true
        }.focusable()
    } else Modifier
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(60.dp)
            .semantics {
                this.contentDescription = contentDescription
                stateDescription = valueText
                progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange, steps = 0)
                setProgress { target ->
                    val clamped = target.coerceIn(valueRange.start, valueRange.endInclusive)
                    currentOnChange(if (keyboardEnabled) stepped(clamped) else clamped)
                    true
                }
            }
            .then(keyboard),
    ) {
        val start = 12.dp
        val scale = scaleWidth ?: (maxWidth - 24.dp)
        val span = valueRange.endInclusive - valueRange.start
        fun xFor(v: Float): Dp = start + scale * ((v - valueRange.start) / span)
        fun valueAt(px: Float, density: Float): Float {
            val raw = valueRange.start + ((px / density) - start.value) / scale.value * span
            return stepped(raw)
        }
        val x = xFor(value.coerceIn(valueRange.start, valueRange.endInclusive))

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(valueRange, step, scale) {
                    detectTapGestures { currentOnChange(valueAt(it.x, density)) }
                }
                .pointerInput(valueRange, step, scale) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        currentOnChange(valueAt(change.position.x, density))
                    }
                },
        ) {
            // Fill: from 11 to the needle, 30..58.
            val fillW = (x - 11.dp).toPx().coerceAtLeast(0f)
            drawRoundRect(
                color = colors.content.copy(alpha = VibeAlpha.Tint),
                topLeft = Offset(11.dp.toPx(), 30.dp.toPx()),
                size = Size(fillW, 28.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
            // Ticks, bottom-aligned on y = 56.
            for (i in 0..tickIntervals) {
                val h = when {
                    i % 4 == 0 -> 22.dp
                    i % 2 == 0 -> 14.dp
                    else -> 8.dp
                }
                val position = (start + scale * (i / tickIntervals.toFloat())).toPx()
                val tx = if (roundTickPositions) (position * 2).roundToInt() / 2f else position
                drawRect(
                    color = colors.content,
                    topLeft = Offset(tx, (56.dp - h).toPx()),
                    size = Size(1.dp.toPx(), h.toPx()),
                )
            }
            // Needle: stem 2 x 34 from 24, foot 16 x 5 at 56.
            drawRoundRect(
                color = colors.accent,
                topLeft = Offset((x - 1.dp).toPx(), 24.dp.toPx()),
                size = Size(2.dp.toPx(), 34.dp.toPx()),
                cornerRadius = CornerRadius(1.dp.toPx()),
            )
            drawRoundRect(
                color = colors.accent,
                topLeft = Offset((x - 8.dp).toPx(), 56.dp.toPx()),
                size = Size(16.dp.toPx(), 5.dp.toPx()),
                cornerRadius = CornerRadius(2.5.dp.toPx()),
            )
        }
        // Numbers over the long ticks, 4 from the top.
        val last = (labels.size - 1).coerceAtLeast(1)
        labels.forEachIndexed { i, label ->
            Box(
                Modifier
                    .offset(x = start + scale * (i / last.toFloat()) - labelWidth / 2, y = 4.dp)
                    .width(labelWidth),
            ) {
                VibeText(
                    text = label,
                    style = labelStyle,
                    alpha = VibeAlpha.Soft,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 1,
                )
            }
        }
    }
}

/** 0–100 percentage level with the standard 0, 20 … 100 scale (settings volumes, brightness). */
@Composable
fun LevelSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    ScaleSlider(
        value = value.toFloat(),
        onValueChange = { onValueChange(it.roundToInt()) },
        labels = listOf("0", "20", "40", "60", "80", "100"),
        contentDescription = contentDescription,
        valueText = "$value%",
        modifier = modifier,
    )
}
