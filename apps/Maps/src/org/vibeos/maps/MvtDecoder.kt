/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import java.nio.charset.StandardCharsets

/** Integer coordinate inside a Mapbox Vector Tile (default extent 4096). */
data class MvtPoint(val x: Int, val y: Int)

enum class MvtGeomType(val code: Int) {
    Unknown(0),
    Point(1),
    LineString(2),
    Polygon(3);

    companion object {
        fun fromCode(code: Int): MvtGeomType = entries.firstOrNull { it.code == code } ?: Unknown
    }
}

data class MvtFeature(
    val id: Long,
    val type: MvtGeomType,
    val tags: Map<String, String>,
    val parts: List<List<MvtPoint>>,
)

data class MvtLayer(
    val name: String,
    val extent: Int,
    val features: List<MvtFeature>,
)

data class MvtTile(
    val layers: Map<String, MvtLayer>,
)

/**
 * Clean-room Mapbox Vector Tile (MVT) v2.1 protobuf decoder with zero external dependencies.
 */
object MvtDecoder {

    private class Reader(val data: ByteArray, var pos: Int, val end: Int) {
        fun hasRemaining(): Boolean = pos < end

        fun readVarint(): Long {
            var value = 0L
            var shift = 0
            while (pos < end) {
                val b = data[pos++].toInt() and 0xFF
                value = value or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return value
                shift += 7
                if (shift >= 64) break
            }
            return value
        }

        fun readFixed32(): Int {
            if (pos + 4 > end) {
                pos = end
                return 0
            }
            val v = (data[pos].toInt() and 0xFF) or
                ((data[pos + 1].toInt() and 0xFF) shl 8) or
                ((data[pos + 2].toInt() and 0xFF) shl 16) or
                ((data[pos + 3].toInt() and 0xFF) shl 24)
            pos += 4
            return v
        }

        fun readFixed64(): Long {
            val lo = readFixed32().toLong() and 0xFFFFFFFFL
            val hi = readFixed32().toLong() and 0xFFFFFFFFL
            return lo or (hi shl 32)
        }

        fun readString(): String {
            val len = readVarint().toInt().coerceAtLeast(0).coerceAtMost(end - pos)
            val s = String(data, pos, len, StandardCharsets.UTF_8)
            pos += len
            return s
        }

        fun subReader(): Reader {
            val len = readVarint().toInt().coerceAtLeast(0).coerceAtMost(end - pos)
            val sub = Reader(data, pos, pos + len)
            pos += len
            return sub
        }

        fun skip(wire: Int) {
            when (wire) {
                0 -> readVarint()
                1 -> pos = (pos + 8).coerceAtMost(end)
                2 -> {
                    val len = readVarint().toInt().coerceAtLeast(0)
                    pos = (pos + len).coerceAtMost(end)
                }
                5 -> pos = (pos + 4).coerceAtMost(end)
                else -> pos = end
            }
        }
    }

    private fun decodeZigZag32(v: Int): Int = (v ushr 1) xor -(v and 1)
    private fun decodeZigZag64(v: Long): Long = (v ushr 1) xor -(v and 1L)

