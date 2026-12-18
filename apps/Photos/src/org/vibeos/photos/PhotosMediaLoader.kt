/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * High-resolution decoded region tile aligned to [displayRect] in normalized `[0..1]`
 * display-oriented image coordinates.
 */
data class DecodedPhotoRegion(
    val bitmap: ImageBitmap,
    val displayRect: PhotoZoomMath.NormalizedRect,
    val decodedScale: Float,
)

/**
 * In-memory bitmap cache and async decoder for MediaStore photos and video first frames,
 * plus on-demand high-resolution region decoding ([BitmapRegionDecoder] with EXIF orientation
 * and [ImageDecoder] fallback) when zoomed in.
 * Zero network access, zero third-party image libraries.
 */
object PhotosMediaLoader {

    private const val THUMB_PX = 320
    private const val FULL_MAX_PX = 1600
    private const val REGION_MAX_PX = 2048
    private const val FALLBACK_HIGH_RES_MAX_PX = 4096
    private const val REGION_DEBOUNCE_MS = 100L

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

    /**
     * Decodes [displayRect] (normalized `[0..1]` in EXIF-oriented display space) at high resolution
     * so zoomed photos remain sharp without decoding the entire multi-megapixel bitmap into RAM.
     */
    suspend fun loadRegionBitmap(
        context: Context,
        item: MediaItem,
        displayRect: PhotoZoomMath.NormalizedRect,
        decodedScale: Float,
        maxDim: Int = REGION_MAX_PX,
    ): DecodedPhotoRegion? {
        if (item.isVideo) return null
        val appContext = context.applicationContext
        val decoded = withContext(Dispatchers.IO) {
            val uri = Uri.parse(item.contentUri)
            decodeRegionWithBitmapRegionDecoder(appContext, uri, displayRect, maxDim)
                ?: decodeRegionWithImageDecoderFallback(appContext, uri, displayRect, maxDim)
        } ?: return null
        return DecodedPhotoRegion(
            bitmap = decoded.asImageBitmap(),
            displayRect = displayRect,
            decodedScale = decodedScale,
        )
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

    private fun readExifOrientation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Throwable) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun decodeRegionWithBitmapRegionDecoder(
        context: Context,
        uri: Uri,
        displayRect: PhotoZoomMath.NormalizedRect,
        maxDim: Int,
    ): Bitmap? {
        val orientation = readExifOrientation(context, uri)
        var decoder: BitmapRegionDecoder? = null
        return try {
            decoder = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapRegionDecoder.newInstance(stream)
            } ?: return null

            val rawW = decoder.width
            val rawH = decoder.height
            if (rawW <= 0 || rawH <= 0) return null
            // Skip region decode if the full source image is already smaller than the base decode.
            if (maxOf(rawW, rawH) <= FULL_MAX_PX) return null

            val rawRect = PhotoZoomMath.mapDisplayRectToRawPixels(displayRect, rawW, rawH, orientation)
            if (rawRect.width <= 0 || rawRect.height <= 0) return null

            val sampleSize = PhotoZoomMath.computeRegionSampleSize(rawRect.width, rawRect.height, maxDim)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawCrop = decoder.decodeRegion(
                Rect(rawRect.left, rawRect.top, rawRect.right, rawRect.bottom),
                opts,
            ) ?: return null

            applyExifOrientation(rawCrop, orientation)
        } catch (_: Throwable) {
            null
        } finally {
            try {
                decoder?.recycle()
            } catch (_: Throwable) {
            }
        }
    }

    private fun decodeRegionWithImageDecoderFallback(
        context: Context,
        uri: Uri,
        displayRect: PhotoZoomMath.NormalizedRect,
        maxDim: Int,
    ): Bitmap? {
        return try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val cropW = (displayRect.width * w).coerceAtLeast(1f)
                val cropH = (displayRect.height * h).coerceAtLeast(1f)
                val desiredScale = min(1f, maxDim.toFloat() / maxOf(cropW, cropH))
                val capScale = min(1f, FALLBACK_HIGH_RES_MAX_PX.toFloat() / maxOf(w, h).toFloat())
                val scale = min(desiredScale, capScale)
                val targetW = (w * scale).roundToInt().coerceAtLeast(1)
                val targetH = (h * scale).roundToInt().coerceAtLeast(1)
                if (targetW < w || targetH < h) {
                    decoder.setTargetSize(targetW, targetH)
                }
                val l = floor(displayRect.left * targetW).toInt().coerceIn(0, (targetW - 1).coerceAtLeast(0))
                val t = floor(displayRect.top * targetH).toInt().coerceIn(0, (targetH - 1).coerceAtLeast(0))
                val r = ceil(displayRect.right * targetW).toInt().coerceIn((l + 1).coerceAtMost(targetW), targetW)
                val b = ceil(displayRect.bottom * targetH).toInt().coerceIn((t + 1).coerceAtMost(targetH), targetH)
                decoder.crop = Rect(l, t, r, b)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) {
            bitmap.recycle()
        }
        return transformed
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

    internal const val REGION_DECODE_DEBOUNCE_MS = REGION_DEBOUNCE_MS
}

