// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.vibeos.camera.core.ShutterGatingController.BlockReason;
import org.vibeos.camera.core.ShutterGatingController.GateResult;
import org.vibeos.camera.core.ShutterGatingController.PreviewState;

public class ShutterGatingControllerTest {

    @Test
    public void gatesEveryStockPreconditionInOrderBeforeAllowingCapture() {
        ShutterGatingController gate = new ShutterGatingController();

        // 1. Idle -> preview not started.
        GateResult r = gate.checkReadyToCapture(true);
        assertFalse(r.allowed);
        assertEquals(BlockReason.PREVIEW_NOT_STARTED, r.reason);

        // Opening and configured still block on preview not started.
        gate.onSessionOpening();
        assertEquals(PreviewState.OPENING, gate.getPreviewState());
        assertEquals(BlockReason.PREVIEW_NOT_STARTED, gate.checkReadyToCapture(true).reason);

        gate.onSessionConfigured();
        assertEquals(PreviewState.CONFIGURED, gate.getPreviewState());
        assertEquals(BlockReason.PREVIEW_NOT_STARTED, gate.checkReadyToCapture(true).reason);

        // 2. Preview started, but first APS preview frame not yet drawn.
        gate.onPreviewStarted();
        assertEquals(PreviewState.STARTED, gate.getPreviewState());
        assertEquals(BlockReason.FIRST_FRAME_NOT_DRAWN, gate.checkReadyToCapture(true).reason);

        // 3. First preview frame drawn, but APS service callback not yet fired.
        gate.onFirstPreviewFrameDrawn();
        assertTrue(gate.isFirstPreviewFrameDrawn());
        assertEquals(BlockReason.APS_NOT_CONNECTED, gate.checkReadyToCapture(true).reason);

        // 4. APS connected, but APS preview decision not yet received.
        gate.onApsConnected();
        assertTrue(gate.isApsConnected());
        assertEquals(BlockReason.APS_DECISION_PENDING, gate.checkReadyToCapture(true).reason);

        // Non-APS-decision check passes once APS is connected and first frame drawn.
        assertTrue(gate.checkReadyToCapture(false).allowed);

        // 5. APS reports algo init still running ("false") -> blocks even after decision arrives.
        gate.onPreviewApsInitState("false");
        gate.onApsPreviewDecision(true, false, 0);
        assertEquals(BlockReason.APS_ALGO_INITIALIZING, gate.checkReadyToCapture(true).reason);

        // 6. APS algo init finishes ("true"), but decision flags capture not allowed.
        gate.onPreviewApsInitState("true");
        gate.onApsPreviewDecision(true, true, 7);
        GateResult forbidden = gate.checkReadyToCapture(true);
        assertFalse(forbidden.allowed);
        assertEquals(BlockReason.APS_CAPTURE_NOT_ALLOWED, forbidden.reason);
        assertTrue(forbidden.detail.contains("reason=7"));

        // 7. APS decision clears captureNotAllowed -> capture is now allowed.
        gate.onApsPreviewDecision(true, false, 0);
        GateResult ok = gate.checkReadyToCapture(true);
        assertTrue(ok.allowed);
        assertEquals(BlockReason.NONE, ok.reason);
    }

