// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TapToWakeLogicTest {

    @Test
    public void parseHexHandlesPrefixesAndWhitespace() {
        assertEquals(Integer.valueOf(0x10000), TapToWakeLogic.parseHex("0x10000\n"));
        assertEquals(Integer.valueOf(0x2), TapToWakeLogic.parseHex("2"));
        assertNull(TapToWakeLogic.parseHex(""));
        assertNull(TapToWakeLogic.parseHex(null));
    }

    @Test
    public void node39SingleTapCapability() {
        // Decimal first field, as stock BlackScreenGestureUtil and the macan panel ("65536,").
        assertTrue(TapToWakeLogic.supportsSingleTapNode39("65536,"));
        assertTrue(TapToWakeLogic.supportsSingleTapNode39("65536,0\n"));
        assertTrue(TapToWakeLogic.supportsSingleTapNode39("65537"));
        assertFalse(TapToWakeLogic.supportsSingleTapNode39("0,"));
        assertFalse(TapToWakeLogic.supportsSingleTapNode39("2,"));
        assertFalse(TapToWakeLogic.supportsSingleTapNode39(""));
        assertFalse(TapToWakeLogic.supportsSingleTapNode39(null));
    }

    @Test
    public void gestureMaskPrefersSingleTapOverDoubleTap() {
        assertEquals(TapToWakeLogic.MASK_SINGLE_TAP,
                TapToWakeLogic.computeGestureMask(true, true));
        assertEquals(TapToWakeLogic.MASK_SINGLE_TAP,
                TapToWakeLogic.computeGestureMask(false, true));
        assertEquals(TapToWakeLogic.MASK_DOUBLE_TAP,
                TapToWakeLogic.computeGestureMask(true, false));
        assertEquals(0, TapToWakeLogic.computeGestureMask(false, false));
    }

    @Test
    public void parseGestureEventExtractsTypeAndPoint() {
        TapToWakeLogic.GestureEvent ev = TapToWakeLogic.parseGestureEvent("16,500:1200,0:0");
        assertEquals(TapToWakeLogic.GESTURE_SINGLE_TAP, ev.type);
        assertTrue(ev.hasPoint);
        assertEquals(500, ev.x);
        assertEquals(1200, ev.y);

        TapToWakeLogic.GestureEvent dbl = TapToWakeLogic.parseGestureEvent("1");
        assertEquals(TapToWakeLogic.GESTURE_DOUBLE_TAP, dbl.type);
        assertFalse(dbl.hasPoint);
    }

    @Test
    public void singleTapSynthesizerDetectsNearDoubleTap() {
        TapToWakeLogic.SingleTapSynthesizer synth =
                new TapToWakeLogic.SingleTapSynthesizer(1000.0f);
        assertFalse(synth.onSingleTap(100, 100, true, 1000L, true));
        assertTrue(synth.onSingleTap(110, 110, true, 1300L, true));
        // Far second tap resets first tap.
        assertFalse(synth.onSingleTap(100, 100, true, 2000L, true));
        assertFalse(synth.onSingleTap(500, 500, true, 2100L, true));
        // Timed-out second tap does not synthesize.
        assertFalse(synth.onSingleTap(500, 500, true, 2700L, true));
    }
}
