/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream

data class PmTilesHeader(
    val rootDirOffset: Long,
    val rootDirLength: Long,
    val metadataOffset: Long,
    val metadataLength: Long,
    val leafDirsOffset: Long,
    val leafDirsLength: Long,
    val tileDataOffset: Long,
    val tileDataLength: Long,
    val numAddressedTiles: Long,
    val internalCompression: Int,
    val tileCompression: Int,
    val tileType: Int,
    val minZoom: Int,
    val maxZoom: Int,
    val minLon: Double,
    val minLat: Double,
    val maxLon: Double,
    val maxLat: Double,
    val centerZoom: Int,
    val centerLon: Double,
    val centerLat: Double,
)

data class ResolvedVectorTile(
    val z: Int,
    val x: Int,
    val y: Int,
    val tile: MvtTile,
)

/**
 * Pure-JVM PMTiles v3 reader supporting gzip-compressed root & leaf directories,
 * Hilbert zxy lookup, sparse zoom overzooming, and thread-safe LRU tile caching.
 */
class PmTilesReader(private val file: File) : Closeable {

    private data class DirEntry(
        val tileId: Long,
        val offset: Long,
        val length: Int,
        val runLength: Int,
    )

    private val raf = RandomAccessFile(file, "r")
    private val fileSize: Long
    val header: PmTilesHeader
    val metadataJson: String
    val availableZooms: List<Int>

    private val rootEntries: List<DirEntry>

