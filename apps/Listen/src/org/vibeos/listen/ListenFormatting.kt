/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Day bucket labels matching RamsOS `TimeRow` / `Section` rules. */
enum class DayGroup(val label: String) {
    Today("Today"),
    Yesterday("Yesterday"),
    ThisWeek("This week"),
    Earlier("Earlier"),
}

/** Result of resolving what happens when the current track or episode finishes playing. */
sealed class CompletionOutcome {
    data object Stop : CompletionOutcome()
    data class PlayTrack(val nextTrackIndex: Int) : CompletionOutcome()
}

/**
 * Pure-JVM formatting, grouping, search, scale-step, and playback-completion rules for RamsListen.
 */
object ListenFormatting {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val dayMonthFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
    private val weekdayFormatter = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
    private val monthDayFormatter = DateTimeFormatter.ofPattern("MMMM d", Locale.ENGLISH)

    /**
     * Groups albums alphabetically by their name as written (case-insensitive A-Z, `#` otherwise).
     * Never sorts by "recently played" or algorithmic ranking.
     */
    fun groupAlbumsAlphabetically(
        albums: List<Album>,
        query: String = "",
    ): List<Pair<String, List<Album>>> {
        val needle = query.trim().lowercase(Locale.ROOT)
        val filtered = if (needle.isEmpty()) {
            albums
        } else {
            albums.filter { album ->
                album.title.lowercase(Locale.ROOT).contains(needle) ||
                    album.artist.lowercase(Locale.ROOT).contains(needle) ||
                    album.tracks.any { it.title.lowercase(Locale.ROOT).contains(needle) }
            }
        }
        val sorted = filtered.sortedWith(
            compareBy<Album> { it.title.lowercase(Locale.ROOT) }.thenBy { it.artist.lowercase(Locale.ROOT) },
        )
        val grouped = linkedMapOf<String, MutableList<Album>>()
        for (album in sorted) {
            val first = album.title.trim().firstOrNull()?.uppercaseChar()
            val key = if (first != null && first in 'A'..'Z') first.toString() else "#"
            grouped.getOrPut(key) { mutableListOf() }.add(album)
        }
        return grouped.entries.map { it.key to it.value.toList() }
    }

    /** Formats an album subtitle: `"Artist  ·  2021"` or `"Artist"` if year is unknown. */
    fun formatAlbumSub(artist: String, year: Int?): String {
        val cleanArtist = artist.ifBlank { "Unknown artist" }
        return if (year != null && year > 0) "$cleanArtist  ·  $year" else cleanArtist
    }

    /** Formats the album detail state line: `"Lena Hartmann Trio  ·  2019  ·  8 tracks, 42 min"`. */
    fun formatAlbumDetailState(album: Album): String {
        val parts = mutableListOf<String>()
        parts.add(album.artist.ifBlank { "Unknown artist" })
        if (album.year != null && album.year > 0) {
            parts.add(album.year.toString())
        }
        val count = album.tracks.size
        val trackWord = if (count == 1) "1 track" else "$count tracks"
        val totalMinutes = ((album.totalDurationSeconds + 30) / 60).coerceAtLeast(
            if (album.totalDurationSeconds > 0) 1 else 0,
        )
        parts.add("$trackWord, $totalMinutes min")
        return parts.joinToString("  ·  ")
    }

