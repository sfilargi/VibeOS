/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Minimal HTTPS client for F-Droid Index v2 (`entry.jar` + `index-v2.json`) and APK downloads.
 * Zero telemetry, zero third-party HTTP libraries, strict JAR signature & SHA-256 verification.
 */
interface StoreNetworkClient {
    fun fetchVerifiedIndex(
        repoUrl: String,
        expectedCertSha256: String,
        cacheDir: File,
        previousTimestamp: Long,
        isCancelled: () -> Boolean = { false },
    ): FDroidIndex

    fun downloadVerifiedApk(
        repoUrl: String,
        version: FDroidVersion,
        destFile: File,
        isCancelled: () -> Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File

    /** Aborts any in-flight HTTP connections immediately on cancellation. */
    fun abortActiveRequests() = Unit
}

class CancelledDownloadException : IOException("Download stopped by user")

class FDroidHttpClient(
    private val connectTimeoutMs: Int = 20_000,
    private val readTimeoutMs: Int = 45_000,
    private val allowLoopbackHttpForTests: Boolean = false,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
) : StoreNetworkClient {

    private val activeConnections: MutableSet<HttpURLConnection> =
        Collections.newSetFromMap(ConcurrentHashMap())

    override fun abortActiveRequests() {
        for (conn in activeConnections.toList()) {
            runCatching { conn.disconnect() }
        }
    }

    override fun fetchVerifiedIndex(
        repoUrl: String,
        expectedCertSha256: String,
        cacheDir: File,
        previousTimestamp: Long,
        isCancelled: () -> Boolean,
    ): FDroidIndex {
        cacheDir.mkdirs()
        val base = repoUrl.trimEnd('/')
        val entryJarTmp = File(cacheDir, "entry.jar.part")
        val indexTmp = File(cacheDir, "index-v2.json.part")
        val cachedIndex = File(cacheDir, "index-v2.json")

        try {
            if (isCancelled()) throw CancelledDownloadException()
            downloadToFile(
                urlStr = "$base${FDroidRepoConfig.ENTRY_JAR_PATH}",
                dest = entryJarTmp,
                maxBytes = MAX_ENTRY_JAR_BYTES,
                isCancelled = isCancelled,
                onProgress = { _, _ -> },
            )

            val entryBytes = FDroidSignatureVerifier.verifyJarEntry(
                jarFile = entryJarTmp,
                entryName = FDroidRepoConfig.ENTRY_JSON_NAME,
                expectedCertSha256Hex = expectedCertSha256,
            )
            val entry = FDroidIndexV2Parser.parseEntryJson(
                String(entryBytes, StandardCharsets.UTF_8),
            )
            FDroidSignatureVerifier.verifyTimestampNotRolledBack(entry.timestamp, previousTimestamp)
            FDroidSignatureVerifier.verifyMaxAge(entry.timestamp, entry.maxAge, clockMillis())

            val indexPath = if (entry.indexName.startsWith("/")) entry.indexName else "/${entry.indexName}"
            downloadToFile(
                urlStr = "$base$indexPath",
                dest = indexTmp,
                maxBytes = MAX_INDEX_JSON_BYTES,
                isCancelled = isCancelled,
                onProgress = { _, _ -> },
            )
            if (isCancelled()) throw CancelledDownloadException()
            FDroidSignatureVerifier.verifyFileSha256(indexTmp, entry.indexSha256)

            // Stream-parse directly from disk to avoid materializing a 45+ MB UTF-16 String.
            val parsed = indexTmp.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                FDroidIndexV2Parser.parseIndexV2(reader)
            }.copy(timestamp = entry.timestamp)

            if (cachedIndex.exists()) cachedIndex.delete()
            if (!indexTmp.renameTo(cachedIndex)) {
                indexTmp.copyTo(cachedIndex, overwrite = true)
                indexTmp.delete()
            }
            return parsed
        } finally {
            entryJarTmp.delete()
            indexTmp.delete()
        }
    }

    override fun downloadVerifiedApk(
        repoUrl: String,
        version: FDroidVersion,
        destFile: File,
        isCancelled: () -> Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File {
        destFile.parentFile?.mkdirs()
        val partFile = File(destFile.parentFile, "${destFile.name}.part")
        val base = repoUrl.trimEnd('/')
        val apkPath = if (version.apkName.startsWith("/")) version.apkName else "/${version.apkName}"
        try {
            downloadToFile(
                urlStr = "$base$apkPath",
                dest = partFile,
                maxBytes = MAX_APK_BYTES,
                expectedTotalBytes = version.sizeBytes,
                isCancelled = isCancelled,
                onProgress = onProgress,
            )
            if (isCancelled()) throw CancelledDownloadException()
            FDroidSignatureVerifier.verifyFileSha256(partFile, version.sha256)
            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }
            return destFile
        } finally {
            partFile.delete()
        }
    }

    private fun downloadToFile(
        urlStr: String,
        dest: File,
        maxBytes: Long,
        expectedTotalBytes: Long = -1L,
        isCancelled: () -> Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ) {
        val url = URL(urlStr)
        val scheme = url.protocol.lowercase()
        val host = url.host.lowercase()
        val isLoopback = host == "127.0.0.1" || host == "localhost"
        if (scheme != "https" && !(allowLoopbackHttpForTests && scheme == "http" && isLoopback)) {
            throw IOException("Refusing non-HTTPS store URL: $urlStr")
        }

        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "VibeOS-VibeAppStore/1")
            setRequestProperty("Accept-Encoding", "identity")
        }
        activeConnections.add(conn)
        try {
            if (isCancelled()) throw CancelledDownloadException()
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("HTTP $code downloading $urlStr")
            }
            val total = when {
                expectedTotalBytes > 0L -> expectedTotalBytes
                conn.contentLengthLong > 0L -> conn.contentLengthLong
                else -> 0L
            }
            conn.inputStream.use { input ->
                FileOutputStream(dest).use { output ->
                    val buf = ByteArray(64 * 1024)
                    var downloaded = 0L
                    var lastReported = 0L
                    while (true) {
                        if (isCancelled()) throw CancelledDownloadException()
                        val n = input.read(buf)
                        if (n <= 0) break
                        downloaded += n
                        if (downloaded > maxBytes) {
                            throw IOException("Download exceeds limit ($maxBytes bytes)")
                        }
                        output.write(buf, 0, n)
                        if (downloaded - lastReported >= PROGRESS_STEP_BYTES || downloaded == total) {
                            lastReported = downloaded
                            onProgress(downloaded, total.coerceAtLeast(downloaded))
                        }
                    }
                    output.flush()
                    onProgress(downloaded, total.coerceAtLeast(downloaded))
                }
            }
        } catch (e: IOException) {
            if (isCancelled()) throw CancelledDownloadException()
            throw e
        } finally {
            activeConnections.remove(conn)
            conn.disconnect()
        }
    }

    companion object {
        private const val PROGRESS_STEP_BYTES = 256 * 1024L
        private const val MAX_ENTRY_JAR_BYTES = 16L * 1024L * 1024L
        private const val MAX_INDEX_JSON_BYTES = 128L * 1024L * 1024L
        private const val MAX_APK_BYTES = 1024L * 1024L * 1024L // 1 GiB safety cap
    }
}
