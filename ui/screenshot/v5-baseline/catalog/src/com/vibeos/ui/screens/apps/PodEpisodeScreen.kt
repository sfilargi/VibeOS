package com.vibeos.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.vibeTextStyle

/** Episode length and starting position, in seconds (the mockup's `len` and `pos`). */
private const val EpisodeLength = 2520
private const val EpisodeStart = 612

/** Opacity of the episode notes (0.85). */
private const val NotesAlpha = 0.85f

/** Podcasts › an episode playing (mockup PodEpisode). */
@Composable
fun PodEpisodeScreen(nav: Navigator) {
    val playback = rememberMediaPlayback(EpisodeLength, EpisodeStart)

    VibeScreen {
        MediaArtwork(
            tint = 0.24f,
            cornerRadius = 32.dp,
            contentDescription = "Slow Design artwork",
            // Centred (left 86 = (412 − 240) / 2).
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 112.dp)
                .size(240.dp),
        ) {
            VibeText("S", vibeTextStyle(80.sp, FontWeight.ExtraLight))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 380.dp, start = 24.dp, end = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            VibeText(
                text = "Making things slowly",
                style = vibeTextStyle(28.sp, FontWeight.ExtraLight),
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            VibeText(
                text = "Slow Design · December 17",
                style = vibeTextStyle(15.sp),
                alpha = VibeAlpha.Soft,
                textAlign = TextAlign.Center,
            )
        }
        MediaPositionRuler(
            playback,
            Modifier.padding(top = 470.dp, start = 24.dp, end = 24.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 566.dp, start = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton("1×", onClick = {})
            CircleIconButton(VibeIcons.SkipBack, "Back 10 seconds", onClick = {}, size = 56.dp, iconSize = 22.dp)
            MediaPlayButton(playback)
            CircleIconButton(VibeIcons.SkipForward, "Forward 30 seconds", onClick = {}, size = 56.dp, iconSize = 22.dp)
            CircleIconButton(VibeIcons.Moon, "Sleep timer", onClick = {})
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 690.dp, start = 24.dp, end = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SectionLabel("Episode notes", top = 0.dp)
            VibeText(
                text = "Why the best tools feel calm: on outlines, a single accent colour, and controls you slide instead of tap.",
                style = vibeTextStyle(15.sp, FontWeight.Light, 1.45.em),
                alpha = NotesAlpha,
            )
        }
        ScreenHeader(
            title = "",
            nav = HeaderNav(VibeIcons.ChevronLeft, "Back") { nav.back(Route.PodHome) },
        ) {
            CircleIconButton(VibeIcons.Download, "Download", onClick = {})
            CircleIconButton(VibeIcons.MoreVertical, "More options", onClick = {})
        }
    }
}

@VibeScreenPreview
@Composable
private fun PodEpisodePreview() = PreviewFrame { PodEpisodeScreen(PreviewNavigator) }
