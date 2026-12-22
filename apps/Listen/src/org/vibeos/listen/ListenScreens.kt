/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.LevelSlider
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.PinnedHeaderScaffold
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.UnderlineTextField
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeListContentPadding
import java.time.ZoneId

/** Filter chip selection on `MusicLibrary`. */
enum class MusicLibraryView(val label: String) {
    Playlists("Playlists"),
    Albums("Albums"),
    Artists("Artists"),
    Songs("Songs"),
}

/** One square tile in the 2-column `MusicLibrary` grid (album, artist, or playlist). */
data class MusicGridTile(
    val id: String,
    val title: String,
    val subtitle: String,
    val tint: Float,
    val coverPath: String? = null,
    val fallbackAudioPath: String? = null,
)

/** One track row in `MusicLibrary` ("Recently played" or "Songs" view). */
data class MusicRecentTrack(
    val id: String,
    val title: String,
    val subtitle: String,
    val albumId: String,
    val trackIndex: Int,
    val coverPath: String? = null,
    val fallbackAudioPath: String? = null,
)

/** One subscribed show tile in `PodHome`. */
data class PodcastShowTile(
    val id: Long,
    val name: String,
    val tint: Float,
    val coverPath: String? = null,
)

/** One episode row in `PodHome`. */
data class PodcastEpisodeRowItem(
    val episode: Episode,
    val meta: String,
)

private const val EpisodeNotesAlpha = 0.85f

/**
 * Music › Library (mockup `MusicLibrary.dc.html`, ported from `MusicLibraryScreen.kt`).
 *
 * Shows the 4 filter chips (`Playlists`, `Albums`, `Artists`, `Songs`), a 2-column square artwork
 * grid (or flat track list in `Songs` view), a `Recently played` section, optional `More` rows
 * for unified `VibeListen` navigation (`Podcasts`, `Deleted`), and the floating `MiniPlayer` pill
 * when media is loaded.
 */