    @Test
    public void tracksInFlightCaptureFinishAddFrameFailureAndAbortRecovery() {
        ShutterGatingController gate = new ShutterGatingController(true);
        gate.onSessionOpening();
        gate.onSessionConfigured();
        gate.onPreviewStarted();
        gate.onFirstPreviewFrameDrawn();
        gate.onApsPreviewDecision(true, false, 0);
        assertTrue(gate.checkReadyToCapture(true).allowed);

        // Submitting capture blocks concurrent shutter taps until settled.
        gate.onCaptureSubmitted(1L);
        assertTrue(gate.isCaptureInProgress());
        assertFalse(gate.isApsFinishAddFrame());
        assertEquals(BlockReason.CAPTURE_IN_PROGRESS, gate.checkReadyToCapture(true).reason);

        // Without cam-cmd bit 3, onFinishAddFrame keeps the capture in the foreground.
        assertFalse(gate.onFinishAddFrame(1L, false));
        assertTrue(gate.isApsFinishAddFrame());
        assertEquals(BlockReason.CAPTURE_IN_PROGRESS, gate.checkReadyToCapture(true).reason);

        // Image received clears in-flight capture and allows the next shot.
        assertTrue(gate.onCaptureImageReceived(1L));
        assertFalse(gate.isCaptureInProgress());
        assertTrue(gate.checkReadyToCapture(true).allowed);

        // Capture failure resets both captureInProgress and apsFinishAddFrame.
        gate.onCaptureSubmitted(2L);
        gate.onCaptureFailed(2L);
        assertFalse(gate.isCaptureInProgress());
        assertTrue(gate.isApsFinishAddFrame());
        assertTrue(gate.checkReadyToCapture(true).allowed);

        // Capture abort (timeout -> abortCaptures()) resets both flags cleanly.
        gate.onCaptureSubmitted(3L);
        gate.onCaptureAborted();
        assertFalse(gate.isCaptureInProgress());
        assertTrue(gate.isApsFinishAddFrame());
        assertTrue(gate.checkReadyToCapture(true).allowed);
    }

    @Test
    public void finishAddFrameMovesCaptureToBackgroundLikeStock() {
        ShutterGatingController gate = new ShutterGatingController(true);
        gate.onSessionOpening();
        gate.onSessionConfigured();
        gate.onPreviewStarted();
        gate.onFirstPreviewFrameDrawn();
        gate.onApsPreviewDecision(true, false, 0);

        // Frames still being added to APS: stock "still adding frames to APS".
        gate.onCaptureSubmitted(1L);
        assertEquals(BlockReason.CAPTURE_IN_PROGRESS, gate.checkReadyToCapture(true).reason);

        // CamCmdUtil.a(3): moveCaptureToBackground frees the shutter before the JPEG exists.
        assertTrue(gate.onFinishAddFrame(1L, true));
        assertFalse(gate.isCaptureInProgress());
        assertTrue(gate.checkReadyToCapture(true).allowed);

        // A second capture starts while the first is still processing.
        gate.onCaptureSubmitted(2L);
        assertEquals(BlockReason.CAPTURE_IN_PROGRESS, gate.checkReadyToCapture(true).reason);

        // The first capture's JPEG or failure must not touch the second capture.
        assertFalse(gate.onCaptureImageReceived(1L));
        gate.onCaptureFailed(1L);
        assertTrue(gate.isCaptureInProgress());
        assertFalse(gate.isApsFinishAddFrame());
        assertFalse(gate.onFinishAddFrame(1L, true));
        assertEquals(BlockReason.CAPTURE_IN_PROGRESS, gate.checkReadyToCapture(true).reason);

        assertTrue(gate.onFinishAddFrame(2L, true));
        assertTrue(gate.checkReadyToCapture(true).allowed);
    }

    @Test
    public void sessionResetClearsPerSessionFlagsWhilePreservingProcessApsConnection() {
        ShutterGatingController gate = new ShutterGatingController();
        gate.onApsConnected();
        gate.onSessionOpening();
        gate.onSessionConfigured();
        gate.onPreviewStarted();
        gate.onFirstPreviewFrameDrawn();
        gate.onApsPreviewDecision(true, false, 0);
        gate.onCaptureSubmitted(1L);

        // Closing session resets preview/decision/capture state but keeps APS connected.
        gate.onSessionClosed();
        assertTrue(gate.isApsConnected());
        assertEquals(PreviewState.IDLE, gate.getPreviewState());
        assertFalse(gate.isFirstPreviewFrameDrawn());
        assertFalse(gate.isCaptureInProgress());
        assertTrue(gate.isApsFinishAddFrame());
        assertEquals(BlockReason.PREVIEW_NOT_STARTED, gate.checkReadyToCapture(true).reason);

        // Reopening does not require a second APS connected callback.
        gate.onSessionOpening();
        gate.onSessionConfigured();
        gate.onPreviewStarted();
        gate.onFirstPreviewFrameDrawn();
        assertEquals(BlockReason.APS_DECISION_PENDING, gate.checkReadyToCapture(true).reason);
        gate.onApsPreviewDecision(true, false, 0);
        assertTrue(gate.checkReadyToCapture(true).allowed);
    }
}
