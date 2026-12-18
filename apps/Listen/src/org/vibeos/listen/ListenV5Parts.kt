/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.ScaleSlider
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.snapBorderWidth
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeight
import com.vibeos.ui.theme.vibeTextStyle
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.nextDown
import kotlin.math.roundToInt

/** Radii of the vinyl record's quiet grooves in the 100 x 100 viewBox (MusicNowPlaying.dc.html:26). */
private val VinylGrooves = listOf(40f, 33f, 26f, 19f)

/** Blink CSS `line-height: normal` alignment matching `com.vibeos.ui.theme.CssNormalLineHeight`. */
private val ListenCssNormalLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Bottom,
    trim = LineHeightStyle.Trim.None,
)

/**
 * Inter style with Blink-matched CSS `line-height: normal` (no explicit `line-height` in CSS).
 */
@Composable
internal fun listenNormalTextStyle(
    size: TextUnit,
    weight: FontWeight = FontWeight.Light,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    tabularNumbers: Boolean = false,
): TextStyle = vibeTextStyle(
    size = size,
    weight = weight,
    lineHeight = interNormalLineHeight(size),
    letterSpacing = letterSpacing,
    tabularNumbers = tabularNumbers,
).copy(lineHeightStyle = ListenCssNormalLineHeight)

/**
 * Inter style for a unitless CSS `line-height` multiplier (e.g. `1.45` on `15px`), rounded to
 * nearest device pixel the way Blink rounds `line-height`, with `nextDown()` guard so Android's
 * `ceil(lineHeightPx)` never overshoots by +1 px per line.
 */
@Composable
internal fun listenMultiplierTextStyle(
    size: TextUnit,
    multiplier: Float,
    weight: FontWeight = FontWeight.Light,
): TextStyle {
    val density = LocalDensity.current
    val lineHeight = with(density) {
        val targetPx = floor(size.toPx() * multiplier + 0.5f)
        var sp = targetPx.toSp()
        if (sp.toPx() > targetPx) {
            sp = sp.value.nextDown().sp
        }
        sp
    }
    return vibeTextStyle(size = size, weight = weight, lineHeight = lineHeight)
}

/**
 * Players' time format (`fmt` in `MusicNowPlaying.dc.html:66` & `PodEpisode.dc.html:66`):
 * minutes, colon, two-digit seconds (`"1:04"`, `"42:00"`).
 */
internal fun mediaTime(seconds: Double): String {
    val safe = seconds.coerceAtLeast(0.0)
    val m = floor(safe / 60.0).toInt()
    val s = floor(safe % 60.0).toInt()
    return "$m:" + s.toString().padStart(2, '0')
}

/**
 * Artwork tile matching `MediaParts.kt:120-138` and the v5 mockups (`MusicLibrary`, `MusicAlbum`,
 * `PodHome`, `PodEpisode`): cream tile at [tint] with a CSS-snapped 1.5 dp quiet outline
 * (`snapBorderWidth`, 4 px at 3x) painted over the background and behind children.
 *
 * When a real decoded cover image is available from [coverPath] or [fallbackAudioPath], displays
 * the cover bitmap clipped to [cornerRadius] inside the same quiet outline.
 */
@Composable
internal fun ListenArtwork(
    tint: Float,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    coverPath: String? = null,
    fallbackAudioPath: String? = null,
    decodeMaxPx: Int = COVER_TILE_MAX_PX,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val colors = VibeTheme.colors
    val outlineWidth = VibeTheme.dimens.outline
    val shape = RoundedCornerShape(cornerRadius)
    val bitmap = rememberCoverBitmap(coverPath, fallbackAudioPath, decodeMaxPx)

    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.content.copy(alpha = tint))
            .drawWithCache {
                val w = min(snapBorderWidth(outlineWidth.toPx()), ceil(size.minDimension / 2f))
                val half = w / 2f
                val inset = Size(size.width - w, size.height - w)
                val r = cornerRadius.toPx()
                val cr = CornerRadius((r - half).coerceAtLeast(0f), (r - half).coerceAtLeast(0f))
                onDrawBehind {
                    drawRoundRect(
                        color = colors.line,
                        topLeft = Offset(half, half),
                        size = inset,
                        cornerRadius = cr,
                        style = Stroke(w),
                    )
                }
            }
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            content()
        }
    }
}

/**
 * The vinyl record artwork (`MusicNowPlaying.dc.html:26`, `MusicNowPlayingScreen.kt:118-135`):
 * outer ring (r=48, 0.9), four quiet grooves (r=40, 33, 26, 19; 0.6 @ 0.35), cream label (r=10),
 * orange spindle (r=1.6) in a 100 x 100 viewBox. When [coverPath] or [fallbackAudioPath] decodes
 * to real cover art and [preferVinyl] is false, renders the real cover clipped to a circle with
 * the outer cream ring and orange spindle.
 */
