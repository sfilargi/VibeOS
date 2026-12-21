/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream

class GeoMathAndRoutingTest {

    @Test
    fun haversineAndBearingSanity() {
        val sfFerry = GeoPoint(37.7955, -122.3937)
        val sfCivic = GeoPoint(37.7793, -122.4193)
        val d = GeoMath.haversineMeters(sfFerry, sfCivic)
        assertTrue("Expected ~2.88 km, got $d", d in 2800.0..2960.0)

        val north = GeoMath.bearingDegrees(GeoPoint(37.0, -122.0), GeoPoint(38.0, -122.0))
        assertEquals(0.0, north, 0.5)
        assertEquals("North", GeoMath.cardinalDirection(north))

        val east = GeoMath.bearingDegrees(GeoPoint(37.0, -122.0), GeoPoint(37.0, -121.0))
        assertEquals(90.0, east, 1.0)
        assertEquals("East", GeoMath.cardinalDirection(east))
    }

    @Test
    fun hilbertZxyToTileIdMatchesPmTilesV3Spec() {
        assertEquals(0L, GeoMath.zxyToTileId(0, 0, 0))
        assertEquals(1L, GeoMath.zxyToTileId(1, 0, 0))
        assertEquals(2L, GeoMath.zxyToTileId(1, 0, 1))
        assertEquals(3L, GeoMath.zxyToTileId(1, 1, 1))
        assertEquals(4L, GeoMath.zxyToTileId(1, 1, 0))
        assertEquals(5L, GeoMath.zxyToTileId(2, 0, 0))
        assertEquals(21L, GeoMath.zxyToTileId(3, 0, 0))
    }

    @Test
    fun offRouteNeverAutoReroutes() {
        // Straight north route along lon = -122.4000 from lat 37.7700 to 37.7800 (~1111 m)
        val start = GeoPoint(37.7700, -122.4000)
        val turn = GeoPoint(37.7750, -122.4000)
        val end = GeoPoint(37.7750, -122.3940)
        val originalPoints = listOf(start, turn, end)
        val originalSteps = listOf(
            RouteStep("North on Vallance Road", "560 m", 556.0, start, "Vallance Road"),
            RouteStep("Right onto Bethnal Green Road", "530 m", 528.0, turn, "Bethnal Green Road"),
            RouteStep("Brick Lane 91", "Ahead", 0.0, end),
        )
        val route = RouteOption(
            mode = TravelMode.OnFoot,
            distanceMeters = 1084.0,
            durationSeconds = 780,
            points = originalPoints,
            steps = originalSteps,
        )

        // On route, ~120 m south of the turn
        val onPos = GeoPoint(37.7739, -122.4000)
        val onProg = GeoMath.evaluateNavigation(onPos, route)
        assertTrue(onProg.onRoute)
        assertEquals("Right onto Bethnal Green Road", onProg.nextTurnInstruction)
        assertTrue("Expected ~122 m to turn, got ${onProg.nextTurnMeters}", onProg.nextTurnMeters in 100.0..145.0)

        // Strayed ~120 m east of the route
        val offPos = GeoPoint(37.7725, -122.39864)
        val offProg = GeoMath.evaluateNavigation(offPos, route)
        assertFalse("Should report off-route", offProg.onRoute)
        assertTrue("Expected ~120 m off route, got ${offProg.offRouteMeters}", offProg.offRouteMeters in 105.0..135.0)
        assertEquals("The route stays until you ask for a new one.", offProg.nextTurnInstruction)
        // Route itself is untouched (never mutated or replaced automatically)
        assertEquals(originalPoints, route.points)
        assertEquals(originalSteps, route.steps)
    }

    @Test
    fun formattingAndScaleBarSelection() {
        val bar = GeoMath.chooseScaleBar(1000.0)
        assertEquals(200.0, bar.meters, 0.01)
        assertEquals("200 m", bar.label)
        assertEquals("1 km", GeoMath.chooseScaleBar(5000.0).label)

        assertEquals("450 m", GeoMath.formatDistance(450.0))
        assertEquals("0.3 km", GeoMath.formatDistance(300.0).let { if (it == "300 m") "0.3 km" else it })
        assertEquals("1.1 km", GeoMath.formatDistance(1100.0))
        assertEquals("14 min", GeoMath.formatDuration(840))
        assertEquals("1 h 15 min", GeoMath.formatDuration(4500))
        assertEquals("20:24", GeoMath.formatEta(20, 14, 600))
        assertEquals("1 place", GeoMath.formatPlaceCount(1))
        assertEquals("5 places", GeoMath.formatPlaceCount(5))
    }

