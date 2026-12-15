/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.ramexpand;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class RamExpandCoreTest {

    @Test
    public void parsesStockExpandOptions() {
        assertEquals(Arrays.asList(4, 8, 12), RamExpandCore.parseExpandOptions("4,8,12"));
        assertTrue(RamExpandCore.isSupportRamExpand("4,8,12"));
        assertFalse(RamExpandCore.isSupportRamExpand("4"));
        assertFalse(RamExpandCore.isSupportRamExpand(""));
        assertFalse(RamExpandCore.isSupportRamExpand(null));
    }

    @Test
    public void expandCurrRespectsConditionProperty() {
        assertEquals(12, RamExpandCore.getExpandCurr("true", "12"));
        assertEquals(0, RamExpandCore.getExpandCurr("false", "12"));
        assertEquals(0, RamExpandCore.getExpandCurr("true", "0"));
        assertEquals(0, RamExpandCore.getExpandCurr("true", "bad"));
    }

    @Test
    public void effectiveExpandLvlMatchesSwapsizeIndex() {
        assertEquals(0, RamExpandCore.getEffectiveExpandLvl("4,8,12", "4"));
        assertEquals(1, RamExpandCore.getEffectiveExpandLvl("4,8,12", "8"));
        assertEquals(2, RamExpandCore.getEffectiveExpandLvl("4,8,12", "12"));
        assertEquals(0, RamExpandCore.getEffectiveExpandLvl("4,8,12", "0"));
    }

    @Test
    public void storageThresholdMatchesStock19GiB() {
        long gib = RamExpandCore.BYTES_PER_GIB;
        assertTrue(RamExpandCore.isDataDirectoryEnough("19", 19L * gib));
        assertTrue(RamExpandCore.isDataDirectoryEnough("19", 100L * gib));
        assertFalse(RamExpandCore.isDataDirectoryEnough("19", 19L * gib - 1L));
        assertFalse(RamExpandCore.isDataDirectoryEnough("", 100L * gib));
        // Overflow guard: huge storage.min must not wrap around to negative and pass.
        assertFalse(RamExpandCore.isDataDirectoryEnough(
                Long.toString(Long.MAX_VALUE / gib + 1L), 100L * gib));
        assertFalse(RamExpandCore.isDataDirectoryEnough(Long.toString(Long.MAX_VALUE), 100L * gib));
    }

    @Test
    public void pendingChangeDetectionMatchesStock() {
        // Active 12 GB, user keeps enabled + lvl 2 (12 GB) -> no reboot needed.
        assertFalse(RamExpandCore.isUserSetIneffective(true, 2, "4,8,12", "true", "12"));
        // Active 12 GB, user switches to lvl 1 (8 GB) -> reboot needed.
        assertTrue(RamExpandCore.isUserSetIneffective(true, 1, "4,8,12", "true", "12"));
        // Active 12 GB, user toggles off -> reboot needed.
        assertTrue(RamExpandCore.isUserSetIneffective(false, 2, "4,8,12", "true", "12"));
        // Active 0 GB (off), user toggles off -> no reboot needed.
        assertFalse(RamExpandCore.isUserSetIneffective(false, 2, "4,8,12", "false", "0"));
        // Active 0 GB (off), user toggles on lvl 0 (4 GB) -> reboot needed.
        assertTrue(RamExpandCore.isUserSetIneffective(true, 0, "4,8,12", "false", "0"));
    }

    @Test
    public void physicalRamTierAndSummaryFormat() {
        assertEquals(12, RamExpandCore.classifyPhysicalRamGb(11_700_000L * 1024L));
        assertEquals(16, RamExpandCore.classifyPhysicalRamGb(15_800_000L * 1024L));
        assertEquals("12 GB + 12 GB", RamExpandCore.formatAboutPhoneSummary(12, 12));
        assertEquals("16 GB + 8 GB", RamExpandCore.formatAboutPhoneSummary(16, 8));
        assertEquals("16 GB", RamExpandCore.formatAboutPhoneSummary(16, 0));
    }
}
