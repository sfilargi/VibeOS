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

public class RamsNotificationSnoozeUpgradeTest {

    @Test
    public void disabledGateIsNoOp() {
        RamsNotificationSnoozeUpgrade.Decision d =
                RamsNotificationSnoozeUpgrade.evaluate(false, true, null, null);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteSnooze());
        assertNull(d.snoozeValue);
    }

    @Test
    public void alreadyUpgradedIsNoOp() {
        RamsNotificationSnoozeUpgrade.Decision d =
                RamsNotificationSnoozeUpgrade.evaluate(true, true, "1", "0");
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteSnooze());
        assertNull(d.snoozeValue);
    }

    @Test
    public void otaWithUnsetSnoozeEnablesSnoozeOnce() {
        RamsNotificationSnoozeUpgrade.Decision unsetNull =
                RamsNotificationSnoozeUpgrade.evaluate(true, true, null, null);
        assertTrue(unsetNull.recordMarker);
        assertTrue(unsetNull.shouldWriteSnooze());
        assertEquals("1", unsetNull.snoozeValue);

        RamsNotificationSnoozeUpgrade.Decision unsetBlank =
                RamsNotificationSnoozeUpgrade.evaluate(true, true, null, "   ");
        assertTrue(unsetBlank.recordMarker);
        assertTrue(unsetBlank.shouldWriteSnooze());
        assertEquals("1", unsetBlank.snoozeValue);
    }

    @Test
    public void preservesExistingExplicitUserChoiceAndRecordsMarker() {
        RamsNotificationSnoozeUpgrade.Decision userOff =
                RamsNotificationSnoozeUpgrade.evaluate(true, true, null, "0");
        assertTrue(userOff.recordMarker);
        assertFalse(userOff.shouldWriteSnooze());
        assertNull(userOff.snoozeValue);

        RamsNotificationSnoozeUpgrade.Decision userOn =
                RamsNotificationSnoozeUpgrade.evaluate(true, true, null, "1");
        assertTrue(userOn.recordMarker);
        assertFalse(userOn.shouldWriteSnooze());
        assertNull(userOn.snoozeValue);
    }

    @Test
    public void disabledDefaultRecordsMarkerWithoutWriting() {
        RamsNotificationSnoozeUpgrade.Decision d =
                RamsNotificationSnoozeUpgrade.evaluate(true, false, null, null);
        assertTrue(d.recordMarker);
        assertFalse(d.shouldWriteSnooze());
        assertNull(d.snoozeValue);
    }
}
