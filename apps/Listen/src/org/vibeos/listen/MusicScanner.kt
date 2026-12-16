/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.util.Locale

/**
 * Scans `/storage/emulated/0/Music` into alphabetical [Album]s with their tracks,
 * reading audio metadata via [MediaMetadataRetriever] and looking for folder artwork
 * (`cover.jpg`, `folder.jpg`, `album.jpg`, `cover.png`, `folder.png`).
 */
object MusicScanner {
    private val audioExtensions = setOf("mp3", "flac", "ogg", "opus", "m4a", "wav", "aac")
    private val coverFileNames = listOf(
        "cover.jpg",
        "cover.jpeg",
        "cover.png",
        "folder.jpg",
        "folder.jpeg",
        "folder.png",
        "album.jpg",
        "album.png",
    )

    fun defaultMusicRoot(): File =
        File(Environment.getExternalStorageDirectory(), Environment.DIRECTORY_MUSIC)

    fun resolveMediaStoreUris(context: Context, filePaths: Collection<String>): List<Uri> {
        val wanted = filePaths.mapNotNull { path ->
            val trimmed = path.trim()
            if (trimmed.isEmpty()) null else trimmed
        }.toSet()
        if (wanted.isEmpty()) return emptyList()
        val uris = mutableListOf<Uri>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATA),
                null,
                null,
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                if (idIdx < 0 || dataIdx < 0) return@use
                while (cursor.moveToNext()) {
                    val data = cursor.getString(dataIdx) ?: continue
                    if (data in wanted) {
                        val id = cursor.getLong(idIdx)
                        uris.add(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id))
                    }
                }
            }
        }
        return uris
    }

    fun scan(musicRoot: File = defaultMusicRoot()): List<Album> {
        if (!musicRoot.exists() || !musicRoot.isDirectory) return emptyList()
        val filesByDir = linkedMapOf<File, MutableList<File>>()
        collectAudioFiles(musicRoot, filesByDir)

        val albums = mutableListOf<Album>()
        for ((dir, audioFiles) in filesByDir) {
            if (audioFiles.isEmpty()) continue
            val sortedFiles = audioFiles.sortedBy { it.name.lowercase(Locale.ROOT) }
            val albumId = dir.absolutePath
            var albumTitle = dir.name.ifBlank { "Music" }
            var albumArtist = ""
            var albumYear: Int? = null
            val coverFile = findFolderCover(dir)

            val tracks = sortedFiles.mapIndexed { idx, file ->
                val meta = readTrackMetadata(file, idx + 1)
                if (idx == 0) {
                    if (!meta.album.isNullOrBlank()) albumTitle = meta.album
                    if (!meta.artist.isNullOrBlank()) albumArtist = meta.artist
                    if (meta.year != null) albumYear = meta.year
                } else {
                    if (albumArtist.isBlank() && !meta.artist.isNullOrBlank()) albumArtist = meta.artist
                    if (albumYear == null && meta.year != null) albumYear = meta.year
                }
                Track(
                    id = file.absolutePath,
                    albumId = albumId,
                    title = meta.title,
                    trackNumber = meta.trackNumber,
                    durationSeconds = meta.durationSeconds,
                    filePath = file.absolutePath,
                )
            }.sortedWith(compareBy<Track> { it.trackNumber }.thenBy { it.title.lowercase(Locale.ROOT) })

            albums.add(
                Album(
                    id = albumId,
                    title = albumTitle,
                    artist = albumArtist.ifBlank { dir.parentFile?.takeIf { it != musicRoot }?.name ?: "Unknown artist" },
                    year = albumYear,
                    folderPath = dir.absolutePath,
                    coverPath = coverFile?.absolutePath,
                    coverPlate = CoverPlate.forKey(albumTitle),
                    playOn = true,
                    tracks = tracks,
                ),
            )
        }
        return albums.sortedBy { it.title.lowercase(Locale.ROOT) }
    }

    private fun collectAudioFiles(dir: File, out: MutableMap<File, MutableList<File>>) {
        val entries = dir.listFiles() ?: return
        for (entry in entries) {
            if (entry.name.startsWith(".")) continue
            if (entry.isDirectory) {
                collectAudioFiles(entry, out)
            } else if (entry.isFile && isAudioFile(entry)) {
                out.getOrPut(dir) { mutableListOf() }.add(entry)
            }
        }
    }

    private fun isAudioFile(file: File): Boolean {
        val ext = file.extension.lowercase(Locale.ROOT)
        return ext in audioExtensions
    }

    private fun findFolderCover(dir: File): File? {
        val files = dir.listFiles() ?: return null
        val byLower = files.associateBy { it.name.lowercase(Locale.ROOT) }
        for (candidate in coverFileNames) {
            val match = byLower[candidate]
            if (match != null && match.isFile) return match
        }
        return null
    }

    private data class TrackMeta(
        val title: String,
        val album: String?,
        val artist: String?,
        val year: Int?,
        val trackNumber: Int,
        val durationSeconds: Int,
    )

    private fun readTrackMetadata(file: File, fallbackTrackNumber: Int): TrackMeta {
        val fallbackTitle = file.nameWithoutExtension
            .replace(Regex("^\\d+[\\s._-]+"), "")
            .ifBlank { file.nameWithoutExtension }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackTitle
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()?.takeIf { it.isNotEmpty() }
            val artist = (
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                )?.trim()?.takeIf { it.isNotEmpty() }
            val yearRaw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
            val year = yearRaw?.trim()?.take(4)?.toIntOrNull()?.takeIf { it in 1900..2100 }
            val trackRaw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
            val trackNum = trackRaw?.substringBefore('/')?.trim()?.toIntOrNull() ?: fallbackTrackNumber
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            TrackMeta(
                title = title,
                album = album,
                artist = artist,
                year = year,
                trackNumber = trackNum,
                durationSeconds = (durationMs / 1000L).toInt().coerceAtLeast(0),
            )
        } catch (_: Exception) {
            TrackMeta(
                title = fallbackTitle,
                album = null,
                artist = null,
                year = null,
                trackNumber = fallbackTrackNumber,
                durationSeconds = 0,
            )
        } finally {
            runCatching { retriever.release() }
        }
    }
}
