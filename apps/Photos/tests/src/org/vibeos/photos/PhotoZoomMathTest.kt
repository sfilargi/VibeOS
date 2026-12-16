/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoZoomMathTest {

    @Test
    fun maxScaleForRespectsNativeResolutionAndCaps() {
        // Unknown dimensions -> DEFAULT_MAX_SCALE (5x)
        assertEquals(5f, PhotoZoomMath.maxScaleFor(0, 0, 1200f, 900f), 1e-3f)
        // Small image (600x450 in 1200x900) -> floor at DEFAULT_MAX_SCALE (5x)
        assertEquals(5f, PhotoZoomMath.maxScaleFor(600, 450, 1200f, 900f), 1e-3f)
        // 12MP camera image (4000x3000 in 1200x900) -> 2 * (4000/1200) = 6.67x
        assertEquals(2f * (4000f / 1200f), PhotoZoomMath.maxScaleFor(4000, 3000, 1200f, 900f), 1e-2f)
        // 50MP camera image (8192x6144 in 1200x900) -> capped at HARD_MAX_SCALE (8x)
        assertEquals(8f, PhotoZoomMath.maxScaleFor(8192, 6144, 1200f, 900f), 1e-3f)
    }

    @Test
    fun pinchAboutFocalPointKeepsContentUnderFocalPointStationary() {
        val vw = 1000f
        val vh = 800f
        val focalX = 750f // 250 px right of center
        val focalY = 300f // 100 px above center
        val start = PhotoZoomMath.ZoomTransform(1f, 0f, 0f)

        val next = PhotoZoomMath.applyTransform(
            current = start,
            zoomChange = 2f,
            panX = 0f,
            panY = 0f,
            focalX = focalX,
            focalY = focalY,
            viewportWidth = vw,
            viewportHeight = vh,
            maxScale = 6f,
        )

        assertEquals(2f, next.scale, 1e-4f)
        // Content point q = focal - center = (250, -100) maps to center + q * scale + offset = focal
        val mappedX = vw * 0.5f + (focalX - vw * 0.5f) * next.scale + next.offsetX
        val mappedY = vh * 0.5f + (focalY - vh * 0.5f) * next.scale + next.offsetY
        assertEquals(focalX, mappedX, 1e-3f)
        assertEquals(focalY, mappedY, 1e-3f)
    }

    @Test
    fun transformClampsScaleAndEdgeBounds() {
        val vw = 1000f
        val vh = 800f
        // Pinch out below 1x resets cleanly to fit (1x, 0, 0)
        val out = PhotoZoomMath.applyTransform(
            current = PhotoZoomMath.ZoomTransform(1.2f, 50f, -30f),
            zoomChange = 0.5f,
            panX = 100f,
            panY = 100f,
            focalX = 500f,
            focalY = 400f,
            viewportWidth = vw,
            viewportHeight = vh,
            maxScale = 5f,
        )
        assertEquals(1f, out.scale, 1e-4f)
        assertEquals(0f, out.offsetX, 1e-4f)
        assertEquals(0f, out.offsetY, 1e-4f)
        assertFalse(out.isZoomed)

        // Pan beyond max bounds clamps to exact edge (maxX = 500 at 2x, maxY = 400 at 2x)
        val panned = PhotoZoomMath.applyTransform(
            current = PhotoZoomMath.ZoomTransform(2f, 0f, 0f),
            zoomChange = 1f,
            panX = 9000f,
            panY = -9000f,
            focalX = 500f,
            focalY = 400f,
            viewportWidth = vw,
            viewportHeight = vh,
            maxScale = 5f,
        )
        assertEquals(500f, panned.offsetX, 1e-3f)
        assertEquals(-400f, panned.offsetY, 1e-3f)
        assertTrue(PhotoZoomMath.isAtLeftEdge(panned, vw))
        assertFalse(PhotoZoomMath.isAtRightEdge(panned, vw))
    }

    @Test
    fun doubleTapTogglesZoomInAtPointAndOutToFit() {
        val vw = 1000f
        val vh = 800f
        val zoomed = PhotoZoomMath.doubleTapTarget(
            current = PhotoZoomMath.ZoomTransform(),
            tapX = 800f,
            tapY = 200f,
            viewportWidth = vw,
            viewportHeight = vh,
            maxScale = 5f,
        )
        assertEquals(PhotoZoomMath.DOUBLE_TAP_SCALE, zoomed.scale, 1e-4f)
        assertTrue(zoomed.isZoomed)
        // Tapping right/top half must shift image left (negative X) and down (positive Y).
        assertTrue(zoomed.offsetX < 0f)
        assertTrue(zoomed.offsetY > 0f)

        val reset = PhotoZoomMath.doubleTapTarget(
            current = zoomed,
            tapX = 200f,
            tapY = 600f,
            viewportWidth = vw,
            viewportHeight = vh,
            maxScale = 5f,
        )
        assertEquals(1f, reset.scale, 1e-4f)
        assertEquals(0f, reset.offsetX, 1e-4f)
        assertEquals(0f, reset.offsetY, 1e-4f)
        assertFalse(reset.isZoomed)
    }

    @Test
    fun visibleNormalizedRectAndExifMappingCoverAllOrientations() {
        // At 2x centered, visible rect without padding is [0.25..0.75, 0.25..0.75]
        val rect = PhotoZoomMath.visibleNormalizedRect(
            transform = PhotoZoomMath.ZoomTransform(2f, 0f, 0f),
            viewportWidth = 1000f,
            viewportHeight = 800f,
            paddingFraction = 0f,
        )
        assertEquals(0.25f, rect.left, 1e-4f)
        assertEquals(0.75f, rect.right, 1e-4f)
        assertEquals(0.25f, rect.top, 1e-4f)
        assertEquals(0.75f, rect.bottom, 1e-4f)

        // Top-right display quadrant [0.5..1.0, 0.0..0.5] under EXIF ROTATE_90 (6) on 4000x3000 raw:
        // Raw top-left (0,0) displays at top-right (1,0), so display top-right comes from raw top-left!
        val topRight = PhotoZoomMath.NormalizedRect(0.5f, 0.0f, 1.0f, 0.5f)
        val raw90 = PhotoZoomMath.mapDisplayRectToRawPixels(topRight, 4000, 3000, exifOrientation = 6)
        assertEquals(0, raw90.left)
        assertEquals(2000, raw90.right)
        assertEquals(0, raw90.top)
        assertEquals(1500, raw90.bottom)

        // Under ROTATE_270 (8): raw top-right (1,0) displays at top-left (0,0),
        // raw bottom-right (1,1) displays at top-right (1,0) -> display top-right comes from raw right-bottom!
        val raw270 = PhotoZoomMath.mapDisplayRectToRawPixels(topRight, 4000, 3000, exifOrientation = 8)
        assertEquals(2000, raw270.left)
        assertEquals(4000, raw270.right)
        assertEquals(1500, raw270.top)
        assertEquals(3000, raw270.bottom)

        // Under ROTATE_180 (3): display top-right comes from raw bottom-left!
        val raw180 = PhotoZoomMath.mapDisplayRectToRawPixels(topRight, 4000, 3000, exifOrientation = 3)
        assertEquals(0, raw180.left)
        assertEquals(2000, raw180.right)
        assertEquals(1500, raw180.top)
        assertEquals(3000, raw180.bottom)

        // Sample size stays power of 2
        assertEquals(1, PhotoZoomMath.computeRegionSampleSize(1800, 1200, 2048))
        assertEquals(2, PhotoZoomMath.computeRegionSampleSize(4096, 3000, 2048))
        assertEquals(4, PhotoZoomMath.computeRegionSampleSize(8192, 6000, 2048))
    }
}
