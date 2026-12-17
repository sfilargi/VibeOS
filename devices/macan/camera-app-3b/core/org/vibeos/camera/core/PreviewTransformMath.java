// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

/**
 * Pure-Java geometry, buffer-transform, JPEG-orientation, and stream-size selection math
 * for VibeOS Camera (shared between the app and host JUnit tests).
 */
public final class PreviewTransformMath {

    // Mirror of android.view.SurfaceControl.BUFFER_TRANSFORM_* constants.
    public static final int TRANSFORM_IDENTITY = 0x00;
    public static final int TRANSFORM_MIRROR_HORIZONTAL = 0x01;
    public static final int TRANSFORM_MIRROR_VERTICAL = 0x02;
    public static final int TRANSFORM_ROTATE_180 = 0x03;
    public static final int TRANSFORM_ROTATE_90 = 0x04;
    public static final int TRANSFORM_MIRROR_HORIZONTAL_ROTATE_90 = 0x05;
    public static final int TRANSFORM_MIRROR_VERTICAL_ROTATE_90 = 0x06;
    public static final int TRANSFORM_ROTATE_270 = 0x07;

    /** Simple immutable integer dimensions (avoids android.util.Size in host tests). */
    public static final class Dim {
        public final int width;
        public final int height;

        public Dim(int width, int height) {
            this.width = width;
            this.height = height;
        }

