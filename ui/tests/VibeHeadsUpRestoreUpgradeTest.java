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

public class VibeHeadsUpRestoreUpgradeTest {

    @Test
    public void disabledGateIsNoOp() {
        VibeHeadsUpRestoreUpgrade.Decision d =
                VibeHeadsUpRestoreUpgrade.evaluate(false, null, "1", "0");
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteHeadsUp());
        assertNull(d.headsUpValue);
    }

    @Test
    public void alreadyRestoredIsNoOp() {
        VibeHeadsUpRestoreUpgrade.Decision d =
                VibeHeadsUpRestoreUpgrade.evaluate(true, "1", "1", "0");
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteHeadsUp());
    }

    @Test
    public void otaFromLedgerReleaseRestoresHeadsUpOnce() {
        VibeHeadsUpRestoreUpgrade.Decision d =
                VibeHeadsUpRestoreUpgrade.evaluate(true, null, "1", "0");
        assertTrue(d.recordMarker);
        assertTrue(d.shouldWriteHeadsUp());
        assertEquals("1", d.headsUpValue);
    }

    @Test
    public void cleanInstallOrManualDisableWithoutLedgerMarkerStaysUntouched() {
        VibeHeadsUpRestoreUpgrade.Decision cleanOn =
                VibeHeadsUpRestoreUpgrade.evaluate(true, null, null, "1");
        assertTrue(cleanOn.recordMarker);
        assertFalse(cleanOn.shouldWriteHeadsUp());

        VibeHeadsUpRestoreUpgrade.Decision manualOff =
                VibeHeadsUpRestoreUpgrade.evaluate(true, null, null, "0");
        assertTrue(manualOff.recordMarker);
        assertFalse(manualOff.shouldWriteHeadsUp());
    }

    @Test
    public void legacyRestoreMarkerMigratesOncePreservingUserChoice() {
        // Legacy r36 restore marker set -> migrate marker, do not overwrite user's choice, delete legacy.
        VibeHeadsUpRestoreUpgrade.Decision migrated =
                VibeHeadsUpRestoreUpgrade.evaluate(true, null, "1", "1", "0");
        assertTrue(migrated.recordMarker);
        assertFalse(migrated.shouldWriteHeadsUp());
        assertTrue(migrated.deleteLegacyMarkers);

        // Second run with new marker -> complete no-op.
        VibeHeadsUpRestoreUpgrade.Decision second =
                VibeHeadsUpRestoreUpgrade.evaluate(true, "1", null, null, "0");
        assertFalse(second.recordMarker);
        assertFalse(second.shouldWriteHeadsUp());
        assertFalse(second.deleteLegacyMarkers);
    }
}
