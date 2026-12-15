/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import android.view.View
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Shared 1:1 vertical sheet physics for All apps, Ledger, and Controls:
 * `0f` = closed, `1f` = open. Moves 1:1 under the finger, emits one quiet clock-tick haptic
 * pulse when crossing the halfway threshold, and settles in [Motion.STANDARD] (200 ms) ease-out
 * with zero spring overshoot.
 */
@Stable
class DrawerState(
    private val scope: CoroutineScope,
    private val flingThreshold: Float,
    private val onHalfwayTick: () -> Unit = {},
) {
    constructor(
        scope: CoroutineScope,
        view: View,
        flingThreshold: Float,
    ) : this(
        scope = scope,
        flingThreshold = flingThreshold,
        onHalfwayTick = { view.performHapticFeedback(Haptics.tick) },
    )

    var progress: Float by mutableFloatStateOf(0f)
        private set

    /** True when the sheet is past the halfway point (considered open). */
    val isOpen: Boolean get() = progress >= 0.5f

    /** Pixels of finger travel for a full open; set from the host container height. */
    var travelPx: Float = 1f

    private var job: Job? = null

    fun dragBy(deltaPx: Float) {
        job?.cancel()
        val safeTravel = travelPx.coerceAtLeast(1f)
        jumpTo(progress - deltaPx / safeTravel, haptics = true)
    }

    fun jumpTo(value: Float, haptics: Boolean = false) {
        val before = progress
        progress = value.coerceIn(0f, 1f)
        if (haptics && DrawerSpec.crossedHalfway(before, progress)) {
            onHalfwayTick()
        }
    }

    fun settle(velocity: Float) {
        animateTo(DrawerSpec.settleTarget(progress, velocity, flingThreshold))
    }

    fun animateTo(target: Float) {
        val clamped = target.coerceIn(0f, 1f)
        job?.cancel()
        job = scope.launch {
            animate(
                initialValue = progress,
                targetValue = clamped,
                animationSpec = Motion.standard(),
            ) { value, _ ->
                progress = value
            }
        }
    }
}

/** Remembers a [DrawerState] bound to the current coroutine scope, view haptics, and density. */
@Composable
fun rememberDrawerState(flingThresholdDp: Dp = 600.dp): DrawerState {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val thresholdPx = with(LocalDensity.current) { flingThresholdDp.toPx() }
    return remember(scope, view, thresholdPx) {
        DrawerState(scope = scope, view = view, flingThreshold = thresholdPx)
    }
}
