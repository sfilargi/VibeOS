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
 * Pure-JVM host unit tests for {@link RamsDefaultWallpaperUpgrade} decision logic.
 */
public class RamsDefaultWallpaperUpgradeTest {

    private static final String PAPER_WHITE = "paper-white-default-id";
    private static final String V5_BLACK = "v5-black-default-id";

    @Test
    public void defaultChangedAfterEarlierRefresh_resetsAgain() {
        // Release 31 phone: refreshed for the RamsOS paper-white default, then v5 made it black.
        RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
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
        RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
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
        assertNull(RamsDefaultWallpaperUpgrade.identify(null));
        assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                RamsDefaultWallpaperUpgrade.identify(
                        new ByteArrayInputStream("abc".getBytes(StandardCharsets.US_ASCII))));
        final byte[] large = new byte[20000];
        large[19999] = 1;
        final byte[] other = new byte[20000];
        assertFalse(RamsDefaultWallpaperUpgrade.identify(new ByteArrayInputStream(large))
                .equals(RamsDefaultWallpaperUpgrade.identify(new ByteArrayInputStream(other))));
    }

    @Test
    public void gateDisabled_isCompleteNoOp() {
        RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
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
        RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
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
            RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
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
        RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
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
        RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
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
        RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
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
        RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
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
        RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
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
}
