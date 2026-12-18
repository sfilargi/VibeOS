/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/** Navigation routes within RamsListen. */
sealed class ListenRoute {
    data object Music : ListenRoute()
    data object Podcasts : ListenRoute()
    data class AlbumDetail(val albumId: String) : ListenRoute()
    data class AlbumOptions(val albumId: String) : ListenRoute()
    data class Player(val returnRoute: ListenRoute) : ListenRoute()
    data class PlayerOptions(val returnRoute: ListenRoute) : ListenRoute()
    data class Lyrics(val returnRoute: ListenRoute) : ListenRoute()
    data object NewPodcast : ListenRoute()
    data class Deleted(val returnRoute: ListenRoute) : ListenRoute()
    data class DeletedDetail(val item: DeletedItem, val returnRoute: ListenRoute) : ListenRoute()
    data class EraseConfirm(val returnRoute: ListenRoute) : ListenRoute()
}

/**
 * Main Activity for RamsListen (`org.vibeos.listen`).
 *
 * Enforces every VibeOS Listen rule:
 * - Zero autoplay when opening a track, episode, or external audio file.
 * - Podcasts are fetched from subscribed RSS/Atom addresses only when `Podcasts` is opened.
 * - Live `Media` volume synced with `AudioManager.STREAM_MUSIC`.
 */
class ListenActivity : ComponentActivity() {

    private lateinit var repository: ListenRepository
    private lateinit var audioManager: AudioManager

