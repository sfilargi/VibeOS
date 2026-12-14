// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

import org.junit.Test;

/** The extra strings, against the literals quoted from stock in spec A.0-A.4 and H.5. */
public class ChgConfigTest {
    @Test
    public void smartChargingHoldAndRelease() {
        assertEquals("4++1+80+0+80", ChgConfig.smartHold(true));
        assertEquals("4++0+80+0+80", ChgConfig.smartHold(false));
    }

    @Test
    public void chargingLimit() {
        assertEquals("4++1+85+1+85", ChgConfig.regularHold(true, 85));
        assertEquals("4++0+90+1+90", ChgConfig.regularHold(false, 90));
        assertEquals("2++1+80", ChgConfig.chgUpLimitState(1, 80));
        assertEquals("2++0+100", ChgConfig.chgUpLimitState(0, 100));
    }

    @Test
    public void chargingLimitAt80() {
        // Flag 14 (persistent state) on and off, flag 5 (hold at the limit) and its release.
        assertEquals("2++1+80", ChgConfig.chgUpLimitState(1, 80));
        assertEquals("2++0+80", ChgConfig.chgUpLimitState(0, 80));
        assertEquals("4++1+80+1+80", ChgConfig.regularHold(true, 80));
        assertEquals("4++0+80+1+80", ChgConfig.regularHold(false, 80));
    }

    @Test
    public void resumeAt95() {
        assertEquals("3++1+95", ChgConfig.rechgSoc(true));
        assertEquals("3++0+100", ChgConfig.rechgSoc(false));
    }

    @Test
    public void bypass() {
        assertEquals("1+switch=1", ChgConfig.bypass(true));
        assertEquals("1+switch=0", ChgConfig.bypass(false));
    }

    @Test
    public void slowChargeAndFirstUse() {
        assertEquals("60,33,0", ChgConfig.slowChg(ChgConfig.SLOW_PERCENT, ChgConfig.SLOW_WATT, 0));
        assertEquals("1+2026-12-14:2026-12-13", ChgConfig.firstUsageDate("2026-12-14", "2026-12-13"));
    }

    private static long utc(int y, int m, int d) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(y, m - 1, d, 12, 0, 0);
        return c.getTimeInMillis();
    }

    @Test
    public void dateUsesTheWeekYearAsStockDoes() {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        assertEquals("2026-12-14", ChgConfig.date(utc(2026, 12, 14), Locale.US, utc));
        // US weeks start on Sunday 27 Dec 2026, the week of 1 Jan 2027: week-year 2027.
        assertEquals("2026-12-26", ChgConfig.date(utc(2026, 12, 26), Locale.US, utc));
        assertEquals("2027-12-28", ChgConfig.date(utc(2026, 12, 28), Locale.US, utc));
        // ISO weeks (UK): 28 Dec 2026 is in week 53 of 2026.
        assertEquals("2026-12-28", ChgConfig.date(utc(2026, 12, 28), Locale.UK, utc));
    }

    @Test
    public void getterParsing() {
        assertEquals(80, ChgConfig.devicePower("80"));
        assertEquals(80, ChgConfig.devicePower(" 80\n"));
        assertEquals(0, ChgConfig.devicePower(""));
        assertEquals(0, ChgConfig.devicePower("-1x"));
        assertEquals(0, ChgConfig.devicePower(null));
        assertTrue(ChgConfig.ecoDesign("1"));
        assertFalse(ChgConfig.ecoDesign("1\n"));
        assertFalse(ChgConfig.ecoDesign(""));
        assertFalse(ChgConfig.ecoDesign("-1"));
        assertEquals(5, ChgConfig.intOr("5", 0));
        assertEquals(-7, ChgConfig.intOr("switch=1", -7));
    }
}
