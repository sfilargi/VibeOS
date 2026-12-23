// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.otp

import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * One-time codes: HOTP (RFC 4226), TOTP (RFC 6238) and Steam Guard.
 *
 * References (README "Codes"):
 *  - Aegis app/src/main/java/com/beemdevelopment/aegis/crypto/otp/{HOTP,TOTP,OTP}.java: truncation, Steam alphabet.
 *  - Aegis otp/GoogleAuthInfo.java: otpauth:// parsing (label "issuer:account", issuer parameter, defaults).
 *  - Bitwarden sdk crates/bitwarden-vault/src/totp.rs: the formats a Bitwarden login's totp field holds
 *    (otpauth://, steam://<base32>, or a bare base32 secret), lenient parameters (digits clamped to 10, period at
 *    least 1, unknown algorithm = SHA-1) and lenient base32, so imported codes match what Bitwarden showed.
 *
 * The vault stores the user's string unchanged (Bitwarden keeps it the same way); [OtpParams.parse] reads it each
 * time a code is needed.
 */
enum class OtpType { TOTP, HOTP, STEAM }

enum class OtpAlgorithm(val mac: String) { SHA1("HmacSHA1"), SHA256("HmacSHA256"), SHA512("HmacSHA512") }

class OtpFormatException(message: String) : Exception(message)

data class OtpParams(
    val type: OtpType,
    val secret: ByteArray,
    val algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    val digits: Int = DEFAULT_DIGITS,
    val period: Int = DEFAULT_PERIOD,
    val counter: Long = 0,
    val issuer: String? = null,
    val account: String? = null,
) {
    override fun equals(other: Any?): Boolean = other is OtpParams && type == other.type &&
        secret.contentEquals(other.secret) && algorithm == other.algorithm && digits == other.digits &&
        period == other.period && counter == other.counter && issuer == other.issuer && account == other.account

    override fun hashCode(): Int = secret.contentHashCode() * 31 + type.hashCode()

    /** The code for [epochSeconds] (TOTP, Steam) or for [counter] (HOTP). */
    fun code(epochSeconds: Long): String = when (type) {
        OtpType.HOTP -> Otp.hotp(secret, algorithm, digits, counter)
        OtpType.TOTP -> Otp.hotp(secret, algorithm, digits, Math.floorDiv(epochSeconds, period.toLong()))
        OtpType.STEAM -> Otp.steam(secret, Math.floorDiv(epochSeconds, period.toLong()), digits)
    }

    /** Seconds left before the code changes; 0 for HOTP (the code changes only when the counter moves). */
    fun secondsLeft(epochSeconds: Long): Int =
        if (type == OtpType.HOTP) 0 else (period - Math.floorMod(epochSeconds, period.toLong())).toInt()

    /** otpauth:// form, as Aegis' GoogleAuthInfo.getUri writes it (always explicit parameters). */
    fun toUri(): String {
        val host = when (type) { OtpType.TOTP -> "totp"; OtpType.HOTP -> "hotp"; OtpType.STEAM -> "steam" }
        val label = when {
            !issuer.isNullOrEmpty() -> enc(issuer) + ":" + enc(account.orEmpty())
            else -> enc(account.orEmpty())
        }
        val q = buildList {
            add("secret=" + Base32.encode(secret))
            if (!issuer.isNullOrEmpty()) add("issuer=" + enc(issuer))
            add("algorithm=" + algorithm.name)
            add("digits=$digits")
            if (type == OtpType.HOTP) add("counter=$counter") else add("period=$period")
        }
        return "otpauth://$host/$label?" + q.joinToString("&")
    }

    companion object {
        const val DEFAULT_DIGITS = 6
        const val DEFAULT_PERIOD = 30
        const val STEAM_DIGITS = 5

        /** Reads a stored code string. Throws [OtpFormatException] for anything that is not a usable code. */
        fun parse(raw: String): OtpParams {
            val s = raw.trim()
            if (s.isEmpty()) throw OtpFormatException("empty")
            val lower = s.lowercase()
            return when {
                lower.startsWith("otpauth://") -> parseOtpauth(s)
                lower.startsWith("steam://") -> OtpParams(
                    OtpType.STEAM, secret(s.substring("steam://".length)), digits = STEAM_DIGITS,
                )
                else -> OtpParams(OtpType.TOTP, secret(s))
            }
        }

        private fun parseOtpauth(s: String): OtpParams {
            val rest = s.substring("otpauth://".length)
            val slash = rest.indexOf('/')
            val qm = rest.indexOf('?')
            if (qm < 0) throw OtpFormatException("no parameters")
            val host = (if (slash in 0 until qm) rest.substring(0, slash) else rest.substring(0, qm)).lowercase()
            val label = if (slash in 0 until qm) pct(rest.substring(slash + 1, qm)) else ""
            val params = HashMap<String, String>()
            for (pair in rest.substring(qm + 1).split('&')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                val k = pct(if (eq < 0) pair else pair.substring(0, eq)).lowercase()
                val v = if (eq < 0) "" else pct(pair.substring(eq + 1))
                params.putIfAbsent(k, v) // first occurrence wins
            }
            val type = when (host) {
                "totp" -> OtpType.TOTP
                "hotp" -> OtpType.HOTP
                "steam" -> OtpType.STEAM
                else -> throw OtpFormatException("unsupported type $host")
            }
            val secret = secret(params["secret"] ?: throw OtpFormatException("no secret"))
            var issuer: String? = null
            val account: String
            val colon = label.indexOf(':')
            if (colon >= 0) {
                issuer = label.substring(0, colon).trim()
                account = label.substring(colon + 1).trim()
            } else {
                account = label.trim()
            }
            params["issuer"]?.takeIf { it.isNotBlank() }?.let { issuer = it.trim() }
            // Unknown or malformed values fall back to the defaults, and digits/period are clamped, as Bitwarden's
            // parser does, so a code imported from Bitwarden reads the same here.
            val algorithm = when (params["algorithm"]?.uppercase()) {
                "SHA256" -> OtpAlgorithm.SHA256
                "SHA512" -> OtpAlgorithm.SHA512
                else -> OtpAlgorithm.SHA1
            }
            val digits = params["digits"]?.toIntOrNull()?.coerceIn(1, 10)
                ?: if (type == OtpType.STEAM) STEAM_DIGITS else DEFAULT_DIGITS
            val period = params["period"]?.toIntOrNull()?.coerceAtLeast(1) ?: DEFAULT_PERIOD
            val counter = if (type == OtpType.HOTP) {
                val c = params["counter"] ?: throw OtpFormatException("hotp without counter")
                c.toLongOrNull()?.takeIf { it >= 0 } ?: throw OtpFormatException("bad counter $c")
            } else {
                0L
            }
            return OtpParams(
                type, secret, algorithm, digits, period, counter,
                issuer?.takeIf { it.isNotEmpty() }, account.takeIf { it.isNotEmpty() },
            )
        }

        /** Base32 secret, decoded as Bitwarden decodes it ([Base32.decode]). */
        fun secret(text: String): ByteArray {
            val bytes = Base32.decode(text)
            if (bytes.isEmpty()) throw OtpFormatException("empty secret")
            return bytes
        }

        private fun pct(s: String): String {
            if ('%' !in s) return s
            val out = java.io.ByteArrayOutputStream()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '%' && i + 3 <= s.length) {
                    val hex = s.substring(i + 1, i + 3).toIntOrNull(16)
                    if (hex != null) { out.write(hex); i += 3; continue }
                }
                out.write(c.toString().toByteArray(Charsets.UTF_8))
                i++
            }
            return out.toString(Charsets.UTF_8.name())
        }

        private fun enc(s: String): String = buildString {
            for (b in s.toByteArray(Charsets.UTF_8)) {
                val c = b.toInt() and 0xff
                if (c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code || c == '-'.code ||
                    c == '.'.code || c == '_'.code || c == '~'.code || c == '@'.code
                ) {
                    append(c.toChar())
                } else {
                    append('%').append("%02X".format(c))
                }
            }
        }
    }
}

