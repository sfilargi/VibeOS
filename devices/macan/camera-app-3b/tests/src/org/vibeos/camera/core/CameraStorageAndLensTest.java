// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CameraStorageAndLensTest {

    @Test
    public void sdkLensDiscoveryUsesReportedTypesFlashAndWideZoom() {
        List<CameraLens.DetectedLens> full = CameraLens.discoverFromSdk(
                Arrays.asList("rear_sat", "rear_main", "rear_wide", "front_main"),
                true,
                false,
                0.6f);
        assertEquals(
                Arrays.asList(
                        new CameraLens.DetectedLens(CameraLens.MAIN, true, 1.0f),
                        new CameraLens.DetectedLens(CameraLens.WIDE, true, 0.6f),
                        new CameraLens.DetectedLens(CameraLens.FRONT, false, 1.0f)),
                full);

        // Missing wide sensor and front flash reported truthfully (never pre-seeded).
        List<CameraLens.DetectedLens> noWide = CameraLens.discoverFromSdk(
                Arrays.asList("rear_main", "front_main"),
                true,
                true,
                1.0f);
        assertEquals(
                Arrays.asList(
                        new CameraLens.DetectedLens(CameraLens.MAIN, true, 1.0f),
                        new CameraLens.DetectedLens(CameraLens.FRONT, true, 1.0f)),
                noWide);

        // Empty or null SDK camera list returns empty (never fabricates macan defaults).
        assertTrue(CameraLens.discoverFromSdk(Collections.emptyList(), true, false, 0.6f).isEmpty());
        assertTrue(CameraLens.discoverFromSdk(null, true, false, 0.6f).isEmpty());
    }

    @Test
    public void availableLensesOmitsAbsentPhysicalHardware() {
        assertEquals(
                Arrays.asList(CameraLens.MAIN, CameraLens.FRONT),
                CameraLens.availableLenses(true, false, true));
        assertTrue(CameraLens.availableLenses(false, false, false).isEmpty());
    }

    @Test
    public void photoStorageFormattingAndFullThreshold() {
        long bytesFor4200 =
                CameraStorageEstimator.SAFETY_RESERVE_BYTES
                        + 4200L * CameraStorageEstimator.ESTIMATED_PHOTO_BYTES;
        CameraStorageEstimator.StorageEstimate est =
                CameraStorageEstimator.estimatePhoto(bytesFor4200);
        assertFalse(est.isFull);
        assertEquals(4200L, est.remainingUnits);
        assertEquals("4,200 photos left", est.counterText);

        long bytesForOne =
                CameraStorageEstimator.SAFETY_RESERVE_BYTES
                        + CameraStorageEstimator.ESTIMATED_PHOTO_BYTES;
        CameraStorageEstimator.StorageEstimate one =
                CameraStorageEstimator.estimatePhoto(bytesForOne);
        assertFalse(one.isFull);
        assertEquals("1 photo left", one.counterText);

        CameraStorageEstimator.StorageEstimate full =
                CameraStorageEstimator.estimatePhoto(CameraStorageEstimator.SAFETY_RESERVE_BYTES);
        assertTrue(full.isFull);
        assertEquals(0L, full.remainingUnits);
        assertEquals("No room left", full.counterText);

        CameraStorageEstimator.StorageEstimate zero = CameraStorageEstimator.estimatePhoto(0L);
        assertTrue(zero.isFull);
        assertEquals("No room left", zero.counterText);

        CameraStorageEstimator.StorageEstimate unknownPhoto =
                CameraStorageEstimator.estimatePhoto(CameraStorageEstimator.UNKNOWN_AVAILABLE_BYTES);
        assertFalse(unknownPhoto.isFull);
        assertEquals("", unknownPhoto.counterText);
        assertEquals(CameraStorageEstimator.UNKNOWN_AVAILABLE_BYTES, unknownPhoto.remainingUnits);

        CameraStorageEstimator.StorageEstimate unknownVideo =
                CameraStorageEstimator.estimateVideo(CameraStorageEstimator.UNKNOWN_AVAILABLE_BYTES);
        assertFalse(unknownVideo.isFull);
        assertEquals("", unknownVideo.counterText);
        assertEquals(CameraStorageEstimator.UNKNOWN_AVAILABLE_BYTES, unknownVideo.remainingUnits);
    }

    @Test
    public void videoStorageFormattingAndFullThreshold() {
        long bytesFor1h50m =
                CameraStorageEstimator.SAFETY_RESERVE_BYTES
                        + 110L * CameraStorageEstimator.ESTIMATED_VIDEO_BYTES_PER_MINUTE;
        CameraStorageEstimator.StorageEstimate est =
                CameraStorageEstimator.estimateVideo(bytesFor1h50m);
        assertFalse(est.isFull);
        assertEquals(110L, est.remainingUnits);
        assertEquals("1 h 50 min left", est.counterText);

        assertEquals("1 h 49 min left", CameraStorageEstimator.formatVideoMinutes(109L));
        assertEquals("2 h left", CameraStorageEstimator.formatVideoMinutes(120L));
        assertEquals("45 min left", CameraStorageEstimator.formatVideoMinutes(45L));
        assertEquals("1 min left", CameraStorageEstimator.formatVideoMinutes(1L));

        CameraStorageEstimator.StorageEstimate full =
                CameraStorageEstimator.estimateVideo(
                        CameraStorageEstimator.SAFETY_RESERVE_BYTES
                                + CameraStorageEstimator.ESTIMATED_VIDEO_BYTES_PER_MINUTE - 1L);
        assertTrue(full.isFull);
        assertEquals("No room left", full.counterText);
    }

    @Test
    public void recordingDurationFormatting() {
        assertEquals("00:00", CameraStorageEstimator.formatRecordingDuration(0L));
        assertEquals("00:42", CameraStorageEstimator.formatRecordingDuration(42L));
        assertEquals("05:09", CameraStorageEstimator.formatRecordingDuration(309L));
        assertEquals("1:02:03", CameraStorageEstimator.formatRecordingDuration(3723L));
        assertEquals("00:00", CameraStorageEstimator.formatRecordingDuration(-5L));
    }

    @Test
    public void lensChangeReopensOnlyWhenCrossingFacingOrZoomRange() {
        // SAT logical camera covering 0.6x..10x switches Wide <-> Main via setZoom without reopen.
        assertFalse(CameraLens.shouldReopenOnLensChange(
                CameraLens.MAIN, CameraLens.WIDE, 0.6f, 0.6f, 10.0f));
        assertFalse(CameraLens.shouldReopenOnLensChange(
                CameraLens.WIDE, CameraLens.MAIN, 1.0f, 0.6f, 10.0f));

        // Switching Main -> Wide (0.6x) reopens when minZoom is 1.0f (> 0.6f).
        assertTrue(CameraLens.shouldReopenOnLensChange(
                CameraLens.MAIN, CameraLens.WIDE, 0.6f, 1.0f, 10.0f));
        // Switching facing always reopens.
        assertTrue(CameraLens.shouldReopenOnLensChange(
                CameraLens.MAIN, CameraLens.FRONT, 1.0f, 0.6f, 10.0f));
    }

    @Test
    public void selfieLaunchIntentExtrasSelectFrontLens() {
        assertFalse(CameraLens.isFrontCameraRequested(false, false, -1));
        assertFalse(CameraLens.isFrontCameraRequested(false, false, CameraLens.CAMERA_FACING_BACK));
        assertTrue(CameraLens.isFrontCameraRequested(true, false, -1));
        assertTrue(CameraLens.isFrontCameraRequested(false, true, -1));
        assertTrue(CameraLens.isFrontCameraRequested(false, false, CameraLens.CAMERA_FACING_FRONT));
        assertTrue(CameraLens.isFrontCameraRequested(true, false, CameraLens.CAMERA_FACING_FRONT));

        List<CameraLens> all = Arrays.asList(CameraLens.MAIN, CameraLens.WIDE, CameraLens.FRONT);
        assertEquals(2, CameraLens.selectLensIndex(all, CameraLens.FRONT));
        assertEquals(0, CameraLens.selectLensIndex(all, CameraLens.MAIN));

        List<CameraLens> rearOnly = Arrays.asList(CameraLens.MAIN, CameraLens.WIDE);
        assertEquals(0, CameraLens.selectLensIndex(rearOnly, CameraLens.FRONT));
    }
}