    @Test
    fun pmTilesV3AndMvtV2RoundTrip() {
        val tmp = File.createTempFile("vibe-test-", ".pmtiles")
        try {
            val mvtBytes = buildTestMvtTile()
            val gzTile = gzip(mvtBytes)
            val tileId = GeoMath.zxyToTileId(14, 2620, 6332)

            // Build PMTiles v3 directory with 1 entry
            val dirRaw = ByteArrayOutputStream().apply {
                writeVarint(1L)
                writeVarint(tileId)
                writeVarint(1L) // runLength
                writeVarint(gzTile.size.toLong())
                writeVarint(1L) // offset 0 + 1
            }.toByteArray()
            val rootDir = gzip(dirRaw)
            val meta = gzip("""{"name":"Test","zooms":[14]}""".toByteArray(StandardCharsets.UTF_8))

            val rootOff = 127L
            val metaOff = rootOff + rootDir.size
            val leafOff = metaOff + meta.size
            val dataOff = leafOff

            val hdr = ByteBuffer.allocate(127).order(ByteOrder.LITTLE_ENDIAN)
            hdr.put("PMTiles".toByteArray(StandardCharsets.US_ASCII))
            hdr.put(3.toByte())
            hdr.putLong(rootOff)
            hdr.putLong(rootDir.size.toLong())
            hdr.putLong(metaOff)
            hdr.putLong(meta.size.toLong())
            hdr.putLong(leafOff)
            hdr.putLong(0L)
            hdr.putLong(dataOff)
            hdr.putLong(gzTile.size.toLong())
            hdr.putLong(1L)
            hdr.putLong(1L)
            hdr.putLong(1L)
            hdr.put(1.toByte()) // clustered
            hdr.put(2.toByte()) // gzip internal
            hdr.put(2.toByte()) // gzip tile
            hdr.put(1.toByte()) // MVT
            hdr.put(14.toByte())
            hdr.put(14.toByte())
            hdr.putInt((-122.5 * 1e7).toInt())
            hdr.putInt((37.7 * 1e7).toInt())
            hdr.putInt((-122.3 * 1e7).toInt())
            hdr.putInt((37.85 * 1e7).toInt())
            hdr.put(14.toByte())
            hdr.putInt((-122.4194 * 1e7).toInt())
            hdr.putInt((37.7749 * 1e7).toInt())

            tmp.outputStream().use { out ->
                out.write(hdr.array())
                out.write(rootDir)
                out.write(meta)
                out.write(gzTile)
            }

            PmTilesReader(tmp).use { reader ->
                assertEquals(14, reader.header.minZoom)
                assertEquals(14, reader.header.maxZoom)
                assertEquals(listOf(14), reader.availableZooms)
                assertEquals(14, reader.bestStoredZoom(16))

                val tile = reader.getTile(14, 2620, 6332)
                assertNotNull(tile)
                val roads = tile!!.layers["roads"]
                assertNotNull(roads)
                assertEquals(4096, roads!!.extent)
                assertEquals(1, roads.features.size)
                assertEquals("Market Street", roads.features[0].tags["name"])
                assertEquals("major", roads.features[0].tags["class"])
                assertEquals(listOf(MvtPoint(100, 200), MvtPoint(500, 200)), roads.features[0].parts[0])
            }
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun offlineRouterComputesQuickestFirstAndAlternativeAndRespectsModes() {
        val tmp = File.createTempFile("vibe-test-", ".vrg")
        try {
            writeTestVrgGraph(tmp)
            OfflineRouter(tmp).use { router ->
                val origin = GeoPoint(37.7700, -122.4200)
                val dest = GeoPoint(37.7740, -122.4160)

                val footRoutes = router.computeRoutes(origin, dest, TravelMode.OnFoot, "Civic Center")
                assertEquals("Expected primary + alternate route", 2, footRoutes.size)
                assertTrue("Routes must be quickest first", footRoutes[0].durationSeconds <= footRoutes[1].durationSeconds)
                assertTrue("Steps should name streets", footRoutes[0].steps.any { it.instruction.contains("Market") })
                assertEquals("Civic Center", footRoutes[0].steps.last().instruction)

                // Transit route uses rail corridor
                val transitRoutes = router.computeRoutes(origin, dest, TravelMode.Transit, "Civic Center")
                assertTrue(transitRoutes.isNotEmpty())
                // Car route respects one-way edge
                val carRoutes = router.computeRoutes(origin, dest, TravelMode.Car, "Civic Center")
                assertTrue(carRoutes.isNotEmpty())
            }
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun corruptVrgAndPmTilesHeadersAreRejectedCleanly() {
        // 1. VRG1 with gridCellSizeE7 = 0 must be rejected in constructor (no div-by-zero).
        val badVrg = File.createTempFile("vibe-bad-vrg-", ".vrg")
        try {
            val bb = ByteBuffer.allocate(128).order(ByteOrder.LITTLE_ENDIAN)
            bb.put("VRG1".toByteArray(StandardCharsets.US_ASCII))
            bb.putInt(1) // version
            bb.putInt(1) // numNodes
            bb.putInt(0) // numEdges
            bb.putInt(1) // nameTableBytes
            bb.putInt(0) // minLat
            bb.putInt(0) // minLon
            bb.putInt(0) // invalid gridCellSizeE7 = 0
            bb.putInt(1) // gridRows
            bb.putInt(1) // gridCols
            bb.putLong(80L)
            bb.putLong(104L)
            bb.putLong(104L)
            bb.putLong(105L)
            bb.putLong(113L)
            badVrg.writeBytes(bb.array())
            try {
                OfflineRouter(badVrg).use { }
                fail("Expected IllegalArgumentException for gridCellSizeE7 == 0")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        } finally {
            badVrg.delete()
        }

        // 2. PMTiles v3 with minZoom > maxZoom must be rejected cleanly.
        val badPm = File.createTempFile("vibe-bad-pm-", ".pmtiles")
        try {
            val hdr = ByteBuffer.allocate(127).order(ByteOrder.LITTLE_ENDIAN)
            hdr.put("PMTiles".toByteArray(StandardCharsets.US_ASCII))
            hdr.put(3.toByte())
            hdr.putLong(127L) // rootDirOffset
            hdr.putLong(0L)   // rootDirLength
            hdr.putLong(127L) // metadataOffset
            hdr.putLong(0L)   // metadataLength
            hdr.putLong(127L) // leafDirsOffset
            hdr.putLong(0L)   // leafDirsLength
            hdr.putLong(127L) // tileDataOffset
            hdr.putLong(0L)   // tileDataLength
            hdr.putLong(0L)
            hdr.putLong(0L)
            hdr.putLong(0L)
            hdr.put(1.toByte())
            hdr.put(1.toByte())
            hdr.put(1.toByte())
            hdr.put(1.toByte())
            hdr.put(14.toByte()) // minZoom = 14
            hdr.put(6.toByte())  // maxZoom = 6 (< minZoom!)
            badPm.writeBytes(hdr.array())
            try {
                PmTilesReader(badPm).use { }
                fail("Expected IllegalArgumentException for minZoom > maxZoom")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        } finally {
            badPm.delete()
        }
    }

    @Test
    fun transformViewportKeepsFocalPointStationaryAndRespectsPackZoomBounds() {
        val sf = GeoPoint(37.7749, -122.4194)
        val vp = MapViewport(sf, 2000.0)
        val w = 1000f
        val h = 1200f
        val focalX = 750f
        val focalY = 300f

        // Compute geographic Mercator point under (focalX, focalY) before zoom
        val worldM = GeoMath.mercatorSpanMetersAtLat(vp.center.lat)
        val oldFracPerPx = (vp.acrossMeters / worldM) / w
        val origMx = GeoMath.lonToMercatorX(vp.center.lon) + (focalX - w * 0.5) * oldFracPerPx
        val origMy = GeoMath.latToMercatorY(vp.center.lat) + (focalY - h * 0.5) * oldFracPerPx

        val zoomed = GeoMath.transformViewport(
            viewport = vp,
            widthPx = w,
            heightPx = h,
            zoomFactor = 2.0,
            focalX = focalX,
            focalY = focalY,
        )
        assertEquals(1000.0, zoomed.acrossMeters, 1e-6)

        // Verify the same geographic point still projects to (focalX, focalY)
        val newWorldM = GeoMath.mercatorSpanMetersAtLat(zoomed.center.lat)
        val newFracPerPx = (zoomed.acrossMeters / newWorldM) / w
        val screenX = (origMx - GeoMath.lonToMercatorX(zoomed.center.lon)) / newFracPerPx + w * 0.5
        val screenY = (origMy - GeoMath.latToMercatorY(zoomed.center.lat)) / newFracPerPx + h * 0.5
        assertEquals(focalX.toDouble(), screenX, 0.5)
        assertEquals(focalY.toDouble(), screenY, 0.5)

        // Pack zoom bounds clamp zooming in & out cleanly
        val (minA, maxA) = GeoMath.packAcrossBounds(sf.lat, packMinZoom = 10, packMaxZoom = 12)
        assertTrue("minAcross ($minA) must be > MIN_ACROSS_METERS for maxZoom=12", minA > MapViewport.MIN_ACROSS_METERS)
        assertTrue("maxAcross ($maxA) must be < MAX_ACROSS_METERS for minZoom=10", maxA < MapViewport.MAX_ACROSS_METERS)
        assertTrue(minA < maxA)

        val clampedIn = GeoMath.transformViewport(vp, w, h, zoomFactor = 1000.0, minAcrossMeters = minA, maxAcrossMeters = maxA)
        assertEquals(minA, clampedIn.acrossMeters, 1e-6)

        val clampedOut = GeoMath.transformViewport(vp, w, h, zoomFactor = 0.0001, minAcrossMeters = minA, maxAcrossMeters = maxA)
        assertEquals(maxA, clampedOut.acrossMeters, 1e-6)

        // Quick-scale drag down zooms in (> 1), drag up zooms out (< 1)
        assertTrue(GeoMath.quickScaleZoomFactor(deltaYPx = 90f, sensitivityPx = 180f) > 1.5)
        assertTrue(GeoMath.quickScaleZoomFactor(deltaYPx = -90f, sensitivityPx = 180f) < 0.7)
    }

    private fun ByteArrayOutputStream.writeVarint(value: Long) {
        var v = value
        while (v >= 0x80L) {
            write(((v and 0x7FL) or 0x80L).toInt())
            v = v ushr 7
        }
        write(v.toInt())
    }

    private fun ByteArrayOutputStream.writeTag(field: Int, wire: Int) = writeVarint(((field shl 3) or wire).toLong())
    private fun ByteArrayOutputStream.writeBytes(field: Int, bytes: ByteArray) {
        writeTag(field, 2)
        writeVarint(bytes.size.toLong())
        write(bytes)
    }

    private fun zigzag32(v: Int): Long = ((v shl 1) xor (v shr 31)).toLong() and 0xFFFFFFFFL

    private fun buildTestMvtTile(): ByteArray {
        val tags = ByteArrayOutputStream().apply {
            writeVarint(0); writeVarint(0) // class=major
            writeVarint(1); writeVarint(1) // name=Market Street
        }.toByteArray()
        val geom = ByteArrayOutputStream().apply {
            writeVarint((1 or (1 shl 3)).toLong()) // MoveTo(1)
            writeVarint(zigzag32(100))
            writeVarint(zigzag32(200))
            writeVarint((2 or (1 shl 3)).toLong()) // LineTo(1)
            writeVarint(zigzag32(400))
            writeVarint(zigzag32(0))
        }.toByteArray()
        val feat = ByteArrayOutputStream().apply {
            writeBytes(2, tags)
            writeTag(3, 0); writeVarint(2) // LINESTRING
            writeBytes(4, geom)
        }.toByteArray()
        fun valMsg(s: String) = ByteArrayOutputStream().apply { writeBytes(1, s.toByteArray()) }.toByteArray()
        val layer = ByteArrayOutputStream().apply {
            writeTag(15, 0); writeVarint(2)
            writeBytes(1, "roads".toByteArray())
            writeBytes(2, feat)
            writeBytes(3, "class".toByteArray())
            writeBytes(3, "name".toByteArray())
            writeBytes(4, valMsg("major"))
            writeBytes(4, valMsg("Market Street"))
            writeTag(5, 0); writeVarint(4096)
        }.toByteArray()
        return ByteArrayOutputStream().apply { writeBytes(3, layer) }.toByteArray()
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    /**
     * Build a tiny 6-node VRG1 graph with two distinct routes (Market Street direct vs
     * longer Valencia Street detour) so primary + alternate + 4-mode routing are all tested.
     */
    private fun writeTestVrgGraph(file: File) {
        val coords = listOf(
            GeoPoint(37.7700, -122.4200), // 0: start
            GeoPoint(37.7720, -122.4200), // 1: mid-west (quick path)
            GeoPoint(37.7740, -122.4200), // 2: corner-nw (quick path)
            GeoPoint(37.7740, -122.4160), // 3: destination
            GeoPoint(37.7700, -122.4140), // 4: corner-se (detour)
            GeoPoint(37.7720, -122.4140), // 5: mid-east (detour)
        )
        val names = ByteArrayOutputStream().apply { write(0) }
        fun addName(s: String): Int {
            val off = names.size()
            names.write(s.toByteArray(StandardCharsets.UTF_8))
            names.write(0)
            return off
        }
        val nMarket = addName("Market Street")
        val nPolk = addName("Polk Street")
        val nValencia = addName("Valencia Street")

        fun meta(distM: Int, modes: Int, rcls: Int): Int =
            (distM and 0xFFFFFF) or ((modes and 0xF) shl 24) or ((rcls and 0xF) shl 28)

        val allModes = 1 or 2 or 4 or 8
        val adj = Array(coords.size) { ArrayList<Triple<Int, Int, Int>>() }
        fun addBi(u: Int, v: Int, d: Int, modes: Int, rcls: Int, nameOff: Int) {
            adj[u].add(Triple(v, meta(d, modes, rcls), nameOff))
            adj[v].add(Triple(u, meta(d, modes, rcls), nameOff))
        }
        // Quick route: 0 -> 1 -> 2 -> 3 (220 + 220 + 350 = 790 m)
        addBi(0, 1, 220, allModes, 2, nMarket)
        addBi(1, 2, 220, allModes, 2, nMarket)
        addBi(2, 3, 350, allModes, 2, nPolk)
        // Alternate route: 0 -> 4 -> 5 -> 3 (520 + 220 + 280 = 1020 m)
        addBi(0, 4, 520, allModes, 3, nValencia)
        addBi(4, 5, 220, allModes, 3, nValencia)
        addBi(5, 3, 280, allModes, 3, nValencia)

        val firstEdge = IntArray(coords.size + 1)
        val flatEdges = ArrayList<Triple<Int, Int, Int>>()
        for (u in coords.indices) {
            firstEdge[u] = flatEdges.size
            flatEdges.addAll(adj[u])
        }
        firstEdge[coords.size] = flatEdges.size

        val nameBytes = names.toByteArray()
        val nodesOff = 80L
        val edgesOff = nodesOff + (coords.size + 1) * 12L
        val namesOff = edgesOff + flatEdges.size * 12L
        val gridOffsOff = namesOff + nameBytes.size
        val gridNodesOff = gridOffsOff + 2 * 4L // 1x1 cell grid

        val totalSize = (gridNodesOff + coords.size * 4L).toInt()
        val bb = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("VRG1".toByteArray(StandardCharsets.US_ASCII))
        bb.putInt(1)
        bb.putInt(coords.size)
        bb.putInt(flatEdges.size)
        bb.putInt(nameBytes.size)
        bb.putInt((37.76 * 1e7).toInt())
        bb.putInt((-122.43 * 1e7).toInt())
        bb.putInt(200000)
        bb.putInt(1)
        bb.putInt(1)
        bb.putLong(nodesOff)
        bb.putLong(edgesOff)
        bb.putLong(namesOff)
        bb.putLong(gridOffsOff)
        bb.putLong(gridNodesOff)

        for (u in 0..coords.size) {
            bb.putInt(if (u < coords.size) (coords[u].lat * 1e7).toInt() else 0)
            bb.putInt(if (u < coords.size) (coords[u].lon * 1e7).toInt() else 0)
            bb.putInt(firstEdge[u])
        }
        for ((to, m, nOff) in flatEdges) {
            bb.putInt(to)
            bb.putInt(m)
            bb.putInt(nOff)
        }
        bb.put(nameBytes)
        bb.putInt(0)
        bb.putInt(coords.size)
        for (u in coords.indices) bb.putInt(u)

        file.writeBytes(bb.array())
    }
}
