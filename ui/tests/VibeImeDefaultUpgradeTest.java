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

public class VibeImeDefaultUpgradeTest {

    @Test
    public void gateDisabled_isCompleteNoOp() {
        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                false,
                null,
                VibeImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                VibeImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                false,
                true);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteDefaultIme());
        assertFalse(d.shouldWriteEnabledImes());
        assertFalse(d.resetSubtype);
    }

    @Test
    public void markerAlreadyDone_isNoOp() {
        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                true,
                VibeImeDefaultUpgrade.MARKER_DONE,
                VibeImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                VibeImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                false,
                true);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteDefaultIme());
        assertFalse(d.shouldWriteEnabledImes());
        assertFalse(d.resetSubtype);
    }

    @Test
    public void targetImeNotInstalled_doesNotBurnMarker() {
        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                true,
                null,
                VibeImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                VibeImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                false,
                false);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteDefaultIme());
    }

    @Test
    public void latinImeStillInstalled_doesNotMigrateOrBurnMarker() {
        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                true,
                null,
                VibeImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                VibeImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                true,
                true);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteDefaultIme());
    }

    @Test
    public void otaUpgradeFromLatinImeOnly_replacesDefaultAndEnabledAndResetsSubtype() {
        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                true,
                null,
                "com.android.inputmethod.latin/.LatinIME",
                "com.android.inputmethod.latin/.LatinIME",
                false,
                true);
        assertTrue(d.recordMarker);
        assertEquals("org.vibeos.keyboard/.VibeImeService", d.defaultInputMethod);
        assertEquals("org.vibeos.keyboard/.VibeImeService", d.enabledInputMethods);
        assertTrue(d.resetSubtype);
    }

    @Test
    public void otaUpgradeFromLatinImeWithSubtypes_stripsStaleLatinEntry() {
        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                true,
                null,
                "com.android.inputmethod.latin/.LatinIME",
                "com.android.inputmethod.latin/.LatinIME;-921088104;2032563401",
                false,
                true);
        assertTrue(d.recordMarker);
        assertEquals("org.vibeos.keyboard/.VibeImeService", d.defaultInputMethod);
        assertEquals("org.vibeos.keyboard/.VibeImeService", d.enabledInputMethods);
        assertTrue(d.resetSubtype);
    }

    @Test
    public void otaUpgradeFromFullLatinComponentName_migrates() {
        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                true,
                null,
                "com.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME",
                "com.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME;123",
                false,
                true);
        assertTrue(d.recordMarker);
        assertEquals("org.vibeos.keyboard/.VibeImeService", d.defaultInputMethod);
        assertEquals("org.vibeos.keyboard/.VibeImeService", d.enabledInputMethods);
        assertTrue(d.resetSubtype);
    }

    @Test
    public void otaUpgradeWithCoEnabledThirdPartyIme_migratesToVibeAndPreservesThirdParty() {
        // Reproduces the IMMS upgrade bug where a second enabled non-aux IME prevents
        // InputMethodManagerService from running reenableImesLocked().
        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                true,
                null,
                "com.android.inputmethod.latin/.LatinIME",
                "com.android.inputmethod.latin/.LatinIME;-921088104:dev.patrickgold.florisboard/.FlorisImeService;42",
                false,
                true);
        assertTrue(d.recordMarker);
        assertEquals("org.vibeos.keyboard/.VibeImeService", d.defaultInputMethod);
        assertEquals(
                "org.vibeos.keyboard/.VibeImeService:dev.patrickgold.florisboard/.FlorisImeService;42",
                d.enabledInputMethods);
        assertTrue(d.resetSubtype);
    }

    @Test
    public void otaUpgradeWhenTargetAlreadyEnabled_doesNotDuplicateTarget() {
        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                true,
                null,
                "com.android.inputmethod.latin/.LatinIME",
                "com.android.inputmethod.latin/.LatinIME:org.vibeos.keyboard/.VibeImeService;77:com.example/.VoiceIme",
                false,
                true);
        assertTrue(d.recordMarker);
        assertEquals("org.vibeos.keyboard/.VibeImeService", d.defaultInputMethod);
        assertEquals(
                "org.vibeos.keyboard/.VibeImeService;77:com.example/.VoiceIme",
                d.enabledInputMethods);
        assertTrue(d.resetSubtype);
    }

    @Test
    public void otaUpgradeWhenEnabledListEmptyOrMissingLatin_addsTarget() {
        assertEquals(
                "org.vibeos.keyboard/.VibeImeService",
                VibeImeDefaultUpgrade.rewriteEnabledInputMethods(null));
        assertEquals(
                "org.vibeos.keyboard/.VibeImeService",
                VibeImeDefaultUpgrade.rewriteEnabledInputMethods("   "));
        assertEquals(
                "dev.patrickgold.florisboard/.FlorisImeService:org.vibeos.keyboard/.VibeImeService",
                VibeImeDefaultUpgrade.rewriteEnabledInputMethods(
                        "dev.patrickgold.florisboard/.FlorisImeService"));
    }

    @Test
    public void userChoseThirdPartyIme_leftUntouchedAndMarksDone() {
        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                true,
                null,
                "dev.patrickgold.florisboard/.FlorisImeService",
                "com.android.inputmethod.latin/.LatinIME:dev.patrickgold.florisboard/.FlorisImeService",
                false,
                true);
        assertTrue(d.recordMarker);
        assertNull(d.defaultInputMethod);
        assertNull(d.enabledInputMethods);
        assertFalse(d.resetSubtype);
    }

    @Test
    public void cleanBootNullOrEmptyDefault_leftUntouchedAndMarksDone() {
        for (String def : new String[] {null, "", "   "}) {
            VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                    true, null, def, null, false, true);
            assertTrue(d.recordMarker);
            assertNull(d.defaultInputMethod);
            assertNull(d.enabledInputMethods);
            assertFalse(d.resetSubtype);
        }
    }

    @Test
    public void alreadyVibeKeyboard_leftUntouchedAndMarksDone() {
        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                true,
                null,
                "org.vibeos.keyboard/.VibeImeService",
                "org.vibeos.keyboard/.VibeImeService",
                false,
                true);
        assertTrue(d.recordMarker);
        assertNull(d.defaultInputMethod);
        assertNull(d.enabledInputMethods);
        assertFalse(d.resetSubtype);
    }

    @Test
    public void multiBootLifecycle_neverOverridesLaterUserChoice() {
        String marker = null;
        String defIme = "com.android.inputmethod.latin/.LatinIME";
        String enabled = "com.android.inputmethod.latin/.LatinIME";

        // First boot after OTA.
        VibeImeDefaultUpgrade.Decision boot1 = VibeImeDefaultUpgrade.evaluate(
                true, marker, defIme, enabled, false, true);
        assertTrue(boot1.shouldWriteDefaultIme());
        defIme = boot1.defaultInputMethod;
        enabled = boot1.enabledInputMethods;
        marker = VibeImeDefaultUpgrade.MARKER_DONE;

        // User installs and switches to another keyboard.
        defIme = "org.helium314.latin/.LatinIME";
        enabled = enabled + ":" + defIme;

        // Second boot: complete no-op.
        VibeImeDefaultUpgrade.Decision boot2 = VibeImeDefaultUpgrade.evaluate(
                true, marker, defIme, enabled, false, true);
        assertFalse(boot2.recordMarker);
        assertFalse(boot2.shouldWriteDefaultIme());
        assertFalse(boot2.shouldWriteEnabledImes());
    }

    @Test
    public void otaFromLegacyRamsImeService_migratesDefaultAndEnabledPreservingSubtypes() {
        final String legacyIme = VibeImeDefaultUpgrade.LEGACY_RAMS_IME_ID;
        final String enabled = legacyIme + ";123;456:dev.patrickgold.florisboard/.FlorisImeService";

        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                true, null, legacyIme, enabled, false, true);
        assertTrue(d.recordMarker);
        assertEquals(VibeImeDefaultUpgrade.TARGET_IME_ID, d.defaultInputMethod);
        assertEquals(
                VibeImeDefaultUpgrade.TARGET_IME_ID
                        + ";123;456:dev.patrickgold.florisboard/.FlorisImeService",
                d.enabledInputMethods);
        assertFalse(d.resetSubtype);

        // Second run with marker set -> complete no-op.
        VibeImeDefaultUpgrade.Decision second = VibeImeDefaultUpgrade.evaluate(
                true,
                VibeImeDefaultUpgrade.MARKER_DONE,
                d.defaultInputMethod,
                d.enabledInputMethods,
                false,
                true);
        assertFalse(second.recordMarker);
        assertFalse(second.shouldWriteDefaultIme());
        assertFalse(second.shouldWriteEnabledImes());
    }

    @Test
    public void otaThirdPartyDefaultWithLegacyEnabled_rewritesOnlyEnabledEntry() {
        final String thirdParty = "dev.patrickgold.florisboard/.FlorisImeService";
        final String enabled = thirdParty + ":" + VibeImeDefaultUpgrade.LEGACY_RAMS_IME_ID + ";99";
        VibeImeDefaultUpgrade.Decision d = VibeImeDefaultUpgrade.evaluate(
                true, null, thirdParty, enabled, false, true);
        assertTrue(d.recordMarker);
        assertFalse(d.shouldWriteDefaultIme());
        assertEquals(thirdParty + ":" + VibeImeDefaultUpgrade.TARGET_IME_ID + ";99", d.enabledInputMethods);
    }
}
