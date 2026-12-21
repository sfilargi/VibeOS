/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Pure-JVM host unit tests for {@link VibeDefaultWallpaperUpgrade} decision logic.
 */
public class VibeDefaultWallpaperUpgradeTest {

    private static final String PAPER_WHITE = "paper-white-default-id";
    private static final String V5_BLACK = "v5-black-default-id";

    @Test
    public void defaultChangedAfterEarlierRefresh_resetsAgain() {
        // Release 31 phone: refreshed for the VibeOS paper-white default, then v5 made it black.
        VibeDefaultWallpaperUpgrade.Decision d = VibeDefaultWallpaperUpgrade.evaluate(
                /* gateEnabled= */ true,
                /* markerValue= */ PAPER_WHITE,
                /* defaultWallpaperId= */ V5_BLACK,
                /* systemIsStaticImageComponent= */ true,
                /* systemHasCustomFiles= */ false,
                /* lockSeparateFromSystem= */ false,
                /* lockIsStaticImageComponent= */ true,
                /* lockHasCustomFiles= */ false);
        assertTrue(d.shouldResetDefaultWallpaper);
        assertTrue(d.shouldWriteMarker);
    }

    @Test
    public void noDefaultWallpaper_isNoOp() {
        VibeDefaultWallpaperUpgrade.Decision d = VibeDefaultWallpaperUpgrade.evaluate(
                /* gateEnabled= */ true,
                /* markerValue= */ null,
                /* defaultWallpaperId= */ null,
                /* systemIsStaticImageComponent= */ true,
                /* systemHasCustomFiles= */ false,
                /* lockSeparateFromSystem= */ false,
                /* lockIsStaticImageComponent= */ true,
                /* lockHasCustomFiles= */ false);
        assertFalse(d.shouldResetDefaultWallpaper);
        assertFalse(d.shouldWriteMarker);
    }

