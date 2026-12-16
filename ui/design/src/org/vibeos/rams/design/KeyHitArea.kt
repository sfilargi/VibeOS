/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shared nearest-key touch-routing scope for gap-free key grids ([Keypad], `RamsKeyboard`,
 * `NumericKeyboard`).
 *
 * A single pointer handler on [KeyHitArea] routes every pointer-down to the registered key whose
 * laid-out rectangle is nearest to the touch point (distance 0 inside a key; ties to the nearer
 * centre). Each pointer is tracked independently so multi-touch rollover works cleanly, sliding off
 * a key still fires the key it went down on unless the gesture is cancelled, and keys with
 * `repeat = true` auto-repeat after [DEFAULT_REPEAT_INITIAL_MS] every [DEFAULT_REPEAT_INTERVAL_MS].
 */
val LocalKeyHitArea = compositionLocalOf<KeyHitAreaState?> { null }

internal class KeyHitEntry(
    val press: Animatable<Float, AnimationVector1D>,
    var enabled: Boolean,
    var repeat: Boolean,
    var repeatInitialDelayMs: Long,
    var repeatIntervalMs: Long,
    var haptic: Int?,
    var onTap: () -> Unit,
) {
    var coordinates: LayoutCoordinates? = null
    var activePressCount: Int = 0
}

class KeyHitAreaState internal constructor() {
    internal var containerCoordinates: LayoutCoordinates? = null
    internal val entries = ArrayList<KeyHitEntry>()
    internal val activePointers = HashMap<PointerId, ActiveKeyPress>()

    internal class ActiveKeyPress(
        val entry: KeyHitEntry,
        var repeatJob: Job? = null,
        var repeatFired: Boolean = false,
    )

    internal fun register(entry: KeyHitEntry) {
        entries.add(entry)
    }

    internal fun unregister(entry: KeyHitEntry) {
        entries.remove(entry)
        val iterator = activePointers.entries.iterator()
        while (iterator.hasNext()) {
            val active = iterator.next().value
            if (active.entry === entry) {
                active.repeatJob?.cancel()
                active.repeatJob = null
                iterator.remove()
            }
        }
        entry.activePressCount = 0
    }

    internal fun findNearest(position: Offset): KeyHitEntry? {
        val container = containerCoordinates ?: return null
        if (!container.isAttached) return null
        val snapshotEntries = ArrayList<KeyHitEntry>(entries.size)
        val rects = ArrayList<KeyBoundsRect>(entries.size)
        for (i in entries.indices) {
            val entry = entries[i]
            val child = entry.coordinates ?: continue
            if (!child.isAttached) continue
            val box = container.localBoundingBoxOf(child, clipBounds = false)
            if (box.isEmpty) continue
            snapshotEntries.add(entry)
            rects.add(KeyBoundsRect(box.left, box.top, box.right, box.bottom))
        }
        val index = KeyHitSpec.findNearestIndex(rects, position.x, position.y)
        return if (index >= 0) snapshotEntries[index] else null
    }
}

private const val DEFAULT_REPEAT_INITIAL_MS = 400L
private const val DEFAULT_REPEAT_INTERVAL_MS = 60L

/**
 * Wraps a key grid with a single gap-free touch handler. Any padding that should remain touchable
 * (such as keyboard tray edges, bottom clearance, or half the gap below a top strip) must be
 * applied INSIDE [content], not on [modifier].
 */
