/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream

class FDroidSignatureAndParserTest {

    private val jdkBin: File = File(
        System.getProperty("vibeos.jdk.bin")
            ?: File(System.getProperty("java.home"), "bin").absolutePath,
    )

    @Test
    fun verifyJarEntryAcceptsValidSignatureAndRejectsWrongKeyUnsignedAndTampered() {
        val dir = Files.createTempDirectory("fdroid-sig-test").toFile()
        try {
            val keystore = File(dir, "repo.jks")
            runTool(
                File(jdkBin, "keytool").absolutePath,
                "-genkeypair",
                "-alias", "fdroid",
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-validity", "365",
                "-dname", "CN=Test F-Droid Repo, O=VibeOS",
                "-keystore", keystore.absolutePath,
                "-storepass", "changeit",
                "-keypass", "changeit",
                "-storetype", "JKS",
            )

            val ks = KeyStore.getInstance("JKS")
            keystore.inputStream().use { ks.load(it, "changeit".toCharArray()) }
            val cert = ks.getCertificate("fdroid") as X509Certificate
            val expectedSha256 = FDroidSignatureVerifier.sha256Hex(cert.encoded)

            val entryPayload = """
                {
                  "timestamp": 1765656000000,
                  "version": 20002,
                  "maxAge": 14,
                  "index": {
                    "name": "/index-v2.json",
                    "sha256": "${"a".repeat(64)}",
                    "size": 12345,
                    "numPackages": 2
                  }
                }
            """.trimIndent()

            // 1. Unsigned JAR must fail.
            val unsignedJar = File(dir, "unsigned.jar")
            writeSimpleJar(unsignedJar, "entry.json", entryPayload.toByteArray(StandardCharsets.UTF_8))
            assertVerificationFails("unsigned JAR") {
                FDroidSignatureVerifier.verifyJarEntry(unsignedJar, "entry.json", expectedSha256)
            }

            // 2. Signed JAR passes with matching certificate fingerprint.
            val signedJar = File(dir, "entry.jar")
            unsignedJar.copyTo(signedJar, overwrite = true)
            runTool(
                File(jdkBin, "jarsigner").absolutePath,
                "-keystore", keystore.absolutePath,
                "-storepass", "changeit",
                "-keypass", "changeit",
                signedJar.absolutePath,
                "fdroid",
            )

            val verifiedBytes = FDroidSignatureVerifier.verifyJarEntry(
                signedJar,
                "entry.json",
                expectedSha256,
            )
            val parsedEntry = FDroidIndexV2Parser.parseEntryJson(
                String(verifiedBytes, StandardCharsets.UTF_8),
            )
            assertEquals(1765656000000L, parsedEntry.timestamp)
            assertEquals("/index-v2.json", parsedEntry.indexName)
            assertEquals("a".repeat(64), parsedEntry.indexSha256)
            assertEquals(2, parsedEntry.numPackages)

            // 3. Wrong certificate fingerprint must fail.
            assertVerificationFails("wrong signer fingerprint") {
                FDroidSignatureVerifier.verifyJarEntry(
                    signedJar,
                    "entry.json",
                    "f".repeat(64),
                )
            }

            // 4. Tampered entry.json inside the signed JAR must fail JAR digest verification.
            val tamperedJar = File(dir, "tampered.jar")
            rewriteJarEntry(
                source = signedJar,
                dest = tamperedJar,
                targetName = "entry.json",
                newBytes = entryPayload.replace("12345", "99999").toByteArray(StandardCharsets.UTF_8),
            )
            assertVerificationFails("tampered entry.json") {
                FDroidSignatureVerifier.verifyJarEntry(tamperedJar, "entry.json", expectedSha256)
            }

            // 5. Anti-rollback check rejects older timestamp.
            FDroidSignatureVerifier.verifyTimestampNotRolledBack(1765656000000L, 1765656000000L)
            assertVerificationFails("timestamp rollback") {
                FDroidSignatureVerifier.verifyTimestampNotRolledBack(1765655999999L, 1765656000000L)
            }

            // 6. File SHA-256 verification catches corrupted download.
            val indexFile = File(dir, "index-v2.json")
            indexFile.writeText("{\"repo\":{}}", StandardCharsets.UTF_8)
            val goodHash = FDroidSignatureVerifier.sha256Hex(indexFile)
            FDroidSignatureVerifier.verifyFileSha256(indexFile, goodHash)
            assertVerificationFails("corrupted index-v2.json") {
                FDroidSignatureVerifier.verifyFileSha256(indexFile, "0".repeat(64))
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun parseIndexV2AndSearchStrictlyAToZ() {
        val index = FDroidIndexV2Parser.parseIndexV2(SAMPLE_INDEX_V2)
        assertEquals("F-Droid", index.repoName)
        assertEquals("https://f-droid.org/repo", index.repoAddress)
        assertEquals(3, index.packages.size)

        val atlas = index.packages.getValue("org.atlas.maps")
        assertEquals("Atlas Offline Maps", atlas.name)
        assertEquals("Atlas contributors", atlas.authorName)
        assertTrue(atlas.antiFeatures.isEmpty())
        assertEquals("None", AppStoreFormatting.formatAntiFeatures(atlas.antiFeatures))
        assertEquals(
            "Maps of the whole world that work without a connection.",
            atlas.description,
        )

        val bank = index.packages.getValue("org.example.bank")
        assertEquals(listOf("NonFreeNet", "Tracking"), bank.antiFeatures)
        assertEquals(
            "Non-free network services, Tracking",
            AppStoreFormatting.formatAntiFeatures(bank.antiFeatures),
        )

        // Search returns matches strictly A to Z by display name (never ranked).
        val mapResults = FDroidIndexV2Parser.searchCatalog(index, "map")
        assertEquals(
            listOf("Atlas Offline Maps", "Transit"),
            mapResults.map { it.name },
        )

        // Unmatched query returns nothing (no fuzzy guess).
        assertTrue(FDroidIndexV2Parser.searchCatalog(index, "mapz").isEmpty())
        assertTrue(FDroidIndexV2Parser.searchCatalog(index, "   ").isEmpty())
    }

    @Test
    fun versionSelectionRespectsAbiSdkAndSigner() {
        val index = FDroidIndexV2Parser.parseIndexV2(SAMPLE_INDEX_V2)
        val atlas = index.packages.getValue("org.atlas.maps")

        val arm64 = FDroidIndexV2Parser.selectBestVersion(
            pkg = atlas,
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            sdkInt = 36,
        )
        assertNotNull(arm64)
        assertEquals(420L, arm64!!.versionCode)
        assertEquals("/org.atlas.maps_420_arm64.apk", arm64.apkName)
        assertEquals(listOf(ReachKind.Internet, ReachKind.Location), arm64.reachKinds)

        // Too-old SDK rejects version requiring SDK 28.
        val oldSdk = FDroidIndexV2Parser.selectBestVersion(
            pkg = atlas,
            supportedAbis = listOf("arm64-v8a"),
            sdkInt = 24,
        )
        assertNull(oldSdk)
    }

    @Test
    fun updatePolicyHoldsNewReachAndRejectsMismatchedSigner() {
        val index = FDroidIndexV2Parser.parseIndexV2(SAMPLE_INDEX_V2)
        val bankPkg = index.packages.getValue("org.example.bank")
        val transitPkg = index.packages.getValue("org.example.transit")

        // Bank 6.2 -> 6.3 asks for nothing new -> eligible for automatic nightly updates.
        val bankUpdate = FDroidIndexV2Parser.evaluateUpdate(
            installedPackageName = "org.example.bank",
            installedDisplayName = "Bank",
            installedVersionCode = 62L,
            installedVersionName = "6.2",
            installedSignerSha256 = BANK_SIGNER,
            installedReach = listOf(ReachKind.Internet),
            catalogPackage = bankPkg,
            supportedAbis = listOf("arm64-v8a"),
            sdkInt = 36,
        )
        assertNotNull(bankUpdate)
        assertTrue(bankUpdate!!.newReach.isEmpty())
        assertTrue(bankUpdate.autoUpdateEligible)
        assertEquals(
            "6.2 to 6.3  ·  Asks for nothing new",
            AppStoreFormatting.formatUpdateRowSubtitle(bankUpdate),
        )

        // Transit 3.0.1 -> 3.1 adds Location -> MUST hold automatic updates!
        val transitUpdate = FDroidIndexV2Parser.evaluateUpdate(
            installedPackageName = "org.example.transit",
            installedDisplayName = "Transit",
            installedVersionCode = 301L,
            installedVersionName = "3.0.1",
            installedSignerSha256 = TRANSIT_SIGNER,
            installedReach = listOf(ReachKind.Internet, ReachKind.Notifications),
            catalogPackage = transitPkg,
            supportedAbis = listOf("arm64-v8a"),
            sdkInt = 36,
        )
        assertNotNull(transitUpdate)
        assertEquals(listOf(ReachKind.Location), transitUpdate!!.newReach)
        assertFalse(transitUpdate.autoUpdateEligible)
        assertEquals(
            "3.0.1 to 3.1  ·  Asks to reach Location",
            AppStoreFormatting.formatUpdateRowSubtitle(transitUpdate),
        )

        // Wrong signer must NEVER produce an update candidate.
        val mismatched = FDroidIndexV2Parser.evaluateUpdate(
            installedPackageName = "org.example.bank",
            installedDisplayName = "Bank",
            installedVersionCode = 62L,
            installedVersionName = "6.2",
            installedSignerSha256 = "9".repeat(64),
            installedReach = listOf(ReachKind.Internet),
            catalogPackage = bankPkg,
            supportedAbis = listOf("arm64-v8a"),
            sdkInt = 36,
        )
        assertNull(mismatched)

        // Blank installed signer must fail closed (never bypass signer continuity).
        val blankInstalledSigner = FDroidIndexV2Parser.evaluateUpdate(
            installedPackageName = "org.example.bank",
            installedDisplayName = "Bank",
            installedVersionCode = 62L,
            installedVersionName = "6.2",
            installedSignerSha256 = "",
            installedReach = listOf(ReachKind.Internet),
            catalogPackage = bankPkg,
            supportedAbis = listOf("arm64-v8a"),
            sdkInt = 36,
        )
        assertNull(blankInstalledSigner)
    }

    @Test
    fun verifyMaxAgeRejectsStaleIndexAndAllowsFreshOrZeroMaxAge() {
        val entryTs = 1_765_656_000_000L
        val fiveDaysLater = entryTs + 5L * 86_400_000L
        val fifteenDaysLater = entryTs + 15L * 86_400_000L

        FDroidSignatureVerifier.verifyMaxAge(entryTs, maxAgeDays = 14, nowMillis = fiveDaysLater)
        FDroidSignatureVerifier.verifyMaxAge(entryTs, maxAgeDays = 0, nowMillis = fifteenDaysLater)
        assertVerificationFails("expired index exceeding maxAge") {
            FDroidSignatureVerifier.verifyMaxAge(entryTs, maxAgeDays = 14, nowMillis = fifteenDaysLater)
        }
    }

    @Test
    fun streamingParserSkipsUnusedSubtreesAndSelectBestVersionRejectsBlankSigner() {
        val noisyJson = """
            {
              "repo": {
                "name": {"de": "F-Droid DE", "en-GB": "F-Droid", "fr": "F-Droid FR"},
                "address": "https://f-droid.org/repo/",
                "timestamp": 1765656000000,
                "mirrors": [{"url": "https://mirror.example/repo", "countryCode": "DE"}],
                "icon": {"en-US": {"name": "/icons/repo.png", "sha256": "deadbeef"}}
              },
              "packages": {
                "org.example.unsigned": {
                  "metadata": {
                    "name": {"ja": "テスト", "en-US": "Unsigned App"},
                    "summary": {"en-US": "Missing signer"},
                    "screenshots": {"phone": {"en-US": [{"name": "/s1.png", "size": 99999}]}},
                    "categories": ["Utility", "System"]
                  },
                  "versions": {
                    "v1": {
                      "file": {
                        "name": "/unsigned_1.apk",
                        "sha256": "${"a".repeat(64)}",
                        "size": 1000
                      },
                      "manifest": {
                        "versionName": "1.0",
                        "versionCode": 1,
                        "usesSdk": {"minSdkVersion": 24, "targetSdkVersion": 32},
                        "usesPermission": [{"name": "android.permission.INTERNET"}]
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val index = FDroidIndexV2Parser.parseIndexV2(java.io.StringReader(noisyJson))
        assertEquals("F-Droid", index.repoName)
        val pkg = index.packages.getValue("org.example.unsigned")
        assertEquals("Unsigned App", pkg.name)
        assertEquals(1, pkg.versions.size)
        assertEquals(32, pkg.versions[0].targetSdkVersion)
        // SDK <= 32 implicitly exposes Notifications reach even without POST_NOTIFICATIONS.
        assertEquals(listOf(ReachKind.Internet, ReachKind.Notifications), pkg.versions[0].reachKinds)

        // Blank signer on version must fail closed in selectBestVersion().
        val selected = FDroidIndexV2Parser.selectBestVersion(
            pkg = pkg,
            supportedAbis = listOf("arm64-v8a"),
            sdkInt = 36,
        )
        assertNull(selected)
    }

    @Test
    fun locationReachExcludesBackgroundLocationAndSdk32IncludesNotifications() {
        assertFalse(
            "Location reach must not silently grant ACCESS_BACKGROUND_LOCATION",
            "android.permission.ACCESS_BACKGROUND_LOCATION" in ReachKind.Location.androidPermissions,
        )
        assertEquals(
            listOf(ReachKind.Internet, ReachKind.Notifications),
            ReachKind.fromPermissions(listOf("android.permission.INTERNET"), targetSdkVersion = 32),
        )
        assertEquals(
            listOf(ReachKind.Internet),
            ReachKind.fromPermissions(listOf("android.permission.INTERNET"), targetSdkVersion = 33),
        )
        assertEquals(ReachKind.Notifications, ReachKind.fromStoredName("Notifications"))
        assertEquals(ReachKind.Notifications, ReachKind.fromStoredName("Ledger"))
        assertEquals(
            "It can send you notifications.",
            AppStoreFormatting.formatDefaultReachStateLine(ReachKind.Notifications, true),
        )
        assertEquals(
            "It cannot send you notifications.",
            AppStoreFormatting.formatDefaultReachStateLine(ReachKind.Notifications, false),
        )
    }

    @Test
    fun defaultReposPinStavStoreAboveFDroidAndMergerEnforcesPriorityAndSignerMatch() {
        val repos = FDroidRepoConfig.DEFAULT_REPOS
        assertEquals(listOf("stavstore", "fdroid"), repos.map { it.id })
        assertEquals("https://apk.lan.stavros.fi/fdroid/repo", FDroidRepoConfig.STAVSTORE.url)
        assertEquals(
            "2f9c44a8723ffc0af49fadc2cd111746bdb9571a0fde05db0720d92af47225b4",
            FDroidRepoConfig.STAVSTORE.certSha256,
        )
        assertTrue(FDroidRepoConfig.STAVSTORE.priority > FDroidRepoConfig.FDROID.priority)
        assertTrue(FDroidRepoConfig.STAVSTORE.requiresVpn)
        assertFalse(FDroidRepoConfig.FDROID.requiresVpn)

        val stavSigner = "4".repeat(64)
        val fdroidSigner = "5".repeat(64)
        val sharedSigner = "6".repeat(64)
        val foreignSigner = "7".repeat(64)

        val stavIndex = FDroidIndex(
            repoName = "StavStore",
            repoAddress = FDroidRepoConfig.STAVSTORE.url,
            timestamp = 1_765_656_000_000L,
            repoId = "stavstore",
            packages = linkedMapOf(
                "com.stavmail.mail" to FDroidPackage(
                    packageName = "com.stavmail.mail",
                    name = "StavMail",
                    summary = "Owner mail client",
                    description = "Mail client.",
                    authorName = "Stavros",
                    versions = listOf(
                        FDroidVersion(
                            versionCode = 12L,
                            versionName = "1.2",
                            apkName = "/com.stavmail.mail_12.apk",
                            sha256 = "a".repeat(64),
                            sizeBytes = 15_000_000L,
                            signerSha256 = stavSigner,
                            usesPermissions = listOf("android.permission.INTERNET"),
                        ),
                    ),
                ),
                "io.heckel.ntfy" to FDroidPackage(
                    packageName = "io.heckel.ntfy",
                    name = "ntfy",
                    summary = "Push notifications (StavStore)",
                    description = "StavStore ntfy build.",
                    authorName = "ntfy",
                    versions = listOf(
                        FDroidVersion(
                            versionCode = 105L,
                            versionName = "1.17.0",
                            apkName = "/ntfy_105.apk",
                            sha256 = "b".repeat(64),
                            sizeBytes = 8_000_000L,
                            signerSha256 = sharedSigner,
                            usesPermissions = listOf("android.permission.INTERNET"),
                        ),
                    ),
                ),
                "org.fdroid.fdroid" to FDroidPackage(
                    packageName = "org.fdroid.fdroid",
                    name = "F-Droid",
                    summary = "F-Droid (StavStore copy)",
                    description = "StavStore mirror.",
                    authorName = "F-Droid",
                    versions = listOf(
                        FDroidVersion(
                            versionCode = 2000060L,
                            versionName = "1.22",
                            apkName = "/fdroid_stav.apk",
                            sha256 = "c".repeat(64),
                            sizeBytes = 9_000_000L,
                            signerSha256 = stavSigner,
                        ),
                    ),
                ),
            ),
        )
        val fdroidIndex = FDroidIndex(
            repoName = "F-Droid",
            repoAddress = FDroidRepoConfig.FDROID.url,
            timestamp = 1_765_656_000_000L,
            repoId = "fdroid",
            packages = linkedMapOf(
                "io.heckel.ntfy" to FDroidPackage(
                    packageName = "io.heckel.ntfy",
                    name = "ntfy",
                    summary = "Push notifications (F-Droid)",
                    description = "F-Droid ntfy build.",
                    authorName = "ntfy",
                    versions = listOf(
                        FDroidVersion(
                            versionCode = 106L,
                            versionName = "1.18.0",
                            apkName = "/ntfy_106.apk",
                            sha256 = "d".repeat(64),
                            sizeBytes = 8_500_000L,
                            signerSha256 = sharedSigner,
                            usesPermissions = listOf("android.permission.INTERNET"),
                        ),
                    ),
                ),
                "org.fdroid.fdroid" to FDroidPackage(
                    packageName = "org.fdroid.fdroid",
                    name = "F-Droid",
                    summary = "F-Droid official",
                    description = "Official F-Droid.",
                    authorName = "F-Droid",
                    versions = listOf(
                        FDroidVersion(
                            versionCode = 2000059L,
                            versionName = "1.21",
                            apkName = "/fdroid_official.apk",
                            sha256 = "e".repeat(64),
                            sizeBytes = 9_500_000L,
                            signerSha256 = fdroidSigner,
                        ),
                    ),
                ),
            ),
        )

        val indexes = mapOf("stavstore" to stavIndex, "fdroid" to fdroidIndex)

        // Not-installed overlap picks higher-priority StavStore and deduplicates catalog.
        val merged = StoreCatalogMerger.mergeCatalog(repos, indexes)
        assertEquals(3, merged.size)
        assertEquals("stavstore", merged.getValue("io.heckel.ntfy").repo.id)
        assertEquals("stavstore", merged.getValue("org.fdroid.fdroid").repo.id)

        // Installed overlap where BOTH match signer -> higher-priority StavStore wins.
        val bothMatch = StoreCatalogMerger.resolveInstalled(
            installedPackageName = "io.heckel.ntfy",
            installedDisplayName = "ntfy",
            installedVersionCode = 100L,
            installedVersionName = "1.16.0",
            installedSignerSha256 = sharedSigner,
            installedReach = listOf(ReachKind.Internet),
            repos = repos,
            indexesByRepoId = indexes,
            supportedAbis = listOf("arm64-v8a"),
            sdkInt = 36,
        )
        assertEquals("stavstore", bothMatch.matchedEntry?.repo?.id)
        assertEquals("stavstore", bothMatch.update?.repoId)
        assertEquals(105L, bothMatch.update?.toVersionCode)
        assertTrue(bothMatch.signerMismatchRepos.isEmpty())

        // Installed overlap where ONLY F-Droid matches signer -> F-Droid wins.
        val fdroidOnlyMatch = StoreCatalogMerger.resolveInstalled(
            installedPackageName = "org.fdroid.fdroid",
            installedDisplayName = "F-Droid",
            installedVersionCode = 2000053L,
            installedVersionName = "1.20",
            installedSignerSha256 = fdroidSigner,
            installedReach = emptyList(),
            repos = repos,
            indexesByRepoId = indexes,
            supportedAbis = listOf("arm64-v8a"),
            sdkInt = 36,
        )
        assertEquals("fdroid", fdroidOnlyMatch.matchedEntry?.repo?.id)
        assertEquals("fdroid", fdroidOnlyMatch.update?.repoId)
        assertEquals(2000059L, fdroidOnlyMatch.update?.toVersionCode)

        // Installed overlap where NEITHER matches signer -> no update, reports both repos plainly.
        val noMatch = StoreCatalogMerger.resolveInstalled(
            installedPackageName = "io.heckel.ntfy",
            installedDisplayName = "ntfy",
            installedVersionCode = 100L,
            installedVersionName = "1.16.0",
            installedSignerSha256 = foreignSigner,
            installedReach = listOf(ReachKind.Internet),
            repos = repos,
            indexesByRepoId = indexes,
            supportedAbis = listOf("arm64-v8a"),
            sdkInt = 36,
        )
        assertNull(noMatch.matchedEntry)
        assertNull(noMatch.update)
        assertEquals(listOf("StavStore", "F-Droid"), noMatch.signerMismatchRepos)
    }

    private fun assertVerificationFails(label: String, block: () -> Unit) {
        try {
            block()
            fail("Expected VerificationException for $label")
        } catch (_: FDroidSignatureVerifier.VerificationException) {
            // expected
        }
    }

    private fun runTool(vararg args: String) {
        val pb = ProcessBuilder(*args).redirectErrorStream(true)
        val proc = pb.start()
        val output = proc.inputStream.bufferedReader().readText()
        val rc = proc.waitFor()
        if (rc != 0) {
            fail("Command failed (${args.joinToString(" ")}):\n$output")
        }
    }

    private fun writeSimpleJar(dest: File, entryName: String, content: ByteArray) {
        JarOutputStream(FileOutputStream(dest)).use { jos ->
            jos.putNextEntry(JarEntry(entryName))
            jos.write(content)
            jos.closeEntry()
        }
    }

    private fun rewriteJarEntry(source: File, dest: File, targetName: String, newBytes: ByteArray) {
        JarFile(source, false).use { jar ->
            JarOutputStream(FileOutputStream(dest)).use { jos ->
                val entries = jar.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    jos.putNextEntry(JarEntry(e.name))
                    if (e.name == targetName) {
                        jos.write(newBytes)
                    } else {
                        jar.getInputStream(e).use { it.copyTo(jos) }
                    }
                    jos.closeEntry()
                }
            }
        }
    }

    companion object {
        private val ATLAS_SIGNER = "1".repeat(64)
        private val BANK_SIGNER = "2".repeat(64)
        private val TRANSIT_SIGNER = "3".repeat(64)

        private val SAMPLE_INDEX_V2 = """
            {
              "repo": {
                "name": {"en-US": "F-Droid"},
                "address": "https://f-droid.org/repo",
                "timestamp": 1765656000000
              },
              "packages": {
                "org.example.transit": {
                  "metadata": {
                    "name": {"en-GB": "Transit"},
                    "summary": {"en-GB": "Timetables and maps"},
                    "description": {"en-GB": "Timetables and maps for buses and trains."},
                    "authorName": "Transit contributors",
                    "license": "GPL-3.0-only"
                  },
                  "versions": {
                    "v31": {
                      "added": 1765600000000,
                      "file": {
                        "name": "/org.example.transit_310.apk",
                        "sha256": "${"c".repeat(64)}",
                        "size": 4000000
                      },
                      "manifest": {
                        "versionName": "3.1",
                        "versionCode": 310,
                        "usesSdk": {"minSdkVersion": 26, "targetSdkVersion": 35},
                        "signer": {"sha256": ["$TRANSIT_SIGNER"]},
                        "usesPermission": [
                          {"name": "android.permission.INTERNET"},
                          {"name": "android.permission.POST_NOTIFICATIONS"},
                          {"name": "android.permission.ACCESS_FINE_LOCATION"}
                        ]
                      }
                    }
                  }
                },
                "org.atlas.maps": {
                  "metadata": {
                    "name": {"en-US": "Atlas Maps US", "en-GB": "Atlas Offline Maps"},
                    "summary": {"en-GB": "Maps of the world without a connection"},
                    "description": {"en-GB": "<p>Maps of the whole world that work without a connection.</p>"},
                    "authorName": "Atlas contributors",
                    "license": "Apache-2.0"
                  },
                  "versions": {
                    "v42_x86": {
                      "file": {
                        "name": "/org.atlas.maps_420_x86.apk",
                        "sha256": "${"d".repeat(64)}",
                        "size": 95000000
                      },
                      "manifest": {
                        "versionName": "4.2",
                        "versionCode": 420,
                        "usesSdk": {"minSdkVersion": 28},
                        "nativecode": ["x86_64"],
                        "signer": {"sha256": ["$ATLAS_SIGNER"]},
                        "usesPermission": [
                          {"name": "android.permission.ACCESS_FINE_LOCATION"},
                          {"name": "android.permission.INTERNET"}
                        ]
                      }
                    },
                    "v42_arm64": {
                      "file": {
                        "name": "/org.atlas.maps_420_arm64.apk",
                        "sha256": "${"e".repeat(64)}",
                        "size": 96000000
                      },
                      "manifest": {
                        "versionName": "4.2",
                        "versionCode": 420,
                        "usesSdk": {"minSdkVersion": 28},
                        "nativecode": ["arm64-v8a"],
                        "signer": {"sha256": ["$ATLAS_SIGNER"]},
                        "usesPermission": [
                          {"name": "android.permission.ACCESS_FINE_LOCATION"},
                          {"name": "android.permission.INTERNET"}
                        ]
                      }
                    }
                  }
                },
                "org.example.bank": {
                  "metadata": {
                    "name": {"en-GB": "Bank"},
                    "summary": {"en-GB": "Accounts and transfers"},
                    "description": {"en-GB": "Banking client."},
                    "authorName": "Bank Co",
                    "antiFeatures": {
                      "Tracking": {"en-GB": "Telemetry"},
                      "NonFreeNet": {"en-GB": "Proprietary server"}
                    }
                  },
                  "versions": {
                    "v63": {
                      "file": {
                        "name": "/org.example.bank_63.apk",
                        "sha256": "${"b".repeat(64)}",
                        "size": 12000000
                      },
                      "manifest": {
                        "versionName": "6.3",
                        "versionCode": 63,
                        "usesSdk": {"minSdkVersion": 26},
                        "signer": {"sha256": ["$BANK_SIGNER"]},
                        "usesPermission": [
                          {"name": "android.permission.INTERNET"}
                        ]
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
    }
}
