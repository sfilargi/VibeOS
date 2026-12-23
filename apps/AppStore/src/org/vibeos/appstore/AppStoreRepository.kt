/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Immutable snapshot of the store's state observed by the Compose screens. */
data class AppStoreUiState(
    val installedApps: List<InstalledAppRecord> = emptyList(),
    val updates: List<UpdateCandidate> = emptyList(),
    val deletedApps: List<DeletedAppRecord> = emptyList(),
    val automaticUpdates: Boolean = false,
    val lastCheckedMillis: Long? = null,
    val isRefreshing: Boolean = false,
    val indexLoaded: Boolean = false,
    val catalogRevision: Int = 0,
    val activeProgress: Map<String, InstallProgress> = emptyMap(),
    val pendingPreInstallReach: Map<String, Map<ReachKind, Boolean>> = emptyMap(),
    val errorByPackage: Map<String, String> = emptyMap(),
    val repoErrors: Map<String, String> = emptyMap(),
) {
    /** Per-repository plain-word error messages in repository priority order. */
    val repoErrorMessages: List<String>
        get() = repoErrors.values.filter { it.isNotBlank() }

    /** Combined plain-word error text across unreachable/unverified repositories, or `null`. */
    val indexError: String?
        get() = repoErrorMessages.takeIf { it.isNotEmpty() }?.joinToString("\n")
}

/**
 * Coordinates multi-repository F-Droid Index v2 catalog refresh (StavStore + F-Droid), merged
 * A-to-Z search, pre-/post-install reach toggles, `Install` / `Stop` / `Update` / `Update all`,
 * 1-step soft `Delete`, `Put back`, and 2-step `Erase`.
 */
