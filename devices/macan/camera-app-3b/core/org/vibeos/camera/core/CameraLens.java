// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Real physical camera lenses exposed to the user.
 *
 * <p>Per RamsOS DESIGN-RULES.md and Camera.kt, lenses are named by the physical lenses the
 * device actually reports through CameraUnit SDK — never synthetic digital zoom presets and
 * never pre-seeded macan defaults.
 */
public enum CameraLens {
    MAIN("Main", false, 1.0f, true),
    WIDE("Wide", false, CameraMode.MACAN_SAT_MIN_ZOOM, true),
    FRONT("Front", true, 1.0f, false);

    public static final String EXTRA_USE_FRONT_CAMERA = "android.intent.extra.USE_FRONT_CAMERA";
    public static final String EXTRA_ASSISTANT_USE_FRONT_CAMERA =
            "com.google.assistant.extra.USE_FRONT_CAMERA";
    public static final String EXTRA_CAMERA_FACING = "android.intent.extras.CAMERA_FACING";
    public static final int CAMERA_FACING_BACK = 0;
    public static final int CAMERA_FACING_FRONT = 1;

    /** Runtime-discovered lens descriptor returned by CameraUnit SDK capability probing. */
    public static final class DetectedLens {
        public final CameraLens lens;
        public final boolean hasLight;
        public final float zoomRatio;

        public DetectedLens(CameraLens lens, boolean hasLight, float zoomRatio) {
            this.lens = Objects.requireNonNull(lens, "lens");
            this.hasLight = hasLight;
            this.zoomRatio = zoomRatio;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof DetectedLens)) {
                return false;
            }
            DetectedLens other = (DetectedLens) o;
            return lens == other.lens
                    && hasLight == other.hasLight
                    && Float.compare(zoomRatio, other.zoomRatio) == 0;
        }

        @Override
        public int hashCode() {
            return Objects.hash(lens, hasLight, zoomRatio);
        }

        @Override
        public String toString() {
            return lens.label + "(light=" + hasLight + ",zoom=" + zoomRatio + ")";
        }
    }

    public final String label;
    public final boolean frontFacing;
    public final float zoomRatio;
    public final boolean defaultHasLight;

    CameraLens(String label, boolean frontFacing, float zoomRatio, boolean defaultHasLight) {
        this.label = label;
        this.frontFacing = frontFacing;
        this.zoomRatio = zoomRatio;
        this.defaultHasLight = defaultHasLight;
    }

    /**
     * Returns the ordered list of available physical lenses reported by the hardware.
     * Returns an empty list if no cameras are reported (never fabricates a phantom lens).
     */
    public static List<CameraLens> availableLenses(
            boolean hasRearMain, boolean hasRearWide, boolean hasFront) {
        List<CameraLens> result = new ArrayList<>(3);
        if (hasRearMain) {
            result.add(MAIN);
        }
        if (hasRearWide) {
            result.add(WIDE);
        }
        if (hasFront) {
            result.add(FRONT);
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Derives the physical lens list, flash availability, and wide zoom ratio from CameraUnit
     * SDK's {@code getAllSupportCameraType()} and {@code CameraDeviceInfoInterface} metadata.
     */
    public static List<DetectedLens> discoverFromSdk(
            List<String> supportedCameraTypes,
            boolean rearHasFlash,
            boolean frontHasFlash,
            float rearMinZoom) {
        if (supportedCameraTypes == null || supportedCameraTypes.isEmpty()) {
            return Collections.emptyList();
        }
        boolean hasRearMain = supportedCameraTypes.contains(CameraMode.CAMERA_TYPE_REAR_MAIN)
                || supportedCameraTypes.contains(CameraMode.CAMERA_TYPE_REAR_SAT);
        boolean validWideZoom = !Float.isNaN(rearMinZoom)
                && !Float.isInfinite(rearMinZoom)
                && rearMinZoom > 0.0f
                && rearMinZoom < 0.9f;
        boolean hasRearWide = supportedCameraTypes.contains(CameraMode.CAMERA_TYPE_REAR_WIDE)
                || (hasRearMain && validWideZoom);
        boolean hasFront = supportedCameraTypes.contains(CameraMode.CAMERA_TYPE_FRONT_MAIN);

        List<DetectedLens> result = new ArrayList<>(3);
        if (hasRearMain) {
            result.add(new DetectedLens(MAIN, rearHasFlash, 1.0f));
        }
        if (hasRearWide) {
            float wideZoom = validWideZoom ? rearMinZoom : WIDE.zoomRatio;
            result.add(new DetectedLens(WIDE, rearHasFlash, wideZoom));
        }
        if (hasFront) {
            result.add(new DetectedLens(FRONT, frontHasFlash, 1.0f));
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Resolves whether a camera launch intent requests the front/selfie camera, matching stock
     * {@code OplusCamera} ({@code CameraEntry}) and Plus Key {@code Actions.launchCamera()}.
     */
    public static boolean isFrontCameraRequested(
            boolean useFrontExtra, boolean assistantUseFrontExtra, int cameraFacingExtra) {
        return useFrontExtra
                || assistantUseFrontExtra
                || cameraFacingExtra == CAMERA_FACING_FRONT;
    }

    /** Returns the index of {@code target} in {@code lenses}, or 0 if not present. */
    public static int selectLensIndex(List<CameraLens> lenses, CameraLens target) {
        if (lenses == null || lenses.isEmpty() || target == null) {
            return 0;
        }
        for (int i = 0; i < lenses.size(); i++) {
            if (lenses.get(i) == target) {
                return i;
            }
        }
        return 0;
    }

    /**
     * Returns true when switching from {@code prev} to {@code next} must reopen the camera
     * session rather than adjusting SAT zoom on the open session.
     */
    public static boolean shouldReopenOnLensChange(
            CameraLens prev,
            CameraLens next,
            float targetZoom,
            float minZoom,
            float maxZoom) {
        if (prev == null || next == null) {
            return true;
        }
        if (prev.frontFacing != next.frontFacing) {
            return true;
        }
        return targetZoom < minZoom - 0.05f || targetZoom > maxZoom + 0.05f;
    }

    public static boolean shouldReopenOnLensChange(
            CameraLens prev,
            CameraLens next,
            float minZoom,
            float maxZoom) {
        return shouldReopenOnLensChange(
                prev, next, next != null ? next.zoomRatio : 1.0f, minZoom, maxZoom);
    }
}
