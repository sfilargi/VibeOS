/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure-JVM geodesy, Web Mercator tiling, PMTiles v3 Hilbert indexing, turn phrasing,
 * off-route detection, and British-English distance/duration formatting.
 */
object GeoMath {
    const val EARTH_RADIUS_METERS = 6_371_008.8
    const val EARTH_CIRCUMFERENCE_METERS = 2.0 * PI * EARTH_RADIUS_METERS
    const val MAX_MERCATOR_LAT = 85.05112878
    const val DEFAULT_OFF_ROUTE_THRESHOLD_METERS = 45.0

    fun clampLat(lat: Double): Double = lat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)

    fun haversineMeters(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val sinLat = sin(dLat * 0.5)
        val sinLon = sin(dLon * 0.5)
        val h = sinLat * sinLat +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sinLon * sinLon
        return 2.0 * EARTH_RADIUS_METERS * asin(min(1.0, sqrt(h)))
    }

    /** Initial forward compass bearing in [0, 360) degrees (0 = North, 90 = East). */
    fun bearingDegrees(a: GeoPoint, b: GeoPoint): Double {
        val phi1 = Math.toRadians(a.lat)
        val phi2 = Math.toRadians(b.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val y = sin(dLon) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLon)
        val deg = Math.toDegrees(atan2(y, x))
        return (deg + 360.0) % 360.0
    }

    /** Signed turn angle in (-180, 180]: positive = right turn, negative = left turn. */
    fun signedTurnDegrees(prevBearing: Double, nextBearing: Double): Double {
        var d = (nextBearing - prevBearing + 540.0) % 360.0 - 180.0
        if (d <= -180.0) d += 360.0
        return d
    }

    fun cardinalDirection(bearingDeg: Double): String {
        val idx = (((bearingDeg % 360.0) + 360.0) % 360.0 + 22.5).toInt() / 45 % 8
        return when (idx) {
            0 -> "North"
            1 -> "North-east"
            2 -> "East"
            3 -> "South-east"
            4 -> "South"
            5 -> "South-west"
            6 -> "West"
            else -> "North-west"
        }
    }

    fun startLegInstruction(bearingDeg: Double, roadName: String): String {
        val dir = cardinalDirection(bearingDeg)
        return if (roadName.isNotBlank()) "$dir on $roadName" else "Head ${dir.lowercase()}"
    }

    fun turnInstruction(signedAngleDeg: Double, roadName: String): String {
        val absA = abs(signedAngleDeg)
        val onto = if (roadName.isNotBlank()) " onto $roadName" else ""
        val on = if (roadName.isNotBlank()) " on $roadName" else ""
        return when {
            absA < 25.0 -> if (roadName.isNotBlank()) "Continue$on" else "Continue ahead"
            absA < 55.0 -> if (signedAngleDeg > 0) "Bear right$onto" else "Bear left$onto"
            absA < 135.0 -> if (signedAngleDeg > 0) "Right$onto" else "Left$onto"
            absA < 160.0 -> if (signedAngleDeg > 0) "Sharp right$onto" else "Sharp left$onto"
            else -> if (roadName.isNotBlank()) "Turn round$onto" else "Turn round"
        }
    }

    /**
     * Distance in metres from point [p] to line segment [a]-[b], plus projection parameter t in [0, 1].
     */
    fun pointToSegmentDistanceMeters(p: GeoPoint, a: GeoPoint, b: GeoPoint): Pair<Double, Double> {
        val refLatRad = Math.toRadians((a.lat + b.lat) * 0.5)
        val mPerDegLat = 111_132.92
        val mPerDegLon = 111_319.49 * cos(refLatRad)

        val ax = (a.lon - p.lon) * mPerDegLon
        val ay = (a.lat - p.lat) * mPerDegLat
        val bx = (b.lon - p.lon) * mPerDegLon
        val by = (b.lat - p.lat) * mPerDegLat

        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 < 1e-6) {
            return sqrt(ax * ax + ay * ay) to 0.0
        }
        val t = (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
        val cx = ax + t * dx
        val cy = ay + t * dy
        return sqrt(cx * cx + cy * cy) to t
    }

    /**
     * Evaluate live navigation progress against a FIXED [route].
     * Strictly non-mutating: when [position] strays farther than [offRouteThresholdMeters],
     * reports `onRoute = false` and exact off-route distance without ever changing the route.
     */
    fun evaluateNavigation(
        position: GeoPoint,
        route: RouteOption,
        offRouteThresholdMeters: Double = DEFAULT_OFF_ROUTE_THRESHOLD_METERS,
        arrivalThresholdMeters: Double = 25.0,
    ): NavigationProgress {
        if (route.points.size < 2) {
            val dest = route.points.firstOrNull() ?: position
            val dist = haversineMeters(position, dest)
            return NavigationProgress(
                onRoute = dist <= offRouteThresholdMeters,
                offRouteMeters = dist,
                nextTurnMeters = dist,
                nextTurnInstruction = route.steps.lastOrNull()?.instruction ?: "Destination",
                remainingMeters = dist,
                remainingSeconds = estimateSeconds(dist, route.mode),
                arrived = dist <= arrivalThresholdMeters,
            )
        }

        // Cumulative distance along route polyline
        val cumDist = DoubleArray(route.points.size)
        for (i in 1 until route.points.size) {
            cumDist[i] = cumDist[i - 1] + haversineMeters(route.points[i - 1], route.points[i])
        }
        val totalDist = cumDist.last().coerceAtLeast(1.0)

        var bestCrossTrack = Double.MAX_VALUE
        var bestAlong = 0.0
        for (i in 0 until route.points.size - 1) {
            val (crossM, t) = pointToSegmentDistanceMeters(position, route.points[i], route.points[i + 1])
            if (crossM < bestCrossTrack) {
                bestCrossTrack = crossM
                val segLen = cumDist[i + 1] - cumDist[i]
                bestAlong = cumDist[i] + t * segLen
            }
        }

        val destDist = haversineMeters(position, route.points.last())
        val arrived = destDist <= arrivalThresholdMeters
        val onRoute = bestCrossTrack <= offRouteThresholdMeters
        val remaining = if (onRoute) {
            (totalDist - bestAlong).coerceAtLeast(0.0)
        } else {
            (totalDist - bestAlong).coerceAtLeast(0.0) + bestCrossTrack
        }
        val remainingSec = if (route.distanceMeters > 1.0) {
            ((remaining / route.distanceMeters) * route.durationSeconds).roundToInt().coerceAtLeast(0)
        } else {
            estimateSeconds(remaining, route.mode)
        }

        if (!onRoute) {
            return NavigationProgress(
                onRoute = false,
                offRouteMeters = bestCrossTrack,
                nextTurnMeters = bestCrossTrack,
                nextTurnInstruction = "The route stays until you ask for a new one.",
                remainingMeters = remaining,
                remainingSeconds = remainingSec,
                arrived = false,
            )
        }

        // Locate next upcoming turn step along cumulative step distances
        var accStep = 0.0
        var nextTurnDist = remaining
        var nextInstruction = route.steps.lastOrNull()?.instruction ?: "Destination"
        for (i in route.steps.indices) {
            val step = route.steps[i]
            val stepEnd = accStep + step.distanceMeters
            if (stepEnd > bestAlong + 5.0) {
                val upcoming = route.steps.getOrNull(i + 1)
                if (upcoming != null) {
                    nextTurnDist = (stepEnd - bestAlong).coerceAtLeast(0.0)
                    nextInstruction = upcoming.instruction
                } else {
                    nextTurnDist = remaining
                    nextInstruction = step.instruction
                }
                break
            }
            accStep = stepEnd
        }

        return NavigationProgress(
            onRoute = true,
            offRouteMeters = 0.0,
            nextTurnMeters = nextTurnDist,
            nextTurnInstruction = nextInstruction,
            remainingMeters = remaining,
            remainingSeconds = remainingSec,
            arrived = arrived,
        )
    }

    fun estimateSeconds(distanceMeters: Double, mode: TravelMode): Int {
        val speedMps = when (mode) {
            TravelMode.OnFoot -> 1.39
            TravelMode.Bicycle -> 4.44
            TravelMode.Car -> 13.9
            TravelMode.Transit -> 8.3
        }
        return (distanceMeters / speedMps).roundToInt().coerceAtLeast(60)
    }

    // -----------------------------------------------------------------------
    // Web Mercator & PMTiles v3 Hilbert curve
    // -----------------------------------------------------------------------

    fun lonToMercatorX(lon: Double): Double = (lon + 180.0) / 360.0

    fun latToMercatorY(lat: Double): Double {
        val rad = Math.toRadians(clampLat(lat))
        return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) * 0.5
    }

    fun mercatorXToLon(mx: Double): Double = mx * 360.0 - 180.0

    fun mercatorYToLat(my: Double): Double {
        val n = PI * (1.0 - 2.0 * my)
        return Math.toDegrees(atan(sinh(n)))
    }

    fun lonToTileX(lon: Double, z: Int): Double = lonToMercatorX(lon) * (1 shl z)
    fun latToTileY(lat: Double, z: Int): Double = latToMercatorY(lat) * (1 shl z)

    /** Ground metres represented by 1.0 unit of normalized Web Mercator [0..1] at [lat]. */
    fun mercatorSpanMetersAtLat(lat: Double): Double =
        EARTH_CIRCUMFERENCE_METERS * cos(Math.toRadians(clampLat(lat))).coerceAtLeast(0.05)

    /** Ideal tile zoom level for a viewport spanning [acrossMeters] across [widthDp]. */
    fun idealZoomForViewport(viewport: MapViewport): Int {
        val worldMeters = mercatorSpanMetersAtLat(viewport.center.lat)
        val tilesAcross = worldMeters / viewport.acrossMeters.coerceAtLeast(50.0)
        // Target ~1.5-2.5 tiles across the screen width
        val z = floor(ln(tilesAcross * 1.5) / ln(2.0)).toInt()
        return z.coerceIn(0, 16)
    }

    /** Ground span in metres corresponding to tile zoom [z] at [lat] (inverse of [idealZoomForViewport]). */
    fun acrossMetersForZoom(lat: Double, z: Int): Double {
        val clampedZ = z.coerceIn(0, 22)
        return mercatorSpanMetersAtLat(lat) * 1.5 / 2.0.pow(clampedZ.toDouble())
    }

    /**
     * Computes `(minAcrossMeters, maxAcrossMeters)` respecting an active pack's `[packMinZoom, packMaxZoom]`.
     * Allows crisp vector overzoom up to 4 levels past [packMaxZoom] (e.g. z=14 -> ~180 m street view)
     * and 1 level wider than [packMinZoom], always bounded by [MapViewport.MIN_ACROSS_METERS] and
     * [MapViewport.MAX_ACROSS_METERS].
     */
    fun packAcrossBounds(
        lat: Double,
        packMinZoom: Int?,
        packMaxZoom: Int?,
    ): Pair<Double, Double> {
        val minAcross = if (packMaxZoom != null) {
            acrossMetersForZoom(lat, (packMaxZoom + PACK_VECTOR_OVERZOOM_LEVELS).coerceAtMost(22))
                .coerceIn(MapViewport.MIN_ACROSS_METERS, MapViewport.MAX_ACROSS_METERS)
        } else {
            MapViewport.MIN_ACROSS_METERS
        }
        val maxAcross = if (packMinZoom != null) {
            acrossMetersForZoom(lat, (packMinZoom - 1).coerceAtLeast(0))
                .coerceIn(minAcross, MapViewport.MAX_ACROSS_METERS)
        } else {
            MapViewport.MAX_ACROSS_METERS
        }
        return minAcross to maxAcross
    }

    private const val PACK_VECTOR_OVERZOOM_LEVELS = 4

    /** Pan [viewport] by a screen finger drag ([dxPx], [dyPx]) across a window of [widthPx]. */
    fun panViewport(viewport: MapViewport, dxPx: Float, dyPx: Float, widthPx: Float): MapViewport {
        if (widthPx <= 1f) return viewport
        val worldMeters = mercatorSpanMetersAtLat(viewport.center.lat)
        val fracPerPx = (viewport.acrossMeters / worldMeters) / widthPx.toDouble()
        val nx = (lonToMercatorX(viewport.center.lon) - dxPx * fracPerPx).coerceIn(0.0, 1.0)
        val ny = (latToMercatorY(viewport.center.lat) - dyPx * fracPerPx).coerceIn(0.001, 0.999)
        return viewport.copy(center = GeoPoint(mercatorYToLat(ny), mercatorXToLon(nx)))
    }

    /**
     * Applies simultaneous focal-point zoom ([zoomFactor] > 1 zooms in, < 1 zooms out) and screen
     * pan ([panDxPx], [panDyPx]) about ([focalX], [focalY]) in a canvas of [widthPx] x [heightPx],
     * keeping the geographic point under the focal point stationary and clamping `acrossMeters` to
     * `[minAcrossMeters, maxAcrossMeters]`.
     */
    fun transformViewport(
        viewport: MapViewport,
        widthPx: Float,
        heightPx: Float,
        panDxPx: Float = 0f,
        panDyPx: Float = 0f,
        zoomFactor: Double = 1.0,
        focalX: Float = widthPx * 0.5f,
        focalY: Float = heightPx * 0.5f,
        minAcrossMeters: Double = MapViewport.MIN_ACROSS_METERS,
        maxAcrossMeters: Double = MapViewport.MAX_ACROSS_METERS,
    ): MapViewport {
        if (widthPx <= 1f || heightPx <= 1f) return viewport
        val safeZoom = if (zoomFactor.isFinite() && zoomFactor > 0.0) zoomFactor else 1.0
        val lo = minAcrossMeters.coerceAtLeast(MapViewport.MIN_ACROSS_METERS)
        val hi = maxAcrossMeters.coerceAtLeast(lo)
        val oldAcross = viewport.acrossMeters.coerceAtLeast(1.0)
        val newAcross = (oldAcross / safeZoom).coerceIn(lo, hi)

        val worldMeters = mercatorSpanMetersAtLat(viewport.center.lat)
        val oldFracPerPx = (oldAcross / worldMeters) / widthPx.toDouble()
        val newFracPerPx = (newAcross / worldMeters) / widthPx.toDouble()

        val dfx = focalX.toDouble() - widthPx.toDouble() * 0.5
        val dfy = focalY.toDouble() - heightPx.toDouble() * 0.5

        val focalMx = lonToMercatorX(viewport.center.lon) + dfx * oldFracPerPx
        val focalMy = latToMercatorY(viewport.center.lat) + dfy * oldFracPerPx

        val newCx = (focalMx - (dfx + panDxPx.toDouble()) * newFracPerPx).coerceIn(0.0, 1.0)
        val newCy = (focalMy - (dfy + panDyPx.toDouble()) * newFracPerPx).coerceIn(0.001, 0.999)
        return MapViewport(
            center = GeoPoint(mercatorYToLat(newCy), mercatorXToLon(newCx)),
            acrossMeters = newAcross,
        )
    }

    /**
     * Converts a vertical quick-scale drag delta ([deltaYPx] > 0 downward = zoom in, < 0 upward = zoom out)
     * into a continuous multiplicative zoom factor.
     */
    fun quickScaleZoomFactor(deltaYPx: Float, sensitivityPx: Float): Double {
        if (!deltaYPx.isFinite() || sensitivityPx <= 1f) return 1.0
        val exponent = (deltaYPx / sensitivityPx).toDouble().coerceIn(-1.5, 1.5)
        return exp(exponent)
    }

    /** PMTiles v3 Hilbert zxy -> tileId. */
    fun zxyToTileId(z: Int, x: Int, y: Int): Long {
        if (z == 0) return 0L
        val base = ((1L shl (2 * z)) - 1L) / 3L
        val n = 1L shl z
        var d = 0L
        var tx = x.toLong()
        var ty = y.toLong()
        var s = n shr 1
        while (s > 0L) {
            val rx = if ((tx and s) != 0L) 1L else 0L
            val ry = if ((ty and s) != 0L) 1L else 0L
            d += s * s * ((3L * rx) xor ry)
            if (ry == 0L) {
                if (rx == 1L) {
                    tx = s - 1L - tx
                    ty = s - 1L - ty
                }
                val tmp = tx
                tx = ty
                ty = tmp
            }
            s = s shr 1
        }
        return base + d
    }

    // -----------------------------------------------------------------------
    // Scale bar & British-English formatting
    // -----------------------------------------------------------------------

    data class ScaleBarSpec(val meters: Double, val label: String)

    private val SCALE_STEPS = doubleArrayOf(
        50.0, 100.0, 200.0, 500.0,
        1_000.0, 2_000.0, 5_000.0,
        10_000.0, 20_000.0, 50_000.0,
        100_000.0, 200_000.0, 500_000.0,
    )

    /** Choose a round scale bar whose length sits near ~20% of [acrossMeters] (200 m at 1000 m). */
    fun chooseScaleBar(acrossMeters: Double): ScaleBarSpec {
        val target = acrossMeters * 0.20
        var best = SCALE_STEPS.first()
        var bestErr = Double.MAX_VALUE
        for (s in SCALE_STEPS) {
            val err = abs(s - target)
            if (err < bestErr) {
                bestErr = err
                best = s
            }
        }
        val label = if (best >= 1000.0) "${(best / 1000.0).roundToInt()} km" else "${best.roundToInt()} m"
        return ScaleBarSpec(best, label)
    }

    fun formatDistance(meters: Double): String {
        val m = max(0.0, meters)
        return when {
            m < 950.0 -> {
                val rounded = if (m >= 100.0) ((m / 10.0).roundToInt() * 10) else m.roundToInt()
                "$rounded m"
            }
            m < 99_500.0 -> {
                val tenths = ((m / 100.0).roundToInt()) / 10.0
                String.format(java.util.Locale.UK, "%.1f km", tenths)
            }
            else -> "${(m / 1000.0).roundToInt()} km"
        }
    }

    fun formatMetresFigure(meters: Double): String {
        val m = max(0.0, meters)
        val rounded = if (m >= 100.0) ((m / 10.0).roundToInt() * 10) else m.roundToInt()
        return rounded.toString()
    }

    fun formatDuration(seconds: Int): String {
        val totalMin = ((seconds + 30) / 60).coerceAtLeast(1)
        return if (totalMin < 60) {
            "$totalMin min"
        } else {
            val h = totalMin / 60
            val m = totalMin % 60
            if (m == 0) "$h h" else "$h h $m min"
        }
    }

    fun formatEta(nowHour24: Int, nowMinute: Int, durationSeconds: Int): String {
        val addMin = ((durationSeconds + 30) / 60).coerceAtLeast(1)
        val totalMin = (nowHour24 * 60 + nowMinute + addMin) % (24 * 60)
        val h = totalMin / 60
        val m = totalMin % 60
        return String.format(java.util.Locale.UK, "%02d:%02d", h, m)
    }

    fun formatPlaceCount(count: Int): String = if (count == 1) "1 place" else "$count places"

    fun formatSavedCount(count: Int): String = "$count saved"

    fun formatByteSize(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return when {
            mb >= 1024.0 -> String.format(java.util.Locale.UK, "%.2f GB", mb / 1024.0)
            mb >= 1.0 -> String.format(java.util.Locale.UK, "%.0f MB", mb)
            else -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
        }
    }
}
