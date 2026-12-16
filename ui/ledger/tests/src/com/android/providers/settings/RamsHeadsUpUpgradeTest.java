/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.providers.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RamsHeadsUpUpgradeTest {

    @Test
    public void gateDisabled_isNoOp() {
        RamsHeadsUpUpgrade.Decision d =
                RamsHeadsUpUpgrade.evaluate(false, null, "1", true);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteHeadsUp());
    }

    @Test
    public void markerAlreadyDone_preservesLaterUserReenable() {
        RamsHeadsUpUpgrade.Decision d =
                RamsHeadsUpUpgrade.evaluate(true, "1", "1", true);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteHeadsUp());
    }

    @Test
    public void ledgerHostMissing_doesNotBurnMarker() {
        RamsHeadsUpUpgrade.Decision d =
                RamsHeadsUpUpgrade.evaluate(true, null, "1", false);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteHeadsUp());
    }

    @Test
    public void otaFromRelease18_flipsHeadsUpFrom1To0AndRecordsMarker() {
        RamsHeadsUpUpgrade.Decision d =
                RamsHeadsUpUpgrade.evaluate(true, null, "1", true);
        assertTrue(d.recordMarker);
        assertTrue(d.shouldWriteHeadsUp());
        assertEquals("0", d.headsUpValue);
    }

    @Test
    public void cleanInstallAlreadyZero_recordsMarkerWithoutRedundantWrite() {
        RamsHeadsUpUpgrade.Decision d =
                RamsHeadsUpUpgrade.evaluate(true, null, "0", true);
        assertTrue(d.recordMarker);
        assertFalse(d.shouldWriteHeadsUp());
        assertNull(d.headsUpValue);
    }
}
