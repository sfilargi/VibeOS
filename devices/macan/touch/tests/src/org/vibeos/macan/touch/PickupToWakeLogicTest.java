// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PickupToWakeLogicTest {
    private static final PickupToWakeLogic.Decision WAKE = PickupToWakeLogic.Decision.CHECK_PROXIMITY_THEN_WAKE;

    @Test
    public void listensOnlyWhileOnScreenOffAndSensorPresent() {
        assertTrue(PickupToWakeLogic.shouldListen(true, false, true));
        assertFalse(PickupToWakeLogic.shouldListen(false, false, true));
        assertFalse(PickupToWakeLogic.shouldListen(true, true, true));
        assertFalse(PickupToWakeLogic.shouldListen(true, false, false));
    }

    @Test
    public void picksTheWakeUpPickUpMotionSensor() {
        // macan: a non-wake-up tilt detector, another wake-up type-22, then pick_up_motion.
        int[] types = {1, 22, 22, 22};
        boolean[] wake = {true, false, true, true};
        String[] names = {"accel", "tilt_nonwake", "other_tilt", "pick_up_motion  Wakeup"};
        assertEquals(3, PickupToWakeLogic.selectPickupSensor(types, wake, names));
        // Without pick_up_motion: any wake-up type 22.
        assertEquals(1, PickupToWakeLogic.selectPickupSensor(
                new int[] {22, 22}, new boolean[] {false, true}, new String[] {"a", "b"}));
        // A non-wake-up sensor could not wake a suspended phone: none.
        assertEquals(-1, PickupToWakeLogic.selectPickupSensor(
                new int[] {22}, new boolean[] {false}, new String[] {"pick_up_motion"}));
    }

    @Test
    public void wakesOnLiftOnlyWithRateLimit() {
        PickupToWakeLogic.Decider d = new PickupToWakeLogic.Decider();
        assertEquals(PickupToWakeLogic.Decision.IGNORE_NOT_LIFTED, d.onEvent(1f, 1_000, true, false));
        assertEquals(WAKE, d.onEvent(0f, 1_000, true, false));
        assertEquals(PickupToWakeLogic.Decision.IGNORE_TOO_SOON, d.onEvent(0f, 3_499, true, false));
        assertEquals(WAKE, d.onEvent(0f, 3_500, true, false));
        assertEquals(PickupToWakeLogic.Decision.IGNORE_OFF, d.onEvent(0f, 10_000, false, false));
        assertEquals(PickupToWakeLogic.Decision.IGNORE_SCREEN_ON, d.onEvent(0f, 10_000, true, true));
        // Ignored events do not restart the interval.
        assertEquals(WAKE, d.onEvent(0f, 10_000, true, false));
    }

    @Test
    public void proximityNearMeansPocket() {
        // Qualcomm gesture proximity: far only when non-zero.
        assertTrue(PickupToWakeLogic.near(new float[] {0f, 0f}, true, 1f));
        assertTrue(PickupToWakeLogic.near(new float[] {1f, 0f}, true, 1f));
        assertFalse(PickupToWakeLogic.near(new float[] {1f, 1f}, true, 1f));
        // AOSP TYPE_PROXIMITY: near below the maximum range.
        assertTrue(PickupToWakeLogic.near(new float[] {0f}, false, 5f));
        assertFalse(PickupToWakeLogic.near(new float[] {5f}, false, 5f));
        // No reading in time: not near (AOSP DozeTriggers), so the phone wakes.
        assertFalse(PickupToWakeLogic.near(null, false, 5f));
    }
}
