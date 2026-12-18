// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

/**
 * Pure-Java shutter gating state machine matching stock {@code OplusCamera.apk}'s
 * {@code CaptureProcessor.O()} ({@code CaptureProcessor.java:1971-2229}),
 * {@code CaptureProcessor.j()} ({@code CaptureProcessor.java:3624-3675}),
 * {@code fn/j.java:185, 197, 994, 1135}, {@code fn/g.java:92, 115-131}, {@code jb/e.java:364},
 * and {@code com.oplus.camera.unit.sdk.jar}'s {@code ProducerImpl.java:824-829, 1030-1063}.
 *
 * <p>Stock does not queue early shutter taps ({@code mbEnableCacheClickCapture} defaults to
 * {@code false} at {@code CaptureProcessor.java:1576}); it rejects the tap silently (logging the
 * gating reason) without invoking {@code CameraDevice.takePicture()} and without showing an
 * error banner.
 */
public final class ShutterGatingController {

    /** Mirrors stock {@code fn/j.java:185, 197} preview lifecycle state ({@code f24416n}). */
    public enum PreviewState {
        IDLE,
        OPENING,
        CONFIGURED,
        STARTED
    }

    /** Mirrors stock {@code fn/g.java:92, 115-131} ({@code com.oplus.result.aps_init_finish}). */
    public enum ApsAlgoInitState {
        /** Key not yet observed in preview result; does not block (matches stock). */
        UNKNOWN,
        /** APS explicitly reported {@code "false"} — algo init still running. */
        INITIALIZING,
        /** APS explicitly reported {@code "true"} — algo init complete. */
        READY
    }

    /** Stock gating block reason returned by {@link #checkReadyToCapture(boolean)}. */
    public enum BlockReason {
        NONE,
        PREVIEW_NOT_STARTED,
        FIRST_FRAME_NOT_DRAWN,
        APS_NOT_CONNECTED,
        CAPTURE_IN_PROGRESS,
        APS_ADD_FRAME_PENDING,
        APS_DECISION_PENDING,
        APS_CAPTURE_NOT_ALLOWED,
        APS_ALGO_INITIALIZING
    }

    /** Immutable result of {@link #checkReadyToCapture(boolean)}. */
    public static final class GateResult {
        public final boolean allowed;
        public final BlockReason reason;
        public final String detail;

        public GateResult(boolean allowed, BlockReason reason, String detail) {
            this.allowed = allowed;
            this.reason = reason;
            this.detail = detail;
        }

        public static GateResult allow() {
            return new GateResult(true, BlockReason.NONE, "ready");
        }

        public static GateResult block(BlockReason reason, String detail) {
            return new GateResult(false, reason, detail);
        }
    }

    private PreviewState mPreviewState = PreviewState.IDLE;
    private boolean mFirstPreviewFrameDrawn = false;
    private boolean mApsConnected = false;
    private boolean mHasApsPreviewDecision = false;
    private boolean mApsCaptureNotAllowed = false;
    private int mApsForbiddenReason = 0;
    private ApsAlgoInitState mApsAlgoInitState = ApsAlgoInitState.UNKNOWN;
    private boolean mApsFinishAddFrame = true;
    private boolean mCaptureInProgress = false;

    public ShutterGatingController() {}

    public ShutterGatingController(boolean apsInitiallyConnected) {
        mApsConnected = apsInitiallyConnected;
    }

    /** Called when {@code CameraUnit.initialize} fires its APS-connected callback ({@code o9/c.java:27}). */
    public synchronized void onApsConnected() {
        mApsConnected = true;
    }

    /** Called when a new camera session begins opening (resets per-session state, keeps APS connection). */
    public synchronized void onSessionOpening() {
        mPreviewState = PreviewState.OPENING;
        mFirstPreviewFrameDrawn = false;
        mHasApsPreviewDecision = false;
        mApsCaptureNotAllowed = false;
        mApsForbiddenReason = 0;
        mApsAlgoInitState = ApsAlgoInitState.UNKNOWN;
        mApsFinishAddFrame = true;
        mCaptureInProgress = false;
    }

    /** Called when {@code onSessionConfigured} fires. */
    public synchronized void onSessionConfigured() {
        if (mPreviewState == PreviewState.OPENING) {
            mPreviewState = PreviewState.CONFIGURED;
        }
    }

    /** Called when {@code startPreview()} has been submitted to the SDK. */
    public synchronized void onPreviewStarted() {
        mPreviewState = PreviewState.STARTED;
    }

    /**
     * Called on the first APS preview frame in {@code onPreviewReceived}, matching stock
     * {@code CameraDevice.onFirstPreviewFrameDrawn()} ({@code fn/j.java:1135}).
     */
    public synchronized void onFirstPreviewFrameDrawn() {
        mFirstPreviewFrameDrawn = true;
    }

    /**
     * Updates APS preview algorithm init state from {@code com.oplus.result.aps_init_finish}
     * ({@code fn/g.java:92, 115-131}, {@code CaptureProcessor.java:2194}).
     */
    public synchronized void onPreviewApsInitState(String rawValue) {
        if ("false".equalsIgnoreCase(rawValue)) {
            mApsAlgoInitState = ApsAlgoInitState.INITIALIZING;
        } else if ("true".equalsIgnoreCase(rawValue)) {
            mApsAlgoInitState = ApsAlgoInitState.READY;
        }
    }

