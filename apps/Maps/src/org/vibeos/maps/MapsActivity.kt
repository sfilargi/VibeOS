/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.RamsScreen
import java.io.File
import java.util.Calendar

private sealed interface MapsRoute {
    data object Map : MapsRoute
    data object Search : MapsRoute
    data class PlaceDetail(val place: MapPlace, val fromSearch: Boolean) : MapsRoute
    data class RouteForm(val destination: MapPlace?, val backLabel: String) : MapsRoute
    data class RouteCandidates(
        val destination: MapPlace,
        val fromSummary: String,
        val fromPoint: GeoPoint,
        val routes: List<RouteOption>,
        val chosenIndex: Int,
    ) : MapsRoute

    data class Going(
        val destination: MapPlace,
        val activeRoute: RouteOption,
        val startPoint: GeoPoint,
    ) : MapsRoute

    data class OfflinePacks(val backToSearch: Boolean) : MapsRoute
}

/**
 * Production RamsMaps Activity (`org.vibeos.maps`).
 *
 * Strictly enforces:
 *  - "Your position" OFF by default; `LocationManager.GPS_PROVIDER` bound ONLY while
 *    switched on or while directions run; `Close`, `Stop`, and `onStop()` tear down GPS
 *    immediately and persist zero history.
 *  - Offline tile rendering, offline FTS5 search sorted nearest map center first, and
 *    offline 4-mode routing with zero network traffic.
 *  - Never auto-reroutes when off route.
 */
class MapsActivity : ComponentActivity() {

    private lateinit var packManager: MapPackManager
    private lateinit var placesRepo: PlacesRepository
    private lateinit var locationSource: AndroidLocationSource
    private lateinit var gpsController: GpsPrivacyController

    private var tileReader: PmTilesReader? = null
    private var router: OfflineRouter? = null

