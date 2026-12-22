/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.HaloSize
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.theme.vibeTopExtraInsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/** Source backing the built-in viewer: either a local storage file or a `content://` URI. */
sealed class ViewerSource {
    data class LocalFile(val file: File) : ViewerSource()
    data class ContentUri(val uri: Uri) : ViewerSource()
}

/**
 * Built-in v5 VibeFiles viewer for files that report `"Opens in Files"` (PDF via [PdfRenderer],
 * raster images via [ImageDecoder] with automatic EXIF orientation, and UTF-8 plain text).
 */
@Composable
fun FilesViewerScreen(
    file: File,
    displayName: String,
    viewerKind: InternalViewerKind,
    onBack: () -> Unit,
) {
    FilesViewerScreen(
        source = ViewerSource.LocalFile(file),
        displayName = displayName,
        viewerKind = viewerKind,
        backLabel = displayName,
        onBack = onBack,
    )
}

@Composable
fun FilesViewerScreen(
    source: ViewerSource,
    displayName: String,
    viewerKind: InternalViewerKind,
    backLabel: String = displayName,
    onBack: () -> Unit,
) {
    val d = VibeTheme.dimens
    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(vibeTopExtraInsets())
                .padding(
                    top = d.listTop,
                    start = d.pageMargin,
                    end = d.pageMargin,
                    bottom = d.listBottom,
                ),
        ) {
            when (viewerKind) {
                InternalViewerKind.Pdf -> PdfViewerBody(source = source, modifier = Modifier.weight(1f))
                InternalViewerKind.Image -> ImageViewerBody(
                    source = source,
                    displayName = displayName,
                    modifier = Modifier.weight(1f),
                )
                InternalViewerKind.Text -> TextViewerBody(source = source, modifier = Modifier.weight(1f))
            }
        }
        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(
                title = displayName,
                nav = HeaderNav.back(onBack, "Back to $backLabel"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        }
    }
}

private class PdfDocumentSession(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) {
    private val lock = Any()
    private var closed = false

    val pageCount: Int
        get() = synchronized(lock) {
            if (closed) 0 else renderer.pageCount
        }

    fun renderPage(pageIndex: Int): PdfRenderResult = synchronized(lock) {
        if (closed) return PdfRenderResult(null, 0, null)
        val count = renderer.pageCount
        if (count <= 0) {
            return PdfRenderResult(null, 0, "This document has no pages.")
        }
        val safeIndex = pageIndex.coerceIn(0, count - 1)
        return try {
            renderer.openPage(safeIndex).use { page ->
                val (targetWidth, targetHeight) = FilesFormatting.computePdfRenderSize(
                    pageWidth = page.width,
                    pageHeight = page.height,
                )
                val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(AndroidColor.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                PdfRenderResult(bitmap.asImageBitmap(), count, null)
            }
        } catch (_: Exception) {
            PdfRenderResult(null, count, "Could not open this PDF.")
        }
    }

    fun close() = synchronized(lock) {
        if (closed) return
        closed = true
        try {
            renderer.close()
        } catch (_: Exception) {
        }
        try {
            pfd.close()
        } catch (_: Exception) {
        }
    }
}

@Composable
private fun PdfViewerBody(
    source: ViewerSource,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var pageIndex by remember(source) { mutableIntStateOf(0) }
    var pageCount by remember(source) { mutableIntStateOf(0) }
    var pageBitmap by remember(source) { mutableStateOf<ImageBitmap?>(null) }
    var errorMessage by remember(source) { mutableStateOf<String?>(null) }
    var session by remember(source) { mutableStateOf<PdfDocumentSession?>(null) }

    DisposableEffect(source) {
        onDispose {
            val current = session
            session = null
            current?.close()
        }
    }

    LaunchedEffect(source) {
        val opened = withContext(Dispatchers.IO) {
            openPdfSession(context, source)
        }
        if (opened == null) {
            errorMessage = "Could not open this PDF."
        } else {
            val prev = session
            session = opened
            prev?.close()
            pageCount = opened.pageCount
            if (opened.pageCount <= 0) {
                errorMessage = "This document has no pages."
            }
        }
    }

    LaunchedEffect(session, pageIndex) {
        val activeSession = session ?: return@LaunchedEffect
        val result = withContext(Dispatchers.IO) {
            activeSession.renderPage(pageIndex)
        }
        pageBitmap = result.bitmap
        pageCount = result.pageCount
        errorMessage = result.error
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = pageBitmap
            when {
                errorMessage != null -> VibeText(errorMessage!!, VibeTheme.type.bodyMedium, alpha = VibeAlpha.Muted)
                bmp != null -> Image(
                    bitmap = bmp,
                    contentDescription = "Page ${pageIndex + 1} of $pageCount",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
                else -> VibeText("Opening document\u2026", VibeTheme.type.bodySmall, alpha = VibeAlpha.Muted)
            }
        }

        if (pageCount > 0) {
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .blackHalo(RoundedCornerShape(24.dp), blur = HaloSize.Default.blur, spread = HaloSize.Default.spread),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (pageCount > 1) {
                    val hasPrev = pageIndex > 0
                    PillButton(
                        text = "Previous",
                        onClick = if (hasPrev) ({ pageIndex -= 1 }) else null,
                    )
                }
                VibeText(
                    text = "Page ${pageIndex + 1} of $pageCount",
                    style = vibeTextStyle(14.sp, tabularNumbers = true),
                    alpha = VibeAlpha.Muted,
                )
                if (pageCount > 1) {
                    val hasNext = pageIndex < pageCount - 1
                    PillButton(
                        text = "Next",
                        onClick = if (hasNext) ({ pageIndex += 1 }) else null,
                        filled = hasNext,
                    )
                }
            }
        }
    }
}

