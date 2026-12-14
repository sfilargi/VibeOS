// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HealthDisplayTest {
    @Test
    public void value() {
        assertEquals(HealthDisplay.Value.PERCENT, HealthDisplay.value(100));
        assertEquals(HealthDisplay.Value.PERCENT, HealthDisplay.value(80));
        assertEquals(HealthDisplay.Value.PERCENT_LOW, HealthDisplay.value(79));
        assertEquals(HealthDisplay.Value.PERCENT_LOW, HealthDisplay.value(1));
        assertEquals(HealthDisplay.Value.CALCULATING, HealthDisplay.value(0));
        assertEquals(HealthDisplay.Value.NOT_OBTAINED, HealthDisplay.value(-1));
        assertEquals(HealthDisplay.Value.NOT_OBTAINED, HealthDisplay.value(Integer.MIN_VALUE));
    }

    @Test
    public void warning() {
        assertEquals(HealthDisplay.Warning.NONE, HealthDisplay.warning(95));
        assertEquals(HealthDisplay.Warning.LOW, HealthDisplay.warning(79));
        assertEquals(HealthDisplay.Warning.CALCULATING, HealthDisplay.warning(0));
        assertEquals(HealthDisplay.Warning.THIRD_PARTY, HealthDisplay.warning(-1));
        assertEquals(HealthDisplay.Warning.ABNORMAL, HealthDisplay.warning(-2));
        assertEquals(HealthDisplay.Warning.UNKNOWN, HealthDisplay.warning(-3));
        // The HAL's missing-node error has no tip.
        assertEquals(HealthDisplay.Warning.NONE, HealthDisplay.warning(Integer.MIN_VALUE));
    }

    @Test
    public void infoRows() {
        assertEquals("2025-06-01", HealthDisplay.info(95, "2025-06-01"));
        assertNull(HealthDisplay.info(95, "-1"));
        assertNull(HealthDisplay.info(95, ""));
        assertNull(HealthDisplay.info(0, "2025-06-01"));
        assertEquals("", HealthDisplay.firstUse(95, "NA"));
        assertEquals("", HealthDisplay.firstUse(95, "-1"));
        assertNull(HealthDisplay.firstUse(-1, "2025-06-01"));
        assertEquals("2025-07-01", HealthDisplay.firstUse(95, "2025-07-01"));
    }

    @Test
    public void firstUseDateWrite() {
        assertTrue(HealthDisplay.needsFirstUseDate(true, "NA"));
        assertTrue(HealthDisplay.needsFirstUseDate(true, "-1"));
        assertFalse(HealthDisplay.needsFirstUseDate(true, "2025-07-01"));
        assertFalse(HealthDisplay.needsFirstUseDate(false, "NA"));
    }
}
