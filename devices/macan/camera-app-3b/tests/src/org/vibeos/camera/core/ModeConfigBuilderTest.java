// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

public class ModeConfigBuilderTest {

    @Test
    public void photoRearConfigurePreviewAndTakePictureMatchStock() {
        ModeConfigBuilder.SessionOptions opts = new ModeConfigBuilder.SessionOptions(
                CameraMode.PHOTO, false, 2.0f, "auto", "auto", true, 60, 30, false, false, 120.5f, 1440, 1080);

        assertEquals(0x8001, ModeConfigBuilder.expectedHalOperationMode(opts));
        assertTrue(ModeConfigBuilder.shouldEnableZsl(CameraMode.PHOTO));
        assertTrue(ModeConfigBuilder.shouldEnableZsl(CameraMode.PORTRAIT));
        assertFalse(ModeConfigBuilder.shouldEnableZsl(CameraMode.NIGHT));
        assertFalse(ModeConfigBuilder.shouldEnableZsl(CameraMode.PRO));
        assertFalse(ModeConfigBuilder.shouldEnableZsl(CameraMode.VIDEO));

        Map<String, Object> cfg = ModeConfigBuilder.buildConfigureParameters(opts);
        assertEquals((byte) 1, cfg.get(ModeConfigBuilder.KEY_PREVIEW_IS_OK));
        assertArrayEquals(
                "com.oplus.camera".getBytes(StandardCharsets.UTF_8),
                (byte[]) cfg.get(ModeConfigBuilder.KEY_CALLER_PACKAGE_NAME));
        assertArrayEquals(new byte[] {1}, (byte[]) cfg.get(ModeConfigBuilder.KEY_REQUEST_ZSL_MODE));
        assertEquals(Boolean.TRUE, cfg.get(ModeConfigBuilder.KEY_IS_FROM_MAIN_MENU));
        assertEquals(0, cfg.get(ModeConfigBuilder.KEY_CONFIGURE_THERMAL_LEVEL));
        assertEquals(Boolean.FALSE, cfg.get(ModeConfigBuilder.KEY_VIDEO_LIVE_PHOTO_OPEN));
        assertEquals("off", cfg.get(ModeConfigBuilder.KEY_BURST_CAPTURE_SUPPORT));
        assertEquals(ModeConfigBuilder.RATIO_4_3, cfg.get(ModeConfigBuilder.KEY_CONFIGURE_SIZE_RATIO_TYPE));
        assertEquals(2.0f, (Float) cfg.get(ModeConfigBuilder.KEY_CUSTOM_ZOOM_RATIO), 0.001f);
        assertEquals(120.5f, (Float) cfg.get(ModeConfigBuilder.KEY_LIGHT_SENSOR_LUX), 0.001f);
        assertEquals("on", cfg.get(ModeConfigBuilder.KEY_ULTRA_HDR_ENABLE));

        Map<String, Object> prev = ModeConfigBuilder.buildPreviewParameters(opts, 95);
        assertEquals(Boolean.TRUE, prev.get(ModeConfigBuilder.KEY_PREVIEW_IS_FROM_MAIN_MENU));
        assertEquals(Boolean.TRUE, prev.get(ModeConfigBuilder.KEY_PREVIEW_IS_FROM_SYSTEM_APP));
        assertEquals(2.0f, (Float) prev.get(ModeConfigBuilder.KEY_ZOOM_RATIO), 0.001f);
        assertEquals("auto", prev.get(ModeConfigBuilder.KEY_FLASH_MODE));
        assertEquals("auto", prev.get(ModeConfigBuilder.KEY_HDR_MODE));
        assertEquals(90, prev.get(ModeConfigBuilder.KEY_DEVICE_ORIENTATION));

        // Take-picture parameters with identity == 0 must omit KEY_TAKE_PICTURE_DECISION_TIMESTAMP
        // so SDK BaseMode.selectTakePicturePreviewResult does not clear mPreCaptureParams.
        Object tag = 42L;
        Map<String, Object> shotNoId = ModeConfigBuilder.buildTakePictureParameters(tag, 0L, 95);
        assertEquals(tag, shotNoId.get(ModeConfigBuilder.KEY_REQUEST_TAG));
        assertEquals(Boolean.FALSE, shotNoId.get(ModeConfigBuilder.KEY_REQUEST_IS_TOUCH_DOWN_CAPTURE));
        assertFalse(shotNoId.containsKey(ModeConfigBuilder.KEY_TAKE_PICTURE_DECISION_TIMESTAMP));
        assertEquals(90, shotNoId.get(ModeConfigBuilder.KEY_DEVICE_ORIENTATION));

        // Take-picture parameters with positive identity include KEY_TAKE_PICTURE_DECISION_TIMESTAMP.
        Map<String, Object> shotWithId = ModeConfigBuilder.buildTakePictureParameters(tag, 999888777L, 0);
        assertEquals(999888777L, shotWithId.get(ModeConfigBuilder.KEY_TAKE_PICTURE_DECISION_TIMESTAMP));
        assertEquals(0, shotWithId.get(ModeConfigBuilder.KEY_DEVICE_ORIENTATION));
    }

