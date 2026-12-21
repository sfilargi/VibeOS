/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

/**
 * Multi-repository catalog merge and preferred-repository update resolver.
 *
 * Follows `f-droid/fdroidclient`'s multi-repository model:
 *  - `libs/database/src/main/java/org/fdroid/database/Repository.kt`: each repository has a pinned
 *    certificate fingerprint and a priority (`RepositoryPreferences.weight`).
 *  - `libs/database/src/main/java/org/fdroid/database/AppPrefs.kt` & `DbUpdateChecker.kt`:
 *    uninstalled packages take the higher-priority (preferred) repository; installed packages
 *    prefer the highest-priority repository whose version's signer matches the installed APK.
 *  - `libs/index/src/androidMain/kotlin/org/fdroid/UpdateChecker.kt`: `getUpdate(..., allowedSigners)`
 *    never offers an update whose signing certificate does not match the installed app.
 *
 * Two independent sources, never a fallback: one repository's APK is never substituted for another's.
 */
object StoreCatalogMerger {

    /** A catalog entry bound to the exact repository it came from. */
    data class ResolvedCatalogPackage(
        val repo: StoreRepoSpec,
        val pkg: FDroidPackage,
    )

    /** Result of resolving an installed app across all loaded repositories. */
    data class InstalledResolution(
        /** Highest-priority repository carrying a compatible version matching the installed signer. */
        val matchedEntry: ResolvedCatalogPackage?,
        /** Update offered strictly from [matchedEntry], or `null` if up to date or no signer match. */
        val update: UpdateCandidate?,
        /**
         * Repositories (in priority order) carrying a compatible version with a different signing
         * certificate when [matchedEntry] is `null`.
         */
        val signerMismatchRepos: List<String>,
        /**
         * Highest-priority catalog entry for display metadata (description, author, anti-features)
         * when the package exists in at least one loaded repository.
         */
        val metadataEntry: ResolvedCatalogPackage?,
    )

    /** Returns [repos] sorted highest priority first (ties preserve declaration order). */
    fun orderedRepos(repos: List<StoreRepoSpec>): List<StoreRepoSpec> =
        repos.sortedByDescending { it.priority }

    /** Tags an [FDroidIndex] and every [FDroidPackage] inside it with its owning [repo]. */
    fun tagIndex(index: FDroidIndex, repo: StoreRepoSpec): FDroidIndex {
        val taggedPackages = LinkedHashMap<String, FDroidPackage>(index.packages.size)
        for ((pkgName, pkg) in index.packages) {
            taggedPackages[pkgName] = pkg.copy(
                repoId = repo.id,
                repoDisplayName = repo.displayName,
            )
        }
        return index.copy(
            repoId = repo.id,
            packages = taggedPackages,
        )
    }

    /**
     * Merges all loaded repository catalogs into a single package map for browsing/search:
     *  - For not-installed packages present in multiple repositories, the higher-priority
     *    repository's entry wins.
     *  - For installed packages whose signing certificate matched a specific repository in
     *    [installedMatchedRepoByPkg], that matching repository's entry is used so search and
     *    detail screens remain consistent.
     */
    fun mergeCatalog(
        repos: List<StoreRepoSpec>,
        indexesByRepoId: Map<String, FDroidIndex>,
        installedMatchedRepoByPkg: Map<String, String> = emptyMap(),
    ): Map<String, ResolvedCatalogPackage> {
        val ordered = orderedRepos(repos)
        val reposById = ordered.associateBy { it.id }
        val merged = LinkedHashMap<String, ResolvedCatalogPackage>()

        for (repo in ordered) {
            val idx = indexesByRepoId[repo.id] ?: continue
            for ((pkgName, pkg) in idx.packages) {
                if (pkgName !in merged) {
                    merged[pkgName] = ResolvedCatalogPackage(
                        repo = repo,
                        pkg = pkg.copy(repoId = repo.id, repoDisplayName = repo.displayName),
                    )
                }
            }
        }

        // For installed packages matched to a specific lower-priority repo by signer, prefer that
        // repo's metadata entry over a higher-priority repo with an incompatible signer.
        for ((pkgName, matchedRepoId) in installedMatchedRepoByPkg) {
            val repo = reposById[matchedRepoId] ?: continue
            val pkg = indexesByRepoId[matchedRepoId]?.packages?.get(pkgName) ?: continue
            merged[pkgName] = ResolvedCatalogPackage(
                repo = repo,
                pkg = pkg.copy(repoId = repo.id, repoDisplayName = repo.displayName),
            )
        }

        return merged
    }

