/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraStorageEstimatorTest {

    @Test
    fun photoAndVideoEstimatesRespectSafetyReserve() {
        val unknown = CameraStorageEstimator.estimatePhoto(-1L)
        assertFalse(unknown.isFull)
        assertEquals("", unknown.counterText)

        val fullPhoto = CameraStorageEstimator.estimatePhoto(
            CameraStorageEstimator.SAFETY_RESERVE_BYTES + 100L,
        )
        assertTrue(fullPhoto.isFull)
        assertEquals(CameraStorageEstimator.NO_ROOM_LEFT, fullPhoto.counterText)

        val tenPhotos = CameraStorageEstimator.estimatePhoto(
            CameraStorageEstimator.SAFETY_RESERVE_BYTES +
                10L * CameraStorageEstimator.ESTIMATED_PHOTO_BYTES,
        )
        assertFalse(tenPhotos.isFull)
        assertEquals("10 photos left", tenPhotos.counterText)

        val videoEstimate = CameraStorageEstimator.estimateVideo(
            CameraStorageEstimator.SAFETY_RESERVE_BYTES +
                110L * CameraStorageEstimator.ESTIMATED_VIDEO_BYTES_PER_MINUTE,
        )
        assertFalse(videoEstimate.isFull)
        assertEquals("1 h 50 min left", videoEstimate.counterText)
    }

    @Test
    fun recordingDurationFormatsTabularMinutesAndHours() {
        assertEquals("00:00", CameraStorageEstimator.formatRecordingDuration(0L))
        assertEquals("00:12", CameraStorageEstimator.formatRecordingDuration(12L))
        assertEquals("05:09", CameraStorageEstimator.formatRecordingDuration(309L))
        assertEquals("1:02:03", CameraStorageEstimator.formatRecordingDuration(3723L))
    }
}
