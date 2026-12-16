/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files

/**
 * Integration tests exercising real [AppStoreRepository] and SQLite [AppStoreDatabaseHelper]:
 *  - Pre-install reach defaults all OFF, user pre-install toggle applied on install.
 *  - Permission-delta hold during nightly automatic updates.
 *  - Unified 1-step soft Delete -> Put back (restoring reach) -> 2-step permanent Erase.
 */
@RunWith(RobolectricTestRunner::class)
class AppStoreRepositoryTest {

    private lateinit var cacheDir: File
    private lateinit var db: AppStoreDatabaseHelper
    private lateinit var fakeNet: FakeNetworkClient
    private lateinit var fakePkg: FakePackageController
    private lateinit var fakeReach: FakeReachController
    private var scheduledNightly: Boolean = false
    private var nowMillis: Long = 1_765_656_000_000L

    private lateinit var repo: AppStoreRepository

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        cacheDir = Files.createTempDirectory("appstore-repo-test").toFile()
        db = AppStoreDatabaseHelper(ctx)
        fakeNet = FakeNetworkClient()
        fakePkg = FakePackageController()
        fakeReach = FakeReachController(db)
        scheduledNightly = false

        repo = AppStoreRepository(
            cacheDir = cacheDir,
            db = db,
            networkClient = fakeNet,
            packageController = fakePkg,
            reachController = fakeReach,
            syncNightlyJob = { scheduledNightly = it },
            clockMillis = { nowMillis },
        )
    }

    @Test
    fun preInstallReachDefaultsOffAndAppliesUserTogglesOnInstall() {
        fakeNet.nextIndex = sampleCatalogIndex()
        assertTrue(repo.refreshIndex().isSuccess)

        val before = repo.buildDetailState("org.atlas.maps")
        assertNotNull(before)
        assertFalse(before!!.installed)
        assertTrue(before.reachRows.all { !it.enabled })

        // User enables Location before installing, leaving Internet OFF.
        repo.toggleReach("org.atlas.maps", ReachKind.Location, true)
        val afterToggle = repo.buildDetailState("org.atlas.maps")!!
        assertEquals(true, afterToggle.reachRows.first { it.kind == ReachKind.Location }.enabled)
        assertEquals(false, afterToggle.reachRows.first { it.kind == ReachKind.Internet }.enabled)

        assertTrue(repo.installOrUpdate("org.atlas.maps").isSuccess)

        val applied = fakeReach.lastApplied["org.atlas.maps"]
        assertEquals(
            mapOf(ReachKind.Internet to false, ReachKind.Location to true),
            applied,
        )
        assertTrue("org.atlas.maps" in db.getInternetDeniedPackages())
        assertEquals(1, repo.state.value.installedApps.size)
    }

    @Test
    fun automaticUpdatesInstallNoNewReachAndHoldUpdatesAskingForMoreReach() {
        // Pre-install Bank 6.2 (Internet) and Transit 3.0.1 (Internet + Ledger).
        fakePkg.installed["org.example.bank"] = InstalledSystemPackage(
            packageName = "org.example.bank",
            label = "Bank",
            versionName = "6.2",
            versionCode = 62L,
            apkSizeBytes = 50_000_000L,
            dataSizeBytes = 12_000_000L,
            signerSha256 = BANK_SIGNER,
            requestedPermissions = listOf("android.permission.INTERNET"),
        )
        fakePkg.installed["org.example.transit"] = InstalledSystemPackage(
            packageName = "org.example.transit",
            label = "Transit",
            versionName = "3.0.1",
            versionCode = 301L,
            apkSizeBytes = 14_000_000L,
            dataSizeBytes = 4_000_000L,
            signerSha256 = TRANSIT_SIGNER,
            requestedPermissions = listOf(
                "android.permission.INTERNET",
                "android.permission.POST_NOTIFICATIONS",
            ),
        )
        fakeNet.nextIndex = sampleCatalogIndex()

        // Default: automatic updates OFF -> runs 0 updates.
        assertFalse(repo.state.value.automaticUpdates)
        assertEquals(0, repo.runAutomaticUpdates())

        // Turn automatic updates ON -> schedules nightly job.
        repo.setAutomaticUpdates(true)
        assertTrue(scheduledNightly)
        assertTrue(repo.state.value.automaticUpdates)

        // Nightly pass updates Bank (asks for nothing new) and HOLDS Transit (asks for Location).
        val count = repo.runAutomaticUpdates()
        assertEquals(1, count)
        assertEquals("6.3", fakePkg.installed.getValue("org.example.bank").versionName)
        assertEquals("3.0.1", fakePkg.installed.getValue("org.example.transit").versionName)
        assertEquals(listOf("org.example.transit"), repo.state.value.updates.map { it.packageName })

        // Turning automatic updates OFF cancels nightly job.
        repo.setAutomaticUpdates(false)
        assertFalse(scheduledNightly)
    }

    @Test
    fun softDeletePutBackAndTwoStepEraseLifecycle() {
        fakePkg.installed["org.example.weather"] = InstalledSystemPackage(
            packageName = "org.example.weather",
            label = "Weather",
            versionName = "2.4",
            versionCode = 24L,
            apkSizeBytes = 9_000_000L,
            dataSizeBytes = 5_000_000L,
            signerSha256 = BANK_SIGNER,
            requestedPermissions = listOf(
                "android.permission.INTERNET",
                "android.permission.ACCESS_FINE_LOCATION",
            ),
        )
        fakeReach.setReachEnabled("org.example.weather", ReachKind.Internet, true)
        fakeReach.setReachEnabled("org.example.weather", ReachKind.Location, false)
        repo.loadInitialState()

        // Step 1: 1-step Delete keeps APK + data disabled and moves app to Deleted.
        assertTrue(repo.softDelete("org.example.weather").isSuccess)
        assertTrue(repo.state.value.installedApps.isEmpty())
        assertEquals(1, repo.state.value.deletedApps.size)
        assertTrue("org.example.weather" in fakePkg.disabledUser)
        assertTrue("org.example.weather" !in fakePkg.uninstalled)
        assertTrue("org.example.weather" in db.getInternetDeniedPackages())

        // Put back restores enabled state AND previous reach states (Internet ON, Location OFF).
        assertTrue(repo.putBack("org.example.weather").isSuccess)
        assertEquals(1, repo.state.value.installedApps.size)
        assertTrue(repo.state.value.deletedApps.isEmpty())
        assertFalse("org.example.weather" in fakePkg.disabledUser)
        assertEquals(
            mapOf(ReachKind.Internet to true, ReachKind.Location to false),
            fakeReach.lastApplied["org.example.weather"],
        )

        // Delete again, then complete 2-step permanent Erase.
        assertTrue(repo.softDelete("org.example.weather").isSuccess)
        val erased = repo.eraseAllDeleted()
        assertTrue(erased.isSuccess)
        assertEquals(1, erased.getOrNull())
        assertTrue(repo.state.value.deletedApps.isEmpty())
        assertTrue("org.example.weather" in fakePkg.uninstalled)
        assertTrue(db.getReachPolicies("org.example.weather").isEmpty())
    }

    private fun sampleCatalogIndex(): FDroidIndex = FDroidIndex(
        repoName = "F-Droid",
        repoAddress = FDroidRepoConfig.DEFAULT_REPO_URL,
        timestamp = 1_765_656_000_000L,
        packages = linkedMapOf(
            "org.atlas.maps" to FDroidPackage(
                packageName = "org.atlas.maps",
                name = "Atlas Offline Maps",
                summary = "Maps of the world without a connection",
                description = "Offline maps.",
                authorName = "Atlas contributors",
                versions = listOf(
                    FDroidVersion(
                        versionCode = 420L,
                        versionName = "4.2",
                        apkName = "/atlas_420.apk",
                        sha256 = "a".repeat(64),
                        sizeBytes = 96_000_000L,
                        signerSha256 = ATLAS_SIGNER,
                        usesPermissions = listOf(
                            "android.permission.INTERNET",
                            "android.permission.ACCESS_FINE_LOCATION",
                        ),
                    ),
                ),
            ),
            "org.example.bank" to FDroidPackage(
                packageName = "org.example.bank",
                name = "Bank",
                summary = "Banking",
                description = "Banking app.",
                authorName = "Bank Co",
                versions = listOf(
                    FDroidVersion(
                        versionCode = 63L,
                        versionName = "6.3",
                        apkName = "/bank_63.apk",
                        sha256 = "b".repeat(64),
                        sizeBytes = 12_000_000L,
                        signerSha256 = BANK_SIGNER,
                        usesPermissions = listOf("android.permission.INTERNET"),
                    ),
                ),
            ),
            "org.example.transit" to FDroidPackage(
                packageName = "org.example.transit",
                name = "Transit",
                summary = "Timetables and maps",
                description = "Timetables.",
                authorName = "Transit contributors",
                versions = listOf(
                    FDroidVersion(
                        versionCode = 310L,
                        versionName = "3.1",
                        apkName = "/transit_310.apk",
                        sha256 = "c".repeat(64),
                        sizeBytes = 4_000_000L,
                        signerSha256 = TRANSIT_SIGNER,
                        usesPermissions = listOf(
                            "android.permission.INTERNET",
                            "android.permission.POST_NOTIFICATIONS",
                            "android.permission.ACCESS_FINE_LOCATION",
                        ),
                    ),
                ),
            ),
        ),
    )

    private class FakeNetworkClient : StoreNetworkClient {
        var nextIndex: FDroidIndex? = null

        override fun fetchVerifiedIndex(
            repoUrl: String,
            expectedCertSha256: String,
            cacheDir: File,
            previousTimestamp: Long,
        ): FDroidIndex = nextIndex ?: error("No fake index configured")

        override fun downloadVerifiedApk(
            repoUrl: String,
            version: FDroidVersion,
            destFile: File,
            isCancelled: () -> Boolean,
            onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        ): File {
            if (isCancelled()) throw CancelledDownloadException()
            destFile.parentFile?.mkdirs()
            destFile.writeText("${version.versionCode}|${version.versionName}|${version.usesPermissions.joinToString(",")}")
            onProgress(version.sizeBytes, version.sizeBytes)
            return destFile
        }
    }

    private class FakePackageController : PackageController {
        val installed = LinkedHashMap<String, InstalledSystemPackage>()
        val disabledUser = LinkedHashSet<String>()
        val uninstalled = LinkedHashSet<String>()

        override fun listUserInstalledPackages(excludedPackages: Set<String>): List<InstalledSystemPackage> =
            installed.values
                .filter { it.packageName !in excludedPackages && it.packageName !in disabledUser }
                .sortedBy { it.label.lowercase() }

        override fun getInstalledPackage(packageName: String): InstalledSystemPackage? =
            installed[packageName]

        override fun installApk(packageName: String, apkFile: File, expectedSignerSha256: String) {
            val parts = apkFile.readText().split("|", limit = 3)
            val vc = parts[0].toLong()
            val vn = parts[1]
            val perms = parts[2].split(",").filter { it.isNotBlank() }
            val prev = installed[packageName]
            installed[packageName] = InstalledSystemPackage(
                packageName = packageName,
                label = prev?.label ?: packageName,
                versionName = vn,
                versionCode = vc,
                apkSizeBytes = prev?.apkSizeBytes ?: 10_000_000L,
                dataSizeBytes = prev?.dataSizeBytes ?: 0L,
                signerSha256 = expectedSignerSha256,
                requestedPermissions = perms,
            )
            disabledUser.remove(packageName)
        }

        override fun softDeletePackage(packageName: String) {
            disabledUser.add(packageName)
        }

        override fun restorePackage(packageName: String) {
            disabledUser.remove(packageName)
        }

        override fun uninstallPackagePermanently(packageName: String) {
            disabledUser.remove(packageName)
            installed.remove(packageName)
            uninstalled.add(packageName)
        }

        override fun supportedAbis(): List<String> = listOf("arm64-v8a")

        override fun sdkInt(): Int = 36
    }

    private class FakeReachController(private val db: AppStoreDatabaseHelper) : ReachController {
        val states = LinkedHashMap<String, MutableMap<ReachKind, Boolean>>()
        val lastApplied = LinkedHashMap<String, Map<ReachKind, Boolean>>()
        var firewallReapplyCount = 0

        override fun readReachStates(
            packageName: String,
            requestedReach: List<ReachKind>,
        ): Map<ReachKind, Boolean> {
            val pkgMap = states[packageName].orEmpty()
            return requestedReach.associateWith { pkgMap[it] ?: false }
        }

        override fun setReachEnabled(packageName: String, kind: ReachKind, enabled: Boolean) {
            db.setReachPolicy(packageName, kind, enabled)
            states.getOrPut(packageName) { LinkedHashMap() }[kind] = enabled
        }

        override fun applyAllReach(packageName: String, states: Map<ReachKind, Boolean>) {
            lastApplied[packageName] = LinkedHashMap(states)
            for ((k, v) in states) {
                setReachEnabled(packageName, k, v)
            }
        }

        override fun reapplyNetworkFirewall() {
            firewallReapplyCount++
        }
    }

    companion object {
        private val ATLAS_SIGNER = "1".repeat(64)
        private val BANK_SIGNER = "2".repeat(64)
        private val TRANSIT_SIGNER = "3".repeat(64)
    }
}