    /**
     * Resolves a not-installed package for detail display or fresh installation.
     * Picks the highest-priority loaded repository containing [packageName] and selects its best
     * compatible version without ever substituting another repository's APK.
     */
    fun resolveForInstall(
        packageName: String,
        repos: List<StoreRepoSpec>,
        indexesByRepoId: Map<String, FDroidIndex>,
        supportedAbis: List<String>,
        sdkInt: Int,
    ): Pair<ResolvedCatalogPackage, FDroidVersion>? {
        for (repo in orderedRepos(repos)) {
            val pkg = indexesByRepoId[repo.id]?.packages?.get(packageName) ?: continue
            val tagged = pkg.copy(repoId = repo.id, repoDisplayName = repo.displayName)
            val best = FDroidIndexV2Parser.selectBestVersion(
                pkg = tagged,
                supportedAbis = supportedAbis,
                sdkInt = sdkInt,
            ) ?: return null
            return ResolvedCatalogPackage(repo, tagged) to best
        }
        return null
    }

    /**
     * Resolves an installed package across all loaded repositories:
     *  - Checks repositories in descending priority order for a compatible version whose per-version
     *    `signer` matches [installedSignerSha256].
     *  - If multiple repositories match, the higher-priority repository wins.
     *  - If none matches, returns no update and lists the repositories that carry compatible
     *    versions signed by a different certificate so the detail screen can explain plainly.
     */
    fun resolveInstalled(
        installedPackageName: String,
        installedDisplayName: String,
        installedVersionCode: Long,
        installedVersionName: String,
        installedSignerSha256: String,
        installedReach: Collection<ReachKind>,
        repos: List<StoreRepoSpec>,
        indexesByRepoId: Map<String, FDroidIndex>,
        supportedAbis: List<String>,
        sdkInt: Int,
    ): InstalledResolution {
        val candidates = ArrayList<ResolvedCatalogPackage>()
        for (repo in orderedRepos(repos)) {
            val pkg = indexesByRepoId[repo.id]?.packages?.get(installedPackageName) ?: continue
            val tagged = pkg.copy(repoId = repo.id, repoDisplayName = repo.displayName)
            candidates.add(ResolvedCatalogPackage(repo, tagged))
        }
        if (candidates.isEmpty()) {
            return InstalledResolution(
                matchedEntry = null,
                update = null,
                signerMismatchRepos = emptyList(),
                metadataEntry = null,
            )
        }

        for (entry in candidates) {
            val bestMatching = FDroidIndexV2Parser.selectBestVersion(
                pkg = entry.pkg,
                supportedAbis = supportedAbis,
                sdkInt = sdkInt,
                requiredSignerSha256 = installedSignerSha256,
            )
            if (bestMatching != null) {
                val update = FDroidIndexV2Parser.evaluateUpdate(
                    installedPackageName = installedPackageName,
                    installedDisplayName = installedDisplayName,
                    installedVersionCode = installedVersionCode,
                    installedVersionName = installedVersionName,
                    installedSignerSha256 = installedSignerSha256,
                    installedReach = installedReach,
                    catalogPackage = entry.pkg,
                    supportedAbis = supportedAbis,
                    sdkInt = sdkInt,
                    repoId = entry.repo.id,
                    repoDisplayName = entry.repo.displayName,
                )
                return InstalledResolution(
                    matchedEntry = entry,
                    update = update,
                    signerMismatchRepos = emptyList(),
                    metadataEntry = entry,
                )
            }
        }

        val mismatchRepos = candidates.mapNotNull { entry ->
            val anyCompatible = FDroidIndexV2Parser.selectBestVersion(
                pkg = entry.pkg,
                supportedAbis = supportedAbis,
                sdkInt = sdkInt,
                requiredSignerSha256 = null,
            )
            if (anyCompatible != null) entry.repo.displayName else null
        }
        return InstalledResolution(
            matchedEntry = null,
            update = null,
            signerMismatchRepos = mismatchRepos,
            metadataEntry = candidates.first(),
        )
    }
}
