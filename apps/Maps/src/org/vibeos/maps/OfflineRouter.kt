/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-JVM offline 4-mode router reading VibeOS Routing Graph v1 (`routing.vrg`) files
 * via memory-mapped [FileChannel] (zero Java heap pressure even for state-scale graphs).
 *
 * Computes quickest-first candidate routes (primary + distinct alternative when available)
 * and turns edge chains into RamsOS turn-by-turn directions.
 */
class OfflineRouter(file: File) : Closeable {

    val numNodes: Int
    val numEdges: Int
    private val nameTableBytes: Int
    private val gridMinLatE7: Int
    private val gridMinLonE7: Int
    private val gridCellSizeE7: Int
    private val gridRows: Int
    private val gridCols: Int
    private val nodesOffset: Long
    private val edgesOffset: Long
    private val namesOffset: Long
    private val gridOffsetsOffset: Long
    private val gridNodesOffset: Long

    private val raf = RandomAccessFile(file, "r")
    private val channel: FileChannel = raf.channel
    private val mapped: MappedByteBuffer?
    private val scratchIntBuf = ThreadLocal.withInitial {
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
    }
    private val scratchByteBuf = ThreadLocal.withInitial { ByteBuffer.allocate(1) }

    init {
        try {
            val size = channel.size()
            require(size >= HEADER_BYTES) { "Truncated VRG1 graph ($size bytes)" }
            val hdr = ByteArray(HEADER_BYTES)
            raf.seek(0)
            raf.readFully(hdr)
            val magic = String(hdr, 0, 4, StandardCharsets.US_ASCII)
            val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
            val version = bb.getInt(4)
            require(magic == "VRG1" && version == 1) { "Invalid VRG1 graph: $magic v$version" }

            numNodes = bb.getInt(8)
            numEdges = bb.getInt(12)
            nameTableBytes = bb.getInt(16)
            gridMinLatE7 = bb.getInt(20)
            gridMinLonE7 = bb.getInt(24)
            gridCellSizeE7 = bb.getInt(28)
            gridRows = bb.getInt(32)
            gridCols = bb.getInt(36)
            nodesOffset = bb.getLong(40)
            edgesOffset = bb.getLong(48)
            namesOffset = bb.getLong(56)
            gridOffsetsOffset = bb.getLong(64)
            gridNodesOffset = bb.getLong(72)

            require(numNodes >= 0 && numEdges >= 0 && nameTableBytes >= 0) {
                "Invalid VRG1 counts: nodes=$numNodes edges=$numEdges names=$nameTableBytes"
            }
            require(gridCellSizeE7 > 0 && gridRows > 0 && gridCols > 0) {
                "Invalid VRG1 spatial grid: cell=$gridCellSizeE7 rows=$gridRows cols=$gridCols"
            }
            val gridCells = gridRows.toLong() * gridCols.toLong()
            require(gridCells in 1L..MAX_GRID_CELLS) {
                "Invalid VRG1 grid cell count: $gridCells"
            }
            require(nodesOffset >= HEADER_BYTES && nodesOffset + (numNodes.toLong() + 1L) * 12L <= size) {
                "VRG1 nodes table out of bounds"
            }
            require(edgesOffset >= HEADER_BYTES && edgesOffset + numEdges.toLong() * 12L <= size) {
                "VRG1 edges table out of bounds"
            }
            require(namesOffset >= HEADER_BYTES && namesOffset + nameTableBytes.toLong() <= size) {
                "VRG1 names table out of bounds"
            }
            require(gridOffsetsOffset >= HEADER_BYTES && gridOffsetsOffset + (gridCells + 1L) * 4L <= size) {
                "VRG1 grid offsets table out of bounds"
            }
            require(gridNodesOffset >= HEADER_BYTES && gridNodesOffset + numNodes.toLong() * 4L <= size) {
                "VRG1 grid nodes table out of bounds"
            }

            mapped = if (size <= Int.MAX_VALUE.toLong()) {
                channel.map(FileChannel.MapMode.READ_ONLY, 0L, size).apply {
                    order(ByteOrder.LITTLE_ENDIAN)
                }
            } else {
                null
            }
        } catch (t: Throwable) {
            runCatching { channel.close() }
            runCatching { raf.close() }
            throw t
        }
    }

