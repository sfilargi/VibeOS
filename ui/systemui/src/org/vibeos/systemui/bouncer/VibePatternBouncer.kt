/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.bouncer

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTopExtraInsets
import kotlinx.coroutines.launch
import org.vibeos.design.Haptics
import org.vibeos.systemui.statusbar.VibeStatusLineInputs

private val PATTERN_GRID_SIZE_DP = 280.dp
private val PATTERN_DOT_RADIUS_DP = 5.dp
private val PATTERN_SELECTED_RING_RADIUS_DP = 18.dp
private val PATTERN_CONNECTOR_STROKE_DP = 2.dp

/**
 * Production VibeOS v5 Pattern bouncer:
 *  - Pure `#000000` canvas, `#F4ECDB` cream `3 x 3` dot matrix and connectors, `#F26B1F`
 *    active dots, and the v5 `"Swipe right to make an emergency call"` groove.
 *  - Strictly honours `isPatternVisible` (`LockPatternUtils.isVisiblePatternEnabled`).
 *  - Performs exact AOSP skipped-dot collinear interpolation, ignores drags during lockout,
 *    treats single-dot taps as false input (`bridge.onFalseInput()`), and enforces minimum
 *    4-dot length before calling `bridge.authenticatePattern(...)`.
 */
@Composable
fun VibePatternBouncer(
    state: VibeBouncerState,
    bridge: VibeBouncerBridge,
    statusInputs: VibeStatusLineInputs = VibeStatusLineInputs(showTime = true),
    showStatusLine: Boolean = true,
    idleTimeoutMs: Long = VibeBouncerLogic.IDLE_TIMEOUT_MS,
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

    VibeBouncerIdleEffect(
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

    val displayMessage = VibeBouncerLogic.resolveDisplayMessage(
        method = BouncerAuthMethod.Pattern,
        lockoutEndElapsedMs = state.lockoutEndElapsedMs,
        nowElapsedMs = bridge.elapsedRealtimeMs(),
        failedAttempts = state.failedAttempts,
        showFailureMessage = feedback.showFailureMessage,
        upcomingWipe = state.upcomingWipe,
        transientError = feedback.transientError,
        strongAuthFlags = state.strongAuthFlags,
    )

    VibeBouncerFrame(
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
        VibePatternBouncerContent(
            selectedCells = selectedCells,
            dragPosition = dragPosition,
            isPatternVisible = state.isPatternVisible,
            displayMessage = displayMessage,
            isInputEnabled = isInputEnabled,
            canDismissToLock = state.canDismissToLock,
            actionButton = state.actionButton,
            onBack = { dismissBack() },
            onDragStart = { startOffset ->
                idleTracker.recordInteraction()
                bridge.onUserInteraction()
                if (!isInputEnabled) return@VibePatternBouncerContent
                feedback.transientError = null
                selectedCells = emptyList()
                dragPosition = startOffset
            },
            onDragMove = { pos, gridSizePx ->
                idleTracker.recordInteraction()
                if (!isInputEnabled) return@VibePatternBouncerContent
                dragPosition = pos
                val hit = VibeBouncerLogic.hitTestPatternCell(
                    xPx = pos.x,
                    yPx = pos.y,
                    gridSizePx = gridSizePx,
                )
                if (hit != null) {
                    val updated = VibeBouncerLogic.appendPatternCell(selectedCells, hit)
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

/** Pure VibeOS v5 body of the Pattern bouncer for production and host RNG tests. */
@Composable
fun BoxScope.VibePatternBouncerContent(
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
    val d = VibeTheme.dimens

    Row(
        modifier = Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .windowInsetsPadding(vibeTopExtraInsets())
            .padding(top = d.headerTop, start = d.pageMargin, end = d.pageMargin),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canDismissToLock) {
            CircleIconButton(
                icon = VibeIcons.ArrowLeft,
                contentDescription = "Back",
                onClick = onBack,
                iconSize = 22.dp,
            )
        }
        VibeText(
            text = VibeBouncerLogic.headerTitle(BouncerAuthMethod.Pattern),
            style = VibeTheme.type.titleMedium,
            maxLines = 1,
        )
    }

    VibeBouncerMessage(
        message = displayMessage,
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(top = 240.dp),
    )

    VibePatternMatrix(
        selectedCells = selectedCells,
        dragPosition = dragPosition,
        isPatternVisible = isPatternVisible,
        isInputEnabled = isInputEnabled,
        onDragStart = onDragStart,
        onDragMove = onDragMove,
        onDragEnd = onDragEnd,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 340.dp),
    )

    VibeBouncerEmergencyTrack(
        actionButton = actionButton,
        onEmergencyCall = onEmergencyCall,
        onReturnToCall = onReturnToCall,
    )
}

/**
 * VibeOS v5 `3 x 3` cream dot matrix with `2 dp` cream connector lines and subtle cream rings
 * around selected dots. Honours [isPatternVisible].
 */
@Composable
internal fun VibePatternMatrix(
    selectedCells: List<PatternCell>,
    dragPosition: Offset?,
    isPatternVisible: Boolean,
    isInputEnabled: Boolean,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset, Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VibeTheme.colors
    val spoken = if (selectedCells.isEmpty()) {
        "Pattern grid"
    } else {
        "Pattern grid, ${selectedCells.size} dots connected"
    }
    Canvas(
        modifier = modifier
            .size(PATTERN_GRID_SIZE_DP)
            .semantics {
                testTag = VibeBouncerTags.PATTERN_GRID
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
        val cellSize = size.width / VibeBouncerLogic.PATTERN_GRID_SIZE
        fun cellCenter(cell: PatternCell): Offset = Offset(
            x = cell.x * cellSize + cellSize / 2f,
            y = cell.y * cellSize + cellSize / 2f,
        )

        val dotRadiusPx = PATTERN_DOT_RADIUS_DP.toPx()
        val ringRadiusPx = PATTERN_SELECTED_RING_RADIUS_DP.toPx()
        val connectorStrokePx = PATTERN_CONNECTOR_STROKE_DP.toPx()
        val outlineStrokePx = 1.5.dp.toPx()
        val dotColor = if (isInputEnabled) colors.content else colors.content.copy(alpha = VibeAlpha.Muted)

        if (isPatternVisible && selectedCells.isNotEmpty()) {
            for (i in 0 until selectedCells.lastIndex) {
                drawLine(
                    color = colors.content,
                    start = cellCenter(selectedCells[i]),
                    end = cellCenter(selectedCells[i + 1]),
                    strokeWidth = connectorStrokePx,
                    cap = StrokeCap.Round,
                )
            }
            val tail = dragPosition
            if (tail != null) {
                drawLine(
                    color = colors.content.copy(alpha = VibeAlpha.Soft),
                    start = cellCenter(selectedCells.last()),
                    end = tail,
                    strokeWidth = connectorStrokePx,
                    cap = StrokeCap.Round,
                )
            }
        }

        val selectedSet = if (isPatternVisible) selectedCells.toSet() else emptySet()
        for (row in 0 until VibeBouncerLogic.PATTERN_GRID_SIZE) {
            for (col in 0 until VibeBouncerLogic.PATTERN_GRID_SIZE) {
                val cell = PatternCell(x = col, y = row)
                val center = cellCenter(cell)
                val isSelected = cell in selectedSet
                if (isSelected) {
                    drawCircle(
                        color = colors.content,
                        radius = ringRadiusPx,
                        center = center,
                        style = Stroke(width = outlineStrokePx),
                    )
                }
                drawCircle(
                    color = if (isSelected) colors.accent else dotColor,
                    radius = dotRadiusPx,
                    center = center,
                )
            }
        }
    }
}