@Composable
fun MusicLibraryContent(
    selectedView: MusicLibraryView,
    onSelectView: (MusicLibraryView) -> Unit,
    gridTiles: List<MusicGridTile>,
    recentTracks: List<MusicRecentTrack>,
    allSongs: List<MusicRecentTrack> = emptyList(),
    emptyMessage: String? = null,
    searchOpen: Boolean = false,
    searchState: TextFieldState? = null,
    onToggleSearch: () -> Unit = {},
    onCloseSearch: () -> Unit = {},
    onClickTile: (MusicGridTile) -> Unit = {},
    onPlayTrack: (MusicRecentTrack) -> Unit = {},
    miniPlayerTitle: String? = null,
    miniPlayerPlaying: Boolean = false,
    onOpenPlayer: () -> Unit = {},
    onToggleMiniPlayer: (() -> Unit)? = null,
    podcastsSubtitle: String? = null,
    onOpenPodcasts: (() -> Unit)? = null,
    deletedCount: Int = 0,
    onOpenDeleted: (() -> Unit)? = null,
    onClose: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
) {
    val d = VibeTheme.dimens
    val bottomPad = if (miniPlayerTitle != null) 140.dp else d.listBottom

    VibeScreen {
        PinnedHeaderScaffold(
            header = { halo ->
                ScreenHeader(title = "Music", nav = HeaderNav.home(onClose), halo = halo) {
                    CircleIconButton(VibeIcons.Search, "Search music", onClick = onToggleSearch)
                }
            },
            pinned = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (searchOpen && searchState != null) {
                        ListenSearchBar(
                            state = searchState,
                            placeholder = "Search music",
                            onClearOrClose = onCloseSearch,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MusicLibraryView.entries.forEach { view ->
                            Chip(
                                text = view.label,
                                onClick = { onSelectView(view) },
                                selected = view == selectedView,
                            )
                        }
                    }
                }
            },
            pinnedBottomGap = 12.dp,
            overlay = {
                if (miniPlayerTitle != null) {
                    BottomFloating {
                        BottomBar {
                            ListenMiniPlayer(
                                title = miniPlayerTitle,
                                isPlaying = miniPlayerPlaying,
                                onOpenPlayer = onOpenPlayer,
                                onTogglePlayPause = onToggleMiniPlayer,
                            )
                        }
                    }
                }
            },
        ) { topPadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = d.pageMargin),
                contentPadding = PaddingValues(top = topPadding, bottom = bottomPad),
            ) {
                if (selectedView == MusicLibraryView.Songs) {
                if (allSongs.isEmpty()) {
                    item(key = "songs_empty") {
                        VibeText(
                            text = emptyMessage ?: "No music in the Music folder of Files.",
                            style = VibeTheme.type.bodySmall,
                            alpha = VibeAlpha.Muted,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                } else {
                    items(allSongs, key = { "song_${it.id}" }) { track ->
                        MusicTrackRowItem(track = track, onPlay = { onPlayTrack(track) })
                    }
                }
            } else {
                if (gridTiles.isEmpty()) {
                    if (emptyMessage != null) {
                        item(key = "grid_empty") {
                            VibeText(
                                text = emptyMessage,
                                style = VibeTheme.type.bodySmall,
                                alpha = VibeAlpha.Muted,
                                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                            )
                        }
                    }
                } else {
                    val rows = gridTiles.chunked(2)
                    itemsIndexed(rows, key = { idx, pair -> "pair_${idx}_${pair.first().id}" }) { rowIdx, pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (rowIdx == rows.lastIndex) 8.dp else 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            pair.forEach { tile ->
                                MusicLibraryGridCard(
                                    tile = tile,
                                    onClick = { onClickTile(tile) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (recentTracks.isNotEmpty()) {
                    item(key = "recent_header") {
                        SectionLabel("Recently played", top = 20.dp)
                    }
                    items(recentTracks, key = { "recent_${it.id}" }) { track ->
                        MusicTrackRowItem(track = track, onPlay = { onPlayTrack(track) })
                    }
                }
            }

            if (onOpenPodcasts != null || (deletedCount > 0 && onOpenDeleted != null)) {
                item(key = "more_header") {
                    SectionLabel("More", top = 28.dp)
                }
                if (onOpenPodcasts != null) {
                    item(key = "open_podcasts") {
                        ListRow(
                            title = "Podcasts",
                            subtitle = podcastsSubtitle ?: "Subscriptions and episodes",
                            leading = { IconBadge(VibeIcons.Headphones) },
                            onClick = onOpenPodcasts,
                        )
                    }
                }
                if (deletedCount > 0 && onOpenDeleted != null) {
                    item(key = "open_deleted") {
                        ListRow(
                            title = "Deleted",
                            subtitle = deletedRowSub(deletedCount),
                            leading = { IconBadge(VibeIcons.Trash) },
                            onClick = onOpenDeleted,
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun MusicLibraryGridCard(
    tile: MusicGridTile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.vibeClickable(onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ListenArtwork(
            tint = tile.tint,
            cornerRadius = 16.dp,
            coverPath = tile.coverPath,
            fallbackAudioPath = tile.fallbackAudioPath,
            contentDescription = "${tile.title} cover",
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        ) {
            VibeIcon(VibeIcons.Music, 28.dp)
        }
        VibeTextLine(tile.title, VibeTheme.type.label)
        VibeTextLine(tile.subtitle, listenNormalTextStyle(13.sp), alpha = VibeAlpha.Muted)
    }
}

@Composable
private fun MusicTrackRowItem(
    track: MusicRecentTrack,
    onPlay: () -> Unit,
) {
    ListRow(
        title = track.title,
        subtitle = track.subtitle,
        height = 72.dp,
        leading = {
            ListenArtwork(
                tint = VibeAlpha.Artwork,
                cornerRadius = 10.dp,
                coverPath = track.coverPath,
                fallbackAudioPath = track.fallbackAudioPath,
                decodeMaxPx = COVER_THUMB_MAX_PX,
                contentDescription = track.title,
                modifier = Modifier.size(48.dp),
            )
        },
        trailing = {
            CircleIconButton(
                icon = VibeIcons.Play,
                contentDescription = "Play ${track.title}",
                onClick = onPlay,
                size = 44.dp,
                iconSize = 18.dp,
            )
        },
    )
}

/**
 * Music › Album / Playlist detail (mockup `MusicAlbum.dc.html`, ported from `MusicAlbumScreen.kt`).
 *
 * Centered 220 dp cover artwork, title, metadata line, Play/Shuffle pill actions, and numbered
 * 72 dp track list. Header `More options` opens album options (`Play on` toggle, `Delete album`).
 */
@Composable
fun MusicAlbumContent(
    album: Album,
    subtitleOverride: String? = null,
    trackSubtitlesOverride: List<String>? = null,
    coverTintOverride: Float? = null,
    loadedTrackId: String? = null,
    onBack: () -> Unit = {},
    onMoreOptions: () -> Unit = {},
    onPlayFromStart: () -> Unit = {},
    onShufflePlay: () -> Unit = {},
    onOpenTrack: (Int) -> Unit = {},
    onTrackMoreOptions: (Int) -> Unit = {},
) {
    val d = VibeTheme.dimens
    val heroSubtitle = subtitleOverride ?: ListenFormatting.formatAlbumMetaV5(album)
    val coverTint = coverTintOverride ?: coverTintFor(album.coverPlate)

    VibeScreen {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = d.pageMargin),
            contentPadding = vibeListContentPadding(top = d.listTop, bottom = d.listBottom),
        ) {
            item(key = "album_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ListenArtwork(
                        tint = coverTint,
                        cornerRadius = 24.dp,
                        coverPath = album.coverPath,
                        fallbackAudioPath = album.tracks.firstOrNull()?.filePath,
                        decodeMaxPx = COVER_TILE_MAX_PX,
                        contentDescription = "${album.title} cover",
                        modifier = Modifier.size(220.dp),
                    ) {
                        VibeIcon(VibeIcons.Music, 48.dp)
                    }
                    VibeText(
                        text = album.title,
                        style = listenNormalTextStyle(30.sp, FontWeight.ExtraLight),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .semantics { heading() },
                    )
                    VibeText(
                        text = heroSubtitle,
                        style = listenNormalTextStyle(15.sp),
                        alpha = VibeAlpha.Muted,
                        textAlign = TextAlign.Center,
                    )
                    Row(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PillButton("Play", onClick = onPlayFromStart, filled = true)
                        PillButton("Shuffle", onClick = onShufflePlay)
                    }
                }
            }

            itemsIndexed(album.tracks, key = { idx, track -> "${track.id}_$idx" }) { idx, track ->
                val trackInfo = trackSubtitlesOverride?.getOrNull(idx)
                    ?: "${album.artist.ifBlank { "Unknown artist" }} · ${ListenFormatting.formatTrackLength(track.durationSeconds)}"
                ListRow(
                    height = 72.dp,
                    onClick = { onOpenTrack(idx) },
                    leading = {
                        VibeText(
                            text = "${idx + 1}",
                            style = listenNormalTextStyle(20.sp, FontWeight.ExtraLight, tabularNumbers = true),
                            alpha = VibeAlpha.Muted,
                            modifier = Modifier.width(28.dp),
                        )
                    },
                    trailing = {
                        CircleIconButton(
                            icon = VibeIcons.MoreVertical,
                            contentDescription = "More options for ${track.title}",
                            onClick = { onTrackMoreOptions(idx) },
                            size = 40.dp,
                            iconSize = 16.dp,
                        )
                    },
                ) {
                    if (track.id == loadedTrackId) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RowTitle(track.title, Modifier.weight(1f, fill = false))
                            AccentDot(Modifier.semantics { contentDescription = "in the player" })
                        }
                    } else {
                        RowTitle(track.title)
                    }
                    RowSubtitle(trackInfo)
                }
            }
        }

        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(title = "", nav = HeaderNav.back(onBack)) {
                CircleIconButton(VibeIcons.MoreVertical, "More options", onClick = onMoreOptions)
            }
        }
    }
}

/**
 * Music › Now playing (mockup `MusicNowPlaying.dc.html`, ported from `MusicNowPlayingScreen.kt`).
 *
 * Centered 280 dp vinyl record (or album cover), track title + album/artist + Like button,
 * `ScaleSlider` position ruler, 5-button transport row, real audio output device indicator +
 * `Lyrics` button, and header with `ChevronLeft` Back, `Share`, and `More options`.
 */
@Composable
fun MusicNowPlayingContent(
    trackTitle: String,
    subtitle: String,
    positionSeconds: Int,
    durationSeconds: Int,
    isPlaying: Boolean,
    outputDeviceName: String,
    coverPath: String? = null,
    fallbackAudioPath: String? = null,
    preferVinyl: Boolean = false,
    isLiked: Boolean = false,
    shuffleEnabled: Boolean = false,
    repeatEnabled: Boolean = false,
    errorMessage: String? = null,
    onBack: () -> Unit = {},
    onShare: () -> Unit = {},
    onMoreOptions: () -> Unit = {},
    onToggleLike: () -> Unit = {},
    onSeek: (Int) -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onTogglePlayPause: () -> Unit = {},
    onNext: () -> Unit = {},
    onToggleRepeat: () -> Unit = {},
    onOpenLyrics: () -> Unit = {},
) {
    VibeScreen {
        VinylAlbumArt(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 112.dp)
                .size(280.dp),
            coverPath = coverPath,
            fallbackAudioPath = fallbackAudioPath,
            preferVinyl = preferVinyl,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 420.dp, start = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                VibeTextLine(
                    text = trackTitle,
                    style = listenNormalTextStyle(32.sp, FontWeight.ExtraLight),
                    modifier = Modifier.semantics { heading() },
                )
                VibeTextLine(
                    text = subtitle,
                    style = listenNormalTextStyle(16.sp),
                    alpha = VibeAlpha.Soft,
                )
            }
            CircleIconButton(
                icon = if (isLiked) VibeIcons.StarFilled else VibeIcons.Star,
                contentDescription = "Like",
                onClick = onToggleLike,
            )
        }
        ListenPositionRuler(
            positionSeconds = positionSeconds,
            durationSeconds = durationSeconds,
            onSeek = onSeek,
            modifier = Modifier.padding(top = 512.dp, start = 24.dp, end = 24.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 610.dp, start = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(
                icon = VibeIcons.Refresh,
                contentDescription = "Shuffle",
                onClick = onToggleShuffle,
                filled = shuffleEnabled,
            )
            CircleIconButton(
                icon = VibeIcons.SkipBack,
                contentDescription = "Previous",
                onClick = onPrevious,
                size = 56.dp,
                iconSize = 22.dp,
            )
            ListenPlayButton(isPlaying = isPlaying, onToggle = onTogglePlayPause)
            CircleIconButton(
                icon = VibeIcons.SkipForward,
                contentDescription = "Next",
                onClick = onNext,
                size = 56.dp,
                iconSize = 22.dp,
            )
            CircleIconButton(
                icon = VibeIcons.RotateCw,
                contentDescription = "Repeat",
                onClick = onToggleRepeat,
                filled = repeatEnabled,
            )
        }
        if (errorMessage != null) {
            VibeText(
                text = errorMessage,
                style = VibeTheme.type.supporting,
                color = VibeTheme.colors.accent,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 716.dp, start = 24.dp, end = 24.dp),
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeIcon(VibeIcons.Headphones, 18.dp)
                VibeText(outputDeviceName, listenNormalTextStyle(14.sp))
            }
            PillButton("Lyrics", onClick = onOpenLyrics)
        }
        ScreenHeader(
            title = "",
            nav = HeaderNav(VibeIcons.ChevronLeft, "Back", onBack),
        ) {
            CircleIconButton(VibeIcons.Share, "Share", onClick = onShare)
            CircleIconButton(VibeIcons.MoreVertical, "More options", onClick = onMoreOptions)
        }
    }
}

/**
 * Podcasts › Home (mockup `PodHome.dc.html`, ported from `PodHomeScreen.kt`).
 *
 * Horizontal scrollable `Subscriptions` row (96 dp initial tiles), `New episodes` 84 dp rows
 * with orange `AccentDot` for unseen episodes, and optional `Manage` rows (`Add podcast`,
 * `Music`, `Deleted`) when wired from unified `ListenActivity`.
 */
@Composable
fun PodHomeContent(
    subscriptions: List<PodcastShowTile>,
    episodes: List<PodcastEpisodeRowItem>,
    selectedFeedId: Long? = null,
    isFetching: Boolean = false,
    fetchError: String? = null,
    searchOpen: Boolean = false,
    searchState: TextFieldState? = null,
    onToggleSearch: () -> Unit = {},
    onCloseSearch: () -> Unit = {},
    onSelectShow: (PodcastShowTile) -> Unit = {},
    onPlayEpisode: (Episode) -> Unit = {},
    onNewPodcast: (() -> Unit)? = null,
    onOpenMusic: (() -> Unit)? = null,
    deletedCount: Int = 0,
    onOpenDeleted: (() -> Unit)? = null,
    onClose: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
) {
    val d = VibeTheme.dimens

    VibeScreen {
        PinnedHeaderScaffold(
            header = { halo ->
                ScreenHeader(title = "Podcasts", nav = HeaderNav.home(onClose), halo = halo) {
                    CircleIconButton(VibeIcons.Search, "Search podcasts", onClick = onToggleSearch)
                }
            },
            pinned = if (searchOpen && searchState != null) {
                {
                    ListenSearchBar(
                        state = searchState,
                        placeholder = "Search podcasts",
                        onClearOrClose = onCloseSearch,
                    )
                }
            } else {
                null
            },
            pinnedBottomGap = 12.dp,
        ) { topPadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = d.pageMargin),
                contentPadding = PaddingValues(top = topPadding, bottom = d.listBottom),
            ) {
                if (fetchError != null) {
                item(key = "pod_error") {
                    VibeText(
                        text = fetchError,
                        style = VibeTheme.type.supporting,
                        color = VibeTheme.colors.accent,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }

            item(key = "subs_header") {
                SectionLabel("Subscriptions", top = 8.dp)
            }

            item(key = "subs_row") {
                if (subscriptions.isEmpty()) {
                    VibeText(
                        text = if (isFetching) "Checking podcasts…" else "No subscriptions yet.",
                        style = VibeTheme.type.bodySmall,
                        alpha = VibeAlpha.Muted,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .padding(bottom = 8.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        subscriptions.forEach { show ->
                            PodShowTileCard(
                                show = show,
                                selected = selectedFeedId == show.id,
                                onClick = { onSelectShow(show) },
                            )
                        }
                    }
                }
            }

            item(key = "episodes_header") {
                SectionLabel("New episodes", top = 24.dp)
            }

            if (episodes.isEmpty()) {
                item(key = "episodes_empty") {
                    VibeText(
                        text = if (isFetching) "Checking podcasts…" else "No podcasts yet. Add a podcast by its address.",
                        style = VibeTheme.type.bodySmall,
                        alpha = VibeAlpha.Muted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            } else {
                items(episodes, key = { "ep_${it.episode.id}_${it.episode.guid}" }) { row ->
                    PodEpisodeRowCard(
                        item = row,
                        onPlay = { onPlayEpisode(row.episode) },
                    )
                }
            }

            if (onNewPodcast != null || onOpenMusic != null || (deletedCount > 0 && onOpenDeleted != null)) {
                item(key = "pod_manage_header") {
                    SectionLabel("Manage", top = 28.dp)
                }
                if (onNewPodcast != null) {
                    item(key = "pod_add") {
                        ListRow(
                            title = "Add podcast",
                            subtitle = "Subscribe by RSS or Atom address",
                            leading = { IconBadge(VibeIcons.Plus) },
                            onClick = onNewPodcast,
                        )
                    }
                }
                if (onOpenMusic != null) {
                    item(key = "pod_open_music") {
                        ListRow(
                            title = "Music",
                            subtitle = "Switch to Music library",
                            leading = { IconBadge(VibeIcons.Music) },
                            onClick = onOpenMusic,
                        )
                    }
                }
                if (deletedCount > 0 && onOpenDeleted != null) {
                    item(key = "pod_open_deleted") {
                        ListRow(
                            title = "Deleted",
                            subtitle = deletedRowSub(deletedCount),
                            leading = { IconBadge(VibeIcons.Trash) },
                            onClick = onOpenDeleted,
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun PodShowTileCard(
    show: PodcastShowTile,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(96.dp)
            .vibeClickable(onClick = onClick, label = show.name),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ListenArtwork(
            tint = show.tint,
            cornerRadius = 18.dp,
            coverPath = show.coverPath,
            decodeMaxPx = COVER_THUMB_MAX_PX,
            contentDescription = "${show.name} artwork",
            modifier = Modifier.size(96.dp),
        ) {
            VibeText(
                text = show.name.trim().take(1).uppercase(),
                style = listenNormalTextStyle(30.sp, FontWeight.ExtraLight),
                color = if (selected) VibeTheme.colors.accent else VibeTheme.colors.content,
            )
        }
        VibeTextLine(
            text = show.name,
            style = listenNormalTextStyle(13.sp),
            color = if (selected) VibeTheme.colors.accent else VibeTheme.colors.content,
        )
    }
}

@Composable
private fun PodEpisodeRowCard(
    item: PodcastEpisodeRowItem,
    onPlay: () -> Unit,
) {
    val ep = item.episode
    ListRow(
        height = 84.dp,
        leading = {
            ListenArtwork(
                tint = VibeAlpha.Artwork,
                cornerRadius = 12.dp,
                coverPath = ep.coverPath,
                decodeMaxPx = COVER_THUMB_MAX_PX,
                contentDescription = ep.podcastTitle,
                modifier = Modifier.size(56.dp),
            )
        },
        trailing = {
            CircleIconButton(
                icon = VibeIcons.Play,
                contentDescription = "Play ${ep.title}",
                onClick = onPlay,
                size = 44.dp,
                iconSize = 18.dp,
            )
        },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowTitle(ep.title, Modifier.weight(1f, fill = false))
            if (ep.isNew) {
                AccentDot(Modifier.semantics { contentDescription = "new" })
            }
        }
        RowSubtitle(item.meta)
    }
}

/**
 * Podcasts › Episode player (mockup `PodEpisode.dc.html`, ported from `PodEpisodeScreen.kt`).
 *
 * Centered 240 dp show artwork, centered episode title and metadata, `ScaleSlider` position ruler,
 * transport row (`1×` speed pill, Back 10s, 84 dp Play/Pause, Forward 30s, Sleep timer),
 * `Episode notes` section, and header with `ChevronLeft` Back, `Download`, and `More options`.
 */
@Composable
fun PodEpisodeContent(
    episode: Episode,
    subtitle: String,
    positionSeconds: Int,
    isPlaying: Boolean,
    notesText: String,
    coverTintOverride: Float? = null,
    speedLabel: String = "1×",
    isDownloaded: Boolean = false,
    sleepTimerActive: Boolean = false,
    errorMessage: String? = null,
    onBack: () -> Unit = {},
    onDownload: () -> Unit = {},
    onMoreOptions: () -> Unit = {},
    onSeek: (Int) -> Unit = {},
    onCycleSpeed: () -> Unit = {},
    onSkipBack: () -> Unit = {},
    onTogglePlayPause: () -> Unit = {},
    onSkipForward: () -> Unit = {},
    onSleepTimer: () -> Unit = {},
) {
    val showInitial = episode.podcastTitle.trim().take(1).uppercase().ifEmpty { "P" }
    val coverTint = coverTintOverride ?: coverTintFor(episode.coverPlate)

    VibeScreen {
        ListenArtwork(
            tint = coverTint,
            cornerRadius = 32.dp,
            coverPath = episode.coverPath,
            decodeMaxPx = COVER_TILE_MAX_PX,
            contentDescription = "${episode.podcastTitle} artwork",
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 112.dp)
                .size(240.dp),
        ) {
            VibeText(showInitial, listenNormalTextStyle(80.sp, FontWeight.ExtraLight))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 380.dp, start = 24.dp, end = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            VibeText(
                text = episode.title,
                style = listenNormalTextStyle(28.sp, FontWeight.ExtraLight),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            VibeText(
                text = subtitle,
                style = listenNormalTextStyle(15.sp),
                alpha = VibeAlpha.Soft,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ListenPositionRuler(
            positionSeconds = positionSeconds,
            durationSeconds = episode.durationSeconds.coerceAtLeast(1),
            onSeek = onSeek,
            modifier = Modifier.padding(top = 470.dp, start = 24.dp, end = 24.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 566.dp, start = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton(speedLabel, onClick = onCycleSpeed)
            CircleIconButton(
                icon = VibeIcons.SkipBack,
                contentDescription = "Back 10 seconds",
                onClick = onSkipBack,
                size = 56.dp,
                iconSize = 22.dp,
            )
            ListenPlayButton(isPlaying = isPlaying, onToggle = onTogglePlayPause)
            CircleIconButton(
                icon = VibeIcons.SkipForward,
                contentDescription = "Forward 30 seconds",
                onClick = onSkipForward,
                size = 56.dp,
                iconSize = 22.dp,
            )
            CircleIconButton(
                icon = VibeIcons.Moon,
                contentDescription = "Sleep timer",
                onClick = onSleepTimer,
                filled = sleepTimerActive,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 690.dp, start = 24.dp, end = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SectionLabel("Episode notes", top = 0.dp)
            VibeText(
                text = notesText,
                style = listenMultiplierTextStyle(15.sp, 1.45f),
                alpha = EpisodeNotesAlpha,
            )
            if (errorMessage != null) {
                VibeText(
                    text = errorMessage,
                    style = VibeTheme.type.supporting,
                    color = VibeTheme.colors.accent,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        ScreenHeader(
            title = "",
            nav = HeaderNav(VibeIcons.ChevronLeft, "Back", onBack),
        ) {
            CircleIconButton(
                icon = VibeIcons.Download,
                contentDescription = "Download",
                onClick = onDownload,
                filled = isDownloaded,
            )
            CircleIconButton(
                icon = VibeIcons.MoreVertical,
                contentDescription = "More options",
                onClick = onMoreOptions,
            )
        }
    }
}

/* -------------------------------------------------------------------------- */
/* Native non-mockup VibeListen screens built with VibeOS v5 components.      */
/* -------------------------------------------------------------------------- */

/** Native screen: subscribe to a podcast by RSS/Atom feed address (no mockup). */
@Composable
fun ListenNewPodcastContent(
    addressState: TextFieldState,
    isSaving: Boolean = false,
    errorMessage: String? = null,
    onBack: () -> Unit = {},
    onSave: () -> Unit = {},
) {
    val canSave = addressState.text.isNotBlank() && !isSaving
    ListScreen(
        header = {
            ScreenHeader(
                title = "New podcast",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 140.dp,
        overlay = {
            BottomFloating(alignment = Alignment.BottomEnd) {
                PillButton(
                    text = if (isSaving) "Saving" else "Save",
                    onClick = if (canSave) onSave else null,
                    filled = canSave,
                )
            }
        },
    ) {
        SectionLabel("Address", top = 8.dp)
        UnderlineTextField(
            state = addressState,
            placeholder = "cityarchive.example/feed",
            height = 48.dp,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
            onKeyboardAction = { if (canSave) onSave() },
            contentDescription = "Podcast feed address",
        )
        Spacer(Modifier.height(20.dp))
        VibeText(
            text = "Listen asks this address for new episodes when you open Podcasts, and at no other time.",
            style = VibeTheme.type.bodySmall,
            alpha = VibeAlpha.Muted,
        )
        if (errorMessage != null) {
            Spacer(Modifier.height(16.dp))
            VibeText(
                text = errorMessage,
                style = VibeTheme.type.supporting,
                color = VibeTheme.colors.accent,
            )
        }
    }
}

/** Native screen: unified Deleted albums and episodes list (no mockup). */
@Composable
fun ListenDeletedContent(
    deletedItems: List<DeletedItem>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit = {},
    onOpenItem: (DeletedItem) -> Unit = {},
    onOpenErase: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Deleted",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (deletedItems.isEmpty()) {
            VibeText(
                text = "No deleted items.",
                style = VibeTheme.type.bodySmall,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 12.dp),
            )
        } else {
            deletedItems.forEach { item ->
                val icon = when (item) {
                    is DeletedItem.DeletedAlbum -> VibeIcons.Music
                    is DeletedItem.DeletedEpisode -> VibeIcons.Headphones
                }
                ListRow(
                    title = item.title,
                    subtitle = ListenFormatting.formatDeletedRowSub(item, nowMillis, zone),
                    leading = { IconBadge(icon) },
                    onClick = { onOpenItem(item) },
                )
            }
            SectionLabel("Erase", top = 28.dp)
            val eraseSub = if (deletedItems.size == 1) {
                "1 item, from this phone, for good"
            } else {
                "All ${deletedItems.size}, from this phone, for good"
            }
            ListRow(
                title = "Erase deleted",
                subtitle = eraseSub,
                leading = { IconBadge(VibeIcons.Trash) },
                onClick = onOpenErase,
            )
        }
    }
}

/** Native screen: Deleted item detail with Put back action (no mockup). */
@Composable
fun ListenDeletedDetailContent(
    item: DeletedItem,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit = {},
    onPutBack: () -> Unit = {},
) {
    val fallbackAudio = (item as? DeletedItem.DeletedAlbum)?.album?.tracks?.firstOrNull()?.filePath
    val icon = when (item) {
        is DeletedItem.DeletedAlbum -> VibeIcons.Music
        is DeletedItem.DeletedEpisode -> VibeIcons.Headphones
    }

    ListScreen(
        header = { ScreenHeader(title = "", nav = HeaderNav.back(onBack)) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ListenArtwork(
                tint = coverTintFor(item.coverPlate),
                cornerRadius = 24.dp,
                coverPath = item.coverPath,
                fallbackAudioPath = fallbackAudio,
                decodeMaxPx = COVER_TILE_MAX_PX,
                contentDescription = "${item.title} cover",
                modifier = Modifier.size(220.dp),
            ) {
                VibeIcon(icon, 48.dp)
            }
            VibeText(
                text = item.title,
                style = listenNormalTextStyle(30.sp, FontWeight.ExtraLight),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .semantics { heading() },
            )
            VibeText(
                text = ListenFormatting.formatDeletedDetailState(item, nowMillis, zone),
                style = listenNormalTextStyle(15.sp),
                alpha = VibeAlpha.Muted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            PillButton("Put back", onClick = onPutBack, filled = true)
        }
    }
}

/** Native screen: Step 2 permanent Erase confirmation (no mockup). */
@Composable
fun ListenEraseContent(
    deletedCount: Int,
    errorMessage: String? = null,
    onBack: () -> Unit = {},
    onConfirmErase: () -> Unit = {},
) {
    val summary = if (deletedCount == 1) {
        "1 deleted item will be erased from this phone for good. It cannot be put back."
    } else {
        "$deletedCount deleted items will be erased from this phone for good. They cannot be put back."
    }
    ListScreen(
        header = {
            ScreenHeader(
                title = "Erase deleted",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 140.dp,
        overlay = {
            BottomFloating {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton("Cancel", onClick = onBack)
                    PillButton("Erase $deletedCount", onClick = onConfirmErase, filled = true)
                }
            }
        },
    ) {
        Spacer(Modifier.height(12.dp))
        VibeText(
            text = summary,
            style = VibeTheme.type.bodyMedium,
        )
        if (errorMessage != null) {
            Spacer(Modifier.height(16.dp))
            VibeText(
                text = errorMessage,
                style = VibeTheme.type.supporting,
                color = VibeTheme.colors.accent,
            )
        }
    }
}

/**
 * Native screen: Album & Player options (`More options` on `MusicAlbum`, `MusicNowPlaying`, and
 * `PodEpisode`), exposing live `Media` volume (`AudioManager.STREAM_MUSIC`), per-album `Play on`,
 * and 1-step reversible `Delete` (no mockup).
 */
@Composable
fun ListenOptionsContent(
    title: String,
    mediaVolumePercent: Int? = null,
    onMediaVolumeChange: ((Int) -> Unit)? = null,
    playOn: Boolean? = null,
    onTogglePlayOn: ((Boolean) -> Unit)? = null,
    deleteLabel: String? = null,
    onDelete: (() -> Unit)? = null,
    deletedCount: Int = 0,
    onOpenDeleted: (() -> Unit)? = null,
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (mediaVolumePercent != null && onMediaVolumeChange != null) {
            SectionLabel("Media volume", top = 8.dp)
            LevelSlider(
                value = mediaVolumePercent,
                onValueChange = onMediaVolumeChange,
                contentDescription = "Media volume",
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
        if (playOn != null && onTogglePlayOn != null) {
            SectionLabel("Playback", top = if (mediaVolumePercent != null) 12.dp else 8.dp)
            SwitchRow(
                title = "Play on",
                subtitle = if (playOn) "Plays to the last track, then stops" else "Stops after the track",
                checked = playOn,
                onCheckedChange = onTogglePlayOn,
            )
        }
        if (deleteLabel != null && onDelete != null) {
            SectionLabel("Library", top = 24.dp)
            ListRow(
                title = deleteLabel,
                subtitle = "Moves to Deleted until you erase it",
                leading = { IconBadge(VibeIcons.Trash) },
                onClick = onDelete,
            )
        }
        if (deletedCount > 0 && onOpenDeleted != null) {
            ListRow(
                title = "Deleted",
                subtitle = deletedRowSub(deletedCount),
                leading = { IconBadge(VibeIcons.Trash) },
                onClick = onOpenDeleted,
            )
        }
    }
}

/** Native screen: Lyrics notice when Lyrics is tapped on `MusicNowPlaying` (no mockup). */
@Composable
fun ListenLyricsContent(
    trackTitle: String,
    artist: String,
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Lyrics",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SectionLabel(trackTitle, top = 8.dp)
        VibeText(
            text = artist,
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
        )
        Spacer(Modifier.height(24.dp))
        VibeText(
            text = "No lyrics stored for this track.",
            style = VibeTheme.type.bodySmall,
            alpha = VibeAlpha.Muted,
        )
    }
}

private fun deletedRowSub(count: Int): String = "$count, kept until you erase them"
