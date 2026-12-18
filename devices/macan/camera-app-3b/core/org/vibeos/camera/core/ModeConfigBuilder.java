// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java builder of stock {@code com.oplus.camera.unit.sdk} session-configure, preview,
 * and take-picture parameter maps matching {@code camera_unit_config}, {@code UConfigureKeys},
 * {@code UPreviewKeys}, {@code UTakePictureKeys}, and decompiled stock {@code OplusCamera.apk}
 * ({@code BaseMode.java}, {@code CaptureProcessor.java}, {@code jb/d1.java}, {@code in/v0.java}).
 */
public final class ModeConfigBuilder {

    /** Package identity required by com.oplus.camera.unit.sdk and ODM camera HAL. */
    public static final String SYSTEM_CAMERA_PACKAGE = "com.oplus.camera";

    // ---- Stock SDK UConfigureKeys ----
    public static final String KEY_PREVIEW_IS_OK = "com.oplus.camera.is.turn.on";
    public static final String KEY_CALLER_PACKAGE_NAME = "com.oplus.caller.package.name";
    public static final String KEY_REQUEST_ZSL_MODE = "com.oplus.control.capture.zsl.mode";
    public static final String KEY_IS_FROM_MAIN_MENU = "com.oplus.camera.is.from.main.menu";
    public static final String KEY_CONFIGURE_SIZE_RATIO_TYPE = "com.oplus.size.ratio.type";
    public static final String KEY_CONFIGURE_THERMAL_LEVEL = "com.oplus.camera.configure.thermal.level";
    public static final String KEY_VIDEO_LIVE_PHOTO_OPEN = "com.oplus.camera.video.livephoto.open";
    public static final String KEY_BURST_CAPTURE_SUPPORT = "com.oplus.burst.capture.support";
    public static final String KEY_CUSTOM_ZOOM_RATIO = "com.oplus.original.zoomRatio";
    /** Stock {@code CameraParameter.PREVIEW_HDR_ENABLE}, set in every buildSession ({@code BaseMode.N7()}). */
    public static final String KEY_PREVIEW_HDR_ENABLE = "com.oplus.camera.preview.hdr.enable";
    public static final String KEY_PORTRAIT_BODY_TYPE = "com.oplus.portrait.body.type";
    public static final String KEY_PORTRAIT_BOKEH_TYPE = "com.oplus.portrait.bokeh.type";
    public static final String KEY_VIDEO_FPS = "com.oplus.configure.video.fps";
    public static final String KEY_VIDEO_STABILIZATION = "com.oplus.configure.video.stabilization";
    public static final String KEY_VIDEO_ENCODER = "com.oplus.configure.video.encoder";
    public static final String KEY_VIDEO_BITRATE = "com.oplus.configure.video.bitrate";
    public static final String KEY_LIGHT_SENSOR_LUX = "com.oplus.light.sensor.lux";

    // ---- Stock SDK UPreviewKeys ----
    public static final String KEY_PREVIEW_IS_FROM_MAIN_MENU =
            "com.oplus.camera.preview.is.from.main.menu";
    public static final String KEY_PREVIEW_IS_FROM_SYSTEM_APP =
            "com.oplus.camera.preview.is.from.system.app";
    public static final String KEY_ZOOM_RATIO = "com.oplus.preview.zoom.ratio";
    public static final String KEY_FLASH_MODE = "com.oplus.preview.flash.mode";
    public static final String KEY_HDR_MODE = "com.oplus.preview.capture.hdrMode";
    public static final String KEY_BLUR_LEVEL = "com.oplus.bokeh.level";
    public static final String KEY_DEVICE_ORIENTATION = "com.oplus.device.orientation";
    public static final String KEY_REQUEST_TAG = "com.oplus.request.tag";
    public static final String KEY_VIDEO_CODEC_USE_PREVIEW =
            "com.oplus.camera.video.codec.use.preview";
    public static final String KEY_VIDEO_EIS_RECORD_STATE =
            "com.oplus.preview.eis.record.state";

