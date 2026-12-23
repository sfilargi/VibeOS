// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.util

import java.security.MessageDigest
import java.util.Base64

/** base64url without padding (WebAuthn L3 JSON serialization; Chromium rejects padding, value_conversions.cc L45–48). */
object B64 {
    fun enc(data: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(data)

    /** Accepts base64url with or without padding (request JSON from callers is not always strict). */
    fun dec(s: String): ByteArray = Base64.getUrlDecoder().decode(s.trimEnd('='))
}

fun sha256(vararg parts: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").apply { parts.forEach { update(it) } }.digest()

fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

fun hex(s: String): ByteArray {
    val c = s.filterNot { it.isWhitespace() }
    require(c.length % 2 == 0)
    return ByteArray(c.length / 2) { c.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
}

fun u16(hi: Byte, lo: Byte): Int = ((hi.toInt() and 0xFF) shl 8) or (lo.toInt() and 0xFF)
