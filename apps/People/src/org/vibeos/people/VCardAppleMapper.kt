/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

/** Standard phone label kinds mapped from Apple X-ABLabel / vCard TYPE tokens. */
enum class VCardPhoneKind {
    MOBILE,
    HOME,
    WORK,
    MAIN,
    FAX_HOME,
    FAX_WORK,
    OTHER_FAX,
    PAGER,
    OTHER,
    ASSISTANT,
    CAR,
    COMPANY_MAIN,
    RADIO,
    CALLBACK,
    ISDN,
    TELEX,
    TTY_TDD,
    CUSTOM,
}

/** Standard email label kinds mapped from Apple X-ABLabel. */
enum class VCardEmailKind {
    HOME,
    WORK,
    MOBILE,
    OTHER,
    CUSTOM,
}

/** Standard postal address label kinds mapped from Apple X-ABLabel. */
enum class VCardPostalKind {
    HOME,
    WORK,
    OTHER,
    CUSTOM,
}

/** Standard website URL label kinds mapped from Apple X-ABLabel. */
enum class VCardWebsiteKind {
    HOMEPAGE,
    HOME,
    WORK,
    BLOG,
    PROFILE,
    FTP,
    OTHER,
    CUSTOM,
}

/** Event kinds mapped from Apple X-ABDATE + X-ABLabel. */
enum class VCardEventKind {
    BIRTHDAY,
    ANNIVERSARY,
    OTHER,
    CUSTOM,
}

/** Relation kinds mapped from Apple X-ABRELATEDNAMES + X-ABLabel. */
enum class VCardRelationKind {
    ASSISTANT,
    BROTHER,
    CHILD,
    DOMESTIC_PARTNER,
    FATHER,
    FRIEND,
    MANAGER,
    MOTHER,
    PARENT,
    PARTNER,
    REFERRED_BY,
    RELATIVE,
    SISTER,
    SPOUSE,
    CUSTOM,
}

/** Resolved mapping for a typed vCard property with optional custom label. */
data class VCardTypedLabel<T>(
    val kind: T,
    val customLabel: String? = null,
)

/** Parsed Apple X-SOCIALPROFILE mapping into either a Website URL or an IM handle. */
sealed interface SocialProfileTarget {
    data class Website(val url: String, val serviceLabel: String?) : SocialProfileTarget
    data class Im(val handle: String, val protocolLabel: String) : SocialProfileTarget
}

/** Detected vCard version for a single BEGIN:VCARD ... END:VCARD block. */
enum class VCardVersionHint {
    V21,
    V30,
    V40,
    UNKNOWN,
}

/** One raw vCard block sliced from a potentially multi-contact .vcf stream. */
data class RawVCardBlock(
    val bytes: ByteArray,
    val versionHint: VCardVersionHint,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RawVCardBlock) return false
        return versionHint == other.versionHint && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + versionHint.hashCode()
}

/** Result of a lightweight streaming inspection pass over a .vcf stream. */
data class VCardStreamSummary(
    val entryCount: Int,
    val firstVersion: VCardVersionHint,
)

/**
 * Pure-JVM helpers for Apple/iPhone vCard 3.0 extensions, vCard 2.1/3.0/4.0 block splitting,
 * date normalization, MIME/extension checks, and VibeOS import/export copy.
 */
object VCardAppleMapper {
    private val APPLE_LABEL_REGEX = Regex("^_\\\$!<(.+)>!\\\$_$")
    private val ISO_DATE_DASH_REGEX = Regex("""^(\d{4})-(\d{2})-(\d{2})(?:[Tt].*)?$""")
    private val ISO_DATE_COMPACT_REGEX = Regex("""^(\d{4})(\d{2})(\d{2})(?:[Tt].*)?$""")
    private val NO_YEAR_DASH_REGEX = Regex("""^--(\d{2})-(\d{2})$""")
    private val NO_YEAR_COMPACT_REGEX = Regex("""^--(\d{2})(\d{2})$""")
    private val SUPPORTED_VCARD_MIMES = setOf(
        "text/x-vcard",
        "text/vcard",
        "text/directory",
    )

