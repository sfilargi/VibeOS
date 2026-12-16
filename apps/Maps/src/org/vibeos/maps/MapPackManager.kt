/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Manages offline regional OpenStreetMap `.vmap` packs stored under `filesDir/maps/<id>/`.
 *
 * Network access is strictly opt-in: [fetchRemoteIndex] and [downloadPack] are invoked
 * ONLY when the user explicitly requests them on the Offline maps screen.
 * Packs can also be imported completely offline from Files via [importPackFromUri].
 */
class MapPackManager(private val context: Context) {

    val packsRoot: File = File(context.filesDir, "maps").apply { mkdirs() }

    fun listInstalledPacks(): List<InstalledMapPack> {
        val dirs = packsRoot.listFiles()?.filter { it.isDirectory } ?: return emptyList()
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
                val obj = JSONObject(manifestFile.readText())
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
                    noticeText = if (noticeFile.isFile) noticeFile.readText() else DEFAULT_NOTICE,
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

    /** Explicitly fetch static pack index from https://apk.stav.cc/vibeos/maps/index.json. */
    fun fetchRemoteIndex(indexUrl: String = DEFAULT_INDEX_URL): List<RemoteMapPack> {
        val conn = (URL(indexUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "VibeOS-RamsMaps/1.0")
        }
        try {
            val code = conn.responseCode
            require(code in 200..299) { "Server returned HTTP $code" }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            return parseRemoteIndexJson(text)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Download a `.vmap` pack over HTTPS, verify its SHA-256 against [remote.sha256],
     * extract into `filesDir/maps/<id>/`, and remove the temporary archive.
     */
    fun downloadPack(
        remote: RemoteMapPack,
        onProgress: (downloadedBytes: Long, totalBytes: Long, stage: String) -> Unit,
    ): InstalledMapPack {
        val tmpZip = File(context.cacheDir, "${sanitizeId(remote.id)}.vmap.part")
        try {
            val conn = (URL(remote.url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "VibeOS-RamsMaps/1.0")
            }
            try {
                val code = conn.responseCode
                require(code in 200..299) { "Download failed (HTTP $code)" }
                val total = if (remote.sizeBytes > 0) remote.sizeBytes else conn.contentLengthLong
                val md = MessageDigest.getInstance("SHA-256")
                var received = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(tmpZip).use { out ->
                        val buf = ByteArray(65_536)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            md.update(buf, 0, n)
                            received += n
                            onProgress(received, total, "Downloading")
                        }
                    }
                }
                val gotSha = md.digest().joinToString("") { "%02x".format(it) }
                require(remote.sha256.isEmpty() || gotSha.equals(remote.sha256, ignoreCase = true)) {
                    "Checksum mismatch for ${remote.name}"
                }
            } finally {
                conn.disconnect()
            }

            onProgress(remote.sizeBytes, remote.sizeBytes, "Unpacking")
            return installVmapZip(FileInputStream(tmpZip), remote.id)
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
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { out -> input.copyTo(out, 65_536) }
            } ?: error("Cannot open selected file")

            val magic = ByteArray(7)
            FileInputStream(tmp).use { it.read(magic) }
            val magicAscii = String(magic, Charsets.US_ASCII)
            return if (magicAscii == "PMTiles") {
                val id = sanitizeId(rawName.substringBeforeLast('.').ifEmpty { fallbackName })
                val targetDir = File(packsRoot, id).apply { mkdirs() }
                tmp.copyTo(File(targetDir, "tiles.pmtiles"), overwrite = true)
                loadInstalledPack(targetDir) ?: error("Could not read PMTiles header")
            } else {
                FileInputStream(tmp).use { installVmapZip(it, rawName.substringBeforeLast('.')) }
            }
        } finally {
            tmp.delete()
        }
    }

    /** Extract and SHA-256-verify a `.vmap` ZIP stream into a staging directory then swap atomically. */
    fun installVmapZip(stream: InputStream, fallbackId: String): InstalledMapPack {
        val stageDir = File(packsRoot, ".stage_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val allowedNames = setOf("manifest.json", "NOTICE.txt", "tiles.pmtiles", "places.sqlite", "routing.vrg")
            ZipInputStream(BufferedInputStream(stream, 65_536)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val base = entry.name.substringAfterLast('/')
                    if (base !in allowedNames || entry.name.contains("..")) continue
                    val outFile = File(stageDir, base)
                    FileOutputStream(outFile).use { fos -> zis.copyTo(fos, 65_536) }
                }
            }
            val manifestFile = File(stageDir, "manifest.json")
            require(manifestFile.isFile) { "Invalid map pack: missing manifest.json" }
            val manifest = JSONObject(manifestFile.readText())
            val filesObj = manifest.optJSONObject("files")
            if (filesObj != null) {
                val keys = filesObj.keys()
                while (keys.hasNext()) {
                    val fname = keys.next()
                    val expected = filesObj.getJSONObject(fname).optString("sha256", "")
                    val target = File(stageDir, fname)
                    require(target.isFile) { "Invalid map pack: missing $fname" }
                    if (expected.isNotEmpty()) {
                        val actual = sha256File(target)
                        require(actual.equals(expected, ignoreCase = true)) {
                            "Corrupt $fname inside map pack"
                        }
                    }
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

    private fun dirTotalSize(dir: File): Long =
        dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L

    private fun sanitizeId(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9_-]"), "").ifEmpty { "region" }

    companion object {
        const val DEFAULT_BASE_URL = "https://apk.stav.cc/vibeos/maps"
        const val DEFAULT_INDEX_URL = "$DEFAULT_BASE_URL/index.json"
        const val DEFAULT_NOTICE =
            "Map data © OpenStreetMap contributors (ODbL-1.0, https://www.openstreetmap.org/copyright)."

        fun parseRemoteIndexJson(jsonText: String): List<RemoteMapPack> {
            val root = JSONObject(jsonText)
            val arr = root.optJSONArray("packs") ?: return emptyList()
            val out = ArrayList<RemoteMapPack>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    RemoteMapPack(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        country = o.optString("country", ""),
                        version = o.optString("version", ""),
                        file = o.getString("file"),
                        url = o.optString("url", "$DEFAULT_BASE_URL/${o.getString("file")}"),
                        sizeBytes = o.optLong("size", 0L),
                        unpackedSizeBytes = o.optLong("unpacked_size", 0L),
                        sha256 = o.optString("sha256", ""),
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