    private fun readFullyAt(buf: ByteBuffer, offset: Long) {
        buf.clear()
        var pos = offset
        while (buf.hasRemaining()) {
            val n = channel.read(buf, pos)
            if (n <= 0) throw EOFException("Unexpected EOF reading VRG1 at offset $pos")
            pos += n
        }
        buf.flip()
    }

    private fun readIntAt(offset: Long): Int {
        val m = mapped
        if (m != null) return m.getInt(offset.toInt())
        val buf = scratchIntBuf.get()!!
        readFullyAt(buf, offset)
        return buf.getInt(0)
    }

    private fun readByteAt(offset: Long): Byte {
        val m = mapped
        if (m != null) return m.get(offset.toInt())
        val buf = scratchByteBuf.get()!!
        readFullyAt(buf, offset)
        return buf.get(0)
    }

    private fun nodeLat(u: Int): Double = readIntAt(nodesOffset + u.toLong() * 12L) * 1e-7
    private fun nodeLon(u: Int): Double = readIntAt(nodesOffset + u.toLong() * 12L + 4L) * 1e-7
    private fun nodeFirstEdge(u: Int): Int = readIntAt(nodesOffset + u.toLong() * 12L + 8L)
    private fun edgeTo(e: Int): Int = readIntAt(edgesOffset + e.toLong() * 12L)
    private fun edgeMeta(e: Int): Int = readIntAt(edgesOffset + e.toLong() * 12L + 4L)
    private fun edgeNameOffset(e: Int): Int = readIntAt(edgesOffset + e.toLong() * 12L + 8L)

    private fun readName(nameOffset: Int): String {
        if (nameOffset <= 0 || nameOffset >= nameTableBytes) return ""
        val bytes = ByteArray(128)
        var len = 0
        var off = namesOffset + nameOffset.toLong()
        while (len < bytes.size && nameOffset + len < nameTableBytes) {
            val b = readByteAt(off++)
            if (b.toInt() == 0) break
            bytes[len++] = b
        }
        return String(bytes, 0, len, StandardCharsets.UTF_8)
    }

    private fun edgeSpeedMps(mode: TravelMode, modesMask: Int, roadClass: Int): Double {
        return when (mode) {
            TravelMode.OnFoot -> if ((modesMask and 1) != 0) 1.39 else 0.0
            TravelMode.Bicycle -> if ((modesMask and 2) != 0) {
                when (roadClass) {
                    7 -> 4.8
                    4, 5 -> 4.44
                    else -> 3.9
                }
            } else 0.0
            TravelMode.Car -> if ((modesMask and 4) != 0) {
                CAR_SPEED_MPS[roadClass.coerceIn(0, CAR_SPEED_MPS.lastIndex)]
            } else 0.0
            TravelMode.Transit -> when {
                (modesMask and 8) != 0 -> if (roadClass == 8) 12.5 else 6.7
                (modesMask and 1) != 0 -> 1.15 // walk access to/from transit corridors
                else -> 0.0
            }
        }
    }

    private fun maxHeuristicSpeedMps(mode: TravelMode): Double = when (mode) {
        TravelMode.OnFoot -> 1.45
        TravelMode.Bicycle -> 5.0
        TravelMode.Car -> 30.0
        TravelMode.Transit -> 13.0
    }

