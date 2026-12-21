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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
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

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun offlineSearchFindsNearestMatchBeyondDocid1200() {
        val ctx = appContext()
        val repo = PlacesRepository(ctx)
        val dbFile = File(ctx.cacheDir, "test_places_many.sqlite")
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
            db.beginTransaction()
            try {
                // Insert 1,500 far-away matches (Los Angeles area) BEFORE a single close match
                // in San Francisco at docid=1501 (beyond the old LIMIT 1200 docid cutoff).
                val stmt = db.compileStatement(
                    "INSERT INTO places VALUES (?, ?, ?, 'street', ?, ?, 3)",
                )
                for (i in 1..1500) {
                    stmt.bindLong(1, i.toLong())
                    stmt.bindString(2, "Main Street $i")
                    stmt.bindString(3, "Los Angeles CA")
                    stmt.bindLong(4, 340522000L + i * 10L)
                    stmt.bindLong(5, -1182437000L)
                    stmt.executeInsert()
                }
                stmt.bindLong(1, 1501L)
                stmt.bindString(2, "Main Street")
                stmt.bindString(3, "San Francisco CA")
                stmt.bindLong(4, 377750000L)
                stmt.bindLong(5, -1224190000L)
                stmt.executeInsert()
                db.execSQL("INSERT INTO places_fts(places_fts) VALUES ('rebuild')")
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

        val sfCenter = GeoPoint(37.7749, -122.4194)
        val hits = repo.searchOffline("main", sfCenter, listOf(dbFile.absolutePath))
        assertTrue(hits.isNotEmpty())
        assertEquals("Main Street", hits[0].place.name)
        assertEquals("San Francisco CA", hits[0].place.subtitle)
        assertTrue(hits[0].distanceFromMapCenterMeters < 500.0)
        dbFile.delete()
    }

    @Test
    fun packManagerParsesIndexAndInstallsVerifiedVmapZip() {
        val validSha = "a".repeat(64)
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
                  "url": "https://apk.lan.stavros.fi/vibeos/maps/california.vmap",
                  "size": 123456,
                  "unpacked_size": 234567,
                  "sha256": "$validSha",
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
        val noticeBytes = "Map data © OpenStreetMap contributors (ODbL-1.0).".toByteArray(StandardCharsets.UTF_8)
        val tilesSha = sha256Hex(dummyTiles)
        val noticeSha = sha256Hex(noticeBytes)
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
                "tiles.pmtiles": {"size": ${dummyTiles.size}, "sha256": "$tilesSha"},
                "NOTICE.txt": {"size": ${noticeBytes.size}, "sha256": "$noticeSha"}
              }
            }
        """.trimIndent()

        val zipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(manifest.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("NOTICE.txt"))
                zos.write(noticeBytes)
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

    @Test
    fun packManagerRejectsNonHttpsUntrustedHostEmptyShaAndDisallowedManifestKeys() {
        // HTTPS & host pinning
        MapPackManager.validateRemoteUrl("https://apk.lan.stavros.fi/vibeos/maps/california.vmap")
        for (badUrl in listOf(
            "http://apk.lan.stavros.fi/vibeos/maps/california.vmap",
            "https://evil.example/vibeos/maps/california.vmap",
            "file:///etc/passwd",
        )) {
            try {
                MapPackManager.validateRemoteUrl(badUrl)
                fail("Expected rejection for $badUrl")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }

        // Empty SHA-256 in remote index must be rejected
        try {
            MapPackManager.parseRemoteIndexJson(
                """{"packs":[{"id":"ca","name":"CA","file":"ca.vmap","url":"https://apk.lan.stavros.fi/vibeos/maps/ca.vmap","sha256":""}]}""",
            )
            fail("Expected rejection for empty sha256 in index.json")
        } catch (_: IllegalArgumentException) {
            // expected
        }

        // Empty SHA-256 inside .vmap manifest must be rejected
        val ctx = appContext()
        val mgr = MapPackManager(ctx)
        val dummyTiles = ByteArray(127).apply {
            "PMTiles".toByteArray(StandardCharsets.US_ASCII).copyInto(this, 0)
            this[7] = 3
        }
        val badManifest = """
            {
              "id": "bad",
              "name": "Bad",
              "files": {
                "tiles.pmtiles": {"size": ${dummyTiles.size}, "sha256": ""}
              }
            }
        """.trimIndent()
        val badZip = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(badManifest.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("tiles.pmtiles"))
                zos.write(dummyTiles)
                zos.closeEntry()
            }
        }.toByteArray()
        try {
            mgr.installVmapZip(ByteArrayInputStream(badZip), "bad")
            fail("Expected rejection for empty inner sha256")
        } catch (_: IllegalArgumentException) {
            // expected
        }

        // Disallowed manifest file key (path traversal) must be rejected
        val traversalManifest = """
            {
              "id": "bad2",
              "name": "Bad2",
              "files": {
                "tiles.pmtiles": {"size": ${dummyTiles.size}, "sha256": "${sha256Hex(dummyTiles)}"},
                "../escape.txt": {"size": 1, "sha256": "${"a".repeat(64)}"}
              }
            }
        """.trimIndent()
        val badZip2 = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(traversalManifest.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("tiles.pmtiles"))
                zos.write(dummyTiles)
                zos.closeEntry()
            }
        }.toByteArray()
        try {
            mgr.installVmapZip(ByteArrayInputStream(badZip2), "bad2")
            fail("Expected rejection for disallowed manifest file key")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun geoUriParserRejectsNanInfinityAndOutOfRangeCoordinates() {
        val valid = MapsActivity.parseGeoUriCoords("37.7749,-122.4194?z=14")
        assertNotNull(valid)
        assertEquals(37.7749, valid!!.lat, 1e-6)
        assertEquals(-122.4194, valid.lon, 1e-6)

        for (bad in listOf(
            "NaN,-122.4",
            "37.7,Infinity",
            "-Infinity,0",
            "91.0,0.0",
            "-86.0,0.0",
            "37.7,181.0",
            "0,0",
            "",
            null,
        )) {
            assertNull("Expected null for $bad", MapsActivity.parseGeoUriCoords(bad))
        }
    }

    @Test
    fun legacySavedPlacesDb_migratesOnceAndIsIdempotent() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        ctx.deleteDatabase(PlacesRepository.SAVED_DB_NAME)
        val legacyFile = ctx.getDatabasePath(PlacesRepository.LEGACY_SAVED_DB_NAME)
        legacyFile.parentFile?.mkdirs()
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(legacyFile, null).use { db ->
            db.execSQL(
                "CREATE TABLE saved_places (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, subtitle TEXT NOT NULL, category TEXT NOT NULL, lat_e7 INTEGER NOT NULL, lon_e7 INTEGER NOT NULL, UNIQUE(name, lat_e7, lon_e7))",
            )
            db.execSQL(
                "INSERT INTO saved_places (name, subtitle, category, lat_e7, lon_e7) VALUES ('Studio', 'Berlin', 'office', 525200000, 134050000)",
            )
            db.version = 1
        }
        val repo = PlacesRepository(ctx)
        assertEquals(listOf("Studio"), repo.listSavedPlaces().map { it.name })
        assertFalse(legacyFile.exists())
        assertTrue(ctx.getDatabasePath(PlacesRepository.SAVED_DB_NAME).exists())
        assertEquals(listOf("Studio"), PlacesRepository(ctx).listSavedPlaces().map { it.name })
    }
}
