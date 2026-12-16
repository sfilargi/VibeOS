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
     * Returns true when switching from {@code prev} to {@code next} must reopen the camera
     * session rather than adjusting SAT zoom on the open session.
     *
     * <p>In particular, if a non-SAT fallback opened a dedicated ultra-wide camera ID
     * ({@code separateUltraWideSession == true}), switching back to {@link #MAIN} must reopen
     * even though {@code 1.0f} lies inside the ultra-wide sensor's {@code [1.0, maxZoom]} range.
     */
    public static boolean shouldReopenOnLensChange(
            CameraLens prev,
            CameraLens next,
            float minZoom,
            float maxZoom,
            boolean separateUltraWideSession) {
        if (prev == null || next == null) {
            return true;
        }
        if (prev.frontFacing != next.frontFacing) {
            return true;
        }
        if (separateUltraWideSession && prev != next) {
            return true;
        }
        float targetZoom = next.zoomRatio;
        return targetZoom < minZoom - 0.05f || targetZoom > maxZoom + 0.05f;
    }
}
