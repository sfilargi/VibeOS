/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Robolectric Native Graphics (RNG) golden screenshot tests verifying all 12 `appstore-*` screens
 * against `RamsStorybookCatalog` (`StorybookScreens`) at OnePlus 15R (`macan`) resolution
 * (`424 x 933 dp`, `1272 x 2800 px @ 480 dpi`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class AppStoreScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("UTC")

    private fun millis(day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private val now2010 = millis(13, 20, 10)
    private val now2015 = millis(13, 20, 15)

    private fun sampleBankUpdate() = UpdateCandidate(
        packageName = "org.example.bank",
        name = "Bank",
        fromVersionName = "6.2",
        toVersionName = "6.3",
        toVersionCode = 63L,
        downloadSizeBytes = 12_000_000L,
        apkName = "/bank_63.apk",
        sha256 = "a".repeat(64),
        signerSha256 = "1".repeat(64),
        newReach = emptyList(),
    )

    private fun sampleTransitUpdate() = UpdateCandidate(
        packageName = "org.example.transit",
        name = "Transit",
        fromVersionName = "3.0.1",
        toVersionName = "3.1",
        toVersionCode = 310L,
        downloadSizeBytes = 4_000_000L,
        apkName = "/transit_310.apk",
        sha256 = "b".repeat(64),
        signerSha256 = "2".repeat(64),
        newReach = listOf(ReachKind.Location),
    )

    private fun sampleInstalledApps(): List<InstalledAppRecord> = listOf(
        InstalledAppRecord("org.example.auth", "Authenticator", "4.1", 41L, 4_000_000L),
        InstalledAppRecord("org.example.bank", "Bank", "6.2", 62L, 62_000_000L, update = sampleBankUpdate()),
        InstalledAppRecord("org.example.dict", "Dictionary", "2.8", 28L, 140_000_000L),
        InstalledAppRecord("org.example.fit", "Fitness", "1.9", 19L, 38_000_000L),
        InstalledAppRecord("org.example.news", "News", "5.0", 50L, 22_000_000L),
        InstalledAppRecord("org.example.translate", "Translate", "3.3", 33L, 96_000_000L),
        InstalledAppRecord("org.example.transit", "Transit", "3.0.1", 301L, 18_000_000L, update = sampleTransitUpdate()),
    )

    private fun sampleDeletedApps(): List<DeletedAppRecord> = listOf(
        DeletedAppRecord(
            packageName = "org.example.weather",
            name = "Weather",
            versionName = "2.4",
            versionCode = 24L,
            apkSizeBytes = 9_000_000L,
            dataSizeBytes = 5_000_000L,
            keptSummary = "Your places and settings",
            reachStates = linkedMapOf(ReachKind.Internet to true, ReachKind.Location to false),
            deletedAtMillis = millis(13, 19, 40),
        ),
        DeletedAppRecord(
            packageName = "org.example.recipes",
            name = "Recipes",
            versionName = "1.2",
            versionCode = 12L,
            apkSizeBytes = 20_000_000L,
            dataSizeBytes = 11_000_000L,
            keptSummary = "Your recipes",
            reachStates = emptyMap(),
            deletedAtMillis = millis(9, 10, 0),
        ),
    )

    private fun sampleAtlasDetail(installing: Boolean): AppDetailState = AppDetailState(
        packageName = "org.atlas.maps",
        name = "Atlas Offline Maps",
        installed = false,
        versionName = "4.2",
        sizeBytes = 96_000_000L,
        description = "Maps of the whole world that work without a connection. Download the regions you need; " +
            "search and your saved places stay on the phone.",
        authorName = "Atlas contributors",
        antiFeatures = emptyList(),
        reachRows = listOf(
            ReachRowItem(
                kind = ReachKind.Location,
                stateLine = if (installing) {
                    "It sees where you are, to show you on the map."
                } else {
                    "It cannot see where you are. Asked for the map."
                },
                enabled = installing,
            ),
            ReachRowItem(
                kind = ReachKind.Internet,
                stateLine = "It cannot connect. Asked to download regions.",
                enabled = false,
            ),
        ),
        progress = if (installing) {
            InstallProgress("org.atlas.maps", 41_000_000L, 96_000_000L, InstallProgress.Stage.Downloading)
        } else {
            null
        },
    )

    private fun sampleTransitInstalledDetail(): AppDetailState = AppDetailState(
        packageName = "org.example.transit",
        name = "Transit",
        installed = true,
        versionName = "3.0.1",
        sizeBytes = 18_000_000L,
        description = "Timetables and maps for buses and trains, kept on the phone. Shows the next departures from the stops you save.",
        authorName = "Transit contributors",
        antiFeatures = emptyList(),
        reachRows = listOf(
            ReachRowItem(ReachKind.Internet, "It connects, to fetch new timetables.", enabled = true),
            ReachRowItem(ReachKind.Ledger, "It writes there when a bus you saved is late.", enabled = true),
            ReachRowItem(ReachKind.Location, "Asked for by 3.1, to find stops. It cannot see you.", enabled = false),
        ),
        update = sampleTransitUpdate(),
    )

    @Test
    fun appStoreInstalledMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "appstore-installed",
            expectedContent = StorybookScreens.getValue("appstore-installed"),
            actualContent = {
                MockScreen(status = "20:10") {
                    AppStoreInstalledContent(
                        installedApps = sampleInstalledApps(),
                        deletedApps = sampleDeletedApps(),
                    )
                }
            },
        )
    }

    @Test
    fun appStoreInstalledEmptyMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "appstore-installed-empty",
            expectedContent = StorybookScreens.getValue("appstore-installed-empty"),
            actualContent = {
                MockScreen(status = "20:10") {
                    AppStoreInstalledContent(
                        installedApps = emptyList(),
                        deletedApps = emptyList(),
                    )
                }
            },
        )
    }

    @Test
    fun appStoreUpdatesMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "appstore-updates",
            expectedContent = StorybookScreens.getValue("appstore-updates"),
            actualContent = {
                MockScreen(status = "20:10") {
                    AppStoreUpdatesContent(
                        updates = listOf(sampleBankUpdate(), sampleTransitUpdate()),
                        automaticUpdates = false,
                        lastCheckedMillis = millis(13, 20, 10),
                        nowMillis = now2010,
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun appStoreUpdatesNoneMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "appstore-updates-none",
            expectedContent = StorybookScreens.getValue("appstore-updates-none"),
            actualContent = {
                MockScreen(status = "20:10") {
                    AppStoreUpdatesContent(
                        updates = emptyList(),
                        automaticUpdates = true,
                        lastCheckedMillis = millis(13, 3, 0),
                        nowMillis = now2010,
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun appStoreSearchMatchesStorybook() {
        val rows = listOf(
            SearchResultRow("org.atlas.maps", "Atlas Offline Maps", "Maps of the world without a connection", 96_000_000L, false),
            SearchResultRow("org.example.mapnotes", "Map Notes", "Pins and notes on a map", 6_000_000L, false),
            SearchResultRow("org.example.mapper", "Mapper", "Draw and print your own street plans", 11_000_000L, false),
            SearchResultRow("org.example.transit", "Transit", "Timetables and maps", 18_000_000L, true),
            SearchResultRow("org.example.walking", "Walking Maps", "Footpaths and contours for walkers", 54_000_000L, false),
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "appstore-search",
            expectedContent = StorybookScreens.getValue("appstore-search"),
            actualContent = {
                MockScreen(status = "20:11") {
                    AppStoreSearchContent(
                        query = "map",
                        results = rows,
                        staticFieldForPreview = true,
                    )
                }
            },
        )
    }

    @Test
    fun appStoreNoResultsMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "appstore-no-results",
            expectedContent = StorybookScreens.getValue("appstore-no-results"),
            actualContent = {
                MockScreen(status = "20:11") {
                    AppStoreSearchContent(
                        query = "mapz",
                        results = emptyList(),
                        staticFieldForPreview = true,
                    )
                }
            },
        )
    }

    @Test
    fun appStoreAppMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "appstore-app",
            expectedContent = StorybookScreens.getValue("appstore-app"),
            actualContent = {
                MockScreen(status = "20:12") {
                    AppStoreAppDetailContent(
                        detail = sampleAtlasDetail(installing = false),
                        backDestination = "Search",
                    )
                }
            },
        )
    }

    @Test
    fun appStoreInstallingMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "appstore-installing",
            expectedContent = StorybookScreens.getValue("appstore-installing"),
            actualContent = {
                MockScreen(status = "20:12") {
                    AppStoreAppDetailContent(
                        detail = sampleAtlasDetail(installing = true),
                        backDestination = "Search",
                    )
                }
            },
        )
    }

    @Test
    fun appStoreAppInstalledMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "appstore-app-installed",
            expectedContent = StorybookScreens.getValue("appstore-app-installed"),
            actualContent = {
                MockScreen(status = "20:13") {
                    AppStoreAppDetailContent(
                        detail = sampleTransitInstalledDetail(),
                        backDestination = "App store",
                    )
                }
            },
        )
    }

    @Test
    fun appStoreDeletedMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "appstore-deleted",
            expectedContent = StorybookScreens.getValue("appstore-deleted"),
            actualContent = {
                MockScreen(status = "20:15") {
                    AppStoreDeletedContent(
                        deletedApps = sampleDeletedApps(),
                        nowMillis = now2015,
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun appStoreDeletedAppMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "appstore-deleted-app",
            expectedContent = StorybookScreens.getValue("appstore-deleted-app"),
            actualContent = {
                MockScreen(status = "20:15") {
                    AppStoreDeletedAppContent(
                        app = sampleDeletedApps().first(),
                        nowMillis = now2015,
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun appStoreEraseMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "appstore-erase",
            expectedContent = StorybookScreens.getValue("appstore-erase"),
            actualContent = {
                MockScreen(status = "20:15") {
                    AppStoreEraseContent(
                        deletedApps = sampleDeletedApps(),
                    )
                }
            },
        )
    }
}
