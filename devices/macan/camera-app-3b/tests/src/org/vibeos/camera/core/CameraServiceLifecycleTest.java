// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CameraServiceLifecycleTest {

    @Test
    public void formatsShortErrorsWithErrorCode() {
        assertEquals("Capture failed (code -4)",
                CameraServiceLifecycle.formatError("Capture failed",
                        CameraServiceLifecycle.ERROR_CAPTURE_FAILED));
        assertEquals("Session configure failed (code 5)",
                CameraServiceLifecycle.formatError("Session configure failed", 5));
        assertEquals("Could not save photo",
                CameraServiceLifecycle.formatError("Could not save photo",
                        CameraServiceLifecycle.ERROR_NONE));
        assertEquals("Camera error (code 3)",
                CameraServiceLifecycle.formatError("   ", 3));
    }

    @Test
    public void providerDeathShowsServiceRestartedAndReopensWhenActiveCameraReturns() {
        CameraServiceLifecycle lc = new CameraServiceLifecycle();
        lc.setActiveCameraFacing(false); // rear -> camera "0"
        assertEquals("0", lc.getActiveCameraId());

        // Provider aborts -> SDK reports ERROR_CAMERA_DEVICE (4).
        String msg = lc.onSessionError(
                CameraServiceLifecycle.CAMERA_ERROR_DEVICE, "Camera error", true);
        assertEquals(CameraServiceLifecycle.MSG_SERVICE_RESTARTED, msg);
        assertTrue(lc.isWaitingForService());

        // Unrelated camera IDs returning must not trigger reopen yet.
        assertFalse(lc.onCameraAvailable("1", true, true));
        assertFalse(lc.onCameraAvailable("2", true, true));
        assertFalse(lc.onCameraAvailable("3", true, true));
        assertTrue(lc.isWaitingForService());

        // Active camera "0" returns while resumed & surface ready -> reopen via SDK.
        assertTrue(lc.onCameraAvailable("0", true, true));
        assertFalse(lc.isWaitingForService());

        // Once preview starts on the reopened SDK session, banner clears.
        lc.onPreviewStarted();
        assertNull(lc.getStatusError());
    }

    @Test
    public void deferredReopenWaitsUntilActivityResumedAndSurfaceReady() {
        CameraServiceLifecycle lc = new CameraServiceLifecycle();
        lc.setActiveCameraFacing(true); // front -> camera "1"

        lc.onSessionError(CameraServiceLifecycle.CAMERA_ERROR_SERVICE, "Camera error", true);
        assertTrue(lc.isWaitingForService());

        // Camera "1" returns while activity is paused -> record availability, do not reopen yet.
        assertFalse(lc.onCameraAvailable("1", false, false));
        assertTrue(lc.isWaitingForService());

        // Surface ready alone while paused -> still wait.
        assertFalse(lc.consumePendingReopenIfAvailable(false, true));
        assertTrue(lc.isWaitingForService());

        // Both resumed and surface ready -> reopen via SDK now.
        assertTrue(lc.consumePendingReopenIfAvailable(true, true));
        assertFalse(lc.isWaitingForService());
    }

    @Test
    public void ordinaryCaptureErrorIsVisibleAndNeverHidden() {
        CameraServiceLifecycle lc = new CameraServiceLifecycle();
        String msg = lc.onCaptureError(
                CameraServiceLifecycle.ERROR_CAPTURE_TIMEOUT, "Capture timed out");
        assertEquals("Capture timed out (code -2)", msg);
        assertEquals("Capture timed out (code -2)", lc.getStatusError());
        assertFalse(lc.isWaitingForService());

        // Non-restart session error keeps its exact error code.
        String cfgErr = lc.onSessionError(2, "Session configure failed", false);
        assertEquals("Session configure failed (code 2)", cfgErr);
        assertFalse(lc.isWaitingForService());
    }

    @Test
    public void cameraUnavailableDoesNotCrashOrClearRestartState() {
        CameraServiceLifecycle lc = new CameraServiceLifecycle();
        lc.setActiveCameraFacing(false);
        lc.onCameraUnavailable("0");
        lc.onSessionError(CameraServiceLifecycle.CAMERA_ERROR_DEVICE, "Camera error", true);
        assertEquals(CameraServiceLifecycle.MSG_SERVICE_RESTARTED, lc.getStatusError());
        // Secondary capture error while waiting for service does not overwrite restart status.
        assertEquals(
                CameraServiceLifecycle.MSG_SERVICE_RESTARTED,
                lc.onCaptureError(CameraServiceLifecycle.ERROR_CAPTURE_FAILED, "Capture failed"));
    }
}
