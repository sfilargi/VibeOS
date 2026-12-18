/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal const val COVER_THUMB_MAX_PX = 160
internal const val COVER_TILE_MAX_PX = 540
internal const val COVER_FULL_MAX_PX = 960

private object CoverBitmapCache {
    // 16 MiB bounded cover cache (keys include target size bucket).
    private const val MAX_KB = 16 * 1024

    private val cache = object : LruCache<String, Bitmap>(MAX_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }
}

/**
 * Maps a [CoverPlate] deterministically to one of the VibeOS v5 cream artwork tile tints
 * used across `MusicLibrary`, `MusicAlbum`, `PodHome`, and `PodEpisode`.
 */
internal fun coverTintFor(plate: CoverPlate): Float = when (plate) {
    CoverPlate.FieldNotes -> 0.22f
    CoverPlate.Rain -> 0.12f
    CoverPlate.BlueHour -> 0.30f
    CoverPlate.LowLight -> 0.08f
    CoverPlate.Arbour -> 0.24f
    CoverPlate.River -> 0.18f
    CoverPlate.Snow -> 0.20f
}

@Composable
internal fun rememberCoverBitmap(
    coverPath: String?,
    fallbackAudioPath: String?,
    maxPx: Int,
): ImageBitmap? {
    val cacheKey = remember(coverPath, fallbackAudioPath, maxPx) {
        val primary = coverPath?.takeIf { it.isNotBlank() }
        val fallback = fallbackAudioPath?.takeIf { it.isNotBlank() }
        if (primary == null && fallback == null) null else "$maxPx|${primary.orEmpty()}|${fallback.orEmpty()}"
    }
    var image by remember(cacheKey) {
        mutableStateOf(cacheKey?.let { CoverBitmapCache.get(it)?.asImageBitmap() })
    }
    LaunchedEffect(cacheKey) {
        if (cacheKey == null || image != null) return@LaunchedEffect
        val decoded = withContext(Dispatchers.IO) {
            decodeDownsampledCover(coverPath, fallbackAudioPath, maxPx)
        }
        if (decoded != null) {
            CoverBitmapCache.put(cacheKey, decoded)
            image = decoded.asImageBitmap()
        }
    }
    return image
}

private fun decodeDownsampledCover(
    coverPath: String?,
    fallbackAudioPath: String?,
    maxPx: Int,
): Bitmap? {
    if (!coverPath.isNullOrBlank()) {
        val file = File(coverPath)
        if (file.isFile && file.canRead()) {
            val fromFile = decodeSampledFile(file.absolutePath, maxPx)
            if (fromFile != null) return fromFile
        }
    }
    if (!fallbackAudioPath.isNullOrBlank() && !fallbackAudioPath.startsWith("content://")) {
        val audioFile = File(fallbackAudioPath)
        if (audioFile.isFile) {
            val embedded = extractEmbeddedCover(audioFile.absolutePath, maxPx)
            if (embedded != null) return embedded
        }
    }
    return null
}

private fun decodeSampledFile(path: String, maxPx: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    val opts = BitmapFactory.Options().apply {
        inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxPx)
    }
    BitmapFactory.decodeFile(path, opts)
}.getOrNull()

private fun extractEmbeddedCover(audioPath: String, maxPx: Int): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(audioPath)
        val art = retriever.embeddedPicture ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(art, 0, art.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxPx)
        }
        BitmapFactory.decodeByteArray(art, 0, art.size, opts)
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

private fun computeInSampleSize(width: Int, height: Int, maxPx: Int): Int {
    var sample = 1
    while (width / (sample * 2) >= maxPx && height / (sample * 2) >= maxPx) {
        sample *= 2
    }
    return sample.coerceAtLeast(1)
}
