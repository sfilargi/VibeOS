/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import java.io.Reader
import java.io.StringReader

/**
 * F-Droid Index v2 streaming parser, version selector, deterministic A-to-Z search, and
 * permission-delta update policy evaluator.
 */
object FDroidIndexV2Parser {

    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val MULTI_SPACE_REGEX = Regex("[ \\t\\x0B\\f\\r]+")
    private val MULTI_NEWLINE_REGEX = Regex("\\n{3,}")

    /** Parses `entry.json` extracted from a verified `entry.jar`. */
    fun parseEntryJson(jsonText: String): FDroidEntry {
        val root = JsonParser.parseObject(jsonText)
        val timestamp = root.longValue("timestamp")
            ?: throw IllegalArgumentException("entry.json missing timestamp")
        val version = root.longValue("version") ?: 0L
        val maxAge = root.longValue("maxAge")?.toInt() ?: 0
        val indexObj = root.objectValue("index")
            ?: throw IllegalArgumentException("entry.json missing index object")
        val name = indexObj.stringValue("name")
            ?: throw IllegalArgumentException("entry.json missing index.name")
        val sha256 = indexObj.stringValue("sha256")
            ?: throw IllegalArgumentException("entry.json missing index.sha256")
        val size = indexObj.longValue("size") ?: 0L
        val numPackages = indexObj.longValue("numPackages")?.toInt() ?: 0
        return FDroidEntry(
            timestamp = timestamp,
            version = version,
            maxAge = maxAge,
            indexName = name,
            indexSha256 = FDroidSignatureVerifier.normalizeHex(sha256),
            indexSize = size,
            numPackages = numPackages,
        )
    }

    /** Parses a verified F-Droid `index-v2.json` document from a [String]. */
    fun parseIndexV2(
        jsonText: String,
        preferredLocales: List<String> = DEFAULT_LOCALES,
        repoId: String = "",
        repoDisplayName: String = "",
    ): FDroidIndex = parseIndexV2(StringReader(jsonText), preferredLocales, repoId, repoDisplayName)

