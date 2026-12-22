/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.PinnedListScreen
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.floatingSurface
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeListContentPadding
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.theme.vibeTopExtraInsets
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.min

typealias MediaSlot = @Composable (item: MediaItem, isThumbnail: Boolean, modifier: Modifier) -> Unit

private val PlaybackSpeeds = listOf(0.5f to "0.5×", 1f to "1×", 1.25f to "1.25×", 1.5f to "1.5×", 2f to "2×")

// =================================================================================================
// 1. PhotosGrid (mockup PhotosGrid.dc.html)
// =================================================================================================

/**
 * Photos › all photos by day (mockup `PhotosGrid`).
 * 3-column square grid with 4 dp gap and 6 dp rounded corners, day section headers,
 * floating Photos / Albums / Search bottom bar. Long-pressing any tile enters Select mode.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotosGridScreen(
    dayGroups: List<DayGroup>,
    onOpenItem: (MediaItem) -> Unit = {},
    onLongPressItem: (MediaItem) -> Unit = {},
    onSelectTab: (PhotosSectionTab) -> Unit = {},
    onAccount: () -> Unit = {},
    onClose: () -> Unit = {},
    statusNotice: String? = null,
    showVideoBadge: Boolean = true,
    mediaSlot: MediaSlot = { item, isThumb, mod -> MediaStoreImage(item, isThumb, mod) },
) {
    val d = VibeTheme.dimens
    val tileShape = RoundedCornerShape(6.dp)

    VibeScreen {
        if (dayGroups.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = d.pageMargin)
                    .windowInsetsPadding(vibeTopExtraInsets())
                    .padding(top = d.listTop + 16.dp, bottom = 140.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VibeText("No photos yet", VibeTheme.type.body, alpha = VibeAlpha.Muted)
                VibeText(
                    "Photos and videos on this phone appear here.",
                    VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = d.pageMargin),
                contentPadding = vibeListContentPadding(top = d.listTop, bottom = 140.dp),
            ) {
                if (statusNotice != null) {
                    item(key = "status_notice") {
                        VibeText(
                            text = statusNotice,
                            style = VibeTheme.type.supporting,
                            alpha = VibeAlpha.Muted,
                            modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                        )
                    }
                }
                dayGroups.forEachIndexed { groupIndex, group ->
                    item(key = "day_hdr:$groupIndex:${group.label}") {
                        SectionLabel(group.label, top = 16.dp)
                    }
                    val rows = group.items.chunked(3)
                    items(
                        items = rows.indices.toList(),
                        key = { rowIdx -> "day_row:$groupIndex:${rows[rowIdx].first().id}" },
                    ) { rowIdx ->
                        val row = rows[rowIdx]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (rowIdx < rows.lastIndex) 4.dp else 0.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            row.forEach { item ->
                                val label = item.displayName.ifBlank {
                                    if (item.isVideo) "Video ${item.id}" else "Photo ${item.id}"
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(tileShape)
                                        .combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = LocalIndication.current,
                                            role = Role.Button,
                                            onClick = { onOpenItem(item) },
                                            onLongClick = { onLongPressItem(item) },
                                        )
                                        .semantics { contentDescription = label },
                                ) {
                                    mediaSlot(item, true, Modifier.fillMaxSize())
                                    if (showVideoBadge && item.isVideo) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(6.dp)
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(VibeTheme.colors.background.copy(alpha = 0.72f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            VibeIcon(VibeIcons.Play, 11.dp)
                                        }
                                    }
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(title = "Photos", nav = HeaderNav.home(onClose)) {
                CircleIconButton(VibeIcons.User, "Account", onClick = onAccount)
            }
        }

        PhotosBottomTabs(
            selectedTab = PhotosSectionTab.Photos,
            onSelectTab = onSelectTab,
        )
    }
}

// =================================================================================================
// 2. PhotosAlbums (mockup PhotosAlbums.dc.html)
// =================================================================================================

/**
 * Photos › albums and utilities (mockup `PhotosAlbums`).
 * 2-column album grid (18 dp rounded outlined covers, name, item count), Utilities section
 * (Archive, Trash, Locked folder), floating Photos / Albums / Search bottom bar.
 */
