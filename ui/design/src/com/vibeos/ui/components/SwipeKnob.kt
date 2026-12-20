package com.vibeos.ui.components

import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Which way the knob travels to do its job. */
enum class SwipeDirection { Up, Down, Left, Right }

/** The release animation of every knob: 320 ms, cubic-bezier(0.2, 0.8, 0.2, 1). */
private val KnobSpec = tween<Float>(durationMillis = 320, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))

/** Share of the travel past which a release completes the swipe. */
private const val CompleteAt = 0.85f

/**
 * Standard AOSP slider/gesture haptics
 * (`frameworks/base/core/java/android/view/HapticFeedbackConstants.java:217,258`, mapped in
 * `frameworks/base/services/core/java/com/android/server/vibrator/HapticFeedbackVibrationProvider.java:231-239`):
 * [HapticFeedbackConstants.SEGMENT_FREQUENT_TICK] on each travel step, and
 * [HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE] when the knob reaches the activation end.
 * How those standard effects feel on a specific handset is the job of its vibrator HAL.
 */
private const val HapticStep = HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
private const val HapticEdge = HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE

/** Steps of travel that each give one [HapticStep] tick. */
private const val HapticSteps = 20

/**
 * Position of a [SwipeKnob], in dp along its forward direction (negative = backward).
 * Hoist it to reset the knob (e.g. "Ring again").
 */
@Stable
class SwipeKnobState {
    internal val offset = Animatable(0f)

    /** Current travel in dp: > 0 forward, < 0 backward. */
    val travel: Float get() = offset.value

    suspend fun reset() = offset.animateTo(0f, KnobSpec)
}

@Composable
fun rememberSwipeKnobState(): SwipeKnobState = remember { SwipeKnobState() }

/**
 * The cream knob: a disc lit from the middle (radial gradient FBF6EC → F4ECDB at 62% →
 * EEE4CF at the corner, like the CSS farthest-corner default).
 */
@Composable
fun KnobDisc(size: Dp, modifier: Modifier = Modifier) {
    val colors = VibeTheme.colors
    // CSS farthest-corner: half the diagonal of the knob's box.
    val radius = with(LocalDensity.current) { (size / 2).toPx() } * sqrt(2f)
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    0f to colors.knobHighlight,
                    0.62f to colors.content,
                    1f to colors.knobShade,
                    radius = radius,
                ),
            ),
    )
}

/**
 * A draggable [KnobDisc]. It moves [forwardTravel] in [direction] (and [backwardTravel] the
 * other way, for two-way controls). Released past 85% it stays at the end and calls
 * [onForward] / [onBackward]; otherwise it eases back to the start.
 */
