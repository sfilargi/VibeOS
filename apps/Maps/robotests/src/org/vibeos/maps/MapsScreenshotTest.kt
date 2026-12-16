/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens

/**
 * Robolectric Native Graphics (RNG) screenshot tests verifying all 10 `maps-*` storybook
 * screens against `RamsStorybookCatalog` (`StorybookScreens`) at OnePlus 15R (`macan`)
 * resolution (`424 x 933 dp`, `1272 x 2800 px @ 480 dpi`), plus live MVT vector Canvas
 * and OfflineMaps screen rendering.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class MapsScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val streets = listOf(
        PlanStreet(PlanPoint(-1000f, 300f), PlanPoint(2000f, 300f), 24f),
        PlanStreet(PlanPoint(-1000f, 600f), PlanPoint(2000f, 600f), 34f),
        PlanStreet(PlanPoint(-1000f, 850f), PlanPoint(2000f, 850f), 14f),
        PlanStreet(PlanPoint(-1000f, 1150f), PlanPoint(2000f, 1150f), 34f),
        PlanStreet(PlanPoint(-1000f, 1400f), PlanPoint(2000f, 1400f), 14f),
        PlanStreet(PlanPoint(-150f, 210f), PlanPoint(-150f, 2000f), 14f),
        PlanStreet(PlanPoint(120f, 210f), PlanPoint(120f, 2000f), 14f),
        PlanStreet(PlanPoint(330f, -400f), PlanPoint(330f, 2000f), 24f),
        PlanStreet(PlanPoint(560f, 210f), PlanPoint(560f, 2000f), 14f),
        PlanStreet(PlanPoint(760f, 210f), PlanPoint(760f, 2000f), 24f),
        PlanStreet(PlanPoint(930f, 210f), PlanPoint(930f, 2000f), 14f),
        PlanStreet(PlanPoint(1150f, 210f), PlanPoint(1150f, 2000f), 14f),
        PlanStreet(PlanPoint(-400f, 590f), PlanPoint(1500f, -50f), 34f),
    )

    private val streetNames = listOf(
        PlanStreetName("Bethnal Green Road", PlanPoint(240f, 600f), false, underRoute = true),
        PlanStreetName("Whitechapel Road", PlanPoint(560f, 1150f), false),
        PlanStreetName("Columbia Road", PlanPoint(560f, 300f), false),
        PlanStreetName("Vallance Road", PlanPoint(330f, 725f), true, underRoute = true),
        PlanStreetName("Brick Lane", PlanPoint(760f, 1000f), true),
        PlanStreetName("Brick Lane", PlanPoint(760f, 490f), true, underRoute = true),
    )

    private val canal = listOf(
        PlanPoint(-1000f, 170f), PlanPoint(-300f, 120f), PlanPoint(250f, 175f),
        PlanPoint(650f, 110f), PlanPoint(1100f, 160f), PlanPoint(2000f, 100f),
    )

    private val homePt = PlanPoint(330f, 1050f)
    private val placePt = PlanPoint(760f, 380f)
    private val onRoutePt = PlanPoint(330f, 720f)
    private val offRoutePt = PlanPoint(450f, 850f)
    private val routeA = listOf(homePt, PlanPoint(330f, 600f), PlanPoint(760f, 600f), placePt)
    private val routeB = listOf(homePt, PlanPoint(330f, 850f), PlanPoint(930f, 850f), PlanPoint(930f, 380f), placePt)

    private fun scene(
        cx: Float,
        cy: Float,
        across: Float,
        pos: PlanPoint? = null,
        route: List<PlanPoint>? = null,
        other: List<PlanPoint>? = null,
        mark: PlanPoint? = null,
    ) = MetricPlanScene(cx, cy, across, streets, streetNames, canal, pos, route, other, mark)

    private val sampleSaved = listOf(
        MapPlace(1, "Brick Lane 91", "London E1 6QL", "address", GeoPoint(51.5215, -0.0715), saved = true),
        MapPlace(2, "Fournier Street 14", "London E1 6QL", "address", GeoPoint(51.5193, -0.0734), saved = true),
        MapPlace(3, "London Fields Lido", "London E8 3EU", "leisure", GeoPoint(51.5416, -0.0615), saved = true),
    )

    private val sampleResults = listOf(
        SearchResultItem(MapPlace(10, "Brick Lane", "Street, London E1", "street", GeoPoint(51.521, -0.071)), 300.0),
        SearchResultItem(MapPlace(11, "Brick Lane 91", "London E1 6QL", "address", GeoPoint(51.5215, -0.0715)), 400.0),
        SearchResultItem(MapPlace(12, "Brick Lane Market", "London E1 6HR", "market", GeoPoint(51.5218, -0.0717)), 600.0),
        SearchResultItem(MapPlace(13, "Brickfield Gardens", "London E3 3PW", "park", GeoPoint(51.516, -0.036)), 2300.0),
        SearchResultItem(MapPlace(14, "Brick Court", "London EC4Y 9BY", "place", GeoPoint(51.513, -0.111)), 4900.0),
    )

    private val sampleRoutes = listOf(
        RouteOption(
            mode = TravelMode.OnFoot,
            distanceMeters = 1100.0,
            durationSeconds = 14 * 60,
            points = emptyList(),
            steps = listOf(
                RouteStep("North on Vallance Road", "450 m", 450.0, GeoPoint(51.52, -0.07)),
                RouteStep("Right onto Bethnal Green Road", "430 m", 430.0, GeoPoint(51.52, -0.07)),
                RouteStep("Left onto Brick Lane", "220 m", 220.0, GeoPoint(51.52, -0.07)),
                RouteStep("Brick Lane 91", "On the right", 0.0, GeoPoint(51.52, -0.07)),
            ),
            durationLabelOverride = "14 min",
        ),
        RouteOption(
            mode = TravelMode.OnFoot,
            distanceMeters = 1420.0,
            durationSeconds = 18 * 60,
            points = emptyList(),
            steps = emptyList(),
            durationLabelOverride = "18 min",
        ),
    )

    @Test
    fun mapsMapMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "maps-map",
            expectedContent = StorybookScreens.getValue("maps-map"),
            actualContent = {
                MockScreen(status = "20:10") {
                    MapsMapContent(
                        positionOn = false,
                        mapContent = { mod ->
                            MetricPlanMapWindow(scene(500f, 690f, 1000f), mod, scale = true)
                        },
                    )
                }
            },
        )
    }

    @Test
    fun mapsPositionMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "maps-position",
            expectedContent = StorybookScreens.getValue("maps-position"),
            actualContent = {
                MockScreen(status = "20:10") {
                    MapsMapContent(
                        positionOn = true,
                        mapContent = { mod ->
                            MetricPlanMapWindow(scene(500f, 690f, 1000f, pos = homePt), mod, scale = true)
                        },
                    )
                }
            },
        )
    }

    @Test
    fun mapsSearchMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "maps-search",
            expectedContent = StorybookScreens.getValue("maps-search"),
            actualContent = {
                MockScreen(status = "20:11") {
                    MapsSearchContent(
                        query = "",
                        savedPlaces = sampleSaved,
                        results = emptyList(),
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun mapsResultsMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "maps-results",
            expectedContent = StorybookScreens.getValue("maps-results"),
            actualContent = {
                MockScreen(status = "20:11") {
                    MapsSearchContent(
                        query = "brick",
                        savedPlaces = sampleSaved,
                        results = sampleResults,
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun mapsNoResultsMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "maps-no-results",
            expectedContent = StorybookScreens.getValue("maps-no-results"),
            actualContent = {
                MockScreen(status = "20:11") {
                    MapsSearchContent(
                        query = "brik lane",
                        savedPlaces = sampleSaved,
                        results = emptyList(),
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun mapsPlaceMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "maps-place",
            expectedContent = StorybookScreens.getValue("maps-place"),
            actualContent = {
                MockScreen(status = "20:12") {
                    MapsPlaceContent(
                        place = sampleSaved.first(),
                        straightLineDistance = "0.8 km",
                        distanceKind = "From your position, in a straight line",
                        mapContent = { mod ->
                            MetricPlanMapWindow(scene(560f, 700f, 900f, pos = homePt, mark = placePt), mod)
                        },
                    )
                }
            },
        )
    }

    @Test
    fun mapsRouteNewMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "maps-route-new",
            expectedContent = StorybookScreens.getValue("maps-route-new"),
            actualContent = {
                MockScreen(status = "20:12") {
                    MapsRouteNewContent(
                        backLabel = "Brick Lane 91",
                        fromText = "Your position",
                        toText = "Brick Lane 91, London E1 6QL",
                        mode = TravelMode.OnFoot,
                    )
                }
            },
        )
    }

    @Test
    fun mapsRouteMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "maps-route",
            expectedContent = StorybookScreens.getValue("maps-route"),
            actualContent = {
                MockScreen(status = "20:13") {
                    MapsRouteContent(
                        destinationName = "Brick Lane 91",
                        fromSummary = "your position",
                        routes = sampleRoutes,
                        chosenIndex = 0,
                        mapContent = { mod ->
                            MetricPlanMapWindow(
                                scene(630f, 730f, 1500f, pos = homePt, route = routeA, other = routeB, mark = placePt),
                                mod,
                            )
                        },
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun mapsGoingMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "maps-going",
            expectedContent = StorybookScreens.getValue("maps-going"),
            actualContent = {
                MockScreen(status = "20:14") {
                    MapsGoingContent(
                        destinationName = "Brick Lane 91",
                        mode = TravelMode.OnFoot,
                        etaText = "20:24",
                        progress = NavigationProgress(
                            onRoute = true,
                            offRouteMeters = 0.0,
                            nextTurnMeters = 120.0,
                            nextTurnInstruction = "Right onto Bethnal Green Road",
                            remainingMeters = 770.0,
                            remainingSeconds = 600,
                            arrived = false,
                        ),
                        mapContent = { mod ->
                            MetricPlanMapWindow(
                                scene(420f, 620f, 640f, pos = onRoutePt, route = routeA, mark = placePt),
                                mod,
                            )
                        },
                    )
                }
            },
        )
    }

    @Test
    fun mapsOffRouteMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "maps-off-route",
            expectedContent = StorybookScreens.getValue("maps-off-route"),
            actualContent = {
                MockScreen(status = "20:16") {
                    MapsGoingContent(
                        destinationName = "Brick Lane 91",
                        mode = TravelMode.OnFoot,
                        etaText = "20:27",
                        progress = NavigationProgress(
                            onRoute = false,
                            offRouteMeters = 120.0,
                            nextTurnMeters = 120.0,
                            nextTurnInstruction = "The route stays until you ask for a new one.",
                            remainingMeters = 900.0,
                            remainingSeconds = 660,
                            arrived = false,
                        ),
                        mapContent = { mod ->
                            MetricPlanMapWindow(
                                scene(520f, 720f, 840f, pos = offRoutePt, route = routeA, mark = placePt),
                                mod,
                            )
                        },
                    )
                }
            },
        )
    }

    @Test
    fun liveVectorMapAndOfflineMapsScreensRenderAtMacanResolution() {
        val sampleMvt = MvtTile(
            mapOf(
                "water" to MvtLayer(
                    "water",
                    4096,
                    listOf(
                        MvtFeature(
                            1,
                            MvtGeomType.Polygon,
                            mapOf("kind" to "water"),
                            listOf(listOf(MvtPoint(0, 0), MvtPoint(1000, 0), MvtPoint(1000, 800), MvtPoint(0, 800))),
                        ),
                    ),
                ),
                "roads" to MvtLayer(
                    "roads",
                    4096,
                    listOf(
                        MvtFeature(
                            2,
                            MvtGeomType.LineString,
                            mapOf("class" to "major", "name" to "Market Street"),
                            listOf(listOf(MvtPoint(200, 2000), MvtPoint(3800, 2000))),
                        ),
                    ),
                ),
            ),
        )
        val sf = GeoPoint(37.7749, -122.4194)
        val z = 14
        val tx = GeoMath.lonToTileX(sf.lon, z).toInt()
        val ty = GeoMath.latToTileY(sf.lat, z).toInt()

        val bmp1 = screenshotRule.captureScreen("maps-vector-live") {
            MockScreen(status = "20:10") {
                MapsMapContent(
                    positionOn = true,
                    mapContent = { mod ->
                        VectorMapWindow(
                            viewport = MapViewport(sf, 1000.0),
                            tiles = listOf(ResolvedVectorTile(z, tx, ty, sampleMvt)),
                            modifier = mod,
                            position = sf,
                            scale = true,
                        )
                    },
                )
            }
        }
        assertEquals(1272, bmp1.width)
        assertEquals(2800, bmp1.height)

        val bmp2 = screenshotRule.captureScreen("maps-offline-packs") {
            MockScreen(status = "20:10") {
                OfflineMapsContent(
                    installedPacks = listOf(
                        InstalledMapPack(
                            id = "california",
                            name = "California",
                            country = "United States",
                            version = "20261215",
                            bbox = doubleArrayOf(-124.5, 32.5, -114.1, 42.1),
                            center = sf,
                            centerZoom = 13,
                            attribution = "© OpenStreetMap contributors",
                            license = "ODbL-1.0",
                            sourceDate = "2026-12-15",
                            unpackedSizeBytes = 420L * 1024 * 1024,
                            dirPath = "/maps/california",
                            tilesPath = "/maps/california/tiles.pmtiles",
                            placesDbPath = "/maps/california/places.sqlite",
                            routingGraphPath = "/maps/california/routing.vrg",
                            noticeText = MapPackManager.DEFAULT_NOTICE,
                        ),
                    ),
                    activePackId = "california",
                    remotePacks = emptyList(),
                    statusMessage = null,
                    errorMessage = null,
                    busy = false,
                    backLabel = "Search",
                    onSelectInstalled = {},
                    onRemoveInstalled = {},
                    onCheckRemote = {},
                    onDownloadRemote = {},
                    onImportFromFiles = {},
                    onBack = {},
                )
            }
        }
        assertEquals(1272, bmp2.width)
        assertEquals(2800, bmp2.height)
    }
}
