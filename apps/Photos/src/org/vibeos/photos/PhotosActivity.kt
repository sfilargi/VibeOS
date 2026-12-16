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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.RamsScreen
import java.time.LocalDate
import java.time.ZoneId

/**
 * Main activity for RamsPhotos (`org.vibeos.photos`, `ROLE_SYSTEM_GALLERY`).
 *
 * Handles:
 *  - `ACTION_MAIN` / `CATEGORY_LAUNCHER` / `CATEGORY_APP_GALLERY` -> Grid
 *  - `com.android.camera.action.REVIEW` -> Detail with `back = "Camera"` (finishes on Back)
 *  - `ACTION_VIEW` (image and video MIME types) -> Detail with `back = "Photos"`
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

        // Target the chosen RamsOS app directly when installed; fall back to standard send.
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
        private const val OBSERVER_DEBOUNCE_MS = 300L
    }
}

/**
 * Stateful root composable for RamsPhotos, decoupled from Activity so Robolectric UI flow
 * tests can exercise every screen transition, MediaStore operation, and intent path directly.
 */
@Composable
fun PhotosApp(
    repository: PhotosDataSource,
    incomingIntent: Intent? = null,
    reloadTrigger: Int = 0,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    onIntentConsumed: () -> Unit = {},
    onShareIntent: (ShareTarget, List<MediaItem>) -> Unit = { _, _ -> },
    onFinish: () -> Unit = {},
    mediaSlot: MediaSlot = { item, isThumb, mod -> MediaStoreImage(item, isThumb, mod) },
) {
    val scope = rememberCoroutineScope()
    var activeItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var deletedItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var route by remember { mutableStateOf<PhotosRoute>(PhotosRoute.Grid) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var isPlayingVideo by remember { mutableStateOf(false) }
    var lensCache by remember { mutableStateOf<Map<Long, String?>>(emptyMap()) }

    suspend fun reload() {
        val (active, trashed) = withContext(Dispatchers.IO) {
            repository.loadActiveMedia() to repository.loadTrashedMedia()
        }
        activeItems = active
        deletedItems = trashed
    }

    LaunchedEffect(reloadTrigger) {
        reload()
    }

    LaunchedEffect(incomingIntent) {
        val intent = incomingIntent ?: return@LaunchedEffect
        val action = intent.action
        val uri = intent.data
        if ((action == PhotosActivity.ACTION_REVIEW || action == Intent.ACTION_VIEW) && uri != null) {
            val (active, trashed, single) = withContext(Dispatchers.IO) {
                Triple(
                    repository.loadActiveMedia(),
                    repository.loadTrashedMedia(),
                    repository.loadSingleUri(uri),
                )
            }
            activeItems = active
            deletedItems = trashed
            val isMediaStoreUri = uri.scheme == ContentResolver.SCHEME_CONTENT &&
                uri.authority == MediaStore.AUTHORITY
            val matched = active.firstOrNull {
                it.contentUri == uri.toString() ||
                    (isMediaStoreUri && single != null && single.id > 0L && it.id == single.id)
            }
            val fromCamera = action == PhotosActivity.ACTION_REVIEW
            if (matched != null) {
                isPlayingVideo = false
                route = PhotosRoute.Detail(itemId = matched.id, fromCamera = fromCamera)
            } else if (single != null) {
                isPlayingVideo = false
                route = PhotosRoute.Detail(
                    itemId = single.id,
                    fromCamera = fromCamera,
                    externalItem = single,
                )
            } else {
                route = PhotosRoute.Grid
            }
        }
        onIntentConsumed()
    }

    val activeGroups = remember(activeItems, today, zone) {
        PhotosFormatting.groupByDay(activeItems, today, zone)
    }
    val orderedActive = remember(activeGroups) {
        activeGroups.flatMap { it.items }
    }
    val photoCount = remember(activeItems) { activeItems.count { !it.isVideo } }
    val videoCount = remember(activeItems) { activeItems.count { it.isVideo } }
    val deletedGroups = remember(deletedItems, today, zone) {
        PhotosFormatting.groupDeletedByDay(deletedItems, today, zone)
    }

    fun navigateBack() {
        isPlayingVideo = false
        when (val current = route) {
            PhotosRoute.Grid -> onFinish()
            PhotosRoute.Select -> {
                selectedIds = emptySet()
                route = PhotosRoute.Grid
            }
            is PhotosRoute.Detail -> {
                if (current.fromCamera || current.externalItem != null) {
                    onFinish()
                } else {
                    route = PhotosRoute.Grid
                }
            }
            is PhotosRoute.Share -> {
                val returnId = current.returnToDetailId
                route = if (returnId != null) {
                    PhotosRoute.Detail(
                        itemId = returnId,
                        fromCamera = current.returnFromCamera,
                        externalItem = current.externalItem,
                    )
                } else {
                    PhotosRoute.Select
                }
            }
            PhotosRoute.Deleted -> route = PhotosRoute.Grid
            is PhotosRoute.DeletedDetail -> route = PhotosRoute.Deleted
            PhotosRoute.Erase -> route = PhotosRoute.Deleted
        }
    }

    BackHandler(enabled = route !is PhotosRoute.Grid) {
        navigateBack()
    }

    RamsScreen {
        when (val current = route) {
            PhotosRoute.Grid -> {
                PhotosGridContent(
                    dayGroups = activeGroups,
                    photoCount = photoCount,
                    videoCount = videoCount,
                    deletedItems = deletedItems,
                    zone = zone,
                    onOpenItem = { item ->
                        isPlayingVideo = false
                        route = PhotosRoute.Detail(itemId = item.id, fromCamera = false)
                    },
                    onEnterSelect = {
                        selectedIds = emptySet()
                        route = PhotosRoute.Select
                    },
                    onOpenDeleted = { route = PhotosRoute.Deleted },
                    onClose = onFinish,
                    mediaSlot = mediaSlot,
                )
            }

            PhotosRoute.Select -> {
                PhotosSelectContent(
                    dayGroups = activeGroups,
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
                        val toDelete = orderedActive.filter { it.id in selectedIds }
                        if (toDelete.isNotEmpty()) {
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.trashItems(toDelete) }
                                reload()
                                selectedIds = emptySet()
                                route = PhotosRoute.Grid
                            }
                        }
                    },
                    onShareSelected = {
                        val ids = orderedActive.filter { it.id in selectedIds }.map { it.id }
                        if (ids.isNotEmpty()) {
                            route = PhotosRoute.Share(itemIds = ids)
                        }
                    },
                    onBack = ::navigateBack,
                    mediaSlot = mediaSlot,
                )
            }

            is PhotosRoute.Detail -> {
                val isExternal = current.externalItem != null
                val index = if (isExternal) -1 else orderedActive.indexOfFirst { it.id == current.itemId }
                val baseItem = when {
                    isExternal -> current.externalItem
                    index >= 0 -> orderedActive[index]
                    else -> null
                }
                if (baseItem == null) {
                    LaunchedEffect(current.itemId) { route = PhotosRoute.Grid }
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
                    // Ordered newest-first: index + 1 is Earlier (older), index - 1 is Later (newer).
                    val hasEarlier = !isExternal && index >= 0 && index < orderedActive.lastIndex
                    val hasLater = !isExternal && index > 0
                    PhotosDetailContent(
                        item = displayItem,
                        today = today,
                        backLabel = if (current.fromCamera) "Camera" else "Photos",
                        hasEarlier = hasEarlier,
                        hasLater = hasLater,
                        canDelete = !isExternal,
                        isPlayingVideo = isPlayingVideo,
                        zone = zone,
                        onBack = ::navigateBack,
                        onEarlier = {
                            if (hasEarlier) {
                                isPlayingVideo = false
                                route = current.copy(
                                    itemId = orderedActive[index + 1].id,
                                    externalItem = null,
                                )
                            }
                        },
                        onLater = {
                            if (hasLater) {
                                isPlayingVideo = false
                                route = current.copy(
                                    itemId = orderedActive[index - 1].id,
                                    externalItem = null,
                                )
                            }
                        },
                        onTogglePlay = { isPlayingVideo = !isPlayingVideo },
                        onVideoFinished = { isPlayingVideo = false },
                        onDelete = {
                            isPlayingVideo = false
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.trashItems(listOf(displayItem)) }
                                reload()
                                route = if (current.fromCamera) {
                                    onFinish()
                                    PhotosRoute.Grid
                                } else {
                                    PhotosRoute.Grid
                                }
                            }
                        },
                        onShare = {
                            isPlayingVideo = false
                            route = PhotosRoute.Share(
                                itemIds = listOf(displayItem.id),
                                returnToDetailId = displayItem.id,
                                returnFromCamera = current.fromCamera,
                                externalItem = current.externalItem,
                            )
                        },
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
                    else -> "Photos"
                }
                PhotosShareContent(
                    items = itemsToShare,
                    backLabel = shareBackLabel,
                    onShareTo = { target -> onShareIntent(target, itemsToShare) },
                    onBack = ::navigateBack,
                )
            }

            PhotosRoute.Deleted -> {
                PhotosDeletedContent(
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
                    PhotosDeletedDetailContent(
                        item = item,
                        today = today,
                        zone = zone,
                        onPutBack = {
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.restoreItem(item) }
                                reload()
                                route = if (deletedItems.isEmpty()) PhotosRoute.Grid else PhotosRoute.Deleted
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
                    PhotosEraseContent(
                        deletedItems = deletedItems,
                        onConfirmErase = {
                            val snapshot = deletedItems
                            if (snapshot.isEmpty()) return@PhotosEraseContent
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.eraseItems(snapshot) }
                                reload()
                                route = PhotosRoute.Grid
                            }
                        },
                        onBack = ::navigateBack,
                    )
                }
            }
        }
    }
}
