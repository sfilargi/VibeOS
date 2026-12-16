/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Robolectric Native Graphics (RNG) screenshot tests verifying all 9 `listen-*` storybook screens
 * against `RamsStorybookCatalog` (`StorybookScreens`) plus the 2-step `listen-erase` screen
 * at OnePlus 15R (`macan`) resolution (`424 x 933 dp`, `1272 x 2800 px @ 480 dpi`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class ListenScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("UTC")

    private fun millis(day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private val now2010 = millis(13, 20, 10)
    private val now2014 = millis(13, 20, 14)
    private val now2018 = millis(13, 20, 18)

    private fun sampleFieldNotesAlbum(): Album = Album(
        id = "field-notes",
        title = "Field Notes",
        artist = "Lena Hartmann Trio",
        year = 2019,
        coverPlate = CoverPlate.FieldNotes,
        playOn = true,
        tracks = listOf(
            Track("t1", "field-notes", "Morning Light", 1, 252, "/m/1.flac"),
            Track("t2", "field-notes", "Paper Boats", 2, 303, "/m/2.flac"),
            Track("t3", "field-notes", "Northern Window", 3, 347, "/m/3.flac"),
            Track("t4", "field-notes", "Slow Tide", 4, 380, "/m/4.flac"),
            Track("t5", "field-notes", "Small Hours", 5, 238, "/m/5.flac"),
            Track("t6", "field-notes", "Linen", 6, 281, "/m/6.flac"),
            Track("t7", "field-notes", "Long Shadow", 7, 425, "/m/7.flac"),
            Track("t8", "field-notes", "Home Again", 8, 270, "/m/8.flac"),
        ),
    )

    private fun sampleAlbums(): List<Album> = listOf(
        Album(id = "rain", title = "After the Rain", artist = "Mira Solberg", year = 2021, coverPlate = CoverPlate.Rain),
        Album(id = "arbour", title = "Arbour", artist = "Field Hours", year = 2016, coverPlate = CoverPlate.Arbour),
        Album(id = "blue-hour", title = "Blue Hour Studies", artist = "Tomas Ek", year = 2018, coverPlate = CoverPlate.BlueHour),
        sampleFieldNotesAlbum(),
        Album(id = "low-light", title = "Low Light", artist = "Ana Prado", year = 2020, coverPlate = CoverPlate.LowLight),
    )

    private fun sampleEpisodes(): List<Episode> = listOf(
        Episode(
            id = 1L,
            guid = "e1",
            podcastTitle = "Slow Radio Notes",
            title = "The sound of snow",
            audioUrl = "https://slowradio.example/snow.mp3",
            publishedAtMillis = millis(13, 6, 0),
            durationSeconds = 2400,
            isNew = true,
            coverPlate = CoverPlate.Snow,
        ),
        Episode(
            id = 2L,
            guid = "e2",
            podcastTitle = "Workshop Hour",
            title = "Joinery without screws",
            audioUrl = "https://workshop.example/joinery.mp3",
            publishedAtMillis = millis(13, 5, 30),
            durationSeconds = 1800,
            isNew = true,
            coverPlate = CoverPlate.Arbour,
        ),
        Episode(
            id = 3L,
            guid = "e3",
            podcastTitle = "City Archive",
            title = "The buried river",
            audioUrl = "https://cityarchive.example/river.mp3",
            publishedAtMillis = millis(12, 18, 0),
            durationSeconds = 3480,
            positionSeconds = 1860,
            isNew = false,
            coverPlate = CoverPlate.River,
        ),
        Episode(
            id = 4L,
            guid = "e4",
            podcastTitle = "Long Read Aloud",
            title = "A house in winter, part 2",
            audioUrl = "https://longread.example/winter2.mp3",
            publishedAtMillis = millis(9, 10, 0),
            durationSeconds = 3000,
            isNew = false,
            coverPlate = CoverPlate.LowLight,
        ),
    )

    private fun sampleDeletedItems(): List<DeletedItem> = listOf(
        DeletedItem.DeletedEpisode(
            Episode(
                id = 10L,
                guid = "d1",
                podcastTitle = "Slow Radio Notes",
                title = "Winter tides",
                audioUrl = "https://slowradio.example/tides.mp3",
                publishedAtMillis = millis(10, 12, 0),
                durationSeconds = 1800,
                coverPlate = CoverPlate.Snow,
                deletedAtMillis = millis(13, 19, 40),
            ),
        ),
        DeletedItem.DeletedAlbum(
            Album(
                id = "early-songs",
                title = "Early Songs",
                artist = "Tomas Ek",
                coverPlate = CoverPlate.BlueHour,
                deletedAtMillis = millis(10, 14, 0),
            ),
        ),
        DeletedItem.DeletedEpisode(
            Episode(
                id = 11L,
                guid = "d3",
                podcastTitle = "Workshop Hour",
                title = "Glue and clamps",
                audioUrl = "https://workshop.example/glue.mp3",
                publishedAtMillis = millis(1, 10, 0),
                durationSeconds = 1500,
                coverPlate = CoverPlate.Arbour,
                deletedAtMillis = millis(2, 16, 0),
            ),
        ),
    )

    @Test
    fun listenMusicMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "listen-music",
            expectedContent = StorybookScreens.getValue("listen-music"),
            actualContent = {
                MockScreen(status = "20:10") {
                    ListenMusicContent(
                        albums = sampleAlbums(),
                        loadedAlbumId = "field-notes",
                        hasLoadedMedia = true,
                        deletedCount = 0,
                        totalAlbumCountOverride = 38,
                    )
                }
            },
        )
    }

    @Test
    fun listenPodcastsMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "listen-podcasts",
            expectedContent = StorybookScreens.getValue("listen-podcasts"),
            actualContent = {
                MockScreen(status = "20:10") {
                    ListenPodcastsContent(
                        episodes = sampleEpisodes(),
                        nowMillis = now2010,
                        zone = zone,
                        loadedEpisodeId = 3L,
                        hasLoadedMedia = true,
                        deletedCount = 3,
                    )
                }
            },
        )
    }

    @Test
    fun listenEmptyMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "listen-empty",
            expectedContent = StorybookScreens.getValue("listen-empty"),
            actualContent = {
                MockScreen(status = "20:10") {
                    ListenMusicContent(
                        albums = emptyList(),
                        hasLoadedMedia = false,
                        deletedCount = 0,
                    )
                }
            },
        )
    }

    @Test
    fun listenAlbumMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "listen-album",
            expectedContent = StorybookScreens.getValue("listen-album"),
            actualContent = {
                MockScreen(status = "20:10") {
                    ListenAlbumContent(
                        album = sampleFieldNotesAlbum(),
                        loadedTrackId = "t3",
                    )
                }
            },
        )
    }

    @Test
    fun listenPlayingMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "listen-playing",
            expectedContent = StorybookScreens.getValue("listen-playing"),
            actualContent = {
                MockScreen(status = "20:12") {
                    ListenTrackPlayerContent(
                        album = sampleFieldNotesAlbum(),
                        trackIndex = 2,
                        positionSeconds = 151,
                        isPlaying = true,
                        mediaVolumePercent = 33,
                    )
                }
            },
        )
    }

    @Test
    fun listenEpisodeMatchesStorybookGolden() {
        val episode = sampleEpisodes().first { it.id == 3L }
        screenshotRule.assertMatchesReferenceComposable(
            name = "listen-episode",
            expectedContent = StorybookScreens.getValue("listen-episode"),
            actualContent = {
                MockScreen(status = "20:14") {
                    ListenEpisodePlayerContent(
                        episode = episode,
                        nowMillis = now2014,
                        zone = zone,
                        positionSeconds = 1860,
                        isPlaying = false,
                        mediaVolumePercent = 33,
                    )
                }
            },
        )
    }

    @Test
    fun listenNewPodcastMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "listen-new-podcast",
            expectedContent = StorybookScreens.getValue("listen-new-podcast"),
            actualContent = {
                MockScreen(status = "20:16") {
                    ListenNewPodcastContent(address = "")
                }
            },
        )
    }

    @Test
    fun listenDeletedMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "listen-deleted",
            expectedContent = StorybookScreens.getValue("listen-deleted"),
            actualContent = {
                MockScreen(status = "20:18") {
                    ListenDeletedContent(
                        deletedItems = sampleDeletedItems(),
                        nowMillis = now2018,
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun listenDeletedEpisodeMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "listen-deleted-episode",
            expectedContent = StorybookScreens.getValue("listen-deleted-episode"),
            actualContent = {
                MockScreen(status = "20:18") {
                    ListenDeletedDetailContent(
                        item = sampleDeletedItems().first(),
                        nowMillis = now2018,
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun listenEraseConfirmRendersAtMacanResolution() {
        val bmp = screenshotRule.captureScreen("listen-erase") {
            MockScreen(status = "20:18") {
                ListenEraseContent(deletedCount = 3)
            }
        }
        assertEquals(1272, bmp.width)
        assertEquals(2800, bmp.height)
    }
}
