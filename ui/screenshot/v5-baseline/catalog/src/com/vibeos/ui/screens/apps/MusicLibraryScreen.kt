package com.vibeos.ui.screens.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private val Views = listOf("Playlists", "Albums", "Artists", "Songs")

private data class LibraryPlaylist(val name: String, val info: String, val tint: Float)

private val Playlists = listOf(
    LibraryPlaylist("Field Recordings", "Playlist · 24 songs", 0.22f),
    LibraryPlaylist("Morning", "Playlist · 18 songs", 0.12f),
    LibraryPlaylist("Sunday Dinner", "Playlist · 31 songs", 0.3f),
    LibraryPlaylist("Liked songs", "212 songs", 0.08f),
)

private data class LibraryTrack(val title: String, val info: String)

private val RecentlyPlayed = listOf(
    LibraryTrack("Morning Light", "Field Recordings · 3:42"),
    LibraryTrack("Low Tide", "Harbor Lights · 4:05"),
    LibraryTrack("Open Window", "Studio Session · 2:58"),
)

/** Music › Library (mockup MusicLibrary). */
@Composable
fun MusicLibraryScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(title = "Music", nav = HeaderNav.home { nav.back(Route.Home) }) {
                CircleIconButton(VibeIcons.Search, "Search music", onClick = {})
            }
        },
        bottomPadding = 140.dp,
        overlay = {
            BottomFloating {
                BottomBar { MiniPlayer(onClick = { nav.go(Route.MusicNowPlaying) }) }
            }
        },
    ) {
        Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Views.forEachIndexed { i, view -> Chip(view, onClick = null, selected = i == 0) }
        }
        // Two-column grid, 16 apart.
        Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Playlists.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    pair.forEach { playlist ->
                        PlaylistTile(playlist, onClick = { nav.go(Route.MusicAlbum) }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        SectionLabel("Recently played", top = 20.dp)
        RecentlyPlayed.forEach { track ->
            ListRow(
                title = track.title,
                subtitle = track.info,
                height = 72.dp,
                leading = { TrackThumb() },
                trailing = {
                    CircleIconButton(
                        VibeIcons.Play,
                        "Play ${track.title}",
                        onClick = { nav.go(Route.MusicNowPlaying) },
                        size = 44.dp,
                        iconSize = 18.dp,
                    )
                },
            )
        }
    }
}

/** Square cover (radius 16, note glyph), name, count. */
@Composable
private fun PlaylistTile(playlist: LibraryPlaylist, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.vibeClickable(onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MediaArtwork(
            tint = playlist.tint,
            cornerRadius = 16.dp,
            contentDescription = "${playlist.name} cover",
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        ) {
            VibeIcon(VibeIcons.Music, 28.dp)
        }
        VibeText(playlist.name, VibeTheme.type.label)
        VibeText(playlist.info, VibeTheme.type.meta, alpha = VibeAlpha.Muted)
    }
}

/** 48 blank cover in a track row (radius 10). */
@Composable
private fun TrackThumb() {
    MediaArtwork(tint = VibeAlpha.Artwork, cornerRadius = 10.dp, modifier = Modifier.size(48.dp))
}

/** The playing track as an outlined pill in the bottom bar; the whole pill opens the player. */
@Composable
private fun RowScope.MiniPlayer(onClick: () -> Unit) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(30.dp)
    Row(
        modifier = Modifier
            .weight(1f)
            .height(60.dp)
            .clip(shape)
            .vibeOutline(shape)
            .vibeClickable(onClick)
            .padding(start = 20.dp, end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.Music, 18.dp)
        VibeTextLine("Morning Light · Field Recordings", vibeTextStyle(15.sp), Modifier.weight(1f))
        Box(Modifier.size(44.dp).background(colors.content, CircleShape), contentAlignment = Alignment.Center) {
            VibeIcon(VibeIcons.Play, 16.dp, tint = colors.onContent)
        }
    }
}

@VibeScreenPreview
@Composable
private fun MusicLibraryPreview() = PreviewFrame { MusicLibraryScreen(PreviewNavigator) }
