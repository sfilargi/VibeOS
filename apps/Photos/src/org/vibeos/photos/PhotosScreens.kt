/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.vibeos.rams.design.Footer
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
import org.vibeos.rams.design.Section
import java.time.LocalDate
import java.time.ZoneId

typealias MediaSlot = @Composable (item: MediaItem, isThumbnail: Boolean, modifier: Modifier) -> Unit

/**
 * Main Photos grid (covers `photos-grid`, `photos-grid-end`, and `photos-empty`).
 * Four columns of 88dp square-corner thumbnails, 8dp apart, one caption line underneath,
 * newest first grouped by day, with Deleted as a PageRow at the end of the grid.
 */
@Composable
fun ColumnScope.PhotosGridContent(
    dayGroups: List<DayGroup>,
    photoCount: Int,
    videoCount: Int,
    deletedItems: List<MediaItem>,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenItem: (MediaItem) -> Unit = {},
    onEnterSelect: () -> Unit = {},
    onOpenDeleted: () -> Unit = {},
    onClose: () -> Unit = {},
    scrollable: Boolean = true,
    mediaSlot: MediaSlot = { item, isThumb, mod -> MediaStoreImage(item, isThumb, mod) },
) {
    Header("Photos", onClose = onClose)
    if (dayGroups.isEmpty()) {
        Spacer(Modifier.height(28.dp))
        Label("No photos.", size = 17.sp, color = Rams.QuietInk)
        if (deletedItems.isNotEmpty()) {
            Spacer(Modifier.height(24.dp))
            Hairline()
            PageRow(
                title = "Deleted",
                state = PhotosFormatting.formatDeletedRowSubtitle(deletedItems),
                onClick = onOpenDeleted,
            )
        }
        Spacer(Modifier.weight(1f))
        return
    }

    LazyColumn(
        modifier = Modifier.weight(1f).clipToBounds(),
        userScrollEnabled = scrollable,
    ) {
        dayGroups.forEach { group ->
            daySection(
                label = group.label,
                items = group.items,
                captionFor = { PhotosFormatting.formatGridTime(it.takenAtMillis, zone) },
                choosing = false,
                selectedIds = emptySet(),
                onItemClick = onOpenItem,
                mediaSlot = mediaSlot,
            )
        }
        if (deletedItems.isNotEmpty()) {
            item(key = "deleted_row") {
                Column {
                    Spacer(Modifier.height(16.dp))
                    Hairline()
                    PageRow(
                        title = "Deleted",
                        state = PhotosFormatting.formatDeletedRowSubtitle(deletedItems),
                        onClick = onOpenDeleted,
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Footer {
        Label(
            text = PhotosFormatting.formatFooterCount(photoCount, videoCount),
            size = 15.sp,
            color = Rams.QuietInk,
        )
        Spacer(Modifier.weight(1f))
        ForwardButton("Select", onClick = onEnterSelect)
    }
}

/**
 * Multi-select grid (`photos-select`): every thumbnail shows its socketed Light at the right
 * end of its caption line; Delete N (red) at footer left, Share at footer right.
 */
@Composable
fun ColumnScope.PhotosSelectContent(
    dayGroups: List<DayGroup>,
    selectedIds: Set<Long>,
    zone: ZoneId = ZoneId.systemDefault(),
    onToggleSelect: (MediaItem) -> Unit = {},
    onDeleteSelected: () -> Unit = {},
    onShareSelected: () -> Unit = {},
    onBack: () -> Unit = {},
    scrollable: Boolean = true,
    mediaSlot: MediaSlot = { item, isThumb, mod -> MediaStoreImage(item, isThumb, mod) },
) {
    Header("Select", back = "Photos", onBack = onBack)
    LazyColumn(
        modifier = Modifier.weight(1f).clipToBounds(),
        userScrollEnabled = scrollable,
    ) {
        dayGroups.forEach { group ->
            daySection(
                label = group.label,
                items = group.items,
                captionFor = { PhotosFormatting.formatGridTime(it.takenAtMillis, zone) },
                choosing = true,
                selectedIds = selectedIds,
                onItemClick = onToggleSelect,
                mediaSlot = mediaSlot,
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    val hasSelection = selectedIds.isNotEmpty()
    Footer {
        HairlineButton(
            text = if (hasSelection) "Delete ${selectedIds.size}" else "Delete",
            onClick = onDeleteSelected,
            color = if (hasSelection) Rams.Red else Rams.QuietInk,
            enabled = hasSelection,
        )
        Spacer(Modifier.weight(1f))
        ForwardButton(
            text = "Share",
            onClick = onShareSelected,
            enabled = hasSelection,
        )
    }
}

/**
 * Single photo or video detail page (covers `photos-photo`, `photos-latest`, `photos-video`).
 * Untitled header with Back ("Photos" or "Camera"), Name (when taken), state line (lens/video
 * duration + size), full-aspect media with zero overlaid controls, Play button below video
 * (never autoplays), Earlier/Later PairRow above footer, Delete + Share in footer.
 */
@Composable
fun ColumnScope.PhotosDetailContent(
    item: MediaItem,
    today: LocalDate,
    backLabel: String = "Photos",
    hasEarlier: Boolean = true,
    hasLater: Boolean = true,
    canDelete: Boolean = true,
    isPlayingVideo: Boolean = false,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit = {},
    onEarlier: () -> Unit = {},
    onLater: () -> Unit = {},
    onTogglePlay: () -> Unit = {},
    onVideoFinished: () -> Unit = {},
    onDelete: () -> Unit = {},
    onShare: () -> Unit = {},
    onTransformChanged: ((PhotoZoomMath.ZoomTransform) -> Unit)? = null,
    mediaSlot: MediaSlot = { media, isThumb, mod -> MediaStoreImage(media, isThumb, mod) },
) {
    Header(null, back = backLabel, onBack = onBack)
    Name(PhotosFormatting.formatThingName(item.takenAtMillis, today, zone))
    Spacer(Modifier.height(8.dp))
    Label(
        text = PhotosFormatting.formatPhotoStateLine(item),
        size = 14.sp,
        color = Rams.QuietInk,
        tabular = true,
    )
    Spacer(Modifier.height(16.dp))
    if (item.isVideo) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(item.aspectRatio)
                .clipToBounds(),
        ) {
            if (isPlayingVideo) {
                InlineVideoPlayer(
                    uriString = item.contentUri,
                    onFinished = onVideoFinished,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                mediaSlot(item, false, Modifier.fillMaxSize())
            }
        }
    } else {
        ZoomablePhotoBox(
            item = item,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(item.aspectRatio),
            hasEarlier = hasEarlier,
            hasLater = hasLater,
            onEarlier = onEarlier,
            onLater = onLater,
            onDismiss = onBack,
            onTransformChanged = onTransformChanged,
        ) {
            mediaSlot(item, false, Modifier.fillMaxSize())
        }
    }
    if (item.isVideo) {
        Spacer(Modifier.height(16.dp))
        HairlineButton(
            text = if (isPlayingVideo) "Pause" else "Play",
            onClick = onTogglePlay,
            modifier = Modifier.width(Grid.Button),
        )
    }
    Spacer(Modifier.weight(1f))
    if (hasEarlier || hasLater) {
        PairRow(
            left = {
                if (hasEarlier) {
                    HairlineButton("Earlier", onClick = onEarlier, Modifier.width(Grid.Button))
                }
            },
            right = {
                if (hasLater) {
                    HairlineButton("Later", onClick = onLater, Modifier.width(Grid.Button))
                }
            },
        )
    }
    Footer {
        if (canDelete) {
            HairlineButton("Delete", onClick = onDelete, color = Rams.Red)
        }
        Spacer(Modifier.weight(1f))
        ForwardButton("Share", onClick = onShare)
    }
}

/**
 * Deterministic Share page (`photos-share`): fixed list in fixed order (`In Messages`,
 * `In Mail`, `In Files`). No suggested people, no usage-ranked targets.
 */
@Composable
fun ColumnScope.PhotosShareContent(
    items: List<MediaItem>,
    backLabel: String = "Photos",
    onShareTo: (ShareTarget) -> Unit = {},
    onBack: () -> Unit = {},
) {
    Header("Share", back = backLabel, onBack = onBack)
    Spacer(Modifier.height(16.dp))
    Label(
        text = PhotosFormatting.formatShareSummary(items),
        size = 15.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.height(16.dp))
    Hairline()
    ShareTarget.entries.forEach { target ->
        PageRow(
            title = target.title,
            state = target.subtitle,
            onClick = { onShareTo(target) },
        )
        Hairline()
    }
    Spacer(Modifier.weight(1f))
}

/**
 * Deleted grid (`photos-deleted`): items grouped by the day they were deleted, with
 * `Section("Erase")` + `PageRow("Erase deleted photos")` as step 1 of 2-step Erase.
 */
@Composable
fun ColumnScope.PhotosDeletedContent(
    deletedGroups: List<DayGroup>,
    totalDeletedCount: Int,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenDeletedItem: (MediaItem) -> Unit = {},
    onOpenErase: () -> Unit = {},
    onBack: () -> Unit = {},
    mediaSlot: MediaSlot = { item, isThumb, mod -> MediaStoreImage(item, isThumb, mod) },
) {
    Header("Deleted", back = "Photos", onBack = onBack)
    if (deletedGroups.isEmpty()) {
        Spacer(Modifier.height(28.dp))
        Label("No deleted photos.", size = 17.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        return
    }

    LazyColumn(Modifier.weight(1f).clipToBounds()) {
        deletedGroups.forEach { group ->
            daySection(
                label = group.label,
                items = group.items,
                captionFor = { PhotosFormatting.formatDeletedGridDate(it.takenAtMillis, zone) },
                choosing = false,
                selectedIds = emptySet(),
                onItemClick = onOpenDeletedItem,
                mediaSlot = mediaSlot,
            )
        }
        item(key = "erase_section") {
            Column {
                Section("Erase")
                PageRow(
                    title = "Erase deleted photos",
                    state = PhotosFormatting.formatEraseRowSubtitle(totalDeletedCount),
                    onClick = onOpenErase,
                )
            }
        }
    }
}

/**
 * Deleted item detail (`photos-deleted-photo`): shows the photo/video as it was, with
 * deletion timestamp and one forward act (`Put back`) at footer right.
 */
@Composable
fun ColumnScope.PhotosDeletedDetailContent(
    item: MediaItem,
    today: LocalDate,
    zone: ZoneId = ZoneId.systemDefault(),
    onPutBack: () -> Unit = {},
    onBack: () -> Unit = {},
    mediaSlot: MediaSlot = { media, isThumb, mod -> MediaStoreImage(media, isThumb, mod) },
) {
    Header(null, back = "Deleted", onBack = onBack)
    Name(PhotosFormatting.formatThingName(item.takenAtMillis, today, zone))
    Spacer(Modifier.height(8.dp))
    Label(
        text = PhotosFormatting.formatDeletedStateLine(
            deletedAtMillis = item.deletedAtMillis ?: item.takenAtMillis,
            today = today,
            zone = zone,
        ),
        size = 14.sp,
        color = Rams.QuietInk,
        tabular = true,
    )
    Spacer(Modifier.height(16.dp))
    if (item.isVideo) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(item.aspectRatio)
                .clipToBounds(),
        ) {
            mediaSlot(item, false, Modifier.fillMaxSize())
        }
    } else {
        ZoomablePhotoBox(
            item = item,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(item.aspectRatio),
            onDismiss = onBack,
        ) {
            mediaSlot(item, false, Modifier.fillMaxSize())
        }
    }
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back", onClick = onPutBack)
    }
}

/**
 * Step 2 of Erase (`photos-erase`): states the permanent loss in plain British English,
 * Back keeps them in Deleted, filled red `main = true` button at footer left.
 */
@Composable
fun ColumnScope.PhotosEraseContent(
    deletedItems: List<MediaItem>,
    onConfirmErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    Header("Erase", back = "Deleted", onBack = onBack)
    Spacer(Modifier.height(16.dp))
    Label(
        text = PhotosFormatting.formatEraseWarning(deletedItems),
        size = 17.sp,
    )
    Spacer(Modifier.height(12.dp))
    Label(
        text = "Back keeps them in Deleted.",
        size = 15.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.weight(1f))
    val canErase = deletedItems.isNotEmpty()
    Footer {
        HairlineButton(
            text = PhotosFormatting.formatEraseButtonLabel(deletedItems),
            onClick = onConfirmErase,
            color = if (canErase) Rams.Red else Rams.QuietInk,
            main = canErase,
            enabled = canErase,
        )
    }
}

private fun LazyListScope.daySection(
    label: String,
    items: List<MediaItem>,
    captionFor: (MediaItem) -> String,
    choosing: Boolean,
    selectedIds: Set<Long>,
    onItemClick: (MediaItem) -> Unit,
    mediaSlot: MediaSlot,
) {
    item(key = "hdr:$label") {
        Column {
            Section(label)
            Spacer(Modifier.height(8.dp))
        }
    }
    val rows = items.chunked(4)
    items(
        items = rows,
        key = { row -> "row:$label:${row.first().id}" },
    ) { row ->
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { item ->
                    PhotoCell(
                        item = item,
                        caption = captionFor(item),
                        choosing = choosing,
                        chosen = item.id in selectedIds,
                        onClick = { onItemClick(item) },
                        mediaSlot = mediaSlot,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PhotoCell(
    item: MediaItem,
    caption: String,
    choosing: Boolean,
    chosen: Boolean,
    onClick: () -> Unit,
    mediaSlot: MediaSlot,
    modifier: Modifier,
) {
    val description = buildString {
        append(if (item.isVideo) "Video" else "Photo")
        append(" ")
        append(caption)
        if (choosing) append(if (chosen) ", selected" else ", not selected")
    }
    Column(
        modifier
            .semantics { contentDescription = description }
            .clickable(
                role = if (choosing) Role.Checkbox else Role.Button,
                onClick = onClick,
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clipToBounds(),
        ) {
            mediaSlot(item, true, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth().height(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(caption, size = 13.sp, color = Rams.QuietInk, tabular = true)
            if (item.isVideo) {
                Spacer(Modifier.width(6.dp))
                Label("Video", size = 13.sp, color = Rams.QuietInk)
            }
            Spacer(Modifier.weight(1f))
            if (choosing) Light(on = chosen)
        }
    }
}

@Composable
private fun InlineVideoPlayer(
    uriString: String,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnFinished by rememberUpdatedState(onFinished)
    val lifecycleOwner = LocalLifecycleOwner.current
    key(uriString) {
        var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) {
                    try {
                        videoViewRef?.stopPlayback()
                    } catch (_: Throwable) {
                    }
                    currentOnFinished()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                try {
                    videoViewRef?.stopPlayback()
                } catch (_: Throwable) {
                }
                videoViewRef = null
            }
        }

        AndroidView(
            modifier = modifier,
            factory = { context ->
                VideoView(context).apply {
                    videoViewRef = this
                    setVideoURI(Uri.parse(uriString))
                    setOnPreparedListener { mp ->
                        mp.isLooping = false
                        start()
                    }
                    setOnCompletionListener { currentOnFinished() }
                    setOnErrorListener { _, _, _ ->
                        currentOnFinished()
                        true
                    }
                }
            },
            onRelease = { view ->
                try {
                    view.stopPlayback()
                } catch (_: Throwable) {
                }
                if (videoViewRef === view) videoViewRef = null
            },
        )
    }
}
