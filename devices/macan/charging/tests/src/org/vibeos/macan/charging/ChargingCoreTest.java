// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ChargingCoreTest {

    @Test
    public void chargeLimitDefaultsOnAt80Percent() {
        assertEquals(1, ChargeLimit.resolveSwitch(ChargeLimit.MISSING, false));
        assertEquals(0, ChargeLimit.resolveSwitch(0, false));
        assertEquals(80, ChargeLimit.resolveLevel(ChargeLimit.MISSING));
        assertEquals(90, ChargeLimit.resolveLevel(90));
        assertEquals(80, ChargeLimit.pickerLevel(80));
        assertEquals(90, ChargeLimit.pickerLevel(75));
        assertEquals(100, ChargeLimit.pickerLevel(105));
    }

    @Test
    public void chgConfigWireStringsMatchIChargerContract() {
        assertEquals("4++1+80+1+80", ChgConfig.regularHold(true, 80));
        assertEquals("4++0+80+1+80", ChgConfig.regularHold(false, 80));
        assertEquals("2++1+80", ChgConfig.chgUpLimitState(1, 80));
        assertEquals("2++0+90", ChgConfig.chgUpLimitState(0, 90));
    }
}
