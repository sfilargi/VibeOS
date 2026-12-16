/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.bouncer

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.vibeos.rams.design.Haptics
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Rams
import org.vibeos.rams.systemui.statusbar.RamsStatusLineInputs

private val PATTERN_GRID_SIZE_DP = 280.dp
private val PATTERN_DOT_RADIUS_DP = 4.dp
private val PATTERN_SELECTED_DOT_RADIUS_DP = 8.dp
private val PATTERN_CONNECTOR_STROKE_DP = 2.dp

/**
 * Production Pattern bouncer:
 *  - Identical `RamsStatusLine(showTime = true)`, `Header("Draw your pattern", back = "Lock")`,
 *    and `Footer` (green filled `Emergency call` / `Return to call` left).
 *  - Centred `3 × 3` monochrome `Rams.Ink` dot matrix with `2 dp` `Rams.Ink` connector lines
 *    and zero Material colours.
 *  - Strictly honours `isPatternVisible` (`LockPatternUtils.isVisiblePatternEnabled`).
 *  - Performs exact AOSP skipped-dot collinear interpolation, ignores drags during lockout,
 *    treats single-dot taps as false input (`bridge.onFalseInput()`), and enforces minimum
 *    4-dot length before calling `bridge.authenticatePattern(...)`.
 */
