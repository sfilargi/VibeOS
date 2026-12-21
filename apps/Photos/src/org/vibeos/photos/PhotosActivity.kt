/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.photos

import android.content.ClipData
import android.content.ContentResolver
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * Main activity for VibePhotos (`org.vibeos.photos`, `ROLE_SYSTEM_GALLERY`).
 *
 * Handles:
 *  - `ACTION_MAIN` / `CATEGORY_LAUNCHER` / `CATEGORY_APP_GALLERY` -> `PhotosGrid`
 *  - `org.vibeos.photos.ACTION_VIDEOS` -> `VideoLibrary`
 *  - `com.android.camera.action.REVIEW` -> `PhotoView` / `VideoPlayer` with Back to Camera
 *  - `ACTION_VIEW` (image and video MIME types) -> `PhotoView` / `VideoPlayer`
 *
 * Leaves `MediaStore.ACTION_PICK_IMAGES` / `ACTION_GET_CONTENT` unhandled so third-party
 * apps continue using the system `Photopicker` / `DocumentsUI`.
 */
class PhotosActivity : ComponentActivity() {

    private lateinit var repository: PhotosDataSource
    private val pendingIntent = mutableStateOf<Intent?>(null)
    private val reloadSignal = mutableStateOf(0)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val debouncedReload = Runnable {
        reloadSignal.value = reloadSignal.value + 1
    }

