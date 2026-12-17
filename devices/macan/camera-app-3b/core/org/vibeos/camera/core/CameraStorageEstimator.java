// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Pure-Java storage headroom estimator and duration formatter for the RamsOS Camera counter.
 *
 * <p>Formats remaining photo and video capacity in British English matching the Camera
 * storybook ("4,200 photos left", "1 h 50 min left", "No room left").
 */
public final class CameraStorageEstimator {

    /** Safety reserve kept free so capturing never exhausts /data completely. */
    public static final long SAFETY_RESERVE_BYTES = 50_000_000L;

    /** Average 12 MP JPEG size on macan (4096x3072, ~3.5 MB). */
    public static final long ESTIMATED_PHOTO_BYTES = 3_500_000L;

    /**
     * Average 1080p30 H.264/AAC video byte rate matching OplusCameraUnitEngine
     * (16 Mbps video + 128 kbps audio = 2,016,000 B/s).
     */
    public static final long ESTIMATED_VIDEO_BYTES_PER_SECOND = 2_016_000L;
    public static final long ESTIMATED_VIDEO_BYTES_PER_MINUTE =
            ESTIMATED_VIDEO_BYTES_PER_SECOND * 60L;

    /** Sentinel returned when available storage cannot be queried (UI hides the counter). */
    public static final long UNKNOWN_AVAILABLE_BYTES = -1L;

    public static final String NO_ROOM_LEFT = "No room left";

    /** Result of estimating remaining storage capacity for the active capture mode. */
    public static final class StorageEstimate {
        public final boolean isFull;
        public final String counterText;
        public final long remainingUnits;

        public StorageEstimate(boolean isFull, String counterText, long remainingUnits) {
            this.isFull = isFull;
            this.counterText = counterText;
            this.remainingUnits = remainingUnits;
        }
    }

    private CameraStorageEstimator() {}

    /** Computes usable bytes above {@link #SAFETY_RESERVE_BYTES}. */
    public static long usableBytes(long availableBytes) {
        if (availableBytes <= SAFETY_RESERVE_BYTES) {
            return 0L;
        }
        return availableBytes - SAFETY_RESERVE_BYTES;
    }

    /** Estimates remaining still photos for {@code availableBytes}. */
    public static StorageEstimate estimatePhoto(long availableBytes) {
        if (availableBytes < 0L) {
            return new StorageEstimate(false, "", UNKNOWN_AVAILABLE_BYTES);
        }
        long usable = usableBytes(availableBytes);
        long photos = usable / ESTIMATED_PHOTO_BYTES;
        if (photos <= 0L) {
            return new StorageEstimate(true, NO_ROOM_LEFT, 0L);
        }
        return new StorageEstimate(false, formatPhotoCount(photos), photos);
    }

    /** Estimates remaining video minutes for {@code availableBytes}. */
    public static StorageEstimate estimateVideo(long availableBytes) {
        if (availableBytes < 0L) {
            return new StorageEstimate(false, "", UNKNOWN_AVAILABLE_BYTES);
        }
        long usable = usableBytes(availableBytes);
        long minutes = usable / ESTIMATED_VIDEO_BYTES_PER_MINUTE;
        if (minutes <= 0L) {
            return new StorageEstimate(true, NO_ROOM_LEFT, 0L);
        }
        return new StorageEstimate(false, formatVideoMinutes(minutes), minutes);
    }

    /** Formats a positive photo count ("1 photo left", "4,200 photos left"). */
    public static String formatPhotoCount(long photos) {
        if (photos <= 0L) {
            return NO_ROOM_LEFT;
        }
        if (photos == 1L) {
            return "1 photo left";
        }
        NumberFormat fmt = NumberFormat.getIntegerInstance(Locale.UK);
        fmt.setGroupingUsed(true);
        return fmt.format(photos) + " photos left";
    }

    /** Formats positive video minutes ("1 h 50 min left", "2 h left", "45 min left"). */
    public static String formatVideoMinutes(long totalMinutes) {
        if (totalMinutes <= 0L) {
            return NO_ROOM_LEFT;
        }
        long hours = totalMinutes / 60L;
        long mins = totalMinutes % 60L;
        if (hours > 0L && mins > 0L) {
            return hours + " h " + mins + " min left";
        }
        if (hours > 0L) {
            return hours + " h left";
        }
        return mins + " min left";
    }

    /** Formats elapsed recording seconds as MM:SS (or H:MM:SS at >= 1 hour). */
    public static String formatRecordingDuration(long elapsedSeconds) {
        long clamped = Math.max(0L, elapsedSeconds);
        long hours = clamped / 3600L;
        long mins = (clamped % 3600L) / 60L;
        long secs = clamped % 60L;
        if (hours > 0L) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs);
        }
        return String.format(Locale.US, "%02d:%02d", mins, secs);
    }
}