    // ---- Stock SDK UTakePictureKeys ----
    public static final String KEY_TAKE_PICTURE_DECISION_TIMESTAMP =
            "com.oplus.take.picture.decision.timestamp";
    public static final String KEY_REQUEST_IS_TOUCH_DOWN_CAPTURE =
            "com.oplus.request.is.touch.down.capture";

    // ---- Stock SDK APS preview/decision gating keys (fn/g.java:92, jb/e.java:364) ----
    public static final String KEY_RESULT_APS_INIT_FINISH = "com.oplus.result.aps_init_finish";
    public static final String KEY_DECISION_CAPTURE_NOT_ALLOWED =
            "com.oplus.aps.capture.not.allowed";
    public static final String KEY_DECISION_CAPTURE_FORBIDDEN_REASON =
            "com.oplus.aps.capture.forbidden.reason";

    // ---- Stock ODM vendor-tag config keys loaded by CameraAdapterUtils.initConfigData() ----
    public static final String CONFIG_CAPTURE_SURFACE_DECISION_SUPPORT =
            "com.oplus.capture.surface.decision.support";
    public static final String CONFIG_SUPPORT_PRE_CAPTURE_FRAMES_IN_HAL =
            "com.oplus.support.pre.capture.frames.in.hal";
    public static final String CONFIG_CAPTURE_MAX_IMAGES = "com.oplus.capture.max.images";
    public static final String CONFIG_PREVIEW_MAX_IMAGES = "com.oplus.preview.max.images";

    // ---- Stock CameraDeviceConfig.CameraSurfaceType & ImageFormat constants ----
    public static final int SURFACE_TYPE_IMAGE_READER = 3;
    public static final int SURFACE_TYPE_RECORDING = 4;
    public static final int SURFACE_TYPE_PREVIEW_IMAGE = 5;
    public static final int FORMAT_RAW_SENSOR = 32;
    public static final int FORMAT_YUV_420_888 = 35;
    public static final int FORMAT_RAW10 = 37;
    public static final int FEATURE_TYPE_2DOL_HDR = 50;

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
    public static final String VIDEO_ENCODER_H264 = "H264";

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
        public final boolean previewHdrEnabled;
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
                boolean previewHdrEnabled,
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
            this.previewHdrEnabled = previewHdrEnabled;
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
     * Returns whether stock {@code OplusCamera.apk} ({@code BaseMode.Da()}) enables ZSL
     * ({@code UConfigureKeys.KEY_REQUEST_ZSL_MODE = {1}} and {@code CaptureRequest.CONTROL_ENABLE_ZSL = true})
     * for {@code mode}.
     *
     * <p>On Qualcomm ({@code QComPlatformDiff}), the SDK does not auto-set
     * {@code CaptureRequest.CONTROL_ENABLE_ZSL}; leaving it unset causes
     * {@code Camera2Impl.isEnableZsl()} to return {@code false} and forces
     * {@code TEMPLATE_STILL_CAPTURE (2)} instead of {@code TEMPLATE_ZERO_SHUTTER_LAG (5)}.
     */
    public static boolean shouldEnableZsl(CameraMode mode) {
        return mode == CameraMode.PHOTO || mode == CameraMode.PORTRAIT;
    }