    /**
     * Streams a verified F-Droid `index-v2.json` document from [reader] without materializing
     * an intermediate DOM, discarding unused fields (screenshots, icons, unused locales, etc.)
     * in O(1) memory.
     */
    fun parseIndexV2(
        reader: Reader,
        preferredLocales: List<String> = DEFAULT_LOCALES,
        repoId: String = "",
        repoDisplayName: String = "",
    ): FDroidIndex {
        val json = JsonStreamReader(reader)
        if (json.peek() != JsonStreamReader.Token.BEGIN_OBJECT) {
            throw JsonParser.JsonParseException("Expected JSON object at root")
        }
        var hasRepo = false
        var repoName = repoDisplayName
        var repoAddress = ""
        var timestamp = 0L
        val parsedPackages = LinkedHashMap<String, FDroidPackage>()

        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "repo" -> {
                    if (json.peek() == JsonStreamReader.Token.BEGIN_OBJECT) {
                        hasRepo = true
                        json.beginObject()
                        while (json.hasNext()) {
                            when (json.nextName()) {
                                "name" -> {
                                    readLocalizedString(json, preferredLocales)?.let { repoName = it }
                                }
                                "address" -> {
                                    if (json.peek() == JsonStreamReader.Token.STRING) {
                                        repoAddress = json.nextString().trimEnd('/')
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "timestamp" -> {
                                    if (json.peek() == JsonStreamReader.Token.NUMBER) {
                                        timestamp = json.nextLong()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                else -> json.skipValue()
                            }
                        }
                        json.endObject()
                    } else {
                        json.skipValue()
                    }
                }
                "packages" -> {
                    if (json.peek() == JsonStreamReader.Token.BEGIN_OBJECT) {
                        json.beginObject()
                        while (json.hasNext()) {
                            val pkgName = json.nextName()
                            if (json.peek() == JsonStreamReader.Token.BEGIN_OBJECT) {
                                parsedPackages[pkgName] = readPackage(
                                    json = json,
                                    pkgName = pkgName,
                                    preferredLocales = preferredLocales,
                                    repoId = repoId,
                                    repoDisplayName = repoDisplayName.ifBlank { repoName },
                                )
                            } else {
                                json.skipValue()
                            }
                        }
                        json.endObject()
                    } else {
                        json.skipValue()
                    }
                }
                else -> json.skipValue()
            }
        }
        json.endObject()
        json.expectEof()

        if (!hasRepo) {
            throw IllegalArgumentException("index-v2.json missing repo object")
        }
        return FDroidIndex(
            repoName = repoName,
            repoAddress = repoAddress,
            timestamp = timestamp,
            packages = parsedPackages,
            repoId = repoId,
        )
    }

    /**
     * Selects the highest compatible version for [sdkInt] and [supportedAbis].
     * Every selectable version must carry a valid 64-hex signer SHA-256. When
     * [requiredSignerSha256] is non-null (e.g. updating an installed app), it must be a valid
     * 64-hex SHA-256 and only versions signed by that exact certificate are considered.
     */
    fun selectBestVersion(
        pkg: FDroidPackage,
        supportedAbis: List<String>,
        sdkInt: Int,
        requiredSignerSha256: String? = null,
    ): FDroidVersion? {
        val normSigner = if (requiredSignerSha256 != null) {
            val norm = FDroidSignatureVerifier.normalizeHex(requiredSignerSha256)
            if (!FDroidSignatureVerifier.isValidSha256Hex(norm)) return null
            norm
        } else {
            null
        }
        val compatible = pkg.versions.filter { v ->
            val sdkOk = v.minSdkVersion <= sdkInt && (v.maxSdkVersion == null || sdkInt <= v.maxSdkVersion)
            val abiOk = v.nativeCode.isEmpty() || v.nativeCode.any { it in supportedAbis }
            val versionSigner = FDroidSignatureVerifier.normalizeHex(v.signerSha256)
            val signerOk = FDroidSignatureVerifier.isValidSha256Hex(versionSigner) &&
                (normSigner == null || FDroidSignatureVerifier.constantTimeEquals(versionSigner, normSigner))
            sdkOk && abiOk && signerOk
        }
        return compatible.maxWithOrNull(
            compareBy<FDroidVersion> { it.versionCode }
                .thenByDescending { bestAbiRank(it.nativeCode, supportedAbis) },
        )
    }

    /**
     * Searches the verified store catalog by substring match, ordered strictly by name A to Z.
     * No ranking, no popularity boost, no fuzzy guessing.
     */
    fun searchCatalog(index: FDroidIndex, query: String): List<FDroidPackage> =
        searchPackages(index.packages.values, query)

    /**
     * Searches a merged package collection by substring match, ordered strictly by name A to Z.
     */
    fun searchPackages(packages: Collection<FDroidPackage>, query: String): List<FDroidPackage> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        return packages
            .filter { pkg ->
                pkg.name.lowercase().contains(needle) ||
                    pkg.summary.lowercase().contains(needle) ||
                    pkg.packageName.lowercase().contains(needle)
            }
            .sortedWith(compareBy<FDroidPackage> { it.name.lowercase() }.thenBy { it.packageName })
    }

    /**
     * Evaluates whether [catalogPackage] has a valid update for an installed app and classifies
     * whether it asks for any new reach category (which always holds automatic updates).
     */
    fun evaluateUpdate(
        installedPackageName: String,
        installedDisplayName: String,
        installedVersionCode: Long,
        installedVersionName: String,
        installedSignerSha256: String,
        installedReach: Collection<ReachKind>,
        catalogPackage: FDroidPackage,
        supportedAbis: List<String>,
        sdkInt: Int,
        repoId: String = catalogPackage.repoId,
        repoDisplayName: String = catalogPackage.repoDisplayName,
    ): UpdateCandidate? {
        val best = selectBestVersion(
            pkg = catalogPackage,
            supportedAbis = supportedAbis,
            sdkInt = sdkInt,
            requiredSignerSha256 = installedSignerSha256,
        ) ?: return null
        if (best.versionCode <= installedVersionCode) return null

        val installedSet = installedReach.toSet()
        val targetReach = best.reachKinds
        val newReach = targetReach.filter { it !in installedSet }

        return UpdateCandidate(
            packageName = installedPackageName,
            name = catalogPackage.name.ifBlank { installedDisplayName },
            fromVersionName = installedVersionName,
            toVersionName = best.versionName,
            toVersionCode = best.versionCode,
            downloadSizeBytes = best.sizeBytes,
            apkName = best.apkName,
            sha256 = best.sha256,
            signerSha256 = best.signerSha256,
            newReach = newReach,
            allTargetReach = targetReach,
            repoId = repoId,
            repoDisplayName = repoDisplayName,
        )
    }

    private fun readPackage(
        json: JsonStreamReader,
        pkgName: String,
        preferredLocales: List<String>,
        repoId: String = "",
        repoDisplayName: String = "",
    ): FDroidPackage {
        var displayName = pkgName
        var summary = ""
        var rawDescription = ""
        var authorName = ""
        var authorEmail = ""
        var license = ""
        var added = 0L
        var lastUpdated = 0L
        var antiFeatures: List<String> = emptyList()
        val versions = ArrayList<FDroidVersion>()

        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "metadata" -> {
                    if (json.peek() == JsonStreamReader.Token.BEGIN_OBJECT) {
                        json.beginObject()
                        while (json.hasNext()) {
                            when (json.nextName()) {
                                "name" -> {
                                    readLocalizedString(json, preferredLocales)
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let { displayName = it }
                                }
                                "summary" -> {
                                    summary = readLocalizedString(json, preferredLocales)?.trim().orEmpty()
                                }
                                "description" -> {
                                    rawDescription = readLocalizedString(json, preferredLocales).orEmpty()
                                }
                                "authorName" -> {
                                    if (json.peek() == JsonStreamReader.Token.STRING) {
                                        authorName = json.nextString().trim()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "authorEmail" -> {
                                    if (json.peek() == JsonStreamReader.Token.STRING) {
                                        authorEmail = json.nextString().trim()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "license" -> {
                                    if (json.peek() == JsonStreamReader.Token.STRING) {
                                        license = json.nextString().trim()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "added" -> {
                                    if (json.peek() == JsonStreamReader.Token.NUMBER) {
                                        added = json.nextLong()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "lastUpdated" -> {
                                    if (json.peek() == JsonStreamReader.Token.NUMBER) {
                                        lastUpdated = json.nextLong()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "antiFeatures" -> {
                                    if (json.peek() == JsonStreamReader.Token.BEGIN_OBJECT) {
                                        val keys = ArrayList<String>()
                                        json.beginObject()
                                        while (json.hasNext()) {
                                            keys.add(json.nextName())
                                            json.skipValue()
                                        }
                                        json.endObject()
                                        keys.sort()
                                        antiFeatures = keys
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                else -> json.skipValue()
                            }
                        }
                        json.endObject()
                    } else {
                        json.skipValue()
                    }
                }
                "versions" -> {
                    if (json.peek() == JsonStreamReader.Token.BEGIN_OBJECT) {
                        json.beginObject()
                        while (json.hasNext()) {
                            json.nextName() // version key (hash)
                            if (json.peek() == JsonStreamReader.Token.BEGIN_OBJECT) {
                                readVersion(json, preferredLocales)?.let { versions.add(it) }
                            } else {
                                json.skipValue()
                            }
                        }
                        json.endObject()
                    } else {
                        json.skipValue()
                    }
                }
                else -> json.skipValue()
            }
        }
        json.endObject()

        versions.sortByDescending { it.versionCode }
        val description = cleanDescription(rawDescription).ifBlank { summary }
        val resolvedAuthor = authorName.ifBlank { authorEmail }.ifBlank { "Unknown" }

        return FDroidPackage(
            packageName = pkgName,
            name = displayName,
            summary = summary,
            description = description,
            authorName = resolvedAuthor,
            license = license,
            antiFeatures = antiFeatures,
            versions = versions,
            addedMillis = added,
            lastUpdatedMillis = lastUpdated,
            repoId = repoId,
            repoDisplayName = repoDisplayName,
        )
    }

    private fun readVersion(
        json: JsonStreamReader,
        preferredLocales: List<String>,
    ): FDroidVersion? {
        var apkName: String? = null
        var sha256: String? = null
        var sizeBytes = 0L
        var versionCode: Long? = null
        var versionName: String? = null
        var minSdk = 1
        var maxSdk: Int? = null
        var targetSdk: Int? = null
        var nativeCode: List<String> = emptyList()
        var signerSha256 = ""
        var usesPermissions: List<String> = emptyList()
        var added = 0L
        var whatsNew = ""

        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "file" -> {
                    if (json.peek() == JsonStreamReader.Token.BEGIN_OBJECT) {
                        json.beginObject()
                        while (json.hasNext()) {
                            when (json.nextName()) {
                                "name" -> {
                                    if (json.peek() == JsonStreamReader.Token.STRING) {
                                        apkName = json.nextString().takeIf { it.isNotBlank() }
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "sha256" -> {
                                    if (json.peek() == JsonStreamReader.Token.STRING) {
                                        val norm = FDroidSignatureVerifier.normalizeHex(json.nextString())
                                        if (FDroidSignatureVerifier.isValidSha256Hex(norm)) {
                                            sha256 = norm
                                        }
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "size" -> {
                                    if (json.peek() == JsonStreamReader.Token.NUMBER) {
                                        sizeBytes = json.nextLong()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                else -> json.skipValue()
                            }
                        }
                        json.endObject()
                    } else {
                        json.skipValue()
                    }
                }
                "manifest" -> {
                    if (json.peek() == JsonStreamReader.Token.BEGIN_OBJECT) {
                        json.beginObject()
                        while (json.hasNext()) {
                            when (json.nextName()) {
                                "versionCode" -> {
                                    if (json.peek() == JsonStreamReader.Token.NUMBER) {
                                        versionCode = json.nextLong()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "versionName" -> {
                                    if (json.peek() == JsonStreamReader.Token.STRING) {
                                        versionName = json.nextString()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "usesSdk" -> {
                                    if (json.peek() == JsonStreamReader.Token.BEGIN_OBJECT) {
                                        json.beginObject()
                                        while (json.hasNext()) {
                                            when (json.nextName()) {
                                                "minSdkVersion" -> {
                                                    if (json.peek() == JsonStreamReader.Token.NUMBER) {
                                                        minSdk = json.nextLong().toInt()
                                                    } else {
                                                        json.skipValue()
                                                    }
                                                }
                                                "targetSdkVersion" -> {
                                                    if (json.peek() == JsonStreamReader.Token.NUMBER) {
                                                        targetSdk = json.nextLong().toInt()
                                                    } else {
                                                        json.skipValue()
                                                    }
                                                }
                                                else -> json.skipValue()
                                            }
                                        }
                                        json.endObject()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "maxSdkVersion" -> {
                                    if (json.peek() == JsonStreamReader.Token.NUMBER) {
                                        maxSdk = json.nextLong().toInt()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "nativecode" -> {
                                    if (json.peek() == JsonStreamReader.Token.BEGIN_ARRAY) {
                                        val abis = ArrayList<String>()
                                        json.beginArray()
                                        while (json.hasNext()) {
                                            if (json.peek() == JsonStreamReader.Token.STRING) {
                                                abis.add(json.nextString())
                                            } else {
                                                json.skipValue()
                                            }
                                        }
                                        json.endArray()
                                        nativeCode = abis
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "signer" -> {
                                    if (json.peek() == JsonStreamReader.Token.BEGIN_OBJECT) {
                                        json.beginObject()
                                        while (json.hasNext()) {
                                            when (json.nextName()) {
                                                "sha256" -> {
                                                    if (json.peek() == JsonStreamReader.Token.BEGIN_ARRAY) {
                                                        json.beginArray()
                                                        while (json.hasNext()) {
                                                            if (json.peek() == JsonStreamReader.Token.STRING) {
                                                                val candidate = json.nextString()
                                                                if (signerSha256.isEmpty()) {
                                                                    signerSha256 = FDroidSignatureVerifier.normalizeHex(candidate)
                                                                }
                                                            } else {
                                                                json.skipValue()
                                                            }
                                                        }
                                                        json.endArray()
                                                    } else {
                                                        json.skipValue()
                                                    }
                                                }
                                                else -> json.skipValue()
                                            }
                                        }
                                        json.endObject()
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                "usesPermission" -> {
                                    if (json.peek() == JsonStreamReader.Token.BEGIN_ARRAY) {
                                        val perms = ArrayList<String>()
                                        json.beginArray()
                                        while (json.hasNext()) {
                                            when (json.peek()) {
                                                JsonStreamReader.Token.STRING -> perms.add(json.nextString())
                                                JsonStreamReader.Token.BEGIN_OBJECT -> {
                                                    json.beginObject()
                                                    while (json.hasNext()) {
                                                        if (json.nextName() == "name" &&
                                                            json.peek() == JsonStreamReader.Token.STRING
                                                        ) {
                                                            perms.add(json.nextString())
                                                        } else {
                                                            json.skipValue()
                                                        }
                                                    }
                                                    json.endObject()
                                                }
                                                else -> json.skipValue()
                                            }
                                        }
                                        json.endArray()
                                        usesPermissions = perms
                                    } else {
                                        json.skipValue()
                                    }
                                }
                                else -> json.skipValue()
                            }
                        }
                        json.endObject()
                    } else {
                        json.skipValue()
                    }
                }
                "added" -> {
                    if (json.peek() == JsonStreamReader.Token.NUMBER) {
                        added = json.nextLong()
                    } else {
                        json.skipValue()
                    }
                }
                "whatsNew" -> {
                    whatsNew = readLocalizedString(json, preferredLocales)?.trim().orEmpty()
                }
                else -> json.skipValue()
            }
        }
        json.endObject()

        val validApk = apkName ?: return null
        val validSha = sha256 ?: return null
        val validVc = versionCode ?: return null

        return FDroidVersion(
            versionCode = validVc,
            versionName = versionName ?: validVc.toString(),
            apkName = validApk,
            sha256 = validSha,
            sizeBytes = sizeBytes,
            minSdkVersion = minSdk,
            maxSdkVersion = maxSdk,
            nativeCode = nativeCode,
            signerSha256 = signerSha256,
            usesPermissions = usesPermissions,
            addedMillis = added,
            whatsNew = whatsNew,
            targetSdkVersion = targetSdk,
        )
    }

    /**
     * Reads either a plain JSON string or a locale map (`{"en-GB": "...", "de": "..."}`), retaining
     * only the highest-priority non-blank locale string and discarding all other locales immediately.
     */
    private fun readLocalizedString(
        json: JsonStreamReader,
        preferredLocales: List<String>,
    ): String? {
        return when (json.peek()) {
            JsonStreamReader.Token.STRING -> json.nextString()
            JsonStreamReader.Token.BEGIN_OBJECT -> {
                var bestRank = Int.MAX_VALUE
                var bestValue: String? = null
                var fallbackValue: String? = null
                json.beginObject()
                while (json.hasNext()) {
                    val locale = json.nextName()
                    if (json.peek() == JsonStreamReader.Token.STRING) {
                        val rank = preferredLocales.indexOf(locale)
                        val shouldKeep = (rank in 0 until bestRank) || (bestValue == null && fallbackValue == null)
                        if (shouldKeep) {
                            val v = json.nextString()
                            if (v.isNotBlank()) {
                                if (rank in 0 until bestRank) {
                                    bestRank = rank
                                    bestValue = v
                                } else if (fallbackValue == null) {
                                    fallbackValue = v
                                }
                            }
                        } else {
                            json.skipValue()
                        }
                    } else {
                        json.skipValue()
                    }
                }
                json.endObject()
                bestValue ?: fallbackValue
            }
            else -> {
                json.skipValue()
                null
            }
        }
    }

    private fun bestAbiRank(nativeCode: List<String>, supportedAbis: List<String>): Int {
        if (nativeCode.isEmpty()) return supportedAbis.size
        var best = Int.MAX_VALUE
        for (abi in nativeCode) {
            val idx = supportedAbis.indexOf(abi)
            if (idx in 0 until best) best = idx
        }
        return best
    }

    private fun cleanDescription(raw: String): String {
        if (raw.isBlank()) return ""
        val withBreaks = raw
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p>"), "\n\n")
        val stripped = HTML_TAG_REGEX.replace(withBreaks, "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
        return MULTI_NEWLINE_REGEX.replace(
            MULTI_SPACE_REGEX.replace(stripped, " ").trim(),
            "\n\n",
        )
    }

    private val DEFAULT_LOCALES = listOf("en-GB", "en-US", "en")

    private fun Map<String, Any?>.stringValue(key: String): String? = this[key] as? String

    private fun Map<String, Any?>.longValue(key: String): Long? = (this[key] as? Number)?.toLong()

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.objectValue(key: String): Map<String, Any?>? =
        this[key] as? Map<String, Any?>
}
