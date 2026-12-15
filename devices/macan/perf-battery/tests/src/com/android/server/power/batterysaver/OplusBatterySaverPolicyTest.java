/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.power.batterysaver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OplusBatterySaverPolicyTest {

    private static final int POLICY_LEVEL_OFF = 0;
    private static final int POLICY_LEVEL_ADAPTIVE = 1;
    private static final int POLICY_LEVEL_FULL = 2;

    @Test
    public void fullAndAdaptiveRelaxStockFields() {
        for (int level : new int[] {POLICY_LEVEL_ADAPTIVE, POLICY_LEVEL_FULL}) {
            assertEquals(
                    OplusBatterySaverPolicy.LOCATION_MODE_NO_CHANGE,
                    OplusBatterySaverPolicy.resolveLocationMode(level, 3, false));
            assertFalse(OplusBatterySaverPolicy.resolveDisableVibration(level, true));
            assertFalse(OplusBatterySaverPolicy.resolveEnableFirewall(level, true));
            assertEquals(
                    OplusBatterySaverPolicy.SOUND_TRIGGER_MODE_ALL_ENABLED,
                    OplusBatterySaverPolicy.resolveSoundTriggerMode(level, 1));
            assertFalse(OplusBatterySaverPolicy.resolveDisableOptionalSensors(level, true));
            assertFalse(OplusBatterySaverPolicy.resolveDisableAod(level, true));
            assertFalse(OplusBatterySaverPolicy.resolveEnableNightMode(level, true));
            assertFalse(OplusBatterySaverPolicy.resolveDisableLaunchBoost(level, true));
        }
    }

    @Test
    public void automotiveProjectionPreservesLocationMode() {
        assertEquals(
                3,
                OplusBatterySaverPolicy.resolveLocationMode(POLICY_LEVEL_FULL, 3, true));
        assertEquals(
                3,
                OplusBatterySaverPolicy.resolveLocationMode(POLICY_LEVEL_ADAPTIVE, 3, true));
    }

    @Test
    public void policyOffLeavesFieldsUntouchedExceptBlindZoneBrightness() {
        assertEquals(3, OplusBatterySaverPolicy.resolveLocationMode(POLICY_LEVEL_OFF, 3, false));
        assertTrue(OplusBatterySaverPolicy.resolveDisableVibration(POLICY_LEVEL_OFF, true));
        assertTrue(OplusBatterySaverPolicy.resolveEnableFirewall(POLICY_LEVEL_OFF, true));
        assertEquals(1, OplusBatterySaverPolicy.resolveSoundTriggerMode(POLICY_LEVEL_OFF, 1));
        assertTrue(OplusBatterySaverPolicy.resolveDisableOptionalSensors(POLICY_LEVEL_OFF, true));
        assertTrue(OplusBatterySaverPolicy.resolveDisableAod(POLICY_LEVEL_OFF, true));
        assertTrue(OplusBatterySaverPolicy.resolveEnableNightMode(POLICY_LEVEL_OFF, true));
        assertTrue(OplusBatterySaverPolicy.resolveDisableLaunchBoost(POLICY_LEVEL_OFF, true));

        assertFalse(OplusBatterySaverPolicy.resolveEnableAdjustBrightness(
                POLICY_LEVEL_OFF, true, false));
        assertFalse(OplusBatterySaverPolicy.resolveEnableAdjustBrightness(
                POLICY_LEVEL_OFF, false, true));
        assertTrue(OplusBatterySaverPolicy.resolveEnableAdjustBrightness(
                POLICY_LEVEL_OFF, true, true));
    }

    @Test
    public void activeBacklightAdjustmentFollowsSetting() {
        assertTrue(OplusBatterySaverPolicy.resolveEnableAdjustBrightness(
                POLICY_LEVEL_FULL, true, false));
        assertFalse(OplusBatterySaverPolicy.resolveEnableAdjustBrightness(
                POLICY_LEVEL_FULL, false, false));
        assertFalse(OplusBatterySaverPolicy.resolveEnableAdjustBrightness(
                POLICY_LEVEL_FULL, false, true));
    }

    @Test
    public void brightnessFactorMatchesStockBatteryLevelTable() {
        assertEquals(0.70f, OplusBatterySaverPolicy.resolveBrightnessFactor(0.5f, 0), 1e-6f);
        assertEquals(0.70f, OplusBatterySaverPolicy.resolveBrightnessFactor(0.5f, 20), 1e-6f);
        assertEquals(0.85f, OplusBatterySaverPolicy.resolveBrightnessFactor(0.5f, 21), 1e-6f);
        assertEquals(0.85f, OplusBatterySaverPolicy.resolveBrightnessFactor(0.5f, 100), 1e-6f);
        // Explicit admin / DeviceConfig factor overrides are preserved verbatim.
        assertEquals(0.60f, OplusBatterySaverPolicy.resolveBrightnessFactor(0.60f, 15), 1e-6f);
        assertEquals(0.5f, OplusBatterySaverPolicy.resolveBrightnessFactor(0.5f, -1), 1e-6f);
    }

    @Test
    public void hapticFeedbackBackupAndRestoreLogic() {
        assertTrue(OplusBatterySaverPolicy.shouldDisableHapticOnEnter(true, true));
        assertFalse(OplusBatterySaverPolicy.shouldDisableHapticOnEnter(false, true));
        assertFalse(OplusBatterySaverPolicy.shouldDisableHapticOnEnter(true, false));

        assertTrue(OplusBatterySaverPolicy.shouldRestoreHapticOnExit(true, false));
        assertFalse(OplusBatterySaverPolicy.shouldRestoreHapticOnExit(true, true));
        assertFalse(OplusBatterySaverPolicy.shouldRestoreHapticOnExit(false, false));

        // Persisted -1 sentinel guards reboot and policy refreshes while Battery Saver is active.
        assertTrue(OplusBatterySaverPolicy.shouldBackupHapticOnEnter(
                OplusBatterySaverPolicy.BACKUP_FEEDBACK_NONE));
        assertFalse(OplusBatterySaverPolicy.shouldBackupHapticOnEnter(0));
        assertFalse(OplusBatterySaverPolicy.shouldBackupHapticOnEnter(1));

        assertTrue(OplusBatterySaverPolicy.shouldRestoreHapticOnExit(1, false));
        assertFalse(OplusBatterySaverPolicy.shouldRestoreHapticOnExit(1, true));
        assertFalse(OplusBatterySaverPolicy.shouldRestoreHapticOnExit(0, false));
        assertFalse(OplusBatterySaverPolicy.shouldRestoreHapticOnExit(
                OplusBatterySaverPolicy.BACKUP_FEEDBACK_NONE, false));

        // backupValueOnEnter only stores 1 when Battery Saver actually disables haptics;
        // if power_save_haptic_state == 0 (customizeSwitch == false), stores 0 so manually
        // turning haptics off during Battery Saver is never undone on exit.
        assertEquals(1, OplusBatterySaverPolicy.backupValueOnEnter(true, true));
        assertEquals(0, OplusBatterySaverPolicy.backupValueOnEnter(true, false));
        assertEquals(0, OplusBatterySaverPolicy.backupValueOnEnter(false, true));
        assertEquals(0, OplusBatterySaverPolicy.backupValueOnEnter(false, false));
        assertFalse(OplusBatterySaverPolicy.shouldRestoreHapticOnExit(
                OplusBatterySaverPolicy.backupValueOnEnter(true, false), false));
        assertFalse(OplusBatterySaverPolicy.shouldBackupHapticOnEnter(
                OplusBatterySaverPolicy.backupValueOnEnter(true, false)));
    }
}
