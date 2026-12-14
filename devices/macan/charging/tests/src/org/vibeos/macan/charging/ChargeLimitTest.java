// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Custom charging limit: VibeOS's on-at-80 % default and stock's picker rules. */
public class ChargeLimitTest {
    @Test
    public void missingSettingsResolveToOnAt80() {
        assertEquals(1, ChargeLimit.resolveSwitch(ChargeLimit.MISSING, false));
        assertEquals(80, ChargeLimit.resolveLevel(ChargeLimit.MISSING));
        // What start-up sends then: the limit state, and the hold once at 80 % on a charger.
        assertEquals("2++1+80", ChgConfig.chgUpLimitState(
                ChargeLimit.resolveSwitch(ChargeLimit.MISSING, false),
                ChargeLimit.resolveLevel(ChargeLimit.MISSING)));
    }

    @Test
    public void storedValuesAreKept() {
        assertEquals(0, ChargeLimit.resolveSwitch(0, false));
        assertEquals(1, ChargeLimit.resolveSwitch(1, true));
        assertEquals(90, ChargeLimit.resolveLevel(90));
        assertEquals(100, ChargeLimit.resolveLevel(100));
    }

    @Test
    public void missingSwitchStaysOffWhenSmartChargingIsOn() {
        assertEquals(0, ChargeLimit.resolveSwitch(ChargeLimit.MISSING, true));
    }

    @Test
    public void pickerShowsStockSteps() {
        assertEquals(80, ChargeLimit.pickerLevel(80));
        assertEquals(85, ChargeLimit.pickerLevel(85));
        assertEquals(85, ChargeLimit.pickerLevel(89));
        assertEquals(100, ChargeLimit.pickerLevel(100));
        assertEquals(100, ChargeLimit.pickerLevel(120));
        // Below 80 stock's picker falls back to the 90 position (and writes 80 back).
        assertEquals(90, ChargeLimit.pickerLevel(70));
        assertEquals(80, ChargeLimit.pickerWriteBack(70));
        assertEquals(100, ChargeLimit.pickerWriteBack(120));
        assertEquals(ChargeLimit.MISSING, ChargeLimit.pickerWriteBack(80));
        assertEquals(ChargeLimit.MISSING, ChargeLimit.pickerWriteBack(100));
    }
}