@Composable
internal fun VinylAlbumArt(
    modifier: Modifier = Modifier,
    coverPath: String? = null,
    fallbackAudioPath: String? = null,
    preferVinyl: Boolean = false,
) {
    val colors = VibeTheme.colors
    val bitmap = if (preferVinyl) null else rememberCoverBitmap(coverPath, fallbackAudioPath, COVER_FULL_MAX_PX)
    if (bitmap != null) {
        Box(
            modifier = modifier
                .clip(CircleShape)
                .vibeOutline(CircleShape)
                .semantics { contentDescription = "Album art" },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else {
        Canvas(modifier.semantics { contentDescription = "Album art" }) {
            val u = size.width / 100f
            val center = Offset(50f * u, 50f * u)
            drawCircle(colors.content, radius = 48f * u, center = center, style = Stroke(width = 0.9f * u))
            VinylGrooves.forEach { r ->
                drawCircle(
                    color = colors.content.copy(alpha = VibeAlpha.Line),
                    radius = r * u,
                    center = center,
                    style = Stroke(width = 0.6f * u),
                )
            }
            drawCircle(colors.content, radius = 10f * u, center = center)
            drawCircle(colors.accent, radius = 1.6f * u, center = center)
        }
    }
}

/**
 * Playback position ruler (`MediaParts.kt:86-99`): [ScaleSlider] over `0..duration` with six
 * formatted time labels (`0:00` .. end) and `32 dp` label width.
 */
@Composable
internal fun ListenPositionRuler(
    positionSeconds: Int,
    durationSeconds: Int,
    onSeek: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeLen = durationSeconds.coerceAtLeast(1)
    val safePos = positionSeconds.coerceIn(0, safeLen)
    val labels = remember(safeLen) { (0..5).map { mediaTime(safeLen * it / 5.0) } }
    val elapsed = remember(safePos, safeLen) {
        mediaTime(safePos.toDouble()) + " of " + mediaTime(safeLen.toDouble())
    }
    ScaleSlider(
        value = safePos.toFloat(),
        onValueChange = { onSeek(it.roundToInt()) },
        labels = labels,
        contentDescription = "Position",
        valueText = elapsed,
        modifier = modifier,
        valueRange = 0f..safeLen.toFloat(),
        labelWidth = 32.dp,
    )
}

/** The 84 dp filled cream Play / Pause button (`MediaParts.kt:103-113`). */
@Composable
internal fun ListenPlayButton(
    isPlaying: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CircleIconButton(
        icon = if (isPlaying) VibeIcons.Pause else VibeIcons.Play,
        contentDescription = if (isPlaying) "Pause" else "Play",
        onClick = onToggle,
        modifier = modifier,
        size = 84.dp,
        iconSize = 28.dp,
        filled = true,
    )
}

/**
 * Floating mini-player pill in `MusicLibrary.dc.html:32` (`MusicLibraryScreen.kt:145-165`):
 * 60 dp tall, radius 30 dp, CSS border-box (`vibeOutline` + `cssBorderInset()` + `start=20, end=8`),
 * 18 dp music icon, 15 sp single-line title, and 44 dp filled cream Play/Pause circle.
 */
@Composable
internal fun RowScope.ListenMiniPlayer(
    title: String,
    isPlaying: Boolean,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: (() -> Unit)? = null,
) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(30.dp)
    val borderInset = cssBorderInset()
    Row(
        modifier = Modifier
            .weight(1f)
            .height(60.dp)
            .clip(shape)
            .vibeOutline(shape)
            .vibeClickable(onOpenPlayer)
            .padding(borderInset)
            .padding(start = 20.dp, end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.Music, 18.dp)
        VibeTextLine(
            text = title,
            style = listenNormalTextStyle(15.sp),
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(colors.content)
                .then(
                    if (onTogglePlayPause != null) {
                        Modifier.vibeClickable(
                            onClick = onTogglePlayPause,
                            label = if (isPlaying) "Pause" else "Play",
                        )
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            VibeIcon(
                icon = if (isPlaying) VibeIcons.Pause else VibeIcons.Play,
                size = 16.dp,
                tint = colors.onContent,
            )
        }
    }
}

/** Outlined v5 pill search bar used when Search is toggled in Music or Podcasts. */
@Composable
internal fun ListenSearchBar(
    state: TextFieldState,
    placeholder: String,
    onClearOrClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .vibeOutline(shape)
            .padding(cssBorderInset())
            .padding(start = 16.dp, end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.Search, 18.dp, tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted))
        VibeTextField(
            state = state,
            placeholder = placeholder,
            modifier = Modifier.weight(1f).height(44.dp),
            style = VibeTheme.type.label,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            contentDescription = placeholder,
        )
        CircleIconButton(
            icon = VibeIcons.Close,
            contentDescription = "Close search",
            onClick = onClearOrClose,
            size = 32.dp,
            iconSize = 16.dp,
            outlined = false,
        )
    }
}
