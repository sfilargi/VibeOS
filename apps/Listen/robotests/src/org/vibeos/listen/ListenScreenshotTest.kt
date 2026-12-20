/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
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
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/**
 * Robolectric Native Graphics (1272 x 2800 px @ 480 dpi) VibeOS v5 screenshot tests capturing all
 * 5 Listen mockups (`MusicLibrary`, `MusicAlbum`, `MusicNowPlaying`, `PodHome`, `PodEpisode`)
 * through production `RamsListenLib` composables for offline pixelmatch scoring, plus render
 * checks for all native non-mockup v5 screens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class ListenScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zoneId = "UTC"
    private val zone: ZoneId = ZoneId.of(zoneId)
    private val captureZdt: ZonedDateTime = ZonedDateTime.of(2026, 12, 17, 9, 41, 0, 0, zone)
    private val captureEpochSec: Long = captureZdt.toEpochSecond()
    private val captureNowMillis: Long = captureZdt.toInstant().toEpochMilli()

    private fun millis(day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private val mockupPlaylists = listOf(
        MusicGridTile("p1", "Field Recordings", "Playlist · 24 songs", 0.22f),
        MusicGridTile("p2", "Morning", "Playlist · 18 songs", 0.12f),
        MusicGridTile("p3", "Sunday Dinner", "Playlist · 31 songs", 0.30f),
        MusicGridTile("p4", "Liked songs", "212 songs", 0.08f),
    )

    private val mockupRecentTracks = listOf(
        MusicRecentTrack("t1", "Morning Light", "Field Recordings · 3:42", "field-recordings", 0),
        MusicRecentTrack("t2", "Low Tide", "Harbor Lights · 4:05", "field-recordings", 3),
        MusicRecentTrack("t3", "Open Window", "Studio Session · 2:58", "field-recordings", 5),
    )

    private val mockupAlbum = Album(
        id = "field-recordings",
        title = "Field Recordings",
        artist = "Field Recordings",
        coverPlate = CoverPlate.FieldNotes,
        playOn = true,
        tracks = listOf(
            Track("t1", "field-recordings", "Morning Light", 1, 222, ""),
            Track("t2", "field-recordings", "Rain on Leaves", 2, 310, ""),
            Track("t3", "field-recordings", "Harbor at Six", 3, 261, ""),
            Track("t4", "field-recordings", "Low Tide", 4, 245, ""),
            Track("t5", "field-recordings", "Wind Study", 5, 167, ""),
            Track("t6", "field-recordings", "Open Window", 6, 178, ""),
        ),
    )

    private val mockupAlbumTrackSubtitles = listOf(
        "Field Recordings · 3:42",
        "Field Recordings · 5:10",
        "Field Recordings · 4:21",
        "Harbor Lights · 4:05",
        "Field Recordings · 2:47",
        "Studio Session · 2:58",
    )

    private val mockupSubscriptions = listOf(
        PodcastShowTile(1L, "Slow Design", 0.24f),
        PodcastShowTile(2L, "Field Notes", 0.12f),
        PodcastShowTile(3L, "The Long Walk", 0.30f),
        PodcastShowTile(4L, "Kitchen Table", 0.18f),
        PodcastShowTile(5L, "Small Hours", 0.08f),
    )

    private val mockupPodHomeEpisodes = listOf(
        PodcastEpisodeRowItem(
            episode = Episode(
                id = 1L,
                feedId = 1L,
                guid = "p-ep-1",
                podcastTitle = "Slow Design",
                title = "Making things slowly",
                audioUrl = "https://slowdesign.example/1.mp3",
                publishedAtMillis = millis(17, 6, 0),
                durationSeconds = 2520,
                positionSeconds = 612,
                isNew = true,
                coverPlate = CoverPlate.Arbour,
            ),
            meta = "Slow Design · Today · 42 min",
        ),
        PodcastEpisodeRowItem(
            episode = Episode(
                id = 2L,
                feedId = 2L,
                guid = "p-ep-2",
                podcastTitle = "Field Notes",
                title = "Sounds of the harbor",
                audioUrl = "https://fieldnotes.example/2.mp3",
                publishedAtMillis = millis(16, 12, 0),
                durationSeconds = 1680,
                isNew = true,
                coverPlate = CoverPlate.Rain,
            ),
            meta = "Field Notes · Yesterday · 28 min",
        ),
        PodcastEpisodeRowItem(
            episode = Episode(
                id = 3L,
                feedId = 3L,
                guid = "p-ep-3",
                podcastTitle = "The Long Walk",
                title = "Ridge trail at dawn",
                audioUrl = "https://longwalk.example/3.mp3",
                publishedAtMillis = millis(14, 8, 0),
                durationSeconds = 3300,
                isNew = false,
                coverPlate = CoverPlate.BlueHour,
            ),
            meta = "The Long Walk · Mon · 55 min",
        ),
        PodcastEpisodeRowItem(
            episode = Episode(
                id = 4L,
                feedId = 4L,
                guid = "p-ep-4",
                podcastTitle = "Kitchen Table",
                title = "Recipes we keep",
                audioUrl = "https://kitchentable.example/4.mp3",
                publishedAtMillis = millis(13, 10, 0),
                durationSeconds = 2220,
                isNew = false,
                coverPlate = CoverPlate.River,
            ),
            meta = "Kitchen Table · Sun · 37 min",
        ),
    )

    private val v5Screens: List<Pair<String, @Composable () -> Unit>> = listOf(
        "MusicLibrary" to {
            VibeTheme {
                MusicLibraryContent(
                    selectedView = MusicLibraryView.Playlists,
                    onSelectView = {},
                    gridTiles = mockupPlaylists,
                    recentTracks = mockupRecentTracks,
                    miniPlayerTitle = "Morning Light · Field Recordings",
                    miniPlayerPlaying = false,
                )
            }
        },
        "MusicAlbum" to {
            VibeTheme {
                MusicAlbumContent(
                    album = mockupAlbum,
                    subtitleOverride = "Playlist · 24 songs · 1 h 32 min",
                    trackSubtitlesOverride = mockupAlbumTrackSubtitles,
                    coverTintOverride = 0.22f,
                )
            }
        },
        "MusicNowPlaying" to {
            VibeTheme {
                MusicNowPlayingContent(
                    trackTitle = "Morning Light",
                    subtitle = "Field Recordings",
                    positionSeconds = 64,
                    durationSeconds = 222,
                    isPlaying = false,
                    outputDeviceName = "Studio Buds",
                    preferVinyl = true,
                )
            }
        },
        "PodHome" to {
            VibeTheme {
                PodHomeContent(
                    subscriptions = mockupSubscriptions,
                    episodes = mockupPodHomeEpisodes,
                )
            }
        },
        "PodEpisode" to {
            VibeTheme {
                PodEpisodeContent(
                    episode = mockupPodHomeEpisodes.first().episode,
                    subtitle = "Slow Design · December 17",
                    positionSeconds = 612,
                    isPlaying = false,
                    notesText = "Why the best tools feel calm: on outlines, a single accent colour, and controls you slide instead of tap.",
                    coverTintOverride = 0.24f,
                )
            }
        },
    )

    @Test
    fun captureV5ListenScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val selected = if (filter != null) {
            v5Screens.filter { it.first in filter }
        } else {
            v5Screens
        }
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        var captured = 0
        for ((name, content) in selected) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(
                name = name,
                outputDir = outDir,
                epochSeconds = captureEpochSec,
                timezoneId = zoneId,
                content = content,
            )
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
            captured++
        }
        assertEquals(selected.size, captured)
    }

    @Test
    fun nativeNonMockupV5ScreensRenderAtMacanResolution() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return
        val deletedItems: List<DeletedItem> = listOf(
            DeletedItem.DeletedEpisode(
                mockupPodHomeEpisodes.first().episode.copy(deletedAtMillis = captureNowMillis),
            ),
            DeletedItem.DeletedAlbum(
                mockupAlbum.copy(deletedAtMillis = millis(16, 14, 0)),
            ),
        )
        val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "listen-music-empty" to {
                VibeTheme {
                    MusicLibraryContent(
                        selectedView = MusicLibraryView.Albums,
                        onSelectView = {},
                        gridTiles = emptyList(),
                        recentTracks = emptyList(),
                        emptyMessage = "No music in the Music folder of Files.",
                        onOpenPodcasts = {},
                    )
                }
            },
            "listen-podcasts-empty" to {
                VibeTheme {
                    PodHomeContent(
                        subscriptions = emptyList(),
                        episodes = emptyList(),
                        onNewPodcast = {},
                        onOpenMusic = {},
                    )
                }
            },
            "listen-new-podcast" to {
                VibeTheme {
                    ListenNewPodcastContent(
                        addressState = rememberTextFieldState(),
                    )
                }
            },
            "listen-deleted" to {
                VibeTheme {
                    ListenDeletedContent(
                        deletedItems = deletedItems,
                        nowMillis = captureNowMillis,
                        zone = zone,
                    )
                }
            },
            "listen-deleted-detail" to {
                VibeTheme {
                    ListenDeletedDetailContent(
                        item = deletedItems.first(),
                        nowMillis = captureNowMillis,
                        zone = zone,
                    )
                }
            },
            "listen-erase" to {
                VibeTheme {
                    ListenEraseContent(deletedCount = deletedItems.size)
                }
            },
            "listen-options" to {
                VibeTheme {
                    ListenOptionsContent(
                        title = "Options",
                        mediaVolumePercent = 40,
                        onMediaVolumeChange = {},
                        playOn = true,
                        onTogglePlayOn = {},
                        deleteLabel = "Delete album",
                        onDelete = {},
                        deletedCount = deletedItems.size,
                        onOpenDeleted = {},
                    )
                }
            },
            "listen-lyrics" to {
                VibeTheme {
                    ListenLyricsContent(
                        trackTitle = "Morning Light",
                        artist = "Field Recordings",
                    )
                }
            },
        )
        for ((name, content) in screens) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(
                name = name,
                epochSeconds = captureEpochSec,
                timezoneId = zoneId,
                content = content,
            )
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }

    @Test
    fun musicLibraryChipsAndSearchStayPinnedAndOpaqueOnScroll() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val manyTiles = mockupPlaylists + listOf(
            MusicGridTile("p5", "Night Drive", "Playlist · 16 songs", 0.26f),
            MusicGridTile("p6", "Rainy Studio", "Playlist · 22 songs", 0.18f),
            MusicGridTile("p7", "Harbor Walk", "Playlist · 14 songs", 0.30f),
            MusicGridTile("p8", "Late Coffee", "Playlist · 19 songs", 0.22f),
        )

        screenshotRule.composeRule.mainClock.autoAdvance = false
        val bmpTop = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                MusicLibraryContent(
                    selectedView = MusicLibraryView.Playlists,
                    onSelectView = {},
                    gridTiles = manyTiles,
                    recentTracks = mockupRecentTracks,
                    miniPlayerTitle = "Morning Light · Field Recordings",
                    listState = LazyListState(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0),
                )
            }
        }
        val playlistsBefore = screenshotRule.composeRule.onNodeWithText("Playlists").fetchSemanticsNode().boundsInRoot
        val albumsBefore = screenshotRule.composeRule.onNodeWithText("Albums").fetchSemanticsNode().boundsInRoot
        val firstCardBefore = screenshotRule.composeRule.onNodeWithText("Field Recordings").fetchSemanticsNode().boundsInRoot
        try {
            assertEquals("Pinned filter chips must start at headerHeight (104 dp)", 312f, albumsBefore.top, 1.5f)
            val ax = ((albumsBefore.left + albumsBefore.right) / 2f).toInt()
            val topSum = brightestRgbSum(bmpTop, ax, albumsBefore.top.toInt(), albumsBefore.top.toInt() + 8)
            val botSum = brightestRgbSum(bmpTop, ax, albumsBefore.bottom.toInt() - 8, albumsBefore.bottom.toInt())
            assertTrue("Albums chip top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("Albums chip top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            bmpTop.recycle()
        }

        // Scroll so tinted album cover tiles sit directly behind the pinned filter chips.
        val bmpScrolled = screenshotRule.captureScreen(name = "MusicLibraryScrolled") {
            VibeTheme {
                MusicLibraryContent(
                    selectedView = MusicLibraryView.Playlists,
                    onSelectView = {},
                    gridTiles = manyTiles,
                    recentTracks = mockupRecentTracks,
                    miniPlayerTitle = "Morning Light · Field Recordings",
                    listState = LazyListState(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 220),
                )
            }
        }
        try {
            val playlistsAfter = screenshotRule.composeRule.onNodeWithText("Playlists").fetchSemanticsNode().boundsInRoot
            val albumsAfter = screenshotRule.composeRule.onNodeWithText("Albums").fetchSemanticsNode().boundsInRoot
            val firstCardAfter = screenshotRule.composeRule.onNodeWithText("Field Recordings").fetchSemanticsNode().boundsInRoot

            assertEquals(playlistsBefore.top, playlistsAfter.top, 0.5f)
            assertEquals(albumsBefore.top, albumsAfter.top, 0.5f)
            assertTrue("Music grid must scroll upward under pinned chips", firstCardAfter.top < firstCardBefore.top - 150f)

            // Selected "Playlists" chip interior must be opaque cream (#F4ECDB).
            assertEquals(
                "Selected Playlists chip interior must be opaque cream",
                0xFFF4ECDB.toInt(),
                bmpScrolled.getPixel(((playlistsAfter.left + playlistsAfter.right) / 2f).toInt(), (playlistsAfter.top + 14f).toInt()),
            )
            // Unselected "Albums" chip interior must be opaque black (#000000), zero album-art bleed-through.
            assertEquals(
                "Unselected Albums chip interior must be opaque black",
                Color.BLACK,
                bmpScrolled.getPixel(((albumsAfter.left + albumsAfter.right) / 2f).toInt(), (albumsAfter.top + 14f).toInt()),
            )
        } finally {
            bmpScrolled.recycle()
        }

        // With search open, both ListenSearchBar and the chip row stay pinned and opaque over scrolled art.
        val bmpSearchTop = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                MusicLibraryContent(
                    selectedView = MusicLibraryView.Playlists,
                    onSelectView = {},
                    gridTiles = manyTiles,
                    recentTracks = mockupRecentTracks,
                    searchOpen = true,
                    searchState = rememberTextFieldState(),
                    miniPlayerTitle = "Morning Light · Field Recordings",
                    listState = LazyListState(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0),
                )
            }
        }
        val searchBefore = screenshotRule.composeRule
            .onNodeWithText("Search music")
            .fetchSemanticsNode().boundsInRoot
        bmpSearchTop.recycle()

        val bmpSearchScrolled = screenshotRule.captureScreen(name = "MusicLibrarySearchScrolled") {
            VibeTheme {
                MusicLibraryContent(
                    selectedView = MusicLibraryView.Playlists,
                    onSelectView = {},
                    gridTiles = manyTiles,
                    recentTracks = mockupRecentTracks,
                    searchOpen = true,
                    searchState = rememberTextFieldState(),
                    miniPlayerTitle = "Morning Light · Field Recordings",
                    listState = LazyListState(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 320),
                )
            }
        }
        try {
            val searchAfter = screenshotRule.composeRule
                .onNodeWithText("Search music")
                .fetchSemanticsNode().boundsInRoot
            assertEquals(searchBefore.top, searchAfter.top, 0.5f)
            assertEquals(
                "Pinned Music search pill interior must be opaque black",
                Color.BLACK,
                bmpSearchScrolled.getPixel(920, ((searchAfter.top + searchAfter.bottom) / 2f).toInt()),
            )
        } finally {
            bmpSearchScrolled.recycle()
        }
    }

    @Test
    fun podHomeSearchBarStaysPinnedAndOpaqueOnScroll() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val manyEpisodes = mockupPodHomeEpisodes + mockupPodHomeEpisodes.mapIndexed { idx, row ->
            row.copy(
                episode = row.episode.copy(
                    id = 100L + idx,
                    guid = "p-ep-extra-$idx",
                    title = "${row.episode.title} (Part 2)",
                ),
            )
        }

        screenshotRule.composeRule.mainClock.autoAdvance = false
        val bmpTop = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                PodHomeContent(
                    subscriptions = mockupSubscriptions,
                    episodes = manyEpisodes,
                    searchOpen = true,
                    searchState = rememberTextFieldState(),
                    listState = LazyListState(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0),
                )
            }
        }
        val searchBefore = screenshotRule.composeRule
            .onNodeWithText("Search podcasts")
            .fetchSemanticsNode().boundsInRoot
        val epBefore = screenshotRule.composeRule.onNodeWithText("Making things slowly").fetchSemanticsNode().boundsInRoot
        try {
            // Outer 48 dp pill sits at headerHeight = 104 dp = 312 px .. 456 px (at 3x DPR).
            val topSum = brightestRgbSum(bmpTop, 636, 312, 320)
            val botSum = brightestRgbSum(bmpTop, 636, 448, 456)
            assertTrue("Podcasts search pill top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("Podcasts search pill top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            bmpTop.recycle()
        }

        // Scroll subscriptions & episodes behind the pinned "Search podcasts" pill.
        val bmpScrolled = screenshotRule.captureScreen(name = "PodHomeScrolled") {
            VibeTheme {
                PodHomeContent(
                    subscriptions = mockupSubscriptions,
                    episodes = manyEpisodes,
                    searchOpen = true,
                    searchState = rememberTextFieldState(),
                    listState = LazyListState(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 200),
                )
            }
        }
        try {
            val searchAfter = screenshotRule.composeRule
                .onNodeWithText("Search podcasts")
                .fetchSemanticsNode().boundsInRoot
            val epAfter = screenshotRule.composeRule.onNodeWithText("Making things slowly").fetchSemanticsNode().boundsInRoot
            assertEquals(searchBefore.top, searchAfter.top, 0.5f)
            assertEquals(searchBefore.bottom, searchAfter.bottom, 0.5f)
            assertTrue(
                "Podcasts list must scroll upward under pinned search bar",
                epAfter.top < epBefore.top - 150f,
            )
            assertEquals(
                "Pinned Podcasts search pill interior must be opaque black",
                Color.BLACK,
                bmpScrolled.getPixel(920, ((searchAfter.top + searchAfter.bottom) / 2f).toInt()),
            )
        } finally {
            bmpScrolled.recycle()
        }
    }

    private fun brightestRgbSum(bmp: Bitmap, x: Int, y0: Int, y1: Int): Int =
        (y0 until y1).maxOf { y ->
            val px = bmp.getPixel(x, y)
            Color.red(px) + Color.green(px) + Color.blue(px)
        }
}