    /** Snap a geographic point to the nearest reachable graph vertex for [mode]. */
    fun snapNearestNode(point: GeoPoint, mode: TravelMode): Int {
        if (numNodes <= 0) return -1
        val latE7 = (point.lat * 1e7).roundToInt()
        val lonE7 = (point.lon * 1e7).roundToInt()
        val cr = ((latE7 - gridMinLatE7) / gridCellSizeE7).coerceIn(0, gridRows - 1)
        val cc = ((lonE7 - gridMinLonE7) / gridCellSizeE7).coerceIn(0, gridCols - 1)

        var bestNode = -1
        var bestDist = Double.MAX_VALUE

        for (radius in intArrayOf(1, 3, 8)) {
            for (dr in -radius..radius) {
                val nr = cr + dr
                if (nr < 0 || nr >= gridRows) continue
                for (dc in -radius..radius) {
                    val nc = cc + dc
                    if (nc < 0 || nc >= gridCols) continue
                    val cell = nr * gridCols + nc
                    val startIdx = readIntAt(gridOffsetsOffset + cell.toLong() * 4L).coerceIn(0, numNodes)
                    val endIdx = readIntAt(gridOffsetsOffset + (cell + 1).toLong() * 4L).coerceIn(startIdx, numNodes)
                    for (k in startIdx until endIdx) {
                        val u = readIntAt(gridNodesOffset + k.toLong() * 4L)
                        if (u !in 0 until numNodes) continue
                        val fe = nodeFirstEdge(u).coerceIn(0, numEdges)
                        val ne = nodeFirstEdge(u + 1).coerceIn(fe, numEdges)
                        if (fe >= ne) continue
                        var usable = false
                        for (e in fe until ne) {
                            val meta = edgeMeta(e)
                            val mask = (meta ushr 24) and 0xF
                            val rcls = (meta ushr 28) and 0xF
                            if (edgeSpeedMps(mode, mask, rcls) > 0.0) {
                                usable = true
                                break
                            }
                        }
                        if (!usable) continue
                        val d = GeoMath.haversineMeters(point, GeoPoint(nodeLat(u), nodeLon(u)))
                        if (d < bestDist) {
                            bestDist = d
                            bestNode = u
                        }
                    }
                }
            }
            if (bestNode >= 0) break
        }
        return bestNode
    }

    /**
     * Compute up to 2 candidate routes from [from] to [to] in [mode], sorted quickest first.
     */
    fun computeRoutes(
        from: GeoPoint,
        to: GeoPoint,
        mode: TravelMode,
        destinationName: String = "Destination",
        maxVisited: Int = 250_000,
    ): List<RouteOption> {
        val startNode = snapNearestNode(from, mode)
        val endNode = snapNearestNode(to, mode)
        if (startNode < 0 || endNode < 0) return emptyList()
        if (startNode == endNode) {
            val pt = GeoPoint(nodeLat(startNode), nodeLon(startNode))
            val d = GeoMath.haversineMeters(from, to)
            return listOf(
                RouteOption(
                    mode = mode,
                    distanceMeters = d,
                    durationSeconds = GeoMath.estimateSeconds(d, mode),
                    points = listOf(from, pt, to),
                    steps = listOf(RouteStep(destinationName, "Ahead", d, to)),
                ),
            )
        }

        val primary = runAStar(startNode, endNode, mode, penalizedEdges = null, maxVisited = maxVisited)
            ?: return emptyList()
        val routes = ArrayList<RouteOption>(2)
        routes.add(buildRouteOption(primary, mode, destinationName))

        // Attempt a distinct alternative by penalizing primary edges
        if (primary.edgeIds.size >= 2) {
            val penaltySet = HashSet<Int>(primary.edgeIds.size)
            val lo = if (primary.edgeIds.size >= 6) primary.edgeIds.size / 6 else 0
            val hi = if (primary.edgeIds.size >= 6) primary.edgeIds.size - primary.edgeIds.size / 6 else primary.edgeIds.size
            for (i in lo until hi) penaltySet.add(primary.edgeIds[i])
            val alt = runAStar(startNode, endNode, mode, penalizedEdges = penaltySet, maxVisited = maxVisited)
            if (alt != null && alt.durationSeconds <= (primary.durationSeconds * 1.65).roundToInt()) {
                val shared = alt.edgeIds.count { it in penaltySet }
                val distinctRatio = 1.0 - shared.toDouble() / alt.edgeIds.size.coerceAtLeast(1)
                if (distinctRatio >= 0.25 &&
                    abs(alt.distanceMeters - primary.distanceMeters) > 40.0
                ) {
                    routes.add(buildRouteOption(alt, mode, destinationName))
                }
            }
        }
        return routes.sortedBy { it.durationSeconds }
    }

