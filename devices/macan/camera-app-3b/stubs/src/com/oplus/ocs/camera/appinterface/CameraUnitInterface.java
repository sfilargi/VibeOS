// SPDX-License-Identifier: Apache-2.0
// Compile-time stub matching stock com.oplus.camera.unit.sdk.jar (NOT packaged in APK).
package com.oplus.ocs.camera.appinterface;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import java.util.List;

public interface CameraUnitInterface {
    boolean checkAuthenticationPermission(Context context, String versionName, int versionCode);

    List<String> getAllSupportCameraType();

    CameraDeviceInfoInterface getCameraDeviceInfo(String cameraType, String modeName);

    String getCameraUnitSDKVersion();

    void initialize(Context context, ApsStateCallback callback);

    void openCamera(
            String cameraType, CameraStateCallbackAdapter callback, Handler handler);

    void preOpenCamera(Context context);

    void release();

    void setPreCaptureParams(Bundle bundle);
}