    /** Formats a track length as `M:SS` or `H:MM:SS`. */
    fun formatTrackLength(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val secs = safe % 60
        return if (hours > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, secs)
        } else {
            String.format(Locale.ROOT, "%d:%02d", minutes, secs)
        }
    }

    /** Formats footer album count: `"38 albums"` or `"1 album"`. */
    fun formatAlbumCount(count: Int): String = if (count == 1) "1 album" else "$count albums"

    /** Formats the track player state line. */
    fun formatTrackPlayerState(album: Album, trackIndex: Int): String {
        val total = album.tracks.size.coerceAtLeast(1)
        val num = (trackIndex + 1).coerceIn(1, total)
        val after = if (album.playOn && num < total) {
            "Stops after track $total"
        } else if (album.playOn && num == total) {
            "Stops after track $total"
        } else {
            "Stops after this track"
        }
        return "${album.artist.ifBlank { "Unknown artist" }}  ·  Track $num of $total  ·  $after"
    }

    /** Formats the episode player state line: `"City Archive  ·  Yesterday at 18:00  ·  Stops at its end"`. */
    fun formatEpisodePlayerState(
        episode: Episode,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val whenText = formatPublishedRelative(episode.publishedAtMillis, nowMillis, zone)
        return "${episode.podcastTitle}  ·  $whenText  ·  Stops at its end"
    }

    /** Formats a published timestamp for the episode player state line. */
    fun formatPublishedRelative(
        timestampMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val zdt = Instant.ofEpochMilli(timestampMillis).atZone(zone)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val date = zdt.toLocalDate()
        val hm = zdt.format(timeFormatter)
        return when {
            date.isEqual(today) -> "Today at $hm"
            date.isEqual(today.minusDays(1)) -> "Yesterday at $hm"
            else -> zdt.format(dayMonthFormatter)
        }
    }

    /** Classifies a timestamp into `Today`, `Yesterday`, `This week`, or `Earlier`. */
    fun dayGroupFor(
        timestampMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): DayGroup {
        val date = Instant.ofEpochMilli(timestampMillis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return when {
            !date.isBefore(today) -> DayGroup.Today
            date.isEqual(today.minusDays(1)) -> DayGroup.Yesterday
            date.isAfter(today.minusDays(7)) -> DayGroup.ThisWeek
            else -> DayGroup.Earlier
        }
    }

    /** Formats the left margin time label in `TimeRow`: `HH:mm` for today/yesterday, `d MMM` earlier. */
    fun formatRowTime(
        timestampMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val zdt = Instant.ofEpochMilli(timestampMillis).atZone(zone)
        val today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val date = zdt.toLocalDate()
        return if (!date.isBefore(today.minusDays(1))) {
            zdt.format(timeFormatter)
        } else {
            zdt.format(dayMonthFormatter)
        }
    }

    /** Groups episodes newest-first by [DayGroup]. */
    fun groupEpisodesByDay(
        episodes: List<Episode>,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Pair<DayGroup, List<Episode>>> {
        val sorted = episodes.sortedByDescending { it.publishedAtMillis }
        val buckets = linkedMapOf<DayGroup, MutableList<Episode>>()
        for (ep in sorted) {
            val group = dayGroupFor(ep.publishedAtMillis, nowMillis, zone)
            buckets.getOrPut(group) { mutableListOf() }.add(ep)
        }
        return DayGroup.entries.mapNotNull { g ->
            buckets[g]?.takeIf { it.isNotEmpty() }?.let { g to it.toList() }
        }
    }

    /** Formats a deleted list row subtitle: `"Episode, Slow Radio Notes  ·  Deleted today at 19:40"`. */
    fun formatDeletedRowSub(
        item: DeletedItem,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val kind = when (item) {
            is DeletedItem.DeletedAlbum -> "Album"
            is DeletedItem.DeletedEpisode -> "Episode"
        }
        val zdt = Instant.ofEpochMilli(item.deletedAtMillis).atZone(zone)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val date = zdt.toLocalDate()
        val deletedWhen = when {
            date.isEqual(today) -> "Deleted today at ${zdt.format(timeFormatter)}"
            date.isEqual(today.minusDays(1)) -> "Deleted yesterday at ${zdt.format(timeFormatter)}"
            else -> "Deleted ${zdt.format(dayMonthFormatter)}"
        }
        return "$kind, ${item.creator}  ·  $deletedWhen"
    }

    /** Formats the deleted detail page state line: `"Slow Radio Notes  ·  Deleted today, kept until erased"`. */
    fun formatDeletedDetailState(
        item: DeletedItem,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val zdt = Instant.ofEpochMilli(item.deletedAtMillis).atZone(zone)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val date = zdt.toLocalDate()
        val deletedWhen = when {
            date.isEqual(today) -> "Deleted today"
            date.isEqual(today.minusDays(1)) -> "Deleted yesterday"
            else -> "Deleted ${zdt.format(dayMonthFormatter)}"
        }
        return "${item.creator}  ·  $deletedWhen, kept until erased"
    }

    /**
     * Computes Braun T 1000 minute-scale `(minorStepSeconds, majorStepSeconds)` for a given
     * duration so major minute labels stay calm and uncluttered:
     * - `<= 12 min` (e.g. 5:47 track): minor 30 s, major 60 s (every 1 min)
     * - `<= 30 min`: minor 60 s, major 300 s (every 5 min)
     * - `<= 90 min` (e.g. 58 min episode): minor 300 s, major 600 s (every 10 min)
     * - `> 90 min`: minor 600 s, major 1800 s (every 30 min)
     */
    fun positionScaleSteps(durationSeconds: Int): Pair<Int, Int> {
        val safe = durationSeconds.coerceAtLeast(1)
        return when {
            safe <= 12 * 60 -> 30 to 60
            safe <= 30 * 60 -> 60 to 300
            safe <= 90 * 60 -> 300 to 600
            else -> 600 to 1800
        }
    }

    /**
     * Explicit end-of-item rule (Rule 2: never guesses, never autoplays across albums or episodes).
     * - An album track advances to `trackIndex + 1` if and only if `album.playOn` is true and a
     *   next track exists in the same album.
     * - An episode always stops at its end.
     */
    fun resolveCompletion(loaded: LoadedMedia): CompletionOutcome = when (loaded) {
        is LoadedMedia.AlbumTrack -> {
            val next = loaded.trackIndex + 1
            if (loaded.album.playOn && next < loaded.album.tracks.size) {
                CompletionOutcome.PlayTrack(next)
            } else {
                CompletionOutcome.Stop
            }
        }
        is LoadedMedia.PodcastEpisode -> CompletionOutcome.Stop
    }

    /** Clamps a skip delta (e.g. -15 s or +15 s) within `[0, durationSeconds]`. */
    fun clampSkip(positionSeconds: Int, deltaSeconds: Int, durationSeconds: Int): Int =
        (positionSeconds + deltaSeconds).coerceIn(0, durationSeconds.coerceAtLeast(0))

    /** Formats a total duration as `"1 h 32 min"` or `"42 min"` (v5 `MusicAlbum` / `PodHome`). */
    fun formatDurationHoursMinutes(totalSeconds: Int): String {
        val totalMinutes = ((totalSeconds.coerceAtLeast(0) + 30) / 60).coerceAtLeast(
            if (totalSeconds > 0) 1 else 0,
        )
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours > 0 && mins > 0 -> "$hours h $mins min"
            hours > 0 -> "$hours h"
            else -> "$totalMinutes min"
        }
    }

    /** Formats an album subtitle for the v5 `MusicAlbum` hero (`"Artist · N songs · 42 min"`). */
    fun formatAlbumMetaV5(album: Album): String {
        val artist = album.artist.ifBlank { "Unknown artist" }
        val count = album.tracks.size
        val songWord = if (count == 1) "1 song" else "$count songs"
        val dur = formatDurationHoursMinutes(album.totalDurationSeconds)
        return "$artist · $songWord · $dur"
    }

    /** Formats a podcast episode subtitle for v5 `PodHome` (`"Show · Today · 42 min"`). */
    fun formatEpisodeHomeMeta(
        episode: Episode,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val zdt = Instant.ofEpochMilli(episode.publishedAtMillis).atZone(zone)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val date = zdt.toLocalDate()
        val dayText = when {
            date.isEqual(today) -> "Today"
            date.isEqual(today.minusDays(1)) -> "Yesterday"
            date.isAfter(today.minusDays(7)) -> zdt.format(weekdayFormatter)
            else -> zdt.format(dayMonthFormatter)
        }
        val parts = mutableListOf(episode.podcastTitle, dayText)
        if (episode.durationSeconds > 0) {
            parts.add(formatDurationHoursMinutes(episode.durationSeconds))
        }
        return parts.joinToString(" · ")
    }

    /** Formats a podcast episode subtitle for v5 `PodEpisode` (`"Show · December 17"`). */
    fun formatEpisodeDetailMeta(
        episode: Episode,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val dateText = Instant.ofEpochMilli(episode.publishedAtMillis).atZone(zone).format(monthDayFormatter)
        return "${episode.podcastTitle} · $dateText"
    }
}
