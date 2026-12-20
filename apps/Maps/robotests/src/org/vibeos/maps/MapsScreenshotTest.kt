/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Robolectric Native Graphics (RNG) screenshot tests verifying all VibeOS v5 RamsMaps screens
 * at OnePlus 15R (`macan`) resolution (`424 x 933 dp`, `1272 x 2800 px @ 480 dpi`):
 *
 *  - `MapsMap` / `MapsPosition` (`MapsMapContent`)
 *  - `MapsSearch` / `MapsResults` / `MapsNoResults` (`MapsSearchContent`)
 *  - `MapsPlace` (`MapsPlaceContent`)
 *  - `MapsRouteNew` (`MapsRouteNewContent`)
 *  - `MapsRoute` (`MapsRouteContent`)
 *  - `MapsGoing` / `MapsOffRoute` (`MapsGoingContent`)
 *  - `MapsVectorLive` (`VectorMapWindow` with MVT water/roads/labels/attribution)
 *  - `MapsOfflinePacks` (`OfflineMapsContent` with installed & remote packs + ODbL notice)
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

    private fun assertValidV5Frame(name: String, bmp: Bitmap) {
        assertEquals("$name width", RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
        assertEquals("$name height", RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
        // Top-left page background must be pure v5 OLED black (#000000), never legacy RamsOS Paper.
        assertEquals("$name top-left pixel must be pure black", Color.BLACK, bmp.getPixel(4, 4))
        // Verify non-blank v5 cream foreground content was rendered.
        var brightPixels = 0
        for (y in 0 until bmp.height step 8) {
            for (x in 0 until bmp.width step 8) {
                val px = bmp.getPixel(x, y)
                if (Color.red(px) > 120 && Color.green(px) > 110) {
                    brightPixels++
                }
            }
        }
        assertTrue("$name rendered too few visible cream pixels ($brightPixels)", brightPixels > 100)
    }

    @Test
    fun captureAllV5MapsScreensAtMacanResolution() {
        val requested = RamsScreenshotRule.requestedV5Screens()
        fun shouldCapture(name: String) = requested == null || name in requested

        if (shouldCapture("MapsMap")) {
            val bmp = screenshotRule.captureV5Screen("MapsMap") {
                MapsMapContent(
                    positionOn = false,
                    mapContent = { mod ->
                        MetricPlanMapWindow(scene(500f, 690f, 1000f), mod, scale = true)
                    },
                )
            }
            assertValidV5Frame("MapsMap", bmp)
        }

        if (shouldCapture("MapsPosition")) {
            val bmp = screenshotRule.captureV5Screen("MapsPosition") {
                MapsMapContent(
                    positionOn = true,
                    mapContent = { mod ->
                        MetricPlanMapWindow(scene(500f, 690f, 1000f, pos = homePt), mod, scale = true)
                    },
                )
            }
            assertValidV5Frame("MapsPosition", bmp)
        }

        if (shouldCapture("MapsSearch")) {
            val bmp = screenshotRule.captureV5Screen("MapsSearch") {
                MapsSearchContent(
                    query = "",
                    savedPlaces = sampleSaved,
                    results = emptyList(),
                    offlineMapsSubtitle = "California  ·  © OpenStreetMap contributors (ODbL-1.0)",
                    scrollable = false,
                )
            }
            assertValidV5Frame("MapsSearch", bmp)
        }

        if (shouldCapture("MapsResults")) {
            val bmp = screenshotRule.captureV5Screen("MapsResults") {
                MapsSearchContent(
                    query = "brick",
                    savedPlaces = sampleSaved,
                    results = sampleResults,
                    scrollable = false,
                )
            }
            assertValidV5Frame("MapsResults", bmp)
        }

        if (shouldCapture("MapsNoResults")) {
            val bmp = screenshotRule.captureV5Screen("MapsNoResults") {
                MapsSearchContent(
                    query = "brik lane",
                    savedPlaces = sampleSaved,
                    results = emptyList(),
                    scrollable = false,
                )
            }
            assertValidV5Frame("MapsNoResults", bmp)
        }

        if (shouldCapture("MapsPlace")) {
            val bmp = screenshotRule.captureV5Screen("MapsPlace") {
                MapsPlaceContent(
                    place = sampleSaved.first(),
                    straightLineDistance = "0.8 km",
                    distanceKind = "From your position, in a straight line",
                    mapContent = { mod ->
                        MetricPlanMapWindow(scene(560f, 700f, 900f, pos = homePt, mark = placePt), mod)
                    },
                )
            }
            assertValidV5Frame("MapsPlace", bmp)
        }

        if (shouldCapture("MapsRouteNew")) {
            val bmp = screenshotRule.captureV5Screen("MapsRouteNew") {
                MapsRouteNewContent(
                    backLabel = "Brick Lane 91",
                    fromText = "Your position",
                    toText = "Brick Lane 91, London E1 6QL",
                    mode = TravelMode.OnFoot,
                )
            }
            assertValidV5Frame("MapsRouteNew", bmp)
        }

        if (shouldCapture("MapsRoute")) {
            val bmp = screenshotRule.captureV5Screen("MapsRoute") {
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
            assertValidV5Frame("MapsRoute", bmp)
        }

        if (shouldCapture("MapsGoing")) {
            val bmp = screenshotRule.captureV5Screen("MapsGoing") {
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
            assertValidV5Frame("MapsGoing", bmp)
        }

        if (shouldCapture("MapsOffRoute")) {
            val bmp = screenshotRule.captureV5Screen("MapsOffRoute") {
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
            assertValidV5Frame("MapsOffRoute", bmp)
        }

        if (shouldCapture("MapsVectorLive")) {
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
            val bmp = screenshotRule.captureV5Screen("MapsVectorLive") {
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
            assertValidV5Frame("MapsVectorLive", bmp)
        }

        if (shouldCapture("MapsOfflinePacks")) {
            val sf = GeoPoint(37.7749, -122.4194)
            val bmp = screenshotRule.captureV5Screen("MapsOfflinePacks") {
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
                    remotePacks = listOf(
                        RemoteMapPack(
                            id = "oregon",
                            name = "Oregon",
                            country = "United States",
                            version = "20261215",
                            file = "oregon.vmap",
                            url = "https://apk.lan.stavros.fi/vibeos/maps/oregon.vmap",
                            sizeBytes = 145L * 1024 * 1024,
                            unpackedSizeBytes = 210L * 1024 * 1024,
                            sha256 = "a".repeat(64),
                            attribution = "© OpenStreetMap contributors",
                            license = "ODbL-1.0",
                            sourceDate = "2026-12-15",
                        ),
                    ),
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
            assertValidV5Frame("MapsOfflinePacks", bmp)
        }
    }
}
