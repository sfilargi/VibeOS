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
 * Host JVM unit tests for {@link CredentialServiceDefaultUpgrade} v3
 * (Passwords primary Credential Manager + Autofill service alongside VibePass).
 *
 * <p>{@code LEGACY_STAVFIDO2} is the stored provider component from before stavfido2 was renamed
 * VibePass; the framework defaults ({@code DEFAULT_ENABLED}) now name {@code VIBEPASS}.
 */
public class BitwardenDefaultUpgradeTest {
    private static final String LEGACY_STAVFIDO2 =
            "org.stavkey.fido2/org.stavkey.fido2.provider.StavCredentialService";
    private static final String VIBEPASS =
            "org.vibeos.vibepass/org.vibeos.vibepass.provider.VibePassCredentialService";
    private static final String PASSWORDS_CREDMAN =
            "com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.CredentialProviderService";
    private static final String PASSWORDS_AUTOFILL =
            "com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.AutofillService";
    private static final String KEEPASS_CREDMAN =
            "com.kunzisoft.keepass.free/com.kunzisoft.keepass.credentialprovider.EntrySelectionService";
    private static final String KEEPASS_AUTOFILL =
            "com.kunzisoft.keepass.free/com.kunzisoft.keepass.autofill.KeeAutofillService";
    private static final String CREDMAN_AUTOFILL_PLACEHOLDER =
            "com.android.credentialmanager/com.android.credentialmanager.autofill.CredentialAutofillService";

    private static final String[] DEFAULT_ENABLED =
            new String[] {PASSWORDS_CREDMAN, VIBEPASS};
    private static final String[] DEFAULT_PRIMARY =
            new String[] {PASSWORDS_CREDMAN};

    @Test
    public void otaFromR35DefaultStavfido2_promotesPasswordsPrimaryAndAutofillWithVibePass() {
        for (String autofillBefore : new String[] {
                null,
                "",
                "   ",
                CREDMAN_AUTOFILL_PLACEHOLDER,
                CredentialServiceDefaultUpgrade.AUTOFILL_CREDMAN_ONLY_PROVIDER_PLACEHOLDER
        }) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true,
                    CredentialServiceDefaultUpgrade.MARKER_DONE,
                    CredentialServiceDefaultUpgrade.MARKER_DONE,
                    null,
                    LEGACY_STAVFIDO2,
                    LEGACY_STAVFIDO2,
                    autofillBefore,
                    CREDMAN_AUTOFILL_PLACEHOLDER,
                    DEFAULT_ENABLED,
                    DEFAULT_PRIMARY,
                    PASSWORDS_AUTOFILL);

