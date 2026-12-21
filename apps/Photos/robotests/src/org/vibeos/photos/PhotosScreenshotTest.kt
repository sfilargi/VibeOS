/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/**
 * Robolectric Native Graphics (`1272 x 2800 px` @ `480 dpi` / DPR 3) VibeOS v5 screenshot tests
 * capturing all 5 Photos & Video mockups (`PhotosGrid`, `PhotosAlbums`, `PhotoView`,
 * `VideoLibrary`, `VideoPlayer`) through production `RamsPhotosLib` composables for offline
 * pixelmatch scoring, plus render checks for all 7 native non-mockup v5 screens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class PhotosScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 17)

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    /** Renders a mockup tone encoded in `contentUri = "tone://<alpha>"`. */
    private val toneMediaSlot: MediaSlot = { media, _, mod ->
        val alpha = media.contentUri.removePrefix("tone://").toFloatOrNull() ?: 0.2f
        Box(mod.background(VibeTheme.colors.content.copy(alpha = alpha)))
    }

    private fun toneItem(
        id: Long,
        tone: Float,
        name: String = "Photo $id",
        isVideo: Boolean = false,
        takenAtMillis: Long = millis(2026, 12, 17, 13, 2),
        durationMillis: Long = 0L,
        width: Int = 3000,
        height: Int = 4000,
        deletedAtMillis: Long? = null,
    ): MediaItem = MediaItem(
        id = id,
        contentUri = "tone://$tone",
        displayName = name,
        mimeType = if (isVideo) "video/mp4" else "image/jpeg",
        isVideo = isVideo,
        takenAtMillis = takenAtMillis,
        sizeBytes = 3_100_000L,
        durationMillis = durationMillis,
        width = width,
        height = height,
        lensLabel = if (isVideo) null else "Main lens",
        isTrashed = deletedAtMillis != null,
        deletedAtMillis = deletedAtMillis,
    )

    // Matches PhotosGrid.dc.html tones & counts exactly.
    private val photosGridTones = listOf(0.11f, 0.14f, 0.17f, 0.20f, 0.23f, 0.26f, 0.29f, 0.32f, 0.08f)
    private val photosGridGroups: List<DayGroup> = run {
        var next = 1
        listOf("Today" to 5, "Yesterday" to 7, "Monday, December 14" to 9, "December 12" to 4)
            .map { (title, count) ->
                val items = (next until next + count).map { n ->
                    toneItem(
                        id = n.toLong(),
                        tone = photosGridTones[(n - 1) % photosGridTones.size],
                        name = "Photo $n",
                    )
                }
                next += count
                DayGroup(title, items)
            }
    }

    // Matches PhotosAlbums.dc.html exactly.
    private val mockupAlbums: List<AlbumSummary> = listOf(
        AlbumSummary("fav", "Favorites", 48, toneItem(101, 0.20f), AlbumKind.Favorites),
        AlbumSummary("cam", "Camera", 1204, toneItem(102, 0.14f), AlbumKind.Bucket),
        AlbumSummary("ss", "Screenshots", 86, toneItem(103, 0.08f), AlbumKind.Bucket),
        AlbumSummary("fam", "Family", 312, toneItem(104, 0.26f), AlbumKind.Bucket),
        AlbumSummary("trips", "Trips", 540, toneItem(105, 0.18f), AlbumKind.Bucket),
        AlbumSummary("vid", "Videos", 64, toneItem(106, 0.10f), AlbumKind.Videos),
    )

    // Matches PhotoView.dc.html exactly.
    private val mockupPhotoViewItem = toneItem(
        id = 201L,
        tone = 0.22f,
        name = "Photo: Corner café, Thursday",
        width = 3000,
        height = 4000,
    )

    // Matches VideoLibrary.dc.html exactly.
    private val mockupContinueWatching = ContinueWatchingEntry(
        media = toneItem(300L, 0.30f, name = "Studio walkthrough", isVideo = true, durationMillis = 362_000L, width = 1920, height = 1080),
        title = "Studio walkthrough",
        progress = 0.4f,
    )
    private val mockupVideos: List<VideoLibraryItem> = listOf(
        VideoLibraryItem(toneItem(301L, 0.26f, name = "Hike, Ridge trail", isVideo = true), "Hike, Ridge trail", "Today · 2:14"),
        VideoLibraryItem(toneItem(302L, 0.16f, name = "Dinner at Mom\u2019s", isVideo = true), "Dinner at Mom\u2019s", "Dec 13 · 0:48"),
        VideoLibraryItem(toneItem(303L, 0.30f, name = "Studio walkthrough", isVideo = true), "Studio walkthrough", "Dec 10 · 6:02"),
        VideoLibraryItem(toneItem(304L, 0.12f, name = "Nina\u2019s birthday", isVideo = true), "Nina\u2019s birthday", "Dec 14 · 1:30"),
        VideoLibraryItem(toneItem(305L, 0.22f, name = "Harbor at six", isVideo = true), "Harbor at six", "Dec 2 · 0:35"),
        VideoLibraryItem(toneItem(306L, 0.10f, name = "First snow", isVideo = true), "First snow", "Nov 28 · 0:57"),
    )

    // Matches VideoPlayer.dc.html exactly.
    private val mockupVideoPlayerItem = toneItem(
        id = 401L,
        tone = 0.30f,
        name = "Studio walkthrough",
        isVideo = true,
        durationMillis = 362_000L,
        width = 1920,
        height = 1080,
    )

    private val v5MockupScreens: List<Pair<String, @Composable () -> Unit>> = listOf(
        "PhotosGrid" to {
            VibeTheme {
                PhotosGridScreen(
                    dayGroups = photosGridGroups,
                    showVideoBadge = false,
                    mediaSlot = toneMediaSlot,
                )
            }
        },
        "PhotosAlbums" to {
            VibeTheme {
                PhotosAlbumsScreen(
                    albums = mockupAlbums,
                    trashSubtitle = "Items are deleted after 60 days",
                    mediaSlot = toneMediaSlot,
                )
            }
        },
        "PhotoView" to {
            VibeTheme {
                PhotoViewScreen(
                    item = mockupPhotoViewItem,
                    caption = "Thursday, December 17 · 1:02 PM · Corner café",
                    aspectRatioOverride = 3f / 4f,
                    showPlaceholderIcon = true,
                    mediaSlot = toneMediaSlot,
                )
            }
        },
        "VideoLibrary" to {
            VibeTheme {
                VideoLibraryScreen(
                    videos = mockupVideos,
                    continueWatching = mockupContinueWatching,
                    mediaSlot = toneMediaSlot,
                )
            }
        },
        "VideoPlayer" to {
            VibeTheme {
                VideoPlayerScreen(
                    item = mockupVideoPlayerItem,
                    initialPositionSeconds = 145,
                    durationSecondsOverride = 362,
                    showPlaceholderIcon = true,
                    useRealVideoView = false,
                    mediaSlot = toneMediaSlot,
                )
            }
        },
    )

    @Test
    fun captureV5MockupScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val targets = if (filter != null) {
            v5MockupScreens.filter { it.first in filter }
        } else {
            v5MockupScreens
        }
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        var captured = 0
        for ((name, content) in targets) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(name = name, outputDir = outDir, content = content)
            assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            bmp.recycle()
            captured++
        }
        assertEquals(targets.size, captured)
    }

    @Test
    fun nativeNonMockupScreensRenderAtReferenceResolution() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val sampleItems = photosGridGroups.first().items
        val deletedItems = listOf(
            toneItem(501L, 0.18f, deletedAtMillis = millis(2026, 12, 17, 14, 0)),
            toneItem(502L, 0.24f, deletedAtMillis = millis(2026, 12, 17, 13, 0)),
        )
        val deletedGroups = PhotosFormatting.groupDeletedByDay(deletedItems, today, zone)

        val nativeScreens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "PhotosSearch" to {
                VibeTheme {
                    PhotosSearchScreen(
                        query = "Photo",
                        onQueryChange = {},
                        results = sampleItems,
                        mediaSlot = toneMediaSlot,
                    )
                }
            },
            "PhotosAlbumDetail" to {
                VibeTheme {
                    PhotosAlbumDetailScreen(
                        albumName = "Camera",
                        dayGroups = listOf(photosGridGroups.first()),
                        mediaSlot = toneMediaSlot,
                    )
                }
            },
            "PhotosSelect" to {
                VibeTheme {
                    PhotosSelectScreen(
                        dayGroups = listOf(photosGridGroups.first()),
                        selectedIds = setOf(1L, 3L),
                        zone = zone,
                        mediaSlot = toneMediaSlot,
                    )
                }
            },
            "PhotosShare" to {
                VibeTheme {
                    PhotosShareScreen(items = listOf(sampleItems.first()), backLabel = "Photos")
                }
            },
            "PhotosDeleted" to {
                VibeTheme {
                    PhotosDeletedScreen(
                        deletedGroups = deletedGroups,
                        totalDeletedCount = deletedItems.size,
                        zone = zone,
                        mediaSlot = toneMediaSlot,
                    )
                }
            },
            "PhotosDeletedDetail" to {
                VibeTheme {
                    PhotosDeletedDetailScreen(
                        item = deletedItems.first(),
                        today = today,
                        zone = zone,
                        mediaSlot = toneMediaSlot,
                    )
                }
            },
            "PhotosErase" to {
                VibeTheme {
                    PhotosEraseScreen(deletedItems = deletedItems)
                }
            },
        )

        for ((name, content) in nativeScreens) {
            val bmp = screenshotRule.captureScreen(name = name, content = content)
            assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }

    @Test
    fun photosSearchBarStaysPinnedAndUndimmedOnScroll() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val manyPhotos = (1..24).map { i ->
            toneItem(1000L + i, 0.25f)
        }
        screenshotRule.composeRule.mainClock.autoAdvance = false

        val bmpTop = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                PhotosSearchScreen(
                    query = "",
                    onQueryChange = {},
                    results = manyPhotos,
                    mediaSlot = toneMediaSlot,
                    scrollState = ScrollState(initial = 0),
                )
            }
        }
        val fieldBefore = screenshotRule.composeRule
            .onNodeWithContentDescription("Search photos, albums, dates")
            .fetchSemanticsNode().boundsInRoot
        val sectionBefore = screenshotRule.composeRule
            .onNodeWithText("Recent (24)")
            .fetchSemanticsNode().boundsInRoot
        try {
            // Outer 48 dp pill sits at headerHeight = 104 dp = 312 px .. 456 px (at 3x DPR).
            val topSum = brightestRgbSum(bmpTop, 636, 312, 320)
            val botSum = brightestRgbSum(bmpTop, 636, 448, 456)
            assertTrue("Photos search pill top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("Photos search pill top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            bmpTop.recycle()
        }

        val bmpScrolled = screenshotRule.captureScreen(name = "PhotosSearchScrolled") {
            VibeTheme {
                PhotosSearchScreen(
                    query = "",
                    onQueryChange = {},
                    results = manyPhotos,
                    mediaSlot = toneMediaSlot,
                    scrollState = ScrollState(initial = 480),
                )
            }
        }
        try {
            val fieldAfter = screenshotRule.composeRule
                .onNodeWithContentDescription("Search photos, albums, dates")
                .fetchSemanticsNode().boundsInRoot
            val sectionAfter = screenshotRule.composeRule
                .onNodeWithText("Recent (24)")
                .fetchSemanticsNode().boundsInRoot
            assertEquals(fieldBefore.top, fieldAfter.top, 0.5f)
            assertEquals(fieldBefore.bottom, fieldAfter.bottom, 0.5f)
            assertTrue("Photos search grid must scroll upward", sectionAfter.top < sectionBefore.top - 400f)
            assertEquals(
                "Pinned Photos search pill interior must be opaque black",
                Color.BLACK,
                bmpScrolled.getPixel(920, 384),
            )
        } finally {
            bmpScrolled.recycle()
        }

        // VideoLibrary with search toggled open also pins at headerHeight (104 dp) and is undimmed.
        val bmpVid = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                VideoLibraryScreen(
                    videos = mockupVideos,
                    mediaSlot = toneMediaSlot,
                    initialSearchOpen = true,
                    scrollState = ScrollState(initial = 0),
                )
            }
        }
        try {
            val topSum = brightestRgbSum(bmpVid, 636, 312, 320)
            val botSum = brightestRgbSum(bmpVid, 636, 448, 456)
            assertTrue("VideoLibrary search pill top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("VideoLibrary search pill top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            bmpVid.recycle()
        }
    }

    private fun brightestRgbSum(bmp: Bitmap, x: Int, y0: Int, y1: Int): Int =
        (y0 until y1).maxOf { y ->
            val px = bmp.getPixel(x, y)
            Color.red(px) + Color.green(px) + Color.blue(px)
        }
}
