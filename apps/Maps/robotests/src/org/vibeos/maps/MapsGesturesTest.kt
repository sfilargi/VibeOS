/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeRight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric Compose UI gesture tests for [VectorMapWindow]:
 * pinch-zoom about focal point, pack zoom bounds, double-tap zoom in, two-finger tap zoom out,
 * one-finger double-tap-and-drag quick scale, single-finger pan/fling, and attribution tap.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class MapsGesturesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sf = GeoPoint(37.7749, -122.4194)

    private fun dummyTiles(): List<ResolvedVectorTile> = listOf(
        ResolvedVectorTile(
            z = 14,
            x = GeoMath.lonToTileX(sf.lon, 14).toInt(),
            y = GeoMath.latToTileY(sf.lat, 14).toInt(),
            tile = MvtTile(emptyMap()),
        ),
    )

    @Test
    fun pinchDoubleTapTwoFingerTapQuickScalePanAndAttributionWork() {
        var viewport by mutableStateOf(MapViewport(sf, 4000.0))
        var attributionClicks = 0
        val minAcross = 300.0
        val maxAcross = 20_000.0

        composeRule.setContent {
            VectorMapWindow(
                viewport = viewport,
                tiles = dummyTiles(),
                modifier = Modifier.fillMaxSize(),
                scale = true,
                minAcrossMeters = minAcross,
                maxAcrossMeters = maxAcross,
                onViewportChange = { viewport = it },
                onAttributionClick = { attributionClicks++ },
            )
        }

        val mapNode = composeRule.onNodeWithTag("vector_map_window")
        mapNode.assertIsDisplayed()

        // 1. Pinch out zooms in (smaller acrossMeters) about off-center focal point.
        val beforePinch = viewport
        mapNode.performTouchInput {
            val focal = Offset(width * 0.7f, height * 0.3f)
            pinch(
                start0 = Offset(focal.x - 60f, focal.y),
                end0 = Offset(focal.x - 180f, focal.y),
                start1 = Offset(focal.x + 60f, focal.y),
                end1 = Offset(focal.x + 180f, focal.y),
            )
        }
        composeRule.waitForIdle()
        assertTrue(
            "Pinch-out should zoom in: before=${beforePinch.acrossMeters}, after=${viewport.acrossMeters}",
            viewport.acrossMeters < beforePinch.acrossMeters * 0.65,
        )
        // Focal point was east/north of center -> center should shift east (higher lon) and north (higher lat).
        assertTrue("Focal point zoom east should increase lon", viewport.center.lon > beforePinch.center.lon)
        assertTrue("Focal point zoom north should increase lat", viewport.center.lat > beforePinch.center.lat)

        // 2. Double-tap zooms in (~2x smaller acrossMeters) toward tap point.
        composeRule.runOnIdle { viewport = MapViewport(sf, 4000.0) }
        composeRule.waitForIdle()
        mapNode.performTouchInput { doubleClick(Offset(width * 0.75f, height * 0.5f)) }
        composeRule.waitForIdle()
        assertEquals(2000.0, viewport.acrossMeters, 150.0)
        assertTrue("Double-tap on right half shifts center east", viewport.center.lon > sf.lon)

        // 3. Two-finger single tap zooms out (~2x larger acrossMeters).
        val beforeTwoFinger = viewport.acrossMeters
        mapNode.performTouchInput {
            val p0 = Offset(width * 0.4f, height * 0.5f)
            val p1 = Offset(width * 0.6f, height * 0.5f)
            down(0, p0)
            down(1, p1)
            advanceEventTime(60L)
            up(0)
            up(1)
        }
        composeRule.waitForIdle()
        assertEquals(beforeTwoFinger * 2.0, viewport.acrossMeters, 250.0)

        // 4. One-finger double-tap-and-drag (quick scale): drag down zooms IN.
        composeRule.runOnIdle { viewport = MapViewport(sf, 4000.0) }
        composeRule.waitForIdle()
        mapNode.performTouchInput {
            val tap = center
            down(0, tap)
            advanceEventTime(40L)
            up(0)
            advanceEventTime(100L)
            down(0, tap)
            for (step in 1..10) {
                advanceEventTime(16L)
                moveTo(0, Offset(tap.x, tap.y + step * 35f))
            }
            up(0)
        }
        composeRule.waitForIdle()
        assertTrue(
            "Quick-scale drag down must zoom in, got acrossMeters=${viewport.acrossMeters}",
            viewport.acrossMeters < 3000.0,
        )

        // 5. Pack min/max zoom clamping is respected on extreme pinch.
        composeRule.runOnIdle { viewport = MapViewport(sf, 350.0) }
        composeRule.waitForIdle()
        mapNode.performTouchInput {
            val c = center
            pinch(
                start0 = Offset(c.x - 40f, c.y),
                end0 = Offset(c.x - 240f, c.y),
                start1 = Offset(c.x + 40f, c.y),
                end1 = Offset(c.x + 240f, c.y),
            )
        }
        composeRule.waitForIdle()
        assertTrue("Must respect pack minAcrossMeters ($minAcross), got ${viewport.acrossMeters}", viewport.acrossMeters >= minAcross - 1e-3)

        // 6. Single-finger pan shifts map center.
        composeRule.runOnIdle { viewport = MapViewport(sf, 2000.0) }
        composeRule.waitForIdle()
        val beforePanLon = viewport.center.lon
        mapNode.performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertTrue("Swiping right pulls map east -> center lon decreases", viewport.center.lon < beforePanLon)

        // 7. Attribution tap in bottom-right corner invokes callback.
        mapNode.performTouchInput {
            click(Offset(width - 40f, height - 30f))
        }
        composeRule.waitForIdle()
        assertEquals(1, attributionClicks)
    }
}
