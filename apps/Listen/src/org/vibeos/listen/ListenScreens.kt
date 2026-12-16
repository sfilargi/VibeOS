/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.BackNote
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.FormField
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Scale
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow
import org.vibeos.rams.design.TimeRow
import java.time.ZoneId

/**
 * Music tab (`listen-music` & `listen-empty`):
 * Alphabetical albums under letter sections, square-corner covers, Search music below the Choice,
 * optional Deleted page row at list end, optional Player shortcut above the footer.
 */
@Composable
fun ColumnScope.ListenMusicContent(
    albums: List<Album>,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    loadedAlbumId: String? = null,
    hasLoadedMedia: Boolean = loadedAlbumId != null,
    deletedCount: Int = 0,
    totalAlbumCountOverride: Int? = null,
    onSelectTab: (Int) -> Unit = {},
    onOpenAlbum: (Album) -> Unit = {},
    onOpenPlayer: () -> Unit = {},
    onOpenDeleted: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header("Listen", onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Choice(null, listOf("Music", "Podcasts"), chosen = 0, onChoose = onSelectTab)

    if (albums.isEmpty() && searchQuery.isEmpty()) {
        Spacer(Modifier.height(28.dp))
        Label("No music in the Music folder of Files.", size = 17.sp, color = Rams.QuietInk)
        if (deletedCount > 0) {
            Spacer(Modifier.height(28.dp))
            Hairline()
            PageRow("Deleted", deletedRowSub(deletedCount), onClick = onOpenDeleted)
        }
        Spacer(Modifier.weight(1f))
        if (hasLoadedMedia) {
            PlayerPair(onOpenPlayer)
        }
        Footer {}
        return
    }

    Spacer(Modifier.height(8.dp))
    Field(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        placeholder = "Search music",
        modifier = Modifier.fillMaxWidth(),
        search = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        contentDescription = "Search music",
    )

    val grouped = remember(albums, searchQuery) {
        ListenFormatting.groupAlbumsAlphabetically(albums, searchQuery)
    }

    LazyColumn(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .clipToBounds(),
    ) {
        if (grouped.isEmpty()) {
            item(key = "empty_search") {
                Spacer(Modifier.height(28.dp))
                Label("No matching music.", size = 17.sp, color = Rams.QuietInk)
            }
        } else {
            for ((letter, letterAlbums) in grouped) {
                item(key = "section_$letter") {
                    Section(letter)
                }
                itemsIndexed(letterAlbums, key = { _, album -> album.id }) { idx, album ->
                    AlbumRow(
                        album = album,
                        loaded = album.id == loadedAlbumId,
                        line = idx < letterAlbums.lastIndex,
                        onClick = { onOpenAlbum(album) },
                    )
                }
            }
        }
        if (deletedCount > 0 && searchQuery.isBlank()) {
            item(key = "deleted_row") {
                Spacer(Modifier.height(28.dp))
                Hairline()
                PageRow("Deleted", deletedRowSub(deletedCount), onClick = onOpenDeleted)
            }
        }
    }

    if (hasLoadedMedia) {
        PlayerPair(onOpenPlayer)
    }
    Footer {
        val count = totalAlbumCountOverride ?: albums.size
        Label(ListenFormatting.formatAlbumCount(count), size = 15.sp, color = Rams.QuietInk)
    }
}

/**
 * Podcasts tab (`listen-podcasts`):
 * Episodes grouped by day in `TimeRow`s, orange `Light(true)` for unseen, Deleted at list end,
 * `N new` at footer left and `New podcast` forward act at footer right.
 */
@Composable
fun ColumnScope.ListenPodcastsContent(
    episodes: List<Episode>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    loadedEpisodeId: Long? = null,
    hasLoadedMedia: Boolean = loadedEpisodeId != null,
    deletedCount: Int = 0,
    isFetching: Boolean = false,
    fetchError: String? = null,
    onSelectTab: (Int) -> Unit = {},
    onOpenEpisode: (Episode) -> Unit = {},
    onOpenPlayer: () -> Unit = {},
    onOpenDeleted: () -> Unit = {},
    onNewPodcast: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header("Listen", onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Choice(null, listOf("Music", "Podcasts"), chosen = 1, onChoose = onSelectTab)

    val grouped = remember(episodes, nowMillis, zone) {
        ListenFormatting.groupEpisodesByDay(episodes, nowMillis, zone)
    }
    val newCount = remember(episodes) { episodes.count { it.isNew } }

    LazyColumn(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .clipToBounds(),
    ) {
        if (fetchError != null) {
            item(key = "fetch_error") {
                Spacer(Modifier.height(12.dp))
                Label(fetchError, size = 14.sp, color = Rams.Red)
            }
        }
        if (grouped.isEmpty()) {
            item(key = "empty_podcasts") {
                Spacer(Modifier.height(28.dp))
                Label(
                    if (isFetching) "Checking podcasts." else "No podcasts yet. Add a podcast by its address.",
                    size = 17.sp,
                    color = Rams.QuietInk,
                )
            }
        } else {
            for ((dayGroup, dayEpisodes) in grouped) {
                item(key = "day_${dayGroup.label}") {
                    Section(dayGroup.label)
                }
                itemsIndexed(dayEpisodes, key = { _, ep -> ep.id }) { idx, ep ->
                    EpisodeRow(
                        time = ListenFormatting.formatRowTime(ep.publishedAtMillis, nowMillis, zone),
                        episode = ep,
                        loaded = ep.id == loadedEpisodeId,
                        onClick = { onOpenEpisode(ep) },
                    )
                    if (idx < dayEpisodes.lastIndex) {
                        RowLine()
                    }
                }
            }
        }
        if (deletedCount > 0) {
            item(key = "deleted_row") {
                Spacer(Modifier.height(28.dp))
                Hairline()
                PageRow("Deleted", deletedRowSub(deletedCount), onClick = onOpenDeleted)
            }
        }
    }

    if (hasLoadedMedia) {
        PlayerPair(onOpenPlayer)
    }
    Footer {
        if (newCount > 0) {
            Label("$newCount new", size = 15.sp, color = Rams.QuietInk)
        }
        Spacer(Modifier.weight(1f))
        ForwardButton("New podcast", onClick = onNewPodcast)
    }
}

/**
 * Album page (`listen-album`):
 * Opened thing (`Header(null, back = "Listen")` + `Name`), `Play on` toggle, ordered track list,
 * `Delete` red side-act at footer left, and `Play` (from first track) at footer right.
 */
@Composable
fun ColumnScope.ListenAlbumContent(
    album: Album,
    loadedTrackId: String? = null,
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    onTogglePlayOn: (Boolean) -> Unit = {},
    onOpenTrack: (Int) -> Unit = {},
    onDeleteAlbum: () -> Unit = {},
    onPlayFromStart: () -> Unit = {},
) {
    Header(null, back = "Listen", onBack = onBack, onClose = onClose)
    Name(album.title)
    Spacer(Modifier.height(8.dp))
    Label(
        ListenFormatting.formatAlbumDetailState(album),
        size = 14.sp,
        color = Rams.QuietInk,
        tabular = true,
    )
    Spacer(Modifier.height(16.dp))
    Hairline()
    SwitchRow(
        title = "Play on",
        state = if (album.playOn) "Plays to the last track, then stops" else "Stops after the track",
        on = album.playOn,
        onToggle = onTogglePlayOn,
    )
    Hairline()
    Column(
        Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .clipToBounds(),
    ) {
        album.tracks.forEachIndexed { idx, track ->
            TrackRow(
                title = track.title,
                length = ListenFormatting.formatTrackLength(track.durationSeconds),
                loaded = track.id == loadedTrackId,
                onClick = { onOpenTrack(idx) },
            )
            if (idx < album.tracks.lastIndex) {
                Hairline()
            }
        }
    }
    Footer {
        HairlineButton("Delete", onClick = onDeleteAlbum, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        HairlineButton("Play", onClick = onPlayFromStart, modifier = Modifier.width(Grid.Button))
    }
}

/**
 * Track player (`listen-playing`):
 * Square cover, minute-tick `Position` scale (no redundant timestamp), live `Media` volume scale,
 * `Previous` / `Next` within the album, and `Play` / `Pause` at footer right.
 */
@Composable
fun ColumnScope.ListenTrackPlayerContent(
    album: Album,
    trackIndex: Int,
    positionSeconds: Int,
    isPlaying: Boolean,
    mediaVolumePercent: Int,
    errorMessage: String? = null,
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    onSeek: ((Int) -> Unit)? = null,
    onMediaVolumeChange: ((Int) -> Unit)? = null,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    onTogglePlayPause: () -> Unit = {},
) {
    val track = album.tracks[trackIndex]
    val duration = track.durationSeconds.coerceAtLeast(1)
    val (minor, major) = ListenFormatting.positionScaleSteps(duration)

    Header(null, back = album.title, onBack = onBack, onClose = onClose)
    Name(track.title)
    Spacer(Modifier.height(8.dp))
    Label(
        ListenFormatting.formatTrackPlayerState(album, trackIndex),
        size = 14.sp,
        color = Rams.QuietInk,
        tabular = true,
    )
    Spacer(Modifier.height(20.dp))
    CoverImage(
        coverPath = album.coverPath,
        plate = album.coverPlate,
        fallbackAudioPath = track.filePath,
    )
    Spacer(Modifier.height(20.dp))
    Scale(
        label = "Position",
        value = positionSeconds,
        length = duration,
        minorStep = minor,
        majorStep = major,
        onValue = onSeek,
    )
    Spacer(Modifier.height(8.dp))
    Scale(
        label = "Media",
        value = mediaVolumePercent,
        onValue = onMediaVolumeChange,
    )
    if (errorMessage != null) {
        Spacer(Modifier.height(8.dp))
        Label(errorMessage, size = 14.sp, color = Rams.Red)
    }
    Spacer(Modifier.weight(1f))
    PairRow(
        left = { HairlineButton("Previous", onClick = onPrevious, modifier = Modifier.width(Grid.Button)) },
        right = { HairlineButton("Next", onClick = onNext, modifier = Modifier.width(Grid.Button)) },
    )
    Footer {
        Spacer(Modifier.weight(1f))
        HairlineButton(
            text = if (isPlaying) "Pause" else "Play",
            onClick = onTogglePlayPause,
            modifier = Modifier.width(Grid.Button),
        )
    }
}

/**
 * Episode player (`listen-episode`):
 * Silent when opened, resumes from saved position on `Play`, stops at its end,
 * `−15 s` / `+15 s` in `PairRow`, `Delete` at footer left, `Play` / `Pause` at footer right.
 */
@Composable
fun ColumnScope.ListenEpisodePlayerContent(
    episode: Episode,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    positionSeconds: Int,
    isPlaying: Boolean,
    mediaVolumePercent: Int,
    errorMessage: String? = null,
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    onSeek: ((Int) -> Unit)? = null,
    onMediaVolumeChange: ((Int) -> Unit)? = null,
    onSkipBack: () -> Unit = {},
    onSkipForward: () -> Unit = {},
    onDeleteEpisode: () -> Unit = {},
    onTogglePlayPause: () -> Unit = {},
) {
    val duration = episode.durationSeconds.coerceAtLeast(1)
    val (minor, major) = ListenFormatting.positionScaleSteps(duration)

    Header(null, back = "Listen", onBack = onBack, onClose = onClose)
    Name(episode.title)
    Spacer(Modifier.height(8.dp))
    Label(
        ListenFormatting.formatEpisodePlayerState(episode, nowMillis, zone),
        size = 14.sp,
        color = Rams.QuietInk,
        tabular = true,
    )
    Spacer(Modifier.height(20.dp))
    CoverImage(episode.coverPath, episode.coverPlate)
    Spacer(Modifier.height(20.dp))
    Scale(
        label = "Position",
        value = positionSeconds,
        length = duration,
        minorStep = minor,
        majorStep = major,
        onValue = onSeek,
    )
    Spacer(Modifier.height(8.dp))
    Scale(
        label = "Media",
        value = mediaVolumePercent,
        onValue = onMediaVolumeChange,
    )
    if (errorMessage != null) {
        Spacer(Modifier.height(8.dp))
        Label(errorMessage, size = 14.sp, color = Rams.Red)
    }
    Spacer(Modifier.weight(1f))
    PairRow(
        left = { HairlineButton("\u221215 s", onClick = onSkipBack, modifier = Modifier.width(Grid.Button)) },
        right = { HairlineButton("+15 s", onClick = onSkipForward, modifier = Modifier.width(Grid.Button)) },
    )
    Footer {
        HairlineButton("Delete", onClick = onDeleteEpisode, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        HairlineButton(
            text = if (isPlaying) "Pause" else "Play",
            onClick = onTogglePlayPause,
            modifier = Modifier.width(Grid.Button),
        )
    }
}

/**
 * New podcast subscription form (`listen-new-podcast`):
 * Manual RSS/Atom address only, explicit on-open fetch notice, `Save` idle in `QuietInk` until non-empty.
 */
@Composable
fun ColumnScope.ListenNewPodcastContent(
    address: String = "",
    onAddressChange: (String) -> Unit = {},
    isSaving: Boolean = false,
    errorMessage: String? = null,
    onBack: () -> Unit = {},
    onSave: () -> Unit = {},
) {
    val canSave = address.isNotBlank() && !isSaving

    Header("New podcast", back = "Listen", close = false, onBack = onBack)
    Spacer(Modifier.height(16.dp))
    FormField(
        label = "Address",
        text = address,
        onTextChange = onAddressChange,
        example = "cityarchive.example/feed",
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { if (canSave) onSave() }),
    )
    Label(
        "Listen asks this address for new episodes when you open Podcasts, and at no other time.",
        size = 15.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.height(12.dp))
    BackNote("Back leaves Listen as it was.")
    if (errorMessage != null) {
        Spacer(Modifier.height(12.dp))
        Label(errorMessage, size = 14.sp, color = Rams.Red)
    }
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        HairlineButton(
            text = if (isSaving) "Saving" else "Save",
            onClick = onSave,
            color = if (canSave) Rams.Ink else Rams.QuietInk,
            enabled = canSave,
        )
    }
}

/**
 * Deleted list (`listen-deleted`):
 * Deleted albums and episodes newest-first, followed by `Section("Erase")` and `PageRow("Erase deleted", ...)`.
 */
@Composable
fun ColumnScope.ListenDeletedContent(
    deletedItems: List<DeletedItem>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    onOpenItem: (DeletedItem) -> Unit = {},
    onOpenErase: () -> Unit = {},
) {
    Header("Deleted", back = "Listen", onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))
    if (deletedItems.isEmpty()) {
        Label("No deleted items.", size = 17.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        return
    }
    Column(
        Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .clipToBounds(),
    ) {
        deletedItems.forEachIndexed { idx, item ->
            DeletedDetailRow(
                title = item.title,
                sub = ListenFormatting.formatDeletedRowSub(item, nowMillis, zone),
                onClick = { onOpenItem(item) },
            )
            if (idx < deletedItems.lastIndex) {
                Hairline()
            }
        }
        Section("Erase")
        val eraseSub = if (deletedItems.size == 1) {
            "1 item, from this phone, for good"
        } else {
            "All ${deletedItems.size}, from this phone, for good"
        }
        PageRow("Erase deleted", eraseSub, onClick = onOpenErase)
    }
}

/**
 * Deleted item detail (`listen-deleted-episode` / deleted album):
 * Shows cover and deleted timestamp with no player, and `Put back` as the forward act.
 */
@Composable
fun ColumnScope.ListenDeletedDetailContent(
    item: DeletedItem,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    onPutBack: () -> Unit = {},
) {
    Header(null, back = "Deleted", onBack = onBack, onClose = onClose)
    Name(item.title)
    Spacer(Modifier.height(8.dp))
    Label(
        ListenFormatting.formatDeletedDetailState(item, nowMillis, zone),
        size = 14.sp,
        color = Rams.QuietInk,
        tabular = true,
    )
    Spacer(Modifier.height(20.dp))
    val fallbackAudio = (item as? DeletedItem.DeletedAlbum)?.album?.tracks?.firstOrNull()?.filePath
    CoverImage(
        coverPath = item.coverPath,
        plate = item.coverPlate,
        fallbackAudioPath = fallbackAudio,
    )
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back", onClick = onPutBack)
    }
}

/**
 * Step 2 of permanent Erase (`listen-erase`):
 * Plain-English statement of what is lost and filled red `Erase N` (`main = true`) at footer left.
 */
@Composable
fun ColumnScope.ListenEraseContent(
    deletedCount: Int,
    errorMessage: String? = null,
    onBack: () -> Unit = {},
    onConfirmErase: () -> Unit = {},
) {
    Header("Erase deleted", back = "Deleted", close = false, onBack = onBack)
    Spacer(Modifier.height(16.dp))
    val summary = if (deletedCount == 1) {
        "1 deleted item will be erased from this phone for good. It cannot be put back."
    } else {
        "$deletedCount deleted items will be erased from this phone for good. They cannot be put back."
    }
    Label(summary, size = 17.sp, color = Rams.Ink)
    if (errorMessage != null) {
        Spacer(Modifier.height(12.dp))
        Label(errorMessage, size = 14.sp, color = Rams.Red)
    }
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton(
            text = "Erase $deletedCount",
            onClick = onConfirmErase,
            color = Rams.Red,
            main = true,
        )
    }
}

