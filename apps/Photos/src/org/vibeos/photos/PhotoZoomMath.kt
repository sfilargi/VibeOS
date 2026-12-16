/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-JVM zoom, pan, clamping, double-tap, and high-resolution region-crop math for
 * RamsPhotos detail viewer. Zero Android dependencies so every edge case is host-testable.
 */
object PhotoZoomMath {

    const val MIN_SCALE = 1f
    const val DEFAULT_MAX_SCALE = 5f
    const val HARD_MAX_SCALE = 8f
    const val DOUBLE_TAP_SCALE = 2.5f
    const val ZOOMED_THRESHOLD = 1.02f
    const val REGION_DECODE_MIN_SCALE = 1.35f
    const val REGION_PADDING_FRACTION = 0.15f

    /** Immutable transform state for a photo inside its detail viewport. */
    data class ZoomTransform(
        val scale: Float = MIN_SCALE,
        val offsetX: Float = 0f,
        val offsetY: Float = 0f,
    ) {
        val isZoomed: Boolean get() = scale > ZOOMED_THRESHOLD
    }

    /** Normalized rectangle in [0f..1f] display-oriented image coordinates. */
    data class NormalizedRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val width: Float get() = (right - left).coerceAtLeast(0f)
        val height: Float get() = (bottom - top).coerceAtLeast(0f)
    }

    /** Integer pixel rectangle in raw encoded image coordinates. */
    data class IntRect(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    ) {
        val width: Int get() = (right - left).coerceAtLeast(0)
        val height: Int get() = (bottom - top).coerceAtLeast(0)
    }

    /**
     * Maximum zoom scale matching stock photo viewers (at least [DEFAULT_MAX_SCALE], up to 2x
     * native 1:1 pixel zoom for high-resolution camera captures, capped at [HARD_MAX_SCALE]).
     */
    fun maxScaleFor(
        imageWidth: Int,
        imageHeight: Int,
        viewportWidth: Float,
        viewportHeight: Float,
    ): Float {
        if (imageWidth <= 0 || imageHeight <= 0 || viewportWidth <= 1f || viewportHeight <= 1f) {
            return DEFAULT_MAX_SCALE
        }
        val fitScale = min(viewportWidth / imageWidth.toFloat(), viewportHeight / imageHeight.toFloat())
        if (fitScale <= 0f) return DEFAULT_MAX_SCALE
        val nativePixelScale = 1f / fitScale
        return max(DEFAULT_MAX_SCALE, nativePixelScale * 2f).coerceIn(DEFAULT_MAX_SCALE, HARD_MAX_SCALE)
    }

    /** Maximum absolute X/Y translation from viewport center for [scale] inside [viewportWidth]x[viewportHeight]. */
    fun maxOffset(
        scale: Float,
        viewportWidth: Float,
        viewportHeight: Float,
    ): Pair<Float, Float> {
        if (scale <= MIN_SCALE || viewportWidth <= 0f || viewportHeight <= 0f) return 0f to 0f
        val maxX = max(0f, (viewportWidth * scale - viewportWidth) * 0.5f)
        val maxY = max(0f, (viewportHeight * scale - viewportHeight) * 0.5f)
        return maxX to maxY
    }

    /** Clamps [offsetX], [offsetY] to stay within the viewport edges at [scale]. */
    fun clampOffset(
        scale: Float,
        offsetX: Float,
        offsetY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
    ): Pair<Float, Float> {
        val (maxX, maxY) = maxOffset(scale, viewportWidth, viewportHeight)
        return offsetX.coerceIn(-maxX, maxX) to offsetY.coerceIn(-maxY, maxY)
    }

    /**
     * Applies incremental pinch [zoomChange] and [panX]/[panY] about focal point ([focalX], [focalY])
     * in viewport coordinates, using Compose `graphicsLayer` semantics (scale around center, then
     * translate by offset). Clamps scale to `[MIN_SCALE, maxScale]` and offset to edge bounds.
     */
    fun applyTransform(
        current: ZoomTransform,
        zoomChange: Float,
        panX: Float,
        panY: Float,
        focalX: Float,
        focalY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        maxScale: Float = DEFAULT_MAX_SCALE,
    ): ZoomTransform {
        if (viewportWidth <= 1f || viewportHeight <= 1f) return ZoomTransform()
        val safeZoom = if (zoomChange.isFinite() && zoomChange > 0f) zoomChange else 1f
        val oldScale = current.scale.coerceAtLeast(MIN_SCALE)
        val newScale = (oldScale * safeZoom).coerceIn(MIN_SCALE, maxScale.coerceAtLeast(MIN_SCALE))
        if (newScale <= MIN_SCALE + 1e-4f) {
            return ZoomTransform(MIN_SCALE, 0f, 0f)
        }
        val ratio = newScale / oldScale
        val fx = focalX - viewportWidth * 0.5f
        val fy = focalY - viewportHeight * 0.5f
        val rawX = current.offsetX * ratio + fx * (1f - ratio) + panX
        val rawY = current.offsetY * ratio + fy * (1f - ratio) + panY
        val (clampedX, clampedY) = clampOffset(newScale, rawX, rawY, viewportWidth, viewportHeight)
        return ZoomTransform(newScale, clampedX, clampedY)
    }

    /**
     * Computes target [ZoomTransform] for a double-tap at ([tapX], [tapY]):
     * zooms in to [DOUBLE_TAP_SCALE] (clamped to [maxScale]) centred on the tapped point when at
     * fit scale, or resets cleanly to fit when already zoomed.
     */
    fun doubleTapTarget(
        current: ZoomTransform,
        tapX: Float,
        tapY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        maxScale: Float = DEFAULT_MAX_SCALE,
    ): ZoomTransform {
        if (current.isZoomed) {
            return ZoomTransform(MIN_SCALE, 0f, 0f)
        }
        val targetScale = min(DOUBLE_TAP_SCALE, maxScale.coerceAtLeast(MIN_SCALE))
        return applyTransform(
            current = ZoomTransform(MIN_SCALE, 0f, 0f),
            zoomChange = targetScale,
            panX = 0f,
            panY = 0f,
            focalX = tapX,
            focalY = tapY,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            maxScale = maxScale,
        )
    }

    /** Returns true if [current] is at the left edge (cannot pan content further right). */
    fun isAtLeftEdge(current: ZoomTransform, viewportWidth: Float, epsilonPx: Float = 2f): Boolean {
        val (maxX, _) = maxOffset(current.scale, viewportWidth, 1f)
        return current.offsetX >= maxX - epsilonPx
    }

    /** Returns true if [current] is at the right edge (cannot pan content further left). */
    fun isAtRightEdge(current: ZoomTransform, viewportWidth: Float, epsilonPx: Float = 2f): Boolean {
        val (maxX, _) = maxOffset(current.scale, viewportWidth, 1f)
        return current.offsetX <= -maxX + epsilonPx
    }

    /**
     * Computes the visible normalized crop rectangle in `[0f..1f]` display-oriented image coordinates
     * for [transform], expanded by [paddingFraction] on each side so small pans stay crisp.
     */
    fun visibleNormalizedRect(
        transform: ZoomTransform,
        viewportWidth: Float,
        viewportHeight: Float,
        paddingFraction: Float = REGION_PADDING_FRACTION,
    ): NormalizedRect {
        if (transform.scale <= MIN_SCALE || viewportWidth <= 1f || viewportHeight <= 1f) {
            return NormalizedRect(0f, 0f, 1f, 1f)
        }
        val cx = viewportWidth * 0.5f
        val cy = viewportHeight * 0.5f
        // Screen point s = c + (q - c) * scale + offset  =>  q = c + (s - c - offset) / scale
        val imgLeft = (cx + (0f - cx - transform.offsetX) / transform.scale) / viewportWidth
        val imgRight = (cx + (viewportWidth - cx - transform.offsetX) / transform.scale) / viewportWidth
        val imgTop = (cy + (0f - cy - transform.offsetY) / transform.scale) / viewportHeight
        val imgBottom = (cy + (viewportHeight - cy - transform.offsetY) / transform.scale) / viewportHeight

        val visW = (imgRight - imgLeft).coerceAtLeast(0.01f)
        val visH = (imgBottom - imgTop).coerceAtLeast(0.01f)
        val padX = visW * paddingFraction
        val padY = visH * paddingFraction

        val l = (imgLeft - padX).coerceIn(0f, 1f)
        val t = (imgTop - padY).coerceIn(0f, 1f)
        val r = (imgRight + padX).coerceIn(l + 1e-4f, 1f)
        val b = (imgBottom + padY).coerceIn(t + 1e-4f, 1f)
        return NormalizedRect(l, t, r, b)
    }

    /**
     * Maps a normalized rectangle in EXIF-oriented (display) space into raw encoded pixel bounds
     * for `BitmapRegionDecoder.decodeRegion`. Supports all 8 standard EXIF orientation values (1..8).
     */
    fun mapDisplayRectToRawPixels(
        displayRect: NormalizedRect,
        rawWidth: Int,
        rawHeight: Int,
        exifOrientation: Int,
    ): IntRect {
        // Inverse map of a single display point (u, v) -> raw normalized (rx, ry).
        fun mapPoint(u: Float, v: Float): Pair<Float, Float> = when (exifOrientation) {
            2 -> (1f - u) to v                // FLIP_HORIZONTAL
            3 -> (1f - u) to (1f - v)         // ROTATE_180
            4 -> u to (1f - v)                // FLIP_VERTICAL
            5 -> v to u                       // TRANSPOSE
            6 -> v to (1f - u)                // ROTATE_90 (CW) -> display(u,v) comes from raw(v, 1-u)
            7 -> (1f - v) to (1f - u)         // TRANSVERSE
            8 -> (1f - v) to u                // ROTATE_270 (CCW 90) -> display(u,v) comes from raw(1-v, u)
            else -> u to v                    // NORMAL (1) or UNDEFINED (0)
        }
        val corners = arrayOf(
            mapPoint(displayRect.left, displayRect.top),
            mapPoint(displayRect.right, displayRect.top),
            mapPoint(displayRect.left, displayRect.bottom),
            mapPoint(displayRect.right, displayRect.bottom),
        )
        val minRx = corners.minOf { it.first }.coerceIn(0f, 1f)
        val maxRx = corners.maxOf { it.first }.coerceIn(0f, 1f)
        val minRy = corners.minOf { it.second }.coerceIn(0f, 1f)
        val maxRy = corners.maxOf { it.second }.coerceIn(0f, 1f)

        val l = floor(minRx * rawWidth).toInt().coerceIn(0, (rawWidth - 1).coerceAtLeast(0))
        val t = floor(minRy * rawHeight).toInt().coerceIn(0, (rawHeight - 1).coerceAtLeast(0))
        val r = ceil(maxRx * rawWidth).toInt().coerceIn((l + 1).coerceAtMost(rawWidth), rawWidth)
        val b = ceil(maxRy * rawHeight).toInt().coerceIn((t + 1).coerceAtMost(rawHeight), rawHeight)
        return IntRect(l, t, r, b)
    }

    /** Computes power-of-two `inSampleSize` so a region of [regionW]x[regionH] fits within [maxDim]. */
    fun computeRegionSampleSize(regionW: Int, regionH: Int, maxDim: Int): Int {
        val longest = max(regionW, regionH)
        if (longest <= maxDim || maxDim <= 0) return 1
        var sample = 1
        while (longest / (sample * 2) >= maxDim) {
            sample *= 2
        }
        return sample
    }

    /** Returns true if a new region rect differs enough from [cached] to justify re-decoding. */
    fun shouldRedecodeRegion(
        visible: NormalizedRect,
        cached: NormalizedRect?,
        currentScale: Float,
        cachedScale: Float,
    ): Boolean {
        if (cached == null) return true
        // If viewport spilled outside the previously decoded padded region, re-decode.
        if (visible.left < cached.left + 1e-4f && cached.left > 0f) return true
        if (visible.top < cached.top + 1e-4f && cached.top > 0f) return true
        if (visible.right > cached.right - 1e-4f && cached.right < 1f) return true
        if (visible.bottom > cached.bottom - 1e-4f && cached.bottom < 1f) return true
        // If zoom scale changed significantly (> 25%), re-decode at matching sharpness.
        if (cachedScale <= 0f) return true
        val relDiff = abs(currentScale - cachedScale) / cachedScale
        return relDiff > 0.25f
    }
}
