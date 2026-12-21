/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.theme.VibeTheme
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

/**
 * End-to-end Robolectric tests for multi-repository AppStore support (StavStore + F-Droid):
 *  - Two real signed F-Droid Index v2 repositories (`entry.jar` signed by distinct RSA keys +
 *    `index-v2.json` SHA-256 verified over loopback HTTP with real [FDroidHttpClient]).
 *  - Merge rules: higher-priority StavStore wins for uninstalled overlap and matching installed
 *    overlap; signer match routes installed updates to the matching repo; no signer match offers
 *    no update and explains plainly on the detail screen.
 *  - One repository unreachable (e.g. StavStore off VPN, or F-Droid down) never hides the other
 *    and surfaces a plain-word per-repo error without substituting APKs across repos.
 *  - `com.stavmail.mail` updates come strictly from StavStore; `updateAllManual` and
 *    `runAutomaticUpdates` (NightlyUpdateJobService) cover both repos.
 *  - SQLite v1 -> v2 upgrade preserves existing F-Droid timestamp, automatic-updates flag,
 *    last-checked time, reach policies, and deleted apps.
 */
@RunWith(RobolectricTestRunner::class)
class MultiRepoAppStoreTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var ctx: Context
    private lateinit var cacheDir: File
    private lateinit var db: AppStoreDatabaseHelper
    private lateinit var fakePkg: RecordingPackageController
    private lateinit var fakeReach: RecordingReachController
    private val servers = ArrayList<LoopbackHttpServer>()
    private var nowMillis = 1_765_700_000_000L

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        cacheDir = Files.createTempDirectory("appstore-multirepo-test").toFile()
        db = AppStoreDatabaseHelper(ctx, "multirepo_${System.nanoTime()}.db")
        fakePkg = RecordingPackageController()
        fakeReach = RecordingReachController(db)
    }

    @After
    fun tearDown() {
        for (s in servers) {
            runCatching { s.stop() }
        }
        servers.clear()
        runCatching { db.close() }
        cacheDir.deleteRecursively()
    }

    @Test
    fun signedTwoReposFetchVerifyIndependentlyAndCacheSeparately() {
        val stavMailApk = "12|1.2|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)
        val ntfyStavApk = "105|1.17.0|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)
        val ntfyFdroidApk = "106|1.18.0|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)
        val mapsApk = "420|4.2|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)

        val stavServer = startSignedRepoServer(
            alias = "stavstore",
            keystore = stavKeystore,
            timestamp = 1_765_690_000_000L,
            indexJson = buildStavStoreIndexJson(
                stavMailSha = FDroidSignatureVerifier.sha256Hex(stavMailApk),
                stavMailSize = stavMailApk.size.toLong(),
                ntfySha = FDroidSignatureVerifier.sha256Hex(ntfyStavApk),
                ntfySize = ntfyStavApk.size.toLong(),
                ntfySigner = SHARED_NTFY_SIGNER,
            ),
            apks = mapOf(
                "/com.stavmail.mail_12.apk" to stavMailApk,
                "/io.heckel.ntfy_105.apk" to ntfyStavApk,
            ),
        )
        val fdroidServer = startSignedRepoServer(
            alias = "fdroid",
            keystore = fdroidKeystore,
            timestamp = 1_765_680_000_000L,
            indexJson = buildFDroidIndexJson(
                ntfySha = FDroidSignatureVerifier.sha256Hex(ntfyFdroidApk),
                ntfySize = ntfyFdroidApk.size.toLong(),
                ntfySigner = SHARED_NTFY_SIGNER,
                mapsSha = FDroidSignatureVerifier.sha256Hex(mapsApk),
                mapsSize = mapsApk.size.toLong(),
            ),
            apks = mapOf(
                "/io.heckel.ntfy_106.apk" to ntfyFdroidApk,
                "/org.atlas.maps_420.apk" to mapsApk,
            ),
        )

        val repo = createRepository(stavServer.url, fdroidServer.url)
        val refresh = repo.refreshIndex()
        assertTrue("Expected both signed repos to succeed", refresh.isSuccess)
        assertEquals(setOf("stavstore", "fdroid"), refresh.getOrNull()?.keys)
        assertTrue(repo.state.value.repoErrors.isEmpty())

        // Per-repo cache files exist separately.
        assertTrue(File(cacheDir, "repos/stavstore/index-v2.json").isFile)
        assertTrue(File(cacheDir, "repos/fdroid/index-v2.json").isFile)

        // Per-repo timestamps persisted independently in repo_meta.
        assertEquals(1_765_690_000_000L, db.getRepoIndexTimestamp("stavstore"))
        assertEquals(1_765_680_000_000L, db.getRepoIndexTimestamp("fdroid"))

        // Per-repo anti-rollback: an older StavStore index is rejected without breaking F-Droid.
        val rolledBackStav = startSignedRepoServer(
            alias = "stavstore",
            keystore = stavKeystore,
            timestamp = 1_765_689_000_000L, // older than 1_765_690_000_000L!
            indexJson = buildStavStoreIndexJson(
                stavMailSha = FDroidSignatureVerifier.sha256Hex(stavMailApk),
                stavMailSize = stavMailApk.size.toLong(),
                ntfySha = FDroidSignatureVerifier.sha256Hex(ntfyStavApk),
                ntfySize = ntfyStavApk.size.toLong(),
                ntfySigner = SHARED_NTFY_SIGNER,
            ),
            apks = emptyMap(),
        )
        val rollbackRepo = createRepository(rolledBackStav.url, fdroidServer.url)
        val rollbackRes = rollbackRepo.refreshIndex()
        assertTrue(rollbackRes.isSuccess)
        assertEquals(setOf("fdroid"), rollbackRes.getOrNull()?.keys)
        assertTrue(
            rollbackRepo.state.value.repoErrors["stavstore"].orEmpty().contains("could not be verified"),
        )
        assertNull(rollbackRepo.state.value.repoErrors["fdroid"])
        assertEquals(1_765_690_000_000L, db.getRepoIndexTimestamp("stavstore"))

        // Cross-repo key mismatch must fail verification for stavstore without breaking fdroid.
        val wrongKeyRepo = createRepository(
            stavUrl = fdroidServer.url, // signed with fdroid key, pinned to stavstore key!
            fdroidUrl = fdroidServer.url,
        )
        val partial = wrongKeyRepo.refreshIndex()
        assertTrue(partial.isSuccess)
        assertEquals(setOf("fdroid"), partial.getOrNull()?.keys)
        val stavErr = wrongKeyRepo.state.value.repoErrors["stavstore"]
        assertNotNull(stavErr)
        assertTrue("Expected verification error, got: $stavErr", stavErr!!.contains("could not be verified"))
        assertNull(wrongKeyRepo.state.value.repoErrors["fdroid"])
    }

    @Test
    fun mergeRulesPrioritySignerMatchNoMatchAndStavMailOnlyFromStavStore() {
        val stavMailApk = "12|1.2|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)
        val ntfyStavApk = "105|1.17.0|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)
        val ntfyFdroidApk = "106|1.18.0|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)
        val fdroidAppStavApk = "2000060|1.22|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)
        val fdroidAppOfficialApk = "2000059|1.21|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)
        val mapsApk = "420|4.2|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)

        val stavServer = startSignedRepoServer(
            alias = "stavstore",
            keystore = stavKeystore,
            timestamp = 1_765_690_000_000L,
            indexJson = buildStavStoreIndexJson(
                stavMailSha = FDroidSignatureVerifier.sha256Hex(stavMailApk),
                stavMailSize = stavMailApk.size.toLong(),
                ntfySha = FDroidSignatureVerifier.sha256Hex(ntfyStavApk),
                ntfySize = ntfyStavApk.size.toLong(),
                ntfySigner = SHARED_NTFY_SIGNER,
                fdroidAppSha = FDroidSignatureVerifier.sha256Hex(fdroidAppStavApk),
                fdroidAppSize = fdroidAppStavApk.size.toLong(),
                fdroidAppSigner = STAV_ONLY_FDROID_SIGNER,
            ),
            apks = mapOf(
                "/com.stavmail.mail_12.apk" to stavMailApk,
                "/io.heckel.ntfy_105.apk" to ntfyStavApk,
                "/org.fdroid.fdroid_2000060.apk" to fdroidAppStavApk,
            ),
        )
        val fdroidServer = startSignedRepoServer(
            alias = "fdroid",
            keystore = fdroidKeystore,
            timestamp = 1_765_680_000_000L,
            indexJson = buildFDroidIndexJson(
                ntfySha = FDroidSignatureVerifier.sha256Hex(ntfyFdroidApk),
                ntfySize = ntfyFdroidApk.size.toLong(),
                ntfySigner = SHARED_NTFY_SIGNER,
                fdroidAppSha = FDroidSignatureVerifier.sha256Hex(fdroidAppOfficialApk),
                fdroidAppSize = fdroidAppOfficialApk.size.toLong(),
                fdroidAppSigner = OFFICIAL_FDROID_APP_SIGNER,
                mapsSha = FDroidSignatureVerifier.sha256Hex(mapsApk),
                mapsSize = mapsApk.size.toLong(),
            ),
            apks = mapOf(
                "/io.heckel.ntfy_106.apk" to ntfyFdroidApk,
                "/org.fdroid.fdroid_2000059.apk" to fdroidAppOfficialApk,
                "/org.atlas.maps_420.apk" to mapsApk,
            ),
        )

        // 1. Preinstalled StavMail (v11, real apks.txt signer) -> updates from StavStore only.
        fakePkg.installed["com.stavmail.mail"] = InstalledSystemPackage(
            packageName = "com.stavmail.mail",
            label = "StavMail",
            versionName = "1.1",
            versionCode = 11L,
            apkSizeBytes = 14_000_000L,
            dataSizeBytes = 2_000_000L,
            signerSha256 = STAVMAIL_SIGNER,
            requestedPermissions = listOf("android.permission.INTERNET"),
        )
        // 2. Installed org.fdroid.fdroid signed by OFFICIAL_FDROID_APP_SIGNER -> matches F-Droid only.
        fakePkg.installed["org.fdroid.fdroid"] = InstalledSystemPackage(
            packageName = "org.fdroid.fdroid",
            label = "F-Droid",
            versionName = "1.20",
            versionCode = 2000053L,
            apkSizeBytes = 9_000_000L,
            dataSizeBytes = 1_000_000L,
            signerSha256 = OFFICIAL_FDROID_APP_SIGNER,
            requestedPermissions = listOf("android.permission.INTERNET"),
        )
        // 3. Installed org.atlas.maps signed by a foreign key -> NO repo matches signer.
        fakePkg.installed["org.atlas.maps"] = InstalledSystemPackage(
            packageName = "org.atlas.maps",
            label = "Atlas Offline Maps",
            versionName = "4.0",
            versionCode = 400L,
            apkSizeBytes = 50_000_000L,
            dataSizeBytes = 5_000_000L,
            signerSha256 = FOREIGN_SIGNER,
            requestedPermissions = listOf("android.permission.INTERNET"),
        )

        val repo = createRepository(stavServer.url, fdroidServer.url)
        assertTrue(repo.refreshIndex().isSuccess)

        // Not-installed overlap (io.heckel.ntfy): deduplicated in search, StavStore wins.
        val ntfySearch = repo.searchRows("ntfy")
        assertEquals(1, ntfySearch.size)
        val ntfyDetail = repo.buildDetailState("io.heckel.ntfy")
        assertNotNull(ntfyDetail)
        assertEquals("stavstore", ntfyDetail!!.sourceRepoId)
        assertEquals("StavStore", ntfyDetail.sourceRepoName)
        assertEquals("1.17.0", ntfyDetail.versionName)

        // Installing not-installed io.heckel.ntfy downloads strictly from StavStore.
        assertTrue(repo.installOrUpdate("io.heckel.ntfy").isSuccess)
        assertTrue("/io.heckel.ntfy_105.apk" in stavServer.requestedPaths)
        assertFalse("/io.heckel.ntfy_106.apk" in fdroidServer.requestedPaths)

        // Now io.heckel.ntfy is installed at v105 with SHARED_NTFY_SIGNER (both repos match signer,
        // StavStore has priority and is at v105 -> up to date from StavStore, never jumps to F-Droid v106).
        val ntfyInstalledDetail = repo.buildDetailState("io.heckel.ntfy")!!
        assertEquals("StavStore", ntfyInstalledDetail.sourceRepoName)
        assertNull(ntfyInstalledDetail.update)

        // StavMail update comes strictly from StavStore; F-Droid app update comes from F-Droid;
        // Atlas (foreign signer) has NO update and explains plainly on detail screen.
        val updatesByPkg = repo.state.value.updates.associateBy { it.packageName }
        assertEquals(setOf("com.stavmail.mail", "org.fdroid.fdroid"), updatesByPkg.keys)
        assertEquals("stavstore", updatesByPkg.getValue("com.stavmail.mail").repoId)
        assertEquals("StavStore", updatesByPkg.getValue("com.stavmail.mail").repoDisplayName)
        assertEquals("fdroid", updatesByPkg.getValue("org.fdroid.fdroid").repoId)
        assertEquals("F-Droid", updatesByPkg.getValue("org.fdroid.fdroid").repoDisplayName)

        val stavMailDetail = repo.buildDetailState("com.stavmail.mail")!!
        assertEquals("StavStore", stavMailDetail.sourceRepoName)
        assertNull(stavMailDetail.signerMismatchNote)

        val fdroidDetail = repo.buildDetailState("org.fdroid.fdroid")!!
        assertEquals("F-Droid", fdroidDetail.sourceRepoName)
        assertNull(fdroidDetail.signerMismatchNote)

        val atlasDetail = repo.buildDetailState("org.atlas.maps")!!
        assertNull(atlasDetail.update)
        assertNull(atlasDetail.sourceRepoName)
        assertEquals(
            "No update available. This copy has a different signing key from F-Droid.",
            atlasDetail.signerMismatchNote,
        )
        assertTrue(repo.installOrUpdate("org.atlas.maps").isFailure)
        assertFalse("/org.atlas.maps_420.apk" in fdroidServer.requestedPaths)

        // "Update all" updates BOTH StavMail (from StavStore) and F-Droid (from F-Droid).
        repo.updateAllManual()
        assertEquals(12L, fakePkg.installed.getValue("com.stavmail.mail").versionCode)
        assertEquals(2000059L, fakePkg.installed.getValue("org.fdroid.fdroid").versionCode)
        assertTrue("/com.stavmail.mail_12.apk" in stavServer.requestedPaths)
        assertTrue("/org.fdroid.fdroid_2000059.apk" in fdroidServer.requestedPaths)
        assertTrue(repo.state.value.updates.isEmpty())
    }

    @Test
    fun oneRepoUnreachableDoesNotHideTheOtherAndNightlyCoversBothRepos() {
        val stavMailApk = "12|1.2|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)
        val ntfyApk = "105|1.17.0|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)
        val mapsApk = "420|4.2|android.permission.INTERNET".toByteArray(StandardCharsets.UTF_8)

        val stavServer = startSignedRepoServer(
            alias = "stavstore",
            keystore = stavKeystore,
            timestamp = 1_765_690_000_000L,
            indexJson = buildStavStoreIndexJson(
                stavMailSha = FDroidSignatureVerifier.sha256Hex(stavMailApk),
                stavMailSize = stavMailApk.size.toLong(),
                ntfySha = FDroidSignatureVerifier.sha256Hex(ntfyApk),
                ntfySize = ntfyApk.size.toLong(),
                ntfySigner = SHARED_NTFY_SIGNER,
            ),
            apks = mapOf(
                "/com.stavmail.mail_12.apk" to stavMailApk,
                "/io.heckel.ntfy_105.apk" to ntfyApk,
            ),
        )
        val fdroidServer = startSignedRepoServer(
            alias = "fdroid",
            keystore = fdroidKeystore,
            timestamp = 1_765_680_000_000L,
            indexJson = buildFDroidIndexJson(
                ntfySha = FDroidSignatureVerifier.sha256Hex(ntfyApk),
                ntfySize = ntfyApk.size.toLong(),
                ntfySigner = SHARED_NTFY_SIGNER,
                mapsSha = FDroidSignatureVerifier.sha256Hex(mapsApk),
                mapsSize = mapsApk.size.toLong(),
            ),
            apks = mapOf(
                "/io.heckel.ntfy_106.apk" to ntfyApk,
                "/org.atlas.maps_420.apk" to mapsApk,
            ),
        )

        val deadPort = unusedLoopbackPort()
        val deadUrl = "http://127.0.0.1:$deadPort/repo"

        // Pre-install StavMail (StavStore) and Atlas Maps (F-Droid).
        fakePkg.installed["com.stavmail.mail"] = InstalledSystemPackage(
            packageName = "com.stavmail.mail",
            label = "StavMail",
            versionName = "1.1",
            versionCode = 11L,
            apkSizeBytes = 14_000_000L,
            dataSizeBytes = 2_000_000L,
            signerSha256 = STAVMAIL_SIGNER,
            requestedPermissions = listOf("android.permission.INTERNET"),
        )
        fakePkg.installed["org.atlas.maps"] = InstalledSystemPackage(
            packageName = "org.atlas.maps",
            label = "Atlas Offline Maps",
            versionName = "4.1",
            versionCode = 410L,
            apkSizeBytes = 50_000_000L,
            dataSizeBytes = 5_000_000L,
            signerSha256 = ATLAS_SIGNER,
            requestedPermissions = listOf("android.permission.INTERNET"),
        )

        // Scenario A: StavStore away from VPN (unreachable), F-Droid reachable.
        val offVpnRepo = createRepository(stavUrl = deadUrl, fdroidUrl = fdroidServer.url)
        offVpnRepo.setAutomaticUpdates(true)
        assertTrue(offVpnRepo.refreshIndex().isSuccess)
        assertEquals(
            "StavStore not reachable. It needs the VPN.",
            offVpnRepo.state.value.repoErrors["stavstore"],
        )
        assertNull(offVpnRepo.state.value.repoErrors["fdroid"])
        assertTrue(offVpnRepo.searchRows("atlas").isNotEmpty())
        assertEquals(listOf("org.atlas.maps"), offVpnRepo.state.value.updates.map { it.packageName })

        // Nightly automatic updates still install F-Droid's eligible update while off VPN!
        assertEquals(1, offVpnRepo.runAutomaticUpdates())
        assertEquals(420L, fakePkg.installed.getValue("org.atlas.maps").versionCode)
        assertEquals(11L, fakePkg.installed.getValue("com.stavmail.mail").versionCode)

        // Scenario B: F-Droid down, StavStore reachable (on VPN).
        // Reset Atlas back to v410 to verify F-Droid doesn't update while down, while StavMail does.
        fakePkg.installed["org.atlas.maps"] = fakePkg.installed.getValue("org.atlas.maps").copy(
            versionCode = 410L,
            versionName = "4.1",
        )
        val fdroidDownCache = Files.createTempDirectory("appstore-fdown").toFile()
        try {
            val fdroidDownDb = AppStoreDatabaseHelper(ctx, "fdown_${System.nanoTime()}.db")
            val fdroidDownRepo = AppStoreRepository(
                cacheDir = fdroidDownCache,
                db = fdroidDownDb,
                networkClient = FDroidHttpClient(
                    connectTimeoutMs = 2_000,
                    readTimeoutMs = 5_000,
                    allowLoopbackHttpForTests = true,
                    clockMillis = { nowMillis },
                ),
                packageController = fakePkg,
                reachController = fakeReach,
                clockMillis = { nowMillis },
                repos = testRepos(stavServer.url, deadUrl),
            )
            fdroidDownRepo.setAutomaticUpdates(true)
            assertTrue(fdroidDownRepo.refreshIndex().isSuccess)
            assertEquals("F-Droid not reachable.", fdroidDownRepo.state.value.repoErrors["fdroid"])
            assertNull(fdroidDownRepo.state.value.repoErrors["stavstore"])
            assertEquals(listOf("com.stavmail.mail"), fdroidDownRepo.state.value.updates.map { it.packageName })

            // Nightly automatic updates install StavMail from StavStore even when F-Droid is down!
            assertEquals(1, fdroidDownRepo.runAutomaticUpdates())
            assertEquals(12L, fakePkg.installed.getValue("com.stavmail.mail").versionCode)
            assertEquals(410L, fakePkg.installed.getValue("org.atlas.maps").versionCode)
            fdroidDownDb.close()
        } finally {
            fdroidDownCache.deleteRecursively()
        }
    }

    @Test
    fun databaseUpgradeFromV1ToV2PreservesFDroidTimestampReachAndDeletedApps() {
        val dbName = "upgrade_v1_to_v2_${System.nanoTime()}.db"
        val dpCtx = ctx.createDeviceProtectedStorageContext()
        val dbFile = dpCtx.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Build an exact v1 database manually.
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { v1 ->
            v1.execSQL(
                """
                CREATE TABLE reach_policies (
                    package_name TEXT NOT NULL,
                    reach_kind TEXT NOT NULL,
                    enabled INTEGER NOT NULL,
                    PRIMARY KEY (package_name, reach_kind)
                )
                """.trimIndent(),
            )
            v1.execSQL(
                """
                CREATE TABLE deleted_apps (
                    package_name TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    version_name TEXT NOT NULL,
                    version_code INTEGER NOT NULL,
                    apk_size_bytes INTEGER NOT NULL,
                    data_size_bytes INTEGER NOT NULL,
                    kept_summary TEXT NOT NULL,
                    reach_encoded TEXT NOT NULL,
                    deleted_at_ms INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            v1.execSQL(
                """
                CREATE TABLE store_meta (
                    key TEXT PRIMARY KEY,
                    value TEXT NOT NULL
                )
                """.trimIndent(),
            )
            v1.insert("store_meta", null, ContentValues().apply {
                put("key", "index_timestamp")
                put("value", "1765656000000")
            })
            v1.insert("store_meta", null, ContentValues().apply {
                put("key", "automatic_updates")
                put("value", "1")
            })
            v1.insert("store_meta", null, ContentValues().apply {
                put("key", "last_checked_ms")
                put("value", "1765656111000")
            })
            v1.insert("reach_policies", null, ContentValues().apply {
                put("package_name", "com.stavmail.mail")
                put("reach_kind", "Internet")
                put("enabled", 1)
            })
            v1.insert("reach_policies", null, ContentValues().apply {
                put("package_name", "org.example.bank")
                put("reach_kind", "Internet")
                put("enabled", 0)
            })
            v1.insert("deleted_apps", null, ContentValues().apply {
                put("package_name", "org.example.weather")
                put("name", "Weather")
                put("version_name", "2.4")
                put("version_code", 24L)
                put("apk_size_bytes", 9_000_000L)
                put("data_size_bytes", 5_000_000L)
                put("kept_summary", "Your places")
                put("reach_encoded", "Internet=1,Location=0")
                put("deleted_at_ms", 1_765_650_000_000L)
            })
            v1.version = 1
        }

        // Open with v2 AppStoreDatabaseHelper and verify migration kept everything intact.
        val upgraded = AppStoreDatabaseHelper(ctx, dbName)
        try {
            assertEquals(2, upgraded.readableDatabase.version)
            assertEquals(1_765_656_000_000L, upgraded.getRepoIndexTimestamp("fdroid"))
            assertEquals(0L, upgraded.getRepoIndexTimestamp("stavstore"))
            assertTrue(upgraded.getAutomaticUpdatesEnabled())
            assertEquals(1_765_656_111_000L, upgraded.getLastCheckedMillis())
            assertEquals(mapOf(ReachKind.Internet to true), upgraded.getReachPolicies("com.stavmail.mail"))
            assertEquals(mapOf(ReachKind.Internet to false), upgraded.getReachPolicies("org.example.bank"))
            assertTrue("org.example.bank" in upgraded.getInternetDeniedPackages())

            val deleted = upgraded.listDeletedApps()
            assertEquals(1, deleted.size)
            assertEquals("org.example.weather", deleted[0].packageName)
            assertEquals("Weather", deleted[0].name)
            assertEquals(
                mapOf(ReachKind.Internet to true, ReachKind.Location to false),
                deleted[0].reachStates,
            )

            // Updating stavstore timestamp leaves fdroid's migrated timestamp untouched.
            upgraded.setRepoIndexTimestamp("stavstore", 1_765_700_000_000L, checkedAtMillis = 1_765_700_001_000L)
            assertEquals(1_765_700_000_000L, upgraded.getRepoIndexTimestamp("stavstore"))
            assertEquals(1_765_656_000_000L, upgraded.getRepoIndexTimestamp("fdroid"))
        } finally {
            upgraded.close()
        }
    }

    @Test
    fun uiDetailScreenDisplaysSourceLineForStavStoreAndFDroid() {
        val stavDetail = AppDetailState(
            packageName = "com.stavmail.mail",
            name = "StavMail",
            installed = true,
            versionName = "1.1",
            sizeBytes = 14_000_000L,
            description = "Owner mail client.",
            authorName = "Stavros",
            antiFeatures = emptyList(),
            reachRows = emptyList(),
            sourceRepoId = "stavstore",
            sourceRepoName = "StavStore",
        )
        val fdroidDetail = AppDetailState(
            packageName = "org.atlas.maps",
            name = "Atlas Offline Maps",
            installed = false,
            versionName = "4.2",
            sizeBytes = 96_000_000L,
            description = "Offline maps.",
            authorName = "Atlas contributors",
            antiFeatures = emptyList(),
            reachRows = emptyList(),
            sourceRepoId = "fdroid",
            sourceRepoName = "F-Droid",
        )
        val active = androidx.compose.runtime.mutableStateOf(stavDetail)
        composeRule.setContent {
            VibeTheme {
                AppStoreAppDetailContent(detail = active.value, backDestination = "App store")
            }
        }
        composeRule.onNodeWithText("From StavStore").assertIsDisplayed()

        composeRule.runOnIdle { active.value = fdroidDetail }
        composeRule.onNodeWithText("From F-Droid").assertIsDisplayed()
    }

    @Test
    fun uiRendersSignerMismatchPlainlyAndShowsVpnErrorAlongsideReachableUpdates() {
        val mismatchDetail = AppDetailState(
            packageName = "io.heckel.ntfy",
            name = "ntfy",
            installed = true,
            versionName = "1.16.0",
            sizeBytes = 8_000_000L,
            description = "Push notifications.",
            authorName = "ntfy",
            antiFeatures = emptyList(),
            reachRows = emptyList(),
            signerMismatchNote = AppStoreFormatting.formatSignerMismatchNote(listOf("StavStore", "F-Droid")),
        )
        composeRule.setContent {
            VibeTheme {
                AppStoreAppDetailContent(detail = mismatchDetail, backDestination = "App store")
            }
        }
        composeRule.onNodeWithText(
            "No update available. This copy has a different signing key from StavStore and F-Droid.",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Update").assertDoesNotExist()
    }

    @Test
    fun uiUpdatesScreenShowsPerRepoVpnErrorWithoutHidingReachableFDroidUpdate() {
        composeRule.setContent {
            VibeTheme {
                AppStoreUpdatesContent(
                    updates = listOf(
                        UpdateCandidate(
                            packageName = "org.atlas.maps",
                            name = "Atlas Offline Maps",
                            fromVersionName = "4.1",
                            toVersionName = "4.2",
                            toVersionCode = 420L,
                            downloadSizeBytes = 10_000_000L,
                            apkName = "/org.atlas.maps_420.apk",
                            sha256 = "a".repeat(64),
                            signerSha256 = ATLAS_SIGNER,
                            newReach = emptyList(),
                            repoId = "fdroid",
                            repoDisplayName = "F-Droid",
                        ),
                    ),
                    automaticUpdates = false,
                    lastCheckedMillis = nowMillis,
                    nowMillis = nowMillis,
                    zone = ZoneId.of("UTC"),
                    indexLoaded = true,
                    repoErrors = listOf("StavStore not reachable. It needs the VPN."),
                )
            }
        }
        composeRule.onNodeWithText("StavStore not reachable. It needs the VPN.").assertIsDisplayed()
        composeRule.onNodeWithText("Atlas Offline Maps").assertIsDisplayed()
    }

    private fun testRepos(stavUrl: String, fdroidUrl: String): List<StoreRepoSpec> = listOf(
        FDroidRepoConfig.STAVSTORE.copy(url = stavUrl, certSha256 = stavCertSha256),
        FDroidRepoConfig.FDROID.copy(url = fdroidUrl, certSha256 = fdroidCertSha256),
    )

    private fun createRepository(stavUrl: String, fdroidUrl: String): AppStoreRepository =
        AppStoreRepository(
            cacheDir = cacheDir,
            db = db,
            networkClient = FDroidHttpClient(
                connectTimeoutMs = 2_000,
                readTimeoutMs = 5_000,
                allowLoopbackHttpForTests = true,
                clockMillis = { nowMillis },
            ),
            packageController = fakePkg,
            reachController = fakeReach,
            clockMillis = { nowMillis },
            repos = testRepos(stavUrl, fdroidUrl),
        )

    private data class SignedRepoServer(
        val url: String,
        val requestedPaths: CopyOnWriteArrayList<String>,
    )

    private fun startSignedRepoServer(
        alias: String,
        keystore: File,
        timestamp: Long,
        indexJson: String,
        apks: Map<String, ByteArray>,
    ): SignedRepoServer {
        val indexBytes = indexJson.toByteArray(StandardCharsets.UTF_8)
        val indexSha256 = FDroidSignatureVerifier.sha256Hex(indexBytes)
        val entryJson = """
            {
              "timestamp": $timestamp,
              "version": 20002,
              "maxAge": 14,
              "index": {
                "name": "/index-v2.json",
                "sha256": "$indexSha256",
                "size": ${indexBytes.size},
                "numPackages": 3
              }
            }
        """.trimIndent()

        val jarDir = Files.createTempDirectory("signed-entry-jar").toFile()
        val signedJarBytes: ByteArray = try {
            val jarFile = File(jarDir, "entry.jar")
            JarOutputStream(FileOutputStream(jarFile)).use { jos ->
                jos.putNextEntry(JarEntry("entry.json"))
                jos.write(entryJson.toByteArray(StandardCharsets.UTF_8))
                jos.closeEntry()
            }
            runTool(
                File(jdkBin, "jarsigner").absolutePath,
                "-keystore", keystore.absolutePath,
                "-storepass", "changeit",
                "-keypass", "changeit",
                jarFile.absolutePath,
                alias,
            )
            jarFile.readBytes()
        } finally {
            jarDir.deleteRecursively()
        }

        val paths = CopyOnWriteArrayList<String>()
        val server = LoopbackHttpServer { reqPath ->
            val rel = reqPath.removePrefix("/repo")
            paths.add(rel)
            when (rel) {
                "/entry.jar" -> signedJarBytes
                "/index-v2.json" -> indexBytes
                else -> apks[rel]
            }
        }
        server.start()
        servers.add(server)
        return SignedRepoServer(
            url = "http://127.0.0.1:${server.port}/repo",
            requestedPaths = paths,
        )
    }

    private fun unusedLoopbackPort(): Int =
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }

    /** Minimal loopback HTTP/1.1 server using only `java.net.ServerSocket`. */
    private class LoopbackHttpServer(
        private val handler: (path: String) -> ByteArray?,
    ) {
        private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        val port: Int = socket.localPort

        fun start() {
            Thread({
                while (running.get()) {
                    val client = try {
                        socket.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    Thread({
                        client.use { conn ->
                            runCatching {
                                val reader = BufferedReader(InputStreamReader(conn.getInputStream(), StandardCharsets.US_ASCII))
                                val requestLine = reader.readLine() ?: return@use
                                // Drain request headers.
                                while (true) {
                                    val line = reader.readLine() ?: break
                                    if (line.isEmpty()) break
                                }
                                val path = requestLine.split(" ").getOrNull(1)?.substringBefore("?") ?: "/"
                                val body = handler(path)
                                val out = conn.getOutputStream()
                                if (body == null) {
                                    out.write(
                                        "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                                            .toByteArray(StandardCharsets.US_ASCII),
                                    )
                                } else {
                                    val headers = "HTTP/1.1 200 OK\r\n" +
                                        "Content-Length: ${body.size}\r\n" +
                                        "Connection: close\r\n\r\n"
                                    out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                                    out.write(body)
                                }
                                out.flush()
                            }
                        }
                    }, "LoopbackHttpWorker").apply { isDaemon = true }.start()
                }
            }, "LoopbackHttpAccept").apply { isDaemon = true }.start()
        }

        fun stop() {
            running.set(false)
            runCatching { socket.close() }
        }
    }

    private fun buildStavStoreIndexJson(
        stavMailSha: String,
        stavMailSize: Long,
        ntfySha: String,
        ntfySize: Long,
        ntfySigner: String,
        fdroidAppSha: String? = null,
        fdroidAppSize: Long = 0L,
        fdroidAppSigner: String = "",
    ): String {
        val fdroidEntry = if (fdroidAppSha != null) {
            """
            ,
            "org.fdroid.fdroid": {
              "metadata": {
                "name": {"en-US": "F-Droid"},
                "summary": {"en-US": "F-Droid via StavStore"},
                "description": {"en-US": "F-Droid copy in StavStore."},
                "authorName": "F-Droid"
              },
              "versions": {
                "v2000060": {
                  "file": {"name": "/org.fdroid.fdroid_2000060.apk", "sha256": "$fdroidAppSha", "size": $fdroidAppSize},
                  "manifest": {
                    "versionName": "1.22",
                    "versionCode": 2000060,
                    "usesSdk": {"minSdkVersion": 26, "targetSdkVersion": 35},
                    "signer": {"sha256": ["$fdroidAppSigner"]},
                    "usesPermission": [{"name": "android.permission.INTERNET"}]
                  }
                }
              }
            }
            """.trimIndent()
        } else {
            ""
        }
        return """
            {
              "repo": {
                "name": {"en-US": "StavStore"},
                "address": "https://apk.lan.stavros.fi/fdroid/repo",
                "timestamp": 1765690000000
              },
              "packages": {
                "com.stavmail.mail": {
                  "metadata": {
                    "name": {"en-GB": "StavMail"},
                    "summary": {"en-GB": "Owner mail app"},
                    "description": {"en-GB": "FOSS email client from StavStore."},
                    "authorName": "Stavros"
                  },
                  "versions": {
                    "v12": {
                      "file": {"name": "/com.stavmail.mail_12.apk", "sha256": "$stavMailSha", "size": $stavMailSize},
                      "manifest": {
                        "versionName": "1.2",
                        "versionCode": 12,
                        "usesSdk": {"minSdkVersion": 26, "targetSdkVersion": 35},
                        "signer": {"sha256": ["$STAVMAIL_SIGNER"]},
                        "usesPermission": [{"name": "android.permission.INTERNET"}]
                      }
                    }
                  }
                },
                "io.heckel.ntfy": {
                  "metadata": {
                    "name": {"en-GB": "ntfy"},
                    "summary": {"en-GB": "Push notifications from StavStore"},
                    "description": {"en-GB": "StavStore build of ntfy."},
                    "authorName": "Philipp C. Heckel"
                  },
                  "versions": {
                    "v105": {
                      "file": {"name": "/io.heckel.ntfy_105.apk", "sha256": "$ntfySha", "size": $ntfySize},
                      "manifest": {
                        "versionName": "1.17.0",
                        "versionCode": 105,
                        "usesSdk": {"minSdkVersion": 26, "targetSdkVersion": 35},
                        "signer": {"sha256": ["$ntfySigner"]},
                        "usesPermission": [{"name": "android.permission.INTERNET"}]
                      }
                    }
                  }
                }
                $fdroidEntry
              }
            }
        """.trimIndent()
    }

    private fun buildFDroidIndexJson(
        ntfySha: String,
        ntfySize: Long,
        ntfySigner: String,
        mapsSha: String,
        mapsSize: Long,
        fdroidAppSha: String? = null,
        fdroidAppSize: Long = 0L,
        fdroidAppSigner: String = "",
    ): String {
        val fdroidEntry = if (fdroidAppSha != null) {
            """
            ,
            "org.fdroid.fdroid": {
              "metadata": {
                "name": {"en-US": "F-Droid"},
                "summary": {"en-US": "Official F-Droid client"},
                "description": {"en-US": "Official F-Droid."},
                "authorName": "F-Droid"
              },
              "versions": {
                "v2000059": {
                  "file": {"name": "/org.fdroid.fdroid_2000059.apk", "sha256": "$fdroidAppSha", "size": $fdroidAppSize},
                  "manifest": {
                    "versionName": "1.21",
                    "versionCode": 2000059,
                    "usesSdk": {"minSdkVersion": 26, "targetSdkVersion": 35},
                    "signer": {"sha256": ["$fdroidAppSigner"]},
                    "usesPermission": [{"name": "android.permission.INTERNET"}]
                  }
                }
              }
            }
            """.trimIndent()
        } else {
            ""
        }
        return """
            {
              "repo": {
                "name": {"en-US": "F-Droid"},
                "address": "https://f-droid.org/repo",
                "timestamp": 1765680000000
              },
              "packages": {
                "io.heckel.ntfy": {
                  "metadata": {
                    "name": {"en-GB": "ntfy"},
                    "summary": {"en-GB": "Push notifications from F-Droid"},
                    "description": {"en-GB": "F-Droid build of ntfy."},
                    "authorName": "Philipp C. Heckel"
                  },
                  "versions": {
                    "v106": {
                      "file": {"name": "/io.heckel.ntfy_106.apk", "sha256": "$ntfySha", "size": $ntfySize},
                      "manifest": {
                        "versionName": "1.18.0",
                        "versionCode": 106,
                        "usesSdk": {"minSdkVersion": 26, "targetSdkVersion": 35},
                        "signer": {"sha256": ["$ntfySigner"]},
                        "usesPermission": [{"name": "android.permission.INTERNET"}]
                      }
                    }
                  }
                },
                "org.atlas.maps": {
                  "metadata": {
                    "name": {"en-GB": "Atlas Offline Maps"},
                    "summary": {"en-GB": "Maps without a connection"},
                    "description": {"en-GB": "Offline maps."},
                    "authorName": "Atlas contributors"
                  },
                  "versions": {
                    "v420": {
                      "file": {"name": "/org.atlas.maps_420.apk", "sha256": "$mapsSha", "size": $mapsSize},
                      "manifest": {
                        "versionName": "4.2",
                        "versionCode": 420,
                        "usesSdk": {"minSdkVersion": 26, "targetSdkVersion": 35},
                        "signer": {"sha256": ["$ATLAS_SIGNER"]},
                        "usesPermission": [{"name": "android.permission.INTERNET"}]
                      }
                    }
                  }
                }
                $fdroidEntry
              }
            }
        """.trimIndent()
    }

    private class RecordingPackageController : PackageController {
        val installed = LinkedHashMap<String, InstalledSystemPackage>()

        override fun listUserInstalledPackages(excludedPackages: Set<String>): List<InstalledSystemPackage> =
            installed.values.filter { it.packageName !in excludedPackages }.sortedBy { it.label.lowercase() }

        override fun getInstalledPackage(packageName: String): InstalledSystemPackage? = installed[packageName]

        override fun installApk(
            packageName: String,
            apkFile: File,
            expectedSignerSha256: String,
            isCancelled: () -> Boolean,
        ) {
            if (isCancelled()) throw CancelledDownloadException()
            val parts = apkFile.readText(StandardCharsets.UTF_8).split("|", limit = 3)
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
        }

        override fun softDeletePackage(packageName: String) = Unit
        override fun restorePackage(packageName: String) = Unit
        override fun uninstallPackagePermanently(packageName: String) {
            installed.remove(packageName)
        }
        override fun supportedAbis(): List<String> = listOf("arm64-v8a")
        override fun sdkInt(): Int = 36
    }

    private class RecordingReachController(private val db: AppStoreDatabaseHelper) : ReachController {
        val states = LinkedHashMap<String, MutableMap<ReachKind, Boolean?>>()

        override fun readReachStates(
            packageName: String,
            requestedReach: List<ReachKind>,
        ): Map<ReachKind, Boolean?> {
            val map = states[packageName].orEmpty()
            return requestedReach.associateWith { map[it] ?: false }
        }

        override fun setReachEnabled(packageName: String, kind: ReachKind, enabled: Boolean): Result<Unit> {
            db.setReachPolicy(packageName, kind, enabled)
            states.getOrPut(packageName) { LinkedHashMap() }[kind] = enabled
            return Result.success(Unit)
        }

        override fun applyAllReach(packageName: String, states: Map<ReachKind, Boolean>): Result<Unit> {
            for ((k, v) in states) setReachEnabled(packageName, k, v)
            return Result.success(Unit)
        }

        override fun reapplyNetworkFirewall() = Unit
    }

    companion object {
        // Real StavMail publisher signer from vendor/vibeos/prebuilts/apks.txt.
        private const val STAVMAIL_SIGNER =
            "243f53fcdcc91addd0585b53c6fea9a295b4986806971da5e00efdd6dab7b996"
        private val SHARED_NTFY_SIGNER = "1".repeat(64)
        private val STAV_ONLY_FDROID_SIGNER = "2".repeat(64)
        private val OFFICIAL_FDROID_APP_SIGNER = "3".repeat(64)
        private val ATLAS_SIGNER = "4".repeat(64)
        private val FOREIGN_SIGNER = "9".repeat(64)

        private val jdkBin: File = File(System.getProperty("java.home"), "bin")
        private lateinit var keyDir: File
        private lateinit var stavKeystore: File
        private lateinit var fdroidKeystore: File
        private lateinit var stavCertSha256: String
        private lateinit var fdroidCertSha256: String

        @BeforeClass
        @JvmStatic
        fun generateTestKeystores() {
            keyDir = Files.createTempDirectory("appstore-test-keys").toFile()
            stavKeystore = File(keyDir, "stavstore.jks")
            fdroidKeystore = File(keyDir, "fdroid.jks")
            stavCertSha256 = createKeystore(stavKeystore, "stavstore", "CN=Test StavStore")
            fdroidCertSha256 = createKeystore(fdroidKeystore, "fdroid", "CN=Test F-Droid")
        }

        @AfterClass
        @JvmStatic
        fun cleanupTestKeystores() {
            if (::keyDir.isInitialized) {
                keyDir.deleteRecursively()
            }
        }

        private fun createKeystore(keystore: File, alias: String, dname: String): String {
            runTool(
                File(jdkBin, "keytool").absolutePath,
                "-genkeypair",
                "-alias", alias,
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-validity", "365",
                "-dname", dname,
                "-keystore", keystore.absolutePath,
                "-storepass", "changeit",
                "-keypass", "changeit",
                "-storetype", "JKS",
            )
            val ks = KeyStore.getInstance("JKS")
            keystore.inputStream().use { ks.load(it, "changeit".toCharArray()) }
            val cert = ks.getCertificate(alias) as X509Certificate
            return FDroidSignatureVerifier.sha256Hex(cert.encoded)
        }

        private fun runTool(vararg args: String) {
            val proc = ProcessBuilder(*args).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            val rc = proc.waitFor()
            if (rc != 0) {
                fail("Command failed (${args.joinToString(" ")}):\n$out")
            }
        }
    }
}
