// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Real physical camera lenses exposed to the user.
 *
 * <p>Per RamsOS DESIGN-RULES.md and Camera.kt, lenses are named by the physical lenses the
 * device actually has (Main, Wide, Front on OnePlus 15R macan) — never synthetic digital
 * zoom presets.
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
     * Returns the ordered list of available physical lenses on the current hardware.
     * Guarantees at least one lens is returned if any camera is reported.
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
        if (result.isEmpty()) {
            result.add(MAIN);
        }
        return Collections.unmodifiableList(result);
    }

    /** Returns the verified OnePlus 15R (macan) physical lens list: Main, Wide, Front. */
    public static List<CameraLens> macanLenses() {
        return availableLenses(true, true, true);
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
            float minZoom,
            float maxZoom) {
        if (prev == null || next == null) {
            return true;
        }
        if (prev.frontFacing != next.frontFacing) {
            return true;
        }
        float targetZoom = next.zoomRatio;
        return targetZoom < minZoom - 0.05f || targetZoom > maxZoom + 0.05f;
    }
}
