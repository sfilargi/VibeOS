// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

/**
 * Pure-Java state machine coordinating transparent fallback from {@code OplusCameraUnitEngine}
 * (T3 APS) to {@code PlainCamera2Engine} without dropping an in-flight photo shutter press or
 * video record request.
 */
public final class CaptureFallbackController {

    public enum PendingAction {
        NONE,
        PHOTO,
        VIDEO
    }

    public static final class RetryCommand {
        public static final RetryCommand NONE = new RetryCommand(PendingAction.NONE, 0, null);

        public final PendingAction action;
        public final int orientationDegrees;
        public final String explicitVideoUri;

        public RetryCommand(
                PendingAction action, int orientationDegrees, String explicitVideoUri) {
            this.action = action;
            this.orientationDegrees = orientationDegrees;
            this.explicitVideoUri = explicitVideoUri;
        }
    }

    private PendingAction mPendingAction = PendingAction.NONE;
    private int mPendingOrientationDegrees = 0;
    private String mPendingVideoUri = null;
    private boolean mFallbackActive = false;

    public void onPhotoRequested(int orientationDegrees) {
        mPendingAction = PendingAction.PHOTO;
        mPendingOrientationDegrees = orientationDegrees;
        mPendingVideoUri = null;
    }

    public void onVideoStartRequested(int orientationDegrees, String explicitVideoUri) {
        mPendingAction = PendingAction.VIDEO;
        mPendingOrientationDegrees = orientationDegrees;
        mPendingVideoUri = explicitVideoUri;
    }

    public void onPhotoCompleted() {
        if (mPendingAction == PendingAction.PHOTO) {
            clearPending();
        }
    }

    public void onVideoStarted() {
        if (mPendingAction == PendingAction.VIDEO) {
            clearPending();
        }
    }

    public void clearPending() {
        mPendingAction = PendingAction.NONE;
        mPendingOrientationDegrees = 0;
        mPendingVideoUri = null;
    }

    public boolean isFallbackActive() {
        return mFallbackActive;
    }

    public boolean hasPendingPhoto() {
        return mPendingAction == PendingAction.PHOTO;
    }

    public boolean hasPendingVideo() {
        return mPendingAction == PendingAction.VIDEO;
    }

    public PendingAction pendingAction() {
        return mPendingAction;
    }

    /**
     * Records a transition to plain Camera2 fallback while preserving any in-flight capture or
     * recording request so it executes automatically once the fallback session is ready.
     *
     * @return {@code true} if the caller should switch engines now, or {@code false} if fallback
     *     is already active (preventing fallback loops).
     */
    public boolean beginFallback() {
        if (mFallbackActive) {
            return false;
        }
        mFallbackActive = true;
        return true;
    }

    /**
     * Called when a camera engine reports {@code onPreviewStarted}. Only consumes and returns a
     * pending capture/recording command when running on the plain Camera2 fallback engine.
     */
    public RetryCommand onPreviewStarted(boolean usingOplusSdk) {
        if (usingOplusSdk || !mFallbackActive || mPendingAction == PendingAction.NONE) {
            return RetryCommand.NONE;
        }
        RetryCommand cmd = new RetryCommand(
                mPendingAction, mPendingOrientationDegrees, mPendingVideoUri);
        clearPending();
        return cmd;
    }
}