    /**
     * Unwraps Apple's `_$!<Label>!$_` syntax (used in `itemN.X-ABLabel`) to plain `"Label"`.
     * Plain custom labels are returned trimmed as-is.
     */
    fun unwrapAppleLabel(raw: String): String {
        val trimmed = raw.trim()
        val match = APPLE_LABEL_REGEX.matchEntire(trimmed)
        return (match?.groupValues?.get(1) ?: trimmed).trim()
    }

    /**
     * Normalizes vCard BDAY / X-ABDATE values to Android ContactsContract Event.START_DATE format:
     * - `X-APPLE-OMIT-YEAR=1604` with `1604-05-14` or `16040514` -> `--05-14`
     * - `--0514` or `--05-14` -> `--05-14`
     * - `19900514` or `1990-05-14T00:00:00Z` -> `1990-05-14`
     */
    fun normalizeVCardDate(rawDate: String, omitYear: String? = null): String {
        val trimmed = rawDate.trim()
        if (trimmed.isEmpty()) return ""

        NO_YEAR_DASH_REGEX.matchEntire(trimmed)?.let { m ->
            return "--${m.groupValues[1]}-${m.groupValues[2]}"
        }
        NO_YEAR_COMPACT_REGEX.matchEntire(trimmed)?.let { m ->
            return "--${m.groupValues[1]}-${m.groupValues[2]}"
        }

        val cleanOmitYear = omitYear?.trim()?.takeIf { it.isNotEmpty() }
        ISO_DATE_DASH_REGEX.matchEntire(trimmed)?.let { m ->
            val year = m.groupValues[1]
            val month = m.groupValues[2]
            val day = m.groupValues[3]
            return if (cleanOmitYear != null && year == cleanOmitYear) {
                "--$month-$day"
            } else {
                "$year-$month-$day"
            }
        }
        ISO_DATE_COMPACT_REGEX.matchEntire(trimmed)?.let { m ->
            val year = m.groupValues[1]
            val month = m.groupValues[2]
            val day = m.groupValues[3]
            return if (cleanOmitYear != null && year == cleanOmitYear) {
                "--$month-$day"
            } else {
                "$year-$month-$day"
            }
        }

        return trimmed
    }

    fun mapApplePhoneLabel(rawLabel: String): VCardTypedLabel<VCardPhoneKind> {
        val label = unwrapAppleLabel(rawLabel)
        if (label.isEmpty()) return VCardTypedLabel(VCardPhoneKind.OTHER)
        return when (canonicalKey(label)) {
            "mobile", "cell" -> VCardTypedLabel(VCardPhoneKind.MOBILE)
            "home" -> VCardTypedLabel(VCardPhoneKind.HOME)
            "work" -> VCardTypedLabel(VCardPhoneKind.WORK)
            "main" -> VCardTypedLabel(VCardPhoneKind.MAIN)
            "homefax" -> VCardTypedLabel(VCardPhoneKind.FAX_HOME)
            "workfax" -> VCardTypedLabel(VCardPhoneKind.FAX_WORK)
            "otherfax", "fax" -> VCardTypedLabel(VCardPhoneKind.OTHER_FAX)
            "pager" -> VCardTypedLabel(VCardPhoneKind.PAGER)
            "other" -> VCardTypedLabel(VCardPhoneKind.OTHER)
            "assistant" -> VCardTypedLabel(VCardPhoneKind.ASSISTANT)
            "car" -> VCardTypedLabel(VCardPhoneKind.CAR)
            "companymain" -> VCardTypedLabel(VCardPhoneKind.COMPANY_MAIN)
            "radio" -> VCardTypedLabel(VCardPhoneKind.RADIO)
            "callback" -> VCardTypedLabel(VCardPhoneKind.CALLBACK)
            "isdn" -> VCardTypedLabel(VCardPhoneKind.ISDN)
            "telex" -> VCardTypedLabel(VCardPhoneKind.TELEX)
            "tty", "ttytdd" -> VCardTypedLabel(VCardPhoneKind.TTY_TDD)
            else -> VCardTypedLabel(VCardPhoneKind.CUSTOM, label)
        }
    }

