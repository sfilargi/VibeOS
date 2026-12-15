// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2;

import android.hardware.camera2.impl.CameraMetadataNative;

public class TotalCaptureResult extends CaptureResult {
    public TotalCaptureResult(CameraMetadataNative metadata, int sequenceId) {
        super(metadata, sequenceId);
    }
}
