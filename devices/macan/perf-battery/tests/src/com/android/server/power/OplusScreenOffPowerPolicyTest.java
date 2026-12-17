/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.power;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.android.server.power.OplusScreenOffPowerPolicy.KeyguardCheckAction;

import org.junit.Test;

public class OplusScreenOffPowerPolicyTest {

    @Test
    public void keyguardTimeoutCapTriggersAfterThreeChecksAndGuardsDimOverride() {
        final OplusScreenOffPowerPolicy policy = new OplusScreenOffPowerPolicy();

        assertEquals(OplusScreenOffPowerPolicy.KEYGUARD_INITIAL_CHECK_DELAY_MS,
                policy.onDefaultGroupWake());
        assertFalse(policy.isKeyguardEverUnlocked());
        assertFalse(policy.isKeyguardOverrideActive());

        // Check 1 (7s) and Check 2 (10s) -> RECHECK; Check 3 (13s) -> APPLY_CAP_15S.
        assertEquals(KeyguardCheckAction.RECHECK, policy.evaluateKeyguardTimeoutCheck(
                true, true, false, 60_000L, 60_000L, -1L, false));
        assertEquals(KeyguardCheckAction.RECHECK, policy.evaluateKeyguardTimeoutCheck(
                true, true, false, 60_000L, 60_000L, -1L, false));
        assertEquals(KeyguardCheckAction.APPLY_CAP_15S, policy.evaluateKeyguardTimeoutCheck(
                true, true, false, 60_000L, 60_000L, -1L, false));
        assertTrue(policy.isKeyguardOverrideActive());
        assertEquals(1L, policy.getTotalKeyguardCapsApplied());

        // Guard WM from clobbering 15s override while dimming/dreaming before unlock.
        assertTrue(policy.shouldBlockWindowManagerOverride(
                15_000L, true, OplusScreenOffPowerPolicy.USER_ACTIVITY_SCREEN_DIM));
        assertTrue(policy.shouldBlockWindowManagerOverride(
                15_000L, true, OplusScreenOffPowerPolicy.USER_ACTIVITY_SCREEN_DREAM));
        // Do not block if BRIGHT, non-interactive, or different override value.
        assertFalse(policy.shouldBlockWindowManagerOverride(15_000L, true, 1));
        assertFalse(policy.shouldBlockWindowManagerOverride(15_000L, false,
                OplusScreenOffPowerPolicy.USER_ACTIVITY_SCREEN_DIM));
        assertFalse(policy.shouldBlockWindowManagerOverride(30_000L, true,
                OplusScreenOffPowerPolicy.USER_ACTIVITY_SCREEN_DIM));

        // Unlocking clears override and allows WM changes again.
        assertTrue(policy.onUserPresent());
        assertTrue(policy.isKeyguardEverUnlocked());
        assertFalse(policy.isKeyguardOverrideActive());
        assertFalse(policy.shouldBlockWindowManagerOverride(
                15_000L, true, OplusScreenOffPowerPolicy.USER_ACTIVITY_SCREEN_DIM));
    }

    @Test
    public void keyguardTimeoutCapSkipsAudioCallShortTimeoutAndWmOverride() {
        final OplusScreenOffPowerPolicy policy = new OplusScreenOffPowerPolicy();
        policy.onDefaultGroupWake();

        // Active audio playback resets counter and cancels.
        assertEquals(KeyguardCheckAction.RECHECK, policy.evaluateKeyguardTimeoutCheck(
                true, true, false, 60_000L, 60_000L, -1L, false));
        assertEquals(KeyguardCheckAction.CANCEL, policy.evaluateKeyguardTimeoutCheck(
                true, true, false, 60_000L, 60_000L, -1L, /* audioPlaybackActive */ true));

        // In-call cancels.
        assertEquals(KeyguardCheckAction.CANCEL, policy.evaluateKeyguardTimeoutCheck(
                true, true, /* inCall */ true, 60_000L, 60_000L, -1L, false));

        // User timeout already <= 15 s cancels.
        assertEquals(KeyguardCheckAction.CANCEL, policy.evaluateKeyguardTimeoutCheck(
                true, true, false, 15_000L, 15_000L, -1L, false));

        // Existing WM timeout override cancels.
        assertEquals(KeyguardCheckAction.CANCEL, policy.evaluateKeyguardTimeoutCheck(
                true, true, false, 60_000L, 60_000L, 30_000L, false));

        // Admin-capped effective timeout differing from setting cancels.
        assertEquals(KeyguardCheckAction.CANCEL, policy.evaluateKeyguardTimeoutCheck(
                true, true, false, 30_000L, 60_000L, -1L, false));
    }

