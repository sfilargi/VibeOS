/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import android.content.Intent
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.net.Uri
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * Integration tests exercising real [AppStoreRepository] and SQLite [AppStoreDatabaseHelper]:
 *  - Pre-install reach defaults all OFF, user pre-install toggle applied on install.
 *  - Permission-delta hold during nightly automatic updates.
 *  - Unified 1-step soft Delete -> Put back (restoring reach) -> 2-step permanent Erase.
 */
@RunWith(RobolectricTestRunner::class)
class AppStoreRepositoryTest {

    @get:Rule
    val composeRule = createComposeRule()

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
            repos = listOf(FDroidRepoConfig.FDROID),
        )
    }

    @Test
    fun preInstallReachDefaultsOffAndAppliesUserTogglesOnInstall() {
        fakeNet.nextIndex = sampleCatalogIndex()
        assertTrue(repo.refreshIndex().isSuccess)

        val before = repo.buildDetailState("org.atlas.maps")
        assertNotNull(before)
        assertFalse(before!!.installed)
        assertTrue(before.reachRows.all { it.enabled == false })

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
        // Pre-install Bank 6.2 (Internet) and Transit 3.0.1 (Internet + Notifications).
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

    @Test
    fun reachPoliciesArePrePersistedBeforeInstallAndRolledBackOnFailure() {
        fakeNet.nextIndex = sampleCatalogIndex()
        assertTrue(repo.refreshIndex().isSuccess)

        // Inspect DB during installApk() to confirm Internet=false is already persisted before commit.
        var policiesDuringInstall: Map<ReachKind, Boolean>? = null
        fakePkg.onInstallHook = { pkg ->
            policiesDuringInstall = db.getReachPolicies(pkg)
            throw IOException("Simulated PackageInstaller failure")
        }

        val failed = repo.installOrUpdate("org.atlas.maps")
        assertTrue(failed.isFailure)
        assertEquals(
            mapOf(ReachKind.Internet to false, ReachKind.Location to false),
            policiesDuringInstall,
        )
        // Failed fresh install must roll back pre-persisted policies.
        assertTrue(db.getReachPolicies("org.atlas.maps").isEmpty())
    }

    @Test
    fun installRejectsDowngradeBeforeDownloadAndInvalidPackageNames() {
        fakePkg.installed["org.example.bank"] = InstalledSystemPackage(
            packageName = "org.example.bank",
            label = "Bank",
            versionName = "6.3",
            versionCode = 63L,
            apkSizeBytes = 50_000_000L,
            dataSizeBytes = 12_000_000L,
            signerSha256 = BANK_SIGNER,
            requestedPermissions = listOf("android.permission.INTERNET"),
        )
        fakeNet.nextIndex = sampleCatalogIndex()
        assertTrue(repo.refreshIndex().isSuccess)

        val sameOrDowngrade = repo.installOrUpdate("org.example.bank")
        assertTrue(sameOrDowngrade.isFailure)
        assertEquals(0, fakeNet.apkDownloadCalls)

        val traversal = repo.installOrUpdate("../evil.pkg")
        assertTrue(traversal.isFailure)
        assertEquals(0, fakeNet.apkDownloadCalls)
    }

    @Test
    fun automaticUpdatesRespectCancellationAndSearchFiltersIncompatiblePackages() {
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
        val base = sampleCatalogIndex()
        val withIncompatible = base.copy(
            packages = LinkedHashMap(base.packages).apply {
                put(
                    "org.example.x86only",
                    FDroidPackage(
                        packageName = "org.example.x86only",
                        name = "Map X86 Only",
                        summary = "Incompatible map app",
                        description = "x86 only",
                        authorName = "Test",
                        versions = listOf(
                            FDroidVersion(
                                versionCode = 1L,
                                versionName = "1.0",
                                apkName = "/x86.apk",
                                sha256 = "d".repeat(64),
                                sizeBytes = 5_000_000L,
                                nativeCode = listOf("x86_64"),
                                signerSha256 = BANK_SIGNER,
                            ),
                        ),
                    ),
                )
            },
        )
        fakeNet.nextIndex = withIncompatible
        repo.setAutomaticUpdates(true)

        // Cancelled before start -> does nothing.
        assertEquals(0, repo.runAutomaticUpdates(isCancelled = { true }))
        assertEquals(0, fakeNet.apkDownloadCalls)

        // Refresh and search "map" -> incompatible x86_64-only app is excluded.
        assertTrue(repo.refreshIndex().isSuccess)
        val rows = repo.searchRows("map")
        assertFalse(rows.any { it.packageName == "org.example.x86only" })
        assertTrue(rows.any { it.packageName == "org.atlas.maps" })
    }

    @Test
    fun sdk32InstalledAppExposesNotificationsAndExternalUninstallPrunesDbRows() {
        fakePkg.installed["org.example.legacy"] = InstalledSystemPackage(
            packageName = "org.example.legacy",
            label = "Legacy App",
            versionName = "1.0",
            versionCode = 1L,
            apkSizeBytes = 3_000_000L,
            dataSizeBytes = 1_000_000L,
            signerSha256 = BANK_SIGNER,
            requestedPermissions = listOf("android.permission.INTERNET"),
            targetSdkVersion = 31,
        )
        repo.loadInitialState()
        val rec = repo.state.value.installedApps.first { it.packageName == "org.example.legacy" }
        assertTrue(ReachKind.Notifications in rec.requestedReach)

        // Soft delete, then simulate external uninstall broadcast (ACTION_PACKAGE_FULLY_REMOVED).
        assertTrue(repo.softDelete("org.example.legacy").isSuccess)
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val sharedDb = AppStoreDatabaseHelper.getInstance(ctx)
        sharedDb.saveDeletedApp(repo.state.value.deletedApps.first())
        sharedDb.setReachPolicy("org.example.legacy", ReachKind.Internet, false)

        val intent = Intent(Intent.ACTION_PACKAGE_FULLY_REMOVED, Uri.parse("package:org.example.legacy"))
        AppStoreBootReceiver().onReceive(ctx, intent)
        assertTrue(sharedDb.listDeletedApps().none { it.packageName == "org.example.legacy" })
        assertTrue(sharedDb.getReachPolicies("org.example.legacy").isEmpty())
    }

    @Test
    fun apkV3SignerExtractionPicksNewestKeyAndRejectsBlankExpectedSigner() {
        val oldSig = Signature(byteArrayOf(0x30, 0x01, 0x01))
        val newSig = Signature(byteArrayOf(0x30, 0x02, 0x02))
        val signingInfo = SigningInfo()
        Shadows.shadowOf(signingInfo).apply {
            setSignatures(arrayOf(newSig))
            setPastSigningCertificates(arrayOf(oldSig, newSig))
        }
        assertEquals(
            FDroidSignatureVerifier.sha256Hex(newSig.toByteArray()),
            AndroidPackageController.extractCurrentSignerSha256(signingInfo),
        )

        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val controller = AndroidPackageController(ctx)
        val dummyApk = File(cacheDir, "dummy.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        try {
            controller.verifyArchiveMatchesExpected(dummyApk, "org.example.dummy", "")
            fail("Expected VerificationException on blank expectedSignerSha256")
        } catch (_: FDroidSignatureVerifier.VerificationException) {
            // expected
        }
    }

    @Test
    fun systemReachEnforcesFirewallBeforeDbAndReturnsUnknownOnReadFailure() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val pkgName = ctx.packageName
        var firewallThrows = true
        var readThrows = false
        var liveRule = android.net.ConnectivityManager.FIREWALL_RULE_ALLOW
        val callOrder = ArrayList<String>()

        val controller = SystemReachController(
            context = ctx,
            db = db,
            readUidFirewallRuleOp = { _, _, _ ->
                if (readThrows) throw NoSuchMethodException("getUidFirewallRule blocked")
                liveRule
            },
            setUidFirewallRuleOp = { _, _, _, rule ->
                callOrder.add("firewall:$rule")
                if (firewallThrows) throw SecurityException("Firewall denied")
                liveRule = rule
            },
            setFirewallChainEnabledOp = { _, _, _ ->
                callOrder.add("chain:true")
            },
            setNotificationsEnabledOp = { _, _, _ -> },
            areNotificationsEnabledOp = { _, _ -> true },
        )

        // When OS firewall throws, DB must NOT be updated.
        val failRes = controller.setReachEnabled(pkgName, ReachKind.Internet, false)
        assertTrue(failRes.isFailure)
        assertTrue(db.getReachPolicies(pkgName).isEmpty())

        // Live OS state takes precedence over any stale DB row.
        db.setReachPolicy(pkgName, ReachKind.Internet, false)
        liveRule = android.net.ConnectivityManager.FIREWALL_RULE_ALLOW
        assertEquals(
            mapOf(ReachKind.Internet to true),
            controller.readReachStates(pkgName, listOf(ReachKind.Internet)),
        )

        // When OS enforcement succeeds, DB is updated afterwards.
        firewallThrows = false
        val okRes = controller.setReachEnabled(pkgName, ReachKind.Internet, false)
        assertTrue(okRes.isSuccess)
        assertEquals(mapOf(ReachKind.Internet to false), db.getReachPolicies(pkgName))
        assertEquals(
            mapOf(ReachKind.Internet to false),
            controller.readReachStates(pkgName, listOf(ReachKind.Internet)),
        )

        // When reading firewall rule fails (U-14), state is null ("Unknown"), never false.
        readThrows = true
        val unknownMap = controller.readReachStates(pkgName, listOf(ReachKind.Internet))
        assertTrue(ReachKind.Internet in unknownMap)
        assertEquals(null, unknownMap[ReachKind.Internet])
        assertEquals("Unknown.", AppStoreFormatting.formatDefaultReachStateLine(ReachKind.Internet, null))
    }

    /**
     * Owner 2026-12-22 on macan: "toggles not working". The toggle applied, but the installed
     * app's page kept showing the old value because it never recomposed.
     */
    @Test
    fun installedAppPageRedrawsWhenAReachSwitchIsTapped() {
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
        fakeReach.states["org.example.bank"] = linkedMapOf(ReachKind.Internet to false)
        repo.loadInitialState()

        composeRule.setContent {
            VibeTheme {
                AppStoreRoot(repository = repo, onFinish = {}, autoRefreshOnOpen = false)
            }
        }
        composeRule.onNodeWithText("Bank").performClick()
        composeRule.onNodeWithContentDescription("Internet").assertIsOff()

        composeRule.onNodeWithContentDescription("Internet").performClick()
        composeRule.waitUntil(5_000) { fakeReach.states["org.example.bank"]?.get(ReachKind.Internet) == true }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Internet").assertIsOn()
    }

    @Test
    fun toggleReachFailureSurfacesErrorAndPreservesLiveState() {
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
        fakeReach.states["org.example.bank"] = linkedMapOf(ReachKind.Internet to true)
        repo.loadInitialState()

        fakeReach.failNextError = SecurityException("Firewall call failed")
        val res = repo.toggleReach("org.example.bank", ReachKind.Internet, false)
        assertTrue(res.isFailure)

        val detail = repo.buildDetailState("org.example.bank")!!
        assertEquals(true, detail.reachRows.first { it.kind == ReachKind.Internet }.enabled)
        assertNotNull(detail.errorMessage)
        assertTrue(detail.errorMessage!!.contains("internet"))
    }

    private fun sampleCatalogIndex(): FDroidIndex = FDroidIndex(
        repoName = "F-Droid",
        repoAddress = FDroidRepoConfig.FDROID.url,
        timestamp = 1_765_656_000_000L,
        repoId = FDroidRepoConfig.REPO_ID_FDROID,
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
        var apkDownloadCalls: Int = 0

        override fun fetchVerifiedIndex(
            repoUrl: String,
            expectedCertSha256: String,
            cacheDir: File,
            previousTimestamp: Long,
            isCancelled: () -> Boolean,
        ): FDroidIndex {
            if (isCancelled()) throw CancelledDownloadException()
            return nextIndex ?: error("No fake index configured")
        }

        override fun downloadVerifiedApk(
            repoUrl: String,
            version: FDroidVersion,
            destFile: File,
            isCancelled: () -> Boolean,
            onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        ): File {
            if (isCancelled()) throw CancelledDownloadException()
            apkDownloadCalls++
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
        var onInstallHook: ((String) -> Unit)? = null

        override fun listUserInstalledPackages(excludedPackages: Set<String>): List<InstalledSystemPackage> =
            installed.values
                .filter { it.packageName !in excludedPackages && it.packageName !in disabledUser }
                .sortedBy { it.label.lowercase() }

        override fun getInstalledPackage(packageName: String): InstalledSystemPackage? =
            installed[packageName]

        override fun installApk(
            packageName: String,
            apkFile: File,
            expectedSignerSha256: String,
            isCancelled: () -> Boolean,
        ) {
            if (isCancelled()) throw CancelledDownloadException()
            onInstallHook?.invoke(packageName)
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
        val states = LinkedHashMap<String, MutableMap<ReachKind, Boolean?>>()
        val lastApplied = LinkedHashMap<String, Map<ReachKind, Boolean>>()
        var firewallReapplyCount = 0
        var failNextError: Throwable? = null

        override fun readReachStates(
            packageName: String,
            requestedReach: List<ReachKind>,
        ): Map<ReachKind, Boolean?> {
            val pkgMap = states[packageName].orEmpty()
            return requestedReach.associateWith {
                if (it in pkgMap) pkgMap[it] else false
            }
        }

        override fun setReachEnabled(packageName: String, kind: ReachKind, enabled: Boolean): Result<Unit> {
            failNextError?.let { err ->
                failNextError = null
                return Result.failure(err)
            }
            db.setReachPolicy(packageName, kind, enabled)
            states.getOrPut(packageName) { LinkedHashMap() }[kind] = enabled
            return Result.success(Unit)
        }

        override fun applyAllReach(packageName: String, states: Map<ReachKind, Boolean>): Result<Unit> {
            lastApplied[packageName] = LinkedHashMap(states)
            var firstError: Throwable? = null
            for ((k, v) in states) {
                val res = setReachEnabled(packageName, k, v)
                if (res.isFailure && firstError == null) {
                    firstError = res.exceptionOrNull()
                }
            }
            return if (firstError == null) Result.success(Unit) else Result.failure(firstError)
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

    @Test
    fun legacyAppStoreDb_migratesOnceAndIsIdempotent() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val deCtx = ctx.createDeviceProtectedStorageContext()
        deCtx.deleteDatabase(AppStoreDatabaseHelper.DB_NAME)
        val legacyFile = deCtx.getDatabasePath(AppStoreDatabaseHelper.LEGACY_DB_NAME)
        legacyFile.parentFile?.mkdirs()
        AppStoreDatabaseHelper(ctx, AppStoreDatabaseHelper.LEGACY_DB_NAME).use { oldDb ->
            oldDb.setAutomaticUpdatesEnabled(true)
        }
        assertTrue(legacyFile.exists())
        AppStoreDatabaseHelper(ctx).use { migrated ->
            assertTrue(migrated.getAutomaticUpdatesEnabled())
        }
        assertFalse(legacyFile.exists())
        assertTrue(deCtx.getDatabasePath(AppStoreDatabaseHelper.DB_NAME).exists())
        AppStoreDatabaseHelper(ctx).use { second ->
            assertTrue(second.getAutomaticUpdatesEnabled())
        }
    }
}