    /** Computes the H.264 video bitrate shared by SDK configure params and MediaRecorder. */
    public static int computeVideoBitrate(boolean video4k, int videoFps) {
        boolean is60 = videoFps == 60;
        if (video4k) {
            return is60 ? 60_000_000 : 40_000_000;
        }
        return is60 ? 24_000_000 : 16_000_000;
    }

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
     * {@code SdkCameraDeviceConfig.Builder.setParameter(key, value)}, matching stock
     * {@code OplusCamera.apk} ({@code BaseMode.java:3390-3466}, {@code in/v0.java:2069-2081}).
     */
    public static Map<String, Object> buildConfigureParameters(SessionOptions opts) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put(KEY_PREVIEW_IS_OK, (byte) 1);
        params.put(KEY_CALLER_PACKAGE_NAME, SYSTEM_CAMERA_PACKAGE.getBytes(StandardCharsets.UTF_8));
        params.put(KEY_IS_FROM_MAIN_MENU, Boolean.TRUE);
        params.put(KEY_CONFIGURE_THERMAL_LEVEL, 0);
        params.put(KEY_VIDEO_LIVE_PHOTO_OPEN, Boolean.FALSE);
        params.put(KEY_BURST_CAPTURE_SUPPORT, VALUE_OFF);
        params.put(KEY_PREVIEW_HDR_ENABLE, opts.previewHdrEnabled);
        params.put(
                KEY_CONFIGURE_SIZE_RATIO_TYPE,
                computeSizeRatioType(opts.previewWidth, opts.previewHeight));
        if (opts.ambientLux >= 0.0f) {
            params.put(KEY_LIGHT_SENSOR_LUX, opts.ambientLux);
        }

        if (!opts.mode.isVideo) {
            params.put(
                    KEY_REQUEST_ZSL_MODE,
                    shouldEnableZsl(opts.mode) ? new byte[] {1} : new byte[] {0});
        }

        float zoom = sanitizeZoom(opts.zoomRatio);
        if (!opts.frontFacing && opts.mode != CameraMode.PRO) {
            params.put(KEY_CUSTOM_ZOOM_RATIO, zoom);
        }

        switch (opts.mode) {
            case PORTRAIT:
                if (opts.frontFacing) {
                    params.put(KEY_PORTRAIT_BOKEH_TYPE, PORTRAIT_BOKEH_SINGLE);
                } else {
                    String bodyType =
                            zoom >= 1.5f ? PORTRAIT_BODY_HALF : PORTRAIT_BODY_FULL;
                    params.put(KEY_PORTRAIT_BODY_TYPE, bodyType);
                }
                break;
            case VIDEO:
                params.put(KEY_VIDEO_FPS, opts.videoFps == 60 ? VIDEO_FPS_60 : VIDEO_FPS_30);
                params.put(KEY_VIDEO_ENCODER, VIDEO_ENCODER_H264);
                params.put(KEY_VIDEO_BITRATE, computeVideoBitrate(opts.video4k, opts.videoFps));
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
     * {@code CameraDeviceInterface.setParameter(key, value)} before {@code startPreview()},
     * matching stock {@code OplusCamera.apk} ({@code BaseMode.java:2949-2950}).
     */
    public static Map<String, Object> buildPreviewParameters(
            SessionOptions opts, int deviceOrientationDegrees) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put(KEY_PREVIEW_IS_FROM_MAIN_MENU, Boolean.TRUE);
        params.put(KEY_PREVIEW_IS_FROM_SYSTEM_APP, Boolean.TRUE);
        params.put(KEY_ZOOM_RATIO, sanitizeZoom(opts.zoomRatio));
        params.put(KEY_FLASH_MODE, opts.flashMode);
        params.put(KEY_DEVICE_ORIENTATION, normalizeOrientation(deviceOrientationDegrees));

        if (opts.mode == CameraMode.PHOTO) {
            params.put(KEY_HDR_MODE, opts.hdrMode);
        } else if (opts.mode == CameraMode.PORTRAIT) {
            params.put(KEY_BLUR_LEVEL, blurLevelArray(opts.portraitBlurIndex));
        }
        return params;
    }

