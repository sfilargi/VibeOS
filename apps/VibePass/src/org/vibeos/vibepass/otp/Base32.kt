// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.otp

import com.google.common.io.BaseEncoding
import java.util.Locale

/**
 * Base32 for code secrets.
 *
 * Decoding follows Bitwarden's decode_b32 (sdk crates/bitwarden-vault/src/totp.rs) so a secret imported from
 * Bitwarden gives the codes Bitwarden gives: case-insensitive, characters outside the RFC 4648 alphabet ignored
 * (spaces, dashes, padding, typos), whole bytes only. Encoding is RFC 4648 without padding, through Guava as in
 * Aegis encoding/Base32.java.
 */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun decode(s: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in s.uppercase(Locale.ROOT)) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) continue
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xff)
            }
        }
        return out.toByteArray()
    }

    /** True when [s] has only alphabet characters, spaces, dashes and trailing padding (strict input check for UI). */
    fun isStrict(s: String): Boolean {
        val t = s.replace(" ", "").replace("-", "").trimEnd('=').uppercase(Locale.ROOT)
        return t.isNotEmpty() && t.all { it in ALPHABET }
    }

    fun encode(b: ByteArray): String = BaseEncoding.base32().omitPadding().encode(b)
}