    @Test
    public void identify_isSha256OfTheImageBytes() throws IOException {
        assertNull(VibeDefaultWallpaperUpgrade.identify(null));
        assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                VibeDefaultWallpaperUpgrade.identify(
                        new ByteArrayInputStream("abc".getBytes(StandardCharsets.US_ASCII))));
        final byte[] large = new byte[20000];
        large[19999] = 1;
        final byte[] other = new byte[20000];
        assertFalse(VibeDefaultWallpaperUpgrade.identify(new ByteArrayInputStream(large))
                .equals(VibeDefaultWallpaperUpgrade.identify(new ByteArrayInputStream(other))));
    }

    @Test
    public void gateDisabled_isCompleteNoOp() {
        VibeDefaultWallpaperUpgrade.Decision d = VibeDefaultWallpaperUpgrade.evaluate(
                /* gateEnabled= */ false,
                /* markerValue= */ null,
                /* defaultWallpaperId= */ V5_BLACK,
                /* systemIsStaticImageComponent= */ true,
                /* systemHasCustomFiles= */ false,
                /* lockSeparateFromSystem= */ false,
                /* lockIsStaticImageComponent= */ true,
                /* lockHasCustomFiles= */ false);
        assertFalse(d.shouldResetDefaultWallpaper);
        assertFalse(d.shouldWriteMarker);
    }

    @Test
    public void markerMatchesCurrentDefault_isNoOp() {
        VibeDefaultWallpaperUpgrade.Decision d = VibeDefaultWallpaperUpgrade.evaluate(
                /* gateEnabled= */ true,
                /* markerValue= */ V5_BLACK,
                /* defaultWallpaperId= */ V5_BLACK,
                /* systemIsStaticImageComponent= */ true,
                /* systemHasCustomFiles= */ false,
                /* lockSeparateFromSystem= */ false,
                /* lockIsStaticImageComponent= */ true,
                /* lockHasCustomFiles= */ false);
        assertFalse(d.shouldResetDefaultWallpaper);
        assertFalse(d.shouldWriteMarker);
    }

    @Test
    public void defaultWallpaperWithNoUserFiles_resetsStaleColorsAndWritesMarker() {
        for (String marker : new String[] {null, "", "1", PAPER_WHITE}) {
            VibeDefaultWallpaperUpgrade.Decision d = VibeDefaultWallpaperUpgrade.evaluate(
                    /* gateEnabled= */ true,
                    marker,
                    /* defaultWallpaperId= */ V5_BLACK,
                    /* systemIsStaticImageComponent= */ true,
                    /* systemHasCustomFiles= */ false,
                    /* lockSeparateFromSystem= */ false,
                    /* lockIsStaticImageComponent= */ true,
                    /* lockHasCustomFiles= */ false);
            assertTrue("Expected reset for marker=" + marker, d.shouldResetDefaultWallpaper);
            assertTrue("Expected marker write for marker=" + marker, d.shouldWriteMarker);
        }
    }

    @Test
    public void customSystemImageFile_preservesUserWallpaperAndWritesMarker() {
        VibeDefaultWallpaperUpgrade.Decision d = VibeDefaultWallpaperUpgrade.evaluate(
                /* gateEnabled= */ true,
                /* markerValue= */ null,
                /* defaultWallpaperId= */ V5_BLACK,
                /* systemIsStaticImageComponent= */ true,
                /* systemHasCustomFiles= */ true,
                /* lockSeparateFromSystem= */ false,
                /* lockIsStaticImageComponent= */ true,
                /* lockHasCustomFiles= */ false);
        assertFalse(d.shouldResetDefaultWallpaper);
        assertTrue(d.shouldWriteMarker);
    }

    @Test
    public void liveSystemWallpaper_preservesUserWallpaperAndWritesMarker() {
        VibeDefaultWallpaperUpgrade.Decision d = VibeDefaultWallpaperUpgrade.evaluate(
                /* gateEnabled= */ true,
                /* markerValue= */ null,
                /* defaultWallpaperId= */ V5_BLACK,
                /* systemIsStaticImageComponent= */ false,
                /* systemHasCustomFiles= */ false,
                /* lockSeparateFromSystem= */ false,
                /* lockIsStaticImageComponent= */ true,
                /* lockHasCustomFiles= */ false);
        assertFalse(d.shouldResetDefaultWallpaper);
        assertTrue(d.shouldWriteMarker);
    }

    @Test
    public void separateCustomLockImage_preservesUserWallpaperAndWritesMarker() {
        VibeDefaultWallpaperUpgrade.Decision d = VibeDefaultWallpaperUpgrade.evaluate(
                /* gateEnabled= */ true,
                /* markerValue= */ null,
                /* defaultWallpaperId= */ V5_BLACK,
                /* systemIsStaticImageComponent= */ true,
                /* systemHasCustomFiles= */ false,
                /* lockSeparateFromSystem= */ true,
                /* lockIsStaticImageComponent= */ true,
                /* lockHasCustomFiles= */ true);
        assertFalse(d.shouldResetDefaultWallpaper);
        assertTrue(d.shouldWriteMarker);
    }

    @Test
    public void separateLiveLockWallpaper_preservesUserWallpaperAndWritesMarker() {
        VibeDefaultWallpaperUpgrade.Decision d = VibeDefaultWallpaperUpgrade.evaluate(
                /* gateEnabled= */ true,
                /* markerValue= */ null,
                /* defaultWallpaperId= */ V5_BLACK,
                /* systemIsStaticImageComponent= */ true,
                /* systemHasCustomFiles= */ false,
                /* lockSeparateFromSystem= */ true,
                /* lockIsStaticImageComponent= */ false,
                /* lockHasCustomFiles= */ false);
        assertFalse(d.shouldResetDefaultWallpaper);
        assertTrue(d.shouldWriteMarker);
    }

    @Test
    public void separateEmptyStaticLockWallpaper_resetsBothAndWritesMarker() {
        VibeDefaultWallpaperUpgrade.Decision d = VibeDefaultWallpaperUpgrade.evaluate(
                /* gateEnabled= */ true,
                /* markerValue= */ null,
                /* defaultWallpaperId= */ V5_BLACK,
                /* systemIsStaticImageComponent= */ true,
                /* systemHasCustomFiles= */ false,
                /* lockSeparateFromSystem= */ true,
                /* lockIsStaticImageComponent= */ true,
                /* lockHasCustomFiles= */ false);
        assertTrue(d.shouldResetDefaultWallpaper);
        assertTrue(d.shouldWriteMarker);
    }

    @Test
    public void legacyMarkerMigration_copiesOnceDeletesOldAndIsIdempotent() {
        // Nothing present -> nothing written or deleted.
        VibeDefaultWallpaperUpgrade.MarkerMigration none =
                VibeDefaultWallpaperUpgrade.resolveMarkerMigration(null, null);
        assertNull(none.effectiveMarker);
        assertFalse(none.shouldWriteNew);
        assertFalse(none.shouldDeleteLegacy);

        // Legacy present, new unset -> copy to new and delete legacy.
        VibeDefaultWallpaperUpgrade.MarkerMigration migrated =
                VibeDefaultWallpaperUpgrade.resolveMarkerMigration(V5_BLACK, null);
        assertEquals(V5_BLACK, migrated.effectiveMarker);
        assertTrue(migrated.shouldWriteNew);
        assertTrue(migrated.shouldDeleteLegacy);

        // Second run after legacy deleted -> no-op.
        VibeDefaultWallpaperUpgrade.MarkerMigration second =
                VibeDefaultWallpaperUpgrade.resolveMarkerMigration(null, V5_BLACK);
        assertEquals(V5_BLACK, second.effectiveMarker);
        assertFalse(second.shouldWriteNew);
        assertFalse(second.shouldDeleteLegacy);

        // Both present -> preserve new, delete legacy.
        VibeDefaultWallpaperUpgrade.MarkerMigration both =
                VibeDefaultWallpaperUpgrade.resolveMarkerMigration(PAPER_WHITE, V5_BLACK);
        assertEquals(V5_BLACK, both.effectiveMarker);
        assertFalse(both.shouldWriteNew);
        assertTrue(both.shouldDeleteLegacy);
    }
}
