/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.am;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.android.systemui.vibe.VibeUiGate;

import org.junit.Test;

/**
 * Pure-JVM host unit tests for {@link VibeUiGate} (SystemUI runtime kill switch) and
 * {@link VibeSystemUiCrashGuard} (system_server crash-loop automatic fallback).
 */
public final class VibeSystemUiKillSwitchTest {

    @Test
    public void gate_configDisabled_alwaysReturnsFalse() {
        assertFalse(VibeUiGate.shouldEnable(false, null));
        assertFalse(VibeUiGate.shouldEnable(false, ""));
        assertFalse(VibeUiGate.shouldEnable(false, "1"));
        assertFalse(VibeUiGate.shouldEnable(false, "true"));
        assertFalse(VibeUiGate.shouldEnable(false, "0"));
    }

    @Test
    public void gate_configEnabled_defaultsOnUnlessExplicitlyZero() {
        assertTrue(VibeUiGate.shouldEnable(true, null));
        assertTrue(VibeUiGate.shouldEnable(true, ""));
        assertTrue(VibeUiGate.shouldEnable(true, "1"));
        assertTrue(VibeUiGate.shouldEnable(true, "true"));
        assertTrue(VibeUiGate.shouldEnable(true, "on"));
        assertTrue(VibeUiGate.shouldEnable(true, "00"));
    }

    @Test
    public void gate_configEnabled_zeroDisablesIncludingWhitespace() {
        assertFalse(VibeUiGate.shouldEnable(true, "0"));
        assertFalse(VibeUiGate.shouldEnable(true, " 0 "));
        assertFalse(VibeUiGate.shouldEnable(true, "\t0\n"));
    }

    @Test
    public void constants_matchContractAndBeatRescuePartyThreshold() {
        assertEquals("persist.vibeos.vibe.systemui", VibeUiGate.KILL_SWITCH_PROPERTY);
        assertEquals("0", VibeUiGate.KILL_SWITCH_DISABLED_VALUE);
        assertEquals(VibeUiGate.KILL_SWITCH_PROPERTY, VibeSystemUiCrashGuard.KILL_SWITCH_PROPERTY);
        assertEquals(
                VibeUiGate.KILL_SWITCH_DISABLED_VALUE,
                VibeSystemUiCrashGuard.KILL_SWITCH_DISABLED_VALUE);
        assertEquals("ro.vibeos.ui.vibe", VibeSystemUiCrashGuard.VIBE_UI_GATE_PROPERTY);
        assertEquals("com.android.systemui", VibeSystemUiCrashGuard.SYSTEMUI_PACKAGE);
        // PackageWatchdog triggers RescueParty at 5 failures in 60 s; guard must trip earlier.
        assertEquals(3, VibeSystemUiCrashGuard.CRASH_THRESHOLD);
        assertTrue(VibeSystemUiCrashGuard.CRASH_THRESHOLD < 5);
        assertTrue(VibeSystemUiCrashGuard.CRASH_WINDOW_MS >= 60_000L);
    }

    @Test
    public void crashGuard_activeHelperMatchesSystemUiGate() {
        String[] values = {null, "", "1", "true", "0", " 0 ", "false"};
        for (boolean enabled : new boolean[] {false, true}) {
            for (String val : values) {
                assertEquals(
                        "Mismatch for enabled=" + enabled + " val=" + val,
                        VibeUiGate.shouldEnable(enabled, val),
                        VibeSystemUiCrashGuard.isVibeSystemUiActive(enabled, val));
            }
        }
    }

    @Test
    public void crashGuard_systemUiProcessMatching() {
        assertTrue(
                VibeSystemUiCrashGuard.isSystemUiProcess(
                        "com.android.systemui", "com.android.systemui"));
        assertTrue(
                VibeSystemUiCrashGuard.isSystemUiProcess(
                        "com.android.systemui", "com.android.systemui:screenshot"));
        assertTrue(VibeSystemUiCrashGuard.isSystemUiProcess(null, "com.android.systemui"));
        assertTrue(
                VibeSystemUiCrashGuard.isSystemUiProcess(null, "com.android.systemui:remote"));

        assertFalse(VibeSystemUiCrashGuard.isSystemUiProcess(null, null));
        assertFalse(
                VibeSystemUiCrashGuard.isSystemUiProcess(
                        "com.android.settings", "com.android.settings"));
        assertFalse(
                VibeSystemUiCrashGuard.isSystemUiProcess(
                        "com.android.systemui.fake", "com.android.systemui.fake"));
        assertFalse(VibeSystemUiCrashGuard.isSystemUiProcess(null, "com.android.systemui.fake"));
    }

