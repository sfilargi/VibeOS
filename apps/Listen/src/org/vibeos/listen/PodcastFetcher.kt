/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * On-demand podcast RSS/Atom fetcher and episode audio downloader.
 *
 * Strictly invoked only when the user opens `Podcasts`, saves a new podcast address,
 * or plays an episode that has not yet been downloaded. Zero background polling.
 */
object PodcastFetcher {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_FEED_BYTES = 4 * 1024 * 1024 // 4 MB safety ceiling
    private const val USER_AGENT = "VibeOS-RamsListen/1.0"

    suspend fun fetchFeed(url: String): ParsedFeed = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Feed returned HTTP $code.")
            }
            val bytes = conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_FEED_BYTES) {
                        throw IllegalStateException("Feed is too large.")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
            RssFeedParser.parse(bytes.toString(Charsets.UTF_8))
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Downloads a podcast episode's enclosure audio into `/storage/emulated/0/Podcasts/<feed>/`
     * (falling back to app-private external files dir if shared storage is unavailable).
     */
    suspend fun downloadEpisodeAudio(
        context: Context,
        episode: Episode,
    ): File = withContext(Dispatchers.IO) {
        val existing = episode.localPath?.let { File(it) }
        if (existing != null && existing.isFile && existing.length() > 0L) {
            return@withContext existing
        }

        val root = resolvePodcastsDir(context)
        val feedDir = File(root, sanitizeFileName(episode.podcastTitle)).apply { mkdirs() }
        val ext = guessAudioExtension(episode.audioUrl)
        val target = File(feedDir, "${sanitizeFileName(episode.title)}-${episode.id}.$ext")
        val tmp = File(feedDir, "${target.name}.part")

        val conn = (URL(episode.audioUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Audio download returned HTTP $code.")
            }
            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { output ->
                    input.copyTo(output, bufferSize = 16 * 1024)
                }
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            target
        } catch (e: Exception) {
            tmp.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }

    private fun resolvePodcastsDir(context: Context): File {
        val shared = File(Environment.getExternalStorageDirectory(), Environment.DIRECTORY_PODCASTS)
        if ((shared.exists() && shared.canWrite()) || shared.mkdirs()) {
            return shared
        }
        return File(context.getExternalFilesDir(Environment.DIRECTORY_PODCASTS) ?: context.filesDir, "Podcasts")
            .apply { mkdirs() }
    }

    private fun sanitizeFileName(raw: String): String =
        raw.trim().replace(Regex("[^A-Za-z0-9._ -]"), "_").take(64).ifBlank { "podcast" }

    private fun guessAudioExtension(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val ext = path.substringAfterLast('.', "").lowercase()
        return if (ext in setOf("mp3", "m4a", "ogg", "opus", "aac", "wav")) ext else "mp3"
    }
}
