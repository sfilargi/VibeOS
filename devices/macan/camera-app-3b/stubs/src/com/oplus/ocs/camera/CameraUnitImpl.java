// SPDX-License-Identifier: Apache-2.0
// Compile-time stub matching stock com.oplus.camera.unit.sdk.jar (NOT packaged in APK).
package com.oplus.ocs.camera;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import com.oplus.ocs.camera.appinterface.ApsStateCallback;
import com.oplus.ocs.camera.appinterface.CameraDeviceInfoInterface;
import com.oplus.ocs.camera.appinterface.CameraStateCallbackAdapter;
import com.oplus.ocs.camera.appinterface.CameraUnitInterface;
import java.util.List;

public class CameraUnitImpl implements CameraUnitInterface {
    public CameraUnitImpl() {
        throw new RuntimeException("stub");
    }

    @Override
    public boolean checkAuthenticationPermission(
            Context context, String versionName, int versionCode) {
        throw new RuntimeException("stub");
    }

    @Override
    public List<String> getAllSupportCameraType() {
        throw new RuntimeException("stub");
    }

    @Override
    public CameraDeviceInfoInterface getCameraDeviceInfo(String cameraType, String modeName) {
        throw new RuntimeException("stub");
    }

    @Override
    public String getCameraUnitSDKVersion() {
        throw new RuntimeException("stub");
    }

    @Override
    public void initialize(Context context, ApsStateCallback callback) {
        throw new RuntimeException("stub");
    }

    @Override
    public void openCamera(
            String cameraType, CameraStateCallbackAdapter callback, Handler handler) {
        throw new RuntimeException("stub");
    }

    @Override
    public void preOpenCamera(Context context) {
        throw new RuntimeException("stub");
    }

    @Override
    public void release() {
        throw new RuntimeException("stub");
    }

    @Override
    public void setPreCaptureParams(Bundle bundle) {
        throw new RuntimeException("stub");
    }
}