    @Test
    public void portraitRearAndFrontOpModesAndBokehLevel() {
        ModeConfigBuilder.SessionOptions rear1x = new ModeConfigBuilder.SessionOptions(
                CameraMode.PORTRAIT, false, 1.0f, "off", "off", false, 60, 30, false, false, -1f, 1440, 1080);
        assertEquals(0x8011, ModeConfigBuilder.expectedHalOperationMode(rear1x));
        Map<String, Object> cfg1x = ModeConfigBuilder.buildConfigureParameters(rear1x);
        assertEquals("full_body", cfg1x.get(ModeConfigBuilder.KEY_PORTRAIT_BODY_TYPE));
        assertArrayEquals(new byte[] {1}, (byte[]) cfg1x.get(ModeConfigBuilder.KEY_REQUEST_ZSL_MODE));
        assertFalse(cfg1x.containsKey(ModeConfigBuilder.KEY_LIGHT_SENSOR_LUX));

        ModeConfigBuilder.SessionOptions rear2x = new ModeConfigBuilder.SessionOptions(
                CameraMode.PORTRAIT, false, 2.0f, "off", "off", false, 80, 30, false, false, 50f, 1440, 1080);
        assertEquals("half_body",
                ModeConfigBuilder.buildConfigureParameters(rear2x)
                        .get(ModeConfigBuilder.KEY_PORTRAIT_BODY_TYPE));

        ModeConfigBuilder.SessionOptions front = new ModeConfigBuilder.SessionOptions(
                CameraMode.PORTRAIT, true, 1.0f, "off", "off", false, 45, 30, false, false, 50f, 1440, 1080);
        assertEquals(0x8026, ModeConfigBuilder.expectedHalOperationMode(front));
        assertEquals("single_bokeh",
                ModeConfigBuilder.buildConfigureParameters(front)
                        .get(ModeConfigBuilder.KEY_PORTRAIT_BOKEH_TYPE));
        Map<String, Object> frontPrev = ModeConfigBuilder.buildPreviewParameters(front, 0);
        assertArrayEquals(
                new float[] {0.45f},
                (float[]) frontPrev.get(ModeConfigBuilder.KEY_BLUR_LEVEL),
                0.0001f);
    }

