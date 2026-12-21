/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import android.content.Context
import android.net.Uri
import android.os.StatFs
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Manages offline regional OpenStreetMap `.vmap` packs stored under `filesDir/maps/<id>/`.
 *
 * Network access is strictly opt-in: [fetchRemoteIndex] and [downloadPack] are invoked
 * ONLY when the user explicitly requests them on the Offline maps screen, and enforce
 * HTTPS pinned to [ALLOWED_REMOTE_HOST], mandatory 64-hex SHA-256 verification on both
 * archive and inner pack files, hard size caps, and free-space checks.
 * Packs can also be imported completely offline from Files via [importPackFromUri].
 */
class MapPackManager(private val context: Context) {

    val packsRoot: File = File(context.filesDir, "maps").apply { mkdirs() }

    fun listInstalledPacks(): List<InstalledMapPack> {
        val dirs = packsRoot.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?: return emptyList()
        return dirs.mapNotNull { loadInstalledPack(it) }.sortedBy { it.name.lowercase() }
    }

    private fun loadInstalledPack(dir: File): InstalledMapPack? {
        val tilesFile = File(dir, "tiles.pmtiles")
        if (!tilesFile.isFile) return null
        val manifestFile = File(dir, "manifest.json")
        val noticeFile = File(dir, "NOTICE.txt")
        val placesFile = File(dir, "places.sqlite")
        val routingFile = File(dir, "routing.vrg")

        if (manifestFile.isFile) {
            return try {
                val obj = JSONObject(
                    readFileTextBounded(manifestFile, MAX_METADATA_FILE_BYTES, "manifest.json"),
                )
                val bboxArr = obj.optJSONArray("bbox")
                val bbox = if (bboxArr != null && bboxArr.length() == 4) {
                    doubleArrayOf(
                        bboxArr.getDouble(0),
                        bboxArr.getDouble(1),
                        bboxArr.getDouble(2),
                        bboxArr.getDouble(3),
                    )
                } else {
                    doubleArrayOf(-180.0, -85.0, 180.0, 85.0)
                }
                val centerArr = obj.optJSONArray("center")
                val center = if (centerArr != null && centerArr.length() == 2) {
                    GeoPoint(centerArr.getDouble(1), centerArr.getDouble(0))
                } else {
                    GeoPoint((bbox[1] + bbox[3]) * 0.5, (bbox[0] + bbox[2]) * 0.5)
                }
                val noticeText = if (noticeFile.isFile) {
                    readFileTextBounded(noticeFile, MAX_METADATA_FILE_BYTES, "NOTICE.txt")
                } else {
                    DEFAULT_NOTICE
                }
                InstalledMapPack(
                    id = obj.optString("id", dir.name),
                    name = obj.optString("name", dir.name),
                    country = obj.optString("country", ""),
                    version = obj.optString("version", ""),
                    bbox = bbox,
                    center = center,
                    centerZoom = obj.optInt("center_zoom", 13),
                    attribution = obj.optString("attribution", "© OpenStreetMap contributors"),
                    license = obj.optString("license", "ODbL-1.0"),
                    sourceDate = obj.optString("source_date", ""),
                    unpackedSizeBytes = obj.optLong("unpacked_size", dirTotalSize(dir)),
                    dirPath = dir.absolutePath,
                    tilesPath = tilesFile.absolutePath,
                    placesDbPath = placesFile.takeIf { it.isFile }?.absolutePath,
                    routingGraphPath = routingFile.takeIf { it.isFile }?.absolutePath,
                    noticeText = noticeText,
                )
            } catch (_: Exception) {
                null
            }
        }

        // Standalone imported .pmtiles without manifest.json
        return try {
            PmTilesReader(tilesFile).use { r ->
                val h = r.header
                InstalledMapPack(
                    id = dir.name,
                    name = dir.name.replaceFirstChar { it.uppercase() },
                    country = "",
                    version = "local",
                    bbox = doubleArrayOf(h.minLon, h.minLat, h.maxLon, h.maxLat),
                    center = GeoPoint(h.centerLat, h.centerLon),
                    centerZoom = h.centerZoom,
                    attribution = "© OpenStreetMap contributors",
                    license = "ODbL-1.0",
                    sourceDate = "",
                    unpackedSizeBytes = dirTotalSize(dir),
                    dirPath = dir.absolutePath,
                    tilesPath = tilesFile.absolutePath,
                    placesDbPath = placesFile.takeIf { it.isFile }?.absolutePath,
                    routingGraphPath = routingFile.takeIf { it.isFile }?.absolutePath,
                    noticeText = DEFAULT_NOTICE,
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    fun removePack(packId: String): Boolean {
        val safeId = sanitizeId(packId)
        val dir = File(packsRoot, safeId)
        return if (dir.exists()) dir.deleteRecursively() else false
    }

    /** Explicitly fetch static pack index from https://apk.lan.stavros.fi/vibeos/maps/index.json. */
    fun fetchRemoteIndex(indexUrl: String = DEFAULT_INDEX_URL): List<RemoteMapPack> {
        val conn = openValidatedConnection(indexUrl, connectTimeoutMs = 15_000, readTimeoutMs = 30_000)
        try {
            val code = conn.responseCode
            require(code in 200..299) { "Server returned HTTP $code" }
            val contentLength = conn.contentLengthLong
            if (contentLength > MAX_INDEX_JSON_BYTES) {
                throw IOException("Remote index exceeds maximum size ($MAX_INDEX_JSON_BYTES bytes)")
            }
            val text = conn.inputStream.use {
                readTextBounded(it, MAX_INDEX_JSON_BYTES, "index.json")
            }
            return parseRemoteIndexJson(text)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Download a `.vmap` pack over HTTPS from [ALLOWED_REMOTE_HOST], verify its non-empty
     * 64-hex SHA-256 against [remote.sha256], extract into `filesDir/maps/<id>/`, and remove
     * the temporary archive.
     */
    fun downloadPack(
        remote: RemoteMapPack,
        onProgress: (downloadedBytes: Long, totalBytes: Long, stage: String) -> Unit,
    ): InstalledMapPack {
        validateRemoteUrl(remote.url)
        require(isValidSha256Hex(remote.sha256)) {
            "Missing or invalid SHA-256 checksum for ${remote.name}"
        }
        require(remote.sizeBytes <= MAX_PACK_DOWNLOAD_BYTES) {
            "Pack download exceeds maximum supported size"
        }
        require(remote.unpackedSizeBytes <= MAX_PACK_UNPACKED_BYTES) {
            "Pack unpacked size exceeds maximum supported size"
        }
        if (remote.sizeBytes > 0L) {
            checkFreeSpace(context.cacheDir, remote.sizeBytes + FREE_SPACE_MARGIN_BYTES, remote.name)
        }
        val neededUnpacked = when {
            remote.unpackedSizeBytes > 0L -> remote.unpackedSizeBytes
            remote.sizeBytes > 0L -> remote.sizeBytes * 2L
            else -> 0L
        }
        if (neededUnpacked > 0L) {
            checkFreeSpace(packsRoot, neededUnpacked + FREE_SPACE_MARGIN_BYTES, remote.name)
        }

        val tmpZip = File(context.cacheDir, "${sanitizeId(remote.id)}.vmap.part")
        try {
            val conn = openValidatedConnection(remote.url, connectTimeoutMs = 20_000, readTimeoutMs = 60_000)
            try {
                val code = conn.responseCode
                require(code in 200..299) { "Download failed (HTTP $code)" }
                val contentLength = conn.contentLengthLong
                if (contentLength > MAX_PACK_DOWNLOAD_BYTES) {
                    throw IOException("Pack download exceeds size cap ($MAX_PACK_DOWNLOAD_BYTES bytes)")
                }
                val total = if (remote.sizeBytes > 0) remote.sizeBytes else contentLength
                if (total > 0L) {
                    checkFreeSpace(context.cacheDir, total + FREE_SPACE_MARGIN_BYTES, remote.name)
                }
                val md = MessageDigest.getInstance("SHA-256")
                var received = 0L
                var lastReportedBytes = 0L
                var lastReportedMs = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(tmpZip).use { out ->
                        val buf = ByteArray(65_536)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            received += n
                            if (received > MAX_PACK_DOWNLOAD_BYTES) {
                                throw IOException("Pack download exceeds size cap ($MAX_PACK_DOWNLOAD_BYTES bytes)")
                            }
                            out.write(buf, 0, n)
                            md.update(buf, 0, n)
                            val now = System.currentTimeMillis()
                            if (received - lastReportedBytes >= PROGRESS_STEP_BYTES &&
                                now - lastReportedMs >= PROGRESS_MIN_INTERVAL_MS
                            ) {
                                lastReportedBytes = received
                                lastReportedMs = now
                                onProgress(received, total, "Downloading")
                            }
                        }
                    }
                }
                onProgress(received, total.coerceAtLeast(received), "Downloading")
                val gotSha = md.digest().joinToString("") { "%02x".format(it) }
                require(gotSha.equals(remote.sha256.trim(), ignoreCase = true)) {
                    "Checksum mismatch for ${remote.name}"
                }
            } finally {
                conn.disconnect()
            }

            onProgress(remote.sizeBytes, remote.sizeBytes, "Unpacking")
            return FileInputStream(tmpZip).use { installVmapZip(it, remote.id) }
        } finally {
            tmpZip.delete()
        }
    }

    /** Import a `.vmap` pack or raw `.pmtiles` file selected from Files. */
    fun importPackFromUri(uri: Uri, fallbackName: String = "imported"): InstalledMapPack {
        val resolver = context.contentResolver
        val rawName = uri.lastPathSegment?.substringAfterLast('/') ?: fallbackName
        val tmp = File(context.cacheDir, "import_map.tmp")
        try {
            val copiedBytes = resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { out ->
                    copyBounded(input, out, MAX_PACK_DOWNLOAD_BYTES, "Imported map file")
                }
            } ?: error("Cannot open selected file")

            val magic = ByteArray(7)
            val readMagic = FileInputStream(tmp).use { it.read(magic) }
            val magicAscii = if (readMagic == 7) String(magic, Charsets.US_ASCII) else ""
            return if (magicAscii == "PMTiles") {
                checkFreeSpace(packsRoot, copiedBytes + FREE_SPACE_MARGIN_BYTES, rawName)
                val id = sanitizeId(rawName.substringBeforeLast('.').ifEmpty { fallbackName })
                val targetDir = File(packsRoot, id).apply { mkdirs() }
                tmp.copyTo(File(targetDir, "tiles.pmtiles"), overwrite = true)
                loadInstalledPack(targetDir) ?: error("Could not read PMTiles header")
            } else {
                checkFreeSpace(packsRoot, copiedBytes + FREE_SPACE_MARGIN_BYTES, rawName)
                FileInputStream(tmp).use { installVmapZip(it, rawName.substringBeforeLast('.')) }
            }
        } finally {
            tmp.delete()
        }
    }

    /**
     * Extract and SHA-256-verify a `.vmap` ZIP stream into a staging directory then swap atomically.
     * Enforces per-entry and total uncompressed byte caps, restricts manifest `"files"` keys to
     * [ALLOWED_PACK_FILES], and requires valid 64-hex SHA-256 hashes for every inner pack file.
     */
    fun installVmapZip(stream: InputStream, fallbackId: String): InstalledMapPack {
        val stageDir = File(packsRoot, ".stage_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            var totalUnpacked = 0L
            val extractedFiles = LinkedHashSet<String>()
            ZipInputStream(BufferedInputStream(stream, 65_536)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (entry.isDirectory) continue
                    if (entry.name.contains("..") || entry.name.startsWith("/")) continue
                    val base = entry.name.substringAfterLast('/')
                    if (base !in ALLOWED_PACK_FILES) continue
                    val perEntryCap = if (base == "manifest.json" || base == "NOTICE.txt") {
                        MAX_METADATA_FILE_BYTES.toLong()
                    } else {
                        MAX_PACK_ENTRY_BYTES
                    }
                    val remainingTotal = (MAX_PACK_UNPACKED_BYTES - totalUnpacked).coerceAtLeast(0L)
                    val cap = minOf(perEntryCap, remainingTotal)
                    val outFile = File(stageDir, base)
                    val written = FileOutputStream(outFile).use { fos ->
                        copyBounded(zis, fos, cap, base)
                    }
                    totalUnpacked += written
                    extractedFiles.add(base)
                }
            }
            val manifestFile = File(stageDir, "manifest.json")
            require(manifestFile.isFile) { "Invalid map pack: missing manifest.json" }
            val manifest = JSONObject(
                readFileTextBounded(manifestFile, MAX_METADATA_FILE_BYTES, "manifest.json"),
            )
            val filesObj = manifest.optJSONObject("files")
                ?: throw IllegalArgumentException("Invalid map pack: missing files manifest")
            require(filesObj.length() > 0) { "Invalid map pack: empty files manifest" }
            require(filesObj.has("tiles.pmtiles")) {
                "Invalid map pack: manifest missing tiles.pmtiles"
            }

            val verifiedFiles = HashSet<String>()
            val keys = filesObj.keys()
            while (keys.hasNext()) {
                val fname = keys.next()
                require(fname in ALLOWED_PACK_FILES && fname != "manifest.json") {
                    "Invalid map pack: disallowed file $fname"
                }
                val expected = filesObj.getJSONObject(fname).optString("sha256", "").trim()
                require(isValidSha256Hex(expected)) {
                    "Invalid map pack: missing or invalid sha256 for $fname"
                }
                val target = File(stageDir, fname)
                require(target.isFile) { "Invalid map pack: missing $fname" }
                val actual = sha256File(target)
                require(actual.equals(expected, ignoreCase = true)) {
                    "Corrupt $fname inside map pack"
                }
                verifiedFiles.add(fname)
            }
            // Reject any extracted data file that was omitted from manifest checksum verification.
            for (extracted in extractedFiles) {
                if (extracted != "manifest.json" && extracted !in verifiedFiles) {
                    throw IllegalArgumentException("Invalid map pack: unverified file $extracted")
                }
            }

            val packId = sanitizeId(manifest.optString("id", fallbackId).ifEmpty { fallbackId })
            val finalDir = File(packsRoot, packId)
            if (finalDir.exists()) finalDir.deleteRecursively()
            check(stageDir.renameTo(finalDir)) { "Could not move unpacked map into place" }
            return loadInstalledPack(finalDir) ?: error("Failed to load unpacked map pack")
        } catch (e: Exception) {
            stageDir.deleteRecursively()
            throw e
        }
    }

    private fun openValidatedConnection(
        urlStr: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
    ): HttpURLConnection {
        var currentUrl = validateRemoteUrl(urlStr)
        for (hop in 0..MAX_REDIRECTS) {
            val conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "VibeOS-VibeMaps/1.0")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank() || hop == MAX_REDIRECTS) {
                    throw IOException("Too many or invalid redirects for $urlStr")
                }
                currentUrl = validateRemoteUrl(URL(currentUrl, location).toString())
                continue
            }
            return conn
        }
        throw IOException("Too many redirects for $urlStr")
    }

    private fun checkFreeSpace(dir: File, requiredBytes: Long, label: String) {
        if (requiredBytes <= 0L) return
        val available = availableBytes(dir)
        if (available in 1 until requiredBytes) {
            throw IOException(
                "Not enough free space for $label (${GeoMath.formatByteSize(requiredBytes)} needed).",
            )
        }
    }

    private fun availableBytes(dir: File): Long {
        val target = if (dir.exists()) dir else (dir.parentFile ?: dir)
        val statBytes = runCatching { StatFs(target.absolutePath).availableBytes }.getOrDefault(0L)
        return if (statBytes > 0L) statBytes else target.usableSpace
    }

    private fun dirTotalSize(dir: File): Long =
        dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L

    private fun sanitizeId(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9_-]"), "").ifEmpty { "region" }

    companion object {
        const val ALLOWED_REMOTE_HOST = "apk.lan.stavros.fi"
        const val DEFAULT_BASE_URL = "https://$ALLOWED_REMOTE_HOST/vibeos/maps"
        const val DEFAULT_INDEX_URL = "$DEFAULT_BASE_URL/index.json"
        const val DEFAULT_NOTICE =
            "Contains information from OpenStreetMap, which is made available here under the Open Database License (ODbL).\n" +
                "Map data © OpenStreetMap contributors (ODbL-1.0):\n" +
                "https://www.openstreetmap.org/copyright\n" +
                "https://opendatacommons.org/licenses/odbl/1-0/\n\n" +
                "Each offline .vmap pack is an unencrypted ZIP containing the ODbL-1.0 Derivative Databases " +
                "(places.sqlite, routing.vrg, tiles.pmtiles).\n" +
                "Builder source and VRG1 format: https://github.com/sfilargi/VibeOS (tools/maps/builder.cpp, Apache-2.0)."

        const val MAX_INDEX_JSON_BYTES = 1 * 1024 * 1024 // 1 MiB
        const val MAX_METADATA_FILE_BYTES = 1 * 1024 * 1024 // 1 MiB
        const val MAX_PACK_DOWNLOAD_BYTES = 4L * 1024L * 1024L * 1024L // 4 GiB
        const val MAX_PACK_ENTRY_BYTES = 4L * 1024L * 1024L * 1024L // 4 GiB
        const val MAX_PACK_UNPACKED_BYTES = 8L * 1024L * 1024L * 1024L // 8 GiB
        private const val FREE_SPACE_MARGIN_BYTES = 32L * 1024L * 1024L // 32 MiB safety margin
        private const val PROGRESS_STEP_BYTES = 256L * 1024L
        private const val PROGRESS_MIN_INTERVAL_MS = 100L
        private const val MAX_REDIRECTS = 3

        val ALLOWED_PACK_FILES = setOf(
            "manifest.json",
            "NOTICE.txt",
            "tiles.pmtiles",
            "places.sqlite",
            "routing.vrg",
        )

        /** Validates that [urlStr] uses HTTPS and targets [ALLOWED_REMOTE_HOST] with no userInfo. */
        fun validateRemoteUrl(urlStr: String): URL {
            val url = URL(urlStr)
            require(url.protocol.equals("https", ignoreCase = true)) {
                "Refusing non-HTTPS map URL: $urlStr"
            }
            require(url.userInfo == null) {
                "Refusing map URL with credentials"
            }
            require(url.host.equals(ALLOWED_REMOTE_HOST, ignoreCase = true)) {
                "Refusing untrusted map host: ${url.host}"
            }
            return url
        }

        fun isValidSha256Hex(sha: String): Boolean {
            val trimmed = sha.trim()
            return trimmed.length == 64 &&
                trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        }

        internal fun readTextBounded(input: InputStream, maxBytes: Int, label: String): String {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) {
                    throw IOException("$label exceeds maximum size ($maxBytes bytes)")
                }
                out.write(buf, 0, n)
            }
            return out.toString(StandardCharsets.UTF_8.name())
        }

        internal fun readFileTextBounded(file: File, maxBytes: Int, label: String): String {
            if (file.length() > maxBytes) {
                throw IOException("$label exceeds maximum size ($maxBytes bytes)")
            }
            return FileInputStream(file).use { readTextBounded(it, maxBytes, label) }
        }

        internal fun copyBounded(
            input: InputStream,
            output: OutputStream,
            maxBytes: Long,
            label: String,
        ): Long {
            val buf = ByteArray(65_536)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) {
                    throw IOException("$label exceeds maximum size ($maxBytes bytes)")
                }
                output.write(buf, 0, n)
            }
            return total
        }

        fun parseRemoteIndexJson(jsonText: String): List<RemoteMapPack> {
            val root = JSONObject(jsonText)
            val arr = root.optJSONArray("packs") ?: return emptyList()
            val out = ArrayList<RemoteMapPack>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val url = o.optString("url", "$DEFAULT_BASE_URL/${o.getString("file")}")
                validateRemoteUrl(url)
                val sha = o.optString("sha256", "").trim()
                require(isValidSha256Hex(sha)) {
                    "Pack ${o.optString("id")} has missing or invalid sha256"
                }
                out.add(
                    RemoteMapPack(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        country = o.optString("country", ""),
                        version = o.optString("version", ""),
                        file = o.getString("file"),
                        url = url,
                        sizeBytes = o.optLong("size", 0L),
                        unpackedSizeBytes = o.optLong("unpacked_size", 0L),
                        sha256 = sha,
                        attribution = o.optString("attribution", "© OpenStreetMap contributors"),
                        license = o.optString("license", "ODbL-1.0"),
                        sourceDate = o.optString("source_date", ""),
                    ),
                )
            }
            return out.sortedBy { it.name.lowercase() }
        }

        fun sha256File(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(65_536)
                while (true) {
                    val n = fis.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
