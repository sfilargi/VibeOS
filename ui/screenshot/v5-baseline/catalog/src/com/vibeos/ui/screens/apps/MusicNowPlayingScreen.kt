package com.vibeos.ui.screens.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Track length and starting position, in seconds (the mockup's `len` and `pos`). */
private const val TrackLength = 222
private const val TrackStart = 64

/** Radii of the album art's quiet grooves in the 100 x 100 viewBox (0.6 stroke, 0.35 opacity). */
private val Grooves = listOf(40f, 33f, 26f, 19f)

/** Music › Now playing (mockup MusicNowPlaying). */
@Composable
fun MusicNowPlayingScreen(nav: Navigator) {
    val playback = rememberMediaPlayback(TrackLength, TrackStart)

    VibeScreen {
        // Centred (left 66 = (412 − 280) / 2).
        AlbumArt(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 112.dp)
                .size(280.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 420.dp, start = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                VibeText(
                    text = "Morning Light",
                    style = vibeTextStyle(32.sp, FontWeight.ExtraLight),
                    modifier = Modifier.semantics { heading() },
                )
                VibeText("Field Recordings", vibeTextStyle(16.sp), alpha = VibeAlpha.Soft)
            }
            CircleIconButton(VibeIcons.Star, "Like", onClick = {})
        }
        MediaPositionRuler(
            playback,
            Modifier.padding(top = 512.dp, start = 24.dp, end = 24.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 610.dp, start = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(VibeIcons.Refresh, "Shuffle", onClick = {})
            CircleIconButton(VibeIcons.SkipBack, "Previous", onClick = {}, size = 56.dp, iconSize = 22.dp)
            MediaPlayButton(playback)
            CircleIconButton(VibeIcons.SkipForward, "Next", onClick = {}, size = 56.dp, iconSize = 22.dp)
            CircleIconButton(VibeIcons.RotateCw, "Repeat", onClick = {})
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                VibeIcon(VibeIcons.Headphones, 18.dp)
                VibeText("Studio Buds", vibeTextStyle(14.sp))
            }
            PillButton("Lyrics", onClick = {})
        }
        ScreenHeader(
            title = "",
            nav = HeaderNav(VibeIcons.ChevronLeft, "Back") { nav.back(Route.MusicLibrary) },
        ) {
            CircleIconButton(VibeIcons.Share, "Share", onClick = {})
            CircleIconButton(VibeIcons.MoreVertical, "More options", onClick = {})
        }
    }
}

/** The record: outer ring, four quiet grooves, cream label, orange spindle (SVG 100 → 280). */
@Composable
private fun AlbumArt(modifier: Modifier = Modifier) {
    val colors = VibeTheme.colors
    Canvas(modifier.semantics { contentDescription = "Album art" }) {
        val u = size.width / 100f
        val center = Offset(50f * u, 50f * u)
        drawCircle(colors.content, radius = 48f * u, center = center, style = Stroke(width = 0.9f * u))
        Grooves.forEach { r ->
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

@VibeScreenPreview
@Composable
private fun MusicNowPlayingPreview() = PreviewFrame { MusicNowPlayingScreen(PreviewNavigator) }