    fun mapAppleEmailLabel(rawLabel: String): VCardTypedLabel<VCardEmailKind> {
        val label = unwrapAppleLabel(rawLabel)
        if (label.isEmpty()) return VCardTypedLabel(VCardEmailKind.OTHER)
        return when (canonicalKey(label)) {
            "home" -> VCardTypedLabel(VCardEmailKind.HOME)
            "work" -> VCardTypedLabel(VCardEmailKind.WORK)
            "mobile", "cell" -> VCardTypedLabel(VCardEmailKind.MOBILE)
            "other" -> VCardTypedLabel(VCardEmailKind.OTHER)
            else -> VCardTypedLabel(VCardEmailKind.CUSTOM, label)
        }
    }

    fun mapApplePostalLabel(rawLabel: String): VCardTypedLabel<VCardPostalKind> {
        val label = unwrapAppleLabel(rawLabel)
        if (label.isEmpty()) return VCardTypedLabel(VCardPostalKind.HOME)
        return when (canonicalKey(label)) {
            "home" -> VCardTypedLabel(VCardPostalKind.HOME)
            "work" -> VCardTypedLabel(VCardPostalKind.WORK)
            "other" -> VCardTypedLabel(VCardPostalKind.OTHER)
            else -> VCardTypedLabel(VCardPostalKind.CUSTOM, label)
        }
    }

    fun mapAppleUrlLabel(rawLabel: String): VCardTypedLabel<VCardWebsiteKind> {
        val label = unwrapAppleLabel(rawLabel)
        if (label.isEmpty()) return VCardTypedLabel(VCardWebsiteKind.HOMEPAGE)
        return when (canonicalKey(label)) {
            "homepage" -> VCardTypedLabel(VCardWebsiteKind.HOMEPAGE)
            "home" -> VCardTypedLabel(VCardWebsiteKind.HOME)
            "work" -> VCardTypedLabel(VCardWebsiteKind.WORK)
            "blog" -> VCardTypedLabel(VCardWebsiteKind.BLOG)
            "profile" -> VCardTypedLabel(VCardWebsiteKind.PROFILE)
            "ftp" -> VCardTypedLabel(VCardWebsiteKind.FTP)
            "other" -> VCardTypedLabel(VCardWebsiteKind.OTHER)
            else -> VCardTypedLabel(VCardWebsiteKind.CUSTOM, label)
        }
    }

    fun mapAppleEventLabel(rawLabel: String?): VCardTypedLabel<VCardEventKind> {
        if (rawLabel.isNullOrBlank()) return VCardTypedLabel(VCardEventKind.ANNIVERSARY)
        val label = unwrapAppleLabel(rawLabel)
        if (label.isEmpty()) return VCardTypedLabel(VCardEventKind.ANNIVERSARY)
        return when (canonicalKey(label)) {
            "anniversary" -> VCardTypedLabel(VCardEventKind.ANNIVERSARY)
            "birthday" -> VCardTypedLabel(VCardEventKind.BIRTHDAY)
            "other" -> VCardTypedLabel(VCardEventKind.OTHER)
            else -> VCardTypedLabel(VCardEventKind.CUSTOM, label)
        }
    }

