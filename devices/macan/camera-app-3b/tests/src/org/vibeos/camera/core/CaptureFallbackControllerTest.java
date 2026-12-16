// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CaptureFallbackControllerTest {

    @Test
    public void photoFallbackRetriesOnceWhenPlainCamera2PreviewStarts() {
        CaptureFallbackController ctrl = new CaptureFallbackController();
        ctrl.onPhotoRequested(90);
        assertTrue(ctrl.hasPendingPhoto());
        assertFalse(ctrl.hasPendingVideo());

        assertTrue(ctrl.beginFallback());
        assertTrue(ctrl.isFallbackActive());
        assertFalse("second beginFallback must be rejected", ctrl.beginFallback());

        // An SDK preview callback must not consume a fallback retry.
        assertEquals(
                CaptureFallbackController.PendingAction.NONE,
                ctrl.onPreviewStarted(true).action);
        assertTrue(ctrl.hasPendingPhoto());

        // Plain Camera2 preview ready consumes the pending photo capture exactly once.
        CaptureFallbackController.RetryCommand cmd = ctrl.onPreviewStarted(false);
        assertEquals(CaptureFallbackController.PendingAction.PHOTO, cmd.action);
        assertEquals(90, cmd.orientationDegrees);
        assertNull(cmd.explicitVideoUri);
        assertFalse(ctrl.hasPendingPhoto());

        // Subsequent preview restarts must not re-fire the old shutter press.
        assertEquals(
                CaptureFallbackController.PendingAction.NONE,
                ctrl.onPreviewStarted(false).action);
    }

    @Test
    public void videoFallbackRetriesWithOrientationAndExplicitUri() {
        CaptureFallbackController ctrl = new CaptureFallbackController();
        ctrl.onVideoStartRequested(270, "content://example/video/1");
        assertTrue(ctrl.hasPendingVideo());

        assertTrue(ctrl.beginFallback());
        CaptureFallbackController.RetryCommand cmd = ctrl.onPreviewStarted(false);
        assertEquals(CaptureFallbackController.PendingAction.VIDEO, cmd.action);
        assertEquals(270, cmd.orientationDegrees);
        assertEquals("content://example/video/1", cmd.explicitVideoUri);
        assertFalse(ctrl.hasPendingVideo());
    }

    @Test
    public void completedApsActionDoesNotRetryOnLaterFallback() {
        CaptureFallbackController ctrl = new CaptureFallbackController();
        ctrl.onPhotoRequested(0);
        ctrl.onPhotoCompleted();
        assertFalse(ctrl.hasPendingPhoto());

        ctrl.onVideoStartRequested(180, null);
        ctrl.onVideoStarted();
        assertFalse(ctrl.hasPendingVideo());

        assertTrue(ctrl.beginFallback());
        assertEquals(
                CaptureFallbackController.PendingAction.NONE,
                ctrl.onPreviewStarted(false).action);
    }

    @Test
    public void clearPendingAbortsRetryAfterPauseOrError() {
        CaptureFallbackController ctrl = new CaptureFallbackController();
        ctrl.onPhotoRequested(90);
        assertTrue(ctrl.beginFallback());
        ctrl.clearPending();
        assertEquals(
                CaptureFallbackController.PendingAction.NONE,
                ctrl.onPreviewStarted(false).action);
    }
}
