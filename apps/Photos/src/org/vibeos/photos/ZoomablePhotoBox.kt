/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

/** Live zoom transform provided to [MediaStoreImage] for on-demand high-res region decoding. */
val LocalPhotoZoomTransform = compositionLocalOf { PhotoZoomMath.ZoomTransform() }

/** Live viewport pixel dimensions provided to [MediaStoreImage] for region crop sizing. */
val LocalPhotoViewportSize = compositionLocalOf { IntSize.Zero }

private enum class SingleFingerAxis { Undecided, HorizontalSwipe, VerticalDismiss, ZoomPan }

/**
 * Interactive photo viewport supporting stock-like gestures:
 *  - Two-finger pinch-zoom about the focal point (`1x` fit to 5x–8x / 2x native pixel),
 *  - Double-tap smooth zoom in/out centred on the tap point,
 *  - Single-finger pan with edge clamping and inertial fling while zoomed,
 *  - Horizontal swipe between photos when not zoomed (or starting from a clamped horizontal edge),
 *  - Downward swipe-to-dismiss when not zoomed (strictly disabled while zoomed),
 *  - Automatic zoom reset whenever [item] changes.
 */
@Composable
fun ZoomablePhotoBox(
    item: MediaItem,
    modifier: Modifier = Modifier,
    hasEarlier: Boolean = false,
    hasLater: Boolean = false,
    onEarlier: () -> Unit = {},
    onLater: () -> Unit = {},
    onDismiss: () -> Unit = {},
    onTransformChanged: ((PhotoZoomMath.ZoomTransform) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var transform by remember(item.id, item.contentUri) {
        mutableStateOf(PhotoZoomMath.ZoomTransform())
    }
    var dismissOffsetY by remember(item.id, item.contentUri) { mutableFloatStateOf(0f) }

    val currentItem by rememberUpdatedState(item)
    val currentHasEarlier by rememberUpdatedState(hasEarlier)
    val currentHasLater by rememberUpdatedState(hasLater)
    val currentOnEarlier by rememberUpdatedState(onEarlier)
    val currentOnLater by rememberUpdatedState(onLater)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnTransformChanged by rememberUpdatedState(onTransformChanged)

    var activeAnimJob by remember(item.id, item.contentUri) { mutableStateOf<Job?>(null) }

    fun updateTransform(next: PhotoZoomMath.ZoomTransform) {
        transform = next
        currentOnTransformChanged?.invoke(next)
    }

    LaunchedEffect(item.id, item.contentUri) {
        activeAnimJob?.cancel()
        activeAnimJob = null
        dismissOffsetY = 0f
        updateTransform(PhotoZoomMath.ZoomTransform())
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .testTag("photo_zoom_viewport")
            .onSizeChanged { newSize ->
                viewportSize = newSize
                if (transform.isZoomed && newSize.width > 0 && newSize.height > 0) {
                    val (cx, cy) = PhotoZoomMath.clampOffset(
                        transform.scale,
                        transform.offsetX,
                        transform.offsetY,
                        newSize.width.toFloat(),
                        newSize.height.toFloat(),
                    )
                    if (cx != transform.offsetX || cy != transform.offsetY) {
                        updateTransform(transform.copy(offsetX = cx, offsetY = cy))
                    }
                }
            }
            .pointerInput(item.id, item.contentUri) {
                val touchSlop = viewConfiguration.touchSlop
                val doubleTapTimeoutMs = viewConfiguration.doubleTapTimeoutMillis
                val doubleTapSlopPx = 96.dp.toPx()
                val swipeThresholdPx = 68.dp.toPx()
                val dismissThresholdPx = 96.dp.toPx()
                val swipeVelocityPx = 600.dp.toPx()
                val dismissVelocityPx = 700.dp.toPx()

                var lastTapTimeMs = 0L
                var lastTapPos = Offset.Zero

                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    activeAnimJob?.cancel()
                    activeAnimJob = null

                    val vw = size.width.toFloat().coerceAtLeast(1f)
                    val vh = size.height.toFloat().coerceAtLeast(1f)
                    val maxScale = PhotoZoomMath.maxScaleFor(
                        currentItem.width,
                        currentItem.height,
                        vw,
                        vh,
                    )

                    val startPos = firstDown.position
                    val startTimeMs = firstDown.uptimeMillis
                    val startedZoomed = transform.isZoomed
                    val startedAtLeftEdge = startedZoomed && PhotoZoomMath.isAtLeftEdge(transform, vw)
                    val startedAtRightEdge = startedZoomed && PhotoZoomMath.isAtRightEdge(transform, vw)

                    var hadMultiTouch = false
                    var movedBeyondSlop = false
                    var axis = if (startedZoomed) SingleFingerAxis.ZoomPan else SingleFingerAxis.Undecided
                    var totalDx = 0f
                    var totalDy = 0f
                    var edgeSwipeDx = 0f
                    var lastUpTimeMs = startTimeMs
                    var lastUpPos = startPos

                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(firstDown.uptimeMillis, firstDown.position)

                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }

                        if (pressedCount >= 2) {
                            hadMultiTouch = true
                            movedBeyondSlop = true
                            if (dismissOffsetY != 0f) dismissOffsetY = 0f

                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            if (centroid != Offset.Unspecified &&
                                (zoomChange != 1f || panChange != Offset.Zero)
                            ) {
                                val next = PhotoZoomMath.applyTransform(
                                    current = transform,
                                    zoomChange = zoomChange,
                                    panX = panChange.x,
                                    panY = panChange.y,
                                    focalX = centroid.x,
                                    focalY = centroid.y,
                                    viewportWidth = vw,
                                    viewportHeight = vh,
                                    maxScale = maxScale,
                                )
                                updateTransform(next)
                            }
                            event.changes.forEach { change ->
                                if (change.positionChanged()) change.consume()
                            }
                        } else if (!hadMultiTouch) {
                            val change = event.changes.firstOrNull { it.id == firstDown.id }
                                ?: event.changes.firstOrNull()
                            if (change != null) {
                                lastUpTimeMs = change.uptimeMillis
                                lastUpPos = change.position
                                if (change.pressed) {
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    val delta = change.position - change.previousPosition
                                    totalDx += delta.x
                                    totalDy += delta.y
                                    if (!movedBeyondSlop && hypot(totalDx, totalDy) > touchSlop) {
                                        movedBeyondSlop = true
                                        if (axis == SingleFingerAxis.Undecided) {
                                            axis = if (abs(totalDx) >= abs(totalDy)) {
                                                SingleFingerAxis.HorizontalSwipe
                                            } else {
                                                SingleFingerAxis.VerticalDismiss
                                            }
                                        }
                                    }
                                    if (movedBeyondSlop) {
                                        when (axis) {
                                            SingleFingerAxis.ZoomPan -> {
                                                // If started pinned at a horizontal edge and pulling further past
                                                // that edge with predominantly horizontal motion, track edge swipe.
                                                val pullingPastRight = startedAtRightEdge &&
                                                    currentHasEarlier &&
                                                    totalDx < 0f &&
                                                    abs(totalDx) > abs(totalDy) * 1.4f
                                                val pullingPastLeft = startedAtLeftEdge &&
                                                    currentHasLater &&
                                                    totalDx > 0f &&
                                                    abs(totalDx) > abs(totalDy) * 1.4f
                                                if (pullingPastRight || pullingPastLeft) {
                                                    edgeSwipeDx = totalDx
                                                } else {
                                                    edgeSwipeDx = 0f
                                                    val next = PhotoZoomMath.applyTransform(
                                                        current = transform,
                                                        zoomChange = 1f,
                                                        panX = delta.x,
                                                        panY = delta.y,
                                                        focalX = vw * 0.5f,
                                                        focalY = vh * 0.5f,
                                                        viewportWidth = vw,
                                                        viewportHeight = vh,
                                                        maxScale = maxScale,
                                                    )
                                                    updateTransform(next)
                                                }
                                                change.consume()
                                            }
                                            SingleFingerAxis.HorizontalSwipe -> {
                                                change.consume()
                                            }
                                            SingleFingerAxis.VerticalDismiss -> {
                                                // Vertical swipe-to-dismiss is strictly disabled while zoomed.
                                                if (!transform.isZoomed) {
                                                    dismissOffsetY = totalDy.coerceAtLeast(0f)
                                                    change.consume()
                                                }
                                            }
                                            SingleFingerAxis.Undecided -> Unit
                                        }
                                    }
                                }
                            }
                        } else {
                            // Remaining single pointer after a multi-touch pinch lifts: allow smooth pan if zoomed.
                            val active = event.changes.firstOrNull { it.pressed }
                            if (active != null && transform.isZoomed) {
                                velocityTracker.addPosition(active.uptimeMillis, active.position)
                                val delta = active.position - active.previousPosition
                                if (delta != Offset.Zero) {
                                    val next = PhotoZoomMath.applyTransform(
                                        current = transform,
                                        zoomChange = 1f,
                                        panX = delta.x,
                                        panY = delta.y,
                                        focalX = vw * 0.5f,
                                        focalY = vh * 0.5f,
                                        viewportWidth = vw,
                                        viewportHeight = vh,
                                        maxScale = maxScale,
                                    )
                                    updateTransform(next)
                                    active.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    val velocity = velocityTracker.calculateVelocity()

                    // Clean single tap / double-tap detection.
                    if (!hadMultiTouch && !movedBeyondSlop) {
                        val tapDist = hypot(lastUpPos.x - lastTapPos.x, lastUpPos.y - lastTapPos.y)
                        val tapElapsed = lastUpTimeMs - lastTapTimeMs
                        if (lastTapTimeMs > 0L &&
                            tapElapsed in 1L..doubleTapTimeoutMs &&
                            tapDist <= doubleTapSlopPx
                        ) {
                            lastTapTimeMs = 0L
                            val start = transform
                            val target = PhotoZoomMath.doubleTapTarget(
                                current = start,
                                tapX = lastUpPos.x,
                                tapY = lastUpPos.y,
                                viewportWidth = vw,
                                viewportHeight = vh,
                                maxScale = maxScale,
                            )
                            activeAnimJob = scope.launch {
                                val progress = Animatable(0f)
                                progress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                                ) {
                                    val t = value
                                    val s = start.scale + (target.scale - start.scale) * t
                                    val ox = start.offsetX + (target.offsetX - start.offsetX) * t
                                    val oy = start.offsetY + (target.offsetY - start.offsetY) * t
                                    val (cx, cy) = PhotoZoomMath.clampOffset(s, ox, oy, vw, vh)
                                    updateTransform(PhotoZoomMath.ZoomTransform(s, cx, cy))
                                }
                            }
                        } else {
                            lastTapTimeMs = lastUpTimeMs
                            lastTapPos = lastUpPos
                        }
                        return@awaitEachGesture
                    }

                    // Any drag or multi-touch cancels pending double-tap.
                    lastTapTimeMs = 0L

                    if (!hadMultiTouch) {
                        when (axis) {
                            SingleFingerAxis.HorizontalSwipe -> {
                                if (!transform.isZoomed) {
                                    val swipedLeft = totalDx <= -swipeThresholdPx ||
                                        (totalDx < -touchSlop && velocity.x <= -swipeVelocityPx)
                                    val swipedRight = totalDx >= swipeThresholdPx ||
                                        (totalDx > touchSlop && velocity.x >= swipeVelocityPx)
                                    if (swipedLeft && currentHasEarlier) {
                                        currentOnEarlier()
                                    } else if (swipedRight && currentHasLater) {
                                        currentOnLater()
                                    }
                                }
                            }
                            SingleFingerAxis.VerticalDismiss -> {
                                if (!transform.isZoomed) {
                                    val shouldDismiss = dismissOffsetY >= dismissThresholdPx ||
                                        (dismissOffsetY > touchSlop && velocity.y >= dismissVelocityPx)
                                    if (shouldDismiss) {
                                        dismissOffsetY = 0f
                                        currentOnDismiss()
                                    } else if (dismissOffsetY > 0f) {
                                        val fromY = dismissOffsetY
                                        activeAnimJob = scope.launch {
                                            val anim = Animatable(fromY)
                                            anim.animateTo(
                                                0f,
                                                tween(durationMillis = 160, easing = FastOutSlowInEasing),
                                            ) {
                                                dismissOffsetY = value
                                            }
                                        }
                                    }
                                }
                            }
                            SingleFingerAxis.ZoomPan -> {
                                if (edgeSwipeDx <= -swipeThresholdPx && currentHasEarlier) {
                                    currentOnEarlier()
                                } else if (edgeSwipeDx >= swipeThresholdPx && currentHasLater) {
                                    currentOnLater()
                                } else if (transform.isZoomed &&
                                    hypot(velocity.x, velocity.y) > 120f
                                ) {
                                    val startOffset = Offset(transform.offsetX, transform.offsetY)
                                    val currentScale = transform.scale
                                    val (maxX, maxY) = PhotoZoomMath.maxOffset(currentScale, vw, vh)
                                    activeAnimJob = scope.launch {
                                        val anim = Animatable(startOffset, Offset.VectorConverter)
                                        anim.updateBounds(
                                            lowerBound = Offset(-maxX, -maxY),
                                            upperBound = Offset(maxX, maxY),
                                        )
                                        anim.animateDecay(
                                            initialVelocity = Offset(velocity.x, velocity.y),
                                            animationSpec = exponentialDecay(frictionMultiplier = 2.2f),
                                        ) {
                                            val (cx, cy) = PhotoZoomMath.clampOffset(
                                                currentScale,
                                                value.x,
                                                value.y,
                                                vw,
                                                vh,
                                            )
                                            updateTransform(
                                                PhotoZoomMath.ZoomTransform(currentScale, cx, cy),
                                            )
                                        }
                                    }
                                }
                            }
                            SingleFingerAxis.Undecided -> Unit
                        }
                    } else if (transform.isZoomed && hypot(velocity.x, velocity.y) > 180f) {
                        val startOffset = Offset(transform.offsetX, transform.offsetY)
                        val currentScale = transform.scale
                        val (maxX, maxY) = PhotoZoomMath.maxOffset(currentScale, vw, vh)
                        activeAnimJob = scope.launch {
                            val anim = Animatable(startOffset, Offset.VectorConverter)
                            anim.updateBounds(
                                lowerBound = Offset(-maxX, -maxY),
                                upperBound = Offset(maxX, maxY),
                            )
                            anim.animateDecay(
                                initialVelocity = Offset(velocity.x, velocity.y),
                                animationSpec = exponentialDecay(frictionMultiplier = 2.2f),
                            ) {
                                val (cx, cy) = PhotoZoomMath.clampOffset(
                                    currentScale,
                                    value.x,
                                    value.y,
                                    vw,
                                    vh,
                                )
                                updateTransform(PhotoZoomMath.ZoomTransform(currentScale, cx, cy))
                            }
                        }
                    }
                }
            },
    ) {
        CompositionLocalProvider(
            LocalPhotoZoomTransform provides transform,
            LocalPhotoViewportSize provides viewportSize,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = transform.scale
                        scaleY = transform.scale
                        translationX = transform.offsetX
                        translationY = transform.offsetY + dismissOffsetY
                    },
                content = content,
            )
        }
    }
}
