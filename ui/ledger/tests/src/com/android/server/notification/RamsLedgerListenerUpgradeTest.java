/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.server.notification;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RamsLedgerListenerUpgradeTest {

    @Test
    public void gateDisabled_isNoOp() {
        RamsLedgerListenerUpgrade.Decision d =
                RamsLedgerListenerUpgrade.evaluate(false, 0, false, true, false, false);
        assertFalse(d.grantListener);
        assertFalse(d.recordMarker);
    }

    @Test
    public void profileUser_isSkipped() {
        RamsLedgerListenerUpgrade.Decision d =
                RamsLedgerListenerUpgrade.evaluate(true, 0, true, true, false, false);
        assertFalse(d.grantListener);
        assertFalse(d.recordMarker);
    }

    @Test
    public void markerAlreadyDone_preservesUserRevocation() {
        RamsLedgerListenerUpgrade.Decision d =
                RamsLedgerListenerUpgrade.evaluate(true, 1, false, true, false, false);
        assertFalse(d.grantListener);
        assertFalse(d.recordMarker);
    }

    @Test
    public void defaultComponentMissing_doesNotBurnMarker() {
        RamsLedgerListenerUpgrade.Decision d =
                RamsLedgerListenerUpgrade.evaluate(true, 0, false, false, false, false);
        assertFalse(d.grantListener);
        assertFalse(d.recordMarker);
    }

    @Test
    public void otaFromRelease18_grantsListenerAndRecordsMarker() {
        RamsLedgerListenerUpgrade.Decision d =
                RamsLedgerListenerUpgrade.evaluate(true, 0, false, true, false, false);
        assertTrue(d.grantListener);
        assertTrue(d.recordMarker);
    }

    @Test
    public void alreadyAllowedOrUserSet_preservesChoiceAndRecordsMarker() {
        RamsLedgerListenerUpgrade.Decision allowed =
                RamsLedgerListenerUpgrade.evaluate(true, 0, false, true, true, false);
        assertFalse(allowed.grantListener);
        assertTrue(allowed.recordMarker);

        RamsLedgerListenerUpgrade.Decision userRevoked =
                RamsLedgerListenerUpgrade.evaluate(true, 0, false, true, false, true);
        assertFalse(userRevoked.grantListener);
        assertTrue(userRevoked.recordMarker);
    }
}
