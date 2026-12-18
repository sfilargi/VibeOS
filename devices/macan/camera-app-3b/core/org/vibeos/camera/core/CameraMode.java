// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

/**
 * Shooting modes supported by VibeOS Camera, mapped directly to stock
 * {@code com.oplus.camera.unit.sdk} mode names, camera types, and HAL operating modes.
 *
 * <p>Zoom bounds and stream resolutions are queried at runtime from
 * {@code CameraDeviceInfoInterface} / {@code CameraCharacteristics} rather than hardcoded here.
 */
public enum CameraMode {
    PHOTO("common", "photo_mode", "rear_sat", "front_main", 0x8001, true, false),
    NIGHT("night", "night_mode", "rear_sat", "front_main", 0x8019, true, false),
    PORTRAIT("portrait", "portrait_mode", "rear_sat", "front_main", 0x8011, true, false),
    VIDEO("video", "video_mode", "rear_sat", "front_main", 0x800b, true, true),
    PRO("professional", "professional_mode", "rear_main", null, 0x8009, false, false);

    public static final String CAMERA_TYPE_REAR_SAT = "rear_sat";
    public static final String CAMERA_TYPE_REAR_MAIN = "rear_main";
    public static final String CAMERA_TYPE_REAR_WIDE = "rear_wide";
    public static final String CAMERA_TYPE_FRONT_MAIN = "front_main";

    /**
     * Stock OplusCamera's own mode name (its {@code getCameraMode()}), which stock maps to
     * {@link #sdkModeName} in {@code com.oplus.camera.c6.c()}. Camera config lists such as
     * {@code com.oplus.camera.preview.hdr.cap.mode.value} are keyed by this name.
     */
    public final String appModeName;
    public final String sdkModeName;
    public final String rearCameraType;
    public final String frontCameraType;
    public final int defaultOpMode;
    public final boolean supportsFrontCamera;
    public final boolean isVideo;

    CameraMode(
            String appModeName,
            String sdkModeName,
            String rearCameraType,
            String frontCameraType,
            int defaultOpMode,
            boolean supportsFrontCamera,
            boolean isVideo) {
        this.appModeName = appModeName;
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

    /** Whether this mode uses APS pre-collect EV list (CMD_PRE_EVLIST). */
    public boolean supportsPreEvList() {
        return this == PHOTO || this == NIGHT || this == PORTRAIT;
    }
}
