/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import java.io.File

/**
 * Abstraction over MediaStore for RamsPhotos so host Robolectric tests can substitute a fake
 * or exercise MediaStore queries cleanly.
 */
interface PhotosDataSource {
    fun loadActiveMedia(): List<MediaItem>
    fun loadTrashedMedia(): List<MediaItem>
    fun loadSingleUri(uri: Uri): MediaItem?
    fun readLensLabel(item: MediaItem): String?
    fun trashItems(items: List<MediaItem>, nowMillis: Long = System.currentTimeMillis()): Boolean
    fun restoreItem(item: MediaItem): Boolean
    fun eraseItems(items: List<MediaItem>): Boolean
}

/**
 * Production MediaStore-backed repository for RamsPhotos (`ROLE_SYSTEM_GALLERY`).
 *
 * Uses `MediaStore.MediaColumns.IS_TRASHED` for 1-step soft Delete and `Put back`, and
 * `ContentResolver.delete` for 2-step permanent Erase. Because `ROLE_SYSTEM_GALLERY` grants
 * `write_media_images` and `write_media_video` app-ops, these writes proceed without extra
 * OS confirmation dialogs. On each load of trashed media, any item within 15 days of
 * MediaProvider's 30-day `DATE_EXPIRES` window has `IS_TRASHED = 1` refreshed so deleted
 * photos stay in Deleted until the person explicitly taps `Erase`.
 */
