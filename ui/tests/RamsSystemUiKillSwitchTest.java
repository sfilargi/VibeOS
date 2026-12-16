/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.am;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.android.systemui.rams.RamsUiGate;

import org.junit.Test;

/**
 * Pure-JVM host unit tests for {@link RamsUiGate} (SystemUI runtime kill switch) and
 * {@link RamsSystemUiCrashGuard} (system_server crash-loop automatic fallback).
 */
public final class RamsSystemUiKillSwitchTest {

    @Test
    public void gate_configDisabled_alwaysReturnsFalse() {
        assertFalse(RamsUiGate.shouldEnable(false, null));
        assertFalse(RamsUiGate.shouldEnable(false, ""));
        assertFalse(RamsUiGate.shouldEnable(false, "1"));
        assertFalse(RamsUiGate.shouldEnable(false, "true"));
        assertFalse(RamsUiGate.shouldEnable(false, "0"));
    }

    @Test
    public void gate_configEnabled_defaultsOnUnlessExplicitlyZero() {
        assertTrue(RamsUiGate.shouldEnable(true, null));
        assertTrue(RamsUiGate.shouldEnable(true, ""));
        assertTrue(RamsUiGate.shouldEnable(true, "1"));
        assertTrue(RamsUiGate.shouldEnable(true, "true"));
        assertTrue(RamsUiGate.shouldEnable(true, "on"));
        assertTrue(RamsUiGate.shouldEnable(true, "00"));
    }

    @Test
    public void gate_configEnabled_zeroDisablesIncludingWhitespace() {
        assertFalse(RamsUiGate.shouldEnable(true, "0"));
        assertFalse(RamsUiGate.shouldEnable(true, " 0 "));
        assertFalse(RamsUiGate.shouldEnable(true, "\t0\n"));
    }

    @Test
    public void constants_matchContractAndBeatRescuePartyThreshold() {
        assertEquals("persist.vibeos.rams.systemui", RamsUiGate.KILL_SWITCH_PROPERTY);
        assertEquals("0", RamsUiGate.KILL_SWITCH_DISABLED_VALUE);
        assertEquals(RamsUiGate.KILL_SWITCH_PROPERTY, RamsSystemUiCrashGuard.KILL_SWITCH_PROPERTY);
        assertEquals(
                RamsUiGate.KILL_SWITCH_DISABLED_VALUE,
                RamsSystemUiCrashGuard.KILL_SWITCH_DISABLED_VALUE);
        assertEquals("ro.vibeos.ui.rams", RamsSystemUiCrashGuard.RAMS_UI_GATE_PROPERTY);
        assertEquals("com.android.systemui", RamsSystemUiCrashGuard.SYSTEMUI_PACKAGE);
        // PackageWatchdog triggers RescueParty at 5 failures in 60 s; guard must trip earlier.
        assertEquals(3, RamsSystemUiCrashGuard.CRASH_THRESHOLD);
        assertTrue(RamsSystemUiCrashGuard.CRASH_THRESHOLD < 5);
        assertTrue(RamsSystemUiCrashGuard.CRASH_WINDOW_MS >= 60_000L);
    }

    @Test
    public void crashGuard_activeHelperMatchesSystemUiGate() {
        String[] values = {null, "", "1", "true", "0", " 0 ", "false"};
        for (boolean enabled : new boolean[] {false, true}) {
            for (String val : values) {
                assertEquals(
                        "Mismatch for enabled=" + enabled + " val=" + val,
                        RamsUiGate.shouldEnable(enabled, val),
                        RamsSystemUiCrashGuard.isRamsSystemUiActive(enabled, val));
            }
        }
    }

    @Test
    public void crashGuard_systemUiProcessMatching() {
        assertTrue(
                RamsSystemUiCrashGuard.isSystemUiProcess(
                        "com.android.systemui", "com.android.systemui"));
        assertTrue(
                RamsSystemUiCrashGuard.isSystemUiProcess(
                        "com.android.systemui", "com.android.systemui:screenshot"));
        assertTrue(RamsSystemUiCrashGuard.isSystemUiProcess(null, "com.android.systemui"));
        assertTrue(
                RamsSystemUiCrashGuard.isSystemUiProcess(null, "com.android.systemui:remote"));

        assertFalse(RamsSystemUiCrashGuard.isSystemUiProcess(null, null));
        assertFalse(
                RamsSystemUiCrashGuard.isSystemUiProcess(
                        "com.android.settings", "com.android.settings"));
        assertFalse(
                RamsSystemUiCrashGuard.isSystemUiProcess(
                        "com.android.systemui.fake", "com.android.systemui.fake"));
        assertFalse(RamsSystemUiCrashGuard.isSystemUiProcess(null, "com.android.systemui.fake"));
    }

    @Test
    public void crashGuard_nonRamsDevice_isCompleteNoOp() {
        RamsSystemUiCrashGuard guard = new RamsSystemUiCrashGuard();
        for (int i = 0; i < 5; i++) {
            RamsSystemUiCrashGuard.CrashResult r =
                    guard.onCrash(
                            false,
                            "",
                            "com.android.systemui",
                            "com.android.systemui",
                            1_000L + i * 1_000L);
            assertFalse(r.disableRamsSystemUi);
            assertEquals(0, r.recentCrashCount);
            assertEquals(0, guard.getTrackedCrashCount());
        }
    }

