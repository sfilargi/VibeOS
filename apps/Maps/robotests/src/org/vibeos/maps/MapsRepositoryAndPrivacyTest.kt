/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import android.Manifest
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class MapsRepositoryAndPrivacyTest {

    private fun appContext(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun offlineSearchSortsNearestMapCenterFirstWithNoTypoGuessing() {
        val ctx = appContext()
        val repo = PlacesRepository(ctx)
        val dbFile = File(ctx.cacheDir, "test_places.sqlite")
        if (dbFile.exists()) dbFile.delete()

        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL(
                """CREATE TABLE places (
                    id INTEGER PRIMARY KEY, name TEXT NOT NULL, subtitle TEXT NOT NULL,
                    category TEXT NOT NULL, lat_e7 INTEGER NOT NULL, lon_e7 INTEGER NOT NULL, rank INTEGER NOT NULL
                )""",
            )
            db.execSQL(
                """CREATE VIRTUAL TABLE places_fts USING fts4(
                    content="places", name, subtitle
                )""",
            )
            // Farther match inserted first, closer match inserted second
            db.execSQL(
                "INSERT INTO places VALUES (1, 'Market Plaza', 'Los Angeles CA', 'place', 340522000, -1182437000, 4)",
            )
            db.execSQL(
                "INSERT INTO places VALUES (2, 'Market Street', 'Street, San Francisco CA', 'street', 377755000, -1224180000, 5)",
            )
            db.execSQL(
                "INSERT INTO places VALUES (3, 'Market Hall', 'Oakland CA', 'place', 378442000, -1222520000, 4)",
            )
            db.execSQL("INSERT INTO places_fts(places_fts) VALUES ('rebuild')")
        }

        val sfCenter = GeoPoint(37.7749, -122.4194)
        val hits = repo.searchOffline("market", sfCenter, listOf(dbFile.absolutePath))
        assertEquals(3, hits.size)
        assertEquals("Market Street", hits[0].place.name)
        assertEquals("Market Hall", hits[1].place.name)
        assertEquals("Market Plaza", hits[2].place.name)
        assertTrue(hits[0].distanceFromMapCenterMeters < hits[1].distanceFromMapCenterMeters)
        assertTrue(hits[1].distanceFromMapCenterMeters < hits[2].distanceFromMapCenterMeters)

        // Exact token-prefix only: typo yields zero results (no guessing!)
        val typoHits = repo.searchOffline("markit", sfCenter, listOf(dbFile.absolutePath))
        assertTrue(typoHits.isEmpty())

        // Saved toggle persists alphabetically
        repo.setSaved(hits[2].place, true)
        repo.setSaved(hits[0].place, true)
        val saved = repo.listSavedPlaces()
        assertEquals(listOf("Market Plaza", "Market Street"), saved.map { it.name })
        assertTrue(repo.isSaved(hits[0].place))

        repo.setSaved(hits[0].place, false)
        assertFalse(repo.isSaved(hits[0].place))
        dbFile.delete()
    }

    @Test
    fun androidLocationSourceRegistersZeroListenersWhilePositionIsOff() {
        val ctx = appContext()
        val app = ctx as android.app.Application
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val shadowLm = Shadows.shadowOf(lm)
        shadowLm.setProviderEnabled(LocationManager.GPS_PROVIDER, true)

        val source = AndroidLocationSource(ctx)
        val ctrl = GpsPrivacyController(source)

        // Default OFF -> zero listeners registered in Android LocationManager
        assertFalse(ctrl.positionToggleOn)
        assertTrue("Expected zero GPS listeners while off", shadowLm.locationUpdateListeners.isEmpty())

        // Turn ON -> registers GPS_PROVIDER listener
        ctrl.setPositionToggle(true)
        assertEquals(1, shadowLm.locationUpdateListeners.size)

        // Close -> immediately removes listener
        ctrl.onClose()
        assertTrue("Expected zero GPS listeners after Close", shadowLm.locationUpdateListeners.isEmpty())
    }

    @Test
    fun packManagerParsesIndexAndInstallsVerifiedVmapZip() {
        val indexJson = """
            {
              "schema_version": 1,
              "packs": [
                {
                  "id": "california",
                  "name": "California",
                  "country": "United States",
                  "version": "20261215",
                  "file": "california.vmap",
                  "url": "https://apk.stav.cc/vibeos/maps/california.vmap",
                  "size": 123456,
                  "unpacked_size": 234567,
                  "sha256": "abc",
                  "attribution": "© OpenStreetMap contributors",
                  "license": "ODbL-1.0",
                  "source_date": "2026-12-15"
                }
              ]
            }
        """.trimIndent()
        val parsed = MapPackManager.parseRemoteIndexJson(indexJson)
        assertEquals(1, parsed.size)
        assertEquals("california", parsed[0].id)
        assertEquals("ODbL-1.0", parsed[0].license)

        val ctx = appContext()
        val mgr = MapPackManager(ctx)
        val dummyTiles = ByteArray(127).apply {
            "PMTiles".toByteArray(StandardCharsets.US_ASCII).copyInto(this, 0)
            this[7] = 3
        }
        val notice = "Map data © OpenStreetMap contributors (ODbL-1.0)."
        val manifest = """
            {
              "id": "demo",
              "name": "Demo Region",
              "country": "Test",
              "version": "20261215",
              "bbox": [-122.5, 37.7, -122.3, 37.85],
              "center": [-122.4194, 37.7749],
              "center_zoom": 13,
              "attribution": "© OpenStreetMap contributors",
              "license": "ODbL-1.0",
              "source_date": "2026-12-15",
              "files": {
                "tiles.pmtiles": {"size": ${dummyTiles.size}, "sha256": ""},
                "NOTICE.txt": {"size": ${notice.toByteArray().size}, "sha256": ""}
              }
            }
        """.trimIndent()

        val zipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(manifest.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("NOTICE.txt"))
                zos.write(notice.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("tiles.pmtiles"))
                zos.write(dummyTiles)
                zos.closeEntry()
            }
        }.toByteArray()

        val installed = mgr.installVmapZip(ByteArrayInputStream(zipBytes), "demo")
        assertEquals("demo", installed.id)
        assertEquals("Demo Region", installed.name)
        assertTrue(installed.noticeText.contains("ODbL"))
        assertEquals(1, mgr.listInstalledPacks().count { it.id == "demo" })
        assertTrue(mgr.removePack("demo"))
    }
}