    /**
     * Builds the per-shot SDK parameters applied immediately before {@code takePicture()},
     * matching stock {@code OplusCamera.apk} ({@code jb/d1.java:2097-2104},
     * {@code CaptureProcessor.java:3673}).
     *
     * <p>{@code KEY_TAKE_PICTURE_DECISION_TIMESTAMP} is only included when
     * {@code decisionIdentity > 0} because {@code BaseMode.selectTakePicturePreviewResult}
     * clears {@code mPreCaptureParams} to {@code null} when given a zero timestamp.
     */
    public static Map<String, Object> buildTakePictureParameters(
            Object requestTag,
            long decisionIdentity,
            int deviceOrientationDegrees) {
        Map<String, Object> params = new LinkedHashMap<>();
        if (requestTag != null) {
            params.put(KEY_REQUEST_TAG, requestTag);
        }
        params.put(KEY_REQUEST_IS_TOUCH_DOWN_CAPTURE, Boolean.FALSE);
        if (decisionIdentity > 0L) {
            params.put(KEY_TAKE_PICTURE_DECISION_TIMESTAMP, decisionIdentity);
        }
        params.put(KEY_DEVICE_ORIENTATION, normalizeOrientation(deviceOrientationDegrees));
        return params;
    }

    /**
     * Descriptor of a single app-side {@code SurfaceWrapper} passed to
     * {@code SdkCameraDeviceConfig.Builder}, matching stock {@code OplusCamera.apk}
     * ({@code fn/j.java:1794-1808}, {@code CameraDeviceConfigAdapter.java:31-50}).
     */
    public static final class SurfaceSpec {
        public final String role;
        public final String cameraType;
        public final int width;
        public final int height;
        public final int format;
        public final int surfaceType;

        public SurfaceSpec(
                String role,
                String cameraType,
                int width,
                int height,
                int format,
                int surfaceType) {
            this.role = role;
            this.cameraType = cameraType;
            this.width = width;
            this.height = height;
            this.format = format;
            this.surfaceType = surfaceType;
        }
    }

    /** Complete app-side surface set passed to {@code device.configure()}. */
    public static final class SessionSurfaceSpec {
        public final SurfaceSpec preview;
        public final SurfaceSpec picture;
        public final SurfaceSpec video;

        public SessionSurfaceSpec(SurfaceSpec preview, SurfaceSpec picture, SurfaceSpec video) {
            this.preview = preview;
            this.picture = picture;
            this.video = video;
        }
    }

    /**
     * Builds the stock app-side surface spec for {@code SdkCameraDeviceConfig.Builder}
     * ({@code fn/j.java:1794-1808}, {@code CameraDeviceConfigAdapter.java:31-50}).
     *
     * <p>For still modes on {@code rear_sat}, the app passes exactly two logical wrappers:
     * {@code PREVIEW_IMAGE (5)} with format {@code 0} and {@code IMAGE_READER (3)} with
     * {@code YUV_420_888 (35)}. The SDK expands {@code sat_photo_case} ({@code camera_unit_config:125})
     * into the 8 physical/logical HAL streams.
     */
    public static SessionSurfaceSpec buildSessionSurfaceSpec(
            CameraMode mode,
            String cameraType,
            int previewWidth,
            int previewHeight,
            int pictureWidth,
            int pictureHeight,
            int videoWidth,
            int videoHeight) {
        SurfaceSpec preview = new SurfaceSpec(
                "preview", cameraType, previewWidth, previewHeight, 0, SURFACE_TYPE_PREVIEW_IMAGE);
        if (mode != null && mode.isVideo) {
            SurfaceSpec video = new SurfaceSpec(
                    "video", cameraType, videoWidth, videoHeight, 0, SURFACE_TYPE_RECORDING);
            return new SessionSurfaceSpec(preview, null, video);
        }
        SurfaceSpec picture = new SurfaceSpec(
                "picture",
                cameraType,
                pictureWidth,
                pictureHeight,
                FORMAT_YUV_420_888,
                SURFACE_TYPE_IMAGE_READER);
        return new SessionSurfaceSpec(preview, picture, null);
    }

    /**
     * Expected HAL capture target surface selected by stock SDK {@code BaseMode.needAddToTarget()}
     * ({@code BaseMode.java:3153-3170, 3253-3503}) / {@code PhotoMode.needAddToTarget()}
     * ({@code PhotoMode.java:1193-1203}) for {@code rear_sat} {@code photo_mode}
     * ({@code sat_photo_case}, {@code camera_unit_config:125}).
     */
    public static final class SatCaptureTarget {
        public final String usage;
        public final String cameraType;
        public final int format;

