// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.fp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class VolumeKeyCameraLogicTest {
    private static final Set<String> STOCK_DEVICES = new HashSet<>(Arrays.asList(
            "gpio-keys", "gpio_keys", "qpnp_pon", "mtk-kpd",
            "pmic_resin", "mtk-pmic-keys", "pm8941_resin"));

    @Test
    public void doublePressVolumeDownWithin500MsLaunchesCamera() {
        VolumeKeyCameraLogic logic = new VolumeKeyCameraLogic();
        assertEquals(
                VolumeKeyCameraLogic.Decision.ARM_FIRST_PRESS,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1000L,
                        false, true, true, false, false, false));
        assertEquals(
                VolumeKeyCameraLogic.Decision.IGNORE,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, false, 0, 1080L,
                        false, true, true, false, false, false));
        assertEquals(
                VolumeKeyCameraLogic.Decision.LAUNCH_CAMERA,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1500L,
                        false, true, true, false, false, false));
        // State must reset after launch so a third press does not double-launch.
        assertEquals(
                VolumeKeyCameraLogic.Decision.ARM_FIRST_PRESS,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1600L,
                        false, true, true, false, false, false));
    }

    @Test
    public void doublePressVolumeUpWithin500MsLaunchesCamera() {
        VolumeKeyCameraLogic logic = new VolumeKeyCameraLogic();
        assertEquals(
                VolumeKeyCameraLogic.Decision.ARM_FIRST_PRESS,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_UP, true, 0, 2000L,
                        false, true, true, false, false, false));
        assertEquals(
                VolumeKeyCameraLogic.Decision.LAUNCH_CAMERA,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_UP, true, 0, 2350L,
                        false, true, true, false, false, false));
    }

    @Test
    public void pressesOver500MsApartDoNotLaunch() {
        VolumeKeyCameraLogic logic = new VolumeKeyCameraLogic();
        assertEquals(
                VolumeKeyCameraLogic.Decision.ARM_FIRST_PRESS,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1000L,
                        false, true, true, false, false, false));
        assertEquals(
                VolumeKeyCameraLogic.Decision.ARM_FIRST_PRESS,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1501L,
                        false, true, true, false, false, false));
    }

    @Test
    public void alternatingVolumeKeysResetWindow() {
        VolumeKeyCameraLogic logic = new VolumeKeyCameraLogic();
        assertEquals(
                VolumeKeyCameraLogic.Decision.ARM_FIRST_PRESS,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_UP, true, 0, 1000L,
                        false, true, true, false, false, false));
        assertEquals(
                VolumeKeyCameraLogic.Decision.ARM_FIRST_PRESS,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1100L,
                        false, true, true, false, false, false));
        assertEquals(
                VolumeKeyCameraLogic.Decision.ARM_FIRST_PRESS,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_UP, true, 0, 1200L,
                        false, true, true, false, false, false));
    }

    @Test
    public void nonVolumeKeyResetsState() {
        VolumeKeyCameraLogic logic = new VolumeKeyCameraLogic();
        assertEquals(
                VolumeKeyCameraLogic.Decision.ARM_FIRST_PRESS,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1000L,
                        false, true, true, false, false, false));
        // Power key (26) resets.
        assertEquals(
                VolumeKeyCameraLogic.Decision.IGNORE,
                logic.onKey(26, true, 0, 1100L,
                        false, true, true, false, false, false));
        assertEquals(
                VolumeKeyCameraLogic.Decision.ARM_FIRST_PRESS,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1200L,
                        false, true, true, false, false, false));
    }

    @Test
    public void guardsBlockLaunchWhenInCallMusicOrProximityNear() {
        VolumeKeyCameraLogic logic = new VolumeKeyCameraLogic();

        // In call blocks launch.
        logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1000L,
                false, true, true, false, false, false);
        assertEquals(
                VolumeKeyCameraLogic.Decision.IGNORE,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1200L,
                        false, true, true, true, false, false));

        // Music active blocks launch.
        logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 2000L,
                false, true, true, false, false, false);
        assertEquals(
                VolumeKeyCameraLogic.Decision.IGNORE,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 2200L,
                        false, true, true, false, true, false));

        // Proximity near blocks launch.
        logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_UP, true, 0, 3000L,
                false, true, true, false, false, false);
        assertEquals(
                VolumeKeyCameraLogic.Decision.IGNORE,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_UP, true, 0, 3200L,
                        false, true, true, false, false, true));
    }

    @Test
    public void disabledInteractiveRepeatOrDisallowedDeviceIgnored() {
        VolumeKeyCameraLogic logic = new VolumeKeyCameraLogic();

        // Setting disabled (stock default 0).
        assertEquals(
                VolumeKeyCameraLogic.Decision.IGNORE,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1000L,
                        false, false, true, false, false, false));

        // Screen on (interactive).
        assertEquals(
                VolumeKeyCameraLogic.Decision.IGNORE,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1000L,
                        true, true, true, false, false, false));

        // Key repeat ignored and resets state.
        logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1000L,
                false, true, true, false, false, false);
        assertEquals(
                VolumeKeyCameraLogic.Decision.IGNORE,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 1, 1100L,
                        false, true, true, false, false, false));
        assertEquals(
                VolumeKeyCameraLogic.Decision.ARM_FIRST_PRESS,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1200L,
                        false, true, true, false, false, false));

        // Disallowed input device ignored.
        assertEquals(
                VolumeKeyCameraLogic.Decision.IGNORE,
                logic.onKey(VolumeKeyCameraLogic.KEYCODE_VOLUME_DOWN, true, 0, 1300L,
                        false, true, false, false, false, false));
    }

    @Test
    public void inputDeviceAllowListMatchesStock() {
        assertTrue(VolumeKeyCameraLogic.isAllowedInputDevice("gpio-keys", false, STOCK_DEVICES));
        assertTrue(VolumeKeyCameraLogic.isAllowedInputDevice("qpnp_pon", false, STOCK_DEVICES));
        assertTrue(VolumeKeyCameraLogic.isAllowedInputDevice("pmic_resin", false, STOCK_DEVICES));
        assertFalse(VolumeKeyCameraLogic.isAllowedInputDevice("gpio-keys", true, STOCK_DEVICES));
        assertFalse(VolumeKeyCameraLogic.isAllowedInputDevice("bt-headset", false, STOCK_DEVICES));
        assertFalse(VolumeKeyCameraLogic.isAllowedInputDevice("", false, STOCK_DEVICES));
        assertFalse(VolumeKeyCameraLogic.isAllowedInputDevice(null, false, STOCK_DEVICES));
        assertTrue(VolumeKeyCameraLogic.isAllowedInputDevice(
                "any-internal", false, Collections.emptySet()));
    }

    @Test
    public void selectCameraActionMatchesKeyguardState() {
        assertEquals(
                VolumeKeyCameraLogic.ACTION_CAMERA_SECURE,
                VolumeKeyCameraLogic.selectCameraAction(true, true));
        assertEquals(
                VolumeKeyCameraLogic.ACTION_CAMERA,
                VolumeKeyCameraLogic.selectCameraAction(true, false));
        assertEquals(
                VolumeKeyCameraLogic.ACTION_CAMERA,
                VolumeKeyCameraLogic.selectCameraAction(false, true));
        assertEquals(
                VolumeKeyCameraLogic.ACTION_CAMERA,
                VolumeKeyCameraLogic.selectCameraAction(false, false));
    }
}
