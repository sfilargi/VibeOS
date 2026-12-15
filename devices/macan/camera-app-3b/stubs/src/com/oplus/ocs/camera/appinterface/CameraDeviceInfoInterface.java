// SPDX-License-Identifier: Apache-2.0
// Compile-time stub matching stock com.oplus.camera.unit.sdk.jar (NOT packaged in APK).
package com.oplus.ocs.camera.appinterface;

import android.hardware.camera2.CameraCharacteristics;
import android.util.Size;
import java.util.List;

public interface CameraDeviceInfoInterface {
    CameraCharacteristics getCameraCharacteristics();

    List<Size> getSupportPictureSize();

    List<Size> getSupportPreviewSize(int format);

    List<Size> getSupportVideoSize();
}