@Composable
fun PhotosAlbumsScreen(
    albums: List<AlbumSummary>,
    trashSubtitle: String,
    onOpenAlbum: (AlbumSummary) -> Unit = {},
    onNewAlbum: () -> Unit = {},
    onOpenArchive: () -> Unit = {},
    onOpenTrash: () -> Unit = {},
    onOpenLockedFolder: () -> Unit = {},
    onSelectTab: (PhotosSectionTab) -> Unit = {},
    onClose: () -> Unit = {},
    statusNotice: String? = null,
    mediaSlot: MediaSlot = { item, isThumb, mod -> MediaStoreImage(item, isThumb, mod) },
) {
    val coverShape = RoundedCornerShape(18.dp)

    ListScreen(
        header = {
            ScreenHeader(title = "Albums", nav = HeaderNav.home(onClose)) {
                CircleIconButton(VibeIcons.Plus, "New album", onClick = onNewAlbum)
            }
        },
        bottomPadding = 140.dp,
        overlay = {
            PhotosBottomTabs(
                selectedTab = PhotosSectionTab.Albums,
                onSelectTab = onSelectTab,
            )
        },
    ) {
        if (statusNotice != null) {
            VibeText(
                text = statusNotice,
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
        if (albums.isEmpty()) {
            VibeText(
                text = "No albums yet",
                style = VibeTheme.type.body,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            PhotosEqualGrid(albums, columns = 2, spacing = 16.dp) { album ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .vibeClickable({ onOpenAlbum(album) }),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PhotosFramedBox(
                        shape = coverShape,
                        outlined = true,
                        backgroundColor = if (album.coverItem == null) {
                            VibeTheme.colors.content.copy(alpha = VibeAlpha.Tint)
                        } else {
                            VibeTheme.colors.background
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .semantics {
                                contentDescription = "${album.name} album"
                                role = Role.Image
                            },
                    ) {
                        val cover = album.coverItem
                        if (cover != null) {
                            mediaSlot(cover, true, Modifier.fillMaxSize())
                        } else {
                            VibeIcon(
                                icon = if (album.kind == AlbumKind.Videos) VibeIcons.Video else VibeIcons.Image,
                                size = 28.dp,
                            )
                        }
                    }
                    VibeText(album.name, VibeTheme.type.label)
                    VibeText(
                        PhotosFormatting.formatAlbumCount(album.itemCount),
                        VibeTheme.type.meta,
                        alpha = VibeAlpha.Muted,
                    )
                }
            }
        }
        SectionLabel("Utilities", top = 24.dp)
        ListRow(
            title = "Archive",
            leading = { IconBadge(VibeIcons.Archive) },
            onClick = onOpenArchive,
        )
        ListRow(
            title = "Trash",
            subtitle = trashSubtitle,
            leading = { IconBadge(VibeIcons.Trash) },
            onClick = onOpenTrash,
        )
        ListRow(
            title = "Locked folder",
            leading = { IconBadge(VibeIcons.Lock) },
            onClick = onOpenLockedFolder,
        )
    }
}

// =================================================================================================
// 3. PhotoView (mockup PhotoView.dc.html)
// =================================================================================================

/**
 * Photos › single photo viewer (mockup `PhotoView`).
 * Full-width zoomable photo centered between 120 dp top and 180 dp bottom, metadata caption at
 * 132 dp bottom, floating bottom action bar (Share, Edit, Favorite, Delete), and untitled header
 * with Back, Cast, and More options.
 */
@Composable
fun PhotoViewScreen(
    item: MediaItem,
    caption: String,
    backContentDescription: String = "Back",
    hasEarlier: Boolean = false,
    hasLater: Boolean = false,
    canDelete: Boolean = true,
    canFavorite: Boolean = true,
    aspectRatioOverride: Float? = null,
    showPlaceholderIcon: Boolean = false,
    onBack: () -> Unit = {},
    onEarlier: () -> Unit = {},
    onLater: () -> Unit = {},
    onShare: () -> Unit = {},
    onEdit: () -> Unit = {},
    onToggleFavorite: () -> Unit = {},
    onDelete: () -> Unit = {},
    onCast: () -> Unit = {},
    onTransformChanged: ((PhotoZoomMath.ZoomTransform) -> Unit)? = null,
    statusNotice: String? = null,
    mediaSlot: MediaSlot = { media, isThumb, mod -> MediaStoreImage(media, isThumb, mod) },
) {
    val margin = VibeTheme.dimens.pageMargin
    var showInfoOverlay by remember(item.id) { mutableStateOf(false) }

    VibeScreen {
        // Centered zoomable photo between 120 dp top and 180 dp bottom.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 120.dp, bottom = 180.dp),
            contentAlignment = Alignment.Center,
        ) {
            val frameRatio = aspectRatioOverride ?: item.aspectRatio
            ZoomablePhotoBox(
                item = item,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(frameRatio)
                    .vibeQuietBorder(RectangleShape)
                    .semantics {
                        contentDescription = item.displayName.ifBlank { "Photo" }
                        role = Role.Image
                    },
                hasEarlier = hasEarlier,
                hasLater = hasLater,
                onEarlier = onEarlier,
                onLater = onLater,
                onDismiss = onBack,
                onTransformChanged = onTransformChanged,
            ) {
                mediaSlot(item, false, Modifier.fillMaxSize())
                if (showPlaceholderIcon) {
                    VibeIcon(VibeIcons.Image, 40.dp, modifier = Modifier.align(Alignment.Center))
                }
            }
        }

        VibeText(
            text = statusNotice ?: caption,
            style = vibeTextStyle(15.sp),
            alpha = VibeAlpha.Quiet,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = margin, end = margin, bottom = 132.dp),
        )

        BottomFloating {
            BottomBar {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleIconButton(VibeIcons.Share, "Share", onClick = onShare)
                    CircleIconButton(VibeIcons.Pen, "Edit", onClick = onEdit)
                    if (canFavorite) {
                        CircleIconButton(
                            icon = if (item.isFavorite) VibeIcons.StarFilled else VibeIcons.Star,
                            contentDescription = if (item.isFavorite) "Remove favorite" else "Favorite",
                            onClick = onToggleFavorite,
                            filled = item.isFavorite,
                        )
                    }
                    if (canDelete) {
                        CircleIconButton(VibeIcons.Trash, "Delete", onClick = onDelete)
                    }
                }
            }
        }

        if (showInfoOverlay) {
            val infoShape = RoundedCornerShape(18.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 108.dp, end = margin, start = margin)
                    .fillMaxWidth()
                    .floatingSurface(infoShape)
                    .clip(infoShape)
                    .vibeOutline(infoShape)
                    .padding(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    VibeText(
                        text = item.displayName.ifBlank { "Photo details" },
                        style = VibeTheme.type.label,
                    )
                    val metaLine = buildList {
                        if (item.width > 0 && item.height > 0) add("${item.width} × ${item.height}")
                        val sizeText = PhotosFormatting.formatSize(item.sizeBytes)
                        if (sizeText.isNotEmpty()) add(sizeText)
                        item.lensLabel?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }.joinToString(" · ")
                    if (metaLine.isNotEmpty()) {
                        VibeText(metaLine, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
                    }
                    if (hasEarlier || hasLater) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (hasEarlier) {
                                PillButton(
                                    text = "Earlier",
                                    onClick = {
                                        showInfoOverlay = false
                                        onEarlier()
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (hasLater) {
                                PillButton(
                                    text = "Later",
                                    onClick = {
                                        showInfoOverlay = false
                                        onLater()
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }

        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(
                title = "",
                nav = HeaderNav.back(onBack, label = backContentDescription),
            ) {
                CircleIconButton(VibeIcons.Cast, "Cast", onClick = onCast)
                CircleIconButton(
                    icon = VibeIcons.MoreVertical,
                    contentDescription = "More options",
                    onClick = { showInfoOverlay = !showInfoOverlay },
                )
            }
        }
    }
}

// =================================================================================================
// 4. VideoLibrary (mockup VideoLibrary.dc.html)
// =================================================================================================

/** A clip card rendered in `VideoLibraryScreen`. */
data class VideoLibraryItem(
    val media: MediaItem,
    val title: String,
    val info: String,
)

/** Featured continue-watching entry in `VideoLibraryScreen`. */
data class ContinueWatchingEntry(
    val media: MediaItem,
    val title: String,
    val progress: Float,
)

/**
 * Videos › library (mockup `VideoLibrary`).
 * Optional Continue watching 16:9 hero with orange progress bar, followed by a 2-column
 * All videos 16:9 grid. Inline search toggles from the header Search button.
 */
@Composable
fun VideoLibraryScreen(
    videos: List<VideoLibraryItem>,
    continueWatching: ContinueWatchingEntry? = null,
    onOpenVideo: (MediaItem) -> Unit = {},
    onBack: () -> Unit = {},
    mediaSlot: MediaSlot = { item, isThumb, mod -> MediaStoreImage(item, isThumb, mod) },
    initialSearchOpen: Boolean = false,
    scrollState: ScrollState = rememberScrollState(),
) {
    var searchOpen by remember { mutableStateOf(initialSearchOpen) }
    var searchQuery by remember { mutableStateOf("") }

    val filteredVideos = remember(videos, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            videos
        } else {
            videos.filter {
                it.title.lowercase().contains(q) || it.info.lowercase().contains(q)
            }
        }
    }

    PinnedListScreen(
        header = { halo ->
            ScreenHeader(title = "Videos", nav = HeaderNav.home(onBack), halo = halo) {
                CircleIconButton(
                    icon = if (searchOpen) VibeIcons.Close else VibeIcons.Search,
                    contentDescription = if (searchOpen) "Close search" else "Search videos",
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) searchQuery = ""
                    },
                )
            }
        },
        pinned = if (searchOpen) {
            {
                PhotosSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = "Search videos",
                )
            }
        } else {
            null
        },
        pinnedBottomGap = 12.dp,
        scrollState = scrollState,
    ) {
        if (continueWatching != null && searchQuery.isBlank()) {
            SectionLabel("Continue watching", top = 8.dp)
            Column(
                modifier = Modifier
                    .vibeClickable({ onOpenVideo(continueWatching.media) })
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PhotosFramedBox(
                    shape = RoundedCornerShape(20.dp),
                    outlined = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .semantics {
                            contentDescription = continueWatching.title
                            role = Role.Image
                        },
                ) {
                    mediaSlot(continueWatching.media, false, Modifier.fillMaxSize())
                    VibeIcon(VibeIcons.Play, 36.dp)
                }
                VibeText(continueWatching.title, vibeTextStyle(18.sp))
                VideoProgressBar(continueWatching.progress)
            }
        }

        SectionLabel("All videos", top = 8.dp)
        if (filteredVideos.isEmpty()) {
            VibeText(
                text = if (searchQuery.isBlank()) "No videos yet" else "No matching videos",
                style = VibeTheme.type.body,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            PhotosEqualGrid(filteredVideos, columns = 2, spacing = 16.dp) { clip ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .vibeClickable({ onOpenVideo(clip.media) }),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PhotosFramedBox(
                        shape = RoundedCornerShape(14.dp),
                        outlined = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .semantics {
                                contentDescription = clip.title
                                role = Role.Image
                            },
                    ) {
                        mediaSlot(clip.media, true, Modifier.fillMaxSize())
                        VibeIcon(VibeIcons.Play, 22.dp)
                    }
                    VibeText(clip.title, vibeTextStyle(15.sp))
                    VibeText(clip.info, VibeTheme.type.meta, alpha = VibeAlpha.Muted)
                }
            }
        }
    }
}

// =================================================================================================
// 5. VideoPlayer (mockup VideoPlayer.dc.html)
// =================================================================================================

/**
 * Videos › player (mockup `VideoPlayer`).
 * 16:9 rounded video frame at top 132 dp, calibrated `ScaleSlider` position ruler at top 360 dp,
 * transport row (-10 s, 84 dp cream Play/Pause, +10 s) at top 450 dp, and four option rows
 * (Quality, Subtitles, Speed, Share) at top 576 dp. Never autoplays.
 */
@Composable
fun VideoPlayerScreen(
    item: MediaItem,
    initialPositionSeconds: Int = 0,
    durationSecondsOverride: Int? = null,
    backContentDescription: String = "Back",
    showPlaceholderIcon: Boolean = false,
    useRealVideoView: Boolean = true,
    onSaveProgress: (positionSeconds: Int, durationSeconds: Int) -> Unit = { _, _ -> },
    onShare: () -> Unit = {},
    onCast: () -> Unit = {},
    onBack: () -> Unit = {},
    mediaSlot: MediaSlot = { media, isThumb, mod -> MediaStoreImage(media, isThumb, mod) },
) {
    var durationSeconds by remember(item.id, durationSecondsOverride) {
        mutableIntStateOf(
            (durationSecondsOverride ?: ((item.durationMillis + 500L) / 1000L).toInt()).coerceAtLeast(1),
        )
    }
    var positionSeconds by remember(item.id, initialPositionSeconds) {
        mutableIntStateOf(initialPositionSeconds.coerceIn(0, durationSeconds))
    }
    var playing by remember(item.id) { mutableStateOf(false) }
    var seekVersion by remember(item.id) { mutableIntStateOf(0) }
    var speedIndex by remember(item.id) { mutableIntStateOf(1) } // 1x
    var statusNotice by remember(item.id) { mutableStateOf<String?>(null) }

    val (speedValue, speedLabel) = PlaybackSpeeds[speedIndex]
    val qualityLabel = remember(item.width, item.height) {
        PhotosFormatting.formatVideoQuality(item.width, item.height)
    }

    // Fallback timer when running without a live VideoView (e.g. host tests / mockup mode).
    LaunchedEffect(playing, useRealVideoView, durationSeconds) {
        if (!playing || useRealVideoView) return@LaunchedEffect
        while (playing) {
            delay(1000L)
            val next = min(durationSeconds, positionSeconds + 1)
            positionSeconds = next
            onSaveProgress(next, durationSeconds)
            if (next >= durationSeconds) {
                playing = false
            }
        }
    }

    fun seekTo(target: Int) {
        val clamped = target.coerceIn(0, durationSeconds)
        positionSeconds = clamped
        seekVersion += 1
        onSaveProgress(clamped, durationSeconds)
    }

    VibeScreen {
        PhotosFramedBox(
            shape = RoundedCornerShape(20.dp),
            outlined = true,
            modifier = Modifier
                .padding(top = 132.dp, start = 24.dp, end = 24.dp)
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .semantics {
                    contentDescription = "Video: ${PhotosFormatting.formatVideoTitle(item)}"
                    role = Role.Image
                },
        ) {
            if (useRealVideoView && playing) {
                InlineV5VideoPlayer(
                    uriString = item.contentUri,
                    playing = true,
                    seekToSeconds = positionSeconds,
                    seekVersion = seekVersion,
                    playbackSpeed = speedValue,
                    onPositionChanged = { sec ->
                        positionSeconds = sec.coerceIn(0, durationSeconds)
                        onSaveProgress(positionSeconds, durationSeconds)
                    },
                    onDurationKnown = { dur ->
                        if (dur > 0) durationSeconds = dur
                    },
                    onFinished = {
                        playing = false
                        onSaveProgress(positionSeconds, durationSeconds)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                mediaSlot(item, false, Modifier.fillMaxSize())
                if (showPlaceholderIcon) {
                    VibeIcon(VibeIcons.Video, 40.dp)
                }
            }
        }

        VideoPositionRuler(
            positionSeconds = positionSeconds,
            durationSeconds = durationSeconds,
            onSeekSeconds = ::seekTo,
            modifier = Modifier.padding(top = 360.dp, start = 24.dp, end = 24.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 450.dp, start = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(
                icon = VibeIcons.SkipBack,
                contentDescription = "Back 10 seconds",
                onClick = { seekTo(positionSeconds - 10) },
                size = 56.dp,
                iconSize = 22.dp,
            )
            VideoPlayButton(
                playing = playing,
                onToggle = {
                    if (!playing && positionSeconds >= durationSeconds) {
                        seekTo(0)
                    }
                    playing = !playing
                    if (!playing) onSaveProgress(positionSeconds, durationSeconds)
                },
            )
            CircleIconButton(
                icon = VibeIcons.SkipForward,
                contentDescription = "Forward 10 seconds",
                onClick = { seekTo(positionSeconds + 10) },
                size = 56.dp,
                iconSize = 22.dp,
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = 576.dp, start = 24.dp, end = 24.dp),
        ) {
            ListRow(
                title = "Quality",
                onClick = { statusNotice = "Playing original file ($qualityLabel)" },
                leading = { IconBadge(VibeIcons.Sliders) },
                trailing = { RowValue(qualityLabel) },
            )
            ListRow(
                title = "Subtitles",
                onClick = { statusNotice = "No subtitle tracks available" },
                leading = { IconBadge(VibeIcons.Type) },
                trailing = { RowValue("Off") },
            )
            ListRow(
                title = "Speed",
                onClick = {
                    speedIndex = (speedIndex + 1) % PlaybackSpeeds.size
                    statusNotice = null
                },
                leading = { IconBadge(VibeIcons.Clock) },
                trailing = { RowValue(speedLabel) },
            )
            ListRow(
                title = "Share",
                onClick = {
                    playing = false
                    onSaveProgress(positionSeconds, durationSeconds)
                    onShare()
                },
                leading = { IconBadge(VibeIcons.Share) },
            )
            if (statusNotice != null) {
                VibeText(
                    text = statusNotice.orEmpty(),
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        ScreenHeader(
            title = "Now playing",
            nav = HeaderNav.back(
                onClick = {
                    playing = false
                    onSaveProgress(positionSeconds, durationSeconds)
                    onBack()
                },
                label = backContentDescription,
            ),
        ) {
            CircleIconButton(
                icon = VibeIcons.Cast,
                contentDescription = "Cast",
                onClick = {
                    onCast()
                    statusNotice = "Casting is not available on this device"
                },
            )
        }
    }
}

// =================================================================================================
// 6. Native non-mockup screens in VibeOS v5 look
// =================================================================================================

/** Search tab: filter photos and videos by name, album, date, lens, or type. */
@Composable
fun PhotosSearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    results: List<MediaItem>,
    onOpenItem: (MediaItem) -> Unit = {},
    onSelectTab: (PhotosSectionTab) -> Unit = {},
    onClose: () -> Unit = {},
    mediaSlot: MediaSlot = { item, isThumb, mod -> MediaStoreImage(item, isThumb, mod) },
    scrollState: ScrollState = rememberScrollState(),
) {
    val tileShape = RoundedCornerShape(6.dp)

    PinnedListScreen(
        header = { halo ->
            ScreenHeader(title = "Search", nav = HeaderNav.home(onClose), halo = halo)
        },
        pinned = {
            PhotosSearchBar(
                query = query,
                onQueryChange = onQueryChange,
                placeholder = "Search photos, albums, dates",
            )
        },
        pinnedBottomGap = 16.dp,
        bottomPadding = 140.dp,
        scrollState = scrollState,
        overlay = {
            PhotosBottomTabs(
                selectedTab = PhotosSectionTab.Search,
                onSelectTab = onSelectTab,
            )
        },
    ) {
        val sectionText = if (query.isBlank()) {
            "Recent (${results.size})"
        } else {
            "Results (${results.size})"
        }
        SectionLabel(sectionText, top = 8.dp)

        if (results.isEmpty()) {
            VibeText(
                text = "No matching photos or videos.",
                style = VibeTheme.type.body,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            PhotosEqualGrid(results, columns = 3, spacing = 4.dp) { item ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(tileShape)
                        .vibeClickable(
                            onClick = { onOpenItem(item) },
                            label = item.displayName.ifBlank { if (item.isVideo) "Video" else "Photo" },
                        ),
                ) {
                    mediaSlot(item, true, Modifier.fillMaxSize())
                }
            }
        }
    }
}

/** Single album grid opened from `PhotosAlbumsScreen`. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotosAlbumDetailScreen(
    albumName: String,
    dayGroups: List<DayGroup>,
    onOpenItem: (MediaItem) -> Unit = {},
    onEnterSelect: () -> Unit = {},
    onLongPressItem: (MediaItem) -> Unit = {},
    onBack: () -> Unit = {},
    mediaSlot: MediaSlot = { item, isThumb, mod -> MediaStoreImage(item, isThumb, mod) },
) {
    val d = VibeTheme.dimens
    val tileShape = RoundedCornerShape(6.dp)

    VibeScreen {
        if (dayGroups.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = d.pageMargin)
                    .windowInsetsPadding(vibeTopExtraInsets())
                    .padding(top = d.listTop + 16.dp),
            ) {
                VibeText("No items in $albumName.", VibeTheme.type.body, alpha = VibeAlpha.Muted)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = d.pageMargin),
                contentPadding = vibeListContentPadding(top = d.listTop, bottom = d.listBottom),
            ) {
                dayGroups.forEachIndexed { groupIndex, group ->
                    item(key = "alb_hdr:$groupIndex:${group.label}") {
                        SectionLabel(group.label, top = 16.dp)
                    }
                    val rows = group.items.chunked(3)
                    items(
                        items = rows.indices.toList(),
                        key = { rowIdx -> "alb_row:$groupIndex:${rows[rowIdx].first().id}" },
                    ) { rowIdx ->
                        val row = rows[rowIdx]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (rowIdx < rows.lastIndex) 4.dp else 0.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            row.forEach { item ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(tileShape)
                                        .combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = LocalIndication.current,
                                            role = Role.Button,
                                            onClick = { onOpenItem(item) },
                                            onLongClick = { onLongPressItem(item) },
                                        ),
                                ) {
                                    mediaSlot(item, true, Modifier.fillMaxSize())
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(
                title = albumName,
                nav = HeaderNav.back(onBack, label = "Back to Albums"),
                titleStyle = VibeTheme.type.titleMedium,
            ) {
                if (dayGroups.isNotEmpty()) {
                    CircleIconButton(VibeIcons.Check, "Select items", onClick = onEnterSelect)
                }
            }
        }
    }
}

/** Multi-select mode for batch Delete and Share, styled in VibeOS v5. */
@Composable
fun PhotosSelectScreen(
    dayGroups: List<DayGroup>,
    selectedIds: Set<Long>,
    zone: ZoneId = ZoneId.systemDefault(),
    onToggleSelect: (MediaItem) -> Unit = {},
    onDeleteSelected: () -> Unit = {},
    onShareSelected: () -> Unit = {},
    onBack: () -> Unit = {},
    mediaSlot: MediaSlot = { item, isThumb, mod -> MediaStoreImage(item, isThumb, mod) },
) {
    val d = VibeTheme.dimens
    val tileShape = RoundedCornerShape(6.dp)
    val hasSelection = selectedIds.isNotEmpty()

    VibeScreen {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = d.pageMargin),
            contentPadding = vibeListContentPadding(top = d.listTop, bottom = 140.dp),
        ) {
            dayGroups.forEachIndexed { groupIndex, group ->
                item(key = "sel_hdr:$groupIndex:${group.label}") {
                    SectionLabel(group.label, top = 16.dp)
                }
                val rows = group.items.chunked(3)
                items(
                    items = rows.indices.toList(),
                    key = { rowIdx -> "sel_row:$groupIndex:${rows[rowIdx].first().id}" },
                ) { rowIdx ->
                    val row = rows[rowIdx]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = if (rowIdx < rows.lastIndex) 4.dp else 0.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        row.forEach { item ->
                            val chosen = item.id in selectedIds
                            val timeCaption = PhotosFormatting.formatGridTime(item.takenAtMillis, zone)
                            val desc = buildString {
                                append(if (item.isVideo) "Video" else "Photo")
                                append(" ")
                                append(timeCaption)
                                append(if (chosen) ", selected" else ", not selected")
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(tileShape)
                                    .then(if (chosen) Modifier.vibeOutline(tileShape) else Modifier)
                                    .vibeClickable(
                                        onClick = { onToggleSelect(item) },
                                        role = Role.Checkbox,
                                        label = desc,
                                    ),
                            ) {
                                mediaSlot(item, true, Modifier.fillMaxSize())
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (chosen) {
                                                VibeTheme.colors.accent
                                            } else {
                                                VibeTheme.colors.background.copy(alpha = 0.72f)
                                            },
                                        )
                                        .then(if (!chosen) Modifier.vibeOutline(CircleShape) else Modifier),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (chosen) {
                                        VibeIcon(VibeIcons.Check, 14.dp, tint = VibeTheme.colors.onContent)
                                    }
                                }
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        Box(Modifier.align(Alignment.TopStart)) {
            val title = if (hasSelection) "${selectedIds.size} selected" else "Select"
            ScreenHeader(
                title = title,
                nav = HeaderNav.back(onBack, label = "Back to Photos"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        }

        BottomFloating {
            BottomBar {
                PillButton(
                    text = if (hasSelection) "Delete ${selectedIds.size}" else "Delete",
                    onClick = if (hasSelection) onDeleteSelected else null,
                    modifier = Modifier.weight(1f),
                    icon = VibeIcons.Trash,
                    iconSize = 18.dp,
                )
                PillButton(
                    text = "Share",
                    onClick = if (hasSelection) onShareSelected else null,
                    filled = hasSelection,
                    modifier = Modifier.weight(1f),
                    icon = VibeIcons.Share,
                    iconSize = 18.dp,
                )
            }
        }
    }
}

/** Deterministic Share screen in VibeOS v5 (In Messages, In Mail, In Files). */
@Composable
fun PhotosShareScreen(
    items: List<MediaItem>,
    backLabel: String = "Photos",
    onShareTo: (ShareTarget) -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Share",
                nav = HeaderNav.back(onBack, label = "Back to $backLabel"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        val summary = PhotosFormatting.formatShareSummary(items)
        if (summary.isNotEmpty()) {
            VibeText(
                text = summary,
                style = VibeTheme.type.bodySmall,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
            )
        }
        ShareTarget.entries.forEach { target ->
            val icon = when (target) {
                ShareTarget.Messages -> VibeIcons.Message
                ShareTarget.Mail -> VibeIcons.Mail
                ShareTarget.Files -> VibeIcons.Folder
            }
            ListRow(
                title = target.title,
                subtitle = target.subtitle,
                leading = { IconBadge(icon) },
                onClick = { onShareTo(target) },
            )
        }
    }
}

/** Trash / Deleted items grid in VibeOS v5, grouped by deletion day with 2-step Erase entry. */
@Composable
fun PhotosDeletedScreen(
    deletedGroups: List<DayGroup>,
    totalDeletedCount: Int,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenDeletedItem: (MediaItem) -> Unit = {},
    onOpenErase: () -> Unit = {},
    onBack: () -> Unit = {},
    mediaSlot: MediaSlot = { item, isThumb, mod -> MediaStoreImage(item, isThumb, mod) },
) {
    val tileShape = RoundedCornerShape(6.dp)

    ListScreen(
        header = {
            ScreenHeader(
                title = "Trash",
                nav = HeaderNav.back(onBack, label = "Back to Albums"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (deletedGroups.isEmpty()) {
            VibeText(
                text = "Trash is empty.",
                style = VibeTheme.type.body,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 16.dp),
            )
            VibeText(
                text = "Deleted photos and videos stay here for 30 days.",
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            deletedGroups.forEach { group ->
                SectionLabel(group.label, top = 16.dp)
                PhotosEqualGrid(group.items, columns = 3, spacing = 4.dp) { item ->
                    val dateCaption = PhotosFormatting.formatDeletedGridDate(item.takenAtMillis, zone)
                    val desc = "${if (item.isVideo) "Video" else "Photo"} $dateCaption"
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(tileShape)
                            .vibeClickable({ onOpenDeletedItem(item) }, label = desc),
                    ) {
                        mediaSlot(item, true, Modifier.fillMaxSize())
                    }
                }
            }
            SectionLabel("Erase", top = 24.dp)
            ListRow(
                title = "Erase deleted photos",
                subtitle = PhotosFormatting.formatEraseRowSubtitle(totalDeletedCount),
                leading = { IconBadge(VibeIcons.Trash) },
                onClick = onOpenErase,
            )
        }
    }
}

/** Single deleted item detail in VibeOS v5, with 1-step `Put back` restore action. */
@Composable
fun PhotosDeletedDetailScreen(
    item: MediaItem,
    today: LocalDate,
    zone: ZoneId = ZoneId.systemDefault(),
    onPutBack: () -> Unit = {},
    onBack: () -> Unit = {},
    mediaSlot: MediaSlot = { media, isThumb, mod -> MediaStoreImage(media, isThumb, mod) },
) {
    val margin = VibeTheme.dimens.pageMargin

    VibeScreen {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 120.dp, bottom = 180.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (item.isVideo) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(item.aspectRatio)
                        .vibeQuietBorder(RectangleShape),
                ) {
                    mediaSlot(item, false, Modifier.fillMaxSize())
                }
            } else {
                ZoomablePhotoBox(
                    item = item,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(item.aspectRatio)
                        .vibeQuietBorder(RectangleShape),
                    onDismiss = onBack,
                ) {
                    mediaSlot(item, false, Modifier.fillMaxSize())
                }
            }
        }

        VibeText(
            text = PhotosFormatting.formatDeletedStateLine(
                deletedAtMillis = item.deletedAtMillis ?: item.takenAtMillis,
                today = today,
                zone = zone,
            ),
            style = vibeTextStyle(15.sp),
            alpha = VibeAlpha.Quiet,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = margin, end = margin, bottom = 132.dp),
        )

        BottomFloating {
            PillButton(
                text = "Put back",
                onClick = onPutBack,
                filled = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(
                title = PhotosFormatting.formatThingName(item.takenAtMillis, today, zone),
                nav = HeaderNav.back(onBack, label = "Back to Trash"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        }
    }
}

/** Step 2 permanent Erase confirmation screen in VibeOS v5. */
@Composable
fun PhotosEraseScreen(
    deletedItems: List<MediaItem>,
    onConfirmErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val margin = VibeTheme.dimens.pageMargin
    val canErase = deletedItems.isNotEmpty()

    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = margin)
                .windowInsetsPadding(vibeTopExtraInsets())
                .padding(top = VibeTheme.dimens.listTop + 16.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VibeText(
                text = PhotosFormatting.formatEraseWarning(deletedItems),
                style = VibeTheme.type.bodyMedium,
            )
            VibeText(
                text = "Back keeps them in Deleted.",
                style = VibeTheme.type.bodySmall,
                alpha = VibeAlpha.Muted,
            )
        }

        BottomFloating {
            PillButton(
                text = PhotosFormatting.formatEraseButtonLabel(deletedItems),
                onClick = if (canErase) onConfirmErase else null,
                filled = canErase,
                modifier = Modifier.fillMaxWidth(),
                icon = VibeIcons.Trash,
                iconSize = 18.dp,
            )
        }

        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(
                title = "Erase",
                nav = HeaderNav.back(onBack, label = "Back to Trash"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        }
    }
}