    private data class RawPath(
        val nodeIds: IntArray,
        val edgeIds: IntArray,
        val distanceMeters: Double,
        val durationSeconds: Int,
    )

    private data class HeapEntry(
        val node: Int,
        val gCost: Double,
        val fCost: Double,
    ) : Comparable<HeapEntry> {
        override fun compareTo(other: HeapEntry): Int = fCost.compareTo(other.fCost)
    }

    private fun runAStar(
        startNode: Int,
        endNode: Int,
        mode: TravelMode,
        penalizedEdges: Set<Int>?,
        maxVisited: Int,
    ): RawPath? {
        val targetPt = GeoPoint(nodeLat(endNode), nodeLon(endNode))
        val maxMps = maxHeuristicSpeedMps(mode)

        val gScore = HashMap<Int, Double>(1024)
        val closed = HashSet<Int>(1024)
        val prevNode = HashMap<Int, Int>(1024)
        val prevEdge = HashMap<Int, Int>(1024)
        val pq = PriorityQueue<HeapEntry>(1024)

        gScore[startNode] = 0.0
        pq.add(HeapEntry(startNode, 0.0, 0.0))

        var visited = 0
        while (pq.isNotEmpty() && visited < maxVisited) {
            val cur = pq.poll() ?: break
            val u = cur.node
            val uCost = gScore[u] ?: continue
            if (cur.gCost > uCost + 1e-6 || !closed.add(u)) continue
            if (u == endNode) {
                return reconstruct(startNode, endNode, prevNode, prevEdge, mode)
            }
            visited++

            val fe = nodeFirstEdge(u).coerceIn(0, numEdges)
            val ne = nodeFirstEdge(u + 1).coerceIn(fe, numEdges)
            for (e in fe until ne) {
                val meta = edgeMeta(e)
                val mask = (meta ushr 24) and 0xF
                val rcls = (meta ushr 28) and 0xF
                val speed = edgeSpeedMps(mode, mask, rcls)
                if (speed <= 0.0) continue

                val distM = (meta and 0xFFFFFF).toDouble()
                var stepCost = distM / speed
                if (penalizedEdges != null && e in penalizedEdges) {
                    stepCost *= 1.85
                }

                val v = edgeTo(e)
                if (v !in 0 until numNodes || v in closed) continue
                val nextG = uCost + stepCost
                val oldG = gScore[v]
                if (oldG == null || nextG < oldG) {
                    gScore[v] = nextG
                    prevNode[v] = u
                    prevEdge[v] = e
                    val h = GeoMath.haversineMeters(GeoPoint(nodeLat(v), nodeLon(v)), targetPt) / maxMps
                    pq.add(HeapEntry(v, nextG, nextG + h))
                }
            }
        }
        return null
    }

    private fun reconstruct(
        startNode: Int,
        endNode: Int,
        prevNode: Map<Int, Int>,
        prevEdge: Map<Int, Int>,
        mode: TravelMode,
    ): RawPath {
        val nodesRev = ArrayList<Int>()
        val edgesRev = ArrayList<Int>()
        var cur = endNode
        var totalDist = 0.0
        var totalSec = 0.0
        while (cur != startNode) {
            nodesRev.add(cur)
            val e = prevEdge[cur] ?: break
            edgesRev.add(e)
            val meta = edgeMeta(e)
            val distM = (meta and 0xFFFFFF).toDouble()
            val mask = (meta ushr 24) and 0xF
            val rcls = (meta ushr 28) and 0xF
            val spd = edgeSpeedMps(mode, mask, rcls).coerceAtLeast(1.0)
            totalDist += distM
            totalSec += distM / spd
            cur = prevNode[cur] ?: break
        }
        nodesRev.add(startNode)
        nodesRev.reverse()
        edgesRev.reverse()
        return RawPath(
            nodeIds = nodesRev.toIntArray(),
            edgeIds = edgesRev.toIntArray(),
            distanceMeters = totalDist,
            durationSeconds = totalSec.roundToInt().coerceAtLeast(60),
        )
    }

