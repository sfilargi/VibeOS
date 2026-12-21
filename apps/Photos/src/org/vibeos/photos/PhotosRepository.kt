/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import java.io.File

/**
 * Abstraction over MediaStore for VibePhotos so host Robolectric tests can substitute a fake
 * or exercise MediaStore queries cleanly.
 */
interface PhotosDataSource {
    fun loadActiveMedia(): List<MediaItem>
    fun loadTrashedMedia(): List<MediaItem>
    fun loadSingleUri(uri: Uri): MediaItem?
    fun readLensLabel(item: MediaItem): String?
    fun setFavorite(item: MediaItem, favorite: Boolean): Boolean = false
    fun trashItems(items: List<MediaItem>, nowMillis: Long = System.currentTimeMillis()): Boolean
    fun restoreItem(item: MediaItem): Boolean
    fun eraseItems(items: List<MediaItem>): Boolean
    fun loadLatestVideoResume(validIds: Set<Long>): VideoResumeState? = null
    fun saveVideoResume(itemId: Long, positionSeconds: Int, durationSeconds: Int) {}
    fun close() {}
}

/**
 * Production MediaStore-backed repository for VibePhotos (`ROLE_SYSTEM_GALLERY`).
 *
 * Uses `MediaStore.MediaColumns.IS_TRASHED` for 1-step soft Delete and `Put back`, and
 * `ContentResolver.delete` for 2-step permanent Erase. Because `ROLE_SYSTEM_GALLERY` grants
 * `write_media_images` and `write_media_video` app-ops, these writes proceed without extra
 * OS confirmation dialogs. Deleted items follow Android MediaProvider's 30-day trash expiry.
 */
