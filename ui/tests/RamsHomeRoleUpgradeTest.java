/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.policy.role;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class RamsHomeRoleUpgradeTest {

    @Test
    public void gateDisabled_isCompleteNoOp() {
        RamsHomeRoleUpgrade.Decision d = RamsHomeRoleUpgrade.evaluate(
                false,
                null,
                true,
                Collections.singletonList(RamsHomeRoleUpgrade.LEGACY_HOME_PACKAGE),
                true);
        assertFalse(d.promoteTarget);
        assertFalse(d.recordMarker);
    }

    @Test
    public void markerAlreadyDone_neverOverridesLaterSwitchBackToLauncher3() {
        RamsHomeRoleUpgrade.Decision d = RamsHomeRoleUpgrade.evaluate(
                true,
                RamsHomeRoleUpgrade.MARKER_DONE,
                true,
                Collections.singletonList(RamsHomeRoleUpgrade.LEGACY_HOME_PACKAGE),
                true);
        assertFalse(d.promoteTarget);
        assertFalse(d.recordMarker);
    }

    @Test
    public void nonDoneMarkerValues_stillEvaluate() {
        for (String marker : new String[] {null, "", "0", "2", "true"}) {
            RamsHomeRoleUpgrade.Decision d = RamsHomeRoleUpgrade.evaluate(
                    true,
                    marker,
                    true,
                    Collections.singletonList(RamsHomeRoleUpgrade.LEGACY_HOME_PACKAGE),
                    true);
            assertTrue("Expected promotion for marker=" + marker, d.promoteTarget);
            assertTrue("Expected marker write for marker=" + marker, d.recordMarker);
        }
    }

    @Test
    public void profileWithoutHomeRole_isSkippedWithoutBurningMarker() {
        RamsHomeRoleUpgrade.Decision d = RamsHomeRoleUpgrade.evaluate(
                true,
                null,
                false,
                Collections.emptyList(),
                true);
        assertFalse(d.promoteTarget);
        assertFalse(d.recordMarker);
    }

    @Test
    public void targetNotInstalled_doesNotBurnMarker() {
        RamsHomeRoleUpgrade.Decision d = RamsHomeRoleUpgrade.evaluate(
                true,
                null,
                true,
                Collections.singletonList(RamsHomeRoleUpgrade.LEGACY_HOME_PACKAGE),
                false);
        assertFalse(d.promoteTarget);
        assertFalse(d.recordMarker);
    }

    @Test
    public void emptyOrNullHolders_doesNotBurnMarker() {
        RamsHomeRoleUpgrade.Decision dNull = RamsHomeRoleUpgrade.evaluate(
                true, null, true, null, true);
        assertFalse(dNull.promoteTarget);
        assertFalse(dNull.recordMarker);

        RamsHomeRoleUpgrade.Decision dEmpty = RamsHomeRoleUpgrade.evaluate(
                true, null, true, Collections.emptyList(), true);
        assertFalse(dEmpty.promoteTarget);
        assertFalse(dEmpty.recordMarker);
    }

    @Test
    public void otaUpgradeFromLauncher3_promotesRamsLauncherAndRecordsMarker() {
        RamsHomeRoleUpgrade.Decision d = RamsHomeRoleUpgrade.evaluate(
                true,
                null,
                true,
                Collections.singletonList("com.android.launcher3"),
                true);
        assertTrue(d.promoteTarget);
        assertTrue(d.recordMarker);
        assertTrue(RamsHomeRoleUpgrade.shouldRecordMarkerAfterExecution(d, true));
        assertFalse(RamsHomeRoleUpgrade.shouldRecordMarkerAfterExecution(d, false));
    }

    @Test
    public void cleanBootAlreadyRamsLauncher_leavesUntouchedAndRecordsMarker() {
        RamsHomeRoleUpgrade.Decision d = RamsHomeRoleUpgrade.evaluate(
                true,
                null,
                true,
                Collections.singletonList("org.vibeos.launcher"),
                true);
        assertFalse(d.promoteTarget);
        assertTrue(d.recordMarker);
        assertTrue(RamsHomeRoleUpgrade.shouldRecordMarkerAfterExecution(d, false));
    }

    @Test
    public void thirdPartyLauncher_leftAloneAndRecordsMarker() {
        RamsHomeRoleUpgrade.Decision d = RamsHomeRoleUpgrade.evaluate(
                true,
                null,
                true,
                Collections.singletonList("com.teslacoilsw.launcher"),
                true);
        assertFalse(d.promoteTarget);
        assertTrue(d.recordMarker);
        assertTrue(RamsHomeRoleUpgrade.shouldRecordMarkerAfterExecution(d, false));
    }

    @Test
    public void multipleHolders_notOverridden() {
        RamsHomeRoleUpgrade.Decision d = RamsHomeRoleUpgrade.evaluate(
                true,
                null,
                true,
                Arrays.asList("com.android.launcher3", "com.example.other"),
                true);
        assertFalse(d.promoteTarget);
        assertTrue(d.recordMarker);
    }

    @Test
    public void shouldRecordMarkerAfterExecution_handlesNullAndNoOp() {
        assertFalse(RamsHomeRoleUpgrade.shouldRecordMarkerAfterExecution(null, true));
        RamsHomeRoleUpgrade.Decision noOp = new RamsHomeRoleUpgrade.Decision(false, false);
        assertFalse(RamsHomeRoleUpgrade.shouldRecordMarkerAfterExecution(noOp, true));
        assertFalse(RamsHomeRoleUpgrade.shouldRecordMarkerAfterExecution(noOp, false));
    }

    @Test
    public void lifecycleDispatch_systemUserOnStartAndNonSystemUsersOnSwitchOrUnlock() {
        assertTrue(RamsHomeRoleUpgrade.shouldRunOnUserStarting(0));
        assertFalse(RamsHomeRoleUpgrade.shouldRunOnUserSwitchingOrUnlocking(0));

        for (int secondaryUserId : new int[] {10, 11, 12, 99}) {
            assertFalse(
                    "Non-system user " + secondaryUserId + " must not run in parallel onUserStarting",
                    RamsHomeRoleUpgrade.shouldRunOnUserStarting(secondaryUserId));
            assertTrue(
                    "Non-system user " + secondaryUserId + " must run in serial switch/unlock",
                    RamsHomeRoleUpgrade.shouldRunOnUserSwitchingOrUnlocking(secondaryUserId));
        }
    }

    @Test
    public void multiUserMultiBootLifecycle_withRetryAndUserOverride() {
        // User 0: OTA from Launcher3, transient failure on boot 1 -> retried on boot 2 ->
        // user manually switches back to Launcher3 -> boot 3 preserves user's choice.
        String user0Marker = null;
        String user0Holder = "com.android.launcher3";

        RamsHomeRoleUpgrade.Decision u0Boot1 = RamsHomeRoleUpgrade.evaluate(
                true, user0Marker, true, Collections.singletonList(user0Holder), true);
        assertTrue(u0Boot1.promoteTarget);
        // Simulate transient RoleManager failure/timeout on boot 1.
        if (RamsHomeRoleUpgrade.shouldRecordMarkerAfterExecution(u0Boot1, false)) {
            user0Marker = RamsHomeRoleUpgrade.MARKER_DONE;
        }
        assertFalse(RamsHomeRoleUpgrade.MARKER_DONE.equals(user0Marker));

        // Boot 2 retries and succeeds.
        RamsHomeRoleUpgrade.Decision u0Boot2 = RamsHomeRoleUpgrade.evaluate(
                true, user0Marker, true, Collections.singletonList(user0Holder), true);
        assertTrue(u0Boot2.promoteTarget);
        user0Holder = RamsHomeRoleUpgrade.TARGET_HOME_PACKAGE;
        if (RamsHomeRoleUpgrade.shouldRecordMarkerAfterExecution(u0Boot2, true)) {
            user0Marker = RamsHomeRoleUpgrade.MARKER_DONE;
        }
        assertTrue(RamsHomeRoleUpgrade.MARKER_DONE.equals(user0Marker));

        // User 0 manually switches back to Launcher3 in Settings.
        user0Holder = "com.android.launcher3";
        RamsHomeRoleUpgrade.Decision u0Boot3 = RamsHomeRoleUpgrade.evaluate(
                true, user0Marker, true, Collections.singletonList(user0Holder), true);
        assertFalse(u0Boot3.promoteTarget);
        assertFalse(u0Boot3.recordMarker);

        // User 10: OTA with third-party launcher -> left alone and marked done.
        String user10Marker = null;
        RamsHomeRoleUpgrade.Decision u10Boot1 = RamsHomeRoleUpgrade.evaluate(
                true, user10Marker, true, Collections.singletonList("app.lawnchair"), true);
        assertFalse(u10Boot1.promoteTarget);
        assertTrue(RamsHomeRoleUpgrade.shouldRecordMarkerAfterExecution(u10Boot1, false));
        user10Marker = RamsHomeRoleUpgrade.MARKER_DONE;

        // Later user 10 switches to Launcher3 -> never overridden.
        RamsHomeRoleUpgrade.Decision u10Boot2 = RamsHomeRoleUpgrade.evaluate(
                true, user10Marker, true, Collections.singletonList("com.android.launcher3"), true);
        assertFalse(u10Boot2.promoteTarget);
        assertFalse(u10Boot2.recordMarker);
    }

    @Test
    public void roleUpdateTimeout_staysStrictlyBelowUserSwitchTimeoutForSecondaryUsers() {
        assertEquals(
                RamsHomeRoleUpgrade.SYSTEM_USER_TIMEOUT_MILLIS,
                RamsHomeRoleUpgrade.roleUpdateTimeoutMillis(0));
        assertTrue(RamsHomeRoleUpgrade.roleUpdateTimeoutMillis(0) <= 5_000L);

        // AOSP UserController.DEFAULT_USER_SWITCH_TIMEOUT_MS is 3,000 ms.
        for (int secondaryUserId : new int[] {10, 11, 99}) {
            long timeoutMs = RamsHomeRoleUpgrade.roleUpdateTimeoutMillis(secondaryUserId);
            assertEquals(RamsHomeRoleUpgrade.SECONDARY_USER_TIMEOUT_MILLIS, timeoutMs);
            assertTrue(
                    "Secondary user timeout must stay strictly below 3000ms user-switch watchdog",
                    timeoutMs > 0 && timeoutMs < 3_000L);
        }
    }
}
