/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Pure-JVM British-English formatting, day grouping, and EXIF lens mapping for RamsPhotos.
 * Matches `mockup/apps/Photos.kt` and `DESIGN-RULES.md` word-for-word.
 */
object PhotosFormatting {

    private val UK = Locale.UK
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", UK)
    private val DELETED_GRID_DATE_FMT = DateTimeFormatter.ofPattern("d MMM", UK)
    private val DAY_THIS_YEAR_FMT = DateTimeFormatter.ofPattern("EEEE d MMMM", UK)
    private val DAY_OTHER_YEAR_FMT = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", UK)

    /** Day section heading in the main grid ("Today", "Yesterday", "Friday 11 December"). */
    fun formatDayHeading(
        takenAtMillis: Long,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val date = Instant.ofEpochMilli(takenAtMillis).atZone(zone).toLocalDate()
        return when {
            date == today -> "Today"
            date == today.minusDays(1) -> "Yesterday"
            else -> if (date.year == today.year) {
                date.format(DAY_THIS_YEAR_FMT)
            } else {
                date.format(DAY_OTHER_YEAR_FMT)
            }
        }
    }

    /** Day section heading in Deleted ("Deleted today", "Deleted Wednesday 9 December"). */
    fun formatDeletedDayHeading(
        deletedAtMillis: Long,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val date = Instant.ofEpochMilli(deletedAtMillis).atZone(zone).toLocalDate()
        return when {
            date == today -> "Deleted today"
            date == today.minusDays(1) -> "Deleted yesterday"
            else -> if (date.year == today.year) {
                "Deleted ${date.format(DAY_THIS_YEAR_FMT)}"
            } else {
                "Deleted ${date.format(DAY_OTHER_YEAR_FMT)}"
            }
        }
    }

