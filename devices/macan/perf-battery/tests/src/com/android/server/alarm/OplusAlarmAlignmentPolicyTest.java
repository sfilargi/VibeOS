/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.alarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OplusAlarmAlignmentPolicyTest {

    private static final long MIN = 60_000L;
    private static final long HOUR = 60L * MIN;

    @Test
    public void wakeFromIdleDowngradedOnlyForThirdPartyApps() {
        final int wakeFlags = OplusAlarmAlignmentPolicy.FLAG_WAKE_FROM_IDLE
                | OplusAlarmAlignmentPolicy.FLAG_STANDALONE;

        // Third-party app: stripped FLAG_WAKE_FROM_IDLE, added FLAG_ALLOW_WHILE_IDLE_UNRESTRICTED.
        final int adjusted = OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(
                wakeFlags, 10234, false);
        assertEquals(0, adjusted & OplusAlarmAlignmentPolicy.FLAG_WAKE_FROM_IDLE);
        assertTrue((adjusted & OplusAlarmAlignmentPolicy.FLAG_ALLOW_WHILE_IDLE_UNRESTRICTED) != 0);
        assertTrue((adjusted & OplusAlarmAlignmentPolicy.FLAG_STANDALONE) != 0);

        // System app and core UID keep FLAG_WAKE_FROM_IDLE untouched.
        assertEquals(wakeFlags, OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(
                wakeFlags, 10050, true));
        assertEquals(wakeFlags, OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(
                wakeFlags, 1000, false));
        assertEquals(wakeFlags, OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(
                wakeFlags, 1001, false));

        // Alarms without FLAG_WAKE_FROM_IDLE are untouched.
        assertEquals(0, OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(0, 10234, false));
    }

    @Test
    public void alignCeilingSnapsToNextGridWithoutFiringEarly() {
        final long fiveMin = OplusAlarmAlignmentPolicy.DEFAULT_ALIGN_INTERVAL_MS;
        final long fifteenMin = OplusAlarmAlignmentPolicy.ACME_ALIGN_INTERVAL_MS;

        // Exact boundary stays unchanged.
        assertEquals(10 * MIN, OplusAlarmAlignmentPolicy.alignCeiling(10 * MIN, 2 * MIN, fiveMin));
        // Mid-window snaps up to next 5-minute tick (never earlier than requested).
        assertEquals(10 * MIN, OplusAlarmAlignmentPolicy.alignCeiling(5 * MIN + 1, 2 * MIN, fiveMin));
        assertEquals(10 * MIN, OplusAlarmAlignmentPolicy.alignCeiling(9 * MIN + 59_000L, 2 * MIN, fiveMin));
        // Requested time in the past snaps forward relative to nowElapsed.
        assertEquals(15 * MIN, OplusAlarmAlignmentPolicy.alignCeiling(3 * MIN, 12 * MIN + 1, fiveMin));
        // ACME 15-minute grid.
        assertEquals(30 * MIN, OplusAlarmAlignmentPolicy.alignCeiling(16 * MIN, 15 * MIN, fifteenMin));
        // Overflow safety.
        assertEquals(Long.MAX_VALUE, OplusAlarmAlignmentPolicy.alignCeiling(
                Long.MAX_VALUE - 10L, 0L, fiveMin));
        // Invalid interval.
        assertEquals(0L, OplusAlarmAlignmentPolicy.alignCeiling(10 * MIN, 0L, 0L));
    }

    @Test
    public void normalModeAlignsThirdPartyInexactAlarmsWhenScreenOffUnplugged() {
        final long now = 10 * MIN;
        final long req = 11 * MIN + 12_000L;

        // Screen off, unplugged -> aligns to 15 min boundary.
        assertEquals(15 * MIN, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, /* screenInteractive */ false, /* charging */ false,
                /* acmeActive */ false, 10200, /* isSystemApp */ false,
                "com.example.news", /* flags */ 0, /* hasAlarmClock */ false,
                /* isPowerSaveWhitelisted */ false, /* alreadyAligned */ false));

        // Screen on -> cleared (0).
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, /* screenInteractive */ true, /* charging */ false,
                false, 10200, false, "com.example.news", 0, false, false, false));

        // Charging -> cleared (0).
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, /* screenInteractive */ false, /* charging */ true,
                false, 10200, false, "com.example.news", 0, false, false, false));
    }

    @Test
    public void exemptionsAreRespectedInNormalAndAcmeModes() {
        final long now = 10 * MIN;
        final long req = 11 * MIN;

        // Alarm clock is always exempt (even in ACME).
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, false, false, true, 10200, false, "com.example.app",
                0, /* hasAlarmClock */ true, false, false));

        // FLAG_IDLE_UNTIL is always exempt.
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, false, false, true, 10200, false, "com.example.app",
                OplusAlarmAlignmentPolicy.FLAG_IDLE_UNTIL, false, false, false));

        // Core UIDs (1000, 1001) are always exempt.
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, false, false, true, 1000, true, "android", 0, false, false, false));

        // Keyword packages (clock/alarm/calendar) & enforced whitelist (Bluetooth/Signal) exempt even in ACME.
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, false, false, true, 10200, false, "com.my.AlarmClock",
                0, false, false, false));
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, false, false, true, 10201, false, "org.thoughtcrime.securesms",
                0, false, false, false));
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, false, false, true, 10202, true, "com.android.bluetooth",
                0, false, false, false));

        // Normal mode spares FLAG_STANDALONE, Doze-whitelisted, and messaging apps.
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, false, false, false, 10203, false, "com.example.exact",
                OplusAlarmAlignmentPolicy.FLAG_STANDALONE, false, false, false));
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, false, false, false, 10204, false, "com.example.exempt",
                0, false, /* isPowerSaveWhitelisted */ true, false));
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, false, false, false, 10205, false, "com.whatsapp",
                0, false, false, false));

        // ACME mode aligns third-party exact & whitelisted alarms onto 15-min grid,
        // while still sparing system exact/whitelisted alarms.
        assertEquals(15 * MIN, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, false, false, /* acmeActive */ true, 10203, /* isSystemApp */ false,
                "com.example.exact", OplusAlarmAlignmentPolicy.FLAG_STANDALONE,
                false, true, false));
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, false, false, /* acmeActive */ true, 10050, /* isSystemApp */ true,
                "com.android.systemui", OplusAlarmAlignmentPolicy.FLAG_STANDALONE,
                false, true, false));
    }

    @Test
    public void horizonCutoffSkipsAlarmsBeyond24HoursUnlessAlreadyAligned() {
        final long now = 10 * MIN;
        final long farReq = now + 24 * HOUR + MIN;

        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                farReq, now, false, false, false, 10200, false, "com.example.news",
                0, false, false, /* alreadyAligned */ false));

        final long aligned = OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                farReq, now, false, false, false, 10200, false, "com.example.news",
                0, false, false, /* alreadyAligned */ true);
        assertTrue(aligned >= farReq);
        assertEquals(0L, aligned % OplusAlarmAlignmentPolicy.DEFAULT_ALIGN_INTERVAL_MS);
    }

    @Test
    public void acmeRequiresScreenOffUnpluggedOfflineFor30Minutes() {
        assertFalse(OplusAlarmAlignmentPolicy.shouldActivateAcme(false, false, false, 29 * MIN));
        assertTrue(OplusAlarmAlignmentPolicy.shouldActivateAcme(false, false, false, 30 * MIN));
        assertFalse(OplusAlarmAlignmentPolicy.shouldActivateAcme(true, false, false, 60 * MIN));
        assertFalse(OplusAlarmAlignmentPolicy.shouldActivateAcme(false, true, false, 60 * MIN));
        assertFalse(OplusAlarmAlignmentPolicy.shouldActivateAcme(false, false, true, 60 * MIN));
    }

    @Test
    public void multiUserCoreUidsAreExemptWhileSecondaryUserAppsAreAligned() {
        final long now = 10 * MIN;
        final long req = 11 * MIN;
        final int wakeFlags = OplusAlarmAlignmentPolicy.FLAG_WAKE_FROM_IDLE
                | OplusAlarmAlignmentPolicy.FLAG_STANDALONE;

        // Secondary user (user 10) core UIDs: system=1001000, phone=1001001, bluetooth=1001002.
        for (int coreUid : new int[] {1001000, 1001001, 1001002}) {
            assertTrue(OplusAlarmAlignmentPolicy.isCoreUid(coreUid));
            assertEquals(wakeFlags, OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(
                    wakeFlags, coreUid, false));
            assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                    req, now, false, false, true, coreUid, false, "com.android.phone",
                    0, false, false, false));
        }

        // Secondary user third-party app (user 10, appId 10200 -> uid 1010200) is NOT core.
        final int user10AppUid = 1010200;
        assertFalse(OplusAlarmAlignmentPolicy.isCoreUid(user10AppUid));
        final int adjusted = OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(
                wakeFlags, user10AppUid, false);
        assertEquals(0, adjusted & OplusAlarmAlignmentPolicy.FLAG_WAKE_FROM_IDLE);
        assertEquals(15 * MIN, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                req, now, false, false, false, user10AppUid, false, "com.example.news",
                0, false, false, false));
    }
}
