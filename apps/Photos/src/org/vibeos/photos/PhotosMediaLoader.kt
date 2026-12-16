/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.Rams

/**
 * In-memory bitmap cache and async decoder for MediaStore photos and video first frames.
 * Zero network access, zero third-party image libraries.
 */
object PhotosMediaLoader {

    private const val THUMB_PX = 320
    private const val FULL_MAX_PX = 1600

    private val cache: LruCache<String, ImageBitmap> = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceIn(8 * 1024, 64 * 1024),
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return PhotosFormatting.bitmapCacheSizeKiB(value.width, value.height)
        }
    }

    fun clearCache() {
        cache.evictAll()
    }

    suspend fun loadBitmap(
        context: Context,
        item: MediaItem,
        isThumbnail: Boolean,
    ): ImageBitmap? {
        val key = "${if (isThumbnail) "t" else "f"}:${item.contentUri}"
        cache.get(key)?.let { return it }

        val decoded = withContext(Dispatchers.IO) {
            decode(context.applicationContext, item, isThumbnail)
        } ?: return null

        val imageBitmap = decoded.asImageBitmap()
        cache.put(key, imageBitmap)
        return imageBitmap
    }

    private fun decode(context: Context, item: MediaItem, isThumbnail: Boolean): Bitmap? {
        val uri = Uri.parse(item.contentUri)
        if (isThumbnail) {
            try {
                return context.contentResolver.loadThumbnail(uri, Size(THUMB_PX, THUMB_PX), null)
            } catch (_: Throwable) {
                // Fall through to manual decode below.
            }
        }
        return if (item.isVideo) {
            decodeVideoFirstFrame(context, uri, if (isThumbnail) THUMB_PX else FULL_MAX_PX)
        } else {
            decodeImage(context, uri, if (isThumbnail) THUMB_PX else FULL_MAX_PX)
        }
    }

    private fun decodeImage(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        return try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                if (w > maxDim || h > maxDim) {
                    val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
                    decoder.setTargetSize(
                        (w * scale).toInt().coerceAtLeast(1),
                        (h * scale).toInt().coerceAtLeast(1),
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeVideoFirstFrame(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.getScaledFrameAtTime(
                0L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                maxDim,
                maxDim,
            ) ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (_: Throwable) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }
}

/**
 * Default production renderer for a photo or paused video first-frame.
 * Renders a flat [Rams.LightTone] plate while decoding (zero spinners per DESIGN-RULES.md).
 */
@Composable
fun MediaStoreImage(
    item: MediaItem,
    isThumbnail: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var bitmap by remember(item.contentUri, isThumbnail) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(item.contentUri, isThumbnail) {
        bitmap = PhotosMediaLoader.loadBitmap(context, item, isThumbnail)
    }

    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = item.displayName.ifEmpty { if (item.isVideo) "Video" else "Photo" },
            contentScale = if (isThumbnail) ContentScale.Crop else ContentScale.Fit,
            modifier = modifier,
        )
    } else {
        Box(modifier.background(Rams.LightTone))
    }
}
