/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URI
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt

/** Parsed feed metadata and episodes returned by [RssFeedParser]. */
data class ParsedFeed(
    val title: String,
    val imageUrl: String?,
    val episodes: List<ParsedEpisode>,
)

/** A single parsed episode enclosure from RSS 2.0 or Atom 1.0 XML. */
data class ParsedEpisode(
    val guid: String,
    val title: String,
    val audioUrl: String,
    val publishedAtMillis: Long,
    val durationSeconds: Int,
)

/**
 * Clean-room RSS 2.0 (with iTunes extensions) and Atom 1.0 podcast feed parser.
 * Disables external entities / DOCTYPE to prevent XXE on untrusted feed XML.
 */
object RssFeedParser {
    private val rfc2822Variants = listOf(
        DateTimeFormatter.RFC_1123_DATE_TIME,
        DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm:ss zzz", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss Z", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("d MMM yyyy HH:mm:ss Z", Locale.ENGLISH),
    )

    private const val MAX_XML_DEPTH = 64
    private const val MAX_EPISODES = 500
    private val DOCTYPE_OR_ENTITY = Regex("<!\\s*(DOCTYPE|ENTITY)\\b", RegexOption.IGNORE_CASE)

    /**
     * Normalizes a user-typed podcast feed address (`cityarchive.example/feed` ->
     * `https://cityarchive.example/feed`). Returns `null` if the input is blank,
     * has no valid host, or uses a non-HTTP(S) scheme.
     */
    fun normalizeFeedUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        return validateHttpUrl(withScheme, allowLocalhost = true)
    }

    /**
     * Validates an explicit `http://` or `https://` URL (used for enclosures and artwork).
     * Rejects `file://`, `ftp://`, `javascript:`, or hostless URLs.
     */
    fun validateHttpUrl(raw: String, allowLocalhost: Boolean = false): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return null
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "https" && scheme != "http") return null
        val host = uri.host ?: return null
        if (host.isBlank()) return null
        if (!host.contains('.') && !(allowLocalhost && host.equals("localhost", ignoreCase = true))) {
            return null
        }
        return uri.toASCIIString()
    }

    /**
     * Parses RSS 2.0, RSS 1.0 (RDF), or Atom 1.0 XML into a [ParsedFeed].
     * Throws [IllegalArgumentException] if the XML is malformed, contains DOCTYPE/ENTITY,
     * exceeds depth limits, or is neither RSS nor Atom.
     */
    fun parse(xml: String, fallbackNowMillis: Long = System.currentTimeMillis()): ParsedFeed {
        val trimmed = xml.trim()
        require(trimmed.isNotEmpty()) { "Feed XML is empty." }
        if (DOCTYPE_OR_ENTITY.containsMatchIn(trimmed)) {
            throw IllegalArgumentException("Could not parse feed XML: DOCTYPE declarations are not allowed.")
        }

        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            setFeatureSafe("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeatureSafe("http://xml.org/sax/features/external-general-entities", false)
            setFeatureSafe("http://xml.org/sax/features/external-parameter-entities", false)
            setFeatureSafe("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }
        val document = try {
            factory.newDocumentBuilder().parse(InputSource(StringReader(trimmed)))
        } catch (e: Exception) {
            throw IllegalArgumentException("Could not parse feed XML: ${e.message}", e)
        }
        if (document.doctype != null) {
            throw IllegalArgumentException("Could not parse feed XML: DOCTYPE declarations are not allowed.")
        }

        val root = document.documentElement ?: throw IllegalArgumentException("Missing XML root element.")
        enforceMaxDepth(root, 0)
        val rootName = localOrTagName(root).lowercase(Locale.ROOT)
        return when (rootName) {
            "rss", "rdf" -> parseRss(root, fallbackNowMillis)
            "feed" -> parseAtom(root, fallbackNowMillis)
            else -> throw IllegalArgumentException("Unsupported feed root <$rootName>.")
        }
    }

    private fun parseRss(root: Element, fallbackNowMillis: Long): ParsedFeed {
        val channel = childElements(root, "channel").firstOrNull()
            ?: throw IllegalArgumentException("RSS feed missing <channel>.")
        val feedTitle = firstChildText(channel, "title")?.trim().orEmpty().ifBlank { "Untitled podcast" }
        val imageUrl = extractRssImage(channel)?.let { validateHttpUrl(it) }
        val episodes = mutableListOf<ParsedEpisode>()

        // RSS 2.0 puts <item> inside <channel>; RSS 1.0 (<rdf:RDF>) puts <item> as siblings of <channel>.
        val items = childElements(channel, "item").ifEmpty { childElements(root, "item") }
        for (item in items) {
            if (episodes.size >= MAX_EPISODES) break
            val enclosure = childElements(item, "enclosure").firstOrNull()
            val rawAudioUrl = enclosure?.getAttribute("url")?.trim().orEmpty()
            val audioUrl = validateHttpUrl(rawAudioUrl) ?: continue
            val encType = enclosure?.getAttribute("type")?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (encType.isNotEmpty() && !encType.startsWith("audio/") &&
                encType != "application/octet-stream" && encType != "application/ogg"
            ) {
                continue
            }

            val title = firstChildText(item, "title")?.trim().orEmpty().ifBlank { "Untitled episode" }
            val guid = firstChildText(item, "guid")?.trim().orEmpty().ifBlank { audioUrl }
            val pubDateRaw = firstChildText(item, "pubDate")?.trim().orEmpty()
                .ifBlank { firstChildText(item, "date")?.trim().orEmpty() }
            val publishedAt = parseTimestamp(pubDateRaw) ?: fallbackNowMillis
            val durationRaw = firstChildText(item, "duration")?.trim().orEmpty()
            val durationSec = parseDurationSeconds(durationRaw)

            episodes.add(
                ParsedEpisode(
                    guid = guid,
                    title = title,
                    audioUrl = audioUrl,
                    publishedAtMillis = publishedAt,
                    durationSeconds = durationSec,
                ),
            )
        }

        return ParsedFeed(
            title = feedTitle,
            imageUrl = imageUrl,
            episodes = episodes,
        )
    }

    private fun parseAtom(feed: Element, fallbackNowMillis: Long): ParsedFeed {
        val feedTitle = firstChildText(feed, "title")?.trim().orEmpty().ifBlank { "Untitled podcast" }
        val imageUrl = (
            firstChildText(feed, "logo")?.trim()?.takeIf { it.isNotEmpty() }
                ?: firstChildText(feed, "icon")?.trim()?.takeIf { it.isNotEmpty() }
            )?.let { validateHttpUrl(it) }
        val episodes = mutableListOf<ParsedEpisode>()

        for (entry in childElements(feed, "entry")) {
            if (episodes.size >= MAX_EPISODES) break
            val links = childElements(entry, "link")
            val enclosureLink = links.firstOrNull { link ->
                link.getAttribute("rel").equals("enclosure", ignoreCase = true) &&
                    link.getAttribute("href").isNotBlank()
            } ?: continue
            val audioUrl = validateHttpUrl(enclosureLink.getAttribute("href").trim()) ?: continue
            val encType = enclosureLink.getAttribute("type").trim().lowercase(Locale.ROOT)
            if (encType.isNotEmpty() && !encType.startsWith("audio/") &&
                encType != "application/octet-stream" && encType != "application/ogg"
            ) {
                continue
            }

            val title = firstChildText(entry, "title")?.trim().orEmpty().ifBlank { "Untitled episode" }
            val guid = firstChildText(entry, "id")?.trim().orEmpty().ifBlank { audioUrl }
            val publishedRaw = firstChildText(entry, "published")?.trim()
                ?: firstChildText(entry, "updated")?.trim()
                ?: ""
            val publishedAt = parseTimestamp(publishedRaw) ?: fallbackNowMillis
            val durationRaw = firstChildText(entry, "duration")?.trim().orEmpty()
            val durationSec = parseDurationSeconds(durationRaw)

            episodes.add(
                ParsedEpisode(
                    guid = guid,
                    title = title,
                    audioUrl = audioUrl,
                    publishedAtMillis = publishedAt,
                    durationSeconds = durationSec,
                ),
            )
        }

        return ParsedFeed(
            title = feedTitle,
            imageUrl = imageUrl,
            episodes = episodes,
        )
    }

    private fun extractRssImage(channel: Element): String? {
        for (el in childElements(channel, "image")) {
            val href = el.getAttribute("href").trim()
            if (href.isNotEmpty()) return href
            val url = firstChildText(el, "url")?.trim()
            if (!url.isNullOrEmpty()) return url
        }
        return null
    }

    /**
     * Parses iTunes `<itunes:duration>` strings: `"3480"`, `"3480.5"`, `"58:00"`, `"1:02:30.4"`.
     * Returns `0` when missing or malformed.
     */
    fun parseDurationSeconds(raw: String): Int {
        val clean = raw.trim()
        if (clean.isEmpty()) return 0
        if (!clean.contains(':')) {
            val secs = clean.toDoubleOrNull() ?: return 0
            if (!secs.isFinite() || secs < 0.0) return 0
            return secs.roundToInt().coerceAtLeast(0)
        }
        val rawParts = clean.split(':')
        if (rawParts.size != 2 && rawParts.size != 3) return 0
        val head = rawParts.dropLast(1).map { part ->
            val v = part.trim().toIntOrNull() ?: return 0
            if (v < 0) return 0
            v
        }
        val lastSec = rawParts.last().trim().toDoubleOrNull() ?: return 0
        if (!lastSec.isFinite() || lastSec < 0.0) return 0
        val secInt = lastSec.roundToInt()
        return when (rawParts.size) {
            2 -> (head[0] * 60 + secInt).coerceAtLeast(0)
            3 -> (head[0] * 3600 + head[1] * 60 + secInt).coerceAtLeast(0)
            else -> 0
        }
    }

    private fun enforceMaxDepth(node: Node, depth: Int) {
        if (depth > MAX_XML_DEPTH) {
            throw IllegalArgumentException("Could not parse feed XML: element nesting too deep.")
        }
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType == Node.ELEMENT_NODE) {
                enforceMaxDepth(child, depth + 1)
            }
        }
    }

    /** Parses RFC 2822 / RFC 1123 or ISO-8601 timestamps into epoch milliseconds. */
    fun parseTimestamp(raw: String): Long? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        try {
            return Instant.parse(clean).toEpochMilli()
        } catch (_: Exception) {
        }
        try {
            return OffsetDateTime.parse(clean).toInstant().toEpochMilli()
        } catch (_: Exception) {
        }
        for (fmt in rfc2822Variants) {
            try {
                return ZonedDateTime.parse(clean, fmt).toInstant().toEpochMilli()
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun DocumentBuilderFactory.setFeatureSafe(name: String, value: Boolean) {
        try {
            setFeature(name, value)
        } catch (_: Exception) {
            // Some Android XML parsers ignore specific Xerces feature flags.
        }
    }

    private fun localOrTagName(element: Element): String {
        val local = element.localName
        if (!local.isNullOrEmpty()) return local
        val tag = element.tagName
        val colon = tag.indexOf(':')
        return if (colon >= 0) tag.substring(colon + 1) else tag
    }

    private fun childElements(parent: Element, localName: String): List<Element> {
        val result = mutableListOf<Element>()
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                if (localOrTagName(el).equals(localName, ignoreCase = true)) {
                    result.add(el)
                }
            }
        }
        return result
    }

    private fun firstChildText(parent: Element, localName: String): String? =
        childElements(parent, localName).firstOrNull()?.textContent
}
