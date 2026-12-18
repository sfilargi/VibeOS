package com.vibeos.ui.screens.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private data class VideoClip(val title: String, val info: String, val tint: Float)

private val Clips = listOf(
    VideoClip("Hike, Ridge trail", "Today · 2:14", 0.26f),
    VideoClip("Dinner at Mom’s", "Dec 13 · 0:48", 0.16f),
    VideoClip("Studio walkthrough", "Dec 10 · 6:02", 0.3f),
    VideoClip("Nina’s birthday", "Dec 14 · 1:30", 0.12f),
    VideoClip("Harbor at six", "Dec 2 · 0:35", 0.22f),
    VideoClip("First snow", "Nov 28 · 0:57", 0.1f),
)

/** How far into "Studio walkthrough" the viewer stopped. */
private const val ContinueProgress = 0.4f

/** Videos › library (mockup VideoLibrary). */
@Composable
fun VideoLibraryScreen(nav: Navigator) {
    val open = { nav.go(Route.VideoPlayer) }
    ListScreen(
        header = {
            ScreenHeader(title = "Videos", nav = HeaderNav.home { nav.back(Route.Home) }) {
                CircleIconButton(VibeIcons.Search, "Search videos", onClick = {})
            }
        },
    ) {
        SectionLabel("Continue watching", top = 8.dp)
        Column(
            modifier = Modifier
                .vibeClickable(open)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MediaArtwork(
                tint = 0.3f,
                cornerRadius = 20.dp,
                contentDescription = "Studio walkthrough",
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            ) {
                VibeIcon(VibeIcons.Play, 36.dp)
            }
            VibeText("Studio walkthrough", vibeTextStyle(18.sp))
            ProgressBar(ContinueProgress)
        }
        SectionLabel("All videos", top = 8.dp)
        // Two-column grid, 16 apart.
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Clips.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    pair.forEach { clip -> VideoClipTile(clip, onClick = open, modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** 16:9 still (radius 14, play glyph), title, date · length. */
@Composable
private fun VideoClipTile(clip: VideoClip, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.vibeClickable(onClick), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MediaArtwork(
            tint = clip.tint,
            cornerRadius = 14.dp,
            contentDescription = clip.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
        ) {
            VibeIcon(VibeIcons.Play, 22.dp)
        }
        VibeText(clip.title, vibeTextStyle(15.sp))
        VibeText(clip.info, VibeTheme.type.meta, alpha = VibeAlpha.Muted)
    }
}

/** 12-tall outlined track (radius 6, 2 inside the outline) with the orange watched part. */
@Composable
private fun ProgressBar(fraction: Float) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(12.dp)
            .vibeOutline(shape)
            .padding(VibeTheme.dimens.outline + 2.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .background(VibeTheme.colors.accent, shape),
        )
    }
}

@VibeScreenPreview
@Composable
private fun VideoLibraryPreview() = PreviewFrame { VideoLibraryScreen(PreviewNavigator) }
