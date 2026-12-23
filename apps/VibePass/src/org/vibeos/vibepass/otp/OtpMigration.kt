// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.otp

import java.util.Base64

/**
 * Google Authenticator "Transfer accounts" QR codes: otpauth-migration://offline?data=<base64 MigrationPayload>.
 * Field numbers and enum values follow Aegis app/src/main/proto/google_auth.proto; the mapping (unspecified = SHA1,
 * six digits, TOTP; MD5 rejected; "issuer:name" split when issuer is empty) follows Aegis GoogleAuthInfo.parseExportUri.
 * The payload is a small fixed protobuf, read here with a minimal wire-format reader instead of a protobuf runtime.
 */
object OtpMigration {

    data class Batch(val entries: List<OtpParams>, val batchIndex: Int, val batchSize: Int, val batchId: Int)

    fun isMigrationUri(s: String) = s.trim().lowercase().startsWith("otpauth-migration://")

    fun parse(uri: String): Batch {
        val s = uri.trim()
        if (!s.lowercase().startsWith("otpauth-migration://offline?")) throw OtpFormatException("not a transfer code")
        val data = s.substringAfter('?').split('&').firstOrNull { it.startsWith("data=") }?.substring(5)
            ?: throw OtpFormatException("no data")
        val bytes = try {
            Base64.getDecoder().decode(java.net.URLDecoder.decode(data, Charsets.UTF_8.name()).replace(' ', '+'))
        } catch (e: IllegalArgumentException) {
            throw OtpFormatException("data is not base64")
        }
        val r = Reader(bytes)
        val entries = ArrayList<OtpParams>()
        var batchSize = 1
        var batchIndex = 0
        var batchId = 0
        while (r.more()) {
            val (field, wire) = r.tag()
            when {
                field == 1 && wire == 2 -> entries += parameters(Reader(r.bytes()))
                field == 3 && wire == 0 -> batchSize = r.varint().toInt()
                field == 4 && wire == 0 -> batchIndex = r.varint().toInt()
                field == 5 && wire == 0 -> batchId = r.varint().toInt()
                else -> r.skip(wire)
            }
        }
        return Batch(entries, batchIndex, batchSize, batchId)
    }

    private fun parameters(r: Reader): OtpParams {
        var secret = ByteArray(0)
        var name = ""
        var issuer = ""
        var algorithm = 0
        var digits = 0
        var type = 0
        var counter = 0L
        while (r.more()) {
            val (field, wire) = r.tag()
            when {
                field == 1 && wire == 2 -> secret = r.bytes()
                field == 2 && wire == 2 -> name = r.bytes().toString(Charsets.UTF_8)
                field == 3 && wire == 2 -> issuer = r.bytes().toString(Charsets.UTF_8)
                field == 4 && wire == 0 -> algorithm = r.varint().toInt()
                field == 5 && wire == 0 -> digits = r.varint().toInt()
                field == 6 && wire == 0 -> type = r.varint().toInt()
                field == 7 && wire == 0 -> counter = r.varint()
                else -> r.skip(wire)
            }
        }
        if (secret.isEmpty()) throw OtpFormatException("empty secret")
        val alg = when (algorithm) {
            0, 1 -> OtpAlgorithm.SHA1
            2 -> OtpAlgorithm.SHA256
            3 -> OtpAlgorithm.SHA512
            else -> throw OtpFormatException("unsupported algorithm $algorithm")
        }
        val d = when (digits) {
            0, 1 -> 6
            2 -> 8
            else -> throw OtpFormatException("unsupported digits $digits")
        }
        val t = when (type) {
            0, 2 -> OtpType.TOTP
            1 -> OtpType.HOTP
            else -> throw OtpFormatException("unsupported type $type")
        }
        val colon = name.indexOf(':')
        if (issuer.isEmpty() && colon >= 0) {
            issuer = name.substring(0, colon)
            name = name.substring(colon + 1)
        }
        return OtpParams(
            t, secret, alg, d, OtpParams.DEFAULT_PERIOD, if (t == OtpType.HOTP) counter else 0,
            issuer.trim().ifEmpty { null }, name.trim().ifEmpty { null },
        )
    }

    private class Reader(private val b: ByteArray) {
        private var p = 0
        fun more() = p < b.size
        fun varint(): Long {
            var shift = 0
            var v = 0L
            while (true) {
                if (p >= b.size || shift > 63) throw OtpFormatException("truncated varint")
                val x = b[p++].toInt() and 0xff
                v = v or ((x and 0x7f).toLong() shl shift)
                if (x and 0x80 == 0) return v
                shift += 7
            }
        }
        fun tag(): Pair<Int, Int> { val t = varint(); return (t ushr 3).toInt() to (t and 7).toInt() }
        fun bytes(): ByteArray {
            val n = varint()
            if (n < 0 || n > b.size - p) throw OtpFormatException("truncated field")
            return b.copyOfRange(p, p + n.toInt()).also { p += n.toInt() }
        }
        fun skip(wire: Int) {
            when (wire) {
                0 -> varint()
                1 -> advance(8)
                2 -> bytes()
                5 -> advance(4)
                else -> throw OtpFormatException("unsupported wire type $wire")
            }
        }
        private fun advance(n: Int) { if (n > b.size - p) throw OtpFormatException("truncated field"); p += n }
    }
}
