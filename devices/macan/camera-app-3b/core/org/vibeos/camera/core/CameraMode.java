// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

/**
 * Shooting modes supported by VibeOS Camera on OnePlus 15R (macan), mapped directly
 * to stock {@code com.oplus.camera.unit.sdk} mode names, camera types, HAL operating
 * modes, and zoom presets from {@code /odm/etc/camera/config/camera_unit_config} and
 * {@code oplus_camera_config.json}.
 */
public enum CameraMode {
    PHOTO("photo_mode", "rear_sat", "front_main", 0x8001, true, false),
    NIGHT("night_mode", "rear_sat", "front_main", 0x8019, true, false),
    PORTRAIT("portrait_mode", "rear_sat", "front_main", 0x8011, true, false),
    VIDEO("video_mode", "rear_sat", "front_main", 0x800b, true, true),
    PRO("professional_mode", "rear_main", null, 0x8009, false, false);

    public static final String CAMERA_TYPE_REAR_SAT = "rear_sat";
    public static final String CAMERA_TYPE_REAR_MAIN = "rear_main";
    public static final String CAMERA_TYPE_REAR_WIDE = "rear_wide";
    public static final String CAMERA_TYPE_FRONT_MAIN = "front_main";

    /** Stock macan rear SAT zoom range bounds from oplus_camera_config.json. */
    public static final float MACAN_SAT_MIN_ZOOM = 0.6f;
    public static final float MACAN_SAT_MAX_PHOTO_ZOOM = 10.0f;
    public static final float MACAN_SAT_MAX_VIDEO_ZOOM = 6.0f;
    public static final float MACAN_PORTRAIT_MAX_ZOOM = 2.0f;

    private static final float[] SAT_ZOOM_PRESETS = {0.6f, 1.0f, 2.0f, 5.0f};
    private static final float[] PORTRAIT_REAR_ZOOM_PRESETS = {1.0f, 2.0f};
    private static final float[] PRO_LENS_PRESETS = {0.6f, 1.0f};
    private static final float[] SINGLE_ZOOM_PRESETS = {1.0f};

    public final String sdkModeName;
    public final String rearCameraType;
    public final String frontCameraType;
    public final int defaultOpMode;
    public final boolean supportsFrontCamera;
    public final boolean isVideo;

    CameraMode(
            String sdkModeName,
            String rearCameraType,
            String frontCameraType,
            int defaultOpMode,
            boolean supportsFrontCamera,
            boolean isVideo) {
        this.sdkModeName = sdkModeName;
        this.rearCameraType = rearCameraType;
        this.frontCameraType = frontCameraType;
        this.defaultOpMode = defaultOpMode;
        this.supportsFrontCamera = supportsFrontCamera;
        this.isVideo = isVideo;
    }

    /** Returns the SDK camera type string for the requested facing and Pro lens choice. */
    public String cameraTypeFor(boolean frontFacing, boolean proUltraWide) {
        if (frontFacing && supportsFrontCamera && frontCameraType != null) {
            return frontCameraType;
        }
        if (this == PRO && proUltraWide) {
            return CAMERA_TYPE_REAR_WIDE;
        }
        return rearCameraType;
    }

    /** Returns the quick-tap zoom presets for this mode and facing. */
    public float[] zoomPresets(boolean frontFacing) {
        if (frontFacing) {
            return SINGLE_ZOOM_PRESETS.clone();
        }
        switch (this) {
            case PHOTO:
            case NIGHT:
            case VIDEO:
                return SAT_ZOOM_PRESETS.clone();
            case PORTRAIT:
                return PORTRAIT_REAR_ZOOM_PRESETS.clone();
            case PRO:
                return PRO_LENS_PRESETS.clone();
            default:
                return SINGLE_ZOOM_PRESETS.clone();
        }
    }

    /** Minimum zoom ratio allowed in this mode. */
    public float minZoom(boolean frontFacing) {
        if (frontFacing || this == PORTRAIT || this == PRO) {
            return 1.0f;
        }
        return MACAN_SAT_MIN_ZOOM;
    }

    /** Maximum zoom ratio allowed in this mode. */
    public float maxZoom(boolean frontFacing) {
        if (frontFacing || this == PRO) {
            return 1.0f;
        }
        if (this == PORTRAIT) {
            return MACAN_PORTRAIT_MAX_ZOOM;
        }
        return isVideo ? MACAN_SAT_MAX_VIDEO_ZOOM : MACAN_SAT_MAX_PHOTO_ZOOM;
    }

    /** Whether this mode uses APS pre-collect EV list (CMD_PRE_EVLIST). */
    public boolean supportsPreEvList() {
        return this == PHOTO || this == NIGHT || this == PORTRAIT;
    }
}
