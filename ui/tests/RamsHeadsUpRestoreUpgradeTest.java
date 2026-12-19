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

public class RamsHeadsUpRestoreUpgradeTest {

    @Test
    public void disabledGateIsNoOp() {
        RamsHeadsUpRestoreUpgrade.Decision d =
                RamsHeadsUpRestoreUpgrade.evaluate(false, null, "1", "0");
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteHeadsUp());
        assertNull(d.headsUpValue);
    }

    @Test
    public void alreadyRestoredIsNoOp() {
        RamsHeadsUpRestoreUpgrade.Decision d =
                RamsHeadsUpRestoreUpgrade.evaluate(true, "1", "1", "0");
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteHeadsUp());
    }

    @Test
    public void otaFromLedgerReleaseRestoresHeadsUpOnce() {
        RamsHeadsUpRestoreUpgrade.Decision d =
                RamsHeadsUpRestoreUpgrade.evaluate(true, null, "1", "0");
        assertTrue(d.recordMarker);
        assertTrue(d.shouldWriteHeadsUp());
        assertEquals("1", d.headsUpValue);
    }

    @Test
    public void cleanInstallOrManualDisableWithoutLedgerMarkerStaysUntouched() {
        RamsHeadsUpRestoreUpgrade.Decision cleanOn =
                RamsHeadsUpRestoreUpgrade.evaluate(true, null, null, "1");
        assertTrue(cleanOn.recordMarker);
        assertFalse(cleanOn.shouldWriteHeadsUp());

        RamsHeadsUpRestoreUpgrade.Decision manualOff =
                RamsHeadsUpRestoreUpgrade.evaluate(true, null, null, "0");
        assertTrue(manualOff.recordMarker);
        assertFalse(manualOff.shouldWriteHeadsUp());
    }
}