    @Test
    public void crashGuard_alreadyDisabled_clearsWindowAndDoesNotRetrip() {
        RamsSystemUiCrashGuard guard = new RamsSystemUiCrashGuard();
        assertFalse(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 10_000L)
                        .disableRamsSystemUi);
        assertFalse(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 20_000L)
                        .disableRamsSystemUi);
        assertEquals(2, guard.getTrackedCrashCount());

        RamsSystemUiCrashGuard.CrashResult disabled =
                guard.onCrash(true, "0", "com.android.systemui", "com.android.systemui", 25_000L);
        assertFalse(disabled.disableRamsSystemUi);
        assertEquals(0, disabled.recentCrashCount);
        assertEquals(0, guard.getTrackedCrashCount());
    }

    @Test
    public void crashGuard_nonSystemUiCrashesIgnored() {
        RamsSystemUiCrashGuard guard = new RamsSystemUiCrashGuard();
        for (int i = 0; i < 10; i++) {
            RamsSystemUiCrashGuard.CrashResult r =
                    guard.onCrash(
                            true,
                            "",
                            "org.vibeos.launcher",
                            "org.vibeos.launcher",
                            1_000L + i * 500L);
            assertFalse(r.disableRamsSystemUi);
            assertEquals(0, r.recentCrashCount);
        }
        assertEquals(0, guard.getTrackedCrashCount());
    }

    @Test
    public void crashGuard_tripsOnThirdCrashWithinWindow() {
        RamsSystemUiCrashGuard guard = new RamsSystemUiCrashGuard();

        RamsSystemUiCrashGuard.CrashResult c1 =
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 10_000L);
        assertFalse(c1.disableRamsSystemUi);
        assertEquals(1, c1.recentCrashCount);

        RamsSystemUiCrashGuard.CrashResult c2 =
                guard.onCrash(true, "1", "com.android.systemui", "com.android.systemui", 15_000L);
        assertFalse(c2.disableRamsSystemUi);
        assertEquals(2, c2.recentCrashCount);

        RamsSystemUiCrashGuard.CrashResult c3 =
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 20_000L);
        assertTrue(c3.disableRamsSystemUi);
        assertEquals(3, c3.recentCrashCount);
        // Window cleared after tripping so a later re-enable gets a fresh budget.
        assertEquals(0, guard.getTrackedCrashCount());
    }

    @Test
    public void crashGuard_expiredCrashesPrunedFromWindow() {
        RamsSystemUiCrashGuard guard = new RamsSystemUiCrashGuard();

        assertFalse(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 0L)
                        .disableRamsSystemUi);
        assertFalse(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 60_000L)
                        .disableRamsSystemUi);

        // 1 ms past 120_000 ms window -> first crash at t=0 expires, leaving 2 crashes.
        RamsSystemUiCrashGuard.CrashResult c3 =
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 120_001L);
        assertFalse(c3.disableRamsSystemUi);
        assertEquals(2, c3.recentCrashCount);

        // Next crash at 120_002 ms has crashes at 60_000, 120_001, 120_002 -> trips.
        RamsSystemUiCrashGuard.CrashResult c4 =
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 120_002L);
        assertTrue(c4.disableRamsSystemUi);
        assertEquals(3, c4.recentCrashCount);
    }

    @Test
    public void crashGuard_exactWindowBoundaryCountsAsInside() {
        RamsSystemUiCrashGuard guard = new RamsSystemUiCrashGuard();

        assertFalse(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 1_000L)
                        .disableRamsSystemUi);
        assertFalse(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 61_000L)
                        .disableRamsSystemUi);
        RamsSystemUiCrashGuard.CrashResult c3 =
                guard.onCrash(
                        true,
                        "",
                        "com.android.systemui",
                        "com.android.systemui",
                        1_000L + RamsSystemUiCrashGuard.CRASH_WINDOW_MS);
        assertTrue(c3.disableRamsSystemUi);
        assertEquals(3, c3.recentCrashCount);
    }

    @Test
    public void crashGuard_reEnableAfterTripGetsFreshBudget() {
        RamsSystemUiCrashGuard guard = new RamsSystemUiCrashGuard();

        guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 1_000L);
        guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 2_000L);
        assertTrue(
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 3_000L)
                        .disableRamsSystemUi);

        // Owner re-enables with persist.vibeos.rams.systemui=1 without rebooting.
        RamsSystemUiCrashGuard.CrashResult after1 =
                guard.onCrash(true, "1", "com.android.systemui", "com.android.systemui", 4_000L);
        assertFalse(after1.disableRamsSystemUi);
        assertEquals(1, after1.recentCrashCount);

        RamsSystemUiCrashGuard.CrashResult after2 =
                guard.onCrash(true, "1", "com.android.systemui", "com.android.systemui", 5_000L);
        assertFalse(after2.disableRamsSystemUi);
        assertEquals(2, after2.recentCrashCount);

        RamsSystemUiCrashGuard.CrashResult after3 =
                guard.onCrash(true, "1", "com.android.systemui", "com.android.systemui", 6_000L);
        assertTrue(after3.disableRamsSystemUi);
        assertEquals(3, after3.recentCrashCount);
    }

    @Test
    public void crashGuard_nonMonotonicTimestampAndReset() {
        RamsSystemUiCrashGuard guard = new RamsSystemUiCrashGuard();
        guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 50_000L);
        guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 55_000L);

        // Defensive check: backward timestamp discards future entries.
        RamsSystemUiCrashGuard.CrashResult back =
                guard.onCrash(true, "", "com.android.systemui", "com.android.systemui", 10_000L);
        assertFalse(back.disableRamsSystemUi);
        assertEquals(1, back.recentCrashCount);

        guard.reset();
        assertEquals(0, guard.getTrackedCrashCount());
    }
}
