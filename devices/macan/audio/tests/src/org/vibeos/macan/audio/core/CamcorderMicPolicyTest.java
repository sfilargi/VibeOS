// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class CamcorderMicPolicyTest {

    @Test
    public void quantizesAnglesMatchingStockFormula() {
        assertEquals(0, CamcorderMicPolicy.quantizeOrientation(0));
        assertEquals(0, CamcorderMicPolicy.quantizeOrientation(44));
        assertEquals(90, CamcorderMicPolicy.quantizeOrientation(45));
        assertEquals(90, CamcorderMicPolicy.quantizeOrientation(134));
        assertEquals(180, CamcorderMicPolicy.quantizeOrientation(135));
        assertEquals(270, CamcorderMicPolicy.quantizeOrientation(225));
        assertEquals(0, CamcorderMicPolicy.quantizeOrientation(315));
        assertEquals(-1, CamcorderMicPolicy.quantizeOrientation(-1));
    }

    @Test
    public void macanDefaultMicConfig2Maps90To0AndOthersTo1() {
        assertEquals(1, CamcorderMicPolicy.switchMicConfigValue(0, 2));
        assertEquals(0, CamcorderMicPolicy.switchMicConfigValue(90, 2));
        assertEquals(1, CamcorderMicPolicy.switchMicConfigValue(180, 2));
        assertEquals(1, CamcorderMicPolicy.switchMicConfigValue(270, 2));
    }

    @Test
    public void emitsVendorAudioRecordOrientationOnlyOnQuantizedChange() {
        CamcorderMicPolicy policy = new CamcorderMicPolicy();
        assertNull(policy.onOrientationChanged(-1));
        assertEquals("vendor_audiorecord_orientation=0", policy.onOrientationChanged(10));
        assertNull(policy.onOrientationChanged(20));
        assertEquals("vendor_audiorecord_orientation=90", policy.onOrientationChanged(85));
        policy.reset();
        assertEquals("vendor_audiorecord_orientation=90", policy.onOrientationChanged(90));
    }
}