    private var positionToggleOn by mutableStateOf(false)
    private var currentPosition by mutableStateOf<GeoPoint?>(null)
    private var installedPacks by mutableStateOf<List<InstalledMapPack>>(emptyList())
    private var activePack by mutableStateOf<InstalledMapPack?>(null)
    private var viewport by mutableStateOf(MapViewport(GeoPoint(37.7749, -122.4194), 1000.0))
    private var screen by mutableStateOf<MapsRoute>(MapsRoute.Map)
    private var pendingPositionEnable = false
    private var pendingImportMessage by mutableStateOf<String?>(null)

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
            if (granted && pendingPositionEnable) {
                pendingPositionEnable = false
                gpsController.setPositionToggle(true)
            } else {
                pendingPositionEnable = false
            }
        }

    private val openFileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                importPackUri(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        packManager = MapPackManager(this)
        placesRepo = PlacesRepository(this)
        locationSource = AndroidLocationSource(this)
        gpsController = GpsPrivacyController(locationSource) { toggleOn, _, fix ->
            runOnUiThread {
                positionToggleOn = toggleOn
                currentPosition = fix
            }
        }

        reloadInstalledPacks(selectFirst = true)
        handleIncomingIntent(intent)

        setContent {
            RamsMapsApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        // Stop GPS listener whenever activity leaves foreground unless user explicitly returns
        gpsController.onClose()
    }

    override fun onDestroy() {
        gpsController.onClose()
        closeActiveReaders()
        super.onDestroy()
    }

    private fun closeActiveReaders() {
        try {
            tileReader?.close()
        } catch (_: Exception) {
        }
        tileReader = null
        try {
            router?.close()
        } catch (_: Exception) {
        }
        router = null
    }

    private fun reloadInstalledPacks(selectFirst: Boolean) {
        val list = packManager.listInstalledPacks()
        installedPacks = list
        val chosen = activePack?.let { cur -> list.firstOrNull { it.id == cur.id } }
            ?: if (selectFirst) list.firstOrNull() else null
        activatePack(chosen)
    }

    private fun activatePack(pack: InstalledMapPack?) {
        if (pack == activePack && tileReader != null) return
        closeActiveReaders()
        activePack = pack
        if (pack != null) {
            try {
                tileReader = PmTilesReader(File(pack.tilesPath))
            } catch (_: Exception) {
                tileReader = null
            }
            if (pack.routingGraphPath != null) {
                try {
                    router = OfflineRouter(File(pack.routingGraphPath))
                } catch (_: Exception) {
                    router = null
                }
            }
            viewport = MapViewport(pack.center, 1000.0)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val data = intent?.data ?: return
        when (data.scheme?.lowercase()) {
            "geo" -> {
                val ssp = data.schemeSpecificPart ?: return
                val coordsPart = ssp.substringBefore('?')
                val parts = coordsPart.split(',')
                val lat = parts.getOrNull(0)?.toDoubleOrNull()
                val lon = parts.getOrNull(1)?.toDoubleOrNull()
                if (lat != null && lon != null && (lat != 0.0 || lon != 0.0)) {
                    viewport = viewport.copy(center = GeoPoint(lat, lon), acrossMeters = 1000.0)
                    screen = MapsRoute.Map
                }
            }
            "content", "file" -> importPackUri(data)
        }
    }

    private fun importPackUri(uri: Uri) {
        pendingImportMessage = "Importing map pack…"
        Thread {
            try {
                val installed = packManager.importPackFromUri(uri)
                runOnUiThread {
                    reloadInstalledPacks(selectFirst = false)
                    activatePack(installed)
                    pendingImportMessage = "Installed ${installed.name}."
                    screen = MapsRoute.Map
                }
            } catch (e: Exception) {
                runOnUiThread {
                    pendingImportMessage = e.message ?: "Could not import file."
                }
            }
        }.start()
    }

    private fun requestPositionToggle(enabled: Boolean) {
        if (!enabled) {
            gpsController.setPositionToggle(false)
            return
        }
        if (locationSource.hasLocationPermission()) {
            gpsController.setPositionToggle(true)
        } else {
            pendingPositionEnable = true
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )
        }
    }

    @Composable
    private fun RamsMapsApp() {
        val scope = rememberCoroutineScope()
        var searchQuery by remember { mutableStateOf("") }
        var savedPlaces by remember { mutableStateOf(placesRepo.listSavedPlaces()) }
        var searchResults by remember { mutableStateOf<List<SearchResultItem>>(emptyList()) }
        var visibleTiles by remember { mutableStateOf<List<ResolvedVectorTile>>(emptyList()) }

        var remotePacks by remember { mutableStateOf<List<RemoteMapPack>>(emptyList()) }
        var packsStatus by remember { mutableStateOf<String?>(null) }
        var packsError by remember { mutableStateOf<String?>(null) }
        var packsBusy by remember { mutableStateOf(false) }

        var formFrom by remember { mutableStateOf("Your position") }
        var formTo by remember { mutableStateOf("") }
        var formMode by remember { mutableStateOf(TravelMode.OnFoot) }
        var formError by remember { mutableStateOf<String?>(null) }

        // Reload vector tiles off main thread whenever viewport or active pack changes
        LaunchedEffect(viewport, activePack) {
            val r = tileReader
            visibleTiles = if (r != null) {
                withContext(Dispatchers.IO) { r.queryViewportTiles(viewport, aspectHeightOverWidth = 1.45) }
            } else {
                emptyList()
            }
        }

        // Run offline FTS5 search whenever query changes
        LaunchedEffect(searchQuery, installedPacks, screen) {
            if (screen is MapsRoute.Search) {
                val q = searchQuery.trim()
                if (q.isEmpty()) {
                    searchResults = emptyList()
                    savedPlaces = withContext(Dispatchers.IO) { placesRepo.listSavedPlaces() }
                } else {
                    val dbs = installedPacks.mapNotNull { it.placesDbPath }
                    searchResults = withContext(Dispatchers.IO) {
                        placesRepo.searchOffline(q, viewport.center, dbs)
                    }
                }
            }
        }

        BackHandler(enabled = screen !is MapsRoute.Map) {
            when (val s = screen) {
                is MapsRoute.Search -> screen = MapsRoute.Map
                is MapsRoute.PlaceDetail -> screen = if (s.fromSearch) MapsRoute.Search else MapsRoute.Map
                is MapsRoute.RouteForm -> screen = s.destination?.let { MapsRoute.PlaceDetail(it, fromSearch = true) } ?: MapsRoute.Map
                is MapsRoute.RouteCandidates -> screen = MapsRoute.RouteForm(s.destination, s.destination.name)
                is MapsRoute.Going -> {
                    gpsController.stopDirections(alsoTurnOffToggle = true)
                    screen = MapsRoute.Map
                }
                is MapsRoute.OfflinePacks -> screen = if (s.backToSearch) MapsRoute.Search else MapsRoute.Map
                MapsRoute.Map -> Unit
            }
        }

        RamsScreen {
            when (val s = screen) {
                MapsRoute.Map -> {
                    MapsMapContent(
                        positionOn = positionToggleOn,
                        mapContent = { mod ->
                            VectorMapWindow(
                                viewport = viewport,
                                tiles = visibleTiles,
                                modifier = mod,
                                position = if (positionToggleOn) currentPosition else null,
                                scale = true,
                                onPan = { dx, dy, w -> viewport = GeoMath.panViewport(viewport, dx, dy, w) },
                            )
                        },
                        onOpenSearch = {
                            searchQuery = ""
                            screen = MapsRoute.Search
                        },
                        onTogglePosition = { requestPositionToggle(it) },
                        onWider = { viewport = viewport.wider() },
                        onCloser = { viewport = viewport.closer() },
                        onOpenRoute = {
                            formFrom = if (currentPosition != null) "Your position" else "Map centre"
                            formTo = ""
                            formError = null
                            screen = MapsRoute.RouteForm(destination = null, backLabel = "Maps")
                        },
                        onClose = {
                            gpsController.onClose()
                            finish()
                        },
                        showOfflineMapsAction = installedPacks.isEmpty(),
                        onOpenOfflineMaps = { screen = MapsRoute.OfflinePacks(backToSearch = false) },
                    )
                }

                MapsRoute.Search -> {
                    val packSummary = activePack?.let {
                        "${it.name}  ·  ${it.attribution} (${it.license})"
                    } ?: "No region on this phone yet"
                    MapsSearchContent(
                        query = searchQuery,
                        savedPlaces = savedPlaces,
                        results = searchResults,
                        onQueryChange = { searchQuery = it },
                        onSelectPlace = { place ->
                            val isSavedNow = placesRepo.isSaved(place)
                            viewport = MapViewport(place.point, 900.0)
                            screen = MapsRoute.PlaceDetail(place.copy(saved = isSavedNow), fromSearch = true)
                        },
                        onBack = { screen = MapsRoute.Map },
                        offlineMapsSubtitle = packSummary,
                        onOpenOfflineMaps = { screen = MapsRoute.OfflinePacks(backToSearch = true) },
                    )
                }

                is MapsRoute.PlaceDetail -> {
                    val refPos = if (positionToggleOn) currentPosition else null
                    val distFrom = refPos ?: viewport.center
                    val straightDist = GeoMath.formatDistance(GeoMath.haversineMeters(distFrom, s.place.point))
                    val distKind = if (refPos != null) {
                        "From your position, in a straight line"
                    } else {
                        "From the middle of the map, in a straight line"
                    }
                    MapsPlaceContent(
                        place = s.place,
                        straightLineDistance = straightDist,
                        distanceKind = distKind,
                        mapContent = { mod ->
                            VectorMapWindow(
                                viewport = MapViewport(s.place.point, 900.0),
                                tiles = visibleTiles,
                                modifier = mod,
                                position = refPos,
                                mark = s.place.point,
                            )
                        },
                        backLabel = if (s.fromSearch) "Search" else "Maps",
                        onToggleSaved = { newSaved ->
                            placesRepo.setSaved(s.place, newSaved)
                            savedPlaces = placesRepo.listSavedPlaces()
                            screen = s.copy(place = s.place.copy(saved = newSaved))
                        },
                        onRoute = {
                            formFrom = if (currentPosition != null) "Your position" else "Map centre"
                            formTo = if (s.place.subtitle.isNotEmpty()) "${s.place.name}, ${s.place.subtitle}" else s.place.name
                            formError = null
                            screen = MapsRoute.RouteForm(destination = s.place, backLabel = s.place.name)
                        },
                        onBack = { screen = if (s.fromSearch) MapsRoute.Search else MapsRoute.Map },
                    )
                }

                is MapsRoute.RouteForm -> {
                    MapsRouteNewContent(
                        backLabel = s.backLabel,
                        fromText = formFrom,
                        toText = formTo,
                        mode = formMode,
                        errorMessage = formError,
                        onFromChange = { formFrom = it; formError = null },
                        onToChange = { formTo = it; formError = null },
                        onModeChange = { formMode = it; formError = null },
                        onShowRoutes = {
                            scope.launch {
                                val r = router
                                if (r == null) {
                                    formError = "No offline map pack installed."
                                    return@launch
                                }
                                val dbs = installedPacks.mapNotNull { it.placesDbPath }
                                val originPt = resolveEndpoint(formFrom, currentPosition, viewport.center, dbs)
                                val destPlace = s.destination?.takeIf { formTo.startsWith(it.name) }
                                    ?: withContext(Dispatchers.IO) {
                                        placesRepo.searchOffline(formTo, viewport.center, dbs, limit = 1)
                                            .firstOrNull()?.place
                                    }
                                if (originPt == null) {
                                    formError = "Could not find starting place."
                                    return@launch
                                }
                                if (destPlace == null) {
                                    formError = "No places called “${formTo.trim()}”."
                                    return@launch
                                }
                                val candidates = withContext(Dispatchers.IO) {
                                    r.computeRoutes(originPt, destPlace.point, formMode, destPlace.name)
                                }
                                if (candidates.isEmpty()) {
                                    formError = "No offline route found between these places."
                                    return@launch
                                }
                                val midLat = (originPt.lat + destPlace.point.lat) * 0.5
                                val midLon = (originPt.lon + destPlace.point.lon) * 0.5
                                val spanM = (GeoMath.haversineMeters(originPt, destPlace.point) * 1.6).coerceIn(600.0, 200_000.0)
                                viewport = MapViewport(GeoPoint(midLat, midLon), spanM)
                                screen = MapsRoute.RouteCandidates(
                                    destination = destPlace,
                                    fromSummary = formFrom.trim().lowercase().ifEmpty { "your position" },
                                    fromPoint = originPt,
                                    routes = candidates,
                                    chosenIndex = 0,
                                )
                            }
                        },
                        onBack = {
                            screen = s.destination?.let { MapsRoute.PlaceDetail(it, fromSearch = true) } ?: MapsRoute.Map
                        },
                    )
                }

                is MapsRoute.RouteCandidates -> {
                    val chosen = s.routes[s.chosenIndex.coerceIn(0, s.routes.lastIndex)]
                    val other = s.routes.filterIndexed { i, _ -> i != s.chosenIndex }.firstOrNull()
                    MapsRouteContent(
                        destinationName = s.destination.name,
                        fromSummary = s.fromSummary,
                        routes = s.routes,
                        chosenIndex = s.chosenIndex,
                        mapContent = { mod ->
                            VectorMapWindow(
                                viewport = viewport,
                                tiles = visibleTiles,
                                modifier = mod,
                                position = s.fromPoint,
                                route = chosen.points,
                                otherRoute = other?.points,
                                mark = s.destination.point,
                            )
                        },
                        onChooseRoute = { idx -> screen = s.copy(chosenIndex = idx) },
                        onStart = {
                            if (locationSource.hasLocationPermission()) {
                                gpsController.startDirections()
                            } else {
                                pendingPositionEnable = true
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                    ),
                                )
                            }
                            viewport = MapViewport(s.fromPoint, 640.0)
                            screen = MapsRoute.Going(
                                destination = s.destination,
                                activeRoute = chosen,
                                startPoint = s.fromPoint,
                            )
                        },
                        onBack = {
                            screen = MapsRoute.RouteForm(s.destination, s.destination.name)
                        },
                    )
                }

                is MapsRoute.Going -> {
                    val livePos = currentPosition ?: s.startPoint
                    // Strictly non-mutating: evaluate progress against the fixed activeRoute (never auto-reroutes)
                    val progress = GeoMath.evaluateNavigation(livePos, s.activeRoute)
                    val cal = Calendar.getInstance()
                    val eta = GeoMath.formatEta(
                        cal.get(Calendar.HOUR_OF_DAY),
                        cal.get(Calendar.MINUTE),
                        progress.remainingSeconds,
                    )
                    MapsGoingContent(
                        destinationName = s.destination.name,
                        mode = s.activeRoute.mode,
                        etaText = eta,
                        progress = progress,
                        mapContent = { mod ->
                            VectorMapWindow(
                                viewport = MapViewport(livePos, if (progress.onRoute) 640.0 else 840.0),
                                tiles = visibleTiles,
                                modifier = mod,
                                position = livePos,
                                route = s.activeRoute.points,
                                mark = s.destination.point,
                            )
                        },
                        onRequestNewRoute = {
                            // Only when the human explicitly asks for a new route
                            val r = router ?: return@MapsGoingContent
                            scope.launch {
                                val recomputed = withContext(Dispatchers.IO) {
                                    r.computeRoutes(livePos, s.destination.point, s.activeRoute.mode, s.destination.name)
                                }
                                if (recomputed.isNotEmpty()) {
                                    screen = s.copy(activeRoute = recomputed.first(), startPoint = livePos)
                                }
                            }
                        },
                        onStop = {
                            gpsController.stopDirections(alsoTurnOffToggle = true)
                            screen = MapsRoute.Map
                        },
                        onClose = {
                            gpsController.onClose()
                            finish()
                        },
                    )
                }

                is MapsRoute.OfflinePacks -> {
                    OfflineMapsContent(
                        installedPacks = installedPacks,
                        activePackId = activePack?.id,
                        remotePacks = remotePacks,
                        statusMessage = packsStatus ?: pendingImportMessage,
                        errorMessage = packsError,
                        busy = packsBusy,
                        backLabel = if (s.backToSearch) "Search" else "Maps",
                        onSelectInstalled = { pack ->
                            activatePack(pack)
                            screen = MapsRoute.Map
                        },
                        onRemoveInstalled = { pack ->
                            packManager.removePack(pack.id)
                            reloadInstalledPacks(selectFirst = true)
                            packsStatus = "Removed ${pack.name}."
                        },
                        onCheckRemote = {
                            packsBusy = true
                            packsError = null
                            packsStatus = "Checking VibeOS maps…"
                            scope.launch {
                                try {
                                    val idx = withContext(Dispatchers.IO) { packManager.fetchRemoteIndex() }
                                    remotePacks = idx
                                    packsStatus = if (idx.isEmpty()) "No regions published yet." else "${idx.size} region available."
                                } catch (e: Exception) {
                                    packsError = e.message ?: "Could not reach VibeOS maps."
                                    packsStatus = null
                                } finally {
                                    packsBusy = false
                                }
                            }
                        },
                        onDownloadRemote = { remote ->
                            packsBusy = true
                            packsError = null
                            packsStatus = "Downloading ${remote.name}…"
                            scope.launch {
                                try {
                                    val installed = withContext(Dispatchers.IO) {
                                        packManager.downloadPack(remote) { got, total, stage ->
                                            val text = if (stage == "Downloading" && total > 0) {
                                                "Downloading ${remote.name}  ·  ${GeoMath.formatByteSize(got)} of ${GeoMath.formatByteSize(total)}"
                                            } else {
                                                "$stage ${remote.name}…"
                                            }
                                            runOnUiThread { packsStatus = text }
                                        }
                                    }
                                    reloadInstalledPacks(selectFirst = false)
                                    activatePack(installed)
                                    packsStatus = "Installed ${installed.name}."
                                } catch (e: Exception) {
                                    packsError = e.message ?: "Download failed."
                                    packsStatus = null
                                } finally {
                                    packsBusy = false
                                }
                            }
                        },
                        onImportFromFiles = {
                            openFileLauncher.launch(arrayOf("*/*"))
                        },
                        onBack = { screen = if (s.backToSearch) MapsRoute.Search else MapsRoute.Map },
                    )
                }
            }
        }
    }

    private suspend fun resolveEndpoint(
        text: String,
        gpsPos: GeoPoint?,
        mapCenter: GeoPoint,
        dbPaths: List<String>,
    ): GeoPoint? {
        val clean = text.trim()
        if (clean.isEmpty() || clean.equals("Your position", ignoreCase = true)) {
            return gpsPos ?: mapCenter
        }
        if (clean.equals("Map centre", ignoreCase = true) || clean.equals("Map center", ignoreCase = true)) {
            return mapCenter
        }
        return withContext(Dispatchers.IO) {
            placesRepo.searchOffline(clean, mapCenter, dbPaths, limit = 1).firstOrNull()?.place?.point
        }
    }
}
