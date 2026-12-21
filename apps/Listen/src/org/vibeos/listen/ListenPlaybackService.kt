/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Foreground [MediaSession] audio playback service for VibeListen.
 *
 * Rules enforced:
 * - Zero autoplay: loading a track or episode prepares metadata and saved position silently;
 *   audio starts only when [play] is explicitly requested.
 * - Explicit continuation: album tracks advance only when `album.playOn` is true and a next track
 *   exists; episodes always stop at their end.
 * - Pauses automatically on `ACTION_AUDIO_BECOMING_NOISY` or audio-focus loss.
 */
class ListenPlaybackService : Service() {

    inner class LocalBinder : Binder() {
        val service: ListenPlaybackService get() = this@ListenPlaybackService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var repository: ListenRepository
    private lateinit var audioManager: AudioManager
    private lateinit var mediaSession: MediaSession
    private var mediaPlayer: MediaPlayer? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var preparedSource: String? = null
    private var positionTicker: Job? = null
    private var downloadJob: Job? = null
    private var prepareJob: Job? = null
    private var noisyReceiverRegistered = false
    private var isBound = false

    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pause()
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                abandonAudioFocus()
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> mediaPlayer?.setVolume(0.25f, 0.25f)
            AudioManager.AUDIOFOCUS_GAIN -> mediaPlayer?.setVolume(1.0f, 1.0f)
        }
    }

    override fun onCreate() {
        super.onCreate()
        repository = ListenRepository(this)
        audioManager = getSystemService(AudioManager::class.java)
        ensureNotificationChannel()

        mediaSession = MediaSession(this, "VibeListen").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() = play()
                    override fun onPause() = pause()
                    override fun onStop() = pause()
                    override fun onSeekTo(pos: Long) = seekTo((pos / 1000L).toInt())
                    override fun onSkipToNext() = skipNext()
                    override fun onSkipToPrevious() = skipPrevious()
                },
            )
            isActive = true
        }
        registerReceiver(
            becomingNoisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            Context.RECEIVER_NOT_EXPORTED,
        )
        noisyReceiverRegistered = true
    }

    override fun onBind(intent: Intent?): IBinder {
        isBound = true
        return binder
    }

    override fun onRebind(intent: Intent?) {
        isBound = true
        super.onRebind(intent)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        isBound = false
        stopSelfIfIdle()
        return true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> play()
            ACTION_PAUSE -> pause()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        positionTicker?.cancel()
        downloadJob?.cancel()
        prepareJob?.cancel()
        persistEpisodePositionSync()
        releasePlayer()
        abandonAudioFocus()
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
        mediaSession.isActive = false
        mediaSession.release()
        repository.close()
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * Loads a track or episode silently without starting playback (zero autoplay).
     */
    fun load(media: LoadedMedia, startPositionSeconds: Int = 0) {
        downloadJob?.cancel()
        downloadJob = null
        prepareJob?.cancel()
        prepareJob = null
        persistEpisodePositionAsync()
        val sameItem = isSameMedia(_snapshot.value.loaded, media)
        if (sameItem) {
            _snapshot.value = _snapshot.value.copy(loaded = media, errorMessage = null)
            updateMediaSession()
            return
        }
        releasePlayer()
        val initialPos = when (media) {
            is LoadedMedia.PodcastEpisode -> {
                val dur = media.episode.durationSeconds
                if (dur > 0) media.episode.positionSeconds.coerceIn(0, dur)
                else media.episode.positionSeconds.coerceAtLeast(0)
            }
            is LoadedMedia.AlbumTrack -> startPositionSeconds.coerceIn(0, media.durationSeconds)
        }

        _snapshot.value = PlaybackSnapshot(
            loaded = media,
            isPlaying = false,
            positionSeconds = initialPos,
            errorMessage = null,
        )
        updateMediaSession()
    }

    /** Updates the currently loaded album's `playOn` flag without interrupting playback. */
    fun updateAlbumPlayOn(albumId: String, playOn: Boolean) {
        val loaded = _snapshot.value.loaded as? LoadedMedia.AlbumTrack ?: return
        if (loaded.album.id != albumId) return
        _snapshot.value = _snapshot.value.copy(
            loaded = loaded.copy(album = loaded.album.copy(playOn = playOn)),
        )
    }

    /** Clears the player if the currently loaded album or episode was deleted. */
    fun clearIfLoaded(albumId: String? = null, episodeId: Long? = null) {
        val loaded = _snapshot.value.loaded ?: return
        val shouldClear = when (loaded) {
            is LoadedMedia.AlbumTrack -> albumId != null && loaded.album.id == albumId
            is LoadedMedia.PodcastEpisode -> episodeId != null && loaded.episode.id == episodeId
        }
        if (shouldClear) {
            pause()
            releasePlayer()
            abandonAudioFocus()
            _snapshot.value = PlaybackSnapshot()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelfIfIdle()
        }
    }

    /** Starts playback of the currently loaded track or episode. */
    fun play() {
        val loaded = _snapshot.value.loaded ?: return
        if (downloadJob?.isActive == true || prepareJob?.isActive == true) return
        if (!requestAudioFocus()) return

        // Promote to a started service only when playback actually starts so background play survives unbind.
        runCatching { startService(Intent(this, ListenPlaybackService::class.java)) }

        when (loaded) {
            is LoadedMedia.AlbumTrack -> startSource(loaded.track.filePath, _snapshot.value.positionSeconds)
            is LoadedMedia.PodcastEpisode -> {
                downloadJob = serviceScope.launch {
                    try {
                        val existingPath = withContext(Dispatchers.IO) {
                            loaded.episode.localPath?.takeIf { File(it).isFile }
                        }
                        if (existingPath != null) {
                            downloadJob = null
                            startSource(existingPath, _snapshot.value.positionSeconds)
                            return@launch
                        }
                        val file = PodcastFetcher.downloadEpisodeAudio(this@ListenPlaybackService, loaded.episode)
                        withContext(Dispatchers.IO) {
                            repository.updateEpisodeLocalPath(loaded.episode.id, file.absolutePath)
                        }
                        val currentLoaded = _snapshot.value.loaded as? LoadedMedia.PodcastEpisode
                        if (currentLoaded?.episode?.id != loaded.episode.id) {
                            downloadJob = null
                            return@launch
                        }
                        val updated = currentLoaded.copy(
                            episode = currentLoaded.episode.copy(localPath = file.absolutePath),
                        )
                        _snapshot.value = _snapshot.value.copy(loaded = updated, errorMessage = null)
                        downloadJob = null
                        startSource(file.absolutePath, _snapshot.value.positionSeconds)
                    } catch (e: CancellationException) {
                        downloadJob = null
                        throw e
                    } catch (e: Exception) {
                        downloadJob = null
                        abandonAudioFocus()
                        _snapshot.value = _snapshot.value.copy(
                            isPlaying = false,
                            errorMessage = e.message ?: "Could not download episode.",
                        )
                        stopSelfIfIdle()
                    }
                }
            }
        }
    }

    fun pause() {
        downloadJob?.cancel()
        downloadJob = null
        prepareJob?.cancel()
        prepareJob = null
        mediaPlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) {
                    mp.pause()
                }
            }
            val pos = runCatching { (mp.currentPosition / 1000).coerceAtLeast(0) }
                .getOrDefault(_snapshot.value.positionSeconds)
            _snapshot.value = _snapshot.value.copy(
                isPlaying = false,
                positionSeconds = pos,
            )
        } ?: run {
            _snapshot.value = _snapshot.value.copy(isPlaying = false)
        }
        positionTicker?.cancel()
        persistEpisodePositionAsync()
        updateMediaSession()
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelfIfIdle()
    }

    fun togglePlayPause() {
        if (_snapshot.value.isPlaying || downloadJob?.isActive == true || prepareJob?.isActive == true) {
            pause()
        } else {
            play()
        }
    }

    fun seekTo(seconds: Int) {
        val loaded = _snapshot.value.loaded ?: return
        val clamped = seconds.coerceIn(0, loaded.durationSeconds)
        runCatching { mediaPlayer?.seekTo(clamped * 1000) }
        _snapshot.value = _snapshot.value.copy(positionSeconds = clamped)
        persistEpisodePositionAsync()
        updateMediaSession()
    }

    fun skipBy(deltaSeconds: Int) {
        val loaded = _snapshot.value.loaded ?: return
        val target = ListenFormatting.clampSkip(
            positionSeconds = _snapshot.value.positionSeconds,
            deltaSeconds = deltaSeconds,
            durationSeconds = loaded.durationSeconds,
        )
        seekTo(target)
    }

    fun skipPrevious() {
        val loaded = _snapshot.value.loaded as? LoadedMedia.AlbumTrack ?: return
        val wasPlaying = _snapshot.value.isPlaying
        if (loaded.trackIndex > 0) {
            load(loaded.copy(trackIndex = loaded.trackIndex - 1), startPositionSeconds = 0)
            if (wasPlaying) play()
        } else {
            seekTo(0)
        }
    }

    fun skipNext() {
        val loaded = _snapshot.value.loaded as? LoadedMedia.AlbumTrack ?: return
        val wasPlaying = _snapshot.value.isPlaying
        val next = loaded.trackIndex + 1
        if (next < loaded.album.tracks.size) {
            load(loaded.copy(trackIndex = next), startPositionSeconds = 0)
            if (wasPlaying) play()
        }
    }

    private fun startSource(path: String, startPosSeconds: Int) {
        val existing = mediaPlayer
        if (existing != null && preparedSource == path) {
            beginPreparedPlayback(existing, startPosSeconds)
            return
        }

        prepareJob?.cancel()
        prepareJob = serviceScope.launch {
            releasePlayer()
            val prepared: MediaPlayer? = try {
                withContext(Dispatchers.IO) {
                    val mp = MediaPlayer()
                    try {
                        mp.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                        mp.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build(),
                        )
                        if (path.startsWith("content://")) {
                            mp.setDataSource(applicationContext, Uri.parse(path))
                        } else {
                            mp.setDataSource(path)
                        }
                        mp.prepare()
                        mp
                    } catch (e: Exception) {
                        runCatching { mp.release() }
                        throw e
                    }
                }
            } catch (e: CancellationException) {
                prepareJob = null
                throw e
            } catch (e: Exception) {
                prepareJob = null
                abandonAudioFocus()
                _snapshot.value = _snapshot.value.copy(
                    isPlaying = false,
                    errorMessage = e.message ?: "Could not open audio file.",
                )
                updateMediaSession()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelfIfIdle()
                return@launch
            }

            prepareJob = null
            if (prepared == null) return@launch
            prepared.setOnCompletionListener { handleCompletion() }
            prepared.setOnErrorListener { _, _, _ ->
                releasePlayer()
                abandonAudioFocus()
                _snapshot.value = _snapshot.value.copy(
                    isPlaying = false,
                    errorMessage = "Could not play this audio file.",
                )
                updateMediaSession()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelfIfIdle()
                true
            }
            mediaPlayer = prepared
            preparedSource = path
            syncDurationFromPlayer(prepared)
            beginPreparedPlayback(prepared, startPosSeconds)
        }
    }

    private fun beginPreparedPlayback(mp: MediaPlayer, startPosSeconds: Int) {
        try {
            val durMs = mp.duration
            if (startPosSeconds > 0 && (durMs <= 0 || startPosSeconds * 1000 < durMs)) {
                mp.seekTo(startPosSeconds * 1000)
            }
            mp.start()
            _snapshot.value = _snapshot.value.copy(isPlaying = true, errorMessage = null)
            startForegroundPlayback()
            updateMediaSession()
            startPositionTicker()
        } catch (e: Exception) {
            releasePlayer()
            abandonAudioFocus()
            _snapshot.value = _snapshot.value.copy(
                isPlaying = false,
                errorMessage = e.message ?: "Could not start playback.",
            )
            updateMediaSession()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelfIfIdle()
        }
    }

    private fun syncDurationFromPlayer(mp: MediaPlayer) {
        val realDurationSec = runCatching { (mp.duration / 1000).coerceAtLeast(0) }.getOrDefault(0)
        if (realDurationSec <= 0) return
        val current = _snapshot.value.loaded ?: return
        when (current) {
            is LoadedMedia.PodcastEpisode -> {
                if (current.episode.durationSeconds <= 0) {
                    val updatedEp = current.episode.copy(durationSeconds = realDurationSec)
                    _snapshot.value = _snapshot.value.copy(loaded = current.copy(episode = updatedEp))
                    serviceScope.launch(Dispatchers.IO) {
                        repository.updateEpisodeDuration(updatedEp.id, realDurationSec)
                    }
                }
            }
            is LoadedMedia.AlbumTrack -> {
                if (current.track.durationSeconds <= 0) {
                    val tracks = current.album.tracks.toMutableList()
                    tracks[current.trackIndex] = current.track.copy(durationSeconds = realDurationSec)
                    _snapshot.value = _snapshot.value.copy(
                        loaded = current.copy(album = current.album.copy(tracks = tracks)),
                    )
                }
            }
        }
    }

    private fun handleCompletion() {
        val loaded = _snapshot.value.loaded ?: return
        when (val outcome = ListenFormatting.resolveCompletion(loaded)) {
            is CompletionOutcome.PlayTrack -> {
                val trackMedia = loaded as LoadedMedia.AlbumTrack
                load(trackMedia.copy(trackIndex = outcome.nextTrackIndex), startPositionSeconds = 0)
                play()
            }
            CompletionOutcome.Stop -> {
                positionTicker?.cancel()
                _snapshot.value = _snapshot.value.copy(isPlaying = false, positionSeconds = 0)
                persistEpisodePositionAsync()
                updateMediaSession()
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelfIfIdle()
            }
        }
    }

    private fun startPositionTicker() {
        positionTicker?.cancel()
        positionTicker = serviceScope.launch {
            while (isActive) {
                val mp = mediaPlayer
                if (mp != null && runCatching { mp.isPlaying }.getOrDefault(false)) {
                    val posSec = runCatching { (mp.currentPosition / 1000).coerceAtLeast(0) }
                        .getOrDefault(_snapshot.value.positionSeconds)
                    if (posSec != _snapshot.value.positionSeconds) {
                        _snapshot.value = _snapshot.value.copy(positionSeconds = posSec)
                        if (posSec % 5 == 0) persistEpisodePositionAsync()
                    }
                }
                delay(500L)
            }
        }
    }

    private fun persistEpisodePositionAsync() {
        val loaded = _snapshot.value.loaded as? LoadedMedia.PodcastEpisode ?: return
        val id = loaded.episode.id
        val pos = _snapshot.value.positionSeconds
        serviceScope.launch(Dispatchers.IO) {
            runCatching { repository.updateEpisodePosition(id, pos) }
        }
    }

    private fun persistEpisodePositionSync() {
        val loaded = _snapshot.value.loaded as? LoadedMedia.PodcastEpisode ?: return
        runCatching { repository.updateEpisodePosition(loaded.episode.id, _snapshot.value.positionSeconds) }
    }

    private fun releasePlayer() {
        positionTicker?.cancel()
        mediaPlayer?.let { mp ->
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
        mediaPlayer = null
        preparedSource = null
    }

    private fun stopSelfIfIdle() {
        if (!isBound &&
            !_snapshot.value.isPlaying &&
            downloadJob?.isActive != true &&
            prepareJob?.isActive != true
        ) {
            stopSelf()
        }
    }

    private fun requestAudioFocus(): Boolean {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setOnAudioFocusChangeListener(audioFocusListener)
            .build()
        audioFocusRequest = req
        return audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        audioFocusRequest = null
    }

    private fun updateMediaSession() {
        val snap = _snapshot.value
        val loaded = snap.loaded
        if (loaded != null) {
            mediaSession.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, loaded.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, loaded.creator)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, loaded.durationSeconds * 1000L)
                    .build(),
            )
        }
        val state = if (snap.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        var actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SEEK_TO
        if (loaded is LoadedMedia.AlbumTrack) {
            actions = actions or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS
        }
        mediaSession.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(state, snap.positionSeconds * 1000L, if (snap.isPlaying) 1f else 0f)
                .build(),
        )
    }

    private fun startForegroundPlayback() {
        val snap = _snapshot.value
        val loaded = snap.loaded ?: return
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, ListenActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(loaded.title)
            .setContentText(loaded.creator)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(contentIntent)
            .setOngoing(snap.isPlaying)
            .setStyle(Notification.MediaStyle().setMediaSession(mediaSession.sessionToken))
            .build()
        startForeground(
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
    }

    private fun ensureNotificationChannel() {
        ensureNotificationChannel(this)
    }

    private fun isSameMedia(a: LoadedMedia?, b: LoadedMedia): Boolean = when {
        a is LoadedMedia.AlbumTrack && b is LoadedMedia.AlbumTrack ->
            a.album.id == b.album.id && a.trackIndex == b.trackIndex
        a is LoadedMedia.PodcastEpisode && b is LoadedMedia.PodcastEpisode ->
            a.episode.id == b.episode.id
        else -> false
    }

    companion object {
        const val ACTION_PLAY = "org.vibeos.listen.ACTION_PLAY"
        const val ACTION_PAUSE = "org.vibeos.listen.ACTION_PAUSE"
        const val CHANNEL_ID = "vibe_listen_playback"
        // Legacy r36 channel ID migrated once (preserving user choices) and deleted.
        const val LEGACY_CHANNEL_ID = "rams_listen_playback"
        private const val NOTIFICATION_ID = 6101

        fun ensureNotificationChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            org.vibeos.design.StorageMigrations.migrateNotificationChannel(
                nm = nm,
                oldId = LEGACY_CHANNEL_ID,
                newId = CHANNEL_ID,
                name = "Playback",
                defaultImportance = NotificationManager.IMPORTANCE_LOW,
            )
        }
    }
}