/* Private parts matching mockup/apps/Listen.kt geometry. */

private fun deletedRowSub(count: Int): String = "$count, kept until you erase them"

@Composable
private fun PlayerPair(onOpenPlayer: () -> Unit) =
    PairRow({ HairlineButton("Player", onClick = onOpenPlayer, modifier = Modifier.width(Grid.Button)) }, {})

@Composable
private fun InThePlayer() {
    Spacer(Modifier.width(8.dp))
    Label("In the player", size = 13.sp, color = Rams.QuietInk)
}

@Composable
private fun AlbumRow(
    album: Album,
    loaded: Boolean,
    line: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverThumbnail(
            coverPath = album.coverPath,
            plate = album.coverPlate,
            fallbackAudioPath = album.tracks.firstOrNull()?.filePath,
        )
        Spacer(Modifier.width(Grid.Text - Grid.Tile))
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(album.title, size = 17.sp, maxLines = 1, ellipsis = true)
                if (loaded) InThePlayer()
            }
            Label(
                ListenFormatting.formatAlbumSub(album.artist, album.year),
                size = 13.sp,
                color = Rams.QuietInk,
                tabular = true,
                maxLines = 1,
                ellipsis = true,
            )
        }
    }
    if (line) RowLine()
}

@Composable
private fun EpisodeRow(
    time: String,
    episode: Episode,
    loaded: Boolean,
    onClick: () -> Unit,
) {
    TimeRow(time = time, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(episode.podcastTitle, size = 17.sp, weight = FontWeight.Medium, maxLines = 1, ellipsis = true)
            if (loaded) InThePlayer()
            Spacer(Modifier.weight(1f))
            if (episode.isNew) Light(on = true)
        }
        Spacer(Modifier.height(2.dp))
        Label(episode.title, size = 15.sp, maxLines = 2, ellipsis = true)
    }
}

@Composable
private fun TrackRow(
    title: String,
    length: String,
    loaded: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(Grid.Row)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Label(title, size = 17.sp, maxLines = 1, ellipsis = true)
            if (loaded) Label("In the player", size = 13.sp, color = Rams.QuietInk)
        }
        Label(length, size = 15.sp, color = Rams.QuietInk, tabular = true)
    }
}

@Composable
private fun DeletedDetailRow(
    title: String,
    sub: String,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Grid.Row)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Label(title, size = 17.sp, maxLines = 1, ellipsis = true)
        Label(sub, size = 13.sp, color = Rams.QuietInk, tabular = true, maxLines = 1, ellipsis = true)
    }
}
