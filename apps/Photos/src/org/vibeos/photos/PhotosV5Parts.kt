/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.LaunchedEffect
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.ScaleSlider
import com.vibeos.ui.components.SegmentedTabs
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.snapBorderWidth
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Shared VibeOS v5 building blocks for Photos and Videos, ported from handover
 * `GalleryFilesParts.kt` and `MediaParts.kt` with CSS border-width snapping (`snapBorderWidth`).
 */

/** Top-level tab selection in the floating Photos bottom bar. */
enum class PhotosSectionTab(val label: String) {
    Photos("Photos"),
    Albums("Albums"),
    Search("Search"),
}

/**
 * CSS grid of [columns] equal-width cells ([spacing] between columns, [rowSpacing] between rows).
 * A short last row keeps its cells at the same width.
 */
@Composable
internal fun <T> PhotosEqualGrid(
    items: List<T>,
    columns: Int,
    spacing: Dp,
    modifier: Modifier = Modifier,
    rowSpacing: Dp = spacing,
    cell: @Composable (T) -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(rowSpacing),
    ) {
        items.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                row.forEach { item -> Box(Modifier.weight(1f)) { cell(item) } }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Draws a CSS-snapped `1.5 px` hairline border (`colors.line` by default) inside the box bounds
 * over the content (matching CSS `border: 1.5px solid rgba(244,236,219,0.35)` at 4 px on 3x DPR).
 */
@Composable
internal fun Modifier.vibeQuietBorder(
    shape: Shape,
    color: Color = VibeTheme.colors.line,
    width: Dp = VibeTheme.dimens.outline,
): Modifier = drawWithCache {
    val w = min(snapBorderWidth(width.toPx()), ceil(size.minDimension / 2f))
    val half = w / 2f
    val inset = Size(size.width - w, size.height - w)
    when (val outline = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rectangle -> onDrawWithContent {
            drawContent()
            drawRect(color, topLeft = Offset(half, half), size = inset, style = Stroke(w))
        }
        is Outline.Rounded -> {
            val rr = outline.roundRect
            val r = rr.topLeftCornerRadius
            val centre = CornerRadius((r.x - half).coerceAtLeast(0f), (r.y - half).coerceAtLeast(0f))
            onDrawWithContent {
                drawContent()
                drawRoundRect(
                    color = color,
                    topLeft = Offset(half, half),
                    size = inset,
                    cornerRadius = centre,
                    style = Stroke(w),
                )
            }
        }
        is Outline.Generic -> {
            val inner = Path().apply {
                addOutline(
                    shape.createOutline(
                        Size(size.width - 2f * w, size.height - 2f * w),
                        layoutDirection,
                        this@drawWithCache,
                    ),
                )
                translate(Offset(w, w))
            }
            val ring = Path.combine(PathOperation.Difference, outline.path, inner)
            onDrawWithContent {
                drawContent()
                drawPath(ring, color)
            }
        }
    }
}

/**
 * Framed media/artwork container matching handover `GalleryFilesArt` and `MediaArtwork`,
 * with CSS-snapped `1.5 dp` quiet outline (`rgba(244,236,219,0.35)`).
 */
@Composable
internal fun PhotosFramedBox(
    shape: Shape,
    modifier: Modifier = Modifier,
    outlined: Boolean = true,
    backgroundColor: Color = Color.Transparent,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .then(if (backgroundColor != Color.Transparent) Modifier.background(backgroundColor) else Modifier)
            .then(if (outlined) Modifier.vibeQuietBorder(shape) else Modifier),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Floating Photos bottom bar: Photos / Albums / Search, matching `PhotosGrid.dc.html`. */
@Composable
internal fun BoxScope.PhotosBottomTabs(
    selectedTab: PhotosSectionTab,
    onSelectTab: (PhotosSectionTab) -> Unit,
) {
    BottomFloating {
        BottomBar {
            SegmentedTabs(
                items = PhotosSectionTab.entries.map { it.label },
                selectedIndex = PhotosSectionTab.entries.indexOf(selectedTab),
                onSelect = { index -> onSelectTab(PhotosSectionTab.entries[index]) },
            )
        }
    }
}

/**
 * Outlined 48 dp v5 search pill wrapping [VibeTextField] with CSS border-box inset.
 */
@Composable
internal fun PhotosSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val state = rememberTextFieldState(initialText = query)
    LaunchedEffect(state.text) {
        val current = state.text.toString()
        if (current != query) onQueryChange(current)
    }
    LaunchedEffect(query) {
        if (state.text.toString() != query) {
            state.setTextAndPlaceCursorAtEnd(query)
        }
    }
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .vibeOutline(shape)
            .padding(cssBorderInset())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.Search, 18.dp)
        VibeTextField(
            state = state,
            placeholder = placeholder,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        if (query.isNotEmpty()) {
            CircleIconButton(
                icon = VibeIcons.Close,
                contentDescription = "Clear search",
                onClick = { onQueryChange("") },
                size = 32.dp,
                iconSize = 14.dp,
                outlined = false,
            )
        }
    }
}

/**
 * 12 dp tall outlined progress bar (radius 6 dp, CSS border-box 1.5 dp border + 2 dp padding)
 * with the orange watched portion (`VideoLibrary.dc.html`).
 */
