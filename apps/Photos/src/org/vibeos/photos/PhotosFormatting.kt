/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Pure-JVM formatting, day grouping, album derivation, video metadata formatting, and EXIF lens
 * mapping for VibePhotos.
 */
object PhotosFormatting {

    private val UK = Locale.UK
    private val US = Locale.US
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", UK)
    private val TIME_12H_FMT = DateTimeFormatter.ofPattern("h:mm a", US)
    private val DELETED_GRID_DATE_FMT = DateTimeFormatter.ofPattern("d MMM", UK)
    private val DAY_THIS_YEAR_FMT = DateTimeFormatter.ofPattern("EEEE d MMMM", UK)
    private val DAY_OTHER_YEAR_FMT = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", UK)
    private val V5_DAY_THIS_YEAR_FMT = DateTimeFormatter.ofPattern("EEEE, MMMM d", US)
    private val V5_DAY_OTHER_YEAR_FMT = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", US)
    private val V5_SHORT_DATE_FMT = DateTimeFormatter.ofPattern("MMM d", US)

    /** Day section heading in the main grid ("Today", "Yesterday", "Friday 11 December"). */
    fun formatDayHeading(
        takenAtMillis: Long,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val date = Instant.ofEpochMilli(takenAtMillis).atZone(zone).toLocalDate()
        return when {
            date.isEqual(today) -> "Today"
            date.isEqual(today.minusDays(1)) -> "Yesterday"
            else -> if (date.year == today.year) {
                date.format(DAY_THIS_YEAR_FMT)
            } else {
                date.format(DAY_OTHER_YEAR_FMT)
            }
        }
    }