@Composable
fun KeyHitArea(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state = remember { KeyHitAreaState() }
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    CompositionLocalProvider(LocalKeyHitArea provides state) {
        Box(
            modifier = modifier
                .onPlaced { state.containerCoordinates = it }
                .pointerInput(state, view) {
                    try {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                for (i in event.changes.indices) {
                                    val change = event.changes[i]
                                    when {
                                        change.changedToDown() -> {
                                            val entry = state.findNearest(change.position)
                                            if (entry != null) {
                                                change.consume()
                                                if (entry.enabled) {
                                                    startKeyPress(state, change.id, entry, view, scope)
                                                }
                                            }
                                        }
                                        change.changedToUp() -> {
                                            val active = state.activePointers.remove(change.id)
                                            if (active != null) {
                                                change.consume()
                                                finishKeyPress(active, fire = true, scope = scope)
                                            }
                                        }
                                        change.changedToUpIgnoreConsumed() -> {
                                            val active = state.activePointers.remove(change.id)
                                            if (active != null) {
                                                finishKeyPress(active, fire = false, scope = scope)
                                            }
                                        }
                                        !change.pressed || change.isConsumed -> {
                                            val active = state.activePointers.remove(change.id)
                                            if (active != null) {
                                                finishKeyPress(active, fire = false, scope = scope)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } finally {
                        cancelAllKeyPresses(state, scope)
                    }
                },
        ) {
            content()
        }
    }
}

/**
 * Registers a key's laid-out bounds and behaviour with the enclosing [KeyHitArea].
 */
@Composable
fun Modifier.keyHitTarget(
    press: Animatable<Float, AnimationVector1D>,
    enabled: Boolean = true,
    repeat: Boolean = false,
    repeatInitialDelayMs: Long = DEFAULT_REPEAT_INITIAL_MS,
    repeatIntervalMs: Long = DEFAULT_REPEAT_INTERVAL_MS,
    haptic: Int? = Haptics.tick,
    onTap: () -> Unit,
): Modifier {
    val area = LocalKeyHitArea.current ?: return this
    val entry = remember(area, press) {
        KeyHitEntry(
            press = press,
            enabled = enabled,
            repeat = repeat,
            repeatInitialDelayMs = repeatInitialDelayMs,
            repeatIntervalMs = repeatIntervalMs,
            haptic = haptic,
            onTap = onTap,
        )
    }
    SideEffect {
        entry.enabled = enabled
        entry.repeat = repeat
        entry.repeatInitialDelayMs = repeatInitialDelayMs
        entry.repeatIntervalMs = repeatIntervalMs
        entry.haptic = haptic
        entry.onTap = onTap
    }
    DisposableEffect(area, entry) {
        area.register(entry)
        onDispose { area.unregister(entry) }
    }
    return this.onPlaced { coordinates ->
        entry.coordinates = coordinates
    }
}

private fun startKeyPress(
    state: KeyHitAreaState,
    pointerId: PointerId,
    entry: KeyHitEntry,
    view: View,
    scope: CoroutineScope,
) {
    state.activePointers.remove(pointerId)?.let { finishKeyPress(it, fire = false, scope = scope) }

    val active = KeyHitAreaState.ActiveKeyPress(entry)
    state.activePointers[pointerId] = active
    entry.activePressCount++

    entry.haptic?.let { view.performHapticFeedback(it) }
    scope.launch(start = CoroutineStart.UNDISPATCHED) {
        entry.press.snapTo(1f)
    }

    if (entry.repeat) {
        active.repeatJob = scope.launch {
            delay(entry.repeatInitialDelayMs)
            while (true) {
                if (!entry.enabled) break
                entry.onTap()
                active.repeatFired = true
                delay(entry.repeatIntervalMs)
            }
        }
    }
}

private fun finishKeyPress(
    active: KeyHitAreaState.ActiveKeyPress,
    fire: Boolean,
    scope: CoroutineScope,
) {
    active.repeatJob?.cancel()
    active.repeatJob = null
    val entry = active.entry
    entry.activePressCount = (entry.activePressCount - 1).coerceAtLeast(0)
    if (fire && entry.enabled && !active.repeatFired) {
        entry.onTap()
    }
    if (entry.activePressCount == 0) {
        scope.launch {
            entry.press.animateTo(0f, Motion.release())
        }
    }
}

private fun cancelAllKeyPresses(
    state: KeyHitAreaState,
    scope: CoroutineScope,
) {
    if (state.activePointers.isEmpty()) return
    val remaining = ArrayList(state.activePointers.values)
    state.activePointers.clear()
    for (active in remaining) {
        finishKeyPress(active, fire = false, scope = scope)
    }
}