@Composable
fun RamsPatternBouncer(
    state: RamsBouncerState,
    bridge: RamsBouncerBridge,
    statusInputs: RamsStatusLineInputs = RamsStatusLineInputs(showTime = true),
    showStatusLine: Boolean = true,
    idleTimeoutMs: Long = RamsBouncerLogic.IDLE_TIMEOUT_MS,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var selectedCells by remember { mutableStateOf<List<PatternCell>>(emptyList()) }
    var dragPosition by remember { mutableStateOf<Offset?>(null) }
    var isAuthenticating by remember { mutableStateOf(false) }
    val feedback = rememberTransientFeedback()
    val idleTracker = rememberIdleTracker(bridge::elapsedRealtimeMs)

    val lockoutSeconds = rememberLockoutRemainingSeconds(
        lockoutEndElapsedMs = state.lockoutEndElapsedMs,
        elapsedRealtimeMs = bridge::elapsedRealtimeMs,
    )
    val isLockedOut = lockoutSeconds > 0
    val isInputEnabled = !isLockedOut && !isAuthenticating

    fun clearPattern() {
        selectedCells = emptyList()
        dragPosition = null
    }

    DisposableEffect(Unit) {
        onDispose { clearPattern() }
    }

    fun dismissBack() {
        clearPattern()
        feedback.clear()
        if (state.canDismissToLock) {
            bridge.onDismissToLock()
        }
    }

    RamsBouncerIdleEffect(
        lastInteractionElapsedMs = idleTracker.lastInteractionElapsedMs,
        elapsedRealtimeMs = bridge::elapsedRealtimeMs,
        paused = isAuthenticating,
        timeoutMs = idleTimeoutMs,
        onTimeout = { dismissBack() },
    )

    fun completePattern(cells: List<PatternCell>) {
        clearPattern()
        if (cells.isEmpty() || !isInputEnabled) return
        if (cells.size == 1) {
            bridge.onFalseInput()
            return
        }
        if (cells.size < state.minPatternLength) {
            feedback.transientError = "Connect at least ${state.minPatternLength} dots."
            view.performHapticFeedback(Haptics.reject)
            return
        }
        isAuthenticating = true
        scope.launch {
            try {
                val outcome = bridge.authenticatePattern(cells)
                when (outcome) {
                    BouncerAuthOutcome.Succeeded -> {
                        feedback.clear()
                        view.performHapticFeedback(Haptics.confirm)
                    }

                    BouncerAuthOutcome.Failed -> {
                        feedback.transientError = null
                        feedback.showFailureMessage = true
                        view.performHapticFeedback(Haptics.reject)
                    }

                    BouncerAuthOutcome.Skipped -> Unit
                }
            } finally {
                isAuthenticating = false
                idleTracker.recordInteraction()
            }
        }
    }

    val displayMessage = RamsBouncerLogic.resolveDisplayMessage(
        method = BouncerAuthMethod.Pattern,
        lockoutEndElapsedMs = state.lockoutEndElapsedMs,
        nowElapsedMs = bridge.elapsedRealtimeMs(),
        failedAttempts = state.failedAttempts,
        showFailureMessage = feedback.showFailureMessage,
        upcomingWipe = state.upcomingWipe,
        transientError = feedback.transientError,
        strongAuthFlags = state.strongAuthFlags,
    )

    RamsBouncerFrame(
        statusInputs = statusInputs,
        showStatusLine = showStatusLine,
        onReturnToCall = bridge::onReturnToCall,
        onHardwareKey = { type, keyCode ->
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (type == KeyEventType.KeyUp) dismissBack()
                true
            } else {
                false
            }
        },
        modifier = modifier,
    ) {
        RamsPatternBouncerContent(
            selectedCells = selectedCells,
            dragPosition = dragPosition,
            isPatternVisible = state.isPatternVisible,
            displayMessage = displayMessage,
            isInputEnabled = isInputEnabled,
            canDismissToLock = state.canDismissToLock,
            actionButton = state.actionButton,
            onBack = {
                clearPattern()
                feedback.clear()
                if (state.canDismissToLock) {
                    bridge.onDismissToLock()
                }
            },
            onDragStart = { startOffset ->
                idleTracker.recordInteraction()
                bridge.onUserInteraction()
                if (!isInputEnabled) return@RamsPatternBouncerContent
                feedback.transientError = null
                selectedCells = emptyList()
                dragPosition = startOffset
            },
            onDragMove = { pos, gridSizePx ->
                idleTracker.recordInteraction()
                if (!isInputEnabled) return@RamsPatternBouncerContent
                dragPosition = pos
                val hit = RamsBouncerLogic.hitTestPatternCell(
                    xPx = pos.x,
                    yPx = pos.y,
                    gridSizePx = gridSizePx,
                )
                if (hit != null) {
                    val updated = RamsBouncerLogic.appendPatternCell(selectedCells, hit)
                    if (updated.size > selectedCells.size) {
                        selectedCells = updated
                        view.performHapticFeedback(Haptics.tick)
                    }
                }
            },
            onDragEnd = {
                idleTracker.recordInteraction()
                val captured = selectedCells
                if (isInputEnabled) {
                    completePattern(captured)
                } else {
                    clearPattern()
                }
            },
            onEmergencyCall = {
                idleTracker.recordInteraction()
                bridge.onEmergencyCall()
            },
            onReturnToCall = {
                idleTracker.recordInteraction()
                bridge.onReturnToCall()
            },
        )
    }
}

/** Pure slot-map body of the Pattern bouncer for production and host RNG tests. */
@Composable
fun ColumnScope.RamsPatternBouncerContent(
    selectedCells: List<PatternCell>,
    dragPosition: Offset?,
    isPatternVisible: Boolean,
    displayMessage: BouncerDisplayMessage?,
    isInputEnabled: Boolean,
    canDismissToLock: Boolean = true,
    actionButton: BouncerActionButtonState = BouncerActionButtonState.EmergencyCall,
    onBack: () -> Unit,
    onDragStart: (Offset) -> Unit = {},
    onDragMove: (Offset, Float) -> Unit = { _, _ -> },
    onDragEnd: () -> Unit = {},
    onEmergencyCall: () -> Unit,
    onReturnToCall: () -> Unit,
) {
    Header(
        title = RamsBouncerLogic.headerTitle(BouncerAuthMethod.Pattern),
        back = if (canDismissToLock) "Lock" else null,
        close = false,
        onBack = onBack,
    )
    Spacer(Modifier.height(48.dp))
    Box(Modifier.fillMaxWidth().heightIn(min = 24.dp), contentAlignment = Alignment.Center) {
        RamsBouncerMessage(message = displayMessage)
    }
    Spacer(Modifier.weight(1f))
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        RamsPatternMatrix(
            selectedCells = selectedCells,
            dragPosition = dragPosition,
            isPatternVisible = isPatternVisible,
            isInputEnabled = isInputEnabled,
            onDragStart = onDragStart,
            onDragMove = onDragMove,
            onDragEnd = onDragEnd,
        )
    }
    Spacer(Modifier.weight(1f))
    RamsBouncerFooter(
        actionButton = actionButton,
        onEmergencyCall = onEmergencyCall,
        onReturnToCall = onReturnToCall,
        rightLabel = null,
    )
}