@Composable
private fun ImageViewerBody(
    source: ViewerSource,
    displayName: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var bitmap by remember(source) { mutableStateOf<ImageBitmap?>(null) }
    var errorMessage by remember(source) { mutableStateOf<String?>(null) }

    LaunchedEffect(source) {
        val decoded = withContext(Dispatchers.IO) {
            decodeOrientedImage(context, source, maxDimension = 1600)
        }
        if (decoded != null) {
            bitmap = decoded.asImageBitmap()
        } else {
            errorMessage = "Could not open this image."
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        when {
            errorMessage != null -> VibeText(errorMessage!!, VibeTheme.type.bodyMedium, alpha = VibeAlpha.Muted)
            bmp != null -> Image(
                bitmap = bmp,
                contentDescription = displayName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            else -> VibeText("Opening image\u2026", VibeTheme.type.bodySmall, alpha = VibeAlpha.Muted)
        }
    }
}

@Composable
private fun TextViewerBody(
    source: ViewerSource,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var text by remember(source) { mutableStateOf<String?>(null) }
    var truncated by remember(source) { mutableStateOf(false) }
    var errorMessage by remember(source) { mutableStateOf<String?>(null) }

    LaunchedEffect(source) {
        val result = withContext(Dispatchers.IO) {
            readTextPreview(context, source, maxBytes = 256 * 1024)
        }
        if (result != null) {
            text = result.first
            truncated = result.second
        } else {
            errorMessage = "Could not open this file."
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .verticalScroll(rememberScrollState()),
    ) {
        when {
            errorMessage != null -> VibeText(errorMessage!!, VibeTheme.type.bodyMedium, alpha = VibeAlpha.Muted)
            text != null -> {
                if (text!!.isEmpty()) {
                    VibeText("Empty file.", VibeTheme.type.bodyMedium, alpha = VibeAlpha.Muted)
                } else {
                    VibeText(text!!, VibeTheme.type.bodySmall)
                }
                if (truncated) {
                    Spacer(Modifier.height(16.dp))
                    VibeText("Showing the first 256 KB.", VibeTheme.type.meta, alpha = VibeAlpha.Muted)
                }
            }
            else -> VibeText("Opening file\u2026", VibeTheme.type.bodySmall, alpha = VibeAlpha.Muted)
        }
    }
}

private data class PdfRenderResult(
    val bitmap: ImageBitmap?,
    val pageCount: Int,
    val error: String?,
)

private fun openPdfSession(context: Context, source: ViewerSource): PdfDocumentSession? {
    var pfd: ParcelFileDescriptor? = null
    return try {
        pfd = when (source) {
            is ViewerSource.LocalFile ->
                ParcelFileDescriptor.open(source.file, ParcelFileDescriptor.MODE_READ_ONLY)
            is ViewerSource.ContentUri ->
                context.contentResolver.openFileDescriptor(source.uri, "r")
        } ?: return null
        val renderer = PdfRenderer(pfd)
        PdfDocumentSession(pfd, renderer)
    } catch (_: Exception) {
        try {
            pfd?.close()
        } catch (_: Exception) {
        }
        null
    }
}

private fun decodeOrientedImage(
    context: Context,
    source: ViewerSource,
    maxDimension: Int,
): Bitmap? {
    return try {
        val decoderSource = when (source) {
            is ViewerSource.LocalFile -> ImageDecoder.createSource(source.file)
            is ViewerSource.ContentUri -> ImageDecoder.createSource(context.contentResolver, source.uri)
        }
        ImageDecoder.decodeBitmap(decoderSource) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            if (w > maxDimension || h > maxDimension) {
                val scale = maxDimension.toFloat() / maxOf(w, h).toFloat()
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

private fun readTextPreview(
    context: Context,
    source: ViewerSource,
    maxBytes: Int,
): Pair<String, Boolean>? {
    return try {
        val stream: InputStream = when (source) {
            is ViewerSource.LocalFile -> source.file.inputStream()
            is ViewerSource.ContentUri -> context.contentResolver.openInputStream(source.uri) ?: return null
        }
        stream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            var truncated = false
            while (true) {
                val remaining = (maxBytes + 1) - total
                val toRead = minOf(buf.size, remaining)
                val n = input.read(buf, 0, toRead)
                if (n <= 0) break
                if (total + n > maxBytes) {
                    val keep = maxBytes - total
                    if (keep > 0) out.write(buf, 0, keep)
                    truncated = true
                    break
                }
                out.write(buf, 0, n)
                total += n
            }
            String(out.toByteArray(), Charsets.UTF_8) to truncated
        }
    } catch (_: Exception) {
        null
    }
}
