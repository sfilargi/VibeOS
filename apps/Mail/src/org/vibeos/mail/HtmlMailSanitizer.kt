/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

/**
 * Clean-room HTML email sanitizer and remote-image detector.
 *
 * RamsMail renders email plain-text-first with zero WebView execution and zero
 * automatic network requests. When an email contains HTML, this engine:
 *  1. Detects external `http://` and `https://` image URLs (tracking pixels,
 *     remote `<img>` tags, CSS `url(...)`, `<input type="image">`) without ever
 *     fetching them.
 *  2. Strips `<script>`, `<style>`, `<head>`, `<title>`, `<iframe>`, `<object>`,
 *     `<embed>`, `<svg>`, `<noscript>`, and comments completely.
 *  3. Converts paragraphs, headings, lists, breaks, and HTML entities into
 *     clean, readable plain text.
 */
object HtmlMailSanitizer {

    data class SanitizedHtml(
        val plainText: String,
        val remoteImageUrls: List<String>,
    ) {
        val hasRemoteImages: Boolean get() = remoteImageUrls.isNotEmpty()
    }

    private val STRIP_BLOCK_TAGS = setOf(
        "script",
        "style",
        "head",
        "title",
        "iframe",
        "object",
        "embed",
        "svg",
        "noscript",
    )

    private val DOUBLE_BREAK_CLOSE_TAGS = setOf(
        "p",
        "div",
        "h1",
        "h2",
        "h3",
        "h4",
        "h5",
        "h6",
        "blockquote",
        "tr",
        "section",
        "article",
        "header",
        "footer",
        "table",
        "ul",
        "ol",
        "pre",
    )

    private val IMG_SRC_ATTR = Regex(
        """(?i)\b(?:src|data-src|background)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""",
    )

    private val SRCSET_ATTR = Regex(
        """(?i)\b(?:srcset|data-srcset)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""",
    )

    private val POSTER_ATTR = Regex(
        """(?i)\bposter\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""",
    )

    private val STYLE_ATTR = Regex(
        """(?i)\bstyle\s*=\s*(?:"([^"]*)"|'([^']*)')""",
    )

    private val CSS_URL_REGEX = Regex(
        """(?i)\burl\(\s*(?:"([^"]*)"|'([^']*)'|([^)\s"']+))\s*\)""",
    )

    private val NUMERIC_ENTITY_REGEX = Regex("""&#([xX][0-9a-fA-F]+|[0-9]+);""")

