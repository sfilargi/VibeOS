// SPDX-License-Identifier: Apache-2.0
// Compile-time stub matching stock com.oplus.camera.unit.sdk.jar (NOT packaged in APK).
package com.oplus.ocs.camera.appinterface;

import android.hardware.camera2.CameraCharacteristics;
import android.util.Size;
import java.util.List;
import java.util.Map;

public interface CameraDeviceInfoInterface {
    CameraCharacteristics getCameraCharacteristics();

    Object getPreviewParameterRange(String key);

    List<Size> getSupportPictureSize();

    List<Size> getSupportPreviewSize(int format);

    List<Size> getSupportVideoSize();

    List<Size> getSupportVideoSize(Map<String, String> configFeatures);
}