@Composable
fun SwipeKnob(
    state: SwipeKnobState,
    direction: SwipeDirection,
    forwardTravel: Dp,
    contentDescription: String,
    modifier: Modifier = Modifier,
    backwardTravel: Dp = 0.dp,
    size: Dp = 80.dp,
    enabled: Boolean = true,
    forwardActionLabel: String = contentDescription,
    backwardActionLabel: String? = null,
    onForward: () -> Unit = {},
    onBackward: () -> Unit = {},
    forwardActionDelayMillis: Long? = null,
    keyboardEnabled: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val forward by rememberUpdatedState(onForward)
    val backward by rememberUpdatedState(onBackward)
    val max = forwardTravel.value
    val min = -backwardTravel.value
    val vertical = direction == SwipeDirection.Up || direction == SwipeDirection.Down
    // Screen-axis sign of "forward": up and left are negative on screen.
    val sign = if (direction == SwipeDirection.Up || direction == SwipeDirection.Left) -1f else 1f
    val pendingForward = remember { arrayOfNulls<Job>(1) }
    val context = LocalContext.current
    val view = LocalView.current
    // Rate-limit step ticks by the vibrator's PRIMITIVE_LOW_TICK duration, modeled on AOSP
    // SliderHapticFeedbackProvider (SliderHapticFeedbackProvider.kt:60-68, 115, 147;
    // Vibrator.java:827). Returns 0 when unsupported so every discrete step ticks cleanly.
    val stepMinIntervalMillis = remember(context) {
        val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        vibrator?.getPrimitiveDurations(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
            ?.firstOrNull()
            ?.toLong()
            ?.coerceAtLeast(0L)
            ?: 0L
    }
    // Haptic step the knob is in (negative = backward) and whether the end bump has played.
    val hapticStep = remember { intArrayOf(0) }
    val edgeFelt = remember { booleanArrayOf(false) }
    val lastTickAt = remember { longArrayOf(Long.MIN_VALUE) }

    fun stepOf(v: Float): Int = when {
        v > 0f && max > 0f -> floor(v / max * HapticSteps).toInt()
        v < 0f && min < 0f -> -floor(v / min * HapticSteps).toInt()
        else -> 0
    }

    fun feelEdge() {
        if (!edgeFelt[0]) {
            edgeFelt[0] = true
            view.performHapticFeedback(HapticEdge)
        }
    }

    fun startDrag() {
        hapticStep[0] = stepOf(state.offset.value)
        edgeFelt[0] = state.offset.value == max || state.offset.value == min
    }

    fun completeForward() {
        feelEdge()
        pendingForward[0]?.cancel()
        pendingForward[0] = scope.launch {
            if (forwardActionDelayMillis == null) {
                state.offset.animateTo(max, KnobSpec)
            } else {
                launch { state.offset.animateTo(max, KnobSpec) }
                delay(forwardActionDelayMillis)
            }
            forward()
        }
    }

    fun release() {
        scope.launch {
            val v = state.offset.value
            when {
                max > 0f && v >= max * CompleteAt -> completeForward()
                min < 0f && v <= min * CompleteAt -> { feelEdge(); state.offset.animateTo(min, KnobSpec); backward() }
                else -> state.offset.animateTo(0f, KnobSpec)
            }
        }
    }

    fun drag(deltaPx: Float, density: Float) {
        val target = (state.offset.value + sign * deltaPx / density).coerceIn(min, max)
        val step = stepOf(target)
        if (step != hapticStep[0]) {
            hapticStep[0] = step
            if ((target == max && max > 0f) || (target == min && min < 0f)) {
                feelEdge()
            } else {
                edgeFelt[0] = false
                val now = SystemClock.elapsedRealtime()
                if (lastTickAt[0] == Long.MIN_VALUE || now - lastTickAt[0] >= stepMinIntervalMillis) {
                    lastTickAt[0] = now
                    view.performHapticFeedback(HapticStep)
                }
            }
        }
        scope.launch { state.offset.snapTo(target) }
    }

    val actions = if (!enabled) emptyList() else buildList {
        if (max > 0f) add(CustomAccessibilityAction(forwardActionLabel) {
            completeForward()
            true
        })
        if (min < 0f && backwardActionLabel != null) add(CustomAccessibilityAction(backwardActionLabel) {
            feelEdge()
            scope.launch { state.offset.animateTo(min, KnobSpec); backward() }; true
        })
    }

    val keyboard = if (enabled && keyboardEnabled) {
        val (forwardKey, resetKey) = when (direction) {
            SwipeDirection.Up -> Key.DirectionUp to Key.DirectionDown
            SwipeDirection.Down -> Key.DirectionDown to Key.DirectionUp
            SwipeDirection.Left -> Key.DirectionLeft to Key.DirectionRight
            SwipeDirection.Right -> Key.DirectionRight to Key.DirectionLeft
        }
        Modifier.onKeyEvent { event ->
            when (event.key) {
                forwardKey, Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                    if (event.type == KeyEventType.KeyDown) completeForward()
                    true
                }
                resetKey, Key.Escape -> {
                    if (event.type == KeyEventType.KeyDown) scope.launch { state.reset() }
                    true
                }
                else -> false
            }
        }.focusable()
    } else Modifier

    KnobDisc(
        size = size,
        modifier = modifier
            .offset {
                val px = (sign * state.offset.value * density).roundToInt()
                if (vertical) IntOffset(0, px) else IntOffset(px, 0)
            }
            .semantics {
                this.contentDescription = contentDescription
                customActions = actions
            }
            .then(keyboard)
            .then(
                if (!enabled) Modifier
                else if (vertical) Modifier.pointerInput(direction, max, min) {
                    detectVerticalDragGestures(onDragStart = { startDrag() }, onDragEnd = { release() }, onDragCancel = { release() }) { change, dy ->
                        change.consume(); drag(dy, density)
                    }
                } else Modifier.pointerInput(direction, max, min) {
                    detectHorizontalDragGestures(onDragStart = { startDrag() }, onDragEnd = { release() }, onDragCancel = { release() }) { change, dx ->
                        change.consume(); drag(dx, density)
                    }
                },
            ),
    )
}

