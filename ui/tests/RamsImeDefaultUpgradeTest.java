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

public class RamsImeDefaultUpgradeTest {

    @Test
    public void gateDisabled_isCompleteNoOp() {
        RamsImeDefaultUpgrade.Decision d = RamsImeDefaultUpgrade.evaluate(
                false,
                null,
                RamsImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                RamsImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                false,
                true);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteDefaultIme());
        assertFalse(d.shouldWriteEnabledImes());
        assertFalse(d.resetSubtype);
    }

    @Test
    public void markerAlreadyDone_isNoOp() {
        RamsImeDefaultUpgrade.Decision d = RamsImeDefaultUpgrade.evaluate(
                true,
                RamsImeDefaultUpgrade.MARKER_DONE,
                RamsImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                RamsImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                false,
                true);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteDefaultIme());
        assertFalse(d.shouldWriteEnabledImes());
        assertFalse(d.resetSubtype);
    }

    @Test
    public void targetImeNotInstalled_doesNotBurnMarker() {
        RamsImeDefaultUpgrade.Decision d = RamsImeDefaultUpgrade.evaluate(
                true,
                null,
                RamsImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                RamsImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                false,
                false);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteDefaultIme());
    }

    @Test
    public void latinImeStillInstalled_doesNotMigrateOrBurnMarker() {
        RamsImeDefaultUpgrade.Decision d = RamsImeDefaultUpgrade.evaluate(
                true,
                null,
                RamsImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                RamsImeDefaultUpgrade.LEGACY_LATIN_IME_ID,
                true,
                true);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteDefaultIme());
    }

    @Test
    public void otaUpgradeFromLatinImeOnly_replacesDefaultAndEnabledAndResetsSubtype() {
        RamsImeDefaultUpgrade.Decision d = RamsImeDefaultUpgrade.evaluate(
                true,
                null,
                "com.android.inputmethod.latin/.LatinIME",
                "com.android.inputmethod.latin/.LatinIME",
                false,
                true);
        assertTrue(d.recordMarker);
        assertEquals("org.vibeos.keyboard/.RamsImeService", d.defaultInputMethod);
        assertEquals("org.vibeos.keyboard/.RamsImeService", d.enabledInputMethods);
        assertTrue(d.resetSubtype);
    }

    @Test
    public void otaUpgradeFromLatinImeWithSubtypes_stripsStaleLatinEntry() {
        RamsImeDefaultUpgrade.Decision d = RamsImeDefaultUpgrade.evaluate(
                true,
                null,
                "com.android.inputmethod.latin/.LatinIME",
                "com.android.inputmethod.latin/.LatinIME;-921088104;2032563401",
                false,
                true);
        assertTrue(d.recordMarker);
        assertEquals("org.vibeos.keyboard/.RamsImeService", d.defaultInputMethod);
        assertEquals("org.vibeos.keyboard/.RamsImeService", d.enabledInputMethods);
        assertTrue(d.resetSubtype);
    }

    @Test
    public void otaUpgradeFromFullLatinComponentName_migrates() {
        RamsImeDefaultUpgrade.Decision d = RamsImeDefaultUpgrade.evaluate(
                true,
                null,
                "com.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME",
                "com.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME;123",
                false,
                true);
        assertTrue(d.recordMarker);
        assertEquals("org.vibeos.keyboard/.RamsImeService", d.defaultInputMethod);
        assertEquals("org.vibeos.keyboard/.RamsImeService", d.enabledInputMethods);
        assertTrue(d.resetSubtype);
    }

    @Test
    public void otaUpgradeWithCoEnabledThirdPartyIme_migratesToRamsAndPreservesThirdParty() {
        // Reproduces the IMMS upgrade bug where a second enabled non-aux IME prevents
        // InputMethodManagerService from running reenableImesLocked().
        RamsImeDefaultUpgrade.Decision d = RamsImeDefaultUpgrade.evaluate(
                true,
                null,
                "com.android.inputmethod.latin/.LatinIME",
                "com.android.inputmethod.latin/.LatinIME;-921088104:dev.patrickgold.florisboard/.FlorisImeService;42",
                false,
                true);
        assertTrue(d.recordMarker);
        assertEquals("org.vibeos.keyboard/.RamsImeService", d.defaultInputMethod);
        assertEquals(
                "org.vibeos.keyboard/.RamsImeService:dev.patrickgold.florisboard/.FlorisImeService;42",
                d.enabledInputMethods);
        assertTrue(d.resetSubtype);
    }

    @Test
    public void otaUpgradeWhenTargetAlreadyEnabled_doesNotDuplicateTarget() {
        RamsImeDefaultUpgrade.Decision d = RamsImeDefaultUpgrade.evaluate(
                true,
                null,
                "com.android.inputmethod.latin/.LatinIME",
                "com.android.inputmethod.latin/.LatinIME:org.vibeos.keyboard/.RamsImeService;77:com.example/.VoiceIme",
                false,
                true);
        assertTrue(d.recordMarker);
        assertEquals("org.vibeos.keyboard/.RamsImeService", d.defaultInputMethod);
        assertEquals(
                "org.vibeos.keyboard/.RamsImeService;77:com.example/.VoiceIme",
                d.enabledInputMethods);
        assertTrue(d.resetSubtype);
    }

    @Test
    public void otaUpgradeWhenEnabledListEmptyOrMissingLatin_addsTarget() {
        assertEquals(
                "org.vibeos.keyboard/.RamsImeService",
                RamsImeDefaultUpgrade.rewriteEnabledInputMethods(null));
        assertEquals(
                "org.vibeos.keyboard/.RamsImeService",
                RamsImeDefaultUpgrade.rewriteEnabledInputMethods("   "));
        assertEquals(
                "dev.patrickgold.florisboard/.FlorisImeService:org.vibeos.keyboard/.RamsImeService",
                RamsImeDefaultUpgrade.rewriteEnabledInputMethods(
                        "dev.patrickgold.florisboard/.FlorisImeService"));
    }

    @Test
    public void userChoseThirdPartyIme_leftUntouchedAndMarksDone() {
        RamsImeDefaultUpgrade.Decision d = RamsImeDefaultUpgrade.evaluate(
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
            RamsImeDefaultUpgrade.Decision d = RamsImeDefaultUpgrade.evaluate(
                    true, null, def, null, false, true);
            assertTrue(d.recordMarker);
            assertNull(d.defaultInputMethod);
            assertNull(d.enabledInputMethods);
            assertFalse(d.resetSubtype);
        }
    }

    @Test
    public void alreadyRamsKeyboard_leftUntouchedAndMarksDone() {
        RamsImeDefaultUpgrade.Decision d = RamsImeDefaultUpgrade.evaluate(
                true,
                null,
                "org.vibeos.keyboard/.RamsImeService",
                "org.vibeos.keyboard/.RamsImeService",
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
        RamsImeDefaultUpgrade.Decision boot1 = RamsImeDefaultUpgrade.evaluate(
                true, marker, defIme, enabled, false, true);
        assertTrue(boot1.shouldWriteDefaultIme());
        defIme = boot1.defaultInputMethod;
        enabled = boot1.enabledInputMethods;
        marker = RamsImeDefaultUpgrade.MARKER_DONE;

        // User installs and switches to another keyboard.
        defIme = "org.helium314.latin/.LatinIME";
        enabled = enabled + ":" + defIme;

        // Second boot: complete no-op.
        RamsImeDefaultUpgrade.Decision boot2 = RamsImeDefaultUpgrade.evaluate(
                true, marker, defIme, enabled, false, true);
        assertFalse(boot2.recordMarker);
        assertFalse(boot2.shouldWriteDefaultIme());
        assertFalse(boot2.shouldWriteEnabledImes());
    }
}
