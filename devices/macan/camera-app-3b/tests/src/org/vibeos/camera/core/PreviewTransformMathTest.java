// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PreviewTransformMathTest {

    @Test
    public void rearBufferTransformsForAllDisplayRotations() {
        // Rear sensorOrientation = 90
        assertEquals(
                PreviewTransformMath.TRANSFORM_ROTATE_90,
                PreviewTransformMath.computeBufferTransform(90, 0, false));
        assertEquals(
                PreviewTransformMath.TRANSFORM_IDENTITY,
                PreviewTransformMath.computeBufferTransform(90, 90, false));
        assertEquals(
                PreviewTransformMath.TRANSFORM_ROTATE_270,
                PreviewTransformMath.computeBufferTransform(90, 180, false));
        assertEquals(
                PreviewTransformMath.TRANSFORM_ROTATE_180,
                PreviewTransformMath.computeBufferTransform(90, 270, false));
    }

    @Test
    public void frontBufferTransformsMirrorAndOrientCorrectly() {
        // Front sensorOrientation = 270
        assertEquals(
                PreviewTransformMath.TRANSFORM_MIRROR_HORIZONTAL_ROTATE_90,
                PreviewTransformMath.computeBufferTransform(270, 0, true));
        assertEquals(
                PreviewTransformMath.TRANSFORM_MIRROR_HORIZONTAL,
                PreviewTransformMath.computeBufferTransform(270, 90, true));
        assertEquals(
                PreviewTransformMath.TRANSFORM_MIRROR_VERTICAL_ROTATE_90,
                PreviewTransformMath.computeBufferTransform(270, 180, true));
        assertEquals(
                PreviewTransformMath.TRANSFORM_MIRROR_VERTICAL,
                PreviewTransformMath.computeBufferTransform(270, 270, true));
    }

    @Test
    public void fitLayoutCentersRotated4x3PreviewInTallScreen() {
        // Landscape 1440x1080 buffer rotated 90 deg -> 1080x1440 inside 1272x2800 screen.
        assertTrue(PreviewTransformMath.swapsDimensions(PreviewTransformMath.TRANSFORM_ROTATE_90));
        assertFalse(PreviewTransformMath.swapsDimensions(PreviewTransformMath.TRANSFORM_IDENTITY));

        PreviewTransformMath.FitLayout layout = PreviewTransformMath.computeFitLayout(
                1440, 1080, 1272, 2800, PreviewTransformMath.TRANSFORM_ROTATE_90);
        assertEquals(1272, layout.displayWidth);
        assertEquals(1696, layout.displayHeight);
        assertEquals(0f, layout.posX, 0.5f);
        assertEquals((2800 - 1696) / 2f, layout.posY, 0.5f);
    }

    @Test
    public void jpegOrientationRearAndFront() {
        // Portrait (device 0): rear 90 -> 90, front 270 -> 270
        assertEquals(90, PreviewTransformMath.computeJpegOrientation(90, 0, false));
        assertEquals(270, PreviewTransformMath.computeJpegOrientation(270, 0, true));
        // Landscape (device 90): rear -> 180, front -> 180
        assertEquals(180, PreviewTransformMath.computeJpegOrientation(90, 90, false));
        assertEquals(180, PreviewTransformMath.computeJpegOrientation(270, 90, true));
        // Landscape reverse (device 270): rear -> 0, front -> 0
        assertEquals(0, PreviewTransformMath.computeJpegOrientation(90, 270, false));
        assertEquals(0, PreviewTransformMath.computeJpegOrientation(270, 270, true));
    }

    @Test
    public void sizeSelectionMatchesMacanDefaults() {
        PreviewTransformMath.Dim[] previewCandidates = {
            new PreviewTransformMath.Dim(4096, 3072),
            new PreviewTransformMath.Dim(1920, 1080),
            new PreviewTransformMath.Dim(1440, 1080),
            new PreviewTransformMath.Dim(1280, 720),
        };
        assertEquals(
                new PreviewTransformMath.Dim(1440, 1080),
                PreviewTransformMath.chooseBestPreviewSize(previewCandidates, 4.0 / 3.0, 1920, 1440));
        assertEquals(
                new PreviewTransformMath.Dim(1920, 1080),
                PreviewTransformMath.chooseBestPreviewSize(previewCandidates, 16.0 / 9.0, 1920, 1440));

        PreviewTransformMath.Dim[] picCandidates = {
            new PreviewTransformMath.Dim(4096, 3072),
            new PreviewTransformMath.Dim(4096, 2304),
            new PreviewTransformMath.Dim(3264, 2448),
        };
        assertEquals(
                new PreviewTransformMath.Dim(4096, 3072),
                PreviewTransformMath.chooseBestPictureSize(picCandidates, 4.0 / 3.0));

        // Video size selection from SDK candidates (4K vs 1080p, no hardcoded fallback).
        PreviewTransformMath.Dim[] videoCandidates = {
            new PreviewTransformMath.Dim(4000, 3000),
            new PreviewTransformMath.Dim(3840, 2160),
            new PreviewTransformMath.Dim(1920, 1080),
            new PreviewTransformMath.Dim(1280, 720),
        };
        assertEquals(
                new PreviewTransformMath.Dim(1920, 1080),
                PreviewTransformMath.chooseBestVideoSize(videoCandidates, false));
        assertEquals(
                new PreviewTransformMath.Dim(3840, 2160),
                PreviewTransformMath.chooseBestVideoSize(videoCandidates, true));
        // If 4K is requested on front camera where SDK only lists 1080p/720p, selects 1080p.
        PreviewTransformMath.Dim[] frontVideo = {
            new PreviewTransformMath.Dim(1920, 1080),
            new PreviewTransformMath.Dim(1280, 720),
        };
        assertEquals(
                new PreviewTransformMath.Dim(1920, 1080),
                PreviewTransformMath.chooseBestVideoSize(frontVideo, true));

        // Empty/null candidate arrays return null instead of fabricating hardcoded sizes.
        assertNull(PreviewTransformMath.chooseBestPreviewSize(null, 4.0 / 3.0, 1920, 1440));
        assertNull(PreviewTransformMath.chooseBestPreviewSize(
                new PreviewTransformMath.Dim[0], 4.0 / 3.0, 1920, 1440));
        assertNull(PreviewTransformMath.chooseBestPictureSize(null, 4.0 / 3.0));
        assertNull(PreviewTransformMath.chooseBestPictureSize(
                new PreviewTransformMath.Dim[0], 4.0 / 3.0));
        assertNull(PreviewTransformMath.chooseBestVideoSize(null, false));
        assertNull(PreviewTransformMath.chooseBestVideoSize(
                new PreviewTransformMath.Dim[0], false));
    }
}