    @Test
    public void videoOpModesEncoderAndBitrateMatchStock() {
        ModeConfigBuilder.SessionOptions v30 = new ModeConfigBuilder.SessionOptions(
                CameraMode.VIDEO, false, 1.0f, "off", "off", false, 60, 30, false, false, 10f, 1920, 1080);
        assertEquals(0x800b, ModeConfigBuilder.expectedHalOperationMode(v30));
        Map<String, Object> cfg30 = ModeConfigBuilder.buildConfigureParameters(v30);
        assertEquals(ModeConfigBuilder.RATIO_16_9, cfg30.get(ModeConfigBuilder.KEY_CONFIGURE_SIZE_RATIO_TYPE));
        assertEquals("video_30fps", cfg30.get(ModeConfigBuilder.KEY_VIDEO_FPS));
        assertEquals("video_stabilization", cfg30.get(ModeConfigBuilder.KEY_VIDEO_STABILIZATION));
        assertEquals("H264", cfg30.get(ModeConfigBuilder.KEY_VIDEO_ENCODER));
        assertEquals(16_000_000, cfg30.get(ModeConfigBuilder.KEY_VIDEO_BITRATE));
        assertFalse(cfg30.containsKey(ModeConfigBuilder.KEY_REQUEST_ZSL_MODE));

        ModeConfigBuilder.SessionOptions v60 = new ModeConfigBuilder.SessionOptions(
                CameraMode.VIDEO, false, 1.0f, "off", "off", false, 60, 60, true, false, 10f, 1920, 1080);
        assertEquals(0x8021, ModeConfigBuilder.expectedHalOperationMode(v60));
        Map<String, Object> cfg60 = ModeConfigBuilder.buildConfigureParameters(v60);
        assertEquals("video_60fps", cfg60.get(ModeConfigBuilder.KEY_VIDEO_FPS));
        assertEquals(60_000_000, cfg60.get(ModeConfigBuilder.KEY_VIDEO_BITRATE));

        ModeConfigBuilder.SessionOptions eisRear = new ModeConfigBuilder.SessionOptions(
                CameraMode.VIDEO, false, 1.0f, "off", "off", false, 60, 60, true, true, 10f, 1920, 1080);
        assertEquals(0x8028, ModeConfigBuilder.expectedHalOperationMode(eisRear));
        assertFalse(eisRear.video4k);
        assertEquals("super_stabilization",
                ModeConfigBuilder.buildConfigureParameters(eisRear)
                        .get(ModeConfigBuilder.KEY_VIDEO_STABILIZATION));

        ModeConfigBuilder.SessionOptions eisFront = new ModeConfigBuilder.SessionOptions(
                CameraMode.VIDEO, true, 1.0f, "off", "off", false, 60, 30, false, true, 10f, 1920, 1080);
        assertEquals(0x802B, ModeConfigBuilder.expectedHalOperationMode(eisFront));
        assertEquals("super_stabilization_front",
                ModeConfigBuilder.buildConfigureParameters(eisFront)
                        .get(ModeConfigBuilder.KEY_VIDEO_STABILIZATION));
    }

    @Test
    public void nightModeDisablesZslModeByte() {
        ModeConfigBuilder.SessionOptions night = new ModeConfigBuilder.SessionOptions(
                CameraMode.NIGHT, false, 1.0f, "off", "off", false, 60, 30, false, false, 1.0f, 1440, 1080);
        assertEquals(0x8019, ModeConfigBuilder.expectedHalOperationMode(night));
        Map<String, Object> cfg = ModeConfigBuilder.buildConfigureParameters(night);
        assertArrayEquals(new byte[] {0}, (byte[]) cfg.get(ModeConfigBuilder.KEY_REQUEST_ZSL_MODE));
    }

    @Test
    public void blurZoomAndOrientationClamping() {
        assertEquals(1, ModeConfigBuilder.clampBlurIndex(-10));
        assertEquals(100, ModeConfigBuilder.clampBlurIndex(200));
        assertEquals(0.6f, ModeConfigBuilder.clampZoom(0.2f, 0.6f, 10.0f), 0.001f);
        assertEquals(10.0f, ModeConfigBuilder.clampZoom(20.0f, 0.6f, 10.0f), 0.001f);
        assertEquals(0.6f, ModeConfigBuilder.clampZoom(Float.NaN, 0.6f, 10.0f), 0.001f);
        assertEquals(2.5f, ModeConfigBuilder.clampZoom(2.5f, 0.6f, 10.0f), 0.001f);
        assertEquals(1.0f, ModeConfigBuilder.sanitizeZoom(0.0f), 0.001f);
        assertEquals(1.0f, ModeConfigBuilder.sanitizeZoom(Float.NaN), 0.001f);
        assertEquals(0.6f, ModeConfigBuilder.sanitizeZoom(0.6f), 0.001f);
        assertEquals(0, ModeConfigBuilder.normalizeOrientation(350));
        assertEquals(90, ModeConfigBuilder.normalizeOrientation(89));
        assertEquals(180, ModeConfigBuilder.normalizeOrientation(185));
        assertEquals(270, ModeConfigBuilder.normalizeOrientation(-90));
    }
}