/**
 * Monochrome `3 × 3` `Rams.Ink` dot matrix with `2 dp` `Rams.Ink` connector lines.
 * Honours [isPatternVisible]: when `false`, selected highlights and connector lines are hidden.
 */
@Composable
internal fun RamsPatternMatrix(
    selectedCells: List<PatternCell>,
    dragPosition: Offset?,
    isPatternVisible: Boolean,
    isInputEnabled: Boolean,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset, Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spoken = if (selectedCells.isEmpty()) {
        "Pattern grid"
    } else {
        "Pattern grid, ${selectedCells.size} dots connected"
    }
    Canvas(
        modifier = modifier
            .size(PATTERN_GRID_SIZE_DP)
            .semantics {
                testTag = RamsBouncerTags.PATTERN_GRID
                contentDescription = spoken
            }
            .pointerInput(isInputEnabled) {
                if (!isInputEnabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val gridSide = size.width.toFloat()
                    onDragStart(down.position)
                    onDragMove(down.position, gridSide)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                            ?: break
                        if (!change.pressed) {
                            change.consume()
                            onDragEnd()
                            break
                        }
                        onDragMove(change.position, gridSide)
                        change.consume()
                    }
                }
            },
    ) {
        val cellSize = size.width / RamsBouncerLogic.PATTERN_GRID_SIZE
        fun cellCenter(cell: PatternCell): Offset = Offset(
            x = cell.x * cellSize + cellSize / 2f,
            y = cell.y * cellSize + cellSize / 2f,
        )

        val dotRadiusPx = PATTERN_DOT_RADIUS_DP.toPx()
        val selectedRadiusPx = PATTERN_SELECTED_DOT_RADIUS_DP.toPx()
        val connectorStrokePx = PATTERN_CONNECTOR_STROKE_DP.toPx()
        val dotColor = if (isInputEnabled) Rams.Ink else Rams.QuietInk

        if (isPatternVisible && selectedCells.isNotEmpty()) {
            for (i in 0 until selectedCells.lastIndex) {
                drawLine(
                    color = Rams.Ink,
                    start = cellCenter(selectedCells[i]),
                    end = cellCenter(selectedCells[i + 1]),
                    strokeWidth = connectorStrokePx,
                    cap = StrokeCap.Round,
                )
            }
            val tail = dragPosition
            if (tail != null) {
                drawLine(
                    color = Rams.Ink,
                    start = cellCenter(selectedCells.last()),
                    end = tail,
                    strokeWidth = connectorStrokePx,
                    cap = StrokeCap.Round,
                )
            }
        }

        val selectedSet = if (isPatternVisible) selectedCells.toSet() else emptySet()
        for (row in 0 until RamsBouncerLogic.PATTERN_GRID_SIZE) {
            for (col in 0 until RamsBouncerLogic.PATTERN_GRID_SIZE) {
                val cell = PatternCell(x = col, y = row)
                val isSelected = cell in selectedSet
                drawCircle(
                    color = dotColor,
                    radius = if (isSelected) selectedRadiusPx else dotRadiusPx,
                    center = cellCenter(cell),
                )
            }
        }
    }
}
