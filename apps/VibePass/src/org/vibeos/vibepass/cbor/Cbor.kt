// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.cbor

import java.io.ByteArrayOutputStream

/**
 * Minimal CBOR (RFC 8949) codec for CTAP2.
 *
 * Encoding follows the CTAP2 canonical form (CTAP 2.3 §8 "CTAP2 canonical CBOR encoding form"):
 * shortest integer / length encoding, definite lengths only, map keys sorted by major type, then encoded length,
 * then bytewise. Tags and floats are not produced.
 *
 * Value model: [Long] (major 0/1), [ByteArray] (2), [String] (3), [List] (4), [Map] (5), [Boolean] / null (7).
 * [Int] is accepted for encoding and widened to [Long].
 */
object Cbor {

    class CborException(message: String) : Exception(message)

    /** Nesting limit for decoding untrusted input (CTAP allows 4; extensions / attStmt may be deeper). */
    private const val MAX_DEPTH = 16

    fun encode(value: Any?): ByteArray = ByteArrayOutputStream().also { write(it, value) }.toByteArray()

    /** Decodes exactly one item that must span the whole input. */
    fun decode(data: ByteArray): Any? {
        val r = Reader(data, 0)
        val v = r.read(0)
        if (r.pos != data.size) throw CborException("trailing bytes: ${data.size - r.pos}")
        return v
    }

    /** Decodes one item starting at [offset]; returns the value and the offset after it. */
    fun decodePrefix(data: ByteArray, offset: Int): Pair<Any?, Int> {
        val r = Reader(data, offset)
        val v = r.read(0)
        return v to r.pos
    }

    private fun writeHead(out: ByteArrayOutputStream, major: Int, value: Long) {
        val mt = major shl 5
        when {
            value < 0 -> throw CborException("negative length")
            value < 24 -> out.write(mt or value.toInt())
            value <= 0xFF -> { out.write(mt or 24); out.write(value.toInt()) }
            value <= 0xFFFF -> { out.write(mt or 25); repeat(2) { out.write((value shr (8 * (1 - it))).toInt() and 0xFF) } }
            value <= 0xFFFFFFFFL -> { out.write(mt or 26); repeat(4) { out.write((value shr (8 * (3 - it))).toInt() and 0xFF) } }
            else -> { out.write(mt or 27); repeat(8) { out.write((value shr (8 * (7 - it))).toInt() and 0xFF) } }
        }
    }

    private fun write(out: ByteArrayOutputStream, value: Any?) {
        when (value) {
            null -> out.write(0xF6)
            is Boolean -> out.write(if (value) 0xF5 else 0xF4)
            is Int -> write(out, value.toLong())
            is Long -> if (value >= 0) writeHead(out, 0, value) else writeHead(out, 1, -1 - value)
            is ByteArray -> { writeHead(out, 2, value.size.toLong()); out.write(value) }
            is String -> { val b = value.toByteArray(Charsets.UTF_8); writeHead(out, 3, b.size.toLong()); out.write(b) }
            is List<*> -> { writeHead(out, 4, value.size.toLong()); value.forEach { write(out, it) } }
            is Map<*, *> -> {
                val entries = value.entries.map { encode(it.key) to it.value }
                    .sortedWith { a, b -> compareCanonical(a.first, b.first) }
                for (i in 1 until entries.size) {
                    if (entries[i - 1].first.contentEquals(entries[i].first)) throw CborException("duplicate map key")
                }
                writeHead(out, 5, entries.size.toLong())
                entries.forEach { (k, v) -> out.write(k); write(out, v) }
            }
            else -> throw CborException("unsupported type ${value::class.java.name}")
        }
    }

    /**
     * CTAP2 canonical key order: lower major type first, then shorter encoded key, then bytewise lexical order
     * (CTAP 2.3 §8). With keys of one major type this equals "shorter first, then bytewise" on the encoding.
     */
    internal fun compareCanonical(a: ByteArray, b: ByteArray): Int {
        val ma = (a[0].toInt() and 0xFF) shr 5
        val mb = (b[0].toInt() and 0xFF) shr 5
        if (ma != mb) return ma - mb
        if (a.size != b.size) return a.size - b.size
        for (i in a.indices) {
            val d = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (d != 0) return d
        }
        return 0
    }

    private class Reader(val data: ByteArray, var pos: Int) {
        private fun byte(): Int {
            if (pos >= data.size) throw CborException("truncated")
            return data[pos++].toInt() and 0xFF
        }

        private fun arg(info: Int): Long = when {
            info < 24 -> info.toLong()
            info == 24 -> byte().toLong()
            info == 25 -> (byte().toLong() shl 8) or byte().toLong()
            info == 26 -> (0 until 4).fold(0L) { acc, _ -> (acc shl 8) or byte().toLong() }
            info == 27 -> {
                val v = (0 until 8).fold(0L) { acc, _ -> (acc shl 8) or byte().toLong() }
                if (v < 0) throw CborException("integer out of range")
                v
            }
            else -> throw CborException("indefinite or reserved length ($info)")
        }

        private fun length(info: Int): Int {
            val n = arg(info)
            if (n > data.size - pos) throw CborException("length $n exceeds input")
            return n.toInt()
        }

        fun read(depth: Int): Any? {
            if (depth > MAX_DEPTH) throw CborException("nesting too deep")
            val ib = byte()
            val major = ib shr 5
            val info = ib and 0x1F
            return when (major) {
                0 -> arg(info)
                1 -> -1 - arg(info)
                2 -> { val n = length(info); data.copyOfRange(pos, pos + n).also { pos += n } }
                3 -> { val n = length(info); String(data, pos, n, Charsets.UTF_8).also { pos += n } }
                4 -> { val n = length(info); List(n) { read(depth + 1) } }
                5 -> {
                    val n = length(info)
                    val m = LinkedHashMap<Any?, Any?>(n)
                    repeat(n) {
                        val k = read(depth + 1)
                        if (k is ByteArray || k is List<*> || k is Map<*, *>) throw CborException("unsupported map key type")
                        if (m.containsKey(k)) throw CborException("duplicate map key")
                        m[k] = read(depth + 1)
                    }
                    m
                }
                6 -> { arg(info); read(depth + 1) } // tag: ignored, value returned
                7 -> when (info) {
                    20 -> false
                    21 -> true
                    22, 23 -> null
                    25 -> { pos += 2; if (pos > data.size) throw CborException("truncated"); Double.NaN }
                    26 -> { pos += 4; if (pos > data.size) throw CborException("truncated"); Double.NaN }
                    27 -> { pos += 8; if (pos > data.size) throw CborException("truncated"); Double.NaN }
                    else -> throw CborException("unsupported simple value $info")
                }
                else -> throw CborException("bad major type")
            }
        }
    }
}

/** Typed accessors for decoded CBOR maps. */
@Suppress("UNCHECKED_CAST")
fun Map<*, *>.int(key: Any): Long? = this[norm(key)] as? Long
fun Map<*, *>.bytes(key: Any): ByteArray? = this[norm(key)] as? ByteArray
fun Map<*, *>.str(key: Any): String? = this[norm(key)] as? String
fun Map<*, *>.bool(key: Any): Boolean? = this[norm(key)] as? Boolean
fun Map<*, *>.map(key: Any): Map<*, *>? = this[norm(key)] as? Map<*, *>
fun Map<*, *>.list(key: Any): List<*>? = this[norm(key)] as? List<*>

private fun norm(key: Any): Any = if (key is Int) key.toLong() else key
