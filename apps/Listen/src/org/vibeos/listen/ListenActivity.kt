/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.RamsScreen
import java.io.File
import kotlin.math.roundToInt

/** Navigation routes within RamsListen. */
sealed class ListenRoute {
    data object Music : ListenRoute()
    data object Podcasts : ListenRoute()
    data class AlbumDetail(val albumId: String) : ListenRoute()
    data class Player(val returnRoute: ListenRoute) : ListenRoute()
    data object NewPodcast : ListenRoute()
    data class Deleted(val returnRoute: ListenRoute) : ListenRoute()
    data class DeletedDetail(val item: DeletedItem, val returnRoute: ListenRoute) : ListenRoute()
    data class EraseConfirm(val returnRoute: ListenRoute) : ListenRoute()
}

/**
 * Main Activity for RamsListen (`org.vibeos.listen`).
 *
 * Enforces every RamsOS Listen rule:
 * - Zero autoplay when opening a track, episode, or external audio file.
 * - Podcasts are fetched from subscribed RSS/Atom addresses only when `Podcasts` is opened.
 * - Live `Media` volume scale synced with `AudioManager.STREAM_MUSIC`.
 */
class ListenActivity : ComponentActivity() {

    private lateinit var repository: ListenRepository
    private lateinit var audioManager: AudioManager