class AppStoreRepository(
    private val cacheDir: File,
    private val db: AppStoreDatabaseHelper,
    private val networkClient: StoreNetworkClient,
    private val packageController: PackageController,
    private val reachController: ReachController,
    private val syncNightlyJob: (Boolean) -> Unit = {},
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val repos: List<StoreRepoSpec> = FDroidRepoConfig.DEFAULT_REPOS,
) {
    private val orderedRepos: List<StoreRepoSpec> = StoreCatalogMerger.orderedRepos(repos)
    private val _state = MutableStateFlow(AppStoreUiState())
    val state: StateFlow<AppStoreUiState> = _state.asStateFlow()

    private val cachedIndexes = ConcurrentHashMap<String, FDroidIndex>()
    private val repoErrors = LinkedHashMap<String, String>()
    private val errorLock = Any()
    private val catalogRevision = AtomicInteger(0)

    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()

    /**
     * Loads per-repository cached verified indexes (if any) via streaming reader and scans
     * installed & deleted apps. Migrates any pre-multi-repo `index-v2.json` cache file into the
     * `fdroid` cache subdirectory.
     */
    fun loadInitialState() {
        var loadedAny = false
        for (repo in orderedRepos) {
            if (cachedIndexes.containsKey(repo.id)) continue
            val perRepoDir = repoCacheDir(repo)
            val indexFile = File(perRepoDir, "index-v2.json")
            if (!indexFile.isFile && repo.id == FDroidRepoConfig.REPO_ID_FDROID) {
                val legacyFile = File(cacheDir, "index-v2.json")
                if (legacyFile.isFile) {
                    perRepoDir.mkdirs()
                    if (!legacyFile.renameTo(indexFile)) {
                        runCatching {
                            legacyFile.copyTo(indexFile, overwrite = true)
                            legacyFile.delete()
                        }
                    }
                }
            }
            if (indexFile.isFile) {
                runCatching {
                    val parsed = indexFile.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                        FDroidIndexV2Parser.parseIndexV2(
                            reader = reader,
                            repoId = repo.id,
                            repoDisplayName = repo.displayName,
                        )
                    }
                    cachedIndexes[repo.id] = StoreCatalogMerger.tagIndex(parsed, repo)
                    loadedAny = true
                }.onFailure { Log.w(TAG, "Ignoring unreadable cached index for ${repo.id}", it) }
            }
        }
        if (loadedAny) {
            catalogRevision.incrementAndGet()
        }
        rebuildSnapshot()
    }

    /**
     * Downloads and verifies `entry.jar` + `index-v2.json` for every configured repository
     * independently. One unreachable or unverified repository never blocks or hides another.
     *
     * Returns [Result.success] with the repositories that refreshed cleanly whenever at least one
     * repository succeeded; returns [Result.failure] on cancellation or when every repository failed.
     */
    fun refreshIndex(isCancelled: () -> Boolean = { false }): Result<Map<String, FDroidIndex>> {
        if (isCancelled()) return Result.failure(CancelledDownloadException())
        _state.value = _state.value.copy(isRefreshing = true)

        val prevTimestamps = orderedRepos.associate { it.id to db.getRepoIndexTimestamp(it.id) }
        val succeeded = LinkedHashMap<String, FDroidIndex>()
        val nextErrors = LinkedHashMap<String, String>()
        var lastFailure: Throwable? = null
        var cancelled = false
        val now = clockMillis()

        fun handleOutcome(repo: StoreRepoSpec, outcome: Result<FDroidIndex>) {
            val err = outcome.exceptionOrNull()
            if (err is CancelledDownloadException) {
                cancelled = true
                return
            }
            outcome.fold(
                onSuccess = { rawIdx ->
                    val tagged = StoreCatalogMerger.tagIndex(rawIdx, repo)
                    cachedIndexes[repo.id] = tagged
                    db.setRepoIndexTimestamp(repo.id, tagged.timestamp, checkedAtMillis = now)
                    succeeded[repo.id] = tagged
                    nextErrors.remove(repo.id)
                    synchronized(errorLock) {
                        repoErrors.remove(repo.id)
                    }
                    catalogRevision.incrementAndGet()
                },
                onFailure = { failure ->
                    Log.w(TAG, "Index refresh failed for ${repo.id}", failure)
                    val msg = AppStoreFormatting.formatRepoError(repo, failure)
                    nextErrors[repo.id] = msg
                    synchronized(errorLock) {
                        repoErrors[repo.id] = msg
                    }
                    lastFailure = failure
                },
            )
        }

        if (orderedRepos.size <= 1) {
            for (repo in orderedRepos) {
                val outcome = fetchSingleRepo(repo, prevTimestamps.getValue(repo.id), isCancelled)
                handleOutcome(repo, outcome)
            }
        } else {
            val pool = Executors.newFixedThreadPool(orderedRepos.size) { r ->
                Thread(r, "AppStoreRefresh").apply { isDaemon = true }
            }
            val completion = ExecutorCompletionService<Pair<StoreRepoSpec, Result<FDroidIndex>>>(pool)
            try {
                for (repo in orderedRepos) {
                    completion.submit {
                        repo to fetchSingleRepo(repo, prevTimestamps.getValue(repo.id), isCancelled)
                    }
                }
                var remaining = orderedRepos.size
                while (remaining > 0) {
                    val (repo, outcome) = try {
                        completion.take().get()
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        cancelled = true
                        break
                    } catch (e: ExecutionException) {
                        if (e.cause is CancelledDownloadException) {
                            cancelled = true
                        } else {
                            lastFailure = e.cause ?: e
                        }
                        remaining--
                        continue
                    }
                    remaining--
                    handleOutcome(repo, outcome)
                    // Surface each repository as soon as it finishes so a reachable repo is never
                    // held back by an unreachable VPN repo timing out.
                    if (remaining > 0 && !cancelled && !isCancelled()) {
                        rebuildSnapshot(isRefreshing = true)
                    }
                }
            } finally {
                pool.shutdownNow()
            }
        }

        if (cancelled || isCancelled()) {
            rebuildSnapshot(isRefreshing = false)
            return Result.failure(CancelledDownloadException())
        }

        if (succeeded.isNotEmpty()) {
            db.setLastCheckedMillis(now)
        }

        synchronized(errorLock) {
            repoErrors.clear()
            for (repo in orderedRepos) {
                val msg = nextErrors[repo.id]
                if (msg != null) {
                    repoErrors[repo.id] = msg
                }
            }
        }
        rebuildSnapshot(isRefreshing = false)

        return if (succeeded.isNotEmpty()) {
            Result.success(succeeded)
        } else {
            Result.failure(lastFailure ?: IOException("Could not reach any store repository."))
        }
    }

    /**
     * Returns compatible matching apps strictly A to Z by name across all loaded repositories;
     * never guesses or recommends, deduplicates overlap by repository priority, and omits
     * packages with no compatible version for this phone (unless already installed).
     */
    fun search(query: String): List<FDroidPackage> {
        val merged = buildMergedCatalog()
        if (merged.isEmpty()) return emptyList()
        val abis = packageController.supportedAbis()
        val sdk = packageController.sdkInt()
        val installedSet = _state.value.installedApps.mapTo(HashSet()) { it.packageName }
        return FDroidIndexV2Parser.searchPackages(merged.values.map { it.pkg }, query).filter { pkg ->
            pkg.packageName in installedSet ||
                FDroidIndexV2Parser.selectBestVersion(pkg, abis, sdk) != null
        }
    }

    /** Builds presentation rows for Search with ABI/SDK-matched APK sizes and O(1) installed lookup. */
    fun searchRows(query: String): List<SearchResultRow> {
        val merged = buildMergedCatalog()
        if (merged.isEmpty()) return emptyList()
        val abis = packageController.supportedAbis()
        val sdk = packageController.sdkInt()
        val installedByPkg = _state.value.installedApps.associateBy { it.packageName }
        val matches = FDroidIndexV2Parser.searchPackages(merged.values.map { it.pkg }, query)
        val rows = ArrayList<SearchResultRow>(matches.size)
        for (pkg in matches) {
            val installedRec = installedByPkg[pkg.packageName]
            val best = if (installedRec == null) {
                FDroidIndexV2Parser.selectBestVersion(pkg, abis, sdk) ?: continue
            } else {
                null
            }
            rows.add(
                SearchResultRow(
                    packageName = pkg.packageName,
                    name = pkg.name,
                    summary = pkg.summary,
                    sizeBytes = installedRec?.totalSizeBytes ?: best!!.sizeBytes,
                    installed = installedRec != null,
                ),
            )
        }
        return rows
    }

    fun getCatalogPackage(packageName: String): FDroidPackage? =
        buildMergedCatalog()[packageName]?.pkg

    /**
     * Builds the detail screen state for either a store package or an installed app. The
     * screen passes the [state] it collected, so a reach toggle (which publishes a new state)
     * redraws the page.
     */
    fun buildDetailState(packageName: String, state: AppStoreUiState = _state.value): AppDetailState? {
        val cur = state
        val installed = cur.installedApps.firstOrNull { it.packageName == packageName }
        val progress = cur.activeProgress[packageName]
        val error = cur.errorByPackage[packageName]

        if (installed != null) {
            val update = installed.update
            val newReachSet = update?.newReach?.toSet().orEmpty()
            val allReach = (installed.requestedReach + (update?.newReach.orEmpty())).distinct()
                .sortedBy { it.ordinal }
            val reachRows = allReach.map { kind ->
                val isNewFromUpdate = kind in newReachSet && kind !in installed.requestedReach
                val enabled = if (isNewFromUpdate) false else installed.reachStates[kind]
                val askedBy = if (kind in newReachSet) update?.toVersionName else null
                ReachRowItem(
                    kind = kind,
                    stateLine = AppStoreFormatting.formatDefaultReachStateLine(kind, enabled, askedBy),
                    enabled = enabled,
                )
            }
            val mismatchNote = installed.signerMismatchRepos
                .takeIf { it.isNotEmpty() }
                ?.let { AppStoreFormatting.formatSignerMismatchNote(it) }
            return AppDetailState(
                packageName = installed.packageName,
                name = installed.name,
                installed = true,
                versionName = installed.versionName,
                sizeBytes = installed.totalSizeBytes,
                description = installed.description.ifBlank { installed.summary },
                authorName = installed.authorName.ifBlank { "Unknown" },
                antiFeatures = installed.antiFeatures,
                reachRows = reachRows,
                sourceRepoId = installed.sourceRepoId,
                sourceRepoName = installed.sourceRepoName,
                signerMismatchNote = mismatchNote,
                update = update,
                progress = progress,
                errorMessage = error,
            )
        }

        val resolved = StoreCatalogMerger.resolveForInstall(
            packageName = packageName,
            repos = orderedRepos,
            indexesByRepoId = snapshotIndexes(),
            supportedAbis = packageController.supportedAbis(),
            sdkInt = packageController.sdkInt(),
        ) ?: return null
        val (entry, best) = resolved
        val catalogPkg = entry.pkg
        val preChoices = cur.pendingPreInstallReach[packageName].orEmpty()
        val reachRows = best.reachKinds.map { kind ->
            // Pre-install: all toggles start OFF until the user explicitly switches one on.
            val enabled = preChoices[kind] ?: false
            ReachRowItem(
                kind = kind,
                stateLine = AppStoreFormatting.formatDefaultReachStateLine(kind, enabled),
                enabled = enabled,
            )
        }
        return AppDetailState(
            packageName = catalogPkg.packageName,
            name = catalogPkg.name,
            installed = false,
            versionName = best.versionName,
            sizeBytes = best.sizeBytes,
            description = catalogPkg.description.ifBlank { catalogPkg.summary },
            authorName = catalogPkg.authorName,
            antiFeatures = catalogPkg.antiFeatures,
            reachRows = reachRows,
            sourceRepoId = entry.repo.id,
            sourceRepoName = entry.repo.displayName,
            signerMismatchNote = null,
            update = null,
            progress = progress,
            errorMessage = error,
        )
    }

    /** Toggles a reach permission before, during, or after installation. */
    fun toggleReach(packageName: String, kind: ReachKind, enabled: Boolean): Result<Unit> {
        val isInstalled = _state.value.installedApps.any { it.packageName == packageName }
        return if (isInstalled) {
            clearPackageError(packageName)
            val result = reachController.setReachEnabled(packageName, kind, enabled)
            if (result.isFailure) {
                Log.e(TAG, "Failed to set ${kind.name} reach=$enabled for $packageName", result.exceptionOrNull())
                setPackageError(packageName, "Could not change ${kind.title.lowercase()} access.")
            }
            rebuildSnapshot()
            result
        } else {
            val currentMap = _state.value.pendingPreInstallReach.toMutableMap()
            val pkgMap = currentMap[packageName].orEmpty().toMutableMap()
            pkgMap[kind] = enabled
            currentMap[packageName] = pkgMap
            _state.value = _state.value.copy(pendingPreInstallReach = currentMap)
            Result.success(Unit)
        }
    }

    /** Installs a catalog app or updates an installed app from its exact verified source repo. */
    fun installOrUpdate(
        packageName: String,
        externalCancelled: () -> Boolean = { false },
    ): Result<Unit> {
        if (!isValidPackageName(packageName)) {
            return Result.failure(IllegalArgumentException("Invalid package name."))
        }
        val installed = packageController.getInstalledPackage(packageName)
        val abis = packageController.supportedAbis()
        val sdk = packageController.sdkInt()
        val indexesSnapshot = snapshotIndexes()

        val targetRepo: StoreRepoSpec
        val version: FDroidVersion
        if (installed != null) {
            val installedReach = ReachKind.fromPermissions(
                installed.requestedPermissions,
                installed.targetSdkVersion,
            )
            val resolution = StoreCatalogMerger.resolveInstalled(
                installedPackageName = installed.packageName,
                installedDisplayName = installed.label,
                installedVersionCode = installed.versionCode,
                installedVersionName = installed.versionName,
                installedSignerSha256 = installed.signerSha256,
                installedReach = installedReach,
                repos = orderedRepos,
                indexesByRepoId = indexesSnapshot,
                supportedAbis = abis,
                sdkInt = sdk,
            )
            val matched = resolution.matchedEntry
            if (matched == null) {
                val msg = if (resolution.signerMismatchRepos.isNotEmpty()) {
                    AppStoreFormatting.formatSignerMismatchNote(resolution.signerMismatchRepos)
                } else {
                    "App is not in the verified store index."
                }
                return Result.failure(IllegalStateException(msg))
            }
            targetRepo = matched.repo
            version = FDroidIndexV2Parser.selectBestVersion(
                pkg = matched.pkg,
                supportedAbis = abis,
                sdkInt = sdk,
                requiredSignerSha256 = installed.signerSha256,
            ) ?: return Result.failure(IllegalStateException("No compatible version for this phone."))
            if (version.versionCode <= installed.versionCode) {
                return Result.failure(IllegalStateException("App is already up to date."))
            }
        } else {
            val resolved = StoreCatalogMerger.resolveForInstall(
                packageName = packageName,
                repos = orderedRepos,
                indexesByRepoId = indexesSnapshot,
                supportedAbis = abis,
                sdkInt = sdk,
            ) ?: return Result.failure(IllegalStateException("App is not in the verified store index."))
            targetRepo = resolved.first.repo
            version = resolved.second
        }

        val cancelled = AtomicBoolean(false)
        cancelFlags[packageName] = cancelled
        val isCancelled: () -> Boolean = { cancelled.get() || externalCancelled() }
        clearPackageError(packageName)
        updateProgress(
            InstallProgress(
                packageName = packageName,
                downloadedBytes = 0L,
                totalBytes = version.sizeBytes,
                stage = InstallProgress.Stage.Downloading,
            ),
        )

        val apksDir = File(cacheDir, "apks")
        val apkDest = File(apksDir, "${targetRepo.id}_${packageName}_${version.versionCode}.apk")
        if (!apkDest.canonicalPath.startsWith(apksDir.canonicalPath + File.separator)) {
            cancelFlags.remove(packageName)
            clearProgress(packageName)
            return Result.failure(IllegalArgumentException("Invalid APK cache path."))
        }

        val previousPolicies = db.getReachPolicies(packageName)
        var prePersistedReach = false
        return try {
            networkClient.downloadVerifiedApk(
                repoUrl = targetRepo.url,
                version = version,
                destFile = apkDest,
                isCancelled = isCancelled,
                onProgress = { dl, total ->
                    updateProgress(
                        InstallProgress(
                            packageName = packageName,
                            downloadedBytes = dl,
                            totalBytes = total,
                            stage = InstallProgress.Stage.Downloading,
                        ),
                    )
                },
            )
            if (isCancelled()) throw CancelledDownloadException()

            updateProgress(
                InstallProgress(
                    packageName = packageName,
                    downloadedBytes = version.sizeBytes,
                    totalBytes = version.sizeBytes,
                    stage = InstallProgress.Stage.Installing,
                ),
            )

            // Persist desired reach (including Internet = false unless toggled ON) BEFORE
            // PackageInstaller commits, closing the crash window where ACTION_PACKAGE_ADDED
            // would otherwise find no reach_policies row and leave Internet enabled.
            val desiredReach = computeDesiredReach(packageName, installed, version)
            db.replaceReachPolicies(packageName, desiredReach)
            prePersistedReach = true

            packageController.installApk(packageName, apkDest, version.signerSha256, isCancelled)

            // Re-merge any pre-install toggle changed during Installing stage and apply immediately.
            val finalReach = computeDesiredReach(packageName, installed, version)
            val applyResult = reachController.applyAllReach(packageName, finalReach)
            if (applyResult.isFailure) {
                Log.e(TAG, "Failed to apply reach policies for $packageName after install", applyResult.exceptionOrNull())
                setPackageError(packageName, "Installed, but could not apply all access rules.")
            }

            // Clear pending pre-install map for this package.
            val pending = _state.value.pendingPreInstallReach.toMutableMap()
            pending.remove(packageName)
            _state.value = _state.value.copy(pendingPreInstallReach = pending)

            rebuildSnapshot()
            Result.success(Unit)
        } catch (c: CancelledDownloadException) {
            if (prePersistedReach) {
                db.replaceReachPolicies(packageName, previousPolicies)
            }
            Result.failure(c)
        } catch (t: Throwable) {
            if (prePersistedReach) {
                db.replaceReachPolicies(packageName, previousPolicies)
            }
            Log.w(TAG, "Install failed for $packageName from ${targetRepo.id}", t)
            val displayError = when (t) {
                is FDroidSignatureVerifier.VerificationException ->
                    AppStoreFormatting.formatRepoError(targetRepo, t)
                is IOException -> AppStoreFormatting.formatRepoError(targetRepo, t)
                else -> t.message ?: "Install failed."
            }
            setPackageError(packageName, displayError)
            Result.failure(t)
        } finally {
            apkDest.delete()
            cancelFlags.remove(packageName)
            clearProgress(packageName)
        }
    }

    private fun computeDesiredReach(
        packageName: String,
        installed: InstalledSystemPackage?,
        version: FDroidVersion,
    ): LinkedHashMap<ReachKind, Boolean> {
        val desiredReach = LinkedHashMap<ReachKind, Boolean>()
        if (installed == null) {
            val preChoices = _state.value.pendingPreInstallReach[packageName].orEmpty()
            for (kind in version.reachKinds) {
                desiredReach[kind] = preChoices[kind] ?: false
            }
        } else {
            val installedReach = ReachKind.fromPermissions(installed.requestedPermissions, installed.targetSdkVersion)
            val existing = reachController.readReachStates(packageName, installedReach)
            for (kind in version.reachKinds) {
                if (kind in installedReach) {
                    val live = existing[kind]
                    if (live != null) {
                        desiredReach[kind] = live
                    }
                } else {
                    desiredReach[kind] = false
                }
            }
        }
        return desiredReach
    }

    /** Stops an in-flight download cleanly. */
    fun stopInstall(packageName: String) {
        cancelFlags[packageName]?.set(true)
        clearProgress(packageName)
    }

    /** Cancels all in-flight refreshes/downloads (used by `NightlyUpdateJobService.onStopJob`). */
    fun cancelAllOperations() {
        for (flag in cancelFlags.values) {
            flag.set(true)
        }
        networkClient.abortActiveRequests()
    }

    /** Installs every waiting update sequentially (manual `Update all`). */
    fun updateAllManual() {
        val list = _state.value.updates.toList()
        for (upd in list) {
            installOrUpdate(upd.packageName)
        }
    }

    /**
     * Nightly automatic update pass across all configured repositories: refreshes every repository
     * independently and installs ONLY updates from repositories that refreshed cleanly and ask for
     * no new reach (`autoUpdateEligible == true`). Any update asking for new reach waits.
     */
    fun runAutomaticUpdates(isCancelled: () -> Boolean = { false }): Int {
        if (!db.getAutomaticUpdatesEnabled() || isCancelled()) return 0
        val refresh = refreshIndex(isCancelled)
        if (refresh.isFailure || isCancelled()) return 0
        val refreshedRepoIds = refresh.getOrNull().orEmpty().keys
        var updated = 0
        val eligible = _state.value.updates.filter { upd ->
            upd.autoUpdateEligible && upd.repoId in refreshedRepoIds
        }
        for (upd in eligible) {
            if (isCancelled()) break
            if (installOrUpdate(upd.packageName, isCancelled).isSuccess) {
                updated++
            }
        }
        return updated
    }

    fun setAutomaticUpdates(enabled: Boolean) {
        db.setAutomaticUpdatesEnabled(enabled)
        syncNightlyJob(enabled)
        rebuildSnapshot()
    }

    /**
     * 1-step reversible Delete: snapshots version, sizes, and reach toggles, force-stops and
     * disables the package for this user while keeping its APK and `/data/data/<pkg>` intact.
     */
    fun softDelete(packageName: String): Result<Unit> {
        val current = _state.value.installedApps.firstOrNull { it.packageName == packageName }
            ?: return Result.failure(IllegalStateException("App is not installed."))
        return try {
            val record = DeletedAppRecord(
                packageName = current.packageName,
                name = current.name,
                versionName = current.versionName,
                versionCode = current.versionCode,
                apkSizeBytes = current.apkSizeBytes,
                dataSizeBytes = current.dataSizeBytes,
                keptSummary = "App data and settings",
                reachStates = buildMap {
                    for ((k, v) in current.reachStates) {
                        if (v != null) put(k, v)
                    }
                },
                deletedAtMillis = clockMillis(),
            )
            db.saveDeletedApp(record)
            packageController.softDeletePackage(packageName)
            reachController.reapplyNetworkFirewall()
            rebuildSnapshot()
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.w(TAG, "Soft delete failed for $packageName", t)
            Result.failure(t)
        }
    }

    /** 1-step Put back: re-enables the app and restores its exact previous reach toggles. */
    fun putBack(packageName: String): Result<Unit> {
        val record = db.getDeletedApp(packageName)
            ?: return Result.failure(IllegalStateException("App is not in Deleted."))
        return try {
            packageController.restorePackage(packageName)
            db.removeDeletedApp(packageName)
            val applyResult = reachController.applyAllReach(packageName, record.reachStates)
            if (applyResult.isFailure) {
                Log.e(TAG, "Failed to restore reach policies for $packageName", applyResult.exceptionOrNull())
                setPackageError(packageName, "Restored, but could not apply all access rules.")
            }
            rebuildSnapshot()
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.w(TAG, "Put back failed for $packageName", t)
            Result.failure(t)
        }
    }

    /**
     * 2-step permanent Erase: uninstalls every deleted app via `PackageInstaller.uninstall`,
     * permanently wiping APKs and `/data/data/<pkg>`, and clears reach & deleted records.
     */
    fun eraseAllDeleted(): Result<Int> {
        val deleted = db.listDeletedApps()
        var erased = 0
        var lastError: Throwable? = null
        for (app in deleted) {
            try {
                packageController.uninstallPackagePermanently(app.packageName)
                db.removeDeletedApp(app.packageName)
                db.clearReachPolicies(app.packageName)
                erased++
            } catch (t: Throwable) {
                Log.w(TAG, "Permanent erase failed for ${app.packageName}", t)
                lastError = t
            }
        }
        rebuildSnapshot()
        return if (lastError == null) Result.success(erased) else Result.failure(lastError)
    }

    internal fun setIndexForTesting(index: FDroidIndex, repoId: String = orderedRepos.first().id) {
        val repo = orderedRepos.firstOrNull { it.id == repoId } ?: orderedRepos.first()
        cachedIndexes[repo.id] = StoreCatalogMerger.tagIndex(index, repo)
        catalogRevision.incrementAndGet()
        rebuildSnapshot()
    }

    private fun fetchSingleRepo(
        repo: StoreRepoSpec,
        previousTimestamp: Long,
        isCancelled: () -> Boolean,
    ): Result<FDroidIndex> = try {
        val idx = networkClient.fetchVerifiedIndex(
            repoUrl = repo.url,
            expectedCertSha256 = repo.certSha256,
            cacheDir = repoCacheDir(repo),
            previousTimestamp = previousTimestamp,
            isCancelled = isCancelled,
        )
        Result.success(idx)
    } catch (t: Throwable) {
        Result.failure(t)
    }

    private fun repoCacheDir(repo: StoreRepoSpec): File =
        File(File(cacheDir, "repos"), repo.id)

    private fun snapshotIndexes(): Map<String, FDroidIndex> =
        LinkedHashMap(cachedIndexes)

    private fun snapshotRepoErrors(): Map<String, String> = synchronized(errorLock) {
        val out = LinkedHashMap<String, String>()
        for (repo in orderedRepos) {
            val msg = repoErrors[repo.id]
            if (msg != null) out[repo.id] = msg
        }
        out
    }

    private fun buildMergedCatalog(): Map<String, StoreCatalogMerger.ResolvedCatalogPackage> {
        val matchedByPkg = LinkedHashMap<String, String>()
        for (app in _state.value.installedApps) {
            val repoId = app.sourceRepoId
            if (repoId != null) {
                matchedByPkg[app.packageName] = repoId
            }
        }
        return StoreCatalogMerger.mergeCatalog(
            repos = orderedRepos,
            indexesByRepoId = snapshotIndexes(),
            installedMatchedRepoByPkg = matchedByPkg,
        )
    }

    private fun rebuildSnapshot(
        isRefreshing: Boolean = _state.value.isRefreshing,
    ) {
        val rawDeleted = db.listDeletedApps()
        val deleted = ArrayList<DeletedAppRecord>(rawDeleted.size)
        for (app in rawDeleted) {
            if (packageController.getInstalledPackage(app.packageName) == null) {
                db.removeDeletedApp(app.packageName)
                db.clearReachPolicies(app.packageName)
            } else {
                deleted.add(app)
            }
        }
        val deletedNames = deleted.map { it.packageName }.toSet()
        val rawInstalled = packageController.listUserInstalledPackages(deletedNames)
        val indexesSnapshot = snapshotIndexes()
        val abis = packageController.supportedAbis()
        val sdk = packageController.sdkInt()

        val installedRecords = ArrayList<InstalledAppRecord>(rawInstalled.size)
        val updateList = ArrayList<UpdateCandidate>()

        for (pkg in rawInstalled) {
            val requestedReach = ReachKind.fromPermissions(pkg.requestedPermissions, pkg.targetSdkVersion)
            val reachStates = reachController.readReachStates(pkg.packageName, requestedReach)
            val resolution = StoreCatalogMerger.resolveInstalled(
                installedPackageName = pkg.packageName,
                installedDisplayName = pkg.label,
                installedVersionCode = pkg.versionCode,
                installedVersionName = pkg.versionName,
                installedSignerSha256 = pkg.signerSha256,
                installedReach = requestedReach,
                repos = orderedRepos,
                indexesByRepoId = indexesSnapshot,
                supportedAbis = abis,
                sdkInt = sdk,
            )
            val metaPkg = resolution.metadataEntry?.pkg
            val update = resolution.update
            if (update != null) {
                updateList.add(update)
            }
            installedRecords.add(
                InstalledAppRecord(
                    packageName = pkg.packageName,
                    name = metaPkg?.name?.ifBlank { pkg.label } ?: pkg.label,
                    versionName = pkg.versionName,
                    versionCode = pkg.versionCode,
                    totalSizeBytes = pkg.totalSizeBytes,
                    apkSizeBytes = pkg.apkSizeBytes,
                    dataSizeBytes = pkg.dataSizeBytes,
                    signerSha256 = pkg.signerSha256,
                    summary = metaPkg?.summary.orEmpty(),
                    description = metaPkg?.description.orEmpty(),
                    authorName = metaPkg?.authorName.orEmpty(),
                    antiFeatures = metaPkg?.antiFeatures.orEmpty(),
                    requestedReach = requestedReach,
                    reachStates = reachStates,
                    sourceRepoId = resolution.matchedEntry?.repo?.id,
                    sourceRepoName = resolution.matchedEntry?.repo?.displayName,
                    signerMismatchRepos = resolution.signerMismatchRepos,
                    update = update,
                ),
            )
        }
        installedRecords.sortWith(compareBy<InstalledAppRecord> { it.name.lowercase() }.thenBy { it.packageName })
        updateList.sortWith(compareBy<UpdateCandidate> { it.name.lowercase() }.thenBy { it.packageName })

        _state.value = _state.value.copy(
            installedApps = installedRecords,
            updates = updateList,
            deletedApps = deleted,
            automaticUpdates = db.getAutomaticUpdatesEnabled(),
            lastCheckedMillis = db.getLastCheckedMillis(),
            isRefreshing = isRefreshing,
            indexLoaded = indexesSnapshot.isNotEmpty(),
            catalogRevision = catalogRevision.get(),
            repoErrors = snapshotRepoErrors(),
        )
    }

    private fun updateProgress(progress: InstallProgress) {
        val next = _state.value.activeProgress.toMutableMap()
        next[progress.packageName] = progress
        _state.value = _state.value.copy(activeProgress = next)
    }

    private fun clearProgress(packageName: String) {
        val next = _state.value.activeProgress.toMutableMap()
        if (next.remove(packageName) != null) {
            _state.value = _state.value.copy(activeProgress = next)
        }
    }

    private fun setPackageError(packageName: String, message: String) {
        val next = _state.value.errorByPackage.toMutableMap()
        next[packageName] = message
        _state.value = _state.value.copy(errorByPackage = next)
    }

    private fun clearPackageError(packageName: String) {
        val next = _state.value.errorByPackage.toMutableMap()
        if (next.remove(packageName) != null) {
            _state.value = _state.value.copy(errorByPackage = next)
        }
    }

    companion object {
        private const val TAG = "VibeAppStoreRepo"
        private val PACKAGE_NAME_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

        internal fun isValidPackageName(packageName: String): Boolean =
            packageName.length <= 255 && PACKAGE_NAME_REGEX.matches(packageName)

        fun createDefault(context: Context): AppStoreRepository {
            val appCtx = context.applicationContext
            val db = AppStoreDatabaseHelper.getInstance(appCtx)
            return AppStoreRepository(
                cacheDir = File(appCtx.cacheDir, "fdroid"),
                db = db,
                networkClient = FDroidHttpClient(),
                packageController = AndroidPackageController(appCtx),
                reachController = SystemReachController(appCtx, db),
                syncNightlyJob = { enabled -> NightlyUpdateJobService.syncSchedule(appCtx, enabled) },
            )
        }
    }
}
