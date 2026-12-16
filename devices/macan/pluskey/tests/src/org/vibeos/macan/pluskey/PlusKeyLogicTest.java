// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.pluskey;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PlusKeyLogicTest {
    @Test
    public void defaultIsNothing() {
        assertEquals("nothing", PlusKeyLogic.normalizeAction(null));
        assertEquals("nothing", PlusKeyLogic.normalizeAction(""));
        // Stock's default and the actions VibeOS leaves out are not offered: nothing.
        assertEquals("nothing", PlusKeyLogic.normalizeAction("flash_memory"));
        assertEquals("nothing", PlusKeyLogic.normalizeAction("ocrscanner"));
        assertEquals("nothing", PlusKeyLogic.normalizeAction("translate"));
        assertEquals("nothing", PlusKeyLogic.normalizeAction("recording"));
        assertEquals("camera", PlusKeyLogic.normalizeAction("camera"));
    }

    @Test
    public void ringerCyclesRingVibrateSilent() {
        assertEquals(PlusKeyLogic.RINGER_VIBRATE, PlusKeyLogic.nextRinger(PlusKeyLogic.RINGER_NORMAL));
        assertEquals(PlusKeyLogic.RINGER_SILENT, PlusKeyLogic.nextRinger(PlusKeyLogic.RINGER_VIBRATE));
        assertEquals(PlusKeyLogic.RINGER_NORMAL, PlusKeyLogic.nextRinger(PlusKeyLogic.RINGER_SILENT));
    }

    @Test
    public void hapticEffectAndStrengthFollowStock() {
        // Ring mode picks its effect from the mode before the change (spec B.2.4).
        assertEquals(308, PlusKeyLogic.hapticFor("ring_mode", PlusKeyLogic.RINGER_SILENT));
        assertEquals(2000, PlusKeyLogic.hapticStrengthFor(308));
        assertEquals(430, PlusKeyLogic.hapticFor("ring_mode", PlusKeyLogic.RINGER_NORMAL));
        assertEquals(2000, PlusKeyLogic.hapticStrengthFor(430));
        assertEquals(1, PlusKeyLogic.hapticFor("ring_mode", PlusKeyLogic.RINGER_VIBRATE));
        assertEquals(2400, PlusKeyLogic.hapticStrengthFor(1));
        // The others use the default effect; a screenshot and nothing have none.
        assertEquals(1, PlusKeyLogic.hapticFor("flash_light", PlusKeyLogic.RINGER_NORMAL));
        assertEquals(1, PlusKeyLogic.hapticFor("camera", PlusKeyLogic.RINGER_SILENT));
        assertEquals(1, PlusKeyLogic.hapticFor("no_disturb", PlusKeyLogic.RINGER_VIBRATE));
        assertEquals(0, PlusKeyLogic.hapticFor("screen_shot", PlusKeyLogic.RINGER_NORMAL));
        assertEquals(0, PlusKeyLogic.hapticFor("nothing", PlusKeyLogic.RINGER_NORMAL));
        assertEquals(0, PlusKeyLogic.hapticStrengthFor(0));
    }

    @Test
    public void screenOffPlan() {
        assertEquals(PlusKeyLogic.SCREEN_OFF_NOW, PlusKeyLogic.screenOffPlan("ring_mode"));
        assertEquals(PlusKeyLogic.SCREEN_OFF_NOW, PlusKeyLogic.screenOffPlan("no_disturb"));
        assertEquals(PlusKeyLogic.SCREEN_OFF_NOW, PlusKeyLogic.screenOffPlan("flash_light"));
        assertEquals(PlusKeyLogic.SCREEN_OFF_WAIT, PlusKeyLogic.screenOffPlan("camera"));
        assertEquals(PlusKeyLogic.SCREEN_OFF_WAKE_ONLY, PlusKeyLogic.screenOffPlan("screen_shot"));
    }

    @Test
    public void gatingAndDialogs() {
        assertTrue(PlusKeyLogic.pocketExempt("ring_mode"));
        assertFalse(PlusKeyLogic.pocketExempt("flash_light"));
        assertFalse(PlusKeyLogic.shouldUsePocketGuard(null));
        assertFalse(PlusKeyLogic.shouldUsePocketGuard("nothing"));
        assertFalse(PlusKeyLogic.shouldUsePocketGuard("ring_mode"));
        assertTrue(PlusKeyLogic.shouldUsePocketGuard("flash_light"));
        assertTrue(PlusKeyLogic.shouldUsePocketGuard("camera"));
        assertTrue(PlusKeyLogic.shouldUsePocketGuard("no_disturb"));
        assertTrue(PlusKeyLogic.shouldUsePocketGuard("screen_shot"));
        assertFalse(PlusKeyLogic.closesSystemDialogs("ring_mode"));
        assertFalse(PlusKeyLogic.closesSystemDialogs("screen_shot"));
        assertTrue(PlusKeyLogic.closesSystemDialogs("camera"));
    }

    @Test
    public void torchStrengthLevelResolution() {
        assertEquals(0, PlusKeyLogic.resolveTorchStrengthLevel(2, 1));
        assertEquals(0, PlusKeyLogic.resolveTorchStrengthLevel(0, 4));
        assertEquals(0, PlusKeyLogic.resolveTorchStrengthLevel(-1, 4));
        assertEquals(0, PlusKeyLogic.resolveTorchStrengthLevel(5, 4));
        assertEquals(1, PlusKeyLogic.resolveTorchStrengthLevel(1, 4));
        assertEquals(3, PlusKeyLogic.resolveTorchStrengthLevel(3, 4));
        assertEquals(4, PlusKeyLogic.resolveTorchStrengthLevel(4, 4));
    }

    @Test
    public void glowOnlyOnASecondTapWithinFiveSeconds() {
        assertFalse(PlusKeyLogic.showGlow(0, 100_000));          // first ever tap
        assertFalse(PlusKeyLogic.showGlow(100_000, 106_000));    // 6 s later
        assertTrue(PlusKeyLogic.showGlow(100_000, 104_999));
        assertFalse(PlusKeyLogic.showGlow(100_000, 105_000));
    }

    @Test
    public void dndToggle() {
        assertEquals(1, PlusKeyLogic.nextZen(0));
        assertEquals(0, PlusKeyLogic.nextZen(1));
        assertEquals(0, PlusKeyLogic.nextZen(2));
    }
}