    fun mapAppleRelationLabel(rawLabel: String?): VCardTypedLabel<VCardRelationKind> {
        if (rawLabel.isNullOrBlank()) return VCardTypedLabel(VCardRelationKind.RELATIVE)
        val label = unwrapAppleLabel(rawLabel)
        if (label.isEmpty()) return VCardTypedLabel(VCardRelationKind.RELATIVE)
        return when (canonicalKey(label)) {
            "assistant" -> VCardTypedLabel(VCardRelationKind.ASSISTANT)
            "brother" -> VCardTypedLabel(VCardRelationKind.BROTHER)
            "child" -> VCardTypedLabel(VCardRelationKind.CHILD)
            "domesticpartner" -> VCardTypedLabel(VCardRelationKind.DOMESTIC_PARTNER)
            "father" -> VCardTypedLabel(VCardRelationKind.FATHER)
            "friend" -> VCardTypedLabel(VCardRelationKind.FRIEND)
            "manager" -> VCardTypedLabel(VCardRelationKind.MANAGER)
            "mother" -> VCardTypedLabel(VCardRelationKind.MOTHER)
            "parent" -> VCardTypedLabel(VCardRelationKind.PARENT)
            "partner" -> VCardTypedLabel(VCardRelationKind.PARTNER)
            "referredby" -> VCardTypedLabel(VCardRelationKind.REFERRED_BY)
            "relative" -> VCardTypedLabel(VCardRelationKind.RELATIVE)
            "sister" -> VCardTypedLabel(VCardRelationKind.SISTER)
            "spouse" -> VCardTypedLabel(VCardRelationKind.SPOUSE)
            else -> VCardTypedLabel(VCardRelationKind.CUSTOM, label)
        }
    }

    /**
     * Maps Apple `X-SOCIALPROFILE` into a Website (when the value is an http/https URL)
     * or a custom-protocol IM row (when iOS exports a handle such as `x-apple:handle` with `x-user`).
     */
    fun parseSocialProfile(
        typeParam: String?,
        xUserParam: String?,
        rawValue: String,
    ): SocialProfileTarget? {
        val value = rawValue.trim()
        val user = xUserParam?.trim().orEmpty()
        val serviceLabel = typeParam
            ?.let { unwrapAppleLabel(it) }
            ?.takeIf { it.isNotEmpty() }
            ?.let { formatServiceName(it) }

        val lower = value.lowercase(Locale.ROOT)
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return SocialProfileTarget.Website(url = value, serviceLabel = serviceLabel)
        }