    @Test
    public void batterySaverScreenOffTimeoutBackupAndRestore() {
        assertEquals(15_000L, OplusScreenOffPowerPolicy.computeBatterySaverEnterTimeout(
                true, 60_000L));
        assertEquals(-1L, OplusScreenOffPowerPolicy.computeBatterySaverEnterTimeout(
                true, 15_000L));
        assertEquals(-1L, OplusScreenOffPowerPolicy.computeBatterySaverEnterTimeout(
                false, 60_000L));

        // Backup sentinel guard prevents policy refresh/reboot from overwriting active backup.
        assertTrue(OplusScreenOffPowerPolicy.shouldBackupBatterySaverTimeout(-1L));
        assertTrue(OplusScreenOffPowerPolicy.shouldBackupBatterySaverTimeout(0L));
        assertFalse(OplusScreenOffPowerPolicy.shouldBackupBatterySaverTimeout(60_000L));

        // Restore succeeds when user left timeout at 15 s.
        assertEquals(60_000L, OplusScreenOffPowerPolicy.computeBatterySaverExitRestoreTimeout(
                15_000L, 60_000L));
        // If user manually changed timeout while in Battery Saver, do NOT overwrite their choice.
        assertEquals(-1L, OplusScreenOffPowerPolicy.computeBatterySaverExitRestoreTimeout(
                30_000L, 60_000L));
        // Invalid backup does nothing.
        assertEquals(-1L, OplusScreenOffPowerPolicy.computeBatterySaverExitRestoreTimeout(
                15_000L, -1L));
    }

    @Test
    public void systemStuckAlarmAndSyncLocksReleasedAndSyncBlockedUntilWake() {
        final OplusScreenOffPowerPolicy policy = new OplusScreenOffPowerPolicy();
        policy.onDefaultGroupSleep(10_000L, /* powered */ false);

        assertFalse(OplusScreenOffPowerPolicy.isSystemAutoReleaseLock(1000, "*alarm*", 299_999L));
        assertTrue(OplusScreenOffPowerPolicy.isSystemAutoReleaseLock(1000, "*alarm*", 300_000L));
        assertTrue(OplusScreenOffPowerPolicy.isSystemAutoReleaseLock(
                1000, "*sync*/com.android.contacts", 300_000L));
        // Third-party uid 10200 with *sync* tag is NOT auto-released by system rule.
        assertFalse(OplusScreenOffPowerPolicy.isSystemAutoReleaseLock(
                10200, "*sync*/foo", 300_000L));

        assertTrue(policy.canAcquireSyncWakeLock(1000, "*sync*/com.android.contacts"));
        policy.recordSystemLockReleased("*sync*/com.android.contacts");
        assertFalse(policy.canAcquireSyncWakeLock(1000, "*sync*/com.android.contacts"));
        // Unrelated sync tags and *alarm* remain allowed.
        assertTrue(policy.canAcquireSyncWakeLock(1000, "*sync*/other"));
        policy.recordSystemLockReleased("*alarm*");
        assertTrue(policy.canAcquireSyncWakeLock(1000, "*alarm*"));
        assertEquals(2L, policy.getTotalSystemLocksReleased());

        // Waking screen clears blocked sync tags.
        policy.onDefaultGroupWake();
        assertTrue(policy.canAcquireSyncWakeLock(1000, "*sync*/com.android.contacts"));
    }

