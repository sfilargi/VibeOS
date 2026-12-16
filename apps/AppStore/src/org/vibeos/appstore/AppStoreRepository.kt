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

    /** Loads cached verified index (if any) and scans installed & deleted apps synchronously. */
    fun loadInitialState() {
        val indexFile = File(cacheDir, "index-v2.json")
        if (cachedIndex == null && indexFile.isFile) {
            runCatching {
                cachedIndex = FDroidIndexV2Parser.parseIndexV2(
                    indexFile.readText(StandardCharsets.UTF_8),
                )
            }.onFailure { Log.w(TAG, "Ignoring unreadable cached index", it) }
        }
        rebuildSnapshot()
    }

    /** Downloads and verifies `entry.jar` + `index-v2.json` from F-Droid, updating available updates. */
    fun refreshIndex(): Result<FDroidIndex> {
        _state.value = _state.value.copy(isRefreshing = true, indexError = null)
        return try {
            val idx = networkClient.fetchVerifiedIndex(
                repoUrl = repoUrl,
                expectedCertSha256 = repoCertSha256,
                cacheDir = cacheDir,
                previousTimestamp = db.getIndexTimestamp(),
            )
            cachedIndex = idx
            db.setIndexTimestamp(idx.timestamp)
            db.setLastCheckedMillis(clockMillis())
            rebuildSnapshot(isRefreshing = false, indexError = null)
            Result.success(idx)
        } catch (t: Throwable) {
            Log.w(TAG, "Index refresh failed", t)
            rebuildSnapshot(isRefreshing = false, indexError = t.message ?: "Could not reach F-Droid.")
            Result.failure(t)
        }
    }

    /** Returns matching apps strictly A to Z by name; never guesses or recommends. */
    fun search(query: String): List<FDroidPackage> {
        val index = cachedIndex ?: return emptyList()
        return FDroidIndexV2Parser.searchCatalog(index, query)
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
                val enabled = installed.reachStates[kind] ?: false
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
    fun toggleReach(packageName: String, kind: ReachKind, enabled: Boolean) {
        val isInstalled = _state.value.installedApps.any { it.packageName == packageName }
        if (isInstalled) {
            reachController.setReachEnabled(packageName, kind, enabled)
            rebuildSnapshot()
        } else {
            val currentMap = _state.value.pendingPreInstallReach.toMutableMap()
            val pkgMap = currentMap[packageName].orEmpty().toMutableMap()
            pkgMap[kind] = enabled
            currentMap[packageName] = pkgMap
            _state.value = _state.value.copy(pendingPreInstallReach = currentMap)
        }
    }

    /** Installs a catalog app or updates an installed app, applying exact reach toggles on completion. */
    fun installOrUpdate(packageName: String): Result<Unit> {
        val catalogPkg = cachedIndex?.packages?.get(packageName)
            ?: return Result.failure(IllegalStateException("App is not in the verified store index."))
        val installed = packageController.getInstalledPackage(packageName)
        val version = FDroidIndexV2Parser.selectBestVersion(
            pkg = catalogPkg,
            supportedAbis = packageController.supportedAbis(),
            sdkInt = packageController.sdkInt(),
            requiredSignerSha256 = installed?.signerSha256,
        ) ?: return Result.failure(IllegalStateException("No compatible version for this phone."))

        val cancelled = AtomicBoolean(false)
        cancelFlags[packageName] = cancelled
        clearPackageError(packageName)
        updateProgress(
            InstallProgress(
                packageName = packageName,
                downloadedBytes = 0L,
                totalBytes = version.sizeBytes,
                stage = InstallProgress.Stage.Downloading,
            ),
        )

        val apkDest = File(cacheDir, "apks/${packageName}_${version.versionCode}.apk")
        return try {
            networkClient.downloadVerifiedApk(
                repoUrl = repoUrl,
                version = version,
                destFile = apkDest,
                isCancelled = { cancelled.get() },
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
            if (cancelled.get()) throw CancelledDownloadException()

            updateProgress(
                InstallProgress(
                    packageName = packageName,
                    downloadedBytes = version.sizeBytes,
                    totalBytes = version.sizeBytes,
                    stage = InstallProgress.Stage.Installing,
                ),
            )
            packageController.installApk(packageName, apkDest, version.signerSha256)

            // Apply chosen reach states immediately: install switches NONE on unless the user
            // explicitly toggled them on before or during install.
            val desiredReach = LinkedHashMap<ReachKind, Boolean>()
            if (installed == null) {
                val preChoices = _state.value.pendingPreInstallReach[packageName].orEmpty()
                for (kind in version.reachKinds) {
                    desiredReach[kind] = preChoices[kind] ?: false
                }
            } else {
                val existing = reachController.readReachStates(
                    packageName,
                    ReachKind.fromPermissions(installed.requestedPermissions),
                )
                for (kind in version.reachKinds) {
                    desiredReach[kind] = existing[kind] ?: false
                }
            }
            reachController.applyAllReach(packageName, desiredReach)

            // Clear pending pre-install map for this package.
            val pending = _state.value.pendingPreInstallReach.toMutableMap()
            pending.remove(packageName)
            _state.value = _state.value.copy(pendingPreInstallReach = pending)

            rebuildSnapshot()
            Result.success(Unit)
        } catch (_: CancelledDownloadException) {
            Result.failure(CancelledDownloadException())
        } catch (t: Throwable) {
            Log.w(TAG, "Install failed for $packageName", t)
            setPackageError(packageName, t.message ?: "Install failed.")
            Result.failure(t)
        } finally {
            apkDest.delete()
            cancelFlags.remove(packageName)
            clearProgress(packageName)
        }
    }

    /** Stops an in-flight download cleanly. */
    fun stopInstall(packageName: String) {
        cancelFlags[packageName]?.set(true)
        clearProgress(packageName)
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
    fun runAutomaticUpdates(): Int {
        if (!db.getAutomaticUpdatesEnabled()) return 0
        val refresh = refreshIndex()
        if (refresh.isFailure) return 0
        var updated = 0
        val eligible = _state.value.updates.filter { it.autoUpdateEligible }
        for (upd in eligible) {
            if (installOrUpdate(upd.packageName).isSuccess) {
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
                reachStates = current.reachStates,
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
            reachController.applyAllReach(packageName, record.reachStates)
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
        val deleted = db.listDeletedApps()
        val deletedNames = deleted.map { it.packageName }.toSet()
        val rawInstalled = packageController.listUserInstalledPackages(deletedNames)
        val index = cachedIndex
        val abis = packageController.supportedAbis()
        val sdk = packageController.sdkInt()

        val installedRecords = ArrayList<InstalledAppRecord>(rawInstalled.size)
        val updateList = ArrayList<UpdateCandidate>()

        for (pkg in rawInstalled) {
            val catalogPkg = index?.packages?.get(pkg.packageName)
            val requestedReach = ReachKind.fromPermissions(pkg.requestedPermissions)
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

        fun createDefault(context: Context): AppStoreRepository {
            val appCtx = context.applicationContext
            val db = AppStoreDatabaseHelper(appCtx)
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
