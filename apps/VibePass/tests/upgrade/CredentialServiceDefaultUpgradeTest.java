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
 *
 * <p>{@code LEGACY_STAVFIDO2} is the provider component VibeOS shipped before stavfido2 was renamed
 * VibePass: the v1..v3 steps ran (and still run) with it as the configured default, and devices
 * store it until {@link CredentialServiceDefaultUpgrade#renameLegacyProvider} rewrites it.
 */
public class CredentialServiceDefaultUpgradeTest {
    private static final String VIBEPASS =
            "org.vibeos.vibepass/org.vibeos.vibepass.provider.VibePassCredentialService";
    private static final String LEGACY_STAVFIDO2 =
            "org.stavkey.fido2/org.stavkey.fido2.provider.StavCredentialService";
    private static final String BITWARDEN =
            "com.x8bit.bitwarden/com.x8bit.bitwarden.CredentialProviderService";
    private static final String BITWARDEN_AUTOFILL =
            "com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.AutofillService";
    private static final String KEEPASS =
            "com.kunzisoft.keepass.free/com.kunzisoft.keepass.credentialprovider.EntrySelectionService";
    private static final String KEEPASS_AUTOFILL =
            "com.kunzisoft.keepass.free/com.kunzisoft.keepass.autofill.KeeAutofillService";
    private static final String CREDMAN_AUTOFILL_PLACEHOLDER =
            "com.android.credentialmanager/com.android.credentialmanager.autofill.CredentialAutofillService";

    private static final String[] DEFAULT_ENABLED = new String[] {LEGACY_STAVFIDO2};
    private static final String[] DEFAULT_PRIMARY = new String[] {LEGACY_STAVFIDO2};

    @Test
    public void gateDisabled_isCompleteNoOp() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                /* gateEnabled= */ false,
                /* markerValue= */ null,
                /* markerV2Value= */ null,
                /* currentEnabled= */ null,
                /* currentPrimary= */ null,
                /* currentAutofill= */ null,
                CREDMAN_AUTOFILL_PLACEHOLDER,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY);

        assertFalse(d.recordMarker);
        assertFalse(d.recordMarkerV2);
        assertFalse(d.shouldWriteEnabled());
        assertFalse(d.shouldWritePrimary());
        assertNull(d.enabledServices);
        assertNull(d.primaryServices);
    }

    @Test
    public void bothMarkersDone_neverReEnablesEvenWhenCleared() {
        for (String[] pair : new String[][] {{null, null}, {"", ""}, {"", null}, {null, ""}}) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true,
                    CredentialServiceDefaultUpgrade.MARKER_DONE,
                    CredentialServiceDefaultUpgrade.MARKER_DONE,
                    pair[0],
                    pair[1],
                    null,
                    CREDMAN_AUTOFILL_PLACEHOLDER,
                    DEFAULT_ENABLED,
                    DEFAULT_PRIMARY);

            assertFalse(d.recordMarker);
            assertFalse(d.recordMarkerV2);
            assertFalse(d.shouldWriteEnabled());
            assertFalse(d.shouldWritePrimary());
        }
    }

    @Test
    public void otaUpgrade_bothNullAndNoAutofill_enablesStavfido2AndMarksDone() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                null,
                null,
                null,
                null,
                null,
                CREDMAN_AUTOFILL_PLACEHOLDER,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY);

        assertTrue(d.recordMarker);
        assertTrue(d.recordMarkerV2);
        assertTrue(d.shouldWriteEnabled());
        assertTrue(d.shouldWritePrimary());
        assertEquals(LEGACY_STAVFIDO2, d.enabledServices);
        assertEquals(LEGACY_STAVFIDO2, d.primaryServices);
    }

    @Test
    public void otaUpgrade_explicitNoneEmptyString_leftAloneAndMarkedDone() {
        // Explicit "None" on Release 17 writes "" to credential_service / credential_service_primary.
        for (String[] pair : new String[][] {{"", ""}, {"", null}, {null, ""}, {"  ", "\t"}}) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true,
                    null,
                    null,
                    pair[0],
                    pair[1],
                    null,
                    CREDMAN_AUTOFILL_PLACEHOLDER,
                    DEFAULT_ENABLED,
                    DEFAULT_PRIMARY);

            assertTrue(d.recordMarker);
            assertTrue(d.recordMarkerV2);
            assertFalse(d.shouldWriteEnabled());
            assertFalse(d.shouldWritePrimary());
        }
    }

    @Test
    public void otaUpgrade_autofillOnlyProvider_enablesOnlyNonPrimaryAndMarksDone() {
        // Selecting an Autofill-only provider in Settings writes "" to credman keys, while legacy
        // restore may leave them null; in both cases stavfido2 must be enabled without primary.
        for (String[] pair : new String[][] {{"", ""}, {null, null}, {"", null}, {null, ""}}) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true,
                    null,
                    null,
                    pair[0],
                    pair[1],
                    KEEPASS_AUTOFILL,
                    CREDMAN_AUTOFILL_PLACEHOLDER,
                    DEFAULT_ENABLED,
                    DEFAULT_PRIMARY);

            assertTrue(d.recordMarker);
            assertTrue(d.recordMarkerV2);
            assertTrue(d.shouldWriteEnabled());
            assertFalse(d.shouldWritePrimary());
            assertEquals(LEGACY_STAVFIDO2, d.enabledServices);
            assertNull(d.primaryServices);
        }
    }

    @Test
    public void otaUpgrade_credmanAutofillPlaceholder_notTreatedAsThirdPartyAutofill() {
        for (String placeholder : new String[] {
                "",
                "   ",
                CredentialServiceDefaultUpgrade.AUTOFILL_CREDMAN_ONLY_PROVIDER_PLACEHOLDER,
                CREDMAN_AUTOFILL_PLACEHOLDER
        }) {
            assertFalse(
                    CredentialServiceDefaultUpgrade.hasThirdPartyAutofillProvider(
                            placeholder, CREDMAN_AUTOFILL_PLACEHOLDER));

            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true,
                    null,
                    null,
                    null,
                    null,
                    placeholder,
                    CREDMAN_AUTOFILL_PLACEHOLDER,
                    DEFAULT_ENABLED,
                    DEFAULT_PRIMARY);

            assertTrue(d.recordMarker);
            assertTrue(d.recordMarkerV2);
            assertEquals(LEGACY_STAVFIDO2, d.enabledServices);
            assertEquals(LEGACY_STAVFIDO2, d.primaryServices);
        }
    }

    @Test
    public void otaUpgrade_autofillOnlyPlusExistingCredMan_leftAloneAndMarkedDone() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                null,
                null,
                BITWARDEN,
                "",
                KEEPASS_AUTOFILL,
                CREDMAN_AUTOFILL_PLACEHOLDER,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY);

        assertTrue(d.recordMarker);
        assertTrue(d.recordMarkerV2);
        assertFalse(d.shouldWriteEnabled());
        assertFalse(d.shouldWritePrimary());
    }

    @Test
    public void existingUserWithBothProvidersChosen_leftAloneAndMarkedDone() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                null,
                null,
                BITWARDEN,
                BITWARDEN,
                BITWARDEN_AUTOFILL,
                CREDMAN_AUTOFILL_PLACEHOLDER,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY);

        assertTrue(d.recordMarker);
        assertTrue(d.recordMarkerV2);
        assertFalse(d.shouldWriteEnabled());
        assertFalse(d.shouldWritePrimary());
    }

    @Test
    public void existingUserWithOnlyEnabledChosen_leftAloneAndMarkedDone() {
        for (String primary : new String[] {null, ""}) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true,
                    null,
                    null,
                    KEEPASS,
                    primary,
                    null,
                    CREDMAN_AUTOFILL_PLACEHOLDER,
                    DEFAULT_ENABLED,
                    DEFAULT_PRIMARY);

            assertTrue(d.recordMarker);
            assertTrue(d.recordMarkerV2);
            assertFalse(d.shouldWriteEnabled());
            assertFalse(d.shouldWritePrimary());
        }
    }

    @Test
    public void existingUserWithOnlyPrimaryChosen_leftAloneAndMarkedDone() {
        for (String enabled : new String[] {null, ""}) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true,
                    null,
                    null,
                    enabled,
                    BITWARDEN,
                    null,
                    CREDMAN_AUTOFILL_PLACEHOLDER,
                    DEFAULT_ENABLED,
                    DEFAULT_PRIMARY);

            assertTrue(d.recordMarker);
            assertTrue(d.recordMarkerV2);
            assertFalse(d.shouldWriteEnabled());
            assertFalse(d.shouldWritePrimary());
        }
    }

    @Test
    public void freshBootAfterV216V219_leavesDefaultsAndMarksDone() {
        CredentialServiceDefaultUpgrade.Decision firstBoot =
                CredentialServiceDefaultUpgrade.evaluate(
                        true,
                        null,
                        null,
                        LEGACY_STAVFIDO2,
                        LEGACY_STAVFIDO2,
                        null,
                        CREDMAN_AUTOFILL_PLACEHOLDER,
                        DEFAULT_ENABLED,
                        DEFAULT_PRIMARY);
        assertTrue(firstBoot.recordMarker);
        assertTrue(firstBoot.recordMarkerV2);
        assertFalse(firstBoot.shouldWriteEnabled());
        assertFalse(firstBoot.shouldWritePrimary());

        CredentialServiceDefaultUpgrade.Decision afterUserDisables =
                CredentialServiceDefaultUpgrade.evaluate(
                        true,
                        CredentialServiceDefaultUpgrade.MARKER_DONE,
                        CredentialServiceDefaultUpgrade.MARKER_DONE,
                        "",
                        "",
                        null,
                        CREDMAN_AUTOFILL_PLACEHOLDER,
                        DEFAULT_ENABLED,
                        DEFAULT_PRIMARY);
        assertFalse(afterUserDisables.recordMarker);
        assertFalse(afterUserDisables.recordMarkerV2);
        assertFalse(afterUserDisables.shouldWriteEnabled());
        assertFalse(afterUserDisables.shouldWritePrimary());
    }

    @Test
    public void emptyOrMissingOverlayArrays_doesNothingAndDoesNotBurnMarkers() {
        for (String[][] cfg : new String[][][] {
                {null, null},
                {new String[0], new String[0]},
                {new String[] {"", "   ", null}, new String[] {""}}
        }) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true,
                    null,
                    null,
                    null,
                    null,
                    null,
                    CREDMAN_AUTOFILL_PLACEHOLDER,
                    cfg[0],
                    cfg[1]);

            assertFalse(d.recordMarker);
            assertFalse(d.recordMarkerV2);
            assertFalse(d.shouldWriteEnabled());
            assertFalse(d.shouldWritePrimary());
        }
    }

    @Test
    public void partialOverlay_writesOnlyConfiguredArray() {
        CredentialServiceDefaultUpgrade.Decision enabledOnly =
                CredentialServiceDefaultUpgrade.evaluate(
                        true,
                        null,
                        null,
                        null,
                        null,
                        null,
                        CREDMAN_AUTOFILL_PLACEHOLDER,
                        DEFAULT_ENABLED,
                        new String[0]);
        assertTrue(enabledOnly.recordMarker);
        assertTrue(enabledOnly.recordMarkerV2);
        assertEquals(LEGACY_STAVFIDO2, enabledOnly.enabledServices);
        assertFalse(enabledOnly.shouldWritePrimary());

        CredentialServiceDefaultUpgrade.Decision primaryOnly =
                CredentialServiceDefaultUpgrade.evaluate(
                        true,
                        null,
                        null,
                        null,
                        null,
                        null,
                        CREDMAN_AUTOFILL_PLACEHOLDER,
                        new String[0],
                        DEFAULT_PRIMARY);
        assertTrue(primaryOnly.recordMarker);
        assertTrue(primaryOnly.recordMarkerV2);
        assertFalse(primaryOnly.shouldWriteEnabled());
        assertEquals(LEGACY_STAVFIDO2, primaryOnly.primaryServices);
    }

    @Test
    public void multipleDefaultProviders_joinedWithColonAndBlankEntriesSkipped() {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                null,
                null,
                null,
                null,
                null,
                CREDMAN_AUTOFILL_PLACEHOLDER,
                new String[] {LEGACY_STAVFIDO2, "", null, " " + KEEPASS + " "},
                new String[] {LEGACY_STAVFIDO2});

        assertTrue(d.recordMarker);
        assertTrue(d.recordMarkerV2);
        assertEquals(LEGACY_STAVFIDO2 + ":" + KEEPASS, d.enabledServices);
        assertEquals(LEGACY_STAVFIDO2, d.primaryServices);
    }

    @Test
    public void nonDoneMarkerValues_stillAllowMigration() {
        for (String marker : new String[] {null, "", "0"}) {
            CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                    true,
                    marker,
                    null,
                    null,
                    null,
                    null,
                    CREDMAN_AUTOFILL_PLACEHOLDER,
                    DEFAULT_ENABLED,
                    DEFAULT_PRIMARY);
            assertTrue(d.recordMarker);
            assertTrue(d.recordMarkerV2);
            assertEquals(LEGACY_STAVFIDO2, d.enabledServices);
            assertEquals(LEGACY_STAVFIDO2, d.primaryServices);
        }
    }

    @Test
    public void otaFromR18_v2RepairsAutofillOnlyStuckPrimaryWithoutTouchingEnabled() {
        // Simulates a user who had KeePassDX Autofill on R17 and OTA'd through R18 (which set
        // stavfido2 as both enabled and primary and recorded v1=1).
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                CredentialServiceDefaultUpgrade.MARKER_DONE,
                null,
                LEGACY_STAVFIDO2 + ":" + BITWARDEN,
                LEGACY_STAVFIDO2,
                KEEPASS_AUTOFILL,
                CREDMAN_AUTOFILL_PLACEHOLDER,
                DEFAULT_ENABLED,
                DEFAULT_PRIMARY);

        assertFalse(d.recordMarker);
        assertTrue(d.recordMarkerV2);
        assertFalse(d.shouldWriteEnabled());
        assertTrue(d.shouldWritePrimary());
        assertEquals("", d.primaryServices);
    }

    @Test
    public void otaFromR18_v2LeavesNormalStavfido2PrimaryAndOtherProvidersUntouched() {
        // Owner's phone on R18: no third-party Autofill, stavfido2 primary.
        CredentialServiceDefaultUpgrade.Decision ownerPhone =
                CredentialServiceDefaultUpgrade.evaluate(
                        true,
                        CredentialServiceDefaultUpgrade.MARKER_DONE,
                        null,
                        LEGACY_STAVFIDO2,
                        LEGACY_STAVFIDO2,
                        null,
                        CREDMAN_AUTOFILL_PLACEHOLDER,
                        DEFAULT_ENABLED,
                        DEFAULT_PRIMARY);
        assertFalse(ownerPhone.recordMarker);
        assertTrue(ownerPhone.recordMarkerV2);
        assertFalse(ownerPhone.shouldWriteEnabled());
        assertFalse(ownerPhone.shouldWritePrimary());

        // R18 user who explicitly chose "None".
        CredentialServiceDefaultUpgrade.Decision noneUser =
                CredentialServiceDefaultUpgrade.evaluate(
                        true,
                        CredentialServiceDefaultUpgrade.MARKER_DONE,
                        null,
                        "",
                        "",
                        null,
                        CREDMAN_AUTOFILL_PLACEHOLDER,
                        DEFAULT_ENABLED,
                        DEFAULT_PRIMARY);
        assertFalse(noneUser.recordMarker);
        assertTrue(noneUser.recordMarkerV2);
        assertFalse(noneUser.shouldWriteEnabled());
        assertFalse(noneUser.shouldWritePrimary());

        // R18 user with Bitwarden Autofill + Bitwarden primary.
        CredentialServiceDefaultUpgrade.Decision bitwardenUser =
                CredentialServiceDefaultUpgrade.evaluate(
                        true,
                        CredentialServiceDefaultUpgrade.MARKER_DONE,
                        null,
                        BITWARDEN + ":" + LEGACY_STAVFIDO2,
                        BITWARDEN,
                        BITWARDEN_AUTOFILL,
                        CREDMAN_AUTOFILL_PLACEHOLDER,
                        DEFAULT_ENABLED,
                        DEFAULT_PRIMARY);
        assertFalse(bitwardenUser.recordMarker);
        assertTrue(bitwardenUser.recordMarkerV2);
        assertFalse(bitwardenUser.shouldWriteEnabled());
        assertFalse(bitwardenUser.shouldWritePrimary());

        // R18 user with KeePassDX Autofill whose primary is already empty.
        CredentialServiceDefaultUpgrade.Decision alreadyClean =
                CredentialServiceDefaultUpgrade.evaluate(
                        true,
                        CredentialServiceDefaultUpgrade.MARKER_DONE,
                        null,
                        LEGACY_STAVFIDO2,
                        "",
                        KEEPASS_AUTOFILL,
                        CREDMAN_AUTOFILL_PLACEHOLDER,
                        DEFAULT_ENABLED,
                        DEFAULT_PRIMARY);
        assertFalse(alreadyClean.recordMarker);
        assertTrue(alreadyClean.recordMarkerV2);
        assertFalse(alreadyClean.shouldWriteEnabled());
        assertFalse(alreadyClean.shouldWritePrimary());
    }

    @Test
    public void multiUserLifecycle_r17AndR18OtaAndNeverOverridesLaterChoice() {
        Map<Integer, Map<String, String>> userSecure = new HashMap<>();
        // User 0: R17 untouched (both absent/null)
        userSecure.put(0, new HashMap<>());
        // User 10: R17 explicit "None" ("", "") -> must stay empty!
        Map<String, String> u10 = new HashMap<>();
        u10.put("credential_service", "");
        u10.put("credential_service_primary", "");
        userSecure.put(10, u10);
        // User 11: R17 Autofill-only (KeePassDX) -> stavfido2 enabled only, primary untouched
        Map<String, String> u11 = new HashMap<>();
        u11.put("autofill_service", KEEPASS_AUTOFILL);
        u11.put("credential_service", "");
        u11.put("credential_service_primary", "");
        userSecure.put(11, u11);
        // User 12: R18 -> R19 OTA with KeePassDX Autofill stuck on stavfido2 primary -> repaired
        Map<String, String> u12 = new HashMap<>();
        u12.put(CredentialServiceDefaultUpgrade.MARKER_SETTING, "1");
        u12.put("autofill_service", KEEPASS_AUTOFILL);
        u12.put("credential_service", LEGACY_STAVFIDO2);
        u12.put("credential_service_primary", LEGACY_STAVFIDO2);
        userSecure.put(12, u12);

        for (Map<String, String> settings : userSecure.values()) {
            apply(settings);
        }

        assertEquals(LEGACY_STAVFIDO2, userSecure.get(0).get("credential_service"));
        assertEquals(LEGACY_STAVFIDO2, userSecure.get(0).get("credential_service_primary"));
        assertEquals("1", userSecure.get(0).get(CredentialServiceDefaultUpgrade.MARKER_SETTING));
        assertEquals("1", userSecure.get(0).get(CredentialServiceDefaultUpgrade.MARKER_SETTING_V2));

        assertEquals("", userSecure.get(10).get("credential_service"));
        assertEquals("", userSecure.get(10).get("credential_service_primary"));
        assertEquals("1", userSecure.get(10).get(CredentialServiceDefaultUpgrade.MARKER_SETTING));
        assertEquals("1", userSecure.get(10).get(CredentialServiceDefaultUpgrade.MARKER_SETTING_V2));

        assertEquals(LEGACY_STAVFIDO2, userSecure.get(11).get("credential_service"));
        assertEquals("", userSecure.get(11).get("credential_service_primary"));
        assertEquals("1", userSecure.get(11).get(CredentialServiceDefaultUpgrade.MARKER_SETTING));
        assertEquals("1", userSecure.get(11).get(CredentialServiceDefaultUpgrade.MARKER_SETTING_V2));

        assertEquals(LEGACY_STAVFIDO2, userSecure.get(12).get("credential_service"));
        assertEquals("", userSecure.get(12).get("credential_service_primary"));
        assertEquals("1", userSecure.get(12).get(CredentialServiceDefaultUpgrade.MARKER_SETTING));
        assertEquals("1", userSecure.get(12).get(CredentialServiceDefaultUpgrade.MARKER_SETTING_V2));

        // User 0 turns stavfido2 OFF ("None"); User 11 toggles stavfido2 OFF.
        userSecure.get(0).put("credential_service", "");
        userSecure.get(0).put("credential_service_primary", "");
        userSecure.get(11).put("credential_service", "");

        // Second boot: complete no-op for every user.
        for (Map<String, String> settings : userSecure.values()) {
            apply(settings);
        }

        assertEquals("", userSecure.get(0).get("credential_service"));
        assertEquals("", userSecure.get(0).get("credential_service_primary"));
        assertEquals("", userSecure.get(10).get("credential_service"));
        assertEquals("", userSecure.get(11).get("credential_service"));
        assertEquals(LEGACY_STAVFIDO2, userSecure.get(12).get("credential_service"));
        assertEquals("", userSecure.get(12).get("credential_service_primary"));
    }

    private static void apply(Map<String, String> settings) {
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true,
                settings.get(CredentialServiceDefaultUpgrade.MARKER_SETTING),
                settings.get(CredentialServiceDefaultUpgrade.MARKER_SETTING_V2),
                settings.get("credential_service"),
                settings.get("credential_service_primary"),
                settings.get("autofill_service"),
                CREDMAN_AUTOFILL_PLACEHOLDER,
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
        if (d.recordMarkerV2) {
            settings.put(
                    CredentialServiceDefaultUpgrade.MARKER_SETTING_V2,
                    CredentialServiceDefaultUpgrade.MARKER_DONE);
        }
    }

    private static final String BITWARDEN_SHIPPED =
            "com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.CredentialProviderService";
    private static final String VIBEPASS_AUTOFILL =
            "org.vibeos.vibepass/org.vibeos.vibepass.autofill.VibePassAutofillService";

    @Test
    public void removedPasswords_macanStateDropsBitwardenAndKeepsVibePass() {
        // macan 2026-12-24: Bitwarden enabled next to VibePass, VibePass primary and Autofill.
        assertEquals(VIBEPASS, CredentialServiceDefaultUpgrade.replaceRemovedPasswordsProvider(
                BITWARDEN_SHIPPED + ":" + VIBEPASS));
        assertNull(CredentialServiceDefaultUpgrade.replaceRemovedPasswordsProvider(VIBEPASS));
        assertNull(CredentialServiceDefaultUpgrade.replaceRemovedPasswordsAutofill(VIBEPASS_AUTOFILL));
    }

    @Test
    public void removedPasswords_bitwardenDefaultsBecomeVibePass() {
        // The shipped defaults (bitwarden/framework-res): Bitwarden primary, enabled and Autofill.
        assertEquals(VIBEPASS,
                CredentialServiceDefaultUpgrade.replaceRemovedPasswordsProvider(BITWARDEN_SHIPPED));
        assertEquals(VIBEPASS_AUTOFILL,
                CredentialServiceDefaultUpgrade.replaceRemovedPasswordsAutofill(BITWARDEN_AUTOFILL));
        // Any Bitwarden component name, by package.
        assertEquals(VIBEPASS + ":" + KEEPASS,
                CredentialServiceDefaultUpgrade.replaceRemovedPasswordsProvider(
                        BITWARDEN + ":" + KEEPASS));
    }

    @Test
    public void removedPasswords_leavesOtherChoicesAlone() {
        assertNull(CredentialServiceDefaultUpgrade.replaceRemovedPasswordsProvider(null));
        assertNull(CredentialServiceDefaultUpgrade.replaceRemovedPasswordsProvider(""));
        assertNull(CredentialServiceDefaultUpgrade.replaceRemovedPasswordsProvider(KEEPASS));
        assertNull(CredentialServiceDefaultUpgrade.replaceRemovedPasswordsAutofill(null));
        assertNull(CredentialServiceDefaultUpgrade.replaceRemovedPasswordsAutofill(""));
        assertNull(CredentialServiceDefaultUpgrade.replaceRemovedPasswordsAutofill(
                "com.kunzisoft.keepass.free/com.kunzisoft.keepass.autofill.KeeAutofillService"));
    }

    @Test
    public void removedPasswords_neverListsVibePassTwice() {
        assertEquals(VIBEPASS + ":" + KEEPASS,
                CredentialServiceDefaultUpgrade.replaceRemovedPasswordsProvider(
                        VIBEPASS + ":" + BITWARDEN_SHIPPED + ":" + KEEPASS));
    }

    @Test
    public void rename_rewritesTheOldComponentInPlaceAndKeepsEverythingElse() {
        assertEquals(VIBEPASS, CredentialServiceDefaultUpgrade.renameLegacyProvider(LEGACY_STAVFIDO2));
        assertEquals(BITWARDEN + ":" + VIBEPASS,
                CredentialServiceDefaultUpgrade.renameLegacyProvider(BITWARDEN + ":" + LEGACY_STAVFIDO2));
        assertEquals(VIBEPASS + ":" + KEEPASS,
                CredentialServiceDefaultUpgrade.renameLegacyProvider(" " + LEGACY_STAVFIDO2 + " :" + KEEPASS));
    }

    @Test
    public void rename_writesNothingWhenTheOldComponentIsAbsent() {
        assertNull(CredentialServiceDefaultUpgrade.renameLegacyProvider(null));
        assertNull(CredentialServiceDefaultUpgrade.renameLegacyProvider(""));
        assertNull(CredentialServiceDefaultUpgrade.renameLegacyProvider(BITWARDEN));
        assertNull(CredentialServiceDefaultUpgrade.renameLegacyProvider(BITWARDEN + ":" + VIBEPASS));
        // Idempotent: a renamed value is left alone on the next boot.
        String once = CredentialServiceDefaultUpgrade.renameLegacyProvider(BITWARDEN + ":" + LEGACY_STAVFIDO2);
        assertNull(CredentialServiceDefaultUpgrade.renameLegacyProvider(once));
    }

    @Test
    public void rename_neverListsVibePassTwice() {
        assertEquals(VIBEPASS + ":" + BITWARDEN,
                CredentialServiceDefaultUpgrade.renameLegacyProvider(
                        VIBEPASS + ":" + LEGACY_STAVFIDO2 + ":" + BITWARDEN));
        assertEquals(BITWARDEN + ":" + VIBEPASS,
                CredentialServiceDefaultUpgrade.renameLegacyProvider(
                        BITWARDEN + ":" + LEGACY_STAVFIDO2 + ":" + VIBEPASS + ":" + LEGACY_STAVFIDO2));
    }

    @Test
    public void ownersPhones_bitwardenPrimaryAndStavfido2Additional_keepVibePassAdditional() {
        // macan and grizzly today: credential_service = Bitwarden:stavfido2, primary = Bitwarden.
        String enabled = BITWARDEN + ":" + LEGACY_STAVFIDO2;
        assertEquals(BITWARDEN + ":" + VIBEPASS, CredentialServiceDefaultUpgrade.renameLegacyProvider(enabled));
        assertNull(CredentialServiceDefaultUpgrade.renameLegacyProvider(BITWARDEN));
    }

    @Test
    public void otaFromR35Stavfido2OnlyState_v3ThenRename_endsOnVibePass() {
        // v3 still recognises the old stavfido2-only default and promotes the new defaults,
        // which already name VibePass; the rename then has nothing left to do.
        CredentialServiceDefaultUpgrade.Decision d = CredentialServiceDefaultUpgrade.evaluate(
                true, "1", "1", null,
                LEGACY_STAVFIDO2, LEGACY_STAVFIDO2, null, CREDMAN_AUTOFILL_PLACEHOLDER,
                new String[] {BITWARDEN, VIBEPASS}, new String[] {BITWARDEN}, BITWARDEN_AUTOFILL);
        assertTrue(d.recordMarkerV3);
        assertEquals(BITWARDEN + ":" + VIBEPASS, d.enabledServices);
        assertEquals(BITWARDEN, d.primaryServices);
        assertNull(CredentialServiceDefaultUpgrade.renameLegacyProvider(d.enabledServices));
    }

    @Test
    public void userWhoTurnedStavfido2Off_staysOff() {
        // Explicit "None" or a list without the old component: nothing to rename, nothing re-enabled.
        assertNull(CredentialServiceDefaultUpgrade.renameLegacyProvider(""));
        assertNull(CredentialServiceDefaultUpgrade.renameLegacyProvider(KEEPASS));
    }
}