    private fun buildRouteOption(
        path: RawPath,
        mode: TravelMode,
        destinationName: String,
    ): RouteOption {
        val points = List(path.nodeIds.size) { i ->
            val u = path.nodeIds[i]
            GeoPoint(nodeLat(u), nodeLon(u))
        }
        val edgeNames = List(path.edgeIds.size) { i -> readName(edgeNameOffset(path.edgeIds[i])) }
        val edgeDists = DoubleArray(path.edgeIds.size) { i -> (edgeMeta(path.edgeIds[i]) and 0xFFFFFF).toDouble() }
        val steps = buildTurnByTurnSteps(points, edgeNames, edgeDists, destinationName)
        return RouteOption(
            mode = mode,
            distanceMeters = path.distanceMeters,
            durationSeconds = path.durationSeconds,
            points = points,
            steps = steps,
        )
    }

    override fun close() {
        channel.close()
        raf.close()
    }

    companion object {
        private const val HEADER_BYTES = 80
        private const val MAX_GRID_CELLS = 25_000_000L

        private val CAR_SPEED_MPS = doubleArrayOf(
            29.2, // motorway (~105 km/h)
            23.6, // trunk (~85 km/h)
            18.0, // primary (~65 km/h)
            15.3, // secondary (~55 km/h)
            12.5, // tertiary (~45 km/h)
            9.7,  // residential (~35 km/h)
            5.5,  // service (~20 km/h)
            4.0,  // foot/cycle fallback
            12.5, // rail
        )

        /** Pure-JVM turn-by-turn builder converting edges & road names into clear RamsOS steps. */
        fun buildTurnByTurnSteps(
            points: List<GeoPoint>,
            edgeNames: List<String>,
            edgeDistancesMeters: DoubleArray,
            destinationName: String,
        ): List<RouteStep> {
            if (points.size < 2 || edgeNames.isEmpty()) {
                val p = points.lastOrNull() ?: GeoPoint(0.0, 0.0)
                return listOf(RouteStep(destinationName, "Ahead", 0.0, p))
            }

            val steps = ArrayList<RouteStep>()
            var legName = edgeNames[0]
            var legDist = edgeDistancesMeters[0]
            var legStartPoint = points[0]
            var legStartBearing = GeoMath.bearingDegrees(points[0], points[1])
            var prevBearing = legStartBearing
            var isFirstLeg = true
            var pendingInstruction = GeoMath.startLegInstruction(legStartBearing, legName)

            for (i in 1 until edgeNames.size) {
                val curName = edgeNames[i]
                val curBearing = GeoMath.bearingDegrees(points[i], points[i + 1])
                val turnDeg = GeoMath.signedTurnDegrees(prevBearing, curBearing)
                val nameChanged = curName.isNotEmpty() && legName.isNotEmpty() && curName != legName
                val sharpTurn = abs(turnDeg) >= 42.0

                if (nameChanged || sharpTurn) {
                    steps.add(
                        RouteStep(
                            instruction = pendingInstruction,
                            detail = GeoMath.formatDistance(legDist),
                            distanceMeters = legDist,
                            point = legStartPoint,
                            roadName = legName,
                        ),
                    )
                    isFirstLeg = false
                    legName = curName.ifEmpty { legName }
                    legDist = edgeDistancesMeters[i]
                    legStartPoint = points[i]
                    pendingInstruction = GeoMath.turnInstruction(turnDeg, curName)
                } else {
                    if (legName.isEmpty() && curName.isNotEmpty()) {
                        legName = curName
                        if (isFirstLeg) {
                            pendingInstruction = GeoMath.startLegInstruction(legStartBearing, legName)
                        }
                    }
                    legDist += edgeDistancesMeters[i]
                }
                prevBearing = curBearing
            }

            steps.add(
                RouteStep(
                    instruction = pendingInstruction,
                    detail = GeoMath.formatDistance(legDist),
                    distanceMeters = legDist,
                    point = legStartPoint,
                    roadName = legName,
                ),
            )
            steps.add(
                RouteStep(
                    instruction = destinationName,
                    detail = "Ahead",
                    distanceMeters = 0.0,
                    point = points.last(),
                ),
            )
            return steps
        }
    }
}
