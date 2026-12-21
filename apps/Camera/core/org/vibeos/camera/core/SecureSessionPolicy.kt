/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.core

/**
 * Pure-Kotlin state tracker for lock-screen secure camera sessions and latest captured media.
 *
 * Follows standard AOSP secure camera isolation (e.g. `MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE`):
 * - Only secure camera actions (`STILL_IMAGE_CAMERA_SECURE`, `IMAGE_CAPTURE_SECURE`) may display
 *   over the keyguard.
 * - While locked or in a secure session, pre-existing gallery media is never queried or exposed;
 *   only items captured during the current secure session may be opened after keyguard dismissal.
 */
class SecureSessionPolicy {

    companion object {
        const val ACTION_STILL_IMAGE_CAMERA_SECURE =
            "android.media.action.STILL_IMAGE_CAMERA_SECURE"
        const val ACTION_IMAGE_CAPTURE_SECURE =
            "android.media.action.IMAGE_CAPTURE_SECURE"

        fun isSecureAction(action: String?): Boolean =
            ACTION_STILL_IMAGE_CAMERA_SECURE == action || ACTION_IMAGE_CAPTURE_SECURE == action
    }

    private var secureIntent: Boolean = false
    private var latestUri: String? = null
    private var latestMimeType: String? = null
    private val secureSessionUris = HashSet<String>()

    fun onLaunchIntent(action: String?, isSecureActivity: Boolean, keyguardLocked: Boolean) {
        val secure = isSecureActivity || isSecureAction(action)
        val wasSecure = secureIntent
        secureIntent = secure
        if (secure || keyguardLocked) {
            clearSessionMedia()
        } else if (wasSecure) {
            secureSessionUris.clear()
        }
    }

    fun syncKeyguardState(keyguardLocked: Boolean): Boolean {
        if (keyguardLocked && latestUri != null && latestUri !in secureSessionUris) {
            clearSessionMedia()
            return true
        }
        return false
    }

    fun isSecureIntent(): Boolean = secureIntent

    fun shouldRestrictToSessionMedia(keyguardLocked: Boolean): Boolean =
        secureIntent || keyguardLocked

    fun onExistingGalleryLoaded(uri: String?, mimeType: String?, keyguardLocked: Boolean): Boolean {
        if (uri == null || shouldRestrictToSessionMedia(keyguardLocked)) {
            return false
        }
        if (latestUri == null) {
            latestUri = uri
            latestMimeType = normalizeMimeType(mimeType, "image/*")
            return true
        }
        return false
    }

    fun onMediaCaptured(uri: String?, mimeType: String?, keyguardLocked: Boolean) {
        if (uri == null) return
        latestUri = uri
        latestMimeType = normalizeMimeType(mimeType, "image/jpeg")
        if (secureIntent || keyguardLocked) {
            secureSessionUris.add(uri)
        }
    }

    fun clearSessionMedia() {
        latestUri = null
        latestMimeType = null
        secureSessionUris.clear()
    }

    fun latestUri(): String? = latestUri

    fun latestMimeType(): String? = latestMimeType

    fun canOpenLatestMedia(keyguardLocked: Boolean): Boolean {
        val uri = latestUri ?: return false
        return if (keyguardLocked || secureIntent) {
            uri in secureSessionUris
        } else {
            true
        }
    }

    fun requiresKeyguardDismissalToOpen(keyguardLocked: Boolean): Boolean =
        keyguardLocked && canOpenLatestMedia(true)

    private fun normalizeMimeType(mimeType: String?, fallback: String): String =
        if (!mimeType.isNullOrBlank()) mimeType else fallback
}
