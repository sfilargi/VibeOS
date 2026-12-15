// SPDX-License-Identifier: Apache-2.0
package com.oplus.wrapper.hardware.camera2;

import com.oplus.wrapper.hardware.camera2.impl.CameraMetadataNative;

/**
 * Clean-room VibeOS wrapper for {@code android.hardware.camera2.CameraCharacteristics}
 * hidden native metadata accessor (probed reflectively by
 * {@code ApsUtils.getMetadataPtrForJni}).
 */
public class CameraCharacteristics {
    private final android.hardware.camera2.CameraCharacteristics mCameraCharacteristics;

    public CameraCharacteristics(
            android.hardware.camera2.CameraCharacteristics cameraCharacteristics) {
        mCameraCharacteristics = cameraCharacteristics;
    }

    public CameraMetadataNative getNativeMetadata() {
        if (mCameraCharacteristics == null) {
            return null;
        }
        android.hardware.camera2.impl.CameraMetadataNative metadataNative =
                mCameraCharacteristics.getNativeMetadata();
        if (metadataNative == null) {
            return null;
        }
        return new CameraMetadataNative(metadataNative);
    }
}