        public long area() {
            return (long) width * (long) height;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Dim)) {
                return false;
            }
            Dim other = (Dim) o;
            return width == other.width && height == other.height;
        }

        @Override
        public int hashCode() {
            return width * 31 + height;
        }

        @Override
        public String toString() {
            return width + "x" + height;
        }
    }

    /** Positioning & uniform scaling of a rotated buffer inside a viewport (fit-center). */
    public static final class FitLayout {
        public final float scaleX;
        public final float scaleY;
        public final float posX;
        public final float posY;
        public final int displayWidth;
        public final int displayHeight;

        public FitLayout(
                float scaleX,
                float scaleY,
                float posX,
                float posY,
                int displayWidth,
                int displayHeight) {
            this.scaleX = scaleX;
            this.scaleY = scaleY;
            this.posX = posX;
            this.posY = posY;
            this.displayWidth = displayWidth;
            this.displayHeight = displayHeight;
        }
    }

    private PreviewTransformMath() {}

    /**
     * Computes the {@code SurfaceControl.BUFFER_TRANSFORM_*} bitmask to orient a camera
     * sensor {@code HardwareBuffer} upright for the current display rotation, mirroring
     * horizontally for front-facing cameras so the viewfinder acts as a mirror.
     *
     * @param sensorOrientation camera {@code SENSOR_ORIENTATION} (0, 90, 180, 270)
     * @param displayRotationDegrees display rotation in degrees (0, 90, 180, 270)
     * @param frontFacing true for front camera
     */
    public static int computeBufferTransform(
            int sensorOrientation, int displayRotationDegrees, boolean frontFacing) {
        int cwRotation;
        if (frontFacing) {
            // Front camera buffer is first rotated to match display, then mirrored horizontally.
            // SurfaceControl applies flip BEFORE rotate-90 in NATIVE_WINDOW_TRANSFORM_*:
            // FLIP_H | ROT_90 == mirror-horizontal in post-rotated space when combined with
            // sensorOrientation 270 at display 0:
            // Buffer (landscape, top at left edge) rotated 270 CW puts top at top, then mirror H.
            // In SurfaceControl order (flip first, then rotate):
            //   flipV -> rotate 90 == rotate 90 -> flipH (wait: verify per-angle below!)
            cwRotation = (sensorOrientation + displayRotationDegrees) % 360;
            cwRotation = ((cwRotation % 360) + 360) % 360;
            // Let's apply exact group algebra: M_H * R(theta) in screen space (y down, x right):
            // SurfaceControl bitmask applies: H-flip (bit 0), V-flip (bit 1), then 90 CW (bit 2).
            // R(0)   -> M_H * R(0)   = FLIP_H                      (0x01)
            // R(90)  -> M_H * R(90)  = R(90) * FLIP_V              (0x06 = FLIP_V | ROT_90)
            // R(180) -> M_H * R(180) = FLIP_V                      (0x02)
            // R(270) -> M_H * R(270) = R(90) * FLIP_H              (0x05 = FLIP_H | ROT_90)
            switch (cwRotation) {
                case 0:
                    return TRANSFORM_MIRROR_HORIZONTAL;
                case 90:
                    return TRANSFORM_MIRROR_VERTICAL_ROTATE_90;
                case 180:
                    return TRANSFORM_MIRROR_VERTICAL;
                case 270:
                    return TRANSFORM_MIRROR_HORIZONTAL_ROTATE_90;
                default:
                    return TRANSFORM_MIRROR_HORIZONTAL;
            }
        } else {
            cwRotation = ((sensorOrientation - displayRotationDegrees) % 360 + 360) % 360;
            switch (cwRotation) {
                case 0:
                    return TRANSFORM_IDENTITY;
                case 90:
                    return TRANSFORM_ROTATE_90;
                case 180:
                    return TRANSFORM_ROTATE_180;
                case 270:
                    return TRANSFORM_ROTATE_270;
                default:
                    return TRANSFORM_IDENTITY;
            }
        }
    }

    /** Returns true if the transform swaps buffer width and height (90 or 270 degree rotation). */
    public static boolean swapsDimensions(int bufferTransform) {
        return (bufferTransform & TRANSFORM_ROTATE_90) != 0;
    }

    /**
     * Computes fit-center scale and offset for placing a buffer of {@code (bufW, bufH)} with
     * {@code bufferTransform} inside a container of {@code (viewW, viewH)}.
     */
    public static FitLayout computeFitLayout(
            int bufW, int bufH, int viewW, int viewH, int bufferTransform) {
        if (bufW <= 0 || bufH <= 0 || viewW <= 0 || viewH <= 0) {
            return new FitLayout(1f, 1f, 0f, 0f, Math.max(1, viewW), Math.max(1, viewH));
        }
        boolean swapped = swapsDimensions(bufferTransform);
        int orientedW = swapped ? bufH : bufW;
        int orientedH = swapped ? bufW : bufH;

        float scale = Math.min((float) viewW / orientedW, (float) viewH / orientedH);
        int dispW = Math.round(orientedW * scale);
        int dispH = Math.round(orientedH * scale);
        float posX = (viewW - dispW) * 0.5f;
        float posY = (viewH - dispH) * 0.5f;
        return new FitLayout(scale, scale, posX, posY, dispW, dispH);
    }

    /**
     * Standard Android Camera2 JPEG orientation calculation from sensor orientation and
     * device orientation degrees (0, 90, 180, 270).
     */
    public static int computeJpegOrientation(
            int sensorOrientation, int deviceOrientationDegrees, boolean frontFacing) {
        int device = ModeConfigBuilder.normalizeOrientation(deviceOrientationDegrees);
        if (frontFacing) {
            return (sensorOrientation - device + 360) % 360;
        }
        return (sensorOrientation + device) % 360;
    }

    /**
     * Selects the best preview size matching the target aspect ratio (width/height, landscape)
     * without exceeding {@code maxWidth x maxHeight}. Returns {@code null} when no valid
     * candidate is supplied by the camera device (never fabricates hardcoded dimensions).
     */
    public static Dim chooseBestPreviewSize(
            Dim[] candidates, double targetAspect, int maxWidth, int maxHeight) {
        if (candidates == null || candidates.length == 0) {
            return null;
        }
        Dim bestMatch = null;
        for (Dim d : candidates) {
            if (d == null || d.width <= 0 || d.height <= 0
                    || d.width > maxWidth || d.height > maxHeight) {
                continue;
            }
            double ratio = (double) d.width / (double) d.height;
            if (Math.abs(ratio - targetAspect) <= 0.03) {
                if (bestMatch == null || d.area() > bestMatch.area()) {
                    bestMatch = d;
                }
            }
        }
        if (bestMatch != null) {
            return bestMatch;
        }
        Dim closest = null;
        double bestDiff = Double.MAX_VALUE;
        for (Dim d : candidates) {
            if (d == null || d.width <= 0 || d.height <= 0
                    || d.width > maxWidth || d.height > maxHeight) {
                continue;
            }
            double diff = Math.abs(((double) d.width / (double) d.height) - targetAspect);
            if (closest == null
                    || diff < bestDiff
                    || (Math.abs(diff - bestDiff) < 0.001 && d.area() > closest.area())) {
                bestDiff = diff;
                closest = d;
            }
        }
        if (closest != null) {
            return closest;
        }
        // All candidates exceeded maxWidth/maxHeight; pick the smallest valid reported candidate.
        Dim smallest = null;
        for (Dim d : candidates) {
            if (d == null || d.width <= 0 || d.height <= 0) {
                continue;
            }
            if (smallest == null || d.area() < smallest.area()) {
                smallest = d;
            }
        }
        return smallest;
    }

    /**
     * Selects the largest still capture size matching the target aspect ratio from hardware
     * candidates. Returns {@code null} when no valid candidate is supplied.
     */
    public static Dim chooseBestPictureSize(Dim[] candidates, double targetAspect) {
        if (candidates == null || candidates.length == 0) {
            return null;
        }
        Dim best = null;
        for (Dim d : candidates) {
            if (d == null || d.width <= 0 || d.height <= 0) {
                continue;
            }
            double ratio = (double) d.width / (double) d.height;
            if (Math.abs(ratio - targetAspect) <= 0.03) {
                if (best == null || d.area() > best.area()) {
                    best = d;
                }
            }
        }
        if (best != null) {
            return best;
        }
        Dim largest = null;
        for (Dim d : candidates) {
            if (d == null || d.width <= 0 || d.height <= 0) {
                continue;
            }
            if (largest == null || d.area() > largest.area()) {
                largest = d;
            }
        }
        return largest;
    }

    /**
     * Selects the best video recording size from SDK/hardware candidates: largest 16:9 size
     * within the requested resolution tier (4K up to 3840x2160, or FHD up to 1920x1080),
     * falling back to the largest within-cap candidate or smallest reported candidate.
     * Returns {@code null} when no valid candidate is supplied.
     */
    public static Dim chooseBestVideoSize(Dim[] candidates, boolean prefer4k) {
        if (candidates == null || candidates.length == 0) {
            return null;
        }
        int maxW = prefer4k ? 3840 : 1920;
        int maxH = prefer4k ? 2160 : 1080;
        double targetAspect = 16.0 / 9.0;

        Dim best16x9 = null;
        Dim bestWithinCap = null;
        Dim smallest = null;
        for (Dim d : candidates) {
            if (d == null || d.width <= 0 || d.height <= 0) {
                continue;
            }
            if (smallest == null || d.area() < smallest.area()) {
                smallest = d;
            }
            if (d.width <= maxW && d.height <= maxH) {
                if (bestWithinCap == null || d.area() > bestWithinCap.area()) {
                    bestWithinCap = d;
                }
                double ratio = (double) d.width / (double) d.height;
                if (Math.abs(ratio - targetAspect) <= 0.03) {
                    if (best16x9 == null || d.area() > best16x9.area()) {
                        best16x9 = d;
                    }
                }
            }
        }
        if (best16x9 != null) {
            return best16x9;
        }
        return bestWithinCap != null ? bestWithinCap : smallest;
    }
}
