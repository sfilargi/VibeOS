// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TouchNodeLogicTest {
    @Test
    public void panelDirectionMatchesStockRotationMapping() {
        assertEquals("0", TouchNodeLogic.panelDirectionForRotation(0));
        assertEquals("1", TouchNodeLogic.panelDirectionForRotation(1));
        assertEquals("0", TouchNodeLogic.panelDirectionForRotation(2));
        assertEquals("2", TouchNodeLogic.panelDirectionForRotation(3));
        assertNull(TouchNodeLogic.panelDirectionForRotation(-1));
        assertNull(TouchNodeLogic.panelDirectionForRotation(4));
    }

    @Test
    public void smartTouchEncodeDecodeAndNodeValue() {
        assertEquals("00", TouchNodeLogic.smartTouchEncode(false, false));
        assertEquals("01", TouchNodeLogic.smartTouchEncode(false, true));
        assertEquals("10", TouchNodeLogic.smartTouchEncode(true, false));
        assertEquals("11", TouchNodeLogic.smartTouchEncode(true, true));

        assertEquals("0", TouchNodeLogic.smartTouchNodeValue("00"));
        assertEquals("1", TouchNodeLogic.smartTouchNodeValue("01"));
        assertEquals("2", TouchNodeLogic.smartTouchNodeValue("10"));
        assertEquals("3", TouchNodeLogic.smartTouchNodeValue("11"));

        assertFalse(TouchNodeLogic.smartTouchBagEnabled("01"));
        assertTrue(TouchNodeLogic.smartTouchMembraneEnabled("01"));
        assertTrue(TouchNodeLogic.smartTouchBagEnabled("10"));
        assertFalse(TouchNodeLogic.smartTouchMembraneEnabled("10"));
        assertTrue(TouchNodeLogic.smartTouchBagEnabled("11"));
        assertTrue(TouchNodeLogic.smartTouchMembraneEnabled("11"));

        assertEquals("01", TouchNodeLogic.smartTouchClearBag("11"));
        assertEquals("00", TouchNodeLogic.smartTouchClearBag("10"));
        assertEquals("01", TouchNodeLogic.smartTouchClearBag("01"));
        assertEquals("00", TouchNodeLogic.smartTouchClearBag(null));
    }

    @Test
    public void smartTouchInvalidInputsFallbackSafely() {
        assertFalse(TouchNodeLogic.isValidSmartTouchBits(null));
        assertFalse(TouchNodeLogic.isValidSmartTouchBits(""));
        assertFalse(TouchNodeLogic.isValidSmartTouchBits("0"));
        assertFalse(TouchNodeLogic.isValidSmartTouchBits("000"));
        assertFalse(TouchNodeLogic.isValidSmartTouchBits("12"));
        assertEquals("0", TouchNodeLogic.smartTouchNodeValue(null));
        assertEquals("0", TouchNodeLogic.smartTouchNodeValue("xx"));
        assertFalse(TouchNodeLogic.smartTouchBagEnabled("xx"));
        assertFalse(TouchNodeLogic.smartTouchMembraneEnabled("xx"));
    }

    @Test
    public void chargerNodesForPlugged() {
        assertArrayEquals(new int[] {0, 0}, TouchNodeLogic.chargerNodesForPlugged(0));
        assertArrayEquals(new int[] {1, 0},
                TouchNodeLogic.chargerNodesForPlugged(TouchNodeLogic.PLUGGED_AC));
        assertArrayEquals(new int[] {1, 0},
                TouchNodeLogic.chargerNodesForPlugged(TouchNodeLogic.PLUGGED_USB));
        assertArrayEquals(new int[] {0, 1},
                TouchNodeLogic.chargerNodesForPlugged(TouchNodeLogic.PLUGGED_WIRELESS));
        // Wired takes precedence if both bits were ever set, matching stock's if/else-if.
        assertArrayEquals(new int[] {1, 0},
                TouchNodeLogic.chargerNodesForPlugged(
                        TouchNodeLogic.PLUGGED_AC | TouchNodeLogic.PLUGGED_WIRELESS));
    }

    @Test
    public void recliningNodeValueTruncatesToIntString() {
        assertEquals("0", TouchNodeLogic.recliningNodeValue(0.0f));
        assertEquals("1", TouchNodeLogic.recliningNodeValue(1.0f));
        assertEquals("2", TouchNodeLogic.recliningNodeValue(2.9f));
    }

    @Test
    public void deadlineHelpersUseTwelveHourTimeout() {
        assertEquals(12L * 3600L * 1000L, TouchNodeLogic.AUTO_OFF_DURATION_MS);
        long now = 1_700_000_000_000L;
        assertFalse(TouchNodeLogic.isDeadlineExpired(now, TouchNodeLogic.NO_DEADLINE));
        assertEquals(now + TouchNodeLogic.AUTO_OFF_DURATION_MS,
                TouchNodeLogic.effectiveDeadline(now, TouchNodeLogic.NO_DEADLINE));

        long future = now + 60_000L;
        assertFalse(TouchNodeLogic.isDeadlineExpired(now, future));
        assertEquals(future, TouchNodeLogic.effectiveDeadline(now, future));

        assertTrue(TouchNodeLogic.isDeadlineExpired(now, now));
        assertTrue(TouchNodeLogic.isDeadlineExpired(now, now - 1L));
    }

    @Test
    public void imeCommandsMatchStockWindowStateAndEffectTouch() {
        assertEquals("mod para_V2 set_ime_showing:1",
                TouchNodeLogic.edgeImeShowingCommand(true));
        assertEquals("mod para_V2 set_ime_showing:0",
                TouchNodeLogic.edgeImeShowingCommand(false));
        assertEquals("oplus.inputting_method", TouchNodeLogic.IME_EFFECT_SCENE_PKG);
    }
}
