package com.vibeos.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** Video length and starting position, in seconds (the mockup's `len` and `pos`). */
private const val VideoLength = 362
private const val VideoStart = 145

private data class VideoPlayerOption(val icon: ImageVector, val title: String, val value: String?)

private val Options = listOf(
    VideoPlayerOption(VibeIcons.Sliders, "Quality", "1080p"),
    VideoPlayerOption(VibeIcons.Type, "Subtitles", "Off"),
    VideoPlayerOption(VibeIcons.Clock, "Speed", "1×"),
    VideoPlayerOption(VibeIcons.Share, "Share", null),
)

/** Videos › player (mockup VideoPlayer). */
@Composable
fun VideoPlayerScreen(nav: Navigator) {
    val playback = rememberMediaPlayback(VideoLength, VideoStart)

    VibeScreen {
        MediaArtwork(
            tint = 0.3f,
            cornerRadius = 20.dp,
            contentDescription = "Video: Studio walkthrough",
            modifier = Modifier
                .padding(top = 132.dp, start = 24.dp, end = 24.dp)
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
        ) {
            VibeIcon(VibeIcons.Video, 40.dp)
        }
        MediaPositionRuler(
            playback,
            Modifier.padding(top = 360.dp, start = 24.dp, end = 24.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 450.dp, start = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(VibeIcons.SkipBack, "Back 10 seconds", onClick = {}, size = 56.dp, iconSize = 22.dp)
            MediaPlayButton(playback)
            CircleIconButton(VibeIcons.SkipForward, "Forward 10 seconds", onClick = {}, size = 56.dp, iconSize = 22.dp)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = 576.dp, start = 24.dp, end = 24.dp),
        ) {
            Options.forEach { option ->
                ListRow(
                    title = option.title,
                    onClick = {},
                    leading = { IconBadge(option.icon) },
                    trailing = { option.value?.let { RowValue(it) } },
                )
            }
        }
        ScreenHeader(title = "Now playing", nav = HeaderNav.back({ nav.back(Route.VideoLibrary) })) {
            CircleIconButton(VibeIcons.Cast, "Cast", onClick = {})
        }
    }
}

@VibeScreenPreview
@Composable
private fun VideoPlayerPreview() = PreviewFrame { VideoPlayerScreen(PreviewNavigator) }