    /** Caption time under a thumbnail in the main grid ("20:09"). */
    fun formatGridTime(
        takenAtMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = Instant.ofEpochMilli(takenAtMillis).atZone(zone).format(TIME_FMT)

    /** Caption date under a thumbnail in Deleted ("13 Dec"). */
    fun formatDeletedGridDate(
        takenAtMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = Instant.ofEpochMilli(takenAtMillis).atZone(zone).format(DELETED_GRID_DATE_FMT)

    /** Thing name on a photo/video page ("Yesterday at 18:12", "Today at 20:09"). */
    fun formatThingName(
        takenAtMillis: Long,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val day = formatDayHeading(takenAtMillis, today, zone)
        val time = formatGridTime(takenAtMillis, zone)
        return "$day at $time"
    }

    /** State line under Name on a photo or video page. */
    fun formatPhotoStateLine(item: MediaItem): String {
        val sizeText = formatSize(item.sizeBytes)
        return if (item.isVideo) {
            val dur = formatDuration(item.durationMillis)
            if (sizeText.isNotEmpty()) "Video  ·  $dur  ·  $sizeText" else "Video  ·  $dur"
        } else {
            val lens = item.lensLabel?.takeIf { it.isNotBlank() }
            when {
                lens != null && sizeText.isNotEmpty() -> "$lens  ·  $sizeText"
                lens != null -> lens
                else -> sizeText
            }
        }
    }

    /** State line on a deleted item's page ("Deleted today at 20:14. Kept here for 30 days."). */
    fun formatDeletedStateLine(
        deletedAtMillis: Long,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val day = formatDeletedDayHeading(deletedAtMillis, today, zone)
        val time = formatGridTime(deletedAtMillis, zone)
        return "$day at $time. Kept here for 30 days."
    }

    /** Footer count on the main grid ("248 photos, 6 videos", "1 photo", etc.). */
    fun formatFooterCount(photoCount: Int, videoCount: Int): String {
        val parts = mutableListOf<String>()
        if (photoCount > 0) parts += plural(photoCount, "photo", "photos")
        if (videoCount > 0) parts += plural(videoCount, "video", "videos")
        return parts.joinToString(", ")
    }

    /** Subtitle of the Deleted PageRow at the end of the grid. */
    fun formatDeletedRowSubtitle(deletedItems: List<MediaItem>): String {
        val count = deletedItems.size
        val noun = itemsNoun(deletedItems)
        return "$count $noun, kept for 30 days"
    }

    /** Summary line on the Share screen ("A copy of 1 photo, 3.1 MB. The photo stays here."). */
    fun formatShareSummary(items: List<MediaItem>): String {
        if (items.isEmpty()) return ""
        val count = items.size
        val noun = itemsNoun(items)
        val totalBytes = items.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val sizeText = formatSize(totalBytes)
        val stays = if (count == 1) "The $noun stays here." else "The $noun stay here."
        return if (sizeText.isNotEmpty()) {
            "A copy of $count $noun, $sizeText. $stays"
        } else {
            "A copy of $count $noun. $stays"
        }
    }

    /** Subtitle of "Erase deleted photos" row on the Deleted screen. */
    fun formatEraseRowSubtitle(count: Int): String =
        if (count == 1) "1, for good" else "All $count, for good"

    /** Warning body on the step-2 Erase confirmation screen. */
    fun formatEraseWarning(deletedItems: List<MediaItem>): String {
        val count = deletedItems.size
        val noun = itemsNoun(deletedItems)
        val verb = if (count == 1) "is" else "are"
        return "The $count $noun in Deleted $verb erased from this phone. It cannot be undone. " +
            "Copies you shared stay where you sent them."
    }

    /** Filled red button label on the step-2 Erase screen ("Erase 7 photos"). */
    fun formatEraseButtonLabel(deletedItems: List<MediaItem>): String {
        val count = deletedItems.size
        val noun = itemsNoun(deletedItems)
        return "Erase $count $noun"
    }

    /** Format file size cleanly ("3.1 MB", "48 MB", "420 KB"). */
    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = 1_000.0
        val mb = 1_000_000.0
        val gb = 1_000_000_000.0
        return when {
            bytes >= gb -> String.format(UK, "%.1f GB", bytes / gb)
            bytes >= 10 * mb -> "${(bytes / mb).roundToLong()} MB"
            bytes >= mb -> String.format(UK, "%.1f MB", bytes / mb)
            bytes >= kb -> "${(bytes / kb).roundToLong()} KB"
            else -> "$bytes B"
        }
    }

    /** Format video duration ("0:42", "1:05:12"). */
    fun formatDuration(durationMillis: Long): String {
        val totalSeconds = (durationMillis.coerceAtLeast(0L) + 500L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(UK, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(UK, "%d:%02d", minutes, seconds)
        }
    }

    /**
     * Maps EXIF lens/focal-length metadata to a plain-English RamsOS lens name
     * ("Main lens", "Wide lens", "Front lens"), or null when unknown.
     */
    fun inferLensLabel(
        focalLength35mm: Int? = null,
        focalLengthMm: Double? = null,
        lensModel: String? = null,
    ): String? {
        val modelLower = lensModel?.lowercase(UK).orEmpty()
        if (modelLower.contains("front") || modelLower.contains("selfie")) return "Front lens"
        if (modelLower.contains("ultra") || modelLower.contains("wide")) {
            if (!modelLower.contains("main") && !modelLower.contains("standard")) {
                return "Wide lens"
            }
        }
        if (modelLower.contains("main")) return "Main lens"

        if (focalLength35mm != null && focalLength35mm > 0) {
            return when {
                focalLength35mm <= 18 -> "Wide lens"
                focalLength35mm in 19..35 -> "Main lens"
                else -> "Main lens"
            }
        }
        if (focalLengthMm != null && focalLengthMm > 0.0) {
            return when {
                focalLengthMm < 3.0 -> "Wide lens"
                focalLengthMm in 3.0..8.5 -> "Main lens"
                else -> "Main lens"
            }
        }
        return null
    }

    /** Groups active items newest-first by local calendar day. */
    fun groupByDay(
        items: List<MediaItem>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<DayGroup> {
        val sorted = items.sortedWith(
            compareByDescending<MediaItem> { it.takenAtMillis }
                .thenByDescending { it.id },
        )
        val grouped = LinkedHashMap<LocalDate, MutableList<MediaItem>>()
        for (item in sorted) {
            val date = Instant.ofEpochMilli(item.takenAtMillis).atZone(zone).toLocalDate()
            grouped.getOrPut(date) { mutableListOf() }.add(item)
        }
        return grouped.entries.map { (_, dayItems) ->
            DayGroup(
                label = formatDayHeading(dayItems.first().takenAtMillis, today, zone),
                items = dayItems,
            )
        }
    }

    /** Groups deleted items newest-deleted-first by local deletion day. */
    fun groupDeletedByDay(
        items: List<MediaItem>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<DayGroup> {
        val sorted = items.sortedWith(
            compareByDescending<MediaItem> { it.deletedAtMillis ?: it.takenAtMillis }
                .thenByDescending { it.id },
        )
        val grouped = LinkedHashMap<LocalDate, MutableList<MediaItem>>()
        for (item in sorted) {
            val deletedAt = item.deletedAtMillis ?: item.takenAtMillis
            val date = Instant.ofEpochMilli(deletedAt).atZone(zone).toLocalDate()
            grouped.getOrPut(date) { mutableListOf() }.add(item)
        }
        return grouped.entries.map { (_, dayItems) ->
            val firstDeletedAt = dayItems.first().deletedAtMillis ?: dayItems.first().takenAtMillis
            DayGroup(
                label = formatDeletedDayHeading(firstDeletedAt, today, zone),
                items = dayItems,
            )
        }
    }

    /**
     * Returns display (width, height) after applying clockwise rotation in degrees
     * (swapping width and height for 90° and 270°).
     */
    fun orientedDimensions(width: Int, height: Int, orientationDegrees: Int): Pair<Int, Int> {
        val normalized = ((orientationDegrees % 360) + 360) % 360
        return if (normalized == 90 || normalized == 270) {
            height to width
        } else {
            width to height
        }
    }

    /**
     * Computes cache size in KiB for an ARGB_8888 bitmap, guaranteed >= 1 so
     * [android.util.LruCache] never throws on tiny images.
     */
    fun bitmapCacheSizeKiB(width: Int, height: Int): Int {
        if (width <= 0 || height <= 0) return 1
        return ((width.toLong() * height.toLong() * 4L) / 1024L)
            .coerceIn(1L, Int.MAX_VALUE.toLong())
            .toInt()
    }

    private fun itemsNoun(items: List<MediaItem>): String {
        val count = items.size
        val allPhotos = items.all { !it.isVideo }
        val allVideos = items.all { it.isVideo }
        return when {
            allPhotos -> if (count == 1) "photo" else "photos"
            allVideos -> if (count == 1) "video" else "videos"
            else -> if (count == 1) "item" else "items"
        }
    }

    private fun plural(count: Int, singular: String, plural: String): String =
        if (count == 1) "1 $singular" else "$count $plural"
}