    /**
     * Updates APS preview decision gating flags from {@code onCaptureCompleted}
     * ({@code CaptureProcessor.java:2171, 3652}, {@code jb/e.java:364}).
     */
    public synchronized void onApsPreviewDecision(
            boolean hasDecision, boolean captureNotAllowed, int forbiddenReason) {
        if (hasDecision) {
            mHasApsPreviewDecision = true;
        }
        mApsCaptureNotAllowed = captureNotAllowed;
        mApsForbiddenReason = forbiddenReason;
    }

    /**
     * Marks a capture as submitted to {@code CameraDevice.takePicture()}.
     * Mirrors {@code ProducerImpl.java:824-829} ({@code mbApsFinishAddFrame = false}).
     */
    public synchronized void onCaptureSubmitted() {
        mCaptureInProgress = true;
        mApsFinishAddFrame = false;
    }

    /**
     * Called when {@code CameraPictureCallbackAdapter.onFinishAddFrame} fires
     * ({@code CaptureProcessor.java:2184}).
     */
    public synchronized void onFinishAddFrame() {
        mApsFinishAddFrame = true;
    }

    /** Called when the captured JPEG is delivered via {@code onImageReceived}. */
    public synchronized void onCaptureImageReceived() {
        mCaptureInProgress = false;
        mApsFinishAddFrame = true;
    }

    /**
     * Called when {@code onCaptureFailed} or {@code onPictureCaptureSequenceAborted} fires
     * ({@code CaptureProcessor.java:325-336, 916-951}).
     */
    public synchronized void onCaptureFailed() {
        mCaptureInProgress = false;
        mApsFinishAddFrame = true;
    }

    /**
     * Called after {@code CameraDevice.abortCaptures()} on timeout/cancel
     * ({@code ProducerImpl.java:1030-1063}, {@code CaptureProcessor.java:3552-3568}).
     */
    public synchronized void onCaptureAborted() {
        mCaptureInProgress = false;
        mApsFinishAddFrame = true;
    }

    /** Called when the session closes, errors, or disconnects (keeps process-scoped APS connection). */
    public synchronized void onSessionClosed() {
        mPreviewState = PreviewState.IDLE;
        mFirstPreviewFrameDrawn = false;
        mHasApsPreviewDecision = false;
        mApsCaptureNotAllowed = false;
        mApsForbiddenReason = 0;
        mApsAlgoInitState = ApsAlgoInitState.UNKNOWN;
        mApsFinishAddFrame = true;
        mCaptureInProgress = false;
    }

    /**
     * Evaluates stock shutter gating conditions in order.
     *
     * @param requiresApsDecision {@code true} for APS photo/portrait/night/pro captures that
     *     depend on APS preview decision ({@code CaptureProcessor.java:2171}).
     */
    public synchronized GateResult checkReadyToCapture(boolean requiresApsDecision) {
        if (mPreviewState != PreviewState.STARTED) {
            return GateResult.block(
                    BlockReason.PREVIEW_NOT_STARTED,
                    "preview state=" + mPreviewState);
        }
        if (!mFirstPreviewFrameDrawn) {
            return GateResult.block(
                    BlockReason.FIRST_FRAME_NOT_DRAWN,
                    "first preview frame not drawn");
        }
        if (!mApsConnected) {
            return GateResult.block(
                    BlockReason.APS_NOT_CONNECTED,
                    "APS service not connected");
        }
        if (mCaptureInProgress) {
            return GateResult.block(
                    BlockReason.CAPTURE_IN_PROGRESS,
                    "capture already in progress");
        }
        if (!mApsFinishAddFrame) {
            return GateResult.block(
                    BlockReason.APS_ADD_FRAME_PENDING,
                    "APS addFrame not finished");
        }
        if (mApsAlgoInitState == ApsAlgoInitState.INITIALIZING) {
            return GateResult.block(
                    BlockReason.APS_ALGO_INITIALIZING,
                    "APS preview algo init not finished");
        }
        if (requiresApsDecision && !mHasApsPreviewDecision) {
            return GateResult.block(
                    BlockReason.APS_DECISION_PENDING,
                    "APS preview decision not received");
        }
        if (mApsCaptureNotAllowed) {
            return GateResult.block(
                    BlockReason.APS_CAPTURE_NOT_ALLOWED,
                    "APS capture not allowed (reason=" + mApsForbiddenReason + ")");
        }
        return GateResult.allow();
    }

    public synchronized PreviewState getPreviewState() {
        return mPreviewState;
    }

    public synchronized boolean isFirstPreviewFrameDrawn() {
        return mFirstPreviewFrameDrawn;
    }

    public synchronized boolean isApsConnected() {
        return mApsConnected;
    }

    public synchronized boolean isCaptureInProgress() {
        return mCaptureInProgress;
    }

    public synchronized boolean isApsFinishAddFrame() {
        return mApsFinishAddFrame;
    }
}