/**
 * Default production renderer for a photo or paused video first-frame.
 * Renders a flat dark-tint placeholder plate while decoding.
 * When zoomed in on a photo, overlays a high-resolution region decode aligned to the visible
 * viewport crop so fine details remain razor sharp.
 */
@Composable
fun MediaStoreImage(
    item: MediaItem,
    isThumbnail: Boolean,
    modifier: Modifier = Modifier,
    zoomTransform: PhotoZoomMath.ZoomTransform = LocalPhotoZoomTransform.current,
    viewportSizePx: IntSize = LocalPhotoViewportSize.current,
) {
    val context = LocalContext.current
    var bitmap by remember(item.contentUri, isThumbnail) { mutableStateOf<ImageBitmap?>(null) }
    var highResRegion by remember(item.contentUri, isThumbnail) {
        mutableStateOf<DecodedPhotoRegion?>(null)
    }

    LaunchedEffect(item.contentUri, isThumbnail) {
        bitmap = PhotosMediaLoader.loadBitmap(context, item, isThumbnail)
    }

    val wantRegion = !isThumbnail &&
        !item.isVideo &&
        zoomTransform.scale >= PhotoZoomMath.REGION_DECODE_MIN_SCALE &&
        viewportSizePx.width > 1 &&
        viewportSizePx.height > 1

    LaunchedEffect(
        item.contentUri,
        wantRegion,
        zoomTransform.scale,
        zoomTransform.offsetX,
        zoomTransform.offsetY,
        viewportSizePx,
    ) {
        if (!wantRegion) {
            highResRegion = null
            return@LaunchedEffect
        }
        val visibleNoPad = PhotoZoomMath.visibleNormalizedRect(
            transform = zoomTransform,
            viewportWidth = viewportSizePx.width.toFloat(),
            viewportHeight = viewportSizePx.height.toFloat(),
            paddingFraction = 0f,
        )
        val existing = highResRegion
        if (!PhotoZoomMath.shouldRedecodeRegion(
                visible = visibleNoPad,
                cached = existing?.displayRect,
                currentScale = zoomTransform.scale,
                cachedScale = existing?.decodedScale ?: 0f,
            )
        ) {
            return@LaunchedEffect
        }
        delay(PhotosMediaLoader.REGION_DECODE_DEBOUNCE_MS)
        val padded = PhotoZoomMath.visibleNormalizedRect(
            transform = zoomTransform,
            viewportWidth = viewportSizePx.width.toFloat(),
            viewportHeight = viewportSizePx.height.toFloat(),
        )
        val region = PhotosMediaLoader.loadRegionBitmap(
            context = context,
            item = item,
            displayRect = padded,
            decodedScale = zoomTransform.scale,
        )
        if (region != null) {
            highResRegion = region
        }
    }

    val loaded = bitmap
    if (loaded != null) {
        val region = highResRegion
        if (region == null) {
            Image(
                bitmap = loaded,
                contentDescription = item.displayName.ifEmpty { if (item.isVideo) "Video" else "Photo" },
                contentScale = if (isThumbnail) ContentScale.Crop else ContentScale.Fit,
                modifier = modifier,
            )
        } else {
            Box(modifier) {
                Image(
                    bitmap = loaded,
                    contentDescription = item.displayName.ifEmpty { "Photo" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                Canvas(Modifier.fillMaxSize()) {
                    val imgW = loaded.width.toFloat().coerceAtLeast(1f)
                    val imgH = loaded.height.toFloat().coerceAtLeast(1f)
                    val fitScale = min(size.width / imgW, size.height / imgH)
                    val fitW = imgW * fitScale
                    val fitH = imgH * fitScale
                    val fitLeft = (size.width - fitW) * 0.5f
                    val fitTop = (size.height - fitH) * 0.5f

                    val dstX = (fitLeft + region.displayRect.left * fitW).roundToInt()
                    val dstY = (fitTop + region.displayRect.top * fitH).roundToInt()
                    val dstW = (region.displayRect.width * fitW).roundToInt().coerceAtLeast(1)
                    val dstH = (region.displayRect.height * fitH).roundToInt().coerceAtLeast(1)
                    drawImage(
                        image = region.bitmap,
                        dstOffset = IntOffset(dstX, dstY),
                        dstSize = IntSize(dstW, dstH),
                        filterQuality = FilterQuality.High,
                    )
                }
            }
        }
    } else {
        Box(modifier.background(VibeTheme.colors.content.copy(alpha = VibeAlpha.Tint)))
    }
}