class MediaStorePhotosRepository(
    context: Context,
) : PhotosDataSource {

    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val deletedMeta = PhotosDeletedMetaStore(appContext)
    private val playbackPrefs = run {
        org.vibeos.design.StorageMigrations.migrateSharedPreferences(
            appContext,
            LEGACY_PREFS_VIDEO_RESUME,
            PREFS_VIDEO_RESUME,
        )
        appContext.getSharedPreferences(PREFS_VIDEO_RESUME, Context.MODE_PRIVATE)
    }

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
        return queryFiles(args, isTrashed = false, deletedMetaMap = emptyMap()) ?: emptyList()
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
        val trashed = queryFiles(args, isTrashed = true, deletedMetaMap = metaMap) ?: return emptyList()
        // Prune metadata rows for items that have expired or been removed outside Photos.
        if (metaMap.isNotEmpty()) {
            val presentIds = trashed.mapTo(HashSet(trashed.size)) { it.id }
            val staleIds = metaMap.keys.filter { it !in presentIds }
            if (staleIds.isNotEmpty()) {
                deletedMeta.remove(staleIds)
            }
        }
        return trashed.sortedWith(
            compareByDescending<MediaItem> { it.deletedAtMillis ?: it.takenAtMillis }
                .thenByDescending { it.id },
        )
    }

    override fun loadSingleUri(uri: Uri): MediaItem? {
        // Only query MediaStore columns directly when the URI belongs to MediaStore.
        val isMediaStoreUri = uri.scheme == ContentResolver.SCHEME_CONTENT &&
            uri.authority == MediaStore.AUTHORITY
        if (isMediaStoreUri) {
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
                        val rawWidth = cursor.getIntOrZero(MediaStore.MediaColumns.WIDTH)
                        val rawHeight = cursor.getIntOrZero(MediaStore.MediaColumns.HEIGHT)
                        val orientation = cursor.getIntOrZero(MediaStore.MediaColumns.ORIENTATION)
                        val (width, height) = PhotosFormatting.orientedDimensions(
                            rawWidth,
                            rawHeight,
                            orientation,
                        )
                        val trashed = cursor.getIntOrZero(MediaStore.MediaColumns.IS_TRASHED) == 1
                        val bucketId = cursor.getStringOrEmpty(MediaStore.MediaColumns.BUCKET_ID)
                        val bucketName = cursor.getStringOrEmpty(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                        val isFavorite = cursor.getIntOrZero(MediaStore.MediaColumns.IS_FAVORITE) == 1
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
                            bucketId = bucketId,
                            bucketName = bucketName,
                            isFavorite = isFavorite,
                        )
                        return item.copy(lensLabel = if (!isVideo) readLensLabel(item) else null)
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Direct MediaStore query failed for $uri, falling back", t)
            }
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
                val rawWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                val rawHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0
                val (w, h) = PhotosFormatting.orientedDimensions(rawWidth, rawHeight, rotation)
                width = w
                height = h
            } catch (_: Throwable) {
            } finally {
                try {
                    retriever.release()
                } catch (_: Throwable) {
                }
            }
        } else {
            val (w, h) = readExternalImageDimensions(uri)
            width = w
            height = h
        }
        val syntheticId = -((uri.toString().hashCode().toLong() and 0x7FFF_FFFFL) + 1L)
        val item = MediaItem(
            id = syntheticId,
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

    override fun setFavorite(item: MediaItem, favorite: Boolean): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_FAVORITE, if (favorite) 1 else 0)
        }
        return try {
            resolver.update(Uri.parse(item.contentUri), values, null) > 0
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to update favorite for ${item.contentUri}", t)
            false
        }
    }

    override fun loadLatestVideoResume(validIds: Set<Long>): VideoResumeState? {
        val id = playbackPrefs.getLong(KEY_RESUME_ID, -1L)
        if (id < 0L || id !in validIds) return null
        val pos = playbackPrefs.getInt(KEY_RESUME_POS, 0)
        val dur = playbackPrefs.getInt(KEY_RESUME_DUR, 0)
        if (dur <= 0 || pos <= 0 || pos >= dur) return null
        return VideoResumeState(itemId = id, positionSeconds = pos, durationSeconds = dur)
    }

    override fun saveVideoResume(itemId: Long, positionSeconds: Int, durationSeconds: Int) {
        if (itemId < 0L || durationSeconds <= 0) return
        if (positionSeconds <= 0 || positionSeconds >= durationSeconds - 2) {
            if (playbackPrefs.getLong(KEY_RESUME_ID, -1L) == itemId) {
                playbackPrefs.edit().clear().apply()
            }
            return
        }
        playbackPrefs.edit()
            .putLong(KEY_RESUME_ID, itemId)
            .putInt(KEY_RESUME_POS, positionSeconds)
            .putInt(KEY_RESUME_DUR, durationSeconds)
            .apply()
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

    override fun close() {
        deletedMeta.close()
    }

    private fun readExternalImageDimensions(uri: Uri): Pair<Int, Int> {
        var rawW = 0
        var rawH = 0
        var orientationDeg = 0
        try {
            resolver.openInputStream(uri)?.use { stream ->
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(stream, null, opts)
                rawW = opts.outWidth.coerceAtLeast(0)
                rawH = opts.outHeight.coerceAtLeast(0)
            }
        } catch (_: Throwable) {
        }
        try {
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                orientationDeg = when (
                    exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90,
                    ExifInterface.ORIENTATION_TRANSPOSE -> 90
                    ExifInterface.ORIENTATION_ROTATE_270,
                    ExifInterface.ORIENTATION_TRANSVERSE -> 270
                    else -> 0
                }
            }
        } catch (_: Throwable) {
        }
        return PhotosFormatting.orientedDimensions(rawW, rawH, orientationDeg)
    }

    private fun queryFiles(
        args: Bundle,
        isTrashed: Boolean,
        deletedMetaMap: Map<Long, Long>,
    ): List<MediaItem>? {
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
                val orientationCol = cursor.getColumnIndex(MediaStore.MediaColumns.ORIENTATION)
                val dateModifiedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val bucketIdCol = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val favoriteCol = cursor.getColumnIndex(MediaStore.MediaColumns.IS_FAVORITE)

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
                    val rawWidth = if (widthCol >= 0) cursor.getInt(widthCol) else 0
                    val rawHeight = if (heightCol >= 0) cursor.getInt(heightCol) else 0
                    val orientation = if (orientationCol >= 0) cursor.getInt(orientationCol) else 0
                    val (width, height) = PhotosFormatting.orientedDimensions(
                        rawWidth,
                        rawHeight,
                        orientation,
                    )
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
                        width = width,
                        height = height,
                        isTrashed = isTrashed,
                        deletedAtMillis = deletedAt,
                        bucketId = if (bucketIdCol >= 0) cursor.getString(bucketIdCol).orEmpty() else "",
                        bucketName = if (bucketNameCol >= 0) cursor.getString(bucketNameCol).orEmpty() else "",
                        isFavorite = favoriteCol >= 0 && !cursor.isNull(favoriteCol) && cursor.getInt(favoriteCol) == 1,
                    )
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to query MediaStore (trashed=$isTrashed)", t)
            return null
        }
        return result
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
        private const val TAG = "VibePhotosRepo"
        const val PREFS_VIDEO_RESUME = "vibe_photos_video_resume"
        // Legacy r36 SharedPreferences name migrated once to PREFS_VIDEO_RESUME on first read.
        const val LEGACY_PREFS_VIDEO_RESUME = "rams_photos_video_resume"
        private const val KEY_RESUME_ID = "item_id"
        private const val KEY_RESUME_POS = "position_sec"
        private const val KEY_RESUME_DUR = "duration_sec"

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
            MediaStore.MediaColumns.ORIENTATION,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.IS_FAVORITE,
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
            MediaStore.MediaColumns.ORIENTATION,
            MediaStore.MediaColumns.IS_TRASHED,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.IS_FAVORITE,
        )
    }
}