        val strippedHandle = when {
            user.isNotEmpty() -> user
            lower.startsWith("x-apple:") -> value.substring("x-apple:".length).trim()
            else -> value
        }
        if (strippedHandle.isEmpty()) return null
        return SocialProfileTarget.Im(
            handle = strippedHandle,
            protocolLabel = serviceLabel ?: "Social",
        )
    }

    /** True when the picked MIME type or file name indicates a vCard (.vcf) file. */
    fun isLikelyVCardFile(mimeType: String?, displayName: String?): Boolean {
        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        if (normalizedMime in SUPPORTED_VCARD_MIMES) return true
        val name = displayName?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return name.endsWith(".vcf") || name.endsWith(".vcard")
    }

    /** Produces a safe `.vcf` filename for sharing a single contact. */
    fun sanitizeVCardFileName(name: String): String {
        val cleaned = name.trim()
            .replace(Regex("""[^\p{L}\p{N}._-]+"""), "_")
            .trim('_', '.')
            .take(64)
        return if (cleaned.isEmpty()) "contact.vcf" else "$cleaned.vcf"
    }

    /** Formats the confirmation prompt shown before importing a .vcf file. */
    fun formatImportConfirmMessage(count: Int, displayName: String?): String {
        val subject = if (count == 1) "1 person" else "$count people"
        val cleanName = displayName?.trim().orEmpty()
        return if (cleanName.isNotEmpty()) {
            "Import $subject from $cleanName?"
        } else {
            "Import $subject from this file?"
        }
    }

    /** Formats the completion notification title for vCard import. */
    fun formatImportedNotification(importedCount: Int): String =
        if (importedCount == 1) "Imported 1 contact" else "Imported $importedCount contacts"

    /** Formats the completion notification title for vCard export. */
    fun formatExportedNotification(exportedCount: Int): String =
        if (exportedCount == 1) "Exported 1 contact" else "Exported $exportedCount contacts"

    /** Formats live in-progress text for import/export notifications and UI banner. */
    fun formatProgressDetail(current: Int, total: Int, verb: String): String =
        if (total > 0) "$verb $current of $total" else "$verb $current"

    /**
     * Streams a `.vcf` [InputStream] byte-for-byte (preserving any vCard 2.1 non-UTF-8 charsets),
     * strips a leading UTF-8 BOM if present, and invokes [onBlock] for each top-level
     * `BEGIN:VCARD ... END:VCARD` entry in O(single entry) memory.
     */
    fun forEachVCardBlock(
        input: InputStream,
        shouldContinue: () -> Boolean = { true },
        onBlock: (RawVCardBlock) -> Unit,
    ) {
        val buffered = BufferedInputStream(input, 16 * 1024)
        stripLeadingUtf8Bom(buffered)

        val lineBuf = ByteArrayOutputStream(256)
        var currentBlock: ByteArrayOutputStream? = null
        var nestingDepth = 0
        var versionHint = VCardVersionHint.UNKNOWN

        while (shouldContinue()) {
            val lineBytes = readRawLineBytes(buffered, lineBuf) ?: break
            val asciiTrimmed = decodeAsciiLineTrimmed(lineBytes)

            if (isBeginVCardLine(asciiTrimmed)) {
                if (nestingDepth == 0) {
                    currentBlock = ByteArrayOutputStream(1024)
                    versionHint = VCardVersionHint.UNKNOWN
                }
                nestingDepth++
                currentBlock?.write(lineBytes)
            } else if (nestingDepth > 0) {
                currentBlock?.write(lineBytes)
                if (nestingDepth == 1 && versionHint == VCardVersionHint.UNKNOWN) {
                    detectVersionLine(asciiTrimmed)?.let { versionHint = it }
                }
                if (isEndVCardLine(asciiTrimmed)) {
                    nestingDepth--
                    if (nestingDepth == 0) {
                        val blockBytes = currentBlock!!.toByteArray()
                        currentBlock = null
                        onBlock(RawVCardBlock(blockBytes, versionHint))
                    }
                }
            }
        }
    }

    /**
     * Counts vCard entries and detects the first VERSION header in O(1) memory without
     * allocating decoded strings or embedded photos.
     */
    fun inspectStream(input: InputStream): VCardStreamSummary {
        val buffered = BufferedInputStream(input, 16 * 1024)
        stripLeadingUtf8Bom(buffered)

        val lineBuf = ByteArrayOutputStream(256)
        var nestingDepth = 0
        var count = 0
        var firstVersion = VCardVersionHint.UNKNOWN

        while (true) {
            val lineBytes = readRawLineBytes(buffered, lineBuf) ?: break
            val asciiTrimmed = decodeAsciiLineTrimmed(lineBytes)
            if (isBeginVCardLine(asciiTrimmed)) {
                if (nestingDepth == 0) {
                    count++
                }
                nestingDepth++
            } else if (nestingDepth > 0) {
                if (nestingDepth == 1 && firstVersion == VCardVersionHint.UNKNOWN) {
                    detectVersionLine(asciiTrimmed)?.let { firstVersion = it }
                }
                if (isEndVCardLine(asciiTrimmed)) {
                    nestingDepth--
                }
            }
        }
        return VCardStreamSummary(entryCount = count, firstVersion = firstVersion)
    }

    private fun stripLeadingUtf8Bom(stream: BufferedInputStream) {
        stream.mark(3)
        val b0 = stream.read()
        val b1 = stream.read()
        val b2 = stream.read()
        if (!(b0 == 0xEF && b1 == 0xBB && b2 == 0xBF)) {
            stream.reset()
        }
    }

    /**
     * Reads one raw line including its trailing line terminator (`\r\n`, `\n`, or `\r`),
     * returning null at EOF.
     */
    private fun readRawLineBytes(
        stream: BufferedInputStream,
        scratch: ByteArrayOutputStream,
    ): ByteArray? {
        scratch.reset()
        var b = stream.read()
        if (b == -1) return null
        while (b != -1) {
            scratch.write(b)
            if (b == '\n'.code) {
                break
            }
            if (b == '\r'.code) {
                stream.mark(1)
                val next = stream.read()
                if (next == '\n'.code) {
                    scratch.write(next)
                } else if (next != -1) {
                    stream.reset()
                }
                break
            }
            b = stream.read()
        }
        return scratch.toByteArray()
    }

    private fun decodeAsciiLineTrimmed(lineBytes: ByteArray): String {
        var end = lineBytes.size
        while (end > 0 && (lineBytes[end - 1] == '\n'.code.toByte() || lineBytes[end - 1] == '\r'.code.toByte())) {
            end--
        }
        var start = 0
        while (start < end && (lineBytes[start] == ' '.code.toByte() || lineBytes[start] == '\t'.code.toByte())) {
            start++
        }
        if (start >= end) return ""
        // Fast length guard: BEGIN:VCARD / END:VCARD / VERSION:x.y are always short ASCII lines.
        val len = end - start
        if (len > 48) return ""
        return String(lineBytes, start, len, StandardCharsets.ISO_8859_1).trim()
    }

    private fun isBeginVCardLine(trimmedLine: String): Boolean {
        val colon = trimmedLine.indexOf(':')
        if (colon <= 0) return false
        val namePart = trimmedLine.substring(0, colon).substringAfterLast('.').trim()
        val valPart = trimmedLine.substring(colon + 1).trim()
        return namePart.equals("BEGIN", ignoreCase = true) && valPart.equals("VCARD", ignoreCase = true)
    }

    private fun isEndVCardLine(trimmedLine: String): Boolean {
        val colon = trimmedLine.indexOf(':')
        if (colon <= 0) return false
        val namePart = trimmedLine.substring(0, colon).substringAfterLast('.').trim()
        val valPart = trimmedLine.substring(colon + 1).trim()
        return namePart.equals("END", ignoreCase = true) && valPart.equals("VCARD", ignoreCase = true)
    }

    private fun detectVersionLine(trimmedLine: String): VCardVersionHint? {
        val colon = trimmedLine.indexOf(':')
        if (colon <= 0) return null
        val namePart = trimmedLine.substring(0, colon).substringAfterLast('.').trim()
        if (!namePart.equals("VERSION", ignoreCase = true)) return null
        return when (trimmedLine.substring(colon + 1).trim()) {
            "2.1" -> VCardVersionHint.V21
            "3.0" -> VCardVersionHint.V30
            "4.0" -> VCardVersionHint.V40
            else -> null
        }
    }

    private fun canonicalKey(label: String): String =
        label.filter { it.isLetterOrDigit() }.lowercase(Locale.ROOT)

    private fun formatServiceName(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return trimmed
        return when (trimmed.lowercase(Locale.ROOT)) {
            "twitter" -> "Twitter"
            "facebook" -> "Facebook"
            "linkedin" -> "LinkedIn"
            "instagram" -> "Instagram"
            "flickr" -> "Flickr"
            "myspace" -> "MySpace"
            "sinaweibo" -> "Sina Weibo"
            "youtube" -> "YouTube"
            "github" -> "GitHub"
            "mastodon" -> "Mastodon"
            "bluesky" -> "Bluesky"
            "threads" -> "Threads"
            "tiktok" -> "TikTok"
            "whatsapp" -> "WhatsApp"
            "signal" -> "Signal"
            "telegram" -> "Telegram"
            else -> trimmed.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
            }
        }
    }
}