        public SatCaptureTarget(String usage, String cameraType, int format) {
            this.usage = usage;
            this.cameraType = cameraType;
            this.format = format;
        }
    }

    /**
     * Computes the stock SDK's expected HAL capture target set for {@code rear_sat}
     * {@code photo_mode} given ODM {@code com.oplus.capture.surface.decision.support},
     * APS decision {@code featureType} and {@code decisionFormat}, and the HAL
     * {@code KEY_PREVIEW_SENSOR_MASK} ({@code [wide, main, tele]}).
     */
    public static List<SatCaptureTarget> expectedSatPhotoCaptureTargets(
            boolean captureSurfaceDecisionSupport,
            int featureType,
            int decisionFormat,
            int[] previewSensorMask) {
        List<SatCaptureTarget> targets = new ArrayList<>();
        if (!captureSurfaceDecisionSupport) {
            // Uninitialized ODM config path (r24 bug): raw_output falls back to RAW_SENSOR (32),
            // PhotoMode.needAddToTarget adds both wide + main unconditionally, omitting DOL & meta.
            targets.add(new SatCaptureTarget(
                    "surface_key_picture_raw", CameraMode.CAMERA_TYPE_REAR_WIDE, FORMAT_RAW_SENSOR));
            targets.add(new SatCaptureTarget(
                    "surface_key_picture_raw", CameraMode.CAMERA_TYPE_REAR_MAIN, FORMAT_RAW_SENSOR));
            targets.add(new SatCaptureTarget(
                    "surface_key_preview", CameraMode.CAMERA_TYPE_REAR_SAT, FORMAT_YUV_420_888));
            return Collections.unmodifiableList(targets);
        }

        boolean wideActive = previewSensorMask != null
                && previewSensorMask.length > 0 && previewSensorMask[0] != 0;
        boolean mainActive = previewSensorMask != null
                && previewSensorMask.length > 1 && previewSensorMask[1] != 0;
        int rawFormat = decisionFormat > 0 ? decisionFormat : FORMAT_RAW10;

        if (wideActive) {
            targets.add(new SatCaptureTarget(
                    "surface_key_picture_raw", CameraMode.CAMERA_TYPE_REAR_WIDE, rawFormat));
        }
        if (mainActive) {
            targets.add(new SatCaptureTarget(
                    "surface_key_picture_raw", CameraMode.CAMERA_TYPE_REAR_MAIN, rawFormat));
        }
        if (featureType == FEATURE_TYPE_2DOL_HDR && rawFormat == FORMAT_RAW10) {
            targets.add(new SatCaptureTarget(
                    "surface_key_picture_dol", CameraMode.CAMERA_TYPE_REAR_MAIN, FORMAT_RAW10));
        }
        targets.add(new SatCaptureTarget(
                "surface_key_picture_metadata", CameraMode.CAMERA_TYPE_REAR_SAT, FORMAT_YUV_420_888));
        // Stock BaseMode.java:3495-3503 always retains rear_sat preview surface during capture.
        targets.add(new SatCaptureTarget(
                "surface_key_preview", CameraMode.CAMERA_TYPE_REAR_SAT, FORMAT_YUV_420_888));
        return Collections.unmodifiableList(targets);
    }

    /** Clamps zoom ratio to runtime hardware bounds reported by the SDK/characteristics. */
    public static float clampZoom(float zoom, float minZoom, float maxZoom) {
        if (Float.isNaN(zoom) || Float.isInfinite(zoom) || zoom < minZoom) {
            return minZoom;
        }
        if (zoom > maxZoom) {
            return maxZoom;
        }
        return zoom;
    }

    /** Returns {@code zoom} if positive and finite, otherwise {@code 1.0f}. */
    public static float sanitizeZoom(float zoom) {
        if (Float.isNaN(zoom) || Float.isInfinite(zoom) || zoom <= 0.0f) {
            return 1.0f;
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
