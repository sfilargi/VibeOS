// SPDX-License-Identifier: Apache-2.0
// Compile-time stub matching stock com.oplus.camera.unit.sdk.jar (NOT packaged in APK).
package com.oplus.ocs.camera.appinterface;

import android.hardware.camera2.CaptureRequest;
import android.os.Handler;
import android.view.Surface;
import com.oplus.ocs.camera.common.parameter.SdkCameraDeviceConfig;
import java.util.Map;

public interface CameraDeviceInterface {
    void abortCaptures();

    void close(boolean sync);

    void close(boolean sync, boolean delay);

    void closeSession();

    void configure(SdkCameraDeviceConfig config);

    CameraDeviceInfoInterface getCameraDeviceInfo(String modeName, String cameraType);

    void onFirstPreviewFrameDrawn();

    <T> void setParameter(CaptureRequest.Key<T> key, T value);

    void setParameter(String key, Object value);

    void startPreview(
            Map<String, Surface> surfaces,
            CameraPreviewCallbackAdapter callback,
            Handler handler);

    void startRecording(CameraRecordingCallbackAdapter callback, Handler handler);

    void stopPreview();

    void stopRecording();

    void takePicture(CameraPictureCallbackAdapter callback, Handler handler);
}
