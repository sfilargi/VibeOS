// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import java.util.HashSet;
import java.util.Set;

/**
 * Pure-Java lifecycle and error state machine for VibeOS Camera.
 *
 * <p>Surfaces real SDK/capture/recording errors visibly (short message + error code) with zero
 * silent retries and zero fallback paths, and coordinates clean recovery when the camera HAL
 * provider restarts ({@code CameraManager.AvailabilityCallback}).
 */
public final class CameraServiceLifecycle {

    /** Synthetic error codes used when the SDK does not provide a numeric Camera2 error code. */
    public static final int ERROR_NONE = 0;
    public static final int ERROR_SDK_UNAVAILABLE = -1;
    public static final int ERROR_CAPTURE_TIMEOUT = -2;
    public static final int ERROR_EMPTY_IMAGE = -3;
    public static final int ERROR_CAPTURE_FAILED = -4;
    public static final int ERROR_RECORDING_FAILED = -5;
    public static final int ERROR_APS_FRAMEWORK = -6;
    public static final int ERROR_NOT_READY = -7;

    /** Standard Camera2 CameraDevice.StateCallback error codes indicating provider/HAL restart. */
    public static final int CAMERA_ERROR_DEVICE = 4;
    public static final int CAMERA_ERROR_SERVICE = 5;

    /** User-visible status text shown while waiting for the camera provider to come back. */
    public static final String MSG_SERVICE_RESTARTED = "Camera service restarted";

    private final Set<String> mAvailableCameras = new HashSet<>();
    private boolean mWaitingForService = false;
    private String mActiveCameraId = "0";
    private String mStatusError = null;

    /** Returns the macan CameraManager camera ID corresponding to the selected facing. */
    public static String cameraIdForFacing(boolean frontFacing) {
        return frontFacing ? "1" : "0";
    }

    /** Returns true when a Camera2/SDK error code indicates HAL/provider death or disconnect. */
    public static boolean isServiceRestartErrorCode(int errorCode) {
        return errorCode == CAMERA_ERROR_DEVICE || errorCode == CAMERA_ERROR_SERVICE;
    }

    /** Formats a short, honest user-visible error message with its error code when present. */
    public static String formatError(String shortMessage, int errorCode) {
        String base = (shortMessage != null && !shortMessage.trim().isEmpty())
                ? shortMessage.trim()
                : "Camera error";
        if (errorCode == ERROR_NONE) {
            return base;
        }
        return base + " (code " + errorCode + ")";
    }

    public void setActiveCameraFacing(boolean frontFacing) {
        mActiveCameraId = cameraIdForFacing(frontFacing);
    }

    public String getActiveCameraId() {
        return mActiveCameraId;
    }

    public boolean isWaitingForService() {
        return mWaitingForService;
    }

    public String getStatusError() {
        return mStatusError;
    }

    public void clearStatusError() {
        if (!mWaitingForService) {
            mStatusError = null;
        }
    }

    /** Called when preview frames start arriving on a healthy CameraUnit SDK session. */
    public void onPreviewStarted() {
        mWaitingForService = false;
        mStatusError = null;
    }

    /** Records an ordinary capture or recording error without hiding it or switching paths. */
    public String onCaptureError(int errorCode, String shortMessage) {
        if (mWaitingForService) {
            return mStatusError;
        }
        mStatusError = formatError(shortMessage, errorCode);
        return mStatusError;
    }

    /**
     * Records a session/device error reported by the CameraUnit SDK.
     *
     * <p>When {@code serviceRestarted} is true (or {@code errorCode} is {@code 4} / {@code 5}),
     * transitions into provider-restart recovery showing {@link #MSG_SERVICE_RESTARTED} until
     * the active camera becomes available again via {@link #onCameraAvailable(String, boolean, boolean)}.
     */
    public String onSessionError(int errorCode, String shortMessage, boolean serviceRestarted) {
        if (serviceRestarted || isServiceRestartErrorCode(errorCode)) {
            mWaitingForService = true;
            mAvailableCameras.remove(mActiveCameraId);
            mStatusError = MSG_SERVICE_RESTARTED;
            return mStatusError;
        }
        mStatusError = formatError(shortMessage, errorCode);
        return mStatusError;
    }

    /** Records {@code CameraManager.AvailabilityCallback.onCameraUnavailable(cameraId)}. */
    public void onCameraUnavailable(String cameraId) {
        if (cameraId != null) {
            mAvailableCameras.remove(cameraId);
        }
    }

    /**
     * Records {@code CameraManager.AvailabilityCallback.onCameraAvailable(cameraId)}.
     *
     * @return {@code true} when the camera provider had restarted and the caller should now
     *     reopen the active session through the CameraUnit SDK.
     */
    public boolean onCameraAvailable(
            String cameraId, boolean activityResumed, boolean surfaceReady) {
        if (cameraId != null) {
            mAvailableCameras.add(cameraId);
        }
        if (!mWaitingForService) {
            return false;
        }
        if (!mActiveCameraId.equals(cameraId)) {
            return false;
        }
        if (!activityResumed || !surfaceReady) {
            return false;
        }
        mWaitingForService = false;
        return true;
    }

    /**
     * Called on Activity resume or surface ready to check whether a previously restarted
     * camera service has already returned and can now be reopened via the SDK.
     */
    public boolean consumePendingReopenIfAvailable(boolean activityResumed, boolean surfaceReady) {
        if (!mWaitingForService || !activityResumed || !surfaceReady) {
            return false;
        }
        if (mAvailableCameras.contains(mActiveCameraId)) {
            mWaitingForService = false;
            return true;
        }
        return false;
    }

    /** Resets transient waiting state when the Activity is destroyed. */
    public void reset() {
        mWaitingForService = false;
        mStatusError = null;
        mAvailableCameras.clear();
    }
}