object Otp {
    private const val STEAM_ALPHABET = "23456789BCDFGHJKMNPQRTVWXY"
    private val POW10 = LongArray(11).also { var p = 1L; for (i in it.indices) { it[i] = p; p *= 10 } }

    /** RFC 4226 §5.3 dynamic truncation → 31-bit value. */
    fun truncate(secret: ByteArray, algorithm: OtpAlgorithm, counter: Long): Int {
        val mac = Mac.getInstance(algorithm.mac)
        mac.init(SecretKeySpec(secret, "RAW"))
        val hash = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array())
        val o = hash[hash.size - 1].toInt() and 0xf
        return ((hash[o].toInt() and 0x7f) shl 24) or ((hash[o + 1].toInt() and 0xff) shl 16) or
            ((hash[o + 2].toInt() and 0xff) shl 8) or (hash[o + 3].toInt() and 0xff)
    }

    fun hotp(secret: ByteArray, algorithm: OtpAlgorithm, digits: Int, counter: Long): String {
        val v = truncate(secret, algorithm, counter).toLong() % POW10[digits]
        return v.toString().padStart(digits, '0')
    }

    fun steam(secret: ByteArray, timeStep: Long, digits: Int = OtpParams.STEAM_DIGITS): String {
        var v = truncate(secret, OtpAlgorithm.SHA1, timeStep)
        val sb = StringBuilder()
        repeat(digits) {
            sb.append(STEAM_ALPHABET[v % STEAM_ALPHABET.length])
            v /= STEAM_ALPHABET.length
        }
        return sb.toString()
    }
}
