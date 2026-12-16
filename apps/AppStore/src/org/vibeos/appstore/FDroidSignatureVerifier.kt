/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest
import java.security.cert.Certificate
import java.security.cert.X509Certificate
import java.util.jar.JarEntry
import java.util.jar.JarFile

/**
 * Cryptographic verification for F-Droid signed JAR indexes (`entry.jar` / `index-v2.json`)
 * and downloaded APK files.
 *
 * Security invariants:
 *  - Every byte of the target JAR entry is streamed through `JarFile(..., verify = true)` before
 *    inspecting `JarEntry.certificates` / `JarEntry.codeSigners`, guaranteeing Java's JAR verifier
 *    validates the digest against `MANIFEST.MF` and the PKCS#7 signature block in `META-INF/`.
 *  - Certificate SHA-256 fingerprints are compared in constant time against the pinned F-Droid
 *    repository signing key (never trusting TLS alone).
 *  - Anti-rollback rejects indexes whose timestamp is older than the previously verified index.
 */
object FDroidSignatureVerifier {

    private const val MAX_ENTRY_BYTES = 16 * 1024 * 1024 // 16 MiB cap for entry.json
    private const val MILLIS_PER_DAY = 86_400_000L

    class VerificationException(message: String, cause: Throwable? = null) :
        SecurityException(message, cause)

    /**
     * Verifies [jarFile] signature against [expectedCertSha256Hex] and returns the raw bytes of
     * [entryName] (e.g. `entry.json`). Throws [VerificationException] on any signature, digest,
     * certificate mismatch, or missing-entry error.
     */
    fun verifyJarEntry(
        jarFile: File,
        entryName: String = FDroidRepoConfig.ENTRY_JSON_NAME,
        expectedCertSha256Hex: String = FDroidRepoConfig.OFFICIAL_FDROID_CERT_SHA256,
    ): ByteArray {
        val expectedNorm = normalizeHex(expectedCertSha256Hex)
        if (expectedNorm.length != 64) {
            throw VerificationException("Invalid expected certificate SHA-256 length")
        }
        try {
            JarFile(jarFile, /* verify = */ true).use { jar ->
                val entry: JarEntry = jar.getJarEntry(entryName)
                    ?: throw VerificationException("Missing signed entry '$entryName' in JAR")
                if (entry.isDirectory) {
                    throw VerificationException("Entry '$entryName' is a directory")
                }

                // Fully consume the entry stream so JarFile verifies all digest blocks.
                val bytes = readBounded(jar.getInputStream(entry), MAX_ENTRY_BYTES)

                val certs = collectSignerCertificates(entry)
                if (certs.isEmpty()) {
                    throw VerificationException("Entry '$entryName' is unsigned")
                }

                val fingerprints = certs.map { sha256Hex(it.encoded) }
                if (fingerprints.none { constantTimeEquals(it, expectedNorm) }) {
                    throw VerificationException(
                        "JAR signer certificate mismatch: got $fingerprints, expected $expectedNorm",
                    )
                }
                return bytes
            }
        } catch (e: VerificationException) {
            throw e
        } catch (e: SecurityException) {
            throw VerificationException("JAR signature verification failed: ${e.message}", e)
        } catch (e: IOException) {
            throw VerificationException("Failed to read signed JAR: ${e.message}", e)
        }
    }

    /** Verifies a downloaded file (e.g. `index-v2.json` or APK) matches its expected SHA-256. */
    fun verifyFileSha256(file: File, expectedSha256Hex: String) {
        val expectedNorm = normalizeHex(expectedSha256Hex)
        if (expectedNorm.length != 64) {
            throw VerificationException("Invalid expected SHA-256 digest")
        }
        val actual = sha256Hex(file)
        if (!constantTimeEquals(actual, expectedNorm)) {
            throw VerificationException(
                "SHA-256 mismatch for ${file.name}: got $actual, expected $expectedNorm",
            )
        }
    }

    /** Anti-rollback guard: ensures a newly verified index is not older than the cached one. */
    fun verifyTimestampNotRolledBack(newTimestamp: Long, previousTimestamp: Long) {
        if (previousTimestamp > 0L && newTimestamp < previousTimestamp) {
            throw VerificationException(
                "Index timestamp rolled back ($newTimestamp < $previousTimestamp)",
            )
        }
    }

    /**
     * Stale-index replay guard: rejects a verified index older than the signed `maxAge` (in days)
     * whenever `maxAge > 0`.
     */
    fun verifyMaxAge(entryTimestampMillis: Long, maxAgeDays: Int, nowMillis: Long) {
        if (maxAgeDays <= 0) return
        val maxAgeMillis = maxAgeDays.toLong() * MILLIS_PER_DAY
        val ageMillis = nowMillis - entryTimestampMillis
        if (ageMillis > maxAgeMillis) {
            throw VerificationException(
                "Index is expired (${ageMillis / MILLIS_PER_DAY} days old, maxAge=$maxAgeDays days)",
            )
        }
    }

    fun isValidSha256Hex(hex: String): Boolean {
        val norm = normalizeHex(hex)
        return norm.length == 64 && norm.all { it in '0'..'9' || it in 'a'..'f' }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return toHex(digest)
    }

    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return toHex(md.digest())
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }

    fun normalizeHex(hex: String): String =
        hex.trim().lowercase().replace(":", "")

    private fun collectSignerCertificates(entry: JarEntry): List<X509Certificate> {
        val result = ArrayList<X509Certificate>()
        val signers = entry.codeSigners
        if (signers != null) {
            for (signer in signers) {
                val leaf = signer.signerCertPath?.certificates?.firstOrNull()
                if (leaf is X509Certificate) {
                    result.add(leaf)
                }
            }
        }
        if (result.isEmpty()) {
            val certs: Array<Certificate>? = entry.certificates
            if (certs != null && certs.isNotEmpty()) {
                val leaf = certs[0]
                if (leaf is X509Certificate) {
                    result.add(leaf)
                }
            }
        }
        return result
    }

    private fun readBounded(input: java.io.InputStream, maxBytes: Int): ByteArray {
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = stream.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) {
                    throw VerificationException("Signed entry exceeds maximum size ($maxBytes bytes)")
                }
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    private fun toHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        val hex = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }
}