    @Test
    public void crashGuard_nonVibeDevice_isCompleteNoOp() {
        VibeSystemUiCrashGuard guard = new VibeSystemUiCrashGuard();
        for (int i = 0; i < 5; i++) {
            VibeSystemUiCrashGuard.CrashResult r =
                    guard.onCrash(
                            false,
                            "",
                            "com.android.systemui",
                            "com.android.systemui",
                            1_000L + i * 1_000L);
            assertFalse(r.disableVibeSystemUi);
            assertEquals(0, r.recentCrashCount);
            assertEquals(0, guard.getTrackedCrashCount());
        }
    }

    @Test
    public void crashGuard_alreadyDisabled_clearsWindowAndDoesNotRetrip() {
        VibeSystemUiCrashGuard guard = new VibeSystemUiCrashGuard();
        assertFalse(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 10_000L)
                        .disableVibeSystemUi);
        assertFalse(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 20_000L)
                        .disableVibeSystemUi);
        assertEquals(2, guard.getTrackedCrashCount());

        VibeSystemUiCrashGuard.CrashResult disabled =
                guard.onCrash(true, "0", "com.android.systemui", "com.android.systemui", 25_000L);
        assertFalse(disabled.disableVibeSystemUi);
        assertEquals(0, disabled.recentCrashCount);
        assertEquals(0, guard.getTrackedCrashCount());
    }

    @Test
    public void crashGuard_nonSystemUiCrashesIgnored() {
        VibeSystemUiCrashGuard guard = new VibeSystemUiCrashGuard();
        for (int i = 0; i < 10; i++) {
            VibeSystemUiCrashGuard.CrashResult r =
                    guard.onCrash(
                            true,
                            "",
                            "org.vibeos.launcher",
                            "org.vibeos.launcher",
                            1_000L + i * 500L);
            assertFalse(r.disableVibeSystemUi);
            assertEquals(0, r.recentCrashCount);
        }
        assertEquals(0, guard.getTrackedCrashCount());
    }

    @Test
    public void crashGuard_tripsOnThirdCrashWithinWindow() {
        VibeSystemUiCrashGuard guard = new VibeSystemUiCrashGuard();

        VibeSystemUiCrashGuard.CrashResult c1 =
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 10_000L);
        assertFalse(c1.disableVibeSystemUi);
        assertEquals(1, c1.recentCrashCount);

        VibeSystemUiCrashGuard.CrashResult c2 =
                guard.onCrash(true, "1", "com.android.systemui", "com.android.systemui", 15_000L);
        assertFalse(c2.disableVibeSystemUi);
        assertEquals(2, c2.recentCrashCount);

        VibeSystemUiCrashGuard.CrashResult c3 =
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 20_000L);
        assertTrue(c3.disableVibeSystemUi);
        assertEquals(3, c3.recentCrashCount);
        // Window cleared after tripping so a later re-enable gets a fresh budget.
        assertEquals(0, guard.getTrackedCrashCount());
    }

    @Test
    public void crashGuard_expiredCrashesPrunedFromWindow() {
        VibeSystemUiCrashGuard guard = new VibeSystemUiCrashGuard();

        assertFalse(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 0L)
                        .disableVibeSystemUi);
        assertFalse(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 60_000L)
                        .disableVibeSystemUi);

        // 1 ms past 120_000 ms window -> first crash at t=0 expires, leaving 2 crashes.
        VibeSystemUiCrashGuard.CrashResult c3 =
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 120_001L);
        assertFalse(c3.disableVibeSystemUi);
        assertEquals(2, c3.recentCrashCount);

        // Next crash at 120_002 ms has crashes at 60_000, 120_001, 120_002 -> trips.
        VibeSystemUiCrashGuard.CrashResult c4 =
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 120_002L);
        assertTrue(c4.disableVibeSystemUi);
        assertEquals(3, c4.recentCrashCount);
    }

    @Test
    public void crashGuard_exactWindowBoundaryCountsAsInside() {
        VibeSystemUiCrashGuard guard = new VibeSystemUiCrashGuard();

        assertFalse(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 1_000L)
                        .disableVibeSystemUi);
        assertFalse(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 61_000L)
                        .disableVibeSystemUi);
        VibeSystemUiCrashGuard.CrashResult c3 =
                guard.onCrash(
                        true,
                        "",
                        "com.android.systemui",
                        "com.android.systemui",
                        1_000L + VibeSystemUiCrashGuard.CRASH_WINDOW_MS);
        assertTrue(c3.disableVibeSystemUi);
        assertEquals(3, c3.recentCrashCount);
    }

    @Test
    public void crashGuard_reEnableAfterTripGetsFreshBudget() {
        VibeSystemUiCrashGuard guard = new VibeSystemUiCrashGuard();

        guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 1_000L);
        guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 2_000L);
        assertTrue(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 3_000L)
                        .disableVibeSystemUi);

        // Owner re-enables with persist.vibeos.vibe.systemui=1 without rebooting.
        VibeSystemUiCrashGuard.CrashResult after1 =
                guard.onCrash(true, "1", "com.android.systemui", "com.android.systemui", 4_000L);
        assertFalse(after1.disableVibeSystemUi);
        assertEquals(1, after1.recentCrashCount);

        VibeSystemUiCrashGuard.CrashResult after2 =
                guard.onCrash(true, "1", "com.android.systemui", "com.android.systemui", 5_000L);
        assertFalse(after2.disableVibeSystemUi);
        assertEquals(2, after2.recentCrashCount);

        VibeSystemUiCrashGuard.CrashResult after3 =
                guard.onCrash(true, "1", "com.android.systemui", "com.android.systemui", 6_000L);
        assertTrue(after3.disableVibeSystemUi);
        assertEquals(3, after3.recentCrashCount);
    }

    @Test
    public void crashGuard_nonMonotonicTimestampAndReset() {
        VibeSystemUiCrashGuard guard = new VibeSystemUiCrashGuard();
        guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 50_000L);
        guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 55_000L);

        // Defensive check: backward timestamp discards future entries.
        VibeSystemUiCrashGuard.CrashResult back =
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 10_000L);
        assertFalse(back.disableVibeSystemUi);
        assertEquals(1, back.recentCrashCount);

        guard.reset();
        assertEquals(0, guard.getTrackedCrashCount());
    }

    @Test
    public void legacyKillSwitchPropertyMigration_copiesOnceClearsOldAndIsIdempotent() {
        // Nothing present -> nothing written or cleared.
        VibeSystemUiCrashGuard.MigrationDecision empty =
                VibeSystemUiCrashGuard.computeLegacyKillSwitchMigration("", "");
        assertFalse(empty.shouldWriteNew);
        assertFalse(empty.shouldClearLegacy);

        // Legacy "0" present, new unset -> copy "0" and clear legacy.
        VibeSystemUiCrashGuard.MigrationDecision disabled =
                VibeSystemUiCrashGuard.computeLegacyKillSwitchMigration("0", "");
        assertTrue(disabled.shouldWriteNew);
        assertEquals("0", disabled.newValue);
        assertTrue(disabled.shouldClearLegacy);

        // Second run after legacy cleared -> no-op.
        VibeSystemUiCrashGuard.MigrationDecision second =
                VibeSystemUiCrashGuard.computeLegacyKillSwitchMigration("", "0");
        assertFalse(second.shouldWriteNew);
        assertFalse(second.shouldClearLegacy);

        // New already set -> keep new and clear legacy.
        VibeSystemUiCrashGuard.MigrationDecision conflict =
                VibeSystemUiCrashGuard.computeLegacyKillSwitchMigration("0", "1");
        assertFalse(conflict.shouldWriteNew);
        assertTrue(conflict.shouldClearLegacy);
    }
}
