// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2;

import android.hardware.camera2.impl.CameraMetadataNative;

public class CameraCharacteristics {
    private final CameraMetadataNative mMetadata;

    public CameraCharacteristics(CameraMetadataNative metadata) {
        mMetadata = metadata;
    }

    public CameraMetadataNative getNativeMetadata() {
        return mMetadata;
    }
}