            assertFalse(d.recordMarker);
            assertFalse(d.recordMarkerV2);
            assertTrue(d.recordMarkerV3);
            assertTrue(d.shouldWriteEnabled());
            assertTrue(d.shouldWritePrimary());
            assertTrue(d.shouldWriteAutofill());
            assertEquals(PASSWORDS_CREDMAN + ":" + VIBEPASS, d.enabledServices);
            assertEquals(PASSWORDS_CREDMAN, d.primaryServices);
            assertEquals(PASSWORDS_AUTOFILL, d.autofillService);
        }
    }

    @Test
    public void otaFromR35ExplicitNone_leftAloneAndMarkedDone() {
        for (String[] pair : new String[][] {{"", ""}, {"", null}, {null, ""}}) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true,
                    CredentialServiceDefaultUpgrade.MARKER_DONE,
                    CredentialServiceDefaultUpgrade.MARKER_DONE,
                    null,
                    pair[0],
                    pair[1],
                    "",
                    CREDMAN_AUTOFILL_PLACEHOLDER,
                    DEFAULT_ENABLED,
                    DEFAULT_PRIMARY,
                    PASSWORDS_AUTOFILL);

            assertFalse(d.recordMarker);
            assertFalse(d.recordMarkerV2);
            assertTrue(d.recordMarkerV3);
            assertFalse(d.shouldWriteEnabled());
            assertFalse(d.shouldWritePrimary());
            assertFalse(d.shouldWriteAutofill());
        }
    }

    @Test
    public void otaFromR35ThirdPartyAutofillOrCredMan_neverOverridden() {
        // KeePassDX Autofill + stavfido2 additional CredMan
        CredentialServiceDefaultUpgrade.Decision d1 = CredentialServiceDefaultUpgrade.evaluate(
                true,
                CredentialServiceDefaultUpgrade.MARKER_DONE,
                CredentialServiceDefaultUpgrade.MARKER_DONE,
                null,
                LEGACY_STAVFIDO2,
                "",
                KEEPASS_AUTOFILL,
                CREDMAN_AUTOFILL_PLACEHOLDER,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY,
                PASSWORDS_AUTOFILL);
        assertTrue(d1.recordMarkerV3);
        assertFalse(d1.shouldWriteEnabled());
        assertFalse(d1.shouldWritePrimary());
        assertFalse(d1.shouldWriteAutofill());

        // KeePassDX CredMan primary without Autofill
        CredentialServiceDefaultUpgrade.Decision d2 = CredentialServiceDefaultUpgrade.evaluate(
                true,
                CredentialServiceDefaultUpgrade.MARKER_DONE,
                CredentialServiceDefaultUpgrade.MARKER_DONE,
                null,
                KEEPASS_CREDMAN + ":" + LEGACY_STAVFIDO2,
                KEEPASS_CREDMAN,
                "",
                CREDMAN_AUTOFILL_PLACEHOLDER,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY,
                PASSWORDS_AUTOFILL);
        assertTrue(d2.recordMarkerV3);
        assertFalse(d2.shouldWriteEnabled());
        assertFalse(d2.shouldWritePrimary());
        assertFalse(d2.shouldWriteAutofill());

        // User already manually added a second provider alongside stavfido2 primary
        CredentialServiceDefaultUpgrade.Decision d3 = CredentialServiceDefaultUpgrade.evaluate(
                true,
                CredentialServiceDefaultUpgrade.MARKER_DONE,
                CredentialServiceDefaultUpgrade.MARKER_DONE,
                null,
                LEGACY_STAVFIDO2 + ":" + KEEPASS_CREDMAN,
                LEGACY_STAVFIDO2,
                "",
                CREDMAN_AUTOFILL_PLACEHOLDER,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY,
                PASSWORDS_AUTOFILL);
        assertTrue(d3.recordMarkerV3);
        assertFalse(d3.shouldWriteEnabled());
        assertFalse(d3.shouldWritePrimary());
        assertFalse(d3.shouldWriteAutofill());
    }

    @Test
    public void otaFromR17Untouched_setsAllThreeDefaultsAndMarksAllDone() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                null,
                null,
                null,
                null,
                null,
                "",
                CREDMAN_AUTOFILL_PLACEHOLDER,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY,
                PASSWORDS_AUTOFILL);

        assertTrue(d.recordMarker);
        assertTrue(d.recordMarkerV2);
        assertTrue(d.recordMarkerV3);
        assertEquals(PASSWORDS_CREDMAN + ":" + VIBEPASS, d.enabledServices);
        assertEquals(PASSWORDS_CREDMAN, d.primaryServices);
        assertEquals(PASSWORDS_AUTOFILL, d.autofillService);
    }

    @Test
    public void freshBootAfterAospV144V216V219_leavesDefaultsAndMarksAllDone() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                null,
                null,
                null,
                PASSWORDS_CREDMAN + ":" + LEGACY_STAVFIDO2,
                PASSWORDS_CREDMAN,
                PASSWORDS_AUTOFILL,
                CREDMAN_AUTOFILL_PLACEHOLDER,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY,
                PASSWORDS_AUTOFILL);

        assertTrue(d.recordMarker);
        assertTrue(d.recordMarkerV2);
        assertTrue(d.recordMarkerV3);
        assertFalse(d.shouldWriteEnabled());
        assertFalse(d.shouldWritePrimary());
        assertFalse(d.shouldWriteAutofill());
    }

    @Test
    public void otaFromR18DirectToR36WithKeePassAutofill_repairsPrimaryWithoutOverridingKeePass() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                CredentialServiceDefaultUpgrade.MARKER_DONE,
                null,
                null,
                LEGACY_STAVFIDO2,
                LEGACY_STAVFIDO2,
                KEEPASS_AUTOFILL,
                CREDMAN_AUTOFILL_PLACEHOLDER,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY,
                PASSWORDS_AUTOFILL);

        assertFalse(d.recordMarker);
        assertTrue(d.recordMarkerV2);
        assertTrue(d.recordMarkerV3);
        assertFalse(d.shouldWriteEnabled());
        assertTrue(d.shouldWritePrimary());
        assertEquals("", d.primaryServices);
        assertFalse(d.shouldWriteAutofill());
    }

    @Test
    public void withoutBitwardenOverlay_doesNotBurnV3Marker() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                CredentialServiceDefaultUpgrade.MARKER_DONE,
                CredentialServiceDefaultUpgrade.MARKER_DONE,
                null,
                LEGACY_STAVFIDO2,
                LEGACY_STAVFIDO2,
                "",
                CREDMAN_AUTOFILL_PLACEHOLDER,
                new String[] {LEGACY_STAVFIDO2},
                new String[] {LEGACY_STAVFIDO2},
                "");

        assertFalse(d.recordMarker);
        assertFalse(d.recordMarkerV2);
        assertFalse(d.recordMarkerV3);
        assertFalse(d.shouldWriteEnabled());
        assertFalse(d.shouldWritePrimary());
        assertFalse(d.shouldWriteAutofill());
    }

    @Test
    public void v3Done_neverOverridesLaterUserSwitchToNoneOrThirdParty() {
        Map<String, String> settings = new HashMap<>();
        settings.put(CredentialServiceDefaultUpgrade.MARKER_SETTING, "1");
        settings.put(CredentialServiceDefaultUpgrade.MARKER_SETTING_V2, "1");
        settings.put("credential_service", LEGACY_STAVFIDO2);
        settings.put("credential_service_primary", LEGACY_STAVFIDO2);
        settings.put("autofill_service", "");

        // First boot after the OTA: upgrades from the stavfido2-only default to Passwords + VibePass.
        apply(settings);
        assertEquals(PASSWORDS_CREDMAN + ":" + VIBEPASS, settings.get("credential_service"));
        assertEquals(PASSWORDS_CREDMAN, settings.get("credential_service_primary"));
        assertEquals(PASSWORDS_AUTOFILL, settings.get("autofill_service"));
        assertEquals("1", settings.get(CredentialServiceDefaultUpgrade.MARKER_SETTING_V3));

        // User switches back to None.
        settings.put("credential_service", "");
        settings.put("credential_service_primary", "");
        settings.put("autofill_service", "");

        // Subsequent boot: complete no-op.
        apply(settings);
        assertEquals("", settings.get("credential_service"));
        assertEquals("", settings.get("credential_service_primary"));
        assertEquals("", settings.get("autofill_service"));

        // User switches to KeePassDX.
        settings.put("credential_service", KEEPASS_CREDMAN);
        settings.put("credential_service_primary", KEEPASS_CREDMAN);
        settings.put("autofill_service", KEEPASS_AUTOFILL);

        // Subsequent boot: still complete no-op.
        apply(settings);
        assertEquals(KEEPASS_CREDMAN, settings.get("credential_service"));
        assertEquals(KEEPASS_CREDMAN, settings.get("credential_service_primary"));
        assertEquals(KEEPASS_AUTOFILL, settings.get("autofill_service"));
    }

    private static void apply(Map<String, String> settings) {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                settings.get(CredentialServiceDefaultUpgrade.MARKER_SETTING),
                settings.get(CredentialServiceDefaultUpgrade.MARKER_SETTING_V2),
                settings.get(CredentialServiceDefaultUpgrade.MARKER_SETTING_V3),
                settings.get("credential_service"),
                settings.get("credential_service_primary"),
                settings.get("autofill_service"),
                CREDMAN_AUTOFILL_PLACEHOLDER,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY,
                PASSWORDS_AUTOFILL);
        if (d.shouldWriteEnabled()) {
            settings.put("credential_service", d.enabledServices);
        }
        if (d.shouldWritePrimary()) {
            settings.put("credential_service_primary", d.primaryServices);
        }
        if (d.shouldWriteAutofill()) {
            settings.put("autofill_service", d.autofillService);
        }
        if (d.recordMarker) {
            settings.put(
                    CredentialServiceDefaultUpgrade.MARKER_SETTING,
                    CredentialServiceDefaultUpgrade.MARKER_DONE);
        }
        if (d.recordMarkerV2) {
            settings.put(
                    CredentialServiceDefaultUpgrade.MARKER_SETTING_V2,
                    CredentialServiceDefaultUpgrade.MARKER_DONE);
        }
        if (d.recordMarkerV3) {
            settings.put(
                    CredentialServiceDefaultUpgrade.MARKER_SETTING_V3,
                    CredentialServiceDefaultUpgrade.MARKER_DONE);
        }
    }
}
