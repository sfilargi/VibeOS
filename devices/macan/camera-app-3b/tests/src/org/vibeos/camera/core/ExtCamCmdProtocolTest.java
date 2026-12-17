// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ExtCamCmdProtocolTest {

    @Test
    public void cmdOrdinalsMatchOplusCameraManagerEnum() {
        assertEquals(2, ExtCamCmdProtocol.CMD_PRE_OPEN);
        assertEquals(3, ExtCamCmdProtocol.CMD_PRE_EVLIST);
        assertEquals(6, ExtCamCmdProtocol.CMD_UI_EVENT);
        assertEquals(16, ExtCamCmdProtocol.CMD_OPLUS_IO_PRIORITY);
    }

    @Test
    public void supportBitmaskParsingAndBitCheck() {
        assertEquals("com.oplus.cam.cmd.support.value", ExtCamCmdProtocol.KEY_CAM_CMD_SUPPORT_VALUE);
        assertEquals(7, ExtCamCmdProtocol.parseSupportMask("7"));
        assertEquals(7, ExtCamCmdProtocol.parseSupportMask(" 7 "));
        assertEquals(7, ExtCamCmdProtocol.parseSupportMask(new byte[] {7}));
        assertEquals(0, ExtCamCmdProtocol.parseSupportMask((String) null));
        assertEquals(0, ExtCamCmdProtocol.parseSupportMask(""));
        assertEquals(0, ExtCamCmdProtocol.parseSupportMask("invalid"));
        assertEquals(0, ExtCamCmdProtocol.parseSupportMask("-3"));
        assertEquals(0, ExtCamCmdProtocol.parseSupportMask((byte[]) null));
        assertEquals(0, ExtCamCmdProtocol.parseSupportMask(new byte[0]));

        assertTrue(ExtCamCmdProtocol.isCmdSupported(7, 1)); // PRE_CAPTURE
        assertTrue(ExtCamCmdProtocol.isCmdSupported(7, 2)); // PRE_OPEN
        assertTrue(ExtCamCmdProtocol.isCmdSupported(7, 3)); // PRE_EVLIST
        assertFalse(ExtCamCmdProtocol.isCmdSupported(7, 6)); // PRE_CLOSE disabled on macan
        assertFalse(ExtCamCmdProtocol.isCmdSupported(0, 2));
        assertFalse(ExtCamCmdProtocol.isCmdSupported(7, 0));
    }

    @Test
    public void preOpenAndIoPriorityPayloads() {
        assertArrayEquals(new int[] {0}, ExtCamCmdProtocol.buildPreOpenPayload(0));
        assertArrayEquals(new int[] {3}, ExtCamCmdProtocol.buildPreOpenPayload(3));
        assertArrayEquals(new int[] {4242}, ExtCamCmdProtocol.buildIoPriorityPayload(4242));
        assertNull(ExtCamCmdProtocol.buildIoPriorityPayload(0));
        assertNull(ExtCamCmdProtocol.buildIoPriorityPayload(-5));
    }

    @Test
    public void uiEventZoomEncodingAndBounds() {
        assertArrayEquals(
                new int[] {ExtCamCmdProtocol.UI_EVENT_ZOOM_RATIO, 6000},
                ExtCamCmdProtocol.buildUiEventZoomPayload(ExtCamCmdProtocol.UI_EVENT_ZOOM_RATIO, 0.6f));
        assertArrayEquals(
                new int[] {ExtCamCmdProtocol.UI_EVENT_TAPZOOM_DOWN, 20000},
                ExtCamCmdProtocol.buildUiEventZoomPayload(ExtCamCmdProtocol.UI_EVENT_TAPZOOM_DOWN, 2.0f));
        assertArrayEquals(
                new int[] {ExtCamCmdProtocol.UI_EVENT_DOUBLEFINGERZOOM_DOWN},
                ExtCamCmdProtocol.buildUiEventPayload(ExtCamCmdProtocol.UI_EVENT_DOUBLEFINGERZOOM_DOWN));

        // Ordinals > 13 are rejected by ZoomController::SetUIEvent on macan.
        assertNull(ExtCamCmdProtocol.buildUiEventPayload(14));
        assertNull(ExtCamCmdProtocol.buildUiEventZoomPayload(15, 1.0f));
        assertNull(ExtCamCmdProtocol.buildUiEventZoomPayload(0, 0.0f));
        assertNull(ExtCamCmdProtocol.buildUiEventZoomPayload(0, Float.NaN));
    }

    @Test
    public void preEvListExactStockWireLayout() {
        long ts = 0x00001234_56789ABCL;
        ExtCamCmdProtocol.PreEvDecision d = new ExtCamCmdProtocol.PreEvDecision(
                4,                  // multiFrameCount
                3,                  // preCollectCount
                new int[] {0, 0, -12, 6},
                -1,                 // livephotoEnable
                7,                  // featureType
                28,                 // bracketMode
                0,                  // needFlash
                37,                 // requestFormat
                1,                  // turboRawScene
                new String[] {"turbo_hdr", "mfnr"},
                false,
                new int[] {2, 2, 2, 2},
                0);

        int[] payload = ExtCamCmdProtocol.buildPreEvListPayload(d, ts);
        assertNotNull(payload);
        // n = 8 + k = 12
        assertEquals(12, payload.length);
        assertArrayEquals(
                new int[] {
                    0,          // [0] header
                    4,          // [1] captureNum
                    3,          // [2] zslNum
                    0, 0, -12, 6, // [3..6] captureEVList
                    -1,         // [n-5] livephotoEnable
                    7,          // [n-4] featureType
                    28,         // [n-3] bracketMode
                    0x00001234, // [n-2] ts high 32
                    0x56789ABC  // [n-1] ts low 32
                },
                payload);
    }

    @Test
    public void preEvListFeatureType3ForcesFullZslCount() {
        ExtCamCmdProtocol.PreEvDecision d = new ExtCamCmdProtocol.PreEvDecision(
                6, 1, new int[] {0, 0, 0, 0, -6, 6}, -1, 3, 25, 0, 37, 0, null, false, null, 0);
        int[] payload = ExtCamCmdProtocol.buildPreEvListPayload(d, 100L);
        assertNotNull(payload);
        assertEquals(6, payload[1]); // multiFrameCount
        assertEquals(6, payload[2]); // forced equal to multiFrameCount when featureType == 3
    }

    @Test
    public void preEvListRejectsInvalidOrFlashDecisions() {
        // Flash needed -> skip
        ExtCamCmdProtocol.PreEvDecision flash = new ExtCamCmdProtocol.PreEvDecision(
                3, 3, new int[] {0, 0, 0}, -1, 1, 1, 1, 35, 0, null, false, null, 0);
        assertNull(ExtCamCmdProtocol.buildPreEvListPayload(flash, 100L));

        // Zero preCollectCount -> skip
        ExtCamCmdProtocol.PreEvDecision zeroZsl = new ExtCamCmdProtocol.PreEvDecision(
                3, 0, new int[] {0, 0, 0}, -1, 1, 1, 0, 35, 0, null, false, null, 0);
        assertNull(ExtCamCmdProtocol.buildPreEvListPayload(zeroZsl, 100L));

        // captureNum > 12 -> exceeds camera.oemlayer.v2.so validation limit
        int[] ev13 = new int[13];
        ExtCamCmdProtocol.PreEvDecision tooMany = new ExtCamCmdProtocol.PreEvDecision(
                13, 13, ev13, -1, 1, 1, 0, 35, 0, null, false, null, 0);
        assertNull(ExtCamCmdProtocol.buildPreEvListPayload(tooMany, 100L));

        // captureNum > evList.length -> invalid
        ExtCamCmdProtocol.PreEvDecision mismatch = new ExtCamCmdProtocol.PreEvDecision(
                5, 3, new int[] {0, 0}, -1, 1, 1, 0, 35, 0, null, false, null, 0);
        assertNull(ExtCamCmdProtocol.buildPreEvListPayload(mismatch, 100L));

        // Non-zero decision identity -> stock BaseMode.java:10843 gates CMD_PRE_EVLIST on identity == 0
        ExtCamCmdProtocol.PreEvDecision withId = new ExtCamCmdProtocol.PreEvDecision(
                3, 3, new int[] {0, 0, 0}, -1, 1, 1, 0, 35, 0, null, false, null, 0, 123456L);
        assertNull(ExtCamCmdProtocol.buildPreEvListPayload(withId, 100L));
    }
}
