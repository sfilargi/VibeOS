// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-Java builder of stock {@code com.oplus.camera.unit.sdk} session-configure and
 * preview parameter maps matching {@code camera_unit_config}, {@code UConfigureKeys},
 * {@code UPreviewKeys}, {@code PhotoMode}, {@code NightMode}, {@code PortraitMode},
 * {@code VideoMode}, and {@code ProfessionalMode}.
 */
public final class ModeConfigBuilder {

    // ---- Stock SDK UConfigureKeys ----
    public static final String KEY_IS_FROM_MAIN_MENU = "com.oplus.camera.is.from.main.menu";
    public static final String KEY_CONFIGURE_SIZE_RATIO_TYPE = "com.oplus.size.ratio.type";
    public static final String KEY_CUSTOM_ZOOM_RATIO = "com.oplus.original.zoomRatio";
    public static final String KEY_ULTRA_HDR_ENABLE = "com.oplus.feature.ultra.hdr.enable";
    public static final String KEY_PORTRAIT_BODY_TYPE = "com.oplus.portrait.body.type";
    public static final String KEY_PORTRAIT_BOKEH_TYPE = "com.oplus.portrait.bokeh.type";
    public static final String KEY_VIDEO_FPS = "com.oplus.configure.video.fps";
    public static final String KEY_VIDEO_STABILIZATION = "com.oplus.configure.video.stabilization";
    public static final String KEY_LIGHT_SENSOR_LUX = "com.oplus.light.sensor.lux";

    // ---- Stock SDK UPreviewKeys ----
    public static final String KEY_ZOOM_RATIO = "com.oplus.preview.zoom.ratio";
    public static final String KEY_FLASH_MODE = "com.oplus.preview.flash.mode";
    public static final String KEY_HDR_MODE = "com.oplus.preview.capture.hdrMode";
    public static final String KEY_BLUR_LEVEL = "com.oplus.bokeh.level";
    public static final String KEY_DEVICE_ORIENTATION = "com.oplus.device.orientation";

    // ---- Stock value strings ----
    public static final String VALUE_ON = "on";
    public static final String VALUE_OFF = "off";
    public static final String VALUE_AUTO = "auto";
    public static final String VALUE_FLASH_TORCH = "torch";

    public static final String PORTRAIT_BODY_FULL = "full_body";
    public static final String PORTRAIT_BODY_HALF = "half_body";
    public static final String PORTRAIT_BOKEH_SINGLE = "single_bokeh";

    public static final String VIDEO_FPS_30 = "video_30fps";
    public static final String VIDEO_FPS_60 = "video_60fps";
    public static final String VIDEO_STAB_STANDARD = "video_stabilization";
    public static final String VIDEO_STAB_SUPER = "super_stabilization";
    public static final String VIDEO_STAB_SUPER_FRONT = "super_stabilization_front";

    /** Stock blur slider defaults from CameraConstant.java. */
    public static final int DEFAULT_BLUR_INDEX = 60;
    public static final int MIN_BLUR_INDEX = 1;
    public static final int MAX_BLUR_INDEX = 100;

    /** Stock size ratio types from SizeUtil.getSizeRatioType(). */
    public static final int RATIO_4_3 = 0;
    public static final int RATIO_16_9 = 1;
    public static final int RATIO_1_1 = 2;

    /** Snapshot of user-selectable mode options. */
    public static final class SessionOptions {
        public final CameraMode mode;
        public final boolean frontFacing;
        public final float zoomRatio;
        public final String flashMode;
        public final String hdrMode;
        public final boolean ultraHdrEnabled;
        public final int portraitBlurIndex;
        public final int videoFps;
        public final boolean video4k;
        public final boolean superEisEnabled;
        public final float ambientLux;
        public final int previewWidth;
        public final int previewHeight;

        public SessionOptions(
                CameraMode mode,
                boolean frontFacing,
                float zoomRatio,
                String flashMode,
                String hdrMode,
                boolean ultraHdrEnabled,
                int portraitBlurIndex,
                int videoFps,
                boolean video4k,
                boolean superEisEnabled,
                float ambientLux,
                int previewWidth,
                int previewHeight) {
            this.mode = mode;
            this.frontFacing = frontFacing;
            this.zoomRatio = zoomRatio;
            this.flashMode = flashMode != null ? flashMode : VALUE_OFF;
            this.hdrMode = hdrMode != null ? hdrMode : VALUE_AUTO;
            this.ultraHdrEnabled = ultraHdrEnabled;
            this.portraitBlurIndex = clampBlurIndex(portraitBlurIndex);
            this.videoFps = (videoFps == 60) ? 60 : 30;
            this.video4k = video4k && !frontFacing && !superEisEnabled;
            this.superEisEnabled = superEisEnabled;
            this.ambientLux = ambientLux;
            this.previewWidth = previewWidth;
            this.previewHeight = previewHeight;
        }
    }

    private ModeConfigBuilder() {}

    /**
     * Computes stock {@code SizeUtil.getSizeRatioType(w, h)} for {@code com.oplus.size.ratio.type}.
     */
    public static int computeSizeRatioType(int width, int height) {
        if (width <= 0 || height <= 0) {
            return RATIO_4_3;
        }
        int major = Math.max(width, height);
        int minor = Math.min(width, height);
        double ratio = (double) major / (double) minor;
        if (Math.abs(ratio - (4.0 / 3.0)) < 0.02) {
            return RATIO_4_3;
        }
        if (Math.abs(ratio - (16.0 / 9.0)) < 0.02) {
            return RATIO_16_9;
        }
        if (Math.abs(ratio - 1.0) < 0.02) {
            return RATIO_1_1;
        }
        return RATIO_4_3;
    }