    private val NAMED_ENTITIES = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "ensp" to " ",
        "emsp" to " ",
        "thinsp" to " ",
        "mdash" to "—",
        "ndash" to "–",
        "hellip" to "…",
        "lsquo" to "‘",
        "rsquo" to "’",
        "ldquo" to "“",
        "rdquo" to "”",
        "bull" to "•",
        "middot" to "·",
        "copy" to "©",
        "reg" to "®",
        "trade" to "™",
        "pound" to "£",
        "euro" to "€",
        "yen" to "¥",
        "times" to "×",
        "divide" to "÷",
        "minus" to "−",
    )

    /**
     * Sanitizes [html] into structured plain text and collects all external image URLs.
     */
    fun sanitize(html: String): SanitizedHtml {
        val remoteUrls = extractRemoteImageUrls(html)
        val text = htmlToStructuredText(html)
        return SanitizedHtml(plainText = text, remoteImageUrls = remoteUrls)
    }

    /**
     * Extracts distinct external `http://` / `https://` image URLs from [html]
     * without fetching anything. Ignores `cid:` inline images and `data:` URIs.
     */
    fun extractRemoteImageUrls(html: String): List<String> {
        if (html.isBlank()) return emptyList()
        val found = LinkedHashSet<String>()

        var i = 0
        val n = html.length
        while (i < n) {
            val lt = html.indexOf('<', i)
            if (lt < 0) break

            // Skip HTML comments.
            if (html.startsWith("<!--", lt)) {
                val endComment = html.indexOf("-->", lt + 4)
                i = if (endComment < 0) n else endComment + 3
                continue
            }

            val gt = findTagClose(html, lt + 1)
            if (gt < 0) break

            val rawTag = html.substring(lt + 1, gt).trim()
            if (rawTag.isNotEmpty() && !rawTag.startsWith("/") && !rawTag.startsWith("!")) {
                val tagName = readTagName(rawTag)
                val attrPortion = rawTag.substring(tagName.length)

                if (tagName == "style") {
                    val closeStyle = findClosingTag(html, "style", gt + 1)
                    val styleContent = if (closeStyle >= 0) html.substring(gt + 1, closeStyle) else ""
                    extractCssUrls(styleContent, found)
                    i = if (closeStyle >= 0) {
                        val closeGt = html.indexOf('>', closeStyle)
                        if (closeGt >= 0) closeGt + 1 else n
                    } else {
                        n
                    }
                    continue
                }

                val isImgLike = tagName == "img" ||
                    tagName == "source" ||
                    (tagName == "input" && attrPortion.contains("image", ignoreCase = true))

                for (m in IMG_SRC_ATTR.findAll(attrPortion)) {
                    val attrFull = m.value.lowercase()
                    if (!isImgLike && !attrFull.startsWith("background")) continue
                    val candidate = decodeEntities(
                        (m.groups[1]?.value ?: m.groups[2]?.value ?: m.groups[3]?.value).orEmpty().trim(),
                    )
                    if (isRemoteHttpUrl(candidate)) {
                        found.add(candidate)
                    }
                }

                if (tagName == "img" || tagName == "source") {
                    for (m in SRCSET_ATTR.findAll(attrPortion)) {
                        val rawSrcset = decodeEntities(
                            (m.groups[1]?.value ?: m.groups[2]?.value ?: m.groups[3]?.value).orEmpty(),
                        )
                        for (candidate in parseSrcsetUrls(rawSrcset)) {
                            if (isRemoteHttpUrl(candidate)) {
                                found.add(candidate)
                            }
                        }
                    }
                }

                if (tagName == "video") {
                    for (m in POSTER_ATTR.findAll(attrPortion)) {
                        val candidate = decodeEntities(
                            (m.groups[1]?.value ?: m.groups[2]?.value ?: m.groups[3]?.value).orEmpty().trim(),
                        )
                        if (isRemoteHttpUrl(candidate)) {
                            found.add(candidate)
                        }
                    }
                }

                // Scan inline style="...url(...)..." on every tag.
                for (styleMatch in STYLE_ATTR.findAll(attrPortion)) {
                    val styleValue = (styleMatch.groups[1]?.value ?: styleMatch.groups[2]?.value).orEmpty()
                    extractCssUrls(styleValue, found)
                }
            }

            i = gt + 1
        }
        return found.toList()
    }

    private fun extractCssUrls(css: String, found: LinkedHashSet<String>) {
        for (m in CSS_URL_REGEX.findAll(css)) {
            val candidate = decodeEntities(
                (m.groups[1]?.value ?: m.groups[2]?.value ?: m.groups[3]?.value).orEmpty().trim(),
            )
            if (isRemoteHttpUrl(candidate)) {
                found.add(candidate)
            }
        }
    }

    /**
     * Parses HTML `srcset` image candidate URLs per WHATWG HTML parsing rules, preserving
     * commas embedded inside URLs (such as CDN resize paths).
     */
    private fun parseSrcsetUrls(srcset: String): List<String> {
        val urls = ArrayList<String>()
        var pos = 0
        val len = srcset.length
        while (pos < len) {
            while (pos < len && (srcset[pos].isWhitespace() || srcset[pos] == ',')) pos++
            if (pos >= len) break
            val urlStart = pos
            while (pos < len && !srcset[pos].isWhitespace()) pos++
            var rawUrl = srcset.substring(urlStart, pos)
            if (rawUrl.endsWith(",")) {
                rawUrl = rawUrl.trimEnd(',')
                if (rawUrl.isNotEmpty()) urls.add(rawUrl)
                continue
            }
            if (rawUrl.isNotEmpty()) urls.add(rawUrl)
            // Skip optional width/pixel-density descriptor up to the next candidate comma.
            var parenDepth = 0
            while (pos < len) {
                val ch = srcset[pos]
                if (ch == '(') {
                    parenDepth++
                } else if (ch == ')' && parenDepth > 0) {
                    parenDepth--
                } else if (ch == ',' && parenDepth == 0) {
                    pos++
                    break
                }
                pos++
            }
        }
        return urls
    }

    private fun isRemoteHttpUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    /**
     * Converts [html] into structured plain text while stripping executable/non-content blocks.
     */
    fun htmlToStructuredText(html: String): String {
        if (html.isBlank()) return ""
        val out = StringBuilder(html.length)
        var i = 0
        val n = html.length
        var inPre = false
        var olDepth = 0
        var olCounter = 0

        while (i < n) {
            val lt = html.indexOf('<', i)
            if (lt < 0) {
                appendTextChunk(out, html.substring(i), inPre)
                break
            }
            if (lt > i) {
                appendTextChunk(out, html.substring(i, lt), inPre)
            }

            if (html.startsWith("<!--", lt)) {
                val endComment = html.indexOf("-->", lt + 4)
                i = if (endComment < 0) n else endComment + 3
                continue
            }

            val gt = findTagClose(html, lt + 1)
            if (gt < 0) break

            val rawTag = html.substring(lt + 1, gt).trim()
            if (rawTag.isEmpty() || rawTag.startsWith("!")) {
                i = gt + 1
                continue
            }

            val isClosing = rawTag.startsWith("/")
            val nameSource = if (isClosing) rawTag.substring(1).trimStart() else rawTag
            val tagName = readTagName(nameSource)

            if (!isClosing && tagName in STRIP_BLOCK_TAGS) {
                val closeIdx = findClosingTag(html, tagName, gt + 1)
                if (closeIdx >= 0) {
                    val closeGt = html.indexOf('>', closeIdx)
                    i = if (closeGt >= 0) closeGt + 1 else n
                } else {
                    i = n
                }
                continue
            }

            when {
                !isClosing && tagName == "br" -> out.append('\n')
                !isClosing && tagName == "hr" -> out.append("\n\n")
                !isClosing && tagName == "ol" -> {
                    olDepth++
                    olCounter = 0
                    out.append("\n\n")
                }
                isClosing && tagName == "ol" -> {
                    olDepth = (olDepth - 1).coerceAtLeast(0)
                    out.append("\n\n")
                }
                !isClosing && tagName == "ul" -> out.append("\n\n")
                !isClosing && tagName == "li" -> {
                    if (out.isNotEmpty() && !out.endsWith("\n")) out.append('\n')
                    if (olDepth > 0) {
                        olCounter++
                        out.append("$olCounter. ")
                    } else {
                        out.append("• ")
                    }
                }
                !isClosing && tagName == "pre" -> {
                    inPre = true
                    out.append("\n\n")
                }
                isClosing && tagName == "pre" -> {
                    inPre = false
                    out.append("\n\n")
                }
                isClosing && (tagName == "td" || tagName == "th") -> {
                    out.append("  ")
                }
                !isClosing && (tagName == "p" || tagName == "div" || tagName in setOf("h1", "h2", "h3", "h4", "h5", "h6")) -> {
                    if (out.isNotEmpty() && !out.endsWith("\n")) out.append('\n')
                }
                isClosing && tagName in DOUBLE_BREAK_CLOSE_TAGS -> {
                    out.append("\n\n")
                }
            }

            i = gt + 1
        }

        return normalizeWhitespace(out.toString())
    }

    private fun appendTextChunk(out: StringBuilder, rawChunk: String, preserveWhitespace: Boolean) {
        if (rawChunk.isEmpty()) return
        val decoded = decodeEntities(rawChunk)
        if (preserveWhitespace) {
            out.append(decoded)
            return
        }
        var lastWasSpace = out.isNotEmpty() && (out.last() == ' ' || out.last() == '\n')
        for (ch in decoded) {
            if (ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n') {
                if (!lastWasSpace) {
                    out.append(' ')
                    lastWasSpace = true
                }
            } else {
                out.append(ch)
                lastWasSpace = false
            }
        }
    }

    private fun normalizeWhitespace(text: String): String {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = StringBuilder(text.length)
        var consecutiveBlank = 0
        for (rawLine in lines) {
            val trimmed = rawLine.trimEnd().let { line ->
                // Strip leading spaces introduced by HTML indentation, preserving list/numbered prefixes.
                line.trimStart()
            }
            if (trimmed.isEmpty()) {
                if (out.isNotEmpty() && consecutiveBlank == 0) {
                    out.append("\n\n")
                    consecutiveBlank = 1
                }
            } else {
                if (out.isNotEmpty() && consecutiveBlank == 0) {
                    out.append('\n')
                }
                out.append(trimmed)
                consecutiveBlank = 0
            }
        }
        return out.toString().trim()
    }

    /**
     * Decodes named and numeric HTML character entities.
     */
    fun decodeEntities(input: String): String {
        if (!input.contains('&')) return input
        val sb = StringBuilder(input.length)
        var i = 0
        val n = input.length
        while (i < n) {
            val amp = input.indexOf('&', i)
            if (amp < 0) {
                sb.append(input, i, n)
                break
            }
            sb.append(input, i, amp)
            val semi = input.indexOf(';', amp + 1)
            if (semi < 0 || semi - amp > 12) {
                sb.append('&')
                i = amp + 1
                continue
            }
            val token = input.substring(amp + 1, semi)
            val replacement = if (token.startsWith("#")) {
                decodeNumericEntity(token.substring(1))
            } else {
                NAMED_ENTITIES[token.lowercase()]
            }
            if (replacement != null) {
                sb.append(replacement)
                i = semi + 1
            } else {
                sb.append('&')
                i = amp + 1
            }
        }
        return sb.toString()
    }

    private fun decodeNumericEntity(num: String): String? {
        val codePoint = try {
            if (num.startsWith("x", ignoreCase = true)) {
                num.substring(1).toInt(16)
            } else {
                num.toInt(10)
            }
        } catch (_: NumberFormatException) {
            return null
        }
        if (codePoint <= 0 || codePoint > Character.MAX_CODE_POINT) return null
        return String(Character.toChars(codePoint))
    }

    private fun findTagClose(html: String, start: Int): Int {
        var quote: Char? = null
        var i = start
        val n = html.length
        while (i < n) {
            val ch = html[i]
            if (quote != null) {
                if (ch == quote) quote = null
            } else {
                if (ch == '"' || ch == '\'') {
                    quote = ch
                } else if (ch == '>') {
                    return i
                }
            }
            i++
        }
        return -1
    }

    private fun readTagName(rawTag: String): String {
        var end = 0
        while (end < rawTag.length) {
            val ch = rawTag[end]
            if (ch.isLetterOrDigit() || ch == ':' || ch == '-') {
                end++
            } else {
                break
            }
        }
        return rawTag.substring(0, end).lowercase()
    }

    private fun findClosingTag(html: String, tagName: String, fromIndex: Int): Int {
        val target = "</$tagName"
        var idx = html.indexOf(target, fromIndex, ignoreCase = true)
        while (idx >= 0) {
            val after = idx + target.length
            if (after >= html.length || html[after].isWhitespace() || html[after] == '>') {
                return idx
            }
            idx = html.indexOf(target, after, ignoreCase = true)
        }
        return -1
    }
}