@Composable
internal fun VideoProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(6.dp)
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(12.dp)
            .vibeOutline(shape)
            .padding(cssBorderInset() + 2.dp),
    ) {
        if (clamped > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .background(VibeTheme.colors.accent, shape),
            )
        }
    }
}

/** Playback ruler (`ScaleSlider` over `0..durationSeconds` with six time labels, `VideoPlayer.dc.html`). */
@Composable
internal fun VideoPositionRuler(
    positionSeconds: Int,
    durationSeconds: Int,
    onSeekSeconds: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeDuration = durationSeconds.coerceAtLeast(1)
    val safePos = positionSeconds.coerceIn(0, safeDuration)
    val labels = remember(safeDuration) {
        (0..5).map { PhotosFormatting.formatMediaTime((safeDuration * it) / 5) }
    }
    val elapsed = remember(safePos, safeDuration) {
        "${PhotosFormatting.formatMediaTime(safePos)} of ${PhotosFormatting.formatMediaTime(safeDuration)}"
    }
    ScaleSlider(
        value = safePos.toFloat(),
        onValueChange = { onSeekSeconds(it.roundToInt().coerceIn(0, safeDuration)) },
        labels = labels,
        contentDescription = "Position",
        valueText = elapsed,
        modifier = modifier,
        valueRange = 0f..safeDuration.toFloat(),
        labelWidth = 32.dp,
    )
}

/** 84 dp filled cream Play / Pause button in the middle of the video transport row. */
@Composable
internal fun VideoPlayButton(
    playing: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CircleIconButton(
        icon = if (playing) VibeIcons.Pause else VibeIcons.Play,
        contentDescription = if (playing) "Pause" else "Play",
        onClick = onToggle,
        modifier = modifier,
        size = 84.dp,
        iconSize = 28.dp,
        filled = true,
    )
}

/**
 * Real Android `VideoView`-backed player for `VideoPlayerScreen`.
 * Supports play/pause, explicit seek requests, playback speed (`PlaybackParams`), live position
 * polling, and lifecycle pause cleanup. Never autoplays unless [playing] is true.
 */
@Composable
internal fun InlineV5VideoPlayer(
    uriString: String,
    playing: Boolean,
    seekToSeconds: Int,
    seekVersion: Int,
    playbackSpeed: Float,
    onPositionChanged: (Int) -> Unit,
    onDurationKnown: (Int) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnPosition by rememberUpdatedState(onPositionChanged)
    val currentOnDuration by rememberUpdatedState(onDurationKnown)
    val currentOnFinished by rememberUpdatedState(onFinished)
    val lifecycleOwner = LocalLifecycleOwner.current

    key(uriString) {
        var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
        var mediaPlayerRef by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
        var prepared by remember { mutableStateOf(false) }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) {
                    try {
                        val posSec = (videoViewRef?.currentPosition ?: 0) / 1000
                        currentOnPosition(posSec)
                        videoViewRef?.pause()
                    } catch (_: Throwable) {
                    }
                    currentOnFinished()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                try {
                    videoViewRef?.stopPlayback()
                } catch (_: Throwable) {
                }
                mediaPlayerRef = null
                videoViewRef = null
            }
        }

        LaunchedEffect(prepared, playing) {
            val view = videoViewRef ?: return@LaunchedEffect
            if (!prepared) return@LaunchedEffect
            try {
                if (playing) {
                    if (!view.isPlaying) view.start()
                } else {
                    if (view.isPlaying) view.pause()
                }
            } catch (_: Throwable) {
            }
        }

        LaunchedEffect(prepared, seekVersion) {
            val view = videoViewRef ?: return@LaunchedEffect
            if (!prepared || seekVersion == 0) return@LaunchedEffect
            try {
                view.seekTo(seekToSeconds * 1000)
            } catch (_: Throwable) {
            }
        }

        LaunchedEffect(prepared, playbackSpeed) {
            val mp = mediaPlayerRef ?: return@LaunchedEffect
            if (!prepared) return@LaunchedEffect
            try {
                mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed)
            } catch (_: Throwable) {
            }
        }

        LaunchedEffect(prepared, playing) {
            if (!prepared || !playing) return@LaunchedEffect
            while (true) {
                val view = videoViewRef
                if (view != null) {
                    try {
                        currentOnPosition(view.currentPosition / 1000)
                    } catch (_: Throwable) {
                    }
                }
                delay(250L)
            }
        }

        AndroidView(
            modifier = modifier,
            factory = { context ->
                VideoView(context).apply {
                    videoViewRef = this
                    setVideoURI(Uri.parse(uriString))
                    setOnPreparedListener { mp ->
                        mediaPlayerRef = mp
                        mp.isLooping = false
                        val durSec = (mp.duration / 1000).coerceAtLeast(1)
                        currentOnDuration(durSec)
                        if (seekToSeconds > 0) {
                            seekTo(seekToSeconds * 1000)
                        }
                        try {
                            mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed)
                        } catch (_: Throwable) {
                        }
                        prepared = true
                        if (playing) start()
                    }
                    setOnCompletionListener { currentOnFinished() }
                    setOnErrorListener { _, _, _ ->
                        currentOnFinished()
                        true
                    }
                }
            },
            onRelease = { view ->
                try {
                    view.stopPlayback()
                } catch (_: Throwable) {
                }
                if (videoViewRef === view) {
                    videoViewRef = null
                    mediaPlayerRef = null
                }
            },
        )
    }
}
