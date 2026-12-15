// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CameraModeTest {

    @Test
    public void stockSdkModeNamesAndDefaultOpModes() {
        assertEquals("photo_mode", CameraMode.PHOTO.sdkModeName);
        assertEquals(0x8001, CameraMode.PHOTO.defaultOpMode);
        assertEquals("night_mode", CameraMode.NIGHT.sdkModeName);
        assertEquals(0x8019, CameraMode.NIGHT.defaultOpMode);
        assertEquals("portrait_mode", CameraMode.PORTRAIT.sdkModeName);
        assertEquals(0x8011, CameraMode.PORTRAIT.defaultOpMode);
        assertEquals("video_mode", CameraMode.VIDEO.sdkModeName);
        assertEquals(0x800b, CameraMode.VIDEO.defaultOpMode);
        assertEquals("professional_mode", CameraMode.PRO.sdkModeName);
        assertEquals(0x8009, CameraMode.PRO.defaultOpMode);
    }

    @Test
    public void cameraTypeRoutingMatchesMacanConfig() {
        assertEquals("rear_sat", CameraMode.PHOTO.cameraTypeFor(false, false));
        assertEquals("front_main", CameraMode.PHOTO.cameraTypeFor(true, false));
        assertEquals("rear_sat", CameraMode.NIGHT.cameraTypeFor(false, false));
        assertEquals("front_main", CameraMode.NIGHT.cameraTypeFor(true, false));
        assertEquals("rear_sat", CameraMode.PORTRAIT.cameraTypeFor(false, false));
        assertEquals("front_main", CameraMode.PORTRAIT.cameraTypeFor(true, false));
        assertEquals("rear_sat", CameraMode.VIDEO.cameraTypeFor(false, false));
        assertEquals("front_main", CameraMode.VIDEO.cameraTypeFor(true, false));

        // Pro mode is rear-only on macan (rear_main / rear_wide).
        assertEquals("rear_main", CameraMode.PRO.cameraTypeFor(false, false));
        assertEquals("rear_wide", CameraMode.PRO.cameraTypeFor(false, true));
        assertEquals("rear_main", CameraMode.PRO.cameraTypeFor(true, false));
        assertFalse(CameraMode.PRO.supportsFrontCamera);
    }

    @Test
    public void zoomPresetsAndRangesMatchMacan() {
        assertArrayEquals(new float[] {0.6f, 1.0f, 2.0f, 5.0f}, CameraMode.PHOTO.zoomPresets(false), 0.001f);
        assertArrayEquals(new float[] {1.0f}, CameraMode.PHOTO.zoomPresets(true), 0.001f);
        assertArrayEquals(new float[] {1.0f, 2.0f}, CameraMode.PORTRAIT.zoomPresets(false), 0.001f);
        assertArrayEquals(new float[] {0.6f, 1.0f}, CameraMode.PRO.zoomPresets(false), 0.001f);

        assertEquals(0.6f, CameraMode.PHOTO.minZoom(false), 0.001f);
        assertEquals(10.0f, CameraMode.PHOTO.maxZoom(false), 0.001f);
        assertEquals(6.0f, CameraMode.VIDEO.maxZoom(false), 0.001f);
        assertEquals(2.0f, CameraMode.PORTRAIT.maxZoom(false), 0.001f);
        assertEquals(1.0f, CameraMode.PHOTO.minZoom(true), 0.001f);
        assertEquals(1.0f, CameraMode.PHOTO.maxZoom(true), 0.001f);
    }

    @Test
    public void preEvListSupportedOnlyForStillApsModes() {
        assertTrue(CameraMode.PHOTO.supportsPreEvList());
        assertTrue(CameraMode.NIGHT.supportsPreEvList());
        assertTrue(CameraMode.PORTRAIT.supportsPreEvList());
        assertFalse(CameraMode.VIDEO.supportsPreEvList());
        assertFalse(CameraMode.PRO.supportsPreEvList());
    }
}
