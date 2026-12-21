/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Scoped-storage [MediaStore] helper for `DCIM/Camera` photo/video entries and latest-media
 * thumbnail loading.
 */
object CameraMediaStore {

    private const val TAG = "VibeOSCameraMedia"
    private val RELATIVE_PATH = "${Environment.DIRECTORY_DCIM}/Camera"

    data class LatestMedia(
        val uri: Uri,
        val mimeType: String,
    )

    fun createPhotoContentValues(): ContentValues {
        val displayName =
            "IMG_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
        return ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_PATH)
        }
    }

    fun createVideoContentValues(): ContentValues {
        val displayName =
            "VID_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4"
        return ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, RELATIVE_PATH)
        }
    }

    fun queryLatestMedia(context: Context): LatestMedia? {
        val cr = context.contentResolver
        val latestImage = queryLatestInCollection(
            cr,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.MIME_TYPE,
            "image/jpeg",
        )
        val latestVideo = queryLatestInCollection(
            cr,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.MIME_TYPE,
            "video/mp4",
        )
        return when {
            latestImage == null -> latestVideo?.first
            latestVideo == null -> latestImage.first
            latestVideo.second > latestImage.second -> latestVideo.first
            else -> latestImage.first
        }
    }

    private fun queryLatestInCollection(
        cr: ContentResolver,
        collection: Uri,
        idCol: String,
        dateCol: String,
        mimeCol: String,
        fallbackMime: String,
    ): Pair<LatestMedia, Long>? {
        val projection = arrayOf(idCol, dateCol, mimeCol)
        return try {
            cr.query(collection, projection, null, null, "$dateCol DESC")?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    val dateAdded = cursor.getLong(1)
                    val mime = cursor.getString(2)?.takeIf { it.isNotBlank() } ?: fallbackMime
                    LatestMedia(Uri.withAppendedPath(collection, id.toString()), mime) to dateAdded
                } else {
                    null
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to query latest media in $collection", e)
            null
        }
    }

    fun loadThumbnail(context: Context, uri: Uri, sizePx: Int = 168): Bitmap? = try {
        context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null)
    } catch (e: Throwable) {
        Log.w(TAG, "Failed to load thumbnail for $uri", e)
        null
    }
}
