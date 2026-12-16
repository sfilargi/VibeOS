/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import android.content.Context
import android.os.Environment
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.util.Locale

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
    private const val MAX_EPISODE_BYTES = 500L * 1024L * 1024L // 500 MB safety ceiling
    private const val MIN_FREE_SPACE_HEADROOM = 64L * 1024L * 1024L
    private const val MAX_REDIRECTS = 5
    private const val USER_AGENT = "VibeOS-RamsListen/1.0"

    suspend fun fetchFeed(url: String): ParsedFeed = withContext(Dispatchers.IO) {
        val conn = openValidatedConnection(
            initialUrl = url,
            acceptHeader = "application/rss+xml, application/atom+xml, application/xml, text/xml",
        )
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) runCatching { conn.disconnect() }
        }
        try {
            val bytes = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    coroutineContext.ensureActive()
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
            cancelHandle?.dispose()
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

        val root = resolvePodcastsDir(context).canonicalFile
        val feedDir = File(root, sanitizeFileName(episode.podcastTitle)).canonicalFile
        require(feedDir.path.startsWith(root.path + File.separator)) {
            "Invalid podcast folder path."
        }
        feedDir.mkdirs()

        val ext = guessAudioExtension(episode.audioUrl)
        val target = File(feedDir, "${sanitizeFileName(episode.title)}-${episode.id}.$ext").canonicalFile
        require(target.path.startsWith(feedDir.path + File.separator)) {
            "Invalid episode file path."
        }
        val tmp = File(feedDir, "${target.name}.part")

        val conn = openValidatedConnection(initialUrl = episode.audioUrl, acceptHeader = null)
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) runCatching { conn.disconnect() }
        }
        try {
            val declaredLength = conn.contentLengthLong
            if (declaredLength > MAX_EPISODE_BYTES) {
                throw IllegalStateException("Episode audio is too large.")
            }
            val requiredFree = maxOf(declaredLength.coerceAtLeast(0L), 16L * 1024L * 1024L) +
                MIN_FREE_SPACE_HEADROOM
            val availableBytes = runCatching { StatFs(feedDir.path).availableBytes }.getOrDefault(Long.MAX_VALUE)
            if (availableBytes < requiredFree) {
                throw IllegalStateException("Not enough free storage to download this episode.")
            }

            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_EPISODE_BYTES) {
                            throw IllegalStateException("Episode audio exceeds size limit.")
                        }
                        output.write(buf, 0, read)
                    }
                }
            }
            coroutineContext.ensureActive()
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            target
        } catch (e: Throwable) {
            tmp.delete()
            throw e
        } finally {
            cancelHandle?.dispose()
            conn.disconnect()
        }
    }

    private fun openValidatedConnection(
        initialUrl: String,
        acceptHeader: String?,
    ): HttpURLConnection {
        var currentUrl = validatePublicHttpUrl(initialUrl)
        repeat(MAX_REDIRECTS + 1) { hop ->
            val conn = (currentUrl.openConnection() as? HttpURLConnection)
                ?: throw IllegalArgumentException("Only HTTP and HTTPS addresses are supported.")
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", USER_AGENT)
            if (acceptHeader != null) {
                conn.setRequestProperty("Accept", acceptHeader)
            }
            val code = conn.responseCode
            if (code in 200..299) {
                return conn
            }
            if (code in setOf(301, 302, 303, 307, 308) && hop < MAX_REDIRECTS) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing Location header.")
                }
                val resolved = URI(currentUrl.toString()).resolve(location.trim()).toString()
                currentUrl = validatePublicHttpUrl(resolved)
                return@repeat
            }
            conn.disconnect()
            throw IllegalStateException("Server returned HTTP $code.")
        }
        throw IllegalStateException("Too many redirects.")
    }

    internal fun validatePublicHttpUrl(rawUrl: String): URL {
        val valid = RssFeedParser.validateHttpUrl(rawUrl, allowLocalhost = false)
            ?: throw IllegalArgumentException("Unsupported or invalid podcast URL.")
        val url = URL(valid)
        val scheme = url.protocol.lowercase(Locale.ROOT)
        require(scheme == "http" || scheme == "https") { "Only HTTP and HTTPS addresses are supported." }
        val host = url.host
        require(host.isNotBlank()) { "Missing host in podcast URL." }
        val addresses = InetAddress.getAllByName(host)
        require(addresses.isNotEmpty() && addresses.all { isAllowedPublicAddress(it) }) {
            "Podcast address resolves to a private or local network."
        }
        return url
    }

    internal fun isAllowedPublicAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress || addr.isMulticastAddress
        ) {
            return false
        }
        val bytes = addr.address
        if (addr is Inet4Address && bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // Block 0.0.0.0/8, 100.64.0.0/10 (CGNAT), 198.18.0.0/15, 240.0.0.0/4.
            if (b0 == 0 || b0 >= 224) return false
            if (b0 == 100 && b1 in 64..127) return false
            if (b0 == 198 && (b1 == 18 || b1 == 19)) return false
        } else if (addr is Inet6Address && bytes.size == 16) {
            val first = bytes[0].toInt() and 0xFF
            // Block Unique Local Addresses (fc00::/7).
            if ((first and 0xFE) == 0xFC) return false
        }
        return true
    }

    private fun resolvePodcastsDir(context: Context): File {
        val shared = File(Environment.getExternalStorageDirectory(), Environment.DIRECTORY_PODCASTS)
        if ((shared.exists() && shared.canWrite()) || shared.mkdirs()) {
            return shared
        }
        return File(context.getExternalFilesDir(Environment.DIRECTORY_PODCASTS) ?: context.filesDir, "Podcasts")
            .apply { mkdirs() }
    }

    internal fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .replace(Regex("\\.{2,}"), "_")
            .trim('.', ' ', '_')
            .take(64)
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") "podcast" else cleaned
    }

    private fun guessAudioExtension(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val ext = path.substringAfterLast('.', "").lowercase()
        return if (ext in setOf("mp3", "m4a", "ogg", "opus", "aac", "wav")) ext else "mp3"
    }
}
