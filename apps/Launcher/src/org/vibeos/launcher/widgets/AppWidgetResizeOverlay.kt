/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.widgets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import android.view.HapticFeedbackConstants
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.floatingSurface
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.theme.VibeTheme
import kotlin.math.roundToInt
import org.vibeos.launcher.workspace.WorkspaceItem

/**
 * VibeOS v5 widget resize frame ported from AOSP Launcher3's `AppWidgetResizeFrame`
 * (`packages/apps/Launcher3/src/com/android/launcher3/AppWidgetResizeFrame.kt:67-159`).
 *
 * Draws an accent-outlined frame over [widget] with 4 edge handles (left, right, top, bottom)
 * that drag in whole grid-cell increments, clamped to the widget's `minSpan`/`maxSpan` and grid
 * bounds, plus a floating `"Done"` control to exit resize mode.
 */
@Composable
fun AppWidgetResizeOverlay(
    widget: WorkspaceItem.Widget,
    gridBoundsInRoot: Rect,
    columns: Int,
    rows: Int,
    onResize: (newCellX: Int, newCellY: Int, newSpanX: Int, newSpanY: Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onDismiss)

    val view = LocalView.current
    val density = LocalDensity.current
    val cellWidthPx = (gridBoundsInRoot.width / columns.coerceAtLeast(1)).coerceAtLeast(1f)
    val cellHeightPx = (gridBoundsInRoot.height / rows.coerceAtLeast(1)).coerceAtLeast(1f)

    val leftPx = gridBoundsInRoot.left + widget.cellX * cellWidthPx
    val topPx = gridBoundsInRoot.top + widget.cellY * cellHeightPx
    val widthPx = widget.spanX * cellWidthPx
    val heightPx = widget.spanY * cellHeightPx

    val widthDp = with(density) { widthPx.toDp() }
    val heightDp = with(density) { heightPx.toDp() }
    val frameShape = RoundedCornerShape(18.dp)
    val handleSize = 24.dp
    val handleRadiusPx = with(density) { (handleSize / 2).toPx() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .vibeClickable(onDismiss, label = "Finish resizing widget"),
    ) {
        // Highlighted resize outline directly over the widget bounds.
        Box(
            modifier = Modifier
                .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                .size(widthDp, heightDp)
                .vibeOutline(frameShape, width = 2.dp, color = VibeTheme.colors.accent)
                .semantics { contentDescription = "Resize frame for ${widget.label}, ${widget.spanX} by ${widget.spanY}" },
        )

        // Left edge handle
        ResizeHandle(
            centerX = leftPx,
            centerY = topPx + heightPx / 2f,
            handleRadiusPx = handleRadiusPx,
            label = "Resize left edge",
            onStep = { deltaCols, _ ->
                if (deltaCols != 0) {
                    val nextX = (widget.cellX + deltaCols).coerceIn(0, widget.cellX + widget.spanX - widget.minSpanX)
                    val nextSpanX = widget.cellX + widget.spanX - nextX
                    onResize(nextX, widget.cellY, nextSpanX, widget.spanY)
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            },
            cellWidthPx = cellWidthPx,
            cellHeightPx = cellHeightPx,
            horizontal = true,
        )

        // Right edge handle
        ResizeHandle(
            centerX = leftPx + widthPx,
            centerY = topPx + heightPx / 2f,
            handleRadiusPx = handleRadiusPx,
            label = "Resize right edge",
            onStep = { deltaCols, _ ->
                if (deltaCols != 0) {
                    onResize(widget.cellX, widget.cellY, widget.spanX + deltaCols, widget.spanY)
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            },
            cellWidthPx = cellWidthPx,
            cellHeightPx = cellHeightPx,
            horizontal = true,
        )

        // Top edge handle
        ResizeHandle(
            centerX = leftPx + widthPx / 2f,
            centerY = topPx,
            handleRadiusPx = handleRadiusPx,
            label = "Resize top edge",
            onStep = { _, deltaRows ->
                if (deltaRows != 0) {
                    val nextY = (widget.cellY + deltaRows).coerceIn(0, widget.cellY + widget.spanY - widget.minSpanY)
                    val nextSpanY = widget.cellY + widget.spanY - nextY
                    onResize(widget.cellX, nextY, widget.spanX, nextSpanY)
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            },
            cellWidthPx = cellWidthPx,
            cellHeightPx = cellHeightPx,
            horizontal = false,
        )

        // Bottom edge handle
        ResizeHandle(
            centerX = leftPx + widthPx / 2f,
            centerY = topPx + heightPx,
            handleRadiusPx = handleRadiusPx,
            label = "Resize bottom edge",
            onStep = { _, deltaRows ->
                if (deltaRows != 0) {
                    onResize(widget.cellX, widget.cellY, widget.spanX, widget.spanY + deltaRows)
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            },
            cellWidthPx = cellWidthPx,
            cellHeightPx = cellHeightPx,
            horizontal = false,
        )

        // Floating status & Done pill bar at top.
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp)
                .floatingSurface(RoundedCornerShape(24.dp))
                .vibeOutline(RoundedCornerShape(24.dp))
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeTextLine(
                text = "${widget.spanX} × ${widget.spanY}",
                style = VibeTheme.type.label,
            )
            PillButton(
                text = "Done",
                onClick = onDismiss,
                filled = true,
                height = 36.dp,
                contentPadding = PaddingValues(horizontal = 16.dp),
                floating = false,
            )
        }
    }
}

@Composable
private fun ResizeHandle(
    centerX: Float,
    centerY: Float,
    handleRadiusPx: Float,
    label: String,
    cellWidthPx: Float,
    cellHeightPx: Float,
    horizontal: Boolean,
    onStep: (deltaCols: Int, deltaRows: Int) -> Unit,
) {
    var accumX by remember { mutableFloatStateOf(0f) }
    var accumY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    (centerX - handleRadiusPx).roundToInt(),
                    (centerY - handleRadiusPx).roundToInt(),
                )
            }
            .size(24.dp)
            .clip(CircleShape)
            .background(VibeTheme.colors.content)
            .vibeOutline(CircleShape, width = 2.dp, color = VibeTheme.colors.accent)
            .semantics { contentDescription = label }
            .pointerInput(horizontal, cellWidthPx, cellHeightPx) {
                detectDragGestures(
                    onDragStart = {
                        accumX = 0f
                        accumY = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (horizontal) {
                            accumX += dragAmount.x
                            val steps = (accumX / (cellWidthPx * 0.65f)).toInt()
                            if (steps != 0) {
                                accumX -= steps * cellWidthPx * 0.65f
                                onStep(steps, 0)
                            }
                        } else {
                            accumY += dragAmount.y
                            val steps = (accumY / (cellHeightPx * 0.65f)).toInt()
                            if (steps != 0) {
                                accumY -= steps * cellHeightPx * 0.65f
                                onStep(0, steps)
                            }
                        }
                    },
                )
            },
    )
}