    /** VibeOS v5 day section heading ("Today", "Yesterday", "Monday, December 14"). */
    fun formatV5DayHeading(
        takenAtMillis: Long,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val date = Instant.ofEpochMilli(takenAtMillis).atZone(zone).toLocalDate()
        return when {
            date.isEqual(today) -> "Today"
            date.isEqual(today.minusDays(1)) -> "Yesterday"
            else -> if (date.year == today.year) {
                date.format(V5_DAY_THIS_YEAR_FMT)
            } else {
                date.format(V5_DAY_OTHER_YEAR_FMT)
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
            date.isEqual(today) -> "Deleted today"
            date.isEqual(today.minusDays(1)) -> "Deleted yesterday"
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

    /**
     * Single-line v5 caption beneath the photo on `PhotoView`
     * (e.g. "Thursday, December 17 · 1:02 PM · Main lens" or "Today · 20:09 · 3.1 MB").
     */
    fun formatPhotoViewCaption(
        item: MediaItem,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val zdt = Instant.ofEpochMilli(item.takenAtMillis).atZone(zone)
        val datePart = if (zdt.toLocalDate().year == today.year) {
            zdt.toLocalDate().format(V5_DAY_THIS_YEAR_FMT)
        } else {
            zdt.toLocalDate().format(V5_DAY_OTHER_YEAR_FMT)
        }
        val timePart = zdt.format(TIME_12H_FMT)
        val detail = item.lensLabel?.takeIf { it.isNotBlank() }
            ?: item.bucketName.takeIf { it.isNotBlank() }
            ?: formatSize(item.sizeBytes).takeIf { it.isNotEmpty() }
        return if (detail != null) {
            "$datePart · $timePart · $detail"
        } else {
            "$datePart · $timePart"
        }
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

    /** Album item count ("1 item", "48 items", "1,204 items"). */
    fun formatAlbumCount(count: Int): String {
        val formatted = NumberFormat.getIntegerInstance(US).format(count.coerceAtLeast(0))
        return if (count == 1) "$formatted item" else "$formatted items"
    }

    /** Subtitle of the Deleted PageRow at the end of the grid. */
    fun formatDeletedRowSubtitle(deletedItems: List<MediaItem>): String {
        val count = deletedItems.size
        val noun = itemsNoun(deletedItems)
        return "$count $noun, kept for 30 days"
    }

    /** Subtitle for the Trash utility row on `PhotosAlbums`. */
    fun formatTrashUtilitySubtitle(deletedItems: List<MediaItem>): String =
        if (deletedItems.isEmpty()) {
            "Items are deleted after 30 days"
        } else {
            "${formatAlbumCount(deletedItems.size)} · Deleted after 30 days"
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

    /** Filled button label on the step-2 Erase screen ("Erase 7 photos"). */
    fun formatEraseButtonLabel(deletedItems: List<MediaItem>): String {
        val count = deletedItems.size
        val noun = itemsNoun(deletedItems)
        return "Erase $count $noun"
    }

    /** Clean title for a video in `VideoLibrary` (strips file extension). */
    fun formatVideoTitle(item: MediaItem): String {
        val raw = item.displayName.trim()
        if (raw.isEmpty()) return "Video"
        val dot = raw.lastIndexOf('.')
        val stripped = if (dot > 0) raw.substring(0, dot) else raw
        return stripped.ifBlank { "Video" }
    }

    /** VideoLibrary clip info line ("Today · 2:14", "Dec 13 · 0:48"). */
    fun formatVideoLibraryInfo(
        item: MediaItem,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val date = Instant.ofEpochMilli(item.takenAtMillis).atZone(zone).toLocalDate()
        val dateLabel = if (date.isEqual(today)) {
            "Today"
        } else {
            date.format(V5_SHORT_DATE_FMT)
        }
        val dur = formatDuration(item.durationMillis)
        return "$dateLabel · $dur"
    }

    /** Video resolution label for `VideoPlayer` Quality row ("4K", "1080p", "720p", "Original"). */
    fun formatVideoQuality(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return "Original"
        val shortEdge = min(width, height)
        return when {
            shortEdge >= 2160 -> "4K"
            shortEdge >= 1440 -> "1440p"
            shortEdge >= 1080 -> "1080p"
            shortEdge >= 720 -> "720p"
            shortEdge >= 480 -> "480p"
            else -> "${shortEdge}p"
        }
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

    /** Format whole seconds as `m:ss` (matching `VideoPlayer.dc.html`). */
    fun formatMediaTime(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val m = safe / 60
        val s = safe % 60
        return "$m:" + s.toString().padStart(2, '0')
    }

    /**
     * Maps EXIF lens/focal-length metadata to a plain-English lens name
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

    /** Groups active items newest-first by local calendar day (legacy UK day label). */
    fun groupByDay(
        items: List<MediaItem>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<DayGroup> = groupByDayWithFormatter(items, today, zone, ::formatDayHeading)

    /** Groups active items newest-first by local calendar day with VibeOS v5 headings. */
    fun groupByDayV5(
        items: List<MediaItem>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<DayGroup> = groupByDayWithFormatter(items, today, zone, ::formatV5DayHeading)

    private fun groupByDayWithFormatter(
        items: List<MediaItem>,
        today: LocalDate,
        zone: ZoneId,
        formatter: (Long, LocalDate, ZoneId) -> String,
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
                label = formatter(dayItems.first().takenAtMillis, today, zone),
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
     * Derives real albums from MediaStore items:
     * Favorites (when any exist), MediaStore folder buckets (Camera and Screenshots first),
     * and Videos (when any exist). Zero fabricated albums.
     */
    fun buildAlbums(items: List<MediaItem>): List<AlbumSummary> {
        if (items.isEmpty()) return emptyList()
        val sorted = items.sortedWith(
            compareByDescending<MediaItem> { it.takenAtMillis }
                .thenByDescending { it.id },
        )
        val albums = mutableListOf<AlbumSummary>()

        val favorites = sorted.filter { it.isFavorite }
        if (favorites.isNotEmpty()) {
            albums += AlbumSummary(
                id = ALBUM_ID_FAVORITES,
                name = "Favorites",
                itemCount = favorites.size,
                coverItem = favorites.first(),
                kind = AlbumKind.Favorites,
            )
        }

        val bucketGroups = LinkedHashMap<String, MutableList<MediaItem>>()
        for (item in sorted) {
            val key = item.bucketId.ifBlank { item.bucketName.ifBlank { "camera" } }
            bucketGroups.getOrPut(key) { mutableListOf() }.add(item)
        }
        val bucketAlbums = bucketGroups.entries.map { (key, group) ->
            val name = group.first().bucketName.ifBlank { "Camera" }
            AlbumSummary(
                id = key,
                name = name,
                itemCount = group.size,
                coverItem = group.first(),
                kind = AlbumKind.Bucket,
            )
        }.sortedWith(
            compareBy<AlbumSummary>(
                { bucketPriority(it.name) },
                { -it.itemCount },
                { it.name.lowercase(US) },
            ),
        )
        albums += bucketAlbums

        val videos = sorted.filter { it.isVideo }
        if (videos.isNotEmpty()) {
            albums += AlbumSummary(
                id = ALBUM_ID_VIDEOS,
                name = "Videos",
                itemCount = videos.size,
                coverItem = videos.first(),
                kind = AlbumKind.Videos,
            )
        }
        return albums
    }

    /** Filters items belonging to a given album. */
    fun itemsForAlbum(items: List<MediaItem>, albumId: String, kind: AlbumKind): List<MediaItem> =
        when (kind) {
            AlbumKind.Favorites -> items.filter { it.isFavorite }
            AlbumKind.Videos -> items.filter { it.isVideo }
            AlbumKind.Bucket -> items.filter {
                val key = it.bucketId.ifBlank { it.bucketName.ifBlank { "camera" } }
                key == albumId
            }
        }

    /** Filters active items by free-text search over filename, album, date, lens, or media kind. */
    fun filterItems(
        items: List<MediaItem>,
        query: String,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<MediaItem> {
        val q = query.trim().lowercase(US)
        if (q.isEmpty()) return items
        return items.filter { item ->
            item.displayName.lowercase(US).contains(q) ||
                item.bucketName.lowercase(US).contains(q) ||
                (item.lensLabel?.lowercase(US)?.contains(q) == true) ||
                formatV5DayHeading(item.takenAtMillis, today, zone).lowercase(US).contains(q) ||
                (item.isVideo && "video".contains(q)) ||
                (!item.isVideo && "photo".contains(q))
        }
    }

    private fun bucketPriority(name: String): Int = when (name.lowercase(US)) {
        "camera" -> 0
        "screenshots" -> 1
        else -> 2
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

    const val ALBUM_ID_FAVORITES = "__favorites__"
    const val ALBUM_ID_VIDEOS = "__videos__"
}
