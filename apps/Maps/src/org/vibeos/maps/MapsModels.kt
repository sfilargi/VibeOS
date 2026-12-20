/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

/** WGS84 geographic point in decimal degrees. */
data class GeoPoint(
    val lat: Double,
    val lon: Double,
)

/**
 * North-up map window view: geographic center and horizontal ground span in metres.
 * The map never rotates automatically; north is always up (DESIGN-RULES.md Rule 3).
 */
data class MapViewport(
    val center: GeoPoint,
    val acrossMeters: Double = 1000.0,
) {
    fun wider(maxAcrossMeters: Double = MAX_ACROSS_METERS): MapViewport =
        copy(acrossMeters = (acrossMeters * 1.6).coerceAtMost(maxAcrossMeters.coerceAtLeast(MIN_ACROSS_METERS)))

    fun closer(minAcrossMeters: Double = MIN_ACROSS_METERS): MapViewport =
        copy(acrossMeters = (acrossMeters / 1.6).coerceAtLeast(minAcrossMeters.coerceAtLeast(MIN_ACROSS_METERS)))

    companion object {
        const val MIN_ACROSS_METERS = 150.0
        const val MAX_ACROSS_METERS = 2_000_000.0
    }
}

/** A searchable or saved place from an offline regional pack. */
data class MapPlace(
    val id: Long,
    val name: String,
    val subtitle: String,
    val category: String = "place",
    val point: GeoPoint,
    val saved: Boolean = false,
)

/** Search result paired with straight-line distance from the middle of the map. */
data class SearchResultItem(
    val place: MapPlace,
    val distanceFromMapCenterMeters: Double,
)

/** The four routing modes in exact MapsRouteNewMockup order. */
enum class TravelMode(
    val label: String,
    val vrgBit: Int,
) {
    OnFoot("On foot", 1),
    Bicycle("Bicycle", 2),
    Car("Car", 4),
    Transit("Transit", 8),
}

/** One turn-by-turn leg along a route. */
data class RouteStep(
    val instruction: String,
    val detail: String,
    val distanceMeters: Double,
    val point: GeoPoint,
    val roadName: String = "",
)

/** A computed offline route option. */
data class RouteOption(
    val mode: TravelMode,
    val distanceMeters: Double,
    val durationSeconds: Int,
    val points: List<GeoPoint>,
    val steps: List<RouteStep>,
    val durationLabelOverride: String? = null,
) {
    fun durationLabel(): String = durationLabelOverride ?: GeoMath.formatDuration(durationSeconds)
}

/**
 * Live navigation readout derived strictly from the current position and the fixed active route.
 * When [onRoute] is false, the route is NEVER modified automatically; the person decides whether
 * to ask for a new route.
 */
data class NavigationProgress(
    val onRoute: Boolean,
    val offRouteMeters: Double,
    val nextTurnMeters: Double,
    val nextTurnInstruction: String,
    val remainingMeters: Double,
    val remainingSeconds: Int,
    val arrived: Boolean,
)

/** Installed offline regional pack metadata (from manifest.json). */
data class InstalledMapPack(
    val id: String,
    val name: String,
    val country: String,
    val version: String,
    val bbox: DoubleArray, // [minLon, minLat, maxLon, maxLat]
    val center: GeoPoint,
    val centerZoom: Int,
    val attribution: String,
    val license: String,
    val sourceDate: String,
    val unpackedSizeBytes: Long,
    val dirPath: String,
    val tilesPath: String,
    val placesDbPath: String?,
    val routingGraphPath: String?,
    val noticeText: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is InstalledMapPack) return false
        return id == other.id && version == other.version && dirPath == other.dirPath
    }

    override fun hashCode(): Int = 31 * (31 * id.hashCode() + version.hashCode()) + dirPath.hashCode()
}

/** Remote pack entry listed in https://apk.lan.stavros.fi/vibeos/maps/index.json. */
data class RemoteMapPack(
    val id: String,
    val name: String,
    val country: String,
    val version: String,
    val file: String,
    val url: String,
    val sizeBytes: Long,
    val unpackedSizeBytes: Long,
    val sha256: String,
    val attribution: String,
    val license: String,
    val sourceDate: String,
)

/** Metric 2D coordinate used by the local street-plan renderer & storybook golden preview. */
data class PlanPoint(val x: Float, val y: Float)

/** Local street segment in metric plan coordinates (1 unit = 1 metre, north up = -y). */
data class PlanStreet(val a: PlanPoint, val b: PlanPoint, val widthMeters: Float)

/** Local street name placed along a street (omitted when under an active route). */
data class PlanStreetName(
    val text: String,
    val at: PlanPoint,
    val upright: Boolean,
    val underRoute: Boolean = false,
)

/** Direct metric plan representation (used both for test plans and storybook golden verification). */
data class MetricPlanScene(
    val cx: Float,
    val cy: Float,
    val across: Float,
    val streets: List<PlanStreet>,
    val streetNames: List<PlanStreetName>,
    val canal: List<PlanPoint>,
    val position: PlanPoint? = null,
    val route: List<PlanPoint>? = null,
    val otherRoute: List<PlanPoint>? = null,
    val mark: PlanPoint? = null,
)
