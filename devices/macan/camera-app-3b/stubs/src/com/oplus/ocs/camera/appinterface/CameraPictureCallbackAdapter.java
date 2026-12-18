// SPDX-License-Identifier: Apache-2.0
// Compile-time stub matching stock com.oplus.camera.unit.sdk.jar (NOT packaged in APK).
package com.oplus.ocs.camera.appinterface;

import android.hardware.camera2.CaptureRequest;
import android.view.Surface;
import com.oplus.ocs.camera.common.util.CameraImage;

public abstract class CameraPictureCallbackAdapter {
    public void onCaptureFailed(CaptureRequest captureRequest, PictureResult pictureResult) {}

    public void onCaptureFailed(
            CaptureRequest captureRequest, PictureResult pictureResult, int requestId) {
        onCaptureFailed(captureRequest, pictureResult);
    }

    public void onCaptureFirstFrameArrived(
            CaptureRequest captureRequest, PictureResult pictureResult) {}

    public void onCaptureStarted(CaptureRequest captureRequest, long timestamp) {}

    public void onCaptureStarted(CaptureRequest captureRequest, long timestamp, int frameNum) {}

    public void onCaptureStarted(
            CaptureRequest captureRequest, long timestamp, int frameIndex, int frameNum) {}

    public void onCaptureStarted(CaptureRequest captureRequest, long timestamp, long frameNumber) {}

    public void onFinishAddFrame(PictureResult pictureResult) {}

    public void onImageReceived(CameraImage cameraImage) {}

    public void onPictureCaptureBufferLost(
            CaptureRequest captureRequest, Surface surface, long frameNumber) {}

    public void onPictureCaptureSequenceAborted(int sequenceId) {}

    public static final class PictureResult {
        private PictureResult() {
            throw new RuntimeException("stub");
        }
    }
}
