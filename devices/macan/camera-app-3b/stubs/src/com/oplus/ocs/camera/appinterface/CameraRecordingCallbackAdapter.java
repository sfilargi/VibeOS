// SPDX-License-Identifier: Apache-2.0
// Compile-time stub matching stock com.oplus.camera.unit.sdk.jar (NOT packaged in APK).
package com.oplus.ocs.camera.appinterface;

public abstract class CameraRecordingCallbackAdapter {
    public void onRecordingResult(RecordingResult recordingResult) {}

    public static final class RecordingResult {
        private RecordingResult() {
            throw new RuntimeException("stub");
        }

        public int getRecordingState() {
            throw new RuntimeException("stub");
        }
    }
}
