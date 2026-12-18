/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ListenFormattingTest {

    private val zone = ZoneId.of("UTC")
    private val now = ZonedDateTime.of(2026, 12, 13, 20, 10, 0, 0, zone).toInstant().toEpochMilli()

    private fun at(day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun groupsAlbumsAlphabeticallyAndFiltersBySearch() {
        val albums = listOf(
            Album(id = "3", title = "Low Light", artist = "Ana Prado", year = 2020),
            Album(id = "1", title = "Arbour", artist = "Field Hours", year = 2016),
            Album(id = "2", title = "After the Rain", artist = "Mira Solberg", year = 2021),
            Album(id = "4", title = "440 Hz", artist = "Sine Study"),
        )
        val grouped = ListenFormatting.groupAlbumsAlphabetically(albums)
        assertEquals(listOf("#", "A", "L"), grouped.map { it.first })
        assertEquals(listOf("After the Rain", "Arbour"), grouped[1].second.map { it.title })

        val searched = ListenFormatting.groupAlbumsAlphabetically(albums, query = "mira")
        assertEquals(1, searched.size)
        assertEquals("After the Rain", searched[0].second[0].title)
    }

    @Test
    fun computesPositionScaleStepsMatchingMockups() {
        // 5:47 track (347 s) -> minor 30 s, major 60 s
        assertEquals(30 to 60, ListenFormatting.positionScaleSteps(347))
        // 58:00 episode (3480 s) -> minor 300 s (5 min), major 600 s (10 min)
        assertEquals(300 to 600, ListenFormatting.positionScaleSteps(3480))
        // 20:00 track (1200 s) -> minor 60 s, major 300 s
        assertEquals(60 to 300, ListenFormatting.positionScaleSteps(1200))
    }

    @Test
    fun enforcesExplicitPlayOnCompletionRule() {
        val tracks = listOf(
            Track("t1", "a1", "Morning Light", 1, 252, "/m/1.flac"),
            Track("t2", "a1", "Paper Boats", 2, 303, "/m/2.flac"),
        )
        val albumPlayOn = Album(id = "a1", title = "Field Notes", artist = "Lena Hartmann Trio", playOn = true, tracks = tracks)
        val albumStopAfter = albumPlayOn.copy(playOn = false)

        // Play on enabled: advances within album, stops after last track.
        assertEquals(
            CompletionOutcome.PlayTrack(1),
            ListenFormatting.resolveCompletion(LoadedMedia.AlbumTrack(albumPlayOn, 0)),
        )
        assertEquals(
            CompletionOutcome.Stop,
            ListenFormatting.resolveCompletion(LoadedMedia.AlbumTrack(albumPlayOn, 1)),
        )

        // Play on disabled: always stops after current track.
        assertEquals(
            CompletionOutcome.Stop,
            ListenFormatting.resolveCompletion(LoadedMedia.AlbumTrack(albumStopAfter, 0)),
        )

        // Episodes always stop at their end.
        val episode = Episode(
            id = 1L,
            guid = "g1",
            podcastTitle = "City Archive",
            title = "The buried river",
            audioUrl = "https://cityarchive.example/ep.mp3",
            publishedAtMillis = at(12, 18, 0),
            durationSeconds = 3480,
        )
        assertEquals(
            CompletionOutcome.Stop,
            ListenFormatting.resolveCompletion(LoadedMedia.PodcastEpisode(episode)),
        )
    }

    @Test
    fun formatsDayGroupsAndDeletedCopy() {
        assertEquals(DayGroup.Today, ListenFormatting.dayGroupFor(at(13, 6, 0), now, zone))
        assertEquals(DayGroup.Yesterday, ListenFormatting.dayGroupFor(at(12, 18, 0), now, zone))
        assertEquals(DayGroup.ThisWeek, ListenFormatting.dayGroupFor(at(9, 12, 0), now, zone))
        assertEquals(DayGroup.Earlier, ListenFormatting.dayGroupFor(at(2, 12, 0), now, zone))

        assertEquals("06:00", ListenFormatting.formatRowTime(at(13, 6, 0), now, zone))
        assertEquals("18:00", ListenFormatting.formatRowTime(at(12, 18, 0), now, zone))
        assertEquals("9 Dec", ListenFormatting.formatRowTime(at(9, 12, 0), now, zone))

        val deletedEp = DeletedItem.DeletedEpisode(
            Episode(
                id = 5L,
                guid = "g5",
                podcastTitle = "Slow Radio Notes",
                title = "Winter tides",
                audioUrl = "https://example.org/a.mp3",
                publishedAtMillis = at(11, 10, 0),
                durationSeconds = 1800,
                deletedAtMillis = at(13, 19, 40),
            ),
        )
        assertEquals(
            "Episode, Slow Radio Notes  ·  Deleted today at 19:40",
            ListenFormatting.formatDeletedRowSub(deletedEp, now, zone),
        )
        assertEquals(
            "Slow Radio Notes  ·  Deleted today, kept until erased",
            ListenFormatting.formatDeletedDetailState(deletedEp, now, zone),
        )
    }

    @Test
    fun clampsSkipWithinTrackBounds() {
        assertEquals(0, ListenFormatting.clampSkip(10, -15, 3480))
        assertEquals(1845, ListenFormatting.clampSkip(1860, -15, 3480))
        assertEquals(1875, ListenFormatting.clampSkip(1860, 15, 3480))
        assertEquals(3480, ListenFormatting.clampSkip(3475, 15, 3480))
    }

    @Test
    fun formatsV5AlbumAndEpisodeMetadata() {
        assertEquals("42 min", ListenFormatting.formatDurationHoursMinutes(2520))
        assertEquals("1 h 32 min", ListenFormatting.formatDurationHoursMinutes(5520))
        assertEquals("2 h", ListenFormatting.formatDurationHoursMinutes(7200))

        val album = Album(
            id = "a1",
            title = "Field Notes",
            artist = "Lena Hartmann Trio",
            tracks = listOf(
                Track("t1", "a1", "Morning Light", 1, 252, "/m/1.flac"),
                Track("t2", "a1", "Paper Boats", 2, 303, "/m/2.flac"),
            ),
        )
        assertEquals("Lena Hartmann Trio · 2 songs · 9 min", ListenFormatting.formatAlbumMetaV5(album))

        val epToday = Episode(
            id = 1L,
            guid = "g1",
            podcastTitle = "Slow Design",
            title = "Making things slowly",
            audioUrl = "https://slowdesign.example/1.mp3",
            publishedAtMillis = at(13, 6, 0),
            durationSeconds = 2520,
        )
        assertEquals("Slow Design · Today · 42 min", ListenFormatting.formatEpisodeHomeMeta(epToday, now, zone))
        assertEquals("Slow Design · December 13", ListenFormatting.formatEpisodeDetailMeta(epToday, zone))
    }
}