    private val mediaObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            mainHandler.removeCallbacks(debouncedReload)
            mainHandler.postDelayed(debouncedReload, OBSERVER_DEBOUNCE_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = createDataSource()
        pendingIntent.value = intent

        try {
            contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver,
            )
            contentResolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver,
            )
        } catch (_: Throwable) {
        }

        setContent {
            PhotosApp(
                repository = repository,
                incomingIntent = pendingIntent.value,
                reloadTrigger = reloadSignal.value,
                onIntentConsumed = { pendingIntent.value = null },
                onShareIntent = ::dispatchShareIntent,
                onFinish = ::finish,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingIntent.value = intent
    }

    override fun onResume() {
        super.onResume()
        reloadSignal.value = reloadSignal.value + 1
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(debouncedReload)
        try {
            contentResolver.unregisterContentObserver(mediaObserver)
        } catch (_: Throwable) {
        }
        if (::repository.isInitialized) {
            try {
                repository.close()
            } catch (_: Throwable) {
            }
        }
    }

    protected open fun createDataSource(): PhotosDataSource =
        MediaStorePhotosRepository(applicationContext)

    private fun dispatchShareIntent(target: ShareTarget, items: List<MediaItem>) {
        if (items.isEmpty()) return
        val uris = ArrayList(items.map { Uri.parse(it.contentUri) })
        val mime = when {
            items.all { !it.isVideo } -> "image/*"
            items.all { it.isVideo } -> "video/*"
            else -> "*/*"
        }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = items.first().mimeType.ifEmpty { mime }
                putExtra(Intent.EXTRA_STREAM, uris.first())
                clipData = ClipData.newRawUri(null, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                val clip = ClipData.newRawUri(null, uris.first())
                for (i in 1 until uris.size) {
                    clip.addItem(ClipData.Item(uris[i]))
                }
                clipData = clip
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

        // Target the chosen VibeOS app directly when installed; fall back to standard send.
        val targeted = Intent(intent).setPackage(target.targetPackage)
        if (targeted.resolveActivity(packageManager) != null) {
            startActivity(targeted)
        } else {
            try {
                startActivity(intent)
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        const val ACTION_REVIEW = "com.android.camera.action.REVIEW"
        const val ACTION_VIDEOS = "org.vibeos.photos.ACTION_VIDEOS"
        private const val OBSERVER_DEBOUNCE_MS = 300L
    }
}

/**
 * Stateful root composable for VibePhotos, decoupled from Activity so Robolectric UI flow
 * tests can exercise every screen transition, MediaStore operation, and intent path directly.
 */
@Composable
fun PhotosApp(
    repository: PhotosDataSource,
    incomingIntent: Intent? = null,
    reloadTrigger: Int = 0,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    useRealVideoView: Boolean = true,
    onIntentConsumed: () -> Unit = {},
    onShareIntent: (ShareTarget, List<MediaItem>) -> Unit = { _, _ -> },
    onFinish: () -> Unit = {},
    mediaSlot: MediaSlot = { item, isThumb, mod -> MediaStoreImage(item, isThumb, mod) },
) {
    val scope = rememberCoroutineScope()
    var activeItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var deletedItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var videoResume by remember { mutableStateOf<VideoResumeState?>(null) }
    var route by remember { mutableStateOf<PhotosRoute>(PhotosRoute.Grid) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var searchQuery by remember { mutableStateOf("") }
    var lensCache by remember { mutableStateOf<Map<Long, String?>>(emptyMap()) }
    var gridNotice by remember { mutableStateOf<String?>(null) }
    var albumsNotice by remember { mutableStateOf<String?>(null) }
    var photoViewNotice by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        val (active, trashed) = withContext(Dispatchers.IO) {
            repository.loadActiveMedia() to repository.loadTrashedMedia()
        }
        val videoIds = active.asSequence().filter { it.isVideo }.map { it.id }.toSet()
        val resume = withContext(Dispatchers.IO) {
            repository.loadLatestVideoResume(videoIds)
        }
        activeItems = active
        deletedItems = trashed
        videoResume = resume
    }

    LaunchedEffect(reloadTrigger) {
        reload()
    }

    LaunchedEffect(incomingIntent) {
        val intent = incomingIntent ?: return@LaunchedEffect
        val action = intent.action
        val uri = intent.data
        if (action == PhotosActivity.ACTION_VIDEOS) {
            reload()
            route = PhotosRoute.VideoLibrary
        } else if ((action == PhotosActivity.ACTION_REVIEW || action == Intent.ACTION_VIEW) && uri != null) {
            val (active, trashed, single) = withContext(Dispatchers.IO) {
                Triple(
                    repository.loadActiveMedia(),
                    repository.loadTrashedMedia(),
                    repository.loadSingleUri(uri),
                )
            }
            val videoIds = active.asSequence().filter { it.isVideo }.map { it.id }.toSet()
            videoResume = withContext(Dispatchers.IO) { repository.loadLatestVideoResume(videoIds) }
            activeItems = active
            deletedItems = trashed
            val isMediaStoreUri = uri.scheme == ContentResolver.SCHEME_CONTENT &&
                uri.authority == MediaStore.AUTHORITY
            val matched = active.firstOrNull {
                it.contentUri == uri.toString() ||
                    (isMediaStoreUri && single != null && single.id > 0L && it.id == single.id)
            }
            val fromCamera = action == PhotosActivity.ACTION_REVIEW
            val targetItem = matched ?: single
            route = when {
                targetItem == null -> PhotosRoute.Grid
                targetItem.isVideo -> PhotosRoute.VideoPlayer(
                    itemId = targetItem.id,
                    fromCamera = fromCamera,
                    externalItem = if (matched == null) targetItem else null,
                    returnToVideoLibrary = false,
                )
                else -> PhotosRoute.Detail(
                    itemId = targetItem.id,
                    fromCamera = fromCamera,
                    externalItem = if (matched == null) targetItem else null,
                )
            }
        }
        onIntentConsumed()
    }

    val activeGroups = remember(activeItems, today, zone) {
        PhotosFormatting.groupByDayV5(activeItems, today, zone)
    }
    val orderedActive = remember(activeGroups) {
        activeGroups.flatMap { it.items }
    }
    val albums = remember(activeItems) {
        PhotosFormatting.buildAlbums(activeItems)
    }
    val videoItems = remember(orderedActive) {
        orderedActive.filter { it.isVideo }
    }
    val deletedGroups = remember(deletedItems, today, zone) {
        PhotosFormatting.groupDeletedByDay(deletedItems, today, zone)
    }

    fun switchTab(tab: PhotosSectionTab) {
        gridNotice = null
        albumsNotice = null
        route = when (tab) {
            PhotosSectionTab.Photos -> PhotosRoute.Grid
            PhotosSectionTab.Albums -> PhotosRoute.Albums
            PhotosSectionTab.Search -> PhotosRoute.Search
        }
    }

    fun openMedia(item: MediaItem, returnAlbum: PhotosRoute.AlbumDetail? = null, fromVideoLibrary: Boolean = false) {
        photoViewNotice = null
        route = if (item.isVideo) {
            PhotosRoute.VideoPlayer(
                itemId = item.id,
                returnToVideoLibrary = fromVideoLibrary,
                returnAlbum = returnAlbum,
            )
        } else {
            PhotosRoute.Detail(
                itemId = item.id,
                returnAlbum = returnAlbum,
            )
        }
    }

    fun navigateBack() {
        photoViewNotice = null
        when (val current = route) {
            PhotosRoute.Grid -> onFinish()
            PhotosRoute.Albums, PhotosRoute.Search -> onFinish()
            is PhotosRoute.AlbumDetail -> route = PhotosRoute.Albums
            PhotosRoute.VideoLibrary -> route = PhotosRoute.Albums
            is PhotosRoute.Select -> {
                selectedIds = emptySet()
                route = current.returnAlbum ?: PhotosRoute.Grid
            }
            is PhotosRoute.Detail -> {
                if (current.fromCamera || current.externalItem != null) {
                    onFinish()
                } else {
                    route = current.returnAlbum ?: PhotosRoute.Grid
                }
            }
            is PhotosRoute.VideoPlayer -> {
                if (current.fromCamera || current.externalItem != null) {
                    onFinish()
                } else if (current.returnToVideoLibrary) {
                    route = PhotosRoute.VideoLibrary
                } else {
                    route = current.returnAlbum ?: PhotosRoute.Grid
                }
            }
            is PhotosRoute.Share -> {
                val returnId = current.returnToDetailId
                route = when {
                    returnId != null && current.returnToVideoPlayer -> PhotosRoute.VideoPlayer(
                        itemId = returnId,
                        fromCamera = current.returnFromCamera,
                        externalItem = current.externalItem,
                        returnToVideoLibrary = current.returnToVideoLibrary,
                        returnAlbum = current.returnAlbum,
                    )
                    returnId != null -> PhotosRoute.Detail(
                        itemId = returnId,
                        fromCamera = current.returnFromCamera,
                        externalItem = current.externalItem,
                        returnAlbum = current.returnAlbum,
                    )
                    else -> PhotosRoute.Select(returnAlbum = current.returnAlbum)
                }
            }
            PhotosRoute.Deleted -> route = PhotosRoute.Albums
            is PhotosRoute.DeletedDetail -> route = PhotosRoute.Deleted
            PhotosRoute.Erase -> route = PhotosRoute.Deleted
        }
    }

    BackHandler(enabled = route !is PhotosRoute.Grid) {
        navigateBack()
    }

    VibeTheme {
        when (val current = route) {
            PhotosRoute.Grid -> {
                PhotosGridScreen(
                    dayGroups = activeGroups,
                    onOpenItem = { item -> openMedia(item) },
                    onLongPressItem = { item ->
                        selectedIds = setOf(item.id)
                        route = PhotosRoute.Select()
                    },
                    onSelectTab = ::switchTab,
                    onAccount = {
                        gridNotice = "Local gallery only — no account configured."
                    },
                    onClose = onFinish,
                    statusNotice = gridNotice,
                    mediaSlot = mediaSlot,
                )
            }

            PhotosRoute.Albums -> {
                PhotosAlbumsScreen(
                    albums = albums,
                    trashSubtitle = PhotosFormatting.formatTrashUtilitySubtitle(deletedItems),
                    onOpenAlbum = { album ->
                        albumsNotice = null
                        if (album.kind == AlbumKind.Videos) {
                            route = PhotosRoute.VideoLibrary
                        } else {
                            route = PhotosRoute.AlbumDetail(
                                albumId = album.id,
                                albumName = album.name,
                                kind = album.kind,
                            )
                        }
                    },
                    onNewAlbum = {
                        albumsNotice = "Creating custom albums is not yet available."
                    },
                    onOpenArchive = {
                        albumsNotice = "Archive is not yet available."
                    },
                    onOpenTrash = {
                        albumsNotice = null
                        route = PhotosRoute.Deleted
                    },
                    onOpenLockedFolder = {
                        albumsNotice = "Locked folder is not yet available."
                    },
                    onSelectTab = ::switchTab,
                    onClose = onFinish,
                    statusNotice = albumsNotice,
                    mediaSlot = mediaSlot,
                )
            }

            PhotosRoute.Search -> {
                val filtered = remember(orderedActive, searchQuery, today, zone) {
                    PhotosFormatting.filterItems(orderedActive, searchQuery, today, zone)
                }
                PhotosSearchScreen(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    results = filtered,
                    onOpenItem = { item -> openMedia(item) },
                    onSelectTab = ::switchTab,
                    onClose = onFinish,
                    mediaSlot = mediaSlot,
                )
            }

            is PhotosRoute.AlbumDetail -> {
                val albumItems = remember(orderedActive, current.albumId, current.kind) {
                    PhotosFormatting.itemsForAlbum(orderedActive, current.albumId, current.kind)
                }
                val albumGroups = remember(albumItems, today, zone) {
                    PhotosFormatting.groupByDayV5(albumItems, today, zone)
                }
                PhotosAlbumDetailScreen(
                    albumName = current.albumName,
                    dayGroups = albumGroups,
                    onOpenItem = { item -> openMedia(item, returnAlbum = current) },
                    onEnterSelect = {
                        selectedIds = emptySet()
                        route = PhotosRoute.Select(returnAlbum = current)
                    },
                    onLongPressItem = { item ->
                        selectedIds = setOf(item.id)
                        route = PhotosRoute.Select(returnAlbum = current)
                    },
                    onBack = ::navigateBack,
                    mediaSlot = mediaSlot,
                )
            }

            PhotosRoute.VideoLibrary -> {
                val clips = remember(videoItems, today, zone) {
                    videoItems.map { media ->
                        VideoLibraryItem(
                            media = media,
                            title = PhotosFormatting.formatVideoTitle(media),
                            info = PhotosFormatting.formatVideoLibraryInfo(media, today, zone),
                        )
                    }
                }
                val continueEntry = remember(videoItems, videoResume) {
                    val resume = videoResume ?: return@remember null
                    val match = videoItems.firstOrNull { it.id == resume.itemId } ?: return@remember null
                    ContinueWatchingEntry(
                        media = match,
                        title = PhotosFormatting.formatVideoTitle(match),
                        progress = resume.progress,
                    )
                }
                VideoLibraryScreen(
                    videos = clips,
                    continueWatching = continueEntry,
                    onOpenVideo = { media -> openMedia(media, fromVideoLibrary = true) },
                    onBack = ::navigateBack,
                    mediaSlot = mediaSlot,
                )
            }

            is PhotosRoute.VideoPlayer -> {
                val isExternal = current.externalItem != null
                val item = if (isExternal) {
                    current.externalItem
                } else {
                    orderedActive.firstOrNull { it.id == current.itemId }
                }
                if (item == null) {
                    LaunchedEffect(current.itemId) {
                        route = if (current.returnToVideoLibrary) PhotosRoute.VideoLibrary else PhotosRoute.Grid
                    }
                } else {
                    val resumePos = if (!isExternal && videoResume?.itemId == item.id) {
                        videoResume?.positionSeconds ?: 0
                    } else {
                        0
                    }
                    val backLabel = when {
                        current.fromCamera -> "Back to Camera"
                        current.returnToVideoLibrary -> "Back to Videos"
                        else -> "Back"
                    }
                    VideoPlayerScreen(
                        item = item,
                        initialPositionSeconds = resumePos,
                        backContentDescription = backLabel,
                        useRealVideoView = useRealVideoView,
                        onSaveProgress = { pos, dur ->
                            if (!isExternal) {
                                scope.launch(Dispatchers.IO) {
                                    repository.saveVideoResume(item.id, pos, dur)
                                    val videoIds = activeItems.asSequence().filter { it.isVideo }.map { it.id }.toSet()
                                    val updated = repository.loadLatestVideoResume(videoIds)
                                    withContext(Dispatchers.Main) { videoResume = updated }
                                }
                            }
                        },
                        onShare = {
                            route = PhotosRoute.Share(
                                itemIds = listOf(item.id),
                                returnToDetailId = item.id,
                                returnToVideoPlayer = true,
                                returnToVideoLibrary = current.returnToVideoLibrary,
                                returnFromCamera = current.fromCamera,
                                externalItem = current.externalItem,
                                returnAlbum = current.returnAlbum,
                            )
                        },
                        onBack = ::navigateBack,
                        mediaSlot = mediaSlot,
                    )
                }
            }

            is PhotosRoute.Select -> {
                val scopeItems = remember(orderedActive, current.returnAlbum) {
                    val alb = current.returnAlbum
                    if (alb != null) {
                        PhotosFormatting.itemsForAlbum(orderedActive, alb.albumId, alb.kind)
                    } else {
                        orderedActive
                    }
                }
                val scopeGroups = remember(scopeItems, today, zone) {
                    PhotosFormatting.groupByDayV5(scopeItems, today, zone)
                }
                PhotosSelectScreen(
                    dayGroups = scopeGroups,
                    selectedIds = selectedIds,
                    zone = zone,
                    onToggleSelect = { item ->
                        selectedIds = if (item.id in selectedIds) {
                            selectedIds - item.id
                        } else {
                            selectedIds + item.id
                        }
                    },
                    onDeleteSelected = {
                        val toDelete = scopeItems.filter { it.id in selectedIds }
                        if (toDelete.isNotEmpty()) {
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.trashItems(toDelete) }
                                reload()
                                selectedIds = emptySet()
                                route = current.returnAlbum ?: PhotosRoute.Grid
                            }
                        }
                    },
                    onShareSelected = {
                        val ids = scopeItems.filter { it.id in selectedIds }.map { it.id }
                        if (ids.isNotEmpty()) {
                            route = PhotosRoute.Share(
                                itemIds = ids,
                                returnAlbum = current.returnAlbum,
                            )
                        }
                    },
                    onBack = ::navigateBack,
                    mediaSlot = mediaSlot,
                )
            }

            is PhotosRoute.Detail -> {
                val isExternal = current.externalItem != null
                val collection = remember(orderedActive, current.returnAlbum) {
                    val alb = current.returnAlbum
                    if (alb != null) {
                        PhotosFormatting.itemsForAlbum(orderedActive, alb.albumId, alb.kind)
                    } else {
                        orderedActive
                    }
                }
                val index = if (isExternal) -1 else collection.indexOfFirst { it.id == current.itemId }
                val baseItem = when {
                    isExternal -> current.externalItem
                    index >= 0 -> collection[index]
                    else -> null
                }
                if (baseItem == null) {
                    LaunchedEffect(current.itemId) {
                        route = current.returnAlbum ?: PhotosRoute.Grid
                    }
                } else {
                    LaunchedEffect(baseItem.id, baseItem.contentUri) {
                        if (!baseItem.isVideo && baseItem.lensLabel == null && baseItem.id !in lensCache) {
                            val lens = withContext(Dispatchers.IO) { repository.readLensLabel(baseItem) }
                            lensCache = lensCache + (baseItem.id to lens)
                        }
                    }
                    val displayItem = if (baseItem.lensLabel == null && baseItem.id in lensCache) {
                        baseItem.copy(lensLabel = lensCache[baseItem.id])
                    } else {
                        baseItem
                    }
                    val hasEarlier = !isExternal && index >= 0 && index < collection.lastIndex
                    val hasLater = !isExternal && index > 0
                    val backLabel = if (current.fromCamera) "Back to Camera" else "Back to Photos"
                    PhotoViewScreen(
                        item = displayItem,
                        caption = PhotosFormatting.formatPhotoViewCaption(displayItem, today, zone),
                        backContentDescription = backLabel,
                        hasEarlier = hasEarlier,
                        hasLater = hasLater,
                        canDelete = !isExternal,
                        canFavorite = !isExternal,
                        onBack = ::navigateBack,
                        onEarlier = {
                            if (hasEarlier) {
                                val next = collection[index + 1]
                                photoViewNotice = null
                                route = if (next.isVideo) {
                                    PhotosRoute.VideoPlayer(
                                        itemId = next.id,
                                        fromCamera = current.fromCamera,
                                        returnAlbum = current.returnAlbum,
                                    )
                                } else {
                                    current.copy(itemId = next.id, externalItem = null)
                                }
                            }
                        },
                        onLater = {
                            if (hasLater) {
                                val prev = collection[index - 1]
                                photoViewNotice = null
                                route = if (prev.isVideo) {
                                    PhotosRoute.VideoPlayer(
                                        itemId = prev.id,
                                        fromCamera = current.fromCamera,
                                        returnAlbum = current.returnAlbum,
                                    )
                                } else {
                                    current.copy(itemId = prev.id, externalItem = null)
                                }
                            }
                        },
                        onShare = {
                            photoViewNotice = null
                            route = PhotosRoute.Share(
                                itemIds = listOf(displayItem.id),
                                returnToDetailId = displayItem.id,
                                returnFromCamera = current.fromCamera,
                                externalItem = current.externalItem,
                                returnAlbum = current.returnAlbum,
                            )
                        },
                        onEdit = {
                            photoViewNotice = "Photo editing is not yet available."
                        },
                        onToggleFavorite = {
                            if (!isExternal) {
                                scope.launch {
                                    val targetFav = !displayItem.isFavorite
                                    val ok = withContext(Dispatchers.IO) {
                                        repository.setFavorite(displayItem, targetFav)
                                    }
                                    if (ok) {
                                        reload()
                                    }
                                }
                            }
                        },
                        onDelete = {
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.trashItems(listOf(displayItem)) }
                                reload()
                                if (current.fromCamera) {
                                    onFinish()
                                    route = PhotosRoute.Grid
                                } else {
                                    route = current.returnAlbum ?: PhotosRoute.Grid
                                }
                            }
                        },
                        onCast = {
                            photoViewNotice = "Casting is not available on this device."
                        },
                        statusNotice = photoViewNotice,
                        mediaSlot = mediaSlot,
                    )
                }
            }

            is PhotosRoute.Share -> {
                val itemsToShare = if (current.externalItem != null) {
                    listOf(current.externalItem)
                } else {
                    val idSet = current.itemIds.toSet()
                    orderedActive.filter { it.id in idSet }
                }
                val shareBackLabel = when {
                    current.returnToDetailId == null -> "Select"
                    current.returnFromCamera -> "Camera"
                    current.returnToVideoPlayer -> "Video"
                    else -> "Photos"
                }
                PhotosShareScreen(
                    items = itemsToShare,
                    backLabel = shareBackLabel,
                    onShareTo = { target -> onShareIntent(target, itemsToShare) },
                    onBack = ::navigateBack,
                )
            }

            PhotosRoute.Deleted -> {
                PhotosDeletedScreen(
                    deletedGroups = deletedGroups,
                    totalDeletedCount = deletedItems.size,
                    zone = zone,
                    onOpenDeletedItem = { item -> route = PhotosRoute.DeletedDetail(item.id) },
                    onOpenErase = { route = PhotosRoute.Erase },
                    onBack = ::navigateBack,
                    mediaSlot = mediaSlot,
                )
            }

            is PhotosRoute.DeletedDetail -> {
                val item = deletedItems.firstOrNull { it.id == current.itemId }
                if (item == null) {
                    LaunchedEffect(current.itemId) { route = PhotosRoute.Deleted }
                } else {
                    PhotosDeletedDetailScreen(
                        item = item,
                        today = today,
                        zone = zone,
                        onPutBack = {
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.restoreItem(item) }
                                reload()
                                route = if (deletedItems.isEmpty()) PhotosRoute.Albums else PhotosRoute.Deleted
                            }
                        },
                        onBack = ::navigateBack,
                        mediaSlot = mediaSlot,
                    )
                }
            }

            PhotosRoute.Erase -> {
                if (deletedItems.isEmpty()) {
                    LaunchedEffect(Unit) { route = PhotosRoute.Deleted }
                } else {
                    PhotosEraseScreen(
                        deletedItems = deletedItems,
                        onConfirmErase = {
                            val snapshot = deletedItems
                            if (snapshot.isEmpty()) return@PhotosEraseScreen
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.eraseItems(snapshot) }
                                reload()
                                route = PhotosRoute.Albums
                            }
                        },
                        onBack = ::navigateBack,
                    )
                }
            }
        }
    }
}
