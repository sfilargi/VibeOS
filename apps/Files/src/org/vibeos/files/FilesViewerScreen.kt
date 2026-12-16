/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import java.io.File

/**
 * Built-in RamsFiles viewer for files that report `"Opens in Files"` (PDF via [PdfRenderer],
 * raster images via [BitmapFactory], and UTF-8 plain text). Square corners on all shown media,
 * explicit Previous/Next page buttons (no hidden swipe gestures), and Paper surface throughout.
 */
@Composable
fun ColumnScope.FilesViewerContent(
    file: File,
    displayName: String,
    viewerKind: InternalViewerKind,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    Header(null, back = displayName, onBack = onBack, onClose = onClose)
    Name(displayName)
    Spacer(Modifier.height(12.dp))
    Hairline()
    Spacer(Modifier.height(16.dp))

    when (viewerKind) {
        InternalViewerKind.Pdf -> PdfViewerBody(file = file)
        InternalViewerKind.Image -> ImageViewerBody(file = file)
        InternalViewerKind.Text -> TextViewerBody(file = file)
    }
}

@Composable
private fun ColumnScope.PdfViewerBody(file: File) {
    var pageIndex by remember(file) { mutableIntStateOf(0) }
    var pageCount by remember(file) { mutableIntStateOf(0) }
    var pageBitmap by remember(file) { mutableStateOf<Bitmap?>(null) }
    var errorMessage by remember(file) { mutableStateOf<String?>(null) }

    DisposableEffect(file) {
        onDispose {
            pageBitmap?.recycle()
            pageBitmap = null
        }
    }

    LaunchedEffect(file, pageIndex) {
        val result = withContext(Dispatchers.IO) {
            renderPdfPage(file, pageIndex)
        }
        val old = pageBitmap
        pageBitmap = result.bitmap
        old?.recycle()
        pageCount = result.pageCount
        errorMessage = result.error
    }

    Box(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = pageBitmap
        when {
            errorMessage != null -> Label(errorMessage!!, size = 17.sp, color = Rams.QuietInk)
            bmp != null -> Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1} of $pageCount",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            else -> Label("Opening document…", size = 15.sp, color = Rams.QuietInk)
        }
    }

    Spacer(Modifier.height(12.dp))
    if (pageCount > 1) {
        val hasPrev = pageIndex > 0
        val hasNext = pageIndex < pageCount - 1
        PairRow(
            {
                HairlineButton(
                    "Previous",
                    onClick = { if (hasPrev) pageIndex -= 1 },
                    modifier = Modifier.width(Grid.Button),
                    color = if (hasPrev) Rams.Ink else Rams.QuietInk,
                )
            },
            {
                HairlineButton(
                    "Next",
                    onClick = { if (hasNext) pageIndex += 1 },
                    modifier = Modifier.width(Grid.Button),
                    color = if (hasNext) Rams.Ink else Rams.QuietInk,
                )
            },
        )
    }
    Footer {
        if (pageCount > 0) {
            Label(
                "Page ${pageIndex + 1} of $pageCount",
                size = 15.sp,
                color = Rams.QuietInk,
                tabular = true,
            )
        }
    }
}

@Composable
private fun ColumnScope.ImageViewerBody(file: File) {
    var bitmap by remember(file) { mutableStateOf<Bitmap?>(null) }
    var errorMessage by remember(file) { mutableStateOf<String?>(null) }

    DisposableEffect(file) {
        onDispose {
            bitmap?.recycle()
            bitmap = null
        }
    }

    LaunchedEffect(file) {
        val decoded = withContext(Dispatchers.IO) { decodeSampledBitmap(file, maxDimension = 1600) }
        if (decoded != null) {
            bitmap = decoded
        } else {
            errorMessage = "Could not open this image."
        }
    }

    Box(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        when {
            errorMessage != null -> Label(errorMessage!!, size = 17.sp, color = Rams.QuietInk)
            bmp != null -> Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = file.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            else -> Label("Opening image…", size = 15.sp, color = Rams.QuietInk)
        }
    }
    Footer {}
}

@Composable
private fun ColumnScope.TextViewerBody(file: File) {
    var text by remember(file) { mutableStateOf<String?>(null) }
    var truncated by remember(file) { mutableStateOf(false) }
    var errorMessage by remember(file) { mutableStateOf<String?>(null) }

    LaunchedEffect(file) {
        withContext(Dispatchers.IO) {
            try {
                val maxBytes = 256 * 1024
                val total = file.length()
                val isTruncated = total > maxBytes
                val bytes = file.inputStream().use { input ->
                    val buf = ByteArray(minOf(total, maxBytes.toLong()).toInt())
                    var read = 0
                    while (read < buf.size) {
                        val n = input.read(buf, read, buf.size - read)
                        if (n <= 0) break
                        read += n
                    }
                    if (read == buf.size) buf else buf.copyOf(read)
                }
                text = String(bytes, Charsets.UTF_8)
                truncated = isTruncated
            } catch (_: Exception) {
                errorMessage = "Could not open this file."
            }
        }
    }

    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .clipToBounds()
            .verticalScroll(rememberScrollState()),
    ) {
        when {
            errorMessage != null -> Label(errorMessage!!, size = 17.sp, color = Rams.QuietInk)
            text != null -> {
                if (text!!.isEmpty()) {
                    Label("Empty file.", size = 17.sp, color = Rams.QuietInk)
                } else {
                    Label(text!!, size = 15.sp, color = Rams.Ink)
                }
                if (truncated) {
                    Spacer(Modifier.height(16.dp))
                    Label("Showing the first 256 KB.", size = 13.sp, color = Rams.QuietInk)
                }
            }
            else -> Label("Opening file…", size = 15.sp, color = Rams.QuietInk)
        }
    }
    Footer {}
}

private data class PdfRenderResult(
    val bitmap: Bitmap?,
    val pageCount: Int,
    val error: String?,
)

private fun renderPdfPage(file: File, pageIndex: Int): PdfRenderResult {
    return try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) {
                    return PdfRenderResult(null, 0, "This document has no pages.")
                }
                val safeIndex = pageIndex.coerceIn(0, count - 1)
                renderer.openPage(safeIndex).use { page ->
                    val targetWidth = 1128 // 424dp - 48dp margins at 3x density
                    val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                    val targetHeight = (page.height * scale).toInt().coerceIn(1, 2400)
                    val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(AndroidColor.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    PdfRenderResult(bitmap, count, null)
                }
            }
        }
    } catch (_: Exception) {
        PdfRenderResult(null, 0, "Could not open this PDF.")
    }
}

private fun decodeSampledBitmap(file: File, maxDimension: Int): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    } catch (_: Exception) {
        null
    }
}
