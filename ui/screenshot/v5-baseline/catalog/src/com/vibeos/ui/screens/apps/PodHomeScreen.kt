package com.vibeos.ui.screens.apps

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private data class PodShow(val name: String, val tint: Float)

private val Subscriptions = listOf(
    PodShow("Slow Design", 0.24f),
    PodShow("Field Notes", 0.12f),
    PodShow("The Long Walk", 0.3f),
    PodShow("Kitchen Table", 0.18f),
    PodShow("Small Hours", 0.08f),
)

private data class PodEpisodeItem(val title: String, val show: String, val info: String, val new: Boolean = false)

private val NewEpisodes = listOf(
    PodEpisodeItem("Making things slowly", "Slow Design", "Slow Design · Today · 42 min", new = true),
    PodEpisodeItem("Sounds of the harbor", "Field Notes", "Field Notes · Yesterday · 28 min", new = true),
    PodEpisodeItem("Ridge trail at dawn", "The Long Walk", "The Long Walk · Mon · 55 min"),
    PodEpisodeItem("Recipes we keep", "Kitchen Table", "Kitchen Table · Sun · 37 min"),
)

/** Podcasts › home (mockup PodHome). */
@Composable
fun PodHomeScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(title = "Podcasts", nav = HeaderNav.home { nav.back(Route.Home) }) {
                CircleIconButton(VibeIcons.Search, "Search podcasts", onClick = {})
            }
        },
    ) {
        SectionLabel("Subscriptions", top = 8.dp)
        // The mockup's margin-right: -24px is clipped by the list (overflow-y: auto clips both
        // axes), so the row ends at the page margin like the rest of the list.
        Row(
            modifier = Modifier
                .padding(bottom = 8.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Subscriptions.forEach { ShowTile(it) }
        }
        SectionLabel("New episodes", top = 24.dp)
        NewEpisodes.forEach { episode ->
            EpisodeRow(episode, onPlay = { nav.go(Route.PodEpisode) })
        }
    }
}

/** 96 artwork with the show's initial, name under it. */
@Composable
private fun ShowTile(show: PodShow) {
    Column(
        modifier = Modifier
            .width(96.dp)
            .vibeClickable(onClick = {}, label = show.name),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MediaArtwork(
            tint = show.tint,
            cornerRadius = 18.dp,
            contentDescription = "${show.name} artwork",
            modifier = Modifier.size(96.dp),
        ) {
            VibeText(show.name.take(1), vibeTextStyle(30.sp, FontWeight.ExtraLight))
        }
        VibeText(show.name, VibeTheme.type.meta)
    }
}

/** 84 row: 56 artwork, title (+ new dot), show · day · length, play. */
@Composable
private fun EpisodeRow(episode: PodEpisodeItem, onPlay: () -> Unit) {
    ListRow(
        height = 84.dp,
        leading = {
            MediaArtwork(
                tint = VibeAlpha.Artwork,
                cornerRadius = 12.dp,
                contentDescription = episode.show,
                modifier = Modifier.size(56.dp),
            )
        },
        trailing = {
            CircleIconButton(VibeIcons.Play, "Play ${episode.title}", onClick = onPlay, size = 44.dp, iconSize = 18.dp)
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            RowTitle(episode.title, Modifier.weight(1f, fill = false))
            if (episode.new) AccentDot(Modifier.semantics { contentDescription = "new" })
        }
        RowSubtitle(episode.info)
    }
}

@VibeScreenPreview
@Composable
private fun PodHomePreview() = PreviewFrame { PodHomeScreen(PreviewNavigator) }
