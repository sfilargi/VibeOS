/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.wallpaper;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Pure-JVM host unit tests for {@link RamsDefaultWallpaperUpgrade} decision logic.
 */
public class RamsDefaultWallpaperUpgradeTest {

    @Test
    public void gateDisabled_isCompleteNoOp() {
        RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
                /* gateEnabled= */ false,
                /* markerValue= */ null,
                /* systemIsStaticImageComponent= */ true,
                /* systemHasCustomFiles= */ false,
                /* lockSeparateFromSystem= */ false,
                /* lockIsStaticImageComponent= */ true,
                /* lockHasCustomFiles= */ false);
        assertFalse(d.shouldResetDefaultWallpaper);
        assertFalse(d.shouldWriteMarker);
    }

    @Test
    public void markerAlreadySet_neverRunsAgain() {
        RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
                /* gateEnabled= */ true,
                /* markerValue= */ RamsDefaultWallpaperUpgrade.MARKER_DONE,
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
        for (String marker : new String[] {null, "", "0"}) {
            RamsDefaultWallpaperUpgrade.Decision d = RamsDefaultWallpaperUpgrade.evaluate(
                    /* gateEnabled= */ true,
                    marker,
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
                /* systemIsStaticImageComponent= */ true,
                /* systemHasCustomFiles= */ false,
                /* lockSeparateFromSystem= */ true,
                /* lockIsStaticImageComponent= */ true,
                /* lockHasCustomFiles= */ false);
        assertTrue(d.shouldResetDefaultWallpaper);
        assertTrue(d.shouldWriteMarker);
    }
}
