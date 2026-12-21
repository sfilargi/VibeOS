/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera

/**
 * Lock-screen camera entry point (`STILL_IMAGE_CAMERA_SECURE`, `IMAGE_CAPTURE_SECURE`).
 *
 * Declared with `android:showWhenLocked="true"` in `AndroidManifest.xml`; runs the same
 * CameraX viewfinder with `SecureSessionPolicy` hiding Settings and pre-existing gallery media.
 */
class SecureCameraActivity : CameraActivity() {
    override fun isSecureCameraActivity(): Boolean = true
}
