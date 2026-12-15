// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SecureSessionPolicyTest {

    @Test
    public void identifiesSecureActions() {
        assertTrue(SecureSessionPolicy.isSecureAction(
                SecureSessionPolicy.ACTION_STILL_IMAGE_CAMERA_SECURE));
        assertTrue(SecureSessionPolicy.isSecureAction(
                SecureSessionPolicy.ACTION_IMAGE_CAPTURE_SECURE));
        assertFalse(SecureSessionPolicy.isSecureAction("android.intent.action.MAIN"));
        assertFalse(SecureSessionPolicy.isSecureAction("android.media.action.STILL_IMAGE_CAMERA"));
        assertFalse(SecureSessionPolicy.isSecureAction(null));
    }

    @Test
    public void lockScreenBlocksPreExistingGalleryAndAllowsOnlyCurrentSessionMedia() {
        SecureSessionPolicy p = new SecureSessionPolicy();
        // Unlocked launch loads existing gallery photo.
        p.onLaunchIntent("android.intent.action.MAIN", false, false);
        assertFalse(p.isSecureIntent());
        assertFalse(p.shouldRestrictToSessionMedia(false));
        assertTrue(p.onExistingGalleryLoaded("content://media/1", "image/jpeg", false));
        assertTrue(p.canOpenLatestMedia(false));
        assertFalse(p.requiresKeyguardDismissalToOpen(false));

        // Transition to lock-screen secure launch clears pre-existing gallery URI.
        p.onLaunchIntent(SecureSessionPolicy.ACTION_STILL_IMAGE_CAMERA_SECURE, true, true);
        assertTrue(p.isSecureIntent());
        assertTrue(p.shouldRestrictToSessionMedia(true));
        assertNull(p.latestUri());
        assertFalse(p.canOpenLatestMedia(true));

        // Pre-existing gallery query results must be ignored in secure/locked session.
        assertFalse(p.onExistingGalleryLoaded("content://media/1", "image/jpeg", true));
        assertNull(p.latestUri());

        // Capturing a photo during the locked session makes ONLY that photo accessible.
        p.onMediaCaptured("content://media/99", "image/jpeg", true);
        assertEquals("content://media/99", p.latestUri());
        assertEquals("image/jpeg", p.latestMimeType());
        assertTrue(p.canOpenLatestMedia(true));
        assertTrue(p.requiresKeyguardDismissalToOpen(true));

        // A new secure session clears previously captured lock-screen media.
        p.onLaunchIntent(SecureSessionPolicy.ACTION_STILL_IMAGE_CAMERA_SECURE, true, true);
        assertNull(p.latestUri());
        assertFalse(p.canOpenLatestMedia(true));
    }

    @Test
    public void keyguardLockingClearsPreExistingMediaOnResume() {
        SecureSessionPolicy p = new SecureSessionPolicy();
        p.onLaunchIntent("android.intent.action.MAIN", false, false);
        p.onExistingGalleryLoaded("content://media/7", "image/jpeg", false);
        assertEquals("content://media/7", p.latestUri());

        // Device locks while activity is paused -> onResume sync clears pre-existing URI.
        assertTrue(p.syncKeyguardState(true));
        assertNull(p.latestUri());
        assertFalse(p.canOpenLatestMedia(true));
    }

    @Test
    public void preservesCapturedMimeTypeAcrossModeSwitches() {
        SecureSessionPolicy p = new SecureSessionPolicy();
        p.onLaunchIntent("android.intent.action.MAIN", false, false);

        // Capture JPEG -> MIME stays image/jpeg regardless of UI mode.
        p.onMediaCaptured("content://media/img/10", "image/jpeg", false);
        assertEquals("image/jpeg", p.latestMimeType());

        // Record MP4 -> MIME becomes video/mp4 regardless of UI mode.
        p.onMediaCaptured("content://media/vid/20", "video/mp4", false);
        assertEquals("video/mp4", p.latestMimeType());

        // Null/blank MIME falls back cleanly.
        p.onMediaCaptured("content://media/img/30", "", false);
        assertEquals("image/jpeg", p.latestMimeType());
    }
}
