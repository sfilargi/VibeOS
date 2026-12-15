// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package com.android.providers.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

/**
 * Host JVM unit tests for {@link CredentialServiceDefaultUpgrade}.
 */
public class CredentialServiceDefaultUpgradeTest {
    private static final String STAVFIDO2 =
            "org.stavkey.fido2/org.stavkey.fido2.provider.StavCredentialService";
    private static final String BITWARDEN =
            "com.x8bit.bitwarden/com.x8bit.bitwarden.CredentialProviderService";
    private static final String KEEPASS =
            "com.kunzisoft.keepass.free/com.kunzisoft.keepass.credentialprovider.EntrySelectionService";

    private static final String[] DEFAULT_ENABLED = new String[] {STAVFIDO2};
    private static final String[] DEFAULT_PRIMARY = new String[] {STAVFIDO2};

    @Test
    public void gateDisabled_isCompleteNoOp() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                /* gateEnabled= */ false,
                /* markerValue= */ null,
                /* currentEnabled= */ null,
                /* currentPrimary= */ null,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY);

        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteEnabled());
        assertFalse(d.shouldWritePrimary());
        assertNull(d.enabledServices);
        assertNull(d.primaryServices);
    }

    @Test
    public void markerAlreadyDone_neverReEnablesEvenWhenCleared() {
        // User previously turned stavfido2 off ("None") leaving both settings empty or null.
        for (String[] pair : new String[][] {{null, null}, {"", ""}, {"", null}, {null, ""}}) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true,
                    CredentialServiceDefaultUpgrade.MARKER_DONE,
                    pair[0],
                    pair[1],
                    DEFAULT_ENABLED,
                    DEFAULT_PRIMARY);

            assertFalse(d.recordMarker);
            assertFalse(d.shouldWriteEnabled());
            assertFalse(d.shouldWritePrimary());
        }
    }

    @Test
    public void otaUpgrade_bothNull_enablesStavfido2AndMarksDone() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true, null, null, null, DEFAULT_ENABLED, DEFAULT_PRIMARY);

        assertTrue(d.recordMarker);
        assertTrue(d.shouldWriteEnabled());
        assertTrue(d.shouldWritePrimary());
        assertEquals(STAVFIDO2, d.enabledServices);
        assertEquals(STAVFIDO2, d.primaryServices);
    }

    @Test
    public void otaUpgrade_bothEmptyOrWhitespace_enablesStavfido2AndMarksDone() {
        for (String[] pair : new String[][] {{"", ""}, {"", null}, {null, ""}, {"  ", "\t"}}) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true, null, pair[0], pair[1], DEFAULT_ENABLED, DEFAULT_PRIMARY);

            assertTrue(d.recordMarker);
            assertEquals(STAVFIDO2, d.enabledServices);
            assertEquals(STAVFIDO2, d.primaryServices);
        }
    }

    @Test
    public void existingUserWithBothProvidersChosen_leftAloneAndMarkedDone() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true, null, BITWARDEN, BITWARDEN, DEFAULT_ENABLED, DEFAULT_PRIMARY);

        assertTrue(d.recordMarker);
        assertFalse(d.shouldWriteEnabled());
        assertFalse(d.shouldWritePrimary());
    }

    @Test
    public void existingUserWithOnlyEnabledChosen_leftAloneAndMarkedDone() {
        for (String primary : new String[] {null, ""}) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true, null, KEEPASS, primary, DEFAULT_ENABLED, DEFAULT_PRIMARY);

            assertTrue(d.recordMarker);
            assertFalse(d.shouldWriteEnabled());
            assertFalse(d.shouldWritePrimary());
        }
    }

    @Test
    public void existingUserWithOnlyPrimaryChosen_leftAloneAndMarkedDone() {
        for (String enabled : new String[] {null, ""}) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true, null, enabled, BITWARDEN, DEFAULT_ENABLED, DEFAULT_PRIMARY);

            assertTrue(d.recordMarker);
            assertFalse(d.shouldWriteEnabled());
            assertFalse(d.shouldWritePrimary());
        }
    }

    @Test
    public void freshBootAfterV216V219_leavesDefaultsAndMarksDone() {
        // First boot already populated stavfido2 via AOSP v216/v219; upgrade step records marker
        // without rewriting, and a subsequent user disable survives reboot.
        CredentialServiceDefaultUpgrade.Decision firstBoot =
                CredentialServiceDefaultUpgrade.evaluate(
                        true, null, STAVFIDO2, STAVFIDO2, DEFAULT_ENABLED, DEFAULT_PRIMARY);
        assertTrue(firstBoot.recordMarker);
        assertFalse(firstBoot.shouldWriteEnabled());
        assertFalse(firstBoot.shouldWritePrimary());

        CredentialServiceDefaultUpgrade.Decision afterUserDisables =
                CredentialServiceDefaultUpgrade.evaluate(
                        true,
                        CredentialServiceDefaultUpgrade.MARKER_DONE,
                        "",
                        "",
                        DEFAULT_ENABLED,
                        DEFAULT_PRIMARY);
        assertFalse(afterUserDisables.recordMarker);
        assertFalse(afterUserDisables.shouldWriteEnabled());
        assertFalse(afterUserDisables.shouldWritePrimary());
    }

    @Test
    public void emptyOrMissingOverlayArrays_doesNothingAndDoesNotBurnMarker() {
        for (String[][] cfg : new String[][][] {
                {null, null},
                {new String[0], new String[0]},
                {new String[] {"", "   ", null}, new String[] {""}}
        }) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true, null, null, null, cfg[0], cfg[1]);

            assertFalse(d.recordMarker);
            assertFalse(d.shouldWriteEnabled());
            assertFalse(d.shouldWritePrimary());
        }
    }

    @Test
    public void partialOverlay_writesOnlyConfiguredArray() {
        CredentialServiceDefaultUpgrade.Decision enabledOnly =
                CredentialServiceDefaultUpgrade.evaluate(
                        true, null, null, null, DEFAULT_ENABLED, new String[0]);
        assertTrue(enabledOnly.recordMarker);
        assertEquals(STAVFIDO2, enabledOnly.enabledServices);
        assertFalse(enabledOnly.shouldWritePrimary());

        CredentialServiceDefaultUpgrade.Decision primaryOnly =
                CredentialServiceDefaultUpgrade.evaluate(
                        true, null, null, null, new String[0], DEFAULT_PRIMARY);
        assertTrue(primaryOnly.recordMarker);
        assertFalse(primaryOnly.shouldWriteEnabled());
        assertEquals(STAVFIDO2, primaryOnly.primaryServices);
    }

    @Test
    public void multipleDefaultProviders_joinedWithColonAndBlankEntriesSkipped() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                null,
                null,
                null,
                new String[] {STAVFIDO2, "", null, " " + KEEPASS + " "},
                new String[] {STAVFIDO2});

        assertTrue(d.recordMarker);
        assertEquals(STAVFIDO2 + ":" + KEEPASS, d.enabledServices);
        assertEquals(STAVFIDO2, d.primaryServices);
    }

    @Test
    public void nonDoneMarkerValues_stillAllowMigration() {
        for (String marker : new String[] {null, "", "0"}) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true, marker, null, null, DEFAULT_ENABLED, DEFAULT_PRIMARY);
            assertTrue(d.recordMarker);
            assertEquals(STAVFIDO2, d.enabledServices);
            assertEquals(STAVFIDO2, d.primaryServices);
        }
    }

    @Test
    public void multiUserLifecycle_independentPerUserAndNeverOverridesLaterChoice() {
        Map<Integer, Map<String, String>> userSecure = new HashMap<>();
        // User 0: never chose any provider (both absent/null)
        userSecure.put(0, new HashMap<>());
        // User 10 (work profile): already chose Bitwarden
        Map<String, String> u10 = new HashMap<>();
        u10.put("credential_service", BITWARDEN);
        u10.put("credential_service_primary", BITWARDEN);
        userSecure.put(10, u10);
        // User 11 (secondary user): empty strings
        Map<String, String> u11 = new HashMap<>();
        u11.put("credential_service", "");
        u11.put("credential_service_primary", "");
        userSecure.put(11, u11);

        // First boot of Release 18 across all users.
        for (Map<String, String> settings : userSecure.values()) {
            apply(settings);
        }

        assertEquals(STAVFIDO2, userSecure.get(0).get("credential_service"));
        assertEquals(STAVFIDO2, userSecure.get(0).get("credential_service_primary"));
        assertEquals("1", userSecure.get(0).get(CredentialServiceDefaultUpgrade.MARKER_SETTING));

        assertEquals(BITWARDEN, userSecure.get(10).get("credential_service"));
        assertEquals(BITWARDEN, userSecure.get(10).get("credential_service_primary"));
        assertEquals("1", userSecure.get(10).get(CredentialServiceDefaultUpgrade.MARKER_SETTING));

        assertEquals(STAVFIDO2, userSecure.get(11).get("credential_service"));
        assertEquals(STAVFIDO2, userSecure.get(11).get("credential_service_primary"));
        assertEquals("1", userSecure.get(11).get(CredentialServiceDefaultUpgrade.MARKER_SETTING));

        // User 0 turns stavfido2 OFF ("None"); User 10 uninstalls Bitwarden -> cleared.
        userSecure.get(0).put("credential_service", "");
        userSecure.get(0).put("credential_service_primary", "");
        userSecure.get(10).remove("credential_service");
        userSecure.get(10).remove("credential_service_primary");

        // Second boot: migration must NOT re-enable stavfido2 for either user.
        for (Map<String, String> settings : userSecure.values()) {
            apply(settings);
        }

        assertEquals("", userSecure.get(0).get("credential_service"));
        assertEquals("", userSecure.get(0).get("credential_service_primary"));
        assertNull(userSecure.get(10).get("credential_service"));
        assertNull(userSecure.get(10).get("credential_service_primary"));
        assertEquals(STAVFIDO2, userSecure.get(11).get("credential_service"));
        assertEquals(STAVFIDO2, userSecure.get(11).get("credential_service_primary"));
    }

    private static void apply(Map<String, String> settings) {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                settings.get(CredentialServiceDefaultUpgrade.MARKER_SETTING),
                settings.get("credential_service"),
                settings.get("credential_service_primary"),
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY);
        if (d.shouldWriteEnabled()) {
            settings.put("credential_service", d.enabledServices);
        }
        if (d.shouldWritePrimary()) {
            settings.put("credential_service_primary", d.primaryServices);
        }
        if (d.recordMarker) {
            settings.put(
                    CredentialServiceDefaultUpgrade.MARKER_SETTING,
                    CredentialServiceDefaultUpgrade.MARKER_DONE);
        }
    }
}
