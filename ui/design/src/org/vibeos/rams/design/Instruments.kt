/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Braun alarm-switch toggle: an outlined 56 x 32 dp track holds the 8 dp orange lamp in its left
 * cell; a 24 dp [Rams.DarkTone] thumb covers it when off and slides right in 200 ms ease-out to
 * reveal it when on. Centered inside a 56 x 48 dp touch target so it meets the 48 dp minimum target.
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeSwitch")
@Composable
fun Toggle(
    checked: Boolean,
    onChange: ((Boolean) -> Unit)?,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val view = LocalView.current
    val interactionModifier = if (onChange != null) {
        Modifier
            .semantics { contentDescription = description }
            .toggleable(
                value = checked,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Switch,
            ) { next ->
                view.performHapticFeedback(Haptics.tick)
                onChange(next)
            }
    } else {
        Modifier.semantics {
            contentDescription = description
            role = Role.Switch
            toggleableState = ToggleableState(checked)
        }
    }

    Box(
        modifier
            .defaultMinSize(minWidth = ToggleSpec.WIDTH_DP.dp, minHeight = ToggleSpec.TOUCH_HEIGHT_DP.dp)
            .then(interactionModifier),
        contentAlignment = Alignment.Center,
    ) {
        ToggleVisual(checked = checked, animated = (onChange != null))
    }
}

/**
 * Pure visual rendering of the 56 x 32 dp toggle track without an interactive semantics node,
 * used inside single-target [SwitchRow] where the whole 62 dp row owns [toggleable].
 */
@Composable
internal fun ToggleVisual(
    checked: Boolean,
    animated: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val t = if (animated) {
        val animatedT by animateFloatAsState(
            targetValue = if (checked) 1f else 0f,
            animationSpec = Motion.standard(),
            label = "toggle",
        )
        animatedT
    } else {
        if (checked) 1f else 0f
    }
    Canvas(modifier.size(ToggleSpec.WIDTH_DP.dp, ToggleSpec.TRACK_HEIGHT_DP.dp)) {
        drawToggle(t)
    }
}

/**
 * Draws the Braun toggle into the receiver [DrawScope] (expected size 56 x 32 dp):
 * [t] = 0f is off (thumb covering lamp), [t] = 1f is on (lamp uncovered in left cell).
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeSwitch")
fun DrawScope.drawToggle(t: Float) {
    val clamped = t.coerceIn(0f, 1f)
    val strokeW = 1.5.dp.toPx()
    val inset = ToggleSpec.INSET_DP.dp.toPx()
    val thumb = size.height - 2f * inset
    val corner = CornerRadius(thumb / 2f)
    drawRoundRect(
        color = Rams.Ink,
        topLeft = Offset(strokeW / 2f, strokeW / 2f),
        size = Size(size.width - strokeW, size.height - strokeW),
        cornerRadius = CornerRadius(size.height / 2f),
        style = Stroke(strokeW),
    )
    // VibeOS v5: orange accent dot centred in the free space when on; solid cream knob.
    if (clamped > 0.05f) {
        val lamp = Offset(inset + thumb / 2f, size.height / 2f)
        drawCircle(Rams.Orange, (Grid.Light / 2f).toPx(), lamp)
    }

    val x = inset + clamped * (size.width - 2f * inset - thumb)
    drawRoundRect(Rams.Ink, Offset(x, inset), Size(thumb, thumb), corner)
}

/**
 * A precision 0–100 instrument scale (after Braun audio receivers): fine ticks every 5, long ticks
 * every 10, figures 0 / 50 / 100, a 2 dp [Rams.Ink] fill, an orange needle, and a haptic detent
 * every time the needle crosses a ten. No redundant percentage readout beside it.
 */
@Deprecated("Replaced by com.vibeos.ui.components.LevelSlider / ScaleSlider")
@Composable
fun CalibratedSlider(
    label: String,
    value: Int,
    onValue: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val view = LocalView.current
    val current by rememberUpdatedState(value.coerceIn(0, ScaleSpec.DEFAULT_MAX))
    val set by rememberUpdatedState(onValue)

    Column(modifier.fillMaxWidth()) {
        Label(label, size = 17.sp)
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(ScaleSpec.TRACK_HEIGHT_DP.dp)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = current.toFloat(),
                        range = 0f..ScaleSpec.DEFAULT_MAX.toFloat(),
                        steps = ScaleSpec.DEFAULT_MAX - 1,
                    )
                    if (enabled) {
                        setProgress { target ->
                            set(target.roundToInt().coerceIn(0, ScaleSpec.DEFAULT_MAX))
                            true
                        }
                    }
                }
                .then(
                    if (enabled) {
                        Modifier.pointerInput(Unit) {
                            val pad = ScaleSpec.END_PAD_DP.dp.toPx()
                            awaitEachGesture {
                                var last = current
                                fun update(x: Float) {
                                    val next = ScaleSpec.valueForX(
                                        x = x,
                                        width = size.width.toFloat(),
                                        padPx = pad,
                                        length = ScaleSpec.DEFAULT_MAX,
                                    )
                                    if (next != last) {
                                        if (ScaleSpec.crossedMajorDetent(last, next, ScaleSpec.DEFAULT_MAJOR_STEP)) {
                                            view.performHapticFeedback(Haptics.tick)
                                        }
                                        last = next
                                        set(next)
                                    }
                                }
                                val down = awaitFirstDown()
                                update(down.position.x)
                                horizontalDrag(down.id) { change ->
                                    update(change.position.x)
                                    change.consume()
                                }
                            }
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            drawScale(current)
        }
    }
}

