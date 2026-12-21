/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureSessionPolicyTest {

    @Test
    fun secureLaunchBlocksPreExistingGalleryAndAllowsOnlySessionCaptures() {
        val policy = SecureSessionPolicy()
        policy.onLaunchIntent(
            SecureSessionPolicy.ACTION_STILL_IMAGE_CAMERA_SECURE,
            isSecureActivity = true,
            keyguardLocked = true,
        )
        assertTrue(policy.isSecureIntent())
        assertTrue(policy.shouldRestrictToSessionMedia(true))
        assertFalse(policy.onExistingGalleryLoaded("content://media/old/1", "image/jpeg", true))
        assertNull(policy.latestUri())
        assertFalse(policy.canOpenLatestMedia(true))

        policy.onMediaCaptured("content://media/new/2", "image/jpeg", true)
        assertEquals("content://media/new/2", policy.latestUri())
        assertTrue(policy.canOpenLatestMedia(true))
        assertTrue(policy.requiresKeyguardDismissalToOpen(true))
    }

    @Test
    fun lockingKeyguardClearsPreExistingGalleryMedia() {
        val policy = SecureSessionPolicy()
        policy.onLaunchIntent("android.intent.action.MAIN", false, false)
        assertTrue(policy.onExistingGalleryLoaded("content://media/old/1", "image/jpeg", false))
        assertTrue(policy.canOpenLatestMedia(false))

        assertTrue(policy.syncKeyguardState(true))
        assertNull(policy.latestUri())
        assertFalse(policy.canOpenLatestMedia(true))
    }
}
