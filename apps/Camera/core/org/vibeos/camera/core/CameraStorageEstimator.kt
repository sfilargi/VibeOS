/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.core

import java.text.NumberFormat
import java.util.Locale

/**
 * Pure-Kotlin storage headroom estimator and duration formatter for the VibeOS Camera UI.
 *
 * Formats remaining photo and video capacity ("4,200 photos left", "1 h 50 min left",
 * "No room left") and tabular recording durations (`MM:SS` / `H:MM:SS`).
 */
object CameraStorageEstimator {

    /** Safety reserve kept free so capturing never exhausts storage completely. */
    const val SAFETY_RESERVE_BYTES: Long = 50_000_000L

    /** Average 12 MP JPEG estimate (~3.5 MB). */
    const val ESTIMATED_PHOTO_BYTES: Long = 3_500_000L

    /** Average 1080p30 H.264/AAC video byte rate (~16 Mbps + 128 kbps audio). */
    const val ESTIMATED_VIDEO_BYTES_PER_SECOND: Long = 2_016_000L
    const val ESTIMATED_VIDEO_BYTES_PER_MINUTE: Long = ESTIMATED_VIDEO_BYTES_PER_SECOND * 60L

    /** Sentinel returned when available storage cannot be queried. */
    const val UNKNOWN_AVAILABLE_BYTES: Long = -1L

    const val NO_ROOM_LEFT: String = "No room left"

    data class StorageEstimate(
        val isFull: Boolean,
        val counterText: String,
        val remainingUnits: Long,
    )

    fun usableBytes(availableBytes: Long): Long =
        if (availableBytes <= SAFETY_RESERVE_BYTES) 0L else availableBytes - SAFETY_RESERVE_BYTES

    fun estimatePhoto(availableBytes: Long): StorageEstimate {
        if (availableBytes < 0L) {
            return StorageEstimate(false, "", UNKNOWN_AVAILABLE_BYTES)
        }
        val photos = usableBytes(availableBytes) / ESTIMATED_PHOTO_BYTES
        if (photos <= 0L) {
            return StorageEstimate(true, NO_ROOM_LEFT, 0L)
        }
        return StorageEstimate(false, formatPhotoCount(photos), photos)
    }

    fun estimateVideo(availableBytes: Long): StorageEstimate {
        if (availableBytes < 0L) {
            return StorageEstimate(false, "", UNKNOWN_AVAILABLE_BYTES)
        }
        val minutes = usableBytes(availableBytes) / ESTIMATED_VIDEO_BYTES_PER_MINUTE
        if (minutes <= 0L) {
            return StorageEstimate(true, NO_ROOM_LEFT, 0L)
        }
        return StorageEstimate(false, formatVideoMinutes(minutes), minutes)
    }

    fun formatPhotoCount(photos: Long): String {
        if (photos <= 0L) return NO_ROOM_LEFT
        if (photos == 1L) return "1 photo left"
        val fmt = NumberFormat.getIntegerInstance(Locale.UK).apply { isGroupingUsed = true }
        return "${fmt.format(photos)} photos left"
    }

    fun formatVideoMinutes(totalMinutes: Long): String {
        if (totalMinutes <= 0L) return NO_ROOM_LEFT
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return when {
            hours > 0L && mins > 0L -> "$hours h $mins min left"
            hours > 0L -> "$hours h left"
            else -> "$mins min left"
        }
    }

    fun formatRecordingDuration(elapsedSeconds: Long): String {
        val clamped = elapsedSeconds.coerceAtLeast(0L)
        val hours = clamped / 3600L
        val mins = (clamped % 3600L) / 60L
        val secs = clamped % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