    private val leafCache = object : LinkedHashMap<Long, List<DirEntry>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, List<DirEntry>>?): Boolean =
            size > 24
    }

    private val tileCache = object : LinkedHashMap<Long, MvtTile?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, MvtTile?>?): Boolean =
            size > 96
    }

    init {
        try {
            fileSize = raf.length()
            require(fileSize >= HEADER_BYTES) { "Truncated PMTiles file ($fileSize bytes)" }
            val hdrBytes = ByteArray(HEADER_BYTES)
            raf.seek(0)
            raf.readFully(hdrBytes)
            val magic = String(hdrBytes, 0, 7, StandardCharsets.US_ASCII)
            val version = hdrBytes[7].toInt() and 0xFF
            require(magic == "PMTiles" && version == 3) {
                "Not a PMTiles v3 file: magic=$magic version=$version"
            }
            val bb = ByteBuffer.wrap(hdrBytes).order(ByteOrder.LITTLE_ENDIAN)
            header = PmTilesHeader(
                rootDirOffset = bb.getLong(8),
                rootDirLength = bb.getLong(16),
                metadataOffset = bb.getLong(24),
                metadataLength = bb.getLong(32),
                leafDirsOffset = bb.getLong(40),
                leafDirsLength = bb.getLong(48),
                tileDataOffset = bb.getLong(56),
                tileDataLength = bb.getLong(64),
                numAddressedTiles = bb.getLong(72),
                internalCompression = hdrBytes[97].toInt() and 0xFF,
                tileCompression = hdrBytes[98].toInt() and 0xFF,
                tileType = hdrBytes[99].toInt() and 0xFF,
                minZoom = hdrBytes[100].toInt() and 0xFF,
                maxZoom = hdrBytes[101].toInt() and 0xFF,
                minLon = bb.getInt(102) * 1e-7,
                minLat = bb.getInt(106) * 1e-7,
                maxLon = bb.getInt(110) * 1e-7,
                maxLat = bb.getInt(114) * 1e-7,
                centerZoom = hdrBytes[118].toInt() and 0xFF,
                centerLon = bb.getInt(119) * 1e-7,
                centerLat = bb.getInt(123) * 1e-7,
            )

            require(header.minZoom in 0..MAX_ZOOM && header.maxZoom in header.minZoom..MAX_ZOOM) {
                "Invalid PMTiles zoom range: ${header.minZoom}..${header.maxZoom}"
            }
            validateRange(header.rootDirOffset, header.rootDirLength, MAX_DIR_BYTES.toLong(), "rootDir")
            validateRange(header.metadataOffset, header.metadataLength, MAX_METADATA_BYTES.toLong(), "metadata")
            require(header.leafDirsOffset >= 0L && header.leafDirsLength >= 0L &&
                header.leafDirsOffset + header.leafDirsLength <= fileSize) {
                "Invalid PMTiles leafDirs bounds"
            }
            require(header.tileDataOffset >= 0L && header.tileDataLength >= 0L &&
                header.tileDataOffset + header.tileDataLength <= fileSize) {
                "Invalid PMTiles tileData bounds"
            }

            rootEntries = parseDirectory(
                readRawRange(header.rootDirOffset, header.rootDirLength.toInt(), MAX_DIR_BYTES),
            )
            metadataJson = if (header.metadataLength > 0L) {
                val raw = readRawRange(header.metadataOffset, header.metadataLength.toInt(), MAX_METADATA_BYTES)
                val plain = decompress(raw, header.internalCompression, MAX_METADATA_BYTES)
                String(plain, StandardCharsets.UTF_8)
            } else {
                "{}"
            }
            availableZooms = parseZoomsFromMetadata(metadataJson, header.minZoom, header.maxZoom)
        } catch (t: Throwable) {
            runCatching { raf.close() }
            throw t
        }
    }

    private fun validateRange(offset: Long, length: Long, maxBytes: Long, label: String) {
        require(offset >= 0L && length in 0L..maxBytes && offset + length <= fileSize) {
            "Invalid PMTiles $label bounds (offset=$offset len=$length size=$fileSize)"
        }
    }

    /** Pick the best stored zoom level for a requested zoom (prefers <= requestedZ for crisp overzoom). */
    fun bestStoredZoom(requestedZ: Int): Int {
        val lower = availableZooms.lastOrNull { it <= requestedZ }
        return lower ?: availableZooms.first()
    }

    /** Read & decode raw MVT tile at exact (z, x, y), or null if absent. */
    @Synchronized
    fun getTile(z: Int, x: Int, y: Int): MvtTile? {
        val maxCoord = (1 shl z) - 1
        if (z < 0 || x < 0 || y < 0 || x > maxCoord || y > maxCoord) return null
        val tileId = GeoMath.zxyToTileId(z, x, y)
        if (tileCache.containsKey(tileId)) return tileCache[tileId]

        val raw = getTileBytes(tileId)
        val decoded = if (raw != null) MvtDecoder.decode(raw) else null
        tileCache[tileId] = decoded
        return decoded
    }

    /** Fetch all non-empty tiles covering the given geographic viewport at the best stored zoom. */
    fun queryViewportTiles(viewport: MapViewport, aspectHeightOverWidth: Double): List<ResolvedVectorTile> {
        val idealZ = GeoMath.idealZoomForViewport(viewport)
        val z = bestStoredZoom(idealZ)
        val n = 1 shl z

        val worldMeters = GeoMath.mercatorSpanMetersAtLat(viewport.center.lat)
        val halfSpanX = (viewport.acrossMeters / worldMeters) * 0.5
        val halfSpanY = halfSpanX * aspectHeightOverWidth.coerceIn(0.3, 4.0)

        val cx = GeoMath.lonToMercatorX(viewport.center.lon)
        val cy = GeoMath.latToMercatorY(viewport.center.lat)

        val minX = ((cx - halfSpanX) * n).toInt().coerceIn(0, n - 1)
        val maxX = ((cx + halfSpanX) * n).toInt().coerceIn(0, n - 1)
        val minY = ((cy - halfSpanY) * n).toInt().coerceIn(0, n - 1)
        val maxY = ((cy + halfSpanY) * n).toInt().coerceIn(0, n - 1)

        // Cap tile count if zoomed far out over huge region
        val count = (maxX - minX + 1) * (maxY - minY + 1)
        if (count > 64) {
            val lowerZ = availableZooms.firstOrNull() ?: z
            if (lowerZ < z) {
                return queryTilesAtZoom(viewport, aspectHeightOverWidth, lowerZ)
            }
        }
        return queryTilesAtZoom(viewport, aspectHeightOverWidth, z)
    }

    private fun queryTilesAtZoom(
        viewport: MapViewport,
        aspectHeightOverWidth: Double,
        z: Int,
    ): List<ResolvedVectorTile> {
        val n = 1 shl z
        val worldMeters = GeoMath.mercatorSpanMetersAtLat(viewport.center.lat)
        val halfSpanX = (viewport.acrossMeters / worldMeters) * 0.5
        val halfSpanY = halfSpanX * aspectHeightOverWidth.coerceIn(0.3, 4.0)
        val cx = GeoMath.lonToMercatorX(viewport.center.lon)
        val cy = GeoMath.latToMercatorY(viewport.center.lat)

        val minX = ((cx - halfSpanX) * n).toInt().coerceIn(0, n - 1)
        val maxX = ((cx + halfSpanX) * n).toInt().coerceIn(0, n - 1)
        val minY = ((cy - halfSpanY) * n).toInt().coerceIn(0, n - 1)
        val maxY = ((cy + halfSpanY) * n).toInt().coerceIn(0, n - 1)

        val result = ArrayList<ResolvedVectorTile>()
        for (tx in minX..maxX) {
            for (ty in minY..maxY) {
                val tile = getTile(z, tx, ty)
                if (tile != null) {
                    result.add(ResolvedVectorTile(z, tx, ty, tile))
                }
            }
        }
        return result
    }

    @Synchronized
    fun getTileBytes(tileId: Long): ByteArray? {
        var entries = rootEntries
        var depth = 0
        while (depth < 4) {
            val entry = findEntry(entries, tileId) ?: return null
            if (entry.runLength == 0) {
                val leafKey = entry.offset
                entries = leafCache.getOrPut(leafKey) {
                    val leafBytes = readRawRange(
                        header.leafDirsOffset + entry.offset,
                        entry.length,
                        MAX_DIR_BYTES,
                    )
                    parseDirectory(leafBytes)
                }
                depth++
            } else {
                val raw = readRawRange(
                    header.tileDataOffset + entry.offset,
                    entry.length,
                    MAX_TILE_BYTES,
                )
                return decompress(raw, header.tileCompression, MAX_TILE_BYTES)
            }
        }
        return null
    }

    private fun findEntry(entries: List<DirEntry>, tileId: Long): DirEntry? {
        var lo = 0
        var hi = entries.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val e = entries[mid]
            if (tileId < e.tileId) {
                hi = mid - 1
            } else if (e.runLength == 0) {
                if (mid + 1 < entries.size && tileId >= entries[mid + 1].tileId) {
                    lo = mid + 1
                } else {
                    return e
                }
            } else if (tileId >= e.tileId + e.runLength) {
                lo = mid + 1
            } else {
                return e
            }
        }
        return null
    }

    private fun readRawRange(offset: Long, length: Int, maxLength: Int): ByteArray {
        require(offset >= 0L && length in 0..maxLength && offset + length <= fileSize) {
            "PMTiles read out of bounds (offset=$offset len=$length size=$fileSize)"
        }
        val buf = ByteArray(length)
        raf.seek(offset)
        raf.readFully(buf)
        return buf
    }

    private fun decompress(bytes: ByteArray, compression: Int, maxOutputBytes: Int): ByteArray = when (compression) {
        1 -> {
            if (bytes.size > maxOutputBytes) {
                throw IOException("PMTiles payload exceeds cap ($maxOutputBytes bytes)")
            }
            bytes
        }
        2 -> GZIPInputStream(ByteArrayInputStream(bytes)).use { gis ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = gis.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxOutputBytes) {
                    throw IOException("PMTiles decompressed payload exceeds cap ($maxOutputBytes bytes)")
                }
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
        else -> bytes
    }

    private fun parseDirectory(compressedBytes: ByteArray): List<DirEntry> {
        val raw = decompress(compressedBytes, header.internalCompression, MAX_DIR_BYTES)
        var pos = 0
        fun readVarint(): Long {
            var v = 0L
            var shift = 0
            while (pos < raw.size) {
                val b = raw[pos++].toInt() and 0xFF
                v = v or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return v
                shift += 7
                if (shift >= 64) throw IllegalArgumentException("Malformed PMTiles varint")
            }
            return v
        }

        val countLong = readVarint()
        require(countLong in 0L..MAX_DIR_ENTRIES.toLong()) {
            "Invalid PMTiles directory entry count: $countLong"
        }
        val count = countLong.toInt()
        val ids = LongArray(count)
        var lastId = 0L
        for (i in 0 until count) {
            lastId += readVarint()
            ids[i] = lastId
        }
        val runs = IntArray(count) { readVarint().toInt() }
        val lengths = IntArray(count) { readVarint().toInt() }
        val offsets = LongArray(count)
        for (i in 0 until count) {
            val v = readVarint()
            offsets[i] = if (v == 0L && i > 0) offsets[i - 1] + lengths[i - 1] else v - 1L
        }
        return List(count) { i -> DirEntry(ids[i], offsets[i], lengths[i], runs[i]) }
    }

    private fun parseZoomsFromMetadata(json: String, minZ: Int, maxZ: Int): List<Int> {
        val marker = "\"zooms\":["
        val start = json.indexOf(marker)
        if (start >= 0) {
            val end = json.indexOf(']', start + marker.length)
            if (end > start) {
                val parsed = json.substring(start + marker.length, end)
                    .split(',')
                    .mapNotNull { it.trim().toIntOrNull() }
                    .filter { it in 0..MAX_ZOOM }
                    .distinct()
                    .sorted()
                if (parsed.isNotEmpty()) return parsed
            }
        }
        return (minZ..maxZ).toList()
    }

    @Synchronized
    override fun close() {
        raf.close()
        leafCache.clear()
        tileCache.clear()
    }

    companion object {
        private const val HEADER_BYTES = 127
        private const val MAX_ZOOM = 24
        private const val MAX_DIR_BYTES = 16 * 1024 * 1024 // 16 MiB
        private const val MAX_METADATA_BYTES = 2 * 1024 * 1024 // 2 MiB
        private const val MAX_TILE_BYTES = 16 * 1024 * 1024 // 16 MiB
        private const val MAX_DIR_ENTRIES = 1_000_000
    }
}
