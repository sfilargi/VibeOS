/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

/**
 * Monochrome geometric fallback cover plates used when an album or podcast
 * carries no embedded or folder artwork.
 */
enum class CoverPlate {
    Rain,
    Arbour,
    BlueHour,
    FieldNotes,
    LowLight,
    River,
    Snow,
    ;

    companion object {
        fun forKey(key: String): CoverPlate {
            val hash = key.hashCode() and Int.MAX_VALUE
            return entries[hash % entries.size]
        }
    }
}

/** A single audio track inside an [Album]. */
data class Track(
    val id: String,
    val albumId: String,
    val title: String,
    val trackNumber: Int,
    val durationSeconds: Int,
    val filePath: String,
    val mediaStoreId: Long? = null,
)

/** An album scanned from `/storage/emulated/0/Music`. */
data class Album(
    val id: String,
    val title: String,
    val artist: String,
    val year: Int? = null,
    val folderPath: String = "",
    val coverPath: String? = null,
    val coverPlate: CoverPlate = CoverPlate.forKey(title),
    val playOn: Boolean = true,
    val tracks: List<Track> = emptyList(),
    val deletedAtMillis: Long? = null,
) {
    val isDeleted: Boolean get() = deletedAtMillis != null

    val totalDurationSeconds: Int
        get() = tracks.sumOf { it.durationSeconds.coerceAtLeast(0) }
}

/** A user-subscribed RSS/Atom podcast feed. */
data class PodcastFeed(
    val id: Long = 0L,
    val url: String,
    val title: String,
    val imageUrl: String? = null,
    val coverPlate: CoverPlate = CoverPlate.forKey(title.ifBlank { url }),
    val lastFetchedAtMillis: Long = 0L,
)

/** A podcast episode fetched from a subscribed [PodcastFeed]. */
data class Episode(
    val id: Long = 0L,
    val feedId: Long = 0L,
    val guid: String,
    val podcastTitle: String,
    val title: String,
    val audioUrl: String,
    val localPath: String? = null,
    val publishedAtMillis: Long,
    val durationSeconds: Int,
    val positionSeconds: Int = 0,
    val isNew: Boolean = true,
    val coverPath: String? = null,
    val coverPlate: CoverPlate = CoverPlate.forKey(podcastTitle.ifBlank { title }),
    val deletedAtMillis: Long? = null,
) {
    val isDeleted: Boolean get() = deletedAtMillis != null
}

/** Unified deleted item for the Deleted list (albums and episodes, newest-deleted first). */
sealed class DeletedItem {
    abstract val title: String
    abstract val creator: String
    abstract val deletedAtMillis: Long
    abstract val coverPath: String?
    abstract val coverPlate: CoverPlate

    data class DeletedAlbum(val album: Album) : DeletedItem() {
        override val title: String get() = album.title
        override val creator: String get() = album.artist
        override val deletedAtMillis: Long get() = album.deletedAtMillis ?: 0L
        override val coverPath: String? get() = album.coverPath
        override val coverPlate: CoverPlate get() = album.coverPlate
    }

    data class DeletedEpisode(val episode: Episode) : DeletedItem() {
        override val title: String get() = episode.title
        override val creator: String get() = episode.podcastTitle
        override val deletedAtMillis: Long get() = episode.deletedAtMillis ?: 0L
        override val coverPath: String? get() = episode.coverPath
        override val coverPlate: CoverPlate get() = episode.coverPlate
    }
}

/** What is currently loaded in the player (either an album track or a podcast episode). */
sealed class LoadedMedia {
    abstract val title: String
    abstract val creator: String
    abstract val durationSeconds: Int
    abstract val coverPath: String?
    abstract val coverPlate: CoverPlate

    data class AlbumTrack(
        val album: Album,
        val trackIndex: Int,
    ) : LoadedMedia() {
        val track: Track get() = album.tracks[trackIndex]
        override val title: String get() = track.title
        override val creator: String get() = album.artist
        override val durationSeconds: Int get() = track.durationSeconds.coerceAtLeast(1)
        override val coverPath: String? get() = album.coverPath
        override val coverPlate: CoverPlate get() = album.coverPlate
    }

    data class PodcastEpisode(
        val episode: Episode,
    ) : LoadedMedia() {
        override val title: String get() = episode.title
        override val creator: String get() = episode.podcastTitle
        override val durationSeconds: Int get() = episode.durationSeconds.coerceAtLeast(1)
        override val coverPath: String? get() = episode.coverPath
        override val coverPlate: CoverPlate get() = episode.coverPlate
    }
}

/** Live snapshot exposed by the playback controller / foreground service. */
data class PlaybackSnapshot(
    val loaded: LoadedMedia? = null,
    val isPlaying: Boolean = false,
    val positionSeconds: Int = 0,
    val errorMessage: String? = null,
)
