/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.drawCenteredText
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.pow

/**
 * Braun 3-tone street-plan palette from Maps.kt:
 *  - Blocks: 15% Ink over Paper (#DCDCD9)
 *  - Streets: Paper (#F2F2F0)
 *  - Water: quiet cool grey (#BFC6CA)
 *  - Active route: 4 dp Ink; Alternate route: 2 dp QuietInk
 *  - Place mark: 8 dp Paper + 6 dp Ink; Position: 6 dp Paper + 4 dp Orange
 */
object MapPalette {
    val Blocks: Color get() = lerp(Rams.Paper, Rams.Ink, 0.15f)
    val Streets: Color get() = Rams.Paper
    val Water: Color = Color(0xFFBFC6CA)
}

/**
 * Live Compose [Canvas] map window rendering offline PMTiles/MVT vector tiles in the
 * 3-tone Braun palette. Margin-to-margin, square corners, north always up (no bearing/rotation),
 * supporting stock-like multi-touch gestures: pinch-zoom about focal point, single-finger pan +
 * inertial fling, double-tap zoom in at point, two-finger tap zoom out, one-finger
 * double-tap-and-drag quick scale, and bottom-right attribution tap.
 */
@Composable
fun VectorMapWindow(
    viewport: MapViewport,
    tiles: List<ResolvedVectorTile>,
    modifier: Modifier = Modifier,
    position: GeoPoint? = null,
    route: List<GeoPoint>? = null,
    otherRoute: List<GeoPoint>? = null,
    mark: GeoPoint? = null,
    scale: Boolean = false,
    minAcrossMeters: Double = MapViewport.MIN_ACROSS_METERS,
    maxAcrossMeters: Double = MapViewport.MAX_ACROSS_METERS,
    onPan: ((dxPx: Float, dyPx: Float, widthPx: Float) -> Unit)? = null,
    onViewportChange: ((MapViewport) -> Unit)? = null,
    onAttributionClick: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val viewportRef = remember { arrayOf(viewport) }
    viewportRef[0] = viewport
    val currentMinAcross by rememberUpdatedState(minAcrossMeters)
    val currentMaxAcross by rememberUpdatedState(maxAcrossMeters)
    val currentOnPan by rememberUpdatedState(onPan)
    val currentOnViewportChange by rememberUpdatedState(onViewportChange)
    val currentOnAttributionClick by rememberUpdatedState(onAttributionClick)
    val currentHasTiles by rememberUpdatedState(tiles.isNotEmpty())
    var activeAnimJob by remember { mutableStateOf<Job?>(null) }

    val interactive = onViewportChange != null || onPan != null || (onAttributionClick != null && tiles.isNotEmpty())
    val gestureMod = if (interactive) {
        Modifier.pointerInput(interactive) {
            val touchSlop = viewConfiguration.touchSlop
            val doubleTapTimeoutMs = viewConfiguration.doubleTapTimeoutMillis
            val twoFingerTapMaxMs = 400L
            val doubleTapSlopPx = 96.dp.toPx()
            val quickScaleSensitivityPx = 180.dp.toPx()
            val attrHitW = 148.dp.toPx()
            val attrHitH = 44.dp.toPx()

            var lastTapTimeMs = 0L
            var lastTapPos = Offset.Zero

            fun applyViewportTransform(
                panDx: Float = 0f,
                panDy: Float = 0f,
                zoomFactor: Double = 1.0,
                focalX: Float = size.width * 0.5f,
                focalY: Float = size.height * 0.5f,
            ) {
                val vpCb = currentOnViewportChange
                if (vpCb != null) {
                    val next = GeoMath.transformViewport(
                        viewport = viewportRef[0],
                        widthPx = size.width.toFloat(),
                        heightPx = size.height.toFloat(),
                        panDxPx = panDx,
                        panDyPx = panDy,
                        zoomFactor = zoomFactor,
                        focalX = focalX,
                        focalY = focalY,
                        minAcrossMeters = currentMinAcross,
                        maxAcrossMeters = currentMaxAcross,
                    )
                    viewportRef[0] = next
                    vpCb(next)
                } else if (panDx != 0f || panDy != 0f) {
                    currentOnPan?.invoke(panDx, panDy, size.width.toFloat())
                }
            }

            fun animateZoomAbout(targetFactor: Double, focal: Offset) {
                val vpCb = currentOnViewportChange ?: return
                val startVp = viewportRef[0]
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val minA = currentMinAcross
                val maxA = currentMaxAcross
                activeAnimJob?.cancel()
                activeAnimJob = scope.launch {
                    val progress = Animatable(0f)
                    progress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    ) {
                        val factor = targetFactor.pow(value.toDouble())
                        val next = GeoMath.transformViewport(
                            viewport = startVp,
                            widthPx = w,
                            heightPx = h,
                            zoomFactor = factor,
                            focalX = focal.x,
                            focalY = focal.y,
                            minAcrossMeters = minA,
                            maxAcrossMeters = maxA,
                        )
                        viewportRef[0] = next
                        vpCb(next)
                    }
                }
            }

            awaitEachGesture {
                val firstDown = awaitFirstDown(requireUnconsumed = false)
                activeAnimJob?.cancel()
                activeAnimJob = null

                val startPos = firstDown.position
                val startTimeMs = firstDown.uptimeMillis
                val isSecondTapCandidate = currentOnViewportChange != null &&
                    lastTapTimeMs > 0L &&
                    (startTimeMs - lastTapTimeMs) in 1L..doubleTapTimeoutMs &&
                    hypot(startPos.x - lastTapPos.x, startPos.y - lastTapPos.y) <= doubleTapSlopPx

                val pointerStarts = HashMap<PointerId, Offset>().apply {
                    put(firstDown.id, firstDown.position)
                }
                var maxPointers = 1
                var hadMultiTouch = false
                var hadMultiTouchMove = false
                var movedBeyondSlop = false
                var isQuickScale = false
                var totalDx = 0f
                var totalDy = 0f
                var lastUpTimeMs = startTimeMs
                var lastUpPos = startPos
                var twoFingerCenter = startPos

                val velocityTracker = VelocityTracker()
                velocityTracker.addPosition(firstDown.uptimeMillis, firstDown.position)

                do {
                    val event = awaitPointerEvent()
                    event.changes.forEach { change ->
                        if (change.id !in pointerStarts) {
                            pointerStarts[change.id] = change.position
                        }
                    }
                    val pressedChanges = event.changes.filter { it.pressed }
                    val pressedCount = pressedChanges.size
                    if (pressedCount > maxPointers) maxPointers = pressedCount

                    if (pressedCount >= 2) {
                        hadMultiTouch = true
                        isQuickScale = false
                        // Compute average of starting positions for clean two-finger tap midpoint.
                        if (pressedChanges.size == 2) {
                            val a = pointerStarts[pressedChanges[0].id] ?: pressedChanges[0].position
                            val b = pointerStarts[pressedChanges[1].id] ?: pressedChanges[1].position
                            twoFingerCenter = Offset((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
                        }
                        if (!hadMultiTouchMove) {
                            val maxDisp = pressedChanges.maxOf { ch ->
                                val s = pointerStarts[ch.id] ?: ch.position
                                hypot(ch.position.x - s.x, ch.position.y - s.y)
                            }
                            if (maxDisp > touchSlop * 0.6f) {
                                hadMultiTouchMove = true
                                movedBeyondSlop = true
                            }
                        }
                        if (hadMultiTouchMove) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            if (centroid != Offset.Unspecified &&
                                (abs(zoomChange - 1f) > 1e-4f || panChange != Offset.Zero)
                            ) {
                                applyViewportTransform(
                                    panDx = panChange.x,
                                    panDy = panChange.y,
                                    zoomFactor = zoomChange.toDouble(),
                                    focalX = centroid.x,
                                    focalY = centroid.y,
                                )
                            }
                        }
                        event.changes.forEach { change ->
                            if (change.positionChanged()) change.consume()
                        }
                    } else if (!hadMultiTouch) {
                        val change = event.changes.firstOrNull { it.id == firstDown.id }
                            ?: event.changes.firstOrNull()
                        if (change != null) {
                            lastUpTimeMs = change.uptimeMillis
                            lastUpPos = change.position
                            if (change.pressed) {
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val delta = change.position - change.previousPosition
                                totalDx += delta.x
                                totalDy += delta.y
                                if (!movedBeyondSlop && hypot(totalDx, totalDy) > touchSlop) {
                                    movedBeyondSlop = true
                                    if (isSecondTapCandidate) {
                                        isQuickScale = true
                                    }
                                }
                                if (movedBeyondSlop) {
                                    if (isQuickScale) {
                                        val qZoom = GeoMath.quickScaleZoomFactor(
                                            deltaYPx = delta.y,
                                            sensitivityPx = quickScaleSensitivityPx,
                                        )
                                        if (abs(qZoom - 1.0) > 1e-5) {
                                            applyViewportTransform(
                                                zoomFactor = qZoom,
                                                focalX = size.width * 0.5f,
                                                focalY = size.height * 0.5f,
                                            )
                                        }
                                    } else if (delta != Offset.Zero) {
                                        applyViewportTransform(panDx = delta.x, panDy = delta.y)
                                    }
                                    change.consume()
                                }
                            }
                        }
                    } else {
                        // One finger remaining after a pinch: allow continuous pan.
                        val active = pressedChanges.firstOrNull()
                        if (active != null && hadMultiTouchMove) {
                            velocityTracker.addPosition(active.uptimeMillis, active.position)
                            val delta = active.position - active.previousPosition
                            if (delta != Offset.Zero) {
                                applyViewportTransform(panDx = delta.x, panDy = delta.y)
                                active.consume()
                            }
                        }
                        event.changes.firstOrNull()?.let { lastUpTimeMs = it.uptimeMillis }
                    }
                } while (event.changes.any { it.pressed })

                // Two-finger single tap -> smooth 0.5x zoom out about two-finger midpoint.
                if (hadMultiTouch && !hadMultiTouchMove && maxPointers == 2 &&
                    (lastUpTimeMs - startTimeMs) <= twoFingerTapMaxMs
                ) {
                    lastTapTimeMs = 0L
                    animateZoomAbout(targetFactor = 0.5, focal = twoFingerCenter)
                    return@awaitEachGesture
                }

                // Clean single-finger tap -> attribution hit or double-tap zoom in.
                if (!hadMultiTouch && !movedBeyondSlop) {
                    val onAttr = currentOnAttributionClick
                    if (onAttr != null && currentHasTiles &&
                        lastUpPos.x >= size.width - attrHitW &&
                        lastUpPos.y >= size.height - attrHitH
                    ) {
                        lastTapTimeMs = 0L
                        onAttr()
                        return@awaitEachGesture
                    }
                    if (isSecondTapCandidate) {
                        lastTapTimeMs = 0L
                        animateZoomAbout(targetFactor = 2.0, focal = lastUpPos)
                    } else {
                        lastTapTimeMs = lastUpTimeMs
                        lastTapPos = lastUpPos
                    }
                    return@awaitEachGesture
                }

                lastTapTimeMs = 0L

                // Inertial pan fling after single-finger drag (not quick-scale).
                if (!hadMultiTouch && !isQuickScale && movedBeyondSlop) {
                    val vel = velocityTracker.calculateVelocity()
                    if (hypot(vel.x, vel.y) > 150f) {
                        activeAnimJob = scope.launch {
                            var prev = Offset.Zero
                            val anim = Animatable(Offset.Zero, Offset.VectorConverter)
                            anim.animateDecay(
                                initialVelocity = Offset(vel.x, vel.y),
                                animationSpec = exponentialDecay(frictionMultiplier = 2.4f),
                            ) {
                                val step = value - prev
                                prev = value
                                if (step != Offset.Zero) {
                                    applyViewportTransform(panDx = step.x, panDy = step.y)
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        Modifier
    }

    Canvas(modifier.fillMaxWidth().clipToBounds().testTag("vector_map_window").then(gestureMod)) {
        val worldMeters = GeoMath.mercatorSpanMetersAtLat(viewport.center.lat)
        val fracAcross = viewport.acrossMeters / worldMeters
        val pxPerWorld = size.width / fracAcross
        val cx = GeoMath.lonToMercatorX(viewport.center.lon)
        val cy = GeoMath.latToMercatorY(viewport.center.lat)
        val halfW = size.width * 0.5f
        val halfH = size.height * 0.5f

        fun geoToPx(pt: GeoPoint): Offset {
            val mx = GeoMath.lonToMercatorX(pt.lon)
            val my = GeoMath.latToMercatorY(pt.lat)
            return Offset(
                ((mx - cx) * pxPerWorld + halfW).toFloat(),
                ((my - cy) * pxPerWorld + halfH).toFloat(),
            )
        }

        fun tileToPx(rt: ResolvedVectorTile, extent: Int, tx: Int, ty: Int): Offset {
            val n = (1 shl rt.z).toDouble()
            val mx = (rt.x + tx.toDouble() / extent) / n
            val my = (rt.y + ty.toDouble() / extent) / n
            return Offset(
                ((mx - cx) * pxPerWorld + halfW).toFloat(),
                ((my - cy) * pxPerWorld + halfH).toFloat(),
            )
        }

        val metersPerPx = (viewport.acrossMeters / size.width.coerceAtLeast(1f)).toFloat()
        val k = 1f / metersPerPx.coerceAtLeast(0.05f)

        // 1. Flat Braun blocks ground
        drawRect(MapPalette.Blocks)

        // 2. Water polygons & rivers/canals
        for (rt in tiles) {
            val layer = rt.tile.layers["water"] ?: continue
            val ext = layer.extent
            for (feat in layer.features) {
                when (feat.type) {
                    MvtGeomType.Polygon -> {
                        for (ring in feat.parts) {
                            if (ring.size < 3) continue
                            val path = Path()
                            val p0 = tileToPx(rt, ext, ring[0].x, ring[0].y)
                            path.moveTo(p0.x, p0.y)
                            for (i in 1 until ring.size) {
                                val pi = tileToPx(rt, ext, ring[i].x, ring[i].y)
                                path.lineTo(pi.x, pi.y)
                            }
                            path.close()
                            drawPath(path, MapPalette.Water)
                        }
                    }
                    MvtGeomType.LineString -> {
                        val widthM = when (feat.tags["kind"]) {
                            "canal" -> 38f
                            "river" -> 44f
                            else -> 14f
                        }
                        val strokePx = (widthM * k).coerceIn(2.dp.toPx(), 40.dp.toPx())
                        for (part in feat.parts) {
                            if (part.size < 2) continue
                            val path = Path()
                            val p0 = tileToPx(rt, ext, part[0].x, part[0].y)
                            path.moveTo(p0.x, p0.y)
                            for (i in 1 until part.size) {
                                val pi = tileToPx(rt, ext, part[i].x, part[i].y)
                                path.lineTo(pi.x, pi.y)
                            }
                            drawPath(
                                path,
                                MapPalette.Water,
                                style = Stroke(strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                    }
                    else -> Unit
                }
            }
        }

        // 3. Roads (minor -> named -> major) in Paper
        val roadLabels = ArrayList<LabelCandidate>()
        for (passClass in arrayOf("minor", "named", "major")) {
            val nominalMeters = when (passClass) {
                "major" -> 34f
                "named" -> 24f
                else -> 14f
            }
            val minPx = when (passClass) {
                "major" -> 3.0.dp.toPx()
                "named" -> 1.8.dp.toPx()
                else -> 1.0.dp.toPx()
            }
            val maxPx = when (passClass) {
                "major" -> 18.dp.toPx()
                "named" -> 13.dp.toPx()
                else -> 8.dp.toPx()
            }
            val strokePx = (nominalMeters * k).coerceIn(minPx, maxPx)

            for (rt in tiles) {
                val layer = rt.tile.layers["roads"] ?: continue
                val ext = layer.extent
                for (feat in layer.features) {
                    if (feat.type != MvtGeomType.LineString) continue
                    val cls = feat.tags["class"] ?: "minor"
                    if (cls != passClass) continue
                    val roadName = feat.tags["name"]
                    for (part in feat.parts) {
                        if (part.size < 2) continue
                        val path = Path()
                        val pts = ArrayList<Offset>(part.size)
                        for (i in part.indices) {
                            val pt = tileToPx(rt, ext, part[i].x, part[i].y)
                            pts.add(pt)
                            if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                        }
                        drawPath(
                            path,
                            MapPalette.Streets,
                            style = Stroke(strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                        if (!roadName.isNullOrEmpty() && viewport.acrossMeters <= 3500.0 && pts.size >= 2) {
                            val mid = pts.size / 2
                            val a = pts[mid - 1]
                            val b = pts[mid]
                            val segLen = hypot(b.x - a.x, b.y - a.y)
                            if (segLen >= 28.dp.toPx()) {
                                var deg = (atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble()) * 180.0 / PI).toFloat()
                                if (deg > 90f) deg -= 180f
                                if (deg < -90f) deg += 180f
                                val c = Offset((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
                                if (c.x in 30f..(size.width - 30f) && c.y in 20f..(size.height - 34f)) {
                                    roadLabels.add(LabelCandidate(roadName, c, deg, priority = if (cls == "major") 0 else 1))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Street & place labels (de-cluttered; omitted over active route)
        val textPx = 12.sp.toPx()
        val placedCenters = ArrayList<Offset>()
        val minSpacingPx = 76.dp.toPx()
        val routePx = route?.map(::geoToPx)

        // Place names (cities/towns/suburbs) at wider zooms
        if (viewport.acrossMeters > 2500.0) {
            for (rt in tiles) {
                val layer = rt.tile.layers["places"] ?: continue
                val ext = layer.extent
                for (feat in layer.features) {
                    if (feat.type != MvtGeomType.Point) continue
                    val name = feat.tags["name"] ?: continue
                    val pt = feat.parts.firstOrNull()?.firstOrNull() ?: continue
                    val c = tileToPx(rt, ext, pt.x, pt.y)
                    if (c.x !in 32f..(size.width - 32f) || c.y !in 24f..(size.height - 36f)) continue
                    if (placedCenters.none { hypot(it.x - c.x, it.y - c.y) < minSpacingPx }) {
                        drawCenteredText(name, c.x, c.y + textPx * 0.35f, textPx, Rams.QuietInk)
                        placedCenters.add(c)
                    }
                }
            }
        } else {
            val seenNames = HashSet<String>()
            for (cand in roadLabels.sortedBy { it.priority }) {
                if (placedCenters.size >= 14) break
                if (!seenNames.add(cand.text)) continue
                if (routePx != null && isNearPolyline(cand.center, routePx, 24.dp.toPx())) continue
                if (placedCenters.any { hypot(it.x - cand.center.x, it.y - cand.center.y) < minSpacingPx }) continue
                val base = cand.center.y + textPx * 0.35f
                if (kotlin.math.abs(cand.angleDeg) > 4f) {
                    rotate(cand.angleDeg, cand.center) {
                        drawCenteredText(cand.text, cand.center.x, base, textPx, Rams.QuietInk)
                    }
                } else {
                    drawCenteredText(cand.text, cand.center.x, base, textPx, Rams.QuietInk)
                }
                placedCenters.add(cand.center)
            }
        }

        // 5. Alternate & active routes
        if (otherRoute != null && otherRoute.size >= 2) {
            drawGeoWay(otherRoute.map(::geoToPx), Rams.QuietInk, 2.dp)
        }
        if (routePx != null && routePx.size >= 2) {
            drawGeoWay(routePx, Rams.Ink, 4.dp)
        }

        // 6. Marked place & orange position light
        if (mark != null) {
            val mp = geoToPx(mark)
            drawCircle(Rams.Paper, 8.dp.toPx(), mp)
            drawCircle(Rams.Ink, 6.dp.toPx(), mp)
        }
        if (position != null) {
            val pp = geoToPx(position)
            drawCircle(Rams.Paper, 6.dp.toPx(), pp)
            drawCircle(Rams.Orange, 4.dp.toPx(), pp)
        }

        // 7. Ruled scale bar
        if (scale) {
            val spec = GeoMath.chooseScaleBar(viewport.acrossMeters)
            val barLenPx = (spec.meters * k).toFloat().coerceIn(36.dp.toPx(), size.width * 0.42f)
            drawScaleBar(barLenPx, spec.label)
        }

        // 8. OpenStreetMap ODbL-1.0 attribution (bottom-right, opposite scale bar)
        if (tiles.isNotEmpty()) {
            drawMapAttribution("© OpenStreetMap")
        }
    }
}

/**
 * Direct metric-plan Canvas window (exact 1:1 renderer for local metric street plans
 * and storybook golden verification).
 */
@Composable
fun MetricPlanMapWindow(
    scene: MetricPlanScene,
    modifier: Modifier = Modifier,
    scale: Boolean = false,
) {
    Canvas(modifier.fillMaxWidth().clipToBounds()) {
        val k = size.width / scene.across
        fun p(o: PlanPoint) = Offset(
            (o.x - scene.cx) * k + size.width / 2f,
            (o.y - scene.cy) * k + size.height / 2f,
        )

        drawRect(MapPalette.Blocks)
        if (scene.canal.size >= 2) {
            val canalPath = Path().apply {
                val pts = scene.canal.map(::p)
                moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.lastIndex) {
                    val mid = (pts[i] + pts[i + 1]) / 2f
                    quadraticTo(pts[i].x, pts[i].y, mid.x, mid.y)
                }
                lineTo(pts.last().x, pts.last().y)
            }
            drawPath(canalPath, MapPalette.Water, style = Stroke(60f * k, join = StrokeJoin.Round))
        }
        scene.streets.forEach { st ->
            drawLine(MapPalette.Streets, p(st.a), p(st.b), st.widthMeters * k)
        }
        scene.streetNames
            .filter { scene.route == null || !it.underRoute }
            .forEach { n ->
                val c = p(n.at)
                val text = 12.sp.toPx()
                val base = c.y + text * 0.35f
                if (n.upright) {
                    rotate(-90f, c) { drawCenteredText(n.text, c.x, base, text, Rams.QuietInk) }
                } else {
                    drawCenteredText(n.text, c.x, base, text, Rams.QuietInk)
                }
            }
        if (scene.otherRoute != null && scene.otherRoute.size >= 2) {
            drawGeoWay(scene.otherRoute.map(::p), Rams.QuietInk, 2.dp)
        }
        if (scene.route != null && scene.route.size >= 2) {
            drawGeoWay(scene.route.map(::p), Rams.Ink, 4.dp)
        }
        if (scene.mark != null) {
            val mp = p(scene.mark)
            drawCircle(Rams.Paper, 8.dp.toPx(), mp)
            drawCircle(Rams.Ink, 6.dp.toPx(), mp)
        }
        if (scene.position != null) {
            val pp = p(scene.position)
            drawCircle(Rams.Paper, 6.dp.toPx(), pp)
            drawCircle(Rams.Orange, 4.dp.toPx(), pp)
        }
        if (scale) {
            val spec = GeoMath.chooseScaleBar(scene.across.toDouble())
            drawScaleBar(spec.meters.toFloat() * k, spec.label)
        }
    }
}

private data class LabelCandidate(
    val text: String,
    val center: Offset,
    val angleDeg: Float,
    val priority: Int,
)

private fun isNearPolyline(p: Offset, poly: List<Offset>, thresholdPx: Float): Boolean {
    for (i in 0 until poly.size - 1) {
        val a = poly[i]
        val b = poly[i + 1]
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        val t = if (len2 < 1e-3f) 0f else (((p.x - a.x) * dx + (p.y - a.y) * dy) / len2).coerceIn(0f, 1f)
        val cx = a.x + t * dx
        val cy = a.y + t * dy
        if (hypot(p.x - cx, p.y - cy) <= thresholdPx) return true
    }
    return false
}

private fun DrawScope.drawGeoWay(points: List<Offset>, color: Color, width: Dp) {
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    }
    drawPath(path, color, style = Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawScaleBar(lengthPx: Float, label: String) {
    val x = 12.dp.toPx()
    val y = size.height - 14.dp.toPx()
    val w = 1.5.dp.toPx()
    val tick = 5.dp.toPx()
    drawLine(Rams.Ink, Offset(x, y), Offset(x + lengthPx, y), w)
    drawLine(Rams.Ink, Offset(x, y - tick), Offset(x, y + w / 2f), w)
    drawLine(Rams.Ink, Offset(x + lengthPx, y - tick), Offset(x + lengthPx, y + w / 2f), w)
    drawCenteredText(label, x + lengthPx / 2f, y - 6.dp.toPx(), 12.sp.toPx(), Rams.Ink)
}

private val attributionPaint = ThreadLocal.withInitial {
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
}

private fun DrawScope.drawMapAttribution(text: String) {
    val paint = attributionPaint.get()!!
    val x = size.width - 12.dp.toPx()
    val baseline = size.height - 14.dp.toPx()
    drawIntoCanvas { canvas ->
        paint.textSize = 11.sp.toPx()
        paint.color = Rams.QuietInk.toArgb()
        canvas.nativeCanvas.drawText(text, x, baseline, paint)
    }
}
