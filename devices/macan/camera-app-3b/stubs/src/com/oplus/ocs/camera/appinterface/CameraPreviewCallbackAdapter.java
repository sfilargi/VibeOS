// SPDX-License-Identifier: Apache-2.0
// Compile-time stub matching stock com.oplus.camera.unit.sdk.jar (NOT packaged in APK).
package com.oplus.ocs.camera.appinterface;

import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;

public abstract class CameraPreviewCallbackAdapter {
    public void onCaptureCompleted(CaptureRequest captureRequest, PreviewResult previewResult) {}

    public void onPreviewReceived(PreviewResult previewResult) {}

    public static final class PreviewResult {
        private PreviewResult() {
            throw new RuntimeException("stub");
        }

        public <T> T get(CaptureResult.Key<T> key) {
            throw new RuntimeException("stub");
        }

        public <T> T get(String key, Class<T> cls, T defaultValue) {
            throw new RuntimeException("stub");
        }

        public CaptureResult getCaptureResult() {
            throw new RuntimeException("stub");
        }

        public void close() {
            throw new RuntimeException("stub");
        }
    }
}
