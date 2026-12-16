/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

/**
 * F-Droid Index v2 parser, version selector, deterministic A-to-Z search, and permission-delta
 * update policy evaluator.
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

    /** Parses a verified F-Droid `index-v2.json` document. */
    fun parseIndexV2(jsonText: String, preferredLocales: List<String> = DEFAULT_LOCALES): FDroidIndex {
        val root = JsonParser.parseObject(jsonText)
        val repoObj = root.objectValue("repo")
            ?: throw IllegalArgumentException("index-v2.json missing repo object")
        val repoName = localizedString(repoObj["name"], preferredLocales) ?: "F-Droid"
        val repoAddress = repoObj.stringValue("address")?.trimEnd('/')
            ?: FDroidRepoConfig.DEFAULT_REPO_URL
        val timestamp = repoObj.longValue("timestamp") ?: 0L

        val packagesObj = root.objectValue("packages") ?: emptyMap()
        val parsedPackages = LinkedHashMap<String, FDroidPackage>(packagesObj.size)

        for ((pkgName, rawPkg) in packagesObj) {
            val pkgMap = rawPkg as? Map<*, *> ?: continue
            @Suppress("UNCHECKED_CAST")
            val typedPkg = pkgMap as Map<String, Any?>
            val meta = typedPkg.objectValue("metadata") ?: emptyMap()
            val versionsObj = typedPkg.objectValue("versions") ?: emptyMap()

            val displayName = localizedString(meta["name"], preferredLocales)
                ?.takeIf { it.isNotBlank() } ?: pkgName
            val summary = localizedString(meta["summary"], preferredLocales)?.trim().orEmpty()
            val rawDescription = localizedString(meta["description"], preferredLocales).orEmpty()
            val description = cleanDescription(rawDescription).ifBlank { summary }
            val authorName = meta.stringValue("authorName")?.trim().orEmpty()
                .ifBlank { meta.stringValue("authorEmail")?.trim().orEmpty() }
                .ifBlank { "Unknown" }
            val license = meta.stringValue("license")?.trim().orEmpty()
            val added = meta.longValue("added") ?: 0L
            val lastUpdated = meta.longValue("lastUpdated") ?: 0L
            val antiFeatures = meta.objectValue("antiFeatures")?.keys?.sorted().orEmpty()

            val versions = ArrayList<FDroidVersion>(versionsObj.size)
            for ((_, rawVer) in versionsObj) {
                val verMap = rawVer as? Map<*, *> ?: continue
                @Suppress("UNCHECKED_CAST")
                val typedVer = verMap as Map<String, Any?>
                val parsed = parseVersion(typedVer, preferredLocales) ?: continue
                versions.add(parsed)
            }
            versions.sortByDescending { it.versionCode }

            parsedPackages[pkgName] = FDroidPackage(
                packageName = pkgName,
                name = displayName,
                summary = summary,
                description = description,
                authorName = authorName,
                license = license,
                antiFeatures = antiFeatures,
                versions = versions,
                addedMillis = added,
                lastUpdatedMillis = lastUpdated,
            )
        }

        return FDroidIndex(
            repoName = repoName,
            repoAddress = repoAddress,
            timestamp = timestamp,
            packages = parsedPackages,
        )
    }

    /**
     * Selects the highest compatible version for [sdkInt] and [supportedAbis].
     * When [requiredSignerSha256] is non-blank (e.g. updating an installed app), only versions
     * signed by that exact certificate are considered.
     */
    fun selectBestVersion(
        pkg: FDroidPackage,
        supportedAbis: List<String>,
        sdkInt: Int,
        requiredSignerSha256: String? = null,
    ): FDroidVersion? {
        val normSigner = requiredSignerSha256?.takeIf { it.isNotBlank() }
            ?.let { FDroidSignatureVerifier.normalizeHex(it) }
        val compatible = pkg.versions.filter { v ->
            val sdkOk = v.minSdkVersion <= sdkInt && (v.maxSdkVersion == null || sdkInt <= v.maxSdkVersion)
            val abiOk = v.nativeCode.isEmpty() || v.nativeCode.any { it in supportedAbis }
            val signerOk = normSigner == null ||
                (v.signerSha256.isNotBlank() && FDroidSignatureVerifier.constantTimeEquals(v.signerSha256, normSigner))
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
    fun searchCatalog(index: FDroidIndex, query: String): List<FDroidPackage> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        return index.packages.values
            .filter { pkg ->
                pkg.name.lowercase().contains(needle) ||
                    pkg.summary.lowercase().contains(needle) ||
                    pkg.packageName.lowercase().contains(needle)
            }
            .sortedWith(compareBy<FDroidPackage> { it.name.lowercase() }.thenBy { it.packageName })
    }

    /**
     * Evaluates whether [candidate] is a valid update for an installed app and classifies whether
     * it asks for any new reach category (which always holds automatic updates).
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
        )
    }

    private fun parseVersion(
        ver: Map<String, Any?>,
        preferredLocales: List<String>,
    ): FDroidVersion? {
        val file = ver.objectValue("file") ?: return null
        val manifest = ver.objectValue("manifest") ?: return null
        val apkName = file.stringValue("name")?.takeIf { it.isNotBlank() } ?: return null
        val sha256 = file.stringValue("sha256")?.let { FDroidSignatureVerifier.normalizeHex(it) }
            ?.takeIf { it.length == 64 } ?: return null
        val sizeBytes = file.longValue("size") ?: 0L
        val versionCode = manifest.longValue("versionCode") ?: return null
        val versionName = manifest.stringValue("versionName") ?: versionCode.toString()

        val usesSdk = manifest.objectValue("usesSdk")
        val minSdk = usesSdk?.longValue("minSdkVersion")?.toInt() ?: 1
        val maxSdk = manifest.longValue("maxSdkVersion")?.toInt()

        val nativeCode = manifest.listValue("nativecode")
            ?.mapNotNull { it as? String }
            .orEmpty()

        val signerObj = manifest.objectValue("signer")
        val signerSha256 = signerObj?.listValue("sha256")
            ?.mapNotNull { it as? String }
            ?.firstOrNull()
            ?.let { FDroidSignatureVerifier.normalizeHex(it) }
            .orEmpty()

        val usesPermissions = manifest.listValue("usesPermission")
            ?.mapNotNull { item ->
                when (item) {
                    is Map<*, *> -> item["name"] as? String
                    is String -> item
                    else -> null
                }
            }
            .orEmpty()

        val added = ver.longValue("added") ?: 0L
        val whatsNew = localizedString(ver["whatsNew"], preferredLocales)?.trim().orEmpty()

        return FDroidVersion(
            versionCode = versionCode,
            versionName = versionName,
            apkName = apkName,
            sha256 = sha256,
            sizeBytes = sizeBytes,
            minSdkVersion = minSdk,
            maxSdkVersion = maxSdk,
            nativeCode = nativeCode,
            signerSha256 = signerSha256,
            usesPermissions = usesPermissions,
            addedMillis = added,
            whatsNew = whatsNew,
        )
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

    private fun localizedString(raw: Any?, preferredLocales: List<String>): String? {
        if (raw is String) return raw
        val map = raw as? Map<*, *> ?: return null
        for (locale in preferredLocales) {
            val v = map[locale] as? String
            if (!v.isNullOrBlank()) return v
        }
        for ((_, v) in map) {
            if (v is String && v.isNotBlank()) return v
        }
        return null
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

    private fun Map<String, Any?>.listValue(key: String): List<Any?>? = this[key] as? List<Any?>
}