class MediaStorePhotosRepository(
    context: Context,
) : PhotosDataSource {

    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val deletedMeta = PhotosDeletedMetaStore(appContext)

    override fun loadActiveMedia(): List<MediaItem> {
        val args = Bundle().apply {
            putString(
                android.content.ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)",
            )
            putStringArray(
                android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                arrayOf(
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
                ),
            )
            putString(
                android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                "COALESCE(${MediaStore.MediaColumns.DATE_TAKEN}, ${MediaStore.MediaColumns.DATE_MODIFIED} * 1000) DESC, ${MediaStore.MediaColumns._ID} DESC",
            )
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_EXCLUDE)
        }
        return queryFiles(args, isTrashed = false, deletedMetaMap = emptyMap())
    }

    override fun loadTrashedMedia(): List<MediaItem> {
        val metaMap = deletedMeta.loadAll()
        val args = Bundle().apply {
            putString(
                android.content.ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)",
            )
            putStringArray(
                android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                arrayOf(
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
                ),
            )
            putString(
                android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC, ${MediaStore.MediaColumns._ID} DESC",
            )
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        val trashed = queryFiles(args, isTrashed = true, deletedMetaMap = metaMap)
        extendExpiryIfNeeded(trashed)
        return trashed.sortedWith(
            compareByDescending<MediaItem> { it.deletedAtMillis ?: it.takenAtMillis }
                .thenByDescending { it.id },
        )
    }

    override fun loadSingleUri(uri: Uri): MediaItem? {
        // First try querying as a MediaStore item directly.
        try {
            val args = Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
            }
            resolver.query(uri, SINGLE_PROJECTION, args, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else -1L
                    val name = cursor.getStringOrEmpty(MediaStore.MediaColumns.DISPLAY_NAME)
                    val mime = cursor.getStringOrEmpty(MediaStore.MediaColumns.MIME_TYPE)
                        .ifEmpty { resolver.getType(uri) ?: "image/jpeg" }
                    val isVideo = mime.startsWith("video/")
                    val taken = readTakenMillis(cursor)
                    val size = cursor.getLongOrZero(MediaStore.MediaColumns.SIZE)
                    val duration = cursor.getLongOrZero(MediaStore.MediaColumns.DURATION)
                    val width = cursor.getIntOrZero(MediaStore.MediaColumns.WIDTH)
                    val height = cursor.getIntOrZero(MediaStore.MediaColumns.HEIGHT)
                    val trashed = cursor.getIntOrZero(MediaStore.MediaColumns.IS_TRASHED) == 1
                    val item = MediaItem(
                        id = id,
                        contentUri = uri.toString(),
                        displayName = name,
                        mimeType = mime,
                        isVideo = isVideo,
                        takenAtMillis = taken,
                        sizeBytes = size,
                        durationMillis = duration,
                        width = width,
                        height = height,
                        isTrashed = trashed,
                    )
                    return item.copy(lensLabel = if (!isVideo) readLensLabel(item) else null)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Direct MediaStore query failed for $uri, falling back", t)
        }

        // Fallback for non-MediaStore content:// or file:// URIs.
        val mime = resolver.getType(uri) ?: guessMimeFromUri(uri)
        val isVideo = mime.startsWith("video/")
        var name = uri.lastPathSegment.orEmpty()
        var size = 0L
        var taken = System.currentTimeMillis()
        if (uri.scheme == "file") {
            val file = File(uri.path.orEmpty())
            if (file.exists()) {
                name = file.name
                size = file.length()
                taken = file.lastModified()
            }
        } else {
            try {
                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        name = c.getStringOrEmpty(OpenableColumns.DISPLAY_NAME).ifEmpty { name }
                        size = c.getLongOrZero(OpenableColumns.SIZE)
                    }
                }
            } catch (_: Throwable) {
            }
        }
        var duration = 0L
        var width = 0
        var height = 0
        if (isVideo) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(appContext, uri)
                duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0
            } catch (_: Throwable) {
            } finally {
                try {
                    retriever.release()
                } catch (_: Throwable) {
                }
            }
        }
        val item = MediaItem(
            id = uri.hashCode().toLong(),
            contentUri = uri.toString(),
            displayName = name,
            mimeType = mime,
            isVideo = isVideo,
            takenAtMillis = taken,
            sizeBytes = size,
            durationMillis = duration,
            width = width,
            height = height,
        )
        return item.copy(lensLabel = if (!isVideo) readLensLabel(item) else null)
    }

    override fun readLensLabel(item: MediaItem): String? {
        if (item.isVideo) return null
        val uri = Uri.parse(item.contentUri)
        return try {
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val focal35 = exif.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)
                    .takeIf { it > 0 }
                val focalMm = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
                    .takeIf { it > 0.0 }
                val lensModel = exif.getAttribute("LensModel")
                PhotosFormatting.inferLensLabel(
                    focalLength35mm = focal35,
                    focalLengthMm = focalMm,
                    lensModel = lensModel,
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    override fun trashItems(items: List<MediaItem>, nowMillis: Long): Boolean {
        if (items.isEmpty()) return true
        var allOk = true
        val trashedIds = mutableListOf<Long>()
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_TRASHED, 1)
        }
        val extras = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        }
        for (item in items) {
            try {
                val updated = resolver.update(Uri.parse(item.contentUri), values, extras)
                if (updated > 0) {
                    trashedIds += item.id
                } else {
                    allOk = false
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to trash ${item.contentUri}", t)
                allOk = false
            }
        }
        if (trashedIds.isNotEmpty()) {
            deletedMeta.recordDeleted(trashedIds, nowMillis)
        }
        return allOk
    }

    override fun restoreItem(item: MediaItem): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_TRASHED, 0)
        }
        val extras = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        }
        return try {
            val updated = resolver.update(Uri.parse(item.contentUri), values, extras)
            if (updated > 0) {
                deletedMeta.remove(listOf(item.id))
                true
            } else {
                false
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to restore ${item.contentUri}", t)
            false
        }
    }

    override fun eraseItems(items: List<MediaItem>): Boolean {
        if (items.isEmpty()) return true
        var allOk = true
        val erasedIds = mutableListOf<Long>()
        val extras = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        }
        for (item in items) {
            try {
                val deleted = resolver.delete(Uri.parse(item.contentUri), extras)
                if (deleted > 0) {
                    erasedIds += item.id
                } else {
                    allOk = false
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to erase ${item.contentUri}", t)
                allOk = false
            }
        }
        if (erasedIds.isNotEmpty()) {
            deletedMeta.remove(erasedIds)
        }
        return allOk
    }

    private fun queryFiles(
        args: Bundle,
        isTrashed: Boolean,
        deletedMetaMap: Map<Long, Long>,
    ): List<MediaItem> {
        val result = mutableListOf<MediaItem>()
        val filesUri = MediaStore.Files.getContentUri("external")
        try {
            resolver.query(filesUri, LIST_PROJECTION, args, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val mediaTypeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val durationCol = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
                val widthCol = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val dateModifiedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val mediaType = cursor.getInt(mediaTypeCol)
                    val isVideo = mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val baseUri = if (isVideo) {
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    } else {
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    }
                    val itemUri = ContentUris.withAppendedId(baseUri, id)
                    val takenMillis = readTakenMillis(cursor)
                    val modifiedMillis = if (dateModifiedCol >= 0) {
                        cursor.getLong(dateModifiedCol) * 1000L
                    } else {
                        takenMillis
                    }
                    val deletedAt = if (isTrashed) {
                        deletedMetaMap[id] ?: modifiedMillis
                    } else {
                        null
                    }
                    result += MediaItem(
                        id = id,
                        contentUri = itemUri.toString(),
                        displayName = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else "",
                        mimeType = if (mimeCol >= 0) {
                            cursor.getString(mimeCol).orEmpty()
                        } else {
                            if (isVideo) "video/mp4" else "image/jpeg"
                        },
                        isVideo = isVideo,
                        takenAtMillis = takenMillis,
                        sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L,
                        durationMillis = if (durationCol >= 0) cursor.getLong(durationCol) else 0L,
                        width = if (widthCol >= 0) cursor.getInt(widthCol) else 0,
                        height = if (heightCol >= 0) cursor.getInt(heightCol) else 0,
                        isTrashed = isTrashed,
                        deletedAtMillis = deletedAt,
                    )
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to query MediaStore (trashed=$isTrashed)", t)
        }
        return result
    }

    /**
     * Re-stamps `IS_TRASHED = 1` on trashed items so MediaProvider's 30-day auto-expiry window
     * is extended whenever Photos loads Deleted; items stay until the user explicitly taps Erase.
     */
    private fun extendExpiryIfNeeded(trashed: List<MediaItem>) {
        if (trashed.isEmpty()) return
        val refreshValues = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_TRASHED, 1)
        }
        val extras = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        }
        for (item in trashed) {
            try {
                resolver.update(Uri.parse(item.contentUri), refreshValues, extras)
            } catch (_: Throwable) {
                // Best-effort refresh; ignore if item was removed concurrently.
            }
        }
    }

    private fun readTakenMillis(cursor: Cursor): Long {
        val takenIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
        val taken = if (takenIdx >= 0 && !cursor.isNull(takenIdx)) cursor.getLong(takenIdx) else 0L
        if (taken > 0L) return taken
        val addedIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
        val added = if (addedIdx >= 0 && !cursor.isNull(addedIdx)) cursor.getLong(addedIdx) else 0L
        if (added > 0L) return added * 1000L
        val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
        val mod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
        return if (mod > 0L) mod * 1000L else System.currentTimeMillis()
    }

    private fun Cursor.getStringOrEmpty(column: String): String {
        val idx = getColumnIndex(column)
        return if (idx >= 0 && !isNull(idx)) getString(idx).orEmpty() else ""
    }

    private fun Cursor.getLongOrZero(column: String): Long {
        val idx = getColumnIndex(column)
        return if (idx >= 0 && !isNull(idx)) getLong(idx) else 0L
    }

    private fun Cursor.getIntOrZero(column: String): Int {
        val idx = getColumnIndex(column)
        return if (idx >= 0 && !isNull(idx)) getInt(idx) else 0
    }

    private fun guessMimeFromUri(uri: Uri): String {
        val lower = uri.toString().lowercase()
        return when {
            lower.endsWith(".mp4") || lower.endsWith(".mov") || lower.endsWith(".mkv") || lower.endsWith(".webm") -> "video/mp4"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".webp") -> "image/webp"
            else -> "image/jpeg"
        }
    }

    companion object {
        private const val TAG = "RamsPhotosRepo"

        private val LIST_PROJECTION = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
        )

        private val SINGLE_PROJECTION = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.IS_TRASHED,
        )
    }
}