    /** Clamps portrait blur index to stock range [1, 100]. */
    public static int clampBlurIndex(int index) {
        if (index < MIN_BLUR_INDEX) {
            return MIN_BLUR_INDEX;
        }
        if (index > MAX_BLUR_INDEX) {
            return MAX_BLUR_INDEX;
        }
        return index;
    }

    /**
     * Converts portrait blur index [1..100] to {@code com.oplus.bokeh.level} ({@code float[1]}),
     * matching stock {@code CameraConstant.BLUR_VALUE_INDEX_TO_ALGORITHM = 0.01}.
     */
    public static float[] blurLevelArray(int blurIndex) {
        return new float[] {clampBlurIndex(blurIndex) * 0.01f};
    }

    /**
     * Computes the expected HAL operating mode for the given session options, matching
     * {@code camera_unit_config} {@code mode_operation_mode} and {@code feature_operation_mode}.
     */
    public static int expectedHalOperationMode(SessionOptions opts) {
        switch (opts.mode) {
            case PHOTO:
                return 0x8001;
            case NIGHT:
                return 0x8019;
            case PORTRAIT:
                return opts.frontFacing ? 0x8026 : 0x8011;
            case VIDEO:
                if (opts.superEisEnabled) {
                    return opts.frontFacing ? 0x802B : 0x8028;
                }
                return opts.videoFps == 60 ? 0x8021 : 0x800b;
            case PRO:
                return 0x8009;
            default:
                return 0x8001;
        }
    }

    /**
     * Builds the session configure parameter map passed to
     * {@code SdkCameraDeviceConfig.Builder.setParameter(key, value)}.
     */
    public static Map<String, Object> buildConfigureParameters(SessionOptions opts) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put(KEY_IS_FROM_MAIN_MENU, Boolean.TRUE);
        params.put(
                KEY_CONFIGURE_SIZE_RATIO_TYPE,
                computeSizeRatioType(opts.previewWidth, opts.previewHeight));
        if (opts.ambientLux >= 0.0f) {
            params.put(KEY_LIGHT_SENSOR_LUX, opts.ambientLux);
        }

        float clampedZoom = clampZoom(opts.mode, opts.frontFacing, opts.zoomRatio);
        if (!opts.frontFacing && opts.mode != CameraMode.PRO) {
            params.put(KEY_CUSTOM_ZOOM_RATIO, clampedZoom);
        }

        switch (opts.mode) {
            case PHOTO:
                params.put(KEY_ULTRA_HDR_ENABLE, opts.ultraHdrEnabled ? VALUE_ON : VALUE_OFF);
                break;
            case PORTRAIT:
                if (opts.frontFacing) {
                    params.put(KEY_PORTRAIT_BOKEH_TYPE, PORTRAIT_BOKEH_SINGLE);
                } else {
                    String bodyType =
                            clampedZoom >= 1.5f ? PORTRAIT_BODY_HALF : PORTRAIT_BODY_FULL;
                    params.put(KEY_PORTRAIT_BODY_TYPE, bodyType);
                }
                break;
            case VIDEO:
                params.put(KEY_VIDEO_FPS, opts.videoFps == 60 ? VIDEO_FPS_60 : VIDEO_FPS_30);
                if (opts.superEisEnabled) {
                    params.put(
                            KEY_VIDEO_STABILIZATION,
                            opts.frontFacing ? VIDEO_STAB_SUPER_FRONT : VIDEO_STAB_SUPER);
                } else {
                    params.put(KEY_VIDEO_STABILIZATION, VIDEO_STAB_STANDARD);
                }
                break;
            case NIGHT:
            case PRO:
            default:
                break;
        }
        return params;
    }

    /**
     * Builds the initial preview parameter map applied via
     * {@code CameraDeviceInterface.setParameter(key, value)} before {@code startPreview()}.
     */
    public static Map<String, Object> buildPreviewParameters(
            SessionOptions opts, int deviceOrientationDegrees) {
        Map<String, Object> params = new LinkedHashMap<>();
        float clampedZoom = clampZoom(opts.mode, opts.frontFacing, opts.zoomRatio);
        params.put(KEY_ZOOM_RATIO, clampedZoom);
        params.put(KEY_FLASH_MODE, opts.flashMode);
        params.put(KEY_DEVICE_ORIENTATION, normalizeOrientation(deviceOrientationDegrees));

        if (opts.mode == CameraMode.PHOTO) {
            params.put(KEY_HDR_MODE, opts.hdrMode);
        } else if (opts.mode == CameraMode.PORTRAIT) {
            params.put(KEY_BLUR_LEVEL, blurLevelArray(opts.portraitBlurIndex));
        }
        return params;
    }

    /** Clamps zoom ratio to the valid range for the mode and facing. */
    public static float clampZoom(CameraMode mode, boolean frontFacing, float zoom) {
        float min = mode.minZoom(frontFacing);
        float max = mode.maxZoom(frontFacing);
        if (Float.isNaN(zoom) || zoom < min) {
            return min;
        }
        if (zoom > max) {
            return max;
        }
        return zoom;
    }

    /** Normalizes orientation to {0, 90, 180, 270}. */
    public static int normalizeOrientation(int degrees) {
        int norm = ((degrees % 360) + 360) % 360;
        if (norm < 45 || norm >= 315) {
            return 0;
        }
        if (norm < 135) {
            return 90;
        }
        if (norm < 225) {
            return 180;
        }
        return 270;
    }
}