    fun decode(bytes: ByteArray): MvtTile {
        val r = Reader(bytes, 0, bytes.size)
        val layers = LinkedHashMap<String, MvtLayer>()
        while (r.hasRemaining()) {
            val tag = r.readVarint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7L).toInt()
            if (field == 3 && wire == 2) {
                val layer = decodeLayer(r.subReader())
                if (layer.name.isNotEmpty()) {
                    layers[layer.name] = layer
                }
            } else {
                r.skip(wire)
            }
        }
        return MvtTile(layers)
    }

    private data class RawFeature(
        val id: Long,
        val type: MvtGeomType,
        val tagIndices: IntArray,
        val geometryCommands: IntArray,
    )

    private fun decodeLayer(r: Reader): MvtLayer {
        var name = ""
        var extent = 4096
        val keys = ArrayList<String>()
        val values = ArrayList<String>()
        val rawFeatures = ArrayList<RawFeature>()

        while (r.hasRemaining()) {
            val tag = r.readVarint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7L).toInt()
            when {
                field == 1 && wire == 2 -> name = r.readString()
                field == 2 && wire == 2 -> rawFeatures.add(decodeRawFeature(r.subReader()))
                field == 3 && wire == 2 -> keys.add(r.readString())
                field == 4 && wire == 2 -> values.add(decodeValue(r.subReader()))
                field == 5 && wire == 0 -> extent = r.readVarint().toInt().coerceAtLeast(1)
                else -> r.skip(wire)
            }
        }

        val features = ArrayList<MvtFeature>(rawFeatures.size)
        for (rf in rawFeatures) {
            val tagMap = LinkedHashMap<String, String>(rf.tagIndices.size / 2)
            var i = 0
            while (i + 1 < rf.tagIndices.size) {
                val ki = rf.tagIndices[i]
                val vi = rf.tagIndices[i + 1]
                if (ki in keys.indices && vi in values.indices) {
                    tagMap[keys[ki]] = values[vi]
                }
                i += 2
            }
            val parts = decodeGeometry(rf.type, rf.geometryCommands)
            if (parts.isNotEmpty()) {
                features.add(MvtFeature(rf.id, rf.type, tagMap, parts))
            }
        }
        return MvtLayer(name, extent, features)
    }

    private fun decodeValue(r: Reader): String {
        var result = ""
        while (r.hasRemaining()) {
            val tag = r.readVarint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7L).toInt()
            when {
                field == 1 && wire == 2 -> result = r.readString()
                field == 2 && wire == 5 -> result = java.lang.Float.intBitsToFloat(r.readFixed32()).toString()
                field == 3 && wire == 1 -> result = java.lang.Double.longBitsToDouble(r.readFixed64()).toString()
                field == 4 && wire == 0 -> result = r.readVarint().toString()
                field == 5 && wire == 0 -> result = r.readVarint().toString()
                field == 6 && wire == 0 -> result = decodeZigZag64(r.readVarint()).toString()
                field == 7 && wire == 0 -> result = (r.readVarint() != 0L).toString()
                else -> r.skip(wire)
            }
        }
        return result
    }

    private fun decodeRawFeature(r: Reader): RawFeature {
        var id = 0L
        var type = MvtGeomType.Unknown
        val tagsList = ArrayList<Int>()
        val geomList = ArrayList<Int>()

        while (r.hasRemaining()) {
            val tag = r.readVarint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7L).toInt()
            when {
                field == 1 && wire == 0 -> id = r.readVarint()
                field == 2 && wire == 2 -> {
                    val sub = r.subReader()
                    while (sub.hasRemaining()) tagsList.add(sub.readVarint().toInt())
                }
                field == 2 && wire == 0 -> tagsList.add(r.readVarint().toInt())
                field == 3 && wire == 0 -> type = MvtGeomType.fromCode(r.readVarint().toInt())
                field == 4 && wire == 2 -> {
                    val sub = r.subReader()
                    while (sub.hasRemaining()) geomList.add(sub.readVarint().toInt())
                }
                field == 4 && wire == 0 -> geomList.add(r.readVarint().toInt())
                else -> r.skip(wire)
            }
        }
        return RawFeature(id, type, tagsList.toIntArray(), geomList.toIntArray())
    }

    private fun decodeGeometry(type: MvtGeomType, cmds: IntArray): List<List<MvtPoint>> {
        val parts = ArrayList<List<MvtPoint>>()
        var current = ArrayList<MvtPoint>()
        var cx = 0
        var cy = 0
        var i = 0

        while (i < cmds.size) {
            val cmdInt = cmds[i++]
            val cmdId = cmdInt and 0x7
            val count = cmdInt ushr 3
            when (cmdId) {
                1 -> { // MoveTo
                    if (type == MvtGeomType.Point) {
                        for (k in 0 until count) {
                            if (i + 1 >= cmds.size) break
                            cx += decodeZigZag32(cmds[i++])
                            cy += decodeZigZag32(cmds[i++])
                            parts.add(listOf(MvtPoint(cx, cy)))
                        }
                    } else {
                        if (current.isNotEmpty()) {
                            parts.add(current)
                            current = ArrayList()
                        }
                        for (k in 0 until count) {
                            if (i + 1 >= cmds.size) break
                            cx += decodeZigZag32(cmds[i++])
                            cy += decodeZigZag32(cmds[i++])
                            current.add(MvtPoint(cx, cy))
                        }
                    }
                }
                2 -> { // LineTo
                    for (k in 0 until count) {
                        if (i + 1 >= cmds.size) break
                        cx += decodeZigZag32(cmds[i++])
                        cy += decodeZigZag32(cmds[i++])
                        current.add(MvtPoint(cx, cy))
                    }
                }
                7 -> { // ClosePath
                    if (current.isNotEmpty()) {
                        parts.add(current)
                        current = ArrayList()
                    }
                }
                else -> break
            }
        }
        if (current.isNotEmpty()) {
            parts.add(current)
        }
        return parts
    }
}
