// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ThermalVolumePolicyTest {

    @Test
    public void whitelistedGameTriggersAtLevel10With3HourCooldown() {
        ThermalVolumePolicy policy = new ThermalVolumePolicy();

        // Below threshold -> no trigger
        assertNull(policy.evaluate(9, "com.tencent.tmgp.sgame", false, true, true, 10_000L));
        // Not speaker -> no trigger
        assertNull(policy.evaluate(10, "com.tencent.tmgp.sgame", false, false, true, 10_000L));
        // Not max volume -> no trigger
        assertNull(policy.evaluate(10, "com.tencent.tmgp.sgame", false, true, false, 10_000L));

        // First trigger at threshold 10 on speaker at max volume
        ThermalVolumePolicy.TriggerPlan plan =
                policy.evaluate(10, "com.tencent.tmgp.sgame", false, true, true, 10_000L);
        assertNotNull(plan);
        assertEquals(2, plan.steps);
        assertEquals(2_000L, plan.stepIntervalMs);
        assertTrue(plan.showNotification);

        // Within 10800s cooldown -> blocked
        assertNull(policy.evaluate(
                11, "com.tencent.tmgp.sgame", false, true, true, 10_000L + 10_800_000L));

        // After 10800s cooldown -> triggers again
        ThermalVolumePolicy.TriggerPlan second = policy.evaluate(
                10, "com.tencent.tmgp.sgame", false, true, true, 10_000L + 10_800_001L);
        assertNotNull(second);
        assertEquals(2, second.steps);
    }

    @Test
    public void nonWhitelistedAppOnlyTriggersWhenThermalSafetyModeEnabled() {
        ThermalVolumePolicy policy = new ThermalVolumePolicy();

        assertNull(policy.evaluate(10, "org.example.video", false, true, true, 5_000L));
        assertNull(policy.evaluate(8, "org.example.video", true, true, true, 5_000L));

        ThermalVolumePolicy.TriggerPlan plan =
                policy.evaluate(9, "org.example.video", true, true, true, 5_000L);
        assertNotNull(plan);
        assertEquals(1, plan.steps);
        assertFalse(plan.showNotification);
    }
}
