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

public class VibeNotificationSnoozeUpgradeTest {

    @Test
    public void disabledGateIsNoOp() {
        VibeNotificationSnoozeUpgrade.Decision d =
                VibeNotificationSnoozeUpgrade.evaluate(false, true, null, null);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteSnooze());
        assertNull(d.snoozeValue);
    }

    @Test
    public void alreadyUpgradedIsNoOp() {
        VibeNotificationSnoozeUpgrade.Decision d =
                VibeNotificationSnoozeUpgrade.evaluate(true, true, "1", "0");
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteSnooze());
        assertNull(d.snoozeValue);
    }

    @Test
    public void otaWithUnsetSnoozeEnablesSnoozeOnce() {
        VibeNotificationSnoozeUpgrade.Decision unsetNull =
                VibeNotificationSnoozeUpgrade.evaluate(true, true, null, null);
        assertTrue(unsetNull.recordMarker);
        assertTrue(unsetNull.shouldWriteSnooze());
        assertEquals("1", unsetNull.snoozeValue);

        VibeNotificationSnoozeUpgrade.Decision unsetBlank =
                VibeNotificationSnoozeUpgrade.evaluate(true, true, null, "   ");
        assertTrue(unsetBlank.recordMarker);
        assertTrue(unsetBlank.shouldWriteSnooze());
        assertEquals("1", unsetBlank.snoozeValue);
    }

    @Test
    public void preservesExistingExplicitUserChoiceAndRecordsMarker() {
        VibeNotificationSnoozeUpgrade.Decision userOff =
                VibeNotificationSnoozeUpgrade.evaluate(true, true, null, "0");
        assertTrue(userOff.recordMarker);
        assertFalse(userOff.shouldWriteSnooze());
        assertNull(userOff.snoozeValue);

        VibeNotificationSnoozeUpgrade.Decision userOn =
                VibeNotificationSnoozeUpgrade.evaluate(true, true, null, "1");
        assertTrue(userOn.recordMarker);
        assertFalse(userOn.shouldWriteSnooze());
        assertNull(userOn.snoozeValue);
    }

    @Test
    public void disabledDefaultRecordsMarkerWithoutWriting() {
        VibeNotificationSnoozeUpgrade.Decision d =
                VibeNotificationSnoozeUpgrade.evaluate(true, false, null, null);
        assertTrue(d.recordMarker);
        assertFalse(d.shouldWriteSnooze());
        assertNull(d.snoozeValue);
    }

    @Test
    public void legacyMarkerMigratesOncePreservingUserChoice() {
        VibeNotificationSnoozeUpgrade.Decision migrated =
                VibeNotificationSnoozeUpgrade.evaluate(true, true, null, "1", "0");
        assertTrue(migrated.recordMarker);
        assertFalse(migrated.shouldWriteSnooze());
        assertTrue(migrated.deleteLegacyMarker);

        // Second run is a no-op.
        VibeNotificationSnoozeUpgrade.Decision second =
                VibeNotificationSnoozeUpgrade.evaluate(true, true, "1", null, "0");
        assertFalse(second.recordMarker);
        assertFalse(second.shouldWriteSnooze());
        assertFalse(second.deleteLegacyMarker);
    }
}
