// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import java.util.Map;

public class ModeConfigBuilderTest {

    @Test
    public void photoRearConfigureAndPreviewParams() {
        ModeConfigBuilder.SessionOptions opts = new ModeConfigBuilder.SessionOptions(
                CameraMode.PHOTO, false, 2.0f, "auto", "auto", true, 60, 30, false, false, 120.5f, 1440, 1080);

        assertEquals(0x8001, ModeConfigBuilder.expectedHalOperationMode(opts));

        Map<String, Object> cfg = ModeConfigBuilder.buildConfigureParameters(opts);
        assertEquals(Boolean.TRUE, cfg.get(ModeConfigBuilder.KEY_IS_FROM_MAIN_MENU));
        assertEquals(ModeConfigBuilder.RATIO_4_3, cfg.get(ModeConfigBuilder.KEY_CONFIGURE_SIZE_RATIO_TYPE));
        assertEquals(2.0f, (Float) cfg.get(ModeConfigBuilder.KEY_CUSTOM_ZOOM_RATIO), 0.001f);
        assertEquals(120.5f, (Float) cfg.get(ModeConfigBuilder.KEY_LIGHT_SENSOR_LUX), 0.001f);
        assertEquals("on", cfg.get(ModeConfigBuilder.KEY_ULTRA_HDR_ENABLE));

        Map<String, Object> prev = ModeConfigBuilder.buildPreviewParameters(opts, 95);
        assertEquals(2.0f, (Float) prev.get(ModeConfigBuilder.KEY_ZOOM_RATIO), 0.001f);
        assertEquals("auto", prev.get(ModeConfigBuilder.KEY_FLASH_MODE));
        assertEquals("auto", prev.get(ModeConfigBuilder.KEY_HDR_MODE));
        assertEquals(90, prev.get(ModeConfigBuilder.KEY_DEVICE_ORIENTATION));
    }

    @Test
    public void portraitRearAndFrontOpModesAndBokehLevel() {
        ModeConfigBuilder.SessionOptions rear1x = new ModeConfigBuilder.SessionOptions(
                CameraMode.PORTRAIT, false, 1.0f, "off", "off", false, 60, 30, false, false, -1f, 1440, 1080);
        assertEquals(0x8011, ModeConfigBuilder.expectedHalOperationMode(rear1x));
        Map<String, Object> cfg1x = ModeConfigBuilder.buildConfigureParameters(rear1x);
        assertEquals("full_body", cfg1x.get(ModeConfigBuilder.KEY_PORTRAIT_BODY_TYPE));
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
    public void videoOpModesFor30Fps60FpsAndSuperEis() {
        ModeConfigBuilder.SessionOptions v30 = new ModeConfigBuilder.SessionOptions(
                CameraMode.VIDEO, false, 1.0f, "off", "off", false, 60, 30, true, false, 10f, 1920, 1080);
        assertEquals(0x800b, ModeConfigBuilder.expectedHalOperationMode(v30));
        Map<String, Object> cfg30 = ModeConfigBuilder.buildConfigureParameters(v30);
        assertEquals(ModeConfigBuilder.RATIO_16_9, cfg30.get(ModeConfigBuilder.KEY_CONFIGURE_SIZE_RATIO_TYPE));
        assertEquals("video_30fps", cfg30.get(ModeConfigBuilder.KEY_VIDEO_FPS));
        assertEquals("video_stabilization", cfg30.get(ModeConfigBuilder.KEY_VIDEO_STABILIZATION));

        ModeConfigBuilder.SessionOptions v60 = new ModeConfigBuilder.SessionOptions(
                CameraMode.VIDEO, false, 1.0f, "off", "off", false, 60, 60, true, false, 10f, 1920, 1080);
        assertEquals(0x8021, ModeConfigBuilder.expectedHalOperationMode(v60));
        assertEquals("video_60fps",
                ModeConfigBuilder.buildConfigureParameters(v60).get(ModeConfigBuilder.KEY_VIDEO_FPS));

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
    public void blurAndOrientationClamping() {
        assertEquals(1, ModeConfigBuilder.clampBlurIndex(-10));
        assertEquals(100, ModeConfigBuilder.clampBlurIndex(200));
        assertEquals(0, ModeConfigBuilder.normalizeOrientation(350));
        assertEquals(90, ModeConfigBuilder.normalizeOrientation(89));
        assertEquals(180, ModeConfigBuilder.normalizeOrientation(185));
        assertEquals(270, ModeConfigBuilder.normalizeOrientation(-90));
    }
}