    private val playbackServiceFlow = MutableStateFlow<ListenPlaybackService?>(null)
    private var serviceBound = false
    private val refreshTrigger = MutableStateFlow(0)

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
        ActivityResultContracts.RequestPermission(),
    ) {
        refreshTrigger.value += 1
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repository = ListenRepository(this)
        audioManager = getSystemService(AudioManager::class.java)

        val serviceIntent = Intent(this, ListenPlaybackService::class.java)
        startService(serviceIntent)
        serviceBound = bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE)

        requestAudioPermissionIfNeeded()

        setContent {
            ListenAppHost()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleViewIntent(intent)
    }

    override fun onDestroy() {
        if (serviceBound) {
            runCatching { unbindService(serviceConnection) }
            serviceBound = false
        }
        repository.close()
        super.onDestroy()
    }

    private fun requestAudioPermissionIfNeeded() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_MEDIA_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            permissionLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO)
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

    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val data = intent.data ?: return
        val path = if (data.scheme == "file") data.path else data.toString()
        if (path.isNullOrBlank()) return
        val name = File(path).nameWithoutExtension.ifBlank { "Audio" }
        val track = Track(
            id = path,
            albumId = path,
            title = name,
            trackNumber = 1,
            durationSeconds = 180,
            filePath = path,
        )
        val singleAlbum = Album(
            id = path,
            title = name,
            artist = "Files",
            playOn = false,
            tracks = listOf(track),
        )
        // Load silently (zero autoplay).
        playbackServiceFlow.value?.load(LoadedMedia.AlbumTrack(singleAlbum, 0))
    }

    @Composable
    private fun ListenAppHost() {
        val scope = rememberCoroutineScope()
        val service by playbackServiceFlow.collectAsState()
        val snapshot by (service?.snapshot ?: remember { MutableStateFlow(PlaybackSnapshot()) }).collectAsState()
        val refreshTick by refreshTrigger.collectAsState()

        var route by remember { mutableStateOf<ListenRoute>(ListenRoute.Music) }
        var searchQuery by remember { mutableStateOf("") }
        var scannedAlbums by remember { mutableStateOf<List<Album>>(emptyList()) }
        var activeAlbums by remember { mutableStateOf<List<Album>>(emptyList()) }
        var activeEpisodes by remember { mutableStateOf<List<Episode>>(emptyList()) }
        var deletedItems by remember { mutableStateOf<List<DeletedItem>>(emptyList()) }
        var isFetchingPodcasts by remember { mutableStateOf(false) }
        var podcastFetchError by remember { mutableStateOf<String?>(null) }

        var newPodcastAddress by remember { mutableStateOf("") }
        var isSavingPodcast by remember { mutableStateOf(false) }
        var newPodcastError by remember { mutableStateOf<String?>(null) }

        var volumePercent by remember { mutableIntStateOf(currentMediaVolumePercent()) }

        fun reloadLibrary() {
            scope.launch {
                val (scanned, active, eps, deleted) = withContext(Dispatchers.IO) {
                    val raw = MusicScanner.scan()
                    val (actAlbums, _) = repository.applyAlbumPrefs(raw)
                    val actEps = repository.listActiveEpisodes()
                    val del = repository.listAllDeletedItems(raw)
                    Quad(raw, actAlbums, actEps, del)
                }
                scannedAlbums = scanned
                activeAlbums = active
                activeEpisodes = eps
                deletedItems = deleted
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

        LaunchedEffect(refreshTick) {
            reloadLibrary()
        }

        LaunchedEffect(service) {
            if (service != null) {
                handleViewIntent(intent)
            }
        }

        // Fetch subscribed RSS/Atom feeds ONLY when the user opens the Podcasts tab.
        LaunchedEffect(route) {
            if (route == ListenRoute.Podcasts) {
                fetchAllSubscribedPodcasts()
            }
            if (route is ListenRoute.Player) {
                volumePercent = currentMediaVolumePercent()
            }
        }

        BackHandler(enabled = route != ListenRoute.Music && route != ListenRoute.Podcasts) {
            route = when (val r = route) {
                is ListenRoute.AlbumDetail -> ListenRoute.Music
                is ListenRoute.Player -> r.returnRoute
                is ListenRoute.NewPodcast -> ListenRoute.Podcasts
                is ListenRoute.Deleted -> r.returnRoute
                is ListenRoute.DeletedDetail -> ListenRoute.Deleted(r.returnRoute)
                is ListenRoute.EraseConfirm -> ListenRoute.Deleted(r.returnRoute)
                ListenRoute.Music, ListenRoute.Podcasts -> r
            }
        }

        val nowMillis = System.currentTimeMillis()
        val loaded = snapshot.loaded
        val loadedAlbumId = (loaded as? LoadedMedia.AlbumTrack)?.album?.id
        val loadedTrackId = (loaded as? LoadedMedia.AlbumTrack)?.track?.id
        val loadedEpisodeId = (loaded as? LoadedMedia.PodcastEpisode)?.episode?.id

        RamsScreen {
            when (val current = route) {
                ListenRoute.Music -> ListenMusicContent(
                    albums = activeAlbums,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    loadedAlbumId = loadedAlbumId,
                    hasLoadedMedia = loaded != null,
                    deletedCount = deletedItems.size,
                    onSelectTab = { idx ->
                        route = if (idx == 0) ListenRoute.Music else ListenRoute.Podcasts
                    },
                    onOpenAlbum = { album -> route = ListenRoute.AlbumDetail(album.id) },
                    onOpenPlayer = { route = ListenRoute.Player(ListenRoute.Music) },
                    onOpenDeleted = { route = ListenRoute.Deleted(ListenRoute.Music) },
                    onClose = { finish() },
                )

                ListenRoute.Podcasts -> ListenPodcastsContent(
                    episodes = activeEpisodes,
                    nowMillis = nowMillis,
                    loadedEpisodeId = loadedEpisodeId,
                    hasLoadedMedia = loaded != null,
                    deletedCount = deletedItems.size,
                    isFetching = isFetchingPodcasts,
                    fetchError = podcastFetchError,
                    onSelectTab = { idx ->
                        route = if (idx == 0) ListenRoute.Music else ListenRoute.Podcasts
                    },
                    onOpenEpisode = { ep ->
                        scope.launch {
                            withContext(Dispatchers.IO) { repository.markEpisodeSeen(ep.id) }
                            val fresh = withContext(Dispatchers.IO) { repository.getEpisode(ep.id) } ?: ep.copy(isNew = false)
                            // Load silently (zero autoplay).
                            service?.load(LoadedMedia.PodcastEpisode(fresh))
                            reloadLibrary()
                            route = ListenRoute.Player(ListenRoute.Podcasts)
                        }
                    },
                    onOpenPlayer = { route = ListenRoute.Player(ListenRoute.Podcasts) },
                    onOpenDeleted = { route = ListenRoute.Deleted(ListenRoute.Podcasts) },
                    onNewPodcast = {
                        newPodcastAddress = ""
                        newPodcastError = null
                        route = ListenRoute.NewPodcast
                    },
                    onClose = { finish() },
                )

                is ListenRoute.AlbumDetail -> {
                    val album = activeAlbums.firstOrNull { it.id == current.albumId }
                    if (album == null) {
                        route = ListenRoute.Music
                    } else {
                        ListenAlbumContent(
                            album = album,
                            loadedTrackId = loadedTrackId,
                            onBack = { route = ListenRoute.Music },
                            onClose = { finish() },
                            onTogglePlayOn = { checked ->
                                scope.launch {
                                    withContext(Dispatchers.IO) { repository.setAlbumPlayOn(album, checked) }
                                    service?.updateAlbumPlayOn(album.id, checked)
                                    reloadLibrary()
                                }
                            },
                            onOpenTrack = { trackIndex ->
                                // Load silently (zero autoplay) and open the player.
                                service?.load(LoadedMedia.AlbumTrack(album, trackIndex))
                                route = ListenRoute.Player(ListenRoute.AlbumDetail(album.id))
                            },
                            onDeleteAlbum = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { repository.softDeleteAlbum(album) }
                                    service?.clearIfLoaded(albumId = album.id)
                                    reloadLibrary()
                                    route = ListenRoute.Music
                                }
                            },
                            onPlayFromStart = {
                                if (album.tracks.isNotEmpty()) {
                                    service?.load(LoadedMedia.AlbumTrack(album, 0))
                                    service?.play()
                                    route = ListenRoute.Player(ListenRoute.AlbumDetail(album.id))
                                }
                            },
                        )
                    }
                }

                is ListenRoute.Player -> {
                    when (loaded) {
                        is LoadedMedia.AlbumTrack -> ListenTrackPlayerContent(
                            album = loaded.album,
                            trackIndex = loaded.trackIndex,
                            positionSeconds = snapshot.positionSeconds,
                            isPlaying = snapshot.isPlaying,
                            mediaVolumePercent = volumePercent,
                            errorMessage = snapshot.errorMessage,
                            onBack = { route = current.returnRoute },
                            onClose = { finish() },
                            onSeek = { sec -> service?.seekTo(sec) },
                            onMediaVolumeChange = { pct ->
                                volumePercent = pct
                                setMediaVolumePercent(pct)
                            },
                            onPrevious = { service?.skipPrevious() },
                            onNext = { service?.skipNext() },
                            onTogglePlayPause = { service?.togglePlayPause() },
                        )

                        is LoadedMedia.PodcastEpisode -> ListenEpisodePlayerContent(
                            episode = loaded.episode,
                            nowMillis = nowMillis,
                            positionSeconds = snapshot.positionSeconds,
                            isPlaying = snapshot.isPlaying,
                            mediaVolumePercent = volumePercent,
                            errorMessage = snapshot.errorMessage,
                            onBack = { route = current.returnRoute },
                            onClose = { finish() },
                            onSeek = { sec -> service?.seekTo(sec) },
                            onMediaVolumeChange = { pct ->
                                volumePercent = pct
                                setMediaVolumePercent(pct)
                            },
                            onSkipBack = { service?.skipBy(-15) },
                            onSkipForward = { service?.skipBy(15) },
                            onDeleteEpisode = {
                                val epId = loaded.episode.id
                                scope.launch {
                                    withContext(Dispatchers.IO) { repository.softDeleteEpisode(epId) }
                                    service?.clearIfLoaded(episodeId = epId)
                                    reloadLibrary()
                                    route = ListenRoute.Podcasts
                                }
                            },
                            onTogglePlayPause = { service?.togglePlayPause() },
                        )

                        null -> {
                            route = current.returnRoute
                        }
                    }
                }

                ListenRoute.NewPodcast -> ListenNewPodcastContent(
                    address = newPodcastAddress,
                    onAddressChange = {
                        newPodcastAddress = it
                        newPodcastError = null
                    },
                    isSaving = isSavingPodcast,
                    errorMessage = newPodcastError,
                    onBack = { route = ListenRoute.Podcasts },
                    onSave = {
                        val normalized = RssFeedParser.normalizeFeedUrl(newPodcastAddress)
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
                    onBack = { route = current.returnRoute },
                    onClose = { finish() },
                    onOpenItem = { item -> route = ListenRoute.DeletedDetail(item, current.returnRoute) },
                    onOpenErase = { route = ListenRoute.EraseConfirm(current.returnRoute) },
                )

                is ListenRoute.DeletedDetail -> ListenDeletedDetailContent(
                    item = current.item,
                    nowMillis = nowMillis,
                    onBack = { route = ListenRoute.Deleted(current.returnRoute) },
                    onClose = { finish() },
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
                    onBack = { route = ListenRoute.Deleted(current.returnRoute) },
                    onConfirmErase = {
                        scope.launch {
                            withContext(Dispatchers.IO) { repository.eraseAllDeleted() }
                            reloadLibrary()
                            route = current.returnRoute
                        }
                    },
                )
            }
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
