// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.net.Uri;
import android.view.SurfaceView;

import org.vibeos.camera.core.CameraMode;

/**
 * Abstraction separating VibeOS Camera's UI from its camera backend so the app runs on
 * stock {@code com.oplus.camera.unit.sdk} ({@link OplusCameraUnitEngine}) for T3 APS image
 * quality and transparently degrades to {@link PlainCamera2Engine} if the SDK fails.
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
        public final boolean ultraHdrEnabled;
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
                boolean ultraHdrEnabled,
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
            this.ultraHdrEnabled = ultraHdrEnabled;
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
        void onPreviewStarted(boolean usingOplusSdk, int expectedOpMode, float minZoom, float maxZoom);

        void onHdrSceneDetected(boolean hdrActive);

        void onCaptureStarted();

        void onPhotoCaptured(byte[] jpegBytes, int orientationDegrees);

        void onCaptureError(String message);

        void onRecordingStarted();

        void onRecordingStopped(Uri savedVideoUri);

        void onSdkFallbackNeeded(String reason);

        void onFatalError(String message);
    }

    boolean isUsingOplusSdk();

    /**
     * True when the open session is bound to a dedicated non-SAT ultra-wide physical camera ID
     * rather than a unified SAT logical camera covering both Wide and Main zoom ratios.
     */
    default boolean isSeparateUltraWideSession() {
        return false;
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