    private val playbackServiceFlow = MutableStateFlow<ListenPlaybackService?>(null)
    private var serviceBound = false
    private val refreshTrigger = MutableStateFlow(0)
    private val volumeRefreshTrigger = MutableStateFlow(0)
    private val pendingViewIntent = MutableStateFlow<Intent?>(null)
    private val pendingSection = MutableStateFlow<String?>(null)
    private var onPendingEraseComplete: ((Boolean) -> Unit)? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val svc = (binder as? ListenPlaybackService.LocalBinder)?.service
            playbackServiceFlow.value = svc
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            playbackServiceFlow.value = null
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refreshTrigger.value += 1
    }

    private val mediaStoreDeleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val callback = onPendingEraseComplete
        onPendingEraseComplete = null
        callback?.invoke(result.resultCode == Activity.RESULT_OK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repository = ListenRepository(this)
        audioManager = getSystemService(AudioManager::class.java)

        val serviceIntent = Intent(this, ListenPlaybackService::class.java)
        serviceBound = bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE)

        requestPermissionsIfNeeded()
        if (savedInstanceState == null) {
            if (intent?.action == Intent.ACTION_VIEW) {
                pendingViewIntent.value = intent
            } else {
                pendingSection.value = intent?.getStringExtra(EXTRA_SECTION)
            }
        }

        setContent {
            VibeTheme {
                ListenAppHost()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) {
            pendingViewIntent.value = intent
        } else {
            intent.getStringExtra(EXTRA_SECTION)?.let { pendingSection.value = it }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val handled = super.dispatchKeyEvent(event)
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        ) {
            volumeRefreshTrigger.value += 1
        }
        return handled
    }

    override fun onDestroy() {
        onPendingEraseComplete = null
        if (serviceBound) {
            runCatching { unbindService(serviceConnection) }
            serviceBound = false
        }
        repository.close()
        super.onDestroy()
    }

    private fun requestPermissionsIfNeeded() {
        val missing = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            missing.add(Manifest.permission.READ_MEDIA_AUDIO)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun currentMediaVolumePercent(): Int {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((cur * 100f) / max).roundToInt().coerceIn(0, 100)
    }

    private fun setMediaVolumePercent(percent: Int) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = ((percent.coerceIn(0, 100) * max) / 100f).roundToInt().coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }

    private fun currentAudioOutputLabel(): String {
        val outputs = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        }.getOrNull() ?: return "Phone speaker"
        val bt = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                it.type == AudioDeviceInfo.TYPE_HEARING_AID
        }
        if (bt != null) {
            return bt.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: "Bluetooth audio"
        }
        val wired = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        if (wired != null) {
            return wired.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: "Headphones"
        }
        return "Phone speaker"
    }

    private fun shareTrack(title: String, artist: String) {
        val text = if (artist.isNotBlank()) "$title — $artist" else title
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { startActivity(Intent.createChooser(shareIntent, "Share")) }
    }

    private fun resolveExternalAudioTrack(uri: Uri): LoadedMedia.AlbumTrack? {
        val isContent = uri.scheme.equals("content", ignoreCase = true)
        val source = if (uri.scheme.equals("file", ignoreCase = true)) {
            uri.path
        } else {
            uri.toString()
        }
        if (source.isNullOrBlank()) return null

        var displayName = if (isContent) {
            queryContentDisplayName(uri)?.substringBeforeLast('.')
        } else {
            File(source).nameWithoutExtension
        }.orEmpty().ifBlank { "Audio" }
        var artist = "Files"
        var durationSec = 0

        val retriever = MediaMetadataRetriever()
        try {
            if (isContent) {
                retriever.setDataSource(this, uri)
            } else {
                retriever.setDataSource(source)
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotEmpty() }?.let { displayName = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()?.takeIf { it.isNotEmpty() }?.let { artist = it }
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            durationSec = (durMs / 1000L).toInt().coerceAtLeast(0)
        } catch (_: Exception) {
            // Fall back to filename/0 duration (syncDurationFromPlayer will fill real duration on play).
        } finally {
            runCatching { retriever.release() }
        }

        val track = Track(
            id = source,
            albumId = source,
            title = displayName,
            trackNumber = 1,
            durationSeconds = durationSec,
            filePath = source,
        )
        val singleAlbum = Album(
            id = source,
            title = displayName,
            artist = artist,
            playOn = false,
            tracks = listOf(track),
        )
        return LoadedMedia.AlbumTrack(singleAlbum, 0)
    }

    private fun queryContentDisplayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    }.getOrNull()

    @Composable
    private fun ListenAppHost() {
        val scope = rememberCoroutineScope()
        val service by playbackServiceFlow.collectAsState()
        val snapshot by (service?.snapshot ?: remember { MutableStateFlow(PlaybackSnapshot()) }).collectAsState()
        val refreshTick by refreshTrigger.collectAsState()
        val volumeTick by volumeRefreshTrigger.collectAsState()
        val incomingViewIntent by pendingViewIntent.collectAsState()
        val incomingSection by pendingSection.collectAsState()

        var route by remember { mutableStateOf<ListenRoute>(ListenRoute.Music) }
        var libraryView by remember { mutableStateOf(MusicLibraryView.Albums) }
        var musicSearchOpen by remember { mutableStateOf(false) }
        val musicSearchState = rememberTextFieldState()
        var podSearchOpen by remember { mutableStateOf(false) }
        val podSearchState = rememberTextFieldState()
        var selectedFeedId by remember { mutableStateOf<Long?>(null) }
        var recentTrackRefs by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }

        var scannedAlbums by remember { mutableStateOf<List<Album>>(emptyList()) }
        var activeAlbums by remember { mutableStateOf<List<Album>>(emptyList()) }
        var subscribedFeeds by remember { mutableStateOf<List<PodcastFeed>>(emptyList()) }
        var activeEpisodes by remember { mutableStateOf<List<Episode>>(emptyList()) }
        var deletedItems by remember { mutableStateOf<List<DeletedItem>>(emptyList()) }
        var isFetchingPodcasts by remember { mutableStateOf(false) }
        var podcastFetchError by remember { mutableStateOf<String?>(null) }
        var skipNextPodcastAutoFetch by remember { mutableStateOf(false) }

        val newPodcastAddressState = rememberTextFieldState()
        var isSavingPodcast by remember { mutableStateOf(false) }
        var newPodcastError by remember { mutableStateOf<String?>(null) }
        var eraseError by remember { mutableStateOf<String?>(null) }
        var downloadError by remember { mutableStateOf<String?>(null) }

        var volumePercent by remember { mutableIntStateOf(currentMediaVolumePercent()) }
        var outputDeviceName by remember { mutableStateOf(currentAudioOutputLabel()) }

        fun recordRecent(albumId: String, trackIndex: Int) {
            val pair = albumId to trackIndex
            recentTrackRefs = (listOf(pair) + recentTrackRefs.filterNot { it == pair }).take(10)
        }

        fun reloadLibrary() {
            scope.launch {
                val loadedData = withContext(Dispatchers.IO) {
                    val raw = MusicScanner.scan()
                    val (actAlbums, _) = repository.applyAlbumPrefs(raw)
                    val feeds = repository.listFeeds()
                    val actEps = repository.listActiveEpisodes()
                    val del = repository.listAllDeletedItems(raw)
                    LibraryState(raw, actAlbums, feeds, actEps, del)
                }
                scannedAlbums = loadedData.scannedAlbums
                activeAlbums = loadedData.activeAlbums
                subscribedFeeds = loadedData.feeds
                activeEpisodes = loadedData.episodes
                deletedItems = loadedData.deletedItems
            }
        }

        fun fetchAllSubscribedPodcasts() {
            scope.launch {
                val feeds = withContext(Dispatchers.IO) { repository.listFeeds() }
                if (feeds.isEmpty()) return@launch
                isFetchingPodcasts = true
                podcastFetchError = null
                var lastError: String? = null
                for (feed in feeds) {
                    try {
                        val parsed = PodcastFetcher.fetchFeed(feed.url)
                        withContext(Dispatchers.IO) {
                            repository.upsertFeed(feed.url, parsed.title, parsed.imageUrl)
                            repository.mergeFeedEpisodes(feed.id, parsed.title, parsed.episodes)
                        }
                    } catch (e: Exception) {
                        lastError = e.message ?: "Could not update podcasts."
                    }
                }
                isFetchingPodcasts = false
                podcastFetchError = lastError
                reloadLibrary()
            }
        }

        fun finishErase(returnRoute: ListenRoute) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    repository.eraseAllDeletedDetailed(scannedAlbums)
                }
                reloadLibrary()
                if (result.remainingAlbums > 0) {
                    eraseError = "Could not erase ${result.remainingAlbums} album(s) from storage."
                } else {
                    eraseError = null
                    route = returnRoute
                }
            }
        }

        fun performErase(returnRoute: ListenRoute) {
            scope.launch {
                eraseError = null
                val urisToDelete = withContext(Dispatchers.IO) {
                    val trackPaths = repository.listDeletedAlbumTrackPaths(scannedAlbums)
                    val nonWritable = trackPaths.filter { path ->
                        val f = File(path)
                        f.isFile && !f.canWrite()
                    }
                    if (nonWritable.isNotEmpty()) {
                        MusicScanner.resolveMediaStoreUris(this@ListenActivity, nonWritable)
                    } else {
                        emptyList()
                    }
                }
                if (urisToDelete.isNotEmpty()) {
                    try {
                        val pi = MediaStore.createDeleteRequest(contentResolver, urisToDelete)
                        onPendingEraseComplete = { confirmed ->
                            if (confirmed) {
                                finishErase(returnRoute)
                            } else {
                                eraseError = "Erase was cancelled. Deleted items were kept."
                            }
                        }
                        mediaStoreDeleteLauncher.launch(
                            IntentSenderRequest.Builder(pi.intentSender).build(),
                        )
                    } catch (e: Exception) {
                        eraseError = e.message ?: "Could not request permission to erase audio files."
                    }
                } else {
                    finishErase(returnRoute)
                }
            }
        }

        LaunchedEffect(refreshTick) {
            reloadLibrary()
        }

        LaunchedEffect(volumeTick) {
            volumePercent = currentMediaVolumePercent()
        }

        LaunchedEffect(incomingSection) {
            if (incomingSection.equals("podcasts", ignoreCase = true)) {
                pendingSection.value = null
                route = ListenRoute.Podcasts
            }
        }

        LaunchedEffect(service, incomingViewIntent) {
            val svc = service ?: return@LaunchedEffect
            val viewIntent = incomingViewIntent ?: return@LaunchedEffect
            pendingViewIntent.value = null
            val uri = viewIntent.data ?: return@LaunchedEffect
            val media = withContext(Dispatchers.IO) { resolveExternalAudioTrack(uri) } ?: return@LaunchedEffect
            // Load silently (zero autoplay) and navigate to Player so the user sees the loaded file.
            svc.load(media)
            route = ListenRoute.Player(ListenRoute.Music)
        }

        // Fetch subscribed RSS/Atom feeds ONLY when the user opens Podcasts.
        LaunchedEffect(route) {
            if (route == ListenRoute.Podcasts) {
                if (skipNextPodcastAutoFetch) {
                    skipNextPodcastAutoFetch = false
                } else {
                    fetchAllSubscribedPodcasts()
                }
            }
            if (route is ListenRoute.Player || route is ListenRoute.PlayerOptions) {
                volumePercent = currentMediaVolumePercent()
                outputDeviceName = currentAudioOutputLabel()
                downloadError = null
            }
        }

        BackHandler(enabled = route != ListenRoute.Music && route != ListenRoute.Podcasts) {
            route = when (val r = route) {
                is ListenRoute.AlbumDetail -> ListenRoute.Music
                is ListenRoute.AlbumOptions -> ListenRoute.AlbumDetail(r.albumId)
                is ListenRoute.Player -> r.returnRoute
                is ListenRoute.PlayerOptions -> ListenRoute.Player(r.returnRoute)
                is ListenRoute.Lyrics -> ListenRoute.Player(r.returnRoute)
                is ListenRoute.NewPodcast -> ListenRoute.Podcasts
                is ListenRoute.Deleted -> r.returnRoute
                is ListenRoute.DeletedDetail -> ListenRoute.Deleted(r.returnRoute)
                is ListenRoute.EraseConfirm -> ListenRoute.Deleted(r.returnRoute)
                ListenRoute.Music, ListenRoute.Podcasts -> r
            }
        }

        val nowMillis = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val loaded = snapshot.loaded
        val loadedTrackId = (loaded as? LoadedMedia.AlbumTrack)?.track?.id
        val miniPlayerTitle = loaded?.let { "${it.title} · ${it.creator}" }

        when (val current = route) {
            ListenRoute.Music -> {
                val query = musicSearchState.text.toString().trim().lowercase(Locale.ROOT)
                val filteredAlbums = remember(activeAlbums, query) {
                    if (query.isEmpty()) {
                        activeAlbums
                    } else {
                        activeAlbums.filter { album ->
                            album.title.lowercase(Locale.ROOT).contains(query) ||
                                album.artist.lowercase(Locale.ROOT).contains(query) ||
                                album.tracks.any { it.title.lowercase(Locale.ROOT).contains(query) }
                        }
                    }
                }
                val gridTiles = remember(libraryView, filteredAlbums) {
                    when (libraryView) {
                        MusicLibraryView.Playlists -> emptyList()
                        MusicLibraryView.Albums -> filteredAlbums.map { album ->
                            val songWord = if (album.tracks.size == 1) "1 song" else "${album.tracks.size} songs"
                            MusicGridTile(
                                id = album.id,
                                title = album.title,
                                subtitle = "${album.artist.ifBlank { "Unknown artist" }} · $songWord",
                                tint = coverTintFor(album.coverPlate),
                                coverPath = album.coverPath,
                                fallbackAudioPath = album.tracks.firstOrNull()?.filePath,
                            )
                        }
                        MusicLibraryView.Artists -> filteredAlbums
                            .groupBy { it.artist.ifBlank { "Unknown artist" } }
                            .entries
                            .sortedBy { it.key.lowercase(Locale.ROOT) }
                            .map { (artist, artistAlbums) ->
                                val songCount = artistAlbums.sumOf { it.tracks.size }
                                val albumWord = if (artistAlbums.size == 1) "1 album" else "${artistAlbums.size} albums"
                                val songWord = if (songCount == 1) "1 song" else "$songCount songs"
                                val first = artistAlbums.first()
                                MusicGridTile(
                                    id = "artist:$artist",
                                    title = artist,
                                    subtitle = "$albumWord · $songWord",
                                    tint = coverTintFor(CoverPlate.forKey(artist)),
                                    coverPath = first.coverPath,
                                    fallbackAudioPath = first.tracks.firstOrNull()?.filePath,
                                )
                            }
                        MusicLibraryView.Songs -> emptyList()
                    }
                }
                val allSongs = remember(filteredAlbums, query) {
                    filteredAlbums.flatMap { album ->
                        album.tracks.mapIndexedNotNull { idx, track ->
                            if (query.isNotEmpty() &&
                                !track.title.lowercase(Locale.ROOT).contains(query) &&
                                !album.title.lowercase(Locale.ROOT).contains(query) &&
                                !album.artist.lowercase(Locale.ROOT).contains(query)
                            ) {
                                return@mapIndexedNotNull null
                            }
                            MusicRecentTrack(
                                id = track.id,
                                title = track.title,
                                subtitle = "${album.title} · ${ListenFormatting.formatTrackLength(track.durationSeconds)}",
                                albumId = album.id,
                                trackIndex = idx,
                                coverPath = album.coverPath,
                                fallbackAudioPath = track.filePath,
                            )
                        }
                    }
                }
                val recentTracks = remember(recentTrackRefs, activeAlbums) {
                    val byId = activeAlbums.associateBy { it.id }
                    recentTrackRefs.mapNotNull { (albumId, idx) ->
                        val album = byId[albumId] ?: return@mapNotNull null
                        val track = album.tracks.getOrNull(idx) ?: return@mapNotNull null
                        MusicRecentTrack(
                            id = track.id,
                            title = track.title,
                            subtitle = "${album.title} · ${ListenFormatting.formatTrackLength(track.durationSeconds)}",
                            albumId = album.id,
                            trackIndex = idx,
                            coverPath = album.coverPath,
                            fallbackAudioPath = track.filePath,
                        )
                    }
                }
                val emptyMsg = when {
                    libraryView == MusicLibraryView.Playlists ->
                        "No playlists yet. Switch to Albums to browse your Music folder."
                    activeAlbums.isEmpty() ->
                        "No music in the Music folder of Files."
                    query.isNotEmpty() ->
                        "No matching music."
                    else -> null
                }
                val newPodCount = activeEpisodes.count { it.isNew }
                val podSubtitle = when {
                    newPodCount > 0 -> "$newPodCount new episodes"
                    subscribedFeeds.isNotEmpty() -> "${subscribedFeeds.size} subscriptions"
                    else -> "Subscriptions and episodes"
                }

                MusicLibraryContent(
                    selectedView = libraryView,
                    onSelectView = { libraryView = it },
                    gridTiles = gridTiles,
                    recentTracks = recentTracks,
                    allSongs = allSongs,
                    emptyMessage = emptyMsg,
                    searchOpen = musicSearchOpen,
                    searchState = musicSearchState,
                    onToggleSearch = {
                        musicSearchOpen = !musicSearchOpen
                        if (!musicSearchOpen) musicSearchState.setTextAndPlaceCursorAtEnd("")
                    },
                    onCloseSearch = {
                        musicSearchOpen = false
                        musicSearchState.setTextAndPlaceCursorAtEnd("")
                    },
                    onClickTile = { tile ->
                        if (tile.id.startsWith("artist:")) {
                            val artistName = tile.id.removePrefix("artist:")
                            val firstAlbum = activeAlbums.firstOrNull {
                                it.artist.ifBlank { "Unknown artist" } == artistName
                            }
                            if (firstAlbum != null) {
                                route = ListenRoute.AlbumDetail(firstAlbum.id)
                            }
                        } else {
                            route = ListenRoute.AlbumDetail(tile.id)
                        }
                    },
                    onPlayTrack = { trackItem ->
                        val album = activeAlbums.firstOrNull { it.id == trackItem.albumId }
                        if (album != null && trackItem.trackIndex in album.tracks.indices) {
                            // Load silently (zero autoplay) and open the player.
                            recordRecent(album.id, trackItem.trackIndex)
                            service?.load(LoadedMedia.AlbumTrack(album, trackItem.trackIndex))
                            route = ListenRoute.Player(ListenRoute.Music)
                        }
                    },
                    miniPlayerTitle = miniPlayerTitle,
                    miniPlayerPlaying = snapshot.isPlaying,
                    onOpenPlayer = { route = ListenRoute.Player(ListenRoute.Music) },
                    onToggleMiniPlayer = { service?.togglePlayPause() },
                    podcastsSubtitle = podSubtitle,
                    onOpenPodcasts = { route = ListenRoute.Podcasts },
                    deletedCount = deletedItems.size,
                    onOpenDeleted = { route = ListenRoute.Deleted(ListenRoute.Music) },
                    onClose = { finish() },
                )
            }

            ListenRoute.Podcasts -> {
                val query = podSearchState.text.toString().trim().lowercase(Locale.ROOT)
                val showTiles = remember(subscribedFeeds) {
                    subscribedFeeds.map { feed ->
                        PodcastShowTile(
                            id = feed.id,
                            name = feed.title,
                            tint = coverTintFor(feed.coverPlate),
                        )
                    }
                }
                val filteredEpisodes = remember(activeEpisodes, selectedFeedId, query, nowMillis, zone) {
                    activeEpisodes.filter { ep ->
                        (selectedFeedId == null || ep.feedId == selectedFeedId) &&
                            (query.isEmpty() ||
                                ep.title.lowercase(Locale.ROOT).contains(query) ||
                                ep.podcastTitle.lowercase(Locale.ROOT).contains(query))
                    }.map { ep ->
                        PodcastEpisodeRowItem(
                            episode = ep,
                            meta = ListenFormatting.formatEpisodeHomeMeta(ep, nowMillis, zone),
                        )
                    }
                }
                PodHomeContent(
                    subscriptions = showTiles,
                    episodes = filteredEpisodes,
                    selectedFeedId = selectedFeedId,
                    isFetching = isFetchingPodcasts,
                    fetchError = podcastFetchError,
                    searchOpen = podSearchOpen,
                    searchState = podSearchState,
                    onToggleSearch = {
                        podSearchOpen = !podSearchOpen
                        if (!podSearchOpen) podSearchState.setTextAndPlaceCursorAtEnd("")
                    },
                    onCloseSearch = {
                        podSearchOpen = false
                        podSearchState.setTextAndPlaceCursorAtEnd("")
                    },
                    onSelectShow = { tile ->
                        selectedFeedId = if (selectedFeedId == tile.id) null else tile.id
                    },
                    onPlayEpisode = { ep ->
                        scope.launch {
                            withContext(Dispatchers.IO) { repository.markEpisodeSeen(ep.id) }
                            val fresh = withContext(Dispatchers.IO) { repository.getEpisode(ep.id) }
                                ?: ep.copy(isNew = false)
                            // Load silently (zero autoplay).
                            service?.load(LoadedMedia.PodcastEpisode(fresh))
                            reloadLibrary()
                            route = ListenRoute.Player(ListenRoute.Podcasts)
                        }
                    },
                    onNewPodcast = {
                        newPodcastAddressState.setTextAndPlaceCursorAtEnd("")
                        newPodcastError = null
                        route = ListenRoute.NewPodcast
                    },
                    onOpenMusic = { route = ListenRoute.Music },
                    deletedCount = deletedItems.size,
                    onOpenDeleted = { route = ListenRoute.Deleted(ListenRoute.Podcasts) },
                    onClose = { finish() },
                )
            }

            is ListenRoute.AlbumDetail -> {
                val album = activeAlbums.firstOrNull { it.id == current.albumId }
                if (album == null) {
                    LaunchedEffect(current.albumId) { route = ListenRoute.Music }
                } else {
                    MusicAlbumContent(
                        album = album,
                        loadedTrackId = loadedTrackId,
                        onBack = { route = ListenRoute.Music },
                        onMoreOptions = { route = ListenRoute.AlbumOptions(album.id) },
                        onPlayFromStart = {
                            if (album.tracks.isNotEmpty()) {
                                recordRecent(album.id, 0)
                                service?.load(LoadedMedia.AlbumTrack(album, 0))
                                service?.play()
                                route = ListenRoute.Player(ListenRoute.AlbumDetail(album.id))
                            }
                        },
                        onShufflePlay = {
                            if (album.tracks.isNotEmpty()) {
                                val shuffled = album.copy(tracks = album.tracks.shuffled())
                                recordRecent(album.id, 0)
                                service?.load(LoadedMedia.AlbumTrack(shuffled, 0))
                                service?.play()
                                route = ListenRoute.Player(ListenRoute.AlbumDetail(album.id))
                            }
                        },
                        onOpenTrack = { trackIndex ->
                            // Load silently (zero autoplay) and open the player.
                            recordRecent(album.id, trackIndex)
                            service?.load(LoadedMedia.AlbumTrack(album, trackIndex))
                            route = ListenRoute.Player(ListenRoute.AlbumDetail(album.id))
                        },
                        onTrackMoreOptions = {
                            route = ListenRoute.AlbumOptions(album.id)
                        },
                    )
                }
            }

            is ListenRoute.AlbumOptions -> {
                val album = activeAlbums.firstOrNull { it.id == current.albumId }
                if (album == null) {
                    LaunchedEffect(current.albumId) { route = ListenRoute.Music }
                } else {
                    ListenOptionsContent(
                        title = album.title,
                        playOn = album.playOn,
                        onTogglePlayOn = { checked ->
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.setAlbumPlayOn(album, checked) }
                                service?.updateAlbumPlayOn(album.id, checked)
                                reloadLibrary()
                            }
                        },
                        deleteLabel = "Delete album",
                        onDelete = {
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.softDeleteAlbum(album) }
                                service?.clearIfLoaded(albumId = album.id)
                                reloadLibrary()
                                route = ListenRoute.Music
                            }
                        },
                        deletedCount = deletedItems.size,
                        onOpenDeleted = { route = ListenRoute.Deleted(ListenRoute.AlbumDetail(album.id)) },
                        onBack = { route = ListenRoute.AlbumDetail(album.id) },
                    )
                }
            }

            is ListenRoute.Player -> {
                when (loaded) {
                    is LoadedMedia.AlbumTrack -> MusicNowPlayingContent(
                        trackTitle = loaded.track.title,
                        subtitle = loaded.album.title.ifBlank { loaded.album.artist },
                        positionSeconds = snapshot.positionSeconds,
                        durationSeconds = loaded.durationSeconds,
                        isPlaying = snapshot.isPlaying,
                        outputDeviceName = outputDeviceName,
                        coverPath = loaded.album.coverPath,
                        fallbackAudioPath = loaded.track.filePath,
                        errorMessage = snapshot.errorMessage,
                        onBack = { route = current.returnRoute },
                        onShare = { shareTrack(loaded.track.title, loaded.album.artist) },
                        onMoreOptions = { route = ListenRoute.PlayerOptions(current.returnRoute) },
                        onSeek = { sec -> service?.seekTo(sec) },
                        onPrevious = { service?.skipPrevious() },
                        onTogglePlayPause = { service?.togglePlayPause() },
                        onNext = { service?.skipNext() },
                        onOpenLyrics = { route = ListenRoute.Lyrics(current.returnRoute) },
                    )

                    is LoadedMedia.PodcastEpisode -> {
                        val ep = loaded.episode
                        val isDownloaded = ep.localPath?.let { File(it).isFile } == true
                        val notes = buildString {
                            append(ListenFormatting.formatEpisodePlayerState(ep, nowMillis, zone))
                            if (isDownloaded) append(" · Downloaded")
                        }
                        PodEpisodeContent(
                            episode = ep,
                            subtitle = ListenFormatting.formatEpisodeDetailMeta(ep, zone),
                            positionSeconds = snapshot.positionSeconds,
                            isPlaying = snapshot.isPlaying,
                            notesText = notes,
                            isDownloaded = isDownloaded,
                            errorMessage = downloadError ?: snapshot.errorMessage,
                            onBack = { route = current.returnRoute },
                            onDownload = {
                                if (!isDownloaded) {
                                    downloadError = null
                                    scope.launch {
                                        try {
                                            val file = PodcastFetcher.downloadEpisodeAudio(this@ListenActivity, ep)
                                            withContext(Dispatchers.IO) {
                                                repository.updateEpisodeLocalPath(ep.id, file.absolutePath)
                                            }
                                            val refreshed = withContext(Dispatchers.IO) {
                                                repository.getEpisode(ep.id)
                                            } ?: ep.copy(localPath = file.absolutePath)
                                            service?.load(LoadedMedia.PodcastEpisode(refreshed))
                                            reloadLibrary()
                                        } catch (e: Exception) {
                                            downloadError = e.message ?: "Could not download episode."
                                        }
                                    }
                                }
                            },
                            onMoreOptions = { route = ListenRoute.PlayerOptions(current.returnRoute) },
                            onSeek = { sec -> service?.seekTo(sec) },
                            onSkipBack = { service?.skipBy(-10) },
                            onTogglePlayPause = { service?.togglePlayPause() },
                            onSkipForward = { service?.skipBy(30) },
                        )
                    }

                    null -> {
                        LaunchedEffect(current.returnRoute) {
                            route = current.returnRoute
                        }
                    }
                }
            }

            is ListenRoute.PlayerOptions -> {
                when (loaded) {
                    is LoadedMedia.AlbumTrack -> ListenOptionsContent(
                        title = "Options",
                        mediaVolumePercent = volumePercent,
                        onMediaVolumeChange = { pct ->
                            volumePercent = pct
                            setMediaVolumePercent(pct)
                        },
                        playOn = loaded.album.playOn,
                        onTogglePlayOn = { checked ->
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.setAlbumPlayOn(loaded.album, checked) }
                                service?.updateAlbumPlayOn(loaded.album.id, checked)
                                reloadLibrary()
                            }
                        },
                        deleteLabel = "Delete album",
                        onDelete = {
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.softDeleteAlbum(loaded.album) }
                                service?.clearIfLoaded(albumId = loaded.album.id)
                                reloadLibrary()
                                route = ListenRoute.Music
                            }
                        },
                        deletedCount = deletedItems.size,
                        onOpenDeleted = { route = ListenRoute.Deleted(ListenRoute.Player(current.returnRoute)) },
                        onBack = { route = ListenRoute.Player(current.returnRoute) },
                    )

                    is LoadedMedia.PodcastEpisode -> ListenOptionsContent(
                        title = "Options",
                        mediaVolumePercent = volumePercent,
                        onMediaVolumeChange = { pct ->
                            volumePercent = pct
                            setMediaVolumePercent(pct)
                        },
                        deleteLabel = "Delete episode",
                        onDelete = {
                            val epId = loaded.episode.id
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.softDeleteEpisode(epId) }
                                service?.clearIfLoaded(episodeId = epId)
                                reloadLibrary()
                                route = ListenRoute.Podcasts
                            }
                        },
                        deletedCount = deletedItems.size,
                        onOpenDeleted = { route = ListenRoute.Deleted(ListenRoute.Player(current.returnRoute)) },
                        onBack = { route = ListenRoute.Player(current.returnRoute) },
                    )

                    null -> {
                        LaunchedEffect(current.returnRoute) { route = current.returnRoute }
                    }
                }
            }

            is ListenRoute.Lyrics -> {
                val trackMedia = loaded as? LoadedMedia.AlbumTrack
                ListenLyricsContent(
                    trackTitle = trackMedia?.track?.title ?: "Track",
                    artist = trackMedia?.album?.artist ?: "",
                    onBack = { route = ListenRoute.Player(current.returnRoute) },
                )
            }

            ListenRoute.NewPodcast -> ListenNewPodcastContent(
                addressState = newPodcastAddressState,
                isSaving = isSavingPodcast,
                errorMessage = newPodcastError,
                onBack = { route = ListenRoute.Podcasts },
                onSave = {
                    val normalized = RssFeedParser.normalizeFeedUrl(newPodcastAddressState.text.toString())
                    if (normalized == null) {
                        newPodcastError = "Enter a valid podcast address."
                        return@ListenNewPodcastContent
                    }
                    isSavingPodcast = true
                    newPodcastError = null
                    scope.launch {
                        try {
                            val parsed = PodcastFetcher.fetchFeed(normalized)
                            withContext(Dispatchers.IO) {
                                val feedId = repository.upsertFeed(normalized, parsed.title, parsed.imageUrl)
                                repository.mergeFeedEpisodes(feedId, parsed.title, parsed.episodes)
                            }
                            isSavingPodcast = false
                            skipNextPodcastAutoFetch = true
                            reloadLibrary()
                            route = ListenRoute.Podcasts
                        } catch (e: Exception) {
                            isSavingPodcast = false
                            newPodcastError = e.message ?: "Could not read podcast feed."
                        }
                    }
                },
            )

            is ListenRoute.Deleted -> ListenDeletedContent(
                deletedItems = deletedItems,
                nowMillis = nowMillis,
                zone = zone,
                onBack = { route = current.returnRoute },
                onOpenItem = { item -> route = ListenRoute.DeletedDetail(item, current.returnRoute) },
                onOpenErase = {
                    eraseError = null
                    route = ListenRoute.EraseConfirm(current.returnRoute)
                },
            )

            is ListenRoute.DeletedDetail -> ListenDeletedDetailContent(
                item = current.item,
                nowMillis = nowMillis,
                zone = zone,
                onBack = { route = ListenRoute.Deleted(current.returnRoute) },
                onPutBack = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            when (val item = current.item) {
                                is DeletedItem.DeletedAlbum -> repository.restoreAlbum(item.album.id)
                                is DeletedItem.DeletedEpisode -> repository.restoreEpisode(item.episode.id)
                            }
                        }
                        reloadLibrary()
                        route = ListenRoute.Deleted(current.returnRoute)
                    }
                },
            )

            is ListenRoute.EraseConfirm -> ListenEraseContent(
                deletedCount = deletedItems.size,
                errorMessage = eraseError,
                onBack = { route = ListenRoute.Deleted(current.returnRoute) },
                onConfirmErase = { performErase(current.returnRoute) },
            )
        }
    }

    private data class LibraryState(
        val scannedAlbums: List<Album>,
        val activeAlbums: List<Album>,
        val feeds: List<PodcastFeed>,
        val episodes: List<Episode>,
        val deletedItems: List<DeletedItem>,
    )

    companion object {
        const val EXTRA_SECTION = "section"
    }
}
