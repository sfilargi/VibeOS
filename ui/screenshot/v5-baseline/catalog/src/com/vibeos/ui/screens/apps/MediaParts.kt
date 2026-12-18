package com.vibeos.ui.screens.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.ScaleSlider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/** The players' time format (`fmt` in the mockups): minutes, colon, two-digit seconds. */
internal fun mediaTime(seconds: Double): String {
    val m = floor(seconds / 60).toInt()
    val s = floor(seconds % 60).toInt()
    return "$m:" + s.toString().padStart(2, '0')
}

/** Position (whole seconds) and play state of a track, episode or video [length] seconds long. */
@Stable
internal class MediaPlayback(val length: Int, position: Int, playing: Boolean = false) {
    var position by mutableIntStateOf(position)
    var playing by mutableStateOf(playing)

    fun toggle() {
        playing = !playing
    }

    /** "1:04 of 3:42". */
    val elapsed: String get() = mediaTime(position.toDouble()) + " of " + mediaTime(length.toDouble())

    companion object {
        fun saver(length: Int) = listSaver<MediaPlayback, Any>(
            save = { listOf(it.position, it.playing) },
            restore = { MediaPlayback(length, it[0] as Int, it[1] as Boolean) },
        )
    }
}

/**
 * Playback state that ticks like the mockups' script: while playing, the position moves one
 * second per second and playing stops at the end.
 */
@Composable
internal fun rememberMediaPlayback(length: Int, position: Int): MediaPlayback {
    val state = rememberSaveable(saver = MediaPlayback.saver(length)) { MediaPlayback(length, position) }
    LaunchedEffect(state, state.playing) {
        if (!state.playing) return@LaunchedEffect
        while (true) {
            delay(1000)
            val p = min(state.length, state.position + 1)
            state.position = p
            if (p >= state.length) {
                state.playing = false
                break
            }
        }
    }
    return state
}

/** The playback ruler: [ScaleSlider] over 0..length with six time labels. */
@Composable
internal fun MediaPositionRuler(playback: MediaPlayback, modifier: Modifier = Modifier) {
    val length = playback.length
    val labels = remember(length) { (0..5).map { mediaTime(length * it / 5.0) } }
    ScaleSlider(
        value = playback.position.toFloat(),
        onValueChange = { playback.position = it.roundToInt() },
        labels = labels,
        contentDescription = "Position",
        valueText = playback.elapsed,
        modifier = modifier,
        valueRange = 0f..length.toFloat(),
        labelWidth = 32.dp,
    )
}

/** The 84 cream Play / Pause button in the middle of every transport row. */
@Composable
internal fun MediaPlayButton(playback: MediaPlayback, modifier: Modifier = Modifier) {
    CircleIconButton(
        icon = if (playback.playing) VibeIcons.Pause else VibeIcons.Play,
        contentDescription = if (playback.playing) "Pause" else "Play",
        onClick = playback::toggle,
        modifier = modifier,
        size = 84.dp,
        iconSize = 28.dp,
        filled = true,
    )
}

/**
 * Placeholder artwork (covers, podcast art, video stills): a cream tile at [tint] with the quiet
 * 1.5 outline, its glyph centred. Size it with [modifier].
 */
@Composable
internal fun MediaArtwork(
    tint: Float,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.content.copy(alpha = tint))
            .border(VibeTheme.dimens.outline, colors.line, shape)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