/**
 * Arbitrary-range calibrated instrument scale (e.g. Listen's playback `Position` in seconds,
 * with minor ticks every [minorStep], long ticks and labels every [majorStep], and a long end tick).
 */
@Deprecated("Replaced by com.vibeos.ui.components.ScaleSlider")
@Composable
fun CalibratedSlider(
    label: String,
    value: Int,
    length: Int,
    minorStep: Int,
    majorStep: Int,
    onValue: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    formatMajorTick: (Int) -> String = { (it / 60).toString() },
) {
    val view = LocalView.current
    val safeLength = length.coerceAtLeast(1)
    val current by rememberUpdatedState(value.coerceIn(0, safeLength))
    val set by rememberUpdatedState(onValue)

    Column(modifier.fillMaxWidth()) {
        Label(label, size = 17.sp)
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(ScaleSpec.TRACK_HEIGHT_DP.dp)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = current.toFloat(),
                        range = 0f..safeLength.toFloat(),
                    )
                    if (enabled && set != null) {
                        setProgress { target ->
                            set?.invoke(target.roundToInt().coerceIn(0, safeLength))
                            true
                        }
                    }
                }
                .then(
                    if (enabled && onValue != null) {
                        Modifier.pointerInput(safeLength, majorStep) {
                            val pad = ScaleSpec.END_PAD_DP.dp.toPx()
                            awaitEachGesture {
                                var last = current
                                fun update(x: Float) {
                                    val next = ScaleSpec.valueForX(
                                        x = x,
                                        width = size.width.toFloat(),
                                        padPx = pad,
                                        length = safeLength,
                                    )
                                    if (next != last) {
                                        if (ScaleSpec.crossedMajorDetent(last, next, majorStep)) {
                                            view.performHapticFeedback(Haptics.tick)
                                        }
                                        last = next
                                        set?.invoke(next)
                                    }
                                }
                                val down = awaitFirstDown()
                                update(down.position.x)
                                horizontalDrag(down.id) { change ->
                                    update(change.position.x)
                                    change.consume()
                                }
                            }
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            drawPositionScale(
                length = safeLength,
                at = current,
                minorStep = minorStep,
                majorStep = majorStep,
                formatMajorTick = formatMajorTick,
            )
        }
    }
}

/**
 * Convenience alias matching `mockup/Parts.kt`'s `Scale(label, value)` for both static mockups
 * and interactive 0–100 controls when [onValue] is supplied.
 */
@Deprecated("Replaced by com.vibeos.ui.components.LevelSlider / ScaleSlider")
@Composable
fun Scale(
    label: String,
    value: Int,
    onValue: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (onValue != null) {
        CalibratedSlider(label = label, value = value, onValue = onValue, modifier = modifier)
    } else {
        val clamped = value.coerceIn(0, ScaleSpec.DEFAULT_MAX)
        Column(modifier.fillMaxWidth()) {
            Label(label, size = 17.sp)
            Spacer(Modifier.height(6.dp))
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(ScaleSpec.TRACK_HEIGHT_DP.dp)
                    .semantics {
                        contentDescription = label
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = clamped.toFloat(),
                            range = 0f..ScaleSpec.DEFAULT_MAX.toFloat(),
                            steps = ScaleSpec.DEFAULT_MAX - 1,
                        )
                    },
            ) {
                drawScale(clamped)
            }
        }
    }
}

/**
 * Arbitrary-range overload of [Scale] for Listen's minute-tick playback position.
 */
@Deprecated("Replaced by com.vibeos.ui.components.ScaleSlider")
@Composable
fun Scale(
    label: String,
    value: Int,
    length: Int,
    minorStep: Int,
    majorStep: Int,
    onValue: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
    formatMajorTick: (Int) -> String = { (it / 60).toString() },
) = CalibratedSlider(
    label = label,
    value = value,
    length = length,
    minorStep = minorStep,
    majorStep = majorStep,
    onValue = onValue,
    modifier = modifier,
    formatMajorTick = formatMajorTick,
)