    @Test
    public void thirdPartyPartialWakeLockPolicingRespectsThresholdAndExemptions() {
        final OplusScreenOffPowerPolicy policy = new OplusScreenOffPowerPolicy();
        policy.onDefaultGroupSleep(1_000L, /* powered */ false);

        // Exempt cases never accumulate or trigger policing.
        assertFalse(policy.noteScreenOffAppWakeLock(
                10200, "com.android.systemui", "AodService:wakeLock",
                400_000L, 60_000L, false, false, 10));
        assertFalse(policy.noteScreenOffAppWakeLock(
                10201, "com.example.whitelisted", "wl",
                400_000L, 60_000L, /* isDozeWhitelisted */ true, false, 10));
        assertFalse(policy.noteScreenOffAppWakeLock(
                10202, "com.example.music", "wl",
                400_000L, 60_000L, false, /* isAudioActiveForUid */ true, 10));
        assertFalse(policy.noteScreenOffAppWakeLock(
                10203, "com.example.nav", "wl",
                400_000L, 60_000L, false, false,
                OplusScreenOffPowerPolicy.PROCESS_STATE_FOREGROUND_SERVICE));
        assertFalse(policy.noteScreenOffAppWakeLock(
                10204, "com.example.bound", "wl",
                400_000L, 60_000L, false, false,
                OplusScreenOffPowerPolicy.PROCESS_STATE_BOUND_FOREGROUND_SERVICE));
        // Secondary-user core UIDs (user 10 system=1001000, phone=1001001) are never policed.
        assertFalse(policy.noteScreenOffAppWakeLock(
                1001000, "android", "wl", 400_000L, 60_000L, false, false, 10));
        assertFalse(policy.noteScreenOffAppWakeLock(
                1001001, "com.android.phone", "wl", 400_000L, 60_000L, false, false, 10));

        // Stock mIntervalCheck = 300 s (5 min).
        assertEquals(300_000L, OplusScreenOffPowerPolicy.PARTIAL_WAKELOCK_CHECK_INTERVAL_MS);

        // Brief 100 ms locks observed at 5 consecutive 300 s scans must NOT be over-charged to 300 s.
        for (int i = 1; i <= 5; i++) {
            assertFalse(policy.noteScreenOffAppWakeLock(
                    10250, "com.example.brief", "brief_wl", 100L, 300_000L, false, false, 10));
        }
        assertFalse(policy.isUidPoliced(10250));

        // Continuous 300 s hold observed at stock 300 s scan interval triggers policing on first scan.
        final long firstDelta = policy.advanceCheckInterval(1_000L + 300_000L);
        assertEquals(300_000L, firstDelta);
        assertTrue(policy.noteScreenOffAppWakeLock(
                10300, "com.example.leaky", "leaky_wl", 300_000L, firstDelta, false, false, 10));
        assertTrue(policy.isUidPoliced(10300));
        assertTrue(policy.hasPolicedUids());
        assertEquals(1L, policy.getTotalUidsPoliced());

        // Shorter repeated locks (e.g. 150 s per 300 s scan) accumulate across two scans to 300 s.
        final long secondDelta = policy.advanceCheckInterval(1_000L + 600_000L);
        assertEquals(300_000L, secondDelta);
        assertFalse(policy.noteScreenOffAppWakeLock(
                10301, "com.example.repeat", "rep_wl", 150_000L, secondDelta, false, false, 10));
        final long thirdDelta = policy.advanceCheckInterval(1_000L + 900_000L);
        assertEquals(300_000L, thirdDelta);
        assertTrue(policy.noteScreenOffAppWakeLock(
                10301, "com.example.repeat", "rep_wl", 150_000L, thirdDelta, false, false, 10));
        assertTrue(policy.isUidPoliced(10301));
        assertEquals(2L, policy.getTotalUidsPoliced());

        // Suppression active while screen off & unplugged, but immediately bypassed if FGS,
        // bound FGS, Doze-whitelisted, active audio/location, audio/AOD tag, or charging.
        assertTrue(policy.shouldDisablePartialWakeLock(10300, false, false, 10));
        assertFalse(policy.shouldDisablePartialWakeLock(
                10300, false, false, OplusScreenOffPowerPolicy.PROCESS_STATE_FOREGROUND_SERVICE));
        assertFalse(policy.shouldDisablePartialWakeLock(
                10300, false, false,
                OplusScreenOffPowerPolicy.PROCESS_STATE_BOUND_FOREGROUND_SERVICE));
        assertFalse(policy.shouldDisablePartialWakeLock(10300, false, true, 10));
        assertFalse(policy.shouldDisablePartialWakeLock(10300, /* powered */ true, false, 10));
        assertFalse(policy.shouldDisablePartialWakeLock(
                10300, "com.example.leaky", "android.media.MediaPlayer",
                false, false, false, 10));
        assertFalse(policy.shouldDisablePartialWakeLock(
                10300, "com.example.leaky", "leaky_wl",
                false, false, /* isAudioOrLocationActiveForUid */ true, 10));
        assertFalse(policy.shouldDisablePartialWakeLock(
                10300, "com.android.systemui", "AodService:wakeLock",
                false, false, false, 10));

        // Plugging in clears policed UIDs.
        assertTrue(policy.onPoweredStateChanged(true, false, 400_000L));
        assertFalse(policy.hasPolicedUids());
        assertFalse(policy.shouldDisablePartialWakeLock(10300, false, false, 10));
    }

