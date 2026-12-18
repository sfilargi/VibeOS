// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.net.Uri;
import android.view.SurfaceView;

import org.vibeos.camera.core.CameraLens;
import org.vibeos.camera.core.CameraMode;

import java.util.List;

/**
 * Abstraction separating VibeOS Camera's UI from the stock
 * {@code com.oplus.camera.unit.sdk} / APS camera backend ({@link OplusCameraUnitEngine}).
 */
public interface CameraEngine {

    /** Optional manual exposure/focus settings for Pro mode. */
    final class ProSettings {
        public final boolean manualExposure;
        public final int iso;
        public final long exposureTimeNs;
        public final int evCompensation;
        public final boolean manualFocus;
        public final float focusDistance;

        public ProSettings(
                boolean manualExposure,
                int iso,
                long exposureTimeNs,
                int evCompensation,
                boolean manualFocus,
                float focusDistance) {
            this.manualExposure = manualExposure;
            this.iso = iso;
            this.exposureTimeNs = exposureTimeNs;
            this.evCompensation = evCompensation;
            this.manualFocus = manualFocus;
            this.focusDistance = focusDistance;
        }

        public static ProSettings auto() {
            return new ProSettings(false, 200, 10_000_000L, 0, false, 0.0f);
        }
    }

    /** Complete session open/reconfigure parameters. */
    final class SessionRequest {
        public final CameraMode mode;
        public final boolean frontFacing;
        public final boolean proUltraWide;
        public final float zoomRatio;
        public final String flashMode;
        public final String hdrMode;
        public final int portraitBlurIndex;
        public final int videoFps;
        public final boolean video4k;
        public final boolean superEisEnabled;
        public final float ambientLux;
        public final int displayRotationDegrees;
        public final int deviceOrientationDegrees;
        public final ProSettings proSettings;
        public final SurfaceView previewView;

        public SessionRequest(
                CameraMode mode,
                boolean frontFacing,
                boolean proUltraWide,
                float zoomRatio,
                String flashMode,
                String hdrMode,
                int portraitBlurIndex,
                int videoFps,
                boolean video4k,
                boolean superEisEnabled,
                float ambientLux,
                int displayRotationDegrees,
                int deviceOrientationDegrees,
                ProSettings proSettings,
                SurfaceView previewView) {
            this.mode = mode;
            this.frontFacing = frontFacing;
            this.proUltraWide = proUltraWide;
            this.zoomRatio = zoomRatio;
            this.flashMode = flashMode;
            this.hdrMode = hdrMode;
            this.portraitBlurIndex = portraitBlurIndex;
            this.videoFps = videoFps;
            this.video4k = video4k;
            this.superEisEnabled = superEisEnabled;
            this.ambientLux = ambientLux;
            this.displayRotationDegrees = displayRotationDegrees;
            this.deviceOrientationDegrees = deviceOrientationDegrees;
            this.proSettings = proSettings != null ? proSettings : ProSettings.auto();
            this.previewView = previewView;
        }
    }

    /** Engine-to-UI lifecycle and capture callbacks (may be called from a background thread). */
    interface Listener {
        void onLensesDetected(List<CameraLens.DetectedLens> lenses);

        void onPreviewStarted(int expectedOpMode, float minZoom, float maxZoom);

        void onHdrSceneDetected(boolean hdrActive);

        void onCaptureStarted();

        /**
         * Called when a still shutter tap is gated out because the session/APS is not yet ready
         * (matching stock {@code CaptureProcessor.O()} — silently clears capturing state without
         * showing an error banner).
         */
        default void onCaptureRejectedNotReady() {}

        /**
         * The foreground capture has all its frames and moved to the background (stock
         * {@code CaptureProcessor.moveCaptureToBackground}): the shutter may fire again while
         * its JPEG is still being processed.
         */
        void onCaptureMovedToBackground();

        /**
         * A JPEG is ready. {@code foreground} is false for a capture that had already moved to
         * the background, so it must not end a newer capture in progress.
         */
        void onPhotoCaptured(byte[] jpegBytes, int orientationDegrees, boolean foreground);

        void onCaptureError(int errorCode, String message);

        void onRecordingStarted();

        void onRecordingStopped(Uri savedVideoUri);

        void onSessionError(int errorCode, String message, boolean serviceRestarted);
    }

    void openSession(SessionRequest request);

    void setZoom(float zoomRatio, boolean fromPinch);

    void notifyZoomGesture(int uiEventOrdinal, float zoomRatio);

    void setFlashMode(String flashMode);

    void setHdrMode(String hdrMode);

    void setBokehIndex(int blurIndex);

    void setProSettings(ProSettings proSettings);

    void triggerAutoFocus(float normalizedX, float normalizedY);

    void takePicture(int deviceOrientationDegrees);

    void startRecording(int deviceOrientationDegrees, Uri explicitVideoUri);

    void stopRecording();

    void closeSession();

    void release();
}