/** Outline + inset shared by the grooves: 1.5 border, 4.5 padding → knob sits 6 in. */
private val GrooveInset = 6.dp

/**
 * One-way groove: the knob starts at one end, the [goalIcon] waits at the other.
 * [length] is the long side; the short side is knob + 12. Travel = length − 12 − knob.
 */
@Composable
fun SwipeTrack(
    direction: SwipeDirection,
    length: Dp,
    goalIcon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    knobSize: Dp = 80.dp,
    goalIconSize: Dp = 28.dp,
    state: SwipeKnobState = rememberSwipeKnobState(),
    onComplete: () -> Unit = {},
    completionDelayMillis: Long? = null,
    keyboardEnabled: Boolean = false,
) {
    val thickness = knobSize + GrooveInset * 2
    val vertical = direction == SwipeDirection.Up || direction == SwipeDirection.Down
    val shape = RoundedCornerShape(thickness / 2)
    val (goalAlign, knobAlign) = when (direction) {
        SwipeDirection.Up -> Alignment.TopCenter to Alignment.BottomCenter
        SwipeDirection.Down -> Alignment.BottomCenter to Alignment.TopCenter
        SwipeDirection.Left -> Alignment.CenterStart to Alignment.CenterEnd
        SwipeDirection.Right -> Alignment.CenterEnd to Alignment.CenterStart
    }
    Box(
        modifier
            .size(if (vertical) thickness else length, if (vertical) length else thickness)
            .vibeOutline(shape)
            .padding(GrooveInset),
    ) {
        GrooveIcon(goalIcon, knobSize, goalIconSize, goalAlign)
        SwipeKnob(
            state = state,
            direction = direction,
            forwardTravel = length - GrooveInset * 2 - knobSize,
            contentDescription = contentDescription,
            size = knobSize,
            onForward = onComplete,
            forwardActionDelayMillis = completionDelayMillis,
            keyboardEnabled = keyboardEnabled,
            modifier = Modifier.align(knobAlign),
        )
    }
}

/**
 * Two-way groove: the knob rests in the middle; one swipe does [forwardIcon]'s job, the other
 * [backwardIcon]'s (answer / decline, stop / snooze).
 */
@Composable
fun TwoWaySwipeTrack(
    direction: SwipeDirection,
    length: Dp,
    forwardIcon: ImageVector,
    backwardIcon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    knobSize: Dp = 80.dp,
    iconSize: Dp = 26.dp,
    forwardActionLabel: String = contentDescription,
    backwardActionLabel: String? = null,
    enabled: Boolean = true,
    state: SwipeKnobState = rememberSwipeKnobState(),
    onForward: () -> Unit = {},
    onBackward: () -> Unit = {},
) {
    val thickness = knobSize + GrooveInset * 2
    val vertical = direction == SwipeDirection.Up || direction == SwipeDirection.Down
    val shape = RoundedCornerShape(thickness / 2)
    val (forwardAlign, backwardAlign) = when (direction) {
        SwipeDirection.Up -> Alignment.TopCenter to Alignment.BottomCenter
        SwipeDirection.Down -> Alignment.BottomCenter to Alignment.TopCenter
        SwipeDirection.Left -> Alignment.CenterStart to Alignment.CenterEnd
        SwipeDirection.Right -> Alignment.CenterEnd to Alignment.CenterStart
    }
    val travel = (length - GrooveInset * 2 - knobSize) / 2
    Box(
        modifier
            .size(if (vertical) thickness else length, if (vertical) length else thickness)
            .vibeOutline(shape)
            .padding(GrooveInset),
    ) {
        GrooveIcon(forwardIcon, knobSize, iconSize, forwardAlign)
        GrooveIcon(backwardIcon, knobSize, iconSize, backwardAlign)
        SwipeKnob(
            state = state,
            direction = direction,
            forwardTravel = travel,
            backwardTravel = travel,
            contentDescription = contentDescription,
            size = knobSize,
            enabled = enabled,
            forwardActionLabel = forwardActionLabel,
            backwardActionLabel = backwardActionLabel,
            onForward = onForward,
            onBackward = onBackward,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

@Composable
private fun BoxScope.GrooveIcon(icon: ImageVector, slot: Dp, iconSize: Dp, alignment: Alignment) {
    Box(Modifier.align(alignment).size(slot), contentAlignment = Alignment.Center) {
        VibeIcon(icon, iconSize)
    }
}