    @Test
    public void audioAndAodTagClassificationMatchesStock() {
        assertTrue(OplusScreenOffPowerPolicy.isAudioOutputWakeLock(1041, "AudioMix"));
        assertTrue(OplusScreenOffPowerPolicy.isAudioOutputWakeLock(1041, "AudioOffload"));
        assertTrue(OplusScreenOffPowerPolicy.isAudioOutputWakeLock(10250, "android.media.MediaPlayer"));
        assertFalse(OplusScreenOffPowerPolicy.isAudioOutputWakeLock(1041, "AudioIn"));
        assertTrue(OplusScreenOffPowerPolicy.isAudioWakeLock(1041, "AudioIn"));
        assertFalse(OplusScreenOffPowerPolicy.isAudioOutputWakeLock(10250, "AudioMix"));

        assertTrue(OplusScreenOffPowerPolicy.isLocationWakeLock(1000, "*location*"));
        assertTrue(OplusScreenOffPowerPolicy.isLocationWakeLock(
                1000, "*location*:GnssLocationProvider"));
        assertFalse(OplusScreenOffPowerPolicy.isLocationWakeLock(10250, "*location*"));
        assertFalse(OplusScreenOffPowerPolicy.isLocationWakeLock(1000, "*alarm*"));

        assertTrue(OplusScreenOffPowerPolicy.isAodIgnoredWakeLock(
                "com.android.systemui", "AodService:wakeLock"));
        assertTrue(OplusScreenOffPowerPolicy.isLocationWakeLock(1000, "*location*"));
        assertTrue(OplusScreenOffPowerPolicy.isLocationWakeLock(
                1000, "*location*:GnssLocationProvider"));
        assertFalse(OplusScreenOffPowerPolicy.isLocationWakeLock(10250, "*location*"));
        assertFalse(OplusScreenOffPowerPolicy.isLocationWakeLock(1000, "*alarm*"));

        assertTrue(OplusScreenOffPowerPolicy.isAodIgnoredWakeLock(
                "com.android.systemui", "AODDisplayUtil"));
        assertFalse(OplusScreenOffPowerPolicy.isAodIgnoredWakeLock(
                "com.example.app", "AodService:wakeLock"));
    }
}
