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
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Immutable snapshot of the store's state observed by the Compose screens. */
data class AppStoreUiState(
    val installedApps: List<InstalledAppRecord> = emptyList(),
    val updates: List<UpdateCandidate> = emptyList(),
    val deletedApps: List<DeletedAppRecord> = emptyList(),
    val automaticUpdates: Boolean = false,
    val lastCheckedMillis: Long? = null,
    val isRefreshing: Boolean = false,
    val indexLoaded: Boolean = false,
    val activeProgress: Map<String, InstallProgress> = emptyMap(),
    val pendingPreInstallReach: Map<String, Map<ReachKind, Boolean>> = emptyMap(),
    val errorByPackage: Map<String, String> = emptyMap(),
    val indexError: String? = null,
)

/**
 * Coordinates F-Droid Index v2 catalog refresh, A-to-Z search, pre-/post-install reach toggles,
 * `Install` / `Stop` / `Update` / `Update all`, 1-step soft `Delete`, `Put back`, and 2-step `Erase`.
 */
class AppStoreRepository(
    private val cacheDir: File,
    private val db: AppStoreDatabaseHelper,
    private val networkClient: StoreNetworkClient,
    private val packageController: PackageController,
    private val reachController: ReachController,
    private val syncNightlyJob: (Boolean) -> Unit = {},
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val repoUrl: String = FDroidRepoConfig.DEFAULT_REPO_URL,
    private val repoCertSha256: String = FDroidRepoConfig.OFFICIAL_FDROID_CERT_SHA256,
) {
    private val _state = MutableStateFlow(AppStoreUiState())
    val state: StateFlow<AppStoreUiState> = _state.asStateFlow()

    @Volatile
    private var cachedIndex: FDroidIndex? = null

    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()

    /** Loads cached verified index (if any) via streaming reader and scans installed & deleted apps. */
    fun loadInitialState() {
        val indexFile = File(cacheDir, "index-v2.json")
        if (cachedIndex == null && indexFile.isFile) {
            runCatching {
                cachedIndex = indexFile.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                    FDroidIndexV2Parser.parseIndexV2(reader)
                }
            }.onFailure { Log.w(TAG, "Ignoring unreadable cached index", it) }
        }
        rebuildSnapshot()
    }

    /** Downloads and verifies `entry.jar` + `index-v2.json` from F-Droid, updating available updates. */
    fun refreshIndex(isCancelled: () -> Boolean = { false }): Result<FDroidIndex> {
        _state.value = _state.value.copy(isRefreshing = true, indexError = null)
        return try {
            val idx = networkClient.fetchVerifiedIndex(
                repoUrl = repoUrl,
                expectedCertSha256 = repoCertSha256,
                cacheDir = cacheDir,
                previousTimestamp = db.getIndexTimestamp(),
                isCancelled = isCancelled,
            )
            cachedIndex = idx
            db.setIndexTimestamp(idx.timestamp)
            db.setLastCheckedMillis(clockMillis())
            rebuildSnapshot(isRefreshing = false, indexError = null)
            Result.success(idx)
        } catch (c: CancelledDownloadException) {
            rebuildSnapshot(isRefreshing = false)
            Result.failure(c)
        } catch (t: Throwable) {
            Log.w(TAG, "Index refresh failed", t)
            rebuildSnapshot(isRefreshing = false, indexError = t.message ?: "Could not reach F-Droid.")
            Result.failure(t)
        }
    }

    /**
     * Returns compatible matching apps strictly A to Z by name; never guesses or recommends,
     * and omits packages with no compatible version for this phone (unless already installed).
     */
    fun search(query: String): List<FDroidPackage> {
        val index = cachedIndex ?: return emptyList()
        val abis = packageController.supportedAbis()
        val sdk = packageController.sdkInt()
        val installedSet = _state.value.installedApps.mapTo(HashSet()) { it.packageName }
        return FDroidIndexV2Parser.searchCatalog(index, query).filter { pkg ->
            pkg.packageName in installedSet ||
                FDroidIndexV2Parser.selectBestVersion(pkg, abis, sdk) != null
        }
    }

    /** Builds presentation rows for Search with ABI/SDK-matched APK sizes and O(1) installed lookup. */
    fun searchRows(query: String): List<SearchResultRow> {
        val index = cachedIndex ?: return emptyList()
        val abis = packageController.supportedAbis()
        val sdk = packageController.sdkInt()
        val installedByPkg = _state.value.installedApps.associateBy { it.packageName }
        val matches = FDroidIndexV2Parser.searchCatalog(index, query)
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
        cachedIndex?.packages?.get(packageName)

    /** Builds the detail screen state for either a store package or an installed app. */
    fun buildDetailState(packageName: String): AppDetailState? {
        val cur = _state.value
        val installed = cur.installedApps.firstOrNull { it.packageName == packageName }
        val catalogPkg = cachedIndex?.packages?.get(packageName)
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
                update = update,
                progress = progress,
                errorMessage = error,
            )
        }

        if (catalogPkg != null) {
            val best = FDroidIndexV2Parser.selectBestVersion(
                pkg = catalogPkg,
                supportedAbis = packageController.supportedAbis(),
                sdkInt = packageController.sdkInt(),
            ) ?: return null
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
                update = null,
                progress = progress,
                errorMessage = error,
            )
        }
        return null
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

    /** Installs a catalog app or updates an installed app, applying exact reach toggles on completion. */
    fun installOrUpdate(
        packageName: String,
        externalCancelled: () -> Boolean = { false },
    ): Result<Unit> {
        if (!isValidPackageName(packageName)) {
            return Result.failure(IllegalArgumentException("Invalid package name."))
        }
        val catalogPkg = cachedIndex?.packages?.get(packageName)
            ?: return Result.failure(IllegalStateException("App is not in the verified store index."))
        val installed = packageController.getInstalledPackage(packageName)
        val version = FDroidIndexV2Parser.selectBestVersion(
            pkg = catalogPkg,
            supportedAbis = packageController.supportedAbis(),
            sdkInt = packageController.sdkInt(),
            requiredSignerSha256 = installed?.signerSha256,
        ) ?: return Result.failure(IllegalStateException("No compatible version for this phone."))

        if (installed != null && version.versionCode <= installed.versionCode) {
            return Result.failure(IllegalStateException("App is already up to date."))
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
        val apkDest = File(apksDir, "${packageName}_${version.versionCode}.apk")
        if (!apkDest.canonicalPath.startsWith(apksDir.canonicalPath + File.separator)) {
            cancelFlags.remove(packageName)
            clearProgress(packageName)
            return Result.failure(IllegalArgumentException("Invalid APK cache path."))
        }

        val previousPolicies = db.getReachPolicies(packageName)
        var prePersistedReach = false
        return try {
            networkClient.downloadVerifiedApk(
                repoUrl = repoUrl,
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
            Log.w(TAG, "Install failed for $packageName", t)
            setPackageError(packageName, t.message ?: "Install failed.")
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
     * Nightly automatic update pass: refreshes verified index and installs ONLY updates that
     * ask for no new reach (`autoUpdateEligible == true`). Any update asking for new reach waits.
     */
    fun runAutomaticUpdates(isCancelled: () -> Boolean = { false }): Int {
        if (!db.getAutomaticUpdatesEnabled() || isCancelled()) return 0
        val refresh = refreshIndex(isCancelled)
        if (refresh.isFailure || isCancelled()) return 0
        var updated = 0
        val eligible = _state.value.updates.filter { it.autoUpdateEligible }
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

    internal fun setIndexForTesting(index: FDroidIndex) {
        cachedIndex = index
        rebuildSnapshot()
    }

    private fun rebuildSnapshot(
        isRefreshing: Boolean = _state.value.isRefreshing,
        indexError: String? = _state.value.indexError,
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
        val index = cachedIndex
        val abis = packageController.supportedAbis()
        val sdk = packageController.sdkInt()

        val installedRecords = ArrayList<InstalledAppRecord>(rawInstalled.size)
        val updateList = ArrayList<UpdateCandidate>()

        for (pkg in rawInstalled) {
            val catalogPkg = index?.packages?.get(pkg.packageName)
            val requestedReach = ReachKind.fromPermissions(pkg.requestedPermissions, pkg.targetSdkVersion)
            val reachStates = reachController.readReachStates(pkg.packageName, requestedReach)
            val update = if (catalogPkg != null) {
                FDroidIndexV2Parser.evaluateUpdate(
                    installedPackageName = pkg.packageName,
                    installedDisplayName = pkg.label,
                    installedVersionCode = pkg.versionCode,
                    installedVersionName = pkg.versionName,
                    installedSignerSha256 = pkg.signerSha256,
                    installedReach = requestedReach,
                    catalogPackage = catalogPkg,
                    supportedAbis = abis,
                    sdkInt = sdk,
                )
            } else {
                null
            }
            if (update != null) {
                updateList.add(update)
            }
            installedRecords.add(
                InstalledAppRecord(
                    packageName = pkg.packageName,
                    name = catalogPkg?.name?.ifBlank { pkg.label } ?: pkg.label,
                    versionName = pkg.versionName,
                    versionCode = pkg.versionCode,
                    totalSizeBytes = pkg.totalSizeBytes,
                    apkSizeBytes = pkg.apkSizeBytes,
                    dataSizeBytes = pkg.dataSizeBytes,
                    signerSha256 = pkg.signerSha256,
                    summary = catalogPkg?.summary.orEmpty(),
                    description = catalogPkg?.description.orEmpty(),
                    authorName = catalogPkg?.authorName.orEmpty(),
                    antiFeatures = catalogPkg?.antiFeatures.orEmpty(),
                    requestedReach = requestedReach,
                    reachStates = reachStates,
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
            indexLoaded = index != null,
            indexError = indexError,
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
        private const val TAG = "RamsAppStoreRepo"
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
