/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import java.io.File

/**
 * Persistent repository for RamsListen's podcast feeds, episodes, per-album `Play on`
 * preferences, and unified soft-`Deleted` / `Put back` / 2-step `Erase` lifecycle.
 */
class ListenRepository(
    private val dbHelper: ListenDatabaseHelper,
    private val ownsHelper: Boolean = true,
) {
    constructor(context: Context) : this(
        dbHelper = ListenDatabaseHelper.getShared(context.applicationContext),
        ownsHelper = false,
    )

    fun listFeeds(): List<PodcastFeed> {
        val db = dbHelper.readableDatabase
        val result = mutableListOf<PodcastFeed>()
        db.query(
            ListenDatabaseHelper.TABLE_FEEDS,
            arrayOf("id", "url", "title", "image_url", "last_fetched_at"),
            null,
            null,
            null,
            null,
            "title COLLATE NOCASE ASC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val url = cursor.getString(1)
                val title = cursor.getString(2)
                result.add(
                    PodcastFeed(
                        id = cursor.getLong(0),
                        url = url,
                        title = title,
                        imageUrl = cursor.getStringOrNull(3),
                        coverPlate = CoverPlate.forKey(title.ifBlank { url }),
                        lastFetchedAtMillis = cursor.getLong(4),
                    ),
                )
            }
        }
        return result
    }

    /** Inserts or updates a subscribed podcast feed and returns its row id. */
    fun upsertFeed(
        url: String,
        title: String,
        imageUrl: String? = null,
        fetchedAtMillis: Long = System.currentTimeMillis(),
    ): Long {
        val db = dbHelper.writableDatabase
        val existingId = db.query(
            ListenDatabaseHelper.TABLE_FEEDS,
            arrayOf("id"),
            "url = ?",
            arrayOf(url),
            null,
            null,
            null,
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

        val values = ContentValues().apply {
            put("url", url)
            put("title", title.ifBlank { url })
            put("image_url", imageUrl)
            put("last_fetched_at", fetchedAtMillis)
        }
        return if (existingId != null) {
            db.update(
                ListenDatabaseHelper.TABLE_FEEDS,
                values,
                "id = ?",
                arrayOf(existingId.toString()),
            )
            existingId
        } else {
            db.insertOrThrow(ListenDatabaseHelper.TABLE_FEEDS, null, values)
        }
    }

    /**
     * Merges freshly parsed episodes into SQLite without overwriting local playback position,
     * `is_new` read state, or soft-delete status of already-known episodes.
     */
    fun mergeFeedEpisodes(feedId: Long, feedTitle: String, episodes: List<ParsedEpisode>) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            for (ep in episodes) {
                val existingId = db.query(
                    ListenDatabaseHelper.TABLE_EPISODES,
                    arrayOf("id"),
                    "feed_id = ? AND guid = ?",
                    arrayOf(feedId.toString(), ep.guid),
                    null,
                    null,
                    null,
                ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

                if (existingId == null) {
                    val values = ContentValues().apply {
                        put("feed_id", feedId)
                        put("guid", ep.guid)
                        put("podcast_title", feedTitle)
                        put("title", ep.title)
                        put("audio_url", ep.audioUrl)
                        put("published_at", ep.publishedAtMillis)
                        put("duration_sec", ep.durationSeconds)
                        put("position_sec", 0)
                        put("is_new", 1)
                    }
                    db.insert(ListenDatabaseHelper.TABLE_EPISODES, null, values)
                } else {
                    val values = ContentValues().apply {
                        put("podcast_title", feedTitle)
                        put("title", ep.title)
                        put("audio_url", ep.audioUrl)
                        if (ep.durationSeconds > 0) {
                            put("duration_sec", ep.durationSeconds)
                        }
                    }
                    db.update(
                        ListenDatabaseHelper.TABLE_EPISODES,
                        values,
                        "id = ?",
                        arrayOf(existingId.toString()),
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun listActiveEpisodes(): List<Episode> = queryEpisodes("deleted_at IS NULL", "published_at DESC")

    fun listDeletedEpisodes(): List<Episode> = queryEpisodes("deleted_at IS NOT NULL", "deleted_at DESC")

    fun getEpisode(id: Long): Episode? =
        queryEpisodes("id = ?", "id ASC", arrayOf(id.toString())).firstOrNull()

    fun markEpisodeSeen(id: Long) {
        val values = ContentValues().apply { put("is_new", 0) }
        dbHelper.writableDatabase.update(
            ListenDatabaseHelper.TABLE_EPISODES,
            values,
            "id = ?",
            arrayOf(id.toString()),
        )
    }

    fun updateEpisodePosition(id: Long, positionSeconds: Int) {
        val values = ContentValues().apply { put("position_sec", positionSeconds.coerceAtLeast(0)) }
        dbHelper.writableDatabase.update(
            ListenDatabaseHelper.TABLE_EPISODES,
            values,
            "id = ?",
            arrayOf(id.toString()),
        )
    }

    fun updateEpisodeDuration(id: Long, durationSeconds: Int) {
        if (durationSeconds <= 0) return
        val values = ContentValues().apply { put("duration_sec", durationSeconds) }
        dbHelper.writableDatabase.update(
            ListenDatabaseHelper.TABLE_EPISODES,
            values,
            "id = ?",
            arrayOf(id.toString()),
        )
    }

    fun updateEpisodeLocalPath(id: Long, localPath: String) {
        val values = ContentValues().apply { put("local_path", localPath) }
        dbHelper.writableDatabase.update(
            ListenDatabaseHelper.TABLE_EPISODES,
            values,
            "id = ?",
            arrayOf(id.toString()),
        )
    }

    /** 1-step reversible soft Delete for a podcast episode. */
    fun softDeleteEpisode(id: Long, deletedAtMillis: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply {
            put("deleted_at", deletedAtMillis)
            put("is_new", 0)
        }
        dbHelper.writableDatabase.update(
            ListenDatabaseHelper.TABLE_EPISODES,
            values,
            "id = ?",
            arrayOf(id.toString()),
        )
    }

    /** Restores a soft-deleted episode via `Put back`. */
    fun restoreEpisode(id: Long) {
        val values = ContentValues().apply { putNull("deleted_at") }
        dbHelper.writableDatabase.update(
            ListenDatabaseHelper.TABLE_EPISODES,
            values,
            "id = ?",
            arrayOf(id.toString()),
        )
    }

    /** Reads per-album `Play on` preference (defaults to `true`) and soft-delete state. */
    fun applyAlbumPrefs(scannedAlbums: List<Album>): Pair<List<Album>, List<Album>> {
        val prefs = loadAllAlbumPrefs()
        val active = mutableListOf<Album>()
        val deleted = mutableListOf<Album>()
        val seenIds = mutableSetOf<String>()

        for (album in scannedAlbums) {
            seenIds.add(album.id)
            val pref = prefs[album.id]
            val merged = if (pref != null) {
                album.copy(playOn = pref.playOn, deletedAtMillis = pref.deletedAtMillis)
            } else {
                album
            }
            if (merged.isDeleted) deleted.add(merged) else active.add(merged)
        }

        // Preserve any soft-deleted albums recorded in SQLite even if not currently scanned.
        for ((id, pref) in prefs) {
            if (id !in seenIds && pref.deletedAtMillis != null) {
                deleted.add(
                    Album(
                        id = id,
                        title = pref.title,
                        artist = pref.artist,
                        year = pref.year,
                        folderPath = pref.folderPath,
                        playOn = pref.playOn,
                        deletedAtMillis = pref.deletedAtMillis,
                    ),
                )
            }
        }
        return active to deleted.sortedByDescending { it.deletedAtMillis ?: 0L }
    }

    fun setAlbumPlayOn(album: Album, playOn: Boolean) {
        val db = dbHelper.writableDatabase
        val existing = loadAllAlbumPrefs()[album.id]
        val trackPaths = serializeTrackPaths(album.tracks.map { it.filePath })
            .ifEmpty { existing?.trackPaths?.joinToString("\n").orEmpty() }
        val values = ContentValues().apply {
            put("album_id", album.id)
            put("title", album.title)
            put("artist", album.artist)
            if (album.year != null) put("year", album.year) else putNull("year")
            put("folder_path", album.folderPath)
            put("track_paths", trackPaths)
            put("play_on", if (playOn) 1 else 0)
            if (existing?.deletedAtMillis != null) {
                put("deleted_at", existing.deletedAtMillis)
            } else {
                putNull("deleted_at")
            }
        }
        db.insertWithOnConflict(
            ListenDatabaseHelper.TABLE_ALBUM_PREFS,
            null,
            values,
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    /** 1-step reversible soft Delete for an album. Records its individual track file paths. */
    fun softDeleteAlbum(album: Album, deletedAtMillis: Long = System.currentTimeMillis()) {
        val db = dbHelper.writableDatabase
        val existing = loadAllAlbumPrefs()[album.id]
        val trackPaths = serializeTrackPaths(album.tracks.map { it.filePath })
            .ifEmpty { existing?.trackPaths?.joinToString("\n").orEmpty() }
        val values = ContentValues().apply {
            put("album_id", album.id)
            put("title", album.title)
            put("artist", album.artist)
            if (album.year != null) put("year", album.year) else putNull("year")
            put("folder_path", album.folderPath)
            put("track_paths", trackPaths)
            put("play_on", if (album.playOn) 1 else 0)
            put("deleted_at", deletedAtMillis)
        }
        db.insertWithOnConflict(
            ListenDatabaseHelper.TABLE_ALBUM_PREFS,
            null,
            values,
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    /** Restores a soft-deleted album via `Put back`. */
    fun restoreAlbum(albumId: String) {
        val values = ContentValues().apply { putNull("deleted_at") }
        dbHelper.writableDatabase.update(
            ListenDatabaseHelper.TABLE_ALBUM_PREFS,
            values,
            "album_id = ?",
            arrayOf(albumId),
        )
    }

    /**
     * Unified list of all deleted items (albums and episodes), newest-deleted first.
     */
    fun listAllDeletedItems(scannedAlbums: List<Album> = emptyList()): List<DeletedItem> {
        val (_, deletedAlbums) = applyAlbumPrefs(scannedAlbums)
        val deletedEpisodes = listDeletedEpisodes()
        val combined = mutableListOf<DeletedItem>()
        deletedAlbums.forEach { combined.add(DeletedItem.DeletedAlbum(it)) }
        deletedEpisodes.forEach { combined.add(DeletedItem.DeletedEpisode(it)) }
        return combined.sortedByDescending { it.deletedAtMillis }
    }

    /**
     * Returns all existing individual audio file paths belonging to soft-deleted albums,
     * used to request MediaStore deletion confirmation under Scoped Storage.
     */
    fun listDeletedAlbumTrackPaths(scannedAlbums: List<Album> = emptyList()): List<String> {
        val scannedById = scannedAlbums.associateBy { it.id }
        val deletedAlbums = loadAllAlbumPrefs().values.filter { it.deletedAtMillis != null }
        val paths = linkedSetOf<String>()
        for (pref in deletedAlbums) {
            for (path in resolveAlbumTrackPaths(pref, scannedById[pref.albumId])) {
                if (File(path).isFile) {
                    paths.add(path)
                }
            }
        }
        return paths.toList()
    }

    data class EraseResult(
        val erasedCount: Int,
        val remainingAlbums: Int,
    )

    /**
     * 2-step permanent Erase: deletes soft-deleted episodes and removes ONLY the individual track
     * files of each soft-deleted album (never recursive folder deletion, never touching musicRoot
     * or sibling subdirectories). Keeps an album's tombstone in Deleted if any of its track files
     * could not be deleted so erased albums never silently resurrect.
     */
    fun eraseAllDeleted(
        scannedAlbums: List<Album> = emptyList(),
        musicRoot: File = MusicScanner.defaultMusicRoot(),
    ): Int = eraseAllDeletedDetailed(scannedAlbums, musicRoot).erasedCount

    fun eraseAllDeletedDetailed(
        scannedAlbums: List<Album> = emptyList(),
        musicRoot: File = MusicScanner.defaultMusicRoot(),
    ): EraseResult {
        val deletedEpisodes = listDeletedEpisodes()
        val deletedAlbums = loadAllAlbumPrefs().values.filter { it.deletedAtMillis != null }
        val scannedById = scannedAlbums.associateBy { it.id }
        val canonicalRoot = runCatching { musicRoot.canonicalFile }.getOrNull()

        val erasableEpisodeIds = mutableListOf<Long>()
        for (ep in deletedEpisodes) {
            val local = ep.localPath?.takeIf { it.isNotBlank() }?.let { File(it) }
            val removed = local == null || !local.exists() || runCatching { local.delete() }.getOrDefault(false)
            if (removed) {
                erasableEpisodeIds.add(ep.id)
            }
        }

        val erasableAlbumIds = mutableListOf<String>()
        var remainingAlbums = 0
        for (album in deletedAlbums) {
            val trackPaths = resolveAlbumTrackPaths(album, scannedById[album.albumId])
            var allTracksGone = true
            for (path in trackPaths) {
                val file = File(path)
                if (file.isFile) {
                    val deleted = runCatching { file.delete() }.getOrDefault(false)
                    if (!deleted && file.exists()) {
                        allTracksGone = false
                    }
                }
            }
            if (allTracksGone) {
                // Only remove the album directory if it is strictly below musicRoot and completely empty.
                if (album.folderPath.isNotBlank()) {
                    val dir = File(album.folderPath)
                    val canonicalDir = runCatching { dir.canonicalFile }.getOrNull()
                    if (canonicalDir != null &&
                        canonicalRoot != null &&
                        canonicalDir != canonicalRoot &&
                        canonicalDir.path.startsWith(canonicalRoot.path + File.separator) &&
                        canonicalDir.isDirectory
                    ) {
                        val children = canonicalDir.listFiles()
                        if (children != null && children.isEmpty()) {
                            runCatching { canonicalDir.delete() }
                        }
                    }
                }
                erasableAlbumIds.add(album.albumId)
            } else {
                remainingAlbums++
            }
        }

        val db = dbHelper.writableDatabase
        var erased = 0
        db.beginTransaction()
        try {
            for (epId in erasableEpisodeIds) {
                erased += db.delete(
                    ListenDatabaseHelper.TABLE_EPISODES,
                    "id = ? AND deleted_at IS NOT NULL",
                    arrayOf(epId.toString()),
                )
            }
            for (albumId in erasableAlbumIds) {
                erased += db.delete(
                    ListenDatabaseHelper.TABLE_ALBUM_PREFS,
                    "album_id = ? AND deleted_at IS NOT NULL",
                    arrayOf(albumId),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return EraseResult(erasedCount = erased, remainingAlbums = remainingAlbums)
    }

    fun close() {
        if (ownsHelper) {
            dbHelper.close()
        }
    }

    private fun resolveAlbumTrackPaths(pref: AlbumPrefRow, scanned: Album?): Set<String> {
        val paths = linkedSetOf<String>()
        paths.addAll(pref.trackPaths)
        scanned?.tracks?.forEach { track ->
            if (track.filePath.isNotBlank()) paths.add(track.filePath)
        }
        return paths
    }

    private fun serializeTrackPaths(paths: List<String>): String =
        paths.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")

    private fun queryEpisodes(
        selection: String,
        orderBy: String,
        selectionArgs: Array<String>? = null,
    ): List<Episode> {
        val db = dbHelper.readableDatabase
        val result = mutableListOf<Episode>()
        db.query(
            ListenDatabaseHelper.TABLE_EPISODES,
            arrayOf(
                "id",
                "feed_id",
                "guid",
                "podcast_title",
                "title",
                "audio_url",
                "local_path",
                "published_at",
                "duration_sec",
                "position_sec",
                "is_new",
                "deleted_at",
            ),
            selection,
            selectionArgs,
            null,
            null,
            orderBy,
        ).use { c ->
            while (c.moveToNext()) {
                val podcastTitle = c.getString(3)
                val title = c.getString(4)
                result.add(
                    Episode(
                        id = c.getLong(0),
                        feedId = c.getLong(1),
                        guid = c.getString(2),
                        podcastTitle = podcastTitle,
                        title = title,
                        audioUrl = c.getString(5),
                        localPath = c.getStringOrNull(6),
                        publishedAtMillis = c.getLong(7),
                        durationSeconds = c.getInt(8),
                        positionSeconds = c.getInt(9),
                        isNew = c.getInt(10) != 0,
                        coverPlate = CoverPlate.forKey(podcastTitle.ifBlank { title }),
                        deletedAtMillis = c.getLongOrNull(11),
                    ),
                )
            }
        }
        return result
    }

    private data class AlbumPrefRow(
        val albumId: String,
        val title: String,
        val artist: String,
        val year: Int?,
        val folderPath: String,
        val trackPaths: List<String>,
        val playOn: Boolean,
        val deletedAtMillis: Long?,
    )

    private fun loadAllAlbumPrefs(): Map<String, AlbumPrefRow> {
        val db = dbHelper.readableDatabase
        val map = linkedMapOf<String, AlbumPrefRow>()
        db.query(
            ListenDatabaseHelper.TABLE_ALBUM_PREFS,
            arrayOf("album_id", "title", "artist", "year", "folder_path", "track_paths", "play_on", "deleted_at"),
            null,
            null,
            null,
            null,
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val rawTracks = c.getStringOrNull(5).orEmpty()
                val tracks = if (rawTracks.isBlank()) {
                    emptyList()
                } else {
                    rawTracks.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                }
                map[id] = AlbumPrefRow(
                    albumId = id,
                    title = c.getString(1),
                    artist = c.getString(2),
                    year = c.getIntOrNull(3),
                    folderPath = c.getString(4),
                    trackPaths = tracks,
                    playOn = c.getInt(6) != 0,
                    deletedAtMillis = c.getLongOrNull(7),
                )
            }
        }
        return map
    }

    private fun Cursor.getStringOrNull(index: Int): String? =
        if (isNull(index)) null else getString(index)

    private fun Cursor.getLongOrNull(index: Int): Long? =
        if (isNull(index)) null else getLong(index)

    private fun Cursor.getIntOrNull(index: Int): Int? =
        if (isNull(index)) null else getInt(index)
}
