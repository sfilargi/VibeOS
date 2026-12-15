// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

/**
 * Isolated lock-screen camera activity for {@code STILL_IMAGE_CAMERA_SECURE} and
 * {@code IMAGE_CAPTURE_SECURE}. Runs in its own task excluded from recents with
 * {@code android:showWhenLocked="true"} while restricting media review strictly to items
 * captured in the current locked session.
 */
public final class SecureCameraActivity extends CameraActivity {
    @Override
    protected boolean isSecureCameraActivity() {
        return true;
    }
}
