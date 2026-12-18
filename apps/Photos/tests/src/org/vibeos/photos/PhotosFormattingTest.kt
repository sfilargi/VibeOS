/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class PhotosFormattingTest {

    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 13)

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun dayHeadingsAndThingNamesMatchBritishEnglish() {
        assertEquals("Today", PhotosFormatting.formatDayHeading(millis(2026, 12, 13, 20, 9), today, zone))
        assertEquals("Yesterday", PhotosFormatting.formatDayHeading(millis(2026, 12, 12, 18, 12), today, zone))
        assertEquals("Friday 11 December", PhotosFormatting.formatDayHeading(millis(2026, 12, 11, 8, 3), today, zone))
        assertEquals("Tuesday 11 November 2025", PhotosFormatting.formatDayHeading(millis(2025, 11, 11, 9, 0), today, zone))

        assertEquals("Today at 20:09", PhotosFormatting.formatThingName(millis(2026, 12, 13, 20, 9), today, zone))
        assertEquals("Yesterday at 18:12", PhotosFormatting.formatThingName(millis(2026, 12, 12, 18, 12), today, zone))
        assertEquals("Deleted today", PhotosFormatting.formatDeletedDayHeading(millis(2026, 12, 13, 20, 14), today, zone))
        assertEquals(
            "Deleted Wednesday 9 December",
            PhotosFormatting.formatDeletedDayHeading(millis(2026, 12, 9, 10, 0), today, zone),
        )
        assertEquals(
            "Deleted today at 20:14. Kept here for 30 days.",
            PhotosFormatting.formatDeletedStateLine(millis(2026, 12, 13, 20, 14), today, zone),
        )
    }

    @Test
    fun photoAndVideoStateLinesFormatLensDurationAndSize() {
        val photo = MediaItem(
            id = 1L,
            contentUri = "content://media/external/images/media/1",
            takenAtMillis = millis(2026, 12, 12, 18, 12),
            sizeBytes = 3_100_000L,
            lensLabel = "Main lens",
        )
        assertEquals("Main lens  ·  3.1 MB", PhotosFormatting.formatPhotoStateLine(photo))

        val video = MediaItem(
            id = 2L,
            contentUri = "content://media/external/video/media/2",
            isVideo = true,
            takenAtMillis = millis(2026, 12, 12, 17, 40),
            sizeBytes = 48_000_000L,
            durationMillis = 42_000L,
        )
        assertEquals("Video  ·  0:42  ·  48 MB", PhotosFormatting.formatPhotoStateLine(video))
        assertEquals("1:05:12", PhotosFormatting.formatDuration(3_912_000L))
    }

    @Test
    fun countsShareAndEraseCopyHandleSingularAndPlural() {
        assertEquals("248 photos, 6 videos", PhotosFormatting.formatFooterCount(248, 6))
        assertEquals("1 photo", PhotosFormatting.formatFooterCount(1, 0))
        assertEquals("1 video", PhotosFormatting.formatFooterCount(0, 1))
        assertEquals("", PhotosFormatting.formatFooterCount(0, 0))

        val onePhoto = listOf(
            MediaItem(id = 1L, contentUri = "c://1", takenAtMillis = 0L, sizeBytes = 3_100_000L),
        )
        assertEquals(
            "A copy of 1 photo, 3.1 MB. The photo stays here.",
            PhotosFormatting.formatShareSummary(onePhoto),
        )
        assertEquals(
            "1 photo, kept for 30 days",
            PhotosFormatting.formatDeletedRowSubtitle(onePhoto),
        )

        val sevenPhotos = (1L..7L).map {
            MediaItem(id = it, contentUri = "c://$it", takenAtMillis = 0L, sizeBytes = 1_000_000L)
        }
        assertEquals("7 photos, kept for 30 days", PhotosFormatting.formatDeletedRowSubtitle(sevenPhotos))
        assertEquals("All 7, for good", PhotosFormatting.formatEraseRowSubtitle(7))
        assertEquals(
            "The 7 photos in Deleted are erased from this phone. It cannot be undone. " +
                "Copies you shared stay where you sent them.",
            PhotosFormatting.formatEraseWarning(sevenPhotos),
        )
        assertEquals("Erase 7 photos", PhotosFormatting.formatEraseButtonLabel(sevenPhotos))
    }

    @Test
    fun groupByDayOrdersNewestFirst() {
        val older = MediaItem(id = 1L, contentUri = "c://1", takenAtMillis = millis(2026, 12, 12, 15, 0))
        val newer = MediaItem(id = 2L, contentUri = "c://2", takenAtMillis = millis(2026, 12, 13, 20, 9))
        val mid = MediaItem(id = 3L, contentUri = "c://3", takenAtMillis = millis(2026, 12, 13, 12, 2))

        val groups = PhotosFormatting.groupByDay(listOf(older, mid, newer), today, zone)
        assertEquals(listOf("Today", "Yesterday"), groups.map { it.label })
        assertEquals(listOf(2L, 3L), groups[0].items.map { it.id })
        assertEquals(listOf(1L), groups[1].items.map { it.id })
    }

    @Test
    fun inferLensLabelMapsFocalLengthsAndModelNames() {
        assertEquals("Wide lens", PhotosFormatting.inferLensLabel(focalLength35mm = 16))
        assertEquals("Main lens", PhotosFormatting.inferLensLabel(focalLength35mm = 24))
        assertEquals("Front lens", PhotosFormatting.inferLensLabel(lensModel = "Front camera"))
        assertNull(PhotosFormatting.inferLensLabel())
    }

    @Test
    fun orientedDimensionsSwapForPortraitRotations() {
        assertEquals(4000 to 3000, PhotosFormatting.orientedDimensions(4000, 3000, 0))
        assertEquals(3000 to 4000, PhotosFormatting.orientedDimensions(4000, 3000, 90))
        assertEquals(4000 to 3000, PhotosFormatting.orientedDimensions(4000, 3000, 180))
        assertEquals(3000 to 4000, PhotosFormatting.orientedDimensions(4000, 3000, 270))
        assertEquals(3000 to 4000, PhotosFormatting.orientedDimensions(4000, 3000, -90))
    }

    @Test
    fun bitmapCacheSizeIsAlwaysAtLeastOneKiB() {
        assertEquals(1, PhotosFormatting.bitmapCacheSizeKiB(1, 1))
        assertEquals(1, PhotosFormatting.bitmapCacheSizeKiB(10, 10))
        assertEquals(1, PhotosFormatting.bitmapCacheSizeKiB(0, 0))
        assertEquals(4, PhotosFormatting.bitmapCacheSizeKiB(32, 32))
    }

    @Test
    fun v5AlbumVideoAndSearchHelpersFormatCorrectly() {
        assertEquals("Monday, December 14", PhotosFormatting.formatV5DayHeading(millis(2026, 12, 14, 10, 0), LocalDate.of(2026, 12, 17), zone))
        assertEquals("1 item", PhotosFormatting.formatAlbumCount(1))
        assertEquals("1,204 items", PhotosFormatting.formatAlbumCount(1204))
        assertEquals("1080p", PhotosFormatting.formatVideoQuality(1920, 1080))
        assertEquals("4K", PhotosFormatting.formatVideoQuality(3840, 2160))
        assertEquals("Original", PhotosFormatting.formatVideoQuality(0, 0))
        assertEquals("2:25", PhotosFormatting.formatMediaTime(145))

        val favPhoto = MediaItem(
            id = 1L,
            contentUri = "c://1",
            displayName = "IMG_0001.jpg",
            takenAtMillis = millis(2026, 12, 13, 20, 9),
            bucketId = "b_cam",
            bucketName = "Camera",
            isFavorite = true,
        )
        val screenshot = MediaItem(
            id = 2L,
            contentUri = "c://2",
            displayName = "Screenshot_1.png",
            takenAtMillis = millis(2026, 12, 13, 18, 0),
            bucketId = "b_ss",
            bucketName = "Screenshots",
        )
        val video = MediaItem(
            id = 3L,
            contentUri = "c://3",
            displayName = "Studio walkthrough.mp4",
            isVideo = true,
            takenAtMillis = millis(2026, 12, 10, 12, 0),
            durationMillis = 362_000L,
            bucketId = "b_cam",
            bucketName = "Camera",
        )
        val albums = PhotosFormatting.buildAlbums(listOf(favPhoto, screenshot, video))
        assertEquals(listOf("Favorites", "Camera", "Screenshots", "Videos"), albums.map { it.name })
        assertEquals("Studio walkthrough", PhotosFormatting.formatVideoTitle(video))
        assertEquals("Dec 10 · 6:02", PhotosFormatting.formatVideoLibraryInfo(video, today, zone))
        assertEquals(listOf(3L), PhotosFormatting.filterItems(listOf(favPhoto, screenshot, video), "walkthrough", today, zone).map { it.id })
    }
}