/** Draws a 0–100 calibrated scale with ticks every 5, long ticks every 10, and labels 0, 50, 100. */
@Deprecated("Replaced by com.vibeos.ui.components.LevelSlider / ScaleSlider")
fun DrawScope.drawScale(value: Int) {
    val clamped = value.coerceIn(0, ScaleSpec.DEFAULT_MAX)
    val pad = ScaleSpec.END_PAD_DP.dp.toPx()
    val w = (size.width - 2f * pad).coerceAtLeast(1f)
    val base = ScaleSpec.BASELINE_Y_DP.dp.toPx()
    drawLine(Rams.QuietInk, Offset(pad, base), Offset(pad + w, base), 1f)
    for (i in 0..ScaleSpec.DEFAULT_MAX step ScaleSpec.DEFAULT_MINOR_STEP) {
        val x = pad + w * i / ScaleSpec.DEFAULT_MAX.toFloat()
        val long = i % ScaleSpec.DEFAULT_MAJOR_STEP == 0
        val tick = (if (long) ScaleSpec.MAJOR_TICK_DP else ScaleSpec.MINOR_TICK_DP).dp.toPx()
        drawLine(Rams.QuietInk, Offset(x, base), Offset(x, base + tick), 1f)
    }
    for (i in intArrayOf(0, 50, 100)) {
        drawCenteredText(
            text = i.toString(),
            x = pad + w * i / ScaleSpec.DEFAULT_MAX.toFloat(),
            baseline = base + ScaleSpec.LABEL_OFFSET_DP.dp.toPx(),
            sizePx = 11.sp.toPx(),
            color = Rams.QuietInk,
        )
    }
    val vx = pad + w * clamped / ScaleSpec.DEFAULT_MAX.toFloat()
    val needleStroke = Grid.NeedleStroke.toPx()
    drawLine(Rams.Ink, Offset(pad, base), Offset(vx, base), needleStroke)
    drawLine(Rams.Orange, Offset(vx, 0f), Offset(vx, base + 14.dp.toPx()), needleStroke)
    drawRect(Rams.Orange, Offset(vx - 4.dp.toPx(), 0f), Size(8.dp.toPx(), 5.dp.toPx()))
}

/**
 * Draws an arbitrary-range calibrated scale (such as Listen's minute position scale):
 * minor ticks every [minorStep], long labelled ticks every [majorStep], and a closing long tick.
 */
@Deprecated("Replaced by com.vibeos.ui.components.ScaleSlider")
fun DrawScope.drawPositionScale(
    length: Int,
    at: Int,
    minorStep: Int,
    majorStep: Int,
    formatMajorTick: (Int) -> String = { (it / 60).toString() },
) {
    val safeLength = length.coerceAtLeast(1)
    val clamped = at.coerceIn(0, safeLength)
    val safeMinor = minorStep.coerceAtLeast(1)
    val safeMajor = majorStep.coerceAtLeast(1)
    val pad = ScaleSpec.END_PAD_DP.dp.toPx()
    val w = (size.width - 2f * pad).coerceAtLeast(1f)
    val base = ScaleSpec.BASELINE_Y_DP.dp.toPx()
    fun x(t: Int): Float = pad + w * t / safeLength.toFloat()

    drawLine(Rams.QuietInk, Offset(pad, base), Offset(pad + w, base), 1f)
    var t = 0
    while (t <= safeLength) {
        val long = t % safeMajor == 0
        val tick = (if (long) ScaleSpec.MAJOR_TICK_DP else ScaleSpec.MINOR_TICK_DP).dp.toPx()
        drawLine(Rams.QuietInk, Offset(x(t), base), Offset(x(t), base + tick), 1f)
        if (long) {
            drawCenteredText(
                text = formatMajorTick(t),
                x = x(t),
                baseline = base + ScaleSpec.LABEL_OFFSET_DP.dp.toPx(),
                sizePx = 11.sp.toPx(),
                color = Rams.QuietInk,
            )
        }
        t += safeMinor
    }
    drawLine(Rams.QuietInk, Offset(x(safeLength), base), Offset(x(safeLength), base + ScaleSpec.MAJOR_TICK_DP.dp.toPx()), 1f)

    val vx = x(clamped)
    val needleStroke = Grid.NeedleStroke.toPx()
    drawLine(Rams.Ink, Offset(pad, base), Offset(vx, base), needleStroke)
    drawLine(Rams.Orange, Offset(vx, 0f), Offset(vx, base + 14.dp.toPx()), needleStroke)
    drawRect(Rams.Orange, Offset(vx - 4.dp.toPx(), 0f), Size(8.dp.toPx(), 5.dp.toPx()))
}
