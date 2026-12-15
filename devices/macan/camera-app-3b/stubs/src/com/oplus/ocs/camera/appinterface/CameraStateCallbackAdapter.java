// SPDX-License-Identifier: Apache-2.0
// Compile-time stub matching stock com.oplus.camera.unit.sdk.jar (NOT packaged in APK).
package com.oplus.ocs.camera.appinterface;

import com.oplus.ocs.camera.common.util.ErrorResult;

public abstract class CameraStateCallbackAdapter {
    public void onApsFrameworkError(String err, String msg) {}

    public void onCameraClosed() {}

    public void onCameraDisconnected() {}

    public void onCameraError(ErrorResult errorResult) {}

    public void onCameraOpened(CameraDeviceInterface device) {}

    public void onSessionClosed() {}

    public void onSessionConfigureFail(ErrorResult errorResult) {}

    public void onSessionConfigured() {}
}
