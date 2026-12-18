package com.vibeos.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.vibeTextStyle

private data class MusicAlbumTrack(val title: String, val info: String)

private val Tracks = listOf(
    MusicAlbumTrack("Morning Light", "Field Recordings · 3:42"),
    MusicAlbumTrack("Rain on Leaves", "Field Recordings · 5:10"),
    MusicAlbumTrack("Harbor at Six", "Field Recordings · 4:21"),
    MusicAlbumTrack("Low Tide", "Harbor Lights · 4:05"),
    MusicAlbumTrack("Wind Study", "Field Recordings · 2:47"),
    MusicAlbumTrack("Open Window", "Studio Session · 2:58"),
)

/** Music › a playlist (mockup MusicAlbum). */
@Composable
fun MusicAlbumScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(title = "", nav = HeaderNav.back({ nav.back(Route.MusicLibrary) })) {
                CircleIconButton(VibeIcons.MoreVertical, "More options", onClick = {})
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MediaArtwork(
                tint = 0.22f,
                cornerRadius = 24.dp,
                contentDescription = "Field Recordings cover",
                modifier = Modifier.size(220.dp),
            ) {
                VibeIcon(VibeIcons.Music, 48.dp)
            }
            VibeText(
                text = "Field Recordings",
                style = vibeTextStyle(30.sp, FontWeight.ExtraLight),
                modifier = Modifier
                    .padding(top = 8.dp)
                    .semantics { heading() },
            )
            VibeText("Playlist · 24 songs · 1 h 32 min", vibeTextStyle(15.sp), alpha = VibeAlpha.Muted)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton("Play", onClick = { nav.go(Route.MusicNowPlaying) }, filled = true)
                PillButton("Shuffle", onClick = { nav.go(Route.MusicNowPlaying) })
            }
        }
        Tracks.forEachIndexed { i, track ->
            ListRow(
                height = 72.dp,
                // Only the first track is wired to the player in the mockup.
                onClick = if (i == 0) ({ nav.go(Route.MusicNowPlaying) }) else null,
                leading = {
                    VibeText(
                        text = "${i + 1}",
                        style = vibeTextStyle(20.sp, FontWeight.ExtraLight, tabularNumbers = true),
                        alpha = VibeAlpha.Muted,
                        modifier = Modifier.width(28.dp),
                    )
                },
                trailing = {
                    CircleIconButton(
                        VibeIcons.MoreVertical,
                        "More options for ${track.title}",
                        onClick = {},
                        size = 40.dp,
                        iconSize = 16.dp,
                    )
                },
            ) {
                RowTitle(track.title)
                RowSubtitle(track.info)
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun MusicAlbumPreview() = PreviewFrame { MusicAlbumScreen(PreviewNavigator) }
